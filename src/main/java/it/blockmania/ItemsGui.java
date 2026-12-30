package it.blockmania;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * La GUI con tutti gli oggetti custom (/bm items): in alto le categorie, al centro gli oggetti
 * (clicca per riceverli), a destra le frecce per scorrere le pagine.
 */
public final class ItemsGui implements Listener {

    private static final String P = "items-gui.";
    private static final int SIZE = 54;

    // ---- pagina NOTE BLOCK disegnata con il font (PACK_V3.md, fase 2) ----
    // cosi' quando sopra si apre un popup i cubetti restano dietro e vengono scuriti insieme allo sfondo.
    /** Blocchi che hanno il cubetto nel pack (1..21): gli altri restano oggetti normali. */
    private static final int NB_GLYPHS = 21;
    /** Glifo del blocco N = U+E400 + (N-1), nei font items_r1..items_r4 (uno per riga della griglia). */
    private static final char NB_BASE = '\ue400';
    /** Ogni cubetto avanza di 17 pixel. */
    private static final int NB_ADVANCE = 17;
    /** Correzione dell'avanzamento: stessa degli altri testi delle GUI (centro 94, IMG -22 come Tickets). */
    private static final int IMG = -22;

    /** l1/l2 = le due righe della targhetta (tiny), num = numero dell'oggetto (per i segnaposto). */
    private record Entry(ItemStack give, ItemStack show, String l1, String l2, int num) {
    }

    /** G2: 12 schede (3 colonne x 4 righe) da 3 slot per pagina; scheda n = riga n/3, colonna n%3, slot dell'oggetto = 9 + 9*riga + 3*colonna. */
    private static final int CARDS = 12;
    /** Vecchio passo (36 per pagina): resta nel fondale scurito delle varianti. */
    private static final int OLD_PER = 36;

    private static int cardSlot(int n) {
        return 9 + 9 * (n / 3) + 3 * (n % 3);
    }

    /** Serve a riconoscere la nostra GUI tra tutti gli inventari. */
    public static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private int category;
        private int page;
        /** Pagina dei note block con i cubetti disegnati dal font. */
        private boolean glyphs;
        private final Map<Integer, String> actions = new HashMap<>();
        private final List<Entry> entries = new ArrayList<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final BlockMania plugin;

    public ItemsGui(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ---------- lettura del config ----------

    private List<Integer> slots(String name) {
        return plugin.getConfig().getIntegerList(P + "slots." + name);
    }

    private List<Map<?, ?>> categories() {
        return plugin.getConfig().getMapList(P + "categories");
    }

    private static String str(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    private static List<String> strings(Object value) {
        List<String> out = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object o : list) {
                out.add(String.valueOf(o));
            }
        } else if (value != null) {
            out.add(String.valueOf(value));
        }
        return out;
    }

