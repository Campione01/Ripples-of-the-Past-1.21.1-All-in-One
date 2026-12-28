package rotp.addons.heyya;

import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Movement prediction needs only the effective window and its original mount. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record DetourSnapshot(int id, UUID rider, ResourceLocation dimension, long until, boolean grant,
                             UUID mount) implements CustomPacketPayload {
    private static final Type<DetourSnapshot> TYPE = new Type<>(HeyYaMod.id("detour_snapshot"));
    private static final StreamCodec<RegistryFriendlyByteBuf, DetourSnapshot> CODEC =
            StreamCodec.ofMember(DetourSnapshot::write, DetourSnapshot::read);

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC, DetourSnapshot::handle);
    }

    static DetourSnapshot of(LivingEntity rider, CompoundTag state) {
        return new DetourSnapshot(rider.getId(), rider.getUUID(), rider.level().dimension().location(),
                state == null ? 0 : state.getLong("Until"), state != null && state.getBoolean("Grant"),
                state != null && state.hasUUID("Mount") ? state.getUUID("Mount") : null);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(id);
        buf.writeUUID(rider);
        buf.writeResourceLocation(dimension);
        buf.writeVarLong(until);
        buf.writeBoolean(grant);
        buf.writeNullable(mount, (buffer, uuid) -> buffer.writeUUID(uuid));
    }

    private static DetourSnapshot read(RegistryFriendlyByteBuf buf) {
        return new DetourSnapshot(buf.readVarInt(), buf.readUUID(), buf.readResourceLocation(), buf.readVarLong(),
                buf.readBoolean(), buf.readNullable(buffer -> buffer.readUUID()));
    }

    private static void handle(DetourSnapshot snapshot, IPayloadContext context) {
        var level = context.player().level();
        if (level.dimension().location().equals(snapshot.dimension)
                && level.getEntity(snapshot.id) instanceof LivingEntity rider
                && rider.getUUID().equals(snapshot.rider)) {
            DetourWrite.predict(rider, snapshot.until, snapshot.grant, snapshot.mount);
        }
    }

    @Override public Type<DetourSnapshot> type() { return TYPE; }
}
