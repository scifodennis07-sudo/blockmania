package it.blockmania;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * GUI del profilo staff (/adminmania staffprofile <nome>, oppure click destro sulla testa dello userprofile di uno staffer).
 * Due pagine (frecce in alto come UserProfileGui, numero pagina 1/2 e 2/2). Pagina 1: scena disegnata nel titolo (immagine staffprofile del pack, testa 2D, tre barre di stelle con il valore
 * nel box VAL) e sotto gli slot invisibili con nome e lore. Orologio = info (lore), carta = carriera (popup lista),
 * mute / warn / ban / blacklist / ticket / assistenze vocali = conteggi (lore) e popup lista con le singole azioni.
 * Pagina 2: stessa parte alta, barra del grado staff (glifo colorato del ruolo), pezzetti dei ruoli aggiuntivi
 * (dev, texture, builder) e pannello azioni: depex, warn, aggiungi/modifica ruolo, sospendi, tutor, promuovi/degrada.
 * Warn/depex/sospendi usano le regole staff (/adminmania staffrules) e StaffDiscipline; click destro = elenco con reset.
 * Schema copiato da UserProfileGui (titolo con avanzamento dichiarato/reale, holder, azioni, refresh) e da ProfileLists (popup).
 * <p>
 * Misure: pixel dell'immagine staffprofile (256x256); nel titolo si sottrae IMG come in UserProfileGui.
 */
public final class StaffProfileGui implements Listener {

    // ---------- pack ----------
    private static final int IMG = -22;
    private static final String FONT = "minecraft:staffprofile";
    private static final String IMAGE = "";
    private static final int SIZE = 54;
    private static final int IMG_ADV = 179;    // avanzamento dichiarato nel titolo normale
    private static final int IMG_REAL = 186;   // avanzamento reale (sfondo dei popup): le x vanno spostate di 7

    /** Pixel 1x1 (+ spazio negativo) e 2x2 dei font tk<y> (come UserProfileGui / Tickets.drawFace). */
    private static final String PX1 = "";

    // testa: interno 34x34 a (15,51) = slot 9,10,18,19 -> item Heads.head2d big nello slot 9 (vedi setHead)

    // barre stelle: tacca interna (x0 della prima, passo, larghezza, y, numero), altezza 4
    private static final int BAR_STEP = 4;
    private static final int BAR_W = 3;
    private static final int BAR_H = 4;
    private static final int BAR30_X = 76;
    private static final int BAR30_Y = 57;
    private static final int BAR30_N = 4;
    private static final int BAR7_X = 137;
    private static final int BAR7_Y = 57;
    private static final int BAR7_N = 4;
    private static final int BARALL_X = 77;
    private static final int BARALL_Y = 75;
    private static final int BARALL_N = 19;
    private static final int C_STAR = 0xFFD83A;

    // box VAL: x del bordo sinistro dell'interno (18 px di larghezza) e y della prima riga del numero (sotto la scritta VAL)
    private static final int VAL_W = 18;
    private static final int VAL30_X = 97;
    private static final int VAL30_Y = 60;
    private static final int VAL7_X = 158;
    private static final int VAL7_Y = 60;
    private static final int VALALL_X = 158;
    private static final int VALALL_Y = 77;
    private static final int C_NUM = 0xFFFFFF;
    private static final int C_NUM_SHADOW = 0x2B2B2B;

    // mini font 3x5 per i numeri dei box VAL (cifre 3 px, punto e trattino, 1 px di spazio tra i caratteri)
    private static final String[][] MINI = {
            {"111", "101", "101", "101", "111"},   // 0
            {"010", "110", "010", "010", "111"},   // 1
            {"111", "001", "111", "100", "111"},   // 2
            {"111", "001", "111", "001", "111"},   // 3
            {"101", "101", "111", "001", "001"},   // 4
            {"111", "100", "111", "001", "111"},   // 5
            {"111", "100", "111", "101", "111"},   // 6
            {"111", "001", "001", "001", "001"},   // 7
            {"111", "101", "111", "101", "111"},   // 8
            {"111", "101", "111", "001", "111"}    // 9
    };
    private static final String[] MINI_DOT = {"0", "0", "0", "0", "1"};
    private static final String[] MINI_DASH = {"000", "000", "111", "000", "000"};

    // slot (rawSlot): griglia 9x6, container = immagine - (7,15)
    private static final int[] S_CLOSE = {0, 1};
    private static final int[] S_PREV = {2};
    private static final int[] S_NEXT = {6};
    private static final int[] S_INFO = {7, 8};
    private static final int[] S_HEAD = {9, 10, 18, 19};
    private static final int[] S_STAR30 = {11, 12, 13, 14};
    private static final int[] S_STAR7 = {15, 16, 17};
    private static final int[] S_STARALL = {20, 21, 22, 23, 24, 25, 26};
    private static final int[] S_CLOCK = {36};
    private static final int[] S_CAREER = {37};
    private static final int[] S_TICKET = {38};
    private static final int[] S_VOICE = {39};
    private static final int[] S_MUTE = {41};
    private static final int[] S_WARN = {42};
    private static final int[] S_BAN = {43};
    private static final int[] S_BLACKLIST = {44};

