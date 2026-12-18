package it.blockmania.discord;

import it.blockmania.BlockMania;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.interactions.components.selections.SelectOption;
import net.dv8tion.jda.api.interactions.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.interactions.components.text.TextInput;
import net.dv8tion.jda.api.interactions.components.text.TextInputStyle;
import net.dv8tion.jda.api.interactions.modals.Modal;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.ChunkingFilter;
import net.dv8tion.jda.api.utils.MemberCachePolicy;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Bot Discord per l'assistenza vocale.
 *
 * Regole di thread: tutto lo stato (coda, assistenze, voti) si tocca SOLO dal thread "BlockMania-Discord"
 * (l'executor {@link #exec}). Gli eventi di JDA arrivano su altri thread e passano da {@link #run(Runnable)}.
 * Le chiamate REST usano sempre queue() (mai complete()), il thread principale di Minecraft non aspetta mai Discord.
 * Il token non viene mai scritto nei log.
 */
public final class DiscordBot {

    private static final String NON_TUA = "Non hai questa assistenza.";
    private static final Consumer<Throwable> IGNORE = t -> { };

    private final BlockMania plugin;
    private final File dataFile;
    private DiscordConfig cfg;
    private Set<String> staffLower = new HashSet<>();

    private volatile ScheduledExecutorService exec;
    private volatile ExecutorService io;
    private volatile JDA jda;
    private volatile boolean stopping;
    private volatile boolean ready;

    // stato: solo thread "BlockMania-Discord"
    private volatile DiscordStore st = new DiscordStore();
    private volatile String guildId;
    private boolean panelBusy;
    private String lastPanelDigest;
    private boolean saveScheduled;
    private final Set<String> warned = new HashSet<>();
    private final Map<String, Long> lastReminder = new HashMap<>();

    public DiscordBot(BlockMania plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "discord-data.yml");
    }

    // ================================================================== API pubblica

    /** true se il bot e' collegato a Discord e pronto. */
    public boolean isReady() {
        return ready;
    }

    /** Tutte le valutazioni delle assistenze vocali gia' votate (copia, dalla piu' vecchia alla piu' nuova). */
    public List<Valutazione> valutazioni() {
        return List.copyOf(st.valutazioni);
    }

    /** Numero di valutazioni ricevute da chi ha chiuso (nome visualizzato su Discord, senza distinguere maiuscole). */
    public int numeroValutazioni(String staffNick) {
        int n = 0;
        for (Valutazione v : st.valutazioni) {
            if (v.staff().equalsIgnoreCase(staffNick)) {
                n++;
            }
        }
        return n;
    }

    /** Media delle stelle di chi ha chiuso, oppure -1 se non ha valutazioni. */
    public double mediaStelle(String staffNick) {
        int n = 0;
        int sum = 0;
        for (Valutazione v : st.valutazioni) {
            if (v.staff().equalsIgnoreCase(staffNick)) {
                n++;
                sum += v.stelle();
            }
        }
        return n == 0 ? -1 : (double) sum / n;
    }

    /**
     * Punto di aggancio per le statistiche staff: chiamato (dal thread del bot, NON dal thread principale) quando
     * un player vota un'assistenza vocale. staffNick e' il nome visualizzato su Discord di chi ha chiuso.
     *
     * TODO: Tickets/StaffStats registrano le stelle per UUID Minecraft, ma non esiste ancora un collegamento
     * affidabile nick Discord -> account Minecraft (e non lo inventiamo). Quando ci sara', qui basta cercare
     * l'UUID dello staffer e aggiungere il voto a StaffStats (categoria VOICE), passando dal thread principale
     * con Bukkit.getScheduler().runTask(...). Per ora la valutazione resta in discord-data.yml e si legge con
     * valutazioni() / mediaStelle().
     */
    public void onAssistenzaVotata(String staffNick, int stelle) {
        plugin.getLogger().info("Discord: assistenza votata, " + staffNick + " ha ricevuto " + stelle + " stelle");
    }

    // ================================================================== avvio e spegnimento

    /** Legge discord.yml e, se attivo, avvia il bot in modo asincrono. Se spento o senza token non fa niente. */
    public void start() {
        cfg = DiscordConfig.load(plugin);
        if (!cfg.enabled || cfg.token.isEmpty()) {
            return;
        }
        for (String r : cfg.staffRoles) {
            staffLower.add(r.toLowerCase(Locale.ROOT));
        }
        exec = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "BlockMania-Discord");
            t.setDaemon(true);
            return t;
        });
        io = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "BlockMania-Discord-IO");
            t.setDaemon(true);
            return t;
        });
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::connect);
    }

    private void connect() {
        try {
            st = DiscordStore.load(dataFile);
            JDA j = JDABuilder.createLight(cfg.token, EnumSet.of(GatewayIntent.GUILD_MEMBERS, GatewayIntent.GUILD_VOICE_STATES))
                    .enableCache(CacheFlag.VOICE_STATE)
                    .setMemberCachePolicy(MemberCachePolicy.ALL)
                    .setChunkingFilter(ChunkingFilter.ALL)
                    .setEnableShutdownHook(false)
                    .addEventListeners(new Listener())
                    .build();
            jda = j;
            j.awaitReady();
            if (stopping) {
                j.shutdown();
                return;
            }
            run(this::afterReady);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            if (stopping) {
                return;
            }
            if (e.getClass().getSimpleName().equals("InvalidTokenException")) {
                plugin.getLogger().warning("Discord: il token in discord.yml non e' valido, il bot non parte.");
            } else {
                plugin.getLogger().warning("Discord: avvio non riuscito (" + e.getClass().getSimpleName() + ")");
            }
        }
    }

    /** Spegnimento pulito: ripristina i soprannomi, salva, chiude JDA. Da chiamare in onDisable. */
    public void stop() {
        stopping = true;
        ready = false;
        ScheduledExecutorService ex = exec;
        if (ex == null) {
            return;
        }
        try {
            ex.submit(this::shutdownTask).get(5, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // si chiude lo stesso
        }
        ex.shutdownNow();
        ExecutorService i = io;
        if (i != null) {
            i.shutdown();
            try {
                i.awaitTermination(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        JDA j = jda;
        if (j != null) {
            j.shutdown();
            long end = System.currentTimeMillis() + 3000;
            try {
                while (j.getStatus() != JDA.Status.SHUTDOWN && System.currentTimeMillis() < end) {
                    Thread.sleep(100);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (j.getStatus() != JDA.Status.SHUTDOWN) {
                j.shutdownNow();
            }
        }
    }

    private void shutdownTask() {
        Guild g = guild();
        for (Waiter w : st.coda.values()) {
            if (g != null && !w.fake) {
                Member m = g.getMemberById(w.id);
                if (m != null) {
                    restoreNick(w, m);
                }
            }
        }
        writeNow(st.toYaml());
    }

    private void afterReady() {
        JDA j = jda;
        if (j == null || stopping) {
            return;
        }
        Guild g = null;
        for (Guild x : j.getGuilds()) {
            if (cfg.server.isBlank() || x.getName().equalsIgnoreCase(cfg.server)) {
                g = x;
                break;
            }
        }
        if (g == null) {
            plugin.getLogger().warning("Discord: il bot non si trova nel server indicato (o in nessun server).");
            return;
        }
        guildId = g.getId();
        warnMissing(g);
        reconcile(g);
        ScheduledExecutorService ex = exec;
        ex.scheduleWithFixedDelay(safe(this::tickPanel), 2, cfg.panelSec, TimeUnit.SECONDS);
        ex.scheduleWithFixedDelay(safe(this::tickCards), 4, cfg.cardSec, TimeUnit.SECONDS);
        ex.scheduleWithFixedDelay(safe(this::tickNick), 6, cfg.nickSec, TimeUnit.SECONDS);
        ready = true;
        plugin.getLogger().info("Discord: bot collegato (" + st.coda.size() + " in coda, "
                + st.assistenze.size() + " assistenze nei dati)");
    }

    private void warnMissing(Guild g) {
        if (attesaCh(g) == null) {
            warnOnce("ch-attesa", "canale vocale '" + cfg.chAttesa + "' non trovato");
        }
        if (textChannel(cfg.chPannello) == null) {
            warnOnce("ch-pannello", "canale '" + cfg.chPannello + "' non trovato");
        }
        if (textChannel(cfg.chStorico) == null) {
            warnOnce("ch-storico", "canale '" + cfg.chStorico + "' non trovato");
        }
        if (categoria(g) == null) {
            warnOnce("cat", "categoria '" + cfg.catStanze + "' non trovata");
        }
        if (inAttesaRole(g) == null) {
            warnOnce("ruolo-attesa", "ruolo '" + cfg.ruoloInAttesa + "' non trovato");
        }
    }

    /** Dopo un riavvio: allinea la coda con chi e' davvero nella vocale d'attesa. */
    private void reconcile(Guild g) {
        VoiceChannel wait = attesaCh(g);
        for (Waiter w : new ArrayList<>(st.coda.values())) {
            if (w.fake) {
                continue;
            }
            Member m = g.getMemberById(w.id);
            if (m == null || wait == null || !inChannel(m, wait.getId())) {
                removeWaiter(w.id, true);
            }
        }
        if (wait != null) {
            for (Member m : new ArrayList<>(wait.getMembers())) {
                onJoinWait(g, m);
            }
        }
        for (Assistenza a : st.assistenze.values()) {
            if (a.chiusa && a.votoInSospeso && a.fake) {
                scheduleFakeVote(a);
            }
        }
        requestSave();
    }

    // ================================================================== utilita' di base

    private Runnable safe(Runnable r) {
        return () -> {
            try {
                r.run();
            } catch (Throwable t) {
                plugin.getLogger().warning("Discord: errore interno (" + t.getClass().getSimpleName() + ": " + t.getMessage() + ")");
            }
        };
    }

    private void run(Runnable r) {
        ScheduledExecutorService ex = exec;
        if (ex == null || ex.isShutdown()) {
            return;
        }
        try {
            ex.execute(safe(r));
        } catch (RuntimeException ignored) {
            // spento nel frattempo
        }
    }

    /** Esegue sul thread del bot e aspetta poco il risultato (serve per rispondere entro 3 secondi a Discord). */
    private <T> T onExec(Callable<T> c, T fallback) {
        ScheduledExecutorService ex = exec;
        if (ex == null || ex.isShutdown()) {
            return fallback;
        }
        try {
            return ex.submit(c).get(2500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private void warnOnce(String key, String msg) {
        if (warned.add(key)) {
            plugin.getLogger().warning("Discord: " + msg);
        }
    }

    private Consumer<Throwable> fail(String what) {
        return t -> run(() -> warnOnce("f-" + what, what + " non riuscito (" + t.getMessage() + ")"));
    }

    private static boolean isUnknownMessage(Throwable t) {
        return t instanceof ErrorResponseException ex && ex.getErrorResponse() == ErrorResponse.UNKNOWN_MESSAGE;
    }

    private Guild guild() {
        JDA j = jda;
        return j == null || guildId == null ? null : j.getGuildById(guildId);
    }

    private VoiceChannel attesaCh(Guild g) {
        List<VoiceChannel> l = g.getVoiceChannelsByName(cfg.chAttesa, true);
        return l.isEmpty() ? null : l.get(0);
    }

    private TextChannel textChannel(String name) {
        Guild g = guild();
        if (g == null) {
            return null;
        }
        List<TextChannel> l = g.getTextChannelsByName(name, true);
        return l.isEmpty() ? null : l.get(0);
    }

    private Category categoria(Guild g) {
        List<Category> l = g.getCategoriesByName(cfg.catStanze, true);
        return l.isEmpty() ? null : l.get(0);
    }

    private Role inAttesaRole(Guild g) {
        List<Role> l = g.getRolesByName(cfg.ruoloInAttesa, true);
        return l.isEmpty() ? null : l.get(0);
    }

    private boolean isStaff(Member m) {
        if (m == null) {
            return false;
        }
        for (Role r : m.getRoles()) {
            if (staffLower.contains(r.getName().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean inChannel(Member m, String channelId) {
        var vs = m.getVoiceState();
        return vs != null && vs.inAudioChannel() && vs.getChannel() != null && channelId.equals(vs.getChannel().getId());
    }

    // ================================================================== salvataggio

    private void requestSave() {
        if (saveScheduled) {
            return;
        }
        ScheduledExecutorService ex = exec;
        if (ex == null || ex.isShutdown()) {
            return;
        }
        saveScheduled = true;
        try {
            ex.schedule(safe(() -> {
                saveScheduled = false;
                String yaml = st.toYaml();
                ExecutorService i = io;
                if (i != null && !i.isShutdown()) {
                    i.execute(() -> writeNow(yaml));
                }
            }), 2, TimeUnit.SECONDS);
        } catch (RuntimeException e) {
            saveScheduled = false;
        }
    }

    private void writeNow(String yaml) {
        synchronized (dataFile) {
            try {
                plugin.getDataFolder().mkdirs();
                File tmp = new File(plugin.getDataFolder(), "discord-data.yml.tmp");
                Files.writeString(tmp.toPath(), yaml, StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                plugin.getLogger().severe("Discord: non riesco a salvare discord-data.yml: " + e.getMessage());
            }
        }
    }

    // ================================================================== coda d'attesa

    private void onVoice(Member m, String leftId, String joinedId) {
        Guild g = guild();
        if (g == null || m == null) {
            return;
        }
        VoiceChannel wait = attesaCh(g);
        String waitId = wait == null ? null : wait.getId();
        if (leftId != null) {
            if (leftId.equals(waitId)) {
                removeWaiter(m.getId(), true);
            }
            onLeaveRoom(leftId);
        }
        if (joinedId != null) {
            if (joinedId.equals(waitId)) {
                onJoinWait(g, m);
            } else {
                onJoinRoom(m, joinedId);
            }
        }
    }

    private void onJoinWait(Guild g, Member m) {
        if (m.getUser().isBot() || isStaff(m) || st.coda.containsKey(m.getId())) {
            return;
        }
        Integer pend = st.votiInSospeso.get(m.getId());
        Assistenza a = pend == null ? null : st.assistenze.get(pend);
        if (pend != null && (a == null || a.stelle > 0 || !a.votoInSospeso)) {
            st.votiInSospeso.remove(m.getId());   // voto gia' dato o assistenza sparita
            a = null;
        }
        if (cfg.votoObbligatorio && a != null) {
            g.kickVoiceMember(m).queue(null, fail("disconnessione di chi deve votare"));
            long now = System.currentTimeMillis();
            Long last = lastReminder.get(m.getId());
            if (last == null || now - last > 20_000) {
                lastReminder.put(m.getId(), now);
                sendVoteRequest(a, true);
            }
            return;
        }
        Waiter w = new Waiter(m.getId(), DiscordUi.stripTimer(m.getEffectiveName()), false, System.currentTimeMillis());
        w.origNick = m.getNickname() == null ? null : DiscordUi.stripTimer(m.getNickname());
        w.baseName = w.name;
        st.coda.put(w.id, w);
        Role r = inAttesaRole(g);
        if (r != null) {
            w.roleAdded = true;
            g.addRoleToMember(m, r).queue(null, fail("ruolo '" + cfg.ruoloInAttesa + "'"));
        }
        updateNick(w);
        requestSave();
    }

    /** Toglie dalla coda; se restore e' true rimette il soprannome originale. Il ruolo "In attesa" si toglie sempre. */
    private void removeWaiter(String id, boolean restore) {
        Waiter w = st.coda.remove(id);
        if (w == null) {
            return;
        }
        Guild g = guild();
        if (g != null && !w.fake) {
            Member m = g.getMemberById(w.id);
            if (m != null) {
                if (restore) {
                    restoreNick(w, m);
                }
                Role r = inAttesaRole(g);
                if (r != null && w.roleAdded) {
                    g.removeRoleFromMember(m, r).queue(null, IGNORE);
                }
            }
        }
        requestSave();
    }

    private void updateNick(Waiter w) {
        Guild g = guild();
        if (g == null || w.fake || w.nickBlocked) {
            return;
        }
        Member m = g.getMemberById(w.id);
        if (m == null) {
            return;
        }
        Member self = g.getSelfMember();
        if (!self.hasPermission(Permission.NICKNAME_MANAGE) || !self.canInteract(m)) {
            w.nickBlocked = true;
            warnOnce("nick-" + w.id, "non posso cambiare il soprannome di " + w.name
                    + " (permessi o gerarchia: succede con admin e proprietario)");
            return;
        }
        String nick = DiscordUi.nickWithTimer(w.baseName, DiscordUi.mmss(System.currentTimeMillis() - w.joinedAt));
        if (nick.equals(w.lastNick)) {
            return;
        }
        w.lastNick = nick;
        w.nickChanged = true;
        m.modifyNickname(nick).queue(null, t -> run(() -> {
            w.nickBlocked = true;
            w.nickChanged = false;
            warnOnce("nick-" + w.id, "non riesco a cambiare il soprannome di " + w.name + " (" + t.getMessage() + ")");
        }));
    }

    private void restoreNick(Waiter w, Member m) {
        if (!w.nickChanged || w.nickBlocked) {
            return;
        }
        w.nickChanged = false;
        w.lastNick = null;
        Member self = m.getGuild().getSelfMember();
        if (!self.hasPermission(Permission.NICKNAME_MANAGE) || !self.canInteract(m)) {
            return;
        }
        m.modifyNickname(w.origNick).queue(null, IGNORE);   // null = nessun soprannome
    }

    private void tickNick() {
        Guild g = guild();
        if (g == null) {
            return;
        }
        VoiceChannel wait = attesaCh(g);
        for (Waiter w : new ArrayList<>(st.coda.values())) {
            if (w.fake || w.taking) {
                continue;
            }
            Member m = g.getMemberById(w.id);
            if (m == null) {
                removeWaiter(w.id, false);
            } else if (wait == null || !inChannel(m, wait.getId())) {
                removeWaiter(w.id, true);
            } else {
                updateNick(w);
            }
        }
    }

    // ================================================================== pannello

    private List<Waiter> codaOrdinata() {
        List<Waiter> l = new ArrayList<>(st.coda.values());
        l.sort(Comparator.comparingLong(w -> w.joinedAt));
        return l;
    }

    private List<ActionRow> panelRows() {
        return List.of(ActionRow.of(
                Button.success("as:next", "Passa al prossimo"),
                Button.secondary("as:tag", "Tagga staff"),
                Button.secondary("as:pass", "Passa a un collega"),
                Button.danger("as:close", "Chiudi")));
    }

    private void tickPanel() {
        Guild g = guild();
        TextChannel ch = textChannel(cfg.chPannello);
        if (g == null || ch == null || panelBusy) {
            return;
        }
        long now = System.currentTimeMillis();
        MessageEmbed emb = DiscordUi.panel(cfg, codaOrdinata(), st.assistenze.values(), now);
        String digest = emb.toData().toString();
        if (st.panelMsgId == null) {
            panelBusy = true;
            // non ricreo il pannello a ogni avvio: cerco prima il messaggio del bot
            ch.getHistory().retrievePast(50).queue(list -> run(() -> {
                String mine = null;
                for (var msg : list) {
                    if (msg.getAuthor().getId().equals(jda.getSelfUser().getId()) && !msg.getEmbeds().isEmpty()) {
                        String t = msg.getEmbeds().get(0).getTitle();
                        if (t != null && t.startsWith("Coda assistenza")) {
                            mine = msg.getId();
                            break;
                        }
                    }
                }
                if (mine != null) {
                    st.panelMsgId = mine;
                    lastPanelDigest = null;
                    panelBusy = false;
                    requestSave();
                } else {
                    sendPanel(ch, emb, digest);
                }
            }), t -> run(() -> sendPanel(ch, emb, digest)));
            return;
        }
        if (digest.equals(lastPanelDigest)) {
            return;
        }
        lastPanelDigest = digest;
        ch.editMessageById(st.panelMsgId, new MessageEditBuilder().setEmbeds(emb).setComponents(panelRows()).build())
                .queue(null, t -> run(() -> {
                    lastPanelDigest = null;
                    if (isUnknownMessage(t)) {
                        st.panelMsgId = null;   // cancellato a mano: al prossimo giro lo ricreo
                    }
                }));
    }

    private void sendPanel(TextChannel ch, MessageEmbed emb, String digest) {
        ch.sendMessage(new MessageCreateBuilder().setEmbeds(emb).setComponents(panelRows()).build()).queue(m -> run(() -> {
            st.panelMsgId = m.getId();
            lastPanelDigest = digest;
            panelBusy = false;
            requestSave();
        }), t -> run(() -> {
            panelBusy = false;
            warnOnce("panel-send", "non riesco a scrivere nel pannello (" + t.getMessage() + ")");
        }));
    }

    // ================================================================== presa in carico

    /** "Passa al prossimo": prende chi aspetta da piu' tempo. Gira sul thread del bot. */
    private void next(Member staffer, InteractionHook hook) {
        Guild g = guild();
        if (g == null) {
            hook.editOriginal("Il bot non e' ancora pronto, riprova tra poco.").queue(null, IGNORE);
            return;
        }
        Waiter w = null;
        for (Waiter x : st.coda.values()) {
            if (!x.taking && (w == null || x.joinedAt < w.joinedAt)) {
                w = x;
            }
        }
        if (w == null) {
            hook.editOriginal("Nessuno in coda.").queue(null, IGNORE);
            return;
        }
        Category cat = categoria(g);
        if (cat == null) {
            hook.editOriginal("Non trovo la categoria '" + cfg.catStanze + "'.").queue(null, IGNORE);
            return;
        }
        Member pm = w.fake ? null : g.getMemberById(w.id);
        if (!w.fake && pm == null) {
            removeWaiter(w.id, false);
            hook.editOriginal("Il player e' uscito dal server, riprova.").queue(null, IGNORE);
            return;
        }
        final Waiter taken = w;
        taken.taking = true;
        EnumSet<Permission> allow = EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT, Permission.VOICE_SPEAK);
        EnumSet<Permission> none = EnumSet.noneOf(Permission.class);
        var action = g.createVoiceChannel(DiscordUi.roomName(cfg.prefissoStanza, taken.name), cat)
                .addPermissionOverride(g.getPublicRole(), none, EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT))
                .addPermissionOverride(g.getSelfMember(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT), none)
                .addPermissionOverride(staffer, allow, none);
        if (pm != null) {
            action = action.addPermissionOverride(pm, allow, none);
        }
        action.queue(room -> run(() -> startAssistance(taken, staffer, room, hook)), t -> run(() -> {
            taken.taking = false;
            hook.editOriginal("Non riesco a creare la stanza: " + t.getMessage()).queue(null, IGNORE);
        }));
    }

    private void startAssistance(Waiter w, Member staffer, VoiceChannel room, InteractionHook hook) {
        Guild g = guild();
        long now = System.currentTimeMillis();
        Assistenza a = new Assistenza(st.nextId++);
        a.playerId = w.id;
        a.playerName = w.name;
        a.fake = w.fake;
        a.respId = staffer.getId();
        a.respName = staffer.getEffectiveName();
        a.iniziataDa = a.respName;
        a.attesaDal = w.joinedAt;
        a.inizio = now;
        a.roomId = room.getId();
        a.storico.add(new Assistenza.Riga(now, a.respName + " ha preso in carico (attesa " + DiscordUi.mmss(now - w.joinedAt) + ")"));
        st.assistenze.put(a.id, a);
        removeWaiter(w.id, true);   // soprannome originale e via il ruolo "In attesa"
        if (g != null && !w.fake) {
            Member pm = g.getMemberById(w.id);
            if (pm != null) {
                moveIfConnected(g, pm, room);
            }
        }
        boolean stafferInVoice = g != null && staffer.getVoiceState() != null && staffer.getVoiceState().inAudioChannel();
        if (g != null) {
            moveIfConnected(g, staffer, room);
        }
        refreshCard(a);
        requestSave();
        hook.editOriginal("Hai preso in carico " + a.playerName + ". Stanza: " + room.getAsMention()
                + (stafferInVoice ? "" : " (non sei in vocale: entra tu nella stanza)")
                + (w.fake ? " [player finto: nessuno viene spostato]" : "")).queue(null, IGNORE);
    }

    private void moveIfConnected(Guild g, Member m, VoiceChannel room) {
        var vs = m.getVoiceState();
        if (vs != null && vs.inAudioChannel()) {
            g.moveVoiceMember(m, room).queue(null, fail("spostamento in stanza"));
        }
    }

    // ================================================================== azioni sulle assistenze

    private Assistenza resolve(String sidOrNull, String userId) {
        if (sidOrNull != null) {
            try {
                Assistenza a = st.assistenze.get(Integer.parseInt(sidOrNull));
                return a != null && !a.chiusa && userId.equals(a.respId) ? a : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        Assistenza best = null;
        for (Assistenza a : st.assistenze.values()) {
            if (!a.chiusa && userId.equals(a.respId) && (best == null || a.inizio > best.inizio)) {
                best = a;
            }
        }
        return best;
    }

    private record MenuRes(String msg, StringSelectMenu menu, int sid) {}

    private MenuRes buildMenu(String action, String sid, Member clicker) {
        Assistenza a = resolve(sid, clicker.getId());
        if (a == null) {
            return new MenuRes(NON_TUA, null, 0);
        }
        Guild g = guild();
        if (g == null) {
            return new MenuRes("Il bot non e' ancora pronto.", null, 0);
        }
        List<Member> cand = new ArrayList<>();
        for (Member m : g.getMembers()) {
            if (!m.getUser().isBot() && isStaff(m) && !m.getId().equals(a.respId)
                    && (action.equals("pass") || !a.aiutanti.containsKey(m.getId()))) {
                cand.add(m);
            }
        }
        cand.sort(Comparator.comparing(m -> m.getEffectiveName().toLowerCase(Locale.ROOT)));
        List<SelectOption> opts = new ArrayList<>();
        for (Member m : cand) {
            if (opts.size() >= 25) {
                break;
            }
            String label = m.getEffectiveName();
            opts.add(SelectOption.of(label.length() > 100 ? label.substring(0, 100) : label, m.getId()));
        }
        if (opts.isEmpty()) {
            return new MenuRes("Non c'e' nessun altro staffer da scegliere.", null, a.id);
        }
        String id = (action.equals("tag") ? "as:tagsel:" : "as:passsel:") + a.id;
        StringSelectMenu menu = StringSelectMenu.create(id)
                .setPlaceholder(action.equals("tag") ? "Chi vuoi taggare?" : "A chi passi l'assistenza?")
                .addOptions(opts)
                .build();
        return new MenuRes(null, menu, a.id);
    }

    private void grantRoom(Guild g, Assistenza a, Member t) {
        VoiceChannel room = a.roomId == null ? null : g.getVoiceChannelById(a.roomId);
        if (room != null) {
            room.upsertPermissionOverride(t)
                    .grant(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT, Permission.VOICE_SPEAK)
                    .queue(null, fail("permessi della stanza"));
        }
    }

    private void waitEntry(Assistenza a, Member t, long now) {
        if (a.roomId != null && !inChannel(t, a.roomId)) {
            a.inAttesaDiEntrare.put(t.getId(), now);
        }
    }

    private String doTag(String sid, String userId, String targetId) {
        Assistenza a = resolve(sid, userId);
        if (a == null) {
            return NON_TUA;
        }
        Guild g = guild();
        Member t = g == null ? null : g.getMemberById(targetId);
        if (t == null || t.getUser().isBot() || !isStaff(t)) {
            return "Quella persona non e' dello staff.";
        }
        if (t.getId().equals(a.respId)) {
            return "E' gia' il responsabile.";
        }
        if (a.aiutanti.containsKey(t.getId())) {
            return "E' gia' stato taggato.";
        }
        long now = System.currentTimeMillis();
        String nome = t.getEffectiveName();
        grantRoom(g, a, t);
        a.aiutanti.put(t.getId(), nome);
        a.collaboratori.add(nome);
        waitEntry(a, t, now);
        a.storico.add(new Assistenza.Riga(now, a.respName + " ha taggato " + nome + " (dopo " + DiscordUi.mmss(now - a.inizio) + ")"));
        ping(a, t, a.respName + " ti ha taggato per aiutare con l'assistenza di " + a.playerName);
        refreshCard(a);
        requestSave();
        return "Hai taggato " + nome + ". Chi e' taggato aiuta: non puo' chiudere e non riceve le stelle.";
    }

    private String doPass(String sid, String userId, String targetId) {
        Assistenza a = resolve(sid, userId);
        if (a == null) {
            return NON_TUA;
        }
        Guild g = guild();
        Member t = g == null ? null : g.getMemberById(targetId);
        if (t == null || t.getUser().isBot() || !isStaff(t)) {
            return "Quella persona non e' dello staff.";
        }
        if (t.getId().equals(a.respId)) {
            return "E' gia' il responsabile.";
        }
        long now = System.currentTimeMillis();
        String nome = t.getEffectiveName();
        String vecchioId = a.respId;
        String vecchio = a.respName;
        grantRoom(g, a, t);
        a.aiutanti.remove(t.getId());
        a.inAttesaDiEntrare.remove(t.getId());
        a.aiutanti.put(vecchioId, vecchio);   // chi passa resta con l'accesso alla stanza, ma solo come aiuto
        a.collaboratori.add(vecchio);
        a.respId = t.getId();
        a.respName = nome;
        waitEntry(a, t, now);
        a.storico.add(new Assistenza.Riga(now, vecchio + " ha passato a " + nome + " (dopo " + DiscordUi.mmss(now - a.inizio) + ")"));
        ping(a, t, vecchio + " ti ha passato l'assistenza di " + a.playerName);
        refreshCard(a);
        requestSave();
        return "Assistenza passata a " + nome + ": da ora solo lui puo' chiuderla.";
    }

    /** Menzione nello storico (il messaggio sparisce dopo 2 minuti, la menzione resta nella scheda). */
    private void ping(Assistenza a, Member t, String text) {
        TextChannel sc = textChannel(cfg.chStorico);
        if (sc == null) {
            return;
        }
        String room = a.roomId == null ? "" : " Entra in <#" + a.roomId + ">.";
        sc.sendMessage(t.getAsMention() + " " + text + "." + room)
                .queue(m -> m.delete().queueAfter(2, TimeUnit.MINUTES, null, IGNORE), fail("menzione nello storico"));
    }

    private void onJoinRoom(Member m, String channelId) {
        for (Assistenza a : st.assistenze.values()) {
            if (!a.chiusa && channelId.equals(a.roomId)) {
                Long tag = a.inAttesaDiEntrare.remove(m.getId());
                if (tag != null) {
                    long now = System.currentTimeMillis();
                    a.storico.add(new Assistenza.Riga(now, m.getEffectiveName() + " e' entrato (risposto in "
                            + DiscordUi.mmss(now - tag) + ")"));
                    refreshCard(a);
                    requestSave();
                }
                return;
            }
        }
    }

    private void onLeaveRoom(String channelId) {
        for (Assistenza a : st.assistenze.values()) {
            if (a.chiusa && !a.stanzaEliminata && channelId.equals(a.roomId)) {
                maybeDeleteRoom(a);
            }
        }
    }

    private String doReparto(String sid, String userId, String reparto, String motivo) {
        Assistenza a = resolve(sid, userId);
        if (a == null) {
            return NON_TUA;
        }
        long now = System.currentTimeMillis();
        a.reparto = reparto.isBlank() ? "da indicare" : reparto.trim();
        a.motivo = motivo.isBlank() ? "da indicare" : motivo.trim();
        a.storico.add(new Assistenza.Riga(now, a.respName + " ha indicato il reparto: " + a.reparto
                + " (dopo " + DiscordUi.mmss(now - a.inizio) + ")"));
        refreshCard(a);
        requestSave();
        return "Reparto e motivo aggiornati.";
    }

    private String doClose(String sid, String userId) {
        Assistenza a = resolve(sid, userId);
        if (a == null) {
            return NON_TUA;
        }
        long now = System.currentTimeMillis();
        a.chiusa = true;
        a.chiusaAlle = now;
        a.chiusaDaId = a.respId;
        a.chiusaDaNome = a.respName;
        a.eliminaStanzaAlle = now + cfg.closeRoomSec * 1000L;
        a.inAttesaDiEntrare.clear();
        a.storico.add(new Assistenza.Riga(now, a.respName + " ha chiuso (durata totale " + DiscordUi.mmss(now - a.inizio) + ")"));
        Guild g = guild();
        if (g != null && !a.fake) {
            Member pm = g.getMemberById(a.playerId);
            if (pm != null && a.roomId != null && inChannel(pm, a.roomId)) {
                g.kickVoiceMember(pm).queue(null, fail("uscita del player dalla stanza"));
            }
        }
        a.votoInSospeso = true;
        st.votiInSospeso.put(a.playerId, a.id);
        if (a.fake) {
            scheduleFakeVote(a);
        } else {
            sendVoteRequest(a, false);
        }
        refreshCard(a);
        requestSave();
        return "Assistenza chiusa (durata " + DiscordUi.mmss(now - a.inizio) + "). Il player ricevera' la richiesta di voto.";
    }

    private void maybeDeleteRoom(Assistenza a) {
        Guild g = guild();
        if (g == null || a.roomId == null || a.stanzaEliminata) {
            return;
        }
        VoiceChannel ch = g.getVoiceChannelById(a.roomId);
        if (ch == null) {
            a.stanzaEliminata = true;
            requestSave();
            return;
        }
        if (ch.getMembers().isEmpty() || System.currentTimeMillis() >= a.eliminaStanzaAlle) {
            a.stanzaEliminata = true;
            ch.delete().queue(null, t -> run(() -> {
                if (t instanceof ErrorResponseException ex && ex.getErrorResponse() == ErrorResponse.UNKNOWN_CHANNEL) {
                    return;
                }
                a.stanzaEliminata = false;
                a.eliminaStanzaAlle = System.currentTimeMillis() + 60_000;
                warnOnce("room-del", "non riesco a cancellare la stanza (" + t.getMessage() + ")");
            }));
            requestSave();
        }
    }

    // ================================================================== voto

    private MessageEmbed voteEmbed(Assistenza a) {
        long durata = a.chiusaAlle - a.inizio;
        return new EmbedBuilder()
                .setTitle("Come e' andata l'assistenza?")
                .setDescription("Durata: **" + DiscordUi.mmss(durata) + "**\nTi ha aiutato: **" + DiscordUi.esc(a.chiusaDaNome)
                        + "**\n\nDai da 1 a 5 stelle. Il voto e' obbligatorio per rientrare in coda e si da' una volta sola.")
                .setColor(0xF1C40F)
                .build();
    }

    private ActionRow voteRow(Assistenza a) {
        List<Button> b = new ArrayList<>();
        for (int n = 1; n <= 5; n++) {
            b.add(Button.secondary("as:vote:" + a.id + ":" + n, n + " ★"));
        }
        return ActionRow.of(b);
    }

    /** Manda al player la richiesta di voto in DM. Se il DM e' chiuso: storico + (al rientro) messaggio nel pannello. */
    private void sendVoteRequest(Assistenza a, boolean rientro) {
        JDA j = jda;
        if (j == null || a.fake) {
            return;
        }
        long uid;
        try {
            uid = Long.parseLong(a.playerId);
        } catch (NumberFormatException e) {
            return;
        }
        MessageEmbed emb = voteEmbed(a);
        ActionRow row = voteRow(a);
        j.openPrivateChannelById(uid).queue(
                pc -> pc.sendMessageEmbeds(emb).setComponents(row).queue(null, t -> run(() -> dmFailed(a, rientro))),
                t -> run(() -> dmFailed(a, rientro)));
    }

    private void dmFailed(Assistenza a, boolean rientro) {
        if (!a.dmFallito) {
            a.dmFallito = true;
            long now = System.currentTimeMillis();
            a.storico.add(new Assistenza.Riga(now, "DM a " + a.playerName + " non consegnato (chiuso): voto in sospeso"));
            refreshCard(a);
            requestSave();
        }
        if (rientro) {
            TextChannel ch = textChannel(cfg.chPannello);
            if (ch != null) {
                ch.sendMessage(new MessageCreateBuilder()
                                .setContent("<@" + a.playerId + "> prima di rientrare in coda devi votare l'ultima assistenza:")
                                .setEmbeds(voteEmbed(a)).setComponents(voteRow(a)).build())
                        .queue(m -> m.delete().queueAfter(5, TimeUnit.MINUTES, null, IGNORE), fail("messaggio di voto nel pannello"));
            }
        }
    }

    /** Controlla e registra il voto. Restituisce null se tutto ok, altrimenti il motivo del rifiuto. */
    private String tryVote(int sid, String userId, int n, boolean simulato) {
        Assistenza a = st.assistenze.get(sid);
        if (a == null || !a.chiusa || !userId.equals(a.playerId)) {
            return "Questa valutazione non e' tua.";
        }
        if (a.stelle > 0 || !a.votoInSospeso) {
            return "Hai gia' votato: grazie!";
        }
        if (n < 1 || n > 5) {
            return "Voto non valido.";
        }
        long now = System.currentTimeMillis();
        a.stelle = n;
        a.votoInSospeso = false;
        a.votataAlle = now;
        st.votiInSospeso.remove(a.playerId);
        a.storico.add(new Assistenza.Riga(now, a.playerName + " ha votato " + n + " su 5 per " + a.chiusaDaNome
                + (simulato ? " (voto simulato)" : "")));
        st.valutazioni.add(new Valutazione(now, a.chiusaDaNome, n, a.playerName, a.chiusaAlle - a.inizio, a.id,
                a.reparto, ""));
        try {
            onAssistenzaVotata(a.chiusaDaNome, n);
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Discord: errore in onAssistenzaVotata (" + e.getMessage() + ")");
        }
        refreshCard(a);
        requestSave();
        return null;
    }

    private void scheduleFakeVote(Assistenza a) {
        ScheduledExecutorService ex = exec;
        if (ex == null || ex.isShutdown()) {
            return;
        }
        ex.schedule(safe(() -> {
            if (a.votoInSospeso && a.stelle == 0) {
                tryVote(a.id, a.playerId, 3 + ThreadLocalRandom.current().nextInt(3), true);
            }
        }), 5, TimeUnit.SECONDS);
    }

    private String doComment(int sid, String userId, String testo) {
        Assistenza a = st.assistenze.get(sid);
        if (a == null || !userId.equals(a.playerId) || a.stelle == 0) {
            return "Puoi commentare solo dopo aver votato.";
        }
        if (a.commento != null && !a.commento.isBlank()) {
            return "Hai gia' lasciato un commento.";
        }
        a.commento = testo.trim();
        for (int i = 0; i < st.valutazioni.size(); i++) {
            Valutazione v = st.valutazioni.get(i);
            if (v.id() == sid) {
                st.valutazioni.set(i, new Valutazione(v.ts(), v.staff(), v.stelle(), v.player(), v.durataMs(), v.id(),
                        v.reparto(), a.commento));
                break;
            }
        }
        refreshCard(a);
        requestSave();
        return "Commento salvato, grazie!";
    }

    // ================================================================== schede

    private List<ActionRow> cardRows(Assistenza a) {
        if (a.chiusa) {
            return Collections.emptyList();
        }
        return List.of(ActionRow.of(
                Button.primary("as:info:" + a.id, "Reparto e motivo"),
                Button.secondary("as:tag:" + a.id, "Tagga staff"),
                Button.secondary("as:pass:" + a.id, "Passa a un collega"),
                Button.danger("as:close:" + a.id, "Chiudi")));
    }

    private void refreshCard(Assistenza a) {
        TextChannel sc = textChannel(cfg.chStorico);
        if (sc == null) {
            return;
        }
        MessageEmbed emb = DiscordUi.card(cfg, a, System.currentTimeMillis());
        List<ActionRow> rows = cardRows(a);
        String digest = emb.toData().toString() + "|" + rows.size();
        if (digest.equals(a.ultimaScheda)) {
            return;
        }
        if (a.cardMsgId == null) {
            if (a.schedaInInvio) {
                return;
            }
            a.schedaInInvio = true;
            sc.sendMessageEmbeds(emb).setComponents(rows).queue(m -> run(() -> {
                a.cardMsgId = m.getId();
                a.schedaInInvio = false;
                a.ultimaScheda = null;   // se nel frattempo e' cambiato qualcosa, il prossimo giro lo aggiorna
                requestSave();
            }), t -> run(() -> {
                a.schedaInInvio = false;
                warnOnce("card-send", "non riesco a scrivere nello storico (" + t.getMessage() + ")");
            }));
            return;
        }
        a.ultimaScheda = digest;
        sc.editMessageById(a.cardMsgId, new MessageEditBuilder().setEmbeds(emb).setComponents(rows).build())
                .queue(null, t -> run(() -> {
                    a.ultimaScheda = null;
                    if (isUnknownMessage(t)) {
                        a.cardMsgId = null;   // scheda cancellata a mano: la riscrivo
                    }
                }));
    }

    private void tickCards() {
        long now = System.currentTimeMillis();
        for (Assistenza a : new ArrayList<>(st.assistenze.values())) {
            if (a.chiusa && !a.stanzaEliminata) {
                maybeDeleteRoom(a);
            }
            refreshCard(a);
            // dopo il voto la scheda resta in memoria ancora un'ora, poi si toglie dai dati
            if (a.chiusa && a.stelle > 0 && a.stanzaEliminata && now - a.votataAlle > 3_600_000L) {
                st.assistenze.remove(a.id);
                requestSave();
            }
        }
    }

    // ================================================================== test senza persone

    /** /bm discord ... (solo console o blockmania.admin: il controllo e' fatto dal comando). */
    public void command(CommandSender sender, String[] args) {
        if (cfg == null || !cfg.enabled || cfg.token.isEmpty() || exec == null) {
            reply(sender, "Il bot Discord e' spento: metti il token in discord.yml, imposta enabled: true e riavvia.");
            return;
        }
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "test" -> {
                if (args.length < 2) {
                    reply(sender, "Uso: /bm discord test <nome>");
                    return;
                }
                String nome = args[1];
                run(() -> reply(sender, addFake(nome)));
            }
            case "status" -> run(() -> reply(sender, "Discord: " + (ready ? "collegato" : "non pronto") + ", "
                    + st.coda.size() + " in coda, " + openCount() + " assistenze aperte, "
                    + st.votiInSospeso.size() + " voti in sospeso."));
            default -> reply(sender, "Uso: /bm discord test <nome> | status");
        }
    }

    private int openCount() {
        int n = 0;
        for (Assistenza a : st.assistenze.values()) {
            if (!a.chiusa) {
                n++;
            }
        }
        return n;
    }

    private String addFake(String nome) {
        if (!ready) {
            return "Il bot non e' ancora collegato a Discord.";
        }
        String clean = nome.length() > 32 ? nome.substring(0, 32) : nome;
        String id = "fake:" + clean.toLowerCase(Locale.ROOT);
        if (st.coda.containsKey(id)) {
            return clean + " e' gia' in coda.";
        }
        st.coda.put(id, new Waiter(id, clean, true, System.currentTimeMillis()));
        requestSave();
        return "Player finto '" + clean + "' messo in coda. Ora usa il pannello su Discord.";
    }

    private void reply(CommandSender sender, String text) {
        if (!plugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(plugin.color("&7" + text)));
    }

    // ================================================================== eventi JDA

    private final class Listener extends ListenerAdapter {

        @Override
        public void onGuildVoiceUpdate(GuildVoiceUpdateEvent e) {
            if (guildId == null || !e.getGuild().getId().equals(guildId)) {
                return;
            }
            Member m = e.getMember();
            String left = e.getChannelLeft() == null ? null : e.getChannelLeft().getId();
            String joined = e.getChannelJoined() == null ? null : e.getChannelJoined().getId();
            run(() -> onVoice(m, left, joined));
        }

        @Override
        public void onButtonInteraction(ButtonInteractionEvent e) {
            String[] p = e.getComponentId().split(":");
            if (p.length < 2 || !p[0].equals("as")) {
                return;
            }
            switch (p[1]) {
                case "vote" -> vote(e, p);
                case "comment" -> comment(e, p);
                default -> staffButton(e, p[1], p.length > 2 ? p[2] : null);
            }
        }

        private void staffButton(ButtonInteractionEvent e, String action, String sid) {
            Member m = e.getMember();
            if (m == null || !isStaff(m)) {
                e.reply("Questi bottoni sono solo per lo staff.").setEphemeral(true).queue();
                return;
            }
            switch (action) {
                case "next" -> e.deferReply(true).queue(hook -> run(() -> next(m, hook)));
                case "tag", "pass" -> {
                    MenuRes r = onExec(() -> buildMenu(action, sid, m), new MenuRes("Riprova tra poco.", null, 0));
                    if (r.menu() == null) {
                        e.reply(r.msg()).setEphemeral(true).queue();
                    } else {
                        e.reply(action.equals("tag") ? "Scegli chi taggare." : "Scegli a chi passare l'assistenza.")
                                .setEphemeral(true).setComponents(ActionRow.of(r.menu())).queue();
                    }
                }
                case "info" -> {
                    Integer ok = onExec(() -> {
                        Assistenza a = resolve(sid, m.getId());
                        return a == null ? null : a.id;
                    }, null);
                    if (ok == null) {
                        e.reply(NON_TUA).setEphemeral(true).queue();
                        return;
                    }
                    TextInput rep = TextInput.create("reparto", "Reparto", TextInputStyle.SHORT)
                            .setPlaceholder("es. Ticket, Ban, Bug").setRequired(true).setMaxLength(60).build();
                    TextInput mot = TextInput.create("motivo", "Motivo", TextInputStyle.PARAGRAPH)
                            .setRequired(true).setMaxLength(500).build();
                    e.replyModal(Modal.create("as:rmm:" + ok, "Reparto e motivo")
                            .addActionRow(rep).addActionRow(mot).build()).queue();
                }
                case "close" -> {
                    String res = onExec(() -> doClose(sid, m.getId()), "Riprova tra poco.");
                    e.reply(res).setEphemeral(true).queue();
                }
                default -> e.reply("Bottone sconosciuto.").setEphemeral(true).queue();
            }
        }

        private void vote(ButtonInteractionEvent e, String[] p) {
            int sid;
            int n;
            try {
                sid = Integer.parseInt(p[2]);
                n = Integer.parseInt(p[3]);
            } catch (RuntimeException ex) {
                e.reply("Bottone non valido.").setEphemeral(true).queue();
                return;
            }
            String uid = e.getUser().getId();
            String err = onExec(() -> tryVote(sid, uid, n, false), "Riprova tra poco.");
            if (err != null) {
                e.reply(err).setEphemeral(true).queue();
                return;
            }
            MessageEmbed thanks = new EmbedBuilder().setTitle("Grazie per il voto!")
                    .setDescription("Hai dato " + n + " su 5 stelle.").setColor(0x2ECC71).build();
            if (e.isFromGuild()) {
                // messaggio di rientro nel pannello: si trasforma in ringraziamento e poi sparisce
                e.editMessageEmbeds(thanks).setContent(null).setComponents(Collections.<ActionRow>emptyList())
                        .queue(hook -> hook.deleteOriginal().queueAfter(10, TimeUnit.SECONDS, null, IGNORE));
            } else {
                e.editMessageEmbeds(thanks).setComponents(
                        ActionRow.of(Button.secondary("as:comment:" + sid, "Aggiungi un commento"))).queue();
            }
        }

        private void comment(ButtonInteractionEvent e, String[] p) {
            int sid;
            try {
                sid = Integer.parseInt(p[2]);
            } catch (RuntimeException ex) {
                e.reply("Bottone non valido.").setEphemeral(true).queue();
                return;
            }
            TextInput t = TextInput.create("testo", "Commento", TextInputStyle.PARAGRAPH)
                    .setRequired(true).setMaxLength(300).build();
            e.replyModal(Modal.create("as:cmm:" + sid, "Il tuo commento").addActionRow(t).build()).queue();
        }

        @Override
        public void onStringSelectInteraction(StringSelectInteractionEvent e) {
            String[] p = e.getComponentId().split(":");
            if (p.length < 3 || !p[0].equals("as")) {
                return;
            }
            Member m = e.getMember();
            if (m == null || !isStaff(m) || e.getValues().isEmpty()) {
                e.reply("Questo menu e' solo per lo staff.").setEphemeral(true).queue();
                return;
            }
            String target = e.getValues().get(0);
            String res = onExec(() -> p[1].equals("tagsel") ? doTag(p[2], m.getId(), target)
                    : doPass(p[2], m.getId(), target), "Riprova tra poco.");
            e.editMessage(res).setComponents(Collections.<ActionRow>emptyList()).queue();
        }

        @Override
        public void onModalInteraction(ModalInteractionEvent e) {
            String[] p = e.getModalId().split(":");
            if (p.length < 3 || !p[0].equals("as")) {
                return;
            }
            if (p[1].equals("rmm")) {
                var rep = e.getValue("reparto");
                var mot = e.getValue("motivo");
                if (rep == null || mot == null) {
                    e.reply("Modulo incompleto.").setEphemeral(true).queue();
                    return;
                }
                String uid = e.getUser().getId();
                String res = onExec(() -> doReparto(p[2], uid, rep.getAsString(), mot.getAsString()), "Riprova tra poco.");
                e.reply(res).setEphemeral(true).queue();
            } else if (p[1].equals("cmm")) {
                var t = e.getValue("testo");
                if (t == null) {
                    e.reply("Modulo incompleto.").setEphemeral(true).queue();
                    return;
                }
                String uid = e.getUser().getId();
                int sid;
                try {
                    sid = Integer.parseInt(p[2]);
                } catch (NumberFormatException ex) {
                    e.reply("Modulo non valido.").setEphemeral(true).queue();
                    return;
                }
                String res = onExec(() -> doComment(sid, uid, t.getAsString()), "Riprova tra poco.");
                e.reply(res).setEphemeral(true).queue();
            }
        }
    }
}
