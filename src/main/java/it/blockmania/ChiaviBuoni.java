package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * CHIAVI, BUONI e ASSEGNI del profilo (pagina 2): ITEM veri che il player usa col tasto destro, piu' il "conto" di quanti ne possiede
 * (chiavi.yml: players.&lt;uuid&gt;.{chiavi,buoni,assegni}.&lt;tipo&gt; = quantita', anche per i player offline).
 * <ul>
 * <li>Lo staff li AGGIUNGE al conto: /adminmania items conto &lt;chiave|buono|assegno&gt; &lt;tipo&gt; [n] [nick] (n negativo = toglie).</li>
 * <li>Il conto si trasforma in ITEM: popup del profilo (DAI) o /chiavi, /buoni, /assegni ritira &lt;tipo&gt; [n].
 * Consegna: inventario, se pieno DEPOSITO (VaultManager), se manca anche li' a terra; player offline: solo deposito.</li>
 * <li>CHIAVE: tasto destro = si consuma, premio PLACEHOLDER da config (chiavi.&lt;tipo&gt;.premio: coin, blockcoin, vip-giorni, comandi).</li>
 * <li>BUONO: ogni item ha un ID univoco (PDC) registrato in chiavi.yml (buoni-emessi); si incassa una sola volta (il registro segna "usato"):
 * una copia dell'item (duplicazione) viene ritirata senza premio.</li>
 * <li>ASSEGNO: i 7 assegni delle ricompense (Rewards); qui in piu' il valore fisso per coin / blockcoin.</li>
 * </ul>
 * Tutto sul thread principale.
 */
public final class ChiaviBuoni implements Listener, CommandExecutor, TabCompleter {

    public static final String CHIAVI = "chiavi";
    public static final String BUONI = "buoni";
    public static final String ASSEGNI = "assegni";
    public static final List<String> KEY_TYPES = List.of("comune", "rara", "epica", "mitica");
    /** Celle del popup buoni (il popup e' disegnato per 5: i 5 gradi VIP). */
    public static final int BUONI_MAX = 5;
    /** Durate dei buoni VIP in giorni (0 = permanente), nell'ordine dei 4 pulsanti del popup. */
    public static final int[] BUONI_DURATE = {7, 14, 30, 0};
    /** custom_model_data del primo buono-grado (pack: items/stick.json, buono_grado_<grado>); gli altri seguono l'ordine dei gradi. */
    public static final int BUONO_GRADO_CMD = 6120;

    /** Un buono VIP: grado (vip..royal) e giorni (0 = permanente). */
    public record Voucher(String grade, int days) {
    }

    /** Id del tipo di un buono-grado: "vip-7g", "royal-perm". */
    public static String voucherType(String grade, int days) {
        return VipGrades.normalize(grade) + "-" + (days <= 0 ? "perm" : days + "g");
    }

    /** Legge un id "vip-7g" / "royal-perm"; null se non e' un buono-grado (es. i vecchi buoni coin della config). */
    public static Voucher parseVoucher(String type) {
        if (type == null) {
            return null;
        }
        int i = type.lastIndexOf('-');
        if (i <= 0) {
            return null;
        }
        String g = type.substring(0, i).toLowerCase(Locale.ROOT);
        String d = type.substring(i + 1).toLowerCase(Locale.ROOT);
        if (!VipGrades.ALL.contains(g)) {
            return null;
        }
        if (d.equals("perm")) {
            return new Voucher(g, 0);
        }
        if (d.endsWith("g")) {
            try {
                int n = Integer.parseInt(d.substring(0, d.length() - 1));
                for (int ok : BUONI_DURATE) {
                    if (ok == n && n > 0) {
                        return new Voucher(g, n);
                    }
                }
            } catch (NumberFormatException ignored) {
                // non e' un numero: non e' un buono-grado
            }
        }
        return null;
    }

    /** "7 giorni" / "permanente". */
    public static String durationText(int days) {
        return days <= 0 ? "permanente" : days + " giorni";
    }
    /** Pezzi massimi che un solo clic / comando trasforma in item. */
    public static final int MAX_PER_CLICK = 256;
    private static final long DAY_MS = 86_400_000L;

    private final BlockMania plugin;
    private final File file;
    private YamlConfiguration yml;
    private boolean dirty;
    private BukkitTask task;
    private final NamespacedKey keyTipo;
    private final NamespacedKey vouchId;
    private final NamespacedKey vouchTipo;

    public ChiaviBuoni(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "chiavi.yml");
        this.keyTipo = new NamespacedKey(plugin, "chiave");
        this.vouchId = new NamespacedKey(plugin, "buono_id");
        this.vouchTipo = new NamespacedKey(plugin, "buono_tipo");
    }

    public void start() {
        yml = YamlConfiguration.loadConfiguration(file);
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (dirty) {
                dirty = false;
                String data = yml.saveToString();
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(data));
            }
        }, 200L, 200L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
        }
        if (yml != null) {
            write(yml.saveToString());
        }
    }

    private synchronized void write(String data) {
        try {
            plugin.getDataFolder().mkdirs();
            java.nio.file.Files.writeString(file.toPath(), data);
        } catch (IOException e) {
            plugin.getLogger().warning("chiavi.yml: " + e.getMessage());
        }
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    // ------------------------------------------------------------------ conto (quantita' possedute)

    /** Tipi di una categoria, nell'ordine dei popup. */
    public List<String> types(String cat) {
        switch (cat) {
            case CHIAVI:
                return KEY_TYPES;
            case ASSEGNI:
                return plugin.getRewards().chequeTypes();
            default:
                return VOUCHER_TYPES;
        }
    }

    /** I 20 buoni-grado: 5 gradi x 4 durate (i vecchi buoni coin della config restano incassabili ma non si danno piu'). */
    private static final List<String> VOUCHER_TYPES = buildVoucherTypes();

    private static List<String> buildVoucherTypes() {
        List<String> out = new ArrayList<>();
        for (String g : VipGrades.ALL) {
            for (int d : BUONI_DURATE) {
                out.add(voucherType(g, d));
            }
        }
        return List.copyOf(out);
    }

    private String path(UUID id, String cat, String type) {
        return "players." + id + "." + cat + "." + type;
    }

    public long count(UUID id, String cat, String type) {
        return Math.max(0L, yml.getLong(path(id, cat, type), 0L));
    }

    public long total(UUID id, String cat) {
        long sum = 0;
        for (String t : types(cat)) {
            sum += count(id, cat, t);
        }
        return sum;
    }

    /** Somma delta (anche negativo, mai sotto zero) e torna il nuovo valore. */
    public long add(UUID id, String cat, String type, long delta) {
        long cur = count(id, cat, type);
        long now = delta > 0 && cur > Long.MAX_VALUE - delta ? Long.MAX_VALUE : Math.max(0L, cur + delta);
        yml.set(path(id, cat, type), now == 0 ? null : now);
        dirty = true;
        return now;
    }

    /** Nome da mostrare nei testi tiny dei popup (solo lettere e cifre). */
    public String label(String cat, String type) {
        String def = type.toUpperCase(Locale.ROOT);
        String raw = switch (cat) {
            case CHIAVI -> cfg().getString("chiavi." + type + ".label", def);
            case BUONI -> {
                Voucher v = parseVoucher(type);
                yield v != null ? v.grade().toUpperCase(Locale.ROOT) + " " + durationText(v.days()).toUpperCase(Locale.ROOT)
                        : cfg().getString("buoni.tipi." + type + ".label", def);
            }
            default -> cfg().getString("cheques." + type + ".label", def);
        };
        return raw;
    }

    public static String catName(String cat) {
        return switch (cat) {
            case CHIAVI -> "chiavi";
            case BUONI -> "buoni";
            default -> "assegni";
        };
    }

    /** chiave/chiavi/key -> chiavi ... ; null se non e' una categoria. */
    public static String parseCat(String word) {
        String w = word == null ? "" : word.toLowerCase(Locale.ROOT);
        if (w.startsWith("chiav") || w.equals("key") || w.equals("keys")) {
            return CHIAVI;
        }
        if (w.startsWith("buon") || w.startsWith("voucher")) {
            return BUONI;
        }
        if (w.startsWith("asseg") || w.startsWith("cheque")) {
            return ASSEGNI;
        }
        return null;
    }

    // ------------------------------------------------------------------ item

    private int keyCmd(String tipo) {
        return cfg().getInt("chiavi." + tipo + ".cmd", 6100 + Math.max(0, KEY_TYPES.indexOf(tipo)));
    }

    public ItemStack keyItem(String tipo, int amount) {
        if (!KEY_TYPES.contains(tipo)) {
            return null;
        }
        var c = cfg();
        ItemStack it = new ItemStack(Material.STICK, Math.max(1, Math.min(64, amount)));
        ItemMeta m = it.getItemMeta();
        m.setCustomModelData(keyCmd(tipo));
        m.displayName(plugin.text(c.getString("chiavi." + tipo + ".name", "&f&lchiave " + tipo)));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        for (String line : c.getStringList("chiavi." + tipo + ".lore")) {
            lore.add(plugin.text(line));
        }
        m.lore(lore);
        m.getPersistentDataContainer().set(keyTipo, PersistentDataType.STRING, tipo);
        LoreWrap.fix(m);
        it.setItemMeta(m);
        return it;
    }

    /** Descrizione del valore di un premio (coin, blockcoin, VIP, comandi). */
    public String describe(ConfigurationSection s) {
        if (s == null) {
            return "-";
        }
        String custom = s.getString("valore", "");
        if (!custom.isBlank()) {
            return custom;
        }
        List<String> parts = new ArrayList<>();
        if (s.getInt("coin", 0) > 0) {
            parts.add(s.getInt("coin") + " coin");
        }
        if (s.getInt("blockcoin", 0) > 0) {
            parts.add(s.getInt("blockcoin") + " blockcoin");
        }
        if (s.getInt("vip-giorni", 0) > 0) {
            parts.add("VIP " + s.getInt("vip-giorni") + " giorni");
        }
        if (!s.getStringList("comandi").isEmpty() && parts.isEmpty()) {
            parts.add("bonus");
        }
        return parts.isEmpty() ? "-" : String.join(" + ", parts);
    }

    /** Buono: id null = anteprima (popup), senza ID e non incassabile. */
    public ItemStack voucherItem(String tipo, String id) {
        Voucher v = parseVoucher(tipo);
        if (v != null) {
            return gradeVoucherItem(v, tipo, id);
        }
        ConfigurationSection t = cfg().getConfigurationSection("buoni.tipi." + tipo);
        if (t == null) {
            return null;
        }
        boolean vip = t.getInt("premio.vip-giorni", 0) > 0;
        ItemStack it = new ItemStack(Material.STICK);
        ItemMeta m = it.getItemMeta();
        m.setCustomModelData(t.getInt("cmd", vip ? 6111 : 6110));
        m.displayName(plugin.text(t.getString("name", "&d&lbuono " + tipo)));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        lore.add(plugin.text(" "));
        lore.add(plugin.text("&7valore: &f" + describe(t.getConfigurationSection("premio"))));
        for (String line : t.getStringList("lore")) {
            lore.add(plugin.text(line));
        }
        if (id != null) {
            lore.add(plugin.text("&8ID: " + id));
        }
        m.lore(lore);
        if (id != null) {
            m.getPersistentDataContainer().set(vouchId, PersistentDataType.STRING, id);
            m.getPersistentDataContainer().set(vouchTipo, PersistentDataType.STRING, tipo);
        }
        LoreWrap.fix(m);
        it.setItemMeta(m);
        return it;
    }

    /** Buono VIP: nome e testo nel colore del grado (stessi colori di profilo / tab / chat), un modello per grado. */
    private ItemStack gradeVoucherItem(Voucher v, String tipo, String id) {
        String col = ProfilePopups.gradeColor(v.grade());
        String gname = ProfilePopups.gradeName(v.grade());
        ItemStack it = new ItemStack(Material.STICK);
        ItemMeta m = it.getItemMeta();
        m.setCustomModelData(cfg().getInt("buoni.cmd-grado." + v.grade(), BUONO_GRADO_CMD + VipGrades.ALL.indexOf(v.grade())));
        m.displayName(plugin.text(col + "&lbuono " + gname + " " + durationText(v.days())));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        lore.add(plugin.text(" "));
        lore.add(plugin.text("&7grado: " + col + gname));
        lore.add(plugin.text("&7durata: &f" + durationText(v.days())));
        lore.add(plugin.text(" "));
        lore.add(plugin.text("&7tasto destro: incassa"));
        if (id != null) {
            lore.add(plugin.text("&8ID: " + id));
            m.getPersistentDataContainer().set(vouchId, PersistentDataType.STRING, id);
            m.getPersistentDataContainer().set(vouchTipo, PersistentDataType.STRING, tipo);
        }
        m.lore(lore);
        LoreWrap.fix(m);
        it.setItemMeta(m);
        return it;
    }

    /**
     * Regole del buono-grado per un player: null = si puo' incassare, altrimenti il motivo (il buono resta al player).
     * Un grado PIU' ALTO di quello del buono non si abbassa mai; stesso grado = proroga (se e' gia' permanente non serve);
     * grado piu' basso o nessun VIP = si imposta il grado del buono.
     */
    String voucherRefusal(UUID id, Voucher v) {
        SpecialRanks sr = SpecialRanks.of(plugin);
        String cur = sr.vipOf(id);
        if (cur == null) {
            return null;
        }
        int have = VipGrades.ALL.indexOf(cur);
        int want = VipGrades.ALL.indexOf(v.grade());
        if (have > want) {
            return "&cNon ho incassato il buono: hai già il grado " + ProfilePopups.gradeName(cur)
                    + ", più alto di " + ProfilePopups.gradeName(v.grade()) + ". Il buono resta tuo.";
        }
        if (have == want && sr.vipExpiry(id) == 0L) {
            return "&cNon ho incassato il buono: hai già " + ProfilePopups.gradeName(cur) + " permanente. Il buono resta tuo.";
        }
        return null;
    }

    /** Applica il buono-grado (dopo voucherRefusal == null). Torna il testo del premio. */
    String applyVoucher(UUID id, Voucher v) {
        SpecialRanks sr = SpecialRanks.of(plugin);
        String cur = sr.vipOf(id);
        long now = System.currentTimeMillis();
        long exp;
        if (v.days() <= 0) {
            exp = 0L;
        } else if (cur != null && cur.equals(v.grade())) {
            exp = Math.max(now, sr.vipExpiry(id)) + v.days() * DAY_MS;   // stesso grado: si somma ai giorni che restano
        } else {
            exp = now + v.days() * DAY_MS;
        }
        sr.setVip(id, v.grade(), exp);
        return ProfilePopups.gradeName(v.grade()) + " " + durationText(v.days());
    }

    /** Valore fisso (coin) degli assegni coin / blockcoin presi dal conto; 0 = a sorte come prima. */
    public ItemStack chequeItem(String kind, int amount) {
        int value = cfg().getInt("cheques." + kind + ".valore", 0);
        return plugin.getRewards().cheque(kind, amount, value);
    }

    /** Item di anteprima per le celle del popup. */
    public ItemStack preview(String cat, String type) {
        return switch (cat) {
            case CHIAVI -> keyItem(type, 1);
            case BUONI -> voucherItem(type, null);
            default -> chequeItem(type, 1);
        };
    }

    private String newVoucherId(UUID owner, String tipo) {
        String id;
        do {
            id = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        } while (yml.contains("buoni-emessi." + id));
        String b = "buoni-emessi." + id;
        yml.set(b + ".tipo", tipo);
        yml.set(b + ".owner", owner.toString());
        yml.set(b + ".creato", System.currentTimeMillis());
        yml.set(b + ".usato", false);
        dirty = true;
        return id;
    }

    // ------------------------------------------------------------------ conto -> item

    /** Esito di una consegna: pezzi consegnati, se (almeno uno) e' finito nel deposito, pezzi rimasti nel conto (senza spazio). */
    public record Out(long done, boolean vault, long conto) {
        public Out(long done, boolean vault) {
            this(done, vault, 0L);
        }
    }

    /**
     * Toglie dal conto fino a n pezzi e li consegna come ITEM al player: online inventario -> deposito, offline solo deposito
     * (se manca spazio si ferma e il resto resta nel conto). Serve il saldo: e' il RITIRA del player, non il DAI dello staff.
     */
    public Out withdraw(UUID target, String cat, String type, long n) {
        long want = Math.min(Math.min(n, count(target, cat, type)), MAX_PER_CLICK);
        if (want <= 0) {
            return new Out(0, false);
        }
        Out out = deliverQty(target, cat, type, want);
        if (out.done() > 0) {
            add(target, cat, type, -out.done());
        }
        return out;
    }

    /**
     * DAI dello staff: consegna qty pezzi (long, anche enorme) a stack, SENZA guardare cosa ha il player (nessun controllo di saldo:
     * quello serve solo a togliere). Dove non c'e' posto (inventario + deposito pieni, tetto assegni.max-consegna) il resto va
     * nel conto del player: ritirabile con /assegni ritira. Non perde mai niente.
     */
    public Out give(UUID target, String cat, String type, long qty) {
        if (qty <= 0 || !types(cat).contains(type)) {
            return new Out(0, false);
        }
        long cap = Math.max(1, cfg().getLong("assegni.max-consegna", 4096));
        Out out = deliverQty(target, cat, type, Math.min(qty, cap));
        long rest = qty - out.done();
        if (rest > 0) {
            add(target, cat, type, rest);
        }
        return new Out(out.done(), out.vault(), rest);
    }

    private Out deliverQty(UUID target, String cat, String type, long want) {
        Player online = Bukkit.getPlayer(target);
        long done = 0;
        boolean[] vault = {false};
        if (cat.equals(BUONI)) {
            for (long i = 0; i < want; i++) {
                String id = newVoucherId(target, type);
                int r = deliverPart(target, online, voucherItem(type, id), vault);
                if (r <= 0) {
                    yml.set("buoni-emessi." + id, null);   // non consegnato: l'ID non esiste
                    break;
                }
                done++;
            }
        } else {
            long left = want;
            while (left > 0) {
                int chunk = (int) Math.min(64, left);
                ItemStack it = cat.equals(CHIAVI) ? keyItem(type, chunk) : chequeItem(type, chunk);
                if (it == null) {
                    break;
                }
                int r = deliverPart(target, online, it, vault);
                done += r;
                left -= r;
                if (r < chunk) {
                    break;
                }
            }
        }
        dirty = true;
        if (vault[0] && online != null) {
            online.sendMessage(plugin.text(cfg().getString("deposito.messages.pending",
                    "&6DEPOSITO: &fHai l'inventario pieno, quindi l'oggetto è stato messo nel tuo deposito (scrivi /deposito per ritirarlo).")));
        }
        return new Out(done, vault[0]);
    }

    /** Pezzi consegnati davvero (0..amount): inventario, poi deposito. Mai a terra. Offline solo deposito (tutto o niente). */
    private int deliverPart(UUID target, Player online, ItemStack it, boolean[] vault) {
        if (it == null) {
            return 0;
        }
        GlobalSearch gsr = plugin.getGlobalSearch();
        if (gsr == null) {
            return deliverOne(target, online, it, vault);
        }
        int total = 0;
        for (ItemStack part : gsr.issue(it, "conto chiavi/buoni/assegni (ritiro o comando staff)", null, target)) {
            int d = deliverOne(target, online, part, vault);
            total += d;
            if (d < part.getAmount()) {
                break;
            }
        }
        return total;
    }

    private int deliverOne(UUID target, Player online, ItemStack it, boolean[] vault) {
        int amt = it.getAmount();
        if (online != null) {
            int rest = 0;
            ItemStack left = null;
            for (ItemStack r : online.getInventory().addItem(it.clone()).values()) {
                rest += r.getAmount();
                left = r;
            }
            if (rest == 0) {
                return amt;
            }
            left.setAmount(rest);
            if (plugin.getVault().deposit(target, left)) {
                vault[0] = true;
                return amt;
            }
            return amt - rest;
        }
        if (plugin.getVault().deposit(target, it)) {
            vault[0] = true;
            return amt;
        }
        return 0;
    }

    // ------------------------------------------------------------------ premi

    /** Applica un premio (coin, blockcoin, vip-giorni, comandi della console con %player%). Torna la descrizione. */
    public String applyPrize(Player p, ConfigurationSection s) {
        if (s == null) {
            return "-";
        }
        AmmoManager a = plugin.getAmmo();
        int coin = s.getInt("coin", 0);
        int blockcoin = s.getInt("blockcoin", 0);
        if (coin > 0) {
            a.setCoin(p, a.getCoin(p) + coin);
        }
        if (blockcoin > 0) {
            a.setBlockCoin(p, a.getBlockCoin(p) + blockcoin);
        }
        if (coin > 0 || blockcoin > 0) {
            a.refreshMain(p);
        }
        int days = s.getInt("vip-giorni", 0);
        if (days > 0) {
            SpecialRanks sr = SpecialRanks.of(plugin);
            UUID id = p.getUniqueId();
            boolean isVip = sr.vipOf(id) != null;
            long exp = sr.vipExpiry(id);
            if (!(isVip && exp == 0L)) {   // VIP per sempre: niente da estendere
                long base = isVip ? Math.max(System.currentTimeMillis(), exp) : System.currentTimeMillis();
                sr.setVip(id, isVip ? sr.vipOf(id) : SpecialRanks.VIP, base + days * DAY_MS);   // un grado piu' alto resta tale
            }
        }
        for (String cmd : s.getStringList("comandi")) {
            if (!cmd.isBlank()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", p.getName()));
            }
        }
        return describe(s);
    }

    private void consume(Player p, ItemStack item) {
        if (item.getAmount() <= 1) {
            p.getInventory().setItemInMainHand(null);
        } else {
            item.setAmount(item.getAmount() - 1);
        }
    }

    private void effect(Player p, String path) {
        plugin.playConfiguredSound(p.getLocation(), path);
        String name = cfg().getString(path + ".particella", "");
        if (name != null && !name.isBlank()) {
            try {
                p.getWorld().spawnParticle(Particle.valueOf(name.toUpperCase(Locale.ROOT)), p.getLocation().add(0, 1.2, 0),
                        Math.max(1, cfg().getInt(path + ".quantita", 20)), 0.4, 0.5, 0.4, 0.05);
            } catch (IllegalArgumentException ignored) {
                // nome di particella non valido nel config: solo suono e messaggio
            }
        }
    }

    // ------------------------------------------------------------------ uso col tasto destro

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player p = event.getPlayer();
        ItemStack item = p.getInventory().getItemInMainHand();
        if (item.getType() != Material.STICK || !item.hasItemMeta()) {
            return;
        }
        var pdc = item.getItemMeta().getPersistentDataContainer();
        String key = pdc.get(keyTipo, PersistentDataType.STRING);
        if (key != null) {
            event.setCancelled(true);
            openKey(p, item, key);
            return;
        }
        String vid = pdc.get(vouchId, PersistentDataType.STRING);
        if (vid != null) {
            event.setCancelled(true);
            redeem(p, item, vid, pdc.get(vouchTipo, PersistentDataType.STRING));
        }
    }

    private void openKey(Player p, ItemStack item, String tipo) {
        ConfigurationSection prize = cfg().getConfigurationSection("chiavi." + tipo + ".premio");
        if (!KEY_TYPES.contains(tipo) || prize == null) {
            GuiMsg.sendTiny(plugin, p, "&cNon ho aperto la chiave: il tipo " + tipo + " non ha un premio configurato, la chiave resta tua. Avvisa lo staff");
            return;
        }
        if (plugin.getGlobalSearch() != null) {
            plugin.getGlobalSearch().used(item, p, "Chiave " + tipo + " aperta da " + p.getName());
        }
        consume(p, item);
        String what = applyPrize(p, prize);
        effect(p, "chiavi.effetto");
        effect(p, "chiavi." + tipo + ".effetto");
        GuiMsg.sendTiny(plugin, p, prize.getString("messaggio", "&7hai aperto una chiave &f" + tipo + "&7: &6%valore%")
                .replace("%valore%", what).replace("%player%", p.getName()));
    }

    private void redeem(Player p, ItemStack item, String id, String tipo) {
        String b = "buoni-emessi." + id;
        Voucher gv = parseVoucher(tipo);
        if (gv != null && yml.contains(b) && !yml.getBoolean(b + ".usato", false)) {
            String no = voucherRefusal(p.getUniqueId(), gv);
            if (no != null) {
                GuiMsg.sendTiny(plugin, p, no);
                return;
            }
        }
        ConfigurationSection prize = tipo == null ? null : cfg().getConfigurationSection("buoni.tipi." + tipo + ".premio");
        if (!yml.contains(b) || yml.getBoolean(b + ".usato", false)) {
            consume(p, item);   // copia / buono gia' incassato: ritirato senza premio
            GuiMsg.sendTiny(plugin, p, "&cBuono rifiutato: è già stato incassato oppure è una copia, quindi non vale niente. Se pensi sia un errore avvisa lo staff.");
            plugin.getLogger().warning("Buono " + id + " non valido usato da " + p.getName());
            return;
        }
        if (prize == null && gv == null) {
            GuiMsg.sendTiny(plugin, p, "&cNon ho incassato il buono: il tipo " + tipo + " non ha un premio configurato, il buono resta tuo. Avvisa lo staff");
            return;
        }
        yml.set(b + ".usato", true);          // PRIMA si segna usato, poi si paga: un solo incasso per ID
        yml.set(b + ".usato-da", p.getUniqueId().toString());
        yml.set(b + ".usato-il", System.currentTimeMillis());
        dirty = true;
        if (plugin.getGlobalSearch() != null) {
            plugin.getGlobalSearch().used(item, p, "Buono " + id + " incassato da " + p.getName());
        }
        consume(p, item);
        String what = gv != null ? applyVoucher(p.getUniqueId(), gv) : applyPrize(p, prize);
        effect(p, "buoni.effetto");
        GuiMsg.sendTiny(plugin, p, cfg().getString("buoni.messaggio", "&7hai incassato un buono: &6%valore%")
                .replace("%valore%", what).replace("%id%", id).replace("%player%", p.getName()));
    }

    // ------------------------------------------------------------------ staff: /adminmania items conto ...

    /** /bm conto &lt;chiave|buono|assegno&gt; &lt;tipo&gt; [n] [giocatore] (n negativo = toglie dal conto). */
    public void adminConto(CommandSender sender, String[] args) {
        contoOrDai(sender, args, false);
    }

    /** /bm dai &lt;chiave|buono|assegno&gt; &lt;tipo&gt; [n] [giocatore]: consegna n pezzi come oggetti (stack, deposito); nessun controllo di saldo. */
    public void adminDai(CommandSender sender, String[] args) {
        contoOrDai(sender, args, true);
    }

    private void contoOrDai(CommandSender sender, String[] args, boolean dai) {
        if (args.length < 3) {
            GuiMsg.send(plugin, sender, "&7uso: &f/adminmania items " + (dai ? "dai" : "conto") + " <chiave|buono|assegno> <tipo> [n] [giocatore]");
            return;
        }
        String cat = parseCat(args[1]);
        if (cat == null) {
            GuiMsg.send(plugin, sender, "&cLa categoria non esiste: &f" + args[1] + " &7(chiave, buono, assegno)");
            return;
        }
        String tipo = args[2].toLowerCase(Locale.ROOT);
        if (!types(cat).contains(tipo)) {
            GuiMsg.send(plugin, sender, "&cIl tipo non esiste: &f" + args[2] + " &7(" + String.join(", ", types(cat)) + ")");
            return;
        }
        long n = 1;
        if (args.length > 3) {
            try {
                n = Long.parseLong(args[3]);
            } catch (NumberFormatException ex) {
                GuiMsg.send(plugin, sender, "&cLa quantità non è valida, scrivi un numero intero: &f" + args[3]);
                return;
            }
        }
        UUID target;
        String name;
        if (args.length > 4) {
            Player on = Bukkit.getPlayerExact(args[4]);
            OfflinePlayer off = on == null ? Bukkit.getOfflinePlayerIfCached(args[4]) : null;
            if (on == null && off == null) {
                GuiMsg.send(plugin, sender, "&cNon trovo nessun giocatore con questo nome: &f" + args[4]);
                return;
            }
            target = on != null ? on.getUniqueId() : off.getUniqueId();
            name = on != null ? on.getName() : args[4];
        } else if (sender instanceof Player self) {
            target = self.getUniqueId();
            name = self.getName();
        } else {
            GuiMsg.send(plugin, sender, "&cDa console devi scrivere anche il nome del giocatore.");
            return;
        }
        if (dai) {
            if (n <= 0) {
                GuiMsg.send(plugin, sender, "&cLa quantità da dare deve essere almeno 1. Per togliere scrivi &f/adminmania items conto ... -n&c.");
                return;
            }
            Out out = give(target, cat, tipo, n);
            GuiMsg.send(plugin, sender, "&7dati &f" + n + " " + catName(cat) + " " + label(cat, tipo).toLowerCase(Locale.ROOT) + " &7a &f" + name
                    + " &8(" + out.done() + " come oggetti" + (out.vault() ? ", parte nel deposito" : "")
                    + (out.conto() > 0 ? ", " + out.conto() + " nel conto" : "") + ")");
            Player got = Bukkit.getPlayer(target);
            if (got != null && !got.equals(sender)) {
                GuiMsg.sendTiny(plugin, got, "&7hai ricevuto &f" + n + " " + catName(cat) + " " + label(cat, tipo).toLowerCase(Locale.ROOT));
            }
            return;
        }
        long before = count(target, cat, tipo);
        long now = add(target, cat, tipo, n);
        GuiMsg.send(plugin, sender, "&7" + catName(cat) + " &f" + label(cat, tipo).toLowerCase(Locale.ROOT) + " &7di &f" + name + "&7: &f" + before + " &7-> &f" + now);
        Player on = Bukkit.getPlayer(target);
        if (on != null && n > 0 && !on.equals(sender)) {
            GuiMsg.sendTiny(plugin, on, "&7hai ricevuto &f" + n + " " + catName(cat) + " " + label(cat, tipo).toLowerCase(Locale.ROOT)
                    + "&7: ritirali con &f/" + catName(cat) + " ritira " + tipo);
        }
    }

    // ------------------------------------------------------------------ player: /chiavi /buoni /assegni

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            GuiMsg.send(plugin, sender, "&cQuesto comando si usa solo in gioco: da console non hai un inventario dove ricevere l'oggetto.");
            return true;
        }
        String cat = parseCat(label);
        if (cat == null) {
            cat = CHIAVI;
        }
        UUID id = p.getUniqueId();
        if (args.length == 0) {
            StringBuilder sb = new StringBuilder("&6" + catName(cat) + ": ");
            for (String t : types(cat)) {
                sb.append("&7").append(label(cat, t).toLowerCase(Locale.ROOT)).append(" &f").append(count(id, cat, t)).append("  ");
            }
            GuiMsg.sendTiny(plugin, p, sb.toString().trim());
            GuiMsg.sendTiny(plugin, p, "&7per averli come oggetti: &f/" + catName(cat) + " ritira <tipo> [quantita]");
            return true;
        }
        if (!args[0].equalsIgnoreCase("ritira")) {
            GuiMsg.sendTiny(plugin, p, "&7uso: &f/" + catName(cat) + " ritira <tipo> [quantita]");
            return true;
        }
        if (args.length < 2 || !types(cat).contains(args[1].toLowerCase(Locale.ROOT))) {
            GuiMsg.sendTiny(plugin, p, "&7tipi: &f" + String.join(", ", types(cat)));
            return true;
        }
        String tipo = args[1].toLowerCase(Locale.ROOT);
        long n = 1;
        if (args.length > 2) {
            if (args[2].equalsIgnoreCase("tutte") || args[2].equalsIgnoreCase("tutti") || args[2].equalsIgnoreCase("all")) {
                n = MAX_PER_CLICK;
            } else {
                try {
                    n = Math.max(1L, Long.parseLong(args[2]));
                } catch (NumberFormatException ex) {
                    GuiMsg.sendTiny(plugin, p, "&cLa quantità non è valida: " + args[2] + ". Scrivi un numero intero maggiore di 0 oppure la parola tutte.");
                    return true;
                }
            }
        }
        Out out = withdraw(id, cat, tipo, n);
        GuiMsg.sendTiny(plugin, p, out.done() == 0 ? "&cNon puoi ritirare: nel tuo conto non hai nessuna " + label(cat, tipo).toLowerCase(Locale.ROOT) + " (puoi ritirarne solo quante ne possiedi)."
                : "&7Hai ritirato &f" + out.done() + " " + catName(cat) + " " + label(cat, tipo).toLowerCase(Locale.ROOT)
                + (out.vault() ? " &8(inventario pieno: li trovi nel deposito)" : ""));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> out = new ArrayList<>();
        String cat = parseCat(label);
        if (cat == null) {
            cat = CHIAVI;
        }
        if (args.length == 1) {
            out.add("ritira");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("ritira")) {
            out.addAll(types(cat));
        } else if (args.length == 3) {
            out.addAll(List.of("1", "10", "tutte"));
        }
        out.removeIf(s -> !s.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT)));
        return out;
    }

    /** Suggerimenti per /adminmania items conto. */
    public List<String> adminComplete(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 2) {
            out.addAll(List.of("chiave", "buono", "assegno"));
        } else if (args.length == 3) {
            String cat = parseCat(args[1]);
            if (cat != null) {
                out.addAll(types(cat));
            }
        } else if (args.length == 4) {
            out.addAll(List.of("1", "5", "10", "-1"));
        } else if (args.length == 5) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                out.add(p.getName());
            }
        }
        return out;
    }
}
