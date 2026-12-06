package it.blockmania;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

/**
 * INFO TURNI: TERZA pagina dello STAFFPROFILE (ONDATA 4 punto 5; prima era la pagina 2 della staffboard). Si apre con
 * {@link #openFromProfile(Player, UUID, Runnable)}. Oltre a 7 e 30 giorni c'e' il totale di sempre (lore degli item ore: la casella
 * grafica per il totale e' DA COLLEGARE, serve la grafica di Davide) e il popup ARCHIVIO (un item per giorno salvato, click = turni
 * di quel giorno in sola lettura via ShiftsGui.openArchive). (il vecchio open dalla staffboard e' stato rimosso).
 * <p>
 * (storico) INFO TURNI (staffboard pagina 2, ex "in lavorazione"). Grafica: maniablock5/docs/ONDATA3_davide.md sezione (d), approvata da Dennis.
 * <p>
 * Per lo staffer scelto: ore di turno e ore di pausa degli ultimi 7 e 30 giorni (caselle numero), barra lunga a 28 segmenti
 * (mezze ore) con il colore del livello della settimana rispetto al minimo settimanale (config turni.minimo-settimanale, 14):
 * il minimo e' NASCOSTO allo staffer (nel tooltip della barra solo percentuale, ore fatte e pausa; l'admin vede anche il minimo),
 * e le 6 fasce da 2 ore con le ore lavorate (la piu' alta in oro). Le ore sono quelle di {@link Shifts} (turno meno pause).
 * <p>
 * Admin (da admin in su, piu' OP): possono vedere i turni di tutti; click sinistro sulla testa = staffer successivo, destro = precedente.
 * Gli altri vedono solo i propri.
 * <p>
 * Soglie dei colori (config turni.soglie.*, ore da cui parte il livello): rosso 4, arancione 7, giallo 10, verde-chiaro 12, verde 14,
 * turchese 14.5, azzurro 16, viola 18, oro 20 (sotto "rosso" = rosso scuro). Oltre il verde la barra e' sempre piena (28 segmenti)
 * con le texture dei livelli speciali (fase dell'effetto fissata all'apertura: la barra non si anima senza riaprire il titolo).
 * <p>
 * Contratto di Shifts (Andrea5): Shifts.of(plugin), workedHours(u, days), pauseHours(u, days), hoursBySlot(u, days) (6 fasce nell'ordine
 * 10-12, 13-15, 15-17, 17-19, 20-22, 22-24), weeklyHours(u), onPause(u).
 * <p>
 * Registrazione: la crea StaffBoard (start()/stop() chiamati da StaffBoard.start()/stop()).
 */
public final class InfoTurniGui implements Listener {

    // ---------- pack ----------
    private static final int SIZE = 54;
    private static final int IMG = -22;
    private static final String BG = "\ue144";   // ONDATA 4: staffprofile-pg3 (adv reale 186)
    private static final String BG_FONT = "minecraft:staffprofile_pg3";
    private static final int IMG_ADV = 179;      // avanzamento dichiarato (reale 186 - 7), come le altre GUI
    private static final String SEG_FONT = "minecraft:turni_seg";
    private static final int SEG_X = 25;         // primo segmento, passo 5, 28 segmenti
    private static final int SEG_N = 28;
    private static final int SEG_ADV = 5;

    /**
     * ONDATA 4 (staffprofile_pg3): caselle valore {x, y, w, h} (interno) disegnate pixel a pixel con drawPixelNumber (le altezze non
     * coincidono piu' con nessun font di riga). Indice [riga: 0 turno, 1 pausa][colonna: 0 = 7G, 1 = 30G]; SEMPRE = INFO_TOTAL_BOXES.
     */
    private static final int[][][] STAT_BOXES = {
            {{73, 62, 30, 9}, {107, 62, 30, 9}},
            {{73, 75, 30, 9}, {107, 75, 30, 9}}};
    /** Numero pagina "3/3" (font pagnum, U+E132, advance reale 105) quando si arriva dallo staffprofile. */
    private static final String PAGNUM_FONT = "minecraft:pagnum";
    private static final String PAGNUM_3_3 = "\ue132";
    private static final int PAGNUM_REAL = 105;
    /** Caselle delle fasce: x = 16 + 27k, y 133 (interno 22x10). Le cifre qui non hanno un font alla quota giusta: pixel a pixel. */
    private static final int FASCIA_X0 = 16;
    private static final int FASCIA_STEP = 27;
    private static final int FASCIA_Y = 133;
    private static final int FASCIA_W = 22;
    private static final int FASCIA_H = 10;
    private static final String[] FASCE = {"10-12", "13-15", "15-17", "17-19", "20-22", "22-24"};

