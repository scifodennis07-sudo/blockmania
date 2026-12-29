// Bot "comparse": node bots.js '<json>'  con json = [{name, leave}] (leave = secondi dopo i quali escono, 0 = restano)
// Entrano uno alla volta (offline-mode, stesso UUID dei dati di ci/seed.py) e restano fermi, cosi' la staffboard ha player online veri.
const mineflayer = require('mineflayer')
const list = JSON.parse(process.argv[2])
const sleep = ms => new Promise(r => setTimeout(r, ms))
const bots = []
async function main() {
  for (const b of list) {
    const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: b.name, version: '1.21.8', auth: 'offline' })
    bot.on('error', e => console.log('ERR', b.name, e.message))
    bot.on('kicked', r => console.log('KICK', b.name, String(r).slice(0, 80)))
    bot.once('spawn', () => console.log('spawn', b.name))
    bots.push(bot)
    if (b.leave > 0) setTimeout(() => { try { bot.quit() } catch (e) {} console.log('quit', b.name) }, b.leave * 1000)
    await sleep(1800)
  }
  console.log('bots pronti', bots.length)
}
main()
setInterval(() => {}, 1 << 30)
