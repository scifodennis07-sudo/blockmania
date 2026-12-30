# GLOBAL SEARCH (fase 1 + 2.3: vista staff, copia in creativa, tutti gli oggetti)

Comando staff: `/gsearch` (alias `/gs`, `/globalsearch`), permesso `blockmania.globalsearch` (o grado mod in su).
`/gsearch` menu | `cerca` (oggetto in mano) | `codice <CODICE>` | `duplicati` | `classifica` | `sequestri` | `scansiona`.

## Come funziona
- Ogni pezzo di lanciapalle, chiave, buono e assegno CONSEGNATO dal plugin riceve un codice `BM-XXXXXXXX` (PDC `blockmania:gs_code`, invisibile) e una riga nel registro.
  Punti agganciati: ChiaviBuoni.deliverPart (conto), ItemsGui.give, BlockManiaCommand.give (/bm get, /bm cheque), UpgradeManager.refreshLaunchers (tiene il codice).
  Usi registrati: chiave aperta, buono incassato, assegno usato. Drop / raccolta di un oggetto con codice finiscono nella storia.
- Oggetti senza codice trovati in giro (precedenti all'aggiornamento) ricevono il codice alla prima scansione (solo pezzi singoli).
- Gli oggetti con codice NON si impilano (ogni pezzo e' diverso). Consegne di piu' di `globalsearch.max-pezzi-per-consegna` (16) pezzi restano senza codice.
  Interruttori: `globalsearch.attivo`, `globalsearch.tracciati.<tipo>` (true/false), `globalsearch.packet-view` (vista staff sui pacchetti).
- Scansione ogni `globalsearch.scansione-secondi` (45): inventario/armatura/seconda mano/cursore/enderchest dei player ONLINE, deposito di tutti,
  contenitori nei chunk caricati (anche shulker dentro), oggetti a terra, cornici, armor stand, minecart/barche con inventario.
  NON vede: inventari dei player offline, chunk non caricati.
- Duplicato = stesso codice visto 2+ volte nella stessa scansione, oppure codice gia' USATO/ELIMINATO/SEQUESTRATO che ricompare.
  L'originale e' la copia nel posto registrato; le altre ricevono `gs_dup` = numero di copia (PDC). Scelta dell'originale = migliore stima.
- Nuovo duplicato: messaggio cliccabile allo staff online + annuncio "Global Search" nella STAFFBOARD (ANNUNCI STAFF, con il pallino novita').
- Azioni sul risultato: click sinistro = SEQUESTRA, destro = ELIMINA, entrambe con popup di conferma sopra il popup. Il sequestrato si ripristina da "oggetti tolti".

## Dati (plugins/BlockMania/globalsearch/)
items.tsv, eventi.tsv, duplicati.tsv, sequestri.tsv + SCHEMA_SQL.txt (tabelle gs_items, gs_eventi, gs_duplicati, gs_sequestri).
Testi: `globalsearch.testi.<chiave>` nel config sovrascrive i default italiani (elenco in GlobalSearch.LANG).

## Novita' 2.3.0 (agente H)

### Nome / codice / pallino VISIBILI SOLO ALLO STAFF sull'oggetto vero (PacketEvents)
- Libreria PacketEvents 2.9.5 DENTRO il jar (shade, package spostato in `it.blockmania.libs.pe.*`, adventure NON inclusa: la usa quella di Paper).
  Licenza della libreria: GPL-3.0 (va bene per un server privato; se il plugin venisse distribuito serve rivedere la licenza).
- Per i soli staff (permesso `blockmania.globalsearch` o grado mod+) il plugin riscrive i pacchetti: contenuto inventario/finestre (WindowItems), singolo slot (SetSlot),
  cursore (SetCursorItem), oggetti a terra e cornici (EntityMetadata). L'oggetto vero sul server NON cambia. I player normali ricevono i pacchetti identici.
  - Ogni oggetto con codice: riga di lore `Codice: BM-XXXXXXXX` (in fondo).
  - Se e' un duplicato: pillola rossa "DUPLICATO" davanti al nome (glifo del font `blockmania:gsview` del pack), riga `Duplicato N volte: questa e' la copia numero N`,
    pallino rosso con "!" sull'icona (flag 15 di `custom_model_data` -> overlay del pack su stick, feather, glass_pane).
  - Il pallino c'e' solo dove il pack e' stato avvolto (stick = chiavi, buoni, assegni, bacchetta, lanciapalle; feather = macchinette; glass_pane). Per altri materiali compaiono
    pillola e lore ma non il pallino (vedi docs del pack `GLOBAL_SEARCH_VISTA.md`).
- In creativa il client rimanda al server l'oggetto come lo vede (con le righe aggiunte): l'oggetto riscritto porta un marchio `bm_gsv` in custom_data e il pacchetto
  SET_CREATIVE_SLOT in ingresso viene riportato com'era PRIMA che il server lo legga. Cosi' i segni dello staff non finiscono mai nell'oggetto vero.
- Sicurezza: config `globalsearch.packet-view: true|false` (default true). Se la libreria non parte il plugin si avvia lo stesso (avviso nel log, resta tutto il resto).
  Errori nella riscrittura di un pacchetto: il pacchetto passa com'e' (scritti solo i primi 3 nel log).
- `/gsearch vista`: ogni staff accende/spegne la propria vista (in memoria, alla riconnessione e' di nuovo accesa).
- Config opzionale: `globalsearch.vista.pillola` (false = etichetta di testo `globalsearch.etichetta-duplicato` invece del glifo, per client senza il pack nuovo), `globalsearch.vista.pallino`.

### Copia con la rotellina in creativa
- `InventoryClickEvent` con azione CLONE_STACK (clic centrale in creativa) e `InventoryCreativeEvent` (oggetto messo/buttato dalla creativa): l'evento e' intercettabile.
- Rotellina su un oggetto con codice: l'evento si annulla e al cursore va UN solo pezzo (mai 64 con lo stesso codice), gia' marcato duplicato con numero copia nuovo.
- Creativa con pila di piu' pezzi o stesso pezzo gia' presente in un altro slot: diventa un pezzo solo marcato duplicato.
- Subito: storia `COPIA_CREATIVA` ("Copiato in creativa da X"), copia tra i duplicati attivi, messaggio cliccabile a tutto lo staff online e annuncio nella staffboard. Poi scansione al tick dopo.
- Oggetti del plugin senza codice copiati in creativa: l'originale riceve il codice al momento, la copia e' un duplicato.
- `/gsearch cerca` con un oggetto del plugin senza codice (pezzo singolo): gli da' il codice e lo cerca.

### Tutti gli oggetti del plugin
Tipi (`globalsearch.tracciati.<tipo>`, true/false): lanciapalle, chiave, buono, assegno (fase 1) + bacchetta (blockwand), macchinetta (piuma dei negozi, anche quando si ritira), oggetto (qualsiasi oggetto con
modello CMD / item model dato da ItemsGui o `/bm get`), blocco (note block), munizione.
- Default: TUTTI attivi tranne `blocco` e `munizione`: sono pile di consumabili (si piazzano, si lanciano, si impilano a 64): un codice per pezzo li renderebbe non impilabili e
  il registro crescerebbe senza senso. Si accendono mettendo `globalsearch.tracciati.blocco: true` (o `munizione`). Restano valide le consegne di piu' di `max-pezzi-per-consegna` (16) pezzi senza codice.
- Punti agganciati: ChiaviBuoni.deliverPart, ItemsGui.give, BlockManiaCommand.give (`/bm get`, cheque, bacchetta, macchinetta, ecc.), ShopManager.removeShop (macchinetta ritirata), UpgradeManager (lanciapalle rifatto tiene il codice).
- Non agganciato: ricompense che danno oggetti in altro modo (nessuna trovata nel codice oltre ai punti sopra), acquisti negozio (vende solo blocchi/munizioni), piazzare una macchinetta (l'oggetto sparisce: il registro resta con l'ultima posizione).

## Limiti noti
- La parte pacchetti si prova solo con un vero client staff: vedi report agente H.
- Trade tra player: non esiste un sistema di scambio nel plugin; si vede come "SCAMBIO" (oggetto passato da un player a un altro tra due scansioni) o BUTTATO/RACCOLTO.
- Acquisti negozio: gli oggetti con codice non sono venduti dallo ShopManager (vende blocchi/munizioni): nessun aggancio.
