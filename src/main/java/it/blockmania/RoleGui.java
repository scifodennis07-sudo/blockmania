package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Popup "cambia grado" (glifo U+E11A, font userprofile3) sopra il profilo scurito. La barra del grado e'
 * un'immagine 256x256 (U+E120 + indice, font ruoli) disegnata nello stesso modo del popup. Parte da jr_helper;
 * le frecce cambiano grado, CONFERMA assegna con StaffRoles.set, ANNULLA torna indietro.
 * Slot (container = immagine - (7,15)): riga 1 = frecce 10-11 / barra 12-14 / freccia 15-16; riga 3 = CONFERMA 28-30, ANNULLA 32-34.
 */
public final class RoleGui implements Listener {

    private static final String FONT_POPUP = "minecraft:userprofile3";
    private static final String FONT_ROLES = "minecraft:ruoli";
    private static final char POPUP = '';
    private static final char ROLE_BASE = '';
    private static final int IMG = -15;
    /**
     * Avanzamenti DICHIARATI (stesso schema di ProfileLists: immagine a -15, advance = reale - 7).
     * Reale di E11A (userprofile-27.png): ultima colonna opaca 167 -> 169, dichiarato 162.
     * Reale delle barre ruolo-1..11: ultima colonna opaca 126 -> 128 (tutte uguali). La barra si scrive a x gia' spostata
     * di -7 (IMG + ROLE_SHIFT): l'avanzamento dev'essere quello REALE, altrimenti i 7 px si tolgono due volte (AUDIT 0.1).
     */
    private static final int ADV = 162;
    private static final int ADV_ROLE = 128;
    /** Correzione misurata in gioco: la barra usciva 5 px immagine a destra del centro tra le frecce. */
    private static final int ROLE_SHIFT = -7;
    private static final int SIZE = 54;
    /**
     * Barre ruolo disegnate nel pack (font ruoli, ruolo-1..11 = U+E120..U+E12A): indici 0..10 di StaffRoles.barIndex.
     * Co-founder (11) e founder (12) NON hanno ancora il glifo: scrivere U+E12B / U+E12C dava il quadratino (carattere sballato).
     */
    private static final int ROLE_GLYPHS = 11;

    /** Barra a frecce sotto conferma/annulla (ROLE_NAV.md di Sara, stessa barra di userprofile-26): frecce 38 e 42. */
    private static final int[] SLOTS_PREV = {38};
    private static final int[] SLOTS_BAR = {12, 13, 14};
    private static final int[] SLOTS_NEXT = {42};
    /** Campo del numero "N/M" tra le frecce: solo il tooltip, nessuna azione. Gli slot 10, 11, 15 e 16 sono vuoti. */
    private static final int[] SLOTS_NUM = {39, 40, 41};
    /** Numero "N/M" = ProfileLists.navText: glifi U+E4A0 / ombra U+E4B0 nel font di default, centro 96, x + (-22). */
    private static final char NAV = '\ue4a0';
    private static final char NAV_SH = '\ue4b0';
    private static final int NAV_CX = 96;
    private static final int NAV_IMG = -22;
    private static final int[] SLOTS_YES = {28, 29, 30};
    private static final int[] SLOTS_NO = {32, 33, 34};

    private static final class Holder implements InventoryHolder {
        Inventory inventory;
        Session session;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Session {
        Player staff;
        UUID target;
        int index;
        /** Indici di StaffRoles.ORDER scorribili: [from, to). */
        int from;
        int to;
        Consumer<GuiTitle> background;
        Runnable onBack;
        boolean done;
        Holder holder;
    }

    /** Gradi mostrati: StaffRoles.ORDER (comprende co-founder e founder). */
    static List<String> ids() {
        return StaffRoles.ORDER;
    }

    private final BlockMania plugin;
    private final Set<UUID> switching = new HashSet<>();
    private final java.util.Map<UUID, Session> sessions = new java.util.HashMap<>();

    public RoleGui(BlockMania plugin) {
        this.plugin = plugin;
    }

    public boolean owns(Player p) {
        return p != null && p.getOpenInventory().getTopInventory().getHolder() instanceof Holder;
    }

    /** Apre il popup per cambiare il grado di target. Parte dal primo grado (jr_helper). */
    public void open(Player staff, UUID target, Consumer<GuiTitle> background, Runnable onBack) {
        open(staff, target, background, onBack, 0, ids().size(), 0);
    }

