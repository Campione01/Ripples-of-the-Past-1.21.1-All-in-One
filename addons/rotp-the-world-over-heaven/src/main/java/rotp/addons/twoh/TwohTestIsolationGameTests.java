package rotp.addons.twoh;

import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTestIsolationGameTests {
    private static Zombie leftover;

    private TwohTestIsolationGameTests() {}

    @GameTest(template = "empty", batch = "twohTestIsolation")
    public static void isolationKeepsAStrayStandMobOffTheTestsOwnCreatures(GameTestHelper helper) {
        var level = helper.getLevel();
        var user = new TwohMockPlayer(helper);
        var target = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        var own = zombie(helper, user.position().add(-2, 0, 0));
        var stray = zombie(helper, user.position().add(0, 0, 2));
        TwohTestIsolation.of(helper).guard(target).allow(own);
        try {
            var userPower = PowerClass.STAND.attachGet(user);
            userPower.setStand(TheWorldOverHeavenAddon.TWOH.get());
            helper.assertTrue(userPower.getPowerType().summon(user, userPower), "Could not summon the user's Stand");
            var strayType = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum"));
            helper.assertTrue(strayType != null, "Star Platinum is missing");
            var strayPower = PowerClass.STAND.attachGet(stray);
            strayPower.setStand(strayType);
            helper.assertTrue(strayType.summon(stray, strayPower), "Could not summon the stray mob's Stand");
            float health = target.getHealth();

            stray.setTarget(user);
            helper.assertTrue(stray.getTarget() == null, "A stray mob locked onto the guarded user");
            stray.setTarget(target);
            helper.assertTrue(stray.getTarget() == null, "A stray mob locked onto a guarded target");
            helper.assertTrue(!target.hurt(level.damageSources().mobAttack(stray), 4), "A stray mob hurt a guarded target");
            helper.assertTrue(!target.hurt(standHit(level, strayPower.getSummonedStandEntity()), 4),
                    "A stray mob's Stand hurt a guarded target");
            helper.assertTrue(target.getHealth() == health, "The guarded target lost health to the stray mob");
            helper.assertTrue(!user.addEffect(new MobEffectInstance(MobEffects.POISON, 100), stray)
                    && !user.hasEffect(MobEffects.POISON), "A stray mob poisoned the guarded user");

            own.setTarget(user);
            helper.assertTrue(own.getTarget() == user, "The test's own mob could not lock onto its user");
            helper.assertTrue(target.hurt(level.damageSources().mobAttack(own), 1), "The test's own mob could not hurt its target");
            target.invulnerableTime = 0;
            helper.assertTrue(target.hurt(standHit(level, userPower.getSummonedStandEntity()), 1),
                    "The user's own Stand could not hurt the guarded target");
            target.invulnerableTime = 0;
            helper.assertTrue(target.hurt(level.damageSources().generic(), 1), "The world could not hurt a guarded target");
            helper.assertTrue(target.addEffect(new MobEffectInstance(MobEffects.POISON, 100), own),
                    "The test's own mob could not poison its target");
            helper.succeed();
        } finally {
            unsummon(user);
            unsummon(stray);
            stray.discard();
            own.discard();
            target.discard();
        }
    }

    @BeforeBatch(batch = "twohTestIsolationSweep")
    public static void leaveAStrayFromAnEarlierTest(ServerLevel level) {
        var spawn = level.getSharedSpawnPos();
        level.setChunkForced(spawn.getX() >> 4, spawn.getZ() >> 4, true);
        leftover = new Zombie(EntityType.ZOMBIE, level);
        leftover.getPersistentData().putBoolean("rotp_mwp:processed", true);
        leftover.setPos(Vec3.atBottomCenterOf(spawn.above(80)));
        leftover.setNoGravity(true);
        level.addFreshEntity(leftover);
    }

    @GameTest(template = "empty", batch = "twohTestIsolationSweep", setupTicks = 60)
    public static void isolationClearsAStrayLeftBesideTheTest(GameTestHelper helper) {
        var stray = leftover;
        leftover = null;
        var spawn = helper.getLevel().getSharedSpawnPos();
        helper.getLevel().setChunkForced(spawn.getX() >> 4, spawn.getZ() >> 4, false);
        helper.assertTrue(stray != null && stray.isAlive(), "The stray from before the batch is missing");
        var user = new TwohMockPlayer(helper);
        var own = zombie(helper, user.position().add(-2, 0, 0));
        TwohTestIsolation.of(helper).allow(own);
        stray.moveTo(user.position().add(0, 0, 2));
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(stray.isRemoved(), "The stray beside the test was not cleared");
            helper.assertTrue(!own.isRemoved(), "The test's own mob was cleared");
            own.discard();
            helper.succeed();
        });
    }

    private static Zombie zombie(GameTestHelper helper, Vec3 position) {
        var zombie = new Zombie(EntityType.ZOMBIE, helper.getLevel());
        zombie.getPersistentData().putBoolean("rotp_mwp:processed", true);
        zombie.setPos(position);
        helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "Could not add a zombie");
        return zombie;
    }

    private static DamageSource standHit(ServerLevel level, StandEntity stand) {
        return new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_ATTACK), stand);
    }

    private static void unsummon(LivingEntity entity) {
        var power = StandPower.get(entity);
        if (power != null && power.isSummoned()) {
            power.getPowerType().forceUnsummon(entity, power);
        }
    }
}
