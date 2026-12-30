package it.blockmania;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * GLOBAL SEARCH (fase 1): codice univoco per ogni oggetto creato dal plugin, registro con la storia, rilevamento automatico
 * dei duplicati, sequestro / eliminazione dello staff.
 *
 * <ul>
 *   <li><b>Codice</b>: PDC {@code gs_code} sull'oggetto (invisibile ai player) + riga in {@link GsStore} (registro, strutturato per SQL).
 *       Si assegna alla CONSEGNA ({@link #issue}) e, per gli oggetti senza codice trovati in giro, alla prima scansione.</li>
 *   <li><b>Scansione</b> ({@link #runCensus}): ogni N secondi (config globalsearch.scansione-secondi) conta dove sta ogni codice: inventario /
 *       enderchest / cursore dei player online, deposito, contenitori (chest, barili, shulker...) nei chunk caricati, oggetti a terra,
 *       cornici ed entita'. I player offline si vedono solo nel deposito.</li>
 *   <li><b>Duplicato</b>: stesso codice visto due volte nella stessa scansione (o un codice gia' USATO / ELIMINATO / SEQUESTRATO che ricompare).
 *       L'originale e' quello nella posizione registrata; le altre copie ricevono {@code gs_dup} = numero di copia (PDC, invisibile).</li>
 * </ul>
 * I player non ricevono mai messaggi ne' vedono segni: tutto e' solo per lo staff (GUI, comandi, annuncio nella staffboard).
 */
public final class GlobalSearch implements Listener {

    public static final String LANCIAPALLE = "lanciapalle";
    public static final String CHIAVE = "chiave";
    public static final String BUONO = "buono";
    public static final String ASSEGNO = "assegno";
    public static final String BACCHETTA = "bacchetta";
    public static final String MACCHINETTA = "macchinetta";
    public static final String OGGETTO = "oggetto";
    public static final String BLOCCO = "blocco";
    public static final String MUNIZIONE = "munizione";
    /** Tutti i tipi, i primi quattro sono quelli di fase 1. Interruttori: globalsearch.tracciati.&lt;tipo&gt;. */
    public static final List<String> TIPI = List.of(LANCIAPALLE, CHIAVE, BUONO, ASSEGNO, BACCHETTA, MACCHINETTA, OGGETTO, BLOCCO, MUNIZIONE);
    /** Tipi che per default NON si tracciano: sono pile di consumabili (blocchi piazzati, munizioni) e un codice per pezzo non ha senso. */
    private static final Set<String> OFF_BY_DEFAULT = Set.of(BLOCCO, MUNIZIONE);

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ROME);
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    /** Dove sta una copia: descrizione + come sostituirla / toglierla (valide solo subito dopo la scansione). */
    static final class Loc {
        final String kind;
        final String holderKey;
        final String key;
        final String where;
        final UUID holder;
        final String holderName;
        final Consumer<ItemStack> replace;
        final Runnable remove;
        /** 2.3.1 "Vai": porta lo staff li' (apre l'inventario del player / teletrasporta e apre il contenitore). null = non disponibile. */
        Consumer<Player> go;

        Loc(String kind, String holderKey, String key, String where, UUID holder, String holderName, Consumer<ItemStack> replace, Runnable remove) {
            this.kind = kind;
            this.holderKey = holderKey;
            this.key = key;
            this.where = where;
            this.holder = holder;
            this.holderName = holderName == null ? "" : holderName;
            this.replace = replace;
            this.remove = remove;
        }
    }

    /** Una copia vista nell'ultima scansione. */
    static final class Sighting {
        final String code;
        final String tipo;
        final int amount;
        final int dupN;
        final ItemStack item;
        final Loc loc;

        Sighting(String code, String tipo, int amount, int dupN, ItemStack item, Loc loc) {
            this.code = code;
            this.tipo = tipo;
            this.amount = amount;
            this.dupN = dupN;
            this.item = item;
            this.loc = loc;
        }
    }

    /** Riga della classifica. */
    record RankRow(UUID id, String name, int inventory, int ender) {
    }

    // ------------------------------------------------------------------ testi (italiano, sovrascrivibili da config globalsearch.testi.<chiave>)

    private static final Map<String, String> LANG = new LinkedHashMap<>();

    private static void l(String k, String v) {
        LANG.put(k, v);
    }

    static {
        l("no-permesso", "&cNon puoi usare Global Search: ti manca il permesso blockmania.globalsearch. Chiedi a un admin.");
        l("solo-gioco", "Questo comando si usa solo in gioco: ti serve un oggetto in mano.");
        l("nessun-oggetto", "&cNon hai nessun oggetto in mano: prendine uno e riprova.");
        l("senza-codice", "&eQuesto oggetto non ha un codice: non e' stato creato dal plugin (o e' precedente a Global Search e non e' ancora stato scansionato).");
        l("codice-sconosciuto", "&cNon conosco nessun oggetto con il codice &f%codice%&c: controlla di averlo scritto giusto.");
        l("scansione-fatta", "&aScansione finita: &f%codici%&a codici visti, &f%nuovi%&a duplicati nuovi, &f%attivi%&a duplicati attivi.");
        l("risultato-titolo", "&6[Global Search] &f%nome% &7(codice &f%codice%&7)");
        l("risultato-stato", "&7stato: &f%stato% &8| &7copie viste: &f%copie% &8| &7duplicati: &f%dup%");
        l("risultato-posizione", "&7- &f%dove% &8(da %da%)");
        l("risultato-nessuna", "&7Nessuna copia vista in questo momento (player offline o chunk non caricati).");
        l("nuovo-duplicato", "&c[Global Search] &fÈ stato duplicato un oggetto. &eClicca per vedere l'oggetto.");
        l("nuovo-duplicato-hover", "&e%nome% &7(copia n. %n%)\n&7ce l'ha: &f%holder%\n&7dove: &f%dove%\n&eclicca per vedere l'oggetto");
        l("annuncio-duplicato", "È stato duplicato un oggetto: %nome%. Clicca per vedere l'oggetto.");
        l("lore-duplicato", "&cDuplicato %tot% volte: questa e' la copia numero %n%");
        l("lore-codice", "&7Codice: &f%codice%");
        l("vista-on", "&aVista staff sugli oggetti: ACCESA. Vedi codice e segno DUPLICATO sugli oggetti veri.");
        l("vista-off", "&eVista staff sugli oggetti: SPENTA. Vedi gli oggetti come i player.");
        l("vista-non-attiva", "&cLa vista sui pacchetti non e' attiva su questo server (config globalsearch.packet-view o libreria non partita): vedi codice e DUPLICATO solo nelle GUI di /gsearch.");
        l("copia-creativa", "&c[Global Search] &fÈ stato duplicato un oggetto. &eClicca per vedere l'oggetto.");
        l("copia-creativa-hover", "&e%nome% &7(copia n. %n%)\n&7copiato in creativa da: &f%holder%\n&eclicca per vedere l'oggetto");
        l("annuncio-copia-creativa", "È stato duplicato un oggetto: %nome%. Clicca per vedere l'oggetto.");
        l("storia-copia-creativa", "Copiato in creativa da %holder% (copia numero %n%, %dove%)");
        l("senza-codice-pila", "&eQuesta e' una pila di %n% pezzi del plugin senza codice: i codici sono uno per pezzo, quindi una pila senza codice puo' essere una copia fatta in creativa. Metti un pezzo solo in mano e riprova (con /gsearch cerca ricevera' il codice).");
        l("senza-codice-plugin", "&eQuesto oggetto e' del plugin ma non aveva un codice: gliel'ho dato adesso (&f%codice%&e).");
        l("azione-ok-sequestro", "&aCopia sequestrata: &f%nome% &7(codice %codice%) tolta a %holder%.");
        l("azione-ok-elimina", "&aCopia eliminata: &f%nome% &7(codice %codice%) tolta a %holder%.");
        l("azione-non-trovata", "&cNon trovo piu' quella copia (si e' spostata): rifai la ricerca.");
        l("ripristino-ok", "&aOggetto ripristinato nel tuo inventario: &f%nome%");
        l("ripristino-pieno", "&cIl tuo inventario e' pieno: libera uno slot e riprova.");
        l("gui-vuota", "nessuna voce");
        l("gui-metti-oggetto", "&cMetti prima un oggetto nello slot (clicca un oggetto del tuo inventario) e poi premi CERCA.");
        l("gui-slot-ok", "&7oggetto da cercare impostato");
        l("uso", "&7Uso: &f/gsearch &7[cerca | codice <CODICE> | duplicati | classifica | sequestri | scansiona | vista]");
    }

    String t(String key, String... repl) {
        String s = plugin.getConfig().getString("globalsearch.testi." + key);
        if (s == null) {
            s = LANG.getOrDefault(key, key);
        }
        for (int i = 0; i + 1 < repl.length; i += 2) {
            s = s.replace("%" + repl[i] + "%", repl[i + 1] == null ? "" : repl[i + 1]);
        }
        return s;
    }

    // ------------------------------------------------------------------ stato

    private final BlockMania plugin;
    private final GsStore store;
    private final NamespacedKey kCode;
    private final NamespacedKey kDup;
    private final NamespacedKey kChiave;
    private final NamespacedKey kBuono;
    private final NamespacedKey kCheque;
    private final NamespacedKey kWand;
    private final NamespacedKey kGsTipo;
    /** Totale copie per codice (thread-safe: lo legge il thread di rete della vista staff). */
    private final Map<String, Integer> dupTotals = new ConcurrentHashMap<>();
    /** Staff che hanno spento la vista (non si salva: alla riconnessione e' di nuovo accesa). */
    private final Set<UUID> viewOff = ConcurrentHashMap.newKeySet();
    private GsPacketView view;
    private BukkitTask viewTask;
    private BukkitTask task;
    private BukkitTask saver;
    private Map<String, List<Sighting>> last = new HashMap<>();
    private long lastAt;
    private List<RankRow> ranking = new ArrayList<>();
    private final java.security.SecureRandom rnd = new java.security.SecureRandom();

    public GlobalSearch(BlockMania plugin) {
        this.plugin = plugin;
        this.store = new GsStore(plugin.getDataFolder(), plugin.getLogger());
        this.kCode = new NamespacedKey(plugin, "gs_code");
        this.kDup = new NamespacedKey(plugin, "gs_dup");
        this.kChiave = new NamespacedKey(plugin, "chiave");
        this.kBuono = new NamespacedKey(plugin, "buono_id");
        this.kCheque = new NamespacedKey(plugin, "cheque");
        this.kWand = new NamespacedKey(plugin, "wand");
        this.kGsTipo = new NamespacedKey(plugin, "gs_tipo");
        store.load();
        for (GsStore.Rec r : store.items.values()) {
            if (r.dupCount > 0) {
                dupTotals.put(r.code, r.dupCount);
            }
        }
    }

    public void start() {
        long every = Math.max(10, plugin.getConfig().getInt("globalsearch.scansione-secondi", 45)) * 20L;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (enabled()) {
                try {
                    runCensus(true);
                } catch (RuntimeException ex) {
                    plugin.getLogger().warning("GlobalSearch: scansione fallita: " + ex);
                }
            }
        }, every, every);
        saver = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (store.dirty) {
                store.save();
            }
        }, 1200L, 1200L);
        startView();
    }

    /** Vista staff sui pacchetti (PacketEvents): se la libreria non parte resta spenta e il resto funziona. */
    private void startView() {
        if (!plugin.getConfig().getBoolean("globalsearch.packet-view", true)) {
            plugin.getLogger().info("GlobalSearch: vista staff sui pacchetti spenta da config (globalsearch.packet-view: false).");
            return;
        }
        try {
            view = GsPacketView.start(plugin, kCode.toString(), kDup.toString(), c -> dupTotals.getOrDefault(c, 0));
        } catch (Throwable t) {
            plugin.getLogger().warning("GlobalSearch: vista sui pacchetti non disponibile: " + t);
            view = null;
        }
        if (view != null) {
            refreshViewers();
            viewTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshViewers, 40L, 40L);
        }
    }

    boolean viewActive() {
        return view != null;
    }

    /** Aggiorna chi e' staff (con la vista accesa) e i testi dal config. Gira sul thread principale; chi cambia stato riceve di nuovo l'inventario. */
    private void refreshViewers() {
        GsPacketView v = view;
        if (v == null) {
            return;
        }
        v.setTexts(plugin.getConfig().getBoolean("globalsearch.vista.pillola", true), plugin.getConfig().getBoolean("globalsearch.vista.pallino", true),
                plugin.getConfig().getString("globalsearch.etichetta-duplicato", "&4&l[&c&lDUPLICATO&4&l]"),
                t("lore-duplicato", "tot", "%tot%", "n", "%n%"), t("lore-codice", "codice", "%codice%"));
        boolean master = enabled();
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean want = master && isStaff(p) && !viewOff.contains(p.getUniqueId());
            if (v.setViewer(p.getUniqueId(), want)) {
                p.updateInventory();
            }
        }
    }

    /** /gsearch vista: ognuno dello staff accende o spegne la propria vista. Ritorna lo stato nuovo, null se la vista non e' attiva. */
    Boolean toggleView(Player p) {
        if (view == null) {
            return null;
        }
        boolean nowOff = viewOff.add(p.getUniqueId());
        if (!nowOff) {
            viewOff.remove(p.getUniqueId());
        }
        refreshViewers();
        return !nowOff;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (view != null) {
            Bukkit.getScheduler().runTaskLater(plugin, this::refreshViewers, 10L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (view != null) {
            view.setViewer(e.getPlayer().getUniqueId(), false);
        }
        viewOff.remove(e.getPlayer().getUniqueId());
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (saver != null) {
            saver.cancel();
            saver = null;
        }
        if (viewTask != null) {
            viewTask.cancel();
            viewTask = null;
        }
        if (view != null) {
            view.stop();
            view = null;
        }
        store.save();
    }

    boolean enabled() {
        return plugin.getConfig().getBoolean("globalsearch.attivo", true);
    }

    private boolean tracked(String tipo) {
        return plugin.getConfig().getBoolean("globalsearch.tracciati." + tipo, !OFF_BY_DEFAULT.contains(tipo));
    }

    private int maxPieces() {
        return Math.max(1, plugin.getConfig().getInt("globalsearch.max-pezzi-per-consegna", 16));
    }

    GsStore store() {
        return store;
    }

    boolean isStaff(CommandSender s) {
        if (!(s instanceof Player p)) {
            return true;
        }
        if (p.hasPermission("blockmania.globalsearch")) {
            return true;
        }
        AdminCommand ac = plugin.getAdminCommand();
        return ac != null && ac.level(p) >= ac.levelOfRole("mod");
    }

    // ------------------------------------------------------------------ lettura del codice

    String tipoOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return null;
        }
        return tipoOf(it.getItemMeta().getPersistentDataContainer());
    }

    private String tipoOf(PersistentDataContainer pdc) {
        if (pdc.has(plugin.getItemKey(), PersistentDataType.STRING)) {
            return LANCIAPALLE;
        }
        if (pdc.has(kChiave, PersistentDataType.STRING)) {
            return CHIAVE;
        }
        if (pdc.has(kBuono, PersistentDataType.STRING)) {
            return BUONO;
        }
        if (pdc.has(kCheque, PersistentDataType.STRING)) {
            return ASSEGNO;
        }
        if (pdc.has(kWand, PersistentDataType.BYTE)) {
            return BACCHETTA;
        }
        String own = pdc.get(kGsTipo, PersistentDataType.STRING);   // macchinette e oggetti CMD: non hanno una chiave loro, il tipo si scrive alla consegna
        if (own != null && !own.isEmpty()) {
            return own;
        }
        if (pdc.has(plugin.getBlockKey(), PersistentDataType.INTEGER)) {
            return BLOCCO;
        }
        if (pdc.has(plugin.getAmmoKey(), PersistentDataType.STRING)) {
            return MUNIZIONE;
        }
        return null;
    }

    /** Tipo di un oggetto del plugin che non ha una chiave sua: macchinetta (piuma col modello del negozio) o oggetto con modello CMD. */
    private String classify(ItemStack it) {
        String t = tipoOf(it);
        if (t != null || it == null || !it.hasItemMeta()) {
            return t;
        }
        ItemMeta m = it.getItemMeta();
        ShopManager shops = plugin.getShops();
        if (m.hasCustomModelData() && shops != null && shops.typeForModel(it.getType(), m.getCustomModelData()) != null) {
            return MACCHINETTA;
        }
        if (m.hasCustomModelData() || m.hasItemModel()) {
            return OGGETTO;
        }
        return null;
    }

    /** Codice dell'oggetto, null se non ne ha. */
    public String codeOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return null;
        }
        return it.getItemMeta().getPersistentDataContainer().get(kCode, PersistentDataType.STRING);
    }

    /** Numero di copia (0 = non e' un duplicato). */
    public int dupOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return 0;
        }
        Integer n = it.getItemMeta().getPersistentDataContainer().get(kDup, PersistentDataType.INTEGER);
        return n == null ? 0 : n;
    }

    private String newCode() {
        while (true) {
            StringBuilder sb = new StringBuilder("BM-");
            for (int i = 0; i < 8; i++) {
                sb.append(ALPHABET.charAt(rnd.nextInt(ALPHABET.length())));
            }
            String c = sb.toString();
            if (store.rec(c) == null) {
                return c;
            }
        }
    }

    static String plainName(ItemStack it) {
        if (it == null) {
            return "?";
        }
        ItemMeta m = it.getItemMeta();
        if (m != null && m.displayName() != null) {
            String raw = PlainTextComponentSerializer.plainText().serialize(m.displayName());
            StringBuilder sb = new StringBuilder(raw.length());
            for (int i = 0; i < raw.length(); i++) {
                sb.append(Tiny.untiny(raw.charAt(i)));
            }
            return sb.toString().trim();
        }
        return it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    static String date(long ms) {
        return ms <= 0 ? "-" : DATE.format(Instant.ofEpochMilli(ms));
    }

    /** "3g 4h", "12m", "40s". */
    static String since(long ms) {
        if (ms <= 0) {
            return "-";
        }
        long s = Math.max(0, (System.currentTimeMillis() - ms) / 1000);
        long d = s / 86400;
        long h = (s % 86400) / 3600;
        long m = (s % 3600) / 60;
        if (d > 0) {
            return d + "g " + h + "h";
        }
        if (h > 0) {
            return h + "h " + m + "m";
        }
        if (m > 0) {
            return m + "m";
        }
        return s + "s";
    }

    // ------------------------------------------------------------------ assegnazione del codice alla consegna

    /**
     * Da chiamare dove un oggetto del plugin viene CONSEGNATO a un player (comandi, GUI staff, conti). Ritorna gli oggetti da dare, ognuno con il suo
     * codice (uno per pezzo: gli oggetti con codice non si impilano). Se il tipo non e' tracciato o i pezzi sono piu' di
     * globalsearch.max-pezzi-per-consegna (default 16) ritorna lo stack com'e', senza codice (le consegne di massa non si tracciano).
     */
    public List<ItemStack> issue(ItemStack template, String origine, CommandSender by, UUID to) {
        List<ItemStack> out = new ArrayList<>();
        if (template == null || template.getType().isAir()) {
            return out;
        }
        String tipo = enabled() ? classify(template) : null;
        int n = template.getAmount();
        if (tipo == null || !tracked(tipo) || n > maxPieces()) {
            out.add(template.clone());
            return out;
        }
        for (int i = 0; i < n; i++) {
            ItemStack one = template.clone();
            one.setAmount(1);
            String code = newCode();
            ItemMeta m = one.getItemMeta();
            m.getPersistentDataContainer().set(kCode, PersistentDataType.STRING, code);
            m.getPersistentDataContainer().remove(kDup);
            if (tipoOf(m.getPersistentDataContainer()) == null) {
                m.getPersistentDataContainer().set(kGsTipo, PersistentDataType.STRING, tipo);
            }
            one.setItemMeta(m);
            GsStore.Rec r = new GsStore.Rec();
            r.code = code;
            r.tipo = tipo;
            r.nome = plainName(one);
            r.origine = origine == null ? "" : origine;
            r.creatoDa = by == null ? "sistema" : by.getName();
            r.creato = System.currentTimeMillis();
            store.items.put(code, r);
            UUID byId = by instanceof Player bp ? bp.getUniqueId() : null;
            record(code, "CREATO", byId, r.creatoDa, "Creato (" + r.origine + ")");
            if (to != null) {
                String toName = nameOf(to);
                record(code, "CONSEGNA", byId, r.creatoDa, "Dato a " + toName + " da " + r.creatoDa + " (" + r.origine + ")");
            }
            out.add(one);
        }
        return out;
    }

    /** Il lanciapalle rifatto (refreshLaunchers) deve tenere il codice e l'eventuale segno di duplicato del vecchio. */
    public void copyCode(ItemStack from, ItemStack to) {
        if (from == null || to == null || !from.hasItemMeta()) {
            return;
        }
        PersistentDataContainer src = from.getItemMeta().getPersistentDataContainer();
        String code = src.get(kCode, PersistentDataType.STRING);
        if (code == null) {
            return;
        }
        Integer dn = src.get(kDup, PersistentDataType.INTEGER);
        ItemMeta m = to.getItemMeta();
        m.getPersistentDataContainer().set(kCode, PersistentDataType.STRING, code);
        if (dn != null) {
            m.getPersistentDataContainer().set(kDup, PersistentDataType.INTEGER, dn);
        }
        to.setItemMeta(m);
    }

    /** Un oggetto con codice e' stato usato / consumato (chiave aperta, buono o assegno incassato): niente piu' copie legittime. */
    public void used(ItemStack item, Player by, String detail) {
        String code = codeOf(item);
        if (code == null) {
            return;
        }
        GsStore.Rec r = store.rec(code);
        if (r != null && item.getAmount() <= 1) {
            r.stato = "USATO";
            r.posKey = "";
            r.posDesc = "usato";
            store.dirty = true;
        }
        record(code, "USATO", by == null ? null : by.getUniqueId(), by == null ? "sistema" : by.getName(), detail);
    }

    /** Aggiunge una riga alla storia dell'oggetto (usata dai punti del plugin: acquisti, scambi, deposito...). */
    public void record(String code, String tipo, UUID actor, String actorName, String detail) {
        if (code == null || code.isEmpty()) {
            return;
        }
        store.addEvent(new GsStore.Event(System.currentTimeMillis(), code, tipo, actor == null ? "" : actor.toString(),
                actorName == null ? "" : actorName, detail == null ? "" : detail));
    }

    /** Come record(), partendo dall'oggetto (ignora quelli senza codice). */
    public void record(ItemStack item, String tipo, Player actor, String detail) {
        record(codeOf(item), tipo, actor == null ? null : actor.getUniqueId(), actor == null ? "sistema" : actor.getName(), detail);
    }

    private String nameOf(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            return p.getName();
        }
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        ItemStack it = e.getItemDrop().getItemStack();
        String code = codeOf(it);
        if (code != null) {
            Location l = e.getItemDrop().getLocation();
            record(code, "BUTTATO", e.getPlayer().getUniqueId(), e.getPlayer().getName(), "Buttato a terra da " + e.getPlayer().getName() + " (" + coords(l) + ")");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        String code = codeOf(e.getItem().getItemStack());
        if (code != null) {
            record(code, "RACCOLTO", p.getUniqueId(), p.getName(), "Raccolto da terra da " + p.getName() + " (" + coords(e.getItem().getLocation()) + ")");
        }
    }

    private static String coords(Location l) {
        if (l == null || l.getWorld() == null) {
            return "?";
        }
        return l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ();
    }

    // ------------------------------------------------------------------ scansione

    /** Risultato di una scansione: codice -> copie viste. */
    private final class Census {
        final Map<String, List<Sighting>> byCode = new LinkedHashMap<>();
        final List<GsStore.Dup> born = new ArrayList<>();
        int codes;
        int stamped;
    }

    public synchronized int[] runCensus(boolean notify) {
        Census c = new Census();
        for (Player p : Bukkit.getOnlinePlayers()) {
            scanPlayer(c, p);
        }
        scanVaults(c);
        for (World w : Bukkit.getWorlds()) {
            scanWorld(c, w);
        }
        analyze(c, notify);
        last = c.byCode;
        lastAt = System.currentTimeMillis();
        c.codes = c.byCode.size();
        int active = 0;
        for (GsStore.Dup d : store.dups) {
            if ("ATTIVO".equals(d.stato)) {
                active++;
            }
        }
        return new int[]{c.codes, c.born.size(), active};
    }

    long lastCensusAt() {
        return lastAt;
    }

    private void scanPlayer(Census c, Player p) {
        PlayerInventory pi = p.getInventory();
        int held = pi.getHeldItemSlot();
        String hk = "P:" + p.getUniqueId();
        int size = Math.min(pi.getSize(), 41);
        for (int i = 0; i < size; i++) {
            ItemStack it = pi.getItem(i);
            if (it == null || it.getType().isAir()) {
                continue;
            }
            final int slot = i;
            String kind = i < 36 ? (i == held ? "MANO" : "INVENTARIO") : i < 40 ? "ARMATURA" : "SECONDA_MANO";
            String where = (kind.equals("MANO") ? "in mano di " : kind.equals("ARMATURA") ? "addosso (armatura) a " : kind.equals("SECONDA_MANO") ? "nella seconda mano di "
                    : "nell'inventario di ") + p.getName();
            Loc pl = new Loc(kind, hk, hk + ":" + i, where, p.getUniqueId(), p.getName(), n -> pi.setItem(slot, n), () -> pi.setItem(slot, null));
            pl.go = goPlayer(p.getUniqueId(), false);
            see(c, it, pl);
        }
        ItemStack cur = p.getItemOnCursor();
        if (cur != null && !cur.getType().isAir()) {
            see(c, cur, new Loc("CURSORE", hk, hk + ":cursore", "sul cursore di " + p.getName(), p.getUniqueId(), p.getName(),
                    n -> p.setItemOnCursor(n), () -> p.setItemOnCursor(null)));
        }
        Inventory ender = p.getEnderChest();
        String ek = "E:" + p.getUniqueId();
        for (int i = 0; i < ender.getSize(); i++) {
            ItemStack it = ender.getItem(i);
            if (it == null || it.getType().isAir()) {
                continue;
            }
            final int slot = i;
            Loc el = new Loc("ENDERCHEST", ek, ek + ":" + i, "nell'enderchest di " + p.getName(), p.getUniqueId(), p.getName(),
                    n -> ender.setItem(slot, n), () -> ender.setItem(slot, null));
            el.go = goPlayer(p.getUniqueId(), true);
            see(c, it, el);
        }
    }

    private void scanVaults(Census c) {
        VaultManager vm = plugin.getVault();
        if (vm == null) {
            return;
        }
        vm.forEachStored((owner, page, slot, item) -> {
            String name = nameOf(owner);
            String hk = "V:" + owner;
            see(c, item, new Loc("DEPOSITO", hk, hk + ":" + page + ":" + slot, "nel deposito di " + name + " (vault " + (page + 1) + ")", owner, name,
                    n -> vm.replaceStored(owner, page, slot, n), () -> vm.replaceStored(owner, page, slot, null)));
        });
    }

    private void scanWorld(Census c, World w) {
        for (Chunk ch : w.getLoadedChunks()) {
            try {
                for (BlockState st : ch.getTileEntities(false)) {
                    Inventory inv = null;
                    if (st instanceof Chest chest) {
                        inv = chest.getBlockInventory();
                    } else if (st instanceof Container ct) {
                        inv = ct.getInventory();
                    }
                    if (inv == null) {
                        continue;
                    }
                    String where = "in un contenitore (" + st.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ') + ") a "
                            + w.getName() + " " + st.getX() + " " + st.getY() + " " + st.getZ();
                    String hk = "C:" + w.getName() + ":" + st.getX() + ":" + st.getY() + ":" + st.getZ();
                    scanInventory(c, inv, "CHEST", hk, where, goBlock(w.getName(), st.getX(), st.getY(), st.getZ()));
                }
            } catch (RuntimeException ex) {
                // chunk che cambia mentre lo si legge: lo si salta fino alla prossima scansione
            }
        }
        for (Entity e : w.getEntities()) {
            try {
                scanEntity(c, e);
            } catch (RuntimeException ex) {
                // entita' sparita durante la scansione
            }
        }
    }

    private void scanInventory(Census c, Inventory inv, String kind, String hk, String where) {
        scanInventory(c, inv, kind, hk, where, null);
    }

    private void scanInventory(Census c, Inventory inv, String kind, String hk, String where, Consumer<Player> go) {
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) {
                continue;
            }
            final int slot = i;
            Loc lc = new Loc(kind, hk, hk + ":" + i, where, null, "", n -> inv.setItem(slot, n), () -> inv.setItem(slot, null));
            lc.go = go;
            see(c, it, lc);
        }
    }

    /** "Vai" verso l'inventario / enderchest di un player online: lo apre allo staff. */
    private Consumer<Player> goPlayer(UUID id, boolean ender) {
        return staff -> {
            Player t = Bukkit.getPlayer(id);
            if (t == null) {
                GuiMsg.send(plugin, staff, "&cIl player non è online: non posso aprire il suo inventario.");
                return;
            }
            staff.openInventory(ender ? t.getEnderChest() : t.getInventory());
        };
    }

    /** "Vai" verso un contenitore del mondo: teletrasporta lo staff accanto e lo apre. */
    private Consumer<Player> goBlock(String world, int x, int y, int z) {
        return staff -> {
            World ww = Bukkit.getWorld(world);
            if (ww == null) {
                GuiMsg.send(plugin, staff, "&cIl mondo non c'è più: non posso andare lì.");
                return;
            }
            Location bl = new Location(ww, x, y, z);
            staff.teleport(bl.clone().add(0.5, 1.0, 0.5));
            BlockState bs = bl.getBlock().getState();
            if (bs instanceof Container ct) {
                staff.openInventory(ct.getInventory());
            } else {
                GuiMsg.send(plugin, staff, "&cIl contenitore non c'è più (ti ho portato nel punto).");
            }
        };
    }

    /** Elimina DEFINITIVAMENTE dall'inventario dello staff l'oggetto col codice dato (gia' confiscato). Ritorna false se non lo ha. */
    public boolean deleteHeld(Player staff, String code) {
        PlayerInventory inv = staff.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir() || !code.equals(codeOf(it))) {
                continue;
            }
            ItemStack removed = it.clone();
            inv.setItem(i, null);
            GsStore.Rec r = store.rec(code);
            GsStore.Seq q = new GsStore.Seq();
            q.id = store.nextSeqId();
            q.ts = System.currentTimeMillis();
            q.code = code;
            q.nome = r == null ? code : r.nome;
            q.staff = staff.getName();
            q.motivo = "eliminato definitivamente dopo la confisca";
            q.stato = "ELIMINATO";
            q.holderNome = staff.getName();
            q.b64 = Base64.getEncoder().encodeToString(removed.serializeAsBytes());
            store.seqs.add(q);
            if (r != null) {
                r.stato = "ELIMINATO";
                r.posKey = "";
                r.posDesc = "eliminato";
            }
            record(code, "ELIMINATO", staff.getUniqueId(), staff.getName(), "Eliminato definitivamente da " + staff.getName() + " (era stato confiscato)");
            store.dirty = true;
            store.save();
            return true;
        }
        return false;
    }

    private void scanEntity(Census c, Entity e) {
        if (e instanceof Player) {
            return;
        }
        String at = coords(e.getLocation());
        if (e instanceof Item item) {
            see(c, item.getItemStack(), new Loc("TERRA", "D:" + e.getUniqueId(), "D:" + e.getUniqueId(), "a terra a " + at, null, "",
                    n -> item.setItemStack(n), item::remove));
        } else if (e instanceof ItemFrame frame) {
            see(c, frame.getItem(), new Loc("CORNICE", "F:" + e.getUniqueId(), "F:" + e.getUniqueId(), "in una cornice a " + at, null, "",
                    frame::setItem, () -> frame.setItem(null)));
        } else if (e instanceof ArmorStand stand) {
            EntityEquipment eq = stand.getEquipment();
            if (eq != null) {
                for (EquipmentSlot es : new EquipmentSlot[]{EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    final EquipmentSlot slot = es;
                    ItemStack it = eq.getItem(es);
                    if (it != null && !it.getType().isAir()) {
                        see(c, it, new Loc("ENTITA", "M:" + e.getUniqueId(), "M:" + e.getUniqueId() + ":" + es.name(), "su un armor stand a " + at, null, "",
                                n -> eq.setItem(slot, n), () -> eq.setItem(slot, null)));
                    }
                }
            }
        } else if (e instanceof InventoryHolder ih && ih.getInventory() != null) {
            scanInventory(c, ih.getInventory(), "ENTITA", "M:" + e.getUniqueId(),
                    "in " + e.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ') + " a " + at);
        }
    }

    /** Registra una copia vista; gli oggetti senza codice ma del plugin ricevono il codice adesso. */
    private void see(Census c, ItemStack it, Loc loc) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) {
            return;
        }
        ItemMeta meta = it.getItemMeta();
        if (meta instanceof BlockStateMeta && it.getType().name().endsWith("SHULKER_BOX")) {
            seeShulker(c, it, loc);
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String code = pdc.get(kCode, PersistentDataType.STRING);
        ItemStack shown = it;
        if (code == null) {
            String tipo = tipoOf(pdc);
            if (tipo == null || !tracked(tipo) || it.getAmount() != 1 || !enabled()) {
                return;
            }
            ItemStack ns = stampNew(it, tipo, "trovato senza codice (oggetto precedente a Global Search o creato fuori dai punti tracciati)",
                    loc.holder, loc.holderName, loc.where);
            code = codeOf(ns);
            loc.replace.accept(ns);
            c.stamped++;
            shown = ns;
            pdc = ns.getItemMeta().getPersistentDataContainer();
        }
        Integer dn = pdc.get(kDup, PersistentDataType.INTEGER);
        String tipo = tipoOf(pdc);
        c.byCode.computeIfAbsent(code, k -> new ArrayList<>()).add(new Sighting(code, tipo == null ? "" : tipo, it.getAmount(), dn == null ? 0 : dn, shown.clone(), loc));
    }

    private void seeShulker(Census c, ItemStack box, Loc parent) {
        try {
            BlockStateMeta bm = (BlockStateMeta) box.getItemMeta();
            if (!(bm.getBlockState() instanceof ShulkerBox sb)) {
                return;
            }
            ItemStack[] content = sb.getInventory().getContents();
            ItemStack[] cur = {box};
            for (int i = 0; i < content.length; i++) {
                ItemStack in = content[i];
                if (in == null || in.getType().isAir() || !in.hasItemMeta()) {
                    continue;
                }
                final int idx = i;
                Consumer<ItemStack> rep = ni -> {
                    ItemStack parentCopy = cur[0].clone();
                    BlockStateMeta pm = (BlockStateMeta) parentCopy.getItemMeta();
                    ShulkerBox st = (ShulkerBox) pm.getBlockState();
                    st.getInventory().setItem(idx, ni);
                    pm.setBlockState(st);
                    parentCopy.setItemMeta(pm);
                    cur[0] = parentCopy;
                    parent.replace.accept(parentCopy);
                };
                see(c, in, new Loc(parent.kind, parent.holderKey, parent.key + "/S" + idx, "dentro una shulker (" + parent.where + ")",
                        parent.holder, parent.holderName, rep, () -> rep.accept(null)));
            }
        } catch (RuntimeException ex) {
            // shulker illeggibile: si salta
        }
    }

    /** Da' un codice nuovo a un oggetto del plugin che non ce l'ha e lo scrive nel registro. Ritorna la copia con il codice (l'originale non cambia). */
    private ItemStack stampNew(ItemStack it, String tipo, String origine, UUID holder, String holderName, String where) {
        String code = newCode();
        ItemStack ns = it.clone();
        ItemMeta nm = ns.getItemMeta();
        nm.getPersistentDataContainer().set(kCode, PersistentDataType.STRING, code);
        ns.setItemMeta(nm);
        GsStore.Rec r = new GsStore.Rec();
        r.code = code;
        r.tipo = tipo;
        r.nome = plainName(ns);
        r.origine = origine;
        r.creatoDa = "sconosciuto";
        r.creato = System.currentTimeMillis();
        store.items.put(code, r);
        record(code, "CODICE_ASSEGNATO", holder, holderName == null || holderName.isEmpty() ? "sistema" : holderName, "Codice assegnato: " + where);
        return ns;
    }

    /** true se e' un oggetto del plugin (riconosciuto dal marchio) tracciabile ma in pila di piu' pezzi senza codice. */
    boolean isUncodedStack(ItemStack it) {
        String tipo = tipoOf(it);
        return it != null && it.getAmount() > 1 && codeOf(it) == null && tipo != null && tracked(tipo);
    }

    /**
     * /gsearch cerca con un oggetto del plugin che non ha codice (precedente a Global Search): gli da' il codice adesso, cosi' si puo' cercare.
     * Solo pezzi singoli. Ritorna il codice, null se non e' un oggetto tracciabile.
     */
    String stampHeld(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        String tipo = tipoOf(hand);
        if (tipo == null || !tracked(tipo) || hand.getAmount() != 1) {
            return null;
        }
        ItemStack ns = stampNew(hand, tipo, "codice assegnato con /gsearch cerca (oggetto senza codice)", p.getUniqueId(), p.getName(), "in mano a " + p.getName());
        p.getInventory().setItemInMainHand(ns);
        store.dirty = true;
        return codeOf(ns);
    }

    // ------------------------------------------------------------------ copia in creativa: intercettata subito

    /**
     * Rotellina (clic centrale) in creativa su un oggetto con codice: il server di solito mette sul cursore una pila piena (64) con lo STESSO codice.
     * Qui l'evento (InventoryClickEvent, azione CLONE_STACK) si ferma e al posto della pila si da' UN pezzo, gia' marcato come duplicato con il suo numero di copia.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCloneStack(InventoryClickEvent e) {
        if (e.getAction() != InventoryAction.CLONE_STACK || !(e.getWhoClicked() instanceof Player p) || !enabled()) {
            return;
        }
        ItemStack src = e.getCurrentItem();
        if (src == null || src.getType().isAir()) {
            return;
        }
        String code = codeOf(src);
        String tipo = tipoOf(src);   // solo oggetti riconoscibili dal loro marchio: un oggetto con solo il modello CMD puo' essere di un altro plugin
        if (code == null && (tipo == null || !tracked(tipo))) {
            return;   // non e' un oggetto tracciato: la rotellina fa quello che fa sempre
        }
        e.setCancelled(true);
        ItemStack source = src.clone();
        if (code == null) {
            // oggetto del plugin senza codice: prima il codice all'originale, poi la copia e' un duplicato
            ItemStack st = stampNew(src, tipo, "trovato senza codice (copiato in creativa)", p.getUniqueId(), p.getName(), "in mano a " + p.getName());
            org.bukkit.inventory.Inventory ci = e.getClickedInventory();
            if (ci != null) {
                ci.setItem(e.getSlot(), st);
            }
            source = st;
        }
        ItemStack copy = creativeCopy(p, source, "rotellina");
        if (copy == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.getItemOnCursor().getType().isAir()) {
                p.setItemOnCursor(copy);
            } else {
                for (ItemStack extra : p.getInventory().addItem(copy).values()) {
                    p.getWorld().dropItem(p.getLocation(), extra);
                }
            }
            runCensusSafe();
        });
    }

    /**
     * Creativa: il client mette (o butta) un oggetto con codice. Se e' una pila di piu' pezzi o se lo stesso pezzo e' gia' in un altro slot dell'inventario,
     * e' una copia: diventa UN pezzo marcato duplicato (numero copia nuovo) PRIMA che entri nell'inventario o cada a terra.
     * Nota: uno spostamento vero e proprio in creativa arriva come due eventi (slot vecchio svuotato, slot nuovo riempito) e non e' una copia.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreative(InventoryCreativeEvent e) {
        if (!enabled() || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        ItemStack cur = e.getCursor();
        if (cur == null || cur.getType().isAir()) {
            return;
        }
        String code = codeOf(cur);
        if (code == null) {
            return;
        }
        ItemStack there = e.getCurrentItem();
        boolean unchanged = there != null && code.equals(codeOf(there)) && dupOf(there) == dupOf(cur) && there.getAmount() == cur.getAmount();
        if (unchanged) {
            return;
        }
        boolean copy = cur.getAmount() > 1 || heldElsewhere(p, code, dupOf(cur));
        if (!copy) {
            Bukkit.getScheduler().runTask(plugin, this::runCensusSafe);   // spostamento vero: la scansione al tick dopo aggiorna dove sta
            return;
        }
        ItemStack fixed = creativeCopy(p, cur, "creativa");
        if (fixed != null) {
            e.setCursor(fixed);
            Bukkit.getScheduler().runTask(plugin, this::runCensusSafe);
        }
    }

    private boolean heldElsewhere(Player p, String code, int dup) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (it != null && !it.getType().isAir() && code.equals(codeOf(it)) && dupOf(it) == dup) {
                return true;
            }
        }
        return false;
    }

    private void runCensusSafe() {
        try {
            runCensus(true);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("GlobalSearch: scansione dopo copia in creativa fallita: " + ex);
        }
    }

    /**
     * Registra una copia fatta in creativa e ritorna il pezzo da dare: UN solo pezzo, stesso codice, gs_dup = nuovo numero di copia.
     * Scrive la storia ("Copiato in creativa da X"), aggiunge la copia ai duplicati attivi e avvisa subito lo staff (messaggio + staffboard).
     */
    private ItemStack creativeCopy(Player p, ItemStack source, String how) {
        String code = codeOf(source);
        if (code == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        GsStore.Rec r = store.rec(code);
        if (r == null) {
            r = new GsStore.Rec();
            r.code = code;
            r.tipo = tipoOf(source) == null ? "" : tipoOf(source);
            r.nome = plainName(source);
            r.origine = "codice non presente nel registro (copiato in creativa)";
            r.creatoDa = "sconosciuto";
            r.creato = now;
            store.items.put(code, r);
        }
        int n = ++r.dupCount;
        dupTotals.put(code, r.dupCount);
        ItemStack copy = source.clone();
        copy.setAmount(1);
        ItemMeta m = copy.getItemMeta();
        m.getPersistentDataContainer().set(kDup, PersistentDataType.INTEGER, n);
        copy.setItemMeta(m);
        String where = "nell'inventario di " + p.getName() + " (copiato in creativa)";
        Loc loc = new Loc("INVENTARIO", "P:" + p.getUniqueId(), "P:" + p.getUniqueId() + ":creativa", where, p.getUniqueId(), p.getName(), x -> { }, () -> { });
        GsStore.Dup d = newDup(r, n, new Sighting(code, r.tipo, 1, n, copy, loc), now);
        record(code, "COPIA_CREATIVA", p.getUniqueId(), p.getName(), t("storia-copia-creativa", "holder", p.getName(), "n", String.valueOf(n), "dove", how));
        store.dirty = true;
        notifyDup(r, d, true);
        return copy;
    }

    // ------------------------------------------------------------------ analisi: duplicati

    private GsStore.Dup findDup(String code, int n) {
        for (GsStore.Dup d : store.dups) {
            if (d.n == n && d.code.equals(code)) {
                return d;
            }
        }
        return null;
    }

    private void analyze(Census c, boolean notify) {
        long now = System.currentTimeMillis();
        Map<UUID, int[]> rank = new HashMap<>();
        for (Map.Entry<String, List<Sighting>> e : c.byCode.entrySet()) {
            String code = e.getKey();
            List<Sighting> list = e.getValue();
            GsStore.Rec r = store.rec(code);
            if (r == null) {
                r = new GsStore.Rec();
                r.code = code;
                r.tipo = list.get(0).tipo;
                r.nome = plainName(list.get(0).item);
                r.origine = "codice non presente nel registro (copiato da un altro server o registro perso)";
                r.creatoDa = "sconosciuto";
                r.creato = now;
                store.items.put(code, r);
                record(code, "CODICE_ASSEGNATO", null, "sistema", "Codice trovato ma non registrato: " + list.get(0).loc.where);
            }
            r.lastSeen = now;
            List<Sighting> plain = new ArrayList<>();
            for (Sighting s : list) {
                if (s.dupN == 0) {
                    plain.add(s);
                } else {
                    GsStore.Dup d = findDup(code, s.dupN);
                    if (d == null) {
                        d = newDup(r, s.dupN, s, now);
                    } else {
                        if (!"ATTIVO".equals(d.stato)) {
                            d.stato = "ATTIVO";
                            d.risoltoTs = 0;
                        }
                        refreshDup(d, s, now);
                    }
                    countRank(rank, s, true);
                }
            }
            Sighting original = null;
            List<Sighting> fresh = new ArrayList<>();
            if (!"OK".equals(r.stato)) {
                fresh.addAll(plain);
            } else if (!plain.isEmpty()) {
                original = pickOriginal(r, plain);
                for (Sighting s : plain) {
                    if (s != original) {
                        fresh.add(s);
                    }
                }
                if (original.amount > 1) {
                    fresh.add(original);   // pila di piu' pezzi con lo stesso codice: sono copie
                    original = null;
                }
            }
            for (Sighting s : fresh) {
                int n = ++r.dupCount;
                dupTotals.put(code, r.dupCount);
                ItemStack marked = s.item.clone();
                ItemMeta m = marked.getItemMeta();
                m.getPersistentDataContainer().set(kDup, PersistentDataType.INTEGER, n);
                marked.setItemMeta(m);
                s.loc.replace.accept(marked);
                GsStore.Dup d = newDup(r, n, s, now);
                c.born.add(d);
                String why = !"OK".equals(r.stato) ? " (codice gia' " + r.stato.toLowerCase(Locale.ROOT) + ")" : "";
                record(code, "DUPLICATO", s.loc.holder, s.loc.holderName.isEmpty() ? "sistema" : s.loc.holderName,
                        "Copia numero " + n + " rilevata: " + s.loc.where + why);
                countRank(rank, s, true);
                if (notify) {
                    notifyDup(r, d);
                }
            }
            if (original != null) {
                countRank(rank, original, false);
                Loc l = original.loc;
                if (!l.holderKey.equals(r.posKey)) {
                    if (!r.posKey.isEmpty()) {
                        boolean pp = r.posKey.startsWith("P:") && l.holderKey.startsWith("P:");
                        record(code, pp ? "SCAMBIO" : "SPOSTATO", l.holder, l.holderName.isEmpty() ? "sistema" : l.holderName,
                                (pp ? "Passato da " + r.holderNome + " a " + l.holderName + " (scambio, trade o consegna)" : "Spostato: da " + r.posDesc + " a " + l.where));
                    }
                    r.posSince = now;
                }
                r.posKey = l.holderKey;
                r.posTipo = l.kind;
                r.posDesc = l.where;
                r.holderUuid = l.holder == null ? "" : l.holder.toString();
                r.holderNome = l.holderName;
                store.dirty = true;
            }
        }
        // copie che non si vedono piu' = risolte
        for (GsStore.Dup d : store.dups) {
            if (!"ATTIVO".equals(d.stato)) {
                continue;
            }
            boolean seen = false;
            List<Sighting> l = c.byCode.get(d.code);
            if (l != null) {
                for (Sighting s : l) {
                    if (s.dupN == d.n) {
                        seen = true;
                        break;
                    }
                }
            }
            if (!seen) {
                d.stato = "RISOLTO";
                d.risoltoTs = now;
                store.dirty = true;
            }
        }
        List<RankRow> rows = new ArrayList<>();
        for (Map.Entry<UUID, int[]> e : rank.entrySet()) {
            rows.add(new RankRow(e.getKey(), nameOf(e.getKey()), e.getValue()[0], e.getValue()[1]));
        }
        rows.sort(Comparator.comparingInt((RankRow x) -> x.inventory() * 1000 + x.ender()).reversed());
        ranking = rows;
        store.dirty = true;
    }

    private void countRank(Map<UUID, int[]> rank, Sighting s, boolean dup) {
        if (!dup || s.loc.holder == null) {
            return;
        }
        int[] a = rank.computeIfAbsent(s.loc.holder, k -> new int[2]);
        if (s.loc.kind.equals("ENDERCHEST") || s.loc.kind.equals("DEPOSITO")) {
            a[1]++;
        } else {
            a[0]++;
        }
    }

    private Sighting pickOriginal(GsStore.Rec r, List<Sighting> plain) {
        if (plain.size() == 1) {
            return plain.get(0);
        }
        List<Sighting> sorted = new ArrayList<>(plain);
        sorted.sort(Comparator.comparing((Sighting s) -> s.loc.key));
        for (Sighting s : sorted) {
            if (!r.posKey.isEmpty() && s.loc.holderKey.equals(r.posKey)) {
                return s;
            }
        }
        for (Sighting s : sorted) {
            if (!r.holderUuid.isEmpty() && s.loc.holder != null && s.loc.holder.toString().equals(r.holderUuid)) {
                return s;
            }
        }
        return sorted.get(0);
    }

    private GsStore.Dup newDup(GsStore.Rec r, int n, Sighting s, long now) {
        GsStore.Dup d = new GsStore.Dup();
        d.code = r.code;
        d.n = n;
        d.ts = now;
        d.nome = r.nome;
        d.tipo = r.tipo;
        refreshDup(d, s, now);
        store.dups.add(d);
        return d;
    }

    private void refreshDup(GsStore.Dup d, Sighting s, long now) {
        if (!s.loc.holderKey.equals(d.posKey)) {
            d.posSince = now;
        }
        d.posKey = s.loc.holderKey;
        d.posTipo = s.loc.kind;
        d.posDesc = s.loc.where;
        d.holderUuid = s.loc.holder == null ? "" : s.loc.holder.toString();
        d.holderNome = s.loc.holderName;
    }

    private void notifyDup(GsStore.Rec r, GsStore.Dup d) {
        notifyDup(r, d, false);
    }

    private void notifyDup(GsStore.Rec r, GsStore.Dup d, boolean creative) {
        String holder = d.holderNome.isEmpty() ? "nessun player" : d.holderNome;
        String board = creative
                ? t("annuncio-copia-creativa", "nome", r.nome, "codice", r.code, "n", String.valueOf(d.n), "holder", holder)
                : t("annuncio-duplicato", "nome", r.nome, "codice", r.code, "n", String.valueOf(d.n), "holder", holder, "dove", d.posDesc);
        if (plugin.getStaffBoard() != null) {
            plugin.getStaffBoard().postSystemAnnouncement("Global Search", "GSCODE:" + r.code + "|" + board);
        }
        String text = creative
                ? t("copia-creativa", "nome", r.nome, "n", String.valueOf(d.n), "holder", holder, "codice", r.code)
                : t("nuovo-duplicato", "nome", r.nome, "n", String.valueOf(d.n), "holder", holder, "dove", d.posDesc);
        Component msg = plugin.text(text)
                .clickEvent(ClickEvent.runCommand("/gsearch codice " + r.code))
                .hoverEvent(HoverEvent.showText(plugin.text(creative
                        ? t("copia-creativa-hover", "nome", r.nome, "n", String.valueOf(d.n), "holder", holder)
                        : t("nuovo-duplicato-hover", "nome", r.nome, "n", String.valueOf(d.n), "holder", holder, "dove", d.posDesc))));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isStaff(p)) {
                p.sendMessage(msg);
            }
        }
    }

    // ------------------------------------------------------------------ lettura per la GUI

    List<Sighting> sightings(String code) {
        List<Sighting> l = last.get(code);
        return l == null ? List.of() : l;
    }

    /** Copia dell'oggetto senza i segni di Global Search (codice e numero di copia): per le icone delle GUI. */
    ItemStack withoutMarks(ItemStack it) {
        ItemStack c = it.clone();
        ItemMeta m = c.getItemMeta();
        if (m != null) {
            m.getPersistentDataContainer().remove(kCode);
            m.getPersistentDataContainer().remove(kDup);
            c.setItemMeta(m);
        }
        return c;
    }

    List<GsStore.Dup> dups(String tipo, boolean onlyActive) {
        List<GsStore.Dup> out = new ArrayList<>();
        for (GsStore.Dup d : store.dups) {
            if (onlyActive && !"ATTIVO".equals(d.stato)) {
                continue;
            }
            if ("ALTRI".equals(tipo)) {
                if (d.tipo.equals(LANCIAPALLE) || d.tipo.equals(CHIAVE) || d.tipo.equals(BUONO) || d.tipo.equals(ASSEGNO)) {
                    continue;
                }
            } else if (tipo != null && !tipo.isEmpty() && !tipo.equals(d.tipo)) {
                continue;
            }
            out.add(d);
        }
        out.sort(Comparator.comparingLong((GsStore.Dup d) -> d.ts).reversed());
        return out;
    }

    List<RankRow> ranking() {
        return ranking;
    }

    int activeDups() {
        int n = 0;
        for (GsStore.Dup d : store.dups) {
            if ("ATTIVO".equals(d.stato)) {
                n++;
            }
        }
        return n;
    }

    /** Lore per il staff di una copia duplicata: la riga richiesta "Duplicato N volte: questa e' la copia numero N". */
    String dupLore(GsStore.Rec r, int n) {
        return t("lore-duplicato", "tot", String.valueOf(r == null ? n : r.dupCount), "n", String.valueOf(n));
    }

    // ------------------------------------------------------------------ azioni dello staff

    /**
     * Toglie una copia (scelta con la sua chiave di posizione dell'ultima scansione): sequestro (salvata, ripristinabile) o eliminazione.
     * Rifa' una scansione prima, cosi' la copia e' davvero dove si dice.
     */
    public boolean act(Player staff, String code, String locKey, boolean delete, String reason) {
        runCensus(false);
        Sighting target = null;
        for (Sighting s : sightings(code)) {
            if (s.loc.key.equals(locKey)) {
                target = s;
                break;
            }
        }
        GsStore.Rec r = store.rec(code);
        if (target == null || r == null) {
            GuiMsg.send(plugin, staff, t("azione-non-trovata"));
            return false;
        }
        ItemStack removed = target.item.clone();
        String holder = target.loc.holderName.isEmpty() ? target.loc.where : target.loc.holderName;
        target.loc.remove.run();
        long now = System.currentTimeMillis();
        GsStore.Seq q = new GsStore.Seq();
        q.id = store.nextSeqId();
        q.ts = now;
        q.code = code;
        q.nome = r.nome;
        q.staff = staff.getName();
        q.motivo = reason == null ? "" : reason;
        q.stato = delete ? "ELIMINATO" : "SEQUESTRATO";
        q.holderNome = holder;
        q.b64 = Base64.getEncoder().encodeToString(removed.serializeAsBytes());
        store.seqs.add(q);
        if (target.dupN > 0) {
            GsStore.Dup d = findDup(code, target.dupN);
            if (d != null) {
                d.stato = delete ? "ELIMINATO" : "SEQUESTRATO";
                d.risoltoTs = now;
            }
        } else {
            r.stato = delete ? "ELIMINATO" : "SEQUESTRATO";
            r.posKey = "";
            r.posDesc = delete ? "eliminato" : "sequestrato";
        }
        record(code, delete ? "ELIMINATO" : "SEQUESTRATO", staff.getUniqueId(), staff.getName(),
                (delete ? "Eliminata" : "Sequestrata") + " da " + staff.getName() + " la copia" + (target.dupN > 0 ? " numero " + target.dupN : " originale")
                        + " di " + holder + " (" + target.loc.where + ")");
        store.dirty = true;
        store.save();
        GuiMsg.send(plugin, staff, t(delete ? "azione-ok-elimina" : "azione-ok-sequestro", "nome", r.nome, "codice", code, "holder", holder));
        runCensus(false);
        return true;
    }

    /** Rimette nell'inventario dello staff un oggetto sequestrato. */
    public boolean restore(Player staff, GsStore.Seq q) {
        if (!"SEQUESTRATO".equals(q.stato)) {
            return false;
        }
        ItemStack it;
        try {
            it = ItemStack.deserializeBytes(Base64.getDecoder().decode(q.b64));
        } catch (RuntimeException ex) {
            return false;
        }
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.getPersistentDataContainer().remove(kDup);
            it.setItemMeta(m);
        }
        if (!staff.getInventory().addItem(it).isEmpty()) {
            GuiMsg.send(plugin, staff, t("ripristino-pieno"));
            return false;
        }
        q.stato = "RILASCIATO";
        GsStore.Rec r = store.rec(q.code);
        if (r != null && "SEQUESTRATO".equals(r.stato)) {
            r.stato = "OK";
        }
        record(q.code, "RILASCIATO", staff.getUniqueId(), staff.getName(), "Oggetto sequestrato ripristinato da " + staff.getName());
        store.dirty = true;
        GuiMsg.send(plugin, staff, t("ripristino-ok", "nome", q.nome));
        return true;
    }

    ItemStack seizedItem(GsStore.Seq q) {
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(q.b64));
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
