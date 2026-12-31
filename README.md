# ClaudOD

**Claude On Deck**

Clawd lives on your phone's lock screen. When Claude Code needs you and you have left your computer, he peeks up from the bottom of the screen, looks around and knocks on the glass.

> **Early version (0.1.2).** It works on a Galaxy Z Fold, the only phone it has been tried on so far.

## What he does

- **Claude needs you:** he comes up, knocks and holds up a "!".
- **Claude is done:** a few hops and sparks, after work that took a minute or more.
- **Something went wrong:** he walks in with a broken laptop.
- **You answered:** if he is there, he waves and goes.

Locked, he has the whole screen. While you use the phone he peeks into a corner instead, in one of three sizes. Tap him to open the Claude app, or flick him away.

### A pest, but he takes a hint

| | When |
|---|---|
| Knocks | at once, then after 25, 45 and 90 seconds |
| No answer? You're busy | then after 10, 30 and 60 minutes |
| After that | only a quiet notification stays |

Flick him away and he goes straight to "busy". He waits out calls and Do Not Disturb, and in a pocket he only buzzes. If you'd rather, turn off **Be a pest**.

He doesn't come at all while you are at your computer, and he stops when you are back at it. (Knowing that works on Windows. Elsewhere he comes 20 seconds after Claude asks.)

## What you need

- An Android phone with Android 12 or newer
- [Tailscale](https://tailscale.com) on the phone and the computer
- Claude Code and [Node.js](https://nodejs.org) on the computer

## Set up

1. Build the app (below), install it, and follow its three steps.
2. In Claude Code on the computer:
   ```
   /plugin install claudod --marketplace real-CAK3D/ClaudOD
   ```
3. Press **Pair a computer** in the app and type what it shows, such as `/claudod:pair 100.x.y.z 123456`.
4. `/claudod:test` sends him over.

## Costumes

He wears what your Clawd wears: costumes in the format of [CAK3D_Claude](https://github.com/real-CAK3D/CAK3D_Claude), from `~/.claude/cak3d-clawd/costumes`. Pick one for a single chat, from within it, or for a project, by a part of its folder's path:

```
/claudod:costume chat pack/name
/claudod:costume my-project pack/name
```

With `off` instead of a costume it is undone.

If you have CAK3D_Claude, you needn't do any of that: what you pick in its wardrobe under **Costumes by folder and session** counts on the phone too. Only costumes from files can come along, not the ones that are built in. What counts first: the chat's own from here, the wardrobe's for the chat, the wardrobe's for the folder, the project's from here, and then what he wears everywhere.

## Privacy

- The computer sends the phone three things: what kind of thing happened, a scrambled id, and the costume. Never what you or Claude wrote, and not the project's name or folder.
- It goes straight from one to the other over your own Tailscale network. There is no server and no tracking.
- The phone listens on its Tailscale address only, and only to the computer you paired.
- On the computer, the plugin looks at how long ago the mouse or keyboard was touched, not at what was pressed. It keeps scrambled ids of what is waiting in `~/.claudod`, the phone's address and key, and what he wears where. If you have CAK3D_Claude, it looks up in there what you picked for him to wear.
- He never unlocks the phone and can't answer for you.

## Building

```
./gradlew :app:testDebugUnitTest :app:assembleRelease
node --test pc/test/
```

`-PonLoopback=true` makes a build for the emulator, which has no Tailscale. Never put that one on a phone.

## Thanks

Clawd's looks and the costume format come from [busy-clawd](https://github.com/samyin999/busy-clawd) by samyin999 (MIT, see [NOTICE](NOTICE)). The idea of a Clawd who sits beside you comes from [clawd-mochi](https://github.com/yousifamanuel/clawd-mochi) by Yousuf Amanuel.

A fan project, not made or endorsed by Anthropic. Claude and Clawd are Anthropic's.
