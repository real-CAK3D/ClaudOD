---
description: "What Clawd wears on your phone, for this chat or for a project: /clawdod:costume chat <costume>"
argument-hint: "chat <costume> | <part of the project's path> <costume> | off instead of a costume"
allowed-tools: Bash(node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" *)
---
The person asked: $ARGUMENTS

Run one of these with Bash, and tell them in one line what it says:

- for this chat: `node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" costume chat <costume>`
- for every chat in a project: `node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" costume "<part of the project's path>" <costume>`
- to undo either: `off` in place of the costume
- to see the costumes there are and what he wears here: `node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" costume`

If they name a costume and nothing else, it is for this chat. If they describe one, look at the list and take the one that fits.
