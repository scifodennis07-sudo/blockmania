package it.blockmania;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.inventory.meta.components.UseCooldownComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lanciapalle in prima persona con braccia (resource pack: items/stick.json, tools/genera_lanciapalle_fpv.py).
 * Solo item model + custom_model_data: niente plugin esterni. Il modello nuovo si vede SOLO in prima persona
 * (GUI, terza persona e altri giocatori vedono sempre l'originale 1/2).
 *
 * cmd = 5000 + posa*100 + codice. Animazioni: reload/equip = cooldown (use_cooldown con gruppo unico + range_dispatch
 * minecraft:cooldown nel pack); sparo e mira = un cmd per frame, cambiati dal plugin (non bloccano il tasto destro).
 * Con config lanciapalle-fpv.enabled: false e senza posa personale non cambia nulla: resta il modello originale.
 */
public final class LauncherFpv implements Listener {

    static final int CMD_BASE = 5000;
    static final int C_IDLE = 0, C_AIM = 1, C_FIRE_CD = 2, C_AIMFIRE_CD = 3, C_RELOAD = 4, C_EQUIP = 5;
    static final int C_FIRE = 10, C_AIMFIRE = 20, C_AIMIN = 30, C_AIMOUT = 40;
    static final int N_POSES = 9;
    /** Posa 9 = le due mani (cmd 5900 base, 5901 mira, 5910-15 rinculo, 5920-25 mira+rinculo): senza transizioni, ricarica ed equipaggia. */
    static final int POSE_MANI = 9;
    static final String[] POSE_NAMES = {
            "Centrata, dritta", "Classica, leggermente a destra", "Obliqua come nel video", "Bassa e lontana",
            "Alta e vicina (arma grande)", "Grande e molto obliqua", "Inclinata (roll)", "Piccola e discreta",
            "Mani (due mani, base/mira, rinculo)"};

    private static final class Anim {
        int slot;
        int start;
        int total;          // durata in tick
        int frames;
        int tpf;            // tick per frame
        int baseCode;
        boolean cooldown;   // true = guidata dal cooldown del client
        int curCode;
        int lastFrame = -1;
    }

    private final BlockMania plugin;
    private final NamespacedKey groupKey;
    private final NamespacedKey poseKey;
    private final NamespacedKey skinKey;
    private final NamespacedKey zoomKey;
    private final NamespacedKey zoomSneakKey;
    private final NamespacedKey fireZoomKey;
    private final NamespacedKey fireZoomSneakKey;
    private final Map<UUID, Anim> anims = new HashMap<>();
    private final Map<UUID, Boolean> aim = new HashMap<>();
    private final Set<UUID> zoomed = new HashSet<>();
    private final Map<UUID, BukkitTask> fireZoomTasks = new HashMap<>();
    private final LauncherSkin skin;
    private BukkitTask task;

    public LauncherFpv(BlockMania plugin) {
        this.plugin = plugin;
        String[] g = plugin.getConfig().getString("lanciapalle-fpv.cooldown-group", "blockmania:lanciapalle_fpv").split(":", 2);
        this.groupKey = new NamespacedKey(g[0], g.length > 1 ? g[1] : "lanciapalle_fpv");
        this.poseKey = new NamespacedKey(plugin, "fpv_pose");
        this.skinKey = new NamespacedKey(plugin, "fpv_skin_reale");
        this.zoomKey = new NamespacedKey(plugin, "fpv_zoom");
        this.zoomSneakKey = new NamespacedKey(plugin, "fpv_zoom_sneak");
        this.fireZoomKey = new NamespacedKey(plugin, "fpv_zoom_fire");
        this.fireZoomSneakKey = new NamespacedKey(plugin, "fpv_zoom_fire_sneak");
        this.skin = new LauncherSkin(plugin);
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        for (Player p : Bukkit.getOnlinePlayers()) {
            clearZoom(p); // pulizia di eventuali zoom rimasti (reload del plugin)
        }
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            clearZoom(p);
            p.setCooldown(groupKey, 0);
        }
        for (BukkitTask t : fireZoomTasks.values()) {
            t.cancel();
        }
        fireZoomTasks.clear();
        anims.clear();
        aim.clear();
        zoomed.clear();
    }

    // ---------------------------------------------------------------- posa

    /** 0 = nuovo modello spento per questo giocatore (resta l'originale), 1..9 = posa (9 = mani). */
    public int poseOf(Player p) {
        // Mani: chiave NUOVA (lanciapalle-mani.enabled, default true) perche' un config.yml gia' esistente sul server
        // conserva lanciapalle-fpv.enabled: false e le pose personali dei test passati: qui hanno la precedenza le due mani.
        if (plugin.getConfig().getBoolean("lanciapalle-mani.enabled", true)) {
            return POSE_MANI;
        }
        Integer personal = p.getPersistentDataContainer().get(poseKey, PersistentDataType.INTEGER);
        if (personal != null) {
            return Math.max(0, Math.min(N_POSES, personal));
        }
        var c = plugin.getConfig();
        if (!c.getBoolean("lanciapalle-fpv.enabled", true)) {
            return 0;
        }
        return Math.max(1, Math.min(N_POSES, c.getInt("lanciapalle-fpv.pose", POSE_MANI)));
    }

    private boolean isAiming(Player p) {
        Boolean b = aim.get(p.getUniqueId());
        return b != null ? b : p.isSneaking();
    }

    private int idleCode(Player p) {
        return isAiming(p) ? C_AIM : C_IDLE;
    }

    // ---------------------------------------------------------------- applicare il modello all'oggetto

    /** Mette cmd e use_cooldown (gruppo unico) al lanciapalle nello slot. Cambia l'oggetto solo se serve. */
    private void apply(Player p, int slot, int code) {
        int pose = poseOf(p);
        if (pose <= 0) {
            return;
        }
        ItemStack item = p.getInventory().getItem(slot);
        LauncherItem li = plugin.getLauncher(item);
        if (li == null) {
            return;
        }
        int target = CMD_BASE + pose * 100 + code;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        boolean changed = false;
        if (!meta.hasCustomModelData() || meta.getCustomModelData() != target) {
            meta.setCustomModelData(target);
            changed = true;
        }
        // colori delle braccia (tint manica/mano dalla skin): accanto ai float, senza toccarli
        List<Color> cols = skin.colorsFor(p);
        CustomModelDataComponent cmdc = meta.getCustomModelDataComponent();
        if (!cols.equals(cmdc.getColors())) {
            cmdc.setColors(cols);
            meta.setCustomModelDataComponent(cmdc);
            changed = true;
        }
        // mani con la skin REALE: flag 0 = "usa il braccio-skin" (il pack sceglie il composite), stringa "slim" = braccia 3px,
        // e il componente profile con la skin del giocatore (letta ogni volta: se cambia skin cambia il profilo).
        // Se qualcosa non va (profilo non costruibile) flag false = il pack usa le mani tinte di sempre.
        ResolvableProfile rp = pose == POSE_MANI && realSkin(p) ? skin.realProfile(p) : null;
        List<Boolean> flags = List.of(rp != null);
        List<String> strs = rp != null && skin.isSlim(p) ? List.of("slim") : List.of();
        if (!flags.equals(cmdc.getFlags()) || !strs.equals(cmdc.getStrings())) {
            cmdc.setFlags(flags);
            cmdc.setStrings(strs);
            meta.setCustomModelDataComponent(cmdc);
            changed = true;
        }
        UseCooldownComponent uc = meta.getUseCooldown();
        if (!groupKey.equals(uc.getCooldownGroup())) {
            uc.setCooldownGroup(groupKey);
            uc.setCooldownSeconds(1.0f);
            meta.setUseCooldown(uc);
            changed = true;
        }
        if (changed) {
            item.setItemMeta(meta);
        }
        if (rp != null) {
            if (!LauncherSkin.sameProfile(item.getData(DataComponentTypes.PROFILE), rp)) {
                item.setData(DataComponentTypes.PROFILE, rp);
            }
        } else if (item.hasData(DataComponentTypes.PROFILE)) {
            item.unsetData(DataComponentTypes.PROFILE);
        }
    }

    /** Mani con la skin reale: config lanciapalle-mani.skin-reale (default true), salvo scelta personale (/bm lanciapalle skin on|off|auto). */
    private boolean realSkin(Player p) {
        Integer v = p.getPersistentDataContainer().get(skinKey, PersistentDataType.INTEGER);
        if (v != null) {
            return v == 1;
        }
        return plugin.getConfig().getBoolean("lanciapalle-mani.skin-reale", true);
    }

    /** Posa spenta: se il lanciapalle ha ancora un cmd del nuovo modello, torna all'originale (1 / 2 in mira). */
    private void restoreOriginal(Player p, int slot) {
        ItemStack item = p.getInventory().getItem(slot);
        LauncherItem li = plugin.getLauncher(item);
        if (li == null) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasCustomModelData() || meta.getCustomModelData() < CMD_BASE) {
            return;
        }
        plugin.applyModel(item, li, isAiming(p) && slot == p.getInventory().getHeldItemSlot());
        if (item.hasData(DataComponentTypes.PROFILE)) {
            item.unsetData(DataComponentTypes.PROFILE);
        }
        ItemMeta again = item.getItemMeta();
        if (again != null && again.hasUseCooldown()) {
            again.setUseCooldown(null);
            item.setItemMeta(again);
        }
    }

    private boolean holdsLauncher(Player p) {
        return plugin.getLauncher(p.getInventory().getItemInMainHand()) != null;
    }

    /** Rimette il modello giusto (animazione in corso o riposo) al lanciapalle in mano: dopo che l'oggetto viene rifatto. */
    public void resync(Player p) {
        int slot = p.getInventory().getHeldItemSlot();
        if (poseOf(p) <= 0) {
            restoreOriginal(p, slot);
            return;
        }
        Anim a = anims.get(p.getUniqueId());
        apply(p, slot, a != null ? a.curCode : idleCode(p));
    }

    // ---------------------------------------------------------------- animazioni

    private void start(Player p, int slot, int baseCode, int frames, int tpf, boolean cooldown) {
        if (poseOf(p) <= 0 || plugin.getLauncher(p.getInventory().getItem(slot)) == null) {
            return;
        }
        UUID id = p.getUniqueId();
        Anim old = anims.get(id);
        if (old != null && old.cooldown && !cooldown) {
            p.setCooldown(groupKey, 0); // un'animazione a frame sostituisce quella del cooldown
        }
        Anim a = new Anim();
        a.slot = slot;
        a.start = Bukkit.getCurrentTick();
        a.frames = frames;
        a.tpf = Math.max(1, tpf);
        a.total = frames * a.tpf;
        a.baseCode = baseCode;
        a.cooldown = cooldown;
        a.curCode = baseCode;
        anims.put(id, a);
        apply(p, slot, baseCode);
        if (cooldown) {
            p.setCooldown(groupKey, a.total);
        }
    }

    private void tick() {
        int now = Bukkit.getCurrentTick();
        Iterator<Map.Entry<UUID, Anim>> it = anims.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Anim> e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            Anim a = e.getValue();
            if (p == null || !p.isOnline()) {
                it.remove();
                continue;
            }
            int elapsed = now - a.start;
            if (elapsed >= a.total) {
                it.remove();
                apply(p, a.slot, idleCode(p));   // fine: torna alla posa di riposo (se uguale non cambia nulla)
                continue;
            }
            if (!a.cooldown) {
                int frame = Math.min(a.frames - 1, elapsed / a.tpf);
                if (frame != a.lastFrame) {
                    a.lastFrame = frame;
                    a.curCode = a.baseCode + frame;
                    apply(p, a.slot, a.curCode);
                }
            }
        }
        if (now % 4 == 0) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                sweep(p);
            }
        }
    }

    /** Controllo periodico: modello coerente + zoom spento se non serve piu'. */
    private void sweep(Player p) {
        UUID id = p.getUniqueId();
        aim.remove(id);   // da qui vale di nuovo lo stato reale di shift
        if (!zoomed.contains(id) && !p.isSneaking() && !holdsLauncher(p) && !anims.containsKey(id)) {
            return;
        }
        if (holdsLauncher(p)) {
            int slot = p.getInventory().getHeldItemSlot();
            if (poseOf(p) <= 0) {
                restoreOriginal(p, slot);
            } else if (!anims.containsKey(id)) {
                apply(p, slot, idleCode(p));
            }
        }
        updateZoom(p, p.isSneaking());
    }

    private int ticksPerFrame(String key) {
        return Math.max(1, plugin.getConfig().getInt("lanciapalle-fpv.ticks-per-frame." + key, 1));
    }

    /** Sparo. Ritorna per quanti tick il client blocca il tasto destro (0 se non c'e' blocco). */
    public int onFire(Player p) {
        UUID id = p.getUniqueId();
        Anim cur = anims.get(id);
        if (cur != null && cur.cooldown) {
            return 0; // ricarica/equipaggia in corso: non si interrompe
        }
        int slot = p.getInventory().getHeldItemSlot();
        boolean ads = isAiming(p);
        if (poseOf(p) > 0) {
            fireEffects(p, ads);
        }
        boolean mani = poseOf(p) == POSE_MANI;
        if (!mani && "cooldown".equalsIgnoreCase(plugin.getConfig().getString("lanciapalle-fpv.fire-driver", "cmd"))) {
            start(p, slot, ads ? C_AIMFIRE_CD : C_FIRE_CD, 6, ticksPerFrame("fire"), true);
            Anim a = anims.get(id);
            return a != null ? a.total : 0;
        }
        start(p, slot, ads ? C_AIMFIRE : C_FIRE, 6, mani ? 1 : ticksPerFrame("fire"), false); // mani: 6 tick fissi (come i modelli)
        return 0;
    }

    /** Cambio palla (tasto Q): animazione di ricarica. */
    public void onReload(Player p) {
        if (poseOf(p) == POSE_MANI) {
            return; // le mani non hanno animazione di ricarica
        }
        start(p, p.getInventory().getHeldItemSlot(), C_RELOAD, 20, ticksPerFrame("reload"), true);
    }

    /** Shift premuto / rilasciato: transizione di mira + zoom. */
    public void onSneak(Player p, boolean sneaking) {
        aim.put(p.getUniqueId(), sneaking);
        Anim cur = anims.get(p.getUniqueId());
        if (holdsLauncher(p) && poseOf(p) == POSE_MANI) {
            // mani: cambio secco base <-> mira (5900 <-> 5901); se il rinculo e' in corso passa al frame equivalente
            int slot = p.getInventory().getHeldItemSlot();
            if (cur != null && !cur.cooldown && cur.baseCode >= C_FIRE && cur.baseCode < C_AIMIN) {
                int off = cur.curCode - cur.baseCode;
                cur.baseCode = sneaking ? C_AIMFIRE : C_FIRE;
                cur.curCode = cur.baseCode + off;
                apply(p, slot, cur.curCode);
            } else {
                apply(p, slot, idleCode(p));
            }
        } else if (holdsLauncher(p) && poseOf(p) > 0) {
            if (cur == null || !cur.cooldown) {
                start(p, p.getInventory().getHeldItemSlot(), sneaking ? C_AIMIN : C_AIMOUT, 4, ticksPerFrame("aim"), false);
            }
        }
        updateZoom(p, sneaking);
    }

    /** Cambio slot: animazione di equipaggiamento sul nuovo slot. */
    public void onHeld(Player p, int newSlot) {
        UUID id = p.getUniqueId();
        Anim old = anims.remove(id);
        if (old != null && old.cooldown) {
            p.setCooldown(groupKey, 0);
        }
        if (poseOf(p) > 0 && plugin.getLauncher(p.getInventory().getItem(newSlot)) != null) {
            if (poseOf(p) == POSE_MANI) {
                int slot = newSlot;
                plugin.getServer().getScheduler().runTask(plugin, () -> apply(p, slot, idleCode(p))); // dopo il cambio slot
            } else {
                start(p, newSlot, C_EQUIP, 8, ticksPerFrame("equip"), true);
            }
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> updateZoom(p, p.isSneaking()));
    }

    public void remove(Player p) {
        UUID id = p.getUniqueId();
        anims.remove(id);
        aim.remove(id);
        clearZoom(p);
    }

    // ---------------------------------------------------------------- effetti dello sparo (mini zoom, scossa camera)

    /** Mini zoom (3 tick, modificatore transitorio di movement_speed) e scossa camera opzionale (default spenta). */
    private void fireEffects(Player p, boolean ads) {
        var c = plugin.getConfig();
        if (c.getBoolean("lanciapalle-fpv.fire-zoom.enabled", true)) {
            double amount = Math.max(0.0, Math.min(0.3, c.getDouble(ads ? "lanciapalle-fpv.fire-zoom.aim" : "lanciapalle-fpv.fire-zoom.hip", ads ? 0.08 : 0.12)));
            int ticks = Math.max(1, Math.min(10, c.getInt("lanciapalle-fpv.fire-zoom.ticks", 3)));
            AttributeInstance speed = p.getAttribute(Attribute.MOVEMENT_SPEED);
            if (amount > 0 && speed != null) {
                removeFireZoom(p);
                speed.addTransientModifier(new AttributeModifier(fireZoomKey, -amount, AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                        EquipmentSlotGroup.ANY));
                AttributeInstance sn = p.getAttribute(Attribute.SNEAKING_SPEED);
                if (sn != null) {
                    sn.addTransientModifier(new AttributeModifier(fireZoomSneakKey, 1.0 / (1.0 - amount) - 1.0,
                            AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
                }
                fireZoomTasks.put(p.getUniqueId(), plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    fireZoomTasks.remove(p.getUniqueId());
                    removeFireZoom(p);
                }, ticks));
            }
        }
        if (c.getBoolean("lanciapalle-fpv.camera-kick.enabled", false)) {
            float deg = (float) Math.max(0.0, Math.min(2.0, c.getDouble("lanciapalle-fpv.camera-kick.degrees", 0.35)));
            if (deg > 0) {
                var loc = p.getLocation();
                float pitch = Math.max(-90f, loc.getPitch() - deg);
                float applied = loc.getPitch() - pitch;
                p.setRotation(loc.getYaw(), pitch);
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    if (p.isOnline()) {
                        p.setRotation(p.getLocation().getYaw(), Math.min(90f, p.getLocation().getPitch() + applied));
                    }
                }, 2L);
            }
        }
    }

    private void removeFireZoom(Player p) {
        BukkitTask t = fireZoomTasks.remove(p.getUniqueId());
        if (t != null) {
            t.cancel();
        }
        AttributeInstance speed = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(fireZoomKey) != null) {
            speed.removeModifier(fireZoomKey);
        }
        AttributeInstance sn = p.getAttribute(Attribute.SNEAKING_SPEED);
        if (sn != null && sn.getModifier(fireZoomSneakKey) != null) {
            sn.removeModifier(fireZoomSneakKey);
        }
    }

    // ---------------------------------------------------------------- zoom (modificatore transitorio di movement_speed)

    private void updateZoom(Player p, boolean aiming) {
        var c = plugin.getConfig();
        boolean want = aiming && c.getBoolean("lanciapalle-fpv.zoom.enabled", true) && poseOf(p) > 0 && holdsLauncher(p);
        double amount = Math.max(0.0, Math.min(0.85, c.getDouble("lanciapalle-fpv.zoom.amount", 0.5)));
        if (amount <= 0) {
            want = false;
        }
        AttributeInstance speed = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        AttributeModifier ex = speed.getModifier(zoomKey);
        if (!want) {
            if (ex != null) {
                speed.removeModifier(zoomKey);
            }
            AttributeInstance sn = p.getAttribute(Attribute.SNEAKING_SPEED);
            if (sn != null && sn.getModifier(zoomSneakKey) != null) {
                sn.removeModifier(zoomSneakKey);
            }
            zoomed.remove(p.getUniqueId());
            return;
        }
        if (ex != null && Math.abs(ex.getAmount() + amount) < 1.0e-9) {
            zoomed.add(p.getUniqueId());
            return;
        }
        if (ex != null) {
            speed.removeModifier(zoomKey);
        }
        // transitorio: non viene salvato nei dati del giocatore (un crash non lo lascia mai addosso)
        speed.addTransientModifier(new AttributeModifier(zoomKey, -amount, AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                EquipmentSlotGroup.ANY));
        AttributeInstance sn = p.getAttribute(Attribute.SNEAKING_SPEED);
        if (sn != null && sn.getModifier(zoomSneakKey) != null) {
            sn.removeModifier(zoomSneakKey);
        }
        if (sn != null && c.getBoolean("lanciapalle-fpv.zoom.keep-sneak-speed", true)) {
            // compensa il rallentamento: la camminata in mira resta quella normale di shift
            sn.addTransientModifier(new AttributeModifier(zoomSneakKey, 1.0 / (1.0 - amount) - 1.0,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        }
        zoomed.add(p.getUniqueId());
    }

    private void clearZoom(Player p) {
        removeFireZoom(p);
        AttributeInstance speed = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(zoomKey) != null) {
            speed.removeModifier(zoomKey);
        }
        AttributeInstance sn = p.getAttribute(Attribute.SNEAKING_SPEED);
        if (sn != null && sn.getModifier(zoomSneakKey) != null) {
            sn.removeModifier(zoomSneakKey);
        }
        zoomed.remove(p.getUniqueId());
    }

    // ---------------------------------------------------------------- eventi propri

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        clearZoom(p);
        skin.forget(p);
        skin.refresh(p);
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                resync(p);
            }
        });
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        remove(event.getEntity());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        clearZoom(event.getPlayer());
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        Player p = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> updateZoom(p, p.isSneaking()));
    }

    // ---------------------------------------------------------------- comando: /bm lanciapalle pose <n>

    /** args = tutto dopo "lanciapalle". */
    public void command(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.reload")) {
            plugin.noPermission(sender, "blockmania.reload");
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("colori")) {
            colori(sender, args);
            return;
        }
        if (args.length > 0 && (args[0].equalsIgnoreCase("skin") || args[0].equalsIgnoreCase("skintest"))) {
            skinCommand(sender, args);
            return;
        }
        if (args.length == 0 || !args[0].equalsIgnoreCase("pose")) {
            sender.sendMessage(plugin.text("&7uso: &f/bm lanciapalle pose <1-" + N_POSES + "|off|default> &7oppure &f/bm lanciapalle colori <manica hex> <mano hex>|auto &7oppure &f/bm lanciapalle skin <on|off|auto>"));
            return;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Questo comando si usa solo in gioco: da console non puoi provare le pose.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(plugin.text("&6pose del lanciapalle (in mano): &f/bm lanciapalle pose <numero>"));
            for (int i = 0; i < N_POSES; i++) {
                sender.sendMessage(plugin.text("&e" + (i + 1) + " &7" + POSE_NAMES[i]));
            }
            sender.sendMessage(plugin.text("&7ora: &f" + (poseOf(p) == 0 ? "originale" : String.valueOf(poseOf(p)))
                    + " &8| &7off = modello originale, default = come da config"));
            return;
        }
        String a = args[1].toLowerCase(java.util.Locale.ROOT);
        if (a.equals("default")) {
            p.getPersistentDataContainer().remove(poseKey);
        } else if (a.equals("off") || a.equals("0")) {
            p.getPersistentDataContainer().set(poseKey, PersistentDataType.INTEGER, 0);
        } else {
            int n;
            try {
                n = Integer.parseInt(a);
            } catch (NumberFormatException ex) {
                sender.sendMessage(plugin.text("&cIl numero non è valido: &f" + args[1]));
                return;
            }
            if (n < 1 || n > N_POSES) {
                sender.sendMessage(plugin.text("&cLa posa deve essere un numero da 1 a " + N_POSES));
                return;
            }
            p.getPersistentDataContainer().set(poseKey, PersistentDataType.INTEGER, n);
        }
        anims.remove(p.getUniqueId());
        p.setCooldown(groupKey, 0);
        int pose = poseOf(p);
        if (pose <= 0) {
            clearZoom(p);
            restoreOriginal(p, p.getInventory().getHeldItemSlot());
            sender.sendMessage(plugin.text("&7lanciapalle: &fmodello originale"));
            return;
        }
        if (holdsLauncher(p) && pose == POSE_MANI) {
            apply(p, p.getInventory().getHeldItemSlot(), idleCode(p));
        } else if (holdsLauncher(p)) {
            start(p, p.getInventory().getHeldItemSlot(), C_EQUIP, 8, ticksPerFrame("equip"), true);
        } else {
            sender.sendMessage(plugin.text("&7Prendi il lanciapalle in mano per vedere la posa."));
        }
        sender.sendMessage(plugin.text("&7posa &e" + pose + " &7(" + POSE_NAMES[pose - 1] + "). &8Per provare le animazioni spara, premi shift o cambia palla."));
    }

    /**
     * /bm lanciapalle skin <on|off|auto>: mani con la skin reale solo per te (auto = come da config lanciapalle-mani.skin-reale).
     * /bm lanciapalle skintest <n> [slim] | off: prova con una skin predefinita (uuid 0:n, senza rete) al posto della tua.
     */
    private void skinCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Questo comando si usa solo in gioco.");
            return;
        }
        String sub = args[0].toLowerCase(java.util.Locale.ROOT);
        String a = args.length > 1 ? args[1].toLowerCase(java.util.Locale.ROOT) : "";
        if (sub.equals("skintest")) {
            if (a.isEmpty() || a.equals("off")) {
                skin.setTestProfile(p, null, false);
            } else {
                int n;
                try {
                    n = Integer.parseInt(a);
                } catch (NumberFormatException ex) {
                    sender.sendMessage(plugin.text("&cuso: &f/bm lanciapalle skintest <numero>|off [slim]"));
                    return;
                }
                boolean slim = args.length > 2 && args[2].equalsIgnoreCase("slim");
                skin.setTestProfile(p, Bukkit.createProfile(new UUID(0L, n), "skintest" + n), slim);
            }
        } else if (a.equals("on")) {
            p.getPersistentDataContainer().set(skinKey, PersistentDataType.INTEGER, 1);
        } else if (a.equals("off")) {
            p.getPersistentDataContainer().set(skinKey, PersistentDataType.INTEGER, 0);
        } else if (a.equals("auto")) {
            p.getPersistentDataContainer().remove(skinKey);
        } else if (!a.isEmpty()) {
            sender.sendMessage(plugin.text("&cuso: &f/bm lanciapalle skin <on|off|auto>"));
            return;
        }
        resync(p);
        boolean real = realSkin(p);
        sender.sendMessage(plugin.text("&7mani con la skin reale: &f" + (real ? "si" : "no (mani tinte)")
                + (skin.hasTestProfile(p) ? " &8| &7skin di prova attiva" : "")
                + " &8| &7slim: &f" + skin.isSlim(p)));
    }

    /** /bm lanciapalle colori [<manica hex> <mano hex> | auto]: colori di prova delle braccia (poi torna a auto = skin). */
    private void colori(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Questo comando si usa solo in gioco.");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("auto")) {
            skin.setOverride(p, null, null);
            skin.forget(p);
            skin.refresh(p);
        } else if (args.length >= 3) {
            try {
                int a = Integer.parseInt(args[1].replace("#", ""), 16) & 0xFFFFFF;
                int b = Integer.parseInt(args[2].replace("#", ""), 16) & 0xFFFFFF;
                skin.setOverride(p, a, b);
            } catch (NumberFormatException ex) {
                sender.sendMessage(plugin.text("&cI colori non sono validi: scrivili come codici di 6 caratteri, per esempio &f/bm lanciapalle colori 556B2F E0B898"));
                return;
            }
        } else {
            sender.sendMessage(plugin.text("&7braccia: &f" + skin.describe(p) + " &8| &7/bm lanciapalle colori <manica hex> <mano hex>|auto"));
            return;
        }
        resync(p);
        sender.sendMessage(plugin.text("&7braccia: &f" + skin.describe(p)));
    }
}
