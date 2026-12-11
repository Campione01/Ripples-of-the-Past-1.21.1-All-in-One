package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.blackhole.BlackHoleAim;
import rotp.addons.twoh.blackhole.BlackHoleEntity;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;
import rotp.addons.twoh.net.SoulEnergyPayload;
import rotp.addons.twoh.net.TwohOvertimePayload;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.TwohWorldRules.Request;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohFistErasureGameTests {
    private static final BlockPos ENTITY_POSITION = new BlockPos(2, 4, 2);

    private TwohFistErasureGameTests() {}

    @GameTest(template = "empty", batch = "twohFistErasurePrices", timeoutTicks = 1250)
    public static void overtimeSoulHudSumsTwoFlatPaidProcesses(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var stand = giveTwoh(helper, player, true);
        var snapshots = capture(player, SoulEnergyPayload.class, payload -> true);
        var level = helper.getLevel();
        var centre = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
        onTestEnd(helper, () -> {
            end(player);
            level.getEntitiesOfClass(BlackHoleEntity.class, new AABB(centre, centre).inflate(2),
                    hole -> hole.ownerId() == player.getId()).forEach(BlackHoleRuntime::zero);
        });
        TwohSoulEnergy.set(player, 1000);
        start(helper, player);
        helper.assertTrue(snapshots.getLast().drainPerSecond() == 20 && snapshots.getLast().ticksToDoubling() == -1,
                "A flat fist should contribute 20 souls per second without doubling");
        helper.assertTrue(BlackHoleRuntime.open(player, stand, new BlackHoleAim.Target(centre, false, 2), 0) == null,
                "Could not open the second paid process");
        helper.assertTrue(snapshots.getLast().drainPerSecond() == 80 && snapshots.getLast().ticksToDoubling() == -1,
                "The soul HUD did not sum the active black-hole and fist drains");
        helper.assertTrue(BlackHoleRuntime.collapse(player) && snapshots.getLast().drainPerSecond() == 20,
                "Collapse did not immediately remove only the black-hole drain");
        end(player);
        helper.assertTrue(snapshots.getLast().drainPerSecond() == 0,
                "Finishing both processes left an active soul drain in the HUD");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohFistErasurePrices", timeoutTicks = 1250)
    public static void o67PaidFistCanAimAtADropButCannotReachThroughBlocks(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        StandEntity stand = giveTwoh(helper, player, true);
        Vec3 position = helper.absoluteVec(new Vec3(3.5, 8, 3.5));
        player.setPos(position);
        player.setYRot(-90);
        player.setXRot(0);
        stand.setPos(position);
        stand.setYRot(-90);
        stand.setXRot(0);
        var aim = stand.aimsWithoutUser() ? stand : player;
        var eye = aim.getEyePosition();
        var level = helper.getLevel();
        var dropped = new ItemEntity(level, eye.x + 1.6, eye.y - 0.12, eye.z, new ItemStack(Items.STICK));
        helper.assertTrue(level.addFreshEntity(dropped), "O67 could not spawn the supplemental target");
        BlockPos obstruction = BlockPos.containing(eye.add(0.75, 0, 0));
        var originalBlock = level.getBlockState(obstruction);
        onTestEnd(helper, () -> {
            end(player);
            dropped.discard();
            level.setBlockAndUpdate(obstruction, originalBlock);
        });

        helper.assertTrue(TwohFistPunches.supplementTarget(stand, ActionTarget.EMPTY).isEmpty(level),
                "An inactive fist changed inherited targeting");
        TwohSoulEnergy.set(player, 1000);
        start(helper, player);
        helper.assertTrue(TwohFistPunches.supplementTarget(stand, ActionTarget.EMPTY).getMainEntity() == dropped,
                "An active fist did not target the otherwise unreachable dropped item");
        level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
        helper.assertTrue(TwohFistPunches.supplementTarget(stand, ActionTarget.EMPTY).isEmpty(level),
                "An active fist illegally picked a dropped item through a wall");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohFistErasurePrices", timeoutTicks = 1250)
    public static void o67PaysThirtyAndSixtySecondPricesAndClosesFlatHud(GameTestHelper helper) {
        var overworld = new TwohMockPlayer(helper);
        var other = new TwohMockPlayer(helper);
        giveTwoh(helper, overworld, false);
        giveTwoh(helper, other, false);
        var overworldHud = captureHud(overworld);
        onTestEnd(helper, () -> {
            end(overworld);
            end(other);
        });

        TwohSoulEnergy.set(overworld, 2000);
        TwohSoulEnergy.set(other, 2000);
        start(helper, overworld);
        start(helper, other);
        helper.assertValueEqual(TwohSoulEnergy.get(overworld), 1900L, "O67 opening must pay 100 souls for the first second");
        helper.assertTrue(TwohFistErasure.start(overworld) == TwohFistErasure.Start.ALREADY_RUNNING
                        && TwohSoulEnergy.get(overworld) == 1900,
                "O67 a duplicate open must not charge");
        helper.assertTrue(!TwohFistErasure.end(overworld, TwohFistErasure.processId(other))
                        && TwohFistErasure.pageProcess(overworld).id() == TwohFistErasure.processId(overworld),
                "O67 a different holder's process id must not end the fist");
        end(other);
        assertHud(helper, overworldHud.getLast(), true, 20, false);

        helper.runAfterDelay(600, () -> helper.assertValueEqual(TwohSoulEnergy.get(overworld), 1320L,
                "O67 thirty paid seconds must cost 680 souls"));
        helper.runAfterDelay(1202, () -> {
            helper.assertTrue(TwohFistErasure.processId(overworld) == -1
                            && TwohFistErasure.pageProcess(overworld) == null && TwohSoulEnergy.get(overworld) == 720,
                    "O67 the sixty-second cap must stop at 1280 souls");
            assertHud(helper, overworldHud.getLast(), false, 0, false);
            helper.assertTrue(overworldHud.getLast().secondsInOvertime() == 60,
                    "O67 the final HUD payload must report the elapsed sixty seconds");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohFistErasureRealmPrice", timeoutTicks = 100)
    public static void fistErasureChargesOwnHeavenPriceAndPublishesIt(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var outside = new TwohMockPlayer(helper);
        var inside = new TwohMockPlayer(helper);
        var outsideHud = captureHud(outside);
        var insideHud = captureHud(inside);
        giveTwoh(helper, outside, false);
        giveTwoh(helper, inside, false);

        NetworkRegistry.configureMockConnection(inside.connection.getConnection());
        inside.setPos(helper.absoluteVec(new Vec3(0.5, 6.0, 0.5)));
        inside.setNoGravity(true);
        helper.getLevel().addNewPlayer(inside);
        onTestEnd(helper, () -> {
            end(outside);
            end(inside);
            RealmService.back(inside);
        });

        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(inside), 45) && TwohRealm.isInOwnRealm(inside)
                        && !TwohRealm.isInOwnRealm(outside),
                "C5 fixture needs a live Heaven owner and a player outside Heaven");
        TwohSoulEnergy.set(outside, 200);
        TwohSoulEnergy.set(inside, 200);
        start(helper, outside);
        start(helper, inside);
        helper.assertValueEqual(TwohSoulEnergy.get(outside), 100L, "C5 opening outside Heaven costs 100 souls");
        helper.assertValueEqual(TwohSoulEnergy.get(inside), 190L, "C5 opening in own Heaven costs 10 souls");
        assertHud(helper, outsideHud.getLast(), true, 20, false);
        assertHud(helper, insideHud.getLast(), true, 2, true);

        helper.runAfterDelay(22, () -> {
            helper.assertValueEqual(TwohSoulEnergy.get(outside), 80L, "C5 renewal outside Heaven costs 20 souls");
            helper.assertValueEqual(TwohSoulEnergy.get(inside), 188L, "C5 renewal in own Heaven costs 2 souls");
            helper.assertTrue(outsideHud.size() == 2 && insideHud.size() == 2,
                    "C5 first renewal must publish an updated overtime payload in both places");
            assertHud(helper, outsideHud.getLast(), true, 20, false);
            assertHud(helper, insideHud.getLast(), true, 2, true);
            end(outside);
            end(inside);
            helper.assertTrue(RealmService.back(inside), "C5 fixture could not return from Heaven");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohFistErasureTargets")
    public static void o67EntityLevelFistErasesObjectsAndConstructsWithoutSoulIncome(GameTestHelper helper) {
        var owner = new TwohMockPlayer(helper);
        var stand = giveTwoh(helper, owner, true);
        var other = new TwohMockPlayer(helper);
        var otherStand = giveTwoh(helper, other, true);
        var item = helper.spawnItem(Items.STICK, 2.5F, 4.0F, 2.5F);
        var boat = helper.spawn(EntityType.BOAT, ENTITY_POSITION);
        var construct = helper.spawn(EntityType.ARMOR_STAND, ENTITY_POSITION);
        var named = helper.spawn(EntityType.ARMOR_STAND, ENTITY_POSITION);
        named.setCustomName(Component.literal("Named construct"));
        var zombie = helper.spawn(EntityType.ZOMBIE, ENTITY_POSITION);
        var villager = helper.spawn(EntityType.VILLAGER, ENTITY_POSITION);
        var ironGolem = helper.spawn(EntityType.IRON_GOLEM, ENTITY_POSITION);
        var snowGolem = helper.spawn(EntityType.SNOW_GOLEM, ENTITY_POSITION);
        var wolf = helper.spawn(EntityType.WOLF, ENTITY_POSITION);
        wolf.tame(owner);
        var ownArrow = helper.spawn(EntityType.ARROW, ENTITY_POSITION);
        ownArrow.setOwner(owner);
        var otherArrow = helper.spawn(EntityType.ARROW, ENTITY_POSITION);
        otherArrow.setOwner(other);
        var normalTargets = List.<Entity>of(named, zombie, villager, ironGolem, snowGolem, wolf, ownArrow);
        onTestEnd(helper, () -> {
            end(owner);
            normalTargets.forEach(Entity::discard);
            item.discard();
            boat.discard();
            construct.discard();
            otherArrow.discard();
        });

        TwohSoulEnergy.set(owner, 300);
        helper.assertTrue(!TwohFistErasure.entityHit(stand, item) && item.isAlive(),
                "O67 an inactive fist must not erase");
        start(helper, owner);
        helper.assertTrue(!TwohFistErasure.entityHit(otherStand, construct) && construct.isAlive(),
                "O67 a second player's inactive Stand must not borrow the process");
        for (Entity target : List.of(item, boat, construct, otherArrow)) {
            helper.assertTrue(TwohFistErasure.entityHit(stand, target) && target.isRemoved(),
                    "O67 the active fist failed to erase " + target.getType());
        }
        for (Entity target : normalTargets) {
            helper.assertTrue(!TwohFistErasure.entityHit(stand, target) && target.isAlive(),
                    "O67 the fist erased a protected classifier verdict or own projectile: " + target.getType());
        }
        helper.assertTrue(!TwohFistErasure.entityHit(stand, other) && other.isAlive()
                        && !TwohFistErasure.entityHit(stand, otherStand) && otherStand.isAlive(),
                "O67 player and Stand targets must stay on the ordinary impact path");
        StandProofGameTests.withProtectedItem(protectedItem -> {
            var protectedDrop = helper.spawnItem(protectedItem, 2.5F, 4.0F, 2.5F);
            try {
                helper.assertTrue(!TwohFistErasure.entityHit(stand, protectedDrop) && protectedDrop.isAlive(),
                        "O67 the fist erased a stand-proof dropped item");
            } finally {
                protectedDrop.discard();
            }
        });
        helper.assertTrue(TwohSoulEnergy.get(owner) == 200, "O67 erasure must not give souls");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohFistErasureBlocks", timeoutTicks = 50)
    public static void o67BlockFistHonorsProbeAndSixteenPerSecond(GameTestHelper helper) {
        var owner = new TwohMockPlayer(helper);
        var stand = giveTwoh(helper, owner, true);
        var level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO).above(12);
        var ordinary = new ArrayList<BlockPos>();
        var oldBlocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int i = 0; i < 17; i++) {
            BlockPos pos = base.offset(i % 5, 0, i / 5);
            ordinary.add(pos);
            oldBlocks.put(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, Blocks.OBSIDIAN.defaultBlockState());
        }
        BlockPos veto = base.offset(0, 0, 5);
        BlockPos bedrock = base.offset(2, 0, 5);
        BlockPos chest = base.offset(3, 0, 5);
        BlockPos water = base.offset(4, 0, 5);
        var denied = new LinkedHashMap<BlockPos, BlockState>();
        denied.put(veto, Blocks.STONE.defaultBlockState());
        denied.put(bedrock, Blocks.BEDROCK.defaultBlockState());
        denied.put(chest, Blocks.CHEST.defaultBlockState());
        denied.put(water, Blocks.WATER.defaultBlockState());
        denied.forEach((pos, block) -> {
            oldBlocks.put(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, block);
        });

        var previousMode = TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE);
        TwohConfig.ERASE_PROTECTION_PROBE.set(EraseProbe.Mode.BREAK_EVENT);
        var probes = new ArrayList<BlockPos>();
        Consumer<BlockEvent.BreakEvent> listener = event -> {
            if (event.getPlayer() != owner) {
                return;
            }
            helper.assertTrue(EraseProbe.isProbing(), "O67 break event must be marked as a probe");
            probes.add(event.getPos().immutable());
            if (event.getPos().equals(veto)) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        onTestEnd(helper, () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            TwohConfig.ERASE_PROTECTION_PROBE.set(previousMode);
            end(owner);
            oldBlocks.forEach(level::setBlockAndUpdate);
        });

        TwohSoulEnergy.set(owner, 500);
        helper.assertTrue(!TwohFistErasure.blockHit(stand, ordinary.getFirst()),
                "O67 inactive fists must pass the impact to the ordinary block path");
        start(helper, owner);
        denied.forEach((pos, state) -> helper.assertTrue(TwohFistErasure.blockHit(stand, pos)
                        && level.getBlockState(pos).is(state.getBlock()),
                "O67 refused block impact bypassed a guard or fell through: " + state));
        helper.assertTrue(probes.equals(List.of(veto)) && !EraseProbe.isProbing(),
                "O67 permission probe reached a block entity, fluid or unbreakable block");
        level.setBlockAndUpdate(water, oldBlocks.get(water));
        for (int i = 0; i < 16; i++) {
            BlockPos pos = ordinary.get(i);
            helper.assertTrue(TwohFistErasure.blockHit(stand, pos) && level.getBlockState(pos).isAir(),
                    "O67 the fist failed an admitted obsidian erasure");
        }
        BlockPos last = ordinary.getLast();
        helper.assertTrue(TwohFistErasure.blockHit(stand, last) && level.getBlockState(last).is(Blocks.OBSIDIAN),
                "O67 the seventeenth block was erased or fell through to an ordinary stand break");
        helper.assertTrue(TwohSoulEnergy.get(owner) == 400, "O67 block erasure must not change souls");
        helper.runAfterDelay(21, () -> {
            helper.assertTrue(TwohFistErasure.blockHit(stand, last) && level.getBlockState(last).isAir()
                            && TwohSoulEnergy.get(owner) == 380,
                    "O67 next paid second must permit eligible blocks again");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohFistErasureWorldRule")
    public static void fistErasureHonorsBlockBreakRuleWithPermissionOnly(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var owner = new TwohMockPlayer(helper);
        var level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(2, 10, 2));
        BlockPos inside = center.offset(16, 0, 0);
        BlockPos outside = center.offset(17, 0, 0);
        for (int x = -16; x <= 16; x += 16) {
            for (int z = -16; z <= 16; z += 16) {
                level.getChunkAt(center.offset(x, 0, z));
            }
        }
        level.getChunkAt(outside);
        author.setPos(center.getCenter());
        owner.setPos(inside.west().getCenter());
        giveTwoh(helper, author, false);
        var stand = giveTwoh(helper, owner, true);
        TwohSoulEnergy.set(author, 100_000);
        TwohSoulEnergy.set(owner, 200);

        var request = new Request(TheWorldOverHeavenAddon.id("no_block_break"), "", Scope.AREA, Form.HELD, 16);
        var cast = TwohWorldRules.cast(author, request);
        var zone = cast.zone();
        helper.assertTrue(cast.success() && zone != null,
                "C5 fixture could not cast no_block_break: " + cast.code() + "/" + cast.failure());
        var previousMode = TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE);
        var insideBefore = level.getBlockState(inside);
        var outsideBefore = level.getBlockState(outside);
        var stone = Blocks.STONE.defaultBlockState();
        var insideProbes = new AtomicInteger();
        Consumer<LivingDestroyBlockEvent> observeProbe = event -> {
            if (event.getEntity() == owner && event.getPos().equals(inside)) {
                insideProbes.incrementAndGet();
            }
        };
        try {
            TwohConfig.ERASE_PROTECTION_PROBE.set(EraseProbe.Mode.PERMISSION_ONLY);
            level.setBlockAndUpdate(inside, stone);
            level.setBlockAndUpdate(outside, stone);
            helper.assertTrue(TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE) == EraseProbe.Mode.PERMISSION_ONLY
                            && !EraseProbe.allows(level, inside, stone, owner),
                    "C5 the installed core's permission-only probe must respect the world-rule event hook");
            helper.assertTrue(TwohWorldRules.denies(level, inside, Denial.BLOCK_BREAK, owner, null, null)
                            && !TwohWorldRules.denies(level, outside, Denial.BLOCK_BREAK, owner, null, null),
                    "C5 the world rule must protect only the stone inside its radius");
            start(helper, owner);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, LivingDestroyBlockEvent.class, observeProbe);
            try {
                helper.assertTrue(TwohFistErasure.blockHit(stand, outside) && level.getBlockState(outside).isAir(),
                        "C5 a paid fist must erase the unprotected stone with permission-only probes");
                helper.assertTrue(TwohFistErasure.blockHit(stand, inside) && level.getBlockState(inside).is(Blocks.STONE),
                        "C5 a paid fist must preserve the rule-protected stone");
                helper.assertValueEqual(insideProbes.get(), 0,
                        "C5 a rule-protected strike reached the external break-permission probe");
            } finally {
                NeoForge.EVENT_BUS.unregister(observeProbe);
            }
        } finally {
            end(owner);
            TwohConfig.ERASE_PROTECTION_PROBE.set(previousMode);
            TwohWorldRules.remove(level.getServer(), zone.id());
            level.setBlockAndUpdate(inside, insideBefore);
            level.setBlockAndUpdate(outside, outsideBefore);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohFistErasureLifetime", timeoutTicks = 50)
    public static void o67UnpaidSecondLogoutAndDeathEndTheProcess(GameTestHelper helper) {
        var unpaid = new TwohMockPlayer(helper);
        var owner = new TwohMockPlayer(helper);
        giveTwoh(helper, unpaid, false);
        giveTwoh(helper, owner, false);
        var unpaidHud = captureHud(unpaid);
        onTestEnd(helper, () -> {
            end(owner);
            end(unpaid);
        });
        TwohSoulEnergy.set(unpaid, 99);
        helper.assertTrue(TwohFistErasure.start(unpaid) == TwohFistErasure.Start.NO_SOULS
                        && TwohSoulEnergy.get(unpaid) == 99 && unpaidHud.isEmpty(),
                "O67 an unpaid opening must not start or publish a HUD");
        TwohSoulEnergy.set(unpaid, 100);
        start(helper, unpaid);
        TwohSoulEnergy.set(owner, 400);
        start(helper, owner);
        long first = TwohFistErasure.processId(owner);
        helper.assertTrue(TwohFistErasure.end(owner, first) && !TwohFistErasure.end(owner, first),
                "O67 only the active owned id can end this process");
        start(helper, owner);
        helper.assertTrue(TwohFistErasure.processId(owner) != first && !TwohFistErasure.end(owner, first),
                "O67 an old process id must not cancel a subsequent start");
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        helper.assertTrue(TwohFistErasure.processId(owner) == -1, "O67 logout must stop the process");
        start(helper, owner);
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(owner, helper.getLevel().damageSources().generic()));
        helper.assertTrue(TwohFistErasure.processId(owner) == -1, "O67 death must stop the process");
        helper.runAfterDelay(22, () -> {
            helper.assertTrue(TwohFistErasure.processId(unpaid) == -1 && TwohSoulEnergy.get(unpaid) == 0,
                    "O67 the first unpaid second must stop the process without a negative balance");
            assertHud(helper, unpaidHud.getLast(), false, 0, false);
            helper.succeed();
        });
    }

    private static StandEntity giveTwoh(GameTestHelper helper, ServerPlayer owner, boolean summon) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(),
                "O67 fixture could not give TWOH");
        if (summon) {
            helper.assertTrue(type.summon(owner, power), "O67 fixture could not summon TWOH");
        }
        return power.getSummonedStandEntity();
    }

    private static void start(GameTestHelper helper, ServerPlayer owner) {
        helper.assertTrue(TwohFistErasure.start(owner) == TwohFistErasure.Start.STARTED,
                "O67 fixture failed to start the fist process");
    }

    private static void end(ServerPlayer owner) {
        TwohFistErasure.end(owner, TwohFistErasure.processId(owner));
    }

    private static void assertHud(GameTestHelper helper, TwohOvertimePayload hud, boolean active, long cost, boolean realm) {
        helper.assertTrue(hud.kind() == TwohOvertimePayload.Kind.FIST_ERASE && hud.active() == active
                        && hud.costPerSecond() == cost && hud.realmPrice() == realm && hud.doublingPeriodSeconds() == 0
                        && hud.secondsToDoubling() == 0 && hud.refund() == 0,
                "O67 the fist HUD did not report a flat active or ended rate: " + hud);
    }

    private static List<TwohOvertimePayload> captureHud(ServerPlayer player) {
        return capture(player, TwohOvertimePayload.class, hud -> hud.kind() == TwohOvertimePayload.Kind.FIST_ERASE);
    }

    private static <P extends CustomPacketPayload> List<P> capture(ServerPlayer player, Class<P> type, Predicate<P> filter) {
        var result = new ArrayList<P>();
        player.connection = new ServerGamePacketListenerImpl(player.server, player.connection.getConnection(), player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                if (packet instanceof ClientboundCustomPayloadPacket custom && type.isInstance(custom.payload())) {
                    P payload = type.cast(custom.payload());
                    if (filter.test(payload)) {
                        result.add(payload);
                    }
                }
            }
        };
        return result;
    }

    private static void onTestEnd(GameTestHelper helper, Runnable cleanup) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
        });
    }
}
