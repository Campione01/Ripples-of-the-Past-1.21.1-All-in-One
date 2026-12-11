package rotp.addons.lonesomeme;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.rope.RopeBindEffect;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(LonesomeMeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LonesomeCreatureGameTests {
    @GameTest(template = "empty", batch = "lonesome_creature_bind", timeoutTicks = 35)
    public static void creatureThrowsRopeAndBindsItsTarget(GameTestHelper helper) {
        var scene = new Fixture(helper);
        if (!LonesomeMeAddon.performForCreature(scene.owner, LonesomeMeAddon.Move.BIND_TARGET)) {
            scene.close();
            helper.fail("The creature did not throw its rope");
        }
        helper.runAfterDelay(20, () -> {
            try {
                scene.assertBound(helper);
                helper.assertTrue(scene.target.hasEffect(ModStatusEffects.IMMOBILIZE), "The rope did not restrain its target");
            }
            finally {
                scene.close();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "lonesome_creature_dodge", timeoutTicks = 35)
    public static void damageWhileTheRopeIsBoundStartsAShortDodge(GameTestHelper helper) {
        var scene = new Fixture(helper);
        if (!LonesomeMeAddon.performForCreature(scene.owner, LonesomeMeAddon.Move.BIND_TARGET)) {
            scene.close();
            helper.fail("The creature did not throw the rope for its dodge");
        }
        helper.runAfterDelay(20, () -> {
            try {
                scene.assertBound(helper);
                scene.owner.hurt(scene.owner.damageSources().generic(), 2.0F);
                BodyTravelEffect travel = BodyTravelEffect.current(scene.owner);
                helper.assertTrue(travel != null && travel.getFeetEnd().x - travel.getFeetStart().x > 1.5D
                                && travel.getFeetEnd().distanceTo(travel.getFeetStart()) <= 2.5D,
                        "Taking damage did not begin a short dodge along the rope");
            }
            finally {
                scene.close();
            }
            helper.succeed();
        });
    }

    public static final class Fixture {
        public final Husk owner;
        public final Cow target;
        public final StandPower power;

        public Fixture(GameTestHelper helper) {
            var level = helper.getLevel();
            BlockPos origin = helper.absolutePos(BlockPos.ZERO);
            var chunk = new ChunkPos(origin);
            owner = EntityType.HUSK.create(level);
            target = EntityType.COW.create(level);
            owner.setPos(chunk.getMinBlockX() + 3.5, origin.getY() + 45, chunk.getMiddleBlockZ() + 0.5);
            target.setPos(owner.getX() + 9, owner.getY(), owner.getZ());
            for (var entity : List.of(owner, target)) {
                entity.setNoAi(true);
                entity.setNoGravity(true);
                helper.assertTrue(level.addFreshEntity(entity), "Fixture spawn failed");
            }
            owner.setTarget(target);
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(LonesomeMeAddon.STAND.get())).applied(),
                    "Fixture could not give Oh! Lonesome Me");
        }

        public void assertBound(GameTestHelper helper) {
            var rope = LonesomeRopeEntity.getAttachedRope(owner);
            helper.assertTrue(rope != null && rope.getEntityAttachedTo() == target && RopeBindEffect.isBound(target),
                    "The thrown rope did not bind the target");
        }

        public void close() {
            BodyTravelEffect.end(owner);
            var rope = LonesomeRopeEntity.getRopeOf(owner);
            if (rope != null) {
                rope.discard();
            }
            owner.discard();
            target.discard();
        }
    }
}
