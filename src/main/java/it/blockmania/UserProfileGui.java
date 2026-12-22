package it.blockmania;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * GUI principale del profilo di un player (/adminmania userprofile <nome>, oppure dal ticket).
 * Disegno nel titolo (immagine userprofile del pack + barre a tacche MUTE / WARN / BAN), testa = item Heads.head2d big
 * nello slot 9 (sborda sul riquadro 2x2), sotto gli slot invisibili (pane) con nome e lore per i click. Si aggiorna da sola a GUI aperta:
 * task ogni 20 tick + SanctionManager.onChange. Le tacche (titolo) si ridisegnano riaprendo l'inventario
 * (come Tickets.open), le lore si aggiornano al volo senza richiuderlo.
 * <p>
 * Misure: PACK_USERPROFILE.md (pixel dell'immagine; nel titolo si sottrae IMG come nei ticket).
 */
public final class UserProfileGui implements Listener {

    // ---------- pack ----------
    private static final int IMG = -22;
    private static final String FONT = "minecraft:userprofile";
    private static final String IMG_MAIN = "";
    private static final int SIZE = 54;

    /** Pagina 1 unificata (identica allo staffprofile pag1, ONDATA 3 punto 6): attiva quando i glifi di Davide sono collegati. */
    private static final boolean UNIFIED = UserPage1Glyphs.READY;
    private static final int PAGES = UNIFIED ? 2 : 3;
    /** Pagine: 0 = grado VIP e rank speciali (nuova), 1 = principale (la vecchia pagina 1), 2 = i sei bottoni. */
    private static final int PAGE_RANKS = 0;
    private static final int PAGE_MAIN = 1;
    private static final int PAGE_BTN = 2;
    /** Pagina 0 (userprofile-p1, U+E1C0): riquadro GRADO 27-30/36-39/45-48, 3 caselle rank (31-34, 40-43, 49-52), frecce 35 / 44 / 53. */
    private static final int[] S_VIP = {27, 28, 29, 30, 36, 37, 38, 39, 45, 46, 47, 48};
    private static final int[][] S_RANK_CARDS = {{31, 32, 33, 34}, {40, 41, 42, 43}, {49, 50, 51, 52}};
    private static final int S_RANK_UP = 35;
    private static final int S_RANK_MID = 44;
    private static final int S_RANK_DOWN = 53;
    /** Pagina 1 unificata: stessi slot dello staffprofile pag1: barra grado 27-32, pezzetti rank 36-41, pannello 3x2 (33,34,35 / 42,43,44). */
    // ONDATA 5 punto I: la STAMINA sta nella STESSA posizione della pagina 2 (riga 3, y91, fissa); tutto il resto scende di una riga.
    private static final boolean P1_V5 = Ondata5Glyphs.USER_P1_STAMINA_ON_TOP;
    private static final int[] S_U_GRADE = P1_V5 ? new int[]{36, 37, 38, 39, 40, 41} : new int[]{27, 28, 29, 30, 31, 32};
    private static final int[] S_U_RANKS = P1_V5 ? new int[]{45, 46, 47, 48, 49, 50} : new int[]{36, 37, 38, 39, 40, 41};
    private static final int[] S_U_RESET = P1_V5 ? new int[]{42} : new int[]{33};
    private static final int[] S_U_HIST = P1_V5 ? new int[]{43} : new int[]{34};
    private static final int[] S_U_PEXA = P1_V5 ? new int[]{44} : new int[]{35};
    private static final int[] S_U_VIPADD = P1_V5 ? new int[]{51} : new int[]{42};
    private static final int[] S_U_VIPMOD = P1_V5 ? new int[]{52} : new int[]{43};
    private static final int[] S_U_RANKS_BTN = P1_V5 ? new int[]{53} : new int[]{44};
    /** Riga 5 (y127..142): due celle neutre senza tacche, scadenza VIP (barra a sinistra, slot 45-48) e ultimo accesso (cella a destra, slot 50-53). */
    private static final int[] S_U_VIPEXP = {45, 46, 47, 48};
    private static final int[] S_U_LASTSEEN = {50, 51, 52, 53};
    /** Riga 5 della pagina 1 unificata: la barra STAMINA (al posto delle 2 celle neutre), tutta la riga. */
    private static final int[] S_U_STAMINA = P1_V5 ? new int[]{27, 28, 29, 30, 31, 32, 33, 34, 35} : new int[]{45, 46, 47, 48, 49, 50, 51, 52, 53};
    /** Pagina 2 (userprofile-p3, U+E1C1): slot dei sei bottoni dal doc di Davide. */
    private static final int[] S_B_RESET = {27, 28, 29, 30, 31};
    private static final int[] S_B_HIST = {36, 37, 38, 39, 40};
    private static final int[] S_B_PEXA = {45, 46, 47, 48, 49};
    private static final int[] S_B_VIPADD = {32, 33, 34, 35};
    private static final int[] S_B_VIPMOD = {41, 42, 43, 44};
    private static final int[] S_B_RANKS = {50, 51, 52, 53};
    private static final String FONT_RK = "minecraft:userprofile_rk";
    private static final String FONT_UPPEX = "minecraft:up_pex5";
    private static final int IMG_ADV = 179;    // avanzamento dichiarato nel titolo normale
    private static final int IMG_REAL = 186;   // avanzamento reale (sfondi di confirmOver / popup): le x vanno spostate di 7

    /** Frecce della testata (riga 0): pagina precedente / successiva. */
    private static final int[] S_PREV = {2};
    private static final int[] S_NEXT = {6};

    /** Pixel 1x1 (+ spazio negativo) e 2x2 dei font tk<y> (come Tickets.drawFace / drawStars). */
    private static final String PX1 = "";
    private static final String PX2 = "";

    // barre: tacca interna (x0 della prima, passo, larghezza, y, numero)
    private static final int MUTE_N = 9;
    private static final int MUTE_X = 76;
    private static final int MUTE_STEP = 4;
    private static final int MUTE_W = 3;
    private static final int MUTE_Y = 57;
    private static final int WARN_N = 4;
    private static final int WARN_X = 137;
    private static final int WARN_STEP = 10;
    private static final int WARN_W = 6;
    private static final int WARN_Y = 57;
    private static final int BAN_N = 24;
    private static final int BAN_X = 77;
    private static final int BAN_STEP = 4;
    private static final int BAN_W = 3;
    private static final int BAN_Y = 75;
    private static final int TACCA_H = 4;

    private static final int C_RED = 0xE53935;
    private static final int C_YELLOW = 0xFFD83A;
    private static final int C_ORANGE = 0xFF9A1F;
    private static final int C_REDORANGE = 0xF05A24;
    private static final int C_PURPLE = 0xA23CDC;

    // slot (rawSlot): griglia 9x6, container = immagine - (7,15)
    private static final int[] S_CLOSE = {0, 1};
    private static final int[] S_INFO = {7, 8};
    private static final int[] S_HEAD = {9, 10, 18, 19};
    private static final int[] S_MUTE = {11, 12, 13, 14};
    private static final int[] S_WARN = {15, 16, 17};
    private static final int[] S_BAN = {20, 21, 22, 23, 24, 25, 26};
    // G1: pagina 2/2 = 8 tasti da 1 slot (miniere, potenziamenti, deposito, chiavi | ricompense, pass/exp, assegni, buoni)
    private static final int[] S_UPG_A = {45};
    private static final int[] S_UPG_B = {46};
    private static final int[] S_DEP = {47};
    private static final int[] S_KEY = {48};
    private static final int[] S_RW_A = {50};
    private static final int[] S_RW_B = {51};
    private static final int[] S_CHK = {52};
    private static final int[] S_VOU = {53};
    private static final int S_POWER = 44;

    // barra stamina: fascia libera tra le barre sanzioni (finiscono a y=85) e i box oggetti (iniziano a y=101), pixel dell'immagine
    private static final int STA_X = 18;       // bordo sinistro (contorno)
    private static final int STA_W = 148;      // larghezza totale col contorno -> x 18..165
    private static final int STA_Y = 91;       // bordo alto (contorno)
    private static final int STA_H = 5;        // altezza totale col contorno -> y 91..95 (contorno 1 px + riempimento 3 px)
    private static final int C_STA_FILL = 0xFFD83A;
    private static final int C_STA_EDGE = 0x2B2B2B;
    private static final int C_STA_EMPTY = 0x555555;
    /** Riga 3 della griglia (slot 27..35 = y 86..103): copre tutta la fascia della stamina e nient'altro. */
    private static final int[] S_STAMINA = {27, 28, 29, 30, 31, 32, 33, 34, 35};

    /** Icone palla / oggetto della riga alta: slot, oggetto, nome, colore, ha le "sparate in totale". */
    private record Icon(int slot, PlayerCounters.Item item, String name, String color, boolean fired) {
    }

    private static final List<Icon> ICONS = List.of(
            new Icon(36, PlayerCounters.Item.STANDARDBALL, "standardball", "&9", true),
            new Icon(37, PlayerCounters.Item.DOUBLEBALL, "doubleball", "&a", true),
            new Icon(38, PlayerCounters.Item.GHOSTBALL, "ghostball", "&b", true),
            new Icon(39, PlayerCounters.Item.EXPLOSIONBALL, "explosionball", "&c", true),
            new Icon(41, PlayerCounters.Item.BLOCKSHELL, "blockshell", "&d", true),
            new Icon(42, PlayerCounters.Item.BLOCKCOIN, "blockcoin", "&6", false),
            new Icon(43, PlayerCounters.Item.COIN, "coin", "&e", false));

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault());

    // ---------- dati ----------

    private record Snap(SanctionManager.Status mute, SanctionManager.Status ban, int warns, boolean banFromWarns, String warnNote) {
    }

    public static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private final UUID target;
        private final int page;
        private String sig = "";
        /** Aperto da un'altra GUI con un "indietro" (open con back): la X si chiama "indietro" e torna li'. */
        private boolean back;
        private final Map<Integer, String> actions = new HashMap<>();
        /** Chi guarda e se e' admin o piu' (Q sulla testa = cambio nick). */
        private UUID staff;
        private boolean admin;

        Holder(UUID target, int page) {
            this.target = target;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final BlockMania plugin;
    /** Ultima pagina aperta da ogni staffer: back() ci riporta li'. */
    private final Map<UUID, Integer> lastPage = new HashMap<>();
    private BukkitTask task;

    public UserProfileGui(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  Avvio / stop
    // ------------------------------------------------------------------

    public void start() {
        plugin.getSanctions().onChange(id -> refresh(id));
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                Inventory top = p.getOpenInventory().getTopInventory();
                if (top.getHolder() instanceof Holder h) {
                    update(p, h);
                }
            }
        }, 20L, 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                p.closeInventory();
            }
        }
    }

    // ------------------------------------------------------------------
    //  API
    // ------------------------------------------------------------------

    /** Apre il profilo di target allo staffer (anche se target e' offline). La X chiude. */
    public void open(Player staff, UUID target) {
        backTo.remove(staff.getUniqueId());
        open(staff, target, 0);
    }

    /** Come sopra, aperto da un'altra GUI (es. lista ticket dello staff): la X diventa "indietro" ed esegue back (null = chiude). */
    public void open(Player staff, UUID target, Runnable back) {
        if (back == null) {
            backTo.remove(staff.getUniqueId());
        } else {
            backTo.put(staff.getUniqueId(), back);
        }
        open(staff, target, 0);
    }

    /** "Indietro" della X per staffer (vedi open con back). */
    private final Map<UUID, Runnable> backTo = new HashMap<>();

    /** Apre la pagina indicata (0 = principale, 1 = pagina 2, 2 = pagina 3). */
    public void open(Player staff, UUID target, int page) {
        if (!authorize(staff, target, "profile", "see", 0)) {
            return;
        }
        int pg = Math.max(0, Math.min(PAGES - 1, page));
        lastPage.put(staff.getUniqueId(), pg);
        Heads.whenReady(target, () -> refresh(target));
        openHolder(staff, build(staff, target, pg));
    }

    /**
     * Sfondo del profilo per i popup (da scurire come in UserProfilePowers.confirmOver / RuleDetailGui.drawDimmedBackground):
     * immagine della pagina, testa e barre sanzioni (e stamina in pagina 0), tutto con avanzamento reale 186, e il titolo
     * "PROFILO nome" nella barra in alto (lo scurisce il popup insieme al resto: i popup non scrivono un loro titolo). Non scurisce.
     */
    public void drawDimmedBackground(GuiTitle g, UUID target, int page) {
        scene(g, target, snap(target), Math.max(0, Math.min(PAGES - 1, page)), true);
        UserProfilePowers.topTitleDim(plugin, g, "profilo " + UserProfilePowers.nameOf(target));
        UserProfilePowers.invVariant(g, UserProfilePowers.INV_LOW);   // userprofile*: inventario 1 px piu' in basso
    }

    /**
     * GUI nuove (G0, docs/proposte/profilo_popup): sfondo a COLORI PIENI della pagina (cursore reale) + velo traslucido
     * (un solo glifo con la forma del pannello, linguetta del titolo esclusa). Poi il chiamante scrive popup, overlay e testi,
     * e per ultimo finishVeiled() col titolo "PROFILO nome". Nessun tint.
     */
    void veiledBackground(GuiTitle g, UUID target, int page) {
        scene(g, target, snap(target), Math.max(0, Math.min(PAGES - 1, page)), true);
        GnUi.glyph(g, "velo.profilo");
    }

    /** Chiude il titolo di un popup col velo: cursore -7 (convenzione del titolo normale) e "PROFILO nome" non velato nella linguetta. */
    void finishVeiled(GuiTitle g, UUID target) {
        g.atComponent(g.cursor(), Component.empty(), -7);
        UserProfilePowers.topTitle(plugin, g, "profilo " + UserProfilePowers.nameOf(target));
    }

    /** Aggiorna le GUI aperte su questo target (sanzione cambiata o scaduta). */
    public void refresh(UUID target) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> refresh(target));
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h && h.target.equals(target)) {
                update(p, h);
            }
        }
    }

    // ------------------------------------------------------------------
    //  Permessi (stessa logica ruoli di /adminmania)
    // ------------------------------------------------------------------

    private boolean authorize(Player p, UUID target, String group, String verb, long amount) {
        AdminCommand a = plugin.getAdminCommand();
        if (a == null) {
            return p.isOp();
        }
        return a.authorize(p, group, verb, target, amount);
    }

    private void audit(Player p, String text) {
        AdminCommand a = plugin.getAdminCommand();
        if (a != null) {
            a.record(p, text);
        }
    }

    private boolean isStaff(UUID id) {
        Player online = Bukkit.getPlayer(id);
        if (online == null) {
            return Bukkit.getOfflinePlayer(id).isOp();
        }
        if (online.isOp()) {
            return true;
        }
        ConfigurationSection roles = plugin.getConfig().getConfigurationSection("adminmania.roles");
        if (roles == null) {
            return false;
        }
        for (String r : roles.getKeys(false)) {
            if (online.hasPermission("blockmania.role." + r)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    //  Stato
    // ------------------------------------------------------------------

    private Snap snap(UUID target) {
        SanctionManager sm = plugin.getSanctions();
        SanctionManager.Status none = new SanctionManager.Status(false, 0, 0, 0);
        SanctionManager.Status mute = sm.mute(target);
        SanctionManager.Status ban = sm.ban(target);
        String note = sm.warnNote(target);
        return new Snap(mute == null ? none : mute, ban == null ? none : ban, Math.max(0, Math.min(WARN_N, sm.warns(target))),
                sm.banFromWarns(target), note == null ? "" : note);
    }

    /** Quante tacche sono piene: tutte all'inizio, poi scompaiono (da destra) col tempo che passa. */
    private static int notches(SanctionManager.Status st, int n) {
        if (st == null || !st.active()) {
            return 0;
        }
        if (st.endMs() <= 0 || st.totalMs() <= 0) {
            return n;   // permanente / senza scadenza
        }
        long left = st.endMs() - System.currentTimeMillis();
        if (left <= 0) {
            return 0;
        }
        double frac = Math.min(1.0, left / (double) st.totalMs());
        return Math.max(1, Math.min(n, (int) Math.ceil(frac * n)));
    }

    private static int warnColor(int warns, boolean banFromWarns) {
        return switch (warns) {
            case 0 -> C_YELLOW;
            case 1 -> C_YELLOW;
            case 2 -> C_ORANGE;
            case 3 -> C_REDORANGE;
            default -> banFromWarns ? C_PURPLE : C_RED;
        };
    }

    private String sig(UUID target, Snap s) {
        return (Bukkit.getPlayer(target) != null ? "O" : "o")
                + notches(s.mute(), MUTE_N) + "/" + notches(s.ban(), BAN_N) + "/" + s.warns() + (s.banFromWarns() ? "P" : "n")
                + "/S" + staminaPercent(target) + "/R" + ranksSig(target);   // la barra stamina si ridisegna quando cambia la percentuale
    }

    private String ranksSig(UUID target) {
        try {
            SpecialRanks sr = SpecialRanks.of(plugin);
            return sr.vipOf(target) + ":" + sr.vipExpiry(target) + ":" + sr.ranksOf(target);
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Stamina del target in % (0-100), oppure -1 se e' offline (barra grigia vuota). */
    private int staminaPercent(UUID target) {
        Player tp = Bukkit.getPlayer(target);
        Power pw = plugin.getPower();
        if (tp == null || pw == null) {
            return -1;
        }
        return (int) Math.round(Math.max(0.0, Math.min(1.0, pw.stamina(tp))) * 100.0);
    }

    // ------------------------------------------------------------------
    //  Titolo (disegno)
    // ------------------------------------------------------------------

    /** Font unico per i pixel (pxall): un carattere per riga y, 1x1 (U+F000+y) e 2x2 (U+F200+y), ognuno seguito dallo spazio -1. */
    private static final Key PXF = Key.key("minecraft", "pxall");

    private static String px1(int y, int n) {
        return pxRun((char) (0xF000 + y), n);
    }

    private static String pxRun(char c, int n) {
        StringBuilder b = new StringBuilder(n * 2);
        for (int i = 0; i < n; i++) {
            b.append(c).append('\uE002');
        }
        return b.toString();
    }

    private static Key tk(int y) {
        return Key.key("minecraft", "tk" + y);
    }

    private static Component glyph(String text, Key font, int rgb) {
        return Component.text(text).font(font).color(TextColor.color(rgb)).shadowColor(ShadowColor.none())
                .decoration(TextDecoration.ITALIC, false);
    }

    private static int shade(int rgb, double f) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        if (f >= 1.0) {
            double k = f - 1.0;
            r = (int) Math.min(255, r + (255 - r) * k);
            g = (int) Math.min(255, g + (255 - g) * k);
            b = (int) Math.min(255, b + (255 - b) * k);
        } else {
            r = (int) (r * f);
            g = (int) (g * f);
            b = (int) (b * f);
        }
        return (r << 16) | (g << 8) | b;
    }

    /** Tacche piene di una barra (le vuote sono gia' nell'immagine): riga alta piu' chiara, bassa piu' scura. */
    private void drawBar(GuiTitle g, int x0, int step, int w, int y, int count, int rgb, int ox) {
        for (int row = 0; row < TACCA_H; row++) {
            int c = row == 0 ? shade(rgb, 1.35) : row == TACCA_H - 1 ? shade(rgb, 0.75) : rgb;
            for (int k = 0; k < count; k++) {
                g.atComponent(x0 + k * step + ox, glyph(px1(y + row, w), PXF, c), w);
            }
        }
    }

    /** Barra stamina: contorno scuro, sfondo grigio e riempimento giallo proporzionale (riga alta chiara, bassa scura). */
    private void drawStamina(GuiTitle g, int percent, int ox) {
        drawStamina(g, percent, ox, STA_Y);
    }

    private void drawStamina(GuiTitle g, int percent, int ox, int staY) {
        drawStamina(g, percent, ox, staY, STA_X);
    }

    /** staX = bordo sinistro (contorno): 18 nelle altre pagine, 21 nella pagina 1 unificata (barra centrata nel pannello, centro 94,5). */
    private void drawStamina(GuiTitle g, int percent, int ox, int staY, int staX) {
        int inX = staX + 1;
        int inW = STA_W - 2;
        int inH = STA_H - 2;
        int filled = percent < 0 ? 0 : (int) Math.round(inW * Math.min(100, percent) / 100.0);
        for (int row = 0; row < STA_H; row++) {
            int y = staY + row;
            if (row == 0 || row == STA_H - 1) {
                g.atComponent(staX + ox, glyph(px1(y, STA_W), PXF, C_STA_EDGE), STA_W);
                continue;
            }
            g.atComponent(staX + ox, glyph(px1(y, 1), PXF, C_STA_EDGE), 1);
            int r = row - 1;
            int fc = r == 0 ? shade(C_STA_FILL, 1.35) : r == inH - 1 ? shade(C_STA_FILL, 0.75) : C_STA_FILL;
            if (filled > 0) {
                g.atComponent(inX + ox, glyph(px1(y, filled), PXF, fc), filled);
            }
            if (inW - filled > 0) {
                g.atComponent(inX + filled + ox, glyph(px1(y, inW - filled), PXF, C_STA_EMPTY), inW - filled);
            }
            g.atComponent(inX + inW + ox, glyph(px1(y, 1), PXF, C_STA_EDGE), 1);
        }
    }

    private static final List<String> RANK_IDS = List.of("youtuber", "streamer", "booster", "partner");
    private static final int RANKS_VISIBLE = 3;
    /** Prima casella rank mostrata, per profilo (le frecce la spostano). */
    private final Map<UUID, Integer> rankOff = new HashMap<>();

    private int rankWindow(UUID target, int n) {
        int off = Math.max(0, Math.min(Math.max(0, n - RANKS_VISIBLE), rankOff.getOrDefault(target, 0)));
        rankOff.put(target, off);
        return off;
    }

    /** Pillole del riquadro GRADO e delle caselle rank (font up_pex di Davide: U+E1D0 player, E1D1 vip, E1D2 + 3*rank + casella). */
    private void drawRankPex(GuiTitle g, UUID target, int ox) {
        SpecialRanks sr = SpecialRanks.of(plugin);
        boolean vip = sr.vipOf(target) != null;
        g.at(ox, "&f" + (char) (vip ? 0xE1D1 : 0xE1D0), FONT_UPPEX, vip ? 69 : 78);
        List<String> ranks = sr.ranksOf(target);
        int off = rankWindow(target, ranks.size());
        for (int r = 0; r < RANKS_VISIBLE && off + r < ranks.size(); r++) {
            int idx = RANK_IDS.indexOf(ranks.get(off + r));
            if (idx >= 0) {
                g.at(ox, "&f" + (char) (0xE1D2 + 3 * idx + r), FONT_UPPEX, idx < 2 ? 162 : 159);
            }
        }
    }

    /** Overlay 256x256 del pack (come StaffProfileGui.overlay): titolo normale a -22, sfondo popup a -15, sempre avanzamento reale. */
    private static void overlay(GuiTitle g, StaffPage2Glyphs.Glyph gl, boolean real) {
        if (gl == null || gl.ch() == null || gl.ch().isEmpty()) {
            return;
        }
        g.at(real ? -15 : -15 - 7, "&f" + gl.ch(), gl.font(), gl.real());
    }

    /** Pagina 1 unificata: barra del grado (PLAYER/VIP) e pezzetti dei rank speciali, nello stile di drawRoleAndSubs dello staffprofile. */
    private void drawUnifiedPieces(GuiTitle g, UUID target, boolean real) {
        SpecialRanks sr = SpecialRanks.of(plugin);
        overlay(g, UserPage1Glyphs.grade(sr.vipOf(target) != null), real);
        List<String> ranks = orderedRanks(sr.ranksOf(target));
        int n = Math.min(4, ranks.size());
        if (n == 0) {
            overlay(g, UserPage1Glyphs.rankPiece(0, 0, null), real);
            return;
        }
        for (int i = 0; i < n; i++) {
            overlay(g, UserPage1Glyphs.rankPiece(n, i, ranks.get(i)), real);
        }
    }

    /** I rank del player nell'ordine dei glifi di Davide (youtuber, streamer, booster, partner): e' anche l'ordine da sinistra a destra. */
    private static List<String> orderedRanks(List<String> owned) {
        List<String> out = new ArrayList<>();
        for (String id : UserPage1Glyphs.RANK_ORDER) {
            if (owned.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    private static String imageOf(int page) {
        return page == PAGE_RANKS ? "\uE1C0" : page == PAGE_BTN ? "\uE1C1" : IMG_MAIN;
    }

    /** Disegno comune (immagine, barre, stamina; la testa e' l'item nello slot 9). real = avanzamento 186 per gli sfondi dei popup. */
    private void scene(GuiTitle g, UUID target, Snap s, int page, boolean real) {
        final int ox = IMG + (real ? IMG_REAL - IMG_ADV : 0);
        if (UNIFIED && page == PAGE_RANKS && UserPage1Glyphs.BG != null) {
            var bgl = UserPage1Glyphs.BG;
            g.at(-15, "&f" + bgl.ch(), bgl.font(), real ? bgl.real() : bgl.declared());
        } else {
            g.at(-15, "&f" + imageOf(page), page == PAGE_MAIN ? FONT : FONT_RK, real ? IMG_REAL : IMG_ADV);
        }
        drawBar(g, MUTE_X, MUTE_STEP, MUTE_W, MUTE_Y, notches(s.mute(), MUTE_N), C_RED, ox);
        drawBar(g, WARN_X, WARN_STEP, WARN_W, WARN_Y, s.warns(), warnColor(s.warns(), s.banFromWarns()), ox);
        drawBar(g, BAN_X, BAN_STEP, BAN_W, BAN_Y, notches(s.ban(), BAN_N), C_RED, ox);
        if (page == PAGE_MAIN) {
            drawStamina(g, staminaPercent(target), ox);   // le pagine 1 e 3 hanno il pannello al posto della stamina
        } else if (page == PAGE_RANKS) {
            if (UNIFIED) {
                drawUnifiedPieces(g, target, real);
                if (P1_V5) {
                    drawStamina(g, staminaPercent(target), ox);   // ONDATA 5: stessa x/y della pagina 2 (STA_X 18, STA_Y 91)
                } else {
                    drawStamina(g, staminaPercent(target), ox, Ondata4Glyphs.STAMINA_ROW_Y, Ondata4Glyphs.STAMINA_X);
                }
            } else {
                drawRankPex(g, target, ox);
            }
        }
        drawPageNumber(g, page + 1, real);
    }

    // numero pagina "n/3": overlay 256x256 del pack (font minecraft:pagnum, U+E130..E132 = pagnum-1..3.png)
    // ultima colonna opaca 103 -> advance reale 105 (= ultima + 2, come 184 -> 186 degli sfondi), dichiarato 98 (= reale - 7).
    // Con 104/97 il cursore restava 1 px indietro: titolo spostato di 1 px e, nei popup, inventario e popup 1 px a destra.
    private static final String FONT_PAGNUM = "minecraft:pagnum";
    private static final char PAGNUM_BASE = '\uE130';
    private static final int PAGNUM_REAL = 105;

    /**
     * Titolo normale: il cursore e' 7 px indietro rispetto al reale (immagine dichiarata 179), quindi x = -22 per cadere a -15;
     * l'avanzamento resta quello REALE (come StaffProfileGui.overlay), altrimenti i 7 px si tolgono due volte e il titolo
     * scritto dopo finisce 7 px a destra. Sfondo dei popup (cursore reale): x = -15.
     */
    private void drawPageNumber(GuiTitle g, int page, boolean real) {
        if (UNIFIED) {
            // "N/2" come lo staffprofile (stesso font pagnum)
            var num = page == 2 ? StaffPage2Glyphs.PAGE_2_2 : StaffPage2Glyphs.PAGE_1_2;
            g.at(real ? -15 : -22, "&f" + num.ch(), num.font(), num.real());
            return;
        }
        g.at(real ? -15 : -22, "&f" + (char) (PAGNUM_BASE + page - 1), FONT_PAGNUM, PAGNUM_REAL);
    }

    private Component title(UUID target, Snap s, int page) {
        GuiTitle g = new GuiTitle(plugin);
        scene(g, target, s, page, false);
        UserProfilePowers.topTitle(plugin, g, "profilo " + UserProfilePowers.nameOf(target));
        return g.build();
    }

    // ------------------------------------------------------------------
    //  Costruzione e aggiornamento
    // ------------------------------------------------------------------

    private Holder build(Player staff, UUID target, int page) {
        Snap s = snap(target);
        Holder h = new Holder(target, page);
        h.back = backTo.containsKey(staff.getUniqueId());
        h.staff = staff.getUniqueId();
        AdminCommand ac = plugin.getAdminCommand();
        h.admin = ac != null && ac.level(staff) >= ac.levelOfRole("admin");
        h.sig = sig(target, s);
        h.inventory = Bukkit.createInventory(h, SIZE, title(target, s, page));
        fill(h, target, s);
        return h;
    }

    /** Riapre l'inventario con il nuovo titolo (pattern di Tickets.open: la GUI non "lampeggia" per il resto del gioco). */
    private void openHolder(Player p, Holder h) {
        p.openInventory(h.inventory);
    }

    private void update(Player p, Holder h) {
        Snap s = snap(h.target);
        String sg = sig(h.target, s);
        if (!sg.equals(h.sig)) {
            openHolder(p, build(p, h.target, h.page));
        } else {
            fill(h, h.target, s);   // solo lore: si aggiorna al volo senza richiudere
        }
    }

    private void set(Holder h, int slot, ItemStack stack, String action) {
        ItemStack old = h.inventory.getItem(slot);
        if (old == null || !old.isSimilar(stack)) {
            h.inventory.setItem(slot, stack);
        }
        if (action != null) {
            h.actions.put(slot, action);
        } else {
            h.actions.remove(slot);
        }
    }

    private void setAll(Holder h, int[] slots, ItemStack stack, String action) {
        for (int s : slots) {
            set(h, s, stack, action);
        }
    }

    private void fill(Holder h, UUID target, Snap s) {
        if (h.page != PAGE_MAIN) {
            fillPage(h, target, s);
            return;
        }
        boolean online = Bukkit.getPlayer(target) != null;
        PlayerCounters pc = plugin.getCounters();

        setAll(h, S_CLOSE, pane(h.back ? "&cindietro" : "&cchiudi", List.of()), "close");
        setAll(h, S_INFO, pane("&6informazioni", List.of(
                "&7pagina: &f" + (h.page + 1) + "&8/&f" + PAGES)), null);   // ONDATA 4 punto 14: via i comandi inutili

        // testa
        setHead(h, target, online, h.admin);

        // sanzioni
        long now = System.currentTimeMillis();
        setAll(h, S_MUTE, timedItem("mute", s.mute(), now, false, ""), "sanc:MUTE");
        setAll(h, S_BAN, timedItem("ban", s.ban(), now, s.banFromWarns(), ""), "sanc:BAN");
        setAll(h, S_WARN, warnItem(s), "sanc:WARN");

        // palle e oggetti
        for (Icon ic : ICONS) {
            set(h, ic.slot(), counterItem(ic, target, pc, online), "item:" + ic.item().name());
        }
        set(h, S_POWER, powerItem(target, pc, online), "item:" + PlayerCounters.Item.POWER_CHARGES.name());

        // stamina: click = comandi (set, refill, infinite, empty, normal)
        setAll(h, S_STAMINA, staminaItem(target), "stamina");
        fillArrows(h);

        // miniere, potenziamenti, ricompense, exp: funzionano anche offline (dati salvati, modifiche al prossimo accesso)
        List<String> openLore = online ? List.of("&eclicca per aprire") : List.of(OFF_EDIT, "", "&eclicca per aprire");
        setAll(h, S_UPG_A, pane("&6miniere", openLore), "mines");
        setAll(h, S_UPG_B, pane("&6potenziamenti", openLore), "upg");
        setAll(h, S_RW_A, pane("&dricompense", openLore), "rw");
        List<String> expLore = new ArrayList<>();
        if (plugin.getProfileRewards() != null) {
            expLore.addAll(plugin.getProfileRewards().expLore(target));
        }
        if (!online) {
            expLore.add(OFF_EDIT);
        }
        expLore.add("");
        expLore.add("&eclicca per i comandi");
        setAll(h, S_RW_B, pane("&5pass / exp", expLore), "exp");
        List<String> soon = List.of("&7stato: &8in arrivo", "", "&eclicca per vedere");
        setAll(h, S_DEP, pane("&6deposito", List.of("&7vault sbloccati: &f" + plugin.getVault().allowed(target) + "&8/&f" + plugin.getVault().pages(), "",
                "&eclicca per aprire")), "vault");
        setAll(h, S_KEY, pane("&6chiavi", soon), "soon:chiavi");
        setAll(h, S_CHK, pane("&6assegni", soon), "soon:assegni");
        setAll(h, S_VOU, pane("&6buoni", soon), "soon:buoni");
    }

    /** Riga per il player offline: l'azione funziona lo stesso, si applica al suo prossimo accesso (R-OFF). */
    private static final String OFF_EDIT = "&7modifica: &fal prossimo accesso";

    /** Frecce della testata: non cicliche (a sinistra della prima e a destra dell'ultima pagina non fanno nulla). */
    private void fillArrows(Holder h) {
        boolean hasPrev = h.page > 0;
        boolean hasNext = h.page < PAGES - 1;
        setAll(h, S_PREV, pane(hasPrev ? "&epagina precedente" : "&8pagina precedente", List.of("&7pagina: &f" + (h.page + 1) + "&8/&f" + PAGES)),
                hasPrev ? "pg:prev" : null);
        setAll(h, S_NEXT, pane(hasNext ? "&epagina successiva" : "&8pagina successiva", List.of("&7pagina: &f" + (h.page + 1) + "&8/&f" + PAGES)),
                hasNext ? "pg:next" : null);
    }

    /** Pagine 0 e 2: stessa testata (testa, barre, X, info) + riquadri VIP/rank (pagina 0) o i sei bottoni (pagina 2). */
    private void fillPage(Holder h, UUID target, Snap s) {
        boolean online = Bukkit.getPlayer(target) != null;
        setAll(h, S_CLOSE, pane(h.back ? "&cindietro" : "&cchiudi", List.of()), "close");
        setAll(h, S_INFO, pane("&6informazioni", List.of(
                "&7pagina: &f" + (h.page + 1) + "&8/&f" + PAGES)), null);   // ONDATA 4 punto 14: via i comandi inutili
        setHead(h, target, online, h.admin);
        long now = System.currentTimeMillis();
        setAll(h, S_MUTE, timedItem("mute", s.mute(), now, false, ""), "sanc:MUTE");
        setAll(h, S_BAN, timedItem("ban", s.ban(), now, s.banFromWarns(), ""), "sanc:BAN");
        setAll(h, S_WARN, warnItem(s), "sanc:WARN");
        fillArrows(h);
        if (UNIFIED) {
            fillUnified(h, target);
            return;
        }
        if (h.page == PAGE_RANKS) {
            fillRanks(h, target);
            return;
        }
        setAll(h, S_B_RESET, pane("&bresetta", List.of("&7scegli: &fplayer o sanzioni", "", "&eclicca per scegliere")), "b_reset");
        setAll(h, S_B_HIST, pane("&9cronologia", List.of("&7scegli: &fmovimenti, sanzioni, acquisti", "", "&eclicca per scegliere")), "b_hist");
        setAll(h, S_B_PEXA, pane("&dpexa staff", List.of("&7gradi: &fstaff, co-founder e founder", "", "&eclicca per scegliere il grado")), "pexa");
        setAll(h, S_B_VIPADD, pane("&6aggiungi vip", List.of("&7durata: &fopzionale", "", "&eclicca per aggiungere")), "vip_add");
        setAll(h, S_B_VIPMOD, pane("&6modifica vip", List.of("&7azioni: &fcambia o toglie", "", "&eclicca per scegliere")), "vip_mod");
        setAll(h, S_B_RANKS, pane("&drank speciali", List.of("&7azioni: &faggiungi, cambia, togli", "", "&eclicca per scegliere")), "ranks");
    }

    /**
     * Pagina 1 UNIFICATA (identica allo staffprofile pag1): barra del grado VIP/PLAYER al posto del grado staff, pezzetti dei rank
     * speciali (youtuber, streamer, booster, partner) al posto dei ruoli aggiuntivi, pannello 3x2 con i sei bottoni
     * (resetta, cronologia, pexa staff / aggiungi vip, modifica vip, rank speciali). Funziona anche offline (SpecialRanks).
     */
    private void fillUnified(Holder h, UUID target) {
        SpecialRanks sr = SpecialRanks.of(plugin);
        boolean online = Bukkit.getPlayer(target) != null;
        String vip = sr.vipOf(target);
        long exp = sr.vipExpiry(target);
        List<String> vl = new ArrayList<>();
        vl.add("&7grado: &f" + (vip == null ? "PLAYER" : "VIP"));
        if (vip != null) {
            vl.add("&7scadenza: &f" + (exp > 0 ? DATE.format(Instant.ofEpochMilli(exp)) : "permanente"));
        }
        setAll(h, S_U_GRADE, pane(vip == null ? "&fPLAYER" : "&6VIP", vl), null);

        List<String> ranks = orderedRanks(sr.ranksOf(target));
        int n = Math.min(4, ranks.size());
        if (n == 0) {
            setAll(h, S_U_RANKS, pane("&7nessun rank speciale", List.of("&7possibili: &fyoutuber, streamer, booster, partner")), null);
        } else {
            int[] spans = UserPage1Glyphs.spans(n);
            int slot = 0;
            for (int i = 0; i < spans.length && i < n; i++) {
                String id = ranks.get(i);
                long ex = sr.rankExpiry(target, id);
                ItemStack st = pane(rankColor(id) + id.toUpperCase(java.util.Locale.ROOT), List.of(
                        "&7rank speciale: &f" + id.toUpperCase(java.util.Locale.ROOT),
                        "&7scadenza: &f" + (ex > 0 ? DATE.format(Instant.ofEpochMilli(ex)) : "permanente")));
                for (int k = 0; k < spans[i] && slot < S_U_RANKS.length; k++, slot++) {
                    set(h, S_U_RANKS[slot], st, null);
                }
            }
        }
        // ONDATA 4 punto 11: in basso torna la STAMINA (le 2 celle neutre scadenza / ultimo accesso sono tolte: la scadenza VIP sta nel grado)
        setAll(h, S_U_STAMINA, staminaItem(target), "stamina");
        List<String> off = online ? List.of() : List.of(OFF_EDIT);
        setAll(h, S_U_RESET, pane("&bresetta", linesWith(List.of("&7scegli: &fplayer o sanzioni"), off, "&eclicca per scegliere")), "b_reset");
        setAll(h, S_U_HIST, pane("&9cronologia", linesWith(List.of("&7scegli: &fmovimenti, sanzioni, acquisti"), off, "&eclicca per scegliere")), "b_hist");
        setAll(h, S_U_PEXA, pane("&dpexa staff", linesWith(List.of("&7gradi: &fstaff, co-founder e founder"), off, "&eclicca per scegliere il grado")), "pexa");
        setAll(h, S_U_VIPADD, pane("&6aggiungi vip", linesWith(List.of("&7scegli: &fa tempo o permanente"), off, "&eclicca per aggiungere")), "vip_add");
        setAll(h, S_U_VIPMOD, pane("&6modifica vip", linesWith(List.of("&7azioni: &f+ giorni, - giorni, rimuovi"), off, "&eclicca per scegliere")), "vip_mod");
        setAll(h, S_U_RANKS_BTN, pane("&drank speciali", linesWith(List.of("&7rank: &fyoutuber, streamer, booster, partner"), off, "&eclicca per scegliere")), "ranks");
    }

    private static List<String> linesWith(List<String> head, List<String> extra, String hint) {
        List<String> l = new ArrayList<>(head);
        l.addAll(extra);
        l.add("");
        l.add(hint);
        return l;
    }

    /** Pagina 0: grado VIP/PLAYER nel riquadro grande, rank speciali nelle 3 caselle (frecce se sono di piu'). Le pillole sono nel titolo. */
    private void fillRanks(Holder h, UUID target) {
        SpecialRanks sr = SpecialRanks.of(plugin);
        String vip = sr.vipOf(target);
        long exp = sr.vipExpiry(target);
        List<String> vl = new ArrayList<>();
        vl.add("&7grado: &f" + (vip == null ? "PLAYER" : "VIP"));
        if (vip != null) {
            vl.add("&7scadenza: &f" + (exp > 0 ? DATE.format(Instant.ofEpochMilli(exp)) : "permanente"));
        }
        vl.add("");
        vl.add("&7modifica: &fpagina 3");
        setAll(h, S_VIP, pane(vip == null ? "&fPLAYER" : "&6VIP", vl), null);

        List<String> ranks = sr.ranksOf(target);
        int n = ranks.size();
        int off = rankWindow(target, n);
        for (int i = 0; i < RANKS_VISIBLE; i++) {
            if (off + i < n) {
                String id = ranks.get(off + i);
                long ex = sr.rankExpiry(target, id);
                setAll(h, S_RANK_CARDS[i], pane(rankColor(id) + id.toUpperCase(java.util.Locale.ROOT),
                        List.of("&7rank speciale: &f" + id.toUpperCase(java.util.Locale.ROOT),
                                "&7scadenza: &f" + (ex > 0 ? DATE.format(Instant.ofEpochMilli(ex)) : "permanente"),
                                "&7rank: &f" + (off + i + 1) + "&8/&f" + n)), null);
            } else {
                setAll(h, S_RANK_CARDS[i], pane(n == 0 && i == 0 ? "&8nessun rank speciale" : "&8casella vuota",
                        List.of("&7modifica: &fpagina 3")), null);
            }
        }
        boolean up = off > 0;
        boolean down = off + RANKS_VISIBLE < n;
        set(h, S_RANK_UP, pane(up ? "&erank precedenti" : "&8rank precedenti", List.of("&7rank: &f" + n)), up ? "rank:up" : null);
        set(h, S_RANK_MID, pane("&7rank " + (n == 0 ? 0 : off + 1) + "-" + Math.min(n, off + RANKS_VISIBLE), List.of("&7rank: &f" + n)), null);
        set(h, S_RANK_DOWN, pane(down ? "&erank successivi" : "&8rank successivi", List.of("&7rank: &f" + n)), down ? "rank:down" : null);
    }

    private static String rankColor(String id) {
        return switch (id) {
            case "youtuber" -> "&c";
            case "streamer" -> "&5";
            case "booster" -> "&d";
            case "partner" -> "&b";
            default -> "&f";
        };
    }

    private static List<String> linesOf(String a, String b) {
        List<String> l = new ArrayList<>();
        l.add(a);
        if (!b.isEmpty()) {
            l.add(b);
        }
        return l;
    }

    // ------------------------------------------------------------------
    //  Item (slot invisibili con nome e lore)
    // ------------------------------------------------------------------

    private ItemStack pane(String name, List<String> lore) {
        return pane(plugin.text(name), lore);
    }

    private ItemStack pane(Component name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(name);
        if (lore != null && !lore.isEmpty()) {
            meta.lore(loreOf(lore));
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private List<Component> loreOf(List<String> lore) {
        List<Component> out = new ArrayList<>();
        for (String raw : lore) {
            if (raw == null || raw.isBlank()) {
                out.add(plugin.color(" "));
            } else {
                out.add(plugin.text(raw));
            }
        }
        return out;
    }

    private static String nameOf(UUID id) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        String n = op.getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    private long playMinutes(UUID id) {
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            return plugin.getAmmo().getCounter(online, "rw_play");
        }
        try {
            return Bukkit.getOfflinePlayer(id).getStatistic(Statistic.PLAY_ONE_MINUTE) / 1200L;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Riquadro testa: slot 9 = testa 2D grande (sborda sugli altri 3), 10/18/19 = pane invisibili, stesso nome e lore. */
    private void setHead(Holder h, UUID target, boolean online, boolean admin) {
        List<String> lore = headLore(target, online, admin);
        Component name = plugin.color("&f" + nameOf(target));
        set(h, S_HEAD[0], Heads.head2d(target, true, name, loreOf(lore)), "head");
        ItemStack p = pane(name, lore);
        for (int i = 1; i < S_HEAD.length; i++) {
            set(h, S_HEAD[i], p, "head");
        }
    }

    private List<String> headLore(UUID target, boolean online, boolean admin) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(target);
        List<String> lore = new ArrayList<>();
        if (plugin.getPlayerIds() != null) {
            lore.add("&7id utente: &f" + plugin.getPlayerIds().userId(target));
            String sid = plugin.getPlayerIds().staffId(target);
            if (sid != null) {
                lore.add("&7id staffer: &f" + sid);
            }
        }
        if (online) {
            lore.add("&7stato: &aonline");
        } else {
            long seen = op.getLastSeen();
            lore.add("&7stato: &8offline");
            if (seen > 0) {
                lore.add("&7visto: &f" + DATE.format(Instant.ofEpochMilli(seen)));
            }
        }
        long mins = playMinutes(target);
        lore.add("&7playtime: &f" + (mins < 0 ? "n/d" : minutes(mins)));
        long login = op.getLastLogin();
        lore.add("&7ultimo login: &f" + (login > 0 ? DATE.format(Instant.ofEpochMilli(login)) : "mai"));
        if (isStaff(target)) {
            lore.add("");
            lore.add("&7staff: &asì");
        }
        boolean sp = hasStaffProfile(target);
        // ONDATA 4 punto 10: STESSI comandi e STESSA lore dello staffprofile: riga "clicca" in alto, Q sotto
        if (sp || admin) {
            lore.add("");
            if (sp) {
                lore.add("&eclicca per aprire il profilo staff");
            }
            if (admin) {
                lore.add("&eQ per cambiare nick");
            }
        }
        return lore;
    }

    /** Lo staffprofile esiste solo per chi e' stato staff almeno una volta (anche ora depexato). */
    private boolean hasStaffProfile(UUID id) {
        StaffDiscipline d = plugin.getStaffDiscipline();
        return d != null ? d.everStaff(id) : isStaff(id);
    }

    private ItemStack timedItem(String label, SanctionManager.Status st, long now, boolean fromWarns, String extra) {
        List<String> lore = new ArrayList<>();
        String color = fromWarns && st.active() ? "&5" : st.active() ? "&c" : "&7";
        if (st.active()) {
            lore.add("&7stato: " + color + "attivo");
            if (st.endMs() <= 0 || st.totalMs() <= 0) {
                lore.add("&7mancano: &fpermanente");
            } else {
                lore.add("&7mancano: &f" + dur(Math.max(0, st.endMs() - now)));
                lore.add("&7durata: &f" + dur(st.totalMs()));
            }
            if (fromWarns) {
                lore.add("&7causa: &54 warn");
            }
        } else {
            lore.add("&7stato: &anon sanzionato");
        }
        lore.add("");
        lore.add("&esinistro comandi &8| &edestro storico");
        return pane(color + label, lore);
    }

    private ItemStack warnItem(Snap s) {
        List<String> lore = new ArrayList<>();
        int w = s.warns();
        lore.add("&7warn: &f" + w + "&8/&f" + WARN_N);
        if (s.banFromWarns()) {
            lore.add("&7ban: &5per i 4 warn");
        }
        if (!s.warnNote().isBlank()) {
            lore.add("");
            for (String part : wrap(s.warnNote(), LoreWrap.LIMIT)) {
                lore.add("&d" + part);
            }
        }
        lore.add("");
        lore.add("&esinistro comandi &8| &edestro storico");
        String color = s.banFromWarns() && w >= WARN_N ? "&5" : w == 0 ? "&7" : w == 1 ? "&e" : w == 2 ? "&6" : "&c";
        return pane(color + "warn", lore);
    }

    private ItemStack counterItem(Icon ic, UUID target, PlayerCounters pc, boolean online) {
        List<String> lore = new ArrayList<>();
        lore.add("&7disponibili: &f" + amount(pc, target, ic.item()));
        if (ic.fired()) {
            lore.add("&7sparate: &f" + pc.totalFired(target, ic.item()));
        }
        if (!online) {
            lore.add(OFF_EDIT);   // i comandi funzionano anche offline (coda al login)
        }
        lore.add("");
        lore.add("&eclicca per i comandi");
        return pane(ic.color() + ic.name(), lore);
    }

    private ItemStack staminaItem(UUID target) {
        int pct = staminaPercent(target);
        Player tp = Bukkit.getPlayer(target);
        Power pw = plugin.getPower();
        List<String> lore = new ArrayList<>();
        if (pct >= 0 && tp != null && pw != null) {
            lore.add("&7livello: &f" + pct + "%");
            lore.add("&7modalità: &f" + pw.mode(tp));
        } else {
            lore.add(OFF_EDIT);   // la stamina sta nel player: offline si modifica al suo prossimo accesso
            // offline la stamina non si conosce: si mostrano il reset e i comandi gia' in coda (per non ripeterli)
            if (OfflinePdc.get(plugin).resetQueued(target)) {
                lore.add("&7reset: &fin coda (stamina di partenza)");
            }
            StaffTasks st = plugin.getStaffTasks();
            if (st != null) {
                for (String q : st.pendingOffline(target, "stamina", "stamina_mode")) {
                    lore.add("&7in coda: &f" + q);
                }
            }
        }
        lore.add("");
        lore.add("&eclicca per i comandi");
        return pane("&estamina", lore);
    }

    private ItemStack powerItem(UUID target, PlayerCounters pc, boolean online) {
        int charges = pc.value(target, PlayerCounters.Item.POWER_CHARGES);
        List<String> lore = new ArrayList<>();
        lore.add("&7attivo: " + (charges > 0 ? "&asì" : "&cno") + " &8(&f" + amount(pc, target, PlayerCounters.Item.POWER_CHARGES) + "&8)");
        lore.add("&7utilizzi: &f" + amount(pc, target, PlayerCounters.Item.POWER_USES));
        lore.add("&7sparati: &f" + pc.totalFired(target, PlayerCounters.Item.POWER_CHARGES));
        if (!online) {
            lore.add(OFF_EDIT);
        }
        lore.add("");
        lore.add("&eclicca per i comandi");
        return pane("&6colpo potenziato", lore);
    }

    private static String amount(PlayerCounters pc, UUID target, PlayerCounters.Item it) {
        int v = pc.value(target, it);
        int max = pc.max(target, it);
        return max == Integer.MAX_VALUE ? String.valueOf(v) : v + "&8/&f" + max;
    }

    // ------------------------------------------------------------------
    //  Formati
    // ------------------------------------------------------------------

    private static String dur(long ms) {
        long s = Math.max(0, ms / 1000);
        long d = s / 86400;
        long h = (s % 86400) / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        if (d > 0) {
            return d + "g " + h + "h";
        }
        if (h > 0) {
            return h + "h " + m + "m";
        }
        if (m > 0) {
            return m + "m " + sec + "s";
        }
        return sec + "s";
    }

    private static String minutes(long m) {
        long d = m / 1440;
        long h = (m % 1440) / 60;
        long mm = m % 60;
        if (d > 0) {
            return d + "g " + h + "h " + mm + "m";
        }
        return h + "h " + mm + "m";
    }

    private static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split(" ")) {
            if (cur.length() > 0 && cur.length() + 1 + w.length() > width) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) {
                cur.append(' ');
            }
            cur.append(w);
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }

    // ------------------------------------------------------------------
    //  Click
    // ------------------------------------------------------------------

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player p)) {
            return;
        }
        String action = h.actions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        org.bukkit.event.inventory.ClickType ct = event.getClick();
        boolean drop = ct == org.bukkit.event.inventory.ClickType.DROP || ct == org.bukkit.event.inventory.ClickType.CONTROL_DROP;
        // Q solo sulla testa (cambio nick); le eliminazioni stanno nei popup (Q li'); tutto il resto non risponde a Q
        if (drop && !action.equals("head")) {
            return;
        }
        if (drop) {
            action = "head_q";
        }
        final String act = action;
        plugin.guiClick(p);
        final boolean right = event.isRightClick();
        final UUID target = h.target;
        // tutto al tick dopo: aprire o chiudere inventari dentro l'evento click lascia la gui in stato incerto
        final int page = h.page;
        Bukkit.getScheduler().runTask(plugin, () -> handle(p, target, act, right, page));
    }

    private void handle(Player p, UUID target, String action, boolean right, int page) {
        if (!p.isOnline()) {
            return;
        }
        if (action.equals("close")) {
            Runnable back = backTo.remove(p.getUniqueId());
            if (back != null) {
                back.run();   // aperto da un'altra GUI: si torna li'
            } else {
                p.closeInventory();
            }
        } else if (action.equals("pg:prev")) {
            open(p, target, Math.max(0, page - 1));
        } else if (action.equals("pg:next")) {
            open(p, target, Math.min(PAGES - 1, page + 1));
        } else if (action.equals("b_reset") || action.equals("b_hist") || action.equals("pexa")
                || action.equals("vip_add") || action.equals("vip_mod") || action.equals("ranks")) {
            pageAction(p, target, action, page);
        } else if (action.equals("rank:up") || action.equals("rank:down")) {
            int cur = rankOff.getOrDefault(target, 0);
            rankOff.put(target, Math.max(0, cur + (action.equals("rank:up") ? -1 : 1)));
            open(p, target, PAGE_RANKS);
        } else if (action.equals("head_q")) {
            AdminCommand ac = plugin.getAdminCommand();
            if (ac != null && ac.level(p) >= ac.levelOfRole("admin")) {
                NickChange.begin(plugin, p, target, id -> back(p, id), popupBg(target, page));
            }
        } else if (action.equals("head")) {
            if (hasStaffProfile(target)) {   // qualsiasi click (come lo staffprofile verso il profilo utente)
                plugin.getStaffProfile().open(p, target);
            }
        } else if (action.startsWith("sanc:")) {
            SanctionManager.Kind kind = SanctionManager.Kind.valueOf(action.substring(5));
            if (right) {
                openHistory(p, target, kind);
            } else {
                sanctionMenu(p, target, kind, page);
            }
        } else if (action.equals("stamina")) {
            if (!right) {
                staminaMenu(p, target, page);
            }
        } else if (action.startsWith("item:")) {
            PlayerCounters.Item it = PlayerCounters.Item.valueOf(action.substring(5));
            if (right) {
                return;
            }
            itemMenu(p, target, it, page);
        } else if (action.equals("vault")) {
            if (!right) {
                plugin.getVaultGui().openForStaff(p, target, () -> back(p, target));
            }
        } else if (action.startsWith("soon:")) {
            if (!right) {
                plugin.getGnTest().openSoon(p, target, action.substring(5), page, () -> back(p, target));
            }
        } else if (action.equals("mines") || action.equals("upg") || action.equals("rw") || action.equals("exp")) {
            if (right) {
                return;
            }
            // anche offline (R-OFF): le GUI lavorano per UUID sui dati salvati (metodi di Giovanni)
            Runnable back = () -> back(p, target);
            switch (action) {
                case "mines" -> plugin.getProfileMines().open(p, target, back);
                case "upg" -> plugin.getProfileUpgrades().open(p, target, back);
                case "rw" -> plugin.getProfileRewards().open(p, target, back);
                default -> plugin.getProfileRewards().openExp(p, target, back, popupBg(target, page));
            }
        }
    }

    private void back(Player p, UUID target) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                open(p, target, lastPage.getOrDefault(p.getUniqueId(), 0));
            }
        });
    }

    // ------------------------------------------------------------------
    //  Azioni delle pagine 2/3
    // ------------------------------------------------------------------

    private void pageAction(Player p, UUID target, String action, int page) {
        Runnable again = () -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                open(p, target, page);
            }
        });
        Consumer<GuiTitle> bg = g -> drawDimmedBackground(g, target, page);
        UserProfilePowers ui = plugin.getProfileUi();
        switch (action) {
            case "b_reset" -> ui.choose(p, UserProfilePowers.Panel.RESET, "RESETTA", List.of(
                            new UserProfilePowers.Choice("reset_player", "reset player", "azzera tutto tranne le sanzioni", true),
                            new UserProfilePowers.Choice("reset_sanc", "reset sanzioni", "azzera mute, ban, warn e cronologia", true)),
                    bg, cmd -> Bukkit.getScheduler().runTask(plugin, () -> resetPick(p, target, cmd, bg, again)), null, again);
            case "b_hist" -> ui.choose(p, UserProfilePowers.Panel.HISTORY, "CRONOLOGIA", List.of(
                            new UserProfilePowers.Choice("hist_moves", "movimenti", "miniere, negozi, ticket..."),
                            new UserProfilePowers.Choice("hist_sanc", "sanzioni", "warn, mute e ban"),
                            new UserProfilePowers.Choice("hist_buys", "acquisti", "acquisti del player")),
                    bg, cmd -> Bukkit.getScheduler().runTask(plugin, () -> histPick(p, target, cmd, bg, again)), null, again);
            case "pexa" -> plugin.getRoleGui().open(p, target, bg, again);
            case "vip_add" -> vipAdd(p, target, bg, again);
            case "vip_mod" -> vipMod(p, target, bg, again);
            case "ranks" -> ranksMenu(p, target, bg, again);
            default -> { }
        }
    }

    private void resetPick(Player p, UUID target, String cmd, Consumer<GuiTitle> bg, Runnable again) {
        if (cmd.equals("reset_player")) {
            if (!authorize(p, target, "profile", "reset", 0)) {
                return;
            }
            plugin.getProfileUi().confirmOver(p, "Resettare il player " + nameOf(target) + "?", bg, () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) {
                    return;
                }
                if (!authorize(p, target, "profile", "reset", 0)) {
                    again.run();
                    return;
                }
                // reset totale: mai in una task, quindi sotto admin non si puo' (fuori incarico)
                if (plugin.getStaffTasks() != null
                        && !plugin.getStaffTasks().allows(p, "reset", "player_all", null, target, 0)) {
                    again.run();
                    return;
                }
                String summary = plugin.getPlayerReset().resetPlayer(target, p);
                plugin.getMovements().record(target, MovementLog.Type.STAFF, "Reset del player da " + p.getName());
                audit(p, "profile.reset player " + nameOf(target));
                GuiMsg.send(plugin, p, "&aplayer " + nameOf(target) + " resettato" + (summary == null || summary.isBlank() ? "" : ": &7" + summary));
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
                again.run();
            }), again);
        } else {
            if (!authorize(p, target, "sanctions", "undo", 0)) {
                return;
            }
            plugin.getProfileUi().confirmOver(p, "Resettare le sanzioni di " + nameOf(target) + "?", bg, () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) {
                    return;
                }
                if (!authorize(p, target, "sanctions", "undo", 0)) {
                    again.run();
                    return;
                }
                plugin.getSanctions().resetAll(target);
                plugin.getMovements().record(target, MovementLog.Type.STAFF, "Reset delle sanzioni da " + p.getName());
                audit(p, "sanctions.undo resetall " + nameOf(target));
                GuiMsg.send(plugin, p, "&asanzioni di " + nameOf(target) + " resettate");
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
                again.run();
            }), again);
        }
    }

    private void histPick(Player p, UUID target, String cmd, Consumer<GuiTitle> bg, Runnable again) {
        switch (cmd) {
            case "hist_moves" -> {
                if (authorize(p, target, "profile", "see", 0)) {
                    plugin.getProfileLists().openMovements(p, target, bg, again);
                }
            }
            case "hist_sanc" -> {
                if (authorize(p, target, "sanctions", "see", 0)) {
                    plugin.getProfileLists().openSanctions(p, target, bg, again);
                }
            }
            default -> {
                if (authorize(p, target, "profile", "see", 0)) {
                    plugin.getProfileLists().openPurchases(p, target, bg, again);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    //  VIP e rank speciali (SpecialRanks: funzionano anche offline)
    // ------------------------------------------------------------------

    /** Durata scritta dallo staff: "0", "perm" o vuoto = permanente; altrimenti numero + m/h/g/s (minuti, ore, giorni, settimane). -1 = non valida. */
    private static long parseDuration(String raw) {
        String t = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (t.isEmpty() || t.equals("0") || t.startsWith("perm")) {
            return 0;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,6})\\s*([mhgdws]?)").matcher(t);
        if (!m.matches()) {
            return -1;
        }
        long n = Long.parseLong(m.group(1));
        long unit = switch (m.group(2)) {
            case "m" -> 60_000L;
            case "h" -> 3_600_000L;
            case "s", "w" -> 7 * 86_400_000L;
            default -> 86_400_000L;   // g / d / senza unita'
        };
        return n * unit;
    }

    private static String durText(long ms) {
        return ms <= 0 ? "permanente" : dur(ms);
    }

    /** Chiede la durata (opzionale: 0 = permanente) poi chiama onOk(scadenza in millisecondi o 0). */
    private void askDuration(Player p, Runnable cancel, java.util.function.LongConsumer onOk) {
        askDuration(p, cancel, onOk, false);
    }

    /** timedOnly = la durata e' obbligatoria (VIP A TEMPO): 0 / permanente non vale. */
    private void askDuration(Player p, Runnable cancel, java.util.function.LongConsumer onOk, boolean timedOnly) {
        plugin.getProfileUi().askText(p, "durata", timedOnly ? "DURATA ES 30G" : "DURATA 0 PERMANENTE", timedOnly ? "30g" : "0",
                txt -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) {
                return;
            }
            long d = parseDuration(txt);
            if (d < 0 || (timedOnly && d == 0)) {
                GuiMsg.send(plugin, p, "&cdurata non valida (esempi: 30g, 12h, 90m, 2w" + (timedOnly ? "" : ", 0 = permanente") + ")");
                askDuration(p, cancel, onOk, timedOnly);
                return;
            }
            onOk.accept(d);
        }), cancel);
    }

    private void vipAdd(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again) {
        if (!authorize(p, target, "profile", "edit", 0)) {
            return;
        }
        if (SpecialRanks.of(plugin).vipOf(target) != null) {
            GuiMsg.send(plugin, p, "&c" + nameOf(target) + " e gia VIP: usa MODIFICA VIP");
            again.run();
            return;
        }
        // popup AGGIUNGI VIP di Davide: VIP A TEMPO (chiede la durata) | VIP PERMANENTE
        plugin.getProfileUi().choose(p, UserProfilePowers.Panel.VIP_ADD, "AGGIUNGI VIP", List.of(
                        new UserProfilePowers.Choice("vip_timed", "vip a tempo", "scegli la durata (es. 30g)"),
                        new UserProfilePowers.Choice("vip_perm", "vip permanente", "nessuna scadenza")), bg,
                cmd -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) {
                        return;
                    }
                    if (cmd.equals("vip_timed")) {
                        askDuration(p, () -> vipAdd(p, target, bg, again), d -> grantVip(p, target, bg, again, d), true);
                    } else {
                        grantVip(p, target, bg, again, 0);
                    }
                }), null, again);
    }

    private void grantVip(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again, long d) {
        plugin.getProfileUi().confirmOver(p, "Dare il VIP a " + nameOf(target) + " per " + durText(d) + "?", bg,
                () -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) {
                        return;
                    }
                    SpecialRanks.of(plugin).setVip(target, "vip", d > 0 ? System.currentTimeMillis() + d : 0);
                    done(p, target, "VIP dato (" + durText(d) + ")", "profile.edit vip add " + nameOf(target) + " " + durText(d));
                    again.run();
                }), again);
    }

    private static final long DAY_MS_VIP = 86_400_000L;

    /** Popup MODIFICA VIP di Davide: + GIORNI, - GIORNI, RIMUOVI VIP (solo Q, poi la conferma). */
    private void vipMod(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again) {
        if (!authorize(p, target, "profile", "edit", 0)) {
            return;
        }
        if (SpecialRanks.of(plugin).vipOf(target) == null) {
            GuiMsg.send(plugin, p, "&c" + nameOf(target) + " non e VIP: usa AGGIUNGI VIP");
            again.run();
            return;
        }
        long exp = SpecialRanks.of(plugin).vipExpiry(target);
        String now = exp > 0 ? "scade il " + DATE.format(Instant.ofEpochMilli(exp)) : "permanente";
        plugin.getProfileUi().choose(p, UserProfilePowers.Panel.VIP_MOD, "MODIFICA VIP", List.of(
                        new UserProfilePowers.Choice("vip_plus", "+ giorni", "allunga il VIP\nora: " + now, false, "&a"),
                        new UserProfilePowers.Choice("vip_minus", "- giorni", "accorcia il VIP\nora: " + now, false, "&6"),
                        new UserProfilePowers.Choice("vip_remove", "rimuovi vip", "toglie il grado VIP", true, "&c")), bg,
                cmd -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) {
                        return;
                    }
                    if (cmd.equals("vip_remove")) {
                        plugin.getProfileUi().confirmOver(p, "Togliere il VIP a " + nameOf(target) + "?", bg,
                                () -> Bukkit.getScheduler().runTask(plugin, () -> {
                                    if (!p.isOnline()) {
                                        return;
                                    }
                                    SpecialRanks.of(plugin).setVip(target, null, 0);
                                    done(p, target, "VIP tolto", "profile.edit vip remove " + nameOf(target));
                                    again.run();
                                }), again);
                        return;
                    }
                    long cur = SpecialRanks.of(plugin).vipExpiry(target);
                    if (cur <= 0) {
                        GuiMsg.send(plugin, p, "&c" + nameOf(target) + " ha il VIP permanente: niente da " + (cmd.equals("vip_plus") ? "allungare" : "accorciare"));
                        again.run();
                        return;
                    }
                    boolean plus = cmd.equals("vip_plus");
                    plugin.getProfileUi().askNumber(p, plus ? "giorni da aggiungere" : "giorni da togliere", plus ? "+ GIORNI" : "- GIORNI",
                            1, 3650, days -> Bukkit.getScheduler().runTask(plugin, () -> vipDays(p, target, plus, days, bg, again)),
                            () -> Bukkit.getScheduler().runTask(plugin, () -> vipMod(p, target, bg, again)));
                }), null, again);
    }

    private void vipDays(Player p, UUID target, boolean plus, long days, Consumer<GuiTitle> bg, Runnable again) {
        if (!p.isOnline()) {
            return;
        }
        long cur = SpecialRanks.of(plugin).vipExpiry(target);
        if (SpecialRanks.of(plugin).vipOf(target) == null || cur <= 0) {
            again.run();   // nel frattempo e' cambiato: niente da fare
            return;
        }
        long next = cur + (plus ? 1 : -1) * days * DAY_MS_VIP;
        long nowMs = System.currentTimeMillis();
        if (next <= nowMs) {
            // togliendo tutti quei giorni il VIP e' gia' scaduto: si toglie il grado (con conferma)
            plugin.getProfileUi().confirmOver(p, "Con " + days + " giorni in meno il VIP di " + nameOf(target) + " finisce subito: toglierlo?", bg,
                    () -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!p.isOnline()) {
                            return;
                        }
                        SpecialRanks.of(plugin).setVip(target, null, 0);
                        done(p, target, "VIP tolto (-" + days + " giorni)", "profile.edit vip remove " + nameOf(target) + " -" + days + "g");
                        again.run();
                    }), again);
            return;
        }
        plugin.getProfileUi().confirmOver(p, (plus ? "Aggiungere " : "Togliere ") + days + " giorni al VIP di " + nameOf(target) + "?", bg,
                () -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) {
                        return;
                    }
                    SpecialRanks.of(plugin).setVip(target, "vip", next);
                    done(p, target, "VIP " + (plus ? "+" : "-") + days + " giorni", "profile.edit vip " + (plus ? "plus " : "minus ") + days + "g " + nameOf(target));
                    again.run();
                }), again);
    }

    /**
     * Popup RANK SPECIALI di Davide: i 4 rank (YOUTUBER, STREAMER, BOOSTER, PARTNER), attivo (verde) / spento (rosso) nel nome e nella lore.
     * Click su un rank spento = lo dai (chiede la durata); click su un rank attivo = ne cambi la durata; Q su un rank attivo = lo togli.
     */
    private void ranksMenu(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again) {
        if (!authorize(p, target, "profile", "edit", 0)) {
            return;
        }
        SpecialRanks sr = SpecialRanks.of(plugin);
        List<String> owned = sr.ranksOf(target);
        List<UserProfilePowers.Choice> cells = new ArrayList<>();
        for (String r : UserPage1Glyphs.RANK_ORDER) {
            boolean on = owned.contains(r);
            long ex = on ? sr.rankExpiry(target, r) : 0;
            String lore = on ? "&aattivo&7: " + (ex > 0 ? "scade il " + DATE.format(Instant.ofEpochMilli(ex)) : "permanente") + "\nclicca: cambia la durata\nQ: toglie il rank"
                    : "&cnon attivo\nclicca: dai il rank";
            cells.add(new UserProfilePowers.Choice(r, r, lore, false, on ? "&a" : "&c"));
        }
        plugin.getProfileUi().choose(p, UserProfilePowers.Panel.RANK, "RANK", cells, bg,
                rank -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) {
                        rankPick(p, target, SpecialRanks.of(plugin).ranksOf(target).contains(rank) ? "rank_change" : "rank_add", rank, bg, again);
                    }
                }),
                rank -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) {
                        return;
                    }
                    if (SpecialRanks.of(plugin).ranksOf(target).contains(rank)) {
                        rankPick(p, target, "rank_remove", rank, bg, again);
                    } else {
                        ranksMenu(p, target, bg, again);   // Q su un rank spento: non c'e' niente da togliere
                    }
                }), again);
    }

    private void rankPick(Player p, UUID target, String cmd, String rank, Consumer<GuiTitle> bg, Runnable again) {
        if (!p.isOnline()) {
            return;
        }
        String rn = rank.toUpperCase(java.util.Locale.ROOT);
        if (cmd.equals("rank_remove")) {
            plugin.getProfileUi().confirmOver(p, "Togliere il rank " + rn + " a " + nameOf(target) + "?", bg,
                    () -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!p.isOnline()) {
                            return;
                        }
                        SpecialRanks.of(plugin).remove(target, rank);
                        done(p, target, "rank " + rn + " tolto", "profile.edit rank remove " + rank + " " + nameOf(target));
                        again.run();
                    }), again);
            return;
        }
        boolean add = cmd.equals("rank_add");
        askDuration(p, again, d -> plugin.getProfileUi().confirmOver(p,
                (add ? "Dare il rank " : "Cambiare la durata del rank ") + rn + (add ? " a " : " di ") + nameOf(target) + " per " + durText(d) + "?", bg,
                () -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) {
                        return;
                    }
                    SpecialRanks sr = SpecialRanks.of(plugin);
                    if (!add) {
                        sr.remove(target, rank);   // cambia = rimette il rank con la nuova durata
                    }
                    sr.add(target, rank, d > 0 ? System.currentTimeMillis() + d : 0);
                    done(p, target, "rank " + rn + (add ? " dato" : " cambiato") + " (" + durText(d) + ")",
                            "profile.edit rank " + (add ? "add " : "change ") + rank + " " + nameOf(target) + " " + durText(d));
                    again.run();
                }), again));
    }

    /** Messaggio, audit e cronologia movimenti del player per una modifica a VIP / rank. */
    private void done(Player p, UUID target, String what, String auditText) {
        audit(p, auditText);
        plugin.getMovements().record(target, MovementLog.Type.STAFF, what + " da " + p.getName());
        GuiMsg.send(plugin, p, "&a" + what + " a " + nameOf(target));
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
    }

    // ------------------------------------------------------------------
    //  Stamina
    // ------------------------------------------------------------------

    /**
     * Sfondo dei popup comandi aperti dalla pagina indicata: la pagina (anche la 1) scurita con il titolo del profilo
     * (stesso sfondo dei popup di pageAction).
     */
    private java.util.function.Consumer<GuiTitle> popupBg(UUID target, int page) {
        return g -> drawDimmedBackground(g, target, page);
    }

    private void staminaMenu(Player p, UUID target, int page) {
        if (!authorize(p, target, "profile", "edit", 0)) {
            return;
        }
        // anche offline tutti i comandi (in coda, applicati al login); etichetta senza nick: il nick e' gia' nel titolo
        List<String> cmds = List.of("set", "full", "infinite", "reset");
        plugin.getProfileUi().openCommands(p, "stamina", cmds,
                cmd -> Bukkit.getScheduler().runTask(plugin, () -> staminaPick(p, target, cmd, page)),
                () -> back(p, target), false, null, popupBg(target, page));
    }

    private void staminaPick(Player p, UUID target, String cmd, int page) {
        if (!p.isOnline()) {
            return;
        }
        if (!authorize(p, target, "profile", "edit", 0)) {
            back(p, target);
            return;
        }
        UserProfilePowers ui = plugin.getProfileUi();
        Runnable cancel = () -> back(p, target);
        if (cmd.equals("set")) {
            ui.askNumber(p, "stamina %", "SETTA STAMINA 0 100", 0, 100, v -> applyStamina(p, target, "set", (int) v), cancel);
        } else {
            ui.confirm(p, (cmd.equals("full") ? "Riempire la stamina di " : cmd.equals("infinite") ? "Rendere infinita la stamina di "
                    : "Svuotare la stamina di ") + nameOf(target) + "?", popupBg(target, page), () -> applyStamina(p, target, cmd, 0), cancel);
        }
    }

    private void applyStamina(Player p, UUID target, String cmd, int percent) {
        if (!p.isOnline()) {
            return;
        }
        Player tp = Bukkit.getPlayer(target);
        Power pw = plugin.getPower();
        StaffTasks sto = plugin.getStaffTasks();
        if (tp == null && sto != null) {
            // offline: in coda, applicata al login (infinita = modalita' della stamina)
            if (!authorize(p, target, "profile", "edit", percent)) {
                back(p, target);
                return;
            }
            boolean inf = cmd.equals("infinite");
            String qv = cmd.equals("reset") ? "reset" : "set";
            String qw = inf ? "stamina_mode" : "stamina";
            String qs = inf ? "infinite" : null;
            long qa = cmd.equals("set") ? percent : cmd.equals("full") ? 100 : 0;
            if (!sto.allows(p, qv, qw, null, target, qa)) {
                back(p, target);
                return;
            }
            String err = sto.applyOrQueue(p, target, qv, qw, qs, qa);
            if (err == null) {
                sto.done(p, qv, qw, qs, target, qa);   // stessa spec della voce in coda ("infinite")
                audit(p, "profile.edit stamina " + cmd + " " + nameOf(target) + " (offline)");
                GuiMsg.send(plugin, p, "&astamina " + cmd + " in attesa del login di " + nameOf(target));
            } else {
                GuiMsg.send(plugin, p, "&c" + err);
            }
            back(p, target);
            return;
        }
        if (tp == null || pw == null) {
            GuiMsg.send(plugin, p, "&cStamina non disponibile (errore interno).");
            back(p, target);
            return;
        }
        if (!authorize(p, target, "profile", "edit", percent)) {
            back(p, target);
            return;
        }
        // task: sotto admin solo se e' un'azione del suo incarico (infinita non e' mai in una task)
        StaffTasks st = plugin.getStaffTasks();
        String tVerb = cmd.equals("reset") ? "reset" : "set";
        String tWhat = cmd.equals("infinite") ? "stamina_mode" : "stamina";
        long tAmount = cmd.equals("set") ? percent : cmd.equals("full") ? 100 : 0;
        if (st != null && !st.allows(p, tVerb, tWhat, null, target, tAmount)) {
            back(p, target);
            return;
        }
        switch (cmd) {
            case "set" -> pw.setPercent(tp, percent);
            case "full" -> pw.refill(tp);
            case "infinite" -> pw.setMode(tp, "infinite");
            default -> pw.setPercent(tp, 0);   // reset: stamina a 0
        }
        if (st != null) {
            st.done(p, tVerb, tWhat, null, target, tAmount);
        }
        audit(p, "profile.edit stamina " + cmd + " " + nameOf(target) + (cmd.equals("set") ? " " + percent : ""));
        GuiMsg.send(plugin, p, "&astamina " + cmd + " eseguito su " + nameOf(target));
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
        back(p, target);
    }

    // ------------------------------------------------------------------
    //  Sanzioni
    // ------------------------------------------------------------------

    private void openHistory(Player p, UUID target, SanctionManager.Kind kind) {
        if (!authorize(p, target, "sanctions", "see", 0)) {
            return;
        }
        plugin.getProfileHistory().open(p, target, kind, 0, () -> back(p, target));
    }

    private void sanctionMenu(Player p, UUID target, SanctionManager.Kind kind, int page) {
        if (!authorize(p, target, "sanctions", "see", 0)) {
            return;
        }
        // mute e ban: solo add/remove/reduce (il reset si fa dalla cronologia); warn: add/remove/reset (reset sempre ultimo)
        List<String> cmds = kind == SanctionManager.Kind.WARN ? List.of("add", "remove", "reset") : List.of("add", "remove", "reduce");
        String label = kind.name().toLowerCase(java.util.Locale.ROOT);   // senza nick (e' gia' nel titolo): mai tagliato
        plugin.getProfileUi().openCommands(p, label, cmds,
                cmd -> Bukkit.getScheduler().runTask(plugin, () -> sanctionPick(p, target, kind, cmd, page)),
                () -> back(p, target), true, () -> Bukkit.getScheduler().runTask(plugin, () -> openHistory(p, target, kind)),
                popupBg(target, page));
    }

    private void sanctionPick(Player p, UUID target, SanctionManager.Kind kind, String cmd, int page) {
        if (!p.isOnline()) {
            return;
        }
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        String verb = cmd.equals("add") ? k : "undo";
        if (!authorize(p, target, "sanctions", verb, 0)) {
            back(p, target);
            return;
        }
        UserProfilePowers ui = plugin.getProfileUi();
        Runnable cancel = () -> back(p, target);
        switch (cmd) {
            case "add" -> askRuleCode(p, target, kind, page);
            case "reduce" -> reduceInfo(p, target, kind, page);
            case "remove", "reset" -> ui.confirm(p, (cmd.equals("remove") ? "Togliere il " + k + " a " : "Azzerare i " + k + " di ")
                    + nameOf(target) + "?", popupBg(target, page), () -> doSanction(p, target, kind, cmd, 0), cancel);
            default -> back(p, target);
        }
    }

    /**
     * ONDATA 5 punto K, flusso "add" con regola: popup piccolo con le sole regole di quella sanzione (click sulla regola), poi
     * "messaggio personalizzato?" SI (incudine) / NO, poi sempre l'ultima conferma -> SanctionManager.applyRule.
     */
    private void askRuleCode(Player p, UUID target, SanctionManager.Kind kind, int page) {
        Rules rules = plugin.getRules();
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        Rules.Type type = Rules.Type.valueOf(kind.name());
        plugin.getProfileUi().ruleFlow(p, k, "player", rules == null ? List.of() : rules.byType(type), popupBg(target, page),
                () -> sanctionMenu(p, target, kind, page), () -> back(p, target),
                rule -> "Dare un " + k + " a " + nameOf(target) + " con la regola " + rule.code() + "?",
                (rule, msg) -> Bukkit.getScheduler().runTask(plugin, () -> doRuleSanction(p, target, kind, rule, msg)));
    }

    // ------------------------------------------------------------------
    //  ONDATA 5 punto L: RIDUCI ban / mute = info, poi incudine col tempo che DEVE ANCORA FARE (H/D/M/S)
    // ------------------------------------------------------------------

    private SanctionManager.Status statusOf(UUID target, SanctionManager.Kind kind) {
        SanctionManager sm = plugin.getSanctions();
        return kind == SanctionManager.Kind.BAN ? sm.ban(target) : sm.mute(target);
    }

    private static String left(long ms) {
        return ms > 10L * 365 * 86_400_000L ? "permanente" : SanctionManager.fmt(ms).trim();
    }

    /** Info (durata totale, gia' scontato, quanto manca) in un popup, poi l'incudine. */
    private void reduceInfo(Player p, UUID target, SanctionManager.Kind kind, int page) {
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        SanctionManager.Status st = statusOf(target, kind);
        if (!st.active()) {
            GuiMsg.send(plugin, p, "&c" + nameOf(target) + " non ha un " + k + " attivo");
            sanctionMenu(p, target, kind, page);
            return;
        }
        long now = System.currentTimeMillis();
        String text = k.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + k.substring(1) + " di " + nameOf(target) + ". Durata totale: "
                + left(st.totalMs()) + ". Gia scontato: " + left(Math.max(0, now - st.startMs())) + ". Manca: " + left(st.endMs() - now) + ".";
        plugin.getProfileUi().confirmOver(p, text, popupBg(target, page), () -> reduceAsk(p, target, kind, page),
                () -> sanctionMenu(p, target, kind, page), null, "avanti", "indietro");
    }

    private void reduceAsk(Player p, UUID target, SanctionManager.Kind kind, int page) {
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        SanctionManager.Status st = statusOf(target, kind);
        if (!st.active()) {
            sanctionMenu(p, target, kind, page);
            return;
        }
        long now = System.currentTimeMillis();
        List<String> info = List.of("&7durata totale: &f" + left(st.totalMs()),
                "&7gia scontato: &f" + left(Math.max(0, now - st.startMs())),
                "&7manca: &f" + left(st.endMs() - now));
        UserProfilePowers ui = plugin.getProfileUi();
        ui.anvilNote("Scrivi quanto tempo deve ancora fare.", "Formato H D M S, per esempio 10H o 2D.", info);
        ui.askText(p, "tempo che deve ancora fare", "RIDUCI " + k.toUpperCase(java.util.Locale.ROOT), "", txt -> {
            if (!p.isOnline()) {
                return;
            }
            reduceApply(p, target, kind, page, txt == null ? "" : txt.trim().toLowerCase(java.util.Locale.ROOT));
        }, () -> sanctionMenu(p, target, kind, page));
    }

    private void reduceApply(Player p, UUID target, SanctionManager.Kind kind, int page, String in) {
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        SanctionManager.Status st = statusOf(target, kind);
        if (!st.active()) {
            sanctionMenu(p, target, kind, page);
            return;
        }
        long remaining = st.endMs() - System.currentTimeMillis();
        long ms = in.isEmpty() ? -1 : in.equals("azzera") ? 0 : Rules.parseDurationMs(in);
        String err = null;
        if (ms == 0) {
            err = "Per ridurre devi solo ridurre. Per togliere il " + k + " usa la sezione TOGLI";
        } else if (ms == -1) {
            err = "Formato non valido. Scrivi il tempo come 10H, 2D, 30M o 45S";
        } else if (ms == -2) {
            err = "Tempo troppo grande. Scrivi un tempo minore di quello che manca";
        } else if (ms >= remaining) {
            err = "Il tempo deve essere minore di quello che manca: " + left(remaining);
        }
        if (err != null) {
            plugin.getProfileUi().confirmOver(p, err, popupBg(target, page), () -> reduceAsk(p, target, kind, page),
                    () -> sanctionMenu(p, target, kind, page), null, "riprova", "indietro");
            return;
        }
        if (!authorize(p, target, "sanctions", "undo", 0)) {
            back(p, target);
            return;
        }
        long cut = remaining - ms;
        SanctionManager sm = plugin.getSanctions();
        if (kind == SanctionManager.Kind.BAN) {
            sm.reduceBan(target, cut, p.getUniqueId());
        } else {
            sm.reduceMute(target, cut, p.getUniqueId());
        }
        audit(p, "sanctions." + k + " reduce " + nameOf(target) + " resta " + (ms / 1000L) + "s");
        GuiMsg.send(plugin, p, "&a" + k + " ridotto: a " + nameOf(target) + " restano " + left(ms));
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
        back(p, target);
    }

    /** Applica la regola scelta, con permessi, audit e messaggio allo staff. */
    private void doRuleSanction(Player p, UUID target, SanctionManager.Kind kind, Rules.Rule rule, String msg) {
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        if (!authorize(p, target, "sanctions", k, 0)) {
            back(p, target);
            return;
        }
        boolean ok = plugin.getSanctions().applyRule(p, target, rule, msg);
        if (ok && plugin.getStaffTasks() != null) {
            // spunta la sanzione se e' nell'incarico (le sanzioni non si bloccano)
            plugin.getStaffTasks().done(p, k, null, rule.code(), target, 0);
        }
        if (ok) {
            audit(p, "sanctions." + k + " add " + nameOf(target) + " regola " + rule.code());
            GuiMsg.send(plugin, p, "&a" + k + " add eseguito su " + nameOf(target) + " (regola " + rule.code() + ")");
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
        } else {
            GuiMsg.send(plugin, p, "&cnessuna sanzione applicata (regola non applicabile o limite warn raggiunto)");
        }
        back(p, target);
    }

    private void doSanction(Player p, UUID target, SanctionManager.Kind kind, String cmd, long minutes) {
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        String verb = cmd.equals("add") ? k : "undo";
        if (!authorize(p, target, "sanctions", verb, 0)) {
            back(p, target);
            return;
        }
        SanctionManager sm = plugin.getSanctions();
        UUID by = p.getUniqueId();
        long ms = minutes * 60_000L;
        switch (kind) {
            case MUTE -> {
                switch (cmd) {
                    case "add" -> sm.addMute(target, ms, by, "profilo staff");
                    case "reduce" -> sm.reduceMute(target, ms, by);
                    case "remove" -> sm.removeMute(target, by);
                    default -> sm.resetMute(target, by);
                }
            }
            case BAN -> {
                switch (cmd) {
                    case "add" -> sm.addBan(target, ms, by, "profilo staff");
                    case "reduce" -> sm.reduceBan(target, ms, by);
                    case "remove" -> sm.removeBan(target, by);
                    default -> sm.resetBan(target, by);
                }
            }
            default -> {
                switch (cmd) {
                    case "add" -> sm.addWarn(target, by, "profilo staff");
                    case "remove" -> sm.removeWarn(target, by);
                    default -> sm.resetWarns(target, by);
                }
            }
        }
        audit(p, "sanctions." + k + " " + cmd + " " + nameOf(target) + (minutes > 0 ? " " + minutes + "m" : ""));
        GuiMsg.send(plugin, p, "&a" + k + " " + cmd + " eseguito su " + nameOf(target));
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
        back(p, target);
    }

    // ------------------------------------------------------------------
    //  Palle e oggetti
    // ------------------------------------------------------------------

    private static String verbOf(String cmd) {
        return switch (cmd) {
            case "give" -> "get";
            case "remove" -> "remove";
            case "reset" -> "reset";
            default -> "edit";   // set, full
        };
    }

    private void itemMenu(Player p, UUID target, PlayerCounters.Item it, int page) {
        PlayerCounters pc = plugin.getCounters();
        // offline: si puo' modificare lo stesso, la modifica si applica al suo prossimo login (StaffTasks.applyOrQueue)
        if (!authorize(p, target, "profile", "see", 0)) {
            return;
        }
        List<String> cmds = new ArrayList<>(pc.commands(it));
        if (cmds.isEmpty()) {
            return;
        }
        if (it == PlayerCounters.Item.POWER_CHARGES && !cmds.contains("setuses")) {
            // pulsante per settare i colpi sparabili con un colpo potenziato; il reset resta sempre ultimo
            int ri = cmds.indexOf("reset");
            cmds.add(ri < 0 ? cmds.size() : ri, "setuses");
        }
        if (cmds.remove("reset")) {
            cmds.add("reset");
        }
        String label = popupLabelOf(it);
        plugin.getProfileUi().openCommands(p, label, cmds,
                cmd -> Bukkit.getScheduler().runTask(plugin, () -> itemPick(p, target, it, cmd, page)),
                () -> back(p, target), false, null, popupBg(target, page));
    }

    /** Etichetta corta per la barra del popup (deve stare in ~60 px). */
    private static String popupLabelOf(PlayerCounters.Item it) {
        return switch (it) {
            case POWER_CHARGES -> "potenziato";
            case POWER_USES -> "usi colpo";
            default -> it.name().toLowerCase(java.util.Locale.ROOT);
        };
    }

    private static String actionWord(String cmd) {
        return switch (cmd) {
            case "give" -> "AGGIUNGI";
            case "remove" -> "RIMUOVI";
            case "set", "setuses" -> "SETTA";
            default -> cmd.toUpperCase(java.util.Locale.ROOT);
        };
    }

    private static String labelOf(PlayerCounters.Item it) {
        return switch (it) {
            case POWER_CHARGES -> "colpo potenziato (sbloccati)";
            case POWER_USES -> "colpo potenziato (utilizzi)";
            default -> it.name().toLowerCase(java.util.Locale.ROOT);
        };
    }

    private void itemPick(Player p, UUID target, PlayerCounters.Item it, String cmd, int page) {
        if (!p.isOnline()) {
            return;
        }
        String verb = verbOf(cmd);
        if (!authorize(p, target, "profile", verb, 0)) {
            back(p, target);
            return;
        }
        UserProfilePowers ui = plugin.getProfileUi();
        PlayerCounters pc = plugin.getCounters();
        Runnable cancel = () -> back(p, target);
        if (cmd.equals("setuses")) {
            // colpi sparabili con un colpo potenziato = POWER_USES
            PlayerCounters.Item ui2 = PlayerCounters.Item.POWER_USES;
            String bar = "SETTA COLPI POT " + pc.value(target, ui2);
            ui.askNumber(p, "set " + labelOf(ui2), bar, 1, Integer.MAX_VALUE,
                    v -> applyItem(p, target, ui2, "set", (int) Math.min(Integer.MAX_VALUE, v)), cancel);
            return;
        }
        switch (cmd) {
            case "give", "remove", "set" -> {
                int max = pc.max(target, it);
                long hi = max == Integer.MAX_VALUE ? Integer.MAX_VALUE : max;
                AdminCommand a = plugin.getAdminCommand();
                if (a != null && !cmd.equals("set")) {
                    long cap = a.capFor(p, "profile", verb);
                    if (cap >= 0) {
                        hi = Math.min(hi, cap);
                    }
                }
                long lo = cmd.equals("set") ? 0 : 1;
                String shortName = popupLabelOf(it).toUpperCase(java.util.Locale.ROOT);
                String bar = actionWord(cmd) + " " + shortName + " " + pc.value(target, it)
                        + (max == Integer.MAX_VALUE ? "" : "/" + max);
                ui.askNumber(p, cmd + " " + labelOf(it), bar, lo, Math.max(lo, hi),
                        v -> applyItem(p, target, it, cmd, (int) Math.min(Integer.MAX_VALUE, v)), cancel);
            }
            case "full", "reset" -> ui.confirm(p, (cmd.equals("full") ? "Portare al massimo " : "Azzerare ") + labelOf(it).toLowerCase(java.util.Locale.ROOT)
                    + " di " + nameOf(target) + "?", popupBg(target, page), () -> applyItem(p, target, it, cmd, 0), cancel);
            default -> back(p, target);
        }
    }

    private void applyItem(Player p, UUID target, PlayerCounters.Item it, String cmd, int n) {
        if (!p.isOnline()) {
            return;
        }
        if (!authorize(p, target, "profile", verbOf(cmd), n)) {
            back(p, target);
            return;
        }
        StaffTasks st = plugin.getStaffTasks();
        long tAmount = st == null ? n : st.itemAmountOf(target, it, cmd, n);
        if (st != null && !st.allowsItem(p, target, it, cmd, n)) {
            back(p, target);
            return;
        }
        String err;
        if (Bukkit.getPlayer(target) == null) {
            // player offline: modifica in coda, applicata al login
            String[] w = StaffTasks.itemWhatOf(it);
            String qv = cmd.equals("give") || cmd.equals("remove") || cmd.equals("reset") ? cmd : "set";
            // anche colpi per potenziato (setuses / power_uses): in coda come gli altri contatori
            String qw = cmd.equals("setuses") ? "power_uses" : w[0];
            err = st == null ? "coda offline non disponibile (errore interno)" : st.applyOrQueue(p, target, qv, qw, w[1], tAmount);
        } else {
            err = plugin.getCounters().apply(target, it, cmd, n, p);
        }
        if (err == null && st != null) {
            st.doneItem(p, target, it, cmd, tAmount);
        }
        if (err != null) {
            GuiMsg.send(plugin, p, "&c" + err);
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
        } else {
            audit(p, "profile." + verbOf(cmd) + " " + cmd + " " + it.name().toLowerCase(java.util.Locale.ROOT) + " " + nameOf(target) + (n > 0 ? " " + n : ""));
            GuiMsg.send(plugin, p, "&a" + cmd + " " + labelOf(it) + " eseguito su " + nameOf(target));
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
        }
        back(p, target);
    }
}
