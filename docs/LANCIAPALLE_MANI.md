# Lanciapalle con le due mani: cosa cambierebbe nel plugin (proposta, NON cablata)

Pack: `maniablock5`, branch `lanciapalle-mani`, `docs/proposte/lanciapalle_mani/LEGGIMI.md` (anteprime, modelli, voci stick.json).

Trovato: shift = `LauncherListener.onSneak` -> `setAim` -> `BlockMania.applyModel` (custom_model_data 1 -> 2). `LauncherFpv` gia' gestisce pose, rinculo a frame, zoom mira, colori skin (`LauncherSkin`).

Da fare per cablare (minimo, 1 file: `LauncherFpv.java` + config):
1. `N_POSES = 9`, `POSE_NAMES` + "Mani"; cmd = 5000 + 9*100 + codice: base 5900, mira 5901, rinculo 5910-15, mira+rinculo 5920-25.
2. Posa 9: niente transizioni di mira (`C_AIMIN/C_AIMOUT` in `onSneak`) ne' ricarica/equipaggia.
3. `onFire`: dopo `start(...)` impulso di zoom: modificatore transitorio `fpv_zoom_fire` su `movement_speed` (-0.12 hip, -0.08 in mira, 3 tick, `runTaskLater`, ri-armato a ogni colpo, rimosso in `clearZoom`, compensa `sneaking_speed` come `updateZoom`).
4. Opzionale (default off): scossa camera `player.setRotation(yaw, pitch -0.35)` poi `+0.35` dopo 2 tick.
5. Config: `lanciapalle-fpv.fire-zoom {enabled, hip, aim, ticks}`, `lanciapalle-fpv.camera-kick {enabled, degrees}`.
Nessun codice e' stato modificato.

## Stato: CABLATO in 1.94.0 (ramo `lanciapalle-cablato`)
Posa 9 = mani, di default (`lanciapalle-fpv.enabled: true`, `pose: 9`). Shift = cmd 5900 -> 5901 secco; sparo = 6 tick di rinculo (5910-15 / 5920-25) + mini zoom 3 tick (`fire-zoom`) + scossa camera opzionale (`camera-kick`, spenta). Niente ricarica/equipaggia/transizioni per questa posa. `/bm lanciapalle pose off` = modello originale per chi lo vuole.

## Skin reale (1.99.10, ramo `mani-skin`)
Le due mani non sono piu' scatole tinte ma i VERI bracci della skin del giocatore (classic o slim, con manica). Tecnica (come
`bradleyq/stable_player_display`, CC0): special model `minecraft:player_head` nel modello del lanciapalle (composite: arma + braccio
destro + braccio sinistro), il display trasforma il cubo-testa in un braccio 4x12x4 (o 3x12x4) e lo shader `entity.vsh` del pack
sposta le UV dalla regione testa alla regione braccio della stessa skin. Il plugin mette sul lanciapalle il componente `profile`
del giocatore (skin firmata) + `custom_model_data` flag 0 = true (+ stringa "slim"). Config: `lanciapalle-mani.skin-reale` (default true),
per giocatore `/bm lanciapalle skin on|off|auto`, prova `/bm lanciapalle skintest <n> [slim]|off`. Fallback: flag false = mani tinte.
