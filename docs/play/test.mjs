// node docs/play/test.mjs — rules and link format. Also writes the samples the Android tests read.
import assert from 'node:assert/strict'
import { createRequire } from 'node:module'
import { readFileSync, writeFileSync } from 'node:fs'
const C = createRequire(import.meta.url)('./core.js')
const here = new URL('.', import.meta.url)
const samples = []
const sample = s => { const code = C.encode(s), st = C.status(s); assert.deepEqual(C.decode(code), s, code); samples.push([code, st.over ? st.winner : 'open'].join(' ')); return s }

// Four in a row, played at random to the end
for (let n = 0; n < 200; n++) {
  let s = C.create('f')
  while (!C.status(s).over) { const next = C.play.f(s, Math.floor(Math.random() * 7)); if (next) s = next; if (n < 3) s.turn && sample(s) }
  assert.deepEqual(C.decode(C.encode(s)), s)
  assert.equal(C.play.f(s, 0), null, 'no playing on after the end')
}
assert.equal(C.status({ g: 'f', turn: 7, moves: '0101010' }).winner, 0)
// Darts
const at = (x, y) => C.dartScore(C.dartAt(x, y)).points
assert.equal(at(0, 0), 50); assert.equal(at(0.08, 0), 25); assert.equal(at(0, -0.61), 60); assert.equal(at(0, -0.96), 40)
assert.equal(at(0, 0.8), 3); assert.equal(at(0.8, 0), 6); assert.equal(at(-0.8, 0), 11); assert.equal(at(1.2, 1.2), 0)
assert.deepEqual(C.dartsLeft(20, [C.dartAt(0, -0.61)]), { left: 20, bust: true })
for (let n = 0; n < 60; n++) {
  let s = C.create('d'), i = 0
  while (!C.status(s).over && i++ < 190) { const darts = []; for (let k = 0; k < 3; k++) { darts.push(C.dartAt(Math.random() * 1.6 - 0.8, Math.random() * 1.6 - 0.8)); const l = C.dartsLeft(s.left[s.turn % 2], darts); if (l.bust || !l.left) break } s = C.play.d(s, darts); n < 2 ? sample(s) : assert.deepEqual(C.decode(C.encode(s)), s) }
}
// Cup pong: a throw always lands the same, straight shots go in, and turns end
const perfect = i => C.shotFrom(C.CUPS[i].x / 1.05, (C.CUPS[i].z - 0.2) / 1.05)
for (let i = 0; i < 6; i++) { const s = perfect(i); assert.equal(C.throwBall(s, 63).hit, i, 'cup ' + i); assert.deepEqual(C.throwBall(s, 63), C.throwBall(s, 63)); assert.notEqual(C.throwBall(s, 63 & ~(1 << i)).hit, i) }
let sink = 0
for (let n = 0; n < 60; n++) {
  let s = C.create('p'), i = 0
  while (!C.status(s).over && i++ < 150) {
    const shots = []; let cups = s.cups[1 - s.turn % 2]
    while (cups && C.moreShots(shots)) { const t = C.shotFrom(Math.random() * 2 - 1, 6.5 + Math.random() * 2.2); t.hit = C.throwBall(t, cups).hit; if (t.hit >= 0) { cups &= ~(1 << t.hit); sink++ } shots.push(t) }
    s = C.play.p(s, shots); n < 2 ? sample(s) : assert.deepEqual(C.decode(C.encode(s)), s)
  }
}
assert.ok(sink > 100)
// Word hunt
const words = readFileSync(new URL('words.txt', here), 'utf8').trim().split('\n')
assert.deepEqual([...words].sort(), words)
let boards = 0
for (let seed = 1; seed < 40; seed++) { const cells = C.letters(seed); assert.equal(cells.length, 16); const f = C.solve(cells, words); if (f.size >= 60) boards++; for (const w of f) assert.ok(w.length >= 3 && words.includes(w)) }
assert.ok(boards > 8, 'enough good boards: ' + boards)
let w = C.play.w(C.create('w', 12), { score: 1200, words: 5, best: 'stone' }); sample(w)
sample(C.play.w(w, { score: 900, words: 4, best: 'tone' })); sample(C.play.w(w, { score: 1200, words: 0, best: '' }))
// Nonsense and cheating
const bad = ['', 'x', 'f1', 'f1.abcde.1', 'f1.abcde.2.3', 'f1.abcde.7.0000000', 'f1.abcde.8.01010102', 'f1.ABCDE.1.3', 'f1.abcde.1.9', 'f2.abcde.1.3', 'f1.abcde.1.3.4', 'd1.abcde.1.0.301.301.AAAA', 'd1.abcde.1.301.0.301.AAAA', 'd1.abcde.1.301.301.301.AAA',
  'p1.abcde.1.63.63.AAAA0', 'p1.abcde.1.0.62.AAAA0', 'p1.abcde.1.63.62.AAAA0AAAA0', 'p1.abcde.1.64.63.AAAA-', 'w1.abcde.1.5', 'w1.abcde.3.5.1-1-abc.1-1-abc.1-1-abc', 'w1.abcde.1.5.1-1-<b>', 'w1.abcde.1.5.1-1-ABC', 'f1.abcde.1.3' + '0'.repeat(300), 'constructor', '__proto__.a.1', 'f1.abcde.01.3']
