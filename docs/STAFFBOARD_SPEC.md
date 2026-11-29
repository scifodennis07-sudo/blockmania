# SPECIFICA - STAFFBOARD (concept C "la mia scheda + righe")

Autrice: Irene. Per Sara (grafica) e Luca (plugin). Stato: specifica finale della scelta dell'utente. Niente codice qui.
Valgono sempre `docs/REGOLE_GUI.md` e `maniablock5/docs/design-team/GUIDA_STILE.md`.
Riferimenti: `docs/STAFFBOARD_PROPOSTA.md` (sezioni e notifiche) e il mockup `/mnt/user-data/outputs/staffboard_C.png`.
Le voci segnate **[DA CONFERMARE]** sono proposte mie: l'utente deve dire sì o no prima che si facciano.

---

## 1. Come si apre

- Comandi: `/staffboard` e `/sb`. In più `/adminmania staffboard`, per chi è abituato ad `/adminmania`.
- Chi la apre: qualunque staffer. Il controllo è lo stesso di `Tickets.isStaff`: OP oppure un permesso `blockmania.role.<ruolo>` di `adminmania.roles`.
- Chi NON la apre:
  - chi non è staff: messaggio tiny rosso "QUESTO COMANDO È SOLO PER LO STAFF.", suono di errore;
  - **lo staffer sospeso** (`StaffDiscipline.isSuspended`): è come se non fosse staff, stesso messaggio. Non si dice altro: la sospensione la vede nel suo profilo quando torna.
- I comandi di oggi (`/adminmania ticket`, `task`, `userprofile`, `staffprofile`, `rules`, `staffrules`) restano tutti.
- Ritorno: ogni GUI aperta dalla staffboard riceve un `back`. La sua X diventa "indietro" e riporta alla staffboard, sulla stessa pagina.
  - `TicketStaffGui.open(p, back)` esiste già.
  - Va aggiunto a `TaskGui`, `RulesGui`, `UserProfileGui` e `StaffProfileGui`, con lo stesso schema di Davide: `Runnable` salvato per player, tolto alla chiusura vera e al quit.

## 2. Pagine

| Pagina | Chi la vede | Numero in alto |
|---|---|---|
| STAFF (righe del lavoro) | tutto lo staff | "1/1" per lo staff normale, "1/2" per l'owner |
| OWNER | solo l'owner | "2/2" |

- **Chi è owner [DA CONFERMARE]**: OP oppure chi ha il permesso `blockmania.role.co-founder` o `blockmania.role.founder`, cioè `AdminCommand.level` almeno co-founder. Oggi nel plugin non esiste un ruolo che si chiama "owner".
- Per chi non è owner la pagina 2 non esiste: le frecce sono spente (lore: solo la pagina) e il numero è "1/1", come vuole REGOLE_GUI.

---

## 3. Griglia (uguale nelle due pagine)

```
       c0   c1   c2   c3   c4   c5   c6   c7   c8
r0   [  X   X ][ <  |    1/2     |  > ][  i    i ]
r1   [ TESTA    ][ic][ RIGA 1                 ][ N ]
r2   [ (2x2)    ][ic][ RIGA 2                 ][ N ]
r3   [ CELLA 1  ][ic][ RIGA 3                 ][ N ]
r4   [ CELLA 2  ][ic][ RIGA 4                 ][ N ]
r5   [ CELLA 3  ][ic][ RIGA 5                 ][ N ]
```

