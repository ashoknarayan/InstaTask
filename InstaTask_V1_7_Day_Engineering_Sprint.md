# InstaTask V1 — 7-Day Engineering Sprint Plan
## Issue backlog, implementation paths, AI starter prompts, and 10-day release target

**Repository:** https://github.com/ashoknarayan/InstaTask  
**Sprint target:** 7 days of feature development  
**Release target:** A working, integrated V1 by Day 10  
**Platform:** Android / Kotlin / Jetpack Compose  
**Product direction:** Offline-first personal productivity assistant

---

# 0. Read this before picking an issue

This is an execution document, not a feature wishlist. The team should use it to divide work, create GitHub issues, assign owners, coordinate junior developers, and deliver a working application.

## The product we are building

InstaTask lets a person write what is on their mind in ordinary language. The app helps turn that input into goals, plans, and manageable tasks. It then helps the user decide what to work on, track focus time, record progress, and continue later.

The product loop is:

**Brain dump → Understand → Clarify → Plan → Approve → Execute → Reflect → Update progress → Recommend next action**

The feed, chat, vault, model, embeddings, and stopwatch are parts of this one workflow. They are not independent features.

## The 10-day outcome

By the end of Day 10, a new user should be able to:

1. Install and open InstaTask.
2. Understand the basic purpose of the app.
3. Enter a goal or messy brain dump.
4. See the app extract goals and actionable tasks.
5. Answer a clarification question if needed.
6. Review and approve a proposed plan.
7. See the approved tasks in a task list and the productivity feed.
8. Start, pause, resume, and stop a focus session.
9. Record partial progress or completion.
10. Close and reopen the app without losing their work.
11. Return to a useful next action.

A polished social feed, video reels, collaboration, cloud sync, advanced analytics, and perfect personalization are NOT required for this release.

## How to organize the developers

Each issue should have:
- **One accountable owner/lead developer.**
- One or more junior developers working under that lead, if available.
- One agreed interface with dependent teams.
- A working branch and frequent integration into the shared branch.
- A demo of the feature before it is considered complete.

The lead owns integration and review. Junior developers can take bounded subtasks such as UI, tests, empty states, validation, or documentation. Do not have multiple people independently redesign the same data model.

### Suggested team structure

| Team | Responsibility | Typical ownership |
|---|---|---|
| AI team | Model runtime, extraction, structured output | Issues 02–03 |
| Conversation team | Brain-dump UX, chat, assistant replies | Issue 04 |
| Planning team | Plan generation, approval, task lifecycle | Issues 05–06 |
| Feed team | Feed relevance, navigation, task actions | Issue 07 |
| Focus team | Stopwatch, focus history, reflections | Issue 08 |
| Reliability team | Persistence, recovery, settings, testing | Issues 09–10 |
| Product/integration lead | Contracts, review, integration, release | Issue 01 and sprint coordination |

This is a suggested split, not a requirement that every team has a separate person. If the team is small, combine related issues under one lead.

---

# 1. Important findings from the current repository

The backlog is based on the repository's README and `InstaTask-Low-Level-Design.md`.

The current app already has a useful foundation:

- Android app using Kotlin and Jetpack Compose.
- Separate `feature:feed`, `feature:chat`, and `feature:vault` modules.
- Core model, Room database, AI, media, and worker modules.
- Room as the local source of truth.
- WorkManager for background processing.
- `TaskIntelligenceEngine` abstraction and `FakeIntelligenceEngine`.
- A deterministic placeholder embedder and local RAG structure.
- A foreground stopwatch service.
- Plan/task/reel entities and a basic parent-plan advancement flow.
- Markdown-based feed cards.
- Like/star interactions and a basic Vault.

The main issue is not that the repository has no architecture. It is that several flows are incomplete or still mocked.

## Existing gaps that the sprint must address

1. The default AI implementation is fake and keyword-based.
2. User chat messages are stored, but meaningful assistant responses are not produced.
3. The fake engine can misinterpret ordinary text and may incorrectly mark a task complete when it encounters the word "done".
4. New goals and realistic plans are not reliably extracted.
5. Users do not have a complete review-and-approve plan flow.
6. Tasks are primarily surfaced through reels; a proper task management experience is missing.
7. The feed can remain on a loading spinner when it has no content.
8. Stopwatch state is not reliably persisted across process death.
9. The app does not yet provide a complete focus-session reflection and progress loop.
10. Database destructive migration is currently used, which is not acceptable for user data in a release.
11. The Vault lacks useful search/filtering.
12. Audio is not essential to the first usable release and should not block it.

**Do not rebuild the architecture from scratch.** Extend the existing modules and contracts. Before changing a module, read its current implementation and the relevant section of the low-level design.

---

# 2. Sprint-wide technical and product rules

These rules apply to every issue.

## 2.1 Keep the current module boundaries

Prefer the existing module responsibilities:

| Responsibility | Existing module |
|---|---|
| Shared task, plan, reel types | `core:model` |
| Room entities, DAO, database | `core:database` |
| AI abstraction, model runtime, extraction | `core:ai` |
| Background processing | `core:worker` |
| Stopwatch and media | `core:media` |
| Feed UI | `feature:feed` |
| Chat UI | `feature:chat` |
| Saved content | `feature:vault` |
| App navigation and app-level setup | `app` |

Do not put model-specific inference code directly into a Compose screen or ViewModel.

## 2.2 Agree on the common data contract first

The following is the minimum shared product contract. Developers must inspect the existing domain types and map these concepts to the current types before adding duplicate models.

A task should have, where applicable:
- Stable task ID.
- Title and optional description.
- Status: active, completed, or archived.
- Priority.
- Optional due date/time.
- Optional estimated duration.
- Optional parent plan/goal ID.
- Optional preferred time bucket.
- Accumulated focus duration.
- Creation and update timestamps.

A plan should have:
- Stable plan ID.
- Goal title and description.
- Ordered steps.
- Status: proposed, active, completed, or archived (or an equivalent explicit approval state).
- Linked task IDs or a reliable relationship to its tasks.
- Creation and update timestamps.

An AI extraction result should have:
- A short human-readable summary.
- Goals detected.
- Tasks detected.
- Updates to existing tasks, if any.
- Clarification questions, if required.
- Proposed plan content, if enough information exists.
- Confidence/uncertainty information where useful.
- A list of assumptions.
- No direct database mutation instructions.

