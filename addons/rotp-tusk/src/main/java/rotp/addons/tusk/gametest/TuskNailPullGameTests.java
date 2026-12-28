package rotp.addons.tusk.gametest;

import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.effect.InfiniteSpinEffect;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskNailPullGameTests {
    private TuskNailPullGameTests() {}

    @GameTest(template = "empty", batch = "tusk_nail_pull_1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void goldenNailPullsBackToTheImpactFeet(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var shooter = TuskAct4NailGameTests.act4(helper, "TuskPullShot");
            Vec3 feet = shooter.feet.add(0, 0, 6);
            var victim = shooter.spawnStillZombie(feet);
            victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            victim.setHealth(victim.getMaxHealth());
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(victim));
            TuskAct4NailGameTests.fire(helper, shooter, 35, true, nail -> {
                helper.assertTrue(nail.carrierGolden(), "Setup: the fired ACT4 nail lacks Perfect Golden Spin");
                helper.startSequence().thenWaitUntil(() ->
                        helper.assertTrue(InfiniteSpinEffect.appliedBy(victim, shooter.owner.getUUID()),
                                "Waiting for the golden nail to land")
                ).thenExecute(() -> {
                    double height = victim.getBbHeight() * 0.4F;
                    Vec3 level = feet.add(0, -height, 0);
                    checkMotion(helper, victim, level.add(2, 0, 0), Vec3.ZERO, Vec3.ZERO,
                            "The nail pulled at exactly two blocks");
                    Vec3 away = feet.add(3, 0, 0);
                    Vec3 inward = new Vec3(-3, -height, 0).normalize();
                    checkMotion(helper, victim, away, Vec3.ZERO, inward.scale(0.4),
                            "The golden nail did not pull from 40% height toward the original feet");
                    checkMotion(helper, victim, away, inward.scale(1.3), inward.scale(1.5),
                            "The nail accelerated the target past its speed limit");
                    checkMotion(helper, victim, away, inward.scale(2), inward.scale(2),
                            "The nail changed an already faster inward speed");
                    checkMotion(helper, victim, away, inward.scale(-2), inward.scale(-1.6),
                            "The nail did not slow an escaping target by one impulse");
                    InfiniteSpinEffect.applyNail(victim, shooter.owner, true);
                    helper.assertTrue(!InfiniteSpinEffect.active(victim), "A second nail failed to reverse the spin");
                    checkMotion(helper, victim, feet.add(7, 0, 0), Vec3.ZERO, Vec3.ZERO,
                            "Reversing the spin left the pull active");
                }).thenSucceed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_nail_pull_2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void otherSpinSourcesHaveNoNailPull(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskPullOther");
            var victim = fixture.spawnStillZombie(fixture.feet.add(0, 0, 3));
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(victim));
            InfiniteSpinEffect.apply(victim, fixture.owner, true);
            helper.assertTrue(InfiniteSpinEffect.isGolden(victim), "Setup: no non-nail golden spin");
            checkMotion(helper, victim, victim.position().add(4, 0, 0), Vec3.ZERO, Vec3.ZERO,
                    "A golden rotation without a nail pulled the target");
            InfiniteSpinEffect.clear(victim);
            InfiniteSpinEffect.applyNail(victim, fixture.owner, false);
            helper.assertTrue(InfiniteSpinEffect.active(victim) && !InfiniteSpinEffect.isGolden(victim),
                    "The non-golden impact lost its existing rotation");
            checkMotion(helper, victim, victim.position().add(-4, 0, 0), Vec3.ZERO, Vec3.ZERO,
                    "A nail without Perfect Golden Spin pulled the target");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_nail_pull_3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailPullOnlyMovesThePlayerInTheImpactDimension(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskPullPlayer");
            var player = fixture.owner;
            var caster = fixture.spawnStillZombie(fixture.feet.add(0, 0, 5));
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(player));
            InfiniteSpinEffect.applyNail(player, caster, true);
            player.hurtMarked = false;
            checkMotion(helper, player, fixture.feet.add(0, 3, 0), Vec3.ZERO, new Vec3(0, -0.4, 0),
                    "The golden nail did not pull the player");
            helper.assertTrue(player.hurtMarked, "The server did not mark the player's velocity for delivery");
            var nether = fixture.level.getServer().getLevel(Level.NETHER);
            helper.assertTrue(nether != null && player.teleportTo(nether, player.getX(), 160, player.getZ(),
                    Set.of(), 0, 0) && player.level() == nether, "Setup: the player could not change dimensions");
            player.hasChangedDimension();
            checkMotion(helper, player, player.position().add(4, 0, 0), Vec3.ZERO, Vec3.ZERO,
                    "The nail pulled toward coordinates in another dimension");
            helper.assertTrue(InfiniteSpinEffect.isGolden(player), "Changing dimension removed the rotation");
            helper.succeed();
        });
    }

    // Sample one post-tick between damage pulses, before vanilla drag or the next barrage swing.
    private static void checkMotion(GameTestHelper helper, LivingEntity target, Vec3 position, Vec3 before,
                                    Vec3 expected, String reason) {
        target.setPos(position);
        target.setDeltaMovement(before);
        if (++target.tickCount % 10 == 0) {
            target.tickCount++;
        }
        InfiniteSpinEffect.onEntityTick(new EntityTickEvent.Post(target));
        helper.assertTrue(target.position().equals(position) && target.getDeltaMovement().distanceToSqr(expected) < 1.0E-10,
                reason + ", expected " + expected + ", got " + target.getDeltaMovement());
    }
}
