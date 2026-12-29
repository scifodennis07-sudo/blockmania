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
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GUI delle regole (/adminmania rules): elenco a pagine di tutte le regole (ban, warn, mute, regolamento)
 * con pulsante FILTRA (blu): sinistro = filtro su, destro = filtro giu', shift+destro = cerca, shift+sinistro = crea regola
 * per codice o titolo (l'eliminazione si fa solo dalla GUI di dettaglio).
 * Regole STAFF: niente sanzione (tipo/tempo sono soggettivi): ne' nella lore, ne' nella creazione, ne' come filtro
 * (le regole staff nascono come tipo REGOLAMENTO senza durata).
 * Griglia: ogni rango (primo numero del codice: 1.x, 2.x, 3.x...) comincia su una riga nuova; 5 righe (slot 9..53) per pagina.
 * Grafica: regole.png (glifo U+3E0B), font minecraft:regole.
 * Live: si ridisegna da sola a ogni Rules.onChange.
 * Istanziabile per piu' Rules (regole player e regole staff): ogni istanza riconosce solo i propri Holder.
 */
public final class RulesGui implements Listener {

    // ---------- grafica del pack ----------
    private static final String FONT_RULES = "minecraft:regole";
    private static final String IMG_BASE = "\u3e0b";  // regole.png (TODO: allineare a chars di regole.json)
    private static final int IMG = -22;
    private static final int IMG_ADV = 179;   // dichiarato 179 (reale 186): convenzione Tickets/ItemsGui, vale x_img + IMG
    /** Barra frecce: su questa immagine sta in alto (container y 15..28); font e quote configurabili (rules-gui.*). */
    private static final String DEF_NAV_FONT = "minecraft:tiny5";
    private static final char DEF_NAV_BASE = '';
    private static final char DEF_NAV_SHADOW = '';
    private static final int NAV_CX = 94;

    // ---------- slot (pixel di regole.png: container = immagine - 7 in x, - 15 in y; slot x=8+18c, y=18+18r) ----------
    private static final int SIZE = 54;
    /** Righe della griglia per pagina (slot 9..53, 45 caselle: lo slot 53 e' libero, il + verde non c'e' piu'). */
    private static final int GRID_ROWS = 5;
    private static final int GRID_START = 9;
    /** X rossa: immagine (20,30,23,13) -> container (13,15): slot 0 e 1. */
    private static final int[] SLOTS_X = {0, 1};
    /** Pulsante blu: immagine (147,30,23,13) -> container (140,15): slot 7 e 8. */
    private static final int[] SLOTS_BLUE = {7, 8};
    /** Frecce: sinistra immagine (50..69) -> slot 2; destra (120..139) -> slot 6. */
    private static final int SLOT_PREV = 2;
    private static final int SLOT_NEXT = 6;
    /** Barra tra le frecce: solo il numero di pagina (tooltip), nessuna azione. */
    private static final int[] SLOTS_BAR = {3, 4, 5};

    // ---------- targhette delle regole disegnate a font (contratto col pack di Sara) ----------
    // Costanti facili da cambiare se ascent/advance reali del pack differiscono.
    /** Font per riga chest 1..5: "minecraft:rules_r1".."rules_r5". */
    private static final String RULE_FONT_PREFIX = "rules_r";
    /** Sfondo = U+E000 + colore (0..7). */
    private static final char RULE_BG_BASE = '';
    private static final int RULE_COLORS = 8;
    /** Cella "?" (ancora nessun'altra regola): U+E008 grigio (provvisorio), advance 17 come gli sfondi, nessuna cifra. */
    private static final char RULE_QMARK = '\ue008';
    /**
     * "?" nel colore scuro del gruppo: glifo = RULE_QMARK_COLOR_BASE + colore (0..7). DA COLLEGARE ai glifi nuovi di Sara:
     * finche' RULE_QMARK_PER_COLOR e' false si usa il grigio U+E008 per tutti.
     */
    private static final boolean RULE_QMARK_PER_COLOR = true;
    private static final char RULE_QMARK_COLOR_BASE = '\ue020';
    /**
     * Targhetta larga (2 slot, per codici che non stanno in 16 px, es. 99.99): sfondo = RULE_WIDE_BG_BASE + colore, advance 35.
     * DA COLLEGARE ai glifi di Sara: finche' RULE_WIDE_PER_COLOR e' false si disegnano due sfondi normali affiancati.
     */
    private static final boolean RULE_WIDE_PER_COLOR = true;
    private static final char RULE_WIDE_BG_BASE = '\ue030';
    private static final int RULE_WIDE_ADV = 35;
    /** Larghezza visibile di una targhetta doppia (18 + 16). */
    private static final int RULE_WIDE_CELL = 34;
    /** Cifra d = U+E010 + d, punto = U+E01A. */
    private static final char RULE_DIGIT_BASE = '';
    private static final char RULE_DOT = '';
    /** Avanzamento reale del glifo sfondo (come i cubi noteblock: 17). */
    private static final int RULE_BG_ADV = 17;
    /** Avanzamento di una cifra e del punto. */
    private static final int RULE_DIGIT_ADV = 4;
    private static final int RULE_DOT_ADV = 2;
    /** Scostamento delle cifre dallo sfondo (dati reali di Sara): x_cifre = x_sfondo + 6 + (16 - larghezzaTesto)/2. */
    private static final int RULE_DIGIT_DX = 0;
    /** Larghezza visibile dello sfondo. */
    private static final int RULE_CELL = 16;
    /** Bordo sinistro dello slot in pixel immagine = 15 + 18*colonna (come ItemsGui). */
    private static final int RULE_CELL_X0 = 15;
    private static final int RULE_CELL_STEP = 18;

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        Session session;
        /** GUI che ha creato l'inventario: le altre istanze lo ignorano. */
        RulesGui owner;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Session {
        Player staff;
        Rules.Type filter;   // null = tutte
        int page;
        Holder holder;
        String titleKey;
        /** codice regola per slot grezzo (lo slot dipende dal rango: ogni rango comincia su una riga nuova). */
        final Map<Integer, String> bySlot = new HashMap<>();
    }

    private final BlockMania plugin;
    private final Rules rules;
    private final UserProfilePowers ui;
    private final Map<UUID, Session> sessions = new HashMap<>();
    /** Filtro ricordato per ogni staffer (null = tutte). */
    private final Map<UUID, Rules.Type> filters = new HashMap<>();
    /** Filtro avanzato (shift+destro sul filtro): testo cercato in codice e titolo; si azzera a ogni nuova apertura della GUI. */
    private final Map<UUID, String> searches = new HashMap<>();
    /** Aperta dalla STAFFBOARD: la X diventa "indietro" e torna li'. Tolto alla chiusura vera e al quit. */
    private final Map<UUID, Runnable> boardBack = new HashMap<>();
    private final Set<UUID> switching = new HashSet<>();
    /** Dettaglio usato da questa lista (null = plugin.getRuleDetailGui()). */
    private RuleDetailGui detail;

    public RulesGui(BlockMania plugin, Rules rules, UserProfilePowers ui) {
        this.plugin = plugin;
        this.rules = rules;
        this.ui = ui;
        rules.onChange(() -> Bukkit.getScheduler().runTask(plugin, () -> refreshAll()));
    }

    /** Collega il dettaglio di questa istanza (serve per la seconda istanza, quella delle regole staff). */
    public void setDetail(RuleDetailGui detail) {
        this.detail = detail;
    }

    private RuleDetailGui detail() {
        return detail != null ? detail : plugin.getRuleDetailGui();
    }

    /** Le regole mostrate da questa GUI. */
    public Rules rules() {
        return rules;
    }

    /** Parola del titolo e dei log: "regole" o "regole staff". */
    private String titleWord() {
        return rules.isStaff() ? "regole staff" : "regole";
    }

    private String logPrefix() {
        return rules.isStaff() ? "staffrules" : "rules";
    }

    private boolean mine(InventoryHolder holder) {
        return holder instanceof Holder h && h.owner == this;
    }

    // ------------------------------------------------------------------
    //  API
    // ------------------------------------------------------------------

    /** Apre la GUI sul filtro ricordato, pagina 1 (da comando: la X chiude). */
    public void open(Player staff) {
        open(staff, (Runnable) null);
    }

    /** Dalla STAFFBOARD: back = cosa fa la X ("indietro"); null = la X chiude. */
    public void open(Player staff, Runnable back) {
        if (!authorize(staff, "see")) {
            return;
        }
        if (back == null) {
            boardBack.remove(staff.getUniqueId());
        } else {
            boardBack.put(staff.getUniqueId(), back);
        }
        open(staff, filters.get(staff.getUniqueId()), 0);
    }

    /** True se il giocatore ha aperta una GUI delle regole. */
    public boolean owns(Player p) {
        return p != null && mine(p.getOpenInventory().getTopInventory().getHolder());
    }

    private void open(Player staff, Rules.Type filter, int page) {
        Session s = new Session();
        s.staff = staff;
        s.filter = rules.isStaff() ? null : filter;   // regole staff: nessun filtro per tipo (sarebbe la sanzione)
        filters.put(staff.getUniqueId(), s.filter);
        Holder h = new Holder();
        h.owner = this;
        h.session = s;
        s.holder = h;
        List<Placed> all = list(s);
        int pages = pageCount(all);
        s.page = Math.max(0, Math.min(page, pages - 1));
        s.titleKey = key(s, pages, all);
        h.inventory = Bukkit.createInventory(h, SIZE, title(s, pages, all));
        fill(s, all);
        show(staff, h, s);
    }

    private void show(Player staff, Holder h, Session s) {
        UUID id = staff.getUniqueId();
        switching.add(id);
        try {
            staff.openInventory(h.inventory);
        } finally {
            switching.remove(id);
        }
        sessions.put(id, s);
    }

    // ------------------------------------------------------------------
    //  Permessi
    // ------------------------------------------------------------------

    private boolean authorize(Player p, String verb) {
        AdminCommand a = plugin.getAdminCommand();
        if (a == null) {
            return p.isOp();
        }
        return a.authorize(p, "sanctions", verb, null, 0);
    }

    // ------------------------------------------------------------------
    //  Disegno
    // ------------------------------------------------------------------

    /** Regola con la sua posizione: pagina e slot grezzo (9..53). */
    private record Placed(Rules.Rule rule, int page, int slot, int span) { }

    /** Cella "?" con il colore del gruppo. */
    private record QCell(int slot, int color) { }

    /** Rango della regola = primo numero del codice (1.5 -> "1"). */
    private static String rankOf(String code) {
        int dot = code.indexOf('.');
        return (dot < 0 ? code : code.substring(0, dot)).trim();
    }

    /** Larghezza in pixel del codice disegnato a cifre. */
    private static int tagWidth(String code) {
        int width = -1;
        for (char ch : code.toCharArray()) {
            width += tagAdvance(ch);
        }
        return width;
    }

    /** True se il codice non sta nella targhetta singola (16 px): l'icona si allarga di 2 slot. */
    static boolean isWide(String code) {
        return tagWidth(code) > RULE_CELL;
    }

    /**
     * Dispone le regole sulla griglia: 9 colonne, 5 righe per pagina. Ogni cambio di rango comincia su una riga nuova
     * (le caselle rimaste vuote restano vuote); un rango lungo continua sulla riga sotto e, finite le righe, sulla pagina dopo.
     */
    private static List<Placed> layout(List<Rules.Rule> rs) {
        List<Placed> out = new ArrayList<>();
        int page = 0;
        int row = 0;
        int col = 0;
        String prev = null;
        for (Rules.Rule r : rs) {
            String rank = rankOf(r.code());
            int span = isWide(r.code()) ? 2 : 1;
            boolean newRank = prev != null && !rank.equals(prev);
            if ((newRank && col > 0) || col + span > 9) {
                row++;
                col = 0;
            }
            if (row >= GRID_ROWS) {
                page++;
                row = 0;
            }
            out.add(new Placed(r, page, GRID_START + row * 9 + col, span));
            col += span;
            prev = rank;
        }
        return out;
    }

    private List<Placed> list(Session s) {
        List<Rules.Rule> l = rules.byType(s.filter);
        if (l == null) {
            return new ArrayList<>();
        }
        String q = s.staff == null ? null : searches.get(s.staff.getUniqueId());
        if (q == null || q.isBlank()) {
            return layout(l);
        }
        String lq = q.toLowerCase(Locale.ROOT);
        List<Rules.Rule> out = new ArrayList<>();
        for (Rules.Rule r : l) {
            if (r.code().toLowerCase(Locale.ROOT).contains(lq)
                    || (r.title() != null && r.title().toLowerCase(Locale.ROOT).contains(lq))) {
                out.add(r);
            }
        }
        return layout(out);
    }

    private static int pageCount(List<Placed> all) {
        return all.isEmpty() ? 1 : all.get(all.size() - 1).page() + 1;
    }

    /** Regole visibili nella pagina corrente (con il loro slot). */
    private static List<Placed> pageRules(Session s, List<Placed> all) {
        List<Placed> out = new ArrayList<>();
        for (Placed p : all) {
            if (p.page() == s.page) {
                out.add(p);
            }
        }
        return out;
    }

    /** Celle "?": tutte quelle che mancano dopo l'ultima regola di un rango fino a fine riga (solo senza filtro ne' ricerca). */
    private List<QCell> qSlots(Session s, List<Placed> all) {
        List<QCell> out = new ArrayList<>();
        String q = s.staff == null ? null : searches.get(s.staff.getUniqueId());
        if (s.filter != null || (q != null && !q.isBlank())) {
            return out;
        }
        for (int i = 0; i < all.size(); i++) {
            Placed pl = all.get(i);
            if (pl.page() != s.page) {
                continue;
            }
            boolean last = i + 1 >= all.size()
                    || !rankOf(all.get(i + 1).rule().code()).equals(rankOf(pl.rule().code()));
            if (last) {
                int color = tagColor(pl.rule().code());
                int end = pl.slot() + pl.span();
                int rowEnd = (pl.slot() / 9) * 9 + 9;
                for (int sl = end; sl < rowEnd; sl++) {
                    out.add(new QCell(sl, color));
                }
            }
        }
        return out;
    }

    /** Chiave del titolo: le targhette fanno parte del titolo, quindi contano anche i codici in pagina. */
    private String key(Session s, int pages, List<Placed> all) {
        StringBuilder k = new StringBuilder(s.filter + ":" + s.page + "/" + pages);
        for (Placed p : pageRules(s, all)) {
            k.append('|').append(p.rule().code()).append('@').append(p.slot());
        }
        for (QCell qc : qSlots(s, all)) {
            k.append("|?@").append(qc.slot());
        }
        return k.toString();
    }

    private String filterName(Rules.Type t) {
        return t == null ? "tutte" : rules.label(t).toLowerCase(Locale.ROOT);
    }

    private String cfg(String key, String def) {
        String v = plugin.getConfig().getString("rules-gui." + key, def);
        return v == null ? def : v;
    }

    private char cfgChar(String key, char def) {
        String v = cfg(key, String.valueOf(def));
        return v.isEmpty() ? def : v.charAt(0);
    }

    private net.kyori.adventure.text.Component title(Session s, int pages, List<Placed> all) {
        GuiTitle g = new GuiTitle(plugin);
        g.at(-15, "&f" + IMG_BASE, FONT_RULES, IMG_ADV);
        navText(g, s.page + 1, pages, IMG);
        drawRuleTags(g, s, all, IMG);
        UserProfilePowers.topTitle(plugin, g, titleWord());   // fisso: il filtro non cambia il titolo (R-TIT)
        return g.build();
    }

    /** Glifo bianco (nessuna tinta, nessuna ombra) nel font della riga chest indicata. */
    private static Component ruleGlyph(char ch, int row) {
        return Component.text(String.valueOf(ch))
                .font(Key.key("minecraft", RULE_FONT_PREFIX + row))
                .color(TextColor.color(0xFFFFFF))
                .shadowColor(ShadowColor.none())
                .decoration(TextDecoration.ITALIC, false);
    }

    /** Colore della targhetta = (primo numero del codice - 1) mod 8. */
    private static int tagColor(String code) {
        int dot = code.indexOf('.');
        String first = dot < 0 ? code : code.substring(0, dot);
        try {
            return Math.floorMod(Integer.parseInt(first.trim()) - 1, RULE_COLORS);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** Avanzamento di un carattere del codice (0 = non disegnabile). */
    private static int tagAdvance(char ch) {
        if (ch >= '0' && ch <= '9') {
            return RULE_DIGIT_ADV;
        }
        return ch == '.' ? RULE_DOT_ADV : 0;
    }

    /** Sfondo + cifre di ogni regola della pagina, cella per cella (stessa x dei cubi noteblock di ItemsGui). */
    private void drawRuleTags(GuiTitle g, Session s, List<Placed> all, int img) {
        for (QCell qc : qSlots(s, all)) {
            int qrow = qc.slot() / 9;
            if (qrow >= 1 && qrow <= 5) {
                char glyph = RULE_QMARK_PER_COLOR ? (char) (RULE_QMARK_COLOR_BASE + qc.color()) : RULE_QMARK;
                g.atComponent(RULE_CELL_X0 + RULE_CELL_STEP * (qc.slot() % 9) + img, ruleGlyph(glyph, qrow), RULE_BG_ADV);
            }
        }
        for (Placed pl : pageRules(s, all)) {
            int slot = pl.slot();
            int row = slot / 9;
            if (row < 1 || row > 5) {
                continue;
            }
            String code = pl.rule().code();
            int cellX = RULE_CELL_X0 + RULE_CELL_STEP * (slot % 9) + img;
            int color = tagColor(code);
            int visible = RULE_CELL;
            if (pl.span() == 2) {
                visible = RULE_WIDE_CELL;
                if (RULE_WIDE_PER_COLOR) {
                    g.atComponent(cellX, ruleGlyph((char) (RULE_WIDE_BG_BASE + color), row), RULE_WIDE_ADV);
                } else {
                    // ripiego: due sfondi normali affiancati
                    g.atComponent(cellX, ruleGlyph((char) (RULE_BG_BASE + color), row), RULE_BG_ADV);
                    g.atComponent(cellX + RULE_CELL_STEP, ruleGlyph((char) (RULE_BG_BASE + color), row), RULE_BG_ADV);
                }
            } else {
                g.atComponent(cellX, ruleGlyph((char) (RULE_BG_BASE + color), row), RULE_BG_ADV);
            }
            int x = cellX + RULE_DIGIT_DX + (visible - tagWidth(code)) / 2;
            for (char ch : code.toCharArray()) {
                int adv = tagAdvance(ch);
                if (adv == 0) {
                    continue;
                }
                char glyph = ch == '.' ? RULE_DOT : (char) (RULE_DIGIT_BASE + (ch - '0'));
                g.atComponent(x, ruleGlyph(glyph, row), adv);
                x += adv;
            }
        }
    }

    /** Numero pagina nel riquadro frecce (stessi glifi dei popup, font e centro configurabili). */
    private void navText(GuiTitle g, int page, int pages, int img) {
        char nav = cfgChar("nav-base", DEF_NAV_BASE);
        char navSh = cfgChar("nav-shadow", DEF_NAV_SHADOW);
        String plain = page + "/" + pages;
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (nav + o));
            sh.append((char) (navSh + o));
        }
        int adv = plain.length() * 6;
        int cx = plugin.getConfig().getInt("rules-gui.nav-x", NAV_CX);
        int start = cx - (adv - 1) / 2;
        String font = cfg("nav-font", DEF_NAV_FONT);
        g.at(start + 1 + img, GuiTitle.shadowCode(plugin) + sh, font, adv);
        g.at(start + img, "&f" + n, font, adv);
    }

    private ItemStack pane(String name, List<String> lore) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        return pane(name, lore, false);
    }

    /** prewrapped = lore gia' spezzata a pixel (Rules.wrapLore): LoreWrap (limite a caratteri) non deve rispezzarla. */
    private ItemStack pane(String name, List<String> lore, boolean prewrapped) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(name));
        if (lore != null && !lore.isEmpty()) {
            List<net.kyori.adventure.text.Component> l = new ArrayList<>();
            for (String line : lore) {
                l.add(plugin.text(line));
            }
            meta.lore(l);
        }
        if (!prewrapped) {
            LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        }
        stack.setItemMeta(meta);
        return stack;
    }

    private static String colorOf(Rules.Type t) {
        return switch (t) {
            case BAN -> "&c";
            case WARN -> "&e";
            case MUTE -> "&6";
            case REGOLAMENTO -> "&b";
        };
    }

    private ItemStack ruleItem(Rules.Rule r) {
        // l'aspetto lo disegna il font nel titolo: qui solo l'item trasparente con nome e descrizione
        List<String> lore = new ArrayList<>();
        // titolo in bianco in cima, poi descrizione; tipo e tempo solo per le regole player (la sanzione staff e' soggettiva)
        // a capo a pixel (FontMetrics): titolo e descrizione si autosistemano per ogni regola nuova o modificata
        if (!Rules.loreClean(r.title()).isEmpty()) {
            for (String line : Rules.wrapLore(r.title())) {
                lore.add("&f" + line);
            }
        }
        if (!Rules.loreClean(r.text()).isEmpty()) {
            for (String line : Rules.wrapLore(r.text())) {
                lore.add("&7" + line);
            }
        }
        if (!rules.isStaff()) {
            lore.add("");
            lore.add("&7tipo: " + colorOf(r.type()) + rules.label(r.type()));
            lore.add("&7tempo: &f" + Rules.timeLabel(r));
        }
        lore.add("");
        lore.add("&f" + KeyIcons.LEFT + "&e apri");
        return pane("&f" + r.code(), lore, true);
    }

    private void fill(Session s, List<Placed> all) {
        Inventory inv = s.holder.inventory;
        inv.clear();
        s.bySlot.clear();
        int pages = pageCount(all);
        boolean board = boardBack.containsKey(s.staff.getUniqueId());
        for (int slot : SLOTS_X) {
            inv.setItem(slot, pane(board ? "&cindietro" : "&cchiudi", List.of()));
        }
        // stesso stile dei filtri dei ticket: opzioni con » verde sulla corrente
        List<String> blue = new ArrayList<>();
        if (!rules.isStaff()) {
            // regole staff: niente filtro per tipo (e' la sanzione); restano ricerca e creazione
            Rules.Type[] opts = {null, Rules.Type.BAN, Rules.Type.WARN, Rules.Type.MUTE};
            for (Rules.Type o : opts) {
                blue.add(o == s.filter ? "&a» " + filterName(o) : "&8" + filterName(o));
            }
        }
        String q = searches.get(s.staff.getUniqueId());
        if (q != null && !q.isBlank()) {
            blue.add("&7cerca: &f" + q);
        }
        blue.add("");
        // istruzioni strette (mai piu' larghe delle righe filtro): icona + parola minima
        if (!rules.isStaff()) {
            blue.add("&f" + KeyIcons.LEFT + "&e su &8| &f" + KeyIcons.RIGHT + "&e giù");
        }
        blue.add("&f" + KeyIcons.SHIFT_RIGHT + "&e cerca &8| &f" + KeyIcons.SHIFT_LEFT + "&e crea");
        for (int slot : SLOTS_BLUE) {
            inv.setItem(slot, pane("&bfiltra per", blue));
        }
        for (int slot : SLOTS_BAR) {
            inv.setItem(slot, pane("&7pagina " + (s.page + 1) + "/" + pages, List.of()));
        }
        inv.setItem(SLOT_PREV, pane("&7pagina precedente", List.of()));
        inv.setItem(SLOT_NEXT, pane("&7pagina successiva", List.of()));
        if (all.isEmpty()) {
            inv.setItem(GRID_START + 22, pane("&7nessuna regola", List.of()));
            return;
        }
        for (Placed pl : pageRules(s, all)) {
            for (int k = 0; k < pl.span(); k++) {
                // icona larga: entrambi gli slot aprono la regola
                inv.setItem(pl.slot() + k, ruleItem(pl.rule()));
                s.bySlot.put(pl.slot() + k, pl.rule().code());
            }
        }
        // "?" (grafica nel titolo): item trasparente solo per la lore, non cliccabile (non e' in bySlot)
        for (QCell qc : qSlots(s, all)) {
            inv.setItem(qc.slot(), pane("&7?", List.of("&7ancora nessun'altra regola")));
        }
    }

    // ------------------------------------------------------------------
    //  Live
    // ------------------------------------------------------------------

    private void refreshAll() {
        for (Session s : new ArrayList<>(sessions.values())) {
            if (!s.staff.isOnline()) {
                sessions.remove(s.staff.getUniqueId());
                continue;
            }
            if (s.staff.getOpenInventory().getTopInventory().getHolder() != s.holder) {
                continue;
            }
            redraw(s);
        }
    }

    private void redraw(Session s) {
        List<Placed> all = list(s);
        int pages = pageCount(all);
        s.page = Math.max(0, Math.min(s.page, pages - 1));
        if (key(s, pages, all).equals(s.titleKey)) {
            fill(s, all);
        } else {
            // il titolo (filtro o numero pagina) cambia: serve un inventario nuovo
            open(s.staff, s.filter, s.page);
        }
    }

    // ------------------------------------------------------------------
    //  Creazione regola
    // ------------------------------------------------------------------

    private void reopen(Player p, Rules.Type filter) {
        reopen(p, filter, 0);
    }

    /** Riapre la lista sul filtro e sulla pagina indicati (quella da cui e' partita la creazione). */
    private void reopen(Player p, Rules.Type filter, int page) {
        Bukkit.getScheduler().runTask(plugin, () -> open(p, filter, page));
    }

    /** Incudine del filtro avanzato: testo da cercare in codice e titolo (vuoto = toglie la ricerca). */
    private void askSearch(Player p, Rules.Type filter) {
        String cur = searches.getOrDefault(p.getUniqueId(), "");
        ui.askText(p, "cerca regola (codice o titolo, vuoto = tutte)", "CERCA", cur, txt -> {
            if (txt == null || txt.isBlank()) {
                searches.remove(p.getUniqueId());
            } else {
                searches.put(p.getUniqueId(), txt.trim());
            }
            reopen(p, filter, 0);
        }, () -> {
            reopen(p, filter, 0);
        });
    }

    private void startCreate(Player p, Rules.Type currentFilter, int page) {
        if (!authorize(p, "edit")) {
            return;
        }
        Runnable cancel = () -> reopen(p, currentFilter, page);
        ui.askText(p, "codice regola (es. 1.2)", "CODICE REGOLA", "", code -> {
            String c = code == null ? "" : code.trim();
            if (!Rules.validCode(c)) {
                GuiMsg.send(plugin, p, "&cIl codice non è valido: scrivilo come numero.numero, per esempio 1.2.");
                reopen(p, currentFilter, page);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> askTitle(p, currentFilter, page, c));
        }, cancel);
    }

    private void askTitle(Player p, Rules.Type currentFilter, int page, String code) {
        Runnable cancel = () -> reopen(p, currentFilter, page);
        ui.askText(p, "titolo della regola", "TITOLO", "", tit -> {
            String title = tit == null ? "" : tit.trim();
            if (title.isEmpty()) {
                GuiMsg.send(plugin, p, "&cNon ho creato la regola: il titolo non può restare vuoto.");
                reopen(p, currentFilter, page);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> askContent(p, currentFilter, page, code, title));
        }, cancel);
    }

    private void askContent(Player p, Rules.Type currentFilter, int page, String code, String title) {
        Runnable cancel = () -> reopen(p, currentFilter, page);
        ui.askText(p, "contenuto della regola", "CONTENUTO", "", txt -> {
            String text = txt == null ? "" : txt.trim();
            if (text.isEmpty()) {
                GuiMsg.send(plugin, p, "&cNon ho creato la regola: il testo non può restare vuoto.");
                reopen(p, currentFilter, page);
                return;
            }
            if (rules.isStaff()) {
                // regole staff: nessuna sanzione (tipo/tempo sono soggettivi): nasce come regolamento senza durata
                finishCreate(p, code, title, text, Rules.Type.REGOLAMENTO, 0L);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> askType(p, currentFilter, page, code, title, text));
        }, cancel);
    }

    /** Popup di scelta di questa istanza (regole player o regole staff): stesso stile CONFERMA del dettaglio, niente item vanilla. */
    private RulePopups popups() {
        return rules.isStaff() ? plugin.getStaffRulePopups() : plugin.getRulePopups();
    }

    private void askType(Player p, Rules.Type currentFilter, int page, String code, String title, String text) {
        popups().chooseType(p, g -> drawDimmedBackground(g, p, currentFilter, page), cmd -> {
            Rules.Type t = rules.typeOf(cmd);
            if (t == null) {
                reopen(p, currentFilter, page);
                return;
            }
            if (rules.needsTime(t)) {
                Bukkit.getScheduler().runTask(plugin, () -> askTime(p, currentFilter, page, code, title, text, t));
            } else {
                finishCreate(p, code, title, text, t, rules.time(t, ""));
            }
        }, () -> reopen(p, currentFilter, page));
    }

    /** Sfondo della lista (regole.png) a colori pieni, advance reale 186: lo scurimento lo applica chi lo usa (MinesGui.tint). */
    public void drawDimmedBackground(GuiTitle g) {
        g.at(-15, "&f" + IMG_BASE, FONT_RULES, 186);
        UserProfilePowers.invVariant(g, UserProfilePowers.INV_HIGH);   // regole
    }

    /**
     * Come sopra, ma con la pagina della lista da cui si e' partiti: numero pagina e targhette delle regole di quel filtro
     * e pagina (testi a IMG + 7, perche' qui l'avanzamento dell'immagine e' quello reale) e il titolo in alto della lista
     * (scurito insieme al resto: i popup non scrivono un loro titolo).
     */
    public void drawDimmedBackground(GuiTitle g, Rules.Type filter, int page) {
        drawDimmedBackground(g, null, filter, page);
    }

    /** Come sopra, con la ricerca (shift+destro) dello staffer: sotto il popup la lista e' quella che aveva aperta (R-BG). */
    public void drawDimmedBackground(GuiTitle g, Player staff, Rules.Type filter, int page) {
        drawDimmedBackground(g);
        Session s = new Session();
        s.staff = staff;
        s.filter = rules.isStaff() ? null : filter;
        List<Placed> all = list(s);
        int pages = pageCount(all);
        s.page = Math.max(0, Math.min(page, pages - 1));
        navText(g, s.page + 1, pages, IMG + 7);
        drawRuleTags(g, s, all, IMG + 7);
        UserProfilePowers.topTitleDim(plugin, g, titleWord());
    }

    private void askTime(Player p, Rules.Type currentFilter, int page, String code, String title, String text, Rules.Type t) {
        String hint = rules.timeHint(t);
        ui.askText(p, "scrivi il tempo: 10s 10m 10h 10d, anche somme come 10h+23m+16s; " + hint, "TEMPO", "", in -> {
            String v = in == null ? "" : in.trim();
            String err = rules.timeError(t, v);
            if (err != null) {
                GuiMsg.send(plugin, p, "&c" + err);
                Bukkit.getScheduler().runTask(plugin, () -> askTime(p, currentFilter, page, code, title, text, t));
                return;
            }
            finishCreate(p, code, title, text, t, rules.time(t, v));
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> askType(p, currentFilter, page, code, title, text)));
    }

    /** Codice gia' esistente: popup ELIMINA (sostituisce) / SCALA (inserisce e fa scalare) / ANNULLA (poi, per sostituire, conferma in piu'). */
    private void finishCreate(Player p, String code, String title, String text, Rules.Type t, long durationMs) {
        Rules.Rule existing = rules.get(code);
        if (existing == null) {
            doCreate(p, code, title, text, t, durationMs, 0);
            return;
        }
        collisionPopup(p, code, title, text, t, durationMs, existing);
    }

    private void collisionPopup(Player p, String code, String title, String text, Rules.Type t, long durationMs,
                                Rules.Rule existing) {
        final Rules.Type back = t == Rules.Type.REGOLAMENTO ? null : t;
        popups().chooseCollision(p, code, g -> drawDimmedBackground(g, p, back, 0), cmd -> {
            switch (cmd) {
                case "sostituisci" -> {
                    Rules.Rule cur = rules.get(code);
                    String what = cur == null ? code : code + " " + (cur.title() == null ? "" : cur.title());
                    ui.confirmOver(p, "Eliminare la regola " + what + " e mettere la nuova?",
                            g -> drawDimmedBackground(g, p, back, 0),
                            () -> doCreate(p, code, title, text, t, durationMs, 1),
                            () -> Bukkit.getScheduler().runTask(plugin,
                                    () -> collisionPopup(p, code, title, text, t, durationMs, existing)));
                }
                case "inserisci" -> doCreate(p, code, title, text, t, durationMs, 2);
                default -> reopen(p, back);
            }
        }, () -> reopen(p, back));
    }

    /** mode: 0 = codice libero, 1 = sostituisci, 2 = inserisci e fai scalare. */
    private void doCreate(Player p, String code, String title, String text, Rules.Type t, long durationMs, int mode) {
        if (!authorize(p, "edit")) {
            return;
        }
        Rules.Rule r = Rules.Rule.created(code, title, text, t, durationMs, p);
        boolean ok = mode == 1 ? rules.addReplacing(r) : mode == 2 ? rules.addShifting(r, p) : rules.add(r);
        if (ok) {
            AdminCommand a = plugin.getAdminCommand();
            if (a != null) {
                a.record(p, logPrefix() + " add " + code + (rules.isStaff() ? "" : " " + rules.label(t) + " " + Rules.timeLabel(r))
                        + (mode == 1 ? " (sostituita)" : mode == 2 ? " (inserita, le altre scalano)" : ""));
            }
            GuiMsg.send(plugin, p, "&aRegola " + (rules.isStaff() ? "staff " : "") + code + " creata."
                    + (rules.isStaff() ? "" : " (" + rules.label(t) + ")"));
        } else {
            GuiMsg.send(plugin, p, "&cNon ho creato la regola: esiste già una regola con il codice " + code);
        }
        // riapre sul filtro del tipo creato (regolamento non e' un filtro: si vede in "tutte")
        reopen(p, t == Rules.Type.REGOLAMENTO ? null : t);
    }

    // ------------------------------------------------------------------
    //  Eventi
    // ------------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h) || h.owner != this) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        Session s = h.session;
        for (int x : SLOTS_X) {
            if (slot == x) {
                plugin.guiClick(p);
                sessions.remove(p.getUniqueId());
                Runnable back = boardBack.get(p.getUniqueId());
                if (back != null) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (p.isOnline()) {
                            back.run();
                        }
                    });
                } else {
                    p.closeInventory();
                }
                return;
            }
        }
        for (int b : SLOTS_BLUE) {
            if (slot == b) {
                ClickType bc = event.getClick();
                if (bc == ClickType.SHIFT_RIGHT) {
                    // shift + destro: filtro avanzato, cerca per codice o titolo (vuoto = tutte)
                    plugin.guiClick(p);
                    final Rules.Type cur = s.filter;
                    Bukkit.getScheduler().runTask(plugin, () -> askSearch(p, cur));
                } else if (bc == ClickType.SHIFT_LEFT) {
                    // shift + sinistro: crea regola
                    plugin.guiClick(p);
                    final Rules.Type cur = s.filter;
                    final int curPage = s.page;
                    Bukkit.getScheduler().runTask(plugin, () -> startCreate(p, cur, curPage));
                } else if (!rules.isStaff() && (bc.isLeftClick() || bc.isRightClick())) {
                    // sinistro = filtro precedente (su), destro = filtro successivo (giu')
                    plugin.guiClick(p);
                    s.filter = bc.isLeftClick() ? prevFilter(s.filter) : nextFilter(s.filter);
                    s.page = 0;
                    filters.put(p.getUniqueId(), s.filter);
                    redraw(s);
                }
                return;
            }
        }
        if (slot == SLOT_PREV || slot == SLOT_NEXT) {
            plugin.guiClick(p);
            int pages = pageCount(list(s));
            // nessun giro: ai limiti non succede niente
            int np = Math.max(0, Math.min(s.page + (slot == SLOT_NEXT ? 1 : -1), pages - 1));
            if (np != s.page) {
                s.page = np;
                redraw(s);
            }
            return;
        }
        String code = s.bySlot.get(slot);
        if (code == null) {
            return;
        }
        ClickType ct = event.getClick();
        if (ct == ClickType.LEFT || ct == ClickType.SHIFT_LEFT) {
            // apre il dettaglio; "indietro" riapre la lista con lo stesso filtro e pagina
            plugin.guiClick(p);
            final Rules.Type backFilter = s.filter;
            final int backPage = s.page;
            Bukkit.getScheduler().runTask(plugin, () -> detail().open(p, code,
                    () -> Bukkit.getScheduler().runTask(plugin, () -> open(p, backFilter, backPage))));
        }
    }

    /** Filtro prima di t nel giro tutte -> ban -> warn -> mute (opposto di nextFilter). */
    private static Rules.Type prevFilter(Rules.Type t) {
        if (t == null) {
            return Rules.Type.MUTE;
        }
        return switch (t) {
            case BAN -> null;
            case WARN -> Rules.Type.BAN;
            case MUTE, REGOLAMENTO -> Rules.Type.WARN;
        };
    }

    /** TUTTE -> BAN -> WARN -> MUTE -> TUTTE (regolamento non e' un filtro: si vede solo in "tutte"). */
    private static Rules.Type nextFilter(Rules.Type t) {
        if (t == null) {
            return Rules.Type.BAN;
        }
        return switch (t) {
            case BAN -> Rules.Type.WARN;
            case WARN -> Rules.Type.MUTE;
            case MUTE, REGOLAMENTO -> null;
        };
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (mine(event.getView().getTopInventory().getHolder())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player p)) {
            return;
        }
        UUID id = p.getUniqueId();
        if (switching.contains(id)) {
            return;
        }
        if (event.getInventory().getHolder() instanceof Holder h && h.owner == this && sessions.get(id) == h.session) {
            sessions.remove(id);
        }
        // la ricerca vale finche' lo staffer resta nelle GUI delle regole (lista, dettaglio, popup, incudine): si toglie
        // solo quando, dopo una chiusura che non apre un'altra GUI, non ha piu' niente aperto
        if ((searches.containsKey(id) || boardBack.containsKey(id)) && event.getReason() != InventoryCloseEvent.Reason.OPEN_NEW
                && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline() || p.getOpenInventory().getTopInventory().getType() == org.bukkit.event.inventory.InventoryType.CRAFTING) {
                    searches.remove(id);
                    boardBack.remove(id);   // chiusura vera: il "indietro" alla staffboard non vale piu'
                }
            });
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        boardBack.remove(event.getPlayer().getUniqueId());
    }
}
