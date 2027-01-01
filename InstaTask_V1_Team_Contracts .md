# InstaTask V1 --- Team Guide and Shared Contracts

A simple guide for every developer working on InstaTask V1.

## 1. Why this document exists

Different teams are building different parts of InstaTask. They must all
use the same data structures and follow the same rules.

For example, the AI team may identify a task, the planning team may
attach it to a plan, and the feed team may display it. All three teams
must understand what a task is and use the same `TaskEntity` and task
status values.

**Main rule:** Reuse the existing models and database entities. Do not
create a second version of a task, plan, or AI result.

This guide explains: 
- what already exists in the code;
- what each team is responsible for;
- what each team should read and understand before coding;
- which changes are proposed for V1;
- how the main user flow works.




## 2. The main modules in simple words

  -----------------------------------------------------------------------
  Module                              What it is responsible for
  ----------------------------------- -----------------------------------
  `core:model`                        Shared enums and Kotlin data models
                                      used across the app.

  `core:database`                     Room entities, DAOs, database setup
                                      and migrations.

  `core:ai`                           The interface and implementation
                                      used to understand user input and
                                      generate reel content.

  `core:worker`                       Background work, such as processing
                                      saved messages and comments.

  `core:media`                        Stopwatch and media-related
                                      functionality.

  `feature:feed`                      The feed screen and the reels shown
                                      to the user.

  `feature:chat`                      Chat screen and user messages.

  `feature:vault`                     Vault-related UI.

  `app`                               Application setup and navigation
                                      between screens.
  -----------------------------------------------------------------------

A **core** module contains shared functionality. A **feature** module
contains a user-facing part of the app.



## 3. Understand these three kinds of data

These names are related, but they are not the same thing.

### A. Enums --- a fixed list of allowed values

An enum defines the values a field is allowed to have.

For example, a task can be `ACTIVE` or `COMPLETED`. Instead of storing
random status text, the app uses a fixed set of choices.

Existing enums in `core:model` (`Enums.kt`):

  -----------------------------------------------------------------------
  Enum                    Current values          Meaning
  ----------------------- ----------------------- -----------------------
  `ReelType`              `TASK`, `PLAN`,         What kind of reel it
                          `MOTIVATIONAL`,         is.
                          `PERMISSION`, `INFO`    

  `MoodCategory`          `MOTIVATIONAL`,         The mood/style of a
                          `PEACEFUL`,             reel.
                          `ENERGETIC`, `SILENT`   

  `TimeBucket`            `MORNING`, `AFTERNOON`, When a task is
                          `EVENING`, `NIGHT`,     preferred.
                          `ANY`                   

  `StepStatus`            `COMPLETED`, `CURRENT`, The state of a step
                          `PENDING`               inside a plan.

  `PlanStatus`            `ACTIVE`, `COMPLETED`,  The current state of a
                          `ARCHIVED`              plan.

  `TaskStatus`            `ACTIVE`, `COMPLETED`   The current state of a
                                                  task.

  `MemorySource`          `CHAT_DUMP`,            Where a saved memory
                          `ONBOARDING_WHY`,       came from.
                          `COMPLETED_WIN`,        
                          `COMMENT_FEEDBACK`,     
                          `WEB_SNIPPET`           
  -----------------------------------------------------------------------

**V1 changes proposed:**
- Add `PROPOSED` to `PlanStatus`. This means the plan is waiting for the user's approval.
- Add `ARCHIVED` to `TaskStatus`. This means the task is put away without being deleted. -
- Add a new `FocusSessionState` enum with `RUNNING`, `PAUSED`, and `COMPLETED` for focus sessions.

### B. Domain models --- Kotlin objects used by app logic

Domain models represent information in a form that app code can use.
They are not automatically database tables.

Existing domain models in `core:model` (`DomainModels.kt`):

  -----------------------------------------------------------------------
  Model                               Simple meaning
  ----------------------------------- -----------------------------------
  `PlanStep(index, title, status)`    One step in a plan, including its
                                      order, name and status.

  `ReelUiModel`                       The information the feed needs to
                                      display a reel.

  `ActiveStopwatchState`              The current stopwatch state held in
                                      memory.
  -----------------------------------------------------------------------



### C. Room entities --- objects stored in the database

