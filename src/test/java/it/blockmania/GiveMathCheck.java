package it.blockmania;

/**
 * Prova a mano (senza Bukkit e senza JUnit):
 * javac -d out src/main/java/it/blockmania/GiveMath.java src/test/java/it/blockmania/GiveMathCheck.java
 * java -cp out it.blockmania.GiveMathCheck
 * Esce con codice 1 se un'attesa non torna.
 */
public final class GiveMathCheck {

    private static int fails;

    public static void main(String[] args) {
        // il caso di Dennis: capienza 20, DAI 500 standard ball -> arrivano tutte e 500
        eq("give 500 con capienza 20 da 0", GiveMath.target("give", 0, 500, 20), 500);
        eq("give 500 con 20 gia' in mano", GiveMath.target("give", 20, 500, 20), 520);
        eq("give 500 con capienza 1", GiveMath.target("give", 7, 500, 1), 507);
        eq("set 500 oltre la capienza", GiveMath.target("set", 3, 500, 20), 500);
        eq("give oltre int", GiveMath.target("give", Integer.MAX_VALUE, 10L, 20), Integer.MAX_VALUE + 10L);
        eq("give enorme", GiveMath.target("give", 0, 5_000_000_000_000L, 20), 5_000_000_000_000L);
        eq("give satura (mai negativo)", GiveMath.target("give", Long.MAX_VALUE - 1, 100, 20), Long.MAX_VALUE);
        eq("remove sotto zero = 0", GiveMath.target("remove", 5, 100, 20), 0);
        eq("full = capienza", GiveMath.target("full", 3, 0, 20), 20);
        eq("reset = 0", GiveMath.target("reset", 3, 0, 20), 0);
        // il nuovo tetto: 100 give successivi da 500 = 50.000
        long v = 0;
        for (int i = 0; i < 100; i++) {
            v = GiveMath.target("give", v, 500, 20);
        }
        eq("100 give da 500", v, 50_000);
        if (fails > 0) {
            System.out.println("FALLITI: " + fails);
            System.exit(1);
        }
        System.out.println("GiveMathCheck OK");
    }

    private static void eq(String what, long got, long want) {
        boolean ok = got == want;
        if (!ok) {
            fails++;
        }
        System.out.println((ok ? "ok   " : "FAIL ") + what + " -> " + got + (ok ? "" : " (atteso " + want + ")"));
    }
}
