# CHIAVI, BUONI, ASSEGNI (1.98.3) - profilo pagina 2 (slot 48, 52, 53)

Sono **item veri** (STICK + custom_model_data, usati col tasto destro) piu' un **conto** per player (quanti ne possiede, anche offline).
Nessun testo "in arrivo". Il profilo utente e' dello staff: il popup lavora sul conto del player aperto.

## Flusso
1. Staff aggiunge al conto: `/adminmania items conto <chiave|buono|assegno> <tipo> [n] [nick]` (n negativo = toglie). Permesso come `items cheque`.
2. Il conto diventa ITEM: popup del profilo (celle con l'oggetto, numero -10 -1 [n] +1 +10, **DAI**) oppure il player con
   `/chiavi`, `/buoni`, `/assegni` (`ritira <tipo> [n|tutte]`). Consegna: inventario -> se pieno **DEPOSITO** (`VaultManager.giveOrDeposit`),
   offline solo deposito (`VaultManager.deposit`); se manca spazio il resto resta nel conto. Max 256 pezzi per clic.
3. Uso col tasto destro (consuma 1).

## Dati (`plugins/BlockMania/chiavi.yml`)
`players.<uuid>.{chiavi,buoni,assegni}.<tipo>: n` e `buoni-emessi.<id>: {tipo, owner, creato, usato, usato-da, usato-il}` (salvataggio ogni 10 s se cambia, e allo spegnimento).

## Chiavi (config `chiavi`)
Tipi COMUNE / RARA / EPICA / MITICA (cmd 6100..6103). **Premio PLACEHOLDER** in `chiavi.<tipo>.premio`: `coin`, `blockcoin`, `vip-giorni`,
`comandi` (console, `%player%`), `messaggio`. Effetto (suono + particella) in `chiavi.effetto` e `chiavi.<tipo>.effetto`. Il forziere/premio vero si decide dopo: basta cambiare `premio`.

## Buoni (config `buoni.tipi`, max 5 = celle del popup)
Premio come le chiavi (coin / blockcoin / vip-giorni / comandi). Ogni buono ha un **ID univoco** nel PDC (`buono_id`) registrato in `buoni-emessi`:
all'uso si segna "usato" PRIMA di pagare; un item copiato / gia' incassato viene ritirato senza premio (log di avviso). VIP a tempo: si somma al VIP attivo (VIP per sempre non cambia).

## Assegni
Sono quelli di `Rewards` (`cheques.*`, 7 tipi, stesso item e stessa logica d'uso). Novita': coin / blockcoin con **valore fisso** (PDC `chequevalue`, lore "valore: N"):
`cheques.coin.valore` / `cheques.blockcoin.valore` per quelli presi dal conto (0 = a sorte min..max come prima), oppure `/adminmania items cheque coin 1 <nick> 250` (5o argomento = valore, consegnato subito).

## Pack
Texture `block/new_item/chiave_*.png`, `buono_coin.png`, `buono_vip.png` (chiavi = sprite del vecchio popup chiavi); popup `popup_comandi_{chiavi,assegni,buoni}_1x.png` generati da `tools/popup_griglia.py`
(griglia 18 px, `verifica_slot_popup.py` OK); `GnCmdLayout.java` / `GnGlyphs.java` generati.
