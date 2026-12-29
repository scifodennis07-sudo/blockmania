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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Cronologia sanzioni (userprofile-8 con pulsante reset): popup a griglia 7x3 con frecce pagina circolari, X chiudi/torna, titolo nella barra e RESET (con conferma) in alto a destra.
 * Una voce di SanctionManager.Entry per item; click = elimina la voce (dopo conferma).
 * Live: si ridisegna da sola a ogni sm.onChange.
 *
 * Grafica: costanti sotto, sovrascrivibili da config (userprofile.history.*) finche' il pack di Sara non le fissa.
 */
public final class UserProfileHistory implements Listener {

    // ---------- grafica del pack (valori provvisori, configurabili) ----------
    /**
     * Glifo dell'immagine del popup cronologia = userprofile-8 con il pulsante blu in alto a destra
     * (hamburger) sostituito dall'icona RESET (userprofile-14.png, glifo U+E10D nel font userprofile: da fare a Sara).
     */
    private static final String DEF_IMAGE = "\ue10d";
    /** Font del glifo immagine ("" = default). */
    private static final String DEF_IMAGE_FONT = "minecraft:userprofile";
    /** Base dei glifi del testo piccolo della barra (come Tickets.BAR) e relativo font. */
    private static final char DEF_BAR_BASE = '';
    private static final char DEF_BAR_SHADOW = '';
    /**
     * Font "minecraft:tiny3" = copia di tiny2 con tutte le quote alzate di 18 px (ascent: -27 -> -9, -28 -> -10, -101 -> -83, -102 -> -84),
     * perche' la barra del popup userprofile sta 18 px piu' in alto di quella del popup ticket (da fare a Sara).
     */
    private static final String DEF_BAR_FONT = "minecraft:tiny3";
    /** Base dei numeri pagina (come Tickets.NAV2). */
    private static final char DEF_NAV_BASE = '';
    private static final char DEF_NAV_SHADOW = '';
    /**
     * Centro (pixel immagine) di barra e numero pagina; IMG = offset immagine/titolo, ADV = avanzamento immagine.
     * Barra di userprofile-14: bordi neri x 63 e 126, interno 64..125 (62 px), centro 94.5 -> 95; BAR_MAX = 62 - 4 (BAR_WIDTH.md).
     */
    private static final int DEF_BAR_CX = 95;
    private static final int DEF_NAV_CX = 95;
    private static final int DEF_IMG = -22;
    private static final int DEF_ADV = 179;
    private static final int BAR_MAX = 58;

    private static final int SIZE = 54;
    private static final int PER_PAGE = 21;
    private static final int SLOT_X = 1;
    private static final int SLOT_X2 = 2;
    /** Pulsante reset in alto a destra: interno (136,34,21,12) -> container (129,19): copre quasi tutto lo slot 7 e 3 px dello slot 6. */
    private static final int SLOT_RESET = 7;
    private static final int SLOT_RESET2 = 6;
    private static final int SLOT_PREV = 38;
    private static final int SLOT_NEXT = 42;

    private static final SimpleDateFormat DATE = new SimpleDateFormat("dd/MM/yyyy HH:mm");

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        Session session;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Session {
        Player staff;
        UUID target;
        SanctionManager.Kind kind;
        int page;
        Runnable onBack;
        Holder holder;
        String titleKey;
        /** id delle voci mostrate, per slot grezzo. */
        final Map<Integer, Long> bySlot = new HashMap<>();
    }

    private final BlockMania plugin;
    private final SanctionManager sm;
    private final UserProfilePowers ui;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Set<UUID> switching = new HashSet<>();

    public UserProfileHistory(BlockMania plugin, SanctionManager sm, UserProfilePowers ui) {
        this.plugin = plugin;
        this.sm = sm;
        this.ui = ui;
        sm.onChange(target -> {
            // puo' arrivare da un thread async (chat/login): torna sul principale
            Bukkit.getScheduler().runTask(plugin, () -> refreshTarget(target));
        });
    }

