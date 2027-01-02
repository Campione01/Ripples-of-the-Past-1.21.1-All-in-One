package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.*;

import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.entityaction.HeldInput;

@EventBusSubscriber(modid = TwentiethCenturyBoyAddon.MOD_ID)
final class DefenseState {
    UUID summonId;
    String mode = "";
    long writeStart;
    long writeEnd;
    double speed;
    boolean worn;
    boolean anchored;
    long started;
    long protectedAt;
    long impactEnd;
    boolean heavyImpact; // Only the server emits the material particles.
    long nextLightImpact; // Server only.
    long releaseEnd;
    long anchorDue;
    HeldInput hold;

    static DefenseState find(LivingEntity user) {
        return user.hasData(STATE) ? user.getData(STATE) : null;
    }

    String activeMode(LivingEntity user) {
        return !mode.isEmpty() && GroundLayers.now(user) < writeEnd ? mode : "";
    }

    boolean hasSuitWrite(LivingEntity user) {
        return switch (activeMode(user)) {
            case "mobile", "armor", "kneel", "stasis" -> true;
            default -> false;
        };
    }

    static void enter(LivingEntity user) {
        DefenseState state = user.getData(STATE);
        state.summonId = UUID.randomUUID();
        state.releaseEnd = 0;
        state.impactEnd = 0;
        state.worn = true;
        state.started = user.level().getGameTime();
        state.protectedAt = state.started + 2;
        user.stopUsingItem();
        user.stopRiding();
        if (user instanceof ServerPlayer player && player.isFallFlying()) {
            player.stopFallFlying();
        }
        user.setSprinting(false);
        user.setDeltaMovement(new Vec3(0, Math.min(0, user.getDeltaMovement().y), 0));
        user.hurtMarked = true;
        state.send(user);
    }

    static void release(LivingEntity user) {
        DefenseState state = user.getData(STATE);
        PowerEffectImmunity.unprotect(AnchorLock.ID, user);
        state.worn = false;
        state.anchored = false;
        state.hold = null;
        state.impactEnd = 0;
        state.releaseEnd = user.level().getGameTime() + 5;
        state.send(user);
    }

    void send(LivingEntity user) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, snapshot(user));
    }

    void sendTo(LivingEntity user, ServerPlayer viewer) {
        PacketDistributor.sendToPlayer(viewer, snapshot(user));
    }

    private Snapshot snapshot(LivingEntity user) {
        return new Snapshot(user.level().dimension().location(), user.getId(), user.getUUID(),
                worn, anchored, started, protectedAt, impactEnd, releaseEnd, mode, writeStart, writeEnd, speed);
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof LivingEntity user) {
            DefenseState state = find(user);
            if (state != null) {
                PacketDistributor.sendToPlayer(viewer, state.snapshot(user));
            }
        }
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer user && find(user) != null) {
            find(user).send(user);
        }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(Snapshot.TYPE, Snapshot.CODEC,
                (snapshot, context) -> snapshot.apply(context.player().level()));
    }

    private record Snapshot(ResourceLocation dimension, int entityId, UUID uuid, boolean worn,
            boolean anchored, long started, long protectedAt, long impactEnd, long releaseEnd,
            String mode, long writeStart, long writeEnd, double speed)
            implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(TwentiethCenturyBoyAddon.id("stance"));
        static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.ofMember(
                Snapshot::write, buf -> new Snapshot(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(),
                        buf.readBoolean(), buf.readBoolean(), buf.readLong(), buf.readLong(), buf.readLong(), buf.readLong(),
                        buf.readUtf(), buf.readLong(), buf.readLong(), buf.readDouble()));

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeVarInt(entityId);
            buf.writeUUID(uuid);
            buf.writeBoolean(worn);
            buf.writeBoolean(anchored);
            buf.writeLong(started);
            buf.writeLong(protectedAt);
            buf.writeLong(impactEnd);
            buf.writeLong(releaseEnd);
            buf.writeUtf(mode);
            buf.writeLong(writeStart);
            buf.writeLong(writeEnd);
            buf.writeDouble(speed);
        }

        void apply(Level level) {
            if (dimension.equals(level.dimension().location()) && level.getEntity(entityId) instanceof LivingEntity user
                    && uuid.equals(user.getUUID())) {
                DefenseState state = new DefenseState();
                state.worn = worn;
                state.anchored = anchored;
                state.started = started;
                state.protectedAt = protectedAt;
                state.impactEnd = impactEnd;
                state.releaseEnd = releaseEnd;
                state.mode = mode;
                state.writeStart = writeStart;
                state.writeEnd = writeEnd;
                state.speed = speed;
                user.setData(STATE, state);
            }
        }

        @Override
        public Type<Snapshot> type() {
            return TYPE;
        }
    }
}
