package it.blockmania;

/**
 * ONDATA 4: TUTTE le grafiche nuove ancora da collegare, in UN'unica classe. Finche' il pack (maniablock5, doc docs/ONDATA4_grafica.md)
 * non e' installato i valori sono SEGNAPOSTO: i glifi vecchi (o niente) cosi' il codice funziona gia'. Paolo qui cambia solo le
 * costanti con il codepoint / font / modello item nuovo. Un NULL in una costante String = "grafica non ancora disponibile" (il codice la salta).
 */
final class Ondata4Glyphs {

    private Ondata4Glyphs() {
    }

    // ---------- TURNI (ShiftsGui) ----------
    /** Segno "orario passato" al posto dei + (16 x 16, font di riga turni_r1..r6). DA DISEGNARE: null = niente disegno (resta solo l'item). */
    static final String TURNI_PAST = "\uE003";
    /** + disegnato dentro lo slot, piu' "carico" (sostituisce il + verde). Segnaposto = glifo + vecchio. */
    static final String TURNI_PLUS = "\uE000";
    /** Lucchetto (posto bloccato: sei gia' in un'altra sezione). Segnaposto = glifo vecchio. */
    static final String TURNI_LOCK = "\uE002";
    /** "Serve staff qui". Segnaposto = glifo vecchio. */
    static final String TURNI_SERVE = "\uE001";
    /** Base delle 2 tessere sezione attive (ESTERNO = base, INTERNO = base + 1). Segnaposto = le prime 2 delle 3 vecchie. */
    static final char TURNI_TAB_ON = '\uE004';
    /**
     * Font degli orari CENTRATI verticalmente nel riquadro (uno per fascia). Segnaposto = i font vecchi tiny_y* (orario in basso):
     * quando Irene/Davide consegnano i font centrati basta cambiare questo array.
     */
    static final String[] TURNI_TIME_FONTS = {"minecraft:tiny_y37", "minecraft:tiny_y55", "minecraft:tiny_y73",
            "minecraft:tiny_y91", "minecraft:tiny_y109", "minecraft:tiny_y127"};   // v1.91.3: lettere y38..42 (+ombra 43) al centro della cella y33..48 (prima y41.. = lettere y42..46, 4 px basse)
    /** Modello item per i pulsanti a destra senza sfondo (pausa, giorno, chiudi): null = restano pane invisibili col disegno nel titolo. */
    static final String TURNI_BTN_MODEL = null;

    // ---------- INFO TURNI (pagina 3 staffprofile) ----------
    /** Modello item dell'icona ARCHIVIO (popup). Segnaposto = cartella delle task. */
    static final String ARCHIVE_ICON_MODEL = "archivio_icona";
    /** Modello item di un giorno dell'archivio. Segnaposto = cartella delle task. */
    static final String ARCHIVE_DAY_MODEL = "archivio_giorno";
    /**
     * Caselle grafiche del totale ore di SEMPRE: {ore di turno, ore di pausa}, ognuna {x, y, w, h} interno nell'immagine turni_info.
     * null = il totale e' solo nella lore. Il numero (H:MM, cifre 3x6) lo disegna InfoTurniGui da solo appena si mettono le misure.
     */
    static final int[][] INFO_TOTAL_BOXES = {{141, 62, 34, 9}, {141, 75, 34, 9}};

    // ---------- STAFFPROFILE ----------
    /** Numero pagina "1/3" e "2/3" (overlay font pagnum, advance 105). null = resta il vecchio "n/2" di StaffPage2Glyphs. */
    static final String SP_PAGNUM_1_3 = "\uE130";
    static final String SP_PAGNUM_2_3 = "\uE131";
    /**
     * Riquadri del grado NON DISEGNATI nel pack (font sp_ruolo, il codice li usa gia': U+E150 + StaffRoles.barIndex): sr_admin = U+E157,
     * co_founder = U+E15B, founder = U+E15C. Appena sono nel pack compaiono da soli, qui non serve niente.
     */
    static final String[] RANK_MISSING = {"sr_admin U+E157", "co_founder U+E15B", "founder U+E15C"};

    // ---------- USERPROFILE pag. 1 ----------
    /**
     * Pagina 1 (unificata): la barra stamina (pixel, disegnata dal codice come nella pagina principale) sta nella riga 5, y 127..142:
     * y del bordo alto della barra (5 px) = centrata nella riga. Se il pack la vuole piu' su/giu' si cambia solo questo numero.
     * Nello sfondo del pack le 2 celle neutre (scadenza / ultimo accesso) vanno TOLTE.
     */
    static final int STAMINA_ROW_Y = 132;
    /** Bordo sinistro della barra stamina nella pagina 1 (doc ONDATA4: 21 = centrata nel pannello, centro 94,5). */
    static final int STAMINA_X = 21;

    // ---------- STAFFBOARD: popup ANDAMENTO (popup admin piccolo, font popup_admin) ----------
    /** true quando il pack ha il nuovo pannello con barra in alto: allora si scrive il testo (ANDAMENTO / CLASSIFICA) nella barra. */
    static final boolean COMPACT_BAR_READY = true;
    /** Centro x (pixel immagine) e larghezza massima del testo della barra del popup piccolo. */
    static final int COMPACT_BAR_CX = 95;
    static final int COMPACT_BAR_MAX = 118;
    /** Slot del tasto indietro (come i popup di conferma) e del tasto blu (classifica / andamento) nel popup piccolo. */
    static final int[] COMPACT_BACK_SLOTS = {19};
    static final int[] COMPACT_BLUE_SLOTS = {25};
}
