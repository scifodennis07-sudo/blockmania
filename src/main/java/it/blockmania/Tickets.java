package it.blockmania;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.scheduler.BukkitTask;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Sistema ticket: /ticket (player) e /adminmania ticket (staff).
 * Le gui sono ticket.png, ticket-2.png e ticket-3.png del pack (nomi ticket-1/2/3):
 * la pagina principale, la lista dei miei ticket e la chat. Tutto quello che cambia (tacchetta, testo,
 * teste, chip, fumetti) e' scritto nel titolo della gui con i caratteri del pack.
 */
public final class Tickets implements Listener {

    // ---------- misure del pack (pixel dell'immagine; nel titolo si sottrae IMG) ----------
    private static final int IMG = -22;
    private static final String IMG_MAIN = "㸀";
    private static final String IMG_LIST = "㸁";
    private static final String IMG_CHAT = "㸂";
    private static final String IMG_CAT = "\u3e03";          // ticket-4: cambia sezione
    private static final String IMG_ITEMS = "\u3e04";        // ticket-5: popup con gli oggetti
    private static final String IMG_CONF_STAFF = "\u3e05";   // ticket-6: conferma (staff)
    private static final String IMG_PCHAT = "\u3e06";        // ticket-7: chat del player
    private static final String IMG_CONF_PLAYER = "\u3e07";  // ticket-8: conferma (player)
    private static final String IMG_ANVIL = "\u3e08";        // incudine personalizzata
    /** Popup lista "i miei ticket": pannello U+E119 (userprofile-26, solo pannello) sopra la pagina principale scurita. */
    private static final String L_IMAGE = "\ue119";
    private static final String L_FONT = "minecraft:userprofile3";
    private static final int L_ADV = 162;                     // reale 169 - 7 (come TaskGui.L_ADV)
    private static final int L_BAR_CX = 95;                   // BAR_WIDTH.md: interno 61..128, max 64
    private static final int L_BAR_MAX = 64;
    /** Barra e numero pagina del popup "cambia sezione" (ticket-4: 18 px sotto la barra di ticket-5 = tiny_y73 / tiny_y147). */
    private static final String CAT_BAR_FONT = "minecraft:tiny_y73";
    private static final String CAT_NAV_FONT = "minecraft:num_y147";
    private static final int SIZE = 54;

    private static final String[] CATS = {"assistenza", "bug", "report"};
    private static final String[] CAT_LABEL = {"assistenza generale", "segnala bug", "segnala player"};
    private static final String[] CAT_SHORT = {"assistenza", "bug", "report"};
    private static final String[] STATUS_NAME = {"aperto", "in attesa", "chiuso"};
    private static final char[] LTICK = {'㼂', '㼁', '㼀'};     // verde, giallo, rosso
    private static final int[] CHIP_W = {41, 56, 38, 62, 26, 40};           // aperto, attesa, chiuso, assist., bug, report
    private static final String[] FILTERS = {"tutti", "aperti", "chiusi", "assistenza", "bug", "report"};

    // popup ticket-5: testo della barra in alto e numero pagina, scritti con i set del pack per i popup
    private static final char BAR = '\uf500';
    private static final char BAR_SH = '\uf600';
    /** Font separato per le barre dei popup (i troppi glifi nel font default rompevano il client). */
    private static final String FONT_TINY2 = "minecraft:tiny2";
    private static final char NAV2 = '\uF700';
    private static final char NAV2_SH = '\uF710';
    /** Larghezza massima (pixel) del testo nella barra dei popup: interno 64..125 (62 px) - 4 (BAR_WIDTH.md). */
    private static final int BAR_MAX = 58;
    /** Centro (pixel immagine) di barra e numero pagina nei popup ticket-5: barra 64..125, centro 94.5 -> 95 (BAR_WIDTH.md). */
    private static final int POPUP_CX = 95;
    /** Fondo (pixel immagine) delle etichette di stato/sezione nella barra del ticket. */
    private static final int CHIP_BOTTOM = 50;

    // stella piena (disegnata a pixel come le facce): 1 = dentro, 2 = bordo interno
    private static final String[] STAR_MASK = {
            ".............", "......22.....", "......22.....", "......11.....", ".222221122222",
            "..2111111112.", "...21111112..", "....211112...", "....211112...", "....112211...",
            "...21....12..", "...2......2..", ".............", "............."};
    private static final int STAR_X0 = 70;
    private static final int STAR_Y0 = 182;
    private static final int STAR_PITCH = 18;
    private static final int STAR_IN = 0xFFD83A;
    private static final int STAR_EDGE = 0xE0A100;

    // chat
    private static final int ROW_Y0 = 57;
    private static final int ROW_H = 12;
    private static final int ROWS = 9;
    private static final int VX0 = 17;
    private static final int VX1 = 155;
    private static final int MAX_TEXT = 104;
    private static final int[] TEXT_RGB = {0x2A2A2A, 0x0F2D46, 0x5A4600};

    // slot della chat (rawSlot: 0-53 sopra, 54-80 inventario, 81-89 hotbar)
    private static final int[] SLOTS_UP = {17, 26, 35};
    private static final int[] SLOTS_DOWN = {44, 53, 62};
    private static final int[] SLOTS_WRITE = {81, 82, 83, 84, 85, 86, 87, 88, 89};
    private static final String[] CANNED = {"risolto", "accettata", "chiusura", "non_valida", "prove", "attendi"};

    private static final String[] STATUS_MODEL = {"ticket_open", "ticket_wait", "ticket_closed"};

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Europe/Rome"));

    /** Data e ora complete (fuso Europe/Rome) per le info dello staff nel ticket. */
    private static final DateTimeFormatter DATE_FULL = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Europe/Rome"));

    // ---------- dati ----------
    private static final class Msg {
        UUID author;
        String name = "";
        boolean staff;
        String text = "";
        long time;
        String kind = "msg";      // msg, sys, canned, note (solo staff)
    }

    private static final class Ticket {
        int id;
        String code = "";
        UUID owner;
        String ownerName = "";
        String category = "assistenza";
        boolean open = true;
        long created;
        long updated;
        long closedAt;
        String closedBy = "";
        UUID closedByUuid;
        UUID lastStaff;
        String lastStaffName = "";
        long autoClose;
        int rating;              // 0 = da dare, 1-5 = voto, -1 = non richiesto (ticket vecchi)
        long rateDeadline;       // entro quando va dato il voto
        boolean ratedAuto;
        final Set<UUID> staff = new LinkedHashSet<>();
        /** Staffer che hanno risposto, in ordine di prima risposta (uuid -> nome). */
        final Map<UUID, String> repliers = new LinkedHashMap<>();
        /** Ticket vecchio: non si sa chi ha risposto (messaggi senza mittente). */
        boolean repliersUnavailable;
        final Map<UUID, Integer> read = new HashMap<>();
        final List<Msg> msgs = new ArrayList<>();
    }

    private record Line(int msg, int idx, int n, String text, int side, Msg m) {
    }

    public static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private String kind;
        private int ticketId;
        private int page;
        private int pages = 1;
        private int filter;
        private int scroll;
        private Player viewer;
        private List<String> links = new ArrayList<>();
        private String mode = "open";
        private int reopens;   // popup chiuso con ESC: quante volte si e' riaperto (limite di sicurezza)
        private final Map<Integer, String> actions = new HashMap<>();

        Holder(String kind) {
            this.kind = kind;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class AnvilSession {
        AnvilView view;
        Consumer<String> onSend;
        Runnable onCancel;
        String text = "";
        boolean done;
    }

    private static final class ChatInput {
        Consumer<String> onSend;
        Runnable onCancel;
    }

    private final BlockMania plugin;
    private final File file;
    private final File invFolder;
    private final Map<Integer, Ticket> tickets = new LinkedHashMap<>();
    private int nextId = 1;
    private final Map<UUID, int[]> faces = new HashMap<>();
    private final Map<UUID, String> staffSeen = new LinkedHashMap<>();
    private final Map<UUID, ItemStack[]> hidden = new HashMap<>();
    private final Set<UUID> switching = new HashSet<>();
    private final Map<UUID, AnvilSession> anvils = new HashMap<>();
    private final Map<UUID, ChatInput> awaiting = new HashMap<>();
    private final Set<UUID> faceAsked = new HashSet<>();
    private final Map<UUID, Integer> stars = new HashMap<>();
    private final Set<Integer> reminded = new HashSet<>();
    private BukkitTask task;

    /** Vista di sola lettura di un ticket (per StaffStats). */
    public record StaffView(int id, String ownerName, long created, long closedAt, boolean open, int rating,
                            boolean ratedAuto, Set<UUID> repliers, UUID closedBy) {}

    /** Ticket ai quali ha risposto lo staffer (sola lettura, da chiamare dal thread principale). */
    public List<StaffView> ticketsRepliedBy(UUID staff) {
        List<StaffView> out = new ArrayList<>();
        if (staff == null) {
            return out;
        }
        for (Ticket t : tickets.values()) {
            if (t.repliers.containsKey(staff)) {
                out.add(new StaffView(t.id, t.ownerName, t.created, t.closedAt, t.open, t.rating, t.ratedAuto,
                        Set.copyOf(t.repliers.keySet()), t.closedByUuid));
            }
        }
        return out;
    }

    public Tickets(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "tickets.yml");
        this.invFolder = new File(plugin.getDataFolder(), "ticket-inv");
    }

    // ------------------------------------------------------------------
    //  Avvio / stop / salvataggio
    // ------------------------------------------------------------------

