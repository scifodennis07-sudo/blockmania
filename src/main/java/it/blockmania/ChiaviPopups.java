package it.blockmania;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Popup CHIAVI / ASSEGNI / BUONI del profilo (pagina 2), sistema velo + popup (CmdPopups): le celle sono slot con l'OGGETTO vero (tooltip),
 * sotto il numero (-10 -1 [numero] +1 +10, il numero si scrive cliccandolo; i BUONI invece hanno grado + durata e DAI ne da' uno) e INDIETRO / DAI. DAI trasforma nel conto del player (ChiaviBuoni) il numero scelto
 * di pezzi in item veri (inventario, se pieno deposito; offline solo deposito). Layout: GnCmdLayout (generato dal pack), popup "chiavi", "assegni", "buoni".
 */
public final class ChiaviPopups {

    private static final class State {
        UUID target;
        String cat;
        int sel;
        int dur;   // buoni: durata scelta (indice in ChiaviBuoni.BUONI_DURATE)
        long qty = 1;
        CmdPopups.Bg bg;
        Runnable back;
    }

    /** Massimo di celle tipo cercate nel layout (item0..item7). */
    private static final int MAX_CELLS = 8;   // tetto di ricerca; le celle vere sono quelle del layout
    /** Tetto della quantita' scritta (18 cifre stanno in un long). */
    private static final long MAX_QTY = 999_999_999_999_999_999L;

    private final BlockMania plugin;

    public ChiaviPopups(BlockMania plugin) {
        this.plugin = plugin;
    }

    /** Apre il popup per il conto di target; bgRaw = sfondo del profilo (UserProfileGui.popupBg), back = ritorno al profilo. */
    public void open(Player viewer, UUID target, String cat, Consumer<GuiTitle> bgRaw, Runnable back) {
        State st = new State();
        st.target = target;
        st.cat = cat;
        st.bg = plugin.getCmdPopups().bgOf(bgRaw);
        st.back = back;
        draw(viewer, st);
    }

    private static String nameOf(UUID id) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() == null ? id.toString().substring(0, 8) : op.getName();
    }

    private void draw(Player viewer, State st) {
        ChiaviBuoni cb = plugin.getChiaviBuoni();
        CmdPopups cp = plugin.getCmdPopups();
        String pop = st.cat;
        if (pop.equals(ChiaviBuoni.BUONI)) {
            drawBuoni(viewer, st);
            return;
        }
        List<String> types = cb.types(pop);
        int cells = 0;   // celle tipo davvero disegnate dal layout (assegni: 7 = 4 palle, coin, blockcoin, colpo potenziato)
        while (cells < MAX_CELLS && GnCmdLayout.slots(pop, "item" + cells).length > 0) {
            cells++;
        }
        if (types.size() > cells) {
            types = types.subList(0, cells);   // gli altri tipi restano dallo staff (/adminmania items dai)
        }
        if (types.isEmpty()) {
            GuiMsg.sendTiny(plugin, viewer, "&cNon posso aprire questa schermata: manca la configurazione dei tipi per " + pop);
            st.back.run();
            return;
        }
        st.sel = Math.max(0, Math.min(st.sel, types.size() - 1));
        String type = types.get(st.sel);
        long have = cb.count(st.target, pop, type);
        st.qty = Math.max(1L, st.qty);   // quantita = numero di pezzi DA DARE (scritta col tastierino, anche enorme): niente tetto "ne ha"
        long qty = st.qty;

        GuiTitle g = new GuiTitle(plugin);
        st.bg.draw.accept(g);
        GnUi.glyph(g, "cp." + pop);
        GnUi.glyph(g, "cpo." + pop + ".item" + st.sel);
        cp.title(g, pop, pop.toUpperCase(Locale.ROOT));
        cp.tinyC2(g, cb.label(pop, type) + " HAI " + have, 189, GnCmdLayout.row(pop, "cap1"), 124, CmdPopups.DARK, null);
        cp.tinyC2(g, "QUANTITA DA DARE", 189, GnCmdLayout.row(pop, "cap2"), 124, CmdPopups.DARK, null);
        cp.numberInField(g, pop, qty);
        CmdPopups.H h = cp.holder(g, st.bg);

        cp.bind(h, pop, "x", "&cindietro", "&eclicca per tornare al profilo", () -> cp.leave(h, st.back));
        cp.bind(h, pop, "back", "&cindietro", "&eclicca per tornare al profilo", () -> cp.leave(h, st.back));
        cp.bind(h, pop, "info", "&einformazioni", List.of("&7di: &f" + nameOf(st.target),
                "&7scegli il tipo e quanti ne vuoi", "&7dai: li consegna come oggetti", "&7(inventario, se pieno deposito, resto nel conto)"), null);
        for (int i = 0; i < types.size(); i++) {
            final int idx = i;
            String t = types.get(i);
            ItemStack shown = cb.preview(pop, t);
            if (shown == null) {
                continue;
            }
            long c = cb.count(st.target, pop, t);
            shown.setAmount((int) Math.max(1L, Math.min(64L, c)));
            ItemMeta m = shown.getItemMeta();
            List<Component> base = m.lore();
            List<Component> lore = new ArrayList<>();
            if (base != null) {
                lore.addAll(base);
            }
            lore.add(plugin.text(" "));
            lore.add(plugin.text("&7ne ha: &f" + c));
            lore.add(plugin.text(idx == st.sel ? "&7scelto" : "&eclicca per sceglierlo"));
            m.lore(lore);
            LoreWrap.fix(m);
            shown.setItemMeta(m);
            for (int s : GnCmdLayout.slots(pop, "item" + i)) {
                h.inv.setItem(s, shown);
                h.actions.put(s, () -> {
                    st.sel = idx;
                    st.qty = 1;
                    draw(viewer, st);
                });
            }
        }
        long max = MAX_QTY;
        // -10 -1 +1 +10 solo ridisegnano (mai consegna): come in tutti i popup con un numero. Una cifra diversa si scrive cliccando il campo.
        cp.bind(h, pop, "m10", "&c-10", null, () -> redraw(viewer, st, Math.max(1L, qty - 10)));
        cp.bind(h, pop, "m1", "&c-1", null, () -> redraw(viewer, st, Math.max(1L, qty - 1)));
        cp.bind(h, pop, "p1", "&a+1", null, () -> redraw(viewer, st, Math.min(max, CmdPopups.addSat(qty, 1))));
        cp.bind(h, pop, "p10", "&a+10", null, () -> redraw(viewer, st, Math.min(max, CmdPopups.addSat(qty, 10))));
        cp.bind(h, pop, "num", "&f" + qty, List.of("&7da 1 in su", "", "&eclicca per scrivere il numero"),
                () -> cp.drawWrite(viewer, st.bg, 1, max, String.valueOf(qty), v -> redraw(viewer, st, v), () -> draw(viewer, st)));
        cp.bind(h, pop, "ok", "&adai", "&eclicca per dare &f" + qty, () -> give(viewer, st, type));
        cp.show(viewer, h);
    }

    /**
     * BUONI VIP: si sceglie il grado (5 celle: VIP, MVP, DELUXE, ELITE, ROYAL) e sotto la durata (7 / 14 / 30 giorni / permanente), poi DAI
     * consegna UN buono di quel grado e di quella durata. Niente numero: -10 -1 +1 +10 non esistono in questo popup.
     */
    private void drawBuoni(Player viewer, State st) {
        ChiaviBuoni cb = plugin.getChiaviBuoni();
        CmdPopups cp = plugin.getCmdPopups();
        String pop = ChiaviBuoni.BUONI;
        List<String> grades = VipGrades.ALL;
        st.sel = Math.max(0, Math.min(st.sel, grades.size() - 1));
        st.dur = Math.max(0, Math.min(st.dur, ChiaviBuoni.BUONI_DURATE.length - 1));
        String grade = grades.get(st.sel);
        int days = ChiaviBuoni.BUONI_DURATE[st.dur];
        String type = ChiaviBuoni.voucherType(grade, days);

        GuiTitle g = new GuiTitle(plugin);
        st.bg.draw.accept(g);
        GnUi.glyph(g, "cp." + pop);
        GnUi.glyph(g, "cpo." + pop + ".item" + st.sel);
        GnUi.glyph(g, "cpo." + pop + ".dur" + st.dur);
        cp.title(g, pop, pop.toUpperCase(Locale.ROOT));
        cp.tinyC2(g, grade.toUpperCase(Locale.ROOT) + " " + ChiaviBuoni.durationText(days).toUpperCase(Locale.ROOT), 189,
                GnCmdLayout.row(pop, "cap1"), 124, CmdPopups.DARK, null);
        CmdPopups.H h = cp.holder(g, st.bg);

        cp.bind(h, pop, "x", "&cindietro", "&eclicca per tornare al profilo", () -> cp.leave(h, st.back));
        cp.bind(h, pop, "back", "&cindietro", "&eclicca per tornare al profilo", () -> cp.leave(h, st.back));
        cp.bind(h, pop, "info", "&einformazioni", List.of("&7di: &f" + nameOf(st.target),
                "&71. scegli il grado", "&72. scegli la durata", "&7dai: consegna 1 buono", "&7(tasto destro sul buono: dà il grado)"), null);
        for (int i = 0; i < grades.size(); i++) {
            final int idx = i;
            ItemStack shown = cb.preview(pop, ChiaviBuoni.voucherType(grades.get(i), days));
            if (shown == null) {
                continue;
            }
            ItemMeta m = shown.getItemMeta();
            List<Component> lore = new ArrayList<>();
            if (m.lore() != null) {
                lore.addAll(m.lore());
            }
            lore.add(plugin.text(" "));
            lore.add(plugin.text(idx == st.sel ? "&7scelto" : "&eclicca per sceglierlo"));
            m.lore(lore);
            LoreWrap.fix(m);
            shown.setItemMeta(m);
            for (int s : GnCmdLayout.slots(pop, "item" + i)) {
                h.inv.setItem(s, shown);
                h.actions.put(s, () -> {
                    st.sel = idx;
                    draw(viewer, st);
                });
            }
        }
        for (int i = 0; i < ChiaviBuoni.BUONI_DURATE.length; i++) {
            final int idx = i;
            String txt = ChiaviBuoni.durationText(ChiaviBuoni.BUONI_DURATE[i]);
            cp.bind(h, pop, "dur" + i, "&f" + txt, idx == st.dur ? "&7scelta" : "&eclicca per scegliere: " + txt, () -> {
                st.dur = idx;
                draw(viewer, st);
            });
        }
        cp.bind(h, pop, "ok", "&adai", List.of("&eclicca per dare 1 buono", "&f" + grade.toUpperCase(Locale.ROOT) + " " + ChiaviBuoni.durationText(days)),
                () -> {
                    st.qty = 1;
                    give(viewer, st, type);
                });
        cp.show(viewer, h);
    }

    private void redraw(Player viewer, State st, long qty) {
        st.qty = qty;
        draw(viewer, st);
    }

    /** DAI: aggiunge SEMPRE (nessun controllo su cosa ha il player: quello serve solo a togliere). */
    private void give(Player viewer, State st, String type) {
        ChiaviBuoni cb = plugin.getChiaviBuoni();
        String who = nameOf(st.target);
        ChiaviBuoni.Out out = cb.give(st.target, st.cat, type, st.qty);
        String lab = cb.label(st.cat, type).toLowerCase(Locale.ROOT);
        if (out.done() == 0 && out.conto() == 0) {
            GuiMsg.sendTiny(plugin, viewer, "&cNon ho consegnato niente: il tipo scelto non esiste più.");
        } else {
            boolean online = Bukkit.getPlayer(st.target) != null;
            GuiMsg.sendTiny(plugin, viewer, "&7dati &f" + st.qty + " " + ChiaviBuoni.catName(st.cat) + " " + lab + " &7a &f" + who
                    + " &8(" + out.done() + " come oggetti" + (out.vault() ? (online ? ", parte nel deposito" : ", offline: deposito") : "")
                    + (out.conto() > 0 ? ", " + out.conto() + " nel conto: /" + ChiaviBuoni.catName(st.cat) + " ritira" : "") + ")");
            Player on = Bukkit.getPlayer(st.target);
            if (on != null && !on.equals(viewer)) {
                GuiMsg.sendTiny(plugin, on, "&7hai ricevuto &f" + st.qty + " " + ChiaviBuoni.catName(st.cat) + " " + lab);
            }
        }
        draw(viewer, st);
    }
}
