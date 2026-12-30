package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Popup dei comandi (ramo gui-popup-comandi), sistema "velo + popup trasparente + overlay" (docs/proposte/profilo_popup/LEGGIMI.md del pack):
 * sotto resta la GUI vera (velata nel profilo, scurita altrove), sopra il riquadro del popup (glifo gn_cp_pop), l'overlay del tasto
 * selezionato (blu premuto), gli eventuali pezzi dinamici e per ultimi i testi (font propri gp_y / gpn_y).
 * Tasti = slot della chest 54 con un item invisibile (nome e lore nel tooltip); i rettangoli e gli slot vengono da GnCmdLayout (generato).
 * Ogni modifica di stato (selezione, +/-) riapre il popup con il titolo ridisegnato: lo stato sta nei closure, non nell'inventario.
 */
public final class CmdPopups implements Listener {

    // ------------------------------------------------------------------ colori / costanti
    static final String WHITE = "&f";
    static final String DARK = "&#535353";
    private static final String SH_TITLE = "&#444444";
    /** Colore del gruppo di regole (blu, rosso, arancione, verde, viola) e ombra del testo = bordo scuro del colore. */
    private static final String[] GRP = {"blu", "rosso", "arancione", "verde", "viola"};
    private static final String[] GRP_SHADOW = {"&#27779f", "&#9f273b", "&#9f5d27", "&#255b12", "&#4c2c8a"};
    private static final int PER_PAGE = 20;
    /** x (px immagine) della prima tacca dei warn e di tutte e 4: l'overlay si sposta in x da quella. */
    private static final int[] PILL_X = {34, 70, 106, 142};   // una tacca per cella-slot (colonne 1,3,5,7 della griglia)
    private static final long MIN_MS = 60_000L;
    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 86_400_000L;
    private static final char TINY = '\uf500';
    private static final char TINY_SH = '\uf600';
    private static final char NUM = '\uf700';
    private static final char NUM_SH = '\uf710';
    /** Cifre che entrano nel campo valore (3 slot = 54 px, 6 px a cifra). */
    private static final int FIELD_DIGITS = 8;

    private final BlockMania plugin;
    private final Set<UUID> switching = ConcurrentHashMap.newKeySet();

    public CmdPopups(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ tipi

    static final class H implements InventoryHolder {
        Inventory inv;
        final Map<Integer, Runnable> actions = new HashMap<>();
        /** Azioni che vogliono sapere QUALE click (sinistro / destro / shift+destro): es. il filtro delle liste. */
        final Map<Integer, Consumer<ClickType>> typed = new HashMap<>();
        boolean chosen;       // premuto un tasto che porta via: da qui la chiusura e' voluta (R-ESC)
        boolean fired;        // anti doppio click
        int reopens;
        String kind;          // tipo di popup (per il popup sopra popup)
        net.kyori.adventure.text.Component title;   // titolo intero costruito (un popup che si apre sopra lo continua)
        int end;              // dove finisce il titolo (px)
        int layer;            // 0 = popup normale, 1/2 = sopra un altro popup
        net.kyori.adventure.text.Component parentTitle;
        int parentEnd;
        Session session;      // popup comandi: serve a numero / conferma per tornare al popup comandi

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** Sfondo di un popup: draw scrive la GUI di sotto (cursore reale); finish (se non null) il titolo non velato, per ULTIMO. */
    static final class Bg {
        final Consumer<GuiTitle> draw;
        final Consumer<GuiTitle> finish;

        Bg(Consumer<GuiTitle> draw, Consumer<GuiTitle> finish) {
            this.draw = draw;
            this.finish = finish;
        }
    }

    /** Il profilo utente passa uno sfondo riconoscibile (UserProfileGui.ProfileBg): li' si usa il velo, altrove la scena scurita. */
    Bg bgOf(Consumer<GuiTitle> raw) {
        if (raw instanceof UserProfileGui.ProfileBg pb) {
            UserProfileGui up = plugin.getUserProfile();
            return new Bg(g -> up.veiledBackground(g, pb.target, pb.page), g -> up.finishVeiled(g, pb.target));
        }
        if (raw == null) {
            return new Bg(g -> { }, null);
        }
        return new Bg(g -> UserProfilePowers.drawDimmed(plugin, g, raw), null);
    }

    // ------------------------------------------------------------------ disegno: testi con i font propri dei popup

    private static String letters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && ch != ' ' ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    /** Testo piccolo che INIZIA a x immagine; shadow null = senza ombra. Come GnUi.tinyLeft ma coi font gp_y<N>. */
    private void tinyL(GuiTitle g, String raw, int x, int y, String color, String shadow) {
        String t = GnUi.safe(raw);
        if (t.isEmpty()) {
            return;
        }
        String font = "minecraft:gp_y" + y + g.sfx();
        int off = 0;
        for (String w : t.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = GnUi.tinyAdvance(w);
            if (shadow != null) {
                g.at(x + off + 1 + GnUi.IMG, shadow + letters(w, TINY_SH), font, wa);
            }
            g.at(x + off + GnUi.IMG, color + letters(w, TINY), font, wa);
            off += wa + 4;
        }
    }

    /** Come L.draw_text_c: centrato su cx2/2 (si passa il doppio: 189 = 94,5); accorciato lettera per lettera oltre max px. */
    void tinyC2(GuiTitle g, String raw, int cx2, int y, int max, String color, String shadow) {
        String t = GnUi.safe(raw).toUpperCase(Locale.ROOT);
        while (GnUi.tinyAdvance(t) > max && t.length() > 1) {
            t = t.substring(0, t.length() - 1).trim();
        }
        if (t.isEmpty()) {
            return;
        }
        tinyL(g, t, (cx2 - Math.max(0, GnUi.tinyAdvance(t) - 1)) / 2, y, color, shadow);
    }

    /** Cifre col font normale (5x7, passo 6) che iniziano a x; top = y della prima riga; ombra 1 px in basso a destra. */
    private void digitsAt(GuiTitle g, String plain, int x, int top, String color, String shadow) {
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            if (o < 0 || o > 10) {
                continue;
            }
            n.append((char) (NUM + o));
            sh.append((char) (NUM_SH + o));
        }
        int adv = n.length() * 6;
        String font = "minecraft:gpn_y" + top + g.sfx();
        g.at(x + 1 + GnUi.IMG, shadow + sh, font, adv);
        g.at(x + GnUi.IMG, color + n, font, adv);
    }

    /** Cifre centrate su cx2/2 (come numtxt del generatore: x = (cx2 - larghezza) / 2). */
    private void digitsC2(GuiTitle g, String plain, int cx2, int top) {
        int w = plain.length() * 6 - 1;
        digitsAt(g, plain, (cx2 - w) / 2, top, WHITE, GuiTitle.shadowCode(plugin));
    }

    /** Cifre centrate nel campo "num" del popup (rettangolo da GnCmdLayout). */
    void digitsInField(GuiTitle g, String popup, String field, String plain, String rowKey) {
        int[] r = GnCmdLayout.rect(popup, field);
        digitsC2(g, plain, 2 * r[0] + r[2], GnCmdLayout.row(popup, rowKey));
    }

    // ------------------------------------------------------------------ oggetti, slot e apertura

    private ItemStack pane(String name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(name));
        if (lore != null && !lore.isEmpty()) {
            List<net.kyori.adventure.text.Component> l = new ArrayList<>();
            for (String raw : lore) {
                l.add(raw == null || raw.isBlank() ? plugin.color(" ") : plugin.text(raw));
            }
            meta.lore(l);
        }
        LoreWrap.fix(meta);
        stack.setItemMeta(meta);
        return stack;
    }

    /** Lega agli slot del tasto un item invisibile (tooltip) e l'azione; lore = String (una riga), List o null; action null = solo informazione. */
    void bind(H h, String popup, String id, String name, Object lore, Runnable action) {
        List<String> lines = new ArrayList<>();
        if (lore instanceof String one) {
            lines.add(one);
        } else if (lore instanceof List<?> many) {
            for (Object o : many) {
                lines.add(String.valueOf(o));
            }
        }
        if (!popup.equals("colpo") && !popup.equals("colpo_n") || id.equals("x") || id.equals("back") || id.equals("info") || id.equals("ok")) {
            lines = ButtonTexts.completeId(id, name, lines);
        }   // descrizione del pulsante (testi centrali in ButtonTexts)
        for (int s : GnCmdLayout.slots(popup, id)) {
            h.inv.setItem(s, pane(name, lines));
            if (action != null) {
                h.actions.put(s, action);
            }
        }
    }

    /** Come bind, ma l'azione riceve il tipo di click (sinistro, destro, shift+destro): solo per i tasti che ne hanno bisogno (filtro delle liste). */
    void bindTyped(H h, String popup, String id, String name, Object lore, Consumer<ClickType> action) {
        List<String> lines = new ArrayList<>();
        if (lore instanceof String one) {
            lines.add(one);
        } else if (lore instanceof List<?> many) {
            for (Object o : many) {
                lines.add(String.valueOf(o));
            }
        }
        lines = ButtonTexts.completeId(id, name, lines);   // descrizione del pulsante (testi centrali in ButtonTexts)
        lines = ButtonTexts.completeId(id, name, lines);
        for (int s : GnCmdLayout.slots(popup, id)) {
            h.inv.setItem(s, pane(name, lines));
            h.typed.put(s, action);
        }
    }

