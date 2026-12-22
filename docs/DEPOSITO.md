# DEPOSITO (vault) - 1.96.0

Comando `/deposito` (alias `/deposit`, `/vault`), permesso `blockmania.vault` (default per tutti). `/deposito <1-9>` apre quel vault;
lo staff con `blockmania.vault.staff` puo' fare `/deposito <nick>` e `/deposito aggiungi <nick> <materiale> [quantita]` (anche da console: usa `deposit()`, serve a provare l'API) (o il pulsante DEPOSITO, slot 47 della pagina 2 del profilo player).

## Gradi (config.yml, sezione `deposito`)
`pages: 5` vault mostrati a tutti. `ranks`: player 0, vip 1, mvp 2, deluxe 3, elite 4, royal 5 (vale il massimo tra i gradi che si hanno).
Permessi `blockmania.vault.vip|mvp|deluxe|elite|royal`; il VIP assegnato con `/pex` (SpecialRanks, anche a tempo) vale come `blockmania.vault.vip`.
I permessi si leggono con `Player#hasPermission` (quindi da LuckPerms/Vault se ci sono, altrimenti dai permission node); per il player OFFLINE
(vista staff) si usa Vault (`Permission#playerHas`, via reflection) se c'e', altrimenti l'ultimo grado salvato (aggiornato a ogni accesso/uscita/apertura).
Le pagine oltre il grado si vedono con il lucchetto BLOCCATO; gli oggetti gia' dentro restano salvati e tornano se il grado torna.

## GUI
Una pagina = un vault da 36 slot veri (slot 9..44). Frecce SOTTO (slot 47 / 51, cicliche, sempre cliccabili anche sulle pagine bloccate), N/M nella barra.
Barra in alto: "SBLOCCATI n/5" (statico). Il tooltip della barra mostra gli slot usati al momento dell'apertura della pagina. Shift-click dall'inventario nel vault. Un solo deposito aperto per proprietario alla volta.

## Dati
`plugins/BlockMania/vaults.yml`: `players.<uuid>.{granted,pending,vaults.<n>.<slot>}`, ogni oggetto = `ItemStack#serializeAsBytes` in base64
(salvataggio asincrono ogni 10 s se cambia qualcosa + allo spegnimento, anche con vault aperti). Oggetti illeggibili (altra versione) restano nel file.

## API per le altre funzioni
```java
VaultManager v = plugin.getVault();
v.deposit(uuid, item);          // TUTTO o niente nei vault sbloccati (anche offline); true se messo; segna una consegna "pending"
v.canDeposit(uuid, item);
v.giveOrDeposit(player, item);  // inventario -> se pieno deposito (pending + avviso) -> se manca spazio a terra
```
Collegato: assegni delle ricompense (`Rewards.give`). Il player vede "consegne nuove" nell'info alla prima apertura (poi azzerate).
