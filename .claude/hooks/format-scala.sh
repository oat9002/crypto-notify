#!/usr/bin/env bash
# PostToolUse hook for Edit/Write/MultiEdit: run scalafmt on the edited Scala/sbt file.
# Uses the standalone scalafmt CLI (fast); sbt is too slow to start on every edit.
# Without the CLI it tells Claude once per session to run `sbt scalafmtAll` before finishing.
set -euo pipefail

input=$(cat)
file=$(jq -r '.tool_input.file_path // ""' <<<"$input")
session=$(jq -r '.session_id // "unknown"' <<<"$input")

case "$file" in
  *.scala | *.sbt) ;;
  *) exit 0 ;;
esac
case "$file" in
  */contracts/pancake/*) exit 0 ;;
esac
[[ -f "$file" ]] || exit 0

root="${CLAUDE_PROJECT_DIR:-$(pwd)}"
scalafmt=$(command -v scalafmt || true)
for candidate in "$HOME/.local/share/coursier/bin/scalafmt" "$HOME/Library/Application Support/Coursier/bin/scalafmt"; do
  [[ -z "$scalafmt" && -x "$candidate" ]] && scalafmt="$candidate"
done

if [[ -n "$scalafmt" ]]; then
  if ! out=$("$scalafmt" --config "$root/.scalafmt.conf" --non-interactive --quiet "$file" 2>&1); then
    # Usually a syntax error; let Claude see it but don't block.
    jq -n --arg msg "scalafmt failed on $file: $out" \
      '{hookSpecificOutput: {hookEventName: "PostToolUse", additionalContext: $msg}}'
  fi
  exit 0
fi

marker="${TMPDIR:-/tmp}/crypto-notify-scalafmt-missing-$session"
if [[ ! -e "$marker" ]]; then
  touch "$marker"
  jq -n '{hookSpecificOutput: {hookEventName: "PostToolUse", additionalContext:
    "The scalafmt CLI is not installed, so edited files were not formatted automatically. Run `sbt scalafmtAll` before you finish. (To enable auto-format: `cs install scalafmt`.)"}}'
fi
exit 0