    // ------------------------------------------------------------------
    //  API
    // ------------------------------------------------------------------

    public void open(Player staff, UUID target, SanctionManager.Kind kind, int page, Runnable onBack) {
        Session s = new Session();
        s.staff = staff;
        s.target = target;
        s.kind = kind;
        s.page = Math.max(0, page);
        s.onBack = onBack;
        Holder h = new Holder();
        h.session = s;
        s.holder = h;
        List<SanctionManager.Entry> all = entries(s);
        int pages = pageCount(all.size());
        s.page = Math.min(s.page, pages - 1);
        s.titleKey = s.page + "/" + pages;
        h.inventory = Bukkit.createInventory(h, SIZE, title(s, pages));
        fill(s, all, pages);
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
    //  Disegno
    // ------------------------------------------------------------------

    private List<SanctionManager.Entry> entries(Session s) {
        List<SanctionManager.Entry> l = sm.history(s.target, s.kind);
        return l == null ? new ArrayList<>() : l;
    }

    private static int pageCount(int n) {
        return Math.max(1, (n + PER_PAGE - 1) / PER_PAGE);
    }

    private static int gridSlot(int i) {
        return 10 + (i / 7) * 9 + (i % 7);   // pack: griglia container (26+18c, 36+18r) = righe 1..3, colonne 1..7
    }

    private String cfg(String key, String def) {
        String v = plugin.getConfig().getString("userprofile.history." + key, def);
        return v == null ? def : v;
    }

    private char cfgChar(String key, char def) {
        String v = cfg(key, String.valueOf(def));
        return v.isEmpty() ? def : v.charAt(0);
    }

    /**
     * Sfondo della cronologia per la conferma: la GUI intera com'e' (immagine, barra, numero pagina e titolo in alto),
     * che confirmOver scurisce tutta insieme; cursore finale REALE (186) come vuole confirmOver. L'inventario a colori
     * pieni lo ridisegna drawDimmed con la variante dichiarata qui (userprofile*: U+E001, INV_FULL.md).
     */
    private void drawBg(GuiTitle c, UUID target, SanctionManager.Kind kind, int page, int pages) {
        int adv = drawPage(c, target, kind, page, pages);
        c.atComponent(c.cursor(), net.kyori.adventure.text.Component.empty(), 186 - adv);   // cursore di nuovo reale
        UserProfilePowers.invVariant(c, UserProfilePowers.INV_LOW);   // U+E001
    }

    /** Disegna la GUI cronologia (convenzione IMG: cursore dopo l'immagine = adv dichiarato). Ritorna adv. */
    private int drawPage(GuiTitle g, UUID target, SanctionManager.Kind kind, int page, int pages) {
        int img = plugin.getConfig().getInt("userprofile.history.img-offset", DEF_IMG);
        int adv = plugin.getConfig().getInt("userprofile.history.image-advance", DEF_ADV);
        g.at(-15, "&f" + cfg("image", DEF_IMAGE), cfg("image-font", DEF_IMAGE_FONT), adv);
        drawIcons(g, target, kind, page, img);
        String bar = "cronologia";
        barText(g, bar, plugin.getConfig().getInt("userprofile.history.bar-x", DEF_BAR_CX), img);
        // numero pagina sempre, anche 1/1
        navText(g, page + 1, Math.max(1, pages), plugin.getConfig().getInt("userprofile.history.nav-x", DEF_NAV_CX), img);
        UserProfilePowers.topTitle(plugin, g, topText(kind, target));
        return adv;
    }

    /** Icone delle voci (font ico_r1..3 del pack, le stesse di ProfileLists): niente piu' tinture/carta vanilla negli slot. */
    private static final char ICON_BASE = '\ue300';
    private static final int ICON_X0 = 15;
    private static final int ICON_STEP = 18;
    private static final int ICON_ADVANCE = 17;

    private void drawIcons(GuiTitle g, UUID target, SanctionManager.Kind kind, int page, int img) {
        List<SanctionManager.Entry> all = sm.history(target, kind);
        int total = all == null ? 0 : all.size();
        int icon = ProfileLists.iconIndex(kind.name());
        if (icon < 0) {
            return;
        }
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < total; i++) {
            int slot = gridSlot(i);
            net.kyori.adventure.text.Component glyph = net.kyori.adventure.text.Component.text(String.valueOf((char) (ICON_BASE + icon)))
                    .font(net.kyori.adventure.key.Key.key("minecraft", "ico_r" + (slot / 9)))
                    .color(net.kyori.adventure.text.format.TextColor.color(0xFFFFFF))
                    .shadowColor(net.kyori.adventure.text.format.ShadowColor.none())
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false);
            g.atComponent(ICON_X0 + ICON_STEP * (slot % 9) + img, glyph, ICON_ADVANCE);
        }
    }

    private net.kyori.adventure.text.Component title(Session s, int pages) {
        GuiTitle g = new GuiTitle(plugin);
        drawPage(g, s.target, s.kind, s.page, pages);
        return g.build();
    }

    /** Larghezza massima del titolo nella barra in alto (UserProfilePowers.TOP_MAX). */
    private static final int TOP_MAX = 112;

    /**
     * Titolo nella barra in alto: "cronologia mute NICK" se entra, altrimenti "mute di NICK", altrimenti "cronologia mute"
     * (mai parole tagliate a meta': la barra descrittiva dice gia' "cronologia").
     */
    private static String topText(SanctionManager.Kind kind, UUID target) {
        String name = UserProfilePowers.nameOf(target);
        for (String cand : new String[] {"cronologia " + kindName(kind) + " " + name, kindName(kind) + " di " + name}) {
            if (tinyAdvance(cand.replaceAll("[^A-Za-z0-9 ]", " ").replaceAll(" +", " ").trim()) <= TOP_MAX) {
                return cand;
            }
        }
        return "cronologia " + kindName(kind);
    }

    private static String kindName(SanctionManager.Kind k) {
        return switch (k) {
            case MUTE -> "mute";
            case WARN -> "warn";
            case BAN -> "ban";
        };
    }

    private static int tinyAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            total += ch == ' ' ? 4 : (ch == 'i' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static String letters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && Character.isLetterOrDigit(ch) ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    private void barText(GuiTitle g, String raw, int cx, int img) {
        StringBuilder safe = new StringBuilder();
        for (char ch : raw.toCharArray()) {
            safe.append(ch < 128 && Character.isLetterOrDigit(ch) ? ch : ' ');
        }
        String text = safe.toString().replaceAll(" +", " ").trim();
        while (tinyAdvance(text) > BAR_MAX && text.length() > 1) {
            text = text.substring(0, text.length() - 1).trim();
        }
        if (text.isEmpty()) {
            return;
        }
        char base = cfgChar("bar-base", DEF_BAR_BASE);
        char sh = cfgChar("bar-shadow", DEF_BAR_SHADOW);
        String font = cfg("bar-font", DEF_BAR_FONT);
        int st = cx - Math.max(0, tinyAdvance(text) - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            g.at(st + off + 1 + img, GuiTitle.shadowCode(plugin) + letters(w, sh), font, wa);
            g.at(st + off + img, "&f" + letters(w, base), font, wa);
            off += wa + 4;
        }
    }

    private void navText(GuiTitle g, int page, int pages, int cx, int img) {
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
        int start = cx - (adv - 1) / 2;
        String font = cfg("nav-font", DEF_BAR_FONT);
        g.at(start + 1 + img, GuiTitle.shadowCode(plugin) + sh, font, adv);
        g.at(start + img, "&f" + n, font, adv);
    }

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

    private void fill(Session s, List<SanctionManager.Entry> all, int pages) {
        Inventory inv = s.holder.inventory;
        inv.clear();
        s.bySlot.clear();
        inv.setItem(SLOT_X, pane(s.onBack != null ? "&cindietro" : "&cchiudi", List.of()));
        inv.setItem(SLOT_X2, pane(s.onBack != null ? "&cindietro" : "&cchiudi", List.of()));
        // azzerare: click normale, poi la conferma
        List<String> resetLore = List.of("&7azzera: &f" + kindName(s.kind), "", "&eclicca per azzerare (poi conferma)");
        inv.setItem(SLOT_RESET, pane("&breset " + kindName(s.kind), resetLore));
        inv.setItem(SLOT_RESET2, pane("&breset " + kindName(s.kind), resetLore));
        inv.setItem(SLOT_PREV, pane("&7pagina precedente", List.of()));
        inv.setItem(SLOT_NEXT, pane("&7pagina successiva", List.of()));
        if (all.isEmpty()) {
            inv.setItem(gridSlot(10), pane("&7nessuna voce", List.of()));
            return;
        }
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = s.page * PER_PAGE + i;
            if (idx >= all.size()) {
                break;
            }
            SanctionManager.Entry e = all.get(idx);
            int slot = gridSlot(i);
            inv.setItem(slot, entryItem(e));
            s.bySlot.put(slot, e.id());
        }
    }

    private ItemStack entryItem(SanctionManager.Entry e) {
        String action = e.action() == null ? "" : e.action().toUpperCase();
        String color;
        String label;
        switch (action) {
            case "ADD" -> { color = "&c"; label = "aggiunto"; }
            case "AUTO_BAN" -> { color = "&5"; label = "ban automatico (4 warn)"; }
            case "EXTEND" -> { color = "&6"; label = "ban esteso (4 warn)"; }
            case "REDUCE" -> { color = "&e"; label = "ridotto"; }
            case "REMOVE" -> { color = "&a"; label = "rimosso"; }
            case "UNBAN" -> { color = "&a"; label = "sban"; }
            case "RESET" -> { color = "&b"; label = "azzerato"; }
            default -> { color = "&7"; label = action.toLowerCase(); }
        }
        ItemStack stack = new ItemStack(Material.GLASS_PANE);   // invisibile: l'icona e' nel titolo (drawIcons)
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(color + kindName(e.kind()) + " &7- " + color + label));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        lore.add(plugin.text("&7azione: &f" + label));
        lore.add(plugin.text("&7da: &f" + (e.byName() == null || e.byName().isBlank() ? "sistema" : e.byName())));
        lore.add(plugin.text("&7quando: &f" + date(e.time())));
        if (e.durationMs() > 0) {
            lore.add(plugin.text("REDUCE".equals(action) ? "&7ridotto di: &f" : "EXTEND".equals(action) ? "&7esteso di: &f" : "&7durata: &f" + duration(e.durationMs())));
        }
        String why = SanctionManager.reasonText(e);
        if (!why.isBlank()) {
            lore.add(plugin.text("&7motivo: &f" + why.replace('&', ' ')));
        }
        String staffMsg = SanctionManager.staffNote(e);
        if (!staffMsg.isBlank()) {
            lore.add(plugin.text("&7nota: &f" + staffMsg));   // codici & tradotti in colore da plugin.text
        }
        lore.add(plugin.text(" "));
        lore.add(plugin.text("&eclicca per eliminare (poi conferma)"));
        meta.lore(lore);
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private static String date(long ms) {
        synchronized (DATE) {
            return DATE.format(new Date(ms));
        }
    }

    private static String duration(long ms) {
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

    // ------------------------------------------------------------------
    //  Live
    // ------------------------------------------------------------------

    private void refreshTarget(UUID target) {
        for (Session s : new ArrayList<>(sessions.values())) {
            if (!s.target.equals(target) || !s.staff.isOnline()) {
                continue;
            }
            if (s.staff.getOpenInventory().getTopInventory().getHolder() != s.holder) {
                continue;
            }
            List<SanctionManager.Entry> all = entries(s);
            int pages = pageCount(all.size());
            s.page = Math.min(s.page, pages - 1);
            String key = s.page + "/" + pages;
            if (key.equals(s.titleKey)) {
                fill(s, all, pages);
            } else {
                // il titolo (numero pagina) cambia: serve un inventario nuovo
                open(s.staff, s.target, s.kind, s.page, s.onBack);
            }
        }
    }

    // ------------------------------------------------------------------
    //  Eventi
    // ------------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        event.setCancelled(true);
        Session s = h.session;
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == SLOT_X || slot == SLOT_X2) {
            plugin.guiClick(p);
            sessions.remove(p.getUniqueId());
            Runnable back = s.onBack;
            if (back != null) {
                Bukkit.getScheduler().runTask(plugin, () -> back.run());
            } else {
                p.closeInventory();
            }
            return;
        }
        if (slot == SLOT_RESET || slot == SLOT_RESET2) {
            ClickType rc = event.getClick();
            if (rc == ClickType.DROP || rc == ClickType.CONTROL_DROP) {
                return;   // shift+destro non fa niente: il reset e' un click normale e poi c'e' la conferma
            }
            plugin.guiClick(p);
            final UUID target = s.target;
            final SanctionManager.Kind kind = s.kind;
            final int page = s.page;
            final int pages = pageCount(entries(s).size());
            final Runnable back = s.onBack;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!canUndo(p, target)) {
                    return;   // la GUI resta aperta (il rifiuto e' gia' stato detto e registrato)
                }
                ui.confirmOver(p, "Azzerare tutta la cronologia: " + kindName(kind) + "?", c -> drawBg(c, target, kind, page, pages), () -> {
                if (!canUndo(p, target)) {
                    Bukkit.getScheduler().runTask(plugin, () -> open(p, target, kind, page, back));
                    return;
                }
                switch (kind) {
                    case BAN -> sm.resetBan(target, p.getUniqueId());
                    case MUTE -> sm.resetMute(target, p.getUniqueId());
                    case WARN -> sm.resetWarns(target, p.getUniqueId());
                }
                Bukkit.getScheduler().runTask(plugin, () -> open(p, target, kind, 0, back));
            }, () -> Bukkit.getScheduler().runTask(plugin, () -> open(p, target, kind, page, back)));
            });
            return;
        }
        if (slot == SLOT_PREV || slot == SLOT_NEXT) {
            plugin.guiClick(p);
            int pages = pageCount(entries(s).size());
            // nessun giro: ai limiti non succede niente
            int np = Math.max(0, Math.min(s.page + (slot == SLOT_NEXT ? 1 : -1), pages - 1));
            if (np != s.page) {
                s.page = np;
                refreshTarget(s.target);
            }
            return;
        }
        Long id = s.bySlot.get(slot);
        if (id == null) {
            return;
        }
        ClickType ct = event.getClick();
        if (!ct.isLeftClick() && !ct.isRightClick()) {
            return;   // click normale (non shift+destro): togliere la voce ha comunque la conferma
        }
        plugin.guiClick(p);
        final long entryId = id;
        final UUID target = s.target;
        final SanctionManager.Kind kind = s.kind;
        final int page = s.page;
        final int pages = pageCount(entries(s).size());
        final Runnable back = s.onBack;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!canUndo(p, target)) {
                return;   // la GUI resta aperta (il rifiuto e' gia' stato detto e registrato)
            }
            ui.confirmOver(p, "Eliminare questa voce della cronologia?", c -> drawBg(c, target, kind, page, pages), () -> {
                if (canUndo(p, target)) {
                    sm.deleteEntry(entryId, p.getUniqueId());
                }
                Bukkit.getScheduler().runTask(plugin, () -> open(p, target, kind, page, back));
            }, () -> Bukkit.getScheduler().runTask(plugin, () -> open(p, target, kind, page, back)));
        });
    }

    /** Eliminare / azzerare una cronologia sanzioni richiede "sanctions undo" (aprirla basta "see"): stesso controllo del profilo. */
    private boolean canUndo(Player p, UUID target) {
        AdminCommand a = plugin.getAdminCommand();
        return a == null ? p.isOp() : a.authorize(p, "sanctions", "undo", target, 0);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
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
        if (event.getInventory().getHolder() instanceof Holder h && sessions.get(id) == h.session) {
            sessions.remove(id);
        }
    }
}
