// Tells ClaudOD on your phone when Claude needs you. No dependencies. It sends the kind of thing that happened, a scrambled id and the
// costume for the project, and nothing else: not what Claude or you wrote, not the project's name, not its folder.
import { createHash } from 'node:crypto'
import { spawn } from 'node:child_process'
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { homedir } from 'node:os'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'

const HOME = process.env.CLAUDOD_HOME ?? join(homedir(), '.claudod')
const CONFIG = join(HOME, 'config.json')
const WAITING = join(HOME, 'waiting')
const COSTUMES = process.env.CLAUDOD_COSTUMES ?? join(process.env.CLAUDE_CONFIG_DIR ?? join(homedir(), '.claude'), 'cak3d-clawd', 'costumes')
const STORE = process.env.CLAUDOD_STORE ?? join(process.env.CLAUDE_CONFIG_DIR ?? join(homedir(), '.claude'), 'plugins', 'store')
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
    case 'SessionEnd': return { is: 'ended' }
    default: return { is: 'nothing' }
  }
}

// ---- The costume ----

const slashes = path => path.replaceAll('\\', '/').toLowerCase()
/** The costume for a folder: of all that fit, the one that says most about it. */
export function costumeFor(folder, costumes = {}) {
  const fits = Object.keys(costumes).filter(part => slashes(folder ?? '').includes(slashes(part))).sort((a, b) => b.length - a.length)
  return fits.length > 0 ? costumes[fits[0]] : costumes['*']
}
/** All costume files, by the name that goes with /claudod:costume. Teams are not something to wear. */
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

// ---- The phone ----

async function post(address, path, body, token) {
  const answer = await fetch(`http://${address}:${number('CLAUDOD_PORT', PORT)}${path}`, {
    method: 'POST', redirect: 'error', signal: AbortSignal.timeout(6000), body: JSON.stringify(body),
    headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }) },
  })
  return { status: answer.status, body: await answer.json().catch(() => ({})) }
}
/** Tells the phone, and tries again if it is asleep or out of reach. */
async function say(kind, id, { session, folder }, tries = 4) {
  const { phone, token } = config()
  if (!phone || !token) return 'not paired'
  const body = { kind, id: short(id), costume: worn(session, folder) }
  for (let i = 0; i < tries; i++) {
    if (i > 0) await sleep(4000 * i)
    try { const { status } = await post(phone, '/say', body, token); return status === 200 ? 'ok' : status === 401 ? 'refused' : `answered ${status}` } catch { /* Out of reach just now. */ }
  }
  return 'out of reach'
}

// ---- Whether you are there ----

const IDLE = `Add-Type 'using System;using System.Runtime.InteropServices;public class I{[StructLayout(LayoutKind.Sequential)]struct L{public uint s;public uint t;}[DllImport("user32.dll")]static extern bool GetLastInputInfo(ref L l);public static uint S(){L l=new L();l.s=8;GetLastInputInfo(ref l);return unchecked((uint)Environment.TickCount-l.t)/1000;}}';while($true){[Console]::Out.WriteLine([I]::S());Start-Sleep 2}`
/** How many seconds ago the mouse or keyboard was last touched, or undefined where that can't be known. Only that number is looked at. */
function watchYou() {
  if (process.env.CLAUDOD_IDLE !== undefined) return { idle: async () => Number(readFileSync(process.env.CLAUDOD_IDLE, 'utf8')), stop() {} }
  if (process.platform !== 'win32') return { idle: async () => undefined, stop() {} }
  let last, first
  const heard = new Promise(done => (first = done))
  const child = spawn('powershell.exe', ['-NoProfile', '-NonInteractive', '-Command', IDLE], { windowsHide: true, stdio: ['ignore', 'pipe', 'ignore'] })
  child.stdout.on('data', data => { const n = Number(String(data).trim().split(/\s+/).at(-1)); if (Number.isFinite(n)) { last = n; first() } })
  child.on('error', () => first()); child.on('exit', () => { last = undefined; first() })
  return { idle: async () => { await Promise.race([heard, sleep(15_000)]); return last }, stop: () => child.kill() }
}

