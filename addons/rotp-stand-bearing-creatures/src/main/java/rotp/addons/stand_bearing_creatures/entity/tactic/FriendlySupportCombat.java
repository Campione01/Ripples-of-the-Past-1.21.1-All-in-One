package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.standpower.entity.StandEntity;

@EventBusSubscriber(modid = MobsWithPowersAddon.MOD_ID)
final class FriendlySupportCombat {
    private static final int RECENT_DAMAGE_TICKS = 8 * 20;
    private static final int CALM_TICKS = 4 * 20;
    private static final int FOLLOW_UP_START = 2 * 20;
    private static final int FOLLOW_UP_END = 4 * 20;
    private static final long UNKNOWN = Long.MIN_VALUE / 2;
    private static final Map<LivingEntity, Long> DAMAGES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<LivingEntity, Attack> ATTACKS = Collections.synchronizedMap(new WeakHashMap<>());

    private long lastThreatSample = UNKNOWN;
    private long calmSince = UNKNOWN;
    private boolean followedUp;
    private boolean movedLastThink;
    private boolean moving;
    @Nullable
    private UUID sampledOwner;
    @Nullable
    private Vec3 lastPosition;

    boolean update(Mob mob, @Nullable LivingEntity owner, boolean threatened, long now) {
        sampleMovement(owner);
        long lastDamage = Math.max(lastDamage(mob, now), lastDamage(owner, now));
        long damageClear = lastDamage != UNKNOWN ? lastDamage + RECENT_DAMAGE_TICKS : UNKNOWN;
        // An idle or resumed goal does not know when a threat went away between samples.
        if (threatened) {
            lastThreatSample = now;
        }
        long clear = Math.max(lastThreatSample, damageClear);
        long nextCalmSince = clear != UNKNOWN ? clear + CALM_TICKS : UNKNOWN;
        if (calmSince != nextCalmSince) {
            calmSince = nextCalmSince;
            followedUp = false;
        }
        return inCombat(now);
    }

    boolean inCombat(long now) {
        return calmSince != UNKNOWN && now < calmSince;
    }

    void clearThreatSample() {
        lastThreatSample = UNKNOWN;
        calmSince = UNKNOWN;
    }

    boolean followsUp(long now) {
        return !followedUp && now >= calmSince + FOLLOW_UP_START && now <= calmSince + FOLLOW_UP_END;
    }

    boolean settling(long now) {
        return !followedUp && calmSince != UNKNOWN && now >= calmSince && now < calmSince + FOLLOW_UP_START;
    }

    void markFollowedUp() {
        followedUp = true;
    }

    boolean moving() {
        return moving;
    }

    private void sampleMovement(@Nullable LivingEntity owner) {
        boolean moved = owner != null && owner.getUUID().equals(sampledOwner) && lastPosition != null
                && owner.position().subtract(lastPosition).horizontalDistanceSqr() > 0.01D;
        moving = moved && movedLastThink;
        movedLastThink = moved;
        sampledOwner = owner != null ? owner.getUUID() : null;
        lastPosition = owner != null ? owner.position() : null;
    }

    @SubscribeEvent
    public static void rememberCombat(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        DAMAGES.put(victim, now);
        LivingEntity attacker = CreatureBonds.attackOrigin(event.getSource());
        if (attacker != null && attacker != victim) {
            DAMAGES.put(attacker, now);
            ATTACKS.put(attacker, new Attack(targetId(victim), now));
        }
    }

    private static long lastDamage(@Nullable LivingEntity entity, long now) {
        if (entity == null) {
            return UNKNOWN;
        }
        long last = DAMAGES.getOrDefault(entity, UNKNOWN);
        if (last != UNKNOWN) {
            return last;
        }
        if (entity.getLastHurtByMob() != null) {
            last = Math.max(last, now - (entity.tickCount - entity.getLastHurtByMobTimestamp()));
        }
        if (entity.getLastHurtMob() != null) {
            last = Math.max(last, now - (entity.tickCount - entity.getLastHurtMobTimestamp()));
        }
        return last;
    }

    @Nullable
    static UUID ownerTarget(@Nullable LivingEntity owner, long now) {
        if (owner == null) {
            return null;
        }
        if (owner instanceof Mob mob && mob.getTarget() != null) {
            return targetId(mob.getTarget());
        }
        Attack attack = ATTACKS.get(owner);
        if (attack != null && now >= attack.time() && now - attack.time() < RECENT_DAMAGE_TICKS) {
            return attack.target();
        }
        return owner.tickCount - owner.getLastHurtMobTimestamp() < RECENT_DAMAGE_TICKS
                ? targetId(owner.getLastHurtMob()) : null;
    }

    @Nullable
    static UUID targetId(@Nullable LivingEntity target) {
        if (target instanceof StandEntity stand && stand.getUser() != null) {
            target = stand.getUser();
        }
        return target != null ? target.getUUID() : null;
    }

    private record Attack(UUID target, long time) {}
}
