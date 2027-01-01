// Brings ClawdOD's messages from one phone to a friend's. They are locked on the phones, so in here nobody can read them.
// Every phone has a mailbox. Its name is the hash of the key that opens it, so whoever knows the name still can't look inside.
// Only who was given a key of their own can put something in, and the owner can take that key back.
import { DurableObject } from 'cloudflare:workers'

const HOUR = 3600_000
/** How much a mailbox holds, and for how long. Old news is of no use to anyone. */
const [KEEPS, LARGE, FRIENDS, A_MINUTE] = [HOUR, 24_000, 50, 60]
/** Of that, each friend has a part, so that one who sends a lot can't push out what the others sent. */
const EACH = 30
const KEY = /^[0-9a-f]{64}$/
const json = (body, status = 200) => Response.json(body, { status, headers: { 'Cache-Control': 'no-store' } })
const hash = async text => [...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text)))].map(one => one.toString(16).padStart(2, '0')).join('')
const keyOf = request => { const key = /^Bearer ([0-9a-f]{64})$/.exec(request.headers.get('Authorization') ?? '')?.[1]; return key }

/** The first phone that comes gets in without a ticket: that is whoever put this online. All others need one from a phone that is in. */
export class Door extends DurableObject {
  async first(box) {
    const was = await this.ctx.storage.get('first')
    if (was === undefined) { await this.ctx.storage.put('first', box); return true }
    return was === box
  }
}

export class Box extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env)
    this.sql = ctx.storage.sql
    if (this.isOpen()) this.prepare()
    /** How much each friend sent in this minute. Lost when it sleeps, which it doesn't while somebody sends a lot. */
    this.sent = new Map()
  }
  /** Nothing is kept for a mailbox that nobody opened, whatever name a stranger makes up. */
  isOpen() { return this.sql.exec("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'mine'").toArray().length > 0 && this.sql.exec('SELECT 1 FROM mine').toArray().length > 0 }
  prepare() {
    this.sql.exec('CREATE TABLE IF NOT EXISTS mine (is_open INTEGER)')
    this.sql.exec('CREATE TABLE IF NOT EXISTS friends (key TEXT PRIMARY KEY)')
    this.sql.exec('CREATE TABLE IF NOT EXISTS tickets (key TEXT PRIMARY KEY, until INTEGER)')
    this.sql.exec('CREATE TABLE IF NOT EXISTS letters (n INTEGER PRIMARY KEY AUTOINCREMENT, whose TEXT, body TEXT, at INTEGER)')
  }
  open() { if (!this.isOpen()) { this.prepare(); this.sql.exec('INSERT INTO mine VALUES (1)') } }

  /** A ticket lets one new phone in, within a day. */
  addTicket(key) {
    this.sql.exec('DELETE FROM tickets WHERE until < ?', Date.now())
    if (this.sql.exec('SELECT COUNT(*) AS n FROM tickets').one().n >= 20) return false
    this.sql.exec('INSERT OR REPLACE INTO tickets VALUES (?, ?)', key, Date.now() + 24 * HOUR); return true
  }
  useTicket(key) { return this.isOpen() && this.sql.exec('DELETE FROM tickets WHERE key = ? AND until >= ? RETURNING key', key, Date.now()).toArray().length > 0 }

  allow(key) {
    if (this.sql.exec('SELECT COUNT(*) AS n FROM friends WHERE key <> ?', key).one().n >= FRIENDS) return false
    this.sql.exec('INSERT OR IGNORE INTO friends VALUES (?)', key); return true
  }
  forbid(key) { this.sql.exec('DELETE FROM friends WHERE key = ?', key) }

  async put(key, body) {
    if (!this.isOpen() || this.sql.exec('SELECT 1 FROM friends WHERE key = ?', key).toArray().length === 0) return { status: 403 }
    const minute = Math.floor(Date.now() / 60_000)
    const was = this.sent.get(key)
    const n = was?.minute === minute ? was.n + 1 : 1
    this.sent.set(key, { minute, n })
    if (n > A_MINUTE) return { status: 429 }
    this.sql.exec('DELETE FROM letters WHERE at < ?', Date.now() - KEEPS)
    const { n: number } = this.sql.exec('INSERT INTO letters (whose, body, at) VALUES (?, ?, ?) RETURNING n', key, body, Date.now()).one()
    this.sql.exec('DELETE FROM letters WHERE whose = ? AND n NOT IN (SELECT n FROM letters WHERE whose = ? ORDER BY n DESC LIMIT ?)', key, key, EACH)
    await this.ctx.storage.setAlarm(Date.now() + KEEPS + 1000)
    const there = this.ctx.getWebSockets()
    for (const one of there) try { one.send(JSON.stringify({ n: number, body })) } catch { /* It is gone. It hears of it next time. */ }
    return { status: 200, isThere: there.length > 0 }
  }
  alarm() { if (this.isOpen()) this.sql.exec('DELETE FROM letters WHERE at < ?', Date.now() - KEEPS) }

  /** Only its owner gets here. What came meanwhile is told first. */
  fetch() {
    const [mine, its] = Object.values(new WebSocketPair())
    for (const old of this.ctx.getWebSockets()) try { old.close(4000, 'another one came') } catch { /* Gone already. */ }
    this.ctx.acceptWebSocket(its)
    for (const { n, body } of this.sql.exec('SELECT n, body FROM letters WHERE at >= ? ORDER BY n', Date.now() - KEEPS)) its.send(JSON.stringify({ n, body }))
    return new Response(null, { status: 101, webSocket: mine })
  }
  /** What the phone has got is thrown away. */
  webSocketMessage(ws, text) {
    try { const { got } = JSON.parse(text); if (Number.isSafeInteger(got)) this.sql.exec('DELETE FROM letters WHERE n <= ?', got) } catch { ws.close(1003, 'not understood') }
  }
  webSocketClose(ws, code) { try { if (code >= 1000 && code < 5000 && ![1004, 1005, 1006, 1015].includes(code)) ws.close(code); else ws.close() } catch { /* Closed already. */ } }
}

