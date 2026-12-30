package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import com.destroystokyo.paper.profile.PlayerProfile;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Classifica in game: tabellone fatto di Display (sfondo dal resource pack + testi, teste, trofei) con zone cliccabili (Interaction).
 * Categorie: Punti, Blocchi, Coin spesi, Tempo online, Trofei. Periodi: Totale, Mensile, Settimanale.
 * I dati vengono dai contatori delle ricompense (blocchi spaccati, coin spesi, minuti di gioco).
 * Ogni settimana i primi 3 per punti ricevono un trofeo oro / argento / rame.
 */
public final class Leaderboard implements Listener {

    // ---- geometria della grafica (px della tavola 560x214, come nel resource pack)
    private static final int W = 560;
    private static final int H = 214;
    private static final int CX0 = 148;
    private static final int CX1 = 408;
    private static final int RY = 12;
    private static final int RH = 17;
    private static final int LX0 = 12;
    private static final int LX1 = 138;
    private static final int RX0 = 416;
    private static final int RX1 = 548;

    private static final String[] CATS = {"PUNTI", "BLOCCHI", "COIN SPESI", "TEMPO ONLINE", "TROFEI"};
    private static final String[] PERS = {"TOTALE", "MENSILE", "SETTIMANALE"};
    private static final ZoneId ZONE = ZoneId.of("Europe/Rome");
    private static final String TAG = "bm_lb";

    private record Row(UUID id, String name, long value, long g, long s, long b) {
    }

    private final class Board {
        String id;
        Location center;
        float width;
        float yaw;
        int cat;
        int per;
        int page;
        UUID viewer;
        long lastClick;
        final List<Entity> parts = new ArrayList<>();
        ItemDisplay bg;
        final List<Zone> zones = new ArrayList<>();
    }

    private record Zone(double px, double py, double w, double h, String action) {
    }

    private record Hit(Board board, Zone zone) {
    }

    private final BlockMania plugin;
    private final File file;
    private YamlConfiguration data;
    private final Map<String, Board> boards = new LinkedHashMap<>();
    private final Map<UUID, ItemDisplay> hovers = new HashMap<>();
    private final Map<UUID, String> hoverKey = new HashMap<>();
    private final Map<UUID, Long> lastUse = new HashMap<>();
    private BukkitTask hoverTask;
    private final Map<UUID, PlayerProfile> profiles = new java.util.concurrent.ConcurrentHashMap<>();
    private BukkitTask task;
    private long cacheAt;
    private final Map<String, List<Row>> cache = new HashMap<>();

