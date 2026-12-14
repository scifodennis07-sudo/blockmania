package it.blockmania.discord;

import it.blockmania.BlockMania;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Impostazioni lette da plugins/BlockMania/discord.yml. Il token non viene mai scritto nei log. */
final class DiscordConfig {

    boolean enabled;
    String token = "";
    String server = "";
    ZoneId zone = ZoneId.of("Europe/Rome");

    String chAttesa = "Attesa assistenza";
    String chPannello = "pannello-assistenza";
    String chStorico = "storico-assistenze";
    String catStanze = "STANZE ASSISTENZA";
    String prefissoStanza = "assistenza-";

    String ruoloInAttesa = "In attesa";
    List<String> staffRoles = new ArrayList<>();

    int panelSec = 15;
    int cardSec = 15;
    int nickSec = 60;
    int closeRoomSec = 60;
    boolean votoObbligatorio = true;

    static DiscordConfig load(BlockMania plugin) {
        File file = new File(plugin.getDataFolder(), "discord.yml");
        if (!file.exists()) {
            plugin.saveResource("discord.yml", false);
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        try (Reader r = new InputStreamReader(plugin.getResource("discord.yml"), StandardCharsets.UTF_8)) {
            y.setDefaults(YamlConfiguration.loadConfiguration(r));
        } catch (Exception ignored) {
            // senza default dal jar si usano quelli del codice
        }
        DiscordConfig c = new DiscordConfig();
        c.enabled = y.getBoolean("enabled", false);
        String t = y.getString("token", "");
        c.token = t == null ? "" : t.trim();
        c.server = y.getString("server", "");
        try {
            c.zone = ZoneId.of(y.getString("fuso", "Europe/Rome"));
        } catch (DateTimeException ex) {
            plugin.getLogger().warning("Discord: fuso orario non valido, uso Europe/Rome");
        }
        c.chAttesa = y.getString("canali.attesa", c.chAttesa);
        c.chPannello = y.getString("canali.pannello", c.chPannello);
        c.chStorico = y.getString("canali.storico", c.chStorico);
        c.catStanze = y.getString("canali.categoria-stanze", c.catStanze);
        c.prefissoStanza = y.getString("canali.prefisso-stanza", c.prefissoStanza);
        c.ruoloInAttesa = y.getString("ruoli.in-attesa", c.ruoloInAttesa);
        c.staffRoles = new ArrayList<>(y.getStringList("ruoli.staff"));
        c.panelSec = Math.max(5, y.getInt("aggiornamento.pannello-secondi", 15));
        c.cardSec = Math.max(5, y.getInt("aggiornamento.schede-secondi", 15));
        c.nickSec = Math.max(10, y.getInt("aggiornamento.soprannome-secondi", 60));
        c.closeRoomSec = Math.max(0, y.getInt("elimina-stanza-dopo-secondi", 60));
        c.votoObbligatorio = y.getBoolean("voto-obbligatorio", true);
        return c;
    }
}
