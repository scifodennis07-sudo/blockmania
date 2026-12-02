package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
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
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * GUI TURNI (grafica di Irene: maniablock5/docs/ONDATA3_turni_irene.md, approvata da Dennis).
 * Le 6 fasce occupano le 6 righe: colonne 0-1 = orario, colonne 2..6 = 5 caselle per le teste 2D (item), colonna 8 = 3 sezioni
 * (slot 8, 17, 26), pausa (44) e chiudi (53). Il + verde (glifo) sta sotto uno slot invisibile: cliccandolo il player prende il
 * primo posto libero da sinistra. Click sulla propria testa = libera il posto (con conferma). Slot 35 = oggi / domani (invisibile).
 * Una sola sezione per fascia: nelle altre sezioni le caselle libere mostrano il lucchetto.
 * Le tessere e i testi sono nel titolo (font turni, turni_r1..r6, tiny_y*); le teste sono item.
 */
public final class ShiftsGui implements Listener {

    // ---------- grafica (Irene) ----------
    static final String FONT = "minecraft:turni";
    static final String IMAGE = "";
    private static final int IMG_ADV = 179;    // dichiarato (reale 186 - 7), convenzione IMG = -22
    private static final int IMG_REAL = 186;
    static final int IMG = -22;
    private static final String[] ROW_FONTS = {"minecraft:turni_r1", "minecraft:turni_r2", "minecraft:turni_r3",
            "minecraft:turni_r4", "minecraft:turni_r5", "minecraft:turni_r6"};
    /** Glifi di riga (16 x 16, advance reale 17; label 35). */
    private static final String G_PLUS = "";
    private static final String G_SERVE = "";
    private static final String G_LOCK = "";
    private static final String G_NOW = "";
    private static final char G_TAB_ON = '';    // + indice sezione (discord, forum, ingame)
    private static final int CELL_X0 = 51;            // x della prima casella testa, passo 18
    private static final int CELL_ADV = 17;
    private static final int NOW_X = 15;
    private static final int NOW_ADV = 35;
    private static final int TAB_X = 159;
    /** Orari: font tiny_y<N> per riga (N = ultima riga delle lettere), centro 31. */
    private static final String[] TIME_FONTS = {"minecraft:tiny_y42", "minecraft:tiny_y60", "minecraft:tiny_y78",
            "minecraft:tiny_y96", "minecraft:tiny_y114", "minecraft:tiny_y132"};
    private static final int TIME_CX = 31;
    private static final String TIME_SHADOW = "&#444444";
    private static final String TIME_SHADOW_NOW = "&#255b12";

    // ---------- slot ----------
    private static final int[] S_TABS = {8, 17, 26};
    private static final int S_DAY = 35;
    private static final int S_PAUSE = 44;
    private static final int S_CLOSE = 53;

    // ---------- testo tiny (set F500 testo / F600 ombra del font tiny_y*) ----------
    private static final char TXT = '';
    private static final char TXT_SH = '';
    private static final String PUNCT = "!?,.:'-/%()#+";
    private static final int[] PUNCT_ADV = {2, 5, 3, 2, 2, 2, 4, 4, 6, 3, 3, 6, 4};

    /** Cosa sta guardando uno staffer (anche sotto il popup pausa). */
    static final class View {
        Shifts.Section section = Shifts.Section.DISCORD;
        int dayOffset;
        Runnable onBack;
    }

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        boolean dead;
        String sig = "";
        final Map<Integer, Runnable> actions = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final BlockMania plugin;
    private final Map<UUID, View> views = new HashMap<>();
    private BukkitTask task;

    public ShiftsGui(BlockMania plugin) {
        this.plugin = plugin;
    }

