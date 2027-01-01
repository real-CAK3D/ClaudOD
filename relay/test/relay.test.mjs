import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { createHash, randomBytes } from 'node:crypto'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { after, before, test } from 'node:test'
import { fileURLToPath } from 'node:url'

const PORT = 18787
const AT = `http://127.0.0.1:${PORT}`
const ROOT = fileURLToPath(new URL('..', import.meta.url))
const keep = mkdtempSync(join(tmpdir(), 'relay-'))
let server
before(async () => {
  server = spawn(process.execPath, [join(ROOT, 'node_modules/wrangler/bin/wrangler.js'), 'dev', '--ip', '127.0.0.1', '--port', String(PORT), '--persist-to', keep, '--show-interactive-dev-session=false'], { cwd: ROOT, stdio: ['ignore', 'pipe', 'pipe'], env: { ...process.env, WRANGLER_SEND_METRICS: 'false', CI: '1' } })
  let said = ''; server.stdout.on('data', d => (said += d)); server.stderr.on('data', d => (said += d))
  for (let i = 0; i < 90 && server.exitCode === null && !/failed to start/.test(said); i++) { try { if ((await fetch(AT)).ok) return } catch { /* Not yet. */ } await new Promise(done => setTimeout(done, 500)) }
  throw new Error(`The relay did not start: ${said.slice(-1500)}`)
})
after(async () => {
  if (process.platform === 'win32') await new Promise(done => spawn('taskkill', ['/pid', String(server.pid), '/t', '/f'], { stdio: 'ignore' }).on('exit', done)); else server.kill()
  try { rmSync(keep, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }) } catch { /* The system cleans it up. */ }
})

const fresh = () => randomBytes(32).toString('hex')
const hash = text => createHash('sha256').update(text).digest('hex')
const call = async (path, key, body = {}) => { const r = await fetch(AT + path, { method: 'POST', headers: { ...(key && { Authorization: `Bearer ${key}` }) }, body: typeof body === 'string' ? body : JSON.stringify(body) }); return { status: r.status, ...(await r.json()) } }
async function listen(key) {
  const ws = new WebSocket(`${AT.replace('http', 'ws')}/listen`, { headers: { Authorization: `Bearer ${key}` } })
  const heard = []; ws.onmessage = e => heard.push(JSON.parse(e.data))
  await new Promise((done, no) => { ws.onopen = done; ws.onerror = () => no(new Error('refused')) })
  return { ws, heard, until: async n => { for (let i = 0; i < 60 && heard.length < n; i++) await new Promise(done => setTimeout(done, 50)); return heard } }
}
/** The first phone. It is the same one for all of the tests, as only one gets in without a ticket. */
const host = fresh()
async function phone() { const [key, ticket] = [fresh(), fresh()]; await call('/open', host); await call('/ticket', host, { key: hash(ticket) }); assert.equal((await call('/open', key, { from: hash(host), ticket })).status, 200); return { key, box: hash(key), ticket } }

test('only the first gets in without a ticket, and a ticket is good once', async () => {
  assert.equal((await call('/open', host)).box, hash(host)); assert.equal((await call('/open', host)).status, 200)
  assert.equal((await call('/open', fresh())).status, 403)
  const { ticket, key } = await phone()
  assert.equal((await call('/open', fresh(), { from: hash(host), ticket })).status, 403)
  assert.equal((await call('/open', key)).status, 200)
  assert.equal((await call('/open')).status, 401); assert.equal((await call('/allow', fresh(), { key: fresh() })).status, 403)
})
test('only who was allowed can send, until that is taken back', async () => {
  const { key, box } = await phone(); const friend = fresh()
  assert.equal((await call(`/to/${box}`, friend, 'a')).status, 403)
  await call('/allow', key, { key: hash(friend) })
  assert.deepEqual(await call(`/to/${box}`, friend, 'a'), { status: 200, there: false })
  // The name of the box doesn't open it, and a friend's key doesn't either.
  await assert.rejects(listen(box)); await assert.rejects(listen(friend))
  await call('/forbid', key, { key: hash(friend) }); assert.equal((await call(`/to/${box}`, friend, 'b')).status, 403)
})
test('what came meanwhile is kept until it was got', async () => {
  const { key, box } = await phone(); const friend = fresh(); await call('/allow', key, { key: hash(friend) })
  await call(`/to/${box}`, friend, 'one'); await call(`/to/${box}`, friend, 'two')
  const a = await listen(key); assert.deepEqual((await a.until(2)).map(m => m.body), ['one', 'two'])
  assert.deepEqual(await call(`/to/${box}`, friend, 'three'), { status: 200, there: true }); await a.until(3)
  a.ws.send(JSON.stringify({ got: a.heard[1].n })); await new Promise(done => setTimeout(done, 200)); a.ws.close()
  const b = await listen(key); assert.deepEqual((await b.until(1)).map(m => m.body), ['three'])
  // A second one takes the place of the first.
  const closed = new Promise(done => (b.ws.onclose = e => done(e.code))); const c = await listen(key); assert.equal(await closed, 4000); c.ws.close()
})
test('not too much, and not too large', async () => {
  const { key, box } = await phone(); const friend = fresh(); await call('/allow', key, { key: hash(friend) })
  assert.equal((await call(`/to/${box}`, friend, 'x'.repeat(24_001))).status, 413)
  const all = []; for (let i = 0; i < 125; i++) all.push((await call(`/to/${box}`, friend, `${i}`)).status)
  assert.ok(all.includes(429)); assert.ok(all.slice(0, 60).every(one => one === 200))
})
test('one who sends a lot doesn\'t push out the others', async () => {
  const { key, box } = await phone(); const [loud, calm] = [fresh(), fresh()]; for (const one of [loud, calm]) await call('/allow', key, { key: hash(one) })
  await call(`/to/${box}`, calm, 'calm'); for (let i = 0; i < 45; i++) await call(`/to/${box}`, loud, `${i}`)
  const all = (await (await listen(key)).until(31)).map(m => m.body); assert.equal(all.length, 31); assert.equal(all[0], 'calm'); assert.equal(all.at(-1), '44')
})
test('an invitation has a page, and that sends nothing on', async () => {
  const r = await fetch(`${AT}/i`); const page = await r.text()
  assert.match(page, /clawdod:\/\/friend#/); assert.match(r.headers.get('content-security-policy'), /default-src 'none'/); assert.equal((await fetch(`${AT}/x`)).status, 401)
})
