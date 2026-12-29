package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gradi staff assegnati dal profilo (pexa). Si salvano in roles.yml; al player (online e al join) si danno i permessi
 * blockmania.role.<id> di tutti i gradi fino a quello scelto con un PermissionAttachment, cosi' AdminCommand li vede
 * come se arrivassero da LuckPerms. Gli id qui usano "_" (jr_helper), nel config e nei permessi "-" (jr-helper).
 */
public final class StaffRoles implements Listener {

    /** Scala dei livelli (come adminmania.roles): ogni grado include quelli sotto. */
    public static final List<String> SCALE = List.of("jr_helper", "helper", "jr_mod", "mod", "sr_mod", "jr_admin", "admin", "sr_admin",
            "co_founder", "founder");
    /** Ruoli speciali fuori scala: permesso a parte, si sommano al grado staff. */
    public static final List<String> SPECIAL = List.of("builder", "dev", "t_maker");
    /** Ordine mostrato nel popup (indice = glifo U+E120 + indice, ruolo-1..11). */
    public static final List<String> ORDER = List.of("jr_helper", "helper", "jr_mod", "mod", "sr_mod", "jr_admin", "admin", "sr_admin",
            "co_founder", "founder", "builder", "dev", "t_maker");

    /**
     * ATTENZIONE: l'indice di ORDER NON e' piu' quello dei glifi della barra ruolo dello staffprofile (U+E150 + indice,
     * 0..10, StaffPage2Glyphs.role). Per quella barra usare barIndex(id): -1 = nessun glifo (co-founder/founder).
     */
    private static final List<String> BAR_ORDER = List.of("jr_helper", "helper", "jr_mod", "mod", "sr_mod", "jr_admin", "admin", "sr_admin",
            "builder", "dev", "t_maker", "co_founder", "founder");   // 11 = co-founder, 12 = founder (U+E15B / U+E15C)

    public static int barIndex(String roleId) {
        return roleId == null ? -1 : BAR_ORDER.indexOf(roleId.replace('-', '_'));
    }

    /** Gradi che solo un founder puo' assegnare. */
    public static boolean isTop(String roleId) {
        String r = roleId == null ? "" : roleId.replace('-', '_');
        return r.equals("founder") || r.equals("co_founder");
    }

    public static boolean isSpecial(String roleId) {
        return SPECIAL.contains(roleId);
    }

    private final BlockMania plugin;
    private final File file;
    private final Map<UUID, String> roles = new HashMap<>();
    private final Map<UUID, java.util.Set<String>> specials = new HashMap<>();
    /** Chi e' gia' stato staff almeno una volta (serve a distinguere PEX da REPEX). */
    private final java.util.Set<UUID> wasStaff = new java.util.HashSet<>();
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    /** Founder collegati: uuid -> {nick scritto in config, ultimo nick visto}. Salvati in founders.yml. */
    private final Map<UUID, String[]> founderIds = new HashMap<>();
    /**
     * Chi e' stato depexato dal plugin (grado della scala tolto): finche' non riceve un nuovo grado, i permessi
     * blockmania.role.* (OP con "*", LuckPerms...) e il collegamento in config "founders" NON gli ridanno il grado.
     */
    private final java.util.Set<UUID> depexed = new java.util.HashSet<>();
    private final File founderFile;

