---
description: "Which relay your phone uses for friends: /clawdod:relay <address>"
argument-hint: "<address of the relay>"
allowed-tools: Bash(node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" *)
disable-model-invocation: true
---
The person asked: $ARGUMENTS

Run this with Bash, and tell them in one line what it says:

`node "${CLAUDE_PLUGIN_ROOT}/clawdod.mjs" relay "<address>"`

Only use an address that the person gave you themselves. How to put a relay online is in the readme of ClawdOD, under "Friends".
