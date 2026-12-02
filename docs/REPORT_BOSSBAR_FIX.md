# Report fix bossbar staff (Andrea2)

## Causa (certa)
Nel font `minecraft:bossbar` (usato da `bossbar.font`) i 6 provider bitmap `staff_*` erano dopo
`{"type":"reference","id":"minecraft:include/unifont"}`. In un font vince il PRIMO provider che definisce
il carattere: U+3CA0..3CA5 sono CJK e unifont li ha, quindi veniva disegnato il glifo unifont al posto
dell'icona (le icone vecchie, es. 58.png, stanno prima del reference e funzionano). In `default.json` non c'e'
reference (i provider del pack precedono quelli vanilla), quindi li' era gia' ok. PNG (16x16 RGBA, height 12,
ascent 6.5 nel bossbar) e codice Java non c'entrano; nessuna conversione legacy altera i char (iconMarks li
sostituisce dopo, e FontMetrics usa iconWidths).

## File toccati
- `maniablock5/assets/minecraft/font/bossbar.json`: i 6 provider staff_* spostati PRIMA del reference unifont.
- `blockmania/src/main/java/it/blockmania/Background.java` (reload): fallback hardcoded dei 6 char/larghezze
  (13,13,12,12,12,12) se `background.icons` del config persistente (Falix) non ha le chiavi staff_*.

## Da ridistribuire
Solo il resource pack (bossbar.json cambiato); nessun nuovo glifo. Plugin: rebuild per il fallback.
Non creato il font `staffbar`: la causa e' certa, non serve. Layout/larghezze invariati.
Nota: non verificato in gioco; se dopo il nuovo pack persiste, controllare `bossbar.font` sul server.
