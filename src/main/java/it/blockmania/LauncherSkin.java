package it.blockmania;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Colori delle braccia del lanciapalle in prima persona, presi dalla skin del giocatore.
 * Il pack usa una texture grigia con tintindex (0 = manica, 1 = mano): qui si calcolano i due colori
 * (CustomModelData colors[0] = manica, colors[1] = mano). Download della skin SEMPRE asincrono, con cache
 * in memoria e su disco (plugins/BlockMania/skincache), timeout breve e colori di default se qualcosa non va.
 */
public final class LauncherSkin {

    /** Grigio di base delle texture (tools/genera_lanciapalle_fpv.py: TINT_SLEEVE_GRAY / TINT_HAND_GRAY): il colore e' compensato. */
    static final int GRAY_SLEEVE = 220, GRAY_HAND = 240;
    static final int DEF_SLEEVE = 0x566B34, DEF_HAND = 0xE0B898;   // verde mimetico / pelle media
    private static final long RETRY_MS = 5 * 60_000L;

    private record Entry(String url, int sleeve, int hand) {
    }

    private final BlockMania plugin;
    private final Map<UUID, Entry> cache = new ConcurrentHashMap<>();
    private final Map<UUID, int[]> override = new ConcurrentHashMap<>();
    private final Map<UUID, Long> failed = new ConcurrentHashMap<>();
    private final Set<UUID> loading = ConcurrentHashMap.newKeySet();
    /** Profilo di prova (comando /bm lanciapalle skintest): {profilo, slim}. */
    private final Map<UUID, Object[]> testProfile = new ConcurrentHashMap<>();
    private boolean realWarned;
    private HttpClient http;

    public LauncherSkin(BlockMania plugin) {
        this.plugin = plugin;
    }

    /** Colori da mettere in CustomModelData.colors: [manica, mano]. Non blocca mai: se la skin non e' ancora pronta, default. */
    public List<Color> colorsFor(Player p) {
        UUID id = p.getUniqueId();
        int[] o = override.get(id);
        if (o != null) {
            return List.of(compensate(o[0], GRAY_SLEEVE), compensate(o[1], GRAY_HAND));
        }
        Entry e = cache.get(id);
        if (e == null) {
            refresh(p);
            return List.of(compensate(DEF_SLEEVE, GRAY_SLEEVE), compensate(DEF_HAND, GRAY_HAND));
        }
        return List.of(compensate(e.sleeve(), GRAY_SLEEVE), compensate(e.hand(), GRAY_HAND));
    }

    /** Colore di prova (comando debug); null = torna alla skin. */
    public void setOverride(Player p, Integer sleeve, Integer hand) {
        if (sleeve == null) {
            override.remove(p.getUniqueId());
        } else {
            override.put(p.getUniqueId(), new int[]{sleeve, hand});
        }
    }

    public String describe(Player p) {
        int[] o = override.get(p.getUniqueId());
        if (o != null) {
            return String.format("prova manica #%06X mano #%06X", o[0], o[1]);
        }
        Entry e = cache.get(p.getUniqueId());
        if (e == null) {
            return "skin non ancora letta (default)";
        }
        return String.format("skin: manica #%06X mano #%06X", e.sleeve(), e.hand());
    }

    public void forget(Player p) {
        UUID id = p.getUniqueId();
        cache.remove(id);
        override.remove(id);
        failed.remove(id);
        loading.remove(id);
        testProfile.remove(id);
    }

    private static Color compensate(int rgb, int gray) {
        double k = 255.0 / gray;
        int r = Math.min(255, (int) Math.round(((rgb >> 16) & 255) * k));
        int g = Math.min(255, (int) Math.round(((rgb >> 8) & 255) * k));
        int b = Math.min(255, (int) Math.round((rgb & 255) * k));
        return Color.fromRGB(r, g, b);
    }

    // ---------------------------------------------------------------- skin REALE (special model player_head + shader nel pack)

    /** Profilo di prova per il giocatore (null = usa la sua skin vera). */
    public void setTestProfile(Player p, PlayerProfile profile, boolean slim) {
        if (profile == null) {
            testProfile.remove(p.getUniqueId());
        } else {
            testProfile.put(p.getUniqueId(), new Object[]{profile, slim});
        }
    }

