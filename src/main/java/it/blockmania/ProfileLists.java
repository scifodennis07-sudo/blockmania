package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Popup lista della cronologia del profilo (movimenti, sanzioni, acquisti), sistema nuovo velo + popup + overlay (CmdPopups, popup "cronolista"
 * di tools/popup_griglia.py): griglia 7x3 di celle-slot (oggetti veri o icone), X e INDIETRO, tasto blu FILTRO (sinistro = filtro precedente,
 * destro = successivo, shift+destro = cerca), frecce pagina in basso con N/M. Le icone delle righe sono i glifi gia' nel pack (font ico_r1..3).
 * Non e' live: i dati sono quelli del momento dell'apertura (o del cambio filtro / pagina).
 */
public final class ProfileLists {

    /** Una riga: item (nome/lore, cliccabile ma invisibile se icon >= 0) e indice dell'icona custom nel titolo (-1 = nessuna: si vede l'item). */
    public record Row(ItemStack item, int icon) {
        public Row(ItemStack item) {
            this(item, -1);
        }
    }

    public record Filter(String label, String key) {}

    private static final String POP = "cronolista";
    /** Icone custom (U+E300 + indice), font minecraft:ico_r1..3 (uno per riga della griglia: ascent -23/-41/-59 nel pack). */
    private static final char ICON_BASE = '\ue300';
    private static final String ICON_FONT_PREFIX = "ico_r";
    private static final int ICON_ADVANCE = 17;
    /** Bordo sinistro dello slot (colonna c = slot % 9) a x_img = ICON_X0 + ICON_STEP * c; riga = slot / 9 (1..3). */
    private static final int ICON_X0 = 15;
    private static final int ICON_STEP = 18;
    private static final String[] ICON_NAMES = {"warn", "mute", "ban", "mine", "shop", "ticket", "reward", "upgrade", "items", "staff", "other", "sanction"};
    private static final int PER_PAGE = 21;

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static final class Session {
        Player staff;
        String title;
        List<Filter> filters;
        Function<String, List<Row>> rowsFor;
        CmdPopups.Bg bg;
        Runnable onBack;
        int filterIdx;
        int page;
        List<Row> rows = new ArrayList<>();
        /** Filtro avanzato (shift+destro sul filtro): testo cercato in nome e lore delle voci; vale finche' la lista resta aperta. */
        String search;
    }

    private final BlockMania plugin;

