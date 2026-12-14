// Prepara il server Discord: ruoli, categorie e stanze dell'assistenza. Idempotente: se esiste gia' non lo ricrea e non cancella mai niente.
const T = process.env.DISCORD_BOT_TOKEN;
if (!T) { console.error("manca il secret DISCORD_BOT_TOKEN"); process.exit(1); }
const API = "https://discord.com/api/v10";
async function api(method, path, body) {
  for (let i = 0; i < 6; i++) {
    const r = await fetch(API + path, { method, headers: { Authorization: "Bot " + T, "Content-Type": "application/json" }, body: body ? JSON.stringify(body) : undefined });
    if (r.status === 429) { const j = await r.json(); await new Promise(s => setTimeout(s, (j.retry_after || 1) * 1000 + 200)); continue; }
    if (!r.ok) throw new Error(method + " " + path + " -> " + r.status + " " + await r.text());
    return r.status === 204 ? null : r.json();
  }
}
const P = { VIEW: 1n << 10n, SEND: 1n << 11n, HISTORY: 1n << 16n, CONNECT: 1n << 20n, SPEAK: 1n << 21n, MOVE: 1n << 24n, MANAGE_CH: 1n << 4n, MUTE: 1n << 22n };
const s = v => v.toString();
const ROLES = [ // dall'alto verso il basso: [nome, colore, staff?]
  ["Founder", 0xE74C3C, 1], ["Co'founder", 0xE67E22, 1], ["Sradmin", 0xC0392B, 1], ["Admin", 0xE74C3C, 1], ["Jr admin", 0xF1948A, 1],
  ["Sr mod", 0x2980B9, 1], ["Mod", 0x3498DB, 1], ["Jr mod", 0x85C1E9, 1], ["Helper", 0x2ECC71, 1], ["Jr helper", 0x82E0AA, 1],
  ["Builder", 0xF1C40F, 0], ["Texturemaker", 0xE91E63, 0], ["Developer", 0x9B59B6, 0],
  ["Assistenza", 0x1ABC9C, 0], ["In attesa", 0x95A5A6, 0], ["Verificato", 0x7F8C8D, 0], ["Player", 0x607D8B, 0]];
(async () => {
  const guilds = await api("GET", "/users/@me/guilds");
  if (guilds.length !== 1) console.log("server trovati:", guilds.map(g => g.name).join(", "));
  const g = guilds.find(x => /royal/i.test(x.name)) || guilds[0];
  console.log("server:", g.name); const G = "/guilds/" + g.id;
  const roles = await api("GET", G + "/roles"); const R = {};
  for (const [name, color] of [...ROLES].reverse()) {   // crea dal basso, cosi' l'ordine resta giusto
    let r = roles.find(x => x.name.toLowerCase() === name.toLowerCase());
    if (!r) { r = await api("POST", G + "/roles", { name, color, hoist: ROLES.find(x => x[0] === name)[2] === 1, mentionable: false, permissions: "0" }); console.log("ruolo creato:", name); }
    R[name] = r.id;
  }
  const staffIds = ROLES.filter(x => x[2]).map(x => R[x[0]]).concat([R["Assistenza"]]);
  const chans = await api("GET", G + "/channels");
  const find = (name, type) => chans.find(c => c.name.toLowerCase() === name.toLowerCase() && c.type === type);
  async function ensure(name, type, parent, overwrites) {
    let c = find(name, type);
    if (!c) { c = await api("POST", G + "/channels", { name, type, parent_id: parent, permission_overwrites: overwrites }); chans.push(c); console.log("creato:", name); }
    return c;
  }
  const everyone = g.id;
  const staffAllow = staffIds.map(id => ({ id, type: 0, allow: s(P.VIEW | P.SEND | P.HISTORY | P.CONNECT | P.SPEAK | P.MOVE), deny: "0" }));
  const hidden = [{ id: everyone, type: 0, allow: "0", deny: s(P.VIEW) }, ...staffAllow];
  const cat = await ensure("ASSISTENZA", 4, undefined, []);
  await ensure("pannello-assistenza", 0, cat.id, hidden);
  await ensure("storico-assistenze", 0, cat.id, hidden.map(o => o.id === everyone ? o : { ...o, allow: s(P.VIEW | P.HISTORY), deny: s(P.SEND) }));
  await ensure("Attesa assistenza", 2, cat.id, [{ id: everyone, type: 0, allow: s(P.VIEW | P.CONNECT), deny: s(P.SPEAK) }, ...staffAllow]);
  const cat2 = await ensure("STANZE ASSISTENZA", 4, undefined, []);   // qui il bot creera' "assistenza-nick"
  console.log("fatto. categorie:", cat.id, cat2.id);
})().catch(e => { console.error(e.message); process.exit(1); });
