package rotp.addons.twoh.worldrules;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment.Column;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment.Weather;

/** A viewer-specific environment snapshot for the indicated dimension. */
public record WorldRuleEnvironmentPayload(ResourceKey<Level> dimension, List<Zone> zones) implements CustomPacketPayload {
    public static final int MAX_ZONES = 4096;
    public static final CustomPacketPayload.Type<WorldRuleEnvironmentPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("rotp_twoh", "world_environment"));

    public static final StreamCodec<FriendlyByteBuf, WorldRuleEnvironmentPayload> STREAM_CODEC =
            StreamCodec.ofMember(WorldRuleEnvironmentPayload::encode, WorldRuleEnvironmentPayload::decode);

    public enum Type { WEATHER, TIME, GRAVITY }

    public record Zone(long id, Type type, Scope scope, @Nullable Column column, Weather weather,
            long dayTime, boolean frozen, double gravity, boolean gravityAppliesToViewer) {
        /** World rule ids are allocated from the server-wide sequence. */
        public long order() { return id; }
    }

    public WorldRuleEnvironmentPayload {
        zones = List.copyOf(zones);
        if (zones.size() > MAX_ZONES) throw new IllegalArgumentException("Too many world environment zones");
    }

    @Override
    public CustomPacketPayload.Type<WorldRuleEnvironmentPayload> type() { return TYPE; }

    private void encode(FriendlyByteBuf buf) {
        buf.writeResourceKey(dimension);
        buf.writeVarInt(zones.size());
        for (Zone zone : zones) {
            buf.writeVarLong(zone.id());
            buf.writeEnum(zone.type());
            buf.writeEnum(zone.scope());
            buf.writeBoolean(zone.column() != null);
            if (zone.column() != null) {
                buf.writeDouble(zone.column().cx());
                buf.writeDouble(zone.column().cz());
                buf.writeDouble(zone.column().radius());
            }
            switch (zone.type()) {
                case WEATHER -> buf.writeEnum(zone.weather());
                case TIME -> {
                    buf.writeLong(zone.dayTime());
                    buf.writeBoolean(zone.frozen());
                }
                case GRAVITY -> {
                    buf.writeDouble(zone.gravity());
                    buf.writeBoolean(zone.gravityAppliesToViewer());
                }
            }
        }
    }

    private static WorldRuleEnvironmentPayload decode(FriendlyByteBuf buf) {
        var dimension = buf.readResourceKey(Registries.DIMENSION);
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ZONES) throw new IllegalArgumentException("Invalid world environment zone count");
        List<Zone> zones = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            long id = buf.readVarLong();
            Type type = buf.readEnum(Type.class);
            Scope scope = buf.readEnum(Scope.class);
            Column column = buf.readBoolean() ? new Column(buf.readDouble(), buf.readDouble(), buf.readDouble()) : null;
            zones.add(switch (type) {
                case WEATHER -> new Zone(id, type, scope, column, buf.readEnum(Weather.class), 0, false, 1, true);
                case TIME -> new Zone(id, type, scope, column, Weather.CLEAR, buf.readLong(), buf.readBoolean(), 1, true);
                case GRAVITY -> new Zone(id, type, scope, column, Weather.CLEAR, 0, false, buf.readDouble(), buf.readBoolean());
            });
        }
        return new WorldRuleEnvironmentPayload(dimension, zones);
    }
}
