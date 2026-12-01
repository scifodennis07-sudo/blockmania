package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Disciplina dello staff (profilo staff, pagina 2): warn, depex e sospensioni date con le regole staff
 * (BlockMania.getStaffRules()), piu' il tutor di ogni staffer. Si salva in staff-discipline.yml.
 * Uno staffer sospeso non riceve i permessi di ruolo (StaffRoles.apply controlla isSuspended); un task ogni 30 s
 * chiude le sospensioni scadute e gli rimette i permessi. Da usare dal thread principale.
 */
public final class StaffDiscipline implements Listener {

    public enum Kind { WARN, DEPEX, SUSPEND }

    /**
     * Voce della disciplina. durationMs > 0 solo per SUSPEND; active/endedAt/endedBy hanno senso solo per SUSPEND.
     * endedBy/endedByName = chi l'ha tolta (null/"" = scaduta da sola o voce vecchia senza il dato).
     */
    public record Entry(String id, Kind kind, String ruleCode, String message, UUID by, String byName, long ts, long durationMs,
                        boolean active, long endedAt, UUID endedBy, String endedByName) {
        /** Fine prevista della sospensione (ts + durata). */
        public long until() {
            return ts + durationMs;
        }
    }

    private static final long CHECK_TICKS = 20L * 30;

    private final BlockMania plugin;
    private final File file;
    private final Map<UUID, List<Entry>> data = new HashMap<>();
    private final Map<UUID, UUID> tutors = new HashMap<>();
    /** Messaggi per gli staffer offline (warn, depex, sospensioni...): si mandano al loro prossimo accesso. */
    private final Map<UUID, List<String>> pending = new HashMap<>();
    private BukkitTask task;

    /** Numero di warn al quale lo staffer viene depexato in automatico (4 tacche nello staffprofile). */
    public static final int WARN_MAX = 4;

    /** Contatori persistenti dello staffer (warn attuali, depex/ripex ricevuti, ultimo cambio di stato). */
    private static final class State {
        int warn;
        int depex;
        int repex;
        boolean ever;
        long lastTs;
        UUID lastBy;
        String lastByName = "";
        String lastKind = "";
    }

    /** Ultimo cambio di stato staff (PEX, DEPEX o REPEX): quando, chi, che tipo. */
    public record Change(long ts, UUID by, String byName, String kind) {
    }

    private final Map<UUID, State> states = new HashMap<>();

