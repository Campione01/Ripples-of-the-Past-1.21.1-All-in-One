package rotp.addons.scarymonsters.network;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.skill.CostClass;
import rotp.addons.scarymonsters.skill.MakeDinosaurCosts;

/**
 * Make Dinosaur's numbers for its user (design 0.6.4): each class's cost, his live dinosaurs of it and its cap at his
 * Resolve, for the Choose Dinosaur screen's tabs; sent when the screen opens and kept until it reads them.
 */
public record MakeDinosaurCostsPayload(Map<CostClass, Line> lines) implements CustomPacketPayload {
    public static final Type<MakeDinosaurCostsPayload> TYPE = new Type<>(ScaryMonstersAddon.id("make_dinosaur_costs"));

    /** One class: its stamina, the user's live dinosaurs of it, its cap now, and the next Resolve that raises it (-1). */
    public record Line(float cost, int used, int cap, int nextRise) {}

    public static final StreamCodec<RegistryFriendlyByteBuf, MakeDinosaurCostsPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public MakeDinosaurCostsPayload decode(RegistryFriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count > CostClass.values().length) throw new DecoderException("Too many classes: " + count);
            Map<CostClass, Line> lines = new EnumMap<>(CostClass.class);
            for (int i = 0; i < count; i++) {
                CostClass costClass = buffer.readEnum(CostClass.class);
                lines.put(costClass, new Line(buffer.readFloat(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));
            }
            return new MakeDinosaurCostsPayload(Map.copyOf(lines));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, MakeDinosaurCostsPayload payload) {
            var entries = new ArrayList<>(payload.lines().entrySet());
            buffer.writeVarInt(entries.size());
            for (var entry : entries) {
                buffer.writeEnum(entry.getKey());
                buffer.writeFloat(entry.getValue().cost());
                buffer.writeVarInt(entry.getValue().used());
                buffer.writeVarInt(entry.getValue().cap());
                buffer.writeVarInt(entry.getValue().nextRise());
            }
        }
    };

    private static volatile Map<CostClass, Line> latest = Map.of();

    /** The numbers as the server has them now for this user. */
    public static MakeDinosaurCostsPayload of(ServerPlayer player) {
        int resolve = MakeDinosaurCosts.resolve(player);
        Map<CostClass, Line> lines = new EnumMap<>(CostClass.class);
        for (CostClass costClass : CostClass.values()) {
            lines.put(costClass, new Line(MakeDinosaurCosts.stamina(java.util.Set.of(costClass), false),
                    MakeDinosaurCosts.used(player, costClass), MakeDinosaurCosts.cap(costClass, resolve),
                    MakeDinosaurCosts.nextRise(costClass, resolve)));
        }
        return new MakeDinosaurCostsPayload(Map.copyOf(lines));
    }

    public static void send(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, of(player));
    }

    public static void handle(MakeDinosaurCostsPayload payload, IPayloadContext context) {
        latest = payload.lines();
    }

    /** The client's last numbers. */
    public static Map<CostClass, Line> latest() {
        return latest;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
