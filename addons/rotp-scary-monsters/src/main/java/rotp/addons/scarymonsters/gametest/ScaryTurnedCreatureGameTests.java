package rotp.addons.scarymonsters.gametest;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.object.SourcePose;
import rotp.addons.scarymonsters.skill.MakeTarget;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** For the history of a place a creature or thing and the dinosaur it was turned into are one and the same. */
@GameTestHolder(ScaryMonstersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScaryTurnedCreatureGameTests {
    private static final int RADIUS_BLOCKS = 4;
    private static final int DEATH_TICKS = 25;
    private static final int REMEMBERED_TICKS = 200;
    private static final int LEVEL = 3;
    private static final ResourceLocation LOOK = ScaryMonstersAddon.id("gametest_turned_look");
    /** Around whom the recent past is kept; null for nobody. */
    @Nullable private static UUID remembered;

    static {
        AreaHistory.remember(ScaryMonstersAddon.id("gametest_turned"), player -> player.getUUID().equals(remembered)
                ? new AreaMemory(RADIUS_BLOCKS, REMEMBERED_TICKS) : null);
    }

    private ScaryTurnedCreatureGameTests() {}

    @GameTest(template = "empty", batch = "scary_turned_creature", timeoutTicks = 60 + GameTestChunkTickets.WAIT_TICKS)
    public static void aPlaceKnowsWhomItsCreaturesWereTurnedInto(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> body(h));
    }

    private static void body(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID owner = UUID.randomUUID();
        Cow turnedLater = cow(helper, 1.5D);
        Cow turnedBefore = cow(helper, 3.5D);
        ScaryDinosaurEntity curedLater = turn(helper, owner, turnedBefore);
        AreaShape place = AreaShape.around(helper.absolutePos(new BlockPos(2, 1, 1)), RADIUS_BLOCKS);
        AreaLabel label = new AreaLabel(UUID.randomUUID(), ScaryMonstersAddon.id("turned_creature_test"), null, new CompoundTag());
        helper.assertValueEqual(AreaHistory.note(level, place, label), AreaRefusal.NONE, "The answer to the note");

        ScaryDinosaurEntity made = turn(helper, owner, turnedLater);
        helper.assertTrue(ScaryMonstersService.cureDinosaur(curedLater)
                && level.getEntity(turnedBefore.getUUID()) instanceof Cow, "The dinosaur did not turn back into its cow");
        LivingEntity cured = (LivingEntity) level.getEntity(turnedBefore.getUUID());
        helper.assertValueEqual(comingBack(level, label), Map.of(), "Who comes back while both live on");

        for (LivingEntity creature : List.of(made, cured)) {
            creature.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
        }
        helper.runAfterDelay(DEATH_TICKS, () -> {
            helper.assertTrue(made.isRemoved() && cured.isRemoved(), "One of them has not died");
            Map<EntityType<?>, Integer> back = comingBack(level, label);
            AreaHistory.forgetNote(level.getServer(), label.id());
            helper.assertValueEqual(back, Map.<EntityType<?>, Integer>of(EntityType.COW, 1, curedLater.getType(), 1),
                    "Who comes back for the two that are dead");
            helper.succeed();
        });
    }

    // Its Stand waits in the dinosaur with the rest of it. Cured, or once the world has gone back, it is there with that one.
    @GameTest(template = "empty", batch = "scary_turned_stand_user", timeoutTicks = 60 + GameTestChunkTickets.WAIT_TICKS)
    public static void aStandUserWhoWasADinosaurHasTheirOneStandAgain(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> standUser(h));
    }

    private static void standUser(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID owner = UUID.randomUUID();
        Cow user = cow(helper, 1.5D);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(ModStands.THE_WORLD.get());
        power.setSelectedSkin(Optional.of(LOOK));
        power.setResolveLevel(LEVEL);
        ScaryDinosaurEntity first = turn(helper, owner, user);
        assertStandUsers(helper, "While it is a dinosaur", List.of());
        helper.assertTrue(ScaryMonstersService.cureDinosaur(first), "The dinosaur was not cured");
        Cow cured = (Cow) level.getEntity(user.getUUID());
        assertStandUsers(helper, "Once it is cured", List.of(cured));

        var opened = WorldHistory.openWholeWorld(level.getServer(),
                WholeWorldRequest.of(ScaryMonstersAddon.id("gametest_turned_stand_user"), null));
        helper.assertTrue(opened.opened(), "The mark was refused: " + opened.refusal());
        WholeWorldSession mark = opened.session();
        UUID[] second = new UUID[1];
        helper.runAfterDelay(2, () -> second[0] = turn(helper, owner, cured).getUUID());
        helper.runAfterDelay(4, () -> helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(),
                () -> mark.prepareRewind(RewindRequest.EVERYTHING).run()), "The rewind was not taken"));
        helper.runAfterDelay(6, () -> {
            mark.close();
            helper.assertTrue(level.getEntity(user.getUUID()) instanceof Cow && level.getEntity(second[0]) == null,
                    "The cow has to be there again, and the dinosaur gone");
            Cow back = (Cow) level.getEntity(user.getUUID());
            assertStandUsers(helper, "Once the world has gone back", List.of(back));
            back.discard();
            helper.succeed();
        });
    }

    private static void assertStandUsers(GameTestHelper helper, String when, List<Cow> expected) {
        ServerLevel level = helper.getLevel();
        AABB around = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6.0D);
        var users = level.getEntitiesOfClass(LivingEntity.class, around, body -> !(body instanceof StandEntity)
                && StandPower.getOptional(body).filter(power -> power.getPowerType() == ModStands.THE_WORLD.get()).isPresent());
        helper.assertValueEqual(users, List.<LivingEntity>copyOf(expected), when + ": who has the Stand");
        for (Cow user : expected) {
            StandPower power = StandPower.get(user);
            helper.assertTrue(power.getResolveLevel() == LEVEL && power.getSelectedSkin().equals(Optional.of(LOOK)),
                    when + ": the Stand is not as it was, level " + power.getResolveLevel() + ", " + power.getSelectedSkin());
        }
    }

    // Two boats with a chest are dinosaurs. At the moment one boat stands in the world, for its dinosaur poses as it, and
    // the other one is in its dinosaur; since then they have changed places.
    @GameTest(template = "empty", batch = "scary_turned_boats", timeoutTicks = 300 + GameTestChunkTickets.WAIT_TICKS)
    public static void aBoatIsInTheWorldOrInItsDinosaur(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> boats(h));
    }

    private static void boats(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Fixture f = new Fixture(helper, "TurnedBoats");
        UUID outThen = boat(f, -2.0D);
        UUID inThen = boat(f, 2.0D);
        UUID poses = dinosaurOf(f, outThen).getUUID();
        UUID holds = dinosaurOf(f, inThen).getUUID();
        pose(f, poses);
        AreaShape place = AreaShape.around(BlockPos.containing(f.origin), RADIUS_BLOCKS);
        AreaLabel label = new AreaLabel(UUID.randomUUID(), ScaryMonstersAddon.id("gametest_turned"), null, new CompoundTag());
        remembered = f.owner.getUUID();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(AreaHistory.rememberedTicks(level, place) > 0, "The place is not remembered"))
                .thenExecute(() -> {
                    helper.assertValueEqual(ScaryMonstersService.revealDinosaurs(f.owner), 1, "The dinosaurs that come out of their pose");
                    pose(f, holds);
                    helper.assertTrue(boatsIn(level, place).equals(Set.of(inThen)), "The boats have not changed places");
                })
                .thenExecuteAfter(2, () -> WorldHistory.runAtSafePoint(level.getServer(), () -> AreaHistory.planMoment(level, place,
                        AreaHistory.rememberedTicks(level, place), LEAVES_PLAYERS).write(label)))
                .thenExecuteAfter(2, () -> {
                    remembered = null;
                    boolean written = AreaHistory.forgetWrite(level.getServer(), label.id());
                    Set<UUID> there = boatsIn(level, place);
                    boolean full = level.getEntity(outThen) instanceof ChestBoat boat && isFull(boat);
                    var posedThen = (ScaryDinosaurEntity) level.getEntity(poses);
                    // whoever clears a posed boat away ends the pose, so this comes first
                    boolean stillPoses = SourcePose.isPosed(posedThen) && !posedThen.getSourceEntityNbt().hasUUID("UUID");
                    level.getEntitiesOfClass(ChestBoat.class, place.bounds()).forEach(boat -> {
                        boat.clearContent();
                        boat.discard();
                    });
                    helper.assertTrue(written && full && there.equals(Set.of(outThen)), "The place went back: " + written
                            + "; there stand " + there + " and not only " + outThen + ", with all that was in it: " + full);
                    helper.assertTrue(stillPoses, "Whoever posed at the moment does not pose, or has the boat as well");
                    var stillHolds = (ScaryDinosaurEntity) level.getEntity(holds);
                    CompoundTag inside = stillHolds.getSourceEntityNbt();
                    helper.assertTrue(!SourcePose.isPosed(stillHolds) && inside.hasUUID("UUID") && inside.getUUID("UUID").equals(inThen)
                            && EntityType.loadEntityRecursive(inside, level, boat -> boat) instanceof ChestBoat boat && isFull(boat),
                            "The other one does not have its boat with all that was in it: " + inside);
                })
                .thenSucceed();
    }

    /** The user of the Stand stands in the place too and is not what this is about. */
    private static final AreaRules LEAVES_PLAYERS = new AreaRules() {
        @Override
        public boolean leavesEntity(Entity entity) {
            return entity instanceof Player;
        }
    };

    private static UUID boat(Fixture f, double x) {
        ChestBoat boat = EntityType.CHEST_BOAT.create(f.level);
        boat.setItem(0, new ItemStack(Items.DIAMOND, 5));
        boat.setNoGravity(true);
        boat.moveTo(f.at(x, 0.0D, 0.0D));
        f.helper.assertTrue(f.level.addFreshEntity(boat), "Could not add a boat");
        var target = new MakeTarget.Thing(boat);
        f.helper.assertValueEqual(ScaryMonstersService.make(f.owner, target, ScaryMonstersService.costClasses(f.owner, target)),
                ScaryMonstersService.Made.OBJECT, "What the boat became");
        ScaryDinosaurEntity dinosaur = dinosaurOf(f, boat.getUUID());
        dinosaur.setNoAi(true);
        dinosaur.setNoGravity(true);
        return boat.getUUID();
    }

    private static ScaryDinosaurEntity dinosaurOf(Fixture f, UUID boat) {
        return f.dinosaurs().stream().filter(dinosaur -> dinosaur.getSourceEntityNbt().hasUUID("UUID")
                && boat.equals(dinosaur.getSourceEntityNbt().getUUID("UUID"))).findFirst().orElseThrow();
    }

    private static void pose(Fixture f, UUID dinosaur) {
        f.power.setStamina(f.power.getMaxStamina());
        var cooldown = ScaryMonstersConfig.POSE_COOLDOWN_SECONDS;
        double before = cooldown.get();
        cooldown.set(0.0D);
        try {
            CreatureOrders.issue(f.owner, (ScaryDinosaurEntity) f.level.getEntity(dinosaur), DinosaurOrders.POSE_AS_SOURCE.get(),
                    OrderParam.mode(SourcePose.ON_ORDER));
        } finally {
            cooldown.set(before);
        }
        f.helper.assertTrue(SourcePose.isPosed((ScaryDinosaurEntity) f.level.getEntity(dinosaur)), "The dinosaur does not pose");
    }

    private static Set<UUID> boatsIn(ServerLevel level, AreaShape place) {
        return level.getEntitiesOfClass(ChestBoat.class, place.bounds()).stream().map(Entity::getUUID)
                .collect(Collectors.toSet());
    }

    private static boolean isFull(ChestBoat boat) {
        return ItemStack.matches(boat.getItem(0), new ItemStack(Items.DIAMOND, 5));
    }

    private static Map<EntityType<?>, Integer> comingBack(ServerLevel level, AreaLabel label) {
        return AreaHistory.planNote(level.getServer(), label.id(), AreaRules.NONE).counts().creaturesReturned();
    }

    private static Cow cow(GameTestHelper helper, double x) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Could not create a cow");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(helper.absoluteVec(new Vec3(x, 1.0D, 1.5D)));
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Could not add a cow");
        return cow;
    }

    private static ScaryDinosaurEntity turn(GameTestHelper helper, UUID owner, Cow cow) {
        ScaryMonstersService.convert(owner, cow);
        List<ScaryDinosaurEntity> made = helper.getLevel().getEntitiesOfClass(ScaryDinosaurEntity.class,
                AABB.ofSize(cow.position(), 8.0D, 8.0D, 8.0D), dinosaur -> dinosaur.getSourceEntityNbt().hasUUID("UUID")
                        && cow.getUUID().equals(dinosaur.getSourceEntityNbt().getUUID("UUID")));
        helper.assertTrue(cow.isRemoved() && made.size() == 1, "The cow did not become one dinosaur");
        made.getFirst().setNoAi(true);
        made.getFirst().setNoGravity(true);
        return made.getFirst();
    }
}
