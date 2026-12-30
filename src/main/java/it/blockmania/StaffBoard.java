package it.blockmania;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * STAFFBOARD (concept C, docs/STAFFBOARD_SPEC.md): /staffboard, /sb, /adminmania staffboard.
 * <ul>
 *     <li>Pagina 1 (tutto lo staff): TASK, TICKET, PROFILI, REGOLAMENTO, PLAYER ONLINE.</li>
 *     <li>Pagina 2 (tutto lo staff): TAG, TURNI, ANNUNCI STAFF, CLASSIFICA STAFF, PLAYER ONLINE (INFO TURNI ora e' la pagina 3 dello staffprofile).</li>
 *     <li>Pagina 3 (owner = da admin in su, piu' OP): STAFFPROFILE, LISTA STAFF, RESOCONTO (sinistro andamento, destro resoconto), ARCHIVIO TURNI, PLAYER ONLINE.</li>
 *     PLAYER ONLINE e' sempre l'ultimo slot di ogni pagina.
 * </ul>
 * A sinistra la scheda dello staffer (testa 2D, stelle 7 giorni, incarico task, ticket presi). Ogni riga e' UN pulsante di
 * 7 slot (stesso nome, lore e azioni); la cella numero a destra e' gialla quando c'e' da fare (notifica), grigia se no.
 * Ogni GUI aperta da qui riceve un "back": la sua X torna alla staffboard sulla stessa pagina.
 * Popup (lista teste, resoconto, andamento, sistema) sopra la staffboard scurita col titolo "STAFFBOARD" identico, solo
 * piu' scuro; l'inventario non si scurisce (drawDimmed). Si chiudono solo con i loro pulsanti (ESC li riapre).
 * shift+destro = filtro avanzato / cerca; in questa GUI non si elimina niente. Sospeso = non e' staff.
 */
public final class StaffBoard implements Listener {

    // ==================================================================
    //  Grafica (Sara: maniablock5/docs/STAFFBOARD_PACK.md). Coordinate = pixel dell'immagine; nel titolo x + IMG
    // ==================================================================

    private static final int SIZE = 54;
    /** Sfondo staffboard.png: copia di task.png (header, inventario U+E000, numero pagina e riga 0 uguali). */
    private static final String FONT = "minecraft:task";
    private static final String IMAGE = "\ue182";
    private static final int IMG_ADV = 179;                          // dichiarato (reale - 7), convenzione IMG = -22
    private static final int IMG_REAL = 186;
    private static final int IMG = -22;

    /** Numero pagina nella barra frecce: come la schermata task (tiny5 U+F700, y33), centro 94. */
    private static final String M_NAV_FONT = "minecraft:tiny5";
    private static final char M_NAV = '\uf700';
    private static final char M_NAV_SH = '\uf710';
    private static final int M_NAV_CX = 94;

    /** Righe 1..5: un font per riga (stessi char, cambia solo la quota). */
    private static final String[] ROW_GLYPH_FONTS = {
            "minecraft:staffboard_r1", "minecraft:staffboard_r2", "minecraft:staffboard_r3", "minecraft:staffboard_r4",
            "minecraft:staffboard_r5"};
    /** Icone delle righe: pagina 1 U+E000..E004, pagina 2 U+E005..E009; x 58, advance reale per icona (ROW_ICON_ADVS). */
    private static final char ROW_ICON_BASE = '\ue000';
    private static final int ROW_ICON_X = 58;
    /**
     * Advance REALE di ogni icona di riga (U+E000..E009), misurato sui PNG: ultima colonna opaca + 2 (docs/STAFFBOARD_ALLINEAMENTO.md).
     * NON e' uguale per tutte (15 17 16 15 16 | 16 17 14 17 16): Minecraft sposta il cursore di quel valore, quindi se il plugin
     * dichiara un advance diverso ogni glifo disegnato dopo scivola della differenza (e il popup scurito con lui).
     */
    private static final int[] ROW_ICON_ADVS = {15, 15, 15, 15, 15, 15, 15, 14, 15, 0, 0, 15, 15, 15, 15, 15, 0, 0, 0, 121, 15, 15};
    /**
     * ONDATA 5: icone riga 13x13 max senza ombra, font staffboard_o5_r1..r5 (U+E00F = ARCHIVIO) (drop-in: stessi char, x 58, stessa quota); gli advance
     * sopra sono quelli nuovi (docs/ONDATA4_grafica.md). Velo, cella e "!" restano nei font vecchi (ROW_GLYPH_FONTS). E009 (sistema) non e' ridisegnato.
     */
    private static final String[] ROW_ICON_FONTS = {
            "minecraft:staffboard_o5_r1", "minecraft:staffboard_o5_r2", "minecraft:staffboard_o5_r3", "minecraft:staffboard_o5_r4",
            "minecraft:staffboard_o5_r5"};
    /** Velo largo delle righe spente "in arrivo" (U+E013, x 55, advance 121), icone spente (TURNI U+E014, IN LAVORAZIONE U+E015), nome centrato 126 (max 92). */
    private static final String ROW_OFF_WIDE = "\ue013";
    private static final int ROW_OFF_WIDE_LABEL_CX = 126;
    private static final int ROW_OFF_WIDE_LABEL_MAX = 92;
    /** Glifo (indice U+E000..) di ogni riga per nome; PLAYER ONLINE usa lo stesso su tutte le pagine. -1 = icona nuova non ancora nel pack (DA COLLEGARE: Irene). */
    private static int iconIndex(String label) {
        return switch (label) {
            case "TASK" -> 0;
            case "TICKET" -> 1;
            case "PROFILI" -> 2;
            case "REGOLAMENTO" -> 3;
            case "PLAYER ONLINE" -> 4;
            case "STAFFPROFILE" -> 5;
            case "LISTA STAFF" -> 6;
            case "RESOCONTO" -> 7;
            case "ANDAMENTO" -> 8;
            case "TAG" -> 11;               // U+E00B
            case "TURNI" -> 12;             // U+E00C (colore, quando sara' attivo); spenta: U+E014
            case "ANNUNCI STAFF" -> 13;     // U+E00D
            case "INFO TURNI" -> 14;        // U+E00E (colore, ex IN LAVORAZIONE)
            case "CLASSIFICA STAFF" -> Ondata5Glyphs.ROW_ICON_RANKING;    // ONDATA 5: -1 finche' il pack non ha l'icona
            case "ARCHIVIO TURNI" -> Ondata5Glyphs.ROW_ICON_ARCHIVE;
            default -> -1;
        };
    }
    private static final int PAGE_STAFF = 2;
    private static final int PAGE_OWNER = 3;
    /** "!" giallo delle teste dei sanzionati (popup lista, righe di slot 1..3): x = 15 + 18c + 9, advance 8. */
    private static final String HEAD_MARK = "\ue00a";
    private static final int HEAD_MARK_ADV = 8;
    /** Cella numero gialla (x 153, advance 23) e velo della riga spenta (x 55, advance 121). */
    private static final String CELL_ON = "\ue010";
    private static final int CELL_X = 153;
    private static final int CELL_ADV = 23;
    private static final String ROW_OFF = "\ue012";
    private static final int ROW_OFF_X = 55;
    private static final int ROW_OFF_ADV = 121;
    /** Cifre marroni (cella gialla): 1..9 = U+E020..E028, "9+" = U+E029 (advance 8). */
    private static final char BROWN_BASE = '\ue020';
    /** Cifre bianche con ombra: 0..9 = U+E030..E039, poi . : / - + (U+E03A..E03E). */
    private static final String WHITE_CHARS = "0123456789.:/-+";
    private static final char WHITE_BASE = '\ue030';
    private static final int CELL_NUM_CX = 163;
    private static final int CELL_NUM_MAX = 20;

    /** Nome della riga (scritto dal plugin): font tiny con la quota della riga, centro 114, larghezza utile 74. */
    private static final String[] ROW_FONTS = {
            "minecraft:tiny_y55", "minecraft:tiny_y73", "minecraft:tiny_y91", "minecraft:tiny_y109", "minecraft:tiny_y127"};
    private static final int ROW_LABEL_CX = 114;
    private static final int ROW_LABEL_MAX = 74;   // tinyAdvance conta anche il px dopo l'ultima lettera (73 visibili)
    /** Riga spenta: icona e nome sopra il velo con questo colore (circa x0,6). */
    private static final String OFF_COLOR = "&#9a9a9a";

    /** Celle della scheda: font per cella, icona U+E000 a x 17 (advance 14), valore con le cifre bianche, centro 38. */
    private static final String[] CARD_FONTS = {"minecraft:staffboard_c1", "minecraft:staffboard_c2", "minecraft:staffboard_c3"};
    private static final String CARD_ICON = "\ue000";
    private static final int CARD_ICON_X = 16;
    /** Advance REALE delle icone delle celle (stella 15, clessidra 13, ticket 14; PNG 14x14 aggiornati da Sara): ultima colonna opaca + 2 dei PNG. */
    private static final int[] CARD_ICON_ADVS = {15, 13, 14};
    private static final int CARD_NUM_CX = 41;
    private static final int CARD_NUM_MAX = 16;

    /** Varie (font staffboard_x): badge della testa, puntino giallo sulle frecce, cifre marroni del badge. */
    private static final String X_FONT = "minecraft:staffboard_x";
    private static final String BADGE = "\ue000";
    private static final int BADGE_X = 44;
    private static final int BADGE_ADV = 10;
    private static final String DOT = "\ue001";
    private static final int DOT_PREV_X = 65;
    private static final int DOT_NEXT_X = 135;
    private static final int DOT_ADV = 6;
    private static final int BADGE_NUM_X = 47;      // una cifra
    private static final int BADGE_NUM2_X = 45;     // "9+"

    // ---------- slot (spec 3) ----------
    private static final int[] S_CLOSE = {0, 1};
    private static final int[] S_PREV = {2};
    private static final int[] S_BAR = {3, 4, 5};
    private static final int[] S_NEXT = {6};
    private static final int[] S_INFO = {7, 8};
    private static final int S_HEAD = 9;
    private static final int[] S_HEAD_REST = {10, 18, 19};
    private static final int[][] S_CARD = {{27, 28}, {36, 37}, {45, 46}};

    private static int[] rowSlots(int r) {
        int[] out = new int[7];
        for (int i = 0; i < 7; i++) {
            out[i] = 9 * (r + 1) + 2 + i;
        }
        return out;
    }

    // ---------- popup lista teste (userprofile-26 U+E119: X, barra, pulsante blu, griglia 7x3, frecce) ----------
    private static final String L_IMAGE = "";
    private static final String L_FONT = "minecraft:userprofile3";
    private static final int L_ADV = 162;
    private static final int L_NAV_CX = 95;   // v1.91.3: era 96 (N/M 1,5 px a destra del centro del riquadro)
    private static final char L_NAV = '';
    private static final char L_NAV_SH = '';
    private static final int NAV_MAX = 40;
    private static final char BAR_BASE = '';
    private static final char BAR_SHADOW = '';
    private static final String L_BAR_FONT = "minecraft:tiny3";
    private static final int L_BAR_CX = 95;
    private static final int L_BAR_MAX = 64;
    private static final int L_PER_PAGE = 21;
    private static final int[] L_X = {1, 2};
    private static final int[] L_BTN = {6, 7};
    private static final int L_PREV = 38;
    private static final int L_NEXT = 42;

    /** Popup admin piccolo (ANDAMENTO), ONDATA 4: font popup_admin4 U+E000, advance reale 166, 7 icone negli slot 19..25 (ONDATA 5) e 2 pulsanti conferma in basso. */
    private static final String COMPACT_FONT = Ondata5Glyphs.ANDAMENTO_FONT;   // ONDATA 5: popup_andamento5
    private static final String COMPACT_IMAGE = Ondata5Glyphs.ANDAMENTO_IMAGE;
    private static final int COMPACT_ADV = Ondata5Glyphs.ANDAMENTO_ADV;
    /** Font del testo nella barra del popup piccolo: lettere a y54..58. */
    private static final String COMPACT_BAR_FONT = "minecraft:tiny_y53";   // v1.91.2: lettere y54..58 al centro della barra y51..62 (prima y58 = sul bordo basso)

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ROME);
    private static final long DAY = 24L * 60 * 60 * 1000;

    // ==================================================================
    //  Tipi
    // ==================================================================

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        boolean dead;
        boolean popup;
        int reopens;
        int page;          // pagina della staffboard (anche per i popup: dove tornare)
        String sig = "";   // firma dei numeri importanti del titolo: se cambia la staffboard si riapre
        long openedAt;     // quando e' stata aperta (si riapre al massimo ogni REDRAW_MS)
        final Map<Integer, Runnable> actions = new HashMap<>();
        final Map<Integer, Runnable> rightActions = new HashMap<>();
        final Map<Integer, Runnable> dropActions = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** Una riga della staffboard: nome, lore, azioni, numero della cella (notify > 0 = gialla; info = grigia col numero). */
    private record Line(String label, boolean enabled, List<String> lore, Runnable left, Runnable right, Runnable drop,
                        int badge, String info) {
    }

    /** Voce di un popup lista: item, sinistro, destro; mark = "!" giallo in basso a destra (sanzionati). */
    private record Entry(ItemStack item, Runnable left, Runnable right, boolean mark, UUID head, char tile) {
        Entry(ItemStack item, Runnable left, Runnable right, boolean mark, UUID head) {
            this(item, left, right, mark, head, '\0');
        }

        Entry(ItemStack item, Runnable left, Runnable right) {
            this(item, left, right, false, null);
        }

        Entry(ItemStack item, Runnable left, Runnable right, UUID head) {
            this(item, left, right, false, head);
        }
    }

    private record Filter(String label, String key) {
    }

    private interface Reopen {
        void open(int filterIdx, int page);
    }

    private final BlockMania plugin;
    private final Map<UUID, Integer> lastPage = new HashMap<>();
    /** Filtri avanzati (shift+destro) per player e per lista ("online", "staff", "log"): spariscono alla chiusura vera. */
    private final Map<UUID, Map<String, List<Filter>>> advFilters = new HashMap<>();
    private final NamespacedKey seenTask;
    private final NamespacedKey seenStaff;
    private final NamespacedKey seenDenied;
    private final NamespacedKey seenDisc;
    private final NamespacedKey seenTag;
    private final NamespacedKey seenAnn;
    private BukkitTask task;

    public StaffBoard(BlockMania plugin) {
        this.plugin = plugin;
        this.seenTask = new NamespacedKey(plugin, "sb_seen_task");
        this.seenStaff = new NamespacedKey(plugin, "sb_seen_staff");
        this.seenDenied = new NamespacedKey(plugin, "sb_seen_denied");
        this.seenDisc = new NamespacedKey(plugin, "sb_seen_disc");
        this.seenTag = new NamespacedKey(plugin, "sb_seen_tag");
        this.seenAnn = new NamespacedKey(plugin, "sb_seen_ann");
    }

    /**
     * Ogni 5 secondi: chi ha la staffboard aperta vede le lore aggiornate (senza riaprire). Il titolo si ridisegna (cioe' la
     * GUI si riapre) solo se cambia un numero importante (notifiche, ticket, player online) e al massimo ogni 30 secondi:
     * riaprire disturba mouse e trascinamento.
     */
    public void start() {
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
    //  Chi la apre
    // ==================================================================

    /** /staffboard, /sb, /adminmania staffboard. */
    public void command(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Questo comando si usa solo in gioco: da console non puoi aprire la staffboard.");
            return;
        }
        open(p);
    }

    public void open(Player p) {
        if (!isStaff(p)) {
            GuiMsg.sendTiny(plugin, p, "&cNon puoi usare questo comando: è solo per lo staff e il tuo account non ha un ruolo staff. Chiedi a un admin.");
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
            return;
        }
        openPage(p, 0);   // ONDATA 4 punto 3: la staffboard si apre SEMPRE dalla pagina 1 (niente ultima pagina)
    }

    /** Staff come Tickets.isStaff (OP o un ruolo di adminmania.roles); lo staffer sospeso NON e' staff. */
    private boolean isStaff(Player p) {
        StaffDiscipline d = plugin.getStaffDiscipline();
        if (d != null && d.isSuspended(p.getUniqueId())) {
            return false;
        }
        Tickets t = plugin.getTickets();
        if (t != null) {
            return t.staffAccess(p);
        }
        AdminCommand a = plugin.getAdminCommand();
        return p.isOp() || (a != null && a.level(p) > 0);
    }

    /** Owner (DECISIONI DELL'UTENTE): da admin in su (admin, sr-admin, co-founder, founder) piu' OP. */
    private boolean isOwner(Player p) {
        if (p.isOp()) {
            return true;
        }
        AdminCommand a = plugin.getAdminCommand();
        return a != null && a.level(p) >= a.levelOfRole("admin");
    }

    private boolean can(Player p, String group, String verb) {
        AdminCommand a = plugin.getAdminCommand();
        return a != null && a.canDo(p, group, verb);
    }

    private void deny(Player p, String text) {
        GuiMsg.send(plugin, p, "&c" + text);
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
    }

    // ==================================================================
    //  Staffboard
    // ==================================================================

    private void openPage(Player p, int page) {
        if (!isStaff(p)) {
            p.closeInventory();
            return;
        }
        boolean owner = isOwner(p);
        int pg = Math.max(0, Math.min(pageCount(owner) - 1, page));
        lastPage.put(p.getUniqueId(), pg);
        List<Line> lines = pageLines(p, pg);
        int[] other = otherNotify(p, pg, owner);
        Holder h = new Holder();
        h.page = pg;
        GuiTitle g = new GuiTitle(plugin);
        drawBoard(g, p, pg, owner, lines, other, 0);
        h.sig = sig(p, lines, other);
        h.openedAt = System.currentTimeMillis();
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());
        fill(p, h, pg, owner, lines);
        p.openInventory(h.inventory);
    }

    private static int pageCount(boolean owner) {
        return owner ? PAGE_OWNER : PAGE_STAFF;
    }

    private List<Line> pageLines(Player p, int pg) {
        return pg == 0 ? page1(p) : pg == 1 ? page2(p) : page3(p);
    }

    /** Notifiche delle altre pagine: [0] verso la freccia precedente, [1] verso la successiva (puntini gialli). */
    private int[] otherNotify(Player p, int pg, boolean owner) {
        int prev = 0;
        int next = 0;
        for (int i = 0; i < pageCount(owner); i++) {
            if (i < pg) {
                prev += notifications(pageLines(p, i));
            } else if (i > pg) {
                next += notifications(pageLines(p, i));
            }
        }
        return new int[]{prev, next};
    }

    /** Per la bossbar (BarStack): notifiche totali della staffboard di questo staffer. */
    public int notificationsOf(Player p) {
        return totalNotifications(p, isOwner(p));
    }

    private int totalNotifications(Player p, boolean owner) {
        int n = 0;
        for (int i = 0; i < pageCount(owner); i++) {
            n += notifications(pageLines(p, i));
        }
        return n;
    }

    /** Ritorno alla staffboard (X delle GUI aperte da qui), sulla stessa pagina, al tick dopo. */
    private Runnable backTo(Player p, int page) {
        return () -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) {
                    openPage(p, page);
                }
            });
        };
    }

    /**
     * Disegna la staffboard nel titolo. dx = 0 nel titolo normale (immagine con advance dichiarato, cursore 7 px indietro),
     * 7 dentro uno sfondo da scurire (immagine con advance reale): stessa posizione al pixel.
     */
    private void drawBoard(GuiTitle g, Player p, int pg, boolean owner, List<Line> lines, int[] otherNotify, int dx) {
        g.at(-15, "&f" + IMAGE, FONT, dx == 0 ? IMG_ADV : IMG_REAL);
        if (dx == 0) {
            UserProfilePowers.topTitle(plugin, g, "staffboard");
        } else {
            UserProfilePowers.topTitleDim(plugin, g, "staffboard");
            UserProfilePowers.invVariant(g, UserProfilePowers.INV_HIGH);   // sfondo da task.png: inventario U+E000
        }
        navText(g, pg + 1, pageCount(owner), M_NAV_FONT, M_NAV, M_NAV_SH, M_NAV_CX, dx);
        if (otherNotify[0] > 0) {   // puntino giallo sulla freccia verso le pagine precedenti
            glyph(g, DOT, X_FONT, DOT_PREV_X, DOT_ADV, "&f", dx);
        }
        if (otherNotify[1] > 0) {   // ... e verso le successive
            glyph(g, DOT, X_FONT, DOT_NEXT_X, DOT_ADV, "&f", dx);
        }
        int badge = headBadge(p);
        if (badge > 0) {
            glyph(g, BADGE, X_FONT, BADGE_X, BADGE_ADV, "&f", dx);
            glyph(g, String.valueOf(brown(badge)), X_FONT, badge > 9 ? BADGE_NUM2_X : BADGE_NUM_X, badge > 9 ? 8 : 4, "&f", dx);
        }
        // scheda: icona e valore delle 3 celle
        String[] card = cardValues(p);
        for (int i = 0; i < 3; i++) {
            glyph(g, CARD_ICON, CARD_FONTS[i], CARD_ICON_X, CARD_ICON_ADVS[i], "&f", dx);
            whiteNum(g, card[i], CARD_FONTS[i], CARD_NUM_CX, CARD_NUM_MAX, dx);
        }
        // righe: riga spenta = velo, poi icona e nome grigi; accesa = icona, nome, cella numero gialla (o grigia col numero)
        for (int r = 0; r < 5; r++) {
            if (r >= lines.size()) {
                continue;   // riga vuota: resta disegnata nello sfondo, grigia
            }
            Line l = lines.get(r);
            String font = ROW_GLYPH_FONTS[r];
            String color = l.enabled() ? "&f" : OFF_COLOR;
            boolean wide = !l.enabled() && comingSoon(l.label());
            if (wide) {
                glyph(g, ROW_OFF_WIDE, font, ROW_OFF_X, ROW_OFF_ADV, "&f", dx);   // velo con barra larga, niente cella numero
            } else if (!l.enabled()) {
                glyph(g, ROW_OFF, font, ROW_OFF_X, ROW_OFF_ADV, "&f", dx);
            }
            int ic = iconIndex(l.label());
            if (wide) {
                ic = l.label().equals("TURNI") ? 20 : 21;   // icona gia' scurita: colore &f, non tingerla
                color = "&f";
            }
            if (ic >= 0) {
                glyph(g, String.valueOf((char) (ROW_ICON_BASE + ic)), ROW_ICON_FONTS[r], ROW_ICON_X, ROW_ICON_ADVS[ic], color, dx);
            }
            if (wide) {
                smallText(g, l.label(), ROW_FONTS[r], ROW_OFF_WIDE_LABEL_CX + dx, ROW_OFF_WIDE_LABEL_MAX, true, OFF_COLOR);
                continue;
            }
            if (l.enabled() && l.badge() > 0) {
                glyph(g, CELL_ON, font, CELL_X, CELL_ADV, "&f", dx);
                int n = l.badge();
                int adv = n > 9 ? 8 : 4;
                glyph(g, String.valueOf(brown(n)), font, CELL_NUM_CX - (adv - 1) / 2, adv, "&f", dx);
            } else if (l.enabled() && l.info() != null) {
                whiteNum(g, l.info(), font, CELL_NUM_CX, CELL_NUM_MAX, dx);
            }
            smallText(g, l.label(), ROW_FONTS[r], ROW_LABEL_CX + dx, ROW_LABEL_MAX, true, color);
        }
    }

    /** Cifra marrone (cella gialla, badge): 1..9, oltre "9+". */
    private static char brown(int n) {
        return (char) (BROWN_BASE + (n > 9 ? 9 : Math.max(1, n) - 1));
    }

    /** Sfondo dei popup: la staffboard a colori pieni (titolo compreso, cursore reale), la scurisce drawDimmed. */
    private Consumer<GuiTitle> under(Player p, int pg) {
        boolean owner = isOwner(p);
        List<Line> lines = pageLines(p, pg);
        int[] other = otherNotify(p, pg, owner);
        return g -> {
            drawBoard(g, p, pg, owner, lines, other, 7);
        };
    }

    /** Riapertura per titolo cambiato: al massimo una volta ogni 30 secondi. */
    private static final long REDRAW_MS = 30_000L;

    /**
     * Firma dei numeri importanti del titolo: notifiche delle righe, player online, puntini, badge, ticket presi, se c'e' un
     * incarico. NON il tempo dell'incarico (cambia di continuo: si legge nella lore e si aggiorna alla prossima riapertura).
     */
    private String sig(Player p, List<Line> lines, int[] other) {
        StringBuilder sb = new StringBuilder();
        for (Line l : lines) {
            sb.append(l.badge()).append(',').append(l.info()).append(',').append(l.enabled()).append(';');
        }
        String[] card = cardValues(p);
        sb.append(other[0]).append('/').append(other[1]).append('|').append(card[0]).append('|').append("-".equals(card[1])).append('|').append(card[2])
                .append('|').append(headBadge(p));
        return sb.toString();
    }

    private void refresh(Player p, Holder h) {
        if (!isStaff(p)) {
            p.closeInventory();
            return;
        }
        boolean owner = isOwner(p);
        List<Line> lines = pageLines(p, h.page);
        int[] other = otherNotify(p, h.page, owner);
        if (!sig(p, lines, other).equals(h.sig) && System.currentTimeMillis() - h.openedAt >= REDRAW_MS) {
            // numeri importanti cambiati: titolo nuovo (al massimo ogni 30 secondi), reinviato con lo stesso container id
            GuiTitle g = new GuiTitle(plugin);
            drawBoard(g, p, h.page, owner, lines, other, 0);
            GuiToast gt = plugin.getGuiToast();
            if (gt != null && gt.retitle(p, h.inventory, g.build())) {
                h.sig = sig(p, lines, other);
                h.openedAt = System.currentTimeMillis();
                fill(p, h, h.page, owner, lines);
            } else {
                openPage(p, h.page);
            }
            return;
        }
        fill(p, h, h.page, owner, lines);   // solo lore (es. player online): al volo
    }

    private static boolean comingSoon(String label) {
        return label.equals("TURNI") || label.equals("IN LAVORAZIONE");
    }

    private static int notifications(List<Line> lines) {
        int n = 0;
        for (Line l : lines) {
            n += Math.max(0, l.badge());
        }
        return n;
    }

    private void fill(Player p, Holder h, int pg, boolean owner, List<Line> lines) {
        h.actions.clear();
        h.rightActions.clear();
        h.dropActions.clear();
        UUID me = p.getUniqueId();
        put(h, S_CLOSE, pane("&cchiudi", List.of()), () -> {
            p.closeInventory();
        });
        int pages = pageCount(owner);
        String pgLore = "&7pagina: &f" + (pg + 1) + "&8/&f" + pages;
        put(h, S_PREV, pane(pg > 0 ? "&epagina precedente" : "&8pagina precedente", List.of(pgLore)), pg > 0 ? () -> {
            openPage(p, pg - 1);
        } : null);
        put(h, S_NEXT, pane(pg < pages - 1 ? "&epagina successiva" : "&8pagina successiva", List.of(pgLore)), pg < pages - 1 ? () -> {
            openPage(p, pg + 1);
        } : null);
        put(h, S_BAR, pane("&fstaffboard", List.of(pgLore)), null);
        int total = totalNotifications(p, owner);
        put(h, S_INFO, pane("&6info", List.of(
                "&7grado: &f" + roleName(p),
                "&7notifiche: &f" + total,
                "&7player online: &f" + Bukkit.getOnlinePlayers().size())), null);

        // scheda: testa. ONDATA 4 punto 9: UN SOLO comando, "clicca per aprire il profilo" (via grado, id, tutor e disciplina)
        List<String> hl = List.of("&eclicca per aprire il profilo");
        Runnable myProfile = () -> {
            markSeen(p, seenDisc);
            plugin.getStaffProfile().open(p, me, StaffProfileGui.PG_STATS, backTo(p, pg));
        };
        h.inventory.setItem(S_HEAD, Heads.head2d(me, true, plugin.text("&f" + p.getName()), lore(hl)));
        h.actions.put(S_HEAD, myProfile);
        put(h, S_HEAD_REST, pane("&f" + p.getName(), hl), myProfile);
        Heads.whenReady(me, () -> {
            if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == h) {
                h.inventory.setItem(S_HEAD, Heads.head2d(me, true, plugin.text("&f" + p.getName()), lore(hl)));
            }
        });

        // celle della scheda
        StaffStats.Ratings rt = plugin.getStaffStats() == null ? null : plugin.getStaffStats().ratings(me);
        put(h, S_CARD[0], pane("&estelle", List.of(
                "&7stelle 7 giorni: &f" + stars(rt == null ? 0 : rt.avg7(), rt == null ? 0 : rt.n7()),
                "&7stelle 30 giorni: &f" + stars(rt == null ? 0 : rt.avg30(), rt == null ? 0 : rt.n30()),
                "",
                "&eclicca per aprire il profilo")), myProfile);
        StaffTasks st = plugin.getStaffTasks();
        StaffTasks.Charge ch = st == null ? null : st.chargeOf(me);
        List<String> cl = new ArrayList<>();
        if (ch == null) {
            cl.add("&7incarico: &fnessuno");
        } else {
            StaffTasks.Task k = st.get(ch.taskId());
            int n = k == null ? 0 : orderNumber(k, ch.orderId());
            cl.add("&7incarico: &fTask #" + ch.taskId() + (n > 0 ? ", ordine " + n : ""));
            cl.add("&7mancano: &f" + minutesLeft(ch) + (minutesLeft(ch) == 1 ? " minuto" : " minuti"));
            cl.add("&7scade: &f" + DATE.format(Instant.ofEpochMilli(ch.expiresAt())));
            cl.add("");
            cl.add("&eclicca per aprire l'incarico");
        }
        put(h, S_CARD[1], pane("&eincarico", cl), ch == null || plugin.getTaskGui() == null ? null : () -> {
            plugin.getTaskGui().openCharge(p, backTo(p, pg));
        });
        int[] tk = ticketCounts(p);
        Tickets tickets = plugin.getTickets();
        int limit = tickets == null ? 0 : tickets.staffLimit();
        put(h, S_CARD[2], pane("&eticket", List.of(
                "&7ticket presi: &f" + tk[2] + "/" + limit,
                "&7non letti: &f" + tk[1],
                "",
                "&eclicca per aprire i tuoi")), plugin.getTicketStaffGui() == null ? null : () -> {
            plugin.getTicketStaffGui().open(p, backTo(p, pg));
        });

        // righe
        for (int r = 0; r < 5; r++) {
            int[] slots = rowSlots(r);
            if (r >= lines.size()) {
                for (int s : slots) {
                    h.inventory.setItem(s, null);
                }
                continue;
            }
            Line l = lines.get(r);
            if (!l.enabled()) {
                // spenta: solo il nome (le voci "in arrivo" mostrano anche la lore)
                put(h, slots, pane("&8" + l.label().toLowerCase(Locale.ROOT), l.lore().isEmpty() ? List.of() : List.of(l.lore().get(0))), null);
                continue;
            }
            put(h, slots, pane("&f&l" + l.label(), l.lore()), l.left());
            if (l.right() != null) {
                putRight(h, slots, l.right());
            }
            if (l.drop() != null) {
                for (int s : slots) {
                    h.dropActions.put(s, l.drop());
                }
            }
        }
    }

    // ==================================================================
    //  Pagina 1: TASK, TICKET, PROFILI, REGOLAMENTO, PLAYER ONLINE
    // ==================================================================

    private List<Line> page1(Player p) {
        List<Line> out = new ArrayList<>();
        int pg = 0;
        // TASK
        int[] tc = taskCounts(p);
        StaffTasks st = plugin.getStaffTasks();
        StaffTasks.Charge ch = st == null ? null : st.chargeOf(p.getUniqueId());
        List<String> tl = new ArrayList<>();
        tl.add("&7gli ordini da fare e il tuo incarico");
        tl.add("");
        tl.add("&7ordini prendibili: &f" + tc[0]);
        if (tc[1] > 0) {
            tl.add("&7novita' nelle tue task: &f" + tc[1]);
        }
        if (ch != null) {
            tl.add("&7incarico: &fTask #" + ch.taskId() + "&7, scade alle &f"
                    + DateTimeFormatter.ofPattern("HH:mm").withZone(ROME).format(Instant.ofEpochMilli(ch.expiresAt())));
            tl.add("&7mancano: &f" + minutesLeft(ch) + (minutesLeft(ch) == 1 ? " minuto" : " minuti"));
        }
        tl.add("");
        tl.add(ch != null ? "&esinistro apri &8| &edestro incarico" : "&esinistro apri &8| &edestro da fare");
        boolean taskOk = plugin.getTaskGui() != null && st != null;
        out.add(new Line("TASK", taskOk, tl, () -> {
            markSeen(p, seenTask);
            plugin.getTaskGui().open(p, backTo(p, pg));
        }, () -> {
            markSeen(p, seenTask);
            plugin.getTaskGui().openCharge(p, backTo(p, pg));
        }, null, tc[0] + tc[1], null));

        // TICKET
        int[] tk = ticketCounts(p);
        boolean ticketOk = plugin.getTicketStaffGui() != null && plugin.getTickets() != null;
        out.add(new Line("TICKET", ticketOk, List.of(
                "&7i ticket dei player: prendili e rispondi",
                "",
                "&7da prendere: &f" + tk[0],
                "&7non letti nei tuoi: &f" + tk[1],
                "",
                "&esinistro apri &8| &edestro da prendere &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca"), () -> {
            plugin.getTicketStaffGui().open(p, backTo(p, pg));
        }, () -> {
            plugin.getTicketStaffGui().openSection(p, "open", backTo(p, pg));
        }, () -> {
            askTicket(p, pg);
        }, tk[0] + tk[1], null));

        // PROFILI
        boolean profOk = can(p, "profile", "see") && plugin.getUserProfile() != null;
        out.add(new Line("PROFILI", profOk, List.of(
                "&7cerca un player e apri il suo profilo",
                "",
                "&7cerca: &fnick, u-id o s-id",
                "",
                "&esinistro cerca"), () -> {
            askPlayer(p, pg, false);
        }, null, null, 0, null));

        // REGOLAMENTO
        boolean rulesOk = can(p, "sanctions", "see") && plugin.getRulesGui() != null;
        int ru = plugin.getRules() == null ? 0 : plugin.getRules().all().size();
        int rs = plugin.getStaffRules() == null ? 0 : plugin.getStaffRules().all().size();
        out.add(new Line("REGOLAMENTO", rulesOk, List.of(
                "&7le regole dei player e quelle dello staff",
                "",
                "&7regole utenti: &f" + ru,
                "&7regole staff: &f" + rs,
                "",
                "&esinistro utenti &8| &edestro staff"), () -> {
            plugin.getRulesGui().open(p, backTo(p, pg));
        }, () -> {
            if (plugin.getStaffRulesGui() != null) {
                plugin.getStaffRulesGui().open(p, backTo(p, pg));
            }
        }, null, 0, null));

        out.add(onlineLine(p, pg));
        return out;
    }

    /** PLAYER ONLINE (numero grigio: informazione, non notifica): sempre l'ultimo slot di ogni pagina. */
    private Line onlineLine(Player p, int pg) {
        // PLAYER ONLINE (numero grigio: informazione, non notifica)
        int online = Bukkit.getOnlinePlayers().size();
        int staffOnline = 0;
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (isStaffId(o.getUniqueId())) {
                staffOnline++;
            }
        }
        boolean onlineOk = can(p, "profile", "see") && plugin.getUserProfile() != null;
        return new Line("PLAYER ONLINE", onlineOk, List.of(
                "&7i player collegati adesso",
                "",
                "&7online: &f" + online,
                "&7staff online: &f" + staffOnline,
                "",
                "&esinistro apri &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca"), () -> {
            openOnline(p, pg, 0, 0);
        }, null, () -> {
            askFilter(p, "online", () -> {
                openOnline(p, pg, 0, 0);
            }, n -> {
                openOnline(p, pg, n, 0);
            }, ONLINE_FILTERS.size());
        }, 0, String.valueOf(Math.min(999, online)));
    }

    // ==================================================================
    //  Pagina 2 (tutto lo staff): TAG, TURNI, ANNUNCI STAFF, IN LAVORAZIONE, PLAYER ONLINE
    // ==================================================================

    private List<Line> page2(Player p) {
        List<Line> out = new ArrayList<>();
        int pg = 1;
        // TAG
        List<TagInfo> tags = tagsFor(p.getUniqueId());
        long seenT = seen(p, seenTag);
        int fresh = 0;
        for (TagInfo t : tags) {
            if (t.time() > seenT) {
                fresh++;
            }
        }
        out.add(new Line("TAG", plugin.getTickets() != null, List.of(
                "&7i ticket in cui un collega ti ha taggato",
                "",
                "&7tag ricevuti: &f" + tags.size(),
                "&7nuovi: &f" + fresh,
                "",
                "&esinistro apri"), () -> {
            markSeen(p, seenTag);
            openTags(p, 0);
        }, null, null, fresh, null));

        out.add(new Line("TURNI", plugin.getShiftsGui() != null, List.of(
                "&7prenota i tuoi turni di servizio",
                "",
                "&esinistro apri"), () -> {
            plugin.getShiftsGui().open(p, backTo(p, pg));
        }, null, null, 0, null));

        // INFO TURNI: ONDATA 4 punto 5, non e' piu' qui: e' la terza pagina dello staffprofile (Chiara6/Marco6).

        // ANNUNCI STAFF
        boolean admin = isOwner(p);
        long seenA = seen(p, seenAnn);
        int newAnn = 0;
        for (Announcement a : announcements()) {
            if (a.ts() > seenA && !p.getUniqueId().equals(a.by())) {
                newAnn++;
            }
        }
        out.add(new Line("ANNUNCI STAFF", true, List.of(
                "&7gli avvisi per tutto lo staff",
                "",
                "&7annunci: &f" + announcements().size(),
                "&7nuovi: &f" + newAnn,
                "",
                admin ? "&esinistro apri &8| &f" + KeyIcons.SHIFT_RIGHT + "&e nuovo annuncio" : "&esinistro apri"), () -> {
            markSeen(p, seenAnn);
            openAnnouncements(p, 0);
        }, null, admin ? () -> {
            markSeen(p, seenAnn);
            askAnnouncement(p);
        } : null, newAnn, null));

        // CLASSIFICA STAFF (ONDATA 5 punto D): lo slot vuoto di pagina 2; PLAYER ONLINE resta l'ultimo
        out.add(new Line("CLASSIFICA STAFF", plugin.getStaffRoles() != null, List.of(
                "&7chi ha fatto di piu' tra gli staffer",
                "",
                "&7filtri: &ftotale, attivita', produttivita', ticket, task, sanzioni, stelle",
                "",
                "&esinistro apri"), () -> {
            openRanking(p, 1, 0, 0);
        }, null, null, 0, null));

        out.add(onlineLine(p, pg));
        return out;
    }

    // ==================================================================
    //  Pagina 3 (owner = da admin in su, piu' OP): STAFFPROFILE, LISTA STAFF, RESOCONTO (+ANDAMENTO), ARCHIVIO TURNI, PLAYER ONLINE
    // ==================================================================

    private List<Line> page3(Player p) {
        List<Line> out = new ArrayList<>();
        int pg = 2;
        out.add(new Line("STAFFPROFILE", plugin.getStaffProfile() != null, List.of(
                "&7il profilo di uno staffer: grado e disciplina",
                "",
                "&7cerca: &fnick o s-id",
                "",
                "&esinistro cerca &8| &edestro il mio"), () -> {
            askPlayer(p, pg, true);
        }, () -> {
            plugin.getStaffProfile().open(p, p.getUniqueId(), 0, backTo(p, pg));
        }, null, 0, null));

        int[] sc = staffCounts(p);
        out.add(new Line("LISTA STAFF", plugin.getStaffRoles() != null, List.of(
                "&7tutti gli staffer con il loro grado",
                "",
                "&7staffer: &f" + sc[0],
                "&7sospensioni che finiscono entro 24 ore: &f" + sc[1],
                "&7cambi di grado nuovi: &f" + sc[2],
                "",
                "&esinistro apri &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca"), () -> {
            markSeen(p, seenStaff);
            openStaffList(p, 0, 0);
        }, null, () -> {
            markSeen(p, seenStaff);
            askFilter(p, "staff", () -> {
                openStaffList(p, 0, 0);
            }, n -> {
                openStaffList(p, n, 0);
            }, staffFilters().size());
        }, sc[1] + sc[2], null));

        int denied = deniedUnseen(p);
        out.add(new Line("RESOCONTO", true, List.of(
                "&7tutte le azioni dello staff: give, sanzioni, regole e altro",
                "",
                "&7azioni negate oggi non viste: &f" + denied,
                "",
                "&esinistro andamento &8| &edestro resoconto &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca"), () -> {
            openTrend(p);
        }, () -> {
            markSeen(p, seenDenied);
            openLog(p, 0, 0);
        }, () -> {
            markSeen(p, seenDenied);
            askFilter(p, "log", () -> {
                openLog(p, 0, 0);
            }, n -> {
                openLog(p, n, 0);
            }, LOG_FILTERS.size());
        }, denied, null));

        // ARCHIVIO TURNI (ONDATA 5 punto E): al posto di ANDAMENTO, che ora e' il click sinistro di RESOCONTO
        int nDays = plugin.getInfoTurniGui() == null ? 0 : plugin.getInfoTurniGui().archiveDays().size();
        out.add(new Line("ARCHIVIO TURNI", plugin.getInfoTurniGui() != null && plugin.getShiftsGui() != null, List.of(
                "&7i giorni dei turni salvati a mezzanotte",
                "",
                "&7giorni salvati: &f" + nDays,
                "",
                "&esinistro apri"), () -> {
            openArchiveTurni(p, 0);
        }, null, null, 0, null));

        out.add(onlineLine(p, pg));
        return out;
    }

    // ==================================================================
    //  TAG: chi ti ha taggato nei ticket (letti dalle note "X ha taggato Y: motivo" di Tickets.staffLog)
    // ==================================================================

    private record TagInfo(int ticket, UUID by, String byName, String target, long time, String reason, String where) {
    }

    private List<TagInfo> tagCache = List.of();
    private long tagCacheAt;

    /** Tutti i tag di tutti i ticket (cache 5 secondi): le note sono "NomeTagger ha taggato NomeTaggato: motivo". */
    private List<TagInfo> allTags() {
        long now = System.currentTimeMillis();
        if (now - tagCacheAt < 5000) {
            return tagCache;
        }
        tagCacheAt = now;
        Tickets tk = plugin.getTickets();
        if (tk == null) {
            tagCache = List.of();
            return tagCache;
        }
        Map<Integer, String> where = new HashMap<>();
        for (Tickets.StaffTicket v : tk.staffTickets(null)) {
            where.put(v.id(), "ticket #" + v.id() + " (" + v.categoryLabel() + ")");
        }
        List<TagInfo> out = new ArrayList<>();
        for (Tickets.StaffLogLine l : tk.staffLog(null, true)) {
            if (!"TAG".equals(l.event()) || l.text() == null) {
                continue;
            }
            int k = l.text().indexOf(" ha taggato ");
            if (k < 0) {
                continue;
            }
            String rest = l.text().substring(k + " ha taggato ".length());
            int c = rest.indexOf(": ");
            String target = (c < 0 ? rest : rest.substring(0, c)).trim();
            String reason = c < 0 ? "" : rest.substring(c + 2).trim();
            out.add(new TagInfo(l.ticketId(), l.by(), l.byName(), target, l.time(), reason,
                    where.getOrDefault(l.ticketId(), "ticket #" + l.ticketId())));
        }
        tagCache = out;   // staffLog e' gia' dal piu' recente
        return out;
    }

    private List<TagInfo> tagsFor(UUID me) {
        String name = UserProfilePowers.nameOf(me);
        List<TagInfo> out = new ArrayList<>();
        for (TagInfo t : allTags()) {
            if (name != null && t.target().equalsIgnoreCase(name)) {
                out.add(t);
            }
        }
        return out;
    }

    /** Popup TAG: testa 2D di chi ti ha taggato, motivo e dove; il click apre il ticket. */
    private void openTags(Player p, int page) {
        int pg = 1;
        List<Entry> rows = new ArrayList<>();
        Runnable self = () -> {
            openTags(p, page);
        };
        Tickets tk = plugin.getTickets();
        for (TagInfo t : tagsFor(p.getUniqueId())) {
            List<String> l = new ArrayList<>();
            l.add("&7da: &f" + clean(t.byName()));
            l.add("&7motivo: &f" + (t.reason().isEmpty() ? "-" : clean(t.reason())));
            l.add("&7dove: &f" + clean(t.where()));
            l.add("&7quando: &f" + DATE.format(Instant.ofEpochMilli(t.time())));
            l.add("");
            l.add("&esinistro apri il ticket");
            String nm = t.byName() == null || t.byName().isBlank() ? "?" : clean(t.byName());
            ItemStack item = t.by() != null
                    ? Heads.head2d(t.by(), false, plugin.text("&f" + nm), lore(l))
                    : icon("ticket_ev_tag", "&f" + nm, l);
            int tid = t.ticket();
            rows.add(new Entry(item, tk == null ? null : () -> {
                tk.openChatFrom(p, tid, self);
            }, null, t.by()));
        }
        String bar = "tag";
        listPopup(p, pg, bar, List.of(new Filter(bar, "")), 0, page, rows, (f, n) -> {
            openTags(p, n);
        }, () -> {
            openPage(p, pg);
        }, null, null, null);
    }

    // ==================================================================
    //  ANNUNCI STAFF (yml semplice: staffboard_annunci.yml)
    // ==================================================================

    private record Announcement(int id, UUID by, String byName, long ts, String text) {
    }

    private List<Announcement> annList;

    private File annFile() {
        return new File(plugin.getDataFolder(), "staffboard_annunci.yml");
    }

    /** Annunci dal piu' recente (caricati la prima volta, poi in memoria). */
    private List<Announcement> announcements() {
        if (annList != null) {
            return annList;
        }
        List<Announcement> out = new ArrayList<>();
        File f = annFile();
        if (f.isFile()) {
            org.bukkit.configuration.file.YamlConfiguration y = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(f);
            org.bukkit.configuration.ConfigurationSection sec = y.getConfigurationSection("annunci");
            if (sec != null) {
                for (String k : sec.getKeys(false)) {
                    String by = sec.getString(k + ".by", "");
                    UUID u = null;
                    try {
                        u = by.isEmpty() ? null : UUID.fromString(by);
                    } catch (IllegalArgumentException ignored) {
                        // id non valido: autore sconosciuto
                    }
                    try {
                        out.add(new Announcement(Integer.parseInt(k), u, sec.getString(k + ".nome", "?"), sec.getLong(k + ".ts"),
                                sec.getString(k + ".testo", "")));
                    } catch (NumberFormatException ignored) {
                        // chiave non numerica: voce ignorata
                    }
                }
            }
        }
        out.sort((a, b) -> Long.compare(b.ts(), a.ts()));
        annList = out;
        return annList;
    }

    private void saveAnnouncements() {
        org.bukkit.configuration.file.YamlConfiguration y = new org.bukkit.configuration.file.YamlConfiguration();
        for (Announcement a : announcements()) {
            String k = "annunci." + a.id();
            y.set(k + ".by", a.by() == null ? "" : a.by().toString());
            y.set(k + ".nome", a.byName());
            y.set(k + ".ts", a.ts());
            y.set(k + ".testo", a.text());
        }
        try {
            y.save(annFile());
        } catch (IOException ex) {
            plugin.getLogger().warning("StaffBoard: annunci non salvati: " + ex.getMessage());
        }
    }

    /** Annuncio di sistema (Global Search...): compare in ANNUNCI STAFF con il pallino delle novita' e avvisa lo staff online. */
    public void postSystemAnnouncement(String author, String text) {
        int id = 1;
        for (Announcement a : announcements()) {
            id = Math.max(id, a.id() + 1);
        }
        String txt = text == null ? "" : (text.length() > 300 ? text.substring(0, 300) : text);
        announcements().add(0, new Announcement(id, null, author, System.currentTimeMillis(), txt));
        saveAnnouncements();
    }

    private void openAnnouncements(Player p, int page) {
        int pg = 1;
        boolean admin = isOwner(p);
        List<Entry> rows = new ArrayList<>();
        for (Announcement a : announcements()) {
            List<String> l = new ArrayList<>();
            l.add("&7da: &f" + clean(a.byName()));
            l.add("&7quando: &f" + DATE.format(Instant.ofEpochMilli(a.ts())));
            String gsCode = null;
            String shown = a.text();
            if (shown != null && shown.startsWith("GSCODE:") && shown.indexOf('|') > 7) {
                gsCode = shown.substring(7, shown.indexOf('|'));
                shown = shown.substring(shown.indexOf('|') + 1);
            }
            l.add("&f" + clean(shown));
            if (gsCode != null) {
                l.add("");
                l.add("&eclicca per vedere l'oggetto");
            }
            final String code = gsCode;
            rows.add(new Entry(icon("task_testo", "&eannuncio &7- &f" + clean(a.byName()), l),
                    code == null ? null : () -> {
                        p.closeInventory();
                        p.performCommand("gsearch codice " + code);
                    }, null));
        }
        String bar = "annunci staff";
        ItemStack blue = admin ? pane("&bnuovo annuncio", List.of("&7lo vedono tutti gli staffer", "", "&eclicca per scriverlo")) : null;
        listPopup(p, pg, bar, List.of(new Filter(bar, "")), 0, page, rows, (f, n) -> {
            openAnnouncements(p, n);
        }, () -> {
            openPage(p, pg);
        }, blue, admin ? () -> {
            askAnnouncement(p);
        } : null, null);
    }

    /** Solo admin in su: incudine col testo, conferma, salvataggio e notifica a tutto lo staff online. */
    private void askAnnouncement(Player p) {
        int pg = 1;
        if (!isOwner(p)) {
            deny(p, "Non puoi farlo: serve almeno il grado admin.");
            openPage(p, pg);
            return;
        }
        plugin.getProfileUi().askText(p, "testo dell'annuncio", "NUOVO ANNUNCIO", "", text -> {
            String q = text == null ? "" : text.trim();
            if (q.isEmpty()) {
                openAnnouncements(p, 0);
                return;
            }
            String txt = q.length() > 300 ? q.substring(0, 300) : q;
            plugin.getProfileUi().confirmOver(p, "Pubblicare l'annuncio?", under(p, pg), () -> {
                if (!p.isOnline() || !isOwner(p)) {   // il grado puo' essere cambiato mentre il popup era aperto
                    return;
                }
                int id = 1;
                for (Announcement a : announcements()) {
                    id = Math.max(id, a.id() + 1);
                }
                announcements().add(0, new Announcement(id, p.getUniqueId(), p.getName(), System.currentTimeMillis(), txt));
                saveAnnouncements();
                for (Player o : Bukkit.getOnlinePlayers()) {
                    if (!o.equals(p) && isStaff(o)) {
                        o.sendMessage(plugin.text("&e[staffboard] &fnuovo annuncio staff da &e" + clean(p.getName()))
                                .clickEvent(ClickEvent.runCommand("/staffboard"))
                                .hoverEvent(HoverEvent.showText(plugin.color("&7apri la staffboard"))));
                    }
                }
                openAnnouncements(p, 0);
            }, () -> {
                openAnnouncements(p, 0);
            });
        }, () -> {
            openAnnouncements(p, 0);
        });
    }

    // ==================================================================
    //  Conteggi e notifiche
    // ==================================================================

    /** [0] ordini che il mio grado puo' prendere, [1] eventi delle mie task (fatti da altri) non visti. */
    private int[] taskCounts(Player p) {
        StaffTasks t = plugin.getStaffTasks();
        if (t == null) {
            return new int[]{0, 0};
        }
        int free = 0;
        for (StaffTasks.Task k : t.list(StaffTasks.Status.APERTA)) {
            for (StaffTasks.Order o : k.orders()) {
                if (o.status() == StaffTasks.Status.APERTA && t.chargeOn(k.id(), o.id()) == null && t.canTake(p, k, o) == null) {
                    free++;
                }
            }
        }
        long seen = seen(p, seenTask);
        int news = 0;
        UUID me = p.getUniqueId();
        for (StaffTasks.LogEntry e : t.log(me)) {
            if (e.ts() > seen && !me.equals(e.by())) {
                news++;
            }
        }
        return new int[]{free, news};
    }

    /** [0] ticket da prendere, [1] non letti nei miei, [2] ticket presi da me (aperti). */
    private int[] ticketCounts(Player p) {
        Tickets tk = plugin.getTickets();
        if (tk == null) {
            return new int[]{0, 0, 0};
        }
        UUID me = p.getUniqueId();
        int free = 0;
        int unread = 0;
        int mine = 0;
        for (Tickets.StaffTicket v : tk.staffTickets(me)) {
            if (v.status() == 2) {
                continue;
            }
            if (v.staffIds().isEmpty()) {
                free++;
            }
            if (v.staffIds().contains(me)) {
                mine++;
                unread += v.unread();
            }
        }
        return new int[]{free, unread, mine};
    }

    /** [0] staffer pexati, [1] sospensioni che finiscono entro 24 ore, [2] cambi di grado (pex/depex) non visti. */
    private int[] staffCounts(Player p) {
        StaffRoles roles = plugin.getStaffRoles();
        StaffDiscipline d = plugin.getStaffDiscipline();
        StaffStats stats = plugin.getStaffStats();
        if (roles == null) {
            return new int[]{0, 0, 0};
        }
        long now = System.currentTimeMillis();
        long seen = seen(p, seenStaff);
        int pexed = 0;
        int ending = 0;
        int changes = 0;
        for (UUID id : roles.knownStaff()) {
            if (roles.roleOf(id) != null || !roles.specialsOf(id).isEmpty()) {
                pexed++;
            }
            if (d != null) {
                long until = d.suspendedUntil(id);
                if (until > now && until - now <= DAY) {
                    ending++;
                }
            }
            if (stats != null) {
                for (StaffStats.CareerEntry c : stats.career(id)) {
                    if (c.ts() > seen) {
                        changes++;
                    }
                }
            }
        }
        return new int[]{pexed, ending, changes};
    }

    /** Righe NEGATO di oggi nel registro adminmania.log dopo l'ultima apertura del resoconto. */
    private int deniedUnseen(Player p) {
        long seen = seen(p, seenDenied);
        String today = LocalDate.now(ROME).toString();
        int n = 0;
        for (String line : logTail()) {
            if (line.startsWith(today) && line.contains("| NEGATO") && logTime(line) > seen) {
                n++;
            }
        }
        return n;
    }

    /**
     * Badge sulla testa: quanti warn staff / depex non ancora visti (si spegne aprendo il proprio staffprofile). Il nuovo
     * tutor non ha una data salvata (StaffDiscipline.tutorOf): non entra nel conteggio.
     */
    private int headBadge(Player p) {
        StaffDiscipline d = plugin.getStaffDiscipline();
        if (d == null) {
            return 0;
        }
        long seen = seen(p, seenDisc);
        int n = 0;
        for (StaffDiscipline.Entry e : d.entries(p.getUniqueId(), null)) {
            if (e.ts() > seen && e.kind() != StaffDiscipline.Kind.SUSPEND) {
                n++;
            }
        }
        return n;
    }

    /** Minuti che mancano all'incarico, arrotondati per eccesso (0 solo quando e' scaduto). */
    private static long minutesLeft(StaffTasks.Charge ch) {
        long ms = Math.max(0, StaffTasks.remainingMs(ch));
        return (ms + 59_999L) / 60_000L;
    }

    /** Valori delle 3 celle della scheda: stelle 7 giorni, minuti dell'incarico, ticket presi x/limite. */
    private String[] cardValues(Player p) {
        StaffStats.Ratings rt = plugin.getStaffStats() == null ? null : plugin.getStaffStats().ratings(p.getUniqueId());
        String stars = rt == null || rt.n7() == 0 ? "-" : String.format(Locale.ROOT, "%.1f", rt.avg7());
        StaffTasks st = plugin.getStaffTasks();
        StaffTasks.Charge ch = st == null ? null : st.chargeOf(p.getUniqueId());
        String left = ch == null ? "-" : String.valueOf(minutesLeft(ch));   // in minuti: cambia una volta al minuto
        int[] tk = ticketCounts(p);
        int limit = plugin.getTickets() == null ? 0 : plugin.getTickets().staffLimit();
        return new String[]{stars, left, tk[2] + "/" + limit};
    }

    private long seen(Player p, NamespacedKey key) {
        Long v = p.getPersistentDataContainer().get(key, PersistentDataType.LONG);
        return v == null ? 0L : v;
    }

    private void markSeen(Player p, NamespacedKey key) {
        p.getPersistentDataContainer().set(key, PersistentDataType.LONG, System.currentTimeMillis());
    }

    /** All'ingresso, solo se ci sono notifiche: messaggio tiny cliccabile che apre la staffboard. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !isStaff(p)) {
                return;
            }
            int n = totalNotifications(p, isOwner(p));
            if (n <= 0) {
                return;
            }
            Component msg = plugin.text("&eHAI " + n + (n == 1 ? " NOTIFICA" : " NOTIFICHE") + " NELLA STAFFBOARD.")
                    .clickEvent(ClickEvent.runCommand("/staffboard"))
                    .hoverEvent(HoverEvent.showText(plugin.color("&7apri la staffboard")));
            p.sendMessage(msg);
        }, 60L);
    }

    // ==================================================================
    //  Ricerche (incudine; testo lungo: popup "continua in chat" di askText)
    // ==================================================================

    /** TICKET, Q: #12 / 12 / codice -> chat del ticket; nick -> il suo ticket aperto piu' recente. */
    private void askTicket(Player p, int pg) {
        Tickets tk = plugin.getTickets();
        if (tk == null) {
            return;
        }
        plugin.getProfileUi().askText(p, "numero, codice o nick", "CERCA TICKET", "", text -> {
            String q = text == null ? "" : text.trim();
            int id = tk.ticketIdOf(q);
            if (id < 0 && !q.isEmpty()) {
                // nick (anche scritto male): il ticket del nome piu' simile (soglia SIM_PICK); a parita' prima aperto, poi il piu' recente
                Tickets.StaffTicket best = null;
                double bestScore = 0;
                for (Tickets.StaffTicket v : tk.staffTickets(p.getUniqueId())) {
                    if (v.ownerName() == null) {
                        continue;
                    }
                    double sc = similarity(q, v.ownerName());
                    if (sc < SIM_PICK) {
                        continue;
                    }
                    boolean better = best == null || sc > bestScore + 1e-9;
                    if (!better && Math.abs(sc - bestScore) <= 1e-9) {
                        boolean bestClosed = best.status() == 2;
                        boolean vClosed = v.status() == 2;
                        better = (bestClosed && !vClosed) || (bestClosed == vClosed && v.created() > best.created());
                    }
                    if (better) {
                        best = v;
                        bestScore = sc;
                    }
                }
                id = best == null ? -1 : best.id();
            }
            if (id < 0) {
                deny(p, "Non ho trovato nessun ticket per \"" + clean(q) + "\".");
                openPage(p, pg);
                return;
            }
            tk.openChatFrom(p, id, backTo(p, pg));
        }, () -> {
            openPage(p, pg);
        });
    }

    /**
     * PROFILI (staff = false) / STAFFPROFILE (staff = true): u-id / s-id esatto o nick esatto = apre subito; altrimenti
     * tutti i nomi simili in un popup di teste.
     */
    private void askPlayer(Player p, int pg, boolean staff) {
        plugin.getProfileUi().askText(p, staff ? "nick o s-id" : "nick, u-id o s-id", staff ? "CERCA STAFFER" : "CERCA PLAYER", "", text -> {
            String q = text == null ? "" : text.trim();
            if (q.isEmpty()) {
                openPage(p, pg);
                return;
            }
            UUID exact = null;
            boolean idQuery = q.matches("(?i)[us]-\\d+");
            if (plugin.getPlayerIds() != null && idQuery) {
                exact = plugin.getPlayerIds().byId(q.toLowerCase(Locale.ROOT));
            }
            Map<UUID, String> names = staff ? staffNames() : allKnownPlayers();
            if (exact == null && !idQuery) {
                for (Map.Entry<UUID, String> e : names.entrySet()) {
                    if (e.getValue().equalsIgnoreCase(q)) {
                        exact = e.getKey();
                        break;
                    }
                }
            }
            if (exact != null && (!staff || isStaffId(exact) || wasStaff(exact))) {
                openProfile(p, exact, staff, backTo(p, pg));
                return;
            }
            // nessun match esatto: i nomi piu' simili (anche scritti male) tra tutti i player noti, online e offline
            List<UUID> found = idQuery ? List.of() : similar(q, names);
            openResults(p, pg, q, found, staff, 0);
        }, () -> {
            openPage(p, pg);
        });
    }

    private void openProfile(Player p, UUID id, boolean staff, Runnable back) {
        if (staff) {
            plugin.getStaffProfile().open(p, id, 0, back);
        } else {
            plugin.getUserProfile().open(p, id, back);
        }
    }

    /** Risultati della ricerca: popup teste ordinate per somiglianza (barra SIMILI A 'nick'); nessuno = barra "NESSUN NICK" e il blu "CERCA ANCORA". */
    private void openResults(Player p, int pg, String q, List<UUID> found, boolean staff, int page) {
        List<Entry> rows = new ArrayList<>();
        Runnable self = () -> {
            openResults(p, pg, q, found, staff, page);
        };
        for (UUID id : found) {
            rows.add(headEntry(p, id, self, staff));
        }
        String bar = found.isEmpty() ? (q.matches("(?i)[us]-\\d+") ? "NESSUN ID" : "NESSUN NICK") : similarBar(q);
        listPopup(p, pg, bar, List.of(new Filter(bar, "")), 0, page, rows, (f, n) -> {
            openResults(p, pg, q, found, staff, n);
        }, () -> {
            openPage(p, pg);
        }, pane("&bcerca ancora", List.of("&7cercato: &f" + clean(q), "", "&eclicca per cercare ancora")), () -> {
            askPlayer(p, pg, staff);
        }, null);
    }

    /** Testa di un player nei popup: sinistro profilo (o staffprofile), destro staffprofile (solo staff). */
    private Entry headEntry(Player p, UUID id, Runnable self, boolean staffFirst) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        boolean online = op.isOnline();
        String name = UserProfilePowers.nameOf(id);
        List<String> l = new ArrayList<>();
        StaffRoles roles = plugin.getStaffRoles();
        String role = roles == null ? null : roles.roleOf(id);
        if (staffFirst) {
            l.add("&7grado: &f" + (role != null ? roles.label(role) : wasStaff(id) ? "ex staff" : "-"));
            String sid = plugin.getPlayerIds() == null ? null : plugin.getPlayerIds().staffId(id);
            if (sid != null) {
                l.add("&7id staffer: &f" + sid);
            }
        } else {
            String uid = plugin.getPlayerIds() == null ? null : plugin.getPlayerIds().userId(id);
            if (uid != null) {
                l.add("&7id utente: &f" + uid);
            }
        }
        l.add(online ? "&7stato: &aonline" : "&7visto: &f" + (op.getLastSeen() > 0 ? DATE.format(Instant.ofEpochMilli(op.getLastSeen())) : "-"));
        if (!staffFirst && role != null) {
            l.add("&7staff: &f" + roles.label(role));
        }
        String sanc = sanctionOf(id);
        if (sanc != null) {
            l.add("&7sanzione: &c" + sanc);
        }
        boolean staffish = role != null || wasStaff(id);
        l.add("");
        l.add(staffFirst ? "&esinistro staffprofile &8| &edestro grado e disciplina"
                : staffish ? "&esinistro profilo &8| &edestro staffprofile" : "&esinistro profilo");
        ItemStack item = Heads.head2d(id, false, plugin.text((online ? "&a" : "&7") + name), lore(l));
        Runnable left = staffFirst ? () -> {
            plugin.getStaffProfile().open(p, id, StaffProfileGui.PG_STATS, self);
        } : () -> {
            plugin.getUserProfile().open(p, id, self);
        };
        Runnable right = staffFirst ? () -> {
            plugin.getStaffProfile().open(p, id, StaffProfileGui.PG_ROLE, self);
        } : staffish ? () -> {
            plugin.getStaffProfile().open(p, id, StaffProfileGui.PG_ROLE, self);
        } : null;
        return new Entry(item, left, right, sanc != null, id);
    }

    private String sanctionOf(UUID id) {
        SanctionManager sm = plugin.getSanctions();
        if (sm == null) {
            return null;
        }
        if (sm.ban(id).active()) {
            return "ban attivo";
        }
        if (sm.mute(id).active()) {
            return "mute attivo";
        }
        int w = sm.warns(id);
        return w >= 3 ? w + " warn" : null;
    }

    // ---------- somiglianza dei nomi (ricerca player: fuzzy vera) ----------

    /** Massimo di teste mostrate nel popup dei simili (una pagina del popup lista). */
    private static final int SIM_MAX = L_PER_PAGE;
    /** Soglia generosa del popup dei simili; se nessuno la raggiunge si scende a SIM_FALLBACK (meglio troppi che "nessun risultato"). */
    private static final double SIM_MIN = 0.40;
    private static final double SIM_FALLBACK = 0.22;
    /** Filtri shift+destro (online / staff): nome abbastanza simile. */
    private static final double SIM_FILTER = 0.45;
    /** Scelta di un solo player dal nick scritto male (ticket): serve un nome davvero vicino. */
    private static final double SIM_PICK = 0.60;

    /** Solo lettere minuscole (senza accenti): ignora "_", numeri e simboli. */
    private static String letters(String s) {
        String n = java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        StringBuilder sb = new StringBuilder();
        for (char c : n.toLowerCase(Locale.ROOT).toCharArray()) {
            if (c >= 'a' && c <= 'z') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Lettere e numeri minuscoli (senza "_" e simboli): per chi cerca con i numeri ("123"). */
    private static String alnum(String s) {
        String n = java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        StringBuilder sb = new StringBuilder();
        for (char c : n.toLowerCase(Locale.ROOT).toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Somiglianza 0..1 tra quello che ha scritto lo staffer e un nick, senza maiuscole e ignorando "_" e numeri (se la ricerca e'
     * solo numeri si confrontano anche quelli). Il massimo tra: distanza di Damerau-Levenshtein sul nome intero, inizio uguale,
     * nome che contiene il testo (o viceversa), inizio scritto con errori, bigrammi in comune (lettere scambiate / nome
     * "girato"). 1.0 = uguale a meno di maiuscole, "_" e numeri.
     */
    static double similarity(String query, String name) {
        String a = letters(query);
        String b = letters(name);
        double best = 0;
        if (!a.isEmpty() && !b.isEmpty()) {
            best = simCore(a, b);
        }
        String a2 = alnum(query);
        String b2 = alnum(name);
        if (!a2.isEmpty() && !b2.isEmpty() && (!a2.equals(a) || !b2.equals(b))) {
            best = Math.max(best, 0.95 * simCore(a2, b2));
        }
        return best;
    }

    private static double simCore(String a, String b) {
        if (a.equals(b)) {
            return 1.0;
        }
        int la = a.length();
        int lb = b.length();
        double best = 1.0 - (double) TaskText.levenshtein(a, b) / Math.max(la, lb);   // Damerau-Levenshtein (scambi inclusi)
        if (b.startsWith(a)) {
            best = Math.max(best, 0.88 + 0.10 * la / lb);                               // inizia con il testo
        } else if (b.contains(a)) {
            best = Math.max(best, 0.72 + 0.16 * la / lb);                               // lo contiene
        } else if (lb >= 3 && a.contains(b)) {
            best = Math.max(best, 0.55 + 0.30 * lb / la);                               // il nick e' dentro quello che ha scritto
        }
        if (la >= 3) {                                                                  // inizio del nick scritto con errori
            for (int len = Math.max(1, la - 1); len <= Math.min(lb, la + 1); len++) {
                int d = TaskText.levenshtein(a, b.substring(0, len));
                best = Math.max(best, 0.80 * (1.0 - (double) d / la));
            }
        }
        if (la >= 3 && lb > la) {                                                       // testo scritto con errori dentro il nick (xX_Notch_Xx)
            best = Math.max(best, 0.80 * (1.0 - (double) substringDistance(a, b) / la));
        }
        return Math.max(best, 0.85 * dice(a, b));
    }

    /** Distanza minima tra a e una qualunque parte contigua di b (Sellers: Levenshtein con inizio e fine liberi in b). */
    private static int substringDistance(String a, String b) {
        int[] prev = new int[b.length() + 1];   // riga 0: iniziare ovunque in b costa 0
        for (int i = 1; i <= a.length(); i++) {
            int[] cur = new int[b.length() + 1];
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + cost);
            }
            prev = cur;
        }
        int best = Integer.MAX_VALUE;
        for (int v : prev) {
            best = Math.min(best, v);
        }
        return best;
    }

    /** Coefficiente di Dice sui bigrammi (0..1). */
    private static double dice(String a, String b) {
        if (a.length() < 2 || b.length() < 2) {
            return a.equals(b) ? 1.0 : 0.0;
        }
        Map<String, Integer> grams = new HashMap<>();
        for (int i = 0; i < a.length() - 1; i++) {
            grams.merge(a.substring(i, i + 2), 1, Integer::sum);
        }
        int common = 0;
        for (int i = 0; i < b.length() - 1; i++) {
            String g = b.substring(i, i + 2);
            Integer n = grams.get(g);
            if (n != null && n > 0) {
                grams.put(g, n - 1);
                common++;
            }
        }
        return 2.0 * common / ((a.length() - 1) + (b.length() - 1));
    }

    /**
     * I nomi piu' simili a q (al massimo SIM_MAX), dal piu' simile: soglia generosa, e se nessuno la raggiunge i meno lontani
     * (cosi' con dei player noti non esce "nessun risultato" per un nick molto sbagliato). A pari somiglianza: online prima,
     * poi ultimo accesso piu' recente, poi nome.
     */
    private List<UUID> similar(String q, Map<UUID, String> names) {
        Map<UUID, Double> score = new HashMap<>();
        for (Map.Entry<UUID, String> e : names.entrySet()) {
            if (e.getKey() == null || e.getValue() == null || e.getValue().isEmpty()) {
                continue;
            }
            double sc = similarity(q, e.getValue());
            if (sc >= SIM_FALLBACK) {
                score.put(e.getKey(), sc);
            }
        }
        List<UUID> out = new ArrayList<>();
        for (Map.Entry<UUID, Double> e : score.entrySet()) {
            if (e.getValue() >= SIM_MIN) {
                out.add(e.getKey());
            }
        }
        if (out.isEmpty()) {
            out.addAll(score.keySet());
        }
        List<UUID> top = new ArrayList<>(out);
        top.sort(Comparator.<UUID>comparingDouble(u -> -score.get(u)).thenComparing(u -> names.get(u), String.CASE_INSENSITIVE_ORDER));
        if (top.size() > SIM_MAX * 3) {
            top = new ArrayList<>(top.subList(0, SIM_MAX * 3));   // a pari somiglianza servono online / ultimo accesso: solo sui migliori
        }
        top.sort(Comparator.<UUID>comparingDouble(u -> -Math.round(score.get(u) * 100.0))
                .thenComparingInt((UUID u) -> Bukkit.getOfflinePlayer(u).isOnline() ? 0 : 1)
                .thenComparingLong((UUID u) -> -Bukkit.getOfflinePlayer(u).getLastSeen())
                .thenComparing(u -> names.get(u), String.CASE_INSENSITIVE_ORDER));
        return top.size() > SIM_MAX ? new ArrayList<>(top.subList(0, SIM_MAX)) : top;
    }

    /** Barra del popup dei simili: SIMILI A 'nick' (il nick si accorcia col punto se non ci sta in L_BAR_MAX). */
    private static String similarBar(String q) {
        StringBuilder safe = new StringBuilder();
        for (char ch : (q == null ? "" : q).toUpperCase(Locale.ROOT).toCharArray()) {
            if (tinyChar(ch) && ch != ' ' && ch != '\'') {
                safe.append(ch);
            }
        }
        String nick = safe.toString();
        for (int n = nick.length(); n >= 1; n--) {
            String s = "SIMILI A '" + nick.substring(0, n) + (n < nick.length() ? "." : "") + "'";
            if (tinyAdvance(s) <= L_BAR_MAX) {
                return s;
            }
        }
        return "SIMILI";
    }

    /** Tutti i player noti (uuid -> nick), online e offline: online, OfflinePlayer del server, usercache.json, id del plugin, staff. */
    private Map<UUID, String> allKnownPlayers() {
        Map<UUID, String> out = new LinkedHashMap<>();
        for (Player o : Bukkit.getOnlinePlayers()) {
            out.put(o.getUniqueId(), o.getName());
        }
        for (OfflinePlayer o : Bukkit.getOfflinePlayers()) {
            if (o.getName() != null && !o.getName().isEmpty()) {
                out.putIfAbsent(o.getUniqueId(), o.getName());
            }
        }
        for (Map.Entry<UUID, String> e : userCacheNames().entrySet()) {
            out.putIfAbsent(e.getKey(), e.getValue());
        }
        Set<UUID> ids = new java.util.HashSet<>();
        if (plugin.getPlayerIds() != null) {
            ids.addAll(plugin.getPlayerIds().knownIds());
        }
        if (plugin.getStaffRoles() != null) {
            ids.addAll(plugin.getStaffRoles().knownStaff());
        }
        for (UUID id : ids) {
            if (!out.containsKey(id)) {
                String n = Bukkit.getOfflinePlayer(id).getName();
                if (n != null && !n.isEmpty()) {
                    out.put(id, n);
                }
            }
        }
        return out;
    }

    private Map<UUID, String> userCache = Map.of();
    private long userCacheAt;

    /** usercache.json del server (nick di chi e' entrato anche se manca il playerdata), riletto al massimo ogni minuto. */
    private Map<UUID, String> userCacheNames() {
        long now = System.currentTimeMillis();
        if (now - userCacheAt < 60_000L) {
            return userCache;
        }
        userCacheAt = now;
        Map<UUID, String> out = new HashMap<>();
        File f = new File(Bukkit.getWorldContainer(), "usercache.json");
        if (f.isFile()) {
            try {
                String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                for (com.google.gson.JsonElement el : com.google.gson.JsonParser.parseString(text).getAsJsonArray()) {
                    try {
                        com.google.gson.JsonObject o = el.getAsJsonObject();
                        String name = o.get("name").getAsString();
                        UUID id = UUID.fromString(o.get("uuid").getAsString());
                        if (name != null && !name.isEmpty()) {
                            out.put(id, name);
                        }
                    } catch (RuntimeException ignored) {
                        // voce rovinata: si salta
                    }
                }
            } catch (IOException | RuntimeException ex) {
                plugin.getLogger().warning("StaffBoard: usercache.json non leggibile: " + ex.getMessage());
            }
        }
        userCache = out;
        return out;
    }

    private Map<UUID, String> staffNames() {
        Map<UUID, String> out = new LinkedHashMap<>();
        StaffRoles roles = plugin.getStaffRoles();
        if (roles != null) {
            for (UUID id : roles.knownStaff()) {
                String n = UserProfilePowers.nameOf(id);
                if (!n.isEmpty()) {
                    out.put(id, n);
                }
            }
        }
        return out;
    }

    private boolean isStaffId(UUID id) {
        StaffRoles roles = plugin.getStaffRoles();
        return roles != null && (roles.roleOf(id) != null || !roles.specialsOf(id).isEmpty());
    }

    private boolean wasStaff(UUID id) {
        StaffRoles roles = plugin.getStaffRoles();
        return roles != null && roles.knownStaff().contains(id);
    }

    /** shift+destro sul pulsante filtro (o sulla riga): cerca un nick (o s-id); il filtro si aggiunge in fondo, gia' selezionato. */
    private void askFilter(Player p, String kind, Runnable onBack, java.util.function.IntConsumer onAdded, int baseCount) {
        plugin.getProfileUi().askText(p, "nick o s-id", "CERCA", "", text -> {
            String q = text == null ? "" : text.trim();
            if (q.isEmpty()) {
                onBack.run();
                return;
            }
            List<Filter> list = adv(p, kind);
            list.add(new Filter(q, "Q:" + q.toLowerCase(Locale.ROOT)));
            onAdded.accept(baseCount + list.size() - 1);
        }, onBack);
    }

    private List<Filter> adv(Player p, String kind) {
        return advFilters.computeIfAbsent(p.getUniqueId(), u -> new HashMap<>()).computeIfAbsent(kind, k -> new ArrayList<>());
    }

    private List<Filter> withAdv(Player p, String kind, List<Filter> base) {
        List<Filter> out = new ArrayList<>(base);
        out.addAll(adv(p, kind));
        return out;
    }

    /** Filtro avanzato: il nome (o l'id) contiene il testo, o e' simile. */
    private boolean matchesQuery(String key, UUID id) {
        String q = key.substring(2);
        if (similarity(q, UserProfilePowers.nameOf(id)) >= SIM_FILTER) {
            return true;   // nome simile (anche scritto male, senza maiuscole, "_" e numeri)
        }
        PlayerIds ids = plugin.getPlayerIds();
        String sid = ids == null ? null : ids.staffId(id);
        return sid != null && sid.equalsIgnoreCase(q);
    }

    // ==================================================================
    //  PLAYER ONLINE (popup teste con filtri)
    // ==================================================================

    private static final List<Filter> ONLINE_FILTERS = List.of(
            new Filter("Tutti", ""),
            new Filter("Staff", "STAFF"),
            new Filter("Sanzionati", "SANC"),
            new Filter("Nuovi oggi", "NEW"));

    private void openOnline(Player p, int pg, int fi0, int page) {
        List<Filter> filters = withAdv(p, "online", ONLINE_FILTERS);
        int fi = Math.max(0, Math.min(fi0, filters.size() - 1));
        String key = filters.get(fi).key();
        long dayStart = LocalDate.now(ROME).atStartOfDay(ROME).toInstant().toEpochMilli();
        List<Player> list = new ArrayList<>(Bukkit.getOnlinePlayers());
        list.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        List<Entry> rows = new ArrayList<>();
        Runnable self = () -> {
            openOnline(p, pg, fi, page);
        };
        for (Player o : list) {
            UUID id = o.getUniqueId();
            boolean ok = switch (key) {
                case "STAFF" -> isStaffId(id);
                case "SANC" -> sanctionOf(id) != null;
                case "NEW" -> o.getFirstPlayed() >= dayStart;
                default -> !key.startsWith("Q:") || matchesQuery(key, id);
            };
            if (ok) {
                rows.add(headEntry(p, id, self, false));
            }
        }
        listPopup(p, pg, filters.get(fi).label(), filters, fi, page, rows, (f, n) -> {
            openOnline(p, pg, f, n);
        }, () -> {
            openPage(p, pg);
        }, null, null, () -> {
            askFilter(p, "online", self, n -> {
                openOnline(p, pg, n, 0);
            }, ONLINE_FILTERS.size());
        });
    }

    // ==================================================================
    //  LISTA STAFF (owner)
    // ==================================================================

    private List<Filter> staffFilters() {
        List<Filter> out = new ArrayList<>();
        out.add(new Filter("Tutti", ""));
        StaffRoles roles = plugin.getStaffRoles();
        for (String r : StaffRoles.ORDER) {
            out.add(new Filter(roles == null ? r : roles.label(r), "R:" + r));
        }
        out.add(new Filter("Sospesi", "SUSP"));
        out.add(new Filter("Online", "ON"));
        return out;
    }

    private void openStaffList(Player p, int fi0, int page) {
        int pg = 2;
        StaffRoles roles = plugin.getStaffRoles();
        StaffDiscipline d = plugin.getStaffDiscipline();
        if (roles == null) {
            openPage(p, pg);
            return;
        }
        List<Filter> filters = withAdv(p, "staff", staffFilters());
        int fi = Math.max(0, Math.min(fi0, filters.size() - 1));
        String key = filters.get(fi).key();
        List<UUID> list = new ArrayList<>();
        for (UUID id : roles.knownStaff()) {
            String role = roles.roleOf(id);
            Set<String> sp = roles.specialsOf(id);
            if (role == null && sp.isEmpty()) {
                continue;   // solo pexati: grado della scala o ruolo speciale
            }
            boolean ok;
            if (key.startsWith("R:")) {
                String r = key.substring(2);
                ok = r.equals(role) || sp.contains(r);
            } else if (key.equals("SUSP")) {
                ok = d != null && d.isSuspended(id);
            } else if (key.equals("ON")) {
                ok = Bukkit.getOfflinePlayer(id).isOnline();
            } else if (key.startsWith("Q:")) {
                ok = matchesQuery(key, id);
            } else {
                ok = true;
            }
            if (ok) {
                list.add(id);
            }
        }
        // dal grado piu' alto, poi per nick
        list.sort(Comparator.<UUID>comparingInt(u -> {
            String r = roles.roleOf(u);
            int i = r == null ? -1 : StaffRoles.ORDER.indexOf(r);
            return -i;
        }).thenComparing(u -> UserProfilePowers.nameOf(u), String.CASE_INSENSITIVE_ORDER));
        Runnable self = () -> {
            openStaffList(p, fi, page);
        };
        List<Entry> rows = new ArrayList<>();
        for (UUID id : list) {
            rows.add(staffEntry(p, id, self));
        }
        listPopup(p, pg, filters.get(fi).label(), filters, fi, page, rows, (f, n) -> {
            openStaffList(p, f, n);
        }, () -> {
            openPage(p, pg);
        }, null, null, () -> {
            askFilter(p, "staff", self, n -> {
                openStaffList(p, n, 0);
            }, staffFilters().size());
        });
    }

    private Entry staffEntry(Player p, UUID id, Runnable self) {
        StaffRoles roles = plugin.getStaffRoles();
        StaffDiscipline d = plugin.getStaffDiscipline();
        boolean online = Bukkit.getOfflinePlayer(id).isOnline();
        String role = roles.roleOf(id);
        Set<String> sp = roles.specialsOf(id);
        List<String> l = new ArrayList<>();
        StringBuilder spec = new StringBuilder();
        for (String s : sp) {
            spec.append(spec.length() == 0 ? "" : ", ").append(roles.label(s));
        }
        l.add("&7grado: &f" + (role == null ? "-" : roles.label(role)) + (spec.length() > 0 ? " &8| &7speciali: &f" + spec : ""));
        String sid = plugin.getPlayerIds() == null ? null : plugin.getPlayerIds().staffId(id);
        l.add("&7id staffer: &f" + (sid == null ? "-" : sid));
        UUID tutor = d == null ? null : d.tutorOf(id);
        l.add("&7tutor: &f" + (tutor == null ? "nessuno" : UserProfilePowers.nameOf(tutor)));
        long until = d == null ? -1 : d.suspendedUntil(id);
        if (until > 0) {
            l.add("&7sospeso fino al: &c" + DATE.format(Instant.ofEpochMilli(until)));
        }
        l.add("");
        l.add("&esinistro staffprofile &8| &edestro grado e disciplina");
        ItemStack item = Heads.head2d(id, false, plugin.text((online ? "&a" : "&7") + UserProfilePowers.nameOf(id)), lore(l));
        return new Entry(item, () -> {
            plugin.getStaffProfile().open(p, id, StaffProfileGui.PG_STATS, self);
        }, () -> {
            plugin.getStaffProfile().open(p, id, StaffProfileGui.PG_ROLE, self);
        }, id);
    }

    // ==================================================================
    //  RESOCONTO (owner): registro adminmania.log
    // ==================================================================

    private static final List<Filter> LOG_FILTERS = List.of(
            new Filter("Tutto", ""),
            new Filter("Comandi", "CMD"),
            new Filter("Sanzioni", "SANC"),
            new Filter("Ticket", "TICKET"),
            new Filter("Task", "TASK"),
            new Filter("Negati", "NEG"));

    private void openLog(Player p, int fi0, int page) {
        int pg = 2;
        List<Filter> filters = withAdv(p, "log", LOG_FILTERS);
        int fi = Math.max(0, Math.min(fi0, filters.size() - 1));
        String key = filters.get(fi).key();
        List<String> lines = new ArrayList<>(logTail());
        java.util.Collections.reverse(lines);   // piu' recenti prima
        List<Entry> rows = new ArrayList<>();
        for (String line : lines) {
            String low = line.toLowerCase(Locale.ROOT);
            boolean neg = line.contains("| NEGATO");
            boolean sanc = low.contains("mute") || low.contains("warn") || low.contains("ban") || low.contains("sanzion");
            boolean ok = switch (key) {
                case "CMD" -> !neg && !sanc && !low.contains("ticket") && !low.contains("task");
                case "SANC" -> sanc;
                case "TICKET" -> low.contains("ticket");
                case "TASK" -> low.contains("task");
                case "NEG" -> neg;
                default -> !key.startsWith("Q:") || low.contains(key.substring(2));
            };
            if (!ok) {
                continue;
            }
            rows.add(logEntry(line, neg));
            if (rows.size() >= 21 * 20) {
                break;   // al massimo 20 pagine
            }
        }
        listPopup(p, pg, filters.get(fi).label(), filters, fi, page, rows, (f, n) -> {
            openLog(p, f, n);
        }, () -> {
            openPage(p, pg);
        }, null, null, () -> {
            askFilter(p, "log", () -> {
                openLog(p, fi, page);
            }, n -> {
                openLog(p, n, 0);
            }, LOG_FILTERS.size());
        });
    }

    /** "2026-11-29 15:42:01 | Mario (Mod) | testo" -> voce con chi, quando e cosa. */
    private Entry logEntry(String line, boolean neg) {
        String[] parts = line.split(" \\| ", 3);
        long ts = logTime(line);
        String who = parts.length > 1 ? parts[1] : "?";
        String what = ActionText.italian(parts.length > 2 ? parts[2] : line);   // ONDATA 4 punto 8: sempre in italiano (anche le righe vecchie del file)
        List<String> l = new ArrayList<>();
        l.add("&7da: &f" + clean(who));
        l.add("&7quando: &f" + (ts > 0 ? DATE.format(Instant.ofEpochMilli(ts)) : "-"));
        l.add("&f" + clean(what));
        String[] kind = logKind(line);   // {tessera, colore, nome del tipo}
        if (neg) {
            l.add(0, "&cnegato");
        }
        // item invisibile: la tessera colorata e' disegnata nel titolo sopra lo slot (font resoconto5_r1..r3)
        return new Entry(pane(kind[1] + kind[2] + " &7- &f" + clean(who.split(" ")[0]), l), null, null, false, null, kind[0].charAt(0));
    }

    /** Tipo di azione del registro: {tessera U+E000..E009, colore, nome} (sanzione, pexa, depexa, warn, task, ticket, regola, reset, cambio nick, altro). */
    private static String[] logKind(String line) {
        String low = line.toLowerCase(Locale.ROOT);
        if (low.contains("depex")) {
            return new String[]{"\ue002", "&#df9c42", "depexa"};
        }
        if (low.contains("pex")) {
            return new String[]{"\ue001", "&#58ad39", "pexa"};
        }
        if (low.contains("warn")) {
            return new String[]{"\ue003", "&#ffcd28", "warn"};
        }
        if (low.contains("ban") || low.contains("mute") || low.contains("sanzion")) {
            return new String[]{"\ue000", "&#df4249", "sanzione"};
        }
        if (low.contains("ticket")) {
            return new String[]{"\ue005", "&#8c5cce", "ticket"};
        }
        if (low.contains("task")) {
            return new String[]{"\ue004", "&#4297df", "task"};
        }
        if (low.contains("regol") || low.contains("rule")) {
            return new String[]{"\ue006", "&#2fb8b8", "regola"};
        }
        if (low.contains("azzera") || low.contains("reset")) {
            return new String[]{"\ue007", "&#dc58b0", "reset"};
        }
        if (low.contains("nick")) {
            return new String[]{"\ue008", "&#a8703c", "cambio nick"};
        }
        return new String[]{"\ue009", "&#969696", "altro"};
    }

    private static long logTime(String line) {
        try {
            return java.time.LocalDateTime.parse(line.substring(0, 19), DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (RuntimeException ex) {
            return 0L;
        }
    }

    private List<String> logCache = List.of();
    private long logCacheAt;
    private long logCacheSize = -1;

    /** Ultime ~256 KB di adminmania.log (riletto solo se il file e' cambiato, al massimo ogni 5 secondi). */
    private List<String> logTail() {
        File f = new File(plugin.getDataFolder(), "adminmania.log");
        long now = System.currentTimeMillis();
        if (now - logCacheAt < 5000 && f.length() == logCacheSize) {
            return logCache;
        }
        logCacheAt = now;
        logCacheSize = f.length();
        if (!f.isFile()) {
            logCache = List.of();
            return logCache;
        }
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            long len = raf.length();
            long start = Math.max(0, len - 256 * 1024);
            byte[] buf = new byte[(int) (len - start)];
            raf.seek(start);
            raf.readFully(buf);
            String text = new String(buf, StandardCharsets.UTF_8);
            List<String> out = new ArrayList<>(List.of(text.split("\n")));
            if (start > 0 && !out.isEmpty()) {
                out.remove(0);   // prima riga tagliata a meta'
            }
            out.removeIf(String::isBlank);
            logCache = out;
        } catch (IOException ex) {
            plugin.getLogger().warning("StaffBoard: adminmania.log non leggibile: " + ex.getMessage());
            logCache = List.of();
        }
        return logCache;
    }

    // ==================================================================
    //  ANDAMENTO (owner): numeri di oggi / 7 / 30 giorni, classifica staff
    // ==================================================================

    private void openTrend(Player p) {
        int pg = 2;
        long now = System.currentTimeMillis();
        long today = LocalDate.now(ROME).atStartOfDay(ROME).toInstant().toEpochMilli();
        long[] from = {today, now - 7 * DAY, now - 30 * DAY};
        int[] opened = new int[3];
        int[] closed = new int[3];
        int[] rateSum = new int[3];
        int[] rateN = new int[3];
        int[] sanctions = new int[3];
        int[] tasks = new int[3];
        Tickets tk = plugin.getTickets();
        if (tk != null) {
            for (Tickets.StaffTicket v : tk.staffTickets(p.getUniqueId())) {
                for (int i = 0; i < 3; i++) {
                    if (v.created() >= from[i]) {
                        opened[i]++;
                    }
                    if (v.status() == 2 && v.closedAt() >= from[i]) {
                        closed[i]++;
                        if (v.rating() > 0) {
                            rateSum[i] += v.rating();
                            rateN[i]++;
                        }
                    }
                }
            }
        }
        SanctionManager sm = plugin.getSanctions();
        if (sm != null) {
            for (SanctionManager.Entry e : sm.allEntries()) {
                for (int i = 0; i < 3; i++) {
                    if (e.time() >= from[i]) {
                        sanctions[i]++;
                    }
                }
            }
        }
        StaffTasks st = plugin.getStaffTasks();
        if (st != null) {
            List<StaffTasks.Task> all = new ArrayList<>(st.list(null));
            for (StaffTasks.Task k : all) {
                for (StaffTasks.Order o : k.orders()) {
                    for (int i = 0; i < 3; i++) {
                        if (o.status() != StaffTasks.Status.APERTA && o.doneAt() >= from[i]) {
                            tasks[i]++;
                        }
                    }
                }
            }
        }
        List<Entry> rows = new ArrayList<>();
        rows.add(trendEntry("task_cartella", "ticket aperti", opened));
        rows.add(trendEntry("task_fatto", "ticket chiusi", closed));
        List<String> vote = new ArrayList<>();
        String[] when = {"oggi", "7 giorni", "30 giorni"};
        for (int i = 0; i < 3; i++) {
            vote.add("&7" + when[i] + ": &f" + (rateN[i] == 0 ? "-" : String.format(Locale.ROOT, "%.1f", rateSum[i] / (double) rateN[i])
                    + " &8(" + rateN[i] + ")"));
        }
        rows.add(new Entry(icon("task_salva", "&evoto medio", vote), null, null));
        rows.add(trendEntry("task_azione_sanzione", "sanzioni date", sanctions));
        rows.add(trendEntry("task_prendi", "ordini task completati", tasks));
        String bar = "andamento";
        listPopup(p, pg, bar, List.of(new Filter(bar, "")), 0, 0, rows, (f, n) -> {
            openTrend(p);
        }, () -> {
            openPage(p, pg);
        }, pane("&aresoconto", List.of("&7tutte le azioni dello staff", "", "&eclicca per aprire")), () -> {
            markSeen(p, seenDenied);
            openLog(p, 0, 0);
        }, null, true);
    }

    /**
     * v1.91.2: al posto del riquadro "TURNI DI OGGI" due ICONE (TURNI INTERNI / TURNI ESTERNI, slot 30 e 32) col tooltip: per ogni
     * fascia di oggi (orario) i nomi degli staffer prenotati in quella sezione, il conteggio delle prenotazioni e la fascia in corso.
     */
    private ItemStack shiftsIcon(Shifts.Section section) {
        Shifts sh = Shifts.of(plugin);
        LocalDate d = Shifts.today();
        int now = sh.slotNow();
        boolean interno = section == Shifts.Section.INTERNO;
        List<String> lore = new ArrayList<>();
        lore.add("&7" + section.description());
        lore.add("");
        int total = 0;
        Set<UUID> people = new LinkedHashSet<>();
        for (int r = 0; r < Shifts.SLOTS; r++) {
            List<UUID> who = sh.staffers(d, r, section);
            total += who.size();
            people.addAll(who);
            StringBuilder names = new StringBuilder();
            for (UUID id : who) {
                String n = Bukkit.getOfflinePlayer(id).getName();
                names.append(names.length() == 0 ? "" : "&7, &f").append(n == null ? "?" : n);
            }
            lore.add((r == now ? "&a" : "&7") + Shifts.slotLabel(r) + (r == now ? " &8(in corso)" : "") + "&7: &f"
                    + (names.length() == 0 ? "&8-" : names));
        }
        lore.add("");
        lore.add("&7prenotazioni oggi: &f" + total + " &8(" + people.size() + (people.size() == 1 ? " staffer)" : " staffer)"));
        return icon(interno ? "turni_interni" : "turni_esterni", "&e" + (interno ? "turni interni" : "turni esterni") + " &8- &7oggi", lore);
    }

    private Entry trendEntry(String model, String name, int[] v) {
        return new Entry(icon(model, "&e" + name, List.of(
                "&7oggi: &f" + v[0],
                "&77 giorni: &f" + v[1],
                "&730 giorni: &f" + v[2])), null, null);
    }

    /** Filtri della CLASSIFICA STAFF (ONDATA 5 punto D): tutti sugli ultimi 30 giorni. */
    private static final List<Filter> RANK_FILTERS = List.of(
            new Filter("totale", "tot"), new Filter("tempo di attivita'", "time"), new Filter("produttivita'", "prod"),
            new Filter("ticket chiusi", "ticket"), new Filter("task completate", "task"),
            new Filter("sanzioni date", "sanz"), new Filter("stelle", "stars"));

    /** Classifica staff: pg = pagina della staffboard sotto (1 = pagina 2), fi = filtro, page = pagina del popup. */
    private void openRanking(Player p, int pg, int fi0, int page) {
        StaffRoles roles = plugin.getStaffRoles();
        Tickets tk = plugin.getTickets();
        StaffStats stats = plugin.getStaffStats();
        if (roles == null) {
            openPage(p, pg);
            return;
        }
        int fi = Math.floorMod(fi0, RANK_FILTERS.size());
        String key = RANK_FILTERS.get(fi).key();
        long from = System.currentTimeMillis() - 30 * DAY;
        Map<UUID, Integer> closed = new HashMap<>();
        if (tk != null) {
            for (Tickets.StaffTicket v : tk.staffTickets(p.getUniqueId())) {
                if (v.status() == 2 && v.closedAt() >= from && v.closedByUuid() != null) {
                    closed.merge(v.closedByUuid(), 1, Integer::sum);
                }
            }
        }
        Map<UUID, Integer> tasks = new HashMap<>();
        StaffTasks st = plugin.getStaffTasks();
        if (st != null) {
            for (StaffTasks.Task k : st.list(null)) {
                for (StaffTasks.Order o : k.orders()) {
                    if (o.status() != StaffTasks.Status.APERTA && o.doneAt() >= from && o.doneBy() != null) {
                        tasks.merge(o.doneBy(), 1, Integer::sum);
                    }
                }
            }
        }
        Map<UUID, Integer> sanctions = new HashMap<>();
        SanctionManager sm = plugin.getSanctions();
        if (sm != null) {
            for (SanctionManager.Entry e : sm.allEntries()) {
                if (e.time() >= from && e.by() != null) {
                    sanctions.merge(e.by(), 1, Integer::sum);
                }
            }
        }
        List<UUID> list = new ArrayList<>();
        for (UUID id : roles.knownStaff()) {
            if (roles.roleOf(id) != null) {
                list.add(id);
            }
        }
        Shifts sh = Shifts.of(plugin);
        Map<UUID, Double> hours = new HashMap<>();
        Map<UUID, Double> stars = new HashMap<>();
        Map<UUID, Double> score = new HashMap<>();
        for (UUID id : list) {
            StaffStats.Ratings r = stats == null ? null : stats.ratings(id);
            stars.put(id, r == null || r.n30() == 0 ? 0.0 : r.avg30());
            hours.put(id, sh.workedHours(id, 30));
            int c = closed.getOrDefault(id, 0);
            int t = tasks.getOrDefault(id, 0);
            int s = sanctions.getOrDefault(id, 0);
            double v = switch (key) {
                case "time" -> hours.get(id);
                case "prod" -> c + t;
                case "ticket" -> c;
                case "task" -> t;
                case "sanz" -> s;
                case "stars" -> stars.get(id);
                default -> c + t + s + hours.get(id);   // totale: ticket + task + sanzioni + ore di turno
            };
            score.put(id, v);
        }
        list.sort(Comparator.<UUID>comparingDouble(u -> -score.get(u)).thenComparingInt(u -> -closed.getOrDefault(u, 0))
                .thenComparingDouble(u -> -stars.get(u)));
        List<Entry> rows = new ArrayList<>();
        Runnable self = () -> {
            openRanking(p, pg, fi, page);
        };
        int pos = 1;
        for (UUID id : list) {
            StaffStats.Ratings r = stats == null ? null : stats.ratings(id);
            List<String> l = new ArrayList<>();
            l.add("&7posizione: &f" + pos);
            l.add("&7" + RANK_FILTERS.get(fi).label() + ": &f" + rankValue(key, score.get(id)));
            l.add("");
            l.add("&7ticket chiusi: &f" + closed.getOrDefault(id, 0));
            l.add("&7task completate: &f" + tasks.getOrDefault(id, 0));
            l.add("&7sanzioni date: &f" + sanctions.getOrDefault(id, 0));
            l.add("&7ore di turno: &f" + String.format(Locale.ROOT, "%.1f", hours.get(id)));
            l.add("&7stelle: &f" + stars(r == null ? 0 : r.avg30(), r == null ? 0 : r.n30()));
            l.add("&8ultimi 30 giorni");
            l.add("");
            l.add("&eclicca per aprire lo staffprofile");
            ItemStack item = Heads.head2d(id, false, plugin.text("&f" + pos + ". " + UserProfilePowers.nameOf(id)), lore(l));
            rows.add(new Entry(item, () -> {
                plugin.getStaffProfile().open(p, id, 0, self);
            }, null, id));
            pos++;
        }
        listPopup(p, pg, "classifica", RANK_FILTERS, fi, page, rows, (f, n) -> {
            openRanking(p, pg, f, n);
        }, () -> {
            openPage(p, pg);
        }, null, null, null);
    }

    private static String rankValue(String key, double v) {
        return switch (key) {
            case "time" -> String.format(Locale.ROOT, "%.1f ore", v);
            case "stars" -> String.format(Locale.ROOT, "%.1f", v);
            case "tot" -> String.format(Locale.ROOT, "%.1f punti", v);
            default -> String.valueOf((long) v);
        };
    }

    /** ARCHIVIO TURNI (ONDATA 5 punto E): i giorni salvati, click = il giorno in sola lettura (X torna qui). */
    private void openArchiveTurni(Player p, int page) {
        InfoTurniGui info = plugin.getInfoTurniGui();
        if (info == null || plugin.getShiftsGui() == null) {
            openPage(p, 2);
            return;
        }
        List<Entry> rows = new ArrayList<>();
        for (LocalDate day : info.archiveDays()) {
            rows.add(new Entry(icon(Ondata4Glyphs.ARCHIVE_DAY_MODEL, "&f" + DATE_DAY.format(day), info.summaryLore(day)), () -> {
                plugin.getShiftsGui().openArchive(p, day, () -> openArchiveTurni(p, page));
            }, null));
        }
        listPopup(p, 2, "archivio turni", List.of(new Filter("archivio turni", "")), 0, page, rows, (f, n) -> {
            openArchiveTurni(p, n);
        }, () -> {
            openPage(p, 2);
        }, null, null, null);
    }

    private static final DateTimeFormatter DATE_DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // ==================================================================
    //  Popup lista (U+E119 sopra la staffboard scurita)
    // ==================================================================

    /**
     * Popup lista: X = onBack; pulsante blu = filtri (sinistro su, destro giu', shift+destro = search) oppure, se blueItem non e'
     * null, un'azione sola (es. "CERCA ANCORA"); griglia 7x3 di voci; frecce con il numero pagina sempre presente.
     */
    private void listPopup(Player p, int pg, String bar, List<Filter> filters, int fi, int page, List<Entry> rows, Reopen reopen,
                           Runnable onBack, ItemStack blueItem, Runnable blueAction, Runnable search) {
        listPopup(p, pg, bar, filters, fi, page, rows, reopen, onBack, blueItem, blueAction, search, false);
    }

    /**
     * compact = popup admin piccolo (ANDAMENTO, 7 icone): le voci stanno centrate nella riga di mezzo (slot 19..25).
     * Sfondo: font popup_admin (Irene), grigio pieno senza slot; indietro = slot 19, classifica = slot 25 (invisibili).
     */
    private void listPopup(Player p, int pg, String bar, List<Filter> filters, int fi, int page, List<Entry> rows, Reopen reopen,
                           Runnable onBack, ItemStack blueItem, Runnable blueAction, Runnable search, boolean compact) {
        int pages = Math.max(1, (rows.size() + L_PER_PAGE - 1) / L_PER_PAGE);
        int cur = Math.max(0, Math.min(page, pages - 1));
        Holder h = new Holder();
        h.popup = true;
        h.page = pg;
        GuiTitle g = new GuiTitle(plugin);
        UserProfilePowers.drawDimmed(plugin, g, under(p, pg));
        if (compact) {
            g.at(-15, "&f" + COMPACT_IMAGE, COMPACT_FONT, COMPACT_ADV);   // popup admin piccolo: pannello grigio pieno, senza slot
            if (Ondata4Glyphs.COMPACT_BAR_READY) {
                // ONDATA 4 punto 6: la barra sopra il popup ha SEMPRE un testo (ANDAMENTO / CLASSIFICA); si accende col nuovo pannello del pack
                smallText(g, bar, COMPACT_BAR_FONT, Ondata4Glyphs.COMPACT_BAR_CX, Ondata4Glyphs.COMPACT_BAR_MAX, false);
            }
            // ONDATA 5 punto F: 2 pulsanti in basso come il popup di conferma (etichette scritte qui, font tiny_y91)
            // ONDATA 5: rosso INDIETRO a sinistra, blu a destra (testo max 51 px: RESOCONTO e' 53, quindi REGISTRO); font tiny_y132
            UserProfilePowers.drawLabel(plugin, g, "INDIETRO", Ondata5Glyphs.ANDAMENTO_BACK_CX, Ondata5Glyphs.ANDAMENTO_LABEL_MAX, Ondata5Glyphs.ANDAMENTO_LABEL_FONT);
            if (blueItem != null) {
                UserProfilePowers.drawLabel(plugin, g, "REGISTRO", Ondata5Glyphs.ANDAMENTO_BLUE_CX, Ondata5Glyphs.ANDAMENTO_LABEL_MAX, Ondata5Glyphs.ANDAMENTO_LABEL_FONT);
            }
        } else {
            g.at(-15, "&f" + L_IMAGE, L_FONT, L_ADV);
            smallText(g, bar, L_BAR_FONT, L_BAR_CX, L_BAR_MAX, false);
            navText(g, cur + 1, pages, "", L_NAV, L_NAV_SH, L_NAV_CX, 0);
        }
        // tessere colorate del resoconto: sopra gli slot della griglia (ONDATA 4: font resoconto5_r1..r3, pittogrammi 12x12, x = 15 + 18c + 2, advance 13)
        for (int i = 0; i < L_PER_PAGE && !compact; i++) {
            int idx = cur * L_PER_PAGE + i;
            if (idx < rows.size() && rows.get(idx).tile() != '\0') {
                glyph(g, String.valueOf(rows.get(idx).tile()), "minecraft:resoconto5_r" + (i / 7 + 1), 15 + 18 * (1 + i % 7) + 2, 13, "&f", 0);
            }
        }
        // "!" giallo sulle teste dei sanzionati: angolo in basso a destra dell'item (x = 15 + 18c + 9), font della riga di slot
        for (int i = 0; i < L_PER_PAGE; i++) {
            int idx = cur * L_PER_PAGE + i;
            if (idx < rows.size() && rows.get(idx).mark()) {
                glyph(g, HEAD_MARK, ROW_GLYPH_FONTS[i / 7], 15 + 18 * (1 + i % 7) + 9, HEAD_MARK_ADV, "&f", 0);
            }
        }
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());

        if (compact) {
            // senza pulsanti disegnati: indietro e classifica sono slot invisibili ai lati delle 5 icone (19 e 25)
            // ONDATA 4 punto 6: "indietro" come i popup di conferma (X / annulla): item col nome e la riga clic, slot in Ondata4Glyphs
            put(h, Ondata5Glyphs.ANDAMENTO_BACK_SLOTS, pane("&cindietro", List.of("&eclicca per tornare indietro")), onBack);
            if (blueItem != null) {
                put(h, Ondata5Glyphs.ANDAMENTO_BLUE_SLOTS, blueItem, blueAction);
            }
            h.inventory.setItem(Ondata5Glyphs.ANDAMENTO_TURNI_SLOTS[0], shiftsIcon(Shifts.Section.INTERNO));
            h.inventory.setItem(Ondata5Glyphs.ANDAMENTO_TURNI_SLOTS[1], shiftsIcon(Shifts.Section.ESTERNO));
        } else {
        put(h, L_X, pane("&cindietro", List.of()), onBack);
        if (blueItem != null) {
            put(h, L_BTN, blueItem, blueAction);
        } else if (filters.size() > 1 || search != null) {
            int n = filters.size();
            List<String> fl = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                fl.add(i == fi ? "&a» " + filters.get(i).label() : "&8" + filters.get(i).label());
            }
            fl.add("");
            fl.add(n > 1 ? (search != null ? "&esinistro su &8| &edestro giù &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca" : "&esinistro su &8| &edestro giù")
                    : "&f" + KeyIcons.SHIFT_RIGHT + "&e cerca");
            put(h, L_BTN, pane("&bfiltra per", fl), n > 1 ? () -> {
                reopen.open(Math.floorMod(fi - 1, n), 0);
            } : null);
            if (n > 1) {
                putRight(h, L_BTN, () -> {
                    reopen.open((fi + 1) % n, 0);
                });
            }
            if (search != null) {
                for (int s : L_BTN) {
                    h.dropActions.put(s, search);
                }
            }
        } else {
            put(h, L_BTN, pane("&b" + bar, List.of()), null);
        }
        String pgLore = "&7pagina: &f" + (cur + 1) + "&8/&f" + pages;
        put(h, new int[]{L_PREV}, pane("&7pagina precedente", List.of(pgLore)), cur > 0 ? () -> {
            reopen.open(fi, cur - 1);
        } : null);
        put(h, new int[]{L_NEXT}, pane("&7pagina successiva", List.of(pgLore)), cur < pages - 1 ? () -> {
            reopen.open(fi, cur + 1);
        } : null);
        }
        if (rows.isEmpty()) {
            h.inventory.setItem(22, icon("task_cartella_vuota", "&7nessuna voce", List.of()));   // centro della griglia 7x3 (come TaskGui)
        }
        for (int i = 0; i < L_PER_PAGE; i++) {
            int idx = cur * L_PER_PAGE + i;
            if (idx >= rows.size()) {
                break;
            }
            Entry e = rows.get(idx);
            int slot = compact ? Ondata5Glyphs.ANDAMENTO_SLOTS[i] : 10 + (i / 7) * 9 + (i % 7);
            h.inventory.setItem(slot, e.item());
            if (e.head() != null) {   // skin di un player offline non ancora nota: a caricamento finito si ridisegna la testa
                UUID hid = e.head();
                Heads.whenReady(hid, () -> {
                    if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == h) {
                        h.inventory.setItem(slot, Heads.head2dLike(hid, false, e.item()));
                    }
                });
            }
            if (e.left() != null) {
                h.actions.put(slot, e.left());
            }
            if (e.right() != null) {
                h.rightActions.put(slot, e.right());
            }
        }
        p.openInventory(h.inventory);
    }

    // ==================================================================
    //  Testo nel titolo
    // ==================================================================

    /** Punteggiatura del font tiny (TINY_PUNCT.md), avanzamento = larghezza + 1. */
    private static final String PUNCT = "!?,.:'-/%()#+";
    private static final int[] PUNCT_ADV = {2, 5, 3, 2, 2, 2, 4, 4, 6, 3, 3, 6, 4};

    private static int tinyAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            int pi = PUNCT.indexOf(ch);
            total += pi >= 0 ? PUNCT_ADV[pi] : ch == ' ' ? 4 : (ch == 'i' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static boolean tinyChar(char ch) {
        return ch < 128 && (Character.isLetterOrDigit(ch) || PUNCT.indexOf(ch) >= 0);
    }

    /** Accorcia finche' sta in max px: abbrevia la parola piu' lunga col punto, poi taglia (il testo non esce mai). */
    private static String fit(String text, int max) {
        String t = text == null ? "" : text.trim();
        while (tinyAdvance(t) > max) {
            String[] w = t.split(" ");
            int li = -1;
            int best = 3;
            for (int i = 0; i < w.length; i++) {
                int len = w[i].endsWith(".") ? w[i].length() - 1 : w[i].length();
                if (len > best || (len == best && li >= 0)) {
                    li = i;
                    best = len;
                }
            }
            if (li < 0) {
                break;
            }
            String base = w[li].endsWith(".") ? w[li].substring(0, w[li].length() - 1) : w[li];
            w[li] = base.substring(0, base.length() - 1) + ".";
            t = String.join(" ", w);
        }
        while (tinyAdvance(t) > max && t.length() > 1) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return tinyAdvance(t) > max ? "" : t;
    }

    private void smallText(GuiTitle g, String raw, String font, int cx, int max, boolean upper) {
        smallText(g, raw, font, cx, max, upper, "&f");
    }

    /** Testo tiny centrato su cx (set F500 testo / F600 ombra del font dato), nel colore dato (es. grigio per la riga spenta). */
    private void smallText(GuiTitle g, String raw, String font, int cx, int max, boolean upper, String color) {
        String src = raw == null ? "" : upper ? raw.toUpperCase(Locale.ROOT) : raw;
        StringBuilder safe = new StringBuilder();
        for (char ch : src.toCharArray()) {
            safe.append(tinyChar(ch) ? ch : ' ');
        }
        String text = fit(safe.toString().replaceAll(" +", " ").trim(), max);
        if (text.isEmpty()) {
            return;
        }
        int st = cx - Math.max(0, tinyAdvance(text) - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            StringBuilder n = new StringBuilder();
            StringBuilder sh = new StringBuilder();
            for (char ch : w.toCharArray()) {
                n.append((char) (BAR_BASE + ch));
                sh.append((char) (BAR_SHADOW + ch));
            }
            g.at(st + off + 1 + IMG, GuiTitle.shadowCode(plugin) + sh, font, wa);
            g.at(st + off + IMG, color + n, font, wa);
            off += wa + 4;
        }
    }

    /** Numero pagina "n/tot" centrato (cifre e "/" da 6 px), sempre disegnato; dx = 7 dentro uno sfondo a cursore reale. */
    private void navText(GuiTitle g, int page, int pages, String font, char base, char shadow, int cx, int dx) {
        String plain = Math.max(1, page) + "/" + Math.max(1, pages);
        if (plain.length() * 6 > NAV_MAX) {
            plain = String.valueOf(page);
        }
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (base + o));
            sh.append((char) (shadow + o));
        }
        int adv = plain.length() * 6;
        int start = cx - (adv - 1) / 2;
        g.at(start + 1 + IMG + dx, GuiTitle.shadowCode(plugin) + sh, font, adv);
        g.at(start + IMG + dx, "&f" + n, font, adv);
    }

    /** Un glifo piccolo del pack alla colonna x dell'immagine (advance = larghezza + 1); dx = 7 dentro uno sfondo da scurire. */
    private void glyph(GuiTitle g, String glyph, String font, int x, int adv, String color, int dx) {
        g.at(x + IMG + dx, color + glyph, font, adv);
    }

    /** Valore con le cifre bianche (0..9 . : / - +), centrato su cx; se non ci sta in max px resta la parte iniziale. */
    private void whiteNum(GuiTitle g, String text, String font, int cx, int max, int dx) {
        if (text == null || text.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        int adv = 0;
        for (char ch : text.toCharArray()) {
            int i = WHITE_CHARS.indexOf(ch == ',' ? '.' : ch);
            if (i < 0) {
                continue;
            }
            int a = (ch == '.' || ch == ',' || ch == ':') ? 2 : 4;
            if (adv + a > max + 1) {
                break;
            }
            sb.append((char) (WHITE_BASE + i));
            adv += a;
        }
        if (adv == 0) {
            return;
        }
        glyph(g, sb.toString(), font, cx - (adv - 1) / 2, adv, "&f", dx);
    }

    // ==================================================================
    //  Item
    // ==================================================================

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

    private void putRight(Holder h, int[] slots, Runnable action) {
        for (int s : slots) {
            h.rightActions.put(s, action);
        }
    }

    /** Pane invisibile (pulsanti disegnati nell'immagine). */
    private ItemStack pane(String name, List<String> lore) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        decorate(meta, name, lore);
        stack.setItemMeta(meta);
        return stack;
    }

    /** Item con un'icona del pack (assets/blockmania/items/<model>.json). */
    private ItemStack icon(String model, String name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("blockmania", model));
        decorate(meta, name, lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private void decorate(ItemMeta meta, String name, List<String> lore) {
        meta.displayName(plugin.text(LoreWrap.name(name)));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(lore(lore));
        }
    }

    private List<Component> lore(List<String> raw) {
        List<Component> out = new ArrayList<>();
        for (String line : LoreWrap.wrap(raw)) {
            out.add(line == null || line.isBlank() ? plugin.color(" ") : plugin.text(line));
        }
        return out;
    }

    private String roleName(Player p) {
        AdminCommand a = plugin.getAdminCommand();
        return a == null ? "-" : a.roleNameOf(p);
    }

    private static String stars(double avg, int n) {
        return n == 0 ? "-" : String.format(Locale.ROOT, "%.1f", avg).replace('.', ',') + " (" + n + ")";
    }

    private static int orderNumber(StaffTasks.Task k, String orderId) {
        List<StaffTasks.Order> os = k.orders();
        for (int i = 0; i < os.size(); i++) {
            if (os.get(i).id().equals(orderId)) {
                return i + 1;
            }
        }
        return 0;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('&', ' ').replace('§', ' ').trim();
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
        Runnable alt = click == ClickType.SHIFT_RIGHT ? h.dropActions.get(slot) : null;   // shift + destro: azione speciale (cerca / elimina)
        if (alt != null) {
            action = alt;
        } else if (click.isRightClick() && h.rightActions.containsKey(slot)) {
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

    /** Popup chiuso con ESC: si riapre (si esce solo con i pulsanti). Chiusura vera: i filtri cercati spariscono. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        if (h.popup && h.reopens < 40 && event.getReason() == InventoryCloseEvent.Reason.PLAYER
                && event.getPlayer() instanceof Player p) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
                    h.reopens++;
                    h.dead = false;
                    p.openInventory(h.inventory);
                }
            });
            return;
        }
        if (event.getReason() != InventoryCloseEvent.Reason.OPEN_NEW) {
            advFilters.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        advFilters.remove(event.getPlayer().getUniqueId());
        lastPage.remove(event.getPlayer().getUniqueId());
    }
}
