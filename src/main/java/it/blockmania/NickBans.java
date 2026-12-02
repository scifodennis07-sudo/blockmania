package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Ban "per cambio nick" (lista interna del plugin, NON ban di Bukkit): dopo un cambio nick il vecchio nick non puo'
 * piu' entrare. Dati in nick-bans.yml. Regole e dettagli: docs/NICKCHANGE.md.
 *
 *  - il vecchio account che prova a rientrare col vecchio nick prima di 30 giorni dal cambio: rifiutato (messaggio chiaro);
 *  - dopo 30 giorni puo' tornare: il vecchio nick si sbanna e il nuovo nick va in ban per cambio nick;
 *  - un ALTRO player che entra con un nick bannato per cambio nick puo' farlo: il ban su quel nick cade e passa al
 *    nuovo possessore (il suo vecchio nick, se noto, va in ban per cambio nick).
 *
 * Il listener si registra da solo al primo uso (NickBans.of, chiamato da PlayerIds.load) e controlla il login in
 * AsyncPlayerPreLoginEvent.
 */
public final class NickBans implements Listener {

    /** Giorni prima che un vecchio nick possa essere ripreso dal suo vecchio account. */
    public static final int DEFAULT_RETURN_DAYS = 30;
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault());

    private static NickBans instance;

    /** Istanza unica; al primo uso carica il file e registra il listener di login. */
    public static synchronized NickBans of(BlockMania p) {
        if (instance == null || instance.plugin != p) {
            instance = new NickBans(p);
            Bukkit.getPluginManager().registerEvents(instance, p);
        }
        return instance;
    }

    /** Un nick in ban per cambio nick: chi lo usava (oldUuid), a quando, e il nuovo nick/account che ha preso il suo posto. */
    public record Ban(String nick, long time, UUID oldUuid, String newNick, UUID newUuid) {
        public String when() {
            return DATE.format(Instant.ofEpochMilli(time));
        }

        /** Da quando il vecchio account puo' tornare (dd/MM/yyyy HH:mm). */
        public String returnDate(long returnMs) {
            return DATE.format(Instant.ofEpochMilli(time + returnMs));
        }
    }

    private final BlockMania plugin;
    private final File file;
    private final Map<String, Ban> bans = new LinkedHashMap<>();   // chiave = nick minuscolo

    /** Giorni di attesa (config nickchange.return-days, default 30). */
    private int returnDays() {
        return Math.max(0, plugin.getConfig().getInt("nickchange.return-days", DEFAULT_RETURN_DAYS));
    }

    private long returnMs() {
        return returnDays() * 24L * 60L * 60L * 1000L;
    }

    private NickBans(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "nick-bans.yml");
        load();
    }

    private static String key(String nick) {
        return nick == null ? "" : nick.toLowerCase(Locale.ROOT);
    }

    public synchronized void load() {
        bans.clear();
        if (!file.exists()) {
            return;
        }
        ConfigurationSection sec = YamlConfiguration.loadConfiguration(file).getConfigurationSection("bans");
        if (sec == null) {
            return;
        }
        for (String k : sec.getKeys(false)) {
            ConfigurationSection b = sec.getConfigurationSection(k);
            if (b == null) {
                continue;
            }
            bans.put(key(k), new Ban(b.getString("nick", k), b.getLong("time", 0L), uuid(b.getString("old-uuid")),
                    b.getString("new-nick", ""), uuid(b.getString("new-uuid"))));
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Ban> e : bans.entrySet()) {
            Ban b = e.getValue();
            String path = "bans." + e.getKey();
            y.set(path + ".nick", b.nick());
            y.set(path + ".time", b.time());
            y.set(path + ".old-uuid", b.oldUuid() == null ? null : b.oldUuid().toString());
            y.set(path + ".new-nick", b.newNick());
            y.set(path + ".new-uuid", b.newUuid() == null ? null : b.newUuid().toString());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("nick-bans.yml: " + ex.getMessage());
        }
    }

    private static UUID uuid(String s) {
        try {
            return s == null || s.isBlank() ? null : UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** Il ban per cambio nick di quel nick (o null). */
    public synchronized Ban get(String nick) {
        return bans.get(key(nick));
    }

    public synchronized boolean isBanned(String nick) {
        return bans.containsKey(key(nick));
    }

    /** Il nick e' in ban per cambio nick E apparteneva a questo account (che puo' quindi tornare, dopo 30 giorni). */
    public synchronized boolean isBannedFor(String nick, UUID oldUuid) {
        Ban b = bans.get(key(nick));
        return b != null && b.oldUuid() != null && b.oldUuid().equals(oldUuid);
    }

    /** Mette il nick in ban per cambio nick (sostituisce un eventuale ban gia' presente) e salva. */
    public synchronized void ban(String nick, UUID oldUuid, String newNick, UUID newUuid, long time) {
        if (nick == null || nick.isBlank()) {
            return;
        }
        bans.put(key(nick), new Ban(nick, time, oldUuid, newNick == null ? "" : newNick, newUuid));
        save();
    }

    public synchronized boolean unban(String nick) {
        boolean had = bans.remove(key(nick)) != null;
        if (had) {
            save();
        }
        return had;
    }

    /**
     * Cambio nick riuscito (NickChange): il vecchio nick va in ban per cambio nick; se il nuovo nick era in ban per
     * cambio nick il ban cade (passa al vecchio nick, appena bannato).
     */
    public synchronized void changed(String oldNick, UUID oldUuid, String newNick, UUID newUuid) {
        bans.remove(key(newNick));
        if (oldNick != null && !key(oldNick).equals(key(newNick))) {
            bans.put(key(oldNick), new Ban(oldNick, System.currentTimeMillis(), oldUuid, newNick, newUuid));
        }
        save();
    }

    // ------------------------------------------------------------------ login

    @EventHandler(priority = EventPriority.LOW)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        try {
            check(event);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("NickBans: controllo login di " + event.getName() + " fallito: " + ex);   // mai bloccare per un errore
        }
    }

    private synchronized void check(AsyncPlayerPreLoginEvent event) {
        String name = event.getName();
        UUID id = event.getUniqueId();
        Ban b = bans.get(key(name));
        if (b == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (b.oldUuid() != null && b.oldUuid().equals(id)) {
            // il vecchio account torna al vecchio nick
            if (now - b.time() < returnMs()) {
                long left = (returnMs() - (now - b.time()) + 86_399_999L) / 86_400_000L;   // giorni, per eccesso
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, Component.text(
                        "Il nick " + b.nick() + " non e' piu' utilizzabile: l'account ha cambiato nick il " + b.when()
                                + (b.newNick().isBlank() ? "" : " in " + b.newNick()) + ".\n"
                                + "Potrai tornare al vecchio nick dal " + b.returnDate(returnMs()) + " (tra " + left
                                + (left == 1 ? " giorno" : " giorni") + ").\nEntra col nuovo nick."));
                return;
            }
            // passati i 30 giorni: il vecchio si sbanna, il nuovo nick va in ban per cambio nick
            bans.remove(key(name));
            if (!b.newNick().isBlank() && !key(b.newNick()).equals(key(name))) {
                bans.put(key(b.newNick()), new Ban(b.newNick(), now, b.newUuid() != null ? b.newUuid() : id, name, id));
            }
            save();
            plugin.getLogger().info("NickBans: " + name + " torna al vecchio nick (dopo " + returnDays() + " giorni), "
                    + b.newNick() + " in ban per cambio nick");
            return;
        }
        // un ALTRO player prende il nick: il ban cade e passa al nuovo possessore (il suo vecchio nick, se noto)
        bans.remove(key(name));
        String previous = previousName(id, name);
        if (previous != null) {
            bans.put(key(previous), new Ban(previous, now, id, name, id));
        }
        save();
        plugin.getLogger().info("NickBans: " + name + " e' di un altro player (" + id + "): ban per cambio nick caduto"
                + (previous == null ? "" : ", " + previous + " in ban per cambio nick"));
    }

    /** Ultimo nick noto di quell'account diverso da quello con cui entra ora (null se mai entrato o uguale). */
    private static String previousName(UUID id, String current) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        String n = op.getName();
        return n == null || n.isBlank() || n.equalsIgnoreCase(current) ? null : n;
    }
}