    /** Legge una lista di numeri: [1, 2, 5] oppure un testo come "1-53, 60, 70-72". */
    private static List<Integer> numbers(Object value) {
        List<Integer> out = new ArrayList<>();
        List<String> parts = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object o : list) {
                parts.add(String.valueOf(o));
            }
        } else if (value != null) {
            parts.addAll(List.of(String.valueOf(value).split(",")));
        }
        for (String part : parts) {
            String p = part.trim();
            try {
                int dash = p.indexOf('-', 1);
                if (dash > 0) {
                    int from = Integer.parseInt(p.substring(0, dash).trim());
                    int to = Integer.parseInt(p.substring(dash + 1).trim());
                    for (int i = from; i <= to && out.size() < 5000; i++) {
                        out.add(i);
                    }
                } else if (!p.isEmpty()) {
                    out.add(Integer.parseInt(p));
                }
            } catch (NumberFormatException ignored) {
                // voce non valida: la salto
            }
        }
        return out;
    }

    // ---------- oggetti della GUI ----------

    private ItemStack invisible(String name, List<String> lore, String[] r) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        var c = plugin.getConfig();
        Material m = Material.matchMaterial(c.getString(P + "invisible.material", "GLASS_PANE"));
        ItemStack stack = new ItemStack(m == null || !m.isItem() ? Material.GLASS_PANE : m);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(c.getInt(P + "invisible.cmd", 999));
        meta.displayName(plugin.text(name, r));
        if (!lore.isEmpty()) {
            List<Component> lines = new ArrayList<>();
            for (String line : lore) {
                lines.add(plugin.text(line, r));
            }
            meta.lore(lines);
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private void put(Inventory inv, Holder holder, int slot, ItemStack item, String action) {
        if (slot < 0 || slot >= SIZE) {
            return;
        }
        inv.setItem(slot, item);
        if (action != null) {
            holder.actions.put(slot, action);
        }
    }

    /** Gli oggetti di una categoria: quello da dare e quello da mostrare (con il suggerimento nella lore). */
    private List<Entry> entries(Player player, Map<?, ?> category) {
        var c = plugin.getConfig();
        List<Entry> out = new ArrayList<>();
        String type = str(category.get("type"), "items").toLowerCase(Locale.ROOT);
        List<String> hint = c.getStringList(P + "item-lore");

        if (type.equals("blocks")) {
            List<String> blockHint = c.contains(P + "block-lore") ? c.getStringList(P + "block-lore") : hint;
            for (int n = 1; n <= plugin.getMaxBlock(); n++) {
                ItemStack give = plugin.createBlockItem(n);
                out.add(new Entry(give, withHint(give, blockHint), "NOTE", String.valueOf(n), n));
            }
            return out;
        }
        if (!type.equals("items")) {
            return out;
        }
        Material material = Material.matchMaterial(str(category.get("material"), "STICK"));
        if (material == null || !material.isItem()) {
            return out;
        }
        for (int cmd : numbers(category.get("cmds"))) {
            if (material == Material.GLASS_PANE && cmd >= 101 && cmd <= 332) {
                continue;   // i cubetti delle miniere ora sono disegnati dal font: questi modelli non esistono piu' nel pack
            }
            // 2.1.0: compaiono TUTTI i CMD della categoria, ognuno col suo numero ("CMD n"). Se quel modello e' un oggetto vero del plugin
            // (lanciapalle, assegno, piuma/macchinetta del negozio) si riceve l'oggetto FUNZIONANTE; altrimenti l'oggetto "nudo" con quel
            // modello (pannelli, icone, modelli senza funzione): serve a vederlo nel pack, non fa niente.
            ItemStack give = null;
            String l1 = null;
            for (LauncherItem li : plugin.getItems().values()) {
                boolean normal = li.material() == material && li.customModelData() != null && li.customModelData() == cmd;
                boolean aim = li.material() == material && li.aimModelData() != null && li.aimModelData() == cmd;
                if (normal || aim) {
                    give = plugin.createItem(li, player);
                    l1 = aim ? "MIRA" : "LANCIA";
                    break;
                }
            }
            if (give == null && material == Material.STICK) {
                String kind = plugin.getRewards().chequeKindForCmd(cmd);
                if (kind != null) {
                    give = plugin.getRewards().cheque(kind, 1);
                    l1 = switch (kind) {
                        case "standardball" -> "STANDARD";
                        case "doubleball" -> "DOUBLE";
                        case "ghostball" -> "GHOST";
                        case "explosionball" -> "EXPLOS";
                        case "blockcoin" -> "BCOIN";
                        case "power" -> "COLPO";
                        default -> kind.toUpperCase(Locale.ROOT);
                    };
                }
            }
            if (give == null && material == Material.FEATHER && plugin.getShops() != null) {
                String shop = plugin.getShops().typeForModel(material, cmd);
                if (shop != null) {
                    give = plugin.getShops().createShopItem(shop);
                    l1 = shop.equals("sell") ? "VENDITA" : shop.equals("explosionball") ? "EXPLOS" : shop.toUpperCase(Locale.ROOT);
                }
            }
            boolean real = give != null;
            if (give == null) {
                give = plain(material, cmd);
                l1 = switch (material) {
                    case STICK -> "STICK";
                    case FEATHER -> "PIUMA";
                    case SNOWBALL -> "PALLA";
                    case GLASS_PANE -> "PANNELLO";
                    default -> material.name();
                };
            }
            out.add(new Entry(give, withHint(give, hint, cmd, real), l1, "CMD " + cmd, cmd));
        }
        return out;
    }

    /** Oggetto "nudo" con solo il modello (CMD): nessuna funzione, nome col numero. */
    private ItemStack plain(Material material, int cmd) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(cmd);
        meta.displayName(plugin.text(plugin.getConfig().getString(P + "item-name", "&f%material% &8cmd &f%cmd%")
                .replace("%material%", plugin.tiny(material.name().toLowerCase(Locale.ROOT).replace('_', ' ')))
                .replace("%cmd%", String.valueOf(cmd))));
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack withHint(ItemStack give, List<String> hint) {
        return withHint(give, hint, -1, true);
    }

    /** cmd >= 0: aggiunge alla lore il numero CMD e se e' un oggetto vero del plugin o solo il modello. */
    private ItemStack withHint(ItemStack give, List<String> hint, int cmd, boolean real) {
        ItemStack show = give.clone();
        ItemMeta meta = show.getItemMeta();
        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        if (cmd >= 0) {
            lore.add(plugin.text("&8cmd &f" + cmd + (real ? "" : " &8(solo modello)")));
        }
        for (String line : hint) {
            lore.add(plugin.text(line));
        }
        meta.lore(lore);
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        show.setItemMeta(meta);
        return show;
    }

    private int perPage() {
        return CARDS;
    }

    // ---------- titolo ----------

    private Component title(int page, int pages, String categoryName, Holder holder) {
        var c = plugin.getConfig();
        GuiTitle t = new GuiTitle(plugin);
        // G2: fondo nuovo (glifo proprio, cursore reale), tasto categoria premuto, 12 schede (o segnaposto), poi testi tiny
        if (holder != null) {
            scene(t, holder);
        } else {
            GnUi.glyph(t, "items.base");
        }
        t.atComponent(t.cursor(), Component.empty(), -7);   // da qui il cursore e' 7 px indietro (convenzione IMG = -22)
        // nome della GUI centrato nella barra grigia in alto
        UpgradeManager.barTitle(plugin, t, categoryName == null || categoryName.isBlank() ? "OGGETTI"
                : "OGGETTI " + categoryName, "OGGETTI");
        String plain = (page + 1) + "/" + pages;
        String set = c.getString(P + "title.number.set", "main");
        String shadowSet = c.getString(P + "title.number.shadow-set", "main-shadow");
        int center = c.getInt(P + "title.number.center", 73);
        int start = center - GuiTitle.widthOf(plugin, set, plain) / 2;
        t.number(start, set, shadowSet, c.getBoolean(P + "title.number.shadow", true), plain,
                c.getString(P + "title.number.font", ""));
        drawBlockGlyphs(t, holder);
        return t.build();
    }

    /** Fondo, tasto categoria premuto, 12 schede (o segnaposto) e loro testi: tutto in convenzione "cursore reale" (IMG -15). */
    private void scene(GuiTitle t, Holder holder) {
        GnUi.glyph(t, "items.base");
        if (holder.category >= 0 && holder.category < 5) {
            GnUi.glyph(t, "items.cat_on_" + (holder.category + 1));
        }
        for (int n = 0; n < CARDS; n++) {
            int idx = holder.page * CARDS + n;
            GnUi.glyph(t, "items." + (idx < holder.entries.size() ? "card" : "vuota") + "_r" + (n / 3 + 1), 54 * (n % 3));
        }
        cardTexts(t, holder);
    }

    /** Sfondo del popup quantita': la GUI com'e' (schede, cubetti, pagina) + velo; il nome nella barra in alto resta non velato (finish). */
    private CmdPopups.Bg qtyBg(Holder holder) {
        var c = plugin.getConfig();
        java.util.function.Consumer<GuiTitle> draw = t -> {
            scene(t, holder);
            t.atComponent(t.cursor(), Component.empty(), -7);
            int pages = Math.max(1, (holder.entries.size() + perPage() - 1) / perPage());
            String plain = (holder.page + 1) + "/" + pages;
            String set = c.getString(P + "title.number.set", "main");
            String shadowSet = c.getString(P + "title.number.shadow-set", "main-shadow");
            int start = c.getInt(P + "title.number.center", 73) - GuiTitle.widthOf(plugin, set, plain) / 2;
            t.number(start, set, shadowSet, c.getBoolean(P + "title.number.shadow", true), plain,
                    c.getString(P + "title.number.font", ""));
            drawBlockGlyphs(t, holder);
            GnGlyphs.G v = GnGlyphs.get("items.velo");
            t.at(GnUi.IMG - 7, "&f" + v.ch(), v.font(), v.adv());   // con il cursore a -7 la x reale -15 e' -22
            t.atComponent(t.cursor(), Component.empty(), 7);        // di nuovo cursore reale per il popup
        };
        java.util.function.Consumer<GuiTitle> finish = t -> {
            t.atComponent(t.cursor(), Component.empty(), -7);
            String cat = holder.category >= 0 && holder.category < categories().size()
                    ? BlockMania.stripCodes(str(categories().get(holder.category).get("name"), "")) : "";
            UpgradeManager.barTitle(plugin, t, cat.isBlank() ? "OGGETTI" : "OGGETTI " + cat, "OGGETTI");
        };
        return new CmdPopups.Bg(draw, finish);
    }

    /** Tasto destro su una scheda: popup quantita' (con le frecce n/10 per i note block). */
    private void openQty(Player player, Holder holder, int index) {
        Entry e = holder.entries.get(index);
        List<Map<?, ?>> cats = categories();
        boolean blocks = !cats.isEmpty() && str(cats.get(holder.category).get("type"), "items").equalsIgnoreCase("blocks");
        CmdPopups.QtySpec q = new CmdPopups.QtySpec();
        q.bg = qtyBg(holder);
        String name;
        if (blocks) {
            name = "NOTE BLOCK " + e.num();
        } else {
            name = e.l2();   // 2.3.0: solo "CMD n", senza il nome dell'oggetto (il messaggio "Hai ricevuto" dice poi cosa e' arrivato)
        }
        q.name = name.toUpperCase(Locale.ROOT);
        q.variants = blocks ? 10 : 0;
        q.item = v -> blocks ? plugin.createBlockItem(e.num(), v) : e.give();
        q.onTake = (item, n) -> {
            giveMany(player, item, n);
            open(player, holder.category, holder.page);
        };
        q.onBack = () -> open(player, holder.category, holder.page);
        plugin.getCmdPopups().qty(player, q);
    }

    /** /bm guitest qty|qtyvar: apre il popup sulla scheda 12 della prima pagina (note block 12 o l'oggetto 12 della categoria). */
    public void testQty(Player player, boolean variants) {
        List<Map<?, ?>> cats = categories();
        int category = 0;
        for (int i = 0; i < cats.size(); i++) {
            boolean blocks = str(cats.get(i).get("type"), "items").equalsIgnoreCase("blocks");
            if (blocks == variants) {
                category = i;
                break;
            }
        }
        Holder holder = new Holder();
        holder.category = category;
        holder.page = 0;
        if (!cats.isEmpty()) {
            holder.entries.addAll(entries(player, cats.get(category)));
        }
        holder.glyphs = glyphMode(holder, cats);
        if (holder.entries.isEmpty()) {
            return;
        }
        openQty(player, holder, Math.min(11, holder.entries.size() - 1));
    }

    /** Righe della targhetta (tiny, 2 righe centrate): segnaposto = numero successivo in grigio. */
    private void cardTexts(GuiTitle t, Holder holder) {
        Entry last = holder.entries.isEmpty() ? null : holder.entries.get(holder.entries.size() - 1);
        for (int n = 0; n < CARDS; n++) {
            int idx = holder.page * CARDS + n;
            int top = 50 + 18 * (n / 3);
            int cx = 50 + 54 * (n % 3);
            String l1;
            String l2;
            boolean ph = idx >= holder.entries.size();
            if (!ph) {
                Entry e = holder.entries.get(idx);
                l1 = e.l1();
                l2 = e.l2();
            } else {
                if (last == null || !last.l1().equals("NOTE")) {
                    continue;   // i segnaposto continuano solo la numerazione dei note block
                }
                l1 = last.l1();
                l2 = String.valueOf(last.num() + (idx - holder.entries.size() + 1));
            }
            String col = ph ? "&#7F7F7F" : "&f";
            if (!ph && !l1.equals("NOTE")) {
                // 2.3.0: oggetti = una sola riga "CMD n" (niente nome oggetto), al centro della scheda
                GnUi.tinyShadow(plugin, t, l2, cx, top + 6, 34, col, GuiTitle.shadowCode(plugin));
                continue;
            }
            GnUi.tinyShadow(plugin, t, l1, cx, top + 3, 34, col, ph ? null : GuiTitle.shadowCode(plugin));
            GnUi.tinyShadow(plugin, t, l2, cx, top + 10, 34, col, ph ? null : GuiTitle.shadowCode(plugin));
        }
    }

    /** True se questa pagina disegna i cubetti dei note block con il font. */
    private boolean glyphMode(Holder holder, List<Map<?, ?>> cats) {
        if (!plugin.getConfig().getBoolean(P + "block-glyphs", true) || cats.isEmpty()) {
            return false;
        }
        return str(cats.get(holder.category).get("type"), "items").equalsIgnoreCase("blocks");
    }

    /** Numero del blocco disegnato con il font in questo slot della griglia (0 = nessuno: oggetto normale). */
    private int glyphBlock(Holder holder, int gridIndex) {
        if (!holder.glyphs) {
            return 0;
        }
        int index = holder.page * CARDS + gridIndex;
        if (index >= holder.entries.size() || index + 1 > NB_GLYPHS) {
            return 0;
        }
        return index + 1;
    }

    private void drawBlockGlyphs(GuiTitle t, Holder holder) {
        if (!holder.glyphs) {
            return;
        }
        for (int i = 0; i < CARDS; i++) {
            int block = glyphBlock(holder, i);
            int slot = cardSlot(i);
            int row = slot / 9;
            if (block <= 0 || row < 1 || row > 4) {
                continue;
            }
            int col = slot % 9;
            Component glyph = Component.text(String.valueOf((char) (NB_BASE + block - 1)))
                    .font(Key.key("minecraft", "items_r" + row))
                    .color(TextColor.color(0xFFFFFF))
                    .shadowColor(ShadowColor.none())
                    .decoration(TextDecoration.ITALIC, false);
            // bordo sinistro dello slot a x_img = 15 + 18*col
            t.atComponent(15 + 18 * col + IMG, glyph, NB_ADVANCE);
        }
    }

    /** Rettangolo (x0, y0, x1, y1, pixel immagine, ombra compresa) del popup delle varianti dei note block. */
    static final int[] VARIANTS_POPUP = {38, 44, 150, 133};
    /** Prima riga (pixel immagine) dei cubetti nella griglia e passo tra le righe. */
    private static final int NB_TOP = 51;
    private static final int NB_ROW_STEP = 18;
    private static final int NB_CELL = 16;

    /**
     * Sfondo SCURITO della lista dei note block, da scrivere DOPO il popup (che e' opaco) nel titolo di un popup
     * aperto da questa GUI: numero pagina e cubetti a font (1..21) scuriti (x0.6), saltando i cubetti che
     * cadrebbero dentro il rettangolo del popup (clip: x0, y0, x1, y1 in pixel immagine).
     * Le posizioni sono quelle del titolo normale (cursore dopo l'immagine 179 dichiarata, IMG = -22).
     */
    void drawDimmedBackdrop(GuiTitle t, int number, int[] clip) {
        var c = plugin.getConfig();
        int per = OLD_PER;
        int page = Math.max(0, (number - 1) / per);
        int pages = Math.max(1, (plugin.getMaxBlock() + per - 1) / per);
        // nome della lista nella barra grigia in alto: lo stesso di title() (testo e posizione), scurito come lo sfondo.
        // Il popup (varianti) non scrive un suo titolo. Inventario: shopitem-2 lo ha gia' a colori pieni, niente inv_full.
        GuiTitle under = new GuiTitle(plugin);
        String catName = blocksCategoryName();
        UpgradeManager.barTitle(plugin, under, catName.isBlank() ? "OGGETTI" : "OGGETTI " + catName, "OGGETTI");
        t.atComponent(0, MinesGui.tint(under.build(), null), under.cursor());
        // numero pagina della lista (barra in alto), scurito
        String plain = (page + 1) + "/" + pages;
        String set = c.getString(P + "title.number.set", "main");
        String shadowSet = c.getString(P + "title.number.shadow-set", "main-shadow");
        String nfont = c.getString(P + "title.number.font", "");
        int start = c.getInt(P + "title.number.center", 73) - GuiTitle.widthOf(plugin, set, plain) / 2;
        if (c.getBoolean(P + "title.number.shadow", true)) {
            t.at(start + 1, "&#262626" + GuiTitle.glyphs(plugin, shadowSet, plain), nfont);
        }
        t.at(start, "&#999999" + GuiTitle.glyphs(plugin, set, plain), nfont);
        if (!c.getBoolean(P + "block-glyphs", true)) {
            return;
        }
        List<Integer> grid = slots("grid");
        for (int i = 0; i < grid.size(); i++) {
            int block = page * per + i + 1;
            if (block > NB_GLYPHS || block > plugin.getMaxBlock()) {
                continue;
            }
            int slot = grid.get(i);
            int row = slot / 9;
            if (row < 1 || row > 4) {
                continue;
            }
            int x = 15 + 18 * (slot % 9);
            int y = NB_TOP + NB_ROW_STEP * (row - 1);
            if (clip != null && x < clip[2] && x + NB_CELL > clip[0] && y < clip[3] && y + NB_CELL > clip[1]) {
                continue;   // sta sotto al popup
            }
            Component glyph = Component.text(String.valueOf((char) (NB_BASE + block - 1)))
                    .font(Key.key("minecraft", "items_r" + row))
                    .color(TextColor.color(0x999999))
                    .shadowColor(ShadowColor.none())
                    .decoration(TextDecoration.ITALIC, false);
            t.atComponent(x + IMG, glyph, NB_ADVANCE);
        }
    }

    /** Nome (senza colori) della categoria dei note block, come lo usa title(); "" se non c'e'. */
    private String blocksCategoryName() {
        for (Map<?, ?> cat : categories()) {
            if (str(cat.get("type"), "items").equalsIgnoreCase("blocks")) {
                return BlockMania.stripCodes(str(cat.get("name"), ""));
            }
        }
        return "";
    }

    /** Oggetto invisibile (clic e descrizione restano) al posto di quello vero, quando il disegno lo fa il font. */
    private ItemStack ghost(ItemStack show) {
        var c = plugin.getConfig();
        Material m = Material.matchMaterial(c.getString(P + "invisible.material", "GLASS_PANE"));
        ItemStack stack = new ItemStack(m == null || !m.isItem() ? Material.GLASS_PANE : m);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(c.getInt(P + "invisible.cmd", 999));
        ItemMeta source = show.getItemMeta();
        if (source != null) {
            meta.displayName(source.displayName());
            meta.lore(source.lore());
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    // ---------- aprire e riempire ----------

    public void open(Player player) {
        open(player, 0, 0);
    }

    /** Riapre la lista dei note block alla pagina dove si trova il blocco indicato (si torna dalle varianti). */
    public void openBlocks(Player player, int number) {
        List<Map<?, ?>> cats = categories();
        int category = 0;
        for (int i = 0; i < cats.size(); i++) {
            if (str(cats.get(i).get("type"), "items").equalsIgnoreCase("blocks")) {
                category = i;
                break;
            }
        }
        open(player, category, Math.max(0, (number - 1) / perPage()));
    }

    private void open(Player player, int category, int page) {
        List<Map<?, ?>> cats = categories();
        Holder holder = new Holder();
        holder.category = Math.max(0, Math.min(category, Math.max(0, cats.size() - 1)));
        holder.page = Math.max(0, page);
        if (!cats.isEmpty()) {
            holder.entries.addAll(entries(player, cats.get(holder.category)));
        }
        int pages = Math.max(1, (holder.entries.size() + perPage() - 1) / perPage());
        holder.page = Math.min(holder.page, pages - 1);

        holder.glyphs = glyphMode(holder, cats);
        String catName = cats.isEmpty() ? "" : BlockMania.stripCodes(str(cats.get(holder.category).get("name"), ""));
        Inventory inv = Bukkit.createInventory(holder, SIZE, title(holder.page, pages, catName, holder));
        holder.inventory = inv;
        fill(holder, cats, pages);
        player.openInventory(inv);
        plugin.playConfiguredSound(player.getLocation(), "items-gui.sounds.open");
    }

    private void fill(Holder holder, List<Map<?, ?>> cats, int pages) {
        var c = plugin.getConfig();
        Inventory inv = holder.inventory;
        inv.clear();
        holder.actions.clear();
        String categoryName = cats.isEmpty() ? "" : BlockMania.stripCodes(str(cats.get(holder.category).get("name"), ""));
        String[] r = {"%page%", String.valueOf(holder.page + 1), "%pages%", String.valueOf(pages),
                "%category%", categoryName, "%count%", String.valueOf(holder.entries.size())};

        for (int slot : slots("close")) {
            put(inv, holder, slot, invisible(c.getString(P + "close.name", "&cchiudi"),
                    c.getStringList(P + "close.lore"), r), "close");
        }

        // categorie (la barra in alto)
        List<Integer> catSlots = slots("categories");
        for (int i = 0; i < catSlots.size() && i < cats.size(); i++) {
            Map<?, ?> cat = cats.get(i);
            boolean empty = str(cat.get("type"), "items").equalsIgnoreCase("none");
            List<String> lore = new ArrayList<>(strings(cat.get("lore")));
            if (!empty) {
                lore.add(i == holder.category ? c.getString(P + "selected-line", "&a► aperta")
                        : c.getString(P + "click-line", "&eclicca per aprire"));
            }
            put(inv, holder, catSlots.get(i), invisible(str(cat.get("name"), "categoria"), lore, r),
                    empty ? null : "cat:" + i);
        }
        for (int i = cats.size(); i < catSlots.size(); i++) {
            put(inv, holder, catSlots.get(i), invisible(c.getString(P + "empty-category.name", "&8in arrivo"),
                    c.getStringList(P + "empty-category.lore"), r), null);
        }

        for (int slot : slots("info")) {
            put(inv, holder, slot, invisible(c.getString(P + "info.name", "&f%category%"),
                    c.getStringList(P + "info.lore"), r), null);
        }

        // frecce e numero di pagina (barra in alto)
        for (int slot : slots("up")) {
            put(inv, holder, slot, invisible(c.getString(P + "up.name", "&7pagina precedente"),
                    c.getStringList(P + "up.lore"), r), "up");
        }
        for (int slot : slots("page")) {
            put(inv, holder, slot, invisible(c.getString(P + "page.name", "&7pagina &f%page%&8/&f%pages%"),
                    c.getStringList(P + "page.lore"), r), null);
        }
        for (int slot : slots("down")) {
            put(inv, holder, slot, invisible(c.getString(P + "down.name", "&7pagina successiva"),
                    c.getStringList(P + "down.lore"), r), "down");
        }

        // oggetti: scheda n = oggetto nello slot 1 + 2 slot targhetta (stessa azione); i segnaposto restano vuoti
        for (int n = 0; n < CARDS; n++) {
            int index = holder.page * CARDS + n;
            if (index >= holder.entries.size()) {
                break;
            }
            ItemStack show = holder.entries.get(index).show().clone();
            int slot = cardSlot(n);
            ItemStack label = ghost(show);
            if (glyphBlock(holder, n) > 0) {
                show = label;   // il cubetto lo disegna il font nel titolo
            }
            put(inv, holder, slot, show, "give:" + index);
            put(inv, holder, slot + 1, label.clone(), "give:" + index);
            put(inv, holder, slot + 2, label.clone(), "give:" + index);
        }
    }

    // ---------- click ----------

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory clicked = event.getClickedInventory();
        if (clicked == null || clicked != holder.inventory) {
            return;
        }
        String action = holder.actions.get(event.getSlot());
        if (action == null) {
            return;
        }
        GuiSound.click(plugin, player);
        List<Map<?, ?>> cats = categories();
        int pages = Math.max(1, (holder.entries.size() + perPage() - 1) / perPage());

        if (action.equals("close")) {
            player.closeInventory();
        } else if (action.startsWith("cat:")) {
            int index = Integer.parseInt(action.substring(4));
            if (index != holder.category) {
                plugin.playConfiguredSound(player.getLocation(), "items-gui.sounds.page");
                open(player, index, 0);
            }
        } else if (action.equals("up")) {
            if (holder.page > 0) {
                plugin.playConfiguredSound(player.getLocation(), "items-gui.sounds.page");
                open(player, holder.category, holder.page - 1);
            }
        } else if (action.equals("down")) {
            if (holder.page < pages - 1) {
                plugin.playConfiguredSound(player.getLocation(), "items-gui.sounds.page");
                open(player, holder.category, holder.page + 1);
            }
        } else if (action.startsWith("give:")) {
            int index = Integer.parseInt(action.substring(5));
            if (index < 0 || index >= holder.entries.size() || cats.isEmpty()) {
                return;
            }
            if (event.isRightClick() && !event.isShiftClick()) {
                // clic destro: popup quantita' (i note block hanno anche le frecce delle varianti)
                openQty(player, holder, index);
                return;
            }
            give(player, holder.entries.get(index).give(), event.isShiftClick());
        }
    }

    void give(Player player, ItemStack template, boolean stack) {
        give(player, template, stack ? Math.max(1, template.getMaxStackSize()) : 1);
    }

    /**
     * Consegna di una quantita' QUALSIASI (popup quantita', nessun tetto): a pile intere, al massimo {@code items-gui.give.stacks-per-tick}
     * (default 36) per tick cosi' anche milioni di oggetti non bloccano il server; quello che non entra nell'inventario va nel deposito
     * (se sbloccato e con posto), altrimenti cade a terra, al massimo {@code items-gui.give.drops-per-tick} (default 8) pile per tick.
     * Se il player esce la consegna si ferma. Un solo messaggio all'inizio e uno se qualcosa e' finito nel deposito.
     */
    void giveMany(Player player, ItemStack template, long amount) {
        final long total = Math.max(1L, amount);
        final int maxStack = Math.max(1, template.getMaxStackSize());
        if (total <= maxStack) {
            give(player, template, (int) total);
            return;
        }
        final int perTick = Math.max(1, plugin.getConfig().getInt("items-gui.give.stacks-per-tick", 36));
        final int dropsPerTick = Math.max(1, plugin.getConfig().getInt("items-gui.give.drops-per-tick", 8));
        final long[] left = {total};
        final boolean[] toVault = {false};
        final java.util.ArrayDeque<ItemStack> toDrop = new java.util.ArrayDeque<>();
        ItemMeta meta = template.getItemMeta();
        String name = meta != null && meta.displayName() != null ? PlainTextComponentSerializer.plainText().serialize(meta.displayName())
                : plugin.tiny(template.getType().name().toLowerCase(Locale.ROOT).replace('_', ' '));
        plugin.send(player, "given", "%item%", shownName(player, name) + " x" + total);
        plugin.playConfiguredSound(player.getLocation(), "items-gui.sounds.give");
        new org.bukkit.scheduler.BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancel();
                    return;
                }
                int drops = 0;
                while (drops < dropsPerTick && !toDrop.isEmpty()) {
                    player.getWorld().dropItem(player.getLocation(), toDrop.poll());
                    drops++;
                }
                for (int i = 0; i < perTick && left[0] > 0 && toDrop.isEmpty(); i++) {
                    int n = (int) Math.min(maxStack, left[0]);
                    left[0] -= n;
                    ItemStack stack = template.clone();
                    stack.setAmount(n);
                    for (ItemStack rest : player.getInventory().addItem(stack).values()) {
                        if (plugin.getVault() != null && plugin.getVault().deposit(player.getUniqueId(), rest)) {
                            toVault[0] = true;
                        } else {
                            toDrop.add(rest);
                        }
                    }
                }
                if (left[0] <= 0 && toDrop.isEmpty()) {
                    if (toVault[0]) {
                        player.sendMessage(plugin.text(plugin.getConfig().getString("deposito.messages.pending",
                                "&6DEPOSITO: &fHai l'inventario pieno, quindi l'oggetto è stato messo nel tuo deposito (scrivi /deposito per ritirarlo).")));
                    }
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Con una GUI aperta il messaggio e' un toast col font ASCII del pack: il nome (piccole maiuscole) torna lettere normali, se no sparirebbe. */
    private String shownName(Player player, String name) {
        if (!plugin.hasOpenGui(player)) {
            return name;
        }
        StringBuilder sb = new StringBuilder(name.length());
        for (char ch : name.toCharArray()) {
            sb.append(Tiny.untiny(ch));
        }
        return sb.toString();
    }

    void give(Player player, ItemStack template, int amount) {
        ItemStack item = template.clone();
        item.setAmount(Math.max(1, amount));
        List<ItemStack> parts = plugin.getGlobalSearch() == null ? List.of(item)
                : plugin.getGlobalSearch().issue(item, "GUI oggetti staff", player, player.getUniqueId());   // Global Search: un codice per pezzo
        for (ItemStack part : parts) {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(part);
            for (ItemStack extra : leftover.values()) {   // inventario pieno: prima il deposito (come per gli altri give), poi a terra
                if (plugin.getVault() == null || !plugin.getVault().deposit(player.getUniqueId(), extra)) {
                    player.getWorld().dropItem(player.getLocation(), extra);
                }
            }
        }
        ItemMeta meta = template.getItemMeta();
        String name;
        if (meta != null && meta.displayName() != null) {
            name = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        } else {
            name = plugin.tiny(template.getType().name().toLowerCase(Locale.ROOT).replace('_', ' '));
        }
        plugin.send(player, "given", "%item%", shownName(player, name) + " x" + Math.max(1, amount));   // dice COSA si e' ricevuto: "assegno standardball x1"
        plugin.playConfiguredSound(player.getLocation(), "items-gui.sounds.give");
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