A focus session should have:
- Session ID.
- Task ID.
- Start time.
- End time, if stopped.
- Accumulated active duration.
- State: running, paused, completed, or equivalent.
- Optional reflection.

**Important:** These are product-level concepts, not instructions to blindly add new Room entities. Reuse current entities where possible. If a field or status must be added, the database owner must coordinate the migration with all affected teams.

## 2.3 AI must propose changes; application logic applies them

The LLM must not directly write to Room or decide that a database operation succeeded.

Required flow:

1. User submits input.
2. Input is persisted locally.
3. AI returns structured extraction.
4. The app validates the extraction.
5. The app shows the result to the user or applies only explicitly permitted low-risk updates.
6. User approves plans and significant schedule changes.
7. Repository/database layer performs the actual mutations.
8. UI observes the persisted state.

If parsing fails, show a recoverable error and preserve the original input.

## 2.4 Do not block the UI

- Model loading and inference must happen off the main thread.
- Long-running work must expose loading/progress/error states.
- Do not run inference on every keystroke.
- Avoid repeatedly creating a model engine for every chat message.
- Reuse a properly managed inference engine/session where the runtime supports it.
- Keep a cancellation/retry path for long-running operations.

## 2.5 Definition of done for every issue

An issue is not done just because the screen looks correct.

Every issue must include:
- A working user-visible flow.
- Loading, empty, success, and error behavior where applicable.
- Persistence where the feature requires it.
- Unit tests for important business rules.
- A screenshot or short screen recording for UI work.
- Successful relevant Gradle build/test commands.
- A short demo to the lead developer.
- No hardcoded fake success messages.

---

# 3. AI model decision for V1

## Recommended starting model: Qwen3-0.6B through LiteRT-LM

**Model:** `litert-community/Qwen3-0.6B`  
**Model family:** Qwen3  
**Model license:** Apache 2.0 (verify the exact artifact and license before distribution)  
**Android runtime:** LiteRT-LM Kotlin API  
**Model repository:** https://huggingface.co/litert-community/Qwen3-0.6B  
**Runtime documentation:** https://developers.google.com/edge/litert-lm  
**Runtime source:** https://github.com/google-ai-edge/LiteRT-LM

Why this is the recommended starting point:
- A pre-converted LiteRT-LM artifact is available.
- The model is small relative to larger general-purpose models.
- It can run locally, without a mandatory cloud API.
- Apache 2.0 is a permissive license for the model family/artifact; still retain required notices.
- It is suitable for prototyping structured extraction and short assistant responses.

The currently listed dynamic INT4 artifact is approximately 328 MiB. This is the model file size, NOT the RAM requirement. The model card includes device benchmarks showing that peak memory can be substantially higher than the file size. Test on actual target phones before deciding the minimum supported hardware.

### Model integration rules

1. Do not put the model file inside the APK.
2. Download it on demand, with visible download progress.
3. Validate the completed file (at minimum expected size and SHA-256 where a trusted checksum is available).
4. Keep the model in app-private storage.
5. Allow the user to retry or remove the downloaded model.
6. Show a clear state when the model is unavailable.
7. Retain `FakeIntelligenceEngine` as a development/test fallback.
8. Do not claim that the fallback is real AI.
9. Limit prompt/context and output sizes.
10. Test cold start, repeated inference, memory pressure, cancellation, and low-storage behavior.

### Important limitation

A 0.6B model may produce weak or inconsistent plans. Do not expect it to behave like a large cloud model. Use it for:
- Short natural-language classification.
- Extracting candidate tasks and dates.
- Producing short summaries.
- Asking simple clarification questions.
- Generating draft task breakdowns.

Use application-side validation and deterministic rules for:
- Date normalization.
- Task IDs and relationships.
- Status transitions.
- Preventing duplicate tasks.
- Focus duration calculations.
- Plan approval.
- Database writes.

### Model acceptance test

Before the AI team integrates the model into the main app, it must demonstrate on at least two physical Android devices:

- Model downloads and loads successfully.
- A sample brain dump returns a response.
- A structured extraction can be parsed.
- A second request can be processed without recreating the whole app.
- A model failure does not lose the user's input.
- The team records model file size, device RAM, load time, first-token latency, and approximate response time.

If the chosen model/runtime combination is not stable by the end of Day 2, continue with the fake engine behind the same interface and keep the integration isolated. Do not block all other teams.

---

# 4. Issues to create and assign

The following 10 issues are the recommended sprint backlog. Each issue is written so it can be copied into GitHub.

---

# ISSUE 01 — Establish shared V1 contracts and integration rules

**Priority:** P0 / Blocker  
**Suggested owner:** Product/technical lead  
**Suggested team:** Lead developer + one developer familiar with the current domain/database  
**Sprint target:** Day 1  
**Dependencies:** None

## Problem

Different teams will work in parallel. If each team independently creates task types, plan states, AI response formats, or database relationships, integration will fail near the end of the sprint.

The repository already has domain models and Room entities. We need one agreed product contract before multiple developers modify these areas.

## Expected result

All teams know:
- Which existing domain models they must use.
- How AI extraction is represented.
- How a proposed plan differs from an approved plan.
- How tasks link to plans.
- How the UI observes changes.
- Which module owns each responsibility.
- Which team is allowed to change shared database/domain contracts.

## Solution path

1. Read `InstaTask-Low-Level-Design.md`, `core/model`, and `core/database`.
2. List the existing `TaskEntity`, `PlanEntity`, `ReelEntity`, `ReelUiModel`, and related enums.
3. Identify missing fields/states needed for the V1 user journey.
4. Agree on a single AI extraction result contract.
5. Agree on how plan approval is represented.
6. Agree on task/plan relationship and task status transitions.
7. Publish a short contract document in the repository.
8. Assign one owner for shared model/database changes.
9. Ask every issue owner to acknowledge the contract before implementing.

## Deliverables

- One shared V1 domain/data contract.
- One agreed AI JSON schema or Kotlin serialization model.
- One ownership/dependency table.
- One list of fields requiring database migration.
- A simple end-to-end flow diagram.

## Acceptance criteria

- No two teams create separate representations of the same task or plan.
- AI team and planning team agree on the extraction response.
- Feed and task-list teams agree on the task data they consume.
- Stopwatch and task teams agree on how focus duration is stored.
- Every developer knows which module they own.

