package it.blockmania;

import com.destroystokyo.paper.profile.PlayerProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * CAMBIO NICK (solo admin in su). Cosa fa e cosa copre: docs/NICKCHANGE.md.
 *
 * Contratto: NickChange.begin(plugin, admin, targetUuid, reopen): incudine "scrivi il nuovo nick", controllo che il
 * nick non sia occupato, popup di conferma, poi migrazione di TUTTI i dati e riapertura (reopen).
 *
 * Due casi:
 *  - stesso account (il nuovo nick ha lo stesso UUID, es. rinomina Mojang): si aggiornano solo i nomi scritti come testo;
 *  - account diverso (nuovo UUID): i dati del vecchio account passano al nuovo (id utente u-xxxxx e staffer s-xxxxx
 *    restano gli stessi numeri, file del player, ticket, task, carriera, sanzioni, regole, coda offline...) e i nomi
 *    scritti come testo diventano il nuovo nick.
 */
public final class NickChange {

    private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final java.time.format.DateTimeFormatter DATE =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(java.time.ZoneId.of("Europe/Rome"));
    /** File dati che non si toccano: config (commenti), id (gestiti a parte) e la cronologia stessa. */
    private static final List<String> SKIP_FILES = List.of("config.yml", "player-ids.yml", "nick-changes.yml", "nick-bans.yml");
    /** Cambi in corso (un solo cambio alla volta per player). */
    private static final java.util.Set<UUID> BUSY = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private NickChange() {
    }

    // ------------------------------------------------------------------ ingresso

    public static void begin(BlockMania p, Player admin, UUID target, Runnable reopen) {
        begin(p, admin, target, newUuid -> {
            if (reopen != null) {
                reopen.run();
            }
        }, null);
    }

    /**
     * Come sopra, ma al termine chiama reopen con l'UUID attuale del player (cambia se l'account e' diverso: il
     * profilo va riaperto sul nuovo UUID) e bg disegna lo sfondo scurito della GUI di sotto nel popup di conferma.
     */
    public static void begin(BlockMania p, Player admin, UUID target, Consumer<UUID> reopen, Consumer<GuiTitle> bg) {
        Runnable back = () -> {
            if (admin.isOnline() && reopen != null) {
                reopen.accept(target);
            }
        };
        if (!isAdmin(p, admin)) {
            GuiMsg.send(p, admin, "&cNon puoi cambiare il nick: possono farlo solo gli admin e il tuo account non ha quel grado.");
            back.run();
            return;
        }
        if (target == null) {
            back.run();
            return;
        }
        if (BUSY.contains(target)) {
            GuiMsg.send(p, admin, "&cC'è già un cambio nick in corso per questo player: aspetta che finisca.");
            back.run();
            return;
        }
        String oldName = nameOf(target);
        p.getProfileUi().askText(admin, "scrivi il nuovo nick", "NUOVO NICK", "", text -> {
            String nick = text == null ? "" : text.trim();
            if (!NICK.matcher(nick).matches()) {
                GuiMsg.send(p, admin, "&cIl nick non è valido: deve avere da 3 a 16 caratteri tra lettere, numeri e trattino basso (_).");
                back.run();
                return;
            }
            if (nick.equals(oldName)) {
                GuiMsg.send(p, admin, "&cIl player ha già questo nick: non c'è niente da cambiare.");
                back.run();
                return;
            }
            if (takenByName(p, nick, target)) {
                GuiMsg.send(p, admin, "&cIl nick " + nick + " è già usato da un altro player: scegline un altro.");
                p.playConfiguredSound(admin.getLocation(), "message-sounds.error");
                back.run();
                return;
            }
            resolveUuid(p, nick, newUuid -> {
                if (!admin.isOnline()) {
                    return;
                }
                if (newUuid == null) {
                    GuiMsg.send(p, admin, "&cNon trovo l'account " + nick + " (il nick non esiste oppure il servizio dei nick non risponde: riprova tra poco).");
                    back.run();
                    return;
                }
                boolean same = newUuid.equals(target);
                if (!same && takenByUuid(p, newUuid)) {
                    GuiMsg.send(p, admin, "&cL'account " + nick + " ha già dei dati sul server: il nick è occupato e non si può usare.");
                    p.playConfiguredSound(admin.getLocation(), "message-sounds.error");
                    back.run();
                    return;
                }
                String desc = "Cambiare il nick di " + oldName + " in " + nick + "? "
                        + (same ? "Si aggiornano i nomi ovunque" : "Tutti i dati passano al nuovo account");
                p.getProfileUi().confirmOver(admin, desc, bg, () -> {
                    if (!admin.isOnline()) {
                        return;
                    }
                    if (!isAdmin(p, admin)) {   // il grado puo' essere cambiato mentre il popup era aperto
                        GuiMsg.send(p, admin, "&cNon puoi cambiare il nick: possono farlo solo gli admin e il tuo account non ha quel grado.");
                        back.run();
                        return;
                    }
                    run(p, admin, target, oldName, nick, newUuid, back, reopen);
                }, back);
            });
        }, back);
    }

