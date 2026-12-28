package rotp.addons.beachboy.util;

import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.StandPower;
import rotp.addons.beachboy.entity.BeachBoyHookEntity;

public final class BeachBoyCasts {
    public static final double RANGE = 15.0D;
    private static final String ACTIVE_HOOK = "rotp_mwp:beach_boy_hook";

    private BeachBoyCasts() {}

    @Nullable
    public static BeachBoyHookEntity cast(LivingEntity owner, LivingEntity target) {
        double range = RANGE * StandUserSize.stand(owner).rangeScale();
        if (!(owner instanceof Mob) || !(owner.level() instanceof ServerLevel level)
                || target == owner || !owner.isAlive() || !target.isAlive() || target.level() != level
                || owner.distanceToSqr(target) > Mth.square(range) || owner.isAlliedTo(target)
                || !BeachBoyStandUtil.isBeachBoyUser(owner) || active(owner) != null) {
            return null;
        }
        BeachBoyHookEntity hook = new BeachBoyHookEntity(level, owner);
        hook.setCreatureLine(true);
        hook.setLineBlockCollision(false);
        hook.setLineThornsEnabled(false);
        hook.setMaxLineLength((float) range);
        hook.embedIn(target, false);
        if (!level.addFreshEntity(hook)) {
            return null;
        }
        owner.getPersistentData().putUUID(ACTIVE_HOOK, hook.getUUID());
        return hook;
    }

    @Nullable
    public static BeachBoyHookEntity active(LivingEntity owner) {
        var data = owner.getPersistentData();
        if (owner.level() instanceof ServerLevel level && data.hasUUID(ACTIVE_HOOK)) {
            if (level.getEntity(data.getUUID(ACTIVE_HOOK)) instanceof BeachBoyHookEntity hook
                    && hook.isAlive() && hook.getOwner() == owner && hook.isCreatureLine()) {
                return hook;
            }
            data.remove(ACTIVE_HOOK);
        }
        return null;
    }

    public static boolean reel(BeachBoyHookEntity hook) {
        if (hook.level().isClientSide() || !hook.isCreatureLine()
                || !(hook.getOwner() instanceof LivingEntity owner)
                || !(hook.getHookedEntity() instanceof LivingEntity target) || !target.isAlive()) {
            return false;
        }
        Vec3 before = target.position();
        Vec3 toward = owner.position().subtract(before);
        double distance = toward.length();
        if (distance <= 1.0D) {
            return false;
        }
        target.move(MoverType.SELF, toward.scale(Math.min(1.0D, distance - 1.0D) / distance));
        target.hurtMarked = true;
        hook.snapToHost();
        return !target.position().equals(before);
    }

    public static boolean crush(BeachBoyHookEntity hook) {
        if (hook.level().isClientSide() || !hook.isCreatureLine()
                || !(hook.getOwner() instanceof LivingEntity owner)) {
            return false;
        }
        boolean acted = BeachBoyCombatUtil.performRip(hook.level(), owner, StandPower.get(owner), true, hook);
        hook.discard();
        return acted;
    }

    public static void breakAfterHit(LivingEntity owner, @Nullable Entity attacker) {
        if (attacker == null) {
            return;
        }
        BeachBoyHookEntity hook = active(owner);
        if (hook != null && hook.getHookedEntity() == attacker) {
            hook.discard();
        }
    }
}
