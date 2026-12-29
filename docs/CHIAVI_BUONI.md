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

## Assegni (2.0.4: 7 tipi, slot machine solo coin / blockcoin)
Un tipo per risorsa (`ChequeRules.KINDS`): standardball, doubleball, ghostball, explosionball, coin, blockcoin, power (colpo potenziato). Item STICK con cmd proprio (3..9) e PDC `cheque`.
**L'assegno blockshell NON esiste** (tolto: cella del popup, tipo, config, logica).
Tasto destro:
- **coin / blockcoin**: numero a sorte tra `cheques.<tipo>.min` e `.max` (o valore fisso dell'assegno preso dal conto) = quantita' ricevuta; **slot machine dei numeri come TITLE al centro dello schermo**
  (ogni tick le cifre `&k` girano e si fermano da sinistra, `cheques.animation-ticks` = 40 -> 2 s, suoni `cheques.sounds.tick/win`). Niente chat / barra azione.
- **palle e colpo potenziato**: niente numero a sorte e niente slot machine, come l'originale "fullano": le palle si riempiono al massimo (`setAmmo = getAmmoMax`, messaggio `cheque-ammo`, suono `use`),
  il colpo potenziato da' un colpo pieno (`Power.giveCharge`, fino alla capienza, messaggio `cheque-power`). Se sei gia' al massimo l'assegno NON si consuma (messaggio `cheque-full`).
Staff: `/adminmania items cheque <tipo> [n] [nick] [valore]` (n anche > 64: stack, deposito), `/adminmania items dai <chiave|buono|assegno> <tipo> [n] [nick]`.

## DAI (popup profilo e `items dai`)
**DAI aggiunge sempre**: consegna n pezzi (long, scritto col tastierino) senza guardare il conto (il vecchio DAI ritirava dal conto e rispondeva "non ha X" se era a 0: era la causa del bug).
Inventario -> deposito (`VaultManager.deposit`); dove non c'e' posto (o oltre `assegni.max-consegna`, 4096) il resto va nel conto del player (`/assegni ritira`). Il controllo di saldo resta solo per togliere (`items conto ... -n`, `/assegni ritira`).
I popup chiavi / assegni / buoni hanno **-10 -1 [numero scrivibile] +1 +10** (2.0.4, come ogni popup con un numero; stessi disegni e stessi slot di `Pop.stepper()` nel pack; clic sul numero = si scrive la cifra, tetto 18 cifre = massimo del tastierino). I +/- ridisegnano soltanto, consegna solo DAI. Le celle tipo sono quelle del layout: assegni 7, chiavi 4, buoni 5.

## Pack
Texture `block/new_item/chiave_*.png`, `buono_coin.png`, `buono_vip.png` (chiavi = sprite del vecchio popup chiavi); popup `popup_comandi_{chiavi,assegni,buoni}_1x.png` generati da `tools/popup_griglia.py`
(griglia 18 px, `verifica_slot_popup.py` OK); `GnCmdLayout.java` / `GnGlyphs.java` generati.
