# STAFFBOARD: allineamento misurato (1.83.0 -> fix)

Per Sara. Misure sui PNG di `maniablock5` (scala GUI 3, coordinate = pixel dell'immagine 256x256). Lo sfondo
`staffboard.png` e' a posto: l'ho controllato riga per riga e coincide con STAFFBOARD_PACK.md (blocco righe nero x 54..175,
interno 55..174, cella numero 153..174, hatch nero x 14..49 / y 50..85, advance reale 186, dichiarato 179).

## Causa del disallineamento

Non era lo sfondo: erano gli **advance** dei glifi scritti dal plugin. Minecraft sposta il cursore di
`ultima colonna opaca + 2` (bitmap: larghezza reale del glifo + 1), NON di larghezza del PNG + 1. Il plugin dichiarava
17 per tutte le icone delle righe e 14 per tutte le icone delle celle, ma i PNG hanno la parte destra trasparente:
ogni glifo faceva scivolare a sinistra tutto quello disegnato dopo (celle, numeri, nomi) e, alla fine, anche il cursore
con cui `drawDimmed` mette popup e inventario pieno (quindi popup e inventario si spostavano a sinistra del totale).

Scivolamento prima del fix (px a sinistra, tutte le righe accese):

| elemento | pagina 1 | pagina 2 |
|---|---|---|
| icone celle (stella / clessidra / ticket) | -1 / -2 / 0 (poi icona riga 1 gia' a -3) | uguale |
| icona riga 1..5 | -3, -5, -5, -6, -8 | -3, -4, -4, -7, -7 |
| cella numero e nome riga 5 | -9 (il "1" di PLAYER ONLINE finiva sul bordo x 154) | -8 |
| popup + inventario pieno sotto un popup | **-9** | **-8** |

Dopo il fix tutti questi valori sono 0.

## Advance REALI (da usare nel plugin, gia' messi in StaffBoard.java)

Regola: advance = ultima colonna opaca + 2 (colonne da 0). Se cambiate un PNG, cambia l'advance: ditemelo.

| glifo (font) | file | ultima col. opaca | advance reale | prima (plugin) |
|---|---|---|---|---|
| U+E000 `staffboard_r1..r5` | riga_task | 13 | **15** | 17 |
| U+E001 | riga_ticket | 15 | **17** | 17 |
| U+E002 | riga_profili | 14 | **16** | 17 |
| U+E003 | riga_regolamento | 13 | **15** | 17 |
| U+E004 | riga_online | 14 | **16** | 17 |
| U+E005 | riga_staffprofile | 14 | **16** | 17 |
| U+E006 | riga_listastaff | 15 | **17** | 17 |
| U+E007 | riga_resoconto | 12 | **14** | 17 |
| U+E008 | riga_andamento | 15 | **17** | 17 |
| U+E009 | riga_sistema | 14 | **16** | 17 |
| U+E000 `staffboard_c1` | cella_stella | 11 | **13** | 14 |
| U+E000 `staffboard_c2` | cella_clessidra | 10 (col. 0 vuota) | **12** | 14 |
| U+E000 `staffboard_c3` | cella_ticket | 12 | **14** | 14 |
| U+E00A | esclamativo | 6 | 8 | 8 |
| U+E010 / E011 | cella_gialla / grigia | 21 | 23 | 23 |
| U+E012 | velo_riga | 119 | 121 | 121 |
| U+E020..E028 / E029 | cifre marroni / "9+" | 2 / 6 | 4 / 8 | 4 / 8 |
| U+E030..E03E | cifre bianche | 2 (`.` `:` 0) | 4 (`.` `:` 2) | 4 / 2 |
| `staffboard_x` U+E000 / E001 | badge / puntino | 8 / 4 | 10 / 6 | 10 / 6 |
| `minecraft:task` U+E182 | staffboard.png | 184 | 186 | 186 reale, 179 dichiarato |

Il glifo parte dal cursore: la colonna 0 del PNG e' alla x indicata (icone riga x 58, icone celle x 17), quindi i PNG
possono avere trasparente a sinistra (la clessidra ha la colonna 0 vuota: il disegno sta a x 18..27).

## Popup lista (`userprofile-26`, U+E119)

Uguale a TaskGui: x -15, advance reale 169 (opaco x 25..168), dichiarato 162. Griglia 7x3 = slot 10..16 / 19..25 / 28..34
(colonne 1..7, righe 1..3), item a x = 15 + 18c. Il "!" delle teste sanzionate: x = 15 + 18c + 9 (colonne 1..7), font
`staffboard_r1..r3`. Icona "nessuna voce" (cartella vuota) nello slot **22** (centro della griglia, x 87 / y 69), come TaskGui:
prima era nello slot 10 (in alto a sinistra).

## Barra del popup (testo)

Centro 95, larghezza max 64 px (`tiny3`). Testi usati dalla ricerca player:
`SIMILI A 'NICK'` (nick accorciato col punto se serve; il carattere `"` non esiste in tiny: uso `'`) e `NESSUN NICK` / `NESSUN ID`
(62 e 50 px). Niente da cambiare nel pack.

## Cosa serve a Sara

Niente di obbligatorio: i PNG e i font json sono giusti, il fix e' tutto nel plugin. Due cose utili:
1. se ridisegni un'icona delle righe / celle, rimandami l'ultima colonna opaca (o rifai la tabella sopra): l'advance dipende da quella;
2. in gioco (Lunar 1.21.8, scala 3) controllare: icone riga a x 58..73 dentro la cella 55..76, numero "1" di PLAYER ONLINE al centro
   della cella grigia (centro 163), stella/clessidra/ticket nelle celle 16..47, popup e inventario pieno allineati alla staffboard sotto.

Nota (solo osservazione, nessun problema visibile): il blocco righe parte a x 55 mentre lo slot di colonna 2 parte a x 51,
quindi i primi 4 px dell'area cliccabile di ogni riga sono fuori dalla cornice.

## Aggiornamento (PNG celle 14x14 di Sara)

Celle scheda: icona a x **16**, advance reali stella **15**, clessidra **13**, ticket **14**; valore centrato su **41** (max 16).
Nella tabella sopra le tre righe delle celle (13 / 12 / 14, x 17) sono superate da questi valori.
