#!/usr/bin/env python3
"""Dati di esempio verosimili per le clip promozionali (solo CI, prima dell'avvio del server).
Uso: seed.py <cartella-server> [nome-tester]
Scrive in <srv>/plugins/BlockMania/: roles.yml, tickets.yml, shifts.yml, sanctions.yml, movements.yml, adminmania.log, staff-career.yml.
Tutti i nomi sono di fantasia (nick da gioco), gli UUID sono quelli "offline" (md5 di OfflinePlayer:<nome>) cosi' i bot
mineflayer con quei nomi coincidono con i dati scritti qui."""
import hashlib, os, random, sys, time, datetime, zoneinfo

SRV = sys.argv[1]
TESTER = sys.argv[2] if len(sys.argv) > 2 else "Tester"
D = os.path.join(SRV, "plugins", "BlockMania")
os.makedirs(D, exist_ok=True)
ROME = zoneinfo.ZoneInfo("Europe/Rome")
NOW = int(time.time() * 1000)
H = 3600_000
DAY = 24 * H
random.seed(7)


def ouid(name):
    h = bytearray(hashlib.md5(("OfflinePlayer:" + name).encode()).digest())
    h[6] = (h[6] & 0x0F) | 0x30
    h[8] = (h[8] & 0x3F) | 0x80
    x = h.hex()
    return f"{x[:8]}-{x[8:12]}-{x[12:16]}-{x[16:20]}-{x[20:]}"


# ---- cast (nick di fantasia) ----
PLAYERS = ["Zaffiro77", "PixelVolpe", "LunaRossa", "DrakoBlu", "CaramelloX", "NinjaPesca", "StellaCadente", "MaxPower_"]
STAFF = {  # nome -> grado (scala StaffRoles)
    "Aurora_Mod": "mod", "Falco_Helper": "helper", "Nebula_Admin": "sr_admin", "Quarzo_JrMod": "jr_mod",
    "Vento_SrMod": "sr_mod", "Brezza_JrHelper": "jr_helper",
}
TESTER_ROLE = "admin"
U = {n: ouid(n) for n in PLAYERS + list(STAFF) + [TESTER]}


def w(name, text):
    with open(os.path.join(D, name), "w", encoding="utf-8") as f:
        f.write(text)


def q(s):
    return "'" + str(s).replace("'", "''") + "'"


# ---------------------------------------------------------------- roles.yml
roles = {U[n]: r for n, r in STAFF.items()}
roles[U[TESTER]] = TESTER_ROLE
y = ["was-staff:"] + [f"- {u}" for u in roles] + ["roles:"] + [f"  {u}: {r}" for u, r in roles.items()]
w("roles.yml", "\n".join(y) + "\n")

# ---------------------------------------------------------------- tickets.yml
CAT = {"assistenza": "assistenza generale", "bug": "segnala bug", "report": "segnala player"}
tickets = []


def T(owner, cat, texts, created_ago_h, staff=None, replies=None, closed_ago_h=None, rating=None, closer=None):
    """texts: messaggi del player; replies: [(staff, testo)]; staff: chi ha in carico (lista nomi)."""
    created = NOW - int(created_ago_h * H)
    msgs = [dict(a=None, n=owner, s=False, t="Ticket aperto: " + CAT[cat], d=created, k="sys")]
    t_ = created
    for x in texts:
        msgs.append(dict(a=U[owner], n=owner, s=False, t=x, d=t_ + 1000, k="msg"))
        t_ += 60_000
    repl = {}
    for who, x in (replies or []):
        t_ += 5 * 60_000
        msgs.append(dict(a=U[who], n=who, s=True, t=x, d=t_, k="msg"))
        repl[who] = True
    t = dict(id=len(tickets) + 1, owner=owner, cat=cat, created=created, msgs=msgs, staff=staff or list(repl), repl=list(repl),
             open=closed_ago_h is None, closed_at=0, closed_by="", rating=0)
    if closed_ago_h is not None:
        t["closed_at"] = NOW - int(closed_ago_h * H)
        t["closed_by"] = closer or (list(repl)[0] if repl else owner)
        msgs.append(dict(a=U[t["closed_by"]], n=t["closed_by"], s=False, t="Ticket chiuso da " + t["closed_by"], d=t["closed_at"], k="sys"))
        t["rating"] = rating if rating is not None else 0
        if rating:
            msgs.append(dict(a=U[owner], n=owner, s=False, t=f"Valutazione del ticket: {rating} su 5 stelle", d=t["closed_at"] + 20 * 60_000, k="sys"))
    t["updated"] = msgs[-1]["d"]
    tickets.append(t)
    return t


