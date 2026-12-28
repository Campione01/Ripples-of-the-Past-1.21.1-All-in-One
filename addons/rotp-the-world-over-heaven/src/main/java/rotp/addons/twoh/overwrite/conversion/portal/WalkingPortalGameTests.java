package rotp.addons.twoh.overwrite.conversion.portal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohOnlinePlayer;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm.Kind;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** A being that is a portal, one that walks or one that stands still: whom it takes along, what it withstands, and how it is itself again. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WalkingPortalGameTests {
    private static final String BATCH = "twohWalkingPortal";
    private static final Vec3 MIDDLE = new Vec3(2.5, 2, 2.5);
    /** Near enough to a single block's middle for a pig or a player to reach into it. */
    private static final double BESIDE = 0.7;

    private WalkingPortalGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void netherPortalTakesPlayersAfterTheGamesTimeAndCreaturesAtOnce(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity bearer = scene.being(EntityType.COW, MIDDLE);
        LivingEntity pig = scene.being(EntityType.PIG, MIDDLE.add(-BESIDE, 0, 0));
        var online = new TwohOnlinePlayer(helper, new BlockPos(2, 2, 2));
        ServerPlayer player = online.player();
        player.setPos(helper.absoluteVec(MIDDLE.add(BESIDE, 0, 0)));
        helper.onEachTick(online::tick);
        int wait = helper.getLevel().getGameRules().getInt(GameRules.RULE_PLAYERS_NETHER_PORTAL_DEFAULT_DELAY);
        scene.wear(bearer, Kind.NETHER, false);
        helper.startSequence()
                .thenExecuteAfter(5, () -> helper.assertTrue(scene.journeys(pig).equals(List.of(Level.NETHER)) && pig.isRemoved(),
                        "The creature in the portal did not go at once: " + scene.journeys(pig)))
                .thenExecuteAfter(wait - 10, () -> helper.assertTrue(scene.journeys(player).isEmpty(),
                        "A survival player went before the game's waiting time was over"))
                .thenExecuteAfter(20, () -> helper.assertTrue(player.level().dimension() == Level.NETHER
                                && player.level().getBlockState(player.blockPosition()).is(Blocks.NETHER_PORTAL),
                        "The player did not arrive in the exit the game makes, but in " + player.level().dimension().location()))
                .thenExecuteAfter(5, () -> helper.assertTrue(scene.journeys(player).size() == 1 && scene.journeys(pig).size() == 1
                        && scene.journeys(bearer).isEmpty(), "Somebody travelled twice, or the bearer took itself along"))
                .thenSucceed();
    }

    /** The end portal has its turn first; the nether portal would start its own waiting time anew every tick. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
    public static void twoPortalsAtOnceDoNotHoldEachOtherUp(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity end = scene.being(EntityType.COW, MIDDLE.add(0, 0, -BESIDE));
        LivingEntity nether = scene.being(EntityType.COW, MIDDLE.add(0, 0, BESIDE));
        var online = new TwohOnlinePlayer(helper, new BlockPos(2, 2, 2));
        ServerPlayer player = online.player();
        helper.onEachTick(online::tick);
        scene.wear(end, Kind.END, false);
        scene.wear(nether, Kind.NETHER, false);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(scene.journeys(player).equals(List.of(Level.END)) && player.level().dimension() == Level.END,
                    "Between two portals the player went " + scene.journeys(player));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void closedWhileItsBearerSneaksRidesOrIsRidden(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity bearer = scene.being(EntityType.COW, MIDDLE);
        LivingEntity pig = scene.being(EntityType.PIG, MIDDLE.add(BESIDE, 0, 0));
        bearer.setShiftKeyDown(true);
        scene.wear(bearer, Kind.END, false);
        Consumer<String> stays = state -> helper.assertTrue(scene.journeys(pig).isEmpty(), "Taken along while the bearer " + state);
        helper.startSequence()
                .thenExecuteAfter(4, () -> {
                    stays.accept("sneaked");
                    bearer.setShiftKeyDown(false);
                    helper.assertTrue(bearer.startRiding(scene.own(helper.spawn(EntityType.ARMOR_STAND, MIDDLE)), true), "Could not mount");
                })
                .thenExecuteAfter(4, () -> {
                    stays.accept("rode");
                    Entity vehicle = bearer.getVehicle();
                    bearer.stopRiding();
                    vehicle.discard();
                    bearer.setPos(helper.absoluteVec(MIDDLE));
                    helper.assertTrue(scene.being(EntityType.CHICKEN, MIDDLE).startRiding(bearer, true), "Could not be mounted");
                })
                .thenExecuteAfter(4, () -> {
                    stays.accept("was ridden");
                    bearer.getFirstPassenger().discard();
                })
                .thenExecuteAfter(4, () -> helper.assertTrue(scene.journeys(pig).equals(List.of(Level.END)),
                        "The open portal did not take the pig along: " + scene.journeys(pig)))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void takesNoStandNoPortalNobodyBehindAWallAndNothingItsBearerThrew(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity bearer = scene.being(EntityType.COW, MIDDLE);
        // Turned like this, a corner of the small end portal reaches through the wall beside it.
        bearer.setYRot(45);
        helper.setBlock(3, 2, 2, Blocks.STONE);
        LivingEntity walledOff = scene.being(EntityType.PIG, MIDDLE.add(2, 0, 0));
        LivingEntity forbidden = scene.being(EntityType.PIG, MIDDLE.add(0, 0, 1));
        LivingEntity otherPortal = scene.being(EntityType.COW, MIDDLE.add(-1, 0, 0));
        StandEntity stand = scene.stand(MIDDLE.add(-0.5, 0, -0.5));
        var thrown = scene.own(helper.spawnItem(Items.STICK, MIDDLE.add(0, 0.5, -1)));
        thrown.setNoGravity(true);
        thrown.setThrower(bearer);
        var lost = scene.own(helper.spawnItem(Items.STICK, MIDDLE.add(0.5, 0.5, -0.8)));
        lost.setNoGravity(true);
        Vec3 at = helper.absoluteVec(MIDDLE);
        var cloud = scene.own(new AreaEffectCloud(helper.getLevel(), at.x, at.y, at.z));
        cloud.setDuration(200);
        // The game clears the cell of the test beside this one when that is over, and a cloud of its usual size lies in it.
        cloud.setRadius(1);
        helper.getLevel().addFreshEntity(cloud);
        scene.forbid(forbidden);
        scene.wear(bearer, Kind.END, true);
        scene.wear(otherPortal, Kind.END, false);
        helper.runAfterDelay(8, () -> {
            PortalSpace space = PortalForms.of(bearer).space();
            for (Entity spared : List.of(walledOff, forbidden, otherPortal, stand, thrown, cloud)) {
                String who = spared.getType().toShortString() + " at " + helper.relativeVec(spared.position());
                helper.assertTrue(space.touches(bearer.position(), bearer.getYRot(), spared.getBoundingBox()), "Out of reach: " + who);
                helper.assertTrue(spared.isAlive() && spared.level() == helper.getLevel(), "Taken along: " + who);
            }
            helper.assertTrue(scene.journeys(forbidden).size() > 0, "Nobody was asked about the forbidden journey");
            helper.assertTrue(scene.journeys(lost).equals(List.of(Level.END)), "An open portal left a stranger's thing lying");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
    public static void pushesNobodyAndStopsNoShot(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity bearer = scene.being(EntityType.COW, MIDDLE);
        LivingEntity pig = scene.being(EntityType.PIG, MIDDLE.add(0.3, 0, 0));
        bearer.setShiftKeyDown(true);
        scene.wear(bearer, Kind.NETHER, false);
        // Over the pig and still through the cow: what stands in a shot's way counts 0.3 blocks larger than it is.
        Vec3 from = helper.absoluteVec(MIDDLE.add(-0.3, 1.3, -2));
        var arrow = scene.own(new Arrow(helper.getLevel(), from.x, from.y, from.z, Items.ARROW.getDefaultInstance(), null));
        arrow.setNoGravity(true);
        arrow.shoot(0, 0, 1, 1, 0);
        helper.getLevel().addFreshEntity(arrow);
        Vec3 bearerAt = bearer.position();
        Vec3 pigAt = pig.position();
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(bearer.position().distanceTo(bearerAt) < 0.01 && pig.position().distanceTo(pigAt) < 0.01,
                    "The portal pushed or was pushed: " + bearer.position().subtract(bearerAt) + ", " + pig.position().subtract(pigAt));
            helper.assertTrue(arrow.getZ() > bearer.getZ() + 1, "The shot did not fly through the portal: " + arrow.position().subtract(bearerAt));
            helper.succeed();
        });
    }

    /** In a batch of its own: the blast would reach the tests beside it. */
    @GameTest(template = "empty", batch = BATCH + "Blast", timeoutTicks = 40)
    public static void onlyWhatBreaksTheBlockEndsIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity nether = scene.being(EntityType.COW, MIDDLE.add(0, 0, -1));
        LivingEntity end = scene.being(EntityType.COW, MIDDLE.add(0, 0, 1));
        ServerPlayer igniter = new TwohOnlinePlayer(helper, new BlockPos(2, 2, -3)).player();
        igniter.setInvulnerable(true);
        scene.wear(nether, Kind.NETHER, true);
        scene.wear(end, Kind.END, true);
        var damage = helper.getLevel().damageSources();
        for (LivingEntity portal : List.of(nether, end)) {
            helper.assertTrue(!portal.hurt(damage.playerAttack(igniter), 100) && !portal.hurt(damage.lava(), 100)
                    && portal.getHealth() == portal.getMaxHealth(), "A hit or a fire hurt a block that nobody can dig");
        }
        List<LivingDeathEvent> deaths = new ArrayList<>();
        Consumer<LivingDeathEvent> watch = event -> {
            if (event.getEntity() == nether || event.getEntity() == end) deaths.add(event);
        };
        NeoForge.EVENT_BUS.addListener(watch);
        Vec3 endAt = end.position();
        Vec3 at = helper.absoluteVec(MIDDLE.add(1, 0, 0));
        var tnt = scene.own(new PrimedTnt(helper.getLevel(), at.x, at.y, at.z, igniter));
        tnt.setDeltaMovement(Vec3.ZERO);
        tnt.setFuse(1);
        helper.getLevel().addFreshEntity(tnt);
        helper.runAfterDelay(4, () -> {
            NeoForge.EVENT_BUS.unregister(watch);
            helper.assertTrue(tnt.isRemoved() && nether.isDeadOrDying() && deaths.size() == 1 && deaths.getFirst().getEntity() == nether
                            && deaths.getFirst().getSource().getEntity() == igniter && nether.getKillCredit() == igniter,
                    "The blast did not break the nether portal once and by its igniter: " + deaths.size() + " deaths");
            helper.assertTrue(end.isAlive() && end.getHealth() == end.getMaxHealth() && end.position().distanceTo(endAt) < 0.01,
                    "The blast hurt or threw the end portal");
            end.kill();
            helper.assertTrue(end.isDeadOrDying(), "The kill command did not end the end portal");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 80)
    public static void itselfAgainOnSafeGroundWithoutHarm(GameTestHelper helper) {
        var scene = new Scene(helper);
        for (Direction side : Direction.Plane.HORIZONTAL) helper.setBlock(new BlockPos(2, 2, 2).relative(side), Blocks.STONE);
        helper.setBlock(2, 2, 2, Blocks.LAVA);
        LivingEntity inLava = scene.being(EntityType.PIG, MIDDLE);
        LivingEntity falling = scene.being(EntityType.PIG, new Vec3(0.5, 40, 0.5));
        scene.wear(inLava, Kind.NETHER, false, 1);
        scene.wear(falling, Kind.NETHER, false, 1);
        helper.startSequence()
                .thenExecuteAfter(18, () -> helper.assertTrue(PortalForms.of(inLava) != null && inLava.isInLava(),
                        "Itself again before its time, or washed out of the lava"))
                .thenExecuteAfter(4, () -> helper.assertTrue(PortalForms.of(inLava) == null && PortalForms.of(falling) == null
                        && !falling.onGround(), "Not itself again when its time was over, or down too soon"))
                .thenExecuteAfter(30, () -> {
                    helper.assertTrue(inLava.isAlive() && !inLava.isInLava() && !inLava.isOnFire()
                                    && inLava.getHealth() == inLava.getMaxHealth(),
                            "Left in the lava at " + helper.relativeVec(inLava.position()) + " with " + inLava.getHealth());
                    helper.assertTrue(falling.onGround() && falling.getHealth() == falling.getMaxHealth(),
                            "A fall that began as a portal hurt: " + falling.getHealth());
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 160)
    public static void theFormStaysWithItsBearerUntilItsTimeIsOver(GameTestHelper helper) {
        var scene = new Scene(helper);
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        LivingEntity cow = scene.being(EntityType.COW, MIDDLE);
        scene.wear(cow, Kind.NETHER, true);
        PortalForm lasting = PortalForms.of(cow);
        var elsewhere = new DimensionTransition(nether, new Vec3(0.5, 100, 0.5), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING);
        Entity arrived = cow.changeDimension(elsewhere);
        helper.assertTrue(arrived != null && arrived != cow && lasting.equals(PortalForms.of(arrived)), "Another dimension took a creature's form");

        var online = new TwohOnlinePlayer(helper, new BlockPos(0, 2, 0));
        UUID record = scene.wear(online.player(), Kind.NETHER, true, 2);
        PortalForm his = PortalForms.of(online.player());
        online.logout();
        helper.assertTrue(his.equals(PortalForms.of(online.login())), "Leaving the world took a player's form");
        online.player().kill();
        helper.assertTrue(online.player().isDeadOrDying() && his.equals(PortalForms.of(online.respawn())), "A death took a player's form");
        helper.startSequence()
                .thenExecuteAfter(25, () -> {
                    helper.assertTrue(his.equals(PortalForms.of(online.player())) && scene.isOnRecord(record),
                            "Nobody can undo the form of a player who died with it");
                    online.logout();
                })
                .thenExecuteAfter(20, () -> helper.assertTrue(PortalForms.of(online.login()) != null, "Nothing left to end"))
                .thenWaitUntil(() -> helper.assertTrue(PortalForms.of(online.player()) == null && online.player().isAlive()
                        && !scene.isOnRecord(record), "A time that was over while the player was away did not end the form"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void itsAuthorUndoesItOnceAndWhoIsAwayIsWaitedFor(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity cow = scene.being(EntityType.COW, MIDDLE);
        UUID record = scene.wear(cow, Kind.END, false, 0);
        helper.assertTrue(!ConversionService.restore(new TwohMockPlayer(helper), record, () -> true).success()
                && PortalForms.of(cow) != null, "A stranger undid the form");
        helper.assertTrue(scene.undo(record).success() && PortalForms.of(cow) == null && !scene.isOnRecord(record)
                && !scene.undo(record).success(), "The undo did not end the form once and for all");
        var online = new TwohOnlinePlayer(helper, new BlockPos(0, 2, 0));
        UUID his = scene.wear(online.player(), Kind.NETHER, true, 0);
        online.logout();
        helper.assertTrue(scene.undo(his).waits(), "The form of somebody who is away was undone at once");
        helper.assertTrue(PortalForms.of(online.login()) != null, "Nothing left to undo");
        helper.succeedWhen(() -> helper.assertTrue(PortalForms.of(online.player()) == null && !scene.isOnRecord(his),
                "The undo forgot the player who was away"));
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void noPistonPushesIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity bearer = scene.being(EntityType.COW, MIDDLE);
        BlockPos piston = new BlockPos(1, 2, 2);
        UUID record = scene.wear(bearer, Kind.END, false, 0);
        helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(DirectionalBlock.FACING, Direction.EAST));
        helper.setBlock(0, 2, 2, Blocks.REDSTONE_BLOCK);
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertBlockProperty(piston, PistonBaseBlock.EXTENDED, false);
                    helper.assertTrue(scene.undo(record).success(), "No form to undo");
                    helper.setBlock(piston.above(), Blocks.STONE);
                })
                .thenExecuteAfter(5, () -> helper.assertBlockProperty(piston, PistonBaseBlock.EXTENDED, true))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theSignOfItsBearerStandsOverTheWholePortalOrNowhere(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity bearer = scene.being(EntityType.PIG, MIDDLE);
        scene.wear(bearer, Kind.NETHER, true);
        PortalForm portal = PortalForms.of(bearer);
        BlockPos ceiling = BlockPos.containing(MIDDLE).above(3);
        helper.setBlock(ceiling, Blocks.AIR);
        helper.assertValueEqual(portal.over(helper.getLevel(), bearer.position(), 0.25), bearer.position().add(0, 3.25, 0),
                "The place over a portal three blocks high");
        helper.setBlock(ceiling, Blocks.STONE);
        helper.assertTrue(portal.over(helper.getLevel(), bearer.position(), 0.25) == null, "It stands in the ceiling");
        helper.succeed();
    }

    /** No frame holds it, and nothing that changes beside it breaks it. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void oneThatStandsStillHoldsItsShapeAndTakesOthersAlong(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity bearer = scene.being(EntityType.COW, MIDDLE);
        UUID record = scene.standStill(bearer, Kind.NETHER);
        BlockPos feet = BlockPos.containing(MIDDLE);
        List<BlockPos> cells = blocks(helper, Kind.NETHER);
        helper.assertTrue(cells.size() == 6 && cells.contains(feet) && cells.contains(feet.above(2)), "No small portal at its feet: " + cells);
        for (BlockPos beside : List.of(feet.east(), feet.above(3), feet.below())) {
            helper.setBlock(beside, Blocks.STONE);
            helper.setBlock(beside, Blocks.AIR);
            helper.assertValueEqual(blocks(helper, Kind.NETHER), cells, "What is left after a change at " + beside);
        }
        helper.setBlock(feet.below(), Blocks.OBSIDIAN);
        LivingEntity pig = scene.being(EntityType.PIG, MIDDLE);
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(scene.journeys(pig).equals(List.of(Level.NETHER)), "It did not take the pig along: " + scene.journeys(pig));
            helper.assertTrue(scene.undo(record).success() && blocks(helper, Kind.NETHER).isEmpty(), "The undo left " + blocks(helper, Kind.NETHER));
            helper.assertTrue(helper.getLevel().getEntity(bearer.getUUID()) instanceof LivingEntity back && back.isAlive()
                    && back.position().distanceTo(helper.absoluteVec(MIDDLE)) < 1, "It is not back where it stood");
            helper.succeed();
        });
    }

    /** In a batch of its own: the blasts would reach the tests beside it. */
    @GameTest(template = "empty", batch = BATCH + "StillBlast", timeoutTicks = 40)
    public static void aBlastAtOneBlockEndsAStillNetherPortalAndNoBlastAnEndPortal(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity nether = scene.being(EntityType.COW, MIDDLE.add(0, 0, -2));
        LivingEntity end = scene.being(EntityType.COW, MIDDLE.add(0, 0, 1));
        ServerPlayer igniter = new TwohOnlinePlayer(helper, new BlockPos(2, 2, -3)).player();
        igniter.setInvulnerable(true);
        // Where an end portal around its feet would lie. There is room for one beside that.
        helper.setBlock(3, 2, 3, Blocks.STONE);
        scene.standStill(nether, Kind.NETHER);
        scene.standStill(end, Kind.END);
        helper.assertTrue(blocks(helper, Kind.NETHER).size() == 6 && blocks(helper, Kind.END).size() == 9, "Not two small portals");
        List<LivingDeathEvent> deaths = new ArrayList<>();
        Consumer<LivingDeathEvent> watch = event -> {
            if (List.of(nether.getUUID(), end.getUUID()).contains(event.getEntity().getUUID())) deaths.add(event);
        };
        NeoForge.EVENT_BUS.addListener(watch);
        // Over the top of one column, too weak to reach its foot.
        blast(igniter, helper.absoluteVec(MIDDLE.add(0, 3.2, -2)), 1);
        blast(igniter, helper.absoluteVec(MIDDLE.add(-1, 0.5, 1)), 4);
        NeoForge.EVENT_BUS.unregister(watch);
        helper.assertTrue(blocks(helper, Kind.NETHER).isEmpty() && blocks(helper, Kind.END).size() == 9,
                "Left are " + blocks(helper, Kind.NETHER) + " and " + blocks(helper, Kind.END));
        helper.assertTrue(deaths.size() == 1 && deaths.getFirst().getEntity().getUUID().equals(nether.getUUID())
                && deaths.getFirst().getSource().getEntity() == igniter, "The blast did not kill the nether portal once and by its igniter");
        helper.succeed();
    }

    private static void blast(ServerPlayer igniter, Vec3 at, float power) {
        igniter.serverLevel().explode(igniter, at.x, at.y, at.z, power, Level.ExplosionInteraction.TNT);
    }

    private static List<BlockPos> blocks(GameTestHelper helper, Kind kind) {
        return BlockPos.betweenClosedStream(0, 2, 0, 4, 5, 4).filter(pos -> helper.getBlockState(pos).is(kind.state().getBlock()))
                .map(BlockPos::immutable).toList();
    }

    /** A floor, everything the test puts on it, who turns it into portals, and the journeys the game was asked for. Nothing of it outlives the test. */
    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final TwohMockPlayer author;
        private final List<UUID> records = new ArrayList<>();
        private final List<UUID> own = new ArrayList<>();
        private final List<UUID> forbidden = new ArrayList<>();
        private final Map<UUID, List<ResourceKey<Level>>> journeys = new HashMap<>();
        private final Consumer<EntityTravelToDimensionEvent> travel = event -> {
            journeys.computeIfAbsent(event.getEntity().getUUID(), id -> new ArrayList<>()).add(event.getDimension());
            if (forbidden.contains(event.getEntity().getUUID())) event.setCanceled(true);
        };

        Scene(GameTestHelper helper) {
            this.helper = helper;
            for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 4, 1, 4)) helper.setBlock(pos, Blocks.OBSIDIAN);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, travel);
            helper.testInfo.addListener(this);
            author = new TwohMockPlayer(helper);
        }

        <E extends Mob> E being(EntityType<E> type, Vec3 local) {
            E being = own(helper.spawnWithNoFreeWill(type, local));
            TwohTestIsolation.of(helper).guard(being);
            return being;
        }

        <E extends Entity> E own(E entity) {
            own.add(entity.getUUID());
            return entity;
        }

        /** A Stand out beside a user who stands at this point. */
        StandEntity stand(Vec3 local) {
            var user = new TwohMockPlayer(helper);
            user.setPos(helper.absoluteVec(local));
            helper.getLevel().addNewPlayer(user);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(user);
            power.setStand(type);
            helper.assertTrue(type.summon(user, power), "Could not summon a Stand");
            return power.getSummonedStandEntity();
        }

        void wear(LivingEntity being, Kind kind, boolean patch) {
            wear(being, kind, patch, 0);
        }

        /** It is a small portal of the world's own blocks from now on. */
        UUID standStill(LivingEntity being, Kind kind) {
            var outcome = ConversionService.convert(author, being, ConversionResult.block(kind.state()),
                    new FormAnswers(0, false, false, true), 0, null, () -> true);
            helper.assertTrue(outcome.success() && being.isRemoved(), "Could not become a still portal: " + outcome.code());
            records.add(outcome.recordId());
            return outcome.recordId();
        }

        /** @param seconds 0 = until it is undone */
        UUID wear(LivingEntity being, Kind kind, boolean patch, int seconds) {
            var outcome = ConversionService.convert(author, being, ConversionResult.block(kind.state()),
                    new FormAnswers(seconds, true, false, patch), 0, null, () -> true);
            helper.assertTrue(outcome.success() && PortalForms.of(being) != null, "Could not become a portal: " + outcome.code());
            records.add(outcome.recordId());
            return outcome.recordId();
        }

        ConversionService.Outcome undo(UUID record) {
            return ConversionService.restore(author, record, () -> true);
        }

        boolean isOnRecord(UUID record) {
            return ConversionService.record(helper.getLevel().getServer(), record).filter(ConversionService.RecordView::active).isPresent();
        }

        void forbid(Entity traveller) {
            forbidden.add(traveller.getUUID());
        }

        List<ResourceKey<Level>> journeys(Entity traveller) {
            return journeys.getOrDefault(traveller.getUUID(), List.of());
        }

        private void close() {
            NeoForge.EVENT_BUS.unregister(travel);
            records.forEach(record -> ConversionService.restoreAsAdmin(helper.getLevel().getServer(), record));
            for (ServerLevel level : helper.getLevel().getServer().getAllLevels()) {
                for (UUID id : own) {
                    Entity left = level.getEntity(id);
                    if (left != null) left.discard();
                }
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