    /**
     * Come sopra, ma le frecce scorrono solo gli indici [from, toExclusive) di StaffRoles.ORDER e si parte da start
     * (es. solo la scala: 0..SCALE.size(); solo i ruoli speciali: SCALE.size()..ORDER.size()).
     */
    public void open(Player staff, UUID target, Consumer<GuiTitle> background, Runnable onBack, int from, int toExclusive, int start) {
        int n = ids().size();
        int f = Math.max(0, Math.min(from, n - 1));
        int t = Math.max(f + 1, Math.min(toExclusive, n));
        Session s = new Session();
        s.staff = staff;
        s.target = target;
        s.from = f;
        s.to = t;
        s.index = start < f || start >= t ? f : start;
        s.background = background;
        s.onBack = onBack;
        show(s);
    }

    private GuiTitle title(Session s) {
        GuiTitle g = new GuiTitle(plugin);
        if (s.background != null) {
            UserProfilePowers.drawDimmed(plugin, g, s.background);
        }
        g.at(IMG, "&f" + POPUP, FONT_POPUP, ADV);
        int bar = StaffRoles.barIndex(ids().get(s.index));
        if (bar >= 0 && bar < ROLE_GLYPHS) {   // co-founder e founder: nessun glifo nel pack (DA COLLEGARE grafica), mai un carattere inesistente
            g.at(IMG + ROLE_SHIFT, "&f" + (char) (ROLE_BASE + bar), FONT_ROLES, ADV_ROLE);
        }
        navText(g, s.index - s.from + 1, s.to - s.from);   // grado N/M nella barra a frecce (R-NAV)
        return g;
    }

    /** Numero "N/M" centrato nella barra a frecce (copia di ProfileLists.navText). */
    private void navText(GuiTitle g, int page, int pages) {
        String plain = page + "/" + pages;
        StringBuilder n = new StringBuilder();
        StringBuilder sh = new StringBuilder();
        for (char ch : plain.toCharArray()) {
            int o = ch == '/' ? 10 : ch - '0';
            n.append((char) (NAV + o));
            sh.append((char) (NAV_SH + o));
        }
        int adv = plain.length() * 6;
        int start = NAV_CX - (adv - 1) / 2;
        g.at(start + 1 + NAV_IMG, GuiTitle.shadowCode(plugin) + sh, "", adv);
        g.at(start + NAV_IMG, "&f" + n, "", adv);
    }

    private void show(Session s) {
        Holder h = new Holder();
        h.session = s;
        s.holder = h;
        h.inventory = Bukkit.createInventory(h, SIZE, title(s).build());
        String id = ids().get(s.index);
        StaffRoles roles = plugin.getStaffRoles();
        String current = roles == null ? null : roles.roleOf(s.target);
        String name = roles == null ? id : roles.label(id);
        boolean special = StaffRoles.isSpecial(id);
        boolean has = special && roles != null && roles.specialsOf(s.target).contains(id);
        List<String> barLore = new ArrayList<>(List.of("&7ruolo: &f" + name + (special ? " &8(speciale)" : ""),
                "&7grado attuale: &f" + (current == null ? "nessuno" : roles.label(current))));
        if (special) {
            barLore.add(has ? "&7ce l'ha: &asì" : "&7ce l'ha: &cno");
        }
        barLore.add("");
        barLore.add("&eusa le frecce per cambiare");
        for (int i : SLOTS_PREV) {
            h.inventory.setItem(i, pane("&7grado precedente", List.of("&eclicca per scorrere")));
        }
        for (int i : SLOTS_NEXT) {
            h.inventory.setItem(i, pane("&7grado successivo", List.of("&eclicca per scorrere")));
        }
        for (int i : SLOTS_BAR) {
            h.inventory.setItem(i, pane("&f" + name, barLore));
        }
        for (int i : SLOTS_NUM) {
            h.inventory.setItem(i, pane("&7grado " + (s.index - s.from + 1) + "/" + (s.to - s.from), List.of()));
        }
        for (int i : SLOTS_YES) {
            h.inventory.setItem(i, pane("&aconferma", List.of("&7grado: &f" + name, "&7a: &f" + UserProfilePowers.nameOf(s.target),
                    special ? (has ? "&7azione: &ctoglie" : "&7azione: &aaggiunge")
                            : "&7include: &fi gradi sotto", "", "&eclicca per confermare")));
        }
        for (int i : SLOTS_NO) {
            h.inventory.setItem(i, pane("&cannulla", List.of("&eclicca per annullare")));
        }
        UUID uid = s.staff.getUniqueId();
        switching.add(uid);
        try {
            s.staff.openInventory(h.inventory);
        } finally {
            switching.remove(uid);
        }
        sessions.put(uid, s);
    }

