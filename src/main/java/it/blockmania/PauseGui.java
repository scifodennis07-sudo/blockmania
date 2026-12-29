package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * POPUP PAUSA (grafica di Irene, turni_popup_pausa.png): "SEI ANDATO IN PAUSA PER:" + timer che scorre + FINE PAUSA (slot 29..33),
 * sopra la GUI turni scurita (titolo identico, solo piu' scuro). Il popup NON si chiude in nessun modo tranne FINE PAUSA:
 * <ul>
 *     <li>ESC / chiusure: si riapre al tick dopo; altre GUI aperte sopra: un controllo ogni secondo lo rimette.</li>
 *     <li>Il timer parte dal timestamp salvato in Shifts: continua anche offline / dopo un crash, e al rientro nel server il
 *     popup si riapre finche' la pausa non finisce.</li>
 *     <li>FINE PAUSA apre l'incudine (o la chat se il motivo e' lungo) per il motivo; ESC sull'incudine = di nuovo il popup;
 *     col motivo la pausa finisce e il popup chiude.</li>
 * </ul>
 * Il timer e' nel titolo: ogni turni.pausa.aggiorna-secondi il popup si riapre con il tempo nuovo.
 */
public final class PauseGui implements Listener {

    private static final String POPUP_FONT = "minecraft:turni_popup";
    private static final String POPUP_IMAGE = "";
    private static final int POPUP_REAL = 166;
    private static final int[] S_END = {29, 30, 31, 32, 33};
    private static final String PHRASE_FONT = "minecraft:tiny_y50";   // ONDATA 5 (C): alzata di 4 px (era y54, attaccata al riquadro)
    private static final String TIMER_FONT = "minecraft:tiny_y66";   // v1.91.3: lettere y67..71 al centro del riquadro y64..75 (prima y71 = sul bordo basso)
    private static final int CX = 94;
    /** Dopo quanto un'incudine / una chat per il motivo senza risposta non ferma piu' il popup. */
    private static final long ASK_MS = 5L * 60_000L;

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        boolean closing;   // chiusura voluta (FINE PAUSA finita)
        boolean dead;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final BlockMania plugin;
    /** Chi sta scrivendo il motivo (incudine / chat): fino a quando il popup non lo riprende. */
    private final Map<UUID, Long> asking = new HashMap<>();
    private BukkitTask task;

    public PauseGui(BlockMania plugin) {
        this.plugin = plugin;
    }

