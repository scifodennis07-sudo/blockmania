// Test LOGICO senza grafica: node logic.js <scenario.json> <out.json> [nomeBot]
const mineflayer = require('mineflayer')
const { Vec3 } = require('vec3')
const fs = require('fs')
const scen = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'))
const outFile = process.argv[3] || 'logic-result.json'
const name = process.argv[4] || scen.player || 'Tester'
const sleep = ms => new Promise(r => setTimeout(r, ms))
const cp = s => [...String(s)].map(c => c.codePointAt(0) > 127 ? 'U+' + c.codePointAt(0).toString(16).toUpperCase() : c).join('')

const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: name, version: '1.21.8', auth: 'offline' })
const result = { player: name, steps: [], fatal: null }
let chat = [], kicked = null
bot.on('messagestr', m => chat.push(m))
bot.on('kicked', r => { kicked = String(r); console.log('KICK', kicked) })
bot.on('error', e => { console.log('ERR', e.message) })

function strs(x, o = []) { if (typeof x === 'string') o.push(x); else if (Array.isArray(x)) x.forEach(y => strs(y, o)); else if (x && typeof x === 'object') Object.values(x).forEach(y => strs(y, o)); return o }
function title(w) {
  try {
    let t = w.title
    if (t && t.type && t.value) t = require('prismarine-nbt').simplify(t)
    if (typeof t === 'string') { try { t = JSON.parse(t) } catch (e) {} }
    return strs(t).filter(s => !/^(true|false|white|black|gray|[a-z_]+:[a-z_0-9]+)$/.test(s)).join('')
  } catch (e) { return '?' }
}
function describe(w) {
  const items = w.slots.filter(Boolean).filter(i => i.slot < (w.inventoryStart ?? w.slots.length))
  return {
    type: w.type, title: title(w), titleCodepoints: cp(title(w)), slots: w.inventoryStart ?? w.slots.length,
    filled: items.length,
    items: items.slice(0, 54).map(i => ({ slot: i.slot, name: i.name, count: i.count, display: i.displayName, cmd: i.customModelData ?? undefined }))
  }
}

async function run() {
  await new Promise((res, rej) => { bot.once('spawn', res); setTimeout(() => rej(new Error('nessuno spawn in 60s')), 60000) })
  console.log('spawn ok')
  await sleep(2500)
  for (const st of scen.steps) {
    chat = []
    const r = { name: st.name, ok: true, notes: [] }
    let opened = null
    const onOpen = w => { opened = describe(w) }
    bot.on('windowOpen', onOpen)
    try {
      if (st.swingtest) {
        // macchinetta: piazzandola il server deve mandare UNA animazione del braccio (swingMainHand) al giocatore
        bot.chat('/adminmania shops shop ammo ' + name); await sleep(1500)
        bot.setQuickBarSlot(0); await sleep(500)
        const held = bot.heldItem
        r.notes.push('in mano: ' + (held ? held.name + ' x' + held.count : 'niente'))
        for (let k = 0; k < (st.times || 2); k++) {
          let swings = 0
          const onSwing = e => { if (e && bot.entity && e.id === bot.entity.id) swings++ }
          bot.on('entitySwingArm', onSwing)
          const before = Object.values(bot.entities).filter(e => e.name === 'armor_stand').length
          const base = bot.blockAt(bot.entity.position.offset(1 + 2 * k, -1, 0))
          await bot.activateBlock(base, new Vec3(0, 1, 0)).catch(e => r.notes.push('activateBlock: ' + e.message))
          await sleep(1500)
          bot.removeListener('entitySwingArm', onSwing)
          const after = Object.values(bot.entities).filter(e => e.name === 'armor_stand').length
          r.notes.push('piazzamento ' + (k + 1) + ': swing ricevuti dal server = ' + swings + ', armor stand visibili ' + before + ' -> ' + after)
          if (swings !== 1) { r.ok = false; r.notes.push('ATTESO 1 swing, ricevuti ' + swings) }
          if (after <= before) { r.ok = false; r.notes.push('la macchinetta non e\' comparsa') }
        }
      }
      if (st.cmd) bot.chat(st.cmd)
      if (st.key === 'Escape' && bot.currentWindow) bot.closeWindow(bot.currentWindow)
      if (/^[1-9]$/.test(st.key || '')) bot.setQuickBarSlot(Number(st.key) - 1)
      await sleep((st.wait || 2) * 1000)
      if (!opened && bot.currentWindow) opened = describe(bot.currentWindow)
      r.chat = chat.slice(0, 12)
      if (opened) r.window = opened
      if (st.gui && !opened) { r.ok = false; r.notes.push('GUI attesa ma nessuna finestra aperta') }
      if (st.gui && opened && !opened.filled) { r.ok = false; r.notes.push('GUI aperta ma senza oggetti') }
      if (st.expect) {
        const hay = chat.join('\n') + '\n' + (opened ? opened.title : '')
        if (!new RegExp(st.expect, 'i').test(hay)) { r.ok = false; r.notes.push('expect non trovato: ' + st.expect) }
      }
      if (st.cmd && !opened && !chat.length && !st.gui) r.notes.push('nessuna risposta in chat (puo\' essere normale)')
      if (kicked) { r.ok = false; r.notes.push('kick: ' + kicked) }
    } catch (e) { r.ok = false; r.notes.push('eccezione: ' + e.message) }
    bot.removeListener('windowOpen', onOpen)
    result.steps.push(r)
    console.log((r.ok ? 'OK  ' : 'FAIL') + ' ' + st.name + (r.window ? '  [GUI "' + r.window.titleCodepoints.slice(0, 30) + '..." (' + r.window.title.length + ' car) ' + r.window.filled + '/' + r.window.slots + ' slot]' : '') + (r.notes.length ? '  ' + r.notes.join('; ') : ''))
    if (bot.currentWindow && !st.gui) { try { bot.closeWindow(bot.currentWindow) } catch (e) {} }
  }
}
run().catch(e => { result.fatal = e.message; console.log('FATAL', e.message) }).finally(async () => {
  fs.writeFileSync(outFile, JSON.stringify(result, null, 2))
  try { bot.quit() } catch (e) {}
  await sleep(500)
  process.exit(result.fatal || result.steps.some(s => !s.ok) ? 1 : 0)
})
