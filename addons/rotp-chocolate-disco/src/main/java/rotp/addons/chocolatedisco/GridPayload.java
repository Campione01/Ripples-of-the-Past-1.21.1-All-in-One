package rotp.addons.chocolatedisco;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Immutable full state for a specific summon, including its original animation times. */
record GridPayload(ResourceLocation dimension, int userId, UUID userUuid, int effectId,
                   BlockPos origin, Direction facing, int cell, int trackedId, boolean anchored,
                   boolean selecting, long selectionTime, long pressTime, int source, int destination,
                   long flashTime, int width, int rows, boolean suppressed, boolean locked, boolean economy) implements CustomPacketPayload {
    static final Type<GridPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ChocolateDiscoAddon.MOD_ID, "grid_state"));
    static final StreamCodec<FriendlyByteBuf, GridPayload> CODEC =
            StreamCodec.ofMember(GridPayload::write, GridPayload::read);

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(TYPE, CODEC, (packet, context) -> packet.apply(context.player().level()));
    }

    static GridPayload snapshot(LivingEntity user, int effectId, GridData state) {
        return new GridPayload(user.level().dimension().location(), user.getId(), user.getUUID(), effectId,
                state.origin, state.facing, state.cell, state.trackedId, state.anchored, state.selecting,
                state.selectionTime, state.pressTime, state.source, state.destination, state.flashTime,
                state.width, state.rows, state.suppressed, state.locked, state.economy);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(dimension);
        buf.writeVarInt(userId);
        buf.writeUUID(userUuid);
        buf.writeVarInt(effectId);
        buf.writeBlockPos(origin);
        buf.writeEnum(facing);
        buf.writeVarInt(cell);
        buf.writeVarInt(trackedId);
        buf.writeBoolean(anchored);
        buf.writeBoolean(selecting);
        buf.writeVarLong(selectionTime);
        buf.writeVarLong(pressTime);
        buf.writeVarInt(source);
        buf.writeVarInt(destination);
        buf.writeVarLong(flashTime);
        buf.writeVarInt(width);
        buf.writeVarInt(rows);
        buf.writeBoolean(suppressed);
        buf.writeBoolean(locked);
        buf.writeBoolean(economy);
    }

    private static GridPayload read(FriendlyByteBuf buf) {
        return new GridPayload(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(), buf.readVarInt(),
                buf.readBlockPos(), buf.readEnum(Direction.class), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean(), buf.readBoolean(), buf.readVarLong(), buf.readVarLong(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarLong(),
                buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean());
    }

    private void apply(Level level) {
        if (!dimension.equals(level.dimension().location()) || !(level.getEntity(userId) instanceof LivingEntity user)
                || !userUuid.equals(user.getUUID())) return;
        DiscoGrid grid = DiscoView.grid(user);
        if (grid != null && grid.getId() == effectId) {
            grid.apply(this);
        }
    }

    @Override
    public Type<GridPayload> type() {
        return TYPE;
    }
}
