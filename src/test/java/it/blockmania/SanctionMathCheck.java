package it.blockmania;

/**
 * javac -d out src/main/java/it/blockmania/SanctionMath.java src/test/java/it/blockmania/SanctionMathCheck.java
 * java -cp out it.blockmania.SanctionMathCheck   (exit 1 se un controllo fallisce)
 */
public final class SanctionMathCheck {
    static int fails;
    static final long D = 86_400_000L;

    static void eq(String n, Object a, Object b) {
        boolean ok = a.equals(b);
        System.out.println((ok ? "OK   " : "FAIL ") + n + " -> " + a + (ok ? "" : " (atteso " + b + ")"));
        if (!ok) fails++;
    }

    public static void main(String[] x) {
        long now = 1_000_000_000_000L;
        // ban 30 giorni dato adesso
        long initial = 30 * D, end = now + initial;
        // riduci 10 giorni
        eq("riduci10 non revoca", SanctionMath.revokes(end, now, 10 * D), false);
        end = SanctionMath.reducedEnd(end, 10 * D);
        eq("DURATA resta 30g", initial / D, 30L);
        eq("MANCANO 20g", (end - now) / D, 20L);
        eq("barra 20/30", Math.round(SanctionMath.fraction(end, now, initial) * 300), 200L);
        // riduci oltre il rimanente
        eq("riduci 25g (>20g) revoca", SanctionMath.revokes(end, now, 25 * D), true);
        eq("riduci esatto 20g revoca", SanctionMath.revokes(end, now, 20 * D), true);
        // col tempo: dopo 5 giorni mancano 15, durata ancora 30
        eq("dopo 5g mancano 15g", (end - (now + 5 * D)) / D, 15L);
        eq("barra clamp <=1", SanctionMath.fraction(now + 99 * D, now, initial), 1.0);
        // migrazione
        long start = now - 5 * D;
        eq("migra: ban 30g dato 5g fa", SanctionMath.migrateInitial(0, start, now + 25 * D, now) / D, 30L);
        eq("migra: gia' ridotto (start..end 10g, rimanente 8g)", SanctionMath.migrateInitial(0, now - 2 * D, now + 8 * D, now) / D, 10L);
        eq("migra: start mancante usa rimanente", SanctionMath.migrateInitial(0, 0, now + 7 * D, now) / D, 7L);
        eq("migra: salvato non toccato", SanctionMath.migrateInitial(30 * D, start, now + 1 * D, now) / D, 30L);
        eq("migra: nessuna sanzione", SanctionMath.migrateInitial(0, 0, 0, now), 0L);
        // permaban / permamute (Long.MAX_VALUE / 2): PERMANENTE, barra piena fissa, anche per sanzioni gia' salvate
        long forever = Long.MAX_VALUE / 2;
        eq("permanente riconosciuto", SanctionMath.isPermanent(forever), true);
        eq("30 giorni non e' permanente", SanctionMath.isPermanent(30 * D), false);
        eq("etichetta PERMANENTE", SanctionMath.permanentLabel(forever), "PERMANENTE");
        eq("barra permanente piena", SanctionMath.fraction(now + forever, now, forever), 1.0);
        eq("barra permanente piena anche dopo 100 giorni", SanctionMath.fraction(now + forever, now + 100 * D, forever), 1.0);
        eq("salvato vecchio (migrazione, miliardi di giorni) resta permanente", SanctionMath.isPermanent(SanctionMath.migrateInitial(0, now, now + forever, now)), true);
        // cronologia: motivo / nota
        String r = "[1.5] vietati razzismo, omofobia | staff: ripetuto &cdue volte";
        eq("motivo senza staff", SanctionMath.reasonText(r), "[1.5] vietati razzismo, omofobia");
        eq("nota = solo msg staff", SanctionMath.staffNote(r), "ripetuto &cdue volte");
        eq("nessuna nota se staff non scrive", SanctionMath.staffNote("[1.7] vietato x"), "");
        eq("virgolette tolte", SanctionMath.staffNote("[1] a | staff: \"ciao\""), "ciao");
        eq("§ -> &", SanctionMath.staffNote("[1] a | staff: \u00a7cciao"), "&cciao");
        System.exit(fails == 0 ? 0 : 1);
    }
}