## Starter AI prompt

```text
I am working on the InstaTask Android repository:
https://github.com/ashoknarayan/InstaTask

First inspect the existing repository structure, especially:
- core/model
- core/database
- core/ai
- core/worker
- feature/feed
- feature/chat
- feature/vault
- InstaTask-Low-Level-Design.md

Do not modify code yet.

We are building a 10-day V1 productivity app. The core flow is:
brain dump -> AI extraction -> clarification -> proposed plan -> user approval
-> tasks -> feed -> focus session -> reflection -> progress update.

I need you to compare the existing domain models and Room entities with this
product flow. Identify the minimum missing fields, states, relationships, and
contracts. Prefer reusing existing types. Do not redesign the architecture.

Return:
1. Existing types we should reuse.
2. Missing product concepts.
3. A proposed structured AI extraction schema.
4. Proposed plan/task state transitions.
5. Database migration risks.
6. Which contracts must be agreed before parallel development.

Do not invent code that you have not verified in the repository.
```

---

# ISSUE 02 — Integrate a real on-device LLM with a safe fallback

**Priority:** P0 for the intended AI experience; fallback path is release-critical  
**Suggested owner:** AI lead  
**Suggested team:** Lead + one or two Android/ML developers  
**Sprint target:** Prototype by Day 2; integrated by Day 5  
**Dependencies:** Issue 01

## Problem

The app currently uses `FakeIntelligenceEngine` and a deterministic placeholder embedder. This is useful for development but does not provide real natural-language understanding.

We want an open-weight model that can run on Android without requiring a paid API or sending user brain dumps to a server.

## Expected result

The app can:
- Check whether the model is available.
- Download the model when requested.
- Show download and loading states.
- Load the model using LiteRT-LM.
- Process a short prompt locally.
- Reuse the model runtime for multiple requests.
- Handle unsupported devices or model failures.
- Fall back to the existing fake engine without crashing.

## Solution path

1. Inspect `TaskIntelligenceEngine.kt`, `FakeIntelligenceEngine.kt`, and `AiModule.kt`.
2. Preserve the existing engine abstraction.
3. Prototype `litert-community/Qwen3-0.6B` using the official LiteRT-LM Android Kotlin API.
4. Pin a compatible LiteRT-LM version. The latest dynamic INT4 artifact requires LiteRT-LM 0.19.0 or newer for its GPU path; verify the exact artifact/runtime combination.
5. Keep model files outside the APK, in app-private storage.
6. Implement model download state: not downloaded, downloading, ready, loading, failed.
7. Add integrity validation before the model is used.
8. Create a real engine implementation behind the existing abstraction.
9. Ensure inference runs off the main thread.
10. Keep one managed engine/session rather than constructing a new engine for every message.
11. Add a configuration/fallback path to `FakeIntelligenceEngine`.
12. Record model/device performance during testing.

## Deliverables

- Real LiteRT-LM-backed engine.
- Model download/load status.
- Failure and retry handling.
- A working fallback.
- A physical-device demo.
- Basic performance notes.

## Acceptance criteria

- Model can be downloaded and loaded on a supported physical Android device.
- A short test prompt returns generated text.
- The UI remains responsive during inference.
- Repeated requests work without creating an unbounded number of engine instances.
- Missing model or runtime failure does not discard input.
- The app does not falsely label fake-engine output as real model output.
- No model weights are bundled inside the APK.

## Out of scope

- Fine-tuning.
- Multiple model providers.
- Cloud inference.
- Multimodal image/audio inference.
- Building a custom model from scratch.

## Starter AI prompt

```text
I am implementing real on-device LLM inference in:
https://github.com/ashoknarayan/InstaTask

Inspect the current:
- core/ai/TaskIntelligenceEngine.kt
- core/ai/FakeIntelligenceEngine.kt
- core/ai/di/AiModule.kt
- app dependency configuration
- AndroidManifest.xml

Goal:
Integrate Qwen3-0.6B from:
https://huggingface.co/litert-community/Qwen3-0.6B

Use Google's LiteRT-LM Android Kotlin API:
https://developers.google.com/edge/litert-lm

Important:
- Keep the existing TaskIntelligenceEngine abstraction.
- Do not put inference code in Compose screens.
- Do not bundle model weights inside the APK.
- Download to app-private storage.
- Run model loading and inference off the main thread.
- Reuse a managed engine/session.
- Keep FakeIntelligenceEngine as a fallback.
- Do not lose user input when model loading/inference fails.
- Check the exact runtime version required by the selected .litertlm artifact.
- Do not invent API names. Read the official documentation and current
  sample code for the exact LiteRT-LM version before implementing.

First give me an implementation plan and list of files to change.
Then implement in small steps and run the relevant Gradle build.
```

---

# ISSUE 03 — Build reliable brain-dump understanding and structured task extraction

**Priority:** P0 / Core product  
**Suggested owner:** AI extraction lead  
**Suggested team:** Lead + one junior for fixtures/tests  
**Sprint target:** Day 3–5  
**Dependencies:** Issues 01 and 02 (must also work through fallback engine)

## Problem

A user should be able to write naturally. They should not need to manually format a list of tasks.

The current fake engine uses keyword heuristics. It does not reliably understand goals, deadlines, task updates, and ordinary conversation. It may confuse a general statement with a task or mark something complete incorrectly.

## Expected result

Given a brain dump, the app should produce structured candidate information:

- Goals.
- Tasks and subtasks.
- Deadlines, if explicitly stated or safely normalized.
- Estimated duration, if stated or clearly inferable.
- Priority/urgency.
- Preferred time period.
- Dependencies, if clear.
- Updates to existing tasks.
- Completion statements.
- Clarification questions.
- A short explanation of what was understood.

Example input:

"I have an exam next Friday. I need to finish two assignments, revise three chapters, and spend one hour every day on my project. I am free mostly in the evenings."

Expected extraction:
- Goal: Prepare for the exam.
- Task: Finish assignment 1.
- Task: Finish assignment 2.
- Tasks: Revise chapters 1–3.
- Recurring task: Work on project for one hour daily.
- Preferred time: Evening.
- Deadline: Next Friday, interpreted using the current date and timezone.
- Clarification: Which subject/exam? Are assignment deadlines different?

## Solution path

