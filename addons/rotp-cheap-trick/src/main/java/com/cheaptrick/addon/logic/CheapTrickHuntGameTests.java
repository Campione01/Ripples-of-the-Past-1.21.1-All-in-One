package com.cheaptrick.addon.logic;

import static com.cheaptrick.addon.logic.CheapTrickAnswersGameTests.stand;
import static com.cheaptrick.addon.logic.CheapTrickDamageGameTests.striker;
import static com.cheaptrick.addon.logic.CheapTrickGameTests.guarded;
import static com.cheaptrick.addon.logic.CheapTrickGameTests.profile;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.data.CheapTrickData.Loose;
import com.cheaptrick.addon.data.CheapTrickData.Place;
import com.cheaptrick.addon.logic.CheapTrickGameTests.Scene;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.EraseKind;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Whose look counts, and Cheap Trick between two backs. */
@GameTestHolder(CheapTrickAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CheapTrickHuntGameTests {
    private CheapTrickHuntGameTests() {}

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_flight")
    public static void itFliesToTheOneWhoLookedThroughAWallAndPastSomebodyNearer(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Vec3 start = parted(scene, "Flight", -10);
            ServerPlayer observer = scene.players().get(1);
            Mob nearer = scene.mob(EntityType.VILLAGER, 3);
            BlockPos wall = BlockPos.containing(scene.origin.add(0, 1, -5));
            scene.level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            try {
                scene.fly(10);
                double flown = scene.body().position().distanceTo(start);
                helper.assertTrue(Math.abs(flown - 5) < 0.01, "In 10 ticks it flew " + flown + " blocks, not 5");
                scene.fly(20);
                helper.assertTrue(scene.data.isCarrier(observer.getUUID()) && scene.data.getTransfers() == 1
                        && observer.getHealth() == observer.getMaxHealth() && !CheapTrickManager.isCarrier(nearer),
                        "It did not reach the one who looked: " + scene.data.loose());
                helper.assertTrue(observer.getData(CheapTrickAddon.RIDER) > CheapTrickManager.now(scene.server),
                        "Its new carrier has no protection");
                scene.tick();
                helper.assertTrue(scene.body().host() == observer, "The body is not on the new back");
            }
            finally {
                scene.level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_flight_killed")
    public static void struckDeadOnTheWayItIsGoneAndNobodyElseIsHurt(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            parted(scene, "Intercept", -10);
            ServerPlayer observer = scene.players().get(1);
            scene.fly(4);
            striker(scene, 30).doHurtTarget(scene.body());
            scene.tick();
            helper.assertTrue(!scene.data.exists() && observer.getHealth() == observer.getMaxHealth(),
                    "Struck on the way it is not gone, or somebody paid for it: " + scene.data.loose());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_flight_lost")
    public static void whoeverLookedAndGotAwayStaysItsOnlyPrey(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            parted(scene, "Lost", -10);
            ServerPlayer observer = scene.players().get(1);
            ServerPlayer stranger = scene.player(profile("CTStranger"), 5);
            scene.fly(4);
            observer.setPos(scene.origin.add(0, 0, -34));
            scene.fly(1);
            helper.assertTrue(scene.data.loose().chase() != null, "It gave up somebody who is less than 24 blocks farther than at first");
            observer.setPos(scene.origin.add(0, 45, 0));
            scene.fly(1);
            helper.assertTrue(scene.data.loose().chase() == null, "It follows somebody who has got away");
            Vec3 there = scene.body().position();
            scene.fly(100);
            helper.assertTrue(scene.body().position().equals(there) && !CheapTrickManager.isCarrier(stranger),
                    "It did not leave the one who shook it off in peace, or went for a stranger");

            // Half a minute later, in sight and within 48 blocks.
            calm(scene, scene.data.loose().calmUntil() - CheapTrickHunt.SHAKEN_OFF_TICKS);
            scene.fly(140);
            helper.assertTrue(scene.data.isCarrier(observer.getUUID()), "It did not go after its prey again: " + scene.data.loose());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_hunt")
    public static void tornOffItHuntsItsHostAloneAndOnlyInSight(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer host = scene.player(profile("CTTorn"), 20);
            ServerPlayer stranger = scene.player(profile("CTTornStranger"), -2);
            stranger.lookAt(EntityAnchorArgument.Anchor.EYES, scene.origin);
            long now = CheapTrickManager.now(scene.server);
            Place at = new Place(scene.level.dimension(), scene.origin);
            scene.data.setLoose(CheapTrickHunt.tornFrom(at, host, null, now));
            helper.assertTrue(scene.data.loose().calmUntil() == now + 100, "The host has no five seconds of peace");
            scene.fly(40);
            helper.assertTrue(scene.data.loose().chase() == null, "It went for its host within the five seconds");

            BlockPos wall = BlockPos.containing(scene.origin.add(0, 1, 10));
            fill(scene, wall, Blocks.STONE);
            try {
                calm(scene, now);
                scene.fly(40);
                helper.assertTrue(scene.data.loose().chase() == null, "It saw its host through a wall");
                fill(scene, wall, Blocks.GLASS);
                scene.fly(20);
                helper.assertTrue(scene.data.loose().chase() != null, "It did not see its host through glass");
                scene.fly(60);
            }
            finally {
                fill(scene, wall, Blocks.AIR);
            }
            helper.assertTrue(scene.data.isCarrier(host.getUUID()) && host.getHealth() == host.getMaxHealth()
                    && scene.data.getTransfers() == 0 && scene.saidTo(host).isEmpty(),
                    "It is not back on its host, or that hurt, counted or was announced");

            scene.data.setLoose(CheapTrickHunt.tornFrom(at, host, null, now - 100));
            host.setPos(scene.origin.add(0, 0, 50));
            scene.fly(40);
            helper.assertTrue(scene.data.loose().chase() == null, "It saw its host 50 blocks away");
            host.setPos(scene.origin.add(0, 0, 46));
            scene.fly(20);
            helper.assertTrue(scene.data.loose().chase() != null, "It did not see its host 46 blocks away");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_hunt_home")
    public static void sentSomewhereItFliesThereFirst(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer host = scene.player(profile("CTHome"), 3);
            long now = CheapTrickManager.now(scene.server);
            Place at = new Place(scene.level.dimension(), scene.origin);
            Place home = new Place(scene.level.dimension(), scene.origin.add(8, 2, 0));
            scene.data.setLoose(CheapTrickHunt.tornFrom(at, host, home, now));
            scene.fly(15);
            helper.assertTrue(scene.data.loose().goal() != null, "setup: it is there already");
            scene.fly(5);
            helper.assertTrue(scene.data.loose() != null && scene.body().position().equals(home.at()) && scene.data.loose().goal() == null,
                    "It did not fly home first: " + scene.data.loose());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_forgotten")
    public static void withNobodyToGoToItVanishesAsAHostileCreatureDoes(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer host = scene.player(profile("CTForgets"), 20);
            Place at = new Place(scene.level.dimension(), scene.origin);
            scene.data.setLoose(CheapTrickHunt.tornFrom(at, host, null, CheapTrickManager.now(scene.server)));
            calm(scene, Long.MAX_VALUE);
            scene.tick();
            scene.body().setNoActionTime(CheapTrickHunt.IDLE_TICKS);
            scene.fly(5000);
            helper.assertTrue(scene.data.exists() && scene.body().getNoActionTime() == 0, "It vanished within 32 blocks of a player");

            host.setPos(scene.origin.add(0, 0, 100));
            scene.fly(CheapTrickHunt.IDLE_TICKS);
            helper.assertTrue(scene.data.exists(), "It vanished 100 blocks from a player before it was idle for 600 ticks");
            // One in 800 a tick: it outlives 20,000 of them once in 70 thousand million times.
            scene.fly(20_000);
            helper.assertTrue(!scene.data.exists(), "Idle for long and 100 blocks from every player it does not vanish");

            scene.data.setLoose(CheapTrickHunt.tornFrom(at, host, null, CheapTrickManager.now(scene.server)));
            scene.fly(5);
            helper.assertTrue(scene.data.exists(), "setup: it is gone already");
            host.setPos(scene.origin.add(0, 0, 130));
            scene.fly(1);
            helper.assertTrue(!scene.data.exists(), "More than 128 blocks from every player it did not vanish: "
                    + scene.level.players());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_eyes")
    public static void aSteeredStandSeesForItsUserAndNeverItsUsersOwnBack(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTEyesCarrier"), 0);
            ServerPlayer friend = scene.player(profile("CTEyesFriend"), 9);
            stand(carrier, ModStands.STAR_PLATINUM.get());
            stand(friend, ModStands.THE_WORLD.get());
            CheapTrickManager.assign(scene.server, carrier);
            CheapTrickManager.protect(scene.server, carrier, 0);
            scene.tick();

            StandEntity own = behind(scene, carrier);
            own.setManuallyControlled(true);
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(CheapTrickManager.isCarrier(carrier), "The carrier's own Stand betrayed their back");
            own.setPos(scene.origin.add(5, 0, 0));

            StandEntity others = behind(scene, friend);
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(CheapTrickManager.isCarrier(carrier), "A Stand that nobody steers saw the back");

            // The friend's body behind the back, their eyes elsewhere.
            others.setManuallyControlled(true);
            others.setPos(scene.origin.add(-6, 0, 0));
            friend.setPos(scene.origin.add(0, 0, -4));
            friend.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(CheapTrickManager.isCarrier(carrier), "Whoever steers a Stand saw the back from their own body");

            friend.setPos(scene.origin.add(0, 0, 9));
            behind(scene, friend);
            ServerEvents.checkGaze(scene.server, carrier);
            helper.assertTrue(!carrier.isAlive() && scene.data.loose().prey().equals(friend.getUUID()),
                    "A look through somebody else's steered Stand did not count as that user's");
            scene.fly(40);
            helper.assertTrue(scene.data.isCarrier(friend.getUUID()), "It did not fly to the user's own body");
        }
        helper.succeed();
    }

    /** The user's Stand, four blocks behind the first player, looking at the back. */
    private static StandEntity behind(Scene scene, ServerPlayer user) {
        StandEntity stand = StandPower.get(user).getSummonedStandEntity();
        stand.setPos(scene.origin.add(0, 0, -4));
        stand.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
        return stand;
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_stop_back", timeoutTicks = 100)
    public static void inStoppedTimeNobodySeesTheBack(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer carrier = scene.player(profile("CTStopCarrier"), 0);
        ServerPlayer observer = scene.player(profile("CTStopObserver"), -6);
        observer.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
        CheapTrickManager.assign(scene.server, carrier);
        CheapTrickManager.protect(scene.server, carrier, 0);
        var stop = stopTime(scene);
        helper.runAfterDelay(20, () -> guarded(scene::close, () -> {
            helper.assertTrue(stop.isActive(), "setup: time goes on already");
            helper.assertTrue(CheapTrickManager.isCarrier(carrier) && carrier.isAlive(), "A look in stopped time counted");
            stop.release();
        }));
        helper.runAfterDelay(60, () -> guarded(scene::close, () -> {
            helper.assertTrue(!carrier.isAlive() && scene.data.isCarrier(observer.getUUID()),
                    "Whoever still looks when time goes on was not locked on");
            scene.close();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_stop_flight", timeoutTicks = 100)
    public static void inStoppedTimeItHangsInItsFlight(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        parted(scene, "StopFlight", -14);
        ServerPlayer observer = scene.players().get(1);
        var stop = stopTime(scene);
        Vec3[] there = new Vec3[1];
        helper.runAfterDelay(2, () -> guarded(scene::close, () -> there[0] = scene.body().position()));
        helper.runAfterDelay(20, () -> guarded(scene::close, () -> {
            helper.assertTrue(stop.isActive(), "setup: time goes on already");
            helper.assertTrue(scene.body().position().equals(there[0]), "It flew on in stopped time");
            stop.release();
        }));
        helper.runAfterDelay(70, () -> guarded(scene::close, () -> {
            helper.assertTrue(scene.data.isCarrier(observer.getUUID()), "It did not fly on when time did: " + scene.data.loose());
            scene.close();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_erase", timeoutTicks = 300)
    public static void whileTimeIsErasedItHangsInItsFlight(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer[] eraser = new ServerPlayer[1];
        Vec3[] there = new Vec3[1];
        helper.onEachTick(() -> {
            if (eraser[0] != null && !eraser[0].isRemoved()) {
                eraser[0].doTick();
            }
        });
        guarded(scene::close, () -> {
            parted(scene, "Erase", -14);
            eraser[0] = scene.player(profile("CTEraser"), 6);
            stand(eraser[0], KingCrimsonAddon.KING_CRIMSON.get());
            helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(eraser[0], EraseKind.LAST_CHANCE), "setup: no erase");
        });
        ServerPlayer observer = scene.players().get(1);
        helper.runAfterDelay(4, () -> guarded(scene::close, () -> there[0] = scene.body().position()));
        helper.runAfterDelay(30, () -> guarded(scene::close, () -> {
            helper.assertTrue(KingCrimsonTemporalStateService.isErasing(eraser[0]), "setup: the erase is over already");
            helper.assertTrue(scene.body().position().equals(there[0]), "It flew on through erased time");
        }));
        helper.runAfterDelay(200, () -> guarded(scene::close, () -> {
            helper.assertTrue(!KingCrimsonTemporalStateService.isErasing(eraser[0]) && scene.data.isCarrier(observer.getUUID()),
                    "It did not fly on after the erase: " + scene.data.loose());
            scene.close();
            helper.succeed();
        }));
    }

    /** The first player's back was just seen by the second, who stands so far behind them. Returns where it left. */
    static Vec3 parted(Scene scene, String name, double behind) {
        ServerPlayer carrier = scene.player(profile("CT" + name + "A"), 0);
        ServerPlayer observer = scene.player(profile("CT" + name + "B"), behind);
        CheapTrickManager.assign(scene.server, carrier);
        CheapTrickManager.protect(scene.server, carrier, 0);
        scene.tick();
        observer.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
        ServerEvents.checkGaze(scene.server, carrier);
        scene.helper.assertTrue(!carrier.isAlive() && scene.data.loose() != null && scene.data.getTransfers() == 0,
                "The look did not part it from its carrier");
        return scene.data.loose().place().at();
    }

    /** From now on it looks for its prey again. */
    private static void calm(Scene scene, long until) {
        Loose loose = scene.data.loose();
        scene.data.setLoose(new Loose(loose.place(), loose.health(), loose.prey(), loose.chase(), loose.goal(), until));
    }

    /** A wall of three by three blocks. */
    private static void fill(Scene scene, BlockPos middle, Block block) {
        BlockPos.betweenClosed(middle.offset(-1, -1, 0), middle.offset(1, 1, 0))
                .forEach(pos -> scene.level.setBlockAndUpdate(pos, block.defaultBlockState()));
    }

    private static GameTestTimeStops.Held stopTime(Scene scene) {
        return GameTestTimeStops.hold(scene.helper, new ChunkPos(BlockPos.containing(scene.origin)), 3, 200);
    }
}
