package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.annotation.Nullable;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;

import rotp.addons.d4c.D4CCorpseRegistry.Entry;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.network.D4CPayloads;

/** Server-owned, read-only registry pages and a revision-checked cap edit. */
@EventBusSubscriber(modid = D4CAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class D4CCorpseAdminPayloads {
    public static final String SCREEN_KEY = "screen.rotp_d4c.corpse_admin.";
    public static final int DEFAULT_PAGE_SIZE = 16;
    public static final int MAX_PAGE_SIZE = 32;
    public static final int MAX_LIMIT = 64;
    public static final int NO_LIMIT = -1;
    public static final long INITIAL_REVISION = -1L;
    private static final int MAX_SUMMARIES = 11;
    private static Consumer<Reply> clientHandler = payload -> {};

    private D4CCorpseAdminPayloads() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("corpse_admin_v1").optional().executesOn(HandlerThread.MAIN);
        registrar.playToServer(Query.TYPE, Query.STREAM_CODEC, D4CCorpseAdminPayloads::handleQuery);
        registrar.playToServer(LimitEdit.TYPE, LimitEdit.STREAM_CODEC, D4CCorpseAdminPayloads::handleLimitEdit);
        registrar.playToClient(Reply.TYPE, Reply.STREAM_CODEC, (payload, context) -> clientHandler.accept(payload));
    }

    public static void installClientHandler(Consumer<Reply> handler) {
        clientHandler = Objects.requireNonNull(handler);
    }

    public record Query(@Nullable UUID worldId, @Nullable ResourceLocation partId, int page, int pageSize,
            long revision) implements CustomPacketPayload {
        public static final Type<Query> TYPE = new Type<>(D4CAddon.id("corpse_admin_query"));
        public static final StreamCodec<FriendlyByteBuf, Query> STREAM_CODEC = StreamCodec.of((buffer, query) -> {
            buffer.writeNullable(query.worldId(), (buf, value) -> buf.writeUUID(value));
            buffer.writeNullable(query.partId(), FriendlyByteBuf::writeResourceLocation);
            buffer.writeVarInt(query.page());
            buffer.writeVarInt(query.pageSize());
            buffer.writeVarLong(query.revision());
        }, buffer -> new Query(buffer.readNullable(buf -> buf.readUUID()),
                buffer.readNullable(FriendlyByteBuf::readResourceLocation), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readVarLong()));

        @Override
        public Type<Query> type() {
            return TYPE;
        }
    }

    public record LimitEdit(UUID worldId, ResourceLocation partId, int limit, long revision)
            implements CustomPacketPayload {
        public static final Type<LimitEdit> TYPE = new Type<>(D4CAddon.id("corpse_admin_limit_edit"));
        public static final StreamCodec<FriendlyByteBuf, LimitEdit> STREAM_CODEC = StreamCodec.of((buffer, edit) -> {
            buffer.writeUUID(edit.worldId());
            buffer.writeResourceLocation(edit.partId());
            buffer.writeVarInt(edit.limit());
            buffer.writeVarLong(edit.revision());
        }, buffer -> new LimitEdit(buffer.readUUID(), buffer.readResourceLocation(), buffer.readVarInt(),
                buffer.readVarLong()));

        @Override
        public Type<LimitEdit> type() {
            return TYPE;
        }
    }

    public enum Result {
        OK, APPLIED, UNCHANGED, DENIED, WRONG_WORLD, STALE, UNKNOWN_PART, INVALID_PAGE, INVALID_LIMIT, LIMIT_OCCUPIED;

        /** The line for this answer; null for {@link #OK} and {@link #APPLIED}, which the page shows by its numbers. */
        @Nullable
        public String messageKey() {
            return this == OK || this == APPLIED ? null : SCREEN_KEY + "result." + name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Evidence {
        UNKNOWN, LAST_KNOWN, STORED, LOADED;

        public String messageKey() {
            return SCREEN_KEY + "evidence." + name().toLowerCase(Locale.ROOT);
        }
    }

    public record Summary(ResourceLocation partId, int limit, int ordinaryUsed, int issued, int reserved,
            int temporary) {}

    public record Row(ResourceLocation partId, @Nullable UUID instanceId, String state, String holderKind,
            @Nullable UUID holderId, @Nullable UUID storageId, @Nullable ResourceLocation dimension,
            @Nullable BlockPos position, long lastVerified, Evidence evidence, boolean forgottenEligible,
            boolean temporary, boolean pendingConfirmation, int positionVersion) {}

    public record Snapshot(UUID worldId, long revision, boolean enforced, boolean mayEdit,
            @Nullable ResourceLocation selectedPart, int page, int pageSize, int totalRows,
            List<Summary> summaries, List<Row> rows) {
        public Snapshot {
            summaries = List.copyOf(summaries);
            rows = List.copyOf(rows);
        }

        public int totalPages() {
            return pageCount(totalRows, pageSize);
        }
    }

    public record Reply(Result result, @Nullable Snapshot snapshot) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(D4CAddon.id("corpse_admin_reply"));
        public static final StreamCodec<FriendlyByteBuf, Reply> STREAM_CODEC = StreamCodec.of((buffer, reply) -> {
            buffer.writeVarInt(reply.result().ordinal());
            buffer.writeNullable(reply.snapshot(), D4CCorpseAdminPayloads::writeSnapshot);
        }, buffer -> new Reply(readEnum(buffer, Result.values()),
                buffer.readNullable(D4CCorpseAdminPayloads::readSnapshot)));

        @Nullable
        public String messageKey() {
            return result.messageKey();
        }

        @Override
        public Type<Reply> type() {
            return TYPE;
        }
    }

    private static boolean canReply(ServerPlayer player) {
        return D4CPayloads.canReceive(player, Reply.TYPE);
    }

    private static void handleQuery(Query query, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !canReply(player)) {
            return;
        }
        if (!D4CCorpseCommands.hasPermission(player, 2)) {
            context.reply(new Reply(Result.DENIED, null));
            return;
        }
        MinecraftServer server = player.server;
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(server);
        boolean initialQuery = query.worldId() == null && query.revision() == INITIAL_REVISION;
        if (!initialQuery && !registry.worldId().equals(query.worldId())) {
            context.reply(new Reply(Result.WRONG_WORLD, null));
            return;
        }
        Item selected = query.partId() != null ? partById(query.partId()) : null;
        if (query.partId() != null && selected == null) {
            context.reply(new Reply(Result.UNKNOWN_PART, null));
            return;
        }
        Snapshot snapshot = snapshot(server, registry, selected, query.page(), query.pageSize(),
                D4CCorpseCommands.hasPermission(player, 4));
        Result result = Result.OK;
        if (!initialQuery && query.revision() != snapshot.revision()) {
            result = Result.STALE;
        }
        else if (query.page() != snapshot.page() || query.pageSize() != snapshot.pageSize()) {
            result = Result.INVALID_PAGE;
        }
        context.reply(new Reply(result, snapshot));
    }

    private static void handleLimitEdit(LimitEdit edit, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !canReply(player)) {
            return;
        }
        if (!D4CCorpseCommands.hasPermission(player, 4)) {
            context.reply(new Reply(Result.DENIED, null));
            return;
        }
        MinecraftServer server = player.server;
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(server);
        if (!registry.worldId().equals(edit.worldId())) {
            context.reply(new Reply(Result.WRONG_WORLD, null));
            return;
        }
        Item part = partById(edit.partId());
        if (part == null || !D4CSaintCorpse.isPart(part)) {
            context.reply(new Reply(Result.UNKNOWN_PART, null));
            return;
        }
        Result result = Result.STALE;
        if (edit.revision() == registry.revision()) {
            result = D4CCorpseCommands.changeLimit(registry, part, edit.limit(), D4CCorpseCommands.actor(player));
        }
        context.reply(new Reply(result, snapshot(server, registry, part, 1, DEFAULT_PAGE_SIZE, true)));
    }

    @Nullable
    private static Item partById(ResourceLocation id) {
        Item item = BuiltInRegistries.ITEM.get(id);
        return D4CSaintCorpse.isPart(item) || D4CSaintCorpse.isComplete(item) ? item : null;
    }

    private record Instance(ResourceLocation partId, Entry entry) {}

    static Snapshot snapshot(MinecraftServer server, D4CCorpseRegistry registry, @Nullable Item selected,
            int requestedPage, int requestedSize, boolean mayEdit) {
        List<Item> parts = new ArrayList<>(D4CSaintCorpse.parts());
        parts.add(D4CAddon.COMPLETE_SAINT_CORPSE.get());
        List<Summary> summaries = new ArrayList<>(parts.size());
        List<Instance> instances = new ArrayList<>();
        for (Item part : parts) {
            List<Entry> entries = registry.instances(part);
            Summary summary = summarize(registry, part, entries);
            summaries.add(summary);
            if (selected == null || selected == part) {
                for (Entry entry : entries) {
                    instances.add(new Instance(summary.partId(), entry));
                }
            }
        }
        int pageSize = Math.clamp(requestedSize, 1, MAX_PAGE_SIZE);
        int page = Math.clamp(requestedPage, 1, pageCount(instances.size(), pageSize));
        int start = (page - 1) * pageSize;
        int end = start + Math.min(pageSize, instances.size() - start);
        List<Row> rows = new ArrayList<>(end - start);
        for (int index = start; index < end; index++) {
            Instance instance = instances.get(index);
            rows.add(row(server, registry, instance.partId(), instance.entry()));
        }
        return new Snapshot(registry.worldId(), registry.revision(), D4CCorpseRegistry.enforced(server), mayEdit,
                selected != null ? D4CSaintCorpse.id(selected) : null, page, pageSize, instances.size(), summaries, rows);
    }

    static Summary summarize(D4CCorpseRegistry registry, Item part, List<Entry> entries) {
        int issued = 0;
        int reserved = 0;
        int temporary = 0;
        for (Entry entry : entries) {
            if (entry.provisional()) {
                temporary++;
            }
            else if (entry.state() == State.RESERVED) {
                reserved++;
            }
            else {
                issued++;
            }
        }
        boolean complete = D4CSaintCorpse.isComplete(part);
        return new Summary(D4CSaintCorpse.id(part), complete ? NO_LIMIT : registry.limit(part),
                complete ? issued + reserved : registry.ordinaryUsed(part), issued, reserved, temporary);
    }

    private static Row row(MinecraftServer server, D4CCorpseRegistry registry, ResourceLocation partId, Entry entry) {
        String state = entry.state().name().toLowerCase(Locale.ROOT);
        Entry custody = registry.custody(entry);
        if (custody == null) {
            return new Row(partId, entry.token(), state, "none", null, null, null, null, -1L, Evidence.UNKNOWN,
                    false, entry.provisional(), true, entry.version());
        }
        var dimension = custody.dimension();
        var position = custody.pos();
        UUID holderId = custody.holder();
        UUID storageId = custody.storageId();
        boolean offlinePlayer = custody.holderKind() == HolderKind.PLAYER
                && (holderId == null || server.getPlayerList().getPlayer(holderId) == null);
        if (offlinePlayer || custody.holderKind() == HolderKind.ENDER_CHEST) {
            dimension = null;
            position = null;
        }
        Evidence evidence = custody.storedEvidence() ? Evidence.STORED : Evidence.UNKNOWN;
        if (dimension != null && position != null) {
            ServerLevel level = server.getLevel(dimension);
            if (custody.lastVerified() >= 0 && !custody.pendingConfirmation()
                    && level != null && level.hasChunkAt(position)) {
                evidence = Evidence.LOADED;
            }
            else if (evidence == Evidence.UNKNOWN) {
                evidence = Evidence.LAST_KNOWN;
            }
        }
        return new Row(partId, entry.token(), state, custody.holderKind().name().toLowerCase(Locale.ROOT),
                Objects.equals(holderId, storageId) ? null : holderId, storageId,
                dimension != null ? dimension.location() : null, position, custody.lastVerified(), evidence,
                entry.forgottenEligible(), entry.provisional(), custody.pendingConfirmation(), entry.version());
    }

    private static int pageCount(int rows, int pageSize) {
        return rows == 0 ? 1 : 1 + (rows - 1) / pageSize;
    }

    private static void writeSnapshot(FriendlyByteBuf buffer, Snapshot page) {
        buffer.writeUUID(page.worldId());
        buffer.writeVarLong(page.revision());
        buffer.writeBoolean(page.enforced());
        buffer.writeBoolean(page.mayEdit());
        buffer.writeNullable(page.selectedPart(), FriendlyByteBuf::writeResourceLocation);
        buffer.writeVarInt(page.page());
        buffer.writeVarInt(page.pageSize());
        buffer.writeVarInt(page.totalRows());
        writeList(buffer, page.summaries(), D4CCorpseAdminPayloads::writeSummary);
        writeList(buffer, page.rows(), D4CCorpseAdminPayloads::writeRow);
    }

    private static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        UUID worldId = buffer.readUUID();
        long revision = buffer.readVarLong();
        boolean enforced = buffer.readBoolean();
        boolean mayEdit = buffer.readBoolean();
        ResourceLocation selected = buffer.readNullable(FriendlyByteBuf::readResourceLocation);
        int page = buffer.readVarInt();
        int size = buffer.readVarInt();
        int totalRows = buffer.readVarInt();
        if (size < 1 || size > MAX_PAGE_SIZE || totalRows < 0 || page < 1 || page > pageCount(totalRows, size)) {
            throw new DecoderException("Invalid corpse registry page");
        }
        return new Snapshot(worldId, revision, enforced, mayEdit, selected, page, size, totalRows,
                readList(buffer, MAX_SUMMARIES, D4CCorpseAdminPayloads::readSummary),
                readList(buffer, size, D4CCorpseAdminPayloads::readRow));
    }

    private static void writeSummary(FriendlyByteBuf buffer, Summary summary) {
        buffer.writeResourceLocation(summary.partId());
        buffer.writeVarInt(summary.limit());
        buffer.writeVarInt(summary.ordinaryUsed());
        buffer.writeVarInt(summary.issued());
        buffer.writeVarInt(summary.reserved());
        buffer.writeVarInt(summary.temporary());
    }

    private static Summary readSummary(FriendlyByteBuf buffer) {
        return new Summary(buffer.readResourceLocation(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt());
    }

    private static void writeRow(FriendlyByteBuf buffer, Row row) {
        buffer.writeResourceLocation(row.partId());
        buffer.writeNullable(row.instanceId(), (buf, value) -> buf.writeUUID(value));
        buffer.writeUtf(row.state(), 32);
        buffer.writeUtf(row.holderKind(), 32);
        buffer.writeNullable(row.holderId(), (buf, value) -> buf.writeUUID(value));
        buffer.writeNullable(row.storageId(), (buf, value) -> buf.writeUUID(value));
        buffer.writeNullable(row.dimension(), FriendlyByteBuf::writeResourceLocation);
        buffer.writeNullable(row.position(), (buf, value) -> buf.writeBlockPos(value));
        buffer.writeVarLong(row.lastVerified());
        buffer.writeVarInt(row.evidence().ordinal());
        buffer.writeBoolean(row.forgottenEligible());
        buffer.writeBoolean(row.temporary());
        buffer.writeBoolean(row.pendingConfirmation());
        buffer.writeVarInt(row.positionVersion());
    }

    private static Row readRow(FriendlyByteBuf buffer) {
        return new Row(buffer.readResourceLocation(), buffer.readNullable(buf -> buf.readUUID()), buffer.readUtf(32),
                buffer.readUtf(32), buffer.readNullable(buf -> buf.readUUID()),
                buffer.readNullable(buf -> buf.readUUID()), buffer.readNullable(FriendlyByteBuf::readResourceLocation),
                buffer.readNullable(buf -> buf.readBlockPos()), buffer.readVarLong(),
                readEnum(buffer, Evidence.values()), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readVarInt());
    }

    private static <E extends Enum<E>> E readEnum(FriendlyByteBuf buffer, E[] values) {
        int index = buffer.readVarInt();
        if (index < 0 || index >= values.length) {
            throw new DecoderException("Unknown corpse registry enum value " + index);
        }
        return values[index];
    }

    private static <T> void writeList(FriendlyByteBuf buffer, List<T> values, BiConsumer<FriendlyByteBuf, T> writer) {
        buffer.writeVarInt(values.size());
        for (T value : values) {
            writer.accept(buffer, value);
        }
    }

    private static <T> List<T> readList(FriendlyByteBuf buffer, int maxSize, Function<FriendlyByteBuf, T> reader) {
        int count = buffer.readVarInt();
        if (count < 0 || count > maxSize) {
            throw new DecoderException("Invalid corpse registry list count " + count);
        }
        List<T> values = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            values.add(reader.apply(buffer));
        }
        return values;
    }
}
