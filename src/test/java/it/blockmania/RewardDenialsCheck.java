package it.blockmania;

/**
 * Prova a mano dei motivi di rifiuto (senza Bukkit e senza JUnit):
 * javac -d out src/main/java/it/blockmania/RewardDenials.java src/test/java/it/blockmania/RewardDenialsCheck.java
 * java -cp out it.blockmania.RewardDenialsCheck   (exit 1 se un'attesa non torna)
 */
public final class RewardDenialsCheck {

    private static int fails;

    public static void main(String[] args) {
        // livello non raggiunto: servono ancora 340 coin spesi
        var d = RewardDenials.level("coin spesi", RewardDenials.unit("coin_spent"), 12, 100, 11, false, "340", "1660", "2000");
        eq("livello non raggiunto", RewardDenials.render(d, null),
                "Non hai ancora giocato abbastanza: livello 12 non raggiunto, ti servono ancora 340 coin spesi (ne hai 1660 su 2000)");
        // tempo di gioco
        d = RewardDenials.level("tempo di gioco", RewardDenials.unit("play"), 3, 50, 2, false, "30min", "5h 30min", "6h");
        eq("livello tempo", RewardDenials.render(d, null),
                "Non hai ancora giocato abbastanza: livello 3 non raggiunto, ti servono ancora 30min di gioco (ne hai 5h 30min su 6h)");
        // gia' ritirato
        d = RewardDenials.level("blocchi spaccati", "blocchi spaccati", 5, 100, 9, true, "0", "9", "5");
        eq("gia' ritirato", d.key(), "rw-deny-claimed");
        eq("gia' ritirato testo", RewardDenials.render(d, null), "Gia' ritirato: il livello 5 (blocchi spaccati) l'hai gia' preso");
        // livello ritirabile = nessun rifiuto
        eq("ritirabile", String.valueOf(RewardDenials.level("x", "y", 5, 100, 9, false, "0", "9", "5")), "null");
        // livello inesistente
        eq("inesistente", RewardDenials.level("x", "y", 101, 100, 100, false, "0", "0", "0").key(), "rw-deny-invalid");
        // ordine: 10 livelli raggiunti, il 1 non ritirato -> il 10 e' rifiutato e si indica il 1
        java.util.BitSet got = new java.util.BitSet();
        int first = RewardDenials.firstPending(10, got::get);
        eq("primo da ritirare", String.valueOf(first), "1");
        d = RewardDenials.level("coin spesi", "coin spesi", 10, 100, 10, false, "0", "9", "9", first);
        eq("ordine rifiuto", d.key(), "rw-deny-order");
        eq("ordine testo", RewardDenials.render(d, null), "Prima devi ritirare la ricompensa del livello 1.");
        eq("il primo si puo' ritirare", String.valueOf(RewardDenials.level("x", "y", 1, 100, 10, false, "0", "9", "1", first)), "null");
        got.set(1);
        got.set(2);
        first = RewardDenials.firstPending(10, got::get);
        eq("dopo 1 e 2 il primo e' il 3", String.valueOf(first), "3");
        eq("il 3 si puo'", String.valueOf(RewardDenials.level("x", "y", 3, 100, 10, false, "0", "9", "3", first)), "null");
        eq("il 4 no", RewardDenials.render(RewardDenials.level("x", "y", 4, 100, 10, false, "0", "9", "4", first), null),
                "Prima devi ritirare la ricompensa del livello 3.");
        // buco: ritirati 1,2,4 -> il primo e' il 3; il 5 rifiutato, il 4 e' gia' ritirato (claimed batte l'ordine)
        got.set(4);
        eq("ritirato batte ordine", RewardDenials.level("x", "y", 4, 100, 10, true, "0", "9", "4", first).key(), "rw-deny-claimed");
        eq("non raggiunto batte ordine", RewardDenials.level("x", "y", 12, 100, 10, false, "1", "9", "10", first).key(), "rw-deny-locked");
        got.set(1, 11);
        eq("tutto ritirato: nessuno in sospeso", String.valueOf(RewardDenials.firstPending(10, got::get)), "0");
        eq("nessuna raggiunta", String.valueOf(RewardDenials.firstPending(0, n -> false)), "0");
        // giornaliera: oggi martedi' (1); giovedi' (3) e' futuro
        d = RewardDenials.day(3, 1, 0, false, 30, 30);
        eq("giorno futuro", RewardDenials.render(d, null),
                "Non ancora disponibile: la giornaliera di giovedi' si ritira da giovedi', oggi e' martedi'");
        // giorno saltato: oggi giovedi' (3), lunedi' (0) non ritirato
        d = RewardDenials.day(0, 3, 0b0000010, false, 30, 30);
        eq("giorno scaduto", RewardDenials.render(d, null),
                "Giorno scaduto: la giornaliera di lunedi' e' persa, lunedi' si riparte da zero");
        // giorno gia' ritirato (non oggi) e oggi gia' ritirato
        eq("giorno ritirato", RewardDenials.day(1, 3, 0b10, false, 30, 30).key(), "rw-deny-day-done");
        eq("oggi ritirato", RewardDenials.render(RewardDenials.day(3, 3, 0b1000, false, 30, 30), null),
                "Giornaliera di oggi gia' ritirata: la prossima e' venerdi'");
        // oggi, minuti non maturati / AFK / ok
        eq("minuti", RewardDenials.render(RewardDenials.day(3, 3, 0, false, 12, 30), null),
                "Non hai ancora giocato abbastanza: oggi hai 12 minuti su 30, ne servono ancora 18 per la giornaliera");
        eq("afk", RewardDenials.day(3, 3, 0, true, 30, 30).key(), "rw-deny-day-afk");
        eq("giornaliera ok", String.valueOf(RewardDenials.day(3, 3, 0, false, 30, 30)), "null");
        eq("domenica -> lunedi'", RewardDenials.render(RewardDenials.day(6, 6, 1 << 6, false, 30, 30), null),
                "Giornaliera di oggi gia' ritirata: la prossima e' lunedi'");
        // il config del server vince sul default
        eq("override", RewardDenials.render(RewardDenials.day(0, 3, 0, false, 0, 30), "perso: %dayname%"), "perso: lunedi'");
        // deposito bloccato / pieno / ok
        d = RewardDenials.vault(3, 2, 6, 0, 54);
        eq("deposito bloccato", RewardDenials.render(d, null),
                "Deposito 4 bloccato: il tuo grado ne sblocca 2 su 6. Usa i depositi 1-2 oppure contatta lo staff per sbloccarne altri");
        eq("deposito pieno", RewardDenials.vault(0, 2, 6, 54, 54).key(), "vault-deny-full");
        eq("deposito ok", String.valueOf(RewardDenials.vault(0, 2, 6, 10, 54)), "null");
        // ultima pagina piena: pass 100 livelli, 7 per pagina, 15 pagine -> ultima 94-100; ricompense 8 per pagina, 13 pagine -> 93-100
        eq("pass ultima", RewardDenials.firstLevel(100, 7, 14) + "-" + (RewardDenials.firstLevel(100, 7, 14) + 6), "94-100");
        eq("ric ultima", RewardDenials.firstLevel(100, 8, 12) + "-" + (RewardDenials.firstLevel(100, 8, 12) + 7), "93-100");
        eq("pass prima", String.valueOf(RewardDenials.firstLevel(100, 7, 0)), "1");
        eq("pass pag 13", String.valueOf(RewardDenials.firstLevel(100, 7, 13)), "92");
        eq("piu' corto della pagina", String.valueOf(RewardDenials.firstLevel(5, 8, 0)), "1");
        // testi presenti per ogni chiave
        for (String k : RewardDenials.DEFAULTS.keySet()) {
            eq("default " + k, String.valueOf(RewardDenials.DEFAULTS.get(k).isBlank()), "false");
        }
        if (fails > 0) {
            System.out.println(fails + " FALLITI");
            System.exit(1);
        }
        System.out.println("TUTTO OK");
    }

    private static void eq(String name, String got, String want) {
        if (!got.equals(want)) {
            fails++;
            System.out.println("FAIL " + name + "\n  atteso: " + want + "\n  ottenuto: " + got);
        }
    }
}