    /** Numero pagina "n/tot" (come la staffboard: tiny5 U+F700, ombra U+F710, centro 94). */
    private static final String NAV_FONT = "minecraft:tiny5";
    private static final char NAV = '';
    private static final char NAV_SH = '';
    private static final int NAV_CX = 94;

    private static final int GOLD = 0xFFD23C;
    private static final int WHITE = 0xFFFFFF;
    private static final int SHADOW = 0x444444;

    // ---------- slot ----------
    private static final int[] S_CLOSE = {0, 1};
    private static final int[] S_PREV = {2};
    private static final int[] S_BAR_HEAD = {3, 4, 5};
    private static final int[] S_NEXT = {6};
    private static final int[] S_INFO = {7, 8};
    private static final int S_HEAD = 9;
    private static final int[] S_HEAD_REST = {10, 18, 19};
    /** Righe 1 e 2 (y51..86), colonne 2..8: ore di turno / ore di pausa. */
    private static final int[] S_WORK = {11, 12, 13, 14, 15, 16, 17};
    private static final int[] S_PAUSE = {20, 21, 22, 23, 24, 25, 26};
    /** Riga 3 (y87..102), colonne 0..8: tooltip della barra. */
    private static final int[] S_BAR = {27, 28, 29, 30, 31, 32, 33, 34, 35};
    /** Fascia k: colonna sotto il centro della cella (x 29, 56, 83, 110, 137, 164), righe 4 e 5. */
    private static final int[] FASCIA_COL = {0, 2, 3, 5, 6, 8};

    private static final long REDRAW_MS = 30_000L;

    // ---------- livelli ----------
    private static final String[] LEVEL_NAME = {"rosso scuro", "rosso", "arancione", "giallo", "verde chiaro", "verde",
            "turchese", "azzurro", "viola", "oro"};
    private static final String[] LEVEL_HEX = {"9b1c31", "df4249", "df9c42", "ffcd28", "9be36b", "44a521",
            "2fe0c8", "5ac8fa", "b04ee4", "ffd23c"};
    private static final int FIRST_SPECIAL = 6;

    // ---------- cifre 3x6 (cifra_b_*: # bianco, s ombra) per le caselle delle fasce ----------
    private static final String[][] DIGITS = {
            {"###", "#s#", "#.#", "#.#", "###", "sss"},
            {".#.", "##.", "s#.", ".#.", "###", "sss"},
            {"###", "ss#", "###", "#ss", "###", "sss"},
            {"###", "ss#", ".##", ".s#", "###", "sss"},
            {"#.#", "#.#", "###", "ss#", "..#", "..s"},
            {"###", "#ss", "###", "ss#", "###", "sss"},
            {"###", "#ss", "###", "#s#", "###", "sss"},
            {"###", "ss#", "..#", ".#s", ".#.", ".s."},
            {"###", "#s#", "###", "#s#", "###", "sss"},
            {"###", "#s#", "###", "ss#", "###", "sss"}};
    private static final String[] COLON = {".", "#", "s", "#", "s", "."};

    private static final Key PXF = Key.key("minecraft", "pxall");

    // ==================================================================
    //  Stato
    // ==================================================================

    /** back != null = aperta dallo staffprofile (pagina 3/3): X e freccia indietro tornano li'. */
    private record Ctx(int boardPages, IntConsumer boardPage, Runnable back) {
    }

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        UUID target;
        Ctx ctx;
        boolean admin;
        boolean dead;
        boolean popup;     // popup ARCHIVIO
        int reopens;
        int phase;         // fase dell'effetto dei livelli speciali (fissata all'apertura)
        String sig = "";
        long openedAt;
        final Map<Integer, Runnable> actions = new HashMap<>();
        final Map<Integer, Runnable> rightActions = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** Numeri dello staffer scelto (da Shifts). */
    private record Data(double work7, double work30, double pause7, double pause30, double[] slots7, double[] slots30,
                        double week, double minimum, boolean onPause, double workAll, double pauseAll) {
        String sig() {
            return Math.round(work7 * 60) + "," + Math.round(work30 * 60) + "," + Math.round(pause7 * 60) + "," + Math.round(pause30 * 60)
                    + "," + Math.round(week * 60) + "," + onPause + "," + Math.round(workAll * 60) + "," + Math.round(pauseAll * 60);
        }
    }

    private final BlockMania plugin;
    private BukkitTask task;

