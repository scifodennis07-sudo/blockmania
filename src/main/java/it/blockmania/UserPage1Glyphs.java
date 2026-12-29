package it.blockmania;

/**
 * Glifi della pagina 1 UNIFICATA del profilo utente (identica allo staffprofile pagina 1, ONDATA 3 punto 6).
 * <p>
 * Collegati ai glifi di Davide4 (maniablock5/docs/ONDATA3_davide.md, sezione (b) e tabella "Glifi rank speciali"), canvas 256x256,
 * avanzamento reale = ultima colonna opaca + 2:
 * - sfondo BG: U+E1C0 font userprofile_pg1o7 (v1.99.4: riquadri barre e 3x2 con celle e cornice della pagina 1/2, celle = slot) (adv 186), parte alta del profilo + riquadro barre + riquadro icone 3x2;
 * - cella GRADO (x14..103, y104..121 = 5 slot della riga 4): font up_grado7 (ascent 28, coordinate immagine), U+E1E0 PLAYER / E1E1 VIP / E1E2 MVP / E1E3 DELUXE / E1E4 ELITE / E1E5 ROYAL (adv 105);
 * - riga rank speciali (celle y122..139 = riga slot 5, larghe quanto i loro slot): font up_rk7, U+E1F0 = nessun rank, poi per n = 1..4 rank e posizione p un glifo per rank
 *   (ordine youtuber, streamer, booster, partner): base = U+E1F1 + 4 * (n(n-1)/2 + (p-1)), + indice del rank. Con n >= 2 il testo
 *   e' abbreviato dal pack (YT / STR / BST / PRT);
 * - cornice del riquadro barre e riquadro icone 3x2 (celle 18x18 = slot 42..44 / 51..53) sono nello sfondo; stile delle celle = riquadri della pagina 1/2.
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
            {105},
            {69, 105},
            {51, 69, 105},
            {33, 69, 87, 105}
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
        return new StaffPage2Glyphs.Glyph(String.valueOf(gradeChar(gradeOrNull)), GRADE_FONT, 105);
    }

    /** Carattere della barra del grado nel font up_grado7. */
    static char gradeChar(String gradeOrNull) {
        return (char) (GRADE_BASE + VipGrades.barIndex(gradeOrNull));
    }

    /**
     * Larghezza (in slot, su 5) di ognuno dei pezzetti rank per n rank (1..4): 1 = {5}, 2 = {3,2}, 3 = {2,1,2}, 4 = {1,2,1,1}.
     * Le pillole disegnate (x12..107) coprono le colonne 0..4 della griglia a passo 18 (celle x14+18c .. 31+18c): ogni slot va alla pillola
     * con piu' pixel dentro la sua cella (verifica: tools/verifica_slot_profilo.py nel pack).
     */
    public static int[] spans(int n) {
        return switch (Math.max(0, Math.min(4, n))) {
            case 0, 1 -> new int[]{5};
            case 2 -> new int[]{3, 2};
            case 3 -> new int[]{2, 1, 2};
            default -> new int[]{1, 2, 1, 1};
        };
    }

    /** Pezzetto pos (0..n-1) di n rank per il rank id; id null = riga grigia "nessun rank". null = non disegnato. */
    public static StaffPage2Glyphs.Glyph rankPiece(int n, int pos, String idOrNull) {
        if (idOrNull == null || n <= 0) {
            return new StaffPage2Glyphs.Glyph(String.valueOf(RANK_NONE), RANK_FONT, 105);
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
