package rotp.addons.stand_bearing_creatures.entity.goal;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.tactic.FriendlyStandSupport;
import rotp.addons.stand_bearing_creatures.entity.tactic.PearlJamMobTactic;
import rotp.addons.stand_bearing_creatures.mechanics.combo.ComboManager;
import rotp.addons.stand_bearing_creatures.mechanics.combo.PowerComboData;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

public final class StandPowerMobGoal
        extends AbstractPowerMobGoal<StandPower> {

    final TimeEraseTactic timeErase;
    private final FriendlyStandSupport friendlySupport;
    private int outOfCombatTicks;
    private int nextSlot;
    private int slotPresses;

    public StandPowerMobGoal(Mob mob) {
        super(mob, MobPowerUtil.STAND_HELD_KEY_TAG);
        timeErase = new TimeEraseTactic(mob);
        friendlySupport = new FriendlyStandSupport(mob);
    }

    /** Checks the live ray rather than the mob's per-tick sensing cache. */
    public static boolean canReachTacticTarget(Mob mob, @Nullable LivingEntity target, double range) {
        return target != null && target != mob && target.isAlive() && target.level() == mob.level()
                && mob.distanceToSqr(target) <= range * range && mob.hasLineOfSight(target);
    }

    public static boolean summonTacticStand(Mob mob, StandPower power) {
        if (power.getUser() != mob || MobStandAI.use(mob) == MobStandAI.Use.DENY || !MobStandAI.maySummon(mob, power)) {
            return false;
        }
        if (!power.isSummoned() && !power.getPowerType().summon(mob, power)) {
            return false;
        }
        return hasVisibleStand(power.getSummonedStandEntity());
    }

    static boolean hasVisibleStand(@Nullable StandEntity stand) {
        if (stand == null || !stand.isAlive() || !stand.isAddedToLevel() || stand.isInvisible()) {
            return false;
        }
        EntityActionInstance action = stand.getCurStandAction();
        return action == null || action.ability != ModSpecialActions.STAND_UNSUMMON.get();
    }

    /** Only charge a usable cast. Summoning can run listeners that change the live target or stamina. */
    public static boolean beginTactic(Mob mob, StandPower power, float cost, BooleanSupplier canCommit) {
        return StandAbilityStamina.canPay(power, cost) && canCommit.getAsBoolean()
                && summonTacticStand(mob, power) && canCommit.getAsBoolean() && StandAbilityStamina.canPay(power, cost)
                && StandAbilityStamina.consume((Ability) null, power, cost, false);
    }

    // King Crimson's Time Erase is pressed by its own rule (the owner, 2026-11-11), before the goal picks a move.
    // UF4-CG-D08: a mob that cannot use its Stand now (MobStandAI HELD: a stun, or a summon its user's key would have
    // refused, as an unconscious Love Train vessel's) has nothing done with it: no summon, aim, press or putting away.
    @Override
    public void tick() {
        MobStandAI.Think think = MobStandAI.think(mob);
        if (think == MobStandAI.Think.HELD) {
            return;
        }
        if (think == MobStandAI.Think.DENIED) {
            timeErase.stop();
            StandPower power = power();
            if (power != null) {
                ManualHeldInput.releaseOnTargetLoss(mob, power.getPowerClass(), false);
            }
            StandSlots.unsummonAll(mob);
            friendlySupport.onDenied();
            super.stop();
            return;
        }
        friendlySupport.advance();
        StandPower power = power();
        if (power != null && friendlySupport.blocksNativeSummon(power) && !power.isSummoned()) {
            timeErase.stop();
        }
        else if (!friendlySupport.holdsCombatPick()) {
            timeErase.tick(power);
        }
        super.tick();
    }

    @Override
    public void stop() {
        timeErase.stop();
        super.stop();
    }

    // While the creature waits for its Time Erase (TimeEraseTactic.holdsBackPicks), it picks no other move.
    @Override
    Map<String, Ability> pool(StandPower power) {
        return timeErase.holdsBackPicks() || friendlySupport.replacesNativeTactic(power)
                        || !power.isSummoned() && friendlySupport.blocksNativeSummon(power)
                ? Map.of() : super.pool(power);
    }

    @Override
    @Nullable
    protected StandPower power() {
        return StandPower.get(mob);
    }

    @Override
    @Nullable
    protected PowerComboData comboData(StandPower power) {
        return power.getPowerType() != null
                ? ComboManager.stand(power.getPowerType().getId())
                : null;
    }

    @Override
    protected int resolveLevel(StandPower power) {
        return power.getResolveLevel();
    }

    @Override
    protected double maximumTargetRange(StandPower power) {
        double base = MobPowerUtil.isLongRange(power.getPowerType()) ? 32.0D : 12.5D;
        return base * StandUserSize.mobTargetScale(scaleSource(power));
    }

    @Override
    protected double comboScale(StandPower power) {
        return StandUserSize.comboScale(scaleSource(power));
    }

    // Both core rulers use the specified Stand's exemption, or the active slot before summon.
    private LivingEntity scaleSource(StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        return stand != null ? stand : mob;
    }

    @Override
    protected double resourceAmount(StandPower power) {
        return power.getStamina();
    }

    // 1.16 050 StandAI.isActionAvailable: a step, pick or block action
    // whose cost the stamina cannot pay is not available. An infinite
    // stamina reads as the full bar there and here.
    @Override
    protected boolean paysStaminaCost(StandPower power, Ability ability) {
        return ability.getStaminaCost(power) <= power.getStamina();
    }

    @Override
    protected void preparePower(StandPower power) {
        boolean supportOnly = friendlySupport.replacesNativeTactic(power);
        if (!supportOnly) {
            friendlySupport.prepareNative(power, () -> power.getPowerType().summon(mob, power));
        }
        if (power.isSummoned() || supportOnly) {
            int extra = StandSlots.extraSlots(mob);
            for (int slot = 1; slot <= extra; slot++) {
                StandPower other = StandSlots.power(mob, slot);
                // a slot Stand whose summon alone its user's key would have refused stays in
                if (other != null && other.hasPower() && !friendlySupport.replacesNativeTactic(other)) {
                    friendlySupport.prepareNative(other, () -> MobStandAI.maySummon(mob, other)
                            && StandSlots.summon(mob, StandSlots.slotOf(other)));
                }
            }
        }
    }

    @Override
    @Nullable
    protected LivingEntity fightTarget() {
        return MobStandAI.target(mob);
    }

    @Override
    protected boolean turnsToTarget() {
        return !MobStandAI.standOnly(mob) && !friendlySupport.hasSupportPower(power());
    }

    @Override
    protected boolean thinkHolds(StandPower power, LivingEntity target) {
        return MobStandAI.use(mob) == MobStandAI.Use.DENY || timeErase.holdsBackPicks();
    }

    @Override
    protected void afterPick(StandPower power, LivingEntity target) {
        int extra = StandSlots.extraSlots(mob);
        if (extra == 0) {
            return;
        }
        int slot = nextSlot % extra + 1;
        nextSlot = slot % extra;
        StandPower other = StandSlots.power(mob, slot);
        if (other == null || !other.hasPower() || !other.isSummoned()) {
            return;
        }
        List<Ability> choices = StandSlots.inSlot(mob, slot, () -> {
            aimAlong(mob, LivingComponentAction.getAim(mob).getTarget());
            return pool(other).values().stream()
                    .filter(ability -> ability instanceof StandEntityAbility && paysStaminaCost(other, ability)).toList();
        });
        if (!choices.isEmpty() && StandSlots.press(mob, slot, choices.get(mob.getRandom().nextInt(choices.size())),
                new FriendlyByteBuf(Unpooled.EMPTY_BUFFER), InputMethod.CLICK) != null) {
            slotPresses++;
        }
    }

    int slotPresses() {
        return slotPresses;
    }

    private void putAwaySlots(boolean mainOut) {
        for (int slot = StandSlots.extraSlots(mob); slot > 0; slot--) {
            StandPower other = StandSlots.power(mob, slot);
            if (other != null && (!mainOut || friendlySupport.replacesNativeTactic(other))
                    && !friendlySupport.keepsSummoned(other)) {
                StandSlots.unsummon(mob, slot);
            }
        }
    }

    // 1.16 StandAI listed the unlocked actions for each pick, which drew
    // every time stop's training at random. The unlocked skills are the
    // core's Resolve unlocks, as 1.16's getAllUnlockedActions were.
    @Override
    protected void beforePick(StandPower power) {
        MobPowerUtil.randomizeTimeStopTraining(power, mob.getRandom());
    }

    // 1.16 StandAI's same-tick unsummon dropped the charge it had fired.
    @Override
    protected boolean firesHeldOnTargetLoss() {
        return false;
    }

    // R773 STANDPOOL: the Stand's own tactic (MobStandTactics) may claim the think; the press pick waits.
    @Override
    protected boolean tacticClaims(StandPower power, LivingEntity target) {
        if (MobStandAI.think(mob) != MobStandAI.Think.PRESS || timeErase.holdsBackPicks()) {
            return true;
        }
        if (friendlySupport.think(power, target)) {
            return true;
        }
        friendlySupport.resumeCombatStand();
        if (friendlySupport.hasSupportPower(power)) {
            preparePower(power);
        }
        return !friendlySupport.replacesNativeTactic(power)
                && (!friendlySupport.blocksNativeSummon(power) || power.isSummoned())
                && MobStandTactics.think(mob, target, power, true);
    }

    // Out of combat, an installed tactic or a bonded support slot thinks every 20th tick.
    @Override
    protected void outOfCombatThink(StandPower power, @Nullable LivingEntity target) {
        putAwaySlots(power.isSummoned());
        if (!timeErase.holdsBackPicks() && (MobStandTactics.has(power) || friendlySupport.hasSupportPower(power))
                && ++outOfCombatTicks % 20 == 0
                && !friendlySupport.think(power, target) && !friendlySupport.replacesNativeTactic(power)) {
            MobStandTactics.think(mob, target, power, false);
        }
    }

    // 1.16 StandAI unsummoned with toggleSummon: the Stand played its
    // unsummon once the task it could not cancel (a recovery, a click
    // action) was over. forceUnsummon removed it at once and silently.
    // A mad Purple Haze refuses this unsummon and stays out, as in 1.16:
    // its tick stopped the unsummon task every tick (060 PurpleHazeEntity).
    @Override
    protected void onTargetLost(StandPower power) {
        if (!power.isSummoned() || MobStandAI.use(mob) != MobStandAI.Use.DENY
                && (friendlySupport.keepsSummoned(power) || PearlJamMobTactic.showingMeal(mob, power))) {
            return;
        }
        StandEntity stand = power.getSummonedStandEntity();
        EntityActionInstance action = stand != null
                ? stand.getCurStandAction()
                : null;
        if (action == null || action.isOver()) {
            power.getPowerType().unsummon(mob, power);
        }
    }
}