    public boolean hasTestProfile(Player p) {
        return testProfile.containsKey(p.getUniqueId());
    }

    /**
     * Profilo (uuid, nome e proprieta' "textures" con la skin firmata da Mojang) da mettere nel componente profile del
     * lanciapalle: il client disegna le braccia con QUELLA skin (shader del pack). Ogni volta rilegge il profilo del
     * giocatore, quindi se cambia skin (SkinsRestorer ecc.) il valore cambia da solo. null = non riuscito: il chiamante
     * usa le mani tinte (vecchio sistema).
     */
    public ResolvableProfile realProfile(Player p) {
        try {
            Object[] t = testProfile.get(p.getUniqueId());
            PlayerProfile pp = t != null ? (PlayerProfile) t[0] : p.getPlayerProfile();
            UUID uuid = pp.getId() != null ? pp.getId() : p.getUniqueId();
            String name = pp.getName() != null ? pp.getName() : p.getName();
            ResolvableProfile.Builder b = ResolvableProfile.resolvableProfile().uuid(uuid).name(name);
            boolean hasTex = false;
            for (ProfileProperty pr : pp.getProperties()) {
                if ("textures".equals(pr.getName())) {
                    b.addProperty(pr);
                    hasTex = true;
                }
            }
            if (!hasTex) {
                // senza skin personalizzata: textures vuote (il client usa la skin predefinita dell'uuid, come per il giocatore)
                // e il profilo e' completo, cosi' il client non fa nessuna richiesta di rete per risolverlo
                b.addProperty(new ProfileProperty("textures", "eyJ0ZXh0dXJlcyI6e319"));
            }
            return b.build();
        } catch (Throwable ex) {
            if (!realWarned) {
                realWarned = true;
                plugin.getLogger().warning("lanciapalle: skin reale non disponibile (" + ex + "), uso le mani tinte");
            }
            return null;
        }
    }

    /** true = braccia slim (3px, Alex). Dal modello della skin; senza skin personalizzata vale la vecchia regola dell'uuid. */
    public boolean isSlim(Player p) {
        Object[] t = testProfile.get(p.getUniqueId());
        if (t != null) {
            return (Boolean) t[1];
        }
        try {
            PlayerTextures tex = p.getPlayerProfile().getTextures();
            if (tex.getSkin() != null) {
                return tex.getSkinModel() == PlayerTextures.SkinModel.SLIM;
            }
        } catch (Throwable ignored) {
            // senza texture: regola dell'uuid
        }
        return (p.getUniqueId().hashCode() & 1) == 1;
    }

    /** Stessa skin? (uuid + valore textures). */
    static boolean sameProfile(ResolvableProfile a, ResolvableProfile b) {
        if (a == null || b == null) {
            return a == b;
        }
        return java.util.Objects.equals(a.uuid(), b.uuid()) && java.util.Objects.equals(textures(a), textures(b));
    }

