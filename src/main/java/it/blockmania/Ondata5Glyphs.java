package it.blockmania;

/**
 * ONDATA 5: grafiche nuove da collegare (doc maniablock5 docs/ONDATA5_grafica.md). Finche' il pack non e' installato i valori
 * sono SEGNAPOSTO (glifi vecchi o null = niente): il codice funziona gia'. Qui si cambiano solo le costanti.
 */
final class Ondata5Glyphs {

    private Ondata5Glyphs() {
    }

    // ---------- B. TURNI: solo il SIMBOLO grigio (niente icona/sfondo) in tono con lo slot ----------
    /** Font turni5_r1..r6 (stessa quota di turni4_r*): char U+E000 + (adv reale 14), U+E001 ! serve staff (11), U+E002 lucchetto (14), U+E003 ? (13). x = 51 + 18c. */
    static final String[] TURNI_SYM_FONTS = {"minecraft:turni5_r1", "minecraft:turni5_r2", "minecraft:turni5_r3",
            "minecraft:turni5_r4", "minecraft:turni5_r5", "minecraft:turni5_r6"};
    static final String TURNI_SYM_PLUS = "\ue000";
    static final String TURNI_SYM_SERVE = "\ue001";   // "!" serve staff
    static final String TURNI_SYM_LOCK = "\ue002";
    static final String TURNI_SYM_PAST = "\ue003";    // "?" (al posto del vecchio "orario passato")
    /** Advance reale del simbolo (stesso ordine di U+E000..E003). */
    static int symAdv(String glyph) {
        return switch (glyph) {
            case TURNI_SYM_PLUS, TURNI_SYM_LOCK -> 14;
            case TURNI_SYM_SERVE -> 11;
            default -> 13;
        };
    }

    // ---------- C. PAUSA: scritta alzata nel codice (PauseGui.PHRASE_FONT = tiny_y50), nessuna grafica ----------

    // ---------- D/E. icone di riga staffboard (indice glifo U+E000.. nel font delle righe; -1 = non ancora nel pack, la riga resta senza icona) ----------
    static final int ROW_ICON_RANKING = 15;   // CLASSIFICA STAFF (pagina 2)
    static final int ROW_ICON_ARCHIVE = 15;   // U+E00F   // ARCHIVIO TURNI (pagina 3)

    // ---------- D. STAFFBOARD pagina 2: slot CLASSIFICA STAFF (modello item; null = usa il fallback vanilla) ----------
    static final String RANKING_ICON_MODEL = null;

    // ---------- E. Admin pg3: slot ARCHIVIO TURNI (modello item; null = fallback vanilla) ----------
    static final String ARCHIVE_SLOT_MODEL = null;

    // ---------- F. ANDAMENTO come popup di CONFERMA: 7 icone nella riga di mezzo (slot 19..25), barra col testo in alto,
    // 2 pulsanti in basso come il pannello conferma (slot 28-30 verde RESOCONTO, 32-34 rosso INDIETRO, etichette scritte dal codice).
    // Il pannello e' il glifo COMPACT_IMAGE (font popup_admin4): va ridisegnato dal pack con questi slot.
    static final int[] ANDAMENTO_SLOTS = {20, 21, 22, 23, 24};   // 5 icone centrate (riga slot 19..25, y69..84)
    static final String ANDAMENTO_FONT = "minecraft:popup_andamento5";   // U+E000, adv reale 166
    static final String ANDAMENTO_IMAGE = "\ue000";
    static final int ANDAMENTO_ADV = 159;   // reale 166, dichiarato = reale - 7 (convenzione IMG = -22 dei testi sotto)
    static final int[] ANDAMENTO_BACK_SLOTS = {37, 38, 39};   // pulsante ROSSO INDIETRO (interno x35..89, y106..118: v1.91.2 pannello accorciato di una riga)
    static final int[] ANDAMENTO_BLUE_SLOTS = {41, 42, 43};   // pulsante BLU (x100..154)
    static final int[] ANDAMENTO_TURNI_SLOTS = {30, 32};   // v1.91.2: icone TURNI INTERNI / ESTERNI (riga slot 28..34, y87..104)
    static final int ANDAMENTO_BACK_CX = 62;
    static final int ANDAMENTO_BLUE_CX = 127;
    static final int ANDAMENTO_LABEL_MAX = 52;                // 51 px visibili (RESOCONTO = 53 non ci sta: si usa REGISTRO)
    static final String ANDAMENTO_LABEL_FONT = "minecraft:tiny_y109";   // v1.91.2: lettere y110..114 al centro del pulsante y106..118 (prima y132 su pulsante y124..136 = bordo basso)

    // ---------- H. INFO TURNI: nel PNG pg3 "SEMPRE" -> "TOT" (solo grafica, nessun codice) ----------

    // ---------- I. USERPROFILE pg1: barra stamina come pagina 2 (stessa x/y fisse) ----------
    /**
     * true = pagina 1 con la stamina in riga 3 (x18, y91, come la pagina 2) e grado / rank / pannello 3x2 scesi di una riga
     * (grado slot 36-41, rank 45-50, pannello 42-44 e 51-53). Va acceso SOLO quando e' installato lo sfondo nuovo del pack
     * (stessi codepoint di UserPage1Glyphs, immagini ridisegnate): il codice e' gia' pronto.
     */
    static final boolean USER_P1_STAMINA_ON_TOP = true;

    // ---------- M. INCUDINE: PNG vuoto (via la GUI vanilla e le fasce laterali, come la chest). null = resta il glifo vecchio (IMG_ANVIL) ----------
    static final String ANVIL_IMAGE = null;   // incudine: torna il glifo vecchio (IMG_ANVIL), anvil.png del pack resta vuoto
    static final String ANVIL_FONT = "minecraft:anvil5";   // font del glifo (vuoto = default)
    static final int ANVIL_ADV = 176;             // advance dichiarato (reale 183)
    /** Spostamento x dell'immagine (null = config tickets.anvil-shift, -52). Si cambia se le proporzioni nuove lo chiedono. */
    static final Integer ANVIL_SHIFT = null;

    // ---------- K. POPUP SCELTA REGOLA piccolo (7x2, 14 per pagina): font popup_scelta5 U+E000, adv reale 169 (dichiarato 162) ----------
    static final String PICKER_FONT = "minecraft:popup_scelta5";
    static final String PICKER_IMAGE = "\ue000";
    static final int PICKER_ADV = 169 - 7;
    static final int PICKER_PER_PAGE = 14;
    /** Slot delle 2 righe (10..16 / 19..25), X rossa, tasto blu (informazioni), frecce (doc: PREV 29 / NEXT 33). */
    static final int[] PICKER_X = {1, 2};
    static final int[] PICKER_BLUE = {6, 7};
    static final int PICKER_PREV = 29;
    static final int PICKER_NEXT = 33;
    /** Barra "REGOLA" nella riga 0 (tiny_y42, centro 95, max 62) e N/M tra le frecce (num_y97 = font normale, la y98 del disegno non esiste nel pack). */
    // v1.91.2: barra interna y34..45 -> lettere tiny y37..41 (tiny_y36, prima y42 = sul bordo basso); N/M barra frecce y91..102 -> cifre normali y93..99 (num_y93, prima tiny_y97)
    static final String PICKER_BAR_FONT = "minecraft:tiny_y36";
    static final String PICKER_NUM_FONT = "minecraft:num_y93";
    /** Pittogramma di ogni regola: resoconto5_r1/r2, U+E006 (regola), x = 15 + 18c + 2, adv 13. */
    static final String PICKER_ICON = "\ue006";
}