1. Define a strict structured response schema with Issue 01 owner.
2. Create prompt templates for extraction and clarification.
3. Ask the LLM for JSON matching the schema.
4. Parse using Kotlin serialization or another existing project-standard parser.
5. Validate required fields, lengths, dates, and enum values.
6. Reject malformed or unsupported output.
7. Never invent a deadline if none was supplied.
8. Distinguish new tasks from updates to existing tasks.
9. Require explicit evidence before completing a task.
10. Use deterministic date normalization and application-side validation.
11. Add representative test cases, including ambiguous and misleading language.
12. Make the extraction engine work through both the real model and fallback implementation.

## Deliverables

- Structured extraction schema.
- Prompt templates.
- Parser and validator.
- Test fixture set.
- Clarification-question behavior.
- Human-readable extraction summary.

## Acceptance criteria

- A brain dump produces structured candidate data.
- General thoughts are not automatically converted into tasks.
- "I am not done with the assignment" does not mark it complete.
- The word "done" in an unrelated sentence does not complete a task.
- Missing dates remain missing instead of being invented.
- Ambiguous input triggers clarification.
- Invalid JSON does not crash the app or discard the original message.
- Duplicate tasks are not created just because the same brain dump is processed twice.

## Starter AI prompt

```text
I am working on the AI extraction pipeline in InstaTask:
https://github.com/ashoknarayan/InstaTask

Inspect the current TaskIntelligenceEngine, FakeIntelligenceEngine,
domain models, Room entities, and worker flow.

We need to turn natural-language brain dumps into structured productivity data.

The app must identify:
- Goals
- Tasks and subtasks
- Deadlines
- Duration estimates
- Priority
- Preferred time
- Dependencies
- Updates to existing tasks
- Completion statements
- Clarification questions

Requirements:
1. Use a strict structured output schema.
2. Validate all model output before it reaches the database.
3. Never invent dates or facts.
4. Do not mark a task complete without explicit evidence.
5. Distinguish new tasks from updates to existing tasks.
6. Handle malformed JSON.
7. Keep the original user input.
8. Support the existing fake engine as a fallback.
9. Add unit tests for ambiguous and adversarial wording.

First inspect the current implementation and propose the smallest compatible design.
Do not rewrite unrelated modules.
```

---

# ISSUE 04 — Complete Talk With Me as a real assistant conversation

**Priority:** P0 / Core product  
**Suggested owner:** Chat lead  
**Suggested team:** Lead + one Compose/UI junior  
**Sprint target:** Day 3–5  
**Dependencies:** Issues 01 and 03

## Problem

Talk With Me currently saves user messages, but the user does not receive a meaningful assistant response. A text input that silently triggers a background worker is not a usable conversational assistant.

## Expected result

The chat should support this interaction:

User: "I have an exam next Friday and two assignments pending."

Assistant: "I understood that you are preparing for an exam and have two assignments pending. Which subject is the exam for? Do the assignments have separate deadlines?"

User: "It is Digital Signal Processing. Both assignments are due on Wednesday."

Assistant: "Got it. I can create a preparation plan with both assignments due Wednesday and exam revision before Friday. Would you like me to generate it?"

The exact response can vary, but the interaction must be clear and useful.

## Solution path

1. Inspect `TalkViewModel`, `TalkWithMeScreen`, `ChatMessageEntity`, and the batch worker.
2. Display both user and assistant messages.
3. Add a visible processing state for an unanswered message.
4. Connect chat submission to the extraction service.
5. Persist assistant responses locally.
6. Display clarification questions and allow the user to answer them.
7. Preserve the conversation across navigation and process restart.
8. Prevent duplicate assistant responses when a worker retries.
9. Show a retry action when processing fails.
10. Keep the input available while a previous message is processing, if the flow supports queued messages safely.

## Deliverables

- User/assistant message display.
- Processing indicator.
- Assistant response persistence.
- Clarification question/answer flow.
- Error and retry states.

## Acceptance criteria

- User messages and assistant responses appear in chronological order.
- The assistant responds after successful processing.
- The app does not show a fake success response before the underlying operation succeeds.
- Clarification questions can be answered.
- Conversation history survives app restart.
- Failed processing preserves the user's message and provides retry.

## Starter AI prompt

```text
I am working on Talk With Me in the InstaTask Android repository:
https://github.com/ashoknarayan/InstaTask

Inspect:
- feature/chat
- ChatMessageEntity
- TalkViewModel
- InterSessionBatchWorker
- TaskIntelligenceEngine

Current issue:
The app stores user messages, but it does not provide a complete assistant
conversation.

Implement a usable conversation flow:
- Show user and assistant messages.
- Show processing state.
- Produce assistant replies based on actual extraction results.
- Ask clarification questions when information is missing.
- Persist assistant replies.
- Preserve history after app restart.
- Support retry after processing errors.
- Avoid duplicate replies on worker retries.

Use the existing architecture and Room source of truth.
Do not put model inference directly inside a Composable.
Do not hardcode pretend assistant responses.

First map the current message lifecycle, then propose the smallest changes.
```

---

# ISSUE 05 — Generate, review, edit, and approve productivity plans

**Priority:** P0 / Core product  
**Suggested owner:** Planning lead  
**Suggested team:** Lead + one UI/domain junior  
**Sprint target:** Day 4–6  
**Dependencies:** Issues 01 and 03

## Problem

A productivity app must do more than produce a Markdown plan card. The user needs to understand, review, and approve the plan before it becomes their active work.

## Expected result

After submitting a goal, the user can:
- See a proposed plan.
- Read the steps in order.
- Understand estimated time and deadlines where available.
- See assumptions and missing information.
- Edit task titles or dates.
- Remove irrelevant steps.
- Regenerate the plan.
- Approve it.
- Find the approved plan later.
- Track progress as tasks are completed.

## Solution path

1. Inspect `PlanEntity`, `PlanStep`, `PlanMarkdownFormatter`, and existing parent-plan advancement logic.
2. Agree on the distinction between a proposed and active plan.
3. Generate a draft plan from validated extraction results.
4. Show the plan in a review screen or review card.
5. Support editing/removing/reordering steps at a basic level.
6. Let the user approve or discard the proposal.
7. Create linked tasks only when the user approves.
8. Keep the plan and tasks linked.
9. Update plan progress when tasks are completed.
10. Preserve completed steps when a plan is edited.
11. Add a clear state for completed/archived plans.

