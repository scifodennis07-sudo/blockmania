package it.blockmania;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.ToLongFunction;

public final class BlockManiaCommand implements TabExecutor {

    private static final List<String> ACTIONS = List.of("get", "remove", "see", "reset");

    /** Un numero del giocatore che si puo' leggere e modificare (palle, blockshell, blockcoin, coin). */
    private record Stat(String name, ToLongFunction<Player> getter, BiConsumer<Player, Long> setter,
                        ToLongFunction<Player> max) {
    }

    private final BlockMania plugin;

    public BlockManiaCommand(BlockMania plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  Utilita'
    // ------------------------------------------------------------------

    /** La riga "uso" di un comando, presa dal config (help.commands.<chiave>.usage). */
    private String usage(String key) {
        return plugin.getConfig().getString("help.commands." + key + ".usage", "/bm " + key);
    }

    private String actions() {
        return String.join(", ", ACTIONS);
    }

    /** Trova il giocatore indicato all'indice dato, oppure il mittente se non e' indicato. */
    private Player resolveTarget(CommandSender sender, String[] args, int index, String usageKey) {
        if (args.length > index) {
            Player found = Bukkit.getPlayerExact(args[index]);
            if (found == null) {
                plugin.sendCommand(sender, "player-not-found", "%value%", args[index]);
            }
            return found;
        }
        if (sender instanceof Player self) {
            return self;
        }
        plugin.sendCommand(sender, "missing-player", "%usage%", usage(usageKey));
        return null;
    }

    /** Legge "3-1" e ritorna 3. Ritorna null se non e' scritto cosi'. */
    private Integer parseBlockNumber(String text) {
        if (!text.endsWith("-1")) {
            return null;
        }
        try {
            return Integer.parseInt(text.substring(0, text.length() - 2));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private long parseAmount(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private void give(Player target, ItemStack stack) {
        give(target, stack, null);
    }

    /** Come give(), ma con Global Search: ogni pezzo del plugin riceve il suo codice (by = chi ha dato il comando, null = sistema). */
    private void give(Player target, ItemStack stack, CommandSender by) {
        List<ItemStack> parts = plugin.getGlobalSearch() == null ? List.of(stack)
                : plugin.getGlobalSearch().issue(stack, "comando /blockmania", by, target.getUniqueId());
        for (ItemStack part : parts) {
            Map<Integer, ItemStack> leftover = target.getInventory().addItem(part);
            for (ItemStack extra : leftover.values()) {
                target.getWorld().dropItem(target.getLocation(), extra);
            }
        }
    }

    // ------------------------------------------------------------------
    //  Comando principale
    // ------------------------------------------------------------------

    private AdminCommand admin;

    void setAdmin(AdminCommand admin) {
        this.admin = admin;
    }

    private static final java.util.Set<String> STAFF_SUBS = java.util.Set.of("reload", "get", "getblock", "cheque",
            "assegno", "conto", "dai", "block", "ball", "blockcoin", "blockshell", "coin", "mine", "upgrade", "resetall", "shop", "items",
            "bgtest", "limits", "power", "stamina", "mines", "guidebug");

    /** Parti di /bm che sono dello staff anche se il comando e' di tutti (ricompense exp..., tutorial setpoint...). */
    private static boolean staffOnly(String[] args) {
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (STAFF_SUBS.contains(sub)) {
            return true;
        }
        if (sub.equals("ricompense") || sub.equals("rewards") || sub.equals("tutorial")) {
            return args.length > 1 && !(sub.equals("tutorial") && (args[1].equalsIgnoreCase("skip") || args[1].equalsIgnoreCase("staff")));
        }
        return false;
    }

    /** /bm e' per i giocatori. I comandi dello staff sono in /adminmania (la console puo' ancora usarli qui). */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("discord")) {
            discordCommand(sender, args);
            return true;
        }
        if (args.length > 0 && !(sender instanceof org.bukkit.command.ConsoleCommandSender) && staffOnly(args)) {
            if (admin != null && admin.level(sender) > 0) {
                sender.sendMessage(plugin.text("&7questo comando ora è nel comando dello staff, scrivi: &f"
                        + AdminCommand.suggestion(args)));
            } else {
                plugin.sendCommand(sender, "unknown-subcommand", "%value%", args[0]);
            }
            return true;
        }
        return run(sender, command, label, args);
    }

    /** /bm discord test <nome> | status: solo console o blockmania.admin. */
    private void discordCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof org.bukkit.command.ConsoleCommandSender) && !sender.hasPermission("blockmania.admin")) {
            plugin.sendCommand(sender, "unknown-subcommand", "%value%", args[0]);
            return;
        }
        var bot = plugin.getDiscordBot();
        if (bot == null) {
            sender.sendMessage(plugin.color("&7Il bot Discord non è attivo: controlla discord.yml e riavvia il server."));
            return;
        }
        bot.command(sender, java.util.Arrays.copyOfRange(args, 1, args.length));
    }

    boolean run(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            help(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "help" -> help(sender);
            case "reload" -> reload(sender);
            case "get" -> getItem(sender, args);
            case "getblock" -> getBlock(sender, args, 1);
            case "cheque", "assegno" -> cheque(sender, args);
            case "conto" -> conto(sender, args);
            case "dai" -> {
                if (!sender.hasPermission("blockmania.get")) {
                    plugin.sendCommand(sender, "no-permission");
                } else {
                    plugin.getChiaviBuoni().adminDai(sender, args);
                }
            }
            case "ricompense", "rewards" -> {
                if (args.length > 1) {
                    plugin.getRewards().admin(sender, args);
                } else if (sender instanceof Player p && p.hasPermission("blockmania.use")) {
                    plugin.getRewards().open(p);
                } else if (!(sender instanceof Player)) {
                    sender.sendMessage("Questo comando si usa solo in gioco: da console non puoi aprire le ricompense.");
                }
            }
            case "tutorial" -> plugin.getTutorial().handle(sender, java.util.Arrays.copyOfRange(args, 1, args.length));
            case "bossbar" -> bossbar(sender, args);
            case "leaderboard", "classifica" -> plugin.getLeaderboard().command(sender, args);
            case "afk" -> {
                if (sender instanceof Player p && p.hasPermission("blockmania.use")) {
                    plugin.getRewards().toggleAfk(p);
                } else if (!(sender instanceof Player)) {
                    sender.sendMessage("Questo comando si usa solo in gioco: da console non puoi andare AFK.");
                }
            }
            case "block" -> block(sender, args);
            case "ball" -> ball(sender, args);
            case "blockcoin" -> counter(sender, args, "blockcoin");
            case "blockshell" -> counter(sender, args, "blockshell");
            case "coin" -> counter(sender, args, "coin");
            case "mine" -> counter(sender, args, "mine");
            case "upgrade" -> upgrade(sender, args);
            case "resetall" -> resetAll(sender, args);
            case "shop" -> shop(sender, args);
            case "items" -> items(sender, args);
            case "bgtest" -> bgTest(sender, args);
            case "limits" -> limits(sender, args);
            case "power" -> power(sender, args);
            case "stamina" -> stamina(sender, args);
            case "mines" -> minesCmd(sender, args);
            case "lanciapalle" -> {
                if (plugin.getFpv() != null) {
                    plugin.getFpv().command(sender, java.util.Arrays.copyOfRange(args, 1, args.length));
                }
            }
            case "guitest" -> {
                if (!sender.hasPermission("blockmania.reload")) {
                    plugin.noPermission(sender, "blockmania.reload");
                } else if (sender instanceof Player gp) {
                    if (args.length > 1) {
                        plugin.getCmdPopups().test(gp, args[1].toLowerCase(java.util.Locale.ROOT));
                    } else {
                        plugin.getGnTest().open(gp);
                    }
                }
            }
            case "guidebug" -> {
                if (!sender.hasPermission("blockmania.reload")) {
                    plugin.noPermission(sender, "blockmania.reload");
                } else {
                    for (String line : plugin.getUpgrades().debugTitle()) {
                        sender.sendMessage(plugin.text(line));
                    }
                }
            }
            default -> plugin.sendCommand(sender, "unknown-subcommand", "%value%", args[0]);
        }
        return true;
    }

    // ---------- /blockmania help ----------

    /** /bm bossbar [nome]: rilegge il grado e rimette la boss bar giusta (player o grado staff). Con un nome: solo staff, a un altro online. */
    private void bossbar(CommandSender sender, String[] args) {
        if (args.length > 1 && args[1].equalsIgnoreCase("set")) {
            bossbarSet(sender, args);
            return;
        }
        Player target;
        if (args.length > 1) {
            boolean staff = sender instanceof org.bukkit.command.ConsoleCommandSender
                    || (admin != null && admin.level(sender) > 0);
            if (!staff) {
                sender.sendMessage(plugin.text("&cSolo lo staff può ricaricare la boss bar di un altro giocatore."));
                return;
            }
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(plugin.text("&cIl giocatore &f" + args[1] + " &cnon è online."));
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage("Da console scrivi: /bm bossbar <nome>");
            return;
        }
        plugin.getAmmo().reloadMain(target);
        String ruolo;
        if (target.isOp() && BarStack.barMode(plugin, target) == null) {
            ruolo = null;
        } else if (BarStack.staffMode(plugin, target)) {
            String r = plugin.getStaffRoles().roleOf(target.getUniqueId());
            ruolo = r == null ? "STAFF" : plugin.getStaffRoles().label(r).toUpperCase(Locale.ROOT);
        } else {
            ruolo = "PLAYER";
        }
        String msg = ruolo == null ? "Sei OP: la boss bar resta Founder."
                : "Boss bar aggiornata: ora sei " + ruolo + ".";
        if (target != sender) {
            sender.sendMessage(plugin.text("&aBoss bar di &f" + target.getName() + " &aaggiornata."
                    + (ruolo == null ? " &7(è OP: resta Founder)" : " &7(ora è " + ruolo + ")")));
            target.sendMessage(plugin.text("&a" + msg));
        } else {
            sender.sendMessage(plugin.text("&a" + msg));
        }
    }

    /** /bm bossbar set staff|player|default: scegli quale boss bar vuoi (anche se sei OP). Si ricorda anche dopo il riavvio. */
    private void bossbarSet(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Solo un giocatore puo' scegliere la propria boss bar.");
            return;
        }
        String scelta = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
        String mode;
        switch (scelta) {
            case "staff" -> mode = "staff";
            case "player" -> mode = "player";
            case "default", "auto" -> mode = null;
            default -> {
                p.sendMessage(plugin.text("&eScrivi: &f/bm bossbar set staff &7(barra del tuo grado), &f/bm bossbar set player &7(barra da giocatore, la miniera) oppure &f/bm bossbar set default &7(automatica dal grado)."));
                return;
            }
        }
        if ("staff".equals(mode) && plugin.getStaffRoles() != null && plugin.getStaffRoles().rolesOf(p.getUniqueId()).isEmpty()) {
            p.sendMessage(plugin.text("&cNon hai un grado staff: la barra staff non c'è per te."));
            return;
        }
        BarStack.setBarMode(plugin, p, mode);
        plugin.getAmmo().reloadMain(p);
        String nome = mode == null ? "automatica (dal tuo grado)" : mode.equals("staff") ? "STAFF (barra del grado)" : "PLAYER (barra da giocatore)";
        p.sendMessage(plugin.text("&aBoss bar impostata: &f" + nome + "&a."));
    }

    private void help(CommandSender sender) {
        var c = plugin.getConfig();
        sender.sendMessage(plugin.text(c.getString("help.header", "&6&lblockmania")));

        ConfigurationSection commands = c.getConfigurationSection("help.commands");
        if (commands != null) {
            for (String key : commands.getKeys(false)) {
                if (!List.of("help", "ricompense", "afk", "tutorial", "bossbar").contains(key)) {
                    continue;
                }
                String path = "help.commands." + key;
                String permission = c.getString(path + ".permission", "");
                if (!permission.isEmpty() && !sender.hasPermission(permission)) {
                    continue;
                }
                sender.sendMessage(plugin.text(c.getString("help.usage-line", "&e%usage%"),
                        "%usage%", c.getString(path + ".usage", "/bm " + key)));
                sender.sendMessage(plugin.text(c.getString("help.description-line", "&7%description%"),
                        "%description%", plugin.tiny(c.getString(path + ".description", ""))));
                String example = c.getString(path + ".example", "");
                if (!example.isEmpty()) {
                    sender.sendMessage(plugin.text(c.getString("help.example-line", "&7%example%"),
                            "%example%", example));
                }
            }
        }

        String footer = c.getString("help.footer", "");
        if (!footer.isEmpty()) {
            sender.sendMessage(plugin.text(footer));
        }
    }

    // ---------- /blockmania limits <on|off|see> [giocatore] ----------

    /**
     * on = limitazioni normali (default), off = per lo staff: livelli dei potenziamenti senza il
     * tetto delle miniere e attacco potenziato sempre disponibile.
     */
    private void limits(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.limits")) {
            plugin.noPermission(sender, "blockmania.limits");
            return;
        }
        if (args.length < 2 || !List.of("on", "off", "see").contains(args[1].toLowerCase(Locale.ROOT))) {
            plugin.sendCommand(sender, "limits-usage");
            return;
        }
        Player target = resolveTarget(sender, args, 2, "limits");
        if (target == null) {
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        Power power = plugin.getPower();
        if (!action.equals("see")) {
            power.setLimited(target, action.equals("on"));
            plugin.getUpgrades().refreshLaunchers(target);
        }
        plugin.sendCommand(sender, "limits-state", "%player%", target.getName(),
                "%state%", power.isLimited(target) ? "attive" : "tolte");
    }

    // ---------- /blockmania power <give|see|reset> [giocatore] ----------

    private void power(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.stats")) {
            plugin.noPermission(sender, "blockmania.stats");
            return;
        }
        if (args.length < 2 || !List.of("give", "see", "reset", "set", "uses").contains(args[1].toLowerCase(Locale.ROOT))) {
            plugin.sendCommand(sender, "power-usage");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        boolean needsNumber = action.equals("set") || action.equals("uses");
        int number = 0;
        if (needsNumber) {
            try {
                number = Integer.parseInt(args.length > 2 ? args[2] : "");
            } catch (NumberFormatException ex) {
                plugin.sendCommand(sender, "power-usage");
                return;
            }
            if (number < 0 || (action.equals("uses") && number < 1)) {
                plugin.sendCommand(sender, "power-usage");
                return;
            }
        }
        Player target = resolveTarget(sender, args, needsNumber ? 3 : 2, "power");
        if (target == null) {
            return;
        }
        Power power = plugin.getPower();
        switch (action) {
            case "give" -> power.giveCharge(target);
            case "reset" -> power.resetAll(target);
            case "set" -> power.setChargesTo(target, number);
            case "uses" -> power.setUses(target, number);
            default -> {
            }
        }
        plugin.sendCommand(sender, "power-state", "%player%", target.getName(),
                "%charges%", String.valueOf(power.charges(target)),
                "%uses%", String.valueOf(power.uses(target)),
                "%hits%", String.valueOf(power.progress(target)),
                "%target%", String.valueOf(power.target(target)),
                "%stamina%", String.valueOf((int) Math.round(power.stamina(target) * 100)));
    }

    // ---------- /blockmania mines <wand|pos1|pos2|set|replace|remove|undo|createmines|deletemines|changemines|editmines|area|list> ----------

    private static final List<String> MINES_EDIT = List.of("wand", "pos1", "pos2", "set", "replace", "undo");
    private static final List<String> MINES_ACTIONS = List.of("wand", "pos1", "pos2", "set", "replace", "undo",
            "createmines", "deletemines", "remove", "changemines", "editmines", "area", "list");

    private void minesCmd(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.build")) {
            plugin.noPermission(sender, "blockmania.build");
            return;
        }
        if (args.length < 2 || !MINES_ACTIONS.contains(args[1].toLowerCase(Locale.ROOT))) {
            plugin.sendCommand(sender, "mines-usage");
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if (MINES_EDIT.contains(sub)) {
            // stessi comandi di /bm block: wand, pos1, pos2, set, replace, remove, undo
            String[] forward = new String[args.length];
            forward[0] = "block";
            System.arraycopy(args, 1, forward, 1, args.length - 1);
            block(sender, forward);
            return;
        }
        if (sub.equals("list")) {
            List<String> lines = plugin.getMineTemplates().describe();
            if (lines.isEmpty()) {
                plugin.sendCommand(sender, "mine-tpl-none");
            }
            for (String line : lines) {
                sender.sendMessage(plugin.text(line));
            }
            return;
        }
        if (!(sender instanceof Player player)) {
            plugin.sendCommand(sender, "player-only");
            return;
        }
        MineTemplates tpl = plugin.getMineTemplates();
        if (sub.equals("area")) {
            Integer target = null;
            if (args.length > 2) {
                try {
                    target = Integer.parseInt(args[2]);
                } catch (NumberFormatException ex) {
                    plugin.sendCommand(sender, "mines-usage");
                    return;
                }
            }
            tpl.area(player, target);
            return;
        }
        int number;
        try {
            number = Integer.parseInt(args.length > 2 ? args[2] : "");
        } catch (NumberFormatException ex) {
            plugin.sendCommand(sender, "mines-need-number", "%max%", String.valueOf(tpl.mineCount()));
            return;
        }
        switch (sub) {
            case "createmines" -> tpl.createMines(player, number);
            case "deletemines", "remove" -> tpl.deleteMines(player, number);
            case "changemines" -> tpl.changeMines(player, number);
            default -> tpl.editMines(player, number);
        }
    }

    // ---------- /blockmania stamina <see|refill|empty|set|infinite|locked|normal> [giocatore] ----------

    private void stamina(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.stats")) {
            plugin.noPermission(sender, "blockmania.stats");
            return;
        }
        List<String> actions = List.of("see", "refill", "empty", "set", "infinite", "locked", "normal");
        if (args.length < 2 || !actions.contains(args[1].toLowerCase(Locale.ROOT))) {
            plugin.sendCommand(sender, "stamina-usage");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        int playerIndex = action.equals("set") ? 3 : 2;
        double percent = 100;
        if (action.equals("set")) {
            try {
                percent = Double.parseDouble(args.length > 2 ? args[2].replace("%", "") : "");
            } catch (NumberFormatException ex) {
                plugin.sendCommand(sender, "stamina-usage");
                return;
            }
        }
        Player target = resolveTarget(sender, args, playerIndex, "stamina");
        if (target == null) {
            return;
        }
        Power power = plugin.getPower();
        switch (action) {
            case "refill" -> power.refill(target);
            case "empty" -> {
                power.setMode(target, "normal");
                power.drain(target, 1.0);
            }
            case "set" -> power.setPercent(target, percent);
            case "infinite" -> power.setMode(target, "infinite");
            case "locked" -> power.setMode(target, "empty");
            case "normal" -> power.setMode(target, "normal");
            default -> {
            }
        }
        plugin.getAmmo().refreshMain(target);
        String mode = switch (power.mode(target)) {
            case "infinite" -> "infinita";
            case "empty" -> "sempre vuota";
            default -> "normale";
        };
        plugin.sendCommand(sender, "stamina-state", "%player%", target.getName(),
                "%stamina%", String.valueOf((int) Math.round(power.stamina(target) * 100)),
                "%mode%", mode);
    }

    // ---------- /blockmania reload ----------

    private void reload(CommandSender sender) {
        if (!sender.hasPermission("blockmania.reload")) {
            plugin.noPermission(sender, "blockmania.reload");
            return;
        }
        plugin.reloadConfig();
        plugin.loadItems();
        plugin.getBackground().reload();
        plugin.reloadPalette();
        if (plugin.getStaffRoles() != null) {
            plugin.getStaffRoles().load();   // ricarica i ruoli e aggiorna i prefissi sopra la testa
        }
        plugin.sendCommand(sender, "reloaded", "%count%", String.valueOf(plugin.getItems().size()));
    }

    // ---------- /blockmania get <oggetto> [giocatore] ----------

    private void getItem(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.get")) {
            plugin.noPermission(sender, "blockmania.get");
            return;
        }
        if (args.length < 2) {
            plugin.sendCommand(sender, "missing-item", "%usage%", usage("get"),
                    "%items%", String.join(", ", plugin.getItems().keySet()));
            return;
        }
        LauncherItem li = plugin.getItem(args[1]);
        if (li == null) {
            plugin.sendCommand(sender, "unknown-item", "%value%", args[1],
                    "%items%", String.join(", ", plugin.getItems().keySet()));
            return;
        }
        Player target = resolveTarget(sender, args, 2, "get");
        if (target == null) {
            return;
        }
        deliver(sender, target, plugin.createItem(li, target), plugin.tiny(li.id()));
    }

    /** /bm conto <chiave|buono|assegno> <tipo> [n] [giocatore]: aggiunge chiavi / buoni / assegni al conto del player (poi li ritira come oggetti). */
    private void conto(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.get")) {
            plugin.noPermission(sender, "blockmania.get");
            return;
        }
        plugin.getChiaviBuoni().adminConto(sender, args);
    }

    /** /bm cheque <tipo> [quantita] [giocatore] [valore]: da' degli assegni (valore: solo coin / blockcoin, paga esattamente quello). */
    private void cheque(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.get")) {
            plugin.noPermission(sender, "blockmania.get");
            return;
        }
        Rewards rewards = plugin.getRewards();
        String types = String.join(", ", rewards.chequeTypes());
        if (args.length < 2) {
            plugin.sendCommand(sender, "missing-item", "%usage%", "/bm cheque <tipo> [quantita] [giocatore]", "%items%", types);
            return;
        }
        long amount = 1;
        if (args.length > 2) {
            try {
                amount = Math.max(1L, Long.parseLong(args[2]));
            } catch (NumberFormatException ex) {
                plugin.sendCommand(sender, "unknown-item", "%value%", args[2], "%items%", types);
                return;
            }
        }
        int value = 0;   // coin / blockcoin con valore fisso (5o argomento)
        if (args.length > 4) {
            try {
                value = Math.max(0, Integer.parseInt(args[4]));
            } catch (NumberFormatException ex) {
                plugin.sendCommand(sender, "unknown-item", "%value%", args[4], "%items%", "un numero");
                return;
            }
        }
        if (rewards.cheque(args[1], 1, value) == null) {
            plugin.sendCommand(sender, "unknown-item", "%value%", args[1], "%items%", types);
            return;
        }
        Player target = resolveTarget(sender, args, 3, "get");
        if (target == null) {
            return;
        }
        // stack da 64; tetto assegni.max-consegna per comando (default 4096 pezzi): inventario -> deposito -> a terra
        long left = Math.min(amount, Math.max(1, plugin.getConfig().getLong("assegni.max-consegna", 4096)));
        while (left > 0) {
            int chunk = (int) Math.min(64, left);
            ItemStack stack = rewards.cheque(args[1], chunk, value);
            if (left == Math.min(amount, Math.max(1, plugin.getConfig().getLong("assegni.max-consegna", 4096)))) {
                deliver(sender, target, stack, plugin.tiny("assegno " + args[1].toLowerCase(Locale.ROOT)));
            } else {
                give(target, stack);
            }
            left -= chunk;
        }
    }

    // ---------- /blockmania block <get|wand|pos1|pos2|set|replace|remove|undo> ----------

    private static final List<String> BLOCK_ACTIONS = List.of("get", "wand", "pos1", "pos2", "set", "replace", "remove", "undo");

    private String blockActions() {
        return String.join(", ", BLOCK_ACTIONS);
    }

    private void block(CommandSender sender, String[] args) {
        if (args.length < 2) {
            plugin.sendCommand(sender, "block-sub-missing", "%usage%", usage("block"), "%actions%", blockActions());
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if (!BLOCK_ACTIONS.contains(sub)) {
            plugin.sendCommand(sender, "block-sub-invalid", "%value%", args[1], "%actions%", blockActions());
            return;
        }
        if (sub.equals("get")) {
            getBlock(sender, args, 2);
            return;
        }

        // tutto il resto e' costruzione: serve il permesso e dev'essere un giocatore
        if (!sender.hasPermission("blockmania.build")) {
            plugin.noPermission(sender, "blockmania.build");
            return;
        }
        BlockEdit edit = plugin.getBlockEdit();
        switch (sub) {
            case "wand" -> {
                Player target = resolveTarget(sender, args, 2, "block");
                if (target != null) {
                    give(target, edit.createWand());
                    plugin.send(target, "wand-given");
                }
            }
            case "pos1", "pos2" -> {
                if (!(sender instanceof Player player)) {
                    plugin.sendCommand(sender, "player-only");
                    return;
                }
                edit.setPos(player, sub.equals("pos1") ? 1 : 2, player.getLocation());
            }
            case "undo" -> {
                if (!(sender instanceof Player player)) {
                    plugin.sendCommand(sender, "player-only");
                    return;
                }
                edit.undo(player);
            }
            default -> {
                if (!(sender instanceof Player player)) {
                    plugin.sendCommand(sender, "player-only");
                    return;
                }
                blockEdit(player, sub, args);
            }
        }
    }

    /** set <codice> | replace <da> <a> | remove [codice] */
    private void blockEdit(Player player, String sub, String[] args) {
        int need = sub.equals("replace") ? 2 : sub.equals("set") ? 1 : 0;
        // args: [block, sub, codice1, codice2]  quindi servono 2 + need parole
        if (args.length < 2 + need) {
            plugin.sendCommand(player, "missing-block", "%usage%", usage("block"),
                    "%max%", String.valueOf(plugin.getMaxBlock()));
            return;
        }
        Integer first = null;
        Integer second = null;
        if (need >= 1 || (sub.equals("remove") && args.length > 2)) {
            first = parseBlockCode(player, args[2]);
            if (first == null) {
                return;
            }
        }
        if (need == 2) {
            second = parseBlockCode(player, args[3]);
            if (second == null) {
                return;
            }
        }
        BlockEdit.Mode mode = switch (sub) {
            case "set" -> BlockEdit.Mode.SET;
            case "replace" -> BlockEdit.Mode.REPLACE;
            default -> BlockEdit.Mode.REMOVE;
        };
        plugin.getBlockEdit().run(player, mode, first, second);
    }

    /** Legge "3-1" oppure "3" e controlla che il blocco esista. Se no manda l'errore e ritorna null. */
    private Integer parseBlockCode(CommandSender sender, String text) {
        String t = text.toLowerCase(Locale.ROOT);
        int dash = t.indexOf('-');
        String number = dash >= 0 ? t.substring(0, dash) : t;
        int max = plugin.getMaxBlock();
        try {
            int n = Integer.parseInt(number);
            if (n >= 1 && n <= max) {
                return n;
            }
        } catch (NumberFormatException ignored) {
            // non e' un numero: errore qui sotto
        }
        plugin.sendCommand(sender, "invalid-block", "%value%", text, "%max%", String.valueOf(max));
        return null;
    }

    // ---------- /blockmania block get <N-1> [giocatore] ----------

    private void getBlock(CommandSender sender, String[] args, int codeIndex) {
        if (!sender.hasPermission("blockmania.get")) {
            plugin.noPermission(sender, "blockmania.get");
            return;
        }
        if (args.length <= codeIndex) {
            plugin.sendCommand(sender, "missing-block", "%usage%", usage("block"),
                    "%max%", String.valueOf(plugin.getMaxBlock()));
            return;
        }
        Integer number = parseBlockCode(sender, args[codeIndex]);
        if (number == null) {
            return;
        }
        Player target = resolveTarget(sender, args, codeIndex + 1, "block");
        if (target == null) {
            return;
        }
        deliver(sender, target, plugin.createBlockItem(number), "il blocco " + number + "-1");
    }

    private void deliver(CommandSender sender, Player target, ItemStack stack, String name) {
        give(target, stack, sender);
        plugin.send(target, "given", "%item%", name);
        if (!target.equals(sender)) {
            plugin.sendCommand(sender, "given-other", "%item%", name, "%player%", target.getName());
        }
    }

    // ---------- /blockmania bgtest <testo> ----------

    /** Mostra un testo nella actionbar con lo sfondo, per controllare che sia centrato. */
    private void bgTest(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.reload")) {
            plugin.noPermission(sender, "blockmania.reload");
            return;
        }
        if (!(sender instanceof Player player)) {
            plugin.sendCommand(sender, "player-only");
            return;
        }
        if (args.length > 1 && args[1].equalsIgnoreCase("debug")) {
            sender.sendMessage(plugin.getBackground().describe());
            return;
        }
        if (args.length > 1 && (args[1].equalsIgnoreCase("bar") || args[1].equalsIgnoreCase("vendita"))) {
            bgTestBar(player, args);
            return;
        }
        String text = args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : "coin 25";
        String legacy = "&f" + plugin.tiny(plugin.keyMarks(text));
        player.sendActionBar(plugin.withBackground(legacy));
    }

    /**
     * /bm bgtest bar [percento] [testo...]  oppure  /bm bgtest vendita [percento] [livello:quanti ...]
     * Mostra per 25 secondi una bossbar di prova (sfondo unico + barra) senza vendere ne' cambiare niente.
     */
    private void bgTestBar(Player player, String[] args) {
        double pr = 0.6;
        if (args.length > 2) {
            try {
                pr = Math.max(0, Math.min(100, Double.parseDouble(args[2]))) / 100.0;
            } catch (NumberFormatException ignored) {
                // percento non valido: resta 60
            }
        }
        net.kyori.adventure.text.Component title;
        if (args[1].equalsIgnoreCase("vendita")) {
            Map<Integer, Integer> groups = new java.util.TreeMap<>();
            for (int i = 3; i < args.length; i++) {
                String[] kv = args[i].split(":");
                try {
                    groups.put(Integer.parseInt(kv[0]), kv.length > 1 ? Integer.parseInt(kv[1]) : 10);
                } catch (NumberFormatException ignored) {
                    // voce non valida: la salto
                }
            }
            if (groups.isEmpty()) {
                groups.put(21, 220);
            }
            int total = groups.values().stream().mapToInt(Integer::intValue).sum();
            title = plugin.getShops().previewSale(groups, (int) Math.round(pr * total));
        } else {
            String text = args.length > 3 ? String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length))
                    : "&fx220 {icon:blocco_21} &7= &e100 {icon:coin}";
            title = plugin.bossSegmentsBar(java.util.List.of(text), pr, null, null, 182);
        }
        net.kyori.adventure.bossbar.BossBar bar = net.kyori.adventure.bossbar.BossBar.bossBar(title, (float) pr,
                net.kyori.adventure.bossbar.BossBar.Color.GREEN, net.kyori.adventure.bossbar.BossBar.Overlay.PROGRESS);
        plugin.getBars().set(player, "bgtest", bar, 70, true);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> plugin.getBars().remove(player, "bgtest"), 25 * 20L);
    }

    // ---------- /blockmania items [giocatore] ----------

    private void items(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.get")) {
            plugin.noPermission(sender, "blockmania.get");
            return;
        }
        Player target = resolveTarget(sender, args, 1, "items");
        if (target == null) {
            return;
        }
        plugin.getItemsGui().open(target);
    }

    // ---------- /blockmania shop <ammo|sell> ----------

    private void shop(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.shop.edit")) {
            plugin.noPermission(sender, "blockmania.shop.edit");
            return;
        }
        if (args.length < 2) {
            plugin.sendCommand(sender, "missing-shop", "%usage%", usage("shop"));
            return;
        }
        String type = args[1].toLowerCase(Locale.ROOT);
        if (!plugin.getShops().types().contains(type)) {
            plugin.sendCommand(sender, "invalid-shop", "%value%", args[1]);
            return;
        }
        Player target = resolveTarget(sender, args, 2, "shop");
        if (target == null) {
            return;
        }
        give(target, plugin.getShops().createShopItem(type));
        plugin.send(target, "shop-spawned", "%shop%", type);
    }

    // ---------- /blockmania ball <get|remove|see|reset> <tipo|all> [numero] [giocatore] ----------

    private void ball(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.stats")) {
            plugin.noPermission(sender, "blockmania.stats");
            return;
        }
        if (args.length < 2) {
            plugin.sendCommand(sender, "missing-action", "%usage%", usage("ball"), "%actions%", actions());
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            plugin.sendCommand(sender, "invalid-action", "%value%", args[1], "%actions%", actions());
            return;
        }

        AmmoManager ammo = plugin.getAmmo();
        String types = String.join(", ", ammo.types());
        if (args.length < 3) {
            plugin.sendCommand(sender, "missing-type", "%usage%", usage("ball"), "%types%", types);
            return;
        }
        String type = args[2].toLowerCase(Locale.ROOT);

        List<String> chosen = new ArrayList<>();
        if (type.equals("all")) {
            chosen.addAll(ammo.types());
        } else if (ammo.exists(type)) {
            chosen.add(type);
        } else {
            plugin.sendCommand(sender, "unknown-ammo", "%value%", args[2], "%types%", types);
            return;
        }

        List<Stat> stats = new ArrayList<>();
        for (String t : chosen) {
            stats.add(new Stat(t, p -> ammo.getAmmoL(p, t), (p, v) -> ammo.setAmmoStaff(p, t, v),
                    p -> Long.MAX_VALUE));
        }
        runStats(sender, action, stats, args, 3, "ball");
    }

    // ---------- /blockmania upgrade <get|remove|see|reset> <potenziamento|all> [numero] [giocatore] ----------

    private void upgrade(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.stats")) {
            plugin.noPermission(sender, "blockmania.stats");
            return;
        }
        if (args.length < 2) {
            plugin.sendCommand(sender, "missing-action", "%usage%", usage("upgrade"), "%actions%", actions());
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            plugin.sendCommand(sender, "invalid-action", "%value%", args[1], "%actions%", actions());
            return;
        }
        UpgradeManager up = plugin.getUpgrades();
        String types = String.join(", ", up.ids());
        if (args.length < 3) {
            plugin.sendCommand(sender, "missing-type", "%usage%", usage("upgrade"), "%types%", types);
            return;
        }
        String type = args[2].toLowerCase(Locale.ROOT);
        List<String> chosen = new ArrayList<>();
        if (type.equals("all")) {
            chosen.addAll(up.ids());
        } else if (up.ids().contains(type)) {
            chosen.add(type);
        } else {
            plugin.sendCommand(sender, "unknown-upgrade", "%value%", args[2], "%types%", types);
            return;
        }
        List<Stat> stats = new ArrayList<>();
        for (String id : chosen) {
            stats.add(new Stat(id, p -> up.getLevel(p, id), (p, v) -> up.setLevelAdmin(p, id, (int) Math.min(Integer.MAX_VALUE, v)),
                    p -> up.maxLevel(id)));
        }
        runStats(sender, action, stats, args, 3, "upgrade");
    }

    // ---------- /blockmania resetall [giocatore] ----------

    private void resetAll(CommandSender sender, String[] args) {
        if (!sender.hasPermission("blockmania.stats")) {
            plugin.noPermission(sender, "blockmania.stats");
            return;
        }
        Player target = resolveTarget(sender, args, 1, "resetall");
        if (target == null) {
            return;
        }
        AmmoManager ammo = plugin.getAmmo();
        for (String t : ammo.types()) {
            ammo.setAmmo(target, t, 0);
        }
        ammo.setShell(target, 0);
        ammo.setBlockCoinQuiet(target, 0);
        ammo.setCoinQuiet(target, 0);
        ammo.setMine(target, 0);
        plugin.getUpgrades().resetLevels(target);
        if (plugin.getRewards() != null) {
            plugin.getRewards().resetAll(target);
        }
        plugin.sendCommand(sender, "reset-all", "%player%", target.getName());
        if (!target.equals(sender)) {
            plugin.send(target, "reset-all", "%player%", target.getName());
        }
    }

    // ---------- /blockmania blockcoin|blockshell|coin <get|remove|see|reset> [numero] [giocatore] ----------

    private void counter(CommandSender sender, String[] args, String which) {
        if (!sender.hasPermission("blockmania.stats")) {
            plugin.noPermission(sender, "blockmania.stats");
            return;
        }
        if (args.length < 2) {
            plugin.sendCommand(sender, "missing-action", "%usage%", usage(which), "%actions%", actions());
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            plugin.sendCommand(sender, "invalid-action", "%value%", args[1], "%actions%", actions());
            return;
        }

        AmmoManager ammo = plugin.getAmmo();
        Stat stat = switch (which) {
            case "blockshell" -> new Stat("blockshell", ammo::getShellL, ammo::setShellStaff, p -> Long.MAX_VALUE);
            case "blockcoin" -> new Stat("blockcoin", ammo::getBlockCoinL, ammo::setBlockCoinStaff, p -> Long.MAX_VALUE);
            case "mine" -> new Stat("mine", ammo::getMine, (p, v) -> ammo.setMine(p, (int) Math.min(Integer.MAX_VALUE, v)), p -> Long.MAX_VALUE);
            default -> new Stat("coin", ammo::getCoinL, ammo::setCoinStaff, p -> Long.MAX_VALUE);
        };
        runStats(sender, action, List.of(stat), args, 2, which);
    }

    /**
     * Esegue get / remove / see / reset. amountIndex e' la posizione nel comando dove
     * si trova il numero. Per see e reset il numero non c'e' e li' c'e' direttamente il giocatore.
     */
    private void runStats(CommandSender sender, String action, List<Stat> stats,
                          String[] args, int amountIndex, String usageKey) {
        boolean needsAmount = action.equals("get") || action.equals("remove");
        long amount = 0;
        int playerIndex = amountIndex;
        if (needsAmount) {
            if (args.length <= amountIndex) {
                String sn = stats.isEmpty() ? "" : stats.get(0).name();
                String what = switch (sn) {
                    case "mine" -> "quante miniere";
                    case "blockshell" -> "quante blockshell";
                    case "blockcoin" -> "quanti blockcoin";
                    case "coin" -> "quanti coin";
                    default -> "quanti";
                };
                plugin.sendCommand(sender, "missing-number", "%what%", what,
                        "%verb%", action.equals("get") ? "aggiungere" : "rimuovere");
                return;
            }
            amount = parseAmount(args[amountIndex]);
            if (amount <= 0) {
                plugin.sendCommand(sender, "invalid-number", "%value%", args[amountIndex]);
                return;
            }
            playerIndex = amountIndex + 1;
        }

        Player target = resolveTarget(sender, args, playerIndex, usageKey);
        if (target == null) {
            return;
        }

        for (Stat stat : stats) {
            long current = stat.getter().applyAsLong(target);

            // see: mostra solo il valore in chat, senza cambiare niente
            if (action.equals("see")) {
                plugin.sendCommand(sender, "see",
                        "%stat%", plugin.tiny(stat.name()),
                        "%player%", target.getName(),
                        "%value%", format(stat, target, current));
                continue;
            }

            long next;
            switch (action) {
                // get = aggiunge SEMPRE tutta la quantita': il massimo vale solo dove e' un vero tetto (livelli dei potenziamenti)
                case "get" -> next = Math.min(stat.max().applyAsLong(target), AmmoManager.addSat(current, amount));
                case "remove" -> next = Math.max(0L, current - amount);
                default -> next = 0; // reset
            }
            if (next != current) {
                stat.setter().accept(target, next);
            }

            long moved = Math.abs(next - current);
            String shownName = switch (stat.name().toLowerCase(Locale.ROOT)) {
                case "blockshell" -> "BlockShell";
                case "blockcoin" -> "BlockCoin";
                case "coin" -> "Coin";
                case "mine" -> "livelli di miniera";
                case "standardball" -> "StandardBall";
                case "doubleball" -> "DoubleBall";
                case "ghostball" -> "GhostBall";
                case "explosionball" -> "ExplosionBall";
                default -> stat.name();
            };
            String valueText = format(stat, target, next);
            String toStaff;
            String toTarget;
            switch (action) {
                case "get" -> {
                    toStaff = moved >= amount
                            ? "Hai dato " + amount + " " + shownName + " a " + target.getName() + ". Ora ne ha " + valueText + "."
                            : "Hai dato solo " + moved + " " + shownName + " a " + target.getName() + " su " + amount
                            + " richiesti, perché ha raggiunto il massimo possibile. Ora ne ha " + valueText + ".";
                    toTarget = "Hai ricevuto " + moved + " " + shownName + ". Ora ne hai " + valueText + ".";
                }
                case "remove" -> {
                    toStaff = moved >= amount
                            ? "Hai tolto " + amount + " " + shownName + " a " + target.getName() + ". Ora ne ha " + valueText + "."
                            : "Hai tolto solo " + moved + " " + shownName + " a " + target.getName() + " su " + amount
                            + " richiesti, perché ne aveva solo " + current + ". Ora ne ha " + valueText + ".";
                    toTarget = "Ti sono stati tolti " + moved + " " + shownName + ". Ora ne hai " + valueText + ".";
                }
                default -> {
                    toStaff = "Hai azzerato " + shownName + " di " + target.getName() + " (prima erano " + format(stat, target, current) + ").";
                    toTarget = "Il tuo " + shownName + " è stato azzerato (prima erano " + format(stat, target, current) + ").";
                }
            }
            plugin.sendCommand(sender, "stat-done", "%text%", toStaff);
            if (!target.equals(sender)) {
                plugin.send(target, "stat-done", "%text%", toTarget);
            }
        }
    }

    /** "12" oppure, per le cose con un massimo, "3/10". */
    private String format(Stat stat, Player target, long value) {
        long max = stat.max().applyAsLong(target);
        return max >= Integer.MAX_VALUE ? String.valueOf(value) : value + "/" + max;
    }

    // ------------------------------------------------------------------
    //  Completamento con TAB (niente liste di numeri, solo un suggerimento)
    // ------------------------------------------------------------------

    private void addPlayers(List<String> result) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            result.add(p.getName());
        }
    }

    private void addNumberHint(List<String> result) {
        result.add(plugin.getConfig().getString("tab.number", "<numero>"));
    }

    /** Qualche esempio di codice blocco da suggerire con TAB (config: tab.block-codes). */
    private List<String> blockCodes() {
        List<String> codes = plugin.getConfig().getStringList("tab.block-codes");
        return codes.isEmpty() ? List.of("1-1", "2-1", "3-1") : codes;
    }

    private void blockTab(CommandSender sender, String[] args, List<String> result) {
        boolean canGet = sender.hasPermission("blockmania.get");
        boolean canBuild = sender.hasPermission("blockmania.build");
        if (args.length == 2) {
            if (canGet) {
                result.add("get");
            }
            if (canBuild) {
                result.addAll(List.of("wand", "pos1", "pos2", "set", "replace", "remove", "undo"));
            }
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "get" -> {
                if (canGet) {
                    if (args.length == 3) {
                        result.addAll(blockCodes());
                    } else if (args.length == 4) {
                        addPlayers(result);
                    }
                }
            }
            case "set", "remove" -> {
                if (canBuild && args.length == 3) {
                    result.addAll(blockCodes());
                }
            }
            case "replace" -> {
                if (canBuild && (args.length == 3 || args.length == 4)) {
                    result.addAll(blockCodes());
                }
            }
            case "wand" -> {
                if (canBuild && args.length == 3) {
                    addPlayers(result);
                }
            }
            default -> {
            }
        }
    }

    /** Il tab di /bm: solo i comandi dei giocatori. */
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> result = new ArrayList<>();
        if (args.length == 1) {
            result.addAll(List.of("help", "ricompense", "afk", "tutorial", "bossbar"));
            if (sender.hasPermission("blockmania.admin")) {
                result.add("leaderboard");
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("leaderboard")) {
            result.addAll(List.of("place", "remove", "list", "refresh"));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("bossbar") && args[1].equalsIgnoreCase("set")) {
            result.addAll(List.of("staff", "player", "default"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("bossbar")) {
            result.add("set");
            if (admin != null && admin.level(sender) > 0) {
                for (Player op : Bukkit.getOnlinePlayers()) {
                    result.add(op.getName());
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("tutorial")) {
            result.add("skip");
            result.add("staff");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("lanciapalle") && sender.hasPermission("blockmania.reload")) {
            result.add("pose");
            result.add("colori");
        } else if (args.length == 3 && args[0].equalsIgnoreCase("lanciapalle") && sender.hasPermission("blockmania.reload")) {
            result.addAll(List.of("1", "2", "3", "4", "5", "6", "7", "8", "off", "default"));
        }
        if (args.length == 1 && sender.hasPermission("blockmania.reload")) {
            result.add("lanciapalle");
        }
        if (sender.hasPermission("blockmania.admin")) {
            if (args.length == 1) {
                result.add("discord");
            } else if (args.length == 2 && args[0].equalsIgnoreCase("discord")) {
                result.addAll(List.of("test", "status"));
            }
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        result.removeIf(x -> !x.startsWith(typed));
        return result;
    }

    List<String> legacyTab(CommandSender sender, Command command, String alias, String[] args) {
        List<String> result = new ArrayList<>();
        boolean canGet = sender.hasPermission("blockmania.get");
        boolean canStats = sender.hasPermission("blockmania.stats");

        if (args.length >= 2 && (args[0].equalsIgnoreCase("ricompense") || args[0].equalsIgnoreCase("rewards"))) {
            return canStats ? plugin.getRewards().adminComplete(args) : result;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("tutorial")) {
            return plugin.getTutorial().complete(sender, java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length == 1) {
            result.add("help");
            if (sender.hasPermission("blockmania.use")) {
                result.add("ricompense");
                result.add("tutorial");
                result.add("afk");
                result.add("bossbar");
            }
            if (canGet) {
                result.add("get");
                result.add("block");
                result.add("items");
                result.add("cheque");
                result.add("conto");
                result.add("dai");
            }
            if (canStats) {
                result.add("power");
                result.add("stamina");
                result.add("ball");
                result.add("blockcoin");
                result.add("blockshell");
                result.add("coin");
                result.add("mine");
                result.add("upgrade");
                result.add("resetall");
            }
            if (sender.hasPermission("blockmania.shop.edit")) {
                result.add("shop");
            }
            if (sender.hasPermission("blockmania.limits")) {
                result.add("limits");
            }
            if (sender.hasPermission("blockmania.build")) {
                result.add("mines");
            }
            if (sender.hasPermission("blockmania.reload")) {
                result.add("bgtest");
                result.add("guidebug");
                result.add("reload");
            }
        } else {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("shop") && sender.hasPermission("blockmania.shop.edit")) {
                if (args.length == 2) {
                    result.addAll(plugin.getShops().types());
                } else if (args.length == 3) {
                    addPlayers(result);
                }
            } else if (sub.equals("get") && canGet) {
                if (args.length == 2) {
                    result.addAll(plugin.getItems().keySet());
                } else if (args.length == 3) {
                    addPlayers(result);
                }
            } else if (sub.equals("items") && canGet) {
                if (args.length == 2) {
                    addPlayers(result);
                }
            } else if (sub.equals("power") && canStats) {
                if (args.length == 2) {
                    result.addAll(List.of("give", "see", "reset", "set", "uses"));
                } else if (args.length == 3 && (args[1].equalsIgnoreCase("set") || args[1].equalsIgnoreCase("uses"))) {
                    result.addAll(List.of("1", "2", "3", "5", "10"));
                } else if (args.length == 3 || args.length == 4) {
                    addPlayers(result);
                }
            } else if (sub.equals("mines") && sender.hasPermission("blockmania.build")) {
                if (args.length == 2) {
                    result.addAll(MINES_ACTIONS);
                } else if (MINES_EDIT.contains(args[1].toLowerCase(Locale.ROOT))) {
                    String[] forward = new String[args.length];
                    forward[0] = "block";
                    System.arraycopy(args, 1, forward, 1, args.length - 1);
                    blockTab(sender, forward, result);
                } else if (args.length == 3) {
                    for (int i = 1; i <= plugin.getMineTemplates().mineCount(); i++) {
                        result.add(String.valueOf(i));
                    }
                }
            } else if (sub.equals("stamina") && canStats) {
                if (args.length == 2) {
                    result.addAll(List.of("see", "refill", "empty", "set", "infinite", "locked", "normal"));
                } else if (args.length == 3 && !args[1].equalsIgnoreCase("set")) {
                    addPlayers(result);
                } else if (args.length == 3) {
                    result.addAll(List.of("0", "25", "50", "75", "100"));
                } else if (args.length == 4 && args[1].equalsIgnoreCase("set")) {
                    addPlayers(result);
                }
            } else if (sub.equals("limits") && sender.hasPermission("blockmania.limits")) {
                if (args.length == 2) {
                    result.addAll(List.of("on", "off", "see"));
                } else if (args.length == 3) {
                    addPlayers(result);
                }
            } else if (sub.equals("block")) {
                blockTab(sender, args, result);
            } else if ((sub.equals("conto") || sub.equals("dai")) && canGet) {
                result.addAll(plugin.getChiaviBuoni().adminComplete(args));
            } else if ((sub.equals("cheque") || sub.equals("assegno")) && canGet) {
                if (args.length == 2) {
                    result.addAll(plugin.getRewards().chequeTypes());
                } else if (args.length == 3) {
                    addNumberHint(result);
                } else if (args.length == 4) {
                    addPlayers(result);
                }
            } else if (sub.equals("getblock") && canGet) {
                if (args.length == 3) {
                    result.addAll(blockCodes());
                } else if (args.length == 4) {
                    addPlayers(result);
                }
            } else if (sub.equals("ball") && canStats) {
                if (args.length == 2) {
                    result.addAll(ACTIONS);
                } else if (args.length == 3) {
                    result.addAll(plugin.getAmmo().types());
                    result.add("all");
                } else {
                    boolean amount = args[1].equalsIgnoreCase("get") || args[1].equalsIgnoreCase("remove");
                    if (amount && args.length == 4) {
                        addNumberHint(result);
                    } else if (args.length == (amount ? 5 : 4)) {
                        addPlayers(result);
                    }
                }
            } else if (sub.equals("upgrade") && canStats) {
                if (args.length == 2) {
                    result.addAll(ACTIONS);
                } else if (args.length == 3) {
                    result.addAll(plugin.getUpgrades().ids());
                    result.add("all");
                } else {
                    boolean amount = args[1].equalsIgnoreCase("get") || args[1].equalsIgnoreCase("remove");
                    if (amount && args.length == 4) {
                        addNumberHint(result);
                    } else if (args.length == (amount ? 5 : 4)) {
                        addPlayers(result);
                    }
                }
            } else if (sub.equals("resetall") && canStats) {
                if (args.length == 2) {
                    addPlayers(result);
                }
            } else if ((sub.equals("blockcoin") || sub.equals("blockshell") || sub.equals("coin") || sub.equals("mine")) && canStats) {
                if (args.length == 2) {
                    result.addAll(ACTIONS);
                } else {
                    boolean amount = args[1].equalsIgnoreCase("get") || args[1].equalsIgnoreCase("remove");
                    if (amount && args.length == 3) {
                        addNumberHint(result);
                    } else if (args.length == (amount ? 4 : 3)) {
                        addPlayers(result);
                    }
                }
            }
        }

        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        result.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(typed));
        return result;
    }
}