# chiusi e valutati (fanno le stelle e la classifica)
T("PixelVolpe", "assistenza", ["Ciao, come si cambia la skin del lanciapalle?"], 70, replies=[(TESTER, "Ciao PixelVolpe, apri il menu del lanciapalle e scegli SKIN."), (TESTER, "Fatto? Se va tutto bene chiudo il ticket.")], closed_ago_h=68, rating=5, closer=TESTER)
T("LunaRossa", "bug", ["Ho comprato 50 palle ma ne ho ricevute 40", "Succede da stamattina"], 50, replies=[(TESTER, "Ti ho rimesso le 10 palle mancanti, scusa il disagio!")], closed_ago_h=47, rating=4, closer=TESTER)
T("DrakoBlu", "report", ["Un player insulta in chat vicino alla miniera 3"], 40, replies=[("Aurora_Mod", "Grazie della segnalazione, controllo subito i log."), ("Aurora_Mod", "Il player e' stato mutato.")], closed_ago_h=38, rating=5, closer="Aurora_Mod")
T("CaramelloX", "assistenza", ["Non riesco a entrare nella miniera 2"], 120, replies=[("Falco_Helper", "Devi prima sbloccare il potenziamento del livello 2.")], closed_ago_h=118, rating=3, closer="Falco_Helper")
T("Zaffiro77", "bug", ["La bossbar sparisce quando apro lo shop"], 30, replies=[(TESTER, "Grazie, lo segnalo ai developer."), ("Nebula_Admin", "Risolto nella prossima versione.")], closed_ago_h=26, rating=5, closer="Nebula_Admin")
T("MaxPower_", "assistenza", ["Quanto costa il VIP?"], 90, replies=[(TESTER, "Trovi tutti i prezzi nello shop del server, in spawn.")], closed_ago_h=88, rating=5, closer=TESTER)
# in attesa (preso da un collega, il player aspetta)
T("StellaCadente", "assistenza", ["Posso cambiare nick? Ho un account nuovo", "Ho aspettato un po', ma non vedo risposta"], 5, replies=[("Aurora_Mod", "Ciao StellaCadente, il cambio nick lo fa un admin: ti seguiamo qui.")])
# da prendere
T("NinjaPesca", "bug", ["Ho comprato la palla di fuoco ma non mi arriva", "Ho gia' riavviato il gioco due volte"], 3)
T("Zaffiro77", "report", ["Un giocatore usa un cheat vicino alla miniera 3, vola sopra i blocchi"], 2)
T("LunaRossa", "assistenza", ["Come si sale di grado nelle miniere?"], 1)

ty = [f"next-id: {len(tickets) + 1}", "staff-seen:"]
ty += [f"  {U[n]}: {q(n)}" for n in list(STAFF) + [TESTER]]
ty.append("tickets:")
for t in tickets:
    o = U[t["owner"]]
    ty += [f"  '{t['id']}':", f"    owner: {o}", f"    owner-name: {q(t['owner'])}", f"    code: {q('BM' + str(1000 + t['id'] * 37))}",
           f"    category: {t['cat']}", f"    open: {str(t['open']).lower()}", f"    created: {t['created']}", f"    updated: {t['updated']}",
           f"    closed-at: {t['closed_at']}", f"    closed-by: {q(t['closed_by'])}",
           f"    closed-by-uuid: {U[t['closed_by']] if t['closed_by'] else q('')}",
           f"    last-staff: {U[t['repl'][-1]] if t['repl'] else q('')}", f"    last-staff-name: {q(t['repl'][-1] if t['repl'] else '')}",
           "    auto-close: 0", f"    rating: {t['rating'] if not t['open'] else 0}",
           f"    rate-deadline: {NOW + 20 * H if (not t['open'] and t['rating'] == 0) else 0}", "    rated-auto: false"]
    ty.append("    staff:" if t["staff"] else "    staff: []")
    ty += [f"    - {U[s]}" for s in t["staff"]]
    ty.append("    repliers:" if t["repl"] else "    repliers: []")
    ty += [f"    - {q(U[s] + '|' + s)}" for s in t["repl"]]
    ty.append("    messages:")
    for m in t["msgs"]:
        ty += [f"    - a: {m['a'] if m['a'] else 'null'}", f"      n: {q(m['n'])}", f"      s: {str(m['s']).lower()}",
               f"      t: {q(m['t'])}", f"      d: {m['d']}", f"      k: {m['k']}"]
w("tickets.yml", "\n".join(ty) + "\n")

