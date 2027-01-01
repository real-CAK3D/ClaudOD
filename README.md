# ClawdOD

**Clawd On Deck**

Clawd lives on your phone's lock screen. When Claude Code needs you and you have left your computer, he peeks up from the bottom of the screen, looks around and knocks on the glass.

![Clawd on the lock screen in the costume of his chat, nine of him at once, and in the corner with a notification](docs/clawds.png)

> **Early version (0.7.0).** The visits work on a Galaxy Z Fold, the only phone they have been tried on so far. The stand and friends have only been tested on a computer.

## What he does

- **Claude needs you:** he comes up, knocks and holds up a "!".
- **Claude is done:** a few hops and sparks, after work that took a minute or more.
- **Something went wrong:** he walks in with a broken laptop.
- **You answered:** if he is there, he waves and goes.

He wears the costume of the chat he comes from and says its name, with the project above it. If several chats have something for you, a Clawd comes for each of them, all at once: first those that need you, then what was done in the last half hour, until you touch one of them or that chat goes on.

Locked, he has the whole screen. While you use the phone he peeks into a corner instead, in one of three sizes. Up to nine come at once.

- **Tap him** to open his chat in the Claude app. That needs Remote Control on for the chat; without it the app just opens.
- **Hold him** to dress him.
- **Flick him away** if you are busy.

### In the notification bar

- **His icon** is at the top of the screen while he is on, and his notification says what Claude is at, in Claude's own words: "Percolating…", "Noodling…", "Hat-adjusting…", with the chats at work.
- **News pops up**, one notification for each chat, with Clawd in its costume. A tap opens that chat. They stay until you look at them, swipe them away, or the chat goes on.
- **Once more when you open the phone:** whoever came by while it was locked peeks up again in the corner, so you see who tapped on the glass.
- **Quiet for an hour** keeps him away. News still lands in the list.
- On Android 16 and newer, a small "2 busy" or "You!" can sit beside the clock. The phone decides whether it shows that. Android keeps the right side, by the battery, for itself.

### A pest, but he takes a hint

| | When |
|---|---|
| Knocks | at once, then after 25, 45 and 90 seconds |
| No answer? You're busy | then after 10, 30 and 60 minutes |
| After that | only a quiet notification stays, with the names |

Flick him away and he goes straight to "busy". He waits out calls and Do Not Disturb, and in a pocket he only buzzes. If you'd rather, turn off **Be a pest**.

He doesn't come at all while you are at your computer, and he stops when you are back at it. (Knowing that works on Windows. It should on a Mac and on Linux with GNOME or `xprintidle`, but nobody has tried it there yet. Where it can't be known, he comes 20 seconds after Claude asks.)

## On the stand

Half open a folding phone, or lean any phone against something, and press **Put him on the stand** (or hold his icon). He:

- types while Claude works
- waves with a "!" when Claude needs you, even if you are at your computer. Tap him to open his chat
- is glad when it is done, and falls asleep when nothing happens for ten minutes
- likes to be stroked

With more than one chat he shares the screen: he has one half, and on the other is a small Clawd for every chat, in its costume, that says how it is going. By himself he goes to the one that needs you, or else to one that is at work.

- **Tap a small one** to have him follow that chat, with its costume and its boss. Tap it again to let him choose. Hold it to dress it.
- **The eye** in the corner hides the small ones, and shows them again. If a hidden one needs you, there is a red "!" on it.

### Boss fight

When Claude runs your tests and some fail, a beetle turns up. Its health is the number of tests that fail. Every step Claude takes is a swing, every test that is fixed is a hit, and tests that break hit back. When all pass, it falls. He fights in the costume of the chat.

It reads pytest, Jest, Vitest, Mocha, Node's own tests, Cargo, Go, .NET and Gradle, and only the tests that Claude runs. A run of only some of the tests can't beat a boss that came from all of them.

The screen stays on while something goes on, or on a charger. Asleep he is dim, and off the charger the screen then goes out as usual.

## What you need

