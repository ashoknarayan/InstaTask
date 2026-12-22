# InstaTask Contributor Onboarding Guide

Welcome to **InstaTask**! This document is the central onboarding guide for everyone joining the project—whether you were part of the initial kickoff or are joining at a later stage.

---

## 1. Introduction

### What This Document Is For

This guide brings together the team's early onboarding activities, repository setup steps, project overview, team roles, and contribution workflows in one place.

### Who Should Use It

- **New contributors** setting up the InstaTask repository for the first time.
- **Latecomers** who missed the initial team kickoff and want to catch up independently.
- **Existing team members** looking for a quick reference on workflows or responsibilities.

### How It Helps You Catch Up

Instead of relying entirely on teammates to repeat past instructions, you can follow this guide section by section to complete any pending onboarding tasks, configure your local development environment, understand how the app is structured, and start contributing through GitHub Issues and Pull Requests.

### How to Navigate This Guide

| Section | Focus |
| --- | --- |
| [2. Initial Team Activities](#2-initial-team-activities) | Team introductions, the pairing assignment, and instructions for latecomers |
| [3. GitHub Setup and Contribution Workflow](#3-github-setup-and-contribution-workflow) | Shared spreadsheet submissions, forking/cloning, branching, and the PR lifecycle |
| [4. Understanding the InstaTask Project](#4-understanding-the-instatask-project) | Starting with the README, exploring modules, and creating Data Flow & Logic Flow diagrams |
| [5. Team Structure and Responsibilities](#5-team-structure-and-responsibilities) | Manager, Senior Developer, and Junior Developer roles and rotational learning |
| [6. GitHub Issues, Pull Requests and Bug Handling](#6-github-issues-pull-requests-and-bug-handling) | Working with issues, minor changes, and the bug-handling rotation |
| [7. Next Steps for New Contributors](#7-next-steps-for-new-contributors) | Quick summary of what to complete first and how to keep this guide updated |

---

## 2. Initial Team Activities

When the team first came together, we started with two onboarding exercises designed to help everyone get acquainted and practice basic collaboration workflows before diving into the Android codebase.

### 2.1 Introduction Activity

To build familiarity across the team, contributors were asked to pair up and introduce **someone else** rather than writing their own bio. Each person interviewed a teammate, learned about their background and interests, and wrote that teammate's introduction in [Intro.md](./Intro.md).

Keeping [Intro.md](./Intro.md) updated remains important for future contributors: it serves as a lightweight team directory and gives every newcomer a low-risk first Pull Request to practice the Git and GitHub workflow.

### 2.2 Pairing Assignment

To decide who would interview whom during the initial activity, contributors were given a programming assignment to generate randomized pairings among the team.

> **Language flexibility:** You may solve this assignment in **any programming language** of your choice (for example, Python, Kotlin, Java, JavaScript, or C++).

#### Problem Statement

Write a function that takes a list of `N` candidate names and returns a list of pairings representing who asks whom for an introduction.

For example, in C++, the function signature and a sample return look like:

```cpp
vector<pair<string, string>> connector(const vector<string>& candidates)
```

- For input `{"Ashok", "Pranav", "Danish"}`, one valid output would be:
  `{{"Ashok", "Pranav"}, {"Pranav", "Danish"}, {"Danish", "Ashok"}}`

Your solution should include:

1. **Randomization:** Randomize the pairings so that running the code multiple times with the same input produces different pairings rather than a fixed output.
2. **Validity checks:** Ensure the generated pairings are valid—the assignment intentionally leaves you to figure out and enforce the validity constraints yourself.
3. **A tester function:** Write a separate **tester function** that takes a candidate list and a generated list of pairings and verifies whether the pairing is valid or not.

#### Purpose of the Assignment

Each generated pairing determines who asks whom for an introduction. For example:

```text
Ashok -> Arun
```

This means **Ashok** was responsible for asking **Arun** to share his introduction. Because the pairings are randomized, running the code again produces a different assignment.

#### Illustrative Example (Not Actual Team Records)

Suppose the input has 4 candidates: `Asha`, `Bilal`, `Chitra`, and `Dev`.

One run of the program might produce:

```text
Asha   -> Chitra
Bilal  -> Dev
Chitra -> Bilal
Dev    -> Asha
```

Running the program again would produce a different valid pairing, such as:

```text
Asha   -> Dev
Bilal  -> Chitra
Chitra -> Asha
Dev    -> Bilal
```

*(Note: These examples are purely illustrative and do not represent actual team pairings.)*

### 2.3 Introduction Format

When adding an introduction to [Intro.md](./Intro.md), follow the established Markdown template at the bottom of that file:

- Add a level-3 heading (`###`) with the person's name.
- Include the bullet fields used in the template:
  - **Roll Number**
  - **Fun / Interesting Fact**
  - **Hobbies & Interests**
  - **Author**
- End the entry with a horizontal rule (`---`).

Please check [Intro.md](./Intro.md) directly for the reference template and existing examples rather than duplicating entries here. Append new introductions to the end of [Intro.md](./Intro.md) in your Pull Request.

### 2.4 Instructions for Latecomers

If you joined after the initial kickoff, **you do not need to repeat the original team pairing activity**. Instead, you can catch up in two simple steps:

1. **Add your own introduction** directly to [Intro.md](./Intro.md) following the established format and examples in that file.
2. **Submit a link to your pairing assignment code** (in any programming language) through the shared contributor spreadsheet—see [Section 3.1](#31-adding-contributor-details-and-assignment-submissions).

---

## 3. GitHub Setup and Contribution Workflow

This section walks through registering your details, setting up the repository locally, working with branches, and submitting Pull Requests. It assumes you already have a GitHub account and Git installed on your machine.

### 3.1 Adding Contributor Details and Assignment Submissions

The team uses a shared Google Spreadsheet to collect contributor details and initial onboarding submissions:

- **Shared Contributor Spreadsheet:** [InstaTask Onboarding & Submissions Sheet](https://docs.google.com/spreadsheets/d/1qpmjKUJUiwvJwVXHfCrEyYGmTKsCH-LB2tk-L21nNiM/edit?gid=0#gid=0)

Please fill in your details in the appropriate columns of the spreadsheet:

| Submission Item | Purpose |
| --- | --- |
| **GitHub handle** | Allows maintainers and teammates to identify your forks, issues, and Pull Requests |
| **Data flow and logic flow diagrams** | Demonstrates your high-level understanding of how InstaTask moves data and executes operations (see [Section 4.2](#42-initial-project-understanding-assignment)) |
| **Pairing assignment code link** | Link to your solution (the pairing function and tester function, written in **any programming language**) |

Once you have submitted your GitHub handle, Data Flow & Logic Flow diagrams, and pairing assignment code link in the spreadsheet, you are ready to start working on GitHub Issues.

### 3.2 GitHub Repository Setup

Follow these steps to fork, clone, and build the project locally:

1. **Fork the main repository on GitHub:**
   - Open the main InstaTask repository at `https://github.com/ashoknarayan/InstaTask`.
   - Click **Fork** in the top-right corner to create your personal copy at `https://github.com/<your-github-username>/InstaTask`.

2. **Clone your forked repository to your computer:**

   ```bash
   git clone https://github.com/<your-github-username>/InstaTask.git
   cd InstaTask
   ```

   - `git clone` downloads your forked repository into a local `InstaTask` folder.
   - `cd InstaTask` moves your terminal into the project root.

3. **(Recommended) Connect the main repository as `upstream`:**

   ```bash
   git remote add upstream https://github.com/ashoknarayan/InstaTask.git
   git remote -v
   ```

   - Adding `upstream` lets you fetch and merge updates from the original repository later without losing track of your own fork (`origin`).

4. **Open the project in Android Studio:**
   - Launch **Android Studio** (configured with **JDK 17** and **Android SDK 36**, per [README.md](./README.md)).
   - Choose **Open** and select the cloned `InstaTask` root folder.

5. **Configure the environment and sync dependencies:**
   - Wait for **Gradle sync** to finish. Gradle automatically downloads the dependencies defined in [gradle/libs.versions.toml](./gradle/libs.versions.toml) using the wrapper included in the repository.
   - Make sure you have an Android device or emulator running **API 26 or newer** if you want to run the app.
   - Verify the build and unit tests from the terminal:

     ```bash
     # macOS / Linux
     ./gradlew :app:assembleDebug
     ./gradlew testDebugUnitTest
     ```

     ```powershell
     # Windows PowerShell / Command Prompt
     .\gradlew.bat :app:assembleDebug
     .\gradlew.bat testDebugUnitTest
     ```

   - V1 uses `FakeIntelligenceEngine` by default, so **no API key or AI model download is required** to build or run the app.

### 3.3 Branching Strategy

Every Pull Request must be developed on its own **separate branch** rather than directly on `main`.

#### Why You Should Not Modify `main` Directly

- Keeps your `main` branch clean and aligned with the main repository's `main` branch.
- Isolates each feature, bug fix, or documentation update so unrelated changes do not mix into one Pull Request.
- Makes it easy to work on multiple tasks simultaneously or discard an experiment without affecting stable code.

#### Common Branching Commands

1. **Make sure your `main` branch is up to date** (if you configured `upstream`):

   ```bash
   git checkout main
   git pull upstream main
   ```

   - `git checkout main` switches to your local `main` branch.
   - `git pull upstream main` downloads and merges the latest changes from the original repository.

2. **Create and switch to a new branch:**

   ```bash
   git checkout -b feat/your-task-name
   ```

   - `git checkout -b <branch-name>` creates a new branch and immediately switches to it. Choose a short, descriptive name (for example, `docs/add-intro` or `fix/feed-empty-state`).
   - To switch between existing branches later, run `git checkout <branch-name>` (or `git switch <branch-name>` in newer Git versions).

3. **Check modified files and commit your changes:**

   ```bash
   git status
   git add <file-or-directory>
   git commit -m "Describe what you changed and why"
   ```

   - `git status` shows which files are modified or untracked.
   - `git add` stages specific changes for the next commit.
   - `git commit -m "..."` saves a snapshot of staged changes to your current branch.

4. **Push your branch to your GitHub fork:**

   ```bash
   git push -u origin feat/your-task-name
   ```

   - `git push -u origin <branch-name>` uploads your local branch to your fork (`origin`) and sets up tracking so subsequent pushes only require `git push`.

### 3.4 Pull Request Workflow

Before walking through the steps, here is how the core Git and GitHub concepts fit together:

| Concept | What It Means |
| --- | --- |
| **Fork** | Your personal copy of the `ashoknarayan/InstaTask` repository hosted under your GitHub account |
| **Branch** | An independent line of development inside a repository used to isolate a specific task |
| **Commit** | A saved checkpoint of changes on a branch, accompanied by a descriptive message |
| **Pull Request (PR)** | A proposal on GitHub asking maintainers to review your branch and merge it into the target repository's `main` branch |

#### Contribution Lifecycle (Step by Step)

1. **Identify or receive a task** (from GitHub Issues, team coordination, or an onboarding task).
2. **Create a separate branch** from an up-to-date `main` branch—never commit task work directly to `main`.
3. **Implement the changes**, keeping modules isolated and following existing code patterns.
4. **Test the changes** locally (for code changes, run `./gradlew testDebugUnitTest` and `./gradlew :app:assembleDebug`).
5. **Commit and push the changes** to a branch in your fork (`origin`).
6. **Open a Pull Request** on GitHub from your fork's branch into `main` of `ashoknarayan/InstaTask`. Describe what changed and why, and include a screenshot or screen recording for UI changes (as requested in [README.md](./README.md) and [CONTRIBUTING.md](./CONTRIBUTING.md)).
7. **Request a review.** Note that [.github/CODEOWNERS](./.github/CODEOWNERS) specifies `@ashoknarayan` for pull request approval.
8. **Address review comments** by pushing additional commits to the same branch—the open Pull Request updates automatically.
9. **Obtain the required approval** from the reviewer/maintainer.
10. **Merge the PR** according to the team's process once approved and ready.

---

## 4. Understanding the InstaTask Project

### 4.1 Start with README.md

Your first technical stop in the repository should always be [README.md](./README.md). Reading it first gives you the verified baseline for building, testing, and navigating the codebase before you look at individual source files.

When reading [README.md](./README.md) and its linked guides, pay special attention to:

- **Project overview:** InstaTask is an offline-first Android productivity feed that turns user brain dumps and goals into Markdown-based task and plan reels. V1 ships with deterministic fake AI (`FakeIntelligenceEngine`) and placeholder local embeddings (`DeterministicTextEmbedder`).
- **Technologies and architecture:** Built with Kotlin, Jetpack Compose, Room (local source of truth), WorkManager, Hilt, and Media3 across a multi-module Gradle layout (`app`, `feature:feed`, `feature:chat`, `feature:vault`, and `core:model`, `core:database`, `core:ai`, `core:media`, `core:worker`).
- **Prerequisites & environment setup:** Android Studio with JDK 17, Android SDK 36, and an API 26+ device or emulator.
- **Build and test commands:** `./gradlew :app:assembleDebug` and `./gradlew testDebugUnitTest`.
- **Additional verified documentation:**
  - [README.md](./README.md) — Project overview, module layout, requirements, build commands, and starter issue tips
  - [CONTRIBUTING.md](./CONTRIBUTING.md) — Quick start, module summary, and PR checklist
  - [InstaTask-Low-Level-Design.md](./InstaTask-Low-Level-Design.md) — Detailed contracts, end-to-end flows, database schema, gaps, and contributor decision guide
  - [LICENSE](./LICENSE) — Apache License 2.0

### 4.2 Initial Project Understanding Assignment

As an initial technical onboarding task, contributors were asked to study the codebase from a high level and map out how it works:

1. Read and understand [README.md](./README.md).
2. Understand the project goals and technical prerequisites.
3. Explore the repository and Gradle module structure (also summarized in [InstaTask-Low-Level-Design.md](./InstaTask-Low-Level-Design.md)).
4. Understand the **data flow**.
5. Understand the **logic flow**.
6. Draw diagrams representing both the data flow and the logic flow.
7. Submit the completed diagrams through the [shared contributor spreadsheet](https://docs.google.com/spreadsheets/d/1qpmjKUJUiwvJwVXHfCrEyYGmTKsCH-LB2tk-L21nNiM/edit?gid=0#gid=0).

#### Data Flow Diagram vs. Logic Flow Diagram

Aim to understand the **overall system** first before diving into every individual function or file. Using two complementary diagrams helps communicate that understanding clearly:

| Aspect | Data Flow Diagram | Logic Flow Diagram |
| --- | --- | --- |
| **Primary focus** | **Where data goes** and how it changes shape | **What happens step by step** during an operation |
| **Shows** | How user input or external data enters the system, moves between modules/layers, and is stored, retrieved, transformed, and passed to the UI | How the app processes a user action or background job, the sequence of conditions/decisions, and how components collaborate to finish the operation |
| **InstaTask example** | Brain-dump text entering `:feature:chat`, being saved to Room in `:core:database`, read by `InterSessionBatchWorker` in `:core:worker`, transformed via `TaskIntelligenceEngine` in `:core:ai`, written back to Room, and emitted via DAO `Flow`s to `:feature:feed` | What happens step by step when a user submits a message, toggles a permission reel, or starts the focus stopwatch, including branches/conditions and worker triggers |

Drawing these diagrams helps you verify your mental model of the architecture and makes it much easier to discuss design ideas with reviewers.

---

## 5. Team Structure and Responsibilities

The team organizes collaboration around three core roles. Rather than acting as rigid silos, these roles help distribute work clearly while giving everyone broad experience.

### 5.1 Manager

- Understands client and product requirements.
- Coordinates overall development progress across the team.
- Helps organize, prioritize, and distribute work.
- Maintains alignment between requirements and what is actually implemented.

### 5.2 Senior Developers

- Focus on system design, module boundaries, and architecture.
- Evaluate security, reliability, and key technical decisions.
- Review Pull Requests and identify potential bugs, edge cases, or design problems.
- Create and organize GitHub Issues so tasks are clear and actionable.
- Guide and mentor other contributors.

### 5.3 Junior Developers

- Pick up available or assigned GitHub Issues.
- Make sure requirements are clear before writing code.
- Implement features and fix bugs following repository patterns.
- Write and run tests for their changes.
- Submit Pull Requests and address feedback from reviewers.

### 5.4 Rotational Learning

A core principle of the InstaTask team is that **these roles are rotational learning opportunities, not permanent labels**.

New contributors start by working on GitHub Issues as **Junior Developers** once they have submitted their GitHub handle, pairing assignment code link, and Data Flow & Logic Flow diagrams in the [shared contributor spreadsheet](#31-adding-contributor-details-and-assignment-submissions). From there, developer terms rotate **every five days** so everyone has the opportunity to take on both the **Senior Developer** and **Junior Developer** roles—covering both feature development and bug handling (see [Section 6.4](#64-bug-handling-rotation)).

Over time, contributors get hands-on experience with:

- Managing and coordinating development tasks.
- Making architectural and technical design decisions.
- Triaging bugs and reviewing other contributors' code.
- Implementing features and fixing bugs hands-on.

Rotating across responsibilities helps every team member understand the entire software development lifecycle—from gathering requirements to reviewing and shipping code.

---

## 6. GitHub Issues, Pull Requests and Bug Handling

### 6.1 Understanding GitHub Issues

A **GitHub Issue** is a tracked item on the repository's Issues tab used to describe a task, bug, or idea before work begins. Issues keep development organized, prevent duplicated effort, and create a shared record of why a change was made.

#### What a Useful Issue Should Contain

- A clear, specific title.
- Background context and what needs to be achieved (or observed vs. expected behavior for bugs).
- Relevant module(s) or reproduction steps.
- Any constraints, screenshots, or acceptance criteria.

#### When to Create an Issue

Create a GitHub Issue for:

- New features.
- Enhancements to existing behavior.
- Bugs or unexpected crashes/UI issues.
- Technical improvements (for example, refactoring, test coverage, or architecture updates).
- Tasks that require discussion, design alignment, or tracking across contributors.

### 6.2 Picking Up and Resolving Issues

Follow this workflow when working on a GitHub Issue:

1. **Browse available GitHub Issues** on the main repository (look for labels like `good first issue` or `help wanted` when starting out, as noted in [README.md](./README.md)).
2. **Understand the problem and expected outcome** by reading the issue description, comments, and relevant sections of [InstaTask-Low-Level-Design.md](./InstaTask-Low-Level-Design.md).
3. **Coordinate with the responsible person** (such as the issue creator, manager, or senior developer) if anything is unclear or needs assignment confirmation.
4. **Pick up the issue** according to the team's assignment process so others know it is being worked on.
5. **Create a separate branch** from `main` for that issue.
6. **Implement the solution** within the appropriate module(s).
7. **Test the changes** thoroughly (`./gradlew testDebugUnitTest`, `./gradlew :app:assembleDebug`, and manual verification on an emulator/device when applicable).
8. **Submit a Pull Request** referencing the issue in the PR description—for example, `Closes #12`—so GitHub links the PR to the issue and automatically closes it upon merge when supported.
9. **Address review comments** promptly.
10. **Obtain approval and merge** following the team's review process.

### 6.3 Minor Changes

Not every small fix requires creating a separate GitHub Issue beforehand. Minor, straightforward changes—such as fixing a small typo in documentation—can sometimes be submitted directly as a Pull Request.

However, keep these rules in mind:

- **Describe the change clearly** in the Pull Request title and description.
- **Do not bypass the normal review process**—every PR still goes through review and approval.
- **Ask first when unsure** whether a change is minor enough for a direct PR or should be tracked with an issue.

### 6.4 Bug-Handling Rotation

Maintaining app stability is just as important as building new features. Rather than using a separate weekly bug schedule, bug handling follows the team's **5-day Senior/Junior developer rotation** (see [Section 5.4](#54-rotational-learning)).

During each 5-day term, bug handling follows the same role responsibilities:

- **Senior Developers:**
  1. **Monitor and triage reported bugs** raised by teammates or logged in GitHub Issues.
  2. **Reproduce and document issues clearly**—capturing steps to reproduce, affected module or screen, expected vs. actual behavior, and logs/screenshots where helpful.
  3. **Review bugfix Pull Requests** and guide contributors on architectural or multi-module fixes.
- **Junior Developers:**
  1. **Pick up assigned or open bug issues** and confirm the reproduction steps locally.
  2. **Implement and test fixes** on a separate branch, adding unit tests when possible to prevent regressions.
  3. **Submit Pull Requests for review** using the standard PR workflow rather than pushing fixes directly.
  4. **Communicate blockers early**—if a bug is difficult, spans multiple modules, or cannot be resolved promptly, discuss it with the current Senior Developers or team so it does not stall.

Because developer terms rotate every five days, everyone gets regular experience on both sides of bug handling—investigating/reviewing and fixing/testing.

---

## 7. Next Steps for New Contributors

If you are joining InstaTask now, here is a quick summary of what to complete so you can check your progress and get started:

1. **Set up your fork and local build:** Fork `ashoknarayan/InstaTask`, clone your fork, configure `upstream`, open the project in Android Studio, and verify `./gradlew :app:assembleDebug` and `./gradlew testDebugUnitTest` ([Section 3.2](#32-github-repository-setup)).
2. **Add your introduction:** Append your introduction to [Intro.md](./Intro.md) on a separate branch and open a Pull Request ([Sections 2.3–2.4](#23-introduction-format)).
3. **Complete the onboarding assignments and spreadsheet:** Add your GitHub handle, a link to your pairing assignment code (including the tester function), and your Data Flow & Logic Flow diagrams to the [shared contributor spreadsheet](https://docs.google.com/spreadsheets/d/1qpmjKUJUiwvJwVXHfCrEyYGmTKsCH-LB2tk-L21nNiM/edit?gid=0#gid=0) ([Sections 2.2](#22-pairing-assignment), [3.1](#31-adding-contributor-details-and-assignment-submissions), [4.2](#42-initial-project-understanding-assignment)).
4. **Start working on issues (Junior Developer -> 5-day rotation):** Once all three spreadsheet submissions above are complete, you are ready to pick up GitHub Issues as a **Junior Developer** on feature/fix branches, and then participate in the 5-day Senior/Junior developer rotation ([Sections 5.3–5.4](#53-junior-developers) and [6.2](#62-picking-up-and-resolving-issues)).

### Keeping This Guide Up to Date

This onboarding guide is a collaborative living document. If you notice missing details, outdated steps, or helpful tips from your own setup experience, please submit a Pull Request to update `ONBOARDING.md`.