    private boolean in(int[] arr, int slot) {
        for (int a : arr) {
            if (a == slot) {
                return true;
            }
        }
        return false;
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

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p) || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        Session s = h.session;
        if (s.done) {
            return;   // conferma/annulla gia' premuto (doppio click nello stesso tick: niente doppio set, che per i ruoli speciali e' un toggle)
        }
        if (!event.getClick().isLeftClick() && !event.getClick().isRightClick()) {
            return;   // tasti numerici, Q, doppio click, centrale: niente (come gli altri popup di conferma)
        }
        int slot = event.getRawSlot();
        int n = s.to - s.from;
        if (in(SLOTS_PREV, slot)) {
            GuiSound.click(plugin, p);
            s.index = s.from + (s.index - s.from + n - 1) % n;
            Bukkit.getScheduler().runTask(plugin, () -> show(s));
        } else if (in(SLOTS_NEXT, slot)) {
            GuiSound.click(plugin, p);
            s.index = s.from + (s.index - s.from + 1) % n;
            Bukkit.getScheduler().runTask(plugin, () -> show(s));
        } else if (in(SLOTS_YES, slot)) {
            String id = ids().get(s.index);
            String deny = denyReason(p, s.target, id);
            if (deny != null) {
                GuiMsg.send(plugin, p, "&c" + deny);
                plugin.playConfiguredSound(p.getLocation(), "message-sounds.error");
                return;
            }
            GuiSound.click(plugin, p);
            s.done = true;
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    boolean had = StaffRoles.isSpecial(id) && plugin.getStaffRoles().specialsOf(s.target).contains(id);
                    plugin.getStaffRoles().set(s.target, id, p);
                    GuiMsg.send(plugin, p, "&7" + (StaffRoles.isSpecial(id) ? "ruolo" : "grado") + " &f" + plugin.getStaffRoles().label(id)
                            + "&7 " + (had ? "tolto a" : "assegnato a") + " &f" + UserProfilePowers.nameOf(s.target) + "&7.");
                } finally {
                    back(s);   // anche se set() va in errore: il popup non resta mai a schermo con i pulsanti morti
                }
            });
        } else if (in(SLOTS_NO, slot)) {
            GuiSound.click(plugin, p);
            s.done = true;
            Bukkit.getScheduler().runTask(plugin, () -> back(s));
        }
    }

    private void back(Session s) {
        sessions.remove(s.staff.getUniqueId());
        if (!s.staff.isOnline()) {
            return;
        }
        try {
            if (s.onBack != null) {
                s.onBack.run();
            } else {
                s.staff.closeInventory();
            }
        } finally {
            // se il ritorno non ha aperto niente il popup (done = true, pulsanti gia' usati) resta a schermo: si chiude
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (s.staff.isOnline() && s.holder != null && s.staff.getOpenInventory().getTopInventory() == s.holder.inventory) {
                    s.staff.closeInventory();
                }
            }, 3L);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder h) || !(event.getPlayer() instanceof Player p)
                || switching.contains(p.getUniqueId())) {
            return;
        }
        if (!h.session.done) {
            // chiuso senza conferma/annulla (ESC): si riapre (R-ESC)
            UserProfilePowers.reopenOnEscape(plugin, event, p, h.inventory, () -> h.session.done);
        } else if (sessions.get(p.getUniqueId()) == h.session) {
            sessions.remove(p.getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
        switching.remove(event.getPlayer().getUniqueId());
    }

    private ItemStack pane(String name, List<String> lore) {
        ItemStack stack = new ItemStack(Material.GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(plugin.getConfig().getInt("rewards-gui.invisible.cmd", 999));
        meta.displayName(plugin.text(name));
        List<net.kyori.adventure.text.Component> out = new ArrayList<>();
        for (String raw : lore) {
            out.add(raw == null || raw.isBlank() ? plugin.color(" ") : plugin.text(raw));
        }
        meta.lore(out);
        LoreWrap.fix(meta);   // lore a capo, nome non troppo lungo
        stack.setItemMeta(meta);
        return stack;
    }
}
