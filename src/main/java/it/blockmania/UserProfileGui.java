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
    /** Pagine, INVERTITE in 1.98.1: 0 = principale (palle, oggetti, stamina: si apre su questa), 1 = grado VIP, rank speciali e sei bottoni, 2 = (solo senza UNIFIED) i sei bottoni. */
    static final int PAGE_MAIN = 0;
    static final int PAGE_RANKS = 1;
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
    // 2.1.1 (Dennis): barre GRADO e RANK da 3 slot; i 6 tasti sono celle da 2 slot, 3 colonne x 2 righe (riga 4: 39-40 | 41-42 | 43-44, riga 5: 48-49 | 50-51 | 52-53)
    private static final int[] S_U_GRADE = P1_V5 ? new int[]{36, 37, 38} : new int[]{27, 28, 29, 30, 31};
    private static final int[] S_U_RANKS = P1_V5 ? new int[]{45, 46, 47} : new int[]{36, 37, 38, 39, 40};
    private static final int[] S_U_RESET = P1_V5 ? new int[]{39, 40} : new int[]{33};
    private static final int[] S_U_HIST = P1_V5 ? new int[]{41, 42} : new int[]{34};
    private static final int[] S_U_PEXA = P1_V5 ? new int[]{43, 44} : new int[]{35};
    private static final int[] S_U_VIPADD = P1_V5 ? new int[]{48, 49} : new int[]{42};
    private static final int[] S_U_VIPMOD = P1_V5 ? new int[]{50, 51} : new int[]{43};
    private static final int[] S_U_RANKS_BTN = P1_V5 ? new int[]{52, 53} : new int[]{44};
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
    private static final int STA_X = 22;       // bordo sinistro (contorno)
    private static final int STA_W = 148;      // larghezza totale col contorno -> x 22..169 (centro 95,5 = centro del contenuto 14..177)
    private static final int STA_Y = 92;       // bordo alto (contorno)
    private static final int STA_H = 5;        // altezza totale col contorno -> y 92..96 (contorno 1 px + riempimento 3 px)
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
        /** Chi guarda e se e' admin o piu' (shift+destro sulla testa = cambio nick). */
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

    /** Apre la pagina indicata (PAGE_MAIN = pagina 1, PAGE_RANKS = pagina 2). */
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
        if (st.endMs() <= 0 || st.totalMs() <= 0 || st.permanent()) {
            return n;   // permanente / senza scadenza: barra piena fissa
        }
        long left = st.endMs() - System.currentTimeMillis();
        if (left <= 0) {
            return 0;
        }
        double frac = SanctionMath.fraction(st.endMs(), System.currentTimeMillis(), st.totalMs());   // pieno = durata iniziale, riempimento = rimanente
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
        overlay(g, UserPage1Glyphs.grade(sr.vipOf(target)), real);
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
            // cambia solo il titolo (barre, stamina, grado...): reinvio del titolo con lo stesso container id, senza chiudere ne' riaprire
            GuiToast gt = plugin.getGuiToast();
            if (gt != null && gt.retitle(p, h.inventory, title(h.target, s, h.page))) {
                h.sig = sg;
                fill(h, h.target, s);
            } else {
                openHolder(p, build(p, h.target, h.page));
            }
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
        setAll(h, S_DEP, pane("&6deposito", List.of("&7vault sbloccati: &f" + plugin.getVault().allowed(target) + "&8/&f" + plugin.getVault().pages(), "",
                "&eclicca per aprire")), "vault");
        ChiaviBuoni cbi = plugin.getChiaviBuoni();
        setAll(h, S_KEY, pane("&6chiavi", itemsLore(cbi, target, ChiaviBuoni.CHIAVI, online)), "cb:chiavi");
        setAll(h, S_CHK, pane("&6assegni", itemsLore(cbi, target, ChiaviBuoni.ASSEGNI, online)), "cb:assegni");
        setAll(h, S_VOU, pane("&6buoni", itemsLore(cbi, target, ChiaviBuoni.BUONI, online)), "cb:buoni");
    }

    /** Lore dei tasti CHIAVI / ASSEGNI / BUONI: totale posseduto (conto) e istruzione. */
    private static List<String> itemsLore(ChiaviBuoni cb, UUID target, String cat, boolean online) {
        List<String> lore = new ArrayList<>();
        lore.add("&7posseduti: &f" + cb.total(target, cat));
        if (!online) {
            lore.add(OFF_EDIT);
        }
        lore.add("");
        lore.add("&eclicca per aprire");
        return lore;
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
        vl.add("&7grado: &f" + ProfilePopups.gradeName(vip));
        if (vip != null) {
            vl.add(exp > 0 ? "&7scadenza: &f" + DATE.format(Instant.ofEpochMilli(exp)) : "&7durata: &fPermanente");
        }
        setAll(h, S_U_GRADE, pane(vip == null ? "&fPLAYER" : ProfilePopups.gradeColor(vip) + ProfilePopups.gradeName(vip), vl), null);

        List<String> ranks = orderedRanks(sr.ranksOf(target));
        if (ranks.isEmpty()) {
            setAll(h, S_U_RANKS, pane("&7nessun rank speciale", List.of("&7possibili: &fyoutuber, streamer, booster, partner")), null);
        } else {
            // la barra da 3 slot ha fino a 4 pezzi (non sono slot interi): ogni slot mostra l'elenco di tutti i rank con la loro scadenza
            List<String> lines = new ArrayList<>();
            for (String id : ranks) {
                long ex = sr.rankExpiry(target, id);
                // rank speciale senza scadenza (il caso normale): solo il nome, "permanente" non si scrive (si capisce da solo)
                lines.add(rankColor(id) + id.toUpperCase(java.util.Locale.ROOT) + (ex > 0 ? "&7: &fscade il " + DATE.format(Instant.ofEpochMilli(ex)) : ""));
            }
            setAll(h, S_U_RANKS, pane("&7rank speciali: &f" + ranks.size(), lines), null);
        }
        // ONDATA 4 punto 11: in basso torna la STAMINA (le 2 celle neutre scadenza / ultimo accesso sono tolte: la scadenza VIP sta nel grado)
        setAll(h, S_U_STAMINA, staminaItem(target), "stamina");
        List<String> off = online ? List.of() : List.of(OFF_EDIT);
        setAll(h, S_U_RESET, pane("&bresetta", linesWith(List.of("&7scegli: &fplayer o sanzioni"), off, "&eclicca per scegliere")), "b_reset");
        setAll(h, S_U_HIST, pane("&9cronologia", linesWith(List.of("&7scegli: &fmovimenti, sanzioni, acquisti"), off, "&eclicca per scegliere")), "b_hist");
        setAll(h, S_U_PEXA, pane("&dpexa staff", linesWith(List.of("&7gradi: &fstaff, co-founder e founder"), off, "&eclicca per scegliere il grado")), "pexa");
        setAll(h, S_U_VIPADD, pane("&6aggiungi vip", linesWith(List.of("&7rank: &fVIP, MVP, DELUXE, ELITE, ROYAL", "&7durata: &fgiorni o permanente"), off, "&eclicca per aggiungere")), "vip_add");
        setAll(h, S_U_VIPMOD, pane("&6modifica vip", linesWith(List.of("&7azioni: &fcambia rank, giorni, rimuovi"), off, "&eclicca per scegliere")), "vip_mod");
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
        vl.add("&7grado: &f" + ProfilePopups.gradeName(vip));
        if (vip != null) {
            vl.add(exp > 0 ? "&7scadenza: &f" + DATE.format(Instant.ofEpochMilli(exp)) : "&7durata: &fPermanente");
        }
        vl.add("");
        vl.add("&7modifica: &fpagina 3");
        setAll(h, S_VIP, pane(vip == null ? "&fPLAYER" : ProfilePopups.gradeColor(vip) + ProfilePopups.gradeName(vip), vl), null);

        List<String> ranks = sr.ranksOf(target);
        int n = ranks.size();
        int off = rankWindow(target, n);
        for (int i = 0; i < RANKS_VISIBLE; i++) {
            if (off + i < n) {
                String id = ranks.get(off + i);
                long ex = sr.rankExpiry(target, id);
                List<String> card = new ArrayList<>();
                card.add("&7rank speciale: &f" + id.toUpperCase(java.util.Locale.ROOT));
                if (ex > 0) {
                    card.add("&7scade il: &f" + DATE.format(Instant.ofEpochMilli(ex)));   // senza scadenza non si scrive nulla ("permanente" si capisce da solo)
                }
                card.add("&7rank: &f" + (off + i + 1) + "&8/&f" + n);
                setAll(h, S_RANK_CARDS[i], pane(rankColor(id) + id.toUpperCase(java.util.Locale.ROOT), card), null);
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
            case "youtuber", "streamer", "booster", "partner" -> ProfilePopups.specialColor(id);   // toni sobri (colori del pack)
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
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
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
        // ONDATA 4 punto 10: STESSI comandi e STESSA lore dello staffprofile: riga "clicca" in alto, shift+destro sotto
        if (sp || admin) {
            lore.add("");
            if (sp) {
                lore.add("&eclicca per aprire il profilo staff");
            }
            if (admin) {
                lore.add("&f" + KeyIcons.SHIFT_RIGHT + "&e per cambiare nick");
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
            if (st.endMs() <= 0 || st.totalMs() <= 0 || st.permanent()) {
                lore.add("&7durata: &fPERMANENTE");
            } else {
                lore.add("&7mancano: &f" + dur(Math.max(0, st.endMs() - now)));
                lore.add("&7durata: &f" + dur(st.totalMs()) + " &8(iniziale)");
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
        lore.add("&eclic destro per gli utilizzi");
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
        if (SanctionMath.isPermanent(ms)) {
            return "PERMANENTE";
        }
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
        boolean drop = ct == org.bukkit.event.inventory.ClickType.SHIFT_RIGHT;
        // shift+destro solo sulla testa (cambio nick); le eliminazioni stanno nei popup (shift+destro li'); tutto il resto non risponde a shift+destro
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
                if (it == PlayerCounters.Item.POWER_CHARGES) {
                    itemMenu(p, target, PlayerCounters.Item.POWER_USES, page);
                }
                return;
            }
            itemMenu(p, target, it, page);
        } else if (action.equals("vault")) {
            if (!right) {
                plugin.getVaultGui().openForStaff(p, target, () -> back(p, target));
            }
        } else if (action.startsWith("cb:")) {
            if (!right) {
                plugin.getChiaviPopups().open(p, target, action.substring(3), popupBg(target, page), () -> back(p, target));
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
        // i popup del profilo usano velo + popup trasparente + overlay (CmdPopups, ProfilePopups): sfondo = ProfileBg
        Consumer<GuiTitle> bg = popupBg(target, page);
        CmdPopups.Bg pbg = plugin.getCmdPopups().bgOf(bg);
        ProfilePopups pp = plugin.getProfilePopups();
        Runnable reopen = () -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                pageAction(p, target, action, page);   // torna al popup di scelta (reset / cronologia)
            }
        });
        switch (action) {
            case "b_reset" -> pp.reset(p, pbg, nameOf(target), cmd -> resetPick(p, target, cmd, bg, again, reopen), again);
            case "b_hist" -> pp.history(p, pbg, nameOf(target), cmd -> histPick(p, target, cmd, bg, reopen), again);
            case "pexa" -> plugin.getRoleGui().open(p, target, bg, again);
            case "vip_add" -> vipAdd(p, target, bg, again);
            case "vip_mod" -> vipMod(p, target, bg, again);
            case "ranks" -> ranksMenu(p, target, bg, again);
            default -> { }
        }
    }

    /** Conferma col popup "conferma" del sistema nuovo (velo + popup): title nella barra, text nelle righe; no = onNo. */
    private void confirmPopup(Player p, Consumer<GuiTitle> bg, String title, String text, Runnable yes, Runnable no) {
        plugin.getCmdPopups().confirm(p, plugin.getCmdPopups().bgOf(bg), title, text, () -> {
            if (p.isOnline()) {
                yes.run();
            }
        }, () -> {
            if (p.isOnline()) {
                no.run();
            }
        });
    }

    private void resetPick(Player p, UUID target, String cmd, Consumer<GuiTitle> bg, Runnable again, Runnable reopen) {
        if (cmd.equals("reset_player")) {
            if (!authorize(p, target, "profile", "reset", 0)) {
                return;
            }
            confirmPopup(p, bg, "RESET PLAYER", "Resettare il player " + nameOf(target) + "?", () -> {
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
                GuiMsg.send(plugin, p, "&aPlayer " + nameOf(target) + " azzerato (le sanzioni sono rimaste)" + (summary == null || summary.isBlank() ? "." : ": &7" + summary));
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
                again.run();
            }, reopen);
        } else {
            if (!authorize(p, target, "sanctions", "undo", 0)) {
                return;
            }
            confirmPopup(p, bg, "RESET SANZIONI", "Resettare le sanzioni di " + nameOf(target) + "?", () -> {
                if (!authorize(p, target, "sanctions", "undo", 0)) {
                    again.run();
                    return;
                }
                plugin.getSanctions().resetAll(target);
                plugin.getMovements().record(target, MovementLog.Type.STAFF, "Reset delle sanzioni da " + p.getName());
                audit(p, "sanctions.undo resetall " + nameOf(target));
                GuiMsg.send(plugin, p, "&aSanzioni di " + nameOf(target) + " azzerate.");
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
                again.run();
            }, reopen);
        }
    }

    private void histPick(Player p, UUID target, String cmd, Consumer<GuiTitle> bg, Runnable back) {
        switch (cmd) {
            case "hist_moves" -> {
                if (authorize(p, target, "profile", "see", 0)) {
                    plugin.getProfileLists().openMovements(p, target, bg, back);
                }
            }
            case "hist_sanc" -> {
                if (authorize(p, target, "sanctions", "see", 0)) {
                    plugin.getProfileLists().openSanctions(p, target, bg, back);
                }
            }
            default -> {
                if (authorize(p, target, "profile", "see", 0)) {
                    plugin.getProfileLists().openPurchases(p, target, bg, back);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    //  VIP e rank speciali (SpecialRanks: funzionano anche offline)
    // ------------------------------------------------------------------

    private static String durText(long ms) {
        return ms <= 0 ? "permanente" : dur(ms);
    }

    /** AGGIUNGI VIP: lista dei rank (VIP, MVP, DELUXE, ELITE, ROYAL) -> durata (giorni o permanente) -> conferma. */
    private void vipAdd(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again) {
        if (!authorize(p, target, "profile", "edit", 0)) {
            return;
        }
        if (SpecialRanks.of(plugin).vipOf(target) != null) {
            GuiMsg.send(plugin, p, "&c" + nameOf(target) + " è già VIP: per cambiarlo usa MODIFICA VIP.");
            again.run();
            return;
        }
        plugin.getProfilePopups().vipRank(p, plugin.getCmdPopups().bgOf(bg), "AGGIUNGI VIP", "SCEGLI IL RANK", nameOf(target), null,
                grade -> vipAddDuration(p, target, bg, again, grade, new ProfilePopups.Duration(false, 30)), () -> { }, again);
    }

    private void vipAddDuration(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again, String grade, ProfilePopups.Duration start) {
        plugin.getProfilePopups().vipDuration(p, plugin.getCmdPopups().bgOf(bg), "AGGIUNGI VIP", grade, nameOf(target), start,
                d -> grantVip(p, target, bg, again, grade, d), () -> vipAdd(p, target, bg, again));
    }

    private void grantVip(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again, String grade, ProfilePopups.Duration d) {
        long ms = d.millis();
        String rn = ProfilePopups.gradeName(grade);
        confirmPopup(p, bg, "AGGIUNGI VIP", "Dare il rank " + rn + " a " + nameOf(target) + " per " + durText(ms) + "?", () -> {
            SpecialRanks.of(plugin).setVip(target, grade, ms > 0 ? System.currentTimeMillis() + ms : 0);
            done(p, target, "Rank " + rn + " dato (" + durText(ms) + ")", "profile.edit vip add " + grade + " " + nameOf(target) + " " + durText(ms),
                    "Hai assegnato il rank " + rn + " a " + nameOf(target) + " per " + durText(ms) + ".");
            again.run();
        }, () -> vipAddDuration(p, target, bg, again, grade, d));
    }

    /**
     * MODIFICA VIP (2.1.1): si apre DIRETTAMENTE sulla lista dei cinque gradi. Il grado attuale ha il bordo "selezionato" e, cliccato, apre le info (da quando,
     * scadenza, ricompense) con TOGLI VIP; i gradi piu' alti chiedono la conferma dell'upgrade; i piu' bassi sono grigi (si sale soltanto: per scendere si toglie il VIP).
     * La scadenza resta quella di prima. Ogni azione passa da un popup di conferma.
     */
    private void vipMod(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again) {
        if (!authorize(p, target, "profile", "edit", 0)) {
            return;
        }
        SpecialRanks sr = SpecialRanks.of(plugin);
        String cur = sr.vipOf(target);
        if (cur == null) {
            GuiMsg.send(plugin, p, "&c" + nameOf(target) + " non è VIP: per dargli il VIP usa AGGIUNGI VIP.");
            again.run();
            return;
        }
        plugin.getProfilePopups().vipRank(p, plugin.getCmdPopups().bgOf(bg), "MODIFICA VIP", "SCEGLI IL NUOVO RANK", nameOf(target), cur,
                grade -> vipUpgrade(p, target, bg, again, grade),
                () -> vipInfo(p, target, bg, again),
                again);
    }

    /** Conferma e upgrade del grado (mai verso un grado piu' basso: la lista non lo permette e qui si ricontrolla). */
    private void vipUpgrade(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again, String grade) {
        SpecialRanks sr = SpecialRanks.of(plugin);
        String cur = sr.vipOf(target);
        if (cur == null || SpecialRanks.VIP_GRADES.indexOf(grade) <= SpecialRanks.VIP_GRADES.indexOf(cur)) {
            vipMod(p, target, bg, again);   // nel frattempo e' cambiato (o grado non piu' alto): si ricarica la lista
            return;
        }
        confirmPopup(p, bg, "UPGRADE VIP", "Upgrade da " + ProfilePopups.gradeName(cur) + " a " + ProfilePopups.gradeName(grade) + " per " + nameOf(target) + "?", () -> {
            String now = sr.vipOf(target);
            if (now == null || SpecialRanks.VIP_GRADES.indexOf(grade) <= SpecialRanks.VIP_GRADES.indexOf(now)) {
                vipMod(p, target, bg, again);
                return;
            }
            sr.setVip(target, grade, sr.vipExpiry(target));   // la durata resta quella di prima
            done(p, target, "upgrade VIP " + ProfilePopups.gradeName(now) + " -> " + ProfilePopups.gradeName(grade),
                    "profile.edit vip rank " + grade + " " + nameOf(target),
                    "Hai cambiato il rank di " + nameOf(target) + " da " + ProfilePopups.gradeName(now) + " a " + ProfilePopups.gradeName(grade) + ".");
            again.run();
        }, () -> vipMod(p, target, bg, again));
    }

    /** Info del grado attuale: da quando, scadenza, ricompense e TOGLI VIP (con conferma). */
    private void vipInfo(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again) {
        SpecialRanks sr = SpecialRanks.of(plugin);
        String grade = sr.vipOf(target);
        if (grade == null) {
            again.run();
            return;
        }
        plugin.getProfilePopups().vipInfo(p, plugin.getCmdPopups().bgOf(bg), grade, nameOf(target), sr.vipSince(target), sr.vipExpiry(target),
                () -> confirmPopup(p, bg, "TOGLI VIP", "Togliere il rank " + ProfilePopups.gradeName(grade) + " a " + nameOf(target) + "?", () -> {
                    SpecialRanks.of(plugin).setVip(target, null, 0);
                    done(p, target, "VIP tolto", "profile.edit vip remove " + nameOf(target),
                            "Hai tolto il rank " + ProfilePopups.gradeName(grade) + " a " + nameOf(target) + ": ora è un giocatore normale.");
                    again.run();
                }, () -> vipInfo(p, target, bg, again)),
                () -> vipMod(p, target, bg, again));
    }

    /**
     * RANK SPECIALI (YOUTUBER, STREAMER, BOOSTER, PARTNER): un riquadro per rank, colorato se attivo. Un click su un rank non attivo lo ASSEGNA subito
     * (permanente: nessuna durata); su un rank attivo chiede conferma e lo TOGLIE. Nessun tasto speciale.
     */
    private void ranksMenu(Player p, UUID target, Consumer<GuiTitle> bg, Runnable again) {
        if (!authorize(p, target, "profile", "edit", 0)) {
            return;
        }
        SpecialRanks sr = SpecialRanks.of(plugin);
        List<String> owned = sr.ranksOf(target);
        List<ProfilePopups.SpecialState> cells = new ArrayList<>();
        for (String r : UserPage1Glyphs.RANK_ORDER) {
            cells.add(new ProfilePopups.SpecialState(r, owned.contains(r)));
        }
        plugin.getProfilePopups().specialRanks(p, plugin.getCmdPopups().bgOf(bg), nameOf(target), cells, (rank, wasActive) -> {
            if (!authorize(p, target, "profile", "edit", 0)) {
                return;
            }
            String rn = rank.toUpperCase(java.util.Locale.ROOT);
            if (!SpecialRanks.of(plugin).ranksOf(target).contains(rank)) {
                SpecialRanks.of(plugin).add(target, rank, 0);   // permanente: resta finche' lo staff non lo toglie
                done(p, target, "rank " + rn + " dato", "profile.edit rank add " + rank + " " + nameOf(target),
                        "Hai assegnato il rank " + rn + " a " + nameOf(target) + " (resta finché non lo togli tu).");
                ranksMenu(p, target, bg, again);
                return;
            }
            confirmPopup(p, bg, "RANK SPECIALI", "Togliere il rank " + rn + " a " + nameOf(target) + "?", () -> {
                SpecialRanks.of(plugin).remove(target, rank);
                done(p, target, "rank " + rn + " tolto", "profile.edit rank remove " + rank + " " + nameOf(target),
                        "Hai tolto il rank " + rn + " a " + nameOf(target) + ".");
                ranksMenu(p, target, bg, again);
            }, () -> ranksMenu(p, target, bg, again));
        }, again);
    }

    /** Messaggio, audit e cronologia movimenti del player per una modifica a VIP / rank. */
    private void done(Player p, UUID target, String what, String auditText) {
        done(p, target, what, auditText, what + " a " + nameOf(target));
    }

    /** Come sopra, ma con la frase esatta per chi ha fatto l'azione (es. "Hai assegnato il rank YouTuber a X."). */
    private void done(Player p, UUID target, String what, String auditText, String message) {
        audit(p, auditText);
        plugin.getMovements().record(target, MovementLog.Type.STAFF, what + " da " + p.getName());
        GuiMsg.send(plugin, p, "&a" + message);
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
        return new ProfileBg(this, target, page);
    }

    /**
     * Sfondo dei popup del profilo: scena della pagina a colori pieni + titolo (come prima). In piu' porta con se' target e pagina:
     * i popup comandi (CmdPopups.bgOf) lo riconoscono e al posto della scena scurita usano scena + velo (veiledBackground).
     */
    static final class ProfileBg implements java.util.function.Consumer<GuiTitle> {
        final UserProfileGui gui;
        final UUID target;
        final int page;

        ProfileBg(UserProfileGui gui, UUID target, int page) {
            this.gui = gui;
            this.target = target;
            this.page = page;
        }

        @Override
        public void accept(GuiTitle g) {
            gui.drawDimmedBackground(g, target, page);
        }
    }

    private void staminaMenu(Player p, UUID target, int page) {
        if (!authorize(p, target, "profile", "edit", 0)) {
            return;
        }
        // anche offline tutti i comandi (in coda, applicati al login); etichetta senza nick: il nick e' gia' nel titolo
        List<String> cmds = List.of("set", "full", "infinite", "reset");
        plugin.getProfileUi().openPowerCommands(p, "stamina", "", cmds,
                cmd -> Bukkit.getScheduler().runTask(plugin, () -> staminaPick(p, target, cmd, page)),
                () -> back(p, target), popupBg(target, page));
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
            GuiMsg.send(plugin, p, "&cNon posso cambiare la stamina adesso: il servizio non risponde. Avvisa un admin.");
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

    /** Popup BAN / MUTE / WARN (CmdPopups.sanctions): AGGIUNGI -> scelta regola, RIMUOVI, RIDUCI (solo ban e mute); la "i" = cronologia. */
    private void sanctionMenu(Player p, UUID target, SanctionManager.Kind kind, int page) {
        if (!authorize(p, target, "sanctions", "see", 0)) {
            return;
        }
        CmdPopups.SanctView v = new CmdPopups.SanctView();
        v.kind = kind.name();
        v.bg = plugin.getCmdPopups().bgOf(popupBg(target, page));
        v.status = () -> {
            if (kind == SanctionManager.Kind.WARN) {
                return "";
            }
            SanctionManager.Status st = statusOf(target, kind);
            return st.active() ? "ATTIVO " + CmdPopups.leftText(st.endMs() - System.currentTimeMillis()) : "NESSUN " + kind.name() + " ATTIVO";
        };
        v.remainingMs = () -> {
            if (kind == SanctionManager.Kind.WARN) {
                return 0L;
            }
            SanctionManager.Status st = statusOf(target, kind);
            return st.active() ? Math.max(1L, st.endMs() - System.currentTimeMillis()) : 0L;
        };
        v.warns = () -> plugin.getSanctions().warns(target);
        v.add = () -> sanctionPick(p, target, kind, "add", page);
        v.remove = () -> sanctionPick(p, target, kind, "remove", page);
        if (kind == SanctionManager.Kind.WARN) {
            // ogni warn (1..4) mostra chi l'ha dato, quando, motivo e nota staff; RIMUOVI toglie proprio quello scelto
            v.warnInfo = i -> {
                List<SanctionManager.Entry> l = plugin.getSanctions().activeWarns(target);
                return i >= 0 && i < l.size() ? SanctionManager.warnLore(l.get(i)) : null;
            };
            v.removeWarn = i -> {
                List<SanctionManager.Entry> l = plugin.getSanctions().activeWarns(target);
                long id = i >= 0 && i < l.size() ? l.get(i).id() : 0L;
                if (!p.isOnline()) {
                    return;
                }
                if (!authorize(p, target, "sanctions", "undo", 0)) {
                    back(p, target);
                    return;
                }
                doSanction(p, target, kind, "remove", 0, id);
            };
        }
        v.reduce = cut -> reduceBy(p, target, kind, page, cut);
        v.history = () -> Bukkit.getScheduler().runTask(plugin, () -> openHistory(p, target, kind));
        v.back = () -> back(p, target);
        plugin.getCmdPopups().sanctions(p, v);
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
        if (cmd.equals("add")) {
            askRuleCode(p, target, kind, page);
        } else {
            doSanction(p, target, kind, cmd, 0);   // RIMUOVI: la conferma e' gia' il tasto CONFERMA del popup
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
    //  RIDUCI ban / mute dal popup (gui-popup-comandi): MINUTI / ORE / GIORNI e quanto togliere
    // ------------------------------------------------------------------

    private SanctionManager.Status statusOf(UUID target, SanctionManager.Kind kind) {
        SanctionManager sm = plugin.getSanctions();
        return kind == SanctionManager.Kind.BAN ? sm.ban(target) : sm.mute(target);
    }

    private static String left(long ms) {
        return SanctionMath.isPermanent(ms) ? "PERMANENTE" : SanctionManager.fmt(ms).trim();
    }

    /** RIDUCI dal popup: toglie cutMs alla sanzione attiva (deve restarne almeno un po'). */
    private void reduceBy(Player p, UUID target, SanctionManager.Kind kind, int page, long cut) {
        if (!p.isOnline()) {
            return;
        }
        String k = kind.name().toLowerCase(java.util.Locale.ROOT);
        SanctionManager.Status st = statusOf(target, kind);
        long remaining = st.endMs() - System.currentTimeMillis();
        if (!st.active() || cut <= 0) {
            GuiMsg.send(plugin, p, "&cNon c'è nessuna sanzione attiva da ridurre per questo player.");
            sanctionMenu(p, target, kind, page);
            return;
        }
        if (!authorize(p, target, "sanctions", "undo", 0)) {
            back(p, target);
            return;
        }
        SanctionManager sm = plugin.getSanctions();
        SanctionManager.ReduceResult rr = kind == SanctionManager.Kind.BAN
                ? sm.reduceBan(target, cut, p.getUniqueId()) : sm.reduceMute(target, cut, p.getUniqueId());
        if (rr == SanctionManager.ReduceResult.REVOKED) {
            audit(p, "sanctions." + k + " reduce " + nameOf(target) + " di " + (cut / 1000L) + "s: revocato (rimanevano " + (remaining / 1000L) + "s)");
            GuiMsg.send(plugin, p, "&e" + k + " revocato: la riduzione (" + left(cut) + ") supera il tempo rimasto (" + left(remaining) + ") a " + nameOf(target));
        } else {
            audit(p, "sanctions." + k + " reduce " + nameOf(target) + " di " + (cut / 1000L) + "s, resta " + ((remaining - cut) / 1000L) + "s");
            GuiMsg.send(plugin, p, "&a" + k + " ridotto: a " + nameOf(target) + " restano " + left(remaining - cut) + " (durata iniziale " + left(st.totalMs()) + ")");
        }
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
            GuiMsg.send(plugin, p, "&cNon ho dato nessuna sanzione: la regola non si può applicare oppure il player ha già raggiunto il limite di warn.");
        }
        back(p, target);
    }

    private void doSanction(Player p, UUID target, SanctionManager.Kind kind, String cmd, long minutes) {
        doSanction(p, target, kind, cmd, minutes, 0L);
    }

    /** warnEntryId = id della voce ADD del warn da togliere (solo RIMUOVI warn; 0 = l'ultimo). */
    private void doSanction(Player p, UUID target, SanctionManager.Kind kind, String cmd, long minutes, long warnEntryId) {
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
                    case "remove" -> sm.removeWarn(target, by, warnEntryId);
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
        // colpo potenziato: i comandi stanno nel popup nuovo (give/remove/set/full/reset); gli utilizzi (POWER_USES: set/reset)
        // si aprono con il click DESTRO sull'oggetto, nel popup ridotto nuovo (niente piu' popup vecchio userprofile-15/16)
        if (cmds.remove("reset")) {
            cmds.add("reset");
        }
        String label = popupLabelOf(it);
        PlayerCounters pc0 = plugin.getCounters();
        int max0 = pc0.max(target, it);
        plugin.getProfileUi().openPowerCommands(p, label, "ORA " + pc0.value(target, it) + (max0 == Integer.MAX_VALUE ? "" : "/" + max0), cmds,
                cmd -> Bukkit.getScheduler().runTask(plugin, () -> itemPick(p, target, it, cmd, page)),
                () -> back(p, target), popupBg(target, page));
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
                    v -> applyItem(p, target, ui2, "set", v), cancel);
            return;
        }
        switch (cmd) {
            case "give", "remove", "set", "slots" -> {
                int max = pc.max(target, it);
                long hi = Long.MAX_VALUE;   // DAI / RIMUOVI / IMPOSTA: nessun tetto (nemmeno la capienza); resta solo il tetto per ruolo, se configurato
                AdminCommand a = plugin.getAdminCommand();
                if (a != null && !cmd.equals("set")) {
                    long cap = a.capFor(p, "profile", verb);
                    if (cap >= 0) {
                        hi = Math.min(hi, cap);
                    }
                }
                long lo = cmd.equals("set") ? 0 : 1;
                if (cmd.equals("slots")) {
                    max = Integer.MAX_VALUE;   // i SLOT si scelgono da 1 in su, il numero attuale e' nel testo
                }
                String shortName = popupLabelOf(it).toUpperCase(java.util.Locale.ROOT);
                String bar = cmd.equals("slots") ? "SLOT " + shortName + " " + pc.max(target, it)
                        : actionWord(cmd) + " " + shortName + " " + pc.value(target, it) + (max == Integer.MAX_VALUE ? "" : "/" + max);
                ui.askNumber(p, cmd + " " + labelOf(it), bar, lo, Math.max(lo, hi),
                        v -> applyItem(p, target, it, cmd, v), cancel);
            }
            case "full", "reset" -> ui.confirm(p, (cmd.equals("full") ? "Portare al massimo " : "Azzerare ") + popupLabelOf(it).toLowerCase(java.util.Locale.ROOT)
                    + " di " + nameOf(target) + "?", popupBg(target, page), () -> applyItem(p, target, it, cmd, 0), cancel);
            default -> back(p, target);
        }
    }

    /** Nome leggibile dell'oggetto per i messaggi (es. ExplosionBall, colpi potenziati sbloccati). */
    private static String itemShown(PlayerCounters.Item it) {
        return switch (it) {
            case DOUBLEBALL -> "DoubleBall";
            case GHOSTBALL -> "GhostBall";
            case STANDARDBALL -> "StandardBall";
            case EXPLOSIONBALL -> "ExplosionBall";
            case BLOCKSHELL -> "BlockShell";
            case BLOCKCOIN -> "BlockCoin";
            case COIN -> "Coin";
            case POWER_CHARGES -> "colpi potenziati sbloccati";
            case POWER_USES -> "utilizzi per ogni colpo potenziato";
        };
    }

    private static String num(long v) {
        return String.format(java.util.Locale.ITALY, "%,d", v);
    }

    /**
     * Messaggio preciso per chi ha usato il profilo: quantita', oggetto e giocatore. Se la quantita' ottenuta e' diversa da
     * quella chiesta (capienza dei colpi potenziati, o meno oggetti di quelli da togliere) lo dice e spiega perche'.
     */
    static String itemDoneText(String cmd, PlayerCounters.Item it, String who, long n, boolean wasOnline, long before, long after, int max) {
        String what = itemShown(it);
        if (!wasOnline) {
            String act = switch (cmd) {
                case "give" -> "dare " + num(n) + " " + what + " a " + who;
                case "remove" -> "togliere " + num(n) + " " + what + " a " + who;
                case "set" -> "impostare " + what + " di " + who + " a " + num(n);
                case "full" -> "portare " + what + " di " + who + " al massimo";
                default -> "azzerare " + what + " di " + who;
            };
            return "Il giocatore " + who + " è offline: ho messo in coda l'operazione (" + act + "), partirà appena rientra nel gioco.";
        }
        long diff = Math.abs(after - before);
        switch (cmd) {
            case "give":
                if (diff >= n) {
                    return "Hai dato " + num(n) + " " + what + " a " + who + ". Ora ne ha " + num(after) + ".";
                }
                return "Hai dato solo " + num(diff) + " " + what + " a " + who + " su " + num(n) + " richiesti: "
                        + (max != Integer.MAX_VALUE
                        ? "il massimo possibile è " + num(max) + " e ne ha già " + num(before) + ", quindi ne entrano solo " + num(diff) + "."
                        : "non ce ne stanno altri.") + " Ora ne ha " + num(after) + ".";
            case "remove":
                if (diff >= n) {
                    return "Hai tolto " + num(n) + " " + what + " a " + who + ". Ora ne ha " + num(after) + ".";
                }
                return "Hai tolto solo " + num(diff) + " " + what + " a " + who + " su " + num(n) + " richiesti, perché ne aveva solo "
                        + num(before) + ". Ora ne ha " + num(after) + ".";
            case "set":
                return "Hai impostato " + what + " di " + who + " a " + num(after) + " (prima erano " + num(before) + ").";
            case "full":
                return "Hai portato " + what + " di " + who + " al massimo: ora sono " + num(after) + ".";
            default:
                return "Hai azzerato " + what + " di " + who + " (prima erano " + num(before) + ").";
        }
    }

    private void applyItem(Player p, UUID target, PlayerCounters.Item it, String cmd, long n) {
        if (!p.isOnline()) {
            return;
        }
        if (!authorize(p, target, "profile", verbOf(cmd), n)) {
            back(p, target);
            return;
        }
        if (cmd.equals("slots")) {
            // SLOT massimi dei colpi potenziati: solo con il giocatore online (e' un limite, non un contatore in coda)
            String e = Bukkit.getPlayer(target) == null ? "Il giocatore e' offline: gli slot si cambiano solo quando e' online." : plugin.getCounters().apply(target, it, cmd, n, p);
            if (e != null) {
                GuiMsg.send(plugin, p, "&c" + e);
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
            } else {
                audit(p, "profile.set slots " + it.name().toLowerCase(java.util.Locale.ROOT) + " " + nameOf(target) + " " + n);
                String nt = plugin.getCounters().takeNote();
                GuiMsg.send(plugin, p, "&a" + (nt == null ? "Slot impostati a " + n + " per " + nameOf(target) : nt));
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
            }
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
        boolean wasOnline = Bukkit.getPlayer(target) != null;
        long before = wasOnline ? plugin.getCounters().value(target, it) : 0L;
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
            long after = wasOnline ? plugin.getCounters().value(target, it) : before;
            int maxNow = plugin.getCounters().max(target, it);
            String nt = plugin.getCounters().takeNote();
            GuiMsg.send(plugin, p, "&a" + itemDoneText(cmd, it, nameOf(target), n, wasOnline, before, after, maxNow));
            if (nt != null) {
                GuiMsg.send(plugin, p, "&e" + nt);
            }
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
        }
        back(p, target);
    }
}
