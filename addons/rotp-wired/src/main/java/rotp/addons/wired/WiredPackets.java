package rotp.addons.wired;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class WiredPackets {
    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(State.TYPE, State.CODEC, (state, context) -> context.enqueueWork(() -> {
            var level = context.player().level();
            if (state.dimension.equals(level.dimension().location())
                    && level.getEntity(state.userId) instanceof LivingEntity user && user.getUUID().equals(state.uuid)) {
                WiredData.of(user).apply(user, state);
            }
        }));
        registrar.playToServer(Wheel.TYPE, ByteBufCodecs.BOOL.map(Wheel::new, Wheel::out),
                (wheel, context) -> context.enqueueWork(() -> {
                    WiredData data = WiredData.of(context.player());
                    for (int slot = 0; slot < 2; slot++) {
                        if (data.active() && data.held(slot)) data.hold(slot, wheel.out ? 1 : -1);
                    }
                }));
        registrar.playToServer(Mouth.TYPE, ByteBufCodecs.BOOL.map(Mouth::new, Mouth::open),
                (choice, context) -> context.enqueueWork(() -> {
                    WiredData data = WiredData.of(context.player());
                    data.mouth(choice.open);
                    if (data.active()) data.publish(context.player());
                }));
    }

    record Wheel(boolean out) implements CustomPacketPayload {
        static final Type<Wheel> TYPE = new Type<>(WiredAddon.id("wired_reel"));
        @Override public Type<Wheel> type() { return TYPE; }
    }

    record Mouth(boolean open) implements CustomPacketPayload {
        static final Type<Mouth> TYPE = new Type<>(WiredAddon.id("wired_mouth"));
        @Override public Type<Mouth> type() { return TYPE; }
    }

    record State(ResourceLocation dimension, UUID uuid, int userId, boolean active, boolean mouth,
                 Vec3 surface, Vec3 exit, int left, int right, int mask) implements CustomPacketPayload {
        static final Type<State> TYPE = new Type<>(WiredAddon.id("wired_state"));
        static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.ofMember(State::write, State::read);

        int hookId(int slot) { return slot == 0 ? left : right; }
        @Override public Type<State> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeUUID(uuid);
            buf.writeVarInt(userId);
            buf.writeBoolean(active);
            buf.writeBoolean(mouth);
            buf.writeNullable(surface, (out, pos) -> out.writeVec3(pos));
            buf.writeNullable(exit, (out, pos) -> out.writeVec3(pos));
            buf.writeVarInt(left);
            buf.writeVarInt(right);
            buf.writeByte(mask);
        }

        private static State read(RegistryFriendlyByteBuf buf) {
            return new State(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(), buf.readBoolean(),
                    buf.readBoolean(), buf.readNullable(in -> in.readVec3()),
                    buf.readNullable(in -> in.readVec3()), buf.readVarInt(), buf.readVarInt(), buf.readUnsignedByte());
        }
    }
}