    public Leaderboard(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "leaderboard.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    // ------------------------------------------------------------------ avvio / stop

    public void start() {
        Bukkit.getScheduler().runTaskLater(plugin, this::loadBoards, 40L);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 400L, 400L);
        hoverTask = Bukkit.getScheduler().runTaskTimer(plugin, this::hoverTick, 40L, 2L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
        }
        if (hoverTask != null) {
            hoverTask.cancel();
        }
        for (ItemDisplay h : hovers.values()) {
            h.remove();
        }
        hovers.clear();
        hoverKey.clear();
        for (Board b : boards.values()) {
            clear(b);
        }
        boards.clear();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Classifica: non riesco a salvare leaderboard.yml (" + e.getMessage() + ")");
        }
    }

    private void loadBoards() {
        ConfigurationSection sec = data.getConfigurationSection("boards");
        if (sec == null) {
            return;
        }
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            World w = s == null ? null : Bukkit.getWorld(s.getString("world", ""));
            if (w == null) {
                continue;
            }
            Board b = new Board();
            b.id = id;
            b.center = new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"));
            b.width = (float) s.getDouble("width", 4.0);
            b.yaw = (float) s.getDouble("yaw");
            removeOld(b);
            boards.put(id, b);
            draw(b);
        }
    }

    /** Toglie le entita' rimaste da prima (stesso tag) vicino al tabellone. */
    private void removeOld(Board b) {
        b.center.getChunk();
        double r = b.width + 4;
        for (Entity e : b.center.getWorld().getNearbyEntities(b.center, r, r, r)) {
            if (e.getScoreboardTags().contains(TAG + "_" + b.id)) {
                e.remove();
            }
        }
    }

    // ------------------------------------------------------------------ comando

    /** /bm leaderboard place [larghezza] | remove [id] | list. */
    public void command(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.admin")) {
            sender.sendMessage(plugin.color("&cNon hai il permesso."));
            return;
        }
        String sub = args.length > 1 ? args[1].toLowerCase(java.util.Locale.ROOT) : "";
        switch (sub) {
            case "place", "piazza" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Solo in gioco.");
                    return;
                }
                float width = 4f;
                if (args.length > 2) {
                    try {
                        width = Math.max(1.5f, Math.min(12f, Float.parseFloat(args[2])));
                    } catch (NumberFormatException e) {
                        p.sendMessage(plugin.color("&cLa larghezza deve essere un numero (da 1.5 a 12)."));
                        return;
                    }
                }
                place(p, width);
            }
            case "remove", "togli" -> {
                Board b = null;
                if (args.length > 2) {
                    b = boards.get(args[2]);
                } else if (sender instanceof Player p) {
                    double best = 1e9;
                    for (Board x : boards.values()) {
                        if (x.center.getWorld().equals(p.getWorld())) {
                            double dd = x.center.distance(p.getLocation());
                            if (dd < best && dd < 16) {
                                best = dd;
                                b = x;
                            }
                        }
                    }
                }
                if (b == null) {
                    sender.sendMessage(plugin.color("&cNessuna classifica vicino a te (entro 16 blocchi). Usa /bm leaderboard list."));
                    return;
                }
                clear(b);
                removeOld(b);
                boards.remove(b.id);
                data.set("boards." + b.id, null);
                save();
                sender.sendMessage(plugin.color("&aClassifica &f" + b.id + " &arimossa."));
            }
            case "list", "lista" -> {
                if (boards.isEmpty()) {
                    sender.sendMessage(plugin.color("&7Nessuna classifica piazzata."));
                }
                for (Board b : boards.values()) {
                    sender.sendMessage(plugin.color("&e" + b.id + " &7- " + b.center.getWorld().getName() + " "
                            + b.center.getBlockX() + " " + b.center.getBlockY() + " " + b.center.getBlockZ()));
                }
            }
            case "refresh" -> {
                cache.clear();
                for (Board b : boards.values()) {
                    draw(b);
                }
                sender.sendMessage(plugin.color("&aClassifica aggiornata."));
            }
            default -> sender.sendMessage(plugin.color(
                    "&e/bm leaderboard place [larghezza] &7- piazza la classifica sul blocco che guardi\n"
                            + "&e/bm leaderboard remove [id] &7- toglie quella vicina (o per id)\n"
                            + "&e/bm leaderboard list &7- elenco\n&e/bm leaderboard refresh &7- ridisegna"));
        }
    }

    private void place(Player p, float width) {
        Location loc;
        float yaw;
        RayTraceResult hit = p.rayTraceBlocks(6.0);
        float h = width * H / W;
        if (hit != null && hit.getHitBlock() != null && hit.getHitBlockFace() != null
                && hit.getHitBlockFace().getModY() == 0) {
            BlockFace f = hit.getHitBlockFace();
            loc = hit.getHitPosition().toLocation(p.getWorld());
            loc.add(f.getModX() * 0.03, 0, f.getModZ() * 0.03);
            loc.setY(Math.floor(hit.getHitBlock().getY()) + h / 2.0 + 0.0);
            yaw = (float) Math.toDegrees(Math.atan2(-f.getModX(), f.getModZ()));
        } else {
            // davanti a te, a 3 blocchi, girata verso di te (solo 4 direzioni)
            float py = p.getLocation().getYaw();
            float snapped = Math.round(py / 90f) * 90f;
            double rad = Math.toRadians(snapped);
            loc = p.getLocation().add(-Math.sin(rad) * 3, 0, Math.cos(rad) * 3);
            loc.setY(p.getLocation().getY() + h / 2.0);
            yaw = snapped + 180f;
        }
        yaw = Math.round(yaw / 90f) * 90f;
        int n = 1;
        while (boards.containsKey("lb" + n)) {
            n++;
        }
        Board b = new Board();
        b.id = "lb" + n;
        b.center = loc;
        b.width = width;
        b.yaw = yaw;
        boards.put(b.id, b);
        data.set("boards." + b.id + ".world", loc.getWorld().getName());
        data.set("boards." + b.id + ".x", loc.getX());
        data.set("boards." + b.id + ".y", loc.getY());
        data.set("boards." + b.id + ".z", loc.getZ());
        data.set("boards." + b.id + ".width", (double) width);
        data.set("boards." + b.id + ".yaw", (double) yaw);
        save();
        draw(b);
        p.sendMessage(plugin.color("&aClassifica piazzata (&f" + b.id + "&a). Per toglierla: &e/bm leaderboard remove"));
    }

    // ------------------------------------------------------------------ disegno

    private void clear(Board b) {
        for (Entity e : b.parts) {
            e.remove();
        }
        b.parts.clear();
        b.zones.clear();
        if (b.bg != null) {
            b.bg.remove();
            b.bg = null;
        }
    }

    private Vector3f local(Board b, double px, double py) {
        double u = b.width / (double) W;
        return new Vector3f((float) ((px - W / 2.0) * u), (float) ((H / 2.0 - py) * u), 0f);
    }

    private Location at(Board b, double px, double py, double front) {
        double u = b.width / (double) W;
        double rad = Math.toRadians(b.yaw);
        double rx = Math.cos(rad);
        double rz = Math.sin(rad);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        double dx = (px - W / 2.0) * u;
        double dy = (H / 2.0 - py) * u;
        Location l = b.center.clone().add(rx * dx + fx * front, dy, rz * dx + fz * front);
        l.setYaw(textYaw(b));
        l.setPitch(0f);
        return l;
    }

    private float textYaw(Board b) {
        return plugin.getConfig().getBoolean("leaderboard.testo-ruotato", false) ? b.yaw + 180f : b.yaw;
    }

    private void tag(Entity e, Board b) {
        e.addScoreboardTag(TAG);
        e.addScoreboardTag(TAG + "_" + b.id);
        e.setPersistent(true);
    }

    private ItemStack modelItem(String model) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey("blockmania", model));
        it.setItemMeta(m);
        return it;
    }

    private void draw(Board b) {
        clear(b);
        World w = b.center.getWorld();
        b.center.getChunk();
        double u = b.width / (double) W;

        // sfondo
        Location bl = b.center.clone();
        bl.setYaw(b.yaw);
        bl.setPitch(0f);
        b.bg = w.spawn(bl, ItemDisplay.class, d -> {
            d.setItemStack(modelItem("lb_c" + b.cat + "_p" + b.per));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(b.width, b.width, b.width), new AxisAngle4f()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(1.5f);
            tag(d, b);
        });

        List<Row> rows = rows(b.cat, b.per);
        int pages = Math.max(1, Math.min(10, (rows.size() + 9) / 10));
        if (b.page >= pages) {
            b.page = pages - 1;
        }
        boolean trofei = b.cat == 4;

        for (int i = 0; i < 10; i++) {
            int idx = b.page * 10 + i;
            if (idx >= rows.size()) {
                break;
            }
            Row r = rows.get(idx);
            double y = RY + i * RH;
            boolean top = idx < 3;
            text(b, CX0 + 4, y + 4, (top ? "&e" : "&b") + (idx + 1), false, u);
            if (top) {
                item(b, CX0 + 17, y - 1, 16, trofeoModel(idx), null, u);
            }
            item(b, CX0 + 36, y, 14, null, r.id, u);
            text(b, CX0 + 53, y + 4, (top ? "&e" : "&f") + r.name, false, u);
            String val = format(b.cat, r.value);
            if (trofei) {
                text(b, CX1 - 120, y + 4, "&6" + r.g + "   &7" + r.s + "   &c" + r.b, false, u);
            }
            text(b, CX1 - 6 - FontMetricsPx.width(val), y + 4, "&6" + val, false, u);
        }

        // la tua posizione (di chi ha cliccato per ultimo)
        if (b.viewer != null) {
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).id.equals(b.viewer)) {
                    Row r = rows.get(i);
                    double y = RY + 10 * RH + 1;
                    text(b, CX0 + 4, y + 4, "&e" + (i + 1), false, u);
                    text(b, CX0 + 36, y + 4, "&7" + r.name, false, u);
                    String val = format(b.cat, r.value);
                    text(b, CX1 - 6 - FontMetricsPx.width(val), y + 4, "&6" + val, false, u);
                    break;
                }
            }
        }
        text(b, RX0 + 6, 182 + 6, "&bPAGINA " + (b.page + 1) + "/" + pages, false, u);

        // zone cliccabili
        for (int i = 0; i < 5; i++) {
            zone(b, LX0, 36 + 26 * i, LX1 - LX0, 21, "cat" + i, u);
        }
        for (int i = 0; i < 3; i++) {
            zone(b, RX0, 82 + 28 * i, RX1 - RX0, 25, "per" + i, u);
        }
        zone(b, RX1 - 30, 182, 15, 20, "prev", u);
        zone(b, RX1 - 15, 182, 15, 20, "next", u);
    }

    private String trofeoModel(int rank) {
        return rank == 0 ? "trofeo_oro" : rank == 1 ? "trofeo_argento" : "trofeo_rame";
    }

    /** Testo (colori legacy &) con l'angolo in alto a sinistra a (px,py) della tavola. */
    private void text(Board b, double px, double py, String legacy, boolean unused, double u) {
        int wpx = FontMetricsPx.width(legacy);
        double cx = px + wpx / 2.0;
        double by = py + 9;   // l'origine del testo e' in basso al centro
        Location l = at(b, cx, by, 0.01);
        double ts = b.width / 14.0;
        b.parts.add(b.center.getWorld().spawn(l, TextDisplay.class, t -> {
            t.text(plugin.color(legacy));
            t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setLineWidth(2000);
            t.setShadowed(true);
            t.setBrightness(new Display.Brightness(15, 15));
            t.setViewRange(1.0f);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f((float) ts, (float) ts, (float) ts), new AxisAngle4f()));
            tag(t, b);
        }));
    }

    /** Oggetto piccolo (testa o trofeo) con il lato di size px della tavola. */
    private void item(Board b, double px, double py, int size, String model, UUID head, double u) {
        Location l = at(b, px + size / 2.0, py + size / 2.0, 0.015);
        float sc = (float) (size * u);
        ItemStack st;
        if (head != null) {
            st = headStack(head);
        } else {
            st = modelItem(model);
        }
        ItemDisplay disp = b.center.getWorld().spawn(l, ItemDisplay.class, d -> {
            d.setItemStack(st);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GUI);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(sc, sc, sc * 0.2f), new AxisAngle4f()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(1.0f);
            tag(d, b);
        });
        b.parts.add(disp);
        if (head != null && !profiles.containsKey(head)) {
            // la skin vera si scarica fuori dal tick e poi si mette sulla testa
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    OfflinePlayer op = Bukkit.getOfflinePlayer(head);
                    PlayerProfile pp = Bukkit.createProfile(head, op.getName());
                    pp.complete(true);
                    profiles.put(head, pp);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (disp.isValid()) {
                            disp.setItemStack(headStack(head));
                        }
                    });
                } catch (RuntimeException ex) {
                    profiles.put(head, Bukkit.createProfile(head));
                }
            });
        }
    }

    private ItemStack headStack(UUID id) {
        ItemStack st = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta m = (SkullMeta) st.getItemMeta();
        PlayerProfile pp = profiles.get(id);
        if (pp != null) {
            m.setPlayerProfile(pp);
        } else {
            m.setOwningPlayer(Bukkit.getOfflinePlayer(id));
        }
        st.setItemMeta(m);
        return st;
    }

    private void zone(Board b, double px, double py, double wpx, double hpx, String action, double u) {
        b.zones.add(new Zone(px, py, wpx, hpx, action));
    }

    // ------------------------------------------------------------------ click

    /** Dove sta guardando il giocatore sul tabellone (anche da lontano): tabellone + zona (puo' essere null). */
    private Hit aim(Player p) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        Hit best = null;
        double bestT = 60;
        for (Board b : boards.values()) {
            if (!b.center.getWorld().equals(p.getWorld())) {
                continue;
            }
            double rad = Math.toRadians(b.yaw);
            Vector f = new Vector(-Math.sin(rad), 0, Math.cos(rad));
            Vector r = new Vector(Math.cos(rad), 0, Math.sin(rad));
            double dn = dir.dot(f);
            if (dn >= -0.0001) {
                continue;
            }
            Vector toC = b.center.toVector().subtract(eye.toVector());
            double t = toC.dot(f) / dn;
            if (t <= 0 || t >= bestT) {
                continue;
            }
            Vector pt = eye.toVector().add(dir.clone().multiply(t)).subtract(b.center.toVector());
            double u = b.width / (double) W;
            double px = W / 2.0 + pt.dot(r) / u;
            double py = H / 2.0 - pt.getY() / u;
            if (px < 0 || px >= W || py < 0 || py >= H) {
                continue;
            }
            Zone z = null;
            for (Zone zz : b.zones) {
                if (px >= zz.px && px < zz.px + zz.w && py >= zz.py && py < zz.py + zz.h) {
                    z = zz;
                    break;
                }
            }
            bestT = t;
            best = new Hit(b, z);
        }
        return best;
    }

    private boolean debounce(Player p) {
        long now = System.currentTimeMillis();
        Long last = lastUse.get(p.getUniqueId());
        if (last != null && now - last < 200) {
            return false;
        }
        lastUse.put(p.getUniqueId(), now);
        return true;
    }

    /** Clic sinistro (anche in aria, da lontano). */
    @EventHandler
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING || boards.isEmpty()) {
            return;
        }
        Hit h = aim(e.getPlayer());
        if (h != null && h.zone != null && debounce(e.getPlayer())) {
            click(e.getPlayer(), h.board, h.zone.action);
        }
    }

    /** Clic destro (il client lo manda solo se hai qualcosa in mano o miri un blocco). */
    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || boards.isEmpty()
                || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Hit h = aim(e.getPlayer());
        if (h != null && h.zone != null && debounce(e.getPlayer())) {
            e.setCancelled(true);
            click(e.getPlayer(), h.board, h.zone.action);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        ItemDisplay h = hovers.remove(e.getPlayer().getUniqueId());
        if (h != null) {
            h.remove();
        }
        hoverKey.remove(e.getPlayer().getUniqueId());
        lastUse.remove(e.getPlayer().getUniqueId());
    }

    /** Evidenzia il tasto che stai guardando (solo tu lo vedi). */
    private void hoverTick() {
        if (boards.isEmpty()) {
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            Hit h = aim(p);
            UUID id = p.getUniqueId();
            if (h == null || h.zone == null) {
                ItemDisplay old = hovers.remove(id);
                if (old != null) {
                    old.remove();
                }
                hoverKey.remove(id);
                continue;
            }
            String key = h.board.id + ":" + h.zone.action + ":" + h.board.cat + h.board.per + h.board.page;
            if (key.equals(hoverKey.get(id)) && hovers.get(id) != null && hovers.get(id).isValid()) {
                continue;
            }
            ItemDisplay old = hovers.remove(id);
            if (old != null) {
                old.remove();
            }
            Board b = h.board;
            Zone z = h.zone;
            double u = b.width / (double) W;
            Location l = at(b, z.px + z.w / 2.0, z.py + z.h / 2.0, 0.02);
            l.setYaw(b.yaw);
            ItemDisplay d = b.center.getWorld().spawn(l, ItemDisplay.class, x -> {
                x.setVisibleByDefault(false);
                x.setPersistent(false);
                x.setItemStack(modelItem("lb_hover"));
                x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                        new Vector3f((float) (z.w * u), (float) (z.h * u), 1f), new AxisAngle4f()));
                x.setBrightness(new Display.Brightness(15, 15));
                x.setViewRange(1.5f);
            });
            p.showEntity(plugin, d);
            hovers.put(id, d);
            hoverKey.put(id, key);
        }
    }

    private void click(Player p, Board b, String act) {
        if (act.startsWith("cat")) {
            b.cat = Integer.parseInt(act.substring(3));
            b.page = 0;
        } else if (act.startsWith("per")) {
            b.per = Integer.parseInt(act.substring(3));
            b.page = 0;
        } else if (act.equals("prev")) {
            b.page = Math.max(0, b.page - 1);
        } else if (act.equals("next")) {
            b.page++;
        }
        b.viewer = p.getUniqueId();
        b.lastClick = System.currentTimeMillis();
        p.playSound(p.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        draw(b);
    }

    // ------------------------------------------------------------------ dati

    private static String format(int cat, long v) {
        if (cat == 3) {
            return v >= 60 ? (v / 60) + "h" : v + "m";
        }
        if (v >= 1_000_000) {
            return String.format(java.util.Locale.ROOT, "%.1fM", v / 1_000_000.0);
        }
        if (v >= 10_000) {
            return String.format(java.util.Locale.ROOT, "%.1fK", v / 1000.0);
        }
        return String.valueOf(v);
    }

    private long[] stats(UUID id) {
        Rewards rw = plugin.getRewards();
        long broken = rw.stat(id, "broken");
        long coin = rw.stat(id, "coin_spent");
        long play = rw.stat(id, "play");
        long points = broken + coin / 10 + play;
        return new long[]{points, broken, coin, play};
    }

    private static final int[] FIELD = {0, 1, 2, 3, 0};   // categoria -> indice in stats()

    private String periodKey(int per) {
        LocalDate d = LocalDate.now(ZONE);
        return per == 1 ? d.getYear() + "-" + String.format("%02d", d.getMonthValue())
                : d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + String.format("%02d", d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }

    private long[] base(String per, UUID id) {
        String s = data.getString(per + "." + id);
        long[] r = new long[4];
        if (s != null) {
            String[] p = s.split(",");
            for (int i = 0; i < 4 && i < p.length; i++) {
                try {
                    r[i] = Long.parseLong(p[i]);
                } catch (NumberFormatException ignored) {
                    // lascia 0
                }
            }
        }
        return r;
    }

    private List<UUID> known() {
        List<UUID> l = new ArrayList<>();
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op.getName() != null) {
                l.add(op.getUniqueId());
            }
        }
        return l;
    }

    private List<Row> rows(int cat, int per) {
        long now = System.currentTimeMillis();
        if (now - cacheAt > 20_000) {
            cache.clear();
            cacheAt = now;
        }
        String ck = cat + ":" + (cat == 4 ? 0 : per);
        List<Row> got = cache.get(ck);
        if (got != null) {
            return got;
        }
        List<Row> out = new ArrayList<>();
        for (UUID id : known()) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(id);
            String name = op.getName() == null ? "?" : op.getName();
            if (cat == 4) {
                long g = data.getLong("trofei." + id + ".g");
                long s = data.getLong("trofei." + id + ".s");
                long br = data.getLong("trofei." + id + ".b");
                if (g + s + br > 0) {
                    out.add(new Row(id, name, g + s + br, g, s, br));
                }
                continue;
            }
            long[] st = stats(id);
            long v = st[FIELD[cat]];
            if (per == 1) {
                v -= base("mese", id)[FIELD[cat]];
            } else if (per == 2) {
                v -= base("settimana", id)[FIELD[cat]];
            }
            if (v > 0) {
                out.add(new Row(id, name, v, 0, 0, 0));
            }
        }
        out.sort(Comparator.comparingLong((Row r) -> r.value).reversed());
        cache.put(ck, out);
        return out;
    }

    // ------------------------------------------------------------------ tempo: reset periodi, trofei, aggiornamento

    private void snapshot(String per) {
        data.set(per, null);
        for (UUID id : known()) {
            long[] s = stats(id);
            data.set(per + "." + id, s[0] + "," + s[1] + "," + s[2] + "," + s[3]);
        }
    }

    private void tick() {
        try {
            String wk = periodKey(2);
            String mk = periodKey(1);
            boolean changed = false;
            if (!data.contains("settimana-chiave")) {
                snapshot("settimana");
                data.set("settimana-chiave", wk);
                changed = true;
            } else if (!wk.equals(data.getString("settimana-chiave"))) {
                awardWeek();
                snapshot("settimana");
                data.set("settimana-chiave", wk);
                changed = true;
            }
            if (!data.contains("mese-chiave")) {
                snapshot("mese");
                data.set("mese-chiave", mk);
                changed = true;
            } else if (!mk.equals(data.getString("mese-chiave"))) {
                snapshot("mese");
                data.set("mese-chiave", mk);
                changed = true;
            }
            if (changed) {
                cache.clear();
                save();
            }
            long now = System.currentTimeMillis();
            for (Board b : boards.values()) {
                boolean near = false;
                for (Player p : b.center.getWorld().getPlayers()) {
                    if (p.getLocation().distanceSquared(b.center) < 40 * 40) {
                        near = true;
                        break;
                    }
                }
                if (!near) {
                    continue;
                }
                if ((b.cat != 0 || b.per != 0 || b.page != 0) && now - b.lastClick > 90_000) {
                    b.cat = 0;
                    b.per = 0;
                    b.page = 0;
                    b.viewer = null;
                }
                draw(b);
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Classifica: errore nell'aggiornamento (" + ex.getClass().getSimpleName() + ": " + ex.getMessage() + ")");
        }
    }

    /** Fine settimana: i primi 3 per punti della settimana ricevono oro, argento, rame. */
    private void awardWeek() {
        cache.clear();
        List<Row> top = rows(0, 2);
        String[] kind = {"g", "s", "b"};
        String[] nome = {"oro", "argento", "rame"};
        for (int i = 0; i < 3 && i < top.size(); i++) {
            Row r = top.get(i);
            String k = "trofei." + r.id + "." + kind[i];
            data.set(k, data.getLong(k) + 1);
            Player p = Bukkit.getPlayer(r.id);
            if (p != null) {
                p.sendMessage(plugin.color("&6Hai vinto un trofeo " + nome[i] + " nella classifica della settimana!"));
            }
        }
        if (!top.isEmpty()) {
            Bukkit.broadcast(plugin.color("&6La classifica settimanale e' finita. Vince &e" + top.get(0).name + "&6!"));
        }
    }

    /** Larghezza in px del testo (senza codici colore &x). */
    private static final class FontMetricsPx {
        static int width(String legacy) {
            int w = 0;
            for (int i = 0; i < legacy.length(); i++) {
                char c = legacy.charAt(i);
                if (c == '&' && i + 1 < legacy.length()) {
                    i++;
                    continue;
                }
                int cw = FontMetrics.width(c);
                w += (cw < 0 ? 5 : cw) + 1;
            }
            return Math.max(0, w - 1);
        }
    }
}
