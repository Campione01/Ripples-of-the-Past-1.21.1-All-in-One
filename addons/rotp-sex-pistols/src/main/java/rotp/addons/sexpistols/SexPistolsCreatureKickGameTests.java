package rotp.addons.sexpistols;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsKicks;
import rotp.addons.sexpistols.registry.SexPistolsStands;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SexPistolsCreatureKickGameTests {
    @GameTest(template = "empty", templateNamespace = "rotp_addon_api_smoke", batch = "pistols_creature_kick")
    public static void redirectsOwnArrowTowardTargetOnlyOnce(GameTestHelper helper) {
        var scene = new Fixture(helper, EntityType.SKELETON);
        try {
            Arrow foreign = scene.arrow(scene.target, 0, 2, 0);
            helper.assertTrue(!SexPistolsKicks.redirect(scene.owner, foreign, scene.target)
                    && foreign.getDeltaMovement().equals(Fixture.INITIAL_MOTION), "A foreign arrow was redirected");
            Arrow own = scene.arrow(scene.owner, 0, 2, 0);
            helper.assertTrue(SexPistolsKicks.redirect(scene.owner, own, scene.target), "The creature's own arrow did not get a kick");
            Vec3 kicked = own.getDeltaMovement();
            Vec3 expected = scene.target.getBoundingBox().getCenter().subtract(own.position()).normalize();
            helper.assertTrue(kicked.normalize().dot(expected) > 0.999D && kicked.length() > 1.0D && kicked.length() < 1.3D,
                    "The kick did not aim at the target and slightly increase speed");
            helper.assertTrue(!SexPistolsKicks.redirect(scene.owner, own, scene.target)
                    && own.getDeltaMovement().equals(kicked), "The same arrow got a second kick");
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    public static final class Fixture {
        public static final Vec3 INITIAL_MOTION = new Vec3(0.0D, 0.0D, 1.0D);
        public final Mob owner;
        public final Cow target;
        public final StandPower power;
        private final ServerLevel level;
        private final List<Arrow> arrows = new ArrayList<>();

        public Fixture(GameTestHelper helper, EntityType<? extends Mob> type) {
            level = helper.getLevel();
            var origin = helper.absolutePos(BlockPos.ZERO);
            var chunk = new ChunkPos(origin);
            owner = type.create(level);
            target = EntityType.COW.create(level);
            owner.setPos(chunk.getMinBlockX() + 1.5D, origin.getY() + 45, chunk.getMinBlockZ() + 1.5D);
            target.setPos(owner.getX() + 8.0D, owner.getY(), owner.getZ());
            for (var entity : List.of(owner, target)) {
                entity.setNoAi(true);
                entity.setNoGravity(true);
                helper.assertTrue(level.addFreshEntity(entity), "Fixture spawn failed");
            }
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(SexPistolsStands.SEX_PISTOLS.get())).applied(),
                    "Fixture could not give Sex Pistols");
        }

        public Arrow arrow(LivingEntity shooter, int age, double x, double z) {
            Arrow arrow = new Arrow(EntityType.ARROW, level);
            arrow.setOwner(shooter);
            arrow.setPos(owner.getX() + x, owner.getY(0.5D), owner.getZ() + z);
            arrow.setDeltaMovement(INITIAL_MOTION);
            arrow.tickCount = age;
            if (!level.addFreshEntity(arrow)) {
                throw new IllegalStateException("Fixture arrow could not spawn");
            }
            arrows.add(arrow);
            return arrow;
        }

        public void close() {
            arrows.forEach(Arrow::discard);
            owner.discard();
            target.discard();
        }
    }
}
