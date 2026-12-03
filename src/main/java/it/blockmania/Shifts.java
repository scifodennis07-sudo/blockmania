package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TURNI STAFF (docs/ONDATA_3_TURNI.md): dati e conti. La grafica e' in ShiftsGui / PauseGui, la pagina info in InfoTurniGui.
 * <ul>
 *     <li>6 fasce da 2 ore (10-12, 13-15, 15-17, 17-19, 20-22, 22-24), 2 sezioni (ESTERNO = fuori da Minecraft: assistenza Discord,
 *     Forum ecc.; INTERNO = dentro il gioco: task, ticket ecc.), max 5 staffer per fascia/sezione, prenotazioni per giorno.
 *     Un player non puo' avere due sezioni nella stessa fascia.</li>
 *     <li>ONDATA 4: a MEZZANOTTE il giorno finito viene salvato in shifts-archive.yml (snapshot 23:59: prenotazioni + statistiche) e
 *     tolto dai turni attivi; la pausa non terminata si chiude a 23:59:59 col motivo "reset di mezzanotte". Se il server era spento
 *     a mezzanotte il recupero avviene all'avvio (start). API per le altre GUI: archiveDays, archiveSummary, totalWorkedHours,
 *     totalPauseHours.</li>
 *     <li>Carenza / bisogno: serveStaff() (fascia vicina con meno staffer del minimo, oppure bisogno segnalato con setNeed).</li>
 *     <li>Pause persistenti: l'inizio e' salvato subito, il timer continua anche offline / dopo un crash; il motivo si scrive alla fine.</li>
 *     <li>Presenza (entrata/uscita dal server, con battito ogni minuto) per contare le ore: ore = (fascia prenotata
 *     e player online) meno le pause.</li>
 * </ul>
 * Dati in plugins/BlockMania/shifts.yml. Solo main thread. Contratto per InfoTurniGui: of, workedHours, pauseHours,
 * hoursBySlot (6 valori), weeklyHours, onPause.
 */
public final class Shifts implements Listener {

    public static final int SLOTS = 6;
    private static final int[] START = {10, 13, 15, 17, 20, 22};
    private static final int[] END = {12, 15, 17, 19, 22, 24};
    /** Staffer per fascia/sezione (le caselle disegnate sono 5). */
    public static final int MAX_PER_CELL = 5;
    /** Motivo scritto sulla pausa chiusa dal reset di mezzanotte. */
    public static final String RESET_REASON = "reset di mezzanotte";

    static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24L * HOUR;

    /**
     * Le 2 sezioni (ONDATA 4). ESTERNO = tutto cio' che e' fuori da Minecraft (assistenza su Discord, Forum ecc.);
     * INTERNO = dentro il gioco (task, ticket in game ecc.).
     */
    public enum Section {
        ESTERNO("esterno", "ESTERNO",
                "Fuori da Minecraft: assistenza su Discord, risposte sul Forum e tutto cio' che non e' dentro il gioco."),
        INTERNO("interno", "INTERNO",
                "Dentro il gioco: task, ticket in game e controllo dei player online.");

        private final String key;
        private final String label;
        private final String description;

        Section(String key, String label, String description) {
            this.key = key;
            this.label = label;
            this.description = description;
        }

        public String key() {
            return key;
        }

        public String label() {
            return label;
        }

        /** A cosa serve la sezione (per le lore della GUI). */
        public String description() {
            return description;
        }

        static Section ofKey(String k) {
            for (Section s : values()) {
                if (s.key.equalsIgnoreCase(k)) {
                    return s;
                }
            }
            return null;
        }

        /** Chiavi vecchie di shifts.yml (3 sezioni): discord e forum -> ESTERNO, ingame -> INTERNO. */
        static Section ofLegacyKey(String k) {
            Section s = ofKey(k);
            if (s != null) {
                return s;
            }
            if ("discord".equalsIgnoreCase(k) || "forum".equalsIgnoreCase(k)) {
                return ESTERNO;
            }
            return "ingame".equalsIgnoreCase(k) ? INTERNO : null;
        }
    }

    private static final int SECS = Section.values().length;

    public enum Result { OK, FULL, CONFLICT, PAST, ALREADY, PAUSED, TOO_FAR, BAD }

    /** Una pausa conclusa (end = 0 mai usato qui: la pausa in corso sta in pauseStart). */
    public record Pause(long start, long end, String reason) {
    }

    /** Livello della barra a colori (config turni.soglie): da = ore settimanali da cui vale, colore = #rrggbb. */
    public record Level(String key, double from, String color) {
    }

    private final BlockMania plugin;
    private final File file;
    private final File archiveFile;
    /** giorno -> liste (fascia * SECS + sezione) di staffer, nell'ordine di prenotazione (la prima casella e' la prima). Solo giorni NON archiviati. */
    private final Map<LocalDate, List<List<UUID>>> days = new TreeMap<>();
    /** Archivio dei giorni finiti (snapshot di mezzanotte). */
    private final Map<LocalDate, ArchiveDay> archive = new TreeMap<>();
    /** Tutti i giorni prima di questo sono gia' archiviati (null = archivio mai usato). */
    private LocalDate archivedUntil;
    private BukkitTask rolloverTask;
    private final AtomicLong archiveSeq = new AtomicLong();
    private final Map<UUID, Long> pauseActive = new HashMap<>();
    private final Map<UUID, List<Pause>> pauseLog = new HashMap<>();
    private final Map<UUID, List<long[]>> presence = new HashMap<>();
    private final Map<UUID, Long> presenceOpen = new HashMap<>();
    private final Map<UUID, Long> presenceSeen = new HashMap<>();
    private final Map<Section, Boolean> needs = new java.util.EnumMap<>(Section.class);
    private final List<Runnable> listeners = new ArrayList<>();
    private final AtomicLong saveSeq = new AtomicLong();
    private BukkitTask heartbeat;