// ---- What happens then ----

const whereOf = e => ({ session: e.session_id, folder: e.cwd })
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
  if (existsSync(fileOf(name))) return
  writeFileSync(fileOf(name), '')
  const pace = number('CLAUDOD_PACE', 2000)
  const [began, you] = [Date.now(), watchYou()]
  const isWaiting = () => existsSync(fileOf(name)) && Date.now() - began < HOURS
  try {
    let isTold = false
    while (isWaiting()) {
      const idle = await you.idle()
      const isAway = idle === undefined ? Date.now() - began > 20_000 : idle >= AWAY
      if (!isTold && isAway && isWaiting()) isTold = (await say('need', name, where)) === 'ok'
      else if (isTold && idle !== undefined && idle < BACK) break
      await sleep(isTold || isAway ? pace : Math.min(pace, 2000))
    }
    if (isTold) await say('clear', name, where)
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

async function hook(e) {
  const { token } = config()
  if (!token) return
  const { is, name } = meaning(e)
  if (is === 'need') { clean(); return wait(name, whereOf(e)) }
  if (is === 'answered') return drop(name)
  if (is === 'began') { dropAll(e, 'main'); mkdirSync(WAITING, { recursive: true }); return writeFileSync(fileOf(`${sessionOf(e)}-began`), String(Date.now())) }
  if (is === 'paused') return dropAll(e, 'main')
  if (is === 'done' || is === 'fail') { dropAll(e, 'main'); return over(e, is) }
  if (is === 'ended') return dropAll(e, '')
}

// ---- By hand ----

async function pair(address = '', code = '') {
  if (!/^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}$/.test(address) && process.env.CLAUDOD_PORT === undefined) return 'That is not a Tailscale address. The app shows it: it begins with 100.'
  if (!/^\d{6}$/.test(code)) return 'The code has six digits. The app shows it after “Pair a computer”.'
  try {
    const { status, body } = await post(address, '/pair', { code })
    if (status !== 200 || typeof body.token !== 'string') return 'The phone did not take that code. Press “Pair a computer” again for a new one.'
    save({ costumes: {}, ...config(), phone: address, token: body.token })
    return 'Paired. Clawd will come by when Claude needs you.'
  } catch { return 'The phone can’t be reached. Is Tailscale on at both ends, and is Clawd switched on in the app?' }
}
const HERE = () => process.env.CLAUDE_CODE_SESSION_ID
function costume(part, ...rest) {
  const [all, name] = [config(), rest.join(' ')]
  const session = HERE()
  const chat = session === undefined ? undefined : short(session)
  if (part === undefined) return [`Costumes: ${allCostumes().join(', ') || 'none'}`, `This chat: ${all.chats?.[chat]?.wears ?? 'nothing of its own'}`, `Here he wears now: ${worn(session, process.cwd())?.name ?? 'nothing'}`, ...Object.entries(all.costumes ?? {}).map(([where, what]) => `${where}: ${what}`)].join('\n')
  const isChat = part === 'chat'
  if (isChat && chat === undefined) return 'Which chat this is can’t be told from here. Use /claudod:costume in the chat itself.'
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
async function test() {
  const how = await say('done', `test ${Date.now()}`, { session: HERE(), folder: process.cwd() }, 1)
  return how === 'ok' ? 'Clawd is on his way to your phone.' : how === 'not paired' ? 'Not paired yet: press “Pair a computer” in the app.' : how === 'refused' ? 'The phone doesn’t know this computer any more. Pair them again.' : `The phone is ${how}.`
}

if (process.argv[1] !== undefined && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [, , verb, ...rest] = process.argv
  if (verb === 'hook') {
    // Whatever goes wrong here is never Claude's problem.
    try { let text = ''; for await (const part of process.stdin) text += part; await hook(JSON.parse(text)) } catch { /* Then he stays at home. */ }
  } else console.log(verb === 'pair' ? await pair(...rest) : verb === 'costume' ? costume(...rest) : verb === 'test' ? await test() : 'pair <address> <code> | costume [chat|<part of a path> <costume>|off] | test')
}
