package it.blockmania;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.logging.Logger;

/**
 * Elenco degli oggetti seguiti da Global Search (GUI /gsearch): UN SOLO elenco condiviso da tutto lo staff col permesso
 * blockmania.globalsearch, salvato in plugins/BlockMania/globalsearch/cerca.yml (resta dopo la chiusura della GUI e il riavvio).
 * Le sezioni CERCA e TROVATI della GUI sono due viste dello stesso elenco: CERCA le mostra tutte, TROVATI solo quelle con trovato=true.
 * Togliere una voce (da una vista qualsiasi) la toglie dall'elenco, quindi sparisce da entrambe.
 */
final class GsWatch {

    static final class E {
        String code = "";
        String nome = "";
        boolean trovato;
        String dove = "";
        String chi = "";
        long ts;
        String b64 = "";

        ItemStack item() {
            try {
                return ItemStack.deserializeBytes(Base64.getDecoder().decode(b64));
            } catch (RuntimeException ex) {
                return null;
            }
        }
    }

    static final int MAX = 21;

    private final File file;
    private final Logger log;
    final List<E> list = new ArrayList<>();

    GsWatch(File pluginFolder, Logger log) {
        this.file = new File(new File(pluginFolder, "globalsearch"), "cerca.yml");
        this.log = log;
        load();
    }

    private void load() {
        list.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection s = y.getConfigurationSection("voci");
        if (s == null) {
            return;
        }
        for (String k : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(k);
            if (c == null) {
                continue;
            }
            E e = new E();
            e.code = c.getString("code", "");
            e.nome = c.getString("nome", "");
            e.trovato = c.getBoolean("trovato", false);
            e.dove = c.getString("dove", "");
            e.chi = c.getString("chi", "");
            e.ts = c.getLong("ts", 0L);
            e.b64 = c.getString("item", "");
            if (!e.code.isEmpty()) {
                list.add(e);
            }
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        int i = 0;
        for (E e : list) {
            String p = "voci.v" + (i++) + ".";
            y.set(p + "code", e.code);
            y.set(p + "nome", e.nome);
            y.set(p + "trovato", e.trovato);
            y.set(p + "dove", e.dove);
            y.set(p + "chi", e.chi);
            y.set(p + "ts", e.ts);
            y.set(p + "item", e.b64);
        }
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            log.warning("GlobalSearch: non riesco a salvare cerca.yml: " + ex);
        }
    }

    E get(String code) {
        for (E e : list) {
            if (e.code.equals(code)) {
                return e;
            }
        }
        return null;
    }

    /** Aggiunge (se manca) una voce da cercare. Ritorna null se l'elenco e' pieno. */
    E add(String code, String nome, ItemStack icon, String chi) {
        E e = get(code);
        if (e != null) {
            return e;
        }
        if (list.size() >= MAX) {
            return null;
        }
        e = new E();
        e.code = code;
        e.nome = nome;
        e.chi = chi;
        e.ts = System.currentTimeMillis();
        e.b64 = Base64.getEncoder().encodeToString(icon.serializeAsBytes());
        list.add(e);
        save();
        return e;
    }

    /** Segna come TROVATO (aggiunge la voce se non c'era: es. confisca dalla lista duplicati). */
    void markFound(String code, String nome, ItemStack icon, String dove, String chi) {
        E e = get(code);
        if (e == null) {
            ItemStack one = icon.clone();
            one.setAmount(1);
            e = add(code, nome, one, chi);
            if (e == null) {
                list.remove(0);          // pieno: si libera la voce piu' vecchia
                e = add(code, nome, one, chi);
            }
        }
        e.trovato = true;
        e.dove = dove;
        e.chi = chi;
        e.ts = System.currentTimeMillis();
        save();
    }

    void remove(String code) {
        if (list.removeIf(e -> e.code.equals(code))) {
            save();
        }
    }

    List<E> view(boolean soloTrovati) {
        List<E> out = new ArrayList<>();
        for (E e : list) {
            if (!soloTrovati || e.trovato) {
                out.add(e);
            }
        }
        return out;
    }
}
