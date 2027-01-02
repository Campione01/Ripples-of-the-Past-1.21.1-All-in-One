package rotp.addons.d4c;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.entity.D4CMinionEntity;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.init.ModCustomStats;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

/** 1.16: a summoned self was an ageable being by class, so it bled and gave a vampire what an animal gives. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CMinionBloodGameTests {
    private static final short KEY = 266;

    private D4CMinionBloodGameTests() {}

    @GameTest(template = "empty", batch = "d4cMinionBlood", timeoutTicks = 40)
    public static void aSummonedSelfGivesItsSummonerAnAnimalsBlood(GameTestHelper helper) {
        Vec3 pos = helper.absoluteVec(new Vec3(1.5, 2, 1));
        LivingEntity cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 2));
        D4CMinionEntity self = helper.spawnWithNoFreeWill(D4CAddon.SUMMONED_PLAYER.get(), new BlockPos(1, 2, 2));
        try (var summoner = new D4CRecordingServerPlayer(helper, "d4c-vampire", pos)) {
            ServerPlayer vampire = summoner.player;
            // the drain needs an empty hand, and joining puts something into it
            vampire.getInventory().clearContent();
            self.setOwner(vampire);
            helper.assertTrue(self.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 100))
                    && self.hasEffect(ModStatusEffects.BLEEDING), "The summoned self does not bleed");
            self.removeEffect(ModStatusEffects.BLEEDING);

            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(vampire);
            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            VampirismData data = PlayerPower.getPowerData(vampire, ModPlayerPowers.VAMPIRISM).orElseThrow();
            data.setVampireFullPower(true, vampire);
            helper.assertTrue(data.consumeBlood(vampire, 20.0F), "fixture: no room for the blood");
            float fromCow = drainOnce(vampire, power, data, cow);
            helper.assertTrue(fromCow > 0.0F, "fixture: the cow gave no blood, health " + cow.getHealth() + "/" + cow.getMaxHealth()
                    + ", difficulty " + helper.getLevel().getDifficulty() + ", told " + summoner.actionBarMessages());
            float fromSelf = drainOnce(vampire, power, data, self);
            helper.assertTrue(Math.abs(fromSelf - fromCow) < 1.0E-3F,
                    "A cow gave " + fromCow + " blood, the summoned self " + fromSelf);

            self.setHealth(1.0F);
            self.invulnerableTime = 0;
            drainOnce(vampire, power, data, self);
            int people = vampire.getStats().getValue(Stats.CUSTOM.get(ModCustomStats.VAMPIRE_PEOPLE_DRAINED));
            helper.assertTrue(self.isDeadOrDying() && people == 0,
                    "The summoned self was left at " + self.getHealth() + " health and counted as " + people + " people");
        }
        finally {
            cow.discard();
            self.discard();
        }
        helper.succeed();
    }

    /** The vampire presses and holds its own move at the target for one tick; what it gained. */
    private static float drainOnce(ServerPlayer vampire, PlayerPower power, VampirismData data, LivingEntity target) {
        LivingComponentAction actions = LivingComponentAction.getComponent(vampire);
        Ability drain = power.getAbility("vampirism_blood_drain");
        float before = data.getBloodLevel();
        try {
            actions.entityAim.setTarget(new ActionTarget(target));
            AbilityInput.keyPress(KEY, drain, vampire, null, InputMethod.HOLD, 0.0F, BufferingState.clickOnly(), drain.getAbilityId());
            actions.tick();
        }
        finally {
            AbilityInput.keyRelease(KEY, vampire);
            actions.entityAim.setTarget(ActionTarget.EMPTY);
            actions.setAction(null, vampire, SyncType.NO_SYNC);
        }
        return data.getBloodLevel() - before;
    }
}
