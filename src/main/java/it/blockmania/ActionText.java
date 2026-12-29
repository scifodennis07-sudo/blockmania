package it.blockmania;

import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ONDATA 4 (punto 8): il registro delle azioni dello staff (adminmania.log, resoconto della staffboard) deve dire IN ITALIANO
 * esattamente cio' che e' stato fatto ("Ha dato 20 ball standard a Mario", "Ha eliminato la regola 1.1"), non il comando
 * tecnico ("profile.edit | economy ball give standardball 20 Mario", "rules remove 1.1").
 * <p>
 * {@link #italian(String)} traduce il testo grezzo; un testo gia' in italiano (comincia con "Ha ", "NEGATO" ...) o che non si
 * riconosce torna invariato, quindi si puo' chiamare sia quando si scrive la riga (AdminCommand.log) sia quando si legge
 * (StaffBoard, righe vecchie del file). Classe pura: nessuno stato, nessun accesso al main thread tranne il nome di un UUID.
 */
public final class ActionText {

    private ActionText() {
    }

    private static final Pattern CMD = Pattern.compile("^([a-z]+)\\.([a-z]+)( \\(offline, in coda\\))? \\| (.*)$", Pattern.DOTALL);
    private static final Pattern UUID_RE = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** Testo grezzo del registro -> frase italiana. Mai null. */
    public static String italian(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.isEmpty() || s.startsWith("Ha ") || s.startsWith("NEGATO: ")) {
            return s;
        }
        try {
            String out = translate(s);
            return out == null ? s : out;
        } catch (RuntimeException ex) {
            return s;   // mai rompere il registro per un formato inatteso
        }
    }

    /**
     * ONDATA 4 punto 13: tipo di un'azione per l'icona (nomi di ProfileLists: warn, mute, ban, sanction, ticket, items, mine, upgrade,
     * reward, shop, staff, other). Legge sia il testo italiano sia quello tecnico vecchio.
     */
    public static String kindOf(String text) {
        String low = text == null ? "" : italian(text).toLowerCase(Locale.ROOT);
        if (low.contains("warn")) {
            return "warn";
        }
        if (low.contains("mute")) {
            return "mute";
        }
        if (low.contains("ban") || low.contains("blacklist")) {
            return "ban";
        }
        if (low.contains("sanzion") || low.contains("sospension")) {
            return "sanction";
        }
        if (low.contains("ticket")) {
            return "ticket";
        }
        if (low.contains("miniera") || low.contains("miniere")) {
            return "mine";
        }
        if (low.contains("potenziament") || low.contains("colpo") || low.contains("colpi")) {
            return "upgrade";
        }
        if (low.contains("ricompens") || low.contains("vip") || low.contains("rank") || low.contains("assegno") || low.contains("esperienza")) {
            return "reward";
        }
        if (low.contains("negozi") || low.contains("shop")) {
            return "shop";
        }
        if (low.contains("ball") || low.contains("palle") || low.contains("oggett") || low.contains("blocc") || low.contains("ha dato")) {
            return "items";
        }
        if (low.contains("tutor") || low.contains("grado") || low.contains("pex") || low.contains("nick") || low.contains("regol")) {
            return "staff";
        }
        return "other";
    }

    private static String translate(String s) {
        if (s.startsWith("NEGATO")) {
            return denied(s);
        }
        Matcher m = CMD.matcher(s);
        if (m.matches()) {
            String where = m.group(3) == null ? "" : " (il player e' offline: lo fara' al prossimo accesso)";
            String d = command(m.group(4).trim().split("\\s+"));
            return d == null ? null : d + where;
        }
        if (s.startsWith("profile.") || s.startsWith("sanctions.") || s.startsWith("staff.")) {
            return record(s);
        }
        if (s.startsWith("rules ") || s.startsWith("staffrules ")) {
            return rules(s);
        }
        if (s.startsWith("cambio nick ")) {
            return nick(s);
        }
        if (s.startsWith("task #")) {
            Matcher t = Pattern.compile("^task #(\\d+) ordine (\\S+) completato(?: \\| (.*))?$").matcher(s);
            if (t.matches()) {
                return "Ha completato l'ordine " + t.group(2) + " della task #" + t.group(1)
                        + (t.group(3) == null || t.group(3).isBlank() ? "" : ": " + t.group(3));
            }
        }
        if (s.startsWith("importa regolamento ")) {
            Matcher t = Pattern.compile("^importa regolamento (.*?) \\| aggiunte (\\d+)$").matcher(s);
            if (t.matches()) {
                return "Ha importato il regolamento " + t.group(1) + " (regole aggiunte: " + t.group(2) + ")";
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ negati

    private static String denied(String s) {
        // "NEGATO tetto group.verb (userprofile)", "NEGATO su se stesso group.verb | args", "NEGATO group.verb | args", "NEGATO gruppo g | args"
        String rest = s.substring("NEGATO".length()).trim();
        String reason = "il suo grado non lo permette";
        if (rest.startsWith("tetto ")) {
            reason = "supera il limite del suo grado";
            rest = rest.substring(6);
        } else if (rest.startsWith("su se stesso ")) {
            reason = "non puo' farlo su se stesso";
            rest = rest.substring(13);
        } else if (rest.startsWith("gruppo ")) {
            reason = "non puo' usare questo gruppo di comandi";
        }
        String what = null;
        int bar = rest.indexOf(" | ");
        if (bar >= 0) {
            what = command(rest.substring(bar + 3).trim().split("\\s+"));
        }
        if (what == null) {
            String head = bar >= 0 ? rest.substring(0, bar) : rest;
            what = head.startsWith("profile.see") ? "aprire un profilo"
                    : head.startsWith("sanctions.see") ? "vedere le regole"
                    : "eseguire un comando";
            what = "ha provato a " + what;
        } else {
            what = "ha provato a fare: " + lower(what);
        }
        return "NEGATO: " + what + " (" + reason + ")";
    }

    // ------------------------------------------------------------------ comandi /adminmania <gruppo> <nome> ...

    private static String command(String[] a) {
        if (a.length == 0) {
            return null;
        }
        String g = a[0].toLowerCase(Locale.ROOT);
        g = switch (g) {
            case "economia" -> "economy";
            case "profilo" -> "profile";
            case "oggetti" -> "items";
            case "costruzione" -> "build";
            case "negozi" -> "shops";
            case "sistema" -> "system";
            default -> g;
        };
        if (g.equals("shops")) {
            return "Ha usato il comando negozi" + (a.length > 1 ? " (" + join(a, 1) + ")" : "");
        }
        if (a.length < 2) {
            return null;
        }
        String n = a[1].toLowerCase(Locale.ROOT);
        String[] r = new String[a.length - 2];
        System.arraycopy(a, 2, r, 0, r.length);
        switch (g + ":" + n) {
            case "economy:coin", "economy:blockcoin", "economy:blockshell":
                return counter(n, r, 0);
            case "profile:mine":
                return mineLevel(r);
            case "profile:ball":
                return ball(r);
            case "profile:upgrade":
                return upgrade(r);
            case "profile:power":
                return power(r);
            case "profile:stamina":
                return stamina(r);
            case "profile:rewards":
                return rewards(r);
            case "profile:reset":
                return "Ha azzerato tutti i dati di " + target(r, 0);
            case "items:get":
                return r.length == 0 ? null : "Ha preso l'oggetto " + r[0] + (r.length > 1 ? " per " + r[1] : "");
            case "items:block":
                return r.length == 0 ? null : "Ha preso il blocco " + r[0] + (r.length > 1 ? " per " + r[1] : "");
            case "items:cheque":
                return cheque(r);
            case "items:list":
                return "Ha guardato la lista degli oggetti";
            case "build:block":
                return build(r, false);
            case "build:mines":
                return build(r, true);
            case "system:reload":
                return "Ha ricaricato il plugin";
            case "system:limits":
                return "Ha cambiato i limiti giornalieri dei ruoli";
            case "system:bgtest", "system:guidebug":
                return "Ha usato il test grafico delle GUI";
            case "system:tutorial":
                return "Ha usato il tutorial";
            default:
                return null;
        }
    }

    /** coin / blockcoin / blockshell: [azione, numero, giocatore]. */
    private static String counter(String what, String[] r, int from) {
        if (r.length == 0) {
            return null;
        }
        String act = r[0].toLowerCase(Locale.ROOT);
        if (isGive(act)) {
            return "Ha dato " + amount(r, 1) + what + " a " + target(r, 2);
        }
        if (isTake(act)) {
            return "Ha tolto " + amount(r, 1) + what + " a " + target(r, 2);
        }
        if (act.equals("reset")) {
            return "Ha azzerato i " + what + " di " + target(r, 1);
        }
        return null;
    }

    private static String mineLevel(String[] r) {
        if (r.length == 0) {
            return null;
        }
        String act = r[0].toLowerCase(Locale.ROOT);
        if (isGive(act)) {
            return "Ha aumentato di " + (r.length > 1 ? r[1] : "1") + " il livello miniera di " + target(r, 2);
        }
        if (isTake(act)) {
            return "Ha ridotto di " + (r.length > 1 ? r[1] : "1") + " il livello miniera di " + target(r, 2);
        }
        if (act.equals("reset")) {
            return "Ha azzerato il livello miniera di " + target(r, 1);
        }
        return null;
    }

    /** ball: [azione, tipo, numero, giocatore]. */
    private static String ball(String[] r) {
        if (r.length < 2) {
            return null;
        }
        String act = r[0].toLowerCase(Locale.ROOT);
        String type = ballType(r[1]);
        if (isGive(act)) {
            return "Ha dato " + amount(r, 2) + ballWord(type, true) + " a " + target(r, 3);
        }
        if (isTake(act)) {
            return "Ha tolto " + amount(r, 2) + ballWord(type, true) + " a " + target(r, 3);
        }
        if (act.equals("reset")) {
            return "Ha azzerato " + (type.isEmpty() ? "tutte le ball" : "le ball " + type) + " di " + target(r, 2);
        }
        return null;
    }

    /** "standardball" -> "standard"; "all" -> "" (tutti i tipi). */
    private static String ballType(String raw) {
        String t = raw.toLowerCase(Locale.ROOT);
        if (t.equals("all")) {
            return "";
        }
        return t.endsWith("ball") && t.length() > 4 ? t.substring(0, t.length() - 4) : t;
    }

    private static String ballWord(String type, boolean withSpace) {
        return type.isEmpty() ? "ball di tutti i tipi" : "ball " + type;
    }

    /** upgrade: [azione, id, numero, giocatore]. */
    private static String upgrade(String[] r) {
        if (r.length < 2) {
            return null;
        }
        String act = r[0].toLowerCase(Locale.ROOT);
        String id = upgradeName(r[1]);
        if (isGive(act)) {
            return "Ha aumentato di " + (r.length > 2 ? r[2] : "1") + " livelli " + id + " a " + target(r, 3);
        }
        if (isTake(act)) {
            return "Ha ridotto di " + (r.length > 2 ? r[2] : "1") + " livelli " + id + " a " + target(r, 3);
        }
        if (act.equals("reset")) {
            return "Ha azzerato " + id + " di " + target(r, 2);
        }
        return null;
    }

    private static String upgradeName(String id) {
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "damage" -> "il potenziamento danno";
            case "cooldown" -> "il potenziamento ricarica";
            case "speed" -> "il potenziamento velocita'";
            case "capacity" -> "il potenziamento capacita'";
            case "all" -> "tutti i potenziamenti";
            default -> "il potenziamento " + id;
        };
    }

    private static String power(String[] r) {
        if (r.length == 0) {
            return null;
        }
        return switch (r[0].toLowerCase(Locale.ROOT)) {
            case "give" -> "Ha dato un colpo potenziato a " + target(r, 1);
            case "set" -> "Ha impostato a " + (r.length > 1 ? r[1] : "?") + " i colpi potenziati di " + target(r, 2);
            case "reset" -> "Ha azzerato i colpi potenziati di " + target(r, 1);
            default -> null;
        };
    }

    private static String stamina(String[] r) {
        if (r.length == 0) {
            return null;
        }
        return switch (r[0].toLowerCase(Locale.ROOT)) {
            case "set" -> "Ha impostato la stamina di " + target(r, 2) + " al " + (r.length > 1 ? r[1].replace("%", "") : "?") + "%";
            case "refill" -> "Ha riempito la stamina di " + target(r, 1);
            case "empty" -> "Ha svuotato la stamina di " + target(r, 1);
            case "see" -> null;
            default -> "Ha cambiato la modalita' della stamina di " + target(r, 1);
        };
    }

    private static String rewards(String[] r) {
        if (r.length == 0) {
            return null;
        }
        String sub = r[0].toLowerCase(Locale.ROOT);
        if (sub.equals("exp") && r.length > 1) {
            return "Ha modificato l'esperienza delle ricompense";
        }
        if ((sub.equals("livello") || sub.equals("level") || sub.equals("lvl")) && r.length > 2) {
            String act = r[2].toLowerCase(Locale.ROOT);
            String what = "i livelli di ricompensa " + r[1];
            if (isGive(act)) {
                return "Ha dato " + amount(r, 3) + what + " a " + target(r, 4);
            }
            if (isTake(act)) {
                return "Ha tolto " + amount(r, 3) + what + " a " + target(r, 4);
            }
            if (act.equals("set")) {
                return "Ha impostato a " + (r.length > 3 ? r[3] : "?") + " " + what + " di " + target(r, 4);
            }
            if (act.equals("reset")) {
                return "Ha azzerato " + what + " di " + target(r, 3);
            }
        }
        return "Ha modificato le ricompense";
    }

    private static String cheque(String[] r) {
        if (r.length == 0) {
            return null;
        }
        return "Ha dato " + amount(r, 1) + "assegni " + r[0] + " a " + target(r, 2);
    }

    private static String build(String[] r, boolean mines) {
        if (r.length == 0) {
            return null;
        }
        String sub = r[0].toLowerCase(Locale.ROOT);
        String n = r.length > 1 ? " " + r[1] : "";
        return switch (sub) {
            case "get" -> "Ha preso il blocco" + n;
            case "wand" -> "Ha preso la bacchetta di costruzione";
            case "pos1" -> "Ha scelto il primo punto dell'area";
            case "pos2" -> "Ha scelto il secondo punto dell'area";
            case "set" -> "Ha riempito l'area scelta con dei blocchi" + (n.isEmpty() ? "" : " (blocco" + n + ")");
            case "replace" -> "Ha sostituito dei blocchi nell'area scelta";
            case "remove" -> mines ? "Ha eliminato la miniera" + n : "Ha tolto i blocchi dell'area scelta";
            case "undo" -> "Ha annullato l'ultima modifica di costruzione";
            case "createmines" -> "Ha creato la miniera" + n;
            case "deletemines" -> "Ha eliminato la miniera" + n;
            case "changemines", "editmines" -> "Ha modificato la miniera" + n;
            case "area" -> "Ha controllato l'area di una miniera";
            default -> null;
        };
    }

    // ------------------------------------------------------------------ audit delle GUI

    private static String record(String s) {
        String[] t = s.split("\\s+");
        String head = t[0];
        String n1 = t.length > 1 ? t[1] : "";
        if (head.equals("profile.reset")) {
            return switch (n1) {
                case "player" -> "Ha azzerato tutto il profilo di " + at(t, 2);
                case "mines" -> "Ha azzerato le miniere di " + at(t, 2);
                case "upgrades" -> "Ha azzerato i potenziamenti di " + at(t, 2);
                default -> null;
            };
        }
        if (head.equals("sanctions.undo") && n1.equals("resetall")) {
            return "Ha tolto tutte le sanzioni (mute, ban e warn) a " + at(t, 2);
        }
        if (head.startsWith("profile.") && n1.equals("mine")) {   // profile.get|remove mine <miniera> <nick>
            String act = head.substring(8);
            return (act.equals("get") ? "Ha sbloccato la miniera " : "Ha tolto la miniera ") + at(t, 2) + " a " + at(t, 3);
        }
        if (head.startsWith("profile.") && n1.equals("upgrade")) {   // profile.<verbo> upgrade <id> <nick> livello <L>
            return "Ha impostato " + upgradeName(at(t, 2)) + " di " + at(t, 3) + " al livello " + at(t, 5);
        }
        if (head.startsWith("profile.") && n1.startsWith("ricompense")) {
            String who = t.length > 2 && UUID_RE.matcher(t[2]).matches() ? nameOf(t[2]) : "un player";
            return "Ha modificato le ricompense di " + who;
        }
        if (head.equals("profile.edit") && (n1.equals("vip") || n1.equals("rank") || n1.equals("stamina"))) {
            return switch (n1) {
                case "vip" -> vip(t);
                case "rank" -> rank(t);
                case "stamina" -> {
                    String cmd = at(t, 2);
                    String off = s.endsWith("(offline)") ? " (il player e' offline: lo fara' al prossimo accesso)" : "";
                    yield switch (cmd) {
                        case "set" -> at(t, 4).startsWith("(") || at(t, 4).isEmpty()
                                ? "Ha cambiato la stamina di " + at(t, 3) + off
                                : "Ha impostato la stamina di " + at(t, 3) + " al " + at(t, 4) + "%" + off;
                        case "refill" -> "Ha riempito la stamina di " + at(t, 3) + off;
                        case "empty" -> "Ha svuotato la stamina di " + at(t, 3) + off;
                        default -> "Ha cambiato la stamina di " + at(t, 3) + off;
                    };
                }
                default -> null;
            };
        }
        if (head.startsWith("profile.") && t.length >= 4) {   // profile.<verbo> <cmd> <item> <nick> [n]
            String item = itemName(t[2].toLowerCase(Locale.ROOT));
            String who = t[3];
            String n = t.length > 4 ? t[4] : "";
            return switch (n1) {
                case "give" -> "Ha dato " + (n.isEmpty() ? "" : n + " ") + item + " a " + who;
                case "remove" -> "Ha tolto " + (n.isEmpty() ? "" : n + " ") + item + " a " + who;
                case "reset" -> "Ha azzerato " + item + " di " + who;
                case "set", "setuses" -> "Ha impostato a " + (n.isEmpty() ? "?" : n) + " " + item + " di " + who;
                default -> null;
            };
        }
        if (head.startsWith("sanctions.")) {
            return sanction(t);
        }
        if (head.startsWith("staff.")) {
            return staff(t, s);
        }
        return null;
    }

    /** profile.edit vip add GRADO N dur | remove N [-Ng] | plus Dg N | minus Dg N | rank GRADO N | duration N dur (GRADO = vip, mvp, deluxe, elite, royal). */
    private static String vip(String[] t) {
        String cmd = at(t, 2);
        return switch (cmd) {
            case "add" -> {
                boolean g = VipGrades.ALL.contains(at(t, 3).toLowerCase(Locale.ROOT));   // vecchio formato (senza grado): add N dur
                int n = g ? 4 : 3;
                yield "Ha dato il rank " + (g ? at(t, 3).toUpperCase(Locale.ROOT) : "VIP") + " a " + at(t, n)
                        + (t.length > n + 1 ? " (" + join(t, n + 1) + ")" : "");
            }
            case "remove" -> t.length > 4 ? "Ha tolto " + t[4].replace("-", "").replace("g", " giorni di VIP a ") + at(t, 3)
                    : "Ha tolto il VIP a " + at(t, 3);
            case "plus" -> "Ha aggiunto " + at(t, 3).replace("g", " giorni di VIP a ") + at(t, 4);
            case "minus" -> "Ha tolto " + at(t, 3).replace("g", " giorni di VIP a ") + at(t, 4);
            case "rank" -> "Ha cambiato il rank di " + at(t, 4) + " in " + at(t, 3).toUpperCase(Locale.ROOT);
            case "duration" -> "Ha impostato la durata del VIP di " + at(t, 3) + (t.length > 4 ? " a " + join(t, 4) : "");
            default -> null;
        };
    }

    private static String rank(String[] t) {   // profile.edit rank remove <rank> N | add|change <rank> N dur
        String cmd = at(t, 2);
        String rank = at(t, 3);
        return switch (cmd) {
            case "remove" -> "Ha tolto il rank " + rank + " a " + at(t, 4);
            case "add" -> "Ha dato il rank " + rank + " a " + at(t, 4) + (t.length > 5 ? " (" + join(t, 5) + ")" : "");
            case "change" -> "Ha cambiato la durata del rank " + rank + " di " + at(t, 4) + (t.length > 5 ? " (" + join(t, 5) + ")" : "");
            default -> null;
        };
    }

    /** sanctions.<mute|ban|warn> <add|reduce|remove|reset> <nick> [Mm] | sanctions.<k> add <nick> regola <codice>. */
    private static String sanction(String[] t) {
        String k = t[0].substring(10);
        String noun = switch (k) {
            case "mute" -> "mute";
            case "ban" -> "ban";
            case "warn" -> "warn";
            default -> null;
        };
        if (noun == null) {
            return null;
        }
        String c1 = at(t, 1);
        if (c1.equals("add") && t.length >= 5 && at(t, 3).equals("regola")) {
            return "Ha dato un " + noun + " a " + at(t, 2) + " per la regola " + at(t, 4);
        }
        String who = at(t, 2);
        String min = t.length > 3 ? t[3].replace("m", "") : "";
        return switch (c1) {
            case "add" -> "Ha dato un " + noun + " a " + who + (min.isEmpty() ? "" : " di " + min + " minuti");
            case "reduce" -> "Ha ridotto il " + noun + " di " + who + (min.isEmpty() ? "" : " di " + min + " minuti");
            case "remove" -> "Ha tolto un " + noun + " a " + who;
            case "reset" -> "Ha azzerato i " + noun + " di " + who;
            default -> null;
        };
    }

    private static String staff(String[] t, String raw) {
        String k = t[0].substring(6);
        String who = at(t, 1);
        switch (k) {
            case "unsuspend":
                return "Ha tolto la sospensione a " + who;
            case "warn", "depex", "sospensione": {
                String rule = raw.contains(" regola ") ? raw.substring(raw.indexOf(" regola ") + 8).trim() : "";
                String what = k.equals("warn") ? "un warn staff a " : k.equals("depex") ? "un depex a " : "una sospensione a ";
                return "Ha dato " + what + who + (rule.isEmpty() ? "" : " per la regola " + rule);
            }
            case "reset": {   // staff.reset <tipo> <nick> (n)
                String kind = at(t, 1);
                String nick = at(t, 2);
                String plural = kind.equals("sospensioni") ? "le sospensioni" : kind.equals("depex") ? "i depex" : "i warn staff";
                return "Ha azzerato " + plural + " di " + nick + (t.length > 3 ? " " + t[3] : "");
            }
            case "delete": {   // staff.delete <tipo> <nick>
                String kind = at(t, 1);
                String nick = at(t, 2);
                String what = kind.equals("sospensione") ? "una sospensione" : kind.equals("depex") ? "un depex" : "un warn staff";
                return "Ha eliminato " + what + " di " + nick;
            }
            case "tutor": {   // staff.tutor <nick> -> <tutor|nessuno>
                String tut = raw.contains(" -> ") ? raw.substring(raw.indexOf(" -> ") + 4).trim() : "?";
                return tut.equals("nessuno") ? "Ha tolto il tutor di " + who : "Ha cambiato il tutor di " + who + ": ora e' " + tut;
            }
            default:
                return null;
        }
    }

    private static String rules(String s) {
        boolean staff = s.startsWith("staffrules ");
        String rest = s.substring(staff ? 11 : 6).trim();
        String noun = staff ? "la regola staff " : "la regola ";
        if (rest.startsWith("remove ")) {
            return "Ha eliminato " + noun + rest.substring(7).trim();
        }
        if (rest.startsWith("add ")) {
            String body = rest.substring(4).trim();
            String how = "";
            if (body.endsWith("(sostituita)")) {
                body = body.substring(0, body.length() - 12).trim();
                how = ", al posto di quella che c'era";
            } else if (body.endsWith("(inserita, le altre scalano)")) {
                body = body.substring(0, body.length() - 28).trim();
                how = ", inserita facendo scalare le altre";
            }
            int sp = body.indexOf(' ');
            String code = sp < 0 ? body : body.substring(0, sp);
            String extra = sp < 0 ? "" : body.substring(sp + 1).trim();
            return "Ha creato " + noun + code + (extra.isEmpty() ? "" : " (" + extra + ")") + how;
        }
        return null;
    }

    private static String nick(String s) {   // cambio nick OLD -> NEW (uid, ...)
        Matcher m = Pattern.compile("^cambio nick (\\S+) -> (\\S+)(?: \\((\\S+?),.*\\))?$").matcher(s);
        if (!m.matches()) {
            return null;
        }
        return "Ha cambiato il nick di " + m.group(1) + " in " + m.group(2) + (m.group(3) == null ? "" : " (id " + m.group(3) + ")");
    }

    // ------------------------------------------------------------------ utilita'

    private static String itemName(String it) {
        return switch (it) {
            case "doubleball" -> "ball double";
            case "ghostball" -> "ball ghost";
            case "standardball" -> "ball standard";
            case "explosionball" -> "ball explosion";
            case "power_charges" -> "colpi potenziati sbloccati";
            case "power_uses" -> "utilizzi del colpo potenziato";
            default -> it;   // blockshell, blockcoin, coin
        };
    }

    private static boolean isGive(String a) {
        return a.equals("get") || a.equals("give") || a.equals("add");
    }

    private static boolean isTake(String a) {
        return a.equals("remove") || a.equals("take");
    }

    /** "20 " oppure "" se non c'e' il numero. */
    private static String amount(String[] r, int i) {
        return r.length > i ? r[i] + " " : "";
    }

    private static String target(String[] r, int i) {
        return r.length > i ? r[i] : "se stesso";
    }

    private static String at(String[] t, int i) {
        return t.length > i ? t[i] : "";
    }

    private static String join(String[] t, int from) {
        List<String> l = new ArrayList<>();
        for (int i = from; i < t.length; i++) {
            l.add(t[i]);
        }
        return String.join(" ", l);
    }

    private static String lower(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private static String nameOf(String uuid) {
        try {
            String n = Bukkit.getOfflinePlayer(UUID.fromString(uuid)).getName();
            return n == null ? uuid : n;
        } catch (RuntimeException ex) {
            return uuid;
        }
    }
}
