# GLOBAL SEARCH (fase 1)

Comando staff: `/gsearch` (alias `/gs`, `/globalsearch`), permesso `blockmania.globalsearch` (o grado mod in su).
`/gsearch` menu | `cerca` (oggetto in mano) | `codice <CODICE>` | `duplicati` | `classifica` | `sequestri` | `scansiona`.

## Come funziona
- Ogni pezzo di lanciapalle, chiave, buono e assegno CONSEGNATO dal plugin riceve un codice `BM-XXXXXXXX` (PDC `blockmania:gs_code`, invisibile) e una riga nel registro.
  Punti agganciati: ChiaviBuoni.deliverPart (conto), ItemsGui.give, BlockManiaCommand.give (/bm get, /bm cheque), UpgradeManager.refreshLaunchers (tiene il codice).
  Usi registrati: chiave aperta, buono incassato, assegno usato. Drop / raccolta di un oggetto con codice finiscono nella storia.
- Oggetti senza codice trovati in giro (precedenti all'aggiornamento) ricevono il codice alla prima scansione (solo pezzi singoli).
- Gli oggetti con codice NON si impilano (ogni pezzo e' diverso). Consegne di piu' di `globalsearch.max-pezzi-per-consegna` (16) pezzi restano senza codice.
  Interruttori: `globalsearch.attivo`, `globalsearch.tracciati.<lanciapalle|chiave|buono|assegno>` (true/false).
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

## Limiti noti
- "DUPLICATO" nel nome + pallino rosso SOLO per lo staff: nelle GUI staff c'e' (nome con etichetta, lore "Duplicato N volte: questa e' la copia numero N").
  Sull'oggetto vero in mano al player NON si puo' con la sola API Paper (il nome e' uguale per tutti i client): servirebbe riscrivere i pacchetti
  inventario per viewer (PacketEvents/ProtocolLib o netty+NMS). Non fatto: vedi report.
- Il pallino/etichetta rossa "pillola" e' proposta grafica non collegata (pack: docs/proposte/globalsearch).
- Trade tra player: non esiste un sistema di scambio nel plugin; si vede come "SCAMBIO" (oggetto passato da un player a un altro tra due scansioni) o BUTTATO/RACCOLTO.
- Acquisti negozio: gli oggetti con codice non sono venduti dallo ShopManager (vende blocchi/munizioni): nessun aggancio.
