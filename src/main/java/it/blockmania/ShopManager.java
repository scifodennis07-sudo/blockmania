package it.blockmania;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Negozi fatti con gli armor stand:
 *  - "ammo": comprare le palle (riempie al massimo per un prezzo fisso)
 *  - "sell": vendere le blockshell in cambio di coin
 * Il testo sopra lo stand (ologramma) compare solo al giocatore che lo guarda.
 */
public final class ShopManager implements Listener {

    /**
     * Tutti i negozi: ogni voce della sezione "shops" del config. "sell" vende le blockshell,
     * tutti gli altri (ammo, doubleball, ghostball ...) vendono palle.
     */
    public List<String> types() {
        var section = plugin.getConfig().getConfigurationSection("shops");
        List<String> out = new ArrayList<>();
        if (section != null) {
            for (String key : section.getKeys(false)) {
                if (section.isConfigurationSection(key)) {
                    out.add(key);
                }
            }
        }
        return out;
    }

    private final BlockMania plugin;

    /** Ologramma attuale di ogni giocatore. */
    private final Map<UUID, Holo> holos = new HashMap<>();
    /** Rimozione del negozio da confermare: player -> (stand, scadenza). Eliminare chiede sempre conferma (R-DEL). */
    private final Map<UUID, PendingRemove> pendingRemove = new HashMap<>();

    private record PendingRemove(UUID stand, long until) {
    }

    private static final long REMOVE_CONFIRM_MS = 5000L;
    /** Vendite in corso. */
    private final Map<UUID, Sale> sales = new HashMap<>();
    private BukkitTask holoTask;

    private record Holo(TextDisplay display, UUID stand) {
    }

    private static final class Sale {
        BossBar bar;
        BukkitTask task;
        Location where;
        Location startPos;
        Deque<Integer> queue = new ArrayDeque<>();
        Map<Integer, Integer> groups = new TreeMap<>();
        int total;
        int done;
        int coins;
        int expected;
    }

    public ShopManager(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  Avvio / stop
    // ------------------------------------------------------------------

    public void start() {
        long period = Math.max(1, plugin.getConfig().getLong("hologram.update-ticks", 5));
        holoTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::updateHolograms, 20L, period);
    }

    public void stop() {
        if (holoTask != null) {
            holoTask.cancel();
            holoTask = null;
        }
        for (Holo h : holos.values()) {
            h.display().remove();
        }
        holos.clear();
        for (UUID id : new ArrayList<>(sales.keySet())) {
            endSale(id, true);
        }
    }

    // ------------------------------------------------------------------
    //  Riconoscere e creare gli stand
    // ------------------------------------------------------------------

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    private static int defaultModel(String type) {
        return switch (type) {
            case "sell" -> 6;
            case "doubleball" -> 2;
            case "ghostball" -> 3;
            case "explosionball" -> 4;
            default -> 1;
        };
    }

    /**
     * Modello "macchinetta" nel resource pack (feather, custom model data 7000+). Chiave NUOVA del config
     * (shops.<tipo>.modello-macchinetta) con default nel codice: il config.yml gia' sul server non va toccato.
     * Se il tipo non e' noto e la chiave manca, resta il vecchio modello.
     */
    private int machineModel(String type) {
        int fallback = switch (type) {
            case "ammo" -> 7000;
            case "doubleball" -> 7001;
            case "ghostball" -> 7002;
            case "explosionball" -> 7003;
            case "sell" -> 7010;
            default -> cfg().getInt("shops." + type + ".custom-model-data", defaultModel(type));
        };
        return cfg().getInt("shops." + type + ".modello-macchinetta", fallback);
    }

    private int legacyModel(String type) {
        return cfg().getInt("shops." + type + ".custom-model-data", defaultModel(type));
    }

    private boolean matches(ItemStack helmet, String type) {
        if (helmet == null) {
            return false;
        }
        Material material = Material.matchMaterial(cfg().getString("shops." + type + ".material", "FEATHER"));
        if (material == null || helmet.getType() != material) {
            return false;
        }
        ItemMeta meta = helmet.getItemMeta();
        if (meta == null || !meta.hasCustomModelData()) {
            return false;
        }
        // vale sia il modello nuovo sia quello vecchio: gli stand gia' piazzati continuano a funzionare
        int cmd = meta.getCustomModelData();
        return cmd == machineModel(type) || cmd == legacyModel(type);
    }

