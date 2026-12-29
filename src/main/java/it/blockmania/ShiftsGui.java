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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * GUI TURNI (grafica di Irene: maniablock5/docs/ONDATA3_turni_irene.md, approvata da Dennis).
 * Le 6 fasce occupano le 6 righe: colonne 0-1 = orario, colonne 2..6 = 5 caselle per le teste 2D (item), colonna 8 = 2 sezioni ESTERNO / INTERNO
 * (slot 8, 17), pausa (44) e chiudi (53). Il + verde (glifo) sta sotto uno slot invisibile: cliccandolo il player prende il
 * primo posto libero da sinistra. Click sulla propria testa = libera il posto (con conferma). Slot 35 = oggi / domani (invisibile).
 * Una sola sezione per fascia: nelle altre sezioni le caselle libere mostrano il lucchetto.
 * Le tessere e i testi sono nel titolo (font turni, turni_r1..r6, tiny_y*); le teste sono item.
 */
public final class ShiftsGui implements Listener {

    // ---------- grafica (Irene) ----------
    static final String FONT = "minecraft:turni4";   // ONDATA 4: sfondo turni4.png (U+E000, adv reale 186)
    static final String IMAGE = "";
    private static final int IMG_ADV = 179;    // dichiarato (reale 186 - 7), convenzione IMG = -22
    private static final int IMG_REAL = 186;
    static final int IMG = -22;
    private static final String[] ROW_FONTS = {"minecraft:turni4_r1", "minecraft:turni4_r2", "minecraft:turni4_r3",
            "minecraft:turni4_r4", "minecraft:turni4_r5", "minecraft:turni4_r6"};
    /** Simboli grigi delle caselle libere (ONDATA 5, font turni5_r1..r6, advance per simbolo: Ondata5Glyphs.symAdv). */
    private static final String G_PLUS = Ondata5Glyphs.TURNI_SYM_PLUS;
    private static final String G_SERVE = Ondata5Glyphs.TURNI_SYM_SERVE;
    private static final String G_LOCK = Ondata5Glyphs.TURNI_SYM_LOCK;
    private static final String G_PAST = Ondata5Glyphs.TURNI_SYM_PAST;   // orario passato (segnaposto: null)
    private static final String G_NOW = "\ue006";    // ora_on: cella orario della fascia in corso (verde)
    private static final String G_HOUR_PAST = "\ue007";   // ora_past: cella orario di una fascia passata (grigio scuro)
    private static final char G_TAB_ON = Ondata4Glyphs.TURNI_TAB_ON;    // + indice sezione (esterno, interno)
    private static final int CELL_X0 = 51;            // x della prima casella testa, passo 18
    private static final int CELL_ADV = 17;
    private static final int NOW_X = 15;
    private static final int NOW_ADV = 35;
    private static final int TAB_X = 147;     // tessere ESTERNO/INTERNO attive: x 147, advance reale 29
    private static final int TAB_ADV = 29;
    /** Orari centrati nella cella: font tiny_y<N> per riga (lettere N+1..N+5 + ombra: tiny_y37 = y38..42, centro cella y33..48), centro x 31,5 (cx2 = 63). */
    private static final String[] TIME_FONTS = Ondata4Glyphs.TURNI_TIME_FONTS;
    private static final int TIME_CX2 = 63;
    private static final String TIME_SHADOW = "&#444444";
    private static final String TIME_SHADOW_NOW = "&#255b12";

    // ---------- slot ----------
    // ONDATA 4: ogni pulsante largo 28 px occupa le colonne 7 e 8 (stessa azione su entrambi gli slot)
    private static final int[] S_TABS = {7, 8, 16, 17};   // ESTERNO = 7+8, INTERNO = 16+17
    private static final int[] S_DAY = {34, 35};
    private static final int[] S_PAUSE = {43, 44};
    private static final int[] S_CLOSE = {52, 53};
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // ---------- testo tiny (set F500 testo / F600 ombra del font tiny_y*) ----------
    private static final char TXT = '';
    private static final char TXT_SH = '';
    private static final String PUNCT = "!?,.:'-/%()#+";
    private static final int[] PUNCT_ADV = {2, 5, 3, 2, 2, 2, 4, 4, 6, 3, 3, 6, 4};

