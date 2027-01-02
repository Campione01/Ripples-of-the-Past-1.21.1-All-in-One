package rotp.addons.d4c;

import java.util.List;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseTravelGameTests {
    private static final String BATCH = "d4c_corpse_travel";
    private static final BlockPos FEET = new BlockPos(2, 2, 2);

    private D4CCorpseTravelGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void leftLegKeepsWalkingSpeedOnSoulSandHoneyAndSlime(GameTestHelper helper) {
        withLeftLeg(helper, (player, leg) -> {
            for (var block : List.of(Blocks.SOUL_SAND, Blocks.HONEY_BLOCK, Blocks.SLIME_BLOCK)) {
                helper.setBlock(FEET.below(), block);
                double before = stepOn(helper, player);
                carry(player, leg);
                double held = stepOn(helper, player);
                carry(player, ItemStack.EMPTY);
                double after = stepOn(helper, player);
                helper.assertTrue(close(before, 0.1D) && close(held, 0.25D) && close(after, before),
                        "Horizontal speed on " + block + " before, held and after " + before + ", " + held + ", " + after);
            }
        });
    }

    private static double stepOn(GameTestHelper helper, ServerPlayer player) {
        player.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(FEET)));
        player.setDeltaMovement(0.25D, 0, 0);
        player.move(MoverType.SELF, new Vec3(0, -0.25D, 0));
        return player.getDeltaMovement().x;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void leftLegKeepsMovingThroughPowderSnowCobwebsAndBerryBushes(GameTestHelper helper) {
        withLeftLeg(helper, (player, leg) -> {
            helper.setBlock(FEET.below(), Blocks.DIRT);
            for (var block : List.of(Blocks.POWDER_SNOW, Blocks.COBWEB, Blocks.SWEET_BERRY_BUSH)) {
                helper.setBlock(FEET, block);
                double before = moveInside(helper, player);
                carry(player, leg);
                if (block == Blocks.SWEET_BERRY_BUSH) {
                    helper.setBlock(FEET, block.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 2));
                }
                float health = player.getHealth();
                double held = moveInside(helper, player);
                if (block == Blocks.SWEET_BERRY_BUSH) {
                    helper.assertTrue(player.getHealth() < health, "The bush should still prick the moving holder");
                }
                carry(player, ItemStack.EMPTY);
                double after = moveInside(helper, player);
                helper.assertTrue(before > 0 && before < 0.125D && close(held, 0.125D) && close(after, before),
                        "Distance through " + block + " before, held and after " + before + ", " + held + ", " + after);
            }
        });
    }

    private static double moveInside(GameTestHelper helper, ServerPlayer player) {
        player.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(FEET)));
        player.move(MoverType.SELF, Vec3.ZERO);
        double x = player.getX();
        player.move(MoverType.SELF, new Vec3(0.125D, 0, 0));
        return player.getX() - x;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void leftLegRemovesFrostDragButPowderSnowStillFreezesAndHurts(GameTestHelper helper) {
        withLeftLeg(helper, (player, leg) -> {
            helper.setBlock(FEET.below(), Blocks.DIRT);
            helper.setBlock(FEET, Blocks.POWDER_SNOW);
            player.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(FEET)));
            double normal = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
            player.setTicksFrozen(player.getTicksRequiredToFreeze() - 2);
            player.tickCount = 39;
            player.move(MoverType.SELF, Vec3.ZERO);
            player.aiStep();
            helper.assertTrue(player.getTicksFrozen() == player.getTicksRequiredToFreeze() - 1
                            && player.getAttributeValue(Attributes.MOVEMENT_SPEED) < normal,
                    "Setup requires powder snow to freeze and slow the player");
            carry(player, leg);
            helper.assertTrue(close(player.getAttributeValue(Attributes.MOVEMENT_SPEED), normal),
                    "Picking up the leg left an existing frost penalty");
            float health = player.getHealth();
            player.tickCount = 40;
            player.move(MoverType.SELF, Vec3.ZERO);
            player.aiStep();
            helper.assertTrue(player.isFullyFrozen() && player.getHealth() < health
                            && close(player.getAttributeValue(Attributes.MOVEMENT_SPEED), normal),
                    "Freezing must still hurt without slowing the holder");
            carry(player, ItemStack.EMPTY);
            player.aiStep();
            helper.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) < normal,
                    "Frost drag did not return after losing the leg");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void onlyTheFourRiddenMountsGainOneTransientSpeedBonus(GameTestHelper helper) {
        withLeftLeg(helper, (player, leg) -> {
            for (var type : List.<EntityType<? extends AbstractHorse>>of(
                    EntityType.HORSE, EntityType.DONKEY, EntityType.MULE, EntityType.LLAMA, EntityType.CAMEL)) {
                AbstractHorse mount = helper.spawnWithNoFreeWill(type, FEET);
                try {
                    mount.setTamed(true);
                    if (type != EntityType.LLAMA) mount.equipSaddle(new ItemStack(Items.SADDLE), null);
                    var speed = mount.getAttribute(Attributes.MOVEMENT_SPEED);
                    double normal = speed.getValue();
                    var saved = speed.save();
                    double expected = type == EntityType.LLAMA ? normal : normal * 1.15D;
                    helper.assertTrue(player.startRiding(mount, true) && close(speed.getValue(), normal),
                            "Riding control failed for " + type);
                    carry(player, leg);
                    D4CCorpseService.tickPlayer(player);
                    helper.assertTrue(close(speed.getValue(), expected) && saved.equals(speed.save()),
                            "Wrong or persistent riding bonus for " + type);
                    carry(player, ItemStack.EMPTY);
                    helper.assertTrue(close(speed.getValue(), normal), "Losing the leg left a bonus on " + type);
                    player.stopRiding();
                    carry(player, leg);
                    if (type == EntityType.CAMEL) {
                        var driver = D4CCorpseTestPlayers.silent(helper, "CorpseDriver", new Vec3(3.5D, 2, 1.5D));
                        helper.assertTrue(driver.startRiding(mount, true), "Could not seat the camel driver");
                        helper.assertTrue(D4CCorpseEvents.absorb(player, leg).isEmpty()
                                        && D4CSaintCorpse.hasAbsorbed(player, D4CAddon.SAINT_CORPSE_LEFT_LEG.get()),
                                "Could not absorb the leg for the rear seat");
                    }
                    helper.assertTrue(player.startRiding(mount, true) && close(speed.getValue(), expected),
                            "Mounting with the leg gave the wrong speed on " + type);
                    player.stopRiding();
                    helper.assertTrue(close(speed.getValue(), normal), "Dismounting left a bonus on " + type);
                    carry(player, ItemStack.EMPTY);
                } finally {
                    mount.ejectPassengers();
                    mount.discard();
                }
            }
        });
    }

    private static void withLeftLeg(GameTestHelper helper, BiConsumer<ServerPlayer, ItemStack> test) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "CorpseTravel", new Vec3(1.5D, 2, 1.5D));
            var leg = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_LEG.get());
            helper.assertTrue(registry.allocateForIssue(leg, false, player), "Could not issue the leg");
            test.accept(player, leg);
        });
        helper.succeed();
    }

    private static void carry(ServerPlayer player, ItemStack stack) {
        player.getInventory().setItem(0, stack);
        D4CCorpseService.tickPlayer(player);
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 0.000001D;
    }
}