    /** Apre l'inventario sostituendo quello attuale senza far scattare R-ESC. */
    void show(Player p, H h) {
        UUID id = p.getUniqueId();
        switching.add(id);
        try {
            p.openInventory(h.inv);
        } finally {
            switching.remove(id);
        }
    }

    H holder(GuiTitle g, Bg bg) {
        return holder(g, bg, null);
    }

    H holder(GuiTitle g, Bg bg, String kind) {
        H h = new H();
        if (g.layer == 0 && bg.finish != null) {
            bg.finish.accept(g);   // il titolo non velato va per ultimo; un popup sopra popup continua il titolo di sotto che ce l'ha gia'
        }
        h.kind = kind;
        h.title = g.build();
        h.end = g.realCursor();
        h.layer = g.layer;
        h.parentTitle = g.parentTitle;
        h.parentEnd = g.parentEnd;
        h.inv = Bukkit.createInventory(h, 54, h.title);
        return h;
    }

    /**
     * Inizio del titolo di un popup. over = true: se in questo momento e' aperto un altro popup lo si lascia sotto (velato) e questo
     * si disegna SOPRA (font _b / _c); se quello aperto e' lo stesso tipo di popup gia' sovrapposto (cambio pagina, cifra scritta...)
     * si rifa' sopra lo stesso popup di sotto. Senza popup aperto o con over = false: sfondo normale.
     */
    GuiTitle begin(Player p, Bg bg, String kind, boolean over) {
        H open = p.getOpenInventory().getTopInventory().getHolder() instanceof H oh ? oh : null;
        if (over && open != null) {
            net.kyori.adventure.text.Component pt = null;
            int pe = 0;
            int layer = 0;
            if (kind.equals(open.kind) && open.layer > 0 && open.parentTitle != null) {
                pt = open.parentTitle;
                pe = open.parentEnd;
                layer = open.layer;
            } else if (!kind.equals(open.kind) && open.title != null && open.layer < 2) {
                pt = open.title;
                pe = open.end;
                layer = open.layer + 1;
            }
            if (pt != null) {
                GuiTitle g = new GuiTitle(plugin, pt, pe, layer);
                GnUi.glyphRaw(g, layer == 1 ? "cp.velo2" : "cp.velo3");
                return g;
            }
        }
        GuiTitle g = new GuiTitle(plugin);
        bg.draw.accept(g);
        return g;
    }

    /** Intestazione comune: titolo nella barra (bianco con ombra) a cx2 = 189. */
    void title(GuiTitle g, String popup, String text) {
        tinyC2(g, fitTitle(text, TITLE_MAX), 189, GnCmdLayout.row(popup, "title"), TITLE_MAX, WHITE, SH_TITLE);
    }

    /** Larghezza utile del titolo: interno della barra della testata (x61..128) con 1 px d'aria per lato. */
    static final int TITLE_MAX = 66;

    /**
     * Titolo che sta sempre intero nella barra: se e' piu' largo di max si tolgono le vocali interne di ogni parola
     * (STANDARDBALL -> STNDRDBLL), se non basta si accorcia con un punto finale. Il testo resta centrato.
     */
    static String fitTitle(String raw, int max) {
        String t = GnUi.safe(raw).toUpperCase(Locale.ROOT).trim();
        if (GnUi.tinyAdvance(t) <= max) {
            return t;
        }
        StringBuilder sb = new StringBuilder();
        for (String w : t.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(w.charAt(0));
            for (int i = 1; i < w.length(); i++) {
                if ("AEIOU".indexOf(w.charAt(i)) < 0) {
                    sb.append(w.charAt(i));
                }
            }
        }
        t = sb.toString();
        while (GnUi.tinyAdvance(t + ".") > max && t.length() > 1 && GnUi.tinyAdvance(t) > max) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return GnUi.tinyAdvance(t) <= max ? t : t + ".";
    }

    /** Come title, ma con la larghezza massima (px) a scelta: i popup del profilo hanno titoli lunghi ("AGGIUNGI VIP", "RANK SPECIALI"); la barra e' larga 90 px. */
    void title(GuiTitle g, String popup, String text, int max) {
        tinyC2(g, fitTitle(text, Math.min(max, 70)), 189, GnCmdLayout.row(popup, "title"), max, WHITE, SH_TITLE);
    }

    void leave(H h, Runnable r) {
        h.chosen = true;
        if (r != null) {
            r.run();
        }
    }

    // ------------------------------------------------------------------ BAN / MUTE / WARN

    /** Come il popup sanzioni parla con il profilo. */
    static final class SanctView {
        String kind = "BAN";                      // BAN, MUTE, WARN
        Bg bg;
        Supplier<String> status = () -> "";       // "ATTIVO 12 GIORNI" (ban/mute)
        LongSupplier remainingMs = () -> 0L;      // 0 = nessuna sanzione attiva (ban/mute)
        IntSupplier warns = () -> 0;              // warn attivi (solo WARN)
        int maxWarns = 4;
        Runnable add;                             // CONFERMA con AGGIUNGI: apre la scelta regola
        Runnable remove;                          // CONFERMA con RIMUOVI
        java.util.function.IntFunction<List<String>> warnInfo;   // WARN: righe del tooltip del warn n (chi, quando, motivo, nota), null = nessun dettaglio
        java.util.function.IntConsumer removeWarn;               // WARN: CONFERMA con RIMUOVI su un warn scelto (indice 0..3)
        LongConsumer reduce;                      // CONFERMA con RIDUCI: millisecondi da togliere
        Runnable history;                         // la "i" arancione = cronologia
        Runnable back;                            // X / INDIETRO
    }

    private static final class SanctState {
        String sel;          // null, "add", "remove", "riduci"
        int unit = 1;        // 0 minuti, 1 ore, 2 giorni
        long amount = 1;
        int pick = -1;       // warn: tacca selezionata con RIMUOVI
    }

    private static long unitMs(int unit) {
        return unit == 0 ? MIN_MS : unit == 1 ? HOUR_MS : DAY_MS;
    }

    private static String unitName(int unit) {
        return unit == 0 ? "MINUTI" : unit == 1 ? "ORE" : "GIORNI";
    }

    private static String unitKey(int unit) {
        return unit == 0 ? "u_min" : unit == 1 ? "u_ore" : "u_giorni";
    }

    /** Massimo riducibile nell'unita' scelta: deve restare almeno 1 ms alla sanzione (almeno 1 comunque, il controllo vero e' alla conferma). */
    private static long maxUnits(long remaining, int unit) {
        return Math.max(1, (remaining - 1) / unitMs(unit));
    }

    /** "12 GIORNI" / "5 ORE" / "30 MINUTI" per un tempo rimasto. */
    static String leftText(long ms) {
        if (ms > 10L * 365 * DAY_MS) {
            return "PERMANENTE";
        }
        long d = ms / DAY_MS;
        if (d >= 1) {
            return d + (d == 1 ? " GIORNO" : " GIORNI");
        }
        long h = ms / HOUR_MS;
        if (h >= 1) {
            return h + (h == 1 ? " ORA" : " ORE");
        }
        long m = Math.max(1, ms / MIN_MS);
        return m + (m == 1 ? " MINUTO" : " MINUTI");
    }

    public void sanctions(Player p, SanctView v) {
        drawSanctions(p, v, new SanctState());
    }