Room entities represent database tables. They are defined in
`core:database` (`Entities.kt`).

  -----------------------------------------------------------------------
  Entity / table                      What it stores
  ----------------------------------- -----------------------------------
  `PlanEntity` / `plans`              A plan, its goal title, steps,
                                      current step, status and update
                                      time.

  `TaskEntity` / `tasks`              A task, its title, plan link,
                                      preferred time, focus-time total
                                      and status.

  `ReelEntity` / `reels`              A feed reel and its content, type,
                                      mood and optional task/plan links.

  `CommentEntity` / `comments`        Comments on reels, including
                                      optional task and stopwatch
                                      information.

  `ChatMessageEntity` /               Messages sent by the user or app.
  `chat_messages`

  `MemoryChunkEntity` /               Stored memory text, its source and
  `memory_chunks`                     embedding.
  -----------------------------------------------------------------------

The database is currently at version 1.

**Important relationship:** `InstaTaskDao` is the agreed way to read
from and write to these tables. Feature teams should not invent another
database access path.


## 4. Shared rules every team must follow

1.  Use the existing `TaskEntity`, `PlanEntity`, `ReelEntity` and
    related types.
2.  Do not create another task or plan representation in a feature
    module.
3.  AI suggests changes; app code validates and applies them.
4.  The AI model must never write directly to Room.
5.  A proposed plan must wait for user approval before becoming active.
6.  A plan creates a task only for its current step.
7.  Screens observe database changes through `Flow`s exposed by the DAO.
8.  Only the shared-contract owner changes shared models, entities, DAO
    definitions and migrations. Other teams request changes through that
    owner.



## 5. Team responsibilities and what each team should learn


### Team 1 --- AI

**Main responsibility:** Understand user input and return structured
information to the app.

**Read:**
- `core:ai`
- `TaskIntelligenceEngine.kt`
- `FakeIntelligenceEngine`
- Existing `ExtractedDelta`,`ExtractedTaskDraft` and `ExtractedGoalDraft` definitions
- `core:model` enums used by the AI result

**Learn or review:**
- The `TaskIntelligenceEngine` interface.
- How `extractUserDelta()` receives user notes/comments and active tasks.
- How the AI result is represented and parsed.
- How the fake engine implements the same interface.
- How to handle invalid or incomplete AI output.


The existing fields remain:
- `newTasks`
- `newGoals`
- `completedTaskIds`
- `coreMotivations`
- `needsWebLookupQuery`

`taskUpdates` uses `ExtractedTaskUpdate`, containing a task ID and
optional new title or time bucket.

**Rules:**
- AI returns suggestions; it does not save to Room.
- The app checks that task IDs belong to the active-task list supplied to the AI.
- If the result cannot be parsed, keep the user's original input and show a recoverable error.
- If clarification questions are returned, ask
the user before creating a plan.
- Do not create a new, separate AI response format without agreement.



### Team 2 --- Chat

**Main responsibility:** Capture what the user says and show the
conversation.

**Read:**
- `feature:chat`
- `chat_messages`
- `ChatMessageEntity`
- `InstaTaskDao`
- `core:ai` and `TaskIntelligenceEngine`
- The background worker that processes chat messages

**Learn or review:**
- How a chat message is saved.
- How the worker finds and processes saved messages.
- How chat invokes or connects to the AI processing flow.
- How the screen observes messages from Room.

**Expected flow:** 1. User sends a message. 2. The app saves it in
`chat_messages`. 3. Background work processes it. 4. AI extraction
produces an `ExtractedDelta`. 5. The app validates and applies the
result. 6. The UI observes the updated database data.

**Rule:** Save the user's input first. Do not make the chat UI invent
its own task or plan data format.



### Team 3 --- Plans and Tasks

**Main responsibility:** Create plans, get user approval, manage tasks
and advance plan steps.

**Read:** - `PlanEntity` - `TaskEntity` - `PlanStep` - `PlanStatus`,
`TaskStatus` and `StepStatus` - `InstaTaskDao` - Existing worker logic
that creates or advances tasks - The AI extraction contract in this
document

**Learn or review:** - How a plan stores its steps and current step
index. - How a task links to a plan. - How `parentPlanId` and
`stepIndex` work. - How completing a task advances the plan. - How the
app updates Room data through the DAO.



**V1 rules:**
- A new AI-generated plan starts as `PROPOSED`.
- A proposed plan has no tasks yet.
- When the user approves it, it becomes `ACTIVE` and the first task is created.
- Only the `CURRENT` step has a task.
- Completing that task marks the step `COMPLETED`, moves the next step to `CURRENT` and creates its task.
- If there is no next step, the plan becomes `COMPLETED`.
- A user can archive a plan or task.




