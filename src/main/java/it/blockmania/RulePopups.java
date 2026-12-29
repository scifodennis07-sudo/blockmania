package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Popup del dettaglio regola: lista generica a griglia 7x3 (cronologia modifiche, player sanzionati) e menu "cosa modifichi".
 * La lista usa la stessa grafica di UserProfileHistory (userprofile-8) ma senza pulsante reset e con frecce NON circolari.
 * Non e' live: i dati sono quelli del momento dell'apertura.
 * Istanziabile per piu' Rules (regole player e regole staff): ogni istanza riconosce solo i propri Holder.
 */
public final class RulePopups implements Listener {

    /** Immagine della lista = userprofile-8 (cornice vuota). */
    private static final String DEF_IMAGE = "";
    private static final String DEF_IMAGE_FONT = "minecraft:userprofile";
    private static final char DEF_NAV_BASE = '\uF700';
    private static final char DEF_NAV_SHADOW = '\uF710';
    private static final String DEF_NAV_FONT = "minecraft:tiny3";
    private static final int DEF_NAV_CX = 94;
    private static final int DEF_IMG = -22;
    /** E116 (userprofile-23): ultima colonna opaca 168 -> avanzamento reale 169, dichiarato 169 - 7 = 162 (con 179 i testi finivano 17 px a sinistra). */
    private static final int DEF_ADV = 162;

    private static final int SIZE = 54;
    private static final int PER_PAGE = 21;
    private static final int SLOT_X = 1;
    private static final int SLOT_X2 = 2;
    private static final int[] INFO_SLOTS = {6, 7};
    private static final int SLOT_PREV = 38;
    private static final int SLOT_NEXT = 42;

    private static final SimpleDateFormat DATE = new SimpleDateFormat("dd/MM/yyyy HH:mm");

    /** Barra descrittiva del pannello userprofile-23 (barra allargata, BAR_WIDTH.md): set F500/F600 del font tiny3. */
    private static final char BAR_BASE = '\uf500';
    private static final char BAR_SHADOW = '\uf600';
    private static final String BAR_FONT = "minecraft:tiny3";
    private static final int BAR_CX = 95;
    private static final int BAR_MAX = 64;

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        Session session;
        /** Premuto X (la chiusura e' voluta, R-ESC). */
        boolean chosen;
        /** Istanza che ha creato l'inventario: le altre lo ignorano. */
        RulePopups owner;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Session {
        Player staff;
        String title;
        List<ItemStack> entries;
        /** UUID (anche null) per voce: se la lista non e' null ogni voce e' una testa 2D (item Heads.head2d). */
        List<UUID> faces;
        boolean refreshQueued;
        int page;
        Runnable onBack;
        java.util.function.Consumer<GuiTitle> background;
        Holder holder;
    }

    private final BlockMania plugin;
    private final Rules rules;
    private final UserProfilePowers ui;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Set<UUID> switching = new HashSet<>();
    /** Dettaglio che disegna lo sfondo dei popup (null = plugin.getRuleDetailGui()). */
    private RuleDetailGui detail;

    public RulePopups(BlockMania plugin, Rules rules, UserProfilePowers ui) {
        this.plugin = plugin;
        this.rules = rules;
        this.ui = ui;
    }

    /** Collega il dettaglio di questa istanza (serve per la seconda istanza, quella delle regole staff). */
    public void setDetail(RuleDetailGui detail) {
        this.detail = detail;
    }

    private RuleDetailGui detail() {
        return detail != null ? detail : plugin.getRuleDetailGui();
    }

    /** Le regole di questa istanza. */
    public Rules rules() {
        return rules;
    }

    private boolean mine(InventoryHolder holder) {
        return (holder instanceof Holder h && h.owner == this) || (holder instanceof PickHolder ph && ph.owner == this);
    }

    /** True se il giocatore ha aperto una lista di questa istanza. */
    public boolean owns(Player p) {
        return p != null && mine(p.getOpenInventory().getTopInventory().getHolder());
    }

    // ------------------------------------------------------------------
    //  Liste
    // ------------------------------------------------------------------

    /** Lista a griglia 7x3 con il titolo nella barra; X torna (onBack) o chiude. */
    public void openList(Player staff, String title, List<ItemStack> entries, Runnable onBack) {
        openList(staff, title, entries, null, onBack, 0, null);
    }

    /** Come sopra, ma ogni voce e' una testa 2D (item) del player faces.get(i); null = testa generica senza skin. */
    public void openList(Player staff, String title, List<ItemStack> entries, List<UUID> faces, Runnable onBack) {
        openList(staff, title, entries, faces, onBack, 0, null);
    }

    /** Come sopra, con sfondo personalizzato (gia' scurito) al posto del profilo. */
    public void openList(Player staff, String title, List<ItemStack> entries, List<UUID> faces, Runnable onBack,
                         java.util.function.Consumer<GuiTitle> background) {
        openList(staff, title, entries, faces, onBack, 0, background);
    }

    private void openList(Player staff, String title, List<ItemStack> entries, List<UUID> faces, Runnable onBack, int page,
                          java.util.function.Consumer<GuiTitle> background) {
        Session s = new Session();
        s.background = background;
        s.staff = staff;
        s.title = title == null ? "" : title;
        s.entries = entries == null ? new ArrayList<>() : entries;
        s.faces = faces;
        s.onBack = onBack;
        int pages = pageCount(s.entries.size());
        s.page = Math.max(0, Math.min(page, pages - 1));
        Holder h = new Holder();
        h.owner = this;
        h.session = s;
        s.holder = h;
        h.inventory = Bukkit.createInventory(h, SIZE, titleOf(s, pages));
        fill(s);
        UUID id = staff.getUniqueId();
        switching.add(id);
        try {
            staff.openInventory(h.inventory);
        } finally {
            switching.remove(id);
        }
        sessions.put(id, s);
        requestFaces(s);
    }

