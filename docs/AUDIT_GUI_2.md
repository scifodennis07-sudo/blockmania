# Audit GUI, secondo giro (verifica delle correzioni)

Revisione: Elena (reviewer). Data: 24/11/2026. Nessun file di codice modificato.
Base: `docs/AUDIT_GUI.md` (primo giro, 64 voci) e `docs/REGOLE_GUI.md`. Sorgenti come sono alle 09:02
(RoleGui e RulesGui controllate per ultime, versione delle 09:02 di Marco).

Priorità: **P1** = perdita di dati o funzione rotta; **P2** = regola violata in modo visibile o comportamento sbagliato;
**P3** = rifinitura o rischio.

---

## 1. Esito delle 64 voci del primo giro

**Risolte: 60. Non risolte: 1 (TicketDialog #1). Risolte solo in parte: 3.**

| Voce del primo giro | Esito |
|---|---|
| 0.1 titolo profilo spostato di 7 px (`UserProfileGui.drawPageNumber`) | RISOLTA: `g.at(real ? -15 : -22, ..., PAGNUM_REAL)` (UserProfileGui:440-442). RoleGui `ADV_ROLE = 128` reale, commento di StaffPage2Glyphs corretto. |
| 0.2 popup chiusi con ESC | RISOLTA in tutti i popup (ma vedi 3.1, 3.2 e 3.3). |
| 0.3 conferma sopra popup senza barra/numero | RISOLTA: `UserProfilePowers.confirm` 543-555 e `StaffProfileGui.bgPopup` 1272-1284 ridisegnano barra, "N/M" e icone. |
| 0.5 TicketStaffGui mancante | RISOLTA: classe nuova, verificata nella sezione 4. |
| Tickets 1-12 | RISOLTE: "1/1" nell'header (1363-1365), titolo "TICKET" scurito e filtro nella barra della lista (1468-1474), sfondo con il contenuto vero (`mainBg`), sezione con barra e "1/1" (2120-2121), conferme con testo specifico (2081-2083), "chiuso da ... il ..." ovunque (`closedLine`), Q cerca su lista e link, riapertura dopo ESC (2765-2777), testa senza istruzione per il player, accenti. |
| TicketDialog 1 (sfondo statico, manca il codice del ticket) | **NON RISOLTA**: è ancora l'immagine fissa clicklink. Va deciso con l'utente se resta un'eccezione. |
| TicketDialog 2 (ESC) | RISOLTA: `canCloseWithEscape(false)` (228), ma introduce un rischio, vedi 3.4. |
| UserProfileGui 1-9 | RISOLTE. Per la 3 vedi 2.4 (i numeri mostrati offline non contano le modifiche in coda). |
| UserProfilePowers 1-4 | RISOLTE (`BAR_MAX = 60`, conferma su comandi completa, riapertura, lore informazioni senza chat). |
| UserProfileRewards 1-2, Rewards 1, 3, 4 | RISOLTE (API per UUID su OfflinePdc, titolo "RICOMPENSE" scurito sopra i livelli). |
| Rewards 2 (sfondo del popup livelli senza tacchette/numeri) | **PARZIALE**: titolo e numero pagina della principale ora ci sono (Rewards 1135-1142), ma tacchette e livelli della pagina principale sotto il popup restano quelli "cotti" nell'immagine ricompense-2/3. P2. |
| UserProfileUpgrades 1-3, UserProfileMines 1-2 | RISOLTE (per UUID, Q sul reset, riapertura della conferma). La logica offline ha problemi nuovi, vedi sezione 2. |
| UserProfileHistory 1-2 | RISOLTE (`topText` con ripieghi, reset solo con Q). |
| StaffProfileGui 1-5, StaffDiscipline 1-2 | RISOLTE (endedBy/endedByName, "tolta da" / "scaduta il", coda messaggi offline). Vedi 3.6. |
| ProfileLists 1-3, RulePopups 1-3, RuleDetailGui 1, TaskGui 1, BlockVariantsGui 1, ShopManager 1, AdminCommand 1 | RISOLTE. AdminCommand: vedi 3.7. |
| RoleGui 1-3 (Marco) | RISOLTE: barra a frecce sotto conferma/annulla (slot 38/42) con "N/M" come in ROLE_NAV.md (RoleGui 128-147), `ADV_ROLE` reale, riapertura dopo ESC. |
| RulesGui 1-2 (Marco) | RISOLTE: titolo fisso (283/615), Q = cerca, pulsante verde "crea regola" sullo slot 53 con `PER_PAGE = 44`. Restano due rifiniture, vedi 3.8. |

---

## 2. Profili offline: OfflinePdc e versioni per UUID

OfflinePdc scrive **valori assoluti** (non somme): applicare due volte la stessa voce non raddoppia niente. Il problema
non è quindi il doppio, ma **l'ordine**: ci sono tre code diverse applicate al login in tre momenti diversi, e nessuna sa
delle altre.

| Coda | Cosa contiene | Quando si applica al login |
|---|---|---|
| `OfflinePdc` (offline-pdc.yml) | miniere, potenziamenti, ricompense, exp (valori assoluti) | subito, `PlayerJoinEvent` LOWEST |
| `StaffTasks.offline` | coin, ball, shell, potenziato, stamina, e i comandi `/adminmania` su miniere/potenziamenti/ricompense (verbo + quantità) | 10 tick dopo |
| `PlayerReset` (pending-resets.yml) | "resetta player" fatto da offline | 10 tick dopo (stesso tick della coda StaffTasks, ordine non definito) |

### 2.1 P1: un reset offline cancella le modifiche fatte DOPO il reset
`PlayerReset.resetPlayer` (righe 80-89) offline mette solo il player in `pending-resets`. Non svuota OfflinePdc
né la coda StaffTasks. Al login OfflinePdc scrive subito le sue modifiche, poi 10 tick dopo `wipeOnline` cancella tutto.
- Esempio: lo staff resetta il player offline, poi gli ridà la miniera 5. Al login il player resta senza miniere.
- Le voci della coda StaffTasks dello stesso tick possono finire prima o dopo il wipe (dipende dall'ordine dei listener).
- Inoltre, dopo il reset offline il profilo continua a mostrare i vecchi dati salvati: lo staff crede che il reset non sia avvenuto.

Correzione: nel reset offline svuotare `OfflinePdc` (`pending.set(id, null)`) e le voci di quel player in
`StaffTasks.offline`. Poi registrare il reset come un "momento zero": le modifiche successive si applicano dopo il wipe,
nello stesso task e in ordine. Finché c'è un reset in coda, il profilo deve leggere i valori di default, non quelli salvati.

### 2.2 P1: due code per gli stessi dati, ordine sbagliato
Miniere, potenziamenti e ricompense possono finire in OfflinePdc (dal profilo) **o** in StaffTasks (da
`/adminmania ... <nick offline>` e dalle task). Al login vince sempre l'ordine "prima OfflinePdc, poi StaffTasks",
non l'ordine in cui lo staff ha fatto le cose.
- Esempio: un comando "setta miniera 2" fatto prima e una modifica dal profilo "miniera 5" fatta dopo: al login il risultato è 2.
- Il profilo legge solo OfflinePdc (più i dati salvati), quindi non vede le voci in coda in StaffTasks e mostra un valore sbagliato.

Correzione: una sola coda per player e per chiave, applicata in ordine di tempo; oppure fare in modo che
`StaffTasks.applyOrQueue` per mine/upgrade/ricompense calcoli il valore e lo scriva in OfflinePdc.

### 2.3 P2: annullare una task non annulla le modifiche offline fatte dal profilo
Con target offline, `StaffTasks.allows` salva `before = ""` (riga ~1102, serve il Player online per `read`).
`done` (1150-1160) collega l'azione a una voce di `StaffTasks.offline`, ma le modifiche di miniere, potenziamenti e
ricompense dal profilo sono in OfflinePdc, quindi non c'è niente da collegare. Se l'ordine viene annullato o scade,
`restoreBefore` esce (before vuoto): la modifica resta.

C'è anche un caso peggiore: il ciclo di `done` collega l'**ultima** voce StaffTasks dello stesso staffer con lo stesso
verbo e la stessa cosa. Se in coda c'era un vecchio `/adminmania mine give` dello stesso staffer, viene collegato
per sbaglio, e annullando l'ordine si cancella quel comando.

Correzione: leggere il "prima" anche offline con OfflinePdc (`read` per UUID) e salvare in OfflinePdc il valore di
annullamento. Il collegamento va fatto con l'id della voce, non con verbo/cosa.

### 2.4 P2: valori mostrati offline senza le modifiche in coda
`PlayerCounters.value(UUID)` legge lo snapshot fatto all'uscita (counters.yml) e non somma le voci della coda StaffTasks.
- Dopo "aggiungi 10 coin" a un offline, l'icona mostra ancora il valore vecchio (la lore dice solo "modifica: al prossimo accesso").
- Il rischio è che lo staff ripeta il comando credendo che non sia andato, e in coda finiscano due "give 10" veri.
- Stessa cosa per stamina e colpo potenziato.

Correzione: mostrare il valore previsto (snapshot più coda) o almeno una riga "&7in coda: &f+10" (c'è già `StaffTasks.pendingOffline`).

### 2.5 P2: dopo il login non si aggiorna niente
`OfflinePdc.onJoin` scrive nel PDC ma non chiama `UpgradeManager.refreshLaunchers`, `AmmoManager.refreshMain` né
l'aggiornamento della bossbar. Lanciapalle (nome/lore) e barra in alto mostrano i valori vecchi finché qualcos'altro
non li aggiorna. Correzione: alla fine di `onJoin`, se ha applicato qualcosa, un task al tick dopo con i refresh.

### 2.6 P3: rischi minori di OfflinePdc
- **Crash tra login e salvataggio**: la coda si cancella da disco subito (`pending.set(id, null); save()`, 243-244),
  ma il PDC del player si salva solo all'autosave o all'uscita. Se il server crasha in mezzo, le modifiche si perdono.
  Chiamare `p.saveData()` dopo averle applicate, oppure cancellare la coda all'uscita.
- **Una scrittura su disco per ogni chiave**: `setInt` → `save()` scrive tutto il file ogni volta.
  `Rewards.resetAll(UUID)` offline fa circa 125 scritture nel thread principale; `setReached("platinum")` ne fa 100.
  Raggruppare (salvataggio unico a fine operazione o differito di 1 tick).
- **Cache di 5 s non pulita all'uscita**: una lettura fatta nel tick dell'uscita può tenere per 5 s i dati di prima
  del salvataggio. Pulire `cache` anche in `PlayerQuitEvent`.
- **Registrazione solo dal costruttore di Rewards** (riga 110): se Rewards non viene creato, la coda non si applica mai.
  Meglio `OfflinePdc.get(this)` in `BlockMania.onEnable`.
- **Comandi in coda di stamina "infinita"**: `UserProfileGui.applyStamina` mette la voce con spec "infinite"
  ma chiama `done(... spec null ...)`. Il collegamento all'incarico funziona solo per caso.

---

## 3. Riaperture dopo ESC, Q, titoli: problemi nuovi o residui

### 3.1 P2: `UserProfilePowers.reopenOnEscape` non guarda il motivo della chiusura
Lo usano ProfileLists (676), RulePopups (669), StaffProfileGui (836) e RoleGui (284). Riapre per **qualunque**
chiusura senza scelta: morte, teleport, chiusura forzata da un altro plugin o dal plugin stesso. Gli altri (TaskGui,
Tickets, TicketStaffGui, BlockVariantsGui, UserProfileMines) controllano invece `Reason.PLAYER`.
- Nessun loop: il limite di 40 c'è, e serve il top inventory CRAFTING.
- Problema: lo staffer morto o teleportato si ritrova la GUI riaperta.
- Rischio: durante lo spegnimento, `runTask` lancia `IllegalPluginAccessException`.

Correzione: passare l'evento a `reopenOnEscape` e uscire se `event.getReason() != Reason.PLAYER` (come TaskGui 2367).

### 3.2 X e uscita: OK
Ho controllato ogni X e ogni "indietro":
- ProfileLists (607), RulePopups (628), StaffProfileGui (1968), RoleGui (`done`), TaskGui, Tickets ("close" = chiusura del
  plugin, non PLAYER), TicketStaffGui (X → `openMain`, X principale = `closeInventory`), UserProfileMines (la conferma
  riapre solo se `h.confirm`).
- Tutti segnano la scelta prima di chiudere o chiudono con un motivo diverso da PLAYER: **la X non viene mai bloccata**.
- Nessun loop: tutte le riaperture hanno il limite di 40 e il controllo "nessun'altra GUI aperta".

### 3.3 P2: UserProfileMines, conferma "morta" se il controllo fallisce
In `onClick` (onYes) se `authorize` o `allowsMine` falliscono (righe 520-526 per il reset, 573-579 per la miniera singola) si fa `return` senza
riaprire niente. Lo staff resta sul pannello di conferma con `confirm = false`: CONFERMA/ANNULLA non fanno più nulla
e ESC chiude tutto. Correzione: in quei rami chiamare `holder.onNo` (riapre le miniere).

### 3.4 P2: TicketDialog senza ESC, rischio di restare bloccati
Con `canCloseWithEscape(false)` si esce solo dal pulsante rosso, che usa `ClickEvent.callback`. Le callback di Paper
spariscono al riavvio o al `/reload` e scadono (durata di default). In quei casi il pulsante rosso non fa niente e resta
solo il pulsante vanilla largo 1 px. Correzione: tenere `canCloseWithEscape(false)` ma rendere l'uscita sicura (azione
del pulsante vanilla più larga sotto il rosso, oppure ESC attivo solo come fallback). Da decidere con l'utente insieme a TicketDialog #1.

### 3.5 P2: conferma sopra la chat ticket con l'inventario nascosto
`Tickets.openConfirm` (2077-2109) nasconde l'inventario (`hideInventory`, gli oggetti vengono tolti e salvati su file)
e apre la conferma di UserProfilePowers. Se quella conferma si chiude senza scelta per un altro motivo (40 ESC, morte,
teleport, vedi 3.1), nessuno chiama `restoreInventory`: il player resta con l'inventario vuoto fino al prossimo ticket
o al prossimo login. Gli oggetti non si perdono, ma spariscono. Correzione: `restoreInventory` anche alla chiusura della
conferma se non si torna alla chat (callback onClose), oppure conferma come holder di Tickets.

### 3.6 P3: messaggi disciplinari persi se lo staffer esce subito
`StaffDiscipline.onJoin` (543-564) toglie i messaggi dalla coda e salva subito, poi li manda 40 tick dopo. Se lo
staffer esce entro 2 s, i messaggi sono persi. Correzione: toglierli dalla coda solo dopo l'invio.

### 3.7 P3: AdminCommand.checkSelf
`targetId` (711-728) prova ogni parola del comando dalla seconda in poi, comprese "coin", "give" e i numeri. Una
parola uguale al nick di un player conosciuto (es. un player chiamato "Coin") viene presa come target. Correzione:
cercare il target solo nella posizione dell'argomento giocatore (come fa `StaffTasks.legacyAction`).

### 3.8 RulesGui (Marco), rifiniture P3
- `drawDimmedBackground(g, filter, page)` (605-616) crea una `Session` senza staff: sotto i popup della creazione la
  lista non tiene conto della ricerca Q, quindi numero pagina e targhette possono essere diversi da quelli della lista
  aperta (R-BG). Correzione: passare lo staffer, o la ricerca, allo sfondo.
- La ricerca si cancella in `open` (170), che è chiamato anche dall'indietro del dettaglio regola: dopo aver guardato
  una regola la ricerca sparisce anche se la GUI non è stata chiusa. Correzione: cancellarla in onClose con motivo
  diverso da OPEN_NEW (come TaskGui).
- Il commento della classe (riga 33) dice ancora "creazione (Q sul pulsante blu)".

### 3.9 Titoli con popup aperto e chiuso: OK
Ricontrollate tutte le coppie titolo normale / sfondo dei popup:
- UserProfileGui (corretto), StaffProfileGui, Tickets (`drawMain` dx 0/7), TicketStaffGui (`background` vs `openMain`);
- Rewards (`titleLevels` riscrive "RICOMPENSE" scurito con le stesse coordinate di `titleMain`; `staffBarTitle` coerente);
- UserProfileUpgrades, UserProfileMines (`fontTitle`), UserProfileHistory, RulesGui, RuleDetailGui, TaskGui, ItemsGui/BlockVariantsGui;
- RoleGui: la barra del ruolo e il "N/M" mantengono lo scarto di 7 px.

Nessun nuovo errore di posizione. Resta solo TicketDialog (immagine fissa).

### 3.10 Q per reset ed eliminazioni: OK
Reset/elimina solo con Q e sempre con conferma in:
- UserProfileGui (resetta player/sanzioni, 862-865), popup comandi (`qOnly` sul "reset", lore "Q per azzerare/svuotare");
- UserProfileMines (reset e miniera singola), UserProfileUpgrades (360-363), UserProfileRewards (247-249, 295-298);
- UserProfileHistory (reset e voce), StaffProfileGui (voce e reset del popup), RuleDetailGui (874-875), TaskGui.

ShopManager usa la doppia azione entro 5 s, che è una conferma accettabile fuori dalle GUI.
Nessun altro tasto elimina.

---

## 4. TicketStaffGui (nuova)

| Regola | Esito |
|---|---|
| R-TIT | OK: "TICKET" in `openMain` (topTitle) e nello sfondo dei popup (`background`: topTitleDim, dx 7); le liste non scrivono un loro titolo. |
| R-INV | OK: `INV_HIGH` (parte bassa di task.png). |
| R-NAV | OK: "1/1" nella principale, "N/M" sempre nelle liste. |
| R-BAR | OK: nome del filtro (o ricerca) nella barra, con `fit` che accorcia col punto e non esce mai. |
| R-FIL / R-Q | OK: sinistro su, destro giù, Q cerca (#numero, codice, nick con tolleranza); la ricerca sparisce alla chiusura vera (onClose 1206-1222). |
| R-ESC | OK: riapertura solo con `Reason.PLAYER`, limite 40; la X della lista torna alla principale. |
| R-DEL | OK: niente si elimina. "Prendi in carico" con shift + click e conferma. |
| R-STATO / R-DATA | OK: "chiuso da X il dd/MM/yyyy HH:mm", "sistema" per le automatiche. |
| R-BG | **P2**: `h.under` (797-800) mette sotto la conferma "prendi in carico" solo lo sfondo e il pannello lista: mancano nome del filtro e "N/M" (stesso errore già corretto in StaffProfileGui). Aggiungere `smallText` della barra e `navText` con lo scarto di -7/+7. |
| R-KEY | P3: lore info "&7prendi: &frispondi o shift + click" è una riga grigia: "shift + click" resta scritto (non diventa icona). Spostarla come istruzione gialla in fondo. |
| Navigazione | P3: click destro su un ticket apre il profilo del player senza ritorno alla lista (la X del profilo chiude). Passare un "indietro" (`UserProfileGui.open` con back) o lasciarlo così ma dirlo all'utente. |
| Prestazioni | P3: `knownNames` (Q cerca) scorre `Bukkit.getOfflinePlayers()` ogni volta, nel thread principale: su server grandi può dare un picco. Tenere una cache dei nomi. |

`Tickets.openStaffList` (vecchia lista staff, 2323) resta solo come ripiego se TicketStaffGui manca: non ha la Q.
Con la classe presente non si raggiunge; si può togliere.

---

## 5. Cosa resta, in ordine di gravità

| # | Pri | Dove | Problema |
|---|-----|------|----------|
| 1 | P1 | PlayerReset 80-89 + OfflinePdc + StaffTasks | Reset offline: le modifiche fatte dopo il reset vengono cancellate al login; il profilo mostra ancora i dati vecchi (2.1). |
| 2 | P1 | OfflinePdc.onJoin / StaffTasks.onJoin | Due code per miniere, potenziamenti e ricompense applicate in ordine fisso, non di tempo; il profilo non vede la coda StaffTasks (2.2). |
| 3 | P2 | StaffTasks.allows/done/restoreBefore | Annullare un ordine non annulla le modifiche offline fatte dal profilo; collegamento sbagliato a vecchi comandi in coda (2.3). |
| 4 | P2 | Tickets.openConfirm 2077-2109 | Inventario nascosto che può restare vuoto se la conferma si chiude in altro modo (3.5). |
| 5 | P2 | UserProfilePowers.reopenOnEscape 136-151 | Riapre dopo morte, teleport e chiusure del plugin: manca il controllo `Reason.PLAYER` (3.1). |
| 6 | P2 | UserProfileGui counter/stamina/potenziato | Valori offline senza le modifiche in coda: rischio di dare due volte (2.4). |
| 7 | P2 | TicketDialog | Sfondo fisso senza codice ticket (non risolta) e uscita che dipende da una callback che può sparire (3.4). |
| 8 | P2 | UserProfileMines onClick | Conferma "morta" se un controllo fallisce dopo CONFERMA (3.3). |
| 9 | P2 | OfflinePdc.onJoin | Nessun refresh di lanciapalle, barra e bossbar dopo aver applicato la coda (2.5). |
| 10 | P2 | TicketStaffGui 797-800 | Sotto la conferma "prendi in carico" manca la barra e il "N/M" della lista (R-BG). |
| 11 | P2 | Rewards ricompense-2/3 | Sotto il popup livelli tacchette e livelli della pagina principale sono quelli dell'immagine (parziale). |
| 12 | P3 | OfflinePdc | Crash tra login e salvataggio, 100+ scritture su disco per reset, cache non pulita all'uscita, registrazione solo da Rewards (2.6). |
| 13 | P3 | RulesGui 605-616, 170, 33 | Sfondo dei popup senza ricerca, ricerca persa tornando dal dettaglio, commento vecchio (3.8). |
| 14 | P3 | StaffDiscipline.onJoin | Messaggi persi se lo staffer esce entro 2 s (3.6). |
| 15 | P3 | AdminCommand.checkSelf | Target cercato in tutte le parole del comando (3.7). |
| 16 | P3 | TicketStaffGui | Lore info con "shift + click" in grigio, profilo senza ritorno, `knownNames` lento (4). |
