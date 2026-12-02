package it.blockmania;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Punto unico per il suono del click nelle GUI e nei popup (config: gui-click). Va chiamato da OGNI click handler che
 * esegue un'azione (anche popup, selettori, conferme): GuiSound.click(player). Non suona se nello stesso momento e' partito
 * un suono di errore (la logica e' in BlockMania.guiClick) e non va usato per i click nell'inventario del player.
 * Funziona anche da codice statico (es. TicketDialog), senza avere il plugin in mano.
 */
public final class GuiSound {

    private GuiSound() {
    }

    /** Suono del click sul tasto di una GUI. */
    public static void click(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            JavaPlugin.getPlugin(BlockMania.class).guiClick(player);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            // plugin non ancora attivo / gia' spento: niente suono
        }
    }

    /** Come click(player), con il plugin gia' in mano. */
    public static void click(BlockMania plugin, Player player) {
        if (plugin != null && player != null) {
            plugin.guiClick(player);
        }
    }
}
