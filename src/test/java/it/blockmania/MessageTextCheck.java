package it.blockmania;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * CONTROLLO AUTOMATICO dei testi (2.0.5). Fallisce (exit 1, e quindi anche la build) se:
 *  1) un pulsante scritto nel codice senza lore (pane("...", List.of()), bind(h, pop, id, "nome", null...)) non ha una descrizione in
 *     {@link ButtonTexts};
 *  2) una descrizione di pulsante e' troppo lunga (oltre 2 righe corte), non finisce con il punto, nomina il tasto Q o contiene parole
 *     inglesi vietate;
 *  3) un messaggio (config.yml messages.*, messaggi di default nel codice, tooltip) contiene una parola inglese o tecnica vietata
 *     (empty, denied, locked, null, RV, failed, invalid...). Le parole dei comandi che il player deve scrivere (get, remove, see, empty,
 *     locked...) sono ammesse solo se subito dopo c'e' la spiegazione in italiano tra parentesi: "empty (svuota)".
 * Si lancia a mano (javac -d out src/main/java/it/blockmania/ButtonTexts.java src/test/java/it/blockmania/MessageTextCheck.java;
 * java -cp out it.blockmania.MessageTextCheck dalla cartella del progetto) e parte da solo in "mvn package" (exec-maven-plugin).
 */
public final class MessageTextCheck {

    /** Parole vietate nei messaggi e nelle descrizioni (minuscolo, parola intera). */
    static final List<String> FORBIDDEN = List.of("null", "undefined", "denied", "failed", "failure", "invalid", "unknown", "error",
            "success", "please", "cannot", "loading", "enabled", "disabled", "unavailable", "missing", "required", "exception",
            "timeout", "true", "false", "none", "n/a", "rv", "forbidden", "allowed", "locked", "unlocked", "empty", "click", "cooldown",
            "stacktrace", "debug", "todo", "fixme");

    /** Parole dei comandi: ammesse se subito dopo c'e' " (spiegazione)" oppure se la riga e' una guida ai comandi. */
    static final List<String> COMMAND_WORDS = List.of("locked", "empty", "click", "unlocked");