bad.forEach(t => assert.equal(C.decode(C.sign(t)), null, t))
assert.ok(C.decode(C.sign('f1.abcde.1.3'))); assert.equal(C.decode('f1.abcde.1.3'), null)
samples.forEach(l => { const t = l.split(' ')[0]; assert.match(t, /[a-z0-9]$/); assert.equal(C.decode(t.slice(0, -1)), null); assert.equal(C.decode(t.slice(0, -3)), null) })
assert.equal(C.decode(null), null)
// Who to text back, and the key of a live game. The same link is checked in GamesTest.kt
const base = 'f1.abcde.1.3.1', linkWithBoth = base + '~kabc123def456~n657ggid5l'
{ const r = C.split(linkWithBoth); assert.deepEqual(r, { code: base, to: '+13375550101', key: 'abc123def456' }); assert.ok(C.decode(r.code)) }
assert.deepEqual(C.split(base), { code: base, to: null, key: null }); assert.equal(C.split(base + '~n657ggid5l').to, '+13375550101')
for (let i = 1; i < 10; i++) assert.equal(C.split(linkWithBoth.slice(0, -i)).to, null, 'cut off by ' + i)
for (const x of ['~', '~zz', '~javascript', '~n1&body=x', '~~', '~nzzzzzzzzzzaa', '~kABC123DEF456', '~kabc', '~kabc123def4567']) { const r = C.split(base + x); assert.equal(r.to, null, x); assert.equal(r.key, null, x) }
{ const at = m => C.decode(C.sign('f1.abcde.' + m.length + '.' + m)); assert.ok(C.later(at('33'), at('334'))); assert.ok(!C.later(at('334'), at('33'))); assert.ok(!C.later(at('33'), at('434'))); assert.ok(!C.later(at('33'), null)) }
for (let i = 0; i < 20000; i++) { const t = samples[i % samples.length].split(' ')[0].split(''); t[Math.floor(Math.random() * (t.length - 2))] = 'aZ0.9-_<%'[i % 9]; const s = C.decode(C.sign(t.join('').slice(0, -2))); if (s) assert.deepEqual(C.decode(C.encode(s)), s) }
const longest = Math.max(...samples.map(s => s.split(' ')[0].length)); assert.ok(longest < 110, 'links stay short: ' + longest)
if (process.argv[2]) writeFileSync(process.argv[2], samples.concat(bad.filter(b => b && !b.includes(' ')).map(b => C.sign(b) + ' bad')).join('\n') + '\n')
console.log(`ok: ${samples.length} samples, longest code ${longest}, ${boards}/39 boards with 60+ words`)

// Live turns: signing (the official BIP-340 test), and a message only the key opens. The same ones are in LiveGamesTest.kt
const W = createRequire(import.meta.url)('./live.js')
assert.equal(await W.sign(new Uint8Array(32), 3n, new Uint8Array(32)), 'e907831f80848d1069a5371b402410364bdf1c5f8307b0084c55f1ce2dca821525f66a4a85ea8b71e482a74f382d2ce5ebeee8fdb2172f477df4900d310536c0')
const kk = await W.lock('abc123def456'), sealed = await W.seal(kk, '{"c":["x"],"g":""}')
assert.equal(await W.unseal(kk, sealed), '{"c":["x"],"g":""}'); await assert.rejects(W.unseal(await W.lock('abc123def457'), sealed))
assert.equal(await W.unseal(kk, 'uKd3ihpeiTveVz6DG3sYBSgImQBQ/e3FENZqSQHiiOBptiz3sqttrQRZk8xzEg=='), '{"c":["x"],"g":""}')
assert.deepEqual([(await W.side('abc123def456', 'a')).pub, (await W.side('abc123def456', 'b')).pub], ['02aff80feadd7840c171f56cf0728f058e894146ec4e5057d98a63ca6ad77f66', 'c352477127d8e1646c2ba8c3044055376c1d9600b5525c62d8bfe82b6571da51'])
console.log('live ok')
