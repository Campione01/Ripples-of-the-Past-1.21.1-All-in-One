package rotp.addons.softandwet;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.softandwet.plunder.PlunderedState;
import rotp.addons.softandwet.shooting.Shooting;

public final class SoftAndWetPayloads {
    private SoftAndWetPayloads() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(PlunderPick.TYPE, PlunderPick.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && SoftAndWetSelection.pick(player, payload.index())) {
                Shooting.sync(player);
            }
        });
        registrar.playToClient(ShootingState.TYPE, ShootingState.CODEC, (payload, context) -> {
            LivingEntity player = context.player();
            player.setData(SoftAndWetAddon.PLUNDER_SELECTION, payload.plunderIndex());
            Shooting.acceptClientState(player, payload.shooting(), payload.heat(), payload.spin(),
                    payload.spinTicks(), payload.overheated());
        });
        registrar.playToClient(Plundered.TYPE, Plundered.CODEC, (payload, context) -> {
            Entity entity = context.player().level().getEntity(payload.entityId());
            if (entity instanceof LivingEntity living) {
                living.setData(SoftAndWetAddon.PLUNDERED, payload.state());
            }
        });
        registrar.playToClient(ShootingPose.TYPE, ShootingPose.CODEC, (payload, context) -> {
            Entity entity = context.player().level().getEntity(payload.entityId());
            // the local player's own mode comes whole with ShootingState
            if (entity instanceof LivingEntity living && entity != context.player()) {
                Shooting.acceptClientPose(living, payload.shooting());
            }
        });
    }

    /** Tells the players who see the user (not the user, who has ShootingState) that shooting mode began or ended. */
    public static void syncShootingPose(LivingEntity user, boolean shooting) {
        if (!user.level().isClientSide()) {
            PacketDistributor.sendToPlayersTrackingEntity(user, new ShootingPose(user.getId(), shooting));
        }
    }

    public static void sendShootingPose(ServerPlayer player, LivingEntity user, boolean shooting) {
        if (player.connection != null && player != user) {
            PacketDistributor.sendToPlayer(player, new ShootingPose(user.getId(), shooting));
        }
    }

    public static void sendShooting(ServerPlayer player, boolean shooting, float heat,
            float spin, int spinTicks, boolean overheated) {
        if (player.connection != null) {
            PacketDistributor.sendToPlayer(player, new ShootingState(
                    shooting, heat, spin, spinTicks, overheated, SoftAndWetSelection.selectedIndex(player)));
        }
    }

    public static void syncPlundered(LivingEntity target, PlunderedState state) {
        if (!target.level().isClientSide() && (!(target instanceof ServerPlayer player) || player.connection != null)) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(target, new Plundered(target.getId(), state));
        }
    }

    public static void sendPlundered(ServerPlayer player, LivingEntity target, PlunderedState state) {
        if (player.connection != null) {
            PacketDistributor.sendToPlayer(player, new Plundered(target.getId(), state));
        }
    }

    public record PlunderPick(int index) implements CustomPacketPayload {
        public static final Type<PlunderPick> TYPE = new Type<>(SoftAndWetAddon.id("plunder_pick"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PlunderPick> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, PlunderPick::index, PlunderPick::new);

        @Override public Type<PlunderPick> type() { return TYPE; }
    }

    public record ShootingState(boolean shooting, float heat, float spin,
            int spinTicks, boolean overheated, int plunderIndex) implements CustomPacketPayload {
        public static final Type<ShootingState> TYPE = new Type<>(SoftAndWetAddon.id("shooting_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShootingState> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ShootingState::shooting,
                ByteBufCodecs.FLOAT, ShootingState::heat,
                ByteBufCodecs.FLOAT, ShootingState::spin,
                ByteBufCodecs.VAR_INT, ShootingState::spinTicks,
                ByteBufCodecs.BOOL, ShootingState::overheated,
                ByteBufCodecs.VAR_INT, ShootingState::plunderIndex,
                ShootingState::new);

        @Override public Type<ShootingState> type() { return TYPE; }
    }

    public record Plundered(int entityId, PlunderedState state) implements CustomPacketPayload {
        public static final Type<Plundered> TYPE = new Type<>(SoftAndWetAddon.id("plundered_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Plundered> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Plundered::entityId, PlunderedState.STREAM_CODEC, Plundered::state, Plundered::new);

        @Override public Type<Plundered> type() { return TYPE; }
    }

    /** Whether a Soft and Wet user is in shooting mode, for the clients that see them: their Stand holds the stance. */
    public record ShootingPose(int entityId, boolean shooting) implements CustomPacketPayload {
        public static final Type<ShootingPose> TYPE = new Type<>(SoftAndWetAddon.id("shooting_pose"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShootingPose> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ShootingPose::entityId, ByteBufCodecs.BOOL, ShootingPose::shooting,
                ShootingPose::new);

        @Override public Type<ShootingPose> type() { return TYPE; }
    }
}
