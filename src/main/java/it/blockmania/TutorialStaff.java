package it.blockmania;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Tutorial dello STAFF (/tutorial staff). Testi, capitoli e azioni stanno in plugins/BlockMania/tutorial-staff.yml
 * (si modifica senza ricompilare; si rilegge a ogni avvio del tutorial). Denny parla in azzurro, Andrew in rosso
 * (sottotitolo in actionbar + riga in chat). Passi con azione: il plugin guarda aperture e click nelle GUI.
 * Niente hook nelle GUI: la GUI si riconosce dalla classe del suo InventoryHolder, la voce dal nome dell'item.
 */
public final class TutorialStaff implements Listener {

    /** Modello dell'item "cursore" che lampeggia sulla voce da cliccare. Segnaposto: vuoto = si usa solo il bagliore. */
    private static final String CURSOR_MODEL = "";   // es. "blockmania:tutorial_cursor" quando il modello esiste nel pack

    private static final long BLINK_TICKS = 10L;
    private static final long IDLE_OFF_MS = 5 * 60_000L;

    private enum State { TALK, WAIT, CONFIRM }

    private record Line(String who, String text, String action, String highlight) {
    }

    private record Chapter(String id, boolean confirm, String fixed, List<String> ranks, Map<Integer, List<Line>> levels) {
    }

    /** Azione richiesta: type open|click, gui = classe della GUI, item = parte del nome della voce, alt = GUI che, aprendosi, vale lo stesso. */
    private record Action(String type, String gui, String item, String alt) {
    }

    private static final class Run {
        final Player player;
        List<Chapter> chapters;
        int chapter;
        int level = 1;
        int line;
        State state = State.TALK;
        long nextAt;
        long lastActivity = System.currentTimeMillis();
        Action action;
        String highlightGui = "";
        String highlightItem = "";
        int nudges;
        long nudgeAt;
        boolean angry;
        BukkitTask task;
        int tick;
        // lampeggio
        Inventory blinkInv;
        final Map<Integer, ItemStack> originals = new HashMap<>();
        boolean lit;

        Run(Player player) {
            this.player = player;
        }
    }

    private final BlockMania plugin;
    private final NamespacedKey seenKey;
    private final Map<UUID, Run> runs = new HashMap<>();
    private YamlConfiguration yml;

    public TutorialStaff(BlockMania plugin) {
        this.plugin = plugin;
        this.seenKey = new NamespacedKey(plugin, "tutorial_staff_seen");
    }

    // ------------------------------------------------------------------
    //  Comando
    // ------------------------------------------------------------------

    public boolean isStaff(Player p) {
        Tickets t = plugin.getTickets();
        return t != null && t.staffAccess(p);
    }

    public boolean active(Player p) {
        return runs.containsKey(p.getUniqueId());
    }

