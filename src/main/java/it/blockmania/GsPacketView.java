package it.blockmania;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemCustomModelData;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemLore;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.nbt.NBTByte;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTInt;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.settings.PacketEventsSettings;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetCursorItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import io.github.retrooper.packetevents.factory.spigot.SpigotPacketEventsBuilder;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

/**
 * GLOBAL SEARCH - VISTA STAFF SUI PACCHETTI (PacketEvents, dentro il jar con il package spostato in it.blockmania.libs.pe).
 *
 * <p>Per i SOLI viewer staff riscrive i pacchetti in uscita che portano un oggetto: contenuto inventario / finestra (WindowItems), slot singolo
 * (SetSlot), cursore (SetCursorItem), oggetti a terra e cornici (EntityMetadata). Sugli oggetti con codice Global Search aggiunge:
 * <ul>
 *   <li>una riga di lore "Codice: BM-XXXXXXXX" (sempre);</li>
 *   <li>se l'oggetto e' un duplicato: la pillola rossa "DUPLICATO" davanti al nome (glifo del pack, font blockmania:gsview), la riga
 *       "Duplicato N volte: questa e' la copia numero N" e il flag 15 di custom_model_data, che nel pack accende il pallino rosso con "!".</li>
 * </ul>
 * I player normali non ricevono nessuna modifica: il pacchetto passa com'e'. L'oggetto vero sul server non cambia mai.
 *
 * <p><b>Creativa</b>: in creativa il client rimanda al server l'oggetto cosi' come lo vede (con le righe aggiunte). Per questo l'oggetto riscritto
 * porta un marchio in custom_data ({@link #MARK}) con nome e lore originali, e il pacchetto in ingresso "SET_CREATIVE_SLOT" viene riportato com'era
 * PRIMA che il server lo legga (vale per tutti, anche per chi ha appena perso il grado staff).
 *
 * <p>Se la libreria non parte (versione del server non supportata, errore...) {@link #start} ritorna null e Global Search funziona lo stesso,
 * senza la vista sui pacchetti. Questa classe e' l'UNICO posto che nomina PacketEvents.
 */
final class GsPacketView extends PacketListenerAbstract {

    /** Marchio in custom_data dell'oggetto riscritto (serve a rimetterlo com'era quando torna dal client in creativa). */
    static final String MARK = "bm_gsv";
    /**
     * Posizione del flag di custom_model_data che accende il pallino rosso nel pack. NON la 0: il lanciapalle usa gia' i flag bassi per le pose/mira.
     * Il pack legge lo stesso indice (assets/minecraft/items/*.json, condizione gs_badge).
     */
    static final int BADGE_FLAG = 15;
    /** Glifo della pillola DUPLICATO nel font del pack (assets/blockmania/font/gsview.json). */
    static final String PILL_CHAR = "\uE001";

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final BlockMania plugin;
    private final String kCode;
    private final String kDup;
    private final ToIntFunction<String> dupTotal;
    private final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
    private volatile Component pill = Component.empty();
    private volatile String loreDup = "&cDuplicato %tot% volte: questa e' la copia numero %n%";
    private volatile String loreCode = "&7Codice: &f%codice%";
    private volatile boolean badge = true;
    private PacketEventsAPI<?> api;
    private final java.util.concurrent.atomic.AtomicInteger errors = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicBoolean firstDone = new java.util.concurrent.atomic.AtomicBoolean();

    private GsPacketView(BlockMania plugin, String kCode, String kDup, ToIntFunction<String> dupTotal) {
        super(PacketListenerPriority.HIGH);
        this.plugin = plugin;
        this.kCode = kCode;
        this.kDup = kDup;
        this.dupTotal = dupTotal;
    }

    /** Avvia la libreria e il listener. Ritorna null (e lo scrive nel log) se qualcosa non va: il plugin parte lo stesso. */
    static GsPacketView start(BlockMania plugin, String kCode, String kDup, ToIntFunction<String> dupTotal) {
        GsPacketView v = new GsPacketView(plugin, kCode, kDup, dupTotal);
        try {
            PacketEventsSettings settings = new PacketEventsSettings();
            settings.checkForUpdates(false);
            settings.reEncodeByDefault(false);
            v.api = SpigotPacketEventsBuilder.build(plugin, settings);
            PacketEvents.setAPI(v.api);
            v.api.load();
            v.api.getEventManager().registerListener(v);
            v.api.init();
            plugin.getLogger().info("GlobalSearch: vista staff sui pacchetti attiva (PacketEvents " + v.api.getVersion() + ").");
            return v;
        } catch (Throwable t) {
            plugin.getLogger().warning("GlobalSearch: la vista staff sui pacchetti NON parte (" + t + "). Il resto di Global Search funziona; "
                    + "per non vedere piu' questo avviso metti globalsearch.packet-view: false nel config.");
            v.stopQuietly();
            return null;
        }
    }