## Deliverables

- Proposed plan presentation.
- Edit and approval flow.
- Linked task creation.
- Plan progress display.
- Basic plan history/access.

## Acceptance criteria

- A generated plan is not silently activated before approval.
- Approving a plan creates linked tasks.
- Editing a plan does not erase unrelated completed work.
- Completing a linked task updates plan progress.
- The user can reopen an active plan.
- Invalid or empty plans cannot be approved.

## Starter AI prompt

```text
I am implementing plan generation and approval in InstaTask:
https://github.com/ashoknarayan/InstaTask

Inspect:
- PlanEntity and PlanStep
- TaskEntity
- PlanMarkdownFormatter
- existing plan advancement logic
- feature/feed
- feature/chat

We need a user-controlled plan workflow:
brain dump -> extracted goal/tasks -> proposed plan -> review/edit ->
approve -> linked tasks -> progress tracking.

Please:
1. Reuse the current plan/task entities wherever possible.
2. Identify the minimum state changes required for proposed vs active plans.
3. Design a simple review and edit UI.
4. Create linked tasks only after explicit approval.
5. Preserve completed progress when a plan is edited.
6. Ensure task completion updates the parent plan.
7. Add tests for approval, editing, and plan advancement.

Do not redesign the database without checking with the shared contract owner.
First inspect and propose the implementation steps.
```

---

# ISSUE 06 — Build a proper task management screen

**Priority:** P0 / Core product  
**Suggested owner:** Task management lead  
**Suggested team:** Lead + one Compose junior  
**Sprint target:** Day 4–6  
**Dependencies:** Issues 01 and 05

## Problem

Users must not be forced to find all their work by scrolling through reels. Tasks need a dedicated place where the user can see and manage their workload.

## Expected result

A simple task management destination with:
- Active tasks.
- Upcoming tasks.
- Overdue tasks.
- Completed tasks.
- Task details.
- Parent plan/goal association.
- Due date and estimated duration where available.
- Priority.
- Edit, reschedule, complete, reopen, and delete actions.

Do not build a complicated project-management application. The goal is a clear personal task list.

## Solution path

1. Inspect the existing `TaskEntity` and DAO queries.
2. Add the minimum missing DAO observation/query methods.
3. Create a Compose task-list destination.
4. Group tasks by status or due date.
5. Provide a simple task detail/edit interaction.
6. Support manual task creation.
7. Support completion/reopening/rescheduling.
8. Ensure changes update the feed and plan through Room Flows.
9. Add empty states for each section.
10. Add navigation from task to parent plan and related reel.

## Deliverables

- Task-list screen.
- Task detail/edit UI.
- Manual task creation.
- Task status actions.
- Navigation to linked plan.

## Acceptance criteria

- User can see all active tasks in one place.
- User can create a task without using AI.
- User can edit, reschedule, complete, and reopen a task.
- Task changes appear in the feed and plan.
- Overdue and completed tasks are distinguishable.
- Empty task list provides a useful action.

## Starter AI prompt

```text
I am implementing the task management feature in InstaTask:
https://github.com/ashoknarayan/InstaTask

Inspect:
- TaskEntity
- InstaTaskDao
- feature/feed
- app navigation
- PlanEntity and existing plan links

The app currently relies too much on the vertical feed.
We need a dedicated task management screen.

Required:
- Active/upcoming/overdue/completed task sections.
- Task title, due date, priority, estimated duration where available.
- Create task manually.
- Edit and reschedule.
- Complete and reopen.
- Delete with confirmation.
- Open the parent plan.
- Reactive updates using Room Flow.

Keep the UI simple and consistent with the current Compose design.
Do not introduce a second task database or duplicate domain model.
First inspect the current DAO and navigation, then implement.
```

---

# ISSUE 07 — Make the productivity feed recommend useful next actions

**Priority:** P0 / Main experience  
**Suggested owner:** Feed lead  
**Suggested team:** Lead + one UI junior  
**Sprint target:** Day 4–6  
**Dependencies:** Issues 01, 05, and 06

## Problem

The feed is the main screen, but a feed full of arbitrary generated cards is not necessarily productive. It must help the user answer: "What should I do now?"

## Expected result

The feed should prioritize:
1. The current active focus task, if one exists.
2. The next task from an active plan.
3. Urgent or overdue tasks.
4. Upcoming tasks.
5. Relevant plan progress.
6. Occasional useful reflection or motivational content.

The user should be able to:
- Open a task.
- Start its focus session.
- Open its parent plan.
- Complete or dismiss an item where appropriate.
- Refresh recommendations.
- Navigate to chat, tasks, and Vault.

## Solution path

1. Inspect `FeedRanker`, `FeedOrdering`, `InterSessionBatchWorker`, and `FeedScreen`.
2. Use actual task/plan fields for ranking.
3. Remove arbitrary ranking jitter from the user-visible ordering.
4. Define a small, explainable ranking policy.
5. Ensure completed tasks are not repeatedly recommended.
6. Avoid duplicate cards for the same task.
7. Add an empty state with a clear "Tell InstaTask what you want to do" action.
8. Add a proper loading state and recoverable error state.
9. Add navigation from reel to task/plan detail.
10. Ensure the feed reacts to task and plan updates.

## Deliverables

- Updated feed ordering.
- Useful empty/loading/error states.
- Task and plan navigation.
- Clear task actions.
- No repeated completed items.

## Acceptance criteria

- Feed's primary purpose is to recommend the next useful action.
- Active focus work is visible.
- Urgent tasks are not buried under motivational cards.
- Completed tasks disappear from active recommendations.
- Feed does not show an infinite spinner when empty.
- User can reach chat and task management easily.

## Starter AI prompt

```text
I am working on the InstaTask productivity feed:
https://github.com/ashoknarayan/InstaTask

Inspect:
- feature/feed
- FeedViewModel and FeedScreen
- FeedRanker
- FeedOrdering
- InterSessionBatchWorker
- current task/plan DAO queries

The feed must answer:
"What should I work on next?"

Prioritize:
- Active focus task
- Next actionable task in an active plan
- Urgent/overdue tasks
- Upcoming tasks
- Relevant plan progress

Requirements:
- Avoid random jitter and repeated cards.
- Completed tasks should not remain in active recommendations.
- Add useful empty, loading, and error states.
- Allow opening the task and parent plan.
- Keep Room as the source of truth.
- Do not create duplicate task records just to show feed cards.

First inspect the current ranking and explain how to improve it with minimal changes.
```