/** Where an invitation leads. What it says stays behind the #, which a browser sends to nobody, so the page has to read it. */
const PAGE = `<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><meta name="robots" content="noindex"><title>ClawdOD</title>
<style>body{background:#1f1e1d;color:#f4f1ea;font:18px/1.5 system-ui;margin:0;padding:12vh 24px;text-align:center}a{display:block;max-width:320px;margin:16px auto;padding:16px;border-radius:12px;background:#d97757;color:#1f1e1d;text-decoration:none;font-weight:600}a.b{background:#3a3835;color:#f4f1ea}p{max-width:420px;margin:16px auto}</style>
<h1>A friend invites you</h1><p>to see each other’s Clawds in ClawdOD, on an Android phone.</p>
<a id="open" href="#">Open in ClawdOD</a><a class="b" href="https://github.com/real-CAK3D/ClawdOD">I don’t have it yet</a>
<p id="bad" hidden>This link is not complete. Ask for a new one.</p>
<script>const it=location.hash.slice(1);if(/^[\\w-]{40,2000}$/.test(it))document.getElementById('open').href='clawdod://friend#'+it;else{document.getElementById('open').hidden=true;document.getElementById('bad').hidden=false}</script></html>`

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url)
    const is = (method, path) => request.method === method && pathname === path
    if (is('GET', '/i')) return new Response(PAGE, { headers: { 'Content-Type': 'text/html; charset=utf-8', 'Referrer-Policy': 'no-referrer', 'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'" } })
    if (is('GET', '/')) return json({ is: 'clawdod-relay', v: 1 })

    const key = keyOf(request)
    if (key === undefined) return json({}, 401)
    const to = /^\/to\/([0-9a-f]{64})$/.exec(pathname)?.[1]
    if (to !== undefined && request.method === 'POST') {
      if (Number(request.headers.get('Content-Length') ?? LARGE + 1) > LARGE) return json({}, 413)
      const body = await request.text()
      if (body.length > LARGE) return json({}, 413)
      const { status, isThere } = await env.BOX.getByName(to).put(await hash(key), body)
      return json({ there: isThere === true }, status)
    }

    // All else is for the owner of a mailbox, and the key says which one that is.
    const name = await hash(key)
    const box = env.BOX.getByName(name)
    if (is('POST', '/open')) {
      const { from, ticket } = await request.json().catch(() => ({}))
      const isIn = (await box.isOpen()) || (await env.DOOR.getByName('door').first(name)) || (KEY.test(from) && KEY.test(ticket) && (await env.BOX.getByName(from).useTicket(await hash(ticket))))
      if (!isIn) return json({}, 403)
      await box.open()
      return json({ box: name })
    }
    if (!(await box.isOpen())) return json({}, 403)
    if (is('GET', '/listen')) return request.headers.get('Upgrade')?.toLowerCase() === 'websocket' ? box.fetch(request) : json({}, 426)
    if (is('POST', '/ticket') || is('POST', '/allow') || is('POST', '/forbid')) {
      const { key: given } = await request.json().catch(() => ({}))
      if (!KEY.test(given)) return json({}, 400)
      if (pathname === '/forbid') { await box.forbid(given); return json({}) }
      return json({}, (await (pathname === '/ticket' ? box.addTicket(given) : box.allow(given))) ? 200 : 409)
    }
    return json({}, 404)
  },
}
