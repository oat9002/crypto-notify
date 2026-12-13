#!/usr/bin/env python3
"""PreToolUse hook for Edit/MultiEdit/Write: block edits that add comments to Scala code.

Code should explain itself through names and small functions. Comments that already exist
(in the replaced text, or in the file on disk for Write) are allowed to stay, so moving or
deleting commented code still works. scalafmt directives (// format: off|on) are allowed.

Exit 2 blocks the edit; stderr is shown to Claude.
"""

import json
import os
import re
import sys
from collections import Counter

CODE_SUFFIXES = (".scala", ".sbt")
SKIP_PARTS = ("/contracts/pancake/",)
ALLOWED = re.compile(r"^(format:\s*(off|on)|scalafmt:.*)$")


def comments(source: str) -> list[str]:
    """Return comment bodies in Scala source, skipping string and char literals."""
    found = []
    i, n = 0, len(source)
    while i < n:
        c = source[i]
        nxt = source[i + 1] if i + 1 < n else ""
        if c == "/" and nxt == "/":
            end = source.find("\n", i)
            end = n if end == -1 else end
            found.append(source[i + 2 : end])
            i = end
        elif c == "/" and nxt == "*":
            depth, j = 1, i + 2
            while j < n and depth:
                if source.startswith("/*", j):
                    depth, j = depth + 1, j + 2
                elif source.startswith("*/", j):
                    depth, j = depth - 1, j + 2
                else:
                    j += 1
            found.append(source[i + 2 : j - 2 if depth == 0 else j])
            i = j
        elif source.startswith('"""', i):
            end = source.find('"""', i + 3)
            i = n if end == -1 else end + 3
            while i < n and source[i] == '"':
                i += 1
        elif c == '"':
            j = i + 1
            while j < n and source[j] not in '"\n':
                j += 2 if source[j] == "\\" else 1
            i = j + 1
        elif c == "'" and re.match(r"'(\\.[^']*|[^'\\\n])'", source[i:]):
            i += re.match(r"'(\\.[^']*|[^'\\\n])'", source[i:]).end()
        else:
            i += 1
    normalized = []
    for body in found:
        text = " ".join(body.lstrip("*").replace("\n", " ").replace(" * ", " ").split())
        if text and not ALLOWED.match(text):
            normalized.append(text)
    return normalized


def added_comments(old: str, new: str) -> list[str]:
    return list((Counter(comments(new)) - Counter(comments(old))).elements())


def main() -> int:
    data = json.load(sys.stdin)
    tool = data.get("tool_name", "")
    params = data.get("tool_input", {}) or {}
    path = params.get("file_path", "")

    if not path.endswith(CODE_SUFFIXES) or any(p in path for p in SKIP_PARTS):
        return 0

    if tool == "Write":
        try:
            with open(path, encoding="utf-8") as f:
                old = f.read()
        except OSError:
            old = ""
        pairs = [(old, params.get("content", ""))]
    elif tool == "MultiEdit":
        pairs = [(e.get("old_string", ""), e.get("new_string", "")) for e in params.get("edits", [])]
    else:
        pairs = [(params.get("old_string", ""), params.get("new_string", ""))]

    added = [c for old, new in pairs for c in added_comments(old, new)]
    if not added:
        return 0

    root = os.environ.get("CLAUDE_PROJECT_DIR", "")
    rel = path[len(root) + 1 :] if root and path.startswith(root + "/") else path
    listed = "\n".join(f"  - {c[:120]}" for c in added[:10])
    print(
        f"Blocked by .claude/hooks/no-new-comments.py: this edit adds comments to {rel}:\n"
        f"{listed}\n"
        "This repo doesn't add comments in code. Remove them and make the code say it instead: "
        "a clearer name, a named value or a small function. Put the reasoning in the commit "
        "message or PR description. If an existing comment is now wrong, delete it rather than "
        "rewriting it.",
        file=sys.stderr,
    )
    return 2


if __name__ == "__main__":
    sys.exit(main())
