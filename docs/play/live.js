// Live turns: instead of texting every turn, both phones leave their newest turn on a few public Nostr relays (open,
// free, no account). The random key in the game's link does three jobs: it names the two places to look, it signs what's
// left there, and it locks it, so the relays and everyone else only ever see scrambled bytes. All that's in there are
// game codes: no names, numbers or texts. Each side has one place that's overwritten every turn and expires after a
// week. Orbit's side is engine/LiveRelay.kt and engine/LiveGames.kt.
'use strict'
;(function (root) {
  const RELAYS = root.ORBIT_RELAYS || ['wss://nos.lol', 'wss://relay.primal.net', 'wss://offchain.pub']
  const KIND = 30078, SPOT = 'orbit-game', enc = new TextEncoder()
  const hex = b => Array.from(b, x => x.toString(16).padStart(2, '0')).join('')
  const unhex = h => Uint8Array.from(h.match(/../g) || [], x => parseInt(x, 16))
  const sha = async (...parts) => { const all = new Uint8Array(parts.reduce((n, p) => n + p.length, 0)); let i = 0; for (const p of parts) { all.set(p, i); i += p.length } return new Uint8Array(await crypto.subtle.digest('SHA-256', all)) }

  // ---- Signing the way relays expect (BIP-340 on secp256k1)
  const P = 2n ** 256n - 2n ** 32n - 977n, N = 0xFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141n
  const G = [0x79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798n, 0x483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8n]
  const mod = (a, m) => { const r = a % m; return r < 0n ? r + m : r }
  const inv = (a, m) => { let [x, y, u, v] = [mod(a, m), m, 1n, 0n]; while (x > 1n) { const q = y / x;[x, y, u, v] = [y - q * x, x, v - q * u, u] } return mod(u, m) }
  function add(a, b) {
    if (!a) return b; if (!b) return a
    if (a[0] === b[0] && a[1] !== b[1]) return null
    const l = a[0] === b[0] ? mod(3n * a[0] * a[0] * inv(2n * a[1], P), P) : mod((b[1] - a[1]) * inv(b[0] - a[0], P), P), x = mod(l * l - a[0] - b[0], P)
    return [x, mod(l * (a[0] - x) - a[1], P)]
  }
  const mul = k => { let r = null, q = G; for (; k; k >>= 1n) { if (k & 1n) r = add(r, q); q = add(q, q) } return r }
  const num = b => BigInt('0x' + hex(b)), bytes = n => unhex(n.toString(16).padStart(64, '0'))
  const tagged = async (tag, ...p) => { const t = await sha(enc.encode(tag)); return sha(t, t, ...p) }
  async function sign(msg, secret, aux) {
    const p = mul(secret), d = p[1] & 1n ? N - secret : secret, px = bytes(p[0]), t = bytes(d ^ num(await tagged('BIP0340/aux', aux)))
    const k0 = mod(num(await tagged('BIP0340/nonce', t, px, msg)), N), r = mul(k0), k = r[1] & 1n ? N - k0 : k0, rx = bytes(r[0])
    const e = mod(num(await tagged('BIP0340/challenge', rx, px, msg)), N)
    return hex(rx) + hex(bytes(mod(k + e * d, N)))
  }
  /** The place of one side: 'a' made the key, 'b' got it in a link. */
  async function side(key, who) { const secret = mod(num(await sha(enc.encode(`orbit-${who}:${key}`))), N - 1n) + 1n; return { secret, pub: hex(bytes(mul(secret)[0])) } }
  const lock = async key => crypto.subtle.importKey('raw', await sha(enc.encode('orbit-lock:' + key)), 'AES-GCM', false, ['encrypt', 'decrypt'])
  async function seal(k, text) { const iv = crypto.getRandomValues(new Uint8Array(12)), c = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, k, enc.encode(text))); return btoa(String.fromCharCode(...iv, ...c)) }
  async function unseal(k, text) { const b = Uint8Array.from(atob(text), c => c.charCodeAt(0)); return new TextDecoder().decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: b.slice(0, 12) }, k, b.slice(12))) }
  async function event(s, content, at, kind = KIND, tags = [['d', SPOT], ['expiration', String(at + 7 * 86400)]]) {
    const id = await sha(enc.encode(JSON.stringify([0, s.pub, at, kind, tags, content])))
    return { id: hex(id), pubkey: s.pub, created_at: at, kind, tags, content, sig: await sign(id, s.secret, crypto.getRandomValues(new Uint8Array(32))) }
  }

  /** The friend's side of a live game. [on].turn(state) = a turn arrived (each once), [on].got(game, turn) = the other phone has it. */
  function Live(key, on, store) {
    const seen = new Map(), socks = new Map(), waiting = new Map(), mine = store.get() || { at: 0, c: [], g: '' }
    let ready = null, dead = false, last = null, out = null, ended = 0, whenOpen = () => { }, hiddenAt = 0
    const setup = (async () => ({ a: await side(key, 'a'), b: await side(key, 'b'), lock: await lock(key) }))()
    async function take(ev) {
      const k = await setup
      if (!ev || typeof ev.content !== 'string' || ev.content.length > 4000 || (ev.pubkey !== k.a.pub && ev.pubkey !== k.b.pub)) return
      // Only someone with the link can lock something that opens with it
      let m; try { m = JSON.parse(await unseal(k.lock, ev.content)) } catch (e) { return }
      if (!m || !Array.isArray(m.c)) return
      const theirs = ev.pubkey === k.a.pub
      m.c.slice(0, 3).reverse().forEach(code => {
        const s = Core.decode(code); if (!s) return
        const was = seen.get(s.g + s.id); if (was && !Core.later(was, s)) return
        seen.set(s.g + s.id, s); last = s; if (theirs) on.turn(s)
      })
      const got = theirs && /^([fdpw][a-z0-9]{5})\.(\d{1,3})$/.exec(m.g || ''); if (got) on.got(got[1], +got[2])
    }
    function connect(url, tries) {
      if (dead) return
      let ws; try { ws = new WebSocket(url) } catch (e) { return }
      socks.set(url, ws)
      const hello = async () => { const k = await setup; if (ws.readyState !== 1) return; ws.send(JSON.stringify(['REQ', 'g', { authors: [k.a.pub, k.b.pub], kinds: [KIND], '#d': [SPOT] }])); if (out) ws.send(out) }
      let again = 2
      ws.onopen = hello
      ws.onmessage = async e => {
        let m; try { m = JSON.parse(e.data) } catch (x) { return }
        tries = 0
        if (m[0] === 'EVENT') await take(m[2])
        else if (m[0] === 'EOSE') { ended++; whenOpen() }
        else if (m[0] === 'OK' && m[2] === true && waiting.has(m[1])) waiting.get(m[1])(true)
        // Some relays want to know it's really this side asking (NIP-42)
        else if (m[0] === 'AUTH') { const k = await setup; ws.send(JSON.stringify(['AUTH', await event(k.b, '', Math.floor(Date.now() / 1000), 22242, [['relay', url], ['challenge', String(m[1])]])])) }
        else if ((m[0] === 'OK' || m[0] === 'CLOSED') && /^auth-required/.test(m[m.length - 1]) && again-- > 0) setTimeout(hello, 400)
      }
      ws.onclose = () => { if (socks.get(url) === ws && !dead) setTimeout(() => { if (socks.get(url) === ws) connect(url, tries + 1) }, Math.min(30000, 1000 * 2 ** tries)) }
    }
    const all = () => RELAYS.forEach(u => { const w = socks.get(u); socks.delete(u); if (w) w.close(); connect(u, 0) })
    // Phones cut the line while the page is in the background: start over on the way back
    const back = () => { if (document.visibilityState !== 'visible') hiddenAt = Date.now(); else if (hiddenAt && Date.now() - hiddenAt > 4000) all() }
    async function publish() {
      const k = await setup; mine.at = Math.max(Math.floor(Date.now() / 1000), mine.at + 1); store.set(mine)
      const ev = await event(k.b, await seal(k.lock, JSON.stringify({ c: mine.c, g: mine.g })), mine.at); out = JSON.stringify(['EVENT', ev])
      return new Promise(done => {
        const end = ok => { waiting.delete(ev.id); clearTimeout(t); done(ok) }, t = setTimeout(() => end(false), 6000)
        waiting.set(ev.id, end)
        // Nobody on the line: don't wait for the next try
        if (ready && ![...socks.values()].some(w => w.readyState < 2)) all()
        socks.forEach(w => { if (w.readyState === 1) w.send(out) })
      })
    }
    return {
      key,
      /** Connects and reads what's there. Resolves when one relay has answered and the others had a moment to. */
      start() {
        return ready = ready || new Promise(done => {
          document.addEventListener('visibilitychange', back); addEventListener('online', all)
          let t = 0; whenOpen = () => { if (ended >= RELAYS.length) setTimeout(done, 30); else if (!t) t = setTimeout(done, 700) }
          all()
        })
      },
      /** Leaves your turn for them. False = no relay took it. */
      turn(s) { const code = Core.encode(s), name = s.g + s.id; seen.set(name, s); mine.c = [code, ...mine.c.filter(c => { const o = Core.decode(c); return o && o.g + o.id !== name })].slice(0, 3); return publish() },
      got(s) { mine.g = `${s.g}${s.id}.${s.turn}`; return publish() },
      last: () => last,
      newest: (g, id) => seen.get(g + id),
      stop() { dead = true; socks.forEach(w => w.close()); document.removeEventListener('visibilitychange', back); removeEventListener('online', all) },
    }
  }
  const api = { Live, sign, side, lock, seal, unseal, event, unhex, hex, RELAYS }
  if (typeof module !== 'undefined') module.exports = api
  else { root.Live = Live; root.Wire = api }
})(typeof window === 'undefined' ? globalThis : window)
