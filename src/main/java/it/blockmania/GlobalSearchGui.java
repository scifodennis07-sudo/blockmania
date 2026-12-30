package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * GUI STAFF di Global Search. Menu (cornice del DEPOSITO, slot veri): COPIE (lista duplicati), TOP (classifica), TOLTI (sequestri),
 * slot oggetto + CERCA. Le liste sono popup "cronolista" (velo + popup, come la cronologia del profilo) con filtro e ricerca
 * (shift+destro sul filtro); i risultati hanno le azioni sequestra / elimina con popup di conferma sopra il popup.
 * Comandi: /gsearch [cerca | codice X | duplicati | classifica | sequestri | scansiona].
 * La grafica nuova (docs/proposte/globalsearch del pack) NON e' collegata: finche' Dennis non la approva si usa la cornice del deposito.
 */
public final class GlobalSearchGui implements Listener, CommandExecutor, TabCompleter {

    private static final int SIZE = 54;
    private static final int PER_PAGE = 21;
    private static final String POP = "cronolista";
    private static final int SLOT_PROBE = 37;
    private static final int[] SEARCH_SLOTS = {39, 40, 41, 42, 43};

    static final class MainHolder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    record GRow(ItemStack item, Consumer<ClickType> click) {
    }

    record GFilter(String label, String key) {
    }

    private static final class Lst {
        Player staff;
        String title;
        List<GFilter> filters;
        Function<String, List<GRow>> rowsFor;
        CmdPopups.Bg bg;
        Runnable onBack;
        int filterIdx;
        int page;
        List<GRow> rows = new ArrayList<>();
        String search;
    }

    private final BlockMania plugin;
    private final GlobalSearch gs;
    private final Map<UUID, ItemStack> probe = new HashMap<>();

    public GlobalSearchGui(BlockMania plugin, GlobalSearch gs) {
        this.plugin = plugin;
        this.gs = gs;
    }

