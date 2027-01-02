package rotp.addons.twoh.blackhole;

import java.io.IOException;
import java.util.ArrayList;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.TwohRealm;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.bus.api.EventPriority;
import java.util.Map;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.StandProofGameTests;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.api.BlackHoleEvent;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.TwohRealmGameTests;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.addons.twoh.overwrite.OverwriteTuning;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.network.s2c.MotionImpulsePayload;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModGamerules;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleRuntimeGameTests {
    // The test clock also runs while the cold Heaven chunks are being prepared.
    private static final int REALM_ARRIVAL_TICKS = 2_000;

    // apart from those of GameTestTimeStops
    private static final int STOP_ID = -8_500_000;

    private BlackHoleRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleLifetime")
    public static void collapsePublishesImmediateCueAndBurstsOnTheFourthTick(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        var hole = open(helper, owner, centre, 2_000);
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 1_870L, "Opening debit exactly once");
        helper.assertTrue(owner.phase("OPEN").payload().clamped() && hole.position().equals(centre),
                "OPEN lost the server placement or clamp flag");
        helper.assertTrue(BlackHoleRuntime.processId(owner) > Integer.MAX_VALUE,
                "Black hole process ID overlaps time-stop IDs");
        var level = helper.getLevel();
        BlockPos burstBlock = BlockPos.containing(centre.add(0, 0, 2));
        var originalBlock = level.getBlockState(burstBlock);
        level.setBlockAndUpdate(burstBlock, Blocks.STONE.defaultBlockState());
        owner.atCleanup(() -> level.setBlockAndUpdate(burstBlock, originalBlock));
        helper.assertTrue(BlackHoleRuntime.collapse(owner) && BlackHoleRuntime.collapse(owner) && hole.ending(),
                "End command did not enter collapse");
        long collapseTime = helper.getLevel().getGameTime();
        helper.assertValueEqual(owner.phase("COLLAPSE").tick(), collapseTime, "Immediate collapse cue");
        helper.assertValueEqual(owner.packets.size(), 2, "Repeated end command generated another cue");

        var victim = EntityType.COW.create(level);
        victim.setPos(centre.add(4, 0, 0));
        victim.setNoGravity(true);
        level.addFreshEntity(victim);
        List<Float> damage = new ArrayList<>();
        Consumer<LivingIncomingDamageEvent> checkBurst = event -> {
            if (event.getEntity() == victim && event.getSource().getDirectEntity() == hole
                    && event.getSource().is(DamageTypeTags.IS_EXPLOSION) && event.getSource().getEntity() == owner) {
                damage.add(event.getAmount());
            }
        };
        NeoForge.EVENT_BUS.addListener(checkBurst);
        owner.atCleanup(() -> {
            NeoForge.EVENT_BUS.unregister(checkBurst);
            if (!victim.isRemoved()) victim.discard();
        });
        helper.runAfterDelay(3, () -> helper.assertTrue(damage.isEmpty() && !hole.isRemoved(),
                "Damage or entity removal occurred during the collapse lead-in"));
        helper.runAfterDelay(5, () -> {
            var end = owner.phase("END");
            helper.assertValueEqual(end.tick(), collapseTime + 4, "Burst tick");
            helper.assertValueEqual(end.payload().endKind(), "BURST", "End reason");
            helper.assertValueEqual(end.payload().holeId(), hole.getId(), "End packet entity ID");
            helper.assertValueEqual(damage, List.of(30.0F), "Explosion-tagged damage attributed to the caster");
            helper.assertTrue(level.getBlockState(burstBlock).is(Blocks.STONE), "The burst broke a nearby block");
            helper.assertTrue(hole.isRemoved() && BlackHoleRuntime.processId(owner) < 0,
                    "Completed hole still has a process");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleLifetime")
    public static void zeroCancelsAnInProgressCollapse(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        var hole = open(helper, owner, centre, 2_000);
        helper.assertTrue(BlackHoleRuntime.collapse(owner) && BlackHoleRuntime.zero(hole),
                "Zeroing failed during collapse");
        helper.assertTrue(hole.isRemoved() && !BlackHoleRuntime.zero(hole) && BlackHoleRuntime.processId(owner) < 0,
                "Zeroed process remained active");
        helper.runAfterDelay(5, () -> {
            var ends = owner.packets.stream().map(PacketAt::payload).filter(p -> p.phase().equals("END")).toList();
            helper.assertTrue(ends.size() == 1 && ends.getFirst().endKind().equals("ZEROED"),
                    "Zero was merged with fizzle or allowed a later burst");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleSwallow")
    public static void swallowPreservesTaggedItemsAndOrdinaryPlayerTosses(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        Vec3 centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        var level = helper.getLevel();
        StandProofGameTests.withProtectedItem(item -> {
            var protectedDrop = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(item));
            var ordinaryDrop = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(Items.COBBLESTONE));
            var playerDrop = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(Items.CARROT));
            var deathDrop = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(Items.WHEAT));
            Vec3 pullPosition = centre.add(3, 0, 0);
            var protectedOutside = new ItemEntity(level, pullPosition.x, pullPosition.y, pullPosition.z, new ItemStack(item));
            level.addFreshEntity(protectedOutside);
            level.addFreshEntity(protectedDrop);
            level.addFreshEntity(ordinaryDrop);
            level.addFreshEntity(playerDrop);
            level.addFreshEntity(deathDrop);
            NeoForge.EVENT_BUS.post(new ItemTossEvent(playerDrop, owner));
            NeoForge.EVENT_BUS.post(new LivingDropsEvent(owner, level.damageSources().generic(), new ArrayList<>(List.of(deathDrop)), false));
            Vec3 originalProtectedMotion = protectedOutside.getDeltaMovement();
            var hole = open(helper, owner, centre, 2_000);
            try {
                BlackHoleRuntime.applyEffects(BlackHoleRuntime.find(owner));
                helper.assertTrue(!protectedDrop.isRemoved(), "The tagged Stand-proof item was swallowed");
                helper.assertTrue(!protectedOutside.isRemoved() && protectedOutside.getDeltaMovement().equals(originalProtectedMotion),
                        "The black hole accelerated a tagged Stand-proof item");
                helper.assertTrue(!playerDrop.isRemoved(), "A protected player toss was swallowed");
                helper.assertTrue(!deathDrop.isRemoved(), "A player death drop was swallowed with the default setting");
                helper.assertTrue(ordinaryDrop.isRemoved(), "The ordinary adjacent drop was not swallowed");
                long rewindPoint = level.getGameTime() - 1;
                helper.assertTrue(TimeImmunities.exemptFromRewind(level, ordinaryDrop.getUUID(), rewindPoint)
                                && !TimeImmunities.exemptFromRewind(level, protectedDrop.getUUID(), rewindPoint),
                        "Only the item actually swallowed should reach the rewind journal");
                var swallowed = owner.phase("SWALLOW").payload();
                helper.assertValueEqual(swallowed.holeId(), hole.getId(), "Swallow packet entity ID");
                helper.assertTrue(swallowed.swallowed().contains(new BlackHoleFxPayload.Swallow(centre, "item")),
                        "Ordinary item discard did not send a swallow position");
            }
            finally {
                protectedOutside.discard();
                protectedDrop.discard();
                playerDrop.discard();
                deathDrop.discard();
                ordinaryDrop.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleEconomy")
    public static void vetoAndUnpaidUpkeepEndWithoutChargingOrBursting(GameTestHelper helper) {
        // the run keeps its server config file between runs, so the live value alone cannot show a shipped default
        helper.assertValueEqual(TwohConfig.BLACK_HOLE_OPEN_SOULS.getDefault(), 130, "Default Black Hole opening souls");
        var owner = new RecordingPlayer(helper);
        var stand = summon(helper, owner);
        Vec3 centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        var target = new BlackHoleAim.Target(centre, false, 5);
        TwohSoulEnergy.set(owner, 129);
        helper.assertValueEqual(BlackHoleRuntime.preview(owner, target), new BlackHoleRuntime.Refusal("NO_SOULS", 1),
                "Placement preview must give the missing opening souls");
        TwohSoulEnergy.set(owner, 130);
        List<Boolean> placementChecks = new ArrayList<>();
        Consumer<BlackHoleEvent.Pre> veto = event -> {
            if (event.getOwner() == owner) {
                placementChecks.add(event.isPreview());
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            helper.assertValueEqual(BlackHoleRuntime.preview(owner, target).code(), "PROTECTED", "Aim veto");
            helper.assertValueEqual(BlackHoleRuntime.open(owner, stand, target, 0).code(), "PROTECTED", "Open veto");
            helper.assertValueEqual(placementChecks, List.of(true, false), "Preview and commit protection hooks");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 130L, "Veto changed the soul balance");
            helper.assertTrue(owner.packets.isEmpty(), "A vetoed placement produced a hole cue");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }
        var level = helper.getLevel();
        List<BlackHoleEntity> joined = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> capture = event -> {
            if (event.getLevel() == level && event.getEntity() instanceof BlackHoleEntity hole
                    && hole.ownerId() == owner.getId()) {
                joined.add(hole);
            }
        };
        NeoForge.EVENT_BUS.addListener(capture);
        try {
            helper.assertTrue(BlackHoleRuntime.open(owner, stand, target, 0) == null, "Exact opening balance was refused");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(capture);
        }
        helper.assertValueEqual(joined.size(), 1, "Open must admit one black hole");
        var hole = joined.getFirst();
        helper.assertTrue(hole.isAddedToLevel(), "The black hole was not added to the level");
        var opened = owner.phase("OPEN");
        int holeId = hole.getId();
        helper.assertValueEqual(opened.payload().holeId(), holeId, "Open packet entity ID");

        // Pre-upkeep swallowing is lawful and must not be counted as a collapse.
        var drop = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(Items.COBBLESTONE));
        drop.setNoGravity(true);
        drop.setDeltaMovement(Vec3.ZERO);
        drop.setNeverPickUp();
        owner.atCleanup(drop::discard);
        helper.assertTrue(level.addFreshEntity(drop), "Could not add the swallow control");

        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
                owner.packets.stream().anyMatch(packet -> packet.payload().phase().equals("END")),
                "Unpaid upkeep did not publish END")).thenExecute(() -> {
            var end = owner.phase("END");
            helper.assertValueEqual(hole.age(), 20, "First unpaid upkeep age");
            helper.assertValueEqual(end.tick(), opened.tick() + 20, "First elapsed second bills upkeep");
            helper.assertValueEqual(end.payload().endKind(), "FIZZLE", "Unpaid upkeep end reason");
            helper.assertValueEqual(end.payload().holeId(), holeId, "End packet entity ID");
            helper.assertTrue(hole.isRemoved() && level.getEntity(holeId) == null && BlackHoleRuntime.processId(owner) < 0,
                    "Unpaid upkeep left a live hole or process");
            helper.assertTrue(drop.isRemoved() && owner.packets.stream().anyMatch(packet -> packet.tick() < end.tick()
                            && packet.payload().phase().equals("SWALLOW") && packet.payload().holeId() == holeId
                            && packet.payload().swallowed().contains(new BlackHoleFxPayload.Swallow(drop.position(), "item"))),
                    "The ordinary item should be swallowed before the unpaid tick");
        }).thenExecuteAfter(4, () -> {
            var phases = owner.packets.stream().filter(packet -> !packet.payload().phase().equals("SWALLOW"))
                    .map(packet -> packet.payload().phase()).toList();
            helper.assertValueEqual(phases, List.of("OPEN", "END"), "Unpaid upkeep lifecycle cues");
            helper.assertTrue(owner.packets.getLast().payload().phase().equals("END") && hole.isRemoved()
                            && BlackHoleRuntime.processId(owner) < 0,
                    "The ended black hole resumed or sent another cue");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 0L, "Unpaid upkeep changed the balance");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleEconomy")
    public static void pullAccelerationMatchesTheSharedTuning(GameTestHelper helper) {
        var tuning = OverwriteTuning.DEFAULT.blackHole();
        helper.assertTrue(Math.abs(BlackHoleRuntime.acceleration(16, 16, tuning) - 0.0202) < 0.0001
                && Math.abs(BlackHoleRuntime.acceleration(8, 16, tuning) - 0.0756) < 0.0001
                && Math.abs(BlackHoleRuntime.acceleration(4, 16, tuning) - 0.18) < 0.00001
                && BlackHoleRuntime.acceleration(0, 16, tuning) == 0,
                "Softened field disagrees with its exterior, capped and center calibration");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHolePull")
    public static void pullExemptsItsOwnerAndUsesTheSphereRadius(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var level = helper.getLevel();
        var centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        open(helper, owner, centre, 2_000);
        owner.setGameMode(GameType.SURVIVAL);
        owner.setPos(centre.add(3, 0, 0));
        owner.setDeltaMovement(Vec3.ZERO);
        helper.assertTrue(level.addFreshEntity(owner) && level.getEntity(owner.getId()) == owner,
                "The caster is missing from the level's entity search");
        var near = zombie(helper, owner, centre.add(12, 0, 0));
        var far = zombie(helper, owner, centre.add(17, 0, 0));
        var diagonal = zombie(helper, owner, centre.add(12, 0, 12));
        var vetoed = zombie(helper, owner, centre.add(0, 0, 9));
        helper.assertTrue(level.getEntities(null, AABB.ofSize(far.position(), 1, 1, 1)).contains(far),
                "The 17-block control must be in the loaded entity search");

        var server = level.getServer();
        boolean previousPvp = server.isPvpAllowed();
        List<BlackHoleEvent.Pull> vetoes = new ArrayList<>();
        Consumer<BlackHoleEvent.Pull> blockPull = event -> {
            if (event.getTarget() == vetoed) {
                vetoes.add(event);
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(blockPull);
        try {
            server.setPvpAllowed(true);
            helper.assertTrue(owner.canHarmPlayer(owner) && !owner.isCreative() && !owner.isSpectator(),
                    "An unrelated player protection would mask a missing caster exclusion");
            BlackHoleRuntime.applyEffects(BlackHoleRuntime.find(owner));
            helper.assertValueEqual(owner.getDeltaMovement(), Vec3.ZERO, "The hole pulled its caster");
            helper.assertTrue(near.getDeltaMovement().x < 0, "The zombie at 12 blocks was not pulled inward");
            helper.assertValueEqual(far.getDeltaMovement(), Vec3.ZERO, "The hole pulled a zombie at 17 blocks");
            helper.assertValueEqual(diagonal.getDeltaMovement(), Vec3.ZERO,
                    "The hole pulled a zombie outside its sphere but inside the query box");
            BlackHoleRuntime.applyEffects(BlackHoleRuntime.find(owner));
            helper.assertValueEqual(vetoes.size(), 1, "A caught entity was offered another Pull veto");
            helper.assertValueEqual(vetoed.getDeltaMovement(), Vec3.ZERO, "The hole moved a vetoed entity");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(blockPull);
            server.setPvpAllowed(previousPvp);
        }
        helper.succeed();
    }

    /** The server knows no steps of a player: a motion of its own in place of them held whoever walked away. */
    @GameTest(template = "empty", batch = "twohBlackHolePull")
    public static void aPlayerIsPulledOnTopOfTheirOwnSteps(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        open(helper, owner, centre, 2_000);
        List<Packet<?>> sent = new ArrayList<>();
        var walker = GameTestPlayers.addServerPlayer(helper, "HoleWalker", centre.add(12, 0, 0), sent::add);
        owner.atCleanup(walker::discard);
        walker.setGameMode(GameType.SURVIVAL);
        walker.setDeltaMovement(Vec3.ZERO);
        walker.hurtMarked = false;
        sent.clear();
        var server = helper.getLevel().getServer();
        boolean previousPvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            BlackHoleRuntime.applyEffects(BlackHoleRuntime.find(owner));
            helper.assertTrue(!walker.hurtMarked, "The black hole sends a player a motion in place of their steps");
            var pulls = sent.stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                    .map(packet -> ((ClientboundCustomPayloadPacket) packet).payload())
                    .filter(MotionImpulsePayload.class::isInstance).map(MotionImpulsePayload.class::cast).toList();
            helper.assertTrue(pulls.size() == 1 && pulls.getFirst().x() < 0 && pulls.getFirst().x() > -0.2
                            && pulls.getFirst().maxSpeed() > 0,
                    "A player 12 blocks away was sent these pulls: " + pulls);
        }
        finally {
            server.setPvpAllowed(previousPvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleHeldTimeStop", timeoutTicks = 70)
    public static void aStopOfTheSameStandHoldsAgePullAndUpkeepUntilResume(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        var time = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        helper.assertTrue(time.tryPutInstanceHeldWithoutUser(new TimeStopState.Instance(STOP_ID, 60, 60,
                new ChunkPos(BlockPos.containing(centre)), 1, -1, "rotp_twoh_game_test_stop",
                Optional.of(TheWorldOverHeavenAddon.STAND_ID), Optional.empty(), -1, -1, false, false, 0, 0)),
                "Fixture: the stop was not admitted");
        owner.atCleanup(() -> time.getInstance(STOP_ID).ifPresent(stop -> time.removeInstance(STOP_ID)));
        var hole = open(helper, owner, centre, 2_000);
        var victim = zombie(helper, owner, centre.add(8, 0, 0));
        victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        victim.setHealth(100);
        Vec3 frozenPosition = victim.position();
        helper.assertTrue(time.isTimeStopped(hole), "The core did not freeze the hole's chunk");

        helper.runAfterDelay(25, () -> {
            helper.assertTrue(time.getInstance(STOP_ID).filter(stop -> stop.ticksLeft() < 60).isPresent()
                    && time.isTimeStopped(hole), "The core stop must still hold while its own timer advances");
            helper.assertValueEqual(hole.age(), 0, "The hole aged in stopped time");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 1_870L, "The hole charged upkeep in stopped time");
            helper.assertValueEqual(victim.position(), frozenPosition, "The hole moved its target in stopped time");
            time.removeInstance(STOP_ID);
            helper.assertTrue(!time.isTimeStopped(hole), "The core failed to resume the hole's chunk");
        });
        helper.runAfterDelay(48, () -> {
            helper.assertTrue(hole.age() >= 21 && hole.age() <= 24, "The hole clock failed to resume from age zero");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 1_860L, "First payable upkeep after time resumed");
            helper.assertTrue(victim.position().x < frozenPosition.x, "The hole failed to pull after time resumed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleOthersStop", timeoutTicks = 70)
    public static void aStopOfSomebodyElseDoesNotHoldTheHole(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        var held = GameTestTimeStops.hold(helper, new ChunkPos(BlockPos.containing(centre)), 2, 60);
        var hole = open(helper, owner, centre, 2_000);
        var mover = zombie(helper, owner, centre.add(8, 0, 0));
        mover.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 100));
        var stopped = zombie(helper, owner, centre.add(-8, 0, 0));
        Vec3 moverAt = mover.position();
        Vec3 stoppedAt = stopped.position();

        helper.runAfterDelay(25, () -> {
            helper.assertTrue(held.isActive() && TimeStopState.shouldFreezeOnServer(stopped),
                    "Fixture: time runs again already");
            helper.assertTrue(hole.age() >= 23 && hole.age() <= 26, "Somebody else's stop held the hole's age");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 1_860L, "Upkeep in somebody else's stop");
            helper.assertTrue(mover.position().x < moverAt.x, "The hole let go of one who moves in stopped time");
            helper.assertValueEqual(stopped.position(), stoppedAt, "One whom the stop holds was moved");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleFlow")
    public static void blackHoleUsesEffectiveFieldAgeAndChargesEachBoundary(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var level = helper.getLevel();
        var hole = open(helper, owner, helper.absoluteVec(new Vec3(1.5, 5, 1.5)), 2_000);
        var scope = TimeFlowFields.Scope.dimension(level.dimension());
        var source = TheWorldOverHeavenAddon.id("black_hole_gametest_flow");
        var id = TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(source, scope, 2.0F, e -> e == hole));
        owner.atCleanup(() -> TimeFlowFields.remove(level.getServer(), id));
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(hole.age() >= 22 && hole.age() <= 26, "The hole did not advance on 2x local time");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 1_860L, "Fast field crossed exactly one upkeep boundary");
            int fastAge = hole.age();
            helper.assertTrue(TimeFlowFields.update(level.getServer(), id,
                    new TimeFlowFields.Field(source, scope, 0.5F, e -> e == hole)), "Flow fixture disappeared");
            helper.runAfterDelay(8, () -> {
                helper.assertValueEqual(hole.age() - fastAge, 4, "The hole did not carry fractional steps on 0.5x time");
                helper.assertValueEqual(TwohSoulEnergy.get(owner), 1_860L, "The slow field charged ahead of the next boundary");
                int slowAge = hole.age();
                var others = ResourceLocation.fromNamespaceAndPath("rotp_mih", "time_acceleration");
                helper.assertTrue(TimeFlowFields.update(level.getServer(), id,
                        new TimeFlowFields.Field(others, scope, 2.0F, e -> e == hole)), "Flow fixture disappeared");
                helper.runAfterDelay(8, () -> {
                    helper.assertValueEqual(hole.age() - slowAge, 8, "Somebody else's fast time changed the pace");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleBlocks")
    public static void blockSwallowHonorsABreakVetoAndDoesNotEatContainers(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5, 5.5, 1.5));
        open(helper, owner, centre, 2_000);
        BlockPos origin = BlockPos.containing(centre);
        BlockPos ordinary = origin.east();
        BlockPos vetoed = origin.west();
        BlockPos containerPos = origin.south();
        var originalOrdinary = level.getBlockState(ordinary);
        var originalVetoed = level.getBlockState(vetoed);
        var originalContainer = level.getBlockState(containerPos);
        owner.atCleanup(() -> {
            level.setBlockAndUpdate(ordinary, originalOrdinary);
            level.setBlockAndUpdate(vetoed, originalVetoed);
            if (level.getBlockEntity(containerPos) instanceof ChestBlockEntity current) current.clearContent();
            level.setBlockAndUpdate(containerPos, originalContainer);
        });
        helper.assertTrue(level.getGameRules().getBoolean(ModGamerules.BREAK_BLOCKS), "Block breaking must be enabled");
        level.setBlockAndUpdate(ordinary, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(vetoed, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(containerPos, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(containerPos);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));

        List<BlockPos> breaks = new ArrayList<>();
        Consumer<BlockEvent.BreakEvent> veto = event -> {
            if (event.getPlayer() == owner) {
                helper.assertTrue(EraseProbe.isProbing(), "The permission-only break probe must be marked for listeners");
                breaks.add(event.getPos().immutable());
                if (event.getPos().equals(vetoed)) event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(veto);
        var previousMode = TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE);
        try {
            TwohConfig.ERASE_PROTECTION_PROBE.set(EraseProbe.Mode.PERMISSION_ONLY);
            BlackHoleRuntime.applyEffects(BlackHoleRuntime.find(owner));
            helper.assertTrue(breaks.containsAll(List.of(ordinary, vetoed)) && !EraseProbe.isProbing(),
                    "The caster did not fire both break probes or did not clear the marker");
            helper.assertTrue(level.getBlockState(ordinary).isAir(), "An eligible control stone was not eaten");
            helper.assertTrue(level.getBlockState(vetoed).is(Blocks.STONE), "The vetoed stone was eaten");
            long rewindPoint = level.getGameTime() - 1;
            helper.assertTrue(TimeImmunities.exemptFromRewind(level, ordinary, rewindPoint)
                            && !TimeImmunities.exemptFromRewind(level, vetoed, rewindPoint),
                    "Only the block actually swallowed should reach the rewind journal");
            helper.assertTrue(level.getBlockEntity(containerPos) == chest && chest.getItem(0).is(Items.DIAMOND)
                    && chest.getItem(0).getCount() == 3 && !breaks.contains(containerPos),
                    "A block entity or its contents entered the swallow path");
        }
        finally {
            TwohConfig.ERASE_PROTECTION_PROBE.set(previousMode);
            NeoForge.EVENT_BUS.unregister(veto);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleTerrainField", timeoutTicks = 95)
    public static void terrainIsLimitedByHardnessLineOfSightAndMaterial(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 5, 1));
        var samples = Map.of(
                origin.west(5), Blocks.DIRT.defaultBlockState(),
                origin.north(5), Blocks.STONE.defaultBlockState(),
                origin.east(3), Blocks.OBSIDIAN.defaultBlockState(),
                origin.east(5), Blocks.DIRT.defaultBlockState(),
                origin.above(2), Blocks.BEDROCK.defaultBlockState(),
                origin.above(3), Blocks.BARRIER.defaultBlockState(),
                origin.south(2), Blocks.END_PORTAL_FRAME.defaultBlockState(),
                origin.south(3).above(), Blocks.OAK_STAIRS.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.StairBlock.WATERLOGGED, true));
        samples.forEach((pos, state) -> {
            var original = level.getBlockState(pos);
            owner.atCleanup(() -> level.setBlockAndUpdate(pos, original));
            level.setBlockAndUpdate(pos, state);
        });
        var centre = Vec3.atCenterOf(origin);
        open(helper, owner, centre, 2_000);
        helper.runAfterDelay(75, () -> {
            helper.assertTrue(level.getBlockState(origin.west(5)).isAir(), "Exposed soft terrain five blocks out was not ripped");
            samples.forEach((pos, state) -> {
                if (!pos.equals(origin.west(5))) {
                    helper.assertTrue(level.getBlockState(pos) == state, "Protected or occluded material changed at " + pos);
                }
            });
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(centre, 12, 12, 12)).isEmpty(),
                    "Terrain removal spawned a dropped item");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleTerrainMutation")
    public static void changedBlockFromPermissionProbeIsNotRemoved(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 5, 1));
        BlockPos pos = origin.west();
        var previous = level.getBlockState(pos);
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        owner.atCleanup(() -> level.setBlockAndUpdate(pos, previous));
        var hole = open(helper, owner, Vec3.atCenterOf(origin), 2_000);
        Consumer<BlockEvent.BreakEvent> change = event -> {
            if (event.getPlayer() == owner && event.getPos().equals(pos)) {
                level.setBlockAndUpdate(pos, Blocks.GRANITE.defaultBlockState());
            }
        };
        NeoForge.EVENT_BUS.addListener(change);
        try {
            BlackHoleRuntime.applyEffects(BlackHoleRuntime.find(owner));
            helper.assertTrue(level.getBlockState(pos).is(Blocks.GRANITE)
                            && !TimeImmunities.exemptFromRewind(level, pos, level.getGameTime() - 1),
                    "Protection changed the candidate but the terrain write used the old state");
        } finally {
            NeoForge.EVENT_BUS.unregister(change);
            BlackHoleRuntime.zero(hole);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleCoreDamage")
    public static void corePulseBypassesFullArmorAndKeepsItsTenTickInterval(GameTestHelper helper) {
        var owner = new RecordingPlayer(helper);
        var centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        var hole = open(helper, owner, centre, 2_000);
        var target = zombie(helper, owner, centre);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        target.setHealth(100);
        target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        target.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        target.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(target.getArmorValue() >= 20, "The target did not receive full armor");
            helper.assertValueEqual(target.getHealth(), 100.0F, "Damage before the tenth tick");
        });
        helper.runAfterDelay(11, () -> {
            helper.assertValueEqual(target.getHealth(), 80.0F, "First pulse through full armor");
            target.setPos(centre);
            target.setDeltaMovement(Vec3.ZERO);
        });
        helper.runAfterDelay(19, () -> helper.assertValueEqual(target.getHealth(), 80.0F, "Damage between core pulses"));
        helper.runAfterDelay(21, () -> {
            helper.assertTrue(hole.age() >= 20 && hole.age() <= 21, "The damage fixture did not reach the second pulse");
            helper.assertValueEqual(target.getHealth(), 60.0F, "Second pulse through full armor");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleRealmPrice", timeoutTicks = 425 + REALM_ARRIVAL_TICKS)
    public static void blackHolePaysRealmPriceAndPreservesTheFloor(GameTestHelper helper) throws CommandSyntaxException, IOException {
        var owner = new RecordingPlayer(helper);
        enterOwnRealm(helper, owner).thenExecute(() -> {
            int holeId = openRealmHole(helper, owner);
            var floor = owner.blockPosition().below();
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 1_987L, "Realm black hole opening debit");
            helper.assertValueEqual(BlackHoleRuntime.pageProcess(owner).costPerSecond(), 1L, "Reported realm upkeep");
            var balances = balancesAtHoleAges(owner, holeId);
            helper.runAfterDelay(402, () -> {
                var fifth = balances.get(100);
                helper.assertTrue(fifth != null && fifth.process() != null && fifth.process().elapsedSeconds() == 5
                                && fifth.process().costPerSecond() == 1,
                        "Black hole process row must combine realm upkeep and elapsed seconds");
                // each second is paid on the tick it completes, so at age 100 five seconds are paid
                helper.assertValueEqual(fifth.souls(), 1_982L, "Five-second realm debit");
                helper.assertValueEqual(balances.get(200).souls(), 1_977L, "Ten-second realm debit");
                helper.assertValueEqual(balances.get(400).souls(), 1_967L, "Twenty-second realm debit");
                helper.assertTrue(TwohRealm.arenaFloor() == owner.serverLevel().getBlockState(floor),
                        "The black hole ate the realm floor within its core");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleRealmFraction", timeoutTicks = 125 + REALM_ARRIVAL_TICKS)
    public static void blackHoleAccumulatesFractionFromTheFirstCharge(GameTestHelper helper) throws CommandSyntaxException, IOException {
        var owner = new RecordingPlayer(helper);
        enterOwnRealm(helper, owner).thenExecute(() -> {
            int oldOpening = TwohConfig.value(TwohConfig.BLACK_HOLE_OPEN_SOULS);
            int oldUpkeep = TwohConfig.value(TwohConfig.BLACK_HOLE_SOULS_PER_SECOND);
            owner.atCleanup(() -> {
                TwohConfig.BLACK_HOLE_OPEN_SOULS.set(oldOpening);
                TwohConfig.BLACK_HOLE_SOULS_PER_SECOND.set(oldUpkeep);
            });
            TwohConfig.BLACK_HOLE_OPEN_SOULS.set(806);
            TwohConfig.BLACK_HOLE_SOULS_PER_SECOND.set(61);
            int holeId = openRealmHole(helper, owner);
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 1_920L, "Fractional realm opening debit");
            var balances = balancesAtHoleAges(owner, holeId);
            helper.runAfterDelay(102, () -> {
                // 80.6 opening (0.6 carried) and five seconds of 6.1: 0.6 + 30.5 = 31.1 -> 31
                helper.assertValueEqual(balances.get(100).souls(), 1_889L, "Opening and upkeep fractions carry into the same debit");
                helper.succeed();
            });
        });
    }

    private record HoleSample(long souls, rotp.addons.twoh.net.OverwriteWire.Process process) {}

    private static Map<Integer, HoleSample> balancesAtHoleAges(RecordingPlayer owner, int holeId) {
        Map<Integer, HoleSample> balances = new HashMap<>();
        Consumer<LevelTickEvent.Post> listener = event -> {
            if (event.getLevel() == owner.serverLevel()
                    && owner.serverLevel().getEntity(holeId) instanceof BlackHoleEntity hole
                    && hole.age() > 0 && hole.age() % 100 == 0) {
                balances.computeIfAbsent(hole.age(), age ->
                        new HoleSample(TwohSoulEnergy.get(owner), BlackHoleRuntime.pageProcess(owner)));
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LevelTickEvent.Post.class, listener);
        owner.atCleanup(() -> NeoForge.EVENT_BUS.unregister(listener));
        return balances;
    }

    private static GameTestSequence enterOwnRealm(GameTestHelper helper, RecordingPlayer owner)
            throws CommandSyntaxException, IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        owner.atCleanup(() -> RealmService.back(owner));
        RealmArrivalFixtures.warmNextCast(owner);
        var source = owner.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        int accepted = owner.server.getCommands().getDispatcher().execute("twoh realm send @s 45", source);
        helper.assertValueEqual(accepted, 1, "Realm pricing fixture could not queue its transfer");
        return helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TwohRealm.isInOwnRealm(owner),
                "Realm pricing fixture is waiting for the owner to arrive"));
    }

    private static int openRealmHole(GameTestHelper helper, RecordingPlayer owner) {
        var stand = summon(helper, owner);
        Vec3 centre = owner.position().add(1, 1, 0);
        TwohSoulEnergy.set(owner, 2_000);
        var refusal = BlackHoleRuntime.open(owner, stand, new BlackHoleAim.Target(centre, false, 2), 0);
        helper.assertTrue(refusal == null, "Realm black hole did not open: " + refusal);
        return owner.phase("OPEN").payload().holeId();
    }

    private static Zombie zombie(GameTestHelper helper, RecordingPlayer owner, Vec3 position) {
        var level = helper.getLevel();
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.removeFreeWill();
        zombie.setPos(position);
        zombie.setNoGravity(true);
        zombie.setDeltaMovement(Vec3.ZERO);
        zombie.setSilent(true);
        helper.assertTrue(level.addFreshEntity(zombie), "Could not add the O49 zombie fixture");
        owner.atCleanup(zombie::discard);
        return zombie;
    }

    private static StandEntity summon(GameTestHelper helper, ServerPlayer owner) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(type);
        helper.assertTrue(type.summon(owner, power), "Could not summon TWOH");
        return power.getSummonedStandEntity();
    }

    private static BlackHoleEntity open(GameTestHelper helper, RecordingPlayer owner, Vec3 centre, long balance) {
        // an animal that an earlier test left would fall in and be paid for as his kill
        TwohTestIsolation.of(helper).guard(owner);
        var stand = summon(helper, owner);
        TwohSoulEnergy.set(owner, balance);
        var refusal = BlackHoleRuntime.open(owner, stand, new BlackHoleAim.Target(centre, true, 40), 23);
        helper.assertTrue(refusal == null, "Could not open the gameplay hole: " + refusal);
        int holeId = owner.phase("OPEN").payload().holeId();
        var entity = helper.getLevel().getEntity(holeId);
        helper.assertTrue(entity instanceof BlackHoleEntity, "OPEN did not publish a live black hole ID");
        return (BlackHoleEntity) entity;
    }

    private record PacketAt(long tick, BlackHoleFxPayload payload) {}

    private static final class RecordingPlayer extends ServerPlayer implements GameTestListener {
        private final EmbeddedChannel channel;
        private final List<PacketAt> packets = new ArrayList<>();
        private final List<Runnable> cleanup = new ArrayList<>();

        private RecordingPlayer(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(),
                    new GameProfile(UUID.randomUUID(), "twoh-hole"), ClientInformation.createDefault());
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof BlackHoleFxPayload cue) {
                        packets.add(new PacketAt(serverLevel().getGameTime(), cue));
                    }
                }
            };
            setPos(helper.absoluteVec(new Vec3(0.5, 1, 0.5)));
            helper.testInfo.addListener(this);
        }

        private PacketAt phase(String phase) {
            return packets.stream().filter(response -> response.payload().phase().equals(phase)).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Missing black hole phase " + phase));
        }

        private void atCleanup(Runnable action) {
            cleanup.add(action);
        }

        private void close() {
            var openPacket = packets.stream().map(PacketAt::payload).filter(p -> p.phase().equals("OPEN")).findFirst();
            if (openPacket.isPresent() && serverLevel().getEntity(openPacket.get().holeId()) instanceof BlackHoleEntity hole) {
                BlackHoleRuntime.zero(hole);
            }
            cleanup.forEach(Runnable::run);
            var power = StandPower.get(this);
            if (power != null && power.isSummoned()) {
                power.getPowerType().forceUnsummon(this, power);
            }
            discard();
            channel.finishAndReleaseAll();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
