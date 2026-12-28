package rotp.addons.neo_stand.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.neo_stand.NeoStandAddon;
import rotp.addons.neo_stand.ability.FingerSweepAbility;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(NeoStandAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NeoStandFingerSweepGameTests {
    private NeoStandFingerSweepGameTests() {}

    @GameTest(template = "empty", templateNamespace = NeoStandAddon.MOD_ID,
            batch = "neoStandFingerSweep", timeoutTicks = 40)
    public static void sweepRetriesRefusedMobButNotAnotherPart(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(base);
        Vec3 origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + 5, chunk.getMiddleBlockZ() + 0.5);
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "NeoSweep"));
        StandPower power = PowerClass.STAND.attachGet(user);
        RefusingCow cow = new RefusingCow(level);
        RefusingDragon dragon = new RefusingDragon(level);
        try {
            user.moveTo(origin.x, origin.y, origin.z, 0, 0);
            helper.assertTrue(level.addFreshEntity(user), "Could not add the sweep user");
            power.setStand(ModStands.STAR_PLATINUM.get());
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(ModStands.STAR_PLATINUM.get().summon(user, power), "Could not summon Star Platinum");
            StandEntity stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            stand.moveTo(origin.x, origin.y, origin.z, 0, 0);
            StandEntity.updateStandStatAttributes(stand, user);
            stand.updateStrengthMultipliers();
            FingerSweepAbility sweep = (FingerSweepAbility) power.getAbility(NeoStandAddon.FINGER_SWEEP);
            EntityActionInstance action = sweep.initActionOnAbilityUse(level, user, stand, null);
            LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);

            // Facing +Z, segments 4 and 5 straddle straight ahead. The cow crosses between them.
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            cow.setHealth(200);
            cow.setPos(origin.add(0.5, 0, 3));
            dragon.setPos(origin.add(0, 0, -5));
            helper.assertTrue(level.addFreshEntity(cow) && level.addFreshEntity(dragon), "Could not add sweep targets");
            for (EnderDragonPart part : dragon.getSubEntities()) {
                part.setPos(dragon.position());
            }
            dragon.head.setPos(origin.add(1, 0, 5));
            dragon.getSubEntities()[3].setPos(origin.add(-1, 0, 5));

            float before = cow.getHealth();
            action.setPhase(ActionPhase.PERFORM, 4);
            action.actionTick();
            helper.assertTrue(cow.attempts == 1 && cow.getHealth() == before,
                    "The cow must refuse the first segment without damage");
            helper.assertTrue(dragon.attempts == 1 && dragon.last == dragon.head,
                    "The dragon must refuse the first segment at its head");

            cow.setPos(origin.add(-0.5, 0, 3));
            action.setPhase(ActionPhase.PERFORM, 5);
            action.actionTick();
            helper.assertTrue(dragon.attempts == 1, "A refused head hit allowed a second hit on the tail");
            helper.assertTrue(cow.attempts == 2 && cow.getHealth() < before,
                    "A refused ordinary mob was not damaged by the next sweep segment");

            // Expire Stand invulnerability so it cannot conceal a duplicate attempt after success.
            cow.tickCount += 11;
            cow.setPos(origin.add(-1.5, 0, 3));
            action.setPhase(ActionPhase.PERFORM, 6);
            action.actionTick();
            helper.assertTrue(cow.attempts == 2, "The sweep retried an ordinary mob after a successful hit");
        }
        finally {
            dragon.discard();
            cow.discard();
            if (power.isSummoned()) {
                ModStands.STAR_PLATINUM.get().forceUnsummon(user, power);
            }
            user.discard();
        }
        helper.succeed();
    }

    // The finger is 10 blocks long at size 1; the user's body size scales it.
    @GameTest(template = "empty", templateNamespace = NeoStandAddon.MOD_ID,
            batch = "neoStandFingerSweepSize", timeoutTicks = 40)
    public static void sweepReachesByTheUsersBodySize(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(base);
        Vec3 origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + 5, chunk.getMiddleBlockZ() + 0.5);
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "NeoSweepSize"));
        StandPower power = PowerClass.STAND.attachGet(user);
        try {
            user.moveTo(origin.x, origin.y, origin.z, 0, 0);
            helper.assertTrue(level.addFreshEntity(user), "Could not add the sweep user");
            power.setStand(ModStands.STAR_PLATINUM.get());
            helper.assertTrue(ModStands.STAR_PLATINUM.get().summon(user, power), "Could not summon Star Platinum");
            StandEntity stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            stand.moveTo(origin.x, origin.y, origin.z, 0, 0);
            for (double size : new double[] {0.5, 1.0, 2.0}) {
                user.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = sweeps(helper, user, power, 8.0);
                boolean far = sweeps(helper, user, power, 13.0);
                helper.assertTrue(near == (size >= 1.0) && far == (size > 1.0), "At size " + size
                        + " the finger hit a cow 8 blocks away: " + near + ", 13 blocks away: " + far);
            }
        }
        finally {
            if (power.isSummoned()) {
                ModStands.STAR_PLATINUM.get().forceUnsummon(user, power);
            }
            user.discard();
        }
        helper.succeed();
    }

    // Overhead, where the test's own chunk is: the fan only asks for the direction on the ground.
    private static boolean sweeps(GameTestHelper helper, FakePlayer user, StandPower power, double up) {
        ServerLevel level = helper.getLevel();
        StandEntity stand = power.getSummonedStandEntity();
        Cow cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(stand.getBoundingBox().getCenter().add(0.16, up - cow.getBbHeight() / 2, 1));
        helper.assertTrue(level.addFreshEntity(cow), "Could not add the sweep target");
        FingerSweepAbility sweep = (FingerSweepAbility) power.getAbility(NeoStandAddon.FINGER_SWEEP);
        EntityActionInstance action = sweep.initActionOnAbilityUse(level, user, stand, null);
        LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
        action.setPhase(ActionPhase.PERFORM, 4);
        action.actionTick();
        boolean hit = cow.getHealth() < cow.getMaxHealth();
        cow.discard();
        return hit;
    }

    private static final class RefusingCow extends Cow {
        int attempts;

        RefusingCow(ServerLevel level) {
            super(EntityType.COW, level);
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            return ++attempts > 1 && super.hurt(source, amount);
        }
    }

    private static final class RefusingDragon extends EnderDragon {
        int attempts;
        EnderDragonPart last;

        RefusingDragon(ServerLevel level) {
            super(EntityType.ENDER_DRAGON, level);
        }

        @Override
        public boolean hurt(EnderDragonPart part, DamageSource source, float amount) {
            attempts++;
            last = part;
            return false;
        }
    }
}
