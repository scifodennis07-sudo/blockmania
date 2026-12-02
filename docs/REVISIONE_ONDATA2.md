# Revisione ondata 2 (Elena, 02/12/2026)

Lettura a mano (non compilabile in locale; parse javac ok sui file toccati, errori solo di simboli mancanti).
Nessun commit/push.

## 1. Popup di conferma: come funzionano
Quasi tutti i popup passano da `UserProfilePowers.confirmOver` (ticket chiudi/stelle, task, regole, profili, cronologie,
ricompense, potenziamenti, nick, annunci, VIP/rank). Hanno guardia doppio click (`chosen`), ESC riapre solo con
`Reason.PLAYER` (max 40), sfondo scurito dal chiamante. Le eccezioni con codice proprio: `UserProfileMines.ask`
(conferma interna, ok), `TaskGui.choose` (popup a frecce, ok), `RoleGui` (popup proprio).

Controllati uno per uno (annulla riporta alla GUI di partenza, conferma esegue e riapre): Tickets.openConfirm (chiudi /
stelle), TicketStaffGui.confirmTake, TaskGui (togli ordine, elimina anteprima, salva, rinuncia/continua, prendi, togli
ordine dalla task, elimina, ripristina), RuleDetailGui.askDelete, RulePopups (salva campo, codice, SOSTITUISCI),
RulesGui.collisionPopup, StaffProfileGui (sospensione, warn/depex/sospendi, reset/elimina voce, tutor),
UserProfileGui (reset player/sanzioni, VIP, rank), UserProfileHistory, UserProfileRewards, UserProfileUpgrades,
UserProfileMines, StaffBoard (annuncio), NickChange.

## 2. Bug corretti
1. **Popup di conferma "morto"** (UserProfilePowers.confirmOver): dopo il click la scelta e' consumata (`chosen`), ma se la
   callback non apriva niente (guard() falso, controllo permessi fallito, callback nulla, eccezione) il popup restava a
   schermo con i pulsanti inutilizzabili ("annulla/conferma non funzionano"). Ora `laterSafe`: dopo la callback, se dopo 3 tick
   il popup e' ancora quello aperto, viene chiuso. Vale per TUTTI i confirmOver (ticket, task, regole, profili...).
2. **UserProfileHistory (cronologia sanzioni)**: Q su voce / azzera cronologia non controllava nessun permesso (il
   profilo la apre con solo "sanctions see"): un grado basso poteva eliminare/azzerare sanzioni. Ora serve
   `sanctions undo` (come l'azzeramento dal profilo), al Q e di nuovo alla conferma.
3. **RoleGui (pexa staff)**: doppio click su CONFERMA nello stesso tick eseguiva `set` due volte (per i ruoli speciali e'
   un toggle: aggiungeva e subito toglieva, due messaggi). Ora guardia `session.done`.
4. **RoleGui permessi**: un admin poteva ripexare (cambiare il grado di) chi aveva il suo stesso grado o piu' alto verso un
   grado piu' basso (controllato solo il grado NUOVO). Ora serve essere strettamente sopra il grado attuale del bersaglio
   (tranne su se stessi; i ruoli speciali non sono toccati).
5. **NickChange - SpecialRanks e OfflinePdc non venivano salvati/riletti**: sono singleton (`of()`/`get()`), non campi di
   BlockMania, quindi la ricerca per riflessione non li trovava: il file `special-ranks.yml` veniva migrato ma la memoria
   teneva il vecchio UUID e al primo save VIP/rank speciali del player cambiato sparivano. Aggiunti i due casi in
   `instancesOf`. In `OfflinePdc.load()` aggiunto `queue.clear()` (la rilettura lasciava la coda sotto il vecchio UUID).
6. **NickChange - perdita dati di inventario**: con account diverso e target online, il player veniva kickato senza
   `saveData()`: la copia di `playerdata/<uuid>.dat` era vecchia (inventario/posizione dall'ultimo autosave). Ora
   `saveData()` prima della copia.
7. **NickChange - permesso**: il controllo admin era solo all'inizio; ora anche alla conferma (il grado puo' cambiare
   mentre i popup sono aperti).
8. **StaffBoard annunci**: la conferma "Pubblica" non rivalutava `isOwner`; ora si'.
9. **Nametags.onChat** (thread asincrono): lettura di SpecialRanks/StaffRoles senza protezione; un'eccezione avrebbe rotto
   la chat del player. Ora `try/catch` e si lascia il formato standard.

## 3. Da decidere (non toccato)
- **NickChange sul thread principale**: `run()` legge e riscrive TUTTI i .yml del plugin (Files.walk + split righe),
  copia i file del mondo e rilegge i sistemi sul main thread: lag di piu' secondi con dati grandi (ticket, cronologie).
  Valutare async + rilettura sul main, oppure avviso "fai il cambio a server scarico". Anche `Bukkit.getOfflinePlayers()` in
  `takenByName` scorre tutta la usercache sul main.
- **NickChange - dopo il kick**: il quit del vecchio account puo' risalvare file/contatori sotto il vecchio UUID
  (playerdata del vecchio uuid, PlayerCounters ecc.). Innocuo ma sporca; il backup `.nickchange` resta.
- **Rules.onRename** non ha nessun ascoltatore registrato (nessuno lo usa): le voci staff che puntano a una regola per
  codice non seguono INSERISCI E SCALA. Collegare se serve.
- **SOSTITUISCI** (RulePopups/RulesGui): la regola vecchia sparisce con cronologia e sanzioni collegate (`hitLog`); le
  sanzioni gia' date che citano quel codice restano col codice (ora della regola nuova). Confermare che e' voluto.
- **Founder**: `founderJoin` collega il nick in `config.yml founders:` al primo player che entra con quel nome. In
  offline-mode (cracked) chiunque con quel nick diventa founder. Va bene solo con online-mode.
- **StaffDiscipline 4 warn**: ok (nessun loop, depex solo se ha ancora un grado). Dopo il depex il contatore non si azzera
  finche' non e' RIPEXATO (REPEX azzera): voluto? Rimozione di un warn dalla lista scala il contatore (ok).
- **SpecialRanks**: scadenza ogni 30 s con save solo se cambia qualcosa (ok). `expire()` e il timer girano sul main; le
  letture da chat async sono su `LinkedHashMap` non sincronizzate (ora protette in onChat, ma il rischio teorico di
  lettura sporca resta).
- **BarStack.staffSegments**: ogni 3 s per ogni staff ricalcola ticket, task prendibili e `rolesOf` per tutti gli online
  (rileggendo le chiavi di config). Ok con pochi player; con 100+ online conviene mettere in cache il conteggio staff online.
- **TicketDialog**: ESC disattivato e uscita solo dal pulsante disegnato / dal comando `/ticket linkannulla`; se il client
  non esegue il comando il player resta nel dialog (nessun'altra uscita). Non modificato (regola "si esce solo dai pulsanti").
- Popup comandi (`openCommands`) con voci senza immagine (SOSTITUISCI / INSERISCI E SCALA / ANNULLA, MODIFICA VIP, RANK):
  mostrano oggetti di ripiego finche' il pack non ha le grafiche (DA COLLEGARE).
- Doppio click sull'incudine (Tickets / UserProfilePowers, slot di invio): nessuna guardia `done`; in pratica il server
  scarta il secondo click dopo `closeInventory`, rischio basso.
