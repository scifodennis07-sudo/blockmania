# Bot Discord per l'assistenza vocale

Il bot vive dentro il plugin (libreria JDA inclusa nel jar). Gestisce la coda nella vocale "Attesa assistenza",
il pannello con i bottoni, le stanze private `assistenza-<nick>`, le schede in "storico-assistenze" e il voto
(1-5 stelle) che il player da' a chi ha chiuso.

## Come attivarlo

1. Sul Discord Developer Portal, nella pagina del bot, attiva **Server Members Intent** (e' un intent "privilegiato":
   senza non vede i ruoli dei membri e il bot non parte).
2. Il bot deve essere nel server (lo e' gia' se hai usato `discord/setup.js`). Nel server serve che il suo ruolo:
   - stia **sopra** i ruoli "In attesa" e dei player (altrimenti non puo' dare il ruolo ne' cambiare i soprannomi);
   - abbia i permessi: Vedere i canali, Gestire i canali, Gestire i ruoli, Spostare i membri, Gestire i soprannomi,
     Inviare messaggi, Incorporare link, Leggere la cronologia messaggi. (Con "Amministratore" funziona tutto.)
3. Sul server Minecraft apri `plugins/BlockMania/discord.yml` (si crea al primo avvio), scrivi il token tra le
   virgolette e metti `enabled: true`:
   ```yaml
   enabled: true
   token: "IL_TUO_TOKEN"
   ```
   Il token e' segreto: non incollarlo in chat, non committarlo, e il plugin non lo scrive mai nei log.
4. Riavvia il server. Nel log compare `Discord: bot collegato (...)`.

Se `enabled: false` o il token e' vuoto il bot non parte e non da' nessun errore. Canali e ruoli si trovano **per nome**
(vedi `discord.yml`: `canali.*` e `ruoli.*`), non ci sono ID da configurare.

### Nel server (una volta sola)

La vocale "Attesa assistenza" deve avere **Parla negato** a @everyone: e' il permesso del canale a mutare chi
aspetta, il bot non muta nessuno. Staff e ruolo Assistenza devono poter parlare.

## Come funziona

**Attesa.** Chi entra in "Attesa assistenza" (senza ruolo staff/Assistenza) finisce in coda: il bot ne segna l'ora
di ingresso, gli da' il ruolo "In attesa" e ogni 60 secondi aggiorna il soprannome con il timer, per esempio
`Mario [4:12]` (massimo 32 caratteri: si accorcia il nome, non il timer). Quando esce o viene preso il soprannome
torna quello di prima. Per admin e proprietario Discord non permette di cambiare soprannome: il bot lo segnala una
volta nel log e va avanti senza.

**Voto obbligatorio.** Se il player entra in attesa senza aver votato l'ultima assistenza, il bot lo disconnette e
gli manda un DM con i bottoni 1-5. Se il DM e' chiuso, scrive un messaggio con i bottoni nel pannello (sparisce dopo
5 minuti). Non rientra in coda finche' non vota (si puo' disattivare con `voto-obbligatorio: false`).

**Pannello** (`pannello-assistenza`). Un solo messaggio fisso, "Coda assistenza (N)", che il bot modifica ogni
15 secondi (al riavvio ritrova il suo messaggio, non ne crea un altro). Per ogni player: posizione, nome, ora di
ingresso, attesa. Bottoni, solo per staff/Assistenza:
- **Passa al prossimo**: prende chi aspetta da piu' tempo, crea `assistenza-<nick>` nella categoria
  "STANZE ASSISTENZA" (visibile solo a player, responsabile e taggati), sposta dentro player e staffer, toglie
  "In attesa" e ripristina il soprannome. Se lo staffer non e' in vocale gli viene detto di entrare nella stanza.
