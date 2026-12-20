package it.blockmania;

/**
 * Numero di pagina "N/M" scritto col FONT NORMALE di Minecraft (ascii.png vanilla: bianco con ombra), mai coi font tiny.
 * Usa i font del pack num_y<N> (cifre U+F700..F709, "/" U+F70A, ombra U+F710.. un pixel sotto), stessa quota dei tiny_y<N>.
 */
final class PageNum {

    private static final char BASE = '\uf700';
    private static final char SHADOW = '\uf710';

    private PageNum() {
    }

    /** Scrive plain ("1/3") centrato su cx (pixel immagine) con il font indicato; img = scarto dell'immagine (IMG, di solito -22). */
    static void draw(BlockMania plugin, GuiTitle g, String plain, int cx, int img, String font) {
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (BASE + o));
            sh.append((char) (SHADOW + o));
        }
        int adv = plain.length() * 6;
        int start = cx - (adv - 1) / 2;
        g.at(start + 1 + img, GuiTitle.shadowCode(plugin) + sh, font, adv);
        g.at(start + img, "&f" + n, font, adv);
    }
}
