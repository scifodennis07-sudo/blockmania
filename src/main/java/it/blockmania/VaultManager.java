package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * DEPOSITO (/deposito, /deposit, /vault): dati e API. Ogni player ha fino a "deposito.pages" vault (pagine) da 36 slot; quanti ne
 * puo' usare dipende dal grado (config deposito.ranks: player 0, vip 1, mvp 2, deluxe 3, elite 4, royal 5). Le pagine non possedute
 * restano visibili (BLOCCATO) ma vuote e non cliccabili; gli oggetti gia' dentro restano salvati e tornano se il grado torna.
 * Persistenza: plugins/BlockMania/vaults.yml (stesso stile di special-ranks.yml), ogni slot = ItemStack.serializeAsBytes in base64;
 * funziona anche con il player offline. Da usare dal thread principale.
 * API per le altre funzioni (ricompense...): {@link #deposit(UUID, ItemStack)} e {@link #giveOrDeposit(Player, ItemStack)}.
 */
public final class VaultManager {

    public static final int SLOTS = 36;
    /** Gradi in ordine crescente: il VIP esiste gia' in SpecialRanks, gli altri sono permessi blockmania.vault.<grado>. */
    public static final List<String> RANKS = List.of("vip", "mvp", "deluxe", "elite", "royal");

    /** Dati di un player: pagine di 36 ItemStack (null = vuoto), grado salvato (serve per vedere il player offline), consegne nuove. */
    static final class Data {
        int granted;
        int pending;
        final Map<Integer, ItemStack[]> pages = new HashMap<>();
        /** Slot illeggibili (oggetto di un'altra versione): si riscrivono uguali finche' lo slot non viene toccato. pagina*100+slot -> base64. */
        final Map<Integer, String> unreadable = new HashMap<>();

        ItemStack[] page(int n) {
            return pages.computeIfAbsent(n, k -> new ItemStack[SLOTS]);
        }
    }

    private final BlockMania plugin;
    private final File file;
    private final Map<UUID, Data> data = new LinkedHashMap<>();
    private VaultGui gui;
    private boolean dirty;
    private BukkitTask saver;

    public VaultManager(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "vaults.yml");
        load();
    }

    void setGui(VaultGui gui) {
        this.gui = gui;
    }

    public void start() {
        saver = Bukkit.getScheduler().runTaskTimer(plugin, this::saveIfDirty, 200L, 200L);
    }

    public void stop() {
        if (saver != null) {
            saver.cancel();
            saver = null;
        }
        if (gui != null) {
            gui.flushAll();
        }
        saveNow();
    }

    // ------------------------------------------------------------------ config

    /** Numero di vault (pagine) mostrati a tutti, 1..9. */
    public int pages() {
        return Math.max(1, Math.min(9, plugin.getConfig().getInt("deposito.pages", 5)));
    }

    /** Vault concessi dal grado indicato (player, vip, mvp, deluxe, elite, royal). */
    public int countOf(String rank) {
        int def = rank.equals("player") ? 0 : RANKS.indexOf(rank) + 1;
        return Math.max(0, plugin.getConfig().getInt("deposito.ranks." + rank, def));
    }

    // ------------------------------------------------------------------ gradi

    /** Quanti vault puo' usare il player: online dai permessi/VIP, offline dall'ultimo valore salvato (o da Vault se c'e'). */
    public int allowed(UUID id) {
        Player p = Bukkit.getPlayer(id);
        Data d = data.get(id);
        int n;
        if (p != null) {
            n = compute(id, p::hasPermission);
        } else {
            Integer viaVault = offlineViaVault(id);
            if (viaVault != null) {
                n = viaVault;
            } else {
                return d == null ? 0 : Math.min(d.granted, pages());
            }
        }
        n = Math.min(n, pages());
        if ((d == null && n > 0) || (d != null && d.granted != n)) {
            data(id).granted = n;
            dirty = true;
        }
        return n;
    }

    private interface Perm {
        boolean has(String node);
    }

    private int compute(UUID id, Perm perm) {
        int best = countOf("player");
        for (String r : RANKS) {
            boolean has = perm.has("blockmania.vault." + r);
            if (r.equals(SpecialRanks.of(plugin).vipOf(id))) {
                has = true;   // il grado VIP di SpecialRanks (anche a tempo) vale come il permesso del grado
            }
            if (has) {
                best = Math.max(best, countOf(r));
            }
        }
        return best;
    }

    /** Permessi del player offline via Vault (Permission) se e' installato con un plugin di permessi; altrimenti null. */
    private Integer offlineViaVault(UUID id) {
        try {
            Class<?> perms = Class.forName("net.milkbowl.vault.permission.Permission");
            @SuppressWarnings({"unchecked", "rawtypes"})
            var reg = Bukkit.getServicesManager().getRegistration((Class) perms);
            if (reg == null) {
                return null;
            }
            Object provider = reg.getProvider();
            var m = perms.getMethod("playerHas", String.class, OfflinePlayer.class, String.class);
            OfflinePlayer op = Bukkit.getOfflinePlayer(id);
            return compute(id, node -> {
                try {
                    return (boolean) m.invoke(provider, (String) null, op, node);
                } catch (ReflectiveOperationException ex) {
                    return false;
                }
            });
        } catch (ClassNotFoundException | NoSuchMethodException | RuntimeException ex) {
            return null;
        }
    }

    // ------------------------------------------------------------------ dati

    Data data(UUID id) {
        return data.computeIfAbsent(id, k -> new Data());
    }

    Data dataOrNull(UUID id) {
        return data.get(id);
    }

    void markDirty() {
        dirty = true;
    }

    /** Oggetti in un vault (0 = primo). */
    public int used(UUID id, int page) {
        Data d = data.get(id);
        if (d == null) {
            return 0;
        }
        ItemStack[] p = d.pages.get(page);
        int n = 0;
        if (p != null) {
            for (ItemStack it : p) {
                if (it != null && !it.getType().isAir()) {
                    n++;
                }
            }
        }
        return n;
    }

    public int pending(UUID id) {
        Data d = data.get(id);
        return d == null ? 0 : d.pending;
    }

    void clearPending(UUID id) {
        Data d = data.get(id);
        if (d != null && d.pending != 0) {
            d.pending = 0;
            dirty = true;
        }
    }

    // ------------------------------------------------------------------ API per le altre funzioni

    /** True se l'oggetto starebbe TUTTO nei vault sbloccati del player. */
    public boolean canDeposit(UUID id, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return true;
        }
        int open = allowed(id);
        if (open <= 0) {
            return false;
        }
        if (gui != null) {
            gui.sync(id);
        }
        Data d = data.get(id);
        int max = Math.max(1, item.getMaxStackSize());
        long free = 0;
        for (int pg = 0; pg < open; pg++) {
            ItemStack[] p = d == null ? null : d.pages.get(pg);
            for (int s = 0; s < SLOTS; s++) {
                ItemStack cur = p == null ? null : p[s];
                if (cur == null || cur.getType().isAir()) {
                    if (d == null || !d.unreadable.containsKey(pg * 100 + s)) {
                        free += max;
                    }
                } else if (cur.isSimilar(item)) {
                    free += Math.max(0, max - cur.getAmount());
                }
            }
        }
        return free >= item.getAmount();
    }

    /**
     * Mette l'oggetto nel primo vault sbloccato con spazio (prima completa le pile uguali). TUTTO o niente: se non c'e' posto per tutto
     * non cambia nulla e torna false (chi chiama lo lascia cadere / lo tiene dov'e'). Funziona anche con il player offline.
     * Segna la consegna come "pending" (il player la vede nel deposito) senza avvisarlo: per l'avviso usa {@link #giveOrDeposit}.
     */
    public boolean deposit(UUID id, ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return true;
        }
        if (!canDeposit(id, item)) {
            return false;
        }
        if (gui != null) {
            gui.sync(id);
        }
        Data d = data(id);
        int open = Math.min(allowed(id), pages());
        int max = Math.max(1, item.getMaxStackSize());
        int rem = item.getAmount();
        for (int pass = 0; pass < 2 && rem > 0; pass++) {
            for (int pg = 0; pg < open && rem > 0; pg++) {
                ItemStack[] p = d.page(pg);
                for (int s = 0; s < SLOTS && rem > 0; s++) {
                    ItemStack cur = p[s];
                    if (pass == 0 && cur != null && !cur.getType().isAir() && cur.isSimilar(item) && cur.getAmount() < max) {
                        int add = Math.min(rem, max - cur.getAmount());
                        cur.setAmount(cur.getAmount() + add);
                        rem -= add;
                    } else if (pass == 1 && (cur == null || cur.getType().isAir()) && !d.unreadable.containsKey(pg * 100 + s)) {
                        ItemStack put = item.clone();
                        put.setAmount(Math.min(rem, max));
                        p[s] = put;
                        rem -= put.getAmount();
                    }
                }
            }
        }
        d.pending++;
        dirty = true;
        if (gui != null) {
            gui.refresh(id);
        }
        return true;
    }

    /**
     * Consegna un oggetto al player: prima nell'inventario; se e' pieno nel DEPOSITO (pending, con avviso); se manca anche li' cade a terra
     * (come prima). Torna true se l'oggetto e' finito nel deposito.
     */
    public boolean giveOrDeposit(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Map<Integer, ItemStack> left = player.getInventory().addItem(item.clone());
        boolean toVault = false;
        for (ItemStack rest : left.values()) {
            if (deposit(player.getUniqueId(), rest)) {
                toVault = true;
            } else {
                player.getWorld().dropItemNaturally(player.getLocation(), rest);
            }
        }
        if (toVault) {
            player.sendMessage(plugin.text(plugin.getConfig().getString("deposito.messages.pending",
                    "&6DEPOSITO: &fHai l'inventario pieno, quindi l'oggetto è stato messo nel tuo deposito (scrivi /deposito per ritirarlo).")));
        }
        return toVault;
    }

    // ------------------------------------------------------------------ Global Search (sola lettura / sostituzione di un oggetto)

    /** Visitatore degli oggetti salvati (Global Search). */
    public interface Visitor {
        void item(UUID owner, int page, int slot, ItemStack item);
    }

    /** Passa tutti gli oggetti salvati nei vault (non quelli aperti in una GUI: li' valgono i dati dell'ultima sincronizzazione). */
    public void forEachStored(Visitor v) {
        for (Map.Entry<UUID, Data> e : new java.util.ArrayList<>(data.entrySet())) {
            for (Map.Entry<Integer, ItemStack[]> pe : new java.util.ArrayList<>(e.getValue().pages.entrySet())) {
                ItemStack[] arr = pe.getValue();
                for (int s = 0; s < arr.length; s++) {
                    ItemStack it = arr[s];
                    if (it != null && !it.getType().isAir()) {
                        v.item(e.getKey(), pe.getKey(), s, it);
                    }
                }
            }
        }
    }

    /** Sostituisce (o toglie, newItem null) un oggetto del vault. */
    public void replaceStored(UUID owner, int page, int slot, ItemStack newItem) {
        Data d = data.get(owner);
        ItemStack[] arr = d == null ? null : d.pages.get(page);
        if (arr == null || slot < 0 || slot >= arr.length) {
            return;
        }
        if (gui != null) {
            gui.sync(owner);
        }
        arr[slot] = newItem;
        dirty = true;
        if (gui != null) {
            gui.refresh(owner);
        }
    }

    // ------------------------------------------------------------------ persistenza

    private static String enc(ItemStack it) {
        return Base64.getEncoder().encodeToString(it.serializeAsBytes());
    }

    private void load() {
        data.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection ps = y.getConfigurationSection("players");
        if (ps == null) {
            return;
        }
        for (String k : ps.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(k);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("vaults.yml: uuid non valido " + k);
                continue;
            }
            ConfigurationSection sec = ps.getConfigurationSection(k);
            if (sec == null) {
                continue;
            }
            Data d = new Data();
            d.granted = sec.getInt("granted", 0);
            d.pending = sec.getInt("pending", 0);
            ConfigurationSection vs = sec.getConfigurationSection("vaults");
            if (vs != null) {
                for (String pk : vs.getKeys(false)) {
                    ConfigurationSection pg = vs.getConfigurationSection(pk);
                    int pn;
                    try {
                        pn = Integer.parseInt(pk);
                    } catch (NumberFormatException ex) {
                        continue;
                    }
                    if (pg == null || pn < 0 || pn >= 20) {
                        continue;
                    }
                    for (String sk : pg.getKeys(false)) {
                        try {
                            int sn = Integer.parseInt(sk);
                            String b64 = pg.getString(sk, "");
                            if (sn < 0 || sn >= SLOTS || b64.isEmpty()) {
                                continue;
                            }
                            try {
                                d.page(pn)[sn] = ItemStack.deserializeBytes(Base64.getDecoder().decode(b64));
                            } catch (RuntimeException ex) {
                                d.unreadable.put(pn * 100 + sn, b64);
                                plugin.getLogger().warning("vaults.yml: oggetto illeggibile " + k + " vault " + pn + " slot " + sn + " (resta salvato)");
                            }
                        } catch (NumberFormatException ex) {
                            // chiave non valida: salto
                        }
                    }
                }
            }
            data.put(id, d);
        }
    }

    private String snapshot() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Data> e : data.entrySet()) {
            Data d = e.getValue();
            String base = "players." + e.getKey();
            y.set(base + ".granted", d.granted);
            y.set(base + ".pending", d.pending);
            for (Map.Entry<Integer, ItemStack[]> pe : d.pages.entrySet()) {
                for (int s = 0; s < SLOTS; s++) {
                    ItemStack it = pe.getValue()[s];
                    if (it != null && !it.getType().isAir()) {
                        y.set(base + ".vaults." + pe.getKey() + "." + s, enc(it));
                    }
                }
            }
            for (Map.Entry<Integer, String> u : d.unreadable.entrySet()) {
                int pg = u.getKey() / 100;
                int s = u.getKey() % 100;
                if (y.get(base + ".vaults." + pg + "." + s) == null) {
                    y.set(base + ".vaults." + pg + "." + s, u.getValue());
                }
            }
        }
        return y.saveToString();
    }

    private synchronized void write(String content) {
        try {
            plugin.getDataFolder().mkdirs();
            File tmp = new File(plugin.getDataFolder(), "vaults.yml.tmp");
            Files.writeString(tmp.toPath(), content, StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "vaults.yml: salvataggio non riuscito", ex);
        }
    }

    /** Salva (in background) se qualcosa e' cambiato: il testo si prepara sul thread principale, la scrittura e' asincrona. */
    void saveIfDirty() {
        if (!dirty) {
            return;
        }
        if (gui != null) {
            gui.flushAll();
        }
        dirty = false;
        String content = snapshot();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(content));
    }

    public void saveNow() {
        dirty = false;
        write(snapshot());
    }
}
