package rotp.addons.twoh.overwrite;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMaterialAreaRuntimeGameTests;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.powersystem.PowerClass;

/** End-to-end tests of the overwrite ledger with the core personal tick and interaction hooks. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndividualTimeClockGameTests {
    private IndividualTimeClockGameTests() {}

    @GameTest(template = "empty", batch = "twohIndividualTimeClock")
    public static void individualTimeFrozenMobCannotTradeButDiesNormally(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var villager = helper.spawn(EntityType.VILLAGER, new BlockPos(2, 2, 1));
        TwohTestIsolation.of(helper).guard(villager);
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
        villager.getOffers();
        author.setPos(villager.position().add(-1, 0, 0));
        write(helper, author, villager, 0);
        var start = villager.position();
        int ticks = villager.tickCount;
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(villager.tickCount == ticks && villager.position().equals(start),
                    "The stopped villager advanced its clock");
            var menu = author.containerMenu;
            author.connection.handleInteract(ServerboundInteractPacket.createInteractionPacket(villager, false, InteractionHand.MAIN_HAND));
            helper.assertTrue(author.containerMenu == menu && villager.getTradingPlayer() == null,
                    "The stopped villager opened a trade");
            helper.assertTrue(villager.hurt(helper.getLevel().damageSources().playerAttack(author), 100)
                    && villager.isDeadOrDying(), "Native damage did not kill the stopped villager");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeClock")
    public static void individualTimeFrozenItemAndProjectileStayInPlace(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var level = helper.getLevel();
        Vec3 start = helper.absoluteVec(new Vec3(1.5, 7.5, 1.5));
        var item = new ItemEntity(level, start.x, start.y, start.z, new ItemStack(Items.STICK));
        level.addFreshEntity(item);
        var arrow = new Arrow(EntityType.ARROW, level);
        arrow.setPos(start.add(1, 0, 0));
        arrow.setDeltaMovement(1, 0, 0);
        level.addFreshEntity(arrow);
        author.setPos(start);
        Vec3 arrowStart = arrow.position();
        write(helper, author, item, 0);
        write(helper, author, arrow, 0);
        helper.runAfterDelay(6, () -> {
            item.playerTouch(author);
            helper.assertTrue(item.isAlive() && item.position().equals(start)
                    && !author.getInventory().contains(new ItemStack(Items.STICK)), "A stopped item was moved or picked up");
            helper.assertTrue(arrow.isAlive() && arrow.position().equals(arrowStart), "A stopped arrow left its point");
            item.discard();
            arrow.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeClock")
    public static void individualTimeCountsFasterAndSlowerTicks(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var slow = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 4, 1));
        var fast = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 4, 1));
        write(helper, author, slow, 0.5);
        write(helper, author, fast, 2);
        int beforeSlow = slow.tickCount;
        int beforeFast = fast.tickCount;
        helper.runAfterDelay(8, () -> {
            helper.assertValueEqual(slow.tickCount - beforeSlow, 4, "Ticks at half speed");
            helper.assertValueEqual(fast.tickCount - beforeFast, 16, "Ticks at double speed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeClock")
    public static void individualTimeMultipliesTheRegionalClock(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var target = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 4, 1));
        target.setNoGravity(true);
        write(helper, author, target, 4);
        var level = helper.getLevel();
        var scope = TimeFlowFields.Scope.area(level.dimension(), new ChunkPos(target.blockPosition()), 0);
        var field = TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(
                TheWorldOverHeavenAddon.id("test_individual_clock"), scope, 0.5F, entity -> entity == target));
        int before = target.tickCount;
        helper.runAfterDelay(8, () -> {
            TimeFlowFields.remove(level.getServer(), field);
            helper.assertValueEqual(target.tickCount - before, 16, "Half-speed area and quadruple individual rate");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeClock")
    public static void individualTimeRestoreAppliesDeferredKnockback(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var target = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 8, 1));
        target.setNoGravity(true);
        write(helper, author, target, 0);
        Vec3 start = target.position();
        target.knockback(1, 1, 0);
        helper.runAfterDelay(4, () -> {
            helper.assertValueEqual(target.position(), start, "Knockback displaced a stopped mob");
            helper.assertTrue(OverwriteStates.restore(target, IndividualTimeOverwrite.state(target).id()),
                    "Could not restore the individual clock");
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(target.getX() < start.x - 0.1, "Restore did not apply deferred knockback");
                helper.succeed();
            });
        });
    }

    /** These tests stop and quadruple clocks, which D4C's Saint's Corpse leaves to a TWOH user holding the whole corpse. */
    private static TwohMockPlayer author(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        if (TwohCorpseLimits.restrictionsEnabled()) {
            PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
            TwohMaterialAreaRuntimeGameTests.giveFullCorpse(author);
        }
        return author;
    }

    private static boolean usesCoreClock(GameTestHelper helper) {
        if (IndividualTimeOverwrite.available()) return true;
        helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requirePersonalClock"),
                "The core personal clock is required for this test");
        helper.succeed();
        return false;
    }

    private static void write(GameTestHelper helper, TwohMockPlayer author, Entity target, double rate) {
        helper.assertTrue(IndividualTimeOverwrite.write(author, target, rate, 140, null),
                "Could not write the test clock");
    }
}