    public StaffRoles(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "roles.yml");
        this.founderFile = new File(plugin.getDataFolder(), "founders.yml");
    }

    /** Id del permesso/config di un grado: jr_helper -> jr-helper. */
    public static String permId(String roleId) {
        return roleId.replace('_', '-');
    }

    /** Nome leggibile dal config (adminmania.roles.<id>), altrimenti l'id. */
    public String label(String roleId) {
        return plugin.getConfig().getString("adminmania.roles." + permId(roleId), roleId);
    }

    public void load() {
        roles.clear();
        specials.clear();
        wasStaff.clear();
        depexed.clear();
        if (file.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            for (String u : y.getStringList("depexed")) {
                try {
                    depexed.add(UUID.fromString(u));
                } catch (IllegalArgumentException ex) {
                    plugin.getLogger().warning("roles.yml: uuid non valido " + u);
                }
            }
            for (String u : y.getStringList("was-staff")) {
                try {
                    wasStaff.add(UUID.fromString(u));
                } catch (IllegalArgumentException ex) {
                    plugin.getLogger().warning("roles.yml: uuid non valido " + u);
                }
            }
            var sec = y.getConfigurationSection("roles");
            if (sec != null) {
                for (String key : sec.getKeys(false)) {
                    try {
                        String r = sec.getString(key);
                        if (r != null && SCALE.contains(r)) {
                            roles.put(UUID.fromString(key), r);
                            wasStaff.add(UUID.fromString(key));
                        }
                    } catch (IllegalArgumentException ex) {
                        plugin.getLogger().warning("roles.yml: uuid non valido " + key);
                    }
                }
            }
            var sp = y.getConfigurationSection("special");
            if (sp != null) {
                for (String key : sp.getKeys(false)) {
                    try {
                        java.util.Set<String> set = new java.util.LinkedHashSet<>();
                        for (String r : sp.getStringList(key)) {
                            if (SPECIAL.contains(r)) {
                                set.add(r);
                            }
                        }
                        if (!set.isEmpty()) {
                            specials.put(UUID.fromString(key), set);
                        }
                    } catch (IllegalArgumentException ex) {
                        plugin.getLogger().warning("roles.yml: uuid non valido " + key);
                    }
                }
            }
        }
        loadFounders();
        syncFounders();
        for (Player p : Bukkit.getOnlinePlayers()) {
            apply(p);
        }
        if (plugin.getNametags() != null) {
            plugin.getNametags().refreshAll();
        }
    }

    // ------------------------------------------------------------------ founder (config.yml: founders)

    private void loadFounders() {
        founderIds.clear();
        if (!founderFile.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(founderFile);
        var sec = y.getConfigurationSection("founders");
        if (sec == null) {
            return;
        }
        for (String k : sec.getKeys(false)) {
            try {
                founderIds.put(UUID.fromString(k), new String[]{sec.getString(k + ".nick", ""), sec.getString(k + ".name", "")});
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("founders.yml: uuid non valido " + k);
            }
        }
    }

    private void saveFounders() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, String[]> e : founderIds.entrySet()) {
            y.set("founders." + e.getKey() + ".nick", e.getValue()[0]);
            y.set("founders." + e.getKey() + ".name", e.getValue()[1]);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(founderFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("founders.yml: " + ex.getMessage());
        }
    }

    private List<String> founderNicks() {
        return plugin.getConfig().getStringList("founders");
    }

    /** E' un founder (nick in config collegato al suo uuid, grado founder salvato o permesso blockmania.role.founder)? */
    public boolean isFounder(UUID id) {
        if (id == null) {
            return false;
        }
        if ("founder".equals(roles.get(id))) {
            return true;
        }
        if (depexed.contains(id)) {
            return false;   // depexato: non e' piu' founder anche se il nick e' ancora in config o ha il permesso
        }
        if (founderIds.containsKey(id)) {
            return true;
        }
        Player p = Bukkit.getPlayer(id);
        return p != null && p.hasPermission("blockmania.role.founder");
    }

    /** Collega i nick di founders: ai player gia' noti al server, toglie i collegamenti dei nick tolti, e li pexa founder. */
    private void syncFounders() {
        List<String> nicks = founderNicks();
        boolean changed = founderIds.entrySet().removeIf(e -> nicks.stream().noneMatch(n -> n.equalsIgnoreCase(e.getValue()[0])));
        for (String n : nicks) {
            if (n == null || n.isBlank()) {
                continue;
            }
            boolean linked = founderIds.values().stream().anyMatch(v -> v[0].equalsIgnoreCase(n));
            if (!linked) {
                org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(n.trim());
                if (op != null) {
                    founderIds.put(op.getUniqueId(), new String[]{n.trim(), op.getName() == null ? n.trim() : op.getName()});
                    changed = true;
                }
            }
        }
        if (changed) {
            saveFounders();
        }
        for (UUID u : List.copyOf(founderIds.keySet())) {
            ensureFounderRole(u);
        }
    }

    /** Il founder collegato entra gia' pexato founder, con id utente e staffer (quindi profilo e staffprofile) pronti. */
    private void ensureFounderRole(UUID u) {
        if (depexed.contains(u)) {
            return;   // depexato di proposito: all'avvio o al login il grado founder NON gli viene rimesso
        }
        if (plugin.getPlayerIds() != null) {
            plugin.getPlayerIds().userId(u);
        }
        if (!"founder".equals(roles.get(u))) {
            set(u, "founder", null);
        } else if (plugin.getPlayerIds() != null) {
            plugin.getPlayerIds().ensureStaffId(u);
        }
    }

    /** Al join: collega il nick (se e' in founders) al suo uuid, aggiorna l'ultimo nick e lo pexa founder. */
    private void founderJoin(Player p) {
        UUID u = p.getUniqueId();
        String[] cur = founderIds.get(u);
        if (cur == null) {
            for (String n : founderNicks()) {
                if (n != null && n.trim().equalsIgnoreCase(p.getName())
                        && founderIds.values().stream().noneMatch(v -> v[0].equalsIgnoreCase(n.trim()))) {
                    founderIds.put(u, new String[]{n.trim(), p.getName()});
                    saveFounders();
                    cur = founderIds.get(u);
                    break;
                }
            }
        } else if (!cur[1].equals(p.getName())) {
            cur[1] = p.getName();   // ha cambiato nick: il grado lo segue
            saveFounders();
        }
        if (cur != null) {
            ensureFounderRole(u);
        }
    }

    // ------------------------------------------------------------------ regole del pexa

    /**
     * L'actor puo' assegnare questo grado (roleId con "_" o "-")? Console sempre; founder e co-founder solo da un
     * founder; nessuno assegna il proprio grado; per gli altri gradi serve essere piu' in alto (ruoli speciali: admin).
     */
    public boolean canPexa(CommandSender actor, String roleId) {
        String id = roleId == null ? null : roleId.replace('-', '_');
        if (id == null || !ORDER.contains(id)) {
            return false;
        }
        if (actor instanceof org.bukkit.command.ConsoleCommandSender) {
            return true;
        }
        if (!(actor instanceof Player p) || StaffDiscipline.suspendedStaff(plugin, actor)) {
            return false;
        }
        UUID me = p.getUniqueId();
        if (id.equals(roles.get(me)) || specials.getOrDefault(me, java.util.Set.of()).contains(id)) {
            return false;   // nessuno assegna il proprio grado
        }
        boolean founder = isFounder(me);
        if (isTop(id)) {
            return founder;
        }
        if (founder || p.isOp()) {
            return true;
        }
        AdminCommand a = plugin.getAdminCommand();
        if (a == null) {
            return false;
        }
        int need = isSpecial(id) ? a.levelOfRole("admin") : SCALE.indexOf(id) + 2;
        return a.level(actor) >= need;
    }

    /** Come canPexa, ma controlla anche il bersaglio: chi e' founder/co-founder lo puo' cambiare o depexare solo un founder. */
    public boolean canPexaTarget(CommandSender actor, UUID target, String roleIdOrNullToDepex) {
        String cur = roles.get(target);
        if (cur != null && isTop(cur) && !(actor instanceof org.bukkit.command.ConsoleCommandSender)
                && !(actor instanceof Player p && isFounder(p.getUniqueId()))) {
            return false;
        }
        if (roleIdOrNullToDepex == null) {
            return cur == null || canPexa(actor, cur);
        }
        return canPexa(actor, roleIdOrNullToDepex);
    }

    /** Gradi (id con "_", in ordine di ORDER) che l'actor puo' assegnare, co-founder e founder compresi. */
    public List<String> assignableBy(CommandSender actor) {
        List<String> out = new java.util.ArrayList<>();
        for (String r : ORDER) {
            if (canPexa(actor, r)) {
                out.add(r);
            }
        }
        return out;
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, String> e : roles.entrySet()) {
            y.set("roles." + e.getKey(), e.getValue());
        }
        List<String> was = new java.util.ArrayList<>();
        for (UUID u : wasStaff) {
            was.add(u.toString());
        }
        y.set("was-staff", was);
        List<String> dep = new java.util.ArrayList<>();
        for (UUID u : depexed) {
            dep.add(u.toString());
        }
        y.set("depexed", dep);
        for (Map.Entry<UUID, java.util.Set<String>> e : specials.entrySet()) {
            y.set("special." + e.getKey(), new java.util.ArrayList<>(e.getValue()));
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("roles.yml: " + ex.getMessage());
        }
    }

    /** Ruoli speciali: id del permesso (blockmania.role.<id>) e permesso di reparto equivalente (LuckPerms/PEX). */
    private static final String[][] SPECIAL_PERMS = {
            {"builder", "blockmania.dept.builder"},
            {"dev", "blockmania.dept.developer"},
            {"t-maker", "blockmania.dept.texturemaker"}};

    /** Id (stile permesso, es. "jr-helper") di tutti i ruoli filtrabili, dal piu' alto: config adminmania.roles + speciali. */
    public List<String> filterRoleIds() {
        List<String> out = new java.util.ArrayList<>();
        var sec = plugin.getConfig().getConfigurationSection("adminmania.roles");
        if (sec != null) {
            out.addAll(sec.getKeys(false));
        }
        java.util.Collections.reverse(out);
        for (String[] sp : SPECIAL_PERMS) {
            out.add(sp[0]);
        }
        return out;
    }

    /** Nome leggibile di un id di filterRoleIds. */
    public String filterLabel(String permRoleId) {
        return switch (permRoleId) {
            case "builder" -> "Builder";
            case "dev" -> "Developer";
            case "t-maker" -> "Texturemaker";
            default -> plugin.getConfig().getString("adminmania.roles." + permRoleId, permRoleId);
        };
    }

    /**
     * Ruoli staff ATTUALI del player (online o offline), il grado della scala per primo e poi i ruoli speciali.
     * Unisce il grado salvato (roles.yml, profilo/pexa) e i permessi blockmania.role.* / blockmania.dept.* (LuckPerms,
     * PEX) del player online. Vuoto = non e' staff (o e' sospeso: sospeso = non staff).
     */
    public List<String> rolesOf(UUID id) {
        List<String> out = new java.util.ArrayList<>();
        if (id == null) {
            return out;
        }
        if (plugin.getStaffDiscipline() != null && plugin.getStaffDiscipline().isSuspended(id)) {
            return out;
        }
        List<String> cfg = new java.util.ArrayList<>();
        var sec = plugin.getConfig().getConfigurationSection("adminmania.roles");
        if (sec != null) {
            cfg.addAll(sec.getKeys(false));
        }
        int best = -1;
        String stored = roles.get(id);
        if (stored != null) {
            best = cfg.indexOf(permId(stored));
        }
        java.util.Set<String> sp = new java.util.LinkedHashSet<>();
        for (String r : specials.getOrDefault(id, java.util.Set.of())) {
            sp.add(permId(r));
        }
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            // depexato dal plugin: i permessi di grado (es. "*" o LuckPerms) non lo rendono di nuovo staff
            for (int i = cfg.size() - 1; i > best && !(depexed.contains(id) && stored == null); i--) {
                if (online.hasPermission("blockmania.role." + cfg.get(i))) {
                    best = i;
                    break;
                }
            }
            for (String[] pr : SPECIAL_PERMS) {
                if (online.hasPermission("blockmania.role." + pr[0]) || online.hasPermission(pr[1])) {
                    sp.add(pr[0]);
                }
            }
        }
        if (best >= 0) {
            out.add(cfg.get(best));
        } else if (stored != null) {
            out.add(permId(stored));
        }
        for (String[] pr : SPECIAL_PERMS) {
            if (sp.contains(pr[0])) {
                out.add(pr[0]);
            }
        }
        return out;
    }

    /** Posizione di un ruolo (id stile permesso) nella gerarchia: piu' alto = numero piu' grande. */
    public int rankOf(String permRoleId) {
        List<String> f = filterRoleIds();
        int i = f.indexOf(permRoleId);
        return i < 0 ? -1 : f.size() - i;
    }

    /** Grado salvato del player (id di ORDER) o null se nessuno. */
    public String roleOf(UUID id) {
        return id == null ? null : roles.get(id);
    }

    /** Chi ha (o ha avuto) un grado staff o ha un ruolo speciale: per assegnare gli id staffer all'avvio. */
    public java.util.Set<UUID> knownStaff() {
        java.util.Set<UUID> out = new java.util.HashSet<>(wasStaff);
        out.addAll(roles.keySet());
        out.addAll(specials.keySet());
        return out;
    }

    /** Ruoli speciali (builder, dev, t_maker) del player. */
    public java.util.Set<String> specialsOf(UUID id) {
        java.util.Set<String> s = id == null ? null : specials.get(id);
        return s == null ? java.util.Set.of() : java.util.Set.copyOf(s);
    }

    /**
     * Assegna il grado. Un grado della scala (null o id sconosciuto = lo toglie) sostituisce il precedente e non
     * tocca i ruoli speciali; un ruolo speciale si aggiunge (o si toglie se c'e' gia') senza toccare il grado staff.
     */
    public void set(UUID id, String roleId, CommandSender by) {
        if (id == null) {
            return;
        }
        if (isSpecial(roleId)) {
            boolean has = specials.getOrDefault(id, java.util.Set.of()).contains(roleId);
            setSpecial(id, roleId, !has, by);
            return;
        }
        String old = roles.get(id);
        String to = roleId != null && SCALE.contains(roleId) ? roleId : null;
        if (to == null) {
            roles.remove(id);
            if (old != null) {
                depexed.add(id);   // depex vero: niente piu' grado da founders/permessi finche' non viene pexato di nuovo
            }
        } else {
            roles.put(id, to);
            depexed.remove(id);
        }
        // carriera staff: PEX (primo grado), REPEX (di nuovo dopo un depex), CAMBIO, DEPEX
        String kind = null;
        if (to == null && old != null) {
            kind = "DEPEX";
        } else if (to != null && old == null) {
            kind = wasStaff.contains(id) ? "REPEX" : "PEX";
        } else if (to != null && !to.equals(old)) {
            kind = "CAMBIO";
        }
        if (to != null) {
            wasStaff.add(id);
            if (plugin.getPlayerIds() != null) {
                plugin.getPlayerIds().ensureStaffId(id);   // id staffer al primo grado, resta anche dopo il depex
            }
        }
        if (kind != null && plugin.getStaffStats() != null) {
            plugin.getStaffStats().recordCareer(id, by instanceof Player bp ? bp.getUniqueId() : null, kind, old, to);
        }
        saveApplyLog(id, old, by);
    }

    /** Aggiunge un ruolo speciale (builder, dev, t_maker) senza toggle; non fa nulla se c'e' gia'. */
    public void addSpecial(UUID id, String roleId, CommandSender by) {
        setSpecial(id, roleId, true, by);
    }

    /** Toglie un ruolo speciale senza toggle; non fa nulla se non c'e'. */
    public void removeSpecial(UUID id, String roleId, CommandSender by) {
        setSpecial(id, roleId, false, by);
    }

    private void setSpecial(UUID id, String roleId, boolean add, CommandSender by) {
        if (id == null || !isSpecial(roleId)) {
            return;
        }
        java.util.Set<String> set = specials.computeIfAbsent(id, k -> new java.util.LinkedHashSet<>());
        boolean changed = add ? set.add(roleId) : set.remove(roleId);
        if (set.isEmpty()) {
            specials.remove(id);
        }
        if (!changed) {
            return;
        }
        if (add && plugin.getPlayerIds() != null) {
            plugin.getPlayerIds().ensureStaffId(id);   // id staffer anche per chi ha solo un ruolo speciale
        }
        saveApplyLog(id, "speciale " + roleId + (add ? " (aggiunto)" : " (tolto)"), by);
    }

    private void saveApplyLog(UUID id, String old, CommandSender by) {
        save();
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            apply(p);
            if (plugin.getNametags() != null) {
                plugin.getNametags().refresh(p);   // prefisso sopra la testa e tab aggiornati al cambio ruolo
            }
            if (plugin.getAmmo() != null) {
                plugin.getAmmo().refreshMain(p);   // bossbar: staff <-> giocatore subito, senza aspettare il prossimo giro
            }
        }
        String name = Bukkit.getOfflinePlayer(id).getName();
        plugin.getLogger().info("Grado di " + (name == null ? id : name) + ": " + old + " -> " + roles.get(id) + " " + specials.getOrDefault(id, java.util.Set.of())
                + (by == null ? "" : " (da " + by.getName() + ")"));
    }

    /** Toglie i permessi precedenti e da' quelli dei gradi fino a quello salvato. */
    public void apply(Player p) {
        PermissionAttachment old = attachments.remove(p.getUniqueId());
        if (old != null) {
            try {
                p.removeAttachment(old);
            } catch (IllegalArgumentException ex) {
                // gia' rimosso
            }
        }
        if (plugin.getStaffDiscipline() != null && plugin.getStaffDiscipline().isSuspended(p.getUniqueId())) {
            // sospeso: niente permessi di ruolo (scala e speciali) finche' la sospensione non finisce
            p.recalculatePermissions();
            return;
        }
        String role = roles.get(p.getUniqueId());
        java.util.Set<String> sp = specials.get(p.getUniqueId());
        if (role == null && (sp == null || sp.isEmpty())) {
            return;
        }
        PermissionAttachment att = p.addAttachment(plugin);
        int upTo = role == null ? -1 : SCALE.indexOf(role);
        for (int i = 0; i <= upTo; i++) {
            att.setPermission("blockmania.role." + permId(SCALE.get(i)), true);
        }
        if (sp != null) {
            for (String r : sp) {
                att.setPermission("blockmania.role." + permId(r), true);
            }
        }
        attachments.put(p.getUniqueId(), att);
        p.recalculatePermissions();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        founderJoin(event.getPlayer());
        apply(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        attachments.remove(event.getPlayer().getUniqueId());
    }
}
