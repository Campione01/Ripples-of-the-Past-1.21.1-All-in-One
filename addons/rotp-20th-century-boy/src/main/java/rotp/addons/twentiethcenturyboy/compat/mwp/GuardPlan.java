package rotp.addons.twentiethcenturyboy.compat.mwp;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;
import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.MoveDirective;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

/** Transient decisions on this wearer's own power. Nothing is copied to a new wearer. */
final class GuardPlan extends StandTypePersistentData {
    boolean requesting;
    boolean automatic;
    long examined = Long.MIN_VALUE;
    private ControlHandle cover;

    GuardPlan(StandType stand) {
        super(stand);
    }

    @Override
    public void tick(Power<?> context) {
        super.tick(context);
        if (!(context instanceof StandPower power) || !(power.getUser() instanceof Mob mob)
                || mob.level().isClientSide() || !mob.isAlive() || mob.isNoAi() || !MobPowerUtil.isEligibleMob(mob)) {
            return;
        }
        // The goal picks every 20 ticks and stops ticking altogether while kneeling.
        // Use the same registered tactic between picks for short windups and release.
        LivingEntity target = MobStandAI.use(mob) == MobStandAI.Use.DENY ? null : MobStandAI.target(mob);
        MobStandTactics.think(mob, target, power, target != null && target.isAlive());
    }

    void takeCover(Mob mob, Vec3 point) {
        MoveDirective step = MoveDirective.to(point, 1.2, 0.3);
        if (cover == null || !cover.isLive()) {
            cover = MobControl.request(mob, ControlSlot.MOVE, ControlBand.STAND_COMBAT, step,
                    TwentiethCenturyBoyAddon.id("interpose"));
        } else {
            cover.update(step);
        }
    }

    void stopMoving() {
        if (cover != null) {
            cover.release();
            cover = null;
        }
    }

    void brace(Mob mob, StandPower power) {
        stopMoving();
        if (!power.isSummoned() && MobStandAI.maySummon(mob, power)) {
            requesting = true;
            try {
                automatic = getPowerType().summon(mob, power);
            } finally {
                requesting = false;
            }
        }
    }

    void standUp(Mob mob, StandPower power) {
        if (automatic && power.isSummoned()) {
            getPowerType().unsummon(mob, power);
        }
        // A fixed write refuses the dismissal. Keep the claim so the suit comes off once the write ends.
        automatic = automatic && power.isSummoned();
    }

    @Override
    public void onPowerCleared(Power<?> context, PowerType replacement) {
        stopMoving();
        automatic = false;
        super.onPowerCleared(context, replacement);
    }
}