    /** /tutorial staff [stop]. */
    public void handle(org.bukkit.command.CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Il tutorial si vede solo in gioco: da console non puoi avviarlo.");
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("stop")) {
            stop(p, false);
            return;
        }
        if (!isStaff(p)) {
            GuiMsg.send(plugin, p, "&cQuesto tutorial è solo per lo staff: il tuo account non ha un ruolo staff, quindi non puoi aprirlo. Chiedi a un admin.");
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
            return;
        }
        start(p);
    }

    public void start(Player p) {
        stop(p, false);
        if (!loadYaml()) {
            GuiMsg.send(plugin, p, "&cNon riesco a leggere il file del tutorial staff (tutorial-staff.yml): avvisa un admin.");
            return;
        }
        List<Chapter> all = parseChapters();
        if (all.isEmpty()) {
            GuiMsg.send(plugin, p, "&cIl tutorial staff è vuoto: nel file tutorial-staff.yml non c'è nessun capitolo. Avvisa un admin.");
            return;
        }
        Run r = new Run(p);
        r.chapters = order(all, p);
        r.nextAt = System.currentTimeMillis() + 600;
        p.getPersistentDataContainer().set(seenKey, PersistentDataType.BYTE, (byte) 1);
        runs.put(p.getUniqueId(), r);
        r.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(r), 5L, 5L);
    }

    public void stop(Player p, boolean silent) {
        Run r = runs.remove(p.getUniqueId());
        if (r == null) {
            return;
        }
        if (r.task != null) {
            r.task.cancel();
        }
        unblink(r);
        if (!silent && p.isOnline()) {
            p.sendActionBar(Component.empty());
        }
    }

    public void stopAll() {
        for (Run r : new ArrayList<>(runs.values())) {
            stop(r.player, true);
        }
    }

    // ------------------------------------------------------------------
    //  Lettura del file
    // ------------------------------------------------------------------

    private boolean loadYaml() {
        File f = new File(plugin.getDataFolder(), "tutorial-staff.yml");
        if (!f.exists()) {
            plugin.saveResource("tutorial-staff.yml", false);
        }
        try {
            yml = YamlConfiguration.loadConfiguration(f);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private List<Chapter> parseChapters() {
        List<Chapter> out = new ArrayList<>();
        for (Map<?, ?> m : yml.getMapList("capitoli")) {
            Map<Integer, List<Line>> levels = new HashMap<>();
            for (int lv = 1; lv <= 3; lv++) {
                List<Line> ls = new ArrayList<>();
                if (m.get("l" + lv) instanceof List<?> raw) {
                    for (Object o : raw) {
                        Line l = parseLine(o);
                        if (l != null) {
                            ls.add(l);
                        }
                    }
                }
                levels.put(lv, ls);
            }
            List<String> ranks = new ArrayList<>();
            if (m.get("gradi") instanceof List<?> g) {
                for (Object o : g) {
                    ranks.add(String.valueOf(o).replace('-', '_').toLowerCase(Locale.ROOT));
                }
            }
            out.add(new Chapter(String.valueOf(m.get("id")), !Boolean.FALSE.equals(m.get("conferma")),
                    m.get("fisso") == null ? "" : String.valueOf(m.get("fisso")), ranks, levels));
        }
        return out;
    }

    /** Riga: "D: testo" / "A: testo" oppure {t: "D: testo", azione: "click:Gui:voce>AltGui", evidenzia: "Gui:voce"}. */
    private Line parseLine(Object o) {
        String t;
        String act = "";
        String hl = "";
        if (o instanceof Map<?, ?> m) {
            t = String.valueOf(m.get("t"));
            act = m.get("azione") == null ? "" : String.valueOf(m.get("azione"));
            hl = m.get("evidenzia") == null ? "" : String.valueOf(m.get("evidenzia"));
        } else {
            t = String.valueOf(o);
        }
        if (t.length() < 3) {
            return null;
        }
        String who = t.substring(0, 1).equalsIgnoreCase("A") ? "andrew" : "denny";
        return new Line(who, t.substring(2).trim(), act, hl);
    }

    /** Prima i capitoli del grado dello staffer, poi gli altri; inizio e fine restano ai due estremi. */
    private List<Chapter> order(List<Chapter> all, Player p) {
        String role = plugin.getStaffRoles() == null ? null : plugin.getStaffRoles().roleOf(p.getUniqueId());
        String mine = role == null ? "" : role.replace('-', '_').toLowerCase(Locale.ROOT);
        List<Chapter> first = new ArrayList<>();
        List<Chapter> mid = new ArrayList<>();
        List<Chapter> rest = new ArrayList<>();
        List<Chapter> last = new ArrayList<>();
        for (Chapter c : all) {
            if (c.fixed().equals("inizio")) {
                first.add(c);
            } else if (c.fixed().equals("fine")) {
                last.add(c);
            } else if (c.ranks().contains(mine)) {
                mid.add(c);
            } else {
                rest.add(c);
            }
        }
        List<Chapter> out = new ArrayList<>(first);
        out.addAll(mid);
        out.addAll(rest);
        out.addAll(last);
        return out;
    }

    private Action parseAction(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String alt = "";
        int gt = s.indexOf('>');
        if (gt >= 0) {
            alt = s.substring(gt + 1).trim();
            s = s.substring(0, gt);
        }
        String[] a = s.split(":", 3);
        String type = a[0].trim().toLowerCase(Locale.ROOT);
        String gui = a.length > 1 ? a[1].trim() : "";
        String item = a.length > 2 ? a[2].trim().toLowerCase(Locale.ROOT) : "";
        return new Action(type, gui, item, alt);
    }

    // ------------------------------------------------------------------
    //  Ciclo
    // ------------------------------------------------------------------

    private List<Line> lines(Run r) {
        return r.chapters.get(r.chapter).levels().get(r.level);
    }

    private void tick(Run r) {
        Player p = r.player;
        if (!p.isOnline()) {
            stop(p, true);
            return;
        }
        r.tick++;
        long now = System.currentTimeMillis();
        if (r.state == State.TALK) {
            if (now >= r.nextAt) {
                nextLine(r, now);
            }
        } else if (r.state == State.WAIT) {
            if (now - r.lastActivity >= IDLE_OFF_MS) {
                say(r, "denny", text("spento-denny", "Ok, ci rivediamo. Quando vuoi: /tutorial staff."));
                say(r, "andrew", text("spento-andrew", "Finalmente."));
                stop(p, true);
                return;
            }
            checkAlreadyDone(r);
            if (r.state == State.WAIT) {
                if (r.tick % (int) (BLINK_TICKS / 5) == 0) {
                    blink(r);
                }
                if (now >= r.nudgeAt) {
                    nudge(r, now);
                }
            }
        }
    }

    private void nextLine(Run r, long now) {
        List<Line> ls = lines(r);
        if (r.line >= ls.size()) {
            endChapter(r);
            return;
        }
        Line l = ls.get(r.line++);
        say(r, l.who(), l.text());
        Action a = r.level == 1 ? parseAction(l.action()) : null;
        if (a != null) {
            r.action = a;
            r.state = State.WAIT;
            String hl = l.highlight().isEmpty() && a.type().equals("click") ? a.gui() + ":" + a.item() : l.highlight();
            int c = hl.indexOf(':');
            r.highlightGui = c < 0 ? "" : hl.substring(0, c).trim();
            r.highlightItem = c < 0 ? "" : hl.substring(c + 1).trim().toLowerCase(Locale.ROOT);
            r.nudges = 0;
            r.angry = false;
            r.lastActivity = now;
            r.nudgeAt = now + nudgeDelay();
            return;
        }
        r.nextAt = now + Math.max(1800L, 900L + l.text().length() * plugin.getConfig().getLong("tutorial-staff.ms-per-char", 55L));
    }

    private long nudgeDelay() {
        return 1000L * ThreadLocalRandom.current().nextInt(5, 11);
    }

    private void nudge(Run r, long now) {
        if (r.nudges < 3) {
            List<String> l = yml.getStringList("solleciti");
            int i = r.nudges++;
            String raw = i < l.size() ? l.get(i) : (i % 2 == 0 ? "D: Ehi, tutto a posto? Prova a cliccare dove lampeggia." : "A: Ci sei? Clicca lì.");
            Line ln = parseLine(raw);
            if (ln != null) {
                say(r, ln.who(), ln.text());
            }
            r.nudgeAt = now + nudgeDelay();
        } else if (!r.angry) {
            r.angry = true;
            say(r, "andrew", text("arrabbiato", "Basta, mi arrabbio. Si clicca lì, non è difficile!"));
            say(r, "denny", text("calmo", "Andrew, calmo! Prenditi il tempo che ti serve, io resto qui."));
            r.nudgeAt = now + 30_000L;
        } else {
            r.nudgeAt = now + 30_000L;
        }
    }

    private String text(String key, String def) {
        String s = yml.getString(key, def);
        return s.length() > 2 && s.charAt(1) == ':' ? s.substring(2).trim() : s;
    }

    private void say(Run r, String who, String text) {
        String prefix = who.equals("andrew") ? "&cAndrew&7: " : "&bDenny&7: ";
        r.player.sendMessage(plugin.text(prefix + text));
        r.player.sendActionBar(plugin.withBackground(prefix + text));
    }

    private void endChapter(Run r) {
        Chapter c = r.chapters.get(r.chapter);
        if (!c.confirm() || r.level >= 3) {
            advanceChapter(r);
            return;
        }
        r.state = State.CONFIRM;
        r.action = null;
        Player p = r.player;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (runs.get(p.getUniqueId()) != r) {
                return;
            }
            plugin.getProfileUi().confirmOver(p, "Hai capito? Si ho capito avanti oppure No rispiega.", null, () -> {
                if (runs.get(p.getUniqueId()) == r) {
                    advanceChapter(r);
                }
            }, () -> {
                if (runs.get(p.getUniqueId()) == r) {
                    r.level++;
                    r.line = 0;
                    r.state = State.TALK;
                    r.nextAt = System.currentTimeMillis() + 500;
                }
            }, null, "si avanti", "rispiega");
        });
    }

    private void advanceChapter(Run r) {
        r.chapter++;
        r.level = 1;
        r.line = 0;
        r.action = null;
        unblink(r);
        if (r.chapter >= r.chapters.size()) {
            stop(r.player, true);
            return;
        }
        r.state = State.TALK;
        r.nextAt = System.currentTimeMillis() + 800;
    }

    private void complete(Run r) {
        if (r.state != State.WAIT) {
            return;
        }
        unblink(r);
        r.action = null;
        r.state = State.TALK;
        r.nextAt = System.currentTimeMillis() + 1200;
        GuiSound.click(plugin, r.player);
    }

    // ------------------------------------------------------------------
    //  Rilevare le azioni
    // ------------------------------------------------------------------

    private static String guiName(Inventory inv) {
        if (inv == null) {
            return "";
        }
        InventoryHolder h = inv.getHolder();
        if (h == null) {
            return "";
        }
        Class<?> c = h.getClass();
        Class<?> e = c.getEnclosingClass();
        return (e != null ? e : c).getSimpleName();
    }

    private static String plain(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return "";
        }
        Component n = it.getItemMeta().displayName();
        return n == null ? "" : PlainTextComponentSerializer.plainText().serialize(n).toLowerCase(Locale.ROOT);
    }

    private void checkAlreadyDone(Run r) {
        Action a = r.action;
        if (a != null && a.type().equals("open")) {
            String g = guiName(r.player.getOpenInventory().getTopInventory());
            if (g.equals(a.gui())) {
                complete(r);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onOpen(InventoryOpenEvent event) {
        Run r = runs.get(event.getPlayer().getUniqueId());
        if (r == null) {
            return;
        }
        r.lastActivity = System.currentTimeMillis();
        Action a = r.action;
        if (r.state != State.WAIT || a == null) {
            return;
        }
        String g = guiName(event.getInventory());
        if ((a.type().equals("open") && g.equals(a.gui())) || (!a.alt().isEmpty() && g.equals(a.alt()))) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> complete(r), 10L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(InventoryClickEvent event) {
        Run r = runs.get(event.getWhoClicked().getUniqueId());
        if (r == null) {
            return;
        }
        r.lastActivity = System.currentTimeMillis();
        Action a = r.action;
        if (r.state != State.WAIT || a == null || !a.type().equals("click")) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (event.getClickedInventory() != top || !guiName(top).equals(a.gui())) {
            return;
        }
        ItemStack it = r.originals.containsKey(event.getRawSlot()) && r.blinkInv == top
                ? r.originals.get(event.getRawSlot()) : event.getCurrentItem();
        if (a.item().isEmpty() || plain(it).contains(a.item())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> complete(r), 10L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stop(event.getPlayer(), true);
    }

    /** Chi entra la prima volta come staffer vede il tutorial da solo (tutorial-staff.auto-start). */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (!plugin.getConfig().getBoolean("tutorial-staff.auto-start", true)) {
            return;
        }
        long delay = plugin.getConfig().getLong("tutorial-staff.auto-start-delay", 200L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && isStaff(p) && !runs.containsKey(p.getUniqueId())
                    && !p.getPersistentDataContainer().has(seenKey, PersistentDataType.BYTE)) {
                start(p);
            }
        }, delay);
    }

    // ------------------------------------------------------------------
    //  Lampeggio della voce da cliccare: alterna item normale e item col bagliore (e il modello cursore, se c'e')
    // ------------------------------------------------------------------

    private void blink(Run r) {
        if (r.highlightGui.isEmpty() || r.highlightItem.isEmpty()) {
            return;
        }
        Inventory top = r.player.getOpenInventory().getTopInventory();
        if (!guiName(top).equals(r.highlightGui)) {
            unblink(r);
            return;
        }
        if (r.blinkInv != top) {
            unblink(r);
            r.blinkInv = top;
            for (int i = 0; i < top.getSize(); i++) {
                ItemStack it = top.getItem(i);
                if (it != null && plain(it).contains(r.highlightItem)) {
                    r.originals.put(i, it.clone());
                }
            }
        }
        r.lit = !r.lit;
        for (Map.Entry<Integer, ItemStack> e : r.originals.entrySet()) {
            top.setItem(e.getKey(), r.lit ? lit(e.getValue()) : e.getValue().clone());
        }
    }

    private ItemStack lit(ItemStack base) {
        ItemStack it = base.clone();
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.setEnchantmentGlintOverride(true);
            if (!CURSOR_MODEL.isEmpty()) {
                NamespacedKey k = NamespacedKey.fromString(CURSOR_MODEL);
                if (k != null) {
                    m.setItemModel(k);
                }
            }
            it.setItemMeta(m);
        }
        return it;
    }

    private void unblink(Run r) {
        Inventory top = r.player.getOpenInventory().getTopInventory();
        if (r.blinkInv != null && r.blinkInv == top) {
            for (Map.Entry<Integer, ItemStack> e : r.originals.entrySet()) {
                top.setItem(e.getKey(), e.getValue().clone());
            }
        }
        r.originals.clear();
        r.blinkInv = null;
        r.lit = false;
    }
}
