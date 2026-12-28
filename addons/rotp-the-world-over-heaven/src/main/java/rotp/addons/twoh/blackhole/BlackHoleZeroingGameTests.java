package rotp.addons.twoh.blackhole;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohDarkZeroingGameTests;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/**
 * UC-D38: a Gold Experience Requiem return to zero removes what was born after its mark and only then posts the zeroing.
 * A hole opened after the mark must still end as ZEROED, and only an unpaid second may carry the unpaid cause.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleZeroingGameTests {
    private static final String GER = "geraddon";
    private static final Set<UUID> ZEROERS = new HashSet<>();

    static {
        WorldStateExemptions.register(TheWorldOverHeavenAddon.id("black_hole_zeroing_gametest"),
                entity -> ZEROERS.contains(entity.getUUID()));
    }

    private BlackHoleZeroingGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleGerAfterMark", timeoutTicks = 100)
    public static void gerZeroingEndsAHoleOpenedAfterTheMarkAsZeroed(GameTestHelper helper) {
        returnToZero(helper, false);
    }

    @GameTest(template = "empty", batch = "twohBlackHoleGerAtMark", timeoutTicks = 100)
    public static void gerZeroingEndsAHoleThatWasOpenAtTheMarkAsZeroed(GameTestHelper helper) {
        returnToZero(helper, true);
    }

    private static void returnToZero(GameTestHelper helper, boolean alreadyOpen) {
        var ger = Ger.start(helper);
        if (ger == null) {
            return;
        }
        var scene = new Scene(helper);
        scene.owner.setPos(ger.aim.add(-6, -scene.owner.getEyeHeight(), 0));
        if (alreadyOpen) scene.open(ger.aim, 2_000);
        TwohDarkZeroingGameTests.pressRequiem(helper, ger.zeroer, false);
        helper.startSequence()
                .thenWaitUntil(() -> TwohDarkZeroingGameTests.assertRunning(helper, ger.zeroer, true))
                .thenExecuteAfter(10, () -> {
                    if (!alreadyOpen) scene.open(ger.aim, 2_000);
                    helper.assertTrue(scene.active() && !scene.hole.isRemoved(), "The hole ended before the second use");
                    TwohMockPlayer.holdParts(ger.zeroer, 1);
                    TwohDarkZeroingGameTests.pressRequiem(helper, ger.zeroer, true);
                })
                .thenWaitUntil(() -> TwohDarkZeroingGameTests.assertRunning(helper, ger.zeroer, false))
                .thenExecute(() -> {
                    helper.assertTrue(ger.power.getAbilityCooldown("ger_return_to_zero") > 0, "The rewind did not commit");
                    helper.assertTrue(scene.hole.isRemoved(), "The zeroed hole is still in the level");
                    helper.assertValueEqual(scene.endKinds(), List.of("ZEROED"), "End of the hole");
                    helper.assertTrue(!scene.active(), "The zeroed hole is still a running process");
                })
                .thenExecuteAfter(3, () -> helper.assertValueEqual(scene.endKinds(), List.of("ZEROED"),
                        "End of the zeroed hole after the tick"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleZeroingLeft")
    public static void zeroingEventInTheTickTheHoleLeftEndsItAsZeroed(GameTestHelper helper) {
        var scene = new Scene(helper);
        var hole = scene.open(centre(helper), 2_000);
        hole.remove(Entity.RemovalReason.DISCARDED);
        scene.zeroingEvent(around(hole));
        helper.assertValueEqual(scene.endKinds(), List.of("ZEROED"), "End of a hole removed before its zeroing");
        helper.assertTrue(!scene.active(), "The zeroed hole is still a running process");
        helper.runAfterDelay(3, () -> {
            helper.assertValueEqual(scene.endKinds(), List.of("ZEROED"), "End of the zeroed hole after the tick");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleZeroingLive")
    public static void zeroingEventStillEndsAHoleThatIsAliveAsZeroed(GameTestHelper helper) {
        var scene = new Scene(helper);
        var hole = scene.open(centre(helper), 2_000);
        // With no more of the Corpse than its owner he can only end a hole that has hold of him.
        TwohMockPlayer.holdParts(scene.zeroer(), 0);
        scene.zeroer().setPos(hole.position().add(200, 0, 0));
        scene.zeroingEvent(around(hole));
        helper.assertTrue(!hole.isRemoved() && scene.active(), "A hole far away from him was zeroed by somebody with no more parts");
        scene.zeroer().setPos(hole.position().add(2, 0, 0));
        scene.zeroingEvent(around(hole));
        helper.assertTrue(hole.isRemoved() && !scene.active(), "The zeroing left the hole running");
        helper.assertValueEqual(scene.endKinds(), List.of("ZEROED"), "End of a live hole");
        helper.runAfterDelay(3, () -> {
            helper.assertValueEqual(scene.endKinds(), List.of("ZEROED"), "End of the zeroed hole after the tick");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleZeroingHeld")
    public static void aHoleThatLeftWaitsForTheEndOfTheTickAndThenDissipatesSilently(GameTestHelper helper) {
        var scene = new Scene(helper);
        var hole = scene.open(centre(helper), 2_000);
        hole.remove(Entity.RemovalReason.DISCARDED);
        helper.assertTrue(scene.endKinds().isEmpty() && scene.active(),
                "The hole ended in the tick it left, before a zeroing of that tick could claim it");
        var elsewhere = AABB.ofSize(hole.position().add(64, 0, 0), 2, 2, 2);
        helper.assertTrue(BlackHoleRuntime.zeroInRegion(scene.level, elsewhere, scene.zeroer()).isEmpty() && scene.active(),
                "A zeroing that does not cover the hole claimed it");
        helper.runAfterDelay(2, () -> {
            helper.assertValueEqual(scene.endKinds(), List.of("FIZZLE"), "End of a hole nobody zeroed");
            helper.assertValueEqual(scene.endCodes(), List.of(""), "Cause of a dissipation that was not unpaid");
            helper.assertTrue(!scene.active(), "The dissipated hole is still a running process");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleZeroingAuthor")
    public static void zeroingReportsTheCasterOfAHoleThatLeftInTheSameTick(GameTestHelper helper) {
        var scene = new Scene(helper);
        var hole = scene.open(centre(helper), 2_000);
        hole.remove(Entity.RemovalReason.DISCARDED);
        var authors = BlackHoleRuntime.zeroInRegion(scene.level, around(hole), scene.zeroer());
        helper.assertValueEqual(authors, Set.of(scene.owner.getUUID()), "Authors whose released skill was zeroed");
        helper.assertValueEqual(scene.endKinds(), List.of("ZEROED"), "End of the claimed hole");
        helper.assertTrue(BlackHoleRuntime.zeroInRegion(scene.level, around(hole), scene.zeroer()).isEmpty(),
                "The same hole was claimed by a second zeroing");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleZeroingUnpaid")
    public static void onlyAnUnpaidSecondEndsTheHoleWithTheUnpaidCause(GameTestHelper helper) {
        var scene = new Scene(helper);
        // exactly the opening price: the first second finds nothing left to pay with
        var hole = scene.open(centre(helper), TwohConfig.value(TwohConfig.BLACK_HOLE_OPEN_SOULS));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!scene.endKinds().isEmpty(), "Unpaid upkeep did not end the hole"))
                .thenExecute(() -> {
                    helper.assertValueEqual(scene.endKinds(), List.of("FIZZLE"), "End of an unpaid hole");
                    helper.assertValueEqual(scene.endCodes(), List.of("UNPAID"), "Cause of the unpaid end");
                    helper.assertTrue(hole.isRemoved() && !scene.active(), "The unpaid hole is still running");
                })
                .thenSucceed();
    }

    /**
     * A block and a thing that a hole has taken stand in no list, only in the journal under its owner's name. With as many parts
     * as the owner nothing begins; with more, both are there again.
     */
    @GameTest(template = "empty", batch = "twohBlackHoleZeroingTaken", timeoutTicks = 100)
    public static void whatAHoleHasTakenComesBackToSomebodyWithMoreParts(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = scene.level;
        var centre = centre(helper);
        var block = BlockPos.containing(centre).east();
        level.setBlockAndUpdate(block, Blocks.DIRT.defaultBlockState());
        var thing = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(Items.EMERALD), 0, 0, 0);
        thing.setNoGravity(true);
        level.addFreshEntity(thing);
        var zeroer = scene.zeroer();
        level.addNewPlayer(zeroer);
        var opened = WorldHistory.openWholeWorld(level.getServer(), WholeWorldRequest.of(
                ResourceLocation.fromNamespaceAndPath(GER, "return_to_zero"), zeroer.getUUID(),
                new WholeWorldRequest.Square(level.dimension(), new ChunkPos(block), 1)));
        helper.assertTrue(opened.opened(), "The history was refused: " + opened.refusal());
        var session = opened.session();
        scene.atEnd = () -> {
            session.close();
            if (level.getEntity(thing.getUUID()) instanceof ItemEntity left) left.discard();
            level.setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
        };
        var parts = new int[1];
        var applied = new RewindTransaction[1];
        Runnable press = () -> helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
            TwohMockPlayer.holdParts(zeroer, parts[0]);
            if (!ZeroingStartEvent.post(zeroer, level, new AABB(block).inflate(16), session.markGameTime())) return;
            applied[0] = session.prepareRewind(RewindRequest.by(zeroer.getUUID()).respectingTimeImmunities()
                    .leaving(zeroer.getUUID(), scene.owner.getUUID()));
            applied[0].run();
        }), "The press was not taken");
        helper.startSequence()
                .thenExecuteAfter(2, () -> scene.open(centre, 2_000))
                .thenWaitUntil(() -> helper.assertTrue(thing.isRemoved() && level.getBlockState(block).isAir(),
                        "The hole has not taken both"))
                .thenExecute(() -> {
                    BlackHoleRuntime.zero(scene.hole);
                    press.run();
                })
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(applied[0] == null && level.getBlockState(block).isAir()
                            && level.getEntity(thing.getUUID()) == null, "It begins with as many parts as the hole's owner");
                    parts[0] = 1;
                    press.run();
                })
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(applied[0] != null && applied[0].committed(), "It does not begin with more parts, or it failed");
                    helper.assertTrue(level.getBlockState(block).is(Blocks.DIRT), "The block is not back");
                    helper.assertTrue(level.getEntity(thing.getUUID()) instanceof ItemEntity back && back.getItem().is(Items.EMERALD),
                            "The thing is not back");
                })
                .thenSucceed();
    }

    private static Vec3 centre(GameTestHelper helper) {
        return helper.absoluteVec(new Vec3(1.5, 5, 1.5));
    }

    private static AABB around(BlackHoleEntity hole) {
        return AABB.ofSize(hole.position(), 2, 2, 2);
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final TwohMockPlayer owner;
        private final List<BlackHoleFxPayload> cues = new ArrayList<>();
        private BlackHoleEntity hole;
        private TwohMockPlayer zeroer;
        private Runnable atEnd = () -> {};

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            owner = new TwohMockPlayer(helper);
            owner.connection = new ServerGamePacketListenerImpl(owner.server, owner.connection.getConnection(), owner,
                    CommonListenerCookie.createInitial(owner.getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof BlackHoleFxPayload cue) {
                        cues.add(cue);
                    }
                }
            };
            helper.testInfo.addListener(this);
        }

        private BlackHoleEntity open(Vec3 centre, long souls) {
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(owner);
            power.setStand(type);
            helper.assertTrue(type.summon(owner, power), "Could not summon TWOH");
            TwohSoulEnergy.set(owner, souls);
            var refusal = BlackHoleRuntime.open(owner, power.getSummonedStandEntity(),
                    new BlackHoleAim.Target(centre, false, 2), 0);
            helper.assertTrue(refusal == null, "Could not open the hole: " + refusal);
            int holeId = cues.stream().filter(cue -> cue.phase().equals("OPEN")).findFirst()
                    .orElseThrow(() -> new IllegalStateException("The hole published no OPEN")).holeId();
            helper.assertTrue(level.getEntity(holeId) instanceof BlackHoleEntity, "OPEN did not name a live hole");
            hole = (BlackHoleEntity) level.getEntity(holeId);
            return hole;
        }

        /** Somebody with a part of the Corpse more than the hole's owner. */
        private TwohMockPlayer zeroer() {
            if (zeroer == null) {
                zeroer = new TwohMockPlayer(helper);
                PowerClass.STAND.attachGet(zeroer).setStand(TheWorldOverHeavenAddon.TWOH.get());
                TwohMockPlayer.holdParts(zeroer, 1);
                ZEROERS.add(zeroer.getUUID());
            }
            return zeroer;
        }

        private void zeroingEvent(AABB region) {
            ZeroingEvent.post(zeroer(), level, region, false);
        }

        private boolean active() {
            return BlackHoleRuntime.processId(owner) >= 0;
        }

        private List<String> endKinds() {
            return cues.stream().filter(cue -> cue.phase().equals("END")).map(BlackHoleFxPayload::endKind).toList();
        }

        private List<String> endCodes() {
            return cues.stream().filter(cue -> cue.phase().equals("END")).map(BlackHoleFxPayload::code).toList();
        }

        private void close() {
            atEnd.run();
            if (hole != null) {
                BlackHoleRuntime.zero(hole);
            }
            if (zeroer != null) {
                ZEROERS.remove(zeroer.getUUID());
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }

    /** A Requiem user standing beside the hole. */
    private static final class Ger {
        private final TwohMockPlayer zeroer;
        private final StandPower power;
        private final Vec3 aim;

        private Ger(GameTestHelper helper) {
            zeroer = new TwohMockPlayer(helper);
            power = PowerClass.STAND.attachGet(zeroer);
            // The hole and the zeroer stay inside one marked chunk.
            BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(anchor);
            aim = Vec3.atCenterOf(new BlockPos(chunk.getMinBlockX() + 8, anchor.getY() + 9, chunk.getMinBlockZ() + 8));
            zeroer.setPos(aim.add(0, -1, 6));
            helper.getLevel().addNewPlayer(zeroer);
            TwohMockPlayer.holdParts(zeroer, 1);
        }

        private static Ger start(GameTestHelper helper) {
            if (!ModList.get().isLoaded(GER)) {
                helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requireGer"),
                        "The native zeroing fixture requires geraddon");
                helper.succeed();
                return null;
            }
            var ger = new Ger(helper);
            var type = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath(GER, "ger_stand"));
            helper.assertTrue(type != null, "The GER stand is missing from the native fixture");
            ger.power.setStand(type);
            ger.power.skipProgression();
            helper.assertTrue(type.summon(ger.zeroer, ger.power) && WorldStateExemptions.isExempt(ger.zeroer),
                    "The native GER user could not zero TWOH skills");
            ger.power.setStamina(ger.power.getMaxStamina());
            return ger;
        }
    }
}
