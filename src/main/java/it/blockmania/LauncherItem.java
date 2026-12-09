package it.blockmania;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;

import java.util.List;
import java.util.Locale;

/**
 * Un oggetto lanciapalle definito nel config.
 * animModelData / animAimModelData / recoilTicks: modelli con animazione di rinculo (opzionali;
 * se mancano resta il modello normale di sempre).
 */
public record LauncherItem(
        String id,
        Material material,
        String name,
        List<String> lore,
        Integer customModelData,
        Integer aimModelData,
        double speed,
        double cooldownSeconds,
        String ammoType,
        Integer animModelData,
        Integer animAimModelData,
        int recoilTicks) {

    /** Costruttore "vecchio": nessuna animazione. */
    public LauncherItem(String id, Material material, String name, List<String> lore, Integer customModelData,
                        Integer aimModelData, double speed, double cooldownSeconds, String ammoType) {
        this(id, material, name, lore, customModelData, aimModelData, speed, cooldownSeconds, ammoType,
                null, null, 0);
    }

    /** True se il rinculo e' attivo (c'e' il modello animato e la durata e' > 0). */
    public boolean animated() {
        return animModelData != null && recoilTicks > 0 && cooldownGroup() != null;
    }

    /** Il custom_model_data da dare all'oggetto: animato se attivo, altrimenti quello di sempre. */
    public Integer modelData(boolean aim) {
        if (animated()) {
            if (!aim) {
                return animModelData;
            }
            if (animAimModelData != null) {
                return animAimModelData;
            }
        }
        return aim && aimModelData != null ? aimModelData : customModelData;
    }

    /** Gruppo di cooldown UNICO per questo tipo di lanciapalle (non blocca altri oggetti dello stesso materiale). */
    public NamespacedKey cooldownGroup() {
        String clean = id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
        return NamespacedKey.fromString("blockmania:lanciapalle_" + clean);
    }
}
