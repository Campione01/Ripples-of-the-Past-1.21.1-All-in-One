package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.DOMAIN_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.SHOCK_MOVE;
import static rotp.addons.oasis.OasisAddon.SOFTEN_GROUND;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.addons.oasis.ground.SoftBlocks;
import rotp.addons.oasis.ground.SunkItem;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.ability.controls.InputMethod;

/**
 * What lies on soft ground goes under, out of everybody's reach, and is on it again once it is hard. Each scene has a batch of
 * its own: two of one batch would stand in the same chunk.
 */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class ItemsInGroundGameTests {
    /** Farther than its wearer reaches, inside the round he softens. */
    private static final double ASIDE = 2.5;

    private ItemsInGroundGameTests() {}

    @GameTest(template = "empty", batch = "oasis_items", timeoutTicks = 200)
    public static void anItemGoesUnderAndComesBackUp(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor other = s.player(-ASIDE, 0);
        ItemEntity[] lying = new ItemEntity[2];
        s.at(0, () -> {
            s.user.summon();
            lying[0] = drop(s, 0);
        });
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(30, () -> {
            s.check(lying[0].getBoundingBox().maxY < s.feet.getY(),
                    () -> "It lies at " + lying[0].getY() + ", the ground at " + s.feet.getY());
            lying[1] = drop(s, 0.3);
        });
        s.at(50, () -> {
            checkUnder(s, lying[1], s.feet.getY());
            other.put(ASIDE, 0);
        });
        s.at(75, () -> {
            s.check(!lying[0].isRemoved() && lying[0].getItem().getCount() == 3 && !lying[1].isRemoved(),
                    "Under the ground it was picked up, or became one with the other");
            other.put(-ASIDE, 0);
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(90, () -> {
            for (ItemEntity item : lying) {
                s.check(Math.abs(item.getY() - s.feet.getY()) < 0.01,
                        () -> "On hard ground it lies at " + item.getY() + ", the ground at " + s.feet.getY());
            }
            other.put(ASIDE, 0);
        });
        s.at(100, () -> {
            s.check(other.player.getInventory().countItem(Items.DIAMOND) == 6 && lying[0].isRemoved() && lying[1].isRemoved(),
                    () -> "He has " + other.player.getInventory().countItem(Items.DIAMOND) + " of 6");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_items_shock", timeoutTicks = 200)
    public static void theShocksGroundTakesItToo(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        ItemEntity[] lying = new ItemEntity[1];
        int struck = 3 + OasisSpec.CHARGE_TICKS;
        s.at(0, () -> {
            s.user.summon();
            lying[0] = drop(s, 0);
        });
        s.at(2, () -> s.user.press(SHOCK_MOVE, InputMethod.HOLD));
        s.at(struck + 25, () -> {
            s.user.letGo();
            checkUnder(s, lying[0], s.feet.getY());
        });
        s.at(struck + OasisSpec.SHOCK_SOFT_TICKS + 15, () -> {
            checkOn(s, lying[0], s.feet.getY());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_items_domain", timeoutTicks = 260)
    public static void theDomainTakesItWhereTheRoundDoesNotReach(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        double far = 15;
        ItemEntity[] lying = new ItemEntity[1];
        int open = 3 + OasisSpec.DOMAIN_CHARGE_TICKS;
        s.at(0, () -> {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 1; dy <= 3; dy++) {
                    s.place(s.feet.offset((int) far + dx, -dy, 0), Blocks.DIRT);
                }
            }
            s.user.summon();
            lying[0] = drop(s, Vec3.atBottomCenterOf(s.feet).add(far, 0, 0));
        });
        s.at(2, () -> s.user.press(DOMAIN_MOVE, InputMethod.HOLD));
        s.at(open + 35, () -> {
            s.user.letGo();
            checkUnder(s, lying[0], s.feet.getY());
            s.user.press(DOMAIN_MOVE, InputMethod.HOLD);
        });
        s.at(open + 55, () -> {
            checkOn(s, lying[0], s.feet.getY());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_items_laid", timeoutTicks = 200)
    public static void aLaidBlockTakesItUntilItIsUndone(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        BlockPos block = s.feet.offset(3, 0, 0);
        ItemEntity[] lying = new ItemEntity[2];
        s.at(0, () -> {
            s.place(block, Blocks.STONE);
            lying[0] = drop(s, Vec3.atBottomCenterOf(block.above()));
            lying[1] = drop(s, Vec3.atBottomCenterOf(block.offset(0, 0, 2)));
            SoftBlocks.lay(s.level, block, s.user.player.getUUID());
        });
        s.at(20, () -> {
            checkOn(s, lying[0], block.getY() + 1);
            s.user.summon();
        });
        s.at(60, () -> {
            checkUnder(s, lying[0], block.getY() + 1);
            checkOn(s, lying[1], block.getY());
            s.check(SoftBlocks.undoAll(s.level, s.user.player.getUUID()), "There was nothing to undo");
            s.check(!SoftBlocks.isLaid(s.level, block) && !SoftBlocks.hasAny(s.level, s.user.player.getUUID()), "The block is still laid");
        });
        s.at(75, () -> {
            checkOn(s, lying[0], block.getY() + 1);
            s.check(!SoftBlocks.undoAll(s.level, s.user.player.getUUID()), "It was undone twice");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_items_floor", timeoutTicks = 200)
    public static void throughAThinFloorNothingFalls(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        s.slabFloor();
        ItemEntity[] lying = new ItemEntity[1];
        s.at(0, () -> {
            s.user.put(0, OasisScene.SLAB_FLOOR, 0);
            s.user.summon();
            lying[0] = drop(s, Vec3.atBottomCenterOf(s.feet).add(ASIDE, OasisScene.SLAB_FLOOR, 0));
        });
        s.at(3, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(50, () -> {
            double top = s.feet.getY() + OasisScene.SLAB_FLOOR;
            s.check(lying[0].getBoundingBox().maxY < top && lying[0].getY() > top - 0.5,
                    () -> "In the floor it lies at " + lying[0].getY() + ", the floor's top at " + top);
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(65, () -> {
            checkOn(s, lying[0], s.feet.getY() + OasisScene.SLAB_FLOOR);
            helper.succeed();
        });
    }

    // To be run with Lithium in the server's mods as well: its hoppers ask again only for what has moved since.
    @GameTest(template = "empty", batch = "oasis_items_hopper", timeoutTicks = 200)
    public static void aHopperTakesItOnlyOnceItIsOutOfTheGround(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        BlockPos hopper = s.feet.offset(3, 0, 0);
        ItemEntity[] lying = new ItemEntity[1];
        s.at(0, () -> {
            s.place(hopper.above(), Blocks.STONE_SLAB);
            s.user.summon();
            lying[0] = drop(s, Vec3.atBottomCenterOf(hopper.above()).add(0, 0.5, 0));
        });
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(40, () -> {
            checkUnder(s, lying[0], hopper.getY() + 1.5);
            s.place(hopper, Blocks.HOPPER);
        });
        s.at(70, () -> {
            checkUnder(s, lying[0], hopper.getY() + 1.5);
            s.check(((Container) s.level.getBlockEntity(hopper)).isEmpty(), "The hopper takes it out of the ground");
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(110, () -> {
            s.check(lying[0].isRemoved() && ((Container) s.level.getBlockEntity(hopper)).countItem(Items.DIAMOND) == 3,
                    () -> "On hard ground it stays above the hopper, at " + lying[0].getY());
            helper.succeed();
        });
    }

    // What an unloaded chunk and a server that was killed leave: the thing as it was saved, and ground that is hard.
    @GameTest(template = "empty", batch = "oasis_items_loaded", timeoutTicks = 200)
    public static void whatIsLoadedInHardGroundComesUp(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        ItemEntity[] lying = new ItemEntity[1];
        s.at(0, () -> {
            s.user.summon();
            lying[0] = drop(s, 0);
        });
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(40, () -> {
            checkUnder(s, lying[0], s.feet.getY());
            CompoundTag saved = new CompoundTag();
            s.check(lying[0].save(saved), "It cannot be saved");
            lying[0].setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
            lying[0] = (ItemEntity) EntityType.create(saved, s.level).orElseThrow();
            s.remember(lying[0]);
        });
        s.at(45, () -> s.check(s.level.addFreshEntity(lying[0]), "It cannot be loaded"));
        s.at(60, () -> {
            checkOn(s, lying[0], s.feet.getY());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_items_rewind", timeoutTicks = 200)
    public static void aRewindOfTheWholeWorldNeitherDoublesNorLosesIt(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        UUID[] id = new UUID[1];
        WholeWorldSession[] session = new WholeWorldSession[1];
        boolean[] done = new boolean[1];
        s.at(0, () -> {
            s.user.summon();
            id[0] = drop(s, 0).getUUID();
        });
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(40, () -> {
            checkUnder(s, (ItemEntity) s.level.getEntity(id[0]), s.feet.getY());
            var mark = WorldHistory.openWholeWorld(s.level.getServer(), WholeWorldRequest.of(OasisAddon.id("test"), null));
            s.check(mark.opened(), () -> "No mark: " + mark.refusal());
            session[0] = mark.session();
        });
        s.at(42, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(60, () -> {
            checkOn(s, (ItemEntity) s.level.getEntity(id[0]), s.feet.getY());
            s.level.getEntity(id[0]).discard();
            s.check(WorldHistory.runAtSafePoint(s.level.getServer(), () -> {
                var rewind = session[0].prepareRewind(RewindRequest.EVERYTHING);
                done[0] = rewind.ready() && rewind.run();
            }), "The rewind was not taken");
        });
        s.at(65, () -> {
            session[0].close();
            s.check(done[0], "The world was not rewound");
            if (s.user.stand().isGroundSoft()) {
                s.user.stand().harden();
            }
        });
        s.at(80, () -> {
            var there = s.level.getEntitiesOfClass(ItemEntity.class, new AABB(s.feet).inflate(8), item -> item.getItem().is(Items.DIAMOND));
            there.forEach(s::remember);
            s.check(there.size() == 1 && there.getFirst().getUUID().equals(id[0]) && there.getFirst().getItem().getCount() == 3,
                    () -> "After the rewind there are " + there);
            checkOn(s, there.getFirst(), s.feet.getY());
            helper.succeed();
        });
    }

    private static void checkUnder(OasisScene s, ItemEntity item, double ground) {
        s.check(!item.isRemoved() && SunkItem.find(item) != null && item.getBoundingBox().maxY < ground,
                () -> "It lies at " + item.getY() + ", the ground at " + ground);
    }

    private static void checkOn(OasisScene s, ItemEntity item, double ground) {
        s.check(!item.isRemoved() && SunkItem.find(item) == null && Math.abs(item.getY() - ground) < 0.01,
                () -> "On hard ground it lies at " + item.getY() + ", the ground at " + ground + ", " + SunkItem.find(item));
    }

    private static ItemEntity drop(OasisScene s, double z) {
        return drop(s, Vec3.atBottomCenterOf(s.feet).add(ASIDE, 0, z));
    }

    private static ItemEntity drop(OasisScene s, Vec3 at) {
        ItemEntity item = new ItemEntity(s.level, at.x, at.y, at.z, new ItemStack(Items.DIAMOND, 3), 0, 0, 0);
        s.remember(item);
        s.check(s.level.addFreshEntity(item), "Could not drop it");
        return item;
    }
}
