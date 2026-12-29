package it.blockmania;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * /bm ricompense: pagina principale con le tipologie (ognuna con livello e tacchette), il percorso dei livelli
 * (barili e bauli), il battlepass (1 livello ogni 1500 exp), la ricompensa giornaliera, /afk e gli assegni.
 */
public final class Rewards implements Listener {

    private static final String GUI = "rewards-gui.";
    private static final int SIZE = 54;
    /** Le tipologie conosciute (ognuna ha il suo contatore). La giornaliera e il battlepass sono speciali. */
    static final String[] TYPES = {"broken", "hits", "bc_earned", "bc_spent", "coin_earned", "coin_spent",
            "platinum", "play", "daily", "pass"};
    private static final String[] CHEQUES = ChequeRules.KINDS.toArray(new String[0]);   // 7 tipi: l'assegno blockshell NON esiste (tolto in 2.0.4)
    /** Lettere disegnate dal pack (ascii.png): carattere ASCII c -> base + c. */
    private static final char TEXT_BASE = '';
    private static final char TEXT_SHADOW_BASE = '';
    private static final char BAR2_BASE = '';        // testo nella barra verde dei percorsi
    private static final char BAR2_SHADOW_BASE = '';
    private static final char CELL_BASE = '';        // si / no della giornaliera nella pagina principale
    private static final char CELL_SHADOW_BASE = '';
    private static final char TICK_BASE = '';        // tacchette: +0x10 * colore (rosso, giallo, verde) + riga
    private static final char DIGIT_BASE = '';       // numeri del livello: +0x10 * riga (0-4)
    private static final char DIGIT_SHADOW_BASE = '';
    /** Da pixel dell'immagine a pixel del titolo (la stessa misura usata per il numero pagina: centro barra 95 -> 73). */
    private static final int IMG = -22;
    private static final char TINY_BASE = '\uEA00';         // lettere piccole (5 pixel) nelle barre verdi
    private static final char TINY_SHADOW_BASE = '\uEB00';
    /** Percorso dei livelli (8 per pagina): riga e colonna di ogni casella. */
    private static final int[][] PATH = {{2, 1}, {2, 3}, {2, 5}, {2, 7}, {4, 7}, {4, 5}, {4, 3}, {4, 1}};   // 8 livelli: serpentina 4x2 (G3)
    private static final int PASS_FIRST = 28;              // il battlepass: 7 caselle da 28 a 34

    public static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private String kind;            // main, levels, daily
        private String type = "";
        private int page;
        private int mainPage;
        private final Map<Integer, String> actions = new HashMap<>();

        Holder(String kind) {
            this.kind = kind;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private record Reward(String type, int amount) {
    }

    private final BlockMania plugin;
    private final Set<UUID> afk = new HashSet<>();
    private final Set<UUID> rolling = new HashSet<>();
    private final Random random = new Random();
    private final NamespacedKey chequeKey;
    /** Valore fisso (coin / blockcoin) dell'assegno: se presente non si tira a sorte (1.98.3). */
    private final NamespacedKey chequeValueKey;
    private BukkitTask task;
    /** Immagini alternative (vista staff): chiave -> glifo. Vuota = quelle normali. Usata solo da staffView (thread principale). */
    private Map<String, String> imageOverride = Map.of();

    private String img(String key, String def) {
        String v = imageOverride.get(key);
        return v == null || v.isEmpty() ? def : v;
    }

    public Rewards(BlockMania plugin) {
        this.plugin = plugin;
        this.chequeKey = new NamespacedKey(plugin, "cheque");
        this.chequeValueKey = new NamespacedKey(plugin, "chequevalue");
        OfflinePdc.get(plugin);   // coda delle modifiche ai player offline (profili), applicata al login
    }

    // ---- dati del player per UUID (anche offline: OfflinePdc) ----

    private int cnt(UUID id, String key) {
        return OfflinePdc.get(plugin).getInt(id, key);
    }

    private void setCnt(UUID id, String key, int value) {
        OfflinePdc.get(plugin).setInt(id, key, value);
    }

    // ------------------------------------------------------------------
    //  Avvio e tempo di gioco
    // ------------------------------------------------------------------

    public void start() {
        // ogni minuto: chi non e' AFK ha un minuto di gioco in piu' (anche per la ricompensa di oggi)
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long today = today();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (afk.contains(p.getUniqueId())) {
                    continue;
                }
                AmmoManager a = plugin.getAmmo();
                a.setCounter(p, "rw_play", a.getCounter(p, "rw_play") + 1);
                if (a.getCounter(p, "rw_daydate") != today) {
                    a.setCounter(p, "rw_daydate", (int) today);
                    a.setCounter(p, "rw_daymin", 0);
                }
                a.setCounter(p, "rw_daymin", a.getCounter(p, "rw_daymin") + 1);
            }
        }, 1200L, 1200L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private static long today() {
        return LocalDate.now().toEpochDay();
    }

    // ------------------------------------------------------------------
    //  AFK
    // ------------------------------------------------------------------

    public boolean isAfk(Player player) {
        return afk.contains(player.getUniqueId());
    }

    private boolean isAfk(UUID id) {
        return afk.contains(id);
    }