    public void start() {
        long every = Math.max(1, plugin.getConfig().getInt("turni.pausa.aggiorna-secondi", 1)) * 20L;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, every);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    /** Ogni secondo: chi e' in pausa vede il popup col timer aggiornato (anche se ha chiuso o aperto altro). */
    private void tick() {
        Shifts s = Shifts.of(plugin);
        if (s == null) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (!s.onPause(id)) {
                continue;
            }
            Long until = asking.get(id);
            if (until != null) {
                if (now < until) {
                    continue;
                }
                asking.remove(id);   // incudine / chat abbandonata: il popup torna
            }
            if (p.isDead()) {
                continue;
            }
            open(p);
        }
    }

    /** Apre (o riapre con il timer aggiornato) il popup di chi e' in pausa. */
    public void open(Player p) {
        Shifts s = Shifts.of(plugin);
        ShiftsGui gui = plugin.getShiftsGui();
        if (s == null || gui == null || !s.onPause(p.getUniqueId())) {
            return;
        }
        long start = s.pauseStart(p.getUniqueId());
        long elapsed = Math.max(0, System.currentTimeMillis() - start);
        ShiftsGui.View v = gui.viewOf(p);
        Holder h = new Holder();
        GuiTitle g = new GuiTitle(plugin);
        // sfondo: la GUI turni a colori pieni, scurita (titolo compreso); sopra il pannello del popup (advance reale 166)
        UserProfilePowers.drawDimmed(plugin, g, bg -> gui.drawBoard(bg, p, v, 7));
        g.at(-15, "&f" + POPUP_IMAGE, POPUP_FONT, POPUP_REAL);
        g.atComponent(g.cursor(), Component.empty(), -7);   // cursore 7 px indietro (come confirmOver)
        ShiftsGui.tinyCentered(plugin, g, "SEI ANDATO IN PAUSA PER:", CX, PHRASE_FONT, "&#535353", null, 0);
        ShiftsGui.tinyCentered(plugin, g, clock(elapsed), CX, TIMER_FONT, "&f", "&#444444", 0);
        // il popup e' gia' aperto (timer che avanza ogni secondo): si cambia SOLO il titolo, senza chiudere ne' riaprire
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder cur) {
            GuiToast gt = plugin.getGuiToast();
            if (gt != null && gt.retitle(p, cur.inventory, g.build())) {
                return;
            }
        }
        h.inventory = Bukkit.createInventory(h, 54, g.build());
        List<String> lore = new ArrayList<>();
        lore.add("&7durata: &f" + clock(elapsed));
        lore.add("");
        lore.add("&esinistro fine pausa");
        ItemStack btn = pane("&afine pausa", lore);
        for (int slot : S_END) {
            h.inventory.setItem(slot, btn);
        }
        p.openInventory(h.inventory);
    }

    /** MM:SS sotto l'ora, H:MM:SS dopo (il testo e' sempre centrato per larghezza). */
    static String clock(long ms) {
        long sec = ms / 1000L;
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        return h > 0 ? h + ":" + two(m) + ":" + two(s) : two(m) + ":" + two(s);
    }

    private static String two(long n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    // ==================================================================
    //  FINE PAUSA -> motivo
    // ==================================================================

    private void finish(Player p) {
        UUID id = p.getUniqueId();
        Shifts s = Shifts.of(plugin);
        if (s == null || !s.onPause(id)) {
            return;
        }
        asking.put(id, System.currentTimeMillis() + ASK_MS);
        plugin.getProfileUi().askText(p, "motivo della pausa", "MOTIVO PAUSA", "", text -> {
            reason(p, text);
        }, () -> {
            asking.remove(id);   // annullato (X / ESC): la pausa continua, torna il popup
            if (p.isOnline() && s.onPause(id)) {
                open(p);
            }
        });
    }

    private void reason(Player p, String text) {
        UUID id = p.getUniqueId();
        Shifts s = Shifts.of(plugin);
        String t = text == null ? "" : text.trim();
        int min = Math.max(1, plugin.getConfig().getInt("turni.pausa.motivo-minimo", 3));
        if (t.length() < min) {
            GuiMsg.send(plugin, p, "&cNon ho avviato la pausa: serve un motivo di almeno " + min + " caratteri. Scrivilo in chat e riprova.");
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
            asking.put(id, System.currentTimeMillis() + ASK_MS);
            finish(p);
            return;
        }
        Shifts.Pause done = s == null ? null : s.endPause(id, t);
        asking.remove(id);
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h) {
            h.closing = true;
            p.closeInventory();
        }
        if (done != null) {
            GuiMsg.send(plugin, p, "&aPausa finita. Durata: " + clock(done.end() - done.start()));
        }
    }

    // ==================================================================
    //  Item
    // ==================================================================

    private ItemStack pane(String name, List<String> lore) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(LoreWrap.name(name)));
        List<Component> l = new ArrayList<>();
        for (String line : LoreWrap.wrap(lore)) {
            l.add(line == null || line.isBlank() ? plugin.color(" ") : plugin.text(line));
        }
        meta.lore(l);
        stack.setItemMeta(meta);
        return stack;
    }

    // ==================================================================
    //  Eventi
    // ==================================================================

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        event.setCancelled(true);   // tutto il resto e' bloccato
        if (!(event.getWhoClicked() instanceof Player p) || event.getClickedInventory() != event.getView().getTopInventory()
                || !event.getClick().isLeftClick() || h.dead) {
            return;
        }
        for (int slot : S_END) {
            if (slot == event.getRawSlot()) {
                h.dead = true;
                GuiSound.click(plugin, p);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) {
                        finish(p);
                    }
                });
                return;
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    /** ESC (o altra chiusura): si riapre al tick dopo finche' la pausa non e' finita. Non per OPEN_NEW (il nostro refresh) ne' uscita dal server. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder h) || h.closing || !plugin.isEnabled()) {
            return;
        }
        InventoryCloseEvent.Reason r = event.getReason();
        if (r == InventoryCloseEvent.Reason.OPEN_NEW || r == InventoryCloseEvent.Reason.DISCONNECT
                || !(event.getPlayer() instanceof Player p)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            Shifts s = Shifts.of(plugin);
            if (p.isOnline() && !p.isDead() && s != null && s.onPause(p.getUniqueId())
                    && !asking.containsKey(p.getUniqueId())) {
                open(p);
            }
        });
    }

    /** Rientro nel server in pausa (anche dopo un crash): il popup si riapre. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        asking.remove(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Shifts s = Shifts.of(plugin);
            if (p.isOnline() && s != null && s.onPause(p.getUniqueId())) {
                open(p);
            }
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        asking.remove(event.getPlayer().getUniqueId());
    }
}
