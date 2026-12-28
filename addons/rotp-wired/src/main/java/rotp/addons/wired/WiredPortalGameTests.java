package rotp.addons.wired;

import java.io.IOException;
import java.nio.file.Files;

import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(WiredAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WiredPortalGameTests {
    private static final BlockPos POT = new BlockPos(7, 3, 8);

    private WiredPortalGameTests() {}

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_portal")
    public static void onlyPlacedPlatterLinksAndDropsOnce(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Fixture f = new Fixture(helper);
            helper.setBlock(POT.below(), Blocks.STONE);
            Item sample = Items.CYAN_GLAZED_TERRACOTTA;
            ItemEntity target = f.item(f.base.add(6, 1, 0), sample, 1);
            helper.setBlock(POT, Blocks.WATER_CAULDRON);
            ItemEntity rejected = f.item(f.base.add(0, 0.5, 0), sample, 1);
            rejected.setThrower(f.user);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(rejected));
            helper.assertTrue(rejected.isAlive() && f.data.surface() == null,
                    "Vanilla water cauldrons must not open a Wired link");
            rejected.discard();

            f.place();
            Vec3 center = f.base.add(0, 3.0 / 16, 0);
            ItemEntity wrong = f.item(center, Items.BLUE_ICE, 1);
            wrong.setThrower(f.user);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(wrong));
            helper.assertTrue(wrong.isAlive() && f.data.exit() == null, "Unmatched bait opened a link");
            wrong.discard();
            ItemEntity offer = f.item(center, sample, 1);
            LivingEntity other = helper.spawnWithNoFreeWill(EntityType.PIG, 4, 3, 4);
            offer.setThrower(other);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(offer));
            helper.assertTrue(offer.isAlive() && f.data.exit() == null, "Someone else's drop armed the platter");
            offer.setThrower(f.user);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(offer));
            helper.assertTrue(offer.isRemoved() && f.link.isBait(target), "The owner's bait did not link the platter");
            helper.getLevel().destroyBlock(helper.absolutePos(POT), true);
            helper.assertTrue(f.data.surface() == null && f.data.exit() == null && f.refunds(sample) == 1
                    && f.refunds(WiredAddon.PLATTER_ITEM.get()) == 1, "Mining must return one dish and one sample");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_portal")
    public static void platterTracksCyclesAndRefundsOnce(GameTestHelper helper) throws IOException {
        var model = ModList.get().getModFileById(WiredAddon.MOD_ID).getFile()
                .findResource("assets", WiredAddon.MOD_ID, "models", "block", "water_platter.json");
        var elements = JsonParser.parseString(Files.readString(model)).getAsJsonObject().getAsJsonArray("elements");
        double water = Double.NaN;
        double rim = 0;
        for (var element : elements) {
            var part = element.getAsJsonObject();
            double top = part.getAsJsonArray("to").get(1).getAsDouble() / 16;
            var up = part.getAsJsonObject("faces").getAsJsonObject("up");
            if (up != null && "#water".equals(up.get("texture").getAsString())) water = top;
            else rim = Math.max(rim, top);
        }
        helper.assertTrue(water == WiredPlatterBlock.WATER_HEIGHT, "Portal height differs from the model water face");
        double projection = water + WiredPlatterBlock.PROJECTION_LIFT;
        helper.assertTrue(water < projection && projection < rim, "Projection must sit above the water and below the rim");
        double modelRim = rim;
        helper.runAfterDelay(2, () -> {
            Fixture f = new Fixture(helper);
            Item item = Items.LIME_GLAZED_TERRACOTTA;
            ItemEntity near = f.item(f.base.add(4, 1, 0), item, 1);
            ItemEntity far = f.item(f.base.add(8, 1, 0), item, 1);
            ItemEntity remainder = f.arm(item, 3);
            double outline = helper.getBlockState(POT).getShape(helper.getLevel(), helper.absolutePos(POT))
                    .max(Direction.Axis.Y);
            helper.assertTrue(outline == modelRim, "Platter outline differs from the model rim");
            helper.assertTrue(f.link.isBait(near) && remainder.getItem().getCount() == 2,
                    "The platter must reserve one bait and choose the nearest match");
            helper.assertTrue(f.link.next(f.user) && f.link.isBait(far), "Next did not select the second match");
            far.setPos(f.base.add(3, 1.5, 0));
            f.link.tick(f.user);
            helper.assertTrue(f.data.exit().equals(far.position().add(0, 0.2, 0))
                    && f.data.surface().equals(f.base.add(0, WiredPlatterBlock.WATER_HEIGHT, 0)),
                    "The portal lost its selected entity or changed the dish height");
            helper.assertTrue(remainder.position().distanceToSqr(f.data.exit()) < 1.0E-6
                    && remainder.getDeltaMovement().y < 0, "The rest of the stack never reached the bait");
            remainder.discard();
            helper.assertTrue(f.link.next(f.user) && f.link.isBait(near), "Cycle failed after distance order changed");
            near.discard();
            f.link.tick(f.user);
            helper.assertTrue(f.link.isBait(far), "A remaining valid match should keep the portal open");
            far.setItem(new ItemStack(Items.STICK));
            f.link.tick(f.user);
            helper.assertTrue(f.data.exit() == null && f.refunds(item) == 1,
                    "Changing the final item's type must immediately return the bait");
            f.link.clear(f.user);
            helper.assertTrue(f.data.surface() == null && f.data.exit() == null && f.refunds(item) == 1,
                    "Losing the last matching item must close the link and refund the bait only once");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_portal")
    public static void transferRespectsDirectionWallsAndOwner(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Fixture f = new Fixture(helper);
            Item item = Items.MAGENTA_GLAZED_TERRACOTTA;
            f.item(f.base.add(7, 1, 0), item, 1);
            f.arm(item, 1);
            Vec3 exit = f.data.exit();
            ItemEntity caught = f.item(f.data.surface(), Items.PAPER, 1);
            WiredPortal.arrived(caught);
            f.link.tick(f.user);
            helper.assertTrue(caught.position().equals(f.data.surface()), "A reeled item bounced back through the dish");
            Vec3 down = new Vec3(0, -5, 0);
            Snowball sent = f.shot(f.user, f.data.surface().add(0, 3, 0), down);
            helper.assertTrue(sent.position().equals(exit) && sent.getDeltaMovement().equals(down),
                    "Fast downward shot crossed the water without emerging intact at the bait");
            Vec3 from = exit.add(0, 0, -4);
            Vec3 across = new Vec3(0, 0, 8);
            LivingEntity enemy = helper.spawnWithNoFreeWill(EntityType.PIG, 16, 4, 3);
            helper.assertTrue(f.shot(f.user, from, across).position().equals(from), "Owner's shot was turned back");
            Vec3 away = exit.add(0, 0, 0.2);
            helper.assertTrue(f.shot(enemy, away, across).position().equals(away), "An outgoing shot was turned back");
            BlockPos wall = POT.offset(7, 1, -2);
            helper.setBlock(wall, Blocks.STONE);
            helper.assertTrue(f.shot(enemy, from, across).position().equals(from), "A blocked shot crossed the wall");
            helper.setBlock(wall, Blocks.AIR);
            Snowball back = f.shot(enemy, from, across);
            helper.assertTrue(back.position().distanceToSqr(f.data.surface()) < 0.2 && back.getOwner() == enemy
                    && back.getDeltaMovement().distanceToSqr(f.user.getEyePosition().subtract(back.position())
                            .normalize().scale(8)) < 1.0E-6,
                    "A crossing counter-shot did not emerge at the water, retain its shooter and aim at Wired");
            Snowball slow = f.shot(enemy, exit.add(1.4, 0, 0), new Vec3(-0.05, 0, 0));
            helper.assertTrue(Math.abs(slow.getDeltaMovement().length() - 0.8) < 1.0E-6,
                    "A slow incoming counter-shot did not receive the return speed floor");
            f.data.stop(f.user);
            helper.assertTrue(f.data.exit() == null && f.refunds(item) == 1
                    && helper.getBlockState(POT).is(WiredAddon.PLATTER.get()), "Recall must leave the platter behind");
            helper.succeed();
        });
    }

    // R775 review rotp-wired W06: a second owner's drop opened another link on a platter that already carried one.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_portal")
    public static void aPlatterHoldsOneOwnersLink(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Fixture f = new Fixture(helper);
            Item item = Items.PINK_GLAZED_TERRACOTTA;
            f.item(f.base.add(7, 1, 0), item, 1);
            f.arm(item, 1);
            LivingEntity rival = helper.spawnWithNoFreeWill(EntityType.PIG, 3, 3, 10);
            rival.setNoGravity(true);
            rival.setPos(f.base.add(-4, 0.5, 2));
            WiredData theirs = WiredData.of(rival);
            theirs.active(true);
            ItemEntity offer = f.item(f.base.add(0, 3.0 / 16, 0), item, 1);
            offer.setThrower(rival);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(offer));
            helper.assertTrue(theirs.exit() == null && offer.isAlive(), "A second owner opened a link on a platter in use");
            theirs.stop(rival);
            f.data.stop(f.user);
            helper.succeed();
        });
    }

    // R775 review rotp-wired N2: an item or a shot let out where a block covered the exit was moved into that block.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_portal")
    public static void aCoveredExitLetsNothingThrough(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Fixture f = new Fixture(helper);
            Item item = Items.PURPLE_GLAZED_TERRACOTTA;
            f.item(f.base.add(7, 1, 0), item, 1);
            f.arm(item, 1);
            helper.getLevel().setBlockAndUpdate(BlockPos.containing(f.data.exit()), Blocks.GLASS.defaultBlockState());
            ItemEntity sent = f.item(f.data.surface(), Items.PAPER, 1);
            f.link.tick(f.user);
            helper.assertTrue(sent.position().equals(f.data.surface()), "An item was let out inside the block over the exit");
            Vec3 start = f.data.surface().add(0, 3, 0);
            Snowball shot = f.shot(f.user, start, new Vec3(0, -5, 0));
            helper.assertTrue(shot.position().equals(start), "A shot was let out inside the block over the exit");
            f.data.stop(f.user);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_portal")
    public static void enemyArrowStrikesUserThroughBait(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Fixture f = new Fixture(helper);
            Item item = Items.ORANGE_GLAZED_TERRACOTTA;
            f.item(f.base.add(7, 1, 0), item, 1);
            f.arm(item, 1);
            LivingEntity enemy = helper.spawnWithNoFreeWill(EntityType.PIG, 16, 4, 3);
            Arrow arrow = new Arrow(helper.getLevel(), enemy, new ItemStack(Items.ARROW), null);
            arrow.setPos(f.data.exit().add(0, 0, -4));
            arrow.setNoGravity(true);
            arrow.setBaseDamage(0.5);
            arrow.setDeltaMovement(0, 0, 8);
            float before = f.user.getHealth();
            helper.assertTrue(helper.getLevel().addFreshEntity(arrow), "Failed to launch enemy arrow");
            helper.runAfterDelay(4, () -> {
                helper.assertTrue(f.user.getHealth() < before && f.user.getLastHurtByMob() == enemy,
                        "A real projectile tick did not carry the enemy's arrow back into Wired");
                f.user.setPos(f.base.add(12, 0, 11));
                f.link.tick(f.user);
                helper.assertTrue(f.data.surface() == null, "The portal survived beyond the owner's sixteen block tether");
                helper.succeed();
            });
        });
    }

    private static final class Fixture {
        final GameTestHelper helper;
        final Vec3 base;
        final LivingEntity user;
        final WiredData data;
        final WiredPortal link;

        Fixture(GameTestHelper helper) {
            this.helper = helper;
            base = Vec3.atBottomCenterOf(helper.absolutePos(POT));
            user = helper.spawnWithNoFreeWill(EntityType.PIG, 3, 3, 8);
            user.setNoGravity(true);
            user.setPos(base.add(-4, 0.5, 0));
            data = WiredData.of(user);
            data.active(true);
            link = data.session();
        }

        void place() {
            helper.setBlock(POT.below(), Blocks.STONE);
            helper.setBlock(POT, WiredAddon.PLATTER.get());
        }

        ItemEntity arm(Item item, int count) {
            place();
            ItemEntity offer = item(base.add(0, 3.0 / 16, 0), item, count);
            offer.setThrower(user);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(offer));
            helper.assertTrue(base.add(0, 2.25 / 16, 0).equals(data.surface())
                    && data.exit() != null, "Dropping matching bait did not arm the placed platter");
            return offer;
        }

        ItemEntity item(Vec3 p, Item item, int count) {
            ItemEntity drop = new ItemEntity(helper.getLevel(), p.x, p.y, p.z, new ItemStack(item, count), 0, 0, 0);
            drop.setNoGravity(true);
            helper.assertTrue(helper.getLevel().addFreshEntity(drop), "Failed to add test item");
            return drop;
        }

        int refunds(Item item) {
            return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(base, base).inflate(2),
                    drop -> drop.isAlive() && drop.getItem().is(item)).stream().mapToInt(drop -> drop.getItem().getCount()).sum();
        }

        Snowball shot(LivingEntity shooter, Vec3 position, Vec3 velocity) {
            Snowball shot = new Snowball(helper.getLevel(), shooter);
            shot.setPos(position);
            shot.setDeltaMovement(velocity);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(shot));
            return shot;
        }
    }
}