    void stop() {
        stopQuietly();
    }

    private void stopQuietly() {
        try {
            if (api != null) {
                api.getEventManager().unregisterListener(this);
                api.terminate();
            }
        } catch (Throwable ignored) {
            // spegnimento: niente da fare se la libreria e' gia' fermata
        }
        api = null;
        viewers.clear();
    }

    // ------------------------------------------------------------------ stato (thread principale)

    /** true = da adesso i pacchetti di questo player vengono riscritti. Ritorna true se lo stato e' cambiato. */
    boolean setViewer(UUID id, boolean on) {
        return on ? viewers.add(id) : viewers.remove(id);
    }

    boolean isViewer(UUID id) {
        return viewers.contains(id);
    }

    /** Testi e pallino letti dal config (chiamato dal thread principale; il thread di rete usa solo copie). */
    void setTexts(boolean pillGlyph, boolean badgeOn, String dupLabelLegacy, String loreDupTemplate, String loreCodeTemplate) {
        this.pill = pillGlyph
                ? Component.text(PILL_CHAR).font(Key.key("blockmania", "gsview")).color(NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false)
                : LEGACY.deserialize(dupLabelLegacy).decoration(TextDecoration.ITALIC, false);
        this.badge = badgeOn;
        this.loreDup = loreDupTemplate;
        this.loreCode = loreCodeTemplate;
    }

    // ------------------------------------------------------------------ pacchetti in uscita (thread di rete)

