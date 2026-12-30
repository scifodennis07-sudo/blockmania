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
    private final Map<UUID, String[]> goTarget = new HashMap<>();
    private final GsWatch watch;

    public GlobalSearchGui(BlockMania plugin, GlobalSearch gs) {
        this.plugin = plugin;
        this.gs = gs;
        this.watch = new GsWatch(plugin.getDataFolder(), plugin.getLogger());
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
            case "trovati" -> openMain(p, true);
            case "confisca" -> confiscaCmd(p, args);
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
            for (String s : List.of("cerca", "codice", "duplicati", "trovati", "confisca", "classifica", "sequestri", "scansiona", "vista")) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    /** /gsearch confisca [codice]: sempre disponibile. Senza codice usa l'oggetto in mano. Confisca la prima copia trovata (non quella che hai tu). */
    private void confiscaCmd(Player p, String[] args) {
        String code = args.length > 1 ? args[1].toUpperCase(Locale.ROOT) : gs.codeOf(p.getInventory().getItemInMainHand());
        if (code == null) {
            GuiMsg.send(plugin, p, "&7Uso: &f/gsearch confisca <CODICE> &7(oppure con l'oggetto in mano)");
            return;
        }
        GsStore.Rec r = gs.store().rec(code);
        if (r == null) {
            GuiMsg.send(plugin, p, gs.t("codice-sconosciuto", "codice", code));
            return;
        }
        gs.runCensus(true);
        for (GlobalSearch.Sighting s : gs.sightings(code)) {
            if (s.loc.holder != null && s.loc.holder.equals(p.getUniqueId())) {
                continue;
            }
            confisca(p, r, s, () -> { });
            return;
        }
        GuiMsg.send(plugin, p, "&7Nessuna copia da confiscare: " + r.nome + " non è in giro (o ce l'hai già tu).");
    }

    private void searchHand(Player p) {
        ItemStack it = p.getInventory().getItemInMainHand();
        if (it.getType().isAir()) {
            GuiMsg.send(plugin, p, gs.t("nessun-oggetto"));
            return;
        }
        if (gs.codeOf(it) == null && !gs.isUncodedStack(it) && gs.stampHeld(p) != null) {
            it = p.getInventory().getItemInMainHand();   // oggetto del plugin precedente a Global Search: ora ha il codice
        }
        addToList(p, it);
        openMain(p, false);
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

    // ------------------------------------------------------------------ menu principale (2.3.1: popup "gscerca")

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

    /** Sfondo dei popup aperti dal menu: la cornice del deposito (cursore reale). */
    private Consumer<GuiTitle> mainBg() {
        return g -> {
            g.at(GnUi.IMG, "&f" + VaultGlyphs.BASE, VaultGlyphs.FONT, VaultGlyphs.BASE_ADV);
            UserProfilePowers.invVariant(g, UserProfilePowers.INV_NONE);
        };
    }

    public void openMain(Player p) {
        openMain(p, false);
    }

    /** Popup centrato: DUPLICATI / TOLTI in alto, 3x7 celle (oggetti da cercare, oppure TROVATI), CERCA e TROVATI in basso. */
    public void openMain(Player p, boolean found) {
        final String pop = "gscerca";
        CmdPopups cp = plugin.getCmdPopups();
        CmdPopups.Bg bg = cp.bgOf(mainBg());
        GuiTitle g = new GuiTitle(plugin);
        bg.draw.accept(g);
        GnUi.glyph(g, "cp." + pop);
        if (found) {
            GnUi.glyph(g, "cpo." + pop + ".trovati");
        }
        cp.title(g, pop, found ? "TROVATI" : "GLOBAL SEARCH", 84);
        CmdPopups.H h = cp.holder(g, bg);
        Runnable same = () -> openMain(p, found);
        cp.bind(h, pop, "x", "&cchiudi", "&eclicca per chiudere", () -> cp.leave(h, p::closeInventory));
        cp.bind(h, pop, "info", "&6informazioni", List.of("&7CERCA: gli oggetti da cercare", "&7  clicca un oggetto del tuo inventario per aggiungerlo",
                "&7  (oppure &f/gsearch cerca &7con l'oggetto in mano)", "&7TROVATI: quelli già confiscati o ritrovati", "&7L'elenco è uno solo, condiviso dallo staff:",
                "&7togliendo un oggetto sparisce da entrambe le sezioni", "&7ultima scansione: &f" + GlobalSearch.since(gs.lastCensusAt())), null);
        cp.bind(h, pop, "dup", "&cduplicati", List.of("&7tutti i duplicati in circolazione", "&7attivi: &f" + gs.activeDups(), "", "&eclicca per aprire"),
                () -> cp.leave(h, () -> openDups(p, null, same)));
        cp.bind(h, pop, "tolti", "&9oggetti tolti", List.of("&7confiscati, sequestrati ed eliminati dallo staff", "", "&eclicca per aprire"),
                () -> cp.leave(h, () -> openSeized(p, same)));
        cp.bind(h, pop, "cerca", "&bcerca", List.of("&7cerca tutti gli oggetti dell'elenco", "&7e dice chi li ha e dove", "", "&eclicca per cercare"),
                () -> cp.leave(h, () -> runSearch(p)));
        cp.bind(h, pop, "trovati", found ? "&atrovati &7(aperti)" : "&atrovati", List.of("&7gli oggetti già ritrovati o confiscati", "&7restano qui finché non li togli", "",
                found ? "&eclicca per tornare a CERCA" : "&eclicca per vederli"), () -> cp.leave(h, () -> openMain(p, !found)));
        h.onBottom = it -> {
            h.chosen = true;
            addToList(p, it);
            openMain(p, false);
        };
        List<GsWatch.E> rows = watch.view(found);
        for (int i = 0; i < GsWatch.MAX; i++) {
            int[] slots = GnCmdLayout.slots(pop, "item" + i);
            if (i >= rows.size()) {
                for (int sl : slots) {
                    h.inv.setItem(sl, pane(i == 0 ? "&7" + (found ? "nessun oggetto trovato" : "elenco vuoto") : "&7slot libero",
                            i == 0 && !found ? List.of("&7clicca un oggetto del tuo inventario", "&7per aggiungerlo all'elenco") : List.of()));
                }
                continue;
            }
            GsWatch.E e = rows.get(i);
            ItemStack base = e.item();
            if (base == null) {
                base = new ItemStack(Material.BARRIER);
            }
            List<String> lore = new ArrayList<>();
            lore.add("&7codice: &f" + e.code);
            if (e.trovato) {
                lore.add("&atrovato: &f" + (e.dove.isEmpty() ? "-" : e.dove));
                lore.add("&7da: &f" + e.chi + " &7il &f" + GlobalSearch.date(e.ts));
            } else {
                List<GlobalSearch.Sighting> sg = gs.sightings(e.code);
                lore.add(sg.isEmpty() ? "&7non trovato nell'ultima scansione" : "&7copie viste: &f" + sg.size());
                for (int k = 0; k < Math.min(3, sg.size()); k++) {
                    lore.add("&7- &f" + sg.get(k).loc.where);
                }
            }
            lore.add("");
            if (found) {
                lore.add("&eclicca: ELIMINA DEFINITIVAMENTE (dal tuo inventario)");
            } else {
                lore.add("&eclicca: posizioni, confisca, vai");
            }
            lore.add("&eshift+clic: togli dall'elenco");
            ItemStack icon = shown(base, (e.trovato ? "&a" : "&f") + e.nome, lore);
            for (int sl : slots) {
                h.inv.setItem(sl, icon.clone());
                h.typed.put(sl, ct -> {
                    h.chosen = true;
                    if (ct.isShiftClick()) {
                        watch.remove(e.code);
                        GuiMsg.send(plugin, p, "&7Tolto dall'elenco: &f" + e.nome);
                        openMain(p, found);
                    } else if (found) {
                        confirmDelete(p, e, same);
                    } else {
                        openResult(p, e.code, same);
                    }
                });
            }
        }
        cp.show(p, h);
    }

    /** Aggiunge un oggetto (con codice Global Search) all'elenco condiviso. */
    private void addToList(Player p, ItemStack it) {
        String code = gs.codeOf(it);
        if (code == null && gs.isUncodedStack(it)) {
            GuiMsg.send(plugin, p, gs.t("senza-codice-pila", "n", String.valueOf(it.getAmount())));
            return;
        }
        if (code == null) {
            GuiMsg.send(plugin, p, gs.t("senza-codice"));
            return;
        }
        GsStore.Rec r = gs.store().rec(code);
        String nome = r != null ? r.nome : textName(it);
        ItemStack icon = gs.withoutMarks(it);
        icon.setAmount(1);
        if (watch.add(code, nome, icon, p.getName()) == null) {
            GuiMsg.send(plugin, p, "&cL'elenco è pieno (" + GsWatch.MAX + " oggetti): togline qualcuno (shift+clic).");
        } else {
            GuiMsg.send(plugin, p, "&aAggiunto all'elenco: &f" + nome);
        }
    }

    private String textName(ItemStack it) {
        if (it.hasItemMeta() && it.getItemMeta().displayName() != null) {
            return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName());
        }
        return it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** Tasto CERCA: scansione nuova, riassunto in chat per ogni oggetto dell'elenco, poi la vista CERCA col dettaglio nelle celle. */
    private void runSearch(Player p) {
        gs.runCensus(true);
        int n = 0;
        for (GsWatch.E e : watch.view(false)) {
            if (e.trovato) {
                continue;
            }
            n++;
            List<GlobalSearch.Sighting> sg = gs.sightings(e.code);
            if (sg.isEmpty()) {
                p.sendMessage(plugin.text("&e" + e.nome + " &7(" + e.code + "): &cnon trovato"));
            }
            for (GlobalSearch.Sighting s : sg) {
                p.sendMessage(plugin.text("&e" + e.nome + " &7(" + e.code + "): &f" + s.loc.where));
            }
        }
        if (n == 0) {
            GuiMsg.send(plugin, p, "&7Niente da cercare: aggiungi oggetti all'elenco.");
        }
        openMain(p, false);
    }

    private void confirmDelete(Player p, GsWatch.E e, Runnable again) {
        plugin.getCmdPopups().confirm(p, plugin.getCmdPopups().bgOf(mainBg()), "ELIMINA", "Eliminare DEFINITIVAMENTE " + e.nome + " dal tuo inventario?", () -> {
            if (!p.isOnline() || !gs.isStaff(p)) {
                return;
            }
            if (gs.deleteHeld(p, e.code)) {
                watch.remove(e.code);
                GuiMsg.send(plugin, p, "&cEliminato definitivamente: &f" + e.nome);
            } else {
                GuiMsg.send(plugin, p, "&cNon hai quell'oggetto nel tuo inventario: confiscalo prima.");
            }
            again.run();
        }, again);
    }

    /** Confisca: toglie l'oggetto da dov'e' (registro sequestri), lo mette nel TUO inventario e lo sposta tra i TROVATI con la posizione di prima. */
    private void confisca(Player p, GsStore.Rec r, GlobalSearch.Sighting s, Runnable again) {
        String dove = s.loc.where;
        ItemStack copia = s.item.clone();
        if (gs.act(p, r.code, s.loc.key, false, "confiscato dalla ricerca")) {
            for (int i = gs.store().seqs.size() - 1; i >= 0; i--) {
                GsStore.Seq q = gs.store().seqs.get(i);
                if (q.code.equals(r.code) && "SEQUESTRATO".equals(q.stato)) {
                    gs.restore(p, q);
                    break;
                }
            }
            ItemStack icon = gs.withoutMarks(copia);
            icon.setAmount(1);
            watch.markFound(r.code, r.nome, icon, dove, p.getName());
            GuiMsg.send(plugin, p, "&aConfiscato: &f" + r.nome + " &7(stava " + dove + "). Lo trovi tra i TROVATI.");
        }
        again.run();
    }

    private void vai(Player p, GsStore.Rec r, GlobalSearch.Sighting s) {
        if (s.loc.go == null) {
            GuiMsg.send(plugin, p, "&cPer questo tipo di posto (" + s.loc.where + ") non posso aprirlo: usa Confisca.");
            return;
        }
        goTarget.put(p.getUniqueId(), new String[]{r.code, s.loc.where, r.nome});
        s.loc.go.accept(p);
        GuiMsg.send(plugin, p, "&aSei arrivato: &f" + s.loc.where + "&a. Clicca l'oggetto per spostarlo tra i TROVATI.");
    }

    /** Dopo VAI: cliccando l'oggetto cercato (stesso codice) nell'inventario/contenitore aperto, lo si segna come TROVATO senza spostarlo. */
    @EventHandler
    public void onGoClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        String[] t = goTarget.get(p.getUniqueId());
        ItemStack cur = e.getCurrentItem();
        if (t == null || cur == null || cur.getType().isAir() || !t[0].equals(gs.codeOf(cur))) {
            return;
        }
        e.setCancelled(true);
        goTarget.remove(p.getUniqueId());
        ItemStack icon = gs.withoutMarks(cur);
        icon.setAmount(1);
        watch.markFound(t[0], t[2], icon, t[1], p.getName());
        GuiMsg.send(plugin, p, "&aSegnato come TROVATO: &f" + t[2] + " &7(" + t[1] + "). Aprilo da /gsearch > TROVATI.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        probe.remove(e.getPlayer().getUniqueId());
        goTarget.remove(e.getPlayer().getUniqueId());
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
                rows.add(new GRow(icon(iconOf(d.tipo), dupLabel() + " &f" + d.nome, lore), ct -> openResult(p, code, again)));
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
            lore.add("&eclic sinistro: CONFISCA (lo prendi nel tuo inventario)");
            lore.add(s.loc.go == null ? "&8destro: vai (non disponibile qui)" : "&eclic destro: VAI (apre il posto, ti porta lì se è un contenitore)");
            String name = (s.dupN > 0 ? dupLabel() + " " : "&a") + "&f" + r.nome;
            final GlobalSearch.Sighting fs = s;
            rows.add(new GRow(shown(s.item, name, lore), ct -> {
                if (ct.isRightClick()) {
                    vai(p, r, fs);
                } else {
                    plugin.getCmdPopups().confirm(p, plugin.getCmdPopups().bgOf(mainBg()), "CONFISCA",
                            "Confiscare " + r.nome + " (" + fs.loc.where + ") nel tuo inventario?", () -> {
                                if (p.isOnline() && gs.isStaff(p)) {
                                    confisca(p, r, fs, again);
                                }
                            }, again);
                }
            }));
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