- **Tagga staff**, **Passa a un collega**, **Chiudi**: agiscono sulla tua assistenza aperta (se ne hai piu' di una,
  sull'ultima; i bottoni della scheda agiscono su quella scheda).

**Scheda** (`storico-assistenze`). Per ogni assistenza un embed che il bot aggiorna ogni 15 secondi: player,
reparto e motivo (all'inizio "da indicare": bottone **Reparto e motivo**), responsabile, ora di ingresso in attesa,
inizio, attesa, durata, voto e lo **storico** con una riga per azione, per esempio:
```
14:09:05 Andrew ha taggato Denny (dopo 2:43)
14:09:45 Denny e' entrato (risposto in 0:40)
14:14:30 Andrew ha passato a Giulia (dopo 8:08)
14:16:27 Giulia ha chiuso (durata totale 10:05)
```
Il "dopo" e' il tempo dall'inizio dell'assistenza; "risposto in" e' dal momento del tag.

**Ruoli nell'assistenza.**
- Il **responsabile** e' l'unico che puo' premere Chiudi, Passa a un collega, Tagga staff e Reparto e motivo. Chi non lo e'
  riceve (solo lui lo vede) "Non hai questa assistenza."
- Chi e' **taggato** aiuta: ha accesso alla stanza, riceve una menzione nella scheda, ma non puo' chiudere e non riceve
  stelle. Quando entra nella stanza il bot scrive "e' entrato (risposto in m:ss)".
- Con **Passa a un collega** il nuovo responsabile e' l'unico a poter chiudere e a ricevere le stelle; chi ha passato
  resta nella stanza come aiuto. Lo storico conserva chi l'ha iniziata, chi ha collaborato e a chi e' passata.

**Chiusura.** Il player viene disconnesso dalla stanza, la stanza si cancella quando e' vuota (o dopo 60 secondi,
`elimina-stanza-dopo-secondi`), la scheda riporta la durata totale e al player arriva un DM "Come e' andata
l'assistenza?" con durata, nome del responsabile e bottoni 1-5 (poi un bottone facoltativo per un commento). Il voto va
a chi ha chiuso, una sola volta. Se il DM e' chiuso lo scrive nello storico e il player resta con il voto in sospeso
fino al rientro.

## Provarlo senza persone

Serve solo uno staffer vero su Discord. Da console (o con il permesso `blockmania.admin`):

```
/bm discord test Mario     mette in coda un player finto "Mario" (nessuna voce)
/bm discord status         quanti in coda, assistenze aperte, voti in sospeso
```

Poi su Discord, nel pannello: **Passa al prossimo** (crea la stanza e la scheda; il player finto non viene spostato),
**Tagga staff** (serve un secondo staffer per vedere "e' entrato"), **Passa a un collega**, **Chiudi**. Dopo la chiusura
il player finto vota da solo dopo 5 secondi (voto casuale da 3 a 5, segnato "voto simulato").

## Dati e collegamento con il plugin

- `plugins/BlockMania/discord-data.yml`: coda, assistenze aperte, voti in sospeso, storico e valutazioni. Si ricarica
  all'avvio e si scrive in modo asincrono (e una volta allo spegnimento).
- API interna: `plugin.getDiscordBot()` (classe `it.blockmania.discord.DiscordBot`) con `isReady()`, `valutazioni()`,
  `mediaStelle(nome)`, `numeroValutazioni(nome)` e `onAssistenzaVotata(String staffNick, int stelle)`.
- Le stelle dell'assistenza vocale **non** sono ancora sommate a quelle dei ticket in `StaffStats`: le stelle dei ticket
  sono per UUID Minecraft e non c'e' ancora un collegamento nick Discord -> account Minecraft (il bot usa il nome
  visualizzato su Discord). Il punto di aggancio e' `onAssistenzaVotata`, con un TODO.

## Limiti noti

- I menu di scelta dello staffer mostrano al massimo 25 persone (limite Discord), in ordine alfabetico.
- Il bot lavora su un solo server (quello indicato in `server`, oppure il primo).
- Non e' stato possibile compilare in locale: la prima build su GitHub Actions e' la verifica.
