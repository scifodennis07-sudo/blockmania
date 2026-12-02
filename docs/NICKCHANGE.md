# CAMBIO NICK (NickChange.java)

Solo admin in su (AdminCommand.level >= admin; il sospeso vale 0). Chiamata: `NickChange.begin(plugin, admin, targetUuid, reopen)`
oppure `begin(plugin, admin, targetUuid, Consumer<UUID> reopen, Consumer<GuiTitle> sfondoScurito)` (la riapertura riceve
l'UUID attuale: con account diverso e' il NUOVO).

Flusso: incudine "scrivi il nuovo nick" -> controlli -> popup di conferma -> migrazione -> riapertura.

## Controlli
- formato: 3-16 caratteri tra lettere, numeri e _; diverso dal nick attuale.
- nick occupato: player online, player offline che ha giocato (Bukkit.getOfflinePlayers), account noto a player-ids.yml
  o con un file in playerdata del mondo.
- l'UUID del nuovo nick si cerca (asincrono) col profilo Mojang; in offline-mode si usa l'UUID offline. Se non si trova: rifiuto.

## Due casi
1. Stesso account (stesso UUID, es. rinomina Mojang): si aggiornano solo i nomi scritti come testo.
2. Account diverso (nuovo UUID): i dati del vecchio account passano al nuovo. Se il vecchio e' online viene espulso.

## Cosa viene migrato (account diverso)
- id utente u-xxxxx e id staffer s-xxxxx: restano gli stessi numeri, ora legati al nuovo UUID (PlayerIds.replaceUuid).
- file del mondo: playerdata/<uuid>.dat (inventario, PDC: coin, palle, sparapalle, miniere, potenziamenti, stamina...),
  stats/<uuid>.json, advancements/<uuid>.json. Il vecchio file resta come `.nickchange` (copia di sicurezza).
- tutti i .yml nella cartella del plugin (sottocartelle comprese, config.yml escluso): ogni UUID vecchio diventa il nuovo
  (anche nei nomi dei file, es. ticket-inv/<uuid>.yml). Quindi: tickets, roles (grado staff), special-ranks, founders,
  staff-tasks, staff-career, staff-discipline, sanctions, rules/staff-rules e le loro cronologie (hit, modifiche),
  movements, counters, offline-queue, pending-resets, adminmania-data, annunci staffboard, tutorial-data, mines/ ecc.

## Cosa viene aggiornato (anche con lo stesso UUID)
- i nomi scritti come testo, quando sono un valore o una chiave intera di YAML (`ownerName: Pippo`, `byName: Pippo`,
  `- Pippo`, `Pippo:`): nome nei ticket, autori dei messaggi, task, cronologie, regole hit (targetName/byName), sparapalle
  e altri elenchi. Le frasi scritte (testo dei messaggi, righe del log) NON si toccano: sono storia.
- config.yml `founders:` (se il vecchio nick e' in lista): sostituito e salvato.

## Dopo la scrittura
Ogni sistema salva prima (save) e rilegge dopo (load) via riflessione: Tickets, StaffRoles (+founders), SpecialRanks,
StaffStats, StaffDiscipline, StaffTasks, SanctionManager, Rules (player e staff), MovementLog, OfflinePdc; e i file in
memoria di AdminCommand (adminmania-data) e PlayerCounters (counters). Un sistema che non si rilegge finisce nel log del
server come avviso e conviene un riavvio (altrimenti il suo prossimo salvataggio rimetterebbe il vecchio).

## Cronologia
- `nick-changes.yml`: chi (by/byName), da (from), a (to), quando (time), oldUuid, newUuid, userId, file e modifiche.
  Lettura: `NickChange.history(plugin, uuid)` (vecchio o nuovo UUID), `Entry.when()` = dd/MM/yyyy HH:mm.
- riga in `adminmania.log` (AdminCommand.record).

## Non coperto
- Permessi LuckPerms/PEX esterni legati al vecchio account; whitelist, ban e op di Minecraft.
- UUID dentro l'NBT binario di oggetti (es. proprietario salvato nel PDC di un oggetto): il file player si copia cosi' com'e'.
- Nomi dentro frasi libere (messaggi, righe di adminmania.log): restano come scritti.
- Mondi diversi dal primo (playerdata di altri mondi se separati) e dati di altri plugin.

## Ban "per cambio nick" (NickBans.java, nick-bans.yml)
Dopo ogni cambio nick (account diverso o stesso account) il VECCHIO nick va in una lista interna del plugin
(`nick-bans.yml`: nick, data/ora del cambio, vecchio uuid, nuovo nick, nuovo uuid). NON e' un ban di Bukkit
(niente /pardon, niente banned-players.json). Si registra da sola (PlayerIds.load -> NickBans.of) e controlla il login in
`AsyncPlayerPreLoginEvent`; un errore nel controllo non blocca mai il login.

1. Il vecchio account prova a entrare col vecchio nick PRIMA di 30 giorni: rifiutato con messaggio chiaro (nick, data del
   cambio, nuovo nick, data da cui puo' tornare e giorni mancanti).
2. DOPO 30 giorni: entra. Il vecchio nick si sbanna e il nuovo nick va in ban per cambio nick (stessa regola, data di adesso).
   I dati restano sul nuovo account (il ritorno non migra indietro i file: serve un nuovo cambio nick da admin).
3. Un ALTRO player (uuid diverso dal vecchio) che entra con un nick in ban per cambio nick: puo' farlo. Il ban su quel nick
   cade e passa al nuovo possessore: il suo ultimo nick noto (cache del server) va in ban per cambio nick; se e'
   un account mai visto non c'e' un vecchio nick e nessun ban nuovo.
4. Cambio nick da admin verso un nick in ban per cambio nick: consentito (non conta come "occupato"); il ban cade e il
   vecchio nick del player entra in ban. L'admin non e' soggetto ai 30 giorni.
- Config: `nickchange.return-days` (default 30).
- `nick-bans.yml` e' escluso dalla riscrittura degli UUID del cambio nick (SKIP_FILES): i suoi uuid sono storia.
- API: `NickBans.of(plugin).get(nick) / isBanned(nick) / ban(...) / unban(nick)`.
