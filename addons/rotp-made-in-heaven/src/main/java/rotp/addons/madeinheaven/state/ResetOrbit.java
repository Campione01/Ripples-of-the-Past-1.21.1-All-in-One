package rotp.addons.madeinheaven.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import rotp.addons.madeinheaven.AgingConfig;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.core.api.time.TimeImmunities;

/** One singularity per reset, at the user's position when the Overworld climb ends. */
@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID)
public final class ResetOrbit {
    static final int DURATION = 100;
    static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, MadeInHeavenAddon.id("reset_immune"));
    private static final String GRAVITY = MadeInHeavenAddon.MOD_ID + ":orbit_previous_no_gravity";
    private static final EntityTypeTest<Entity, LivingEntity> LIVING = EntityTypeTest.forClass(LivingEntity.class);

    private UUID owner;
    private Vec3 center;
    private long rewindPoint;
    private int radius;
    private AABB bounds;
    private final List<LivingEntity> participants = new ArrayList<>();
    private final IntOpenHashSet seen = new IntOpenHashSet();
    private final Predicate<LivingEntity> newcomer = entity -> !seen.contains(entity.getId()) && affected(entity);
    private boolean full;
    private int cursor;
    private int released;
    private int generation;

    void begin(ServerPlayer user, long point) {
        clear();
        owner = user.getUUID();
        center = user.position();
        rewindPoint = point;
    }

    // Save only the anchor. Each entity saves its own gravity flag, including across a chunk unload or crash.
    void save(CompoundTag tag) {
        if (center != null && generation == 0) {
            CompoundTag anchor = new CompoundTag();
            anchor.putUUID("Owner", owner);
            anchor.putDouble("X", center.x);
            anchor.putDouble("Y", center.y);
            anchor.putDouble("Z", center.z);
            anchor.putLong("Point", rewindPoint);
            tag.put("ResetOrbit", anchor);
        }
    }

    void load(CompoundTag tag) {
        CompoundTag anchor = tag.getCompound("ResetOrbit");
        if (anchor.hasUUID("Owner")) {
            owner = anchor.getUUID("Owner");
            center = new Vec3(anchor.getDouble("X"), anchor.getDouble("Y"), anchor.getDouble("Z"));
            rewindPoint = anchor.getLong("Point");
        }
    }

    void tick(MinecraftServer server, long remaining) {
        if (center == null || remaining <= 0 || remaining > DURATION) {
            return;
        }
        int budget = AgingConfig.resetEntityBudget();
        boolean orbit = AgingConfig.orbit();
        if (!orbit && !AgingConfig.variants()) {
            clear();
            return;
        }
        // For a dense crowd, start releasing the earliest arrivals in time for everyone to land by the cut.
        if (released > 0 || participants.size() > remaining * budget) {
            releaseThrough(Math.min(participants.size(), released + budget));
            return;
        }
        if (full || participants.isEmpty() || remaining % 5 == 0) {
            discover(server.overworld(), budget);
        }
        int count = Math.min(budget, participants.size());
        for (int i = 0; i < count; i++) {
            if (cursor == participants.size()) {
                cursor = 0;
            }
            LivingEntity entity = participants.get(cursor++);
            if (orbit && affected(entity)) {
                move(entity, remaining);
            }
            else {
                release(entity);
            }
        }
    }

    private void discover(ServerLevel level, int budget) {
        if (bounds == null || radius != AgingConfig.radius()) {
            radius = AgingConfig.radius();
            bounds = new AABB(center, center).inflate(radius);
        }
        int start = participants.size();
        level.getEntities(LIVING, bounds, newcomer, participants, start + budget);
        full = participants.size() == start + budget;
        for (int i = start; i < participants.size(); i++) {
            seen.add(participants.get(i).getId());
        }
    }

    private boolean affected(LivingEntity entity) {
        return entity.isAlive() && !entity.isSpectator() && entity.level() == entity.getServer().overworld()
                && entity.distanceToSqr(center) <= (double) radius * radius && !entity.getType().is(IMMUNE)
                && !TimeImmunities.exemptFromRewind(entity, rewindPoint, UniverseSavedData.rewinder(owner));
    }

    private void move(LivingEntity entity, long remaining) {
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(GRAVITY)) {
            data.putBoolean(GRAVITY, entity.isNoGravity());
        }
        entity.setNoGravity(true);
        entity.resetFallDistance();
        double x = entity.getX() - center.x;
        double z = entity.getZ() - center.z;
        double distance = Math.sqrt(x * x + z * z);
        // Rotate the current radius vector. The speed limit also bounds a distant player's network velocity.
        double angle = Math.min(0.04D, 0.32D / Math.max(1.0D, distance));
        double sin = Math.sin(angle);
        double cos = Math.cos(angle) - 1.0D;
        double outward = distance < 1.0D ? 0.06D : 0.0D;
        double up = remaining > DURATION - 32 ? 0.05D : 0.0D;
        entity.setDeltaMovement(x * cos - z * sin + outward, up, x * sin + z * cos);
        syncMotion(entity);
    }

    private static void syncMotion(LivingEntity entity) {
        entity.hasImpulse = true;
        if (entity instanceof ServerPlayer) {
            entity.hurtMarked = true;
        }
    }

    static void release(Entity entity) {
        if (entity instanceof LivingEntity living && living.getPersistentData().contains(GRAVITY)) {
            CompoundTag data = living.getPersistentData();
            living.setNoGravity(data.getBoolean(GRAVITY));
            data.remove(GRAVITY);
            living.setDeltaMovement(Vec3.ZERO);
            living.resetFallDistance();
            syncMotion(living);
        }
    }

    private void releaseThrough(int limit) {
        while (released < limit) {
            release(participants.get(released++));
        }
    }

    void prepare(MinecraftServer server) {
        releaseThrough(participants.size());
        if (center != null && AgingConfig.variants()) {
            discover(server.overworld(), AgingConfig.resetEntityBudget());
        }
    }

    /** The legacy cut stamps these mobs as seen so that its separate world-wide roll cannot change them twice. */
    boolean handlesVariant(Mob mob) {
        return seen.contains(mob.getId()) && AgingConfig.variants() && affected(mob) && ResetVariants.listed(mob);
    }

    void finish(MinecraftServer server, int number) {
        if (center != null) {
            generation = number;
            cursor = 0;
            drain(server);
        }
    }

    void drain(MinecraftServer server) {
        if (generation == 0) {
            return;
        }
        if (AgingConfig.variants()) {
            int end = Math.min(participants.size(), cursor + AgingConfig.resetEntityBudget());
            while (cursor < end) {
                if (participants.get(cursor++) instanceof Mob mob && affected(mob)) {
                    ResetVariants.change(server.overworld(), mob, generation);
                }
            }
            if (cursor < participants.size()) {
                return;
            }
        }
        clear();
    }

    void clear() {
        releaseThrough(participants.size());
        participants.clear();
        seen.clear();
        center = null;
        bounds = null;
        owner = null;
        full = false;
        released = cursor = generation = 0;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity().isNoGravity()) {
            release(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity().isNoGravity()) {
            release(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            release(player);
        }
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        ResetOrbit orbit = UniverseSavedData.get(event.getServer()).resetOrbit;
        orbit.releaseThrough(orbit.participants.size());
    }
}
