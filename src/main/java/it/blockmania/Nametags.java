package it.blockmania;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Prefisso sopra la testa (nametag) accanto al nome: il prefisso del gruppo del permission plugin (Vault Chat, che
 * LuckPerms/PEX registrano) e, se non c'e', il grado staff del plugin. Si usa un Team del scoreboard principale per
 * giocatore (solo prefisso: il nome resta quello originale). Aggiornato a join, cambio ruolo, reload e ogni 30 s
 * (cambi fatti da LuckPerms/PEX, sospensioni).
 */
public final class Nametags implements Listener {

    private static final String TEAM_PREFIX = "bmr";
    /** Font vanilla, da mettere esplicito su tutto cio' che segue una pillola (pex_n/pex non devono ereditare). */
    private static final Key DEFAULT_FONT = Key.key("minecraft:default");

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

    /** Con Vault (prefisso del gruppo presente) i nomi li gestisce il permission plugin: le pex non si toccano. */
    public boolean vaultActive(Player p) {
        String pre = vaultPrefix(p);
        return pre != null && !pre.isBlank();
    }

    /** Prefisso dalle pex del plugin: sopra la testa SOLO la pillola col nome del grado piu' alto (font pex_n, ONDATA 4 punto 1). */
    private Component pexLogo(Player p) {
        if (!plugin.getConfig().getBoolean("pex.enabled", true)) {
            return null;
        }
        String top = SpecialRanks.of(plugin).topRank(p.getUniqueId());
        if ("player".equals(top) && !plugin.getConfig().getBoolean("pex.show-player", true)) {
            return null;
        }
        Component c = SpecialRanks.comp(top, false, true);   // font pex_n: solo pillola col nome del grado, niente logo
        return c.equals(Component.empty()) ? null : c;
    }

    /** Pillole (pex_n) da mostrare in chat e tab: staff piu' alto, VIP, rank speciali (massimo pex.chat-max). */
    public Component pills(Player p) {
        if (!plugin.getConfig().getBoolean("pex.enabled", true)) {
            return Component.empty();
        }
        List<String> all = SpecialRanks.of(plugin).displayRanks(p.getUniqueId());
        if (all.isEmpty()) {
            if (!plugin.getConfig().getBoolean("pex.show-player", true)) {
                return Component.empty();
            }
            all = List.of("player");
        }
        int max = 1;   // una sola pillola: il grado piu importante (decisione di Dennis)
        List<Component> parts = new ArrayList<>();
        for (String r : all) {
            if (parts.size() >= max) {
                break;
            }
            parts.add(SpecialRanks.comp(r, false, true));
        }
        return Component.join(JoinConfiguration.separator(Component.text(" ")), parts);
    }

    /** Aggiorna il nome in tab (solo pillola) senza Vault. */
    private void refreshTab(Player p) {
        if (!plugin.getConfig().getBoolean("pex.enabled", true) || vaultActive(p)) {
            return;
        }
        Component pills = pills(p);
        // il font pex_n NON deve ereditare sul nome (quadratini): spazio e nome hanno il font default esplicito
        p.playerListName(pills.equals(Component.empty()) ? null : Component.empty().append(pills)
                .append(Component.text(" ").font(DEFAULT_FONT))
                .append(Component.text(p.getName()).font(DEFAULT_FONT)));
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player p = event.getPlayer();
        if (!plugin.getConfig().getBoolean("pex.enabled", true) || vaultActive(p)) {
            return;   // con Vault i nomi in chat non si toccano
        }
        // calcolato qui (thread di chat): solo letture di dati in memoria; un errore non deve rompere la chat
        final Component pills;
        try {
            pills = pills(p);
        } catch (RuntimeException ex) {
            return;
        }
        if (pills.equals(Component.empty())) {
            return;
        }
        event.renderer((source, name, message, viewer) -> Component.empty().append(pills)
                .append(Component.text(" ").font(DEFAULT_FONT))
                .append(name.font(DEFAULT_FONT)).append(Component.text(": ")).append(message));
    }

    /** Prefisso (con codici &) del player: Vault/LuckPerms, altrimenti il grado staff del plugin, altrimenti vuoto. */
    private String prefixOf(Player p) {
        String pre = vaultPrefix(p);
        return pre != null && !pre.isBlank() ? pre.trim() : "";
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
        Component prefix = null;
        if (pre.isEmpty()) {
            Component logo = pexLogo(p);
            if (logo != null) {
                prefix = Component.empty().append(logo).append(Component.text(" ").font(DEFAULT_FONT));
            }
            refreshTab(p);
        }
        if (pre.isEmpty() && prefix == null) {
            if (mine != null) {
                mine.removeEntry(p.getName());
                mine.unregister();
            }
            return;
        }
        if (mine == null) {
            mine = sb.registerNewTeam(name);
        }
        mine.prefix(prefix != null ? prefix : plugin.color(pre + " "));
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