---

# ISSUE 08 — Finish the focus timer, session persistence, and reflection flow

**Priority:** P0 / Core execution loop  
**Suggested owner:** Focus/stopwatch lead  
**Suggested team:** Lead + one junior for UI and tests  
**Sprint target:** Day 4–6  
**Dependencies:** Issues 01 and 06

## Problem

The stopwatch is a valuable foundation, but users need a reliable focus workflow. They should not lose a session when navigating away or when Android recreates the app process.

## Expected result

The user can:
- Start a focus session from a task.
- See the current task and elapsed time.
- Pause and resume.
- Stop the session.
- Save the session against the correct task.
- Record a reflection.
- See total focused time on the task.
- Return to the app and recover the active session when supported by the saved state.

## Solution path

1. Inspect `StopwatchForegroundService`, `StopwatchState`, and `FeedViewModel`.
2. Inspect the current task focus-duration update.
3. Persist enough session state to recover after process death.
4. Use monotonic time for elapsed duration calculations.
5. Prevent double-counting across pause/resume/restart.
6. Add a persistent active-session indicator in the app.
7. Ensure notification permission and foreground-service behavior are handled.
8. Save completed session duration exactly once.
9. Open or offer a reflection flow after stopping.
10. Associate the reflection with the correct task/session.
11. Test process recreation and repeated stop events.

## Deliverables

- Reliable start/pause/resume/stop.
- Active timer indicator.
- Persisted session state/history.
- Correct task time accumulation.
- Reflection after a session.
- Notification/permission behavior.

## Acceptance criteria

- Timer continues correctly while navigating between screens.
- Pause/resume does not double-count time.
- Process restart does not silently lose a recoverable active session.
- Stopping saves duration exactly once.
- Correct task receives focus time.
- Reflection is associated with the correct task.
- Permission denial is handled gracefully.

## Starter AI prompt

```text
I am completing the focus timer workflow in InstaTask:
https://github.com/ashoknarayan/InstaTask

Inspect:
- core/media/StopwatchForegroundService.kt
- core/media/StopwatchState.kt
- TaskEntity
- InstaTaskDao
- FeedViewModel
- CommentEntity and reflection UI

We need a reliable task focus workflow:
start -> pause -> resume -> stop -> save time -> reflection.

Requirements:
- Persist active session state sufficiently to recover after process death.
- Use monotonic elapsed time calculations.
- Prevent double counting.
- Save focus duration exactly once.
- Associate the session with the correct task.
- Show an active session indicator across app screens.
- Handle notification permission and foreground service restrictions.
- Offer a reflection after stopping.

Do not replace the current service architecture without a strong reason.
Inspect the current implementation first and propose minimal changes.
Add tests for pause/resume, process recovery, and repeated stop.
```

---

# ISSUE 09 — Make persistence, background processing, and data recovery safe

**Priority:** P0 / Release blocker  
**Suggested owner:** Reliability/database lead  
**Suggested team:** Lead + one testing/database junior  
**Sprint target:** Day 2–7, with final verification by Day 9  
**Dependencies:** Issue 01; coordinate with every team changing entities

## Problem

The app stores important personal data. A user must not lose their goals, plans, tasks, messages, or focus history because a background worker retries or the app is closed.

The current low-level design documents destructive migration fallback and some worker retry/idempotency risks.

## Expected result

- Original brain dumps are preserved.
- Failed background processing can be retried.
- Worker retries do not create duplicate tasks/plans/reels.
- Important state survives process death.
- Database upgrades do not silently erase user data.
- The user can export basic productivity data.

## Solution path

1. Audit all Room entities, DAO writes, and WorkManager processing.
2. Identify which operations must be idempotent.
3. Use stable IDs or source-message references to prevent duplicate generated records.
4. Ensure processed flags are committed consistently with resulting data.
5. Ensure queued input remains available after failures.
6. Persist active stopwatch state with Issue 08 owner.
7. Remove destructive migration behavior for the release path.
8. Add the required migration(s) for schema changes made during this sprint.
9. Add basic export of goals/plans/tasks/reflections to a documented local format, if feasible within the sprint.
10. Test process death, retry, duplicate submission, and database upgrade.

## Deliverables

- Idempotent worker processing.
- Safe schema migration for the V1 schema.
- Retry/recovery behavior.
- Basic local data export.
- Reliability test cases.

## Acceptance criteria

- Reprocessing the same input does not create duplicate tasks or plans.
- Worker failure does not discard the original user input.
- Processed state and generated records remain consistent.
- App restart preserves important data.
- Database upgrade does not intentionally wipe user data.
- Exported data can be opened and inspected.

## Starter AI prompt

```text
I am responsible for reliability and persistence in InstaTask:
https://github.com/ashoknarayan/InstaTask

Inspect:
- core/database
- InstaTaskDao
- DatabaseModule
- InterSessionBatchWorker
- ConstrainedWebSearchWorker
- StopwatchState and StopwatchForegroundService
- current Room migration configuration

The app is offline-first and stores important personal productivity data.

We need:
- Idempotent background processing.
- No duplicate tasks/plans after retries.
- Original inputs preserved after failure.
- Correct processed flags.
- Safe Room migration instead of destructive data loss.
- Important state survives app restart.
- Basic local data export if feasible.

Do not change shared entities without coordinating with the contract owner.
First identify concrete data-loss and duplicate-processing risks in the current code.
Then propose and implement the smallest safe fixes with tests.
```

---

# ISSUE 10 — Onboarding, app navigation, settings, and first-use experience

**Priority:** P0 / Usability  
**Suggested owner:** UX/navigation lead  
**Suggested team:** Lead + one Compose junior  
**Sprint target:** Day 4–7  
**Dependencies:** Issue 01

## Problem

A new user should not need a developer to explain how to use InstaTask. The first-use experience should make the main workflow obvious.

## Expected result

A first-time user should understand:
- What InstaTask does.
- Where to enter a brain dump.
- Where to find tasks.
- Where to see plans.
- How focus tracking works.
- What happens locally and when network access is requested.

Basic onboarding should be short and skippable.

