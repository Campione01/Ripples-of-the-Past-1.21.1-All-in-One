package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.StreamSupport;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.object.SourcePose;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Somebody else turns something into a dinosaur, or a dinosaur back, and then comes a zero: what it was made of is there again,
 * so the dinosaur is not, and whoever has it changed back afterwards does not get a second one.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzDinosaurGameTests {
    private static final ResourceLocation SCARY_MONSTERS = ResourceLocation.parse("scary_monsters:example_stand");
    private static final String MAKE = "make_dinosaur";
    private static final String CHANGE_BACK = "dinosaurify_revert";
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 1_000;

    private GerRtzDinosaurGameTests() {}

    /** What there is of all this around the scene. */
    private record There(int dinosaurs, int cows, int boats, int chests, int chestItems, int diamonds) {}

    private abstract static class Turned extends Sequence {
        private static final int DEADLINE_TICKS = 900;
        private static final int PATIENCE_TICKS = 300;
        /** The Stand is busy for a moment after each of its deeds. */
        private static final int REST_TICKS = 20;
        private static final int AROUND_BLOCKS = 8;
        static final int DIAMONDS = 3;
        final BlockPos spot = BlockPos.containing(scene.origin).offset(3, 0, 2);
        /** Asked in turn, each at every tick until it says yes. */
        private final List<BooleanSupplier> course = new ArrayList<>();
        private int at;
        private Actor owner;
        private Actor maker;
        GerRtzUses uses;

        Turned(GameTestHelper helper, String id) {
            super(helper, "rtz/dinosaur-" + id, DEADLINE_TICKS);
        }

        /** Lays down what there is at first, and says what happens then. */
        abstract void plan();

        final void then(BooleanSupplier next) {
            course.add(next);
        }

        final void then(Runnable next) {
            then(() -> {
                next.run();
                return true;
            });
        }

        final void rest() {
            int[] since = {-1};
            then(() -> {
                since[0] = since[0] < 0 ? tick : since[0];
                return tick - since[0] >= REST_TICKS;
            });
        }

        final void mark() {
            then(() -> uses.begun());
        }

        /** The zero, and the time until whoever has gone back may act again. */
        final void zero() {
            then(() -> uses.zeroed());
            int[] since = {-1};
            then(() -> {
                since[0] = since[0] < 0 ? tick : since[0];
                helper.assertTrue(tick - since[0] < PATIENCE_TICKS, scene.id + ": the show does not end");
                return !GoldExperienceRequiemAddon.livingState(maker().user()).actionsDisabled();
            });
            rest();
        }

        final void makes() {
            holds(MAKE, () -> dinosaurs().size() == 1);
            rest();
        }

        /** With a dinosaur there or without: the key does what it does. */
        final void changesBack() {
            int[] since = {-1};
            holds(CHANGE_BACK, () -> {
                since[0] = since[0] < 0 ? tick : since[0];
                return tick - since[0] >= REST_TICKS;
            });
            rest();
        }

        /** The maker looks at the spot and holds the key until it is done. */
        private void holds(String ability, BooleanSupplier done) {
            int[] since = {-1};
            then(() -> {
                Actor now = maker();
                if (since[0] < 0) {
                    since[0] = tick;
                    now.user().lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(spot));
                    now.power().setStamina(now.power().getMaxStamina());
                    scene.press(now, null, ability, ability, InputMethod.HOLD, GerMeleeGameTestScene.SPECIAL);
                    return false;
                }
                helper.assertTrue(tick - since[0] < PATIENCE_TICKS, scene.id + ": nothing comes of " + ability + ", there is " + there());
                if (!done.getAsBoolean()) {
                    return false;
                }
                AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, now.user());
                return true;
            });
        }

        final void requireThere(String when, There expected) {
            then(() -> helper.assertTrue(there().equals(expected), scene.id + ": " + when + " there is " + there() + ", not " + expected));
        }

        /** A rewind of the maker gives them a new body. */
        private Actor maker() {
            ServerPlayer now = scene.level.getServer().getPlayerList().getPlayer(maker.user().getUUID());
            StandPower power = StandPower.get(now);
            if (now != maker.user() || power != maker.power()) {
                Actor again = new Actor(now, power, maker.type(), power.getSummonedStandEntity(), maker.standSounds(),
                        maker.chunkBatches(), maker.received());
                scene.actors.set(scene.actors.indexOf(maker), again);
                maker = again;
            }
            return maker;
        }

        final AABB around() {
            return new AABB(spot).inflate(AROUND_BLOCKS);
        }

        final List<ScaryDinosaurEntity> dinosaurs() {
            return scene.level.getEntitiesOfClass(ScaryDinosaurEntity.class, around(), Entity::isAlive);
        }

        private List<BlockPos> chests() {
            BlockPos reach = new BlockPos(AROUND_BLOCKS, AROUND_BLOCKS, AROUND_BLOCKS);
            return StreamSupport.stream(BlockPos.betweenClosed(spot.subtract(reach), spot.offset(reach)).spliterator(), false)
                    .filter(pos -> scene.level.getBlockState(pos).is(Blocks.CHEST)).map(BlockPos::immutable).toList();
        }

        private int loose(Item item) {
            int lying = scene.level.getEntitiesOfClass(ItemEntity.class, around(), Entity::isAlive).stream()
                    .map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
            return lying + maker().user().getInventory().countItem(item) + owner.user().getInventory().countItem(item);
        }

        final There there() {
            List<ChestBoat> boats = scene.level.getEntitiesOfClass(ChestBoat.class, around(), Entity::isAlive);
            List<Container> holders = new ArrayList<>(boats);
            chests().forEach(pos -> holders.add((Container) scene.level.getBlockEntity(pos)));
            return new There(dinosaurs().size(), scene.level.getEntitiesOfClass(Cow.class, around(), Entity::isAlive).size(),
                    boats.size(), chests().size(), loose(Items.CHEST),
                    loose(Items.DIAMOND) + holders.stream().mapToInt(holder -> holder.countItem(Items.DIAMOND)).sum());
        }

        final void chest() {
            scene.level.setBlockAndUpdate(spot, Blocks.CHEST.defaultBlockState());
            ((Container) scene.level.getBlockEntity(spot)).setItem(0, new ItemStack(Items.DIAMOND, DIAMONDS));
        }

        final void cow() {
            Cow cow = EntityType.COW.create(scene.level);
            cow.setNoAi(true);
            // Make Dinosaur takes only a creature that is weak enough
            cow.setHealth(1);
            scene.add(cow, Vec3.atBottomCenterOf(spot));
        }

        final ServerPlayer makersBody() {
            return maker().user();
        }

        private void begin() {
            owner = scene.listedActor();
            maker = scene.listedStandUser(scene.origin.add(3, 0, 0), JojoRegistries.DEFAULT_STANDS_REG.get(SCARY_MONSTERS));
            uses = new GerRtzUses(scene, owner);
            scene.onClose(() -> {
                chests().forEach(pos -> {
                    ((Container) scene.level.getBlockEntity(pos)).clearContent();
                    scene.level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                });
                List<Entity> left = new ArrayList<>(dinosaurs());
                left.forEach(dinosaur -> ((ScaryDinosaurEntity) dinosaur).discardConsumedSource());
                left.addAll(scene.level.getEntitiesOfClass(ChestBoat.class, around()));
                left.addAll(scene.level.getEntitiesOfClass(Cow.class, around()));
                left.addAll(scene.level.getEntitiesOfClass(ItemEntity.class, around()));
                left.forEach(entity -> entity.remove(Entity.RemovalReason.CHANGED_DIMENSION));
            });
            plan();
        }

        @Override
        final boolean step() {
            if (owner == null) {
                begin();
                return false;
            }
            // one that walks about or goes for the user would be another matter
            dinosaurs().forEach(dinosaur -> dinosaur.setNoAi(true));
            if (course.get(at).getAsBoolean()) {
                at++;
            }
            return at == course.size();
        }
    }

    /** Made since the mark: the zero, and then the maker looks where it was and changes back. */
    private abstract static class MadeSince extends Turned {
        MadeSince(GameTestHelper helper, String id) {
            super(helper, id);
        }

        abstract void layDown();

        @Override
        final void plan() {
            layDown();
            There before = there();
            rest();
            mark();
            makes();
            zero();
            // only by this is it seen whether there are two: until then the second one is inside the dinosaur
            changesBack();
            requireThere("after the zero and the change back", before);
        }
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_dinosaur_chest")
    public static void aChestMadeADinosaurSinceIsThereOnceWithAllThatIsInIt(GameTestHelper helper) {
        new MadeSince(helper, "chest") {
            @Override
            void layDown() {
                chest();
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_dinosaur_carried")
    public static void aCarriedItemMadeADinosaurSinceIsInItsMakersHandOnce(GameTestHelper helper) {
        new MadeSince(helper, "carried") {
            @Override
            void layDown() {
                makersBody().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CHEST));
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_dinosaur_cow")
    public static void aCowMadeADinosaurSinceIsThereOnceAsTheCow(GameTestHelper helper) {
        new MadeSince(helper, "cow") {
            @Override
            void layDown() {
                cow();
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_dinosaur_boat")
    public static void aChestBoatMadeADinosaurSinceIsThereOnceWithAllThatIsInIt(GameTestHelper helper) {
        new MadeSince(helper, "boat") {
            @Override
            void layDown() {
                ChestBoat boat = EntityType.CHEST_BOAT.create(scene.level);
                boat.setItem(0, new ItemStack(Items.DIAMOND, DIAMONDS));
                scene.add(boat, Vec3.atBottomCenterOf(spot));
                // this body is gone from the level by then, and spills what it holds all the same as it is discarded once more
                scene.onClose(boat::clearContent);
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_dinosaur_changed_back")
    public static void aCowThatWasADinosaurAtTheMarkIsThatDinosaurAgainAndNoCowBesideIt(GameTestHelper helper) {
        new Turned(helper, "changed-back") {
            @Override
            void plan() {
                cow();
                There cow = there();
                makes();
                There dinosaur = new There(1, 0, 0, 0, 0, 0);
                requireThere("before the mark", dinosaur);
                mark();
                changesBack();
                requireThere("before the zero", cow);
                zero();
                requireThere("after the zero", dinosaur);
                changesBack();
                requireThere("after the zero and the change back", cow);
            }
        }.start();
    }

    /** One from which nothing has come and into which nothing has gone since is a friend like any other. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_dinosaur_walked")
    public static void aDinosaurOfTheMarkThatHasOnlyWalkedStaysWhereItIs(GameTestHelper helper) {
        new Turned(helper, "walked") {
            private Vec3 walkedTo;

            @Override
            void plan() {
                chest();
                There chest = there();
                makes();
                mark();
                then(() -> {
                    ScaryDinosaurEntity one = dinosaurs().getFirst();
                    walkedTo = one.position().add(1, 0, 1);
                    one.setPos(walkedTo);
                });
                zero();
                requireThere("after the zero", new There(1, 0, 0, 0, 0, 0));
                then(() -> helper.assertTrue(dinosaurs().getFirst().position().distanceTo(walkedTo) < 0.5,
                        scene.id + ": the dinosaur walked to " + walkedTo + " and is at " + dinosaurs().getFirst().position()));
                changesBack();
                requireThere("after the zero and the change back", chest);
            }
        }.start();
    }

    /** It stays while it poses, and what it held stands in the world: a friend that is left as it is would have lost it. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_dinosaur_pose")
    public static void aDinosaurThatPosesSinceAsItsChestHoldsItAgain(GameTestHelper helper) {
        new Turned(helper, "pose") {
            private UUID posing;

            @Override
            void plan() {
                chest();
                There chest = there();
                makes();
                There dinosaur = new There(1, 0, 0, 0, 0, 0);
                requireThere("before the mark", dinosaur);
                mark();
                then(() -> {
                    ScaryDinosaurEntity one = dinosaurs().getFirst();
                    posing = one.getUUID();
                    CreatureOrders.issue(makersBody(), one, DinosaurOrders.POSE_AS_SOURCE.get(), OrderParam.mode(SourcePose.ON_ORDER));
                    scene.premise(SourcePose.isPosed(one), "the dinosaur poses as its chest");
                });
                requireThere("before the zero", new There(1, 0, 0, 1, 0, DIAMONDS));
                zero();
                requireThere("after the zero", dinosaur);
                then(() -> helper.assertTrue(scene.level.getEntity(posing) instanceof ScaryDinosaurEntity one && !SourcePose.isPosed(one),
                        scene.id + ": the dinosaur still poses after the zero, or it is another"));
                changesBack();
                requireThere("after the zero and the change back", chest);
            }
        }.start();
    }
}
