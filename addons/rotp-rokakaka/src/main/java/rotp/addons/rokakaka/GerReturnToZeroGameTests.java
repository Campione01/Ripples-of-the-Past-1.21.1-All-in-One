package rotp.addons.rokakaka;

import java.util.Arrays;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.rokakaka.RewindGameTests.Scene;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerReturnToZeroGameTests {
    private static final String SERVICE = "rotp.addons.ger.state.GerRtzRewindService";

    private GerReturnToZeroGameTests() {}

    @GameTest(template = "empty", batch = "rok_zero_original", timeoutTicks = 60)
    public static void rtzEatOriginalRevertsEverything(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer eater = scene.player(scene.feet, true);
        eater.setHealth(10);
        eater.addEffect(new MobEffectInstance(MobEffects.POISON, 310, 1));
        var fruit = Content.item("rokakaka_fruit");
        eater.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(fruit));
        byte[] zones = RokakakaState.get(eater).zoneSeverities.clone();
        ServerPlayer observer = scene.player(scene.feet.west(3), true);
        observer.setHealth(10);
        observer.addEffect(new MobEffectInstance(MobEffects.POISON, 310));
        zero(scene, 10, () -> {
            observer.setHealth(18);
            observer.removeEffect(MobEffects.POISON);
            eat(scene, eater);
            helper.assertTrue(eater.getInventory().countItem(fruit) == 0 && eater.getHealth() > 10
                            && !eater.hasEffect(MobEffects.POISON)
                            && !Arrays.equals(zones, RokakakaState.get(eater).zoneSeverities),
                    "The Original fruit must heal, cure poison and cause petrification before zero");
        }, () -> {
            ServerPlayer back = scene.current(eater);
            var poison = back.getEffect(MobEffects.POISON);
            helper.assertTrue(back.getInventory().countItem(fruit) == 1 && back.getHealth() <= 10
                            && poison != null && poison.getAmplifier() == 1
                            && Arrays.equals(zones, RokakakaState.get(back).zoneSeverities),
                    "The returned fruit must also undo the healing, poison cure and new stone");
            ServerPlayer other = scene.current(observer);
            helper.assertTrue(other.getHealth() <= 10 && other.hasEffect(MobEffects.POISON),
                    "The other player kept the healing and cure gained since the first use");
        });
    }

    @GameTest(template = "empty", batch = "rok_zero_new", timeoutTicks = 60)
    public static void rtzNewFruitRevertsEaterState(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer eater = scene.player(scene.feet, true);
        eater.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Content.item(Scene.NEW_FRUIT)));
        RokakakaState.get(eater).zoneSeverities[0] = 2;
        var cow = EntityType.COW.create(scene.level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(Vec3.atBottomCenterOf(scene.feet.east()));
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
        cow.setHealth(80);
        scene.add(cow);
        zero(scene, 10, () -> {
            eat(scene, eater);
            helper.assertTrue(scene.fruits(eater) == 0 && RokakakaState.get(eater).effective(0) == 0
                            && RokakakaState.get(cow).effective(0) == 2,
                    "The eater must pay for a real one-way stone transfer");
            eater.setHealth(8);
        }, () -> {
            ServerPlayer back = scene.current(eater);
            var state = RokakakaState.get(back);
            helper.assertTrue(scene.fruits(back) == 1 && state.effective(0) == 2
                            && state.exchangeCooldownDeadlineGameTime == 0 && state.lastUseGameTime == -1
                            && back.getHealth() == 8,
                    "Return to Zero must restore stone, deadline and exactly one fruit without undoing later damage");
        });
    }

    @GameTest(template = "empty", batch = "rok_zero_restored", timeoutTicks = 90)
    public static void rtzFusionAllOrNothingSurvivorRestored(GameTestHelper helper) {
        fusion(helper, 0);
    }

    @GameTest(template = "empty", batch = "rok_zero_outside", timeoutTicks = 90)
    public static void rtzFusionAllOrNothingSurvivorOutside(GameTestHelper helper) throws ReflectiveOperationException {
        int radius = Class.forName("rotp.addons.ger.ability.GerReturnToZeroAbility").getField("CHUNK_RADIUS").getInt(null);
        fusion(helper, radius + 1);
    }

    private static void fusion(GameTestHelper helper, int chunksAway) {
        Scene scene = new Scene(helper);
        ServerPlayer survivor = scene.pair(true, 2);
        if (chunksAway > 0) survivor.setPos(Vec3.atBottomCenterOf(scene.feet.east(16 * chunksAway)));
        UUID victim = scene.wolf.getUUID();
        zero(scene, 26, () -> {
            if (chunksAway > 0) {
                Vec3 at = Vec3.atBottomCenterOf(scene.feet);
                survivor.teleportTo(scene.level, at.x, at.y, at.z, 0, 0);
            }
            scene.open(survivor);
            scene.complete(survivor);
        }, () -> {
            ServerPlayer back = scene.current(survivor);
            helper.assertTrue(scene.level.getEntity(victim) instanceof Wolf wolf && wolf != scene.wolf
                            && wolf.isAlive() && !scene.recorded() && !WallEyesFusionState.get(back).fused
                            && back.getMaxHealth() == 20 && scene.fruits(back) == 2,
                    "The survivor, even one who entered later, loses the fusion and recovers both fruits and the wolf");
        });
    }

    private static void eat(Scene scene, ServerPlayer eater) {
        eater.getMainHandItem().finishUsingItem(scene.level, eater);
        Pairings.flush(scene.level.getServer());
    }

    private static void zero(Scene scene, int ticks, Runnable change, Runnable verify) {
        ServerPlayer owner = scene.player(scene.feet.south(4), true);
        StandPower power = scene.grant(owner, "geraddon:ger_stand");
        power.skipProgression();
        scene.helper.assertTrue(power.getPowerType().summon(owner, power), "The Requiem did not appear");
        power.getSummonedStandEntity().summonLockTicks = 0;
        scene.cleanup.add(() -> Scene.invoke(SERVICE, "forceClosePresentation", new Class<?>[] { ServerPlayer.class }, owner));
        scene.helper.startSequence()
                .thenExecute(() -> press(scene, owner, false))
                .thenWaitUntil(() -> scene.helper.assertTrue(running(owner), "The first use did not begin"))
                .thenExecuteAfter(1, change)
                .thenExecuteAfter(ticks, () -> {
                    if (scene.wolf != null) {
                        scene.helper.assertTrue(scene.level.getEntity(scene.wolf.getUUID()) == null,
                                "The wolf must have left the level before zero");
                    }
                    press(scene, owner, true);
                })
                .thenWaitUntil(() -> scene.helper.assertFalse(running(owner), "Return to Zero is still lit"))
                .thenExecute(() -> {
                    scene.helper.assertTrue(Boolean.TRUE.equals(Scene.invoke(SERVICE, "hasActivePresentation",
                            new Class<?>[] { ServerPlayer.class }, owner)), "Return to Zero did not happen");
                    verify.run();
                }).thenSucceed();
    }

    private static boolean running(ServerPlayer owner) {
        return Boolean.TRUE.equals(Scene.invoke(SERVICE, "isRunning", new Class<?>[] { ServerPlayer.class }, owner));
    }

    private static void press(Scene scene, ServerPlayer owner, boolean second) {
        Scene.invoke("rotp.addons.ger.gametest.GerRtzTimeStatesGameTests", "pressReturnToZero",
                new Class<?>[] { GameTestHelper.class, ServerPlayer.class, boolean.class }, scene.helper, owner, second);
    }
}
