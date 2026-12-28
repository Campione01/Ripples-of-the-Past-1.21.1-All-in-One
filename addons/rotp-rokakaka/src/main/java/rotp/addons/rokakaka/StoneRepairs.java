package rotp.addons.rokakaka;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import rotp.core.api.healing.CrazyDiamondRestoreExtension;
import rotp.core.api.healing.CrazyDiamondRestoreExtensions;
import rotp.core.api.healing.GoldExperienceHealKind;
import rotp.core.api.healing.GoldExperienceLivingHealContext;
import rotp.core.api.healing.GoldExperienceLivingHealExtension;
import rotp.core.api.healing.GoldExperienceLivingHealExtensions;
import rotp.core.api.healing.LivingRestoreContext;
import rotp.core.api.healing.RestoreAugmentation;
import rotp.core.impl.powers.vampirism.abilities.VampirismBloodDrainAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandUtil;

final class StoneRepairs implements CrazyDiamondRestoreExtension, GoldExperienceLivingHealExtension {
    private static final int[] PRIORITY = {6, 5, 4, 0, 1, 2, 3};
    private static final RestoreAugmentation REPAIRING = new RestoreAugmentation(true, true, 0);

    static void register() {
        NeoForge.EVENT_BUS.addListener(StoneRepairs::bloodDrain);
        var repairs = new StoneRepairs();
        var owner = RokakakaAddon.id("stone_repair");
        CrazyDiamondRestoreExtensions.register(owner, repairs);
        GoldExperienceLivingHealExtensions.register(owner, repairs);
    }

    // The effective severity also includes temporary and neurological stone. Repair each source once.
    private static int firstZone(RokakakaState state) {
        for (int zone : PRIORITY) {
            if (state.zoneSeverities[zone] > 0) return zone;
        }
        return -1;
    }

    static boolean damaged(RokakakaState state) {
        return state != null && (firstZone(state) >= 0 || state.tempLimbZone >= 0 || state.neuroPetrification > 0);
    }

    @Override
    public boolean hasHealableCondition(LivingEntity target, LivingEntity healer) {
        return damaged(RokakakaState.peek(target));
    }

    @Override
    public void afterLivingHeal(GoldExperienceLivingHealContext context) {
        if (context.kind() == GoldExperienceHealKind.BODY_TISSUE) return;
        LivingEntity target = context.target();
        RokakakaState state = RokakakaState.peek(target);
        if (damaged(state)) repair(target, state, true);
    }

    @Override
    public RestoreAugmentation afterLivingRestoreAttempt(LivingRestoreContext context) {
        LivingEntity target = StandUtil.getStandUser(context.target());
        if (target == context.healer() || target.level().isClientSide() || !target.isAlive()) {
            return RestoreAugmentation.none();
        }
        RokakakaState state = RokakakaState.peek(target);
        if (!damaged(state)) return RestoreAugmentation.none();
        if (++state.restoreTicks >= 10) repair(target, state, false);
        return REPAIRING;
    }

    private static void bloodDrain(LivingDamageEvent.Post event) {
        // Zombies share BLOOD_DRAIN. Only a vampire's active feeding action repairs stone.
        if (!event.getSource().is(ModDamageTypes.BLOOD_DRAIN)
                || !(event.getSource().getEntity() instanceof LivingEntity vampire) || vampire.level().isClientSide()
                || event.getBlockedDamage() > 0 && event.getNewDamage() <= 0
                || PlayerPower.getPowerData(vampire, ModPlayerPowers.VAMPIRISM).isEmpty()
                || !(LivingComponentAction.getCurEntityAction(vampire, PowerClass.PLAYER_POWER)
                        instanceof VampirismBloodDrainAbility.BloodDrainInstance drain)
                || drain.getPhase() != ActionPhase.PERFORM) return;
        var state = RokakakaState.peek(vampire);
        if (state == null || state.rockDiseaseStage == 0 && !damaged(state)) return;
        int part = firstZone(state);
        if (part >= 0) state.zoneSeverities[part] = 0;
        if (state.tempLimbZone >= 0 && (part < 0 || part == state.tempLimbZone)) clearTemporary(state);
        if (state.rockDiseaseStage > 0) state.disease(state.rockDiseaseStage - 1);
        if (state.neuroPetrification > 0) state.neuroPetrification--;
        if (!damaged(state)) state.restoreTicks = 0;
        RokakakaState.sync(vampire);
    }

    private static void clearTemporary(RokakakaState state) {
        state.tempLimbZone = -1;
        state.tempLimbRemainingOnlineTicks = 0;
    }

    private static void repair(LivingEntity target, RokakakaState state, boolean whole) {
        var recovery = Recovery.before(target);
        int zone = firstZone(state);
        if (zone >= 0) {
            state.zoneSeverities[zone] = whole ? 0 : (byte) (state.zoneSeverities[zone] - 1);
        } else if (state.tempLimbZone >= 0) {
            clearTemporary(state);
        } else {
            state.neuroPetrification = whole ? 0 : (byte) (state.neuroPetrification - 1);
        }
        if (!whole || !damaged(state)) state.restoreTicks = 0;
        RokakakaState.sync(target);
        recovery.repaired();
    }
}
