package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Integrazione OPZIONALE con BetterModel (3.x): quando un giocatore ha il lanciapalle in mano gli si applica il
 * modello "limb" del giocatore (braccia con la sua skin + arma) con le animazioni idle / mira / sparo / ricarica /
 * equipaggia, e in mira si stringe il campo visivo (zoom).
 *
 * Tutto via reflection: nessuna dipendenza in compilazione (pom invariato) e, se BetterModel manca o la sua API
 * non corrisponde, {@link #create} ritorna null e il lanciapalle resta com'era (modello item normale 1/2).
 * Le classi/metodi usati sono quelli della documentazione ufficiale (kr.toxicity.model.api.BetterModel.limbOrNull,
 * BukkitAdapter.adapt, ModelRenderer.getOrCreate, tracker.animate / stopAnimation / hide / close).
 */
public final class BetterModelHook {

    private static final String[] BM_CLASSES = {"kr.toxicity.model.api.BetterModel"};
    private static final String[] ADAPTER_CLASSES = {"kr.toxicity.model.api.bukkit.platform.BukkitAdapter"};

    /** Stato di un giocatore con il lanciapalle in mano. */
    private static final class State {
        Object tracker;
        String current;       // animazione in corso (null = nessuna)
        int token;            // invalida i timer di animazioni sostituite
        boolean aiming;       // shift premuto
        boolean oneShotBusy;  // equip/ricarica in corso: la mira si applica alla fine
    }

    private final BlockMania plugin;
    private final Method limbOrNull;
    private final Method adapt;
    private final Map<UUID, State> states = new HashMap<>();
    /** Dopo un errore in creazione, non riprova prima di questo tick (niente spam nel log). */
    private final Map<UUID, Integer> retryAfter = new HashMap<>();
    private final NamespacedKey zoomKey;
    private BukkitTask task;
    private boolean warnedLimb;
    private boolean warnedAnim;

    private BetterModelHook(BlockMania plugin, Method limbOrNull, Method adapt) {
        this.plugin = plugin;
        this.limbOrNull = limbOrNull;
        this.adapt = adapt;
        this.zoomKey = new NamespacedKey(plugin, "aim_zoom");
    }

    /** Ritorna l'hook se BetterModel e' presente e abilitato (config bettermodel.enabled), altrimenti null. */
    public static BetterModelHook create(BlockMania plugin) {
        if (!plugin.getConfig().getBoolean("bettermodel.enabled", true)) {
            return null;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("BetterModel")) {
            return null;
        }
        try {
            Class<?> bm = null;
            for (String n : BM_CLASSES) {
                try {
                    bm = Class.forName(n, true, Bukkit.getPluginManager().getPlugin("BetterModel").getClass().getClassLoader());
                    break;
                } catch (ClassNotFoundException ignored) {
                    // prova la prossima
                }
            }
            Class<?> adapter = null;
            for (String n : ADAPTER_CLASSES) {
                try {
                    adapter = Class.forName(n, true, Bukkit.getPluginManager().getPlugin("BetterModel").getClass().getClassLoader());
                    break;
                } catch (ClassNotFoundException ignored) {
                    // prova la prossima
                }
            }
            if (bm == null || adapter == null) {
                plugin.getLogger().warning("BetterModel presente ma l'API non e' quella attesa (classi kr.toxicity.model.api.*): "
                        + "il lanciapalle resta senza animazioni in prima persona.");
                return null;
            }
            Method limb = bm.getMethod("limbOrNull", String.class);
            Method best = null;
            for (Method m : adapter.getMethods()) {
                if (!m.getName().equals("adapt") || !Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != 1) {
                    continue;
                }
                Class<?> p = m.getParameterTypes()[0];
                if (!p.isAssignableFrom(Player.class)) {
                    continue;
                }
                if (best == null || best.getParameterTypes()[0].isAssignableFrom(p)) {
                    best = m; // il parametro piu' specifico (Player batte Entity)
                }
            }
            if (best == null) {
                plugin.getLogger().warning("BetterModel: BukkitAdapter.adapt(Player) non trovato: integrazione disattivata.");
                return null;
            }
            plugin.getLogger().info("BetterModel trovato: lanciapalle con braccia/animazioni attivo (limb '"
                    + plugin.getConfig().getString("bettermodel.limb", "lanciapalle") + "').");
            return new BetterModelHook(plugin, limb, best);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "BetterModel: integrazione disattivata (" + t + ")");
            return null;
        }
    }

    public void start() {
        // pulizia di eventuali zoom rimasti nei dati del giocatore (crash/spegnimento durante la mira)
        for (Player p : Bukkit.getOnlinePlayers()) {
            setZoom(p, false);
        }
        int period = Math.max(1, plugin.getConfig().getInt("bettermodel.sync-ticks", 5));
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::syncAll, 20L, period);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (UUID id : new java.util.ArrayList<>(states.keySet())) {
            Player p = Bukkit.getPlayer(id);
            remove(id, p);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            setZoom(p, false);
        }
    }

    // ------------------------------------------------------------------ eventi chiamati dal LauncherListener

    /** Un tick dopo: ricontrolla chi ha il lanciapalle in mano (cambio slot, join, drop). */
    public void refresh(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                sync(player);
            }
        });
    }

    public void remove(Player player) {
        remove(player.getUniqueId(), player);
        retryAfter.remove(player.getUniqueId());
    }

    /** shift premuto/rilasciato (il valore e' quello NUOVO: PlayerToggleSneakEvent arriva prima del cambio). */
    public void onSneak(Player player, boolean sneaking) {
        State s = states.get(player.getUniqueId());
        if (s == null) {
            setZoom(player, false);
            return;
        }
        if (s.aiming == sneaking) {
            return;
        }
        s.aiming = sneaking;
        setZoom(player, sneaking);
        if (!s.oneShotBusy) {
            transition(player, s);
        }
    }

    public void onFire(Player player) {
        State s = states.get(player.getUniqueId());
        if (s == null) {
            return;
        }
        s.oneShotBusy = true;
        playOnce(player, s, s.aiming ? "fire_aim" : "fire", ticks("fire", 6));
    }

    /** Cambio tipo di palla (tasto Q): e' la nostra "ricarica". */
    public void onReload(Player player) {
        State s = states.get(player.getUniqueId());
        if (s == null) {
            return;
        }
        s.oneShotBusy = true;
        playOnce(player, s, "reload", ticks("reload", 22));
    }

    // ------------------------------------------------------------------ sincronizzazione

    private void syncAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            sync(p);
        }
        // stati di giocatori scomparsi
        Iterator<UUID> it = states.keySet().iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            if (Bukkit.getPlayer(id) == null) {
                State s = states.get(id);
                it.remove();
                closeTracker(s);
            }
        }
    }

    private void sync(Player p) {
        boolean holding = !p.isDead() && p.getGameMode() != GameMode.SPECTATOR
                && p.hasPermission("blockmania.use")
                && plugin.getLauncher(p.getInventory().getItemInMainHand()) != null;
        State s = states.get(p.getUniqueId());
        if (!holding) {
            if (s != null) {
                remove(p.getUniqueId(), p);
            } else {
                setZoom(p, false);
            }
            return;
        }
        if (s == null) {
            Integer after = retryAfter.get(p.getUniqueId());
            if (after != null && Bukkit.getCurrentTick() < after) {
                return;
            }
            s = open(p);
            if (s == null) {
                retryAfter.put(p.getUniqueId(), Bukkit.getCurrentTick() + 100);
                return;
            }
            states.put(p.getUniqueId(), s);
            s.aiming = p.isSneaking();
            s.oneShotBusy = true;
            playOnce(p, s, "equip", ticks("equip", 9));
        }
        // rete di sicurezza: se un evento shift e' stato perso, riallinea la mira allo stato reale
        if (s.aiming != p.isSneaking() && !s.oneShotBusy) {
            s.aiming = p.isSneaking();
            transition(p, s);
        }
        setZoom(p, s.aiming);
    }

    private void remove(UUID id, Player p) {
        State s = states.remove(id);
        closeTracker(s);
        if (p != null) {
            setZoom(p, false);
        }
    }

    // ------------------------------------------------------------------ animazioni

    private void transition(Player player, State s) {
        // aim / aim_out durano pochi tick, poi parte il loop di base
        playOnce(player, s, s.aiming ? "aim" : "aim_out", ticks(s.aiming ? "aim" : "aim-out", 4));
    }

    private void applyBase(Player player, State s) {
        s.oneShotBusy = false;
        play(player, s, s.aiming ? "aim_loop" : "idle", false);
    }

    /** Animazione singola: alla fine, se serve, rientra nella posa di mira o in idle. */
    private void playOnce(Player player, State s, String name, int duration) {
        play(player, s, name, true);
        final int token = s.token;
        final UUID id = player.getUniqueId();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            State cur = states.get(id);
            Player p = Bukkit.getPlayer(id);
            if (cur != s || cur.token != token || p == null) {
                return; // nel frattempo e' partita un'altra animazione
            }
            if (s.aiming && (name.equals("reload") || name.equals("equip"))) {
                // reload/equip finiscono in posa idle: se si sta ancora mirando si rientra nella mira
                s.oneShotBusy = false;
                playOnce(p, s, "aim", ticks("aim", 4));
                return;
            }
            applyBase(p, s);
        }, Math.max(1, duration));
    }

    private void play(Player player, State s, String name, boolean once) {
        if (s.tracker == null) {
            return;
        }
        try {
            if (s.current != null) {
                invokeStop(s.tracker, s.current);
            }
            s.token++;
            s.current = name;
            Object r = invokeAnimate(s.tracker, name, once);
            if (Boolean.FALSE.equals(r) && !warnedAnim) {
                warnedAnim = true;
                plugin.getLogger().warning("BetterModel: animazione '" + name + "' non trovata nel modello '"
                        + limbName() + "': rigenera il .bbmodel con tools/genera_lanciapalle_bettermodel.py e fai /bettermodel reload.");
            }
        } catch (Throwable t) {
            fail(player, s, t);
        }
    }

    private void fail(Player player, State s, Throwable t) {
        plugin.getLogger().log(Level.WARNING, "BetterModel: errore con le animazioni del lanciapalle per " + player.getName()
                + " (" + root(t) + "). Riprovo fra qualche secondo; se continua controlla /bettermodel reload.");
        states.remove(player.getUniqueId());
        closeTracker(s);
        setZoom(player, false);
        retryAfter.put(player.getUniqueId(), Bukkit.getCurrentTick() + 200);
    }

    // ------------------------------------------------------------------ BetterModel via reflection

    private String limbName() {
        return plugin.getConfig().getString("bettermodel.limb", "lanciapalle");
    }

    private int ticks(String key, int def) {
        return plugin.getConfig().getInt("bettermodel.ticks." + key, def);
    }

    private State open(Player p) {
        try {
            Object renderer = limbOrNull.invoke(null, limbName());
            if (renderer == null) {
                if (!warnedLimb) {
                    warnedLimb = true;
                    plugin.getLogger().warning("BetterModel: limb '" + limbName() + "' non trovato. Metti "
                            + limbName() + ".bbmodel in plugins/BetterModel/players/ e fai /bettermodel reload.");
                }
                return null;
            }
            Object adapted = adapt.invoke(null, p);
            Object tracker = createTracker(renderer, adapted);
            if (tracker == null) {
                plugin.getLogger().warning("BetterModel: impossibile creare il modello '" + limbName() + "' sul giocatore "
                        + p.getName() + " (metodo getOrCreate/create non compatibile).");
                return null;
            }
            State s = new State();
            s.tracker = tracker;
            if (!plugin.getConfig().getBoolean("bettermodel.owner-visible", true)) {
                try {
                    Method hide = find(tracker.getClass(), "hide", 1, adapted.getClass());
                    if (hide != null) {
                        hide.invoke(tracker, adapted);
                    }
                } catch (Throwable ignored) {
                    // facoltativo
                }
            }
            return s;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "BetterModel: creazione del modello fallita per " + p.getName() + " (" + root(t) + ")");
            return null;
        }
    }

    private Object createTracker(Object renderer, Object adapted) throws Exception {
        for (String name : new String[]{"getOrCreate", "create"}) {
            for (Method m : renderer.getClass().getMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != 1 || !m.getParameterTypes()[0].isInstance(adapted)) {
                    continue;
                }
                m.trySetAccessible();
                return m.invoke(renderer, adapted);
            }
        }
        return null;
    }

    private Object invokeAnimate(Object tracker, String name, boolean once) throws Exception {
        if (once) {
            for (Method m : tracker.getClass().getMethods()) {
                if (m.getName().equals("animate") && m.getParameterCount() == 2 && m.getParameterTypes()[0] == String.class) {
                    Object mod = staticField(m.getParameterTypes()[1], "DEFAULT_WITH_PLAY_ONCE");
                    if (mod != null) {
                        m.trySetAccessible();
                        return m.invoke(tracker, name, mod);
                    }
                }
            }
        }
        // anelli (idle, aim_loop): animate(String) e' in loop; per le animazioni singole se manca il modificatore
        // vale il tipo scritto nel .bbmodel (loop = once)
        Method m = find(tracker.getClass(), "animate", 1, String.class);
        if (m == null) {
            throw new NoSuchMethodException("animate(String)");
        }
        return m.invoke(tracker, name);
    }

    private void invokeStop(Object tracker, String name) throws Exception {
        Method m = find(tracker.getClass(), "stopAnimation", 1, String.class);
        if (m != null) {
            m.invoke(tracker, name);
        }
    }

    private void closeTracker(State s) {
        if (s == null || s.tracker == null) {
            return;
        }
        try {
            Method m = find(s.tracker.getClass(), "close", 0);
            if (m != null) {
                m.invoke(s.tracker);
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.FINE, "BetterModel: close() fallito", t);
        }
        s.tracker = null;
    }

    private static Method find(Class<?> c, String name, int argc, Class<?>... types) {
        for (Method m : c.getMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != argc) {
                continue;
            }
            boolean ok = true;
            for (int i = 0; i < types.length && i < argc; i++) {
                if (!m.getParameterTypes()[i].isAssignableFrom(types[i])) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                m.trySetAccessible();
                return m;
            }
        }
        return null;
    }

    private static Object staticField(Class<?> c, String name) {
        try {
            Field f = c.getField(name);
            return Modifier.isStatic(f.getModifiers()) ? f.get(null) : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static Throwable rootCause(Throwable t) {
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t;
    }

    private static String root(Throwable t) {
        return rootCause(t).toString();
    }

    // ------------------------------------------------------------------ zoom (FOV)

    /**
     * Zoom in mira: il client calcola il campo visivo dalla velocita' di movimento (attributo movement_speed),
     * quindi un modificatore negativo "stringe" il FOV. Effetto collaterale voluto: mirando si cammina piano.
     * Valore config bettermodel.zoom.amount (0 = niente, 0.6 = zoom ~1.4x, 0.9 = ~1.8x e quasi fermo).
     */
    private void setZoom(Player p, boolean on) {
        AttributeInstance inst = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (inst == null) {
            return;
        }
        AttributeModifier existing = null;
        for (AttributeModifier m : inst.getModifiers()) {
            if (zoomKey.equals(m.getKey())) {
                existing = m;
                break;
            }
        }
        double amount = Math.max(0.0, Math.min(0.9, plugin.getConfig().getDouble("bettermodel.zoom.amount", 0.6)));
        boolean want = on && amount > 0 && plugin.getConfig().getBoolean("bettermodel.zoom.enabled", true);
        if (existing != null && (!want || Math.abs(existing.getAmount() + amount) > 1.0e-9)) {
            inst.removeModifier(existing);
            existing = null;
        }
        if (want && existing == null) {
            inst.addModifier(new AttributeModifier(zoomKey, -amount, AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                    EquipmentSlotGroup.ANY));
        }
    }
}
