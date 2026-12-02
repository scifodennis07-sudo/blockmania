package it.blockmania;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

/**
 * INFO TURNI (staffboard pagina 2, ex "in lavorazione"). Grafica: maniablock5/docs/ONDATA3_davide.md sezione (d), approvata da Dennis.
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
    private static final String BG = "";
    private static final String BG_FONT = "minecraft:turni_info";
    private static final int IMG_ADV = 179;      // avanzamento dichiarato (reale 186 - 7), come le altre GUI
    private static final String SEG_FONT = "minecraft:turni_seg";
    private static final int SEG_X = 25;         // primo segmento, passo 5, 28 segmenti
    private static final int SEG_N = 28;
    private static final int SEG_ADV = 5;

    /** Cifre bianche con ombra (cifra_b_*): font di riga della staffboard alla quota giusta: r1 = y56, r2 = y74 (caselle statistiche). */
    private static final String[] NUM_FONTS = {"minecraft:staffboard_r1", "minecraft:staffboard_r2"};
    private static final String WHITE_CHARS = "0123456789.:/-+";
    private static final char WHITE_BASE = '';
    /** Caselle numero (interno): x, y della riga 0 / riga 1, larghezza e altezza. */
    private static final int[] STAT_X = {95, 147};
    private static final int[] STAT_Y = {54, 72};
    private static final int STAT_W = 28;
    private static final int STAT_H = 10;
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

    private record Ctx(int boardPages, IntConsumer boardPage) {
    }

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        UUID target;
        Ctx ctx;
        boolean admin;
        boolean dead;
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
                        double week, double minimum, boolean onPause) {
        String sig() {
            return Math.round(work7 * 60) + "," + Math.round(work30 * 60) + "," + Math.round(pause7 * 60) + "," + Math.round(pause30 * 60)
                    + "," + Math.round(week * 60) + "," + onPause;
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
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h) {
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
     * Apre INFO TURNI sul proprio staffer. boardPages = numero di pagine della staffboard di chi guarda (per "2/N"), boardPage apre
     * la pagina indicata (0-based) della staffboard: X torna alla 2/N (indice 1), le frecce alle pagine vicine.
     */
    public void open(Player viewer, int boardPages, IntConsumer boardPage) {
        open(viewer, viewer.getUniqueId(), new Ctx(boardPages, boardPage));
    }

    private void open(Player viewer, UUID target, Ctx ctx) {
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
                s.weeklyHours(u), minimum(), s.onPause(u));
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
        g.at(-15, "&f" + BG, BG_FONT, IMG_ADV);
        UserProfilePowers.topTitle(plugin, g, "info turni");
        navText(g, 2, Math.max(2, h.ctx.boardPages()));

        // statistiche: ore di turno (riga 0) e di pausa (riga 1), 7G e 30G
        double[][] stats = {{d.work7(), d.work30()}, {d.pause7(), d.pause30()}};
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 2; c++) {
                String t = clock(stats[r][c]);
                int adv = clockAdvance(t);
                int x = STAT_X[c] + (STAT_W - (adv - 1)) / 2;
                g.at(x + IMG, "&f" + whiteChars(t), NUM_FONTS[r], adv);
            }
        }

        // barra: un glifo per ogni mezz'ora fatta, tutti del colore del livello; livelli speciali = barra piena
        int lv = levelOf(d.week());
        int segs = lv >= FIRST_SPECIAL ? SEG_N : Math.max(0, Math.min(SEG_N, (int) Math.floor(d.week() * 2 + 1e-9)));
        if (segs > 0) {
            char gl = lv < FIRST_SPECIAL ? (char) ('' + lv) : (char) ('' + 5 * (lv - FIRST_SPECIAL) + h.phase);
            g.at(SEG_X + IMG, "&f" + String.valueOf(gl).repeat(segs), SEG_FONT, SEG_ADV * segs);
        }

        // fasce (ultimi 30 giorni): la piu' alta (se > 0) in oro
        int best = bestSlot(d.slots30());
        for (int k = 0; k < FASCE.length; k++) {
            drawPixelNumber(g, clockShort(d.slots30()[k]), FASCIA_X0 + FASCIA_STEP * k, FASCIA_Y, FASCIA_W, FASCIA_H, k == best ? GOLD : WHITE);
        }
        return g.build();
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

    private static String whiteChars(String text) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            int i = WHITE_CHARS.indexOf(ch);
            if (i >= 0) {
                sb.append((char) (WHITE_BASE + i));
            }
        }
        return sb.toString();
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
    private void drawPixelNumber(GuiTitle g, String text, int boxX, int boxY, int boxW, int boxH, int rgb) {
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
                g.atComponent(x0 + i + IMG, pxGlyph(pxRun(y0 + row, run), c == '#' ? rgb : SHADOW), run);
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
    private void navText(GuiTitle g, int page, int pages) {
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
        g.at(start + 1 + IMG, GuiTitle.shadowCode(plugin) + sh, NAV_FONT, adv);
        g.at(start + IMG, "&f" + n, NAV_FONT, adv);
    }

    // ==================================================================
    //  Item
    // ==================================================================

    private void fill(Player viewer, Holder h, Data d) {
        h.actions.clear();
        h.rightActions.clear();
        Ctx ctx = h.ctx;
        String name = UserProfilePowers.nameOf(h.target);
        int pages = Math.max(2, ctx.boardPages());
        String pgLore = "&7pagina: &f2&8/&f" + pages;

        put(h, S_CLOSE, pane("&cindietro", List.of()), () -> ctx.boardPage().accept(1));
        put(h, S_PREV, pane("&epagina precedente", List.of(pgLore)), () -> ctx.boardPage().accept(0));
        boolean hasNext = pages > 2;
        put(h, S_NEXT, pane(hasNext ? "&epagina successiva" : "&8pagina successiva", List.of(pgLore)),
                hasNext ? () -> ctx.boardPage().accept(2) : null);
        put(h, S_BAR_HEAD, pane("&finfo turni", List.of(pgLore)), null);
        put(h, S_INFO, pane("&6informazioni", List.of(
                pgLore,
                "&7le ore contano al netto delle pause",
                "&7pausa in corso: &f" + (d.onPause() ? "si" : "no"))), null);

        // testa: l'admin scorre gli staffer (sinistro successivo, destro precedente)
        List<String> hl = new ArrayList<>();
        hl.add("&7staffer: &f" + name);
        if (h.admin) {
            List<UUID> list = staffList(viewer);
            hl.add("&7staffer: &f" + (list.indexOf(h.target) + 1) + "&8/&f" + list.size());
            hl.add("");
            hl.add("&esinistro successivo &8| &edestro precedente");
        }
        Runnable next = h.admin ? () -> step(viewer, h, 1) : null;
        Runnable prev = h.admin ? () -> step(viewer, h, -1) : null;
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
                "&7ultimi 30 giorni: &f" + clock(d.work30()))), null);
        put(h, S_PAUSE, pane("&eore di pausa", List.of(
                "&7ultimi 7 giorni: &f" + clock(d.pause7()),
                "&7ultimi 30 giorni: &f" + clock(d.pause30()))), null);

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

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
