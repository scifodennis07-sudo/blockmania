package it.blockmania;

import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Popup della pagina 2 del profilo (1.99.5), sistema "velo + popup trasparente + overlay" di CmdPopups: RESET, CRONOLOGIA (scelta),
 * scelta del RANK VIP (con info del grado attuale e TOGLI VIP), DURATA del VIP (giorni scrivibili o permanente), RANK SPECIALI.
 * Pulsanti = slot cliccabili, rettangoli e slot da GnCmdLayout (generato da tools/popup_griglia.py del pack, popup reset, cronologia,
 * viprank, vipdurata, vipinfo, rankspec). Nessun tasto Q: ogni azione e' un click normale; le eliminazioni passano dal popup conferma.
 * Questa classe disegna e chiama i callback; la logica (SpecialRanks, PEX, audit) resta in UserProfileGui.
 */
public final class ProfilePopups {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.of("Europe/Rome"));
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Europe/Rome"));
    static final long DAY_MS = 86_400_000L;
    /** Massimo giorni scrivibili per la durata del VIP (10 anni). */
    static final int MAX_DAYS = 3650;

    /**
     * Colore (codice &) di ogni grado VIP, lo stesso del suo riquadro nel popup, della barra del profilo e delle pex di tab / chat / nametag (pack: tools/colori_gradi.py):
     * VIP verde, MVP blu, DELUXE magenta, ELITE rosso, ROYAL oro.
     */
    static String gradeColor(String grade) {
        return switch (grade) {
            case "mvp" -> "&9";
            case "deluxe" -> "&d";
            case "elite" -> "&c";
            case "royal" -> "&6";
            default -> "&a";
        };
    }

    /** Nome del rank in maiuscolo (VIP, MVP, DELUXE, ELITE, ROYAL). */
    static String gradeName(String grade) {
        return grade == null ? "PLAYER" : grade.toUpperCase(Locale.ROOT);
    }

    /** Colore del rank speciale (vivi ma non fosforescenti, 2.3.0: gli stessi di pex e barre del profilo, pack tools/colori_gradi.py, tono medio). */
    static String specialColor(String rank) {
        return switch (rank) {
            case "youtuber" -> "&#c6412f";
            case "streamer" -> "&#6743ba";
            case "booster" -> "&#d75293";
            case "partner" -> "&#31a39c";
            default -> "&f";
        };
    }

    private final BlockMania plugin;

    public ProfilePopups(BlockMania plugin) {
        this.plugin = plugin;
    }

    private CmdPopups cp() {
        return plugin.getCmdPopups();
    }

    private static String dateOf(long ms) {
        return DATE.format(Instant.ofEpochMilli(ms));
    }

    /** Data CON ORA (dd/MM/yyyy HH:mm, fuso di Roma): "da quando" e scadenze dei gradi. */
    private static String dateTimeOf(long ms) {
        return DATE_TIME.format(Instant.ofEpochMilli(ms));
    }

    /** Riga azione del mouse di un tooltip: icona (bianca) + verbo giallo, es. "[sinistro] scegli". */
    private static String mouse(String icon, String verb) {
        return "&f" + icon + "&e " + verb;
    }

    /** "dd/MM/yyyy" tra days giorni a partire da adesso. */
    static String endDate(long days) {
        return DATE.format(Instant.ofEpochMilli(System.currentTimeMillis() + days * DAY_MS));
    }

    // ------------------------------------------------------------------ RESET (player / sanzioni)

    /** Popup RESET: PLAYER o SANZIONI (id "reset_player" / "reset_sanc"), poi la conferma la chiede il chiamante. */
    public void reset(Player p, CmdPopups.Bg bg, String who, Consumer<String> onPick, Runnable onBack) {
        String pop = "reset";
        GuiTitle g = new GuiTitle(plugin);
        bg.draw.accept(g);
        GnUi.glyph(g, "cp.reset");
        cp().title(g, pop, "RESET", 84);
        cp().tinyC2(g, "COSA VUOI RESETTARE", 189, GnCmdLayout.row(pop, "cap"), 124, CmdPopups.DARK, null);
        CmdPopups.H h = cp().holder(g, bg);
        cp().bind(h, pop, "x", "&cindietro", "&eclicca per tornare al profilo", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "back", "&cindietro", "&eclicca per tornare al profilo", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "info", "&einformazioni", List.of("&7di: &f" + who, "&7scegli cosa azzerare", "&7poi chiede la conferma"), null);
        cp().bind(h, pop, "player", "&creset player", List.of("&7azzera: &ftutto tranne le sanzioni", "", "&eclicca per scegliere"),
                () -> cp().leave(h, () -> onPick.accept("reset_player")));
        cp().bind(h, pop, "sanc", "&creset sanzioni", List.of("&7azzera: &fmute, ban, warn e cronologia", "", "&eclicca per scegliere"),
                () -> cp().leave(h, () -> onPick.accept("reset_sanc")));
        cp().show(p, h);
    }

    // ------------------------------------------------------------------ CRONOLOGIA (scelta)

    /** Popup CRONOLOGIA: MOVIMENTI, SANZIONI o ACQUISTI (id "hist_moves" / "hist_sanc" / "hist_buys"). */
    public void history(Player p, CmdPopups.Bg bg, String who, Consumer<String> onPick, Runnable onBack) {
        String pop = "cronologia";
        GuiTitle g = new GuiTitle(plugin);
        bg.draw.accept(g);
        GnUi.glyph(g, "cp.cronologia");
        cp().title(g, pop, "CRONOLOGIA", 84);
        cp().tinyC2(g, "SCEGLI COSA VEDERE", 189, GnCmdLayout.row(pop, "cap"), 124, CmdPopups.DARK, null);
        CmdPopups.H h = cp().holder(g, bg);
        cp().bind(h, pop, "x", "&cindietro", "&eclicca per tornare al profilo", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "back", "&cindietro", "&eclicca per tornare al profilo", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "info", "&einformazioni", List.of("&7di: &f" + who, "&7scegli quale cronologia aprire"), null);
        cp().bind(h, pop, "moves", "&fmovimenti", List.of("&7miniere, negozi, ticket...", "", "&eclicca per aprire"), () -> cp().leave(h, () -> onPick.accept("hist_moves")));
        cp().bind(h, pop, "sanc", "&fsanzioni", List.of("&7warn, mute e ban", "", "&eclicca per aprire"), () -> cp().leave(h, () -> onPick.accept("hist_sanc")));
        cp().bind(h, pop, "buys", "&facquisti", List.of("&7acquisti del player", "", "&eclicca per aprire"), () -> cp().leave(h, () -> onPick.accept("hist_buys")));
        cp().show(p, h);
    }

    // ------------------------------------------------------------------ scelta del RANK VIP

    /** Ricompense brevi di un grado (una riga ciascuna): vault del deposito e moltiplicatore della giornaliera, da config. */
    List<String> rewardLines(String grade) {
        List<String> out = new ArrayList<>();
        VaultManager vm = plugin.getVault();
        if (vm != null) {
            out.add("&7deposito: &f" + vm.countOf(grade) + " vault");
        }
        double mult = plugin.getConfig().getDouble("rewards-gui.daily.grade-multipliers." + grade, 1.0);
        String m = mult == Math.rint(mult) ? String.valueOf((long) mult) : String.valueOf(mult);
        out.add("&7giornaliera: &fx" + m);
        return out;
    }

    /**
     * Lista dei rank VIP (VIP, MVP, DELUXE, ELITE, ROYAL), ognuno un riquadro col suo colore. current = rank che il player ha gia' (null = nessuno):
     * il suo riquadro ha il bordo blu "selezionato" e al click chiama onCurrent (info + TOGLI VIP); i gradi PIU' BASSI sono grigi e non si scelgono
     * (si puo' solo salire: per scendere si toglie il VIP); i gradi piu' alti chiamano onPick. Il tooltip di ogni grado elenca le sue ricompense.
     * barTitle = titolo nella barra ("AGGIUNGI VIP" / "MODIFICA VIP"), caption = riga sopra i riquadri.
     */
    public void vipRank(Player p, CmdPopups.Bg bg, String barTitle, String caption, String who, String current, Consumer<String> onPick, Runnable onCurrent, Runnable onBack) {
        String pop = "viprank";
        int curIdx = current == null ? -1 : SpecialRanks.VIP_GRADES.indexOf(current);
        GuiTitle g = new GuiTitle(plugin);
        bg.draw.accept(g);
        GnUi.glyph(g, "cp.viprank");
        for (String grade : SpecialRanks.VIP_GRADES) {
            int idx = SpecialRanks.VIP_GRADES.indexOf(grade);
            if (idx < curIdx) {
                GnUi.glyph(g, "cpo.viprankoff." + grade);   // piu' basso dell'attuale: tasto grigio
            } else if (idx == curIdx) {
                GnUi.glyph(g, "cpo.viprank." + grade);      // attuale: bordo blu
            }
        }
        cp().title(g, pop, barTitle, 84);
        cp().tinyC2(g, caption, 189, GnCmdLayout.row(pop, "cap"), 124, CmdPopups.DARK, null);
        CmdPopups.H h = cp().holder(g, bg);
        cp().bind(h, pop, "x", "&cindietro", "&eclicca per tornare indietro", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "back", "&cindietro", "&eclicca per tornare indietro", () -> cp().leave(h, onBack));
        List<String> info = new ArrayList<>(List.of("&7di: &f" + who, "&7grado ora: &f" + gradeName(current)));
        if (current != null) {
            info.add("&7si puo' solo salire di grado");
        }
        cp().bind(h, pop, "info", "&einformazioni", info, null);
        for (String grade : SpecialRanks.VIP_GRADES) {
            int idx = SpecialRanks.VIP_GRADES.indexOf(grade);
            String color = gradeColor(grade);
            List<String> lore = new ArrayList<>(rewardLines(grade));
            lore.add("");
            Runnable action;
            if (idx < curIdx) {
                lore.add("&7Grado piu' basso di quello attuale: non si puo' scegliere.");
                lore.add("&7Per scendere si toglie il VIP.");
                action = null;
            } else if (idx == curIdx) {
                lore.add(mouse(KeyIcons.LEFT, "informazioni"));
                lore.add("&7Mostra da quando e' attivo, la durata e il tasto TOGLI VIP.");
                action = () -> cp().leave(h, onCurrent);
            } else {
                lore.add(mouse(KeyIcons.LEFT, current == null ? "scegli" : "sali a " + gradeName(grade)));
                lore.add(current == null ? "&7Sceglie questo grado, poi si decide la durata." : "&7Passa a questo grado, poi si decide la durata.");
                action = () -> cp().leave(h, () -> onPick.accept(grade));
            }
            cp().bind(h, pop, grade, color + grade, lore, action);
        }
        cp().show(p, h);
    }

    // ------------------------------------------------------------------ info del grado attuale (TOGLI VIP)

    /**
     * Popup del grado ATTUALE (si arriva cliccandolo in MODIFICA VIP): da quando e' VIP, scadenza, ricompense del grado e TOGLI VIP (la conferma la chiede il chiamante).
     * since = quando ha avuto il VIP (ms, 0 = non registrato), expiry = scadenza (ms, 0 = permanente).
     */
    public void vipInfo(Player p, CmdPopups.Bg bg, String grade, String who, long since, long expiry, Runnable onRemove, Runnable onBack) {
        String pop = "vipinfo";
        boolean perm = expiry <= 0;
        GuiTitle g = new GuiTitle(plugin);
        bg.draw.accept(g);
        GnUi.glyph(g, "cp.vipinfo");
        cp().title(g, pop, gradeName(grade), 84);
        // 2.3.0: due righe corte subito sotto il titolo (il grado e' gia' nella barra); da quando CON L'ORA; durata: solo "PERMANENTE" oppure la scadenza con ora
        cp().tinyC2(g, since > 0 ? "DAL " + dateTimeOf(since) : "DATA NON REGISTRATA", 189, GnCmdLayout.row(pop, "cap1"), 124, CmdPopups.DARK, null);
        cp().tinyC2(g, perm ? "PERMANENTE" : "SCADE IL " + dateTimeOf(expiry), 189, GnCmdLayout.row(pop, "cap2"), 124, CmdPopups.DARK, null);
        cp().tinyC2(g, "RICOMPENSE DEL GRADO", 189, GnCmdLayout.row(pop, "rict"), 124, CmdPopups.WHITE, "&#1c202e");
        CmdPopups.H h = cp().holder(g, bg);
        cp().bind(h, pop, "x", "&cindietro", "&eclicca per tornare ai gradi", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "back", "&cindietro", "&eclicca per tornare ai gradi", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "info", "&einformazioni", List.of("&7di: &f" + who, "&7grado: " + gradeColor(grade) + gradeName(grade),
                "&7da: &f" + (since > 0 ? dateTimeOf(since) : "non registrato"),
                perm ? "&7durata: &fPermanente" : "&7scade: &f" + dateTimeOf(expiry)), null);
        cp().bind(h, pop, "ric", gradeColor(grade) + "ricompense " + grade, rewardLines(grade), null);
        cp().bind(h, pop, "togli", "&ctogli vip", List.of(mouse(KeyIcons.LEFT, "togli il VIP"), "&7Toglie il grado " + gradeName(grade) + ", ma prima chiede la conferma."),
                () -> cp().leave(h, onRemove));
        cp().show(p, h);
    }

    // ------------------------------------------------------------------ DURATA del VIP

    /** Esito della scelta durata: permanente oppure giorni. */
    public record Duration(boolean permanent, int days) {
        /** Millisecondi di durata (0 = permanente). */
        public long millis() {
            return permanent ? 0L : days * DAY_MS;
        }
    }

    /**
     * Popup DURATA: giorni (-10 -1 [numero scrivibile] +1 +10) oppure PERMANENTE; riga sotto con la data di scadenza.
     * Toccare un tasto dei giorni toglie PERMANENTE. CONFERMA chiama onOk, INDIETRO / X onBack.
     */
    public void vipDuration(Player p, CmdPopups.Bg bg, String barTitle, String grade, String who, Duration d, Consumer<Duration> onOk, Runnable onBack) {
        String pop = "vipdurata";
        int days = Math.max(1, Math.min(MAX_DAYS, d.days()));
        boolean perm = d.permanent();
        GuiTitle g = new GuiTitle(plugin);
        bg.draw.accept(g);
        GnUi.glyph(g, "cp.vipdurata");
        if (perm) {
            GnUi.glyph(g, "cpo.vipdurata.perm");
        }
        cp().title(g, pop, barTitle, 84);
        cp().tinyC2(g, gradeName(grade) + ": DURATA IN GIORNI", 189, GnCmdLayout.row(pop, "cap1"), 124, CmdPopups.DARK, null);
        cp().tinyC2(g, perm ? "PERMANENTE" : "SCADE IL " + endDate(days), 189, GnCmdLayout.row(pop, "cap2"), 124, CmdPopups.DARK, null);
        cp().numberInField(g, pop, days);
        CmdPopups.H h = cp().holder(g, bg);
        Consumer<Integer> redraw = nd -> vipDuration(p, bg, barTitle, grade, who, new Duration(false, nd), onOk, onBack);
        cp().bind(h, pop, "x", "&cindietro", "&eclicca per tornare indietro", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "back", "&cindietro", "&eclicca per tornare indietro", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "info", "&einformazioni", List.of("&7di: &f" + who, "&7rank: " + gradeColor(grade) + gradeName(grade),
                "&7giorni: &f1 - " + MAX_DAYS, "&7clicca il numero per scriverlo"), null);
        cp().bind(h, pop, "m10", "&c-10", null, () -> redraw.accept(Math.max(1, days - 10)));
        cp().bind(h, pop, "m1", "&c-1", null, () -> redraw.accept(Math.max(1, days - 1)));
        cp().bind(h, pop, "p1", "&a+1", null, () -> redraw.accept(Math.min(MAX_DAYS, days + 1)));
        cp().bind(h, pop, "p10", "&a+10", null, () -> redraw.accept(Math.min(MAX_DAYS, days + 10)));
        cp().bind(h, pop, "num", "&f" + days + " giorni", List.of("&7da 1 a " + MAX_DAYS + " giorni", "", "&eclicca per scrivere il numero"),
                () -> cp().drawWrite(p, bg, 1, MAX_DAYS, String.valueOf(days), v -> redraw.accept((int) v), () -> vipDuration(p, bg, barTitle, grade, who, d, onOk, onBack)));
        cp().bind(h, pop, "perm", perm ? "&bpermanente: attivo" : "&bpermanente",
                List.of("&7durata: &fPermanente", "", mouse(KeyIcons.LEFT, perm ? "usa i giorni" : "scegli permanente")),
                () -> vipDuration(p, bg, barTitle, grade, who, new Duration(!perm, days), onOk, onBack));
        cp().bind(h, pop, "ok", "&aconferma", List.of("&7" + gradeName(grade) + ": &f" + (perm ? "Permanente" : days + " giorni"), "", "&eclicca per confermare"),
                () -> cp().leave(h, () -> onOk.accept(new Duration(perm, days))));
        cp().show(p, h);
    }

    // ------------------------------------------------------------------ RANK SPECIALI

    /** Un rank speciale come lo vede il popup: id (youtuber...), attivo si/no. */
    public record SpecialState(String id, boolean active) { }

    /**
     * Popup RANK SPECIALI: un riquadro per rank, attivo = colorato (overlay), non attivo = grigio. Un click assegna (se non attivo)
     * o chiede di togliere (se attivo): decide il chiamante con onToggle(id, eraAttivo). Nessuna durata: un rank assegnato resta finche' lo staff non lo toglie.
     */
    public void specialRanks(Player p, CmdPopups.Bg bg, String who, List<SpecialState> ranks, java.util.function.BiConsumer<String, Boolean> onToggle, Runnable onBack) {
        String pop = "rankspec";
        GuiTitle g = new GuiTitle(plugin);
        bg.draw.accept(g);
        GnUi.glyph(g, "cp.rankspec");
        int on = 0;
        for (SpecialState r : ranks) {
            if (r.active()) {
                on++;
                GnUi.glyph(g, "cpo.rankspec." + r.id());
            }
        }
        cp().title(g, pop, "RANK SPECIALI", 84);
        cp().tinyC2(g, "CLICCA: ASSEGNA O TOGLI", 189, GnCmdLayout.row(pop, "cap"), 124, CmdPopups.DARK, null);
        cp().tinyC2(g, on == 0 ? "NESSUN RANK ATTIVO" : on == 1 ? "1 RANK ATTIVO" : on + " RANK ATTIVI", 189, GnCmdLayout.row(pop, "stato"), 124, CmdPopups.DARK, null);
        CmdPopups.H h = cp().holder(g, bg);
        cp().bind(h, pop, "x", "&cindietro", "&eclicca per tornare al profilo", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "back", "&cindietro", "&eclicca per tornare al profilo", () -> cp().leave(h, onBack));
        cp().bind(h, pop, "info", "&einformazioni", List.of("&7di: &f" + who, "&7colorato: rank attivo", "&7grigio: rank non attivo",
                "&7il rank resta finche' non lo togli"), null);
        for (SpecialState r : ranks) {
            String name = r.id().toLowerCase(Locale.ROOT);
            cp().bind(h, pop, r.id(), specialColor(r.id()) + name,
                    List.of(r.active() ? "&7stato: &aattivo" : "&7stato: &cnon attivo", "", r.active() ? "&eclicca per togliere" : "&eclicca per assegnare"),
                    () -> cp().leave(h, () -> onToggle.accept(r.id(), r.active())));
        }
        cp().show(p, h);
    }

    // ------------------------------------------------------------------ prova (/bm guitest <nome>)

    /** Nomi dei popup di prova di questa classe (dati finti, sopra la pagina 2 del profilo di chi li apre). */
    static final List<String> TESTS = List.of("reset", "cronologia", "viprank", "viprankmod", "vipdurata", "vipdurataperm", "vipinfo", "rankspec",
            "cronolista", "ruoli", "confermaprofilo", "numeroprofilo", "chiavi", "assegni", "buoni");

    /** Apre il popup di prova; false se il nome non e' uno dei suoi. */
    public boolean test(Player p, String name) {
        UserProfileGui up = plugin.getUserProfile();
        Consumer<GuiTitle> raw = new UserProfileGui.ProfileBg(up, p.getUniqueId(), UserProfileGui.PAGE_RANKS);
        CmdPopups.Bg bg = cp().bgOf(raw);
        Runnable close = p::closeInventory;
        Consumer<String> say = t -> GuiMsg.send(plugin, p, "&7test: " + t);
        switch (name) {
            case "chiavi", "assegni", "buoni" -> plugin.getChiaviPopups().open(p, p.getUniqueId(), name, raw, close);   // 2.0.4: -10 -1 [n] +1 +10
            case "reset" -> reset(p, bg, p.getName(), say, close);
            case "cronologia" -> history(p, bg, p.getName(), say, close);
            case "viprank" -> vipRank(p, bg, "AGGIUNGI VIP", "SCEGLI IL RANK", p.getName(), null, say, () -> say.accept("attuale"), close);
            case "viprankmod" -> vipRank(p, bg, "MODIFICA VIP", "SCEGLI IL NUOVO RANK", p.getName(), "deluxe", say, () -> say.accept("attuale"), close);
            case "vipdurata" -> vipDuration(p, bg, "AGGIUNGI VIP", "elite", p.getName(), new Duration(false, 30), d -> say.accept("durata " + d), close);
            case "vipdurataperm" -> vipDuration(p, bg, "MODIFICA VIP", "royal", p.getName(), new Duration(true, 30), d -> say.accept("durata " + d), close);
            case "vipinfo" -> vipInfo(p, bg, "deluxe", p.getName(), System.currentTimeMillis() - 40 * DAY_MS, System.currentTimeMillis() + 12 * DAY_MS, () -> say.accept("togli"), close);
            case "rankspec" -> specialRanks(p, bg, p.getName(), List.of(new SpecialState("youtuber", true), new SpecialState("streamer", false),
                    new SpecialState("booster", true), new SpecialState("partner", false)), (r, on) -> say.accept(r + (on ? " togli" : " assegna")), close);
            case "cronolista" -> {
                List<ProfileLists.Row> rows = new ArrayList<>();
                for (int i = 0; i < 25; i++) {
                    org.bukkit.inventory.ItemStack it = new org.bukkit.inventory.ItemStack(org.bukkit.Material.PAPER);
                    org.bukkit.inventory.meta.ItemMeta m = it.getItemMeta();
                    m.displayName(plugin.text("&fvoce di prova " + (i + 1)));
                    m.lore(List.of(plugin.text("&7data: &f28/12/2026 12:00")));
                    it.setItemMeta(m);
                    rows.add(new ProfileLists.Row(it, i < 18 ? i % 12 : -1));
                }
                plugin.getProfileLists().open(p, "cronologia movimenti", List.of(new ProfileLists.Filter("Miniere", "MINE"), new ProfileLists.Filter("Negozi", "SHOP")),
                        key -> rows, raw, close);
            }
            case "ruoli" -> plugin.getRoleGui().open(p, p.getUniqueId(), raw, close, 0, StaffRoles.ORDER.size(), 3);
            case "confermaprofilo" -> cp().confirm(p, bg, "RANK SPECIALI", "Togliere il rank YOUTUBER a " + p.getName() + "?", () -> say.accept("si"), close);
            case "numeroprofilo" -> cp().number(p, bg, "+ GIORNI", "GIORNI DA AGGIUNGERE", 1, MAX_DAYS, 7, v -> say.accept("giorni " + v), close);
            default -> {
                return false;
            }
        }
        return true;
    }
}
