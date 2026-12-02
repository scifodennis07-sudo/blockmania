package it.blockmania;

/**
 * Glifi della pagina 1 UNIFICATA del profilo utente (identica allo staffprofile pagina 1, ONDATA 3 punto 6).
 * <p>
 * DA COLLEGARE: le grafiche le disegna il reparto pack (Davide3) e le documenta in maniablock5/docs/ONDATA3_davide.md.
 * Finche' quel documento non c'e' READY resta false: UserProfileGui usa ancora le pagine vecchie (rank / principale / sei bottoni)
 * e tutta la logica nuova (fillUnified, slot, azioni) e' pronta ma spenta. Quando il doc arriva basta riempire le costanti
 * qui sotto (char, font, avanzamento reale) e mettere READY = true: niente altro da toccare.
 * <p>
 * Cosa serve (stessa convenzione di StaffPage2Glyphs, canvas 256x256, avanzamento reale = ultima colonna opaca + 2):
 * - sfondo BG: come staffprofile_pg1 ma con le cornici delle barre MUTE / WARN / BAN del profilo utente al posto delle stelle;
 * - barra del grado (x12..107, y90..105, come sp_ruolo): PLAYER e VIP;
 * - pezzetti dei rank speciali (y108..123, come sp_sub1/sp_sub2): riga intera, meta', terzi e per 4 rank (spans) con youtuber,
 * streamer, booster, partner, piu' la riga grigia "nessun rank";
 * - pannello 3x2 di icone (reset, cronologia, pexa / aggiungi vip, modifica vip, rank speciali) se disegnato nello sfondo.
 */
public final class UserPage1Glyphs {

    private UserPage1Glyphs() {}

    /** true quando i glifi qui sotto sono quelli veri del pack. */
    public static final boolean READY = false;

    public static final StaffPage2Glyphs.Glyph BG = null;
    private static final String GRADE_FONT = null;      // es. "minecraft:up_grado"
    private static final String RANK1_FONT = null;      // intere + meta'
    private static final String RANK2_FONT = null;      // terzi / quarti

    /** Barra del grado: PLAYER o VIP (null = non disegnata). */
    public static StaffPage2Glyphs.Glyph grade(boolean vip) {
        return GRADE_FONT == null ? null : new StaffPage2Glyphs.Glyph(String.valueOf((char) (0xE1D0 + (vip ? 1 : 0))), GRADE_FONT, 109);
    }

    /**
     * Larghezza (in slot, su 6) di ognuno dei pezzetti rank per n rank (1..4): 1 = {6}, 2 = {3,3}, 3 = {2,2,2}, 4 = {2,1,1,2}.
     * Da confermare con Davide: se per 4 rank disegna un'altra divisione basta cambiare qui.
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
        if (RANK1_FONT == null) {
            return null;
        }
        return null;   // DA COLLEGARE: char/avanzamento di ONDATA3_davide.md
    }
}
