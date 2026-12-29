package rotp.addons.d4c.network;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CCorpseFinderService;
import rotp.addons.d4c.D4CCorpseLight;
import rotp.addons.d4c.D4CCorpseSlots;
import rotp.addons.d4c.D4CPhase2BService;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.addons.d4c.client.D4CCorpsePartsClient;
import rotp.addons.d4c.client.D4CCustodyClient;
import rotp.addons.d4c.client.D4CMummificationClient;
import rotp.addons.d4c.travel.D4CDimensionTravelService;
import rotp.core.subsystems.entityglow.EntityGlowChannel;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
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
    private static Consumer<OpenCompanionCorpsePayload> clientCompanionCorpseHandler = payload -> {};
    private static Runnable clientOwnCorpseHandler = () -> {};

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
        registrar.playToClient(
                SaintCorpseXrayGlowPayload.TYPE,
                SaintCorpseXrayGlowPayload.STREAM_CODEC,
                D4CPayloads::handleMalice);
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
        registrar.playToClient(ReleasedStandPayload.TYPE, ReleasedStandPayload.STREAM_CODEC,
                (payload, context) -> context.player().displayClientMessage(payload.message(true), true));
        registrar.playToServer(OpenCorpsePanelRequestPayload.TYPE, OpenCorpsePanelRequestPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        D4CCorpseSlots.requestPanel(player, payload.targetId());
                    }
                });
        registrar.playToClient(OpenOwnCorpsePayload.TYPE, OpenOwnCorpsePayload.STREAM_CODEC,
                (payload, context) -> clientOwnCorpseHandler.run());
        registrar.playToServer(ExtractCorpsePartPayload.TYPE, ExtractCorpsePartPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        D4CCorpseSlots.extractToInventory(player, payload.partId());
                    }
                });
        registrar.playToClient(OpenCompanionCorpsePayload.TYPE, OpenCompanionCorpsePayload.STREAM_CODEC,
                (payload, context) -> clientCompanionCorpseHandler.accept(payload));
        registrar.playToServer(AbsorbCompanionCorpsePayload.TYPE, AbsorbCompanionCorpsePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer owner) {
                        D4CCorpseSlots.absorbCompanion(owner, payload.petId(), payload.slot(), payload.itemId());
                    }
                });
        registrar.playToServer(ExtractCompanionCorpsePartPayload.TYPE, ExtractCompanionCorpsePartPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer owner) {
                        D4CCorpseSlots.extractCompanion(owner, payload.petId(), payload.partId());
                    }
                });
        registrar.playToServer(AllowCompanionVesselPayload.TYPE, AllowCompanionVesselPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer owner) {
                        D4CCorpseSlots.allowVessel(owner, payload.petId(), payload.allowed());
                    }
                });
        registrar.playToClient(CustodyViewPayload.TYPE, CustodyViewPayload.STREAM_CODEC, (payload, context) -> {
            if (context.player().level().isClientSide()) D4CCustodyClient.accept(context.player(), payload);
        });
        registrar.playToServer(CorpseFinderRequestPayload.TYPE, CorpseFinderRequestPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        D4CCorpseFinderService.requestGuidance(player);
                    }
                });
        if (D4CCorpseLight.available()) {
            registrar.playToServer(CorpseLightUsePayload.TYPE, CorpseLightUsePayload.STREAM_CODEC, (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) D4CCorpseLight.trigger(player);
            });
        }
    }

    private static void handleMalice(SaintCorpseXrayGlowPayload payload, IPayloadContext context) {
        var level = context.player().level();
        if (!level.isClientSide() || !payload.glowing()) return;
        // The glow channel includes the tick of receipt and the last tick in its duration.
        for (int id : payload.entityIds()) {
            EntityGlowChannel.SENSED_THREAT.apply(level.getEntity(id), OptionalInt.empty(), 2 * 20 - 1);
        }
    }

    private static void handleAbsorbedCorpseParts(AbsorbedCorpsePartsPayload payload, IPayloadContext context) {
        if (context.player().level().isClientSide()) {
            D4CCorpsePartsClient.apply(context.player(), payload.mask());
        }
    }

    public static boolean openOwnCorpse(ServerPlayer player) {
        if (!canReceive(player, OpenOwnCorpsePayload.TYPE)) return false;
        PacketDistributor.sendToPlayer(player, OpenOwnCorpsePayload.INSTANCE);
        return true;
    }

    public static boolean canOpenCompanionCorpse(ServerPlayer owner) {
        return D4CLoveTrainVessel.supportsCorpsePanel(type -> canReceive(owner, type));
    }

    public static boolean openCompanionCorpse(ServerPlayer owner, LivingEntity companion) {
        return sendCompanionCorpse(owner, companion, false);
    }

    public static boolean refreshCompanionCorpse(ServerPlayer owner, LivingEntity companion) {
        return sendCompanionCorpse(owner, companion, true);
    }

    private static boolean sendCompanionCorpse(ServerPlayer owner, LivingEntity companion, boolean refresh) {
        if (!canOpenCompanionCorpse(owner)) {
            return false;
        }
        Optional<Boolean> vesselAllowed = D4CLoveTrainVessel.mangaMode() && D4CLoveTrainVessel.requiresAllow(companion)
                ? Optional.of(D4CLoveTrainVessel.isAllowed(companion)) : Optional.empty();
        PacketDistributor.sendToPlayer(owner, new OpenCompanionCorpsePayload(companion.getId(), companion.getUUID(),
                companion.getDisplayName(), D4CSaintCorpse.absorbedMask(companion), vesselAllowed, refresh));
        return true;
    }

    public static void installClientCompanionCorpseHandler(Consumer<OpenCompanionCorpsePayload> handler) {
        clientCompanionCorpseHandler = Objects.requireNonNull(handler);
    }

    public static void installClientOwnCorpseHandler(Runnable handler) {
        clientOwnCorpseHandler = Objects.requireNonNull(handler);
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