    /** "ammo", "sell" oppure null se lo stand non e' un negozio. */
    public String shopType(Entity entity) {
        if (!(entity instanceof ArmorStand stand) || stand.getEquipment() == null) {
            return null;
        }
        ItemStack helmet = stand.getEquipment().getHelmet();
        for (String type : types()) {
            if (matches(helmet, type)) {
                upgradeModel(stand, helmet, type);
                return type;
            }
        }
        return null;
    }

    /** Uno stand piazzato col vecchio modello passa da solo alla macchinetta (stesso negozio, nuova grafica). */
    private void upgradeModel(ArmorStand stand, ItemStack helmet, String type) {
        ItemMeta meta = helmet.getItemMeta();
        int wanted = machineModel(type);
        if (meta == null || !meta.hasCustomModelData() || meta.getCustomModelData() == wanted) {
            return;
        }
        meta.setCustomModelData(wanted);
        helmet.setItemMeta(meta);
        stand.getEquipment().setHelmet(helmet);
    }

    /** Il tipo di negozio (ammo, doubleball, ..., sell) che usa questo materiale + custom-model-data (modello vecchio o macchinetta); null se nessuno. */
    public String typeForModel(Material material, int cmd) {
        for (String type : types()) {
            Material m = Material.matchMaterial(cfg().getString("shops." + type + ".material", "FEATHER"));
            if (m == material && (cmd == machineModel(type) || cmd == legacyModel(type))) {
                return type;
            }
        }
        return null;
    }

