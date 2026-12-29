# Regole GUI BlockMania (valgono in TUTTO il plugin, sempre)

Ogni modifica chiesta dall'utente su una GUI va applicata a TUTTE le GUI e a tutti i popup del plugin
(profilo utente, staffprofile, task, ticket, /adminmania ticket, regole, miniere, ricompense, potenziamenti,
oggetti, varianti, shop, cronologia, liste...). Mai solo nella GUI dello screenshot.

## Popup
- Sotto un popup la GUI di sotto e' scurita, ma il TITOLO in alto resta IDENTICO (stesso testo, stessa posizione
  al pixel), solo piu' scuro. Il popup non scrive un suo titolo. Popup sopra popup: resta il titolo della GUI principale.
- Il titolo con popup aperto e chiuso deve stare nella stessa posizione esatta (stesso x, stesso font).
- L'inventario del player NON si scurisce (inv_full U+E000/E001/E002).
- Lo sfondo scurito combacia al pixel con la GUI normale.
- La barra descrittiva del popup mostra SEMPRE un testo (nome filtro/sezione); il testo non esce mai dalla barra
  (barra allargata, font piu' piccolo o testo accorciato).
- Ogni popup ha la sua descrizione specifica dove serve; punteggiatura corretta.
- Popup si chiudono solo con i pulsanti (conferma/annulla ecc.).
- Scritte dei pulsanti verde/rosso: font tiny_y91.
- OGNI PULSANTE DISEGNATO COINCIDE ESATTAMENTE CON GLI SLOT CLICCABILI (griglia 18 px, a scala 3 = slot da 54 px): slot (c, r) = quadrato 18x18
  a x = 14 + 18c, y = 32 + 18r (immagine 256x256), slot = r*9 + c. Un pulsante e' un rettangolo di slot INTERI (anche 2 o 3), il bordo disegnato
  e' il bordo degli slot, gli slot sono tutti e soli quelli dentro il rettangolo e nessuno slot e' condiviso con un altro pulsante.
  Non si spostano gli slot per adattarli al disegno: si ridisegna il pulsante. Popup centrati sulla griglia (7 colonne attorno a x = 95).
  `GnCmdLayout.java` e' GENERATO dal pack (`tools/popup_griglia.py`, sorgente unica); controllo automatico disegno-vs-slot:
  `python3 -I tools/verifica_slot_popup.py <plugin>` nel repo pack (e workflow "Verifica slot popup"). Va lanciato prima di ogni commit che tocca un popup.
- Numeri nei popup: il numero al centro e' cliccabile e si scrive col tastierino (popup scrivi); niente tetto dove non c'e' un massimo (consegna a pile).

## Navigazione e filtri
- Numero pagina "N/M" sempre presente (anche 1/1), centrato nella barra frecce, scritto col FONT NORMALE di Minecraft (bianco con ombra, cifre ascii.png: set F700 / font num_y<N>, helper PageNum), MAI coi font tiny.
- Scritte (titoli nelle barre, etichette dei pulsanti, N/M): dritte e centrate nella barra/pulsante in orizzontale e in verticale (si misura sullo screenshot del client vero; tiny_y<N> = lettere alte 5 px a y N+1..N+5, cifre num_y<N> alte 7 px a y N..N+6, stesso centro N+3).
- Filtri: click sinistro = su (precedente), click destro = giu' (successivo). Azioni extra su Q.
- Q sul filtro = filtro avanzato (cerca per codice/nick) dove ha senso; sparisce alla chiusura della GUI.
- Eliminare: con un click normale (non Q, ONDATA 4 punto 16), sempre con conferma.

## Testi e lore
- Lore semplici e compatte: "&7etichetta: &fvalore", riga vuota, istruzioni in fondo su UNA riga.
- Icone dei tasti (KeyIcons) al posto delle parole click/sinistro/destro/shift/Q ovunque (lore, nomi, chat,
  bossbar, actionbar, titoli).
- Date sempre con anno: dd/MM/yyyy HH:mm.
- Stati "completato/chiuso/risolto": dire anche DA CHI e QUANDO (data con anno e ora).
- Riquadri di messaggio centrati: testo centrato.
- Niente istruzioni in chat inutili, niente righe tipo "solo srmod".

## Profili
- Nei profili (utente e staff) si puo' fare TUTTO anche se il player e' OFFLINE (dati salvati/coda offline).

## Grafica
- Stile dell'utente (docs/design-team/GUIDA_STILE.md nel repo pack), icone ridisegnate non scalate,
  nomi file minuscoli, allineamenti misurati al pixel.

## Popup comandi e popup ricompense (1.99.1)
- Testata (X rossa, barra titolo, i arancione) COPIATA da userprofile-19, identica alle altre GUI: anello alto 16 px nella riga slot alta (y32..47). Mai ridisegnata.
- Titolo sempre intero e centrato nella barra: se supera 66 px si tolgono le vocali interne (STANDARDBALL -> STNDRDBLL), poi un punto finale.
- Tasti comando = grafica originale (icona + etichetta, 62-64 px, quasi attaccati). Cliccabili = slot interi; il disegno puo' sconfinare di pochi px (max 10) SOLO su slot vuoti.
- Un comando non utilizzabile NON si mostra (niente tasti grigi/velati): una variante del popup per ogni insieme di comandi (CmdPopups.CMD_POPS), tasto dispari centrato.
- BAN/MUTE senza sanzione: solo AGGIUNGI; WARN senza warn: solo AGGIUNGI, al massimo: solo RIMUOVI.
- Popup centrati a (95, 89) +-1 px; popup ricompense (livelli, pass, giornaliera): testata e frecce di pagina (slot 47-51) coincidono con gli slot cliccabili.
- Controllo: `python3 -I tools/verifica_slot_popup.py <plugin>` (repo pack) prima di ogni consegna.

## Popup del profilo, pagina 2 (1.99.5)
- RESET, CRONOLOGIA (scelta + liste), AGGIUNGI/MODIFICA VIP, RANK SPECIALI, PEX/RUOLI e le conferme/numeri aperti da li' usano il sistema velo + popup trasparente + overlay
  (CmdPopups, ProfilePopups, RoleGui, ProfileLists): niente piu' pannelli cotti (up_popup, userprofile3, mines) ne' incudine per le durate.
- Rank VIP scelti da una LISTA (VIP arancione, MVP blu, DELUXE verde, ELITE viola, ROYAL rosso = vault 1..5, SpecialRanks.VIP_GRADES), poi durata in giorni (tastierino) o PERMANENTE, poi conferma.
- Rank speciali: nessuna durata, un click assegna (permanente) o toglie (con conferma); stato attivo = riquadro colorato.
- NESSUN tasto Q nei popup del profilo: ogni azione e' un click normale (le eliminazioni passano dalla conferma). Il Q resta solo dove c'e' un handler che funziona
  (ricerca nei filtri delle liste, cambio nick sulla testa).