    private static int fails;
    private static int buttonsSeen;
    private static int messagesSeen;

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".");
        checkDescriptions();
        checkButtons(root);
        checkConfigMessages(root);
        checkJavaMessages(root);
        if (fails > 0) {
            System.out.println("MessageTextCheck: " + fails + " problemi.");
            System.exit(1);
        }
        System.out.println("MessageTextCheck: tutto a posto (" + buttonsSeen + " pulsanti senza lore e " + messagesSeen + " testi di messaggi controllati, "
                + ButtonTexts.BY_LABEL.size() + " etichette e " + ButtonTexts.BY_ID.size() + " id con descrizione).");
    }

    // ---------------------------------------------------------------- 2) le descrizioni

    private static void checkDescriptions() {
        for (Map.Entry<String, String> e : ButtonTexts.BY_LABEL.entrySet()) {
            checkDescription("etichetta \"" + e.getKey() + "\"", e.getValue());
        }
        for (Map.Entry<String, String> e : ButtonTexts.BY_ID.entrySet()) {
            checkDescription("id \"" + e.getKey() + "\"", e.getValue());
        }
    }

    private static void checkDescription(String who, String d) {
        if (d == null || d.isBlank()) {
            fail(who + ": descrizione vuota");
            return;
        }
        if (d.length() > 62) {
            fail(who + ": descrizione troppo lunga (" + d.length() + " caratteri, max 62): " + d);
        }
        if (!d.endsWith(".")) {
            fail(who + ": la descrizione deve finire con il punto: " + d);
        }
        if (Pattern.compile("\\bQ\\b|tasto Q|premi Q").matcher(d).find()) {
            fail(who + ": la descrizione non deve nominare il tasto Q: " + d);
        }
        String bad = forbidden(d);
        if (bad != null) {
            fail(who + ": parola inglese vietata \"" + bad + "\" in: " + d);
        }
    }

    // ---------------------------------------------------------------- 1) i pulsanti nel codice

    private static final Pattern PANE_EMPTY = Pattern.compile("\\bpane\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*,\\s*(?:List\\.of\\(\\)|null|new ArrayList<>\\(\\)|Collections\\.emptyList\\(\\))\\s*[,)]");
    private static final Pattern BIND = Pattern.compile("\\bbind(?:Typed)?\\(\\s*h\\s*,\\s*[^,]+,\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|[A-Za-z_.()]+)\\s*,\\s*(\"(?:[^\"\\\\]|\\\\.)*\")\\s*,");

    private static void checkButtons(Path root) throws IOException {
        for (Path f : javaFiles(root)) {
            String name = f.getFileName().toString();
            String src = read(f);
            Matcher m = PANE_EMPTY.matcher(src);
            while (m.find()) {
                buttonsSeen++;
                String label = ButtonTexts.plain(unescape(m.group(1)));
                if (label.isEmpty() || ButtonTexts.NOT_BUTTONS.contains(label)) {
                    continue;
                }
                if (!ButtonTexts.has(label)) {
                    fail(name + ":" + line(src, m.start()) + ": il pulsante \"" + label + "\" non ha nessuna descrizione (aggiungila in ButtonTexts)");
                }
            }
            m = BIND.matcher(src);
            while (m.find()) {
                buttonsSeen++;
                String id = m.group(1).startsWith("\"") ? unescape(m.group(1)).replace("\"", "") : null;
                String label = unescape(m.group(2)).replace("\"", "");
                if (ButtonTexts.describeId(id, label) == null && !ButtonTexts.NOT_BUTTONS.contains(ButtonTexts.plain(label))) {
                    fail(name + ":" + line(src, m.start()) + ": il tasto \"" + label + "\" (id " + id + ") non ha nessuna descrizione (aggiungila in ButtonTexts)");
                }
            }
        }
    }

    // ---------------------------------------------------------------- 3) i messaggi

    private static void checkConfigMessages(Path root) throws IOException {
        Path cfg = root.resolve("src/main/resources/config.yml");
        if (!Files.exists(cfg)) {
            return;
        }
        boolean inMessages = false;
        int n = 0;
        for (String l : Files.readAllLines(cfg, StandardCharsets.UTF_8)) {
            n++;
            if (l.startsWith("messages:")) {
                inMessages = true;
                continue;
            }
            if (inMessages && !l.isEmpty() && !l.startsWith(" ") && !l.startsWith("#")) {
                inMessages = false;
            }
            if (!inMessages) {
                continue;
            }
            String t = l.trim();
            if (t.startsWith("text:")) {
                String bad = forbidden(t.substring(5));
                if (bad != null) {
                    fail("config.yml:" + n + ": parola inglese vietata \"" + bad + "\": " + t);
                }
                // un messaggio deve dire qualcosa: almeno 3 parole
                String body = t.substring(5).replace("\"", "").trim();
                if (body.split("\\s+").length < 3) {
                    fail("config.yml:" + n + ": messaggio troppo corto, spiega cosa e' successo e perche': " + t);
                }
            }
        }
    }

    private static final Pattern SINK = Pattern.compile("(GuiMsg\\.send|GuiMsg\\.sendTiny|sendMessage|sendActionBar|feedback|sendDefault|noPermission|ensureMessage|\\bdeny|\\berr|\\bnotify)\\(");
    private static final Pattern LIT = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");

    private static void checkJavaMessages(Path root) throws IOException {
        for (Path f : javaFiles(root)) {
            String name = f.getFileName().toString();
            String src = read(f);
            Matcher m = SINK.matcher(src);
            while (m.find()) {
                String stmt = statement(src, m.end() - 1);
                Matcher lm = LIT.matcher(stmt);
                while (lm.find()) {
                    String lit = lm.group(1);
                    if (lit.indexOf(' ') < 0 || lit.startsWith("/") || lit.startsWith("blockmania.") || lit.startsWith("message-sounds")) {
                        continue;   // chiavi, permessi, comandi
                    }
                    messagesSeen++;
                    String bad = forbidden(lit);
                    if (bad != null) {
                        fail(name + ":" + line(src, m.start()) + ": parola inglese vietata \"" + bad + "\" nel messaggio: " + lit);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- utilita'

    /** La prima parola vietata nel testo (o null). Le parole dei comandi sono ammesse se spiegate: "empty (svuota)". */
    static String forbidden(String text) {
        String t = text.toLowerCase(Locale.ROOT).replaceAll("%[a-z_0-9]+%", " ").replaceAll("\\{[a-z]+:[^}]*}", " ");
        for (String w : FORBIDDEN) {
            Matcher m = Pattern.compile("(?<![a-z0-9_/<\\-])" + Pattern.quote(w) + "(?![a-z0-9_\\-])").matcher(t);
            while (m.find()) {
                if (COMMAND_WORDS.contains(w)) {
                    String after = t.substring(m.end());
                    if (after.startsWith(" (") || after.startsWith(", ") || after.startsWith(" o ") || after.startsWith(" oppure ")
                            || after.startsWith("|")) {
                        if (t.contains("scrivi") || t.contains("scegli") || t.contains("comando")) {
                            continue;   // guida ai comandi: la parola e' quella da scrivere
                        }
                    }
                }
                return w;
            }
        }
        return null;
    }

    private static String unescape(String s) {
        return s.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static String statement(String s, int open) {
        int depth = 0;
        boolean str = false;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (str) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    str = false;
                }
            } else if (c == '"') {
                str = true;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return s.substring(open, i + 1);
                }
            }
        }
        return s.substring(open, Math.min(s.length(), open + 300));
    }

    private static int line(String src, int pos) {
        int n = 1;
        for (int i = 0; i < pos; i++) {
            if (src.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }

    private static List<Path> javaFiles(Path root) throws IOException {
        List<Path> out = new ArrayList<>();
        Path base = root.resolve("src/main/java");
        if (!Files.exists(base)) {
            return out;
        }
        try (Stream<Path> w = Files.walk(base)) {
            w.filter(p -> p.toString().endsWith(".java")).sorted().forEach(out::add);
        }
        return out;
    }

    private static String read(Path f) throws IOException {
        return Files.readString(f, StandardCharsets.UTF_8);
    }

    private static void fail(String msg) {
        fails++;
        System.out.println("ERRORE: " + msg);
    }
}
