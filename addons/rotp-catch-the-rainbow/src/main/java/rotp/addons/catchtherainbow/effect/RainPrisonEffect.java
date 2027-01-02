package rotp.addons.catchtherainbow.effect;

import java.util.Comparator;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.catchtherainbow.CatchTheRainbowAddon;
import rotp.addons.catchtherainbow.util.RainExposure;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/** In sbraddon the suspended drops cut a prisoner who moves. Standing still is safe. */
public final class RainPrisonEffect extends StandEffectInstance {
    public static final int DURATION_TICKS = 200;
    public static final float CAST_COST = 80.0F;
    private static final float MIN_STAMINA = 5.0F;
    private static final float TICK_COST = 0.6F;
    UUID generation = UUID.randomUUID();
    UUID timerWrite;
    UUID capWrite;
    float cap = 4.0F;
    long capUntil;
    private static final ResourceKey<DamageType> RAIN = ResourceKey.create(
            Registries.DAMAGE_TYPE, CatchTheRainbowAddon.id("rain"));

    public RainPrisonEffect(EntityCustomEffectType<?> type) {
        super(type);
        needsTarget = true;
    }

    public static float firstUpkeep(StandPower power) {
        return Math.max(MIN_STAMINA, power.getStaminaCostShare(TICK_COST));
    }

    public static void cast(StandPower power) {
        LivingEntity user = power.getUser();
        double range = range(power);
        Vec3 eye = user.getEyePosition();
        Vec3 look = user.getLookAngle();
        power.consumeStamina(CAST_COST, true);
        var targets = user.level().getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(range),
                target -> target != user && target.isAlive() && !target.isSpectator()
                        && !(target instanceof StandEntity stand && stand.getUser() == user)
                        && inCone(target.getBoundingBox().getCenter().subtract(eye), look, range)
                        && user.hasLineOfSight(target) && RainExposure.isExposedToRain(target));
        targets.sort(Comparator.comparingDouble(target -> user.distanceToSqr(target)));
        var effects = power.userStandEffects;
        var prison = CatchTheRainbowAddon.PRISON.get();
        targets.stream().limit(8).forEach(target -> {
            // Recast sends the new age to current observers as well as late trackers.
            effects.getEffectTargeting(prison, target).ifPresent(effects::removeEffect);
            effects.addEffect(prison.create(user.level()).withTarget(target));
        });
    }

    private static double range(StandPower power) {
        return power.getPowerType().getStandStats().rangeMax()
                * StandUserSize.stand(power.getUser()).rangeScale();
    }

    private static boolean inCone(Vec3 offset, Vec3 look, double range) {
        return offset.lengthSqr() < range * range && offset.normalize().dot(look) > 0.5D;
    }

    public static void releaseAll(StandPower power) {
        power.userStandEffects.getEffectsOfType(CatchTheRainbowAddon.PRISON.get()).forEach(RainPrisonEffect::remove);
    }

    static boolean canMaintain(StandPower power, LivingEntity target) {
        LivingEntity user = power.getUser();
        return target != null && target.isAlive() && target.level() == user.level()
                && power.isSummoned() && power.getStamina() >= MIN_STAMINA
                && user.distanceTo(target) <= range(power) * 1.5D
                && RainExposure.isExposedToRain(target);
    }

    @Override
    protected void tick() {
        if (level.isClientSide()) return;
        LivingEntity target = getTargetLiving();
        LivingEntity user = getStandUser();
        // At its full age the link is over for the timer and cap writes too.
        if (tickCount >= DURATION_TICKS) {
            remove();
            return;
        }
        userPower.consumeStamina(TICK_COST, true);
        if (!canMaintain(userPower, target)) {
            remove();
            return;
        }
        if (target.invulnerableTime > 10) return;
        Vec3 motion = target.getKnownMovement().multiply(1.0D, target.onGround() ? 0.0D : 1.0D, 1.0D);
        if (motion.lengthSqr() <= 0.0004D) return;
        DamageSource source = new DamageSource(DamageUtil.type(level, RAIN), user, user);
        ((DamageSourceModified) source).jojo_ripples$modifyKnockback(0.0F, 0.35F);
        float damage = Math.min(damageCap(), 1.0F + 3.0F * (float) Math.min(motion.length(), 1.0D));
        if (damage <= 0) return;
        if (target.hurt(source, damage)) {
            userPower.addExp(0.05F);
        }
    }

    public float damageCap() {
        long now = level.isClientSide() ? level.getGameTime() : level.getServer().overworld().getGameTime();
        return capUntil > now ? cap : 4.0F;
    }

    @Override
    protected void start() {
        if (!level.isClientSide() && getTarget() != null) {
            getTarget().getPersistentData().remove(RainOverwrite.removedKey(userPower));
        }
    }

    @Override
    protected void writeAdditionalSaveData(CompoundTag tag) {
        super.writeAdditionalSaveData(tag);
        tag.putUUID("Generation", generation);
        if (timerWrite != null) tag.putUUID("TimerWrite", timerWrite);
        if (capWrite != null) tag.putUUID("CapWrite", capWrite);
        tag.putFloat("Cap", cap);
        tag.putLong("CapUntil", capUntil);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Generation")) generation = tag.getUUID("Generation");
        timerWrite = tag.hasUUID("TimerWrite") ? tag.getUUID("TimerWrite") : null;
        capWrite = tag.hasUUID("CapWrite") ? tag.getUUID("CapWrite") : null;
        cap = tag.contains("Cap") ? tag.getFloat("Cap") : 4.0F;
        capUntil = tag.getLong("CapUntil");
    }

    @Override
    public void writeAdditionalPacketData(FriendlyByteBuf buf, boolean owner) {
        super.writeAdditionalPacketData(buf, owner);
        buf.writeFloat(cap);
        buf.writeLong(capUntil);
    }

    @Override
    public void readAdditionalPacketData(FriendlyByteBuf buf, boolean owner) {
        super.readAdditionalPacketData(buf, owner);
        cap = buf.readFloat();
        capUntil = buf.readLong();
    }
    @Override protected void stop() {
        if (!level.isClientSide() && timerWrite != null && tickCount >= DURATION_TICKS) {
            OverwriteLifecycle.complete(level.getServer(), RainOverwrite.HANDLER, timerWrite);
        }
    }
}
