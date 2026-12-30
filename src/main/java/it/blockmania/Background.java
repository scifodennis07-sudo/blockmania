package it.blockmania;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Map;
import java.util.TreeMap;

/**
 * Sfondo automatico dietro al testo (actionbar e bossbar).
 *
 * Come funziona: si scrive il bordo sinistro, tanti pezzi centrali quanti servono, il bordo destro,
 * poi si torna indietro con gli spazi negativi e si scrive il testo sopra. Alla fine si avanza di nuovo
 * con gli spazi positivi, cosi' il testo intero ha la stessa larghezza dello sfondo e resta centrato.
 * La larghezza del testo e' calcolata con le misure vere del font di Minecraft (vedi FontMetrics).
 */
public final class Background {

    /** Icone dei blocchi nella bossbar: livelli 1..21, carattere = U+4A00 + livello, avanzamento 14 (13 px + 1; 2.3.0: prima 16 px, ora 13 px ridisegnati a mano nel pack). */
    public static final int BLOCK_ICONS = 21;
    public static final char BLOCK_ICON_BASE = '\u4a00';
    public static final int BLOCK_ICON_ADV = 14;

    private final BlockMania plugin;

    private boolean enabled;
    private boolean actionbar;
    private boolean bossbar;
    private int padding;
    private int adjust;
    private int unknownWidth;
    private final Map<Character, Integer> iconWidths = new java.util.HashMap<>();
    private final Map<String, String> iconChars = new java.util.HashMap<>();

    private String barLeft;
    private String barRight;
    private int barCap;
    private String barFill;
    private String barEmpty;
    private String left;
    private String center;
    private String right;
    private int leftWidth;
    private int centerWidth;
    private int rightWidth;
    // sfondo UNICO alto (testo + barra di caricamento) delle bossbar con la barra sotto
    private boolean panelOn;
    private String panelLeft;
    private String panelCenter;
    private String panelRight;
    private int panelLeftWidth;
    private int panelRightWidth;
    private int panelPad;
    private String keyLeft;
    private String keyCenter;
    private String keyRight;
    private int keyLeftWidth;
    private int keyCenterWidth;
    private int keyRightWidth;

    /** quantita' -> carattere, dal piu' grande al piu' piccolo. */
    private final TreeMap<Integer, String> negative = new TreeMap<>(java.util.Comparator.reverseOrder());
    private final TreeMap<Integer, String> positive = new TreeMap<>(java.util.Comparator.reverseOrder());

