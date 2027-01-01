import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, symlinkSync, utimesSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:http'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { costumeFor, failing, fought, linuxIdle, macIdle, meaning, projectOf, testsIn, titleIn, pickedFor, sewn } from '../clawdod.mjs'

const SCRIPT = fileURLToPath(new URL('../clawdod.mjs', import.meta.url))
const sleep = ms => new Promise(done => setTimeout(done, ms))
const until = async (what, ms = 8000) => { for (const end = Date.now() + ms; Date.now() < end; await sleep(40)) if (what()) return; assert.fail('it never happened') }

/** A phone that writes down what it hears, and a computer that was last touched `idle` seconds ago. */
async function world(idle) {
  const home = mkdtempSync(join(tmpdir(), 'clawdod-'))
  const [heard, lives, stand, closets] = [[], [], { isOn: false }, []]
  const phone = createServer(async (q, a) => {
    let text = ''; for await (const part of q) text += part
    const said = { path: q.url, by: q.headers.authorization, text, ...JSON.parse(text) }
    if (q.url === '/closet') closets.push(said); else if (said.kind === 'live') lives.push(said); else heard.push(said)
    a.setHeader('Content-Type', 'application/json').end(q.url === '/pair' ? '{"token":"t"}' : JSON.stringify({ stand: stand.isOn, closet: said.closet === undefined || closets.some(one => one.mark === said.closet) }))
  })
  await new Promise(done => phone.listen(0, '127.0.0.1', done))
  const costumes = join(home, 'costumes'); mkdirSync(join(costumes, 'my'), { recursive: true })
  writeFileSync(join(costumes, 'my', 'hat.json'), '{"name":"Hat","hat":{"picture":["rr"]}}')
  writeFileSync(join(costumes, 'my', 'Red Coat.json'), '{"name":"Coat","colors":{"s":"#111111"},"clothes":{"picture":["ss"],"sleeves":"s"}}')
  writeFileSync(join(costumes, 'my', 'crown.json'), '{"name":"Crown","colors":{"s":"#222222"},"hat":{"picture":["sr"]}}')
  mkdirSync(join(home, 'store')); mkdirSync(join(home, 'sessions'))
  writeFileSync(join(home, 'sessions', '1.json'), '{"sessionId":"s","name":"Fix it","bridgeSessionId":"session_01abcdefgh"}')
  const picks = all => writeFileSync(join(home, 'store', 'cak3d-clawd_x-1.json'), JSON.stringify(all))
  const idleFile = join(home, 'idle'); writeFileSync(idleFile, String(idle))
  writeFileSync(join(home, 'config.json'), JSON.stringify({ phone: '127.0.0.1', token: 't', costumes: { secretproject: 'my/hat' } }))
  const env = { ...process.env, CLAUDOD_HOME: home, CLAUDOD_COSTUMES: costumes, CLAUDOD_STORE: join(home, 'store'), CLAUDE_CONFIG_DIR: home, CLAUDE_CODE_SESSION_ID: 's', CLAUDOD_PORT: String(phone.address().port), CLAUDOD_IDLE: idleFile, CLAUDOD_PACE: '50', CLAUDOD_LONG: '0' }
  const run = (args, input = '') => new Promise(done => { const p = spawn(process.execPath, [SCRIPT, ...args], { env }); let out = ''; p.stdout.on('data', d => (out += d)); p.on('exit', () => done(out.trim())); p.stdin.end(input) })
  const hook = e => run(['hook'], JSON.stringify({ session_id: 's', cwd: 'G:\\SecretProject\\app', ...e }))
  return { heard, lives, closets, stand, picks, hook, run, home, touch: n => writeFileSync(idleFile, String(n)), end: () => phone.close(), waiting: () => (existsSync(join(home, 'waiting')) ? readdirSync(join(home, 'waiting')) : []) }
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
  assert.equal(w.heard[0].project, 'app'); assert.equal(w.heard[0].title, 'Fix it'); assert.match(w.heard[0].chat, /^[0-9a-f]{12}$/); assert.equal(w.heard[0].open, 'session_01abcdefgh'); assert.ok(w.heard[0].pc)
  // Nothing of what it is about, nor where.
  assert.doesNotMatch(w.heard.map(one => one.text).join(), /hush|rm |Bash|secretproject|G:/i)
  assert.deepEqual(w.waiting(), [])
  w.end()
})
test('it is said again now and then, and one that was allowed but takes long is no question', async () => {
  const w = await world(100); const note = status => writeFileSync(join(w.home, 'sessions', '1.json'), JSON.stringify({ sessionId: 's', name: 'Fix it', status }))
  note('waiting'); const waits = w.hook({ hook_event_name: 'PermissionRequest', ...ASK })
  await until(() => w.heard.length >= 2, 15_000); assert.equal(w.heard[0].id, w.heard[1].id); note('busy'); await waits
  assert.equal(w.heard.at(-1).kind, 'clear'); assert.ok(w.heard.slice(0, -1).every(one => one.kind === 'need')); w.end()
})
test('a wait that was ended from outside doesn\'t keep the next one away, and a large costume doesn\'t either', async () => {
  const w = await world(100); writeFileSync(join(w.home, 'costumes', 'my', 'hat.json'), JSON.stringify({ name: 'Hat', colors: { s: 'x'.repeat(21_000) }, hat: { picture: ['rr'] } }))
  const first = w.hook({ hook_event_name: 'PermissionRequest', ...ASK }); await until(() => w.waiting().length === 1); const [name] = w.waiting(); await w.hook({ hook_event_name: 'PostToolUse', ...ASK }); await first
  const old = new Date(Date.now() - 600_000); writeFileSync(join(w.home, 'waiting', name), ''); utimesSync(join(w.home, 'waiting', name), old, old); w.heard.length = 0
  const waits = w.hook({ hook_event_name: 'PermissionRequest', ...ASK }); await until(() => w.heard.length === 1); assert.equal(w.heard[0].costume, undefined); await w.hook({ hook_event_name: 'PostToolUse', ...ASK }); await waits; w.end()
})
test('it also runs by way of a link', async () => {
  const w = await world(1); const link = join(w.home, 'linked'); symlinkSync(fileURLToPath(new URL('..', import.meta.url)), link, 'junction')
  const said = await new Promise(done => { const p = spawn(process.execPath, [join(link, 'clawdod.mjs'), 'what']); let out = ''; p.stdout.on('data', d => (out += d)); p.on('exit', () => done(out)) }); assert.match(said, /pair <address>/); w.end()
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
test('what a project is called', async () => {
  assert.equal(projectOf('G:\\Work\\iaw-app\\.claude\\worktrees\\x-1'), 'iaw-app'); assert.equal(projectOf('/a/work/app/', { work: 'My  work' }), 'My work')
  assert.equal(projectOf('/home/me', {}, '/home/me'), undefined); assert.equal(projectOf('/tmp/scratch-2026-01-01-ab'), undefined); assert.equal(projectOf('G:\\'), undefined); assert.equal(projectOf(undefined), undefined)
  assert.equal([...projectOf(`/a/${'x'.repeat(99)}`)].length, 40)
  const w = await world(100)
  assert.match(await w.run(['name', 'SecretProject', 'The', 'App']), /called The App/)
  await w.hook({ hook_event_name: 'UserPromptSubmit' }); assert.equal(w.lives[0].project, 'The App'); w.end()
})
test('what a chat is called, by its file if it is not running', async () => {
  const rows = '{"type":"custom-title","customTitle":"Mine"}\n{"type":"ai-title","aiTitle":"Old"}\n{"type":"user","text":"{\\"type\\":\\"ai-title\\"}"}\n{"type":"ai-title","aiTitle":"New"}\n'
  assert.equal(titleIn(rows), 'Mine'); assert.equal(titleIn(rows.slice(rows.indexOf('\n') + 1)), 'New'); assert.equal(titleIn(''), undefined)
  const w = await world(100); const file = join(w.home, 't.jsonl'); writeFileSync(file, 'x'.repeat(2_000_000) + '\n' + rows)
  await w.hook({ hook_event_name: 'UserPromptSubmit', session_id: 'other', transcript_path: file }); assert.equal(w.lives[0].title, 'Mine'); w.end()
})
test('how long nobody touched a Mac or a Linux computer', () => {
  assert.equal(macIdle('  |   "HIDIdleTime" = 61234567890\n'), 61); assert.equal(macIdle('nothing'), undefined)
  assert.equal(linuxIdle('(uint64 45678,)\n'), 45); assert.equal(linuxIdle('3999\n'), 3); assert.equal(linuxIdle(''), undefined)
})
test('a relay has to be a safe address', async () => {
  const w = await world(0)
  const say = url => w.run(['relay', url])
  assert.match(await say('http://x.example'), /not the address/); assert.match(await say('https://x.example/path'), /not the address/); w.end()
})
test('the phone gets the costumes once, and again when they change', async () => {
  const w = await world(100)
  await w.hook({ hook_event_name: 'UserPromptSubmit' }); await w.hook({ hook_event_name: 'Stop' })
  assert.equal(w.closets.length, 1); assert.deepEqual(Object.keys(w.closets[0].costumes).sort(), ['my/Red Coat', 'my/crown', 'my/hat']); assert.equal(w.closets[0].by, 'Bearer t')
  writeFileSync(join(w.home, 'costumes', 'my', 'new.json'), '{"name":"New","hat":{"picture":["gg"]}}')
  await w.hook({ hook_event_name: 'UserPromptSubmit' }); assert.equal(w.closets.length, 2); assert.ok(w.closets[1].costumes['my/new']); w.end()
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

test('the count of every runner', () => {
  assert.equal(failing('=== 2 failed, 3 passed in 0.12s ==='), 2)
  assert.equal(failing('1 failed, 2 passed, 1 error in 3.1s'), 2)
  assert.equal(failing('Test Suites: 1 failed, 1 total\nTests:       4 failed, 9 passed, 13 total'), 4)
  assert.equal(failing(' Test Files  1 failed (1)\n      Tests  \x1b[31m3 failed\x1b[39m | 5 passed (8)'), 3)
  assert.equal(failing('ℹ tests 8\nℹ pass 8\nℹ fail 0'), 0)
  assert.equal(failing('test result: ok. 3 passed; 0 failed; 0 ignored\ntest result: FAILED. 3 passed; 2 failed; 0 ignored'), 2)
  assert.equal(failing('18 tests completed, 5 failed'), 5)
  assert.equal(failing('BUILD SUCCESSFUL in 3s'), 0)
  assert.equal(failing('2 failed attempts to log in'), undefined)
})
test('which tests a command runs', () => {
  assert.equal(testsIn('cd app && npm test 2>&1 | tail -5'), '*'); assert.equal(testsIn('./gradlew :app:testDebugUnitTest'), '*')
  assert.equal(testsIn('git commit -m "x"'), undefined); assert.notEqual(testsIn('pytest tests/a.py'), '*')
  assert.equal(testsIn('pytest tests/a.py | tail'), testsIn('pytest tests/a.py 2>&1'))
})
test('a boss is hurt by its own tests or by all of them', () => {
  const boss = fought(undefined, '*', 3)
  assert.deepEqual(boss, { tests: '*', left: 3, most: 3 })
  assert.equal(fought(boss, 'part', 0).left, 3); assert.equal(fought(boss, '*', 1).left, 1); assert.equal(fought(boss, '*', 5).most, 5)
  assert.equal(fought(undefined, '*', 0), undefined); assert.equal(fought({ ...boss, left: 0 }, '*', 0), undefined)
})
test('on the stand he hears of the work and the boss, but not what it is about', async () => {
  const w = await world(1); w.stand.isOn = true
  const run = (output, isBad) => w.hook({ hook_event_name: isBad ? 'PostToolUseFailure' : 'PostToolUse', tool_name: 'Bash', tool_input: { command: 'npm test hush' }, ...(isBad ? { error: output } : { tool_response: { stdout: output } }) })
  await w.hook({ hook_event_name: 'UserPromptSubmit', prompt: 'hush' })
  await run('Tests: 3 failed, 1 passed', true); await run('Tests: 1 failed, 3 passed', true); await run('Tests: 4 passed')
  await w.hook({ hook_event_name: 'Stop' })
  assert.deepEqual(w.lives.map(one => [one.is, one.left]), [['work', undefined], ['work', 3], ['work', 1], ['work', 0], ['done', 0]])
  assert.doesNotMatch(w.lives.map(one => one.text).join(), /hush|npm|secretproject/i); w.end()
})
test('off the stand the phone only hears that a turn began and ended', async () => {
  const w = await world(1)
  await w.hook({ hook_event_name: 'UserPromptSubmit' })
  for (let i = 0; i < 3; i++) await w.hook({ hook_event_name: 'PostToolUse', ...ASK })
  await w.hook({ hook_event_name: 'Stop' })
  await w.hook({ hook_event_name: 'SessionEnd' })
  assert.deepEqual(w.lives.map(one => one.is), ['work', 'done', 'gone']); w.end()
})
test('stopped by you, he goes', async () => {
  const w = await world(100)
  const waits = w.hook({ hook_event_name: 'PermissionRequest', ...ASK })
  await until(() => w.heard.length === 1); await w.hook({ hook_event_name: 'Interrupt' }); await waits
  assert.deepEqual(w.heard.map(one => one.kind), ['need', 'clear']); w.end()
})
