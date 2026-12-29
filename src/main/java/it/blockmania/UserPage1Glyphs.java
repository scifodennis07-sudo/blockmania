package it.blockmania;

/**
 * Glifi della pagina 1 UNIFICATA del profilo utente (identica allo staffprofile pagina 1, ONDATA 3 punto 6).
 * <p>
 * Collegati ai glifi di Davide4 (maniablock5/docs/ONDATA3_davide.md, sezione (b) e tabella "Glifi rank speciali"), canvas 256x256,
 * avanzamento reale = ultima colonna opaca + 2:
 * - sfondo BG: U+E1C0 font userprofile_pg1o7 (v1.99.4: riquadri barre e 3x2 con celle e cornice della pagina 1/2, celle = slot) (adv 186), parte alta del profilo + riquadro barre + riquadro icone 3x2;
 * - cella GRADO (x14..61, y104..121 = 3 slot della riga 4, 48 px: 2.1.1): font up_grado7 (ascent 28, coordinate immagine), U+E1E0 PLAYER / E1E1 VIP / E1E2 MVP / E1E3 DELUXE / E1E4 ELITE / E1E5 ROYAL (adv 63);
 * - riga rank speciali (celle y122..139 = riga slot 5, x14..61; i pezzi NON sono slot interi: n = 1..4 pezzi larghi 48 / 24 / 16 / 12 px): font up_rk7, U+E1F0 = nessun rank, poi per n = 1..4 rank e posizione p un glifo per rank
 *   (ordine youtuber, streamer, booster, partner): base = U+E1F1 + 4 * (n(n-1)/2 + (p-1)), + indice del rank. Il testo
 *   e' sempre la sigla del pack (YT / STR / BST / PRT; con 4 rank YT / ST / BS / PT);
 * - cornice del riquadro barre e riquadro icone 3x2 (celle da 2 slot, 36x18: slot 39-40 | 41-42 | 43-44 e 48-49 | 50-51 | 52-53) sono nello sfondo; stile delle celle = riquadri della pagina 1/2.
 */
public final class UserPage1Glyphs {

    private UserPage1Glyphs() {}

    /** true: i glifi qui sotto sono quelli veri del pack, il profilo utente ha la pagina 1 unica (2 pagine). */
    public static final boolean READY = true;

    public static final StaffPage2Glyphs.Glyph BG = new StaffPage2Glyphs.Glyph("\ue1c0", "minecraft:userprofile_pg1o7", 186);
    private static final String GRADE_FONT = "minecraft:up_grado7";
    private static final String RANK_FONT = "minecraft:up_rk7";
    private static final char GRADE_BASE = '\ue1e0';
    private static final char RANK_NONE = '\ue1f0';
    private static final char RANK_BASE = '\ue1f1';
    /** Ordine dei rank nei glifi (e da sinistra a destra nella riga). */
    public static final java.util.List<String> RANK_ORDER = java.util.List.of("youtuber", "streamer", "booster", "partner");
    /** Avanzamento reale del glifo per n rank (1..4), posizione p (0..n-1): ultima colonna opaca + 2 (= fine della pillola). */
    private static final int[][] RANK_REAL = {
            {63},
            {39, 63},
            {31, 47, 63},
            {27, 39, 51, 63}
    };

    /** Barra del grado: PLAYER o VIP (null = non disegnata). Resta per compatibilita': vale il grado VIP base. */
    public static StaffPage2Glyphs.Glyph grade(boolean vip) {
        return grade(vip ? "vip" : null);
    }

    /**
     * Barra del grado reale salvato: null = PLAYER, altrimenti uno di SpecialRanks.VIP_GRADES (vip, mvp, deluxe, elite, royal):
     * U+E1E0 PLAYER, E1E1 VIP, E1E2 MVP, E1E3 DELUXE, E1E4 ELITE, E1E5 ROYAL (un grado sconosciuto vale VIP, come SpecialRanks.setVip).
     */
    public static StaffPage2Glyphs.Glyph grade(String gradeOrNull) {
        return new StaffPage2Glyphs.Glyph(String.valueOf(gradeChar(gradeOrNull)), GRADE_FONT, 63);
    }

    /** Carattere della barra del grado nel font up_grado7. */
    static char gradeChar(String gradeOrNull) {
        return (char) (GRADE_BASE + VipGrades.barIndex(gradeOrNull));
    }

    /** Pezzetto pos (0..n-1) di n rank per il rank id; id null = riga grigia "nessun rank". null = non disegnato. */
    public static StaffPage2Glyphs.Glyph rankPiece(int n, int pos, String idOrNull) {
        if (idOrNull == null || n <= 0) {
            return new StaffPage2Glyphs.Glyph(String.valueOf(RANK_NONE), RANK_FONT, 63);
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
