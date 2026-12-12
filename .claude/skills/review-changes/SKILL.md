---
name: review-changes
description: Local AI code review of crypto-notify changes against REVIEW.md, before pushing or opening a PR. Run as /review-changes [base-branch|commit-range|--staged].
disable-model-invocation: true
argument-hint: "[base (default origin/main) | A..B | --staged]"
---

# Review local changes

Target: `$ARGUMENTS` (empty means everything on this branch not in `origin/main`, plus uncommitted changes).

1. Work out the diff command:
   - empty: `git fetch origin main --quiet` (ignore failure), then `git diff origin/main...HEAD` and `git diff HEAD`
   - `--staged`: `git diff --cached`
   - a range `A..B` or `A...B`: `git diff <range>`
   - a branch or commit: `git diff <it>...HEAD` and `git diff HEAD`
   If the diff is empty, say so and stop.
2. Hand the review to the `code-reviewer` agent, so it sees the code with a fresh context rather than the reasoning that wrote it. Give it the diff command and any task context the user gave (goal, plan file). Don't pass it your own opinion of the change.
3. Show its findings to the user as returned.
4. Ask which findings to fix. Don't change code until the user says so. When fixing a bug finding, write a failing test first.
5. If the same kind of finding has come up before, suggest adding it to the "Things Claude gets wrong" section in `CLAUDE.md` or to `REVIEW.md`.