    public StaffDiscipline(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "staff-discipline.yml");
    }

    // ------------------------------------------------------------------ persistenza

    public synchronized void load() {
        data.clear();
        tutors.clear();
        states.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("players");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                UUID id = uuid(key);
                if (id == null) {
                    plugin.getLogger().warning("staff-discipline.yml: uuid non valido " + key);
                    continue;
                }
                List<Entry> list = new ArrayList<>();
                for (Map<?, ?> m : sec.getMapList(key)) {
                    try {
                        Object eid = m.get("id");
                        Object kind = m.get("kind");
                        if (eid == null || kind == null) {
                            continue;
                        }
                        list.add(new Entry(String.valueOf(eid), Kind.valueOf(String.valueOf(kind)), str(m.get("rule")),
                                str(m.get("message")), uuid(str(m.get("by"))), str(m.get("byName")), num(m.get("ts")),
                                num(m.get("durationMs")), Boolean.TRUE.equals(m.get("active")), num(m.get("endedAt")),
                                uuid(str(m.get("endedBy"))), str(m.get("endedByName"))));
                    } catch (IllegalArgumentException ignored) {
                        // voce non valida: saltata
                    }
                }
                if (!list.isEmpty()) {
                    data.put(id, list);
                }
            }
        }
        ConfigurationSection pm = y.getConfigurationSection("pending");
        if (pm != null) {
            for (String key : pm.getKeys(false)) {
                UUID id = uuid(key);
                List<String> msgs = pm.getStringList(key);
                if (id != null && !msgs.isEmpty()) {
                    pending.put(id, new ArrayList<>(msgs));
                }
            }
        }
        ConfigurationSection st = y.getConfigurationSection("state");
        if (st != null) {
            for (String key : st.getKeys(false)) {
                UUID id = uuid(key);
                ConfigurationSection c = st.getConfigurationSection(key);
                if (id == null || c == null) {
                    continue;
                }
                State s = new State();
                s.warn = c.getInt("warn");
                s.depex = c.getInt("depex");
                s.repex = c.getInt("repex");
                s.ever = c.getBoolean("ever", true);
                s.lastTs = c.getLong("lastTs");
                s.lastBy = uuid(c.getString("lastBy"));
                s.lastByName = str(c.getString("lastByName"));
                s.lastKind = str(c.getString("lastKind"));
                states.put(id, s);
            }
        }
        ConfigurationSection ts = y.getConfigurationSection("tutors");
        if (ts != null) {
            for (String key : ts.getKeys(false)) {
                UUID id = uuid(key);
                UUID t = uuid(ts.getString(key));
                if (id != null && t != null) {
                    tutors.put(id, t);
                }
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, List<Entry>> e : data.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            List<Map<String, Object>> out = new ArrayList<>();
            for (Entry en : e.getValue()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", en.id());
                m.put("kind", en.kind().name());
                m.put("rule", en.ruleCode() == null ? "" : en.ruleCode());
                m.put("message", en.message() == null ? "" : en.message());
                m.put("by", en.by() == null ? "" : en.by().toString());
                m.put("byName", en.byName() == null ? "" : en.byName());
                m.put("ts", en.ts());
                m.put("durationMs", en.durationMs());
                m.put("active", en.active());
                m.put("endedAt", en.endedAt());
                m.put("endedBy", en.endedBy() == null ? "" : en.endedBy().toString());
                m.put("endedByName", en.endedByName() == null ? "" : en.endedByName());
                out.add(m);
            }
            y.set("players." + e.getKey(), out);
        }
        for (Map.Entry<UUID, UUID> e : tutors.entrySet()) {
            y.set("tutors." + e.getKey(), e.getValue().toString());
        }
        for (Map.Entry<UUID, State> e : states.entrySet()) {
            State s = e.getValue();
            if (!s.ever) {
                continue;   // chi non e' mai stato staff non ha dati
            }
            String b = "state." + e.getKey() + ".";
            y.set(b + "warn", s.warn);
            y.set(b + "depex", s.depex);
            y.set(b + "repex", s.repex);
            y.set(b + "ever", true);
            y.set(b + "lastTs", s.lastTs);
            y.set(b + "lastBy", s.lastBy == null ? "" : s.lastBy.toString());
            y.set(b + "lastByName", s.lastByName == null ? "" : s.lastByName);
            y.set(b + "lastKind", s.lastKind == null ? "" : s.lastKind);
        }
        for (Map.Entry<UUID, List<String>> e : pending.entrySet()) {
            if (!e.getValue().isEmpty()) {
                y.set("pending." + e.getKey(), e.getValue());
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("staff-discipline.yml: " + ex.getMessage());
        }
    }

    /** Avvia il controllo delle sospensioni scadute (ogni 30 s). */
    public void start() {
        if (task == null) {
            Bukkit.getPluginManager().registerEvents(this, plugin);   // messaggi in coda al login
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
                checkExpired();
            }, CHECK_TICKS, CHECK_TICKS);
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        save();
    }

    // ------------------------------------------------------------------ letture

    /** Voci dello staffer, le piu' recenti prima; kindOrNull = solo quel tipo. */
    public synchronized List<Entry> entries(UUID staffer, Kind kindOrNull) {
        List<Entry> out = new ArrayList<>();
        List<Entry> list = staffer == null ? null : data.get(staffer);
        if (list != null) {
            for (Entry e : list) {
                if (kindOrNull == null || e.kind() == kindOrNull) {
                    out.add(e);
                }
            }
        }
        out.sort((a, b) -> Long.compare(b.ts(), a.ts()));
        return out;
    }

    /** Sospensione attiva e non ancora scaduta, o null. */
    private synchronized Entry activeSuspension(UUID id) {
        List<Entry> list = id == null ? null : data.get(id);
        if (list == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        for (Entry e : list) {
            if (e.kind() == Kind.SUSPEND && e.active() && e.until() > now) {
                return e;
            }
        }
        return null;
    }

    public boolean isSuspended(UUID id) {
        return activeSuspension(id) != null;
    }

    /** Fine della sospensione attiva (ms epoch), -1 se non e' sospeso. */
    public long suspendedUntil(UUID id) {
        Entry e = activeSuspension(id);
        return e == null ? -1 : e.until();
    }

    // ------------------------------------------------------------------ stato staff (staffprofile)

    /** Stato dello staffer; per chi non ne ha ancora uno si ricava dalla carriera gia' registrata. Dentro synchronized. */
    private State stateOf(UUID id) {
        State s = states.get(id);
        if (s != null) {
            return s;
        }
        s = new State();
        StaffStats stats = plugin.getStaffStats();
        if (stats != null) {
            boolean lastSet = false;
            for (StaffStats.CareerEntry c : stats.career(id)) {   // dal piu' recente
                String k = c.kind() == null ? "" : c.kind();
                s.ever = true;
                if (k.equals("DEPEX")) {
                    s.depex++;
                } else if (k.equals("REPEX")) {
                    s.repex++;
                }
                if (!lastSet && (k.equals("DEPEX") || k.equals("REPEX") || k.equals("PEX"))) {
                    s.lastTs = c.ts();
                    s.lastByName = c.byName() == null ? "" : c.byName();
                    s.lastKind = k;
                    lastSet = true;
                }
            }
        }
        List<Entry> list = data.get(id);
        if (list != null) {
            for (Entry e : list) {
                if (e.kind() == Kind.WARN) {
                    s.warn++;
                }
            }
        }
        StaffRoles roles = plugin.getStaffRoles();
        if (roles != null && roles.knownStaff().contains(id)) {
            s.ever = true;
        }
        if (s.ever) {
            states.put(id, s);
        }
        return s;
    }

    /** Stato da modificare: sempre registrato (e salvato). Dentro synchronized. */
    private State mutState(UUID id) {
        State s = stateOf(id);
        s.ever = true;
        states.put(id, s);
        return s;
    }

    /** Chiamato da StaffStats.recordCareer PRIMA di scrivere la voce: aggiorna contatori e ultimo cambio (PEX, DEPEX, REPEX). */
    void onCareer(UUID staff, UUID by, String byName, String kind) {
        if (staff == null || kind == null) {
            return;
        }
        synchronized (this) {
            State s = stateOf(staff);
            s.ever = true;
            states.put(staff, s);
            switch (kind) {
                case "DEPEX" -> s.depex++;
                case "REPEX" -> {
                    s.repex++;
                    s.warn = 0;   // ripexato: riparte da zero warn (lo storico dei warn resta nell'elenco)
                }
                case "PEX" -> {
                }
                default -> {
                    save();
                    return;   // CAMBIO di grado: non cambia lo stato staff
                }
            }
            s.lastTs = System.currentTimeMillis();
            s.lastBy = by;
            s.lastByName = byName == null ? "" : byName;
            s.lastKind = kind;
            save();
        }
    }

    /** Vero se il player e' o e' stato staff (grado, ruolo speciale, depexato, OP o permessi staff). Chi non lo e' mai stato non ha staffprofile. */
    public boolean everStaff(UUID id) {
        if (id == null) {
            return false;
        }
        synchronized (this) {
            State s = states.get(id);
            if (s != null && s.ever) {
                return true;
            }
        }
        StaffRoles roles = plugin.getStaffRoles();
        if (roles != null && (roles.knownStaff().contains(id) || roles.roleOf(id) != null)) {
            return true;
        }
        Player online = Bukkit.getPlayer(id);
        boolean now;
        if (online == null) {
            now = Bukkit.getOfflinePlayer(id).isOp();
        } else {
            now = online.isOp();
            org.bukkit.configuration.ConfigurationSection cfg = plugin.getConfig().getConfigurationSection("adminmania.roles");
            if (!now && cfg != null) {
                for (String r : cfg.getKeys(false)) {
                    if (online.hasPermission("blockmania.role." + r)) {
                        now = true;
                        break;
                    }
                }
            }
        }
        if (now) {
            synchronized (this) {
                State s = stateOf(id);
                s.ever = true;
                states.put(id, s);
            }
        }
        return now;
    }

    /** Warn attuali (0..4: le tacche accese). */
    public synchronized int warnCount(UUID id) {
        return id == null ? 0 : Math.min(WARN_MAX, stateOf(id).warn);
    }

    public synchronized int depexCount(UUID id) {
        return id == null ? 0 : stateOf(id).depex;
    }

    public synchronized int repexCount(UUID id) {
        return id == null ? 0 : stateOf(id).repex;
    }

    /** "STAFF" (mai depexato), "DEPEXATO" (ultimo cambio = depex) o "RIPEXATO" (ripexato dopo un depex; il numero e' repexCount). */
    public synchronized String statusOf(UUID id) {
        if (id == null) {
            return "STAFF";
        }
        State s = stateOf(id);
        if ("DEPEX".equals(s.lastKind)) {
            return "DEPEXATO";
        }
        return s.repex > 0 ? "RIPEXATO" : "STAFF";
    }

    /** Ultimo cambio di stato (PEX/DEPEX/REPEX), null se mai registrato. */
    public synchronized Change lastChange(UUID id) {
        if (id == null) {
            return null;
        }
        State s = stateOf(id);
        return s.lastTs <= 0 ? null : new Change(s.lastTs, s.lastBy, s.lastByName, s.lastKind);
    }

    // ------------------------------------------------------------------ azioni

    public Entry warn(Player by, UUID target, Rules.Rule rule, String msg) {
        if (target == null || rule == null) {
            return null;
        }
        Entry e = add(by, target, Kind.WARN, rule, msg, 0, false);
        int count;
        synchronized (this) {
            State st = mutState(target);
            st.warn++;
            count = st.warn;
            save();
        }
        logHit(rule, target, by, 0);
        movement(target, "Ha ricevuto un warn staff (regola " + rule.code() + ") da " + name(by) + suffix(msg));
        notify(target, "&cHai ricevuto un warn staff per la regola \"" + rule.code() + "\" \"" + rule.text() + "\""
                + staffMsg(msg));
        if (count >= WARN_MAX) {
            autoDepex(by, target, rule);
        }
        return e;
    }

    /** Al 4 warn: depex automatico, se lo staffer ha ancora un grado della scala (se e' gia' depexato non fa nulla). */
    private void autoDepex(Player by, UUID target, Rules.Rule rule) {
        StaffRoles roles = plugin.getStaffRoles();
        if (roles == null || roles.roleOf(target) == null) {
            return;
        }
        add(by, target, Kind.DEPEX, rule, "Depex automatico: " + WARN_MAX + " warn", 0, false);
        roles.set(target, null, by);   // la carriera DEPEX (e il contatore) li registra StaffRoles -> StaffStats -> onCareer
        movement(target, "E' stato depexato in automatico per " + WARN_MAX + " warn staff");
        notify(target, "&cHai raggiunto " + WARN_MAX + " warn staff: sei stato depexato.");
    }

    public Entry depex(Player by, UUID target, Rules.Rule rule, String msg) {
        if (target == null || rule == null) {
            return null;
        }
        Entry e = add(by, target, Kind.DEPEX, rule, msg, 0, false);
        if (plugin.getStaffRoles() != null) {
            // toglie solo il grado della scala (la carriera DEPEX la registra StaffRoles); i ruoli speciali restano
            plugin.getStaffRoles().set(target, null, by);
        }
        logHit(rule, target, by, 0);
        movement(target, "E' stato depexato (regola " + rule.code() + ") da " + name(by) + suffix(msg));
        notify(target, "&cSei stato depexato per la regola \"" + rule.code() + "\" \"" + rule.text() + "\"" + staffMsg(msg));
        return e;
    }

    /** Sospende lo staffer per rule.durationMs(); null se la regola non ha una durata valida. */
    public Entry suspend(Player by, UUID target, Rules.Rule rule, String msg) {
        if (target == null || rule == null || rule.durationMs() <= 0) {
            return null;
        }
        long ms = rule.durationMs();
        synchronized (this) {
            // una sola sospensione attiva: quella vecchia si chiude (tolta da chi da' la nuova)
            closeActive(target, System.currentTimeMillis(), by);
        }
        Entry e = add(by, target, Kind.SUSPEND, rule, msg, ms, true);
        reapply(target);
        logHit(rule, target, by, ms);
        movement(target, "E' stato sospeso dallo staff per " + SanctionManager.fmt(ms) + " (regola " + rule.code() + ") da "
                + name(by) + suffix(msg));
        notify(target, "&cSei stato sospeso dallo staff per la regola \"" + rule.code() + "\" \"" + rule.text() + "\" &7Tempo: &f"
                + SanctionManager.fmt(ms) + staffMsg(msg));
        return e;
    }

    /** Chiude la sospensione attiva e rimette i permessi. false se non era sospeso. */
    public boolean unsuspend(UUID target, CommandSender by) {
        if (target == null) {
            return false;
        }
        boolean closed;
        synchronized (this) {
            closed = closeActive(target, System.currentTimeMillis(), by);
            if (closed) {
                save();
            }
        }
        if (!closed) {
            return false;
        }
        reapply(target);
        movement(target, "Sospensione staff tolta da " + (by == null ? "console" : by.getName()));
        notify(target, "&aLa tua sospensione staff e' stata tolta. &7Hai di nuovo i permessi del tuo ruolo.");
        log("sospensione di " + playerName(target) + " tolta" + (by == null ? "" : " (da " + by.getName() + ")"));
        return true;
    }

    /** Cancella una voce; se era la sospensione attiva la chiude e rimette i permessi. */
    public boolean removeEntry(UUID target, String entryId) {
        if (target == null || entryId == null) {
            return false;
        }
        Entry removed = null;
        synchronized (this) {
            List<Entry> list = data.get(target);
            if (list != null) {
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i).id().equals(entryId)) {
                        removed = list.remove(i);
                        break;
                    }
                }
                if (list.isEmpty()) {
                    data.remove(target);
                }
            }
            if (removed != null) {
                if (removed.kind() == Kind.WARN) {
                    State st = mutState(target);
                    st.warn = Math.max(0, st.warn - 1);
                }
                save();
            }
        }
        if (removed == null) {
            return false;
        }
        if (removed.kind() == Kind.SUSPEND && removed.active()) {
            reapply(target);
            if (removed.until() > System.currentTimeMillis()) {
                notify(target, "&aLa tua sospensione staff e' stata cancellata. &7Hai di nuovo i permessi del tuo ruolo.");
            }
        }
        movement(target, "Voce staff cancellata: " + kindLabel(removed.kind()) + " (regola " + removed.ruleCode() + ")");
        return true;
    }

    /** Cancella tutte le voci (kindOrNull = solo quel tipo); ritorna quante. Se toglie una sospensione attiva rimette i permessi. */
    public int resetAll(UUID target, Kind kindOrNull) {
        if (target == null) {
            return 0;
        }
        int n = 0;
        boolean hadActive = false;
        synchronized (this) {
            List<Entry> list = data.get(target);
            if (list != null) {
                for (java.util.Iterator<Entry> it = list.iterator(); it.hasNext(); ) {
                    Entry e = it.next();
                    if (kindOrNull == null || e.kind() == kindOrNull) {
                        if (e.kind() == Kind.SUSPEND && e.active()) {
                            hadActive = true;
                        }
                        it.remove();
                        n++;
                    }
                }
                if (list.isEmpty()) {
                    data.remove(target);
                }
            }
            if (n > 0) {
                if (kindOrNull == null || kindOrNull == Kind.WARN) {
                    mutState(target).warn = 0;
                }
                save();
            }
        }
        if (n == 0) {
            return 0;
        }
        if (hadActive) {
            reapply(target);
            notify(target, "&aLa tua sospensione staff e' stata cancellata. &7Hai di nuovo i permessi del tuo ruolo.");
        }
        movement(target, "Reset " + (kindOrNull == null ? "della disciplina staff" : "dei " + kindLabel(kindOrNull) + " staff")
                + " (" + n + " voci)");
        return n;
    }

    // ------------------------------------------------------------------ tutor

    public synchronized UUID tutorOf(UUID id) {
        return id == null ? null : tutors.get(id);
    }

    /** Assegna (o toglie con null) il tutor dello staffer; avvisa i due se online. */
    public void setTutor(UUID target, UUID tutorOrNull, CommandSender by) {
        if (target == null || target.equals(tutorOrNull)) {
            return;
        }
        UUID old;
        synchronized (this) {
            old = tutorOrNull == null ? tutors.remove(target) : tutors.put(target, tutorOrNull);
            save();
        }
        String who = by == null ? "console" : by.getName();
        String tn = playerName(target);
        if (old != null && !old.equals(tutorOrNull)) {
            notify(old, "&7Non sei piu' il tutor di &f" + tn + "&7.");
        }
        if (tutorOrNull == null) {
            if (old != null) {
                notify(target, "&7Non hai piu' un tutor.");
                movement(target, "Tutor tolto da " + who);
            }
        } else if (!tutorOrNull.equals(old)) {
            String nn = playerName(tutorOrNull);
            notify(target, "&aIl tuo tutor ora e' &f" + nn + "&a.");
            notify(tutorOrNull, "&aOra sei il tutor di &f" + tn + "&a.");
            movement(target, "Tutor assegnato: " + nn + " (da " + who + ")");
        }
        log("tutor di " + tn + ": " + (old == null ? "nessuno" : playerName(old)) + " -> "
                + (tutorOrNull == null ? "nessuno" : playerName(tutorOrNull)) + " (da " + who + ")");
    }

    /** Staffer di cui tutor e' il tutor. */
    public synchronized List<UUID> pupilsOf(UUID tutor) {
        List<UUID> out = new ArrayList<>();
        if (tutor == null) {
            return out;
        }
        for (Map.Entry<UUID, UUID> e : tutors.entrySet()) {
            if (tutor.equals(e.getValue())) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ interni

    /** Chiude le sospensioni scadute, rimette i permessi e avvisa chi e' online. */
    private void checkExpired() {
        long now = System.currentTimeMillis();
        List<UUID> ended = new ArrayList<>();
        synchronized (this) {
            for (Map.Entry<UUID, List<Entry>> en : data.entrySet()) {
                List<Entry> list = en.getValue();
                for (int i = 0; i < list.size(); i++) {
                    Entry e = list.get(i);
                    if (e.kind() == Kind.SUSPEND && e.active() && e.until() <= now) {
                        list.set(i, close(e, e.until(), null));   // scaduta da sola: nessuno l'ha tolta
                        if (!ended.contains(en.getKey())) {
                            ended.add(en.getKey());
                        }
                    }
                }
            }
            if (!ended.isEmpty()) {
                save();
            }
        }
        for (UUID id : ended) {
            reapply(id);
            movement(id, "Sospensione staff finita");
            notify(id, "&aLa tua sospensione staff e' finita. &7Hai di nuovo i permessi del tuo ruolo.");
        }
    }

    /** Chiude la sospensione attiva (anche se gia' scaduta). Chiamare dentro synchronized. Non salva. */
    private boolean closeActive(UUID target, long now, CommandSender by) {
        List<Entry> list = data.get(target);
        if (list == null) {
            return false;
        }
        boolean closed = false;
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            if (e.kind() == Kind.SUSPEND && e.active()) {
                list.set(i, close(e, Math.min(now, e.until()), by == null ? "console" : by.getName(),
                        by instanceof Player bp ? bp.getUniqueId() : null));
                closed = true;
            }
        }
        return closed;
    }

    /** Sospensione scaduta da sola (endedByName null = nessuno). */
    private static Entry close(Entry e, long endedAt, String endedByName) {
        return close(e, endedAt, endedByName, null);
    }

    private static Entry close(Entry e, long endedAt, String endedByName, UUID endedBy) {
        return new Entry(e.id(), e.kind(), e.ruleCode(), e.message(), e.by(), e.byName(), e.ts(), e.durationMs(), false, endedAt,
                endedBy, endedByName == null ? "" : endedByName);
    }

    private Entry add(Player by, UUID target, Kind kind, Rules.Rule rule, String msg, long durationMs, boolean active) {
        Entry e;
        synchronized (this) {
            e = new Entry(newId(), kind, rule.code(), msg == null ? "" : msg.trim(), by == null ? null : by.getUniqueId(),
                    name(by), System.currentTimeMillis(), durationMs, active, 0L, null, "");
            data.computeIfAbsent(target, k -> new ArrayList<>()).add(e);
            save();
        }
        log(kindLabel(kind) + " a " + playerName(target) + " (regola " + rule.code() + ") da " + name(by));
        return e;
    }

    /** Id corto univoco (8 caratteri esadecimali di un UUID casuale). Chiamare dentro synchronized. */
    private String newId() {
        while (true) {
            String id = UUID.randomUUID().toString().substring(0, 8);
            boolean used = false;
            for (List<Entry> list : data.values()) {
                for (Entry e : list) {
                    if (e.id().equals(id)) {
                        used = true;
                        break;
                    }
                }
                if (used) {
                    break;
                }
            }
            if (!used) {
                return id;
            }
        }
    }

    private void logHit(Rules.Rule rule, UUID target, Player by, long durationMs) {
        Rules r = plugin.getStaffRules();
        if (r == null) {
            return;
        }
        r.logHit(rule.code(), new Rules.Hit(System.currentTimeMillis(), target, playerName(target),
                by == null ? null : by.getUniqueId(), name(by), rule.type(), durationMs));
    }

    private void reapply(UUID target) {
        Player p = Bukkit.getPlayer(target);
        if (p != null && plugin.getStaffRoles() != null) {
            plugin.getStaffRoles().apply(p);
        }
    }

    /** Messaggio allo staffer: subito se online, altrimenti in coda fino al suo prossimo accesso (R-OFF). */
    private void notify(UUID target, String msg) {
        if (target == null) {
            return;
        }
        Player p = Bukkit.getPlayer(target);
        if (p != null) {
            GuiMsg.send(plugin, p, msg);
            return;
        }
        synchronized (this) {
            pending.computeIfAbsent(target, k -> new ArrayList<>()).add(msg);
            save();
        }
    }

    /**
     * Al login: i messaggi arrivati da offline (warn, depex, sospensioni). Si tolgono dalla coda solo DOPO l'invio (2 s
     * dopo il login): se lo staffer esce prima restano li' per il prossimo accesso.
     */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        synchronized (this) {
            List<String> msgs = pending.get(id);
            if (msgs == null || msgs.isEmpty()) {
                return;
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) {
                return;   // uscito subito: i messaggi restano in coda
            }
            List<String> out;
            synchronized (this) {
                out = pending.remove(id);
                if (out != null) {
                    save();
                }
            }
            if (out != null) {
                for (String m : out) {
                    GuiMsg.send(plugin, p, m);
                }
            }
        }, 40L);
    }

    /**
     * Staffer sospeso (giocatore, non console): durante la sospensione non ha nessun permesso staff, nemmeno se e' OP o ha
     * i permessi da un altro plugin. Lo usano AdminCommand.level e le GUI staff.
     */
    public static boolean suspendedStaff(BlockMania plugin, CommandSender who) {
        return who instanceof Player p && plugin.getStaffDiscipline() != null && plugin.getStaffDiscipline().isSuspended(p.getUniqueId());
    }

    private void movement(UUID target, String text) {
        if (plugin.getMovements() != null) {
            plugin.getMovements().record(target, MovementLog.Type.STAFF, text);
        }
    }

    private void log(String text) {
        plugin.getLogger().info("Disciplina staff: " + text);
    }

    private static String kindLabel(Kind k) {
        return switch (k) {
            case WARN -> "warn";
            case DEPEX -> "depex";
            case SUSPEND -> "sospensione";
        };
    }

    private static String name(CommandSender by) {
        return by == null ? "console" : by.getName();
    }

    private static String playerName(UUID id) {
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    private static String suffix(String msg) {
        return msg == null || msg.isBlank() ? "" : ": " + msg.trim();
    }

    private static String staffMsg(String msg) {
        return msg == null || msg.isBlank() ? "" : " &7Messaggio: &f\"" + msg.trim() + "\"";
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static long num(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        try {
            return o == null ? 0L : Long.parseLong(String.valueOf(o));
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private static UUID uuid(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(s.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
