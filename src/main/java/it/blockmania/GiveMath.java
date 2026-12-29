package it.blockmania;

/**
 * Aritmetica di DAI / TOGLI / IMPOSTA dello staff (senza Bukkit, cosi' si prova con GiveMathCheck).
 * Regola: DAI aggiunge SEMPRE tutta la quantita' (nessuna capienza, nessun controllo sul saldo); l'unico tetto
 * e' tecnico: Long.MAX_VALUE (poi il valore si ferma li', senza andare in negativo).
 */
public final class GiveMath {

    private GiveMath() {
    }

    /** Somma saturata a Long.MAX_VALUE (e a Long.MIN_VALUE per le sottrazioni). */
    public static long addSat(long a, long b) {
        long r = a + b;
        if (((a ^ r) & (b ^ r)) < 0) {
            return b < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return r;
    }

    /** Nuovo valore: give somma tutto, remove scende fino a 0, set scrive il numero, full = max (capienza), altro = 0. */
    public static long target(String cmd, long cur, long n, long max) {
        return switch (cmd) {
            case "give" -> addSat(cur, n);
            case "remove" -> Math.max(0L, cur - n);
            case "set" -> n;
            case "full" -> max;
            default -> 0L;
        };
    }
}
