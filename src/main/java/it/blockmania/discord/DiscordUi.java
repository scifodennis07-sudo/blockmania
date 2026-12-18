package it.blockmania.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Formattazione di tempi e nomi, e disegno degli embed (pannello e schede). Solo funzioni statiche. */
final class DiscordUi {

    private static final Pattern TIMER_SUFFIX = Pattern.compile("\\s*\\[\\d+:\\d{2}(:\\d{2})?]$");

    private DiscordUi() {
    }

    // ------------------------------------------------------------------ tempi

    /** Durata come m:ss (oppure h:mm:ss da un'ora in su). */
    static String mmss(long ms) {
        long sec = Math.max(0, ms) / 1000;
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        if (h > 0) {
            return h + ":" + two(m) + ":" + two(s);
        }
        return (sec / 60) + ":" + two(s);
    }

    static String hms(long ts, ZoneId zone) {
        if (ts <= 0) {
            return "-";
        }
        return DateTimeFormatter.ofPattern("HH:mm:ss").withZone(zone).format(Instant.ofEpochMilli(ts));
    }

    private static String two(long n) {
        return n < 10 ? "0" + n : Long.toString(n);
    }

    // ------------------------------------------------------------------ nomi

    static String esc(String s) {
        return MarkdownSanitizer.escape(s == null ? "" : s);
    }

    static String stripTimer(String name) {
        if (name == null) {
            return "";
        }
        String out = TIMER_SUFFIX.matcher(name).replaceFirst("");
        return out.isBlank() ? name : out;
    }

    /** "Nome [4:12]" in al massimo 32 caratteri (il nome viene accorciato, il timer no). */
    static String nickWithTimer(String base, String timer) {
        String suffix = " [" + timer + "]";
        int max = Math.max(1, 32 - suffix.length());
        String b = base == null ? "" : base;
        if (b.length() > max) {
            b = b.substring(0, max);
            if (!b.isEmpty() && Character.isHighSurrogate(b.charAt(b.length() - 1))) {
                b = b.substring(0, b.length() - 1);
            }
        }
        return b.stripTrailing() + suffix;
    }

