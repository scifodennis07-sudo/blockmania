// Test LOGICO assegni 1.99.2 (mineflayer): node assegni.js <out.json> [nomeBot]
//  A) DAI aggiunge SEMPRE (player a 0): items dai chiave/buono/assegno, anche > 64 (stack) e enorme (resto nel conto)
//  B) per ogni tipo di assegno: tasto destro -> animazione (actionbar con cifre che girano) + riga finale + risorsa ricevuta (saldo prima/dopo)
const mineflayer = require('mineflayer')
const fs = require('fs')
const out = process.argv[2] || 'assegni-result.json'
const name = process.argv[3] || 'Tester'
const sleep = ms => new Promise(r => setTimeout(r, ms))
const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: name, version: '1.21.8', auth: 'offline' })
let chat = [], bars = []
bot.on('messagestr', m => chat.push(m))
bot.on('actionBar', m => bars.push(m.toString()))
bot._client.on('action_bar', p => { try { bars.push(JSON.stringify(p)) } catch (e) {} })
bot._client.on('system_chat', p => { if (p.isActionBar || p.overlay) { try { bars.push(JSON.stringify(p.content)) } catch (e) {} } })
bot.on('error', e => console.log('ERR', e.message))
bot.on('kicked', r => console.log('KICK', String(r)))
const results = []
function check(nome, ok, note) { results.push({ nome, ok, note }); console.log((ok ? 'OK   ' : 'FAIL ') + nome + (note ? '  ' + note : '')) }
const sticks = () => bot.inventory.items().filter(i => i.name === 'stick').reduce((n, i) => n + i.count, 0)
async function cmd(c, w = 1200) { chat = []; bars = []; bot.chat(c); await sleep(w) }
async function num(c, who) {   // "<player> ha <n> <stat>"
  await cmd(c, 1200)
  console.log('SEE> ' + c + ' => ' + JSON.stringify(chat))
  const txt = chat.join('\n').normalize('NFKD')
  let m = txt.match(new RegExp(who + '\\s+ha\\s+(\\d+)', 'i'))
  if (!m) m = txt.match(/\s(\d+)(?:\/\d+)?\s+\S+\s*$/)
  if (!m) console.log('SEE? ' + JSON.stringify(chat))
  return m ? Number(m[1]) : null
}
// tipo, label in chat, min, max, comando lettura, comando azzera
const TIPI = [
  ['standardball', 'standardball', 5, 20, `/adminmania profile ball see standardball ${name}`, `/adminmania profile ball remove standardball 1000 ${name}`],
  ['doubleball', 'doubleball', 5, 20, `/adminmania profile ball see doubleball ${name}`, `/adminmania profile ball remove doubleball 1000 ${name}`],
  ['ghostball', 'ghostball', 5, 20, `/adminmania profile ball see ghostball ${name}`, `/adminmania profile ball remove ghostball 1000 ${name}`],
  ['explosionball', 'explosionball', 5, 20, `/adminmania profile ball see explosionball ${name}`, `/adminmania profile ball remove explosionball 1000 ${name}`],
  ['coin', 'coin', 20, 80, `/adminmania economy coin see ${name}`, null],
  ['blockcoin', 'blockcoin', 10, 50, `/adminmania economy blockcoin see ${name}`, null],
  ['blockshell', 'blockshell', 1, 5, `/adminmania economy blockshell see ${name}`, `/adminmania economy blockshell remove 100 ${name}`],
  ['power', 'colpi potenziati', 1, 3, null, `/adminmania profile power reset ${name}`],
]
async function run() {
  await new Promise((res, rej) => { bot.once('spawn', res); setTimeout(() => rej(new Error('nessuno spawn')), 60000) })
  await sleep(3000)
  // ---- A) DAI con 0 ----
  for (const [cat, tipo, n, atteso] of [['chiave', 'mitica', 2, 2], ['chiave', 'comune', 1, 1], ['assegno', 'standardball', 130, 130], ['buono', 'coin100', 3, 3]]) {
    await cmd('/clear ' + name, 600)
    await cmd(`/adminmania items dai ${cat} ${tipo} ${n} ${name}`, 1800)
    const got = sticks(), msg = chat.join(' | ')
    check(`DAI ${cat} ${tipo} x${n} a player con 0`, got === atteso && !/non ha/i.test(msg), `oggetti=${got} chat=${msg.slice(0, 160)}`)
  }
  await cmd('/clear ' + name, 600)
  await cmd(`/adminmania items dai assegno coin 100000 ${name}`, 4000)
  check('DAI enorme: inventario pieno, resto nel conto', sticks() >= 2000 && /nel conto/i.test(chat.join(' ')), `oggetti=${sticks()} chat=${chat.join(' | ').slice(0, 200)}`)
  // ---- B) uso col tasto destro, tutti i tipi ----
  for (const [tipo, label, min, max, see, zero] of TIPI) {
    await cmd('/clear ' + name, 600)
    if (zero) { await cmd(zero, 800); console.log('ZERO> ' + zero + ' => ' + JSON.stringify(chat)) }
    const before = see ? await num(see, name) : null
    await cmd(`/adminmania items cheque ${tipo} 1 ${name}`, 1200)
    check(`assegno ${tipo}: ricevuto come oggetto`, sticks() === 1, `oggetti=${sticks()}`)
    bot.setQuickBarSlot(0)
    await sleep(500)
    const hold = bot.inventory.items().find(i => i.name === 'stick')
    if (hold && hold.slot !== 36) { try { await bot.moveSlotItem(hold.slot, 36) } catch (e) {} }
    chat = []; bars = []
    bot.activateItem()
    await sleep(3800)
    const frames = new Set(bars.map(b => b.replace(/§./g, '')))
    check(`assegno ${tipo}: animazione (frame distinti in actionbar)`, frames.size >= 5, `frame=${frames.size}`)
    const fin = chat.join('\n').match(/assegno [^\n:]*: \+(\d+)/)
    const val = fin ? Number(fin[1]) : null
    check(`assegno ${tipo}: numero finale nell'intervallo ${min}..${max}`, val !== null && val >= min && val <= max, `valore=${val}`)
    check(`assegno ${tipo}: consumato`, sticks() === 0, `oggetti=${sticks()}`)
    if (see) {
      const after = await num(see, name)
      check(`assegno ${tipo}: risorsa ricevuta`, before !== null && after !== null && val !== null && after - before === val, `prima=${before} dopo=${after} valore=${val}`)
    }
  }
}
run().catch(e => check('FATAL', false, e.message)).finally(() => {
  fs.writeFileSync(out, JSON.stringify(results, null, 1))
  const ko = results.filter(r => !r.ok).length
  console.log(ko ? `${ko} FALLITI` : 'TUTTO OK')
  try { bot.quit() } catch (e) {}
  setTimeout(() => process.exit(ko ? 1 : 0), 500)
})
