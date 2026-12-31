import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:http'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { costumeFor, meaning, pickedFor, sewn } from '../claudod.mjs'

const SCRIPT = fileURLToPath(new URL('../claudod.mjs', import.meta.url))
const sleep = ms => new Promise(done => setTimeout(done, ms))
const until = async (what, ms = 8000) => { for (const end = Date.now() + ms; Date.now() < end; await sleep(40)) if (what()) return; assert.fail('it never happened') }

/** A phone that writes down what it hears, and a computer that was last touched `idle` seconds ago. */
async function world(idle) {
  const home = mkdtempSync(join(tmpdir(), 'claudod-'))
  const heard = []
  const phone = createServer(async (q, a) => {
    let text = ''; for await (const part of q) text += part
    heard.push({ path: q.url, by: q.headers.authorization, text, ...JSON.parse(text) })
    a.setHeader('Content-Type', 'application/json').end(q.url === '/pair' ? '{"token":"t"}' : '{}')
  })
  await new Promise(done => phone.listen(0, '127.0.0.1', done))
  const costumes = join(home, 'costumes'); mkdirSync(join(costumes, 'my'), { recursive: true })
  writeFileSync(join(costumes, 'my', 'hat.json'), '{"name":"Hat","hat":{"picture":["rr"]}}')
  writeFileSync(join(costumes, 'my', 'Red Coat.json'), '{"name":"Coat","colors":{"s":"#111111"},"clothes":{"picture":["ss"],"sleeves":"s"}}')
  writeFileSync(join(costumes, 'my', 'crown.json'), '{"name":"Crown","colors":{"s":"#222222"},"hat":{"picture":["sr"]}}')
  mkdirSync(join(home, 'store'))
  const picks = all => writeFileSync(join(home, 'store', 'cak3d-clawd_x-1.json'), JSON.stringify(all))
  const idleFile = join(home, 'idle'); writeFileSync(idleFile, String(idle))
  writeFileSync(join(home, 'config.json'), JSON.stringify({ phone: '127.0.0.1', token: 't', costumes: { secretproject: 'my/hat' } }))
  const env = { ...process.env, CLAUDOD_HOME: home, CLAUDOD_COSTUMES: costumes, CLAUDOD_STORE: join(home, 'store'), CLAUDE_CODE_SESSION_ID: 's', CLAUDOD_PORT: String(phone.address().port), CLAUDOD_IDLE: idleFile, CLAUDOD_PACE: '50', CLAUDOD_LONG: '0' }
  const run = (args, input = '') => new Promise(done => { const p = spawn(process.execPath, [SCRIPT, ...args], { env }); let out = ''; p.stdout.on('data', d => (out += d)); p.on('exit', () => done(out.trim())); p.stdin.end(input) })
  const hook = e => run(['hook'], JSON.stringify({ session_id: 's', cwd: 'G:\\SecretProject\\app', ...e }))
  return { heard, picks, hook, run, home, touch: n => writeFileSync(idleFile, String(n)), end: () => phone.close(), waiting: () => (existsSync(join(home, 'waiting')) ? readdirSync(join(home, 'waiting')) : []) }
}
const ASK = { tool_name: 'Bash', tool_input: { command: 'rm hush-hush' } }