    public Background(BlockMania plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        FileConfiguration c = plugin.getConfig();
        enabled = c.getBoolean("background.enabled", true);
        actionbar = c.getBoolean("background.actionbar", true);
        bossbar = c.getBoolean("background.bossbar", true);
        padding = Math.max(0, c.getInt("background.padding", 0));
        adjust = c.getInt("background.adjust", 0);
        unknownWidth = Math.max(1, c.getInt("background.unknown-char-width", 6));
        iconWidths.clear();
        iconChars.clear();
        ConfigurationSection icons = c.getConfigurationSection("background.icons");
        if (icons != null) {
            for (String name : icons.getKeys(false)) {
                String chr = icons.getString(name + ".char", "");
                if (!chr.isEmpty()) {
                    iconChars.put(name.toLowerCase(java.util.Locale.ROOT), chr);
                    iconWidths.put(chr.charAt(0), Math.max(1, icons.getInt(name + ".width", 9)));
                }
            }
        }

        // icone della bossbar staff: se il config persistente del server non ha le chiavi, usa i default del pack.
        // ONDATA 4: icone staff native piccole (U+3CA6..3CAB, width = adv reale da docs/ONDATA4_grafica.md); le vecchie U+3CA0..3CA5 restano.
        String[] staffNames = {"staff_ticket", "staff_task", "staff_notifiche", "staff_player", "staff_staff",
                "staff_notifiche_s", "staff_o4_ticket", "staff_o4_task", "staff_o4_notifiche", "staff_o4_player",
                "staff_o4_staff", "staff_o4_notifiche_s"};
        char[] staffChars = {'\u3ca0', '\u3ca1', '\u3ca2', '\u3ca3', '\u3ca4', '\u3ca5', '\u3ca6', '\u3ca7', '\u3ca8',
                '\u3ca9', '\u3caa', '\u3cab'};
        int[] staffWidths = {13, 13, 12, 12, 12, 12, 10, 10, 10, 10, 10, 8};
        for (int i = 0; i < staffNames.length; i++) {
            if (!iconChars.containsKey(staffNames[i])) {
                iconChars.put(staffNames[i], String.valueOf(staffChars[i]));
                iconWidths.put(staffChars[i], staffWidths[i]);
            }
        }

        // icone dei BLOCCHI 1..21 per la bossbar (13x13 ridisegnati a mano, 1 pixel = 1 pixel, U+4A01..4A15, avanzamento 14)
        for (int n = 1; n <= BLOCK_ICONS; n++) {
            String name = "blocco_" + n;
            if (!iconChars.containsKey(name)) {
                iconChars.put(name, String.valueOf((char) (BLOCK_ICON_BASE + n)));
                iconWidths.put((char) (BLOCK_ICON_BASE + n), BLOCK_ICON_ADV);
            }
        }

        panelOn = c.getBoolean("background.panel.attivo", false);   // nome nuovo: il vecchio "enabled" nei config del server era true
        panelLeft = c.getString("background.panel.left.char", "\u4a80");
        panelCenter = c.getString("background.panel.center.char", "\u4a81");
        panelRight = c.getString("background.panel.right.char", "\u4a82");
        panelLeftWidth = Math.max(0, c.getInt("background.panel.left.width", 4));
        panelRightWidth = Math.max(0, c.getInt("background.panel.right.width", 4));
        panelPad = Math.max(0, c.getInt("background.panel.padding", 3));

        left = c.getString("background.left.char", "\u3c00");
        center = c.getString("background.center.char", "\u3c01");
        right = c.getString("background.right.char", "\u3c02");
        leftWidth = Math.max(0, c.getInt("background.left.width", 6));
        centerWidth = Math.max(1, c.getInt("background.center.width", 1));
        rightWidth = Math.max(0, c.getInt("background.right.width", 6));

        keyLeft = c.getString("background.key.left.char", "\u3c20");
        keyCenter = c.getString("background.key.center.char", "\u3c21");
        keyRight = c.getString("background.key.right.char", "\u3c22");
        keyLeftWidth = Math.max(0, c.getInt("background.key.left.width", 6));
        keyCenterWidth = Math.max(1, c.getInt("background.key.center.width", 1));
        keyRightWidth = Math.max(0, c.getInt("background.key.right.width", 6));

        barFill = c.getString("background.bar.fill", "\u3c10");
        barEmpty = c.getString("background.bar.empty", "\u3c11");
        barLeft = c.getString("background.bar.left", "");
        barRight = c.getString("background.bar.right", "");
        barCap = Math.max(1, c.getInt("background.bar.cap-width", 1));
        if (!c.getBoolean("background.bar.enabled", true)) {
            barFill = "";
            barEmpty = "";
        }

        readSpaces(c.getConfigurationSection("background.negative-spaces"), negative,
                new int[]{1, 2, 3, 4, 5, 6, 16, 32},
                new char[]{'\u2f1e', '\u3400', '\u3401', '\u3402', '\u3403', '\u3404', '\u4977', '\u4978'});
        readSpaces(c.getConfigurationSection("background.positive-spaces"), positive,
                new int[]{1, 2, 4, 8, 16, 32},
                new char[]{'\u3410', '\u3411', '\u3412', '\u3413', '\u3414', '\u3415'});
        plugin.getLogger().info("Sfondo: spazi negativi=" + negative.size() + ", positivi=" + positive.size()
                + ", attivo=" + enabled);
    }

