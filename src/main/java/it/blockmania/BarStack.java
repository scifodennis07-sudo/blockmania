package it.blockmania;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ordina TUTTE le bossbar di un giocatore.
 *
 * - La principale ("main") sta sempre in cima e non si muove mai.
 * - Le altre sono ordinate per importanza (priorita' piu' alta = piu' in alto).
 * - Se una barra ha la barra di progresso disegnata sotto il testo ("under"), dopo di lei viene
 *   messa una bossbar vuota (spaziatore) cosi' la barra non finisce mai sopra la riga successiva.
 */
public final class BarStack {

    public static final String MAIN = "main";

    private static final class Entry {
        final String key;
        BossBar bar;
        int priority;
        boolean under;
        long order;

        Entry(String key) {
            this.key = key;
        }
    }

    private static final class State {
        final Map<String, Entry> entries = new LinkedHashMap<>();
        final List<BossBar> shown = new ArrayList<>();
        final List<BossBar> spacers = new ArrayList<>();
    }

    private final Map<UUID, State> states = new HashMap<>();
    private final java.util.Set<UUID> hidden = new java.util.HashSet<>();

    /** Nasconde (o rimostra) tutte le barre a un giocatore, ad esempio durante il tutorial. */
    public void hideAll(Player player, boolean hide) {
        if (hide) {
            hidden.add(player.getUniqueId());
        } else {
            hidden.remove(player.getUniqueId());
        }
        State st = states.get(player.getUniqueId());
        if (st != null) {
            layout(player, st);
        }
    }
    private long counter = 0;

    private State state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new State());
    }

    /** Aggiunge o aggiorna una barra e rimette tutto in ordine. */
    public void set(Player player, String key, BossBar bar, int priority, boolean under) {
        State st = state(player);
        Entry e = st.entries.get(key);
        if (e == null) {
            e = new Entry(key);
            e.order = counter++;
            st.entries.put(key, e);
        }
        e.bar = bar;
        e.priority = priority;
        e.under = under;
        layout(player, st);
    }

    /** Cambia solo il flag "under" (barra di progresso sotto il testo) di una barra gia' presente. */
    public void setUnder(Player player, String key, boolean under) {
        State st = states.get(player.getUniqueId());
        if (st == null) {
            return;
        }
        Entry e = st.entries.get(key);
        if (e != null && e.under != under) {
            e.under = under;
            layout(player, st);
        }
    }

    public void remove(Player player, String key) {
        State st = states.get(player.getUniqueId());
        if (st == null || st.entries.remove(key) == null) {
            return;
        }
        layout(player, st);
    }

    public boolean has(Player player, String key) {
        State st = states.get(player.getUniqueId());
        return st != null && st.entries.containsKey(key);
    }

    public BossBar get(Player player, String key) {
        State st = states.get(player.getUniqueId());
        Entry e = st == null ? null : st.entries.get(key);
        return e == null ? null : e.bar;
    }

    /** Toglie tutte le barre al giocatore. */
    public void clear(Player player) {
        State st = states.remove(player.getUniqueId());
        if (st != null) {
            for (BossBar b : st.shown) {
                player.hideBossBar(b);
            }
        }
    }

    public void forget(UUID id) {
        states.remove(id);
        staffBars.remove(id);
        staffStamp.remove(id);
        helperCache.remove(id);
    }

    // ------------------------------------------------------------------
    //  BOSSBAR STAFF (dal jr-mod in su: niente palle/coin/stamina, solo il quadro del lavoro)
    // ------------------------------------------------------------------

    private final Map<UUID, BossBar> staffBars = new HashMap<>();
    private final Map<UUID, Long> staffStamp = new HashMap<>();

    /**
     * Vero se il player va trattato da staff "che non gioca" (jr-mod o piu' in alto): bossbar staff al posto di quella
     * da giocatore, niente stamina. Un sospeso non e' staff (StaffRoles.rolesOf e' vuoto); i ruoli speciali
     * (builder, dev...) non contano. Per i gradi usa AdminCommand.levelOfRole (ordine di adminmania.roles).
     */
    /** Scelta salvata dal giocatore con /bm bossbar set: "staff", "player" o null (= automatico dal grado). */
    public static String barMode(BlockMania plugin, Player player) {
        if (player == null) {
            return null;
        }
        String v = player.getPersistentDataContainer().get(new org.bukkit.NamespacedKey(plugin, "bar_mode"),
                org.bukkit.persistence.PersistentDataType.STRING);
        return "staff".equals(v) || "player".equals(v) ? v : null;
    }

    public static void setBarMode(BlockMania plugin, Player player, String mode) {
        org.bukkit.NamespacedKey k = new org.bukkit.NamespacedKey(plugin, "bar_mode");
        if (mode == null) {
            player.getPersistentDataContainer().remove(k);
        } else {
            player.getPersistentDataContainer().set(k, org.bukkit.persistence.PersistentDataType.STRING, mode);
        }
    }

    public static boolean staffMode(BlockMania plugin, Player player) {
        StaffRoles roles = plugin.getStaffRoles();
        AdminCommand admin = plugin.getAdminCommand();
        if (roles == null || admin == null || player == null) {
            return false;
        }
        if ("player".equals(barMode(plugin, player))) {
            return false;
        }
        if ("staff".equals(barMode(plugin, player)) && !roles.rolesOf(player.getUniqueId()).isEmpty()) {
            return true;
        }
        java.util.List<String> mine = roles.rolesOf(player.getUniqueId());
        if (mine.isEmpty()) {
            return false;
        }
        int need = admin.levelOfRole("jr-mod");
        for (String r : mine) {
            int lv = admin.levelOfRole(r);
            if (lv != Integer.MAX_VALUE && lv >= need) {
                return true;
            }
        }
        return false;
    }

    /** Vero se e' un helper (o jr-helper) sotto il jr-mod: bossbar normale in piu' con le notifiche. */
    public static boolean helperMode(BlockMania plugin, Player player) {
        StaffRoles roles = plugin.getStaffRoles();
        AdminCommand admin = plugin.getAdminCommand();
        if (roles == null || admin == null || player == null || staffMode(plugin, player)) {
            return false;
        }
        int need = admin.levelOfRole("jr-helper");
        for (String r : roles.rolesOf(player.getUniqueId())) {
            int lv = admin.levelOfRole(r);
            if (lv != Integer.MAX_VALUE && lv >= need) {
                return true;
            }
        }
        return false;
    }

    /**
     * Mostra/aggiorna la bossbar staff al posto della principale (chiave MAIN: sta sempre in cima). Si ridisegna al
     * massimo ogni staffbar.refresh-seconds (3); force = subito (cambio di grado). L'incarico con i minuti resta nella
     * sua bossbar sotto.
     */
    public void showStaff(BlockMania plugin, Player player, boolean force) {
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        long every = Math.max(1, plugin.getConfig().getLong("staffbar.refresh-seconds", 3)) * 1000L;
        BossBar bar = staffBars.get(id);
        if (bar != null && !force && now - staffStamp.getOrDefault(id, 0L) < every && has(player, MAIN)
                && get(player, MAIN) == bar) {
            return;
        }
        staffStamp.put(id, now);
        Component title = plugin.bossSegmentsBar(staffSegments(plugin, player), -1, null, null, 0);
        if (bar == null) {
            bar = BossBar.bossBar(title, 1.0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
            staffBars.put(id, bar);
        } else {
            bar.name(title);
        }
        if (get(player, MAIN) != bar) {
            set(player, MAIN, bar, Integer.MAX_VALUE, false);
        }
    }

    /** Toglie la bossbar staff (il player non e' piu' jr-mod+): la principale normale la rimette AmmoManager. */
    public void dropStaff(Player player) {
        BossBar bar = staffBars.remove(player.getUniqueId());
        staffStamp.remove(player.getUniqueId());
        if (bar != null && get(player, MAIN) == bar) {
            remove(player, MAIN);
        }
    }

    private final Map<UUID, Object[]> helperCache = new HashMap<>();

    /** Segmento delle notifiche per l'helper (icona piccola + numero), ricalcolato al massimo ogni pochi secondi. */
    public String helperSegment(BlockMania plugin, Player player) {
        long now = System.currentTimeMillis();
        long every = Math.max(1, plugin.getConfig().getLong("staffbar.refresh-seconds", 3)) * 1000L;
        Object[] c = helperCache.get(player.getUniqueId());
        if (c != null && now - (Long) c[0] < every) {
            return (String) c[1];
        }
        int n = notificationsOf(plugin, player);
        String icon = "staff_o4_notifiche_s";
        String seg = "{icon:" + icon + "} " + numColor(plugin, n > 0 ? 1 : 0, false) + n;
        helperCache.put(player.getUniqueId(), new Object[]{now, seg});
        return seg;
    }

    private static String numColor(BlockMania plugin, int n, boolean urgent) {
        var c = plugin.getConfig();
        if (urgent) {
            return c.getString("staffbar.color-urgent", "&#ffcd28");
        }
        return n > 0 ? c.getString("staffbar.color-normal", "&f") : c.getString("staffbar.color-zero", "&#9a9a9a");
    }

    private static int notificationsOf(BlockMania plugin, Player player) {
        StaffBoard board = plugin.getStaffBoard();
        return board == null ? 0 : board.notificationsOf(player);
    }

    private java.util.List<String> staffSegments(BlockMania plugin, Player player) {
        var c = plugin.getConfig();
        long waitMs = Math.max(1, c.getLong("staffbar.wait-minutes", 10)) * 60_000L;
        long now = System.currentTimeMillis();
        int open = 0;
        int waiting = 0;
        Tickets tk = plugin.getTickets();
        if (tk != null) {
            for (Tickets.StaffTicket v : tk.staffTickets(player.getUniqueId())) {
                if (v.status() == 2) {
                    continue;
                }
                open++;
                // aspetta da troppo: l'ultimo messaggio e' del player (o del ticket) e nessuno ha risposto da tempo
                if (!v.lastFromStaff() && now - v.lastTime() >= waitMs) {
                    waiting++;
                }
            }
        }
        int tasks = 0;
        StaffTasks st = plugin.getStaffTasks();
        if (st != null) {
            for (StaffTasks.Task k : st.list(StaffTasks.Status.APERTA)) {
                for (StaffTasks.Order o : k.orders()) {
                    if (o.status() == StaffTasks.Status.APERTA && st.chargeOn(k.id(), o.id()) == null
                            && st.canTake(player, k, o) == null) {
                        tasks++;
                    }
                }
            }
        }
        int staffOnline = 0;
        StaffRoles roles = plugin.getStaffRoles();
        for (Player on : Bukkit.getOnlinePlayers()) {
            if (roles != null && !roles.rolesOf(on.getUniqueId()).isEmpty()) {
                staffOnline++;
            }
        }
        var cf = plugin.getConfig();
        String iTicket = "staff_o4_ticket";
        String iTask = "staff_o4_task";
        String iNotif = "staff_o4_notifiche";
        String iPlayers = "staff_o4_player";
        String iStaff = "staff_o4_staff";
        int notif = notificationsOf(plugin, player);
        // ONDATA 4: TICKET + TASK nello STESSO background, PLAYER + STAFF nello stesso, NOTIFICHE per ultima (background proprio).
        // Giallo = urgenza ticket, grigio = zero. Icone: le nuove piccole staff_o4_* (config staffbar.icons).
        String gap = cf.getString("staffbar.gap", "  ");
        java.util.List<String> out = new ArrayList<>();
        out.add(item(plugin, iTicket, "staffbar.labels.tickets", "TICKET", open, waiting > 0)
                + gap + item(plugin, iTask, "staffbar.labels.tasks", "TASK", tasks, false));
        out.add(item(plugin, iPlayers, "staffbar.labels.players", "PLAYER", Bukkit.getOnlinePlayers().size(), false)
                + gap + item(plugin, iStaff, "staffbar.labels.staff", "STAFF", staffOnline, false));
        out.add(item(plugin, iNotif, "staffbar.labels.notifications", "NOTIFICHE", notif, false));
        return out;
    }

    /** Una voce della barra: icona + etichetta + numero (il colore dipende dal valore). */
    private static String item(BlockMania plugin, String icon, String labelKey, String labelDefault, int n, boolean urgent) {
        return "{icon:" + icon + "} " + labelColor(plugin) + plugin.getConfig().getString(labelKey, labelDefault) + " "
                + numColor(plugin, n, urgent) + n;
    }

    private static String labelColor(BlockMania plugin) {
        return plugin.getConfig().getString("staffbar.label-color", "&f");
    }

    private void layout(Player player, State st) {
        List<Entry> others = new ArrayList<>();
        Entry main = null;
        for (Entry e : st.entries.values()) {
            if (MAIN.equals(e.key)) {
                main = e;
            } else {
                others.add(e);
            }
        }
        others.sort(Comparator.<Entry>comparingInt(e -> -e.priority).thenComparingLong(e -> e.order));
        List<Entry> ordered = new ArrayList<>();
        if (main != null) {
            ordered.add(main);
        }
        ordered.addAll(others);

        List<BossBar> desired = new ArrayList<>();
        int spacerIndex = 0;
        for (int i = 0; i < ordered.size(); i++) {
            Entry e = ordered.get(i);
            desired.add(e.bar);
            if (e.under && i < ordered.size() - 1) {
                while (st.spacers.size() <= spacerIndex) {
                    st.spacers.add(BossBar.bossBar(Component.empty(), 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS));
                }
                desired.add(st.spacers.get(spacerIndex++));
            }
        }

        if (hidden.contains(player.getUniqueId())) {
            desired.clear();
        }
        int first = 0;
        while (first < st.shown.size() && first < desired.size() && st.shown.get(first) == desired.get(first)) {
            first++;
        }
        for (int i = st.shown.size() - 1; i >= first; i--) {
            player.hideBossBar(st.shown.get(i));
        }
        for (int i = first; i < desired.size(); i++) {
            player.showBossBar(desired.get(i));
        }
        st.shown.clear();
        st.shown.addAll(desired);
    }
}
