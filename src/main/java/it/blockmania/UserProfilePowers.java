package it.blockmania;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.view.AnvilView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongConsumer;

/**
 * Servizi UI riusabili del profilo utente: popup comandi a 3 icone con frecce (userprofile-2..5),
 * anvil numerico, conferma generica (userprofile-6/7). Le icone delle azioni sono disegnate
 * nell'immagine di sfondo: i click sono su slot invisibili allineati alle icone.
 */
public final class UserProfilePowers implements Listener {

    // ---------- costanti configurabili (da PACK_USERPROFILE.md) ----------
    private static final int IMG = -22;
    private static final String FONT_UP = "minecraft:userprofile";
    private static final String FONT_UP2 = "minecraft:userprofile2";

    /**
     * Disegna lo sfondo del consumer (colori pieni) scurito x0.6, come confirmOver, e sopra l'inventario del player a colori
     * pieni (drawInventoryFull, variante dichiarata dallo sfondo con invVariant). Il consumer deve disegnare anche il titolo
     * della GUI di sotto (topTitleDim): cosi' resta uguale, solo scurito; i popup NON scrivono un loro titolo in alto.
     */
    static void drawDimmed(BlockMania plugin, GuiTitle g, Consumer<GuiTitle> background) {
        GuiTitle tmp = new GuiTitle(plugin);
        background.accept(tmp);
        Character v = INV.remove(tmp);
        char variant = v == null ? INV_DEFAULT : v;
        Consumer<GuiTitle> title = TITLE.remove(tmp);
        if (title != null) {
            TITLE.put(g, title);   // per ridisegnarlo sopra un popup che copre la barra in alto (redrawTitleDim)
        }
        g.atComponent(0, MinesGui.tint(tmp.build(), null), tmp.cursor());
        drawInventoryFull(plugin, g, variant);
        INV.put(g, variant);   // se g e' a sua volta lo sfondo di un altro popup, la variante passa al livello sopra
    }

    // ---------- inventario a colori pieni sopra lo sfondo scurito (font inv_full di Sara, docs/INV_FULL.md) ----------
    private static final String FONT_INV = "minecraft:inv_full";
    /** inv_full_b.png: userprofile*, ticket, ticket-2 (inventario 1 px piu' in basso). */
    static final char INV_LOW = '\uE001';
    /** inv_full.png: task, regole, regole-2, regole-3, mines, ricompense*, potenziamenti, shopitem, oggetti. */
    static final char INV_HIGH = '\uE000';
    /** Staffprofile a 6 righe: ora e' inv_full U+E000 (come INV_HIGH); inv_full_sp (E002) non serve piu'. */
    static final char INV_STAFF = '\uE000';   // staffprofile a 6 righe: stesso inventario di task (inv_full U+E000)
    /** Nessun inventario da ridisegnare (ticket-3..8, incudine vanilla, sfondi che non sono a pagina intera). */
    static final char INV_NONE = 0;
    /** Variante usata se lo sfondo non la dichiara con invVariant (profilo, lo sfondo di default dei popup comandi). */
    private static final char INV_DEFAULT = INV_LOW;
    /** Stessa x dello sfondo a pagina intera, cursore reale (INV_FULL.md). */
    private static final int INV_X = -15;
    /** Avanzamento reale del glifo (ultima colonna opaca x=184, +2), uguale agli sfondi a 186. */
    private static final int INV_REAL = 186;
    /** Variante dichiarata dagli sfondi (chiave = il GuiTitle in cui disegnano; identita', si toglie appena letta). */
    private static final Map<GuiTitle, Character> INV = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * Come ridisegnare il titolo della GUI di sotto (stessa chiave di INV), col cursore 7 px indietro come nel titolo normale:
     * serve a riscriverlo sopra i popup a pagina intera che coprono la barra in alto.
     */
    private static final Map<GuiTitle, Consumer<GuiTitle>> TITLE = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * Lo sfondo disegnato in g dichiara come si scrive il suo titolo (draw: stesso codice del titolo normale, cursore 7 px
     * indietro). Lo fa gia' topTitleDim; serve a chi scrive il titolo in altro modo (ricompense, potenziamenti).
     */
    static void titleRedraw(GuiTitle g, Consumer<GuiTitle> draw) {
        if (draw != null) {
            TITLE.put(g, draw);
        }
    }

    /**
     * I popup comandi userprofile-2..18 (U+E101..E111) sono immagini a pagina intera con la barra in alto opaca e chiara:
     * coprono il titolo scurito dello sfondo. Questo lo riscrive (stesso testo e posizione, scurito) sopra il popup.
     * g deve essere col cursore 7 px indietro (convenzione del titolo normale, dopo un'immagine dichiarata 179); da
     * chiamare per ULTIMO, cosi' un errore di larghezza non sposta altro.
     */
    private static void redrawTitleDim(BlockMania plugin, GuiTitle g) {
        Consumer<GuiTitle> draw = TITLE.get(g);
        if (draw == null) {
            return;
        }
        GuiTitle t = new GuiTitle(plugin);
        draw.accept(t);
        g.atComponent(0, MinesGui.tint(t.build(), null), t.cursor());
    }

    /** Lo sfondo a pagina intera disegnato in g dichiara quale variante di inv_full gli corrisponde (da chiamare nel consumer). */
    static void invVariant(GuiTitle g, char variant) {
        INV.put(g, variant);
    }

