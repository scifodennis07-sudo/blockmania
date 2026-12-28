package it.blockmania;

/**
 * Logica pura delle sanzioni (nessun Bukkit, testabile con javac):
 * DURATA = durata iniziale fissa; MANCANO = scadenza - adesso (e' l'unica a cambiare con RIDUCI / col tempo).
 */
public final class SanctionMath {

    private SanctionMath() {}

    public static final String STAFF_SEP = " | staff: ";

    /** Migrazione: durata iniziale mancante = max(scadenza - creazione, rimanente); 0 se non c'e' sanzione. */
    public static long migrateInitial(long saved, long start, long end, long now) {
        if (saved > 0) {
            return saved;
        }
        if (end <= 0) {
            return 0;
        }
        long fromStart = start > 0 && start < end ? end - start : 0;
        return Math.max(1, Math.max(fromStart, end - now));
    }

    /** true se togliere cutMs al rimanente revoca la sanzione (cut >= rimanente). */
    public static boolean revokes(long end, long now, long cutMs) {
        return cutMs >= end - now;
    }

    /** Nuova scadenza dopo RIDUCI (la durata iniziale non c'entra). */
    public static long reducedEnd(long end, long cutMs) {
        return end - cutMs;
    }

    /** Barra: pieno = durata iniziale, riempimento = rimanente (0..1). */
    public static double fraction(long end, long now, long initial) {
        return initial <= 0 ? 0 : Math.max(0, Math.min(1.0, (end - now) / (double) initial));
    }

    /** Motivo senza il messaggio staff. */
    public static String reasonText(String reason) {
        String r = reason == null ? "" : reason;
        int i = r.indexOf(STAFF_SEP);
        return (i < 0 ? r : r.substring(0, i)).trim();
    }

    /** Solo il messaggio scritto a mano dallo staff: niente "msg:", "Staff:", virgolette; "" se assente. */
    public static String staffNote(String reason) {
        String r = reason == null ? "" : reason;
        int i = r.indexOf(STAFF_SEP);
        if (i < 0) {
            return "";
        }
        String t = r.substring(i + STAFF_SEP.length()).replace('\u00a7', '&').trim();
        while (t.length() >= 2 && (t.startsWith("\"") && t.endsWith("\"") || t.startsWith("'") && t.endsWith("'"))) {
            t = t.substring(1, t.length() - 1).trim();
        }
        return t;
    }
}
