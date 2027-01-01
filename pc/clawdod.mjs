// Tells ClawdOD on your phone when Claude needs you. No dependencies. It sends the kind of thing that happened, a scrambled id, the
// costume, the names of the project and the chat, and how many tests fail, and nothing else: not what Claude or you wrote, not the folder.
import { createHash } from 'node:crypto'
import { execFile, spawn } from 'node:child_process'
import { closeSync, existsSync, fstatSync, mkdirSync, openSync, readdirSync, readFileSync, readSync, realpathSync, rmSync, statSync, utimesSync, writeFileSync } from 'node:fs'
import { homedir, hostname, networkInterfaces } from 'node:os'
import { dirname, join } from 'node:path'
import { pathToFileURL } from 'node:url'

const HOME = process.env.CLAUDOD_HOME ?? join(homedir(), '.claudod')
const CONFIG = join(HOME, 'config.json')
const WAITING = join(HOME, 'waiting')
const CLAUDE = process.env.CLAUDE_CONFIG_DIR ?? join(homedir(), '.claude')
const COSTUMES = process.env.CLAUDOD_COSTUMES ?? join(CLAUDE, 'cak3d-clawd', 'costumes')
const STORE = process.env.CLAUDOD_STORE ?? join(CLAUDE, 'plugins', 'store')
const PORT = 47621
/** You are away from the computer after so many seconds without the mouse or keyboard, and back when it was touched this recently. */
export const [AWAY, BACK] = [45, 4]
/** Nothing is said about work that took less, in seconds. */
export const LONG = 60
const HOURS = 8 * 3600_000
const number = (name, other) => (process.env[name] === undefined ? other : Number(process.env[name]))

const read = file => { try { return JSON.parse(readFileSync(file, 'utf8')) } catch { return undefined } }
const config = () => read(CONFIG) ?? {}
const save = all => { mkdirSync(HOME, { recursive: true }); writeFileSync(CONFIG, JSON.stringify(all, null, 2) + '\n', { mode: 0o600 }) }
const short = text => createHash('sha256').update(text).digest('hex').slice(0, 24)
const sleep = ms => new Promise(done => setTimeout(done, ms))

// ---- What a hook means ----

const QUESTIONS = ['AskUserQuestion', 'ExitPlanMode']
/** The same for a question and its answer. A question comes back with its answers in it, so for those only the name counts. */
const about = e => short(e.tool_name === undefined ? `mcp ${e.mcp_server_name}` : QUESTIONS.includes(e.tool_name) ? e.tool_name : `${e.tool_name} ${JSON.stringify(e.tool_input)}`)
const sessionOf = e => short(e.session_id ?? '').slice(0, 12)
/** Agents have their own, so that the end of an answer doesn't take away what one of them still waits for. */
const nameOf = e => `${sessionOf(e)}-${e.agent_id === undefined ? 'main' : 'agent'}-${about(e)}`

/** What to do about it: `need` or `answered` one thing, `all` of the session's is answered, or a turn `began`, is `done` or did `fail`. */
export function meaning(e) {
  switch (e.hook_event_name) {
    case 'PermissionRequest': case 'PreToolUse': case 'Elicitation': return { is: 'need', name: nameOf(e) }
    case 'PostToolUse': case 'PostToolUseFailure': case 'ElicitationResult': return { is: 'answered', name: nameOf(e) }
    case 'UserPromptSubmit': return { is: 'began' }
    // Agents are still at it, so Claude goes on by itself.
    case 'Stop': return { is: (e.background_tasks ?? []).some(one => ['subagent', 'workflow', 'teammate'].includes(one.type)) ? 'paused' : 'done' }
    case 'StopFailure': return { is: 'fail' }
    case 'Interrupt': return { is: 'stopped' }
    case 'SessionEnd': return { is: 'ended' }
    default: return { is: 'nothing' }
  }
}

// ---- The boss ----