The app should provide clear navigation to:
- Feed.
- Talk With Me.
- Tasks.
- Vault.
- Settings.

Settings should provide:
- Model status (downloaded/not downloaded/failed).
- Model download/retry/remove action, as supported by the AI team.
- Basic personal context editing, if implemented.
- Data export/clear controls, coordinated with Issue 09.
- Privacy and network explanation.

## Solution path

1. Inspect `InstaTaskNavHost` and existing bottom navigation.
2. Agree on a simple navigation structure with feed/chat/task/vault.
3. Add first-launch onboarding with a skip option.
4. Explain the brain-dump-to-plan workflow.
5. Add a lightweight personal context screen only for information that improves planning.
6. Add settings screen.
7. Connect model status to the AI team's model manager.
8. Connect export/clear controls to the reliability team.
9. Add empty states and basic accessibility labels.
10. Test first launch and returning-user launch.

## Deliverables

- Short onboarding.
- Clear app navigation.
- Settings screen.
- Model status display.
- Privacy/network explanation.
- Useful first-use empty states.

## Acceptance criteria

- A new user can understand the app without developer guidance.
- Onboarding can be skipped.
- Main destinations are reachable in a predictable way.
- Settings does not display fake model status.
- Destructive data actions require confirmation.
- Returning users are not forced through onboarding repeatedly.

## Starter AI prompt

```text
I am working on onboarding, navigation, and settings for InstaTask:
https://github.com/ashoknarayan/InstaTask

Inspect:
- app/navigation/InstaTaskNavHost.kt
- MainActivity
- feature/feed
- feature/chat
- feature/vault
- current theme and Compose UI conventions

We need a simple first-use experience for a productivity app.

The user must quickly understand:
- Enter a brain dump in Talk With Me.
- Review the generated plan.
- Manage tasks.
- Use the feed to decide what to do next.
- Start a focus session.
- Find saved content in Vault.

Add navigation for Feed, Chat, Tasks, Vault, and Settings.
Add short skippable onboarding and useful empty states.
Settings should show actual model status and explain local/network behavior.
Coordinate model controls and data export with the relevant feature owners.

Do not redesign all UI styling. Reuse current Compose patterns.
First inspect current navigation and propose the smallest clean implementation.
```

---

# ISSUE 11 — End-to-end integration, test pass, and release candidate

**Priority:** P0 / Release blocker  
**Suggested owner:** Integration/release lead  
**Suggested team:** All issue leads contribute; one person owns the final checklist  
**Sprint target:** Days 8–10  
**Dependencies:** All P0 issues

## Problem

Features can work independently but still fail when connected. The app must be tested as one complete user journey.

## Expected result

A fresh installation can complete the full productivity loop without developer intervention.

## Solution path

1. Freeze new feature scope at the end of Day 7.
2. Merge all completed feature branches into the integration branch.
3. Resolve shared model/database conflicts with the contract owner.
4. Run the app from a fresh install.
5. Test the full brain dump -> plan -> task -> focus -> reflection journey.
6. Test model unavailable/fallback behavior.
7. Test offline operation.
8. Test process restart and background worker retry.
9. Test at least two physical Android devices if available.
10. Fix release-blocking issues before cosmetic polish.
11. Produce a release APK and short demo recording.

## Deliverables

- Integrated release candidate.
- End-to-end test report.
- Known issues list.
- APK.
- Demo video or screen recording.

## Acceptance criteria

- All P0 acceptance criteria pass.
- No crash in the primary user journey.
- No known data-loss issue in the primary flow.
- Model failure/fallback path works.
- No fake success messages.
- Build and relevant tests pass.
- Release APK installs and launches on target devices.

## Starter AI prompt

```text
I am the integration/release owner for InstaTask:
https://github.com/ashoknarayan/InstaTask

Inspect the merged repository and current build/test setup.

We need to verify the complete V1 journey:
1. Fresh install and onboarding.
2. Submit a brain dump.
3. AI extraction or fallback extraction.
4. Assistant response/clarification.
5. Generate and approve plan.
6. Create and manage tasks.
7. Feed recommends a task.
8. Start/pause/resume/stop focus session.
9. Save focus duration and reflection.
10. Close and reopen the app.
11. Verify all data remains consistent.

Also test:
- Model unavailable.
- Offline mode.
- Invalid model output.
- Worker retry.
- Duplicate input.
- Empty states.
- Permission denial.
- Process recreation.

Do not make broad refactors during release testing.
Produce a prioritized bug list: release blocker, high, medium, low.
For each bug, give reproduction steps and expected vs actual behavior.
```

---

# 5. Optional issue — Vault usability improvements

**Priority:** P1 / Do only after P0 work is on track  
**Suggested owner:** Vault lead  
**Sprint target:** Day 6–7 if spare capacity exists  
**Dependencies:** Issue 01

## Problem

The current Vault has basic Starred and Liked tabs, but users need to find saved information and navigate back to the original task or plan.

## Expected result

- Search saved content.
- Filter by saved type.
- Open the original task or plan.
- Remove a bookmark without deleting the underlying productivity item.
- Show a useful empty state.

## Solution path

1. Inspect `feature/vault` and current DAO Flows.
2. Add search/filter UI.
3. Add navigation to linked task/plan.
4. Preserve the difference between liking and starring.
5. Add empty states and tests.

## Acceptance criteria

- User can find a saved item.
- Removing a star does not delete the task or plan.
- Linked content opens correctly.
- Empty Vault explains how to save something.

## Starter AI prompt

```text
Inspect the current InstaTask Vault implementation:
https://github.com/ashoknarayan/InstaTask

The Vault currently supports Starred and Liked content.
Improve it with:
- Search.
- Basic filters.
- Navigation to original task/plan.
- Clear empty states.
- Safe unstar/unlike behavior.

Keep liking and starring independent.
Do not delete underlying productivity data when removing a bookmark.
Reuse existing DAO Flows and Compose patterns.
Implement only after the P0 sprint work is stable.
```

---

# 6. Seven-day execution calendar

This is the proposed schedule for feature development. The leads should adjust the exact assignment based on team size, but the integration milestones should remain fixed.