    public ProfileLists(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  API
    // ------------------------------------------------------------------

    public void open(Player staff, String title, List<Filter> filters, Function<String, List<Row>> rowsFor,
                     Consumer<GuiTitle> background, Runnable onBack) {
        List<Filter> all = new ArrayList<>();
        if (filters == null || filters.isEmpty() || !"".equals(filters.get(0).key())) {
            all.add(new Filter("Tutti", ""));
        }
        if (filters != null) {
            all.addAll(filters);
        }
        Session s = new Session();
        s.staff = staff;
        s.title = title == null ? "" : title;
        s.filters = all;
        s.rowsFor = rowsFor;
        s.bg = plugin.getCmdPopups().bgOf(background);
        s.onBack = onBack;
        show(s, 0, 0);
    }

    public void openMovements(Player staff, UUID target, Consumer<GuiTitle> background, Runnable back) {
        List<Filter> f = new ArrayList<>();
        for (MovementLog.Type t : MovementLog.Type.values()) {
            f.add(new Filter(t.label(), t.name()));
        }
        open(staff, "cronologia movimenti", f, key -> movementRows(target, key), background, back);
    }

    public void openSanctions(Player staff, UUID target, Consumer<GuiTitle> background, Runnable back) {
        List<Filter> f = List.of(new Filter("Warn", "WARN"), new Filter("Mute", "MUTE"), new Filter("Ban", "BAN"));
        open(staff, "cronologia sanzioni", f, key -> sanctionRows(target, key), background, back);
    }

    public void openPurchases(Player staff, UUID target, Consumer<GuiTitle> background, Runnable back) {
        open(staff, "cronologia acquisti", List.of(),
                key -> List.of(new Row(item(Material.BARRIER, "&7nessun acquisto", List.of("&7stato: &8in arrivo")))),
                background, back);
    }

    // ------------------------------------------------------------------
    //  Dati
    // ------------------------------------------------------------------

    private List<Row> movementRows(UUID target, String key) {
        MovementLog log = plugin.getMovements();
        List<Row> out = new ArrayList<>();
        if (log == null) {
            return out;
        }
        MovementLog.Type type = null;
        if (key != null && !key.isEmpty()) {
            try {
                type = MovementLog.Type.valueOf(key);
            } catch (IllegalArgumentException ex) {
                type = null;
            }
        }
        List<MovementLog.Entry> list = log.list(target, type);
        if (list == null) {
            return out;
        }
        for (MovementLog.Entry e : list) {
            Material m = Material.matchMaterial(e.type().icon());
            List<String> lore = new ArrayList<>();
            lore.add("&7quando: &f" + date(e.ts()));
            for (String line : wrap(clean(e.text()), LoreWrap.LIMIT)) {
                lore.add("&f" + line);
            }
            out.add(new Row(item(m == null ? Material.PAPER : m, "&e" + e.type().label(), lore),
                    iconIndex(e.type().name())));
        }
        return out;
    }

    private List<Row> sanctionRows(UUID target, String key) {
        SanctionManager sm = plugin.getSanctions();
        List<Row> out = new ArrayList<>();
        if (sm == null) {
            return out;
        }
        List<SanctionManager.Entry> all = new ArrayList<>();
        for (SanctionManager.Kind k : SanctionManager.Kind.values()) {
            if (key != null && !key.isEmpty() && !k.name().equals(key)) {
                continue;
            }
            List<SanctionManager.Entry> l = sm.history(target, k);
            if (l != null) {
                all.addAll(l);
            }
        }
        all.sort(Comparator.comparingLong(SanctionManager.Entry::time).reversed());
        for (SanctionManager.Entry e : all) {
            out.add(new Row(sanctionItem(e), iconIndex(e.kind().name())));
        }
        return out;
    }

    private ItemStack sanctionItem(SanctionManager.Entry e) {
        String action = e.action() == null ? "" : e.action().toUpperCase(java.util.Locale.ROOT);
        Material mat;
        String color;
        String label;
        switch (action) {
            case "ADD" -> { mat = Material.RED_DYE; color = "&c"; label = "aggiunto"; }
            case "AUTO_BAN" -> { mat = Material.PURPLE_DYE; color = "&5"; label = "ban automatico (4 warn)"; }
            case "EXTEND" -> { mat = Material.ORANGE_DYE; color = "&6"; label = "ban esteso (4 warn)"; }
            case "REDUCE" -> { mat = Material.YELLOW_DYE; color = "&e"; label = "ridotto"; }
            case "REMOVE" -> { mat = Material.LIME_DYE; color = "&a"; label = "rimosso"; }
            case "UNBAN" -> { mat = Material.GREEN_DYE; color = "&a"; label = "sban"; }
            case "RESET" -> { mat = Material.LIGHT_BLUE_DYE; color = "&b"; label = "azzerato"; }
            default -> { mat = Material.PAPER; color = "&7"; label = action.toLowerCase(java.util.Locale.ROOT); }
        }
        String kind = e.kind().name().toLowerCase(java.util.Locale.ROOT);
        List<String> lore = new ArrayList<>();
        lore.add("&7azione: &f" + label);
        lore.add("&7da: &f" + (e.byName() == null || e.byName().isBlank() ? "sistema" : clean(e.byName())));
        lore.add("&7quando: &f" + date(e.time()));
        if (e.durationMs() > 0) {
            lore.add("REDUCE".equals(action) ? "&7ridotto di: &f" : "EXTEND".equals(action) ? "&7esteso di: &f" : "&7durata: &f" + duration(e.durationMs()));
        }
        String why = SanctionManager.reasonText(e);
        if (!why.isBlank()) {
            lore.add("&7motivo: &f" + clean(why));
        }
        String staffMsg = SanctionManager.staffNote(e);
        if (!staffMsg.isBlank()) {
            lore.add("&7nota: &f" + staffMsg);   // codici & tradotti in colore dal chiamante
        }
        return item(mat, color + kind + " &7- " + color + label, lore);
    }

    // ------------------------------------------------------------------
    //  Disegno
    // ------------------------------------------------------------------

    private void show(Session s, int filterIdx, int page) {
        s.filterIdx = Math.max(0, Math.min(filterIdx, s.filters.size() - 1));
        List<Row> rows = null;
        try {
            rows = s.rowsFor == null ? null : s.rowsFor.apply(s.filters.get(s.filterIdx).key());
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("ProfileLists: errore nel caricare le righe: " + ex);
        }
        s.rows = rows == null ? new ArrayList<>() : rows;
        if (s.search != null && !s.search.isBlank()) {
            String q = s.search.toLowerCase(java.util.Locale.ROOT);
            List<Row> kept = new ArrayList<>();
            for (Row r : s.rows) {
                if (r != null && plainOf(r.item()).contains(q)) {
                    kept.add(r);
                }
            }
            s.rows = kept;
        }
        redraw(s, page);
    }

    /** Nome e lore della voce in testo semplice minuscolo (per il filtro avanzato). */
    private static String plainOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return "";
        }
        var ser = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        StringBuilder sb = new StringBuilder();
        ItemMeta m = it.getItemMeta();
        if (m.displayName() != null) {
            sb.append(ser.serialize(m.displayName())).append(' ');
        }
        if (m.lore() != null) {
            for (net.kyori.adventure.text.Component c : m.lore()) {
                sb.append(ser.serialize(c)).append(' ');
            }
        }
        return untinyAll(sb.toString()).toLowerCase(java.util.Locale.ROOT);
    }

    /** Il testo delle lore puo' essere in tiny text: lo si riporta a lettere normali per la ricerca. */
    private static String untinyAll(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            sb.append(Tiny.untiny(s.charAt(i)));
        }
        return sb.toString();
    }

    private void redraw(Session s, int page) {
        int pages = pageCount(s.rows.size());
        s.page = Math.max(0, Math.min(page, pages - 1));
        CmdPopups cp = plugin.getCmdPopups();
        GuiTitle g = new GuiTitle(plugin);
        s.bg.draw.accept(g);
        GnUi.glyph(g, "cp." + POP);
        drawIcons(g, s);
        cp.title(g, POP, s.filters.get(s.filterIdx).label(), 84);
        cp.pageNumber(g, POP, "pag", (s.page + 1) + "/" + pages);
        CmdPopups.H h = cp.holder(g, s.bg);
        Runnable back = () -> {
            if (s.onBack != null) {
                s.onBack.run();
            } else {
                s.staff.closeInventory();
            }
        };
        String backName = s.onBack != null ? "&cindietro" : "&cchiudi";
        cp.bind(h, POP, "x", backName, "&eclicca per tornare indietro", () -> cp.leave(h, back));
        cp.bind(h, POP, "back", backName, "&eclicca per tornare indietro", () -> cp.leave(h, back));
        List<String> fl = new ArrayList<>();
        for (int i = 0; i < s.filters.size(); i++) {
            fl.add(i == s.filterIdx ? "&a» " + s.filters.get(i).label() : "&8" + s.filters.get(i).label());
        }
        if (s.search != null && !s.search.isBlank()) {
            fl.add("&7cerca: &f" + s.search);
        }
        fl.add("");
        fl.add(s.filters.size() > 1 ? "&esinistro su &8| &edestro giù &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca" : "&f" + KeyIcons.SHIFT_RIGHT + "&e cerca");
        cp.bindTyped(h, POP, "filtro", "&bfiltra per", fl, ct -> filterClick(s, h, ct));
        cp.bind(h, POP, "prev", "&7pagina precedente", "&eclicca per scorrere", () -> redraw(s, s.page - 1));
        cp.bind(h, POP, "pagbar", "&7pagina " + (s.page + 1), "&7usa le frecce per scorrere", null);
        cp.bind(h, POP, "next", "&7pagina successiva", "&eclicca per scorrere", () -> redraw(s, s.page + 1));
        if (s.rows.isEmpty()) {
            for (int sl : GnCmdLayout.slots(POP, "item10")) {
                h.inv.setItem(sl, pane("&7nessuna voce", List.of()));
            }
        }
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = s.page * PER_PAGE + i;
            if (idx >= s.rows.size()) {
                break;
            }
            Row r = s.rows.get(idx);
            if (r != null && r.item() != null) {
                for (int sl : GnCmdLayout.slots(POP, "item" + i)) {
                    h.inv.setItem(sl, r.icon() >= 0 ? invisible(r.item()) : r.item().clone());
                }
            }
        }
        cp.show(s.staff, h);
    }

    private void filterClick(Session s, CmdPopups.H h, ClickType fc) {
        Player p = s.staff;
        if (fc == ClickType.SHIFT_RIGHT) {
            // shift + destro = filtro avanzato: testo da cercare (vuoto = toglie la ricerca); resta finche' la lista e' aperta
            h.chosen = true;
            final int fi = s.filterIdx;
            plugin.getProfileUi().askText(p, "cerca nella lista (testo o nick, vuoto = tutto)", "CERCA",
                    s.search == null ? "" : s.search, txt -> {
                        s.search = txt == null || txt.isBlank() ? null : txt.trim();
                        Bukkit.getScheduler().runTask(plugin, () -> show(s, fi, 0));
                    }, () -> Bukkit.getScheduler().runTask(plugin, () -> show(s, fi, s.page)));
            return;
        }
        if (s.filters.size() > 1 && (fc.isLeftClick() || fc.isRightClick())) {
            // sinistro = filtro precedente (su), destro = filtro successivo (giu')
            int n = s.filters.size();
            int next = fc.isLeftClick() ? (s.filterIdx - 1 + n) % n : (s.filterIdx + 1) % n;
            h.chosen = true;
            show(s, next, 0);
        }
    }

    private static int pageCount(int n) {
        return Math.max(1, (n + PER_PAGE - 1) / PER_PAGE);
    }

    /** Indice dell'icona dal nome (warn, mine, ...), -1 se sconosciuto. */
    static int iconIndex(String name) {
        if (name == null) {
            return -1;
        }
        String n = name.toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < ICON_NAMES.length; i++) {
            if (ICON_NAMES[i].equals(n)) {
                return i;
            }
        }
        return -1;
    }

    /** Icone delle righe della pagina corrente, disegnate nel titolo sopra la cella (font per riga; cursore reale: x immagine = x titolo + 15). */
    private void drawIcons(GuiTitle g, Session s) {
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = s.page * PER_PAGE + i;
            if (idx >= s.rows.size()) {
                break;
            }
            Row r = s.rows.get(idx);
            if (r == null || r.icon() < 0 || r.icon() >= ICON_NAMES.length) {
                continue;
            }
            int slot = 10 + (i / 7) * 9 + (i % 7);
            int row = slot / 9;
            int col = slot % 9;
            net.kyori.adventure.text.Component glyph = net.kyori.adventure.text.Component.text(String.valueOf((char) (ICON_BASE + r.icon())))
                    .font(net.kyori.adventure.key.Key.key("minecraft", ICON_FONT_PREFIX + row))
                    .color(net.kyori.adventure.text.format.TextColor.color(0xFFFFFF))
                    .shadowColor(net.kyori.adventure.text.format.ShadowColor.none())
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false);
            g.atComponent(ICON_X0 + ICON_STEP * col + GnUi.IMG, glyph, ICON_ADVANCE);
        }
    }

    // ------------------------------------------------------------------
    //  Item e testi
    // ------------------------------------------------------------------

    private ItemStack pane(String name, List<String> lore) {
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
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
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

    private ItemStack item(Material m, String name, List<String> lore) {
        ItemStack stack = new ItemStack(m);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(plugin.text(name));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String line : lore) {
            l.add(plugin.text(line));
        }
        meta.lore(l);
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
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

    private static String date(long ms) {
        return DATE.format(Instant.ofEpochMilli(ms).atZone(ROME));
    }

    private static String duration(long ms) {
        if (SanctionMath.isPermanent(ms)) {
            return "PERMANENTE";
        }
        long s = ms / 1000;
        long d = s / 86400;
        long h = (s % 86400) / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("g ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (sb.length() == 0 || (d == 0 && h == 0 && m == 0 && sec > 0)) sb.append(sec).append("s");
        return sb.toString().trim();
    }
}