    /**
     * Legge gli spazi dal config. Se il config non si legge (o e' vuoto) usa quelli standard
     * del resource pack, cosi' lo sfondo non si rompe mai.
     */
    private void readSpaces(ConfigurationSection section, TreeMap<Integer, String> target,
                            int[] defaultAmounts, char[] defaultChars) {
        target.clear();
        if (section != null) {
            for (Map.Entry<String, Object> e : section.getValues(false).entrySet()) {
                try {
                    int amount = Integer.parseInt(e.getKey().trim());
                    String chr = e.getValue() == null ? "" : String.valueOf(e.getValue());
                    if (amount > 0 && !chr.isEmpty()) {
                        target.put(amount, chr);
                    }
                } catch (NumberFormatException ignored) {
                    // chiave non numerica: la salto
                }
            }
        }
        if (target.isEmpty()) {
            plugin.getLogger().warning("background: spazi non letti dal config, uso quelli standard.");
            for (int i = 0; i < defaultAmounts.length; i++) {
                target.put(defaultAmounts[i], String.valueOf(defaultChars[i]));
            }
        }
    }

    /** Riepilogo dei caratteri letti (in esadecimale), per controllare che combacino con il pack. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("sx=").append(hex(left)).append(" centro=").append(hex(center)).append(" dx=").append(hex(right));
        sb.append(" | indietro: ");
        for (Map.Entry<Integer, String> e : negative.entrySet()) {
            sb.append(e.getKey()).append("=").append(hex(e.getValue())).append(" ");
        }
        sb.append("| avanti: ");
        for (Map.Entry<Integer, String> e : positive.entrySet()) {
            sb.append(e.getKey()).append("=").append(hex(e.getValue())).append(" ");
        }
        return sb.toString().trim();
    }

    private static String hex(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            sb.append(String.format("%04x", (int) c));
        }
        return sb.toString();
    }

    /** True se le bossbar con la barra di caricamento usano lo sfondo unico alto (testo + barra). */
    public boolean panelEnabled() {
        return enabled && bossbar && panelOn && !negative.isEmpty() && !positive.isEmpty();
    }

    /** Margine in pixel ai due lati del contenuto dentro lo sfondo unico. */
    public int panelPadding() {
        return panelPad;
    }

    /** Larghezza totale (avanzamento) dello sfondo unico con "inner" pixel di centro. */
    public int panelTotal(int inner) {
        return panelLeftWidth + inner + panelRightWidth + 1;
    }

    /** Larghezza del bordo sinistro dello sfondo unico. */
    public int panelLeftWidth() {
        return panelLeftWidth;
    }

    /** Disegna lo sfondo unico (bordo sx, "inner" pezzi centrali, bordo dx); il cursore finisce a panelTotal(inner). Font minecraft:bossbar. */
    public String panelBefore(int inner) {
        StringBuilder sb = new StringBuilder("&f");
        sb.append(panelLeft).append(move(-1));
        String piece = panelCenter + move(-1);
        for (int i = 0; i < inner; i++) {
            sb.append(piece);
        }
        sb.append(panelRight);
        return sb.toString();
    }

    public boolean forActionbar() {
        return enabled && actionbar;
    }

    public boolean forBossbar() {
        return enabled && bossbar;
    }

    // ------------------------------------------------------------------
    //  Misura del testo
    // ------------------------------------------------------------------

    /** Larghezza in pixel di un testo con codici colore (&a, &#rrggbb, &l ...), spazio finale incluso. */
    public int measure(String legacy) {
        int total = 0;
        boolean bold = false;
        for (int i = 0; i < legacy.length(); i++) {
            char c = legacy.charAt(i);
            if (c == '&' && i + 1 < legacy.length()) {
                char n = legacy.charAt(i + 1);
                if (n == '#' && i + 7 < legacy.length() + 0 && isHex(legacy, i + 2, 6)) {
                    bold = false;
                    i += 7;
                    continue;
                }
                char low = Character.toLowerCase(n);
                if ((low >= '0' && low <= '9') || (low >= 'a' && low <= 'f') || low == 'r') {
                    bold = false;
                    i++;
                    continue;
                }
                if (low == 'l') {
                    bold = true;
                    i++;
                    continue;
                }
                if (low == 'k' || low == 'm' || low == 'n' || low == 'o') {
                    i++;
                    continue;
                }
            }
            Integer iconWidth = iconWidths.get(c);
            int keyWidth = KeyIcons.advance(c);   // icone dei tasti (font default, KEY_ICONS.md)
            int w = iconWidth != null ? iconWidth : keyWidth > 0 ? keyWidth : FontMetrics.width(c);
            if (w < 0) {
                w = unknownWidth;
            }
            total += w + (bold && w > 0 ? 1 : 0);
        }
        return total;
    }

