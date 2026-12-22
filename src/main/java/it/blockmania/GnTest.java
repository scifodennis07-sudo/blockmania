package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * G0 (ramo gui-nuove): popup di PROVA del sistema "velo + popup trasparente + overlay" (docs/proposte/profilo_popup/LEGGIMI.md).
 * /bm guitest: profilo pagina 2 a colori pieni + velo + popup deposito + overlay "bloccato". Serve a verificare nel client vero
 * l'ordine di resa dei glifi e l'alpha 100 del velo. Solo staff (blockmania.reload). Nessuna azione: i click sono annullati.
 */
public final class GnTest implements Listener {

    private static final class Holder implements InventoryHolder {
        private Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final BlockMania plugin;

    public GnTest(BlockMania plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        GuiTitle g = new GuiTitle(plugin);
        UserProfileGui up = plugin.getUserProfile();
        up.veiledBackground(g, p.getUniqueId(), 1);
        GnUi.glyph(g, "popup.deposito");
        GnUi.glyph(g, "ovl.deposito_riga1");
        GnUi.glyph(g, "ovl.deposito_riga2", 66);
        up.finishVeiled(g, p.getUniqueId());
        Holder h = new Holder();
        Component title = g.build();
        h.inv = Bukkit.createInventory(h, 54, title);
        p.openInventory(h.inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
