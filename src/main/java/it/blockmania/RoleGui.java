package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Popup "cambia grado / ruolo" (PEX) del profilo utente e staff, sistema nuovo velo + popup + overlay (CmdPopups, popup "ruoli" di
 * tools/popup_griglia.py): freccia, barra col grado (le barre ruolo-1..13 del pack, stessi pixel), freccia, N/M, INDIETRO / CONFERMA.
 * Parte dal primo grado indicato; le frecce scorrono, CONFERMA assegna con StaffRoles.set, INDIETRO / X tornano. Nessun tasto speciale.
 */
public final class RoleGui {

    /** Barre ruolo disegnate nel pack (ruolo-1..13): indici 0..12 di StaffRoles.barIndex, co-founder (11) e founder (12) compresi (2.1.1: avevano la barra grigia col nome scritto). */
    private static final int ROLE_GLYPHS = 13;
    private static final String POP = "ruoli";

    private static final class Session {
        Player staff;
        UUID target;
        int index;
        /** Indici di StaffRoles.ORDER scorribili: [from, to). */
        int from;
        int to;
        CmdPopups.Bg bg;
        Runnable onBack;
    }

    /** Gradi mostrati: StaffRoles.ORDER (comprende co-founder e founder). */
    static List<String> ids() {
        return StaffRoles.ORDER;
    }

    private final BlockMania plugin;

    public RoleGui(BlockMania plugin) {
        this.plugin = plugin;
    }

    /** Apre il popup per cambiare il grado di target. Parte dal primo grado (jr_helper). */
    public void open(Player staff, UUID target, java.util.function.Consumer<GuiTitle> background, Runnable onBack) {
        open(staff, target, background, onBack, 0, ids().size(), 0);
    }

    /**
     * Come sopra, ma le frecce scorrono solo gli indici [from, toExclusive) di StaffRoles.ORDER e si parte da start
     * (es. solo la scala: 0..SCALE.size(); solo i ruoli speciali: SCALE.size()..ORDER.size()).
     */
    public void open(Player staff, UUID target, java.util.function.Consumer<GuiTitle> background, Runnable onBack, int from, int toExclusive, int start) {
        int n = ids().size();
        int f = Math.max(0, Math.min(from, n - 1));
        int t = Math.max(f + 1, Math.min(toExclusive, n));
        Session s = new Session();
        s.staff = staff;
        s.target = target;
        s.from = f;
        s.to = t;
        s.index = start < f || start >= t ? f : start;
        s.bg = plugin.getCmdPopups().bgOf(background);
        s.onBack = onBack == null ? () -> staff.closeInventory() : onBack;
        show(s);
    }

    private void show(Session s) {
        CmdPopups cp = plugin.getCmdPopups();
        String id = ids().get(s.index);
        StaffRoles roles = plugin.getStaffRoles();
        String current = roles == null ? null : roles.roleOf(s.target);
        String name = roles == null ? id : roles.label(id);
        boolean special = StaffRoles.isSpecial(id);
        boolean has = special && roles != null && roles.specialsOf(s.target).contains(id);
        int bar = StaffRoles.barIndex(id);
        int n = s.to - s.from;
        GuiTitle g = new GuiTitle(plugin);
        s.bg.draw.accept(g);
        GnUi.glyph(g, "cp.ruoli");
        if (bar >= 0 && bar < ROLE_GLYPHS) {
            GnUi.glyph(g, "cp.ruolo" + (bar + 1));
        }
        cp.title(g, POP, special ? "RUOLO" : "GRADO", 84);
        cp.tinyC2(g, "ORA: " + (current == null ? "NESSUNO" : roles.label(current)), 189, GnCmdLayout.row(POP, "cap1"), 124, CmdPopups.DARK, null);
        if (bar < 0 || bar >= ROLE_GLYPHS) {
            cp.tinyC2(g, name, 189, GnCmdLayout.row(POP, "barn"), 80, CmdPopups.WHITE, "&#1c202e");
        }
        cp.pageNumber(g, POP, "pag", (s.index - s.from + 1) + "/" + n);
        cp.tinyC2(g, (special ? (has ? "TOGLIE " : "AGGIUNGE ") : "ASSEGNA ") + name, 189, GnCmdLayout.row(POP, "cap2"), 124, CmdPopups.DARK, null);
        CmdPopups.H h = cp.holder(g, s.bg);
        cp.bind(h, POP, "x", "&cindietro", "&eclicca per tornare indietro", () -> cp.leave(h, s.onBack));
        cp.bind(h, POP, "back", "&cindietro", "&eclicca per tornare indietro", () -> cp.leave(h, s.onBack));
        cp.bind(h, POP, "info", "&einformazioni", List.of("&7di: &f" + UserProfilePowers.nameOf(s.target), "&7usa le frecce per scegliere il grado",
                "&7conferma per assegnarlo"), null);
        List<String> barLore = new ArrayList<>(List.of("&7ruolo: &f" + name + (special ? " &8(speciale)" : ""),
                "&7grado attuale: &f" + (current == null ? "nessuno" : roles.label(current))));
        if (special) {
            barLore.add(has ? "&7ce l'ha: &asì" : "&7ce l'ha: &cno");
        }
        cp.bind(h, POP, "grado", "&f" + name, barLore, null);
        cp.bind(h, POP, "prev", "&7grado precedente", "&eclicca per scorrere", () -> {
            s.index = s.from + (s.index - s.from + n - 1) % n;
            show(s);
        });
        cp.bind(h, POP, "next", "&7grado successivo", "&eclicca per scorrere", () -> {
            s.index = s.from + (s.index - s.from + 1) % n;
            show(s);
        });
        cp.bind(h, POP, "ok", "&aconferma", List.of("&7grado: &f" + name, "&7a: &f" + UserProfilePowers.nameOf(s.target),
                special ? (has ? "&7azione: &ctoglie" : "&7azione: &aaggiunge") : "&7include: &fi gradi sotto", "", "&eclicca per confermare"),
                () -> confirm(s, h, id));
        cp.show(s.staff, h);
    }

