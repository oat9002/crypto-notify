#!/usr/bin/env bash
# PreToolUse hook for Bash: stop shell commands that read, source, copy or send the secret files
# (.env and src/main/resources/application.local.conf).
# Heuristic on purpose: it catches the common slip, not a determined workaround. It only looks at
# commands that take the file as an argument, so text that merely mentions ".env" (a commit
# message, a heredoc writing docs) is allowed.
set -euo pipefail

cmd=$(jq -r '.tool_input.command // ""')

# A secret file path: .env, .env.local, .env.<x>.local (not .env.sample), or application.local.conf
secret='(^|[[:space:]/"'\''=<])(\.env(\.local|\.[A-Za-z0-9_-]+\.local)?|application\.local\.conf)($|[[:space:]"'\'';|&)])'
# Commands that read or move file contents
readers='(^|[;&|(`[:space:]])(cat|less|more|head|tail|bat|grep|egrep|rg|ag|awk|sed|cut|sort|uniq|wc|diff|source|\.|cp|mv|scp|rsync|curl|wget|base64|xxd|od|strings|tee|vi|vim|nano|code|open|python3?|node|jq|envsubst|export|xargs|docker|tar|zip)[[:space:]]'

# Check each command segment separately, so `echo .env && ls` doesn't count as reading it.
while IFS= read -r segment; do
  if [[ "$segment" =~ $readers ]] && [[ "$segment" =~ $secret ]]; then
    echo "Blocked by .claude/hooks/protect-secrets-bash.sh: the command reads or copies .env or application.local.conf, which hold real API keys. Use .env.sample or application.conf to see which settings exist." >&2
    exit 2
  fi
  # Input redirection from a secret file: `< .env`
  if [[ "$segment" =~ \<[[:space:]]*(\./)?(\.env|.*application\.local\.conf)([[:space:]]|$) ]]; then
    echo "Blocked by .claude/hooks/protect-secrets-bash.sh: the command reads .env or application.local.conf, which hold real API keys." >&2
    exit 2
  fi
done < <(sed -E 's/(&&|\|\||;|\|)/\n/g' <<<"$cmd")

exit 0
