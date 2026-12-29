package it.blockmania;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Motivi dei rifiuti nelle ricompense (livelli, pass, giornaliera): logica pura, senza Bukkit, cosi' si prova con i test.
 * Ogni rifiuto e' una chiave di "messages.<chiave>" con testo di default qui sotto: il config del server puo' sovrascriverla,
 * se non c'e' vale il default (le vecchie chiavi del config restano com'erano).
 */
public final class RewardDenials {

    /** Un rifiuto: chiave del messaggio + coppie segnaposto/valore. */
    public record Denial(String key, String... repl) {
    }

    /** Testi di default (chiave -> testo). */
    public static final Map<String, String> DEFAULTS = new LinkedHashMap<>();

    static {
        DEFAULTS.put("rw-deny-claimed", "Gia' ritirato: il livello %level% (%type%) l'hai gia' preso");
        DEFAULTS.put("rw-deny-invalid", "Il livello %level% non esiste: %type% arriva fino al livello %max%");
        DEFAULTS.put("rw-deny-locked", "Non hai ancora giocato abbastanza: livello %level% non raggiunto, "
                + "ti servono ancora %missing% %unit% (ne hai %have% su %need%)");
        DEFAULTS.put("rw-deny-order", "Prima devi ritirare la ricompensa del livello %first%.");
        DEFAULTS.put("rw-deny-day-done", "Gia' ritirato: la giornaliera di %dayname% l'hai gia' presa");
        DEFAULTS.put("rw-deny-day-expired", "Giorno scaduto: la giornaliera di %dayname% e' persa, lunedi' si riparte da zero");
        DEFAULTS.put("rw-deny-day-future", "Non ancora disponibile: la giornaliera di %dayname% si ritira da %dayname%, oggi e' %today%");
        DEFAULTS.put("rw-deny-day-afk", "Sei AFK: muoviti per far maturare e ritirare la giornaliera di oggi");
        DEFAULTS.put("rw-deny-day-minutes", "Non hai ancora giocato abbastanza: oggi hai %have% minuti su %need%, "
                + "ne servono ancora %left% per la giornaliera");
        DEFAULTS.put("rw-deny-day-already", "Giornaliera di oggi gia' ritirata: la prossima e' %next%");
        DEFAULTS.put("vault-deny-locked", "Deposito %page% bloccato: il tuo grado ne sblocca %allowed% su %pages%. "
                + "Usa i depositi 1-%allowed% oppure contatta lo staff per sbloccarne altri");
        DEFAULTS.put("vault-deny-full", "Deposito %page% pieno: tutti i %slots% slot sono occupati. "
                + "Libera spazio o passa a un altro deposito (frecce) per metterci altro");
    }

    private RewardDenials() {
    }

    /** Primo livello mostrato in una pagina (da 0): l'ultima pagina e' piena, mostra gli ultimi 'per' livelli anche se si ripetono. */
    public static int firstLevel(int levels, int per, int page) {
        return Math.max(0, Math.min(page * per, levels - per)) + 1;
    }

    /** Il nome del giorno con l'apostrofo (0 = lunedi'). */
    public static String dayName(int k) {
        return new String[]{"lunedi'", "martedi'", "mercoledi'", "giovedi'", "venerdi'", "sabato", "domenica"}[Math.floorMod(k, 7)];
    }

    /** Il testo corto dell'unita' di misura di un tipo di livello. */
    public static String unit(String type) {
        return switch (type) {
            case "broken" -> "blocchi spaccati";
            case "hits" -> "blocchi colpiti";
            case "bc_earned" -> "blockcoin guadagnati";
            case "bc_spent" -> "blockcoin spesi";
            case "coin_earned" -> "coin guadagnati";
            case "coin_spent" -> "coin spesi";
            case "platinum" -> "miniere platino";
            case "play" -> "di gioco";
            case "pass" -> "exp";
            default -> "";
        };
    }

    /**
     * Perche' il livello non si puo' ritirare; null se si puo'.
     * Le stringhe *Text sono gia' formattate (es. "1h 30min" per il tempo di gioco).
     */
    public static Denial level(String typeName, String unit, int level, int max, int reached, boolean claimed,
                               String missingText, String haveText, String needText) {
        return level(typeName, unit, level, max, reached, claimed, missingText, haveText, needText, 0);
    }

    /**
     * Primo livello ancora da ritirare tra quelli raggiunti (1..reached), 0 se non ce ne sono: le ricompense si ritirano in ordine,
     * dalla prima in avanti. claimed.test(n) = il livello n e' gia' ritirato.
     */
    public static int firstPending(int reached, java.util.function.IntPredicate claimed) {
        for (int n = 1; n <= reached; n++) {
            if (!claimed.test(n)) {
                return n;
            }
        }
        return 0;
    }

    /** Come sopra, con l'ordine: se firstPending (da firstPending(...), 0 = nessuno) e' prima del livello cliccato, si rifiuta e si indica quale. */
    public static Denial level(String typeName, String unit, int level, int max, int reached, boolean claimed,
                               String missingText, String haveText, String needText, int firstPending) {
        String lv = String.valueOf(level);
        if (level < 1 || level > max) {
            return new Denial("rw-deny-invalid", "%level%", lv, "%type%", typeName, "%max%", String.valueOf(max));
        }
        if (claimed) {
            return new Denial("rw-deny-claimed", "%level%", lv, "%type%", typeName);
        }
        if (level > reached) {
            return new Denial("rw-deny-locked", "%level%", lv, "%type%", typeName, "%unit%", unit,
                    "%missing%", missingText, "%have%", haveText, "%need%", needText);
        }
        if (firstPending > 0 && firstPending < level) {
            return new Denial("rw-deny-order", "%first%", String.valueOf(firstPending), "%level%", lv, "%type%", typeName);
        }
        return null;
    }

    /**
     * Perche' il giorno k (0 = lunedi') della giornaliera non si puo' ritirare; null se si puo'.
     * today = giorno della settimana di oggi, mask = giorni gia' ritirati (bit 0 = lunedi').
     */
    public static Denial day(int k, int today, int mask, boolean afk, int minutesHave, int minutesNeed) {
        String name = dayName(k);
        if ((mask & (1 << k)) != 0) {
            return k == today
                    ? new Denial("rw-deny-day-already", "%next%", dayName(today + 1))
                    : new Denial("rw-deny-day-done", "%dayname%", name);
        }
        if (k < today) {
            return new Denial("rw-deny-day-expired", "%dayname%", name);
        }
        if (k > today) {
            return new Denial("rw-deny-day-future", "%dayname%", name, "%today%", dayName(today));
        }
        if (afk) {
            return new Denial("rw-deny-day-afk");
        }
        if (minutesHave < minutesNeed) {
            return new Denial("rw-deny-day-minutes", "%have%", String.valueOf(Math.max(0, minutesHave)),
                    "%need%", String.valueOf(minutesNeed), "%left%", String.valueOf(minutesNeed - Math.max(0, minutesHave)));
        }
        return null;
    }

    /** Perche' non si puo' mettere roba nel deposito (page0 = pagina da 0); null se si puo'. */
    public static Denial vault(int page0, int allowed, int pages, int used, int slots) {
        String pg = String.valueOf(page0 + 1);
        if (page0 >= allowed) {
            return new Denial("vault-deny-locked", "%page%", pg, "%allowed%", String.valueOf(allowed), "%pages%", String.valueOf(pages));
        }
        if (used >= slots) {
            return new Denial("vault-deny-full", "%page%", pg, "%slots%", String.valueOf(slots));
        }
        return null;
    }

    /** Il testo del rifiuto con i segnaposto sostituiti; 'override' = testo del config (null/vuoto = default). */
    public static String render(Denial d, String override) {
        String t = override == null || override.isEmpty() ? DEFAULTS.getOrDefault(d.key(), d.key()) : override;
        String[] r = d.repl();
        for (int i = 0; i + 1 < r.length; i += 2) {
            t = t.replace(r[i], r[i + 1]);
        }
        return t;
    }
}
