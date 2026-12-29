package it.blockmania;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Registro persistente di GLOBAL SEARCH. Struttura "a tabelle" pensata per passare a SQL in futuro: ogni file TSV
 * (colonne separate da tab, a capo e backslash protetti con \n \t \\) corrisponde a una tabella di {@code SCHEMA_SQL.txt}
 * (scritto accanto ai file). Cartella: plugins/BlockMania/globalsearch/.
 *
 * <ul>
 *   <li>items.tsv     = tabella gs_items     (una riga per codice: creazione, stato, ultima posizione)</li>
 *   <li>eventi.tsv    = tabella gs_eventi    (storia, solo aggiunte in coda)</li>
 *   <li>duplicati.tsv = tabella gs_duplicati (una riga per copia duplicata rilevata)</li>
 *   <li>sequestri.tsv = tabella gs_sequestri (oggetti tolti dallo staff, con l'item salvato in base64)</li>
 * </ul>
 * Tutto gira sul thread principale; il salvataggio completo e' periodico (GlobalSearch) e allo spegnimento, gli eventi
 * si accodano e si scrivono alla stessa occasione.
 */
final class GsStore {

    /** gs_items */
    static final class Rec {
        String code = "";
        String tipo = "";
        String nome = "";
        String origine = "";
        String creatoDa = "";
        /** OK, USATO, SEQUESTRATO, ELIMINATO. */
        String stato = "OK";
        long creato;
        long lastSeen;
        long posSince;
        int dupCount;
        String posTipo = "";
        String posKey = "";
        String posDesc = "";
        String holderUuid = "";
        String holderNome = "";
    }

    /** gs_eventi */
    record Event(long ts, String code, String tipo, String attoreUuid, String attoreNome, String dettaglio) {
    }

    /** gs_duplicati */
    static final class Dup {
        String code = "";
        int n;
        long ts;
        long risoltoTs;
        String nome = "";
        String tipo = "";
        /** ATTIVO, RISOLTO, SEQUESTRATO, ELIMINATO. */
        String stato = "ATTIVO";
        String holderUuid = "";
        String holderNome = "";
        String posTipo = "";
        String posKey = "";
        String posDesc = "";
        long posSince;
    }

    /** gs_sequestri */
    static final class Seq {
        int id;
        long ts;
        String code = "";
        String nome = "";
        String staff = "";
        String motivo = "";
        /** SEQUESTRATO, ELIMINATO, RILASCIATO. */
        String stato = "SEQUESTRATO";
        String holderNome = "";
        String b64 = "";
    }

    private static final int MAX_EVENTS_IN_MEMORY = 400;

    private final Logger log;
    private final File dir;
    final Map<String, Rec> items = new LinkedHashMap<>();
    private final Map<String, List<Event>> events = new HashMap<>();
    final List<Dup> dups = new ArrayList<>();
    final List<Seq> seqs = new ArrayList<>();
    private final StringBuilder pendingEvents = new StringBuilder();
    boolean dirty;

    GsStore(File pluginFolder, Logger log) {
        this.log = log;
        this.dir = new File(pluginFolder, "globalsearch");
    }

    // ------------------------------------------------------------------ accesso

    Rec rec(String code) {
        return items.get(code);
    }

    List<Event> eventsOf(String code) {
        List<Event> l = events.get(code);
        return l == null ? List.of() : l;
    }

    void addEvent(Event e) {
        List<Event> l = events.computeIfAbsent(e.code(), k -> new ArrayList<>());
        l.add(e);
        if (l.size() > MAX_EVENTS_IN_MEMORY) {
            l.remove(0);
        }
        pendingEvents.append(e.ts()).append('\t').append(esc(e.code())).append('\t').append(esc(e.tipo())).append('\t')
                .append(esc(e.attoreUuid())).append('\t').append(esc(e.attoreNome())).append('\t').append(esc(e.dettaglio())).append('\n');
        dirty = true;
    }

    int nextSeqId() {
        int id = 1;
        for (Seq s : seqs) {
            id = Math.max(id, s.id + 1);
        }
        return id;
    }

    // ------------------------------------------------------------------ testo

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "");
    }

    static String unesc(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char nx = s.charAt(++i);
                sb.append(nx == 't' ? '\t' : nx == 'n' ? '\n' : nx);
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static String col(String[] c, int i) {
        return i < c.length ? unesc(c[i]) : "";
    }

    private static long num(String[] c, int i) {
        try {
            return i < c.length ? Long.parseLong(c[i].trim()) : 0L;
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    // ------------------------------------------------------------------ lettura

    void load() {
        items.clear();
        events.clear();
        dups.clear();
        seqs.clear();
        for (String line : lines("items.tsv")) {
            String[] c = line.split("\t", -1);
            Rec r = new Rec();
            r.code = col(c, 0);
            if (r.code.isEmpty()) {
                continue;
            }
            r.tipo = col(c, 1);
            r.nome = col(c, 2);
            r.origine = col(c, 3);
            r.creatoDa = col(c, 4);
            r.stato = col(c, 5);
            r.creato = num(c, 6);
            r.lastSeen = num(c, 7);
            r.posSince = num(c, 8);
            r.dupCount = (int) num(c, 9);
            r.posTipo = col(c, 10);
            r.posKey = col(c, 11);
            r.posDesc = col(c, 12);
            r.holderUuid = col(c, 13);
            r.holderNome = col(c, 14);
            items.put(r.code, r);
        }
        for (String line : lines("eventi.tsv")) {
            String[] c = line.split("\t", -1);
            if (c.length < 3) {
                continue;
            }
            Event e = new Event(num(c, 0), col(c, 1), col(c, 2), col(c, 3), col(c, 4), col(c, 5));
            List<Event> l = events.computeIfAbsent(e.code(), k -> new ArrayList<>());
            l.add(e);
            if (l.size() > MAX_EVENTS_IN_MEMORY) {
                l.remove(0);
            }
        }
        for (String line : lines("duplicati.tsv")) {
            String[] c = line.split("\t", -1);
            Dup d = new Dup();
            d.code = col(c, 0);
            if (d.code.isEmpty()) {
                continue;
            }
            d.n = (int) num(c, 1);
            d.ts = num(c, 2);
            d.risoltoTs = num(c, 3);
            d.nome = col(c, 4);
            d.tipo = col(c, 5);
            d.stato = col(c, 6);
            d.holderUuid = col(c, 7);
            d.holderNome = col(c, 8);
            d.posTipo = col(c, 9);
            d.posKey = col(c, 10);
            d.posDesc = col(c, 11);
            d.posSince = num(c, 12);
            dups.add(d);
        }
        for (String line : lines("sequestri.tsv")) {
            String[] c = line.split("\t", -1);
            Seq s = new Seq();
            s.id = (int) num(c, 0);
            s.ts = num(c, 1);
            s.code = col(c, 2);
            s.nome = col(c, 3);
            s.staff = col(c, 4);
            s.motivo = col(c, 5);
            s.stato = col(c, 6);
            s.holderNome = col(c, 7);
            s.b64 = col(c, 8);
            if (s.id > 0) {
                seqs.add(s);
            }
        }
        dirty = false;
    }

    private List<String> lines(String name) {
        File f = new File(dir, name);
        if (!f.isFile()) {
            return List.of();
        }
        try {
            return Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            log.warning("GlobalSearch: non riesco a leggere " + name + ": " + ex.getMessage());
            return List.of();
        }
    }

    // ------------------------------------------------------------------ scrittura

    /** Salva tutto (le tabelle intere si riscrivono, gli eventi si aggiungono in coda). */
    void save() {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            log.warning("GlobalSearch: non riesco a creare la cartella " + dir);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Rec r : items.values()) {
            sb.append(esc(r.code)).append('\t').append(esc(r.tipo)).append('\t').append(esc(r.nome)).append('\t').append(esc(r.origine)).append('\t')
                    .append(esc(r.creatoDa)).append('\t').append(esc(r.stato)).append('\t').append(r.creato).append('\t').append(r.lastSeen).append('\t')
                    .append(r.posSince).append('\t').append(r.dupCount).append('\t').append(esc(r.posTipo)).append('\t').append(esc(r.posKey)).append('\t')
                    .append(esc(r.posDesc)).append('\t').append(esc(r.holderUuid)).append('\t').append(esc(r.holderNome)).append('\n');
        }
        write("items.tsv", sb.toString());
        sb.setLength(0);
        for (Dup d : dups) {
            sb.append(esc(d.code)).append('\t').append(d.n).append('\t').append(d.ts).append('\t').append(d.risoltoTs).append('\t').append(esc(d.nome)).append('\t')
                    .append(esc(d.tipo)).append('\t').append(esc(d.stato)).append('\t').append(esc(d.holderUuid)).append('\t').append(esc(d.holderNome)).append('\t')
                    .append(esc(d.posTipo)).append('\t').append(esc(d.posKey)).append('\t').append(esc(d.posDesc)).append('\t').append(d.posSince).append('\n');
        }
        write("duplicati.tsv", sb.toString());
        sb.setLength(0);
        for (Seq s : seqs) {
            sb.append(s.id).append('\t').append(s.ts).append('\t').append(esc(s.code)).append('\t').append(esc(s.nome)).append('\t').append(esc(s.staff)).append('\t')
                    .append(esc(s.motivo)).append('\t').append(esc(s.stato)).append('\t').append(esc(s.holderNome)).append('\t').append(esc(s.b64)).append('\n');
        }
        write("sequestri.tsv", sb.toString());
        if (pendingEvents.length() > 0) {
            try {
                Files.writeString(new File(dir, "eventi.tsv").toPath(), pendingEvents.toString(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                pendingEvents.setLength(0);
            } catch (IOException ex) {
                log.warning("GlobalSearch: eventi non salvati (restano in coda): " + ex.getMessage());
            }
        }
        File schema = new File(dir, "SCHEMA_SQL.txt");
        if (!schema.isFile()) {
            write("SCHEMA_SQL.txt", SCHEMA);
        }
        dirty = false;
    }

    private void write(String name, String text) {
        try {
            Path tmp = new File(dir, name + ".tmp").toPath();
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            Files.move(tmp, new File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            log.warning("GlobalSearch: non riesco a salvare " + name + ": " + ex.getMessage());
        }
    }

    private static final String SCHEMA = """
            -- GLOBAL SEARCH: schema SQL equivalente ai file .tsv di questa cartella (per un futuro passaggio a database).
            -- Le colonne dei file TSV sono nello stesso ordine di queste tabelle. Date = millisecondi Unix (UTC).
            CREATE TABLE gs_items (
              code VARCHAR(16) PRIMARY KEY, tipo VARCHAR(24), nome VARCHAR(255), origine VARCHAR(255), creato_da VARCHAR(64),
              stato VARCHAR(16), creato BIGINT, ultimo_avvistamento BIGINT, pos_dal BIGINT, dup_count INT,
              pos_tipo VARCHAR(24), pos_key VARCHAR(160), pos_desc VARCHAR(255), holder_uuid VARCHAR(36), holder_nome VARCHAR(32));
            CREATE TABLE gs_eventi (
              id BIGINT AUTO_INCREMENT PRIMARY KEY, ts BIGINT, code VARCHAR(16), tipo VARCHAR(24),
              attore_uuid VARCHAR(36), attore_nome VARCHAR(32), dettaglio TEXT, INDEX (code), INDEX (ts));
            CREATE TABLE gs_duplicati (
              code VARCHAR(16), n INT, ts BIGINT, risolto_ts BIGINT, nome VARCHAR(255), tipo VARCHAR(24), stato VARCHAR(16),
              holder_uuid VARCHAR(36), holder_nome VARCHAR(32), pos_tipo VARCHAR(24), pos_key VARCHAR(160), pos_desc VARCHAR(255),
              pos_dal BIGINT, PRIMARY KEY (code, n));
            CREATE TABLE gs_sequestri (
              id INT PRIMARY KEY, ts BIGINT, code VARCHAR(16), nome VARCHAR(255), staff VARCHAR(32), motivo VARCHAR(255),
              stato VARCHAR(16), holder_nome VARCHAR(32), item_base64 MEDIUMTEXT);
            """;
}
