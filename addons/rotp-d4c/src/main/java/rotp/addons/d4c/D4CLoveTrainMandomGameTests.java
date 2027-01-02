package rotp.addons.d4c;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CLoveTrainMandomGameTests {
    private D4CLoveTrainMandomGameTests() {}

    @GameTest(template = "empty", batch = "d4c_mandom_charge", timeoutTicks = 600 + GameTestChunkTickets.WAIT_TICKS)
    public static void aRunningTrainLeavesOutTheWeaknessFromItsCharge(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, test -> new Scene(test).play(true));
    }

    @GameTest(template = "empty", batch = "d4c_mandom_ended", timeoutTicks = 200 + GameTestChunkTickets.WAIT_TICKS)
    public static void anEndedTrainStaysOffTheStandAndItsUser(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, test -> new Scene(test).play(false));
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final D4CRecordingServerPlayer owner;
        private final ServerPlayer player;
        private D4CRecordingServerPlayer rewinder;
        private StandEntity stand;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            owner = new D4CRecordingServerPlayer(helper, "lt-mandom", helper.absoluteVec(new Vec3(1.5, 4, 1.5)));
            player = owner.player;
            helper.testInfo.addListener(this);
        }

        void play(boolean charging) {
            player.setGameMode(GameType.CREATIVE);
            var power = StandPower.get(player);
            power.setStand(D4CAddon.D4C.get());
            power.skipProgression();
            helper.assertTrue(D4CAddon.D4C.get().summon(player, power), "D4C was not summoned");
            stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            D4CCorpseTestPlayers.giveWhole(player, 0);
            power.tick();
            if (charging) {
                var ability = power.getAbility("love_train");
                helper.assertTrue(AbilityInput.withConditionCheck(ability, player), "the Love Train press was refused");
                AbilityInput.keyPress((short) 77, ability, player, new FriendlyByteBuf(Unpooled.buffer()), InputMethod.HOLD,
                        0.0F, BufferingState.clickCanBuffer(), ability.abilityId);
            } else {
                helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), player),
                        "Love Train did not start");
            }
            helper.onEachTick(player::doTick);
            // Mandom looks back 120 ticks, into the interval between the two changes.
            int start = charging ? 400 : 1;
            helper.runAfterDelay(start, () -> {
                rewinder = new D4CRecordingServerPlayer(helper, "mandom-lt", player.position().add(5, 0, 0));
                var given = StandPowerTransitions.insert(PowerClass.STAND.attachGet(rewinder.player),
                        StandInstance.fromExistingStandId(ResourceLocation.parse("rotp_mandom:mandom")));
                helper.assertTrue(given.applied(), "Mandom was not granted: " + given.status());
                if (charging) {
                    var action = LivingComponentAction.getCurEntityAction(stand);
                    helper.assertTrue(action != null && action.getPhase() == ActionPhase.BUTTON_CHARGE
                                    && player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300)),
                            "Weakness did not land during the charge");
                }
                player.addEffect(new MobEffectInstance(MobEffects.GLOWING, 300));
                stand.addEffect(new MobEffectInstance(MobEffects.GLOWING, 300));
            });
            helper.runAfterDelay(start + 60, () -> {
                helper.assertTrue(player.hasEffect(MobEffects.GLOWING) && stand.hasEffect(MobEffects.GLOWING)
                                && player.hasEffect(D4CAddon.LOVE_TRAIN) != charging
                                && stand.hasEffect(D4CAddon.LOVE_TRAIN) != charging
                                && player.hasEffect(MobEffects.WEAKNESS) == charging,
                        "the sampled effects are missing");
                player.removeEffect(MobEffects.GLOWING);
                stand.removeEffect(MobEffects.GLOWING);
                helper.assertTrue(!player.hasEffect(MobEffects.GLOWING) && !stand.hasEffect(MobEffects.GLOWING),
                        "the control effect did not come off");
                if (!charging) helper.assertTrue(D4CPhase2BService.deactivateLoveTrain(player), "the train did not end");
            });
            helper.runAfterDelay(start + 155, () -> {
                checkTrain(charging);
                try {
                    var rewind = Class.forName("rotp.addons.mandom.state.MandomRewindService")
                            .getMethod("rewind", ServerLevel.class, LivingEntity.class, LivingEntity.class);
                    var result = rewind.invoke(null, helper.getLevel(), rewinder.player, null);
                    helper.assertTrue("SUCCESS".equals(result.toString()), "Mandom failed: " + result);
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Mandom's rewind could not run", failure);
                }
                checkTrain(charging);
                helper.assertTrue(player.hasEffect(MobEffects.GLOWING) && stand.hasEffect(MobEffects.GLOWING),
                        "Mandom did not restore the ordinary effects on both bodies");
                helper.succeed();
            });
        }

        private void checkTrain(boolean running) {
            helper.assertTrue(StandPower.get(player).getSummonedStandEntity() == stand && stand.isAlive()
                            && D4CPhase2BService.ownsLoveTrainCorpse(player) == running
                            && player.hasEffect(D4CAddon.LOVE_TRAIN) == running
                            && stand.hasEffect(D4CAddon.LOVE_TRAIN) == running && !player.hasEffect(MobEffects.WEAKNESS),
                    "the loan, user and summoned Stand disagree, or Weakness returned");
            helper.assertTrue(!player.getAttribute(Attributes.ATTACK_DAMAGE).hasModifier(
                            ResourceLocation.withDefaultNamespace("effect.weakness")),
                    "without Weakness its loss of strength is on the player, for good");
        }

        private void close() {
            if (rewinder != null) rewinder.close();
            owner.close();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
    }
}
