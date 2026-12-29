package it.blockmania;

import io.papermc.paper.persistence.PersistentDataContainerView;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Coda UNICA delle modifiche ai player OFFLINE (R-OFF), in ordine di tempo, applicata al login nello stesso ordine in cui
 * lo staff le ha fatte. Contiene quattro tipi di voce:
 * <ul>
 *   <li>{@code pdc}: valore assoluto di una chiave del plugin nel PersistentDataContainer (miniere, potenziamenti,
 *       ricompense, exp: scritti dalle GUI del profilo e da StaffTasks.applyOrQueue);</li>
 *   <li>{@code task}: comando con verbo e quantita' (coin, ball, shell, colpo potenziato, stamina...: StaffTasks.applyOrQueue);</li>
 *   <li>{@code reset}: "resetta player" (PlayerReset): un momento zero, quello che viene dopo si applica dopo il reset;</li>
 *   <li>{@code undo}: valore di prima di un'azione d'incarico annullata (StaffTasks.restoreBefore).</li>
 * </ul>
 * Letture per UUID: online il PDC vero; offline i dati salvati su disco (OfflinePlayer.getPersistentDataContainer) con la
 * coda gia' applicata (dopo un reset in coda: valori di partenza). Le voci collegate a un'azione d'incarico (link) si possono
 * togliere una per una quando l'incarico viene annullato, senza toccare le altre.
 * <p>
 * Salvataggio (offline-queue.yml): raggruppato al tick dopo (un reset offline sono centinaia di chiavi = una scrittura);
 * al login: prima si applica, poi si salva il player (saveData) e solo dopo si toglie la coda dal disco.
 * Tutti i metodi vanno chiamati dal thread principale.
 */
public final class OfflinePdc implements Listener {

    private static OfflinePdc instance;

    private final BlockMania plugin;
    private final File file;
    /** Coda per player, in ordine di tempo. Ogni voce: t (tipo), n (numero progressivo), link e i campi del tipo. */
    private final Map<UUID, List<Map<String, Object>>> queue = new LinkedHashMap<>();
    /** Dati salvati letti da disco, tenuti per poco (ogni lettura di un player offline puo' leggere il file). */
    private final Map<UUID, Cached> cache = new HashMap<>();
    private long seq;
    private boolean dirty;
    private boolean saveScheduled;

    private record Cached(PersistentDataContainerView view, long at) {
    }

    private static final long CACHE_MS = 5000L;
    /** Valore pdc in coda: "i:<numero>", "s:<testo>" oppure "x" (chiave da togliere). */
    private static final String REMOVE = "x";
    /** Chiavi che il reset del player NON tocca (come PlayerReset.KEEP). */
    private static final Set<String> KEEP = Set.of("limits_off", "mine_return");

