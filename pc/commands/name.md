---
description: "What a project is called on your phone: /clawdod:name <part of its path> <name>"
argument-hint: "<part of the project's path> <name> | off instead of a name"
allowed-tools: Bash(node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" *)
---
The person asked: $ARGUMENTS

Run one of these with Bash, and tell them in one line what it says:

- to name a project: `node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" name "<part of the project's path>" "<name>"`
- to have it go by its folder again: `off` in place of the name
- to see what the phone says for this chat: `node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" name`

If they give a name and nothing else, it is for the project they are in. A chat goes by the name it has in Claude Code: to change that, they rename the chat there.