    /** /afk: accende o spegne (per ora non fa altro). */
    public void toggleAfk(Player player) {
        if (afk.remove(player.getUniqueId())) {
            plugin.send(player, "afk-off");
        } else {
            afk.add(player.getUniqueId());
            plugin.send(player, "afk-on");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        afk.remove(event.getPlayer().getUniqueId());
        rolling.remove(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------
    //  Contatori (chiamati dal resto del plugin)
    // ------------------------------------------------------------------

    public void onHit(Player player) {
        add(player, "rw_hits", 1);
    }

    public void onBreak(Player player) {
        add(player, "rw_broken", 1);
    }

    public void onSpend(Player player, int coins) {
        if (coins > 0) {
            add(player, "rw_spent", coins);
        }
    }

    private void add(Player player, String name, int amount) {
        AmmoManager a = plugin.getAmmo();
        long now = (long) a.getCounter(player, name) + amount;
        a.setCounter(player, name, (int) Math.min(Integer.MAX_VALUE, now));
    }

    // ------------------------------------------------------------------
    //  Tipologie, livelli e ricompense
    // ------------------------------------------------------------------

    private static boolean known(String type) {
        for (String t : TYPES) {
            if (t.equals(type)) {
                return true;
            }
        }
        return false;
    }

    private int levelsOf(String type) {
        int def = type.equals("platinum") ? 20 : 100;
        return Math.max(1, plugin.getConfig().getInt(GUI + "types." + type + ".levels", def));
    }

    private int expPerLevel() {
        return Math.max(1, plugin.getConfig().getInt(GUI + "exp-per-level", 1500));
    }

    private int expPerClaim() {
        return Math.max(0, plugin.getConfig().getInt(GUI + "exp-per-claim", 500));
    }

    private int maxRuns() {
        return Math.max(1, plugin.getConfig().getInt("mines-gui.max-runs", 10));
    }

    private int platinumMines(UUID id) {
        int n = 0;
        int max = maxRuns();
        for (int mine = 1; mine <= 100; mine++) {
            if (cnt(id, "mine_runs_" + mine) >= max) {
                n++;
            }
        }
        return n;
    }

    /** Quanto ha fatto il giocatore in questa tipologia (per il battlepass sono gli exp). */
    long stat(UUID id, String type) {
        return switch (type) {
            case "broken" -> cnt(id, "rw_broken");
            case "hits" -> cnt(id, "rw_hits");
            case "bc_earned" -> cnt(id, "rw_bcin");
            case "bc_spent" -> cnt(id, "rw_bcout");
            case "coin_earned" -> cnt(id, "rw_coinin");
            case "coin_spent" -> cnt(id, "rw_spent");
            case "platinum" -> platinumMines(id);
            case "play" -> cnt(id, "rw_play");
            case "pass" -> cnt(id, "rw_exp");
            default -> 0;
        };
    }

    /** Quanto bisogna aver fatto in tutto per completare il livello n (cresce sempre piu' in fretta). */
    long threshold(String type, int level) {
        if (level <= 0) {
            return 0;
        }
        if (type.equals("pass")) {
            return (long) level * expPerLevel();
        }
        var c = plugin.getConfig();
        List<Integer> list = c.getIntegerList(GUI + "types." + type + ".list");
        if (!list.isEmpty()) {
            if (level <= list.size()) {
                return list.get(level - 1);
            }
            int step = c.getInt(GUI + "types." + type + ".after-step", list.get(list.size() - 1));
            return (long) list.get(list.size() - 1) + (long) step * (level - list.size());
        }
        double base = c.getDouble(GUI + "types." + type + ".base", 100);
        double growth = c.getDouble(GUI + "types." + type + ".growth", 0.05);
        return Math.max(1, Math.round(base * (level + growth * level * level)));
    }

    /** Livello raggiunto (completato, anche se la ricompensa non e' stata ritirata). */
    int reached(Player player, String type) {
        return reached(player.getUniqueId(), type);
    }

    /** Livello raggiunto per UUID (anche offline, dai dati salvati). */
    int reached(UUID id, String type) {
        int max = levelsOf(type);
        long have = stat(id, type);
        int level = 0;
        while (level < max && have >= threshold(type, level + 1)) {
            level++;
        }
        return level;
    }

    // ---- livelli ritirati (ognuno si ritira da solo, in qualsiasi ordine) ----

    BitSet claims(UUID id, String type) {
        BitSet bits = new BitSet();
        String raw = OfflinePdc.get(plugin).getString(id, "rwc_" + type);
        if (raw != null && !raw.isBlank()) {
            for (String part : raw.split(",")) {
                try {
                    bits.set(Integer.parseInt(part.trim()));
                } catch (NumberFormatException ignored) {
                    // voce non valida
                }
            }
        }
        return bits;
    }

    private void saveClaims(UUID id, String type, BitSet bits) {
        StringBuilder sb = new StringBuilder();
        for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(i);
        }
        OfflinePdc.get(plugin).setString(id, "rwc_" + type, sb.toString());
    }

    /** Le ricompense del livello n (anche 3 o 4 insieme): coin, blockcoin e assegni sempre piu' ricchi. */
    List<Reward> rewardsOf(String type, int level) {
        int scaled = (int) Math.max(1, Math.ceil(level * 100.0 / levelsOf(type)));
        double mult = plugin.getConfig().getDouble(GUI + "types." + type + ".multiplier", 1.0);
        int prev = 0;
        List<Reward> out = new ArrayList<>();
        for (Map<?, ?> tier : plugin.getConfig().getMapList(GUI + "tiers")) {
            int upto = num(tier.get("upto"), 100);
            out.clear();
            if (tier.get("items") instanceof List<?> items) {
                for (Object o : items) {
                    if (!(o instanceof Map<?, ?> map)) {
                        continue;
                    }
                    String kind = String.valueOf(map.get("type") == null ? "coin" : map.get("type")).toLowerCase(Locale.ROOT);
                    int base = num(map.get("amount"), 1);
                    int step = num(map.get("step"), 0);
                    int amount = Math.max(1, base + step * Math.max(0, scaled - prev - 1));
                    if (mult != 1.0) {
                        amount = Math.max(1, (int) Math.round(amount * mult));
                    }
                    out.add(new Reward(kind, amount));
                }
            }
            if (scaled <= upto) {
                break;
            }
            prev = upto;
        }
        if (out.isEmpty()) {
            out.add(new Reward("coin", 100));
        }
        return out;
    }

    private static int num(Object o, int def) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return o == null ? def : Integer.parseInt(String.valueOf(o));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private String rewardName(Reward r) {
        var c = plugin.getConfig();
        String name = c.getString(GUI + "reward-names." + r.type(), r.type());
        return name.replace("%amount%", String.valueOf(r.amount()));
    }

    /** Tutte le ricompense su una riga: "100 coin, 20 blockcoin, ...". */
    private String rewardNames(List<Reward> list) {
        List<String> names = new ArrayList<>();
        for (Reward r : list) {
            names.add(rewardName(r));
        }
        return String.join(", ", names);
    }

    private void give(Player player, List<Reward> list) {
        for (Reward r : list) {
            give(player, r);
        }
    }

    /** Da' la ricompensa al giocatore (coin, blockcoin oppure assegni nell'inventario). */
    private void give(Player player, Reward r) {
        AmmoManager a = plugin.getAmmo();
        switch (r.type()) {
            case "coin" -> a.setCoin(player, a.getCoin(player) + r.amount());
            case "blockcoin" -> a.setBlockCoin(player, a.getBlockCoin(player) + r.amount());
            default -> {
                if (r.type().startsWith("cheque_")) {
                    ItemStack item = cheque(r.type().substring(7), r.amount());
                    if (item != null) {
                        plugin.getVault().giveOrDeposit(player, item);   // inventario pieno: nel DEPOSITO (se ha spazio), altrimenti a terra
                    }
                }
            }
        }
        a.refreshMain(player);
    }

    // ------------------------------------------------------------------
    //  Ricompensa giornaliera
    // ------------------------------------------------------------------

    private int dailyMinutes() {
        return Math.max(1, plugin.getConfig().getInt(GUI + "daily.minutes", 30));
    }

    private int dailyCoins() {
        return Math.max(0, plugin.getConfig().getInt(GUI + "daily.coin", 25));
    }

    // ---- giornaliera a settimana: 7 giorni LUN->DOM, premi diversi per giorno, giorno perso = bloccato, il lunedi' riparte da zero ----

    private static final String[] DAY_IT = {"lunedi", "martedi", "mercoledi", "giovedi", "venerdi", "sabato", "domenica"};

    /** Giorno della settimana di oggi: 0 = lunedi ... 6 = domenica. */
    private static int dow() {
        return LocalDate.now().getDayOfWeek().getValue() - 1;
    }

    /** Giorno (epoch day) del lunedi' di questa settimana. */
    private static int monday() {
        return (int) (today() - dow());
    }

    /** Giorni ritirati nella settimana in corso (bit 0 = lunedi'). Con un nuovo lunedi' la maschera salvata non vale piu': riparte da zero. */
    private int weekMask(UUID id) {
        int mask = cnt(id, "rw_wkstart") == monday() ? cnt(id, "rw_wkmask") : 0;
        if (cnt(id, "rw_dayclaim") == (int) today()) {
            mask |= 1 << dow();   // ritirata col sistema vecchio (contatore del giorno): vale come ritirata
        }
        return mask;
    }

    /** Premio base del giorno k (0 = lunedi') in coin, da config (rewards-gui.daily.week-coins); se manca, il valore base. */
    private int dailyBase(int k) {
        List<Integer> w = plugin.getConfig().getIntegerList(GUI + "daily.week-coins");
        return Math.max(0, k >= 0 && k < w.size() ? w.get(k) : dailyCoins());
    }

    /** Moltiplicatore del grado (rewards-gui.daily.grade-multipliers: vip, mvp, deluxe, elite, royal): il piu' alto che il player ha. */
    private double dailyMultiplier(UUID id) {
        Player p = Bukkit.getPlayer(id);
        var sec = plugin.getConfig().getConfigurationSection(GUI + "daily.grade-multipliers");
        double best = 1.0;
        if (sec == null) {
            return best;
        }
        for (String key : sec.getKeys(false)) {
            String grade = key.toLowerCase(Locale.ROOT);
            boolean has = p != null && p.hasPermission("blockmania.daily." + grade);
            if (!has) {
                has = grade.equals(SpecialRanks.of(plugin).vipOf(id));   // grado VIP assegnato dal profilo (anche a tempo)
            }
            if (has) {
                best = Math.max(best, sec.getDouble(key, 1.0));
            }
        }
        return best;
    }

    /** Coin che il player riceve ritirando il giorno k (base del giorno x moltiplicatore del grado). */
    private int dailyReward(UUID id, int k) {
        return (int) Math.round(dailyBase(k) * dailyMultiplier(id));
    }

    private boolean dailyClaimedToday(UUID id) {
        return (weekMask(id) & (1 << dow())) != 0;
    }

    private int minutesToday(UUID id) {
        return cnt(id, "rw_daydate") == (int) today() ? cnt(id, "rw_daymin") : 0;
    }

    private boolean dailyReady(UUID id) {
        return !dailyClaimedToday(id) && minutesToday(id) >= dailyMinutes() && !isAfk(id);
    }

    /** Stato del giorno k: done (ritirato), ready (oggi, ritirabile) o locked (futuro, perso o oggi ancora da maturare). */
    private String dayState(UUID id, int k, int mask) {
        if ((mask & (1 << k)) != 0) {
            return "done";
        }
        return k == dow() && dailyReady(id) ? "ready" : "locked";
    }

    /** Giorni davvero riscattati (non quelli giocati). */
    private int daysClaimed(UUID id) {
        return cnt(id, "rw_days");
    }

    // ---- motivi dei rifiuti (RewardDenials: logica pura; testi in messages.rw-deny-*, default nel codice) ----

    private RewardDenials.Denial levelDenial(UUID id, String type, int level) {
        long have = stat(id, type);
        long need = level >= 1 ? threshold(type, level) : 0;
        return RewardDenials.level(BlockMania.stripCodes(typeName(type)), RewardDenials.unit(type), level, levelsOf(type),
                reached(id, type), level >= 1 && claims(id, type).get(level),
                fmtValue(type, Math.max(0, need - have)), fmtValue(type, have), fmtValue(type, need), firstPending(id, type));
    }

    /** Primo livello raggiunto e non ancora ritirato (0 = nessuno): le ricompense si ritirano in ordine, dalla prima in avanti. */
    private int firstPending(UUID id, String type) {
        BitSet bits = claims(id, type);
        return RewardDenials.firstPending(reached(id, type), bits::get);
    }

    private RewardDenials.Denial dayDenial(UUID id, int k) {
        return RewardDenials.day(k, dow(), weekMask(id), isAfk(id), minutesToday(id), dailyMinutes());
    }

    /** Scrive il motivo del rifiuto (errore scritto, via feedback centralizzato) e ne da' la riga di tooltip. */
    private void deny(Player player, RewardDenials.Denial d) {
        plugin.sendDefault(player, d.key(), RewardDenials.DEFAULTS.get(d.key()), d.repl());
    }

    private String reasonLine(RewardDenials.Denial d) {
        String raw = plugin.messageText(d.key(), RewardDenials.DEFAULTS.get(d.key()));
        return "&cNon puoi ritirare perché: &f" + RewardDenials.render(d, raw);
    }

    private void claimDaily(Player player, Holder holder) {
        AmmoManager a = plugin.getAmmo();
        UUID pid = player.getUniqueId();
        RewardDenials.Denial no = dayDenial(pid, dow());
        if (no != null) {
            deny(player, no);
            return;
        }
        int k = dow();
        int amount = dailyReward(pid, k);
        a.setCounter(player, "rw_wkstart", monday());
        a.setCounter(player, "rw_wkmask", weekMask(pid) | (1 << k));
        a.setCounter(player, "rw_dayclaim", (int) today());
        a.setCounter(player, "rw_days", daysClaimed(pid) + 1);
        give(player, new Reward("coin", amount));
        plugin.getMovements().record(player.getUniqueId(), MovementLog.Type.REWARD,
                "Ha ritirato la ricompensa giornaliera di " + DAY_IT[k] + " (" + amount + " coin)");
        plugin.send(player, "daily-claimed", "%coin%", String.valueOf(amount),
                "%day%", String.valueOf(k + 1));
        openDaily(player, holder.mainPage, false);
    }

    // ------------------------------------------------------------------
    //  Ritirare un livello
    // ------------------------------------------------------------------

    private void claimLevel(Player player, Holder holder, String type, int level) {
        BitSet bits = claims(player.getUniqueId(), type);
        RewardDenials.Denial no = levelDenial(player.getUniqueId(), type, level);
        if (no != null) {
            deny(player, no);
            return;
        }
        bits.set(level);
        saveClaims(player.getUniqueId(), type, bits);
        List<Reward> rw = rewardsOf(type, level);
        give(player, rw);
        plugin.getMovements().record(player.getUniqueId(), MovementLog.Type.REWARD,
                "Ha ritirato il livello " + level + " (" + italianType(type) + "): " + rewardNames(rw));
        plugin.send(player, "reward-claimed", "%level%", String.valueOf(level), "%reward%", rewardNames(rw));
        plugin.playConfiguredSound(player.getLocation(), GUI + "sounds.claim");
        if (!type.equals("pass") && expPerClaim() > 0) {
            int before = reached(player, "pass");
            add(player, "rw_exp", expPerClaim());
            plugin.send(player, "reward-exp", "%exp%", String.valueOf(expPerClaim()),
                    "%level%", String.valueOf(reached(player, "pass")), "%before%", String.valueOf(before));
        }
        openLevels(player, type, holder.mainPage, holder.page, false);
    }

    // ------------------------------------------------------------------
    //  Testi e oggetti della GUI
    // ------------------------------------------------------------------

    /** Un valore leggibile: per il tempo di gioco ore e minuti (1h, 6h, 1h 30min), per gli altri il numero. */
    private String fmtValue(String type, long v) {
        if (!type.equals("play")) {
            return String.valueOf(v);
        }
        long h = v / 60;
        long m = v % 60;
        if (h == 0) {
            return m + "min";
        }
        return m == 0 ? h + "h" : h + "h " + m + "min";
    }

    private String needText(String type, long need) {
        String pattern = plugin.getConfig().getString(GUI + "types." + type + ".need", "serve &f%need%");
        return pattern.replace("%need%", fmtValue(type, need));
    }

    private String typeName(String type) {
        return plugin.getConfig().getString(GUI + "types." + type + ".name", type);
    }

    private String[] repl(UUID player, String type) {
        List<String> r = new ArrayList<>();
        r.add("%coin%");
        // coin / blockcoin: offline con i comandi in coda (PlayerCounters, coda offline unica)
        PlayerCounters pc = plugin.getCounters();
        r.add(String.valueOf(pc != null ? pc.value(player, PlayerCounters.Item.COIN) : cnt(player, "coin")));
        r.add("%blockcoin%");
        r.add(String.valueOf(pc != null ? pc.value(player, PlayerCounters.Item.BLOCKCOIN) : cnt(player, "blockcoin")));
        r.add("%type%");
        r.add(BlockMania.stripCodes(typeName(type)));
        if (type.equals("daily")) {
            int have = Math.min(dailyMinutes(), minutesToday(player));
            r.addAll(List.of("%day%", String.valueOf(daysClaimed(player)),
                    "%minutes%", String.valueOf(have),
                    "%need%", String.valueOf(dailyMinutes()),
                    "%left%", String.valueOf(Math.max(0, dailyMinutes() - have)),
                    "%coin_reward%", String.valueOf(dailyReward(player, dow()))));
        } else {
            int levels = levelsOf(type);
            int reach = reached(player, type);
            int claimed = claims(player, type).cardinality();
            long have = stat(player, type);
            r.addAll(List.of("%level%", String.valueOf(reach),
                    "%max%", String.valueOf(levels),
                    "%claimed%", String.valueOf(claimed),
                    "%unclaimed%", String.valueOf(Math.max(0, reach - claimed)),
                    "%have%", String.valueOf(have),
                    "%have_text%", fmtValue(type, have),
                    "%next%", reach >= levels ? "-" : String.valueOf(threshold(type, reach + 1)),
                    "%next_text%", reach >= levels ? "-" : fmtValue(type, threshold(type, reach + 1)),
                    "%left%", reach >= levels ? "0" : String.valueOf(Math.max(0, threshold(type, reach + 1) - have)),
                    "%left_text%", reach >= levels ? "0" : fmtValue(type, Math.max(0, threshold(type, reach + 1) - have)),
                    "%exp%", String.valueOf(cnt(player, "rw_exp")),
                    "%exp_level%", String.valueOf(expPerLevel())));
        }
        return r.toArray(new String[0]);
    }

    private ItemStack pane(int cmd, String name, List<String> lore, String[] r, boolean hide) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        Material m = Material.matchMaterial(plugin.getConfig().getString(GUI + "invisible.material", "GLASS_PANE"));
        ItemStack stack = new ItemStack(m == null || !m.isItem() ? Material.GLASS_PANE : m);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(cmd);
        if (hide) {
            meta.setHideTooltip(true);
        } else {
            meta.displayName(plugin.text(name, r));
            if (!lore.isEmpty()) {
                List<Component> lines = new ArrayList<>();
                for (String line : lore) {
                    lines.add(plugin.text(line, r));
                }
                meta.lore(lines);
            }
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private int invisibleCmd() {
        return plugin.getConfig().getInt(GUI + "invisible.cmd", 999);
    }

    private int iconCmd(String key, int def) {
        return plugin.getConfig().getInt(GUI + "cmds." + key, def);
    }

    private List<String> loreOf(String path, List<String> def) {
        var c = plugin.getConfig();
        return c.isList(path) ? c.getStringList(path) : def;
    }

    private List<Integer> slots(String name, int... def) {
        var c = plugin.getConfig();
        List<Integer> out = new ArrayList<>();
        if (c.isList(GUI + "slots." + name)) {
            for (Integer i : c.getIntegerList(GUI + "slots." + name)) {
                if (i >= 0 && i < SIZE) {
                    out.add(i);
                }
            }
        } else {
            for (int i : def) {
                out.add(i);
            }
        }
        return out;
    }

    private void put(Inventory inv, Holder holder, int slot, ItemStack item, String action) {
        inv.setItem(slot, item);
        if (action != null) {
            holder.actions.put(slot, action);
        } else {
            holder.actions.remove(slot);
        }
    }

    private void fillBase(Inventory inv, Holder holder, String[] r, boolean backClose) {
        var c = plugin.getConfig();
        holder.actions.clear();
        String closeName = backClose ? c.getString(GUI + "back.name", "&cindietro")
                : c.getString(GUI + "close.name", "&cchiudi");
        boolean sub = holder.kind.equals("levels") || holder.kind.equals("daily");
        for (int slot : slots(sub ? "close-pop" : "close", sub ? new int[]{1} : new int[]{0, 1})) {
            put(inv, holder, slot, pane(invisibleCmd(), closeName, List.of(), r, false), backClose ? "back" : "close");
        }
    }

    // ------------------------------------------------------------------
    //  Pagina principale
    // ------------------------------------------------------------------

    private List<Map<?, ?>> pages() {
        List<Map<?, ?>> list = plugin.getConfig().getMapList(GUI + "pages");
        return list;
    }

    private int pageCount() {
        return Math.max(1, pages().size());
    }

    private String pageImage(int page) {
        String forced = imageOverride.get("main:" + page);
        if (forced != null && !forced.isEmpty()) {
            return forced;
        }
        List<Map<?, ?>> p = pages();
        String normal = plugin.getConfig().getString(GUI + "image-main", "㴀");
        if (page >= 0 && page < p.size() && p.get(page).get("image") != null) {
            normal = String.valueOf(p.get(page).get("image"));
        }
        return img("main", normal);
    }

    private List<String> pageTypes(int page) {
        List<String> out = new ArrayList<>();
        List<Map<?, ?>> p = pages();
        if (page >= 0 && page < p.size() && p.get(page).get("types") instanceof List<?> l) {
            for (Object o : l) {
                out.add(String.valueOf(o).toLowerCase(Locale.ROOT));
            }
        } else {
            for (int i = 0; i < 10 && i < TYPES.length; i++) {
                out.add(TYPES[i]);
            }
        }
        return out;
    }

    /** Riga (1-5) e gruppo (0 sinistra, 1 destra) della tipologia numero i. */
    private static int rowOf(int i) {
        return 1 + (i % 5);
    }

    private static int groupOf(int i) {
        return i / 5;
    }

    private void fillMain(Inventory inv, Holder holder, UUID player) {
        var c = plugin.getConfig();
        String[] r = repl(player, "broken");
        fillBase(inv, holder, r, false);
        int pages = pageCount();
        for (int slot : slots("info", 7, 8)) {
            put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "info.name", "&6informazioni"),
                    loreOf(GUI + "info.lore", List.of()), r, false), null);
        }
        String[] pr = {"%page%", String.valueOf(holder.page + 1), "%pages%", String.valueOf(pages)};
        for (int slot : slots("main-bar", 3, 4, 5)) {
            put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "page.name", "&7pagina &f%page%&8/&f%pages%"),
                    List.of(), pr, false), null);
        }
        if (holder.page > 0) {
            for (int slot : slots("main-prev", 2)) {
                put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "page-prev.name", "&7pagina precedente"),
                        List.of(), pr, false), "page:-1");
            }
        }
        if (holder.page < pages - 1) {
            for (int slot : slots("main-next", 6)) {
                put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "page-next.name", "&7pagina successiva"),
                        List.of(), pr, false), "page:1");
            }
        }
        List<String> types = pageTypes(holder.page);
        for (int i = 0; i < types.size() && i < 10; i++) {
            String type = types.get(i);
            if (!known(type)) {
                continue;
            }
            String[] tr = repl(player, type);
            boolean daily = type.equals("daily");
            String name = daily ? dailyName(player) : c.getString(GUI + "types." + type + ".name", type);
            List<String> lore = daily ? loreOf(GUI + "daily.states." + dailyKey(player) + ".lore", List.of())
                    : loreOf(GUI + "types." + type + ".lore", List.of());
            int row = rowOf(i);
            int firstCol = groupOf(i) == 0 ? 0 : 5;
            for (int col = firstCol; col < firstCol + 4; col++) {
                put(inv, holder, row * 9 + col, pane(invisibleCmd(), name, lore, tr, false), "type:" + type);
            }
        }
    }

    private String dailyKey(UUID player) {
        return dailyClaimedToday(player) ? "claimed" : dailyReady(player) ? "ready" : "wait";
    }

    private String dailyName(UUID player) {
        return plugin.getConfig().getString(GUI + "daily.states." + dailyKey(player) + ".name", "&fricompensa giornaliera");
    }

    // ------------------------------------------------------------------
    //  Percorso dei livelli (e battlepass)
    // ------------------------------------------------------------------

    private int perPage(String type) {
        return type.equals("pass") ? 7 : PATH.length;
    }

    private int pagesOf(String type) {
        return Math.max(1, (levelsOf(type) + perPage(type) - 1) / perPage(type));
    }

    /** Primo livello mostrato in una pagina: l'ultima pagina e' sempre piena (mostra gli ultimi 'per pagina' livelli, anche se si ripetono). */
    int firstOf(String type, int page) {
        return RewardDenials.firstLevel(levelsOf(type), perPage(type), page);
    }

    private int slotOf(String type, int index) {
        if (type.equals("pass")) {
            return PASS_FIRST + index;
        }
        return PATH[index][0] * 9 + PATH[index][1];
    }

    private String[] levelRepl(UUID player, String type, int level, String[] general) {
        BitSet bits = claims(player, type);
        int reach = reached(player, type);
        long have = stat(player, type);
        long need = threshold(type, level);
        String state = bits.get(level) ? "claimed" : level <= reach ? "ready" : "locked";
        String[] mine = {"%number%", String.valueOf(level),
                "%need%", String.valueOf(need),
                "%need_text%", needText(type, need),
                "%missing%", String.valueOf(Math.max(0, need - have)),
                "%missing_text%", fmtValue(type, Math.max(0, need - have)),
                "%reward%", rewardNames(rewardsOf(type, level)),
                "%state%", state};
        String[] out = new String[mine.length + general.length];
        System.arraycopy(mine, 0, out, 0, mine.length);
        System.arraycopy(general, 0, out, mine.length, general.length);
        return out;
    }

    private void fillLevels(Inventory inv, Holder holder, UUID player) {
        var c = plugin.getConfig();
        String type = holder.type;
        String[] general = repl(player, type);
        fillBase(inv, holder, general, true);
        int levels = levelsOf(type);
        int per = perPage(type);
        int pages = pagesOf(type);
        holder.page = Math.max(0, Math.min(holder.page, pages - 1));
        BitSet bits = claims(player, type);
        int reach = reached(player, type);

        for (int slot : slots("info-pop", 7)) {
            put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "types." + type + ".name", type),
                    loreOf(GUI + (type.equals("pass") ? "pass.info-lore" : "level-info-lore"), List.of()), general, false), null);
        }
        for (int slot : slots("bar-pop", 3, 4, 5)) {
            put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "types." + type + ".name", type),
                    loreOf(GUI + "types." + type + ".lore", List.of()), general, false), null);
        }
        String[] pr = {"%page%", String.valueOf(holder.page + 1), "%pages%", String.valueOf(pages)};
        for (int slot : slots("nav-bar", 48, 49, 50)) {
            put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "page.name", "&7pagina &f%page%&8/&f%pages%"),
                    List.of(), pr, false), null);
        }
        if (holder.page > 0) {
            for (int slot : slots("nav-prev", 47)) {
                put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "page-prev.name", "&7pagina precedente"),
                        List.of(), pr, false), "scroll:-1");
            }
        }
        if (holder.page < pages - 1) {
            for (int slot : slots("nav-next", 51)) {
                put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "page-next.name", "&7pagina successiva"),
                        List.of(), pr, false), "scroll:1");
            }
        }
        for (int i = 0; i < per; i++) {
            int level = firstOf(type, holder.page) + i;
            if (level > levels) {
                break;
            }
            boolean claimed = bits.get(level);
            boolean ready = !claimed && level <= reach;
            String key = claimed ? "claimed" : ready ? "ready" : "locked";
            String[] r = levelRepl(player, type, level, general);
            int cmd = claimed ? iconCmd("barrel-empty", 514) : ready ? iconCmd("barrel-gold", 511) : iconCmd("chest", 510);
            String name = c.getString(GUI + "level-states." + key + ".name", "&flivello %number%");
            List<String> lore = new ArrayList<>();
            for (String line : loreOf(GUI + "level-states." + key + ".lore", List.of())) {
                if (line.contains("%reward_lines%")) {
                    for (Reward rw : rewardsOf(type, level)) {
                        lore.add(line.replace("%reward_lines%", rewardName(rw)));
                    }
                } else {
                    lore.add(line);
                }
            }
            // un livello raggiunto ma con prima altri da ritirare resta "da ritirare" nella grafica, ma il click rifiuta e dice quale ritirare
            RewardDenials.Denial why = levelDenial(player, type, level);
            if (why != null && (!ready || why.key().equals("rw-deny-order"))) {
                lore.add("");
                lore.add(reasonLine(why));
            }
            put(inv, holder, slotOf(type, i), pane(cmd, name, lore, r, false), ready && why == null ? "claim:" + level : "deny:" + level);
        }
    }

    // ------------------------------------------------------------------
    //  Giornaliera
    // ------------------------------------------------------------------

    /** Slot del bottone RITIRA (popup giornaliera): 5 colonne x 2 righe sotto la barra. */
    private static final int[] DAILY_BTN_SLOTS = {38, 39, 40, 41, 42, 47, 48, 49, 50, 51};

    private void fillDaily(Inventory inv, Holder holder, UUID player) {
        var c = plugin.getConfig();
        String[] r = repl(player, "daily");
        fillBase(inv, holder, r, true);
        for (int slot : slots("info-pop", 7)) {
            put(inv, holder, slot, pane(invisibleCmd(), c.getString(GUI + "info.name", "&6informazioni"),
                    loreOf(GUI + "daily.info-lore", List.of()), r, false), null);
        }
        for (int slot : slots("bar-pop", 3, 4, 5)) {
            put(inv, holder, slot, pane(invisibleCmd(), dailyName(player),
                    loreOf(GUI + "daily.states." + dailyKey(player) + ".lore", List.of()), r, false), null);
        }
        int today = dow();
        int mask = weekMask(player);
        for (int k = 0; k < 7; k++) {
            String st = dayState(player, k, mask);
            int cmd = st.equals("done") ? iconCmd("barrel-empty", 514) : st.equals("ready") ? iconCmd("barrel-gold", 511) : iconCmd("chest", 510);
            String state = st.equals("done") ? "&7stato: &aritirato"
                    : st.equals("ready") ? "&eclicca per ritirare"
                    : k < today ? "&7stato: &cperso (non si puo' piu' ritirare)"
                    : k == today ? "&7stato: &cancora da maturare" : "&7stato: &8non ancora disponibile";
            List<String> lore = new ArrayList<>(List.of("&7premio: &e" + dailyReward(player, k) + " coin", "", state));
            RewardDenials.Denial why = st.equals("ready") ? null : dayDenial(player, k);
            if (why != null) {
                lore.add("");
                lore.add(reasonLine(why));
            }
            put(inv, holder, PASS_FIRST + k, pane(cmd, "&fgiorno &e" + (k + 1) + " &8(" + DAY_IT[k] + ")", lore, r, false),
                st.equals("ready") ? "daily" : "dday:" + k);
        }
        boolean ready = dailyReady(player);
        String bname = ready ? "&aritira " + dailyReward(player, today) + " coin" : dailyClaimedToday(player) ? "&cgia' ritirata" : "&7bloccata";
        List<String> blore = loreOf(GUI + "daily.states." + dailyKey(player) + ".lore", List.of());
        for (int slot : DAILY_BTN_SLOTS) {
            put(inv, holder, slot, pane(invisibleCmd(), bname, blore, r, false), ready ? "daily" : "dday:" + today);
        }
    }

    // ------------------------------------------------------------------
    //  Titoli (immagine + tacchette + numeri)
    // ------------------------------------------------------------------

    private static String letters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch > ' ' && ch < 0x7F) {
                sb.append((char) (base + ch));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    /** Larghezza in pixel di un testo scritto con le lettere del pack (senza l'ultimo pixel vuoto). */
    private static int textAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            int w = ch == ' ' ? 4 : FontMetrics.width(ch);
            total += w < 0 ? 6 : w;
        }
        return total;
    }

    private static int textWidth(String text) {
        return Math.max(0, textAdvance(text) - 1);
    }

    private GuiTitle newTitle(String image) {
        var c = plugin.getConfig();
        String raw = "&f{shift:-15}" + image;
        // l'avanzamento si misura sempre come la prima immagine (stessa larghezza per tutte)
        String measure = "&f{shift:-15}" + c.getString(GUI + "image-main", "㴀");
        GuiTitle t = new GuiTitle(plugin);
        t.text(raw, c.getString(GUI + "title.font", ""), GUI + "title", measure);
        if (staffTitle()) {
            // vista staff: stessa immagine originale + pulsante RESET blu (glifo U+E201 del font minecraft:mines, 186 veri)
            // al posto di "info". x = cursore - 186 tiene il pulsante nello stesso pixel dell'immagine anche se
            // l'immagine originale e' dichiarata piu' stretta di 186 e lascia il cursore dove lo lasciava prima.
            int before = t.cursor();
            t.at(before - 186, "&f" + STAFF_RESET, "minecraft:mines", 186);
        }
        return t;
    }

    private String font() {
        return plugin.getConfig().getString(GUI + "title.font", "");
    }

    /** Scrive un testo con le lettere del pack, centrato su centerX (pixel del titolo), con l'ombra. */
    private void centeredText(GuiTitle t, String text, char base, char shadowBase, String color, int centerX) {
        int start = centerX - textWidth(text) / 2;
        if (plugin.getConfig().getBoolean(GUI + "text-shadow", true)) {
            t.at(start + 1, GuiTitle.shadowCode(plugin) + letters(text, shadowBase), font(), textAdvance(text));
        }
        t.at(start, color + letters(text, base), font(), textAdvance(text));
    }

    private static int tinyAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            total += ch == ' ' ? 4 : (ch == 'i' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static String tinyLetters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch < 128 && Character.isLetterOrDigit(ch)) {
                sb.append((char) (base + ch));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    /** Testo piccolo (minuscolo, 5 pixel) centrato su centerX con l'ombra. */
    private void centeredTiny(GuiTitle t, String text, int centerX) {
        int adv = tinyAdvance(text);
        int start = centerX - Math.max(0, adv - 1) / 2;
        if (plugin.getConfig().getBoolean(GUI + "text-shadow", true)) {
            t.at(start + 1, GuiTitle.shadowCode(plugin) + tinyLetters(text, TINY_SHADOW_BASE), font(), adv);
        }
        t.at(start, "&f" + tinyLetters(text, TINY_BASE), font(), adv);
    }

    /** Barra verde: il testo e' piccolo (tiny) ma il numero resta normale. pattern contiene %n%. */
    private void barText(GuiTitle t, String pattern, int number, int centerX) {
        int at = pattern.indexOf("%n%");
        String before = (at < 0 ? pattern : pattern.substring(0, at)).toLowerCase(Locale.ROOT);
        String after = at < 0 ? "" : pattern.substring(at + 3).toLowerCase(Locale.ROOT);
        String num = at < 0 ? "" : String.valueOf(number);
        int wBefore = tinyAdvance(before);
        int wNum = num.isEmpty() ? 0 : textAdvance(num);
        int wAfter = tinyAdvance(after);
        int total = wBefore + wNum + wAfter - 1;
        int x = centerX - total / 2;
        boolean shadow = plugin.getConfig().getBoolean(GUI + "text-shadow", true);
        if (!before.isEmpty()) {
            if (shadow) {
                t.at(x + 1, GuiTitle.shadowCode(plugin) + tinyLetters(before, TINY_SHADOW_BASE), font(), wBefore);
            }
            t.at(x, "&f" + tinyLetters(before, TINY_BASE), font(), wBefore);
        }
        x += wBefore;
        if (!num.isEmpty()) {
            if (shadow) {
                t.at(x + 1, GuiTitle.shadowCode(plugin) + letters(num, BAR2_SHADOW_BASE), font(), wNum);
            }
            t.at(x, "&f" + letters(num, BAR2_BASE), font(), wNum);
            x += wNum;
        }
        if (!after.isEmpty()) {
            if (shadow) {
                t.at(x + 1, GuiTitle.shadowCode(plugin) + tinyLetters(after, TINY_SHADOW_BASE), font(), wAfter);
            }
            t.at(x, "&f" + tinyLetters(after, TINY_BASE), font(), wAfter);
        }
    }

    /** Numero pagina (1/7) nella barra in basso dei percorsi. */
    private void navNumber(GuiTitle t, int page, int pages) {
        String plain = (page + 1) + "/" + pages;
        int center = plugin.getConfig().getInt(GUI + "page-center", 73);
        int start = center - GuiTitle.widthOf(plugin, "nav", plain) / 2;
        t.number(start, "nav", "nav-shadow", plugin.getConfig().getBoolean(GUI + "text-shadow", true), plain, font());
    }

    private void numberAt(GuiTitle t, int row, String text, int centerX) {
        String set = "lvl" + row;
        int start = centerX - GuiTitle.widthOf(plugin, set, text) / 2;
        t.number(start, set, set + "-shadow", plugin.getConfig().getBoolean(GUI + "text-shadow", true), text, font());
    }

    /** n tacchette (0-7) dalla x indicata (pixel dell'immagine) alla riga 1-5: prime rosse, di mezzo gialle, ultime verdi. */
    private void ticks(GuiTitle t, int row, int xImage, int n) {
        if (n <= 0) {
            return;
        }
        StringBuilder sb = new StringBuilder("&f");
        int color = n <= 2 ? 0 : n <= 5 ? 1 : 2;   // tutte le tacchette hanno lo stesso colore
        for (int k = 0; k < Math.min(7, n); k++) {
            sb.append((char) (TICK_BASE + 0x10 * color + (row - 1)));
        }
        t.at(xImage + IMG, sb.toString(), font(), 4 * Math.min(7, n));
    }

    private int tickCount(UUID player, String type) {
        if (type.equals("daily")) {
            if (dailyClaimedToday(player)) {
                return 7;
            }
            return Math.min(7, minutesToday(player) * 7 / dailyMinutes());
        }
        int levels = levelsOf(type);
        return Math.min(7, reached(player, type) * 7 / levels);
    }

    // ------------------------------------------------------------------
    //  Titolo della GUI nella barra grigia in alto (stesso font e stessa quota del codice dei ticket)
    // ------------------------------------------------------------------

    private static final String STAFF_RESET = "\uE201";    // pulsante reset blu (font minecraft:mines, pack v3)
    private static final char BAR_TITLE = '\uf100';    // font default (stessi glifi di UserProfilePowers.topTitle), lettere
    private static final char BAR_TITLE_SH = '\uf200'; // ombra
    private static final int BAR_TITLE_CENTER = 94 + IMG; // centro della barra in alto (come Tickets.tinyText(.., 94, ..))
    private static final int BAR_TITLE_MAX = 112;         // larghezza massima (pixel) del testo nella barra

    /** Cursore (pixel) alla fine dell'ultimo titolo composto da barTitle: serve per ridisegnare il titolo scurito sotto una conferma. */
    private int lastCursor;

    private boolean staffTitle() {
        return imageOverride.containsKey("staff");
    }

    /**
     * Titolo della barra: nella vista staff "<COSA> DI <NOME>"; se non entra si prova la parola accorciata
     * ("RICOMP DI NOME", "RICOMP NOME") e alla fine solo "<COSA>": il nome non si taglia mai a meta' (come UpgradeManager.barTitle).
     */
    private String barTitleText(UUID target, String what) {
        String base = what.toUpperCase(Locale.ROOT);
        if (!staffTitle() || target == null) {
            return base;
        }
        String name = UserProfilePowers.nameOf(target).toUpperCase(Locale.ROOT).replace('_', ' ');
        String shortBase = base.length() > 6 ? base.substring(0, 6) : base;
        for (String cand : new String[] {base + " DI " + name, shortBase + " DI " + name, shortBase + " " + name}) {
            if (tinyAdvance(cand) <= BAR_TITLE_MAX) {
                return cand;
            }
        }
        return base;
    }

    /** Scrive il titolo centrato nella barra in alto. Il font tiny2 non ha lo spazio: ogni parola e' scritta a parte. */
    private GuiTitle barTitle(GuiTitle t, UUID target, String what) {
        String text = barTitleText(target, what).trim();
        StringBuilder safe = new StringBuilder();
        for (char ch : text.toCharArray()) {
            safe.append(ch < 128 && Character.isLetterOrDigit(ch) ? ch : ' ');
        }
        text = safe.toString().replaceAll(" +", " ").trim();
        while (tinyAdvance(text) > BAR_TITLE_MAX && text.length() > 1) {
            text = text.substring(0, text.length() - 1).trim();
        }
        if (text.isEmpty()) {
            lastCursor = t.cursor();
            return t;
        }
        boolean shadow = plugin.getConfig().getBoolean(GUI + "text-shadow", true);
        int start = BAR_TITLE_CENTER - Math.max(0, tinyAdvance(text) - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            if (shadow) {
                t.at(start + off + 1, GuiTitle.shadowCode(plugin) + tinyLetters(w, BAR_TITLE_SH), "", wa);
            }
            t.at(start + off, "&f" + tinyLetters(w, BAR_TITLE), "", wa);
            off += wa + 4;
        }
        lastCursor = t.cursor();
        return t;
    }

    private Component titleMain(UUID player, int page) {
        return mainTitle(player, page).build();
    }

    /** Titolo della pagina principale (immagine, tacchette, livelli, numero pagina, nome): convenzione IMG, cursore 7 px indietro. */
    private GuiTitle mainTitle(UUID player, int page) {
        var c = plugin.getConfig();
        GuiTitle t = newTitle(pageImage(page));
        List<String> types = pageTypes(page);
        for (int i = 0; i < types.size() && i < 10; i++) {
            String type = types.get(i);
            if (!known(type)) {
                continue;
            }
            int row = rowOf(i);
            int group = groupOf(i);
            ticks(t, row, group == 0 ? 35 : 125, tickCount(player, type));
            int center = (group == 0 ? 76 : 166) + IMG;
            if (type.equals("daily")) {
                boolean ready = dailyReady(player);
                centeredText(t, ready ? c.getString(GUI + "daily.yes", "SI") : c.getString(GUI + "daily.no", "NO"),
                        CELL_BASE, CELL_SHADOW_BASE, ready ? "&a" : "&c", center - 2);
            } else {
                numberAt(t, row, String.valueOf(reached(player, type)), center);
            }
        }
        // numero della pagina nella barra in alto (1/2)
        String plain = (page + 1) + "/" + pageCount();
        int center = c.getInt(GUI + "page-center", 73);
        int start = center - GuiTitle.widthOf(plugin, "main", plain) / 2;
        t.number(start, "main", "main-shadow", c.getBoolean(GUI + "text-shadow", true), plain, font());
        barTitle(t, player, "ricompense");
        return t;
    }

    /** Scarto della convenzione IMG: l'immagine e' dichiarata 179 ma avanza 186 (il cursore resta 7 px indietro). */
    private static final int IMG_SHIFT = 7;
    /** Avanzamento reale dei pannelli solo-popup U+3D05/U+3D06 (ultima colonna opaca x = 173, +2). */
    private static final int PANEL_ADV = 175;

    /** Titoli corti dei tipi per il riquadro del popup (max ~66 px di tiny); config: rewards-gui.types.<tipo>.title. */
    private static final Map<String, String> SHORT_TITLE = Map.of("broken", "BLOCCHI", "hits", "COLPITI", "bc_earned", "BCOIN GUAD",
            "bc_spent", "BCOIN SPESI", "coin_earned", "COIN GUAD", "coin_spent", "COIN SPESI", "platinum", "PLATINO", "play", "TEMPO",
            "pass", "BATTLEPASS");

    /** Larghezza della targhetta col numero (tiny: '1' = 3 px, altre cifre 5 px, 1 px tra le cifre, +5): 8..20, sempre pari. */
    private static int tagWidth(int number) {
        return 5 + GnUi.tinyWidth(String.valueOf(number));
    }

    /**
     * Base dei popup (G3, sistema velo + popup trasparente): la pagina principale VERA a colori pieni (stesso titolo di mainTitle,
     * barra "RICOMPENSE" compresa), poi il velo traslucido (un solo glifo, linguetta esclusa); il chiamante scrive il popup.
     * Ritorna il GuiTitle col cursore REALE (come gli sfondi a 186).
     */
    private GuiTitle veiledMain(UUID player, int mainPage) {
        GuiTitle under = mainTitle(player, Math.max(0, Math.min(mainPage, pageCount() - 1)));
        GuiTitle t = new GuiTitle(plugin);
        t.atComponent(0, under.build(), under.cursor() + IMG_SHIFT);
        GnUi.glyph(t, "ric.velo");
        return t;
    }

    /** Intestazione comune: pulsante RESET blu (vista staff) al posto della i, titolo nel riquadro di descrizione, "n/N" sotto. */
    private void popupHeader(GuiTitle t, String title) {
        GnUi.tinyC2(plugin, t, title, 189, 36, 66, "&f", true);   // testata nella riga slot alta: anello y32..47, lettere y37..41
    }

    private Component titleLevels(UUID player, String type, int page, int mainPage) {
        boolean pass = type.equals("pass");
        GuiTitle t = veiledMain(player, mainPage);
        int levels = levelsOf(type);
        int per = perPage(type);
        int pages = pagesOf(type);
        int reach = reached(player, type);
        BitSet bits = claims(player, type);
        GnUi.glyph(t, pass ? "pas.base" : "liv.base");
        if (pass) {
            int first = firstOf(type, page);
            int on = Math.max(0, Math.min(per, reach - first + 1));
            if (on > 0) {
                GnUi.glyph(t, "pas.bin_" + on);
            }
        } else {
            for (int i = 1; i <= per - 1; i++) {
                int arrive = firstOf(type, page) + i;
                if (arrive <= levels && arrive <= reach) {
                    GnUi.glyph(t, "liv.link_" + i);   // cavo verde: il livello d'arrivo e' raggiunto
                }
            }
        }
        if (staffTitle()) {
            GnUi.glyph(t, "ric.reset");
        }
        // celle: targhetta numero (verde = ritirato, blu = da ritirare con cornice blu, grigia = bloccato); i numeri dopo, in font tiny
        List<int[]> digits = new ArrayList<>();   // {x, y, numero}
        for (int i = 0; i < per; i++) {
            int level = firstOf(type, page) + i;
            if (level > levels) {
                break;
            }
            String st = bits.get(level) ? "done" : level <= reach ? "ready" : "locked";
            int w = tagWidth(level);
            if (pass) {
                if (st.equals("ready")) {
                    GnUi.glyph(t, "pas.plate_" + (i + 1));
                }
                GnUi.glyph(t, "pas." + st + "_w" + w, 18 * i);
                digits.add(new int[]{33 + 18 * i + 8 - w / 2 + 3, 77, level});
            } else {
                int[] colK = {0, 1, 2, 3, 3, 2, 1, 0};
                int row = i < 4 ? 1 : 2;
                GnUi.glyph(t, "liv." + st + "_r" + row + "_w" + w, 36 * colK[i]);
                digits.add(new int[]{33 - 4 + 3 + 36 * colK[i], row == 1 ? 67 : 103, level});
            }
        }
        for (int[] d : digits) {
            GnUi.tinyLeft(t, String.valueOf(d[2]), d[0], d[1], "&f", GuiTitle.shadowCode(plugin));
        }
        popupHeader(t, plugin.getConfig().getString(GUI + "types." + type + ".title", SHORT_TITLE.getOrDefault(type, type.toUpperCase(Locale.ROOT))));
        if (pass) {
            int first = firstOf(type, page);
            GnUi.tinyC2(plugin, t, "LIVELLI " + first + "-" + Math.min(levels, first + per - 1), 189, 116, 120, "&#535353", false);
        }
        GnUi.digitsCentered(plugin, t, (page + 1) + "/" + pages, 94, "minecraft:num_y129");
        lastCursor = t.cursor();
        return t.build();
    }

    private Component titleDaily(UUID player, int mainPage) {
        GuiTitle t = veiledMain(player, mainPage);
        int today = dow();
        int mask = weekMask(player);
        String key = dailyKey(player);
        GnUi.glyph(t, "day.base");
        boolean todayOn = key.equals("ready") || key.equals("claimed");
        int on = todayOn ? today + 1 : today;
        if (on > 0) {
            GnUi.glyph(t, "day.bin_" + on);
        }
        if (key.equals("ready")) {
            GnUi.glyph(t, "day.plate_" + (today + 1));
        }
        if (staffTitle()) {
            GnUi.glyph(t, "ric.reset");
        }
        int reward = dailyReward(player, today);
        String label = "RITIRA " + reward;
        if (key.equals("ready")) {
            int tw = GnUi.tinyWidth(label);
            int[] opts = {39, 41, 43, 45, 47, 49, 51, 53};
            int best = opts[0];
            for (int o : opts) {
                if (Math.abs(o - tw) < Math.abs(best - tw)) {
                    best = o;
                }
            }
            GnUi.glyph(t, "day.btn_ready_t" + best);
        } else {
            GnUi.glyph(t, "day.btn_" + (key.equals("claimed") ? "claimed" : "wait"));
        }
        for (int k = 0; k < 7; k++) {
            String st = dayState(player, k, mask);
            int w = tagWidth(k + 1);
            GnUi.glyph(t, "pas." + st + "_w" + w, 18 * k);
        }
        for (int k = 0; k < 7; k++) {
            int w = tagWidth(k + 1);
            GnUi.tinyLeft(t, String.valueOf(k + 1), 33 + 18 * k + 8 - w / 2 + 3, 77, "&f", GuiTitle.shadowCode(plugin));
        }
        popupHeader(t, "GIORNO " + (today + 1) + "/7");
        String line;
        if (key.equals("ready")) {
            line = "ORA PUOI RITIRARE";
        } else if (key.equals("claimed")) {
            line = today == 6 ? "PROSSIMA: LUNEDI" : "PROSSIMA: DOMANI";
        } else if (isAfk(player)) {
            line = "SEI AFK";
        } else {
            line = "GIOCATI " + Math.min(dailyMinutes(), minutesToday(player)) + "/" + dailyMinutes() + " MIN";
        }
        GnUi.tinyC2(plugin, t, line, 189, 63, 125, "&#535353", false);
        if (key.equals("ready")) {
            int tw = GnUi.tinyWidth(label);
            int best = 39;
            for (int o : new int[]{39, 41, 43, 45, 47, 49, 51, 53}) {
                if (Math.abs(o - tw) < Math.abs(best - tw)) {
                    best = o;
                }
            }
            int gx = 55 + (80 - (7 + 4 + best)) / 2;
            GnUi.tinyLeft(t, label, gx + 11, 121, "&f", "&#27779F");
        }
        lastCursor = t.cursor();
        return t.build();
    }

    // ------------------------------------------------------------------
    //  Aprire e usare
    // ------------------------------------------------------------------

    public void open(Player player) {
        openMain(player, 0, true);
    }

    public void openMain(Player player, int page, boolean sound) {
        Holder holder = new Holder("main");
        holder.page = Math.max(0, Math.min(page, pageCount() - 1));
        holder.mainPage = holder.page;
        Inventory inv = Bukkit.createInventory(holder, SIZE, titleMain(player.getUniqueId(), holder.page));
        holder.inventory = inv;
        fillMain(inv, holder, player.getUniqueId());
        player.openInventory(inv);
        if (sound) {
            plugin.playConfiguredSound(player.getLocation(), GUI + "sounds.open");
        }
    }

    /** Solo per /bm guitest ordine / ordinepass (CI): 10 livelli di "broken" (o del pass) raggiunti e nessuno ritirato, poi apre il percorso dalla prima pagina. */
    void testOrdine(Player p, String type) {
        String counter = type.equals("pass") ? "rw_exp" : "rw_broken";
        plugin.getAmmo().setCounter(p, counter, (int) Math.min(Integer.MAX_VALUE, threshold(type, 10)));
        saveClaims(p.getUniqueId(), type, new BitSet());
        openLevels(p, type, 0, 0, false);
    }

    /** Il percorso di una tipologia. page < 0 = la pagina dove si trova il livello raggiunto. */
    public void openLevels(Player player, String type, int mainPage, int page, boolean sound) {
        if (!known(type) || type.equals("daily")) {
            openMain(player, mainPage, sound);
            return;
        }
        Holder holder = new Holder("levels");
        holder.type = type;
        holder.mainPage = mainPage;
        int reach = reached(player, type);
        holder.page = page >= 0 ? page : Math.max(0, (Math.max(1, reach) - 1) / perPage(type));
        holder.page = Math.min(holder.page, pagesOf(type) - 1);
        Inventory inv = Bukkit.createInventory(holder, SIZE, titleLevels(player.getUniqueId(), type, holder.page, mainPage));
        holder.inventory = inv;
        fillLevels(inv, holder, player.getUniqueId());
        player.openInventory(inv);
        if (sound) {
            plugin.playConfiguredSound(player.getLocation(), GUI + "sounds.open");
        }
    }

    public void openDaily(Player player, int mainPage, boolean sound) {
        Holder holder = new Holder("daily");
        holder.type = "daily";
        holder.mainPage = mainPage;
        Inventory inv = Bukkit.createInventory(holder, SIZE, titleDaily(player.getUniqueId(), mainPage));
        holder.inventory = inv;
        fillDaily(inv, holder, player.getUniqueId());
        player.openInventory(inv);
        if (sound) {
            plugin.playConfiguredSound(player.getLocation(), GUI + "sounds.open");
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory clicked = event.getClickedInventory();
        if (clicked == null || !(clicked.getHolder() instanceof Holder)) {
            return;
        }
        String action = holder.actions.get(event.getSlot());
        if (action == null) {
            return;
        }
        if (action.equals("deny")) {
            plugin.playConfiguredSound(player.getLocation(), GUI + "sounds.error");
            return;
        }
        if (action.startsWith("deny:") || action.startsWith("dday:")) {
            try {
                int n = Integer.parseInt(action.substring(5));
                RewardDenials.Denial no = action.startsWith("deny:") ? levelDenial(player.getUniqueId(), holder.type, n)
                        : dayDenial(player.getUniqueId(), n);
                if (no != null) {
                    deny(player, no);
                } else {
                    plugin.playConfiguredSound(player.getLocation(), GUI + "sounds.error");
                }
            } catch (NumberFormatException ignored) {
                // azione non valida
            }
            return;
        }
        GuiSound.click(plugin, player);
        if (action.equals("close")) {
            player.closeInventory();
        } else if (action.equals("back")) {
            openMain(player, holder.mainPage, false);
        } else if (action.equals("daily")) {
            claimDaily(player, holder);
        } else if (action.startsWith("page:")) {
            try {
                openMain(player, holder.page + Integer.parseInt(action.substring(5)), false);
            } catch (NumberFormatException ignored) {
                // azione non valida
            }
        } else if (action.startsWith("type:")) {
            String type = action.substring(5);
            if (type.equals("daily")) {
                openDaily(player, holder.page, false);
            } else {
                openLevels(player, type, holder.page, -1, false);
            }
        } else if (action.startsWith("scroll:")) {
            try {
                openLevels(player, holder.type, holder.mainPage, holder.page + Integer.parseInt(action.substring(7)), false);
            } catch (NumberFormatException ignored) {
                // azione non valida
            }
        } else if (action.startsWith("claim:")) {
            try {
                claimLevel(player, holder, holder.type, Integer.parseInt(action.substring(6)));
            } catch (NumberFormatException ignored) {
                // azione non valida
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------
    //  Vista per lo staff (usata da UserProfileRewards): la GUI di 'target' con altre immagini e altre azioni
    // ------------------------------------------------------------------

    /**
     * Una GUI ricompense di 'target' costruita ma NON aperta (l'inventario vero lo crea UserProfileRewards col suo holder,
     * cosi' i click non passano da onClick di questa classe).
     * actions: slot -> "close", "back", "page:+-1", "scroll:+-1", "type:<tipo>", "lvl:<N>", "daily", "reset", "deny".
     */
    public record StaffView(ItemStack[] contents, Map<Integer, String> actions, Component title, int page, int pages, int cursor) {
    }

    /**
     * kind: main | levels | daily. images: sostituisce i glifi delle immagini (chiavi: main, main:N, levels, pass, daily-ready,
     * daily-wait); null o vuota = immagini normali. confirmImage: se non e' vuoto il titolo e' solo quell'immagine
     * (popup di conferma disegnato nell'immagine) e i numeri non si disegnano.
     */
    public StaffView staffView(UUID target, String kind, String type, int mainPage, int page,
                               Map<String, String> images, String confirmImage) {
        Map<String, String> old = imageOverride;
        imageOverride = images == null ? Map.of() : images;
        try {
            String k = kind == null ? "main" : kind;
            Holder holder = new Holder(k);
            holder.type = type == null ? "" : type;
            holder.mainPage = mainPage;
            Component title;
            int pages;
            boolean confirm = confirmImage != null && !confirmImage.isEmpty();
            switch (k) {
                case "levels" -> {
                    if (!known(holder.type) || holder.type.equals("daily")) {
                        holder.kind = "main";
                        return staffView(target, "main", "", mainPage, 0, images, confirmImage);
                    }
                    pages = pagesOf(holder.type);
                    holder.page = Math.max(0, Math.min(page, pages - 1));
                    title = confirm ? barTitle(newTitle(confirmImage), target, "ricompense").build() : titleLevels(target, holder.type, holder.page, mainPage);
                }
                case "daily" -> {
                    holder.type = "daily";
                    pages = 1;
                    holder.page = 0;
                    title = confirm ? barTitle(newTitle(confirmImage), target, "giornaliera").build() : titleDaily(target, mainPage);
                }
                default -> {
                    holder.kind = "main";
                    pages = pageCount();
                    holder.page = Math.max(0, Math.min(page, pages - 1));
                    holder.mainPage = holder.page;
                    title = confirm ? barTitle(newTitle(confirmImage), target, "ricompense").build() : titleMain(target, holder.page);
                }
            }
            Inventory inv = Bukkit.createInventory(holder, SIZE, title);
            holder.inventory = inv;
            switch (holder.kind) {
                case "levels" -> fillLevels(inv, holder, target);
                case "daily" -> fillDaily(inv, holder, target);
                default -> fillMain(inv, holder, target);
            }
            // il tasto "informazioni" diventa RESET
            String[] r = repl(target, holder.kind.equals("levels") ? holder.type : "broken");
            // azzerare: click normale, poi la conferma INDIETRO/CONFERMA (lo gestisce UserProfileRewards)
            String resetName = "&creset";
            List<String> resetLore = holder.kind.equals("levels")
                    ? List.of("&7azzera: &fi livelli di questo tipo", "", "&eclicca per azzerare (poi conferma)")
                    : holder.kind.equals("daily")
                    ? List.of("&7azzera: &fgiorni e ritiro di oggi", "", "&eclicca per azzerare (poi conferma)")
                    : List.of("&7azzera: &ftutte le ricompense", "", "&eclicca per azzerare (poi conferma)");
            List<Integer> resetSlots = holder.kind.equals("levels") || holder.kind.equals("daily") ? slots("info-pop", 7) : slots("info", 7, 8);
            for (int slot : resetSlots) {
                put(inv, holder, slot, pane(invisibleCmd(), resetName, resetLore, r, false), "reset");
            }
            if (holder.kind.equals("levels")) {
                int levels = levelsOf(holder.type);
                int per = perPage(holder.type);
                for (int i = 0; i < per; i++) {
                    int level = firstOf(holder.type, holder.page) + i;
                    if (level > levels) {
                        break;
                    }
                    int slot = slotOf(holder.type, i);
                    ItemStack it = inv.getItem(slot);
                    if (it != null && it.hasItemMeta()) {
                        ItemMeta meta = it.getItemMeta();
                        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
                        lore.add(plugin.color(" "));
                        lore.add(plugin.text("&eclicca per modificare"));
                        meta.lore(lore);
                        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
                        it.setItemMeta(meta);
                    }
                    holder.actions.put(slot, "lvl:" + level);
                }
            }
            return new StaffView(inv.getContents(), new HashMap<>(holder.actions), title, holder.page, pages, lastCursor);
        } finally {
            imageOverride = old;
        }
    }

    /**
     * Sfondo da scurire sotto un popup (conferma, popup comandi): la stessa vista di staffView, CON il nome nella barra in
     * alto, che cosi' resta identico (solo scurito) sotto il popup; i popup non scrivono un loro titolo.
     */
    public StaffView staffViewBackground(UUID target, String kind, String type, int mainPage, int page,
                                         Map<String, String> images) {
        return staffView(target, kind, type, mainPage, page, images, null);
    }

    /**
     * Solo il nome nella barra in alto della vista staff (stesso testo e posizione di staffView, convenzione del titolo
     * normale): serve a riscriverlo, scurito, sopra i popup comandi a pagina intera che coprono la barra.
     */
    public void staffBarTitle(GuiTitle t, UUID target, String kind, String type, Map<String, String> images) {
        Map<String, String> old = imageOverride;
        imageOverride = images == null ? Map.of() : images;
        try {
            String k = kind == null ? "main" : kind;
            String ty = type == null ? "" : type;
            // il percorso dei livelli e' un popup sopra la pagina principale: il titolo resta "ricompense"
            String what = k.equals("daily") && known(ty) ? "giornaliera" : "ricompense";
            barTitle(t, target, what);
        } finally {
            imageOverride = old;
        }
    }

    /** Numero massimo di livelli di una tipologia (per i popup dello staff). */
    public int staffMaxLevel(String type) {
        return known(type) ? levelsOf(type) : 0;
    }

    /** Righe di lore per l'icona exp del profilo staff: exp totale, livello del pass, quanto manca, ritiri. */
    public List<String> staffExpLines(UUID target) {
        int exp = cnt(target, "rw_exp");
        int levels = levelsOf("pass");
        int reach = reached(target, "pass");
        long per = expPerLevel();
        long into = Math.max(0, exp - threshold("pass", reach));
        int claimedPass = claims(target, "pass").cardinality();
        int claimedOthers = 0;
        for (String t : TYPES) {
            if (!t.equals("pass") && !t.equals("daily")) {
                claimedOthers += claims(target, t).cardinality();
            }
        }
        List<String> out = new ArrayList<>();
        out.add("&7exp: &f" + exp);
        out.add("&7livello pass: &f" + reach + "&8/&f" + levels);
        if (reach >= levels) {
            out.add("&7nel livello: &fmassimo");
        } else {
            out.add("&7nel livello: &f" + into + "&8/&f" + per);
            out.add("&7mancano: &f" + Math.max(0, per - into));
        }
        out.add("&7ritirati: &f" + claimedPass + "&8/&f" + reach);
        out.add("&7exp dai ritiri: &f" + ((long) claimedOthers * expPerClaim()));
        return out;
    }

    // ------------------------------------------------------------------
    //  Comandi admin: /bm ricompense exp ... e /bm ricompense livello ...
    // ------------------------------------------------------------------

    public List<String> adminTypes() {
        List<String> out = new ArrayList<>();
        for (String t : TYPES) {
            if (!t.equals("daily")) {
                out.add(italianType(t));
            }
        }
        return out;
    }

    private static final String[][] IT_TYPES = {
        {"broken", "rotti"}, {"hits", "colpi"}, {"bc_earned", "bc_guadagnati"}, {"bc_spent", "bc_spesi"},
        {"coin_earned", "coin_guadagnati"}, {"coin_spent", "coin_spesi"}, {"platinum", "platino"},
        {"play", "tempo"}, {"daily", "giornaliera"}, {"pass", "pass"}};

    /** Nome italiano di un tipo di ricompensa (quello che si scrive nei comandi). */
    public static String italianType(String type) {
        for (String[] p : IT_TYPES) {
            if (p[0].equals(type)) {
                return p[1];
            }
        }
        return type;
    }

    /** Accetta il nome italiano o quello interno e ritorna quello interno. */
    public static String typeFromName(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (String[] p : IT_TYPES) {
            if (p[1].equals(n) || p[0].equals(n)) {
                return p[0];
            }
        }
        return n;
    }

    /** Imposta il livello raggiunto portando il contatore al valore giusto. */
    void setReached(Player target, String type, int level) {
        setReached(target.getUniqueId(), type, level);
    }

    /** Come sopra per UUID: se il player e' offline la modifica resta in coda fino al login (OfflinePdc). */
    void setReached(UUID target, String type, int level) {
        int max = levelsOf(type);
        int n = Math.max(0, Math.min(max, level));
        long value = threshold(type, n);
        int v = (int) Math.min(Integer.MAX_VALUE, value);
        switch (type) {
            case "broken" -> setCnt(target, "rw_broken", v);
            case "hits" -> setCnt(target, "rw_hits", v);
            case "bc_earned" -> setCnt(target, "rw_bcin", v);
            case "bc_spent" -> setCnt(target, "rw_bcout", v);
            case "coin_earned" -> setCnt(target, "rw_coinin", v);
            case "coin_spent" -> setCnt(target, "rw_spent", v);
            case "play" -> setCnt(target, "rw_play", v);
            case "pass" -> setCnt(target, "rw_exp", v);
            case "platinum" -> {
                for (int mine = 1; mine <= 100; mine++) {
                    setCnt(target, "mine_runs_" + mine, mine <= n ? maxRuns() : 0);
                }
            }
            default -> {
                return;
            }
        }
        // i livelli oltre quello nuovo tornano da ritirare
        BitSet bits = claims(target, type);
        bits.clear(n + 1, 1024);
        saveClaims(target, type, bits);
    }

    /**
     * INFINITO per una tipologia a livelli (popup comandi, 1.97.2): il contatore va al massimo tecnico (Integer.MAX_VALUE), cosi' tutti i livelli
     * restano raggiunti per sempre (non scendono piu' e nuovi progressi non cambiano niente). I livelli gia' ritirati restano ritirati.
     * La tipologia "platinum" (conta le miniere finite) non ha un contatore unico: li' vale il massimo (tutte le miniere).
     */
    void setInfinite(UUID target, String type) {
        int v = Integer.MAX_VALUE;
        switch (type) {
            case "broken" -> setCnt(target, "rw_broken", v);
            case "hits" -> setCnt(target, "rw_hits", v);
            case "bc_earned" -> setCnt(target, "rw_bcin", v);
            case "bc_spent" -> setCnt(target, "rw_bcout", v);
            case "coin_earned" -> setCnt(target, "rw_coinin", v);
            case "coin_spent" -> setCnt(target, "rw_spent", v);
            case "play" -> setCnt(target, "rw_play", v);
            case "pass" -> setCnt(target, "rw_exp", v);
            default -> setReached(target, type, levelsOf(type));
        }
    }

    /** Giorni ritirati nella settimana in corso (0..7, anche offline). */
    public int weekDone(UUID target) {
        return Integer.bitCount(weekMask(target) & 0x7F);
    }

    /** Maschera dei giorni ritirati questa settimana (bit 0 = lunedi'). */
    public int weekMaskOf(UUID target) {
        return weekMask(target) & 0x7F;
    }

    /** Imposta i giorni ritirati della settimana in corso (maschera 7 bit): non da' coin, cambia solo lo stato (offline: in coda fino al login). */
    public void setWeekMask(UUID target, int mask) {
        int m = mask & 0x7F;
        setCnt(target, "rw_wkstart", monday());
        setCnt(target, "rw_wkmask", m);
        if ((m & (1 << dow())) == 0) {
            setCnt(target, "rw_dayclaim", 0);   // il vecchio contatore del giorno farebbe risultare ritirato oggi
        }
    }

    /** Azzera tutto: contatori, livelli ritirati, giornaliera, pass e miniere completate. */
    public void resetAll(Player target) {
        resetAll(target.getUniqueId());
    }

    /** Come sopra per UUID: se il player e' offline le modifiche restano in coda fino al login (OfflinePdc). */
    public void resetAll(UUID target) {
        for (String k : new String[] {"rw_broken", "rw_hits", "rw_bcin", "rw_bcout", "rw_coinin", "rw_spent", "rw_play",
                "rw_exp", "rw_daydate", "rw_daymin", "rw_dayclaim", "rw_days"}) {
            setCnt(target, k, 0);
        }
        for (int mine = 1; mine <= 100; mine++) {
            setCnt(target, "mine_runs_" + mine, 0);
        }
        for (String t : TYPES) {
            OfflinePdc.get(plugin).setString(target, "rwc_" + t, null);
        }
    }

    /** Exp del pass per UUID (anche offline). */
    public int exp(UUID target) {
        return cnt(target, "rw_exp");
    }

    /** Imposta gli exp del pass (offline: in coda fino al login). */
    public void setExp(UUID target, int value) {
        setCnt(target, "rw_exp", value);
    }

    /** Giorni di giornaliera riscattati (anche offline). */
    public int days(UUID target) {
        return daysClaimed(target);
    }

    /** Imposta i giorni di giornaliera riscattati (offline: in coda fino al login). */
    public void setDays(UUID target, int days) {
        setCnt(target, "rw_days", days);
    }

    /** Azzera la giornaliera: giorni, ritiro di oggi e minuti di oggi (offline: in coda fino al login). */
    /** Sblocca la giornaliera di oggi: porta i minuti giocati oggi alla soglia (default nel codice: dailyMinutes). Ritorna il motivo del rifiuto o null. */
    public String unlockDaily(UUID target) {
        if (dailyClaimedToday(target)) {
            return "ha gia' ritirato la giornaliera di oggi";
        }
        if (dailyReady(target)) {
            return "e' gia' ritirabile";
        }
        if (isAfk(target)) {
            return "e' in AFK (il ritiro non e' possibile da AFK)";
        }
        setCnt(target, "rw_daydate", (int) today());
        setCnt(target, "rw_daymin", Math.max(minutesToday(target), dailyMinutes()));
        return null;
    }

    public void resetDaily(UUID target) {
        for (String k : new String[] {"rw_days", "rw_dayclaim", "rw_daydate", "rw_daymin", "rw_wkmask", "rw_wkstart"}) {
            setCnt(target, k, 0);
        }
    }

    /** /bm ricompense <exp|livello|tipi> ...  (args[0] = "ricompense"). */
    public void admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.stats")) {
            plugin.noPermission(sender, "blockmania.stats");
            return;
        }
        if (args.length < 2) {
            plugin.sendCommand(sender, "rw-need-sub");
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "tipi", "types" -> plugin.sendCommand(sender, "rw-types", "%types%", String.join(", ", adminTypes()));
            case "exp" -> adminExp(sender, args);
            case "livello", "level", "lvl" -> adminLevel(sender, args);
            default -> plugin.sendCommand(sender, "rw-need-sub");
        }
    }

    private Player targetAt(CommandSender sender, String[] args, int index) {
        if (args.length > index) {
            Player p = Bukkit.getPlayerExact(args[index]);
            if (p == null) {
                plugin.sendCommand(sender, "player-not-found", "%player%", args[index]);
            }
            return p;
        }
        if (sender instanceof Player p) {
            return p;
        }
        plugin.sendCommand(sender, "rw-need-player");
        return null;
    }

    private void adminExp(CommandSender sender, String[] args) {
        if (args.length < 3) {
            plugin.sendCommand(sender, "rw-need-exp-action");
            return;
        }
        String action = args[2].toLowerCase(Locale.ROOT);
        boolean noAmount = action.equals("get") || action.equals("see") || action.equals("reset");
        int amount = 0;
        if (!noAmount) {
            if (args.length < 4) {
                plugin.sendCommand(sender, "rw-need-amount");
                return;
            }
            try {
                amount = Math.max(0, Integer.parseInt(args[3]));
            } catch (NumberFormatException ex) {
                plugin.sendCommand(sender, "rw-need-amount");
                return;
            }
        }
        Player target = targetAt(sender, args, noAmount ? 3 : 4);
        if (target == null) {
            return;
        }
        AmmoManager a = plugin.getAmmo();
        int now = a.getCounter(target, "rw_exp");
        switch (action) {
            case "give", "add" -> a.setCounter(target, "rw_exp", (int) Math.min(Integer.MAX_VALUE, (long) now + amount));
            case "take", "remove" -> a.setCounter(target, "rw_exp", Math.max(0, now - amount));
            case "set" -> a.setCounter(target, "rw_exp", amount);
            case "reset" -> a.setCounter(target, "rw_exp", 0);
            case "get", "see" -> {
            }
            default -> {
                plugin.sendCommand(sender, "rw-need-exp-action");
                return;
            }
        }
        plugin.sendCommand(sender, "rw-value", "%player%", target.getName(), "%what%", "exp",
                "%value%", a.getCounter(target, "rw_exp") + " (livello pass " + reached(target, "pass") + ")");
    }

    private void adminLevel(CommandSender sender, String[] args) {
        if (args.length < 3) {
            plugin.sendCommand(sender, "rw-need-type", "%types%", String.join(", ", adminTypes()));
            return;
        }
        String type = typeFromName(args[2]);
        if (args.length < 4 && known(type) && !type.equals("daily")) {
            plugin.sendCommand(sender, "rw-need-lvl-action");
            return;
        }
        if (args.length < 4) {
            plugin.sendCommand(sender, "rw-types", "%types%", String.join(", ", adminTypes()));
            return;
        }
        if (!known(type) || type.equals("daily")) {
            plugin.sendCommand(sender, "rw-types", "%types%", String.join(", ", adminTypes()));
            return;
        }
        String action = args[3].toLowerCase(Locale.ROOT);
        boolean noAmount = action.equals("get") || action.equals("see") || action.equals("reset");
        int amount = 0;
        if (!noAmount) {
            if (args.length < 5) {
                plugin.sendCommand(sender, "rw-need-levels");
                return;
            }
            try {
                amount = Math.max(0, Integer.parseInt(args[4]));
            } catch (NumberFormatException ex) {
                plugin.sendCommand(sender, "rw-need-levels");
                return;
            }
        }
        Player target = targetAt(sender, args, noAmount ? 4 : 5);
        if (target == null) {
            return;
        }
        int now = reached(target, type);
        switch (action) {
            case "add", "give" -> setReached(target, type, now + amount);
            case "remove", "take" -> setReached(target, type, now - amount);
            case "set" -> setReached(target, type, amount);
            case "reset" -> setReached(target, type, 0);
            case "get", "see" -> {
            }
            default -> {
                plugin.sendCommand(sender, "rw-need-lvl-action");
                return;
            }
        }
        plugin.sendCommand(sender, "rw-value", "%player%", target.getName(),
                "%what%", BlockMania.stripCodes(typeName(type)),
                "%value%", "livello " + reached(target, type) + "/" + levelsOf(type));
    }

    public List<String> adminComplete(String[] args) {
        // args[0] = "ricompense"
        List<String> out = new ArrayList<>();
        if (args.length == 2) {
            out.addAll(List.of("exp", "livello", "tipi"));
        } else if (args.length == 3 && args[1].equalsIgnoreCase("exp")) {
            out.addAll(List.of("see", "add", "remove", "set", "reset"));
        } else if (args.length == 3 && (args[1].equalsIgnoreCase("livello") || args[1].equalsIgnoreCase("level"))) {
            out.addAll(adminTypes());
        } else if (args.length == 4 && (args[1].equalsIgnoreCase("livello") || args[1].equalsIgnoreCase("level"))) {
            out.addAll(List.of("see", "add", "remove", "set", "reset"));
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.startsWith(last));
        return out;
    }

    // ------------------------------------------------------------------
    //  Assegni
    // ------------------------------------------------------------------

    private int chequeCmd(String kind) {
        int def = 3;
        for (int i = 0; i < CHEQUES.length; i++) {
            if (CHEQUES[i].equals(kind)) {
                def = 3 + i;
            }
        }
        return plugin.getConfig().getInt("cheques." + kind + ".cmd", def);
    }

    /** Un assegno (bastoncino col suo modello). kind: standardball, doubleball, ghostball, explosionball, coin, blockcoin, power. */
    public ItemStack cheque(String kind, int amount) {
        return cheque(kind, amount, 0);
    }

    /** Come cheque(kind, amount) ma per coin / blockcoin con valore FISSO (value > 0): all'uso paga esattamente quel valore. */
    public ItemStack cheque(String kind, int amount, int value) {
        kind = kind.toLowerCase(Locale.ROOT);
        boolean known = false;
        for (String k : CHEQUES) {
            known |= k.equals(kind);
        }
        if (!known) {
            return null;
        }
        var c = plugin.getConfig();
        ItemStack stack = new ItemStack(Material.STICK, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(chequeCmd(kind));
        meta.displayName(plugin.text(c.getString("cheques." + kind + ".name", "&eassegno " + kind)));
        List<Component> lore = new ArrayList<>();
        for (String line : c.getStringList("cheques." + kind + ".lore")) {
            lore.add(plugin.text(line));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(chequeKey, PersistentDataType.STRING, kind);
        if (value > 0 && (kind.equals("coin") || kind.equals("blockcoin"))) {
            meta.getPersistentDataContainer().set(chequeValueKey, PersistentDataType.INTEGER, value);
            lore.add(1 < lore.size() ? 1 : lore.size(), plugin.text("&7valore: &f" + value + " " + kind));
            meta.lore(lore);
        }
        LoreWrap.fix(meta);   // lore a capo, tasti -> icone
        stack.setItemMeta(meta);
        return stack;
    }

    public List<String> chequeTypes() {
        return List.of(CHEQUES);
    }

    private String chequeKind(ItemStack item) {
        if (item == null || item.getType() != Material.STICK || !item.hasItemMeta()) {
            return null;
        }
        String k = item.getItemMeta().getPersistentDataContainer().get(chequeKey, PersistentDataType.STRING);
        return k != null && List.of(CHEQUES).contains(k) ? k : null;   // un vecchio "blockshell" non e' piu' un assegno: resta un bastoncino
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        String kind = chequeKind(item);
        if (kind == null) {
            return;
        }
        event.setCancelled(true);
        if (rolling.contains(player.getUniqueId())) {
            return;
        }
        AmmoManager a = plugin.getAmmo();
        switch (kind) {
            case "coin", "blockcoin" -> {   // = ChequeRules.slotMachine(kind)
                // numero a sorte (o valore fisso del conto) + SLOT MACHINE in TITLE al centro dello schermo (solo coin / blockcoin)
                int fixed = item.getItemMeta().getPersistentDataContainer().getOrDefault(chequeValueKey, PersistentDataType.INTEGER, 0);
                int value = fixed > 0 ? fixed : rollValue(kind);
                consume(player, item);
                grant(player, kind, value);   // il premio arriva subito: l'animazione e' solo scena
                roll(player, kind, value);
            }
            case "power" -> {
                // colpo potenziato: niente numero casuale ne' slot machine; come l'originale da' un colpo potenziato "pieno" (giveCharge: fino alla capienza)
                if (plugin.getPower() == null) {
                    return;
                }
                if (plugin.getPower().charges(player) >= plugin.getPower().cap(player)) {
                    plugin.send(player, "cheque-full", "%what%", label(kind));
                    return;   // gia' al massimo: l'assegno non si consuma
                }
                consume(player, item);
                plugin.getPower().giveCharge(player);
                plugin.send(player, "cheque-power", "%uses%", String.valueOf(plugin.getPower().uses(player)));
            }
            default -> {
                // palle: niente numero casuale ne' slot machine; come l'originale le RIEMPIE al massimo (setAmmo = getAmmoMax)
                if (!a.exists(kind)) {
                    return;
                }
                int max = a.getAmmoMax(player, kind);
                if (a.getAmmo(player, kind) >= max) {
                    plugin.send(player, "cheque-full", "%what%", label(kind));
                    return;   // gia' piene: l'assegno non si consuma
                }
                consume(player, item);
                a.setAmmo(player, kind, max);
                a.refreshMain(player);
                plugin.send(player, "cheque-ammo", "%ball%", kind);
                plugin.playConfiguredSound(player.getLocation(), "cheques.sounds.use");
            }
        }
    }

    /** Numero a sorte in [min, max] del tipo (config cheques.&lt;tipo&gt;.min / max; solo coin e blockcoin). */
    public int rollValue(String kind) {
        var c = plugin.getConfig();
        int min = Math.max(1, c.getInt("cheques." + kind + ".min", defaultMin(kind)));
        int max = Math.max(min, c.getInt("cheques." + kind + ".max", defaultMax(kind)));
        return min + random.nextInt(max - min + 1);
    }

    private static int defaultMin(String kind) {
        return kind.equals("blockcoin") ? 10 : 20;
    }

    private static int defaultMax(String kind) {
        return kind.equals("blockcoin") ? 50 : 80;
    }

    private String label(String kind) {
        return plugin.getConfig().getString("cheques." + kind + ".label", kind);
    }

    /** Da' coin / blockcoin (value >= 1). Torna quanto ha dato. */
    int grant(Player player, String kind, int value) {
        AmmoManager a = plugin.getAmmo();
        if (kind.equals("coin")) {
            a.setCoin(player, a.getCoin(player) + value);
        } else {
            a.setBlockCoin(player, a.getBlockCoin(player) + value);
        }
        a.refreshMain(player);
        return value;
    }

    /** Tipo di assegno col suo custom-model-data (per la lista /adminmania items): null se nessun assegno ha quel modello. */
    public String chequeKindForCmd(int cmd) {
        for (String k : CHEQUES) {
            if (chequeCmd(k) == cmd) {
                return k;
            }
        }
        return null;
    }

    private void consume(Player player, ItemStack item) {
        if (plugin.getGlobalSearch() != null) {
            plugin.getGlobalSearch().used(item, player, "Assegno usato da " + player.getName());   // Global Search: storia dell'oggetto
        }
        if (item.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            item.setAmount(item.getAmount() - 1);
        }
    }

    /**
     * SLOT MACHINE DEI NUMERI come TITLE al centro dello schermo (solo assegni coin / blockcoin): le cifre scorrono DAVVERO come i rulli di una slot
     * (0 1 2 ... 9 0 1 ..., niente caratteri a caso ne' &k), piu' lente di prima, e si fermano UNA ALLA VOLTA da sinistra rallentando
     * (cheques.slot.*: step-ticks, first-stop-ticks, stop-gap-ticks, slow-steps). Il premio e' gia' stato dato: l'animazione e' solo scena
     * (anche se il player esce). Cifre grandi dipinte del pack (font cheques.slot.font) se cheques.slot.custom-font e' true (default true).
     */
    private void roll(Player player, String kind, int value) {
        UUID id = player.getUniqueId();
        rolling.add(id);
        String digits = String.valueOf(value);
        String label = label(kind);
        var c = plugin.getConfig();
        String color = c.getString("cheques.title-color", "&e");
        int step = Math.max(1, c.getInt("cheques.slot.step-ticks", 3));
        int slow = Math.max(0, c.getInt("cheques.slot.slow-steps", 3));
        int first = Math.max(step * 4, c.getInt("cheques.slot.first-stop-ticks", 30));
        int gap = Math.max(step * 2, c.getInt("cheques.slot.stop-gap-ticks", 16));
        boolean custom = c.getBoolean("cheques.slot.custom-font", true);
        Key font = null;
        if (custom) {
            try {
                font = Key.key(c.getString("cheques.slot.font", "minecraft:slot_cifre"));
            } catch (Exception ex) {
                custom = false;   // nome del font non valido: cifre normali
            }
        }
        final boolean customFont = custom;
        final Key titleFont = font;
        final int end = ChequeRules.totalTicks(digits.length(), first, gap);
        new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                Player p = Bukkit.getPlayer(id);
                if (p == null) {
                    rolling.remove(id);
                    cancel();
                    return;
                }
                boolean done = tick >= end;
                Component main = LegacyComponentSerializer.legacyAmpersand().deserialize(
                        ChequeRules.frame(digits, tick, color, first, gap, step, slow, customFont));
                if (titleFont != null) {
                    main = main.font(titleFont);
                }
                p.showTitle(Title.title(main,
                        LegacyComponentSerializer.legacyAmpersand().deserialize("&7" + label),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(done ? 1500 : 400), Duration.ofMillis(done ? 500 : 100))));
                if (done) {
                    plugin.playConfiguredSound(p.getLocation(), "cheques.sounds.win");
                    rolling.remove(id);
                    cancel();
                    return;
                }
                boolean locked = false;
                for (int i = 0; i < digits.length() - 1; i++) {
                    locked |= ChequeRules.stopsNow(i, tick, first, gap);
                }
                if (locked) {
                    plugin.playConfiguredSound(p.getLocation(), "cheques.sounds.stop");
                } else if (tick % step == 0) {
                    plugin.playConfiguredSound(p.getLocation(), "cheques.sounds.tick");
                }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

}
