package rotp.addons.scarymonsters.network;

import java.util.ArrayList;
import java.util.List;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.command.DinosaurCommand;
import rotp.addons.scarymonsters.command.DinosaurCommand.Active;
import rotp.addons.scarymonsters.command.DinosaurCommand.Row;
import rotp.core.api.creature.OrderParam;

/** The user's dinosaurs and their live orders, for his own order panel; kept here until the panel reads it. */
public record DinosaurRosterPayload(List<Row> rows) implements CustomPacketPayload {
    public static final Type<DinosaurRosterPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_roster"));
    private static final int MAX_ORDERS = 8;
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurRosterPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DinosaurRosterPayload decode(RegistryFriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count > DinosaurCommand.MAX_ROWS) throw new DecoderException("Roster too long: " + count);
            List<Row> rows = new ArrayList<>(count);
            for (int row = 0; row < count; row++) {
                int id = buffer.readVarInt();
                var kind = buffer.readResourceLocation();
                String size = buffer.readUtf(16);
                float health = buffer.readFloat();
                float maxHealth = buffer.readFloat();
                boolean hidden = buffer.readBoolean();
                int orderCount = buffer.readVarInt();
                if (orderCount < 0 || orderCount > MAX_ORDERS) throw new DecoderException("Too many orders: " + orderCount);
                List<Active> orders = new ArrayList<>(orderCount);
                for (int order = 0; order < orderCount; order++) {
                    orders.add(new Active(buffer.readResourceLocation(), buffer.readVarInt(),
                            buffer.readUtf(OrderParam.MAX_MODE_LENGTH), buffer.readBoolean()));
                }
                rows.add(new Row(id, kind, size, health, maxHealth, hidden, List.copyOf(orders)));
            }
            return new DinosaurRosterPayload(List.copyOf(rows));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, DinosaurRosterPayload payload) {
            buffer.writeVarInt(payload.rows().size());
            for (Row row : payload.rows()) {
                buffer.writeVarInt(row.entityId());
                buffer.writeResourceLocation(row.kind());
                buffer.writeUtf(row.size(), 16);
                buffer.writeFloat(row.health());
                buffer.writeFloat(row.maxHealth());
                buffer.writeBoolean(row.hidden());
                List<Active> orders = row.orders().subList(0, Math.min(MAX_ORDERS, row.orders().size()));
                buffer.writeVarInt(orders.size());
                for (Active order : orders) {
                    buffer.writeResourceLocation(order.id());
                    buffer.writeVarInt(order.ticksLeft());
                    buffer.writeUtf(order.mode(), OrderParam.MAX_MODE_LENGTH);
                    buffer.writeBoolean(order.unlimited());
                }
            }
        }
    };

    private static volatile List<Row> latest = List.of();
    private static volatile int received;

    public static void send(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new DinosaurRosterPayload(DinosaurCommand.roster(player)));
    }

    public static void handle(DinosaurRosterPayload payload, IPayloadContext context) {
        latest = payload.rows();
        received++;
    }

    /** The last roster this client was sent. */
    public static List<Row> latest() {
        return latest;
    }

    /** How many rosters this client has been sent, so a panel sees a new one. */
    public static int received() {
        return received;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