const RUNNER = /\b(pytest|jest|vitest|mocha|tox|nox)\b|\b(npm|pnpm|yarn|bun|deno|make|just|uv|poetry|cargo|go|dotnet|node|gradle|gradlew)\b.*test/i
const PART = /::|\.(py|test|spec)\b|\s(-k|-t|-x|--lf|--bail|--tests|--filter|--only\S*|-run)(\s|=|$)/i
/** The tests that a command runs: `*` for all of them, or else just which. `undefined` if it runs none. */
export function testsIn(command = '') {
  const run = command.split(/[|;&\n]+/).map(one => one.replace(/\s\d?>.*$/, '').trim()).find(one => RUNNER.test(one))
  return run === undefined ? undefined : PART.test(run) ? short(run) : '*'
}
/** How many tests failed, by the last lines of the runner, or `undefined` if that isn't in there. */
export function failing(output = '') {
  const lines = output.replace(/\x1b\[[\d;]*m/g, '').split(/\r?\n/).map(line => line.trim())
  let sum
  const add = n => { sum = (sum ?? 0) + Number(n) }
  for (const line of lines) {
    let m
    if ((m = /^(?:ℹ|#) fail (\d+)$/.exec(line))) add(m[1])
    else if (/^Tests:?\s+\d+ (failed|passed|skipped|todo)\b/.test(line)) add(/(\d+) failed/.exec(line)?.[1] ?? 0)
    else if (/^(=+ )?\d+ (failed|passed|errors?|skipped)\b.* in [\d.]+s/.test(line)) add(Number(/(\d+) failed/.exec(line)?.[1] ?? 0) + Number(/(\d+) errors?/.exec(line)?.[1] ?? 0))
    else if ((m = /^test result: .*?(\d+) failed/.exec(line))) add(m[1])
    else if ((m = /^\d+ tests? completed, (\d+) failed/.exec(line))) add(m[1])
    else if ((m = /^(?:Failed|Passed)!\s+- Failed:\s+(\d+)/.exec(line))) add(m[1])
    else if ((m = /^(\d+) failing$/.exec(line))) add(m[1])
    else if (/^--- FAIL:/.test(line)) add(1)
    else if (/^\d+ passing\b|^ok\s+\S+\s+[\d.(]|^BUILD SUCCESSFUL\b/.test(line)) add(0)
  }
  return sum
}
/** The boss after a run of these tests. It comes when some fail, has as much health as there are, and only the same tests or all of them hurt it. */
export function fought(boss, tests, fails) {
  if (tests === undefined || fails === undefined) return boss
  if (boss === undefined || boss.left === 0) return fails > 0 ? { tests, left: fails, most: fails } : undefined
  if (tests !== '*' && tests !== boss.tests) return boss
  return { tests, left: fails, most: Math.max(boss.most, fails) }
}

// ---- The costume ----

const slashes = path => path.replaceAll('\\', '/').toLowerCase()
/** The costume for a folder: of all that fit, the one that says most about it. */
export function costumeFor(folder, costumes = {}) {
  const fits = Object.keys(costumes).filter(part => slashes(folder ?? '').includes(slashes(part))).sort((a, b) => b.length - a.length)
  return fits.length > 0 ? costumes[fits[0]] : costumes['*']
}
/** All costume files, by the name that goes with /clawdod:costume. Teams are not something to wear. */
function allCostumes() {
  if (!existsSync(COSTUMES)) return []
  return readdirSync(COSTUMES, { withFileTypes: true })
    .flatMap(one => (one.isDirectory() ? readdirSync(join(COSTUMES, one.name)).map(file => `${one.name}/${file}`) : [one.name]))
    .filter(file => /\.json$/i.test(file)).map(file => file.slice(0, -5)).filter(name => { const it = read(join(COSTUMES, `${name}.json`)); return it !== undefined && it.team === undefined })
}
/** The one that is meant, however it is written. Its pack can be left out if only one is called that. */
function nameLike(text = '') {
  const [all, like] = [allCostumes(), text.normalize('NFC').trim().toLowerCase()]
  const known = all.map(name => [name, name.normalize('NFC').toLowerCase()])
  const loose = known.filter(([, name]) => name.split('/').at(-1) === like)
  return known.find(([, name]) => name === like)?.[0] ?? (loose.length === 1 ? loose[0][0] : undefined)
}
const costumeNamed = text => { const name = nameLike(text); return name === undefined ? undefined : read(join(COSTUMES, `${name}.json`)) }

const SPARE = [...'0123456789BDEFHIJMPQSUWXZjsz']
/** One costume out of parts of several. Each may have given the same letter another color, so they get letters of their own. */
export function sewn(parts) {
  const all = { name: 'Mixed', colors: {} }
  for (const [slot, from] of Object.entries(parts)) {
    if (from?.[slot] === undefined) continue
    const its = {}
    for (const [letter, color] of Object.entries(from.colors ?? {})) {
      const same = Object.keys(all.colors).find(other => all.colors[other] === color)
      const free = same ?? SPARE.find(one => all.colors[one] === undefined)
      if (free === undefined) continue
      its[letter] = free; all.colors[free] = color
    }
    const inked = text => [...text].map(letter => its[letter] ?? letter).join('')
    const { picture, sleeves } = from[slot]
    all[slot] = { ...from[slot], picture: picture.map(inked), ...(typeof sleeves === 'string' && { sleeves: inked(sleeves) }) }
    // From behind he is never seen on the phone.
    delete all[slot].back
  }
  return all
}

/** What was picked in the wardrobe of cak3d-clawd, if it is there. That is only looked at, and only for what he wears. */
function wardrobe() {
  const file = existsSync(STORE) ? readdirSync(STORE).find(name => /^cak3d-clawd_.*\.json$/.test(name)) : undefined
  return (file && read(join(STORE, file))) || {}
}
const folderKey = path => { const plain = path.replaceAll('\\', '/').replace(/(?<=[^/:])\/+$/, ''); return /^([a-z]:|\/\/)/i.test(plain) ? plain.toLowerCase() : plain }
/** Which of those counts in this chat: the chat's own, or else the folder's that it is in. `undefined` if neither is in use. */
export function pickedFor({ places } = {}, session = '', folder = '') {
  if (places?.isOn !== true) return undefined
  const own = Object.hasOwn(places.session ?? {}, session) ? places.session[session] : undefined
  if (own?.isUsed === true) return own.everyone?.him ?? {}
  const here = folderKey(folder)
  const key = Object.keys(places.folder ?? {}).filter(one => places.folder[one]?.isUsed === true && (here === one || here.startsWith(`${one}/`))).sort((a, b) => b.length - a.length)[0]
  return key === undefined ? undefined : places.folder[key].everyone?.him ?? {}
}
/** The same as a costume. What he comes with is drawn by the mod itself, so only costumes from files can go to the phone. */
function costumeOf(look) {
  if (look === undefined) return undefined
  const names = Object.entries(look).filter(([slot, id]) => ['hat', 'clothes', 'accessory'].includes(slot) && typeof id === 'string')
  if (names.length === 0) return { name: 'Nothing' }
  const parts = Object.fromEntries(names.filter(([, id]) => id.startsWith('own:')).map(([slot, id]) => [slot, costumeNamed(id.slice(4))]).filter(([slot, from]) => from?.[slot] !== undefined))
  return Object.keys(parts).length === 0 ? undefined : sewn(parts)
}

/** What he wears for a chat: what was picked for it here, in the wardrobe for the chat or its folder, here for its project, or in the wardrobe for all. */
export function worn(session, folder) {
  const [{ chats, costumes }, closet] = [config(), wardrobe()]
  return costumeNamed(chats?.[short(session ?? '')]?.wears) ?? costumeOf(pickedFor(closet, session, folder)) ?? costumeNamed(costumeFor(folder, costumes)) ?? costumeOf(closet.worn?.him)
}

// ---- What it is called ----

/** One short line, for a small screen. */
const line = (text, most) => { const one = typeof text === 'string' ? [...text.replace(/[\p{C}\s]+/gu, ' ').trim()] : []; return one.length === 0 ? undefined : one.length > most ? `${one.slice(0, most - 1).join('').trimEnd()}…` : one.join('') }
/** What the project is called: what was set for a part of its path, or else its folder. Nothing for a folder that says nothing. */
export function projectOf(folder = '', names = {}, home = homedir()) {
  const set = costumeFor(folder, names)
  if (set !== undefined) return line(set, 40)
  // A worktree belongs to the project that it is in.
  let at = folder.replace(/[\\/]\.claude[\\/]worktrees[\\/].*$/, '').replace(/[\\/]+$/, '')
  for (let up = at; up !== dirname(up); up = dirname(up)) if (existsSync(join(up, '.git'))) { at = up; break }
  const name = at.split(/[\\/]/).at(-1)
  return slashes(at) === slashes(home) || /^([a-z]:)?$|^scratch-/i.test(name) ? undefined : line(name, 40)
}
/** The last name that Claude Code wrote down for a chat. One that you gave comes before one it made up. It repeats them, so the end of the file is enough. */
export function titleIn(text) {
  const last = type => { for (const row of text.split('\n').reverse()) if (row.startsWith(`{"type":"${type}"`)) try { return JSON.parse(row) } catch { /* Cut off. */ } }
  return last('custom-title')?.customTitle ?? last('ai-title')?.aiTitle
}
function tail(file, most = 1_000_000) {
  let open
  try {
    open = openSync(file, 'r'); const { size } = fstatSync(open); const part = Buffer.alloc(Math.min(size, most))
    return part.toString('utf8', 0, readSync(open, part, 0, part.length, size - part.length))
  } catch { return '' } finally { if (open !== undefined) closeSync(open) }
}
/** What Claude Code notes about a chat while it runs. That isn't documented, so without it he does without. */
function running(session) {
  const folder = join(CLAUDE, 'sessions')
  const all = session === undefined || !existsSync(folder) ? [] : readdirSync(folder).filter(name => name.endsWith('.json')).map(name => read(join(folder, name))).filter(one => one?.sessionId === session)
  return all.sort((a, b) => (b.startedAt ?? 0) - (a.startedAt ?? 0))[0] ?? {}
}
/** What the chat is called in Claude Code. */
const titleOf = (session, transcript) => line(running(session).name ?? (transcript === undefined ? undefined : titleIn(tail(transcript))), 60)
/** Where the Claude app finds the chat, if Remote Control is on for it. Without your account that is of no use to anyone. */
const remoteOf = session => { const id = running(session).bridgeSessionId; return typeof id === 'string' && /^session_\w{8,80}$/.test(id) ? id : undefined }
/** Which chat this is, for the phone. */
const who = ({ session, folder, transcript }) => ({
  chat: short(session ?? '').slice(0, 12), costume: worn(session, folder), project: projectOf(folder, config().names), title: titleOf(session, transcript),
  open: remoteOf(session), pc: line(hostname(), 40), closet: closetMark(),
})

// ---- The phone ----

/** An address in a tailnet. */
const isTailnet = address => /^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}$/.test(address)
async function post(address, path, body, token, patience = 6000) {
  // With Tailscale off this would go to whatever network the computer is in, readable and with the key in it.
  if (process.env.CLAUDOD_PORT === undefined && !Object.values(networkInterfaces()).flat().some(one => isTailnet(one.address))) throw new Error('Tailscale is off')
  const answer = await fetch(`http://${address}:${number('CLAUDOD_PORT', PORT)}${path}`, {
    method: 'POST', redirect: 'error', signal: AbortSignal.timeout(patience), body: JSON.stringify(body),
    headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }) },
  })
  return { status: answer.status, body: await answer.json().catch(() => ({})) }
}
/** All costumes, for the phone to pick from, and a mark that changes when they do. */
const filesOf = () => allCostumes().map(name => [name, join(COSTUMES, `${name}.json`)])
const closetMark = () => { const all = filesOf().map(([name, file]) => { const { size, mtimeMs } = statSync(file); return `${name} ${size} ${mtimeMs}` }); return all.length === 0 ? undefined : short(all.join('\n')) }
async function sendCloset(phone, token) {
  const costumes = {}; let size = 0
  for (const [name, file] of filesOf()) {
    const { hat, clothes, accessory, colors, name: called } = read(file) ?? {}
    const one = { name: called, colors, hat, clothes, accessory }; const long = JSON.stringify(one).length
    // Larger ones the phone doesn't take.
    if (long > 16_000 || size + long > 350_000) continue
    size += long; costumes[name] = one
  }
  try { await post(phone, '/closet', { mark: closetMark(), costumes }, token) } catch { /* Next time. */ }
}
/** The phone takes only so much at once. Then he rather comes without his costume than not at all. */
const fit = body => (Buffer.byteLength(JSON.stringify(body)) > 19_000 ? { ...body, costume: undefined } : body)
/** Tells the phone, and tries again if it is asleep or out of reach. */
async function say(kind, id, where, tries = 4) {
  const { phone, token } = config()
  if (!phone || !token) return 'not paired'
  const body = fit({ kind, id: short(id), ...who(where) })
  for (let i = 0; i < tries; i++) {
    if (i > 0) await sleep(4000 * i)
    try { const { status, body: its } = await post(phone, '/say', body, token); if (its.closet === false) await sendCloset(phone, token); return status === 200 ? 'ok' : status === 401 ? 'refused' : `answered ${status}` } catch { /* Out of reach just now. */ }
  }
  return 'out of reach'
}

/** Whether he is on the stand, as the phone last said, and when it was asked. Nobody bothers the phone with every step while he isn't. */
const STAND = join(HOME, 'stand.json')
/** What goes on in a chat, for him on the stand. If it doesn't get there, there is soon something newer. */
async function live(e, is, patience = 3000) {
  const { phone, token } = config()
  const stand = read(STAND) ?? { isOn: false, at: 0 }
  const since = Date.now() - stand.at
  // That a turn began and that it ended is always told, or the phone would show a chat at work that no longer is.
  if (is === 'ask' && !stand.isOn) return
  if (is === 'work' && since < (stand.isOn ? 1000 : 60_000) && e.hook_event_name !== 'UserPromptSubmit' && e.isNews !== true) return
  const save = isOn => { mkdirSync(HOME, { recursive: true }); writeFileSync(STAND, JSON.stringify({ isOn, at: Date.now() })) }
  // Written before it is asked, or many steps at once would all ask.
  save(stand.isOn)
  const boss = read(fileOf(`${sessionOf(e)}-boss`))
  const body = fit({ kind: 'live', id: sessionOf(e), is, ...who(whereOf(e)), ...(boss && { left: boss.left, most: boss.most }) })
  try {
    const its = (await post(phone, '/say', body, token, patience)).body
    save(its.stand === true)
    // The end of a chat is waited for, so not then.
    if (its.closet === false && is !== 'gone' && is !== 'rest') await sendCloset(phone, token)
  } catch { save(false) }
}

// ---- Whether you are there ----

const IDLE = `Add-Type 'using System;using System.Runtime.InteropServices;public class I{[StructLayout(LayoutKind.Sequential)]struct L{public uint s;public uint t;}[DllImport("user32.dll")]static extern bool GetLastInputInfo(ref L l);public static uint S(){L l=new L();l.s=8;GetLastInputInfo(ref l);return unchecked((uint)Environment.TickCount-l.t)/1000;}}';while($true){try{[Console]::Out.WriteLine([I]::S())}catch{exit};Start-Sleep 2}`
/** What `ioreg` on a Mac says about it, in seconds. */
export const macIdle = text => { const m = /"HIDIdleTime"\s*=\s*(\d+)/.exec(text); return m === null ? undefined : Math.floor(Number(m[1]) / 1e9) }
/** What GNOME or xprintidle say about it, in seconds. Both count in thousandths. */
export const linuxIdle = text => { const m = /^\s*(?:\(uint64 )?(\d+)/.exec(text); return m === null ? undefined : Math.floor(Number(m[1]) / 1000) }
const output = (program, args) => new Promise(done => execFile(program, args, { timeout: 3000, maxBuffer: 4_000_000 }, (oops, out) => done(oops ? '' : out)))
const ASKS = {
  darwin: async () => macIdle(await output('/usr/sbin/ioreg', ['-r', '-c', 'IOHIDSystem', '-d', '1'])),
  linux: async () => linuxIdle(await output('gdbus', ['call', '--session', '--dest', 'org.gnome.Mutter.IdleMonitor', '--object-path', '/org/gnome/Mutter/IdleMonitor/Core', '--method', 'org.gnome.Mutter.IdleMonitor.GetIdletime'])) ?? linuxIdle(await output('xprintidle', [])),
}
/** How many seconds ago the mouse or keyboard was last touched, or undefined where that can't be known. Only that number is looked at. */
function watchYou() {
  if (process.env.CLAUDOD_IDLE !== undefined) return { idle: async () => Number(readFileSync(process.env.CLAUDOD_IDLE, 'utf8')), stop() {} }
  if (process.platform !== 'win32') return { idle: ASKS[process.platform] ?? (async () => undefined), stop() {} }
  let last, first
  const heard = new Promise(done => (first = done))
  const child = spawn('powershell.exe', ['-NoProfile', '-NonInteractive', '-Command', IDLE], { windowsHide: true, stdio: ['ignore', 'pipe', 'ignore'] })
  child.stdout.on('data', data => { const n = Number(String(data).trim().split(/\s+/).at(-1)); if (Number.isFinite(n)) { last = n; first() } })
  child.on('error', () => first()); child.on('exit', () => { last = undefined; first() })
  return { idle: async () => { await Promise.race([heard, sleep(15_000)]); return last }, stop: () => child.kill() }
}

// ---- What happens then ----

const whereOf = e => ({ session: e.session_id, folder: e.cwd, transcript: e.transcript_path })
const fileOf = name => join(WAITING, name)
const clean = () => { for (const name of existsSync(WAITING) ? readdirSync(WAITING) : []) try { if (Date.now() - statSync(fileOf(name)).mtimeMs > HOURS) rmSync(fileOf(name)) } catch { /* Gone already. */ } }
const drop = name => { try { rmSync(fileOf(name)) } catch { /* It wasn't waiting. */ } }
const dropAll = (e, whose) => { for (const name of existsSync(WAITING) ? readdirSync(WAITING) : []) if (name.startsWith(`${sessionOf(e)}-${whose}`)) drop(name) }

/**
 * Stays until it is answered. The phone only hears of it once you have left the computer, and hears that it is over
 * once it was answered or you are back: from then on you can see for yourself.
 */
async function wait(name, where) {
  mkdirSync(WAITING, { recursive: true })
  // Somebody waits for that already, unless they stopped touching it: then they were ended from outside.
  try { if (Date.now() - statSync(fileOf(name)).mtimeMs < number('CLAUDOD_STALE', 120_000)) return } catch { /* Nobody does. */ }
  writeFileSync(fileOf(name), '')
  const pace = number('CLAUDOD_PACE', 2000)
  const [began, you] = [Date.now(), watchYou()]
  const isWaiting = () => existsSync(fileOf(name)) && Date.now() - began < HOURS
  try {
    let [isTold, isTried, next, hasAsked] = [false, false, 0, false]
    while (isWaiting()) {
      try { utimesSync(fileOf(name), new Date(), new Date()) } catch { break }
      // Claude Code may note that it waits for you, and then that it goes on: so it was allowed, and only takes its time.
      const { status } = running(where.session)
      if (status === 'waiting') hasAsked = true; else if (hasAsked && status === 'busy') break
      const idle = await you.idle()
      const isAway = idle === undefined ? Date.now() - began > 20_000 : idle >= AWAY
      // Again now and then, in case the app was closed meanwhile. It knows one that it has.
      if (isAway && Date.now() >= next && isWaiting()) { isTried = true; isTold = (await say('need', name, where)) === 'ok' || isTold; next = Date.now() + pace * (isTold ? 150 : 10) }
      else if (isTold && idle !== undefined && idle < BACK) break
      await sleep(isTold || isAway ? pace : Math.min(pace, 2000))
    }
    if (isTried) await say('clear', name, where)
  } finally { you.stop(); drop(name) }
}

async function over(e, kind) {
  const since = read(fileOf(`${sessionOf(e)}-began`))
  drop(`${sessionOf(e)}-began`)
  if (since === undefined || Date.now() - since < number('CLAUDOD_LONG', LONG) * 1000) return
  const you = watchYou()
  const idle = await you.idle(); you.stop()
  if (idle === undefined || idle >= AWAY) await say(kind, `${e.session_id} ${Date.now()}`, whereOf(e), 2)
}

/** Looks whether these were tests, and if so how many failed. Only that number is kept. */
function fight(e) {
  if (!['Bash', 'PowerShell'].includes(e.tool_name)) return false
  const tests = testsIn(e.tool_input?.command)
  if (tests === undefined) return false
  const file = fileOf(`${sessionOf(e)}-boss`)
  const was = read(file)
  const { stdout, stderr } = Object(e.tool_response)
  const now = fought(was, tests, failing([stdout, stderr, e.error].filter(one => typeof one === 'string').join('\n')))
  if (JSON.stringify(now) === JSON.stringify(was)) return false
  mkdirSync(WAITING, { recursive: true })
  if (now === undefined) drop(`${sessionOf(e)}-boss`); else writeFileSync(file, JSON.stringify(now))
  return true
}

async function hook(e) {
  const { token } = config()
  if (!token) return
  const { is, name } = meaning(e)
  if (is === 'need') { clean(); await Promise.all([wait(name, whereOf(e)), live(e, 'ask')]); return }
  if (is === 'answered') { drop(name); return live({ ...e, isNews: fight(e) }, 'work') }
  if (is === 'began') { dropAll(e, 'main'); mkdirSync(WAITING, { recursive: true }); writeFileSync(fileOf(`${sessionOf(e)}-began`), String(Date.now())); return live(e, 'work') }
  if (is === 'paused') return dropAll(e, 'main')
  if (is === 'done' || is === 'fail') { dropAll(e, 'main'); await Promise.all([over(e, is), live(e, is)]); return }
  // These two are waited for, so they have to be quick.
  if (is === 'stopped') { dropAll(e, 'main'); drop(`${sessionOf(e)}-began`); return live(e, 'rest', 800) }
  if (is === 'ended') { dropAll(e, ''); return live(e, 'gone', 800) }
}

// ---- By hand ----

async function pair(address = '', code = '') {
  if (!isTailnet(address) && process.env.CLAUDOD_PORT === undefined) return 'That is not a Tailscale address. The app shows it: it begins with 100.'
  if (!/^\d{6}$/.test(code)) return 'The code has six digits. The app shows it after “Pair a computer”.'
  try {
    const { status, body } = await post(address, '/pair', { code, pc: line(hostname(), 40) })
    if (status !== 200 || typeof body.token !== 'string') return 'The phone did not take that code. Press “Pair a computer” again for a new one.'
    save({ costumes: {}, ...config(), phone: address, token: body.token })
    return 'Paired. Clawd will come by when Claude needs you.'
  } catch { return 'The phone can’t be reached. Is Tailscale on at both ends, and is Clawd switched on in the app?' }
}
/** Tells the phone which relay to take a mailbox on, for friends. */
async function relay(url = '') {
  const at = url.replace(/\/+$/, '').toLowerCase(); const { phone, token } = config()
  if (!/^https:\/\/[a-z0-9.-]{3,120}(:\d{1,5})?$/.test(at)) return 'That is not the address of a relay. It looks like https://clawdod-relay.<your name>.workers.dev'
  if (!phone || !token) return 'Not paired yet: press “Pair a computer” in the app.'
  try {
    const { status, body } = await post(phone, '/relay', { url: at }, token, 25_000)
    return status === 401 ? 'The phone doesn’t know this computer any more. Pair them again.' : status === 404 ? 'The app on the phone is too old for friends. Update it first.'
      : body.in === true ? 'Your phone has a mailbox there. In the app, press “Friends” to invite somebody.' : 'The phone got no mailbox there. Either the relay can’t be reached, or another phone was there first, or you have friends on another relay.'
  } catch { return 'The phone can’t be reached. Is Tailscale on at both ends, and is Clawd switched on in the app?' }
}
const HERE = () => process.env.CLAUDE_CODE_SESSION_ID
function costume(part, ...rest) {
  const [all, name] = [config(), rest.join(' ')]
  const session = HERE()
  const chat = session === undefined ? undefined : short(session)
  if (part === undefined) return [`Costumes: ${allCostumes().join(', ') || 'none'}`, `This chat: ${all.chats?.[chat]?.wears ?? 'nothing of its own'}`, `Here he wears now: ${worn(session, process.cwd())?.name ?? 'nothing'}`, ...Object.entries(all.costumes ?? {}).map(([where, what]) => `${where}: ${what}`)].join('\n')
  const isChat = part === 'chat'
  if (isChat && chat === undefined) return 'Which chat this is can’t be told from here. Use /clawdod:costume in the chat itself.'
  const isOff = name === 'off'
  const wears = isOff ? undefined : nameLike(name)
  if (!isOff && wears === undefined) return `There is no costume “${name}”. There are: ${allCostumes().join(', ') || 'none'}`
  if (isChat) {
    const { [chat]: _, ...others } = all.chats ?? {}
    // The latest are kept.
    const kept = Object.entries({ ...others, ...(!isOff && { [chat]: { wears, at: Date.now() } }) }).sort((a, b) => b[1].at - a[1].at).slice(0, 200)
    save({ ...all, chats: Object.fromEntries(kept) })
    return isOff ? 'This chat goes by its project again.' : `For this chat he wears ${wears} on the phone.`
  }
  const { [part]: _, ...others } = all.costumes ?? {}
  save({ ...all, costumes: isOff ? others : { ...others, [part]: wears } })
  return isOff ? `There is nothing special for “${part}” any more.` : `In folders with “${part}” in their path he wears ${wears} on the phone.`
}
function name(part, ...rest) {
  const all = config()
  if (part === undefined) return [`Here the phone says: ${projectOf(process.cwd(), all.names) ?? 'no project'}, ${titleOf(HERE()) ?? 'no name for this chat'}`, ...Object.entries(all.names ?? {}).map(([where, what]) => `${where}: ${what}`)].join('\n')
  const called = line(rest.join(' '), 40)
  if (called === undefined) return 'What should it be called? Or off, to go by its folder again.'
  const { [part]: _, ...others } = all.names ?? {}
  save({ ...all, names: called === 'off' ? others : { ...others, [part]: called } })
  return called === 'off' ? `“${part}” goes by its folder again.` : `Projects with “${part}” in their path are called ${called} on the phone.`
}
async function test() {
  const how = await say('done', `test ${Date.now()}`, { session: HERE(), folder: process.cwd() }, 1)
  return how === 'ok' ? 'Clawd is on his way to your phone.' : how === 'not paired' ? 'Not paired yet: press “Pair a computer” in the app.' : how === 'refused' ? 'The phone doesn’t know this computer any more. Pair them again.' : `The phone is ${how}.`
}

/** Also by way of a link, as some keep their settings elsewhere. */
const isMain = () => { try { return import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href } catch { return false } }
if (isMain()) {
  const [, , verb, ...rest] = process.argv
  if (verb === 'hook') {
    // Whatever goes wrong here is never Claude's problem.
    try { let text = ''; for await (const part of process.stdin) text += part; await hook(JSON.parse(text)) } catch { /* Then he stays at home. */ }
  } else console.log(verb === 'pair' ? await pair(...rest) : verb === 'costume' ? costume(...rest) : verb === 'name' ? name(...rest) : verb === 'relay' ? await relay(...rest) : verb === 'test' ? await test() : 'pair <address> <code> | costume [chat|<part of a path> <costume>|off] | name [<part of a path> <name>|off] | relay <address> | test')
}
