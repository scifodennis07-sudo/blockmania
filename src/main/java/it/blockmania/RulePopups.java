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
        return holder instanceof Holder h && h.owner == this;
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
        opts.add(new Choice("code", "codice", "Cambia il numero della regola",
                "Cambia il codice della regola (per esempio 1.2). Se il codice esiste gia' scegli se eliminare la vecchia regola o far scalare le altre."));
        opts.add(new Choice("title", "titolo", "Cambia il titolo breve della regola",
                "Cambia il titolo breve: si legge in cima alla regola e nella lista."));
        opts.add(new Choice("text", "testo", "Riscrivi la descrizione completa",
                "Riscrive la descrizione completa: e' il testo che i player leggono nella regola."));
        opts.add(new Choice("type", "tipo", rules.isStaff() ? "Cambia la sanzione per lo staff" : "Cambia sanzione e durata",
                rules.isStaff() ? "Cambia cosa succede a chi non la rispetta (depex, warn o sospensione) e per quanto tempo."
                        : "Cambia cosa succede a chi non la rispetta (ban, warn, mute o solo regolamento) e per quanto tempo."));
        choose(staff, "Cosa vuoi modificare?", opts, 0, g -> detail().drawDimmedBackground(g, rules.get(code) != null ? rules.get(code) : r, scroll), cmd -> {
            Rules.Rule cur = rules.get(code);
            if (cur == null) {
                GuiMsg.send(plugin, staff, "&cLa regola non esiste piu'.");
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
                GuiMsg.send(plugin, staff, "&cScrivi qualcosa: il valore non puo' essere vuoto.");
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
                    GuiMsg.send(plugin, staff, "&aRegola modificata.");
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
                GuiMsg.send(plugin, staff, "&cCodice non valido: usa numero.numero, per esempio 1.2");
                Bukkit.getScheduler().runTask(plugin, () -> askCode(staff, r, scroll, onBack, onDone));
                return;
            }
            if (v.equals(code)) {
                GuiMsg.send(plugin, staff, "&cIl codice e' gia' " + v + ".");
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
                    GuiMsg.send(plugin, staff, "&aCodice cambiato in " + v + ".");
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
            Bukkit.getScheduler().runTask(plugin, () -> chooseCollision(staff, g -> detail().drawDimmedBackground(g, bgRule, scroll), cmd -> {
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
            GuiMsg.send(plugin, staff, "&aSanzione della regola modificata.");
        }
        if (onDone != null) {
            onDone.run();
        }
    }

    // ------------------------------------------------------------------
    //  Popup di scelta (stile CONFERMA: pannello U+E20A di Sara, nessun item vanilla)
    // ------------------------------------------------------------------

    /**
     * Una voce di scelta. label = scritta del pulsante (corta: nel pannello a 3 pulsanti stanno ~6 lettere a destra, ~8 al
     * centro), panel = descrizione scritta nel pannello (1-3 righe, niente accenti), lore = spiegazione nel tooltip.
     */
    public record Choice(String id, String label, String panel, String lore) {
    }

    private static final String NEXT_ID = "__altra";

    /**
     * Scelta tra N voci con il popup in stile conferma (UserProfilePowers.choose: ANNULLA | scelta | scelta, sfondo scurito
     * della GUI di sotto, titolo invariato, ESC non chiude, doppio click = una sola scelta, click sound).
     * Con 2 voci: una per pulsante, text e' la domanda del pannello. Con piu' voci: una alla volta, con la sua descrizione nel
     * pannello; pulsante grigio ALTRA = mostra la successiva (dopo l'ultima si ricomincia), pulsante verde = sceglie quella.
     * index = voce da cui partire. onPick riceve l'id scelto, onCancel il click su ANNULLA.
     * DA COLLEGARE: quando Davide/Sara disegnano il pannello a 3-4 icone (UserProfilePowers.CHOICE_PANEL_MANY) basta
     * passare tutte le voci insieme e togliere il giro ALTRA.
     */
    private void choose(Player staff, String text, List<Choice> opts, int index, Consumer<GuiTitle> background,
                        Consumer<String> onPick, Runnable onCancel) {
        if (opts == null || opts.isEmpty()) {
            if (onCancel != null) {
                onCancel.run();
            }
            return;
        }
        if (opts.size() == 2) {
            ui.choose(staff, text, List.of(toUi(opts.get(0)), toUi(opts.get(1))), background, onPick, onCancel);
            return;
        }
        final int n = opts.size();
        final int i = Math.floorMod(index, n);
        Choice cur = opts.get(i);
        List<UserProfilePowers.Choice> two = new ArrayList<>();
        two.add(new UserProfilePowers.Choice(NEXT_ID, "altra",
                "Mostra la scelta successiva (ora la " + (i + 1) + " di " + n + ")."));
        two.add(toUi(cur));
        ui.choose(staff, cur.panel(), two, background, id -> {
            if (NEXT_ID.equals(id)) {
                choose(staff, text, opts, i + 1, background, onPick, onCancel);
            } else {
                onPick.accept(id);
            }
        }, onCancel);
    }

    private static UserProfilePowers.Choice toUi(Choice c) {
        return new UserProfilePowers.Choice(c.id(), c.label(), c.lore());
    }

    /**
     * Tipo di sanzione di una regola (anche per la creazione in RulesGui): ban, warn, mute, regolamento. Per lo staff gli
     * stessi id hanno un altro significato (depex, warn, sospensione, nessuna sanzione). onPick riceve ban/warn/mute/regolamento
     * (rules.typeOf li capisce in entrambe le istanze).
     */
    public void chooseType(Player staff, Consumer<GuiTitle> background, Consumer<String> onPick, Runnable onCancel) {
        List<Choice> opts = new ArrayList<>();
        if (rules.isStaff()) {
            opts.add(new Choice("ban", "depex", "Depex: lo staffer perde il grado",
                    "Chi infrange la regola perde il grado staff (depex)."));
            opts.add(new Choice("warn", "warn", "Warn: lo staffer riceve un avvertimento",
                    "Chi infrange la regola riceve un warn staff."));
            opts.add(new Choice("mute", "sosp.", "Sospensione: lo staffer si ferma per un tempo",
                    "Chi infrange la regola viene sospeso dal ruolo per il tempo che scegli dopo."));
        } else {
            opts.add(new Choice("ban", "ban", "Ban: il player non puo piu entrare",
                    "Chi infrange la regola viene bannato. Dopo scegli la durata (anche permanente o blacklist)."));
            opts.add(new Choice("warn", "warn", "Warn: il player riceve un avvertimento",
                    "Chi infrange la regola riceve un warn. Non serve nessuna durata."));
            opts.add(new Choice("mute", "mute", "Mute: il player non puo scrivere in chat",
                    "Chi infrange la regola non puo scrivere in chat. Dopo scegli la durata (anche permanente)."));
        }
        opts.add(new Choice("regolamento", "niente", "Nessuna sanzione: la regola e solo scritta",
                "Nessuna sanzione automatica: la regola resta nel regolamento e basta."));
        choose(staff, "Che sanzione ha la regola?", opts, 0, background, onPick, onCancel);
    }

    /**
     * Codice gia' usato (anche per la creazione in RulesGui). onPick riceve "sostituisci" (elimina la regola che ha il
     * codice e usa il suo posto; poi c'e' una conferma) oppure "inserisci" (la nuova prende il codice e le altre scalano).
     */
    public void chooseCollision(Player staff, Consumer<GuiTitle> background, Consumer<String> onPick, Runnable onCancel) {
        List<Choice> opts = List.of(
                new Choice("sostituisci", "elimina", "Elimina la regola che ha gia questo codice",
                        "Elimina la regola che ha gia questo codice e mette questa al suo posto. Prima chiedo conferma."),
                new Choice("inserisci", "scala", "Inserisci e fai scalare le altre",
                        "Mette questa regola con il codice scelto e fa scalare di un posto le regole che seguono."));
        choose(staff, "Codice gia usato: elimina la vecchia o scala le altre?", opts, 0, background, onPick, onCancel);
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
        return pane(name, lore, false);
    }

    /** prewrapped = lore gia' spezzata a pixel (Rules.wrapLore): LoreWrap (limite a caratteri) non deve rispezzarla. */
    private ItemStack pane(String name, List<String> lore, boolean prewrapped) {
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
