package rotp.addons.wired;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

public final class WiredStand extends StandType {
    WiredStand(ResourceLocation key, MovesetBuilder moves) {
        // StandInitWired's D/B/B/B/D. The cables and bait link have their own ranges.
        super(new StandStats.Builder().power(6).speed(12).range(16, 20).durability(12).precision(6).build(), moves, key);
        nonEntityStandControlPolicy(StandControlType.PHENOMENON, false, false);
        discStoryPartPriority = 26;
        summonSound(() -> WiredAddon.SUMMON);
        unsummonSound(() -> WiredAddon.RECALL);
    }

    @Override
    public boolean summon(LivingEntity user, StandPower power) {
        if (!super.summon(user, power)) return false;
        if (user != null && !user.level().isClientSide()) WiredData.of(user).start(user);
        return true;
    }

    @Override
    public void unsummon(LivingEntity user, StandPower power) {
        // MWP requests idle recall immediately after a support or long-distance think.
        // Let the live cable finish. Forced recall and denied Stand use still end it immediately.
        if (user instanceof Mob mob && !user.level().isClientSide() && WiredData.of(user).workingLine()
                && MobStandAI.use(mob) != MobStandAI.Use.DENY) return;
        super.unsummon(user, power);
    }

    @Override
    public void forceUnsummon(LivingEntity user, StandPower power) {
        if (user instanceof Mob mob && !mob.level().isClientSide()) StandCombatControl.disengage(mob);
        if (user != null && !user.level().isClientSide()) WiredData.of(user).stop(user);
        super.forceUnsummon(user, power);
    }

    @Override
    public StandTypePersistentData newDataInstance() {
        return new StandTypePersistentData(this) {
            @Override
            public void onPowerGiven(Power<?> power, PowerType oldType, PowerData oldData) {
                super.onPowerGiven(power, oldType, oldData);
                if (power.getUser() instanceof Mob mob && !mob.level().isClientSide()) WiredData.of(mob).equip();
            }

            // This tree spends Stand XP. Resolve alone must not auto-buy the next-bait skill.
            @Override
            public boolean unlockOriginalResolveSkills(StandPower power) {
                if (!power.isUserCreative()) return false;
                boolean changed = false;
                for (String skill : getAllSkills().keySet()) changed |= _setSkillUnlocked(skill, true, false);
                return changed;
            }

            @Override
            public void tick(Power<?> power) {
                super.tick(power);
                LivingEntity user = power.getUser();
                if (user == null || user.level().isClientSide()) return;
                if (user instanceof Mob) WiredData.of(user).equip();
                if (power instanceof StandPower stand && stand.isSummoned()) WiredData.of(user).tick(user);
            }

            @Override
            public void onPowerCleared(Power<?> power, PowerType next) {
                LivingEntity user = power.getUser();
                if (user != null && !user.level().isClientSide()) WiredData.of(user).stop(user);
                if (user instanceof Mob mob && !mob.level().isClientSide()) {
                    WiredData.of(mob).unequip();
                    StandCombatControl.disengage(mob);
                }
                super.onPowerCleared(power, next);
            }
        };
    }
}
