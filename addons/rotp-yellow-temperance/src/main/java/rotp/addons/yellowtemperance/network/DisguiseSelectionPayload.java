package rotp.addons.yellowtemperance.network;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import com.mojang.authlib.GameProfile;

import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.entity.EntityStandType;

import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.disguise.DisguiseMode;
import rotp.addons.yellowtemperance.disguise.DisguisePolicy;
import rotp.addons.yellowtemperance.entity.YellowTemperanceControllerEntity;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record DisguiseSelectionPayload(
        byte modeId,
        String selection) implements CustomPacketPayload {
    public static final int MAX_SELECTION_LENGTH = 256;
    public static final Type<DisguiseSelectionPayload> TYPE =
            new Type<>(YellowTemperanceAddon.id("select_disguise"));
    public static final StreamCodec<
            RegistryFriendlyByteBuf, DisguiseSelectionPayload>
            STREAM_CODEC = StreamCodec.ofMember(
                    DisguiseSelectionPayload::write,
                    DisguiseSelectionPayload::new);

    public DisguiseSelectionPayload {
        if (selection == null
                || selection.length() > MAX_SELECTION_LENGTH) {
            throw new IllegalArgumentException(
                    "Invalid disguise selection length");
        }
    }

    private DisguiseSelectionPayload(RegistryFriendlyByteBuf buffer) {
        this(
                buffer.readByte(),
                buffer.readUtf(MAX_SELECTION_LENGTH));
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeByte(modeId);
        buffer.writeUtf(selection, MAX_SELECTION_LENGTH);
    }

    private static final String NAME_PREFIX = "name:";

    public static DisguiseSelectionPayload playerName(String name) {
        return new DisguiseSelectionPayload(DisguiseMode.PLAYER.id(), NAME_PREFIX + name);
    }

    public static DisguiseSelectionPayload searchHelper(boolean enabled) {
        return new DisguiseSelectionPayload(DisguiseMode.NONE.id(), enabled ? "helper:on" : "helper:off");
    }

    public static void handle(
            DisguiseSelectionPayload payload,
            IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            payload.select(player);
        }
    }

    public static void select(
            ServerPlayer player, byte modeId, String selection) {
        new DisguiseSelectionPayload(modeId, selection).select(player);
    }

    private void select(ServerPlayer player) {
        select(player,
                id -> player.server.getPlayerList().getPlayer(id),
                SkullBlockEntity::fetchGameProfile);
    }

    void select(ServerPlayer player, Function<UUID, ServerPlayer> online,
            Function<String, CompletableFuture<Optional<GameProfile>>> resolve) {
        if (modeId == DisguiseMode.NONE.id() && (selection.equals("helper:on") || selection.equals("helper:off"))) {
            boolean enabled = selection.equals("helper:on");
            Boolean previous = player.getExistingDataOrNull(YellowTemperanceAddon.SEARCH_HELPER);
            boolean wasEnabled = previous == null || previous;
            if (wasEnabled != enabled) {
                player.setData(YellowTemperanceAddon.SEARCH_HELPER, enabled);
            }
            return;
        }
        DisguiseMode mode = DisguiseMode.byId(modeId);
        YellowTemperanceControllerEntity controller =
                YellowTemperanceAddon.controller(player);
        long gameTime = player.level().getGameTime();
        if (controller == null
                || !controller.canAcceptSelection(mode, gameTime)
                || !controller.acquireSelectionPermit(gameTime)) {
            return;
        }
        switch (mode) {
            case ENTITY -> applyEntity(
                    controller, player, selection);
            case PLAYER -> {
                if (selection.startsWith(NAME_PREFIX)) {
                    String name = selection.substring(NAME_PREFIX.length());
                    if (name.isEmpty() || !StringUtil.isValidPlayerName(name)) {
                        return;
                    }
                    ServerPlayer connected = player.server.getPlayerList().getPlayerByName(name);
                    if (connected != null) {
                        controller.applyPlayerProfile(connected.getGameProfile(), name);
                        return;
                    }
                    var receive = controller.profileReceiver(name);
                    CompletableFuture.completedFuture(name)
                            .thenCompose(resolve)
                            .exceptionally(error -> Optional.empty())
                            .thenAcceptAsync(result -> receive.accept(resolvedProfile(name, result)), player.server);
                }
                else {
                    applyPlayer(controller, online, selection);
                }
            }
            case STAND, STAND_SELF -> applyStand(
                    controller, mode, selection);
            case NONE -> {
            }
        }
    }

    private static GameProfile resolvedProfile(String name, Optional<GameProfile> result) {
        // The profile cache can synthesize an offline player using its lowercase lookup key.
        return result.filter(profile -> profile.getProperties().containsKey("textures")
                || !profile.getId().equals(UUIDUtil.createOfflinePlayerUUID(profile.getName())))
                .orElseGet(() -> UUIDUtil.createOfflineProfile(name));
    }

    private static void applyEntity(
            YellowTemperanceControllerEntity controller,
            ServerPlayer player,
            String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        EntityType<?> type = DisguisePolicy.entityType(
                id, player.level());
        if (id != null && type != null
                && id.equals(EntityType.getKey(type))) {
            controller.applyEntityOrStandDisguise(
                    DisguiseMode.ENTITY,
                    id,
                    type.getDimensions());
        }
    }

    private static void applyPlayer(
            YellowTemperanceControllerEntity controller,
            Function<UUID, ServerPlayer> online,
            String value) {
        UUID id;
        try {
            id = UUID.fromString(value);
        }
        catch (IllegalArgumentException notAnId) {
            // Only a changed client sends this.
            return;
        }
        ServerPlayer target = online.apply(id);
        if (target != null) {
            controller.applyPlayerDisguise(target);
        }
    }

    private static void applyStand(
            YellowTemperanceControllerEntity controller,
            DisguiseMode mode,
            String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        Object stand = id != null
                ? JojoRegistries.DEFAULT_STANDS_REG
                        .getOptional(id).orElse(null)
                : null;
        if (DisguisePolicy.isAllowedStand(id, stand)
                && stand instanceof EntityStandType entityStandType) {
            if (mode == DisguiseMode.STAND) {
                controller.applyBesideStand(id);
            }
            else {
                controller.applyEntityOrStandDisguise(
                        mode,
                        id,
                        entityStandType.getEntityType().getDimensions());
            }
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