    public void start() {
        load();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1200L, 1200L);
        for (Player p : Bukkit.getOnlinePlayers()) {
            restoreInventory(p);
            if (isStaff(p)) {
                seeStaff(p);
            }
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            restoreInventory(p);
        }
        save();
    }

    private void load() {
        tickets.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        nextId = Math.max(1, y.getInt("next-id", 1));
        ConfigurationSection fs = y.getConfigurationSection("faces");
        if (fs != null) {
            for (String k : fs.getKeys(false)) {
                try {
                    String hex = fs.getString(k, "");
                    if (hex.length() != 64 * 6) {
                        continue;
                    }
                    int[] f = new int[64];
                    for (int i = 0; i < 64; i++) {
                        f[i] = Integer.parseInt(hex.substring(i * 6, i * 6 + 6), 16);
                    }
                    faces.put(UUID.fromString(k), f);
                } catch (Exception ignored) {
                    // faccia rovinata: si riscarica
                }
            }
        }
        ConfigurationSection ss = y.getConfigurationSection("staff-seen");
        if (ss != null) {
            for (String k : ss.getKeys(false)) {
                try {
                    staffSeen.put(UUID.fromString(k), ss.getString(k, "?"));
                } catch (Exception ignored) {
                    // uuid non valido
                }
            }
        }
        ConfigurationSection ts = y.getConfigurationSection("tickets");
        if (ts == null) {
            return;
        }
        for (String key : ts.getKeys(false)) {
            try {
                ConfigurationSection s = ts.getConfigurationSection(key);
                if (s == null) {
                    continue;
                }
                Ticket t = new Ticket();
                t.id = Integer.parseInt(key);
                t.owner = UUID.fromString(s.getString("owner", ""));
                t.ownerName = s.getString("owner-name", "?");
                t.code = s.getString("code", "");
                if (t.code.isEmpty()) {
                    t.code = newCode();
                }
                t.category = s.getString("category", "assistenza");
                t.open = s.getBoolean("open", true);
                t.created = s.getLong("created");
                t.updated = s.getLong("updated");
                t.closedAt = s.getLong("closed-at");
                t.closedBy = s.getString("closed-by", "");
                String cb = s.getString("closed-by-uuid", "");
                t.closedByUuid = cb.isEmpty() ? null : UUID.fromString(cb);
                String ls = s.getString("last-staff", "");
                t.lastStaff = ls.isEmpty() ? null : UUID.fromString(ls);
                t.lastStaffName = s.getString("last-staff-name", "");
                t.autoClose = s.getLong("auto-close");
                t.rating = s.contains("rating") ? s.getInt("rating") : (t.open ? 0 : -1);
                t.rateDeadline = s.getLong("rate-deadline");
                t.ratedAuto = s.getBoolean("rated-auto");
                if (t.category.equals("segnalazione")) {
                    t.category = "report";
                }
                for (String u : s.getStringList("staff")) {
                    t.staff.add(UUID.fromString(u));
                }
                ConfigurationSection rs = s.getConfigurationSection("read");
                if (rs != null) {
                    for (String u : rs.getKeys(false)) {
                        t.read.put(UUID.fromString(u), rs.getInt(u));
                    }
                }
                for (Map<?, ?> raw : s.getMapList("messages")) {
                    Msg m = new Msg();
                    Object a = raw.get("a");
                    m.author = a == null ? null : UUID.fromString(String.valueOf(a));
                    m.name = String.valueOf(raw.get("n") == null ? "" : raw.get("n"));
                    m.staff = Boolean.parseBoolean(String.valueOf(raw.get("s")));
                    m.text = String.valueOf(raw.get("t") == null ? "" : raw.get("t"));
                    m.time = raw.get("d") == null ? 0L : Long.parseLong(String.valueOf(raw.get("d")));
                    m.kind = String.valueOf(raw.get("k") == null ? "msg" : raw.get("k"));
                    t.msgs.add(m);
                }
                if (s.contains("repliers")) {
                    // formato nuovo: "uuid|nome"
                    for (String r : s.getStringList("repliers")) {
                        int bar = r.indexOf('|');
                        if (bar > 0) {
                            t.repliers.put(UUID.fromString(r.substring(0, bar)), r.substring(bar + 1));
                        }
                    }
                    t.repliersUnavailable = s.getBoolean("repliers-unavailable");
                } else {
                    // ticket gia esistente: ricava gli staffer dai messaggi che hanno il mittente
                    for (Msg m : t.msgs) {
                        if (m.staff && m.author != null && !m.name.isEmpty() && (m.kind.equals("msg") || m.kind.equals("canned"))) {
                            t.repliers.putIfAbsent(m.author, m.name);
                        }
                    }
                    t.repliersUnavailable = t.repliers.isEmpty() && (!t.staff.isEmpty() || !t.lastStaffName.isEmpty());
                }
                tickets.put(t.id, t);
                nextId =Math.max(nextId, t.id + 1);
            } catch (Exception e) {
                plugin.getLogger().warning("tickets.yml: ticket " + key + " non letto (" + e.getMessage() + ")");
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next-id", nextId);
        for (Map.Entry<UUID, int[]> e : faces.entrySet()) {
            StringBuilder sb = new StringBuilder();
            for (int c : e.getValue()) {
                sb.append(String.format("%06x", c & 0xFFFFFF));
            }
            y.set("faces." + e.getKey(), sb.toString());
        }
        for (Map.Entry<UUID, String> e : staffSeen.entrySet()) {
            y.set("staff-seen." + e.getKey(), e.getValue());
        }
        for (Ticket t : tickets.values()) {
            String p = "tickets." + t.id + ".";
            y.set(p + "owner", t.owner.toString());
            y.set(p + "owner-name", t.ownerName);
            y.set(p + "code", t.code);
            y.set(p + "category", t.category);
            y.set(p + "open", t.open);
            y.set(p + "created", t.created);
            y.set(p + "updated", t.updated);
            y.set(p + "closed-at", t.closedAt);
            y.set(p + "closed-by", t.closedBy);
            y.set(p + "closed-by-uuid", t.closedByUuid == null ? "" : t.closedByUuid.toString());
            y.set(p + "last-staff", t.lastStaff == null ? "" : t.lastStaff.toString());
            y.set(p + "last-staff-name", t.lastStaffName);
            y.set(p + "auto-close", t.autoClose);
            y.set(p + "rating", t.rating);
            y.set(p + "rate-deadline", t.rateDeadline);
            y.set(p + "rated-auto", t.ratedAuto);
            List<String> st = new ArrayList<>();
            for (UUID u : t.staff) {
                st.add(u.toString());
            }
            y.set(p + "staff", st);
            List<String> rp = new ArrayList<>();
            for (Map.Entry<UUID, String> e : t.repliers.entrySet()) {
                rp.add(e.getKey() + "|" + e.getValue());
            }
            y.set(p + "repliers", rp);
            if (t.repliersUnavailable) {
                y.set(p + "repliers-unavailable", true);
            }
            for (Map.Entry<UUID, Integer> e : t.read.entrySet()) {
                y.set(p + "read." + e.getKey(), e.getValue());
            }
            List<Map<String, Object>> list = new ArrayList<>();
            for (Msg m : t.msgs) {
                Map<String, Object> raw = new LinkedHashMap<>();
                raw.put("a", m.author == null ? null : m.author.toString());
                raw.put("n", m.name);
                raw.put("s", m.staff);
                raw.put("t", m.text);
                raw.put("d", m.time);
                raw.put("k", m.kind);
                list.add(raw);
            }
            y.set(p + "messages", list);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("tickets.yml: " + e.getMessage());
        }
    }

    /** Ogni minuto: chiude i ticket dove il player non ha risposto in tempo al messaggio di chiusura. */
    private void tick() {
        long now = System.currentTimeMillis();
        for (Ticket t : new ArrayList<>(tickets.values())) {
            if (t.open && t.autoClose > 0 && now >= t.autoClose) {
                closeTicket(t, null, "sistema", true);
            } else if (!t.open && t.rating == 0 && t.rateDeadline > 0) {
                if (now >= t.rateDeadline) {
                    autoRate(t);
                } else if (now >= t.rateDeadline - 3600_000L && reminded.add(t.id)) {
                    Player o = Bukkit.getPlayer(t.owner);
                    if (o != null) {
                        notifyRate(o, t);
                    }
                }
            }
        }
    }

    private int rateHours() {
        return Math.max(1, plugin.getConfig().getInt("tickets.rate-hours", 6));
    }

    /** Ticket chiuso del player che non e ancora stato valutato (finche c'e non puo aprirne un altro). */
    private Ticket pendingRating(UUID owner) {
        Ticket best = null;
        for (Ticket t : tickets.values()) {
            if (!t.open && t.rating == 0 && t.owner.equals(owner) && (best == null || t.closedAt >= best.closedAt)) {
                best = t;
            }
        }
        return best;
    }

    /** Title + messaggio: ricorda al player di valutare il ticket entro la scadenza. */
    private void notifyRate(Player p, Ticket t) {
        long left = Math.max(0, t.rateDeadline - System.currentTimeMillis());
        long h = left / 3600_000L;
        long m = (left % 3600_000L) / 60_000L;
        String when = h > 0 ? h + " ore e " + m + " min" : m + " minuti";
        p.showTitle(Title.title(plugin.color("&6&lvaluta il ticket"),
                plugin.color("&fhai ancora &e" + when + "&f: scrivi &e/ticket &fe dai le stelle"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(5), Duration.ofMillis(800))));
        p.sendMessage(plugin.color("&6[ticket] &fDevi valutare il ticket &e#" + t.id + "&f entro &e" + when
                + "&f, altrimenti ricevi un warn e il voto sara 5 stelle. ")
                .append(plugin.color("&b&n[valuta ora]").clickEvent(ClickEvent.runCommand("/ticket " + t.id))));
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
    }

    private void rateTicket(Player p, Ticket t, int n) {
        if (t.open || t.rating != 0 || !t.owner.equals(p.getUniqueId())) {
            return;
        }
        t.rating = Math.max(1, Math.min(5, n));
        t.rateDeadline = 0;
        stars.remove(p.getUniqueId());
        addMsg(t, p, false, "sys", "Valutazione del ticket: " + t.rating + " su 5 stelle", true);
        plugin.getMovements().record(p.getUniqueId(), MovementLog.Type.TICKET,
                "Ha valutato il ticket #" + t.id + " con " + t.rating + " stelle");
        save();
        ok(p, "Grazie! Hai valutato il ticket con " + t.rating + (t.rating == 1 ? " stella" : " stelle"));
    }

    /** Scaduto il tempo: 5 stelle in automatico e warn (comando in tickets.warn-command). */
    private void autoRate(Ticket t) {
        if (t.open || t.rating != 0) {
            return;
        }
        t.rating = 5;
        t.ratedAuto = true;
        t.rateDeadline = 0;
        stars.remove(t.owner);
        addMsg(t, null, false, "sys", "Valutazione assegnata in automatico: 5 stelle (il player non ha valutato in tempo)", false);
        save();
        String cmd = plugin.getConfig().getString("tickets.warn-command", "");
        OfflinePlayer off = Bukkit.getOfflinePlayer(t.owner);
        if (cmd != null && !cmd.isBlank() && (off.isOnline() || off.hasPlayedBefore())) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", t.ownerName));
        }
        Player o = Bukkit.getPlayer(t.owner);
        if (o != null) {
            o.sendMessage(plugin.color("&6[ticket] &cNon hai valutato il ticket &e#" + t.id
                    + "&c in tempo: hai ricevuto un warn e il ticket è stato valutato 5 stelle."));
        }
        for (Player pl : Bukkit.getOnlinePlayers()) {
            refreshChat(pl, t);
        }
    }

    // ------------------------------------------------------------------
    //  Config e testi
    // ------------------------------------------------------------------

    private int maxStaffOpen() {
        return Math.max(1, plugin.getConfig().getInt("tickets.max-staff-open", 9));
    }

    private int autoCloseHours() {
        return Math.max(1, plugin.getConfig().getInt("tickets.auto-close-hours", 6));
    }

    private String cannedText(String key) {
        String def = switch (key) {
            case "risolto" -> "Ciao {player}, il tuo problema dovrebbe essere risolto. Fammi sapere se va tutto bene!";
            case "accettata" -> "Ciao {player}, abbiamo preso in carico la tua segnalazione. La stiamo verificando, grazie per averci avvisato!";
            case "chiusura" -> "Ciao {player}, se non hai altro da aggiungere chiuderemo il ticket tra {ore} ore. Se ti serve ancora aiuto scrivici qui.";
            case "non_valida" -> "Ciao {player}, dopo un controllo la tua segnalazione non risulta valida. Se pensi sia un errore scrivici qui.";
            case "prove" -> "Ciao {player}, per verificare ci servono delle prove (screenshot o video). Caricale su https://imgur.com/upload e mandaci il link qui.";
            default -> "Ciao {player}, ci stiamo lavorando. Ti chiediamo ancora un po' di pazienza, ti aggiorniamo appena possibile.";
        };
        return plugin.getConfig().getString("tickets.canned." + key, def);
    }

    private String cannedName(String key) {
        return switch (key) {
            case "risolto" -> "&amessaggio: risolto";
            case "accettata" -> "&9messaggio: segnalazione accettata";
            case "chiusura" -> "&6messaggio: chiusura ticket";
            case "non_valida" -> "&cmessaggio: segnalazione non valida";
            case "prove" -> "&7messaggio: servono prove";
            default -> "&bmessaggio: attendi";
        };
    }

    /** Testo preimpostato per lo staffer: saluta ("Ciao nome") solo nel suo primo messaggio in questo ticket. */
    private String fillCanned(String key, Ticket t, UUID staffer) {
        String text = cannedText(key);
        if (staffer != null && hasPostedBefore(t, staffer)) {
            // dal secondo messaggio niente saluto: toglie "Ciao {player}," iniziale e rimette la maiuscola
            String cut = text.replaceFirst("(?i)^\\s*(ciao|salve|buongiorno|buonasera)\\s*\\{player\\}\\s*[,!.:-]?\\s*", "");
            if (!cut.equals(text) && !cut.isEmpty()) {
                text = Character.toUpperCase(cut.charAt(0)) + cut.substring(1);
            }
        }
        return text.replace("{player}", t.ownerName).replace("{ore}", String.valueOf(autoCloseHours()));
    }

    /** Lo staffer ha gia' scritto un messaggio visibile al player (normale o preimpostato) in questo ticket? */
    private boolean hasPostedBefore(Ticket t, UUID staffer) {
        for (Msg m : t.msgs) {
            if (m.staff && staffer.equals(m.author) && (m.kind.equals("msg") || m.kind.equals("canned"))) {
                return true;
            }
        }
        return false;
    }

    private boolean isStaff(CommandSender s) {
        if (StaffDiscipline.suspendedStaff(plugin, s)) {
            return false;   // staffer sospeso: niente funzioni staff, anche se OP (come AdminCommand.level)
        }
        if (s.isOp()) {
            return true;
        }
        // grado salvato (profilo/pexa), ruoli speciali (builder, dev, t-maker) e permessi LuckPerms/PEX: sospeso = vuoto
        if (s instanceof Player sp && plugin.getStaffRoles() != null
                && !plugin.getStaffRoles().rolesOf(sp.getUniqueId()).isEmpty()) {
            return true;
        }
        ConfigurationSection roles = plugin.getConfig().getConfigurationSection("adminmania.roles");
        if (roles == null) {
            return false;
        }
        for (String r : roles.getKeys(false)) {
            if (s.hasPermission("blockmania.role." + r)) {
                return true;
            }
        }
        return false;
    }

    private void seeStaff(Player p) {
        if (!p.getName().equals(staffSeen.get(p.getUniqueId()))) {
            staffSeen.put(p.getUniqueId(), p.getName());
            save();
        }
        fetchFace(p);
    }

    private void err(Player p, String text) {
        GuiMsg.send(plugin, p, "&c" + text);
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
    }

    private void ok(Player p, String text) {
        GuiMsg.send(plugin, p, "&a" + text);
        plugin.playConfiguredSound(p.getLocation(), "message-sounds.success");
    }

    // ------------------------------------------------------------------
    //  Testi: pulizia, misura, a capo
    // ------------------------------------------------------------------

    private static String clean(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case 'à', 'á', 'â', 'ä' -> sb.append('a');
                case 'è', 'é', 'ê', 'ë' -> sb.append('e');
                case 'ì', 'í', 'î', 'ï' -> sb.append('i');
                case 'ò', 'ó', 'ô', 'ö' -> sb.append('o');
                case 'ù', 'ú', 'û', 'ü' -> sb.append('u');
                case 'À', 'Á', 'Â', 'Ä' -> sb.append('A');
                case 'È', 'É', 'Ê', 'Ë' -> sb.append('E');
                case 'Ì', 'Í', 'Î', 'Ï' -> sb.append('I');
                case 'Ò', 'Ó', 'Ô', 'Ö' -> sb.append('O');
                case 'Ù', 'Ú', 'Û', 'Ü' -> sb.append('U');
                case '’', '‘' -> sb.append('\'');
                case '“', '”' -> sb.append('"');
                default -> {
                    if (ch >= 32 && ch <= 126) {
                        sb.append(ch);
                    } else if (Character.isWhitespace(ch)) {
                        sb.append(' ');
                    } else {
                        sb.append('?');
                    }
                }
            }
        }
        String out = sb.toString().replaceAll(" +", " ").trim();
        return out.length() > 400 ? out.substring(0, 400) : out;
    }

    private static int textWidth(String s) {
        int w = 0;
        for (char ch : s.toCharArray()) {
            w += Math.max(1, FontMetrics.width(ch));
        }
        return w;
    }

    private static List<String> wrap(String text, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int cw = 0;
        int space = textWidth(" ");
        for (String word : text.split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            int ww = textWidth(word);
            int sp = cur.length() == 0 ? 0 : space;
            if (cw + sp + ww <= max) {
                if (cur.length() > 0) {
                    cur.append(' ');
                }
                cur.append(word);
                cw += sp + ww;
                continue;
            }
            if (cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
                cw = 0;
            }
            while (textWidth(word) > max) {
                int k = 1;
                while (k < word.length() - 1 && textWidth(word.substring(0, k + 1)) <= max) {
                    k++;
                }
                out.add(word.substring(0, k));
                word = word.substring(k);
            }
            cur.append(word);
            cw = textWidth(word);
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        if (out.isEmpty()) {
            out.add("");
        }
        return out;
    }

    private static List<String> wrapLore(String text, int chars, String prefix) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split(" ")) {
            if (cur.length() + w.length() + 1 > chars && cur.length() > 0) {
                out.add(prefix + cur);
                cur.setLength(0);
            }
            if (cur.length() > 0) {
                cur.append(' ');
            }
            cur.append(w);
        }
        if (cur.length() > 0) {
            out.add(prefix + cur);
        }
        return out;
    }

    // ------------------------------------------------------------------
    //  Facce (testa 2D dalla skin)
    // ------------------------------------------------------------------

    private static final int[] DEFAULT_FACE = new int[64];

    static {
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                DEFAULT_FACE[y * 8 + x] = y < 2 ? 0x4A3222 : 0xC8946A;
            }
        }
        for (int x : new int[]{1, 2, 5, 6}) {
            DEFAULT_FACE[4 * 8 + x] = 0xFFFFFF;
        }
        DEFAULT_FACE[4 * 8 + 2] = 0x3755AA;
        DEFAULT_FACE[4 * 8 + 5] = 0x3755AA;
        DEFAULT_FACE[6 * 8 + 3] = 0x96594A;
        DEFAULT_FACE[6 * 8 + 4] = 0x96594A;
    }

    private int[] faceOf(UUID id) {
        int[] f = id == null ? null : faces.get(id);
        return f == null ? DEFAULT_FACE : f;
    }

    private void fetchFace(Player p) {
        final UUID id = p.getUniqueId();
        if (!faceAsked.add(id)) {
            return;
        }
        URL skin = null;
        try {
            skin = p.getPlayerProfile().getTextures().getSkin();
        } catch (Throwable ignored) {
            // profilo senza skin
        }
        if (skin == null) {
            return;
        }
        final URL url = skin;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                BufferedImage img = ImageIO.read(url);
                if (img == null || img.getWidth() < 64 || img.getHeight() < 16) {
                    return;
                }
                int[] face = new int[64];
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) {
                        int base = img.getRGB(8 + x, 8 + y);
                        int hat = img.getHeight() >= 64 ? img.getRGB(40 + x, 8 + y) : 0;
                        int c = ((hat >>> 24) > 127) ? hat : base;
                        face[y * 8 + x] = c & 0xFFFFFF;
                    }
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    faces.put(id, face);
                    save();
                });
            } catch (Exception e) {
                // la skin non si scarica: resta la faccia di default
            }
        });
    }

    // ------------------------------------------------------------------
    //  Ticket: ricerche
    // ------------------------------------------------------------------

    private Ticket lastTicketOf(UUID owner) {
        Ticket best = null;
        for (Ticket t : tickets.values()) {
            if (t.owner.equals(owner) && (best == null || t.created >= best.created)) {
                best = t;
            }
        }
        return best;
    }

    private Ticket openTicketOf(UUID owner) {
        for (Ticket t : tickets.values()) {
            if (t.open && t.owner.equals(owner)) {
                return t;
            }
        }
        return null;
    }

    private int staffOpenCount(UUID staff) {
        int n = 0;
        for (Ticket t : tickets.values()) {
            if (t.open && t.staff.contains(staff)) {
                n++;
            }
        }
        return n;
    }

    private static int catIndex(String cat) {
        for (int i = 0; i < CATS.length; i++) {
            if (CATS[i].equals(cat)) {
                return i;
            }
        }
        return 0;
    }

    private static int statusOf(Ticket t) {
        if (!t.open) {
            return 2;
        }
        return (t.staff.isEmpty() || t.autoClose > 0) ? 1 : 0;
    }

    private boolean visible(Msg m, boolean staffView) {
        return staffView || !m.kind.equals("note");
    }

    private int unread(Ticket t, UUID viewer, boolean staffView) {
        int from = t.read.getOrDefault(viewer, 0);
        int n = 0;
        for (int i = Math.max(0, from); i < t.msgs.size(); i++) {
            Msg m = t.msgs.get(i);
            if (visible(m, staffView) && (m.author == null || !m.author.equals(viewer))) {
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------
    //  Oggetti delle gui
    // ------------------------------------------------------------------

    private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("&(#[0-9a-fA-F]{6}|[0-9a-fk-orA-FK-OR])");

    private static int visibleLen(String w) {
        return CODE.matcher(w).replaceAll("").length();
    }

    /** Spezza una riga di lore a capo (circa max lettere) tenendo il colore anche nelle righe dopo. */
    private static List<String> wrapColored(String raw, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        int len = 0;
        String active = "";
        for (String w : raw.split(" ", -1)) {
            int wl = visibleLen(w);
            if (len > 0 && len + 1 + wl > max) {
                out.add(line.toString());
                line = new StringBuilder(active);
                len = 0;
            }
            if (len > 0) {
                line.append(' ');
                len++;
            }
            line.append(w);
            len += wl;
            java.util.regex.Matcher m = CODE.matcher(w);
            while (m.find()) {
                active = m.group().equalsIgnoreCase("&r") ? "" : m.group();
            }
        }
        out.add(line.toString());
        return out;
    }

    private List<Component> loreComponents(List<String> lines) {
        List<Component> out = new ArrayList<>();
        for (String raw : lines) {
            if (raw == null || raw.isBlank()) {
                out.add(plugin.color(" "));
                continue;
            }
            for (String part : wrapColored(raw, 30)) {
                out.add(plugin.text(part));
            }
        }
        return out;
    }

    /** Stelle nel lore: ★ piene gialle e ☆ vuote grigie. */
    private static String starsLore(int n) {
        int f = Math.max(0, Math.min(5, n));
        return "&e" + "★".repeat(f) + "&7" + "☆".repeat(5 - f);
    }

    /** Info del ticket per lo staff: staffer che hanno risposto, apertura, chiusura, valutazione. */
    private List<String> staffInfoLines(Ticket t) {
        List<String> out = new ArrayList<>();
        String names;
        if (t.repliers.isEmpty()) {
            names = t.repliersUnavailable ? "non disponibile" : "nessuno";
        } else {
            names = String.join(", ", t.repliers.values()) + (t.repliersUnavailable ? " &7(altri non disponibili)" : "");
        }
        out.add("&7risposto da: &f" + names);
        out.add("&7aperto il: &f" + DATE_FULL.format(Instant.ofEpochMilli(t.created)));
        if (!t.open) {
            out.add(closedLine(t));
        }
        String rate;
        if (t.open) {
            rate = "&8no";
        } else if (t.rating > 0) {
            rate = starsLore(t.rating) + " &7(" + t.rating + "/5" + (t.ratedAuto ? ", automatica" : "") + ")";
        } else if (t.rating == 0) {
            rate = "&ein attesa";
        } else {
            rate = "&8non richiesta";
        }
        out.add("&7valutazione: " + rate);
        return out;
    }

    private ItemStack pane(String name, List<String> lore) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        if (name == null) {
            meta.setHideTooltip(true);
        } else {
            meta.displayName(plugin.text(name));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(loreComponents(lore));
            }
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack item(Material m, String name, List<String> lore) {
        ItemStack stack = new ItemStack(m);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(plugin.text(name));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(loreComponents(lore));
        }
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    /** Oggetto vero con il modello blockmania:ticket_open / ticket_wait / ticket_closed (al posto delle icone nel titolo). */
    private ItemStack ticketItem(Ticket t, String name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(plugin.text(name));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(loreComponents(lore));
        }
        meta.setItemModel(new NamespacedKey(plugin, STATUS_MODEL[statusOf(t)]));
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack linkItem(String name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(plugin.text(name));
        meta.lore(loreComponents(lore));
        meta.setItemModel(new NamespacedKey(plugin, "ticket_link"));
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }

    private void put(Holder h, int raw, ItemStack stack, String action) {
        if (raw < SIZE) {
            h.inventory.setItem(raw, stack);
        } else if (h.viewer != null) {
            putBottom(h.viewer, raw, stack);
        }
        if (action != null) {
            h.actions.put(raw, action);
        }
    }

    private void putBottom(Player p, int raw, ItemStack stack) {
        if (raw >= 81) {
            p.getInventory().setItem(raw - 81, stack);
        } else if (raw >= 54) {
            p.getInventory().setItem(raw - 45, stack);
        }
    }

    // ------------------------------------------------------------------
    //  Inventario del player nascosto nella chat
    // ------------------------------------------------------------------

    private void hideInventory(Player p) {
        UUID id = p.getUniqueId();
        if (hidden.containsKey(id)) {
            p.getInventory().setStorageContents(new ItemStack[36]);
            return;
        }
        ItemStack[] snap = p.getInventory().getStorageContents().clone();
        hidden.put(id, snap);
        try {
            invFolder.mkdirs();
            YamlConfiguration y = new YamlConfiguration();
            y.set("items", new ArrayList<>(Arrays.asList(snap)));
            y.save(new File(invFolder, id + ".yml"));
        } catch (IOException e) {
            plugin.getLogger().warning("ticket-inv: " + e.getMessage());
        }
        p.getInventory().setStorageContents(new ItemStack[36]);
    }

    private void restoreInventory(Player p) {
        UUID id = p.getUniqueId();
        ItemStack[] snap = hidden.remove(id);
        File f = new File(invFolder, id + ".yml");
        if (snap == null && f.exists()) {
            try {
                List<?> list = YamlConfiguration.loadConfiguration(f).getList("items");
                if (list != null) {
                    snap = new ItemStack[36];
                    for (int i = 0; i < Math.min(36, list.size()); i++) {
                        Object o = list.get(i);
                        snap[i] = o instanceof ItemStack s ? s : null;
                    }
                }
            } catch (Exception e) {
                snap = null;
            }
        }
        if (snap != null) {
            p.getInventory().setStorageContents(snap);
        }
        if (f.exists() && !f.delete()) {
            plugin.getLogger().warning("ticket-inv: non riesco a cancellare " + f.getName());
        }
    }

    // ------------------------------------------------------------------
    //  Titolo: pezzi di costruzione
    // ------------------------------------------------------------------

    private GuiTitle newTitle(String image) {
        return newTitle(image, 0);
    }

    /** dx sposta l'immagine (serve per l'incudine, il cui titolo parte piu a destra). */
    private GuiTitle newTitle(String image, int dx) {
        GuiTitle t = new GuiTitle(plugin);
        if (image != null && !image.isEmpty()) {
            t.at(-15 + dx, "&f" + image, "", 179);
        } else {
            t.at(-15, "&f", "", 0);
        }
        return t;
    }

    /** Colore con cui si scurisce la GUI di sfondo sotto un popup. */
    private static final String DIM = "&#9a9a9a";   // ONDATA 4 punto 15: stesso scurimento (x0.6) degli altri popup, vedi MinesGui.tint

    /**
     * Titolo di un popup: prima l'immagine della schermata chiamante scurita (bg), poi il popup a colori pieni.
     * Le immagini hanno stesse posizioni, quindi basta tornare indietro di 179 pixel.
     */
    private GuiTitle popupTitle(String bg, String image) {
        GuiTitle t = new GuiTitle(plugin);
        if (bg != null && !bg.isEmpty()) {
            // avanzamento REALE delle immagini: 185 px di larghezza + 1 = 186 (le immagini ticket*.png finiscono alla colonna 184).
            // Con 179 il popup risultava spostato di 7 px a destra; il cursore dopo il popup resta calcolato come in newTitle (179),
            // cosi i testi (IMG = -22) restano calibrati come nelle altre schermate.
            t.at(-15, DIM + bg, "", 186);
        }
        t.at(-15, "&f" + image, "", 179);
        return t;
    }

    private static Key tk(int y) {
        return Key.key("minecraft", "tk" + y);
    }

    private static Component glyph(String text, Key font, int rgb) {
        return Component.text(text).font(font).color(TextColor.color(rgb)).shadowColor(ShadowColor.none())
                .decoration(TextDecoration.ITALIC, false);
    }

    /** Faccia 8x8 (scala 1) o 16x16 (scala 2) con la parte alta a y (pixel dell'immagine). */
    private void drawFace(GuiTitle g, int[] face, int x, int y, int scale) {
        for (int j = 0; j < 8; j++) {
            if (y + j * scale + scale > dimClipTop && x + 8 * scale > dimClipX0) {
                continue;   // riga coperta dal popup (solo nelle chat scurite sotto i popup)
            }
            int i = 0;
            while (i < 8) {
                int c = face[j * 8 + i];
                int n = 1;
                while (i + n < 8 && face[j * 8 + i + n] == c) {
                    n++;
                }
                String s = ((scale == 1 ? "" : "") + "").repeat(n);
                g.atComponent(x + i * scale + IMG, glyph(s, tk(y + j * scale), c & 0xFFFFFF), n * scale);
                i += n;
            }
        }
    }

    private static int tinyAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            total += ch == ' ' ? 4 : (ch == 'i' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static String tinyLetters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch < 128 && Character.isLetterOrDigit(ch)) {
                sb.append((char) (base + ch));
            } else {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    private static String tinySafe(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            sb.append(ch < 128 && Character.isLetterOrDigit(ch) ? ch : ' ');
        }
        return sb.toString().replaceAll(" +", " ").trim();
    }

    /** Testo piccolo con ombra. center = true: xImg e' il centro, altrimenti l'inizio. */
    private void tinyText(GuiTitle g, String text, int xImg, boolean center, char base, char shadowBase) {
        text = tinySafe(text);
        if (text.isEmpty()) {
            return;
        }
        if (base == BAR) {
            // il font tiny2 non ha lo spazio (usciva un tofu): ogni parola e' scritta a parte, e il testo non deve uscire dalla barra
            while (tinyAdvance(text) > BAR_MAX && text.length() > 1) {
                text = text.substring(0, text.length() - 1).trim();
            }
            int total = tinyAdvance(text);
            int st = center ? xImg - Math.max(0, total - 1) / 2 : xImg;
            int off = 0;
            for (String w : text.split(" ")) {
                if (w.isEmpty()) {
                    continue;
                }
                int wa = tinyAdvance(w);
                g.at(st + off + 1 + IMG, GuiTitle.shadowCode(plugin) + tinyLetters(w, shadowBase), FONT_TINY2, wa);
                g.at(st + off + IMG, "&f" + tinyLetters(w, base), FONT_TINY2, wa);
                off += wa + 4;
            }
            return;
        }
        int adv = tinyAdvance(text);
        int start = center ? xImg - Math.max(0, adv - 1) / 2 : xImg;
        String fnt = "";
        g.at(start + 1 + IMG, GuiTitle.shadowCode(plugin) + tinyLetters(text, shadowBase), fnt, adv);
        g.at(start + IMG, "&f" + tinyLetters(text, base), fnt, adv);
    }

    private static final char NAV = '\uE4A0';
    private static final char NAV_SH = '\uE4B0';

    /** Numero pagina (1/3) con i numeri disegnati del pack, alla quota della barra dei ticket. */
    private void navText(GuiTitle g, int page, int pages, int centerImg) {
        navText(g, page, pages, centerImg, NAV, NAV_SH);
    }

    private void navText(GuiTitle g, int page, int pages, int centerImg, char nav, char navSh) {
        String plain = page + "/" + pages;
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (nav + o));
            sh.append((char) (navSh + o));
        }
        int adv = plain.length() * 6;
        int start = centerImg - (adv - 1) / 2;
        String fnt = nav == NAV2 ? FONT_TINY2 : "";
        g.at(start + 1 + IMG, GuiTitle.shadowCode(plugin) + sh, fnt, adv);
        g.at(start + IMG, "&f" + n, fnt, adv);
    }

    /** Stelle piene (giallo) sopra le 5 caselle del ticket-7: n = quante riempire. */
    private void drawStars(GuiTitle g, int n) {
        for (int k = 0; k < Math.min(5, n); k++) {
            int x0 = STAR_X0 + STAR_PITCH * k;
            for (int j = 0; j < STAR_MASK.length; j++) {
                String row = STAR_MASK[j];
                int i = 0;
                while (i < row.length()) {
                    char c = row.charAt(i);
                    if (c == '.') {
                        i++;
                        continue;
                    }
                    int run = 1;
                    while (i + run < row.length() && row.charAt(i + run) == c) {
                        run++;
                    }
                    String s = ("\ue000\ue002").repeat(run);
                    g.atComponent(x0 + i + IMG, glyph(s, tk(STAR_Y0 + j), c == '1' ? STAR_IN : STAR_EDGE), run);
                    i += run;
                }
            }
        }
    }

    // ------------------------------------------------------------------
    //  Pagina principale (ticket-1)
    // ------------------------------------------------------------------

    public void openMain(Player p) {
        restoreInventory(p);
        seeFace(p);
        UUID id = p.getUniqueId();
        listSearch.remove(id);   // la ricerca (shift+destro) della lista vale finche' la lista resta aperta
        Holder h = new Holder("main");
        Ticket last = lastTicketOf(id);

        GuiTitle g = newTitle(IMG_MAIN);
        drawMain(g, p, last, 0);
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());

        put(h, 0, pane("&cchiudi", List.of()), "close");
        put(h, 1, pane("&cchiudi", List.of()), "close");
        List<String> info = new ArrayList<>(List.of("&7ticket aperti: &fmassimo 1",
                "&7contestare un ban: &fDiscord o Telegram"));
        put(h, 7, pane("&6informazioni", info), null);
        put(h, 8, pane("&6informazioni", info), null);

        String[] names = {"&bassistenza generale", "&dsegnala bug", "&6segnala player"};
        String[][] lores = {
                {"&7per: &fdomande e dubbi", "", "&eclicca per aprire un ticket"},
                {"&7per: &ferrori e acquisti", "", "&eclicca per aprire un ticket"},
                {"&7per: &fchi infrange le regole", "", "&eclicca per aprire un ticket"}};
        for (int c = 0; c < 3; c++) {
            for (int r = 1; r <= 3; r++) {
                for (int k = 0; k < 3; k++) {
                    put(h, r * 9 + c * 3 + k, pane(names[c], Arrays.asList(lores[c])), "create:" + CATS[c]);
                }
            }
        }
        if (last != null) {
            List<String> lore = new ArrayList<>();
            lore.add("&7stato: &f" + STATUS_NAME[statusOf(last)]);
            if (!last.open) {
                lore.add(closedLine(last));
            }
            lore.add("&7sezione: &f" + CAT_LABEL[catIndex(last.category)]);
            lore.add("&7ultimo: &f" + DATE.format(Instant.ofEpochMilli(Math.max(last.updated, last.created))));
            int un = unread(last, id, false);
            if (un > 0) {
                lore.add("&7non letti: &e" + un);
            }
            if (!last.open && last.rating == 0) {
                lore.add("&7valutazione: &6da fare");
            }
            lore.add("");
            lore.add("&eclicca per aprire la chat");
            for (int s = 36; s <= 44; s++) {
                put(h, s, pane("&fil tuo ultimo ticket &7#" + last.id, lore), "last");
            }
        }
        List<String> mine = List.of("&eclicca per aprire");
        for (int s = 47; s <= 51; s++) {
            put(h, s, pane("&bi miei ticket", mine), "list");
        }
        open(p, h);
    }

    /**
     * Testi della pagina principale (titolo, "1/1", stato/sezione/faccia/pallino dell'ultimo ticket). dx = 0 nel titolo normale,
     * 7 nello sfondo dei popup (cursore reale, titolo con topTitleDim: resta identico, solo scurito).
     */
    private void drawMain(GuiTitle g, Player p, Ticket last, int dx) {
        if (dx == 0) {
            UserProfilePowers.topTitle(plugin, g, "ticket");
        } else {
            UserProfilePowers.topTitleDim(plugin, g, "ticket");
        }
        headerNav(g, dx);
        if (last != null) {
            int st = statusOf(last);
            g.at(36 + IMG + dx, "&f" + LTICK[st], "", 28);
            tinyText(g, CAT_SHORT[catIndex(last.category)], 72 + dx, false, '', '');
            if (last.lastStaff != null) {
                drawFace(g, faceOf(last.lastStaff), 159 + dx, 105, 2);
            }
            if (unread(last, p.getUniqueId(), false) > 0) {
                g.at(23 + IMG + dx, "&f㼐", "", 10);
            }
        }
    }

    /** Pagina principale a colori pieni come sfondo dei popup (UserProfilePowers.drawDimmed la scurisce). Inventario: ticket.png. */
    private Consumer<GuiTitle> mainBg(Player p) {
        return u -> {
            u.at(-15, "&f" + IMG_MAIN, "", 186);
            drawMain(u, p, lastTicketOf(p.getUniqueId()), 7);
            UserProfilePowers.invVariant(u, UserProfilePowers.INV_LOW);
        };
    }

    /** "1/1" nella barra frecce dell'header (ticket.png = stessa barra di task.png): font tiny5, centro 94, come TaskGui. */
    private void headerNav(GuiTitle g, int dx) {
        smallTiny(g, "1/1", "minecraft:tiny5", '\uf700', '\uf710', 94 + dx, 40);
    }

    /**
     * Testo piccolo centrato su cx (pixel immagine) con un font tiny del pack: lettere, cifre e "/" (base + carattere; per le
     * cifre di tiny5 base U+F700 = cifre 0..9 e U+F70A = "/"). Accorciato finche' sta in max px: non esce mai dalla barra.
     */
    private void smallTiny(GuiTitle g, String raw, String font, char base, char shadow, int cx, int max) {
        boolean digits = base == '\uf700';
        StringBuilder sb = new StringBuilder();
        for (char ch : (raw == null ? "" : raw).toUpperCase(Locale.ROOT).toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || ch == '/') ? ch : ' ');
        }
        String text = sb.toString().replaceAll(" +", " ").trim();
        while (smallAdvance(text, digits) > max && text.length() > 1) {
            text = text.substring(0, text.length() - 1).trim();
        }
        if (text.isEmpty()) {
            return;
        }
        int st = cx - Math.max(0, smallAdvance(text, digits) - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            StringBuilder n = new StringBuilder();
            StringBuilder sh = new StringBuilder();
            for (char ch : w.toCharArray()) {
                int o = digits ? (ch == '/' ? 10 : ch - '0') : ch;
                n.append((char) (base + o));
                sh.append((char) (shadow + o));
            }
            int wa = smallAdvance(w, digits);
            g.at(st + off + 1 + IMG, GuiTitle.shadowCode(plugin) + sh, font, wa);
            g.at(st + off + IMG, "&f" + n, font, wa);
            off += wa + 4;
        }
    }

    /** Larghezza: cifre del set tiny5 (digits) tutte da 6 px; nel set lettere I e 1 da 4, "/" da 4, il resto 6. */
    private static int smallAdvance(String text, boolean digits) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            total += ch == ' ' ? 4 : digits ? 6 : (ch == 'I' || ch == '1' || ch == '/') ? 4 : 6;
        }
        return total;
    }

    private void seeFace(Player p) {
        fetchFace(p);
    }

    private void open(Player p, Holder h) {
        UUID id = p.getUniqueId();
        switching.add(id);
        try {
            p.openInventory(h.inventory);
        } finally {
            switching.remove(id);
        }
    }

    // ------------------------------------------------------------------
    //  I miei ticket (ticket-2)
    // ------------------------------------------------------------------

    private List<Ticket> listFor(UUID owner, int filter) {
        List<Ticket> out = new ArrayList<>();
        for (Ticket t : tickets.values()) {
            if (!t.owner.equals(owner)) {
                continue;
            }
            boolean okay = switch (filter) {
                case 1 -> t.open;
                case 2 -> !t.open;
                case 3 -> t.category.equals("assistenza");
                case 4 -> t.category.equals("bug");
                case 5 -> t.category.equals("report");
                case 6 -> searchMatch(t, listSearch.get(owner));
                default -> true;
            };
            if (okay) {
                out.add(t);
            }
        }
        out.sort((a, b) -> Long.compare(b.created, a.created));
        return out;
    }

    public void openList(Player p, int page, int filter) {
        restoreInventory(p);
        String search = listSearch.get(p.getUniqueId());
        if (filter >= FILTERS.length && search == null) {
            filter = 0;   // ricerca gia' tolta: si torna a "tutti"
        }
        List<Ticket> list = listFor(p.getUniqueId(), filter);
        int pages = Math.max(1, (list.size() + 20) / 21);
        page = Math.max(0, Math.min(page, pages - 1));
        Holder h = new Holder("list");
        h.page = page;
        h.pages = pages;
        h.filter = filter;

        // popup sopra la pagina principale scurita (con il titolo "TICKET" identico, solo piu' scuro): il popup non scrive
        // un suo titolo; nella barra il filtro, sotto il numero pagina (sempre, anche 1/1)
        GuiTitle g = new GuiTitle(plugin);
        UserProfilePowers.drawDimmed(plugin, g, mainBg(p));
        g.at(-15, "&f" + L_IMAGE, L_FONT, L_ADV);
        smallTiny(g, filter < FILTERS.length ? FILTERS[filter] : "cerca " + search, L_BAR_FONT_TINY3, BAR, BAR_SH, L_BAR_CX, L_BAR_MAX);
        navText(g, page + 1, pages, 96);
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());

        put(h, 1, pane("&cindietro", List.of()), "back");
        put(h, 2, pane("&cindietro", List.of()), "back");
        List<String> fl = new ArrayList<>();
        for (int i = 0; i < FILTERS.length; i++) {
            fl.add(i == filter ? "&a» " + FILTERS[i] : "&8" + FILTERS[i]);
        }
        if (search != null) {
            fl.add(filter == FILTERS.length ? "&a» cerca: " + search : "&8cerca: " + search);
        }
        fl.add("");
        fl.add("&esinistro su &8| &edestro giù &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca");
        put(h, 6, pane("&bfiltra per", fl), "filter");
        put(h, 7, pane("&bfiltra per", fl), "filter");
        put(h, 38, pane("&7pagina precedente", List.of("&7pagina: &f" + (page + 1) + "&8/&f" + pages)), "page:-1");
        put(h, 42, pane("&7pagina successiva", List.of("&7pagina: &f" + (page + 1) + "&8/&f" + pages)), "page:1");
        for (int i = 0; i < 21; i++) {
            int idx = page * 21 + i;
            if (idx >= list.size()) {
                break;
            }
            Ticket t = list.get(idx);
            List<String> lore = new ArrayList<>();
            lore.add("&7stato: &f" + STATUS_NAME[statusOf(t)]);
            if (!t.open) {
                lore.add(closedLine(t));
            }
            lore.add("&7sezione: &f" + CAT_LABEL[catIndex(t.category)]);
            lore.add("&7aperto il: &f" + DATE.format(Instant.ofEpochMilli(t.created)));
            lore.add("&7messaggi: &f" + t.msgs.size());
            lore.add("");
            lore.add("&eclicca per aprire la chat");
            put(h, 10 + (i / 7) * 9 + (i % 7), ticketItem(t, "&f#" + t.id + " &7- " + CAT_SHORT[catIndex(t.category)], lore), "open:" + t.id);
        }
        open(p, h);
    }

    /** Ricerca (shift+destro sul filtro) della lista "i miei ticket" e dei link: per player, sparisce chiudendo il popup. */
    private final Map<UUID, String> listSearch = new HashMap<>();
    private final Map<UUID, String> linkSearch = new HashMap<>();
    private static final String L_BAR_FONT_TINY3 = "minecraft:tiny3";

    /** Ticket cercato per numero ("12" o "#12") o per codice (maiuscole/minuscole uguali). */
    private static boolean searchMatch(Ticket t, String q) {
        if (q == null || q.isBlank()) {
            return false;
        }
        String s = q.trim().startsWith("#") ? q.trim().substring(1).trim() : q.trim();
        return s.equals(String.valueOf(t.id)) || (t.code != null && t.code.equalsIgnoreCase(s));
    }

    /** "chiuso da X il dd/MM/yyyy HH:mm" (sistema = chiusura automatica). */
    private static String closedLine(Ticket t) {
        String by = t.closedBy == null || t.closedBy.isBlank() ? "sistema" : t.closedBy;
        return "&7chiuso da &f" + by + " &7il &f" + (t.closedAt > 0 ? DATE_FULL.format(Instant.ofEpochMilli(t.closedAt)) : "non disponibile");
    }

    // ------------------------------------------------------------------
    //  Chat (ticket-3)
    // ------------------------------------------------------------------

    private boolean canView(Player p, Ticket t) {
        return t.owner.equals(p.getUniqueId()) || isStaff(p);
    }

    private boolean staffSide(Player p, Ticket t) {
        return isStaff(p) && !t.owner.equals(p.getUniqueId());
    }

    /** Codice univoco del ticket (6 caratteri, senza lettere che si confondono). */
    private String newCode() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        while (true) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                sb.append(alphabet.charAt(r.nextInt(alphabet.length())));
            }
            String c = sb.toString();
            boolean used = false;
            for (Ticket o : tickets.values()) {
                if (c.equals(o.code)) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                return c;
            }
        }
    }

    private List<Line> layout(Ticket t, UUID viewer, boolean staffView) {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < t.msgs.size(); i++) {
            Msg m = t.msgs.get(i);
            if (!visible(m, staffView)) {
                continue;
            }
            int side = (m.kind.equals("sys") || m.kind.equals("note")) ? 2
                    : (m.author != null && m.author.equals(viewer)) ? 1 : 0;
            String cleaned = clean(m.text);
            List<String> parts;
            int paren = m.kind.equals("sys") ? cleaned.indexOf(" (da ") : -1;
            if (paren > 0) {
                // a capo forzato prima di "(da ...)" nei messaggi di sistema
                parts = new ArrayList<>(wrap(cleaned.substring(0, paren), MAX_TEXT));
                parts.addAll(wrap(cleaned.substring(paren + 1), MAX_TEXT));
            } else {
                parts = wrap(cleaned, MAX_TEXT);
            }
            for (int k = 0; k < parts.size(); k++) {
                lines.add(new Line(i, k, parts.size(), parts.get(k), side, m));
            }
        }
        return lines;
    }

    private static char bubbleChar(int scheme, int variant, int piece) {
        return (char) (0xE100 + scheme * 64 + variant * 16 + piece);
    }

    private static final int MSG_GAP = 3;

    /** Primo rigo visibile quando l'ultimo e' end-1: si riempie dal basso, 12px a riga e 3px tra un messaggio e l'altro. */
    private static int firstVisible(List<Line> lines, int end) {
        int h = 0;
        int i = end - 1;
        while (i >= 0) {
            int need = ROW_H + (i < end - 1 && lines.get(i).msg() != lines.get(i + 1).msg() ? MSG_GAP : 0);
            if (h + need > ROWS * ROW_H) {
                break;
            }
            h += need;
            i--;
        }
        return i + 1;
    }

    /** Quanti righi stanno nella chat partendo dal primo messaggio (serve per sapere fin dove si puo salire). */
    private static int fitFromTop(List<Line> lines) {
        int h = 0;
        int n = 0;
        for (int i = 0; i < lines.size(); i++) {
            int need = ROW_H + (i > 0 && lines.get(i).msg() != lines.get(i - 1).msg() ? MSG_GAP : 0);
            if (h + need > ROWS * ROW_H) {
                break;
            }
            h += need;
            n++;
        }
        return n;
    }

    private Component chatTitle(Ticket t, Player viewer, boolean staffView, int scroll) {
        return chatTitleG(t, viewer, staffView, scroll, null, null).build();
    }

    /** Scurisce i colori del titolo (x0.6, come il telaio gia scurito dentro le immagini dei popup). */
    private static Component tint(Component c, TextColor inherited) {
        TextColor col = c.color() != null ? c.color() : inherited;
        TextColor nc = col == null ? TextColor.color(0x999999)
                : TextColor.color(col.red() * 154 / 255, col.green() * 154 / 255, col.blue() * 154 / 255);
        List<Component> kids = new ArrayList<>();
        for (Component k : c.children()) {
            kids.add(tint(k, col));
        }
        return c.color(nc).children(kids);
    }

    /** Righe di faccia non disegnate oltre questa quota (head sotto il bordo del popup), vedi popupOverChat. */
    private int dimClipTop = Integer.MAX_VALUE;
    private int dimClipX0 = Integer.MAX_VALUE;

    /** Rettangolo (x0, y0, x1, y1, pixel immagine, ombra compresa) occupato dal popup. */
    private static int[] popupRect(String image) {
        if (IMG_ITEMS.equals(image)) {
            return new int[]{24, 45, 166, 148};
        }
        if (IMG_CAT.equals(image)) {
            return new int[]{24, 63, 166, 166};
        }
        return new int[]{24, 90, 166, 152};   // conferme
    }

    /**
     * Titolo di un popup aperto dalla chat. Le immagini dei popup (ticket-4..8) sono opache e coprono tutto il telaio
     * (gia scurito), quindi il contenuto della chat va scritto DOPO il popup: barra, tag, codice, bolle e testi
     * scuriti, saltando solo quello che cadrebbe dentro il rettangolo del popup.
     * Dopo la prima immagine il cursore calcolato e' 7 px indietro rispetto a quello reale (179 contro 186):
     * la convenzione e' la stessa di newTitle, quindi le posizioni (x + IMG) restano valide.
     */
    private GuiTitle popupOverChat(Player p, Ticket t, int scroll, String image) {
        GuiTitle pop = newTitle(image);
        int[] clip = popupRect(image);
        GuiTitle c = new GuiTitle(plugin);
        c.atComponent(0, Component.empty(), pop.cursor());
        dimClipTop = clip[1];
        dimClipX0 = clip[0];
        try {
            chatTitleG(t, p, staffSide(p, t), scroll, c, clip);
        } finally {
            dimClipTop = Integer.MAX_VALUE;
            dimClipX0 = Integer.MAX_VALUE;
        }
        GuiTitle g = new GuiTitle(plugin);
        // il codice nella barra del titolo lo scrive chatTitleG dentro c: resta quello della chat, scurito con il resto.
        // Niente inventario a colori pieni: ticket-3..8 sono a tutta altezza (inventario nascosto, INV_FULL.md)
        g.atComponent(0, pop.build().append(tint(c.build(), null)), c.cursor());
        return g;
    }

    private GuiTitle chatTitleG(Ticket t, Player viewer, boolean staffView, int scroll, GuiTitle base, int[] clip) {
        String image = staffView ? IMG_CHAT : IMG_PCHAT;
        GuiTitle g = base != null ? base : newTitle(image);

        // barra in alto: stato e sezione
        int si = statusOf(t);
        int ci = 3 + catIndex(t.category);
        // etichette sempre disegnate (scurite sotto i popup, come il resto dello sfondo)
        g.at(37 + IMG, "&f" + (char) (0x3f20 + si), "", CHIP_W[si] + 1);
        g.at(37 + CHIP_W[si] + 2 + IMG, "&f" + (char) (0x3f20 + ci), "", CHIP_W[ci] + 1);
        // codice sempre: sotto un popup (clip != null) viene scurito insieme al resto (popupOverChat)
        tinyText(g, t.code, 94, true, '', '');

        List<Line> lines = layout(t, viewer.getUniqueId(), staffView);
        // faccia 2D del player nel primo slot della barra
        // la testa si disegna sempre: sotto un popup drawFace salta le righe coperte (dimClipTop/dimClipX0)
        drawFace(g, faceOf(t.owner), 15, 33, 2);
        if (!staffView && !t.open) {
            int filled = t.rating > 0 ? t.rating : (t.rating == 0 ? stars.getOrDefault(viewer.getUniqueId(), 0) : 0);
            drawStars(g, filled);
        }

        int total = lines.size();
        int end = total - scroll;
        int start = firstVisible(lines, end);
        int count = end - start;
        int[] ys = new int[count];
        int cy = ROW_Y0 + ROWS * ROW_H;
        for (int k = count - 1; k >= 0; k--) {
            if (k < count - 1 && lines.get(start + k).msg() != lines.get(start + k + 1).msg()) {
                cy -= MSG_GAP;
            }
            cy -= ROW_H;
            ys[k] = cy;
        }
        Map<Integer, Integer> maxW = new HashMap<>();
        for (Line l : lines) {
            maxW.merge(l.msg(), textWidth(l.text()), Math::max);
        }
        for (int k = 0; k < count; k++) {
            Line ln = lines.get(start + k);
            if (ln.side() == 3) {
                continue;
            }
            int yb = ys[k];
            int variant = ln.n() == 1 ? 0 : ln.idx() == 0 ? 1 : ln.idx() == ln.n() - 1 ? 3 : 2;
            int tw = Math.max(8, maxW.getOrDefault(ln.msg(), 8));
            int own = textWidth(ln.text());
            int bw = tw + 6;
            int xb = ln.side() == 1 ? VX1 - bw - 1 : ln.side() == 2 ? (VX0 + VX1) / 2 - bw / 2 : VX0 + 11;
            if (clip != null && xb + bw + 1 > clip[0] && xb < clip[2] && yb + ROW_H > clip[1] && yb < clip[3]) {
                continue;   // cadrebbe sopra il popup
            }
            StringBuilder sb = new StringBuilder();
            sb.append(bubbleChar(ln.side(), variant, 0)).append('');
            int remaining = tw;
            for (int i = 6; i >= 0; i--) {
                int w = 1 << i;
                while (remaining >= w) {
                    sb.append(bubbleChar(ln.side(), variant, 2 + i)).append('');
                    remaining -= w;
                }
            }
            sb.append(bubbleChar(ln.side(), variant, 1)).append('');
            g.atComponent(xb + IMG, glyph(sb.toString(), tk(yb), 0xFFFFFF), bw);
            // messaggi di sistema (side 2, riquadro giallo al centro): ogni riga centrata nel riquadro; gli altri a sinistra
            int tx = ln.side() == 2 ? xb + 3 + Math.max(0, tw - own) / 2 : xb + 3;
            g.atComponent(tx + IMG, glyph(ln.text(), tk(yb + 2), TEXT_RGB[ln.side()]), own);
            if (ln.side() == 0 && ln.idx() == 0) {
                drawFace(g, faceOf(ln.m().author), VX0 + 1, yb + 2, 1);
            }
        }
        return g;
    }

    public void openChat(Player p, int ticketId, int scroll) {
        Ticket t = tickets.get(ticketId);
        if (t == null || !canView(p, t)) {
            err(p, "Non trovo questo ticket: forse è stato eliminato.");
            return;
        }
        seeFace(p);
        boolean staffView = staffSide(p, t);
        UUID id = p.getUniqueId();
        List<Line> lines = layout(t, id, staffView);
        int maxScroll = Math.max(0, lines.size() - fitFromTop(lines));
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        t.read.put(id, t.msgs.size());
        chatScroll.put(id, scroll);
        linkSearch.remove(id);   // la ricerca (shift+destro) dei link vale finche' il popup dei link resta aperto

        Holder h = new Holder("chat");
        h.ticketId = ticketId;
        h.scroll = scroll;
        h.viewer = p;
        h.inventory = Bukkit.createInventory(h, SIZE, chatTitle(t, p, staffView, scroll));

        hideInventory(p);
        put(h, 8, pane("&cindietro", List.of()), "back");
        List<String> headLore = new ArrayList<>();
        if (staffView) {
            headLore.addAll(staffInfoLines(t));
            headLore.add("");
        }
        if (staffView) {
            headLore.add("&eclicca per aprire il profilo");   // il profilo lo apre solo lo staff
        }
        put(h, 0, pane("&f" + t.ownerName, headLore), staffView ? "profile" : null);
        for (int s : SLOTS_UP) {
            put(h, s, pane("&7sali", List.of("&eclicca per salire")), "scroll:1");
        }
        for (int s : SLOTS_DOWN) {
            put(h, s, pane("&7scendi", List.of("&eclicca per scendere")), "scroll:-1");
        }
        List<String> wl = t.open ? List.of("&esinistro scrivi &8| &edestro link")
                : List.of("&7stato: &cchiuso", closedLine(t), "", "&edestro per i link");
        for (int s : SLOTS_WRITE) {
            put(h, s, pane(t.open ? "&fscrivi messaggio" : "&7ticket chiuso", wl), "write");
        }
        if (staffView) {
            // funzioni dello staff: ogni icona occupa 2 slot (uno sopra e uno sotto)
            List<String> closeLore = List.of("&eclicca per chiudere");
            placeBottom(h, p, 0, pane("&cchiudi ticket", closeLore), t.open ? "closeticket" : null);
            placeBottom(h, p, 1, pane("&dcambia sezione", List.of("&7sezione: &f" + CAT_LABEL[catIndex(t.category)], "", "&eclicca per scegliere")), "cat");
            placeBottom(h, p, 2, pane("&6tagga staffer", List.of("&eclicca per scegliere")), "tag");
            for (int i = 0; i < CANNED.length; i++) {
                String key = CANNED[i];
                List<String> lore = new ArrayList<>();
                lore.add("&7messaggio: &f" + fillCanned(key, t, p.getUniqueId()));
                if (key.equals("chiusura")) {
                    lore.add("&7chiusura auto: &f" + autoCloseHours() + "h");
                }
                lore.add("");
                lore.add("&eclicca per inviare");
                placeBottom(h, p, 3 + i, pane(cannedName(key), lore), t.open ? "canned:" + key : null);
            }
        } else {
            playerFunctions(h, p, t);
        }
        open(p, h);
    }

    /** Parte bassa della chat del player (ticket-7): lucchetto, 5 stelle, spunta verde. */
    private void playerFunctions(Holder h, Player p, Ticket t) {
        boolean pending = !t.open && t.rating == 0 && t.owner.equals(p.getUniqueId());
        int sel = stars.getOrDefault(p.getUniqueId(), 0);

        List<String> lockLore = t.open
                ? List.of("&7dopo: &fvaluti da 1 a 5", "", "&eclicca per chiudere")
                : List.of("&7stato: &cchiuso", closedLine(t));
        ItemStack lock = pane(t.open ? "&cchiudi ticket" : "&7ticket chiuso", lockLore);
        for (int s : new int[]{63, 64, 72, 73}) {
            put(h, s, lock, t.open ? "closeticket" : null);
        }
        for (int k = 0; k < 5; k++) {
            ItemStack star;
            if (pending) {
                star = pane("&e" + (k + 1) + (k == 0 ? " stella" : " stelle"),
                        List.of("&eclicca per scegliere"));
            } else if (t.open) {
                star = pane("&7valutazione", List.of("&7stato: &8dopo la chiusura"));
            } else if (t.rating > 0) {
                star = pane("&7valutazione: &e" + t.rating + " su 5", List.of(t.ratedAuto ? "&7voto: &fautomatico" : "&7voto: &adato"));
            } else {
                star = pane("&7valutazione", List.of("&7stato: &8non richiesta"));
            }
            String action = pending ? "star:" + k : null;
            put(h, 66 + k, star, action);
            put(h, 75 + k, star, action);
        }
        ItemStack check;
        if (pending) {
            check = pane("&aconferma valutazione", sel > 0
                    ? List.of("&7stelle: &e" + sel + "&8/&e5", "", "&eclicca per confermare")
                    : List.of("&7stelle: &cnessuna"));
        } else {
            check = pane("&7valutazione", List.of(t.open ? "&7stato: &8dopo la chiusura" : "&7stato: &agià valutato"));
        }
        for (int s : new int[]{71, 80}) {
            put(h, s, check, pending ? "rate" : null);
        }
    }

    private void placeBottom(Holder h, Player p, int col, ItemStack stack, String action) {
        put(h, 63 + col, stack, action);
        put(h, 72 + col, stack, action);
        putBottom(p, 63 + col, stack);
        putBottom(p, 72 + col, stack);
    }

    /** Aggiorna al volo la chat aperta da questo player (messaggio nuovo o ticket chiuso). */
    private void refreshChat(Player p, Ticket t) {
        InventoryView view = p.getOpenInventory();
        if (view.getTopInventory().getHolder() instanceof Holder h && h.kind.equals("chat") && h.ticketId == t.id) {
            openChat(p, t.id, h.scroll);
        }
    }

    // ------------------------------------------------------------------
    //  Creare, scrivere, chiudere
    // ------------------------------------------------------------------

    private void createTicket(Player p, String cat, String text) {
        Ticket pend = pendingRating(p.getUniqueId());
        if (pend != null) {
            err(p, "Prima di aprire un nuovo ticket devi valutare il ticket #" + pend.id);
            openChat(p, pend.id, 0);
            return;
        }
        if (openTicketOf(p.getUniqueId()) != null) {
            err(p, "Non puoi aprire un nuovo ticket: ne hai già uno aperto. Chiudilo prima.");
            return;
        }
        String msg = clean(text);
        if (msg.isEmpty()) {
            err(p, "Non ho inviato niente: il messaggio è vuoto.");
            return;
        }
        Ticket t = new Ticket();
        t.id = nextId++;
        t.code = newCode();
        t.owner = p.getUniqueId();
        t.ownerName = p.getName();
        t.category = cat;
        t.created = System.currentTimeMillis();
        t.updated = t.created;
        tickets.put(t.id, t);
        addMsg(t, p, false, "sys", "Ticket aperto: " + CAT_LABEL[catIndex(cat)], false);
        addMsg(t, p, false, "msg", msg, false);
        plugin.getMovements().record(p.getUniqueId(), MovementLog.Type.TICKET, "Ha creato il ticket #" + t.id);
        save();
        ok(p, "ticket #" + t.id + " aperto, lo staff ti risponderà appena possibile");
        Component alert = plugin.color("&6[ticket] &fnuovo ticket &e#" + t.id + " &7(" + CAT_SHORT[catIndex(cat)] + ") di &f" + p.getName() + " &7- clicca per aprirlo")
                .clickEvent(ClickEvent.runCommand("/ticket " + t.id));
        for (Player s : Bukkit.getOnlinePlayers()) {
            if (isStaff(s) && !s.equals(p)) {
                s.sendMessage(alert);
                plugin.playConfiguredSound(s.getLocation(), "message-sounds.success");
            }
        }
        openChat(p, t.id, 0);
    }

    private Msg addMsg(Ticket t, Player author, boolean staff, String kind, String text, boolean notify) {
        Msg m = new Msg();
        m.author = author == null ? null : author.getUniqueId();
        m.name = author == null ? "sistema" : author.getName();
        m.staff = staff;
        m.text = text;
        m.time = System.currentTimeMillis();
        m.kind = kind;
        t.msgs.add(m);
        t.updated = m.time;
        if (author != null) {
            t.read.put(author.getUniqueId(), t.msgs.size());
        }
        if (notify) {
            save();
            deliver(t, m);
        }
        return m;
    }

    /** Avvisa chi deve sapere del messaggio e aggiorna al volo le chat aperte. */
    private void deliver(Ticket t, Msg m) {
        Set<UUID> recipients = new LinkedHashSet<>();
        recipients.add(t.owner);
        recipients.addAll(t.staff);
        for (Player pl : Bukkit.getOnlinePlayers()) {
            InventoryView view = pl.getOpenInventory();
            boolean viewing = view.getTopInventory().getHolder() instanceof Holder h && h.kind.equals("chat") && h.ticketId == t.id;
            boolean isAuthor = m.author != null && m.author.equals(pl.getUniqueId());
            if (viewing) {
                if (m.kind.equals("note") && !isStaff(pl)) {
                    continue;
                }
                refreshChat(pl, t);
                continue;
            }
            if (isAuthor || !recipients.contains(pl.getUniqueId())) {
                continue;
            }
            if (m.kind.equals("note") && t.owner.equals(pl.getUniqueId())) {
                continue;
            }
            Component alert = plugin.color("&6[ticket] &fnuovo messaggio nel ticket &e#" + t.id + " &7- clicca per aprirlo")
                    .clickEvent(ClickEvent.runCommand("/ticket " + t.id));
            pl.sendMessage(alert);
            plugin.playConfiguredSound(pl.getLocation(), "message-sounds.success");
        }
    }

    private boolean postMessage(Player p, Ticket t, String text, String kind) {
        if (!t.open) {
            err(p, "Non puoi scrivere: il ticket è chiuso.");
            return false;
        }
        String msg = clean(text);
        if (msg.isEmpty()) {
            err(p, "Non ho inviato niente: il messaggio è vuoto.");
            return false;
        }
        boolean staff = staffSide(p, t);
        UUID id = p.getUniqueId();
        if (staff) {
            if (!t.staff.contains(id)) {
                if (staffOpenCount(id) >= maxStaffOpen()) {
                    err(p, " Non puoi prenderne altri: hai già " + maxStaffOpen() + " ticket aperti. Chiudine uno prima.");
                    return false;
                }
                t.staff.add(id);
            }
            t.lastStaff = id;
            t.lastStaffName = p.getName();
            if (!kind.equals("note")) {
                t.repliers.putIfAbsent(id, p.getName());
            }
        } else {
            t.autoClose = 0;
        }
        addMsg(t, p, staff, kind, msg, true);
        plugin.getMovements().record(id, staff ? MovementLog.Type.STAFF : MovementLog.Type.TICKET,
                (staff ? "Ha risposto al ticket #" : "Ha scritto nel ticket #") + t.id);
        return true;
    }

    private void sendCanned(Player p, Ticket t, String key) {
        if (!t.open) {
            err(p, "Non puoi scrivere: il ticket è chiuso.");
            return;
        }
        long before = t.autoClose;
        if (key.equals("chiusura")) {
            t.autoClose = System.currentTimeMillis() + autoCloseHours() * 3600_000L;
        }
        if (!postMessage(p, t, fillCanned(key, t, p.getUniqueId()), "canned")) {
            t.autoClose = before;
            return;
        }
        save();
        if (key.equals("prove")) {
            Player owner = Bukkit.getPlayer(t.owner);
            if (owner != null) {
                owner.sendMessage(plugin.color("&6[ticket] &fPer il ticket &e#" + t.id + " &fservono delle prove. ")
                        .append(plugin.color("&b&n[apri imgur]").clickEvent(ClickEvent.openUrl("https://imgur.com/upload"))));
            }
        }
    }

    private void closeTicket(Ticket t, Player by, String name, boolean auto) {
        if (!t.open) {
            return;
        }
        t.open = false;
        t.closedAt = System.currentTimeMillis();
        t.closedBy = name;
        t.closedByUuid = by == null ? null : by.getUniqueId();
        t.autoClose = 0;
        t.rating = 0;
        t.ratedAuto = false;
        t.rateDeadline = t.closedAt + rateHours() * 3600_000L;
        reminded.remove(t.id);
        String text = auto ? "Ticket chiuso in automatico: nessuna risposta entro " + autoCloseHours() + " ore"
                : "Ticket chiuso da " + name;
        Msg m = addMsg(t, by, false, "sys", text, false);
        m.name = name;
        if (by != null) {
            plugin.getMovements().record(by.getUniqueId(), by.getUniqueId().equals(t.owner) ? MovementLog.Type.TICKET : MovementLog.Type.STAFF,
                    "Ha chiuso il ticket #" + t.id);
        }
        save();
        Player owner = Bukkit.getPlayer(t.owner);
        if (owner != null) {
            if (by == null || !by.getUniqueId().equals(owner.getUniqueId())) {
                owner.sendMessage(plugin.color("&6[ticket] &fIl tuo ticket &e#" + t.id + " &fè stato chiuso."));
            }
            notifyRate(owner, t);
        }
        for (Player pl : Bukkit.getOnlinePlayers()) {
            refreshChat(pl, t);
        }
    }

    /** Conferma (ticket-6 per lo staff, ticket-8 per il player): what = close oppure rate. */
    /**
     * Conferma (what = close oppure rate) col pannello standard di UserProfilePowers.confirmOver: descrizione specifica,
     * pulsanti CONFERMA/ANNULLA, si riapre se chiusa con ESC. Sotto c'e' la chat a colori pieni (codice nella barra in alto,
     * bolle, testa), scurita da confirmOver. L'inventario resta nascosto (switching: la chiusura della chat non lo ridà).
     */
    private void openConfirm(Player p, Ticket t, String what, int scroll) {
        UUID id = p.getUniqueId();
        if (confirmOpen.contains(id)) {
            return;   // doppio click su CHIUDI / VALUTA: la conferma e' gia' aperta (o sta per aprirsi), non se ne apre una seconda
        }
        boolean staffView = staffSide(p, t);
        int n = stars.getOrDefault(id, 0);
        String text = what.equals("close")
                ? "Chiudere il ticket #" + t.id + "? " + (staffView ? "Il player dovrà dare le stelle." : "Dopo dai le stelle allo staff.")
                : "Dare " + n + (n == 1 ? " stella" : " stelle") + " al ticket #" + t.id + "? Il voto non si cambia.";
        Consumer<GuiTitle> under = u -> {
            u.at(-15, "&f" + (staffView ? IMG_CHAT : IMG_PCHAT), "", 186);
            u.atComponent(u.cursor(), Component.empty(), -7);   // convenzione IMG = -22 di chatTitleG
            chatTitleG(t, p, staffView, scroll, u, null);
            u.atComponent(u.cursor(), Component.empty(), 7);    // di nuovo cursore reale, come vuole confirmOver
            UserProfilePowers.invVariant(u, UserProfilePowers.INV_NONE);   // ticket-3 e' a tutta altezza
        };
        // La conferma si apre al tick dopo il click (come TicketStaffGui / TaskGui): aprire una GUI dentro l'InventoryClickEvent
        // di un'altra lasciava il client con i pulsanti che non rispondevano (ne conferma ne annulla).
        confirmOpen.add(id);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) {
                confirmOpen.remove(id);
                return;
            }
            hideInventory(p);
            switching.add(id);
            try {
                plugin.getProfileUi().confirmOver(p, text, under, () -> {
                    // CONFERMA: qualunque cosa succeda si torna alla chat (mai un popup morto a schermo)
                    confirmOpen.remove(id);
                    try {
                        if (what.equals("close")) {
                            if (t.open) {
                                closeTicket(t, p, p.getName(), false);
                            } else {
                                err(p, "il ticket #" + t.id + " è già stato chiuso");
                            }
                        } else if (t.open || t.rating != 0) {
                            err(p, "il ticket #" + t.id + " non si può più valutare");
                        } else {
                            rateTicket(p, t, stars.getOrDefault(id, 0));
                        }
                    } catch (RuntimeException ex) {
                        plugin.getLogger().warning("[Tickets] conferma " + what + " ticket #" + t.id + ": " + ex);
                    } finally {
                        openChat(p, t.id, 0);
                    }
                }, () -> {
                    // ANNULLA: si torna alla chat dov'era
                    confirmOpen.remove(id);
                    openChat(p, t.id, scroll);
                });
            } catch (RuntimeException ex) {
                // la conferma non si e' potuta aprire: l'inventario torna al player e la chat resta com'era
                plugin.getLogger().warning("[Tickets] conferma " + what + " ticket #" + t.id + " non aperta: " + ex);
                confirmOpen.remove(id);
                openChat(p, t.id, scroll);
            } finally {
                switching.remove(id);
            }
        });
    }

    // ------------------------------------------------------------------
    //  Cambia sezione e tagga staffer (solo staff)
    // ------------------------------------------------------------------

    private void openCategory(Player p, Ticket t) {
        Holder h = new Holder("cat");
        h.ticketId = t.id;
        h.viewer = p;
        GuiTitle g = popupOverChat(p, t, chatScroll.getOrDefault(p.getUniqueId(), 0), IMG_CAT);
        smallTiny(g, "sezione", CAT_BAR_FONT, BAR, BAR_SH, POPUP_CX, BAR_MAX);   // barra descrittiva (interno 64..125)
        PageNum.draw(plugin, g, "1/1", POPUP_CX, IMG, CAT_NAV_FONT);            // una sola pagina: sempre 1/1
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());
        hideInventory(p);
        put(h, 19, pane("&cindietro", List.of()), "chat");
        put(h, 25, pane("&6filtro", List.of("&7sezione: &f" + CAT_LABEL[catIndex(t.category)])), null);
        int[][] cols = {{1, 2}, {3, 4, 5}, {6, 7}};
        for (int i = 0; i < 3; i++) {
            boolean cur = CATS[i].equals(t.category);
            for (int r = 3; r <= 5; r++) {
                for (int c : cols[i]) {
                    put(h, r * 9 + c, pane((cur ? "&a" : "&f") + CAT_LABEL[i],
                            List.of(cur ? "&7stato: &aattuale" : "&eclicca per spostare qui")), cur ? null : "setcat:" + CATS[i]);
                }
            }
        }
        open(p, h);
    }

    private static int gridSlot(int i) {
        return 19 + (i / 7) * 9 + (i % 7);
    }

    /** Popup ticket-5: X (slot 10), i (16), griglia 7x3, frecce (47 e 51), barra del titolo e numero pagina. */
    private Holder popup(Player p, String kind, int ticketId, String bar, int page, int pages, String backAction,
                         String backName, List<String> info, boolean hide, String bg) {
        Holder h = new Holder(kind);
        h.ticketId = ticketId;
        h.page = page;
        h.pages = pages;
        h.viewer = p;
        Ticket chatTicket = ticketId > 0 ? tickets.get(ticketId) : null;
        GuiTitle g = chatTicket != null && bg != null
                ? popupOverChat(p, chatTicket, chatScroll.getOrDefault(p.getUniqueId(), 0), IMG_ITEMS)
                : popupTitle(bg, IMG_ITEMS);
        if (chatTicket == null || bg == null) {
            // sotto c'e' la GUI ticket senza chat (es. lista staff da comando): nella barra in alto resta il suo nome,
            // scurito come lo sfondo (ticket-5 e' opaco e lo copre, quindi si scrive dopo); il popup non scrive il suo.
            // Inventario: ticket-5 e' a tutta altezza (inventario nascosto), niente inv_full.
            GuiTitle under = new GuiTitle(plugin);
            UserProfilePowers.topTitle(plugin, under, "ticket");
            g.atComponent(0, tint(under.build(), null), under.cursor());
        }
        tinyText(g, bar, POPUP_CX, true, BAR, BAR_SH);
        navText(g, page + 1, pages, POPUP_CX, NAV2, NAV2_SH);   // sempre, anche 1/1
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());
        if (hide) {
            hideInventory(p);
        } else {
            restoreInventory(p);
        }
        put(h, 10, pane(backName, List.of()), backAction);
        put(h, 11, pane(backName, List.of()), backAction);   // la X disegnata sborda sullo slot accanto
        put(h, 47, pane("&7pagina precedente", List.of()), "page:-1");
        put(h, 51, pane("&7pagina successiva", List.of()), "page:1");
        return h;
    }

    private void setCategory(Player p, Ticket t, String cat) {
        if (!t.open || t.category.equals(cat)) {
            openChat(p, t.id, 0);
            return;
        }
        t.category = cat;
        addMsg(t, p, false, "sys", "Sezione cambiata in: " + CAT_LABEL[catIndex(cat)] + " (da " + p.getName() + ")", true);
        openChat(p, t.id, 0);
    }

    private static final java.util.regex.Pattern URL = java.util.regex.Pattern.compile("https?://[^\\s]+");

    private static final String[] LINK_FILTERS = {"tutti", "mandati dal player", "mandati dallo staff"};

    /** Filtri della lista staff, nell'ordine della lore (click sinistro = su, destro = giu). */
    private static final List<String> STAFF_MODES = List.of("open", "mine", "closed");

    private void openLinks(Player p, Ticket t, int page) {
        openLinks(p, t, page, 0);
    }

    private void openLinks(Player p, Ticket t, int page, int filter) {
        boolean staffView = staffSide(p, t);
        java.util.LinkedHashSet<String> found = new java.util.LinkedHashSet<>();
        for (Msg m : t.msgs) {
            if (!visible(m, staffView)) {
                continue;
            }
            boolean system = m.kind.equals("sys");
            if (filter == 1 && (m.staff || system)) {
                continue;
            }
            if (filter == 2 && (!m.staff || system)) {
                continue;
            }
            String q = filter == LINK_FILTERS.length ? linkSearch.get(p.getUniqueId()) : null;
            java.util.regex.Matcher mt = URL.matcher(m.text);
            while (mt.find()) {
                if (q == null || mt.group().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))) {
                    found.add(mt.group());
                }
            }
        }
        List<String> all = new ArrayList<>(found);
        int pages = Math.max(1, (all.size() + 20) / 21);
        page = Math.max(0, Math.min(page, pages - 1));
        Holder h = popup(p, "links", t.id, "link", page, pages, "chat", "&cindietro",
                List.of("&7link: &f" + all.size()), true, staffView ? IMG_CHAT : IMG_PCHAT);
        h.links = all;
        h.filter = filter;
        List<String> fl = new ArrayList<>();
        for (int i = 0; i < LINK_FILTERS.length; i++) {
            fl.add(i == filter ? "&a» " + LINK_FILTERS[i] : "&8" + LINK_FILTERS[i]);
        }
        String ls = linkSearch.get(p.getUniqueId());
        if (ls != null) {
            fl.add(filter == LINK_FILTERS.length ? "&a» cerca: " + ls : "&8cerca: " + ls);
        }
        fl.add("");
        fl.add("&esinistro su &8| &edestro giù &8| &f" + KeyIcons.SHIFT_RIGHT + "&e cerca");
        put(h, 16, pane("&bfiltra per", fl), "linkfilter");
        for (int i = 0; i < 21; i++) {
            int idx = page * 21 + i;
            if (idx >= all.size()) {
                break;
            }
            String url = all.get(idx);
            List<String> lore = new ArrayList<>();
            for (int k = 0; k < url.length(); k += 28) {
                lore.add("&7" + url.substring(k, Math.min(url.length(), k + 28)).replace('&', ' '));
            }
            lore.add("");
            lore.add("&eclicca per aprire");
            put(h, gridSlot(i), linkItem("&blink &7#" + (idx + 1), lore), "openlink:" + idx);
        }
        open(p, h);
    }

    private void openTag(Player p, Ticket t, int page) {
        openTag(p, t, page, 0);
    }

    /** Tutti gli staffer (online e offline, sospesi esclusi) taggabili in questo ticket, ordinati per ruolo. */
    private List<UUID> tagCandidates(Player p, Ticket t, int filter, List<String> filterIds) {
        StaffRoles sr = plugin.getStaffRoles();
        java.util.LinkedHashSet<UUID> all = new java.util.LinkedHashSet<>();
        if (sr != null) {
            all.addAll(sr.knownStaff());
        }
        all.addAll(staffSeen.keySet());
        for (Player on : Bukkit.getOnlinePlayers()) {
            all.add(on.getUniqueId());
        }
        Map<UUID, Integer> rank = new HashMap<>();
        List<UUID> cand = new ArrayList<>();
        for (UUID u : all) {
            if (u.equals(p.getUniqueId()) || t.staff.contains(u) || u.equals(t.owner)) {
                continue;
            }
            if (plugin.getStaffDiscipline() != null && plugin.getStaffDiscipline().isSuspended(u)) {
                continue;   // sospeso = non staff
            }
            List<String> roles = sr == null ? List.of() : sr.rolesOf(u);
            Player on = Bukkit.getPlayer(u);
            if (roles.isEmpty()) {
                // senza ruolo del plugin: resta chi e' OP online o chi e' stato visto come staff da permessi esterni
                boolean external = on != null ? isStaff(on) : (staffSeen.containsKey(u) && (sr == null || !sr.knownStaff().contains(u)));
                if (!external || filter > 0) {
                    continue;
                }
            } else if (filter > 0 && !roles.contains(filterIds.get(filter - 1))) {
                continue;
            }
            if (staffName(u) == null) {
                continue;
            }
            rank.put(u, roles.isEmpty() || sr == null ? -1 : sr.rankOf(roles.get(0)));
            cand.add(u);
        }
        cand.sort((x, y) -> {
            int c = Integer.compare(rank.get(y), rank.get(x));
            return c != 0 ? c : staffName(x).compareToIgnoreCase(staffName(y));
        });
        return cand;
    }

    private String staffName(UUID u) {
        String n = staffSeen.get(u);
        if (n == null) {
            Player on = Bukkit.getPlayer(u);
            n = on != null ? on.getName() : Bukkit.getOfflinePlayer(u).getName();
        }
        return n;
    }

    private void openTag(Player p, Ticket t, int page, int filter) {
        StaffRoles sr = plugin.getStaffRoles();
        List<String> filterIds = sr == null ? List.of() : sr.filterRoleIds();
        filter = Math.floorMod(filter, filterIds.size() + 1);
        List<UUID> cand = tagCandidates(p, t, filter, filterIds);
        int pages = Math.max(1, (cand.size() + 20) / 21);
        page = Math.max(0, Math.min(page, pages - 1));
        String fname = filter == 0 ? "tutti" : sr.filterLabel(filterIds.get(filter - 1));
        Holder h = popup(p, "tag", t.id, "tag staff: " + fname.toLowerCase(Locale.ROOT), page, pages, "chat", "&cindietro",
                List.of(), true, IMG_CHAT);
        h.filter = filter;
        List<String> fl = new ArrayList<>();
        fl.add(filter == 0 ? "&a» tutti" : "&8tutti");
        for (int i = 0; i < filterIds.size(); i++) {
            fl.add(i + 1 == filter ? "&a» " + sr.filterLabel(filterIds.get(i)) : "&8" + sr.filterLabel(filterIds.get(i)));
        }
        fl.add("");
        fl.add("&esinistro su &8| &edestro giù");
        put(h, 16, pane("&bfiltra per", fl), "tagfilter");
        for (int i = 0; i < 21; i++) {
            int idx = page * 21 + i;
            if (idx >= cand.size()) {
                break;
            }
            UUID u = cand.get(idx);
            int cnt = staffOpenCount(u);
            boolean full = cnt >= maxStaffOpen();
            List<String> rl = new ArrayList<>();
            if (sr != null) {
                for (String r : sr.rolesOf(u)) {
                    rl.add(sr.filterLabel(r));
                }
            }
            String ruolo = "&7ruolo: &f" + (rl.isEmpty() ? "staff" : String.join("&7, &f", rl));
            String stato = Bukkit.getPlayer(u) != null ? "&7stato: &aonline" : "&7stato: &8offline";
            // testa 2D piatta (item_model del pack, come StaffBoard/UserProfileGui), non il PLAYER_HEAD 3D
            ItemStack head = Heads.head2d(u, false, plugin.text((full ? "&c" : "&f") + staffName(u)),
                    loreComponents(full ? List.of(ruolo, "&7ticket: &f" + cnt + "&8/&f" + maxStaffOpen(), stato, "&7posti: &cpieno")
                            : List.of(ruolo, "&7ticket: &f" + cnt + "&8/&f" + maxStaffOpen(), stato, "",
                                    "&7lo tagghi nel ticket e gli arriva una notifica con il tuo messaggio", "&eclicca per taggarlo e scrivere il messaggio")));
            ItemMeta hm = head.getItemMeta();
            if (hm != null) {
                LoreWrap.fix(hm);   // lore a capo, nome non troppo lungo
                head.setItemMeta(hm);
            }
            put(h, gridSlot(i), head, full ? "deny" : "tagpick:" + u);
            final int fPage = page;
            final int fFilter = filter;
            Heads.whenReady(u, () -> {
                if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() instanceof Holder oh
                        && "tag".equals(oh.kind) && oh.ticketId == t.id) {
                    openTag(p, t, fPage, fFilter);
                }
            });
        }
        open(p, h);
    }

    /** Notifica che riceve lo staffer taggato (usata anche da /adminmania ticket tagme, identica). */
    private void sendTagNotice(Player tp, String by, int ticketId, String note) {
        tp.sendMessage(plugin.color("&6[ticket] &f" + by + " ti ha taggato nel ticket &e#" + ticketId + "&f: &7" + clean(note))
                .clickEvent(ClickEvent.runCommand("/ticket " + ticketId)));
        plugin.playConfiguredSound(tp.getLocation(), "message-sounds.success");
    }

    private void doTag(Player p, Ticket t, UUID target, String note) {
        if (!t.open) {
            return;
        }
        if (staffOpenCount(target) >= maxStaffOpen()) {
            err(p, "quello staffer ha già " + maxStaffOpen() + " ticket aperti");
            openChat(p, t.id, 0);
            return;
        }
        String name = staffName(target) == null ? "staffer" : staffName(target);
        t.staff.add(target);
        t.staff.add(p.getUniqueId());
        addMsg(t, p, false, "note", p.getName() + " ha taggato " + name + ": " + clean(note), false);
        save();
        Player tp = Bukkit.getPlayer(target);
        if (tp != null) {
            sendTagNotice(tp, p.getName(), t.id, note);
        }
        ok(p, "hai taggato " + name + ": entra nel ticket e riceve questa notifica (se e offline la vede nel ticket)");
        for (Player pl : Bukkit.getOnlinePlayers()) {
            refreshChat(pl, t);
        }
        openChat(p, t.id, 0);
    }

    // ------------------------------------------------------------------
    //  Liste dello staff (senza texture)
    // ------------------------------------------------------------------

    public void openStaffList(Player p, String mode, int page) {
        List<Ticket> list = new ArrayList<>();
        UUID me = p.getUniqueId();
        for (Ticket t : tickets.values()) {
            boolean okay = switch (mode) {
                case "mine" -> t.open && t.staff.contains(me);
                case "closed" -> !t.open && me.equals(t.closedByUuid);
                default -> t.open;
            };
            if (okay) {
                list.add(t);
            }
        }
        list.sort((a, b) -> Long.compare(b.updated, a.updated));
        int pages = Math.max(1, (list.size() + 20) / 21);
        page = Math.max(0, Math.min(page, pages - 1));
        String bar = switch (mode) {
            case "mine" -> "tuoi";
            case "closed" -> "chiusi";
            default -> "aperti";
        };
        Holder h = popup(p, "stafflist", 0, bar, page, pages, "close", "&cchiudi",
                List.of("&7ticket: &f" + list.size(), "&7massimo tuoi: &f" + maxStaffOpen()), true, IMG_CHAT);
        h.mode = mode;
        List<String> modes = List.of(
                (mode.equals("open") ? "&a» " : "&8") + "tutti gli aperti",
                (mode.equals("mine") ? "&a» " : "&8") + "i tuoi aperti",
                (mode.equals("closed") ? "&a» " : "&8") + "chiusi da te", "",
                "&esinistro su &8| &edestro giù");
        for (int s = 12; s <= 16; s++) {
            put(h, s, pane("&bfiltra per", modes), "mode");
        }
        for (int i = 0; i < 21; i++) {
            int idx = page * 21 + i;
            if (idx >= list.size()) {
                break;
            }
            Ticket t = list.get(idx);
            int st = statusOf(t);
            List<String> lore = new ArrayList<>();
            lore.add("&7player: &f" + t.ownerName);
            lore.add("&7sezione: &f" + CAT_LABEL[catIndex(t.category)]);
            lore.add("&7stato: &f" + STATUS_NAME[st]);
            lore.add("&7ultimo: &f" + DATE.format(Instant.ofEpochMilli(t.updated)));
            if (!t.staff.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (UUID u : t.staff) {
                    if (sb.length() > 0) {
                        sb.append(", ");
                    }
                    sb.append(staffSeen.getOrDefault(u, "?"));
                }
                lore.add("&7staff: &f" + sb);
            }
            lore.addAll(staffInfoLines(t));
            int un = unread(t, me, true);
            if (un > 0) {
                lore.add("&7non letti: &e" + un);
            }
            lore.add("");
            lore.add("&eclicca per aprire");
            put(h, gridSlot(i), ticketItem(t, "&f#" + t.id + " &7- " + CAT_SHORT[catIndex(t.category)], lore), "open:" + t.id);
        }
        open(p, h);
    }

    // ------------------------------------------------------------------
    //  Scrivere: incudine classica o chat
    // ------------------------------------------------------------------

    private void askText(Player p, String title, String chatHint, Consumer<String> onSend, Runnable onCancel) {
        restoreInventory(p);
        UUID id = p.getUniqueId();
        AnvilSession s = new AnvilSession();
        s.onSend = onSend;
        s.onCancel = onCancel;
        int anvilDx = Ondata5Glyphs.ANVIL_SHIFT != null ? Ondata5Glyphs.ANVIL_SHIFT : plugin.getConfig().getInt("tickets.anvil-shift", -52);
        GuiTitle at;
        if (Ondata5Glyphs.ANVIL_IMAGE != null) {
            at = new GuiTitle(plugin);   // ONDATA 5 M: font anvil5, adv dichiarato 176 (reale 183)
            at.at(-15 + anvilDx, "&f" + Ondata5Glyphs.ANVIL_IMAGE, Ondata5Glyphs.ANVIL_FONT, Ondata5Glyphs.ANVIL_ADV);
        } else {
            at = newTitle(IMG_ANVIL, anvilDx);
        }
        AnvilView view = MenuType.ANVIL.builder().title(at.build()).build(p);
        s.view = view;
        // oggetti invisibili: l'immagine dell'incudine disegna le icone (casa, scambio, invia)
        view.setItem(0, pane("ANNULLA", List.of("&eclicca per tornare indietro")));   // ONDATA 5 M
        view.setItem(1, pane("&escrivi in chat",
                List.of("&7annulla: &fscrivi annulla", "", "&eclicca per scrivere in chat")));
        anvils.put(id, s);
        switching.add(id);
        try {
            p.openInventory(view);
        } finally {
            switching.remove(id);
        }
        // descrizione: actionbar sempre, bossbar+chat se c'e un testo esteso
        plugin.feedback(p, "warning", null, title, false);
        if (chatHint != null && !chatHint.isEmpty()) {
            GuiMsg.send(plugin, p, chatHint);
        }
    }

    private void finishAnvil(Player p, AnvilSession s, String text) {
        s.done = true;
        p.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> s.onSend.accept(text));
    }

    private void anvilToChat(Player p, AnvilSession s) {
        s.done = true;
        UUID id = p.getUniqueId();
        p.closeInventory();
        ChatInput ci = new ChatInput();
        ci.onSend = s.onSend;
        ci.onCancel = s.onCancel;
        awaiting.put(id, ci);
        p.sendMessage(plugin.color("&6[ticket] &fScrivi il messaggio qui in chat, oppure scrivi &eannulla&f per annullare."));
    }

    @EventHandler
    public void onPrepare(PrepareAnvilEvent event) {
        if (!(event.getView().getPlayer() instanceof Player p)) {
            return;
        }
        AnvilSession s = anvils.get(p.getUniqueId());
        if (s == null || event.getView().getTopInventory() != s.view.getTopInventory()) {
            return;
        }
        AnvilView av = (AnvilView) event.getView();
        String txt = av.getRenameText();
        s.text = txt == null || txt.equals("ANNULLA") ? "" : txt;   // "ANNULLA" = nome del pulsante, non un testo
        event.setResult(pane("&aINVIA", List.of("&7" + clean(s.text), "", "&eclicca per inviare il messaggio e confermare")));
        av.setRepairCost(0);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player p = event.getPlayer();
        ChatInput ci = awaiting.get(p.getUniqueId());
        if (ci == null) {
            return;
        }
        event.setCancelled(true);
        awaiting.remove(p.getUniqueId());
        String msg = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (msg.equalsIgnoreCase("annulla")) {
                p.sendMessage(plugin.color("&7annullato"));
                ci.onCancel.run();
            } else {
                ci.onSend.accept(msg);
            }
        });
    }

    // ------------------------------------------------------------------
    //  Click, trascinamento, chiusura
    // ------------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) {
            return;
        }
        AnvilSession s = anvils.get(p.getUniqueId());
        if (s != null && event.getView().getTopInventory() == s.view.getTopInventory()) {
            event.setCancelled(true);
            if (event.getRawSlot() == 2) {
                String txt = clean("ANNULLA".equals(s.view.getRenameText()) ? "" : s.view.getRenameText());
                if (txt.isEmpty()) {
                    err(p, "Prima scrivi il messaggio, poi invialo.");
                    return;
                }
                GuiSound.click(plugin, p);
                finishAnvil(p, s, txt);
            } else if (event.getRawSlot() == 1) {
                GuiSound.click(plugin, p);
                anvilToChat(p, s);
            } else if (event.getRawSlot() == 0) {
                GuiSound.click(plugin, p);
                s.done = true;
                p.closeInventory();
                Bukkit.getScheduler().runTask(plugin, () -> s.onCancel.run());
            }
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        event.setCancelled(true);
        String action = h.actions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        if (action.equals("deny")) {
            plugin.playConfiguredSound(p.getLocation(), "rewards-gui.sounds.error");
            return;
        }
        GuiSound.click(plugin, p);
        if (action.equals("write") && event.isRightClick()) {
            action = "links";
        }
        if ((action.equals("filter") || action.equals("linkfilter"))
                && event.getClick() == ClickType.SHIFT_RIGHT) {
            handle(p, h, action.equals("filter") ? "search:list" : "search:links");   // shift+destro sul filtro = cerca
            return;
        }
        if (action.equals("filter") || action.equals("linkfilter") || action.equals("tagfilter") || action.equals("mode")) {
            // filtri: click sinistro = voce sopra, click destro = voce sotto (gli altri click non fanno niente)
            if (!event.isLeftClick() && !event.isRightClick()) {
                return;
            }
            action = action + ":" + (event.isRightClick() ? 1 : -1);
        }
        handle(p, h, action);
    }

    private void handle(Player p, Holder h, String action) {
        UUID id = p.getUniqueId();
        Ticket t = tickets.get(h.ticketId);
        if (action.equals("close")) {
            // chiusura al tick dopo: chiudere dentro l'evento click puo' lasciare la gui aperta lato client
            Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
        } else if (action.equals("back")) {
            if (h.kind.equals("list")) {
                openMain(p);
            } else if (h.kind.equals("chat")) {
                Runnable staffBack = chatBack.get(id);
                if (t != null && staffSide(p, t) && staffBack != null) {
                    staffBack.run();   // sezione TICKET dello staff: stessa lista, filtro e pagina da cui si e' aperta la chat
                } else if (t != null && staffSide(p, t) && lastStaffListMode.containsKey(id)) {
                    openStaffList(p, lastStaffListMode.get(id), 0);
                } else if (t != null && staffSide(p, t) && plugin.getTicketStaffGui() != null) {
                    plugin.getTicketStaffGui().open(p);   // staff arrivato da notifica o /ticket <numero>
                } else {
                    openMain(p);
                }
            } else {
                openMain(p);
            }
        } else if (action.startsWith("create:")) {
            String cat = action.substring(7);
            Ticket pend = pendingRating(id);
            if (pend != null) {
                err(p, "Prima di aprire un nuovo ticket devi valutare il ticket #" + pend.id);
                openChat(p, pend.id, 0);
                return;
            }
            if (openTicketOf(id) != null) {
                err(p, "Non puoi aprire un nuovo ticket: ne hai già uno aperto. Chiudilo prima.");
                return;
            }
            askText(p, "descrivi il problema", "", txt -> createTicket(p, cat, txt), () -> openMain(p));
        } else if (action.equals("last")) {
            Ticket last = lastTicketOf(id);
            if (last != null) {
                openChat(p, last.id, 0);
            }
        } else if (action.equals("list")) {
            openList(p, 0, 0);
        } else if (action.startsWith("filter:")) {
            int d = Integer.parseInt(action.substring(7));
            int nf = FILTERS.length + (listSearch.containsKey(id) ? 1 : 0);   // l'ultima voce e' la ricerca (shift+destro)
            openList(p, 0, Math.floorMod(h.filter + d, nf));
        } else if (action.equals("search:list")) {
            int pg = h.page;
            int fl = h.filter;
            askText(p, "numero o codice del ticket", "", txt -> {
                String q = clean(txt);
                boolean any = false;
                for (Ticket x : tickets.values()) {
                    any |= x.owner.equals(id) && searchMatch(x, q);
                }
                if (!any) {
                    err(p, "nessun tuo ticket trovato per \"" + q + "\"");
                    openList(p, pg, fl);
                    return;
                }
                listSearch.put(id, q);
                openList(p, 0, FILTERS.length);
            }, () -> {
                openList(p, pg, fl);
            });
        } else if (action.startsWith("page:")) {
            int d = Integer.parseInt(action.substring(5));
            // nessun giro: ai limiti non succede niente (niente riapertura, niente flash)
            if (h.page + d < 0 || h.page + d >= h.pages) {
                return;
            }
            if (h.kind.equals("stafflist")) {
                openStaffList(p, h.mode, h.page + d);
            } else if (h.kind.equals("links") && t != null) {
                openLinks(p, t, h.page + d, h.filter);
            } else if (h.kind.equals("tag") && t != null) {
                openTag(p, t, h.page + d, h.filter);
            } else {
                openList(p, h.page + d, h.filter);
            }
        } else if (action.startsWith("open:")) {
            int tid = Integer.parseInt(action.substring(5));
            if (h.kind.equals("stafflist")) {
                lastStaffListMode.put(id, h.mode);
            } else {
                lastStaffListMode.remove(id);
            }
            openChat(p, tid, 0);
        } else if (action.startsWith("mode:")) {
            int d = Integer.parseInt(action.substring(5));
            int cur = Math.max(0, STAFF_MODES.indexOf(h.mode == null ? "open" : h.mode));
            openStaffList(p, STAFF_MODES.get(Math.floorMod(cur + d, STAFF_MODES.size())), 0);
        } else if (action.startsWith("scroll:")) {
            if (t != null) {
                openChat(p, t.id, h.scroll + Integer.parseInt(action.substring(7)));
            }
        } else if (t == null) {
            return;
        } else if (action.equals("profile")) {
            if (isStaff(p) && plugin.getUserProfile() != null) {
                final UUID owner = t.owner;
                Bukkit.getScheduler().runTask(plugin, () -> plugin.getUserProfile().open(p, owner));
            } else {
                p.sendMessage(plugin.text("&7Non posso aprire il profilo: i dati del giocatore non sono disponibili."));
            }
        } else if (action.equals("links")) {
            openLinks(p, t, 0);
        } else if (action.startsWith("linkfilter:")) {
            int d = Integer.parseInt(action.substring(11));
            int nf = LINK_FILTERS.length + (linkSearch.containsKey(id) ? 1 : 0);   // l'ultima voce e' la ricerca (shift+destro)
            openLinks(p, t, 0, Math.floorMod(h.filter + d, nf));
        } else if (action.equals("search:links")) {
            int pg = h.page;
            int fl = h.filter;
            askText(p, "testo da cercare nel link", "", txt -> {
                String q = clean(txt);
                if (q.isEmpty()) {
                    openLinks(p, t, pg, fl);
                    return;
                }
                linkSearch.put(id, q);
                openLinks(p, t, 0, LINK_FILTERS.length);
            }, () -> {
                openLinks(p, t, pg, fl);
            });
        } else if (action.startsWith("openlink:")) {
            int li = Integer.parseInt(action.substring(9));
            if (li >= 0 && li < h.links.size()) {
                String url = h.links.get(li);
                int pg = h.page;
                int fl = h.filter;   // annulla: stessa lista di link (pagina e filtro) da cui si e' aperto il dialog
                plugin.getLogger().info("[Tickets] openlink " + li + " -> " + url);
                // chiusura GUI e apertura del Dialog nello STESSO tick (i due pacchetti arrivano insieme al client: niente
                // scatto col mondo visibile in mezzo). "annulla" riporta alla lista dei link
                Bukkit.getScheduler().runTask(plugin, () -> {
                    p.closeInventory();
                    // annulla = comando (non una callback): funziona anche dopo un /reload o un riavvio del plugin
                    TicketDialog.open(p, List.of(new TicketDialog.Link(url.replaceFirst("^https?://", ""), url)),
                            () -> openLinks(p, t, pg, fl), isStaff(p), "/ticket linkannulla " + t.id + " " + pg + " " + fl);
                });
            }
        } else if (action.equals("write")) {
            if (!t.open) {
                return;
            }
            askText(p, "scrivi il messaggio", "", txt -> {
                postMessage(p, t, txt, "msg");
                openChat(p, t.id, 0);
            }, () -> openChat(p, t.id, h.scroll));
        } else if (action.equals("closeticket")) {
            if (t.open) {
                openConfirm(p, t, "close", h.scroll);
            }
        } else if (action.startsWith("canned:")) {
            sendCanned(p, t, action.substring(7));
        } else if (action.equals("cat")) {
            openCategory(p, t);
        } else if (action.startsWith("setcat:")) {
            setCategory(p, t, action.substring(7));
        } else if (action.equals("tag")) {
            openTag(p, t, 0);
        } else if (action.startsWith("tagfilter:")) {
            openTag(p, t, 0, h.filter + Integer.parseInt(action.substring(10)));
        } else if (action.equals("chat")) {
            // indietro dai popup sopra la chat (link, tag, sezione): la chat allo scroll disegnato sotto il popup
            openChat(p, t.id, chatScroll.getOrDefault(id, 0));
        } else if (action.startsWith("tagpick:")) {
            UUID target = UUID.fromString(action.substring(8));
            int back = chatScroll.getOrDefault(id, 0);
            String tn = staffName(target) == null ? "lo staffer" : staffName(target);
            askText(p, "scrivi il messaggio per " + tn, "&6[ticket] &fScrivi il messaggio per &e" + tn
                    + "&f nell'incudine e conferma: verrà taggato nel ticket &e#" + t.id + "&f e riceverà una notifica con il tuo testo.",
                    txt -> doTag(p, t, target, txt), () -> openChat(p, t.id, back));
        } else if (action.startsWith("star:")) {
            if (!t.open && t.rating == 0 && t.owner.equals(id)) {
                stars.put(id, Integer.parseInt(action.substring(5)) + 1);
                openChat(p, t.id, h.scroll);
            }
        } else if (action.equals("rate")) {
            if (stars.getOrDefault(id, 0) < 1) {
                err(p, "Prima scegli quante stelle dare, poi conferma.");
            } else {
                openConfirm(p, t, "rate", h.scroll);
            }
        } else if (action.equals("yes")) {
            if (h.mode.equals("close")) {
                if (t.open) {
                    closeTicket(t, p, p.getName(), false);
                }
            } else if (h.mode.equals("rate")) {
                rateTicket(p, t, stars.getOrDefault(id, 0));
            }
            openChat(p, t.id, 0);
        } else if (action.equals("no")) {
            openChat(p, t.id, h.scroll);
        }
    }

    private final Map<UUID, String> lastStaffListMode = new HashMap<>();
    /** Scroll della chat che il player stava guardando: serve a ridisegnarla scurita sotto i popup. */
    private final Map<UUID, Integer> chatScroll = new HashMap<>();

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
            return;
        }
        if (event.getWhoClicked() instanceof Player p && anvils.containsKey(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /** Gui aperte dalla chat: l'inventario del player resta nascosto finche non le chiude. */
    private static boolean hidesInventory(String kind) {
        return kind.equals("stafflist") || kind.equals("chat") || kind.equals("cat") || kind.equals("links") || kind.equals("tag") || kind.equals("confirm");
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player p)) {
            return;
        }
        UUID id = p.getUniqueId();
        if (hidden.containsKey(id) && plugin.isEnabled()) {
            // rete di sicurezza: qualunque chiusura (anche della conferma di UserProfilePowers sopra la chat, 40 ESC, morte,
            // teleport, GUI di un altro plugin). 2 tick dopo, se non c'e' piu' una GUI ticket che nasconde l'inventario, si ridà.
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                ensureRestored(p);
            }, 2L);
        }
        AnvilSession s = anvils.get(id);
        if (s != null && event.getView().getTopInventory() == s.view.getTopInventory()) {
            event.getView().setItem(0, null);
            event.getView().setItem(1, null);
            event.getView().setItem(2, null);
            if (switching.contains(id)) {
                return;
            }
            anvils.remove(id);
            if (!s.done) {
                Bukkit.getScheduler().runTask(plugin, () -> s.onCancel.run());
            }
            return;
        }
        if (switching.contains(id)) {
            return;
        }
        // popup chiuso con ESC/E (non dai suoi pulsanti): si riapre al tick dopo, finche' non si sceglie (REGOLE_GUI)
        if (event.getInventory().getHolder() instanceof Holder ph && isPopup(ph.kind)
                && event.getReason() == InventoryCloseEvent.Reason.PLAYER && ph.reopens < 40) {
            ph.reopens++;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
                    open(p, ph);
                } else if (hidesInventory(ph.kind)) {
                    restoreInventory(p);
                }
            });
            return;
        }
        if (event.getInventory().getHolder() instanceof Holder h && hidesInventory(h.kind)) {
            restoreInventory(p);
        }
    }

    /**
     * Inventario nascosto senza una GUI ticket che lo giustifichi: si ridà. Resta nascosto solo con una GUI ticket a tutta
     * altezza aperta (chat e popup sopra la chat) o con la conferma chiudi/stelle aperta (confirmOpen, anche riaperta dopo ESC).
     */
    private void ensureRestored(Player p) {
        UUID id = p.getUniqueId();
        if (!p.isOnline() || !hidden.containsKey(id) || anvils.containsKey(id)) {
            return;
        }
        Inventory top = p.getOpenInventory().getTopInventory();
        if (top.getHolder() instanceof Holder h && hidesInventory(h.kind)) {
            return;
        }
        if (confirmOpen.contains(id) && top.getType() != InventoryType.CRAFTING) {
            return;
        }
        confirmOpen.remove(id);
        restoreInventory(p);
    }

    /** Player con la conferma chiudi/stelle aperta sopra la chat (inventario nascosto apposta). */
    private final Set<UUID> confirmOpen = new HashSet<>();

    /**
     * Morte con l'inventario nascosto (chat ticket aperta): gli oggetti tornano subito e, senza keepInventory, finiscono nei
     * drop come in una morte normale (prima non cadevano e tornavano dopo il respawn).
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        UUID id = p.getUniqueId();
        if (!hidden.containsKey(id) && !new File(invFolder, id + ".yml").exists()) {
            return;
        }
        confirmOpen.remove(id);
        restoreInventory(p);
        if (!event.getKeepInventory()) {
            for (ItemStack it : p.getInventory().getStorageContents()) {
                if (it != null && !it.getType().isAir()) {
                    event.getDrops().add(it.clone());
                }
            }
        }
    }

    /** Popup (si escono solo dai pulsanti): lista "i miei ticket", sezione, link, tag, lista staff. La chat e la pagina principale no. */
    private static boolean isPopup(String kind) {
        return kind.equals("list") || kind.equals("cat") || kind.equals("links") || kind.equals("tag") || kind.equals("stafflist");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        restoreInventory(p);
        if (isStaff(p)) {
            seeStaff(p);
        }
        // i permessi di ruolo (StaffRoles) arrivano dopo questo listener: un tick dopo si ricontrolla
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && isStaff(p)) {
                seeStaff(p);
            }
        }, 5L);
        final Ticket pend = pendingRating(p.getUniqueId());
        if (pend != null) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline() || pend.rating != 0) {
                    return;
                }
                if (pend.rateDeadline > 0 && System.currentTimeMillis() >= pend.rateDeadline) {
                    autoRate(pend);
                } else {
                    notifyRate(p, pend);
                }
            }, 60L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        awaiting.remove(id);
        stars.remove(id);
        AnvilSession s = anvils.remove(id);
        if (s != null) {
            s.done = true;
        }
        restoreInventory(p);
        faceAsked.remove(id);
        lastStaffListMode.remove(id);
        chatBack.remove(id);
        listSearch.remove(id);
        linkSearch.remove(id);
        confirmOpen.remove(id);
    }

    // ------------------------------------------------------------------
    //  Comandi
    // ------------------------------------------------------------------

    /** /ticket [numero] */
    public boolean playerCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Questo comando si usa solo in gioco: da console non puoi usare i ticket.");
            return true;
        }
        if (!p.hasPermission("blockmania.use")) {
            plugin.noPermission(p, "blockmania.use");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("linkannulla")) {
            // "annulla" del Dialog dei link (TicketDialog): chiude il Dialog e torna alla lista dei link (pagina e filtro)
            GuiSound.click(plugin, p);   // suono del click sul pulsante annulla del Dialog
            p.closeDialog();
            int tid = args.length > 1 ? parseOr(args[1], -1) : -1;
            Ticket t = tickets.get(tid);
            if (t != null && canView(p, t)) {
                openLinks(p, t, args.length > 2 ? parseOr(args[2], 0) : 0, args.length > 3 ? parseOr(args[3], 0) : 0);
            } else {
                openMain(p);
            }
            return true;
        }
        if (args.length >= 1) {
            try {
                int tid = Integer.parseInt(args[0]);
                chatBack.remove(p.getUniqueId());   // da notifica o comando: l'indietro non torna a una lista vecchia
                openChat(p, tid, 0);
                return true;
            } catch (NumberFormatException ignored) {
                // non e un numero: apre la pagina principale
            }
        }
        openMain(p);
        return true;
    }

    private static int parseOr(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** /adminmania ticket [aperti|miei|chiusi|numero|#numero|codice|test]: senza argomenti la sezione TICKET dello staff. */
    public boolean staffCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Questo comando si usa solo in gioco: da console non puoi usare i ticket.");
            return true;
        }
        if (!isStaff(p)) {
            err(p, "Non puoi usare questo comando: è riservato allo staff.");
            return true;
        }
        seeStaff(p);
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        TicketStaffGui gui = plugin.getTicketStaffGui();
        switch (sub) {
            case "" -> {
                if (gui != null) {
                    gui.open(p);
                } else {
                    openStaffList(p, "open", 0);
                }
            }
            case "miei", "mine" -> {
                if (gui != null) {
                    gui.openSection(p, "mine");
                } else {
                    openStaffList(p, "mine", 0);
                }
            }
            case "chiusi", "closed" -> {
                if (gui != null) {
                    gui.openSection(p, "closed");
                } else {
                    openStaffList(p, "closed", 0);
                }
            }
            case "aperti", "open" -> {
                if (gui != null) {
                    gui.openSection(p, "open");
                } else {
                    openStaffList(p, "open", 0);
                }
            }
            case "tagme" -> {
                // anteprima: stessa notifica che riceve lo staffer taggato, ticket fittizio, nessun dato modificato
                sendTagNotice(p, "NomeStaff", 9999, "esempio di messaggio del tag: puoi guardare questo ticket?");
                plugin.feedback(p, "info", null, "anteprima del tag: ticket di prova #9999, nessun ticket reale modificato", false);
            }
            case "test" -> {
                Ticket t = new Ticket();
                t.id = nextId++;
                t.code = newCode();
                t.owner = UUID.randomUUID();
                t.ownerName = "GiocatoreTest";
                t.category = "bug";
                t.created = System.currentTimeMillis();
                t.updated = t.created;
                String[] texts = {"ciao, non riesco ad aprire la miniera", "mi dice che non ho abbastanza blockcoin ma ne ho 500",
                        "puoi aiutarmi? grazie mille, e un problema che ho da ieri sera"};
                for (String x : texts) {
                    Msg m = new Msg();
                    m.author = t.owner;
                    m.name = t.ownerName;
                    m.text = x;
                    m.time = t.created;
                    t.msgs.add(m);
                }
                tickets.put(t.id, t);
                save();
                ok(p, "ticket di prova #" + t.id + " creato: lo vedi come staff");
                chatBack.remove(p.getUniqueId());
                openChat(p, t.id, 0);
            }
            default -> {
                int tid = ticketIdOf(args[1]);
                if (tid > 0) {
                    chatBack.remove(p.getUniqueId());
                    openChat(p, tid, 0);
                } else {
                    err(p, "usa: /adminmania ticket aperti | miei | chiusi | tagme | <numero o codice>");
                }
            }
        }
        return true;
    }

    public List<String> staffComplete(String[] args) {
        if (args.length == 2) {
            List<String> out = new ArrayList<>(List.of("aperti", "miei", "chiusi", "test", "tagme"));
            for (Ticket t : tickets.values()) {
                if (t.open) {
                    out.add(String.valueOf(t.id));   // numeri dei ticket aperti
                }
            }
            String pre = args[1].toLowerCase(Locale.ROOT);
            out.removeIf(x -> !x.startsWith(pre));
            return out;
        }
        return List.of();
    }

    // ------------------------------------------------------------------
    //  API per la sezione TICKET dello staff (TicketStaffGui): viste di sola lettura e azioni
    // ------------------------------------------------------------------

    /** Indietro della chat aperta dalla sezione TICKET (lista, filtro e pagina di partenza). Si toglie aprendo la chat da comando/notifica. */
    private final Map<UUID, Runnable> chatBack = new HashMap<>();

    /** Vista di un ticket per le liste dello staff. status: 0 aperto, 1 in attesa, 2 chiuso. lastName/lastTime = ultimo messaggio vero. */
    public record StaffTicket(int id, String code, UUID owner, String ownerName, String category, String categoryLabel,
                              int status, long created, long updated, List<String> staffNames, Set<UUID> staffIds,
                              Set<UUID> repliers, String lastName, long lastTime, boolean lastFromStaff, int unread,
                              long autoClose, long closedAt, String closedBy, UUID closedByUuid, int rating,
                              boolean ratedAuto, long rateDeadline) {
    }

    /** Voce del resoconto: evento (APERTO, RISPOSTA, PRONTO, SEZIONE, TAG, PRESO, CHIUSO, VALUTATO) ricavato dai messaggi. */
    public record StaffLogLine(int ticketId, String event, String byName, UUID by, long time, String text) {
    }

    public boolean staffAccess(Player p) {
        return isStaff(p);
    }

    /** Segna lo staffer come visto (popup "tagga") e scarica la sua faccia, come /adminmania ticket. */
    public void markStaffSeen(Player p) {
        seeStaff(p);
    }

    public int staffLimit() {
        return maxStaffOpen();
    }

    public int openCountOf(UUID staff) {
        return staffOpenCount(staff);
    }

    public int autoCloseHoursValue() {
        return autoCloseHours();
    }

    public int rateHoursValue() {
        return rateHours();
    }

    /** Numero del ticket da "12", "#12" o dal codice di 6 caratteri (maiuscole/minuscole uguali); -1 = non trovato. */
    public int ticketIdOf(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.startsWith("#")) {
            s = s.substring(1).trim();
        }
        if (s.isEmpty()) {
            return -1;
        }
        if (s.matches("\\d{1,9}")) {
            int id = Integer.parseInt(s);
            return tickets.containsKey(id) ? id : -1;
        }
        for (Ticket t : tickets.values()) {
            if (t.code != null && t.code.equalsIgnoreCase(s)) {
                return t.id;
            }
        }
        return -1;
    }

    /** Tutti i ticket visti dallo staffer viewer (non letti calcolati per lui), i piu' recenti prima. */
    public List<StaffTicket> staffTickets(UUID viewer) {
        List<StaffTicket> out = new ArrayList<>();
        for (Ticket t : tickets.values()) {
            List<String> names = new ArrayList<>();
            for (UUID u : t.staff) {
                names.add(staffSeen.getOrDefault(u, t.repliers.getOrDefault(u, "?")));
            }
            String lastName = t.ownerName;
            long lastTime = t.created;
            boolean lastStaff = false;
            for (int i = t.msgs.size() - 1; i >= 0; i--) {
                Msg m = t.msgs.get(i);
                if (m.kind.equals("msg") || m.kind.equals("canned")) {
                    lastName = m.name;
                    lastTime = m.time;
                    lastStaff = m.staff;
                    break;
                }
            }
            out.add(new StaffTicket(t.id, t.code, t.owner, t.ownerName, t.category, CAT_LABEL[catIndex(t.category)],
                    statusOf(t), t.created, t.updated, List.copyOf(names), Set.copyOf(t.staff), Set.copyOf(t.repliers.keySet()),
                    lastName, lastTime, lastStaff, viewer == null ? 0 : unread(t, viewer, true), t.autoClose, t.closedAt,
                    t.closedBy, t.closedByUuid, t.rating, t.ratedAuto, t.rateDeadline));
        }
        out.sort((a, b) -> Long.compare(b.updated(), a.updated()));
        return out;
    }

    /**
     * Resoconto ricavato dai messaggi dei ticket (niente registro a parte): all = tutti i ticket (admin), altrimenti solo
     * quelli in cui viewer e' nello staff o ha risposto. Messaggi del player esclusi (non sono azioni dello staff). Piu' recenti prima.
     */
    public List<StaffLogLine> staffLog(UUID viewer, boolean all) {
        List<StaffLogLine> out = new ArrayList<>();
        for (Ticket t : tickets.values()) {
            if (!all && (viewer == null || (!t.staff.contains(viewer) && !t.repliers.containsKey(viewer)))) {
                continue;
            }
            for (Msg m : t.msgs) {
                String ev;
                if (m.kind.equals("sys")) {
                    if (m.text.startsWith("Ticket aperto")) {
                        ev = "APERTO";
                    } else if (m.text.startsWith("Ticket chiuso")) {
                        ev = "CHIUSO";
                    } else if (m.text.startsWith("Sezione cambiata")) {
                        ev = "SEZIONE";
                    } else if (m.text.startsWith("Valutazione")) {
                        ev = "VALUTATO";
                    } else {
                        continue;
                    }
                } else if (m.kind.equals("note")) {
                    ev = m.text.contains(" ha preso in carico") ? "PRESO" : "TAG";
                } else if (m.kind.equals("canned")) {
                    ev = "PRONTO";
                } else if (m.staff) {
                    ev = "RISPOSTA";
                } else {
                    continue;
                }
                out.add(new StaffLogLine(t.id, ev, m.name == null || m.name.isBlank() ? "sistema" : m.name, m.author, m.time, m.text));
            }
        }
        out.sort((a, b) -> Long.compare(b.time(), a.time()));
        return out;
    }

    /** Prende in carico il ticket senza scrivere (stesso limite di quando si risponde). null = fatto, altrimenti l'errore. */
    public String take(Player p, int ticketId) {
        Ticket t = tickets.get(ticketId);
        if (t == null) {
            return "ticket non trovato.";
        }
        if (!t.open) {
            return "il ticket #" + t.id + " e' chiuso.";
        }
        if (!staffSide(p, t)) {
            return "non puoi prendere questo ticket.";
        }
        UUID id = p.getUniqueId();
        if (t.staff.contains(id)) {
            return "il ticket #" + t.id + " e' gia' tuo.";
        }
        if (staffOpenCount(id) >= maxStaffOpen()) {
            return "hai gia' " + maxStaffOpen() + " ticket aperti: chiudine uno prima di prenderne altri.";
        }
        seeStaff(p);
        t.staff.add(id);
        t.lastStaff = id;
        t.lastStaffName = p.getName();
        addMsg(t, p, false, "note", p.getName() + " ha preso in carico il ticket", false);
        plugin.getMovements().record(id, MovementLog.Type.STAFF, "Ha preso in carico il ticket #" + t.id);
        save();
        for (Player pl : Bukkit.getOnlinePlayers()) {
            refreshChat(pl, t);
        }
        return null;
    }

    /** Apre la chat del ticket per lo staff; l'indietro della chat esegue back (null = indietro normale). */
    public void openChatFrom(Player p, int ticketId, Runnable back) {
        if (back == null) {
            chatBack.remove(p.getUniqueId());
        } else {
            chatBack.put(p.getUniqueId(), back);
        }
        openChat(p, ticketId, 0);
    }
}
