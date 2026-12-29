package it.blockmania;

/**
 * Aiuti comuni per le GUI nuove (ramo gui-nuove): glifi dei PNG 256x256 delle proposte (GnGlyphs, generato dal pack)
 * e numeri col font normale a quota fissa. Si lavora SEMPRE col cursore reale (come gli sfondi a 186): x immagine = x titolo + 15.
 */
final class GnUi {

    /** Differenza tra x immagine e x del titolo col cursore reale. */
    static final int IMG = -15;
    private static final char NUM = '\uf700';
    private static final char NUM_SH = '\uf710';

    private GnUi() {
    }

    /** Glifo 256x256 con la sua posizione naturale; dx = spostamento orizzontale in pixel (colonne di celle, righe). */
    static void glyph(GuiTitle g, String key, int dx) {
        GnGlyphs.G gl = GnGlyphs.get(key);
        String font = gl.font();
        if (g.layer > 0 && font.startsWith("minecraft:gn_cp_")) {
            font += g.sfx();   // popup sopra popup: stessi disegni, font di uno strato piu' alto
        }
        g.at(IMG + dx, "&f" + gl.ch(), font, gl.adv());
    }

    /** Come glyph() ma senza cambiare font per il livello (velo del popup sopra popup). */
    static void glyphRaw(GuiTitle g, String key) {
        GnGlyphs.G gl = GnGlyphs.get(key);
        g.at(IMG, "&f" + gl.ch(), gl.font(), gl.adv());
    }

    static void glyph(GuiTitle g, String key) {
        glyph(g, key, 0);
    }

    /** Cifre col font normale (font num_y<N>) con ombra, che iniziano alla x immagine indicata. */
    static void digits(BlockMania plugin, GuiTitle g, String plain, int imgX, String font) {
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (NUM + o));
            sh.append((char) (NUM_SH + o));
        }
        int adv = plain.length() * 6;
        g.at(imgX + 1 + IMG, GuiTitle.shadowCode(plugin) + sh, font, adv);
        g.at(imgX + IMG, "&f" + n, font, adv);
    }

    /** Come digits(), centrato su cx (immagine). */
    static void digitsCentered(BlockMania plugin, GuiTitle g, String plain, int cx, String font) {
        int adv = plain.length() * 6;
        digits(plugin, g, plain, cx - (adv - 1) / 2, font);
    }

    // ---------- testo piccolo (tiny) a quota fissa: font gnt_y<N> del pack (lettere alte 5 px da N+1 a N+5, ombra 1 px sotto) ----------
    private static final char TINY = '\uf500';
    private static final char TINY_SH = '\uf600';
    private static final String PUNCT = "!?,.:'-/%()#+";
    private static final int[] PUNCT_ADV = {2, 5, 3, 2, 2, 2, 4, 4, 6, 3, 3, 6, 4};

    /** Solo i caratteri che il font tiny ha (lettere e cifre ASCII, punteggiatura), accenti tolti, spazi singoli. */
    static String safe(String raw) {
        // le vocali accentate (a', e', i', o', u': come nel resto del plugin) restano leggibili anche nel font tiny, che e' solo ASCII
        String src = raw == null ? "" : raw.replace("\u00e0", "a'").replace("\u00e8", "e'").replace("\u00e9", "e'").replace("\u00ec", "i'")
                .replace("\u00f2", "o'").replace("\u00f9", "u'").replace("\u00c8", "E'").replace("\u00c0", "A'");
        String plain = java.text.Normalizer.normalize(src, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        StringBuilder sb = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || PUNCT.indexOf(ch) >= 0) ? ch : ' ');
        }
        return sb.toString().replaceAll(" +", " ").trim();
    }

    static int tinyAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            int pi = PUNCT.indexOf(ch);
            total += pi >= 0 ? PUNCT_ADV[pi] : ch == ' ' ? 4 : (ch == 'i' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static String letters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || PUNCT.indexOf(ch) >= 0) ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    /**
     * Una riga di testo piccolo CENTRATA su cx (x immagine), con le lettere alte da y+1 a y+5 (font gnt_y<y>). color = codice colore
     * ("&f", "&#535353"); shadow = ombra 1 px a destra (come topTitle). Il testo e' accorciato lettera per lettera se supera max px.
     * Sempre dopo tutti i glifi del popup (stesso titolo, cursore reale): i font gnt_* hanno z-order di prima comparsa.
     */
    static void tiny(BlockMania plugin, GuiTitle g, String raw, int cx, int y, int max, String color, boolean shadow) {
        String t = safe(raw);
        while (tinyAdvance(t) > max && t.length() > 1) {
            t = t.substring(0, t.length() - 1).trim();
        }
        if (t.isEmpty()) {
            return;
        }
        String font = "minecraft:gnt_y" + y;
        int st = cx - Math.max(0, tinyAdvance(t) - 1) / 2;
        int off = 0;
        for (String w : t.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            if (shadow) {
                g.at(st + off + 1 + IMG, GuiTitle.shadowCode(plugin) + letters(w, TINY_SH), font, wa);
            }
            g.at(st + off + IMG, color + letters(w, TINY), font, wa);
            off += wa + 4;
        }
    }

    /** Come tiny(), ma con colore dell'ombra a scelta (es. "&#27779F" sotto un pulsante blu). */
    static void tinyShadow(BlockMania plugin, GuiTitle g, String raw, int cx, int y, int max, String color, String shadowColor) {
        String t = safe(raw);
        while (tinyAdvance(t) > max && t.length() > 1) {
            t = t.substring(0, t.length() - 1).trim();
        }
        if (t.isEmpty()) {
            return;
        }
        tinyLeft(g, t, cx - Math.max(0, tinyAdvance(t) - 1) / 2, y, color, shadowColor);
    }

    /** Testo piccolo che INIZIA a x immagine (come L.draw_text delle proposte). shadowColor null = senza ombra. */
    static void tinyLeft(GuiTitle g, String raw, int x, int y, String color, String shadowColor) {
        String t = safe(raw);
        if (t.isEmpty()) {
            return;
        }
        String font = "minecraft:gnt_y" + y;
        int off = 0;
        for (String w : t.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            if (shadowColor != null) {
                g.at(x + off + 1 + IMG, shadowColor + letters(w, TINY_SH), font, wa);
            }
            g.at(x + off + IMG, color + letters(w, TINY), font, wa);
            off += wa + 4;
        }
    }

    /** Come tiny(), centrato come L.draw_text_c(im, s, cx2, ...): x = (cx2 - larghezza visibile) / 2 (es. 189 = centro 94,5). */
    static void tinyC2(BlockMania plugin, GuiTitle g, String raw, int cx2, int y, int max, String color, boolean shadow) {
        String t = safe(raw);
        while (tinyAdvance(t) > max && t.length() > 1) {
            t = t.substring(0, t.length() - 1).trim();
        }
        if (t.isEmpty()) {
            return;
        }
        tinyLeft(g, t, (cx2 - Math.max(0, tinyAdvance(t) - 1)) / 2, y, color, shadow ? GuiTitle.shadowCode(plugin) : null);
    }

    /** Larghezza esatta (px visibili) di un testo tiny: serve per scegliere la variante di targhetta / bottone. */
    static int tinyWidth(String raw) {
        String t = safe(raw);
        return Math.max(0, tinyAdvance(t) - 1);
    }
}
