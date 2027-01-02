package rotp.addons.softandwet.plunder;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.GameEventTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetConfig;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity.Zone;
import rotp.addons.softandwet.plunder.PlunderedState.Entry;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.StandHearersSoundEvent;
import rotp.core.powersystem.standpower.StandUtil;

@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID)
public final class PlunderEvents {
    private static final Map<Level, Set<PlunderBubbleEntity>> ZONES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Entity> SOUND_SOURCE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> REPLAYING_SOUND = new ThreadLocal<>();

    private PlunderEvents() {}

    public static void registerPerception() {
        PerceptionBlockers.register(SoftAndWetAddon.id("sight"),
                (viewer, target, sight) -> viewer instanceof LivingEntity living
                        && PlunderedState.get(StandUtil.getStandUser(living)).has(PlunderKind.SIGHT));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() != null
                && PlunderedState.get(event.getEntity()).has(PlunderKind.SIGHT)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreathe(LivingBreatheEvent event) {
        LivingEntity target = event.getEntity();
        if (!target.level().isClientSide() && PlunderedState.get(target).has(PlunderKind.OXYGEN)) {
            target.setAirSupply(Math.min(0, target.getAirSupply()));
            event.setCanBreathe(false);
            event.setRefillAirAmount(0);
        }
    }

    @SubscribeEvent
    public static void onMobEffectAdded(MobEffectEvent.Added event) {
        if (!event.getEntity().level().isClientSide() && !(event.getEffectSource() instanceof PlunderBubbleEntity)) {
            PlunderDirectEffects.relinquishManagedEffect(event.getEntity(), event.getEffectInstance().getEffect());
        }
    }

    @SubscribeEvent
    public static void onTargetTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity target) || !(target.level() instanceof ServerLevel level)) {
            return;
        }
        PlunderedState state = PlunderedState.get(target);
        for (Entry entry : state.entries()) {
            if (level.getEntity(entry.bubbleId()) instanceof PlunderBubbleEntity bubble && bubble.controlsTarget(target)) {
                PlunderDirectEffects.sustain(target, bubble, entry, bubble.getRemainingTicks());
            } else {
                PlunderDirectEffects.release(target, entry.kind(), entry.bubbleId());
            }
        }
        state = PlunderedState.get(target);
        if (state.sightCooldownUntil() != 0 && level.getGameTime() >= state.sightCooldownUntil()) {
            PlunderedState.update(target, new PlunderedState(state.entries(), 0));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof PlunderBubbleEntity bubble) {
            bubble.pop();
        }
    }

    // The affected block stays fixed even when the bubble is redirected or recalled.
    public static void trackZone(PlunderBubbleEntity bubble) {
        ZONES.compute(bubble.level(), (level, zones) -> {
            Set<PlunderBubbleEntity> updated = zones != null ? zones : ConcurrentHashMap.newKeySet();
            updated.add(bubble);
            return updated;
        });
    }

    public static void untrackZone(PlunderBubbleEntity bubble) {
        ZONES.computeIfPresent(bubble.level(), (level, zones) -> {
            zones.remove(bubble);
            return zones.isEmpty() ? null : zones;
        });
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            ZONES.remove(level);
        }
    }

    public static boolean hasFriction(LivingEntity target) {
        if (PlunderedState.get(target).has(PlunderKind.FRICTION)) {
            return true;
        }
        for (PlunderBubbleEntity bubble : ZONES.getOrDefault(target.level(), Set.of())) {
            Zone zone = bubble.getZone();
            if (bubble.isRemoved() || bubble.getPlunderKind() != PlunderKind.FRICTION
                    || zone == null || !zone.containsGround(target)) {
                continue;
            }
            LivingEntity owner = bubble.getOwner();
            if (target.getUUID().equals(bubble.ownerId())) {
                if (!SoftAndWetConfig.frictionZoneSparesOwner()) {
                    return true;
                }
            } else if (owner != null && SoftAndWetTargets.mayAffect(owner, target, SoftAndWetTargets.Kind.FRICTION)) {
                return true;
            }
        }
        return false;
    }

    public static boolean stopsJumping(LivingEntity target) {
        return SoftAndWetConfig.frictionDirectStopsJumping() && PlunderedState.get(target).has(PlunderKind.FRICTION);
    }

    public static void withSoundSource(Entity source, Runnable play) {
        Entity previous = SOUND_SOURCE.get();
        SOUND_SOURCE.set(source);
        try {
            play.run();
        } finally {
            if (previous == null) {
                SOUND_SOURCE.remove();
            } else {
                SOUND_SOURCE.set(previous);
            }
        }
    }

    static void replaySounds(Runnable play) {
        if (Boolean.TRUE.equals(REPLAYING_SOUND.get())) {
            play.run();
            return;
        }
        REPLAYING_SOUND.set(true);
        try {
            play.run();
        } finally {
            REPLAYING_SOUND.remove();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onSoundAtPosition(PlayLevelSoundEvent.AtPosition event) {
        Entity source = SOUND_SOURCE.get();
        if (event instanceof StandHearersSoundEvent heard && heard.getEmitter() != null) {
            source = heard.getEmitter();
        } else if (source != null && !source.position().equals(event.getPosition())) {
            source = null;
        }
        captureSound(event, event.getPosition(), source);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onSoundAtEntity(PlayLevelSoundEvent.AtEntity event) {
        Entity source = event.getEntity();
        captureSound(event, source.position(), source);
    }

    private static void captureSound(PlayLevelSoundEvent event, Vec3 position, @Nullable Entity source) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSound() == null
                || Boolean.TRUE.equals(REPLAYING_SOUND.get())) {
            return;
        }
        PlunderBubbleEntity bubble = soundBubble(level, position, source);
        if (bubble != null) {
            bubble.captureSound(event.getSound(), event.getSource(), event.getNewVolume(), event.getNewPitch(),
                    event instanceof StandHearersSoundEvent);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onVibration(VanillaGameEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getVanillaEvent().is(GameEventTags.VIBRATIONS)
                && soundBubble(level, event.getEventPosition(), event.getCause()) != null) {
            event.setCanceled(true);
        }
    }

    @Nullable
    private static PlunderBubbleEntity soundBubble(ServerLevel level, Vec3 position, @Nullable Entity source) {
        if (source instanceof LivingEntity living && source.level() == level) {
            Entry entry = PlunderedState.get(living).entry(PlunderKind.SOUND);
            if (entry != null && level.getEntity(entry.bubbleId()) instanceof PlunderBubbleEntity bubble
                    && bubble.controlsTarget(living)) {
                return bubble;
            }
        }
        for (PlunderBubbleEntity bubble : ZONES.getOrDefault(level, Set.of())) {
            Zone zone = bubble.getZone();
            if (!bubble.isRemoved() && bubble.getPlunderKind() == PlunderKind.SOUND
                    && zone != null && zone.contains(position)) {
                return bubble;
            }
        }
        return null;
    }
}