    /** Solo admin in su (OP e console-level inclusi); il sospeso vale 0. */
    private static boolean isAdmin(BlockMania p, Player who) {
        AdminCommand a = p.getAdminCommand();
        return who != null && a != null && a.level(who) >= a.levelOfRole("admin");
    }

    // ------------------------------------------------------------------ controlli nick

    private static String nameOf(UUID id) {
        Player on = Bukkit.getPlayer(id);
        if (on != null) {
            return on.getName();
        }
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    /** Nick gia' usato da un player online, da uno che ha giocato (offline) o da un account noto agli id. */
    private static boolean takenByName(BlockMania p, String nick, UUID target) {
        NickBans bans = NickBans.of(p);
        Player on = Bukkit.getPlayerExact(nick);
        if (on != null && !on.getUniqueId().equals(target)) {
            return true;
        }
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op.getName() != null && op.getName().equalsIgnoreCase(nick) && !op.getUniqueId().equals(target)) {
                if (bans != null && bans.isBannedFor(nick, op.getUniqueId())) {
                    continue;   // nick lasciato da un cambio nick: e' in ban, un altro player puo' prenderlo
                }
                return true;
            }
        }
        return false;
    }

    /** Il nuovo UUID ha gia' un id utente, e' online o ha un file player: non e' un account nuovo. */
    private static boolean takenByUuid(BlockMania p, UUID id) {
        if (Bukkit.getPlayer(id) != null) {
            return true;
        }
        if (p.getPlayerIds() != null && p.getPlayerIds().knows(id)) {
            return true;
        }
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.hasPlayedBefore() || new File(playerDataDir(), id + ".dat").exists();
    }

    /** UUID dell'account con quel nick: online-mode = profilo Mojang (asincrono), offline-mode = UUID offline. */
    private static void resolveUuid(BlockMania p, String nick, Consumer<UUID> then) {
        Bukkit.getScheduler().runTaskAsynchronously(p, () -> {
            UUID found = null;
            try {
                PlayerProfile profile = Bukkit.createProfile(nick);
                if (profile.complete(false) && profile.getId() != null) {
                    found = profile.getId();
                }
            } catch (Throwable ex) {
                p.getLogger().warning("NickChange: ricerca profilo " + nick + ": " + ex);
            }
            if (found == null && !Bukkit.getOnlineMode()) {
                found = UUID.nameUUIDFromBytes(("OfflinePlayer:" + nick).getBytes(StandardCharsets.UTF_8));
            }
            UUID result = found;
            Bukkit.getScheduler().runTask(p, () -> then.accept(result));
        });
    }

    private static File playerDataDir() {
        return new File(Bukkit.getWorlds().get(0).getWorldFolder(), "playerdata");
    }

    // ------------------------------------------------------------------ esecuzione

    private static void run(BlockMania p, Player admin, UUID oldId, String oldName, String newName, UUID newId,
                            Runnable back, Consumer<UUID> reopen) {
        if (!BUSY.add(oldId)) {
            return;
        }
        boolean same = oldId.equals(newId);
        List<String> notes = new ArrayList<>();
        int files = 0;
        int changes = 0;
        try {
            Player online = Bukkit.getPlayer(oldId);
            if (online != null && !same) {
                online.saveData();   // dati aggiornati su disco PRIMA della copia (il kick salva dopo, sul vecchio uuid)
                online.kick(Component.text("Cambio nick in corso: rientra con il nuovo account " + newName));
            }
            // 1) tutto quello che e' in memoria va su disco
            flush(p, notes);
            // 2) file del player (inventario, dati, statistiche): solo con account diverso
            if (!same) {
                moveWorldFiles(oldId, newId, notes);
                if (p.getPlayerIds() != null && !p.getPlayerIds().replaceUuid(oldId, newId)) {
                    notes.add("id utente: il nuovo account ne aveva gia' uno, non spostato");
                }
            }
            // 3) UUID e nomi nei file dati del plugin
            int[] r = rewriteDataFiles(p, oldId, newId, oldName, newName, same, notes);
            files = r[0];
            changes = r[1];
            // 4) founders: il nick scritto in config.yml (founders:)
            renameFounderNick(p, oldName, newName, notes);
            // 5) la memoria rilegge i file appena cambiati
            reload(p, notes);
            // 6) ban "per cambio nick": il vecchio nick non puo' piu' entrare; se il nuovo era in ban il ban cade
            NickBans.of(p).changed(oldName, oldId, newName, newId);
            // 7) cronologia e registro adminmania
            String userId = p.getPlayerIds() == null ? "?" : p.getPlayerIds().userId(newId);
            saveHistory(p, admin, oldId, newId, oldName, newName, userId, files, changes);
            if (p.getAdminCommand() != null) {
                p.getAdminCommand().record(admin, "cambio nick " + oldName + " -> " + newName + " (" + userId + ", "
                        + (same ? "stesso account" : "nuovo account " + newId) + ", " + changes + " modifiche in "
                        + files + " file)");
            }
            GuiMsg.send(p, admin, "&aNick cambiato: " + oldName + " -> " + newName + " (" + changes + " modifiche in "
                    + files + " file)");
            p.playConfiguredSound(admin.getLocation(), "message-sounds.success");
            for (String n : notes) {
                p.getLogger().warning("NickChange: " + n);
            }
            if (!notes.isEmpty()) {
                GuiMsg.send(p, admin, "&eAttenzione: " + notes.size() + " avvisi nel log del server (serve forse un riavvio)");
            }
        } catch (Throwable ex) {
            p.getLogger().severe("NickChange " + oldName + " -> " + newName + " fallito: " + ex);
            ex.printStackTrace();
            GuiMsg.send(p, admin, "&cNon sono riuscito a cambiare il nick: " + ex.getMessage() + " (guarda il log)");
        } finally {
            BUSY.remove(oldId);
        }
        Bukkit.getScheduler().runTask(p, () -> {
            if (admin.isOnline()) {
                admin.closeInventory();
                if (reopen != null) {
                    reopen.accept(newId);   // con account diverso il profilo si riapre sul NUOVO uuid
                } else {
                    back.run();
                }
            }
        });
    }

    // ------------------------------------------------------------------ riflessione: salva e rileggi i sistemi

    /** Sistemi con dati su file: classe -> {metodo che salva, metodo che rilegge}. */
    private static final String[][] SYSTEMS = {
            {"Tickets", "save", "load"},
            {"StaffRoles", "save", "load"},
            {"StaffRoles", "saveFounders", "loadFounders"},
            {"SpecialRanks", "save", "load"},
            {"StaffStats", "save", "load"},
            {"StaffDiscipline", "save", "load"},
            {"StaffTasks", "save", "load"},
            {"SanctionManager", "save", "load"},
            {"Rules", "save", "load"},
            {"MovementLog", "save", "load"},
            {"OfflinePdc", "saveNow", "load"},
    };

    private static List<Object> instancesOf(BlockMania p, String simpleName) {
        List<Object> out = new ArrayList<>();
        // singleton che NON sono campi di BlockMania (SpecialRanks.of, OfflinePdc.get): senza questo non venivano salvati ne' riletti
        if (simpleName.equals("SpecialRanks")) {
            out.add(SpecialRanks.of(p));
            return out;
        }
        if (simpleName.equals("OfflinePdc")) {
            out.add(OfflinePdc.get(p));
            return out;
        }
        for (Field f : BlockMania.class.getDeclaredFields()) {
            if (f.getType().getSimpleName().equals(simpleName)) {
                try {
                    f.setAccessible(true);
                    Object o = f.get(p);
                    if (o != null && !out.contains(o)) {
                        out.add(o);
                    }
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    // campo non leggibile: ignorato
                }
            }
        }
        return out;
    }

    private static Method method(Class<?> c, String name) {
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            try {
                Method m = k.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ex) {
                // prova nella classe sopra
            }
        }
        return null;
    }

    private static void call(Object o, String name, List<String> notes) {
        Method m = method(o.getClass(), name);
        if (m == null) {
            notes.add(o.getClass().getSimpleName() + "." + name + "() non trovato");
            return;
        }
        try {
            m.invoke(o);
        } catch (Throwable ex) {
            Throwable c = ex.getCause() != null ? ex.getCause() : ex;
            notes.add(o.getClass().getSimpleName() + "." + name + "() errore: " + c);
        }
    }

    private static void flush(BlockMania p, List<String> notes) {
        for (String[] s : SYSTEMS) {
            for (Object o : instancesOf(p, s[0])) {
                call(o, s[1], notes);
            }
        }
        if (p.getPlayerIds() != null) {
            p.getPlayerIds().save();
        }
    }

    private static void reload(BlockMania p, List<String> notes) {
        for (String[] s : SYSTEMS) {
            for (Object o : instancesOf(p, s[0])) {
                call(o, s[2], notes);
            }
        }
        // file YAML tenuti in memoria come YamlConfiguration (campo "data" di AdminCommand, "snap" di PlayerCounters)
        reloadYaml(p, "AdminCommand", "data", "adminmania-data.yml", notes);
        reloadYaml(p, "PlayerCounters", "snap", "counters.yml", notes);
    }

    private static void reloadYaml(BlockMania p, String cls, String field, String fileName, List<String> notes) {
        for (Object o : instancesOf(p, cls)) {
            try {
                Field f = o.getClass().getDeclaredField(field);
                f.setAccessible(true);
                Object v = f.get(o);
                File file = new File(p.getDataFolder(), fileName);
                if (v instanceof YamlConfiguration y && file.exists()) {
                    for (String k : new ArrayList<>(y.getKeys(false))) {
                        y.set(k, null);
                    }
                    y.load(file);
                }
            } catch (Throwable ex) {
                notes.add(cls + "." + field + " non riletto (" + fileName + "): riavvio consigliato");
            }
        }
    }

    // ------------------------------------------------------------------ file del mondo

    private static void moveWorldFiles(UUID oldId, UUID newId, List<String> notes) {
        File world = Bukkit.getWorlds().get(0).getWorldFolder();
        String[][] items = {{"playerdata", ".dat"}, {"stats", ".json"}, {"advancements", ".json"}};
        for (String[] it : items) {
            File from = new File(new File(world, it[0]), oldId + it[1]);
            File to = new File(new File(world, it[0]), newId + it[1]);
            if (!from.exists()) {
                continue;
            }
            if (to.exists()) {
                notes.add(it[0] + "/" + to.getName() + " esiste gia': non sovrascritto");
                continue;
            }
            try {
                // copia + il vecchio resta come copia di sicurezza (.nickchange)
                Files.copy(from.toPath(), to.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
                Files.move(from.toPath(), new File(from.getParentFile(), from.getName() + ".nickchange").toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                notes.add(it[0] + "/" + from.getName() + ": " + ex.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------ riscrittura dei file dati del plugin

    /**
     * Passa su tutti i .yml della cartella del plugin (sottocartelle comprese, config.yml escluso): ogni UUID vecchio
     * diventa il nuovo (anche nei nomi dei file) e il vecchio nome, quando e' un valore o una chiave intera di YAML
     * (ownerName: Pippo, - Pippo, Pippo: ...), diventa il nuovo. Le frasi scritte (messaggi dei ticket...) non si toccano.
     * Ritorna {file modificati, modifiche}.
     */
    private static int[] rewriteDataFiles(BlockMania p, UUID oldId, UUID newId, String oldName, String newName, boolean same,
                                          List<String> notes) {
        int files = 0;
        int changes = 0;
        String oldU = oldId.toString();
        String newU = newId.toString();
        Pattern valueRe = oldName == null ? null
                : Pattern.compile("(:\\s+|-\\s+)([\"']?)" + Pattern.quote(oldName) + "\\2(\\s*)$");
        Pattern keyRe = oldName == null ? null
                : Pattern.compile("^(\\s*(?:-\\s+)?)([\"']?)" + Pattern.quote(oldName) + "\\2(\\s*:)", Pattern.CASE_INSENSITIVE);
        List<File> all = new ArrayList<>();
        try (Stream<java.nio.file.Path> st = Files.walk(p.getDataFolder().toPath())) {
            st.filter(Files::isRegularFile).map(java.nio.file.Path::toFile)
                    .filter(f -> f.getName().endsWith(".yml") && !SKIP_FILES.contains(f.getName())).forEach(all::add);
        } catch (IOException ex) {
            notes.add("cartella dati non letta: " + ex.getMessage());
            return new int[]{0, 0};
        }
        for (File f : all) {
            try {
                String text = Files.readString(f.toPath(), StandardCharsets.UTF_8);
                String[] lines = text.split("\n", -1);
                int n = 0;
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i];
                    String out = line;
                    if (!same && out.contains(oldU)) {
                        out = out.replace(oldU, newU);
                    }
                    if (valueRe != null) {
                        Matcher m = valueRe.matcher(out);
                        if (m.find()) {
                            out = out.substring(0, m.start()) + m.group(1) + m.group(2) + newName + m.group(2) + m.group(3);
                        }
                        Matcher k = keyRe.matcher(out);
                        if (k.find()) {
                            out = k.group(1) + k.group(2) + newName + k.group(2) + k.group(3) + out.substring(k.end());
                        }
                    }
                    if (!out.equals(line)) {
                        lines[i] = out;
                        n++;
                    }
                }
                if (n > 0) {
                    Files.writeString(f.toPath(), String.join("\n", lines), StandardCharsets.UTF_8);
                    files++;
                    changes += n;
                }
                // file con l'UUID nel nome (es. ticket-inv/<uuid>.yml)
                if (!same && f.getName().contains(oldU)) {
                    File to = new File(f.getParentFile(), f.getName().replace(oldU, newU));
                    if (!to.exists()) {
                        Files.move(f.toPath(), to.toPath());
                        files++;
                        changes++;
                    }
                }
            } catch (IOException ex) {
                notes.add(f.getName() + ": " + ex.getMessage());
            }
        }
        return new int[]{files, changes};
    }

    /** Il nick scritto in config.yml (founders:) segue il cambio (solo se c'e'). */
    private static void renameFounderNick(BlockMania p, String oldName, String newName, List<String> notes) {
        if (oldName == null) {
            return;
        }
        List<String> founders = p.getConfig().getStringList("founders");
        boolean hit = false;
        for (int i = 0; i < founders.size(); i++) {
            if (founders.get(i).equalsIgnoreCase(oldName)) {
                founders.set(i, newName);
                hit = true;
            }
        }
        if (hit) {
            p.getConfig().set("founders", founders);
            p.saveConfig();
            notes.add("config.yml: founders aggiornato (controlla i commenti del file)");
        }
    }

    // ------------------------------------------------------------------ cronologia

    private static File historyFile(BlockMania p) {
        return new File(p.getDataFolder(), "nick-changes.yml");
    }

    private static void saveHistory(BlockMania p, Player admin, UUID oldId, UUID newId, String oldName, String newName,
                                    String userId, int files, int changes) {
        File f = historyFile(p);
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        List<Map<?, ?>> list = new ArrayList<>(y.getMapList("changes"));
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("time", System.currentTimeMillis());
        e.put("by", admin.getUniqueId().toString());
        e.put("byName", admin.getName());
        e.put("from", oldName);
        e.put("to", newName);
        e.put("oldUuid", oldId.toString());
        e.put("newUuid", newId.toString());
        e.put("userId", userId);
        e.put("files", files);
        e.put("changes", changes);
        list.add(e);
        y.set("changes", list);
        try {
            y.save(f);
        } catch (IOException ex) {
            p.getLogger().warning("nick-changes.yml: " + ex.getMessage());
        }
    }

    /** Una voce della cronologia dei cambi nick. */
    public record Entry(long time, UUID by, String byName, String from, String to, UUID oldUuid, UUID newUuid, String userId) {
        public String when() {
            return DATE.format(java.time.Instant.ofEpochMilli(time));
        }
    }

    /** Cambi nick di un player (cerca sia per vecchio sia per nuovo UUID), dal piu' recente. */
    public static List<Entry> history(BlockMania p, UUID player) {
        List<Entry> out = new ArrayList<>();
        File f = historyFile(p);
        if (!f.exists() || player == null) {
            return out;
        }
        for (Map<?, ?> m : YamlConfiguration.loadConfiguration(f).getMapList("changes")) {
            UUID o = uuid(m.get("oldUuid"));
            UUID n = uuid(m.get("newUuid"));
            if (player.equals(o) || player.equals(n)) {
                out.add(new Entry(m.get("time") instanceof Number t ? t.longValue() : 0L, uuid(m.get("by")),
                        str(m.get("byName")), str(m.get("from")), str(m.get("to")), o, n, str(m.get("userId"))));
            }
        }
        out.sort((a, b) -> Long.compare(b.time(), a.time()));
        return out;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static UUID uuid(Object o) {
        try {
            return o == null ? null : UUID.fromString(String.valueOf(o));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
