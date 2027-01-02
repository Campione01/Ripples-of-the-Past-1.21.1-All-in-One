package rotp.addons.wired;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(WiredAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WiredMobGameTests {
    private static final BlockPos START = new BlockPos(9, 4, 4);
    private static final String BATCH = "wired_mobs";

    private WiredMobGameTests() {}

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = BATCH)
    public static void hostileMobHooksItsNativeTarget(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Mob user = spawn(helper, EntityType.HUSK, START);
            Mob target = spawn(helper, EntityType.PILLAGER, START.south(9));
            WiredStand wired = WiredAddon.WIRED.get();
            // the test world is kept, and a creature of an earlier run may have appeared with Wired
            AppearedStands.takeOff(user.getServer(), wired.getId());
            helper.assertTrue(MobStandRollAdjusters.allowed(user.getServer(), wired, MobStandSource.SPAWN)
                    && MobPowerUtil.randomStandPool(user, MobStandSource.SPAWN).contains(wired),
                    "Wired is missing from the husk's spawn pool");
            StandPower power = grant(helper, user);
            user.setTarget(target);
            helper.assertTrue(MobStandAI.target(user) == target, "The husk lost its native target");
            WiredHook hook = think(helper, user, power);
            helper.assertTrue(!hook.remote() && !hook.slapping() && hook.distanceToSqr(user.getEyePosition()) < 0.1,
                    "An unobstructed enemy should draw a hook from the mouth");
            helper.runAfterDelay(7, () -> {
                assertAttack(helper, hook, target);
                recall(helper, user, power, hook);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = BATCH)
    public static void bondedMobDefendsOwnerAcrossFriendlyBodies(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Mob owner = spawn(helper, EntityType.COW, START.south(6));
            Wolf guard = companion(helper, owner, START);
            Wolf friend = companion(helper, owner, START.south(3));
            Mob threat = spawn(helper, EntityType.HUSK, START.south(9));
            StandPower power = grant(helper, guard);
            MobStandTactics.think(guard, owner, power, true);
            MobStandTactics.think(guard, friend, power, true);
            helper.assertTrue(!WiredData.of(guard).deployed(0) && !WiredData.of(guard).deployed(1),
                    "A suggested friendly target must not start an attack");
            threat.setTarget(owner);
            helper.assertTrue(MobStandAI.target(guard) == null && CreatureBonds.relation(guard, owner) == Relation.OWNER
                    && CreatureBonds.relation(guard, friend) == Relation.FRIEND
                    && CreatureBonds.relation(guard, threat) == Relation.HOSTILE,
                    "The guard must find the owner's attacker without a native target");
            WiredHook hook = think(helper, guard, power);
            Vec3 aim = threat.position().add(0, threat.getBbHeight() * 0.55, 0);
            helper.assertTrue(!hook.remote() && owner.getBoundingBox().clip(hook.position(), aim).isPresent()
                    && friend.getBoundingBox().clip(hook.position(), aim).isPresent(),
                    "The line of fire must cross both protected bodies");
            helper.runAfterDelay(7, () -> {
                assertAttack(helper, hook, threat);
                helper.assertTrue(owner.getHealth() == owner.getMaxHealth() && friend.getHealth() == friend.getMaxHealth()
                        && owner.getDeltaMovement().lengthSqr() == 0 && friend.getDeltaMovement().lengthSqr() == 0,
                        "The guard hurt or pulled its owner or the other companion");
                recall(helper, guard, power, hook);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = BATCH)
    public static void carriedPlatterCastsFromLooseBaitBehindWall(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Mob user = spawn(helper, EntityType.HUSK, START);
            Mob target = spawn(helper, EntityType.PILLAGER, START.south(12));
            StandPower power = grant(helper, user);
            WiredData data = WiredData.of(user);
            assertKit(helper, data);
            for (int y = 0; y < 3; y++) helper.setBlock(START.south(4).above(y), Blocks.STONE);
            ItemEntity feather = helper.spawnItem(Items.FEATHER, Vec3.atCenterOf(START.south(8)));
            feather.setNoGravity(true);
            user.setTarget(target);
            helper.assertFalse(user.hasLineOfSight(target), "The wall must block the mouth shot");
            WiredHook hook = think(helper, user, power);
            helper.assertTrue(hook.remote() && data.usingCarriedPlatter() && data.session().isBait(feather)
                    && data.surface() != null && user.distanceToSqr(data.surface()) < 4
                    && !helper.getLevel().getBlockState(BlockPos.containing(data.surface())).is(WiredAddon.PLATTER.get())
                    && data.exit() != null && feather.distanceToSqr(data.exit()) < 0.25
                    && hook.distanceToSqr(feather) < 0.25, "Wired did not cast from the dropped feather via its carried platter");
            helper.runAfterDelay(4, () -> {
                assertAttack(helper, hook, target);
                recall(helper, user, power, hook);
                assertKit(helper, data);
                helper.assertTrue(!data.session().isBait(feather) && feather.isAlive() && feather.getItem().is(Items.FEATHER)
                        && feather.getItem().getCount() == 1, "Recall consumed the remote feather or retained its link");
                helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, user.getBoundingBox().inflate(2),
                        drop -> drop.getItem().is(Items.FEATHER) || drop.getItem().is(WiredAddon.PLATTER_ITEM.get())).isEmpty(),
                        "Recall duplicated part of the carried kit as a drop");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = BATCH)
    public static void bondedMobReelsInFallingAllyWithoutDamage(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            BlockPos ledge = START.above(5);
            helper.setBlock(ledge.below(), Blocks.STONE);
            Mob owner = spawn(helper, EntityType.COW, ledge.west(3));
            Wolf guard = companion(helper, owner, ledge);
            guard.setOnGround(true);
            Wolf falling = companion(helper, owner, ledge.south(4).below(3));
            StandPower power = grant(helper, guard);
            // Keep vanilla travel and gravity on the falling body, with every autonomous goal removed.
            falling.removeFreeWill();
            falling.targetSelector.removeAllGoals(goal -> true);
            falling.setNoAi(false);
            falling.setNoGravity(false);
            falling.setOnGround(false);
            falling.setDeltaMovement(0, -0.25, 0);
            falling.fallDistance = 5;
            helper.assertTrue(MobStandAI.target(guard) == null && CreatureBonds.relation(guard, falling) == Relation.FRIEND,
                    "Rescue needs a falling companion and no enemy");
            WiredHook hook = think(helper, guard, power);
            // MWP requests an idle recall on the same tick as a support action with no combat target.
            WiredAddon.WIRED.get().unsummon(guard, power);
            helper.assertTrue(power.isSummoned() && hook.isAlive(), "Idle recall interrupted the rescue");
            helper.runAfterDelay(6, () -> {
                Vec3 toward = guard.position().subtract(falling.position());
                helper.assertTrue(!hook.remote() && hook.hasHookedEntity() && hook.reeling()
                        && falling.getDeltaMovement().y > 0 && falling.getDeltaMovement().dot(toward) > 0
                        && falling.fallDistance < 1, "The winch did not arrest the fall and pull the ally back up");
                helper.assertTrue(falling.getHealth() == falling.getMaxHealth(), "The rescue barb wounded its ally");
                recall(helper, guard, power, hook);
                helper.succeed();
            });
        });
    }

    private static <T extends Mob> T spawn(GameTestHelper helper, EntityType<T> type, BlockPos pos) {
        T mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Could not create the test mob");
        mob.setPos(Vec3.atBottomCenterOf(helper.absolutePos(pos)));
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPersistenceRequired();
        mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Could not add the test mob");
        return mob;
    }

    private static Wolf companion(GameTestHelper helper, Mob owner, BlockPos pos) {
        Wolf wolf = spawn(helper, EntityType.WOLF, pos);
        wolf.setOwnerUUID(owner.getUUID());
        wolf.setTame(true, false);
        wolf.setHealth(wolf.getMaxHealth());
        CreatureBonds.invalidate(wolf);
        return wolf;
    }

    private static StandPower grant(GameTestHelper helper, Mob user) {
        helper.assertTrue(MobPowerUtil.grantStand(user, WiredAddon.WIRED.get(), false), "Could not grant Wired");
        StandPower power = StandPower.get(user);
        helper.assertTrue(MobStandTactics.has(power), "No mob tactic registered for Wired");
        power.setStamina(power.getMaxStamina());
        return power;
    }

    private static WiredHook think(GameTestHelper helper, Mob user, StandPower power) {
        var target = MobStandAI.target(user);
        helper.assertTrue(MobStandTactics.think(user, target, power, target != null), "Wired declined the tactic");
        WiredHook hook = WiredData.of(user).hook(0);
        helper.assertTrue(power.isSummoned() && hook != null && hook.user() == user && hook.isAddedToLevel(),
                "The registered tactic failed to summon Wired and launch its first hook");
        return hook;
    }

    private static void assertAttack(GameTestHelper helper, WiredHook hook, Mob target) {
        helper.assertTrue(hook.isAlive() && hook.hasHookedEntity() && hook.reeling()
                && target.getHealth() < target.getMaxHealth()
                && target.getDeltaMovement().dot(hook.getOriginPoint(1).subtract(target.position())) > 0,
                "The hook did not latch, damage and haul the intended enemy");
    }

    private static void assertKit(GameTestHelper helper, WiredData data) {
        ItemStack platter = data.carriedPlatter();
        helper.assertTrue(platter.is(WiredAddon.PLATTER_ITEM.get()) && platter.getCount() == 1
                && data.feather().is(Items.FEATHER) && data.feather().getCount() == 1,
                "The mob must carry one Wired water platter and one feather sample");
    }

    private static void recall(GameTestHelper helper, Mob user, StandPower power, WiredHook hook) {
        WiredAddon.WIRED.get().forceUnsummon(user, power);
        WiredData data = WiredData.of(user);
        helper.assertTrue(!data.active() && !data.usingCarriedPlatter() && hook.isRemoved() && !data.deployed(0) && !data.deployed(1)
                && data.surface() == null && data.exit() == null, "Recall retained a mob cable or portal");
    }
}