    private static String textures(ResolvableProfile r) {
        for (ProfileProperty pr : r.properties()) {
            if ("textures".equals(pr.getName())) {
                return pr.getValue();
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- caricamento asincrono

    /** Rilegge l'URL della skin (thread principale) e, se e' nuovo, la scarica in asincrono. */
    public void refresh(Player p) {
        if (!plugin.getConfig().getBoolean("lanciapalle-fpv.skin-tint.enabled", true)) {
            return;
        }
        UUID id = p.getUniqueId();
        if (loading.contains(id)) {
            return;
        }
        Long f = failed.get(id);
        if (f != null && System.currentTimeMillis() - f < RETRY_MS) {
            return;
        }
        String url;
        boolean slim;
        try {
            PlayerTextures tex = p.getPlayerProfile().getTextures();
            URL u = tex.getSkin();
            url = u != null ? u.toString() : null;
            slim = tex.getSkinModel() == PlayerTextures.SkinModel.SLIM;
        } catch (Throwable t) {
            url = null;
            slim = false;
        }
        if (url == null) {
            failed.put(id, System.currentTimeMillis());
            return;
        }
        Entry cur = cache.get(id);
        if (cur != null && cur.url().equals(url)) {
            return;
        }
        if (!loading.add(id)) {
            return;
        }
        final String fUrl = url;
        final boolean fSlim = slim;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Entry res = null;
            try {
                BufferedImage img = load(fUrl);
                if (img != null) {
                    int[] c = sample(img, fSlim);
                    res = new Entry(fUrl, c[0], c[1]);
                }
            } catch (Throwable t) {
                plugin.getLogger().fine("lanciapalle: skin non letta (" + t.getMessage() + ")");
            }
            final Entry fRes = res;
            Bukkit.getScheduler().runTask(plugin, () -> {
                loading.remove(id);
                if (fRes == null) {
                    failed.put(id, System.currentTimeMillis());
                    return;
                }
                cache.put(id, fRes);
                failed.remove(id);
                Player online = Bukkit.getPlayer(id);
                if (online != null && plugin.getFpv() != null) {
                    plugin.getFpv().resync(online);
                }
            });
        });
    }

    private BufferedImage load(String url) throws Exception {
        URI uri = URI.create(url);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
        if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || !(host.equals("minecraft.net") || host.endsWith(".minecraft.net"))) {
            return null;      // solo il server texture di Mojang
        }
        String name = uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9_-]", "");
        Path dir = plugin.getDataFolder().toPath().resolve("skincache");
        Path file = name.isEmpty() ? null : dir.resolve(name + ".png");
        if (file != null && Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                BufferedImage img = ImageIO.read(in);
                if (img != null) {
                    return img;
                }
            } catch (Exception ignored) {
                // file rovinato: si riscarica
            }
        }
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NORMAL).build();
        }
        HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() != 200 || r.body().length == 0 || r.body().length > 300_000) {
            return null;
        }
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(r.body()));
        if (img != null && file != null) {
            try {
                Files.createDirectories(dir);
                Files.write(file, r.body());
            } catch (Exception ignored) {
                // la cache su disco e' solo un'aggiunta
            }
        }
        return img;
    }

    // ---------------------------------------------------------------- campionamento

    /**
     * Braccio destro, faccia anteriore: base x 44-47 (slim 44-46) y 20-31, secondo strato (manica) y 36-47.
     * Manica = media delle righe alte (y 20-22), mano = media delle righe basse (y 29-31), con lo strato esterno sopra.
     * Ritorna {manica, mano} come RGB.
     */
    static int[] sample(BufferedImage img, boolean slim) {
        int w = img.getWidth(), h = img.getHeight();
        double s = w / 64.0;                       // skin HD (128x128...): tutto scalato
        int x0 = (int) Math.round(44 * s), x1 = (int) Math.round((slim ? 47 : 48) * s);
        int sleeve = avg(img, s, x0, x1, 20, 23, h);
        int hand = avg(img, s, x0, x1, 29, 32, h);
        return new int[]{sleeve < 0 ? DEF_SLEEVE : sleeve, hand < 0 ? DEF_HAND : hand};
    }

    private static int avg(BufferedImage img, double s, int x0, int x1, int ya, int yb, int h) {
        double r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = (int) Math.round(ya * s); y < (int) Math.round(yb * s) && y < h; y++) {
            for (int x = x0; x < x1 && x < img.getWidth(); x++) {
                int base = img.getRGB(x, y);
                if (((base >>> 24) & 255) < 128) {
                    continue;
                }
                double cr = (base >> 16) & 255, cg = (base >> 8) & 255, cb = base & 255;
                int oy = y + (int) Math.round(16 * s);      // secondo strato: 16 righe sotto
                if (oy < h && h >= (int) Math.round(64 * s) - 1) {
                    int ov = img.getRGB(x, oy);
                    double a = ((ov >>> 24) & 255) / 255.0;
                    if (a > 0) {
                        cr = cr * (1 - a) + ((ov >> 16) & 255) * a;
                        cg = cg * (1 - a) + ((ov >> 8) & 255) * a;
                        cb = cb * (1 - a) + (ov & 255) * a;
                    }
                }
                r += cr;
                g += cg;
                b += cb;
                n++;
            }
        }
        if (n == 0) {
            return -1;
        }
        return ((int) Math.round(r / n) << 16) | ((int) Math.round(g / n) << 8) | (int) Math.round(b / n);
    }
}
