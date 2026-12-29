package it.blockmania;

import java.util.List;
import java.util.Locale;

/**
 * I gradi VIP in ordine crescente e le loro regole pure (senza Bukkit, cosi' si provano con i test): lo stesso elenco di
 * SpecialRanks.VIP_GRADES, VaultManager.RANKS e rewards-gui.daily.grade-multipliers.
 */
public final class VipGrades {

    public static final List<String> ALL = List.of("vip", "mvp", "deluxe", "elite", "royal");

    private VipGrades() {
    }

    /** Il grado normalizzato: un valore sconosciuto o vuoto vale "vip" (come SpecialRanks.setVip). */
    public static String normalize(String grade) {
        String g = grade == null ? "" : grade.toLowerCase(Locale.ROOT);
        return ALL.contains(g) ? g : "vip";
    }

    /** Posizione del grado nella barra del profilo: 0 = PLAYER (null), 1 = VIP, 2 = MVP, 3 = DELUXE, 4 = ELITE, 5 = ROYAL. */
    public static int barIndex(String gradeOrNull) {
        return gradeOrNull == null ? 0 : 1 + ALL.indexOf(normalize(gradeOrNull));
    }
}