    /** Cosa sta guardando uno staffer (anche sotto il popup pausa). */
    static final class View {
        Shifts.Section section = Shifts.Section.ESTERNO;
        /** != null: archivio, GIORNO FINITO in sola lettura (snapshot 23:59). */
        LocalDate archive;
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
                    if (v != null && !sig(p, v).equals(h.sig)) {   // (anche a mezzanotte: cambia il giorno e la GUI riparte vuota)
                        redraw(p, h, v);   // cambiata la fascia in corso, un "serve staff", ...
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
            GuiMsg.sendTiny(plugin, p, "&cNon puoi aprire questa sezione: è solo per lo staff e il tuo account non ha un ruolo staff. Chiedi a un admin.");
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
            return;
        }
        View v = views.computeIfAbsent(p.getUniqueId(), k -> new View());
        v.onBack = onBack;
        v.archive = null;
        open(p);
    }

    /**
     * ARCHIVIO (ONDATA 4 punto 5): i turni di un giorno FINITO, in sola lettura (snapshot 23:59 salvato a mezzanotte). back = dove
     * torna la X (il popup ARCHIVIO di INFO TURNI).
     */
    public void openArchive(Player p, LocalDate day, Runnable back) {
        Shifts s = Shifts.of(plugin);
        if (s == null || day == null || !s.isArchived(day)) {
            GuiMsg.send(plugin, p, "&cNon posso mostrare questo giorno: non è nell'archivio dei turni.");
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
            return;
        }
        View v = views.computeIfAbsent(p.getUniqueId(), k -> new View());
        v.onBack = back;
        v.archive = day;
        v.dayOffset = 0;
        v.section = Shifts.Section.ESTERNO;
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
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h && views.containsKey(p.getUniqueId())) {
                redraw(p, h, views.get(p.getUniqueId()));
            }
        }
    }

    /** Aggiornamento da solo: cambia SOLO il titolo (stesso container id), senza chiudere ne' riaprire la GUI; se non riesce la riapre come prima. */
    private void redraw(Player p, Holder h, View v) {
        GuiTitle g = new GuiTitle(plugin);
        drawBoard(g, p, v, 0);
        GuiToast gt = plugin.getGuiToast();
        if (gt != null && gt.retitle(p, h.inventory, g.build())) {
            h.sig = sig(p, v);
            fill(p, h, v);
        } else {
            open(p);
        }
    }

    private LocalDate dateOf(View v) {
        if (v.archive != null) {
            return v.archive;
        }
        return Shifts.today().plusDays(v.dayOffset);
    }

    /** Firma di quello che e' disegnato: se cambia la GUI aperta si ridisegna. */
    private String sig(Player p, View v) {
        Shifts s = Shifts.of(plugin);
        LocalDate d = dateOf(v);
        StringBuilder sb = new StringBuilder();
        sb.append(v.section).append(d).append(v.archive != null ? -2 : s.slotNow()).append(s.onPause(p.getUniqueId()));
        for (int r = 0; r < Shifts.SLOTS; r++) {
            sb.append('|').append(s.staffers(d, r, v.section)).append(s.sectionOf(p.getUniqueId(), d, r))
                    .append(s.isPast(d, r)).append(s.bookingClosed(d, r)).append(v.archive == null && serve(p, v.section, d, r));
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
        String name = v.archive != null ? "TURNI ARCHIVIO" : "TURNI " + v.section.label();
        if (dx == 0) {
            UserProfilePowers.topTitle(plugin, g, name);
        } else {
            UserProfilePowers.topTitleDim(plugin, g, name);
            UserProfilePowers.invVariant(g, UserProfilePowers.INV_HIGH);
        }
        int cur = v.archive == null && v.dayOffset == 0 ? s.slotNow() : -1;
        for (int r = 0; r < Shifts.SLOTS; r++) {
            String rowFont = ROW_FONTS[r];
            boolean live = r == cur;
            if (live) {
                glyph(g, G_NOW, rowFont, NOW_X, NOW_ADV, dx);
            } else if (v.archive == null && v.dayOffset == 0 && s.isPast(d, r)) {
                // ONDATA 5 (B): archivio SENZA orologi/simboli, solo le teste
                glyph(g, G_HOUR_PAST, rowFont, NOW_X, NOW_ADV, dx);   // fascia passata (anche tutto l'archivio): cella grigio scuro
            }
            tinyCentered2(plugin, g, Shifts.slotLabel(r), TIME_CX2, TIME_FONTS[r], "&f", live ? TIME_SHADOW_NOW : TIME_SHADOW, dx);
            List<UUID> list = s.staffers(d, r, v.section);
            boolean closed = s.bookingClosed(d, r);
            Shifts.Section mine = s.sectionOf(me, d, r);
            for (int i = list.size(); i < Shifts.MAX_PER_CELL; i++) {
                // ONDATA 5 (B): archivio = solo teste, nessun simbolo sulle celle libere
                String gl = v.archive != null ? null : emptyGlyph(p, v.section, d, r, closed, mine);
                if (gl != null) {
                    glyph(g, gl, Ondata5Glyphs.TURNI_SYM_FONTS[r], CELL_X0 + 18 * i, Ondata5Glyphs.symAdv(gl), dx);   // ONDATA 5: simbolo grigio, font turni5_r*
                }
            }
        }
        // sezione attiva: tessera verde sopra la blu
        int k = v.section.ordinal();
        glyph(g, String.valueOf((char) (G_TAB_ON + k)), ROW_FONTS[k], TAB_X, TAB_ADV, dx);
    }

    /**
     * Glifo di una casella libera: + / serve staff / lucchetto / segno "orario passato" (G_PAST, segnaposto null). I + RESTANO negli
     * slot liberi anche dopo che ti sei iscritto (ONDATA 4): nella tua sezione restano visibili, in quella dell'altra sezione c'e' il lucchetto.
     */
    private String emptyGlyph(Player p, Shifts.Section sec, LocalDate d, int slot, boolean closed, Shifts.Section mine) {
        if (closed) {
            return G_PAST;
        }
        if (mine != null && mine != sec) {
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
        if (sec == Shifts.Section.INTERNO && d.equals(Shifts.today()) && s.slotNow() == slot && !s.isPast(d, slot)) {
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
        boolean arch = v.archive != null;
        int cur = !arch && v.dayOffset == 0 ? s.slotNow() : -1;
        String day = arch ? DAY_FMT.format(d) : v.dayOffset == 0 ? "oggi" : "domani";

        for (int r = 0; r < Shifts.SLOTS; r++) {
            final int slot = r;
            String label = Shifts.slotLabel(r);
            List<UUID> list = s.staffers(d, r, v.section);
            boolean past = s.isPast(d, r);
            boolean closed = arch || s.bookingClosed(d, r);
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
            } else if (past && !arch) {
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
                    if (own && !past && !arch) {
                        hl.add("");
                        hl.add("&eclicca per liberare il posto");
                    }
                    h.inventory.setItem(sl, Heads.head2d(id, false, "&f" + UserProfilePowers.nameOf(id), lore(hl)));
                    h.actions.remove(sl);
                    if (own && !past && !arch) {
                        h.actions.put(sl, () -> askFree(p, v, slot));
                    }
                    Heads.whenReady(id, () -> {
                        if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == h) {
                            fill(p, h, v);
                        }
                    });
                } else if (arch) {
                    h.inventory.setItem(sl, null);
                    h.actions.remove(sl);
                } else if (closed) {
                    // orario passato: al posto del + c'e' il segno "orario passato" (non si prenota dopo che e' passato)
                    put(h, sl, pane("&8orario passato", List.of("&7fascia: &f" + label, "&7non si puo' piu' prenotare")), null);
                } else if (mine != null && mine != v.section) {
                    put(h, sl, pane("&cposto bloccato", List.of("&7sei gia' in: &f" + mine.label().toLowerCase(Locale.ROOT),
                            "&7una sola sezione per fascia")), null);
                } else {
                    // il + resta anche dopo l'iscrizione: nella propria sezione dice che sei gia' dentro
                    boolean need = serve(p, v.section, d, r);
                    List<String> el = new ArrayList<>();
                    el.add("&7fascia: &f" + label);
                    el.add("&7sezione: &f" + v.section.label().toLowerCase(Locale.ROOT));
                    el.add("&7posti liberi: &f" + (Shifts.MAX_PER_CELL - list.size()));
                    if (mine == null) {
                        el.add("");
                        el.add("&eclicca per prenotare");
                    } else {
                        el.add("&7sei gia' prenotato qui");
                    }
                    put(h, sl, pane(mine != null ? "&7prenotato" : need ? "&eserve staff qui" : "&aprenota", el),
                            mine == null ? () -> book(p, v, slot) : null);
                }
            }
        }
        // sezioni (con la descrizione di a cosa servono)
        for (Shifts.Section sec : Shifts.Section.values()) {
            int n = 0;
            int need = 0;
            for (int r = 0; r < Shifts.SLOTS; r++) {
                n += s.staffers(d, r, sec).size();
                if (!arch && !s.isPast(d, r) && serve(p, sec, d, r)) {
                    need++;
                }
            }
            List<String> l = new ArrayList<>();
            l.add("&7" + sec.description());
            l.add("");
            l.add("&7prenotazioni " + day + ": &f" + n);
            if (!arch) {
                l.add("&7fasce che cercano staff: &f" + need);
            }
            l.add("");
            l.add(sec == v.section ? "&7sezione aperta" : "&eclicca per aprire");
            final Shifts.Section target = sec;
            putAll(h, new int[]{S_TABS[2 * sec.ordinal()], S_TABS[2 * sec.ordinal() + 1]}, pane((sec == v.section ? "&a" : "&f") + sec.label().toLowerCase(Locale.ROOT), l),
                    sec == v.section ? null : () -> {
                        v.section = target;
                        open(p);
                    });
        }
        if (arch) {
            // archivio: solo lettura (niente giorno, niente pausa), la X torna al popup ARCHIVIO
            putAll(h, S_DAY, pane("&fgiorno: " + day, List.of("&7archivio: sola lettura", "&7situazione alle 23:59")), null);
            putAll(h, S_PAUSE, pane("&8pausa", List.of()), null);
        } else {
            int ahead = Math.max(0, plugin.getConfig().getInt("turni.giorni-avanti", 1));
            if (ahead > 0) {
                putAll(h, S_DAY, pane("&fgiorno: " + day, List.of("&7vedi e prenota anche " + (v.dayOffset == 0 ? "domani" : "oggi"),
                        "", "&eclicca per cambiare giorno")), () -> {
                    v.dayOffset = v.dayOffset == 0 ? 1 : 0;
                    open(p);
                });
            }
            boolean paused = s.onPause(me);
            putAll(h, S_PAUSE, pane("&bpausa", paused ? List.of("&7sei in pausa", "", "&eclicca per aprire il timer")
                    : List.of("&7fermi il turno senza warn", "&7il tempo non conta come ore", "", "&eclicca per andare in pausa")), () -> startPause(p));
        }
        putAll(h, S_CLOSE, pane("&cchiudi", List.of()), () -> {
            if (v.onBack != null) {
                v.onBack.run();
            } else {
                p.closeInventory();
            }
        });
    }

    /** Stesso item e stessa azione su piu' slot (pulsanti larghi 2 colonne). */
    private void putAll(Holder h, int[] slots, ItemStack stack, Runnable action) {
        for (int sl : slots) {
            put(h, sl, stack.clone(), action);
        }
    }

    private void book(Player p, View v, int slot) {
        Shifts s = Shifts.of(plugin);
        Shifts.Result r = s.book(p.getUniqueId(), dateOf(v), slot, v.section);
        switch (r) {
            case OK -> {
                // il ridisegno lo fa il listener di Shifts
            }
            case FULL -> deny(p, "Non puoi prenotare: questa fascia è già piena.");
            case CONFLICT -> deny(p, "Non puoi prenotare: in questa fascia sei già prenotato in un'altra sezione.");
            case ALREADY -> deny(p, "Hai già prenotato questa fascia.");
            case PAST -> deny(p, "Non puoi prenotare: questa fascia oraria è già passata.");
            case PAUSED -> deny(p, "Non puoi prenotare mentre sei in pausa: finisci prima la pausa.");
            case TOO_FAR -> deny(p, "Non puoi prenotare così in anticipo: puoi farlo solo per oggi e domani.");
            default -> deny(p, "Non posso fare questa prenotazione: la fascia non è più valida. Riapri la schermata dei turni.");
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
                deny(p, "Non puoi andare in pausa adesso: la pausa si può fare solo durante il tuo turno.");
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
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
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
        tinyCentered2(plugin, g, raw, cx * 2, font, color, shadow, dx);
    }

    /** Come tinyCentered ma con il centro DOPPIO (cx2 = 2 x cx): permette i centri a mezzo pixel (31,5 -> 63). */
    static void tinyCentered2(BlockMania plugin, GuiTitle g, String raw, int cx2, String font, String color, String shadow, int dx) {
        String t = raw == null ? "" : raw.trim();
        if (t.isEmpty()) {
            return;
        }
        int st = (cx2 - Math.max(0, tinyAdvance(t) - 1)) / 2;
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
