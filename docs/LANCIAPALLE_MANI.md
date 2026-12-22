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
