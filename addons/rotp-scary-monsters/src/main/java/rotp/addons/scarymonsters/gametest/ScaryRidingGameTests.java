package rotp.addons.scarymonsters.gametest;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.entity.MobAiPause;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryRidingGameTests {
    private static final int TIMEOUT = GameTestChunkTickets.WAIT_TICKS + 850;
    private static final ResourceLocation FOLLOWER_MENU = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "follower");

    private ScaryRidingGameTests() {}

    @GameTest(template = "empty", batch = "scary_o", timeoutTicks = TIMEOUT)
    public static void theMountAdmitsItsOwnerAndRefusesAnotherPlayer(GameTestHelper helper) {
        run(helper, "Owner", f -> {
            var dino = add(f, "raptor_steed", ScaryDinosaurType.MEDIUM, f.at(3, 0, 0));
            var other = f.player("ORideOther", f.at(3, 0, 1));
            click(other, dino);
            f.helper.assertTrue(other.getVehicle() == null, "Another player could mount with othersMayRide disabled");
            mount(f, dino);
            f.helper.assertTrue(dino.getControllingPassenger() == f.owner, "The owner is not controlling the mount");
            f.helper.succeed();
        });
    }

    // A19 (as a horse's inventory): crouched, the owner's empty hand opens a mount's panel and does not mount it
    @GameTest(template = "empty", batch = "scary_o", timeoutTicks = TIMEOUT)
    public static void aCrouchedClickOpensTheMountsPanelAndAPlainOneMounts(GameTestHelper helper) {
        run(helper, "Crouch", f -> {
            var dino = add(f, "raptor_steed", ScaryDinosaurType.MEDIUM, f.at(3, 0, 0));
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            crouchedClick(f.owner, dino);
            f.helper.assertTrue(f.owner.getVehicle() == null, "A crouched click mounted the dinosaur");
            f.helper.assertTrue(f.owner.containerMenu != f.owner.inventoryMenu
                            && FOLLOWER_MENU.equals(BuiltInRegistries.MENU.getKey(f.owner.containerMenu.getType())),
                    "The owner's crouched click did not open the panel of a dinosaur that takes riders");
            f.owner.closeContainer();
            mount(f, dino);
            f.helper.assertTrue(f.owner.containerMenu == f.owner.inventoryMenu, "The plain click opened the panel too");
            f.helper.succeed();
        });
    }

    // A19 (coordinator): an item with a use of its own on the dinosaur keeps the click; one without mounts it
    @GameTest(template = "empty", batch = "scary_o", timeoutTicks = TIMEOUT)
    public static void itemsThatActOnTheDinosaurKeepTheClick(GameTestHelper helper) {
        run(helper, "Items", f -> {
            var dino = add(f, "raptor_steed", ScaryDinosaurType.MEDIUM, f.at(3, 0, 0));
            var tag = new ItemStack(Items.NAME_TAG);
            tag.set(DataComponents.CUSTOM_NAME, Component.literal("Rex"));
            clickHolding(f, dino, tag);
            f.helper.assertTrue(f.owner.getVehicle() == null && dino.hasCustomName(), "A name tag mounted instead of naming");
            clickHolding(f, dino, new ItemStack(Items.LEAD));
            f.helper.assertTrue(f.owner.getVehicle() == null && dino.isLeashed(), "A lead mounted instead of leashing");
            dino.dropLeash(true, false);
            for (var item : List.of(Items.BREAD, Items.GOLDEN_APPLE, Items.SHEARS, Items.SADDLE, Items.WOLF_SPAWN_EGG)) {
                clickHolding(f, dino, new ItemStack(item));
                f.helper.assertTrue(f.owner.getVehicle() == null, "Holding " + item + " mounted the dinosaur");
            }
            clickHolding(f, dino, new ItemStack(Items.IRON_SWORD));
            f.helper.assertTrue(f.owner.getVehicle() == dino, "A sword, with no use on the dinosaur, did not let its owner mount");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_o", timeoutTicks = TIMEOUT)
    public static void theRiderSitsOnTheModelsSeat(GameTestHelper helper) {
        run(helper, "Pivot", f -> {
            var dino = add(f, "raptor_steed", ScaryDinosaurType.MEDIUM, f.at(3, 0, 0));
            dino.setYRot(90.0F);
            mount(f, dino);
            dino.positionRider(f.owner);
            // the seat bone is on the back: a sitting player's feet go 0.6 below it, as on a vanilla mount
            var lift = f.owner.getVehicleAttachmentPoint(dino);
            f.helper.assertTrue(Math.abs(lift.y - 0.6D) < 0.001D, "A player no longer sits 0.6 above his feet: " + lift);
            var expected = dino.position().add(new Vec3(0, 3.0, 0.25)
                    .scale(dino.getSourceScale() * dino.getScale()).yRot((float) (-Math.PI / 2))).subtract(lift);
            f.helper.assertTrue(f.owner.position().distanceTo(expected) < 0.001D,
                    "The rider does not sit on the scaled model pivot: expected " + expected + ", got " + f.owner.position());

            var juvenile = add(f, "brachiosaurus", ScaryDinosaurType.MEDIUM, f.at(3, 0, 2));
            var first = f.player("OFirstSeat", f.at(2, 0, 2));
            var second = f.player("OSecondSeat", f.at(2, 0, 3));
            var allowOthers = ScaryMonstersConfig.OTHERS_MAY_RIDE;
            var previous = allowOthers.get();
            allowOthers.set(true);
            try {
                click(first, juvenile);
                click(second, juvenile);
                f.helper.assertTrue(juvenile.getPassengers().equals(java.util.List.of(first, second)),
                        "A juvenile brachiosaurus did not admit its two permitted riders");
                juvenile.positionRider(second);
                var rearSeat = juvenile.position().add(new Vec3(0, 47.0D / 16.0D, -6.0D / 16.0D)
                        .scale(juvenile.getSourceScale() * juvenile.getScale())
                        .yRot((float) -Math.toRadians(juvenile.getYRot()))).subtract(second.getVehicleAttachmentPoint(juvenile));
                f.helper.assertTrue(second.position().distanceTo(rearSeat) < 0.001D,
                        "Expected the rear brachiosaurus seat at " + rearSeat + ", got " + second.position());
            } finally {
                allowOthers.set(previous);
            }
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_o_move", timeoutTicks = TIMEOUT)
    public static void landInputMovesTheDinosaurAndItsOrdersWait(GameTestHelper helper) {
        run(helper, "Walk", f -> {
            floor(f);
            var dino = add(f, "raptor_steed", ScaryDinosaurType.MEDIUM, f.at(2, 0, 0));
            var view = CreatureOrders.impose(dino, CoreOrders.STAY.get(), OrderParam.none(), f.owner.getUUID(),
                    DinosaurOrders.PROFILE, 120, false, true);
            f.helper.assertTrue(view != null, "Could not install the fixture order");
            mount(f, dino);
            var start = dino.position();
            f.owner.setYRot(0);
            f.owner.setPlayerInput(0, 0.45F, false, false);
            f.helper.runAfterDelay(9, () -> {
                f.helper.assertTrue(dino.getZ() > start.z + 0.15D, "Mounted land input did not move the dinosaur");
                f.helper.assertTrue(MobAiPause.isPaused(dino), "The mount's instincts did not pause");
                f.helper.assertTrue(CreatureOrders.active(dino).stream().anyMatch(order -> order.ticksLeft() == 120),
                        "The mounted dinosaur's own order did not pause");
                f.owner.stopRiding();
                f.helper.runAfterDelay(5, () -> {
                    f.helper.assertTrue(CreatureOrders.active(dino).stream().anyMatch(order -> order.ticksLeft() < 120),
                            "The order did not resume after dismount");
                    f.helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_o_water", timeoutTicks = TIMEOUT)
    public static void aSwimmingMountFollowsItsRidersLook(GameTestHelper helper) {
        run(helper, "Swim", f -> {
            for (var pos : BlockPos.betweenClosed(BlockPos.containing(f.at(1, -1, -1)),
                    BlockPos.containing(f.at(5, 3, 4)))) {
                f.level.setBlock(pos, Blocks.WATER.defaultBlockState(), 2);
            }
            var dino = add(f, "mosasaurus", ScaryDinosaurType.LARGE, f.at(3, 0, 1));
            mount(f, dino);
            f.owner.setYRot(0);
            f.owner.setXRot(-45);
            var start = dino.position();
            f.owner.setPlayerInput(0, 0.5F, false, false);
            f.helper.runAfterDelay(8, () -> {
                f.helper.assertTrue(dino.getY() > start.y + 0.1D && dino.getZ() > start.z + 0.1D,
                        "A water mount did not follow upward forward input");
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_o_flight", timeoutTicks = TIMEOUT)
    public static void poweredFlightSpendsStaminaThenGlidesWithTheRider(GameTestHelper helper) {
        run(helper, "Fly", f -> {
            var dino = add(f, "quetzalcoatlus", ScaryDinosaurType.LARGE, f.at(2, 16, 0));
            mount(f, dino);
            f.helper.assertTrue(dino.getMaxFlightStaminaTicks() == 600, "The quetzal lacks 30 seconds of stamina");
            f.owner.setPlayerInput(0, 0, true, false);
            var start = dino.getY();
            f.helper.runAfterDelay(8, () -> {
                f.helper.assertTrue(dino.getY() > start && dino.getFlightStaminaTicks() < 600,
                        "Jump did not climb and spend flight stamina");
                f.helper.runAfterDelay(600, () -> {
                    f.helper.assertTrue(dino.getFlightStaminaTicks() == 0
                            && dino.getDeltaMovement().y < 0 && f.owner.getVehicle() == dino,
                            "Depleted flight did not glide with its rider aboard");
                    f.owner.setPlayerInput(0, 0, false, true);
                    double height = dino.getY();
                    f.helper.runAfterDelay(6, () -> {
                        f.helper.assertTrue(f.owner.getVehicle() == dino && dino.getY() < height,
                                "Airborne crouch did not dive with the rider still aboard");
                        f.helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_o", timeoutTicks = TIMEOUT)
    public static void mediumPteranodonGlidesWithoutClimbing(GameTestHelper helper) {
        run(helper, "Glide", f -> {
            var dino = add(f, "pteranodon", ScaryDinosaurType.MEDIUM, f.at(2, 12, 0));
            mount(f, dino);
            double start = dino.getY();
            f.owner.setPlayerInput(0, 0, true, false);
            f.helper.runAfterDelay(7, () -> {
                f.helper.assertTrue(dino.getMaxFlightStaminaTicks() == 0
                        && dino.getY() < start && f.owner.getVehicle() == dino, "Medium pteranodon climbed or dropped its rider");
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_o", timeoutTicks = TIMEOUT)
    public static void neitherTheMountNorItsRiderTakesFallDamage(GameTestHelper helper) {
        run(helper, "Fall", f -> {
            var dino = add(f, "stool_dome", ScaryDinosaurType.MEDIUM, f.at(3, 0, 0));
            dino.setSourceClasses(Set.of(SourceClass.SEAT));
            mount(f, dino);
            var mountFall = NeoForge.EVENT_BUS.post(new LivingFallEvent(dino, 25.0F, 1.0F));
            var riderFall = NeoForge.EVENT_BUS.post(new LivingFallEvent(f.owner, 25.0F, 1.0F));
            f.helper.assertTrue(mountFall.isCanceled() && riderFall.isCanceled(),
                    "A ridden dinosaur or its rider was not protected against a fall");
            f.helper.succeed();
        });
    }

    private static void run(GameTestHelper helper, String name, Consumer<Fixture> body) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> body.accept(new Fixture(h, "O" + name)));
    }

    private static ScaryDinosaurEntity add(Fixture f, String id, ScaryDinosaurType size, Vec3 pos) {
        var kind = DinosaurKinds.get(false, DinosaurKinds.id(id));
        EntityType<? extends ScaryDinosaurEntity> type = switch (kind.body()) {
            case FLYING -> ScaryMonstersAddon.FLYING_DINOSAUR.get();
            case AQUATIC -> ScaryMonstersAddon.AQUATIC_DINOSAUR.get();
            default -> ScaryMonstersAddon.DINOSAUR.get();
        };
        var dino = type.create(f.level);
        dino.initialize(size, kind, 1, 1);
        dino.setPos(pos);
        dino.setOwnerUuid(f.owner.getUUID());
        f.helper.assertTrue(f.level.addFreshEntity(dino), "Could not spawn the riding fixture");
        return dino;
    }

    // A19: the plain right-click of the main hand, as a horse
    private static void click(OnlinePlayer player, ScaryDinosaurEntity dinosaur) {
        player.interactOn(dinosaur, InteractionHand.MAIN_HAND);
    }

    private static void crouchedClick(OnlinePlayer player, ScaryDinosaurEntity dinosaur) {
        player.setShiftKeyDown(true);
        player.interactOn(dinosaur, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
    }

    private static void mount(Fixture f, ScaryDinosaurEntity dinosaur) {
        f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        click(f.owner, dinosaur);
        f.helper.assertTrue(f.owner.getVehicle() == dinosaur,
                "A plain click did not let the owner mount " + dinosaur.getKind().id());
    }

    private static void clickHolding(Fixture f, ScaryDinosaurEntity dinosaur, ItemStack item) {
        f.owner.setItemInHand(InteractionHand.MAIN_HAND, item);
        click(f.owner, dinosaur);
    }

    private static void floor(Fixture f) {
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(f.at(0, -1, -1)),
                BlockPos.containing(f.at(5, -1, 5)))) {
            f.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
    }
}
