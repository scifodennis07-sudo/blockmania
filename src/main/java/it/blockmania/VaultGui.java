package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GUI del DEPOSITO: una pagina = un vault da 36 slot veri (righe 1..4 del container, slot 9..44). Fila alta: X (0-1), barra con
 * "SBLOCCATI n/5" (2-6), info (7-8). Fila 5: frecce di pagina SOTTO (47 = precedente, 51 = successiva, cicliche, sempre cliccabili) con N/M
 * nella barra. Le pagine non possedute mostrano il fondo BLOCCATO (lucchetto) e nessuno slot e' utilizzabile.
 * Un solo deposito aperto per proprietario alla volta (staff e player non si pestano i piedi).
 */
public final class VaultGui implements Listener, CommandExecutor {

    private static final int SIZE = 54;
    private static final int GRID_FIRST = 9;
    private static final int GRID_LAST = 44;
    private static final int PREV = 47;
    private static final int NEXT = 51;

    static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private UUID viewer;
        private UUID owner;
        private int page;
        private boolean locked;
        private Runnable back;
        /** Chiusa/sostituita: l'evento di chiusura non deve piu' riscrivere i dati. */
        private boolean retired;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final BlockMania plugin;
    private final VaultManager vaults;
    /** Deposito aperto per proprietario (uno solo alla volta). */
    private final Map<UUID, Holder> open = new HashMap<>();
    private final Map<UUID, Integer> lastPage = new HashMap<>();

    public VaultGui(BlockMania plugin, VaultManager vaults) {
        this.plugin = plugin;
        this.vaults = vaults;
        vaults.setGui(this);
    }

    private String msg(String key, String def) {
        return plugin.getConfig().getString("deposito.messages." + key, def);
    }

