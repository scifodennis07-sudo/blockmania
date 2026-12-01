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
    public static final List<String> SCALE = List.of("jr_helper", "helper", "jr_mod", "mod", "sr_mod", "jr_admin", "admin", "sr_admin");
    /** Ruoli speciali fuori scala: permesso a parte, si sommano al grado staff. */
    public static final List<String> SPECIAL = List.of("builder", "dev", "t_maker");
    /** Ordine mostrato nel popup (indice = glifo U+E120 + indice, ruolo-1..11). */
    public static final List<String> ORDER = List.of("jr_helper", "helper", "jr_mod", "mod", "sr_mod", "jr_admin", "admin", "sr_admin",
            "builder", "dev", "t_maker");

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

    public StaffRoles(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "roles.yml");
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
        if (file.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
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
        for (Player p : Bukkit.getOnlinePlayers()) {
            apply(p);
        }
        if (plugin.getNametags() != null) {
            plugin.getNametags().refreshAll();
        }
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
            for (int i = cfg.size() - 1; i > best; i--) {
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
        } else {
            roles.put(id, to);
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
                plugin.getNametags().refresh(p);   // prefisso sopra la testa aggiornato al cambio ruolo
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
        apply(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        attachments.remove(event.getPlayer().getUniqueId());
    }
}
