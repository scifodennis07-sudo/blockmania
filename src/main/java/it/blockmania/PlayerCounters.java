package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Contatori di un giocatore per il profilo staff: valori, massimi, comandi (give/remove/set/full/reset),
 * totale di palle sparate e snapshot al quit per i giocatori offline (sola lettura).
 *
 * Tutti i metodi che scrivono vanno chiamati dal thread principale.
 */
public final class PlayerCounters implements Listener {

    public enum Item { DOUBLEBALL, GHOSTBALL, STANDARDBALL, EXPLOSIONBALL, BLOCKSHELL, BLOCKCOIN, COIN, POWER_CHARGES, POWER_USES }

    /** Istanza unica, impostata dal costruttore (LauncherListener la usa senza passare da BlockMania). */
    public static PlayerCounters INSTANCE;

    private static final String SHOTS_POWER = "shots_power";

    private final BlockMania plugin;
    private final File file;
    private final YamlConfiguration snap;

    public PlayerCounters(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "counters.yml");
        this.snap = YamlConfiguration.loadConfiguration(file);
        INSTANCE = this;
    }

    // ---------- helpers ----------

    private static boolean isBall(Item it) {
        return it == Item.DOUBLEBALL || it == Item.GHOSTBALL || it == Item.STANDARDBALL || it == Item.EXPLOSIONBALL;
    }

    private static String ballType(Item it) {
        return it.name().toLowerCase(Locale.ROOT);
    }

    private Player online(UUID p) {
        return Bukkit.getPlayer(p);
    }

    public boolean isOnline(UUID p) {
        return online(p) != null;
    }

    private NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }

    private long getLong(Player p, String name) {
        return p.getPersistentDataContainer().getOrDefault(key(name), PersistentDataType.LONG, 0L);
    }

    private static int clamp(long v) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, v));
    }

    // ---------- lettura ----------

    private int liveValue(Player pl, Item it) {
        AmmoManager ammo = plugin.getAmmo();
        Power power = plugin.getPower();
        return switch (it) {
            case DOUBLEBALL, GHOSTBALL, STANDARDBALL, EXPLOSIONBALL -> ammo.getAmmo(pl, ballType(it));
            case BLOCKSHELL -> ammo.getShell(pl);
            case BLOCKCOIN -> ammo.getBlockCoin(pl);
            case COIN -> ammo.getCoin(pl);
            case POWER_CHARGES -> power == null ? 0 : power.charges(pl);
            case POWER_USES -> power == null ? 0 : power.uses(pl);
        };
    }

    private int liveMax(Player pl, Item it) {
        AmmoManager ammo = plugin.getAmmo();
        Power power = plugin.getPower();
        return switch (it) {
            case DOUBLEBALL, GHOSTBALL, STANDARDBALL, EXPLOSIONBALL -> ammo.getAmmoMax(pl, ballType(it));
            case BLOCKSHELL -> ammo.getShellMax(pl);
            case BLOCKCOIN, COIN, POWER_USES -> Integer.MAX_VALUE;
            case POWER_CHARGES -> power == null ? 1 : power.cap(pl);
        };
    }

    private long liveFired(Player pl, Item it) {
        if (isBall(it)) {
            return getLong(pl, "shots_" + ballType(it));
        }
        if (it == Item.POWER_CHARGES || it == Item.POWER_USES) {
            return getLong(pl, SHOTS_POWER);
        }
        return 0L;
    }

    private String sk(UUID p, Item it, String field) {
        return p + "." + it.name().toLowerCase(Locale.ROOT) + "." + field;
    }

    /**
     * Valore del contatore. Offline: quello salvato all'uscita con sopra i comandi in coda (coda offline unica, OfflinePdc),
     * cosi' il profilo mostra il valore che il player avra' al login (dopo un reset in coda si parte da 0).
     */
    public int value(UUID p, Item it) {
        Player pl = online(p);
        if (pl != null) {
            return liveValue(pl, it);
        }
        int base = snap.getInt(sk(p, it, "value"), 0);
        String[] w = StaffTasks.itemWhatOf(it);
        return OfflinePdc.get(plugin).projectCounter(p, w[0], w[1], base, max(p, it));
    }

    public int max(UUID p, Item it) {
        Player pl = online(p);
        if (pl != null) {
            return liveMax(pl, it);
        }
        int def = switch (it) {
            case DOUBLEBALL, GHOSTBALL, STANDARDBALL, EXPLOSIONBALL -> plugin.getAmmo().getAmmoBaseMax(ballType(it));
            case BLOCKSHELL -> plugin.getAmmo().getShellMax();
            case POWER_CHARGES -> Math.max(1, plugin.getConfig().getInt("power-attack.max-charges", 1));
            default -> Integer.MAX_VALUE;
        };
        return snap.getInt(sk(p, it, "max"), def);
    }

    public long totalFired(UUID p, Item it) {
        Player pl = online(p);
        if (pl != null) {
            return liveFired(pl, it);
        }
        return snap.getLong(sk(p, it, "fired"), 0L);
    }

    // ---------- comandi ----------

    public Set<String> commands(Item it) {
        Set<String> s = new LinkedHashSet<>();
        switch (it) {
            case DOUBLEBALL, GHOSTBALL, STANDARDBALL, EXPLOSIONBALL, BLOCKSHELL -> {
                s.add("give"); s.add("remove"); s.add("set"); s.add("full"); s.add("reset");
            }
            case POWER_CHARGES -> {
                s.add("give"); s.add("remove"); s.add("set"); s.add("full"); s.add("reset"); s.add("slots");
            }
            case BLOCKCOIN, COIN -> {
                s.add("give"); s.add("remove"); s.add("set"); s.add("reset");
            }
            case POWER_USES -> {
                s.add("set"); s.add("reset");
            }
        }
        return s;
    }

    /** Nota dell'ultimo comando riuscito (es. "Ne ho assegnati 2 perche'..."), null se non c'e'; si legge subito dopo apply(). */
    private String note;

    public String takeNote() {
        String n = note;
        note = null;
        return n;
    }

    /** null = ok, altrimenti il messaggio d'errore. */
    public String apply(UUID p, Item it, String cmd, int n, CommandSender by) {
        return apply(p, it, cmd, (long) n, by);
    }

    /**
     * Comandi staff. DAI (give) aggiunge SEMPRE tutta la quantita' (long), senza capienza ne' controlli sul saldo;
     * IMPOSTA (set) scrive esattamente il numero. Solo "full" porta alla capienza (e' il suo significato).
     */
    public String apply(UUID p, Item it, String cmd, long n, CommandSender by) {
        if (it == null || cmd == null) {
            return "Comando non valido.";
        }
        cmd = cmd.toLowerCase(Locale.ROOT);
        if (!commands(it).contains(cmd)) {
            return "Il comando '" + cmd + "' non e' disponibile per " + it.name().toLowerCase(Locale.ROOT) + ".";
        }
        Player pl = online(p);
        if (pl == null) {
            return "Il giocatore e' offline: i contatori si possono solo leggere, modificali quando e' online.";
        }
        boolean needsNumber = cmd.equals("give") || cmd.equals("remove") || cmd.equals("set") || cmd.equals("slots");
        if (needsNumber) {
            if (n < 0 || (!cmd.equals("set") && n == 0)) {   // (slots: 0 non ha senso, come give/remove)
                return "Inserisci un numero valido" + (cmd.equals("set") ? " (0 o piu')." : " (maggiore di 0).");
            }
            if (it == Item.POWER_USES && n < 1) {
                return "Gli utilizzi per sblocco devono essere almeno 1.";
            }
        }
        AmmoManager ammo = plugin.getAmmo();
        Power power = plugin.getPower();
        int max = liveMax(pl, it);
        long cur = switch (it) {
            case DOUBLEBALL, GHOSTBALL, STANDARDBALL, EXPLOSIONBALL -> ammo.getAmmoL(pl, ballType(it));
            case BLOCKSHELL -> ammo.getShellL(pl);
            case BLOCKCOIN -> ammo.getBlockCoinL(pl);
            case COIN -> ammo.getCoinL(pl);
            default -> liveValue(pl, it);
        };

        note = null;
        switch (it) {
            case DOUBLEBALL, GHOSTBALL, STANDARDBALL, EXPLOSIONBALL -> {
                String type = ballType(it);
                if (!ammo.exists(type)) {
                    return "Il tipo di palla '" + type + "' non esiste nel config.";
                }
                ammo.setAmmoStaff(pl, type, targetL(cmd, cur, n, max));
            }
            case BLOCKSHELL -> {
                ammo.setShellStaff(pl, targetL(cmd, cur, n, max));
            }
            case BLOCKCOIN -> ammo.setBlockCoinStaff(pl, targetL(cmd, cur, n, Long.MAX_VALUE));
            case COIN -> ammo.setCoinStaff(pl, targetL(cmd, cur, n, Long.MAX_VALUE));
            case POWER_CHARGES -> {
                if (power == null) {
                    return "Attacco potenziato non disponibile.";
                }
                if (cmd.equals("reset")) {
                    power.resetAll(pl);
                } else if (cmd.equals("slots")) {
                    power.setCap(pl, (int) Math.min(Integer.MAX_VALUE, n));
                    note = "Ora il giocatore ha " + power.cap(pl) + " slot per i colpi potenziati.";
                } else if (cmd.equals("give")) {
                    // si assegnano solo i colpi che entrano negli slot liberi
                    long free = Math.max(0L, (long) max - cur);
                    long put = Math.min(n, free);
                    if (put < n) {
                        note = "Ne ho assegnati " + put + " perche' il giocatore ha solo " + free + " slot disponibili.";
                    }
                    power.setChargesTo(pl, (int) Math.min(Integer.MAX_VALUE, cur + put));
                    n = put;
                } else {
                    // i colpi potenziati sono salvati come int: l'unico tetto e' quello tecnico (2.147.483.647)
                    long nextP = targetL(cmd, cur, n, max);
                    power.setChargesTo(pl, (int) Math.min(Integer.MAX_VALUE, nextP));
                }
            }
            case POWER_USES -> {
                if (power == null) {
                    return "Attacco potenziato non disponibile.";
                }
                if (cmd.equals("reset")) {
                    pl.getPersistentDataContainer().remove(key("power_uses"));
                } else {
                    power.setUses(pl, (int) Math.min(Integer.MAX_VALUE, n));
                }
            }
        }
        snapshot(pl);
        if (plugin.getMovements() != null) {
            String what = it.name().toLowerCase(Locale.ROOT);
            String text = switch (cmd) {
                case "give" -> "Ha ricevuto " + n + " " + what;
                case "remove" -> "Gli sono stati tolti " + n + " " + what;
                case "set" -> "Ha " + what + " impostato a " + n;
                case "full" -> "Ha ricevuto " + what + " al massimo";
                case "slots" -> "Slot di " + what + " impostati a " + n;
                default -> "Ha azzerato " + what;
            };
            plugin.getMovements().record(p, MovementLog.Type.ITEMS, text);
        }
        return null;
    }

    /**
     * Nuovo valore dopo il comando. give e' limitato al massimo; set oltre il massimo ritorna null (errore).
     * Per i tipi senza limite il risultato non supera Integer.MAX_VALUE.
     */
    /** Nuovo valore (long): give somma tutto (si ferma solo a Long.MAX_VALUE), set scrive il numero, full = capienza. */
    static long targetL(String cmd, long cur, long n, long max) {
        return GiveMath.target(cmd, cur, n, max);
    }

    private Integer target(String cmd, int cur, int n, int max) {
        return switch (cmd) {
            case "give" -> clamp(Math.min((long) max, (long) cur + n));
            case "remove" -> Math.max(0, cur - n);
            case "set" -> n > max ? null : n;
            case "full" -> max;
            default -> 0; // reset
        };
    }

    // ---------- totali sparati ----------

    /** Una palla consumata (chiamato da LauncherListener dopo il consumo). */
    public void recordShot(Player p, String ammoType, boolean power) {
        if (p == null) {
            return;
        }
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (ammoType != null) {
            NamespacedKey k = key("shots_" + ammoType.toLowerCase(Locale.ROOT));
            pdc.set(k, PersistentDataType.LONG, pdc.getOrDefault(k, PersistentDataType.LONG, 0L) + 1);
        }
        if (power) {
            NamespacedKey k = key(SHOTS_POWER);
            pdc.set(k, PersistentDataType.LONG, pdc.getOrDefault(k, PersistentDataType.LONG, 0L) + 1);
        }
    }

    /** Reset: dimentica lo snapshot del giocatore (si riscrive da solo al prossimo quit). */
    public void forget(UUID p) {
        snap.set(p.toString(), null);
        try {
            snap.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("counters.yml: " + e.getMessage());
        }
    }

    // ---------- snapshot per gli offline ----------

    private void snapshot(Player pl) {
        UUID id = pl.getUniqueId();
        for (Item it : Item.values()) {
            snap.set(sk(id, it, "value"), liveValue(pl, it));
            snap.set(sk(id, it, "max"), liveMax(pl, it));
            snap.set(sk(id, it, "fired"), liveFired(pl, it));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        snapshot(event.getPlayer());
        try {
            snap.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("counters.yml: " + e.getMessage());
        }
    }
}