    // ------------------------------------------------------------------ comando

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!gs.isStaff(sender)) {
            GuiMsg.send(plugin, sender, gs.t("no-permesso"));
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("scansiona") || sub.equals("scan")) {
            int[] r = gs.runCensus(true);
            GuiMsg.send(plugin, sender, gs.t("scansione-fatta", "codici", String.valueOf(r[0]), "nuovi", String.valueOf(r[1]), "attivi", String.valueOf(r[2])));
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(gs.t("solo-gioco"));
            return true;
        }
        switch (sub) {
            case "" -> openMain(p);
            case "cerca", "search" -> searchHand(p);
            case "codice", "code" -> {
                if (args.length < 2) {
                    GuiMsg.send(plugin, p, gs.t("uso"));
                } else {
                    openResult(p, args[1].toUpperCase(Locale.ROOT), () -> openMain(p));
                }
            }
            case "duplicati", "dup" -> openDups(p, null, () -> openMain(p));
            case "classifica", "top" -> openRanking(p, () -> openMain(p));
            case "sequestri" -> openSeized(p, () -> openMain(p));
            case "vista", "view" -> {
                Boolean on = gs.toggleView(p);
                GuiMsg.send(plugin, p, on == null ? gs.t("vista-non-attiva") : gs.t(on ? "vista-on" : "vista-off"));
            }
            default -> GuiMsg.send(plugin, p, gs.t("uso"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("cerca", "codice", "duplicati", "classifica", "sequestri", "scansiona", "vista")) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private void searchHand(Player p) {
        ItemStack it = p.getInventory().getItemInMainHand();
        if (it.getType().isAir()) {
            GuiMsg.send(plugin, p, gs.t("nessun-oggetto"));
            return;
        }
        search(p, it, () -> openMain(p));
    }

    private void search(Player p, ItemStack it, Runnable back) {
        String code = gs.codeOf(it);
        if (code == null && p.getInventory().getItemInMainHand().equals(it)) {
            // oggetto del plugin precedente a Global Search: gli do' il codice adesso (solo pezzi singoli) cosi' si puo' cercare
            code = gs.stampHeld(p);
            if (code != null) {
                GuiMsg.send(plugin, p, gs.t("senza-codice-plugin", "codice", code));
            }
        }
        if (code == null && gs.isUncodedStack(it)) {
            GuiMsg.send(plugin, p, gs.t("senza-codice-pila", "n", String.valueOf(it.getAmount())));
            return;
        }
        if (code == null) {
            GuiMsg.send(plugin, p, gs.t("senza-codice"));
            return;
        }
        openResult(p, code, back);
    }

    // ------------------------------------------------------------------ menu principale

    private ItemStack pane(String name, List<String> lore) {
        Material m = Material.matchMaterial(plugin.getConfig().getString("deposito.invisible.material", "GLASS_PANE"));
        ItemStack stack = new ItemStack(m == null || !m.isItem() ? Material.GLASS_PANE : m);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("deposito.invisible.cmd", plugin.getConfig().getInt("items-gui.invisible.cmd", 999)));
        if (name == null) {
            meta.setHideTooltip(true);
        } else {
            meta.displayName(plugin.text(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> lines = new ArrayList<>();
                for (String l : lore) {
                    lines.add(plugin.text(l));
                }
                meta.lore(lines);
            }
        }
        LoreWrap.fix(meta);
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack icon(Material m, String name, List<String> lore) {
        ItemStack stack = new ItemStack(m);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(plugin.text(name));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(plugin.text(l));
        }
        meta.lore(lines);
        LoreWrap.fix(meta);
        stack.setItemMeta(meta);
        return stack;
    }

    private Component mainTitle() {
        GuiTitle t = new GuiTitle(plugin);
        t.at(GnUi.IMG, "&f" + VaultGlyphs.BASE, VaultGlyphs.FONT, VaultGlyphs.BASE_ADV);
        t.atComponent(t.cursor(), Component.empty(), -7);
        UpgradeManager.barTitle(plugin, t, "GLOBAL SEARCH", "SEARCH");
        return t.build();
    }

    /** Sfondo dei popup aperti dal menu: la cornice del deposito (cursore reale). */
    private Consumer<GuiTitle> mainBg() {
        return g -> {
            g.at(GnUi.IMG, "&f" + VaultGlyphs.BASE, VaultGlyphs.FONT, VaultGlyphs.BASE_ADV);
            UserProfilePowers.invVariant(g, UserProfilePowers.INV_NONE);
        };
    }

    public void openMain(Player p) {
        MainHolder h = new MainHolder();
        h.inv = Bukkit.createInventory(h, SIZE, mainTitle());
        ItemStack blank = pane(null, List.of());
        for (int i = 0; i < SIZE; i++) {
            h.inv.setItem(i, blank);
        }
        ItemStack close = pane("&cchiudi", List.of());
        h.inv.setItem(0, close);
        h.inv.setItem(1, close);
        ItemStack bar = pane("&fglobal search", List.of("&7duplicati attivi: &f" + gs.activeDups()));
        for (int i = 2; i <= 6; i++) {
            h.inv.setItem(i, bar);
        }
        ItemStack info = pane("&6informazioni", List.of("&7metti un oggetto nello slot e premi CERCA", "&7oppure: &f/gsearch cerca &7con l'oggetto in mano",
                "&7ultima scansione: &f" + GlobalSearch.since(gs.lastCensusAt())));
        h.inv.setItem(7, info);
        h.inv.setItem(8, info);
        int[][] zones = {{9, 10, 11, 18, 19, 20}, {12, 13, 14, 21, 22, 23}, {15, 16, 17, 24, 25, 26}};
        String[] names = {"&ccopie (duplicati)", "&etop duplicati", "&9oggetti tolti"};
        List<List<String>> lores = List.of(
                List.of("&7tutti i duplicati in circolazione", "&7attivi: &f" + gs.activeDups(), "", "&eclicca per aprire"),
                List.of("&7chi ha piu' duplicati addosso", "", "&eclicca per aprire"),
                List.of("&7sequestrati ed eliminati dallo staff", "", "&eclicca per aprire"));
        Material[] mats = {Material.RED_DYE, Material.GOLD_INGOT, Material.ENDER_CHEST};
        for (int z = 0; z < 3; z++) {
            ItemStack blankBtn = pane(names[z], lores.get(z));
            for (int s : zones[z]) {
                h.inv.setItem(s, blankBtn);
            }
            h.inv.setItem(zones[z][1], icon(mats[z], names[z], lores.get(z)));
        }
        drawProbe(h.inv, p);
        ItemStack go = pane("&acerca", List.of("&7cerca l'oggetto nello slot", "", "&eclicca per cercare"));
        for (int s : SEARCH_SLOTS) {
            h.inv.setItem(s, go);
        }
        h.inv.setItem(40, icon(Material.SPYGLASS, "&acerca", List.of("&7cerca l'oggetto nello slot", "", "&eclicca per cercare")));
        p.openInventory(h.inv);
    }

    private void drawProbe(Inventory inv, Player p) {
        ItemStack pr = probe.get(p.getUniqueId());
        if (pr == null) {
            inv.setItem(SLOT_PROBE, pane("&7slot oggetto", List.of("&7clicca qui con un oggetto sul cursore", "&7oppure clicca un oggetto del tuo inventario")));
        } else {
            ItemStack show = pr.clone();
            show.setAmount(1);
            inv.setItem(SLOT_PROBE, show);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof MainHolder h)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (e.getClickedInventory() != h.inv) {
            ItemStack it = e.getCurrentItem();
            if (it != null && !it.getType().isAir()) {
                probe.put(p.getUniqueId(), it.clone());
                drawProbe(h.inv, p);
                GuiMsg.send(plugin, p, gs.t("gui-slot-ok"));
            }
            return;
        }
        int s = e.getRawSlot();
        ClickType ct = e.getClick();
        if (s == 0 || s == 1) {
            p.closeInventory();
        } else if (s == SLOT_PROBE) {
            ItemStack cur = e.getCursor();
            if (cur != null && !cur.getType().isAir()) {
                probe.put(p.getUniqueId(), cur.clone());
            } else if (ct.isRightClick()) {
                probe.remove(p.getUniqueId());
            }
            drawProbe(h.inv, p);
        } else if (inZone(s, 9, 18)) {
            Bukkit.getScheduler().runTask(plugin, () -> openDups(p, null, () -> openMain(p)));
        } else if (inZone(s, 12, 21)) {
            Bukkit.getScheduler().runTask(plugin, () -> openRanking(p, () -> openMain(p)));
        } else if (inZone(s, 15, 24)) {
            Bukkit.getScheduler().runTask(plugin, () -> openSeized(p, () -> openMain(p)));
        } else {
            for (int x : SEARCH_SLOTS) {
                if (x == s) {
                    ItemStack pr = probe.get(p.getUniqueId());
                    if (pr == null) {
                        GuiMsg.send(plugin, p, gs.t("gui-metti-oggetto"));
                    } else {
                        Bukkit.getScheduler().runTask(plugin, () -> search(p, pr, () -> openMain(p)));
                    }
                    return;
                }
            }
        }
    }

    private static boolean inZone(int s, int first, int second) {
        int c = s % 9;
        int r = s / 9;
        int fc = first % 9;
        int fr = first / 9;
        return c >= fc && c < fc + 3 && (r == fr || r == fr + 1) && s >= 9 && s <= 26;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MainHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        probe.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ liste

    private ItemStack shown(ItemStack base, String name, List<String> lore) {
        ItemStack st = gs.withoutMarks(base);   // senza codice/duplicato: la vista staff sui pacchetti non deve riscriverlo una seconda volta
        st.setAmount(1);
        ItemMeta m = st.getItemMeta();
        m.displayName(plugin.text(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(plugin.text(s));
        }
        m.lore(l);
        LoreWrap.fix(m);
        st.setItemMeta(m);
        return st;
    }

    private Material iconOf(String tipo) {
        return switch (tipo == null ? "" : tipo) {
            case GlobalSearch.LANCIAPALLE -> Material.CROSSBOW;
            case GlobalSearch.CHIAVE -> Material.TRIPWIRE_HOOK;
            case GlobalSearch.BUONO -> Material.PAPER;
            case GlobalSearch.ASSEGNO -> Material.MAP;
            case GlobalSearch.BACCHETTA -> Material.STICK;
            case GlobalSearch.MACCHINETTA -> Material.FEATHER;
            case GlobalSearch.BLOCCO -> Material.NOTE_BLOCK;
            case GlobalSearch.MUNIZIONE -> Material.SNOWBALL;
            case GlobalSearch.OGGETTO -> Material.PAPER;
            default -> Material.BARRIER;
        };
    }

    /** Icona di una riga: per il lanciapalle usa il suo vero oggetto (bastone + modello del pack), non una balestra. */
    private ItemStack iconStack(String tipo, String name, List<String> lore) {
        if (GlobalSearch.LANCIAPALLE.equals(tipo)) {
            LauncherItem li = plugin.getItem("lanciapalle");
            if (li == null && !plugin.getItems().isEmpty()) {
                li = plugin.getItems().values().iterator().next();
            }
            if (li != null) {
                ItemStack st = icon(li.material(), name, lore);
                if (li.customModelData() != null) {
                    ItemMeta m = st.getItemMeta();
                    m.setCustomModelData(li.customModelData());
                    st.setItemMeta(m);
                }
                return st;
            }
        }
        return icon(iconOf(tipo), name, lore);
    }

    private String dupLabel() {
        return plugin.getConfig().getString("globalsearch.etichetta-duplicato", "&4&l[&c&lDUPLICATO&4&l]");
    }

    private void openList(Player p, String title, List<GFilter> filters, Function<String, List<GRow>> rows, Runnable back, String search) {
        Lst s = new Lst();
        s.staff = p;
        s.title = title;
        s.filters = filters;
        s.rowsFor = rows;
        s.bg = plugin.getCmdPopups().bgOf(mainBg());
        s.onBack = back;
        s.search = search;
        showList(s, 0, 0);
    }

    private void showList(Lst s, int filterIdx, int page) {
        s.filterIdx = Math.max(0, Math.min(filterIdx, s.filters.size() - 1));
        List<GRow> rows = null;
        try {
            rows = s.rowsFor.apply(s.filters.get(s.filterIdx).key());
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("GlobalSearch: errore nel preparare la lista: " + ex);
        }
        s.rows = rows == null ? new ArrayList<>() : rows;
        if (s.search != null && !s.search.isBlank()) {
            String q = s.search.toLowerCase(Locale.ROOT);
            List<GRow> kept = new ArrayList<>();
            for (GRow r : s.rows) {
                if (r != null && textOf(r.item()).contains(q)) {
                    kept.add(r);
                }
            }
            s.rows = kept;
        }
        redraw(s, page);
    }

    private String textOf(ItemStack it) {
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
            for (Component c : m.lore()) {
                sb.append(ser.serialize(c)).append(' ');
            }
        }
        StringBuilder out = new StringBuilder(sb.length());
        for (int i = 0; i < sb.length(); i++) {
            out.append(Tiny.untiny(sb.charAt(i)));
        }
        return out.toString().toLowerCase(Locale.ROOT);
    }

    private static int pageCount(int n) {
        return Math.max(1, (n + PER_PAGE - 1) / PER_PAGE);
    }

    /** Disegno della lista nel titolo (anche come sfondo di un popup aperto sopra). */
    private void layer(GuiTitle g, Lst s) {
        CmdPopups cp = plugin.getCmdPopups();
        s.bg.draw.accept(g);
        GnUi.glyph(g, "cp." + POP);
        cp.title(g, POP, s.filters.get(s.filterIdx).label(), 84);
        cp.pageNumber(g, POP, "pag", (s.page + 1) + "/" + pageCount(s.rows.size()));
    }

    /** Sfondo per un popup sopra la lista (conferma): la lista intera, scurita. */
    private CmdPopups.Bg overList(Lst s) {
        return plugin.getCmdPopups().bgOf(g -> layer(g, s));
    }

    private void redraw(Lst s, int page) {
        int pages = pageCount(s.rows.size());
        s.page = Math.max(0, Math.min(page, pages - 1));
        CmdPopups cp = plugin.getCmdPopups();
        GuiTitle g = new GuiTitle(plugin);
        layer(g, s);
        CmdPopups.H h = cp.holder(g, s.bg);
        Runnable back = () -> {
            if (s.onBack != null) {
                s.onBack.run();
            } else {
                s.staff.closeInventory();
            }
        };
        cp.bind(h, POP, "x", "&cindietro", "&eclicca per tornare indietro", () -> cp.leave(h, back));
        List<String> fl = new ArrayList<>();
        for (int i = 0; i < s.filters.size(); i++) {
            fl.add(i == s.filterIdx ? "&a» " + s.filters.get(i).label() : "&8" + s.filters.get(i).label());
        }
        if (s.search != null && !s.search.isBlank()) {
            fl.add("&7cerca: &f" + s.search);
        }
        fl.add("");
        fl.add("&esinistro su &8| &edestro giù &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca");
        cp.bindTyped(h, POP, "filtro", "&bfiltra per", fl, ct -> filterClick(s, h, ct));
        cp.bind(h, POP, "prev", "&7pagina precedente", "&eclicca per scorrere", () -> redraw(s, s.page - 1));
        cp.bind(h, POP, "next", "&7pagina successiva", "&eclicca per scorrere", () -> redraw(s, s.page + 1));
        if (s.rows.isEmpty()) {
            for (int sl : GnCmdLayout.slots(POP, "item10")) {
                h.inv.setItem(sl, pane("&7" + gs.t("gui-vuota"), List.of()));
            }
        }
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = s.page * PER_PAGE + i;
            if (idx >= s.rows.size()) {
                break;
            }
            GRow r = s.rows.get(idx);
            if (r == null || r.item() == null) {
                continue;
            }
            for (int sl : GnCmdLayout.slots(POP, "item" + i)) {
                h.inv.setItem(sl, r.item().clone());
                if (r.click() != null) {
                    final Consumer<ClickType> act = r.click();
                    h.typed.put(sl, ct -> {
                        h.chosen = true;
                        act.accept(ct);
                    });
                }
            }
        }
        cp.show(s.staff, h);
    }

    private void filterClick(Lst s, CmdPopups.H h, ClickType fc) {
        Player p = s.staff;
        if (fc == ClickType.SHIFT_RIGHT) {
            h.chosen = true;
            final int fi = s.filterIdx;
            plugin.getProfileUi().askText(p, "cerca nella lista (testo o nick, vuoto = tutto)", "CERCA",
                    s.search == null ? "" : s.search, txt -> {
                        s.search = txt == null || txt.isBlank() ? null : txt.trim();
                        Bukkit.getScheduler().runTask(plugin, () -> showList(s, fi, 0));
                    }, () -> Bukkit.getScheduler().runTask(plugin, () -> showList(s, fi, s.page)));
            return;
        }
        if (s.filters.size() > 1 && (fc.isLeftClick() || fc.isRightClick())) {
            int n = s.filters.size();
            int next = fc.isLeftClick() ? (s.filterIdx - 1 + n) % n : (s.filterIdx + 1) % n;
            h.chosen = true;
            showList(s, next, 0);
        }
    }

    // ------------------------------------------------------------------ (a) lista duplicati

    public void openDups(Player p, String search, Runnable back) {
        List<GFilter> f = List.of(new GFilter("Attivi", ""), new GFilter("Lanciapalle", GlobalSearch.LANCIAPALLE), new GFilter("Chiavi", GlobalSearch.CHIAVE),
                new GFilter("Buoni", GlobalSearch.BUONO), new GFilter("Assegni", GlobalSearch.ASSEGNO), new GFilter("Altri", "ALTRI"), new GFilter("Risolti", "RIS"));
        gs.runCensus(false);
        Runnable again = () -> openDups(p, search, back);
        openList(p, "duplicati", f, key -> {
            List<GRow> rows = new ArrayList<>();
            boolean res = key.equals("RIS");
            for (GsStore.Dup d : gs.dups(res ? "" : key, !res)) {
                if (res && "ATTIVO".equals(d.stato)) {
                    continue;
                }
                GsStore.Rec r = gs.store().rec(d.code);
                List<String> lore = new ArrayList<>();
                lore.add(gs.dupLore(r, d.n));
                lore.add("&7codice: &f" + d.code);
                lore.add("&7stato: &f" + d.stato.toLowerCase(Locale.ROOT));
                lore.add("&7in possesso di: &f" + (d.holderNome.isEmpty() ? "nessun player" : d.holderNome));
                lore.add("&7dove: &f" + d.posDesc);
                lore.add("&7li' da: &f" + GlobalSearch.since(d.posSince));
                lore.add("&7rilevato il: &f" + GlobalSearch.date(d.ts));
                lore.add("");
                lore.add("&eclicca per aprire storia e posizioni");
                final String code = d.code;
                rows.add(new GRow(iconStack(d.tipo, dupLabel() + " &f" + d.nome, lore), ct -> openResult(p, code, again)));
            }
            return rows;
        }, back, search);
    }

    // ------------------------------------------------------------------ classifica

    public void openRanking(Player p, Runnable back) {
        gs.runCensus(false);
        Runnable again = () -> openRanking(p, back);
        openList(p, "classifica", List.of(new GFilter("Duplicati addosso", "")), key -> {
            List<GRow> rows = new ArrayList<>();
            int pos = 1;
            for (GlobalSearch.RankRow r : gs.ranking()) {
                List<Component> lore = new ArrayList<>();
                lore.add(plugin.text("&7duplicati nell'inventario: &c" + r.inventory()));
                lore.add(plugin.text("&7in enderchest / deposito: &e" + r.ender()));
                lore.add(plugin.text(""));
                lore.add(plugin.text("&eclicca per vedere i suoi duplicati"));
                ItemStack head = Heads.head2d(r.id(), true, plugin.text("&f#" + pos + " " + r.name()), lore);
                final String nick = r.name();
                rows.add(new GRow(head, ct -> openDups(p, nick, again)));
                pos++;
            }
            return rows;
        }, back, null);
    }

    // ------------------------------------------------------------------ sequestri

    public void openSeized(Player p, Runnable back) {
        Runnable again = () -> openSeized(p, back);
        List<GFilter> f = List.of(new GFilter("Sequestrati", "SEQUESTRATO"), new GFilter("Eliminati", "ELIMINATO"), new GFilter("Rilasciati", "RILASCIATO"));
        openList(p, "oggetti tolti", f, key -> {
            List<GRow> rows = new ArrayList<>();
            for (int i = gs.store().seqs.size() - 1; i >= 0; i--) {
                GsStore.Seq q = gs.store().seqs.get(i);
                if (!q.stato.equals(key)) {
                    continue;
                }
                ItemStack base = gs.seizedItem(q);
                if (base == null) {
                    base = new ItemStack(Material.BARRIER);
                }
                List<String> lore = new ArrayList<>();
                lore.add("&7codice: &f" + q.code);
                lore.add("&7tolto a: &f" + q.holderNome);
                lore.add("&7da: &f" + q.staff + " &7il &f" + GlobalSearch.date(q.ts));
                if (!q.motivo.isEmpty()) {
                    lore.add("&7motivo: &f" + q.motivo);
                }
                Consumer<ClickType> click = null;
                if (q.stato.equals("SEQUESTRATO")) {
                    lore.add("");
                    lore.add("&eclicca per ripristinarlo nel tuo inventario");
                    final GsStore.Seq fq = q;
                    click = ct -> plugin.getCmdPopups().confirm(p, plugin.getCmdPopups().bgOf(mainBg()), "RIPRISTINA",
                            "Ripristinare " + fq.nome + " nel tuo inventario?", () -> {
                                gs.restore(p, fq);
                                again.run();
                            }, again);
                }
                rows.add(new GRow(shown(base, "&f" + q.nome, lore), click));
            }
            return rows;
        }, back, null);
    }

    // ------------------------------------------------------------------ (b) risultato della ricerca

    public void openResult(Player p, String code, Runnable back) {
        GsStore.Rec r = gs.store().rec(code);
        if (r == null) {
            GuiMsg.send(plugin, p, gs.t("codice-sconosciuto", "codice", code));
            return;
        }
        gs.runCensus(true);
        r = gs.store().rec(code);
        // riassunto in chat (utile anche col comando)
        List<GlobalSearch.Sighting> sights = gs.sightings(code);
        p.sendMessage(plugin.text(gs.t("risultato-titolo", "nome", r.nome, "codice", code)));
        p.sendMessage(plugin.text(gs.t("risultato-stato", "stato", r.stato.toLowerCase(Locale.ROOT), "copie", String.valueOf(sights.size()), "dup", String.valueOf(r.dupCount))));
        if (sights.isEmpty()) {
            p.sendMessage(plugin.text(gs.t("risultato-nessuna")));
        }
        for (GlobalSearch.Sighting s : sights) {
            p.sendMessage(plugin.text(gs.t("risultato-posizione", "dove", s.loc.where, "da", GlobalSearch.since(r.posSince))));
        }
        final GsStore.Rec rec = r;
        Runnable again = () -> openResult(p, code, back);
        List<GFilter> f = List.of(new GFilter("Posizioni", "pos"), new GFilter("Storia", "storia"));
        Lst[] holder = new Lst[1];
        openList(p, "ricerca", f, key -> key.equals("pos") ? positionRows(p, rec, again, holder) : historyRows(rec), back, null);
    }

    private List<GRow> positionRows(Player p, GsStore.Rec r, Runnable again, Lst[] holder) {
        List<GRow> rows = new ArrayList<>();
        List<String> head = new ArrayList<>();
        head.add("&7codice: &f" + r.code);
        head.add("&7tipo: &f" + r.tipo);
        head.add("&7stato: &f" + r.stato.toLowerCase(Locale.ROOT));
        head.add("&7creato il: &f" + GlobalSearch.date(r.creato) + " &7da &f" + r.creatoDa);
        head.add("&7origine: &f" + r.origine);
        head.add("&7duplicati finora: &f" + r.dupCount);
        rows.add(new GRow(icon(Material.PAPER, "&f" + r.nome, head), null));
        for (GlobalSearch.Sighting s : gs.sightings(r.code)) {
            List<String> lore = new ArrayList<>();
            if (s.dupN > 0) {
                lore.add(gs.dupLore(r, s.dupN));
            } else {
                lore.add("&aoriginale (posizione registrata)");
            }
            lore.add("&7dove: &f" + s.loc.where);
            lore.add("&7li' da: &f" + (s.dupN > 0 ? "-" : GlobalSearch.since(r.posSince)));
            lore.add("");
            lore.add("&esinistro: sequestra &8| &edestro: elimina");
            String name = (s.dupN > 0 ? dupLabel() + " " : "&a") + "&f" + r.nome;
            final GlobalSearch.Sighting fs = s;
            rows.add(new GRow(shown(s.item, name, lore), ct -> confirmAct(p, r, fs, ct.isRightClick(), again)));
        }
        return rows;
    }

    private List<GRow> historyRows(GsStore.Rec r) {
        List<GRow> rows = new ArrayList<>();
        List<GsStore.Event> ev = new ArrayList<>(gs.store().eventsOf(r.code));
        for (int i = ev.size() - 1; i >= 0; i--) {
            GsStore.Event e = ev.get(i);
            Material m = switch (e.tipo()) {
                case "CREATO", "CODICE_ASSEGNATO" -> Material.NETHER_STAR;
                case "CONSEGNA" -> Material.CHEST;
                case "USATO" -> Material.REDSTONE;
                case "SPOSTATO" -> Material.ARROW;
                case "SCAMBIO" -> Material.EMERALD;
                case "BUTTATO" -> Material.DROPPER;
                case "RACCOLTO" -> Material.HOPPER;
                case "DUPLICATO", "COPIA_CREATIVA" -> Material.RED_DYE;
                case "SEQUESTRATO" -> Material.ENDER_CHEST;
                case "ELIMINATO" -> Material.LAVA_BUCKET;
                case "ACQUISTO" -> Material.GOLD_NUGGET;
                default -> Material.BOOK;
            };
            List<String> lore = new ArrayList<>();
            lore.add("&7quando: &f" + GlobalSearch.date(e.ts()));
            if (!e.attoreNome().isEmpty()) {
                lore.add("&7da: &f" + e.attoreNome());
            }
            for (String line : wrap(e.dettaglio(), 34)) {
                lore.add("&f" + line);
            }
            rows.add(new GRow(icon(m, "&e" + e.tipo().toLowerCase(Locale.ROOT).replace('_', ' '), lore), null));
        }
        return rows;
    }

    private static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : (text == null ? "" : text).split("\\s+")) {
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

    /** Conferma (popup sopra il popup della lista): sequestro o eliminazione di una copia. */
    private void confirmAct(Player p, GsStore.Rec r, GlobalSearch.Sighting s, boolean delete, Runnable again) {
        String who = s.loc.holderName.isEmpty() ? s.loc.where : s.loc.holderName;
        String what = s.dupN > 0 ? "la copia " + s.dupN : "l'originale";
        String text = (delete ? "Eliminare " : "Sequestrare ") + what + " di " + r.nome + " a " + who + "?";
        String key = s.loc.key;
        // sfondo = la lista dei risultati (ridisegnata); si ricostruisce una sessione leggera con le stesse righe
        Lst under = new Lst();
        under.staff = p;
        under.filters = List.of(new GFilter("Posizioni", "pos"));
        under.rows = new ArrayList<>();
        under.bg = plugin.getCmdPopups().bgOf(mainBg());
        plugin.getCmdPopups().confirm(p, overList(under), delete ? "ELIMINA" : "SEQUESTRA", text, () -> {
            if (!p.isOnline() || !gs.isStaff(p)) {
                return;
            }
            gs.act(p, r.code, key, delete, delete ? "eliminata dalla ricerca" : "sequestrata dalla ricerca");
            again.run();
        }, again);
    }
}