    /** Snapshot di un giorno finito: prenotazioni e statistiche (hours, pauseHours, pauses) per staffer. */
    private static final class ArchiveDay {
        final LocalDate date;
        long saved;
        final List<List<UUID>> cells = new ArrayList<>();
        /** staffer -> {ore fatte, ore di pausa, numero pause} */
        final Map<UUID, double[]> per = new LinkedHashMap<>();

        ArchiveDay(LocalDate date) {
            this.date = date;
            for (int i = 0; i < SLOTS * SECS; i++) {
                cells.add(new ArrayList<>());
            }
        }
    }

    public Shifts(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "shifts.yml");
        this.archiveFile = new File(plugin.getDataFolder(), "shifts-archive.yml");
    }

    /** Punto d'accesso per le altre classi (InfoTurniGui). */
    public static Shifts of(BlockMania p) {
        return p.getShifts();
    }

    // ==================================================================
    //  Fasce
    // ==================================================================

    public static String slotLabel(int slot) {
        return START[slot] + "-" + END[slot];
    }

    public static int slotStartHour(int slot) {
        return START[slot];
    }

    public static LocalDate today() {
        return LocalDate.now(ROME);
    }

    static long startOf(LocalDate d, int slot) {
        return d.atStartOfDay(ROME).plusHours(START[slot]).toInstant().toEpochMilli();
    }

    static long endOf(LocalDate d, int slot) {
        return d.atStartOfDay(ROME).plusHours(END[slot]).toInstant().toEpochMilli();
    }

    /** Fascia in corso adesso (0..5) o -1 (pranzo, cena, notte). */
    public int slotNow() {
        long now = System.currentTimeMillis();
        LocalDate d = today();
        for (int i = 0; i < SLOTS; i++) {
            if (now >= startOf(d, i) && now < endOf(d, i)) {
                return i;
            }
        }
        return -1;
    }

    /** True se la fascia e' gia' finita. */
    public boolean isPast(LocalDate d, int slot) {
        return endOf(d, slot) <= System.currentTimeMillis();
    }

    /**
     * True se non si puo' piu' prenotare la fascia (si prenota PRIMA dell'orario, mai dopo che e' passato): di default quando la
     * fascia e' finita (config turni.prenota-fino: fine); con "inizio" gia' dall'inizio della fascia. Nella GUI al posto del + va
     * il segno "orario passato".
     */
    public boolean bookingClosed(LocalDate d, int slot) {
        if ("inizio".equalsIgnoreCase(plugin.getConfig().getString("turni.prenota-fino", "fine"))) {
            return startOf(d, slot) <= System.currentTimeMillis();
        }
        return isPast(d, slot);
    }

    // ==================================================================
    //  Prenotazioni
    // ==================================================================

    /** Liste del giorno: quelle attive, altrimenti quelle dell'archivio, altrimenti null. */
    private List<List<UUID>> dayCells(LocalDate d) {
        List<List<UUID>> day = days.get(d);
        if (day != null) {
            return day;
        }
        ArchiveDay a = archive.get(d);
        return a == null ? null : a.cells;
    }

    private List<UUID> cell(LocalDate d, int slot, Section s, boolean create) {
        List<List<UUID>> day = create ? days.get(d) : dayCells(d);
        if (day == null) {
            if (!create) {
                return null;
            }
            day = new ArrayList<>();
            for (int i = 0; i < SLOTS * SECS; i++) {
                day.add(new ArrayList<>());
            }
            days.put(d, day);
        }
        return day.get(slot * SECS + s.ordinal());
    }

    /** Staffer prenotati (copia), nell'ordine da sinistra. */
    public List<UUID> staffers(LocalDate d, int slot, Section s) {
        if (slot < 0 || slot >= SLOTS) {
            return new ArrayList<>();
        }
        List<UUID> c = cell(d, slot, s, false);
        return c == null ? new ArrayList<>() : new ArrayList<>(c);
    }

    /** Sezione in cui u e' prenotato in quella fascia, o null. */
    public Section sectionOf(UUID u, LocalDate d, int slot) {
        for (Section s : Section.values()) {
            List<UUID> c = cell(d, slot, s, false);
            if (c != null && c.contains(u)) {
                return s;
            }
        }
        return null;
    }

    /** True se u e' prenotato nella fascia in corso adesso (qualunque sezione). */
    public boolean inShift(UUID u) {
        int now = slotNow();
        return now >= 0 && sectionOf(u, today(), now) != null;
    }

    public Result book(UUID u, LocalDate d, int slot, Section s) {
        if (u == null || s == null || d == null || slot < 0 || slot >= SLOTS) {
            return Result.BAD;
        }
        int ahead = Math.max(0, plugin.getConfig().getInt("turni.giorni-avanti", 1));
        LocalDate t = today();
        if (d.isBefore(t) || bookingClosed(d, slot)) {
            return Result.PAST;
        }
        if (d.isAfter(t.plusDays(ahead))) {
            return Result.TOO_FAR;
        }
        if (onPause(u)) {
            return Result.PAUSED;
        }
        Section have = sectionOf(u, d, slot);
        if (have == s) {
            return Result.ALREADY;
        }
        if (have != null) {
            return Result.CONFLICT;   // una sola sezione per fascia
        }
        List<UUID> c = cell(d, slot, s, true);
        if (c.size() >= MAX_PER_CELL) {
            return Result.FULL;
        }
        c.add(u);   // primo slot libero da sinistra
        changed(true);
        return Result.OK;
    }

    /** Libera il posto (gli altri scalano a sinistra). */
    public boolean cancel(UUID u, LocalDate d, int slot, Section s) {
        if (slot < 0 || slot >= SLOTS || s == null || archive.containsKey(d)) {
            return false;
        }
        List<UUID> c = cell(d, slot, s, false);
        if (c == null || !c.remove(u)) {
            return false;
        }
        changed(true);
        return true;
    }

    // ==================================================================
    //  Carenza / bisogno
    // ==================================================================

    /**
     * "Serve staff qui": la fascia (non finita) comincia entro turni.serve-staff.anticipo-minuti (o e' in corso) e ha meno di
     * turni.serve-staff.minimo staffer in quella sezione; oppure, per la fascia in corso, e' stato segnalato un bisogno con setNeed.
     */
    public boolean serveStaff(Section s, LocalDate d, int slot) {
        if (isPast(d, slot)) {
            return false;
        }
        long now = System.currentTimeMillis();
        long start = startOf(d, slot);
        boolean live = now >= start;
        long lead = Math.max(0, plugin.getConfig().getLong("turni.serve-staff.anticipo-minuti", 120)) * 60_000L;
        if (!live && start - now > lead) {
            return false;
        }
        int min = Math.max(0, plugin.getConfig().getInt("turni.serve-staff.minimo", 1));
        List<UUID> c = cell(d, slot, s, false);
        if ((c == null ? 0 : c.size()) < min) {
            return true;
        }
        return live && Boolean.TRUE.equals(needs.get(s));
    }

    /**
     * HOOK bisogno: altri sistemi (coda ticket, bot discord, forum) possono segnalare che una sezione ha bisogno di staff adesso.
     * Vale per la fascia in corso. ShiftsGui aggiunge da solo il bisogno "ticket liberi" per IN GAME.
     */
    public void setNeed(Section s, boolean need) {
        boolean old = Boolean.TRUE.equals(needs.get(s));
        needs.put(s, need);
        if (old != need) {
            fire();
        }
    }

    /**
     * HOOK WARN AUTOMATICO (NON implementato, decisione di Dennis: "senza pausa se ti allontani = motivo di warn"):
     * da chiamare quando uno staffer prenotato nella fascia in corso e' lontano/inattivo senza essere in pausa. Qui andra' il
     * warn (config turni.warn-command, es. "warn %player% allontanato dal turno senza pausa"). Oggi non fa niente e nessuno lo chiama.
     */
    public void onAwayWithoutPause(UUID staffer, int slot, long awayMs) {
        // volutamente vuoto
    }

    // ==================================================================
    //  Pause
    // ==================================================================

    public boolean onPause(UUID u) {
        return u != null && pauseActive.containsKey(u);
    }

    /** Inizio della pausa in corso (ms), 0 se non e' in pausa. */
    public long pauseStart(UUID u) {
        Long v = pauseActive.get(u);
        return v == null ? 0L : v;
    }

    /** Mette in pausa adesso (salvato subito). False se era gia' in pausa. */
    public boolean startPause(UUID u) {
        if (u == null || pauseActive.containsKey(u)) {
            return false;
        }
        pauseActive.put(u, System.currentTimeMillis());
        save(false);
        fire();
        return true;
    }

    /** Finisce la pausa col motivo; ritorna la pausa conclusa o null se non era in pausa. */
    public Pause endPause(UUID u, String reason) {
        Long start = pauseActive.remove(u);
        if (start == null) {
            return null;
        }
        String r = reason == null ? "" : reason.trim();
        if (r.length() > 200) {
            r = r.substring(0, 200);
        }
        Pause p = new Pause(start, Math.max(start, System.currentTimeMillis()), r);
        pauseLog.computeIfAbsent(u, k -> new ArrayList<>()).add(p);
        save(false);
        fire();
        return p;
    }

    public List<Pause> pauses(UUID u) {
        List<Pause> l = pauseLog.get(u);
        return l == null ? new ArrayList<>() : new ArrayList<>(l);
    }

    // ==================================================================
    //  Ore (contratto per InfoTurniGui)
    // ==================================================================

    /** Ore di turno fatte negli ultimi days giorni: fasce prenotate con il player online, meno le pause. */
    public double workedHours(UUID u, int days) {
        double t = 0;
        for (double h : hoursBySlot(u, days)) {
            t += h;
        }
        return t;
    }

    /** Ore di pausa totali negli ultimi days giorni (pause chiuse e in corso). */
    public double pauseHours(UUID u, int days) {
        long now = System.currentTimeMillis();
        long from = now - Math.max(1, days) * DAY;
        List<long[]> win = new ArrayList<>();
        win.add(new long[]{from, now});
        return total(intersect(merged(pausesOf(u, now)), win)) / (double) HOUR;
    }

    /** Ore fatte per ciascuna delle 6 fasce (10-12, 13-15, 15-17, 17-19, 20-22, 22-24) negli ultimi days giorni. */
    public double[] hoursBySlot(UUID u, int days) {
        double[] out = new double[SLOTS];
        long now = System.currentTimeMillis();
        long from = now - Math.max(1, days) * DAY;
        List<long[]> pres = merged(presenceOf(u, now));
        List<long[]> pau = merged(pausesOf(u, now));
        LocalDate first = Instant.ofEpochMilli(from).atZone(ROME).toLocalDate();
        LocalDate last = Instant.ofEpochMilli(now).atZone(ROME).toLocalDate();
        for (LocalDate d = first; !d.isAfter(last); d = d.plusDays(1)) {
            if (dayCells(d) == null) {
                continue;
            }
            for (int s = 0; s < SLOTS; s++) {
                if (sectionOf(u, d, s) == null) {
                    continue;
                }
                List<long[]> win = new ArrayList<>();
                win.add(new long[]{Math.max(from, startOf(d, s)), Math.min(now, endOf(d, s))});
                out[s] += total(subtract(intersect(merged(win), pres), pau)) / (double) HOUR;
            }
        }
        return out;
    }

    /** Ore degli ultimi 7 giorni. */
    public double weeklyHours(UUID u) {
        return workedHours(u, 7);
    }

    /** Minimo settimanale (config turni.minimo-settimanale, 14). Nascosto allo staffer. */
    public double weeklyMinimum() {
        return Math.max(0.5, plugin.getConfig().getDouble("turni.minimo-settimanale", 14.0));
    }

    /** Livelli della barra (config turni.soglie), dal piu' basso. */
    public List<Level> levels() {
        List<Level> out = new ArrayList<>();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("turni.soglie");
        if (sec != null) {
            for (String k : sec.getKeys(false)) {
                out.add(new Level(k, sec.getDouble(k + ".da", 0), sec.getString(k + ".colore", "#ffffff")));
            }
        }
        out.sort((a, b) -> Double.compare(a.from(), b.from()));
        return out;
    }

    /** Livello per le ore settimanali date (l'ultimo con da <= ore); null se la config non ha soglie. */
    public Level levelOf(double hours) {
        Level best = null;
        for (Level l : levels()) {
            if (hours + 1e-9 >= l.from()) {
                best = l;
            }
        }
        return best;
    }

    // ---------- intervalli ----------

    private List<long[]> presenceOf(UUID u, long now) {
        List<long[]> out = new ArrayList<>();
        List<long[]> l = presence.get(u);
        if (l != null) {
            out.addAll(l);
        }
        Long open = presenceOpen.get(u);
        if (open != null) {
            out.add(new long[]{open, now});
        }
        return out;
    }

    private List<long[]> pausesOf(UUID u, long now) {
        List<long[]> out = new ArrayList<>();
        List<Pause> l = pauseLog.get(u);
        if (l != null) {
            for (Pause p : l) {
                out.add(new long[]{p.start(), p.end()});
            }
        }
        Long a = pauseActive.get(u);
        if (a != null) {
            out.add(new long[]{a, now});
        }
        return out;
    }

    private static List<long[]> merged(List<long[]> in) {
        List<long[]> s = new ArrayList<>();
        for (long[] a : in) {
            if (a[1] > a[0]) {
                s.add(a);
            }
        }
        s.sort((x, y) -> Long.compare(x[0], y[0]));
        List<long[]> out = new ArrayList<>();
        for (long[] a : s) {
            if (!out.isEmpty() && a[0] <= out.get(out.size() - 1)[1]) {
                long[] l = out.get(out.size() - 1);
                l[1] = Math.max(l[1], a[1]);
            } else {
                out.add(new long[]{a[0], a[1]});
            }
        }
        return out;
    }

    private static List<long[]> intersect(List<long[]> a, List<long[]> b) {
        List<long[]> out = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < a.size() && j < b.size()) {
            long lo = Math.max(a.get(i)[0], b.get(j)[0]);
            long hi = Math.min(a.get(i)[1], b.get(j)[1]);
            if (hi > lo) {
                out.add(new long[]{lo, hi});
            }
            if (a.get(i)[1] < b.get(j)[1]) {
                i++;
            } else {
                j++;
            }
        }
        return out;
    }

    private static List<long[]> subtract(List<long[]> a, List<long[]> b) {
        List<long[]> out = new ArrayList<>();
        for (long[] x : a) {
            long cur = x[0];
            for (long[] y : b) {
                if (y[1] <= cur) {
                    continue;
                }
                if (y[0] >= x[1]) {
                    break;
                }
                if (y[0] > cur) {
                    out.add(new long[]{cur, y[0]});
                }
                cur = Math.max(cur, y[1]);
                if (cur >= x[1]) {
                    break;
                }
            }
            if (cur < x[1]) {
                out.add(new long[]{cur, x[1]});
            }
        }
        return out;
    }

    private static long total(List<long[]> a) {
        long t = 0;
        for (long[] x : a) {
            t += x[1] - x[0];
        }
        return t;
    }

    // ==================================================================
    //  Notifiche di cambiamento
    // ==================================================================

    /** Chiamato (main thread) quando cambiano prenotazioni o pause: le GUI aperte si ridisegnano. */
    public void addListener(Runnable r) {
        listeners.add(r);
    }

    private void changed(boolean saveNow) {
        if (saveNow) {
            save(false);
        }
        fire();
    }

    private void fire() {
        for (Runnable r : new ArrayList<>(listeners)) {
            try {
                r.run();
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("shifts: " + ex.getMessage());
            }
        }
    }

    // ==================================================================
    //  Staff e presenza
    // ==================================================================

    /** Stessa regola della staffboard: non sospeso e (ruolo staff / OP). */
    static boolean isStaff(BlockMania plugin, Player p) {
        StaffDiscipline d = plugin.getStaffDiscipline();
        if (d != null && d.isSuspended(p.getUniqueId())) {
            return false;
        }
        Tickets t = plugin.getTickets();
        if (t != null) {
            return t.staffAccess(p);
        }
        AdminCommand a = plugin.getAdminCommand();
        return p.isOp() || (a != null && a.level(p) > 0);
    }

    public void start() {
        load();
        loadArchive();
        rollover();   // recupero: se il server era spento a mezzanotte (o piu' giorni) archivia e chiude le pause adesso
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isStaff(plugin, p)) {
                presenceOpen.put(p.getUniqueId(), now);
                presenceSeen.put(p.getUniqueId(), now);
            }
        }
        heartbeat = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long t = System.currentTimeMillis();
            boolean any = false;
            for (UUID id : new ArrayList<>(presenceOpen.keySet())) {
                if (Bukkit.getPlayer(id) == null) {
                    closeSession(id, presenceSeen.getOrDefault(id, t));
                } else {
                    presenceSeen.put(id, t);
                }
                any = true;
            }
            if (any) {
                save(false);
            }
        }, 1200L, 1200L);
        // mezzanotte: controllo ogni secondo se la data (Europe/Rome) e' cambiata
        rolloverTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (archivedUntil == null || today().isAfter(archivedUntil)) {
                rollover();
            }
        }, 20L, 20L);
    }

    public void stop() {
        if (heartbeat != null) {
            heartbeat.cancel();
            heartbeat = null;
        }
        if (rolloverTask != null) {
            rolloverTask.cancel();
            rolloverTask = null;
        }
        long now = System.currentTimeMillis();
        for (UUID id : new ArrayList<>(presenceOpen.keySet())) {
            closeSession(id, now);
        }
        save(true);
        saveArchive(true);
    }

    private void closeSession(UUID id, long end) {
        Long open = presenceOpen.remove(id);
        presenceSeen.remove(id);
        if (open != null && end > open) {
            presence.computeIfAbsent(id, k -> new ArrayList<>()).add(new long[]{open, end});
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (isStaff(plugin, p) && !presenceOpen.containsKey(p.getUniqueId())) {
            long now = System.currentTimeMillis();
            presenceOpen.put(p.getUniqueId(), now);
            presenceSeen.put(p.getUniqueId(), now);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (presenceOpen.containsKey(id)) {
            closeSession(id, System.currentTimeMillis());
            save(false);
        }
    }

    // ==================================================================
    //  Mezzanotte: reset, archivio, pause (ONDATA 4)
    // ==================================================================

    private static long dayStart(LocalDate d) {
        return d.atStartOfDay(ROME).toInstant().toEpochMilli();
    }

    /** Primo giorno per cui esistono dati (prenotazioni o pause), null se non ce ne sono. */
    private LocalDate earliestKnown() {
        LocalDate best = null;
        for (LocalDate d : days.keySet()) {
            if (best == null || d.isBefore(best)) {
                best = d;
            }
        }
        for (List<Pause> l : pauseLog.values()) {
            for (Pause p : l) {
                LocalDate d = Instant.ofEpochMilli(p.start()).atZone(ROME).toLocalDate();
                if (best == null || d.isBefore(best)) {
                    best = d;
                }
            }
        }
        return best;
    }

    /**
     * Reset di mezzanotte (anche come recupero all'avvio). 1) le pause non terminate iniziate prima di oggi si chiudono a 23:59:59
     * del giorno in cui sono iniziate, motivo RESET_REASON; 2) ogni giorno finito (dall'ultimo archiviato a ieri) viene salvato in
     * shifts-archive.yml (snapshot) e tolto dai turni attivi, cosi' la GUI riparte vuota per il giorno nuovo.
     */
    private void rollover() {
        LocalDate t = today();
        long mid = dayStart(t);
        boolean changed = false;
        for (UUID id : new ArrayList<>(pauseActive.keySet())) {
            long st = pauseActive.get(id);
            if (st >= mid) {
                continue;
            }
            LocalDate sd = Instant.ofEpochMilli(st).atZone(ROME).toLocalDate();
            long end = Math.max(st, dayStart(sd.plusDays(1)) - 1000L);   // 23:59:59
            pauseActive.remove(id);
            pauseLog.computeIfAbsent(id, k -> new ArrayList<>()).add(new Pause(st, end, RESET_REASON));
            changed = true;
        }
        LocalDate from = archivedUntil;
        if (from == null) {
            from = earliestKnown();
            if (from == null || from.isAfter(t)) {
                from = t;
            }
        }
        int done = 0;
        for (LocalDate d = from; d.isBefore(t); d = d.plusDays(1)) {
            archiveDay(d);
            days.remove(d);
            done++;
        }
        days.keySet().removeIf(d -> d.isBefore(t));
        boolean first = archivedUntil == null || !archivedUntil.equals(t);
        archivedUntil = t;
        if (changed || done > 0) {
            save(false);
        }
        if (first || done > 0) {
            saveArchive(false);
        }
        if (changed || done > 0) {
            plugin.getLogger().info("turni: mezzanotte, archiviati " + done + " giorni, pause chiuse: " + changed);
            fire();
        }
    }

    /** Snapshot del giorno d (prenotazioni + statistiche). Un giorno senza niente non si salva. */
    private void archiveDay(LocalDate d) {
        if (archive.containsKey(d)) {
            return;
        }
        long now = System.currentTimeMillis();
        long w0 = dayStart(d);
        long w1 = Math.min(now, dayStart(d.plusDays(1)));
        List<long[]> dayWin = new ArrayList<>();
        dayWin.add(new long[]{w0, w1});
        ArchiveDay a = new ArchiveDay(d);
        a.saved = now;
        List<List<UUID>> live = days.get(d);
        java.util.Set<UUID> who = new java.util.LinkedHashSet<>();
        if (live != null) {
            for (int i = 0; i < live.size(); i++) {
                a.cells.get(i).addAll(live.get(i));
                who.addAll(live.get(i));
            }
        }
        java.util.Set<UUID> all = new java.util.LinkedHashSet<>(who);
        all.addAll(pauseLog.keySet());
        all.addAll(pauseActive.keySet());
        for (UUID u : all) {
            List<long[]> pres = merged(presenceOf(u, now));
            List<long[]> pau = merged(pausesOf(u, now));
            double hours = 0;
            for (int s = 0; live != null && s < SLOTS; s++) {
                boolean booked = false;
                for (int k = 0; k < SECS; k++) {
                    booked |= live.get(s * SECS + k).contains(u);
                }
                if (!booked) {
                    continue;
                }
                List<long[]> win = new ArrayList<>();
                win.add(new long[]{Math.max(w0, startOf(d, s)), Math.min(w1, endOf(d, s))});
                hours += total(subtract(intersect(merged(win), pres), pau)) / (double) HOUR;
            }
            double pauseHours = total(intersect(pau, dayWin)) / (double) HOUR;
            int count = 0;
            for (long[] p : pausesOf(u, now)) {
                if (p[1] > w0 && p[0] < w1) {
                    count++;
                }
            }
            if (hours > 0 || pauseHours > 0 || count > 0 || who.contains(u)) {
                a.per.put(u, new double[]{hours, pauseHours, count});
            }
        }
        if (who.isEmpty() && a.per.isEmpty()) {
            return;
        }
        archive.put(d, a);
    }

    // ---------- API archivio (per Marco6 e Chiara6) ----------

    /** Giorni archiviati, dal piu' recente al piu' vecchio. */
    public List<LocalDate> archiveDays() {
        List<LocalDate> out = new ArrayList<>(archive.keySet());
        java.util.Collections.reverse(out);
        return out;
    }

    /** Vero se il giorno e' nell'archivio. */
    public boolean isArchived(LocalDate d) {
        return d != null && archive.containsKey(d);
    }

    /**
     * Info generali di un giorno archiviato (mappa vuota se non c'e'). Chiavi: "date" (LocalDate), "saved" (Long, ms dello snapshot),
     * "staffers" (Integer, staffer iscritti ai turni), "hours" (Double, ore totali di turno fatte), "pauseHours" (Double),
     * "pauses" (Integer, numero di pause), "bookings" (Integer, prenotazioni totali), "esterno" / "interno" (Integer, prenotazioni
     * per sezione).
     */
    public Map<String, Object> archiveSummary(LocalDate d) {
        Map<String, Object> m = new LinkedHashMap<>();
        ArchiveDay a = d == null ? null : archive.get(d);
        if (a == null) {
            return m;
        }
        java.util.Set<UUID> booked = new java.util.HashSet<>();
        int[] perSec = new int[SECS];
        int bookings = 0;
        for (int i = 0; i < a.cells.size(); i++) {
            perSec[i % SECS] += a.cells.get(i).size();
            bookings += a.cells.get(i).size();
            booked.addAll(a.cells.get(i));
        }
        double hours = 0;
        double pauseHours = 0;
        int pauses = 0;
        for (double[] v : a.per.values()) {
            hours += v[0];
            pauseHours += v[1];
            pauses += (int) v[2];
        }
        m.put("date", a.date);
        m.put("saved", a.saved);
        m.put("staffers", booked.size());
        m.put("hours", hours);
        m.put("pauseHours", pauseHours);
        m.put("pauses", pauses);
        m.put("bookings", bookings);
        for (Section sec : Section.values()) {
            m.put(sec.key(), perSec[sec.ordinal()]);
        }
        return m;
    }

    /** Ore di turno fatte di sempre (giorni archiviati + giorno in corso). */
    public double totalWorkedHours(UUID u) {
        if (u == null) {
            return 0;
        }
        double t = 0;
        for (ArchiveDay a : archive.values()) {
            double[] v = a.per.get(u);
            if (v != null) {
                t += v[0];
            }
        }
        long now = System.currentTimeMillis();
        List<long[]> pres = merged(presenceOf(u, now));
        List<long[]> pau = merged(pausesOf(u, now));
        for (LocalDate d : days.keySet()) {
            for (int s = 0; s < SLOTS; s++) {
                if (sectionOf(u, d, s) == null) {
                    continue;
                }
                List<long[]> win = new ArrayList<>();
                win.add(new long[]{startOf(d, s), Math.min(now, endOf(d, s))});
                t += total(subtract(intersect(merged(win), pres), pau)) / (double) HOUR;
            }
        }
        return t;
    }

    /** Ore di pausa di sempre (giorni archiviati + pause dal giorno non ancora archiviato, in corso comprese). */
    public double totalPauseHours(UUID u) {
        if (u == null) {
            return 0;
        }
        double t = 0;
        for (ArchiveDay a : archive.values()) {
            double[] v = a.per.get(u);
            if (v != null) {
                t += v[1];
            }
        }
        long now = System.currentTimeMillis();
        long from = archivedUntil == null ? 0L : dayStart(archivedUntil);
        List<long[]> win = new ArrayList<>();
        win.add(new long[]{from, now});
        return t + total(intersect(merged(pausesOf(u, now)), win)) / (double) HOUR;
    }

    // ==================================================================
    //  Persistenza (shifts.yml)
    // ==================================================================

    private void load() {
        days.clear();
        pauseActive.clear();
        pauseLog.clear();
        presence.clear();
        presenceOpen.clear();
        presenceSeen.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection b = y.getConfigurationSection("bookings");
        if (b != null) {
            for (String dk : b.getKeys(false)) {
                LocalDate d;
                try {
                    d = LocalDate.parse(dk);
                } catch (DateTimeParseException ex) {
                    plugin.getLogger().warning("shifts.yml: data non valida " + dk);
                    continue;
                }
                for (int s = 0; s < SLOTS; s++) {
                    ConfigurationSection fs = b.getConfigurationSection(dk + ".f" + s);
                    if (fs == null) {
                        continue;
                    }
                    // chiavi nuove (esterno/interno) e vecchie (discord/forum -> esterno, ingame -> interno)
                    for (String sk : fs.getKeys(false)) {
                        Section sec = Section.ofLegacyKey(sk);
                        if (sec == null) {
                            continue;
                        }
                        for (String us : fs.getStringList(sk)) {
                            UUID id = uuid(us);
                            if (id != null && sectionOf(id, d, s) == null) {
                                List<UUID> c = cell(d, s, sec, true);
                                if (c.size() < MAX_PER_CELL) {
                                    c.add(id);
                                }
                            }
                        }
                    }
                }
            }
        }
        ConfigurationSection pa = y.getConfigurationSection("pauses");
        if (pa != null) {
            for (String uk : pa.getKeys(false)) {
                UUID id = uuid(uk);
                if (id == null) {
                    continue;
                }
                long active = pa.getLong(uk + ".active", 0L);
                if (active > 0) {
                    pauseActive.put(id, active);
                }
                List<Pause> log = new ArrayList<>();
                for (Map<?, ?> m : pa.getMapList(uk + ".log")) {
                    long st = num(m.get("start"));
                    long en = num(m.get("end"));
                    Object r = m.get("reason");
                    if (st > 0 && en >= st) {
                        log.add(new Pause(st, en, r == null ? "" : String.valueOf(r)));
                    }
                }
                if (!log.isEmpty()) {
                    pauseLog.put(id, log);
                }
            }
        }
        ConfigurationSection pr = y.getConfigurationSection("presence");
        if (pr != null) {
            for (String uk : pr.getKeys(false)) {
                UUID id = uuid(uk);
                if (id == null) {
                    continue;
                }
                List<long[]> l = new ArrayList<>();
                for (String s : pr.getStringList(uk + ".log")) {
                    String[] a = s.split("-");
                    if (a.length == 2) {
                        try {
                            l.add(new long[]{Long.parseLong(a[0]), Long.parseLong(a[1])});
                        } catch (NumberFormatException ignored) {
                            // riga rovinata: saltata
                        }
                    }
                }
                long open = pr.getLong(uk + ".open", 0L);
                long seen = pr.getLong(uk + ".seen", 0L);
                if (open > 0 && seen > open) {
                    l.add(new long[]{open, seen});   // crash / spegnimento: la presenza finisce all'ultimo battito
                }
                if (!l.isEmpty()) {
                    presence.put(id, l);
                }
            }
        }
        prune();
    }

    /** Toglie i dati piu' vecchi di turni.conserva-giorni (le pause in corso restano). */
    private void prune() {
        long keep = Math.max(35, plugin.getConfig().getInt("turni.conserva-giorni", 120));
        long limit = System.currentTimeMillis() - keep * DAY;
        LocalDate lim = Instant.ofEpochMilli(limit).atZone(ROME).toLocalDate();
        days.keySet().removeIf(d -> d.isBefore(lim));
        for (Iterator<Map.Entry<UUID, List<Pause>>> it = pauseLog.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, List<Pause>> e = it.next();
            e.getValue().removeIf(p -> p.end() < limit);
            if (e.getValue().isEmpty()) {
                it.remove();
            }
        }
        for (Iterator<Map.Entry<UUID, List<long[]>>> it = presence.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, List<long[]>> e = it.next();
            e.getValue().removeIf(a -> a[1] < limit);
            if (e.getValue().isEmpty()) {
                it.remove();
            }
        }
    }

    private void save(boolean sync) {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<LocalDate, List<List<UUID>>> e : days.entrySet()) {
            for (int s = 0; s < SLOTS; s++) {
                for (Section sec : Section.values()) {
                    List<UUID> c = e.getValue().get(s * SECS + sec.ordinal());
                    if (c.isEmpty()) {
                        continue;
                    }
                    List<String> ids = new ArrayList<>();
                    for (UUID id : c) {
                        ids.add(id.toString());
                    }
                    y.set("bookings." + e.getKey() + ".f" + s + "." + sec.key(), ids);
                }
            }
        }
        Map<UUID, Boolean> who = new LinkedHashMap<>();
        for (UUID id : pauseActive.keySet()) {
            who.put(id, true);
        }
        for (UUID id : pauseLog.keySet()) {
            who.put(id, true);
        }
        for (UUID id : who.keySet()) {
            String base = "pauses." + id;
            if (pauseActive.containsKey(id)) {
                y.set(base + ".active", pauseActive.get(id));
            }
            List<Map<String, Object>> log = new ArrayList<>();
            for (Pause p : pauseLog.getOrDefault(id, new ArrayList<>())) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("start", p.start());
                m.put("end", p.end());
                m.put("reason", p.reason());
                log.add(m);
            }
            if (!log.isEmpty()) {
                y.set(base + ".log", log);
            }
        }
        Map<UUID, Boolean> pw = new LinkedHashMap<>();
        for (UUID id : presence.keySet()) {
            pw.put(id, true);
        }
        for (UUID id : presenceOpen.keySet()) {
            pw.put(id, true);
        }
        for (UUID id : pw.keySet()) {
            String base = "presence." + id;
            List<String> l = new ArrayList<>();
            for (long[] a : presence.getOrDefault(id, new ArrayList<>())) {
                l.add(a[0] + "-" + a[1]);
            }
            if (!l.isEmpty()) {
                y.set(base + ".log", l);
            }
            if (presenceOpen.containsKey(id)) {
                y.set(base + ".open", presenceOpen.get(id));
                y.set(base + ".seen", presenceSeen.getOrDefault(id, presenceOpen.get(id)));
            }
        }
        final String text = y.saveToString();
        final long my = saveSeq.incrementAndGet();
        Runnable write = () -> {
            if (my != saveSeq.get()) {
                return;   // un salvataggio piu' nuovo e' gia' partito
            }
            try {
                plugin.getDataFolder().mkdirs();
                Files.writeString(file.toPath(), text, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                plugin.getLogger().warning("shifts.yml: " + ex.getMessage());
            }
        };
        if (sync || !plugin.isEnabled()) {
            write.run();
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, write);
        }
    }

    // ---------- shifts-archive.yml ----------

    private void loadArchive() {
        archive.clear();
        archivedUntil = null;
        if (!archiveFile.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(archiveFile);
        String au = y.getString("archived-until", "");
        try {
            archivedUntil = au.isEmpty() ? null : LocalDate.parse(au);
        } catch (DateTimeParseException ex) {
            archivedUntil = null;
        }
        ConfigurationSection ds = y.getConfigurationSection("days");
        if (ds == null) {
            return;
        }
        for (String dk : ds.getKeys(false)) {
            LocalDate d;
            try {
                d = LocalDate.parse(dk);
            } catch (DateTimeParseException ex) {
                plugin.getLogger().warning("shifts-archive.yml: data non valida " + dk);
                continue;
            }
            ArchiveDay a = new ArchiveDay(d);
            a.saved = ds.getLong(dk + ".saved", 0L);
            for (int sl = 0; sl < SLOTS; sl++) {
                for (Section sec : Section.values()) {
                    for (String us : ds.getStringList(dk + ".bookings.f" + sl + "." + sec.key())) {
                        UUID id = uuid(us);
                        if (id != null) {
                            a.cells.get(sl * SECS + sec.ordinal()).add(id);
                        }
                    }
                }
            }
            ConfigurationSection ps = ds.getConfigurationSection(dk + ".staffers");
            if (ps != null) {
                for (String uk : ps.getKeys(false)) {
                    UUID id = uuid(uk);
                    if (id != null) {
                        a.per.put(id, new double[]{ps.getDouble(uk + ".hours", 0), ps.getDouble(uk + ".pause-hours", 0),
                                ps.getInt(uk + ".pauses", 0)});
                    }
                }
            }
            archive.put(d, a);
        }
    }

    private void saveArchive(boolean sync) {
        YamlConfiguration y = new YamlConfiguration();
        if (archivedUntil != null) {
            y.set("archived-until", archivedUntil.toString());
        }
        for (ArchiveDay a : archive.values()) {
            String base = "days." + a.date;
            y.set(base + ".saved", a.saved);
            for (int sl = 0; sl < SLOTS; sl++) {
                for (Section sec : Section.values()) {
                    List<UUID> c = a.cells.get(sl * SECS + sec.ordinal());
                    if (c.isEmpty()) {
                        continue;
                    }
                    List<String> ids = new ArrayList<>();
                    for (UUID id : c) {
                        ids.add(id.toString());
                    }
                    y.set(base + ".bookings.f" + sl + "." + sec.key(), ids);
                }
            }
            for (Map.Entry<UUID, double[]> e : a.per.entrySet()) {
                String pb = base + ".staffers." + e.getKey();
                y.set(pb + ".hours", Math.round(e.getValue()[0] * 10000d) / 10000d);
                y.set(pb + ".pause-hours", Math.round(e.getValue()[1] * 10000d) / 10000d);
                y.set(pb + ".pauses", (int) e.getValue()[2]);
            }
            Map<String, Object> sum = archiveSummary(a.date);
            y.set(base + ".stats.staffers", sum.get("staffers"));
            y.set(base + ".stats.hours", Math.round(((Double) sum.get("hours")) * 100d) / 100d);
            y.set(base + ".stats.pause-hours", Math.round(((Double) sum.get("pauseHours")) * 100d) / 100d);
            y.set(base + ".stats.pauses", sum.get("pauses"));
        }
        final String text = y.saveToString();
        final long my = archiveSeq.incrementAndGet();
        Runnable write = () -> {
            if (my != archiveSeq.get()) {
                return;
            }
            try {
                plugin.getDataFolder().mkdirs();
                Files.writeString(archiveFile.toPath(), text, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                plugin.getLogger().warning("shifts-archive.yml: " + ex.getMessage());
            }
        };
        if (sync || !plugin.isEnabled()) {
            write.run();
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, write);
        }
    }

    private static UUID uuid(String s) {
        try {
            return s == null || s.isEmpty() ? null : UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static long num(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }
}
