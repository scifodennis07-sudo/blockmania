package it.blockmania;

/**
 * Glifi della pagina 1 UNIFICATA del profilo utente (identica allo staffprofile pagina 1, ONDATA 3 punto 6).
 * <p>
 * Collegati ai glifi di Davide4 (maniablock5/docs/ONDATA3_davide.md, sezione (b) e tabella "Glifi rank speciali"), canvas 256x256,
 * avanzamento reale = ultima colonna opaca + 2:
 * - sfondo BG: U+E1C0 font userprofile_pg1o5 (ONDATA 5) (adv 186), parte alta del profilo + parte bassa dello staffprofile, pannello icone 3x2 alzato;
 * - barra GRADO (x12..107, y90..105): font up_grado, U+E1E0 PLAYER / U+E1E1 VIP (adv 109);
 * - riga rank speciali (y108..123): font up_rk, U+E1F0 = nessun rank, poi per n = 1..4 rank e posizione p un glifo per rank
 *   (ordine youtuber, streamer, booster, partner): base = U+E1F1 + 4 * (n(n-1)/2 + (p-1)), + indice del rank. Con n >= 2 il testo
 *   e' abbreviato dal pack (YT / STR / BST / PRT);
 * - pannello icone 3x2 (x118..177, y87..121) e le due celle neutre della riga 5 sono nello sfondo.
 */
public final class UserPage1Glyphs {

    private UserPage1Glyphs() {}

    /** true: i glifi qui sotto sono quelli veri del pack, il profilo utente ha la pagina 1 unica (2 pagine). */
    public static final boolean READY = true;

    public static final StaffPage2Glyphs.Glyph BG = new StaffPage2Glyphs.Glyph("\ue1c0", "minecraft:userprofile_pg1o5", 186);
    private static final String GRADE_FONT = "minecraft:up_grado5";
    private static final String RANK_FONT = "minecraft:up_rk5";
    private static final char GRADE_BASE = '\ue1e0';
    private static final char RANK_NONE = '\ue1f0';
    private static final char RANK_BASE = '\ue1f1';
    /** Ordine dei rank nei glifi (e da sinistra a destra nella riga). */
    public static final java.util.List<String> RANK_ORDER = java.util.List.of("youtuber", "streamer", "booster", "partner");
    /** Avanzamento reale del glifo per n rank (1..4), posizione p (0..n-1): ultima colonna opaca + 2 (= fine della pillola). */
    private static final int[][] RANK_REAL = {
            {109},
            {61, 109},
            {45, 76, 109},
            {36, 60, 84, 109}
    };

    /** Barra del grado: PLAYER o VIP (null = non disegnata). */
    public static StaffPage2Glyphs.Glyph grade(boolean vip) {
        return new StaffPage2Glyphs.Glyph(String.valueOf((char) (GRADE_BASE + (vip ? 1 : 0))), GRADE_FONT, 109);
    }

    /**
     * Larghezza (in slot, su 6) di ognuno dei pezzetti rank per n rank (1..4): 1 = {6}, 2 = {3,3}, 3 = {2,2,2}, 4 = {2,1,1,2}.
     * Verificato sulle colonne di Davide (n=4: x12..34 / 36..58 / 60..82 / 84..107 sugli slot da 18 px che partono a x7: ogni slot
     * va alla pillola con piu' pixel sopra, quindi 2,1,1,2).
     */
    public static int[] spans(int n) {
        return switch (Math.max(0, Math.min(4, n))) {
            case 0, 1 -> new int[]{6};
            case 2 -> new int[]{3, 3};
            case 3 -> new int[]{2, 2, 2};
            default -> new int[]{2, 1, 1, 2};
        };
    }

    /** Pezzetto pos (0..n-1) di n rank per il rank id; id null = riga grigia "nessun rank". null = non disegnato. */
    public static StaffPage2Glyphs.Glyph rankPiece(int n, int pos, String idOrNull) {
        if (idOrNull == null || n <= 0) {
            return new StaffPage2Glyphs.Glyph(String.valueOf(RANK_NONE), RANK_FONT, 109);
        }
        int idx = RANK_ORDER.indexOf(idOrNull);
        int nn = Math.min(4, n);
        if (idx < 0 || pos < 0 || pos >= nn) {
            return null;
        }
        int code = RANK_BASE + 4 * (nn * (nn - 1) / 2 + pos) + idx;
        return new StaffPage2Glyphs.Glyph(String.valueOf((char) code), RANK_FONT, RANK_REAL[nn - 1][pos]);
    }
}