    private void drawSanctions(Player p, SanctView v, SanctState st) {
        boolean warn = v.kind.equals("WARN");
        long remaining = warn ? 0 : v.remainingMs.getAsLong();
        int warns = warn ? Math.min(v.maxWarns, v.warns.getAsInt()) : 0;
        // 1.99.1: solo i tasti utilizzabili. BAN/MUTE senza sanzione attiva: solo AGGIUNGI (RIMUOVI e RIDUCI non servono); WARN: senza warn solo AGGIUNGI, al massimo solo RIMUOVI
        boolean canAdd = !warn || warns < v.maxWarns;
        boolean canRemove = warn ? warns > 0 : remaining > 0;
        boolean canReduce = !warn && remaining > 0;
        if (("remove".equals(st.sel) && !canRemove) || ("riduci".equals(st.sel) && !canReduce) || ("add".equals(st.sel) && !canAdd)) {
            st.sel = null;
        }
        boolean rid = !warn && "riduci".equals(st.sel);
        String pop = warn ? (!canRemove ? "warn_a" : !canAdd ? "warn_r" : "warn") : rid ? "riduci" : canRemove ? "sanzioni" : "sanzioni_a";
        if (rid) {
            st.amount = Math.max(1, Math.min(st.amount, maxUnits(remaining, st.unit)));
        }
        GuiTitle g = new GuiTitle(plugin);
        v.bg.draw.accept(g);
        GnUi.glyph(g, "cp." + pop);
        // overlay: tasto selezionato (blu premuto), unita' di riduzione, tacca scelta
        if (st.sel != null) {
            GnUi.glyph(g, "cpo." + pop + "." + st.sel);
        }
        if (rid) {
            GnUi.glyph(g, "cpo.riduci." + unitKey(st.unit));
        }
        if (warn && "remove".equals(st.sel) && st.pick >= 0) {
            GnUi.glyph(g, "cpo." + pop + ".t" + st.pick);
        }
        if (warn) {
            for (int i = 0; i < 4; i++) {
                GnUi.glyph(g, i < warns ? "cpm.tacca_piena" : "cpm.tacca_vuota", PILL_X[i] - PILL_X[0]);
            }
        }
        // testi, per ultimi
        title(g, pop, v.kind);
        if (warn) {
            tinyC2(g, warns == 0 ? "NESSUN WARN" : warns + (warns == 1 ? " WARN ATTIVO" : " WARN ATTIVI"), 189, GnCmdLayout.row(pop, "cap1"), 118, DARK, null);
            tinyC2(g, captionOf(st.sel), 189, GnCmdLayout.row(pop, "cap2"), 118, DARK, null);
        } else {
            if (rid) {
                // lo stato sta nella seconda riga della barra del titolo (bianco con ombra come il titolo)
                tinyC2(g, v.status.get().replaceFirst("^ATTIVO ", ""), 189, GnCmdLayout.row(pop, "stato"), 80, WHITE, SH_TITLE);   // senza "ATTIVO": la riga riempiva la barra da bordo a bordo
                numberInField(g, pop, st.amount);
            } else {
                tinyC2(g, v.status.get(), 189, GnCmdLayout.row(pop, "stato"), 118, DARK, null);
                tinyC2(g, captionOf(st.sel), 189, GnCmdLayout.row(pop, "cap"), 118, DARK, null);
            }
        }
        H h = holder(g, v.bg, "sanct");
        String kindLow = v.kind.toLowerCase(Locale.ROOT);
        Runnable redraw = () -> drawSanctions(p, v, st);
        bind(h, pop, "x", "&cindietro", "&eclicca per tornare al profilo", () -> leave(h, v.back));
        // RIDUCI e' il popup esteso: INDIETRO richiude l'estensione (torna alla scelta dei comandi), la X torna al profilo
        if (rid) {
            bind(h, pop, "back", "&cindietro", "&eclicca per tornare alla scelta del comando", () -> {
                st.sel = null;
                redraw.run();
            });
        } else {
            bind(h, pop, "back", "&cindietro", "&eclicca per tornare al profilo", () -> leave(h, v.back));
        }
        bind(h, pop, "info", "&bcronologia", "&eclicca per vedere la cronologia " + kindLow, v.history == null ? null : () -> leave(h, v.history));
        if (canAdd) {
            bind(h, pop, "add", "&aaggiungi " + kindLow, "&eclicca per scegliere", () -> {
                st.sel = "add";
                redraw.run();
            });
        }
        if (canRemove) {
            bind(h, pop, "remove", "&crimuovi " + kindLow, "&eclicca per scegliere", () -> {
                st.sel = "remove";
                st.pick = -1;
                redraw.run();
            });
        }
        if (canReduce) {
            bind(h, pop, "riduci", "&6riduci " + kindLow, "&eclicca per scegliere", () -> {
                st.sel = "riduci";
                redraw.run();
            });
        }
        if (rid) {
            for (int u = 0; u < 3; u++) {
                final int unit = u;
                bind(h, pop, unitKey(u), "&funita: " + unitName(u).toLowerCase(Locale.ROOT), "&eclicca per scegliere", () -> {
                    st.unit = unit;
                    redraw.run();
                });
            }
            long max = maxUnits(remaining, st.unit);
            bind(h, pop, "m10", "&c-10", null, () -> {
                st.amount = Math.max(1, st.amount - 10);
                redraw.run();
            });
            bind(h, pop, "m1", "&c-1", null, () -> {
                st.amount = Math.max(1, st.amount - 1);
                redraw.run();
            });
            bind(h, pop, "p1", "&a+1", null, () -> {
                st.amount = Math.min(max, st.amount + 1);
                redraw.run();
            });
            bind(h, pop, "p10", "&a+10", null, () -> {
                st.amount = Math.min(max, st.amount + 10);
                redraw.run();
            });
            // il numero e' cliccabile: si scrive col tastierino (popup scrivi), poi si torna qui
            bind(h, pop, "num", "&f" + st.amount + " " + unitName(st.unit).toLowerCase(Locale.ROOT), List.of("&7da 1 a " + max, "", "&eclicca per scrivere il numero"),
                    () -> drawWrite(p, v.bg, 1, max, String.valueOf(st.amount), val -> {
                        st.amount = val;
                        redraw.run();
                    }, redraw));
        }
        if (warn) {
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                boolean full = i < warns;
                boolean pickable = full && "remove".equals(st.sel);
                List<String> tip = new ArrayList<>();
                List<String> info = full && v.warnInfo != null ? v.warnInfo.apply(i) : null;
                if (info != null) {
                    tip.addAll(info);
                }
                if (pickable) {
                    tip.add("");
                    tip.add(st.pick == idx ? "&aquesto e' il warn che toglierai" : "&eclicca per sceglierlo");
                }
                bind(h, pop, "t" + i, full ? "&6warn " + (i + 1) : "&7libero", tip.isEmpty() ? null : tip,
                        pickable ? () -> {
                            st.pick = idx;
                            redraw.run();
                        } : null);
            }
        }
        bind(h, pop, "ok", "&aconferma", st.sel == null ? "&7Prima scegli un comando, poi premi conferma." : "&eclicca per confermare", () -> {
            if (st.sel == null) {
                GuiMsg.send(plugin, p, "&7Prima scegli un comando, poi premi conferma.");
                h.fired = false;
                return;
            }
            switch (st.sel) {
                case "add" -> {
                    if (warn && warns >= v.maxWarns) {
                        GuiMsg.send(plugin, p, "&cNon posso aggiungere altri warn: questo giocatore ne ha già " + v.maxWarns + " warn");
                        h.fired = false;
                    } else {
                        leave(h, v.add);
                    }
                }
                case "remove" -> {
                    boolean none = warn ? warns <= 0 : remaining <= 0;
                    if (none) {
                        GuiMsg.send(plugin, p, "&cNon c'è nessun " + kindLow + " da togliere a questo giocatore.");
                        h.fired = false;
                    } else if (warn && v.removeWarn != null) {
                        int which = st.pick >= 0 ? st.pick : warns == 1 ? 0 : -1;
                        if (which < 0) {
                            GuiMsg.send(plugin, p, "&7Scegli quale warn togliere: clicca uno dei warn qui sopra, poi premi conferma.");
                            h.fired = false;
                        } else {
                            final int pickIdx = which;
                            leave(h, () -> v.removeWarn.accept(pickIdx));
                        }
                    } else {
                        leave(h, v.remove);
                    }
                }
                default -> {
                    long cut = st.amount * unitMs(st.unit);
                    if (remaining <= 0) {
                        GuiMsg.send(plugin, p, "&cNon c'è nessun " + kindLow + " attivo da ridurre.");
                        h.fired = false;
                    } else {
                        leave(h, () -> v.reduce.accept(cut));
                    }
                }
            }
        });
        show(p, h);
    }

    private static String captionOf(String sel) {
        return sel == null ? "SCEGLI UN COMANDO" : sel.equals("add") ? "SCEGLI LA REGOLA" : "RIMUOVI: CONFERMA";
    }

    // ------------------------------------------------------------------ scelta regola (griglia 5x4)

    /**
     * Griglia 5x4 di celle, 20 per pagina, colore = gruppo della regola (numero prima del punto), codice corto dentro la cella;
     * il nome completo e' nel tooltip. Frecce pagina con N/M in mezzo. Un clic sulla regola la sceglie subito. X = onBack.
     */
    public void ruleList(Player p, Consumer<GuiTitle> rawBg, String kindLabel, List<Rules.Rule> rules, Consumer<Rules.Rule> onPick, Runnable onBack) {
        drawRuleList(p, bgOf(rawBg), kindLabel, rules, 0, onPick, onBack);
    }

    static int groupOf(String code) {
        String c = code == null ? "" : code.trim();
        int end = 0;
        while (end < c.length() && Character.isDigit(c.charAt(end))) {
            end++;
        }
        if (end > 0) {
            try {
                return Math.max(1, Integer.parseInt(c.substring(0, end)));
            } catch (NumberFormatException ex) {
                return 1;
            }
        }
        return c.isEmpty() ? 1 : 1 + Math.abs(Character.toUpperCase(c.charAt(0)) - 'A');
    }

    private void drawRuleList(Player p, Bg bg, String kindLabel, List<Rules.Rule> rules, int page, Consumer<Rules.Rule> onPick, Runnable onBack) {
        int pages = Math.max(1, (rules.size() + PER_PAGE - 1) / PER_PAGE);
        int pg = Math.floorMod(page, pages);
        int first = pg * PER_PAGE;
        int shown = Math.min(PER_PAGE, rules.size() - first);
        GuiTitle g = begin(p, bg, "regole", true);
        GnUi.glyph(g, "cp.lista");
        for (int i = 0; i < shown; i++) {
            int row = i / 5;
            int col = i % 5;
            int grp = (groupOf(rules.get(first + i).code()) - 1) % 5;
            GnUi.glyph(g, "cpc.r" + row + "." + GRP[grp], 25 * col);   // celle larghe 1.97.0: passo 25 px (il PNG ha la cella in colonna 0)
        }
        // popup SCELTA REGOLA come in 1.97.0 (grafica originale approvata): titolo INTERO nella barra (interno 66 px: "REGOLA BAN / WARN / MUTE" stanno tutti)
        tinyC2(g, "REGOLA " + kindLabel, 189, GnCmdLayout.row("lista", "title"), 66, WHITE, SH_TITLE);
        for (int i = 0; i < shown; i++) {
            int row = i / 5;
            int[] r = GnCmdLayout.rect("lista", "c" + row + "_" + (i % 5));
            int grp = (groupOf(rules.get(first + i).code()) - 1) % 5;
            tinyC2(g, rules.get(first + i).code(), 2 * r[0] + r[2], GnCmdLayout.row("lista", "c" + row), r[2] - 2, WHITE, GRP_SHADOW[grp]);
        }
        digitsC2(g, (pg + 1) + "/" + pages, 189, GnCmdLayout.row("lista", "pag"));
        H h = holder(g, bg, "regole");
        bind(h, "lista", "x", "&cindietro", "&eclicca per tornare indietro", () -> leave(h, onBack));
        bind(h, "lista", "info", "&einformazioni", List.of("&7regole: &f" + rules.size(), "&7pagina: &f" + (pg + 1) + "/" + pages), null);
        if (pages > 1) {
            bind(h, "lista", "prev", "&7pagina precedente", null, () -> drawRuleList(p, bg, kindLabel, rules, pg - 1, onPick, onBack));
            bind(h, "lista", "next", "&7pagina successiva", null, () -> drawRuleList(p, bg, kindLabel, rules, pg + 1, onPick, onBack));
        }
        for (int i = 0; i < shown; i++) {
            Rules.Rule rule = rules.get(first + i);
            String len = rule.type() == Rules.Type.WARN ? "warn" : Rules.timeLabel(rule);
            bind(h, "lista", "c" + (i / 5) + "_" + (i % 5), "&f" + rule.code() + " &7" + (rule.title() == null ? "" : rule.title()),
                    List.of("&7sanzione: &f" + len, "", "&eclicca per scegliere"), () -> leave(h, () -> onPick.accept(rule)));
        }
        show(p, h);
    }

    // ------------------------------------------------------------------ comandi (potenziamenti, ricompense, palle, exp, coin, stamina)

    private static final List<String> KNOWN = List.of("give", "remove", "set", "full", "infinite", "reset");
    private static final List<String> SMALL = List.of("give", "remove", "set", "reset");
    private static final List<String> NUMBERED = List.of("give", "remove", "set", "slots");
    private static final List<String> VERBS = List.of("AGGIUNGI", "RIMUOVI", "SETTA", "IMPOSTA");

    /** Cosa serve al popup comandi: bg gia' pronto (bgOf), barra, riga di stato ("ORA 12/20"), comandi disponibili e callback. */
    static final class CmdSpec {
        Bg bg;
        String title = "";
        String status = "";
        List<String> cmds = List.of();
        Consumer<String> onPick;      // dopo CONFERMA: il chiamante chiede il numero (askNumber) o la conferma (confirm): li mostrano i popup qui sotto
        Runnable onBack;              // X / INDIETRO
        Runnable history;             // la "i" (null = solo informazione)
        boolean typed;                // OBSOLETO (2.0.4): ignorato, il numero ha sempre -10 -1 +1 +10 e si puo' scrivere
    }

    /** Sessione del popup comandi: ricorda la selezione e come tornare al popup da numero / conferma. */
    private static final class Session {
        CmdSpec spec;
        String sel;
        Runnable again;
    }

    /** Varianti del popup comandi (1.99.1): ognuna mostra SOLO i comandi utilizzabili (niente tasti grigi); nome popup (GnCmdLayout) -> comandi nell'ordine di disegno. */
    private static final Map<String, List<String>> CMD_POPS = new LinkedHashMap<>();

    static {
        CMD_POPS.put("completo", KNOWN);
        CMD_POPS.put("cmd5", List.of("give", "remove", "set", "full", "reset"));
        CMD_POPS.put("ridotto", SMALL);
        CMD_POPS.put("cmdstam", List.of("set", "full", "infinite", "reset"));
        CMD_POPS.put("cmdset", List.of("set", "reset"));
        CMD_POPS.put("cmdsolo", List.of("set"));                                      // solo IMPOSTA: tasto centrato
        CMD_POPS.put("liv", List.of("give", "remove", "set", "infinite", "reset"));   // livelli staff: DAI / TOGLI livello, numero scritto a mano
        CMD_POPS.put("colpo", List.of("give", "remove", "set", "full", "reset", "slots"));   // colpo potenziato: + SLOT massimi
        CMD_POPS.put("passv", List.of("unlock", "set", "reset"));                      // pass staff
        CMD_POPS.put("dailyv", List.of("unlock", "reset"));                            // giornaliera staff
    }

    /** Nome della variante che ha ESATTAMENTE questi comandi (qualsiasi ordine), null se non esiste. */
    static String cmdPopOf(List<String> cmds) {
        if (cmds == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> e : CMD_POPS.entrySet()) {
            if (e.getValue().size() == cmds.size() && e.getValue().containsAll(cmds)) {
                return e.getKey();
            }
        }
        return null;
    }

    /** True se esiste una variante del popup con esattamente questi comandi; altrimenti resta il popup vecchio. */
    static boolean supports(List<String> cmds) {
        return cmds != null && !cmds.isEmpty() && cmdPopOf(cmds) != null;
    }

    private static String cmdName(String c) {
        return switch (c == null ? "" : c) {
            case "give" -> "AGGIUNGI";
            case "remove" -> "RIMUOVI";
            case "set" -> "IMPOSTA";
            case "full" -> "MAXA";
            case "infinite" -> "INFINITO";
            case "unlock" -> "SBLOCCA";
            case "reset" -> "AZZERA";
            case "slots" -> "SLOT";
            default -> "";
        };
    }

    private static String cmdColor(String c) {
        return switch (c) {
            case "give" -> "&a";
            case "remove" -> "&c";
            case "set" -> "&9";
            case "full" -> "&e";
            case "infinite" -> "&d";
            case "unlock" -> "&e";
            case "slots" -> "&b";
            default -> "&6";
        };
    }

    /** Descrizioni chiare dei tasti del colpo potenziato; status e' "ORA 0/4" (colpi / slot). */
    private static List<String> colpoLore(String id, String status, boolean num) {
        String[] w = GnUi.safe(status).replace("ORA", "").trim().split("/");
        String cur = w.length > 0 && !w[0].isBlank() ? w[0].trim() : "?";
        String max = w.length > 1 ? w[1].trim() : "?";
        List<String> l = new ArrayList<>();
        switch (id) {
            case "give" -> {
                l.add("&7Aggiunge colpi potenziati al giocatore.");
                l.add("&7Ora ne ha &f" + cur + " &7su &f" + max + "&7.");
                l.add("&7Se non c'e' posto ne assegna solo quanti entrano.");
            }
            case "remove" -> {
                l.add("&7Toglie colpi potenziati al giocatore.");
                l.add("&7Ora ne ha &f" + cur + " &7su &f" + max + "&7.");
            }
            case "set" -> {
                l.add("&7Imposta quanti colpi potenziati ha il giocatore.");
                l.add("&7Ora ne ha &f" + cur + " &7su &f" + max + "&7.");
            }
            case "full" -> {
                l.add("&7Riempie tutti gli slot di colpi potenziati.");
                l.add("&7Ora ne ha &f" + cur + " &7su &f" + max + "&7.");
            }
            case "slots" -> {
                l.add("&7Cambia gli SLOT massimi, cioe' quanti colpi");
                l.add("&7potenziati puo' tenere in tutto.");
                l.add("&7Ora ha &f" + max + " &7slot (&f" + cur + " &7occupati).");
            }
            default -> {
                l.add("&7Azzera i colpi potenziati del giocatore.");
                l.add("&7Ora ne ha &f" + cur + " &7su &f" + max + "&7.");
            }
        }
        l.add("");
        l.add(num ? "&eclicca per scegliere il numero" : "&eclicca per scegliere");
        return l;
    }

    private static Session sessionOf(Player p) {
        return p.getOpenInventory().getTopInventory().getHolder() instanceof H h ? h.session : null;
    }

    public void commands(Player p, CmdSpec spec) {
        Session s = new Session();
        s.spec = spec;
        drawCommands(p, s);
    }

    private void drawCommands(Player p, Session s) {
        CmdSpec sp = s.spec;
        String pop = cmdPopOf(sp.cmds);
        List<String> ids = CMD_POPS.get(pop);
        GuiTitle g = new GuiTitle(plugin);
        sp.bg.draw.accept(g);
        GnUi.glyph(g, "cp." + pop);
        if (s.sel != null) {
            GnUi.glyph(g, "cpo." + pop + "." + s.sel);
        }
        title(g, pop, sp.title);
        tinyC2(g, sp.status, 189, GnCmdLayout.row(pop, "cap1"), 118, DARK, null);
        tinyC2(g, s.sel == null ? "SCEGLI UN COMANDO" : s.sel.equals("give") || s.sel.equals("remove") || s.sel.equals("set") ? "SCEGLI IL NUMERO"
                : cmdName(s.sel) + ": CONFERMA", 189, GnCmdLayout.row(pop, "cap2"), 118, DARK, null);
        H h = holder(g, sp.bg, "cmds");
        h.session = s;
        s.again = () -> drawCommands(p, s);
        bind(h, pop, "x", "&cindietro", "&eclicca per tornare indietro", () -> leave(h, sp.onBack));
        bind(h, pop, "back", "&cindietro", "&eclicca per tornare indietro", () -> leave(h, sp.onBack));
        bind(h, pop, "info", sp.history == null ? "&einformazioni" : "&bcronologia", sp.history == null ? "&7scegli un comando e premi conferma"
                : "&eclicca per vedere la cronologia", sp.history == null ? null : () -> leave(h, sp.history));
        for (String id : ids) {   // solo i comandi disponibili hanno un tasto (1.99.1: niente tasti grigi)
            boolean num = NUMBERED.contains(id);
            bind(h, pop, id, cmdColor(id) + (pop.equals("liv") && (id.equals("give") || id.equals("remove")) ? (id.equals("give") ? "dai livello" : "togli livello") : cmdName(id).toLowerCase(Locale.ROOT)), pop.equals("colpo") ? colpoLore(id, sp.status, num) : num ? "&eclicca per scegliere il numero" : "&eclicca per scegliere", () -> {
                s.sel = id;
                drawCommands(p, s);
                if (num) {
                    sp.onPick.accept(id);   // il chiamante risponde con askNumber: il popup si estende qui sul posto (numberFromSession)
                }
            });
        }
        bind(h, pop, "ok", "&aconferma", s.sel == null ? "&7Prima scegli un comando, poi premi conferma." : "&eclicca per confermare", () -> {
            if (s.sel == null) {
                GuiMsg.send(plugin, p, "&7Prima scegli un comando, poi premi conferma.");
                h.fired = false;
                return;
            }
            if (NUMBERED.contains(s.sel)) {
                sp.onPick.accept(s.sel);   // di nuovo la richiesta del numero (la prima non ha avuto risposta: es. messaggio di errore)
                h.fired = false;
                return;
            }
            leave(h, () -> sp.onPick.accept(s.sel));
        });
        show(p, h);
    }

    // ---- numero: -10 / -1 / valore (clic = scrivi) / +1 / +10, aperto da askNumber quando e' aperto un popup comandi

    /** askNumber di UserProfilePowers: se e' aperto un popup comandi con un comando scelto mostra il popup numero e ritorna true. */
    boolean numberFromSession(Player p, String barText, long min, long max, LongConsumer onOk) {
        Session s = sessionOf(p);
        if (s == null || s.sel == null) {
            return false;
        }
        long cur = -1;
        String[] w = GnUi.safe(barText).split(" ");
        if (w.length > 0 && w[w.length - 1].matches("\\d{1,18}(/\\d+)?")) {
            try {
                cur = Long.parseLong(w[w.length - 1].split("/")[0]);
            } catch (NumberFormatException ignored) {
                cur = -1;
            }
        }
        long start = (s.sel.equals("set") || s.sel.equals("slots")) && cur >= 0 ? cur : 1;
        long v = Math.max(min, Math.min(max, start));
        // 2.0.4: il numero ha SEMPRE -10 -1 [numero scrivibile] +1 +10 (anche per i popup che prima chiedevano solo il tastierino: spec.typed e' ignorato)
        if (NUMBERED.contains(s.sel) && cmdPopOf(s.spec.cmds) != null && GnCmdLayout.rect(cmdPopOf(s.spec.cmds) + "_n", "num") != null) {
            drawExt(p, s, barText, min, max, v, onOk);
        } else {
            drawNumber(p, s, barText, min, max, v, onOk);
        }
        return true;
    }

    /** "AGGIUNGI STANDARD 12/20" -> "STANDARD ORA 12/20" (il verbo e' gia' nella barra del popup). */
    private static String captionOf(String barText, String fallback) {
        String t = GnUi.safe(barText).toUpperCase(Locale.ROOT);
        String[] w = t.isEmpty() ? new String[0] : t.split(" ");
        int from = w.length > 1 && VERBS.contains(w[0]) ? 1 : 0;
        List<String> rest = new ArrayList<>();
        for (int i = from; i < w.length; i++) {
            rest.add(w[i]);
        }
        if (rest.isEmpty()) {
            return fallback;
        }
        String last = rest.get(rest.size() - 1);
        if (rest.size() >= 2 && last.matches("\\d+(/\\d+)?") && !rest.get(rest.size() - 2).matches("\\d+(/\\d+)?")) {
            rest.add(rest.size() - 1, "ORA");
        }
        return String.join(" ", rest);
    }

    /** Riga di stato dei popup numero: quella dichiarata dal popup comandi ("ORA 1070/1070"), altrimenti "NOME ORA n/m" ricavata dal testo della barra. */
    static String statusLine(CmdSpec sp, String barText) {
        String st = GnUi.safe(sp.status);
        return st.isBlank() ? captionOf(barText, sp.title) : st;
    }

    private static String rangeText(long min, long max) {
        return max >= Integer.MAX_VALUE ? "DA " + min + " IN SU" : "DA " + min + " A " + max;
    }

    /**
     * Popup comandi ESTESO sul posto (1.97.4): sotto AGGIUNGI / RIMUOVI / IMPOSTA c'e' il numero (-10 -1 [numero] +1 +10, il numero si scrive),
     * poi INDIETRO (torna ai comandi) e CONFERMA. Gli altri comandi (MAXA, INFINITO, AZZERA) si scelgono tornando indietro.
     */
    private void drawExt(Player p, Session s, String barText, long min, long max, long value, LongConsumer onOk) {
        CmdSpec sp = s.spec;
        String base = cmdPopOf(sp.cmds);
        String pop = base + "_n";   // stesso popup dei comandi + riga -10 -1 numero +1 +10: i tasti NON si spostano
        GuiTitle g = new GuiTitle(plugin);
        sp.bg.draw.accept(g);
        GnUi.glyph(g, "cp." + pop);
        GnUi.glyph(g, "cpo." + base + "." + s.sel);
        title(g, pop, sp.title);
        // 2.3.0: la riga di stato ("ORA 1070/1070") resta SEMPRE visibile: sopra i tasti (cap1) se c'e' una riga libera, altrimenti nella fascia sotto INDIETRO / CONFERMA (capb)
        String line = statusLine(sp, barText);
        int capY = rowOr(pop, "cap1", -1);
        if (capY >= 0) {
            tinyC2(g, line, 189, capY, 118, DARK, null);
        }
        int capB = rowOr(pop, "capb", -1);
        if (capB >= 0) {
            tinyC2(g, line, 189, capB, 124, DARK, null);
        }
        numberInField(g, pop, value);
        H h = holder(g, sp.bg, "ext");
        h.session = s;
        s.again = () -> drawCommands(p, s);
        Consumer<Long> redraw = v -> drawExt(p, s, barText, min, max, v, onOk);
        bind(h, pop, "x", "&cindietro", "&eclicca per tornare indietro", () -> leave(h, sp.onBack));
        bind(h, pop, "back", "&cindietro", "&eclicca per tornare ai comandi", () -> {
            s.sel = null;
            drawCommands(p, s);
        });
        bind(h, pop, "info", "&einformazioni", List.of("&7valori: &f" + rangeText(min, max).toLowerCase(Locale.ROOT), "&7clicca il numero per scriverlo"), null);
        for (String id : CMD_POPS.get(base)) {
            String nm = cmdColor(id) + cmdName(id).toLowerCase(Locale.ROOT);
            if (id.equals(s.sel)) {
                bind(h, pop, id, nm, "&7scelto", null);
            } else if (NUMBERED.contains(id)) {
                bind(h, pop, id, nm, "&eclicca per cambiare comando", () -> {
                    s.sel = id;
                    sp.onPick.accept(id);   // il chiamante risponde con askNumber (altro minimo/massimo): il popup si ridisegna qui
                });
            } else {
                bind(h, pop, id, nm, "&eclicca per scegliere", () -> {
                    s.sel = id;
                    drawCommands(p, s);
                });
            }
        }
        bind(h, pop, "m10", "&c-10", null, () -> redraw.accept(Math.max(min, value - 10)));
        bind(h, pop, "m1", "&c-1", null, () -> redraw.accept(Math.max(min, value - 1)));
        bind(h, pop, "p1", "&a+1", null, () -> redraw.accept(Math.min(max, addSat(value, 1))));
        bind(h, pop, "p10", "&a+10", null, () -> redraw.accept(Math.min(max, addSat(value, 10))));
        bind(h, pop, "num", "&f" + value, List.of("&7" + rangeText(min, max).toLowerCase(Locale.ROOT), "&7" + statusLine(sp, barText).toLowerCase(Locale.ROOT), "", "&eclicca per scrivere il numero"),
                () -> drawWrite(p, sp.bg, min, max, String.valueOf(value), v -> redraw.accept(v), () -> redraw.accept(value)));
        bind(h, pop, "ok", "&aconferma", "&eclicca per confermare", () -> leave(h, () -> onOk.accept(value)));
        show(p, h);
    }

    private static int rowOr(String pop, String what, int def) {
        try {
            return GnCmdLayout.row(pop, what);
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    private void drawNumber(Player p, Session s, String barText, long min, long max, long value, LongConsumer onOk) {
        String pop = "numero";
        CmdSpec sp = s.spec;
        GuiTitle g = begin(p, sp.bg, "numero", true);
        GnUi.glyph(g, "cp.numero");
        String shown = String.valueOf(value);
        title(g, pop, cmdName(s.sel));
        tinyC2(g, captionOf(barText, sp.title), 189, GnCmdLayout.row(pop, "cap1"), 124, DARK, null);
        tinyC2(g, rangeText(min, max), 189, GnCmdLayout.row(pop, "cap2"), 124, DARK, null);
        numberInField(g, pop, value);
        H h = holder(g, sp.bg, "numero");
        h.session = s;
        Runnable back = () -> s.again.run();
        Consumer<Long> redraw = v -> drawNumber(p, s, barText, min, max, v, onOk);
        bind(h, pop, "x", "&cindietro", "&eclicca per tornare ai comandi", back);
        bind(h, pop, "back", "&cindietro", "&eclicca per tornare ai comandi", back);
        bind(h, pop, "info", "&einformazioni", List.of("&7valori: &f" + rangeText(min, max).toLowerCase(Locale.ROOT), "&7clicca il numero per scriverlo"), null);
        bind(h, pop, "m10", "&c-10", null, () -> redraw.accept(Math.max(min, value - 10)));
        bind(h, pop, "m1", "&c-1", null, () -> redraw.accept(Math.max(min, value - 1)));
        bind(h, pop, "p1", "&a+1", null, () -> redraw.accept(Math.min(max, addSat(value, 1))));
        bind(h, pop, "p10", "&a+10", null, () -> redraw.accept(Math.min(max, addSat(value, 10))));
        bind(h, pop, "num", "&f" + shown, List.of("&7" + rangeText(min, max).toLowerCase(Locale.ROOT), "", "&eclicca per scrivere il numero"), () -> {
            drawWrite(p, sp.bg, min, max, shown, v -> redraw.accept(v), () -> redraw.accept(value));
        });
        bind(h, pop, "ok", "&aconferma", "&eclicca per confermare", () -> leave(h, () -> onOk.accept(value)));
        h.session = s;
        show(p, h);
    }

    // ---- scrivi numero: cifre 0-9, CANCELLA (ultima cifra), AZZERA (svuota), riga MASSIMO N

    /** Mini-popup per scrivere il numero a cifre; onDone riceve il valore (portato dentro min..max), onBack torna senza cambiare. */
    void drawWrite(Player p, Bg bg, long min, long max, String text, LongConsumer onDone, Runnable onBack) {
        String pop = "scrivi";
        int maxLen = Math.min(18, String.valueOf(max).length());   // 18 cifre stanno sempre in un long
        String t = text.length() > maxLen ? text.substring(0, maxLen) : text;
        final String tt = t;
        java.util.function.Function<Boolean, GuiTitle> mk = cursorOn -> {
            GuiTitle g = begin(p, bg, "scrivi", true);
            GnUi.glyph(g, "cp.scrivi");
            int[] f = GnCmdLayout.rect(pop, "num");
            int x0 = f[0] + (f[2] - (6 * tt.length() + 3)) / 2;
            if (cursorOn) {
                GnUi.glyph(g, "cpm.cursore", x0 + 6 * tt.length() + 2);
            }
            title(g, pop, "SCRIVI");
            tinyC2(g, max >= Integer.MAX_VALUE ? "SENZA LIMITE" : "MASSIMO " + max, 189, GnCmdLayout.row(pop, "cap"), 124, DARK, null);
            if (!tt.isEmpty()) {
                digitsAt(g, tt, x0, GnCmdLayout.row(pop, "num"), WHITE, "&#1c202e");
            }
            return g;
        };
        GuiTitle g = mk.apply(true);
        H h = holder(g, bg, "scrivi");
        Runnable back = () -> onBack.run();
        bind(h, pop, "x", "&cindietro", "&eclicca per tornare senza cambiare", () -> leave(h, back));
        bind(h, pop, "back", "&cindietro", "&eclicca per tornare senza cambiare", () -> leave(h, back));
        bind(h, pop, "info", "&einformazioni", List.of("&7scrivi il numero con le cifre", "&7massimo: &f" + max), null);
        for (char d = '0'; d <= '9'; d++) {
            final char digit = d;
            bind(h, pop, "k" + d, "&f" + d, null, () -> {
                String next = t.equals("0") ? String.valueOf(digit) : t + digit;
                drawWrite(p, bg, min, max, next.length() > maxLen ? t : next, onDone, onBack);
            });
        }
        bind(h, pop, "del", "&ccancella", "&eclicca per togliere l'ultima cifra", () -> drawWrite(p, bg, min, max, t.isEmpty() ? "" : t.substring(0, t.length() - 1), onDone, onBack));
        bind(h, pop, "clr", "&6azzera", "&eclicca per svuotare il campo", () -> drawWrite(p, bg, min, max, "", onDone, onBack));
        bind(h, pop, "ok", "&aconferma", "&eclicca per confermare", () -> {
            if (t.isEmpty()) {
                GuiMsg.send(plugin, p, "&7Scrivi un numero con i tasti, poi premi conferma.");
                h.fired = false;
                return;
            }
            long v;
            try {
                v = Long.parseLong(t);
            } catch (NumberFormatException ex) {
                v = max;
            }
            final long value = Math.max(min, Math.min(max, v));
            if (value != v) {
                GuiMsg.send(plugin, p, "&7Il numero è stato portato a " + value + " (da " + min + " a " + max + ")");
            }
            leave(h, () -> onDone.accept(value));
        });
        // il cursore (righetta arancione) LAMPEGGIA: ogni mezzo secondo si rimanda solo il titolo con / senza cursore
        final boolean[] on = {true};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || p.getOpenInventory().getTopInventory() != h.inv) {
                task[0].cancel();
                return;
            }
            on[0] = !on[0];
            GuiTitle gg = mk.apply(on[0]);
            if (gg.layer == 0 && bg.finish != null) {
                bg.finish.accept(gg);
            }
            GuiToast gt = plugin.getGuiToast();
            if (gt != null) {
                gt.retitle(p, h.inv, gg.build());
            }
        }, 10L, 10L);
        show(p, h);
    }

    // ---- conferma (MAXA / INFINITO / AZZERA): INDIETRO rosso + CONFERMA verde

    /** confirm di UserProfilePowers: se e' aperto un popup comandi con un comando scelto mostra il popup conferma e ritorna true. */
    boolean confirmFromSession(Player p, String text, Runnable onYes) {
        Session s = sessionOf(p);
        if (s == null || s.sel == null) {
            return false;
        }
        String pop = "conferma";
        CmdSpec sp = s.spec;
        GuiTitle g = begin(p, sp.bg, "conferma", true);
        GnUi.glyph(g, "cp.conferma");
        title(g, pop, cmdName(s.sel));
        confirmText(g, pop, text);
        H h = holder(g, sp.bg, "conferma");
        h.session = s;
        Runnable back = () -> s.again.run();
        bind(h, pop, "x", "&cindietro", "&eclicca per tornare ai comandi", back);
        bind(h, pop, "back", "&cindietro", "&eclicca per tornare ai comandi", back);
        bind(h, pop, "info", "&einformazioni", "&7" + GnUi.safe(text).toLowerCase(Locale.ROOT), null);
        bind(h, pop, "ok", "&aconferma", "&eclicca per confermare", () -> leave(h, onYes));
        show(p, h);
        return true;
    }

    /** Testo del popup conferma: maiuscolo, centrato, su al massimo 2 righe (l1 / l2). */
    private void confirmText(GuiTitle g, String pop, String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : GnUi.safe(text).toUpperCase(Locale.ROOT).split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            String next = cur.length() == 0 ? w : cur + " " + w;
            if (GnUi.tinyAdvance(next) > 118 && cur.length() > 0 && lines.size() < 1) {
                lines.add(cur.toString());
                cur = new StringBuilder(w);
            } else {
                cur = new StringBuilder(next);
            }
        }
        lines.add(cur.toString());
        if (lines.size() == 1) {
            tinyC2(g, lines.get(0), 189, GnCmdLayout.row(pop, "l2"), 124, DARK, null);   // una riga sola: al centro dell'area
        } else {
            tinyC2(g, lines.get(0), 189, GnCmdLayout.row(pop, "l1"), 124, DARK, null);   // due righe: vicine, passo 7
            tinyC2(g, lines.get(1), 189, GnCmdLayout.row(pop, "l2"), 124, DARK, null);
        }
    }

    // ------------------------------------------------------------------ popup del profilo (1.99.5): conferma, numero, N/M, usati da ProfilePopups

    /** Conferma standalone (stesso popup "conferma"): title nella barra, text nelle 2 righe; SI = onYes, INDIETRO / X = onNo. */
    void confirm(Player p, Bg bg, String title, String text, Runnable onYes, Runnable onNo) {
        String pop = "conferma";
        GuiTitle g = begin(p, bg, "conferma", true);
        GnUi.glyph(g, "cp.conferma");
        title(g, pop, title, 84);
        confirmText(g, pop, text);
        H h = holder(g, bg, "conferma");
        bind(h, pop, "x", "&cindietro", "&eclicca per annullare", () -> leave(h, onNo));
        bind(h, pop, "back", "&cindietro", "&eclicca per annullare", () -> leave(h, onNo));
        bind(h, pop, "info", "&einformazioni", "&7" + GnUi.safe(text).toLowerCase(Locale.ROOT), null);
        bind(h, pop, "ok", "&aconferma", "&eclicca per confermare", () -> leave(h, onYes));
        show(p, h);
    }

    /** Numero standalone (stesso popup "numero": -10 -1 [numero] +1 +10, il numero si scrive); onOk riceve il valore, onBack torna senza cambiare. */
    void number(Player p, Bg bg, String title, String cap1, long min, long max, long value, LongConsumer onOk, Runnable onBack) {
        String pop = "numero";
        long v = Math.max(min, Math.min(max, value));
        GuiTitle g = begin(p, bg, "numero", true);
        GnUi.glyph(g, "cp.numero");
        title(g, pop, title, 84);
        tinyC2(g, cap1, 189, GnCmdLayout.row(pop, "cap1"), 124, DARK, null);
        tinyC2(g, rangeText(min, max), 189, GnCmdLayout.row(pop, "cap2"), 124, DARK, null);
        numberInField(g, pop, v);
        H h = holder(g, bg, "numero");
        Consumer<Long> redraw = nv -> number(p, bg, title, cap1, min, max, nv, onOk, onBack);
        bind(h, pop, "x", "&cindietro", "&eclicca per tornare indietro", () -> leave(h, onBack));
        bind(h, pop, "back", "&cindietro", "&eclicca per tornare indietro", () -> leave(h, onBack));
        bind(h, pop, "info", "&einformazioni", List.of("&7valori: &f" + rangeText(min, max).toLowerCase(Locale.ROOT), "&7clicca il numero per scriverlo"), null);
        bind(h, pop, "m10", "&c-10", null, () -> redraw.accept(Math.max(min, v - 10)));
        bind(h, pop, "m1", "&c-1", null, () -> redraw.accept(Math.max(min, v - 1)));
        bind(h, pop, "p1", "&a+1", null, () -> redraw.accept(Math.min(max, addSat(v, 1))));
        bind(h, pop, "p10", "&a+10", null, () -> redraw.accept(Math.min(max, addSat(v, 10))));
        bind(h, pop, "num", "&f" + v, List.of("&7" + rangeText(min, max).toLowerCase(Locale.ROOT), "", "&eclicca per scrivere il numero"),
                () -> drawWrite(p, bg, min, max, String.valueOf(v), nv -> redraw.accept(nv), () -> redraw.accept(v)));
        bind(h, pop, "ok", "&aconferma", "&eclicca per confermare", () -> leave(h, () -> onOk.accept(v)));
        show(p, h);
    }

    /** "N/M" col font normale (cifre ascii), centrato nella riga indicata del popup (centro 94,5 come le altre scritte). */
    void pageNumber(GuiTitle g, String popup, String key, String plain) {
        digitsC2(g, plain, 189, GnCmdLayout.row(popup, key));
    }

    // ------------------------------------------------------------------ eventi

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof H h)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p) || event.getClickedInventory() != h.inv) {
            return;
        }
        ClickType ct = event.getClick();
        Consumer<ClickType> typed = h.typed.get(event.getRawSlot());
        if (!ct.isLeftClick() && !ct.isRightClick()) {
            return;
        }
        Runnable action = typed != null ? () -> typed.accept(ct) : h.actions.get(event.getRawSlot());
        if (action == null || h.fired) {
            return;
        }
        h.fired = true;
        plugin.guiClick(p);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) {
                return;
            }
            try {
                action.run();
            } finally {
                // la GUI e' ancora questa (messaggio di errore, niente di nuovo aperto): i tasti tornano attivi
                if (p.getOpenInventory().getTopInventory() == h.inv) {
                    h.fired = false;
                }
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof H) {
            event.setCancelled(true);
        }
    }

    /** R-ESC: il popup si chiude solo con i suoi tasti; ESC / tasto inventario lo riaprono al tick dopo. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player p)) {
            return;
        }
        if (event.getInventory().getHolder() instanceof H h && !h.chosen && event.getReason() == InventoryCloseEvent.Reason.PLAYER
                && plugin.isEnabled() && !switching.contains(p.getUniqueId()) && h.reopens < 40) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && !h.chosen && p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
                    h.reopens++;
                    show(p, h);
                }
            });
        }
    }

    // ------------------------------------------------------------------ P3: quantita' degli oggetti staff (/bm items, tasto destro)

    /** Cosa serve al popup quantita': sfondo (GUI oggetti velata), nome, oggetto per variante (1..variants; variants 0 = nessuna freccia), cosa fare. */
    static final class QtySpec {
        Bg bg;
        String name = "";
        int variants;                              // 0 = oggetto senza varianti, 10 = note block
        java.util.function.IntFunction<ItemStack> item;
        java.util.function.BiConsumer<ItemStack, Long> onTake;
        Runnable onBack;
        long max = Long.MAX_VALUE;                 // nessun tetto: solo il limite tecnico del long (somma saturata, mai overflow)
    }

    /** a + b senza overflow: oltre Long.MAX_VALUE resta Long.MAX_VALUE. */
    static long addSat(long a, long b) {
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }

    /** Numero breve per il campo: fino a 8 cifre intero, oltre "12.5K / 3.4M / 7.1B / 2.0T / 1.5Q / 9.2E" (il valore vero resta esatto). */
    static String shortNumber(long v) {
        String s = String.valueOf(v);
        if (s.length() <= FIELD_DIGITS) {
            return s;
        }
        String units = "KMBTQE";
        long u = 1000L;
        int i = 0;
        while (i < units.length() - 1 && v / u >= 1000L) {
            u *= 1000L;
            i++;
        }
        long whole = v / u;
        long tenth = (v % u) / (u / 10);
        return whole + "." + tenth + units.charAt(i);
    }

    /** Valore nel campo "num": cifre (font normale) se stanno nel riquadro, altrimenti la forma breve in tiny; il valore vero e' nel tooltip. */
    void numberInField(GuiTitle g, String popup, long value) {
        if (String.valueOf(value).length() <= FIELD_DIGITS) {
            digitsInField(g, popup, "num", String.valueOf(value), "num");
            return;
        }
        int[] r = GnCmdLayout.rect(popup, "num");
        tinyC2(g, shortNumber(value), 2 * r[0] + r[2], GnCmdLayout.row(popup, "numt"), r[2] - 6, WHITE, SH_TITLE);
    }

    public void qty(Player p, QtySpec q) {
        drawQty(p, q, 1L, 1);
    }

    private void drawQty(Player p, QtySpec q, long qty, int var) {
        boolean vr = q.variants > 0;
        String pop = vr ? "qtyvar" : "qty";
        GuiTitle g = new GuiTitle(plugin);
        q.bg.draw.accept(g);
        GnUi.glyph(g, "cp." + pop);
        title(g, pop, "QUANTITA");
        tinyC2(g, q.name, 189, GnCmdLayout.row(pop, "nome"), 124, DARK, null);
        tinyC2(g, vr ? var + "/" + q.variants : "SENZA LIMITE", 189, GnCmdLayout.row(pop, "sub"), 118, DARK, null);
        numberInField(g, pop, qty);
        H h = holder(g, q.bg);
        Runnable back = () -> leave(h, q.onBack);
        bind(h, pop, "x", "&cindietro", "&eclicca per tornare agli oggetti", back);
        bind(h, pop, "back", "&cindietro", "&eclicca per tornare agli oggetti", back);
        bind(h, pop, "info", "&einformazioni", List.of("&7scegli quanti ne vuoi (nessun limite)", "&7poi premi prendi"), null);
        // +1/-1/+10/-10 NON chiudono e NON consegnano mai: ridisegnano il popup col nuovo numero (solo PRENDI consegna)
        bind(h, pop, "m10", "&c-10", null, () -> drawQty(p, q, Math.max(1L, qty - 10), var));
        bind(h, pop, "m1", "&c-1", null, () -> drawQty(p, q, Math.max(1L, qty - 1), var));
        bind(h, pop, "p1", "&a+1", null, () -> drawQty(p, q, Math.min(q.max, addSat(qty, 1)), var));
        bind(h, pop, "p10", "&a+10", null, () -> drawQty(p, q, Math.min(q.max, addSat(qty, 10)), var));
        bind(h, pop, "num", "&f" + qty, List.of("&7da 1 senza limite", "", "&eclicca per scrivere il numero"),
                () -> drawWrite(p, q.bg, 1, q.max, String.valueOf(qty), v -> drawQty(p, q, v, var), () -> drawQty(p, q, qty, var)));
        if (vr) {
            bind(h, pop, "la", "&7variante precedente", "&e" + var + "/" + q.variants, () -> drawQty(p, q, qty, var <= 1 ? q.variants : var - 1));
            bind(h, pop, "ra", "&7variante successiva", "&e" + var + "/" + q.variants, () -> drawQty(p, q, qty, var >= q.variants ? 1 : var + 1));
        }
        ItemStack shown = q.item.apply(var).clone();
        shown.setAmount(1);
        for (int s : GnCmdLayout.slots(pop, "item")) {
            h.inv.setItem(s, shown);
        }
        bind(h, pop, "ok", "&aprendi", "&eclicca per prenderne &f" + qty, () -> leave(h, () -> {
            ItemStack give = q.item.apply(var).clone();
            q.onTake.accept(give, qty);
        }));
        show(p, h);
    }

    // ------------------------------------------------------------------ prova (/bm guitest <nome>)

    /** Apre un popup con dati finti sopra il profilo di chi lo chiama: serve a verificare grafica e posizioni nel client vero. */
    public void test(Player p, String name) {
        UserProfileGui up = plugin.getUserProfile();
        Consumer<GuiTitle> bg = new UserProfileGui.ProfileBg(up, p.getUniqueId(), UserProfileGui.PAGE_MAIN);
        switch (name) {
            case "ban", "mute", "warn", "ban0", "mute0", "warn0", "warn4" -> {   // 0 = nessuna sanzione / nessun warn, warn4 = warn al massimo
                SanctView v = new SanctView();
                String base = name.replaceAll("[0-9]", "");
                boolean none = name.endsWith("0");
                v.kind = base.toUpperCase(Locale.ROOT);
                v.bg = bgOf(bg);
                v.status = () -> base.equals("warn") ? "" : none ? "NESSUN " + v.kind + " ATTIVO" : "ATTIVO 12 GIORNI";
                v.remainingMs = () -> none ? 0L : 12 * DAY_MS;
                v.warns = () -> name.equals("warn0") ? 0 : name.equals("warn4") ? 4 : 3;
                v.add = () -> {   // come nel gioco vero: la scelta regola si apre SOPRA il popup sanzioni (CONFERMA di AGGIUNGI)
                    List<Rules.Rule> fake = new ArrayList<>();
                    for (int i = 0; i < 40; i++) {
                        fake.add(new Rules.Rule((i / 8 + 1) + "." + (i % 8 + 1), "Regola di prova " + (i + 1), "", Rules.Type.BAN,
                                (i + 1) * DAY_MS, null, "test", 0L, null, "", 0L));
                    }
                    ruleList(p, bg, v.kind, fake, r -> GuiMsg.send(plugin, p, "&7test: " + name + " regola " + r.code()), () -> p.closeInventory());
                };
                v.remove = () -> GuiMsg.send(plugin, p, "&7test: rimuovi " + name);
                v.reduce = ms -> GuiMsg.send(plugin, p, "&7test: riduci " + name + " di " + ms + " ms");
                v.history = () -> GuiMsg.send(plugin, p, "&7test: cronologia");
                v.back = () -> p.closeInventory();
                sanctions(p, v);
            }
            case "regole" -> {
                List<Rules.Rule> rules = new ArrayList<>();
                for (int i = 0; i < 40; i++) {
                    rules.add(new Rules.Rule((i / 8 + 1) + "." + (i % 8 + 1), "Regola di prova " + (i + 1), "", Rules.Type.BAN,
                            (i + 1) * DAY_MS, null, "test", 0L, null, "", 0L));
                }
                ruleList(p, bg, "BAN", rules, r -> GuiMsg.send(plugin, p, "&7test: regola " + r.code()), () -> p.closeInventory());
            }
            case "comandi", "ridotto", "cmd5", "cmdstam", "cmdset", "cmdsolo", "liv", "colpo", "passv", "dailyv" -> {
                CmdSpec sp = new CmdSpec();
                sp.bg = bgOf(bg);
                sp.title = "STANDARDBALL";   // titolo lungo: deve stare intero nella barra (abbreviato se serve)
                sp.status = "ORA 1070/1070";   // 2.3.0: come nel gioco (potenziamenti con massimo): la riga deve restare visibile anche dopo AGGIUNGI / RIMUOVI / IMPOSTA
                sp.cmds = name.equals("comandi") ? KNOWN : CMD_POPS.get(name);
                UserProfilePowers ui = plugin.getProfileUi();
                sp.onBack = () -> p.closeInventory();
                sp.onPick = cmd -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (cmd.equals("give") || cmd.equals("remove") || cmd.equals("set")) {
                        ui.askNumber(p, "test", cmdName(cmd) + " STANDARD 1070/1070", 1, 1070,
                                v -> GuiMsg.send(plugin, p, "&7test: " + cmd + " " + v), () -> { });
                    } else {
                        ui.confirm(p, (cmd.equals("full") ? "Portare al massimo" : cmd.equals("infinite") ? "Rendere infinito" : "Azzerare")
                                + " standard di " + p.getName() + "?", null, () -> GuiMsg.send(plugin, p, "&7test: " + cmd), () -> { });
                    }
                });
                commands(p, sp);
            }
            case "toast-alto-err", "toast-alto-ok", "toast-alto-warn", "toast-alto-info", "toast-alto-lungo", "toast-basso-err", "toast-basso-lungo" -> {
                // 2.3.0 prova del TOAST: popup comandi + un messaggio dopo 1 secondo (alto / basso = config gui-toast.posizione, solo in memoria)
                String[] t = name.split("-");
                plugin.getConfig().set("gui-toast.posizione", t[1]);
                CmdSpec sp = new CmdSpec();
                sp.bg = bgOf(bg);
                sp.title = "STANDARDBALL";
                sp.status = "ORA 1070/1070";
                sp.cmds = CMD_POPS.get("ridotto");
                sp.onBack = () -> p.closeInventory();
                sp.onPick = cmd -> { };
                commands(p, sp);
                String msg = switch (t[2]) {
                    case "err" -> "&cNon hai il permesso per questa azione.";
                    case "ok" -> "&aRank VIP assegnato a " + p.getName() + ".";
                    case "warn" -> "&eAttenzione: il grado e' gia' attivo.";
                    case "lungo" -> "&cImpossibile completare l'azione: il player e' offline e i dati salvati non sono ancora stati letti, riprova tra qualche istante oppure controlla la cronologia.";
                    default -> "&7Messaggio di prova del toast.";
                };
                Bukkit.getScheduler().runTaskLater(plugin, () -> GuiMsg.send(plugin, p, msg), 20L);
            }
            case "alert-err", "alert-ok", "alert-warn", "alert-info" -> {   // senza GUI: action bar con icona (deve essere a colori naturali)
                p.closeInventory();
                String type = switch (name) {
                    case "alert-err" -> "error";
                    case "alert-ok" -> "success";
                    case "alert-warn" -> "warning";
                    default -> "info";
                };
                Bukkit.getScheduler().runTaskLater(plugin, () -> plugin.feedback(p, type, null, "Messaggio di prova dell'avviso.", false), 10L);
            }
            case "ordine", "ordinepass" -> plugin.getRewards().testOrdine(p, name.equals("ordine") ? "broken" : "pass");   // 10 livelli raggiunti, nessuno ritirato (ordine dei ritiri)
            case "gradovip", "gradomvp", "gradodeluxe", "gradoelite", "gradoroyal", "gradonessuno" -> {   // dà il grado vero a chi lo chiama e apre il suo profilo pagina 2
                String g = name.substring(5);
                SpecialRanks.of(plugin).setVip(p.getUniqueId(), g.equals("nessuno") ? null : g, 0);
                plugin.getUserProfile().open(p, p.getUniqueId(), UserProfileGui.PAGE_RANKS);
            }
            case "qty", "qtyvar" -> plugin.getItemsGui().testQty(p, name.equals("qtyvar"));
            default -> {
                if (!plugin.getProfilePopups().test(p, name)) {
                    GuiMsg.send(plugin, p, "&7popup di prova: ban mute warn ban0 mute0 warn0 warn4 regole ordine ordinepass gradovip gradomvp gradodeluxe gradoelite gradoroyal gradonessuno comandi ridotto cmd5 cmdstam cmdset cmdsolo liv colpo passv dailyv toast-alto-err toast-basso-err alert-err qty qtyvar " + String.join(" ", ProfilePopups.TESTS));
                }
            }
        }
    }
}