### Team 4 --- Feed

**Main responsibility:** Display reels and their linked task/plan
information.

**Read:** 
- `feature:feed`\
- `ReelEntity`
- `ReelUiModel`
- `ReelType` and `MoodCategory`
- `InstaTaskDao` -
`observeActiveSessionDeck()`

**Learn or review:** - How a `ReelEntity` becomes a `ReelUiModel`. - How
the feed observes the active session deck. - How a task reel links to a
task using `linkedTaskId`. - How feed ordering and reel visibility
work. - How Room `Flow`s update the screen.

**Rules:** - The feed uses the existing reel and task data. - It does
not read or interpret the raw AI result. - It observes data through the
DAO. - Do not create a separate task model just for the feed.




### Team 5 --- Focus / Stopwatch

**Main responsibility:** Run, pause and complete focus sessions, and
record focused time.

**Read:** - `core:media` - `ActiveStopwatchState` -
`TaskEntity.totalFocusedMs` - `InstaTaskDao` - The proposed
`focus_sessions` table and `FocusSessionState`

**Learn or review:** - How the current stopwatch state is represented. -
How the stopwatch identifies the task being focused on. - How focused
duration is calculated. - How to save a completed session. - How to
update the task's total focused time.

**V1 proposed database table:** `focus_sessions`.

It stores:
- `sessionId`: unique session ID. 
- `taskId`: task being focused on, if linked. 
- `startedAtEpochMs`: start time. 
- `endedAtEpochMs`: end time; null while still running or paused. 
- `activeDurationMs`: focused time, excluding pauses.
- `state`:`RUNNING`, `PAUSED` or `COMPLETED`.
- `reflection`: optional reflection text.

**Rules:** - A session can move between `RUNNING` and `PAUSED`. -
Stopping it makes it `COMPLETED`. - When it ends, call
`addFocusedTime(taskId, activeDurationMs)` to update
`TaskEntity.totalFocusedMs`. - Save a reflection as a `CommentEntity` so
the existing comment-processing flow can continue. - Persist the running
session so it can survive the app process being killed.




### Team 6 --- Reliability and Testing

**Main responsibility:** Check that the integrated app works and that
database changes do not destroy user data.

**Read:** - Existing unit and integration tests. - `core:database` and
Room migration setup. - DAO methods used by chat, plans, tasks, feed and
focus. - The complete end-to-end flow in section 7.

**Learn or review:** - How to write tests for existing business rules. -
How to test DAO and database behaviour. - How to test a Room
migration. - How to test the flow between modules. - How to handle
parsing errors and background-worker failures.

**V1 database work to coordinate with the shared-contract owner:** 
- Move the database from version 1 to version 2 once. 
- Add `updatedAtEpochMs` to tasks, defaulting to `createdAtEpochMs`.
- Create the `focus_sessions` table.
- Add the proposed enum values. 
- Remove`fallbackToDestructiveMigration()`.
- Enable Room schema export so migrations can be tested.

Do not independently change the shared database schema. Coordinate with
the shared-contract owner.




## 7. End-to-end flow --- how the teams connect

This is the overall V1 journey.

1.  **Chat:** The user sends a brain dump or message. The app saves it
    in `chat_messages`.
2.  **AI:** `extractUserDelta()` analyses the input and returns an
    `ExtractedDelta`.
3.  **App validation:** The app checks the AI result. If there are
    clarification questions, it asks the user first.
4.  **Plans:** New goals are saved as `PROPOSED` plans. No task is
    created for a proposed plan.
5.  **Approval:** The user approves the plan. It becomes `ACTIVE`, and
    the first task is created.
6.  **Tasks and Feed:** New standalone tasks can be saved as active
    tasks. Task reels are created and the feed observes them from Room.
7.  **Focus:** The user starts a focus session. The app saves the
    session and tracks active focused time.
8.  **Reflection:** When the session ends, the app can save the
    reflection as a comment.
9.  **Worker:** Background work processes comments and other pending
    information. Completing a plan task advances the plan.
10. **UI:** Screens receive database updates through Room `Flow`s.




## 9. Before you start coding

Every developer should be able to answer these questions:

-   Which module am I working in?
-   Which existing models and entities should I reuse?
-   Which DAO methods does my feature need?
-   What data does my feature receive?
-   What data does my feature save or update?
-   Does my work depend on another team?
-   Do I need a shared-contract change? If yes, have I discussed it with
    the shared-contract owner?