- An Android phone with Android 12 or newer
- [Tailscale](https://tailscale.com) on the phone and the computer
- Claude Code and [Node.js](https://nodejs.org) on the computer

## Set up

1. Build the app (below), install it, and follow its three steps.
2. In Claude Code on the computer:
   ```
   /plugin install clawdod --marketplace real-CAK3D/ClawdOD
   ```
3. Press **Pair a computer** in the app and type what it shows, such as `/clawdod:pair 100.x.y.z 123456`.
4. `/clawdod:test` sends him over.

You can pair more than one computer: do the same on each. He then says which one a chat is on, and each can be forgotten by itself.

## Costumes

He wears what your Clawd wears: costumes in the format of [CAK3D_Claude](https://github.com/real-CAK3D/CAK3D_Claude), from `~/.claude/cak3d-clawd/costumes`. Pick one for a single chat, from within it, or for a project, by a part of its folder's path:

```
/clawdod:costume chat pack/name
/clawdod:costume my-project pack/name
```

With `off` instead of a costume it is undone.

If you have CAK3D_Claude, you needn't do any of that: what you pick in its wardrobe under **Costumes by folder and session** counts on the phone too. Only costumes from files can come along, not the ones that are built in. What counts first: the chat's own from here, the wardrobe's for the chat, the wardrobe's for the folder, the project's from here, and then what he wears everywhere.

### On the phone

Hold a Clawd to dress him for his chat or for the whole project, in a costume from your computers or in a hat, clothes and an extra of different ones. That counts on the phone only, and there it comes before all of the above.

## Friends

See each other's Clawds. A friend sees only the chats that you pick for them: the names of the chat and its project, his costume, and whether he works, waits or is done. Nothing of what is written, and nothing at all until you pick one.

1. In the app, press "Friends", write what friends call you, and press "Invite a friend". The link is good for one person and one day.
2. They open it on their phone and press "Accept".
3. Both phones show six digits. Call each other and compare them. If they are the same, press "It is the same: be friends". If not, say no: somebody may be in between.

"Stop all sharing" and "Remove" count at once.

### The relay

Messages go from phone to phone over a small relay, which one of you puts online. It fits in the free plan of Cloudflare. Who is invited needs none.

1. In the folder `relay`: `npm install`, then `npx wrangler login`, which opens your browser, then `npx wrangler deploy`. It says the address.
2. At once, in Claude Code: `/clawdod:relay <address>`. The first phone that comes gets in, and after that only who has an invitation.

The messages are locked on your phone and opened on your friend's (P-256, HKDF, AES-GCM), so the relay can't read them. Comparing the six digits is what makes sure of that: each phone is held to its part of them before it learns the other's, so nobody in between can try until they fit. It can see that two mailboxes talk, when, and how much. What nobody fetched is thrown away after about an hour.

## Names

A chat goes by the name it has in Claude Code, so rename it there if you like. A project goes by its folder, or by what you call it:

```
/clawdod:name my-project My Project
```

With `off` instead of a name it goes by its folder again. Anyone who sees your lock screen can read the names. Turn off **Words on the lock screen** in the app if you don't want that.

## Privacy

- The computer sends the phone what kind of thing happened, scrambled ids, the costume, the names of the project and the chat, and how many tests fail. Also what the computer is called, your costume files, and the id by which the Claude app finds the chat, which is of no use without your account. While he isn't on the stand, it only says that Claude began, needs you or is done. Never what you or Claude wrote, except that Claude Code may name a chat after its first words, and not the folder's path.
- It goes straight from one to the other over your own Tailscale network. There is no server and no tracking.
- The phone listens on its Tailscale address only, and only to the computers you paired.
- On the computer, the plugin looks at how long ago the mouse or keyboard was touched, not at what was pressed. When Claude runs tests, it looks for the number that failed, and keeps only that. It looks up the chat's name in Claude Code's own files, and takes nothing else from there. It keeps scrambled ids of what is waiting in `~/.claudod`, the phone's address and key, what he wears where, and what you call your projects. If you have CAK3D_Claude, it looks up in there what you picked for him to wear.
- With Tailscale off, the computer sends nothing.
- He never unlocks the phone and can't answer for you.

## Building

```
./gradlew :app:testDebugUnitTest :app:assembleRelease
node --test pc/test/
```

`-PonLoopback=true` makes a build for the emulator, which has no Tailscale. Never put that one on a phone.

## Thanks

Clawd's looks and the costume format come from [busy-clawd](https://github.com/samyin999/busy-clawd) by samyin999 (MIT, see [NOTICE](NOTICE)). The idea of a Clawd who sits beside you comes from [clawd-mochi](https://github.com/yousifamanuel/clawd-mochi) by Yousuf Amanuel, and that of a boss with failing tests for health from [boss-fight](https://github.com/muhametkaqandolli/claude-code-boss-fight) by muhametkaqandolli. Neither's code or drawings are in here.

A fan project, not made or endorsed by Anthropic. Claude and Clawd are Anthropic's.
