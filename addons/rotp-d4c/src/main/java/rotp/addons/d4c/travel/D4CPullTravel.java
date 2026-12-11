package rotp.addons.d4c.travel;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import rotp.addons.d4c.D4CAddon;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.WorldEffects;
import rotp.core.powersystem.PowerClass;

@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CPullTravel {
    private static final String TRIP_TAG = "rotp_d4c.pull_trip";
    private static final String MOVE = "pullin_parallel_world_travel";
    private static final Map<LivingEntity, Trip> LOADED_TRIPS = new WeakHashMap<>();

    private D4CPullTravel() {}

    public static boolean allowsDrag(Entity target, @Nullable ServerPlayer owner) {
        return PowerEffectImmunity.resolve(new Query(target, owner, PowerClass.STAND, D4CAddon.id(MOVE),
                Kind.DISPLACEMENT, Intent.HARMFUL, false, null)) == Verdict.PASS;
    }

    static boolean afterPass(Entity entity, BooleanSupplier action) {
        boolean[] result = {false};
        PowerEffectImmunity.runAfterPass(entity, Kind.DISPLACEMENT, () -> result[0] = action.getAsBoolean());
        return result[0];
    }

    static boolean crossWithTrip(Entity entity, @Nullable Trip trip, BooleanSupplier crossing) {
        if (trip == null) {
            return crossing.getAsBoolean();
        }
        CompoundTag data = entity.getPersistentData();
        Tag previous = data.get(TRIP_TAG);
        // A non-player is recreated in the destination. Carry the trip through its native entity copy,
        // including arrivals that are still outside the destination's accessible entity index.
        data.put(TRIP_TAG, trip.save());
        boolean crossed = false;
        try {
            crossed = afterPass(entity, crossing);
            return crossed;
        } finally {
            if (!crossed) {
                if (previous == null) {
                    data.remove(TRIP_TAG);
                } else {
                    data.put(TRIP_TAG, previous);
                }
            }
        }
    }

    @Nullable
    static ServerPlayer owner(ServerLevel level, UUID id) {
        if (level.getPlayerByUUID(id) instanceof ServerPlayer local) {
            return local;
        }
        return level.getServer().getPlayerList().getPlayer(id);
    }

    @Nullable
    static Trip capture(ServerLevel source, ServerLevel destination, @Nullable UUID owner, Entity entity) {
        if (owner == null || source == destination || entity.level() != source
                || !(entity instanceof LivingEntity) || owner.equals(entity.getUUID())) {
            return null;
        }
        return new Trip(UUID.randomUUID(), owner, source.dimension().location(), destination.dimension().location(),
                entity.position(), entity.getYRot(), entity.getXRot());
    }

    static void arrived(ServerLevel level, UUID entityId, @Nullable Trip trip) {
        if (trip != null && level.getEntity(entityId) instanceof LivingEntity victim) {
            victim.getPersistentData().put(TRIP_TAG, trip.save());
            LOADED_TRIPS.put(victim, trip);
        }
    }

    @SubscribeEvent
    public static void entityJoined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity entity) {
            CompoundTag data = entity.getPersistentData();
            if (!data.contains(TRIP_TAG, Tag.TAG_COMPOUND)) {
                return;
            }
            Trip trip = Trip.load(data.getCompound(TRIP_TAG));
            if (trip != null && trip.destination().equals(level.dimension().location())) {
                LOADED_TRIPS.put(entity, trip);
            } else {
                // The victim left the destination by another route.
                data.remove(TRIP_TAG);
            }
        }
    }

    @SubscribeEvent
    public static void entityLeft(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel) {
            LOADED_TRIPS.remove(event.getEntity());
        }
    }

    public static void appendEffects(ServerLevel origin, List<WorldEffects.Effect> effects) {
        LOADED_TRIPS.forEach((victim, trip) -> {
            if (victim.isAlive() && victim.level() instanceof ServerLevel destination
                    && destination.getServer() == origin.getServer()
                    && trip.origin().equals(origin.dimension().location())
                    && trip.destination().equals(destination.dimension().location())
                    && destination.getEntity(victim.getUUID()) == victim) {
                effects.add(new WorldEffects.Effect("pull/" + trip.id(), owner(origin, trip.owner()),
                        WorldEffects.Type.PARALLEL_WORLD, Component.translatable("rotp_d4c.ability." + MOVE),
                        new WorldEffects.Magnitude(1, "entities"), null,
                        by -> D4CDimensionTravelService.returnFromPull(victim, by, origin, trip), null));
            }
        });
    }

    static boolean canReturn(LivingEntity victim, LivingEntity by, ServerLevel origin, Trip trip) {
        return by.isAlive() && by.level() == origin && trip.equals(LOADED_TRIPS.get(victim))
                && PowerEffectImmunity.resolve(new Query(victim, by, PowerClass.STAND, D4CAddon.id(MOVE),
                        Kind.DISPLACEMENT, Intent.BENEFICIAL, false, null)) == Verdict.PASS;
    }

    static void returned(LivingEntity victim, ServerLevel origin) {
        LOADED_TRIPS.remove(victim);
        if (origin.getEntity(victim.getUUID()) instanceof LivingEntity arrived) {
            arrived.getPersistentData().remove(TRIP_TAG);
            LOADED_TRIPS.remove(arrived);
        }
    }

    record Trip(UUID id, UUID owner, ResourceLocation origin, ResourceLocation destination,
            Vec3 departure, float yaw, float pitch) {
        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putUUID("Owner", owner);
            tag.putString("Origin", origin.toString());
            tag.putString("Destination", destination.toString());
            tag.putDouble("X", departure.x);
            tag.putDouble("Y", departure.y);
            tag.putDouble("Z", departure.z);
            tag.putFloat("Yaw", yaw);
            tag.putFloat("Pitch", pitch);
            return tag;
        }

        @Nullable
        static Trip load(CompoundTag tag) {
            ResourceLocation origin = ResourceLocation.tryParse(tag.getString("Origin"));
            ResourceLocation destination = ResourceLocation.tryParse(tag.getString("Destination"));
            if (!tag.hasUUID("Id") || !tag.hasUUID("Owner") || origin == null || destination == null) {
                return null;
            }
            return new Trip(tag.getUUID("Id"), tag.getUUID("Owner"), origin, destination,
                    new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z")),
                    tag.getFloat("Yaw"), tag.getFloat("Pitch"));
        }
    }
}
