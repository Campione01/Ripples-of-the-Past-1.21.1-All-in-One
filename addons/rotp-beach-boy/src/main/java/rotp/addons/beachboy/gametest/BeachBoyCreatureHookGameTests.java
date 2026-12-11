package rotp.addons.beachboy.gametest;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.util.BeachBoyCasts;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyCreatureHookGameTests {
    @GameTest(template = "empty", batch = "beach_creature_reel", timeoutTicks = 25)
    public static void creatureCastsThroughWallReelsAndCrushes(GameTestHelper helper) {
        var scene = new Fixture(helper);
        var hook = BeachBoyCasts.cast(scene.owner, scene.target);
        try {
            helper.assertTrue(hook != null && hook.getOwner() == scene.owner && hook.getHookedEntity() == scene.target,
                    "The hook did not reach the mob target through the wall");
        }
        catch (RuntimeException failure) {
            scene.close();
            throw failure;
        }
        helper.runAfterDelay(4, () -> {
            try {
                helper.assertTrue(BeachBoyCasts.active(scene.owner) == hook, "The creature's hook expired without a rod");
                double distance = scene.owner.distanceTo(scene.target);
                helper.assertTrue(BeachBoyCasts.reel(hook) && Math.abs(scene.owner.distanceTo(scene.target) - (distance - 1)) < 0.001,
                        "The hook did not reel the target one block");
                helper.assertTrue(BeachBoyCasts.crush(hook) && scene.target.getHealth() <= 2.0F && !hook.isAlive(),
                        "Heart crush did not deal heavy damage and end the creature cast");
            }
            finally {
                scene.close();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "beach_creature_break", timeoutTicks = 20)
    public static void targetHitBreaksTheCreatureLine(GameTestHelper helper) {
        var scene = new Fixture(helper);
        try {
            var hook = BeachBoyCasts.cast(scene.owner, scene.target);
            helper.assertTrue(hook != null, "No creature line to cut");
            scene.owner.hurt(scene.owner.damageSources().generic(), 1.0F);
            helper.assertTrue(hook.isAlive(), "Damage from a different source cut the line");
            scene.owner.invulnerableTime = 0;
            helper.assertTrue(scene.owner.hurt(scene.owner.damageSources().mobAttack(scene.target), 2.0F),
                    "The target hit did not damage the fixture");
            helper.assertTrue(!hook.isAlive() && BeachBoyCasts.active(scene.owner) == null, "The target's hit did not cut the line");
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    public static final class Fixture {
        public final Husk owner;
        public final Husk target;
        public final StandPower power;
        private final GameTestHelper helper;
        private final BlockPos wall;

        public Fixture(GameTestHelper helper) {
            this.helper = helper;
            var level = helper.getLevel();
            var origin = helper.absolutePos(BlockPos.ZERO);
            var chunk = new ChunkPos(origin);
            var center = new BlockPos(chunk.getMinBlockX() + 2, origin.getY() + 45, chunk.getMiddleBlockZ());
            owner = EntityType.HUSK.create(level);
            target = EntityType.HUSK.create(level);
            owner.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
            target.setPos(owner.getX() + 10, owner.getY(), owner.getZ());
            for (var entity : List.of(owner, target)) {
                entity.setNoAi(true);
                entity.setNoGravity(true);
                helper.assertTrue(level.addFreshEntity(entity), "Fixture spawn failed");
            }
            wall = center.east(5);
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
            owner.setTarget(target);
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(BeachBoyAddon.BEACH_BOY.get())).applied(),
                    "Fixture could not give Beach Boy");
        }

        public void close() {
            var hook = BeachBoyCasts.active(owner);
            if (hook != null) {
                hook.discard();
            }
            owner.discard();
            target.discard();
            helper.getLevel().removeBlock(wall, false);
            helper.getLevel().removeBlock(wall.above(), false);
        }
    }
}
