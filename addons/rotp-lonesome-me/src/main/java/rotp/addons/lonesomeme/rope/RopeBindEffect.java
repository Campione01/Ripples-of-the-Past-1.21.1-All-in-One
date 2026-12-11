package rotp.addons.lonesomeme.rope;

import java.util.UUID;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.UserStandEffects;

public final class RopeBindEffect extends StandEffectInstance {
    private static final int IMMOBILIZE_REFRESH = 3;

    @Nullable private UUID ropeUuid;
    private int duration = 200;

    public RopeBindEffect(EntityCustomEffectType<?> effectType) {
        super(effectType);
        needsTarget = true;
    }

    static boolean bind(@Nullable LivingEntity owner, LonesomeRopeEntity rope, LivingEntity target) {
        if (owner == null || !(owner.level() instanceof ServerLevel level) || !rope.hasActiveOwner(owner)
                || rope.getEntityAttachedTo() != target) return false;
        StandPower power = StandPower.get(owner);
        if (power == null) return false;
        EntityCustomEffectType<RopeBindEffect> type = LonesomeMeAddon.ROPE_BIND.get();
        power.userStandEffects.getEffectsOfType(type)
                .filter(effect -> target.getUUID().equals(effect.getTargetUUID()))
                .forEach(RopeBindEffect::remove);
        RopeBindEffect effect = type.create(level);
        effect.ropeUuid = rope.getUUID();
        effect.duration = LonesomeMeAddon.bindDuration();
        power.userStandEffects.addEffect(effect.withTarget(target));
        return true;
    }

    public static boolean isBound(LivingEntity target) {
        return UserStandEffects.getEffectsTargetedBy(target, LonesomeMeAddon.ROPE_BIND.get())
                .anyMatch(effect -> !effect.isStopped()
                        && (target.level().isClientSide() || effect.hasLiveRope(target)));
    }

    public static boolean isBoundTo(LivingEntity target, LonesomeRopeEntity rope) {
        return liveBindings(target, rope).findAny().isPresent();
    }

    public static boolean endFromRope(LivingEntity target, LonesomeRopeEntity rope) {
        var bindings = liveBindings(target, rope).toList();
        bindings.forEach(effect -> effect.getUserPower().userStandEffects.removeEffect(effect));
        return !bindings.isEmpty();
    }

    private static Stream<RopeBindEffect> liveBindings(LivingEntity target, LonesomeRopeEntity rope) {
        return UserStandEffects.getEffectsTargetedBy(target, LonesomeMeAddon.ROPE_BIND.get())
                .filter(effect -> !effect.isStopped() && rope.getUUID().equals(effect.ropeUuid)
                        && effect.hasLiveRope(target));
    }

    private boolean hasLiveRope(@Nullable LivingEntity target) {
        if (target == null || !target.isAlive() || ropeUuid == null || !(target.level() instanceof ServerLevel level)) return false;
        LivingEntity owner = getStandUser();
        return level.getEntity(ropeUuid) instanceof LonesomeRopeEntity rope
                && rope.hasActiveOwner(owner) && rope.getEntityAttachedTo() == target;
    }

    @Override
    protected void start() {
        LivingEntity target = getTargetLiving();
        if (target != null && target.level() instanceof ServerLevel level && hasLiveRope(target)) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEASH_KNOT_PLACE,
                    SoundSource.PLAYERS, 1.0F, 0.7F);
        }
    }

    @Override
    protected void tick() {
        if (level.isClientSide()) return;
        LivingEntity target = getTargetLiving();
        if (target == null || tickCount > duration || !hasLiveRope(target)) {
            remove();
            return;
        }
        target.addEffect(new MobEffectInstance(ModStatusEffects.IMMOBILIZE, IMMOBILIZE_REFRESH, 0, false, false, false));
        target.setDeltaMovement(0, Math.min(target.getDeltaMovement().y, 0), 0);
        target.setSprinting(false);
        if (target instanceof Mob mob) mob.getNavigation().stop();
    }

    @Override
    protected void stop() {
        // The shared status may come from a different bind or power. Our refresh expires naturally.
    }

    @Override
    protected void writeAdditionalSaveData(CompoundTag tag) {
        super.writeAdditionalSaveData(tag);
        if (ropeUuid != null) tag.putUUID("Rope", ropeUuid);
        tag.putInt("Duration", duration);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        ropeUuid = tag.hasUUID("Rope") ? tag.getUUID("Rope") : null;
        duration = Mth.clamp(tag.getInt("Duration"), 20, 72_000);
    }
}
