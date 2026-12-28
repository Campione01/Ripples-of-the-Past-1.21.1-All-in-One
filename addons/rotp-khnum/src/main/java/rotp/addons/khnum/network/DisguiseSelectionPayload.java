package rotp.addons.khnum.network;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import com.mojang.authlib.GameProfile;

import rotp.addons.khnum.KhnumAddon;
import rotp.addons.khnum.disguise.DisguiseMode;
import rotp.addons.khnum.disguise.DisguisePolicy;
import rotp.addons.khnum.entity.KhnumControllerEntity;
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
    private static final String NAME_PREFIX = "name:";
    public static final int MAX_SELECTION_LENGTH = 256;
    public static final Type<DisguiseSelectionPayload> TYPE =
            new Type<>(KhnumAddon.id("select_disguise"));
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

    public static DisguiseSelectionPayload playerName(String name) {
        return new DisguiseSelectionPayload(DisguiseMode.PLAYER.id(), NAME_PREFIX + name);
    }

    public static void handle(
            DisguiseSelectionPayload payload,
            IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        payload.select(player, id -> player.server.getPlayerList().getPlayer(id),
                name -> player.server.getPlayerList().getPlayerByName(name), SkullBlockEntity::fetchGameProfile);
    }

    void select(ServerPlayer player, Function<UUID, ServerPlayer> online,
            Function<String, CompletableFuture<Optional<GameProfile>>> resolve) {
        select(player, online, name -> null, resolve);
    }

    void select(ServerPlayer player, Function<UUID, ServerPlayer> online, Function<String, ServerPlayer> onlineByName,
            Function<String, CompletableFuture<Optional<GameProfile>>> resolve) {
        DisguiseMode mode = DisguiseMode.byId(modeId);
        KhnumControllerEntity controller =
                KhnumAddon.controller(player);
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
                    // the name of a player online now is him, as his face is
                    ServerPlayer target = onlineByName.apply(name);
                    if (target != null) {
                        controller.applyPlayerDisguise(target);
                        return;
                    }
                    long generation = controller.selectionGeneration();
                    CompletableFuture.completedFuture(name)
                            .thenCompose(resolve)
                            .exceptionally(error -> Optional.empty())
                            .thenAcceptAsync(result -> controller.applyPlayerProfile(
                                    resolvedProfile(name, result), generation), player.server);
                }
                else {
                    applyPlayer(controller, online, selection);
                }
            }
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
            KhnumControllerEntity controller,
            ServerPlayer player,
            String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        EntityType<?> type = DisguisePolicy.entityType(
                id, player.level());
        if (id != null && type != null
                && id.equals(EntityType.getKey(type))) {
            controller.applyEntityDisguise(
                    id, type.getDimensions());
        }
    }

    private static void applyPlayer(
            KhnumControllerEntity controller,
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

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
