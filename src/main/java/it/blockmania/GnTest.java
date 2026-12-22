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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.Material;
import java.util.List;
import java.util.UUID;

/**
 * G0 (ramo gui-nuove): popup di PROVA del sistema "velo + popup trasparente + overlay" (docs/proposte/profilo_popup/LEGGIMI.md).
 * /bm guitest: profilo pagina 2 a colori pieni + velo + popup deposito + overlay "bloccato". Serve a verificare nel client vero
 * l'ordine di resa dei glifi e l'alpha 100 del velo. Solo staff (blockmania.reload). Nessuna azione: i click sono annullati.
 */
public final class GnTest implements Listener {

    private static final class Holder implements InventoryHolder {
        private Inventory inv;
        private Runnable back;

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
        up.veiledBackground(g, p.getUniqueId(), UserProfileGui.PAGE_MAIN);
        GnUi.glyph(g, "popup.deposito");
        GnUi.glyph(g, "ovl.deposito_riga1");
        GnUi.glyph(g, "ovl.deposito_riga2", 66);
        up.finishVeiled(g, p.getUniqueId());
        Holder h = new Holder();
        Component title = g.build();
        h.inv = Bukkit.createInventory(h, 54, title);
        p.openInventory(h.inv);
    }

    /** G1: popup "in arrivo" del profilo (deposito, chiavi, assegni, buoni): solo grafica, nessuna logica; un clic qualsiasi torna al profilo. */
    public void openSoon(Player p, UUID target, String kind, int page, Runnable back) {
        GuiTitle g = new GuiTitle(plugin);
        plugin.getUserProfile().veiledBackground(g, target, UserProfileGui.PAGE_MAIN);
        GnUi.glyph(g, "popup." + kind);
        if (kind.equals("deposito")) {
            GnUi.glyph(g, "ovl.deposito_riga1");
            GnUi.glyph(g, "ovl.deposito_riga2", 66);
        }
        plugin.getUserProfile().finishVeiled(g, target);
        Holder h = new Holder();
        h.back = back;
        h.inv = Bukkit.createInventory(h, 54, g.build());
        ItemStack it = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = it.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("items-gui.invisible.cmd", 999));
        meta.displayName(plugin.text("&7" + kind + ": &8in arrivo"));
        meta.lore(List.of(plugin.text("&7clicca per tornare al profilo")));
        it.setItemMeta(meta);
        for (int i = 0; i < 54; i++) {
            h.inv.setItem(i, it);
        }
        p.openInventory(h.inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder h) {
            e.setCancelled(true);
            if (h.back != null && e.getClickedInventory() == h.inv && e.getWhoClicked() instanceof Player p) {
                GuiSound.click(plugin, p);
                Runnable r = h.back;
                h.back = null;
                r.run();
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
