package it.blockmania;

/**
 * Prova a mano della cronologia dei gradi VIP (ActionText.italian), senza server: serve solo un finto org.bukkit.Bukkit (getOfflinePlayer(UUID).getName()):
 * mkdir -p /tmp/stub/org/bukkit && (finta interfaccia OfflinePlayer { String getName(); } e classe Bukkit con getOfflinePlayer) poi
 * javac -d out -sourcepath /tmp/stub src/main/java/it/blockmania/ActionText.java src/main/java/it/blockmania/VipGrades.java src/test/java/it/blockmania/ActionTextVipCheck.java
 * java -cp out it.blockmania.ActionTextVipCheck   (exit 1 se un'attesa non torna)
 */
public final class ActionTextVipCheck {

    private static int fails;

    public static void main(String[] args) {
        eq("dare royal", ActionText.italian("profile.edit vip add royal Mario permanente"), "Ha dato il rank ROYAL a Mario (permanente)");
        eq("dare mvp a tempo", ActionText.italian("profile.edit vip add mvp Mario 30 giorni"), "Ha dato il rank MVP a Mario (30 giorni)");
        eq("dare, vecchio formato senza grado", ActionText.italian("profile.edit vip add Mario 30 giorni"), "Ha dato il rank VIP a Mario (30 giorni)");
        eq("cambio rank", ActionText.italian("profile.edit vip rank elite Mario"), "Ha cambiato il rank di Mario in ELITE");
        eq("durata", ActionText.italian("profile.edit vip duration Mario 10 giorni"), "Ha impostato la durata del VIP di Mario a 10 giorni");
        eq("durata permanente", ActionText.italian("profile.edit vip duration Mario permanente"), "Ha impostato la durata del VIP di Mario a permanente");
        eq("tolto", ActionText.italian("profile.edit vip remove Mario"), "Ha tolto il VIP a Mario");
        eq("piu giorni", ActionText.italian("profile.edit vip plus 5g Mario"), "Ha aggiunto 5 giorni di VIP a Mario");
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
