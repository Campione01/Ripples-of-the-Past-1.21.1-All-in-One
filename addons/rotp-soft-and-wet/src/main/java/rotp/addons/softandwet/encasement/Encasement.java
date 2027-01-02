package rotp.addons.softandwet.encasement;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandUserSize;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;
import rotp.core.subsystems.target.ActionTargetRange;

public final class Encasement {
    // Client and server copies have the same entity id in an integrated server.
    private static final Map<LivingEntity, EncasementBubbleEntity> ACTIVE =
            Collections.synchronizedMap(new IdentityHashMap<>());
    private static final int JUMP_REFRESH_TICKS = 2;
    private static final ResourceLocation FRIENDLY_BUBBLE = SoftAndWetAddon.id("friendly_bubble");

    private Encasement() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Encasement::onEntityLeave);
        NeoForge.EVENT_BUS.addListener(Encasement::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(Encasement::onEntityTickPost);
        NeoForge.EVENT_BUS.addListener(Encasement::onFall);
        NeoForge.EVENT_BUS.addListener(Encasement::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(Encasement::onDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, Encasement::onBreathe);
    }

    @Nullable
    public static EncasementBubbleEntity place(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive()) {
            return null;
        }
        EncasementBubbleEntity bubble = create(level, user);
        if (bubble == null) {
            return null;
        }
        StandUserSize.Snapshot size = StandUserSize.stand(user);
        bubble.setPlacedScale(size.moveSizeScale());
        LivingEntity looker = ActionTargetRange.standLooker(user);
        Vec3 centre = looker.getEyePosition().add(looker.getLookAngle().scale(
                SoftAndWetTuning.ENCASE_PLACE_DISTANCE * size.reachScale()));
        bubble.setPos(centre.subtract(0, bubble.getBbHeight() / 2, 0));
        if (!level.noCollision(bubble) || !level.addFreshEntity(bubble)) {
            return null;
        }
        level.getEntities(SoftAndWetAddon.ENCASING_BUBBLE.get(),
                older -> older != bubble && older.isPlaced() && older.isOwnedBy(user))
                .forEach(EncasementBubbleEntity::pop);
        play(level, bubble, SoftAndWetAddon.ENCASE_SOUND.get());
        return bubble;
    }

    public static boolean encaseSelf(LivingEntity user) {
        return wrap(null, user, user, true);
    }

    public static boolean encaseHostile(LivingEntity user, LivingEntity target) {
        return SoftAndWetTargets.mayAffect(user, target, SoftAndWetTargets.Kind.ENCASE)
                && wrap(null, user, target, false);
    }

    public static boolean enter(EncasementBubbleEntity bubble, Player target) {
        LivingEntity user = bubble.getOwner();
        // borrowed hands are in no world: the bubble would close around nobody
        if (user == null || !bubble.isPlaced() || target.isSpectator() || target instanceof EntityAsPlayerWrapper
                || !target.canInteractWithEntity(bubble, 0) || PerceptionBlockers.isBlocked(target, bubble)) {
            return false;
        }
        boolean friendly = target == user || target.isAlliedTo(user);
        return (friendly || SoftAndWetTargets.mayAffect(user, target, SoftAndWetTargets.Kind.ENCASE))
                && wrap(bubble, user, target, friendly);
    }

    public static boolean touch(EncasementBubbleEntity bubble, LivingEntity user, Mob target) {
        double limit = SoftAndWetTuning.ENCASE_MOB_MAX_SIZE;
        return target.getBbWidth() <= limit && target.getBbHeight() <= limit
                && SoftAndWetTargets.mayAffect(user, target, SoftAndWetTargets.Kind.ENCASE)
                && wrap(bubble, user, target, target.isAlliedTo(user));
    }

    private static boolean wrap(@Nullable EncasementBubbleEntity placed, LivingEntity user,
            LivingEntity target, boolean friendly) {
        if (!(user.level() instanceof ServerLevel level) || target.level() != level
                || !user.isAlive() || !target.isAlive() || isEncased(target)) {
            return false;
        }
        EncasementBubbleEntity bubble = placed != null ? placed : create(level, user);
        if (bubble == null) {
            return false;
        }
        bubble.attach(target, friendly);
        if (placed == null && !level.addFreshEntity(bubble)) {
            return false;
        }
        track(target, bubble);
        if (friendly) {
            refreshJumpBoost(target);
        }
        play(level, bubble, SoftAndWetAddon.ENCASE_SOUND.get());
        return true;
    }

    @Nullable
    private static EncasementBubbleEntity create(ServerLevel level, LivingEntity user) {
        EncasementBubbleEntity bubble = SoftAndWetAddon.ENCASING_BUBBLE.get().create(level);
        if (bubble != null) {
            bubble.setOwner(user);
        }
        return bubble;
    }

    public static boolean isEncased(LivingEntity target) {
        return bubbleOf(target) != null;
    }

    public static boolean lift(LivingEntity user) {
        EncasementBubbleEntity bubble = bubbleOf(user);
        return !user.level().isClientSide && bubble != null && bubble.isFriendly()
                && bubble.requestLift();
    }

    public static void stopLift(LivingEntity user) {
        EncasementBubbleEntity bubble = bubbleOf(user);
        if (!user.level().isClientSide && bubble != null) {
            bubble.stopLift();
        }
    }

    public static double horizontalInputMultiplier(LivingEntity target) {
        EncasementBubbleEntity bubble = bubbleOf(target);
        return bubble == null ? 1.0 : movementMultiplier(bubble);
    }

    private static double movementMultiplier(EncasementBubbleEntity bubble) {
        return bubble.isFriendly() ? SoftAndWetTuning.ENCASE_FRIENDLY_SPEED : SoftAndWetTuning.ENCASE_HOSTILE_SPEED;
    }

    public static Vec3 adjustTravel(LivingEntity target, Vec3 input) {
        EncasementBubbleEntity bubble = bubbleOf(target);
        if (bubble == null) {
            return input;
        }
        double movement = movementMultiplier(bubble);
        if (!bubble.isFriendly() || bubble.isLifting()) {
            double rise = bubble.isFriendly() ? SoftAndWetTuning.ENCASE_FLOAT_RISE
                    : Math.clamp(bubble.riseCeiling() - target.getY(), 0, SoftAndWetTuning.ENCASE_HOSTILE_RISE);
            Vec3 velocity = target.getDeltaMovement();
            target.setDeltaMovement(velocity.x, rise, velocity.z);
            target.resetFallDistance();
            return new Vec3(input.x * movement, 0, input.z * movement);
        }
        return input.multiply(movement, 1, movement);
    }

    public static void popOwned(LivingEntity user) {
        if (user.level() instanceof ServerLevel level) {
            popOwned(level, user.getUUID());
        }
    }

    public static void popOwned(ServerLevel level, UUID owner) {
        level.getEntities(SoftAndWetAddon.ENCASING_BUBBLE.get(), bubble -> owner.equals(bubble.ownerId()))
                .forEach(EncasementBubbleEntity::pop);
    }

    public static void onNullification(StandNullificationEvent.Others event) {
        for (EncasementBubbleEntity bubble : event.getLevel().getEntitiesOfClass(
                EncasementBubbleEntity.class, event.getRegion().inflate(SoftAndWetTuning.ENCASE_WRAPPED_SIZE))) {
            Entity affected = bubble.isPlaced() ? bubble : bubble.getOccupant();
            if (event.isInRange(affected) && !event.isCaster(bubble.ownerId()) && !event.isCastersOwn(bubble)
                    && !(event.sparesHelp() && bubble.isFriendly())) {
                bubble.pop(event);
            }
        }
    }

    public static void protectRelease(LivingEntity target, @Nullable StandNullificationEvent.Others event) {
        if (!target.isAlive()) {
            return;
        }
        target.resetFallDistance();
        if (target.onGround()) {
            return;
        }
        if (event != null) {
            event.protectLanding(target);
        }
        else if (target.level().noCollision(target,
                target.getBoundingBox().expandTowards(0, -SoftAndWetTuning.ENCASE_SAFE_DROP, 0))) {
            slowFall(target);
        }
    }

    public static void slowFall(LivingEntity target) {
        target.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,
                SoftAndWetTuning.ENCASE_LANDING_TICKS, 0, false, false, true));
    }

    public static boolean breaksBubble(DamageSource source, float damage) {
        if (damage >= SoftAndWetTuning.ENCASE_BREAK_DAMAGE || source.getDirectEntity() instanceof AbstractArrow) {
            return true;
        }
        if (!(source.getDirectEntity() instanceof LivingEntity attacker)
                || !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                        || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))) {
            return false;
        }
        ItemStack weapon = attacker.getMainHandItem();
        return weapon.is(ItemTags.SWORDS) || weapon.is(ItemTags.AXES) || weapon.is(Items.TRIDENT);
    }

    public static void track(LivingEntity target, EncasementBubbleEntity bubble) {
        ACTIVE.put(target, bubble);
    }

    public static void untrack(LivingEntity target, EncasementBubbleEntity bubble) {
        ACTIVE.remove(target, bubble);
    }

    @Nullable
    private static EncasementBubbleEntity bubbleOf(LivingEntity target) {
        EncasementBubbleEntity bubble = ACTIVE.get(target);
        return bubble != null && bubble.level() == target.level() && !bubble.isRemoved() ? bubble : null;
    }

    private static boolean protectedByBubble(LivingEntity target) {
        EncasementBubbleEntity bubble = bubbleOf(target);
        return bubble != null && bubble.isFriendly();
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        synchronized (ACTIVE) {
            ACTIVE.entrySet().removeIf(pair -> pair.getKey().level() == event.getLevel()
                    || pair.getValue().level() == event.getLevel());
        }
    }

    private static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity target) {
            EncasementBubbleEntity bubble = bubbleOf(target);
            if (bubble != null) {
                if (!event.getLevel().isClientSide) {
                    bubble.pop();
                }
                untrack(target, bubble);
            }
        }
    }

    private static void onEntityTickPost(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity target && !target.level().isClientSide
                && protectedByBubble(target)) {
            refreshJumpBoost(target);
            if (target.isInPowderSnow || target.wasInPowderSnow) {
                target.setTicksFrozen(0);
            }
        }
    }

    // Jump Boost II's strength, by nature and no potion effect; it is over a tick after the bubble
    private static void refreshJumpBoost(LivingEntity target) {
        NativeGifts.lend(target, FRIENDLY_BUBBLE, NativeGift.JUMP, SoftAndWetTuning.ENCASE_JUMP_AMPLIFIER + 1, JUMP_REFRESH_TICKS);
    }

    private static void onFall(LivingFallEvent event) {
        if (protectedByBubble(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (protectedByBubble(target) && (event.getSource().is(DamageTypes.FALL)
                || event.getSource().is(DamageTypes.FREEZE) && (target.isInPowderSnow || target.wasInPowderSnow))) {
            event.setCanceled(true);
        }
    }

    private static void onDamage(LivingDamageEvent.Post event) {
        EncasementBubbleEntity bubble = bubbleOf(event.getEntity());
        if (bubble != null && breaksBubble(event.getSource(), event.getNewDamage())) {
            bubble.pop();
        }
    }

    private static void onBreathe(LivingBreatheEvent event) {
        LivingEntity target = event.getEntity();
        if (protectedByBubble(target) && target.isEyeInFluid(FluidTags.WATER)) {
            event.setCanBreathe(true);
            event.setRefillAirAmount(SoftAndWetTuning.ENCASE_AIR_PER_TICK);
        }
    }

    private static void play(ServerLevel level, Entity at, net.minecraft.sounds.SoundEvent sound) {
        level.playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 1, 1);
    }
}
