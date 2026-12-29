package it.blockmania;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Rank speciali cumulabili (youtuber, streamer, booster, partner) e VIP, anche a tempo. Si salvano in
 * special-ranks.yml (funziona anche con il player offline: e' solo un file), la scadenza e' automatica (controllo ogni
 * 30 s + controllo al momento della lettura). Contiene anche le funzioni delle pex (font minecraft:pex_l = solo logo,
 * pex_n = pillola col nome, pex = logo + pillola): glifo = U+E300 + indice (docs/PEX_TAG.md del pack).
 * Da usare dal thread principale.
 */
public final class SpecialRanks {

    /** Rank speciali non staff, nell'ordine di priorita' (il primo e' quello mostrato sopra la testa). */
    public static final List<String> RANKS = List.of("youtuber", "streamer", "partner", "booster");
    public static final String VIP = "vip";
    /** Gradi VIP in ordine crescente (vault del deposito: 1, 2, 3, 4, 5): gli stessi di VaultManager.RANKS e di rewards-gui.daily.grade-multipliers. */
    public static final List<String> VIP_GRADES = VipGrades.ALL;

    /** Indice del glifo per id (stile permesso, con "-"): U+E300 + indice. */
    private static final List<String> GLYPH_IDS = List.of("player", "vip", "jr-helper", "helper", "jr-mod", "mod", "sr-mod", "jr-admin",
            "admin", "sr-admin", "co-founder", "founder", "builder", "dev", "t-maker", "youtuber", "streamer", "booster", "partner",
            "mvp", "deluxe", "elite", "royal");   // 19..22: gradi VIP piu' alti (U+E313..E316), pex nel pack come gli altri rank

    public static final Key FONT_LOGO = Key.key("minecraft", "pex_l");
    public static final Key FONT_NAME = Key.key("minecraft", "pex_n");
    public static final Key FONT_BOTH = Key.key("minecraft", "pex");

    private static SpecialRanks instance;

    /** Istanza unica (creata al primo uso, avvia da sola il controllo delle scadenze). */
    public static synchronized SpecialRanks of(BlockMania p) {
        if (instance == null || instance.plugin != p) {
            instance = new SpecialRanks(p);
        }
        return instance;
    }

    private final BlockMania plugin;
    private final File file;
    /** uuid -> (rank -> scadenza in ms, 0 = per sempre). */
    private final Map<UUID, Map<String, Long>> ranks = new LinkedHashMap<>();
    /** uuid -> scadenza del VIP (0 = per sempre); presente = e' VIP. */
    private final Map<UUID, Long> vips = new LinkedHashMap<>();
    /** uuid -> grado VIP (vip, mvp, deluxe, elite, royal); assente = "vip" (dati salvati prima dei gradi). */
    private final Map<UUID, String> vipGrades = new LinkedHashMap<>();
    /** uuid -> quando e' diventato VIP (ms; assente = non registrato, VIP dato prima di 2.1.1). Resta con gli upgrade di grado. */
    private final Map<UUID, Long> vipSince = new LinkedHashMap<>();

    private SpecialRanks(BlockMania plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "special-ranks.yml");
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::expire, 200L, 600L);
    }

    // ------------------------------------------------------------------ persistenza

    private void load() {
        ranks.clear();
        vips.clear();
        vipGrades.clear();
        vipSince.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        var rs = y.getConfigurationSection("ranks");
        if (rs != null) {
            for (String k : rs.getKeys(false)) {
                try {
                    UUID u = UUID.fromString(k);
                    var sec = rs.getConfigurationSection(k);
                    if (sec == null) {
                        continue;
                    }
                    Map<String, Long> m = new LinkedHashMap<>();
                    for (String r : sec.getKeys(false)) {
                        if (RANKS.contains(r)) {
                            m.put(r, sec.getLong(r, 0L));
                        }
                    }
                    if (!m.isEmpty()) {
                        ranks.put(u, m);
                    }
                } catch (IllegalArgumentException ex) {
                    plugin.getLogger().warning("special-ranks.yml: uuid non valido " + k);
                }
            }
        }
        var vs = y.getConfigurationSection("vip");
        if (vs != null) {
            for (String k : vs.getKeys(false)) {
                try {
                    vips.put(UUID.fromString(k), vs.getLong(k, 0L));
                    String gr = y.getString("vipgrade." + k, VIP);
                    vipGrades.put(UUID.fromString(k), VIP_GRADES.contains(gr) ? gr : VIP);
                    long since = y.getLong("vipsince." + k, 0L);
                    if (since > 0) {
                        vipSince.put(UUID.fromString(k), since);
                    }
                } catch (IllegalArgumentException ex) {
                    plugin.getLogger().warning("special-ranks.yml: uuid non valido " + k);
                }
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, Long>> e : ranks.entrySet()) {
            for (Map.Entry<String, Long> r : e.getValue().entrySet()) {
                y.set("ranks." + e.getKey() + "." + r.getKey(), r.getValue());
            }
        }
        for (Map.Entry<UUID, Long> e : vips.entrySet()) {
            y.set("vip." + e.getKey(), e.getValue());
            y.set("vipgrade." + e.getKey(), vipGrades.getOrDefault(e.getKey(), VIP));
            if (vipSince.containsKey(e.getKey())) {
                y.set("vipsince." + e.getKey(), vipSince.get(e.getKey()));
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("special-ranks.yml: " + ex.getMessage());
        }
    }

    private static boolean dead(long exp, long now) {
        return exp > 0 && exp <= now;
    }

    /** Toglie VIP e rank scaduti, avvisa chi e' online e aggiorna le pex. */
    public void expire() {
        long now = System.currentTimeMillis();
        List<UUID> touched = new ArrayList<>();
        for (var it = vips.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (dead(e.getValue(), now)) {
                it.remove();
                String old = vipGrades.remove(e.getKey());
                vipSince.remove(e.getKey());
                gradeCommands(e.getKey(), old == null ? VIP : old, "on-remove");
                touched.add(e.getKey());
                tell(e.getKey(), "&7Il tuo grado &e" + (old == null ? VIP : old).toUpperCase(Locale.ROOT) + " &7è scaduto: non hai più i suoi vantaggi.");
            }
        }
        for (var it = ranks.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            boolean ch = e.getValue().entrySet().removeIf(r -> {
                boolean d = dead(r.getValue(), now);
                if (d) {
                    tell(e.getKey(), "&7Il tuo rank &f" + r.getKey().toUpperCase(Locale.ROOT) + " &7è scaduto: non hai più i suoi vantaggi.");
                }
                return d;
            });
            if (e.getValue().isEmpty()) {
                it.remove();
            }
            if (ch) {
                touched.add(e.getKey());
            }
        }
        if (!touched.isEmpty()) {
            save();
            for (UUID u : touched) {
                refresh(u);
            }
        }
    }

    private void tell(UUID u, String msg) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) {
            p.sendMessage(plugin.color(msg));
        }
    }

    private void refresh(UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p != null && plugin.getNametags() != null) {
            plugin.getNametags().refresh(p);
        }
    }

    // ------------------------------------------------------------------ API (contratto)

    /** Id dei rank speciali attivi del player (youtuber, streamer, booster, partner), nell'ordine di priorita'. */
    public List<String> ranksOf(UUID u) {
        List<String> out = new ArrayList<>();
        Map<String, Long> m = u == null ? null : ranks.get(u);
        if (m == null) {
            return out;
        }
        long now = System.currentTimeMillis();
        for (String r : RANKS) {
            Long exp = m.get(r);
            if (exp != null && !dead(exp, now)) {
                out.add(r);
            }
        }
        return out;
    }

    /** Scadenza (ms) di un rank speciale: 0 = per sempre o assente. */
    public long rankExpiry(UUID u, String rank) {
        Map<String, Long> m = u == null ? null : ranks.get(u);
        Long e = m == null ? null : m.get(rank);
        return e == null ? 0L : e;
    }

    /** Aggiunge (o cambia la scadenza di) un rank speciale. expiresAt 0 = per sempre. False se il rank non esiste. */
    public boolean add(UUID u, String rank, long expiresAtMillisOr0) {
        String r = rank == null ? "" : rank.toLowerCase(Locale.ROOT);
        if (u == null || !RANKS.contains(r)) {
            return false;
        }
        ranks.computeIfAbsent(u, k -> new LinkedHashMap<>()).put(r, Math.max(0L, expiresAtMillisOr0));
        ensureIds(u);
        save();
        refresh(u);
        return true;
    }

    /** Toglie un rank speciale. False se il player non lo aveva. */
    public boolean remove(UUID u, String rank) {
        Map<String, Long> m = u == null ? null : ranks.get(u);
        if (m == null || m.remove(rank == null ? "" : rank.toLowerCase(Locale.ROOT)) == null) {
            return false;
        }
        if (m.isEmpty()) {
            ranks.remove(u);
        }
        save();
        refresh(u);
        return true;
    }

    /** Grado VIP del player (vip, mvp, deluxe, elite, royal) se e' VIP (non scaduto), null se e' un player semplice. */
    public String vipOf(UUID u) {
        Long e = u == null ? null : vips.get(u);
        return e != null && !dead(e, System.currentTimeMillis()) ? vipGrades.getOrDefault(u, VIP) : null;
    }

    /** Da quando il player e' VIP in ms (0 = non registrato: VIP dato prima che si salvasse la data). */
    public long vipSince(UUID u) {
        Long s = u == null ? null : vipSince.get(u);
        return s == null ? 0L : s;
    }

    /** Scadenza del VIP in ms (0 = per sempre o non VIP). */
    public long vipExpiry(UUID u) {
        Long e = u == null ? null : vips.get(u);
        return e == null ? 0L : e;
    }

    /**
     * Da' o toglie il VIP (gradeOrNull null = toglie; altrimenti uno di VIP_GRADES, un valore sconosciuto vale "vip"). expiresAt 0 = per sempre.
     * Se il grado cambia (o il VIP viene tolto) eseguono i comandi opzionali di config vip-grades.&lt;grado&gt;.on-remove / on-grant (es. gruppo LuckPerms).
     */
    public void setVip(UUID u, String gradeOrNull, long expiresAtMillisOr0) {
        if (u == null) {
            return;
        }
        String old = vips.containsKey(u) ? vipGrades.getOrDefault(u, VIP) : null;
        if (gradeOrNull == null) {
            vips.remove(u);
            vipGrades.remove(u);
            vipSince.remove(u);
            if (old != null) {
                gradeCommands(u, old, "on-remove");
            }
        } else {
            String g = gradeOrNull.toLowerCase(Locale.ROOT);
            g = VIP_GRADES.contains(g) ? g : VIP;
            if (!vips.containsKey(u)) {
                vipSince.put(u, System.currentTimeMillis());   // nuovo VIP: da adesso (gli upgrade e le proroghe non cambiano la data)
            }
            vips.put(u, Math.max(0L, expiresAtMillisOr0));
            vipGrades.put(u, g);
            ensureIds(u);
            if (!g.equals(old)) {
                if (old != null) {
                    gradeCommands(u, old, "on-remove");
                }
                gradeCommands(u, g, "on-grant");
            }
        }
        save();
        refresh(u);
    }

    /** Comandi di console opzionali per un grado (config vip-grades.&lt;grado&gt;.&lt;when&gt;, %player% = nick). Vuoti di default: il grado vale subito dentro il plugin. */
    private void gradeCommands(UUID u, String grade, String when) {
        String name = Bukkit.getOfflinePlayer(u).getName();
        if (name == null) {
            return;
        }
        for (String cmd : plugin.getConfig().getStringList("vip-grades." + grade + "." + when)) {
            if (!cmd.isBlank()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", name));
            }
        }
    }

    private void ensureIds(UUID u) {
        if (plugin.getPlayerIds() != null) {
            plugin.getPlayerIds().userId(u);
        }
    }

    // ------------------------------------------------------------------ glifi e componenti

    /** Id normalizzato (stile permesso: minuscolo, "-" al posto di "_"). */
    public static String norm(String rankId) {
        return rankId == null ? "" : rankId.toLowerCase(Locale.ROOT).replace('_', '-').replace("'", "-");
    }

    /** Indice del glifo (0..22) o -1. */
    public static int glyphIndex(String rankId) {
        String n = norm(rankId);
        if (n.equals("developer")) {
            n = "dev";
        } else if (n.equals("texturemaker")) {
            n = "t-maker";
        }
        return GLYPH_IDS.indexOf(n);
    }

    private static String glyphChar(String rankId) {
        int i = glyphIndex(rankId);
        return i < 0 ? "" : String.valueOf((char) (0xE300 + i));
    }

    /** Carattere U+E3xx del solo logo (font minecraft:pex_l). */
    public static String glyphLogo(String rankId) {
        return glyphChar(rankId);
    }

    /** Carattere U+E3xx della pillola col nome (font minecraft:pex_n). */
    public static String glyphName(String rankId) {
        return glyphChar(rankId);
    }

    /** Come da contratto: carattere del font scelto (solo logo, solo pillola, altrimenti logo + pillola insieme). */
    public static String component(String rankId, boolean logoOnly, boolean nameOnly) {
        return glyphChar(rankId);
    }

    /** Componente pronto col font giusto: logoOnly = pex_l, nameOnly = pex_n, altrimenti logo + pillola (pex). */
    public static Component comp(String rankId, boolean logoOnly, boolean nameOnly) {
        String g = glyphChar(rankId);
        if (g.isEmpty()) {
            return Component.empty();
        }
        Key font = logoOnly ? FONT_LOGO : nameOnly ? FONT_NAME : FONT_BOTH;
        return Component.text(g).font(font).color(NamedTextColor.WHITE);
    }

    /** Per le GUI (profili, liste staff): logo + pillola insieme. */
    public static Component guiComponent(String rankId) {
        return comp(rankId, false, false);
    }

    /** Id del rank mostrato per un player: staff piu' alto > VIP > rank speciale > "player". */
    public String topRank(UUID u) {
        List<String> all = displayRanks(u);
        return all.isEmpty() ? "player" : all.get(0);
    }

    /**
     * Tutti i rank da mostrare in ordine di priorita': grado staff (scala o ruolo speciale staff), VIP, rank speciali.
     * Vuoto = player semplice.
     */
    public List<String> displayRanks(UUID u) {
        List<String> out = new ArrayList<>();
        StaffRoles sr = plugin.getStaffRoles();
        if (sr != null) {
            List<String> r = sr.rolesOf(u);   // grado della scala per primo, poi builder/dev/t-maker
            out.addAll(r);
        }
        String vip = vipOf(u);
        if (vip != null) {
            out.add(vip);   // il grado VIP vero (vip, mvp, deluxe, elite, royal), non sempre "vip"
        }
        out.addAll(ranksOf(u));
        return out;
    }
}