    // ------------------------------------------------------------------ comando

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length >= 3 && (args[0].equalsIgnoreCase("aggiungi") || args[0].equalsIgnoreCase("give"))) {
            if (sender instanceof Player sp && !isStaff(sp)) {
                sender.sendMessage(plugin.text(msg("no-permission", "&cNon puoi usare il deposito: ti manca il permesso blockmania.vault. Chiedi a un admin di darlo al tuo grado")));
                return true;
            }
            return addCommand(sender, args);
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Questo comando si usa solo in gioco: da console non puoi aprire il deposito.");
            return true;
        }
        if (!p.hasPermission("blockmania.vault")) {
            p.sendMessage(plugin.text(msg("no-permission", "&cNon puoi usare il deposito: ti manca il permesso blockmania.vault. Chiedi a un admin di darlo al tuo grado")));
            return true;
        }
        int page = lastPage.getOrDefault(p.getUniqueId(), 0);
        UUID target = p.getUniqueId();
        for (String a : args) {
            if (a.matches("[1-9]")) {
                page = Integer.parseInt(a) - 1;
            } else if (isStaff(p)) {
                OfflinePlayer op = Bukkit.getPlayerExact(a);
                if (op == null) {
                    OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(a);
                    op = cached;
                }
                if (op == null) {
                    p.sendMessage(plugin.text(msg("unknown-player", "&cNon trovo nessun giocatore con questo nick: controlla di averlo scritto bene, forse non è mai entrato nel server: &f") + a));
                    return true;
                }
                target = op.getUniqueId();
            }
        }
        open(p, target, page, null);
        return true;
    }

    /** /deposito aggiungi <nick> <materiale> [quantita]: mette un oggetto nel deposito di un player (staff e console), come farebbe una ricompensa. */
    private boolean addCommand(CommandSender sender, String[] args) {
        OfflinePlayer op = Bukkit.getPlayerExact(args[1]);
        if (op == null) {
            op = Bukkit.getOfflinePlayerIfCached(args[1]);
        }
        Material m = Material.matchMaterial(args[2]);
        if (op == null || m == null || !m.isItem() || m.isAir()) {
            sender.sendMessage(plugin.text("&cUso: /deposito aggiungi <nick> <materiale> [quantita]"));
            return true;
        }
        int n = 1;
        if (args.length > 3) {
            try {
                n = Math.max(1, Math.min(2304, Integer.parseInt(args[3])));
            } catch (NumberFormatException ex) {
                n = 1;
            }
        }
        boolean ok = vaults.deposit(op.getUniqueId(), new ItemStack(m, n));
        sender.sendMessage(plugin.text(ok ? "&aMesso nel deposito di &f" + args[1] + "&a: &f" + n + " " + m.name().toLowerCase(java.util.Locale.ROOT)
                : "&cNessuno spazio libero nei vault sbloccati di &f" + args[1] + "&c: nulla consegnato, fai liberare un vault o sbloccane un altro"));
        return true;
    }

    boolean isStaff(Player p) {
        if (p.hasPermission("blockmania.vault.staff")) {
            return true;
        }
        AdminCommand ac = plugin.getAdminCommand();
        return ac != null && ac.level(p) >= ac.levelOfRole("mod");
    }

    /** Apertura dal profilo (pulsante DEPOSITO): solo staff; la X torna al profilo. */
    public void openForStaff(Player staff, UUID target, Runnable back) {
        if (!isStaff(staff)) {
            staff.sendMessage(plugin.text(msg("no-permission", "&cNon puoi usare il deposito: ti manca il permesso blockmania.vault. Chiedi a un admin di darlo al tuo grado")));
            return;
        }
        open(staff, target, lastPage.getOrDefault(staff.getUniqueId(), 0), back);
    }

    // ------------------------------------------------------------------ apertura

    public void open(Player viewer, UUID owner, int page, Runnable back) {
        int pages = vaults.pages();
        page = ((page % pages) + pages) % pages;
        Holder busy = open.get(owner);
        if (busy != null && !busy.viewer.equals(viewer.getUniqueId())) {
            Player other = Bukkit.getPlayer(busy.viewer);
            if (other != null && other.isOnline() && other.getOpenInventory().getTopInventory().getHolder() == busy) {
                viewer.sendMessage(plugin.text(msg("busy", "&cNon puoi aprire il deposito: lo sta già usando &f%who%&c. Riprova tra poco.").replace("%who%", other.getName())));
                return;
            }
            open.remove(owner);
        }
        Holder old = open.get(owner);
        if (old != null) {
            persist(old);
            old.retired = true;
        }
        int allowed = vaults.allowed(owner);
        Holder h = new Holder();
        h.viewer = viewer.getUniqueId();
        h.owner = owner;
        h.page = page;
        h.locked = page >= allowed;
        h.back = back;
        boolean self = owner.equals(viewer.getUniqueId());
        h.inventory = Bukkit.createInventory(h, SIZE, title(viewer, h, self, allowed));
        fill(h, self, allowed);
        lastPage.put(viewer.getUniqueId(), page);
        open.put(owner, h);
        viewer.openInventory(h.inventory);
        if (self && vaults.pending(owner) > 0) {
            int n = vaults.pending(owner);
            viewer.sendMessage(plugin.text(msg("new-items", "&6DEPOSITO: &fHai %n% consegne nuove nel deposito.").replace("%n%", String.valueOf(n))));
            vaults.clearPending(owner);
        }
    }

    private Component title(Player viewer, Holder h, boolean self, int allowed) {
        int pages = vaults.pages();
        GuiTitle t = new GuiTitle(plugin);
        char ch = h.locked ? VaultGlyphs.LOCKED : VaultGlyphs.BASE;
        int adv = h.locked ? VaultGlyphs.LOCKED_ADV : VaultGlyphs.BASE_ADV;
        t.at(GnUi.IMG, "&f" + ch, VaultGlyphs.FONT, adv);
        GnUi.digitsCentered(plugin, t, (h.page + 1) + "/" + pages, 94, "minecraft:num_y129");
        // barra in alto: testo STATICO (il titolo non si puo' aggiornare mentre si spostano oggetti, quindi niente conteggio)
        GnUi.tinyC2(plugin, t, "SBLOCCATI " + allowed + "/" + pages, 189, 33, 84, "&f", true);
        t.atComponent(t.cursor(), Component.empty(), -7);   // come ItemsGui: da qui la convenzione del titolo nella linguetta (IMG -22)
        String n = String.valueOf(h.page + 1);
        if (self) {
            UpgradeManager.barTitle(plugin, t, "DEPOSITO " + n, "DEPOSITO");
        } else {
            String who = nameOf(h.owner);
            UpgradeManager.barTitle(plugin, t, "DEPOSITO " + n + " DI " + who, who + " " + n, "DEPOSITO " + n);
        }
        return t.build();
    }

    private String nameOf(UUID id) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() == null ? "?" : op.getName();
    }

    // ------------------------------------------------------------------ contenuto

    private ItemStack pane(String name, List<String> lore) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        Material m = Material.matchMaterial(plugin.getConfig().getString("deposito.invisible.material", "GLASS_PANE"));
        ItemStack stack = new ItemStack(m == null || !m.isItem() ? Material.GLASS_PANE : m);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("deposito.invisible.cmd", plugin.getConfig().getInt("items-gui.invisible.cmd", 999)));
        if (name == null) {
            meta.setHideTooltip(true);
        } else {
            meta.displayName(plugin.text(name));
            if (!lore.isEmpty()) {
                List<Component> lines = new ArrayList<>();
                for (String l : lore) {
                    lines.add(plugin.text(l));
                }
                meta.lore(lines);
            }
        }
        LoreWrap.fix(meta);
        stack.setItemMeta(meta);
        return stack;
    }

    private void fill(Holder h, boolean self, int allowed) {
        Inventory inv = h.inventory;
        int pages = vaults.pages();
        ItemStack blank = pane(null, List.of());
        for (int i = 0; i < SIZE; i++) {
            if (i < GRID_FIRST || i > GRID_LAST) {
                inv.setItem(i, blank);
            }
        }
        ItemStack close = pane(h.back != null ? "&cindietro" : "&cchiudi", List.of());
        inv.setItem(0, close);
        inv.setItem(1, close);
        int used = h.locked ? 0 : vaults.used(h.owner, h.page);
        List<String> st = new ArrayList<>();
        if (h.locked) {
            st.add("&7stato: &cbloccato");
            st.add("&7motivo: il tuo grado sblocca &f" + allowed + "&7 depositi su &f" + pages);
            st.add("&7contatta lo staff per sbloccare il bottino");
        } else {
            st.add("&7spazio usato: &f" + used + "&8/&f" + VaultManager.SLOTS);
        }
        ItemStack bar = pane("&7deposito &f" + (h.page + 1), st);
        for (int i = 2; i <= 6; i++) {
            inv.setItem(i, bar);
        }
        List<String> info = new ArrayList<>();
        info.add("&7vault: &f" + (h.page + 1) + "&8/&f" + pages);
        info.add("&7sbloccati: &f" + allowed + "&8/&f" + pages);
        int pend = vaults.pending(h.owner);
        if (!self) {
            info.add("&7proprietario: &f" + nameOf(h.owner));
        } else if (pend > 0) {
            info.add("&7consegne nuove: &e" + pend);
        }
        ItemStack infoItem = pane("&6informazioni", info);
        inv.setItem(7, infoItem);
        inv.setItem(8, infoItem);
        List<String> lore = List.of("&7vault: &f" + (h.page + 1) + "&8/&f" + pages);
        inv.setItem(PREV, pane("&epagina precedente", lore));
        inv.setItem(NEXT, pane("&epagina successiva", lore));
        if (h.locked) {
            ItemStack lock = pane("&cbloccato", List.of("&7contatta lo staff per sbloccare il bottino"));
            for (int s = GRID_FIRST; s <= GRID_LAST; s++) {
                inv.setItem(s, lock);
            }
        } else {
            VaultManager.Data d = vaults.dataOrNull(h.owner);
            ItemStack[] pg = d == null ? null : d.pages.get(h.page);
            for (int s = 0; s < VaultManager.SLOTS; s++) {
                ItemStack it = pg == null ? null : pg[s];
                inv.setItem(GRID_FIRST + s, it == null || it.getType().isAir() ? null : it.clone());
            }
        }
    }

    // ------------------------------------------------------------------ salvataggio e sincronizzazione

    /** Riscrive nei dati il contenuto della pagina aperta. */
    private void persist(Holder h) {
        if (h.retired || h.locked) {
            return;
        }
        VaultManager.Data d = vaults.data(h.owner);
        ItemStack[] pg = d.page(h.page);
        for (int s = 0; s < VaultManager.SLOTS; s++) {
            ItemStack it = h.inventory.getItem(GRID_FIRST + s);
            pg[s] = it == null || it.getType().isAir() ? null : it.clone();
            if (pg[s] != null) {
                d.unreadable.remove(h.page * 100 + s);
            }
        }
        vaults.markDirty();
    }

    void flushAll() {
        for (Holder h : open.values()) {
            persist(h);
        }
    }

    /** Prima di una modifica dall'API: i dati devono essere uguali a quello che il player vede. */
    void sync(UUID owner) {
        Holder h = open.get(owner);
        if (h != null) {
            persist(h);
        }
    }

    /** Dopo una modifica dall'API: la pagina aperta (se c'e') si ridisegna. */
    void refresh(UUID owner) {
        Holder h = open.get(owner);
        if (h == null || h.retired) {
            return;
        }
        Player v = Bukkit.getPlayer(h.viewer);
        if (v == null || v.getOpenInventory().getTopInventory().getHolder() != h) {
            return;
        }
        if (!h.locked) {
            VaultManager.Data d = vaults.dataOrNull(owner);
            ItemStack[] pg = d == null ? null : d.pages.get(h.page);
            for (int s = 0; s < VaultManager.SLOTS; s++) {
                ItemStack it = pg == null ? null : pg[s];
                h.inventory.setItem(GRID_FIRST + s, it == null || it.getType().isAir() ? null : it.clone());
            }
        }
    }

    // ------------------------------------------------------------------ eventi

    private static boolean grid(int raw) {
        return raw >= GRID_FIRST && raw <= GRID_LAST;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        int raw = e.getRawSlot();
        boolean inTop = raw >= 0 && raw < SIZE;
        ClickType click = e.getClick();
        InventoryAction action = e.getAction();
        if (click == ClickType.DOUBLE_CLICK || action == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        if (inTop) {
            if (!grid(raw)) {
                e.setCancelled(true);
                if (e.getClick().isLeftClick() || e.getClick().isRightClick()) {
                    button(p, h, raw);
                }
                return;
            }
            if (h.locked) {
                e.setCancelled(true);
                denyLocked(p, h);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> persist(h));
            return;
        }
        // inventario del player in basso
        if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getClickedInventory() != null) {
            e.setCancelled(true);
            if (h.locked) {
                denyLocked(p, h);
                return;
            }
            ItemStack cur = e.getCurrentItem();
            if (cur == null || cur.getType().isAir()) {
                return;
            }
            ItemStack rest = insert(h.inventory, cur.clone());
            if (rest != null && rest.getAmount() >= cur.getAmount()) {
                plugin.sendDefault(p, "vault-deny-full", VAULT_FULL, "%page%", String.valueOf(h.page + 1),
                        "%slots%", String.valueOf(VaultManager.SLOTS), "%pages%", String.valueOf(vaults.pages()));
            }
            e.setCurrentItem(rest == null || rest.getAmount() <= 0 ? null : rest);
            Bukkit.getScheduler().runTask(plugin, () -> persist(h));
        }
    }

    static final String VAULT_LOCKED = RewardDenials.DEFAULTS.get("vault-deny-locked");
    static final String VAULT_FULL = RewardDenials.DEFAULTS.get("vault-deny-full");

    private void denyLocked(Player p, Holder h) {
        plugin.sendDefault(p, "vault-deny-locked", VAULT_LOCKED, "%page%", String.valueOf(h.page + 1),
                "%allowed%", String.valueOf(vaults.allowed(h.owner)), "%pages%", String.valueOf(vaults.pages()));
    }

    /** Mette l'oggetto negli slot del vault (prima completa le pile, poi gli slot vuoti); torna quello che non ci sta. */
    private ItemStack insert(Inventory inv, ItemStack item) {
        int max = Math.max(1, item.getMaxStackSize());
        for (int pass = 0; pass < 2 && item.getAmount() > 0; pass++) {
            for (int s = GRID_FIRST; s <= GRID_LAST && item.getAmount() > 0; s++) {
                ItemStack cur = inv.getItem(s);
                if (pass == 0 && cur != null && !cur.getType().isAir() && cur.isSimilar(item) && cur.getAmount() < max) {
                    int add = Math.min(item.getAmount(), max - cur.getAmount());
                    cur.setAmount(cur.getAmount() + add);
                    item.setAmount(item.getAmount() - add);
                } else if (pass == 1 && (cur == null || cur.getType().isAir())) {
                    ItemStack put = item.clone();
                    put.setAmount(Math.min(item.getAmount(), max));
                    inv.setItem(s, put);
                    item.setAmount(item.getAmount() - put.getAmount());
                }
            }
        }
        return item.getAmount() <= 0 ? null : item;
    }

    private void button(Player p, Holder h, int raw) {
        if (raw == 0 || raw == 1) {
            GuiSound.click(plugin, p);
            persist(h);
            Runnable back = h.back;
            if (back != null) {
                h.back = null;
                back.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
            }
        } else if (raw == PREV || raw == NEXT) {
            GuiSound.click(plugin, p);
            int step = raw == NEXT ? 1 : -1;
            UUID owner = h.owner;
            int to = h.page + step;
            Runnable back = h.back;
            persist(h);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) {
                    open(p, owner, to, back);
                }
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        boolean touchesTop = false;
        for (int raw : e.getRawSlots()) {
            if (raw < SIZE) {
                touchesTop = true;
                if (!grid(raw) || h.locked) {
                    e.setCancelled(true);
                    if (h.locked && grid(raw) && e.getWhoClicked() instanceof Player dp) {
                        denyLocked(dp, h);
                    }
                    return;
                }
            }
        }
        if (touchesTop) {
            Bukkit.getScheduler().runTask(plugin, () -> persist(h));
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Holder h) {
            persist(h);
            h.retired = true;
            if (open.get(h.owner) == h) {
                open.remove(h.owner);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        vaults.allowed(e.getPlayer().getUniqueId());   // aggiorna il grado salvato (serve per vedere il player offline)
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        vaults.allowed(e.getPlayer().getUniqueId());
        lastPage.remove(e.getPlayer().getUniqueId());
    }

}