    @Override
    public void onPacketSend(PacketSendEvent e) {
        try {
            Object type = e.getPacketType();
            if (type != PacketType.Play.Server.WINDOW_ITEMS && type != PacketType.Play.Server.SET_SLOT
                    && type != PacketType.Play.Server.SET_CURSOR_ITEM && type != PacketType.Play.Server.ENTITY_METADATA) {
                return;
            }
            if (e.getUser() == null) {
                return;
            }
            UUID id = e.getUser().getUUID();
            if (id == null || !viewers.contains(id)) {
                return;
            }
            if (type == PacketType.Play.Server.WINDOW_ITEMS) {
                WrapperPlayServerWindowItems w = new WrapperPlayServerWindowItems(e);
                boolean changed = false;
                List<ItemStack> list = new ArrayList<>(w.getItems());
                for (int i = 0; i < list.size(); i++) {
                    ItemStack n = decorate(list.get(i));
                    if (n != null) {
                        list.set(i, n);
                        changed = true;
                    }
                }
                Optional<ItemStack> carried = w.getCarriedItem();
                if (carried != null && carried.isPresent()) {
                    ItemStack n = decorate(carried.get());
                    if (n != null) {
                        w.setCarriedItem(n);
                        changed = true;
                    }
                }
                if (changed) {
                    w.setItems(list);
                    e.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.SET_SLOT) {
                WrapperPlayServerSetSlot w = new WrapperPlayServerSetSlot(e);
                ItemStack n = decorate(w.getItem());
                if (n != null) {
                    w.setItem(n);
                    e.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.SET_CURSOR_ITEM) {
                WrapperPlayServerSetCursorItem w = new WrapperPlayServerSetCursorItem(e);
                ItemStack n = decorate(w.getStack());
                if (n != null) {
                    w.setStack(n);
                    e.markForReEncode(true);
                }
            } else {
                WrapperPlayServerEntityMetadata w = new WrapperPlayServerEntityMetadata(e);
                boolean changed = false;
                for (EntityData<?> d : w.getEntityMetadata()) {
                    if (d.getType() == EntityDataTypes.ITEMSTACK && d.getValue() instanceof ItemStack is) {
                        ItemStack n = decorate(is);
                        if (n != null) {
                            @SuppressWarnings("unchecked") EntityData<Object> ed = (EntityData<Object>) d;
                            ed.setValue(n);
                            changed = true;
                        }
                    }
                }
                if (changed) {
                    w.setEntityMetadata(w.getEntityMetadata());
                    e.markForReEncode(true);
                }
            }
        } catch (Throwable t) {
            // mai rompere il traffico di un player per colpa della vista staff: il pacchetto passa com'e' (si scrivono solo i primi 3 errori)
            if (errors.incrementAndGet() <= 3) {
                plugin.getLogger().warning("GlobalSearch: vista staff, pacchetto in uscita non riscritto: " + t);
            }
        }
    }

    // ------------------------------------------------------------------ pacchetti in ingresso (creativa)

    @Override
    public void onPacketReceive(PacketReceiveEvent e) {
        try {
            if (e.getPacketType() != PacketType.Play.Client.CREATIVE_INVENTORY_ACTION) {
                return;
            }
            WrapperPlayClientCreativeInventoryAction w = new WrapperPlayClientCreativeInventoryAction(e);
            ItemStack n = undecorate(w.getItemStack());
            if (n != null) {
                w.setItemStack(n);
                e.markForReEncode(true);
            }
        } catch (Throwable t) {
            if (errors.incrementAndGet() <= 3) {
                plugin.getLogger().warning("GlobalSearch: vista staff, pacchetto in ingresso non ripristinato: " + t);
            }
        }
    }

    // ------------------------------------------------------------------ riscrittura dell'oggetto

    private static NBTCompound customData(ItemStack it) {
        Optional<NBTCompound> o = it.getComponent(ComponentTypes.CUSTOM_DATA);
        return o == null || o.isEmpty() ? null : o.get();
    }

    /** L'oggetto riscritto per lo staff, oppure null se non c'e' niente da cambiare (nessun codice, o gia' riscritto). */
    private ItemStack decorate(ItemStack it) {
        if (it == null || it.isEmpty()) {
            return null;
        }
        NBTCompound cd = customData(it);
        if (cd == null || cd.getTagOrNull(MARK) != null) {
            return null;
        }
        NBTCompound pbv = cd.getCompoundTagOrNull("PublicBukkitValues");
        if (pbv == null) {
            return null;
        }
        String code = pbv.getStringTagValueOrNull(kCode);
        if (code == null || code.isEmpty()) {
            return null;
        }
        Number dn = pbv.getNumberTagValueOrNull(kDup);
        int dup = dn == null ? 0 : dn.intValue();

        ItemStack out = it.copy();
        NBTCompound ncd = cd.copy();
        NBTCompound mark = new NBTCompound();

        // nome: pillola DUPLICATO davanti al nome vero
        if (dup > 0) {
            Optional<Component> nm = out.getComponent(ComponentTypes.CUSTOM_NAME);
            Component orig = nm == null || nm.isEmpty() ? null : nm.get();
            if (orig == null) {
                Optional<Component> in = out.getComponent(ComponentTypes.ITEM_NAME);
                orig = in == null || in.isEmpty() ? null : in.get();
            }
            mark.setTag("hn", new NBTByte((byte) 1));
            mark.setTag("n", new NBTString(nm == null || nm.isEmpty() ? "" : GsonComponentSerializer.gson().serialize(nm.get())));
            Component full = Component.empty().decoration(TextDecoration.ITALIC, false).append(pill);
            if (orig != null) {
                full = full.append(Component.space()).append(orig);
            }
            out.setComponent(ComponentTypes.CUSTOM_NAME, full);
        }

        // lore: (duplicato) + codice, in fondo
        Optional<ItemLore> lo = out.getComponent(ComponentTypes.LORE);
        List<Component> lines = new ArrayList<>(lo == null || lo.isEmpty() ? List.of() : lo.get().getLines());
        int added = 0;
        if (dup > 0) {
            int tot = Math.max(dup, dupTotal.applyAsInt(code));
            lines.add(line(loreDup.replace("%tot%", String.valueOf(tot)).replace("%n%", String.valueOf(dup))));
            added++;
        }
        lines.add(line(loreCode.replace("%codice%", code)));
        added++;
        out.setComponent(ComponentTypes.LORE, new ItemLore(lines));
        mark.setTag("l", new NBTInt(added));

        // pallino rosso: flag BADGE_FLAG di custom_model_data (il pack lo trasforma nell'overlay); gli altri flag restano com'erano
        if (dup > 0 && badge) {
            Optional<ItemCustomModelData> cm = out.getComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS);
            ItemCustomModelData n;
            if (cm == null || cm.isEmpty()) {
                n = new ItemCustomModelData(new ArrayList<>(), withBadge(new ArrayList<>()), new ArrayList<>(), new ArrayList<>());
                mark.setTag("cm", new NBTByte((byte) 0));
            } else {
                ItemCustomModelData o = cm.get();
                n = new ItemCustomModelData(new ArrayList<>(o.getFloats()), withBadge(new ArrayList<>(o.getFlags())), new ArrayList<>(o.getStrings()),
                        new ArrayList<>(o.getColors()));
                mark.setTag("cm", new NBTByte((byte) 1));
                mark.setTag("fc", new NBTInt(o.getFlags().size()));
            }
            out.setComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS, n);
        }

        ncd.setTag(MARK, mark);
        out.setComponent(ComponentTypes.CUSTOM_DATA, ncd);
        if (firstDone.compareAndSet(false, true)) {
            plugin.getLogger().info("GlobalSearch: prima riscrittura per lo staff riuscita (codice " + code + (dup > 0 ? ", copia n. " + dup : "") + ").");
        }
        return out;
    }

