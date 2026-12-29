package it.blockmania;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Testi riscritti (2.0.5): il config del server tiene i valori vecchi (copyDefaults aggiunge solo le chiavi che mancano), quindi i
 * messaggi riscritti in config.yml non arriverebbero mai sul server. Alla prima partenza con questa versione i percorsi elencati
 * in testi-riscritti.txt (uno per riga, generato confrontando il config della 2.0.0 con quello nuovo) prendono il testo nuovo
 * del config.yml dentro il jar. Il numero {@link #VERSION} sta nel config (texts-version): per riscrivere altri testi in futuro
 * basta aggiungere i percorsi al file e alzare il numero.
 */
final class TextMigration {

    static final int VERSION = 205;

    private TextMigration() {
    }

    static void apply(BlockMania plugin) {
        var cfg = plugin.getConfig();
        if (cfg.getInt("texts-version", 0) >= VERSION) {
            return;
        }
        int changed = 0;
        try (InputStream def = plugin.getResource("config.yml"); InputStream list = plugin.getResource("testi-riscritti.txt")) {
            if (def != null && list != null) {
                YamlConfiguration fresh = YamlConfiguration.loadConfiguration(new InputStreamReader(def, StandardCharsets.UTF_8));
                List<String> paths = new ArrayList<>();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(list, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (!line.isBlank() && !line.startsWith("#")) {
                            paths.add(line.trim());
                        }
                    }
                }
                for (String path : paths) {
                    if (fresh.contains(path)) {
                        cfg.set(path, fresh.get(path));
                        changed++;
                    }
                }
            }
        } catch (IOException ex) {
            plugin.getLogger().warning("Testi riscritti: non riesco a leggere il file (" + ex.getMessage() + "): restano i testi di prima.");
            return;
        }
        cfg.set("texts-version", VERSION);
        plugin.saveConfig();
        plugin.getLogger().info("Testi riscritti (2.0.5): aggiornati " + changed + " messaggi del config.");
    }
}
