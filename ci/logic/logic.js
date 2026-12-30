// SMOKE Global Search (agente H): node logic.js <scenario.json> <out.json> [nomeBot]
// Sostituisce il logic.js generico SOLO su questo ramo CI. Non si ferma al primo errore: scrive tutto quello che vede.
const mineflayer = require('mineflayer')
const fs = require('fs')
const outFile = process.argv[3] || 'logic-result.json'
const name = process.argv[4] || 'Tester'
const sleep = ms => new Promise(r => setTimeout(r, ms))
const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: name, version: '1.21.8', auth: 'offline' })
const R = []
let chat = [], kicked = null
const TINY_FROM = 'ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ'
const untiny = t => [...t].map(c => { const i = [...TINY_FROM].indexOf(c); return i >= 0 ? 'abcdefghijklmnopqrstuvwxyz'[i] : c }).join('')
bot.on('messagestr', m => { chat.push(untiny(m)); console.log('CHAT', m) })
bot.on('kicked', r => { kicked = String(r); console.log('KICK', kicked) })
bot.on('error', e => console.log('ERR', e.message))
function check(n, ok, info) { R.push({ name: n, ok, info: info || '' }); console.log((ok ? 'OK   ' : 'FAIL ') + n + (info ? ' :: ' + info : '')) }
function dump(item) { try { return JSON.stringify(item, (k, v) => typeof v === 'bigint' ? String(v) : (k === 'slot' || k === 'stackId') ? undefined : v) } catch (e) { return 'dump?' + e.message } }
async function run() {
  await new Promise((res, rej) => { bot.once('spawn', res); setTimeout(() => rej(new Error('nessuno spawn in 60s')), 60000) })
  console.log('spawn ok, versione', bot.version, 'gamemode', bot.game.gameMode)
  await sleep(3000)
  chat = []
  bot.chat('/adminmania items get lanciapalle')
  await sleep(3000)
  const items = bot.inventory.items()
  console.log('inventario:', items.map(i => i.name + 'x' + i.count + '@' + i.slot).join(', '))
  check('lanciapalle in inventario', items.length > 0, 'chat: ' + chat.slice(0, 3).join(' | '))
  const orig = items[0]
  if (orig) {
    const d = dump(orig)
    console.log('ORIGINALE', d.slice(0, 2500))
    const lore = d.slice(d.indexOf('"lore"'), d.indexOf('"lore"') + 700)
    console.log('LORE originale', lore)
    check('staff vede riga "Codice: BM-XXXXXXXX" nella lore (vista pacchetti)', /Codice/.test(d) && d.includes('"type":"lore"'), 'marchio bm_gsv: ' + d.includes('bm_gsv'))
    check('flag 15 NON acceso sull\'originale', !/"flags":\[(false,){15}true/.test(d), (d.match(/"flags":\[[^\]]*\]/) || [''])[0])
    check('originale NON ha il segno duplicato', !/uplicato/.test(d) && !d.includes('\uE001'))
    // rotellina in creativa
    let clicked = false
    try { await bot.clickWindow(orig.slot, 2, 3); clicked = true } catch (e) { console.log('clickWindow middle errore:', e.message) }
    await sleep(2000)
    const cur = bot.inventory.selectedItem
    const cd = cur ? dump(cur) : ''
    console.log('CURSORE dopo rotellina', cd.slice(0, 2500))
    check('rotellina: clic inviato', clicked)
    check('rotellina: sul cursore UN solo pezzo (mai 64)', !!cur && cur.count === 1, cur ? 'count=' + cur.count : 'cursore vuoto')
    check('rotellina: la copia mostra DUPLICATO (pillola U+E001 o testo) e la lore "Duplicato"', !!cur && /uplicato/.test(cd) && (cd.includes('\uE001') || /ue001/i.test(cd)))
    {
      const slot = bot.inventory.firstEmptySlotRange(36, 45)
      if (slot != null) {
        try { await bot.clickWindow(slot, 0, 0) } catch (e) { console.log('click posa errore:', e.message) }
        await sleep(2000)
        const placed = bot.inventory.slots[slot]
        const pd = placed ? dump(placed) : ''
        console.log('COPIA posata in slot', slot, pd.slice(0, 3000))
        check('copia nello slot dopo la posa (UN pezzo)', !!placed && placed.count === 1, placed ? 'count=' + placed.count : 'slot vuoto')
        check('copia: nome con pillola U+E001 (font blockmania:gsview)', pd.includes('\uE001') || /ue001/i.test(pd))
        check('copia: lore "Duplicato ... copia numero"', /uplicato/.test(pd) && /copia numero/.test(pd))
        check('copia: flag 15 acceso (pallino rosso)', /"flags":\[(false,){15}true/.test(pd), (pd.match(/"flags":\[[^\]]*\]/) || [''])[0])
        // la copia VERA sul server non deve avere nome/lore dello staff: si legge con /data (verita' del server)
        chat = []
        bot.chat('/data get entity ' + name + ' Inventory[{Slot:' + (slot - 36) + 'b}]')
        await sleep(2000)
        const real = chat.join('\n')
        console.log('DATA copia vera:', real.slice(0, 1500))
        check('copia VERA sul server: nessuna riga Codice / marchio / pillola', !/Codice/.test(real) && !/bm_gsv/.test(real) && !real.includes('\uE001'), real.slice(0, 160))
        check('copia VERA sul server: gs_dup presente', /gs_dup/.test(real))
        // creativa: il client rimanda al server la pila da 64 con le righe dello staff (marchio bm_gsv): il server deve vedere UN pezzo, copia n. 2, senza righe dello staff
        try {
          const Item = require('prismarine-item')(bot.registry)
          const slot2 = bot.inventory.firstEmptySlotRange(36, 45)
          if (slot2 != null && placed) {
            const c64 = new Item(placed.type, 64)
            c64.components = placed.components
            c64.removedComponents = placed.removedComponents
            await bot.creative.setInventorySlot(slot2, c64)
            await sleep(2000)
            chat = []
            bot.chat('/data get entity ' + name + ' Inventory[{Slot:' + (slot2 - 36) + 'b}]')
            await sleep(2000)
            const r2 = chat.join('\n')
            console.log('DATA creativa 64:', r2.slice(0, 1500))
            check('creativa 64: sul server UN pezzo (Count 1)', /(count|Count): ?1b/.test(r2) || /Count: ?1\b/.test(r2), r2.slice(0, 120))
            check('creativa 64: copia n. 2 marcata', /gs_dup": ?2/.test(r2) || /gs_dup.{0,6}2/.test(r2))
            check('creativa 64: nessun segno dello staff salvato nell\'oggetto vero', !/Codice/.test(r2) && !/bm_gsv/.test(r2) && !r2.includes('\uE001'))
          } else check('creativa 64: slot libero e copia disponibili', false, 'slot2=' + slot2)
        } catch (e) { check('creativa 64: prova eseguita', false, e.message) }
        bot.setQuickBarSlot(slot - 36)
        await sleep(1000)
        chat = []
        bot.chat('/gsearch cerca')
        await sleep(3500)
        const joined = chat.join('\n')
        check('/gsearch cerca sulla copia in mano NON dice "senza codice"', !/non ha un codice/i.test(joined) && /global search/i.test(joined), joined.slice(0, 300))
        check('/gsearch cerca mostra duplicati >= 1', /duplicati: ?[1-9]/.test(joined), joined.slice(0, 300))
        if (bot.currentWindow) { try { bot.closeWindow(bot.currentWindow) } catch (e) {} }
      } else check('posto in hotbar per la copia', false)
    }
  }
  chat = []
  bot.chat('/gsearch scansiona')
  await sleep(2500)
  check('/gsearch scansiona risponde', /Scansione finita/.test(chat.join('\n')), chat.join(' | ').slice(0, 300))
  chat = []
  bot.chat('/gsearch vista')
  await sleep(1500)
  check('/gsearch vista (spegne)', /SPENTA|non e' attiva/.test(chat.join('\n')), chat.join(' | ').slice(0, 200))
  bot.chat('/gsearch vista')
  await sleep(1500)
  if (kicked) check('nessun kick', false, kicked)
}
run().catch(e => { console.log('FATAL', e.message); R.push({ name: 'fatal', ok: false, info: e.message }) }).finally(async () => {
  fs.writeFileSync(outFile, JSON.stringify({ player: name, steps: R }, null, 2))
  try { bot.quit() } catch (e) {}
  await sleep(500)
  process.exit(R.some(s => !s.ok) ? 1 : 0)
})