# ---------------------------------------------------------------- shifts.yml (turni passati + oggi) e presenze
SL = [(10, 12), (13, 15), (15, 17), (17, 19), (20, 22), (22, 24)]
today = datetime.datetime.now(ROME).date()


def slot_ms(d, i):
    a = datetime.datetime(d.year, d.month, d.day, tzinfo=ROME)
    s = int((a + datetime.timedelta(hours=SL[i][0])).timestamp() * 1000)
    e = int((a + datetime.timedelta(hours=SL[i][1])).timestamp() * 1000)
    return s, e


staff_all = [TESTER] + list(STAFF)
bookings = {}   # (date, slot, sezione) -> [nomi]
presence = {n: [] for n in staff_all}
pauses = {n: [] for n in staff_all}
for back in range(1, 8):
    d = today - datetime.timedelta(days=back)
    for n in staff_all:
        k = 2 if n == TESTER else 1
        for i in random.sample(range(6), k + (1 if back % 2 else 0)):
            sec = "interno" if (hash(n + str(back)) % 3) else "esterno"
            bookings.setdefault((d, i, sec), []).append(n)
            s, e = slot_ms(d, i)
            presence[n].append((s - 5 * 60_000, e))
            if random.random() < 0.35:
                ps = s + 40 * 60_000
                pauses[n].append((ps, ps + random.choice([8, 12, 15]) * 60_000, random.choice(["pranzo veloce", "telefonata", "pausa caffe'"])))
# oggi e domani: staff sparso, qualche fascia con "serve staff"
for dd, off in ((today, 0), (today + datetime.timedelta(days=1), 1)):
    plan = {0: [("Aurora_Mod", "interno"), ("Falco_Helper", "interno"), ("Brezza_JrHelper", "esterno")], 1: [("Nebula_Admin", "interno")],
            2: [("Quarzo_JrMod", "interno"), ("Aurora_Mod", "esterno")], 3: [("Vento_SrMod", "interno"), ("Falco_Helper", "esterno")],
            4: [("Aurora_Mod", "interno"), ("Nebula_Admin", "interno"), ("Quarzo_JrMod", "esterno")], 5: [("Falco_Helper", "interno")]}
    for i, lst in plan.items():
        for n, sec in lst:
            bookings.setdefault((dd, i, sec), []).append(n)
sy = ["bookings:"]
by_day = {}
for (d, i, sec), names in bookings.items():
    by_day.setdefault(d, {}).setdefault(i, {})[sec] = names
for d in sorted(by_day):
    sy.append(f"  '{d}':")
    for i in sorted(by_day[d]):
        sy.append(f"    f{i}:")
        for sec, names in by_day[d][i].items():
            sy.append(f"      {sec}:")
            sy += [f"      - {U[n]}" for n in names]
sy.append("pauses:")
for n in staff_all:
    if pauses[n]:
        sy.append(f"  {U[n]}:")
        sy.append("    log:")
        for a, b, r in pauses[n]:
            sy += [f"    - start: {a}", f"      end: {b}", f"      reason: {q(r)}"]
sy.append("presence:")
for n in staff_all:
    if presence[n]:
        sy.append(f"  {U[n]}:")
        sy.append("    log:")
        sy += [f"    - {q(str(a) + '-' + str(b))}" for a, b in presence[n]]
w("shifts.yml", "\n".join(sy) + "\n")

# ---------------------------------------------------------------- sanctions.yml
ent = []   # (kind, action, target, by, ago_h, dur_ms, reason)
ent += [("MUTE", "ADD", "LunaRossa", "Aurora_Mod", 30, 30 * 60_000, "1.3 Spam in chat"),
        ("WARN", "ADD", "DrakoBlu", "Falco_Helper", 200, 0, "1.1 Linguaggio offensivo"),
        ("WARN", "ADD", "DrakoBlu", "Aurora_Mod", 60, 0, "1.2 Insulti ad altri player"),
        ("BAN", "ADD", "CaramelloX", "Nebula_Admin", 160, 24 * H, "3.1 Uso di client modificato"),
        ("MUTE", "ADD", "DrakoBlu", "Aurora_Mod", 1.0, 3 * H, "1.2 Insulti ad altri player"),
        ("MUTE", "ADD", "MaxPower_", "Quarzo_JrMod", 100, 15 * 60_000, "1.3 Spam in chat"),
        ("WARN", "ADD", "NinjaPesca", "Falco_Helper", 300, 0, "1.4 Pubblicita'")]