| Zona | Slot | Note |
|---|---|---|
| X | 0, 1 | chiude (dalla staffboard non c'è un "indietro") |
| freccia sinistra | 2 | pagina precedente. Puntino giallo se l'altra pagina ha notifiche |
| barra | 3, 4, 5 | numero pagina "N/M", sempre presente; nessuna azione |
| freccia destra | 6 | pagina successiva. Puntino giallo come sopra |
| i | 7, 8 | informazioni, nessuna azione |
| testa (scheda) | 9, 10, 18, 19 | testa 2D dello staffer che apre: `Heads.head2d(id, true, ...)` nello slot 9, che sborda sul riquadro 2x2 come nello userprofile |
| cella 1 | 27, 28 | stelle degli ultimi 7 giorni |
| cella 2 | 36, 37 | incarico task in corso |
| cella 3 | 45, 46 | ticket presi x/9 |
| riga 1..5 | riga r: slot `9r+2` .. `9r+8` (r = 1..5) | tutta la riga è UN pulsante: 7 slot con lo stesso nome, la stessa lore e le stesse azioni |

Le righe vuote (pagina con meno di 5 voci) restano disegnate, grigie e senza item d'azione: il layout non salta.

### 3.1 Scheda a sinistra (uguale nelle due pagine)

**Testa**

| | |
|---|---|
| Nome | `&f<nick>` |
| Lore | `&7grado: &f<grado>` / `&7id staffer: &fs-3` / `&7tutor: &f<nick o "nessuno">` / riga vuota / `[sinistro] profilo  [destro] grado e disciplina` |
| Click | sinistro = `StaffProfileGui.open(p, p, 0)`; destro = pagina 2 dello staffprofile; Q = niente |
| Badge | giallo sull'angolo del riquadro se ha ricevuto un warn staff, un depex o un nuovo tutor non ancora visto |

**Celle** (solo numeri, scritti dal plugin con le cifre 3x5, nessun testo)

| Cella | Icona | Valore | Lore | Click |
|---|---|---|---|---|
| 1 | stella | media delle stelle a 7 giorni, es. `4.6` (`-` se non ce ne sono) | `&7stelle 7 giorni: &f4,6 (12)` / `&7stelle 30 giorni: &f4,4 (51)` | sinistro = staffprofile pagina 1 |
| 2 | clessidra | tempo che manca all'incarico, es. `3:12`, oppure `-` | `&7incarico: &fTask #12, ordine 2` / `&7scade: &f29/11/2026 15:42` | sinistro = riapre l'ordine in carico (se c'è) |
| 3 | ticket | `3/9` | `&7ticket presi: &f3/9` / `&7non letti: &f5` | sinistro = `TicketStaffGui` sezione MIEI |

**i** (lore): `&7pagina: &f1/2` / `&7grado: &f<grado>` / `&7notifiche: &f<totale>` / `&7player online: &f<n>`.

---

## 4. Pagina 1 - STAFF (tutto lo staff)

Le voci chieste dall'utente sono 6, ma nel concept C le righe sono 5 (righe 1-5 della griglia, una riga per riga di slot).
Proposta: i due regolamenti diventano UNA riga **REGOLAMENTO**, con sinistro = regole utenti e destro = regole staff.
Alternativa: PLAYER ONLINE diventa una cella della scheda e i due regolamenti restano due righe. **[DA CONFERMARE quale delle due]**

| Riga | Slot | Icona | Etichetta | Sinistro | Destro | Q | Cella numero |
|---|---|---|---|---|---|---|---|
| 1 | 11-17 | cartella task | TASK | `TaskGui.open(p, back)` | se ho un incarico riapre l'ordine, altrimenti la lista task sul filtro "prendibili" **[DA CONFERMARE]** | - | **giallo**: ordini che il mio grado può prendere + miei eventi task non visti |
| 2 | 20-26 | ticket | TICKET | `TicketStaffGui.open(p, back)` | sezione APERTI, filtro "da prendere" | cerca: incudine `#12`, `12`, codice o nick, poi apre la chat | **giallo**: ticket da prendere + non letti nei miei + tag |
| 3 | 29-35 | testa con lente | PROFILI | ricerca player (4.1) | - | - | vuota |
| 4 | 38-44 | libro | REGOLAMENTO | `RulesGui` (regole player) | `StaffRulesGui` (regole staff) | - | vuota |
| 5 | 47-53 | teste | PLAYER ONLINE | popup player online (4.2) | - | cerca un nick tra gli online | **grigia**: numero dei player online (informazione, non notifica) |

Lore delle righe: 2-3 righe utili, una riga vuota, poi i tasti su UNA riga con le icone KeyIcons. Esempi:

```
TASK                                 (nome &f&l)
ordini prendibili: 3
incarico: Task #12, scade alle 15:42     (solo se c'è)

[sinistro] apri  [destro] incarico
```
```
TICKET
da prendere: 4
non letti nei tuoi: 5

[sinistro] apri  [destro] da prendere  [Q] cerca
```
```
PROFILI
cerca: nick, u-id o s-id

[sinistro] cerca
```
```
REGOLAMENTO
regole utenti: 48
regole staff: 21

[sinistro] utenti  [destro] staff
```
```
PLAYER ONLINE
online: 37
staff online: 4

[sinistro] apri  [Q] cerca
```

- Il numero dei player online si aggiorna al volo nella lore. La cella (nel titolo) si ridisegna al massimo una volta ogni 5 secondi e solo se il numero è cambiato.
- Cella con 3 cifre: fino a "999" ci sta (larga 20 px, 15 px di testo).

### 4.1 PROFILI: cerca un player

1. Sinistro sulla riga apre l'incudine (come le altre ricerche: `askText`; se il testo è lungo, popup "continua in chat").
   - Nome dell'incudine: "CERCA PLAYER".
   - Placeholder: "NICK, U-ID O S-ID".
2. Come si cerca (minuscole e maiuscole sono uguali):
   - `u-12` / `s-3`: id esatto (`PlayerIds.byId`);
   - nick esatto: si apre **subito** `UserProfileGui.open(p, id)`, come oggi `/adminmania userprofile`;
   - altrimenti si cercano TUTTI i nomi simili tra i player conosciuti dal server (online + `Bukkit.getOfflinePlayers()` con un nome). Ordine: inizia con il testo, poi contiene il testo, poi simile (al massimo 2 lettere diverse, scambiate o mancanti: distanza di Levenshtein ≤ 2). Dentro ogni gruppo, gli online prima e poi per ultimo accesso.
3. Risultati: **popup lista teste** (4.3) sopra la staffboard scurita.
   - Barra: "RISULTATI: <TESTO>", accorciato se non ci sta.
   - 21 per pagina, numero pagina sempre presente.
4. Nessun risultato: popup lista vuoto con barra "NESSUN RISULTATO" e il solo pulsante blu "CERCA ANCORA" (riapre l'incudine). Niente messaggio in chat.
5. Click su una testa: sinistro = `UserProfileGui` (la X del profilo torna ai risultati); destro = staffprofile, solo se quel player è o è stato staff.

### 4.2 PLAYER ONLINE: popup teste

- Popup lista teste (4.3) con i player online. Barra = nome del filtro.
- Pulsante filtro (blu ≡, slot destro della fila comandi): sinistro = su, destro = giù, Q = cerca un nick (filtro avanzato, sparisce alla chiusura della GUI). Filtri:
  - TUTTI;
  - STAFF;
  - SANZIONATI (mute attivo o 3 warn);
  - NUOVI OGGI (primo accesso oggi).
- Le teste dei sanzionati hanno il "!" giallo in basso a destra.
- Click: sinistro = profilo; destro = staffprofile (solo staff); Q = niente.

### 4.3 Popup lista teste (si usa in 4.1, 4.2 e 5.2)

- Pannello: popup lista del profilo `userprofile-23` (X rossa, barra, pulsante blu ≡, griglia 7x3, frecce con il numero pagina), sopra la staffboard scurita.
- Il titolo "STAFFBOARD" resta identico, solo più scuro. L'inventario non si scurisce.
- Item: `Heads.head2d(id, false, nome, lore)` (item_model `head_2d`). Se la skin non è ancora pronta: `Heads.whenReady`, poi si aggiorna lo slot.
- Lore di una testa (compatta, date con l'anno):

```
Mario                          (nome: &a online / &7 offline)
id utente: u-00012
stato: online | visto: 28/11/2026 21:14
staff: Mod                     (solo se è staff)
sanzione: mute attivo          (solo se c'è)

[sinistro] profilo  [destro] staffprofile
```

---

## 5. Pagina 2 - OWNER (solo owner)

| Riga | Slot | Icona | Etichetta | Sinistro | Destro | Q | Cella |
|---|---|---|---|---|---|---|---|
| 1 | 11-17 | scudo con lente | STAFFPROFILE | cerca uno staffer (5.1) | il mio staffprofile | - | vuota |
| 2 | 20-26 | scudo | LISTA STAFF | popup lista staff (5.2) | - | cerca nick o s-id | **giallo**: sospensioni che finiscono entro 24 ore + pex/depex non visti |
| 3 | 29-35 | foglio | RESOCONTO **[DA CONFERMARE]** | registro delle azioni dello staff: `adminmania.log` + `MovementLog` STAFF + eventi task e ticket. Filtri: tutto, comandi, sanzioni, ticket, task, negati | solo i NEGATI di oggi | cerca nick | **giallo**: azioni NEGATE di oggi non ancora viste |
| 4 | 38-44 | grafico | ANDAMENTO **[DA CONFERMARE]** | numeri di oggi / 7 / 30 giorni: ticket aperti e chiusi, voto medio, sanzioni date, task completate (dai dati che ci sono: `Tickets`, `SanctionManager`, `StaffTasks`) | classifica staff (ticket, stelle) | - | vuota |
| 5 | 47-53 | chiave inglese | SISTEMA **[DA CONFERMARE]** | popup con 3 pulsanti: RELOAD (`system reload`, con conferma), TEST TASK (`/adminmania task test`, acceso/spento), SANZIONI: TEST/VERE (solo lettura di `sanctions.enforce`) | - | - | **giallo** "1" finché le sanzioni sono in modalità TEST |

- Le azioni passano dai controlli di sempre (`AdminCommand` e il suo registro). La staffboard non dà permessi nuovi.
- Su SANZIONI: oggi non c'è un comando per cambiare `sanctions.enforce`. Si mostra soltanto: per cambiarlo serve una decisione a parte.

### 5.1 STAFFPROFILE: cerca uno staffer

Come 4.1, ma tra gli staffer conosciuti (`StaffRoles.knownStaff`: attuali ed ex), anche per s-id.
- Nick esatto: apre subito `StaffProfileGui.open(p, id)`.
- Altrimenti: popup lista teste con tutti i nomi simili. Nella lore c'è `grado:` (oppure `ex staff`).

### 5.2 LISTA STAFF

- Popup lista teste con tutti gli staffer **pexati**: grado della scala oppure ruolo speciale.
- Ordine: dal grado più alto, poi per nick.
- Pulsante filtro: sinistro = su, destro = giù, Q = cerca nick o s-id. Filtri, nell'ordine:
  - TUTTI;
  - un filtro per ogni ruolo di `StaffRoles.ORDER` (jr-helper, helper, jr-mod, mod, sr-mod, jr-admin, admin, sr-admin, builder, dev, t-maker);
  - SOSPESI;
  - ONLINE.
- Barra = nome del filtro.
- Lore:

```
Luca                           (&a online / &7 offline)
grado: Mod  | speciali: builder
id staffer: s-3
tutor: Anna
sospeso fino al: 30/11/2026 18:00   (solo se sospeso)

[sinistro] staffprofile  [destro] grado e disciplina
```

- Click: sinistro = `StaffProfileGui` pagina 1; destro = pagina 2. La X torna alla lista, sullo stesso filtro e la stessa pagina.

---

## 6. Notifiche (riassunto)

- Solo nella cella a destra della riga.
  - Gialla con il numero (1-9, poi "9+") quando c'è da fare.
  - Grigia e vuota quando non c'è niente.
  - L'unica cella grigia con un numero è PLAYER ONLINE, perché è un'informazione.
- Si spengono da sole quando il problema è risolto (ticket preso, ordine preso, sospensione finita). Gli eventi personali (tag, warn staff, incarico scaduto) si spengono quando apri la sezione.
- Puntino giallo sulle frecce se l'altra pagina ha notifiche.
- All'ingresso, solo se ci sono notifiche: messaggio tiny cliccabile "HAI 4 NOTIFICHE NELLA STAFFBOARD." che apre la staffboard.
- Restano gli avvisi in chat di oggi dei ticket.

---

## 7. Cosa disegnare (Sara)

Cartella `custom-gui/staffboard/`. Nomi minuscoli e voce in `README_CARTELLE.txt`. Caratteri nuovi nel font `minecraft:task` da U+E182 in poi (U+E181 è di Davide), così vanno bene `inv_full`, velo e centri di TaskGui. Bisogna partire da `task.png`: header, cornice e la sua parte bassa, che è quella corretta.

1. **`staffboard.png`** (sfondo concept C, 256x256), misure del mockup:
   - riquadro hatch: copia esatta di quello dello userprofile (nero x 14..49, y 50..85);
   - blocco delle 3 celle piatte: nero x 14..49, y 90..142, celle alte 17 px separate solo dal bordo;
   - blocco delle righe: nero x 54..169, y 49..140, 5 righe da 18 px allineate al passo degli slot. Ogni riga ha: cella icona (interno x 55..76) | barra del nome (x 77..146) | cella numero (x 147..168), divise solo dal bordo `#444444` / `#c1c1c1`, riempimento bicolore;
   - niente scritte nel PNG: nomi, numeri e titolo li scrive il plugin.
2. **Cella numero accesa** (overlay 22x18 da mettere sopra la cella): riempimento `#ffcd28`, bordo alto/sinistro scuro e basso/destro chiaro. Bisogna scegliere con Dennis il marrone (`#69410a` della guida o `#6e3c00` del badge).
3. **Badge senza "!"**: `ticket/badge.png` 9x9 con il centro tutto giallo. Più le cifre 3x5 in `#5a2800` (1-9 e "9+": 10 glifi) e il puntino giallo 5x5 per le frecce.
4. **Velo "spento" di una riga** (colori x0,61 + 26, solo sulla riga: cella icona + barra + cella numero). Serve per le righe che il grado non può usare, come ha deciso l'utente (vedi 8).
5. **Icone delle righe** (16x16, contorno `#221628`, luce in alto a sinistra, ombra `#444444` sotto):
   - TASK: cartella; si può riusare `task_cartella`;
   - TICKET: si riusa `icone-profilo/ticket`;
   - PROFILI: testa con lente, nuova;
   - REGOLAMENTO: libro, nuova;
   - PLAYER ONLINE: due teste, nuova;
   - STAFFPROFILE: scudo con lente, nuova;
   - LISTA STAFF: si riusa `icone-profilo/staff`;
   - RESOCONTO: foglio; si riusa `task_testo`;
   - ANDAMENTO: grafico, nuova;
   - SISTEMA: chiave inglese, nuova.
6. **Icone delle celle** (16x16): stella (si può partire da `ticket_ev_rated`), clessidra (si riusa `task_in_carico`), ticket.
7. **"!" giallo per le teste** dei sanzionati: badge tondo 7x7 da sovrapporre in basso a destra dell'item.
8. **Popup teste**: si riusa `userprofile-23` così com'è (con il pulsante blu ≡ di `userprofile-26` dove c'è il filtro). Popup di SISTEMA: si riusa il popup a 3 pulsanti di TaskGui (`U+E20A`) o `confirmOver`.

Controllo finale: ingrandimento x4 e poi in gioco a scala GUI 3. Tutti gli elementi cliccabili sopra gli slot giusti (sezione 3).

## 8. Per Luca (comportamento, non codice)

- Nuova GUI con Holder proprio, come TaskGui: azioni per click sinistro, destro e Q (DROP); onDrag e onClose; il `back` per tornare.
- Titolo: "STAFFBOARD" con `topTitle`. Sotto i popup si usa `topTitleDim`, che lascia il titolo nella stessa posizione esatta.
- Lore si aggiorna al volo; il titolo (celle gialle, puntini, celle della scheda) si ridisegna riaprendo, al massimo ogni 5 secondi e solo se qualcosa è cambiato. Scheduler sempre con `() -> { ... }`.
- Date `dd/MM/yyyy HH:mm` (Europe/Rome). Chi ha fatto e quando sui completati. Lore con le icone KeyIcons al posto delle parole click, sinistro, destro e Q.
- Eliminare: in questa GUI non si elimina niente.
- Ogni apertura di sezione passa dai permessi di oggi. Una riga che il grado non può usare resta al suo posto, **spenta e scurita** (velo, 7.4). Nella lore c'è solo il nome in grigio, senza scritte tipo "solo helper", e il click non fa niente.
  - Oggi capita al **jr-helper**: PROFILI, REGOLAMENTO e PLAYER ONLINE richiedono `profile.see` / `sanctions.see` (helper+), quindi per lui sono spente; TASK e TICKET sono attive.
  - La pagina OWNER invece non è "spenta": per chi non è owner non esiste proprio (numero "1/1").

## DECISIONI DELL'UTENTE (29/11/2026) - valgono sopra a tutto il resto
- Pagina 1: i due regolamenti sono UNITI in una riga REGOLAMENTO (click sinistro = utenti, click destro = staff).
- "Owner" = da ADMIN in su (admin, sr-admin, co-founder, founder) piu' OP. Solo loro vedono la pagina 2.
- Pagina 2 (owner): STAFFPROFILE, LISTA STAFF, RESOCONTO, ANDAMENTO, SISTEMA (tutte e tre confermate).
- Niente "richieste". Staffer sospeso = non e' staff, la staffboard non si apre.