    private OfflinePdc(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "offline-queue.yml");
        load();
    }

    /** Istanza unica (registra il listener del login la prima volta). BlockMania la crea all'avvio. */
    public static synchronized OfflinePdc get(BlockMania plugin) {
        if (instance == null || instance.plugin != plugin) {
            instance = new OfflinePdc(plugin);
            Bukkit.getPluginManager().registerEvents(instance, plugin);
        }
        return instance;
    }

    private NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name.toLowerCase(Locale.ROOT));
    }

    private static String low(String s) {
        return s == null ? null : s.toLowerCase(Locale.ROOT);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static long num(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        try {
            return o == null ? 0 : Long.parseLong(String.valueOf(o).trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private PersistentDataContainerView saved(UUID id) {
        long now = System.currentTimeMillis();
        Cached c = cache.get(id);
        if (c != null && now - c.at() < CACHE_MS) {
            return c.view();
        }
        PersistentDataContainerView v;
        try {
            v = Bukkit.getOfflinePlayer(id).getPersistentDataContainer();
        } catch (Throwable ex) {
            v = null;   // mai entrato o file non leggibile: valori di default
        }
        cache.put(id, new Cached(v, now));
        return v;
    }

    /** true se il player e' online (le modifiche sono subito valide). */
    public boolean isOnline(UUID id) {
        return id != null && Bukkit.getPlayer(id) != null;
    }

    // ------------------------------------------------------------------ lettura (offline: dati salvati + coda)

    private List<Map<String, Object>> ops(UUID id) {
        List<Map<String, Object>> l = queue.get(id);
        return l == null ? List.of() : l;
    }

    /** Indice dell'ultimo reset in coda (-1 = nessuno). */
    private int lastReset(List<Map<String, Object>> ops) {
        for (int i = ops.size() - 1; i >= 0; i--) {
            if ("reset".equals(ops.get(i).get("t"))) {
                return i;
            }
        }
        return -1;
    }

    /** Ultimo valore in coda per la chiave dopo l'ultimo reset ("i:..", "s:..", "x"), null = nessuno. */
    private String queued(UUID id, String name) {
        List<Map<String, Object>> ops = ops(id);
        int from = lastReset(ops);
        String k = low(name);
        for (int i = ops.size() - 1; i > from; i--) {
            Map<String, Object> op = ops.get(i);
            if ("pdc".equals(op.get("t")) && k.equals(op.get("k"))) {
                return str(op.get("v"));
            }
        }
        return null;
    }

    /** true se c'e' un reset in coda e la chiave non sopravvive al reset: si parte dai valori di default. */
    private boolean wiped(UUID id, String name) {
        return lastReset(ops(id)) >= 0 && !KEEP.contains(low(name));
    }

    /** true se il player ha un reset in coda (il profilo deve mostrare i valori di partenza). */
    public boolean resetQueued(UUID id) {
        return id != null && lastReset(ops(id)) >= 0;
    }

    public int getInt(UUID id, String name) {
        Player p = id == null ? null : Bukkit.getPlayer(id);
        if (p != null) {
            return readInt(p.getPersistentDataContainer(), key(name));
        }
        if (id == null) {
            return 0;
        }
        String q = queued(id, name);
        if (q != null) {
            return q.startsWith("i:") ? (int) num(q.substring(2)) : 0;
        }
        if (wiped(id, name)) {
            return 0;
        }
        PersistentDataContainerView v = saved(id);
        if (v == null) {
            return 0;
        }
        return readInt(v, key(name));
    }

    /**
     * Legge un contatore numerico qualunque sia il tipo salvato: dalla 2.0.1 i contatori sono LONG
     * (AmmoManager.setValueL), i vecchi salvataggi sono INTEGER. Leggere col tipo sbagliato lancia
     * IllegalArgumentException ("The found tag instance (LongTag) cannot store Integer"): qui no.
     * Valori fuori misura vengono tagliati tra 0 e Integer.MAX_VALUE; se illeggibile torna 0.
     */
    public static int readInt(PersistentDataContainerView v, NamespacedKey k) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, readLong(v, k)));
    }

    /** Come readInt ma senza taglio a int (per i contatori grandi). Mai eccezioni: 0 se assente o illeggibile. */
    public static long readLong(PersistentDataContainerView v, NamespacedKey k) {
        if (v == null || k == null) {
            return 0L;
        }
        try {
            if (v.has(k, PersistentDataType.LONG)) {
                Long l = v.get(k, PersistentDataType.LONG);
                return l == null ? 0L : l;
            }
        } catch (Throwable ignored) {
            // passa al tipo successivo
        }
        try {
            if (v.has(k, PersistentDataType.INTEGER)) {
                Integer n = v.get(k, PersistentDataType.INTEGER);
                return n == null ? 0L : n;
            }
        } catch (Throwable ignored) {
            // illeggibile: 0
        }
        return 0L;
    }

    /** Testo salvato (null = non c'e'). */
    public String getString(UUID id, String name) {
        Player p = id == null ? null : Bukkit.getPlayer(id);
        if (p != null) {
            return p.getPersistentDataContainer().get(key(name), PersistentDataType.STRING);
        }
        if (id == null) {
            return null;
        }
        String q = queued(id, name);
        if (q != null) {
            return q.startsWith("s:") ? q.substring(2) : null;
        }
        if (wiped(id, name)) {
            return null;
        }
        PersistentDataContainerView v = saved(id);
        if (v == null) {
            return null;
        }
        try {
            return v.get(key(name), PersistentDataType.STRING);
        } catch (Throwable ex) {
            return null;
        }
    }

    /** true se la chiave c'e' (qualsiasi tipo, es. il BYTE "limits_off" di Power). */
    public boolean has(UUID id, String name) {
        Player p = id == null ? null : Bukkit.getPlayer(id);
        if (p != null) {
            return p.getPersistentDataContainer().has(key(name));
        }
        if (id == null) {
            return false;
        }
        String q = queued(id, name);
        if (q != null) {
            return !q.equals(REMOVE);
        }
        if (wiped(id, name)) {
            return false;
        }
        PersistentDataContainerView v = saved(id);
        try {
            return v != null && v.has(key(name));
        } catch (Throwable ex) {
            return false;
        }
    }

    /**
     * Valore previsto di un contatore (coin, blockcoin, blockshell, power, power_uses, ball con spec = tipo) dopo i comandi
     * in coda: base = valore salvato all'uscita (0 se dopo c'e' un reset), poi i comandi e gli annullamenti in ordine.
     */
    public int projectCounter(UUID id, String what, String spec, int base, int max) {
        if (id == null || Bukkit.getPlayer(id) != null) {
            return base;
        }
        List<Map<String, Object>> ops = ops(id);
        int from = lastReset(ops);
        long cur = from >= 0 ? 0 : base;
        for (int i = from + 1; i < ops.size(); i++) {
            Map<String, Object> op = ops.get(i);
            Object t = op.get("t");
            if (!what.equals(op.get("what"))) {
                continue;
            }
            String os = low(str(op.get("spec")));
            if ("task".equals(t)) {
                if (what.equals("ball") && !(os.isEmpty() || os.equals("all") || os.equals(low(spec)))) {
                    continue;
                }
                long n = num(op.get("amount"));
                cur = switch (str(op.get("verb"))) {
                    case "give" -> AmmoManager.addSat(cur, n);
                    case "remove" -> Math.max(0, cur - n);
                    case "set" -> n;
                    default -> 0;
                };
            } else if ("undo".equals(t)) {
                String k = what.equals("ball") ? low(spec) : "_";
                for (String part : str(op.get("before")).split(";")) {
                    int e = part.indexOf('=');
                    if (e > 0 && part.substring(0, e).equals(k)) {
                        cur = num(part.substring(e + 1));
                    }
                }
            }
        }
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, cur));
    }

    /** Comandi in coda (task) per il player, in ordine: per le descrizioni "in coda" del profilo. */
    public List<Map<String, Object>> queuedTasks(UUID id) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<Map<String, Object>> ops = ops(id);
        for (int i = lastReset(ops) + 1; i < ops.size(); i++) {
            if ("task".equals(ops.get(i).get("t"))) {
                out.add(new LinkedHashMap<>(ops.get(i)));
            }
        }
        return out;
    }

    /** Quante voci aspettano il login del player. */
    public int pendingCount(UUID id) {
        return ops(id).size();
    }

    // ------------------------------------------------------------------ scrittura

    private Map<String, Object> add(UUID id, String type) {
        Map<String, Object> op = new LinkedHashMap<>();
        op.put("t", type);
        op.put("n", ++seq);
        op.put("ts", System.currentTimeMillis());
        op.put("link", "");
        queue.computeIfAbsent(id, k -> new ArrayList<>()).add(op);
        markDirty();
        return op;
    }

    /** Come AmmoManager.setCounter (valori sotto zero = 0): subito se online, altrimenti in coda fino al login. */
    public void setInt(UUID id, String name, int value) {
        int v = Math.max(0, value);
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            p.getPersistentDataContainer().set(key(name), PersistentDataType.INTEGER, v);
            return;
        }
        Map<String, Object> op = add(id, "pdc");
        op.put("k", low(name));
        op.put("v", "i:" + v);
    }

    /** Testo; null = toglie la chiave. Subito se online, altrimenti in coda fino al login. */
    public void setString(UUID id, String name, String value) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            if (value == null) {
                p.getPersistentDataContainer().remove(key(name));
            } else {
                p.getPersistentDataContainer().set(key(name), PersistentDataType.STRING, value);
            }
            return;
        }
        Map<String, Object> op = add(id, "pdc");
        op.put("k", low(name));
        op.put("v", value == null ? REMOVE : "s:" + value);
    }

    /** Comando con verbo e quantita' (StaffTasks.applyOrQueue, player offline). Ritorna l'id della voce. */
    public String addTask(UUID id, String verb, String what, String spec, long amount, UUID by, String byName) {
        Map<String, Object> op = add(id, "task");
        String oid = UUID.randomUUID().toString().substring(0, 8);
        op.put("id", oid);
        op.put("verb", low(verb));
        op.put("what", low(what));
        op.put("spec", spec == null ? "" : low(spec));
        op.put("amount", amount);
        op.put("by", by == null ? "" : by.toString());
        op.put("byName", byName == null ? "" : byName);
        return oid;
    }

    /** Reset del player offline: tutto quello che viene dopo si applica dopo il reset (PlayerReset). */
    public void addReset(UUID id, String byName) {
        Map<String, Object> op = add(id, "reset");
        op.put("byName", byName == null ? "" : byName);
    }

    /** Valore di prima di un'azione d'incarico annullata (formato StaffTasks.read: "chiave=valore;..."). */
    public void addUndo(UUID id, String what, String spec, String before) {
        Map<String, Object> op = add(id, "undo");
        op.put("what", low(what));
        op.put("spec", spec == null ? "" : low(spec));
        op.put("before", before == null ? "" : before);
    }

    /** Segno nella coda: le voci create dopo questo numero sono di questa azione (StaffTasks.allows / done). */
    public long mark() {
        return seq;
    }

    /** Collega a un'azione d'incarico le voci del player create dopo il segno (e non ancora collegate). */
    public void linkSince(UUID id, long mark, String link) {
        for (Map<String, Object> op : ops(id)) {
            if (num(op.get("n")) > mark && str(op.get("link")).isEmpty() && !"undo".equals(op.get("t"))) {
                op.put("link", link);
                markDirty();
            }
        }
    }

    /** Toglie dalla coda SOLO le voci collegate a quell'azione (annullata prima del login). true se ce n'erano. */
    public boolean dropLinked(String link) {
        boolean any = false;
        for (List<Map<String, Object>> l : queue.values()) {
            any |= l.removeIf(op -> link.equals(op.get("link")));
        }
        queue.values().removeIf(List::isEmpty);
        if (any) {
            markDirty();
        }
        return any;
    }

    // ------------------------------------------------------------------ salvataggio

    private void markDirty() {
        dirty = true;
        if (saveScheduled) {
            return;
        }
        if (!plugin.isEnabled()) {
            saveNow();
            return;
        }
        saveScheduled = true;
        // tutte le scritture dello stesso tick (es. reset di 125 chiavi) diventano una sola scrittura su disco
        Bukkit.getScheduler().runTask(plugin, () -> {
            saveScheduled = false;
            if (dirty) {
                saveNow();
            }
        });
    }

    /** Scrive subito la coda su disco (anche allo spegnimento). */
    public void saveNow() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        y.set("seq", seq);
        for (Map.Entry<UUID, List<Map<String, Object>>> e : queue.entrySet()) {
            if (!e.getValue().isEmpty()) {
                y.set("queue." + e.getKey(), new ArrayList<>(e.getValue()));
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("offline-queue.yml: " + ex.getMessage());
        }
    }

    private void load() {
        queue.clear();   // rilettura (cambio nick): niente voci vecchie rimaste in memoria sotto l'uuid precedente
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        seq = y.getLong("seq", 0);
        ConfigurationSection q = y.getConfigurationSection("queue");
        if (q != null) {
            for (String k : q.getKeys(false)) {
                UUID id;
                try {
                    id = UUID.fromString(k);
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                List<Map<String, Object>> list = new ArrayList<>();
                for (Map<?, ?> m : q.getMapList(k)) {
                    Map<String, Object> op = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : m.entrySet()) {
                        op.put(String.valueOf(e.getKey()), e.getValue());
                    }
                    seq = Math.max(seq, num(op.get("n")));
                    list.add(op);
                }
                if (!list.isEmpty()) {
                    queue.put(id, list);
                }
            }
        }
        migrateOld();
    }

    /** Vecchi file: offline-pdc.yml (valori per chiave) e pending-resets.yml (reset offline, applicato dopo il resto). */
    private void migrateOld() {
        boolean changed = false;
        File old = new File(plugin.getDataFolder(), "offline-pdc.yml");
        if (old.isFile()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(old);
            for (String k : y.getKeys(false)) {
                UUID id;
                try {
                    id = UUID.fromString(k);
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                ConfigurationSection s = y.getConfigurationSection(k);
                if (s == null) {
                    continue;
                }
                for (String name : s.getKeys(false)) {
                    Map<String, Object> op = add(id, "pdc");
                    op.put("k", low(name));
                    op.put("v", s.getString(name, REMOVE));
                }
            }
            changed = true;
            if (!old.delete()) {
                plugin.getLogger().warning("offline-pdc.yml: non riesco a cancellarlo (gia' convertito in offline-queue.yml)");
            }
        }
        File resets = new File(plugin.getDataFolder(), "pending-resets.yml");
        if (resets.isFile()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(resets);
            for (String s : y.getStringList("pending")) {
                try {
                    addReset(UUID.fromString(s), "");
                } catch (IllegalArgumentException ignored) {
                    // voce rovinata
                }
            }
            changed = true;
            if (!resets.delete()) {
                plugin.getLogger().warning("pending-resets.yml: non riesco a cancellarlo (gia' convertito in offline-queue.yml)");
            }
        }
        if (changed) {
            saveNow();
        }
    }

    // ------------------------------------------------------------------ login: applica la coda, in ordine

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        cache.remove(id);
        if (ops(id).isEmpty()) {
            return;
        }
        // un attimo dopo il join, quando i dati del player sono pronti (come prima la coda di StaffTasks)
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                apply(p);
            }
        }, 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cache.remove(event.getPlayer().getUniqueId());
    }

    private void apply(Player p) {
        UUID id = p.getUniqueId();
        List<Map<String, Object>> ops = new ArrayList<>(ops(id));
        if (ops.isEmpty()) {
            return;
        }
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        StaffTasks st = plugin.getStaffTasks();
        int done = 0;
        for (Map<String, Object> op : ops) {
            try {
                switch (str(op.get("t"))) {
                    case "pdc" -> {
                        String q = str(op.get("v"));
                        String k = str(op.get("k"));
                        if (q.startsWith("i:")) {
                            pdc.set(key(k), PersistentDataType.INTEGER, (int) Math.max(0, num(q.substring(2))));
                        } else if (q.startsWith("s:")) {
                            pdc.set(key(k), PersistentDataType.STRING, q.substring(2));
                        } else {
                            pdc.remove(key(k));
                        }
                    }
                    case "reset" -> {
                        int n = plugin.getPlayerReset().wipe(p);
                        if (plugin.getCounters() != null) {
                            plugin.getCounters().forget(id);
                        }
                        plugin.getLogger().info("Reset in sospeso applicato a " + p.getName() + " (" + n + " valori).");
                    }
                    case "task" -> {
                        if (st != null) {
                            st.applyQueued(p, op);
                        }
                    }
                    case "undo" -> {
                        if (st != null) {
                            st.applyUndo(p, str(op.get("what")), str(op.get("spec")), str(op.get("before")));
                        }
                    }
                    default -> {
                    }
                }
                done++;
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("coda offline di " + p.getName() + ": voce " + op.get("t") + " non applicata: " + ex.getMessage());
            }
        }
        // prima si salva il player (cosi' un crash non perde niente), poi si toglie la coda dal disco
        p.saveData();
        List<Map<String, Object>> left = queue.get(id);
        if (left != null) {
            left.removeAll(ops);
            if (left.isEmpty()) {
                queue.remove(id);
            }
        }
        saveNow();
        // lanciapalle, barra in alto e bossbar con i valori nuovi
        try {
            if (plugin.getUpgrades() != null) {
                plugin.getUpgrades().refreshLaunchers(p);
            }
            if (plugin.getAmmo() != null) {
                plugin.getAmmo().refreshMain(p);
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("coda offline: aggiornamento grafica di " + p.getName() + ": " + ex.getMessage());
        }
        plugin.getLogger().info("coda offline: applicate " + done + " modifiche a " + p.getName() + " (in ordine di tempo)");
    }
}
