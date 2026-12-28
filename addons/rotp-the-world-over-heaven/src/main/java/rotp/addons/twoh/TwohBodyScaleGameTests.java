package rotp.addons.twoh;

import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.PowerClass;
import virtuoel.pehkui.api.ScaleTypes;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBodyScaleGameTests {
    private static final ResourceLocation SIZE = TheWorldOverHeavenAddon.id("attr/scale");

    private TwohBodyScaleGameTests() {}

    @GameTest(template = "empty", batch = "twoh_size_tiers")
    public static void sizeTiersPreserveBothEndpointsAndPriceDistance(GameTestHelper helper) {
        var author = author(helper);
        var size = size();
        var partSets = java.util.List.of(Set.<ResourceLocation>of(), Set.of(CorpsePower.LEFT_EYE), CorpsePower.allPartIds());
        double[] mins = {-50, -75, -93.75};
        double[] maxes = {100, 300, 1500};
        for (int index = 0; index < partSets.size(); index++) {
            var parts = partSets.get(index);
            var caps = TwohCorpseLimits.forParts(SIZE, parts);
            helper.assertValueEqual(caps.number("min", 0), mins[index], "Lower size bound at tier " + index);
            helper.assertValueEqual(caps.number("max", 0), maxes[index], "Upper size bound at tier " + index);
            helper.assertTrue(size.acceptsParameters(mins[index], "", "") && size.acceptsParameters(maxes[index], "", ""),
                    "A tier endpoint is not selectable");
            hold(author, parts);
            if (TwohCorpseLimits.restrictionsEnabled()) {
                helper.assertValueEqual(LivingOverwriteHandlers.normalizedMagnitude(author, author, size, "", -93.75),
                        mins[index], "Live lower bound");
                helper.assertValueEqual(LivingOverwriteHandlers.normalizedMagnitude(author, author, size, "", 1500),
                        maxes[index], "Live upper bound");
            }
        }
        helper.assertValueEqual(TwohCorpseLimits.forParts(SIZE, Set.of(CorpsePower.RIGHT_EYE)).number("max", 0), 100D,
                "Right eye must not unlock the second size tier");
        helper.assertTrue(price(author, -50) > price(author, -25) && price(author, 100) > price(author, 25),
                "Size price must rise with distance from 1x in each direction");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_size_relocate")
    public static void growingMovesTheTargetOutOfTheWall(GameTestHelper helper) {
        floor(helper);
        var author = author(helper);
        var pig = helper.spawn(EntityType.PIG, new BlockPos(0, 1, 0));
        pig.removeFreeWill();
        var origin = pig.position();
        double width = pig.getBoundingBox().getXsize();
        block(helper, 1, 1, 0);
        block(helper, 1, 2, 0);
        helper.assertTrue(write(author, pig, 100), "A free nearby space should accept the write");
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(pig.position().distanceToSqr(origin) > 0.1
                            && helper.getLevel().noBlockCollision(pig, pig.getBoundingBox()),
                    "Growth left the target in its original wall");
            near(helper, pig.getBoundingBox().getXsize(), width * 2, "Pehkui doubled the hitbox");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_size_no_room")
    public static void noRoomRefusesWithZeroPriceAndKeepsSize(GameTestHelper helper) {
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                for (int y = 0; y <= 5; y++) {
                    if (x != 0 || z != 0 || (y != 1 && y != 2)) block(helper, x, y, z);
                }
            }
        }
        var author = author(helper);
        var pig = helper.spawn(EntityType.PIG, new BlockPos(0, 1, 0));
        pig.removeFreeWill();
        TwohSoulEnergy.set(author, 10_000);
        var check = quote(author, pig, SIZE, 100);
        helper.assertTrue(check.code() == Code.POSITION_UNSAFE && check.cost() == 0,
                "No-room quote must report POSITION_UNSAFE with zero cost: " + check);
        var origin = pig.position();
        helper.assertTrue(!write(author, pig, 100) && OverwriteStates.records(pig).isEmpty()
                        && pig.position().equals(origin) && TwohSoulEnergy.get(author) == 10_000,
                "An unsafe write altered position, state or souls");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_size_restore")
    public static void restoreAndExpiryPreserveAnotherPehkuiContribution(GameTestHelper helper) {
        floor(helper);
        var author = author(helper);
        var pig = helper.spawn(EntityType.PIG, new BlockPos(0, 1, 0));
        pig.removeFreeWill();
        double width = pig.getBoundingBox().getXsize();
        var other = ScaleTypes.BASE.getScaleData(pig);
        other.setScaleTickDelay(1);
        other.setScale(0.5F);
        helper.runAfterDelay(3, () -> {
            near(helper, pig.getBoundingBox().getXsize(), width * 0.5, "Existing Pehkui effect");
            helper.assertTrue(write(author, pig, 100), "Size write failed");
        });
        helper.runAfterDelay(6, () -> {
            near(helper, pig.getBoundingBox().getXsize(), width, "Two scale contributions multiply");
            helper.assertTrue(OverwriteStates.restore(pig, OverwriteStates.records(pig).getFirst().id()),
                    "Restore Truth could not remove the size record");
        });
        helper.runAfterDelay(9, () -> {
            near(helper, pig.getBoundingBox().getXsize(), width * 0.5, "Restore preserves other effect");
            helper.assertTrue(LivingOverwriteHandlers.applyRealmPriced(author, pig, size(), "", 100,
                    null, 0, UUID.randomUUID(), 0), "Temporary size write failed");
            pig.tickCount = 1;
        });
        helper.runAfterDelay(12, () -> {
            near(helper, pig.getBoundingBox().getXsize(), width, "Temporary scale was applied");
            helper.assertTrue(!StandUserSize.stepTowardNaturalSize(pig, 0.005F),
                    "A temporary overwrite must lock recovery even when the combined size is one");
            pig.tickCount = 20;
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(pig));
            helper.assertTrue(OverwriteStates.records(pig).isEmpty(), "Closed-session size did not expire");
        });
        helper.runAfterDelay(15, () -> {
            near(helper, pig.getBoundingBox().getXsize(), width * 0.5, "Expiry preserves other effect");
            helper.assertTrue(StandUserSize.stepTowardNaturalSize(pig, 0.005F),
                    "Expiry must release the underlying scale for recovery");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_size_target_policy")
    public static void sizeUsesTheSameBossAndProtectionPolicyAsOtherAttributes(GameTestHelper helper) {
        var author = author(helper);
        var boss = helper.spawn(EntityType.WITHER, new BlockPos(2, 2, 2));
        try {
            var facts = TwohOverwriteView.facts(author, TargetKind.CROSSHAIR, boss).availability();
            helper.assertTrue(facts.boss(), "Fixture must exercise an actual boss");
            var ordinary = quote(author, boss, TheWorldOverHeavenAddon.id("attr/max_health"), 25);
            var size = quote(author, boss, SIZE, -25);
            helper.assertTrue(size.code() == ordinary.code(), "Size bypassed or changed the existing boss policy");
            var protectedBoss = new OverwriteAvailability.Facts(facts.target(), facts.standUser(), true, true, Code.PROTECTED);
            helper.assertValueEqual(OverwriteAvailability.check(size(), protectedBoss, TwohOverwriteView.rules(), -25, ""),
                    Code.PROTECTED, "Size must retain the protected-target refusal");
        } finally {
            // A live Wither outlives this test and shoots whatever the next tests put in its range.
            boss.discard();
        }
        helper.assertTrue(boss.isRemoved(), "The boss fixture outlived its test");
        helper.succeed();
    }

    private static OverwriteOperationDefinition size() {
        return OverwriteDefinitions.current().operation(SIZE);
    }

    @GameTest(template = "empty", batch = "twohR36SelfSize")
    public static void selfSizeWritesRestoresAndChecksSpace(GameTestHelper helper) {
        floor(helper);
        var player = author(helper);
        player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 0.5)));
        var ownType = virtuoel.pehkui.api.ScaleRegistries.SCALE_TYPES.get(
                TheWorldOverHeavenAddon.id("overwrite_body_scale"));
        var own = ownType.getScaleData(player);
        helper.assertTrue(write(player, player, -50), "The self overwrite could not shrink its user");
        near(helper, own.getScale(), 0.5, "Self target receives the authored scale");
        helper.assertTrue(OverwriteStates.restore(player, OverwriteStates.records(player).getFirst().id()),
                "The self overwrite could not be restored");
        near(helper, own.getScale(), 1, "Self restore resets the authored scale");
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                for (int y = 1; y <= 5; y++) {
                    if (x != 0 || z != 0 || (y != 1 && y != 2)) block(helper, x, y, z);
                }
            }
        }
        var bound = new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false);
        var order = new TwohOverwriteOrder(SIZE, TargetMode.SELF, 100, "", "", false, null);
        var check = TwohOverwriteChecks.check(player, bound, order);
        helper.assertTrue(check.code() == Code.POSITION_UNSAFE && check.cost() == 0 && !write(player, player, 100),
                "Self growth must refuse when the surrounding blocks leave no room: " + check);
        near(helper, own.getScale(), 1, "Refusal does not resize the player");
        helper.succeed();
    }

    static boolean write(ServerPlayer author, LivingEntity target, double magnitude) {
        return LivingOverwriteHandlers.apply(author, target, size(), "", magnitude, null, 0);
    }

    private static TwohOverwriteRuntime.Check quote(ServerPlayer author, LivingEntity target, ResourceLocation id,
            double magnitude) {
        var binding = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), false);
        return TwohOverwriteChecks.check(author, binding,
                new TwohOverwriteOrder(id, TargetMode.CROSSHAIR, magnitude, "", "", false, null));
    }

    private static long price(ServerPlayer author, double magnitude) {
        return TwohOverwriteView.livingPrice(author, author, size(),
                new TwohOverwriteOrder(SIZE, TargetMode.SELF, magnitude, "", "", false, null));
    }

    static ServerPlayer author(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "Could not summon TWOH");
        return player;
    }

    @SuppressWarnings("unchecked")
    static void hold(ServerPlayer player, Set<ResourceLocation> parts) {
        var publication = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(
                ResourceLocation.fromNamespaceAndPath("rotp_d4c", "held_saint_corpse"));
        if (publication != null) {
            player.setData(publication, parts);
            CorpsePower.refresh(player);
        }
    }

    private static void floor(GameTestHelper helper) {
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) block(helper, x, 0, z);
        }
    }

    private static void block(GameTestHelper helper, int x, int y, int z) {
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(new BlockPos(x, y, z)), Blocks.STONE.defaultBlockState());
    }

    private static void near(GameTestHelper helper, double got, double expected, String reason) {
        helper.assertTrue(Math.abs(got - expected) < 0.01, reason + " (got " + got + ", expected " + expected + ")");
    }
}
