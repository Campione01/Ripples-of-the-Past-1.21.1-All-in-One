package rotp.addons.tubularbells;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;

/** A launch keeps its own deadline and trail. Only the victim can divert that trail. */
record Scent(UUID source, @Nullable UUID trail, long until) {
    static final int DURATION = 400;
    private static final double LIVING_RANGE = 10.0;
    private static final double CLUE_RANGE = 20.0;
    private static final double UNMARKED_RANGE = 24.0;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TubularBellsAddon.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Scent>> MARK =
            ATTACHMENTS.register("scent", () -> AttachmentType.builder(() -> new Scent(Util.NIL_UUID, null, 0)).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<ScentTrails>> TRAILS =
            ATTACHMENTS.register("scent_trails", () -> AttachmentType.builder(ScentTrails::new).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<UUID>> TOSS =
            ATTACHMENTS.register("pending_toss", () -> AttachmentType.builder(() -> Util.NIL_UUID).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> HAS_DECOY =
            ATTACHMENTS.register("stored_decoy", () -> AttachmentType.builder(() -> true)
                    .serialize(com.mojang.serialization.Codec.BOOL).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<ScentStorage>> STORAGE =
            ATTACHMENTS.register("scent_storage", () -> AttachmentType.builder(ScentStorage::new).build());
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Map<UUID, Search>>> SEARCHES =
            ATTACHMENTS.register("carrier_searches", () -> AttachmentType.<Map<UUID, Search>>builder(() -> new HashMap<>()).build());

    private static double range(LivingEntity user, double blocks) {
        return blocks * StandUserSize.stand(user).rangeScale();
    }

    static void register(IEventBus bus) {
        ScentTrails.register();
        ATTACHMENTS.register(bus);
        ScentDecoy.register(bus);
        NeoForge.EVENT_BUS.addListener(Scent::tick);
        NeoForge.EVENT_BUS.addListener(Scent::endTick);
    }

    @Nullable
    static Entity aim(LivingEntity user) {
        // Dropped stacks are not pickable by vanilla's crosshair. The initial ray still stops at a wall.
        double range = range(user, CLUE_RANGE);
        return HitResultUtil.clip(user.getEyePosition(), user.getLookAngle(), range, range, user.level(),
                entity -> entity.isAlive() && !entity.isSpectator() && (entity instanceof ItemEntity
                        || entity instanceof LivingEntity && !(entity instanceof StandEntity) && entity.isPickable()
                        && inReach(user, entity)),
                user, 0, true).getEntity();
    }

    private static boolean inReach(LivingEntity user, Entity target) {
        double range = range(user, target instanceof LivingEntity ? LIVING_RANGE : CLUE_RANGE);
        return target.getBoundingBox().distanceToSqr(user.getEyePosition()) <= range * range;
    }

    private static ItemStack held(LivingEntity user) {
        return user.getMainHandItem().isEmpty() ? user.getOffhandItem() : user.getMainHandItem();
    }

    static boolean canTag(LivingEntity user, @Nullable Entity target) {
        if (target == null) {
            return !held(user).isEmpty();
        }
        if (target.level() != user.level() || !target.isAlive() || !inReach(user, target)) {
            return false;
        }
        if (target instanceof LivingEntity living) {
            // A new manual sniff on dry land is possible. Combat AI cannot undo the wash on its next think.
            return canHarm(user, living) && (!(user instanceof Mob || living.isInWater())
                    || !washedSource(user, living, capture(user)));
        }
        return target instanceof ItemEntity drop && !drop.getItem().isEmpty() && !PerceptionBlockers.isBlocked(user, drop);
    }

    static boolean tag(LivingEntity user, @Nullable Entity target) {
        if (!(user.level() instanceof ServerLevel level) || !canTag(user, target)) {
            return false;
        }
        long until = level.getGameTime() + DURATION;
        Scent scent;
        if (target instanceof LivingEntity living) {
            scent = new Scent(living.getUUID(), ScentTrails.begin(level, living, until), until);
        }
        else {
            UUID id = target instanceof ItemEntity drop
                    ? ScentDecoy.mark(drop, until) : ScentDecoy.mark(held(user), until);
            scent = new Scent(id, null, until);
        }
        user.setData(MARK, scent);
        return true;
    }

    @Nullable
    static Scent capture(LivingEntity user) {
        Scent scent = user.getExistingDataOrNull(MARK);
        return scent != null && scent.until > user.level().getGameTime() ? scent : null;
    }

    static void save(CompoundTag tag, @Nullable Scent scent) {
        if (scent == null) return;
        tag.putUUID("Scent", scent.source);
        tag.putLong("ScentUntil", scent.until);
        if (scent.trail != null) tag.putUUID("ScentTrail", scent.trail);
        else tag.putUUID("DecoySession", ScentDecoy.session());
    }

    @Nullable
    static Scent load(CompoundTag tag) {
        if (!tag.hasUUID("ScentTrail") && (!tag.hasUUID("DecoySession")
                || !tag.getUUID("DecoySession").equals(ScentDecoy.session()))) return null;
        return tag.hasUUID("Scent") ? new Scent(tag.getUUID("Scent"),
                tag.hasUUID("ScentTrail") ? tag.getUUID("ScentTrail") : null, tag.getLong("ScentUntil")) : null;
    }

    static int remaining(LivingEntity user) {
        Scent scent = capture(user);
        return marked(user, scent) ? (int) (scent.until - user.level().getGameTime()) : 0;
    }

    static boolean marked(LivingEntity user) {
        return marked(user, capture(user));
    }

    static boolean marked(LivingEntity user, @Nullable Scent scent) {
        return scent != null && user.level().getGameTime() < scent.until
                && !Util.NIL_UUID.equals(scent.decoy(user));
    }

    static boolean itemMarked(LivingEntity user) {
        Scent scent = capture(user);
        return marked(user, scent) && scent.decoy(user) != null;
    }

    /** A null destination still tracks the body. A washed trail excludes just that body until expiry. */
    @Nullable
    private UUID decoy(LivingEntity user) {
        return trail == null ? source : ScentTrails.destination(user, trail);
    }

    private static boolean washedSource(LivingEntity user, LivingEntity target, @Nullable Scent scent) {
        return scent != null && scent.trail != null && scent.source.equals(target.getUUID())
                && scent.until > user.level().getGameTime() && Util.NIL_UUID.equals(scent.decoy(user));
    }

    private static void tick(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        if (entity instanceof LivingEntity user) {
            ScentTrails.tick(level, user);
            Scent scent = user.getExistingDataOrNull(MARK);
            if (scent != null && scent.until <= level.getGameTime()) {
                user.removeData(MARK);
            }
        }
        // Stagger cleanup of expired copies after a split, a handoff or storage in a container.
        if ((entity.tickCount + entity.getId()) % 20 == 0) {
            ScentDecoy.clean(entity, level.getGameTime());
        }
    }

    static boolean canHarm(LivingEntity user, LivingEntity target) {
        if (target == user || target.level() != user.level() || !target.isAlive() || target instanceof StandEntity
                || target.isSpectator() || target instanceof Player player && player.isCreative()
                || user.isAlliedTo(target) || !DamageUtil.isNotFriendlyFire(user, target)
                || !JojoModUtil.canAttackAsIn116(user, target) || PerceptionBlockers.isBlocked(user, target)) {
            return false;
        }
        if (user instanceof Player player && target instanceof Player other && !player.canHarmPlayer(other)) {
            return false;
        }
        if (user instanceof Mob mob) {
            return !CreatureBonds.refusesTarget(mob, target) && !CreatureBonds.isProtectedCreature(mob, target)
                    && (!MobStandAI.standOnly(mob) || MobStandAI.mayStandStrike(mob, target));
        }
        return true;
    }

    static boolean isHostile(LivingEntity user, LivingEntity target) {
        return isHostile(user, target, capture(user));
    }

    static boolean isHostile(LivingEntity user, LivingEntity target, @Nullable Scent scent) {
        if (washedSource(user, target, scent) || !canHarm(user, target)) {
            return false;
        }
        if (target instanceof Mob enemy && enemy.getTarget() == user) {
            return true;
        }
        if (user instanceof Mob mob) {
            if (MobStandAI.target(mob) == target || CreatureBonds.relation(mob, target) == Relation.HOSTILE) {
                return true;
            }
            if (mob instanceof Enemy && !CreatureBonds.isBonded(mob)) {
                return false;
            }
        }
        return target instanceof Enemy;
    }

    @Nullable
    static Entity target(LivingEntity user, Vec3 center, double range) {
        return target(user, center, range, capture(user));
    }

    /** A lost or protected mark stays exclusive. A launch with no scent never borrows a later one. */
    @Nullable
    static Entity target(LivingEntity user, Vec3 center, double range, @Nullable Scent scent) {
        return target(user, center, range, scent, false);
    }

    private record Search(AABB area, List<Entity> carriers) {}

    private static void endTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var searches = level.getExistingDataOrNull(SEARCHES);
            if (searches != null) searches.clear();
            ScentStorage.expire(level);
        }
    }

    // Nearby hunters share the expensive inventory walk for this tick, including a failed search.
    private static List<Entity> carriers(ServerLevel level, UUID item, Vec3 center, double range) {
        var searches = level.getData(SEARCHES);
        Search search = searches.get(item);
        if (search == null || !search.area.contains(center.add(range, range, range))
                || !search.area.contains(center.subtract(range, range, range))
                || search.carriers.stream().anyMatch(e -> !e.isAlive() || !ScentDecoy.matches(e, item))) {
            AABB area = new AABB(center, center).inflate(range + 8);
            search = new Search(area, level.getEntities((Entity) null, area,
                    candidate -> candidate.isAlive() && ScentDecoy.matches(candidate, item)));
            searches.put(item, search);
        }
        return search.carriers;
    }

    @Nullable
    static Entity target(LivingEntity user, Vec3 center, double range, @Nullable Scent scent, boolean hunting) {
        if (!(user.level() instanceof ServerLevel level)) {
            return null;
        }
        if (!marked(user, scent)) {
            double radius = Math.min(range, range(user, UNMARKED_RANGE));
            return level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                            living -> living.distanceToSqr(center) <= radius * radius && isHostile(user, living, scent))
                    .stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(center))).orElse(null);
        }
        UUID item = scent.decoy(user);
        if (item == null) {
            Entity exact = level.getEntity(scent.source);
            return exact instanceof LivingEntity living && living.distanceToSqr(center) <= range * range
                    && canHarm(user, living) ? living : null;
        }
        List<Entity> candidates = hunting ? carriers(level, item, center, range)
                : level.getEntities(user, new AABB(center, center).inflate(range), entity -> ScentDecoy.matches(entity, item));
        return candidates.stream().filter(entity -> entity != user && entity.isAlive() && entity.level() == level
                                && entity.distanceToSqr(center) <= range * range
                                && (scent.trail == null || !entity.getUUID().equals(scent.source))
                                && (entity instanceof LivingEntity living ? canHarm(user, living)
                                        : !PerceptionBlockers.isBlocked(user, entity)))
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(center))).orElse(null);
    }
}