test('away from the computer: the phone hears of it, and that it was answered', async () => {
  const w = await world(100)
  const waits = w.hook({ hook_event_name: 'PermissionRequest', ...ASK })
  await until(() => w.heard.length === 1)
  await w.hook({ hook_event_name: 'PostToolUse', ...ASK, tool_response: {} })
  await waits
  assert.deepEqual(w.heard.map(one => one.kind), ['need', 'clear'])
  assert.equal(w.heard[0].id, w.heard[1].id)
  assert.equal(w.heard[0].by, 'Bearer t')
  assert.equal(w.heard[0].costume.name, 'Hat')
  // Nothing of what it is about, nor where.
  assert.doesNotMatch(w.heard.map(one => one.text).join(), /hush|rm |Bash|secretproject|G:/i)
  assert.deepEqual(w.waiting(), [])
  w.end()
})
test('at the computer: the phone hears nothing', async () => {
  const w = await world(1)
  const waits = w.hook({ hook_event_name: 'PermissionRequest', ...ASK })
  await until(() => w.waiting().length === 1); await sleep(400)
  await w.hook({ hook_event_name: 'PostToolUse', ...ASK }); await waits
  assert.equal(w.heard.length, 0); w.end()
})
test('back at the computer he goes, answered or not', async () => {
  const w = await world(100)
  const waits = w.hook({ hook_event_name: 'PermissionRequest', ...ASK })
  await until(() => w.heard.length === 1); w.touch(0); await waits
  assert.deepEqual(w.heard.map(one => one.kind), ['need', 'clear']); w.end()
})
test('another command that finishes is not the answer', async () => {
  const w = await world(100)
  const waits = w.hook({ hook_event_name: 'PermissionRequest', ...ASK })
  await until(() => w.heard.length === 1)
  await w.hook({ hook_event_name: 'PostToolUse', tool_name: 'Bash', tool_input: { command: 'ls' } }); await sleep(300)
  assert.equal(w.heard.length, 1)
  await w.hook({ hook_event_name: 'Stop' }); await waits
  assert.equal(w.heard[1].kind, 'clear'); w.end()
})
test('done after a turn, but not while agents work', async () => {
  const w = await world(100)
  await w.hook({ hook_event_name: 'UserPromptSubmit' })
  await w.hook({ hook_event_name: 'Stop', background_tasks: [{ type: 'subagent' }] })
  assert.equal(w.heard.length, 0)
  await w.hook({ hook_event_name: 'Stop', background_tasks: [] })
  assert.deepEqual(w.heard.map(one => one.kind), ['done']); w.end()
})
test('pairing keeps the token and the costumes', async () => {
  const w = await world(0)
  assert.match(await w.run(['pair', '127.0.0.1', '123456']), /^Paired/)
  const kept = JSON.parse(readFileSync(join(w.home, 'config.json'), 'utf8'))
  assert.equal(kept.token, 't'); assert.equal(kept.costumes.secretproject, 'my/hat')
  assert.match(await w.run(['costume', 'x', '../../config']), /There is no costume/); w.end()
})
test('a question is the same with its answers in it', () => {
  const ask = input => meaning({ hook_event_name: 'PreToolUse', session_id: 's', tool_name: 'AskUserQuestion', tool_input: input }).name
  assert.equal(ask({ questions: [] }), ask({ questions: [], answers: { a: 'b' } }))
})
test('the costume that says most about the folder', () => {
  assert.equal(costumeFor('G:\\Work\\Shop\\app', { work: 'a', 'work/shop': 'b', '*': 'c' }), 'b')
  assert.equal(costumeFor('/home/me', { work: 'a', '*': 'c' }), 'c')
  assert.equal(costumeFor('/home/me', {}), undefined)
})

const away = async (w, session_id = 's') => {
  await w.hook({ session_id, hook_event_name: 'UserPromptSubmit' }); await w.hook({ session_id, hook_event_name: 'Stop' })
  return w.heard.at(-1).costume
}
test('a chat has its own costume, and the other chats in the project keep theirs', async () => {
  const w = await world(100)
  assert.match(await w.run(['costume', 'chat', 'crown']), /my\/crown/)
  assert.equal((await away(w)).name, 'Crown')
  assert.equal((await away(w, 'other')).name, 'Hat')
  await w.run(['costume', 'chat', 'off'])
  assert.equal((await away(w)).name, 'Hat')
  assert.doesNotMatch(readFileSync(join(w.home, 'config.json'), 'utf8'), /"s"/); w.end()
})
test('what was picked in the wardrobe counts, for the folder and more so for the chat', async () => {
  const w = await world(100)
  const look = him => ({ everyone: { him, minis: [] }, isUsed: true, at: 1 })
  const places = { isOn: true, folder: { 'g:/secretproject': look({ hat: 'own:my/crown', clothes: 'own:my/red coat' }) }, session: { s: look({ clothes: 'own:my/red coat' }) } }
  w.picks({ places })
  const [chat, folder] = [await away(w), await away(w, 'other')]
  assert.equal(chat.hat, undefined); assert.ok(chat.clothes)
  assert.ok(folder.hat && folder.clothes)
  w.picks({ places: { ...places, isOn: false } })
  assert.equal((await away(w)).name, 'Hat')
  // A built-in one can't be sent, so the project's stands in.
  w.picks({ places: { isOn: true, folder: {}, session: { s: look({ hat: 'wizard' }) } } })
  assert.equal((await away(w)).name, 'Hat'); w.end()
})
test('parts of two costumes keep their own colors', () => {
  const one = sewn({ hat: { colors: { s: '#222222' }, hat: { picture: ['sr'] } }, clothes: { colors: { s: '#111111' }, clothes: { picture: ['ss'], sleeves: 's' } } })
  assert.equal(one.colors[one.hat.picture[0][0]], '#222222'); assert.equal(one.hat.picture[0][1], 'r')
  assert.equal(one.colors[one.clothes.picture[0][0]], '#111111'); assert.equal(one.colors[one.clothes.sleeves], '#111111')
})
test('only the folder itself and what is in it', () => {
  const all = { places: { isOn: true, session: {}, folder: { 'g:/work': { isUsed: true, everyone: { him: { hat: 'a' } } } } } }
  assert.deepEqual(pickedFor(all, 'x', 'G:\\Work\\app\\'), { hat: 'a' }); assert.equal(pickedFor(all, 'x', 'G:\\Workshop'), undefined)
})
