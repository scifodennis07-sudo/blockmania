package it.blockmania;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Potenziamenti del lanciapalle (danno, velocita', ricarica) e la GUI a 6 righe per comprarli.
 * I livelli sono salvati sul giocatore e valgono per tutti i suoi lanciapalle.
 */
public final class UpgradeManager implements Listener {

    private static final int SIZE = 54;
    private static final List<String> BASE_IDS = List.of("damage", "cooldown", "speed", "capacity");

    /**
     * Tutti i potenziamenti: danno, ricarica, velocita', "capacity" (capienza delle blockshell)
     * e una capienza per ogni tipo di palla (capacity_standardball, capacity_doubleball ...).
     */
    public List<String> ids() {
        List<String> out = new ArrayList<>(BASE_IDS);
        for (String type : plugin.getAmmo().types()) {
            out.add(capacityId(type));
        }
        return out;
    }

    /** Il potenziamento di capienza di questo tipo di palla. */
    public static String capacityId(String ammoType) {
        return "capacity_" + ammoType.toLowerCase(Locale.ROOT);
    }

    /** Il tipo di palla di un potenziamento di capienza, oppure null se non lo e'. */
    private static String capacityType(String id) {
        return id.startsWith("capacity_") ? id.substring("capacity_".length()) : null;
    }

    /** Serve a riconoscere la nostra GUI tra tutti gli inventari. */
    public static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private final String launcherId;
        private int page;
        /** slot -> azione: close, prev, next oppure buy:<potenziamento>. */
        private final Map<Integer, String> actions = new HashMap<>();

        Holder(String launcherId, int page) {
            this.launcherId = launcherId;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final BlockMania plugin;

    public UpgradeManager(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ---------- livelli e valori ----------

    private NamespacedKey key(String id) {
        return new NamespacedKey(plugin, "upgrade_" + id);
    }

    public int getLevel(Player player, String id) {
        return player.getPersistentDataContainer().getOrDefault(key(id), PersistentDataType.INTEGER, 0);
    }

    private void setLevel(Player player, String id, int level) {
        player.getPersistentDataContainer().set(key(id), PersistentDataType.INTEGER, Math.max(0, level));
    }

    /** Per i comandi: imposta il livello (tra 0 e il massimo) e aggiorna i lanciapalle del giocatore. */
    public void setLevelAdmin(Player player, String id, int level) {
        setLevel(player, id, Math.min(level, maxLevel(id)));
        refreshLaunchers(player);
    }

    /** Per i comandi: riporta tutti i potenziamenti a 0. */
    public void resetLevels(Player player) {
        for (String id : ids()) {
            setLevel(player, id, 0);
        }
        refreshLaunchers(player);
    }

    // ---------- per UUID (profilo staff: anche col player offline, dati salvati e modifiche in coda, OfflinePdc) ----------

    public int getLevel(UUID target, String id) {
        Player p = Bukkit.getPlayer(target);
        return p != null ? getLevel(p, id) : OfflinePdc.get(plugin).getInt(target, "upgrade_" + id);
    }

    /** Come setLevelAdmin(Player...); offline il livello resta in coda fino al login. */
    public void setLevelAdmin(UUID target, String id, int level) {
        Player p = Bukkit.getPlayer(target);
        if (p != null) {
            setLevelAdmin(p, id, level);
            return;
        }
        OfflinePdc.get(plugin).setInt(target, "upgrade_" + id, Math.max(0, Math.min(level, maxLevel(id))));
    }

    /** Come resetLevels(Player); offline in coda fino al login. */
    public void resetLevels(UUID target) {
        Player p = Bukkit.getPlayer(target);
        if (p != null) {
            resetLevels(p);
            return;
        }
        for (String id : ids()) {
            OfflinePdc.get(plugin).setInt(target, "upgrade_" + id, 0);
        }
    }

    State stateOf(UUID target, String id) {
        Player p = Bukkit.getPlayer(target);
        if (p != null) {
            return stateOf(p, id);
        }
        OfflinePdc d = OfflinePdc.get(plugin);
        int level = getLevel(target, id);
        if (level >= maxLevel(id)) {
            return State.MAX;
        }
        // limiti tolti (/bm limits off) = chiave limits_off presente (Power.isLimited)
        boolean limited = !d.has(target, "limits_off");
        if (level >= levelCap(Math.max(1, d.getInt(target, "mine")), limited)) {
            return State.LOCKED;
        }
        return State.AVAILABLE;
    }

    String[] general(UUID target, int page, int pages) {
        Player p = Bukkit.getPlayer(target);
        if (p != null) {
            return general(p, page, pages);
        }
        PlayerCounters pc = plugin.getCounters();
        String ammoType = plugin.getConfig().getString("bossbar.ammo-type", "standardball");
        PlayerCounters.Item ammoItem;
        try {
            ammoItem = PlayerCounters.Item.valueOf(ammoType.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            ammoItem = PlayerCounters.Item.STANDARDBALL;
        }
        return new String[]{
                "%coin%", String.valueOf(pc == null ? 0 : pc.value(target, PlayerCounters.Item.COIN)),
                "%blockcoin%", String.valueOf(pc == null ? 0 : pc.value(target, PlayerCounters.Item.BLOCKCOIN)),
                "%shell%", String.valueOf(pc == null ? 0 : pc.value(target, PlayerCounters.Item.BLOCKSHELL)),
                "%shell_max%", String.valueOf(pc == null ? 0 : pc.max(target, PlayerCounters.Item.BLOCKSHELL)),
                "%ammo%", String.valueOf(pc == null ? 0 : pc.value(target, ammoItem)),
                "%mine%", String.valueOf(Math.max(1, OfflinePdc.get(plugin).getInt(target, "mine"))),
                "%page%", String.valueOf(page + 1),
                "%pages%", String.valueOf(pages)
        };
    }

    String[] upgradeValues(UUID target, String id, LauncherItem li, String[] general) {
        Player p = Bukkit.getPlayer(target);
        if (p != null) {
            return upgradeValues(p, id, li, general);
        }
        PlayerCounters pc = plugin.getCounters();
        int balance = 0;
        if (pc != null) {
            balance = switch (currency().toLowerCase(Locale.ROOT)) {
                case "blockcoin" -> pc.value(target, PlayerCounters.Item.BLOCKCOIN);
                case "blockshell" -> pc.value(target, PlayerCounters.Item.BLOCKSHELL);
                default -> pc.value(target, PlayerCounters.Item.COIN);
            };
        }
        return upgradeValues(getLevel(target, id), balance, id, li, general);
    }

    public int maxLevel(String id) {
        return Math.max(0, plugin.getConfig().getInt("upgrades." + id + ".max-level", 10));
    }

    private double perLevel(String id) {
        return plugin.getConfig().getDouble("upgrades." + id + ".per-level", 0);
    }

    /**
     * Costo per passare dal livello "level" al successivo. Si puo' forzare con upgrades.<id>.costs.<livello-nuovo>.
     * Con cost-growth (es. 1.06) il costo cresce in modo esponenziale: cost-base * cost-growth ^ livello.
     * Senza cost-growth cresce di cost-increase a ogni livello.
     */
    private int cost(String id, int level) {
        int forced = plugin.getConfig().getInt("upgrades." + id + ".costs." + (level + 1), -1);
        if (forced >= 0) {
            return forced;
        }
        double base = plugin.getConfig().getDouble("upgrades." + id + ".cost-base", 5);
        double growth = plugin.getConfig().getDouble("upgrades." + id + ".cost-growth", 0);
        double value;
        if (growth > 1) {
            value = base * Math.pow(growth, level);
        } else {
            value = base + plugin.getConfig().getDouble("upgrades." + id + ".cost-increase", 5) * level;
        }
        return (int) Math.max(0, Math.min(2_000_000_000d, Math.round(value)));
    }

    private String currency() {
        return plugin.getConfig().getString("upgrades.currency", "coin").toLowerCase(Locale.ROOT);
    }

    private int damageAt(int level, String ammoType) {
        return plugin.getAmmo().getDamage(ammoType) + (int) Math.round(level * perLevel("damage"));
    }

    private double cooldownAt(int level, double base) {
        double min = Math.min(base, plugin.getConfig().getDouble("upgrades.cooldown.min", 0.1));
        return Math.max(min, base - level * perLevel("cooldown"));
    }

    private double speedAt(int level, double base) {
        return base + level * perLevel("speed");
    }

    /** Blockshell in piu' che il giocatore puo' tenere grazie al potenziamento "capacity". */
    public int shellBonus(Player player) {
        return (int) Math.round(getLevel(player, "capacity") * perLevel("capacity"));
    }

    /** Palle in piu' di questo tipo che il giocatore puo' tenere grazie al suo potenziamento di capienza. */
    public int capacityBonus(Player player, String ammoType) {
        String id = capacityId(ammoType);
        return (int) Math.round(getLevel(player, id) * perLevel(id));
    }

    /** Danno reale delle palle di questo giocatore. */
    public int damage(Player player, String ammoType) {
        return damageAt(getLevel(player, "damage"), ammoType);
    }

    /** Ricarica reale (in secondi) di questo giocatore. */
    public double cooldown(Player player, double base) {
        return cooldownAt(getLevel(player, "cooldown"), base);
    }

    /** Velocita' reale delle palle di questo giocatore. */
    public double speed(Player player, double base) {
        return speedAt(getLevel(player, "speed"), base);
    }

    private String valueText(String id, int level, LauncherItem li) {
        if (id.equals("capacity")) {
            return String.valueOf(plugin.getAmmo().getShellMax() + (int) Math.round(level * perLevel(id)));
        }
        String capacityOf = capacityType(id);
        if (capacityOf != null) {
            return String.valueOf(plugin.getAmmo().getAmmoBaseMax(capacityOf)
                    + (int) Math.round(level * perLevel(id)));
        }
        return switch (id) {
            case "damage" -> String.valueOf(damageAt(level, li.ammoType()));
            case "cooldown" -> BlockMania.fmt(Math.round(cooldownAt(level, li.cooldownSeconds()) * 100) / 100.0);
            default -> BlockMania.fmt(Math.round(speedAt(level, li.speed()) * 100) / 100.0);
        };
    }

    // ---------- miniere ----------

    /** Livello massimo raggiungibile con la miniera attuale del giocatore (upgrades.mines). */
    private int levelCap(Player player) {
        return levelCap(plugin.getAmmo().getMine(player), plugin.getPower() == null || plugin.getPower().isLimited(player));
    }

    private int levelCap(int mine, boolean limited) {
        if (!limited) {
            return Integer.MAX_VALUE; // limitazioni tolte (/bm limits off): si puo' arrivare al massimo
        }
        ConfigurationSection mines = plugin.getConfig().getConfigurationSection("upgrades.mines");
        if (mines == null || mines.getKeys(false).isEmpty()) {
            return Integer.MAX_VALUE;
        }
        int bestMine = -1;
        int cap = Integer.MAX_VALUE;
        for (String key : mines.getKeys(false)) {
            try {
                int m = Integer.parseInt(key);
                if (m <= mine && m > bestMine) {
                    bestMine = m;
                    cap = mines.getInt(key);
                }
            } catch (NumberFormatException ignored) {
                // chiave non numerica: la salto
            }
        }
        return bestMine < 0 ? 0 : cap;
    }

    enum State { AVAILABLE, LOCKED, NONE, MAX }

    State stateOf(Player player, String id) {
        int level = getLevel(player, id);
        if (level >= maxLevel(id)) {
            return State.MAX;
        }
        if (level >= levelCap(player)) {
            return State.LOCKED;
        }
        return State.AVAILABLE;
    }

    // ---------- oggetti della GUI ----------

    static final String GUI = "upgrade-gui.";

    private Material material(String path, Material fallback) {
        Material m = Material.matchMaterial(plugin.getConfig().getString(path + ".material", fallback.name()));
        return m == null || !m.isItem() ? fallback : m;
    }

    /** Pannello di vetro con il modello (custom-model-data), il nome e la lore presi dal config. */
    ItemStack pane(String path, int fallbackCmd, String name, List<String> lore, String[] r, boolean hideTooltip) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        ItemStack stack = new ItemStack(material(path, Material.GLASS_PANE));
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt(path + ".cmd", fallbackCmd));
        if (hideTooltip) {
            meta.setHideTooltip(true);
        } else {
            meta.displayName(plugin.text(name, r));
            if (!lore.isEmpty()) {
                // nella lore %label% mostra il nome corto (es. "capacita'" senza il nome della palla)
                String[] loreR = shortLabels(r);
                List<Component> lines = new ArrayList<>();
                for (String line : lore) {
                    lines.add(plugin.text(line, loreR));
                }
                meta.lore(lines);
            }
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    /** Copia dei segnaposto dove %label% vale come %short%. */
    private static String[] shortLabels(String[] r) {
        String[] out = r.clone();
        String shortName = null;
        for (int i = 0; i + 1 < r.length; i += 2) {
            if (r[i].equals("%short%")) {
                shortName = r[i + 1];
            }
        }
        if (shortName != null) {
            for (int i = 0; i + 1 < out.length; i += 2) {
                if (out[i].equals("%label%")) {
                    out[i + 1] = shortName;
                }
            }
        }
        return out;
    }

    /** Pannello invisibile (modello 999). Con name/lore mostra il testo quando ci passi sopra. */
    ItemStack invisible(String name, List<String> lore, String[] r, boolean hideTooltip) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        return pane(GUI + "invisible", 999, name, lore, r, hideTooltip);
    }

    List<Integer> slotList(String path) {
        List<Integer> out = new ArrayList<>();
        var c = plugin.getConfig();
        if (c.isList(path)) {
            for (Integer i : c.getIntegerList(path)) {
                if (i >= 0 && i < SIZE) {
                    out.add(i);
                }
            }
        } else if (c.contains(path)) {
            int i = c.getInt(path);
            if (i >= 0 && i < SIZE) {
                out.add(i);
            }
        }
        return out;
    }

    List<String> orderedUpgrades() {
        List<String> all = ids();
        List<String> out = new ArrayList<>();
        for (String id : plugin.getConfig().getStringList(GUI + "order")) {
            String low = id.toLowerCase(Locale.ROOT);
            if (all.contains(low) && !out.contains(low)) {
                out.add(low);
            }
        }
        // i potenziamenti nuovi che non sono nella lista compaiono in fondo, da soli
        for (int i = 0; i < all.size(); i++) {
            String id = all.get(i);
            if (out.contains(id)) {
                continue;
            }
            // lo metto dopo il potenziamento che lo precede nell'ordine normale
            int at = out.size();
            for (int j = i - 1; j >= 0; j--) {
                int found = out.indexOf(all.get(j));
                if (found >= 0) {
                    at = found + 1;
                    break;
                }
            }
            out.add(at, id);
        }
        return out;
    }

    record Position(int icon, int button, List<Integer> extra) {
    }

    List<Position> positions() {
        List<Position> out = new ArrayList<>();
        for (Map<?, ?> map : plugin.getConfig().getMapList(GUI + "slots.positions")) {
            try {
                int icon = Integer.parseInt(String.valueOf(map.get("icon")));
                int button = Integer.parseInt(String.valueOf(map.get("button")));
                List<Integer> extra = new ArrayList<>();
                Object e = map.get("extra");
                if (e instanceof List<?> list) {
                    for (Object o : list) {
                        extra.add(Integer.parseInt(String.valueOf(o)));
                    }
                }
                out.add(new Position(icon, button, extra));
            } catch (NumberFormatException ignored) {
                // riga non valida: la salto
            }
        }
        return out;
    }

    int pageCount() {
        int perPage = Math.max(1, positions().size());
        return Math.max(1, (orderedUpgrades().size() + perPage - 1) / perPage);
    }

    private void put(Inventory inv, Holder holder, int slot, ItemStack item, String action) {
        if (slot < 0 || slot >= SIZE) {
            return;
        }
        inv.setItem(slot, item);
        if (action != null) {
            holder.actions.put(slot, action);
        } else {
            holder.actions.remove(slot);
        }
    }

    String[] general(Player player, int page, int pages) {
        AmmoManager ammo = plugin.getAmmo();
        String ammoType = plugin.getConfig().getString("bossbar.ammo-type", "standardball");
        return new String[]{
                "%coin%", String.valueOf(ammo.getCoin(player)),
                "%blockcoin%", String.valueOf(ammo.getBlockCoin(player)),
                "%shell%", String.valueOf(ammo.getShell(player)),
                "%shell_max%", String.valueOf(ammo.getShellMax(player)),
                "%ammo%", String.valueOf(ammo.getAmmo(player, ammoType)),
                "%mine%", String.valueOf(ammo.getMine(player)),
                "%page%", String.valueOf(page + 1),
                "%pages%", String.valueOf(pages)
        };
    }

    String[] upgradeValues(Player player, String id, LauncherItem li, String[] general) {
        return upgradeValues(getLevel(player, id), plugin.getAmmo().getBalance(player, currency()), id, li, general);
    }

    private String[] upgradeValues(int level, int balance, String id, LauncherItem li, String[] general) {
        int max = maxLevel(id);
        boolean maxed = level >= max;
        String path = GUI + "icons." + id;
        List<String> r = new ArrayList<>(List.of(general));
        r.addAll(List.of(
                "%label%", plugin.tiny(plugin.getConfig().getString("upgrades." + id + ".label", id)),
                "%short%", plugin.tiny(plugin.getConfig().getString("upgrades." + id + ".short",
                        plugin.getConfig().getString("upgrades." + id + ".label", id))),
                "%description%", plugin.tiny(plugin.getConfig().getString(path + ".description", "")),
                "%level%", String.valueOf(level),
                "%max%", String.valueOf(max),
                "%current%", valueText(id, level, li),
                "%next%", maxed ? "-" : valueText(id, level + 1, li),
                "%next_level%", String.valueOf(maxed ? level : level + 1),
                "%cost%", maxed ? "-" : String.valueOf(cost(id, level)),
                "%currency%", plugin.tiny(currency()),
                "%balance%", String.valueOf(balance)));
        return r.toArray(new String[0]);
    }

    private void fill(Inventory inv, Holder holder, Player player, LauncherItem li) {
        var c = plugin.getConfig();
        List<Position> positions = positions();
        List<String> upgrades = orderedUpgrades();
        int pages = pageCount();
        holder.page = Math.max(0, Math.min(holder.page, pages - 1));
        String[] general = general(player, holder.page, pages);

        holder.actions.clear();

        // chiudi, pagine, info
        for (int slot : slotList(GUI + "slots.close")) {
            put(inv, holder, slot, invisible(c.getString(GUI + "close.name", "&cchiudi"),
                    c.getStringList(GUI + "close.lore"), general, false), "close");
        }
        for (int slot : slotList(GUI + "slots.previous")) {
            put(inv, holder, slot, invisible(c.getString(GUI + "previous.name", "&7pagina precedente"),
                    c.getStringList(GUI + "previous.lore"), general, false), "prev");
        }
        for (int slot : slotList(GUI + "slots.next")) {
            put(inv, holder, slot, invisible(c.getString(GUI + "next.name", "&7pagina successiva"),
                    c.getStringList(GUI + "next.lore"), general, false), "next");
        }
        for (int slot : slotList(GUI + "slots.info")) {
            put(inv, holder, slot, invisible(c.getString(GUI + "info.name", "&6informazioni"),
                    c.getStringList(GUI + "info.lore"), general, false), null);
        }
        // gli slot della pagina (in mezzo alle frecce) restano invisibili e senza testo

        // potenziamenti
        for (int i = 0; i < positions.size(); i++) {
            Position pos = positions.get(i);
            int index = holder.page * positions.size() + i;
            if (index >= upgrades.size()) {
                // non esiste ancora un potenziamento: tasto grigio e icona vuota
                String[] r = general;
                String bp = GUI + "buttons.none";
                ItemStack none = pane(bp, 3, c.getString(bp + ".name", "&8in arrivo"), c.getStringList(bp + ".lore"), r, false);
                put(inv, holder, pos.button(), none, null);
                for (int extra : pos.extra()) {
                    put(inv, holder, extra, invisible(c.getString(bp + ".name", "&8in arrivo"),
                            c.getStringList(bp + ".lore"), r, false), null);
                }
                continue;
            }

            String id = upgrades.get(index);
            String[] r = upgradeValues(player, id, li, general);

            // icona del potenziamento: tutte le caratteristiche al livello che hai ora
            String ip = GUI + "icons." + id;
            List<String> iconLore = c.isList(ip + ".lore") ? c.getStringList(ip + ".lore")
                    : c.getStringList(GUI + "icon-lore");
            put(inv, holder, pos.icon(), pane(ip, 10, c.getString(ip + ".name", id), iconLore, r, false), null);

            // tasto: verde / rosso / grigio
            State state = stateOf(player, id);
            String key = switch (state) {
                case AVAILABLE -> "available";
                case LOCKED -> "locked";
                case MAX -> "maxed";
                default -> "none";
            };
            String bp = GUI + "buttons." + key;
            int defaultCmd = state == State.AVAILABLE ? 1 : (state == State.LOCKED || state == State.MAX) ? 2 : 3;
            String name = c.getString(bp + ".name", "livello %level%");
            List<String> lore = c.getStringList(bp + ".lore");
            String action = state == State.AVAILABLE || state == State.LOCKED || state == State.MAX ? "buy:" + id : null;
            put(inv, holder, pos.button(), pane(bp, defaultCmd, name, lore, r, false), action);
            for (int extra : pos.extra()) {
                put(inv, holder, extra, invisible(name, lore, r, false), action);
            }
        }
    }

    // ---------- titolo (con i numeri delle pagine) ----------

    /**
     * Titolo della GUI: title.text (qui di solito va lo sfondo disegnato del pack) e, dopo, i numeri
     * delle pagine (title.page.*) in una posizione fissa, con la loro ombra.
     */
    private Component title(int page, int pages) {
        return buildTitle(page, pages).build();
    }

    // ---------- nome della GUI centrato nella barra grigia in alto ----------

    /** Glifi del testo / dell'ombra della barra in alto (gli stessi del codice ticket: font default, U+F100 + carattere). */
    private static final char BAR_TEXT = '';
    private static final char BAR_SHADOW = '';
    /** Centro della barra (pixel immagine) e correzione IMG: identici a Tickets (centro 94, IMG -22). */
    private static final int BAR_CENTER = 94;
    private static final int BAR_IMG = -22;
    /** Larghezza massima del nome nella barra (interno barra ~126 px). */
    private static final int BAR_MAX_W = 120;

    private static String barSafe(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : (s == null ? "" : s.toUpperCase(Locale.ROOT)).toCharArray()) {
            sb.append(ch < 128 && Character.isLetterOrDigit(ch) ? ch : ' ');
        }
        return sb.toString().replaceAll(" +", " ").trim();
    }

    private static int barAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            total += (ch == ' ' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static String barLetters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && Character.isLetterOrDigit(ch) ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    /**
     * Scrive il nome della GUI centrato nella barra grigia in alto, con ombra (stesso sistema del codice dei ticket).
     * Prova i testi nell'ordine e usa il primo che sta nella barra; se nessuno ci sta tronca l'ultimo.
     * Da chiamare dopo lo sfondo (immagine a -15 con avanzamento 179).
     */
    static void barTitle(BlockMania plugin, GuiTitle g, String... candidates) {
        String text = null;
        for (String cand : candidates) {
            String s = barSafe(cand);
            if (!s.isEmpty() && barAdvance(s) <= BAR_MAX_W) {
                text = s;
                break;
            }
        }
        if (text == null) {
            text = candidates.length == 0 ? "" : barSafe(candidates[candidates.length - 1]);
            while (barAdvance(text) > BAR_MAX_W && text.length() > 1) {
                text = text.substring(0, text.length() - 1).trim();
            }
        }
        if (text.isEmpty()) {
            return;
        }
        int total = barAdvance(text);
        int st = BAR_CENTER - Math.max(0, total - 1) / 2;
        g.at(st + 1 + BAR_IMG, GuiTitle.shadowCode(plugin) + barLetters(text, BAR_SHADOW), "", total);
        g.at(st + BAR_IMG, "&f" + barLetters(text, BAR_TEXT), "", total);
    }

    private GuiTitle buildTitle(int page, int pages) {
        var c = plugin.getConfig();
        GuiTitle t = new GuiTitle(plugin);
        t.text(c.getString(GUI + "title.text", "&8potenziamenti"), c.getString(GUI + "title.font", ""),
                GUI + "title");
        barTitle(plugin, t, "POTENZIAMENTI");
        // il numero "N/M" c'e' SEMPRE (anche 1/1): se title.page.text e' vuoto si usa quello di default
        String pageRaw = c.getString(GUI + "title.page.text", "");
        if (pageRaw == null || pageRaw.isBlank()) {
            pageRaw = "%page%/%pages%";
        }
        String plain = BlockMania.stripCodes(pageRaw)
                .replace("%page%", String.valueOf(page + 1))
                .replace("%pages%", String.valueOf(Math.max(1, pages)))
                .replace("%slash%", "/");
        String set = c.getString(GUI + "title.page.set", "main");
        String shadowSet = c.getString(GUI + "title.page.shadow-set", "main-shadow");
        int center = c.getInt(GUI + "title.page.center", 73);
        int start = center - GuiTitle.widthOf(plugin, set, plain) / 2;
        t.number(start, set, shadowSet, c.getBoolean(GUI + "title.page.shadow", true), plain,
                c.getString(GUI + "title.page.font", ""));
        return t;
    }

    private static String codes(String text) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch < 32 || ch > 126) {
                sb.append(String.format("\\u%04x", (int) ch));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    /** Per /bm guidebug: mostra i valori che il plugin calcola per mettere i numeri delle pagine. */
    public List<String> debugTitle() {
        var c = plugin.getConfig();
        List<String> out = new ArrayList<>();
        String raw = c.getString(GUI + "title.text", "");
        ConfigurationSection w = c.getConfigurationSection(GUI + "title.widths");
        out.add("&etitle.text = &f" + codes(raw));
        out.add("&ewidths = &f" + (w == null ? "NON TROVATO" : w.getKeys(false).stream()
                .map(k -> codes(k) + "=" + w.getInt(k)).toList()));
        GuiTitle t = new GuiTitle(plugin).text(raw, "", GUI + "title");
        out.add("&eavanzamento del titolo = &f" + t.cursor());
        out.add("&egruppo glyphs.main = &f" + codes(c.getString("glyphs.main", "")));
        out.add("&ecenter = &f" + c.getInt(GUI + "title.page.center", 73));
        return out;
    }

    // ------------------------------------------------------------------
    //  GUI NUOVA (G4, docs/proposte/lanciapalle_gui): stesso scheletro della pagina Ricompense.
    //  8 potenziamenti = 8 righe (5 a sinistra, 3 a destra): icona + barra a 7 tacche + cella LVL.
    //  Ogni potenziamento e' una cella di 4 slot nella riga 1 + i % 5 (colonne 0-3 a sinistra, 5-8 a destra); le righe
    //  senza potenziamento (divieto velato nello sfondo) hanno slot invisibili senza azione.
    // ------------------------------------------------------------------

    static final int GUI_PER_PAGE = 10;
    /** Tacche e numeri del livello: stessi glifi della pagina Ricompense (font default, E900 tacche, E500 cifre). */
    private static final char TICK_BASE = '\ue900';
    private static final int[] TICK_X = {35, 125};
    private static final int[] LVL_CX = {76, 166};
    private static final int NEW_RED = 0xFF5555;
    private static final int NEW_GREEN = 0x55FF55;

    int guiPages() {
        return Math.max(1, (orderedUpgrades().size() + GUI_PER_PAGE - 1) / GUI_PER_PAGE);
    }

    /** Slot della cella i-esima (4 slot): riga 1 + i%5, colonne 0-3 (i < 5) oppure 5-8. */
    static int[] cellSlots(int i) {
        int row = 1 + i % 5;
        int c0 = i < 5 ? 0 : 5;
        return new int[]{row * 9 + c0, row * 9 + c0 + 1, row * 9 + c0 + 2, row * 9 + c0 + 3};
    }

    /** Tacche accese: ceil(livello * 7 / massimo), 0 se livello 0. */
    static int tickCount(int level, int max) {
        if (max <= 0 || level <= 0) {
            return 0;
        }
        return Math.min(7, (level * 7 + max - 1) / max);
    }

    /** Sfondo nuovo + tacche e numeri dei livelli di target (anche offline); usato dalla GUI e dalla GUI staff del profilo. */
    void drawNewBase(GuiTitle t, UUID target, int page) {
        GnUi.glyph(t, "potenz.bg");
        List<String> upgrades = orderedUpgrades();
        for (int i = 0; i < GUI_PER_PAGE; i++) {
            int index = page * GUI_PER_PAGE + i;
            if (index >= upgrades.size()) {
                break;
            }
            String id = upgrades.get(index);
            int level = getLevel(target, id);
            int max = maxLevel(id);
            int row = 1 + i % 5;
            int side = i < 5 ? 0 : 1;
            int n = tickCount(level, max);
            if (n > 0) {
                int color = n <= 2 ? 0 : n <= 5 ? 1 : 2;
                StringBuilder sb = new StringBuilder("&f");
                for (int k = 0; k < n; k++) {
                    sb.append((char) (TICK_BASE + 0x10 * color + (row - 1)));
                }
                t.at(TICK_X[side] + GnUi.IMG, sb.toString(), "", 4 * n);
            }
            State st = stateOf(target, id);
            int rgb = st == State.MAX ? NEW_GREEN : st == State.LOCKED ? NEW_RED : 0xFFFFFF;
            String set = "lvl" + row;
            String text = String.valueOf(level);
            int start = LVL_CX[side] + GnUi.IMG - GuiTitle.widthOf(plugin, set, text) / 2;
            String shadow = String.format("&#%02X%02X%02X", ((rgb >> 16) & 255) / 4, ((rgb >> 8) & 255) / 4, (rgb & 255) / 4);
            t.at(start + 1, shadow + GuiTitle.glyphs(plugin, set + "-shadow", text), "");
            t.at(start, String.format("&#%06X", rgb) + GuiTitle.glyphs(plugin, set, text), "");
        }
    }

    private Component guiTitle(Player player, int page, int pages) {
        var c = plugin.getConfig();
        GuiTitle t = new GuiTitle(plugin);
        drawNewBase(t, player.getUniqueId(), page);
        // titolo e numero pagina con la convenzione del titolo normale (cursore 7 px indietro)
        t.atComponent(t.cursor(), Component.empty(), -7);
        barTitle(plugin, t, "POTENZIAMENTI");
        String plain = (page + 1) + "/" + Math.max(1, pages);
        String set = c.getString(GUI + "title.page.set", "main");
        String shadowSet = c.getString(GUI + "title.page.shadow-set", "main-shadow");
        int center = c.getInt(GUI + "title.page.center", 73);
        int start = center - GuiTitle.widthOf(plugin, set, plain) / 2;
        t.number(start, set, shadowSet, c.getBoolean(GUI + "title.page.shadow", true), plain,
                c.getString(GUI + "title.page.font", ""));
        return t.build();
    }

    private void fillNew(Inventory inv, Holder holder, Player player, LauncherItem li) {
        var c = plugin.getConfig();
        List<String> upgrades = orderedUpgrades();
        int pages = guiPages();
        holder.page = Math.max(0, Math.min(holder.page, pages - 1));
        String[] general = general(player, holder.page, pages);
        holder.actions.clear();
        inv.clear();
        for (int slot : slotList(GUI + "slots.close")) {
            put(inv, holder, slot, invisible(c.getString(GUI + "close.name", "&cchiudi"),
                    c.getStringList(GUI + "close.lore"), general, false), "close");
        }
        for (int slot : slotList(GUI + "slots.previous")) {
            put(inv, holder, slot, invisible(c.getString(GUI + "previous.name", "&7pagina precedente"),
                    c.getStringList(GUI + "previous.lore"), general, false), "prev");
        }
        for (int slot : slotList(GUI + "slots.next")) {
            put(inv, holder, slot, invisible(c.getString(GUI + "next.name", "&7pagina successiva"),
                    c.getStringList(GUI + "next.lore"), general, false), "next");
        }
        for (int slot : slotList(GUI + "slots.info")) {
            put(inv, holder, slot, invisible(c.getString(GUI + "info.name", "&6informazioni"),
                    c.getStringList(GUI + "info.lore"), general, false), null);
        }
        for (int i = 0; i < GUI_PER_PAGE; i++) {
            int index = holder.page * GUI_PER_PAGE + i;
            if (index >= upgrades.size()) {
                continue;   // riga senza potenziamento: slot invisibili e senza azione (il divieto e' nello sfondo)
            }
            String id = upgrades.get(index);
            String[] r = upgradeValues(player, id, li, general);
            State state = stateOf(player, id);
            String key = switch (state) {
                case AVAILABLE -> "available";
                case LOCKED -> "locked";
                case MAX -> "maxed";
                default -> "none";
            };
            String bp = GUI + "buttons." + key;
            List<String> lore = new ArrayList<>();
            String desc = c.getString(GUI + "icons." + id + ".description", "");
            if (desc != null && !desc.isBlank()) {
                lore.add("&7%description%");
                lore.add("");
            }
            lore.addAll(c.getStringList(bp + ".lore"));
            String name = c.getString(GUI + "icons." + id + ".name", id);
            String action = state == State.NONE ? null : "buy:" + id;
            for (int slot : cellSlots(i)) {
                put(inv, holder, slot, invisible(name + " &8| " + c.getString(bp + ".name", "livello %level%"), lore, r, false), action);
            }
        }
    }

    // ---------- aprire e usare la GUI ----------

    public void open(Player player, LauncherItem li) {
        open(player, li, 0);
    }

    private void open(Player player, LauncherItem li, int page) {
        open(player, li, page, true);
    }

    private void open(Player player, LauncherItem li, int page, boolean sound) {
        Holder holder = new Holder(li.id(), page);
        int pages = guiPages();
        holder.page = Math.max(0, Math.min(page, pages - 1));
        Inventory inv = Bukkit.createInventory(holder, SIZE, guiTitle(player, holder.page, pages));
        holder.inventory = inv;
        fillNew(inv, holder, player, li);
        player.openInventory(inv);
        if (sound) {
            plugin.playConfiguredSound(player.getLocation(), "upgrades.gui.sounds.open");
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true); // dentro la GUI non si puo' spostare niente
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory clicked = event.getClickedInventory();
        if (clicked == null || !(clicked.getHolder() instanceof Holder)) {
            return;
        }

        LauncherItem li = plugin.getItem(holder.launcherId);
        if (li == null) {
            player.closeInventory();
            return;
        }

        String action = holder.actions.get(event.getSlot());
        if (action == null) {
            return;
        }
        GuiSound.click(plugin, player);
        int pages = guiPages();
        switch (action) {
            case "close" -> player.closeInventory();
            case "prev" -> {
                if (holder.page > 0) {
                    plugin.playConfiguredSound(player.getLocation(), "upgrades.gui.sounds.page");
                    open(player, li, holder.page - 1);
                }
            }
            case "next" -> {
                if (holder.page < pages - 1) {
                    plugin.playConfiguredSound(player.getLocation(), "upgrades.gui.sounds.page");
                    open(player, li, holder.page + 1);
                }
            }
            default -> {
                if (action.startsWith("buy:")) {
                    buy(player, action.substring(4), li, holder);
                }
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    private void buy(Player player, String id, LauncherItem li, Holder holder) {
        String label = plugin.tiny(plugin.getConfig().getString("upgrades." + id + ".label", id));
        int level = getLevel(player, id);

        if (level >= maxLevel(id)) {
            plugin.sendDefault(player, "upgrade-deny-max", "%upgrade% è già al livello massimo (%level%/%max%): non c'è altro da potenziare.",
                    "%upgrade%", label, "%level%", String.valueOf(level), "%max%", String.valueOf(maxLevel(id)));
            plugin.playConfiguredSound(player.getLocation(), "upgrades.gui.sounds.error");
            return;
        }
        if (level >= levelCap(player)) {
            plugin.sendDefault(player, "upgrade-deny-locked", "Non puoi potenziare %upgrade%: è bloccato al livello %level%. Per salire devi prima sbloccare la miniera successiva (limite attuale %cap%).",
                    "%upgrade%", label, "%level%", String.valueOf(level), "%cap%", String.valueOf(levelCap(player)));
            plugin.playConfiguredSound(player.getLocation(), "upgrades.gui.sounds.error");
            return;
        }

        int price = cost(id, level);
        AmmoManager ammo = plugin.getAmmo();
        int balance = ammo.getBalance(player, currency());
        if (balance < price) {
            plugin.sendDefault(player, "upgrade-deny-funds", "Non puoi potenziare %upgrade%: ti mancano %missing% %currency% (costa %cost%, ne hai %balance%).",
                    "%upgrade%", label, "%missing%", String.valueOf(price - balance),
                    "%cost%", String.valueOf(price), "%balance%", String.valueOf(balance),
                    "%currency%", plugin.tiny(currency()));
            plugin.playConfiguredSound(player.getLocation(), "upgrades.gui.sounds.error");
            return;
        }

        ammo.setBalance(player, currency(), balance - price);
        if (currency().equalsIgnoreCase("coin") && plugin.getRewards() != null) {
            plugin.getRewards().onSpend(player, price);
        }
        setLevel(player, id, level + 1);
        plugin.getMovements().record(player.getUniqueId(), MovementLog.Type.UPGRADE,
                "Ha comprato il potenziamento " + id + " al livello " + (level + 1) + " (" + price + ")");
        plugin.send(player, "upgrade-bought",
                "%upgrade%", label, "%level%", String.valueOf(level + 1),
                "%cost%", String.valueOf(price), "%currency%", plugin.tiny(currency()));
        plugin.playConfiguredSound(player.getLocation(), "upgrades.gui.sounds.success");

        open(player, li, holder.page, false);   // il titolo (tacche e livello) cambia: si riapre
        refreshLaunchers(player);
    }

    /** Rifa nome e lore dei lanciapalle che il giocatore ha addosso, con i valori potenziati. */
    public void refreshLaunchers(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || !item.hasItemMeta()) {
                continue;
            }
            String id = item.getItemMeta().getPersistentDataContainer()
                    .get(plugin.getItemKey(), PersistentDataType.STRING);
            LauncherItem li = plugin.getItem(id);
            if (li == null) {
                continue;
            }
            ItemStack fresh = plugin.createItem(li, player);
            fresh.setAmount(item.getAmount());
            if (plugin.getGlobalSearch() != null) {
                plugin.getGlobalSearch().copyCode(item, fresh);   // Global Search: il lanciapalle rifatto tiene il suo codice
            }
            if (player.isSneaking() && i == inv.getHeldItemSlot()) {
                plugin.applyModel(fresh, li, true);
            }
            inv.setItem(i, fresh);
        }
        if (plugin.getFpv() != null) {
            plugin.getFpv().resync(player); // rimette cmd/animazione del nuovo modello all'oggetto rifatto
        }
    }
}