sa = ["next-id: %d" % (len(ent) + 1), "entries:"]
st = {}
for i, (k, a, tg, by, ago, dur, rs) in enumerate(ent, 1):
    t0 = NOW - int(ago * H)
    sa += [f"  '{i}':", f"    target: {U[tg]}", f"    kind: {k}", f"    action: {a}", f"    by: {U[by]}", f"    by-name: {q(by)}",
           f"    time: {t0}", f"    duration: {dur}", f"    reason: {q(rs)}", "    note: ''"]
    s = st.setdefault(tg, dict(me=0, ms=0, be=0, bs=0, w=0))
    if k == "WARN":
        s["w"] += 1
    if k == "MUTE" and t0 + dur > NOW:
        s["ms"], s["me"] = t0, t0 + dur
    if k == "BAN" and t0 + dur > NOW:
        s["bs"], s["be"] = t0, t0 + dur
sa.append("players:")
for tg, s in st.items():
    sa += [f"  {U[tg]}:", f"    mute-start: {s['ms']}", f"    mute-end: {s['me']}", f"    ban-start: {s['bs']}", f"    ban-end: {s['be']}",
           "    ban-from-warns: false", f"    warns: {s['w']}", "    note-type: 0", "    note-ms: 0"]
w("sanctions.yml", "\n".join(sa) + "\n")

# ---------------------------------------------------------------- movements.yml (cronologia dei player)
mv = ["players:"]
hist = {
    "DrakoBlu": [(120, "SHOP", "Ha comprato 20 palle standard per 400 blockcoin"), (100, "MINE", "Ha completato la miniera 2"),
                 (60, "SANCTION", "Ha ricevuto un warn: 1.2 Insulti ad altri player"), (50, "UPGRADE", "Ha potenziato la velocita' al livello 3"),
                 (30, "TICKET", "Ha creato il ticket #3"), (1, "SANCTION", "Ha ricevuto un mute di 3h: 1.2 Insulti ad altri player")],
    "LunaRossa": [(70, "SHOP", "Ha comprato 50 palle per 1000 blockcoin"), (50, "TICKET", "Ha creato il ticket #2"), (30, "SANCTION", "Ha ricevuto un mute di 30m: 1.3 Spam in chat")],
    "Zaffiro77": [(90, "MINE", "Ha completato la miniera 1"), (40, "REWARD", "Ha ritirato la ricompensa giornaliera"), (20, "SHOP", "Ha comprato un potenziamento per 800 blockcoin")],
}
for n, items in hist.items():
    mv.append(f"  {U[n]}:")
    mv += [f"  - {q(str(NOW - int(a * H)) + ';' + k + ';' + t)}" for a, k, t in items]
w("movements.yml", "\n".join(mv) + "\n")

# ---------------------------------------------------------------- adminmania.log (resoconto)
log = []
acts = [("Nebula_Admin", "sr-admin", "ha dato 5000 blockcoin a Zaffiro77", 90), ("Aurora_Mod", "mod", "ha messo un mute di 30 minuti a LunaRossa (regola 1.3)", 30),
        ("Falco_Helper", "helper", "ha guardato il profilo di DrakoBlu", 28), (TESTER, "admin", "ha dato 10 palle standard a PixelVolpe", 20),
        ("Aurora_Mod", "mod", "ha messo un warn a DrakoBlu (regola 1.2)", 60), ("Nebula_Admin", "sr-admin", "ha cambiato la regola 2.4 del regolamento", 70),
        ("Quarzo_JrMod", "jr-mod", "ha tolto un mute a MaxPower_", 99), (TESTER, "admin", "ha dato 2 blockshell a CaramelloX", 5),
        ("Aurora_Mod", "mod", "ha chiuso il ticket #3", 38), (TESTER, "admin", "ha chiuso il ticket #2", 47)]
for who, role, text, ago in sorted(acts, key=lambda a: -a[3]):
    ts = datetime.datetime.fromtimestamp((NOW - ago * H) / 1000, ROME).strftime("%Y-%m-%d %H:%M:%S")
    log.append(f"{ts} | {who} ({role}) | {text}")
w("adminmania.log", "\n".join(log) + "\n")

import json
cast = [{"name": n, "leave": 0} for n in ["Aurora_Mod", "Falco_Helper", "Nebula_Admin", "Quarzo_JrMod", "DrakoBlu", "Zaffiro77", "LunaRossa", "PixelVolpe", "NinjaPesca", "StellaCadente"]]
cast += [{"name": n, "leave": 20} for n in ["Vento_SrMod", "Brezza_JrHelper", "CaramelloX", "MaxPower_"]]
json.dump(cast, open(os.path.join(SRV, "cast.json"), "w"))
print("seed ok:", len(tickets), "ticket,", len(bookings), "celle turni,", len(ent), "sanzioni; uuid Tester", U[TESTER])