    /** Nome di una stanza vocale: prefisso + nick, solo lettere minuscole, numeri, - e _. */
    static String roomName(String prefix, String nick) {
        StringBuilder sb = new StringBuilder();
        for (char c : (nick == null ? "" : nick).toLowerCase(Locale.ROOT).toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_') {
                sb.append(c);
            } else if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '-') {
                sb.append('-');
            }
        }
        String n = sb.length() == 0 ? "player" : sb.toString();
        String full = prefix + n;
        return full.length() > 100 ? full.substring(0, 100) : full;
    }

    private static String cut(String s, int max) {
        if (s == null || s.isBlank()) {
            return "-";
        }
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    // ------------------------------------------------------------------ pannello

    static MessageEmbed panel(DiscordConfig cfg, List<Waiter> coda, Collection<Assistenza> aperte, long now) {
        EmbedBuilder b = new EmbedBuilder();
        b.setTitle("Coda assistenza (" + coda.size() + ")");
        b.setColor(coda.isEmpty() ? 0x95A5A6 : 0xF1C40F);
        StringBuilder sb = new StringBuilder();
        if (coda.isEmpty()) {
            sb.append("Nessuno in attesa.");
        }
        int shown = 0;
        for (Waiter w : coda) {
            if (shown >= 15) {
                sb.append("... e altri ").append(coda.size() - shown).append('\n');
                break;
            }
            shown++;
            sb.append("**").append(shown).append(".** ").append(esc(w.name))
                    .append(w.fake ? " (finto)" : "")
                    .append("  entrato `").append(hms(w.joinedAt, cfg.zone)).append("`")
                    .append("  attesa `").append(mmss(now - w.joinedAt)).append("`\n");
        }
        b.setDescription(sb.toString());
        List<String> inCorso = new ArrayList<>();
        for (Assistenza a : aperte) {
            if (!a.chiusa) {
                inCorso.add(esc(a.playerName) + " con " + esc(a.respName) + " (" + mmss(now - a.inizio) + ")");
            }
        }
        if (!inCorso.isEmpty()) {
            String v = String.join("\n", inCorso);
            b.addField("In assistenza (" + inCorso.size() + ")", cut(v, 1000), false);
        }
        b.setFooter("Aggiornato ogni " + cfg.panelSec + " secondi");
        return b.build();
    }

    // ------------------------------------------------------------------ scheda

    static MessageEmbed card(DiscordConfig cfg, Assistenza a, long now) {
        EmbedBuilder b = new EmbedBuilder();
        b.setTitle("Assistenza #" + a.id + (a.chiusa ? " (chiusa)" : " (in corso)"));
        int color = !a.chiusa ? 0x2ECC71 : (a.votoInSospeso ? 0xE67E22 : 0x3498DB);
        b.setColor(color);
        b.addField("Player", cut(esc(a.playerName) + (a.fake ? " (finto)" : ""), 200), true);
        b.addField("Responsabile", cut(esc(a.respName), 200), true);
        if (a.iniziataDa != null && !a.iniziataDa.equals(a.respName)) {
            b.addField("Iniziata da", cut(esc(a.iniziataDa), 200), true);
        }
        b.addField("Reparto", cut(esc(a.reparto), 200), true);
        b.addField("Motivo", cut(esc(a.motivo), 900), false);
        b.addField("In attesa dalle", hms(a.attesaDal, cfg.zone), true);
        b.addField("Inizio assistenza", hms(a.inizio, cfg.zone), true);
        b.addField("Attesa", mmss(a.inizio - a.attesaDal), true);
        if (a.chiusa) {
            b.addField("Durata totale", mmss(a.chiusaAlle - a.inizio), true);
        } else {
            b.addField("Durata in corso", mmss(now - a.inizio), true);
        }
        List<String> collab = new ArrayList<>();
        for (java.util.Map.Entry<String, String> e : a.aiutanti.entrySet()) {
            collab.add(e.getKey().startsWith("fake:") ? esc(e.getValue()) : "<@" + e.getKey() + ">");
        }
        for (String n : a.collaboratori) {
            if (!a.aiutanti.containsValue(n)) {
                collab.add(esc(n));
            }
        }
        if (!collab.isEmpty()) {
            b.addField("Collaboratori", cut(String.join(", ", collab), 900), false);
        }
        if (!a.chiusa && a.roomId != null && !a.stanzaEliminata) {
            b.addField("Stanza", "<#" + a.roomId + ">", true);
        }
        b.addField("Voto", votoText(a), false);

        // storico: una riga per azione; se e' troppo lungo si tengono le ultime
        List<String> lines = new ArrayList<>();
        for (Assistenza.Riga r : a.storico) {
            lines.add("`" + hms(r.ts(), cfg.zone) + "` " + esc(r.testo()));
        }
        StringBuilder sb = new StringBuilder("**Storico**\n");
        int start = 0;
        int total = 0;
        for (String l : lines) {
            total += l.length() + 1;
        }
        while (start < lines.size() - 1 && total > 3500) {
            total -= lines.get(start).length() + 1;
            start++;
        }
        if (start > 0) {
            sb.append("... (").append(start).append(" righe precedenti)\n");
        }
        for (int i = start; i < lines.size(); i++) {
            sb.append(lines.get(i)).append('\n');
        }
        b.setDescription(sb.toString());
        b.setFooter("Assistenza #" + a.id);
        return b.build();
    }

    private static String votoText(Assistenza a) {
        if (a.stelle > 0) {
            String s = "★".repeat(a.stelle) + "☆".repeat(5 - a.stelle) + " " + a.stelle + "/5 a "
                    + esc(a.chiusaDaNome);
            if (a.commento != null && !a.commento.isBlank()) {
                s += "\nCommento: " + esc(cut(a.commento, 300));
            }
            return cut(s, 1000);
        }
        if (a.votoInSospeso) {
            return "in sospeso" + (a.dmFallito ? " (DM chiuso)" : "");
        }
        return a.chiusa ? "-" : "dopo la chiusura";
    }
}
