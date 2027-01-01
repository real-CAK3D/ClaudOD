---
description: "Pair with ClawdOD on your phone: /clawdod:pair <address> <code>"
argument-hint: "<address> <code>"
allowed-tools: Bash(node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" *)
disable-model-invocation: true
---
Run `node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" pair $ARGUMENTS` and tell the person in one line whether it worked, or what it says to do.