| Day | Team-wide target | Required outcome |
|---|---|---|
| Day 1 | Contract, repo walkthrough, issue assignment | Shared data contracts accepted; branches and owners established |
| Day 2 | AI model prototype; database/reliability audit; UI skeletons | Model runs on a physical device or fallback plan is confirmed; main screens compile |
| Day 3 | Extraction, chat, task/plan foundations | Brain dump produces structured output; assistant response flow is connected |
| Day 4 | Plan review, task list, feed, focus workflow | Main screens and user interactions are connected to real data |
| Day 5 | AI integration and core flow completion | Plan generation/approval and task creation work end to end |
| Day 6 | Focus, reflection, persistence, onboarding | User can execute tasks and preserve progress |
| Day 7 | Feature freeze and team demos | All P0 issues merged or have a clearly documented blocker and fallback |

## Daily team routine

Each issue owner should provide:

**Start of day**
- What is already working?
- What will be completed today?
- What dependency/blocker exists?

**End of day**
- Demo the current feature.
- Share branch/PR.
- List incomplete acceptance criteria.
- Identify any changes needed from another team.

Do not wait until Day 7 to integrate. Merge small working increments every day.

---

# 7. Days 8–10: Integration and release

These days are not extra feature-development days.

## Day 8 — Integration

- Merge all feature branches.
- Resolve shared contract and migration conflicts.
- Verify app navigation.
- Connect model, extraction, chat, planning, tasks, feed, and focus.
- Fix compile/build issues.
- Run the first full user journey.

## Day 9 — Reliability and device testing

- Test fresh install.
- Test app restart.
- Test offline operation.
- Test model download/load failure.
- Test fallback engine.
- Test duplicate submission and worker retry.
- Test timer pause/resume/recovery.
- Test at least two physical devices where possible.
- Fix release blockers.

## Day 10 — V1 demonstration

Demonstrate this exact scenario:

1. A new user opens InstaTask.
2. They enter: "I have an exam next Friday, two assignments due Wednesday, and I want to work on my personal project for an hour every evening."
3. InstaTask extracts the goal, tasks, and time constraints.
4. It asks for clarification if needed.
5. It generates a plan.
6. The user edits and approves the plan.
7. The tasks appear in the task list and feed.
8. The user starts a focus session for one assignment.
9. The user pauses, resumes, and stops it.
10. The user records that they completed half the assignment.
11. The app updates progress.
12. The user closes and reopens InstaTask.
13. The tasks, plan, and progress are still there.
14. The app recommends the next sensible action.

If this works reliably, the V1 objective has been met.

---

# 8. Scope decisions — what we will NOT build in this sprint

To make the 10-day target realistic, do not add these to the release-critical scope:

- AI-generated video reels.
- Cloud account/login system.
- Mandatory cloud LLM API.
- Multi-device synchronization.
- Social features or shared plans.
- Complex calendar integrations.
- Advanced productivity analytics.
- Multiple AI model choices.
- Fine-tuning or training a model.
- Sophisticated multi-agent workflows.
- Advanced vector database infrastructure.
- Audio library and mood music polish.
- Perfect recommendation personalization.

The existing Markdown reel approach is sufficient for V1.

---

# 9. Team issue assignment tracker

Copy this table into the team planning document and fill in names.

| Issue | Lead developer | Junior developers | Target day | Status |
|---|---|---|---|---|
| 01 Shared contracts |  |  | 1 | Not started |
| 02 On-device LLM |  |  | 5 | Not started |
| 03 Structured extraction |  |  | 5 | Not started |
| 04 Chat assistant |  |  | 5 | Not started |
| 05 Plan generation/approval |  |  | 6 | Not started |
| 06 Task management |  |  | 6 | Not started |
| 07 Productivity feed |  |  | 6 | Not started |
| 08 Focus and reflection |  |  | 6 | Not started |
| 09 Persistence/recovery |  |  | 7 | Not started |
| 10 Onboarding/settings |  |  | 7 | Not started |
| 11 Integration/release |  |  | 10 | Not started |
| Optional Vault |  |  | 7 if possible | Not started |

## How to divide work within an issue

Example: Issue 06 — Task management

- Lead developer: Understand existing task model, agree with contract owner, own integration and review.
- Junior developer A: Task-list UI and empty states.
- Junior developer B: Task detail/edit UI.
- Junior developer C: DAO/query tests and UI tests.

The lead must integrate these contributions into one working feature. Do not let each junior independently create a separate task model or navigation structure.

---

# 10. Final release checklist

The V1 is ready only when the team can check these items.

## Product flow

- [ ] New user understands the app.
- [ ] User can submit a natural-language brain dump.
- [ ] Original input is preserved.
- [ ] AI/fallback extracts structured goals and tasks.
- [ ] Ambiguous information can be clarified.
- [ ] Assistant replies are visible and persisted.
- [ ] User can review and approve a plan.
- [ ] Approved plan creates linked tasks.
- [ ] User can manage tasks outside the feed.
- [ ] Feed recommends a useful next action.
- [ ] User can start, pause, resume, and stop a focus session.
- [ ] Focus duration is saved correctly.
- [ ] User can record partial progress.
- [ ] Plan/task progress updates correctly.

## Reliability

- [ ] Important data survives app restart.
- [ ] Background retries do not duplicate tasks/plans.
- [ ] Failed processing does not lose the input.
- [ ] Model unavailable does not crash the app.
- [ ] Fallback is clearly identified.
- [ ] Database migration does not wipe user data.
- [ ] Empty/loading/error states are present.
- [ ] No infinite loading state in the main journey.

## Release

- [ ] Fresh install tested.
- [ ] At least two physical devices tested where possible.
- [ ] Debug/release build succeeds.
- [ ] Relevant unit tests pass.
- [ ] Primary end-to-end flow demonstrated.
- [ ] Known limitations documented.
- [ ] APK generated and installed successfully.

---

# 11. Message to the team: the standard we are aiming for

We are not trying to build every possible productivity feature in ten days.

We are trying to build one complete, reliable productivity experience.

A user should be able to tell InstaTask what they want to accomplish, get help converting it into a plan, execute the tasks, and continue making progress later.

Every issue should contribute directly to that journey.

**Do not optimize for the number of screens, classes, or AI features implemented. Optimize for whether a real person can use the feature successfully.**

A feature is complete only when it works with the rest of the app.

**Our target is a working V1 in 10 days, with the first 7 days dedicated to implementation and the final 3 days dedicated to integration, reliability, and release.**
