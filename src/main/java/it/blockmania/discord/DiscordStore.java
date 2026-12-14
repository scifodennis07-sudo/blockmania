package it.blockmania.discord;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stato del bot (coda, assistenze, voti in sospeso, valutazioni) e sua conversione da/verso discord-data.yml.
 * Gli oggetti si toccano solo dal thread del bot; la scrittura del file avviene su un altro thread
 * a partire da un testo YAML gia' pronto.
 */
final class DiscordStore {

    int nextId = 1;
    String panelMsgId;
    final LinkedHashMap<String, Waiter> coda = new LinkedHashMap<>();
    final LinkedHashMap<Integer, Assistenza> assistenze = new LinkedHashMap<>();
    /** player -> numero dell'assistenza da votare. */
    final Map<String, Integer> votiInSospeso = new HashMap<>();
    final List<Valutazione> valutazioni = new CopyOnWriteArrayList<>();

    // ------------------------------------------------------------------ scrittura

    String toYaml() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next-id", nextId);
        y.set("panel-message-id", panelMsgId);
        int i = 0;
        for (Waiter w : coda.values()) {
            String p = "coda." + (i++) + ".";
            y.set(p + "id", w.id);
            y.set(p + "nome", w.name);
            y.set(p + "base", w.baseName);
            y.set(p + "finto", w.fake);
            y.set(p + "entrato", w.joinedAt);
            y.set(p + "soprannome", w.origNick);
            y.set(p + "soprannome-cambiato", w.nickChanged);
            y.set(p + "ruolo-dato", w.roleAdded);
        }
        for (Assistenza a : assistenze.values()) {
            String p = "assistenze." + a.id + ".";
            y.set(p + "player-id", a.playerId);
            y.set(p + "player-nome", a.playerName);
            y.set(p + "finto", a.fake);
            y.set(p + "resp-id", a.respId);
            y.set(p + "resp-nome", a.respName);
            y.set(p + "iniziata-da", a.iniziataDa);
            List<String> aiut = new ArrayList<>();
            for (Map.Entry<String, String> e : a.aiutanti.entrySet()) {
                aiut.add(e.getKey() + "|" + e.getValue());
            }
            y.set(p + "aiutanti", aiut);
            y.set(p + "collaboratori", new ArrayList<>(a.collaboratori));
            List<String> att = new ArrayList<>();
            for (Map.Entry<String, Long> e : a.inAttesaDiEntrare.entrySet()) {
                att.add(e.getKey() + "|" + e.getValue());
            }
            y.set(p + "in-attesa-di-entrare", att);
            y.set(p + "attesa-dal", a.attesaDal);
            y.set(p + "inizio", a.inizio);
            y.set(p + "chiusa-alle", a.chiusaAlle);
            y.set(p + "reparto", a.reparto);
            y.set(p + "motivo", a.motivo);
            y.set(p + "stanza", a.roomId);
            y.set(p + "scheda", a.cardMsgId);
            y.set(p + "chiusa", a.chiusa);
            y.set(p + "chiusa-da-id", a.chiusaDaId);
            y.set(p + "chiusa-da-nome", a.chiusaDaNome);
            y.set(p + "elimina-stanza-alle", a.eliminaStanzaAlle);
            y.set(p + "stanza-eliminata", a.stanzaEliminata);
            y.set(p + "voto-in-sospeso", a.votoInSospeso);
            y.set(p + "dm-fallito", a.dmFallito);
            y.set(p + "stelle", a.stelle);
            y.set(p + "votata-alle", a.votataAlle);
            y.set(p + "commento", a.commento);
            List<String> st = new ArrayList<>();
            for (Assistenza.Riga r : a.storico) {
                st.add(r.ts() + "|" + r.testo());
            }
            y.set(p + "storico", st);
        }
        for (Map.Entry<String, Integer> e : votiInSospeso.entrySet()) {
            y.set("voti-in-sospeso." + e.getValue(), e.getKey());   // numero assistenza -> id player
        }
        int v = 0;
        for (Valutazione r : valutazioni) {
            String p = "valutazioni." + (v++) + ".";
            y.set(p + "ts", r.ts());
            y.set(p + "staff", r.staff());
            y.set(p + "stelle", r.stelle());
            y.set(p + "player", r.player());
            y.set(p + "durata-ms", r.durataMs());
            y.set(p + "assistenza", r.id());
            y.set(p + "reparto", r.reparto());
            y.set(p + "commento", r.commento());
        }
        return y.saveToString();
    }

    // ------------------------------------------------------------------ lettura

    static DiscordStore load(File file) {
        DiscordStore s = new DiscordStore();
        if (!file.exists()) {
            return s;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        s.nextId = Math.max(1, y.getInt("next-id", 1));
        s.panelMsgId = y.getString("panel-message-id");
        ConfigurationSection coda = y.getConfigurationSection("coda");
        if (coda != null) {
            for (String k : coda.getKeys(false)) {
                ConfigurationSection c = coda.getConfigurationSection(k);
                if (c == null || c.getString("id") == null) {
                    continue;
                }
                Waiter w = new Waiter(c.getString("id"), c.getString("nome", "?"), c.getBoolean("finto"),
                        c.getLong("entrato"));
                w.baseName = c.getString("base", w.name);
                w.origNick = c.getString("soprannome");
                w.nickChanged = c.getBoolean("soprannome-cambiato");
                w.roleAdded = c.getBoolean("ruolo-dato");
                s.coda.put(w.id, w);
            }
        }
        ConfigurationSection as = y.getConfigurationSection("assistenze");
        if (as != null) {
            for (String k : as.getKeys(false)) {
                ConfigurationSection c = as.getConfigurationSection(k);
                int id;
                try {
                    id = Integer.parseInt(k);
                } catch (NumberFormatException ex) {
                    continue;
                }
                if (c == null) {
                    continue;
                }
                Assistenza a = new Assistenza(id);
                a.playerId = c.getString("player-id");
                a.playerName = c.getString("player-nome", "?");
                a.fake = c.getBoolean("finto");
                a.respId = c.getString("resp-id");
                a.respName = c.getString("resp-nome", "?");
                a.iniziataDa = c.getString("iniziata-da", a.respName);
                for (String line : c.getStringList("aiutanti")) {
                    String[] p = line.split("\\|", 2);
                    if (p.length == 2) {
                        a.aiutanti.put(p[0], p[1]);
                    }
                }
                a.collaboratori.addAll(c.getStringList("collaboratori"));
                for (String line : c.getStringList("in-attesa-di-entrare")) {
                    String[] p = line.split("\\|", 2);
                    if (p.length == 2) {
                        try {
                            a.inAttesaDiEntrare.put(p[0], Long.parseLong(p[1]));
                        } catch (NumberFormatException ignored) {
                            // riga rovinata: saltata
                        }
                    }
                }
                a.attesaDal = c.getLong("attesa-dal");
                a.inizio = c.getLong("inizio");
                a.chiusaAlle = c.getLong("chiusa-alle");
                a.reparto = c.getString("reparto", "da indicare");
                a.motivo = c.getString("motivo", "da indicare");
                a.roomId = c.getString("stanza");
                a.cardMsgId = c.getString("scheda");
                a.chiusa = c.getBoolean("chiusa");
                a.chiusaDaId = c.getString("chiusa-da-id");
                a.chiusaDaNome = c.getString("chiusa-da-nome");
                a.eliminaStanzaAlle = c.getLong("elimina-stanza-alle");
                a.stanzaEliminata = c.getBoolean("stanza-eliminata");
                a.votoInSospeso = c.getBoolean("voto-in-sospeso");
                a.dmFallito = c.getBoolean("dm-fallito");
                a.stelle = c.getInt("stelle");
                a.votataAlle = c.getLong("votata-alle");
                a.commento = c.getString("commento", "");
                for (String line : c.getStringList("storico")) {
                    String[] p = line.split("\\|", 2);
                    if (p.length == 2) {
                        try {
                            a.storico.add(new Assistenza.Riga(Long.parseLong(p[0]), p[1]));
                        } catch (NumberFormatException ignored) {
                            // riga rovinata: saltata
                        }
                    }
                }
                s.assistenze.put(id, a);
            }
        }
        ConfigurationSection vs = y.getConfigurationSection("voti-in-sospeso");
        if (vs != null) {
            for (String k : vs.getKeys(false)) {
                try {
                    s.votiInSospeso.put(vs.getString(k), Integer.parseInt(k));
                } catch (NumberFormatException ignored) {
                    // saltato
                }
            }
        }
        ConfigurationSection vals = y.getConfigurationSection("valutazioni");
        if (vals != null) {
            for (String k : vals.getKeys(false)) {
                ConfigurationSection c = vals.getConfigurationSection(k);
                if (c == null) {
                    continue;
                }
                s.valutazioni.add(new Valutazione(c.getLong("ts"), c.getString("staff", "?"), c.getInt("stelle"),
                        c.getString("player", "?"), c.getLong("durata-ms"), c.getInt("assistenza"),
                        c.getString("reparto", "da indicare"), c.getString("commento", "")));
            }
        }
        return s;
    }
}
