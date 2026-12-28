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

## Assegni (1.99.2: PER TIPO, slot machine dei numeri)
Un tipo per risorsa (`Rewards.CHEQUES`): standardball, doubleball, ghostball, explosionball, coin, blockcoin, power (colpo potenziato), blockshell. Item STICK con cmd proprio (3..10) e PDC `cheque`.
Tasto destro (TUTTI): esce un numero a sorte tra `cheques.<tipo>.min` e `.max`, che e' la quantita' ricevuta; in chat parte la **slot machine dei numeri** (barra azione ogni 2 tick, le cifre girano e si fermano da sinistra,
`cheques.animation-ticks` = 40 -> 2 s, suono `cheques.sounds.tick/win`, riga finale in chat). Palle e blockshell: si arriva al massimo; se sei gia' al massimo l'assegno NON si consuma.
La slot machine (cifre `&k` che si fermano una alla volta) esisteva gia' per coin/blockcoin con i Title (1.80): riusata, spostata in chat e estesa a tutti i tipi. coin 20..80 e blockcoin 10..50 erano gia' decisi;
gli altri intervalli (palle 5..20, power 1..3, blockshell 1..5) sono DEFAULT DA CONFERMARE. Coin / blockcoin presi dal conto restano a valore fisso (`valore`, PDC `chequevalue`) come in 1.98.3.
Staff: `/adminmania items cheque <tipo> [n] [nick] [valore]` (n anche > 64: stack, deposito), `/adminmania items dai <chiave|buono|assegno> <tipo> [n] [nick]`.

## DAI (popup profilo e `items dai`)
**DAI aggiunge sempre**: consegna n pezzi (long, scritto col tastierino) senza guardare il conto (il vecchio DAI ritirava dal conto e rispondeva "non ha X" se era a 0: era la causa del bug).
Inventario -> deposito (`VaultManager.deposit`); dove non c'e' posto (o oltre `assegni.max-consegna`, 4096) il resto va nel conto del player (`/assegni ritira`). Il controllo di saldo resta solo per togliere (`items conto ... -n`, `/assegni ritira`).
Il popup assegni NON ha piu' azioni su -10 -1 +1 +10 (la quantita' si scrive nel campo numero, qualsiasi numero long). La grafica delle 4 celle e' ancora nel PNG: va tolta da chi sistema i popup (fix-pulsanti-comandi). Le celle tipo sono quelle presenti nel layout (oggi 7): quando compare item7 la blockshell appare da sola; fino ad allora solo da comando.

## Pack
Texture `block/new_item/chiave_*.png`, `buono_coin.png`, `buono_vip.png` (chiavi = sprite del vecchio popup chiavi); popup `popup_comandi_{chiavi,assegni,buoni}_1x.png` generati da `tools/popup_griglia.py`
(griglia 18 px, `verifica_slot_popup.py` OK); `GnCmdLayout.java` / `GnGlyphs.java` generati.
