package rotp.addons.bdth.network;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.BdthClientHooks;
import rotp.addons.bdth.computer.GhostComputerService;
import rotp.addons.bdth.data.GhostClientState;

public final class BdthPayloads {
    public static final String PROTOCOL = "1";

    private BdthPayloads() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);
        registrar.playToClient(DataSync.TYPE, DataSync.STREAM_CODEC, BdthPayloads::handleSync);
        registrar.playToClient(Squash.TYPE, Squash.STREAM_CODEC, BdthPayloads::handleSquash);
        registrar.playToClient(ComputerResult.TYPE, ComputerResult.STREAM_CODEC, BdthPayloads::handleResult);
        registrar.playToServer(ComputerQuery.TYPE, ComputerQuery.STREAM_CODEC, BdthPayloads::handleQuery);
    }

    private static void handleSync(DataSync payload, IPayloadContext context) {
        context.enqueueWork(() -> GhostClientState.update(payload.invited(), payload.pocketStacks()));
    }

    private static void handleSquash(Squash payload, IPayloadContext context) {
        context.enqueueWork(() -> BdthClientHooks.squash.start(payload.entityId(), payload.normalX(), payload.normalZ(),
                payload.duration(), payload.squashing()));
    }

    private static void handleResult(ComputerResult payload, IPayloadContext context) {
        context.enqueueWork(() -> BdthClientHooks.computerResult.accept(payload.lines()));
    }

    private static void handleQuery(ComputerQuery payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                GhostComputerService.handleQuery(player, payload.query());
            }
        });
    }

    public record DataSync(List<UUID> invited, int pocketStacks) implements CustomPacketPayload {
        public static final Type<DataSync> TYPE = new Type<>(BdthAddon.id("ghost_data_sync"));
        public static final StreamCodec<FriendlyByteBuf, DataSync> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), DataSync::invited,
                ByteBufCodecs.VAR_INT, DataSync::pocketStacks,
                DataSync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Squash(int entityId, byte normalX, byte normalZ, int duration, boolean squashing) implements CustomPacketPayload {
        public static final Type<Squash> TYPE = new Type<>(BdthAddon.id("ghost_squash"));
        public static final StreamCodec<FriendlyByteBuf, Squash> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Squash::entityId,
                ByteBufCodecs.BYTE, Squash::normalX,
                ByteBufCodecs.BYTE, Squash::normalZ,
                ByteBufCodecs.VAR_INT, Squash::duration,
                ByteBufCodecs.BOOL, Squash::squashing,
                Squash::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ComputerResult(List<Component> lines) implements CustomPacketPayload {
        public static final Type<ComputerResult> TYPE = new Type<>(BdthAddon.id("ghost_computer_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ComputerResult> STREAM_CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list(GhostComputerService.MAX_LINES)),
                ComputerResult::lines,
                ComputerResult::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ComputerQuery(String query) implements CustomPacketPayload {
        public static final Type<ComputerQuery> TYPE = new Type<>(BdthAddon.id("ghost_computer_query"));
        public static final StreamCodec<FriendlyByteBuf, ComputerQuery> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(GhostComputerService.MAX_QUERY_LENGTH), ComputerQuery::query,
                ComputerQuery::new);

        public ComputerQuery {
            if (query.length() > GhostComputerService.MAX_QUERY_LENGTH) {
                query = query.substring(0, GhostComputerService.MAX_QUERY_LENGTH);
            }
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
