package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Each test has its own batch: an area reaches the neighbouring test structures. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohEraseAreaGameTests {
    private static final ResourceLocation ERASE = TheWorldOverHeavenAddon.id("erase");
    private static final long SOULS = 20_000;
    private static final TargetRef CROSSHAIR = new TargetRef(TargetKind.CROSSHAIR, -1);

    private TwohEraseAreaGameTests() {}

    @GameTest(template = "empty", batch = "twoh_erase_area_creatures")
    public static void erasingAnAreaTakesCreaturesDropsAndProjectilesAtTheirOwnPrice(GameTestHelper helper) {
        var scene = new Scene(helper);
        var centre = scene.add(EntityType.COW, 0, 0, 0);
        var pig = scene.add(EntityType.PIG, 3, 0, 0);
        var arrow = scene.add(EntityType.ARROW, -2, 1, 0);
        var drop = scene.drop(0, 0, 3);
        var boat = scene.add(EntityType.BOAT, 0, 0, -3);
        var boss = scene.add(EntityType.ELDER_GUARDIAN, -2, 0, -2);
        var far = scene.add(EntityType.SHEEP, 6, 0, 0);
        var turned = ConversionService.convert(scene.writer, scene.add(EntityType.GOAT, 2, 0, 2),
                new ConversionResult(ConversionResult.Kind.ITEM, BuiltInRegistries.ITEM.getKey(Items.STICK)), 1, null, () -> true);
        try {
            helper.assertTrue(turned.success() && turned.representation() instanceof ItemEntity,
                    "The goat could not become an item: " + turned);
            scene.parts("spine");
            long prices = scene.price(centre) + scene.price(pig) + scene.price(arrow) + scene.price(drop);
            var bound = living(centre);
            var quote = TwohOverwriteChecks.check(scene.writer, bound, erase("sphere4"));
            helper.assertTrue(quote.code() == Code.OK && quote.cost() == prices,
                    "Four blocks around the cow cost " + quote + ", its four targets one by one " + prices);
            TwohOverwriteWrites.write(scene.writer, bound, CROSSHAIR, erase("sphere4"));
            helper.assertTrue(centre.isRemoved() && pig.isRemoved() && arrow.isRemoved() && drop.isRemoved(),
                    "The area left one of its targets");
            helper.assertTrue(boat.isAlive() && boss.isAlive() && far.isAlive() && scene.writer.isAlive()
                            && scene.stand.isAlive(), "The area took what it must leave");
            helper.assertTrue(turned.representation().isAlive(), "The area took a creature that is an item");
            helper.assertValueEqual(TwohSoulEnergy.get(scene.writer), SOULS - prices, "Souls after the area");
        } finally {
            if (turned.success()) {
                var goat = ConversionService.restore(scene.writer, turned.recordId(), () -> true).representation();
                if (goat != null) goat.discard();
            }
            scene.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_erase_area_gates")
    public static void erasingAnAreaNeedsTheSpineAndLeavesBossesToTheirOwnGate(GameTestHelper helper) {
        var scene = new Scene(helper);
        var centre = scene.add(EntityType.COW, 0, 0, 0);
        var far = scene.add(EntityType.SHEEP, 6, 0, 0);
        var boss = scene.add(EntityType.ELDER_GUARDIAN, -2, 0, -2);
        try {
            var bound = living(centre);
            scene.parts("ears", "left_eye", "left_leg", "heart");
            if (TwohCorpseLimits.restrictionsEnabled()) {
                helper.assertValueEqual(TwohOverwriteChecks.check(scene.writer, bound, erase("sphere8")).code(),
                        Code.CORPSE_PART_REQUIRED, "An area without the spine");
            }
            scene.parts("spine", "ears", "left_eye");
            long prices = scene.price(centre) + scene.price(far) + scene.price(boss);
            helper.assertValueEqual(TwohOverwriteChecks.check(scene.writer, bound, erase("sphere8")).cost(), prices,
                    "Eight blocks with the parts for a boss");
            TwohOverwriteWrites.write(scene.writer, bound, CROSSHAIR, erase("sphere8"));
            helper.assertTrue(centre.isRemoved() && far.isRemoved() && boss.isRemoved(), "The area left a target");
        } finally {
            scene.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_erase_area_block")
    public static void erasingAroundABlockLeavesTheBlocks(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = helper.getLevel();
        var block = BlockPos.containing(scene.centre);
        var pig = scene.add(EntityType.PIG, 0, 1, 2);
        try {
            scene.parts("spine");
            level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
            scene.lookAt(Vec3.atCenterOf(block));
            var lock = OverwriteTargetLock.capture(level, scene.writer, scene.stand);
            helper.assertTrue(lock != null && block.equals(lock.selection().position()), "The block was not chosen: " + lock);
            var bound = TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR, lock);
            long price = scene.price(pig);
            var quote = TwohOverwriteChecks.check(scene.writer, bound, erase("sphere4"));
            helper.assertTrue(quote.code() == Code.OK && quote.cost() == price, "Around the block: " + quote);
            helper.assertValueEqual(TwohOverwriteWrites.write(scene.writer, bound, CROSSHAIR, erase("sphere4")).code(),
                    ResultCode.SUCCESS, "The write around the block");
            helper.assertTrue(pig.isRemoved() && level.getBlockState(block).is(Blocks.STONE),
                    "The area kept the pig or took the block");
            helper.assertValueEqual(TwohOverwriteChecks.check(scene.writer, bound, erase("sphere4")).code(),
                    Code.AREA_EMPTY, "The price of an area with nothing in it");
            helper.assertValueEqual(TwohOverwriteWrites.write(scene.writer, bound, CROSSHAIR, erase("sphere4")).code(),
                    ResultCode.AREA_EMPTY, "The write over an area with nothing in it");
        } finally {
            level.setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
            scene.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_erase_area_mark")
    public static void anAreaAroundAMarkedTargetIsErasedFromAfarAndCanBeUndone(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.add(EntityType.COW, 0, 0, 0);
        var pig = scene.add(EntityType.PIG, 3, 0, 0);
        var arrow = scene.add(EntityType.ARROW, -2, 1, 0);
        var cowAt = cow.position();
        var pigAt = pig.position();
        try {
            scene.parts("spine");
            helper.assertTrue(OverwriteMarks.contact(scene.writer, cow), "Could not mark the cow");
            long prices = scene.price(cow) + scene.price(pig) + scene.price(arrow);
            // Out of the Stand's reach: a mark needs none.
            scene.writer.setPos(scene.centre.add(0, 0, 20));
            scene.stand.setPos(scene.centre.add(0, 0, 19));
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.MARK, cow.getUUID(), false);
            var quote = TwohOverwriteChecks.check(scene.writer, bound, erase("sphere4"));
            helper.assertTrue(quote.code() == Code.OK && quote.cost() == prices, "Around the mark: " + quote + ", not " + prices);
            TwohOverwriteWrites.write(scene.writer, bound, new TargetRef(TargetKind.MARK, 0), erase("sphere4"));
            helper.assertTrue(cow.isRemoved() && pig.isRemoved() && arrow.isRemoved(), "The area around the mark left a target");
            helper.assertValueEqual(TwohSoulEnergy.get(scene.writer), SOULS - prices, "Souls after the area around the mark");

            var rows = DisplacedPlayers.rows(scene.writer);
            helper.assertValueEqual(rows.size(), 2, "The erased creatures that can come back");
            for (var row : rows) {
                var back = TwohOverwriteWrites.write(scene.writer,
                        new TwohOverwriteRuntime.Bound(TargetKind.MARK, row.id(), false), new TargetRef(TargetKind.MARK, 0),
                        new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR, 0, "", "",
                                false, null));
                helper.assertValueEqual(back.code(), ResultCode.SUCCESS, "Taking back the erasure of " + row.targetName());
            }
            helper.assertTrue(scene.back(cow, cowAt) && scene.back(pig, pigAt) && DisplacedPlayers.rows(scene.writer).isEmpty(),
                    "An erased creature did not come back where it stood");
            helper.assertValueEqual(TwohSoulEnergy.get(scene.writer), SOULS - prices, "Taking back is free");
        } finally {
            for (var row : DisplacedPlayers.rows(scene.writer)) DisplacedPlayers.restore(scene.writer, row.id());
            scene.discard(cow);
            scene.discard(pig);
            scene.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_erase_area_names")
    public static void theListOfAnAreaNamesCreaturesFirstAndCountsTheRest(GameTestHelper helper) {
        var scene = new Scene(helper);
        try {
            scene.parts("spine");
            var centre = scene.add(EntityType.COW, 0, 0, 0);
            var items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).limit(18).toList();
            for (int i = 0; i < items.size(); i++) {
                for (int copy = 0; copy <= i / 17; copy++) {
                    scene.add(new ItemEntity(helper.getLevel(), 0, 0, 0, new ItemStack(items.get(i))), 0.05 * i, 0, 1);
                }
            }
            var pig = scene.add(EntityType.PIG, 3.5, 0, 0);
            var area = TwohEraseArea.plan(scene.writer, scene.stand, living(centre), erase("sphere4"));
            var detail = area.detail();
            var names = detail.choices().get("taken").stream().map(choice -> choice.label().key()).toList();
            helper.assertTrue(names.size() == 16 && names.get(0).equals(centre.getType().getDescriptionId())
                    && names.get(1).equals(pig.getType().getDescriptionId()), "The area names " + names);
            helper.assertValueEqual(detail.affectedCount(), 21, "What the area takes");
            helper.assertValueEqual(detail.choices().get("more").getFirst().label().arguments(), List.of("5"),
                    "How many the list leaves unnamed");
        } finally {
            scene.close();
        }
        helper.succeed();
    }

    private static TwohOverwriteRuntime.Bound living(Entity target) {
        return new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), false);
    }

    private static TwohOverwriteOrder erase(String shape) {
        return new TwohOverwriteOrder(ERASE, TargetMode.CROSSHAIR, 0, shape, "", false, null);
    }

    /** High above the other structures, so that nothing but its own entities stands in the area. */
    private static final class Scene {
        final TwohMockPlayer writer;
        final StandEntity stand;
        final Vec3 centre;
        private final GameTestHelper helper;
        private final List<Entity> entities = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            centre = helper.absoluteVec(new Vec3(0.5, 80, 0.5));
            writer = new TwohMockPlayer(helper);
            writer.setNoGravity(true);
            writer.setPos(centre.add(0, 0, 4.5));
            NetworkRegistry.configureMockConnection(writer.connection.getConnection());
            helper.getLevel().addNewPlayer(writer);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(writer);
            power.setStand(type);
            helper.assertTrue(type.summon(writer, power), "Could not summon the Stand");
            stand = power.getSummonedStandEntity();
            stand.setPos(centre.add(0, 0, 4));
            TwohSoulEnergy.grantAscension(writer);
            TwohSoulEnergy.set(writer, SOULS);
        }

        void parts(String... parts) {
            if (!TwohCorpseLimits.restrictionsEnabled()) return;
            var held = new ArrayList<ResourceLocation>();
            for (String part : parts) held.add(TwohCorpseLimits.part(part));
            TwohCorpsePartIdsGameTests.publishHeldParts(writer, Set.copyOf(held));
        }

        long price(Entity target) {
            var bound = target instanceof LivingEntity ? living(target)
                    : TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR, OverwriteTargetLock.fromHit(helper.getLevel(),
                            new OverwriteReach.Target(CrosshairKind.ENTITY,
                                    BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()), null, null, target.getUUID(),
                                    target.position(), 0)));
            var at = stand.position();
            // Priced one by one, each target within the Stand's reach.
            stand.setPos(target.position().add(0, 0, 1));
            var check = TwohOverwriteChecks.check(writer, bound, erase(""));
            stand.setPos(at);
            helper.assertTrue(check.code() == Code.OK && check.cost() > 0, target + " alone: " + check);
            return check.cost();
        }

        <T extends Entity> T add(EntityType<T> type, double x, double y, double z) {
            T entity = type.create(helper.getLevel());
            return add(entity, x, y, z);
        }

        ItemEntity drop(double x, double y, double z) {
            return add(new ItemEntity(helper.getLevel(), 0, 0, 0, new ItemStack(Items.DIAMOND, 3)), x, y, z);
        }

        private <T extends Entity> T add(T entity, double x, double y, double z) {
            entity.setNoGravity(true);
            entity.setPos(centre.add(x, y, z));
            helper.assertTrue(helper.getLevel().addFreshEntity(entity), "Could not add " + entity);
            entities.add(entity);
            return entity;
        }

        void lookAt(Vec3 point) {
            stand.setManuallyControlled(true);
            stand.setPos(point.add(0, -stand.getEyeHeight(), 3));
            stand.setXRot(0);
            stand.setYRot(180);
            stand.setYHeadRot(180);
        }

        boolean back(Entity erased, Vec3 at) {
            var entity = helper.getLevel().getEntity(erased.getUUID());
            return entity != null && entity != erased && entity.isAlive() && entity.position().equals(at);
        }

        void discard(Entity erased) {
            var entity = helper.getLevel().getEntity(erased.getUUID());
            if (entity != null) entity.discard();
        }

        void close() {
            entities.forEach(Entity::discard);
        }
    }
}