    /** Collega il ridisegno live e il controllo periodico. Dopo che Shifts esiste. */
    public void start() {
        Shifts s = Shifts.of(plugin);
        if (s != null) {
            s.addListener(this::refreshViewers);
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h) {
                    View v = views.get(p.getUniqueId());
                    if (v != null && !sig(p, v).equals(h.sig)) {
                        open(p);   // cambiata la fascia in corso, un "serve staff", ...
                    }
                }
            }
        }, 200L, 200L);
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

    /** Apre la GUI turni; onBack = dove torna la X (staffboard), null = chiude. */
    public void open(Player p, Runnable onBack) {
        if (!Shifts.isStaff(plugin, p)) {
            GuiMsg.sendTiny(plugin, p, "&cQUESTA SEZIONE È SOLO PER LO STAFF.");
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
            return;
        }
        View v = views.computeIfAbsent(p.getUniqueId(), k -> new View());
        v.onBack = onBack;
        open(p);
    }

    /** Ridisegna / riapre con la vista corrente. */
    void open(Player p) {
        View v = views.get(p.getUniqueId());
        Shifts shifts = Shifts.of(plugin);
        if (v == null || shifts == null) {
            return;
        }
        Holder h = new Holder();
        GuiTitle g = new GuiTitle(plugin);
        drawBoard(g, p, v, 0);
        h.sig = sig(p, v);
        h.inventory = Bukkit.createInventory(h, 54, g.build());
        fill(p, h, v);
        p.openInventory(h.inventory);
    }

    /** Vista dello staffer (per lo sfondo del popup pausa). Sempre non nulla. */
    View viewOf(Player p) {
        return views.computeIfAbsent(p.getUniqueId(), k -> new View());
    }

    private void refreshViewers() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder && views.containsKey(p.getUniqueId())) {
                open(p);
            }
        }
    }

    private LocalDate dateOf(View v) {
        return Shifts.today().plusDays(v.dayOffset);
    }

    /** Firma di quello che e' disegnato: se cambia la GUI aperta si ridisegna. */
    private String sig(Player p, View v) {
        Shifts s = Shifts.of(plugin);
        LocalDate d = dateOf(v);
        StringBuilder sb = new StringBuilder();
        sb.append(v.section).append(d).append(s.slotNow()).append(s.onPause(p.getUniqueId()));
        for (int r = 0; r < Shifts.SLOTS; r++) {
            sb.append('|').append(s.staffers(d, r, v.section)).append(s.sectionOf(p.getUniqueId(), d, r))
                    .append(s.isPast(d, r)).append(serve(p, v.section, d, r));
        }
        return sb.toString();
    }

    // ==================================================================
    //  Disegno
    // ==================================================================

    /**
     * Disegna la GUI nel titolo. dx = 0 nel titolo normale (immagine con advance dichiarato 179), 7 dentro uno sfondo da
     * scurire (immagine con advance reale 186, titolo con topTitleDim): stessa posizione al pixel (REGOLE_GUI).
     */
    void drawBoard(GuiTitle g, Player p, View v, int dx) {
        Shifts s = Shifts.of(plugin);
        LocalDate d = dateOf(v);
        UUID me = p.getUniqueId();
        g.at(-15, "&f" + IMAGE, FONT, dx == 0 ? IMG_ADV : IMG_REAL);
        String name = "TURNI " + v.section.label();
        if (dx == 0) {
            UserProfilePowers.topTitle(plugin, g, name);
        } else {
            UserProfilePowers.topTitleDim(plugin, g, name);
            UserProfilePowers.invVariant(g, UserProfilePowers.INV_HIGH);
        }
        int cur = v.dayOffset == 0 ? s.slotNow() : -1;
        for (int r = 0; r < Shifts.SLOTS; r++) {
            String rowFont = ROW_FONTS[r];
            boolean live = r == cur;
            if (live) {
                glyph(g, G_NOW, rowFont, NOW_X, NOW_ADV, dx);
            }
            tinyCentered(plugin, g, Shifts.slotLabel(r), TIME_CX, TIME_FONTS[r], "&f", live ? TIME_SHADOW_NOW : TIME_SHADOW, dx);
            List<UUID> list = s.staffers(d, r, v.section);
            boolean past = s.isPast(d, r);
            Shifts.Section mine = s.sectionOf(me, d, r);
            for (int i = list.size(); i < Shifts.MAX_PER_CELL; i++) {
                String gl = emptyGlyph(p, v.section, d, r, past, mine);
                if (gl != null) {
                    glyph(g, gl, rowFont, CELL_X0 + 18 * i, CELL_ADV, dx);
                }
            }
        }
        // sezione attiva: tessera verde sopra la blu
        int k = v.section.ordinal();
        glyph(g, String.valueOf((char) (G_TAB_ON + k)), ROW_FONTS[k], TAB_X, CELL_ADV, dx);
    }

    /** Glifo di una casella libera: + / serve staff / lucchetto, oppure null (fascia finita, o gia' dentro questa sezione). */
    private String emptyGlyph(Player p, Shifts.Section sec, LocalDate d, int slot, boolean past, Shifts.Section mine) {
        if (past || mine == sec) {
            return null;
        }
        if (mine != null) {
            return G_LOCK;
        }
        return serve(p, sec, d, slot) ? G_SERVE : G_PLUS;
    }

    /** Carenza / bisogno: Shifts.serveStaff e, per IN GAME nella fascia in corso, i ticket senza staffer. */
    private boolean serve(Player viewer, Shifts.Section sec, LocalDate d, int slot) {
        Shifts s = Shifts.of(plugin);
        if (s.serveStaff(sec, d, slot)) {
            return true;
        }
        if (sec == Shifts.Section.INGAME && d.equals(Shifts.today()) && s.slotNow() == slot && !s.isPast(d, slot)) {
            Tickets tk = plugin.getTickets();
            int need = plugin.getConfig().getInt("turni.serve-staff.ticket-liberi", 3);
            if (tk != null && need > 0) {
                int free = 0;
                for (Tickets.StaffTicket t : tk.staffTickets(viewer.getUniqueId())) {
                    if (t.status() != 2 && t.staffIds().isEmpty()) {
                        free++;
                    }
                }
                return free >= need;
            }
        }
        return false;
    }

    /** Un glifo 16 x 16 alla colonna x dell'immagine (advance dato); dx = 7 dentro uno sfondo da scurire. */
    private void glyph(GuiTitle g, String glyph, String font, int x, int adv, int dx) {
        g.at(x + IMG + dx, "&f" + glyph, font, adv);
    }

    // ==================================================================
    //  Item e azioni
    // ==================================================================

    private void fill(Player p, Holder h, View v) {
        h.actions.clear();
        Shifts s = Shifts.of(plugin);
        UUID me = p.getUniqueId();
        LocalDate d = dateOf(v);
        int cur = v.dayOffset == 0 ? s.slotNow() : -1;
        String day = v.dayOffset == 0 ? "oggi" : "domani";

        for (int r = 0; r < Shifts.SLOTS; r++) {
            final int slot = r;
            String label = Shifts.slotLabel(r);
            List<UUID> list = s.staffers(d, r, v.section);
            boolean past = s.isPast(d, r);
            Shifts.Section mine = s.sectionOf(me, d, r);
            // orario (colonne 0-1)
            List<String> tl = new ArrayList<>();
            tl.add("&7giorno: &f" + day);
            tl.add("&7staffer in " + v.section.label().toLowerCase(Locale.ROOT) + ": &f" + list.size() + "/" + Shifts.MAX_PER_CELL);
            if (mine != null) {
                tl.add("&7tu sei in: &f" + mine.label().toLowerCase(Locale.ROOT));
            }
            if (r == cur) {
                tl.add("&afascia in corso");
            } else if (past) {
                tl.add("&8fascia finita");
            }
            for (int c = 0; c < 2; c++) {
                put(h, 9 * r + c, pane("&f" + label, tl), null);
            }
            // teste e caselle libere (colonne 2..6)
            for (int i = 0; i < Shifts.MAX_PER_CELL; i++) {
                int sl = 9 * r + 2 + i;
                if (i < list.size()) {
                    UUID id = list.get(i);
                    boolean own = id.equals(me);
                    List<String> hl = new ArrayList<>();
                    hl.add("&7sezione: &f" + v.section.label().toLowerCase(Locale.ROOT));
                    hl.add("&7fascia: &f" + label);
                    if (own && !past) {
                        hl.add("");
                        hl.add("&esinistro libera il posto");
                    }
                    h.inventory.setItem(sl, Heads.head2d(id, false, "&f" + UserProfilePowers.nameOf(id), lore(hl)));
                    if (own && !past) {
                        h.actions.put(sl, () -> askFree(p, v, slot));
                    }
                    Heads.whenReady(id, () -> {
                        if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == h) {
                            fill(p, h, v);
                        }
                    });
                } else if (!past && mine == null) {
                    boolean need = serve(p, v.section, d, r);
                    List<String> el = new ArrayList<>();
                    el.add("&7fascia: &f" + label);
                    el.add("&7sezione: &f" + v.section.label().toLowerCase(Locale.ROOT));
                    el.add("&7posti liberi: &f" + (Shifts.MAX_PER_CELL - list.size()));
                    el.add("");
                    el.add("&esinistro prenota");
                    put(h, sl, pane(need ? "&eserve staff qui" : "&aprenota", el), () -> book(p, v, slot));
                } else if (!past && mine != v.section) {
                    put(h, sl, pane("&cposto bloccato", List.of("&7sei gia' in: &f" + mine.label().toLowerCase(Locale.ROOT),
                            "&7una sola sezione per fascia")), null);
                } else {
                    h.inventory.setItem(sl, null);
                }
            }
        }
        // sezioni
        for (Shifts.Section sec : Shifts.Section.values()) {
            int n = 0;
            int need = 0;
            for (int r = 0; r < Shifts.SLOTS; r++) {
                n += s.staffers(d, r, sec).size();
                if (!s.isPast(d, r) && serve(p, sec, d, r)) {
                    need++;
                }
            }
            List<String> l = new ArrayList<>();
            l.add("&7prenotazioni " + day + ": &f" + n);
            l.add("&7fasce che cercano staff: &f" + need);
            l.add("");
            l.add(sec == v.section ? "&7sezione aperta" : "&esinistro apri");
            final Shifts.Section target = sec;
            put(h, S_TABS[sec.ordinal()], pane((sec == v.section ? "&a" : "&f") + sec.label().toLowerCase(Locale.ROOT), l),
                    sec == v.section ? null : () -> {
                        v.section = target;
                        open(p);
                    });
        }
        // oggi / domani (slot 35, invisibile)
        int ahead = Math.max(0, plugin.getConfig().getInt("turni.giorni-avanti", 1));
        if (ahead > 0) {
            put(h, S_DAY, pane("&fgiorno: " + day, List.of("&7vedi e prenota anche " + (v.dayOffset == 0 ? "domani" : "oggi"),
                    "", "&esinistro cambia giorno")), () -> {
                v.dayOffset = v.dayOffset == 0 ? 1 : 0;
                open(p);
            });
        }
        // pausa
        boolean paused = s.onPause(me);
        put(h, S_PAUSE, pane("&bpausa", paused ? List.of("&7sei in pausa", "", "&esinistro apri il timer")
                : List.of("&7fermi il turno senza warn", "&7il tempo non conta come ore", "", "&esinistro vai in pausa")), () -> startPause(p));
        // chiudi / torna
        put(h, S_CLOSE, pane("&cchiudi", List.of()), () -> {
            if (v.onBack != null) {
                v.onBack.run();
            } else {
                p.closeInventory();
            }
        });
    }

    private void book(Player p, View v, int slot) {
        Shifts s = Shifts.of(plugin);
        Shifts.Result r = s.book(p.getUniqueId(), dateOf(v), slot, v.section);
        switch (r) {
            case OK -> {
                // il ridisegno lo fa il listener di Shifts
            }
            case FULL -> deny(p, "questa fascia e' piena.");
            case CONFLICT -> deny(p, "in questa fascia sei gia' in un'altra sezione.");
            case ALREADY -> deny(p, "sei gia' prenotato qui.");
            case PAST -> deny(p, "questa fascia e' finita.");
            case PAUSED -> deny(p, "sei in pausa: finisci prima la pausa.");
            case TOO_FAR -> deny(p, "non si puo prenotare cosi in anticipo.");
            default -> deny(p, "prenotazione non valida.");
        }
        if (r != Shifts.Result.OK) {
            open(p);
        }
    }

    private void askFree(Player p, View v, int slot) {
        LocalDate d = dateOf(v);
        String text = "Liberare il tuo posto delle " + Shifts.slotLabel(slot) + " in " + v.section.label() + "?";
        plugin.getProfileUi().confirmOver(p, text, g -> drawBoard(g, p, v, 7), () -> {
            Shifts.of(plugin).cancel(p.getUniqueId(), d, slot, v.section);
            open(p);
        }, () -> {
            open(p);
        });
    }

    private void startPause(Player p) {
        Shifts s = Shifts.of(plugin);
        UUID id = p.getUniqueId();
        if (!s.onPause(id)) {
            if (plugin.getConfig().getBoolean("turni.pausa.solo-in-turno", true) && !s.inShift(id)) {
                deny(p, "puoi andare in pausa solo durante il tuo turno.");
                return;
            }
            s.startPause(id);
        }
        PauseGui pg = plugin.getPauseGui();
        if (pg != null) {
            pg.open(p);
        }
    }

    private void deny(Player p, String text) {
        GuiMsg.send(plugin, p, "&c" + text);
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
    }

    // ==================================================================
    //  Item
    // ==================================================================

    private void put(Holder h, int slot, ItemStack stack, Runnable action) {
        h.inventory.setItem(slot, stack);
        if (action != null) {
            h.actions.put(slot, action);
        } else {
            h.actions.remove(slot);
        }
    }

    /** Pane invisibile (le tessere sono disegnate nel titolo). */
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
    //  Testo tiny (anche per PauseGui)
    // ==================================================================

    static int tinyAdvance(String text) {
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

    private static String letters(String w, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : w.toCharArray()) {
            sb.append(tinyChar(ch) ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    /**
     * Testo piccolo centrato su cx (pixel immagine) con il font tiny_y<N> (la quota e' nel font). color = codice colore del
     * testo, shadow = colore dell'ombra (1 px a destra) o null per nessuna ombra. dx = 7 dentro uno sfondo da scurire.
     */
    static void tinyCentered(BlockMania plugin, GuiTitle g, String raw, int cx, String font, String color, String shadow, int dx) {
        String t = raw == null ? "" : raw.trim();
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
            if (shadow != null) {
                g.at(st + off + 1 + IMG + dx, shadow + letters(w, TXT_SH), font, wa);
            }
            g.at(st + off + IMG + dx, color + letters(w, TXT), font, wa);
            off += wa + 4;
        }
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
        ClickType click = event.getClick();
        if (!click.isLeftClick()) {
            return;
        }
        Runnable action = h.actions.get(event.getRawSlot());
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

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        views.remove(event.getPlayer().getUniqueId());
    }
}
