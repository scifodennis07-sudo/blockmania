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
 * TOAST dentro la GUI (1.99.7, rifatto in 2.0.5): con una nostra GUI aperta i messaggi di feedback (errore, conferma, avviso, info)
 * non vanno piu' nella action bar / bossbar (sotto il velo della GUI si vedono "annebbiati") ma in UN SOLO riquadro disegnato nel
 * TITOLO della GUI: intero (se non entra in una riga va a capo DENTRO lo stesso riquadro), centrato sopra il pannello, sopra la
 * fascia del titolo e sopra la riga dei pulsanti in alto (mai sui pulsanti, fino a 2 righe; la terza solo per messaggi lunghi).
 * Stessa grafica dell'action bar: sfondo bg_sinistra/centro/destra, icona di stato (new_icons), testo tiny (font gm_*), stesso suono.
 * Compare di colpo e si DISSOLVE (4 livelli di opacita' gia' disegnati nei PNG del pack: niente scorrimento).
 *
 * Tecnica: il titolo dell'inventario viene REINVIATO (ClientboundOpenScreenPacket con lo stesso container id + contenuto) con il titolo
 * originale invariato e DOPO di lui il toast (cosi' si disegna sopra al titolo: la targhetta del titolo non lo copre). La fine del
 * titolo originale la registra GuiTitle.build() (GuiTitle.endOf). Se il titolo non e' fatto con GuiTitle il toast va davanti
 * (disegno di riserva). La GUI non si chiude ne' si riapre (nessun InventoryCloseEvent), il cursore del mouse non si muove.
 * Font: tools/genera_font_toast.py del pack (TOP_ALTO / TOP_BASSO / PASSO / livelli uguali). Se l'invio del titolo non funziona (reflection) si
 * torna al comportamento di prima (bossbar) e si scrive un solo avviso nel log.
 */
public final class GuiToast {

    /** Uguali a tools/genera_font_toast.py del pack. */
    static final int TOP_ALTO = -17;   // 2.3.0: il riquadro a una riga sta tutto SOPRA la targhetta del titolo della GUI, con 2 px d'aria (quelli a piu' righe scendono un po'); font gm_*
    static final int TOP_BASSO = 0;    // schermi piccoli (1280x720 a scala GUI 3: solo 9 px sopra la GUI): il riquadro sta sulla targhetta ma resta dentro lo schermo; font gl_*
    static final int PASSO = 7;
    static final int ROWS = 3;
    static final int LEVELS = 4;

    /** x immagine (256x256) del centro del pannello (pannello da 6 a 184). */
    private static final int CX = 88;   // 95 meno 7: i titoli delle GUI dichiarano 7 px meno dell'avanzamento reale (misurato in CI sul profilo: il riquadro era 7 px a destra)
    /** larghezza massima del riquadro (entra anche a 1280x720 con scala GUI 3, e a scala 4 su 1080p). */
    private static final int MAX_W = 300;
    private static final int ICON_GAP = 3;
    /** tick per ogni livello di dissolvenza */
    private static final int FADE_STEP = 2;

    private static final Pattern ICON = Pattern.compile("\\{icon:([a-zA-Z0-9_]+)}");
    private static final Pattern KEY = Pattern.compile("\\{key:([^}]*)}");

    private final BlockMania plugin;
    private final Map<UUID, State> states = new HashMap<>();
    /** Titolo che il client vede adesso per un inventario il cui titolo e' stato cambiato a posteriori (retitle): quello di Bukkit resta il primo. */
    private final Map<Inventory, Component> retitled = new java.util.WeakHashMap<>();
    private boolean broken;

    private static final class State {
        Inventory inv;
        Component base;
        Integer end;
        String type = "info";
        List<String> lines = List.of();
        String iconChar = "";
        int iconWidth;
        String color = "&f";
        int age;
        int hold;
        int shown = -1;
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
        String iconSrc = iconRaw != null ? iconRaw : cfg.getString("styles." + t + ".icon", "");
        String iconName = iconSrc == null ? "" : iconSrc.trim();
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
        if (s == null) {
            s = new State();
            states.put(id, s);
        }
        s.inv = view.getTopInventory();
        s.base = titleOf(p);
        s.end = GuiTitle.endOf(s.base);
        s.type = t;
        s.lines = lines;
        s.iconChar = iconChar;
        s.iconWidth = iconWidth;
        s.color = color == null || color.isBlank() ? "&f" : color;
        s.hold = (int) Math.max(1, cfg.getDouble("gui-messages.seconds", 3.0) * 20);
        s.age = 0;
        s.shown = -1;   // forza il reinvio con il testo nuovo
        if (s.task != null) {
            s.task.cancel();
        }
        final State fs = s;
        s.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(p, fs), 0L, 1L);
        return true;
    }

    /**
     * Cambia SOLO il titolo della GUI aperta (le GUI che si aggiornano da sole: stamina, numeri, barre...): reinvia il titolo con lo stesso
     * container id, senza chiudere ne' riaprire (nessun InventoryCloseEvent, il mouse non si muove, il toast in corso resta). L'inventario deve
     * essere quello aperto adesso. False = non riuscito: il chiamante riapre l'inventario come faceva prima.
     */
    public boolean retitle(Player p, Inventory inv, Component title) {
        if (p == null || inv == null || title == null || !p.isOnline() || p.getOpenInventory().getTopInventory() != inv) {
            return false;
        }
        State s = states.get(p.getUniqueId());
        if (s != null && s.inv == inv) {
            // c'e' un toast sopra: si ridisegna lui, sul titolo nuovo, al prossimo tick
            retitled.put(inv, title);
            s.base = title;
            s.end = GuiTitle.endOf(title);
            s.shown = -1;
            return true;
        }
        if (!send(p, title)) {
            return false;
        }
        retitled.put(inv, title);
        return true;
    }

    /** Titolo che il giocatore vede adesso nella GUI aperta (tiene conto dei retitle). */
    public Component titleOf(Player p) {
        InventoryView view = p.getOpenInventory();
        Component t = retitled.get(view.getTopInventory());
        return t != null ? t : view.title();
    }

    /** Toglie subito il toast (es. alla chiusura della GUI): niente da reinviare. */
    public void clear(Player p) {
        State s = states.remove(p.getUniqueId());
        if (s != null && s.task != null) {
            s.task.cancel();
        }
    }

    private void tick(Player p, State s) {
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
            s.base = titleOf(p);
            s.end = GuiTitle.endOf(s.base);
            s.shown = -1;
        }
        int age = s.age++;
        int level;
        if (age < s.hold) {
            level = 0;                                   // compare di colpo, intero
        } else {
            level = (age - s.hold) / FADE_STEP + 1;      // poi si dissolve
            if (level >= LEVELS) {
                clear(p);
                send(p, s.base);                         // fine: titolo originale
                return;
            }
        }
        if (level != s.shown) {
            s.shown = level;
            Component title;
            try {
                Component toast = render(s, level);
                title = s.end != null ? Component.empty().append(s.base).append(toast) : Component.empty().append(toast).append(s.base);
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

    /**
     * Famiglia di font del riquadro: "gm" = in ALTO, sopra la targhetta del titolo (predefinito, per 1920x1080 e simili); "gl" = in BASSO, per schermi piccoli
     * (config gui-toast.posizione: basso). Stessi PNG, cambia solo l'altezza (tools/genera_font_toast.py del pack).
     */
    private String family() {
        String pos = plugin.getConfig().getString("gui-toast.posizione", "alto");
        return pos != null && pos.equalsIgnoreCase("basso") ? "gl" : "gm";
    }

    private Component render(State s, int level) {
        GuiTitle g = new GuiTitle(plugin);
        if (s.end != null) {
            g.startAt(s.end);   // il toast viene dopo il titolo originale
        }
        Background bg = plugin.getBackground();
        int rows = Math.max(1, Math.min(ROWS, s.lines.size()));
        int indent = s.iconChar.isEmpty() ? 0 : s.iconWidth + ICON_GAP;
        int content = 0;
        for (String line : s.lines) {
            content = Math.max(content, GnUi.tinyWidth(line));
        }
        int w = Math.max(24, content + indent + 12);
        int x = CX - w / 2;
        // 1) sfondo (un riquadro solo, alto quanto serve), 2) icona, 3) testo
        String m1 = bg.shift(-1);
        char left = (char) (0xe800 + 0x10 * level);
        int pieces = w - 12;
        StringBuilder sb = new StringBuilder("&f").append(left).append(m1);
        for (int i = 0; i < pieces; i++) {
            sb.append((char) (left + 1)).append(m1);
        }
        sb.append((char) (left + 2));
        String fam = family();
        g.at(x + GnUi.IMG, sb.toString(), "minecraft:" + fam + "_b" + rows, pieces + 13);
        if (!s.iconChar.isEmpty()) {
            char ic = (char) (s.iconChar.charAt(0) + 0x100 * level);
            g.at(x + 6 + GnUi.IMG, "&f" + ic, "minecraft:" + fam + "_i" + rows, s.iconWidth);   // icona SEMPRE bianca: colori veri del PNG, mai tinta
        }
        // sfumatura CONTINUA su tutto il messaggio (tutte le righe): ogni lettera prende il suo punto della sfumatura del colore
        int[] grad = s.color.length() == 2 && s.color.charAt(0) == '&' ? plugin.paletteGradient(s.color.charAt(1)) : null;
        int total = 0;
        for (int r = 0; r < rows && r < s.lines.size(); r++) {
            total += s.lines.get(r).replace(" ", "").length();
        }
        int[] seen = {0};
        for (int r = 0; r < rows && r < s.lines.size(); r++) {
            text(g, s.lines.get(r), x + 6 + indent, "minecraft:" + fam + "_t" + r, s.color, level, grad, seen, total);
        }
        if (s.end == null) {
            g.atComponent(0, Component.empty(), 0);   // disegno di riserva (davanti al titolo): il cursore torna all'inizio
        }
        return g.build();
    }

    private static String letters(String text, int base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && ch != ' ' ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    /** Testo PULITO (2.3.0): niente ombra. Prima sotto ogni lettera c'era una copia grigia spostata di 1 px che sullo sfondo scuro faceva un alone sporco. */
    private static void text(GuiTitle g, String line, int x, String font, String color, int level, int[] grad, int[] seen, int total) {
        int main = 0xf500 + 0x200 * level;
        int off = 0;
        for (String w : line.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = GnUi.tinyAdvance(w);
            String L = letters(w, main);
            if (grad == null) {
                g.at(x + off + GnUi.IMG, color + L, font, wa);
            } else {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < L.length(); i++) {
                    double t = total > 1 ? (double) seen[0] / (total - 1) : 0;
                    seen[0]++;
                    sb.append(String.format("&#%02x%02x%02x", Math.round(grad[0] + (grad[3] - grad[0]) * t), Math.round(grad[1] + (grad[4] - grad[1]) * t),
                            Math.round(grad[2] + (grad[5] - grad[2]) * t))).append(L.charAt(i));
                }
                g.at(x + off + GnUi.IMG, sb.toString(), font, wa);
            }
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

    /**
     * Righe da al massimo ROWS, tutte larghe al piu' MAX_W (meno l'icona): il messaggio resta intero in un riquadro solo.
     * Se non basta l'ultima finisce con "...".
     */
    static List<String> wrap(String plain, int indent) {
        int inner = MAX_W - 12 - indent;
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        String[] words = plain.split(" ");
        int wi = 0;
        while (wi < words.length) {
            String w = words[wi];
            if (w.isEmpty()) {
                wi++;
                continue;
            }
            String tryLine = cur.length() == 0 ? w : cur + " " + w;
            if (GnUi.tinyWidth(tryLine) <= inner) {
                cur.setLength(0);
                cur.append(tryLine);
                wi++;
            } else if (cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                // parola piu' larga della riga: si taglia
                String cut = w;
                while (cut.length() > 1 && GnUi.tinyWidth(cut) > inner) {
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
