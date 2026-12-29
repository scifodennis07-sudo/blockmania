package it.blockmania;

/**
 * Prova a mano dei gradi VIP (senza Bukkit e senza JUnit):
 * javac -d out src/main/java/it/blockmania/VipGrades.java src/test/java/it/blockmania/VipGradesCheck.java
 * java -cp out it.blockmania.VipGradesCheck   (exit 1 se un'attesa non torna)
 */
public final class VipGradesCheck {

    private static int fails;

    public static void main(String[] args) {
        eq("player", String.valueOf(VipGrades.barIndex(null)), "0");
        eq("vip", String.valueOf(VipGrades.barIndex("vip")), "1");
        eq("mvp", String.valueOf(VipGrades.barIndex("mvp")), "2");
        eq("deluxe", String.valueOf(VipGrades.barIndex("deluxe")), "3");
        eq("elite", String.valueOf(VipGrades.barIndex("elite")), "4");
        eq("royal", String.valueOf(VipGrades.barIndex("royal")), "5");
        eq("maiuscolo", String.valueOf(VipGrades.barIndex("ROYAL")), "5");
        eq("sconosciuto vale vip", String.valueOf(VipGrades.barIndex("boh")), "1");
        eq("glifo royal", Integer.toHexString(0xE1E0 + VipGrades.barIndex("royal")), "e1e5");
        eq("normalize vuoto", VipGrades.normalize(""), "vip");
        eq("normalize null", VipGrades.normalize(null), "vip");
        eq("normalize Elite", VipGrades.normalize("Elite"), "elite");
        eq("ordine", String.join(",", VipGrades.ALL), "vip,mvp,deluxe,elite,royal");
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