    /** Vero se il carattere e' una delle icone di background.icons. */
    public boolean isIcon(char c) {
        return iconWidths.containsKey(c);
    }

    /** Trasforma {icon:nome} nel carattere dell'icona (nome come in background.icons). */
    public String iconMarks(String text) {
        if (text == null || iconChars.isEmpty() || !text.contains("{icon:")) {
            return text;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{icon:([A-Za-z0-9_\\-]+)\\}").matcher(text);
        return m.replaceAll(r -> {
            String chr = iconChars.get(r.group(1).toLowerCase(java.util.Locale.ROOT));
            return java.util.regex.Matcher.quoteReplacement(chr == null ? r.group() : chr);
        });
    }

    private static boolean isHex(String s, int from, int count) {
        if (from + count > s.length()) {
            return false;
        }
        for (int i = from; i < from + count; i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    //  Costruzione
    // ------------------------------------------------------------------

    /** Scrive uno spostamento di "amount" pixel (positivo = avanti, negativo = indietro). */
    private String move(int amount) {
        if (amount == 0) {
            return "";
        }
        TreeMap<Integer, String> table = amount < 0 ? negative : positive;
        int remaining = Math.abs(amount);
        StringBuilder sb = new StringBuilder();
        while (remaining > 0) {
            boolean found = false;
            for (Map.Entry<Integer, String> e : table.entrySet()) {
                if (e.getKey() <= remaining) {
                    sb.append(e.getValue());
                    remaining -= e.getKey();
                    found = true;
                    break;
                }
            }
            if (!found) {
                break; // non esiste uno spazio cosi' piccolo
            }
        }
        return sb.toString();
    }

    /** Mette lo sfondo dietro al testo (versione in una sola stringa, senza togliere l'ombra). */
    public String wrap(String legacy) {
        String[] parts = parts(legacy);
        return parts[0] + legacy + parts[1];
    }

    public boolean removeShadow() {
        return plugin.getConfig().getBoolean("background.remove-shadow", true);
    }

    /**
     * Ritorna {prima, dopo}: la parte che va PRIMA del testo (sfondo + ritorno indietro)
     * e quella che va DOPO (avanzamento). Il testo in mezzo resta com'e'.
     */
    /** Larghezza totale (in pixel) che occupa lo sfondo di questo testo. 0 se non si puo' fare. */
    public int totalOf(String legacy) {
        return totalOf(legacy, false);
    }

    /** Come totalOf; key = sfondo "tasto" (per i comandi tipo shift + F) invece di quello normale. */
    public int totalOf(String legacy, boolean key) {
        int lw = key ? keyLeftWidth : leftWidth;
        int cw = key ? keyCenterWidth : centerWidth;
        int rw = key ? keyRightWidth : rightWidth;
        if (negative.isEmpty() || positive.isEmpty()) {
            return 0;
        }
        int textWidth = measure(legacy);
        if (textWidth <= 0) {
            return 0;
        }
        int visible = Math.max(1, textWidth - 1);
        int centerSpan = Math.max(0, visible + 2 * padding + adjust);
        int pieces = (centerSpan + cw - 1) / cw;
        return lw + pieces * cw + rw + 1;
    }

    /** Spostamento in pixel (positivo = avanti, negativo = indietro). */
    public String shift(int amount) {
        return move(amount);
    }

    /** Distanza in pixel tra due sfondi messi uno accanto all'altro. */
    public int gap() {
        return Math.max(0, plugin.getConfig().getInt("background.gap", 3));
    }

    /**
     * Barra di avanzamento larga "total" pixel. Parte dal punto dove ci si trova (a fine riga),
     * torna all'inizio, disegna la barra e si rimette alla fine.
     */
    public String bar(int total, double progress) {
        return bar(total, progress, null, null);
    }

    /** Come bar(), ma con altri pezzi "pieno" e "vuoto" (per esempio quelli gialli della stamina). */
    public String bar(int total, double progress, String fillChar, String emptyChar) {
        return bar(total, progress, fillChar, emptyChar, 0);
    }

    /**
     * Come sopra, ma la barra e' larga barWidth pixel (0 = larga quanto il testo) e resta centrata sotto il testo.
     * Per avere la stessa lunghezza di una bossbar normale si usa 182.
     */
    public String bar(int total, double progress, String fillChar, String emptyChar, int barWidth) {
        String barFill = fillChar == null || fillChar.isEmpty() ? this.barFill : fillChar;
        String barEmpty = emptyChar == null || emptyChar.isEmpty() ? this.barEmpty : emptyChar;
        if (barFill.isEmpty() || barEmpty.isEmpty() || total < 3 || negative.isEmpty() || positive.isEmpty()) {
            return "";
        }
        int width = barWidth > 0 ? barWidth : total - 1;
        int offset = barWidth > 0 ? (total - 1 - width) / 2 : 0; // barra centrata sotto il testo
        boolean caps = !barLeft.isEmpty() && !barRight.isEmpty() && width > 2 * barCap;
        int inner = caps ? width - 2 * barCap : width;
        int filled = (int) Math.round(Math.max(0.0, Math.min(1.0, progress)) * inner);
        StringBuilder sb = new StringBuilder(move(offset - total));
        String back = move(-1);
        if (caps) {
            sb.append(barLeft).append(back);
        }
        for (int i = 0; i < inner; i++) {
            sb.append(i < filled ? barFill : barEmpty).append(back);
        }
        if (caps) {
            sb.append(barRight).append(back);
        }
        sb.append(move(total - (offset + width)));
        return sb.toString();
    }

    public String[] parts(String legacy) {
        return parts(legacy, -1);
    }

    /**
     * Come parts(legacy), ma se progress e' tra 0 e 1 disegna sotto lo sfondo una barra di avanzamento
     * larga quanto lo sfondo (pezzi "pieni" e "vuoti" presi dal font).
     */
    public String[] parts(String legacy, double progress) {
        return parts(legacy, progress, false);
    }

    public String[] parts(String legacy, double progress, boolean key) {
        String left = key ? this.keyLeft : this.left;
        String center = key ? this.keyCenter : this.center;
        String right = key ? this.keyRight : this.right;
        int leftWidth = key ? keyLeftWidth : this.leftWidth;
        int centerWidth = key ? keyCenterWidth : this.centerWidth;
        int rightWidth = key ? keyRightWidth : this.rightWidth;
        if (negative.isEmpty() || positive.isEmpty()) {
            return new String[]{"", ""};
        }
        int textWidth = measure(legacy);
        if (textWidth <= 0) {
            return new String[]{"", ""};
        }
        // l'ultimo pixel dell'ultima lettera e' vuoto: il testo "visibile" e' 1 pixel in meno
        int visible = Math.max(1, textWidth - 1);
        int centerSpan = Math.max(0, visible + 2 * padding + adjust);
        int pieces = (centerSpan + centerWidth - 1) / centerWidth;

        int total = leftWidth + pieces * centerWidth + rightWidth + 1;
        int textStart = leftWidth + padding;

        StringBuilder before = new StringBuilder("&f");
        before.append(left).append(move(-1));
        String piece = center + move(-1);
        for (int i = 0; i < pieces; i++) {
            before.append(piece);
        }
        before.append(right);
        before.append(move(textStart - total));

        StringBuilder after = new StringBuilder("&f").append(move(total - (textStart + textWidth)));

        if (progress >= 0 && !barFill.isEmpty() && !barEmpty.isEmpty()) {
            int width = total - 1; // larghezza visibile dello sfondo
            boolean caps = !barLeft.isEmpty() && !barRight.isEmpty() && width > 2 * barCap;
            int inner = caps ? width - 2 * barCap : width;
            int filled = (int) Math.round(Math.max(0.0, Math.min(1.0, progress)) * inner);
            after.append(move(-total));
            String back = move(-1);
            if (caps) {
                after.append(barLeft).append(back);
            }
            for (int i = 0; i < inner; i++) {
                after.append(i < filled ? barFill : barEmpty).append(back);
            }
            if (caps) {
                after.append(barRight).append(back);
            }
            after.append(move(total - width));
        }
        return new String[]{before.toString(), after.toString()};
    }
}
