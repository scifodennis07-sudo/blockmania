# Report ondata 3 - Marco3 (punti 1 e 7)
Non compilato (nessuna build locale): sintassi riletta. Nessun commit.

## Punto 1 - Nametags.java
- Tab: il nome ereditava il font pex_n dalla pillola (append sul componente della pillola). Ora il componente e' una radice
  vuota con pillola + spazio + nome, entrambi con `.font(minecraft:default)` esplicito (costante DEFAULT_FONT).
- Sopra la testa: `SpecialRanks.comp(top, false, false)` (font minecraft:pex, logo + nome grado) del grado piu' importante
  (`topRank`); spazio dopo col font default.
- Chat: stesso accorgimento (spazio e nome con font default).
## Punto 7 - cambio nick
- NUOVO `NickBans.java`: lista interna `nick-bans.yml` (data, vecchio/nuovo uuid e nick) + listener
  AsyncPlayerPreLoginEvent con messaggio chiaro; regole 30 giorni / altro player / ritorno in docs/NICKCHANGE.md.
- `NickChange.java`: dopo la migrazione chiama `NickBans.changed(...)`; `takenByName` non considera occupato un nick in ban
  (un altro player puo' prenderlo); nick-bans.yml in SKIP_FILES.
- `PlayerIds.java`: `load()` crea NickBans (si registra da sola: non ho toccato BlockMania.java).
- `config.yml`: sezione `nickchange.return-days: 30`.
## Note
- Il ritorno al vecchio nick dopo 30 giorni non riporta indietro i dati (restano sul nuovo account).
- Il "vecchio nick" di un altro player che prende un nick in ban si ricava dalla cache Bukkit (getOfflinePlayer): se assente, nessun ban nuovo.