    /** Rimette l'oggetto com'era prima di {@link #decorate}; null se non porta il marchio. */
    private ItemStack undecorate(ItemStack it) {
        if (it == null || it.isEmpty()) {
            return null;
        }
        NBTCompound cd = customData(it);
        if (cd == null) {
            return null;
        }
        NBTCompound mark = cd.getCompoundTagOrNull(MARK);
        if (mark == null) {
            return null;
        }
        ItemStack out = it.copy();
        NBTCompound ncd = cd.copy();
        ncd.removeTag(MARK);

        Number hn = mark.getNumberTagValueOrNull("hn");
        if (hn != null && hn.intValue() == 1) {
            String json = mark.getStringTagValueOrNull("n");
            if (json == null || json.isEmpty()) {
                out.unsetComponent(ComponentTypes.CUSTOM_NAME);
            } else {
                out.setComponent(ComponentTypes.CUSTOM_NAME, GsonComponentSerializer.gson().deserialize(json));
            }
        }
        Number l = mark.getNumberTagValueOrNull("l");
        if (l != null && l.intValue() > 0) {
            Optional<ItemLore> lo = out.getComponent(ComponentTypes.LORE);
            List<Component> lines = new ArrayList<>(lo == null || lo.isEmpty() ? List.of() : lo.get().getLines());
            int keep = Math.max(0, lines.size() - l.intValue());
            lines = new ArrayList<>(lines.subList(0, keep));
            if (lines.isEmpty()) {
                out.unsetComponent(ComponentTypes.LORE);
            } else {
                out.setComponent(ComponentTypes.LORE, new ItemLore(lines));
            }
        }
        Number cm = mark.getNumberTagValueOrNull("cm");
        if (cm != null) {
            if (cm.intValue() == 0) {
                out.unsetComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS);
            } else {
                Optional<ItemCustomModelData> o = out.getComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS);
                Number fc = mark.getNumberTagValueOrNull("fc");
                if (o != null && o.isPresent()) {
                    ItemCustomModelData d = o.get();
                    List<Boolean> flags = new ArrayList<>(d.getFlags());
                    int keep = fc == null ? 0 : Math.max(0, Math.min(fc.intValue(), flags.size()));
                    flags = new ArrayList<>(flags.subList(0, keep));
                    out.setComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS,
                            new ItemCustomModelData(new ArrayList<>(d.getFloats()), flags, new ArrayList<>(d.getStrings()), new ArrayList<>(d.getColors())));
                }
            }
        }
        out.setComponent(ComponentTypes.CUSTOM_DATA, ncd);
        return out;
    }

    private static List<Boolean> withBadge(List<Boolean> flags) {
        while (flags.size() <= BADGE_FLAG) {
            flags.add(false);
        }
        flags.set(BADGE_FLAG, true);
        return flags;
    }

    private static Component line(String legacy) {
        return Component.empty().decoration(TextDecoration.ITALIC, false).append(LEGACY.deserialize(legacy));
    }
}
