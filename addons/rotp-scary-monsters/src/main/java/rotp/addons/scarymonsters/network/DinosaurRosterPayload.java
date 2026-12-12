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
public record DinosaurRosterPayload(List<Row> rows, boolean first, boolean last) implements CustomPacketPayload {
    public static final Type<DinosaurRosterPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_roster"));
    private static final int ROWS_PER_PACKET = 32;
    private static final int MAX_ORDERS = 8;
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurRosterPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DinosaurRosterPayload decode(RegistryFriendlyByteBuf buffer) {
            boolean first = buffer.readBoolean();
            boolean last = buffer.readBoolean();
            int count = buffer.readVarInt();
            if (count < 0 || count > ROWS_PER_PACKET) throw new DecoderException("Too many roster rows: " + count);
            List<Row> rows = new ArrayList<>(count);
            for (int row = 0; row < count; row++) {
                int id = buffer.readVarInt();
                var uuid = buffer.readUUID();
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
                rows.add(new Row(id, uuid, kind, size, health, maxHealth, hidden, List.copyOf(orders)));
            }
            return new DinosaurRosterPayload(rows, first, last);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, DinosaurRosterPayload payload) {
            buffer.writeBoolean(payload.first());
            buffer.writeBoolean(payload.last());
            buffer.writeVarInt(payload.rows().size());
            for (Row row : payload.rows()) {
                buffer.writeVarInt(row.entityId());
                buffer.writeUUID(row.uuid());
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
    private static List<Row> receiving;

    public DinosaurRosterPayload {
        rows = List.copyOf(rows);
        if (rows.size() > ROWS_PER_PACKET) throw new IllegalArgumentException("Too many roster rows: " + rows.size());
    }

    public DinosaurRosterPayload(List<Row> rows) {
        this(rows, true, true);
    }

    public static void send(ServerPlayer player) {
        List<Row> rows = DinosaurCommand.roster(player);
        if (rows.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new DinosaurRosterPayload(rows));
            return;
        }
        for (int start = 0; start < rows.size(); start += ROWS_PER_PACKET) {
            int end = Math.min(start + ROWS_PER_PACKET, rows.size());
            PacketDistributor.sendToPlayer(player,
                    new DinosaurRosterPayload(rows.subList(start, end), start == 0, end == rows.size()));
        }
    }

    public static void handle(DinosaurRosterPayload payload, IPayloadContext context) {
        if (payload.first()) receiving = new ArrayList<>();
        if (receiving == null) return;
        receiving.addAll(payload.rows());
        if (payload.last()) {
            latest = List.copyOf(receiving);
            receiving = null;
            received++;
        }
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
