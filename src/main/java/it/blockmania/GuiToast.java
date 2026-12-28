package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TOAST dentro la GUI (1.99.7, ramo gui-messaggi): con una nostra GUI aperta i messaggi di feedback (errore, conferma, avviso, info)
 * non vanno piu' nella action bar / bossbar (sotto il velo/blur della GUI si vedono "annebbiati") ma in un riquadro disegnato nel
 * TITOLO della GUI, accanto al pannello (a destra, all'altezza dei pulsanti in alto: zona sempre libera, nessun pulsante/slot/titolo coperto).
 * Stessa grafica dell'action bar: sfondo bg_sinistra/centro/destra, icona di stato (new_icons), testo tiny a quota fissa (font gm_*).
 *
 * Tecnica: il titolo dell'inventario viene REINVIATO (ClientboundOpenScreenPacket con lo stesso container id + contenuto) con davanti
 * il toast e, dopo, il titolo originale invariato (il cursore torna a 0): la GUI non si chiude ne' si riapre (nessun InventoryCloseEvent),
 * il cursore del mouse non si muove. Il toast e' PRIMA del titolo, quindi non serve conoscere dove finisce il titolo originale.
 * Animazione: entra/esce scorrendo di lato (pochi reinvii del titolo). Font: tools/genera_font_toast.py del pack (Y0/PASSO/RIGHE uguali).
 * Se l'invio del titolo non funziona (reflection) si torna al comportamento di prima (bossbar) e si scrive un solo avviso nel log.
 */
public final class GuiToast {

    /** Uguali a tools/genera_font_toast.py del pack. */
    static final int Y0 = 30;
    static final int PASSO = 16;
    static final int ROWS = 4;

    /** x immagine (256x256) del bordo destro del pannello = 184; il toast parte 6 px piu' in la'. */
    private static final int X_RIGHT = 190;
    /** a sinistra: il riquadro finisce 6 px prima del bordo sinistro del pannello (x immagine 6). */
    private static final int X_LEFT_END = 0;
    /** larghezza massima di un riquadro (entra nel lato libero anche a 1280x720, scala GUI 3). */
    private static final int MAX_W = 114;
    private static final int ICON_GAP = 3;

    private static final int[] DX_IN = {40, 16, 5, 0};
    private static final int[] DX_OUT = {5, 16, 40};
    private static final int STEP = 2;

    private static final Pattern ICON = Pattern.compile("\\{icon:([a-zA-Z0-9_]+)}");
    private static final Pattern KEY = Pattern.compile("\\{key:([^}]*)}");

    private final BlockMania plugin;
    private final Map<UUID, State> states = new HashMap<>();
    private boolean broken;

    private static final class State {
        Inventory inv;
        Component base;
        String type = "info";
        List<String> lines = List.of();
        String iconChar = "";
        int iconWidth;
        String color = "&f";
        int age;
        int hold;
        int shownDx = Integer.MIN_VALUE;
        BukkitTask task;
    }

    public GuiToast(BlockMania plugin) {
        this.plugin = plugin;
    }

    /** True se il giocatore ha aperta una GUI nostra (inventario custom, non cassa/forno/ecc. veri). */
    public boolean isOurGui(Player p) {
        if (p == null) {
            return false;
        }
        InventoryView view = p.getOpenInventory();
        Inventory top = view.getTopInventory();
        if (top.getType() == InventoryType.CRAFTING) {
            return false;
        }
        InventoryHolder h = top.getHolder();
        return !(h instanceof BlockState) && !(h instanceof Entity) && !(h instanceof org.bukkit.block.DoubleChest);
    }

    /**
     * Mostra il messaggio come toast nella GUI. Ritorna false (e non fa nulla) se non c'e' una nostra GUI aperta, se il toast e'
     * spento o non funziona: il chiamante usa allora il canale di prima. iconRaw = "{icon:nome}" o "nome" (null = quella dello stile).
     */
    public boolean show(Player p, String type, String iconRaw, String text) {
        if (broken || p == null || text == null || !plugin.getConfig().getBoolean("gui-toast.enabled", true)) {
            return false;
        }
        if (!Bukkit.isPrimaryThread()) {
            if (!p.isOnline()) {
                return false;
            }
            Bukkit.getScheduler().runTask(plugin, () -> show(p, type, iconRaw, text));
            return true;   // il toast arrivera' dal thread principale
        }
        if (!isOurGui(p)) {
            return false;
        }
        String t = type == null ? "info" : type.toLowerCase(java.util.Locale.ROOT);
        var cfg = plugin.getConfig();
        String color = cfg.getString("styles." + t + ".color", "&f");
        if (iconRaw == null) {
            iconRaw = cfg.getString("styles." + t + ".icon", "");
        }
        String iconName = iconRaw == null ? "" : iconRaw.trim();
        Matcher im = ICON.matcher(iconName);
        if (im.find()) {
            iconName = im.group(1);
        }
        String iconChar = "";
        int iconWidth = 0;
        if (!iconName.isEmpty() && !iconName.equalsIgnoreCase("none")) {
            String ch = cfg.getString("background.icons." + iconName + ".char", "");
            if (ch != null && !ch.isEmpty()) {
                iconChar = ch.substring(0, 1);
                iconWidth = cfg.getInt("background.icons." + iconName + ".width", 12);
            }
        }
        String plain = plainOf(text);
        if (plain.isEmpty()) {
            return false;
        }
        List<String> lines = wrap(plain, iconChar.isEmpty() ? 0 : iconWidth + ICON_GAP);

        UUID id = p.getUniqueId();
        State s = states.get(id);
        InventoryView view = p.getOpenInventory();
        boolean fresh = s == null;
        if (fresh) {
            s = new State();
            s.inv = view.getTopInventory();
            s.base = view.title();
            states.put(id, s);
        } else if (s.inv != view.getTopInventory()) {
            s.inv = view.getTopInventory();
            s.base = view.title();
        }
        boolean anim = cfg.getBoolean("gui-toast.animation", true);
        s.type = t;
        s.lines = lines;
        s.iconChar = iconChar;
        s.iconWidth = iconWidth;
        s.color = color == null || color.isBlank() ? "&f" : color;
        int hold = (int) Math.max(1, cfg.getDouble("gui-messages.seconds", 3.0) * 20);
        s.hold = hold;
        s.age = fresh && anim ? 0 : DX_IN.length * STEP - STEP;   // gia' visibile (o animazione spenta): niente entrata
        s.shownDx = Integer.MIN_VALUE;                              // forza il reinvio con il testo nuovo
        if (s.task != null) {
            s.task.cancel();
        }
        final State fs = s;
        s.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(p, fs, anim), 0L, 1L);
        return true;
    }

    /** Toglie subito il toast (es. alla chiusura della GUI): niente da reinviare. */
    public void clear(Player p) {
        State s = states.remove(p.getUniqueId());
        if (s != null && s.task != null) {
            s.task.cancel();
        }
    }

    private void tick(Player p, State s, boolean anim) {
        if (states.get(p.getUniqueId()) != s) {
            s.task.cancel();
            return;
        }
        if (!p.isOnline() || !isOurGui(p)) {
            clear(p);
            return;
        }
        InventoryView view = p.getOpenInventory();
        if (view.getTopInventory() != s.inv) {
            // la GUI e' stata sostituita (popup, pagina nuova): il toast resta, sul titolo nuovo
            s.inv = view.getTopInventory();
            s.base = view.title();
            s.shownDx = Integer.MIN_VALUE;
        }
        int inEnd = (DX_IN.length - 1) * STEP;
        int outStart = inEnd + s.hold;
        int outEnd = outStart + DX_OUT.length * STEP;
        int age = s.age++;
        int dx;
        if (age < inEnd) {
            dx = anim ? DX_IN[age / STEP] : 0;
        } else if (age < outStart) {
            dx = 0;
        } else if (age < outEnd) {
            dx = anim ? DX_OUT[(age - outStart) / STEP] : 0;
        } else {
            // fine: titolo originale
            clear(p);
            send(p, s.base);
            return;
        }
        if (!anim && age >= outStart && age < outEnd) {
            return;   // senza animazione resta fermo fino alla fine
        }
        if (dx != s.shownDx) {
            s.shownDx = dx;
            Component title;
            try {
                title = Component.empty().append(render(s, dx)).append(s.base);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("GuiToast: disegno non riuscito (" + ex + "): torno alla bossbar");
                broken = true;
                clear(p);
                send(p, s.base);
                return;
            }
            if (!send(p, title)) {
                broken = true;
                clear(p);
                plugin.getLogger().warning("GuiToast: non riesco a reinviare il titolo, uso la bossbar come prima.");
            }
        }
    }

    // ---------------------------------------------------------------- disegno

    private boolean right() {
        return !"left".equalsIgnoreCase(plugin.getConfig().getString("gui-toast.side", "right"));
    }

    private Component render(State s, int dx) {
        GuiTitle g = new GuiTitle(plugin);
        Background bg = plugin.getBackground();
        boolean right = right();
        int rows = Math.min(ROWS, s.lines.size());
        int[] xs = new int[rows];
        int[] ws = new int[rows];
        for (int r = 0; r < rows; r++) {
            int content = GnUi.tinyWidth(s.lines.get(r)) + (r == 0 && !s.iconChar.isEmpty() ? s.iconWidth + ICON_GAP : 0);
            ws[r] = Math.max(24, content + 12);
            xs[r] = right ? X_RIGHT + dx : X_LEFT_END - ws[r] - dx;
        }
        // 1) sfondi (tutti prima: font gm_b* in ordine di riga), 2) icona, 3) testo
        String m1 = bg.shift(-1);
        for (int r = 0; r < rows; r++) {
            int pieces = ws[r] - 12;
            StringBuilder sb = new StringBuilder("&f").append('\ue800').append(m1);
            for (int i = 0; i < pieces; i++) {
                sb.append('\ue801').append(m1);
            }
            sb.append('\ue802');
            g.at(xs[r] + GnUi.IMG, sb.toString(), "minecraft:gm_b" + r, pieces + 13);
        }
        if (!s.iconChar.isEmpty()) {
            g.at(xs[0] + 6 + GnUi.IMG, "&f" + s.iconChar, "minecraft:gm_i", s.iconWidth);
        }
        String shadow = GuiTitle.shadowCode(plugin);
        for (int r = 0; r < rows; r++) {
            int tx = xs[r] + 6 + (r == 0 && !s.iconChar.isEmpty() ? s.iconWidth + ICON_GAP : 0);
            text(g, s.lines.get(r), tx, "minecraft:gm_x" + r, s.color, shadow);
        }
        g.atComponent(0, Component.empty(), 0);   // il cursore torna all'inizio: il titolo originale parte dal suo punto
        return g.build();
    }

    private static final char TINY = '\uf500';
    private static final char TINY_SH = '\uf600';

    private static String letters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && ch != ' ' ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    private static void text(GuiTitle g, String line, int x, String font, String color, String shadow) {
        int off = 0;
        for (String w : line.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = GnUi.tinyAdvance(w);
            g.at(x + off + 1 + GnUi.IMG, shadow + letters(w, TINY_SH), font, wa);
            g.at(x + off + GnUi.IMG, color + letters(w, TINY), font, wa);
            off += wa + 4;
        }
    }

    // ---------------------------------------------------------------- testo

    /** Testo pulito: niente codici colore, {key:x} -> x, {icon:..} tolte, solo caratteri del font tiny. */
    static String plainOf(String text) {
        String t = BlockMania.stripCodes(text);
        t = KEY.matcher(t).replaceAll("$1");
        t = ICON.matcher(t).replaceAll("");
        return GnUi.safe(t);
    }

    /** Righe da al massimo ROWS: la prima e' piu' corta (c'e' l'icona). Se non basta l'ultima finisce con "...". */
    static List<String> wrap(String plain, int firstIndent) {
        int inner = MAX_W - 12;
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        String[] words = plain.split(" ");
        int wi = 0;
        while (wi < words.length) {
            int max = out.isEmpty() ? inner - firstIndent : inner;
            String w = words[wi];
            if (w.isEmpty()) {
                wi++;
                continue;
            }
            String tryLine = cur.length() == 0 ? w : cur + " " + w;
            if (GnUi.tinyWidth(tryLine) <= max) {
                cur.setLength(0);
                cur.append(tryLine);
                wi++;
            } else if (cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                // parola piu' larga della riga: si taglia
                String cut = w;
                while (cut.length() > 1 && GnUi.tinyWidth(cut) > max) {
                    cut = cut.substring(0, cut.length() - 1);
                }
                out.add(cut);
                words[wi] = w.substring(cut.length());
                if (words[wi].isEmpty()) {
                    wi++;
                }
            }
            if (out.size() == ROWS) {
                break;
            }
        }
        if (out.size() < ROWS && cur.length() > 0) {
            out.add(cur.toString());
        } else if (out.size() == ROWS && (wi < words.length || cur.length() > 0)) {
            ellipsis(out, inner);
        }
        if (out.isEmpty()) {
            out.add(plain.isEmpty() ? "-" : plain);
        }
        return out;
    }

    private static void ellipsis(List<String> out, int inner) {
        String last = out.get(out.size() - 1);
        while (last.length() > 1 && GnUi.tinyWidth(last + "...") > inner) {
            last = last.substring(0, last.length() - 1).trim();
        }
        out.set(out.size() - 1, last + "...");
    }

    // ---------------------------------------------------------------- invio del titolo

    /** Reinvia il titolo della finestra aperta (stesso container id) e il contenuto. False se la reflection non funziona. */
    private boolean send(Player p, Component title) {
        try {
            Object handle = p.getClass().getMethod("getHandle").invoke(p);
            Object menu = handle.getClass().getField("containerMenu").get(handle);
            int containerId = menu.getClass().getField("containerId").getInt(menu);
            Object type = menu.getClass().getMethod("getType").invoke(menu);
            Class<?> adv = Class.forName("io.papermc.paper.adventure.PaperAdventure");
            Object vanilla = adv.getMethod("asVanilla", Component.class).invoke(null, title);
            Class<?> packetCls = Class.forName("net.minecraft.network.protocol.game.ClientboundOpenScreenPacket");
            Object packet = packetCls.getConstructor(int.class, Class.forName("net.minecraft.world.inventory.MenuType"),
                    Class.forName("net.minecraft.network.chat.Component")).newInstance(containerId, type, vanilla);
            Object conn = handle.getClass().getField("connection").get(handle);
            conn.getClass().getMethod("send", Class.forName("net.minecraft.network.protocol.Packet")).invoke(conn, packet);
            p.updateInventory();
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            plugin.getLogger().warning("GuiToast: invio titolo non riuscito: " + ex);
            return false;
        }
    }
}