    private void confirm(Session s, CmdPopups.H h, String id) {
        Player p = s.staff;
        String deny = denyReason(p, s.target, id);
        if (deny != null) {
            GuiMsg.send(plugin, p, "&c" + deny);
            plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
            h.fired = false;
            return;
        }
        plugin.getCmdPopups().leave(h, () -> {
            try {
                boolean had = StaffRoles.isSpecial(id) && plugin.getStaffRoles().specialsOf(s.target).contains(id);
                plugin.getStaffRoles().set(s.target, id, p);
                String kindWord = StaffRoles.isSpecial(id) ? "il ruolo" : "il grado";
                GuiMsg.send(plugin, p, "&a" + (had ? "Hai tolto " : "Hai assegnato ") + kindWord + " " + plugin.getStaffRoles().label(id)
                        + (had ? " a " : " a ") + UserProfilePowers.nameOf(s.target) + ".");
            } finally {
                if (p.isOnline()) {
                    s.onBack.run();   // anche se set() va in errore: il popup non resta mai a schermo con i pulsanti morti
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (p.isOnline() && p.getOpenInventory().getTopInventory() == h.inv) {
                            p.closeInventory();
                        }
                    }, 3L);
                }
            }
        });
    }

    /**
     * Perche' who NON puo' dare il grado id a target (null = puo'). Regole: solo un founder puo' pexare founder/co-founder
     * (o chi lo e' gia'); nessuno puo' pexare il proprio grado; grado della scala solo da chi e' piu' alto; speciali da admin in su.
     */
    private String denyReason(CommandSender who, UUID target, String id) {
        StaffRoles roles = plugin.getStaffRoles();
        AdminCommand a = plugin.getAdminCommand();
        boolean founder = who.isOp() || who instanceof org.bukkit.command.ConsoleCommandSender
                || who.hasPermission("blockmania.role.founder");
        if (who instanceof Player wp && roles != null && "founder".equals(roles.roleOf(wp.getUniqueId()))) {
            founder = true;
        }
        if (who instanceof Player wp && roles != null) {
            for (String r : roles.rolesOf(wp.getUniqueId())) {
                if (StaffRoles.permId(r).equals(StaffRoles.permId(id))) {
                    return "non puoi pexare il tuo stesso grado.";
                }
            }
        }
        String cur = roles == null ? null : roles.roleOf(target);
        if (StaffRoles.isTop(id) || StaffRoles.isTop(cur)) {
            return founder ? null : "solo un founder puo' pexare founder e co-founder.";
        }
        if (who.isOp()) {
            return null;
        }
        if (a == null) {
            return "permessi non disponibili.";
        }
        // chi ha gia' un grado pari o superiore al proprio non si tocca (salvo se stessi, verso un grado piu' basso)
        int curIdx = cur == null ? -1 : StaffRoles.SCALE.indexOf(cur);
        boolean self = who instanceof Player sp && sp.getUniqueId().equals(target);
        if (curIdx >= 0 && !self && !StaffRoles.isSpecial(id) && a.level(who) <= curIdx + 1) {
            return "non puoi cambiare il grado di chi ha il tuo stesso grado o uno piu' alto.";
        }
        int idx = StaffRoles.ORDER.indexOf(id);
        int need = idx >= 0 && idx < StaffRoles.SCALE.size() ? idx + 2 : StaffRoles.SCALE.indexOf("admin") + 1;
        return a.level(who) >= need ? null : "puoi assegnare solo gradi piu' bassi del tuo.";
    }

}
