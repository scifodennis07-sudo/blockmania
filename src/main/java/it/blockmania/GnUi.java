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
        g.at(IMG + dx, "&f" + gl.ch(), gl.font(), gl.adv());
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
}
