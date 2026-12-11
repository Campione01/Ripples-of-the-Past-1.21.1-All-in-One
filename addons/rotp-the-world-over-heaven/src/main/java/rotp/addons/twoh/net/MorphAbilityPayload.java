package rotp.addons.twoh.net;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public final class MorphAbilityPayload {
    private MorphAbilityPayload() {}

    public record Use(int slot) implements CustomPacketPayload {
        public static final Type<Use> TYPE = new Type<>(TheWorldOverHeavenAddon.id("morph_ability"));
        public static final StreamCodec<FriendlyByteBuf, Use> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Use::slot, Use::new);

        @Override
        public Type<Use> type() {
            return TYPE;
        }
    }

    public record Slot(ResourceLocation abilityId, int remainingTicks, int cooldownTicks) {
        public Slot {
            Objects.requireNonNull(abilityId);
            if (remainingTicks < 0 || cooldownTicks < remainingTicks) {
                throw new IllegalArgumentException("Invalid morph cooldown");
            }
        }

        private static void write(FriendlyByteBuf buffer, @Nullable Slot slot) {
            buffer.writeBoolean(slot != null);
            if (slot != null) {
                buffer.writeResourceLocation(slot.abilityId);
                buffer.writeVarInt(slot.remainingTicks);
                buffer.writeVarInt(slot.cooldownTicks);
            }
        }

        @Nullable
        private static Slot read(FriendlyByteBuf buffer) {
            return buffer.readBoolean()
                    ? new Slot(buffer.readResourceLocation(), buffer.readVarInt(), buffer.readVarInt())
                    : null;
        }
    }

    public record State(@Nullable Slot primary, @Nullable Slot secondary, boolean usable) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(TheWorldOverHeavenAddon.id("morph_ability_state"));
        public static final StreamCodec<FriendlyByteBuf, State> STREAM_CODEC = StreamCodec.of(
                (buffer, state) -> {
                    Slot.write(buffer, state.primary);
                    Slot.write(buffer, state.secondary);
                    buffer.writeBoolean(state.usable);
                },
                buffer -> new State(Slot.read(buffer), Slot.read(buffer), buffer.readBoolean()));

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    public enum Cue { BEAM_START, BEAM_END, SONIC_BOOM, INK, BEAM_PROGRESS }

    public record Effect(Cue cue, int casterEntityId, int targetEntityId, Vec3 from, Vec3 to, int durationTicks, float radius)
            implements CustomPacketPayload {
        public static final int BEAM_CANCELLED_TICKS = -1;

        public boolean isBeamCancelled() {
            return cue == Cue.BEAM_END && durationTicks == BEAM_CANCELLED_TICKS;
        }

        public Effect(Cue cue, int casterEntityId, int targetEntityId, Vec3 from, Vec3 to, int durationTicks) {
            this(cue, casterEntityId, targetEntityId, from, to, durationTicks, 0);
        }

        public static final Type<Effect> TYPE = new Type<>(TheWorldOverHeavenAddon.id("morph_ability_fx"));
        public static final StreamCodec<FriendlyByteBuf, Effect> STREAM_CODEC = StreamCodec.of(
                (buffer, effect) -> {
                    buffer.writeEnum(effect.cue);
                    buffer.writeVarInt(effect.casterEntityId);
                    buffer.writeVarInt(effect.targetEntityId);
                    writeVec(buffer, effect.from);
                    writeVec(buffer, effect.to);
                    buffer.writeVarInt(effect.durationTicks);
                    buffer.writeFloat(effect.radius);
                },
                buffer -> new Effect(buffer.readEnum(Cue.class), buffer.readVarInt(), buffer.readVarInt(),
                        readVec(buffer), readVec(buffer), buffer.readVarInt(), buffer.readFloat()));

        @Override
        public Type<Effect> type() {
            return TYPE;
        }
    }

    private static void writeVec(FriendlyByteBuf buffer, Vec3 point) {
        buffer.writeDouble(point.x);
        buffer.writeDouble(point.y);
        buffer.writeDouble(point.z);
    }

    private static Vec3 readVec(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }
}