    private UUID faceId(Session s, int idx) {
        return s.faces == null || idx < 0 || idx >= s.faces.size() ? null : s.faces.get(idx);
    }

    /** Skin delle teste della pagina non ancora note: a ogni profilo pronto aggiorna gli item (coalescendo). */
    private void requestFaces(Session s) {
        if (s.faces == null) {
            return;
        }
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = s.page * PER_PAGE + i;
            if (idx >= s.entries.size()) {
                break;
            }
            UUID f = faceId(s, idx);
            if (f != null) {
                Heads.whenReady(f, () -> {
                    queueRefresh(s);
                });
            }
        }
    }

    private void queueRefresh(Session s) {
        if (s.refreshQueued) {
            return;
        }
        s.refreshQueued = true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            s.refreshQueued = false;
            Player p = s.staff;
            if (p == null || !p.isOnline() || sessions.get(p.getUniqueId()) != s
                    || p.getOpenInventory().getTopInventory().getHolder() != s.holder) {
                return;
            }
            // le teste sono item: si aggiornano al volo, senza riaprire l'inventario
            fill(s);
        }, 5L);
    }

    /** Cronologia modifiche della regola, dalla piu' recente. */
    public void historyList(Player staff, Rules.Rule r, Runnable onBack) {
        historyList(staff, r, 0, onBack);
    }

    /** Come sopra; scroll = bolle della chat del dettaglio da cui si apre (lo sfondo e' quel dettaglio, scurito). */
    public void historyList(Player staff, Rules.Rule r, int scroll, Runnable onBack) {
        List<ItemStack> list = new ArrayList<>();
        List<UUID> faces = new ArrayList<>();
        List<Rules.Change> hist = rules.history(r.code());
        if (hist != null) {
            for (Rules.Change c : hist) {
                String field = c.field() == null ? "modifica" : c.field();
                boolean created = field.equals("creata");
                List<String> lore = new ArrayList<>();
                if (!created) {
                    addLabeled(lore, "prima", clean(c.oldValue()));
                    addLabeled(lore, "dopo", clean(c.newValue()));
                }
                lore.add((created ? "&7creata da: &f" : "&7da: &f") + name(c.byName()));
                lore.add("&7il: &f" + date(c.time()));
                list.add(pane("&f" + field, lore, true));
                faces.add(resolve(c.by(), c.byName()));
            }
        }
        openList(staff, "cronologia " + r.code(), list, faces, onBack,
                g -> detail().drawDimmedBackground(g, r, scroll));
    }

    /** Player sanzionati con questa regola, dal piu' recente. */
    public void hitsList(Player staff, Rules.Rule r, Runnable onBack) {
        hitsList(staff, r, 0, onBack);
    }

    /** Come sopra; scroll = bolle della chat del dettaglio da cui si apre (lo sfondo e' quel dettaglio, scurito). */
    public void hitsList(Player staff, Rules.Rule r, int scroll, Runnable onBack) {
        List<ItemStack> list = new ArrayList<>();
        List<UUID> faces = new ArrayList<>();
        List<Rules.Hit> hits = rules.hits(r.code());
        if (hits != null) {
            for (Rules.Hit h : hits) {
                List<String> lore = new ArrayList<>();
                lore.add("&7sanzione: &f" + (h.kind() == null ? "-" : rules.label(h.kind())));
                lore.add("&7da: &f" + name(h.byName()));
                lore.add("&7il: &f" + date(h.time()));
                lore.add("&7durata: &f" + durationLabel(h.durationMs()));
                list.add(pane("&f" + name(h.targetName()), lore));
                faces.add(resolve(h.target(), h.targetName()));
            }
        }
        openList(staff, "sanzionati " + r.code(), list, faces, onBack,
                g -> detail().drawDimmedBackground(g, r, scroll));
    }

    /** UUID noto, altrimenti dal nome solo se in cache (nessun lookup di rete sul main thread); null se sconosciuto. */
    private static UUID resolve(UUID uuid, String playerName) {
        if (uuid != null) {
            return uuid;
        }
        if (playerName == null || playerName.isBlank()) {
            return null;
        }
        org.bukkit.OfflinePlayer off = Bukkit.getOfflinePlayerIfCached(playerName);
        return off == null ? null : off.getUniqueId();
    }

    private static String durationLabel(long ms) {
        if (ms == Rules.PERMANENT) {
            return "permanente";
        }
        if (ms == Rules.BLACKLIST) {
            return "blacklist";
        }
        if (ms <= 0) {
            return "-";
        }
        return SanctionManager.fmt(ms).trim();
    }

    private static String name(String n) {
        return n == null || n.isBlank() ? "sconosciuto" : n.replace('&', ' ');
    }

    private static String clean(String v) {
        return v == null || v.isBlank() ? "-" : v.replace('&', ' ');
    }

    private static String date(long ms) {
        synchronized (DATE) {
            return DATE.format(new Date(ms));
        }
    }

    // ------------------------------------------------------------------
    //  Menu modifica
    // ------------------------------------------------------------------

    /** Popup "cosa modifichi": codice, titolo, descrizione, sanzione. Dopo ogni modifica onDone; annulla = onBack. */
    public void editMenu(Player staff, Rules.Rule r, Runnable onBack, Runnable onDone) {
        editMenu(staff, r, 0, onBack, onDone);
    }

    /** Come sopra; scroll = bolle della chat del dettaglio da cui si apre (sfondo di tutti i popup della modifica). */
    public void editMenu(Player staff, Rules.Rule r, int scroll, Runnable onBack, Runnable onDone) {
        final String code = r.code();
        List<Choice> opts = new ArrayList<>();
        opts.add(new Choice("code", "codice", "Cambia il numero (es. 1.2)",
                "Cambia il codice della regola (per esempio 1.2). Se il codice esiste gia' scegli se eliminare la vecchia regola o far scalare le altre.", ICO_CODE));
        opts.add(new Choice("title", "titolo", "Cambia il nome breve",
                "Cambia il titolo breve: si legge in cima alla regola e nella lista.", ICO_TITLE));
        opts.add(new Choice("text", "descrizione", "Riscrivi il testo",
                "Riscrive la descrizione completa: e' il testo che i player leggono nella regola.", ICO_TEXT));
        opts.add(new Choice("type", "sanzione", "Cambia tipo e tempo",
                rules.isStaff() ? "Cambia cosa succede a chi non la rispetta (depex, warn o sospensione) e per quanto tempo."
                        : "Cambia cosa succede a chi non la rispetta (ban, warn, mute o solo regolamento) e per quanto tempo.", ICO_SANCTION));
        choose(staff, "Cosa vuoi modificare?", opts, false, g -> detail().drawDimmedBackground(g, rules.get(code) != null ? rules.get(code) : r, scroll), cmd -> {
            Rules.Rule cur = rules.get(code);
            if (cur == null) {
                GuiMsg.send(plugin, staff, "&cLa regola non esiste più: forse l'ha eliminata un altro admin.");
                if (onDone != null) {
                    onDone.run();
                }
                return;
            }
            switch (cmd) {
                case "code" -> askCode(staff, cur, scroll, onBack, onDone);
                case "title" -> askField(staff, cur, scroll, "titolo della regola", "TITOLO", cur.title(), onBack, onDone,
                        (v) -> rules.editTitle(code, v, staff));
                case "text" -> askField(staff, cur, scroll, "descrizione della regola", "DESCRIZIONE", cur.text(), onBack, onDone,
                        (v) -> rules.editText(code, v, staff));
                case "type" -> askType(staff, cur, scroll, onBack, onDone);
                default -> onBack.run();
            }
        }, onBack);
    }

    private interface Edit {
        String apply(String value);
    }

    private void askField(Player staff, Rules.Rule r, int scroll, String title, String bar, String initial,
                          Runnable onBack, Runnable onDone, Edit edit) {
        ui.askText(staff, title, bar, initial, in -> {
            String v = in == null ? "" : in.trim();
            if (v.isEmpty()) {
                GuiMsg.send(plugin, staff, "&cNon ho salvato: scrivi qualcosa, il campo non può restare vuoto.");
                Bukkit.getScheduler().runTask(plugin, () -> askField(staff, r, scroll, title, bar, initial, onBack, onDone, edit));
                return;
            }
            Rules.Rule bgRule = rules.get(r.code()) != null ? rules.get(r.code()) : r;
            Runnable backToMenu = () -> Bukkit.getScheduler().runTask(plugin, () -> editMenu(staff, bgRule, scroll, onBack, onDone));
            ui.confirmOver(staff, "Salvare: " + (v.length() > 40 ? v.substring(0, 40) + "..." : v) + "?",
                    g -> detail().drawDimmedBackground(g, bgRule, scroll), () -> {
                String err = edit.apply(v);
                if (err != null) {
                    GuiMsg.send(plugin, staff, "&c" + err);
                } else {
                    GuiMsg.send(plugin, staff, "&aRegola modificata e salvata.");
                }
                if (onDone != null) {
                    onDone.run();
                }
            }, backToMenu);
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> editMenu(staff, rules.get(r.code()) != null ? rules.get(r.code()) : r, scroll, onBack, onDone)));
    }

    /** Cambio codice: se il nuovo codice esiste gia' popup SOSTITUISCI / INSERISCI E FAI SCALARE / ANNULLA. */
    private void askCode(Player staff, Rules.Rule r, int scroll, Runnable onBack, Runnable onDone) {
        final String code = r.code();
        Runnable backToMenu = () -> Bukkit.getScheduler().runTask(plugin, () -> editMenu(staff,
                rules.get(code) != null ? rules.get(code) : r, scroll, onBack, onDone));
        ui.askText(staff, "codice della regola", "CODICE", code, in -> {
            String v = in == null ? "" : in.trim();
            if (!Rules.validCode(v)) {
                GuiMsg.send(plugin, staff, "&cIl codice non è valido: scrivilo come numero.numero, per esempio 1.2.");
                Bukkit.getScheduler().runTask(plugin, () -> askCode(staff, r, scroll, onBack, onDone));
                return;
            }
            if (v.equals(code)) {
                GuiMsg.send(plugin, staff, "&cNon posso usare questo codice: è già della regola " + v + ".");
                backToMenu.run();
                return;
            }
            Rules.Rule bgRule = rules.get(code) != null ? rules.get(code) : r;
            Rules.Rule other = rules.get(v);
            Consumer<Boolean> apply = replace -> {
                String err = rules.editCodeForce(code, v, replace, staff);
                if (err != null) {
                    GuiMsg.send(plugin, staff, "&c" + err);
                } else {
                    GuiMsg.send(plugin, staff, "&aCodice della regola cambiato in " + v + ".");
                }
                if (onDone != null) {
                    onDone.run();
                }
            };
            if (other == null) {
                ui.confirmOver(staff, "Salvare: " + v + "?", g -> detail().drawDimmedBackground(g, bgRule, scroll),
                        () -> apply.accept(false), backToMenu);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> chooseCollision(staff, v, g -> detail().drawDimmedBackground(g, bgRule, scroll), cmd -> {
                switch (cmd) {
                    case "sostituisci" -> {
                        String what = v + (other.title() == null ? "" : " " + other.title());
                        ui.confirmOver(staff, "Eliminare la regola " + what + " e usare il suo codice?",
                                g -> detail().drawDimmedBackground(g, bgRule, scroll),
                                () -> apply.accept(true), backToMenu);
                    }
                    case "inserisci" -> apply.accept(false);
                    default -> backToMenu.run();
                }
            }, backToMenu));
        }, backToMenu);
    }

    private void askType(Player staff, Rules.Rule r, int scroll, Runnable onBack, Runnable onDone) {
        final String code = r.code();
        // stessi tasti per player e staff: per lo staff ban = depex, mute = sospensione
        chooseType(staff, g -> detail().drawDimmedBackground(g, rules.get(code) != null ? rules.get(code) : r, scroll), cmd -> {
            Rules.Type t = rules.typeOf(cmd);
            if (t == null) {
                onBack.run();
                return;
            }
            if (rules.needsTime(t)) {
                askMinutes(staff, code, t, scroll, onBack, onDone);
            } else {
                applyType(staff, code, t, rules.time(t, ""), onDone);
            }
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> editMenu(staff, rules.get(code) != null ? rules.get(code) : r, scroll, onBack, onDone)));
    }

    private void askMinutes(Player staff, String code, Rules.Type t, int scroll, Runnable onBack, Runnable onDone) {
        String hint = rules.timeHint(t);
        ui.askText(staff, "scrivi il tempo: 10s 10m 10h 10d, anche somme come 10h+23m+16s; " + hint, "TEMPO", "", in -> {
            String err = rules.timeError(t, in);
            if (err != null) {
                GuiMsg.send(plugin, staff, "&c" + err);
                Bukkit.getScheduler().runTask(plugin, () -> askMinutes(staff, code, t, scroll, onBack, onDone));
                return;
            }
            applyType(staff, code, t, rules.time(t, in), onDone);
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> {
            Rules.Rule cur = rules.get(code);
            if (cur == null) {
                onBack.run();
            } else {
                askType(staff, cur, scroll, onBack, onDone);
            }
        }));
    }

    private void applyType(Player staff, String code, Rules.Type t, long durationMs, Runnable onDone) {
        String err = rules.editType(code, t, durationMs, staff);
        if (err != null) {
            GuiMsg.send(plugin, staff, "&c" + err);
        } else {
            GuiMsg.send(plugin, staff, "&aSanzione della regola modificata e salvata.");
        }
        if (onDone != null) {
            onDone.run();
        }
    }

    // ------------------------------------------------------------------
    //  Popup di scelta (pannelli di Sara, docs/ONDATA3_sara.md: font minecraft:rules_pop, nessun item vanilla)
    // ------------------------------------------------------------------

    /**
     * Una voce di scelta. title = nome della cella (corto, MAIUSCOLO nel disegno), desc = descrizione breve in grafica
     * (1 riga da 138 px nei pannelli a celle piccole, fino a 3 righe nel pannello l2; niente accenti), lore = spiegazione
     * completa nel tooltip, icon = glifo (U+E000..U+E00B) del font rules_pic_*.
     */
    public record Choice(String id, String title, String desc, String lore, char icon) {
    }

    // glifi dei pannelli (font rules_pop): s2, s3, s4, l2
    private static final String POP_FONT = "minecraft:rules_pop4";   // ONDATA 4: pannelli piu' stretti (x8..181), adv reale 183
    private static final String[] POP_GLYPH = {"\ue000", "\ue001", "\ue002", "\ue003"};
    private static final int POP_ADV = 183;
    private static final int POP_BACK = -7;
    /** Icone (popup_icone.png): avanzamento reale per glifo U+E000..U+E00B. */
    private static final int[] ICON_ADV = {17, 16, 16, 17, 16, 16, 16, 16, 16, 17, 17, 17};
    private static final char ICO_CODE = '\ue000';
    private static final char ICO_TITLE = '\ue001';
    private static final char ICO_TEXT = '\ue002';
    private static final char ICO_SANCTION = '\ue003';
    private static final char ICO_BAN = '\ue004';
    private static final char ICO_WARN = '\ue005';
    private static final char ICO_MUTE = '\ue006';
    private static final char ICO_RULEBOOK = '\ue007';
    private static final char ICO_REPLACE = '\ue008';
    private static final char ICO_INSERT = '\ue009';
    private static final char ICO_DEPEX = '\ue00a';
    private static final char ICO_SUSPEND = '\ue00b';
    private static final int ICON_X = 15;
    /** Font delle icone per cella: pannelli s = rules_pic_r1..r4, pannello l2 = rules_pic_l1, rules_pic_l2. */
    private static final String[] ICON_FONT_S = {"minecraft:rules_pic_r1", "minecraft:rules_pic_r2", "minecraft:rules_pic_r3", "minecraft:rules_pic_r4"};
    private static final String[] ICON_FONT_L = {"minecraft:rules_pic_l1", "minecraft:rules_pic_l2"};
    /** Font dei testi (tiny_y<N>, lettere alte 5 px da N+1 a N+5): frase in alto, titoli, descrizioni, ANNULLA. */
    private static final String TINY = "minecraft:tiny_y";
    private static final int TOP_FONT = 35;
    private static final int[] TITLE_FONT_S = {52, 70, 88, 106};
    private static final int[] DESC_FONT_S = {59, 77, 95, 113};
    private static final int[] TITLE_FONT_L = {53, 89};
    private static final int[][] DESC_FONT_L = {{61, 68, 75}, {97, 104, 111}};
    /** ANNULLA per pannello s2, s3, s4, l2. */
    private static final int[] CANCEL_FONT = {91, 109, 127, 127};
    private static final int TEXT_X = 35;
    private static final int TEXT_MAX = 138;
    private static final int TOP_CX = 94;
    private static final int TOP_MAX = 150;
    private static final int CANCEL_CX = 94;
    private static final char TINY_BASE = '\uf500';
    private static final char TINY_SHADOW = '\uf600';
    private static final String TEXT_SHADOW = "&#444444";
    private static final String CANCEL_SHADOW = "&#9f273b";
    private static final String TOP_COLOR = "&#535353";
    /** Punteggiatura del font tiny (come UserProfilePowers, TINY_PUNCT.md): base + codice ASCII, avanzamento in PUNCT_ADV. */
    private static final String PUNCT = "!?,.:'-/%()#+";
    private static final int[] PUNCT_ADV = {2, 5, 3, 2, 2, 2, 4, 4, 6, 3, 3, 6, 4};

    /** Holder dei popup di scelta: un'azione per slot (ogni cella = tutti i suoi 9 slot per riga). */
    private static final class PickHolder implements InventoryHolder {
        Inventory inventory;
        RulePopups owner;
        final Map<Integer, Runnable> actions = new HashMap<>();
        boolean chosen;
        boolean fired;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /**
     * Scelta tra 2-4 voci: pannello a celle con icona, titolo e descrizione + cella rossa ANNULLA (U+E000 / U+E001 / U+E002).
     * Con longDesc (solo 2 voci) il pannello l2 a celle alte con descrizione fino a 3 righe (U+E003). Sfondo scurito della GUI
     * di sotto (titolo invariato), ESC non chiude, doppio click = una sola scelta, click sound. onPick riceve l'id scelto al
     * tick dopo il click, onCancel il click su ANNULLA. text = frase in alto.
     */
    private void choose(Player staff, String text, List<Choice> opts, boolean longDesc, Consumer<GuiTitle> background,
                        Consumer<String> onPick, Runnable onCancel) {
        if (opts == null || opts.size() < 2 || opts.size() > 4 || (longDesc && opts.size() != 2)) {
            if (onCancel != null) {
                onCancel.run();
            }
            return;
        }
        final int n = opts.size();
        final int panel = longDesc ? 3 : n - 2;
        PickHolder h = new PickHolder();
        h.owner = this;
        GuiTitle g = new GuiTitle(plugin);
        if (background != null) {
            UserProfilePowers.drawDimmed(plugin, g, background);
        }
        g.at(-15, "&f" + POP_GLYPH[panel], POP_FONT, POP_ADV);
        g.atComponent(g.cursor(), net.kyori.adventure.text.Component.empty(), POP_BACK);   // cursore 7 px indietro, come UserProfilePowers.choose
        for (int i = 0; i < n; i++) {
            Choice c = opts.get(i);
            String iconFont = longDesc ? ICON_FONT_L[i] : ICON_FONT_S[i];
            int adv = ICON_ADV[Math.max(0, Math.min(ICON_ADV.length - 1, c.icon() - '\ue000'))];
            g.at(ICON_X + DEF_IMG, "&f" + c.icon(), iconFont, adv);
            String title = fitWords(pt(c.title()), TEXT_MAX);
            if (longDesc) {
                leftText(g, title, TINY + TITLE_FONT_L[i], TEXT_SHADOW);
                List<String> lines = wrapWords(pt(c.desc()), TEXT_MAX, 3);
                for (int k = 0; k < lines.size(); k++) {
                    leftText(g, lines.get(k), TINY + DESC_FONT_L[i][k], TEXT_SHADOW);
                }
            } else {
                leftText(g, title, TINY + TITLE_FONT_S[i], TEXT_SHADOW);
                leftText(g, fitWords(pt(c.desc()), TEXT_MAX), TINY + DESC_FONT_S[i], TEXT_SHADOW);
            }
        }
        centerText(g, fitWords(pt(text), TOP_MAX), TOP_CX, TINY + TOP_FONT, TOP_COLOR, null);
        centerText(g, "ANNULLA", CANCEL_CX, TINY + CANCEL_FONT[panel], "&f", CANCEL_SHADOW);
        h.inventory = Bukkit.createInventory(h, SIZE, g.build());

        Runnable doNo = () -> {
            if (h.fired) {
                return;
            }
            h.fired = true;
            h.chosen = true;
            pickLater(staff, h, onCancel);
        };
        int rows = longDesc ? 2 : 1;   // slot di riga per cella
        for (int i = 0; i < n; i++) {
            Choice c = opts.get(i);
            List<String> lore = new ArrayList<>();
            if (c.lore() != null && !c.lore().isBlank()) {
                lore.add("&7" + c.lore());
                lore.add("");
            }
            lore.add("&eclicca per scegliere");
            Runnable pick = () -> {
                if (h.fired) {
                    return;
                }
                h.fired = true;
                h.chosen = true;
                pickLater(staff, h, () -> onPick.accept(c.id()));
            };
            int first = 9 + i * 9 * rows;
            for (int s = first; s < first + 9 * rows; s++) {
                h.inventory.setItem(s, pane("&f" + c.title().toLowerCase(Locale.ROOT), lore));
                h.actions.put(s, pick);
            }
        }
        int cancelFirst = 9 + n * 9 * rows;
        for (int s = cancelFirst; s < cancelFirst + 9; s++) {
            h.inventory.setItem(s, pane("&cannulla", List.of("&eclicca per annullare")));
            h.actions.put(s, doNo);
        }
        UUID id = staff.getUniqueId();
        switching.add(id);
        try {
            staff.openInventory(h.inventory);
        } finally {
            switching.remove(id);
        }
    }

    /** Azione al tick dopo il click; se alla fine il popup e' ancora aperto (callback che non apre niente) lo chiude. */
    private void pickLater(Player staff, PickHolder h, Runnable r) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (r != null) {
                    r.run();
                }
            } finally {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (staff.isOnline() && staff.getOpenInventory().getTopInventory() == h.inventory) {
                        staff.closeInventory();
                    }
                }, 3L);
            }
        });
    }

    // ---- testi piccoli (font tiny_y*, stessa ricetta di UserProfilePowers.centered, ma con font e colori per riga) ----

    private static int tinyAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            int pi = PUNCT.indexOf(ch);
            total += pi >= 0 ? PUNCT_ADV[pi] : ch == ' ' ? 4 : (ch == 'i' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static String tinyLetters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || PUNCT.indexOf(ch) >= 0) ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    /** Testo del popup: maiuscolo, solo lettere/cifre/punteggiatura del font tiny (il resto diventa spazio), spazi singoli. */
    private static String pt(String raw) {
        StringBuilder sb = new StringBuilder();
        for (char ch : (raw == null ? "" : raw).toUpperCase(Locale.ROOT).toCharArray()) {
            sb.append(ch < 128 && (Character.isLetterOrDigit(ch) || PUNCT.indexOf(ch) >= 0) ? ch : ' ');
        }
        return sb.toString().replaceAll(" +", " ").trim();
    }

    /** Toglie parole intere dalla fine finche' il testo sta in max px (mai a meta' parola); vuoto se nemmeno la prima parola sta. */
    private static String fitWords(String text, int max) {
        String t = text;
        while (!t.isEmpty() && tinyAdvance(t) - 1 > max) {
            int sp = t.lastIndexOf(' ');
            t = sp < 0 ? "" : t.substring(0, sp).trim();
        }
        return t;
    }

    /** A capo per parole intere: righe da max px, al massimo maxLines (il resto cade). */
    private static List<String> wrapWords(String text, int max, int maxLines) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            String tryLine = cur.length() == 0 ? w : cur + " " + w;
            if (cur.length() > 0 && tinyAdvance(tryLine) - 1 > max) {
                out.add(cur.toString());
                cur = new StringBuilder(w);
            } else {
                cur = new StringBuilder(tryLine);
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out.size() > maxLines ? new ArrayList<>(out.subList(0, maxLines)) : out;
    }

    /** Riga a sinistra da x TEXT_X: bianco con ombra (+1, +1) del colore dato, parola per parola. */
    private void leftText(GuiTitle g, String text, String font, String shadow) {
        drawWords(g, text, TEXT_X, font, "&f", shadow);
    }

    /** Riga centrata su cx (pixel immagine); shadow null = niente ombra. */
    private void centerText(GuiTitle g, String text, int cx, String font, String color, String shadow) {
        if (text.isEmpty()) {
            return;
        }
        drawWords(g, text, cx - Math.max(0, tinyAdvance(text) - 1) / 2, font, color, shadow);
    }

    private void drawWords(GuiTitle g, String text, int start, String font, String color, String shadow) {
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = tinyAdvance(w);
            if (shadow != null) {
                g.at(start + off + 1 + DEF_IMG, shadow + tinyLetters(w, TINY_SHADOW), font, wa);
            }
            g.at(start + off + DEF_IMG, color + tinyLetters(w, TINY_BASE), font, wa);
            off += wa + 4;
        }
    }

    /**
     * Tipo di sanzione di una regola (anche per la creazione in RulesGui): ban, warn, mute, regolamento (pannello a 4 celle).
     * Per lo staff 3 celle (depex, warn, sospensione) con gli stessi id ban, warn, mute. onPick riceve ban/warn/mute/regolamento
     * (rules.typeOf li capisce in entrambe le istanze).
     */
    public void chooseType(Player staff, Consumer<GuiTitle> background, Consumer<String> onPick, Runnable onCancel) {
        List<Choice> opts = new ArrayList<>();
        if (rules.isStaff()) {
            opts.add(new Choice("ban", "depex", "Toglie il grado staff",
                    "Chi infrange la regola perde il grado staff (depex).", ICO_DEPEX));
            opts.add(new Choice("warn", "warn", "Avviso staff",
                    "Chi infrange la regola riceve un warn staff.", ICO_WARN));
            opts.add(new Choice("mute", "sospensione", "Sospende per un tempo",
                    "Chi infrange la regola viene sospeso dal ruolo per il tempo che scegli dopo.", ICO_SUSPEND));
        } else {
            opts.add(new Choice("ban", "ban", "Blocca l'accesso a tempo",
                    "Chi infrange la regola viene bannato. Dopo scegli la durata (anche permanente o blacklist).", ICO_BAN));
            opts.add(new Choice("warn", "warn", "Avviso: niente blocco",
                    "Chi infrange la regola riceve un warn. Non serve nessuna durata.", ICO_WARN));
            opts.add(new Choice("mute", "mute", "Zittisce in chat a tempo",
                    "Chi infrange la regola non puo scrivere in chat. Dopo scegli la durata (anche permanente).", ICO_MUTE));
            opts.add(new Choice("regolamento", "regolamento", "Solo regola, niente pena",
                    "Nessuna sanzione automatica: la regola resta nel regolamento e basta.", ICO_RULEBOOK));
        }
        choose(staff, "Che sanzione ha la regola?", opts, false, background, onPick, onCancel);
    }

    /**
     * Codice gia' usato (anche per la creazione in RulesGui), pannello l2 con descrizioni a 3 righe. onPick riceve "sostituisci"
     * (elimina la regola che ha il codice e usa il suo posto; poi c'e' una conferma) oppure "inserisci" (la nuova prende il
     * codice e le altre scalano). code = il codice scelto, scritto nella frase in alto.
     */
    public void chooseCollision(Player staff, String code, Consumer<GuiTitle> background, Consumer<String> onPick, Runnable onCancel) {
        List<Choice> opts = List.of(
                new Choice("sostituisci", "sostituisci", "Elimina la regola che ha gia questo codice e mette la nuova.",
                        "Elimina la regola che ha gia questo codice e mette questa al suo posto. Prima chiedo conferma.", ICO_REPLACE),
                new Choice("inserisci", "inserisci e scala", "Mette la nuova a questo codice e sposta di uno le altre.",
                        "Mette questa regola con il codice scelto e fa scalare di un posto le regole che seguono.", ICO_INSERT));
        choose(staff, "Il codice " + (code == null ? "" : code) + " esiste gia'", opts, true, background, onPick, onCancel);
    }

    // ------------------------------------------------------------------
    //  Disegno lista
    // ------------------------------------------------------------------

    private static int pageCount(int n) {
        return Math.max(1, (n + PER_PAGE - 1) / PER_PAGE);
    }

    private static int gridSlot(int i) {
        return 10 + (i / 7) * 9 + (i % 7);
    }

    private net.kyori.adventure.text.Component titleOf(Session s, int pages) {
        GuiTitle g = new GuiTitle(plugin);
        if (s.background != null) {
            UserProfilePowers.drawDimmed(plugin, g, s.background);
        }
        // base lista solo-pannello userprofile-23 (U+E116, font userprofile2): lo sfondo custom resta visibile
        g.at(-15, "&f", "minecraft:userprofile2", DEF_ADV);
        barText(g, barWord(s.title));   // la barra descrittiva ha sempre un testo (R-BAR)
        navText(g, s.page + 1, pages);
        if (s.background == null) {
            UserProfilePowers.topTitle(plugin, g, s.title);
        }
        // popup: nella barra in alto resta il titolo della GUI di sotto, scurito dentro s.background
        return g.build();
    }

    /** Testo della barra: la prima parola del titolo ("cronologia 1.2" -> "cronologia", "sanzionati 1.2" -> "sanzionati"). */
    private static String barWord(String title) {
        String t = title == null ? "" : title.trim();
        int sp = t.indexOf(' ');
        return sp > 0 ? t.substring(0, sp) : t.isEmpty() ? "lista" : t;
    }

    /** Testo piccolo centrato nella barra del pannello (come ProfileLists.barText): parole intere, mai fuori dalla barra. */
    private void barText(GuiTitle g, String raw) {
        StringBuilder safe = new StringBuilder();
        for (char ch : (raw == null ? "" : raw).toCharArray()) {
            safe.append(ch < 128 && Character.isLetterOrDigit(ch) ? ch : ' ');
        }
        String text = safe.toString().replaceAll(" +", " ").trim();
        while (barAdvance(text) > BAR_MAX && text.contains(" ")) {
            text = text.substring(0, text.lastIndexOf(' ')).trim();
        }
        if (text.isEmpty() || barAdvance(text) > BAR_MAX) {
            return;
        }
        int st = BAR_CX - Math.max(0, barAdvance(text) - 1) / 2;
        int off = 0;
        for (String w : text.split(" ")) {
            if (w.isEmpty()) {
                continue;
            }
            int wa = barAdvance(w);
            g.at(st + off + 1 + DEF_IMG, GuiTitle.shadowCode(plugin) + barLetters(w, BAR_SHADOW), BAR_FONT, wa);
            g.at(st + off + DEF_IMG, "&f" + barLetters(w, BAR_BASE), BAR_FONT, wa);
            off += wa + 4;
        }
    }

    private static int barAdvance(String text) {
        int total = 0;
        for (char ch : text.toCharArray()) {
            total += ch == ' ' ? 4 : (ch == 'i' || ch == 'I' || ch == '1') ? 4 : 6;
        }
        return total;
    }

    private static String barLetters(String text, char base) {
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 128 && Character.isLetterOrDigit(ch) ? (char) (base + ch) : ' ');
        }
        return sb.toString();
    }

    private void navText(GuiTitle g, int page, int pages) {
        String plain = page + "/" + pages;
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (DEF_NAV_BASE + o));
            sh.append((char) (DEF_NAV_SHADOW + o));
        }
        int adv = plain.length() * 6;
        int start = DEF_NAV_CX - (adv - 1) / 2;
        g.at(start + 1 + DEF_IMG, GuiTitle.shadowCode(plugin) + sh, DEF_NAV_FONT, adv);
        g.at(start + DEF_IMG, "&f" + n, DEF_NAV_FONT, adv);
    }

    private void fill(Session s) {
        Inventory inv = s.holder.inventory;
        String back = s.onBack != null ? "&cindietro" : "&cchiudi";
        inv.setItem(SLOT_X, pane(back, List.of()));
        inv.setItem(SLOT_X2, pane(back, List.of()));
        inv.setItem(SLOT_PREV, pane("&7pagina precedente", List.of()));
        inv.setItem(SLOT_NEXT, pane("&7pagina successiva", List.of()));
        int pgs = pageCount(s.entries.size());
        for (int b : INFO_SLOTS) {
            // dati nella lore, niente messaggi in chat (R-CHAT)
            inv.setItem(b, pane("&einformazioni", List.of("&7voci: &f" + s.entries.size(), "&7pagina: &f" + (s.page + 1) + "/" + pgs)));
        }
        if (s.entries.isEmpty()) {
            inv.setItem(gridSlot(10), pane("&7nessuna voce", List.of()));
            return;
        }
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = s.page * PER_PAGE + i;
            if (idx >= s.entries.size()) {
                break;
            }
            ItemStack e = s.entries.get(idx);
            inv.setItem(gridSlot(i), s.faces == null ? e : Heads.head2dLike(faceId(s, idx), false, e));
        }
    }

    private ItemStack pane(String name, List<String> lore) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        return pane(name, lore, false);
    }

    /** prewrapped = lore gia' spezzata a pixel (Rules.wrapLore): LoreWrap (limite a caratteri) non deve rispezzarla. */
    private ItemStack pane(String name, List<String> lore, boolean prewrapped) {
        lore = ButtonTexts.complete(name, lore);   // descrizione del pulsante (testi centrali in ButtonTexts)
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(name));
        if (lore != null && !lore.isEmpty()) {
            List<net.kyori.adventure.text.Component> l = new ArrayList<>();
            for (String line : lore) {
                l.add(plugin.text(line));
            }
            meta.lore(l);
        }
        if (!prewrapped) {
            LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        }
        stack.setItemMeta(meta);
        return stack;
    }

    /**
     * Aggiunge a lore "etichetta: valore" spezzato a pixel (FontMetrics): etichetta grigia, valore bianco, le righe
     * successive bianche. Si autosistema per qualsiasi valore, anche lunghissimo (testo di una regola).
     */
    private static void addLabeled(List<String> lore, String label, String value) {
        String prefix = label + ": ";
        List<String> lines = Rules.wrapLore(prefix + value);
        for (int i = 0; i < lines.size(); i++) {
            String ln = lines.get(i);
            if (i == 0 && ln.startsWith(prefix)) {
                lore.add("&7" + label + ": &f" + ln.substring(prefix.length()));
            } else {
                lore.add("&f" + ln);
            }
        }
    }

    // ------------------------------------------------------------------
    //  Eventi
    // ------------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof PickHolder ph && ph.owner == this) {
            onPickClick(event, p, ph);
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h) || h.owner != this) {
            return;
        }
        event.setCancelled(true);
        Session s = h.session;
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == SLOT_X || slot == SLOT_X2) {
            plugin.guiClick(p);
            h.chosen = true;
            sessions.remove(p.getUniqueId());
            Runnable back = s.onBack;
            if (back != null) {
                Bukkit.getScheduler().runTask(plugin, () -> back.run());
            } else {
                p.closeInventory();
            }
            return;
        }
        if (slot == SLOT_PREV || slot == SLOT_NEXT) {
            plugin.guiClick(p);
            int pages = pageCount(s.entries.size());
            int np = Math.max(0, Math.min(s.page + (slot == SLOT_NEXT ? 1 : -1), pages - 1));
            if (np != s.page) {
                // il numero pagina e' nel titolo: serve un inventario nuovo
                Bukkit.getScheduler().runTask(plugin, () -> openList(p, s.title, s.entries, s.faces, s.onBack, np, s.background));
            }
        }
    }

    /** Click su un popup di scelta: solo sinistro/destro sulle celle; l'azione parte una volta sola (doppio click ignorato). */
    private void onPickClick(InventoryClickEvent event, Player p, PickHolder h) {
        event.setCancelled(true);
        if (event.getClickedInventory() != h.inventory) {
            return;
        }
        org.bukkit.event.inventory.ClickType ct = event.getClick();
        if (!ct.isLeftClick() && !ct.isRightClick()) {
            return;
        }
        Runnable action = h.actions.get(event.getRawSlot());
        if (action == null || h.fired) {
            return;
        }
        plugin.guiClick(p);
        action.run();
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (mine(event.getView().getTopInventory().getHolder())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player p)) {
            return;
        }
        UUID id = p.getUniqueId();
        if (switching.contains(id)) {
            return;
        }
        if (event.getInventory().getHolder() instanceof PickHolder ph && ph.owner == this) {
            if (!ph.chosen) {
                UserProfilePowers.reopenOnEscape(plugin, event, p, ph.inventory, () -> ph.chosen);   // ESC: si riapre (R-ESC)
            }
            return;
        }
        if (!(event.getInventory().getHolder() instanceof Holder h) || h.owner != this) {
            return;
        }
        if (!h.chosen) {
            UserProfilePowers.reopenOnEscape(plugin, event, p, h.inventory, () -> h.chosen);   // ESC: si riapre (R-ESC)
            return;
        }
        if (sessions.get(id) == h.session) {
            sessions.remove(id);
        }
    }
}