    // pagina 2: barra ruolo (riga 3, colonne 0..5), pezzetti ruoli aggiuntivi (riga 4, colonne 0..5), pannello icone 3x2
    private static final int PAGES = 3;
    /** Pagine (indice), INVERTITE in 1.98.1: 0 = statistiche (stelle, info, carriera, conteggi; si apre su questa), 1 = grado/pex/warn. */
    static final int PG_STATS = 0;
    static final int PG_ROLE = 1;
    /** Terza pagina (ONDATA 4 punto 5): INFO TURNI, e' un'altra GUI (InfoTurniGui.openFromProfile). */
    private static final int PG_INFO = 2;
    // sesta riga (pagina grado): 4 tacche warn separate, stato staff, (lo slot 49 e' libero: il profilo utente si apre con la testa grande)
    private static final int[] S_WARNBAR = {45, 46, 47, 48};
    private static final int[] S_STATUS = {50, 51, 52, 53};
    /** Tacche warn e stato disegnati nel titolo (glifi di Davide): gli slot sono invisibili, solo tooltip. */
    private static final boolean WARN_GLYPHS = true;
    private static final long DAY_MS = 24L * 3600_000L;
    private static final int[] S_ROLE = {27, 28, 29, 30, 31, 32};
    private static final int[] S_SUB = {36, 37, 38, 39, 40, 41};
    private static final int[] S_DEPEX = {33};
    private static final int[] S_DWARN = {34};
    private static final int[] S_SPECIAL = {35};
    private static final int[] S_SUSPEND = {42};
    private static final int[] S_TUTOR = {43};
    private static final int[] S_PROMOTE = {44};
    /** Ordine dei pezzetti dei ruoli aggiuntivi (come i glifi di StaffPage2Glyphs). */
    private static final List<String> SUB_ORDER = List.of("dev", "t_maker", "builder");

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ROME);

    // ---------- dati ----------

    /** Fotografia dei dati mostrati (letta dal thread principale). */
    private record Data(StaffStats.Info info, StaffStats.Ratings ratings, Map<StaffStats.Cat, StaffStats.Count> counts, int[] careerKinds) {
    }

    public static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private final UUID target;
        private final int page;
        private String sig = "";
        private boolean board;   // aperto dalla staffboard: la X e' "indietro"
        private boolean admin;   // chi guarda e' admin o piu': shift+destro sulla testa = cambio nick
        private final Map<Integer, String> actions = new HashMap<>();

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
    private BukkitTask task;

    public StaffProfileGui(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  Avvio / stop
    // ------------------------------------------------------------------

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                Inventory top = p.getOpenInventory().getTopInventory();
                if (top.getHolder() instanceof Holder h) {
                    update(p, h);
                }
            }
        }, 40L, 40L);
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

    /** Apre il profilo staff di target allo staffer (target deve essere staff, anche se offline). */
    public void open(Player staff, UUID target) {
        open(staff, target, 0);
    }

    /** "Indietro" della X quando lo staffprofile e' aperto dalla STAFFBOARD. Tolto alla chiusura vera e al quit. */
    private final Map<UUID, Runnable> boardBack = new HashMap<>();

    /**
     * Ingresso "nuovo" (comando, STAFFBOARD): back = cosa fa la X ("indietro"); null = la X chiude. Le aperture interne
     * (cambio pagina, ritorno dai popup) usano open(staff, target[, page]) e il "back" resta.
     */
    public void open(Player staff, UUID target, int page, Runnable back) {
        if (back == null) {
            boardBack.remove(staff.getUniqueId());
        } else {
            boardBack.put(staff.getUniqueId(), back);
        }
        open(staff, target, page);
    }

    /** Come sopra, sulla pagina indicata (PG_STATS = pagina 1, PG_ROLE = pagina 2). */
    public void open(Player staff, UUID target, int page) {
        AdminCommand a = plugin.getAdminCommand();
        // sospeso = niente permessi staff, anche se OP (AdminCommand.level e' gia' 0)
        if (StaffDiscipline.suspendedStaff(plugin, staff) || (a == null ? !staff.isOp() : (a.level(staff) <= 0 && !staff.isOp()))) {
            GuiMsg.send(plugin, staff, "&cNon puoi aprire questo profilo: è riservato allo staff.");
            return;
        }
        if (!authorize(staff, target)) {
            return;
        }
        if (!everStaff(target)) {
            GuiMsg.send(plugin, staff, "&c" + nameOf(target) + " non è mai stato staffer: non ha un profilo staff da aprire.");
            return;
        }
        if (page >= PG_INFO) {
            // pagina 3/3: INFO TURNI (ore di turno e pausa, archivio); la X e la freccia indietro tornano alla pagina 2/3 (grado)
            InfoTurniGui info = plugin.getInfoTurniGui();
            if (info != null) {
                info.openFromProfile(staff, target, () -> open(staff, target, PG_ROLE));
                return;
            }
            page = PG_ROLE;
        }
        Heads.whenReady(target, () -> refresh(target));
        Holder h = build(staff, target, Math.max(0, Math.min(PAGES - 1, page)), boardBack.containsKey(staff.getUniqueId()));
        staff.openInventory(h.inventory);
    }

    /**
     * Sfondo dello staffprofile per i popup (da scurire come UserProfileGui.drawDimmedBackground), pagina statistiche:
     * immagine, testa e barre con avanzamento reale 186. Non scurisce.
     */
    public void drawDimmedBackground(GuiTitle g, UUID target) {
        drawDimmedBackground(g, target, PG_STATS);
    }

    /**
     * Come sopra, per la pagina indicata (PG_STATS = statistiche, PG_ROLE = grado/pex), con il titolo "STAFF nome" nella barra in alto
     * (lo scurisce il popup insieme al resto: i popup non scrivono un loro titolo).
     */
    public void drawDimmedBackground(GuiTitle g, UUID target, int page) {
        scene(g, target, data(target), Math.max(PG_STATS, Math.min(PG_ROLE, page)), true);
        UserProfilePowers.topTitleDim(plugin, g, "staff " + UserProfilePowers.nameOf(target));
        UserProfilePowers.invVariant(g, STAFF_INV);
    }

    /** Variante di inv_full per lo sfondo staffprofile (pagine 1 e 2, INV_FULL.md). */
    private static final char STAFF_INV = UserProfilePowers.INV_STAFF;

    /** Aggiorna le GUI aperte su questo target (es. faccia caricata). */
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
    //  Permessi
    // ------------------------------------------------------------------

    private boolean authorize(Player p, UUID target) {
        AdminCommand a = plugin.getAdminCommand();
        if (StaffDiscipline.suspendedStaff(plugin, p)) {
            return false;
        }
        if (a == null) {
            return p.isOp();
        }
        return a.authorize(p, "profile", "see", target, 0);
    }

    /** Vero se il player e' o e' mai stato staff (anche depexato): solo lui ha lo staffprofile. */
    private boolean everStaff(UUID id) {
        StaffDiscipline disc = plugin.getStaffDiscipline();
        return disc != null ? disc.everStaff(id) : isStaff(id);
    }

    /** Admin o piu' (OP incluso): puo' cambiare il nick. */
    private boolean isAdminPlus(Player p) {
        return p != null && !StaffDiscipline.suspendedStaff(plugin, p) && (p.isOp() || p.hasPermission("blockmania.role.admin"));
    }

    /** Vero se il player ha un grado staff (ruolo salvato, ruolo speciale, OP o permesso di ruolo). */
    private boolean isStaff(UUID id) {
        StaffRoles roles = plugin.getStaffRoles();
        if (roles != null && (roles.roleOf(id) != null || !roles.specialsOf(id).isEmpty())) {
            return true;
        }
        Player online = Bukkit.getPlayer(id);
        if (online == null) {
            return Bukkit.getOfflinePlayer(id).isOp();
        }
        if (online.isOp()) {
            return true;
        }
        ConfigurationSection cfg = plugin.getConfig().getConfigurationSection("adminmania.roles");
        if (cfg == null) {
            return false;
        }
        for (String r : cfg.getKeys(false)) {
            if (online.hasPermission("blockmania.role." + r)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    //  Dati
    // ------------------------------------------------------------------

    private Data data(UUID target) {
        StaffStats st = plugin.getStaffStats();
        Map<StaffStats.Cat, StaffStats.Count> counts = new EnumMap<>(StaffStats.Cat.class);
        int[] kinds = new int[4];   // PEX, CAMBIO, DEPEX, REPEX
        if (st == null) {
            for (StaffStats.Cat c : StaffStats.Cat.values()) {
                counts.put(c, new StaffStats.Count(0, 0, 0));
            }
            return new Data(new StaffStats.Info(0, -1, 0, ""), new StaffStats.Ratings(-1, 0, -1, 0, -1, 0), counts, kinds);
        }
        for (StaffStats.Cat c : StaffStats.Cat.values()) {
            counts.put(c, st.count(target, c));
        }
        for (StaffStats.CareerEntry e : st.career(target)) {
            int i = kindIndex(e.kind());
            if (i >= 0) {
                kinds[i]++;
            }
        }
        return new Data(st.info(target), st.ratings(target), counts, kinds);
    }

    private static int kindIndex(String kind) {
        if (kind == null) {
            return -1;
        }
        return switch (kind) {
            case "PEX" -> 0;
            case "CAMBIO" -> 1;
            case "DEPEX" -> 2;
            case "REPEX" -> 3;
            default -> -1;
        };
    }

    /** Tacche piene di una barra: proporzionali a media/5, almeno una se c'e' una media. */
    private static int fill(double avg, int n) {
        if (avg <= 0) {
            return 0;
        }
        int k = (int) Math.round(Math.min(5.0, avg) / 5.0 * n);
        return Math.max(1, Math.min(n, k));
    }

    /** Testo del box VAL: media con un decimale, "-" se nessuna valutazione. */
    private static String valText(double avg) {
        return avg < 0 ? "-" : String.format(Locale.ROOT, "%.1f", avg);
    }

    private String sig(UUID target, Data d, int page) {
        StaffStats.Ratings r = d.ratings();
        String base = fill(r.avg30(), BAR30_N) + "/" + fill(r.avg7(), BAR7_N) + "/" + fill(r.avgAll(), BARALL_N)
                + "/" + valText(r.avg30()) + "/" + valText(r.avg7()) + "/" + valText(r.avgAll());
        // sesta riga (entrambe le pagine): tacche warn e stato nel titolo
        StaffDiscipline disc = plugin.getStaffDiscipline();
        base += "/w" + (disc == null ? 0 : disc.warnCount(target)) + "/" + (disc == null ? "" : disc.statusOf(target) + disc.repexCount(target));
        if (page == PG_ROLE) {
            // pagina grado: nel titolo ci sono anche la barra del grado e i pezzetti dei ruoli aggiuntivi
            base += "/r" + roleIndex(target) + "/" + String.join(",", subsOf(target));
        }
        return base;
    }

    /** Ruoli aggiuntivi del target nell'ordine dei pezzetti (dev, t_maker, builder). */
    private List<String> subsOf(UUID target) {
        List<String> out = new ArrayList<>();
        StaffRoles roles = plugin.getStaffRoles();
        if (roles == null) {
            return out;
        }
        java.util.Set<String> sp = roles.specialsOf(target);
        for (String id : SUB_ORDER) {
            if (sp.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    /** Indice in StaffRoles.ORDER del glifo della barra: grado della scala, altrimenti il primo ruolo speciale; -1 = nessuno. */
    private int roleIndex(UUID target) {
        StaffRoles roles = plugin.getStaffRoles();
        String r = roles == null ? null : roles.roleOf(target);
        if (r != null) {
            return StaffRoles.barIndex(r);
        }
        List<String> subs = subsOf(target);
        return subs.isEmpty() ? -1 : StaffRoles.barIndex(subs.get(0));
    }

    // ------------------------------------------------------------------
    //  Titolo (disegno)
    // ------------------------------------------------------------------

    /** Font unico per i pixel (pxall): un carattere per riga y, 1x1 (U+F000+y) e 2x2 (U+F200+y), ognuno seguito dallo spazio -1. */
    private static final Key PXF = Key.key("minecraft", "pxall");

    private static String px1(int y, int n) {
        return pxRun((char) (0xF000 + y), n);
    }

    private static String px2(int y, int n) {
        return pxRun((char) (0xF200 + y), n);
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

    /** Tacche piene di una barra (le vuote sono gia' nell'immagine): riga alta piu' chiara, bassa piu' scura (come UserProfileGui.drawBar). */
    private void drawBar(GuiTitle g, int x0, int y, int count, int rgb, int ox) {
        for (int row = 0; row < BAR_H; row++) {
            int c = row == 0 ? shade(rgb, 1.35) : row == BAR_H - 1 ? shade(rgb, 0.75) : rgb;
            for (int k = 0; k < count; k++) {
                g.atComponent(x0 + k * BAR_STEP + ox, glyph(px1(y + row, BAR_W), PXF, c), BAR_W);
            }
        }
    }

    /** Righe (5) del mini font 3x5 per un testo: caratteri separati da 1 px. */
    private static String[] miniRows(String text) {
        String[] rows = new String[5];
        for (int j = 0; j < 5; j++) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                String[] gl = ch == '.' ? MINI_DOT : ch == '-' ? MINI_DASH : (ch >= '0' && ch <= '9') ? MINI[ch - '0'] : null;
                if (gl == null) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append('0');
                }
                sb.append(gl[j]);
            }
            rows[j] = sb.toString();
        }
        return rows;
    }

    /** Disegna un testo in mini font 3x5 con la sua ombra (+1,+1), centrato nel box interno largo VAL_W che inizia a boxX. */
    private void drawMini(GuiTitle g, String text, int boxX, int y, int ox) {
        drawMini(g, text, boxX, y, ox, VAL_W);
    }

    private void drawMini(GuiTitle g, String text, int boxX, int y, int ox, int boxW) {
        String[] rows = miniRows(text);
        int w = rows[0].length();
        if (w == 0) {
            return;
        }
        int x = boxX + (boxW - w) / 2;
        for (int pass = 0; pass < 2; pass++) {
            int d = pass == 0 ? 1 : 0;
            int rgb = pass == 0 ? C_NUM_SHADOW : C_NUM;
            for (int j = 0; j < 5; j++) {
                String row = rows[j];
                int i = 0;
                while (i < row.length()) {
                    if (row.charAt(i) != '1') {
                        i++;
                        continue;
                    }
                    int run = 1;
                    while (i + run < row.length() && row.charAt(i + run) == '1') {
                        run++;
                    }
                    g.atComponent(x + i + d + ox, glyph(px1(y + j + d, run), PXF, rgb), run);
                    i += run;
                }
            }
        }
    }

    /** Disegno comune (immagine, testa, barre e numeri, numero pagina). real = avanzamento reale per lo sfondo dei popup. */
    private void scene(GuiTitle g, UUID target, Data d, int page, boolean real) {
        final int shift = real ? IMG_REAL - IMG_ADV : 0;
        final int ox = IMG + shift;
        if (page == PG_ROLE) {
            // sfondo pagina grado: stesso schema della pagina statistiche (a -15, avanzamento reale o dichiarato = reale - 7)
            g.at(-15, "&f" + StaffPage2Glyphs.BG_PG1.ch(), StaffPage2Glyphs.BG_PG1.font(), real ? StaffPage2Glyphs.BG_PG1.real() : StaffPage2Glyphs.BG_PG1.declared());
        } else {
            g.at(-15, "&f" + StaffPage2Glyphs.BG_PG2.ch(), StaffPage2Glyphs.BG_PG2.font(),
                    real ? StaffPage2Glyphs.BG_PG2.real() : StaffPage2Glyphs.BG_PG2.declared());
        }
        // la testa non e' piu' nel titolo: e' l'item Heads.head2d nello slot 9 (setHead)
        StaffStats.Ratings r = d.ratings();
        drawBar(g, BAR30_X, BAR30_Y, fill(r.avg30(), BAR30_N), C_STAR, ox);
        drawBar(g, BAR7_X, BAR7_Y, fill(r.avg7(), BAR7_N), C_STAR, ox);
        drawBar(g, BARALL_X, BARALL_Y, fill(r.avgAll(), BARALL_N), C_STAR, ox);
        drawMini(g, valText(r.avg30()), VAL30_X, VAL30_Y, ox);
        drawMini(g, valText(r.avg7()), VAL7_X, VAL7_Y, ox);
        drawMini(g, valText(r.avgAll()), VALALL_X, VALALL_Y, ox);
        if (page == PG_ROLE) {
            drawRoleAndSubs(g, target, real);
        }
        drawWarnAndStatus(g, target, real);
        // numero pagina "n/3" (ONDATA 4): finche' il glifo nuovo non c'e' (Ondata4Glyphs) resta quello vecchio "n/2"
        String pn = page == PG_STATS ? Ondata4Glyphs.SP_PAGNUM_1_3 : Ondata4Glyphs.SP_PAGNUM_2_3;
        if (pn != null) {
            overlay(g, pn, "minecraft:pagnum", 105, real);
        } else {
            var num = page == PG_ROLE ? StaffPage2Glyphs.PAGE_2_2 : StaffPage2Glyphs.PAGE_1_2;
            overlay(g, num.ch(), num.font(), num.real(), real);
        }
    }

    /**
     * Overlay 256x256 del pack: titolo normale a -22, sfondo dei popup a -15, sempre con avanzamento reale.
     */
    private static void overlay(GuiTitle g, String ch, String font, int real, boolean realPath) {
        if (ch == null || ch.isEmpty()) {
            return;
        }
        if (realPath) {
            g.at(-15, "&f" + ch, font, real);
        } else {
            // a -22 (recupera i 7 px dello sfondo dichiarato 179) ma con avanzamento REALE: con quello dichiarato ogni
            // overlay spostava di 7 px a destra tutto quello che veniva dopo (pezzetti, numero pagina, nome).
            g.at(-15 - 7, "&f" + ch, font, real);
        }
    }

    /**
     * Sesta riga della pagina grado: 4 tacche warn separate e stato staff.
     * DA COLLEGARE: i glifi di Davide (ONDATA2_davide.md) non ci sono ancora; finche' WARN_GLYPHS e' false le tacche e lo stato
     * sono item colorati negli slot S_WARNBAR / S_STATUS (fillWarnRow) e il titolo non disegna niente qui.
     */
    private void drawWarnAndStatus(GuiTitle g, UUID target, boolean real) {
        if (!WARN_GLYPHS) {
            return;
        }
        StaffDiscipline disc = plugin.getStaffDiscipline();
        int warns = disc == null ? 0 : disc.warnCount(target);
        for (int k = 1; k <= warns && k <= 4; k++) {
            var gl = StaffPage2Glyphs.warn(k, k);   // tacca k col colore k: giallo, arancione, rosso, rosso scuro
            overlay(g, gl.ch(), gl.font(), gl.real(), real);
        }
        String status = disc == null ? "STAFF" : disc.statusOf(target);
        var st = StaffPage2Glyphs.stato(status);
        overlay(g, st.ch(), st.font(), st.real(), real);
        if (status.equals("RIPEXATO")) {
            int n = Math.min(9999, disc.repexCount(target));
            drawMini(g, String.valueOf(n), 154, 132, IMG + (real ? IMG_REAL - IMG_ADV : 0), 19);   // casella scura x154..172, y132
        }
    }

    /** Pagina grado: barra del grado (glifo colorato del ruolo) e pezzetti dei ruoli aggiuntivi (0 = nessuno, 1 intero, 2 meta', 3 terzi). */
    private void drawRoleAndSubs(GuiTitle g, UUID target, boolean real) {
        int ri = roleIndex(target);
        if (ri >= 0) {
            overlay(g, String.valueOf(StaffPage2Glyphs.roleChar(ri)), StaffPage2Glyphs.ROLE_FONT, StaffPage2Glyphs.roleReal(ri), real);
        }
        List<String> subs = subsOf(target);
        if (subs.isEmpty()) {
            var gl = StaffPage2Glyphs.subFull(null);
            overlay(g, gl.ch(), gl.font(), gl.real(), real);
        } else if (subs.size() == 1) {
            var gl = StaffPage2Glyphs.subFull(subs.get(0));
            overlay(g, gl.ch(), gl.font(), gl.real(), real);
        } else if (subs.size() == 2) {
            for (int i = 0; i < 2; i++) {
                var gl = StaffPage2Glyphs.subHalf(subs.get(i), i);
                overlay(g, gl.ch(), gl.font(), gl.real(), real);
            }
        } else {
            for (int i = 0; i < 3; i++) {
                var gl = StaffPage2Glyphs.subThird(subs.get(i), i);
                overlay(g, gl.ch(), gl.font(), gl.real(), real);
            }
        }
    }

    private Component title(UUID target, Data d, int page) {
        GuiTitle g = new GuiTitle(plugin);
        scene(g, target, d, page, false);
        UserProfilePowers.topTitle(plugin, g, "staff " + UserProfilePowers.nameOf(target));
        return g.build();
    }

    // ------------------------------------------------------------------
    //  Costruzione e aggiornamento
    // ------------------------------------------------------------------

    private Holder build(Player viewer, UUID target, int page, boolean board) {
        Data d = data(target);
        Holder h = new Holder(target, page);
        h.board = board;
        h.admin = isAdminPlus(viewer);
        h.sig = sig(target, d, page);
        h.inventory = Bukkit.createInventory(h, SIZE, title(target, d, page));
        fill(h, target, d);
        return h;
    }

    private void update(Player p, Holder h) {
        Data d = data(h.target);
        String sg = sig(h.target, d, h.page);
        if (!sg.equals(h.sig)) {
            // il titolo (barre, numeri, testa) cambia: si reinvia SOLO il titolo (stesso container id), senza chiudere ne' riaprire
            GuiToast gt = plugin.getGuiToast();
            if (gt != null && gt.retitle(p, h.inventory, title(h.target, d, h.page))) {
                h.sig = sg;
                h.admin = isAdminPlus(p);
                fill(h, h.target, d);
            } else {
                p.openInventory(build(p, h.target, h.page, h.board).inventory);
            }
        } else {
            h.admin = isAdminPlus(p);
            fill(h, h.target, d);   // solo lore: si aggiorna al volo senza richiudere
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

    private void fill(Holder h, UUID target, Data d) {
        setAll(h, S_CLOSE, pane(h.board ? "&cindietro" : "&cchiudi", List.of()), "close");
        boolean hasPrev = h.page > 0;
        boolean hasNext = h.page < PAGES - 1;
        setAll(h, S_PREV, pane(hasPrev ? "&epagina precedente" : "&8pagina precedente", List.of("&7pagina: &f" + (h.page + 1) + "&8/&f" + PAGES)),
                hasPrev ? "pg:prev" : null);
        setAll(h, S_NEXT, pane(hasNext ? "&epagina successiva" : "&8pagina successiva", List.of("&7pagina: &f" + (h.page + 1) + "&8/&f" + PAGES)),
                hasNext ? "pg:next" : null);
        // riquadro testa: slot 9 = testa 2D grande (sborda su 10/18/19), gli altri pane invisibili con lo stesso nome/lore
        ItemStack headPane = headItem(target, d, h.admin);
        String headAction = "head";   // click sulla testa grande = profilo utente; shift+destro = cambio nick (solo admin in su)
        set(h, S_HEAD[0], Heads.head2dLike(target, true, headPane), headAction);
        for (int i = 1; i < S_HEAD.length; i++) {
            set(h, S_HEAD[i], headPane, headAction);
        }
        StaffStats.Ratings r0 = d.ratings();
        setAll(h, S_STAR30, starItem("ultimi 30 giorni", r0.avg30(), r0.n30()), "rev:30");
        setAll(h, S_STAR7, starItem("ultimi 7 giorni", r0.avg7(), r0.n7()), "rev:7");
        setAll(h, S_STARALL, starItem("generale", r0.avgAll(), r0.nAll()), "rev:0");
        fillWarnRow(h, target);   // sesta riga su entrambe le pagine
        if (h.page == PG_ROLE) {
            fillPage2(h, target, d);
            return;
        }
        setAll(h, S_INFO, pane("&6informazioni", List.of(
                "&7pagina: &f" + (PG_STATS + 1) + "&8/&f" + PAGES)), null);

        // INFO STAFFER apre la carriera (pex, cambi di grado, storico); TASK apre le task dello staffer
        setAll(h, S_CLOCK, infoItem(d.info(), d.careerKinds()), "career");
        setAll(h, S_CAREER, tasksItem(target), "tasks");
        setAll(h, S_TICKET, catItem(StaffStats.Cat.TICKET, d, "&b"), "cat:TICKET");
        setAll(h, S_VOICE, catItem(StaffStats.Cat.VOICE, d, "&9"), "cat:VOICE");
        setAll(h, S_MUTE, catItem(StaffStats.Cat.MUTE, d, "&6"), "cat:MUTE");
        setAll(h, S_WARN, catItem(StaffStats.Cat.WARN, d, "&e"), "cat:WARN");
        setAll(h, S_BAN, catItem(StaffStats.Cat.BAN, d, "&c"), "cat:BAN");
        setAll(h, S_BLACKLIST, catItem(StaffStats.Cat.BLACKLIST, d, "&5"), "cat:BLACKLIST");
    }

    // ------------------------------------------------------------------
    //  Item (slot invisibili con nome e lore)
    // ------------------------------------------------------------------

    private ItemStack pane(String name, List<String> lore) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(name));
        if (lore != null && !lore.isEmpty()) {
            List<Component> out = new ArrayList<>();
            for (String raw : lore) {
                if (raw == null || raw.isBlank()) {
                    out.add(plugin.color(" "));
                } else {
                    out.add(plugin.text(raw));
                }
            }
            meta.lore(out);
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack headItem(UUID target, Data d, boolean admin) {
        boolean online = Bukkit.getPlayer(target) != null;
        List<String> lore = new ArrayList<>();
        if (plugin.getPlayerIds() != null) {
            lore.add("&7id utente: &f" + plugin.getPlayerIds().userId(target));
            String sid = plugin.getPlayerIds().staffId(target);
            if (sid != null) {
                lore.add("&7id staffer: &f" + sid);
            }
        }
        lore.add("&7stato: " + (online ? "&aonline" : "&8offline"));
        String role = d.info().role();
        lore.add("&7grado: &f" + (role == null || role.isEmpty() ? "nessuno" : role));
        // ONDATA 4 punto 10: stessi comandi e stessa lore dello userprofile (clicca in alto, shift+destro sotto)
        lore.add("");
        lore.add("&eclicca per aprire il profilo utente");
        if (admin) {
            lore.add("&f" + KeyIcons.SHIFT_RIGHT + "&e per cambiare nick");
        }
        return pane("&f" + nameOf(target), lore);
    }

    private ItemStack infoItem(StaffStats.Info i, int[] k) {
        List<String> lore = new ArrayList<>();
        lore.add("&7primo accesso: &f" + (i.firstJoin() > 0 ? date(i.firstJoin()) : "n/d"));
        lore.add("&7playtime: &f" + (i.playMs() < 0 ? "n/d" : minutes(i.playMs() / 60000L)));
        if (i.staffSince() > 0) {
            lore.add("&7staffer da: &f" + date(i.staffSince()) + " &8(" + dur(System.currentTimeMillis() - i.staffSince()) + ")");
        } else {
            lore.add("&7staffer da: &8mai");
        }
        lore.add("&7grado: &f" + (i.role() == null || i.role().isEmpty() ? "nessuno" : i.role()));
        lore.add("&7pex: &f" + k[0] + " &8| &7cambi ruolo: &f" + k[1]);
        lore.add("&7depex: &f" + k[2] + " &8| &7ripex: &f" + k[3]);
        lore.add("");
        lore.add("&eclicca per aprire");
        return pane("&binfo staffer", lore);
    }

    /** Task dello staffer dal resoconto delle task: completate, prese in carico, annullate. */
    private List<StaffTasks.LogEntry> taskLog(UUID target) {
        List<StaffTasks.LogEntry> out = new ArrayList<>();
        StaffTasks tasks = plugin.getStaffTasks();
        if (tasks == null || target == null) {
            return out;
        }
        for (StaffTasks.LogEntry e : tasks.log(null)) {
            if (target.equals(e.by()) && TASK_EVENTS.contains(e.event())) {
                out.add(e);
            }
        }
        return out;
    }

    private static final List<String> TASK_EVENTS = List.of("PRESA", "AZIONE", "COMPLETATA", "ANNULLATA", "TOLTO");

    private ItemStack tasksItem(UUID target) {
        int done = 0;
        int taken = 0;
        int cancelled = 0;
        for (StaffTasks.LogEntry e : taskLog(target)) {
            switch (e.event()) {
                case "COMPLETATA" -> done++;
                case "PRESA" -> taken++;
                case "ANNULLATA" -> cancelled++;
                default -> {
                }
            }
        }
        List<String> lore = new ArrayList<>();
        lore.add("&7completate: &f" + done);
        lore.add("&7prese in carico: &f" + taken);
        lore.add("&7annullate: &f" + cancelled);
        lore.add("");
        lore.add("&eclicca per aprire");
        return pane("&6task", lore);
    }

    private ItemStack catItem(StaffStats.Cat cat, Data d, String color) {
        StaffStats.Count c = d.counts().get(cat);
        List<String> lore = new ArrayList<>();
        lore.add("&7fatti: &f" + c.done());
        lore.add("&7annullati: &f" + c.undone() + undoneHint(cat));
        lore.add("&7modificati: &f" + c.modified());
        if (cat == StaffStats.Cat.VOICE) {
            lore.add("&7stato: &8in arrivo");
        }
        lore.add("");
        lore.add("&eclicca per aprire");
        return pane(color + cat.label().toLowerCase(Locale.ROOT), lore);
    }

    private static String undoneHint(StaffStats.Cat cat) {
        return switch (cat) {
            case BAN -> " &8(sban)";
            case WARN -> " &8(unwarn)";
            case MUTE -> " &8(unmute)";
            case BLACKLIST -> " &8(tolti)";
            default -> "";
        };
    }

    private ItemStack starItem(String label, double avg, int n) {
        List<String> lore = new ArrayList<>();
        if (avg < 0) {
            lore.add("&7media: &8nessuna");
        } else {
            lore.add("&7media: &f" + valText(avg) + "&8/&f5");
        }
        lore.add("&7ticket valutati: &f" + n);
        return pane("&e" + label, lore);
    }

    private static String nameOf(UUID id) {
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    // ------------------------------------------------------------------
    //  Formati
    // ------------------------------------------------------------------

    private static String date(long ms) {
        return DATE.format(Instant.ofEpochMilli(ms));
    }

    private static String dur(long ms) {
        long s = Math.max(0, ms / 1000);
        long d = s / 86400;
        long h = (s % 86400) / 3600;
        long m = (s % 3600) / 60;
        if (d > 0) {
            return d + "g " + h + "h";
        }
        if (h > 0) {
            return h + "h " + m + "m";
        }
        return m + "m";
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

    private static String clean(String s) {
        return s == null ? "" : s.replace('&', ' ').replace('§', ' ').trim();
    }

    private static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split("\\s+")) {
            if (w.isEmpty()) {
                continue;
            }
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
        if (event.getView().getTopInventory().getHolder() instanceof Holder
                || event.getView().getTopInventory().getHolder() instanceof PopupHolder) {
            event.setCancelled(true);
        }
    }

    /** Staffprofile chiuso davvero (ESC, closeInventory): il "indietro" alla staffboard non vale piu'. */
    @EventHandler
    public void onMainClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof Holder
                && event.getReason() != org.bukkit.event.inventory.InventoryCloseEvent.Reason.OPEN_NEW) {
            boardBack.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onBoardQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        boardBack.remove(event.getPlayer().getUniqueId());
    }

    /** Popup lista chiuso con ESC: si riapre finche' non si preme X (R-ESC). */
    @EventHandler
    public void onPopupClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof PopupHolder ph && event.getPlayer() instanceof Player p && !ph.chosen) {
            UserProfilePowers.reopenOnEscape(plugin, event, p, ph.inventory, () -> ph.chosen);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof PopupHolder ph) {
            popupClick(event, ph);
            return;
        }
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
        plugin.guiClick(p);
        final UUID target = h.target;
        final boolean right = event.isRightClick();
        final boolean drop = event.getClick() == ClickType.SHIFT_RIGHT;
        final int page = h.page;
        String act = action;
        if (action.equals("head")) {
            // testa grande: shift+destro = cambio nick (solo admin in su), qualsiasi altro click = profilo utente
            act = drop ? (h.admin ? "nick" : null) : "user";
        } else if (drop) {
            return;   // shift+destro serve solo per il cambio nick (testa)
        }
        if (act == null) {
            return;
        }
        final String fAct = act;
        // tutto al tick dopo: aprire o chiudere inventari dentro l'evento click lascia la gui in stato incerto
        Bukkit.getScheduler().runTask(plugin, () -> {
            handle(p, target, fAct, right, page);
        });
    }

    private void handle(Player p, UUID target, String action, boolean right, int page) {
        if (!p.isOnline()) {
            return;
        }
        if (action.equals("close")) {
            Runnable back = boardBack.get(p.getUniqueId());
            if (back != null) {
                back.run();   // aperto dalla staffboard: si torna li'
            } else {
                p.closeInventory();
            }
        } else if (action.equals("pg:prev")) {
            open(p, target, Math.max(0, page - 1));
        } else if (action.equals("pg:next")) {
            open(p, target, Math.min(PAGES - 1, page + 1));
        } else if (action.startsWith("d:")) {
            StaffDiscipline.Kind kind = StaffDiscipline.Kind.valueOf(action.substring(2));
            if (right) {
                openDiscipline(p, target, kind, 0);
            } else {
                disciplineLeft(p, target, kind);
            }
        } else if (action.equals("tutor")) {
            openTutor(p, target, 0);
        } else if (action.equals("special")) {
            openSpecial(p, target);
        } else if (action.equals("promote")) {
            openPromote(p, target);
        } else if (action.equals("career")) {
            openCareer(p, target);
        } else if (action.equals("tasks")) {
            openTasks(p, target, page);
        } else if (action.startsWith("rev:")) {
            openReviews(p, target, Integer.parseInt(action.substring(4)), page, 0);
        } else if (action.equals("user")) {
            // torna al PROFILO UTENTE di questo player (anche se offline); la X del profilo riporta qui
            plugin.getUserProfile().open(p, target, () -> open(p, target, page));
        } else if (action.equals("nick")) {
            if (isAdminPlus(p)) {
                NickChange.begin(plugin, p, target, id -> {
                    if (id != null && everStaff(id)) {
                        open(p, id, page);
                    } else {
                        plugin.getUserProfile().open(p, id == null ? target : id);
                    }
                }, g -> drawDimmedBackground(g, target, page));
            }
        } else if (action.startsWith("cat:")) {
            openCategory(p, target, StaffStats.Cat.valueOf(action.substring(4)));
        }
    }

    // ------------------------------------------------------------------
    //  Popup lista (ProfileLists)
    // ------------------------------------------------------------------

    private void openCategory(Player p, UUID target, StaffStats.Cat cat) {
        StaffStats st = plugin.getStaffStats();
        if (st == null) {
            return;
        }
        List<ProfileLists.Filter> filters = new ArrayList<>();
        for (StaffStats.Act a : StaffStats.Act.values()) {
            filters.add(new ProfileLists.Filter(a.label(), a.name()));
        }
        String title = cat.label().toLowerCase(Locale.ROOT) + " di " + nameOf(target);
        plugin.getProfileLists().open(p, title, filters,
                key -> categoryRows(target, cat, key),
                g -> {
                    drawDimmedBackground(g, target);
                },
                () -> {
                    open(p, target, PG_STATS);
                });
    }

    private List<ProfileLists.Row> categoryRows(UUID target, StaffStats.Cat cat, String key) {
        List<ProfileLists.Row> out = new ArrayList<>();
        StaffStats st = plugin.getStaffStats();
        if (st == null) {
            return out;
        }
        StaffStats.Act act = null;
        if (key != null && !key.isEmpty()) {
            try {
                act = StaffStats.Act.valueOf(key);
            } catch (IllegalArgumentException ex) {
                act = null;
            }
        }
        String icon = switch (cat) {
            case BAN -> "ban";
            case WARN -> "warn";
            case MUTE -> "mute";
            case TICKET -> "ticket";
            case BLACKLIST -> "sanction";
            default -> "other";
        };
        for (StaffStats.Entry e : st.entries(target, cat, act)) {
            String color = e.act() == StaffStats.Act.DONE ? "&a" : e.act() == StaffStats.Act.UNDONE ? "&c" : "&e";
            String singular = e.act() == StaffStats.Act.DONE ? "fatto" : e.act() == StaffStats.Act.UNDONE ? "annullato" : "modificato";
            List<String> lore = new ArrayList<>();
            lore.add("&7" + (cat == StaffStats.Cat.TICKET ? "ticket di" : "giocatore") + ": &f" + clean(e.who()));
            lore.add("&7azione: &f" + singular);
            lore.add("&7quando: &f" + date(e.ts()));
            for (String line : wrap(clean(e.text()), LoreWrap.LIMIT)) {
                lore.add("&f" + line);
            }
            out.add(row(color + cat.label().toLowerCase(Locale.ROOT) + " &7- " + color + singular + " &7- &f" + date(e.ts()), lore, icon));
        }
        if (out.isEmpty() && cat == StaffStats.Cat.VOICE) {
            // funzione non ancora esistente: una voce fissa al posto della lista vuota
            ItemStack none = new ItemStack(Material.GLASS_PANE);   // invisibile: icona "other" nel titolo (ProfileLists)
            ItemMeta meta = none.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
            meta.displayName(plugin.text("&7nessuna assistenza vocale"));
            meta.lore(List.of(plugin.text("&7stato: &8in arrivo")));
            LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
            none.setItemMeta(meta);
            out.add(new ProfileLists.Row(none, ProfileLists.iconIndex("other")));
        }
        return out;
    }

    private void openCareer(Player p, UUID target) {
        StaffStats st = plugin.getStaffStats();
        if (st == null) {
            return;
        }
        List<ProfileLists.Filter> filters = List.of(
                new ProfileLists.Filter("Pex", "PEX"),
                new ProfileLists.Filter("Cambio", "CAMBIO"),
                new ProfileLists.Filter("Depex", "DEPEX"),
                new ProfileLists.Filter("Ripex", "REPEX"));
        plugin.getProfileLists().open(p, "carriera di " + nameOf(target), filters,
                key -> careerRows(target, key),
                g -> {
                    drawDimmedBackground(g, target);
                },
                () -> {
                    open(p, target, PG_STATS);
                });
    }

    /** Popup task dello staffer: filtri tutte / completate / in carico / annullate (sinistro su, destro giu, shift+destro cerca). */
    private void openTasks(Player p, UUID target, int fromPage) {
        List<ProfileLists.Filter> filters = List.of(
                new ProfileLists.Filter("Completate", "COMPLETATA"),
                new ProfileLists.Filter("In carico", "PRESA"),
                new ProfileLists.Filter("Annullate", "ANNULLATA"));
        plugin.getProfileLists().open(p, "task di " + nameOf(target), filters,
                key -> taskRows(target, key),
                g -> {
                    drawDimmedBackground(g, target, fromPage);
                },
                () -> {
                    open(p, target, fromPage);
                });
    }

    private List<ProfileLists.Row> taskRows(UUID target, String key) {
        List<ProfileLists.Row> out = new ArrayList<>();
        for (StaffTasks.LogEntry e : taskLog(target)) {
            if (key != null && !key.isEmpty() && !key.equals(e.event())) {
                continue;
            }
            String color;
            String label;
            switch (e.event()) {
                case "COMPLETATA" -> {
                    color = "&a";
                    label = "completata";
                }
                case "PRESA" -> {
                    color = "&e";
                    label = "presa in carico";
                }
                case "ANNULLATA", "TOLTO" -> {
                    color = "&c";
                    label = "annullata";
                }
                default -> {
                    color = "&b";
                    label = "azione eseguita";
                }
            }
            List<String> lore = new ArrayList<>();
            lore.add("&7task: &f#" + clean(e.taskId()) + (e.orderId() == null ? "" : " &8(ordine " + clean(e.orderId()) + ")"));
            lore.add("&7quando: &f" + date(e.ts()));
            if (e.detail() != null && !e.detail().isBlank()) {
                for (String line : wrap(clean(e.detail()), LoreWrap.LIMIT)) {
                    lore.add("&f" + line);
                }
            }
            out.add(row(color + label + " &7- &f#" + clean(e.taskId()), lore, taskIcon(e)));
        }
        return out;
    }

    /**
     * ONDATA 4 punto 13: icona distinta per ogni tipo di voce. Completata, presa in carico e annullata hanno la loro; l'azione eseguita
     * prende l'icona di COSA e' stato fatto (palle, ticket, miniere, sanzioni ...) letta dal testo (ActionText.kindOf).
     */
    private static String taskIcon(StaffTasks.LogEntry e) {
        return switch (e.event()) {
            case "COMPLETATA" -> "reward";
            case "PRESA" -> "staff";
            case "ANNULLATA", "TOLTO" -> "ban";
            default -> ActionText.kindOf(e.detail());
        };
    }

    /** Popup recensioni ricevute nel periodo (days 7 o 30, 0 = tutte), dalla piu' recente; click su una voce = apre il ticket. */
    private void openReviews(Player p, UUID target, int days, int fromPage, int page) {
        Tickets tk = plugin.getTickets();
        long now = System.currentTimeMillis();
        List<Tickets.StaffView> list = new ArrayList<>();
        if (tk != null) {
            for (Tickets.StaffView v : tk.ticketsRepliedBy(target)) {
                if (v.open() || v.rating() <= 0) {
                    continue;
                }
                if (days > 0 && now - reviewTs(v) > days * DAY_MS) {
                    continue;
                }
                list.add(v);
            }
        }
        list.sort((a, b) -> Long.compare(reviewTs(b), reviewTs(a)));
        double sum = 0;
        List<PRow> rows = new ArrayList<>();
        for (Tickets.StaffView v : list) {
            sum += v.rating();
            List<String> lore = new ArrayList<>();
            lore.add("&7ticket di: &f" + (v.ownerName() == null || v.ownerName().isEmpty() ? "?" : clean(v.ownerName())));
            lore.add("&7voto: &f" + v.rating() + "&8/&f5" + (v.ratedAuto() ? " &8(automatico)" : ""));
            lore.add("&7chiuso il: &f" + date(reviewTs(v)));
            lore.add("");
            lore.add("&eclicca per aprire il ticket");
            rows.add(new PRow(pane("&e" + v.rating() + "/5 &7- ticket #" + v.id(), lore), ProfileLists.iconIndex("ticket"), null,
                    String.valueOf(v.id())));
        }
        String period = days == 7 ? "ultimi 7 giorni" : days == 30 ? "ultimi 30 giorni" : "generale";
        Popup s = new Popup();
        s.staff = p;
        s.title = "recensioni di " + nameOf(target);
        s.bar = period;
        s.rows = rows;
        s.reset = false;
        s.buttonName = "&erecensioni";
        s.buttonLore = List.of("&7periodo: &f" + period, "&7ticket valutati: &f" + list.size(),
                "&7media: " + (list.isEmpty() ? "&8nessuna" : "&f" + valText(sum / list.size()) + "&8/&f5"));
        s.background = g -> drawDimmedBackground(g, target, fromPage);
        s.onBack = () -> open(p, target, fromPage);
        s.onButton = null;
        s.onRow = (key, click, pg) -> {
            if (click == ClickType.LEFT || click == ClickType.RIGHT || click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
                Tickets t = plugin.getTickets();
                if (t == null || !t.staffAccess(p)) {
                    deny(p, "Non puoi aprire i ticket: il tuo account non ha accesso.");
                    return;
                }
                t.openChatFrom(p, Integer.parseInt(key), () -> openReviews(p, target, days, fromPage, pg));
            }
        };
        showPopup(s, page);
    }

    private static long reviewTs(Tickets.StaffView v) {
        return v.closedAt() > 0 ? v.closedAt() : v.created();
    }

    private List<ProfileLists.Row> careerRows(UUID target, String key) {
        List<ProfileLists.Row> out = new ArrayList<>();
        StaffStats st = plugin.getStaffStats();
        if (st == null) {
            return out;
        }
        for (StaffStats.CareerEntry e : st.career(target)) {
            if (key != null && !key.isEmpty() && !key.equals(e.kind())) {
                continue;
            }
            String color;
            String label;
            List<String> lore = new ArrayList<>();
            switch (e.kind() == null ? "" : e.kind()) {
                case "PEX" -> {
                    color = "&a";
                    label = "pex";
                    lore.add("&7ruolo: &f" + roleLabel(e.roleTo()));
                }
                case "CAMBIO" -> {
                    color = "&b";
                    label = "cambio ruolo";
                    lore.add("&7da: &f" + roleLabel(e.roleFrom()));
                    lore.add("&7a: &f" + roleLabel(e.roleTo()));
                }
                case "DEPEX" -> {
                    color = "&c";
                    label = "depex";
                    lore.add("&7ruolo tolto: &f" + roleLabel(e.roleFrom()));
                }
                case "REPEX" -> {
                    color = "&e";
                    label = "ripex";
                    lore.add("&7ruolo: &f" + roleLabel(e.roleTo()));
                }
                default -> {
                    color = "&7";
                    label = clean(e.kind()).toLowerCase(Locale.ROOT);
                    lore.add("&7ruolo: &f" + roleLabel(e.roleTo()));
                }
            }
            lore.add("&7da: &f" + (e.byName() == null || e.byName().isBlank() ? "sistema" : clean(e.byName())));
            lore.add("&7quando: &f" + date(e.ts()));
            out.add(row(color + label + " &7- &f" + date(e.ts()), lore, "staff"));
        }
        return out;
    }

    private String roleLabel(String id) {
        if (id == null || id.isEmpty()) {
            return "-";
        }
        StaffRoles roles = plugin.getStaffRoles();
        return roles == null ? id : roles.label(id);
    }

    /** Riga del popup: l'icona e' nel titolo (ProfileLists la disegna), l'item porta solo nome e lore. */
    private ProfileLists.Row row(String name, List<String> lore, String iconName) {
        ItemStack stack = new ItemStack(Material.GLASS_PANE);   // invisibile: l'icona e' nel titolo
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(name));
        List<Component> l = new ArrayList<>();
        for (String line : lore) {
            l.add(plugin.text(line));
        }
        meta.lore(l);
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        int ic = ProfileLists.iconIndex(iconName);
        return new ProfileLists.Row(stack, ic >= 0 ? ic : ProfileLists.iconIndex("other"));
    }

    // ------------------------------------------------------------------
    //  Pagina 2: item
    // ------------------------------------------------------------------

    private void fillPage2(Holder h, UUID target, Data d) {
        setAll(h, S_INFO, pane("&6informazioni", List.of(
                "&7pagina: &f" + (PG_ROLE + 1) + "&8/&f" + PAGES)), null);

        StaffRoles roles = plugin.getStaffRoles();
        String role = roles == null ? null : roles.roleOf(target);
        List<String> subs = subsOf(target);
        StaffDiscipline disc = plugin.getStaffDiscipline();
        boolean suspended = disc != null && disc.isSuspended(target);

        // barra del grado
        List<String> rl = new ArrayList<>();
        rl.add("&7grado staff: &f" + (role == null ? "nessuno" : roleLabel(role)));
        if (role == null && !subs.isEmpty()) {
        }
        rl.add("&7ruoli aggiuntivi: &f" + (subs.isEmpty() ? "nessuno" : subsText(subs)));
        if (suspended) {
            rl.add("");
            rl.add("&7sospeso fino al: &c" + date(disc.suspendedUntil(target)));
        }
        setAll(h, S_ROLE, pane("&f" + (role == null ? (subs.isEmpty() ? "nessun grado" : roleLabel(subs.get(0))) : roleLabel(role)), rl), null);

        // pezzetti dei ruoli aggiuntivi: 0 = nessuno (riga intera grigia), 1 = riga intera, 2 = meta', 3 = terzi
        if (subs.isEmpty()) {
            setAll(h, S_SUB, pane("&7nessun ruolo aggiuntivo", List.of("&7possibili: &fdev, texture, builder")), null);
        } else {
            int n = subs.size();
            int per = S_SUB.length / n;
            for (int i = 0; i < S_SUB.length; i++) {
                String id = subs.get(Math.min(n - 1, i / per));
                set(h, S_SUB[i], pane("&b" + roleLabel(id), List.of("&7ruoli aggiuntivi: &f" + subsText(subs))), null);
            }
        }

        int nWarn = disc == null ? 0 : disc.entries(target, StaffDiscipline.Kind.WARN).size();
        int nDepex = disc == null ? 0 : disc.entries(target, StaffDiscipline.Kind.DEPEX).size();
        int nSusp = disc == null ? 0 : disc.entries(target, StaffDiscipline.Kind.SUSPEND).size();

        setAll(h, S_DEPEX, pane("&cdepex staff", List.of(
                "&7depex ricevuti: &f" + nDepex,
                "&7grado: &f" + (role == null ? "nessuno" : roleLabel(role)), "",
                "&esinistro depex &8| &edestro elenco")), "d:DEPEX");
        setAll(h, S_DWARN, pane("&ewarn staff", List.of(
                "&7warn ricevuti: &f" + nWarn, "",
                "&esinistro warn &8| &edestro elenco")), "d:WARN");
        setAll(h, S_SPECIAL, pane("&baggiungi/modifica ruolo", List.of(
                "&7ruoli aggiuntivi: &f" + (subs.isEmpty() ? "nessuno" : subsText(subs)), "",
                "&eclicca per scegliere")), "special");
        List<String> sl = new ArrayList<>();
        sl.add("&7sospensioni ricevute: &f" + nSusp);
        if (suspended) {
            sl.add("&7stato: &csospeso");
            sl.add("&7fino al: &f" + date(disc.suspendedUntil(target)));
            sl.add("");
            sl.add("&esinistro togli &8| &edestro elenco");
        } else {
            sl.add("&7stato: &anon sospeso");
            sl.add("");
            sl.add("&esinistro sospendi &8| &edestro elenco");
        }
        setAll(h, S_SUSPEND, pane("&6sospendi staff", sl), "d:SUSPEND");

        UUID tutor = disc == null ? null : disc.tutorOf(target);
        List<UUID> pupils = disc == null ? List.of() : disc.pupilsOf(target);
        List<String> tl = new ArrayList<>();
        tl.add("&7tutor: " + (tutor == null ? "&8nessuno" : "&f" + nameOf(tutor)));
        tl.add("&7allievi: &f" + pupils.size());
        for (int i = 0; i < Math.min(5, pupils.size()); i++) {
            tl.add("&8- &f" + nameOf(pupils.get(i)));
        }
        if (pupils.size() > 5) {
            tl.add("&8... e altri " + (pupils.size() - 5));
        }
        tl.add("");
        tl.add(tutor == null ? "&eclicca per assegnare" : "&eclicca per cambiare");
        setAll(h, S_TUTOR, pane("&dassegna tutor", tl), "tutor");

        setAll(h, S_PROMOTE, pane("&apromuovi/degrada staff", List.of(
                "&7grado: &f" + (role == null ? "nessuno" : roleLabel(role)), "",
                "&eclicca per scegliere")), "promote");
    }

    /** Sesta riga: 4 tacche warn (gialla, arancione, rossa, rosso scuro: si accendono una alla volta) e stato STAFF / DEPEXATO / RIPEXATO N. */
    private void fillWarnRow(Holder h, UUID target) {
        StaffDiscipline disc = plugin.getStaffDiscipline();
        int warns = disc == null ? 0 : disc.warnCount(target);
        // le ultime "warns" voci warn, dalla piu' vecchia: la tacca N descrive il warn N
        List<StaffDiscipline.Entry> cur = new ArrayList<>();
        if (disc != null) {
            List<StaffDiscipline.Entry> all = disc.entries(target, StaffDiscipline.Kind.WARN);   // dalla piu' recente
            cur.addAll(all.subList(0, Math.min(warns, all.size())));
            java.util.Collections.reverse(cur);
        }
        String[] colors = {"&e", "&6", "&c", "&4"};
        Material[] mats = {Material.YELLOW_STAINED_GLASS_PANE, Material.ORANGE_STAINED_GLASS_PANE, Material.RED_STAINED_GLASS_PANE,
                Material.BROWN_STAINED_GLASS_PANE};
        Rules rules = plugin.getStaffRules();
        for (int i = 0; i < S_WARNBAR.length; i++) {
            boolean on = i < warns;
            List<String> lore = new ArrayList<>();
            if (on) {
                lore.add("&7warn: &f" + (i + 1) + "&8/&f" + StaffDiscipline.WARN_MAX);
                if (i < cur.size()) {
                    StaffDiscipline.Entry e = cur.get(i);
                    Rules.Rule r = rules == null || e.ruleCode() == null ? null : rules.get(e.ruleCode());
                    lore.add("&7regola: &f" + clean(e.ruleCode()) + (r == null || r.title() == null ? "" : " &8(" + clean(r.title()) + ")"));
                    lore.add("&7da: &f" + (e.byName() == null || e.byName().isBlank() ? "sistema" : clean(e.byName())));
                    lore.add("&7quando: &f" + date(e.ts()));
                }
            } else {
                lore.add("&7warn: &8" + (i + 1) + "/" + StaffDiscipline.WARN_MAX + " (non assegnato)");
            }
            if (i == S_WARNBAR.length - 1) {
                lore.add("");
                lore.add("&7al " + StaffDiscipline.WARN_MAX + "&7 warn: &fdepex automatico");
            }
            set(h, S_WARNBAR[i], warnPiece(on ? mats[i] : Material.GRAY_STAINED_GLASS_PANE, (on ? colors[i] : "&8") + "warn " + (i + 1), lore), "d:WARN");
        }
        String status = disc == null ? "STAFF" : disc.statusOf(target);
        int repex = disc == null ? 0 : disc.repexCount(target);
        String color = status.equals("DEPEXATO") ? "&c" : status.equals("RIPEXATO") ? "&e" : "&a";
        Material sm = status.equals("DEPEXATO") ? Material.RED_STAINED_GLASS_PANE
                : status.equals("RIPEXATO") ? Material.YELLOW_STAINED_GLASS_PANE : Material.LIME_STAINED_GLASS_PANE;
        List<String> sl = new ArrayList<>();
        sl.add("&7depexato: &f" + (disc == null ? 0 : disc.depexCount(target)) + (disc != null && disc.depexCount(target) == 1 ? " volta" : " volte"));
        sl.add("&7ripexato: &f" + repex + (repex == 1 ? " volta" : " volte"));
        StaffDiscipline.Change ch = disc == null ? null : disc.lastChange(target);
        if (ch != null) {
            sl.add("&7ultimo cambio: &f" + ("DEPEX".equals(ch.kind()) ? "depex" : "REPEX".equals(ch.kind()) ? "ripex" : "pex"));
            sl.add("&7quando: &f" + date(ch.ts()));
            sl.add("&7da: &f" + (ch.byName() == null || ch.byName().isBlank() ? "sistema" : clean(ch.byName())));
        }
        ItemStack st = warnPiece(sm, color + status + (status.equals("RIPEXATO") ? " " + repex : ""), sl);
        for (int slot : S_STATUS) {
            set(h, slot, st, null);
        }
    }

    /** Pezzo della sesta riga: invisibile quando i glifi di Davide sono collegati, altrimenti pannello colorato di ripiego. */
    private ItemStack warnPiece(Material mat, String name, List<String> lore) {
        if (WARN_GLYPHS) {
            return pane(name, lore);
        }
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(plugin.text(name));
        List<Component> out = new ArrayList<>();
        for (String raw : lore) {
            out.add(raw == null || raw.isBlank() ? plugin.color(" ") : plugin.text(raw));
        }
        meta.lore(out);
        LoreWrap.fix(meta);
        stack.setItemMeta(meta);
        return stack;
    }

    private String subsText(List<String> subs) {
        List<String> names = new ArrayList<>();
        for (String id : subs) {
            names.add(roleLabel(id));
        }
        return String.join(", ", names);
    }

    // ------------------------------------------------------------------
    //  Pagina 2: permessi
    // ------------------------------------------------------------------

    private boolean authorize(Player p, UUID target, String group, String verb) {
        AdminCommand a = plugin.getAdminCommand();
        if (StaffDiscipline.suspendedStaff(plugin, p)) {
            return false;
        }
        if (a == null) {
            return p.isOp();
        }
        return a.authorize(p, group, verb, target, 0);
    }

    private void audit(Player p, String text) {
        AdminCommand a = plugin.getAdminCommand();
        if (a != null) {
            a.record(p, text);
        }
    }

    /** Livello staff del target: grado salvato, permessi se online (anche OP); OP offline = massimo. */
    private int targetLevel(UUID target) {
        int lv = 0;
        StaffRoles roles = plugin.getStaffRoles();
        String r = roles == null ? null : roles.roleOf(target);
        if (r != null) {
            lv = StaffRoles.SCALE.indexOf(r) + 1;
        }
        AdminCommand a = plugin.getAdminCommand();
        Player tp = Bukkit.getPlayer(target);
        if (tp != null) {
            if (a != null) {
                lv = Math.max(lv, a.level(tp));
            } else if (tp.isOp()) {
                lv = Integer.MAX_VALUE;
            }
        } else if (Bukkit.getOfflinePlayer(target).isOp()) {
            lv = Integer.MAX_VALUE;
        }
        return lv;
    }

    /** Solo chi ha un grado piu' alto del target (OP sempre); mai su se stessi. */
    private boolean canAct(Player p, UUID target) {
        if (StaffDiscipline.suspendedStaff(plugin, p)) {
            return false;
        }
        if (p.isOp()) {
            return true;
        }
        if (p.getUniqueId().equals(target)) {
            deny(p, "Non puoi farlo su te stesso: chiedi a un altro staffer.");
            return false;
        }
        AdminCommand a = plugin.getAdminCommand();
        if (a == null || a.level(p) <= targetLevel(target)) {
            deny(p, "Non puoi farlo: puoi agire solo su staffer con un grado più basso del tuo.");
            return false;
        }
        return true;
    }

    private void deny(Player p, String text) {
        GuiMsg.send(plugin, p, "&c" + text);
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
    }

    /** Verbo di AdminCommand (gruppo sanctions) per il tipo: warn, ban (= depex), mute (= sospensione). */
    private static String verbOf(StaffDiscipline.Kind kind) {
        return switch (kind) {
            case WARN -> "warn";
            case DEPEX -> "ban";
            case SUSPEND -> "mute";
        };
    }

    /** Tipo della regola staff per il tipo di disciplina: WARN, BAN (= depex), MUTE (= sospensione). */
    private static Rules.Type ruleType(StaffDiscipline.Kind kind) {
        return switch (kind) {
            case WARN -> Rules.Type.WARN;
            case DEPEX -> Rules.Type.BAN;
            case SUSPEND -> Rules.Type.MUTE;
        };
    }

    private static String kindLabel(StaffDiscipline.Kind kind) {
        return switch (kind) {
            case WARN -> "warn";
            case DEPEX -> "depex";
            case SUSPEND -> "sospensione";
        };
    }

    private static String kindPlural(StaffDiscipline.Kind kind) {
        return switch (kind) {
            case WARN -> "warn";
            case DEPEX -> "depex";
            case SUSPEND -> "sospensioni";
        };
    }

    /** Sfondo dei popup della pagina 2. */
    private Consumer<GuiTitle> bg2(UUID target) {
        return g -> {
            drawDimmedBackground(g, target, PG_ROLE);
        };
    }

    /**
     * Sfondo delle conferme aperte da un popup lista della pagina 2 (elenco warn/depex/sospensioni, tutor): pagina 2 +
     * pannello del popup, a colori pieni (li scurisce confirmOver), come UserProfilePowers.confirm sopra il popup comandi.
     */
    private Consumer<GuiTitle> bgPopup(Player p, UUID target, boolean reset) {
        // il popup lista aperto adesso: sotto la conferma si vede tutto (barra, "N/M", icone delle righe), R-BG
        final Popup cur = p.getOpenInventory().getTopInventory().getHolder() instanceof PopupHolder ph ? ph.popup : null;
        return g -> {
            drawDimmedBackground(g, target, PG_ROLE);
            g.at(-15, "&f" + (reset ? P_IMG_RESET : P_IMG_INFO), reset ? P_FONT_RESET : P_FONT_INFO, P_ADV + 7);
            if (cur != null) {
                g.atComponent(g.cursor(), Component.empty(), -7);   // testi calibrati col cursore 7 px indietro
                popupTexts(g, cur, pPageCount(cur.rows.size()));
                g.atComponent(g.cursor(), Component.empty(), 7);
            }
        };
    }

    /** Riapre la pagina grado al tick dopo. */
    private void back2(Player p, UUID target) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                open(p, target, PG_ROLE);
            }
        });
    }

    // ------------------------------------------------------------------
    //  Pagina 2: warn / depex / sospensione (copia di UserProfileGui.askRuleCode / doRuleSanction)
    // ------------------------------------------------------------------

    private void disciplineLeft(Player p, UUID target, StaffDiscipline.Kind kind) {
        StaffDiscipline disc = plugin.getStaffDiscipline();
        if (disc == null || plugin.getStaffRules() == null) {
            return;   // funzione non disponibile: niente messaggi in chat (R-CHAT)
        }
        if (!authorize(p, target, "sanctions", kind == StaffDiscipline.Kind.SUSPEND && disc.isSuspended(target) ? "undo" : verbOf(kind))
                || !canAct(p, target)) {
            return;
        }
        if (kind == StaffDiscipline.Kind.SUSPEND && disc.isSuspended(target)) {
            plugin.getProfileUi().confirmOver(p, "Togliere la sospensione a " + nameOf(target) + "?", bg2(target), () -> {
                if (!p.isOnline()) {
                    return;
                }
                if (!authorize(p, target, "sanctions", "undo") || !canAct(p, target)) {
                    back2(p, target);
                    return;
                }
                if (disc.unsuspend(target, p)) {
                    audit(p, "staff.unsuspend " + nameOf(target));
                    GuiMsg.send(plugin, p, "&aSospensione di " + nameOf(target) + " tolta.");
                    plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
                } else {
                    GuiMsg.send(plugin, p, "&c" + nameOf(target) + " non è sospeso: non c'è niente da togliere.");
                }
                back2(p, target);
            }, () -> {
                back2(p, target);
            });
            return;
        }
        if (kind == StaffDiscipline.Kind.DEPEX && (plugin.getStaffRoles() == null || plugin.getStaffRoles().roleOf(target) == null)) {
            deny(p, nameOf(target) + " non ha un grado staff: non c'è niente da togliere.");
            return;
        }
        askStaffRule(p, target, kind);
    }

    /** Flusso con regola staff: codice -> messaggio -> conferma -> StaffDiscipline. */
    private void askStaffRule(Player p, UUID target, StaffDiscipline.Kind kind) {
        // ONDATA 5 punto K: stesso flusso della sanzione player (popup regole -> messaggio SI/NO -> [incudine] -> ultima conferma)
        Rules rules = plugin.getStaffRules();
        List<Rules.Rule> list = new ArrayList<>();
        if (rules != null) {
            for (Rules.Rule r : rules.byType(ruleType(kind))) {
                if (kind != StaffDiscipline.Kind.SUSPEND || r.durationMs() > 0) {
                    list.add(r);   // la sospensione vuole una durata valida
                }
            }
        }
        String verb = switch (kind) {
            case WARN -> "Warnare";
            case DEPEX -> "Depexare";
            case SUSPEND -> "Sospendere";
        };
        plugin.getProfileUi().ruleFlow(p, kindLabel(kind), "staffer", list, bg2(target), () -> back2(p, target), () -> back2(p, target),
                rule -> verb + " " + nameOf(target) + " con la regola " + rule.code() + "?",
                (rule, msg) -> doDiscipline(p, target, kind, rule, msg));
    }

    /** Applica la regola staff scelta, con permessi, audit e messaggio allo staff. */
    private void doDiscipline(Player p, UUID target, StaffDiscipline.Kind kind, Rules.Rule rule, String msg) {
        if (!p.isOnline()) {
            return;
        }
        StaffDiscipline disc = plugin.getStaffDiscipline();
        if (disc == null || !authorize(p, target, "sanctions", verbOf(kind)) || !canAct(p, target)) {
            back2(p, target);
            return;
        }
        String m = msg == null || msg.trim().equalsIgnoreCase("null") ? "" : msg.trim();
        StaffDiscipline.Entry e = switch (kind) {
            case WARN -> disc.warn(p, target, rule, m);
            case DEPEX -> disc.depex(p, target, rule, m);
            case SUSPEND -> disc.suspend(p, target, rule, m);
        };
        if (e != null) {
            audit(p, "staff." + kindLabel(kind) + " " + nameOf(target) + " regola " + rule.code());
            String done = switch (kind) {
                case WARN -> "Hai dato un warn staff a " + nameOf(target);
                case DEPEX -> "Hai depexato " + nameOf(target) + ": non ha più il suo grado staff";
                case SUSPEND -> "Hai sospeso " + nameOf(target) + " per il tempo previsto dalla regola";
            };
            GuiMsg.send(plugin, p, "&a" + done + " (regola " + rule.code() + ").");
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
        } else {
            GuiMsg.send(plugin, p, "&cNon ho fatto niente: questa regola non si può applicare a questo staffer.");
        }
        back2(p, target);
    }

    // ------------------------------------------------------------------
    //  Pagina 2: elenco warn / depex / sospensioni (come la cronologia sanzioni: reset totale e shift+destro = cancella voce)
    // ------------------------------------------------------------------

    private void openDiscipline(Player p, UUID target, StaffDiscipline.Kind kind, int page) {
        StaffDiscipline disc = plugin.getStaffDiscipline();
        if (disc == null) {
            return;   // funzione non disponibile: niente messaggi in chat (R-CHAT)
        }
        Rules rules = plugin.getStaffRules();
        String icon = kind == StaffDiscipline.Kind.WARN ? "warn" : kind == StaffDiscipline.Kind.DEPEX ? "ban" : "mute";
        long now = System.currentTimeMillis();
        List<PRow> rows = new ArrayList<>();
        for (StaffDiscipline.Entry e : disc.entries(target, kind)) {
            boolean live = e.kind() == StaffDiscipline.Kind.SUSPEND && e.active() && e.until() > now;
            String color = kind == StaffDiscipline.Kind.WARN ? "&e" : kind == StaffDiscipline.Kind.DEPEX ? "&c" : "&6";
            List<String> lore = new ArrayList<>();
            Rules.Rule r = rules == null || e.ruleCode() == null ? null : rules.get(e.ruleCode());
            lore.add("&7regola: &f" + clean(e.ruleCode()) + (r == null || r.title() == null ? "" : " &8(" + clean(r.title()) + ")"));
            lore.add("&7da: &f" + (e.byName() == null || e.byName().isBlank() ? "sistema" : clean(e.byName())));
            lore.add("&7quando: &f" + date(e.ts()));
            if (e.kind() == StaffDiscipline.Kind.SUSPEND) {
                lore.add("&7durata: &f" + dur(e.durationMs()));
                if (live) {
                    lore.add("&7stato: &cin corso");
                    lore.add("&7fino al: &f" + date(e.until()));
                } else {
                    // R-STATO: da chi e quando (tolta a mano) oppure scaduta da sola
                    boolean byHand = e.endedByName() != null && !e.endedByName().isBlank();
                    lore.add("&7stato: &a" + (byHand ? "tolta" : "scaduta"));
                    if (byHand) {
                        lore.add("&7tolta da: &f" + clean(e.endedByName()));
                    }
                    if (e.endedAt() > 0) {
                        lore.add("&7" + (byHand ? "tolta il" : "scaduta il") + ": &f" + date(e.endedAt()));
                    }
                }
            }
            if (e.message() != null && !e.message().isBlank()) {
                lore.add("&7messaggio:");
                for (String line : wrap(clean(e.message()), LoreWrap.LIMIT)) {
                    lore.add("&f" + line);
                }
            }
            lore.add("");
            lore.add("&eclicca per eliminare (poi conferma)");
            ItemStack it = new ItemStack(Material.GLASS_PANE);   // invisibile: l'icona e' nel titolo
            ItemMeta meta = it.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
            meta.displayName(plugin.text(color + kindLabel(kind) + " &7- &f" + date(e.ts()) + (live ? " &c(in corso)" : "")));
            List<Component> l = new ArrayList<>();
            for (String line : lore) {
                l.add(line.isEmpty() ? plugin.color(" ") : plugin.text(line));
            }
            meta.lore(l);
            LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
            it.setItemMeta(meta);
            int ic = ProfileLists.iconIndex(icon);
            rows.add(new PRow(it, ic >= 0 ? ic : ProfileLists.iconIndex("other"), null, e.id()));
        }
        Popup s = new Popup();
        s.staff = p;
        s.title = kindPlural(kind) + " di " + nameOf(target);
        s.bar = kindPlural(kind);
        s.rows = rows;
        s.reset = true;
        s.buttonName = "&breset " + kindPlural(kind);
        s.buttonLore = List.of("&7azzera: &f" + kindPlural(kind), "", "&eclicca per resettare (poi conferma)");   // click normale, poi la conferma
        s.background = bg2(target);
        s.onBack = () -> {
            back2(p, target);
        };
        s.onButton = () -> {
            resetDiscipline(p, target, kind);
        };
        s.onRow = (key, click, pg) -> {
            if (click == ClickType.LEFT || click == ClickType.RIGHT) {
                deleteDiscipline(p, target, kind, key, pg);
            }
        };
        showPopup(s, page);
    }

    private void resetDiscipline(Player p, UUID target, StaffDiscipline.Kind kind) {
        if (!authorize(p, target, "sanctions", "undo") || !canAct(p, target)) {
            return;
        }
        plugin.getProfileUi().confirmOver(p, "Resettare tutti i " + kindPlural(kind) + " di " + nameOf(target) + "?", bgPopup(p, target, true), () -> {
            if (!p.isOnline()) {
                return;
            }
            StaffDiscipline disc = plugin.getStaffDiscipline();
            if (disc != null && authorize(p, target, "sanctions", "undo") && canAct(p, target)) {
                int n = disc.resetAll(target, kind);
                audit(p, "staff.reset " + kindPlural(kind) + " " + nameOf(target) + " (" + n + ")");
                GuiMsg.send(plugin, p, "&a" + kindPlural(kind) + " di " + nameOf(target) + " resettati (" + n + " voci)");
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
            }
            openDiscipline(p, target, kind, 0);
        }, () -> {
            openDiscipline(p, target, kind, 0);
        });
    }

    private void deleteDiscipline(Player p, UUID target, StaffDiscipline.Kind kind, String entryId, int page) {
        if (!authorize(p, target, "sanctions", "undo") || !canAct(p, target)) {
            return;
        }
        plugin.getProfileUi().confirmOver(p, "Eliminare questa voce (" + kindLabel(kind) + ")?", bgPopup(p, target, true), () -> {
            if (!p.isOnline()) {
                return;
            }
            StaffDiscipline disc = plugin.getStaffDiscipline();
            if (disc != null && authorize(p, target, "sanctions", "undo") && canAct(p, target)) {
                if (disc.removeEntry(target, entryId)) {
                    audit(p, "staff.delete " + kindLabel(kind) + " " + nameOf(target));
                    GuiMsg.send(plugin, p, "&aVoce eliminata dalla lista.");
                    plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
                }
            }
            openDiscipline(p, target, kind, page);
        }, () -> {
            openDiscipline(p, target, kind, page);
        });
    }

    // ------------------------------------------------------------------
    //  Pagina 2: tutor (lista degli staffer con le facce, come RulePopups.openList)
    // ------------------------------------------------------------------

    private void openTutor(Player p, UUID target, int page) {
        StaffDiscipline disc = plugin.getStaffDiscipline();
        if (disc == null) {
            return;   // funzione non disponibile: niente messaggi in chat (R-CHAT)
        }
        if (!canAct(p, target)) {
            return;
        }
        UUID current = disc.tutorOf(target);
        List<PRow> rows = new ArrayList<>();
        {
            ItemStack none = new ItemStack(Material.GLASS_PANE);   // invisibile: icona "other" nel titolo
            ItemMeta meta = none.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
            meta.displayName(plugin.text("&cnessun tutor"));
            meta.lore(List.of(plugin.text("&7tutor: &f" + (current == null ? "nessuno" : nameOf(current))),
                    plugin.color(" "), plugin.text("&eclicca per togliere")));
            LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
            none.setItemMeta(meta);
            rows.add(new PRow(none, ProfileLists.iconIndex("other"), null, "none"));
        }
        for (UUID id : staffers(target)) {
            boolean cur = id.equals(current);
            StaffRoles roles = plugin.getStaffRoles();
            String r = roles == null ? null : roles.roleOf(id);
            List<String> lore = new ArrayList<>();
            lore.add("&7grado: &f" + (r == null ? "nessuno" : roleLabel(r)));
            lore.add("&7allievi: &f" + disc.pupilsOf(id).size());
            lore.add("&7stato: " + (Bukkit.getPlayer(id) != null ? "&aonline" : "&8offline"));
            if (cur) {
                lore.add("&7tutor: &aattuale");
            } else {
                lore.add("");
                lore.add("&eclicca per sceglierlo");
            }
            rows.add(new PRow(pane((cur ? "&a" : "&f") + nameOf(id) + (cur ? " &a(attuale)" : ""), lore), -1, id, id.toString()));
        }
        Popup s = new Popup();
        s.staff = p;
        s.title = "tutor di " + nameOf(target);
        s.bar = "scegli tutor";
        s.rows = rows;
        s.reset = false;
        s.buttonName = "&einformazioni";
        s.buttonLore = List.of("&7tutor: &f" + (current == null ? "nessuno" : nameOf(current)));
        s.background = bg2(target);
        s.onBack = () -> {
            back2(p, target);
        };
        s.onButton = null;
        s.onRow = (key, click, pg) -> {
            if (click == ClickType.LEFT || click == ClickType.RIGHT || click == ClickType.SHIFT_LEFT) {
                pickTutor(p, target, key.equals("none") ? null : UUID.fromString(key), pg);
            }
        };
        showPopup(s, page);
    }

    private void pickTutor(Player p, UUID target, UUID tutor, int page) {
        if (!canAct(p, target)) {
            return;
        }
        String text = tutor == null ? "Togliere il tutor a " + nameOf(target) + "?"
                : "Assegnare " + nameOf(tutor) + " come tutor di " + nameOf(target) + "?";
        plugin.getProfileUi().confirmOver(p, text, bgPopup(p, target, false), () -> {
            if (!p.isOnline()) {
                return;
            }
            StaffDiscipline disc = plugin.getStaffDiscipline();
            if (disc != null && canAct(p, target)) {
                disc.setTutor(target, tutor, p);
                audit(p, "staff.tutor " + nameOf(target) + " -> " + (tutor == null ? "nessuno" : nameOf(tutor)));
                GuiMsg.send(plugin, p, tutor == null ? "&atutor di " + nameOf(target) + " tolto"
                        : "&a" + nameOf(tutor) + " ora e' il tutor di " + nameOf(target));
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
            }
            back2(p, target);
        }, () -> {
            openTutor(p, target, page);
        });
    }

    /** Staffer conosciuti (roles.yml: gradi e ruoli speciali, piu' OP e staff online), escluso uno; dal grado piu' alto. */
    private List<UUID> staffers(UUID exclude) {
        LinkedHashSet<UUID> ids = new LinkedHashSet<>();
        File f = new File(plugin.getDataFolder(), "roles.yml");
        if (f.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            for (String sec : List.of("roles", "special")) {
                ConfigurationSection cs = y.getConfigurationSection(sec);
                if (cs == null) {
                    continue;
                }
                for (String k : cs.getKeys(false)) {
                    try {
                        ids.add(UUID.fromString(k));
                    } catch (IllegalArgumentException ex) {
                        // chiave non valida: ignorata
                    }
                }
            }
        }
        for (OfflinePlayer op : Bukkit.getOperators()) {
            ids.add(op.getUniqueId());
        }
        for (Player on : Bukkit.getOnlinePlayers()) {
            ids.add(on.getUniqueId());
        }
        ids.remove(exclude);
        List<UUID> out = new ArrayList<>();
        Map<UUID, Integer> levels = new HashMap<>();
        for (UUID id : ids) {
            if (isStaff(id)) {
                out.add(id);
                levels.put(id, targetLevel(id));
            }
        }
        out.sort(Comparator.comparingInt((UUID id) -> -Math.min(Integer.MAX_VALUE - 1, levels.getOrDefault(id, 0)))
                .thenComparing((UUID id) -> nameOf(id).toLowerCase(Locale.ROOT)));
        return out;
    }

    // ------------------------------------------------------------------
    //  Pagina 2: ruoli (RoleGui con le frecce, come il pexa dello userprofile)
    // ------------------------------------------------------------------

    /** Aggiungi/modifica ruolo aggiuntivo: solo i ruoli speciali (toggle, conferma nel popup). */
    private void openSpecial(Player p, UUID target) {
        if (!canAct(p, target)) {
            return;
        }
        List<String> subs = subsOf(target);
        int start = subs.isEmpty() ? StaffRoles.SCALE.size() : StaffRoles.ORDER.indexOf(subs.get(0));
        plugin.getRoleGui().open(p, target, bg2(target), () -> {
            back2(p, target);
        }, StaffRoles.SCALE.size(), StaffRoles.ORDER.size(), start);
    }

    /** Promuovi/degrada: solo la scala, partendo dal grado attuale. */
    private void openPromote(Player p, UUID target) {
        if (!canAct(p, target)) {
            return;
        }
        StaffRoles roles = plugin.getStaffRoles();
        String r = roles == null ? null : roles.roleOf(target);
        int start = r == null ? 0 : Math.max(0, StaffRoles.SCALE.indexOf(r));
        plugin.getRoleGui().open(p, target, bg2(target), () -> {
            back2(p, target);
        }, 0, StaffRoles.SCALE.size(), start);
    }

    // ------------------------------------------------------------------
    //  Popup lista della pagina 2 (copia di ProfileLists / RulePopups: pannello 7x3 sopra la pagina scurita)
    // ------------------------------------------------------------------

    /** userprofile-28 (pulsante arancione col cestino in alto a destra = reset, font sp_popup) e userprofile-23 (pulsante arancione = info): solo pannello. */
    private static final String P_IMG_RESET = "\ue11b";
    private static final String P_FONT_RESET = "minecraft:sp_popup";
    private static final String P_IMG_INFO = "";
    private static final String P_FONT_INFO = "minecraft:userprofile2";
    private static final int P_IMG = -22;
    /** Avanzamento dichiarato del pannello (reale 169 - 7), come ProfileLists.ADV / RulePopups.DEF_ADV. */
    private static final int P_ADV = 162;
    private static final char P_ICON_BASE = '';
    private static final int P_ICON_ADV = 17;
    private static final int P_ICON_X0 = 15;
    private static final int P_ICON_STEP = 18;
    private static final char P_NAV = '';
    private static final char P_NAV_SH = '';
    private static final int P_NAV_CX = 96;
    private static final char P_BAR = '';
    private static final char P_BAR_SH = '';
    private static final String P_BAR_FONT = "minecraft:tiny3";
    private static final int P_BAR_CX = 95;
    private static final int P_BAR_MAX = 64;   // barra allargata (BAR_WIDTH.md)
    private static final int P_PER_PAGE = 21;
    private static final int[] P_X = {1, 2};
    private static final int[] P_BTN = {6, 7};
    private static final int P_PREV = 38;
    private static final int P_NEXT = 42;

    /** Riga: item (nome/lore), icona custom nel titolo (-1 = nessuna), testa 2D item del player (null = nessuna), chiave. */
    private record PRow(ItemStack item, int icon, UUID face, String key) {
    }

    private interface RowClick {
        void click(String key, ClickType click, int page);
    }

    private static final class PopupHolder implements InventoryHolder {
        private Inventory inventory;
        private Popup popup;
        /** Premuto X: la chiusura e' voluta (R-ESC). */
        private boolean chosen;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Popup {
        Player staff;
        String title;
        String bar;
        List<PRow> rows;
        boolean reset;
        String buttonName;
        List<String> buttonLore;
        Consumer<GuiTitle> background;
        Runnable onBack;
        Runnable onButton;
        RowClick onRow;
        int page;
        boolean refreshQueued;
        PopupHolder holder;
    }

    private static int pGridSlot(int i) {
        return 10 + (i / 7) * 9 + (i % 7);
    }

    private static int pPageCount(int n) {
        return Math.max(1, (n + P_PER_PAGE - 1) / P_PER_PAGE);
    }

    private void showPopup(Popup s, int page) {
        int pages = pPageCount(s.rows.size());
        s.page = Math.max(0, Math.min(page, pages - 1));
        PopupHolder h = new PopupHolder();
        h.popup = s;
        s.holder = h;
        h.inventory = Bukkit.createInventory(h, SIZE, popupTitle(s, pages));
        Inventory inv = h.inventory;
        String back = s.onBack != null ? "&cindietro" : "&cchiudi";
        for (int x : P_X) {
            inv.setItem(x, pane(back, List.of()));
        }
        for (int b : P_BTN) {
            inv.setItem(b, pane(s.buttonName, s.buttonLore));
        }
        inv.setItem(P_PREV, pane("&7pagina precedente", List.of()));
        inv.setItem(P_NEXT, pane("&7pagina successiva", List.of()));
        if (s.rows.isEmpty()) {
            inv.setItem(pGridSlot(10), pane("&7nessuna voce", List.of()));
        } else {
            for (int i = 0; i < P_PER_PAGE; i++) {
                int idx = s.page * P_PER_PAGE + i;
                if (idx >= s.rows.size()) {
                    break;
                }
                PRow r = s.rows.get(idx);
                inv.setItem(pGridSlot(i), popupRowItem(r));
            }
        }
        s.staff.openInventory(inv);
        requestFaces(s);
    }

    /** Item della voce: faccia = testa 2D piccola (item), icona = pane invisibile (icona nel titolo), altrimenti l'item. */
    private ItemStack popupRowItem(PRow r) {
        if (r.face() != null) {
            return Heads.head2dLike(r.face(), false, r.item());
        }
        return r.icon() >= 0 ? invisible(r.item()) : r.item().clone();
    }

    private Component popupTitle(Popup s, int pages) {
        GuiTitle g = new GuiTitle(plugin);
        if (s.background != null) {
            UserProfilePowers.drawDimmed(plugin, g, s.background);
        }
        g.at(-15, "&f" + (s.reset ? P_IMG_RESET : P_IMG_INFO), s.reset ? P_FONT_RESET : P_FONT_INFO, P_ADV);
        popupTexts(g, s, pages);
        if (s.background == null) {
            UserProfilePowers.topTitle(plugin, g, s.title);
        }
        // popup: nella barra in alto resta "STAFF nome", scurito dentro s.background (drawDimmedBackground)
        return g.build();
    }

    /** Icone delle righe, barra e numero pagina del popup lista (cursore 7 px indietro, dopo il pannello dichiarato). */
    private void popupTexts(GuiTitle g, Popup s, int pages) {
        for (int i = 0; i < P_PER_PAGE; i++) {
            int idx = s.page * P_PER_PAGE + i;
            if (idx >= s.rows.size()) {
                break;
            }
            PRow r = s.rows.get(idx);
            // le facce sono item (Heads.head2d, popupRowItem): nel titolo solo le icone custom
            if (r.face() == null && r.icon() >= 0) {
                // icone custom come ProfileLists.drawIcons (font per riga della griglia)
                int slot = pGridSlot(i);
                Component glyph = Component.text(String.valueOf((char) (P_ICON_BASE + r.icon())))
                        .font(Key.key("minecraft", "ico_r" + (slot / 9)))
                        .color(TextColor.color(0xFFFFFF))
                        .shadowColor(ShadowColor.none())
                        .decoration(TextDecoration.ITALIC, false);
                g.atComponent(P_ICON_X0 + P_ICON_STEP * (slot % 9) + P_IMG, glyph, P_ICON_ADV);
            }
        }
        popupBar(g, s.bar);
        popupNav(g, s.page + 1, pages);
    }

    /** Larghezza di un testo del font tiny3 (come ProfileLists.tinyAdvance). */
    private static int tinyAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            total += ch == ' ' ? 4 : (ch == 'i' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static String letters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && Character.isLetterOrDigit(ch) ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    /** Testo nella barra grigia in alto (copia di ProfileLists.barText). */
    private void popupBar(GuiTitle g, String raw) {
        StringBuilder safe = new StringBuilder();
        for (char ch : (raw == null ? "" : raw).toCharArray()) {
            safe.append(ch < 128 && Character.isLetterOrDigit(ch) ? ch : ' ');
        }
        String text = safe.toString().replaceAll(" +", " ").trim();
        while (tinyAdvance(text) > P_BAR_MAX && text.length() > 1) {
            text = text.substring(0, text.length() - 1).trim();
        }
        if (text.isEmpty()) {
            return;
        }
        int st = P_BAR_CX - Math.max(0, tinyAdvance(text) - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            g.at(st + off + 1 + P_IMG, GuiTitle.shadowCode(plugin) + letters(w, P_BAR_SH), P_BAR_FONT, wa);
            g.at(st + off + P_IMG, "&f" + letters(w, P_BAR), P_BAR_FONT, wa);
            off += wa + 4;
        }
    }

    /** Numero pagina tra le frecce (copia di ProfileLists.navText). */
    private void popupNav(GuiTitle g, int page, int pages) {
        String plain = page + "/" + pages;
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (P_NAV + o));
            sh.append((char) (P_NAV_SH + o));
        }
        int adv = plain.length() * 6;
        int start = P_NAV_CX - (adv - 1) / 2;
        g.at(start + 1 + P_IMG, GuiTitle.shadowCode(plugin) + sh, "", adv);
        g.at(start + P_IMG, "&f" + n, "", adv);
    }

    /** Pane trasparente con nome e lore dell'item (l'icona e' nel titolo). */
    private ItemStack invisible(ItemStack src) {
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        ItemMeta sm = src.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        if (sm != null) {
            meta.displayName(sm.displayName());
            meta.lore(sm.lore());
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    /** Skin delle teste della pagina non ancora note: a ogni profilo pronto aggiorna gli item (coalescendo), come RulePopups.requestFaces. */
    private void requestFaces(Popup s) {
        for (int i = 0; i < P_PER_PAGE; i++) {
            int idx = s.page * P_PER_PAGE + i;
            if (idx >= s.rows.size()) {
                break;
            }
            UUID f = s.rows.get(idx).face();
            if (f != null) {
                Heads.whenReady(f, () -> {
                    queuePopupRefresh(s);
                });
            }
        }
    }

    private void queuePopupRefresh(Popup s) {
        if (s.refreshQueued) {
            return;
        }
        s.refreshQueued = true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            s.refreshQueued = false;
            Player p = s.staff;
            if (p == null || !p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != s.holder) {
                return;
            }
            // le teste sono item: si aggiornano al volo, senza riaprire l'inventario
            Inventory inv = s.holder.inventory;
            for (int i = 0; i < P_PER_PAGE; i++) {
                int idx = s.page * P_PER_PAGE + i;
                if (idx >= s.rows.size()) {
                    break;
                }
                PRow r = s.rows.get(idx);
                if (r.face() != null) {
                    inv.setItem(pGridSlot(i), popupRowItem(r));
                }
            }
        }, 5L);
    }

    private static boolean in(int[] arr, int slot) {
        for (int a : arr) {
            if (a == slot) {
                return true;
            }
        }
        return false;
    }

    private void popupClick(InventoryClickEvent event, PopupHolder ph) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p) || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        Popup s = ph.popup;
        int slot = event.getRawSlot();
        if (in(P_X, slot)) {
            plugin.guiClick(p);
            ph.chosen = true;
            Runnable back = s.onBack;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (back != null) {
                    back.run();
                } else {
                    p.closeInventory();
                }
            });
            return;
        }
        if (in(P_BTN, slot)) {
            ClickType bc = event.getClick();
            boolean drop = bc == ClickType.DROP || bc == ClickType.CONTROL_DROP;
            // pulsante reset: click normale, poi la conferma; shift+destro non fa niente
            if (drop) {
                return;
            }
            if (s.onButton != null) {
                plugin.guiClick(p);
                Runnable btn = s.onButton;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    btn.run();
                });
            }
            return;
        }
        if (slot == P_PREV || slot == P_NEXT) {
            plugin.guiClick(p);
            int pages = pPageCount(s.rows.size());
            int np = Math.max(0, Math.min(s.page + (slot == P_NEXT ? 1 : -1), pages - 1));
            if (np != s.page) {
                // il numero pagina e' nel titolo: serve un inventario nuovo
                Bukkit.getScheduler().runTask(plugin, () -> {
                    showPopup(s, np);
                });
            }
            return;
        }
        for (int i = 0; i < P_PER_PAGE; i++) {
            if (pGridSlot(i) != slot) {
                continue;
            }
            int idx = s.page * P_PER_PAGE + i;
            if (idx >= s.rows.size() || s.onRow == null) {
                return;
            }
            String key = s.rows.get(idx).key();
            ClickType click = event.getClick();
            int page = s.page;
            RowClick rc = s.onRow;
            plugin.guiClick(p);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) {
                    rc.click(key, click, page);
                }
            });
            return;
        }
    }
}
