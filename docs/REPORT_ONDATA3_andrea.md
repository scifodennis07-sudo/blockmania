# REPORT ONDATA 3 - Andrea5 (turni staff, GUI, popup pausa)

Non compilato (nessun jar Paper in locale): sintassi controllata con javac (solo errori di simboli mancanti), nessun commit.

## File
- `Shifts.java` (nuovo): dati + conti. `shifts.yml` (prenotazioni per giorno, pause, presenza). 6 fasce, 3 sezioni, max 5, una sola sezione per fascia (CONFLICT), serveStaff() (carenza / bisogno), pause persistenti con timestamp di inizio, motivo a fine pausa. Ore = fascia prenotata con player online meno le pause (presenza con battito ogni minuto; crash = presenza fino all'ultimo battito, la pausa invece continua).
- `ShiftsGui.java` (nuovo): griglia con glifi di Irene (font turni, turni_r1..r6, tiny_y42/60/78/96/114/132), teste `Heads.head2d`, + che prende il primo slot da sinistra, click sulla propria testa = libera con confermaOver, tab sezioni (8/17/26), PAUSA (44), chiudi/torna (53), slot 35 invisibile = oggi/domani (config turni.giorni-avanti). Titolo "TURNI <SEZIONE>".
- `PauseGui.java` (nuovo): popup su GUI turni scurita (titolo identico), font turni_popup, frase tiny_y54, timer tiny_y71, FINE PAUSA slot 29..33. Non si chiude: ESC riapre, controllo ogni secondo (anche altre GUI), riapre al rientro (join) e dopo crash. FINE PAUSA -> askText (incudine, chat se lungo) col motivo; ESC sull'incudine = torna il popup; motivo valido = fine pausa e chiusura.
- `BlockMania.java`: campi, registrazione prima della staffboard, stop in onDisable, getShifts/getShiftsGui/getPauseGui.
- `StaffBoard.java`: SOLO la riga TURNI (abilitata, apre `ShiftsGui.open(p, backTo(p, pg))`). INFO TURNI di Marco5 non toccata.
- `config.yml`: sezione `turni` (minimo-settimanale 14, giorni-avanti, pausa.*, serve-staff.*, soglie colori con livelli speciali, warn-command).

## Contratto per Marco5 (InfoTurniGui, gia' compatibile)
`Shifts.of(plugin)`, `workedHours(u, days)`, `pauseHours(u, days)`, `hoursBySlot(u, days)` (6 valori: 10-12, 13-15, 15-17, 17-19, 20-22, 22-24), `weeklyHours(u)`, `onPause(u)`. Extra: `weeklyMinimum()`, `levels()`, `levelOf(ore)` (soglie da config).

## Hook warn
`Shifts.onAwayWithoutPause(uuid, slot, ms)` vuoto e non chiamato (+ config `turni.warn-command` non letto). Anche `Shifts.setNeed(Section, bool)` per segnalare bisogno da altri sistemi.

## Da sapere / da testare in gioco
- Asset di Irene non ancora in assets/minecraft: servono font `turni`, `turni_r1..r6`, `turni_popup`, `tiny_y42/60/96/114/132/54/71` (cartella docs/proposte/turni_irene_assets/font). Nomi font = quelli del doc.
- Il timer del popup e' nel titolo: si aggiorna riaprendo l'inventario ogni secondo (il mouse puo' ricentrarsi). Alternativa: `InventoryView.setTitle` se Paper 1.21.8 lo permette (non verificato senza jar).
- "Serve staff": fascia entro 120 min (o in corso) con meno di 1 staffer nella sezione; IN GAME anche con >=3 ticket senza staffer (in corso). Di default quindi le fasce vicine vuote sono gialle.
- Pausa solo se prenotato nella fascia in corso (config pausa.solo-in-turno).
- Soglie `turni.soglie` assolute (14 = verde): se cambi minimo-settimanale adeguale a mano.
- Le soglie dei colori e la barra sono usate da InfoTurniGui di Marco5, non da questi file.
- Solo staffer liberano il proprio posto; nessun override admin (non richiesto).
