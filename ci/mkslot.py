#!/usr/bin/env python3
"""Scenario di verifica del ramo fix-slot-popup (1.97.2): click simulati sui PIXEL DISEGNATI dei pulsanti (non sugli slot) e screenshot con sopra
i rettangoli dei pulsanti (magenta) e gli slot cliccabili dichiarati nel Java (ciano). Rettangoli e slot sono letti da GnCmdLayout.java.
Uso: python3 ci/mkslot.py   ->  ci/scenario-slot.json"""
import json, os, re, copy
HERE = os.path.dirname(os.path.abspath(__file__))
src = open(HERE + "/../src/main/java/it/blockmania/GnCmdLayout.java", encoding="utf8").read()
RECT = {}
for m in re.finditer(r'r\("(\w+)", "(\w+)", (\d+), (\d+), (\d+), (\d+)((?:, \d+)*)\);', src):
    RECT.setdefault(m.group(1), {})[m.group(2)] = ([int(m.group(i)) for i in (3, 4, 5, 6)], [int(s) for s in re.findall(r"\d+", m.group(7))])

def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def GR(n): return dict(do="grid", name=n, rows=6)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.5), after=k.pop("after", 1.5), **k)
def rects(pop): return [r + [sl] for (r, sl) in RECT[pop].values() if sl]
def SR(name, pop): return dict(do="shotrects", name=name, rects=rects(pop))
def P(pop, id_, where="c", **k):
    """Click su un punto DISEGNATO del pulsante: c = centro, r = bordo destro (ultimi px), l = bordo sinistro, t/b = alto/basso."""
    (x, y, w, h), _ = RECT[pop][id_]
    px = {"c": x + w // 2, "r": x + w - 3, "l": x + 3, "t": x + w // 2, "b": x + w // 2}[where]
    py = {"c": y + h // 2, "r": y + h // 2, "l": y + h // 2, "t": y + 3, "b": y + h - 3}[where]
    return dict(do="pxclick", x=px, y=py, hover=k.pop("hover", 0.5), after=k.pop("after", 1.4), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]
def step(name, pre, acts): return dict(name=name, pre=pre, actions=acts, post=[], wait=2)
INV = CON("data get entity Tester Inventory", 1.0)

setup = dict(name="setup", wait=2, noshot=True, actions=[CON(c) for c in (
    "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "time set 6000", "weather clear", "gamerule sendCommandFeedback false",
    "gamerule logAdminCommands false", "gamerule announceAdvancements false", "gamemode creative Tester", "clear Tester")] + [SL(14)])
steps = [setup]

# 1) popup quantita' dei note block (e' il caso segnalato): +1 da 1 a 2, +10, -1, -10, scrivi numero, PRENDI. Si clicca sui pixel DISEGNATI.
steps.append(step("qtyvar", prep("/adminmania items list"), [
    GR("a0_items"), S(9, button=3, hover=0.5, after=2.0), SR("a1_qtyvar_inizio_valore1", "qtyvar"),
    P("qtyvar", "p1", "r"), SR("a2_p1_bordo_destro_da1a2", "qtyvar"),          # il lato destro del +1 era lo slot di PRENDI
    P("qtyvar", "p1", "l"), SH("a3_p1_bordo_sinistro_3"),
    P("qtyvar", "p10"), SH("a4_p10_13"),
    P("qtyvar", "m1"), SH("a5_m1_12"),
    P("qtyvar", "m10"), SH("a6_m10_2"),
    P("qtyvar", "ra"), SH("a7_freccia_variante_2di10"),
    P("qtyvar", "num"), SR("a8_scrivi_numero", "scrivi"),
    P("scrivi", "k5"), SH("a9_scrivi_25"),
    P("scrivi", "ok"), SH("b0_ritorno_valore_25"),
    P("qtyvar", "p10", "l"), SH("b1_p10_35"),
    P("qtyvar", "ok"), SH("b2_prendi_consegna_35"), INV]))
# 2) popup quantita' di un oggetto normale: oltre 64 (nessun tetto), PRENDI consegna tutto in piu' pile
steps.append(step("qty", prep("/adminmania items list"), [
    S(47, hover=0.4, after=1.8), S(9, button=3, hover=0.5, after=2.0), SR("c0_qty_inizio", "qty")] +
    [P("qty", "p10", after=0.9) for _ in range(7)] + [SR("c1_qty_71_oltre_64", "qty"), P("qty", "p1", "r"), SH("c2_qty_72"), P("qty", "ok"), SH("c3_prendi_72"), INV]))
# 3) ban: AGGIUNGI selezione, RIDUCI (il popup si estende), +1, numero scrivibile, INDIETRO
steps.append(step("ban", prep("/bm guitest ban"), [
    SR("d0_ban", "sanzioni"), P("sanzioni", "add"), SH("d1_ban_aggiungi_selezionato"),
    P("sanzioni", "riduci"), SR("d2_ban_riduci_esteso", "riduci"),
    P("riduci", "p1", "r"), SH("d3_riduci_p1_2"), P("riduci", "u_giorni"), SH("d4_riduci_giorni"),
    P("riduci", "num"), SR("d5_riduci_numero_scrivi", "scrivi"), P("scrivi", "k7"), P("scrivi", "ok"), SH("d6_riduci_numero_7"),
    P("riduci", "back", "l"), SR("d7_indietro_torna_ai_comandi", "sanzioni"),
    P("sanzioni", "riduci", "r"), SR("d8_riduci_di_nuovo", "riduci"), P("riduci", "x", "r"), SH("d9_x_torna_al_profilo")]))
# 4) warn
steps.append(step("warn", prep("/bm guitest warn"), [
    SR("e0_warn", "warn"), P("warn", "remove", "r"), P("warn", "t1"), SR("e1_warn_rimuovi_tacca2", "warn")]))
# 5) popup comandi che SI ESTENDE sul posto (1.97.4): AGGIUNGI -> numero dentro (+10, +1, scrivi), cambio comando, INDIETRO, CONFERMA; MAXA -> conferma
steps.append(step("comandi", prep("/bm guitest comandi"), [
    SR("f0_comandi", "completo"), P("completo", "full", "r"), SH("f1_comandi_maxa_selezionato"),
    P("completo", "give", "l", after=2.2), SR("f2_aggiungi_esteso_sul_posto", "cmdnum"),
    P("cmdnum", "p10", "r"), SH("f3_p10"), P("cmdnum", "p1", "l"), SH("f4_p1"), P("cmdnum", "m1", "r"), SH("f5_m1"),
    P("cmdnum", "num"), SR("f6_scrivi_numero", "scrivi"), P("scrivi", "k1"), P("scrivi", "k5"), P("scrivi", "ok"), SH("f7_numero_scritto_ritorno"),
    P("cmdnum", "set", "r", after=2.2), SH("f8_imposta_cambio_comando"),
    P("cmdnum", "back", "l"), SR("f9_indietro_ai_comandi", "completo"),
    P("completo", "remove", "r", after=2.2), SR("g0_rimuovi_esteso", "cmdnum"), P("cmdnum", "ok"), SH("g1_conferma_rimuovi")]))
steps.append(step("comandi2", prep("/bm guitest comandi"), [
    P("completo", "infinite"), P("completo", "ok"), SR("g2_conferma_infinito", "conferma"), P("conferma", "back", "l"), SR("g3_conferma_indietro", "completo")]))
# 6) scelta regola (griglia 5x4)
steps.append(step("regole", prep("/bm guitest regole"), [SR("h0_lista_regole", "lista"), P("lista", "c1_3"), SH("h1_regola_scelta"), INV]))
steps.append(dict(name="fine", wait=1, noshot=True, pre=[dict(do="closeall")], actions=[]))
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-slot.json", "w"), indent=1)
print("passi", len(steps))
