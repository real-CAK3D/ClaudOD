---
description: "What Clawd wears on your phone for a project: /claudod:costume <part of the folder's path> <costume>"
argument-hint: "<part of the folder's path> <costume, such as pack/name>"
allowed-tools: Bash(node *)
---
Run `node "${CLAUDE_PLUGIN_ROOT}/claudod.mjs" costume $ARGUMENTS`, with quotes around a part that has spaces, and tell the person what it says in one line. Without arguments it lists what there is.
