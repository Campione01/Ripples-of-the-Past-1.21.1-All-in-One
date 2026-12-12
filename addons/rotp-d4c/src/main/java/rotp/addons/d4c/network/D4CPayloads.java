package rotp.addons.d4c.network;

import java.util.Objects;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CCorpseLight;
import rotp.addons.d4c.D4CPhase2BService;
import rotp.addons.d4c.client.D4CCorpsePartsClient;
import rotp.addons.d4c.client.D4CMummificationClient;
import rotp.addons.d4c.travel.D4CDimensionTravelService;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class D4CPayloads {
    private static Consumer<OpenDimensionSelectorPayload> clientOpenHandler =
            payload -> {};
    private static Consumer<LoveTrainChargeSnapshotPayload> clientChargeSnapshotHandler = payload -> {};
    private static Consumer<LoveTrainPresentationPayload>
            clientLoveTrainHandler = payload -> {};
    private static Consumer<DevilPalmMarkerPayload>
            clientDevilPalmMarkerHandler = payload -> {};
    private static Consumer<OpenMinionAiSelectorPayload>
            clientMinionAiSelectorHandler = payload -> {};

    private D4CPayloads() {}

    /**
     * Whether this player's client takes the payload. Another mod's fake player may hold a listener whose connection
     * never opened a network channel, and NeoForge's hasChannel reads that channel, so a missing one means no.
     */
    public static boolean canReceive(@Nullable ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player != null && player.connection != null && player.connection.getConnection().channel() != null
                && player.connection.hasChannel(type);
    }

    public static ResourceLocation id(String path) {
        return D4CAddon.id(path);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2a")
                .optional()
                .executesOn(
                        net.neoforged.neoforge.network.registration
                                .HandlerThread.MAIN);
        registrar.playToClient(
                OpenDimensionSelectorPayload.TYPE,
                OpenDimensionSelectorPayload.STREAM_CODEC,
                D4CPayloads::handleOpenSelector);
        registrar.playToClient(
                LoveTrainPresentationPayload.TYPE,
                LoveTrainPresentationPayload.STREAM_CODEC,
                D4CPayloads::handleLoveTrainPresentation);
        registrar.playToServer(
                SelectDimensionPayload.TYPE,
                SelectDimensionPayload.STREAM_CODEC,
                D4CPayloads::handleSelection);
        // Older servers may still send this optional packet.
        registrar.playToClient(
                SaintCorpseXrayGlowPayload.TYPE,
                SaintCorpseXrayGlowPayload.STREAM_CODEC,
                (payload, context) -> {});
        registrar.playToClient(
                DevilPalmMarkerPayload.TYPE,
                DevilPalmMarkerPayload.STREAM_CODEC,
                (payload, context) ->
                        clientDevilPalmMarkerHandler.accept(payload));
        registrar.playToClient(
                AnnihilationMarkPayload.TYPE,
                AnnihilationMarkPayload.STREAM_CODEC,
                (payload, context) -> D4CPhase2BService.acceptClientMark(
                        payload.entityId()));
        registrar.playToClient(
                OpenMinionAiSelectorPayload.TYPE,
                OpenMinionAiSelectorPayload.STREAM_CODEC,
                (payload, context) ->
                        clientMinionAiSelectorHandler.accept(payload));
        registrar.playToServer(
                SelectMinionAiModePayload.TYPE,
                SelectMinionAiModePayload.STREAM_CODEC,
                D4CPayloads::handleMinionAiSelection);
        registrar.playToClient(
                MummificationStagePayload.TYPE,
                MummificationStagePayload.STREAM_CODEC,
                D4CPayloads::handleMummificationStage);
        registrar.playToClient(
                LoveTrainChargeSnapshotPayload.TYPE,
                LoveTrainChargeSnapshotPayload.STREAM_CODEC,
                (payload, context) -> clientChargeSnapshotHandler.accept(payload));
        registrar.playToClient(
                AbsorbedCorpsePartsPayload.TYPE,
                AbsorbedCorpsePartsPayload.STREAM_CODEC,
                D4CPayloads::handleAbsorbedCorpseParts);
        if (D4CCorpseLight.available()) {
            registrar.playToServer(CorpseLightUsePayload.TYPE, CorpseLightUsePayload.STREAM_CODEC, (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) D4CCorpseLight.trigger(player);
            });
        }
    }

    private static void handleAbsorbedCorpseParts(AbsorbedCorpsePartsPayload payload, IPayloadContext context) {
        if (context.player().level().isClientSide()) {
            D4CCorpsePartsClient.apply(context.player(), payload.mask());
        }
    }

    public static void installClientMinionAiSelectorHandler(
            Consumer<OpenMinionAiSelectorPayload> handler) {
        clientMinionAiSelectorHandler = Objects.requireNonNull(handler);
    }

    private static void handleMinionAiSelection(
            SelectMinionAiModePayload payload,
            IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            D4CPhase2BService.selectMinionAiMode(player, payload.mode());
        }
    }

    public static void installClientDevilPalmMarkerHandler(
            Consumer<DevilPalmMarkerPayload> handler) {
        clientDevilPalmMarkerHandler = Objects.requireNonNull(handler);
    }

    public static void installClientOpenHandler(
            Consumer<OpenDimensionSelectorPayload> handler) {
        clientOpenHandler = Objects.requireNonNull(handler);
    }

    public static void installClientChargeSnapshotHandler(Consumer<LoveTrainChargeSnapshotPayload> handler) {
        clientChargeSnapshotHandler = Objects.requireNonNull(handler);
    }

    public static void installClientLoveTrainHandler(
            Consumer<LoveTrainPresentationPayload> handler) {
        clientLoveTrainHandler = Objects.requireNonNull(handler);
    }

    private static void handleOpenSelector(
            OpenDimensionSelectorPayload payload,
            IPayloadContext context) {
        clientOpenHandler.accept(payload);
    }

    private static void handleLoveTrainPresentation(
            LoveTrainPresentationPayload payload,
            IPayloadContext context) {
        clientLoveTrainHandler.accept(payload);
    }

    private static void handleMummificationStage(MummificationStagePayload payload, IPayloadContext context) {
        var level = context.player().level();
        if (level.isClientSide() && level.getEntity(payload.entityId()) instanceof LivingEntity entity) {
            D4CMummificationClient.apply(entity, payload.stage());
        }
    }

    private static void handleSelection(
            SelectDimensionPayload payload,
            IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            D4CDimensionTravelService.consumeSelection(
                    player,
                    payload.sessionId(),
                    payload.target());
        }
    }
}
