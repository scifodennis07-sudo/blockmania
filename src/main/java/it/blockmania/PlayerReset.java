package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.persistence.PersistentDataContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Reset di un giocatore: riporta allo stato iniziale tutto tranne le sanzioni (per quelle c'e' SanctionManager.resetAll).
 *
 * Online: si azzerano tutti i dati salvati sul giocatore dal plugin (palle, shell, coin, blockcoin, miniera, ricompense,
 * livelli ritirati, potenziamenti, stamina e attacco potenziato, tutorial visto, scelte, contatori sparati...),
 * le sue copie personali delle miniere e lo snapshot dei contatori.
 * Offline: i dati sul giocatore (PDC) non si possono toccare senza che sia connesso, quindi si azzerano subito i file
 * (copie miniere, snapshot contatori) e il resto va nella coda offline unica (OfflinePdc) come "momento zero": al login
 * si applica al suo posto, nell'ordine in cui lo staff ha fatto le cose (le modifiche fatte dopo il reset restano).
 * Finche' il reset e' in coda il profilo mostra i valori di partenza.
 *
 * Si tocca solo cio' che appartiene a quel giocatore: nessun mondo, nessun file di altri. Va chiamato dal thread principale.
 */
public final class PlayerReset implements Listener {

    /** Chiavi del plugin sul giocatore che NON sono progressi: flag staff e ritorno dalla miniera. */
    private static final Set<String> KEEP = Set.of("limits_off", "mine_return");

    private final BlockMania plugin;

    public PlayerReset(BlockMania plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /** Azzera tutto tranne le sanzioni. Ritorna un riassunto su una riga (cosa fatto e cosa no). */
    public String resetPlayer(UUID target, CommandSender by) {
        if (target == null) {
            return "Giocatore non valido.";
        }
        List<String> done = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Player online = Bukkit.getPlayer(target);

        // copie personali delle miniere (file del solo giocatore)
        try {
            MineTemplates mt = plugin.getMineTemplates();
            if (mt != null) {
                int n = mt.resetPlayer(target);
                done.add("miniere (" + n + " copie)");
            } else {
                skipped.add("miniere");
            }
        } catch (RuntimeException e) {
            skipped.add("miniere (" + e.getMessage() + ")");
        }

        // snapshot dei contatori (counters.yml, solo la sua sezione)
        try {
            if (plugin.getCounters() != null) {
                plugin.getCounters().forget(target);
                done.add("contatori salvati");
            }
        } catch (RuntimeException e) {
            skipped.add("contatori salvati (" + e.getMessage() + ")");
        }

        if (online != null) {
            try {
                int n = wipeOnline(online);
                done.add("dati del giocatore (" + n + " valori: palle, shell, coin, blockcoin, miniera, ricompense, "
                        + "potenziamenti, stamina, attacco potenziato, tutorial)");
            } catch (RuntimeException e) {
                skipped.add("dati del giocatore (" + e.getMessage() + ")");
            }
        } else {
            OfflinePdc.get(plugin).addReset(target, by == null ? "console" : by.getName());
            skipped.add("dati sul giocatore (offline: verranno azzerati al prossimo ingresso, prima delle modifiche fatte dopo)");
        }

        String name = nameOf(target, online);
        String who = by == null ? "console" : by.getName();
        plugin.getLogger().info("Reset di " + name + " eseguito da " + who + ": " + String.join(", ", done)
                + (skipped.isEmpty() ? "" : " | non fatto subito: " + String.join(", ", skipped)));

        StringBuilder sb = new StringBuilder("Reset di ").append(name).append(": ");
        sb.append(done.isEmpty() ? "niente azzerato" : String.join(", ", done));
        if (!skipped.isEmpty()) {
            sb.append(" | non fatto: ").append(String.join(", ", skipped));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ online

    /** Reset in coda applicato al login (OfflinePdc): toglie i valori, la grafica la ridisegna chi applica la coda. */
    int wipe(Player p) {
        return wipeOnline(p);
    }

    /** Toglie dal giocatore ogni valore salvato dal plugin (tranne i flag staff) e ridisegna cio' che dipende da loro. */
    private int wipeOnline(Player p) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        String ns = new NamespacedKey(plugin, "x").getNamespace();
        List<NamespacedKey> remove = new ArrayList<>();
        for (NamespacedKey k : pdc.getKeys()) {
            if (k.getNamespace().equals(ns) && !KEEP.contains(k.getKey())) {
                remove.add(k);
            }
        }
        for (NamespacedKey k : remove) {
            pdc.remove(k);
        }
        try {
            if (plugin.getUpgrades() != null) {
                plugin.getUpgrades().refreshLaunchers(p);
            }
            if (plugin.getAmmo() != null) {
                plugin.getAmmo().refreshMain(p);
            }
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Reset: aggiornamento grafica di " + p.getName() + ": " + e.getMessage());
        }
        return remove.size();
    }

    private static String nameOf(UUID id, Player online) {
        if (online != null) {
            return online.getName();
        }
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() != null ? op.getName() : id.toString();
    }
}