    /**
     * Inventario del player a colori pieni (font minecraft:inv_full): da disegnare dopo lo sfondo scurito e prima del pannello
     * del popup, con il cursore REALE (come dopo drawDimmed). variant = INV_LOW / INV_HIGH / INV_STAFF / INV_NONE (non disegna niente).
     */
    /** Riaperture fatte per ogni popup (limite di sicurezza di reopenOnEscape). */
    private static final Map<Inventory, Integer> REOPENS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * R-ESC (docs/REGOLE_GUI.md): un popup si chiude solo con i suoi pulsanti. Da chiamare in onClose dei popup delle altre
     * classi: se chosen dice false (nessun pulsante premuto) il popup si riapre al tick dopo, ma solo se il player e' online
     * e non si e' aperta un'altra GUI (top inventory = inventario del player), e solo se la chiusura e' del player
     * (Reason.PLAYER, come TaskGui). Massimo 40 riaperture per popup.
     */
    static void reopenOnEscape(BlockMania plugin, InventoryCloseEvent event, Player p, Inventory inv,
                               java.util.function.BooleanSupplier chosen) {
        // solo se l'ha chiuso il player (ESC / tasto inventario): mai dopo morte, teleport, chiusure del plugin o spegnimento
        if (event == null || event.getReason() != InventoryCloseEvent.Reason.PLAYER || !plugin.isEnabled()) {
            return;
        }
        if (p == null || inv == null || chosen.getAsBoolean()) {
            return;
        }
        int n = REOPENS.getOrDefault(inv, 0);
        if (n >= 40) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && !chosen.getAsBoolean()
                    && p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
                REOPENS.put(inv, n + 1);
                p.openInventory(inv);
            }
        });
    }

    static void drawInventoryFull(BlockMania plugin, GuiTitle g, char variant) {
        if (variant == INV_NONE) {
            return;
        }
        g.at(INV_X, "&f" + variant, FONT_INV, INV_REAL);
    }

    /**
     * Avanzamento REALE dell'immagine (ultima colonna opaca + 1, misurata sui PNG): 169 per i popup solo-pannello
     * (userprofile-19..23 = E112..E116, opachi fino a x=168), 186 per le immagini a pagina intera.
     */
    static int realAdvance(String img) {
        if (img != null) {
            for (char ch : img.toCharArray()) {
                if (ch >= '\ue112' && ch <= '\ue116') {
                    return 169;
                }
            }
        }
        return 186;
    }

    /** Avanzamento DICHIARATO per i testi calibrati con IMG = -22 (convenzione Tickets): reale - 7 (179 per le immagini intere). */
    static int declaredAdvance(String img) {
        return realAdvance(img) - 7;
    }

    /** Font per l'immagine: la tipologia (E114/E115) sta nel font userprofile2. */
    private static String fontFor(String img) {
        return img != null && (img.contains("\uE114") || img.contains("\uE115") || img.contains("\uE116")) ? FONT_UP2 : FONT_UP;
    }
    private static final String IMG_MAIN = "";
    private static final String IMG_GIVE_REMOVE_SET = "";    // userprofile-2
    private static final String IMG_REMOVE_SET_FULL = "";    // userprofile-3
    private static final String IMG_REMOVE_SET_RESET = "";   // userprofile-4
    private static final String IMG_SET_FULL_RESET = "";     // userprofile-5
    private static final String IMG_CONFIRM = "";            // userprofile-6 (7 identica)
    private static final String IMG_EMPTY = "";              // userprofile-8 (cornice con hamburger)
    private static final String IMG_BAN_A = "\uE108";             // userprofile-9: add, remove, reduce
    private static final String IMG_BAN_B = "\uE109";             // userprofile-10: remove, reduce, reset
    private static final String IMG_MUTE_A = "\uE10A";            // userprofile-11
    private static final String IMG_MUTE_B = "\uE10B";            // userprofile-12
    private static final String IMG_SET_FULL_USES = "\uE10E";    // userprofile-15: set, full, setuses
    private static final String IMG_FULL_USES_RESET = "\uE10F";  // userprofile-16: full, setuses, reset
    private static final String IMG_SET_FULL_INF = "";     // userprofile-17: set, full, infinite (stamina)
    private static final String IMG_FULL_INF_RESET = "";   // userprofile-18: full, infinite, reset (stamina)
    private static final String IMG_WARN ="\uE10C";              // userprofile-13: add, remove, reset
    private static final String IMG_ANVIL = "㸈";              // incudine personalizzata (pack ticket)
    /** ONDATA 4 punto 15: stesso scurimento di MinesGui.tint (x0.6 = 154/255), non piu' il grigio piatto #555555 (troppo scuro / diverso dagli altri popup). */
    private static final String DIM = "&#9a9a9a";
    private static final int SIZE = 54;

    // slot (rawSlot 0..53; slot = riga*9+colonna, x container = 8+18c, y container = 18+18r)
    private static final int[] SLOTS_ICON = {20, 22, 24};          // 3 icone (container 44/80/116, 54)
    private static final int[] SLOTS_X = {1, 2};                   // X rossa (container 26,19)
    private static final int[] SLOTS_BLUE = {6, 7};                // pulsante blu in alto a destra (container 128,18)
    private static final int SLOT_PREV = 38;                       // freccia sinistra (container 43,93)
    private static final int SLOT_NEXT = 42;                       // freccia destra (container 113,93)
    private static final int[] SLOTS_YES = {19, 20, 21, 28, 29, 30};   // CONFERMA (container 27,63)
    private static final int[] SLOTS_NO = {23, 24, 25, 32, 33, 34};    // ANNULLA (container 92,63)

    // testo piccolo nella barra e numero pagina (stessi set dei popup ticket-5, font tiny2)
    private static final char BAR = '';
    private static final char BAR_SH = '';
    private static final char NAV2 = '';
    private static final char NAV2_SH = '';
    private static final String FONT_TINY3 = "minecraft:tiny3";   // = tiny2 alzato di 18 px (barra del popup userprofile)
    private static final String FONT_TINY4 = "minecraft:tiny4";   // font alto: testo sopra il bordo, per la barra dell'anvil
    private static final int ANVIL_BAR_CX = 99;                   // centro barra anvil (container 23..153)
    private static final int ANVIL_BAR_MAX = 112;
    private static final int BAR_MAX = 60;    // userprofile-2..18: interno 64..125 (62 px), 1 px libero per lato (ombra compresa)
    private static final int BAR_CX = 94;     // barra centrale (63,33,64,14) -> centro x 95
    private static final int BAR_WIDE_MAX = 64;   // userprofile-19..23 (U+E112..E116) allargate: interno 61..128 (BAR_WIDTH.md)
    private static final int BAR_WIDE_CX = 95;
    private static final int NAV_CX = 94;     // barra frecce (71,109,48,12) -> centro x 95/96

    private final BlockMania plugin;
    private final Set<UUID> switching = new HashSet<>();
    private final Map<UUID, AnvilSession> anvils = new HashMap<>();
    private final Map<UUID, AnvilSession> awaiting = new java.util.concurrent.ConcurrentHashMap<>();   // in attesa del prossimo messaggio in chat

    public UserProfilePowers(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  Tipi interni
    // ------------------------------------------------------------------

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        String kind;                 // "cmds" oppure "confirm"
        java.util.function.Consumer<GuiTitle> background;   // sfondo personalizzato (null = profilo)
        String image = IMG_EMPTY;    // immagine mostrata (serve da sfondo per la conferma)
        boolean dead;                // gia' gestita: la chiusura non va interpretata
        boolean fired;               // scelta gia' presa (anti doppio click: onClick mette chosen PRIMA dell'azione, quindi serve un flag a parte)
        boolean chosen;              // premuto un pulsante che porta via (solo allora il popup si puo' chiudere, R-ESC)
        int reopens;                 // quante volte e' stato riaperto dopo una chiusura con ESC (limite di sicurezza)
        final Map<Integer, Runnable> actions = new HashMap<>();
        /** Slot che non portano via (informazioni): cliccarli non vale come scelta. */
        final Set<Integer> stay = new HashSet<>();
        /** Non piu' usato (1.97.2): il reset e' un click normale, poi la conferma INDIETRO/CONFERMA. */
        final Set<Integer> qOnly = new HashSet<>();
        /** Azione alternativa sul tasto Q (slot con click normale E azione Q diversa: pannelli-icona di Davide). */
        final Map<Integer, Runnable> qActions = new HashMap<>();
        // popup comandi: barra e numero pagina, per ridisegnarli sotto una conferma (R-BG)
        String label = "";
        int page;
        int pages = 1;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class AnvilSession {
        AnvilView view;
        String title;
        String barText;
        long min;
        long max;
        LongConsumer onOk;
        Runnable onCancel;
        boolean done;
        // modalita' testo libero (askText)
        boolean text;
        String initial = "";
        Consumer<String> onText;
        /** Testo arrivato al limite dell'incudine: per default il popup "continuare in chat?" (fullToChat). */
        Consumer<String> onFull;
        /** onFull passato dal chiamante (null = quello di default), per riaprire l'incudine uguale. */
        Consumer<String> customFull;
        /** ONDATA 5: testo del foglio (slot 1) e righe di info nella lore di INVIA (null = default). */
        String sheetTitle;
        String sheetLore;
        List<String> sendInfo;
    }

    // ONDATA 5 (L/M): opzioni della PROSSIMA incudine (foglio e info nella lore di INVIA); le consuma askText / askNumber.
    private String nextSheetTitle;
    private String nextSheetLore;
    private List<String> nextSendInfo;

    /**
     * Imposta per la PROSSIMA incudine il testo del foglio (nome + riga di lore) e le righe info che compaiono anche nella lore
     * di INVIA. Chiamare subito prima di askText / askNumber.
     */
    public UserProfilePowers anvilNote(String sheetTitle, String sheetLore, List<String> sendInfo) {
        nextSheetTitle = sheetTitle;
        nextSheetLore = sheetLore;
        nextSendInfo = sendInfo == null ? null : List.copyOf(sendInfo);
        return this;
    }

    private void takeNote(AnvilSession s) {
        s.sheetTitle = nextSheetTitle;
        s.sheetLore = nextSheetLore;
        s.sendInfo = nextSendInfo;
        nextSheetTitle = null;
        nextSheetLore = null;
        nextSendInfo = null;
    }

    /** Titolo dell'incudine: immagine SENZA la GUI vanilla (ONDATA 5 M) e testo nella barra. */
    private Component anvilTitle(String barText) {
        GuiTitle at = new GuiTitle(plugin);
        int dx = Ondata5Glyphs.ANVIL_SHIFT != null ? Ondata5Glyphs.ANVIL_SHIFT : plugin.getConfig().getInt("tickets.anvil-shift", -52);
        if (Ondata5Glyphs.ANVIL_IMAGE != null) {
            at.at(-15 + dx, "&f" + Ondata5Glyphs.ANVIL_IMAGE, Ondata5Glyphs.ANVIL_FONT, Ondata5Glyphs.ANVIL_ADV);
        } else {
            at.at(-15 + dx, "&f" + IMG_ANVIL, "", 179);
        }
        anvilBar(at, dx, barText);
        return at.build();
    }

    /** Nome dell'oggetto 0 (casella di testo): ANNULLA se non c'e' un testo iniziale. */
    private static final String CANCEL_NAME = "ANNULLA";

    /** Testo scritto nell'incudine di testo: se e' ancora "ANNULLA" (nome del pulsante) vale il testo iniziale. */
    private static String typed(AnvilView av, AnvilSession s) {
        String raw = av.getRenameText() == null ? s.initial : av.getRenameText();
        return s.initial.isEmpty() && CANCEL_NAME.equals(raw) ? "" : raw;
    }

    private ItemStack anvilCancelItem(AnvilSession s) {
        ItemStack in = new ItemStack(Material.GLASS_PANE);
        ItemMeta im = in.getItemMeta();
        im.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        im.displayName(Component.text(s.text && !s.initial.isEmpty() ? s.initial : CANCEL_NAME));
        im.lore(lore(List.of("&eclicca per tornare indietro")));
        LoreWrap.fix(im);   // tasti -> icone
        in.setItemMeta(im);
        return in;
    }

    private ItemStack anvilSheet(AnvilSession s, List<String> defLore) {
        List<String> l = new ArrayList<>();
        if (s.sheetLore != null && !s.sheetLore.isBlank()) {
            l.add("&7" + s.sheetLore);
        } else {
            l.addAll(defLore);
        }
        return pane("&e" + (s.sheetTitle != null ? s.sheetTitle : s.title), l);
    }

    private ItemStack anvilSend(AnvilSession s, boolean ok, String bad, String badLore) {
        List<String> l = new ArrayList<>();
        if (ok) {
            if (s.sendInfo != null) {
                l.addAll(s.sendInfo);
                l.add("");
            }
            l.add("&eclicca per inviare " + (s.text ? "il messaggio" : "il valore") + " e confermare");
            return pane("&aINVIA", l);
        }
        l.add(badLore);
        return pane("&c" + bad, l);
    }

    /** Caratteri massimi del nome nell'incudine (limite del client). */
    private static final int ANVIL_LIMIT = 50;

    /**
     * Sfondo del popup "continuare in chat?": l'incudine custom (anvil_vanilla.png) nel font task_anvil del pack con ascent 0
     * (la chest da 6 righe a schermo parte 28 px piu' in alto dell'incudine); testo scritto nella barra in alto dell'incudine
     * col set F500/F600 dello stesso font (tiny3 abbassato di 2 px). In x niente tickets.anvil-shift (vale solo nell'incudine).
     */
    private static final String ANVIL_BG = "\ue190";
    private static final String ANVIL_BG_FONT = "minecraft:task_anvil";
    private static final int ANVIL_BG_REAL = 186;
    private static final int ANVIL_BG_BAR_CX = 95;
    private static final int ANVIL_BG_BAR_MAX = 118;

    // ------------------------------------------------------------------
    //  API pubblica
    // ------------------------------------------------------------------

    public boolean owns(Player p) {
        if (p == null) {
            return false;
        }
        if (anvils.containsKey(p.getUniqueId()) || awaiting.containsKey(p.getUniqueId())) {
            return true;
        }
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
            return true;
        }
        UserProfileMines m = plugin.getProfileMines();
        UserProfileUpgrades u = plugin.getProfileUpgrades();
        UserProfileRewards r = plugin.getProfileRewards();
        return (m != null && m.owns(p)) || (u != null && u.owns(p)) || (r != null && r.owns(p));
    }

    /**
     * Popup comandi nuovo (AGGIUNGI RIMUOVI IMPOSTA MAXA INFINITO AZZERA, selezione blu + CONFERMA). status = riga "ORA 12/20" (puo' essere vuota).
     * Se tra i comandi c'e' qualcosa che il popup non conosce (es. setuses) resta il popup vecchio.
     */
    public void openPowerCommands(Player staff, String label, String status, List<String> cmds, Consumer<String> onPick, Runnable onBack,
                                  Consumer<GuiTitle> background) {
        openPowerCommands(staff, label, status, cmds, onPick, onBack, background, false);
    }

    /** typed = il numero si scrive a mano col tastierino (niente +1/+10/-1/-10). */
    public void openPowerCommands(Player staff, String label, String status, List<String> cmds, Consumer<String> onPick, Runnable onBack,
                                  Consumer<GuiTitle> background, boolean typed) {
        if (!CmdPopups.supports(cmds)) {
            openCommands(staff, label, cmds, onPick, onBack, false, null, background);
            return;
        }
        CmdPopups.CmdSpec sp = new CmdPopups.CmdSpec();
        sp.bg = plugin.getCmdPopups().bgOf(background);
        sp.title = label == null ? "" : label.toUpperCase(java.util.Locale.ROOT);
        sp.status = status == null ? "" : status;
        sp.cmds = List.copyOf(cmds);
        sp.onPick = onPick;
        sp.onBack = onBack;
        sp.typed = typed;
        plugin.getCmdPopups().commands(staff, sp);
    }

    /** Popup comandi a 3 icone per pagina, con frecce che scorrono. */
    public void openCommands(Player staff, String label, List<String> cmds, Consumer<String> onPick, Runnable onBack,
                             boolean historyButton, Runnable onHistory) {
        openCommands(staff, label, cmds, onPick, onBack, historyButton, onHistory, null);
    }

    /** Come sopra, con sfondo personalizzato (gia' scurito) al posto del profilo scurito. */
    public void openCommands(Player staff, String label, List<String> cmds, Consumer<String> onPick, Runnable onBack,
                             boolean historyButton, Runnable onHistory, Consumer<GuiTitle> background) {
        showCommands(staff, label, cmds == null ? List.of() : List.copyOf(cmds), 0, onPick, onBack, historyButton, onHistory, background, null);
    }

    /**
     * ONDATA 5 (K): popup piccolo con pagine per scegliere una voce (es. una regola): 3 per pagina, frecce, X = onBack. info:
     * per ogni id {nome colorato, riga descrizione, riga clic}; sfondo = quello della pagina da cui si e' partiti (background).
     */
    public void openPicker(Player staff, String label, List<String> ids, Map<String, String[]> info, Consumer<String> onPick,
                           Runnable onBack, Consumer<GuiTitle> background) {
        showPicker(staff, label, ids == null ? List.of() : List.copyOf(ids), info == null ? Map.of() : info, 0, onPick, onBack, background);
    }

    /** ONDATA 5 (K): popup scelta 7x2 (popup_scelta5): X, barra, tasto blu, 14 pittogrammi regola, frecce slot 29 / 33 con N/M in mezzo. */
    private void showPicker(Player p, String label, List<String> ids, Map<String, String[]> info, int page, Consumer<String> onPick,
                            Runnable onBack, Consumer<GuiTitle> background) {
        int per = Ondata5Glyphs.PICKER_PER_PAGE;
        int pages = Math.max(1, (ids.size() + per - 1) / per);
        int pg = Math.max(0, Math.min(pages - 1, page));
        Holder h = new Holder();
        h.kind = "picker";
        h.background = background;
        h.label = label == null ? "" : label;
        h.page = pg;
        h.pages = pages;
        GuiTitle g = new GuiTitle(plugin);
        if (background != null) {
            drawDimmed(plugin, g, background);
        } else {
            g.at(-15, DIM + IMG_MAIN, FONT_UP, 186);
            drawInventoryFull(plugin, g, INV_DEFAULT);
        }
        g.at(-15, "&f" + Ondata5Glyphs.PICKER_IMAGE, Ondata5Glyphs.PICKER_FONT, Ondata5Glyphs.PICKER_ADV);
        centered(plugin, g, "REGOLA", 95, 62, Ondata5Glyphs.PICKER_BAR_FONT);
        PageNum.draw(plugin, g, pg + 1 + "/" + pages, 95, IMG, Ondata5Glyphs.PICKER_NUM_FONT);
        int first = pg * per;
        int shown = Math.min(per, ids.size() - first);
        for (int i = 0; i < shown; i++) {
            g.at(15 + 18 * (1 + i % 7) + 2 + IMG, "&f" + Ondata5Glyphs.PICKER_ICON, "minecraft:resoconto5_r" + (i / 7 + 1), 13);
        }
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());
        Runnable back = () -> later(onBack);
        for (int s : Ondata5Glyphs.PICKER_X) {
            put(h, s, pane("&cindietro", List.of()), back);
        }
        for (int s : Ondata5Glyphs.PICKER_BLUE) {
            put(h, s, pane("&einformazioni", List.of("&7regole: &f" + ids.size(), "&7pagina: &f" + (pg + 1) + "/" + pages)), null);
            h.stay.add(s);
        }
        if (pages > 1) {
            put(h, Ondata5Glyphs.PICKER_PREV, pane("&7pagina precedente", List.of()),
                    () -> showPicker(p, label, ids, info, Math.floorMod(pg - 1, pages), onPick, onBack, background));
            put(h, Ondata5Glyphs.PICKER_NEXT, pane("&7pagina successiva", List.of()),
                    () -> showPicker(p, label, ids, info, (pg + 1) % pages, onPick, onBack, background));
        }
        for (int i = 0; i < shown; i++) {
            String id = ids.get(first + i);
            String[] in = info.containsKey(id) ? info.get(id) : new String[]{"&f" + id, "", "&eclicca per scegliere"};
            int slot = 10 + (i / 7) * 9 + (i % 7);
            put(h, slot, pane(in[0], List.of("&7" + in[1], "", in[2])), () -> later(() -> onPick.accept(id)));
        }
        open(p, h);
    }

    // ------------------------------------------------------------------
    //  ONDATA 5 (K): flusso AGGIUNGI sanzione: regola -> "messaggio personalizzato?" -> [incudine] -> ultima conferma
    // ------------------------------------------------------------------

    /**
     * Flusso unico per ban / warn / mute (e per le sanzioni staff). rules = solo quelle con la sanzione cliccata; who = "player" o
     * "staffer". 1) popup piccolo con pagine, click sulla regola; 2) conferma SI / NO "vuoi scrivere un messaggio personalizzato";
     * 3) SI = incudine (unica eccezione), ANNULLA torna alla domanda; 4) sempre l'ultima conferma (finalText) e poi onDone(regola, messaggio).
     * onMenu = X del popup regole, onCancel = NO dell'ultima conferma. bg = sfondo della pagina da cui si e' partiti.
     */
    public void ruleFlow(Player p, String kindLabel, String who, List<Rules.Rule> rules, Consumer<GuiTitle> bg, Runnable onMenu,
                         Runnable onCancel, Function<Rules.Rule, String> finalText, BiConsumer<Rules.Rule, String> onDone) {
        List<Rules.Rule> sorted = new ArrayList<>(rules == null ? List.of() : rules);
        sorted.sort(Comparator.comparing(Rules.Rule::code, String.CASE_INSENSITIVE_ORDER));
        if (sorted.isEmpty()) {
            GuiMsg.send(plugin, p, "&cnessuna regola con questa sanzione");
            later(onMenu);
            return;
        }
        // scelta della regola: griglia 5x4 (CmdPopups.ruleList), un clic sulla regola la sceglie
        plugin.getCmdPopups().ruleList(p, bg, kindLabel.toUpperCase(java.util.Locale.ROOT), sorted,
                r -> ruleAsk(p, kindLabel, who, r, bg, onCancel, finalText, onDone), onMenu);
    }

    private void ruleAsk(Player p, String kindLabel, String who, Rules.Rule r, Consumer<GuiTitle> bg, Runnable onCancel,
                         Function<Rules.Rule, String> finalText, BiConsumer<Rules.Rule, String> onDone) {
        confirmOver(p, "Oltre al " + kindLabel + " vuoi scrivere un messaggio personalizzato al " + who + "?", bg, () -> {
            // SI: l'incudine e' l'unica eccezione; ANNULLA torna a questa domanda, dopo l'incudine c'e' sempre l'ultima conferma
            anvilNote("Scrivi il messaggio per il " + who + ".", "Oltre 50 caratteri scrivilo in chat.", List.of("&7regola: &f" + r.code()));
            askText(p, "messaggio per il " + who, "MESSAGGIO " + who.toUpperCase(java.util.Locale.ROOT), "", msg -> {
                ruleFinal(p, r, msg == null ? "" : msg, bg, onCancel, finalText, onDone);
            }, () -> ruleAsk(p, kindLabel, who, r, bg, onCancel, finalText, onDone));
        }, () -> ruleFinal(p, r, "", bg, onCancel, finalText, onDone), null, "si", "no");
    }

    private void ruleFinal(Player p, Rules.Rule r, String msg, Consumer<GuiTitle> bg, Runnable onCancel,
                           Function<Rules.Rule, String> finalText, BiConsumer<Rules.Rule, String> onDone) {
        confirmOver(p, finalText.apply(r), bg, () -> onDone.accept(r, msg), onCancel);
    }

    /** Anvil numerico: accetta solo numeri tra min e max, altrimenti avvisa e riapre. */
    public void askNumber(Player staff, String title, long min, long max, LongConsumer onOk, Runnable onCancel) {
        askNumber(staff, title, title, min, max, onOk, onCancel);
    }

    /** Come sopra, ma barText e' il testo scritto nella barra grigia in alto (es. "SETTA STANDARD 1/20"). */
    public void askNumber(Player staff, String title, String barText, long min, long max, LongConsumer onOk, Runnable onCancel) {
        if (plugin.getCmdPopups().numberFromSession(staff, barText, min, max, onOk)) {
            return;
        }
        AnvilSession s = new AnvilSession();
        s.title = title == null ? "numero" : title;
        s.barText = barText == null ? s.title : barText;
        s.min = min;
        s.max = max;
        s.onOk = onOk;
        s.onCancel = onCancel == null ? () -> { } : onCancel;
        takeNote(s);
        AnvilView view = MenuType.ANVIL.builder().title(anvilTitle(s.barText)).build(staff);
        s.view = view;
        String range = rangeText(min, max);
        view.setItem(0, anvilCancelItem(s));
        view.setItem(1, anvilSheet(s, List.of("&7numero: &f" + range)));
        UUID id = staff.getUniqueId();
        anvils.put(id, s);
        switching.add(id);
        try {
            staff.openInventory(view);
        } finally {
            switching.remove(id);
        }
    }

    /**
     * Anvil di testo libero (50 caratteri nella casella, fino a 256 via chat): stessa grafica di askNumber, nella casella c'e' "initial".
     * Il testo vuoto e' accettato (onOk(""))); la X chiama onCancel.
     */
    public void askText(Player staff, String title, String barText, String initial, Consumer<String> onOk, Runnable onCancel) {
        askText(staff, title, barText, initial, onOk, onCancel, null);
    }

    /**
     * Come sopra; onFull (se non null) viene chiamato al tick dopo quando il testo scritto arriva al limite dell'incudine
     * (50 caratteri) ed e' diverso da quello iniziale: l'incudine si considera chiusa (niente onCancel) e il chiamante
     * decide cosa fare (es. TaskGui: conferma "continuare in chat?").
     */
    public void askText(Player staff, String title, String barText, String initial, Consumer<String> onOk, Runnable onCancel,
                        Consumer<String> onFull) {
        AnvilSession s = new AnvilSession();
        s.customFull = onFull;
        // per default (onFull null) anche questa incudine propone di continuare in chat quando arriva a 50 caratteri
        s.onFull = onFull != null ? onFull : full -> {
            fullToChat(staff, s, full);
        };
        s.text = true;
        s.title = title == null ? "testo" : title;
        s.barText = barText == null ? s.title : barText;
        s.initial = initial == null ? "" : initial;
        s.onText = onOk;
        s.onCancel = onCancel == null ? () -> { } : onCancel;
        takeNote(s);
        AnvilView view = MenuType.ANVIL.builder().title(anvilTitle(s.barText)).build(staff);
        s.view = view;
        // l'oggetto 0 e' la casella di testo (nome = testo iniziale, oppure ANNULLA), l'1 il foglio, il risultato e' INVIA
        view.setItem(0, anvilCancelItem(s));
        view.setItem(1, anvilSheet(s, List.of("&7massimo: &f50 caratteri", "&7oltre 50 caratteri: &fscrivilo in chat")));
        UUID id = staff.getUniqueId();
        anvils.put(id, s);
        switching.add(id);
        try {
            staff.openInventory(view);
        } finally {
            switching.remove(id);
        }
    }

    /**
     * Incudine piena (50 caratteri): popup di conferma con l'incudine come sfondo e il testo scritto nella barra.
     * Conferma = si continua in chat col testo gia' scritto (chatText); annulla = di nuovo l'incudine con quel testo.
     */
    private void fullToChat(Player p, AnvilSession s, String written) {
        // il testo scritto nella barra dell'incudine e' il "titolo" della GUI di sotto: sta nello sfondo, quindi scurito
        confirmOver(p, "L'incudine e' piena! Vuoi continuare a scrivere in chat?", g -> {
            g.at(-15, "&f" + ANVIL_BG, ANVIL_BG_FONT, ANVIL_BG_REAL);
            anvilBgText(g, written, 7);   // cursore reale (immagine a 186): x + 7 rispetto a IMG = -22
            invVariant(g, ANVIL_INV);
        }, () -> {
            chatText(p, s, written);
        }, () -> {
            anvilNote(s.sheetTitle, s.sheetLore, s.sendInfo);
            askText(p, s.title, s.barText, written, s.onText, s.onCancel, s.customFull);
        });
    }

    /**
     * Continua a scrivere in chat (es. testo troppo lungo per l'incudine): chiude la GUI e manda un messaggio cliccabile che
     * rimette written nella barra della chat; il messaggio finito va a onOk, "annulla" a onCancel.
     */
    public void askTextInChat(Player staff, String title, String written, Consumer<String> onOk, Runnable onCancel) {
        AnvilSession s = new AnvilSession();
        s.text = true;
        s.title = title == null ? "testo" : title;
        s.barText = s.title;
        s.initial = written == null ? "" : written;
        s.onText = onOk;
        s.onCancel = onCancel == null ? () -> { } : onCancel;
        chatText(staff, s, s.initial);
    }

    private void chatText(Player p, AnvilSession s, String written) {
        s.done = true;
        p.closeInventory();
        awaiting.put(p.getUniqueId(), s);
        String w = written == null ? "" : written;
        Component msg = plugin.color("&6[testo] &e&nclicca qui per riprendere il testo&7, poi continua a scrivere e premi invio; scrivi &fannulla&7 per uscire.");
        if (!w.isEmpty()) {
            msg = msg.clickEvent(ClickEvent.suggestCommand(w)).hoverEvent(HoverEvent.showText(plugin.color("&7rimette nella chat il testo scritto")));
        }
        p.sendMessage(msg);
    }

    /** Sfondo incudine (anvil_vanilla): nessun glifo inv_full (INV_FULL.md), l'inventario resta come nell'immagine. */
    private static final char ANVIL_INV = INV_NONE;

    /**
     * Testo gia' scritto nella barra in alto dell'incudine di sfondo: si vede la fine se non ci sta. dx = 7 se il cursore e'
     * reale (dentro lo sfondo di un popup, poi scurito), 0 con la convenzione dei ticket (cursore 7 px indietro).
     */
    private void anvilBgText(GuiTitle g, String raw, int dx) {
        StringBuilder sb = new StringBuilder();
        for (char ch : (raw == null ? "" : raw).toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || PUNCT.indexOf(ch) >= 0) ? ch : ' ');
        }
        String text = sb.toString().replaceAll(" +", " ").trim();
        while (tinyAdvance(text) > ANVIL_BG_BAR_MAX && text.length() > 1) {
            text = text.substring(1).trim();
        }
        if (text.isEmpty()) {
            return;
        }
        int st = ANVIL_BG_BAR_CX - Math.max(0, tinyAdvance(text) - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            g.at(st + off + 1 + IMG + dx, GuiTitle.shadowCode(plugin) + tinyLetters(w, BAR_SH), ANVIL_BG_FONT, wa);
            g.at(st + off + IMG + dx, "&f" + tinyLetters(w, BAR), ANVIL_BG_FONT, wa);
            off += wa + 4;
        }
    }

    /** Slot dei bottoni del pannello conferma (glifo popup_confirm U+E207: riga 3). */
    static final int[] CONFIRM_YES = {28, 29, 30};
    static final int[] CONFIRM_NO = {32, 33, 34};

    /**
     * Conferma generica: lo sfondo e' quello della GUI da cui parte il comando, scurito. Se il popup comandi
     * di questo servizio e' aperto si vede quello (profilo + popup), altrimenti il profilo principale.
     * Le GUI di altre classi (miniere, potenziamenti, ricompense, cronologia) devono usare confirmOver.
     */
    public void confirm(Player staff, String text, Runnable onYes, Runnable onNo) {
        confirm(staff, text, null, onYes, onNo);
    }

    /**
     * Come sopra, ma se il popup comandi NON e' aperto (es. conferma dopo un'incudine) lo sfondo e' fallback (a colori
     * pieni, advance reale 186: lo scurisce confirmOver) invece del profilo principale; fallback null = profilo principale.
     */
    public void confirm(Player staff, String text, Consumer<GuiTitle> fallback, Runnable onYes, Runnable onNo) {
        if (plugin.getCmdPopups().confirmFromSession(staff, text, onYes)) {
            return;
        }
        String cur = "";
        Consumer<GuiTitle> bg0 = null;
        boolean cmds = false;
        String lab = "";
        int pg0 = 0;
        int pgs0 = 1;
        if (staff.getOpenInventory().getTopInventory().getHolder() instanceof Holder h0
                && "cmds".equals(h0.kind) && h0.image != null) {
            cur = h0.image;
            bg0 = h0.background;
            cmds = true;
            lab = h0.label;
            pg0 = h0.page;
            pgs0 = h0.pages;
        }
        final String img = cur;
        final boolean overCmds = cmds;
        final Consumer<GuiTitle> bg = bg0;
        final String cmdLabel = lab;
        final int cmdPage = pg0;
        final int cmdPages = pgs0;
        confirmOver(staff, text, c -> {
            // advance reale (186) per tutte le immagini: il cursore lo sistema confirmOver.
            // Il titolo della GUI di sotto lo disegna lo sfondo (bg / fallback, con topTitleDim); il popup comandi non ne ha.
            if (overCmds && bg != null) {
                bg.accept(c);
            } else if (!overCmds && fallback != null) {
                fallback.accept(c);
            } else {
                c.at(-15, "&f" + IMG_MAIN, FONT_UP, 186);   // lo scurisce confirmOver (una volta sola: prima era scurito due volte)
            }
            if (overCmds && !img.isEmpty()) {
                c.at(-15, "&f" + img, fontFor(img), realAdvance(img));
                // tutto il popup comandi di sotto (R-BG): barra descrittiva, numero pagina e, se il popup a pagina intera copre
                // la barra in alto, il titolo. Col cursore 7 px indietro come in showCommands, poi di nuovo reale.
                c.atComponent(c.cursor(), Component.empty(), -7);
                tinyBar(c, cmdLabel, realAdvance(img) == 169);
                navText(c, cmdPage + 1, cmdPages);
                Consumer<GuiTitle> t = TITLE.get(c);
                if (realAdvance(img) == 186 && t != null) {
                    t.accept(c);
                }
                c.atComponent(c.cursor(), Component.empty(), 7);
            }
        }, onYes, onNo);
    }

    /**
     * Conferma sopra la GUI del chiamante. drawDimmedBackground disegna nel GuiTitle ricevuto lo sfondo della
     * propria GUI (immagini a immagine intera con x=-15 e advance REALE 186, piu' il suo titolo con topTitleDim): lo
     * scurisce questo metodo (x0.6), ridisegna l'inventario a colori pieni e sopra il pannello di conferma (font minecraft:mines).
     * Il titolo in alto NON e' "conferma": lo sfondo deve contenere il titolo della propria GUI (topTitleDim), che resta scurito.
     * Il chiamante riceve onYes/onNo nel tick dopo il click; le slot del pannello sono 28-30 e 32-34.
     */
    public void confirmOver(Player staff, String text, Consumer<GuiTitle> drawDimmedBackground,
                            Runnable onYes, Runnable onNo) {
        confirmOver(staff, text, drawDimmedBackground, onYes, onNo, null);
    }

    /**
     * Come sopra, ma top (se non null) disegna a colori pieni sopra il pannello (cursore gia' spostato di 7 px come per topTitle).
     * NON usarlo per il titolo della barra in alto: quello va nello sfondo (scurito), vedi fullToChat.
     */
    public void confirmOver(Player staff, String text, Consumer<GuiTitle> drawDimmedBackground,
                            Runnable onYes, Runnable onNo, Consumer<GuiTitle> top) {
        confirmOver(staff, text, drawDimmedBackground, onYes, onNo, top, null, null);
    }

    /**
     * Conferma con i testi dei pulsanti scelti (es. DISINCARICA / CONTINUA): pannello con i pulsanti senza scritta (U+E209)
     * e le etichette scritte col font. yesLabel/noLabel null = pulsanti CONFERMA/ANNULLA disegnati (U+E208).
     * In tutti i casi text e' la DESCRIZIONE scritta nel pannello (1-3 righe, testo piccolo, solo lettere e numeri:
     * la punteggiatura non c'e' nel font tiny) e anche nella lore del pulsante verde.
     */
    public void confirmOver(Player staff, String text, Consumer<GuiTitle> drawDimmedBackground,
                            Runnable onYes, Runnable onNo, Consumer<GuiTitle> top, String yesLabel, String noLabel) {
        boolean labels = yesLabel != null || noLabel != null;
        Holder h = new Holder();
        h.kind = "confirm";
        h.image = IMG_EMPTY;
        GuiTitle g = new GuiTitle(plugin);
        if (drawDimmedBackground != null) {
            // sfondo scurito (con il titolo della GUI di sotto, scurito) + inventario a colori pieni
            drawDimmed(plugin, g, drawDimmedBackground);
        }
        g.at(-15, "&f" + (labels ? CONFIRM_BUTTONS : CONFIRM_EMPTY), MinesGui.F_MINES, 186);
        g.atComponent(g.cursor(), Component.empty(), -7);   // cursore 7 px indietro (convenzione dei ticket)
        // ordine: prima pulsanti e titolo, la DESCRIZIONE PER ULTIMA. Ogni pezzo si posiziona rispetto al cursore che
        // GuiTitle crede: se un glifo del testo avesse a schermo una larghezza diversa da quella dichiarata (es. font del
        // pack vecchio o sbagliato) l'errore sposterebbe tutto quello che viene dopo; cosi' resta confinato alla descrizione.
        if (labels) {
            drawLabel(plugin, g, yesLabel == null ? "conferma" : yesLabel, CONFIRM_YES_CX);
            drawLabel(plugin, g, noLabel == null ? "annulla" : noLabel, CONFIRM_NO_CX);
        }
        // niente titolo "conferma": in alto resta (scurito, dentro lo sfondo) quello della GUI di sotto
        if (top != null) {
            top.accept(g);
        }
        drawDescription(plugin, g, text);
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());
        List<String> yes = new ArrayList<>();
        yes.add("&7" + (text == null ? "" : text));
        yes.add("");
        yes.add("&eclicca per confermare");
        List<String> no = List.of("&eclicca per annullare");
        Runnable doYes = () -> {
            if (h.fired) {
                return;   // doppio click: una sola scelta
            }
            h.fired = true;
            h.chosen = true;
            laterSafe(staff, h, onYes);
        };
        Runnable doNo = () -> {
            if (h.fired) {
                return;   // doppio click: una sola scelta
            }
            h.fired = true;
            h.chosen = true;
            laterSafe(staff, h, onNo);
        };
        String yesName = "&a" + (yesLabel == null ? "conferma" : yesLabel.toLowerCase(java.util.Locale.ROOT));
        String noName = "&c" + (noLabel == null ? "annulla" : noLabel.toLowerCase(java.util.Locale.ROOT));
        for (int s : CONFIRM_YES) {
            put(h, s, pane(yesName, yes), doYes);
        }
        for (int s : CONFIRM_NO) {
            put(h, s, pane(noName, noLabel == null ? no : List.of("&eclicca per " + noLabel.toLowerCase(java.util.Locale.ROOT))), doNo);
        }
        open(staff, h);
    }

    /**
     * Popup di conferma senza scritta fissa (POPUP_GLYPHS.md di Sara, font minecraft:mines): U+E208 = pannello vuoto con
     * CONFERMA / ANNULLA, U+E209 = pannello vuoto con i pulsanti senza scritta. Area descrizione x28..161 (centro 94.5),
     * righe alte 5 px: 1 riga a y69, 2 righe a y66/y74, 3 righe a y62/y70/y78; testi dei pulsanti a y91 (font tiny_y91), centri x62 e x127.
     * Ogni quota ha il suo font tiny_y<y> nel pack (= tiny3 spostato: set F500 testo, F600 ombra).
     */
    static final char CONFIRM_EMPTY = '\uE208';
    private static final char CONFIRM_BUTTONS = '\uE209';
    private static final int DESC_CX = 94;
    private static final int DESC_MAX = 122;   // area x28..161 (134 px): 6 px di margine per lato
    private static final int[][] DESC_ROWS = {{69}, {66, 74}, {62, 70, 78}};
    static final int CONFIRM_YES_CX = 62;
    static final int CONFIRM_NO_CX = 127;
    private static final int LABEL_MAX = 52;

    /**
     * Descrizione nel pannello di conferma U+E208/E209: parole a capo su max 3 righe da DESC_MAX px, maiuscolo, centrata.
     * Da chiamare dopo il pannello (cursore gia' spostato di 7 px, come topTitle). Usata anche da MinesGui.
     */
    static void drawDescription(BlockMania plugin, GuiTitle g, String raw) {
        String plain = java.text.Normalizer.normalize(raw == null ? "" : raw, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");   // e' / piu' -> e / piu (lettere accentate non ci sono nel font tiny)
        String clean = tinySafePunct(plain);   // come scritto (maiuscole/minuscole e punteggiatura)
        if (clean.isEmpty()) {
            return;
        }
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : clean.split(" ")) {
            String next = cur.length() == 0 ? w : cur + " " + w;
            if (cur.length() > 0 && tinyAdvance(next) > DESC_MAX) {
                lines.add(cur.toString());
                cur.setLength(0);
                cur.append(w);
            } else {
                cur.setLength(0);
                cur.append(next);
            }
        }
        if (cur.length() > 0) {
            lines.add(cur.toString());
        }
        if (lines.size() > 3) {
            List<String> cut = new ArrayList<>(lines.subList(0, 3));
            String last = cut.get(2);
            while (tinyAdvance(last) > DESC_MAX - 12 && last.length() > 1) {
                last = last.substring(0, last.length() - 1).trim();
            }
            cut.set(2, last + "...");
            lines = cut;
        }
        int[] ys = DESC_ROWS[lines.size() - 1];
        for (int i = 0; i < lines.size(); i++) {
            centered(plugin, g, lines.get(i), DESC_CX, DESC_MAX, "minecraft:tiny_y" + ys[i], true);
        }
    }

    /** Testo di un pulsante (pannello U+E209), centrato sul pulsante. */
    static void drawLabel(BlockMania plugin, GuiTitle g, String raw, int cx) {
        centered(plugin, g, tinySafePunct(raw).toUpperCase(java.util.Locale.ROOT).trim(), cx, LABEL_MAX, "minecraft:tiny_y91");   // 1 px sopra tiny_y92
    }

    /** ONDATA 5: testo di un pulsante con font tiny_y<N> a scelta (es. popup andamento tiny_y132) e larghezza max (advance, 52 = 51 px visibili). */
    static void drawLabel(BlockMania plugin, GuiTitle g, String raw, int cx, int max, String font) {
        centered(plugin, g, tinySafePunct(raw).toUpperCase(java.util.Locale.ROOT).trim(), cx, max, font);
    }

    /** Una riga di testo piccolo centrata su cx (pixel immagine), ombra 1 px a destra come topTitle. */
    private static void centered(BlockMania plugin, GuiTitle g, String text, int cx, int max, String font) {
        centered(plugin, g, text, cx, max, font, false);
    }

    /** desc = descrizione del popup: grigio scuro #535353 senza ombra, come la scritta disegnata di prima. */
    private static void centered(BlockMania plugin, GuiTitle g, String text, int cx, int max, String font, boolean desc) {
        String t = text;
        while (tinyAdvance(t) > max && t.length() > 1) {
            t = t.substring(0, t.length() - 1).trim();
        }
        if (t.isEmpty()) {
            return;
        }
        int st = cx - Math.max(0, tinyAdvance(t) - 1) / 2;
        int off = 0;
        for (String w : t.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            if (desc) {
                g.at(st + off + IMG, "&#535353" + tinyLetters(w, BAR), font, wa);
            } else {
                g.at(st + off + 1 + IMG, GuiTitle.shadowCode(plugin) + tinyLetters(w, BAR_SH), font, wa);
                g.at(st + off + IMG, "&f" + tinyLetters(w, BAR), font, wa);
            }
            off += wa + 4;
        }
    }

    // ------------------------------------------------------------------
    //  Popup di SCELTA in stile conferma (ONDATA 3 punto 11)
    // ------------------------------------------------------------------

    /** Una scelta del popup: id restituito, testo del pulsante (max 2 parole), descrizione per la lore, qOnly = solo Q (eliminazione). */
    public record Choice(String id, String label, String lore, boolean qOnly, String color) {
        public Choice(String id, String label, String lore, boolean qOnly) {
            this(id, label, lore, qOnly, "&f");
        }

        public Choice(String id, String label, String lore) {
            this(id, label, lore, false, "&f");
        }
    }

    /**
     * Pannello a 3 pulsanti (Sara, POPUP3.md, U+E20A): ANNULLA (rosso, sinistra) | prima scelta (grigio) | seconda scelta (verde).
     * Stesso schema di TaskGui.customPopup: sfondo scurito della GUI di sotto (che scrive il suo titolo), niente titolo proprio.
     */
    private static final String CHOICE3_IMAGE = "\ue20a";
    private static final int[] CH3_NO = {27, 28, 29};
    private static final int[] CH3_MID = {30, 31, 32};
    private static final int[] CH3_YES = {33, 34, 35};
    private static final int CH3_NO_CX = 36;
    private static final int CH3_MID_CX = 94;
    private static final int CH3_YES_CX = 153;
    private static final int CH3_SIDE_MAX = 39;
    private static final int CH3_MID_MAX = 50;

    /**
     * Pannelli di scelta con riquadri-icona di Davide4 (ONDATA 3, docs/ONDATA3_davide.md sezione (c)): font up_popup, "solo pannello"
     * come userprofile-19 (avanzamento reale 169, dichiarato 162), X + barra descrittiva + "i" + barra frecce "1/1". L'icona e' nel PNG:
     * gli slot sotto ai riquadri portano un item invisibile (GLASS_PANE con modello 999) con nome e lore. Slot = riga 2 (y69) della
     * griglia: slot = 19 + colonna di Davide (colonna 0 = x33), un solo slot al centro di ogni riquadro.
     */
    public enum Panel {
        /** RESETTA: RESET PLAYER, RESET SANZIONI (colonne 2 e 4). */
        RESET('\ue200', 21, 23),
        /** CRONOLOGIA: MOVIMENTI, SANZIONI, ACQUISTI (colonne 1, 3, 5). */
        HISTORY('\ue201', 20, 22, 24),
        /** AGGIUNGI VIP: VIP A TEMPO, VIP PERMANENTE (colonne 2 e 4). */
        VIP_ADD('\ue202', 21, 23),
        /** MODIFICA VIP: + GIORNI, - GIORNI, RIMUOVI VIP (colonne 1, 3, 5). */
        VIP_MOD('\ue203', 20, 22, 24),
        /** RANK SPECIALI: YOUTUBER, STREAMER, BOOSTER, PARTNER (colonne 0, 2, 4, 6). */
        RANK('\ue204', 19, 21, 23, 25);

        private final char ch;
        private final int[] slots;

        Panel(char ch, int... slots) {
            this.ch = ch;
            this.slots = slots;
        }

        public int cells() {
            return slots.length;
        }
    }

    private static final String PANEL_FONT = "minecraft:up_popup";
    private static final int PANEL_REAL = 169;

    /**
     * Popup di scelta in stile conferma. Con 2 scelte usa il pannello E20A (ANNULLA | scelta 1 | scelta 2), nessun item vanilla.
     * onPick riceve l'id della scelta al tick dopo il click; onCancel al click su ANNULLA. ESC / chiusura inventario: il popup
     * si riapre (si chiude solo con i pulsanti). Doppio click: una sola scelta. Le scelte qOnly rispondono solo a Q.
     * Con piu' di 2 scelte ricade ancora su openCommands (ids = id delle scelte): le GUI del profilo usano ora la versione con Panel.
     */
    public void choose(Player staff, String text, List<Choice> choices, Consumer<GuiTitle> background,
                       Consumer<String> onPick, Runnable onCancel) {
        if (choices.size() != 2) {
            // DA COLLEGARE: pannello a 3-4 icone di Davide
            List<String> ids = new ArrayList<>();
            for (Choice c : choices) {
                ids.add(c.id());
            }
            openCommands(staff, text, ids, onPick, onCancel, false, null, background);
            return;
        }
        Holder h = new Holder();
        h.kind = "choice";
        h.image = IMG_EMPTY;
        GuiTitle g = new GuiTitle(plugin);
        if (background != null) {
            drawDimmed(plugin, g, background);
        }
        g.at(-15, "&f" + CHOICE3_IMAGE, MinesGui.F_MINES, 186);
        g.atComponent(g.cursor(), Component.empty(), -7);   // cursore 7 px indietro (convenzione IMG = -22), come confirmOver
        drawLabel(plugin, g, "annulla", CH3_NO_CX, CH3_SIDE_MAX);
        drawLabel(plugin, g, choices.get(0).label(), CH3_MID_CX, CH3_MID_MAX);
        drawLabel(plugin, g, choices.get(1).label(), CH3_YES_CX, CH3_SIDE_MAX);
        drawDescription(plugin, g, text);   // per ultima
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());
        Runnable doNo = () -> {
            if (h.fired) {
                return;
            }
            h.fired = true;
            h.chosen = true;
            laterSafe(staff, h, onCancel);
        };
        for (int s : CH3_NO) {
            put(h, s, pane("&cannulla", List.of("&eclicca per annullare")), doNo);
        }
        int[][] slots = {CH3_MID, CH3_YES};
        for (int i = 0; i < 2; i++) {
            Choice c = choices.get(i);
            String hint = c.qOnly() ? "&eclicca per " + c.label().toLowerCase(java.util.Locale.ROOT) : "&eclicca per scegliere";
            List<String> lore = new ArrayList<>();
            if (c.lore() != null && !c.lore().isBlank()) {
                lore.add("&7" + c.lore());
                lore.add("");
            }
            lore.add(hint);
            Runnable pick = () -> {
                if (h.fired) {
                    return;
                }
                h.fired = true;
                h.chosen = true;
                laterSafe(staff, h, () -> onPick.accept(c.id()));
            };
            for (int s : slots[i]) {
                put(h, s, pane((i == 0 ? "&f" : "&a") + c.label().toLowerCase(java.util.Locale.ROOT), lore), pick);
            }
        }
        open(staff, h);
    }

    /**
     * Popup di scelta con i pannelli-icona di Davide4 (Panel). bar = testo breve nella barra descrittiva (sempre presente, max ~10 caratteri).
     * choices.size() deve essere uguale a panel.cells(). Click = onPick(id); Q = onQ(id) se non null (le scelte qOnly rispondono solo a Q
     * e li' onQ e' obbligatorio: se e' null per una scelta qOnly, la scelta va a onPick). X = onCancel. ESC = il popup si riapre.
     * Doppio click: una sola scelta. Nessun item vanilla: gli item sono GLASS_PANE invisibili, l'icona e' nel PNG.
     */
    public void choose(Player staff, Panel panel, String bar, List<Choice> choices, Consumer<GuiTitle> background,
                       Consumer<String> onPick, Consumer<String> onQ, Runnable onCancel) {
        Holder h = new Holder();
        h.kind = "choice";
        h.image = IMG_EMPTY;
        h.background = background;
        GuiTitle g = new GuiTitle(plugin);
        if (background != null) {
            drawDimmed(plugin, g, background);
        }
        g.at(-15, "&f" + panel.ch, PANEL_FONT, PANEL_REAL - 7);   // dichiarato = reale - 7 (convenzione IMG = -22, come showCommands)
        tinyBar(g, bar == null ? "" : bar, true);
        navText(g, 1, 1);
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());
        Runnable doCancel = () -> {
            if (h.fired) {
                return;
            }
            h.fired = true;
            h.chosen = true;
            laterSafe(staff, h, onCancel);
        };
        for (int s : SLOTS_X) {
            put(h, s, pane("&cindietro", List.of()), doCancel);
        }
        for (int s : SLOTS_BLUE) {
            put(h, s, pane("&einformazioni", List.of("&7" + (bar == null ? "" : bar.toLowerCase(java.util.Locale.ROOT)))), null);
            h.stay.add(s);
        }
        for (int i = 0; i < choices.size() && i < panel.slots.length; i++) {
            Choice c = choices.get(i);
            int slot = panel.slots[i];
            boolean qMode = c.qOnly() && onQ != null;
            List<String> lore = new ArrayList<>();
            if (c.lore() != null && !c.lore().isBlank()) {
                for (String line : c.lore().split("\n")) {
                    lore.add("&7" + line);
                }
                lore.add("");
            }
            lore.add(qMode ? "&eclicca per " + c.label().toLowerCase(java.util.Locale.ROOT) : "&eclicca per scegliere");
            if (onQ != null && !c.qOnly()) {
                lore.add("&eQ per l'azione alternativa");
            }
            put(h, slot, pane((c.color() == null ? "&f" : c.color()) + c.label().toLowerCase(java.util.Locale.ROOT), lore), null);
            Runnable pick = () -> {
                if (h.fired) {
                    return;
                }
                h.fired = true;
                h.chosen = true;
                laterSafe(staff, h, () -> onPick.accept(c.id()));
            };
            Runnable pickQ = () -> {
                if (h.fired) {
                    return;
                }
                h.fired = true;
                h.chosen = true;
                laterSafe(staff, h, () -> onQ.accept(c.id()));
            };
            if (qMode) {
                h.actions.put(slot, pickQ);   // l'azione "da Q" ora e' un click normale (poi c'e' la conferma)
            } else {
                h.actions.put(slot, pick);
                if (onQ != null) {
                    h.qActions.put(slot, pickQ);
                }
            }
        }
        open(staff, h);
    }

    private static void drawLabel(BlockMania plugin, GuiTitle g, String raw, int cx, int max) {
        centered(plugin, g, tinySafePunct(raw).toUpperCase(java.util.Locale.ROOT).trim(), cx, max, "minecraft:tiny_y91");
    }

    // ------------------------------------------------------------------
    //  Popup comandi
    // ------------------------------------------------------------------

    private static String[] actionInfo(String cmd) {
        // {nome, descrizione}
        return switch (cmd) {
            case "give" -> new String[]{"&aaggiungi", "aggiunge una quantità"};
            case "add" -> new String[]{"&aaggiungi", "aggiunge"};
            case "remove" -> new String[]{"&ctogli", "toglie"};
            case "reduce" -> new String[]{"&6riduci", "riduce la durata"};
            case "set" -> new String[]{"&eimposta", "imposta un valore"};
            case "full" -> new String[]{"&bmassimo", "porta al massimo"};
            case "reset" -> new String[]{"&4azzera", "azzera tutto"};
            case "setuses" -> new String[]{"&dcolpi potenziati", "colpi per ogni potenziato"};
            // profilo utente: popup dei sei bottoni (resetta / cronologia / vip / rank speciali)
            case "reset_player" -> new String[]{"&bplayer", "azzera tutto tranne le sanzioni"};
            case "reset_sanc" -> new String[]{"&esanzioni", "azzera mute, ban, warn e cronologia"};
            case "hist_moves" -> new String[]{"&9movimenti", "miniere, negozi, ticket..."};
            case "hist_sanc" -> new String[]{"&6sanzioni", "warn, mute e ban"};
            case "hist_buys" -> new String[]{"&dacquisti", "acquisti del player"};
            case "vip_change" -> new String[]{"&6cambia", "cambia il grado o la durata"};
            case "vip_remove" -> new String[]{"&ctogli", "toglie il grado VIP"};
            case "rank_add" -> new String[]{"&aaggiungi", "aggiunge un rank speciale"};
            case "rank_change" -> new String[]{"&6cambia", "cambia un rank speciale"};
            case "rank_remove" -> new String[]{"&ctogli", "toglie un rank speciale"};
            case "youtuber" -> new String[]{"&cYOUTUBER", "rank speciale"};
            case "streamer" -> new String[]{"&5STREAMER", "rank speciale"};
            case "booster" -> new String[]{"&dBOOSTER", "rank speciale"};
            case "partner" -> new String[]{"&bPARTNER", "rank speciale"};
            case "vip" -> new String[]{"&6VIP", "grado VIP"};
            default -> new String[]{"&f" + cmd, ""};
        };
    }

    /** {nome, descrizione, riga finale "clicca per ..."}: testi specifici per il popup stamina, altrimenti quelli generici. */
    private static String[] actionInfo(String cmd, String label) {
        if (label != null && label.toLowerCase(java.util.Locale.ROOT).startsWith("stamina")) {
            switch (cmd) {
                case "set" -> {
                    return new String[]{"&eimposta", "imposta in percentuale", "&eclicca per impostare"};
                }
                case "full" -> {
                    return new String[]{"&bpiena", "riempie", "&eclicca per riempire"};
                }
                case "infinite" -> {
                    return new String[]{"&dinfinita", "non finisce mai", "&eclicca per renderla infinita"};
                }
                case "reset" -> {
                    return new String[]{"&4svuota", "svuota", "&eclicca per svuotare"};   // azzera: click, poi la conferma
                }
                default -> { }
            }
        }
        if (label != null && (label.toLowerCase(java.util.Locale.ROOT).startsWith("modifica")
                || label.toLowerCase(java.util.Locale.ROOT).startsWith("tipo regola"))) {
            if (label.toLowerCase(java.util.Locale.ROOT).contains("staff")) {
                // regole staff: stessi tasti (ban/warn/mute) ma con il significato per lo staff
                switch (cmd) {
                    case "ban" -> {
                        return new String[]{"&cdepex", "toglie il grado per sempre", "&eclicca per scegliere"};
                    }
                    case "warn" -> {
                        return new String[]{"&ewarn", "dà un warn staff", "&eclicca per scegliere"};
                    }
                    case "mute" -> {
                        return new String[]{"&6sospensione", "sospende per un tempo", "&eclicca per scegliere"};
                    }
                    default -> { }
                }
            }
            switch (cmd) {
                case "code" -> {
                    return new String[]{"&bcodice", "cambia il codice", "&eclicca per cambiare"};
                }
                case "title" -> {
                    return new String[]{"&etitolo", "cambia il titolo", "&eclicca per cambiare"};
                }
                case "text" -> {
                    return new String[]{"&fdescrizione", "cambia la descrizione", "&eclicca per cambiare"};
                }
                case "type" -> {
                    return new String[]{"&csanzione", "cambia tipo e tempo", "&eclicca per cambiare"};
                }
                case "ban" -> {
                    return new String[]{"&cban", "sanzione: ban", "&eclicca per scegliere"};
                }
                case "warn" -> {
                    return new String[]{"&ewarn", "sanzione: warn", "&eclicca per scegliere"};
                }
                case "mute" -> {
                    return new String[]{"&6mute", "sanzione: mute", "&eclicca per scegliere"};
                }
                case "regolamento" -> {
                    return new String[]{"&bregolamento", "nessuna sanzione", "&eclicca per scegliere"};
                }
                default -> { }
            }
        }
        String[] base = actionInfo(cmd);
        // azzera conta come eliminazione: solo Q (poi la conferma)
        return new String[]{base[0], base[1], cmd.startsWith("reset") ? "&eclicca per azzerare" : cmd.endsWith("_remove") ? "&eclicca per togliere" : "&eclicca per scegliere"};
    }

    private static Material fallbackMaterial(String cmd) {
        return switch (cmd) {
            case "infinite" -> Material.NETHER_STAR;
            case "give", "add" -> Material.EMERALD;
            case "remove" -> Material.REDSTONE;
            case "reduce" -> Material.CLOCK;
            case "set" -> Material.COMPARATOR;
            case "full" -> Material.GLASS_BOTTLE;
            case "reset" -> Material.TNT;
            case "setuses" -> Material.BLAZE_ROD;
            case "reset_player", "reset_sanc" -> Material.TNT;
            case "hist_moves", "hist_sanc", "hist_buys" -> Material.BOOK;
            case "vip_change", "rank_change" -> Material.COMPARATOR;
            case "vip_remove", "rank_remove" -> Material.REDSTONE;
            case "rank_add" -> Material.EMERALD;
            default -> Material.PAPER;
        };
    }

    /** Immagine di sfondo per la finestra di 3 comandi, o null se non disegnata nel pack. */
    private static String imageFor(List<String> trio, String label) {
        if (trio.size() != 3) {
            return null;
        }
        String k = String.join(",", trio);
        return switch (k) {
            case "give,remove,set" -> IMG_GIVE_REMOVE_SET;
            case "remove,set,full" -> IMG_REMOVE_SET_FULL;
            case "remove,set,reset" -> IMG_REMOVE_SET_RESET;
            case "set,full,reset" -> IMG_SET_FULL_RESET;
            case "add,remove,reduce" -> sanction(label, IMG_BAN_A, IMG_MUTE_A);
            case "remove,reduce,reset" -> sanction(label, IMG_BAN_B, IMG_MUTE_B);
            case "add,remove,reset" -> IMG_WARN;
            case "set,full,setuses" -> IMG_SET_FULL_USES;
            case "full,setuses,reset" -> IMG_FULL_USES_RESET;
            case "code,title,text" -> "";    // userprofile-19: codice, titolo, descrizione (modifica regola)
            case "title,text,type" -> "";    // userprofile-20: titolo, descrizione, sanzione (modifica regola)
            case "set,full,infinite" -> IMG_SET_FULL_INF;
            case "full,infinite,reset" -> IMG_FULL_INF_RESET;
            case "ban,warn,mute" -> "\uE114";          // tipo sanzione: ban, warn, mute (Sara crea l'immagine, font userprofile)
            case "warn,mute,regolamento" -> "\uE115";  // tipo sanzione: warn, mute, regolamento (Sara crea l'immagine)
            default -> null;
        };
    }

    /** Sfondo ban o mute in base all'etichetta del popup (contiene "mute" per i mute, altrimenti ban). */
    private static String sanction(String label, String ban, String mute) {
        return label != null && label.toLowerCase(java.util.Locale.ROOT).startsWith("mute") ? mute : ban;
    }

    private void showCommands(Player p, String label, List<String> cmds, int page, Consumer<String> onPick, Runnable onBack,
                              boolean historyButton, Runnable onHistory, Consumer<GuiTitle> background, Map<String, String[]> infoMap) {
        int pages = Math.max(1, cmds.size() - 2);
        page = Math.max(0, Math.min(pages - 1, page));
        List<String> trio = cmds.subList(page, Math.min(cmds.size(), page + 3));
        String img = infoMap != null ? null : imageFor(trio, label);   // le liste di voci (regole) non hanno immagini fisse
        boolean drawn = img != null;
        if (!drawn) {
            img = IMG_EMPTY;
        }
        Holder h = new Holder();
        h.kind = "cmds";
        h.image = img;
        h.background = background;
        h.label = label == null ? "" : label;
        h.page = page;
        h.pages = pages;
        GuiTitle g = new GuiTitle(plugin);
        if (background != null) {
            drawDimmed(plugin, g, background);   // con il titolo della GUI di sotto (scurito) e l'inventario a colori pieni
        } else {
            // vecchio sfondo senza titolo: i chiamanti devono passare lo sfondo della loro GUI (con topTitleDim)
            g.at(-15, DIM + IMG_MAIN, FONT_UP, 186);
            drawInventoryFull(plugin, g, INV_DEFAULT);
        }
        g.at(-15, "&f" + img, fontFor(img), declaredAdvance(img));
        tinyBar(g, label == null ? "" : label, realAdvance(img) == 169);
        navText(g, page + 1, pages);
        // niente topTitle(label): nella barra in alto resta il titolo della GUI di sotto, scurito. Le immagini a pagina intera
        // (userprofile-2..18) hanno la barra in alto opaca: il titolo scurito si riscrive sopra, per ultimo.
        if (realAdvance(img) == 186) {
            redrawTitleDim(plugin, g);
        }
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());

        final int pg = page;
        Runnable back = () -> later(onBack);
        for (int s : SLOTS_X) {
            put(h, s, pane("&cindietro", List.of()), back);
        }
        if (historyButton) {
            for (int s : SLOTS_BLUE) {
                put(h, s, pane("&9cronologia", List.of("&eclicca per aprire")), () -> later(onHistory));
            }
        } else {
            for (int s : SLOTS_BLUE) {
                // solo dati nella lore, niente messaggi in chat (R-CHAT)
                put(h, s, pane("&einformazioni", List.of("&7comandi: &f" + cmds.size(), "&7pagina: &f" + (page + 1) + "/" + pages)), null);
                h.stay.add(s);
            }
        }
        if (pages > 1) {
            put(h, SLOT_PREV, pane("&7pagina precedente", List.of()),
                    () -> showCommands(p, label, cmds, pg - 1, onPick, onBack, historyButton, onHistory, background, infoMap));
            put(h, SLOT_NEXT, pane("&7pagina successiva", List.of()),
                    () -> showCommands(p, label, cmds, pg + 1, onPick, onBack, historyButton, onHistory, background, infoMap));
        }
        for (int i = 0; i < trio.size() && i < 3; i++) {
            String cmd = trio.get(i);
            String[] info = infoMap != null && infoMap.containsKey(cmd) ? infoMap.get(cmd) : actionInfo(cmd, label);
            List<String> lore = List.of("&7" + info[1], "", info[2]);
            ItemStack st = drawn ? pane(info[0], lore) : item(infoMap != null ? Material.PAPER : fallbackMaterial(cmd), info[0], lore);
            put(h, SLOTS_ICON[i], st, () -> later(() -> onPick.accept(cmd)));
        }
        open(p, h);
    }

    // ------------------------------------------------------------------
    //  Testi piccoli (copiati da Tickets)
    // ------------------------------------------------------------------

    /**
     * Punteggiatura del font tiny (TINY_PUNCT.md di Sara): stessa regola delle lettere (base del set + codice ASCII),
     * avanzamento = larghezza + 1. C'e' nei font tiny2/tiny3/tiny5/task_anvil/tiny_y*, NON nel set F100 di topTitle
     * (font default): li' si usa ancora tinySafe, che la toglie.
     */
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

    private static String tinyLetters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || PUNCT.indexOf(ch) >= 0) ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    /** Come tinySafe ma tiene la punteggiatura del font tiny (per descrizioni, pulsanti e barre in tiny3/task_anvil). */
    private static String tinySafePunct(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || PUNCT.indexOf(ch) >= 0) ? ch : ' ');
        }
        return sb.toString().replaceAll(" +", " ").trim();
    }

    private static String tinySafe(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            sb.append(ch < 128 && Character.isLetterOrDigit(ch) ? ch : ' ');
        }
        return sb.toString().replaceAll(" +", " ").trim();
    }

    /** wide = pannello userprofile-19..23 (barra allargata), altrimenti barra stretta delle immagini userprofile-2..18. */
    private void tinyBar(GuiTitle g, String raw, boolean wide) {
        String text = tinySafe(raw);
        if (text.isEmpty()) {
            return;
        }
        text = fit(text, wide ? BAR_WIDE_MAX : BAR_MAX);
        int total = tinyAdvance(text);
        int st = (wide ? BAR_WIDE_CX : BAR_CX) - Math.max(0, total - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            g.at(st + off + 1 + IMG, GuiTitle.shadowCode(plugin) + tinyLetters(w, BAR_SH), FONT_TINY3, wa);
            g.at(st + off + IMG, "&f" + tinyLetters(w, BAR), FONT_TINY3, wa);
            off += wa + 4;
        }
    }

    // titolo grande nella barra grigia in alto (sopra il pannello): stessi glifi del codice dei ticket (font default)
    private static final char TOP = '\uf100';
    private static final char TOP_SH = '\uf200';
    private static final int TOP_CX = 94;
    private static final int TOP_MAX = 112;

    /**
     * Scrive il nome della GUI centrato nella barra grigia in alto (colori pieni), nel titolo normale della GUI (cursore 7 px
     * indietro, come IMG = -22). I popup NON lo usano per il proprio nome: il titolo della GUI di sotto va in topTitleDim.
     */
    public static void topTitle(BlockMania plugin, GuiTitle g, String raw) {
        topTitle(plugin, g, raw, 0);
    }

    /**
     * Stesso titolo di topTitle (stesso testo, stessa posizione) ma da scrivere DENTRO lo sfondo di un popup, col cursore reale
     * (immagini a 186): drawDimmed / confirmOver lo scuriscono insieme al resto. Da chiamare una volta sola, nello sfondo della
     * GUI principale (i popup sopra altri popup riusano quello sfondo, quindi il titolo non si ripete).
     */
    public static void topTitleDim(BlockMania plugin, GuiTitle g, String raw) {
        topTitle(plugin, g, raw, 7);
        TITLE.put(g, t -> {
            topTitle(plugin, t, raw, 0);
        });
    }

    private static void topTitle(BlockMania plugin, GuiTitle g, String raw, int dx) {
        String text = tinySafe(raw == null ? "" : raw).toUpperCase(java.util.Locale.ROOT);
        if (text.isEmpty()) {
            return;
        }
        // "PROFILO NICK" troppo lungo: resta il nick, mai tagliato (il punto non c'e' nel set F100: si toglie)
        text = fit(text, TOP_MAX, true).replace(".", "").trim();
        int total = tinyAdvance(text);
        int st = TOP_CX - Math.max(0, total - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            g.at(st + off + 1 + IMG + dx, GuiTitle.shadowCode(plugin) + tinyLetters(w, TOP_SH), "", wa);
            g.at(st + off + IMG + dx, "&f" + tinyLetters(w, TOP), "", wa);
            off += wa + 4;
        }
    }

    /** Nome del giocatore per i titoli (anche offline). */
    public static String nameOf(UUID id) {
        String n = id == null ? null : Bukkit.getOfflinePlayer(id).getName();
        return n == null ? "" : n;
    }

    /** Abbreviazioni fisse (mai parole tagliate a meta'): si usano solo se il testo non sta nella barra. */
    private static final Map<String, String> ABBR = Map.ofEntries(
            Map.entry("POTENZIAMENTI", "POTENZ"), Map.entry("BLOCKSHELL", "SHELL"), Map.entry("BLOCKCOIN", "BCOIN"),
            Map.entry("GUADAGNATI", "GUAD"), Map.entry("SPACCATI", "SPACC"), Map.entry("GIORNALIERA", "GIORN"),
            Map.entry("CRONOLOGIA", "STORICO"), Map.entry("SANZIONE", "SANZ"), Map.entry("DESCRIZIONE", "DESCR"),
            Map.entry("REGOLAMENTO", "REGOL"), Map.entry("STANDARDBALL", "STANDARD"), Map.entry("EXPLOSIONBALL", "EXPLOSION"),
            Map.entry("GHOSTBALL", "GHOST"), Map.entry("DOUBLEBALL", "DOUBLE"));

    /**
     * Fa stare il testo in max px (tinyAdvance: con l'ombra la larghezza visibile e' proprio questa) senza mai tagliare una
     * parola lettera per lettera: toglie "di" e "ball", poi usa le abbreviazioni fisse, poi toglie parole intere (dalla fine,
     * o dall'inizio con keepLast, es. "PROFILO NICK" tiene il nick). Solo se resta una parola sola troppo lunga la abbrevia
     * con il punto finale ("BLOCKSH."), che si legge come abbreviazione.
     */
    private static String fit(String text, int max) {
        return fit(text, max, false);
    }

    private static String fit(String text, int max, boolean keepLast) {
        String t = text == null ? "" : text.trim();
        if (tinyAdvance(t) <= max) {
            return t;
        }
        t = t.replaceAll("(?i)\\bdi\\b", " ").replaceAll(" +", " ").trim();
        if (tinyAdvance(t) > max) {
            t = t.replaceAll("(?i)(\\w)ball\\b", "$1").replaceAll(" +", " ").trim();
        }
        if (tinyAdvance(t) > max) {
            StringBuilder sb = new StringBuilder();
            for (String w : t.split(" ")) {
                String a = ABBR.get(w.toUpperCase(java.util.Locale.ROOT));
                String piece = a == null ? w : w.equals(w.toUpperCase(java.util.Locale.ROOT)) ? a : a.toLowerCase(java.util.Locale.ROOT);
                sb.append(sb.length() == 0 ? "" : " ").append(piece);
            }
            t = sb.toString();
        }
        while (tinyAdvance(t) > max && t.contains(" ")) {
            t = keepLast ? t.substring(t.indexOf(' ') + 1).trim() : t.substring(0, t.lastIndexOf(' ')).trim();
        }
        if (tinyAdvance(t) > max) {
            while (t.length() > 2 && tinyAdvance(t + ".") > max) {
                t = t.substring(0, t.length() - 1);
            }
            t = t + ".";
        }
        return t;
    }

    /** Testo nella barra grigia in alto dell'anvil (font alto tiny4, permette di scrivere sopra il bordo). */
    private void anvilBar(GuiTitle g, int dx, String raw) {
        StringBuilder sb = new StringBuilder();
        for (char ch : (raw == null ? "" : raw).toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || ch == '/') ? ch : ' ');
        }
        String text = fit(sb.toString().replaceAll(" +", " ").trim(), ANVIL_BAR_MAX);
        if (text.isEmpty()) {
            return;
        }
        int total = tinyAdvance(text);
        int st = ANVIL_BAR_CX - Math.max(0, total - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            g.at(st + off + 1 + IMG + dx, GuiTitle.shadowCode(plugin) + tinyLettersSlash(w, BAR_SH), FONT_TINY4, wa);
            g.at(st + off + IMG + dx, "&f" + tinyLettersSlash(w, BAR), FONT_TINY4, wa);
            off += wa + 4;
        }
    }

    private static String tinyLettersSlash(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || ch == '/') ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    private void navText(GuiTitle g, int page, int pages) {
        String plain = page + "/" + pages;
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (NAV2 + o));
            sh.append((char) (NAV2_SH + o));
        }
        int adv = plain.length() * 6;
        int start = NAV_CX - (adv - 1) / 2;
        g.at(start + 1 + IMG, GuiTitle.shadowCode(plugin) + sh, FONT_TINY3, adv);
        g.at(start + IMG, "&f" + n, FONT_TINY3, adv);
    }

    // ------------------------------------------------------------------
    //  Oggetti e utilita'
    // ------------------------------------------------------------------

    private List<Component> lore(List<String> lines) {
        List<Component> out = new ArrayList<>();
        for (String raw : lines) {
            out.add(raw == null || raw.isBlank() ? plugin.color(" ") : plugin.text(raw));
        }
        return out;
    }

    private ItemStack pane(String name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(name));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(lore(lore));
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack item(Material m, String name, List<String> lore) {
        ItemStack stack = new ItemStack(m);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(plugin.text(name));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(lore(lore));
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private void put(Holder h, int slot, ItemStack stack, Runnable action) {
        h.inventory.setItem(slot, stack);
        if (action != null) {
            h.actions.put(slot, action);
        }
    }

    private void open(Player p, Holder h) {
        UUID id = p.getUniqueId();
        switching.add(id);
        try {
            p.openInventory(h.inventory);
        } finally {
            switching.remove(id);
        }
    }

    /**
     * Azione di un pulsante di conferma: gira al tick dopo e, se alla fine il popup e' ancora aperto (callback nulla, che
     * non apre niente, o andata in errore), lo chiude: altrimenti resterebbe a schermo con i pulsanti gia' usati (morti).
     */
    private void laterSafe(Player staff, Holder h, Runnable r) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (r != null) {
                    r.run();
                }
            } finally {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (staff.isOnline() && staff.getOpenInventory().getTopInventory() == h.inventory) {
                        staff.closeInventory();
                    }
                }, 3L);
            }
        });
    }

    private void later(Runnable r) {
        if (r == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> r.run());
    }

    private void err(Player p, String text) {
        GuiMsg.send(plugin, p, "&c" + text);
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
    }

    private static String rangeText(long min, long max) {
        if (max >= Integer.MAX_VALUE) {
            return "da " + min + " in su";
        }
        return "da " + min + " a " + max;
    }

    /** Numero valido dal testo dell'anvil, oppure null. */
    private static Long parse(String raw, long min) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim();
        if (!t.matches(min < 0 ? "-?\\d{1,15}" : "\\d{1,15}")) {
            return null;
        }
        try {
            return Long.parseLong(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    //  Eventi
    // ------------------------------------------------------------------

    @EventHandler
    public void onPrepare(PrepareAnvilEvent event) {
        if (!(event.getView().getPlayer() instanceof Player p)) {
            return;
        }
        AnvilSession s = anvils.get(p.getUniqueId());
        if (s == null || event.getView().getTopInventory() != s.view.getTopInventory()) {
            return;
        }
        AnvilView av = (AnvilView) event.getView();
        if (s.text) {
            String raw = typed(av, s);
            if (s.onFull != null && !s.done && raw.length() >= ANVIL_LIMIT && !raw.equals(s.initial)) {
                // arrivato al limite dell'incudine: lo decide il chiamante (al tick dopo, fuori dall'evento)
                s.done = true;
                final String full = raw;
                final Consumer<String> cb = s.onFull;
                later(() -> cb.accept(full));
                return;
            }
            boolean okText = raw.length() <= 100;
            event.setResult(anvilSend(s, okText, "TESTO TROPPO LUNGO", "&7massimo: &f100 caratteri"));
            av.setRepairCost(0);
            return;
        }
        String txt = av.getRenameText() == null ? "" : av.getRenameText();
        Long v = parse(txt, s.min);
        boolean ok = v != null && v >= s.min && v <= s.max;
        event.setResult(anvilSend(s, ok, "NUMERO NON VALIDO", "&7serve: &f" + rangeText(s.min, s.max)));
        av.setRepairCost(0);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) {
            return;
        }
        AnvilSession s = anvils.get(p.getUniqueId());
        if (s != null && event.getView().getTopInventory() == s.view.getTopInventory()) {
            event.setCancelled(true);
            int raw = event.getRawSlot();
            if (raw == 2) {
                plugin.guiClick(p);
                submitAnvil(p, s);
            } else if (raw == 1) {
                plugin.guiClick(p);
                anvilToChat(p, s);
            } else if (raw == 0) {
                plugin.guiClick(p);
                s.done = true;
                p.closeInventory();
                later(s.onCancel);
            }
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() != h.inventory) {
            return;
        }
        // click sinistro/destro sui bottoni; sui bottoni "azzera" solo Q. Tasti numerici, doppio click, centrale: niente
        org.bukkit.event.inventory.ClickType ct = event.getClick();
        boolean drop = ct == org.bukkit.event.inventory.ClickType.DROP || ct == org.bukkit.event.inventory.ClickType.CONTROL_DROP;
        int slot = event.getRawSlot();
        boolean qAlt = drop && h.qActions.containsKey(slot);
        if (!qAlt && (h.qOnly.contains(slot) ? !drop : !ct.isLeftClick() && !ct.isRightClick())) {
            return;
        }
        Runnable action = qAlt ? h.qActions.get(slot) : h.actions.get(slot);
        if (action == null || h.dead) {
            return;
        }
        plugin.guiClick(p);
        if (!h.stay.contains(slot)) {
            h.chosen = true;   // un pulsante che porta via: da qui la chiusura del popup e' voluta
        }
        h.dead = true;
        action.run();
        // le azioni di pagina riaprono un nuovo popup; se non e' cambiato niente la GUI resta valida
        if (p.getOpenInventory().getTopInventory().getHolder() == h) {
            h.dead = false;
        }
    }

    private void submitAnvil(Player p, AnvilSession s) {
        AnvilView av = s.view;
        if (s.text) {
            // testo libero: se non e' stato modificato vale il testo iniziale; vuoto ok
            String raw = typed(av, s);
            if (raw.length() > 100) {
                err(p, "Il testo puo' avere al massimo 100 caratteri.");
                reopenAnvil(p, s);
                return;
            }
            s.done = true;
            p.closeInventory();
            final String val = raw.trim();
            later(() -> s.onText.accept(val));
            return;
        }
        Long v = parse(av.getRenameText(), s.min);
        if (v == null) {
            err(p, "Valore non valido: scrivi solo numeri " + rangeText(s.min, s.max) + ".");
            reopenAnvil(p, s);
            return;
        }
        if (v < s.min || v > s.max) {
            err(p, "Il numero deve essere " + rangeText(s.min, s.max) + ".");
            reopenAnvil(p, s);
            return;
        }
        s.done = true;
        p.closeInventory();
        final long val = v;
        later(() -> s.onOk.accept(val));
    }

    /** Chiude l'incudine e aspetta il prossimo messaggio in chat del player. */
    private void anvilToChat(Player p, AnvilSession s) {
        String cur = s.view.getRenameText();
        chatText(p, s, cur == null ? s.initial : cur);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        AnvilSession s = awaiting.remove(id);
        if (s == null) {
            return;
        }
        event.setCancelled(true);
        String msg = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        later(() -> {
            if (!p.isOnline()) {
                return;
            }
            if (msg.equalsIgnoreCase("annulla")) {
                p.sendMessage(plugin.color("&7annullato"));
                if (s.onCancel != null) {
                    s.onCancel.run();
                }
                return;
            }
            if (s.text) {
                if (msg.length() > 256) {
                    err(p, "Il testo puo' avere al massimo 256 caratteri.");
                    awaiting.put(id, s);
                    return;
                }
                s.onText.accept(msg);
                return;
            }
            Long v = parse(msg, s.min);
            if (v == null || v < s.min || v > s.max) {
                err(p, "Serve un numero " + rangeText(s.min, s.max) + ".");
                awaiting.put(id, s);
                return;
            }
            s.onOk.accept(v);
        });
    }

    private void reopenAnvil(Player p, AnvilSession s) {
        s.done = true;
        p.closeInventory();
        if (s.text) {
            later(() -> {
                anvilNote(s.sheetTitle, s.sheetLore, s.sendInfo);
                askText(p, s.title, s.barText, s.initial, s.onText, s.onCancel, s.onFull);
            });
            return;
        }
        later(() -> {
            anvilNote(s.sheetTitle, s.sheetLore, s.sendInfo);
            askNumber(p, s.title, s.barText, s.min, s.max, s.onOk, s.onCancel);
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
            return;
        }
        if (event.getWhoClicked() instanceof Player p && anvils.containsKey(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player p)) {
            return;
        }
        UUID id = p.getUniqueId();
        // popup (conferma o comandi) chiuso senza scegliere un pulsante (ESC, tasto inventario...): si riapre al tick
        // dopo, solo se non si e' aperta un'altra GUI e il player e' ancora online (R-ESC)
        if (event.getInventory().getHolder() instanceof Holder ch && !ch.chosen
                && event.getReason() == InventoryCloseEvent.Reason.PLAYER && plugin.isEnabled()
                && !switching.contains(id) && ch.reopens < 40) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && !ch.chosen && p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
                    ch.reopens++;
                    open(p, ch);
                }
            });
        }
        AnvilSession s = anvils.get(id);
        if (s != null && event.getView().getTopInventory() == s.view.getTopInventory()) {
            event.getView().setItem(0, null);
            event.getView().setItem(1, null);
            event.getView().setItem(2, null);
            if (switching.contains(id)) {
                return;
            }
            anvils.remove(id);
            if (!s.done) {
                later(s.onCancel);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        awaiting.remove(event.getPlayer().getUniqueId());
        AnvilSession s = anvils.remove(event.getPlayer().getUniqueId());
        if (s != null) {
            s.done = true;
        }
    }
}