    /** La piuma che il giocatore piazza per creare il negozio. */
    public ItemStack createShopItem(String type) {
        ItemStack item = helmetFor(type);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(plugin.text(cfg().getString("shops." + type + ".item.name", type)));
            List<Component> lore = new ArrayList<>();
            for (String line : cfg().getStringList("shops." + type + ".item.lore")) {
                lore.add(plugin.text(line));
            }
            meta.lore(lore);
            LoreWrap.fix(meta);   // lore a capo, tasti -> icone
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack helmetFor(String type) {
        Material material = Material.matchMaterial(cfg().getString("shops." + type + ".material", "FEATHER"));
        if (material == null || !material.isItem()) {
            material = Material.FEATHER;
        }
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setCustomModelData(machineModel(type));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Crea uno stand invisibile con la piuma giusta in testa. */
    public ArmorStand spawn(Location location, String type) {
        Material material = Material.matchMaterial(cfg().getString("shops." + type + ".material", "FEATHER"));
        if (material == null || !material.isItem()) {
            material = Material.FEATHER;
        }
        ItemStack helmet = new ItemStack(material);
        ItemMeta meta = helmet.getItemMeta();
        if (meta != null) {
            meta.setCustomModelData(machineModel(type));
            helmet.setItemMeta(meta);
        }
        final ItemStack finalHelmet = helmet;
        return location.getWorld().spawn(location, ArmorStand.class, stand -> {
            stand.setInvisible(true);
            stand.setGravity(false);
            stand.setBasePlate(false);
            stand.setArms(false);
            stand.setSilent(true);
            stand.setPersistent(true);
            stand.getEquipment().setHelmet(finalHelmet);
        });
    }

    // ------------------------------------------------------------------
    //  Protezione degli stand
    // ------------------------------------------------------------------

    /** Toglie lo stand e rida' la piuma al giocatore. */
    private void removeShop(Player p, Entity stand, String type) {
        if (!stand.isValid()) {
            return;
        }
        stand.remove();
        Holo h = holos.remove(p.getUniqueId());
        if (h != null) {
            h.display().remove();
        }
        ItemStack shopItem = createShopItem(type);
        java.util.List<ItemStack> parts = plugin.getGlobalSearch() == null ? java.util.List.of(shopItem)
                : plugin.getGlobalSearch().issue(shopItem, "macchinetta ritirata", p, p.getUniqueId());   // Global Search: un codice per macchinetta
        for (ItemStack part : parts) {
            Map<Integer, ItemStack> left = p.getInventory().addItem(part);
            for (ItemStack extra : left.values()) {
                p.getWorld().dropItem(p.getLocation(), extra);
            }
        }
        plugin.send(p, "shop-removed", "%shop%", type);
    }

    /** Colpire uno stand di negozio non fa niente (si toglie con shift + destro). */
    private boolean handleAttack(Player p, Entity stand) {
        if (shopType(stand) == null) {
            return false;
        }
        if (p.hasPermission("blockmania.shop.edit")) {
            plugin.send(p, "shop-remove-hint");
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        if (handleAttack(event.getPlayer(), event.getAttacked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (shopType(event.getEntity()) == null) {
            return;
        }
        if (event instanceof EntityDamageByEntityEvent byEntity && byEntity.getDamager() instanceof Player p) {
            handleAttack(p, event.getEntity());
        }
        event.setCancelled(true);
    }

    /** Piazzare la piuma del negozio crea lo stand. */
    @EventHandler
    public void onPlace(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getClickedBlock() == null) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null) {
            return;
        }
        String type = null;
        for (String t : types()) {
            if (matches(item, t)) {
                type = t;
            }
        }
        if (type == null) {
            return;
        }
        Player player = event.getPlayer();
        event.setCancelled(true);
        if (!player.hasPermission("blockmania.shop.edit")) {
            plugin.noPermission(player, "blockmania.shop.edit");
            return;
        }
        Location at = event.getClickedBlock().getRelative(event.getBlockFace()).getLocation().add(0.5, 0, 0.5);
        float yaw = Math.round((player.getLocation().getYaw() + 180f) / 45f) * 45f;
        at.setYaw(yaw);
        spawn(at, type);
        playPlaceSound(at, type);
        // 2.3.0: animazione del braccio come quando piazzi un blocco (l'evento e' annullato: il server non la manda da solo)
        player.swingMainHand();
        if (player.getGameMode() != GameMode.CREATIVE) {
            item.setAmount(item.getAmount() - 1);
        }
    }

    /**
     * Suono di "blocco piazzato" per OGNI macchinario (negozi palle e vendita). Config (facoltativo):
     * shop-place-sound.sound / .volume / .pitch (nome vuoto = silenzio). Senza la chiave suona block.stone.place.
     * NON sta dentro "shops:" perche' ogni sottosezione di shops e' un tipo di negozio.
     */
    private void playPlaceSound(Location at, String type) {
        if (at.getWorld() == null) {
            return;
        }
        String name = cfg().getString("shop-place-sound.sound", "block.stone.place");
        if (name == null || name.isBlank()) {
            return;
        }
        float volume = (float) cfg().getDouble("shop-place-sound.volume", 1.0);
        float pitch = (float) cfg().getDouble("shop-place-sound.pitch", 0.9);
        at.getWorld().playSound(at, name, org.bukkit.SoundCategory.BLOCKS, volume, pitch);
    }

    @EventHandler
    public void onManipulate(PlayerArmorStandManipulateEvent event) {
        if (shopType(event.getRightClicked()) != null) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------
    //  Click destro
    // ------------------------------------------------------------------

    @EventHandler
    public void onInteract(PlayerInteractAtEntityEvent event) {
        String type = shopType(event.getRightClicked());
        if (type == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        handleClick(event.getPlayer(), event.getRightClicked(), type);
    }

    /**
     * Click destro "largo": la scatola dell'armor stand e' stretta (0.5), la macchinetta e' larga 1 e alta ~2.
     * Se il mirino e' sul corpo della macchinetta ma fuori dalla scatola dello stand, il click vale lo stesso.
     */
    @EventHandler
    public void onWideClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !cfg().getBoolean("hologram.wide-click", true)
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack inHand = event.getItem();
        for (String t : types()) {
            if (matches(inHand, t)) {
                return;   // la piuma del negozio serve a piazzarlo
            }
        }
        ArmorStand stand = lookedShop(player, Math.min(4.5, cfg().getDouble("hologram.look-range", 6)),
                cfg().getDouble("hologram.look-width", 1.2));
        String type = stand == null ? null : shopType(stand);
        if (type == null) {
            return;
        }
        event.setCancelled(true);
        handleClick(player, stand, type);
    }

    private void handleClick(Player player, Entity stand, String type) {
        // shift + destro a mano vuota (solo con blockmania.shop.edit): toglie il negozio, ma solo se ripetuto sullo
        // stesso stand entro 5 secondi (conferma: eliminare non avviene mai con un solo click)
        if (player.isSneaking() && player.hasPermission("blockmania.shop.edit")
                && player.getInventory().getItemInMainHand().getType().isAir()) {
            long now = System.currentTimeMillis();
            PendingRemove pr = pendingRemove.get(player.getUniqueId());
            if (pr != null && pr.stand().equals(stand.getUniqueId()) && now <= pr.until()) {
                pendingRemove.remove(player.getUniqueId());
                removeShop(player, stand, type);
            } else {
                pendingRemove.put(player.getUniqueId(), new PendingRemove(stand.getUniqueId(), now + REMOVE_CONFIRM_MS));
                plugin.send(player, "shop-remove-confirm", "%shop%", type);
            }
            return;
        }
        if (!player.hasPermission("blockmania.use")) {
            plugin.noPermission(player, "blockmania.use");
            return;
        }
        if (type.equals("sell")) {
            startSale(player, stand);
        } else {
            buyAmmo(player, type);
        }
    }

    // ------------------------------------------------------------------
    //  Negozio palle
    // ------------------------------------------------------------------

    /** Il tipo di palla venduto da questo negozio (shops.<negozio>.ammo-type, se manca vale il nome del negozio). */
    private String ballOf(String shop) {
        String fallback = shop.equals("ammo") ? "standardball" : shop;
        return cfg().getString("shops." + shop + ".ammo-type", fallback).toLowerCase(Locale.ROOT);
    }

    /**
     * Prezzo del rifornimento: "price" e' il prezzo per riempire la capienza base (ammo.<tipo>.max).
     * Con la capienza potenziata si paga in proporzione alle palle che mancano.
     */
    private int priceFor(Player player, String shop, String ballType, int missing) {
        int price = cfg().getInt("shops." + shop + ".price", 10);
        int base = Math.max(1, plugin.getAmmo().getAmmoBaseMax(ballType));
        // il prezzo sale a ogni miniera sbloccata (resta alto anche se si torna indietro)
        double growth = cfg().getDouble("shops." + shop + ".mine-growth",
                shop.equals("ammo") ? 1.0 : cfg().getDouble("shops.mine-price-growth", 1.35));
        double factor = Math.pow(Math.max(1.0, growth), Math.max(0, plugin.getAmmo().getMaxMine(player) - 1));
        double total = price * (double) missing / base * factor;
        return (int) Math.max(1, Math.min(2_000_000_000d, Math.ceil(total)));
    }

    private void buyAmmo(Player player, String shop) {
        AmmoManager ammo = plugin.getAmmo();
        String type = ballOf(shop);
        if (!ammo.exists(type)) {
            return;
        }
        String currency = cfg().getString("shops." + shop + ".currency", "coin");

        int current = ammo.getAmmo(player, type);
        int max = ammo.getAmmoMax(player, type);
        if (current >= max) {
            plugin.sendDefault(player, "shop-deny-full", "Non puoi comprare palle: le hai già al massimo (%ammo%).", "%ammo%", current + "/" + max);
            return;
        }
        int price = priceFor(player, shop, type, max - current);
        int balance = ammo.getBalance(player, currency);
        if (balance < price) {
            plugin.sendDefault(player, "shop-deny-funds", "Non puoi comprare: ti mancano %missing% %currency% (costa %price%, ne hai %balance%).",
                    "%missing%", String.valueOf(price - balance),
                    "%price%", String.valueOf(price),
                    "%currency%", plugin.tiny(currency),
                    "%balance%", String.valueOf(balance));
            plugin.playConfiguredSound(player.getLocation(), "shops." + shop + ".sounds.error");
            return;
        }
        ammo.setBalance(player, currency, balance - price);
        if (currency.equalsIgnoreCase("coin") && plugin.getRewards() != null) {
            plugin.getRewards().onSpend(player, price);
        }
        ammo.setAmmo(player, type, max);
        plugin.getMovements().record(player.getUniqueId(), MovementLog.Type.SHOP,
                "Ha comprato " + (max - current) + " " + type + " (" + price + " " + currency + ")");
        plugin.send(player, "ammo-bought",
                "%amount%", String.valueOf(max - current),
                "%price%", String.valueOf(price),
                "%currency%", plugin.tiny(currency));
        plugin.playConfiguredSound(player.getLocation(), "shops." + shop + ".sounds.buy");
    }

    // ------------------------------------------------------------------
    //  Vendita delle blockshell
    // ------------------------------------------------------------------

    /** True mentre il giocatore sta vendendo le shell. */
    public boolean isSelling(Player player) {
        return sales.containsKey(player.getUniqueId());
    }

    /** Durante la vendita non si puo' aprire nessuna GUI. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryOpen(org.bukkit.event.inventory.InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && sales.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
            plugin.sendDefault(player, "sale-deny-gui", "Non puoi aprire menu mentre vendi: aspetta la fine della vendita oppure muoviti per annullarla.");
        }
    }

    private void startSale(Player player, Entity stand) {
        if (sales.containsKey(player.getUniqueId())) {
            plugin.send(player, "sell-busy");
            return;
        }
        AmmoManager ammo = plugin.getAmmo();
        Map<Integer, Integer> shells = ammo.getShellsInt(player);
        Sale sale = new Sale();
        for (Map.Entry<Integer, Integer> e : shells.entrySet()) {
            if (e.getValue() <= 0) {
                continue;
            }
            sale.groups.put(e.getKey(), e.getValue());
            for (int i = 0; i < e.getValue(); i++) {
                sale.queue.add(e.getKey()); // dal livello piu basso, come removeShells
            }
            sale.total += e.getValue();
            sale.expected += e.getValue() * ammo.shellValue(e.getKey());
        }
        if (sale.total <= 0) {
            plugin.send(player, "sell-no-shells");
            return;
        }
        sale.where = stand.getLocation();
        sale.startPos = player.getLocation().clone();

        BossBar.Color color = BossBar.Color.GREEN;
        BossBar.Overlay overlay = BossBar.Overlay.PROGRESS;
        try {
            color = BossBar.Color.valueOf(cfg().getString("shops.sell.bossbar.color", "GREEN").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            // colore non valido: resta verde
        }
        try {
            overlay = BossBar.Overlay.valueOf(cfg().getString("shops.sell.bossbar.style", "PROGRESS").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            // stile non valido: resta PROGRESS
        }
        sale.bar = BossBar.bossBar(saleText(sale), 0f, color, overlay);
        plugin.getBars().set(player, "sale", sale.bar, 80, sale.total > 0
                && cfg().getBoolean("shops.sell.bossbar.progress-bar", true));
        plugin.send(player, "sell-hold-still");
        sales.put(player.getUniqueId(), sale);

        double seconds = Math.max(0.05, cfg().getDouble("shops.sell.seconds-per-shell", 0.2));
        long period = Math.max(1, Math.round(seconds * 20));
        UUID id = player.getUniqueId();
        sale.task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> tickSale(id), period, period);
    }

    private Component saleText(Sale sale) {
        return saleText(sale.groups, sale.total, sale.done);
    }

    /** Anteprima staff (/bm bgtest vendita ...): la stessa bossbar della vendita con livelli e quantita' dati, senza vendere niente. */
    public Component previewSale(Map<Integer, Integer> groups, int done) {
        int total = 0;
        for (int n : groups.values()) {
            total += n;
        }
        return saleText(groups, total, done);
    }

    private Component saleText(Map<Integer, Integer> groups, int total, int done) {
        AmmoManager ammo = plugin.getAmmo();
        // "x220 [blocco] = 100 [coin]": l'icona e' la texture del blocco di quel livello (livelli 1..21); oltre, resta il testo "lv"
        String format = cfg().getString("shops.sell.bossbar.group-format",
                "&fx%count% &7lv%level% &e%coins% coin");
        String iconFormat = cfg().getString("shops.sell.bossbar.group-format-blocco",
                "&fx%count% %block_icon% &7= &e%coins% {icon:coin}");
        List<String> segments = new ArrayList<>();
        String title = cfg().getString("shops.sell.bossbar.title", "");
        if (title != null && !title.isBlank()) {
            segments.add(title
                    .replace("%done%", String.valueOf(done))
                    .replace("%shells%", String.valueOf(total)));
        }
        // un riquadro per ogni livello. %coins% = quanto vale UNA shell di quel livello
        for (Map.Entry<Integer, Integer> e : groups.entrySet()) {
            int each = ammo.shellValue(e.getKey());
            int lv = e.getKey();
            boolean hasIcon = lv >= 1 && lv <= Background.BLOCK_ICONS
                    && cfg().getBoolean("shops.sell.bossbar.block-icon", true);
            segments.add((hasIcon ? iconFormat.replace("%block_icon%", "{icon:blocco_" + lv + "}") : format)
                    .replace("%count%", String.valueOf(e.getValue()))
                    .replace("%level%", String.valueOf(lv))
                    .replace("%coins%", String.valueOf(each))
                    .replace("%group_total%", String.valueOf(each * e.getValue())));
        }
        double progress = cfg().getBoolean("shops.sell.bossbar.progress-bar", true) && total > 0
                ? (double) done / total : -1;
        return plugin.bossSegmentsBar(segments, progress, null, null,
                cfg().getInt("shops.sell.bossbar.bar-width", 182));
    }

    /** True se il giocatore si e' mosso dal punto in cui ha iniziato la vendita (guardarsi intorno si puo'). */
    private boolean moved(Player player, Sale sale) {
        Location now = player.getLocation();
        if (!now.getWorld().equals(sale.startPos.getWorld())) {
            return true;
        }
        double tolerance = Math.max(0.01, cfg().getDouble("shops.sell.move-tolerance", 0.15));
        return now.distanceSquared(sale.startPos) > tolerance * tolerance;
    }

    private void tickSale(UUID id) {
        Sale sale = sales.get(id);
        Player player = plugin.getServer().getPlayer(id);
        if (sale == null) {
            return;
        }
        if (player == null || !player.isOnline() || moved(player, sale)) {
            endSale(id, true); // ti sei mosso: non si vende niente e non si perde niente
            return;
        }

        Integer level = sale.queue.poll();
        if (level == null) {
            finishSale(id, player, sale);
            return;
        }
        sale.coins += plugin.getAmmo().shellValue(level);
        sale.done++;
        sale.bar.progress(Math.min(1f, (float) sale.done / sale.total));
        sale.bar.name(saleText(sale));
        plugin.playConfiguredSound(player.getLocation(), "shops.sell.sounds.tick");

        if (sale.queue.isEmpty()) {
            finishSale(id, player, sale);
        }
    }

    /** Fine vendita: solo adesso le shell vengono tolte e i coin dati (dal livello piu' basso). */
    private void finishSale(UUID id, Player player, Sale sale) {
        AmmoManager ammo = plugin.getAmmo();
        int left = sale.total;
        int coins = 0;
        int taken = 0;
        for (Map.Entry<Integer, Integer> e : ammo.getShellsInt(player).entrySet()) {
            if (left <= 0) {
                break;
            }
            int take = Math.min(left, e.getValue());
            coins += take * ammo.shellValue(e.getKey());
            taken += take;
            left -= take;
        }
        if (taken > 0) {
            ammo.removeShells(player, taken);
            ammo.setCoin(player, ammo.getCoin(player) + coins);
        }
        sale.done = taken;
        sale.coins = coins;
        endSale(id, false);
    }

    /** Chiude la vendita. cancelled = interrotta prima della fine. */
    private void endSale(UUID id, boolean cancelled) {
        Sale sale = sales.remove(id);
        if (sale == null) {
            return;
        }
        if (sale.task != null) {
            sale.task.cancel();
        }
        Player player = plugin.getServer().getPlayer(id);
        if (player != null) {
            plugin.getBars().remove(player, "sale");
            if (cancelled) {
                plugin.send(player, "sell-moved");
            } else {
                plugin.send(player, "sell-done",
                        "%shells%", String.valueOf(sale.done),
                        "%coins%", String.valueOf(sale.coins));
                plugin.playConfiguredSound(player.getLocation(), "shops.sell.sounds.done");
            }
        }
    }

    // ------------------------------------------------------------------
    //  Ologramma: compare solo a chi guarda lo stand
    // ------------------------------------------------------------------

    /** Altezza del modello della macchinetta (blocchi): la scritta spunta sopra e la mira usa questa altezza. */
    double machineHeight(String type) {
        double def = "sell".equals(type) ? 1.6 : 2.05;
        return cfg().getDouble("shops." + type + ".altezza-macchinetta", def);
    }

    /** Lo stand che il giocatore guarda: il mirino deve stare sul corpo della macchinetta (scatola larga/alta quanto il modello). */
    private ArmorStand lookedShop(Player player, double range, double width) {
        Location eye = player.getEyeLocation();
        org.bukkit.util.Vector dir = eye.getDirection();
        ArmorStand best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : player.getNearbyEntities(range + 1, range + 1, range + 1)) {
            if (!(e instanceof ArmorStand stand)) {
                continue;
            }
            String type = shopType(stand);
            if (type == null) {
                continue;
            }
            Location l = stand.getLocation();
            double h = machineHeight(type);
            org.bukkit.util.BoundingBox box = new org.bukkit.util.BoundingBox(l.getX() - width / 2, l.getY(), l.getZ() - width / 2,
                    l.getX() + width / 2, l.getY() + h, l.getZ() + width / 2);
            RayTraceResult hit = box.rayTrace(eye.toVector(), dir, range);
            if (hit == null) {
                continue;
            }
            double d = hit.getHitPosition().distance(eye.toVector());
            if (d >= bestDist) {
                continue;
            }
            RayTraceResult wall = player.getWorld().rayTraceBlocks(eye, dir, d, FluidCollisionMode.NEVER, true);
            if (wall != null) {
                continue;   // un blocco sta in mezzo
            }
            best = stand;
            bestDist = d;
        }
        return best;
    }

    private void updateHolograms() {
        double range = cfg().getDouble("hologram.look-range", 6);
        double width = cfg().getDouble("hologram.look-width", 1.2);
        double gap = cfg().getDouble("hologram.above-machine", 0.15);

        for (Player player : plugin.getServer().getOnlinePlayers()) {
            ArmorStand target = null;
            String type = null;
            if (player.hasPermission("blockmania.use")) {
                target = lookedShop(player, range, width);
                if (target != null) {
                    type = shopType(target);
                }
            }

            Holo current = holos.get(player.getUniqueId());
            if (target == null || type == null) {
                if (current != null) {
                    current.display().remove();
                    holos.remove(player.getUniqueId());
                }
                continue;
            }

            if (current != null && (!current.stand().equals(target.getUniqueId()) || !current.display().isValid())) {
                current.display().remove();
                holos.remove(player.getUniqueId());
                current = null;
            }
            Component text = hologramText(player, type);
            if (current == null) {
                // il testo parte dal punto e va verso l'alto: sta sopra la cima della macchinetta
                Location at = target.getLocation().add(0, machineHeight(type) + gap, 0);
                TextDisplay display = at.getWorld().spawn(at, TextDisplay.class, d -> {
                    d.setVisibleByDefault(false);
                    d.setPersistent(false);
                    d.setBillboard(Display.Billboard.CENTER);
                });
                display.text(text);
                player.showEntity(plugin, display);
                holos.put(player.getUniqueId(), new Holo(display, target.getUniqueId()));
            } else {
                current.display().text(text);
            }
        }
    }

    /**
     * I negozi si usano col click DESTRO (PlayerInteractAtEntityEvent): "clicca per ..." diventerebbe l'icona del
     * sinistro. Qui "clicca/click/clic per" diventa "click destro per" (vale anche per i config gia' salvati).
     */
    static String rightClick(String line) {
        return line == null ? null : line.replaceAll("(?i)(?<![\\p{L}])(clicca|click|clic)(\\s+)(per\\b)", "$1 destro $3");
    }

    private Component hologramText(Player player, String type) {
        AmmoManager ammo = plugin.getAmmo();
        List<String> lines = cfg().getStringList("shops." + type + ".hologram");
        String currency = cfg().getString("shops." + type + ".currency", "coin");
        String ammoType = ballOf(type);
        int missing = Math.max(0, ammo.getAmmoMax(player, ammoType) - ammo.getAmmo(player, ammoType));

        int expected = 0;
        for (Map.Entry<Integer, Integer> e : ammo.getShellsInt(player).entrySet()) {
            expected += e.getValue() * ammo.shellValue(e.getKey());
        }
        List<Component> parts = new ArrayList<>();
        for (String line : lines) {
            // righe di istruzione ("clicca per acquistare...") -> icone dei tasti (LORE: righe normali del testo)
            parts.add(plugin.text(KeyIcons.iconize(rightClick(line)),
                    "%price%", String.valueOf(priceFor(player, type, ammoType, missing == 0
                            ? ammo.getAmmoMax(player, ammoType) : missing)),
                    "%ball%", plugin.tiny(ammoType),
                    "%currency%", plugin.tiny(currency),
                    "%balance%", String.valueOf(ammo.getBalance(player, currency)),
                    "%ammo%", String.valueOf(ammo.getAmmo(player, ammoType)),
                    "%ammo_max%", String.valueOf(ammo.getAmmoMax(player, ammoType)),
                    "%shells%", String.valueOf(ammo.getShell(player)),
                    "%coins%", String.valueOf(expected)));
        }
        return Component.join(JoinConfiguration.newlines(), parts);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        pendingRemove.remove(id);
        Holo h = holos.remove(id);
        if (h != null) {
            h.display().remove();
        }
        endSale(id, true);
    }
}
