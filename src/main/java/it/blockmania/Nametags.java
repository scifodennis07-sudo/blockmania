package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.List;

/**
 * Prefisso sopra la testa (nametag) accanto al nome: il prefisso del gruppo del permission plugin (Vault Chat, che
 * LuckPerms/PEX registrano) e, se non c'e', il grado staff del plugin. Si usa un Team del scoreboard principale per
 * giocatore (solo prefisso: il nome resta quello originale). Aggiornato a join, cambio ruolo, reload e ogni 30 s
 * (cambi fatti da LuckPerms/PEX, sospensioni).
 */
public final class Nametags implements Listener {

    private static final String TEAM_PREFIX = "bmr";

    private final BlockMania plugin;
    private BukkitTask task;

    public Nametags(BlockMania plugin) {
        this.plugin = plugin;
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshAll, 100L, 600L);
        refreshAll();
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        Scoreboard sb = board();
        if (sb == null) {
            return;
        }
        for (Team t : List.copyOf(sb.getTeams())) {
            if (t.getName().startsWith(TEAM_PREFIX)) {
                t.unregister();
            }
        }
    }

    private Scoreboard board() {
        return Bukkit.getScoreboardManager() == null ? null : Bukkit.getScoreboardManager().getMainScoreboard();
    }

    private String teamName(Player p) {
        return TEAM_PREFIX + p.getUniqueId().toString().replace("-", "").substring(0, 12);
    }

    public void refreshAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            refresh(p);
        }
    }

    /** Prefisso (con codici &) del player: Vault/LuckPerms, altrimenti il grado staff del plugin, altrimenti vuoto. */
    private String prefixOf(Player p) {
        String pre = vaultPrefix(p);
        if (pre != null && !pre.isBlank()) {
            return pre.trim();
        }
        StaffRoles sr = plugin.getStaffRoles();
        if (sr == null) {
            return "";
        }
        List<String> r = sr.rolesOf(p.getUniqueId());
        return r.isEmpty() ? "" : "&7" + sr.filterLabel(r.get(0));
    }

    /** Prefisso del gruppo dal permission plugin tramite Vault (se presente): nessuna dipendenza in compilazione. */
    private String vaultPrefix(Player p) {
        try {
            Class<?> chat = Class.forName("net.milkbowl.vault.chat.Chat");
            RegisteredServiceProvider<?> reg = Bukkit.getServicesManager().getRegistration(chat);
            if (reg == null) {
                return null;
            }
            Object provider = reg.getProvider();
            Object out = chat.getMethod("getPlayerPrefix", Player.class).invoke(provider, p);
            return out instanceof String s ? s : null;
        } catch (Throwable ex) {
            return null;   // Vault assente o senza chat: si usa il grado del plugin
        }
    }

    public void refresh(Player p) {
        Scoreboard sb = board();
        if (sb == null || p == null || !p.isOnline()) {
            return;
        }
        String name = teamName(p);
        Team mine = sb.getTeam(name);
        Team current = sb.getEntryTeam(p.getName());
        if (current != null && !current.getName().equals(name)) {
            return;   // il player e' gia' in un team di un altro plugin: non si tocca
        }
        String pre = prefixOf(p);
        if (pre.isEmpty()) {
            if (mine != null) {
                mine.removeEntry(p.getName());
                mine.unregister();
            }
            return;
        }
        if (mine == null) {
            mine = sb.registerNewTeam(name);
        }
        mine.prefix(plugin.color(pre + " "));
        if (!mine.hasEntry(p.getName())) {
            mine.addEntry(p.getName());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        // un tick dopo: StaffRoles.apply (permessi) e Vault hanno gia' i dati del player
        Bukkit.getScheduler().runTaskLater(plugin, () -> refresh(p), 2L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Scoreboard sb = board();
        Team t = sb == null ? null : sb.getTeam(teamName(event.getPlayer()));
        if (t != null) {
            t.unregister();
        }
    }
}
