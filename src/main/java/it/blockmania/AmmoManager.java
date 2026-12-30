package it.blockmania;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Gestisce i numeri "virtuali" di ogni giocatore (palle, blockshell, blockcoin, coin)
 * e la bossbar che li mostra.
 *
 * Le blockshell si ricordano anche per livello del blocco che le ha date (1-1 = livello 1,
 * 2-1 = livello 2 ...): il giocatore vede solo il totale, il livello serve a calcolare
 * quanti coin valgono quando le vende.
 */
public final class AmmoManager {

    private static final String SHELL_LEGACY = "blockshell";
    private static final String SHELL_DATA = "shell_data";
    private static final String BLOCKCOIN = "blockcoin";
    private static final String COIN = "coin";

    private final BlockMania plugin;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private BukkitTask task;

    public AmmoManager(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ---------- valori salvati sul giocatore ----------

    private NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name.toLowerCase(Locale.ROOT));
    }

    /** Valore salvato (long). Legge anche i vecchi valori salvati come int. */
    private long getValueL(Player player, String name) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        NamespacedKey k = key(name);
        return Math.max(0L, OfflinePdc.readLong(pdc, k));
    }

    private void setValueL(Player player, String name, long value) {
        player.getPersistentDataContainer().set(key(name), PersistentDataType.LONG, Math.max(0L, value));
    }

    /** Somma senza overflow: si ferma a Long.MAX_VALUE (unico limite tecnico). */
    public static long addSat(long a, long b) {
        return GiveMath.addSat(a, b);
    }

    private static int toInt(long v) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, v));
    }

    private int getValue(Player player, String name) {
        return toInt(getValueL(player, name));
    }

    private void setValue(Player player, String name, int value) {
        setValueL(player, name, value);
    }

    /** Contatori liberi del giocatore (usati dalle miniere). */
    public int getCounter(Player player, String name) {
        return getValue(player, name);
    }

    public void setCounter(Player player, String name, int value) {
        setValue(player, name, value);
    }

    // ---------- palle (con massimo) ----------

    /** Massimo di base per questo tipo di palla, dal config (ammo.<tipo>.max). */
    public int getAmmoBaseMax(String type) {
        return Math.max(1, plugin.getConfig().getInt("ammo." + type.toLowerCase(Locale.ROOT) + ".max", 20));
    }

    /** Massimo reale per questo giocatore: base + potenziamento capienza. */
    public int getAmmoMax(Player player, String type) {
        return getAmmoBaseMax(type) + plugin.getUpgrades().capacityBonus(player, type);
    }

    public int getAmmo(Player player, String type) {
        return getValue(player, "ammo_" + type);
    }

    /** Palle reali (long, senza limite). */
    public long getAmmoL(Player player, String type) {
        return getValueL(player, "ammo_" + type);
    }

    /**
     * Uso di gioco (ricarica, negozio, sparo): non porta MAI sopra la capienza, ma non taglia nemmeno quello
     * che il giocatore ha gia' (es. palle date dallo staff oltre la capienza).
     */
    public void setAmmo(Player player, String type, int amount) {
        long cap = Math.max((long) getAmmoMax(player, type), getAmmoL(player, type));
        setValueL(player, "ammo_" + type, Math.min(amount, cap));
    }

    /** Staff (DAI / IMPOSTA): scrive esattamente il valore, nessuna capienza. */
    public void setAmmoStaff(Player player, String type, long amount) {
        setValueL(player, "ammo_" + type, amount);
    }

    /** Staff DAI: aggiunge SEMPRE tutta la quantita' (anche oltre la capienza). */
    public void giveAmmoStaff(Player player, String type, long amount) {
        setValueL(player, "ammo_" + type, addSat(getAmmoL(player, type), amount));
    }

    public void addAmmo(Player player, String type, int amount) {
        setAmmo(player, type, getAmmo(player, type) + amount);
    }

    /** Vero se nel config esiste un tipo di palla con questo nome (sezione "ammo"). */
    public boolean exists(String type) {
        return plugin.getConfig().isConfigurationSection("ammo." + type.toLowerCase(Locale.ROOT));
    }

    public Set<String> types() {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("ammo");
        return s == null ? Set.of() : s.getKeys(false);
    }

    /** Il tipo di palla che il giocatore ha scelto (tasto F). Se non e' valido ritorna "fallback" o il primo del config. */
    public String getSelected(Player player, String fallback) {
        String chosen = player.getPersistentDataContainer().get(key("ball_selected"), PersistentDataType.STRING);
        if (chosen != null && exists(chosen)) {
            return chosen.toLowerCase(Locale.ROOT);
        }
        if (fallback != null && exists(fallback)) {
            return fallback.toLowerCase(Locale.ROOT);
        }
        Set<String> all = types();
        return all.isEmpty() ? "standardball" : all.iterator().next().toLowerCase(Locale.ROOT);
    }

    /** Passa al tipo di palla dopo quello scelto (in giro, nell'ordine del config). Ritorna il nuovo tipo. */
    public String cycleSelected(Player player, String fallback) {
        List<String> all = new java.util.ArrayList<>();
        for (String t : types()) {
            all.add(t.toLowerCase(Locale.ROOT));
        }
        if (all.isEmpty()) {
            return getSelected(player, fallback);
        }
        int index = all.indexOf(getSelected(player, fallback));
        String next = all.get((index + 1) % all.size());
        player.getPersistentDataContainer().set(key("ball_selected"), PersistentDataType.STRING, next);
        return next;
    }

    /** Danno base che questo tipo di palla fa a un blocco. */
    public int getDamage(String type) {
        return plugin.getConfig().getInt("ammo." + type.toLowerCase(Locale.ROOT) + ".damage", 50);
    }

    // ---------- blockshell (con massimo, divise per livello) ----------

    /** Massimo di base (dal config), senza potenziamenti. */
    public int getShellMax() {
        return Math.max(1, plugin.getConfig().getInt("blockshell.max", 10));
    }

    /** Massimo di questo giocatore: base + potenziamento "capienza shell". */
    public int getShellMax(Player player) {
        return getShellMax() + plugin.getUpgrades().shellBonus(player);
    }

    /** Le shell del giocatore: livello -> quantita', in ordine di livello crescente. */
    public Map<Integer, Long> getShells(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        Map<Integer, Long> map = new TreeMap<>();
        String raw = pdc.get(key(SHELL_DATA), PersistentDataType.STRING);
        if (raw != null) {
            for (String part : raw.split(",")) {
                String[] kv = part.split(":");
                if (kv.length != 2) {
                    continue;
                }
                try {
                    int level = Integer.parseInt(kv[0].trim());
                    long count = Long.parseLong(kv[1].trim());
                    if (level > 0 && count > 0) {
                        map.merge(level, count, AmmoManager::addSat);
                    }
                } catch (NumberFormatException ignored) {
                    // riga rovinata: la saltiamo
                }
            }
        } else {
            // vecchie versioni: le shell erano un solo numero, le consideriamo di livello 1
            Integer legacy = pdc.get(key(SHELL_LEGACY), PersistentDataType.INTEGER);
            if (legacy != null) {
                if (legacy > 0) {
                    map.put(1, (long) legacy);
                }
                pdc.remove(key(SHELL_LEGACY));
                saveShells(player, map);
            }
        }
        return map;
    }

    /** Come getShells ma con quantita' int (per negozio/vendita, che lavorano a int; oltre 2 miliardi si ferma li'). */
    public Map<Integer, Integer> getShellsInt(Player player) {
        Map<Integer, Integer> out = new TreeMap<>();
        for (Map.Entry<Integer, Long> e : getShells(player).entrySet()) {
            out.put(e.getKey(), toInt(e.getValue()));
        }
        return out;
    }

    private void saveShells(Player player, Map<Integer, Long> map) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Long> e : map.entrySet()) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        player.getPersistentDataContainer().set(key(SHELL_DATA), PersistentDataType.STRING, sb.toString());
    }

    /** Numero totale di shell. */
    public int getShell(Player player) {
        return toInt(getShellL(player));
    }

    /** Numero totale di shell (long). */
    public long getShellL(Player player) {
        long sum = 0;
        for (long count : getShells(player).values()) {
            sum = addSat(sum, count);
        }
        return sum;
    }

    /** Staff DAI: aggiunge SEMPRE tutta la quantita' (livello dato), nessuna capienza. */
    public void giveShellStaff(Player player, int level, long amount) {
        if (amount <= 0) {
            return;
        }
        Map<Integer, Long> map = getShells(player);
        map.merge(Math.max(1, level), amount, AmmoManager::addSat);
        saveShells(player, map);
    }

    /** Staff IMPOSTA: porta il totale esattamente a value (nessuna capienza). */
    public void setShellStaff(Player player, long value) {
        long target = Math.max(0L, value);
        long current = getShellL(player);
        if (target > current) {
            giveShellStaff(player, Math.max(1, plugin.getConfig().getInt("shells.command-level", 1)), target - current);
        } else if (target < current) {
            removeShellsL(player, current - target);
        }
    }

    /** Aggiunge shell di un livello, senza superare il massimo totale. */
    public void addShell(Player player, int level, int amount) {
        if (amount <= 0) {
            return;
        }
        long add = Math.min((long) amount, (long) getShellMax(player) - getShellL(player));
        if (add <= 0) {
            return;
        }
        Map<Integer, Long> map = getShells(player);
        map.merge(Math.max(1, level), add, AmmoManager::addSat);
        saveShells(player, map);
    }

    /** Toglie shell partendo dal livello piu' basso. Ritorna quante ne ha tolte. */
    public int removeShells(Player player, int amount) {
        return toInt(removeShellsL(player, amount));
    }

    public long removeShellsL(Player player, long amount) {
        Map<Integer, Long> map = getShells(player);
        long removed = 0;
        Iterator<Map.Entry<Integer, Long>> it = map.entrySet().iterator();
        while (it.hasNext() && removed < amount) {
            Map.Entry<Integer, Long> entry = it.next();
            long take = Math.min(entry.getValue(), amount - removed);
            removed += take;
            if (take >= entry.getValue()) {
                it.remove();
            } else {
                entry.setValue(entry.getValue() - take);
            }
        }
        saveShells(player, map);
        return removed;
    }

    /** Usato dai comandi staff: porta il totale esattamente a un valore, senza capienza. */
    public void setShell(Player player, int value) {
        setShellStaff(player, value);
    }

    /** Quanti coin vale una shell di questo livello. */
    public int shellValue(int level) {
        FileConfiguration c = plugin.getConfig();
        int override = c.getInt("shells.values.overrides." + level, -1);
        if (override >= 0) {
            return override;
        }
        int first = c.getInt("shells.values.first", 1);
        int step = c.getInt("shells.values.step", 5);
        return level <= 1 ? first : (level - 1) * step;
    }

    // ---------- blockcoin e coin (senza limite) ----------

    public int getBlockCoin(Player player) {
        return getValue(player, BLOCKCOIN);
    }

    public long getBlockCoinL(Player player) {
        return getValueL(player, BLOCKCOIN);
    }

    public long getCoinL(Player player) {
        return getValueL(player, COIN);
    }

    /** Staff: scrive esattamente il valore (long, nessun tetto). */
    public void setBlockCoinStaff(Player player, long value) {
        setValueL(player, BLOCKCOIN, value);
    }

    public void setCoinStaff(Player player, long value) {
        setValueL(player, COIN, value);
    }

    public void setBlockCoin(Player player, int value) {
        int before = getValue(player, BLOCKCOIN);
        setValue(player, BLOCKCOIN, value);
        track(player, "rw_bcin", "rw_bcout", before, Math.max(0, value));
    }

    /** Come setBlockCoin ma senza contare nelle statistiche delle ricompense (comandi admin e reset). */
    public void setBlockCoinQuiet(Player player, int value) {
        setValue(player, BLOCKCOIN, value);
    }

    public int getCoin(Player player) {
        return getValue(player, COIN);
    }

    public void setCoin(Player player, int value) {
        int before = getValue(player, COIN);
        setValue(player, COIN, value);
        track(player, "rw_coinin", null, before, Math.max(0, value));
    }

    /** Come setCoin ma senza contare nelle statistiche delle ricompense (comandi admin e reset). */
    public void setCoinQuiet(Player player, int value) {
        setValue(player, COIN, value);
    }

    /** Conta quanto e' stato guadagnato (in) e speso (out) per le ricompense. */
    private void track(Player player, String in, String out, int before, int after) {
        if (after > before) {
            long total = (long) getValue(player, in) + (after - before);
            setValue(player, in, (int) Math.min(Integer.MAX_VALUE, total));
        } else if (after < before && out != null) {
            long total = (long) getValue(player, out) + (before - after);
            setValue(player, out, (int) Math.min(Integer.MAX_VALUE, total));
        }
    }

    /** Miniera del giocatore (parte da 1). Serve a sapere fino a che livello puo' potenziare. */
    public int getMine(Player player) {
        return Math.max(1, getValue(player, "mine"));
    }

    public void setMine(Player player, int value) {
        setValue(player, "mine", value);
        // la miniera piu alta mai raggiunta resta anche se poi si torna indietro (serve ai prezzi)
        if (value > getValue(player, "mine_max")) {
            setValue(player, "mine_max", value);
        }
    }

    /** La miniera piu alta che il giocatore ha mai sbloccato (non scende mai). */
    public int getMaxMine(Player player) {
        return Math.max(getMine(player), getValue(player, "mine_max"));
    }

    /** Vero se la bossbar principale e' mostrata a questo giocatore. */
    public boolean hasBossBar(Player player) {
        return bars.containsKey(player.getUniqueId());
    }

    /** Saldo di una valuta per nome: coin, blockcoin oppure blockshell. */
    public int getBalance(Player player, String currency) {
        return switch (currency.toLowerCase(Locale.ROOT)) {
            case "blockcoin" -> getBlockCoin(player);
            case "blockshell" -> getShell(player);
            default -> getCoin(player);
        };
    }

    public void setBalance(Player player, String currency, int value) {
        switch (currency.toLowerCase(Locale.ROOT)) {
            case "blockcoin" -> setBlockCoin(player, value);
            case "blockshell" -> setShell(player, value);
            default -> setCoin(player, value);
        }
    }

    // ---------- bossbar ----------

    public void start() {
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            plugin.getBars().clear(p);
        }
        bars.clear();
    }

    private boolean isHoldingLauncher(Player player) {
        return plugin.getLauncher(player.getInventory().getItemInMainHand()) != null;
    }

    private BossBar.Color parseColor(String name) {
        try {
            return BossBar.Color.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return BossBar.Color.BLUE;
        }
    }

    private BossBar.Overlay parseOverlay(String name) {
        try {
            return BossBar.Overlay.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return BossBar.Overlay.PROGRESS;
        }
    }

    /**
     * Se un riquadro scrive il nome della palla a mano (es. "standardball:") lo trasforma in %ball%,
     * cosi' mostra sempre la palla scelta dal giocatore.
     */
    private List<String> ballTemplates(List<String> templates, String defaultType) {
        List<String> out = new java.util.ArrayList<>();
        for (String t : templates) {
            out.add(!t.contains("%ball%") && t.contains(defaultType) ? t.replace(defaultType, "%ball%") : t);
        }
        return out;
    }

    private void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshMain(player);
        }
        bars.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    /** Rilegge il grado attuale e rimette da zero la bossbar principale (player o staff). Usato da /bm bossbar. */
    public void reloadMain(Player player) {
        bars.remove(player.getUniqueId());
        plugin.getBars().dropStaff(player);
        plugin.getBars().remove(player, BarStack.MAIN);
        refreshMain(player);
    }

    /** Aggiorna (o crea) subito la bossbar principale di un giocatore. */
    public void refreshMain(Player player) {
        FileConfiguration c = plugin.getConfig();
        boolean enabled = c.getBoolean("bossbar.enabled", true);
        // dal jr-mod in su: bossbar staff (ticket, task, notifiche, player e staff online) al posto di questa
        if (BarStack.staffMode(plugin, player)) {
            boolean wasPlayerBar = bars.remove(player.getUniqueId()) != null;
            if (enabled) {
                plugin.getBars().showStaff(plugin, player, wasPlayerBar);
            }
            return;
        }
        plugin.getBars().dropStaff(player);
        boolean always = c.getBoolean("bossbar.always-visible", true);
        String defaultType = c.getString("bossbar.ammo-type", "standardball").toLowerCase(Locale.ROOT);
        List<String> templates = c.getStringList("bossbar.segments");
        if (templates.isEmpty()) {
            templates = List.of(c.getString("bossbar.text",
                    "&bstandardball: &f%ammo%&8/&f%ammo_max% &8| &6blockshell: &f%shell%/%shell_max% "
                            + "&8| &eblockcoin: &f%blockcoin% &8| &acoin: &f%coin%"));
        }
        if (BarStack.helperMode(plugin, player)) {
            templates = new java.util.ArrayList<>(templates);
            templates.add(plugin.getBars().helperSegment(plugin, player));   // helper: notifiche (icona piccola + numero)
        }
        BossBar.Color color = parseColor(c.getString("bossbar.color", "BLUE"));
        BossBar.Overlay overlay = parseOverlay(c.getString("bossbar.style", "PROGRESS"));
        UUID id = player.getUniqueId();
        BossBar bar = bars.get(id);
        boolean visible = enabled && (always || isHoldingLauncher(player));

        if (!visible) {
            if (bar != null) {
                bars.remove(id);
                plugin.getBars().remove(player, BarStack.MAIN);
            }
            return;
        }

        String type = getSelected(player, defaultType);
        int shellMax = getShellMax(player);
        // la stamina e' la barra gialla sotto il testo della principale (non c'e' mentre un messaggio urgente e' in alto)
        Power power = plugin.getPower();
        boolean staminaOn = power != null && power.staminaVisible(player)
                && !plugin.getBars().has(player, "message");
        double progress = staminaOn ? power.stamina(player) : -1;
        Component title = plugin.bossSegmentsBar(ballTemplates(templates, defaultType), progress,
                c.getString("stamina.bar-fill", "\u3c14"), c.getString("stamina.bar-empty", "\u3c15"),
                c.getInt("stamina.bar-width", 182),
                "%ball_icon%", plugin.ballIcon(type),
                "%ball%", plugin.tiny(type),
                "%ammo%", String.valueOf(getAmmo(player, type)),
                "%ammo_max%", String.valueOf(getAmmoMax(player, type)),
                "%shell%", String.valueOf(getShell(player)),
                "%shell_max%", String.valueOf(shellMax),
                "%blockcoin%", String.valueOf(getBlockCoin(player)),
                "%coin%", String.valueOf(getCoin(player)));

        // la barra resta sempre piena: conta solo il testo
        if (bar == null) {
            bar = BossBar.bossBar(title, 1.0f, color, overlay);
            bars.put(id, bar);
        } else {
            bar.name(title);
            bar.progress(1.0f);
            bar.color(color);
            bar.overlay(overlay);
        }
        plugin.getBars().set(player, BarStack.MAIN, bar, Integer.MAX_VALUE, staminaOn);
    }
}
