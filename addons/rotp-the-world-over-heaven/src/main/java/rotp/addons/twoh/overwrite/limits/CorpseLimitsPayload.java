package rotp.addons.twoh.overwrite.limits;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Gate;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Tier;

public record CorpseLimitsPayload(Map<ResourceLocation, Limits> operations,
        java.util.List<rotp.addons.twoh.overwrite.OverwritePosition.SavedPoint> returnPoints) implements CustomPacketPayload {
    private static final int MAX_TIERS = 9;

    public CorpseLimitsPayload(Map<ResourceLocation, Limits> operations) {
        this(operations, java.util.List.of());
    }
    public static final Type<CorpseLimitsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("rotp_twoh", "corpse_limits"));
    public static final StreamCodec<FriendlyByteBuf, CorpseLimitsPayload> STREAM_CODEC =
            StreamCodec.of(CorpseLimitsPayload::encode, CorpseLimitsPayload::decode);

    public CorpseLimitsPayload {
        operations = Map.copyOf(operations);
        returnPoints = java.util.List.copyOf(returnPoints);
    }

    public static CorpseLimitsPayload forPlayer(ServerPlayer player) {
        return new CorpseLimitsPayload(TwohCorpseLimits.snapshot(player),
                rotp.addons.twoh.overwrite.OverwritePosition.returnPoints(player));
    }

    private static void encode(FriendlyByteBuf buffer, CorpseLimitsPayload payload) {
        writeMap(buffer, payload.operations(), FriendlyByteBuf::writeResourceLocation, CorpseLimitsPayload::writeLimits);
        buffer.writeVarInt(payload.returnPoints().size());
        for (var point : payload.returnPoints()) {
            buffer.writeVarInt(point.slot());
            buffer.writeResourceLocation(point.dimension());
            buffer.writeVec3(point.position());
        }
    }

    private static CorpseLimitsPayload decode(FriendlyByteBuf buffer) {
        Map<ResourceLocation, Limits> operations = readMap(buffer, 1024, FriendlyByteBuf::readResourceLocation,
                CorpseLimitsPayload::readLimits);
        int count = buffer.readVarInt();
        if (count < 0 || count > 4) {
            throw new DecoderException("Invalid number of overwrite return points");
        }
        var points = new ArrayList<rotp.addons.twoh.overwrite.OverwritePosition.SavedPoint>(count);
        for (int i = 0; i < count; i++) {
            int slot = buffer.readVarInt();
            if (slot < 0 || slot >= 4) {
                throw new DecoderException("Invalid overwrite return point slot");
            }
            points.add(new rotp.addons.twoh.overwrite.OverwritePosition.SavedPoint(slot,
                    buffer.readResourceLocation(), buffer.readVec3()));
        }
        return new CorpseLimitsPayload(operations, points);
    }

    @Override
    public Type<CorpseLimitsPayload> type() {
        return TYPE;
    }

    private static void writeLimits(FriendlyByteBuf buffer, Limits limits) {
        writeValues(buffer, limits.values());
        writeMap(buffer, limits.upgrades(), FriendlyByteBuf::writeResourceLocation, CorpseLimitsPayload::writeValues);
        buffer.writeVarInt(limits.tiers().size());
        for (var tier : limits.tiers()) {
            writeRequirement(buffer, tier.requirement());
            writeValues(buffer, tier.values());
        }
        writeValues(buffer, limits.peak());
        writeMap(buffer, limits.gates(), FriendlyByteBuf::writeUtf, (target, gate) -> {
            writeRequirement(target, gate.requirement());
            target.writeBoolean(gate.available());
        });
    }

    private static Limits readLimits(FriendlyByteBuf buffer) {
        var values = readValues(buffer);
        var parts = readMap(buffer, CorpsePower.PART_COUNT, FriendlyByteBuf::readResourceLocation,
                CorpseLimitsPayload::readValues);
        int tierCount = readCount(buffer, MAX_TIERS + TwohCorpseLimits.PAIRS.size());
        var tiers = new ArrayList<Tier>(tierCount);
        for (int index = 0; index < tierCount; index++) {
            tiers.add(new Tier(readRequirement(buffer), readValues(buffer)));
        }
        // What a pair under "parts" changes precedes the explicit tiers and does not count as one of them.
        long pairs = tiers.stream().takeWhile(tier -> tier.requirement().part() != null
                && TwohCorpseLimits.PAIRS.containsKey(tier.requirement().part())).count();
        if (tierCount - pairs > MAX_TIERS) {
            throw new DecoderException("Invalid corpse limit tier count " + tierCount);
        }
        var peak = readValues(buffer);
        var gates = readMap(buffer, 64, input -> input.readUtf(128),
                input -> new Gate(readRequirement(input), input.readBoolean()));
        return new Limits(values, parts, tiers, peak, gates);
    }

    private static void writeRequirement(FriendlyByteBuf buffer, Requirement requirement) {
        buffer.writeNullable(requirement.part(), FriendlyByteBuf::writeResourceLocation);
        buffer.writeVarInt(requirement.minimumParts());
        buffer.writeBoolean(requirement.allNine());
    }

    private static Requirement readRequirement(FriendlyByteBuf buffer) {
        return new Requirement(buffer.readNullable(FriendlyByteBuf::readResourceLocation),
                buffer.readVarInt(), buffer.readBoolean());
    }

    private static void writeValues(FriendlyByteBuf buffer, Map<String, Double> values) {
        writeMap(buffer, values, FriendlyByteBuf::writeUtf, FriendlyByteBuf::writeDouble);
    }

    private static Map<String, Double> readValues(FriendlyByteBuf buffer) {
        return readMap(buffer, 64, input -> input.readUtf(128), input -> {
            double value = input.readDouble();
            if (!Double.isFinite(value)) throw new DecoderException("Non-finite corpse limit");
            return value;
        });
    }

    private static <K, V> void writeMap(FriendlyByteBuf buffer, Map<K, V> map,
            BiConsumer<FriendlyByteBuf, K> writeKey, BiConsumer<FriendlyByteBuf, V> writeValue) {
        buffer.writeVarInt(map.size());
        map.forEach((key, value) -> {
            writeKey.accept(buffer, key);
            writeValue.accept(buffer, value);
        });
    }

    private static <K, V> Map<K, V> readMap(FriendlyByteBuf buffer, int limit,
            Function<FriendlyByteBuf, K> readKey, Function<FriendlyByteBuf, V> readValue) {
        int count = readCount(buffer, limit);
        var result = new HashMap<K, V>();
        for (int index = 0; index < count; index++) {
            K key = readKey.apply(buffer);
            V value = readValue.apply(buffer);
            if (result.putIfAbsent(key, value) != null) throw new DecoderException("Duplicate corpse limit key");
        }
        return Map.copyOf(result);
    }

    private static int readCount(FriendlyByteBuf buffer, int limit) {
        int count = buffer.readVarInt();
        if (count < 0 || count > limit) throw new DecoderException("Invalid corpse limit count " + count);
        return count;
    }
}