    public InfoTurniGui(BlockMania plugin) {
        this.plugin = plugin;
    }

    /** Registra gli eventi e avvia l'aggiornamento (ogni 5 secondi: lore al volo, titolo nuovo al massimo ogni 30 secondi). */
    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h && !h.popup) {
                    refresh(p, h);
                }
            }
        }, 100L, 100L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    // ==================================================================
    //  Apertura
    // ==================================================================

    /**
     * Apre INFO TURNI come terza pagina dello staffprofile di target (chi non e' admin vede solo i propri turni). back = torna
     * allo staffprofile (X e freccia "pagina precedente").
     */
    public void openFromProfile(Player viewer, UUID target, Runnable back) {
        open(viewer, target, new Ctx(3, null, back));
    }

    private boolean fromProfile(Ctx ctx) {
        return ctx.back() != null;
    }

    private Holder open(Player viewer, UUID target, Ctx ctx) {
        boolean admin = canSeeAll(viewer);
        UUID t = admin && target != null ? target : viewer.getUniqueId();
        Data d = data(t);
        Holder h = new Holder();
        h.target = t;
        h.ctx = ctx;
        h.admin = admin;
        h.phase = (int) ((System.currentTimeMillis() / 150L) % 5);
        h.sig = d.sig();
        h.openedAt = System.currentTimeMillis();
        h.inventory = Bukkit.createInventory(h, SIZE, title(h, d));
        fill(viewer, h, d);
        Heads.whenReady(t, () -> {
            if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder() == h) {
                fill(viewer, h, data(t));
            }
        });
        viewer.openInventory(h.inventory);
        return h;
    }

    private void refresh(Player p, Holder h) {
        if (!canSeeAll(p) && !h.target.equals(p.getUniqueId())) {
            p.closeInventory();
            return;
        }
        Data d = data(h.target);
        if (!d.sig().equals(h.sig) && System.currentTimeMillis() - h.openedAt >= REDRAW_MS) {
            open(p, h.target, h.ctx);   // numeri cambiati: titolo nuovo
            return;
        }
        fill(p, h, d);
    }

    /** Admin o piu' (OP incluso): vede i turni di tutti (stessa regola di StaffBoard.isOwner). */
    private boolean canSeeAll(Player p) {
        if (p.isOp()) {
            return true;
        }
        AdminCommand a = plugin.getAdminCommand();
        return a != null && a.level(p) >= a.levelOfRole("admin");
    }

    private Data data(UUID u) {
        Shifts s = Shifts.of(plugin);
        double[] s7 = fixSlots(s.hoursBySlot(u, 7));
        double[] s30 = fixSlots(s.hoursBySlot(u, 30));
        return new Data(s.workedHours(u, 7), s.workedHours(u, 30), s.pauseHours(u, 7), s.pauseHours(u, 30), s7, s30,
                s.weeklyHours(u), minimum(), s.onPause(u), s.totalWorkedHours(u), s.totalPauseHours(u));
    }

    private static double[] fixSlots(double[] in) {
        double[] out = new double[FASCE.length];
        if (in != null) {
            System.arraycopy(in, 0, out, 0, Math.min(in.length, out.length));
        }
        return out;
    }

    /** Minimo settimanale (config turni.minimo-settimanale, 14): nascosto allo staffer. */
    private double minimum() {
        return Math.max(0.5, plugin.getConfig().getDouble("turni.minimo-settimanale", 14.0));
    }

    // ==================================================================
    //  Staffer (frecce dell'admin)
    // ==================================================================

    /** Staffer in ordine alfabetico (grado staff o ruolo speciale), piu' chi guarda. */
    private List<UUID> staffList(Player viewer) {
        List<UUID> out = new ArrayList<>();
        StaffRoles roles = plugin.getStaffRoles();
        if (roles != null) {
            for (UUID id : roles.knownStaff()) {
                if (roles.roleOf(id) != null || !roles.specialsOf(id).isEmpty()) {
                    out.add(id);
                }
            }
        }
        if (!out.contains(viewer.getUniqueId())) {
            out.add(viewer.getUniqueId());
        }
        out.sort(Comparator.comparing((UUID id) -> UserProfilePowers.nameOf(id).toLowerCase(Locale.ROOT)));
        return out;
    }

    private void step(Player viewer, Holder h, int delta) {
        List<UUID> list = staffList(viewer);
        int i = list.indexOf(h.target);
        int n = list.size();
        UUID next = list.get(((i < 0 ? 0 : i) + delta % n + n) % n);
        open(viewer, next, h.ctx);
    }

    // ==================================================================
    //  Titolo
    // ==================================================================

    private Component title(Holder h, Data d) {
        GuiTitle g = new GuiTitle(plugin);
        draw(g, h, d, 0);
        return g.build();
    }

    /** dx = 0 nel titolo normale (immagine a advance 179), 7 nello sfondo da scurire sotto un popup (advance reale 186): stessa posizione al pixel. */
    private void draw(GuiTitle g, Holder h, Data d, int dx) {
        g.at(-15, "&f" + BG, BG_FONT, dx == 0 ? IMG_ADV : 186);
        if (dx == 0) {
            UserProfilePowers.topTitle(plugin, g, "info turni");
        } else {
            UserProfilePowers.topTitleDim(plugin, g, "info turni");
            UserProfilePowers.invVariant(g, UserProfilePowers.INV_HIGH);
        }
        if (fromProfile(h.ctx)) {
            // "3/3" del pack (overlay 256x256): titolo normale a -22, sfondo dei popup a -15, sempre advance reale
            g.at(dx == 0 ? -15 - 7 : -15, "&f" + PAGNUM_3_3, PAGNUM_FONT, PAGNUM_REAL);
        } else {
            navText(g, 2, Math.max(2, h.ctx.boardPages()), dx);
        }

        // statistiche: ore di turno (riga 0) e di pausa (riga 1): 7G, 30G (STAT_BOXES) e SEMPRE (INFO_TOTAL_BOXES)
        double[][] stats = {{d.work7(), d.work30(), d.workAll()}, {d.pause7(), d.pause30(), d.pauseAll()}};
        int[][] tot = Ondata4Glyphs.INFO_TOTAL_BOXES;
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 2; c++) {
                int[] bx = STAT_BOXES[r][c];
                drawPixelNumber(g, clockShort(stats[r][c]), bx[0], bx[1], bx[2], bx[3], WHITE, dx);
            }
            if (tot != null && tot.length > r) {
                drawPixelNumber(g, clockShort(stats[r][2]), tot[r][0], tot[r][1], tot[r][2], tot[r][3], WHITE, dx);
            }
        }

        // barra: un glifo per ogni mezz'ora fatta, tutti del colore del livello; livelli speciali = barra piena
        int lv = levelOf(d.week());
        int segs = lv >= FIRST_SPECIAL ? SEG_N : Math.max(0, Math.min(SEG_N, (int) Math.floor(d.week() * 2 + 1e-9)));
        if (segs > 0) {
            char gl = lv < FIRST_SPECIAL ? (char) ('' + lv) : (char) ('' + 5 * (lv - FIRST_SPECIAL) + h.phase);
            g.at(SEG_X + IMG + dx, "&f" + String.valueOf(gl).repeat(segs), SEG_FONT, SEG_ADV * segs);
        }

        // fasce (ultimi 30 giorni): la piu' alta (se > 0) in oro
        int best = bestSlot(d.slots30());
        for (int k = 0; k < FASCE.length; k++) {
            drawPixelNumber(g, clockShort(d.slots30()[k]), FASCIA_X0 + FASCIA_STEP * k, FASCIA_Y, FASCIA_W, FASCIA_H, k == best ? GOLD : WHITE, dx);
        }
    }

    private static int bestSlot(double[] v) {
        int best = -1;
        double max = 0;
        for (int k = 0; k < v.length; k++) {
            if (v[k] > max + 1e-9) {
                max = v[k];
                best = k;
            }
        }
        return best;
    }

    /** Indice del livello (0..9) per le ore della settimana: soglie in config turni.soglie.*. */
    private int levelOf(double week) {
        if (week >= th("oro", 20)) {
            return 9;
        }
        if (week >= th("viola", 18)) {
            return 8;
        }
        if (week >= th("azzurro", 16)) {
            return 7;
        }
        if (week >= th("turchese", 14.5)) {
            return 6;
        }
        if (week >= th("verde", 14)) {
            return 5;
        }
        if (week >= th("verde-chiaro", 12)) {
            return 4;
        }
        if (week >= th("giallo", 10)) {
            return 3;
        }
        if (week >= th("arancione", 7)) {
            return 2;
        }
        return week >= th("rosso", 4) ? 1 : 0;
    }

    private double th(String key, double def) {
        return plugin.getConfig().getDouble("turni.soglie." + key, def);
    }

    // ---------- numeri ----------

    /** Ore come HH:MM (minuti arrotondati). */
    private static String clock(double hours) {
        long m = Math.max(0, Math.round(hours * 60));
        return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60);
    }

    /** Ore come H:MM (caselle delle fasce). */
    private static String clockShort(double hours) {
        long m = Math.max(0, Math.round(hours * 60));
        return String.format(Locale.ROOT, "%d:%02d", m / 60, m % 60);
    }

    /** Avanzamento reale: cifre 4, ":" 2 (ultimo px compreso). */
    private static int clockAdvance(String text) {
        int a = 0;
        for (char ch : text.toCharArray()) {
            a += ch == ':' ? 2 : 4;
        }
        return a;
    }

    /** Numero pixel a pixel (cifre 3x6 di cifra_b_*, ombra #444444), centrato nella casella interna; y = casella + 2. */
    private void drawPixelNumber(GuiTitle g, String text, int boxX, int boxY, int boxW, int boxH, int rgb, int dx) {
        int width = Math.max(0, clockAdvance(text) - 1);
        if (width == 0) {
            return;
        }
        int x0 = boxX + (boxW - width) / 2;
        int y0 = boxY + (boxH - 6) / 2;
        for (int row = 0; row < 6; row++) {
            char[] line = new char[width];
            java.util.Arrays.fill(line, '.');
            int cx = 0;
            for (char ch : text.toCharArray()) {
                String[] pat = ch == ':' ? COLON : ch >= '0' && ch <= '9' ? DIGITS[ch - '0'] : null;
                int w = ch == ':' ? 1 : 3;
                if (pat != null) {
                    for (int i = 0; i < w && cx + i < width; i++) {
                        line[cx + i] = pat[row].charAt(i);
                    }
                }
                cx += w + 1;
            }
            int i = 0;
            while (i < width) {
                char c = line[i];
                if (c == '.') {
                    i++;
                    continue;
                }
                int run = 1;
                while (i + run < width && line[i + run] == c) {
                    run++;
                }
                g.atComponent(x0 + i + IMG + dx, pxGlyph(pxRun(y0 + row, run), c == '#' ? rgb : SHADOW), run);
                i += run;
            }
        }
    }

    /** Run di n pixel 1x1 alla riga y dell'immagine (font pxall, come StaffProfileGui.px1). */
    private static String pxRun(int y, int n) {
        StringBuilder b = new StringBuilder(n * 2);
        for (int i = 0; i < n; i++) {
            b.append((char) (0xF000 + y)).append('');
        }
        return b.toString();
    }

    private static Component pxGlyph(String text, int rgb) {
        return Component.text(text).font(PXF).color(TextColor.color(rgb)).shadowColor(ShadowColor.none())
                .decoration(TextDecoration.ITALIC, false);
    }

    /** Numero pagina "n/tot" centrato (cifre e "/" da 6 px), come StaffBoard.navText. */
    private void navText(GuiTitle g, int page, int pages, int dx) {
        String plain = Math.max(1, page) + "/" + Math.max(1, pages);
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (NAV + o));
            sh.append((char) (NAV_SH + o));
        }
        int adv = plain.length() * 6;
        int start = NAV_CX - (adv - 1) / 2;
        g.at(start + 1 + IMG + dx, GuiTitle.shadowCode(plugin) + sh, NAV_FONT, adv);
        g.at(start + IMG + dx, "&f" + n, NAV_FONT, adv);
    }

    // ==================================================================
    //  Item
    // ==================================================================

    private void fill(Player viewer, Holder h, Data d) {
        h.actions.clear();
        h.rightActions.clear();
        Ctx ctx = h.ctx;
        String name = UserProfilePowers.nameOf(h.target);
        boolean prof = fromProfile(ctx);
        int pages = prof ? 3 : Math.max(2, ctx.boardPages());
        int curPage = prof ? 3 : 2;
        String pgLore = "&7pagina: &f" + curPage + "&8/&f" + pages;

        if (prof) {
            put(h, S_CLOSE, pane("&cindietro", List.of()), ctx.back());
            put(h, S_PREV, pane("&epagina precedente", List.of(pgLore)), ctx.back());
            put(h, S_NEXT, pane("&8pagina successiva", List.of(pgLore)), null);
        } else {
            put(h, S_CLOSE, pane("&cindietro", List.of()), () -> ctx.boardPage().accept(1));
            put(h, S_PREV, pane("&epagina precedente", List.of(pgLore)), () -> ctx.boardPage().accept(0));
            boolean hasNext = pages > 2;
            put(h, S_NEXT, pane(hasNext ? "&epagina successiva" : "&8pagina successiva", List.of(pgLore)),
                    hasNext ? () -> ctx.boardPage().accept(2) : null);
        }
        put(h, S_BAR_HEAD, pane("&finfo turni", List.of(pgLore)), null);
        // archivio (popup): giorni salvati a mezzanotte; icona grafica DA COLLEGARE (qui resta l'area dell'ex "informazioni")
        int nDays = archiveDays().size();
        List<String> archLore = List.of(
                "&7giorni salvati: &f" + nDays,
                "&7pausa in corso: &f" + (d.onPause() ? "si" : "no"),
                "",
                "&eclicca per aprire");
        // ONDATA 4: il pulsante arancione (colonne 7+8) ha l'icona scatola (archivio_icona) sullo slot 7, pane invisibile sull'8
        put(h, new int[]{S_INFO[0]}, icon(Ondata4Glyphs.ARCHIVE_ICON_MODEL, "&6archivio turni", archLore), () -> openArchive(viewer, h, 0));
        put(h, new int[]{S_INFO[1]}, pane("&6archivio turni", archLore), () -> openArchive(viewer, h, 0));

        // testa: l'admin scorre gli staffer (sinistro successivo, destro precedente)
        List<String> hl = new ArrayList<>();
        hl.add("&7staffer: &f" + name);
        boolean stepping = h.admin && !prof;   // dallo staffprofile lo staffer e' quello del profilo: niente scorrimento
        if (stepping) {
            List<UUID> list = staffList(viewer);
            hl.add("&7staffer: &f" + (list.indexOf(h.target) + 1) + "&8/&f" + list.size());
            hl.add("");
            hl.add("&esinistro successivo &8| &edestro precedente");
        }
        Runnable next = stepping ? () -> step(viewer, h, 1) : null;
        Runnable prev = stepping ? () -> step(viewer, h, -1) : null;
        h.inventory.setItem(S_HEAD, Heads.head2d(h.target, true, plugin.text("&f" + name), lore(hl)));
        if (next != null) {
            h.actions.put(S_HEAD, next);
            h.rightActions.put(S_HEAD, prev);
        }
        put(h, S_HEAD_REST, pane("&f" + name, hl), next);
        if (prev != null) {
            for (int s : S_HEAD_REST) {
                h.rightActions.put(s, prev);
            }
        }

        // statistiche
        put(h, S_WORK, pane("&eore di turno", List.of(
                "&7ultimi 7 giorni: &f" + clock(d.work7()),
                "&7ultimi 30 giorni: &f" + clock(d.work30()),
                "&7di sempre: &f" + clock(d.workAll()))), null);
        put(h, S_PAUSE, pane("&eore di pausa", List.of(
                "&7ultimi 7 giorni: &f" + clock(d.pause7()),
                "&7ultimi 30 giorni: &f" + clock(d.pause30()),
                "&7di sempre: &f" + clock(d.pauseAll()))), null);

        // barra: percentuale, ore fatte (il minimo solo all'admin), pausa totale
        put(h, S_BAR, pane("&fsettimana", barLore(h, d)), null);

        // fasce
        int best = bestSlot(d.slots30());
        for (int k = 0; k < FASCE.length; k++) {
            List<String> fl = new ArrayList<>();
            fl.add("&7ultimi 7 giorni: &f" + clock(d.slots7()[k]));
            fl.add("&7ultimi 30 giorni: &f" + clock(d.slots30()[k]));
            if (k == best) {
                fl.add("");
                fl.add("&6fascia piu' lavorata");
            }
            ItemStack it = pane((k == best ? "&6" : "&e") + "fascia " + FASCE[k], fl);
            int col = FASCIA_COL[k];
            put(h, new int[]{36 + col, 45 + col}, it, null);
        }
    }

    private List<String> barLore(Holder h, Data d) {
        int pct = (int) Math.round(d.week() / d.minimum() * 100.0);
        int lv = levelOf(d.week());
        List<String> l = new ArrayList<>();
        l.add("&7settimana: &f" + pct + "%");
        if (h.admin) {
            l.add("&7ore fatte su &f" + clock(d.minimum()) + "&7: &f" + clock(d.week()));
            l.add("&7livello: &#" + LEVEL_HEX[lv] + LEVEL_NAME[lv]);
        } else {
            l.add("&7ore fatte: &f" + clock(d.week()));
        }
        l.add("&7pausa totale: &f" + clock(d.pause7()));
        l.add("&7ore di sempre: &f" + clock(d.workAll()));
        if (d.onPause()) {
            l.add("");
            l.add("&6in pausa adesso");
        }
        return l;
    }

    private void put(Holder h, int[] slots, ItemStack stack, Runnable action) {
        for (int s : slots) {
            h.inventory.setItem(s, stack);
            if (action != null) {
                h.actions.put(s, action);
            } else {
                h.actions.remove(s);
            }
        }
    }

    /** Pane invisibile (le grafiche sono nel titolo), come StaffBoard.pane. */
    private ItemStack pane(String name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(LoreWrap.name(name)));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(lore(lore));
        }
        stack.setItemMeta(meta);
        return stack;
    }

    private List<Component> lore(List<String> raw) {
        List<Component> out = new ArrayList<>();
        for (String line : LoreWrap.wrap(raw)) {
            out.add(line == null || line.isBlank() ? plugin.color(" ") : plugin.text(line));
        }
        return out;
    }

    // ==================================================================
    //  Popup ARCHIVIO (stesso pannello lista degli altri popup: userprofile3 U+E119, sopra la pagina scurita)
    // ==================================================================

    private static final String L_IMAGE = "";
    private static final String L_FONT = "minecraft:userprofile3";
    private static final int L_ADV = 162;
    private static final int L_NAV_CX = 96;
    private static final char L_NAV = '';
    private static final char L_NAV_SH = '';
    private static final String L_BAR_FONT = "minecraft:tiny3";
    private static final int L_BAR_CX = 95;
    private static final char BAR_BASE = '';
    private static final char BAR_SHADOW = '';
    private static final int L_PER_PAGE = 21;
    private static final int[] L_X = {1, 2};
    private static final int L_PREV = 38;
    private static final int L_NEXT = 42;
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Giorni archiviati (piu' recente per primo). Contratto Shifts (Andrea6): List<LocalDate> archiveDays(). */
    private List<LocalDate> archiveDays() {
        List<LocalDate> out = new ArrayList<>();
        List<LocalDate> raw = Shifts.of(plugin).archiveDays();
        if (raw != null) {
            out.addAll(raw);
        }
        out.sort(Comparator.reverseOrder());
        return out;
    }

    /** Apre il popup ARCHIVIO sopra la pagina base (scurita, titolo identico). */
    private void openArchive(Player viewer, Holder base, int page) {
        List<LocalDate> days = archiveDays();
        int pages = Math.max(1, (days.size() + L_PER_PAGE - 1) / L_PER_PAGE);
        int cur = Math.max(0, Math.min(page, pages - 1));
        Data d = data(base.target);
        Holder h = new Holder();
        h.popup = true;
        h.target = base.target;
        h.ctx = base.ctx;
        h.admin = base.admin;
        h.phase = base.phase;
        GuiTitle g = new GuiTitle(plugin);
        UserProfilePowers.drawDimmed(plugin, g, gg -> draw(gg, base, d, 7));
        g.at(-15, "&f" + L_IMAGE, L_FONT, L_ADV);
        barText(g, "ARCHIVIO");   // ONDATA 4: la barra del popup dice ARCHIVIO (lettere a y38)
        popupNav(g, cur + 1, pages);
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());

        put(h, L_X, pane("&cindietro", List.of()), () -> open(viewer, base.target, base.ctx));
        String pgLore = "&7pagina: &f" + (cur + 1) + "&8/&f" + pages;
        put(h, new int[]{L_PREV}, pane("&7pagina precedente", List.of(pgLore)), cur > 0 ? () -> openArchive(viewer, base, cur - 1) : null);
        put(h, new int[]{L_NEXT}, pane("&7pagina successiva", List.of(pgLore)), cur < pages - 1 ? () -> openArchive(viewer, base, cur + 1) : null);
        if (days.isEmpty()) {
            h.inventory.setItem(22, icon("task_cartella_vuota", "&7nessun giorno archiviato", List.of()));
        }
        for (int i = 0; i < L_PER_PAGE; i++) {
            int idx = cur * L_PER_PAGE + i;
            if (idx >= days.size()) {
                break;
            }
            LocalDate day = days.get(idx);
            int slot = 10 + (i / 7) * 9 + (i % 7);
            h.inventory.setItem(slot, icon(Ondata4Glyphs.ARCHIVE_DAY_MODEL, "&f" + DAY_FMT.format(day), summaryLore(day)));
            h.actions.put(slot, () -> {
                // sola lettura: dal "indietro" si torna a questo popup (stessa pagina)
                plugin.getShiftsGui().openArchive(viewer, day, () -> {
                    Holder again = open(viewer, base.target, base.ctx);
                    openArchive(viewer, again, cur);
                });
            });
        }
        viewer.openInventory(h.inventory);
    }

    /** Lore con le info generali del giorno (Shifts.archiveSummary), in italiano. */
    private List<String> summaryLore(LocalDate day) {
        List<String> lore = new ArrayList<>();
        Map<String, Object> sum = Shifts.of(plugin).archiveSummary(day);
        if (sum != null && !sum.isEmpty()) {
            lore.add("&7staffer in turno: &f" + fmtValue(sum.get("staffers")));
            lore.add("&7prenotazioni: &f" + fmtValue(sum.get("bookings")) + " &8(&7esterno " + fmtValue(sum.get("esterno"))
                    + "&8, &7interno " + fmtValue(sum.get("interno")) + "&8)");
            lore.add("&7ore di turno: &f" + clock(num(sum.get("hours"))));
            lore.add("&7pause: &f" + fmtValue(sum.get("pauses")) + " &8(&7" + clock(num(sum.get("pauseHours"))) + "&8)");
            Object saved = sum.get("saved");
            if (saved instanceof Long ms && ms > 0) {
                lore.add("&7salvato: &f" + java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
                        .withZone(Shifts.ROME).format(java.time.Instant.ofEpochMilli(ms)));
            }
        }
        lore.add("");
        lore.add("&eclicca per aprire");
        return lore;
    }

    private static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0;
    }

    private static String fmtValue(Object v) {
        if (v instanceof Double || v instanceof Float) {
            double x = ((Number) v).doubleValue();
            return x == Math.rint(x) ? String.valueOf((long) x) : String.format(Locale.ROOT, "%.2f", x);
        }
        return String.valueOf(v);
    }

    /** Item con un'icona del pack (assets/blockmania/items/<model>.json). */
    private ItemStack icon(String model, String name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("blockmania", model));
        meta.displayName(plugin.text(LoreWrap.name(name)));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(lore(lore));
        }
        stack.setItemMeta(meta);
        return stack;
    }

    /** Larghezza dei glifi tiny3 per le sole maiuscole e lo spazio (I = 4, le altre 6, spazio 4). */
    private static int barAdvance(String text) {
        int a = 0;
        for (char ch : text.toCharArray()) {
            a += ch == ' ' || ch == 'I' ? 4 : 6;
        }
        return a;
    }

    /** Scritta della barra del popup (testo fisso, maiuscolo, centrato su L_BAR_CX, ombra a +1). */
    private void barText(GuiTitle g, String text) {
        int st = L_BAR_CX - Math.max(0, barAdvance(text) - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            int wa = barAdvance(w);
            StringBuilder n = new StringBuilder();
            StringBuilder sh = new StringBuilder();
            for (char ch : w.toCharArray()) {
                n.append((char) (BAR_BASE + ch));
                sh.append((char) (BAR_SHADOW + ch));
            }
            g.at(st + off + 1 + IMG, GuiTitle.shadowCode(plugin) + sh, L_BAR_FONT, wa);
            g.at(st + off + IMG, "&f" + n, L_BAR_FONT, wa);
            off += wa + 4;
        }
    }

    /** Numero pagina "n/tot" del popup, centrato su L_NAV_CX (sempre presente, anche 1/1). */
    private void popupNav(GuiTitle g, int page, int pages) {
        String plain = Math.max(1, page) + "/" + Math.max(1, pages);
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (L_NAV + o));
            sh.append((char) (L_NAV_SH + o));
        }
        int adv = plain.length() * 6;
        int start = L_NAV_CX - (adv - 1) / 2;
        g.at(start + 1 + IMG, GuiTitle.shadowCode(plugin) + sh, "minecraft:userprofile3", adv);
        g.at(start + IMG, "&f" + n, "minecraft:userprofile3", adv);
    }

    // ==================================================================
    //  Eventi
    // ==================================================================

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p) || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        ClickType click = event.getClick();
        Runnable action;
        if (click.isRightClick() && h.rightActions.containsKey(slot)) {
            action = h.rightActions.get(slot);
        } else if (click.isLeftClick()) {
            action = h.actions.get(slot);
        } else {
            action = null;
        }
        if (action == null || h.dead) {
            return;
        }
        h.dead = true;
        GuiSound.click(plugin, p);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                action.run();
            }
            if (p.getOpenInventory().getTopInventory().getHolder() == h) {
                h.dead = false;
            }
        });
    }

    /** Popup chiuso con ESC: si riapre (si esce solo con i pulsanti). */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h) || !h.popup) {
            return;
        }
        if (h.reopens < 40 && event.getReason() == InventoryCloseEvent.Reason.PLAYER && event.getPlayer() instanceof Player p) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
                    h.reopens++;
                    h.dead = false;
                    p.openInventory(h.inventory);
                }
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
