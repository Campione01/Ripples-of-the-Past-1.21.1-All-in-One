package rotp.addons.killerqueen.btd;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import rotp.core.powersystem.PowerClass;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.history.ChainSession;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.BitesTheDustDetonateEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.time.event.TimeEraseRunningEvent;
import rotp.core.api.entity.MobAiPause;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standarrow.StandArrowEntity;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;
import com.mojang.authlib.GameProfile;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.KillerQueenChunkTickets;
import rotp.addons.killerqueen.KillerQueenConfig;
import rotp.addons.killerqueen.KillerQueenEvents;
import rotp.addons.killerqueen.KillerQueenStandProofGameTests;
import rotp.addons.killerqueen.entity.KillerQueenGuardEntity;
import rotp.addons.killerqueen.state.KillerQueenState;
import rotp.addons.killerqueen.state.KillerQueenStateService;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.server.level.ChunkTrackingView;
import rotp.addons.killerqueen.network.BtdCrackSnapshotPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * Bites the Dust's rules (DESIGN-btd.md section 6, phase A): the mark, the lodge and its free rewind, the host's
 * protection and guard, the triggers, who the blast hits, the rewind after every detonation, the held death, the
 * ways out, one bomb at a time, the settled press blast, and Killer Queen's Disabler rows.
 */
@GameTestHolder(KillerQueenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BitesTheDustSafetyGameTests {
    private static final double POSITION_EPSILON = 1.0E-4D;
    private static final int LODGE_DONE = BitesTheDustService.LODGE_TICKS + BitesTheDustService.HOLD_TICKS + 4;
    // the guard's poses of a strike back
    private static final List<Byte> STRIKES = List.of(KillerQueenGuardEntity.POSE_PUNCH, KillerQueenGuardEntity.POSE_PUNCH2,
            KillerQueenGuardEntity.POSE_BARRAGE, KillerQueenGuardEntity.POSE_HEAVY_PUNCH);
    private static final int DETONATION_DONE =
            BitesTheDustService.TRIGGER_DELAY_TICKS + BitesTheDustService.DETONATION_HOLD_TICKS + 4;
    private static boolean rewindProbeRegistered;
    private static RewindProbe activeRewindProbe;

    private BitesTheDustSafetyGameTests() {}

    @GameTest(template = "empty", batch = "btdAwayHud", timeoutTicks = 40)
    public static void summonKeyTogglesTheLodgedBarWithoutSummoning(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "away-hud");
        ServerPlayer owner = armed.owner();
        StandPower power = StandPower.get(owner);
        StandHud shown = NoSummonStandType.standHudAfterForcedUnsummon(StandHud.NONE, true);
        StandHud hidden = pressSummonKey(owner, shown);
        helper.assertTrue(!NoSummonStandType.standBarUp(hidden, power.isSummoned()),
                "The summon key did not hide the lodged skill bar.");
        assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.LODGED);
        helper.runAfterDelay(3, () -> {
            assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.LODGED);
            StandHud reopened = pressSummonKey(owner, hidden);
            helper.assertTrue(NoSummonStandType.standBarUp(reopened, power.isSummoned()),
                    "The second summon key press did not reopen the lodged skill bar.");
            assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.LODGED);
            ServerPlayer trigger = makeCompatibleMockPlayer(helper, "away-hud-hit");
            exposeToTheBlast(trigger);
            trigger.setPos(armed.host().position().add(3.0D, 0.0D, 0.0D));
            for (int i = 0; i < 3; i++) {
                hit(armed.host(), trigger, 1.0F);
            }
            assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.PENDING);
            StandHud pendingHidden = pressSummonKey(owner, reopened);
            StandHud pendingShown = pressSummonKey(owner, pendingHidden);
            helper.assertTrue(!NoSummonStandType.standBarUp(pendingHidden, power.isSummoned())
                            && pendingShown.toggle() == PowerClass.STAND,
                    "The summon key did not toggle the bar during the countdown.");
            assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.PENDING);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "btdAwayRange", timeoutTicks = 300)
    public static void aHostTicksAndCanBeTriggeredTwoThousandBlocksFromItsOwner(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "away-range");
        ServerLevel level = helper.getLevel();
        Vec3 destination = armed.host().position().add(640.0D, 0.0D, 160.0D);
        armed.host().setNoGravity(true);
        ChunkPos oldChunk = armed.host().chunkPosition();
        armed.host().setPos(destination);
        armed.owner().teleportTo(destination.x + 2000.0D, destination.y, destination.z);
        level.getChunkSource().move(armed.owner());
        int age = armed.host().tickCount;
        int[] rewinds = countRewinds(helper, armed.owner());
        helper.startSequence()
                .thenExecuteAfter(3, () -> {
                    assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.LODGED);
                    awaitHostChunk(helper, armed.owner(), armed.host(), level);
                })
                .thenWaitUntil(() -> assertHostTicks(helper, armed, armed.host(), level, age))
                .thenExecute(() -> {
                    helper.assertTrue(armed.host().distanceTo(armed.owner()) >= 2000.0D,
                            "Fixture: the owner did not travel 2,000 blocks from the host.");
                    assertOnlyHostTicket(helper, armed.owner(), level, armed.host().chunkPosition());
                    helper.assertTrue(!armed.host().chunkPosition().equals(oldChunk),
                            "Fixture: the host did not change chunks.");
                    ServerPlayer trigger = makeCompatibleMockPlayer(helper, "away-range-hit");
                    exposeToTheBlast(trigger);
                    holdHealth(trigger, 200.0D);
                    Vec3 beside = armed.host().position().add(3.0D, 0.0D, 0.0D);
                    trigger.teleportTo(beside.x, beside.y, beside.z);
                    hit(armed.host(), trigger, 1.0F);
                    hit(armed.host(), trigger, 1.0F);
                    assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.LODGED);
                    hit(armed.host(), trigger, 1.0F);
                    assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.PENDING);
                    helper.assertTrue(trigger.getUUID().equals(BitesTheDustService.pendingTriggerForTests(
                                    level.getServer(), armed.owner().getUUID())),
                            "The third hit did not arm the countdown for the player who attacked the host.");
                })
                .thenWaitUntil(() -> {
                    ServerPlayer owner = level.getServer().getPlayerList().getPlayer(armed.owner().getUUID());
                    helper.assertTrue(owner != null && rewinds[0] > 0 && BitesTheDustService.loops(owner) == 1
                                    && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED,
                            "The distant trigger did not complete one loop. Rewinds=" + rewinds[0]
                                    + ", loops=" + BitesTheDustService.loops(armed.owner())
                                    + ", phase=" + BitesTheDustService.phase(armed.owner())
                                    + ", pending age=" + BitesTheDustService.pendingAgeForTests(
                                            level.getServer(), armed.owner().getUUID()));
                })
                .thenWaitUntil(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(level.getServer()),
                        "The landing's protection is still on."))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "btdAwayDimensions", timeoutTicks = 650)
    public static void theOwnerCanLeaveAndTheHostTicksInAnEmptyDimension(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "away-dimension");
        ServerLevel overworld = helper.getLevel();
        ServerLevel nether = overworld.getServer().getLevel(Level.NETHER);
        Vec3 home = armed.owner().position();
        armed.owner().teleportTo(nether, 8.5D, 132.0D, 8.5D, 0.0F, 0.0F);
        int overworldAge = armed.host().tickCount;
        LivingEntity[] traveller = new LivingEntity[1];
        int[] netherAge = new int[1];
        List<HostTicket> overworldTickets = new ArrayList<>();
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(armed.owner().level() == nether, "Fixture: the owner did not enter the Nether.");
                    assertHostTicks(helper, armed, armed.host(), overworld, overworldAge);
                    overworldTickets.addAll(hostTickets(overworld.getServer(), armed.owner().getUUID()));
                    armed.owner().teleportTo(overworld, home.x, home.y, home.z, 0.0F, 0.0F);
                    armed.host().setNoGravity(true);
                    traveller[0] = (LivingEntity) armed.host().changeDimension(new DimensionTransition(nether,
                            new Vec3(48.5D, 132.0D, 48.5D), Vec3.ZERO, 0.0F, 0.0F, DimensionTransition.DO_NOTHING));
                    helper.assertTrue(traveller[0] != null && traveller[0] != armed.host(),
                            "Fixture: the host did not move to the Nether.");
                    netherAge[0] = traveller[0].tickCount;
                    onTestFinished(helper, traveller[0]::discard);
                })
                .thenExecuteAfter(3, () -> {
                    assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.LODGED);
                    awaitHostChunk(helper, armed.owner(), traveller[0], nether);
                })
                .thenWaitUntil(() -> assertHostTicks(helper, armed, traveller[0], nether, netherAge[0]))
                .thenExecute(() -> {
                    helper.assertTrue(overworldTickets.equals(List.of(new HostTicket(overworld,
                                    armed.host().chunkPosition(), 31))),
                            "The Overworld host lost its ticket when its owner entered the Nether.");
                    assertOnlyHostTicket(helper, armed.owner(), nether, traveller[0].chunkPosition());
                    netherAge[0] = traveller[0].tickCount;
                })
                .thenExecuteAfter(325, () -> {
                    helper.assertTrue(nether.players().isEmpty(), "Fixture: a player was still ticking the Nether.");
                    assertHostTicks(helper, armed, traveller[0], nether, netherAge[0] + 310);
                    assertOnlyHostTicket(helper, armed.owner(), nether, traveller[0].chunkPosition());
                    helper.assertTrue(BitesTheDustService.removeVictim(armed.owner())
                                    && hostTickets(overworld.getServer(), armed.owner().getUUID()).isEmpty(),
                            "Recalling across dimensions left a host ticket behind.");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "btdAwayHostDeath", timeoutTicks = 40)
    public static void hostDeathReleasesTheLodgeTicket(GameTestHelper helper) {
        verifyHostTicketRelease(helper, "away-host-death", BitesTheDustService.EndCause.HOST_LOST,
                armed -> armed.host().kill());
    }

    @GameTest(template = "empty", batch = "btdAwayHostRemoval", timeoutTicks = 40)
    public static void discardingTheHostReleasesTheLodgeTicket(GameTestHelper helper) {
        verifyHostTicketRelease(helper, "away-host-removed", BitesTheDustService.EndCause.HOST_LOST,
                armed -> armed.host().discard());
    }

    @GameTest(template = "empty", batch = "btdAwayLogout", timeoutTicks = 40)
    public static void ownerLogoutReleasesTheLodgeTicket(GameTestHelper helper) {
        verifyHostTicketRelease(helper, "away-logout", BitesTheDustService.EndCause.OWNER_LOGOUT,
                armed -> disconnect(armed.owner(), "BTD away logout test"));
    }

    @GameTest(template = "empty", batch = "btdAwayLifetime", timeoutTicks = 40)
    public static void markLifetimeReleasesTheLodgeTicket(GameTestHelper helper) {
        verifyHostTicketRelease(helper, "away-lifetime", BitesTheDustService.EndCause.LIFETIME, armed -> {
            BitesTheDustService.Run run = BitesTheDustService.run(armed.owner());
            run.markGameTime = helper.getLevel().getGameTime() - KillerQueenConfig.markLifetimeTicks();
        });
    }

    @GameTest(template = "empty", batch = "btdAwaySession", timeoutTicks = 40)
    public static void closingTheHistorySessionReleasesTheLodgeTicket(GameTestHelper helper) {
        verifyHostTicketRelease(helper, "away-session", BitesTheDustService.EndCause.SESSION_CLOSED,
                armed -> BitesTheDustService.sessionOf(armed.owner()).close());
    }

    @GameTest(template = "empty", batch = "btdMarkBudget", timeoutTicks = 40)
    public static void aBudgetClosedMarkTellsItsOwnerOnce(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "kq-budget");
        ServerPlayer owner = armed.owner();
        ServerPlayer witness = makeCompatibleMockPlayer(helper, "kq-witness");
        HistorySession session = BitesTheDustService.sessionOf(owner);
        List<HostTicket> tickets = hostTickets(owner.getServer(), owner.getUUID());
        List<BitesTheDustService.EndCause> ends = watchEndCauses(helper, owner);
        onTestFinished(helper, () -> HistorySettings.setMemoryCapForTest(null));
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(session != null && session.state() == HistorySession.State.OPEN,
                    "fixture: the lodged mark never opened");
            HistorySettings.setMemoryCapForTest(1L);
            setFixtureBlock(helper, helper.absolutePos(new BlockPos(1, 1, 4)), Blocks.EMERALD_BLOCK.defaultBlockState());
        });
        helper.runAfterDelay(8, () -> {
            HistorySettings.setMemoryCapForTest(null);
            helper.assertTrue(session.closeReason() == HistoryCloseReason.BUDGET,
                    "fixture: expected budget closure, got " + session.closeReason());
            assertReleasedHostTicket(helper, owner, tickets, ends, BitesTheDustService.EndCause.SESSION_CLOSED);
            helper.assertTrue(!KillerQueenAddon.state(owner).hasBitesTheDustMarker()
                            && !KillerQueenAddon.state(owner).hasBitesTheDustVictim(),
                    "A budget closure left the time mark or host behind");
            helper.assertTrue(BitesTheDustService.markTime(owner), "fixture: could not mark again");
            HistorySession next = BitesTheDustService.sessionOf(owner);
            WorldHistory.barrier(owner.getServer(), KillerQueenAddon.id("test_mark_interrupted"));
            helper.assertTrue(next != null && next.closeReason() == HistoryCloseReason.BARRIER,
                    "fixture: the barrier did not interrupt the new mark");
        });
        helper.runAfterDelay(13, () -> {
            List<String> messages = historyMessages(owner);
            helper.assertTrue(messages.equals(List.of("rotp_zkq.bites_the_dust.mark_closed_budget",
                            "rotp_zkq.bites_the_dust.mark_closed")) && historyMessages(witness).isEmpty()
                            && !KillerQueenAddon.state(owner).hasBitesTheDustMarker(),
                    "Each lost mark must tell only its owner why, once: " + messages);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "btdAwayStandLost", timeoutTicks = 40)
    public static void losingKillerQueenReleasesTheLodgeTicket(GameTestHelper helper) {
        verifyHostTicketRelease(helper, "away-stand-lost", BitesTheDustService.EndCause.STAND_LOST,
                armed -> helper.assertTrue(StandPowerTransitions.clear(StandPower.get(armed.owner()),
                                new StandPowerTransitions.TransitionContext(KillerQueenAddon.id("away_game_test"),
                                        armed.owner())).applied(),
                        "Fixture: the Stand removal was refused."));
    }

    // test 1: the mark opens a whole-world session; remov_mark and the owner's logout close it
    @GameTest(template = "empty", batch = "btdMark", timeoutTicks = 40)
    public static void theMarkOpensASessionThatItsRemovalAndALogoutClose(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-mark-owner");
        helper.assertTrue(BitesTheDustService.markTime(owner), "The mark was refused.");
        HistorySession session = BitesTheDustService.sessionOf(owner);
        helper.assertTrue(session != null && KillerQueenAddon.state(owner).hasBitesTheDustMarker(),
                "The mark opened no session.");
        helper.assertTrue(!BitesTheDustService.markTime(owner), "A second mark was taken over the first.");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(session.state() == HistorySession.State.OPEN, "The mark's session never sampled.");
            helper.assertTrue(BitesTheDustService.removeTimeMarker(owner)
                            && session.state() == HistorySession.State.CLOSED
                            && !KillerQueenAddon.state(owner).hasBitesTheDustMarker(),
                    "remov_mark left the session or the mark.");
            helper.assertTrue(BitesTheDustService.markTime(owner), "A new mark was refused.");
            HistorySession second = BitesTheDustService.sessionOf(owner);
            disconnect(owner, "BTD mark test logout");
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(second != null && second.state() == HistorySession.State.CLOSED,
                        "The owner's logout left his session open.");
                helper.succeed();
            });
        });
    }

    // test 2: the lodge takes 30 ticks, then the world goes back to the mark with Killer Queen in the host; the user
    // cannot use Killer Queen while it is lodged; after the recall no second lodge comes without a new mark
    @GameTest(template = "empty", batch = "btdLodge", timeoutTicks = 200)
    public static void theLodgeRewindsTheWorldToTheMarkWithKillerQueenInTheHost(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-lodge-owner");
        StandPower power = StandPower.get(owner);
        Vec3 markPlace = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        owner.teleportTo(markPlace.x, markPlace.y, markPlace.z);
        int[] rewinds = countRewinds(helper, owner);
        ServerPlayer exempt = freshKillerQueen(helper, "kq-lodge-exempt");
        Vec3 exemptPlace = markPlace.add(6.0D, 0.0D, 0.0D);
        exempt.teleportTo(exemptPlace.x, exemptPlace.y, exemptPlace.z);
        Cow removed = helper.spawnWithNoFreeWill(EntityType.COW, 4, 2, 4);
        removed.setNoGravity(true);
        UUID removedId = removed.getUUID();
        onTestFinished(helper, () -> {
            Entity returned = helper.getLevel().getEntity(removedId);
            if (returned != null) {
                returned.discard();
            }
        });
        BlockPos keptBlock = helper.absolutePos(new BlockPos(2, 1, 4));
        setFixtureBlock(helper, keptBlock, Blocks.STONE.defaultBlockState());
        Cow free = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 4);
        RewindProbe probe = watchRewindImmunity(helper, owner, Set.of(exempt.getUUID(), free.getUUID()), removedId,
                keptBlock);
        helper.assertTrue(BitesTheDustService.markTime(owner), "The mark was refused.");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        var announcement = BitesTheDustZeroGameTests.watch(helper, owner, host);
        helper.runAfterDelay(2, () -> {
            probe.changedAt = helper.getLevel().getGameTime();
            exempt.getInventory().setItem(0, new ItemStack(Items.COPPER_INGOT, 5));
            removed.discard();
            helper.getLevel().setBlockAndUpdate(keptBlock, Blocks.GOLD_BLOCK.defaultBlockState());
            Vec3 walked = markPlace.add(4.0D, 0.0D, 0.0D);
            owner.teleportTo(walked.x, walked.y, walked.z);
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power)
                            && power.getSummonedStandEntity() != null,
                    "fixture: Killer Queen could not be summoned.");
            power.getSummonedStandEntity().summonLockTicks = 0;
            helper.assertTrue(BitesTheDustService.startLodge(owner, host)
                            && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGING,
                    "The lodge did not start.");
            helper.runAfterDelay(BitesTheDustService.LODGE_TICKS + 5, () -> {
                helper.assertTrue(BitesTheDustService.phase(owner) == BitesTheDustService.Phase.HOLD_LODGE,
                        "fixture: not in the hold before the rewind: " + BitesTheDustService.phase(owner));
                announcement.run();
                assertHeld(helper, owner, host, true);
                assertHeld(helper, exempt, free, false);
            });
            helper.runAfterDelay(LODGE_DONE, () -> {
                ServerPlayer back = owner.getServer().getPlayerList().getPlayer(owner.getUUID());
                StandPower backPower = StandPower.get(back);
                assertHeld(helper, back, (Cow) helper.getLevel().getEntity(host.getUUID()), true);
                assertHeld(helper, exempt, free, false);
                helper.assertTrue(BitesTheDustService.phase(back) == BitesTheDustService.Phase.LODGED
                                && host.getUUID().equals(BitesTheDustService.hostOf(back))
                                && KillerQueenAddon.state(back).hasBitesTheDustVictim()
                                && rewinds[0] >= 1,
                        "The lodge did not land with Killer Queen in the host (rewinds " + rewinds[0] + ").");
                helper.assertTrue(back.position().distanceTo(markPlace) < 0.5D,
                        "The lodge's free rewind did not take the user back to the mark: " + back.position());
                helper.assertTrue(owner.getServer().getPlayerList().getPlayer(exempt.getUUID()) == exempt
                                && exempt.getInventory().getItem(0).is(Items.COPPER_INGOT),
                        "The lodged rewind replaced its exempt player's state.");
                helper.assertTrue(helper.getLevel().getEntity(removedId) == null,
                        "The lodged rewind recreated an exempt absent entity.");
                probe.assertLanding(helper, exempt);
                helper.assertTrue(probe.atLanding(probe.absentPoints),
                        "The lodged rewind did not query the absent UUID at its exact mark.");
                helper.assertTrue(backPower.getSummonedStandEntity() == null
                                && backPower.isAbilityOnCooldown(KillerQueenAddon.PUT_DUST_NAME),
                        "Killer Queen stayed with its user, or the lodge cost no cooldown.");
                for (String name : List.of(KillerQueenAddon.PRIMARY_BOMB_NAME, KillerQueenAddon.SHEER_HEART_NAME,
                        KillerQueenAddon.TIME_MARK_NAME, "punch")) {
                    Ability ability = backPower.getAbility(name);
                    helper.assertTrue(ability != null
                                    && (AbilityRefusals.refusal(ability, backPower) != null
                                            || !ability.checkSpecificConditions(backPower).isPositive()),
                            "A lodged Killer Queen still allowed " + name + ".");
                }
                Ability quit = backPower.getAbility(KillerQueenAddon.QUIT_DUST_NAME);
                // T9: the landing's second takes no input, the recall's neither
                helper.assertTrue(quit != null && AbilityRefusals.refusal(quit, backPower) != null,
                        "The recall was taken during the landing's protection.");
                helper.runAfterDelay(BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 2, () -> {
                    helper.assertTrue(AbilityRefusals.refusal(quit, backPower) == null,
                            "The recall was refused while lodged.");
                    helper.assertTrue(BitesTheDustService.removeVictim(back)
                                    && BitesTheDustService.phase(back) == null
                                    && backPower.getSummonedStandEntity() != null,
                            "The recall did not end Bites the Dust with Killer Queen back out.");
                    helper.assertTrue(!BitesTheDustService.startLodge(back, host),
                            "A second lodge came without a new mark.");
                    host.discard();
                    free.discard();
                    disconnect(back, "BTD lodge test complete");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "btdWorldEffects", timeoutTicks = 110)
    public static void worldEffectCancelsTheArmedBitesTheDustAnchor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerLevel other = level.getServer().getLevel(Level.NETHER);
        ServerPlayer owner = freshKillerQueen(helper, "kq-c8-anchor");
        owner.setGameMode(GameType.SURVIVAL);
        BlockPos start = helper.absolutePos(new BlockPos(1, 2, 1));
        owner.teleportTo(start.getX() + 0.5D, start.getY(), start.getZ() + 0.5D);
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        Cow actor = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 3);
        onTestFinished(helper, () -> {
            BitesTheDustService.end(owner, BitesTheDustService.EndCause.OWNER_LOGOUT);
            host.discard();
            actor.discard();
        });
        StandPower power = StandPower.get(owner);
        BlockPos changedAfterMark = new BlockPos(2, 1, 3);
        int[] rewinds = countRewinds(helper, owner);
        helper.assertTrue(other != null && other != level, "Fixture: no second dimension.");
        helper.assertTrue(BitesTheDustService.markTime(owner) && worldEffectsFor(level, owner).isEmpty(),
                "The unarmed time mark was refused or listed as an armed rewind anchor.");

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    helper.setBlock(changedAfterMark, Blocks.GOLD_BLOCK);
                    power.setStamina(power.getMaxStamina());
                    helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power)
                                    && BitesTheDustService.startLodge(owner, host),
                            "Fixture: the lodge did not start.");
                    helper.assertTrue(worldEffectsFor(level, owner).isEmpty(),
                            "The unpaid lodge flight was listed as an armed rewind anchor.");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        BitesTheDustService.phase(owner) == BitesTheDustService.Phase.HOLD_LODGE,
                        "The lodge did not reach its paid, armed hold."))
                .thenExecute(() -> {
                    HistorySession session = BitesTheDustService.sessionOf(owner);
                    List<WorldEffects.Entry> entries = worldEffectsFor(level, owner);
                    helper.assertTrue(entries.size() == 1, "The paid Bites the Dust anchor was not listed exactly once.");
                    WorldEffects.Entry anchor = entries.getFirst();
                    helper.assertTrue(anchor.owner() == owner && anchor.type() == WorldEffects.Type.REWIND_ANCHOR
                                    && anchor.name().equals(Component.translatable("rotp_zkq.ability.bite_the_dust"))
                                    && anchor.magnitude() != null && anchor.magnitude().value() >= 0.0D
                                    && anchor.magnitude().unit().equals("ticks") && anchor.bounds() == null
                                    && anchor.canCancel() && !anchor.canAlter(),
                            "The armed anchor's listed owner, type, name, magnitude or operations are incorrect.");
                    helper.assertTrue(WorldEffects.find(level, anchor.key()).isPresent()
                                    && worldEffectsFor(other, owner).isEmpty()
                                    && WorldEffects.find(other, anchor.key()).isEmpty(),
                            "The anchor key was unstable or exposed in another dimension.");

                    float paidStamina = power.getStamina();
                    int cooldown = power.getAbilityCooldown(KillerQueenAddon.PUT_DUST_NAME);
                    helper.assertTrue(paidStamina < power.getMaxStamina() && cooldown > 0,
                            "Fixture: the lodge had neither spent stamina nor retained a positive cooldown.");
                    helper.assertTrue(!anchor.alter(actor, 1.0D)
                                    && BitesTheDustService.sessionOf(owner) == session
                                    && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.HOLD_LODGE
                                    && host.getUUID().equals(BitesTheDustService.hostOf(owner))
                                    && power.getStamina() == paidStamina
                                    && power.getAbilityCooldown(KillerQueenAddon.PUT_DUST_NAME) == cooldown,
                            "Refused alteration mutated the native anchor or its bill.");

                    boolean cancelled = anchor.cancel(actor);
                    boolean terminated = BitesTheDustService.phase(owner) == null
                            && session.state() == HistorySession.State.CLOSED
                            && !KillerQueenAddon.state(owner).hasBitesTheDustMarker()
                            && hostTickets(level.getServer(), owner.getUUID()).isEmpty()
                            && WorldEffects.find(level, anchor.key()).isEmpty();
                    boolean costUnchanged = power.getStamina() == paidStamina
                            && power.getAbilityCooldown(KillerQueenAddon.PUT_DUST_NAME) == cooldown;
                    if (!cancelled || !terminated) {
                        BitesTheDustService.end(owner, BitesTheDustService.EndCause.OWNER_LOGOUT);
                    }

                    // Let the shared protection expire before the next batch, even when cancellation fails.
                    int waitTicks = BitesTheDustService.HOLD_TICKS
                            + BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 4;
                    helper.runAfterDelay(waitTicks, () -> {
                        helper.assertTrue(cancelled, "The armed anchor refused cancellation.");
                        helper.assertTrue(terminated, "World effect cancellation did not terminate the native anchor.");
                        helper.assertTrue(costUnchanged,
                                "World effect cancellation refunded stamina or changed the lodge cooldown.");
                        helper.assertTrue(rewinds[0] == 0
                                        && level.getBlockState(helper.absolutePos(changedAfterMark)).is(Blocks.GOLD_BLOCK),
                                "The cancelled anchor rewound the world.");
                        helper.assertTrue(BitesTheDustService.armBitesTheDust(owner, host.getUUID(),
                                        level.getGameTime(), level.dimension().location()),
                                "Fixture: a second Bites the Dust anchor could not be armed.");
                        helper.runAfterDelay(2, () -> {
                            List<WorldEffects.Entry> next = worldEffectsFor(level, owner);
                            helper.assertTrue(next.size() == 1 && !next.getFirst().key().equals(anchor.key())
                                            && !anchor.cancel(actor) && WorldEffects.find(level, next.getFirst().key()).isPresent(),
                                    "A stale occurrence key could cancel the replacement anchor.");
                            helper.assertTrue(next.getFirst().cancel(actor), "The replacement anchor could not be cleaned up.");
                            helper.succeed();
                        });
                    });
                });
    }

    private static List<WorldEffects.Entry> worldEffectsFor(ServerLevel level, ServerPlayer owner) {
        return WorldEffects.list(level).stream()
                .filter(entry -> entry.key().modId().equals(KillerQueenAddon.MOD_ID) && entry.owner() == owner)
                .toList();
    }

    // test 2: an interrupted lodge sets nothing and costs nothing
    @GameTest(template = "empty", batch = "btdLodge", timeoutTicks = 60)
    public static void anInterruptedLodgeSetsNothingAndCostsNothing(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-lodge-cut");
        StandPower power = StandPower.get(owner);
        owner.teleportTo(helper.absolutePos(new BlockPos(1, 2, 1)).getX() + 0.5D,
                helper.absolutePos(new BlockPos(1, 2, 1)).getY(),
                helper.absolutePos(new BlockPos(1, 2, 1)).getZ() + 0.5D);
        helper.assertTrue(BitesTheDustService.markTime(owner), "The mark was refused.");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        helper.runAfterDelay(2, () -> {
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power), "fixture: no summon.");
            float stamina = power.getStamina();
            helper.assertTrue(BitesTheDustService.startLodge(owner, host), "The lodge did not start.");
            helper.runAfterDelay(10, () -> {
                host.kill();
                helper.runAfterDelay(4, () -> {
                    helper.assertTrue(BitesTheDustService.phase(owner) == BitesTheDustService.Phase.MARKED
                                    && !KillerQueenAddon.state(owner).hasBitesTheDustVictim()
                                    && power.getStamina() >= stamina
                                    && !power.isAbilityOnCooldown(KillerQueenAddon.PUT_DUST_NAME),
                            "An interrupted lodge set the host or cost its stamina or cooldown.");
                    BitesTheDustService.removeTimeMarker(owner);
                    disconnect(owner, "BTD lodge cut test complete");
                    helper.succeed();
                });
            });
        });
    }

    // test 4: every attack on the host is cancelled; the guard comes out, blocks, strikes back, keeps by the host,
    // and goes back in after 100 quiet ticks; the user's blow triggers nothing (the world's harm: G7 test below)
    @GameTest(template = "empty", batch = "btdGuard", timeoutTicks = 260)
    public static void theHostIsProtectedAndItsGuardBlocksThenStrikesBack(GameTestHelper helper) {
        Armed armed = arm(helper, "kq-guard-owner");
        bigHost(armed.host());
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 1);
        zombie.setPos(armed.host().position().add(1.5D, 0.0D, 0.0D));
        float hostHealth = armed.host().getHealth();
        armed.host().invulnerableTime = 0;
        boolean applied = armed.host().hurt(helper.getLevel().damageSources().mobAttack(zombie), 4.0F);
        armed.host().invulnerableTime = 0;
        armed.host().hurt(helper.getLevel().damageSources().playerAttack(armed.owner()), 4.0F);
        KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
        helper.assertTrue(!applied && Float.compare(armed.host().getHealth(), hostHealth) == 0,
                "Damage reached the host.");
        helper.assertTrue(guard != null && guard.guardPose() == KillerQueenGuardEntity.POSE_BLOCK,
                "The guard did not come out to block.");
        helper.assertTrue(guard.skinId().equals(BitesTheDustService.skinOf(armed.owner())),
                "The guard does not wear its user's Killer Queen skin: " + guard.skinId());
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(helper.getLevel().getServer(),
                        armed.owner().getUUID()) < 0,
                "A blow set off Bites the Dust.");
        float zombieHealth = zombie.getHealth();
        helper.runAfterDelay(30, () -> {
            KillerQueenGuardEntity out = BitesTheDustService.guardOf(armed.owner());
            helper.assertTrue(zombie.getHealth() < zombieHealth,
                    "The guard did not strike back after its block: zombie " + zombie.getHealth() + "/"
                            + zombieHealth + " at " + zombie.position() + ", host at " + armed.host().position()
                            + ", guard " + (out == null ? "gone" : "pose " + out.guardPose() + " at " + out.position()
                                    + ", " + out.distanceTo(zombie) + " from the zombie"));
            helper.assertTrue(out != null && out.distanceTo(armed.host()) <= BitesTheDustGuard.FOLLOW_DISTANCE + 2.0D
                            && List.of(KillerQueenGuardEntity.POSE_PUNCH, KillerQueenGuardEntity.POSE_PUNCH2,
                                    KillerQueenGuardEntity.POSE_BARRAGE, KillerQueenGuardEntity.POSE_HEAVY_PUNCH,
                                    KillerQueenGuardEntity.POSE_IDLE, KillerQueenGuardEntity.POSE_BLOCK)
                                    .contains(out.guardPose()),
                    "The guard left the host or used something but a melee pose.");
            zombie.discard();
            helper.runAfterDelay(BitesTheDustGuard.QUIET_TICKS + 10, () -> {
                helper.assertTrue(BitesTheDustService.guardOf(armed.owner()) == null,
                        "The guard did not go back in after the quiet ticks.");
                armed.end();
                helper.succeed();
            });
        });
    }

    // test 5: a player's third hit sets it off, the second does not (G8: from any distance, see
    // aPlayersThirdAttackFromAnyDistanceBlowsUpInsideHim); a stay within 2 blocks for 100 ticks does; a creature's hits
    // below their share (G7: a fifth of the host's health) never
    @GameTest(template = "empty", batch = "btdTriggers", timeoutTicks = 160)
    public static void aThirdHitInRangeOrAStayOfOneHundredTicksSetsItOff(GameTestHelper helper) {
        Armed armed = arm(helper, "kq-trigger-owner");
        bigHost(armed.host());
        MinecraftServer server = helper.getLevel().getServer();
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 1);
        for (int hit = 0; hit < 4; hit++) {
            armed.host().invulnerableTime = 0;
            armed.host().hurt(helper.getLevel().damageSources().mobAttack(zombie), 1.0F);
        }
        zombie.discard();
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, armed.owner().getUUID()) < 0,
                "A creature's hits set it off.");
        ServerPlayer near = makeCompatibleMockPlayer(helper, "kq-trigger-near");
        exposeToTheBlast(near);
        near.setPos(armed.host().position().add(4.0D, 0.0D, 0.0D));
        for (int hit = 0; hit < 2; hit++) {
            armed.host().invulnerableTime = 0;
            armed.host().hurt(helper.getLevel().damageSources().playerAttack(near), 1.0F);
        }
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, armed.owner().getUUID()) < 0,
                "The second hit set it off.");
        armed.host().invulnerableTime = 0;
        armed.host().hurt(helper.getLevel().damageSources().playerAttack(near), 1.0F);
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, armed.owner().getUUID()) >= 0,
                "The third hit in range did not set it off.");
        BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
        disconnect(near, "BTD trigger test");
        armed.end();

        Armed stay = arm(helper, "kq-stay-owner");
        // the host drops to the floor first; the mock player does not fall
        helper.runAfterDelay(10, () -> stayAfterTheHostLanded(helper, server, stay));
    }

    private static void stayAfterTheHostLanded(GameTestHelper helper, MinecraftServer server, Armed stay) {
        ServerPlayer stayer = makeCompatibleMockPlayer(helper, "kq-stayer");
        exposeToTheBlast(stayer);
        // a teleport, so that the mock connection's resend of an unconfirmed teleport keeps him there
        Vec3 beside = stay.host().position().add(1.5D, 0.0D, 0.0D);
        stayer.teleportTo(beside.x, beside.y, beside.z);
        helper.runAfterDelay(BitesTheDustService.STAY_TICKS - 2, () -> {
            helper.assertTrue(BitesTheDustService.phase(stay.owner()) == BitesTheDustService.Phase.LODGED,
                    "A stay set it off before 100 ticks, or the run ended: phase "
                            + BitesTheDustService.phase(stay.owner()));
            helper.runAfterDelay(4, () -> {
                helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, stay.owner().getUUID()) >= 0,
                        "A stay of 100 ticks within 2 blocks did not set it off: phase "
                                + BitesTheDustService.phase(stay.owner()) + ", the stayer at " + stayer.position()
                                + " (set " + beside + "), the host at " + stay.host().position() + " removed "
                                + stay.host().isRemoved() + ", "
                                + "in the player list " + (server.getPlayerList().getPlayer(stayer.getUUID()) != null)
                                + ", the owner " + (server.getPlayerList().getPlayer(stay.owner().getUUID()) != null));
                BitesTheDustService.end(stay.owner(), BitesTheDustService.EndCause.RECALL);
                disconnect(stayer, "BTD stay test");
                stay.end();
                helper.succeed();
            });
        });
    }

    // owner G7 (A): a player within 2 blocks of the host at a landing is not counted until he has been out of them for
    // longer than the grace; then his stay sets it off as anyone's (pass 3's loop of a survivor beside the host)
    @GameTest(template = "empty", batch = "btdStayLanding", timeoutTicks = 400)
    public static void aStayerAtTheLandingMustLeaveBeforeHisStayCounts(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer stayer = makeCompatibleMockPlayer(helper, "kq-stay-landing");
        holdHealth(stayer, 200.0D);
        Armed armed = arm(helper, "kq-stay-landing-owner");
        UUID ownerUuid = armed.owner().getUUID();
        // beside the host before the mark's sample, at the end of this tick: the landing puts him back there
        Vec3 beside = armed.host().position().add(1.5D, 0.0D, 0.0D);
        stayer.teleportTo(beside.x, beside.y, beside.z);
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), stayer));
        helper.runAfterDelay(2 + DETONATION_DONE, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            ServerPlayer back = server.getPlayerList().getPlayer(stayer.getUUID());
            LivingEntity host = hostNow(helper, armed);
            // the rewind's host is a new object with its goals back: it would wander off
            if (host instanceof net.minecraft.world.entity.Mob mob) {
                mob.removeFreeWill();
            }
            helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1 && back != null
                            && back.isAlive() && host != null
                            && back.position().distanceTo(host.position()) <= BitesTheDustService.STAY_DISTANCE,
                    "fixture: the loop did not land with the stayer alive beside the host: "
                            + (back != null ? back.position() + " host " + (host != null ? host.position() : null)
                                    : "gone"));
            helper.runAfterDelay(BitesTheDustService.STAY_TICKS + 10, () -> {
                helper.assertTrue(BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED
                                && BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                        "A stayer at the landing set it off again without leaving: phase "
                                + BitesTheDustService.phase(owner));
                Vec3 away = host.position().add(3.5D, 0.0D, 0.0D);
                back.teleportTo(away.x, away.y, away.z);
                helper.runAfterDelay(BitesTheDustService.GRACE_TICKS + 3, () -> {
                    Vec3 again = host.position().add(1.5D, 0.0D, 0.0D);
                    back.teleportTo(again.x, again.y, again.z);
                    helper.runAfterDelay(BitesTheDustService.STAY_TICKS + 4, () -> {
                        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) >= 0,
                                "Having left and come back, his stay of 100 ticks did not set it off: phase "
                                        + BitesTheDustService.phase(owner) + ", at " + back.position()
                                        + ", host " + host.position());
                        BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                        disconnect(back, "BTD stay landing test");
                        disconnect(owner, "BTD stay landing test");
                        host.discard();
                        armed.host().discard();
                        helper.succeed();
                    });
                });
            });
        });
    }

    // owner G7: the user himself never sets his bomb off: not by eye contact with the host, not by staying beside it,
    // not by attacks on the host or the guard; the guard blocks him and never strikes him
    @GameTest(template = "empty", batch = "btdUser", timeoutTicks = 260)
    public static void theUserNeverSetsItOffByAttacksEyeContactOrStay(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-user-owner");
        ServerPlayer owner = armed.owner();
        UUID ownerUuid = owner.getUUID();
        // in Survival: a Creative player never sets it off for a reason of his own
        holdHealth(owner, 20.0D);
        float health = owner.getHealth();
        // The only mob in this scene before the guard appears is the passive host. Keep melee
        // from stray vanilla monsters out of the health measurement, never a blow from the guard.
        listen(helper, EventPriority.HIGHEST, LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() != owner) {
                return;
            }
            DamageSource source = event.getSource();
            LOGGER.warn("BTD owner safety: {} damage from {}, direct {}, causing {}, tick {}",
                    event.getAmount(), source, source.getDirectEntity(), source.getEntity(), helper.getTick());
            if (source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK)
                    && source.getDirectEntity() instanceof Monster attacker && source.getEntity() == attacker
                    && attacker.getTarget() == owner
                    && EntityType.getKey(attacker.getType()).getNamespace().equals("minecraft")) {
                event.setCanceled(true);
            }
        });
        // the host drops to the floor first, as in the stay test
        helper.runAfterDelay(10, () -> {
            Cow host = armed.host();
            Vec3 beside = host.position().add(1.5D, 0.0D, 0.0D);
            owner.teleportTo(beside.x, beside.y, beside.z);
            host.setYRot(-90.0F);
            host.setYHeadRot(-90.0F);
            owner.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, host.getEyePosition());
            helper.assertTrue(BitesTheDustService.eyeContact(owner, host),
                    "fixture: the user and the host are not eye to eye.");
            helper.runAfterDelay(BitesTheDustService.GAZE_TICKS + 10, () -> {
                helper.assertTrue(BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED
                                && BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                        "The user's own eye contact or stay set it off: phase " + BitesTheDustService.phase(owner)
                                + ", eye contact " + BitesTheDustService.eyeContact(owner, host) + ", "
                                + owner.position().distanceTo(host.position()) + " blocks from the host");
                owner.attack(host);
                KillerQueenGuardEntity guard = BitesTheDustService.guardOf(owner);
                helper.assertTrue(guard != null, "The guard did not come out for the user's blow.");
                owner.attack(host);
                owner.attack(host);
                for (int blow = 0; blow < 3; blow++) {
                    owner.attack(guard);
                }
                helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                        "The user's own attacks set it off.");
                helper.runAfterDelay(30, () -> {
                    // his health and the guard's pose both show a blow on him
                    KillerQueenGuardEntity out = BitesTheDustService.guardOf(owner);
                    helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0
                                    && owner.getHealth() >= health
                                    && (out == null || !STRIKES.contains(out.guardPose())),
                            "The guard struck the user, or his attacks set it off later: health " + owner.getHealth()
                                    + " of " + health + ", guard " + (out == null ? "in" : "pose " + out.guardPose()));
                    armed.end();
                    helper.succeed();
                });
            });
        });
    }

    // owner G7 (D2): a player host never sets his own bomb off (his blows on his guard, damage credited to himself), is
    // never the trigger nor in the blast, and the guard never takes him for a threat
    @GameTest(template = "empty", batch = "btdPlayerHost", timeoutTicks = 200)
    public static void theHostNeverSetsItOffNorIsHitNorTakenForAThreat(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer owner = freshKillerQueen(helper, "kq-player-host-owner");
        UUID ownerUuid = owner.getUUID();
        Vec3 ownerPlace = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        owner.teleportTo(ownerPlace.x, ownerPlace.y, ownerPlace.z);
        ServerPlayer host = makeCompatibleMockPlayer(helper, "kq-player-host");
        holdHealth(host, 20.0D);
        Vec3 hostPlace = ownerPlace.add(3.0D, 0.0D, 0.0D);
        host.teleportTo(hostPlace.x, hostPlace.y, hostPlace.z);
        ServerPlayer guest = makeCompatibleMockPlayer(helper, "kq-player-host-guest");
        holdHealth(guest, 200.0D);
        guest.teleportTo(hostPlace.x + 2.0D, hostPlace.y, hostPlace.z);
        helper.assertTrue(BitesTheDustService.armBitesTheDust(owner, host.getUUID(), helper.getLevel().getGameTime(),
                        helper.getLevel().dimension().location()),
                "fixture: the player host could not be armed.");
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 1);
        zombie.setPos(hostPlace.add(1.5D, 0.0D, 0.0D));
        zombie.doHurtTarget(host);
        KillerQueenGuardEntity guard = BitesTheDustService.guardOf(owner);
        helper.assertTrue(guard != null, "fixture: the guard did not come out for the zombie's blow.");
        zombie.discard();
        for (int blow = 0; blow < 3; blow++) {
            host.attack(guard);
        }
        for (int blow = 0; blow < 3; blow++) {
            host.invulnerableTime = 0;
            host.hurt(helper.getLevel().damageSources().indirectMagic(host, host), 1.0F);
        }
        BitesTheDustService.triggerForTests(owner, host);
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                "The host set his own bomb off, or was taken for its trigger.");
        float health = host.getHealth();
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(host.getHealth() >= health && BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                    "The guard struck its host: health " + host.getHealth() + " of " + health);
            BitesTheDustService.triggerForTests(owner, guest);
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) >= 0,
                    "fixture: the guest did not set it off.");
            helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
                helper.assertTrue(host.getHealth() >= health && !BitesTheDustService.isHeldDead(host),
                        "The blast took the host: health " + host.getHealth() + ", held " + BitesTheDustService.isHeldDead(host));
                BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                disconnect(guest, "BTD player host test");
                disconnect(host, "BTD player host test");
                disconnect(owner, "BTD player host test");
                // the blast's hold refuses every player's input on the server: the next test must not start in it
                helper.succeedWhen(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                        "The blast's hold is still on."));
            });
        });
    }

    // owner G7 (D2): the world's harm to the host (a fall, fire) brings Killer Queen out over his body, blocking and letting
    // through what its own block lets through; harm no guard can block (drowning) lands in full; it goes back in after
    private static final float FALL = 6.0F;

    @GameTest(template = "empty", batch = "btdShield", timeoutTicks = 200)
    public static void theWorldsHarmToTheHostIsPartlyBlockedByKillerQueenOverHim(GameTestHelper helper) {
        Armed armed = arm(helper, "kq-shield-owner");
        // the host drops to the floor first, as in the stay test
        helper.runAfterDelay(10, () -> {
            Cow host = armed.host();
            float through = BitesTheDustService.shieldedDamage(FALL);
            float expected = FALL * (1.0F - rotp.core.powersystem.standpower.entity.StandStatFormulas.getPhysicalResistance(
                    rotp.addons.killerqueen.KillerQueenPhase1Spec.DURABILITY,
                    rotp.addons.killerqueen.KillerQueenPhase1Spec.POWER, 1.0F, FALL));
            helper.assertTrue(through > 0.0F && through < FALL && Math.abs(through - expected) < 1.0E-5F,
                    "Killer Queen's block of a fall is not its Stand block: " + through + " of " + FALL);
            float before = host.getHealth();
            host.invulnerableTime = 0;
            host.hurt(helper.getLevel().damageSources().fall(), FALL);
            KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
            helper.assertTrue(Math.abs(host.getHealth() - (before - through)) < 1.0E-3F,
                    "The fall did not land as Killer Queen's block lets it through: health " + host.getHealth()
                            + ", expected " + (before - through));
            helper.assertTrue(guard != null && guard.guardPose() == KillerQueenGuardEntity.POSE_BLOCK
                            && guard.position().distanceTo(host.position()) < 0.05D,
                    "Killer Queen did not come out over the host to block: "
                            + (guard == null ? "no guard" : "pose " + guard.guardPose() + " "
                                    + guard.position().distanceTo(host.position()) + " blocks from him"));
            float burnt = host.getHealth();
            host.invulnerableTime = 0;
            host.hurt(helper.getLevel().damageSources().inFire(), 2.0F);
            helper.assertTrue(host.getHealth() < burnt && host.getHealth() > burnt - 2.0F,
                    "Fire was not partly blocked: " + burnt + " -> " + host.getHealth());
            float drowning = host.getHealth();
            host.invulnerableTime = 0;
            host.hurt(helper.getLevel().damageSources().drown(), 1.0F);
            helper.assertTrue(Math.abs(host.getHealth() - (drowning - 1.0F)) < 1.0E-3F,
                    "Drowning, which no guard blocks, did not land in full: " + drowning + " -> " + host.getHealth());
            helper.runAfterDelay(BitesTheDustGuard.SHIELD_TICKS + 5, () -> {
                helper.assertTrue(BitesTheDustService.guardOf(armed.owner()) == null,
                        "Killer Queen stayed out over the host with nothing more to block.");
                armed.end();
                helper.succeed();
            });
        });
    }

    // G7 (D3): players out of the game (Creative, Spectator) never set it off, by blows or by staying; a trigger who goes
    // Creative before the blast leaves a blast that strikes nobody, and nothing rewinds
    @GameTest(template = "empty", batch = "btdCreative", timeoutTicks = 300)
    public static void playersOutOfTheGameNeverSetItOffAndABlastOnNobodyRewindsNothing(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-creative-owner");
        UUID ownerUuid = armed.owner().getUUID();
        int[] rewinds = countRewinds(helper, armed.owner());
        // the host drops to the floor first, as in the stay test
        helper.runAfterDelay(10, () -> {
            Cow host = armed.host();
            ServerPlayer creative = makeCompatibleMockPlayer(helper, "kq-creative-guest");
            creative.setGameMode(GameType.CREATIVE);
            ServerPlayer spectator = makeCompatibleMockPlayer(helper, "kq-spectator-guest");
            spectator.setGameMode(GameType.SPECTATOR);
            Vec3 east = host.position().add(1.5D, 0.0D, 0.0D);
            creative.teleportTo(east.x, east.y, east.z);
            Vec3 west = host.position().add(-1.5D, 0.0D, 0.0D);
            spectator.teleportTo(west.x, west.y, west.z);
            for (int blow = 0; blow < 3; blow++) {
                creative.attack(host);
            }
            BitesTheDustService.triggerForTests(armed.owner(), creative);
            BitesTheDustService.triggerForTests(armed.owner(), spectator);
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                    "A Creative player's blows, or a Creative or spectator trigger, set it off.");
            helper.runAfterDelay(BitesTheDustService.STAY_TICKS + 10, () -> {
                helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                        "A Creative or spectator player's stay set it off: phase " + BitesTheDustService.phase(armed.owner()));
                disconnect(creative, "BTD creative test");
                disconnect(spectator, "BTD creative test");
                ServerPlayer turned = makeCompatibleMockPlayer(helper, "kq-creative-turned");
                holdHealth(turned, 20.0D);
                Vec3 near = host.position().add(4.0D, 0.0D, 0.0D);
                turned.teleportTo(near.x, near.y, near.z);
                BitesTheDustService.triggerForTests(armed.owner(), turned);
                helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) >= 0,
                        "fixture: a Survival player did not set it off.");
                turned.setGameMode(GameType.CREATIVE);
                helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
                    helper.assertTrue(rewinds[0] == 0 && BitesTheDustService.loops(armed.owner()) == 0
                                    && BitesTheDustService.phase(armed.owner()) == BitesTheDustService.Phase.LODGED
                                    && turned.isAlive() && turned.getHealth() == turned.getMaxHealth(),
                            "A blast that struck nobody rewound the world or hurt its Creative target: rewinds "
                                    + rewinds[0] + ", loops " + BitesTheDustService.loops(armed.owner()) + ", phase "
                                    + BitesTheDustService.phase(armed.owner()) + ", health " + turned.getHealth());
                    disconnect(turned, "BTD creative test");
                    armed.end();
                    helper.succeed();
                });
            });
        });
    }

    // owner G8: the attack trigger has no distance: a player whose third attack on the host comes from 40 blocks, past
    // any blast range, sets it off, and Bites the Dust goes off inside him where he is; his first two do not
    @GameTest(template = "empty", batch = "btdFarTrigger", timeoutTicks = 300)
    public static void aPlayersThirdAttackFromAnyDistanceBlowsUpInsideHim(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-far-owner");
        UUID ownerUuid = armed.owner().getUUID();
        helper.runAfterDelay(10, () -> {
            Cow host = armed.host();
            ServerPlayer far = makeCompatibleMockPlayer(helper, "kq-far-trigger");
            holdHealth(far, 20.0D);
            Vec3 at = host.position().add(40.0D, 0.0D, 0.0D);
            far.teleportTo(at.x, at.y, at.z);
            helper.assertTrue(far.distanceTo(host) > 32.0D, "fixture: the attacker is within the largest blast range");
            for (int hit = 0; hit < 2; hit++) {
                host.invulnerableTime = 0;
                host.hurt(helper.getLevel().damageSources().playerAttack(far), 1.0F);
            }
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                    "Two attacks set it off.");
            host.invulnerableTime = 0;
            host.hurt(helper.getLevel().damageSources().playerAttack(far), 1.0F);
            helper.assertTrue(far.getUUID().equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                    "The third attack from 40 blocks did not set it off: trigger "
                            + BitesTheDustService.pendingTriggerForTests(server, ownerUuid));
            helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
                helper.assertTrue(BitesTheDustService.isHeldDead(far),
                        "The blast did not take its trigger 40 blocks away: health " + far.getHealth());
                helper.runAfterDelay(BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
                    ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
                    helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1,
                            "fixture: the blast did not rewind the world.");
                    BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                    disconnect(server.getPlayerList().getPlayer(far.getUUID()), "BTD far trigger test");
                    disconnect(owner, "BTD far trigger test");
                    if (helper.getLevel().getEntity(host.getUUID()) != null) {
                        helper.getLevel().getEntity(host.getUUID()).discard();
                    }
                    helper.succeedWhen(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                            "The landing's protection is still on."));
                });
            });
        });
    }

    // owner G11: by chance Killer Queen catches an arrow shot at its host before it lands and throws it back at the
    // archer; then it is Killer Queen's arrow and it hurts him. At chance 0 the arrow is blocked as before. Every shot
    // is his attack on the host: the third sets it off.
    @GameTest(template = "empty", batch = "btdThrowBack", timeoutTicks = 300)
    public static void killerQueenThrowsAShotAtItsHostBackAtTheArcher(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var chance = rotp.addons.killerqueen.KillerQueenConfig.GUARD_THROW_BACK_CHANCE;
        double before = chance.get();
        helper.assertTrue(rotp.addons.killerqueen.KillerQueenConfig.guardThrowBackChance() == 0.5D,
                "fixture: the throw-back chance is not its default 0.5: " + before);
        Armed armed = arm(helper, "kq-throw-owner");
        UUID ownerUuid = armed.owner().getUUID();
        Cow host = armed.host();
        BlockPos cell = helper.absolutePos(BlockPos.ZERO);
        // Keep the trajectory away from the grid's barrier shells.
        ChunkPos hostChunk = new ChunkPos(cell.west(64));
        Vec3 hostAt = new Vec3(hostChunk.getMaxBlockX() - 3.5D, cell.getY(), hostChunk.getMiddleBlockZ() + 0.5D);
        Vec3 archerAt = hostAt.add(8.0D, 0.0D, 0.0D);
        Vec3 ownerAt = hostAt.add(-2.0D, 0.0D, 2.0D);
        holdLocalChunks(helper).hold(ownerAt, archerAt);
        host.setPos(hostAt);
        armed.owner().teleportTo(ownerAt.x, ownerAt.y, ownerAt.z);
        List<Arrow> arrows = new ArrayList<>();
        onTestFinished(helper, () -> {
            chance.set(before);
            arrows.forEach(Arrow::discard);
        });
        helper.runAfterDelay(10, () -> {
            ServerPlayer archer = makeCompatibleMockPlayer(helper, "kq-throw-archer");
            holdHealth(archer, 40.0D);
            archer.teleportTo(archerAt.x, archerAt.y, archerAt.z);
            helper.assertTrue(!host.chunkPosition().equals(archer.chunkPosition()),
                    "fixture: the throw-back must send the arrow across a chunk border");
            chance.set(0.0D);
            Arrow blocked = shootAtTheHost(helper, archer, host);
            arrows.add(blocked);
            helper.runAfterDelay(6, () -> {
                helper.assertTrue(BitesTheDustService.guardOf(armed.owner()) != null
                                && blocked.getOwner() == archer && archer.getHealth() == archer.getMaxHealth()
                                && host.getHealth() == host.getMaxHealth(),
                        "At chance 0 the arrow was not simply blocked: owner " + blocked.getOwner() + ", archer "
                                + archer.getHealth() + ", host " + host.getHealth() + " at " + host.position()
                                + ", arrow at " + blocked.position() + " after " + blocked.tickCount + " ticks");
                chance.set(1.0D);
                Arrow caught = shootAtTheHost(helper, archer, host);
                arrows.add(caught);
                whileHeld(helper, 10, () -> caught.getOwner() instanceof KillerQueenGuardEntity,
                        () -> "Killer Queen did not catch the arrow: owner " + caught.getOwner() + ", motion "
                                + caught.getDeltaMovement(), () -> {
                    KillerQueenGuardEntity guard = (KillerQueenGuardEntity) caught.getOwner();
                    helper.assertTrue(caught.getDeltaMovement().x > 0.5D
                                    && (guard.guardPose() == KillerQueenGuardEntity.POSE_PUNCH
                                            || guard.guardPose() == KillerQueenGuardEntity.POSE_PUNCH2)
                                    && host.getHealth() == host.getMaxHealth(),
                            "The arrow was not thrown back at the archer with a punch: motion " + caught.getDeltaMovement()
                                    + ", pose " + guard.guardPose() + ", host " + host.getHealth());
                    helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                            "Two shots set it off.");
                    whileHeld(helper, 20, () -> archer.getHealth() < archer.getMaxHealth(),
                            () -> "The thrown arrow did not hurt the archer: " + archer.getHealth() + ", the arrow at "
                                    + caught.position() + " (archer at " + archer.position() + "), its chunk ticking "
                                    + helper.getLevel().isPositionEntityTicking(caught.blockPosition()), () -> {
                         chance.set(0.0D);
                         Arrow third = shootAtTheHost(helper, archer, host);
                        arrows.add(third);
                        whileHeld(helper, 10,
                                () -> archer.getUUID().equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                                 () -> "The third shot did not set it off: trigger "
                                        + BitesTheDustService.pendingTriggerForTests(server, ownerUuid), () -> {
                             helper.assertTrue(third.isRemoved() && third.getOwner() == archer,
                                     "The triggering arrow at chance zero was not stopped.");
                            BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
                            disconnect(archer, "BTD throw-back test");
                            armed.end();
                            helper.succeed();
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "btdG11TriggerArrow", timeoutTicks = 300)
    public static void theThirdFullDrawArrowLeavesTheBurstAndFateToBitesTheDust(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer archer = makeCompatibleMockPlayer(helper, "kq-g11-archer");
        holdHealth(archer, 24.0D);
        Armed armed = armForAwayTest(helper, "kq-g11-owner");
        ServerPlayer owner = armed.owner();
        Cow host = armed.host();
        ChunkPos lane = new ChunkPos(helper.absolutePos(BlockPos.ZERO).west(64));
        Vec3 hostAt = new Vec3(lane.getMaxBlockX() - 3.5D, host.getY(), lane.getMiddleBlockZ() + 0.5D);
        Vec3 archerAt = hostAt.add(15.0D, 0.0D, 0.0D);
        Vec3 ownerAt = hostAt.add(-2.0D, 0.0D, 2.0D);
        holdLocalChunks(helper).hold(ownerAt, archerAt);
        host.setNoGravity(true);
        host.setPos(hostAt);
        owner.teleportTo(ownerAt.x, ownerAt.y, ownerAt.z);
        archer.teleportTo(archerAt.x, archerAt.y, archerAt.z);
        archer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
        archer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 3));

        setThrowBackChance(helper);
        List<Arrow> arrows = new ArrayList<>();
        onTestFinished(helper, () -> arrows.forEach(Arrow::discard));
        List<String> earlyDeaths = new ArrayList<>();
        listen(helper, LivingDeathEvent.class, event -> {
            if (event.getEntity() == archer) {
                earlyDeaths.add(event.getSource().getMsgId());
            }
        });
        int[] rewinds = countRewinds(helper, owner);
        float[] before = new float[1];
        var sequence = helper.startSequence().thenIdle(3);
        for (int shot = 1; shot <= 2; shot++) {
            int ordinal = shot;
            sequence.thenExecute(() -> {
                before[0] = archer.getHealth();
                archer.setDeltaMovement(Vec3.ZERO);
                archer.invulnerableTime = 0;
                arrows.add(shootFullDraw(helper, archer, host));
            }).thenWaitUntil(() -> helper.assertTrue(arrows.size() == ordinal
                            && arrows.getLast().getOwner() instanceof KillerQueenGuardEntity
                            && archer.isAlive() && archer.getHealth() < before[0],
                    "Full-draw arrow " + ordinal + " did not return and hurt the archer. Health="
                            + archer.getHealth() + ", before=" + before[0]))
                    .thenExecute(() -> helper.assertTrue(BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED
                                    && host.getHealth() == host.getMaxHealth(),
                            "Arrow " + ordinal + " set it off early or harmed the host."));
        }
        sequence.thenExecute(() -> {
            // Leave the archer within one reflected hit of death, independent of critical-damage rolls.
            archer.setHealth(1.0F);
            archer.setDeltaMovement(Vec3.ZERO);
            archer.invulnerableTime = 0;
            arrows.add(shootFullDraw(helper, archer, host));
        }).thenWaitUntil(() -> helper.assertTrue(archer.getUUID().equals(
                        BitesTheDustService.pendingTriggerForTests(server, owner.getUUID())),
                "The third full-draw arrow did not set Bites the Dust off on the shooter."))
                .thenExecuteAfter(BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
                    helper.assertTrue(BitesTheDustService.isHeldDead(archer)
                                    && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.HOLD_DETONATION,
                            "The third arrow pre-empted the burst. Deaths=" + earlyDeaths
                                    + ", health=" + archer.getHealth() + ", phase=" + BitesTheDustService.phase(owner));
                    helper.assertTrue(arrows.getLast().isRemoved() && arrows.getLast().getOwner() == archer
                                    && host.getHealth() == host.getMaxHealth(),
                            "The triggering arrow was not stopped on behalf of the host.");
                }).thenWaitUntil(() -> {
                    ServerPlayer restored = server.getPlayerList().getPlayer(archer.getUUID());
                    var fate = BitesTheDustService.fateForTests(server, owner.getUUID());
                    helper.assertTrue(BitesTheDustService.loops(owner) == 1 && rewinds[0] > 0
                                    && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED
                                    && restored != null && restored.isAlive() && !BitesTheDustService.isHeldDead(restored)
                                    && fate != null && fate.running() && fate.ledger().nodes().stream().anyMatch(node ->
                                            archer.getUUID().equals(node.subject()) && FateKinds.DEATH.equals(node.kind())
                                                    && BitesTheDustService.isBlastResult(node)),
                            "The burst did not rewind to the lodge and record a fated blast death for the archer.");
                }).thenWaitUntil(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                        "The landing's protection is still on."))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "btdG11PendingShot", timeoutTicks = 40)
    public static void theGuardStopsAnotherShootersArrowDuringTheCountdown(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "kq-pending-owner");
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-pending-first");
        ServerPlayer archer = makeCompatibleMockPlayer(helper, "kq-pending-shot");
        holdHealth(trigger, 20.0D);
        holdHealth(archer, 20.0D);
        trigger.setPos(armed.host().position().add(-7.0D, 0.0D, 0.0D));
        archer.setPos(armed.host().position().add(7.0D, 0.0D, 0.0D));
        holdLocalChunks(helper).hold(trigger.position(), archer.position());
        setThrowBackChance(helper);
        startCountdownWithHits(helper, armed, trigger);
        Arrow arrow = shootAtTheHost(helper, archer, armed.host());
        onTestFinished(helper, arrow::discard);
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(arrow.isRemoved() && arrow.getOwner() == archer
                            && archer.getHealth() == archer.getMaxHealth()
                            && armed.host().getHealth() == armed.host().getMaxHealth(),
                    "An arrow was thrown back while PENDING. Owner=" + arrow.getOwner()
                            + ", archer health=" + archer.getHealth());
            helper.assertTrue(trigger.getUUID().equals(BitesTheDustService.pendingTriggerForTests(
                            helper.getLevel().getServer(), armed.owner().getUUID())),
                    "The pending shot changed who set it off.");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "btdG11PendingGuard", timeoutTicks = 40)
    public static void theGuardDoesNotKillItsTriggerDuringTheCountdown(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "kq-strike-owner");
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-strike-target");
        holdHealth(trigger, 20.0D);
        trigger.setHealth(1.0F);
        trigger.setPos(armed.host().position().add(1.5D, 0.0D, 0.0D));
        startCountdownWithHits(helper, armed, trigger);
        KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
        helper.assertTrue(guard != null && guard.distanceTo(trigger) <= BitesTheDustGuard.REACH,
                "Fixture: the pending trigger is outside the guard's striking reach.");
        helper.runAfterDelay(BitesTheDustGuard.STRIKE_AFTER_BLOCK_TICKS + 6, () -> {
            helper.assertTrue(trigger.isAlive() && trigger.getHealth() == 1.0F
                            && BitesTheDustService.phase(armed.owner()) == BitesTheDustService.Phase.PENDING,
                    "The guard pre-empted its own countdown. Trigger health=" + trigger.getHealth()
                            + ", phase=" + BitesTheDustService.phase(armed.owner()));
            helper.succeed();
        });
    }

    private static void setThrowBackChance(GameTestHelper helper) {
        var chance = KillerQueenConfig.GUARD_THROW_BACK_CHANCE;
        double previous = chance.get();
        onTestFinished(helper, () -> chance.set(previous));
        chance.set(1.0D);
    }

    private static void startCountdownWithHits(GameTestHelper helper, Armed armed, ServerPlayer trigger) {
        for (int hit = 0; hit < 3; hit++) {
            hit(armed.host(), trigger, 1.0F);
        }
        helper.assertTrue(trigger.getUUID().equals(BitesTheDustService.pendingTriggerForTests(
                        helper.getLevel().getServer(), armed.owner().getUUID())),
                "Fixture: three blocked hits did not start the countdown.");
    }

    private static Arrow shootFullDraw(GameTestHelper helper, ServerPlayer archer, Cow host) {
        ServerLevel level = helper.getLevel();
        var nearby = archer.getBoundingBox().inflate(4.0D);
        List<Arrow> prior = level.getEntitiesOfClass(Arrow.class, nearby);
        archer.lookAt(EntityAnchorArgument.Anchor.EYES,
                host.position().add(0.0D, host.getBbHeight() * 0.5D + 0.45D, 0.0D));
        ItemStack bow = archer.getMainHandItem();
        bow.releaseUsing(level, archer, bow.getUseDuration(archer) - 20);
        Arrow arrow = level.getEntitiesOfClass(Arrow.class, nearby, candidate -> candidate.getOwner() == archer
                        && !prior.contains(candidate)).stream().findFirst().orElse(null);
        helper.assertTrue(arrow != null && arrow.isCritArrow(), "Fixture: the full draw did not launch a critical arrow.");
        return arrow;
    }

    // an arrow two blocks from the host on the archer's side, flying at the host's middle
    private static Arrow shootAtTheHost(GameTestHelper helper, ServerPlayer archer, Cow host) {
        Arrow arrow = new Arrow(helper.getLevel(), archer, new ItemStack(Items.ARROW), null);
        Vec3 middle = host.position().add(0.0D, host.getBbHeight() * 0.5D, 0.0D);
        Vec3 from = middle.add(2.0D, 0.0D, 0.0D);
        arrow.setPos(from.x, from.y, from.z);
        arrow.shoot(-1.0D, 0.0D, 0.0D, 1.5F, 0.0F);
        helper.getLevel().addFreshEntity(arrow);
        return arrow;
    }

    @GameTest(template = "empty", batch = "btdFlightChunkHandoff", timeoutTicks = 20)
    public static void flightChunkCleanupKeepsTheNextBatchTicket(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos next = new ChunkPos(helper.absolutePos(BlockPos.ZERO).east(48));
        Vec3 flight = Vec3.atCenterOf(next.getMiddleBlockPosition(helper.absolutePos(BlockPos.ZERO).getY()));
        helper.assertTrue(!level.getForcedChunks().contains(next.toLong()), "fixture: the next chunk was already forced");
        GameTestListener flightTickets = holdLocalChunks(helper).hold(flight, flight);
        // GameTestRunner clears the previous batch's forced chunks before loading the next structure.
        level.setChunkForced(next.x, next.z, false);
        level.setChunkForced(next.x, next.z, true);
        try {
            flightTickets.testPassed(helper.testInfo, null);
            helper.assertTrue(level.getForcedChunks().contains(next.toLong()),
                    "Flight cleanup removed the next batch's structure ticket before its test clock could start");
        } finally {
            level.setChunkForced(next.x, next.z, false);
        }
        helper.succeed();
    }

    // G10: the bomb is inside its trigger: one who goes to another dimension while Killer Queen is on her way to him
    // bursts there, and the world goes back as from any detonation. While he is between the dimensions (the game
    // lets nothing hurt him until his client is there) the countdown waits for him.
    @GameTest(template = "empty", batch = "btdOtherDimension", timeoutTicks = 300)
    public static void aTriggerWhoChangesDimensionBeforeTheBurstBlowsUpThere(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "fixture: no Nether");
        Armed armed = arm(helper, "kq-away-owner");
        UUID ownerUuid = armed.owner().getUUID();
        helper.runAfterDelay(10, () -> {
            Cow host = armed.host();
            ServerPlayer away = makeCompatibleMockPlayer(helper, "kq-away-trigger");
            holdHealth(away, 20.0D);
            Vec3 at = host.position().add(3.0D, 0.0D, 0.0D);
            away.teleportTo(at.x, at.y, at.z);
            BitesTheDustService.triggerForTests(armed.owner(), away);
            helper.assertTrue(away.getUUID().equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                    "fixture: he did not set it off");
            // through a portal while Killer Queen leaves the host's eye
            int[] ageThen = new int[1];
            helper.runAfterDelay(5, () -> {
                helper.assertTrue(away.teleportTo(nether, 1.5D, 80.0D, 1.5D, Set.of(), 0.0F, 0.0F) && away.level() == nether
                        && away.isChangingDimension(), "fixture: he could not go to the Nether");
                exposeToTheBlast(away);
                ageThen[0] = BitesTheDustService.pendingAgeForTests(server, ownerUuid);
                helper.assertTrue(ageThen[0] > 0 && away.getUUID().equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                        "Going to another dimension took him out of the countdown: age " + ageThen[0]);
            });
            helper.runAfterDelay(8, () -> {
                helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) == ageThen[0],
                        "The countdown went on while he could not be hurt: age "
                                + BitesTheDustService.pendingAgeForTests(server, ownerUuid) + " after " + ageThen[0]);
                // what his client's confirmation of the teleport does: he is there
                away.hasChangedDimension();
            });
            whileHeld(helper, BitesTheDustService.TRIGGER_DELAY_TICKS + 20,
                    () -> BitesTheDustService.phase(armed.owner()) != BitesTheDustService.Phase.PENDING,
                    () -> "The burst never came: age " + BitesTheDustService.pendingAgeForTests(server, ownerUuid), () -> {
                ServerPlayer there = server.getPlayerList().getPlayer(away.getUUID());
                helper.assertTrue(there != null && there.level() == nether && BitesTheDustService.isHeldDead(there),
                        "The burst did not follow him into the Nether: "
                                + (there == null ? "offline" : there.level().dimension().location() + ", health "
                                        + there.getHealth()) + ", phase " + BitesTheDustService.phase(armed.owner()));
                helper.runAfterDelay(BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
                    ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
                    helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1,
                            "The burst in the Nether did not rewind the world.");
                    BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                    disconnect(server.getPlayerList().getPlayer(away.getUUID()), "BTD other dimension test");
                    disconnect(owner, "BTD other dimension test");
                    if (helper.getLevel().getEntity(host.getUUID()) != null) {
                        helper.getLevel().getEntity(host.getUUID()).discard();
                    }
                    helper.succeedWhen(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                            "The landing's protection is still on."));
                });
            });
        });
    }

    // owner G7 (D1): the lodge's blast takes the one who set it off and nothing around him: no other player or creature is
    // hurt or moved, no block breaks, nothing burns
    @GameTest(template = "empty", batch = "btdTriggerAlone", timeoutTicks = 300)
    public static void theLodgesBlastTakesItsTriggerAloneAndLeavesItsSurroundings(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-alone-owner");
        UUID ownerUuid = armed.owner().getUUID();
        // the host drops to the floor first, as in the stay test
        helper.runAfterDelay(10, () -> {
            Cow host = armed.host();
            ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-alone-trigger");
            holdHealth(trigger, 20.0D);
            Vec3 at = host.position().add(3.0D, 0.0D, 0.0D);
            trigger.teleportTo(at.x, at.y, at.z);
            ServerPlayer bystander = makeCompatibleMockPlayer(helper, "kq-alone-bystander");
            holdHealth(bystander, 20.0D);
            Vec3 beside = at.add(0.0D, 0.0D, 1.5D);
            bystander.teleportTo(beside.x, beside.y, beside.z);
            // a husk: it does not burn in daylight
            Husk husk = helper.spawnWithNoFreeWill(EntityType.HUSK, 2, 2, 1);
            Vec3 huskPlace = at.add(-1.5D, 0.0D, 0.0D);
            husk.setPos(huskPlace);
            float huskHealth = husk.getHealth();
            BlockPos plank = BlockPos.containing(at).offset(0, 0, -2);
            setFixtureBlock(helper, plank, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
            BitesTheDustService.triggerForTests(armed.owner(), trigger);
            helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
                helper.assertTrue(BitesTheDustService.isHeldDead(trigger),
                        "The blast did not take its trigger: health " + trigger.getHealth());
                helper.assertTrue(bystander.getHealth() == bystander.getMaxHealth()
                                && husk.isAlive() && husk.getHealth() == huskHealth
                                && Math.hypot(husk.getX() - huskPlace.x, husk.getZ() - huskPlace.z) < 0.1D,
                        "The blast reached past its trigger: bystander " + bystander.getHealth() + ", husk "
                                + husk.getHealth() + " at " + husk.position() + " (set " + huskPlace + ")");
                int fires = 0;
                for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(at).offset(-3, -1, -3),
                        BlockPos.containing(at).offset(3, 2, 3))) {
                    if (helper.getLevel().getBlockState(pos).is(net.minecraft.tags.BlockTags.FIRE)) {
                        fires++;
                    }
                }
                helper.assertTrue(fires == 0
                                && helper.getLevel().getBlockState(plank).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS),
                        "The blast touched the world around its trigger: fires " + fires + ", plank "
                                + helper.getLevel().getBlockState(plank));
                helper.runAfterDelay(BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
                    ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
                    helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1,
                            "fixture: the blast did not rewind the world.");
                    BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                    disconnect(server.getPlayerList().getPlayer(trigger.getUUID()), "BTD trigger alone test");
                    disconnect(server.getPlayerList().getPlayer(bystander.getUUID()), "BTD trigger alone test");
                    disconnect(owner, "BTD trigger alone test");
                    if (helper.getLevel().getEntity(host.getUUID()) != null) {
                        helper.getLevel().getEntity(host.getUUID()).discard();
                    }
                    // the landing's protection refuses every player's input on the server: the next test waits it out
                    helper.succeedWhen(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                            "The landing's protection is still on."));
                });
            });
        });
    }

    // owner G7 (D1): the lodge's detonation looks like the lodge in reverse: the cue flies 1.5 s out of the host and
    // 0.5 s into the trigger's eye; only then do the cracks start over him, for CRACK_TICKS; at the burst they stop and
    // the explosion comes out of his body. The server sends only the starts and stops; the client draws the rest.
    @GameTest(template = "empty", batch = "btdLook", timeoutTicks = 300)
    public static void theTriggersCracksStartInHisEyeAndEndInTheBurst(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-look-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-look-trigger");
        holdHealth(trigger, 200.0D);
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        int flight = BitesTheDustService.EMERGE_TICKS + BitesTheDustService.LEAP_TICKS;
        helper.assertTrue(BitesTheDustService.EMERGE_TICKS == BitesTheDustService.LODGE_TICKS
                        && BitesTheDustService.TRIGGER_DELAY_TICKS == flight + BitesTheDustService.CRACK_TICKS,
                "The look's timing is not the lodge in reverse, a leap, then the cracks.");
        helper.runAfterDelay(2, () -> {
            payloads(trigger);
            BitesTheDustService.triggerForTests(armed.owner(), trigger);
            List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> cue = payloads(trigger);
            helper.assertTrue(cue.stream().anyMatch(payload -> payload instanceof rotp.addons.killerqueen.network
                            .BtdTriggerCuePayload sent && sent.triggerId() == trigger.getId() && sent.flightTicks() == flight),
                    "The trigger's cue does not fly out of the host and into his eye in " + flight + " ticks: " + cue);
            helper.runAfterDelay(flight - 2, () -> {
                helper.assertTrue(payloads(trigger).stream().noneMatch(payload -> payload
                                instanceof rotp.addons.killerqueen.network.BtdCrackPayload),
                        "The cracks started before Killer Queen reached the trigger's eye.");
                helper.runAfterDelay(3, () -> {
                    helper.assertTrue(payloads(trigger).stream().anyMatch(payload -> payload
                                    instanceof rotp.addons.killerqueen.network.BtdCrackPayload sent
                                    && sent.entityId() == trigger.getId()
                                    && sent.ticks() == BitesTheDustService.CRACK_TICKS)
                                    && trigger.getHealth() == trigger.getMaxHealth(),
                            "The cracks did not start over the trigger as Killer Queen entered his eye.");
                    helper.runAfterDelay(BitesTheDustService.CRACK_TICKS, () -> {
                        List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> burst = payloads(trigger);
                        helper.assertTrue(burst.stream().anyMatch(payload -> payload
                                        instanceof rotp.addons.killerqueen.network.BtdCrackPayload sent
                                        && sent.entityId() == trigger.getId() && sent.ticks() == 0)
                                        && burst.stream().anyMatch(payload -> payload
                                                instanceof rotp.addons.killerqueen.network.BtdBlastPayload blast
                                                && blast.places().size() == 1
                                                && blast.places().get(0).distanceTo(trigger.position()) < trigger.getBbHeight())
                                        && trigger.getHealth() < trigger.getMaxHealth(),
                                "The burst did not end the cracks and come out of the trigger's body: " + burst
                                        + ", health " + trigger.getHealth());
                        // G7: the rewind waits until the burst has played out
                        helper.runAfterDelay(BitesTheDustService.BURST_TICKS - 1, () -> helper.assertTrue(
                                BitesTheDustService.loops(armed.owner()) == 0
                                        && BitesTheDustService.phase(armed.owner())
                                                == BitesTheDustService.Phase.HOLD_DETONATION,
                                "The world rewound before the burst had played out: loops "
                                        + BitesTheDustService.loops(armed.owner())));
                        helper.runAfterDelay(BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
                            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
                            BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                            disconnect(server.getPlayerList().getPlayer(trigger.getUUID()), "BTD look test");
                            disconnect(owner, "BTD look test");
                            if (hostNow(helper, armed) != null) {
                                hostNow(helper, armed).discard();
                            }
                            helper.succeedWhen(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                                    "The landing's protection is still on."));
                        });
                    });
                });
            });
        });
    }

    // EC#40 (BTD-R 13): the tiny Killer Queen that leaves the host at the trigger, and the one that flies home, are drawn
    // in the user's Killer Queen skin, which the server names in their payloads; with the default skin they name none
    @GameTest(template = "empty", batch = "btdTinySkin", timeoutTicks = 400)
    public static void theTinyKillerQueensAtTheTriggerAndOnTheWayHomeWearTheUsersSkin(GameTestHelper helper) {
        net.minecraft.resources.ResourceLocation skin = KillerQueenAddon.id("skinc");
        Armed armed = arm(helper, "kq-tiny-skin-owner");
        StandPower.get(armed.owner()).setSelectedSkin(java.util.Optional.of(skin));
        // the host drops to the floor first; the mock player does not fall
        helper.runAfterDelay(10, () -> {
            ServerPlayer stayer = makeCompatibleMockPlayer(helper, "kq-tiny-skin-stayer");
            exposeToTheBlast(stayer);
            Vec3 beside = armed.host().position().add(1.5D, 0.0D, 0.0D);
            stayer.teleportTo(beside.x, beside.y, beside.z);
            payloads(stayer);
            payloads(armed.owner());
            helper.runAfterDelay(BitesTheDustService.STAY_TICKS + 4, () -> {
                helper.assertTrue(BitesTheDustService.pendingAgeForTests(helper.getLevel().getServer(),
                                armed.owner().getUUID()) >= 0,
                        "Fixture: a stay of 100 ticks within 2 blocks did not set it off");
                assertTinySkin(helper, stayer, armed.owner(), skin.toString());
                disconnect(stayer, "BTD tiny skin test");
                armed.end();
                Armed plain = arm(helper, "kq-tiny-plain-owner");
                helper.runAfterDelay(10, () -> {
                    ServerPlayer hitter = makeCompatibleMockPlayer(helper, "kq-tiny-plain-trigger");
                    exposeToTheBlast(hitter);
                    hitter.teleportTo(plain.host().getX() + 3.0D, plain.host().getY(), plain.host().getZ());
                    payloads(hitter);
                    payloads(plain.owner());
                    BitesTheDustService.triggerForTests(plain.owner(), hitter);
                    assertTinySkin(helper, hitter, plain.owner(), "");
                    disconnect(hitter, "BTD tiny skin test");
                    plain.end();
                    helper.succeed();
                });
            });
        });
    }

    // what the trigger's cue to the trigger, then the return flight to the user, say about the skin
    private static void assertTinySkin(GameTestHelper helper, ServerPlayer trigger, ServerPlayer owner, String skin) {
        List<rotp.addons.killerqueen.network.BtdTriggerCuePayload> cues = payloads(trigger).stream()
                .filter(rotp.addons.killerqueen.network.BtdTriggerCuePayload.class::isInstance)
                .map(rotp.addons.killerqueen.network.BtdTriggerCuePayload.class::cast).toList();
        helper.assertTrue(!cues.isEmpty() && cues.stream().allMatch(cue -> cue.skinId().equals(skin)),
                "The tiny Killer Queen of the trigger does not wear the user's skin '" + skin + "': " + cues);
        BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
        List<rotp.addons.killerqueen.network.BtdFlightPayload> home = payloads(owner).stream()
                .filter(rotp.addons.killerqueen.network.BtdFlightPayload.class::isInstance)
                .map(rotp.addons.killerqueen.network.BtdFlightPayload.class::cast)
                .filter(flight -> flight.kind() == rotp.addons.killerqueen.network.BtdFlightPayload.RETURN).toList();
        helper.assertTrue(!home.isEmpty() && home.stream().allMatch(flight -> flight.skinId().equals(skin)),
                "The tiny Killer Queen on its way home does not wear the user's skin '" + skin + "': " + home);
    }

    // G4 item 5, restated by the owner in G7: the user may recall Killer Queen from its host whenever he likes, and a
    // recall before a fated moment comes round again ends every fate of the original timeline: the doomed lives through
    // his moment, and no cracks run ahead of it
    @GameTest(template = "empty", batch = "btdRecallFate", timeoutTicks = 300)
    public static void aRecallBeforeTheMomentFreesTheWorldFromItsFate(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer doomed = makeCompatibleMockPlayer(helper, "kq-freed-doomed");
        holdHealth(doomed, 20.0D);
        UUID doomedUuid = doomed.getUUID();
        Armed armed = arm(helper, "kq-freed-owner");
        UUID ownerUuid = armed.owner().getUUID();
        // in place before the mark's sample, at the end of this tick
        doomed.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), doomed));
        helper.runAfterDelay(2 + DETONATION_DONE, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            ServerPlayer revived = server.getPlayerList().getPlayer(doomedUuid);
            rotp.core.api.fate.LedgerSession fate = BitesTheDustService.fateForTests(server, ownerUuid);
            rotp.core.api.fate.FateNode death = fate == null ? null : fate.ledger().nodes().stream()
                    .filter(node -> node.kind().equals(rotp.core.api.fate.FateKinds.DEATH)
                            && doomedUuid.equals(node.subject()) && BitesTheDustService.isBlastResult(node))
                    .findFirst().orElse(null);
            helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1 && revived != null
                            && revived.isAlive() && fate != null && fate.running() && death != null,
                    "fixture: the loop did not land with the doomed alive and his death fated");
            int toMoment = death.offset() - fate.offset();
            helper.assertTrue(toMoment > BitesTheDustService.CRACK_TICKS + 4,
                    "fixture: the fated moment is too close to the landing: " + toMoment);
            payloads(revived);
            BitesTheDustService.removeVictim(owner);
            helper.assertTrue(!fate.running() && BitesTheDustService.phase(owner) == null,
                    "The recall left the fate running: " + fate.summary());
            helper.runAfterDelay(toMoment + 10, () -> {
                ServerPlayer later = server.getPlayerList().getPlayer(doomedUuid);
                helper.assertTrue(later != null && later.isAlive() && later.getHealth() == later.getMaxHealth(),
                        "The fate of the original timeline still came: "
                                + (later != null ? later.getHealth() + " alive " + later.isAlive() : "gone"));
                helper.assertTrue(payloads(later).stream().noneMatch(payload -> payload
                                instanceof rotp.addons.killerqueen.network.BtdCrackPayload sent && sent.ticks() > 0),
                        "Cracks ran ahead of a fate the recall had ended.");
                disconnect(later, "BTD recall fate test");
                disconnect(server.getPlayerList().getPlayer(ownerUuid), "BTD recall fate test");
                if (hostNow(helper, armed) != null) {
                    hostNow(helper, armed).discard();
                }
                helper.succeedWhen(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                        "The landing's protection is still on."));
            });
        });
    }

    // owner G7: a death the blast dealt comes due again with its cracks first: none before CRACK_TICKS ahead of its
    // moment, his cracks from then on while he still lives, then at the moment his death, the cracks' end and the burst
    private static void checkFatedCracks(GameTestHelper helper, MinecraftServer server, UUID ownerUuid, UUID doomedUuid) {
        rotp.core.api.fate.LedgerSession fate = BitesTheDustService.fateForTests(server, ownerUuid);
        rotp.core.api.fate.FateNode death = fate == null ? null : fate.ledger().nodes().stream()
                .filter(node -> node.kind().equals(rotp.core.api.fate.FateKinds.DEATH)
                        && doomedUuid.equals(node.subject()) && BitesTheDustService.isBlastResult(node))
                .findFirst().orElse(null);
        helper.assertTrue(death != null, "fixture: the loop's fate holds no blast death of the doomed: "
                + (fate == null ? "no fate" : fate.ledger().nodes()));
        int toMoment = death.offset() - fate.offset();
        int toCracks = toMoment - BitesTheDustService.CRACK_TICKS;
        helper.assertTrue(toCracks > 4, "fixture: the fated death is too close to the landing: " + toMoment);
        payloads(server.getPlayerList().getPlayer(doomedUuid));
        helper.runAfterDelay(toCracks - 2, () -> helper.assertTrue(payloads(server.getPlayerList().getPlayer(doomedUuid))
                        .stream().noneMatch(payload -> payload instanceof rotp.addons.killerqueen.network.BtdCrackPayload),
                "The fated death's cracks started more than " + BitesTheDustService.CRACK_TICKS + " ticks early."));
        helper.runAfterDelay(toCracks + 2, () -> {
            ServerPlayer doomed = server.getPlayerList().getPlayer(doomedUuid);
            helper.assertTrue(doomed != null && doomed.isAlive() && payloads(doomed).stream().anyMatch(payload -> payload
                            instanceof rotp.addons.killerqueen.network.BtdCrackPayload sent
                            && sent.entityId() == doomed.getId() && sent.ticks() > 0
                            && sent.ticks() <= BitesTheDustService.CRACK_TICKS),
                    "The fated death did not crack him ahead of its moment.");
        });
        helper.runAfterDelay(toMoment + 2, () -> {
            ServerPlayer doomed = server.getPlayerList().getPlayer(doomedUuid);
            List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> moment = payloads(doomed);
            helper.assertTrue(doomed == null || !doomed.isAlive(), "The fated death did not come at its moment.");
            helper.assertTrue(moment.stream().anyMatch(payload -> payload
                            instanceof rotp.addons.killerqueen.network.BtdCrackPayload sent && sent.ticks() == 0)
                            && moment.stream().anyMatch(payload -> payload
                                    instanceof rotp.addons.killerqueen.network.BtdBlastPayload blast && blast.fated()),
                    "The fated death did not end its cracks in a burst: " + moment);
        });
    }

    // the custom payloads the server sent the mock player's client since the last call
    private static List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> payloads(ServerPlayer player) {
        List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> sent = new ArrayList<>();
        if (player != null && player.connection.getConnection().channel()
                instanceof io.netty.channel.embedded.EmbeddedChannel embedded) {
            // the server writes during its tick and flushes at the tick's end, which a mock connection never gets
            embedded.flush();
            Object message;
            while ((message = embedded.readOutbound()) != null) {
                if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom) {
                    sent.add(custom.payload());
                }
            }
        }
        return sent;
    }

    // owner G7 (D5): for a creature host, other creatures' attacks set it off once their damage, counted before the
    // guard's block and shared by all of them, adds up to the configured share of the host's health (0.2); the one
    // whose blow reaches it is the trigger and the only one hit. The count restarts after 30 s with no creature attack
    // and at a landing; the user's tamed animal, a Stand and a creature whose blast death is fated never count; a player
    // host keeps players-only triggers
    @GameTest(template = "empty", batch = "btdCreatures", timeoutTicks = 1000)
    public static void creaturesSetItOffForACreatureHostAtTheirShareOfItsHealth(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        helper.assertTrue(rotp.addons.killerqueen.KillerQueenConfig.SPEC.isLoaded()
                        && rotp.addons.killerqueen.KillerQueenConfig.creatureTriggerShare() == 0.2F,
                "fixture: the server config is not loaded at its default share: "
                        + rotp.addons.killerqueen.KillerQueenConfig.creatureTriggerShare());
        // far from the host, out of the guard's reach, and in place before the mark's sample
        holdLocalChunks(helper);
        Husk a = helper.spawnWithNoFreeWill(EntityType.HUSK, 10, 2, 1);
        Husk b = helper.spawnWithNoFreeWill(EntityType.HUSK, -4, 2, 1);
        UUID aUuid = a.getUUID();
        UUID bUuid = b.getUUID();
        Armed armed = arm(helper, "kq-creatures-owner");
        var announcement = BitesTheDustZeroGameTests.watch(helper, armed.owner(), b);
        UUID ownerUuid = armed.owner().getUUID();
        helper.runAfterDelay(10, () -> {
            Cow host = armed.host();
            helper.assertTrue(host.getMaxHealth() == 10.0F, "fixture: the cow's health is not 10");
            hit(host, a, 1.2F);
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                    "A creature set it off below the host's share.");
            hit(host, b, 1.2F);
            announcement.run();
            helper.assertTrue(bUuid.equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                    "Two creatures' damage together did not set it off with the one who reached the share: "
                            + BitesTheDustService.pendingTriggerForTests(server, ownerUuid));
            float aHealth = a.getHealth();
            helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
                // the creature's death is held as a player's is (HELD-DEATH-PRE)
                helper.assertTrue(BitesTheDustService.isHeldDead(b) && b.getHealth() == 1.0F
                                && a.isAlive() && a.getHealth() == aHealth,
                        "The blast did not take the creature trigger alone: trigger held " + BitesTheDustService.isHeldDead(b)
                                + " at " + b.getHealth() + ", the other " + a.getHealth() + " of " + aHealth);
                helper.runAfterDelay(BitesTheDustService.DETONATION_HOLD_TICKS + 4, () ->
                        afterTheCreaturesLanding(helper, server, armed, ownerUuid, aUuid, bUuid));
            });
        });
    }

    private static void afterTheCreaturesLanding(GameTestHelper helper, MinecraftServer server, Armed armed,
            UUID ownerUuid, UUID aUuid, UUID bUuid) {
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
        LivingEntity host = hostNow(helper, armed);
        LivingEntity a = helper.getLevel().getEntity(aUuid) instanceof LivingEntity living ? living : null;
        LivingEntity b = helper.getLevel().getEntity(bUuid) instanceof LivingEntity living ? living : null;
        helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1 && host != null && a != null
                        && b != null && b.isAlive(),
                "fixture: the loop did not land with both creatures there and the trigger alive again");
        // the rewind's creatures are new objects with their goals back
        for (LivingEntity mob : List.of(host, a, b)) {
            if (mob instanceof net.minecraft.world.entity.Mob free) {
                free.removeFreeWill();
            }
        }
        hit(host, b, 5.0F);
        hit(host, a, 1.5F);
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                "A creature whose blast death is fated set it off again, or its blow counted, or the landing kept "
                        + "the count.");
        helper.runAfterDelay(BitesTheDustService.HIT_RESET_TICKS + 2, () -> {
            hit(host, a, 1.0F);
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                    "The count did not restart after 30 s with no creature attack.");
            var share = rotp.addons.killerqueen.KillerQueenConfig.CREATURE_TRIGGER_SHARE;
            double before = share.get();
            try {
                share.set(0.5D);
                hit(host, a, 3.0F);
                helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                        "The configured share (0.5) was not used: 4 of 10 set it off.");
            }
            finally {
                share.set(before);
            }
            Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, 2, 2, 2);
            wolf.tame(owner);
            hit(host, wolf, 1.0F);
            StandEntity stand = (StandEntity) KillerQueenAddon.KILLER_QUEEN_ENTITY.get().create(helper.getLevel());
            stand.moveTo(host.getX() + 1.0D, host.getY(), host.getZ());
            hit(host, stand, 1.0F);
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                    "The user's tamed animal or a Stand set it off.");
            hit(host, a, 0.1F);
            helper.assertTrue(aUuid.equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                    "The count did not go on after the excluded blows: " + BitesTheDustService.phase(owner));
            BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
            wolf.discard();
            // a player host keeps players-only triggers
            ServerPlayer playerHost = makeCompatibleMockPlayer(helper, "kq-creatures-player-host");
            holdHealth(playerHost, 20.0D);
            helper.assertTrue(BitesTheDustService.armBitesTheDust(owner, playerHost.getUUID(),
                            helper.getLevel().getGameTime(), helper.getLevel().dimension().location()),
                    "fixture: the player host could not be armed.");
            hit(playerHost, a, 10.0F);
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                    "A creature set it off for a player host.");
            BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
            disconnect(playerHost, "BTD creatures test");
            disconnect(owner, "BTD creatures test");
            for (LivingEntity mob : List.of(host, a, b)) {
                mob.discard();
            }
            armed.host().discard();
            helper.succeed();
        });
    }

    private static void hit(LivingEntity host, LivingEntity attacker, float amount) {
        host.invulnerableTime = 0;
        host.hurt(host.damageSources().mobAttack(attacker), amount);
    }

    // G7 (D5): a creature host whose share (a fifth of its health) the tests' few creature blows stay below, for tests of
    // something else
    private static void bigHost(LivingEntity host) {
        host.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0D);
        host.setHealth(host.getMaxHealth());
    }

    // the host as the level holds it now: a rewind may have put another object in its place
    private static LivingEntity hostNow(GameTestHelper helper, Armed armed) {
        return helper.getLevel().getEntity(armed.host().getUUID()) instanceof LivingEntity living ? living : null;
    }

    // test 5 (owner G4 Q1, check 30): another player's attacks on the guard or on the host count, each once even when
    // one blow reaches both; the third in range sets it off, two do not, a creature's below their share (G7) never
    // The stay and host-attack tests can occupy both whole-world sessions together.
    @GameTest(template = "empty", batch = "btdGuardHits", timeoutTicks = 40)
    public static void attacksOnTheGuardOrTheHostCountOnceEachAndTheThirdSetsItOff(GameTestHelper helper) {
        Armed armed = arm(helper, "kq-guard-hits-owner");
        bigHost(armed.host());
        MinecraftServer server = helper.getLevel().getServer();
        UUID ownerUuid = armed.owner().getUUID();
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 1);
        zombie.setPos(armed.host().position().add(1.5D, 0.0D, 0.0D));
        zombie.doHurtTarget(armed.host());
        KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
        helper.assertTrue(guard != null, "The guard did not come out for the zombie's blow.");
        for (int blow = 0; blow < 4; blow++) {
            armed.host().invulnerableTime = 0;
            zombie.doHurtTarget(blow % 2 == 0 ? guard : armed.host());
        }
        zombie.discard();
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                "A creature's blows set it off.");
        ServerPlayer guest = makeCompatibleMockPlayer(helper, "kq-guard-hits-guest");
        exposeToTheBlast(guest);
        guest.setPos(armed.host().position().add(2.0D, 0.0D, 0.0D));
        // one blow that reaches the host and the guard together, as a sweep does with its one damage source
        DamageSource sweep = helper.getLevel().damageSources().playerAttack(guest);
        armed.host().hurt(sweep, 1.0F);
        guard.hurt(sweep, 1.0F);
        guest.attack(guard);
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0,
                "Two attacks set it off: a blow on the host and the guard together counted twice.");
        guest.attack(guard);
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) >= 0,
                "The third attack, on the guard that blocked it, did not set it off: phase "
                        + BitesTheDustService.phase(armed.owner()));
        BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
        disconnect(guest, "BTD guard hits test");
        armed.end();
        helper.succeed();
    }

    // test 5: a player's attacks on the host itself, through Player.attack, count the same way; the guard strikes back at
    // the attacking player as at a creature (owner G7), and hurts him though the server has PvP off (owner G8)
    @GameTest(template = "empty", batch = "btdTriggers", timeoutTicks = 60)
    public static void aPlayersThirdAttackOnTheHostSetsItOff(GameTestHelper helper) {
        Armed armed = arm(helper, "kq-host-hits-owner");
        MinecraftServer server = helper.getLevel().getServer();
        helper.assertTrue(!server.isPvpAllowed(), "fixture: the test server has PvP on");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer guest = makeCompatibleMockPlayer(helper, "kq-host-hits-guest");
        holdHealth(guest, 20.0D);
        guest.setPos(armed.host().position().add(2.0D, 0.0D, 0.0D));
        float health = armed.host().getHealth();
        guest.attack(armed.host());
        guest.attack(armed.host());
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0
                        && BitesTheDustService.guardOf(armed.owner()) != null
                        && Float.compare(armed.host().getHealth(), health) == 0,
                "Two attacks on the host set it off, hurt it, or the guard did not come out.");
        float guestHealth = guest.getHealth();
        helper.runAfterDelay(BitesTheDustGuard.STRIKE_AFTER_BLOCK_TICKS + 6, () -> {
            KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
            helper.assertTrue(guard != null && STRIKES.contains(guard.guardPose()) && guest.getHealth() < guestHealth,
                    "The guard did not strike back at the attacking player, or its blow did not hurt him with PvP "
                            + "off: " + (guard == null ? "no guard" : "pose " + guard.guardPose()) + ", health "
                            + guest.getHealth() + " of " + guestHealth);
            guest.attack(armed.host());
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) >= 0,
                    "The third attack on the host did not set it off.");
            BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
            disconnect(guest, "BTD host hits test");
            armed.end();
            helper.succeed();
        });
    }

    // test 11 (check 33): the mark, put_dust and, once lodged, the recall all go through the time mark's slot (X) as the
    // user's client sends them and the server's packet handler takes them; the recall brings Killer Queen back; while
    // lodged the lock lets remov_mark through and the other keys are refused
    @GameTest(template = "empty", batch = "btdRecallKey", timeoutTicks = 300)
    public static void theRecallKeyAsTheClientSendsItBringsKillerQueenBack(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer first = freshKillerQueen(helper, "kq-recall-key-owner");
        UUID ownerUuid = first.getUUID();
        // as the evidence pass played it: Survival, Bites the Dust awakened by the Arrow, low on health
        exposeToTheBlast(first);
        first.setShiftKeyDown(true);
        helper.assertTrue(BitesTheDustAwakening.unlockFromStandArrowUse(first, new ItemStack(ModItems.STAND_ARROW.get()))
                        && BitesTheDustAwakening.isUnlocked(first),
                "fixture: the Arrow did not awaken Bites the Dust.");
        first.setShiftKeyDown(false);
        first.setHealth(3.0F);
        Vec3 markPlace = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        first.teleportTo(markPlace.x, markPlace.y, markPlace.z);
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        // a mock player's connection is not ticked by the server: its tick, and its actions', are run here
        helper.onEachTick(() -> {
            ServerPlayer now = server.getPlayerList().getPlayer(ownerUuid);
            if (now != null) {
                now.doTick();
            }
        });
        short key = 142;
        sentTexts(first);
        markThroughTheSlot(helper, server, ownerUuid, key, MARK_ATTEMPTS, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            sendRelease(helper, owner, key);
            StandPower power = StandPower.get(owner);
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power)
                            && power.getSummonedStandEntity() != null,
                    "fixture: Killer Queen could not be summoned.");
            power.getSummonedStandEntity().summonLockTicks = 0;
            owner.setShiftKeyDown(true);
            pressSlot(helper, owner, key, KillerQueenAddon.PUT_DUST_NAME, new ActionTarget(host));
            whileHeld(helper, HELD_TICKS, () -> BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGING,
                    () -> "Shift and X at the cow did not start the lodge: phase " + BitesTheDustService.phase(owner)
                            + ", texts " + sentTexts(owner), () -> {
                sendRelease(helper, owner, key);
                owner.setShiftKeyDown(false);
                helper.runAfterDelay(LODGE_DONE + BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 2,
                        () -> recallThroughTheSlot(helper, server, ownerUuid, host, key));
            });
        });
    }

    // the most ticks X is held for a press's result
    private static final int HELD_TICKS = 20;

    // within a tick a test's scheduled runs, the user's own tick among them, come in no fixed order: a held key's
    // result is waited for while it is held, as a player holds X, not counted to a tick
    private static void whileHeld(GameTestHelper helper, int ticksLeft, java.util.function.BooleanSupplier done,
            java.util.function.Supplier<String> failure, Runnable then) {
        if (done.getAsBoolean()) {
            then.run();
            return;
        }
        if (ticksLeft <= 0) {
            helper.fail(failure.get());
        }
        helper.runAfterDelay(1, () -> whileHeld(helper, ticksLeft - 1, done, failure, then));
    }

    private static void whileHeldOr(GameTestHelper helper, int ticksLeft, java.util.function.BooleanSupplier done,
            Runnable then, Runnable timedOut) {
        if (done.getAsBoolean()) {
            then.run();
            return;
        }
        if (ticksLeft <= 0) {
            timedOut.run();
            return;
        }
        helper.runAfterDelay(1, () -> whileHeldOr(helper, ticksLeft - 1, done, then, timedOut));
    }

    private static final int MARK_ATTEMPTS = 3;
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    // About one run in five the first X press leaves its action set and never marks (G7 checks). A miss is logged with
    // what the server held and X is let go and pressed again, as a player does; three misses fail the test.
    private static void markThroughTheSlot(GameTestHelper helper, MinecraftServer server, UUID ownerUuid, short key,
            int attempts, Runnable then) {
        pressSlot(helper, server.getPlayerList().getPlayer(ownerUuid), key, KillerQueenAddon.TIME_MARK_NAME,
                ActionTarget.EMPTY);
        whileHeldOr(helper, HELD_TICKS,
                () -> KillerQueenAddon.state(server.getPlayerList().getPlayer(ownerUuid)).hasBitesTheDustMarker(),
                then, () -> {
                    String held = markMiss(server, ownerUuid);
                    if (attempts <= 1) {
                        helper.fail("The X press did not mark in " + MARK_ATTEMPTS + " presses: " + held);
                        return;
                    }
                    LOGGER.warn("BTD recall key test: the X press did not mark, pressing again: {}", held);
                    sendRelease(helper, server.getPlayerList().getPlayer(ownerUuid), key);
                    helper.runAfterDelay(2, () -> markThroughTheSlot(helper, server, ownerUuid, key, attempts - 1, then));
                });
    }

    private static String markMiss(MinecraftServer server, UUID ownerUuid) {
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
        if (owner == null) {
            return "the user is gone";
        }
        StandPower power = StandPower.get(owner);
        Ability mark = power.getAbility(KillerQueenAddon.TIME_MARK_NAME);
        rotp.core.powersystem.entityaction.EntityActionInstance action =
                rotp.core.powersystem.entityaction.LivingComponentAction.getCurEntityAction(owner,
                        rotp.core.powersystem.PowerClass.STAND);
        rotp.core.powersystem.entityaction.LivingComponentAction slot =
                rotp.core.powersystem.entityaction.LivingComponentAction.getComponent(owner,
                        rotp.core.powersystem.PowerClass.STAND);
        return "the user's action " + action + (action != null ? " in " + action.getPhase() : "")
                + ", entity ticking " + owner.serverLevel().isPositionEntityTicking(owner.blockPosition())
                + " at " + owner.blockPosition() + ", tick " + owner.tickCount
                + ", action rate " + rotp.core.api.time.EntityTimeRates.rate(
                        rotp.core.api.time.EntityTimeRates.Channel.STAND_ACTIONS, owner)
                + ", paused in stopped time " + slot.isActionPausedInStoppedTime()
                + ", held still " + BitesTheDustService.isHeldStill(server)
                + ", refusal " + (mark != null ? AbilityRefusals.refusal(mark, power) : "no ability")
                + ", conditions " + (mark != null ? mark.checkSpecificConditions(power).isPositive() : "-")
                + ", alive " + owner.isAlive() + " at " + owner.getHealth() + " in " + owner.gameMode.getGameModeForPlayer()
                + ", Stand out " + (power.getSummonedStandEntity() != null)
                + ", sent " + sentTexts(owner) + ", history " + historyNow(server);
    }

    // what the server sent the mock player's client since the last call: action-bar and chat texts, and the ids of the
    // custom payloads (an action's refusal travels in one)
    private static List<String> sentTexts(ServerPlayer player) {
        List<String> texts = new ArrayList<>();
        if (player != null && player.connection.getConnection().channel()
                instanceof io.netty.channel.embedded.EmbeddedChannel embedded) {
            embedded.flush();
            Object message;
            while ((message = embedded.readOutbound()) != null) {
                if (message instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket bar) {
                    texts.add("bar:" + bar.text().getString());
                }
                else if (message instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat) {
                    texts.add("chat:" + chat.content().getString());
                }
                else if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom) {
                    texts.add("payload:" + custom.payload().type().id());
                }
            }
        }
        return texts;
    }

    private static String historyNow(MinecraftServer server) {
        return rotp.core.api.history.WorldHistory.canOpenWholeWorld(server) + " "
                + rotp.core.api.history.WorldHistory.sessions(server).stream()
                        .map(session -> session.source() + "/" + session.owner() + "/" + session.state() + "@"
                                + session.markGameTime())
                        .toList();
    }

    private static void recallThroughTheSlot(GameTestHelper helper, MinecraftServer server, UUID ownerUuid,
            Cow host, short key) {
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
        StandPower power = StandPower.get(owner);
        helper.assertTrue(BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED
                        && power.getSummonedStandEntity() == null,
                "fixture: Killer Queen is not lodged: phase " + BitesTheDustService.phase(owner));
        rotp.core.powersystem.ability.condition.AvailableAbilities moves = power.updateAvailableMoves();
        for (String name : List.of(KillerQueenAddon.PRIMARY_BOMB_NAME, KillerQueenAddon.ITEM_BOMB_NAME,
                KillerQueenAddon.BLOCK_BOMB_NAME, KillerQueenAddon.SHEER_HEART_NAME, KillerQueenAddon.SNOW_BOMB_NAME,
                "punch", "barrage", "heavy_punch", "guard")) {
            rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck offered =
                    moves.getContextVariationContainer(name);
            helper.assertTrue(offered == null || !offered.conditionCheck.isPositive(),
                    "A lodged Killer Queen offered " + name + ".");
        }
        Ability removeMark = power.getAbility(KillerQueenAddon.REMOVE_MARK_NAME);
        helper.assertTrue(removeMark != null && AbilityRefusals.refusal(removeMark, power) == null,
                "The lodged lock refused remov_mark.");
        Ability bomb = power.getAbility(KillerQueenAddon.PRIMARY_BOMB_NAME);
        sendInput(helper, owner, (short) 141, bomb, bomb, AbilityInput.InputEventType.PRESS_CLICK);
        helper.assertTrue(BitesTheDustService.isLodged(owner) && power.getSummonedStandEntity() == null,
                "The bomb key went through while lodged.");
        // the guard out, as in the pass's frame; the rewind may have put another object in the host's place
        LivingEntity hostNow = (LivingEntity) helper.getLevel().getEntity(host.getUUID());
        bigHost(hostNow);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 1);
        zombie.setPos(hostNow.position().add(1.5D, 0.0D, 0.0D));
        zombie.doHurtTarget(hostNow);
        helper.assertTrue(BitesTheDustService.guardOf(owner) != null,
                "fixture: the guard did not come out (the host " + (hostNow == host ? "same" : "replaced")
                        + ", removed " + hostNow.isRemoved() + ").");
        zombie.discard();
        List<BitesTheDustService.EndCause> ends = watchEndCauses(helper, owner);
        List<HostTicket> priorTickets = hostTickets(server, ownerUuid);
        pressSlot(helper, owner, key, KillerQueenAddon.QUIT_DUST_NAME, ActionTarget.EMPTY);
        helper.runAfterDelay(20, () -> {
            sendRelease(helper, owner, key);
            helper.runAfterDelay(4, () -> {
                ServerPlayer after = server.getPlayerList().getPlayer(ownerUuid);
                StandPower afterPower = StandPower.get(after);
                helper.assertTrue(BitesTheDustService.phase(after) == null && !BitesTheDustService.isLodged(after)
                                && !KillerQueenAddon.state(after).hasBitesTheDustVictim()
                                && afterPower.getSummonedStandEntity() != null,
                        "The recall key did not bring Killer Queen back: phase " + BitesTheDustService.phase(after)
                                + ", summoned " + (afterPower.getSummonedStandEntity() != null)
                                + ", the user's Stand-power action "
                                + rotp.core.powersystem.entityaction.LivingComponentAction.getCurEntityAction(after,
                                        rotp.core.powersystem.PowerClass.STAND));
                assertReleasedHostTicket(helper, after, priorTickets, ends, BitesTheDustService.EndCause.RECALL);
                hostNow.discard();
                disconnect(after, "BTD recall key test complete");
                helper.succeed();
            });
        });
    }

    // X on the hotbar's time mark slot, held, as the client sends it: the slot's base ability and the one the slot gives
    // now, which must be the expected one and usable
    private static void pressSlot(GameTestHelper helper, ServerPlayer owner, short key, String expected,
            ActionTarget aim) {
        StandPower power = StandPower.get(owner);
        // the slot is drawn from the aim the client last synced; the press carries the same
        rotp.core.powersystem.entityaction.LivingComponentAction.getComponent(owner).entityAim.setTarget(aim);
        Ability base = power.getAbility(KillerQueenAddon.TIME_MARK_NAME);
        rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck slot =
                power.updateAvailableMoves().getContextVariationContainer(base);
        helper.assertTrue(slot != null && expected.equals(slot.ability.name()) && slot.conditionCheck.isPositive(),
                "The time mark's slot does not give a usable " + expected + ": "
                        + (slot == null ? "nothing" : slot.ability.name() + " " + slot.conditionCheck.isPositive()
                                + " " + slot.conditionCheck.getWarning()));
        long generation = owner.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get())
                .latestInputGeneration(key) + 1;
        handle(helper, owner, ClAbilityInputPacket.keyPress(key, generation, owner, base, slot.ability,
                AbilityInput.InputEventType.PRESS_HOLD, 0, aim, aim));
    }

    // the press as the user's client sends it, through the packet's codec and the server's handler
    private static void sendInput(GameTestHelper helper, ServerPlayer player, short key, Ability base, Ability active,
            AbilityInput.InputEventType type) {
        long generation = player.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get())
                .latestInputGeneration(key) + 1;
        handle(helper, player, ClAbilityInputPacket.keyPress(key, generation, player, base, active, type, 0,
                ActionTarget.EMPTY, ActionTarget.EMPTY));
    }

    private static void sendRelease(GameTestHelper helper, ServerPlayer player, short key) {
        long generation = player.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get())
                .latestInputGeneration(key);
        handle(helper, player, ClAbilityInputPacket.releaseHold(key, generation));
    }

    private static IPayloadContext playerContext(ServerPlayer player) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
                    if (method.getName().equals("player")) {
                        return player;
                    }
                    throw new UnsupportedOperationException("fixture: the handler asked for " + method.getName());
                });
    }

    private static void handle(GameTestHelper helper, ServerPlayer player, ClAbilityInputPacket sent) {
        Field typeField;
        Object registeredType;
        try {
            typeField = ClAbilityInputPacket.class.getDeclaredField("type");
            typeField.setAccessible(true);
            registeredType = typeField.get(null);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("fixture: cannot read the packet type", e);
        }
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            // the Handler constructor sets the packet's static type; the registered one is put back
            ClAbilityInputPacket.Handler handler = new ClAbilityInputPacket.Handler(JojoMod.resLoc("clkey"));
            handler.encode(sent, buf);
            handler.handle(handler.decode(buf), playerContext(player));
        }
        finally {
            buf.release();
            try {
                typeField.set(null, registeredType);
            }
            catch (ReflectiveOperationException e) {
                throw new IllegalStateException("fixture: cannot restore the packet type", e);
            }
        }
    }

    // test 5: eye contact needs 3 blocks, a look within 15 degrees and the host's face within 35 degrees
    @GameTest(template = "empty", batch = "btdTriggers", timeoutTicks = 20)
    public static void eyeContactNeedsTheLookTheFaceAndThreeBlocks(GameTestHelper helper) {
        ServerPlayer watcher = makeCompatibleMockPlayer(helper, "kq-gaze-watcher");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        Vec3 hostEyes = host.getEyePosition();
        watcher.teleportTo(hostEyes.x + 2.5D, host.getY(), hostEyes.z);
        host.setYRot(-90.0F);
        host.setYHeadRot(-90.0F);
        watcher.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, hostEyes);
        boolean facing = BitesTheDustService.eyeContact(watcher, host);
        host.setYHeadRot(90.0F);
        host.setYRot(90.0F);
        boolean turned = BitesTheDustService.eyeContact(watcher, host);
        watcher.teleportTo(hostEyes.x + 5.0D, host.getY(), hostEyes.z);
        host.setYRot(-90.0F);
        host.setYHeadRot(-90.0F);
        watcher.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, hostEyes);
        boolean far = BitesTheDustService.eyeContact(watcher, host);
        helper.assertTrue(facing && !turned && !far,
                "Eye contact drifted (facing " + facing + ", turned away " + turned + ", far " + far + ").");
        host.discard();
        disconnect(watcher, "BTD gaze test");
        helper.succeed();
    }

    // test 6 (method 2's press, G6; the lodge's blast takes its trigger alone, G7): players and hostile creatures in range
    // are hit; a cow, a calm wolf, the host, the user, a Creative player and one out of range are not; an angry wolf is
    @GameTest(template = "empty", batch = "btdTargets", timeoutTicks = 20)
    public static void theBlastTakesPlayersAndHostileCreaturesInRange(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-targets-owner");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        Vec3 centre = host.position();
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        Wolf calm = helper.spawnWithNoFreeWill(EntityType.WOLF, 2, 2, 2);
        Wolf angry = helper.spawnWithNoFreeWill(EntityType.WOLF, 2, 2, 2);
        angry.setRemainingPersistentAngerTime(400);
        Zombie far = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        far.setPos(centre.add(20.0D, 0.0D, 0.0D));
        ServerPlayer survival = makeCompatibleMockPlayer(helper, "kq-targets-survival");
        exposeToTheBlast(survival);
        survival.setPos(centre.add(2.0D, 0.0D, 0.0D));
        ServerPlayer creative = makeCompatibleMockPlayer(helper, "kq-targets-creative");
        creative.setPos(centre.add(2.0D, 0.0D, 0.0D));
        owner.setPos(centre.add(1.0D, 0.0D, 0.0D));
        List<LivingEntity> targets = BitesTheDustService.targets(helper.getLevel(), centre, host, owner.getUUID());
        helper.assertTrue(targets.contains(zombie) && targets.contains(angry) && targets.contains(survival),
                "The blast missed a player or a hostile creature: " + targets);
        helper.assertTrue(!targets.contains(cow) && !targets.contains(calm) && !targets.contains(host)
                        && !targets.contains(owner) && !targets.contains(creative) && !targets.contains(far),
                "The blast took someone it spares: " + targets);
        for (LivingEntity entity : List.of(host, zombie, cow, calm, angry, far)) {
            entity.discard();
        }
        disconnect(survival, "BTD targets test");
        disconnect(creative, "BTD targets test");
        disconnect(owner, "BTD targets test");
        helper.succeed();
    }

    // The blast's 8 blocks are those of a user of size 1; the user's body size scales them.
    @GameTest(template = "empty", batch = "btdTargetsSize", timeoutTicks = 20)
    public static void theBlastReachesByTheUsersBodySize(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-targets-size");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        Vec3 centre = host.position();
        Zombie near = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        near.setPos(centre.add(0.0D, 6.5D, 0.0D));
        Zombie far = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        far.setPos(centre.add(0.0D, 11.0D, 0.0D));
        for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
            owner.getAttribute(Attributes.SCALE).setBaseValue(size);
            List<LivingEntity> targets =
                    BitesTheDustService.targets(helper.getLevel(), centre, host, owner.getUUID());
            helper.assertTrue(targets.contains(near) == (size >= 1.0D) && targets.contains(far) == (size > 1.0D),
                    "At size " + size + " the blast took the zombie 6.5 blocks away: " + targets.contains(near)
                            + ", 11 blocks away: " + targets.contains(far));
        }
        for (LivingEntity entity : List.of(host, near, far)) {
            entity.discard();
        }
        disconnect(owner, "BTD size test");
        helper.succeed();
    }

    // tests 7, 8, 12 (G7: the lodge's blast takes its trigger alone; a surviving trigger's rewind is in the stay landing
    // and hold tests): a detonation rewinds to the lodge node; a killed player is
    // held (invisible, half a heart) and is alive at the landing; the binding and the loop count go over the rewind
    @GameTest(template = "empty", batch = "btdDetonation", timeoutTicks = 260)
    public static void everyDetonationRewindsToTheLodgeNodeKilledOrNot(GameTestHelper helper) {
        Armed armed = arm(helper, "kq-loop-owner");
        MinecraftServer server = helper.getLevel().getServer();
        // Both players stand beyond the template. Give the whole scene its own floor above the other batches.
        BlockPos feet = armed.host().blockPosition().above(48);
        for (BlockPos floor : BlockPos.betweenClosed(feet.offset(-4, -1, -1), feet.offset(4, -1, 1))) {
            setFixtureBlock(helper, floor.immutable(), Blocks.GLASS.defaultBlockState());
        }
        armed.host().setPos(Vec3.atBottomCenterOf(feet));
        Vec3 markPlace = armed.owner().position().add(0.0D, 48.0D, 0.0D);
        armed.owner().teleportTo(markPlace.x, markPlace.y, markPlace.z);
        ServerPlayer survivor = makeCompatibleMockPlayer(helper, "kq-loop-survivor");
        List<String> damage = watchDamage(helper, survivor);
        ServerPlayer doomed = makeCompatibleMockPlayer(helper, "kq-loop-doomed");
        List<UUID> targets = new ArrayList<>();
        listen(helper, BitesTheDustDetonateEvent.class, event -> {
            if (event.getOwner() == armed.owner()) targets.add(event.getTarget().getUUID());
        });
        // after the mark's sample, taken at the end of the arming tick
        helper.runAfterDelay(2, () -> {
        holdHealth(survivor, 200.0D);
        Vec3 beside = armed.host().position();
        survivor.teleportTo(beside.x + 3.0D, beside.y, beside.z);
        holdHealth(doomed, 20.0D);
        doomed.teleportTo(beside.x - 3.0D, beside.y, beside.z);
        Vec3 walked = markPlace.add(5.0D, 0.0D, 0.0D);
        armed.owner().teleportTo(walked.x, walked.y, walked.z);
        BitesTheDustService.triggerForTests(armed.owner(), doomed);
        helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
            helper.assertTrue(BitesTheDustService.isHeldDead(doomed)
                            && doomed.isInvisible() && doomed.getHealth() <= 1.0F,
                    "The killed player's death was not held.");
            // G7 (D1): the lodge's blast takes its trigger alone
            helper.assertTrue(survivor.isAlive() && survivor.getHealth() == 200.0F,
                    "The player beside the host has " + survivor.getHealth() + " of 200 health. Damage: " + damage);
            helper.assertTrue(targets.equals(List.of(doomed.getUUID())), "The lodge detonated on " + targets);
            helper.runAfterDelay(BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
                ServerPlayer owner = server.getPlayerList().getPlayer(armed.owner().getUUID());
                ServerPlayer survived = server.getPlayerList().getPlayer(survivor.getUUID());
                ServerPlayer revived = server.getPlayerList().getPlayer(doomed.getUUID());
                helper.assertTrue(owner != null
                                && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED
                                && BitesTheDustService.loops(owner) == 1
                                && armed.host().getUUID().equals(BitesTheDustService.hostOf(owner))
                                && KillerQueenAddon.state(owner).hasBitesTheDustVictim(),
                        "The detonation's rewind lost the binding or the loop count.");
                helper.assertTrue(owner.position().distanceTo(markPlace) < 0.5D,
                        "The detonation did not rewind to the lodge node: " + owner.position());
                helper.assertTrue(revived != null && revived.isAlive() && !revived.isInvisible()
                                && !BitesTheDustService.isHeldDead(revived)
                                && survived != null && survived.isAlive(),
                        "The held-dead player was not alive at the landing.");
                BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                disconnect(survived, "BTD loop test");
                disconnect(revived, "BTD loop test");
                disconnect(owner, "BTD loop test");
                armed.host().discard();
                helper.succeed();
            });
        });
        });
    }

    private static List<String> watchDamage(GameTestHelper helper, ServerPlayer survivor) {
        List<String> damage = new ArrayList<>();
        listen(helper, EventPriority.HIGHEST, LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() == survivor) {
                damage.add(hitOnSurvivor(helper, survivor, "incoming", event.getSource(), event.getAmount()));
            }
        });
        listen(helper, EventPriority.LOWEST, LivingDamageEvent.Pre.class, event -> {
            if (event.getEntity() == survivor) {
                damage.add(hitOnSurvivor(helper, survivor, "before", event.getSource(), event.getNewDamage()));
            }
        });
        listen(helper, EventPriority.LOWEST, LivingDamageEvent.Post.class, event -> {
            if (event.getEntity() == survivor) {
                damage.add(hitOnSurvivor(helper, survivor, "after", event.getSource(), event.getNewDamage()));
            }
        });
        return damage;
    }

    private static String hitOnSurvivor(GameTestHelper helper, ServerPlayer survivor, String stage, DamageSource source,
            float amount) {
        return "tick " + helper.getTick() + " " + stage + " " + amount + " from " + source
                + " at " + source.getSourcePosition() + ", attacker " + source.getEntity()
                + ", direct " + source.getDirectEntity() + ", survivor at " + survivor.position();
    }

    // test 9 (phase B): what the loop did (the blast's held death, a blow's injury) comes due again after the rewind, at
    // its moment; a fated death sets nothing off
    @GameTest(template = "empty", batch = "btdFate", timeoutTicks = 260)
    public static void theFateOfALoopComesDueAgainAtItsMoment(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer survivor = makeCompatibleMockPlayer(helper, "kq-fate-survivor");
        ServerPlayer doomed = makeCompatibleMockPlayer(helper, "kq-fate-doomed");
        holdHealth(survivor, 200.0D);
        holdHealth(doomed, 20.0D);
        Armed armed = arm(helper, "kq-fate-owner");
        // in place before the mark's sample, at the end of this tick
        survivor.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        doomed.teleportTo(armed.host().getX() - 3.0D, armed.host().getY(), armed.host().getZ());
        int blastOffset = 2 + BitesTheDustService.TRIGGER_DELAY_TICKS;
        helper.runAfterDelay(2, () -> {
            // G7 (D1): the blast takes the doomed trigger alone; the survivor's injury of this loop is a blow's, 20 ticks
            // after the landing, so that the landing's check below still finds him whole
            BitesTheDustService.triggerForTests(armed.owner(), doomed);
            helper.runAfterDelay(18, () -> {
                survivor.invulnerableTime = 0;
                survivor.hurt(helper.getLevel().damageSources().generic(), 120.0F);
            });
            helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
                ServerPlayer owner = server.getPlayerList().getPlayer(armed.owner().getUUID());
                ServerPlayer survived = server.getPlayerList().getPlayer(survivor.getUUID());
                ServerPlayer revived = server.getPlayerList().getPlayer(doomed.getUUID());
                helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1
                                && survived != null && survived.getHealth() > 100.0F
                                && revived != null && revived.isAlive(),
                        "fixture: the loop did not land with both targets whole and alive");
                checkFatedCracks(helper, server, armed.owner().getUUID(), doomed.getUUID());
                helper.runAfterDelay(blastOffset + 10, () -> {
                    ServerPlayer injured = server.getPlayerList().getPlayer(survivor.getUUID());
                    ServerPlayer fated = server.getPlayerList().getPlayer(doomed.getUUID());
                    helper.assertTrue(injured != null && injured.getHealth() < 100.0F,
                            "The survivor's injury did not come due again: "
                                    + (injured != null ? injured.getHealth() : -1.0F));
                    helper.assertTrue(fated == null || !fated.isAlive(),
                            "The held death did not come due again.");
                    helper.assertTrue(BitesTheDustService.loops(owner) == 1
                                    && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED,
                            "Fate set something off: loops " + BitesTheDustService.loops(owner) + ", phase "
                                    + BitesTheDustService.phase(owner));
                    BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                    disconnect(injured, "BTD fate test");
                    disconnect(fated, "BTD fate test");
                    disconnect(owner, "BTD fate test");
                    armed.host().discard();
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "btdDelayedRefusal", timeoutTicks = 180)
    public static void aDelayedPressReportsWhyItCouldNotRewind(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer owner = freshKillerQueen(helper, "kq-press-cap");
        owner.setGameMode(GameType.SURVIVAL);
        StandPower power = StandPower.get(owner);
        Vec3 place = helper.absoluteVec(new Vec3(1.5D, 2.0D, 3.5D));
        owner.teleportTo(place.x, place.y, place.z);
        owner.setShiftKeyDown(true);
        BitesTheDustAwakening.unlockFromStandArrowUse(owner, ModItems.STAND_ARROW.toStack());
        owner.setShiftKeyDown(false);
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        onTestFinished(helper, host::discard);
        net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<Integer> limit = HistorySettings.SPEC
                .getValues().get(List.of("Whole-world rewind", "maxEntitiesAtMark"));
        int previous = limit.get();
        onTestFinished(helper, () -> {
            limit.set(previous);
            HistorySettings.setChainCapForTest(null);
            BitesTheDustService.openChain(server);
        });
        limit.set(1);
        BitesTheDustService.openChain(server, 20, 10);
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power), "fixture: no summon");
            // too many entities for any checkpoint: no landing at all
            assertRefusedReset(helper, owner, host, "entity_limit", false);
            limit.set(previous);
            BitesTheDustService.openChain(server, 20, 10);
        });
        helper.runAfterDelay(35, () -> {
            // The chain still has a landing, but there is no room to transfer it to a whole-world session.
            HistorySettings.setMemoryCapForTest(0L);
            try {
                assertRefusedReset(helper, owner, host, "history_budget", true);
            } finally {
                HistorySettings.setMemoryCapForTest(null);
            }
        });
        helper.runAfterDelay(40, () -> {
            net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<Integer> sessions = HistorySettings.SPEC
                    .getValues().get(List.of("Whole-world rewind", "maxSessions"));
            int previousSessions = sessions.get();
            sessions.set(1);
            try {
                var occupied = WorldHistory.openWholeWorld(server,
                        WholeWorldRequest.of(KillerQueenAddon.id("press_test"), null));
                helper.assertTrue(occupied.opened(), "fixture: could not occupy the session: " + occupied.refusal());
                try {
                    assertRefusedReset(helper, owner, host, "commit_failed", true);
                } finally {
                    occupied.session().close();
                }
            } finally {
                sessions.set(previousSessions);
            }
        });
        // the stamina the press paid, then the bar just before the refused rewind
        float[] stamina = new float[2];
        helper.runAfterDelay(45, () -> {
            helper.assertTrue(BitesTheDustService.chain(server).canRewind(), "fixture: the press needs a landing");
            fireReset(helper, owner, host);
            stamina[0] = power.getMaxStamina() - power.getStamina();
            helper.assertTrue(BitesTheDustService.isHeldStill(server) && historyMessages(owner).isEmpty()
                            && stamina[0] > 0.0F && power.isAbilityOnCooldown(KillerQueenAddon.RESET_DAY_NAME),
                    "The admitted press did not start its flight, pay stamina and take its cooldown.");
            HistorySettings.setChainCapForTest(1L);
        });
        helper.runAfterDelay(45 + BitesTheDustService.PRESS_REWIND_TICKS - 2, () -> {
            stamina[1] = power.getStamina();
            // what regeneration may add up to the last check must not pass for the refund
            float regen = (BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 5) * power.getStaminaTickGain();
            helper.assertTrue(historyMessages(owner).isEmpty()
                            && power.isAbilityOnCooldown(KillerQueenAddon.RESET_DAY_NAME)
                            && regen < Math.min(power.getMaxStamina() - stamina[1], stamina[0] / 2.0F),
                    "The press lost its cost or reported a refusal before the rewind: stamina " + stamina[1] + "/"
                            + power.getMaxStamina() + ", paid " + stamina[0] + ", regeneration " + regen);
        });
        helper.runAfterDelay(45 + BitesTheDustService.PRESS_REWIND_TICKS
                + BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 3, () -> {
            List<String> messages = historyMessages(owner);
            helper.assertTrue(messages.equals(List.of("jojo.message.action_condition.killer_queen_btd_history_budget"))
                            && power.getStamina() >= Math.min(power.getMaxStamina(), stamina[1] + stamina[0] / 2.0F)
                            && !power.isAbilityOnCooldown(KillerQueenAddon.RESET_DAY_NAME)
                            && !BitesTheDustService.isHeldStill(server) && BitesTheDustService.phase(owner) == null
                            && !KillerQueenAddon.state(owner).hasBitesTheDustMarker()
                            && hostTickets(server, owner.getUUID()).isEmpty(),
                    "Losing the landing must report the budget and undo the press cost: " + messages
                            + ", stamina " + power.getStamina() + "/" + power.getMaxStamina()
                            + ", cooldown " + power.getAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME));
            helper.succeed();
        });
    }

    // The refund takes back the press's own cooldown only: one set again during the flight is not the press's to clear.
    @GameTest(template = "empty", batch = "btdDelayedRefusalCooldownSetAgain", timeoutTicks = 180)
    public static void aDelayedRefusalKeepsACooldownSetAgainDuringTheFlight(GameTestHelper helper) {
        int again = 600;
        delayedBudgetRefusal(helper, "kq-press-again", power -> {}, power -> helper.assertTrue(
                power.isAbilityOnCooldown(KillerQueenAddon.RESET_DAY_NAME), "The admitted press did not take its cooldown."),
                power -> power.restoreAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME, again), again);
    }

    // In the no-cooldown mode the press sets no cooldown, so its refusal clears none: one already running stays, as an
    // earlier press leaves it and the mode lets the next press through it.
    @GameTest(template = "empty", batch = "btdDelayedRefusalNoCooldown", timeoutTicks = 180)
    public static void aDelayedRefusalInTheNoCooldownModeClearsNoCooldown(GameTestHelper helper) {
        int earlier = 900;
        delayedBudgetRefusal(helper, "kq-press-free", power -> {
            power.getUser().getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).noStandAbilityCooldown = true;
            power.restoreAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME, earlier);
        }, power -> helper.assertTrue(power.getAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME) == earlier,
                "The press set a cooldown in the no-cooldown mode: "
                        + power.getAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME)), power -> {}, earlier);
    }

    /**
     * A press admitted at fire whose rewind the budget refuses: the chain loses its landing during the flight. The
     * refusal must report the budget, give the stamina back and leave the reset's cooldown running, at most
     * {@code cooldownAtMost}.
     */
    private static void delayedBudgetRefusal(GameTestHelper helper, String name, Consumer<StandPower> beforePress,
            Consumer<StandPower> afterPress, Consumer<StandPower> inFlight, int cooldownAtMost) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer owner = freshKillerQueen(helper, name);
        owner.setGameMode(GameType.SURVIVAL);
        StandPower power = StandPower.get(owner);
        Vec3 place = helper.absoluteVec(new Vec3(1.5D, 2.0D, 3.5D));
        owner.teleportTo(place.x, place.y, place.z);
        owner.setShiftKeyDown(true);
        BitesTheDustAwakening.unlockFromStandArrowUse(owner, ModItems.STAND_ARROW.toStack());
        owner.setShiftKeyDown(false);
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        onTestFinished(helper, () -> {
            host.discard();
            HistorySettings.setChainCapForTest(null);
            BitesTheDustService.openChain(server);
        });
        BitesTheDustService.openChain(server, 20, 10);
        int fire = 35;
        helper.runAfterDelay(3, () -> helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power),
                "fixture: no summon"));
        // the stamina the press paid, then the bar just before the refused rewind
        float[] stamina = new float[2];
        helper.runAfterDelay(fire, () -> {
            helper.assertTrue(BitesTheDustService.chain(server).canRewind(), "fixture: the press needs a landing");
            beforePress.accept(power);
            fireReset(helper, owner, host);
            stamina[0] = power.getMaxStamina() - power.getStamina();
            helper.assertTrue(BitesTheDustService.isHeldStill(server) && historyMessages(owner).isEmpty()
                    && stamina[0] > 0.0F, "The admitted press did not start its flight and pay stamina.");
            afterPress.accept(power);
            HistorySettings.setChainCapForTest(1L);
        });
        helper.runAfterDelay(fire + 10, () -> inFlight.accept(power));
        helper.runAfterDelay(fire + BitesTheDustService.PRESS_REWIND_TICKS - 2, () -> {
            stamina[1] = power.getStamina();
            float regen = (BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 5) * power.getStaminaTickGain();
            helper.assertTrue(historyMessages(owner).isEmpty()
                            && regen < Math.min(power.getMaxStamina() - stamina[1], stamina[0] / 2.0F),
                    "The press lost its cost or reported a refusal before the rewind: stamina " + stamina[1] + "/"
                            + power.getMaxStamina() + ", paid " + stamina[0] + ", regeneration " + regen);
        });
        helper.runAfterDelay(fire + BitesTheDustService.PRESS_REWIND_TICKS
                + BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 3, () -> {
            List<String> messages = historyMessages(owner);
            int cooldown = power.getAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME);
            helper.assertTrue(messages.equals(List.of("jojo.message.action_condition.killer_queen_btd_history_budget"))
                            && power.getStamina() >= Math.min(power.getMaxStamina(), stamina[1] + stamina[0] / 2.0F)
                            && !BitesTheDustService.isHeldStill(server) && BitesTheDustService.phase(owner) == null,
                    "Losing the landing must report the budget and give the stamina back: " + messages + ", stamina "
                            + power.getStamina() + "/" + power.getMaxStamina());
            helper.assertTrue(cooldown > 0 && cooldown <= cooldownAtMost,
                    "The refusal must leave a cooldown that was not the press's own: " + cooldown);
            helper.succeed();
        });
    }

    private static void assertRefusedReset(GameTestHelper helper, ServerPlayer owner, Cow host, String reason,
            boolean landing) {
        StandPower power = StandPower.get(owner);
        ChainSession chain = BitesTheDustService.chain(owner.getServer());
        helper.assertTrue(chain != null && chain.canRewind() == landing,
                "fixture: the " + reason + " press needs canRewind " + landing);
        fireReset(helper, owner, host);
        List<String> messages = historyMessages(owner);
        helper.assertTrue(messages.equals(List.of("jojo.message.action_condition.killer_queen_btd_" + reason))
                        && !BitesTheDustService.isHeldStill(owner.getServer())
                        && power.getStamina() == power.getMaxStamina()
                        && !power.isAbilityOnCooldown(KillerQueenAddon.RESET_DAY_NAME),
                "A press refused at fire must cost nothing and report " + reason + " immediately: " + messages
                        + ", stamina " + power.getStamina() + "/" + power.getMaxStamina()
                        + ", cooldown " + power.getAbilityCooldown(KillerQueenAddon.RESET_DAY_NAME));
    }

    private static void fireReset(GameTestHelper helper, ServerPlayer owner, Cow host) {
        StandPower power = StandPower.get(owner);
        StandEntity stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null && !power.isStaminaInfinite(),
                "fixture: the press needs a Stand and a finite stamina bar");
        stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(host);
        owner.setHealth(owner.getMaxHealth() * 0.2F);
        power.setStamina(power.getMaxStamina());
        historyMessages(owner);
        AvailableAbilities moves = new AvailableAbilities();
        moves.update(power, power.getMoveset());
        var reset = moves.getContextVariationContainer(KillerQueenAddon.RESET_DAY_NAME);
        helper.assertTrue(reset != null && AbilityInput.withConditionCheck(reset, owner, InputMethod.HOLD),
                "fixture: reset was unavailable: " + historyMessages(owner));
        short key = 143;
        BufferingState press = BufferingState.clickOnly();
        AbilityInput.keyPress(key, reset.ability, owner, null, InputMethod.HOLD, 0, press, reset.ability.getAbilityId());
        try {
            var action = stand.getCurStandAction();
            helper.assertTrue(press.isActionSuccess && action != null && action.ability == reset.ability,
                    "fixture: the Stand did not start the reset");
            boolean charging = false;
            for (int tick = 0; tick < BitesTheDustService.PRESS_TICKS + 5 && !action.isOver(); tick++) {
                charging |= action.getPhase() == ActionPhase.BUTTON_CHARGE;
                action._tickAction();
            }
            helper.assertTrue(charging && action.isOver(), "fixture: the reset did not finish charging and firing");
        } finally {
            AbilityInput.keyRelease(key, owner);
        }
    }

    // test 3 (phase B): method 2 rewinds on the chain, the grabbed cow is the host after it, and the press's settled
    // blast hurts nobody at the press and comes at its moment; a 40-tick chain stands in for the 6,000 ticks
    @GameTest(template = "empty", batch = "btdPressChain", timeoutTicks = 400)
    public static void thePressRewindsOnTheChainAndItsSettledBlastComesAtItsMoment(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        BlockPos keptBlock = helper.absolutePos(new BlockPos(2, 1, 4));
        setFixtureBlock(helper, keptBlock, Blocks.STONE.defaultBlockState());
        BitesTheDustService.openChain(server, 40, 20);
        helper.testInfo.addListener(new GameTestListener() {
            @Override
            public void testStructureLoaded(GameTestInfo info) {}

            @Override
            public void testPassed(GameTestInfo info, GameTestRunner runner) {
                BitesTheDustService.openChain(server);
            }

            @Override
            public void testFailed(GameTestInfo info, GameTestRunner runner) {
                BitesTheDustService.openChain(server);
            }

            @Override
            public void testAddedForRerun(GameTestInfo oldInfo, GameTestInfo newInfo, GameTestRunner runner) {
                BitesTheDustService.openChain(server);
            }
        });
        ServerPlayer owner = freshKillerQueen(helper, "kq-press-chain-owner");
        owner.teleportTo(helper.absolutePos(new BlockPos(1, 2, 3)).getX() + 0.5D,
                helper.absolutePos(new BlockPos(1, 2, 3)).getY(),
                helper.absolutePos(new BlockPos(1, 2, 3)).getZ() + 0.5D);
        owner.setShiftKeyDown(true);
        BitesTheDustAwakening.unlockFromStandArrowUse(owner, ModItems.STAND_ARROW.toStack());
        owner.setShiftKeyDown(false);
        helper.assertTrue(BitesTheDustAwakening.isUnlocked(owner), "fixture: Bites the Dust is not unlocked");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        Husk husk = helper.spawnWithNoFreeWill(EntityType.HUSK, 4, 2, 4);
        float huskHealth = husk.getHealth();
        // a boss that lets nobody in yet: the settled blast must not kill what the blast itself could not have killed
        WitherBoss charging = helper.spawnWithNoFreeWill(EntityType.WITHER, 6, 2, 2);
        charging.makeInvulnerable();
        // while he charges he would heal every ten ticks, and at the end blow up the test
        charging.setNoAi(true);
        onTestFinished(helper, () -> {
            Entity left = helper.getLevel().getEntity(charging.getUUID());
            if (left != null) {
                left.discard();
            }
        });
        // G7: a player the press takes cracks and bursts at once, unhurt; the harm comes at its moment
        ServerPlayer caught = makeCompatibleMockPlayer(helper, "kq-press-chain-caught");
        holdHealth(caught, 200.0D);
        caught.teleportTo(husk.getX() + 1.0D, husk.getY(), husk.getZ());
        // the press takes one more, whom a rule of the core's TimeImmunities keeps out of the rewind
        ServerPlayer spared = makeCompatibleMockPlayer(helper, "kq-press-chain-spared");
        holdHealth(spared, 200.0D);
        spared.teleportTo(husk.getX(), husk.getY(), husk.getZ() + 1.0D);
        onTestFinished(helper, () -> HistorySettings.setChainCapForTest(null));
        helper.runAfterDelay(74, () -> {
            ChainSession chain = BitesTheDustService.chain(server);
            helper.assertTrue(chain != null && chain.canRewind() && chain.checkpoints() == 3,
                    "fixture: expected one landing and two newer checkpoints before thinning");
            HistorySettings.setChainCapForTest(chain.usage().bytes() - 1L);
        });
        helper.runAfterDelay(76, () -> {
            HistorySettings.setChainCapForTest(null);
            ChainSession chain = BitesTheDustService.chain(server);
            helper.assertTrue(chain != null && chain.canRewind() && chain.checkpoints() == 2,
                    "Thinning must keep a landing and a future checkpoint, got "
                            + (chain == null ? "no chain" : chain.checkpoints() + ", age " + chain.landingAge()));
            int age = chain.landingAge();
            StandPower power = StandPower.get(owner);
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power), "fixture: no summon");
            StandEntity stand = power.getSummonedStandEntity();
            stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(host);
            owner.setHealth(owner.getMaxHealth() * 0.2F);
            payloads(caught);
            var announcement = BitesTheDustZeroGameTests.watch(helper, owner, owner);
            helper.assertTrue(BitesTheDustService.resetDay(owner) == BitesTheDustService.ResetResult.SUCCESS,
                    "The press was refused: " + BitesTheDustService.checkPress(owner));
            announcement.run();
            helper.assertTrue(husk.getHealth() == huskHealth && caught.getHealth() == caught.getMaxHealth(),
                    "The press's blast hurt someone at the press.");
            assertNativeWalk(helper, caught, false);
            helper.assertTrue(payloads(caught).stream().anyMatch(payload -> payload
                            instanceof rotp.addons.killerqueen.network.BtdCrackPayload sent
                            && sent.entityId() == caught.getId() && sent.ticks() == BitesTheDustService.CRACK_TICKS),
                    "A player the press takes did not crack at the press.");
            helper.runAfterDelay(BitesTheDustService.CRACK_TICKS + 1, () -> {
                List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> burst = payloads(caught);
                helper.assertTrue(burst.stream().anyMatch(payload -> payload
                                instanceof rotp.addons.killerqueen.network.BtdCrackPayload sent
                                && sent.entityId() == caught.getId() && sent.ticks() == 0)
                                && burst.stream().anyMatch(payload -> payload
                                        instanceof rotp.addons.killerqueen.network.BtdBlastPayload blast
                                        && blast.places().stream().anyMatch(at -> at.distanceTo(caught.position()) < 2.0D))
                                && caught.getHealth() == caught.getMaxHealth(),
                        "The press's look did not burst the caught player, or hurt him: " + burst + ", health "
                                + caught.getHealth());
            });
            // G7: the rewind waits until the cracks and bursts of those the press takes have played out
            helper.runAfterDelay(BitesTheDustService.CRACK_TICKS + BitesTheDustService.BURST_TICKS - 1, () ->
                    helper.assertTrue(BitesTheDustService.phase(owner) == null
                                    && BitesTheDustService.CRACK_TICKS + BitesTheDustService.BURST_TICKS
                                            <= BitesTheDustService.PRESS_REWIND_TICKS,
                            "The press rewound before its bursts had played out: phase "
                                    + BitesTheDustService.phase(owner)));
            Cow[] exempt = new Cow[1];
            RewindProbe[] probe = new RewindProbe[1];
            helper.runAfterDelay(BitesTheDustService.PRESS_REWIND_TICKS - 5, () -> {
                exempt[0] = helper.spawnWithNoFreeWill(EntityType.COW, 12, 2, 1);
                exempt[0].setNoGravity(true);
                onTestFinished(helper, exempt[0]::discard);
                probe[0] = watchRewindImmunity(helper, owner, Set.of(exempt[0].getUUID(), spared.getUUID()), null,
                        keptBlock);
                probe[0].changedAt = helper.getLevel().getGameTime();
                helper.getLevel().setBlockAndUpdate(keptBlock, Blocks.GOLD_BLOCK.defaultBlockState());
            });
            helper.runAfterDelay(BitesTheDustService.PRESS_REWIND_TICKS + 4, () -> {
                ServerPlayer back = server.getPlayerList().getPlayer(owner.getUUID());
                helper.assertTrue(back != null
                                && BitesTheDustService.phase(back) == BitesTheDustService.Phase.LODGED
                                && host.getUUID().equals(BitesTheDustService.hostOf(back))
                                && KillerQueenAddon.state(back).hasBitesTheDustVictim(),
                        "The press did not land with Killer Queen in the grabbed cow: phase "
                                + (back != null ? BitesTheDustService.phase(back) : null));
                helper.assertTrue(exempt[0] != null && helper.getLevel().getEntity(exempt[0].getUUID()) == exempt[0],
                        "The chain rewind removed an exempt entity created after the checkpoint.");
                probe[0].assertLanding(helper, exempt[0]);
                helper.assertTrue(server.getPlayerList().getPlayer(spared.getUUID()) == spared
                                && probe[0].landing.isExcluded(spared),
                        "fixture: the press's rewind did not leave the player a rule spares");
                payloads(spared);
                ServerPlayer landedPlayer = server.getPlayerList().getPlayer(caught.getUUID());
                helper.assertTrue(landedPlayer != null && BitesTheDustService.isHeldStill(server),
                        "Fixture: method 2 did not land the player inside the protection window");
                assertNativeWalk(helper, landedPlayer, false);
                assertNativeWalk(helper, spared, true);
                helper.assertTrue(helper.getLevel().getEntity(husk.getUUID()) instanceof LivingEntity before
                                && before.isAlive() && before.getHealth() == huskHealth,
                        "The press's blast came before its moment.");
                helper.runAfterDelay(age + 10, () -> {
                    helper.assertTrue(!(helper.getLevel().getEntity(husk.getUUID()) instanceof LivingEntity later)
                                    || !later.isAlive() || later.getHealth() < huskHealth,
                            "The press's settled blast did not come at its moment.");
                    Entity boss = helper.getLevel().getEntity(charging.getUUID());
                    helper.assertTrue(boss instanceof WitherBoss wither && wither.isAlive() && wither.getHealth() == 1.0F,
                            "The press's settled blast did not leave the charging Wither its last health: "
                                    + (boss instanceof WitherBoss wither ? wither.getHealth() + " health" : boss));
                    helper.assertTrue(spared.getHealth() == spared.getMaxHealth()
                                    && payloads(spared).stream().noneMatch(payload -> payload
                                            instanceof rotp.addons.killerqueen.network.BtdCrackPayload sent
                                            && sent.entityId() == spared.getId() && sent.ticks() > 0),
                            "The press's settled blast came to one a rule spares: " + spared.getHealth());
                    BitesTheDustService.end(back, BitesTheDustService.EndCause.RECALL);
                    if (helper.getLevel().getEntity(husk.getUUID()) != null) {
                        helper.getLevel().getEntity(husk.getUUID()).discard();
                    }
                    if (helper.getLevel().getEntity(host.getUUID()) != null) {
                        helper.getLevel().getEntity(host.getUUID()).discard();
                    }
                    disconnect(server.getPlayerList().getPlayer(caught.getUUID()), "BTD press chain test");
                    disconnect(spared, "BTD press chain test");
                    disconnect(back, "BTD press chain test");
                    helper.succeed();
                });
            });
        });
    }

    // owner G3: a player erasing time at the rewind (the core's TimeEraseRunningEvent in each tick of his erase, as
    // King Crimson posts it) stays where and as he is, while the world rewinds, and the fate after it passes him by
    @GameTest(template = "empty", batch = "btdEraser", timeoutTicks = 260)
    public static void anEraserStaysOutOfTheRewindAndItsFate(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-eraser-trigger");
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, "kq-eraser");
        holdHealth(trigger, 200.0D);
        holdHealth(eraser, 20.0D);
        Armed armed = arm(helper, "kq-eraser-owner");
        Vec3 markPlace = armed.owner().position();
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        eraser.teleportTo(armed.host().getX() + 12.0D, armed.host().getY(), armed.host().getZ());
        boolean[] erasing = {false};
        helper.onEachTick(() -> {
            if (erasing[0] && !eraser.hasDisconnected()) {
                TimeEraseRunningEvent.post(eraser, 1);
            }
        });
        helper.runAfterDelay(2, () -> {
            BitesTheDustService.triggerForTests(armed.owner(), trigger);
            armed.owner().teleportTo(markPlace.x + 5.0D, markPlace.y, markPlace.z);
        });
        // an injury of his in this loop, which a fate would bring again after the rewind
        helper.runAfterDelay(30, () -> {
            eraser.invulnerableTime = 0;
            eraser.hurt(helper.getLevel().damageSources().generic(), 6.0F);
            eraser.teleportTo(armed.host().getX() + 20.0D, armed.host().getY(), armed.host().getZ());
            erasing[0] = true;
        });
        int landed = 2 + BitesTheDustService.TRIGGER_DELAY_TICKS + BitesTheDustService.DETONATION_HOLD_TICKS + 4;
        helper.runAfterDelay(landed, () -> {
            erasing[0] = false;
            ServerPlayer owner = server.getPlayerList().getPlayer(armed.owner().getUUID());
            ServerPlayer kept = server.getPlayerList().getPlayer(eraser.getUUID());
            helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1
                            && owner.position().distanceTo(markPlace) < 0.5D,
                    "The world did not rewind to the lodge node.");
            helper.assertTrue(kept != null && kept.getX() > armed.host().getX() + 19.0D && kept.getHealth() < 15.0F,
                    "The eraser was rewound: at " + (kept != null ? kept.position() : null) + ", health "
                            + (kept != null ? kept.getHealth() : -1.0F));
            kept.setHealth(kept.getMaxHealth());
            helper.runAfterDelay(40, () -> {
                helper.assertTrue(kept.getHealth() == kept.getMaxHealth(),
                        "The fate brought the eraser's injury again: " + kept.getHealth());
                BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                disconnect(kept, "BTD eraser test");
                disconnect(server.getPlayerList().getPlayer(trigger.getUUID()), "BTD eraser test");
                disconnect(owner, "BTD eraser test");
                armed.host().discard();
                helper.succeed();
            });
        });
    }

    // whom a rule of the core's TimeImmunities keeps out of the rewind is out of the fate after it too, and what the
    // landing sets right for those who died in the loop and are back is not for them; one whom the blast killed is dead
    @GameTest(template = "empty", batch = "btdSparedByARule", timeoutTicks = 260)
    public static void whomARuleSparesStaysOutOfTheFateToo(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-spared-trigger");
        ServerPlayer first = makeCompatibleMockPlayer(helper, "kq-spared");
        UUID sparedUuid = first.getUUID();
        holdHealth(trigger, 20.0D);
        holdHealth(first, 20.0D);
        Armed armed = arm(helper, "kq-spared-owner");
        Vec3 host = armed.host().position();
        trigger.teleportTo(host.x + 3.0D, host.y, host.z);
        first.teleportTo(host.x + 12.0D, host.y, host.z);
        first.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        RewindProbe probe =
                watchRewindImmunity(helper, armed.owner(), Set.of(trigger.getUUID(), sparedUuid), null, null);
        helper.runAfterDelay(2, () -> {
            probe.changedAt = helper.getLevel().getGameTime();
            BitesTheDustService.triggerForTests(armed.owner(), trigger);
        });
        helper.runAfterDelay(10, () -> {
            first.hurt(helper.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
            helper.assertTrue(first.isDeadOrDying() && !first.getInventory().contains(new ItemStack(Items.DIAMOND)),
                    "fixture: the one to be spared did not die and drop what they had");
        });
        helper.runAfterDelay(14, () -> {
            ServerPlayer again = server.getPlayerList().respawn(first, false, Entity.RemovalReason.KILLED);
            again.connection.player = again;
            holdHealth(again, 20.0D);
            again.setGameMode(GameType.ADVENTURE);
            again.teleportTo(host.x + 20.0D, host.y, host.z);
        });
        // an injury in this loop, which a fate would bring again after the rewind
        helper.runAfterDelay(30, () -> {
            ServerPlayer again = server.getPlayerList().getPlayer(sparedUuid);
            again.invulnerableTime = 0;
            again.hurt(helper.getLevel().damageSources().generic(), 6.0F);
        });
        helper.runAfterDelay(2 + BitesTheDustService.TRIGGER_DELAY_TICKS + 4, () -> {
            assertNativeWalk(helper, armed.owner(), false);
            assertNativeWalk(helper, server.getPlayerList().getPlayer(sparedUuid), true);
        });
        helper.runAfterDelay(2 + DETONATION_DONE, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(armed.owner().getUUID());
            ServerPlayer kept = server.getPlayerList().getPlayer(sparedUuid);
            helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1 && probe.landing != null
                            && kept != null && probe.landing.isExcluded(kept) && kept.getX() > host.x + 19.0D
                            && kept.getHealth() < 15.0F,
                    "fixture: the world did not rewind around the one a rule spares: " + kept);
            helper.assertTrue(kept.gameMode.getGameModeForPlayer() == GameType.ADVENTURE,
                    "The landing's game mode was given to one the rewind left as they were.");
            helper.assertTrue(kept.getInventory().countItem(Items.DIAMOND) == 5,
                    "What fell from them as they died in the loop is with them "
                            + kept.getInventory().countItem(Items.DIAMOND) + " times, not five.");
            ServerPlayer struck = server.getPlayerList().getPlayer(trigger.getUUID());
            helper.assertTrue(struck == trigger && struck.isDeadOrDying(),
                    "The blast killed one a rule spares, and neither rewind nor fate reaches them, but they live.");
            kept.setHealth(kept.getMaxHealth());
            helper.runAfterDelay(40, () -> {
                helper.assertTrue(kept.getHealth() == kept.getMaxHealth(),
                        "The fate brought the injury of one a rule spares again: " + kept.getHealth());
                BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                disconnect(kept, "BTD spared test");
                disconnect(struck, "BTD spared test");
                disconnect(owner, "BTD spared test");
                armed.host().discard();
                helper.succeed();
            });
        });
    }

    // R775 review row 1: whether a host came after the checkpoint is a question about the world, not about the object. A
    // creature loaded again since the mark is a new object (tickCount 0) that was there at it; one that joined since was
    // not, also loaded again; a player never is, the history restores one it marked and leaves the rest.
    @GameTest(template = "empty", batch = "btdBornAfter", timeoutTicks = 100)
    public static void aCreatureLoadedAgainSinceTheMarkWasThereAtIt(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = freshKillerQueen(helper, "kq-born-owner");
        owner.setShiftKeyDown(true);
        BitesTheDustAwakening.unlockFromStandArrowUse(owner, ModItems.STAND_ARROW.toStack());
        owner.setShiftKeyDown(false);
        helper.assertTrue(BitesTheDustAwakening.isUnlocked(owner), "fixture: Bites the Dust is not unlocked");
        Cow early = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
        Cow[] since = new Cow[1];
        long[] joined = new long[1];
        helper.runAfterDelay(25, () -> {
            ChainSession chain = BitesTheDustService.chain(server);
            helper.assertTrue(chain != null && chain.running(), "fixture: the chain does not run for an unlocked owner");
            joined[0] = server.overworld().getGameTime();
            since[0] = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
            helper.assertTrue(since[0].getPersistentData().getLong(BitesTheDustService.BORN_TAG) == joined[0],
                    "A creature that joined while the chain runs does not carry the time it came");
        });
        helper.runAfterDelay(45, () -> {
            long now = server.overworld().getGameTime();
            long mark = joined[0] - 1L;
            long age = now - mark;
            Cow earlyAgain = loadedAgain(level, early);
            Cow sinceAgain = loadedAgain(level, since[0]);
            helper.assertTrue(earlyAgain.tickCount < age && sinceAgain.tickCount < age, "fixture: no new objects");
            helper.assertTrue(!BitesTheDustService.bornAfter(earlyAgain, mark, age),
                    "A creature loaded again since the mark counts as come after it");
            helper.assertTrue(BitesTheDustService.bornAfter(sinceAgain, mark, age)
                            && BitesTheDustService.bornAfter(since[0], mark, age),
                    "A creature that joined after the mark counts as there at it");
            helper.assertTrue(!BitesTheDustService.bornAfter(sinceAgain, joined[0], now - joined[0]),
                    "A creature there at a later mark counts as come after it");
            Cow stored = EntityType.COW.create(level);
            BitesTheDustService.creatureJoined(level, stored, true);
            ServerPlayer player = makeCompatibleMockPlayer(helper, "kq-born-player");
            helper.assertTrue(!stored.getPersistentData().contains(BitesTheDustService.BORN_TAG)
                            && !player.getPersistentData().contains(BitesTheDustService.BORN_TAG)
                            && !BitesTheDustService.bornAfter(player, mark, age),
                    "A creature from disk or a player was given a time of coming");
            helper.succeed();
        });
    }

    // a chunk that loads again makes a new object of what it stored
    private static Cow loadedAgain(ServerLevel level, Cow cow) {
        Cow again = EntityType.COW.create(level);
        again.load(cow.saveWithoutId(new CompoundTag()));
        return again;
    }

    // R775 review N1: an erase counts in the tick it was heard, and the rewind and its fate run at that tick's end, after
    // every level and player; heard only in the tick before, it has ended
    @GameTest(template = "empty", batch = "btdEraseTick", timeoutTicks = 20)
    public static void anEraseHeardOnlyInTheTickBeforeHasEnded(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, "kq-erase-tick");
        TimeEraseRunningEvent.post(eraser, 1);
        helper.assertTrue(BitesTheDustService.erasers(server).contains(eraser.getUUID()),
                "fixture: the erase was not heard");
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(!BitesTheDustService.erasers(server).contains(eraser.getUUID()),
                    "An erase heard only in the tick before still keeps its eraser out of a rewind");
            helper.succeed();
        });
    }

    // R775 review N2: a player killed in the loop whom the rewind left as he is (erasing, escaped) was not put back, so
    // the landing's game mode and the removal of what his death dropped are not his; the one it put back gets both
    @GameTest(template = "empty", batch = "btdLoopDeadLeft", timeoutTicks = 20)
    public static void aLoopDeathTheRewindLeftKeepsItsModeAndDrops(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        ServerPlayer left = makeCompatibleMockPlayer(helper, "kq-loop-dead-left");
        ServerPlayer back = makeCompatibleMockPlayer(helper, "kq-loop-dead-back");
        left.setGameMode(GameType.CREATIVE);
        back.setGameMode(GameType.CREATIVE);
        Vec3 place = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        ItemEntity leftDrop = new ItemEntity(level, place.x, place.y, place.z, new ItemStack(Items.DIAMOND));
        ItemEntity backDrop = new ItemEntity(level, place.x, place.y, place.z, new ItemStack(Items.EMERALD));
        level.addFreshEntity(leftDrop);
        level.addFreshEntity(backDrop);
        BitesTheDustService.bringBackTheLoopsDead(server, Set.of(left.getUUID(), back.getUUID()),
                java.util.Map.of(left.getUUID(), GameType.SURVIVAL, back.getUUID(), GameType.SURVIVAL),
                java.util.Map.of(left.getUUID(), Set.of(leftDrop.getUUID()), back.getUUID(), Set.of(backDrop.getUUID())),
                Set.of(left.getUUID()));
        boolean leftKept = left.gameMode.getGameModeForPlayer() == GameType.CREATIVE && !leftDrop.isRemoved();
        boolean backPut = back.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && backDrop.isRemoved();
        leftDrop.discard();
        helper.assertTrue(backPut, "fixture: the player the rewind put back did not get his landing back");
        helper.assertTrue(leftKept, "The player the rewind left as he is lost his game mode or what his death dropped");
        helper.succeed();
    }

    // row 38: another player's erase running from before the blows through the blast changes nothing for the others: the
    // third blow sets it off, the blast comes, the world rewinds, and the eraser alone keeps his place
    @GameTest(template = "empty", batch = "btdEraseBlows", timeoutTicks = 200)
    public static void anEraseAroundTheBlowsAndTheBlastStillSetsItOff(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-erase-blows-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer attacker = makeCompatibleMockPlayer(helper, "kq-erase-blows-attacker");
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, "kq-erase-blows-eraser");
        holdHealth(attacker, 200.0D);
        holdHealth(eraser, 20.0D);
        Vec3 attackerPlace = armed.host().position().add(2.0D, 0.0D, 0.0D);
        attacker.teleportTo(attackerPlace.x, attackerPlace.y, attackerPlace.z);
        eraser.teleportTo(armed.host().getX() - 4.0D, armed.host().getY(), armed.host().getZ() - 3.0D);
        int[] rewinds = countRewinds(helper, armed.owner());
        boolean[] erasing = {true};
        helper.onEachTick(() -> {
            if (erasing[0] && !eraser.hasDisconnected()) {
                TimeEraseRunningEvent.post(eraser, 1);
            }
        });
        helper.runAfterDelay(2, () -> {
            attacker.attack(armed.host());
            KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
            helper.assertTrue(guard != null, "The guard did not come out for the first blow.");
            attacker.attack(guard);
            attacker.attack(guard);
            helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) >= 0,
                    "Three blows during another player's erase did not set it off: phase "
                            + BitesTheDustService.phase(armed.owner()));
            Vec3 erasedTo = armed.host().position().add(-6.0D, 0.0D, -6.0D);
            eraser.teleportTo(erasedTo.x, erasedTo.y, erasedTo.z);
            helper.runAfterDelay(DETONATION_DONE, () -> {
                erasing[0] = false;
                ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
                ServerPlayer kept = server.getPlayerList().getPlayer(eraser.getUUID());
                helper.assertTrue(owner != null && rewinds[0] >= 1 && BitesTheDustService.loops(owner) == 1,
                        "The blast did not come and rewind the world (rewinds " + rewinds[0] + ").");
                helper.assertTrue(kept != null && kept.position().distanceTo(erasedTo) < 0.5D,
                        "The eraser was rewound: " + (kept != null ? kept.position() : null));
                BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                disconnect(kept, "BTD erase blows test");
                disconnect(server.getPlayerList().getPlayer(attacker.getUUID()), "BTD erase blows test");
                disconnect(owner, "BTD erase blows test");
                armed.host().discard();
                helper.succeed();
            });
        });
    }

    // row 38 (pass 3), DECISIONS 5: a player erasing time when the blast comes escapes it. G7 (D1): the lodge's blast
    // takes its trigger alone, so an erasing trigger leaves it nobody to strike, and nothing rewinds (D3). The erase here
    // ends as King Crimson's ends, when its user is hurt or held dead: the blast's piercing part used to do that.
    @GameTest(template = "empty", batch = "btdEraserInRange", timeoutTicks = 300)
    public static void anEraserInTheBlastsRangeEscapesTheBlastAndItsFate(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, "kq-range-eraser");
        holdHealth(eraser, 20.0D);
        Armed armed = arm(helper, "kq-range-eraser-owner");
        eraser.teleportTo(armed.host().getX() - 3.0D, armed.host().getY(), armed.host().getZ());
        int[] rewinds = countRewinds(helper, armed.owner());
        boolean[] erasing = {true};
        helper.onEachTick(() -> {
            if (eraser.getHealth() < eraser.getMaxHealth() || eraser.isInvulnerable()) {
                erasing[0] = false;
            }
            if (erasing[0] && !eraser.hasDisconnected()) {
                TimeEraseRunningEvent.post(eraser, 1);
            }
        });
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), eraser));
        helper.runAfterDelay(2 + DETONATION_DONE, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(armed.owner().getUUID());
            helper.assertTrue(erasing[0] && eraser.getHealth() == eraser.getMaxHealth() && !eraser.isInvulnerable(),
                    "The blast struck the erasing trigger: health " + eraser.getHealth() + ", held "
                            + eraser.isInvulnerable() + ", erasing " + erasing[0]);
            helper.assertTrue(owner != null && rewinds[0] == 0 && BitesTheDustService.loops(owner) == 0
                            && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED,
                    "A blast with nobody to strike rewound the world: rewinds " + rewinds[0] + ", phase "
                            + (owner != null ? BitesTheDustService.phase(owner) : null));
            erasing[0] = false;
            disconnect(eraser, "BTD range eraser test");
            armed.end();
            helper.succeed();
        });
    }

    // owner G3-5 (KC-14-B): a player who begins to erase time after the landing, while the loop's fate runs, is out of
    // what is left of it: the death fated for his moment does not come, and his cracks ahead of it come off
    @GameTest(template = "empty", batch = "btdEraserMidLoop", timeoutTicks = 300)
    public static void anEraserWhoBeginsMidLoopIsOutOfWhatIsLeftOfItsFate(GameTestHelper helper) {
        eraserMidLoop(helper, "kq-midloop", 8, true);
    }

    // the same one who begins before his cracks do: they never start
    @GameTest(template = "empty", batch = "btdEraserBeforeCracks", timeoutTicks = 300)
    public static void anEraserWhoBeginsBeforeTheCracksNeverHasThem(GameTestHelper helper) {
        eraserMidLoop(helper, "kq-early", BitesTheDustService.CRACK_TICKS + 8, false);
    }

    private static void eraserMidLoop(GameTestHelper helper, String name, int beginsBefore, boolean cracksFirst) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer doomed = makeCompatibleMockPlayer(helper, name + "-doomed");
        holdHealth(doomed, 20.0D);
        UUID doomedUuid = doomed.getUUID();
        Armed armed = arm(helper, name + "-owner");
        UUID ownerUuid = armed.owner().getUUID();
        // in place before the mark's sample, at the end of this tick
        doomed.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        boolean[] erasing = {false};
        helper.onEachTick(() -> {
            ServerPlayer body = server.getPlayerList().getPlayer(doomedUuid);
            if (erasing[0] && body != null && !body.hasDisconnected()) {
                TimeEraseRunningEvent.post(body, 1);
            }
        });
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), doomed));
        helper.runAfterDelay(2 + DETONATION_DONE, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            ServerPlayer revived = server.getPlayerList().getPlayer(doomedUuid);
            rotp.core.api.fate.LedgerSession fate = BitesTheDustService.fateForTests(server, ownerUuid);
            rotp.core.api.fate.FateNode death = fate == null ? null : fate.ledger().nodes().stream()
                    .filter(node -> node.kind().equals(rotp.core.api.fate.FateKinds.DEATH)
                            && doomedUuid.equals(node.subject()) && BitesTheDustService.isBlastResult(node))
                    .findFirst().orElse(null);
            helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1 && revived != null
                            && revived.isAlive() && fate != null && fate.running() && death != null,
                    "fixture: the loop did not land with the doomed alive and his death fated");
            int toMoment = death.offset() - fate.offset();
            int begins = toMoment - beginsBefore;
            helper.assertTrue(toMoment > BitesTheDustService.CRACK_TICKS + 4 && begins > 2,
                    "fixture: the fated moment is too close to the landing: " + toMoment);
            payloads(revived);
            helper.runAfterDelay(begins, () -> erasing[0] = true);
            if (cracksFirst) {
                helper.runAfterDelay(begins + 3, () -> {
                    ServerPlayer body = server.getPlayerList().getPlayer(doomedUuid);
                    List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> sent = payloads(body);
                    helper.assertTrue(body != null && sent.stream().anyMatch(payload -> payload
                                    instanceof rotp.addons.killerqueen.network.BtdCrackPayload crack
                                    && crack.entityId() == body.getId() && crack.ticks() > 0),
                            "fixture: the fated death's cracks did not start before his erase did: " + sent);
                    helper.assertTrue(sent.stream().anyMatch(payload -> payload
                                    instanceof rotp.addons.killerqueen.network.BtdCrackPayload crack
                                    && crack.entityId() == body.getId() && crack.ticks() == 0),
                            "His cracks ran on after he began to erase time: " + sent);
                });
            }
            helper.runAfterDelay(toMoment + 10, () -> {
                erasing[0] = false;
                ServerPlayer later = server.getPlayerList().getPlayer(doomedUuid);
                helper.assertTrue(later != null && later.isAlive() && later.getHealth() == later.getMaxHealth(),
                        "The death fated for the moment of one who erased time mid-loop still came: "
                                + (later != null ? later.getHealth() + " alive " + later.isAlive() : "gone"));
                helper.assertTrue(payloads(later).stream().noneMatch(payload -> payload
                                instanceof rotp.addons.killerqueen.network.BtdCrackPayload crack && crack.ticks() > 0),
                        "Cracks ran for one who was out of the fate.");
                BitesTheDustService.end(server.getPlayerList().getPlayer(ownerUuid), BitesTheDustService.EndCause.RECALL);
                disconnect(later, "BTD mid-loop eraser test");
                disconnect(server.getPlayerList().getPlayer(ownerUuid), "BTD mid-loop eraser test");
                if (hostNow(helper, armed) != null) {
                    hostNow(helper, armed).discard();
                }
                helper.succeed();
            });
        });
    }

    // owner G3-5 across the loops: a loop carries on what the loop before fated later, and what was left of the fate of one
    // who began to erase time in that loop is not carried on with it; the rest of that fate is, and so are his own nodes
    // in the loops after
    @GameTest(template = "empty", batch = "btdEraserNextLoop", timeoutTicks = 60)
    public static void whatAnEraserHadLeftOfALoopsFateIsNotCarriedOnIntoTheNextLoop(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, "kq-carry-eraser");
        ServerPlayer bystander = makeCompatibleMockPlayer(helper, "kq-carry-bystander");
        Armed armed = arm(helper, "kq-carry-owner");
        UUID ownerUuid = armed.owner().getUUID();
        helper.runAfterDelay(2, () -> {
            net.minecraft.resources.ResourceLocation source = KillerQueenAddon.id("gametest_carry");
            rotp.core.api.fate.FateCause blast =
                    rotp.core.api.fate.FateCause.ofDamageType(BitesTheDustService.BLAST_DAMAGE, null);
            rotp.core.api.fate.LedgerSession first = BitesTheDustService.applyFateForTests(server, ownerUuid,
                    rotp.core.api.fate.Ledger.builder(source).death(eraser.getUUID(), 300, blast)
                            .death(bystander.getUUID(), 300, blast).build());
            helper.assertTrue(first != null && first.running(), "fixture: the first loop's fate does not run");
            // he begins to erase time inside that loop
            TimeEraseRunningEvent.post(eraser, 1);
            // the next loop is shorter than what the first fated; its own cut holds the eraser's node at 100
            rotp.core.api.fate.LedgerSession second = BitesTheDustService.applyFateForTests(server, ownerUuid,
                    rotp.core.api.fate.Ledger.builder(source).death(eraser.getUUID(), 100, blast).build());
            helper.assertTrue(second != null && second != first && !first.running() && second.running(),
                    "fixture: the next loop's fate does not follow the first's");
            helper.assertTrue(offsetsOf(second, bystander.getUUID()).equals(List.of(300)),
                    "fixture: what the first loop fated later for the others was not carried on: "
                            + offsetsOf(second, bystander.getUUID()));
            helper.assertTrue(offsetsOf(second, eraser.getUUID()).equals(List.of(100)),
                    "What was left of the fate of one who erased time came back with the next loop: "
                            + offsetsOf(second, eraser.getUUID()));
            // a third loop, shorter again: the eraser's node at 100 is his own of the loop before, and carried on as any
            rotp.core.api.fate.LedgerSession third = BitesTheDustService.applyFateForTests(server, ownerUuid,
                    rotp.core.api.fate.Ledger.builder(source).length(20).build());
            helper.assertTrue(third != null && offsetsOf(third, eraser.getUUID()).equals(List.of(100))
                            && offsetsOf(third, bystander.getUUID()).equals(List.of(300)),
                    "A loop after the one he erased in lost what the loop before had fated: his "
                            + (third != null ? offsetsOf(third, eraser.getUUID()) : null) + ", the others' "
                            + (third != null ? offsetsOf(third, bystander.getUUID()) : null));
            third.end(KillerQueenAddon.id("gametest_over"));
            BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
            disconnect(eraser, "BTD carried-on fate test");
            disconnect(bystander, "BTD carried-on fate test");
            disconnect(armed.owner(), "BTD carried-on fate test");
            armed.host().discard();
            helper.succeed();
        });
    }

    private static List<Integer> offsetsOf(rotp.core.api.fate.LedgerSession fate, UUID subject) {
        return fate.ledger().nodes().stream().filter(node -> subject.equals(node.subject()))
                .map(rotp.core.api.fate.FateNode::offset).toList();
    }

    // row 35: blows whose damage passes invulnerability (Gold Experience Requiem's) bring the guard out and count as any
    // other; at the blast a summoned Requiem's answer (the core's BitesTheDustDetonateEvent, defused) ends it with no
    // blast and no rewind, and Killer Queen comes back
    @GameTest(template = "empty", batch = "btdRequiem", timeoutTicks = 120)
    public static void unavoidableBlowsCountAndARequiemAnswerDefusesTheBlast(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-requiem-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer requiem = makeCompatibleMockPlayer(helper, "kq-requiem-holder");
        holdHealth(requiem, 200.0D);
        Vec3 place = armed.host().position().add(2.0D, 0.0D, 0.0D);
        requiem.teleportTo(place.x, place.y, place.z);
        UUID requiemUuid = requiem.getUUID();
        int[] rewinds = countRewinds(helper, armed.owner());
        boolean[] answered = {false};
        listen(helper, BitesTheDustDetonateEvent.class, event -> {
            if (event.getTarget().getUUID().equals(requiemUuid)) {
                answered[0] = true;
                event.defuse();
            }
        });
        // a damage type in minecraft:bypasses_invulnerability with the holder behind it, as Requiem's attacks are
        DamageSource unavoidable = new DamageSource(helper.getLevel().registryAccess()
                .registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL), requiem);
        helper.assertTrue(unavoidable.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY),
                "fixture: the damage does not pass invulnerability.");
        armed.host().invulnerableTime = 0;
        armed.host().hurt(unavoidable, 1.0F);
        KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
        helper.assertTrue(guard != null, "An unavoidable blow on the host did not bring the guard out.");
        armed.host().invulnerableTime = 0;
        armed.host().hurt(new DamageSource(unavoidable.typeHolder(), requiem), 1.0F);
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0, "Two blows set it off.");
        guard.invulnerableTime = 0;
        guard.hurt(new DamageSource(unavoidable.typeHolder(), requiem), 1.0F);
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) >= 0,
                "The third unavoidable blow, on the guard, did not set it off.");
        helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + 4, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            helper.assertTrue(answered[0] && BitesTheDustService.phase(owner) == null && rewinds[0] == 0
                            && StandPower.get(owner).getSummonedStandEntity() != null,
                    "The Requiem's answer did not end it with no rewind and Killer Queen back: answered " + answered[0]
                            + ", phase " + BitesTheDustService.phase(owner) + ", rewinds " + rewinds[0]);
            disconnect(server.getPlayerList().getPlayer(requiemUuid), "BTD requiem test");
            armed.end();
            helper.succeed();
        });
    }

    // pass 2 finding: a Survival user's Arrow awakening outlives his death, so the time mark's skill and the chain stay;
    // the death ends the mark (G4)
    @GameTest(template = "empty", batch = "btdDeath", timeoutTicks = 40)
    public static void theArrowAwakeningOutlivesDeath(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer first = freshKillerQueen(helper, "kq-death-owner");
        exposeToTheBlast(first);
        first.setShiftKeyDown(true);
        helper.assertTrue(BitesTheDustAwakening.unlockFromStandArrowUse(first, new ItemStack(ModItems.STAND_ARROW.get()))
                        && BitesTheDustAwakening.isUnlocked(first),
                "fixture: the Arrow did not awaken Bites the Dust.");
        first.setShiftKeyDown(false);
        helper.assertTrue(BitesTheDustService.markTime(first), "fixture: the mark was refused.");
        first.hurt(helper.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(first.isDeadOrDying(), "fixture: the user did not die.");
        ServerPlayer respawned = server.getPlayerList().respawn(first, false,
                net.minecraft.world.entity.Entity.RemovalReason.KILLED);
        // the client's respawn request rebinds its connection so; else the disconnect leaves the new body online
        respawned.connection.player = respawned;
        // what every player tick asks of a Survival user
        BitesTheDustAwakening.enforceStandArrowGate(respawned);
        StandPower power = StandPower.get(respawned);
        helper.assertTrue(KillerQueenAddon.state(respawned).bitesTheDustAwakened()
                        && power.isAbilityUnlocked(KillerQueenAddon.TIME_MARK_NAME)
                        && BitesTheDustAwakening.isUnlocked(respawned),
                "The respawned user lost the Arrow's awakening: awakened "
                        + KillerQueenAddon.state(respawned).bitesTheDustAwakened() + ", time mark unlocked "
                        + power.isAbilityUnlocked(KillerQueenAddon.TIME_MARK_NAME));
        helper.assertTrue(BitesTheDustService.chain(server) != null,
                "Method 2's chain closed with the death.");
        helper.assertTrue(!KillerQueenAddon.state(respawned).hasBitesTheDustMarker()
                        && BitesTheDustService.sessionOf(respawned) == null,
                "The death did not end the mark.");
        disconnect(respawned, "BTD death test");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "btdLateCrackTracking", timeoutTicks = 160)
    public static void lateTrackerGetsTheCurrentCrackPhaseUntilCancellation(GameTestHelper helper) {
        Armed armed = arm(helper, "kq-crack-owner");
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-crack-trigger");
        holdHealth(trigger, 200.0);
        trigger.teleportTo(armed.host().getX() + 3, armed.host().getY(), armed.host().getZ());

        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), trigger));
        helper.runAfterDelay(2 + BitesTheDustService.EMERGE_TICKS + BitesTheDustService.LEAP_TICKS + 7, () -> {
            ServerPlayer viewer = makeCompatibleMockPlayer(helper, "kq-crack-late");
            viewer.setPos(trigger.position().add(0, 0, 2));
            viewer.setChunkTrackingView(ChunkTrackingView.of(trigger.chunkPosition(), 2));
            viewer.connection.chunkSender.dropChunk(viewer, trigger.chunkPosition());
            var tracker = trigger.serverLevel().getChunkSource().chunkMap.entityMap.get(trigger.getId());
            helper.assertTrue(tracker != null && !tracker.seenBy.contains(viewer.connection),
                    "Fixture: the late player already tracks the trigger");
            payloads(viewer);
            tracker.updatePlayer(viewer);
            var snapshots = payloads(viewer).stream().filter(BtdCrackSnapshotPayload.class::isInstance)
                    .map(BtdCrackSnapshotPayload.class::cast).toList();
            helper.assertTrue(tracker.seenBy.contains(viewer.connection) && snapshots.size() == 1,
                    "A late observer did not get one active crack snapshot: " + snapshots);
            var snapshot = snapshots.getFirst();
            helper.assertTrue(snapshot.entityId() == trigger.getId() && snapshot.duration() == BitesTheDustService.CRACK_TICKS
                            && snapshot.elapsed() >= 4 && snapshot.elapsed() <= 10,
                    "The late observer restarted or skipped the cracks: " + snapshot);
            BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
            boolean cleared = payloads(viewer).stream()
                    .anyMatch(packet -> packet instanceof rotp.addons.killerqueen.network.BtdCrackPayload clear
                            && clear.entityId() == trigger.getId() && clear.ticks() == 0);
            helper.assertTrue(cleared, "Cancel did not clear the current observer's cracks");
            tracker.removePlayer(viewer);
            tracker.updatePlayer(viewer);
            helper.assertTrue(payloads(viewer).stream().noneMatch(BtdCrackSnapshotPayload.class::isInstance),
                    "Re-pairing revived a canceled crack stage");
            armed.host().discard();
            helper.succeed();
        });
    }

    // T9 (DESIGN 3.12): during the hold every creature's thinking pauses and players take no harm and do nothing; the
    // second after the landing still protects them; then all is as before
    @GameTest(template = "empty", batch = "btdHold", timeoutTicks = 260)
    public static void theHoldPausesCreaturesAndTheLandingProtectsPlayers(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-hold-trigger");
        ServerPlayer bystander = makeCompatibleMockPlayer(helper, "kq-hold-bystander");
        holdHealth(trigger, 200.0D);
        holdHealth(bystander, 20.0D);
        Armed armed = arm(helper, "kq-hold-owner");
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        bystander.teleportTo(armed.host().getX() + 12.0D, armed.host().getY(), armed.host().getZ());
        assertNativeWalk(helper, bystander, true);
        assertNativeBoatMove(helper, bystander, true);
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 3);
        int detonated = 2 + BitesTheDustService.TRIGGER_DELAY_TICKS;
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), trigger));
        helper.runAfterDelay(detonated + 4, () -> {
            helper.assertTrue(BitesTheDustService.isHeldStill(server) && MobAiPause.isPaused(cow),
                    "The hold did not pause the creatures: held " + BitesTheDustService.isHeldStill(server));
            assertNativeWalk(helper, bystander, false);
            assertNativeBoatMove(helper, bystander, false);
            bystander.invulnerableTime = 0;
            bystander.hurt(helper.getLevel().damageSources().generic(), 4.0F);
            PlayerInteractEvent.RightClickItem use =
                    new PlayerInteractEvent.RightClickItem(bystander, InteractionHand.MAIN_HAND);
            NeoForge.EVENT_BUS.post(use);
            helper.assertTrue(bystander.getHealth() == bystander.getMaxHealth() && use.isCanceled(),
                    "A player took harm or acted during the hold: health " + bystander.getHealth() + ", use "
                            + !use.isCanceled());
            helper.assertTrue(!LivingHandUseBlockers.canUseHand(bystander, InteractionHand.MAIN_HAND),
                    "A gun with a packet of its own fires during the hold");
        });
        int landed = detonated + BitesTheDustService.DETONATION_HOLD_TICKS + 4;
        helper.runAfterDelay(landed, () -> {
            ServerPlayer after = server.getPlayerList().getPlayer(bystander.getUUID());
            ServerPlayer owner = server.getPlayerList().getPlayer(armed.owner().getUUID());
            helper.assertTrue(after != null && owner != null && BitesTheDustService.loops(owner) == 1,
                    "fixture: the blast did not rewind with the bystander present");
            exposeToTheBlast(after);
            after.invulnerableTime = 0;
            after.hurt(helper.getLevel().damageSources().generic(), 4.0F);
            helper.assertTrue(after.getHealth() == after.getMaxHealth(),
                    "The landing's protection let harm through: " + after.getHealth());
            assertNativeWalk(helper, after, false);
            helper.runAfterDelay(BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 10, () -> {
                // a rewind that lands later than counted puts a new player object in his place: looked up again
                ServerPlayer current = server.getPlayerList().getPlayer(bystander.getUUID());
                boolean[] seen = {false, false};
                Consumer<LivingIncomingDamageEvent> watch = event -> {
                    if (event.getEntity() == current) {
                        seen[0] = true;
                        seen[1] = event.isCanceled();
                    }
                };
                exposeToTheBlast(current);
                current.invulnerableTime = 0;
                NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingIncomingDamageEvent.class, watch);
                boolean applied;
                try {
                    applied = current.hurt(helper.getLevel().damageSources().generic(), 4.0F);
                }
                finally {
                    NeoForge.EVENT_BUS.unregister(watch);
                }
                helper.assertTrue(!BitesTheDustService.isHeldStill(server) && current.getHealth() < current.getMaxHealth(),
                        "The protection outlived its second: held " + BitesTheDustService.isHeldStill(server)
                                + ", health " + current.getHealth() + ", hurt " + applied + ", event " + seen[0]
                                + " cancelled " + seen[1] + ", same player " + (current == after) + ", mode "
                                + current.gameMode.getGameModeForPlayer() + ", invulnerable " + current.isInvulnerable()
                                + ", spawn protection " + spawnProtection(current) + ", removed " + current.isRemoved());
                assertNativeWalk(helper, current, true);
                helper.assertTrue(LivingHandUseBlockers.canUseHand(current, InteractionHand.MAIN_HAND),
                        "No gun fires after the hold");
                BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                disconnect(current, "BTD hold test");
                disconnect(server.getPlayerList().getPlayer(trigger.getUUID()), "BTD hold test");
                disconnect(owner, "BTD hold test");
                armed.host().discard();
                if (helper.getLevel().getEntity(cow.getUUID()) != null) {
                    helper.getLevel().getEntity(cow.getUUID()).discard();
                }
                helper.succeed();
            });
        });
    }

    private static void acknowledgeNativeTeleport(ServerPlayer player) {
        try {
            Field pending = net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredField("awaitingPositionFromClient");
            Field sequence = net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredField("awaitingTeleport");
            pending.setAccessible(true);
            sequence.setAccessible(true);
            if (pending.get(player.connection) != null) {
                player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(
                        sequence.getInt(player.connection)));
            }
            if (pending.get(player.connection) != null) {
                throw new IllegalStateException("Fixture: native teleport was not acknowledged");
            }
        }
        catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Fixture: native teleport state unavailable", failure);
        }
    }

    private static void assertNativeWalk(GameTestHelper helper, ServerPlayer player, boolean allowed) {
        acknowledgeNativeTeleport(player);
        player.connection.resetPosition();
        Vec3 start = player.position();
        Vec3 target = start.add(0.125, 0, 0);
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                target.x, target.y, target.z, player.onGround()));
        helper.assertTrue(player.position().distanceToSqr(allowed ? target : start) < 1.0E-10,
                "Native walk allowed=" + allowed + ", start=" + start + ", target=" + target
                        + ", actual=" + player.position());
        acknowledgeNativeTeleport(player);
    }

    /** Whether a hold takes what the player does, step, hand and ability, and the creature's thinking. */
    private static void assertHeld(GameTestHelper helper, ServerPlayer player, Cow cow, boolean held) {
        assertNativeWalk(helper, player, !held);
        var use = new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND);
        NeoForge.EVENT_BUS.post(use);
        StandPower power = StandPower.get(player);
        boolean hand = LivingHandUseBlockers.canUseHand(player, InteractionHand.MAIN_HAND);
        boolean refused = AbilityRefusals.refusal(power.getAbility("punch"), power) != null;
        helper.assertTrue(use.isCanceled() == held && hand != held && refused == held
                        && MobAiPause.isPaused(cow) == held,
                player.getGameProfile().getName() + " should be " + (held ? "held" : "free") + ": use taken "
                        + !use.isCanceled() + ", hand free " + hand + ", ability refused " + refused
                        + ", the cow beside paused " + MobAiPause.isPaused(cow));
    }

    private static void assertNativeBoatMove(GameTestHelper helper, ServerPlayer player, boolean allowed) {
        Vec3 playerStart = player.position();
        Boat boat = EntityType.BOAT.create(player.serverLevel());
        boat.setPos(playerStart);
        try {
            helper.assertTrue(player.serverLevel().addFreshEntity(boat) && player.startRiding(boat, true)
                            && boat.getControllingPassenger() == player,
                    "Fixture: player could not steer the boat");
            acknowledgeNativeTeleport(player);
            player.connection.tick();
            Vec3 start = boat.position();
            Vec3 target = start.add(0.125, 0, 0);
            var buffer = new net.minecraft.network.FriendlyByteBuf(Unpooled.buffer());
            try {
                buffer.writeDouble(target.x);
                buffer.writeDouble(target.y);
                buffer.writeDouble(target.z);
                buffer.writeFloat(boat.getYRot());
                buffer.writeFloat(boat.getXRot());
                player.connection.handleMoveVehicle(ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buffer));
            }
            finally {
                buffer.release();
            }
            helper.assertTrue(boat.position().distanceToSqr(allowed ? target : start) < 1.0E-10,
                    "Native boat movement allowed=" + allowed + ", start=" + start + ", actual=" + boat.position());
        }
        finally {
            player.stopRiding();
            boat.discard();
            player.teleportTo(playerStart.x, playerStart.y, playerStart.z);
            acknowledgeNativeTeleport(player);
        }
    }

    @GameTest(template = "empty", batch = "btdPressHostMembership", timeoutTicks = 360)
    public static void anUnrelatedEraserDoesNotSpareThePressHostOnTheNextLoop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        BitesTheDustService.openChain(server, 40, 20);
        onTestFinished(helper, () -> BitesTheDustService.openChain(server));
        ServerPlayer owner = freshKillerQueen(helper, "kq-press-owner");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        UUID hostId = host.getUUID();
        float markedHealth = host.getHealth();
        owner.teleportTo(host.getX() - 2.0D, host.getY(), host.getZ());
        owner.setShiftKeyDown(true);
        BitesTheDustAwakening.unlockFromStandArrowUse(owner, ModItems.STAND_ARROW.toStack());
        owner.setShiftKeyDown(false);
        helper.assertTrue(BitesTheDustAwakening.isUnlocked(owner), "fixture: Bites the Dust is locked");
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, "kq-press-erase");
        eraser.teleportTo(host.getX() + 12.0D, host.getY(), host.getZ());
        boolean[] erasing = {false};
        helper.onEachTick(() -> {
            if (erasing[0]) {
                TimeEraseRunningEvent.post(eraser, 1);
            }
        });
        List<RewindAppliedEvent> landings = new ArrayList<>();
        listen(helper, RewindAppliedEvent.class, event -> {
            if (event.getLevel() == level && event.getRewinder() != null
                    && owner.getUUID().equals(event.getRewinder().getUUID())) {
                landings.add(event);
            }
        });
        onTestFinished(helper, () -> {
            ServerPlayer current = server.getPlayerList().getPlayer(owner.getUUID());
            if (current != null) {
                BitesTheDustService.end(current, BitesTheDustService.EndCause.RECALL);
            }
            Entity cow = level.getEntity(hostId);
            if (cow != null) {
                cow.discard();
            }
        });
        helper.runAfterDelay(80, () -> {
            ChainSession chain = BitesTheDustService.chain(server);
            helper.assertTrue(chain != null && chain.canRewind() && host.tickCount >= chain.landingAge(),
                    "fixture: the host must predate the press checkpoint");
            StandPower power = StandPower.get(owner);
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power), "fixture: no summon");
            power.getSummonedStandEntity().getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(host);
            owner.setHealth(owner.getMaxHealth() * 0.2F);
            var result = BitesTheDustService.resetDay(owner);
            helper.assertTrue(result == BitesTheDustService.ResetResult.SUCCESS, "fixture: press refused: " + result);
            // Wound the cow after the newest eligible checkpoint. Its first restoration proves it was sampled.
            helper.runAfterDelay(BitesTheDustService.PRESS_REWIND_TICKS - 5, () -> {
                host.setHealth(markedHealth / 2.0F);
                erasing[0] = true;
            });
            helper.runAfterDelay(BitesTheDustService.PRESS_REWIND_TICKS + 4, () -> erasing[0] = false);
            helper.runAfterDelay(BitesTheDustService.PRESS_REWIND_TICKS
                    + BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 4, () -> {
                ServerPlayer back = server.getPlayerList().getPlayer(owner.getUUID());
                Entity restored = level.getEntity(hostId);
                helper.assertTrue(back != null && hostId.equals(BitesTheDustService.hostOf(back))
                                && restored instanceof Cow cow && cow.getHealth() == markedHealth
                                && landings.size() == 1 && landings.getFirst().isExcluded(eraser)
                                && !landings.getFirst().isExcluded(cow) && BitesTheDustService.erasers(server).isEmpty(),
                        "fixture: press must restore the cow, spare the unrelated eraser and let the erase expire");
                Cow cow = (Cow) restored;
                ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-press-hit");
                holdHealth(trigger, 200.0D);
                trigger.teleportTo(cow.getX() + 3.0D, cow.getY(), cow.getZ());
                startCountdownWithHits(helper, new Armed(helper, back, cow), trigger);
                cow.setHealth(markedHealth / 2.0F);
                helper.runAfterDelay(DETONATION_DONE, () -> {
                    ServerPlayer landed = server.getPlayerList().getPlayer(owner.getUUID());
                    helper.assertTrue(landed != null && BitesTheDustService.loops(landed) == 1
                                    && landings.size() == 2 && landings.getLast().getRewindPoint()
                                            == landings.getFirst().getRewindPoint(),
                            "fixture: the next detonation did not return to the same checkpoint");
                    LivingEntity current = BitesTheDustService.findLiving(server, hostId);
                    boolean excluded = landings.getLast().isExcluded(cow);
                    helper.assertTrue(!excluded && current != null && current.getHealth() == markedHealth,
                            "An unrelated erase at the press spared the host on the next loop: excluded=" + excluded
                                    + ", health=" + (current != null ? current.getHealth() : "missing")
                                    + ", checkpoint health=" + markedHealth);
                    helper.succeed();
                });
            });
        });
    }

    // a loop leaves the world's clock behind the game time by its length: a creature that came after the checkpoint and
    // before the loop's mark still came after the checkpoint, or the press would take its own host away
    @GameTest(template = "empty", batch = "btdPressAfterALoop", timeoutTicks = 500)
    public static void aPressAfterALoopKeepsAHostYoungerThanItsCheckpoint(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        BitesTheDustService.openChain(server, 120, 60);
        onTestFinished(helper, () -> BitesTheDustService.openChain(server));
        ServerPlayer owner = freshKillerQueen(helper, "kq-press-after-loop");
        owner.setShiftKeyDown(true);
        BitesTheDustAwakening.unlockFromStandArrowUse(owner, ModItems.STAND_ARROW.toStack());
        owner.setShiftKeyDown(false);
        helper.assertTrue(BitesTheDustAwakening.isUnlocked(owner), "fixture: Bites the Dust is locked");
        Cow bomb = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        owner.teleportTo(bomb.getX() - 2.0D, bomb.getY(), bomb.getZ());
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-press-after-loop-hit");
        holdHealth(trigger, 200.0D);
        trigger.teleportTo(bomb.getX() + 3.0D, bomb.getY(), bomb.getZ());
        Cow[] grabbed = new Cow[1];
        onTestFinished(helper, () -> {
            ServerPlayer current = server.getPlayerList().getPlayer(owner.getUUID());
            if (current != null) {
                BitesTheDustService.end(current, BitesTheDustService.EndCause.RECALL);
            }
            bomb.discard();
            if (grabbed[0] != null) {
                grabbed[0].discard();
            }
        });
        helper.startSequence()
                .thenExecuteAfter(15, () -> grabbed[0] = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 4))
                .thenExecuteAfter(15, () -> helper.assertTrue(BitesTheDustService.armBitesTheDust(owner,
                                bomb.getUUID(), level.getGameTime(), level.dimension().location()),
                        "fixture: the bomb could not be armed"))
                .thenExecuteAfter(2, () -> BitesTheDustService.triggerForTests(owner, trigger))
                .thenExecuteAfter(DETONATION_DONE, () -> {
                    helper.assertTrue(BitesTheDustService.loops(owner) == 1, "fixture: the bomb brought no loop");
                    BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
                })
                .thenWaitUntil(() -> helper.assertTrue(BitesTheDustService.chain(server).canRewind(),
                        "fixture: no checkpoint is old enough for the press"))
                .thenExecute(() -> {
                    ChainSession chain = BitesTheDustService.chain(server);
                    long born = grabbed[0].getPersistentData().getLong(BitesTheDustService.BORN_TAG);
                    helper.assertTrue(level.getEntity(grabbed[0].getUUID()) == grabbed[0]
                                    && chain.landingGameTime() < born
                                    && level.getGameTime() - chain.landingAge() > born,
                            "fixture: the loop must lie between the checkpoint and the press: " + born + ", "
                                    + chain.landingGameTime() + ", " + chain.landingAge());
                    StandPower power = StandPower.get(owner);
                    power.setStamina(power.getMaxStamina());
                    helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power), "fixture: no summon");
                    power.getSummonedStandEntity().getData(ModDataAttachmentTypes.LIVING_GRAB.get())
                            .setGrabTarget(grabbed[0]);
                    owner.setHealth(owner.getMaxHealth() * 0.2F);
                    var result = BitesTheDustService.resetDay(owner);
                    helper.assertTrue(result == BitesTheDustService.ResetResult.SUCCESS, "fixture: refused: " + result);
                })
                .thenExecuteAfter(BitesTheDustService.PRESS_REWIND_TICKS + 4, () -> helper.assertTrue(
                        level.getEntity(grabbed[0].getUUID()) == grabbed[0]
                                && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED
                                && grabbed[0].getUUID().equals(BitesTheDustService.hostOf(owner)),
                        "The press took its host away: " + grabbed[0] + ", phase " + BitesTheDustService.phase(owner)))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "btdForeignRewindScope", timeoutTicks = 60)
    public static void aForeignRewindOnlyEndsPendingTriggersItReaches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null && nether != level, "fixture: no second level for the foreign rewind");
        Armed armed = new Armed(helper, freshKillerQueen(helper, "kq-scope-owner"),
                helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1));
        onTestFinished(helper, armed::end);
        armed.owner().teleportTo(armed.host().getX() - 2.0D, armed.host().getY(), armed.host().getZ());
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-scope-hit");
        holdHealth(trigger, 200.0D);
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        AABB near = armed.host().getBoundingBox().inflate(12.0D);
        Set<UUID> subjects = Set.of(armed.owner().getUUID(), armed.host().getUUID(), trigger.getUUID());
        ResourceLocation mandom = ResourceLocation.fromNamespaceAndPath("rotp_mandom", "time_rewind");
        ResourceLocation requiem = ResourceLocation.fromNamespaceAndPath("geraddon", "return_to_zero");
        record Rewind(String scope, ServerLevel world, AABB area, Set<UUID> excluded, Set<UUID> spared) {}
        List<String> cancelled = new ArrayList<>();
        var sequence = helper.startSequence();
        // Start a fresh, sampled run for each event so the first erroneous cancellation cannot mask the others.
        for (Rewind rewind : List.of(
                new Rewind("outside region", level, near.move(256.0D, 0.0D, 0.0D), Set.of(), Set.of()),
                new Rewind("other level", nether, near, Set.of(), Set.of()),
                new Rewind("excluded", level, near, subjects, Set.of()),
                new Rewind("spared time users", level, near, Set.of(), subjects))) {
            sequence.thenExecute(() -> helper.assertTrue(BitesTheDustService.armBitesTheDust(
                            armed.owner(), armed.host().getUUID(), level.getGameTime(), level.dimension().location()),
                    "fixture: could not arm a fresh run for " + rewind.scope()));
            sequence.thenExecuteAfter(3, () -> {
                HistorySession session = BitesTheDustService.sessionOf(armed.owner());
                helper.assertTrue(session != null && session.state() == HistorySession.State.OPEN
                                && session.markGameTime() < level.getGameTime(),
                        "fixture: the mark did not precede the pending trigger for " + rewind.scope());
                startCountdownWithHits(helper, armed, trigger);
                RewindAppliedEvent.post(null, rewind.world(), session.markGameTime(), rewind.area(),
                        rewind.spared().isEmpty() ? mandom : requiem, rewind.excluded(), rewind.spared());
                if (!trigger.getUUID().equals(BitesTheDustService.pendingTriggerForTests(
                        level.getServer(), armed.owner().getUUID()))) {
                    cancelled.add(rewind.scope());
                }
                BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
            });
        }
        sequence.thenExecute(() -> helper.assertTrue(cancelled.isEmpty(),
                "A foreign rewind cancelled unrelated pending triggers: " + cancelled)).thenSucceed();
    }

    // Both users have marked the time before a Return to Zero begins. One has lodged before it too, the other since: the
    // zero takes back the second lodge, which ends with its run, and leaves the first alone.
    @GameTest(template = "empty", batch = "btdReturnToZeroLodge", timeoutTicks = 60)
    public static void aReturnToZeroEndsTheLodgeItUndoesAndNoOther(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PlayerList players = level.getServer().getPlayerList();
        ResourceLocation toZero = ResourceLocation.fromNamespaceAndPath("geraddon", "return_to_zero");
        Armed before = arm(helper, "kq-zero-before");
        onTestFinished(helper, before::end);
        Armed since = new Armed(helper, freshKillerQueen(helper, "kq-zero-since"),
                helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3));
        onTestFinished(helper, since::end);
        since.owner().teleportTo(since.host().getX() - 2.0D, since.host().getY(), since.host().getZ());
        helper.assertTrue(BitesTheDustService.markTime(since.owner()), "fixture: the time could not be marked");
        ServerPlayer requiem = makeCompatibleMockPlayer(helper, "kq-zero-user");
        requiem.teleportTo(since.owner().getX(), since.owner().getY(), since.owner().getZ() - 1.0D);
        UUID[] whoStays = {requiem.getUUID(), before.host().getUUID(), since.host().getUUID()};
        WholeWorldSession[] zero = new WholeWorldSession[1];
        List<String> rewound = new ArrayList<>();
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    var opened = WorldHistory.openWholeWorld(level.getServer(), WholeWorldRequest.of(toZero, requiem.getUUID(),
                            new WholeWorldRequest.Square(level.dimension(), new ChunkPos(since.host().blockPosition()), 1)));
                    helper.assertTrue(opened.opened(), "fixture: the zero was refused: " + opened.refusal());
                    zero[0] = opened.session();
                    onTestFinished(helper, zero[0]::close);
                })
                .thenExecuteAfter(2, () -> {
                    helper.assertTrue(BitesTheDustService.armBitesTheDust(since.owner(), since.host().getUUID(),
                                    level.getGameTime(), level.dimension().location())
                                    && BitesTheDustService.hasLodgedHost(since.owner())
                                    && KillerQueenAddon.state(since.owner()).hasBitesTheDustVictim(),
                            "fixture: the second user could not lodge");
                    WorldHistory.runAtSafePoint(level.getServer(), () -> {
                        var rewind = zero[0].prepareRewind(
                                RewindRequest.by(requiem.getUUID()).respectingTimeImmunities().leaving(whoStays));
                        if (rewind.ready() && rewind.run()) {
                            RewindAppliedEvent.post(requiem, level, zero[0].markGameTime(),
                                    since.host().getBoundingBox().inflate(16.0D), toZero, Set.of(whoStays));
                        }
                        rewound.add(rewind.status().toString());
                    });
                })
                .thenExecuteAfter(4, () -> {
                    ServerPlayer undone = players.getPlayer(since.owner().getUUID());
                    ServerPlayer kept = players.getPlayer(before.owner().getUUID());
                    helper.assertTrue(undone != null && undone != since.owner() && kept != null && kept != before.owner(),
                            "fixture: the zero did not take both users back: " + rewound);
                    helper.assertTrue(BitesTheDustService.phase(undone) == null && !BitesTheDustService.isLodged(undone)
                                    && !KillerQueenAddon.state(undone).hasBitesTheDustVictim()
                                    && !KillerQueenAddon.state(undone).hasBitesTheDustMarker(),
                            "The lodge the zero undid goes on: phase " + BitesTheDustService.phase(undone));
                    helper.assertTrue(BitesTheDustService.phase(kept) == BitesTheDustService.Phase.LODGED
                                    && before.host().getUUID().equals(BitesTheDustService.hostOf(kept))
                                    && KillerQueenAddon.state(kept).hasBitesTheDustVictim(),
                            "The zero ended a lodge from before it: phase " + BitesTheDustService.phase(kept));
                })
                .thenSucceed();
    }

    // test 10: Return to Zero (a summoned Requiem's defuse), the Disabler near the host, and the user's death end
    // Bites the Dust with no blast, and Killer Queen comes back
    @GameTest(template = "empty", batch = "btdWaysOut", timeoutTicks = 120)
    public static void theWaysOutEndItWithNoBlastAndKillerQueenBack(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed defused = arm(helper, "kq-out-ger");
        List<HostTicket> defusedTickets = hostTickets(server, defused.owner().getUUID());
        listen(helper, BitesTheDustDetonateEvent.class, event -> {
            if (event.getOwner().getUUID().equals(defused.owner().getUUID())) {
                event.defuse();
            }
        });
        ServerPlayer target = makeCompatibleMockPlayer(helper, "kq-out-target");
        holdHealth(target, 20.0D);
        target.setPos(defused.host().position().add(2.0D, 0.0D, 0.0D));
        BitesTheDustService.triggerForTests(defused.owner(), target);

        Armed disabled = arm(helper, "kq-out-disabler");
        List<HostTicket> disabledTickets = hostTickets(server, disabled.owner().getUUID());
        ServerPlayer caster = makeCompatibleMockPlayer(helper, "kq-out-caster");
        caster.setPos(disabled.host().position());
        StandNullificationEvent.post(caster, disabled.host().position(), 4.0D,
                KillerQueenAddon.id("test_disabler"));
        helper.assertTrue(BitesTheDustService.phase(disabled.owner()) == null
                        && !KillerQueenAddon.state(disabled.owner()).hasBitesTheDustVictim(),
                "The Disabler near the host left Bites the Dust.");

        Armed widowed = arm(helper, "kq-out-death");
        List<HostTicket> widowedTickets = hostTickets(server, widowed.owner().getUUID());
        exposeToTheBlast(widowed.owner());
        widowed.owner().hurt(widowed.owner().damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(BitesTheDustService.phase(widowed.owner()) == null,
                "The user's death left Bites the Dust.");

        helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + 4, () -> {
            helper.assertTrue(BitesTheDustService.phase(defused.owner()) == null
                            && target.isAlive()
                            && Float.compare(target.getHealth(), target.getMaxHealth()) == 0
                            && StandPower.get(defused.owner()).getSummonedStandEntity() != null,
                    "Return to Zero still blew up its target, or Killer Queen did not come back.");
            assertNoHostTicketAfterEnd(helper, defused.owner(), defusedTickets, BitesTheDustService.EndCause.RETURN_TO_ZERO);
            assertNoHostTicketAfterEnd(helper, disabled.owner(), disabledTickets, BitesTheDustService.EndCause.DISABLER);
            assertNoHostTicketAfterEnd(helper, widowed.owner(), widowedTickets, BitesTheDustService.EndCause.OWNER_DEATH);
            disconnect(target, "BTD ways out");
            disconnect(caster, "BTD ways out");
            defused.end();
            disabled.end();
            widowed.end();
            helper.succeed();
        });
    }

    // test 3 (phase A part): the press's settled blast is what strike leaves; armour, Resistance, Resolve, a totem counted
    @GameTest(template = "empty", batch = "btdSettle", timeoutTicks = 20)
    public static void theSettledBlastIsWhatTheBlastLeaves(GameTestHelper helper) {
        ServerPlayer owner = makeCompatibleMockPlayer(helper, "kq-settle-owner");
        ServerPlayer armoured = makeCompatibleMockPlayer(helper, "kq-settle-armour");
        holdHealth(armoured, 200.0D);
        armoured.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        armoured.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        armoured.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 1));
        armoured.setAbsorptionAmount(4.0F);
        ServerPlayer resolved = freshKillerQueen(helper, "kq-settle-resolved");
        holdHealth(resolved, 200.0D);
        resolved.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 600, 0));
        for (ServerPlayer survivor : List.of(armoured, resolved)) {
            BitesTheDustBlast.Settled settled = BitesTheDustBlast.settle(survivor, owner);
            BitesTheDustBlast.strike(survivor, owner);
            helper.assertTrue(settled != null && !settled.dies()
                            && Math.abs(settled.healthAfter() - survivor.getHealth()) < 1.0E-3F,
                    survivor.getScoreboardName() + ": the settled health " + (settled != null ? settled.healthAfter() : -1)
                            + " is not what the blast left: " + survivor.getHealth());
        }
        ServerPlayer plain = makeCompatibleMockPlayer(helper, "kq-settle-plain");
        holdHealth(plain, 20.0D);
        BitesTheDustBlast.Settled dead = BitesTheDustBlast.settle(plain, owner);
        plain.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        BitesTheDustBlast.Settled saved = BitesTheDustBlast.settle(plain, owner);
        ServerPlayer creative = makeCompatibleMockPlayer(helper, "kq-settle-creative");
        helper.assertTrue(dead != null && dead.dies() && saved != null && !saved.dies() && saved.totemUsed()
                        && BitesTheDustBlast.settle(creative, owner) == null,
                "A plain death, a totem or a Creative player was settled wrong.");
        for (ServerPlayer player : List.of(owner, armoured, resolved, plain, creative)) {
            disconnect(player, "BTD settle test");
        }
        helper.succeed();
    }

    // test 3 (phase A part): method 2 is refused without a grab and above a quarter of the user's health
    @GameTest(template = "empty", batch = "btdSettle", timeoutTicks = 20)
    public static void thePressNeedsAGrabAndDespair(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-press-owner");
        exposeToTheBlast(owner);
        helper.assertTrue(BitesTheDustService.checkPress(owner) == BitesTheDustService.ResetResult.NO_GRAB,
                "The press was allowed without a grab.");
        helper.assertTrue(BitesTheDustService.resetDay(owner) != BitesTheDustService.ResetResult.SUCCESS,
                "Method 2 fired with no chain in the core.");
        disconnect(owner, "BTD press test");
        helper.succeed();
    }

    // test 14: the Disabler takes another owner's primary bomb, block bomb, item bombs and Sheer Heart Attack in
    // range, without an explosion, and leaves the caster's own
    @GameTest(template = "empty", batch = "btdDisabler", timeoutTicks = 20)
    public static void theDisablerTakesOtherOwnersBombsInRange(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-disabler-owner");
        ServerPlayer caster = freshKillerQueen(helper, "kq-disabler-caster");
        Cow bombed = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 1);
        Cow castersOwn = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        helper.assertTrue(KillerQueenStateService.markPrimaryBomb(owner, bombed)
                        && KillerQueenStateService.markPrimaryBomb(caster, castersOwn),
                "fixture: the primary bombs were not planted.");
        BlockPos block = helper.absolutePos(new BlockPos(2, 1, 2));
        setFixtureBlock(helper, block, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        helper.assertTrue(KillerQueenStateService.markBlockBomb(owner, block), "fixture: no block bomb.");
        ItemStack stack = new ItemStack(Items.APPLE);
        net.minecraft.world.item.component.CustomData.update(
                net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack,
                tag -> tag.putUUID(rotp.addons.killerqueen.state.ItemBombService.OWNER_TAG, owner.getUUID()));
        net.minecraft.world.entity.item.ItemEntity item = new net.minecraft.world.entity.item.ItemEntity(
                helper.getLevel(), bombed.getX(), bombed.getY(), bombed.getZ(), stack);
        helper.getLevel().addFreshEntity(item);
        caster.setPos(bombed.position());
        float health = bombed.getHealth();
        StandNullificationEvent.post(caster, bombed.position(), 6.0D, KillerQueenAddon.id("test_disabler"));
        KillerQueenState state = KillerQueenAddon.state(owner);
        helper.assertTrue(!state.hasPrimaryBomb() && state.blockBombPos() == null
                        && KillerQueenAddon.state(caster).hasPrimaryBomb(),
                "The Disabler left another owner's bomb or took the caster's.");
        helper.assertTrue(!rotp.addons.killerqueen.state.ItemBombService.isBomb(item.getItem(), owner.getUUID())
                        && bombed.isAlive() && Float.compare(bombed.getHealth(), health) == 0,
                "The Disabler left an item bomb marked, or something exploded.");
        item.discard();
        bombed.discard();
        castersOwn.discard();
        disconnect(owner, "BTD disabler test");
        disconnect(caster, "BTD disabler test");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "btdPolicies", timeoutTicks = 40)
    public static void arrowInputsAndNonPlayerAttackerFollowDonorPolicy(GameTestHelper helper) {
        ServerPlayer rightNormal = freshLockedKillerQueen(helper, "kq-right-normal");
        ServerPlayer rightBeetle = freshLockedKillerQueen(helper, "kq-right-beetle");
        ServerPlayer rightMeteor = freshLockedKillerQueen(helper, "kq-right-meteor");
        ServerPlayer canceled = freshLockedKillerQueen(helper, "kq-arrow-cancel");
        ServerPlayer hitNormal = freshLockedKillerQueen(helper, "kq-hit-normal");
        ServerPlayer hitBeetle = freshLockedKillerQueen(helper, "kq-hit-beetle");
        ServerPlayer hitMeteor = freshLockedKillerQueen(helper, "kq-hit-meteor");
        rightNormal.setShiftKeyDown(true);
        StandManualInput.setServerVariationKey(rightNormal, false);
        try {
            useArrow(rightNormal, ModItems.STAND_ARROW.toStack(), false);
            helper.assertTrue(!BitesTheDustAwakening.isUnlocked(rightNormal),
                    "An explicit Variation release must override the player's Sneak state.");
            rightNormal.setShiftKeyDown(false);
            StandManualInput.setServerVariationKey(rightNormal, true);
            useArrow(rightNormal, ModItems.STAND_ARROW.toStack(), false);
        } finally {
            StandManualInput.clear(rightNormal);
        }
        rightBeetle.setShiftKeyDown(true);
        rightMeteor.setShiftKeyDown(true);
        canceled.setShiftKeyDown(true);
        useArrow(rightBeetle, ModItems.STAND_ARROW_BEETLE.toStack(), false);
        useArrow(rightMeteor, ModItems.STAND_ARROW_METEORITE.toStack(), false);
        useArrow(canceled, ModItems.STAND_ARROW.toStack(), true);
        Cow arrowSource = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
        hitWithArrow(helper, hitNormal, arrowSource, ModItems.STAND_ARROW.toStack(), false);
        hitWithArrow(helper, hitBeetle, arrowSource, ModItems.STAND_ARROW_BEETLE.toStack(), false);
        hitWithArrow(helper, hitMeteor, arrowSource, ModItems.STAND_ARROW_METEORITE.toStack(), false);
        hitWithArrow(helper, canceled, arrowSource, ModItems.STAND_ARROW.toStack(), true);
        helper.assertTrue(BitesTheDustAwakening.isUnlocked(rightNormal),
                "Variation must awaken Bites the Dust without Sneak.");
        helper.assertTrue(BitesTheDustAwakening.isUnlocked(rightBeetle),
                "Without a Variation report, Sneak must still awaken Bites the Dust.");
        helper.assertTrue(
                !BitesTheDustAwakening.isUnlocked(rightMeteor)
                        && BitesTheDustAwakening.isUnlocked(hitNormal)
                        && BitesTheDustAwakening.isUnlocked(hitBeetle)
                        && BitesTheDustAwakening.isUnlocked(hitMeteor)
                        && !BitesTheDustAwakening.isUnlocked(canceled),
                "Arrow hits must accept every StandArrowEntity variant, and modified "
                        + "right-click excludes meteorite and canceled events.");
        arrowSource.discard();
        for (ServerPlayer player : List.of(rightNormal, rightBeetle, rightMeteor, canceled, hitNormal, hitBeetle,
                hitMeteor)) {
            disconnect(player, "BTD policy test complete");
        }
        helper.succeed();
    }

    /*
     * The mock players of a BTD safety test leave when it fails or times out as well, relogged ones included.
     */
    @GameTest(template = "empty", batch = "btdMockPlayerCleanup", timeoutTicks = 40)
    public static void aFailedBtdTestLetsGoOfItsMockPlayers(GameTestHelper helper) {
        UUID ownerUuid = UUID.randomUUID();
        List<MockPlayerExit> exits = new ArrayList<>();
        ServerPlayer first = makeCompatibleMockPlayer(helper, ownerUuid, "kq-btd-cleanup-relog", exits);
        disconnect(first, "BTD cleanup relog");
        ServerPlayer again = makeCompatibleMockPlayer(helper, ownerUuid, "kq-btd-cleanup-relog", exits);
        ServerPlayer bystander = makeCompatibleMockPlayer(helper, UUID.randomUUID(), "kq-btd-cleanup-bystander", exits);
        helper.assertTrue(exits.size() == 3, "A BTD mock player was not registered for cleanup.");
        for (MockPlayerExit exit : exits) {
            exit.testFailed(helper.testInfo, null);
        }
        helper.succeedWhen(() -> {
            PlayerList players = helper.getLevel().getServer().getPlayerList();
            helper.assertTrue(
                    again.hasDisconnected()
                            && bystander.hasDisconnected()
                            && players.getPlayer(ownerUuid) == null
                            && players.getPlayer(bystander.getUUID()) == null,
                    "A failed BTD test left a mock player logged in (" + again.hasDisconnected()
                            + " relogged owner, " + bystander.hasDisconnected() + " bystander gone).");
        });
    }

    @GameTest(template = "empty", templateNamespace = "rotp_owner_decisions", batch = "btdPolicies", timeoutTicks = 40)
    public static void creativeAndConfigBypassPersistArrowAwakening(GameTestHelper helper) {
        net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<Boolean> skip =
                rotp.core.JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "Stand Progression", "skipStandProgression"));
        boolean previous = skip.get();
        ServerPlayer creative = null;
        ServerPlayer configured = null;
        try {
            skip.set(false);
            creative = freshLockedKillerQueen(helper, "btd-creative-bypass");
            creative.setGameMode(GameType.CREATIVE);
            StandPower.get(creative).skipProgression();
            BitesTheDustAwakening.enforceStandArrowGate(creative);
            helper.assertTrue(BitesTheDustAwakening.isUnlocked(creative),
                    "Creative progression must not be relocked by the Arrow gate");
            creative.setGameMode(GameType.SURVIVAL);
            BitesTheDustAwakening.enforceStandArrowGate(creative);
            helper.assertTrue(BitesTheDustAwakening.isUnlocked(creative),
                    "A completed progression bypass must remain learned after changing mode");
            configured = freshLockedKillerQueen(helper, "btd-config-bypass");
            skip.set(true);
            StandPower.get(configured).skipProgression();
            BitesTheDustAwakening.enforceStandArrowGate(configured);
            helper.assertTrue(BitesTheDustAwakening.isUnlocked(configured),
                    "skipStandProgression must bypass the Arrow gate in survival");
        }
        finally {
            skip.set(previous);
            if (creative != null) creative.discard();
            if (configured != null) configured.discard();
        }
        helper.succeed();
    }

    // ---------------------------------------------------------------- pass 4d

    // P4-b2 arrows (coordinator's ruling): a shot at the host that Killer Queen stops is an attack on him, whatever the
    // throw-back roll. At chance 0 the archer's three full draws from 15 blocks set it off as three blows would, each one
    // stopped and none thrown back. (In pass 4d the shots came 31 and 37 s apart: the count started again after 30 s.)
    @GameTest(template = "empty", batch = "btdP4dArrows", timeoutTicks = 300)
    public static void aStoppedShotAtTheHostCountsWhateverTheThrowBackRoll(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer archer = makeCompatibleMockPlayer(helper, "kq-p4d-archer");
        holdHealth(archer, 40.0D);
        Armed armed = armForAwayTest(helper, "kq-p4d-arrow-owner");
        ServerPlayer owner = armed.owner();
        Cow host = armed.host();
        ChunkPos lane = new ChunkPos(helper.absolutePos(BlockPos.ZERO).west(64));
        Vec3 hostAt = new Vec3(lane.getMaxBlockX() - 3.5D, host.getY(), lane.getMiddleBlockZ() + 0.5D);
        Vec3 archerAt = hostAt.add(15.0D, 0.0D, 0.0D);
        Vec3 ownerAt = hostAt.add(-2.0D, 0.0D, 2.0D);
        holdLocalChunks(helper).hold(ownerAt, archerAt);
        host.setNoGravity(true);
        host.setPos(hostAt);
        owner.teleportTo(ownerAt.x, ownerAt.y, ownerAt.z);
        archer.teleportTo(archerAt.x, archerAt.y, archerAt.z);
        archer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
        archer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 3));
        var chance = KillerQueenConfig.GUARD_THROW_BACK_CHANCE;
        double previous = chance.get();
        onTestFinished(helper, () -> chance.set(previous));
        chance.set(0.0D);
        List<Arrow> arrows = new ArrayList<>();
        onTestFinished(helper, () -> arrows.forEach(Arrow::discard));
        var sequence = helper.startSequence().thenIdle(3);
        for (int shot = 1; shot <= 3; shot++) {
            int ordinal = shot;
            sequence.thenExecute(() -> {
                archer.setDeltaMovement(Vec3.ZERO);
                arrows.add(shootFullDraw(helper, archer, host));
            }).thenWaitUntil(() -> {
                Arrow arrow = arrows.get(ordinal - 1);
                helper.assertTrue(arrow.isRemoved() || arrow.getDeltaMovement().x > 0.0D,
                        "Full-draw arrow " + ordinal + " has not reached Killer Queen yet: at " + arrow.position());
            }).thenExecute(() -> {
                Arrow arrow = arrows.get(ordinal - 1);
                helper.assertTrue(arrow.getOwner() == archer && archer.getHealth() == archer.getMaxHealth()
                                && host.getHealth() == host.getMaxHealth(),
                        "At chance 0 arrow " + ordinal + " was not simply stopped: owner " + arrow.getOwner()
                                + ", archer " + archer.getHealth() + ", host " + host.getHealth());
                helper.assertTrue(ordinal < 3
                                ? BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED
                                : archer.getUUID().equals(BitesTheDustService.pendingTriggerForTests(server,
                                        owner.getUUID())),
                        "After stopped arrow " + ordinal + " the run is " + BitesTheDustService.phase(owner)
                                + " with trigger " + BitesTheDustService.pendingTriggerForTests(server, owner.getUUID()));
            });
        }
        sequence.thenExecute(() -> BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL)).thenSucceed();
    }

    // P4-b2 melee: what set it off were King Crimson's punches, out with its user since its reflex erase and reaching
    // the guard from 4.8 blocks. A blow on Killer Queen over its host is one on the host (owner G4 Q1); the user's own
    // swings from 5.8 blocks reach nothing and count nothing.
    @GameTest(template = "empty", batch = "btdP4dReach", timeoutTicks = 60)
    public static void aStandsPunchOnTheGuardCountsAndASwingThatReachesNothingDoesNot(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = armForAwayTest(helper, "kq-p4d-reach-owner");
        UUID ownerUuid = armed.owner().getUUID();
        LivingEntity host = armed.host();
        ServerPlayer attacker = makeCompatibleMockPlayer(helper, "kq-p4d-reach-attacker");
        holdHealth(attacker, 200.0D);
        Vec3 away = host.position().add(5.8D, 0.0D, 0.0D);
        attacker.teleportTo(away.x, away.y, away.z);
        attacker.lookAt(EntityAnchorArgument.Anchor.EYES, host.getEyePosition());
        for (int swing = 0; swing < 3; swing++) {
            attacker.connection.handleInteract(
                    net.minecraft.network.protocol.game.ServerboundInteractPacket.createAttackPacket(host, false));
            attacker.swing(InteractionHand.MAIN_HAND);
        }
        helper.assertTrue(BitesTheDustService.guardOf(armed.owner()) == null
                        && BitesTheDustService.phase(armed.owner()) == BitesTheDustService.Phase.LODGED,
                "Swings from 5.8 blocks reached the host: guard " + BitesTheDustService.guardOf(armed.owner())
                        + ", phase " + BitesTheDustService.phase(armed.owner()));
        StandPower power = setKillerQueen(helper, attacker, "punching Stand's user");
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(attacker, power)
                        && power.getSummonedStandEntity() != null,
                "fixture: the attacker's Stand could not be summoned.");
        StandEntity stand = power.getSummonedStandEntity();
        var standAttack = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getHolderOrThrow(rotp.core.init.ModDamageTypes.STAND_ATTACK);
        stand.hurtWithStandAttack(host, new DamageSource(standAttack, stand, attacker), 4.0F);
        KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
        helper.assertTrue(guard != null, "The Stand's punch on the host did not bring the guard out.");
        stand.hurtWithStandAttack(guard, new DamageSource(standAttack, stand, attacker), 4.0F);
        helper.assertTrue(BitesTheDustService.pendingAgeForTests(server, ownerUuid) < 0, "Two punches set it off.");
        stand.hurtWithStandAttack(guard, new DamageSource(standAttack, stand, attacker), 4.0F);
        helper.assertTrue(attacker.getUUID().equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                "The Stand's third punch, on the guard, did not set it off: trigger "
                        + BitesTheDustService.pendingTriggerForTests(server, ownerUuid));
        BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
        disconnect(attacker, "BTD reach test");
        helper.succeed();
    }

    // P4-b2 last chance (row 38's intent): King Crimson's passive erase answers the blast's killing hit as it answers any
    // killing hit. Its contract stands in here: KingCrimsonReflexErase answers in a LOWEST incoming-damage listener and
    // lets through a hit that pierces invulnerability or kills by command; KingCrimsonEraseReach keeps its user
    // invulnerable to all else while he erases. The blast must not pierce the erase, and a trigger whose erase begins at
    // the blast is not struck: nothing rewinds and no fate takes him.
    @GameTest(template = "empty", batch = "btdP4dLastChance", timeoutTicks = 260)
    public static void anEraseBegunByTheBlastKeepsItsTriggerOutOfTheBlastAndItsRewind(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-p4d-last-owner");
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, "kq-p4d-last-eraser");
        holdHealth(eraser, 20.0D);
        eraser.teleportTo(armed.host().getX() - 3.0D, armed.host().getY(), armed.host().getZ());
        int[] rewinds = countRewinds(helper, armed.owner());
        boolean[] erasing = {false};
        java.util.function.Predicate<DamageSource> pierces = source ->
                source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)
                        || rotp.core.api.damage.DefencePiercing.piercesInvulnerability(source);
        listen(helper, EventPriority.LOWEST, LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() == eraser && !erasing[0] && !pierces.test(event.getSource())
                    && event.getAmount() >= eraser.getHealth() + eraser.getAbsorptionAmount()) {
                event.setCanceled(true);
                erasing[0] = true;
            }
        });
        listen(helper, EventPriority.LOWEST, net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent.class,
                event -> {
                    if (erasing[0] && event.getEntity() == eraser && !pierces.test(event.getSource())) {
                        event.setInvulnerable(true);
                    }
                });
        helper.onEachTick(() -> {
            if (erasing[0] && !eraser.hasDisconnected()) {
                TimeEraseRunningEvent.post(eraser, 1);
            }
        });
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), eraser));
        helper.runAfterDelay(2 + DETONATION_DONE, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(armed.owner().getUUID());
            ServerPlayer now = server.getPlayerList().getPlayer(eraser.getUUID());
            helper.assertTrue(erasing[0] && now == eraser && eraser.isAlive() && !BitesTheDustService.isHeldDead(eraser),
                    "The blast's killing hit did not start the erase, or struck through it: erasing " + erasing[0]
                            + ", health " + (now != null ? now.getHealth() : -1.0F) + ", held "
                            + BitesTheDustService.isHeldDead(eraser) + ", rewound " + (now != eraser));
            helper.assertTrue(owner != null && rewinds[0] == 0 && BitesTheDustService.loops(owner) == 0
                            && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED,
                    "The world rewound around a trigger who escaped the blast by his erase: rewinds " + rewinds[0]
                            + ", phase " + (owner != null ? BitesTheDustService.phase(owner) : null));
            erasing[0] = false;
            disconnect(eraser, "BTD last chance test");
            armed.end();
            helper.succeed();
        });
    }

    // row 39 (coordinator's ruling): a player killed inside the loop by anything but the blast comes back with the rewind
    // as he was at its landing (place, health, food, levels, inventory, effects, game mode), his client off the death
    // screen and his death's drops gone; only the blast's deaths come due again
    @GameTest(template = "empty", batch = "btdP4dRevive", timeoutTicks = 400)
    public static void aPlayerKilledInsideTheLoopComesBackAndOnlyTheBlastsDeathsAreFated(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-p4d-revive-trigger");
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-p4d-revive-victim");
        holdHealth(trigger, 20.0D);
        holdHealth(victim, 20.0D);
        victim.getFoodData().setFoodLevel(15);
        victim.setExperienceLevels(7);
        victim.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2400, 1));
        Armed armed = arm(helper, "kq-p4d-revive-owner");
        UUID ownerUuid = armed.owner().getUUID();
        // in place before the mark's sample, at the end of this tick
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        Vec3 landingPlace = armed.host().position().add(-4.0D, 0.0D, 0.0D);
        victim.teleportTo(landingPlace.x, landingPlace.y, landingPlace.z);
        Zombie killer = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 6, 2, 4);
        onTestFinished(helper, killer::discard);
        int[] rewinds = countRewinds(helper, armed.owner());
        Vec3 deathPlace = landingPlace.add(0.0D, 0.0D, 3.0D);
        helper.runAfterDelay(4, () -> {
            victim.teleportTo(deathPlace.x, deathPlace.y, deathPlace.z);
            victim.getFoodData().setFoodLevel(9);
            victim.invulnerableTime = 0;
            victim.hurt(helper.getLevel().damageSources().mobAttack(killer), 1000.0F);
            helper.assertTrue(victim.isDeadOrDying() && diamondsNear(helper, deathPlace) == 5,
                    "fixture: the victim was not killed with his diamonds dropped: dead " + victim.isDeadOrDying()
                            + ", diamonds " + diamondsNear(helper, deathPlace));
            BitesTheDustService.triggerForTests(armed.owner(), trigger);
        });
        helper.runAfterDelay(4 + DETONATION_DONE, () -> {
            ServerPlayer back = server.getPlayerList().getPlayer(victim.getUUID());
            ServerPlayer ownerNow = server.getPlayerList().getPlayer(ownerUuid);
            helper.assertTrue(rewinds[0] > 0 && ownerNow != null && BitesTheDustService.loops(ownerNow) == 1,
                    "fixture: the blast did not rewind the world once: rewind events " + rewinds[0]);
            helper.assertTrue(back != null && back.isAlive() && !back.isDeadOrDying(),
                    "The player killed inside the loop did not come back: "
                            + (back != null ? "health " + back.getHealth() : "offline"));
            net.minecraft.network.protocol.game.ClientboundRespawnPacket respawn = firstRespawnSent(back);
            helper.assertTrue(respawn != null && !respawn.shouldKeep(
                            net.minecraft.network.protocol.game.ClientboundRespawnPacket.KEEP_ENTITY_DATA),
                    "His client was not respawned as a dead player is (it keeps the dead body's data and its death "
                            + "screen): " + respawn);
            helper.assertTrue(back.position().distanceTo(landingPlace) < 0.5D && back.getHealth() == 20.0F
                            && back.getFoodData().getFoodLevel() == 15 && back.experienceLevel == 7
                            && back.getInventory().countItem(Items.DIAMOND) == 5
                            && back.hasEffect(MobEffects.MOVEMENT_SPEED)
                            && back.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                    "He did not come back as he was at the landing: at " + back.position() + ", health "
                            + back.getHealth() + ", food " + back.getFoodData().getFoodLevel() + ", levels "
                            + back.experienceLevel + ", diamonds " + back.getInventory().countItem(Items.DIAMOND)
                            + ", speed " + back.hasEffect(MobEffects.MOVEMENT_SPEED) + ", mode "
                            + back.gameMode.getGameModeForPlayer());
            helper.assertTrue(diamondsNear(helper, deathPlace) == 0,
                    "His death's drops are still on the ground: " + diamondsNear(helper, deathPlace));
            var fate = BitesTheDustService.fateForTests(server, ownerUuid);
            helper.assertTrue(fate != null && fate.ledger().nodes().stream().noneMatch(node ->
                            victim.getUUID().equals(node.subject()) && FateKinds.DEATH.equals(node.kind())),
                    "His death in the loop is fated: " + (fate != null ? fate.ledger().nodes() : null));
            helper.assertTrue(fate.ledger().nodes().stream().anyMatch(node -> trigger.getUUID().equals(node.subject())
                            && FateKinds.DEATH.equals(node.kind()) && BitesTheDustService.isBlastResult(node)),
                    "The blast's death of the trigger is not fated: " + fate.ledger().nodes());
            helper.runAfterDelay(20, () -> {
                ServerPlayer still = server.getPlayerList().getPlayer(victim.getUUID());
                helper.assertTrue(still != null && still.isAlive(), "He died again at his loop death's moment.");
                BitesTheDustService.end(server.getPlayerList().getPlayer(ownerUuid), BitesTheDustService.EndCause.RECALL);
                disconnect(still, "BTD revive test");
                disconnect(server.getPlayerList().getPlayer(trigger.getUUID()), "BTD revive test");
                disconnect(server.getPlayerList().getPlayer(ownerUuid), "BTD revive test");
                armed.host().discard();
                helper.succeed();
            });
        });
    }

    // R775 highway row 2: the revival respawns the dead as the game does, which uses a charge of a respawn anchor; the
    // rewind takes that death back, so the charge comes back with it
    @GameTest(template = "empty", batch = "btdReviveAnchor", timeoutTicks = 400)
    public static void aLoopDeathsRevivalLeavesHisRespawnAnchorCharged(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-anchor-trigger");
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-anchor-victim");
        holdHealth(trigger, 20.0D);
        holdHealth(victim, 20.0D);
        BlockPos anchor = netherAnchor(helper, victim);
        Armed armed = arm(helper, "kq-anchor-owner");
        UUID ownerUuid = armed.owner().getUUID();
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        Vec3 landingPlace = armed.host().position().add(-4.0D, 0.0D, 0.0D);
        victim.teleportTo(landingPlace.x, landingPlace.y, landingPlace.z);
        Zombie killer = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 6, 2, 4);
        onTestFinished(helper, killer::discard);
        int[] rewinds = countRewinds(helper, armed.owner());
        helper.runAfterDelay(4, () -> {
            victim.invulnerableTime = 0;
            victim.hurt(helper.getLevel().damageSources().mobAttack(killer), 1000.0F);
            helper.assertTrue(victim.isDeadOrDying(), "fixture: the victim was not killed");
            BitesTheDustService.triggerForTests(armed.owner(), trigger);
        });
        helper.runAfterDelay(4 + DETONATION_DONE, () -> {
            ServerPlayer back = server.getPlayerList().getPlayer(victim.getUUID());
            BlockState state = server.getLevel(Level.NETHER).getBlockState(anchor);
            try {
                helper.assertTrue(rewinds[0] > 0 && back != null && back.isAlive() && back.level() == helper.getLevel(),
                        "fixture: the loop did not bring the victim back: rewinds " + rewinds[0] + ", "
                                + (back != null ? back.level().dimension() + ", health " + back.getHealth() : "offline"));
                helper.assertTrue(state.is(Blocks.RESPAWN_ANCHOR) && state.getValue(RespawnAnchorBlock.CHARGE) == 2,
                        "The revival used a charge of his respawn anchor that the rewind did not give back: " + state);
            }
            finally {
                BitesTheDustService.end(server.getPlayerList().getPlayer(ownerUuid), BitesTheDustService.EndCause.RECALL);
                disconnect(server.getPlayerList().getPlayer(victim.getUUID()), "BTD anchor test");
                disconnect(server.getPlayerList().getPlayer(trigger.getUUID()), "BTD anchor test");
                disconnect(server.getPlayerList().getPlayer(ownerUuid), "BTD anchor test");
                armed.host().discard();
            }
            helper.succeed();
        });
    }

    // a charged respawn anchor in the Nether with room to stand up beside it, the player's respawn point
    private static BlockPos netherAnchor(GameTestHelper helper, ServerPlayer player) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(new BlockPos(origin.getX() / 8, 0, origin.getZ() / 8));
        BlockPos anchor = new BlockPos(chunk.getMiddleBlockX(), 100, chunk.getMiddleBlockZ());
        nether.setChunkForced(chunk.x, chunk.z, true);
        onTestFinished(helper, () -> nether.setChunkForced(chunk.x, chunk.z, false));
        for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-2, -1, -2), anchor.offset(2, 2, 2))) {
            nether.setBlockAndUpdate(pos, pos.getY() < anchor.getY()
                    ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        nether.setBlockAndUpdate(anchor, Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(RespawnAnchorBlock.CHARGE, 2));
        player.setRespawnPosition(Level.NETHER, anchor, 0.0F, false, false);
        helper.assertTrue(RespawnAnchorBlock.findStandUpPosition(EntityType.PLAYER, nether, anchor).isPresent(),
                "fixture: no room to stand up beside the anchor");
        return anchor;
    }

    static void aRefusedRewindLeavesTheLoopsDeadAndTheirDropsAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-refused-dead");
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-refused-hit");
        holdHealth(victim, 20.0D);
        holdHealth(trigger, 200.0D);
        victim.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        Armed armed = armForAwayTest(helper, "kq-refused-owner");
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        victim.teleportTo(armed.host().getX(), armed.host().getY(), armed.host().getZ() + 3.0D);
        Zombie killer = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 6, 2, 4);
        onTestFinished(helper, killer::discard);
        onTestFinished(helper, () -> disconnect(server.getPlayerList().getPlayer(victim.getUUID()), "BTD refused rewind"));
        int[] rewinds = countRewinds(helper, armed.owner());
        List<BitesTheDustService.EndCause> ends = watchEndCauses(helper, armed.owner());
        helper.runAfterDelay(4, () -> {
            BitesTheDustService.Run run = BitesTheDustService.run(armed.owner());
            helper.assertTrue(run != null && run.session.state() == HistorySession.State.OPEN,
                    "fixture: the mark was not sampled");
            victim.invulnerableTime = 0;
            victim.hurt(level.damageSources().mobAttack(killer), 1000.0F);
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, victim.getBoundingBox().inflate(4.0D),
                    item -> item.getItem().is(Items.DIAMOND) && item.getItem().getCount() == 5);
            helper.assertTrue(victim.isDeadOrDying() && run.diedInLoop.contains(victim.getUUID()) && drops.size() == 1,
                    "fixture: no real loop death with a single diamond stack");
            ItemEntity drop = drops.getFirst();
            onTestFinished(helper, drop::discard);
            drop.setPickUpDelay(Short.MAX_VALUE);
            drop.setNoGravity(true);
            drop.setDeltaMovement(Vec3.ZERO);
            helper.assertTrue(run.loopDrops.getOrDefault(victim.getUUID(), Set.of()).contains(drop.getUUID()),
                    "fixture: the run did not record the death drop");
            startCountdownWithHits(helper, armed, trigger);
            // The normal-priority tick queues a rewind. Invalidate only this mark before history's LOWEST safe point.
            boolean[] sawHold = {false};
            boolean[] refused = {false};
            listen(helper, EventPriority.LOW, ServerTickEvent.Post.class, tick -> {
                if (tick.getServer() != server || BitesTheDustService.run(armed.owner()) != run) {
                    return;
                }
                if (run.phase == BitesTheDustService.Phase.HOLD_DETONATION) {
                    sawHold[0] = true;
                } else if (sawHold[0] && run.phase == BitesTheDustService.Phase.LODGED
                        && run.session.state() == HistorySession.State.OPEN && run.loops == 0) {
                    refused[0] = server.getPlayerList().getPlayer(victim.getUUID()) == victim
                            && victim.isDeadOrDying() && !victim.hasDisconnected() && !drop.isRemoved();
                    run.session.close();
                }
            });
            helper.runAfterDelay(DETONATION_DONE, () -> {
                helper.assertTrue(refused[0] && rewinds[0] == 0
                                && ends.equals(List.of(BitesTheDustService.EndCause.REWIND_FAILED)),
                        "fixture: the queued rewind was not refused with the victim still dead: ends=" + ends
                                + ", rewind events=" + rewinds[0]);
                ServerPlayer current = server.getPlayerList().getPlayer(victim.getUUID());
                boolean intact = level.getEntity(drop.getUUID()) == drop && drop.getItem().getCount() == 5;
                helper.assertTrue(current == victim && current.isDeadOrDying() && intact && firstRespawnSent(current) == null
                                && current.getInventory().countItem(Items.DIAMOND) == 0,
                        "A refused rewind changed a real death: health="
                                + (current != null ? current.getHealth() : "offline") + ", original drop intact=" + intact);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "btdRolledBackRewindDeath", timeoutTicks = 180)
    public static void aFailedApplyUndoesTheLoopsRespawnAndLeavesTheOriginalDrop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-undo-dead");
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-undo-hit");
        holdHealth(victim, 20.0D);
        holdHealth(trigger, 200.0D);
        victim.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        Armed armed = armForAwayTest(helper, "kq-undo-owner");
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        victim.teleportTo(armed.host().getX(), armed.host().getY(), armed.host().getZ() + 3.0D);
        Zombie killer = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 6, 2, 4);
        onTestFinished(helper, killer::discard);
        onTestFinished(helper, () -> disconnect(server.getPlayerList().getPlayer(victim.getUUID()), "BTD rollback"));
        int[] rewinds = countRewinds(helper, armed.owner());
        List<BitesTheDustService.EndCause> ends = watchEndCauses(helper, armed.owner());
        // R775 highway row 15: with death messages off the restored death screen shows none, as the death did
        GameRules.BooleanValue deathMessages = level.getGameRules().getRule(GameRules.RULE_SHOWDEATHMESSAGES);
        boolean deathMessagesBefore = deathMessages.get();
        deathMessages.set(false, server);
        onTestFinished(helper, () -> deathMessages.set(deathMessagesBefore, server));
        helper.runAfterDelay(4, () -> {
            BitesTheDustService.Run run = BitesTheDustService.run(armed.owner());
            helper.assertTrue(run != null && run.session.state() == HistorySession.State.OPEN,
                    "fixture: the mark was not sampled");
            victim.getFoodData().setFoodLevel(9);
            victim.invulnerableTime = 0;
            victim.hurt(level.damageSources().mobAttack(killer), 1000.0F);
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, victim.getBoundingBox().inflate(4.0D),
                    item -> item.getItem().is(Items.DIAMOND) && item.getItem().getCount() == 5);
            helper.assertTrue(victim.isDeadOrDying() && run.diedInLoop.contains(victim.getUUID()) && drops.size() == 1,
                    "fixture: no real loop death with a single diamond stack");
            ItemEntity drop = drops.getFirst();
            onTestFinished(helper, drop::discard);
            drop.setPickUpDelay(Short.MAX_VALUE);
            drop.setNoGravity(true);
            drop.setDeltaMovement(Vec3.ZERO);
            // A post-death inventory change distinguishes the corpse from both the mark and an empty fresh player.
            victim.getInventory().add(new ItemStack(Items.EMERALD, 2));
            List<ServerPlayer> revived = new ArrayList<>();
            // The removed ServerPlayer shares the connection that vanilla uses to teleport on respawn.
            Vec3[] beforePosition = {victim.position()};
            listen(helper, EventPriority.LOW, ServerTickEvent.Post.class, tick -> {
                if (tick.getServer() == server && server.getPlayerList().getPlayer(victim.getUUID()) == victim) {
                    beforePosition[0] = victim.position();
                }
            });
            ResourceLocation fault = KillerQueenAddon.id("test_btd_undo_" + victim.getUUID());
            HistoryParticipants.register(new HistoryParticipant() {
                @Override
                public ResourceLocation id() {
                    return fault;
                }

                @Override
                public Runnable restore(MinecraftServer applying, HistorySession session, CompoundTag marked,
                        RewindRequest request) {
                    if (applying != server || session != run.session) {
                        return null;
                    }
                    ServerPlayer fresh = server.getPlayerList().getPlayer(victim.getUUID());
                    if (WorldHistory.isApplying(server) && fresh != null && fresh != victim && fresh.isAlive()
                            && fresh.connection.player == fresh && !drop.isRemoved()) {
                        revived.add(fresh);
                    }
                    throw new IllegalStateException("BTD fixture: fail after respawn, before history reloads players");
                }
            });
            onTestFinished(helper, () -> HistoryParticipants.unregister(fault));
            startCountdownWithHits(helper, armed, trigger);
            helper.runAfterDelay(DETONATION_DONE, () -> {
                helper.assertTrue(revived.size() == 1 && rewinds[0] == 0 && run.loops == 0
                                && ends.equals(List.of(BitesTheDustService.EndCause.REWIND_FAILED)),
                        "The participant did not interrupt a real revival: revived=" + revived.size()
                                + ", rewinds=" + rewinds[0] + ", ends=" + ends);
                ServerPlayer current = server.getPlayerList().getPlayer(victim.getUUID());
                helper.assertTrue(current != null && current.connection.player == current && !current.hasDisconnected()
                                && current.isDeadOrDying() && current.getHealth() == 0.0F && current.serverLevel() == level
                                && current.position().distanceTo(beforePosition[0]) < 0.5D
                                && current.getFoodData().getFoodLevel() == 9
                                && current.getInventory().countItem(Items.EMERALD) == 2
                                && current.getInventory().countItem(Items.DIAMOND) == 0
                                && level.getEntity(drop.getUUID()) == drop && drop.getItem().getCount() == 5
                                && diamondsNear(helper, drop.position()) == 5,
                        "Interrupted rewind did not restore the original death: " + (current == null ? "offline"
                                : "connected=" + !current.hasDisconnected() + ", bound=" + (current.connection.player == current)
                                + ", health=" + current.getHealth() + ", level=" + current.serverLevel().dimension()
                                + ", displacement=" + current.position().distanceTo(beforePosition[0])
                                + ", food=" + current.getFoodData().getFoodLevel()
                                + ", emeralds=" + current.getInventory().countItem(Items.EMERALD)
                                + ", diamonds=" + current.getInventory().countItem(Items.DIAMOND)
                                + ", original drop=" + (level.getEntity(drop.getUUID()) == drop)
                                + ", loose diamonds=" + diamondsNear(helper, drop.position())));
                EmbeddedChannel channel = (EmbeddedChannel) current.connection.getConnection().channel();
                channel.flush();
                boolean respawned = false;
                boolean deathShown = false;
                Component deathMessage = null;
                Object packet;
                while ((packet = channel.readOutbound()) != null) {
                    if (packet instanceof ClientboundRespawnPacket respawn) {
                        respawned = !respawn.shouldKeep(ClientboundRespawnPacket.KEEP_ENTITY_DATA);
                        deathShown = false;
                    } else if (respawned && packet instanceof ClientboundPlayerCombatKillPacket kill
                            && kill.playerId() == current.getId()) {
                        deathShown = true;
                        deathMessage = kill.message();
                    }
                }
                helper.assertTrue(deathShown, "The client was left alive after the failed rewind");
                helper.assertTrue(CommonComponents.EMPTY.equals(deathMessage),
                        "With death messages off the restored death screen showed: " + deathMessage);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "btdStandProofLoopDrops", timeoutTicks = 400)
    public static void standProofDeathDropSurvivesTheBtdLoopsCleanup(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-proof-trigger");
        ServerPlayer holder = makeCompatibleMockPlayer(helper, "kq-proof-holder");
        holdHealth(trigger, 20.0D);
        holdHealth(holder, 20.0D);
        Item fixture = KillerQueenStandProofGameTests.proofTestItem(helper);
        ItemStack ordinaryStack = new ItemStack(Items.DIAMOND, 5);
        holder.getInventory().add(ordinaryStack.copy());
        Armed armed = arm(helper, "kq-proof-owner");
        UUID ownerId = armed.owner().getUUID();
        UUID holderId = holder.getUUID();
        UUID hostId = armed.host().getUUID();
        onTestFinished(helper, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
            if (owner != null) {
                BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
            }
            Entity host = level.getEntity(hostId);
            if (host != null) {
                host.discard();
            }
            disconnect(server.getPlayerList().getPlayer(holderId), "BTD stand_proof test");
        });
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        Vec3 landingPlace = armed.host().position().add(-4.0D, 0.0D, 0.0D);
        holder.teleportTo(landingPlace.x, landingPlace.y, landingPlace.z);
        Vec3 deathPlace = landingPlace.add(0.0D, 0.0D, 3.0D);
        AABB dropArea = new AABB(deathPlace, landingPlace).inflate(4.0D);
        Zombie killer = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 6, 2, 4);
        onTestFinished(helper, killer::discard);

        helper.runAfterDelay(4, () -> {
            onTestFinished(helper, KillerQueenStandProofGameTests.bindStandProof(fixture));
            // The pinned core has no stand_proof snapshot policy. The protected stack enters after its mark.
            ItemStack protectedStack = KillerQueenStandProofGameTests.proofStack(helper, fixture, 3);
            helper.assertTrue(!ordinaryStack.is(KillerQueenStandProofGameTests.STAND_PROOF),
                    "fixture: the ordinary death drop is tagged");
            holder.getInventory().add(protectedStack.copy());
            holder.teleportTo(deathPlace.x, deathPlace.y, deathPlace.z);
            holder.invulnerableTime = 0;
            holder.hurt(level.damageSources().mobAttack(killer), 1000.0F);
            List<ItemEntity> proofDrops = level.getEntitiesOfClass(ItemEntity.class, dropArea,
                    drop -> ItemStack.matches(protectedStack, drop.getItem()));
            List<ItemEntity> ordinaryDrops = level.getEntitiesOfClass(ItemEntity.class, dropArea,
                    drop -> ItemStack.matches(ordinaryStack, drop.getItem()));
            for (ItemEntity drop : List.of(proofDrops, ordinaryDrops).stream().flatMap(List::stream).toList()) {
                onTestFinished(helper, drop::discard);
                drop.setPickUpDelay(Short.MAX_VALUE);
                drop.setNoGravity(true);
                drop.setDeltaMovement(Vec3.ZERO);
            }
            helper.assertTrue(holder.isDeadOrDying() && proofDrops.size() == 1 && ordinaryDrops.size() == 1,
                    "fixture: the dying holder did not drop one protected and one ordinary stack");
            ItemEntity original = proofDrops.getFirst();
            ItemEntity ordinary = ordinaryDrops.getFirst();

            // Keep both real death drops through the core transaction to exercise BTD's own UUID cleanup.
            RewindProbe probe = watchRewindImmunity(helper, armed.owner(),
                    Set.of(original.getUUID(), ordinary.getUUID()), null, null);
            probe.changedAt = level.getGameTime();
            boolean[] originalsAtLanding = {false};
            listen(helper, RewindAppliedEvent.class, event -> {
                if (event.getLevel() == level && event.getRewinder() != null
                        && ownerId.equals(event.getRewinder().getUUID())) {
                    originalsAtLanding[0] = level.getEntity(original.getUUID()) == original
                            && level.getEntity(ordinary.getUUID()) == ordinary;
                }
            });
            BitesTheDustService.triggerForTests(armed.owner(), trigger);
            helper.runAfterDelay(DETONATION_DONE + 20, () -> {
                ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
                ServerPlayer back = server.getPlayerList().getPlayer(holderId);
                helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1
                                && probe.landing != null && originalsAtLanding[0]
                                && probe.landing.isExcluded(original) && probe.landing.isExcluded(ordinary)
                                && probe.atLanding(probe.livePoints),
                        "fixture: core rewind did not carry both original drops to BTD cleanup");
                helper.assertTrue(back != null && back.isAlive()
                                && back.getInventory().countItem(Items.DIAMOND) == ordinaryStack.getCount()
                                && ordinary.isRemoved(),
                        "Bites the Dust did not remove the ordinary death drop and restore its holder.");
                List<ItemEntity> liveProof = level.getEntitiesOfClass(ItemEntity.class, dropArea,
                        drop -> drop.getItem().is(fixture));
                helper.assertTrue(liveProof.equals(List.of(original)) && !original.isRemoved()
                                && ItemStack.matches(original.getItem(), protectedStack)
                                && back.getInventory().countItem(fixture) == 0,
                        "Bites the Dust erased or duplicated a live stand_proof death drop.");
                helper.succeed();
            });
        });
    }

    // the lodged host killed (coordinator): a lodged host's real death ends Bites the Dust in the same tick (HOST_LOST);
    // the user's client is told his slot is no longer the recall, and Killer Queen is back with him. A real lodge, with
    // its free rewind.
    @GameTest(template = "empty", batch = "btdP4dHostDeath", timeoutTicks = 200)
    public static void aLodgedHostsRealDeathEndsItAtOnceAndTheSlotReverts(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-p4d-host-death-owner");
        StandPower power = StandPower.get(owner);
        Vec3 markPlace = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        owner.teleportTo(markPlace.x, markPlace.y, markPlace.z);
        helper.assertTrue(BitesTheDustService.markTime(owner), "fixture: the mark was refused.");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        onTestFinished(helper, host::discard);
        List<BitesTheDustService.EndCause> ends = watchEndCauses(helper, owner);
        helper.runAfterDelay(2, () -> {
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power)
                            && power.getSummonedStandEntity() != null,
                    "fixture: Killer Queen could not be summoned.");
            power.getSummonedStandEntity().summonLockTicks = 0;
            helper.assertTrue(BitesTheDustService.startLodge(owner, host), "fixture: the lodge did not start.");
            helper.runAfterDelay(LODGE_DONE + BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS, () -> {
                ServerPlayer back = owner.getServer().getPlayerList().getPlayer(owner.getUUID());
                LivingEntity lodged = BitesTheDustService.findLiving(owner.getServer(), host.getUUID());
                helper.assertTrue(back != null && BitesTheDustService.phase(back) == BitesTheDustService.Phase.LODGED
                                && lodged != null && KillerQueenAddon.state(back).hasBitesTheDustVictim(),
                        "fixture: the lodge did not land.");
                payloads(back);
                lodged.invulnerableTime = 0;
                lodged.hurt(lodged.damageSources().genericKill(), Float.MAX_VALUE);
                helper.assertTrue(lodged.isDeadOrDying(), "fixture: the host did not die.");
                helper.assertTrue(ends.equals(List.of(BitesTheDustService.EndCause.HOST_LOST))
                                && BitesTheDustService.phase(back) == null
                                && !KillerQueenAddon.state(back).hasBitesTheDustVictim()
                                && StandPower.get(back).getSummonedStandEntity() != null,
                        "The host's death did not end it at once with Killer Queen back: ends " + ends + ", phase "
                                + BitesTheDustService.phase(back) + ", victim "
                                + KillerQueenAddon.state(back).hasBitesTheDustVictim());
                helper.assertTrue(payloads(back).stream().anyMatch(payload ->
                                payload instanceof rotp.addons.killerqueen.network.KillerQueenStateSyncPayload sync
                                        && back.getUUID().equals(sync.ownerUuid())
                                        && sync.bitesTheDustVictimUuid() == null),
                        "The user's client was not told the host is gone, so his slot would stay on the recall.");
                disconnect(back, "BTD host death test");
                helper.succeed();
            });
        });
    }

    // row 39 (EVIDENCE-CHECKLIST row 39): for one second after the landing every creature still stands still, those the
    // rewind put back as new ones (a pause is never saved) as the others; then they all think again
    @GameTest(template = "empty", batch = "btdP4dLandingHold", timeoutTicks = 300)
    public static void everyCreatureStandsStillForOneSecondAfterTheLanding(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kq-p4d-still-trigger");
        holdHealth(trigger, 200.0D);
        Armed armed = arm(helper, "kq-p4d-still-owner");
        trigger.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        net.minecraft.world.entity.animal.Pig moved = helper.spawnWithNoFreeWill(EntityType.PIG, 5, 2, 3);
        net.minecraft.world.entity.animal.Pig kept = helper.spawnWithNoFreeWill(EntityType.PIG, 5, 2, 5);
        UUID movedUuid = moved.getUUID();
        UUID keptUuid = kept.getUUID();
        onTestFinished(helper, () -> List.of(movedUuid, keptUuid).forEach(uuid -> {
            if (helper.getLevel().getEntity(uuid) != null) {
                helper.getLevel().getEntity(uuid).discard();
            }
        }));
        UUID ownerUuid = armed.owner().getUUID();
        int[] landedAt = {-1};
        listen(helper, RewindAppliedEvent.class, event -> {
            if (event.getRewinder() != null && event.getRewinder().getUUID().equals(ownerUuid)) {
                landedAt[0] = server.getTickCount();
            }
        });
        helper.runAfterDelay(2, () -> {
            // after the mark's sample: the rewind puts this one back as a new creature
            moved.teleportTo(moved.getX() + 3.0D, moved.getY(), moved.getZ());
            BitesTheDustService.triggerForTests(armed.owner(), trigger);
        });
        whileHeld(helper, 250, () -> landedAt[0] >= 0, () -> "fixture: the blast never landed.", () ->
                helper.runAfterDelay(1, () -> {
                    int since = server.getTickCount() - landedAt[0];
                    for (UUID uuid : List.of(movedUuid, keptUuid)) {
                        helper.assertTrue(helper.getLevel().getEntity(uuid) instanceof net.minecraft.world.entity.Mob mob
                                        && MobAiPause.remainingTicks(mob)
                                                >= BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS - since - 2,
                                "A creature thinks " + since + " ticks after the landing: "
                                        + (uuid.equals(movedUuid) ? "the one the rewind put back" : "the one left")
                                        + ", pause left " + (helper.getLevel().getEntity(uuid) instanceof
                                                net.minecraft.world.entity.Mob mob ? MobAiPause.remainingTicks(mob) : -1));
                    }
                    helper.runAfterDelay(BitesTheDustService.AFTER_LANDING_PROTECTION_TICKS + 3, () -> {
                        for (UUID uuid : List.of(movedUuid, keptUuid)) {
                            helper.assertTrue(helper.getLevel().getEntity(uuid) instanceof net.minecraft.world.entity.Mob mob
                                            && MobAiPause.remainingTicks(mob) == 0,
                                    "A creature still stands still more than a second after the landing: " + uuid);
                        }
                        BitesTheDustService.end(server.getPlayerList().getPlayer(ownerUuid),
                                BitesTheDustService.EndCause.RECALL);
                        disconnect(server.getPlayerList().getPlayer(trigger.getUUID()), "BTD landing hold test");
                        armed.end();
                        helper.succeed();
                    });
                }));
    }

    // KQ-BUBBLE-03: the game sends a server config to a client only when he logs in; the bubble's settings that clients
    // read reach every client when the server's config reloads (a live edit of the file)
    @GameTest(template = "empty", batch = "btdP4dBubbleSync", timeoutTicks = 20)
    public static void theBubblesSettingsReachEveryClientWhenTheServerConfigReloads(GameTestHelper helper) {
        ServerPlayer viewer = makeCompatibleMockPlayer(helper, "kq-p4d-bubble-viewer");
        var visible = KillerQueenConfig.BUBBLE_VISIBLE_TO_OTHERS;
        boolean previous = visible.get();
        onTestFinished(helper, () -> visible.set(previous));
        payloads(viewer);
        visible.set(!previous);
        net.neoforged.fml.config.ModConfig config = net.neoforged.fml.config.ModConfigs
                .getModConfigs(KillerQueenAddon.MOD_ID).stream()
                .filter(candidate -> candidate.getSpec() == KillerQueenConfig.SPEC)
                .findFirst().orElse(null);
        helper.assertTrue(config != null, "fixture: Killer Queen's server config is not registered.");
        net.neoforged.fml.ModList.get().getModContainerById(KillerQueenAddon.MOD_ID).orElseThrow()
                .acceptEvent(new net.neoforged.fml.event.config.ModConfigEvent.Reloading(config));
        helper.runAfterDelay(2, () -> {
            String expected = "visibleToOthers=" + !previous;
            List<String> sent = payloads(viewer).stream()
                    .filter(payload -> payload.type().id().equals(KillerQueenAddon.id("bubble_settings")))
                    .map(Object::toString).toList();
            helper.assertTrue(sent.stream().anyMatch(text -> text.contains(expected)),
                    "The reloaded bubble settings did not reach the client (" + expected + "): " + sent);
            disconnect(viewer, "BTD bubble settings test");
            helper.succeed();
        });
    }

    // ---------------------------------------------------------------- the held death, before the death

    // HELD-DEATH-RUNS-DEATH-EFFECTS (coordinator): the blast's killing hit is held before it is a death, so none of the
    // core's death effects run for it: no soul rises, no "Separated Soul" is granted or told in chat, no camera goes to a
    // soul, no Stand disc falls with the disc drop on, and no death event fires at all (the Stand-user effects with it)
    @GameTest(template = "empty", batch = "btdHeldPre", timeoutTicks = 300)
    public static void aHeldBlastDeathRunsNoneOfTheCoresDeathEffects(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        dropStandDiscsAtDeath(helper);
        Armed armed = arm(helper, "kq-held-pre-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-held-pre-victim");
        holdHealth(victim, 20.0D);
        StandPower power = setKillerQueen(helper, victim, "blast victim");
        power.skipProgression();
        power.setResolveLevel(1);
        helper.assertTrue(power.canSpawnSoulOnDeath(),
                "fixture: the victim's death would raise no soul (Resolve " + power.getResolveLevel() + ")");
        victim.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        net.minecraft.advancements.AdvancementHolder soul = server.getAdvancements()
                .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("jojo_ripples", "jojo/soul"));
        helper.assertTrue(soul != null && !victim.getAdvancements().getOrStartProgress(soul).isDone(),
                "fixture: no Separated Soul advancement, or the victim has it already");
        List<Boolean> deaths = deathEventsOf(helper, victim.getUUID());
        helper.runAfterDelay(2, () -> {
            clientSaw(victim);
            BitesTheDustService.triggerForTests(armed.owner(), victim);
        });
        helper.runAfterDelay(2 + BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
            List<String> effects = coreDeathEffects(helper, victim, soul);
            helper.assertTrue(BitesTheDustService.isHeldDead(victim) && victim.isAlive() && victim.getHealth() == 1.0F,
                    "fixture: the blast did not hold its trigger's death: held " + BitesTheDustService.isHeldDead(victim)
                            + ", health " + victim.getHealth());
            helper.assertTrue(deaths.isEmpty() && effects.isEmpty(),
                    "The held blast death ran the core's death effects: death events (cancelled) " + deaths + ", "
                            + effects);
            endAfterTheLanding(helper, server, armed, ownerUuid, victim.getUUID());
        });
    }

    // the same for a creature the blast kills, one with a Stand (coordinator): it is held as a player is, so neither a
    // soul nor its Stand disc comes out of it, and the rewind brings it back as it was
    @GameTest(template = "empty", batch = "btdHeldPreCreature", timeoutTicks = 300)
    public static void aStandBearingCreatureTheBlastKillsIsHeldWithNoneOfTheCoresDeathEffects(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        dropStandDiscsAtDeath(helper);
        // in place before the mark's sample
        holdLocalChunks(helper);
        net.minecraft.world.entity.monster.Vindicator creature =
                helper.spawnWithNoFreeWill(EntityType.VINDICATOR, 4, 2, 4);
        UUID creatureUuid = creature.getUUID();
        onTestFinished(helper, () -> {
            if (helper.getLevel().getEntity(creatureUuid) != null) {
                helper.getLevel().getEntity(creatureUuid).discard();
            }
        });
        StandPower power = PowerClass.STAND.attachGet(creature);
        power.setStand(KillerQueenAddon.KILLER_QUEEN.get());
        power.skipProgression();
        power.setResolveLevel(1);
        helper.assertTrue(power.hasPower() && power.canSpawnSoulOnDeath(),
                "fixture: the creature's death would drop no disc or raise no soul");
        float health = creature.getHealth();
        Armed armed = arm(helper, "kq-held-creature-owner");
        UUID ownerUuid = armed.owner().getUUID();
        List<Boolean> deaths = deathEventsOf(helper, creatureUuid);
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), creature));
        helper.runAfterDelay(2 + BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
            List<String> effects = coreDeathEffects(helper, creature, null);
            helper.assertTrue(BitesTheDustService.isHeldDead(creature) && creature.isAlive()
                            && creature.getHealth() == 1.0F && deaths.isEmpty() && effects.isEmpty(),
                    "The blast's death of a creature with a Stand was not held before the death: held "
                            + BitesTheDustService.isHeldDead(creature) + ", alive " + creature.isAlive() + ", health "
                            + creature.getHealth() + ", death events (cancelled) " + deaths + ", " + effects);
            endAfterTheLanding(helper, server, armed, ownerUuid, () -> {
                LivingEntity back = helper.getLevel().getEntity(creatureUuid) instanceof LivingEntity living
                        ? living : null;
                helper.assertTrue(back != null && back.isAlive() && back.getHealth() == health && !back.isInvisible()
                                && !back.isInvulnerable() && !BitesTheDustService.isHeldDead(back),
                        "The rewind did not bring the held creature back as it was: "
                                + (back == null ? "gone" : "health " + back.getHealth() + " of " + health
                                        + ", invisible " + back.isInvisible() + ", invulnerable " + back.isInvulnerable()
                                        + ", held " + BitesTheDustService.isHeldDead(back)));
            });
        });
    }

    // a totem in hand answers the blast's killing hit as it answers any other (coordinator): it is used up and he lives
    // on, not held; the blast still rewinds the world
    @GameTest(template = "empty", batch = "btdHeldPreTotem", timeoutTicks = 300)
    public static void aTotemInHandAnswersTheBlastsKillingHitAsItAnswersAnyOther(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-held-totem-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-held-totem-victim");
        holdHealth(victim, 20.0D);
        victim.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        victim.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        List<Boolean> deaths = deathEventsOf(helper, victim.getUUID());
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), victim));
        helper.runAfterDelay(2 + BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
            helper.assertTrue(!victim.getMainHandItem().is(Items.TOTEM_OF_UNDYING) && victim.isAlive()
                            && victim.hasEffect(MobEffects.REGENERATION) && !BitesTheDustService.isHeldDead(victim)
                            && !victim.isInvisible() && deaths.isEmpty(),
                    "The totem in his hand did not answer the blast's killing hit: totem still in hand "
                            + victim.getMainHandItem().is(Items.TOTEM_OF_UNDYING) + ", health " + victim.getHealth()
                            + ", held " + BitesTheDustService.isHeldDead(victim) + ", invisible " + victim.isInvisible()
                            + ", death events (cancelled) " + deaths);
            endAfterTheLanding(helper, server, armed, ownerUuid, victim.getUUID());
        });
    }

    // the death event's hold stays behind it (coordinator): a hit that turns killing only after this module had its look
    // at it (here a listener after it raises the blast's piercing part) is still held, at the death event, and the
    // server's log says the late hold was used
    @GameTest(template = "empty", batch = "btdHeldPreFallback", timeoutTicks = 300)
    public static void aBlastDeathThatReachesTheDeathEventIsHeldThereAndLogged(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-held-late-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-held-late-victim");
        // the blast's two parts (200 and 80) leave him 120 of 400
        holdHealth(victim, 400.0D);
        victim.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        List<Boolean> deaths = deathEventsOf(helper, victim.getUUID());
        List<String> logged = watchLog(helper, "reached the death event");
        listen(helper, EventPriority.LOWEST, net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre.class,
                event -> {
                    if (event.getEntity() == victim && event.getSource().is(BitesTheDustBlast.PIERCING_DAMAGE)) {
                        event.setNewDamage(1000.0F);
                    }
                });
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), victim));
        helper.runAfterDelay(2 + BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
            helper.assertTrue(deaths.equals(List.of(true)) && BitesTheDustService.isHeldDead(victim) && victim.isAlive()
                            && victim.getHealth() == 1.0F,
                    "The blast's death that reached the death event was not held there: death events (cancelled) "
                            + deaths + ", held " + BitesTheDustService.isHeldDead(victim) + ", health "
                            + victim.getHealth());
            helper.assertTrue(logged.size() == 1 && logged.getFirst().contains(victim.getGameProfile().getName()),
                    "The server's log did not say the death event's hold was used: " + logged);
            endAfterTheLanding(helper, server, armed, ownerUuid, victim.getUUID());
        });
    }

    // The run ends while the blast's death is held, no rewind comes and the death is due. A Stand brings it about, so it
    // costs whoever has the whole Saint's Corpse one part (R775).
    @GameTest(template = "empty", batch = "btdHeldWholeCorpse", timeoutTicks = 300)
    public static void aHeldDeathThatFallsDueCostsWhoeverHasTheWholeCorpseOnePart(GameTestHelper helper) {
        if (net.neoforged.fml.ModList.get().isLoaded("rotp_d4c")) {
            // the corpse is D4C's own there, and there can be only one to answer for it
            helper.succeed();
            return;
        }
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-held-corpse-owner");
        ServerPlayer holder = makeCompatibleMockPlayer(helper, "kq-held-corpse");
        holdHealth(holder, 20.0D);
        setKillerQueen(helper, holder, "holder of the corpse");
        holder.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        answerForTheCorpse();
        WITH_THE_WHOLE_CORPSE.add(holder.getUUID());
        onTestFinished(helper, WITH_THE_WHOLE_CORPSE::clear);
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), holder));
        helper.runAfterDelay(2 + BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
            helper.assertTrue(BitesTheDustService.isHeldDead(holder) && WITH_THE_WHOLE_CORPSE.contains(holder.getUUID()),
                    "fixture: the blast did not hold the holder's death, or it cost a part already: health "
                            + holder.getHealth());
            BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
            helper.assertTrue(holder.isAlive() && !BitesTheDustService.isHeldDead(holder) && !holder.isInvisible()
                            && !holder.isInvulnerable(),
                    "The death that fell due took whoever has the whole corpse: health " + holder.getHealth() + ", held "
                            + BitesTheDustService.isHeldDead(holder) + ", invisible " + holder.isInvisible());
            helper.assertTrue(!WITH_THE_WHOLE_CORPSE.contains(holder.getUUID()), "The death that fell due cost no part");
            armed.host().discard();
            disconnect(holder, "BTD whole corpse test");
            disconnect(armed.owner(), "BTD whole corpse test");
            helper.succeedWhen(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                    "The detonation's hold is still on."));
        });
    }

    private static final Set<UUID> WITH_THE_WHOLE_CORPSE = new HashSet<>();
    private static boolean answersForTheCorpse;

    private static void answerForTheCorpse() {
        if (answersForTheCorpse) {
            return;
        }
        answersForTheCorpse = true;
        SaintCorpseHolders.register(KillerQueenAddon.id("gametest_corpse"), new SaintCorpseHolders.Corpse() {
            @Override
            public boolean isWholeWith(LivingEntity body) {
                return WITH_THE_WHOLE_CORPSE.contains(body.getUUID());
            }

            @Override
            public boolean dropOnePart(LivingEntity body) {
                return WITH_THE_WHOLE_CORPSE.remove(body.getUUID());
            }
        });
    }

    // ---------------------------------------------------------------- Epitaph revision 3 (EP3-02, EP3-03)

    // EP3-02: the blast is one attack of two parts; a fate's dodge of the user's attack evades all of it, so the target's
    // health stays full through the explosion part and the piercing part
    @GameTest(template = "empty", batch = "btdEp3Dodge", timeoutTicks = 60)
    public static void aDodgeOfTheUsersAttackEvadesBothPartsOfTheBlast(GameTestHelper helper) {
        allowPvp(helper);
        ServerPlayer owner = freshKillerQueen(helper, "kq-ep3-dodge-owner");
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-ep3-dodge-victim");
        // the explosion part (100) and the piercing part (80) would leave him 20 of 200
        holdHealth(victim, 200.0D);
        victim.teleportTo(owner.getX() + 3.0D, owner.getY(), owner.getZ());
        rotp.core.api.fate.LedgerSession fate = applyFate(helper, rotp.core.api.fate.SettledNode.evaded(
                victim.getUUID(), 5, owner.getUUID(), 20, 0, epitaphCause()));
        helper.runAfterDelay(10, () -> {
            boolean struck = BitesTheDustBlast.strike(victim, owner);
            helper.assertTrue(struck && victim.isAlive() && victim.getHealth() == 200.0F,
                    "The dodge did not evade the whole blast: struck " + struck + ", health " + victim.getHealth()
                            + " of 200, " + fate.summary());
            disconnect(victim, "BTD fate dodge test");
            disconnect(owner, "BTD fate dodge test");
            helper.succeed();
        });
    }

    // EP3-02/03: fate resolves the blow first and the hold sees its result. A death the user's attack carries comes with
    // the blast, and no totem answers a fated death: the hold takes it before the death (the totem stays in his hand)
    // and tells fate that the carried death happened, as this held one
    @GameTest(template = "empty", batch = "btdEp3FatedDeath", timeoutTicks = 300)
    public static void aFatedDeathTheUsersBlastCarriesIsHeldAndNoTotemAnswersIt(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        allowPvp(helper);
        Armed armed = arm(helper, "kq-ep3-fated-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer victim = makeCompatibleMockPlayer(helper, "kq-ep3-fated-victim");
        holdHealth(victim, 20.0D);
        victim.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        victim.teleportTo(armed.host().getX() + 3.0D, armed.host().getY(), armed.host().getZ());
        List<Boolean> deaths = deathEventsOf(helper, victim.getUUID());
        // carried by the user's attacks from 10 ticks before the burst to 20 after it
        rotp.core.api.fate.LedgerSession fate = applyFate(helper, rotp.core.api.fate.SettledNode.death(
                victim.getUUID(), BitesTheDustService.TRIGGER_DELAY_TICKS - 8, epitaphCause(), false)
                .carriedBy(ownerUuid, 30));
        helper.runAfterDelay(2, () -> BitesTheDustService.triggerForTests(armed.owner(), victim));
        helper.runAfterDelay(2 + BitesTheDustService.TRIGGER_DELAY_TICKS + 2, () -> {
            helper.assertTrue(BitesTheDustService.isHeldDead(victim) && victim.isAlive() && victim.getHealth() == 1.0F
                            && victim.getMainHandItem().is(Items.TOTEM_OF_UNDYING) && deaths.isEmpty(),
                    "The hold did not take the fated death before the death, or a totem answered it: held "
                            + BitesTheDustService.isHeldDead(victim) + ", health " + victim.getHealth() + ", totem in hand "
                            + victim.getMainHandItem().is(Items.TOTEM_OF_UNDYING) + ", death events (cancelled) " + deaths);
            helper.assertTrue(fate.summary().applied() == 1 && !fate.running(),
                    "Fate was not told the carried death happened as the held one: " + fate.summary() + ", running "
                            + fate.running());
            endAfterTheLanding(helper, server, armed, ownerUuid, victim.getUUID());
        });
    }

    // ---------------------------------------------------------------- pass 4e (P4D-3, P4D-2, B8 g7-8/9)

    // P4D-3: a trigger who set it off by his blows and escaped the blast by an erase the blast began is no longer the
    // threat of the guard that came out for those blows: when his erase ends Killer Queen does not strike him (it struck
    // him then, nearly dead after the last chance, and the user was credited with his death)
    @GameTest(template = "empty", batch = "btdP4eEscapedBegun", timeoutTicks = 320)
    public static void theGuardLetsBeATriggerWhoEscapedTheBlastByAnEraseItBegan(GameTestHelper helper) {
        escapedTriggerScene(helper, "kq-p4e-begun", false);
    }

    // P4D-3, the other way out: an erase running when the blast comes (begun by the key, or by a reflex before it)
    @GameTest(template = "empty", batch = "btdP4eEscapedRunning", timeoutTicks = 320)
    public static void theGuardLetsBeATriggerWhoWasErasingWhenTheBlastCame(GameTestHelper helper) {
        escapedTriggerScene(helper, "kq-p4e-running", true);
    }

    // King Crimson's passive stands in as in anEraseBegunByTheBlastKeepsItsTriggerOutOfTheBlastAndItsRewind: an erase of
    // 4 s (the last chance) begun by a killing hit, or at once after the set-off, during which nothing but what pierces
    // invulnerability reaches him and the core hears his erase in each tick
    private static void escapedTriggerScene(GameTestHelper helper, String name, boolean erasingBeforeTheBurst) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, name + "-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, name + "-eraser");
        holdHealth(eraser, 20.0D);
        eraser.setHealth(6.0F);
        // beyond the stay's reach of the host (2 blocks) and looking away from it, within the reach (2.5) of the guard that
        // comes out one block from the host toward him; on stone, past the template's floor
        Vec3 place = armed.host().position().add(2.5D, 0.0D, 0.0D);
        for (int x = 5; x <= 6; x++) {
            helper.setBlock(new BlockPos(x, 1, 1), net.minecraft.world.level.block.Blocks.STONE);
        }
        eraser.teleportTo(place.x, place.y, place.z);
        eraser.lookAt(EntityAnchorArgument.Anchor.EYES, eraser.getEyePosition().add(4.0D, 0.0D, 0.0D));
        List<String> escapedLine = watchLog(helper,
                eraser.getGameProfile().getName() + " escaped the blast by an erase it began");
        int[] rewinds = countRewinds(helper, armed.owner());
        boolean[] erasing = {false};
        boolean[] spent = {false};
        double[] guardReach = {-1.0D};
        java.util.function.Predicate<DamageSource> pierces = source ->
                source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)
                        || rotp.core.api.damage.DefencePiercing.piercesInvulnerability(source);
        Runnable afterTheErase = () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            helper.assertTrue(guardReach[0] >= 0.0D && guardReach[0] <= BitesTheDustGuard.REACH,
                    "fixture: the guard was not within its reach of him when his erase began: " + guardReach[0]);
            helper.assertTrue(erasingBeforeTheBurst ? escapedLine.isEmpty() : escapedLine.size() == 1,
                    "fixture: the escape did not come the way this test takes: " + escapedLine);
            helper.assertTrue(owner != null && rewinds[0] == 0 && BitesTheDustService.phase(owner) == BitesTheDustService.Phase.LODGED,
                    "fixture: the blast was not escaped: rewinds " + rewinds[0] + ", phase "
                            + (owner != null ? BitesTheDustService.phase(owner) : null));
            helper.assertTrue(eraser.isAlive() && eraser.getHealth() == 6.0F && !BitesTheDustService.isHeldDead(eraser),
                    "Killer Queen struck the trigger who had escaped its blast when his erase ended: alive "
                            + eraser.isAlive() + ", health " + eraser.getHealth() + " of 6");
            disconnect(eraser, "BTD escaped trigger test");
            armed.end();
            helper.succeed();
        };
        Runnable erase = () -> {
            KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
            guardReach[0] = guard != null ? guard.distanceTo(eraser) : 99.0D;
            spent[0] = true;
            erasing[0] = true;
            helper.runAfterDelay(80, () -> {
                erasing[0] = false;
                helper.runAfterDelay(40, afterTheErase);
            });
        };
        listen(helper, EventPriority.LOWEST, LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() == eraser && !spent[0] && !pierces.test(event.getSource())
                    && event.getAmount() >= eraser.getHealth() + eraser.getAbsorptionAmount()) {
                event.setCanceled(true);
                erase.run();
            }
        });
        listen(helper, EventPriority.LOWEST, net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent.class,
                event -> {
                    if (erasing[0] && event.getEntity() == eraser && !pierces.test(event.getSource())) {
                        event.setInvulnerable(true);
                    }
                });
        helper.onEachTick(() -> {
            if (erasing[0] && !eraser.hasDisconnected()) {
                TimeEraseRunningEvent.post(eraser, 1);
            }
        });
        helper.runAfterDelay(2, () -> {
            eraser.attack(armed.host());
            KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
            helper.assertTrue(guard != null, "fixture: the guard did not come out for the first blow.");
            eraser.attack(guard);
            eraser.attack(guard);
            helper.assertTrue(eraser.getUUID().equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                    "fixture: three blows did not set it off: trigger "
                            + BitesTheDustService.pendingTriggerForTests(server, ownerUuid));
            if (erasingBeforeTheBurst) {
                erase.run();
            }
        });
    }

    // P4D-2: the count's log line names the blow by its damage type, and a Stand's punch by the Stand that carried it. The
    // core's punch has the Stand for its own entity (EntityActionInstance.makePunchDamageSource), and the message id of a
    // Stand's attack is "player", as a hand's is: the line used to read "(player)" for both
    @GameTest(template = "empty", batch = "btdP4eLabel", timeoutTicks = 60)
    public static void theCountsLineTellsAStandsPunchFromAHandsBlow(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "kq-p4e-label-owner");
        LivingEntity host = armed.host();
        ServerPlayer attacker = makeCompatibleMockPlayer(helper, "kq-p4e-label-attacker");
        holdHealth(attacker, 200.0D);
        attacker.teleportTo(host.getX() + 2.0D, host.getY(), host.getZ());
        List<String> counted = watchLog(helper, "of 3 by " + attacker.getGameProfile().getName());
        attacker.attack(host);
        StandPower power = setKillerQueen(helper, attacker, "label Stand's user");
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(attacker, power)
                        && power.getSummonedStandEntity() != null,
                "fixture: the attacker's Stand could not be summoned.");
        StandEntity stand = power.getSummonedStandEntity();
        var standAttack = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getHolderOrThrow(rotp.core.init.ModDamageTypes.STAND_ATTACK);
        stand.hurtWithStandAttack(host, new DamageSource(standAttack, stand), 4.0F);
        String standType = EntityType.getKey(stand.getType()).toString();
        helper.assertTrue(counted.size() == 2 && counted.get(0).endsWith("(minecraft:player_attack)")
                        && counted.get(1).endsWith("(jojo_ripples:stand_attack through " + standType + ")"),
                "The count's log did not tell the hand's blow from the Stand's punch: " + counted);
        BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
        disconnect(attacker, "BTD label test");
        helper.succeed();
    }

    // B8 g7-8/9: Killer Queen's grab is the click of the core's "Grab / charged heavy" key (Shift + right button by
    // default; a press held 200 ms or more is its hold, the charged heavy punch). The grab puts Killer Queen two blocks in
    // front of its user and takes the creature it looks at within its reach; the Time Point's slot is then kq_reset,
    // usable below a quarter of the user's health (DESIGN 3.3)
    @GameTest(template = "empty", batch = "btdP4eGrab", timeoutTicks = 80)
    public static void theGrabKeysClickGrabsTheCreatureAheadAndTheTimePointSlotGivesTheReset(GameTestHelper helper) {
        ServerPlayer owner = freshKillerQueen(helper, "kq-p4e-grab-owner");
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        owner.teleportTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D);
        owner.setShiftKeyDown(true);
        BitesTheDustAwakening.unlockFromStandArrowUse(owner, ModItems.STAND_ARROW.toStack());
        owner.setShiftKeyDown(false);
        helper.assertTrue(BitesTheDustAwakening.isUnlocked(owner), "fixture: Bites the Dust is not unlocked");
        // three blocks ahead of him
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 4, 2, 1);
        onTestFinished(helper, cow::discard);
        owner.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getEyePosition());
        StandPower power = StandPower.get(owner);
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power)
                        && power.getSummonedStandEntity() != null, "fixture: Killer Queen could not be summoned.");
        StandEntity stand = power.getSummonedStandEntity();
        // a starting skill (the contract's pin: this server unlocks every skill)
        Ability grab = power.getAbility("grab");
        helper.assertTrue(grab != null, "Killer Queen has no grab.");
        // the click as the user's client sends it, with the crosshair's target
        ActionTarget aim = new ActionTarget(cow);
        rotp.core.powersystem.entityaction.LivingComponentAction.getComponent(owner).entityAim.setTarget(aim);
        short key = 142;
        long generation = owner.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(key) + 1;
        handle(helper, owner, ClAbilityInputPacket.keyPress(key, generation, owner, grab, grab,
                AbilityInput.InputEventType.PRESS_CLICK, 0, aim, aim));
        helper.runAfterDelay(20, () -> {
            LivingEntity grabbed = rotp.core.subsystems.entity_grab.LivingComponentGrab.getEntityGrabbedBy(stand);
            helper.assertTrue(grabbed == cow, "The grab key's click did not grab the cow three blocks ahead: grabbed "
                    + grabbed + ", Killer Queen at " + stand.position() + ", the cow at " + cow.position());
            owner.setHealth(owner.getMaxHealth() * 0.2F);
            Ability base = power.getAbility(KillerQueenAddon.TIME_MARK_NAME);
            rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck slot =
                    power.updateAvailableMoves().getContextVariationContainer(base);
            helper.assertTrue(slot != null && KillerQueenAddon.RESET_DAY_NAME.equals(slot.ability.name())
                            && slot.conditionCheck.isPositive(),
                    "With the cow grabbed the Time Point's slot does not give a usable kq_reset: "
                            + (slot == null ? "nothing" : slot.ability.name() + " " + slot.conditionCheck.isPositive()
                                    + " " + slot.conditionCheck.getWarning()));
            disconnect(owner, "BTD grab test");
            helper.succeed();
        });
    }

    // pass 4f (07:43): a pig the user's own Killer Queen had flung, brought back in flight by the lodge's rewind, flew into
    // the lodged villager and set it off as a creature's attack. A flung body is its thrower's blow, as a shot is its
    // shooter's: the user's own never counts, one whose thrower is unknown (a rewind keeps none) is the world's physical
    // harm, which Killer Queen comes out over him to block in part (coordinator), and a player's (through his Stand) is
    // his attack. The crash is the core's: KnockbackCollisionImpact's entity_flew_into, credited to the flung body
    @GameTest(template = "empty", batch = "btdP4fFlung", timeoutTicks = 60)
    public static void aFlungBodysCrashIsItsThrowersBlowNotTheBodys(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "kq-p4f-flung-owner");
        LivingEntity host = armed.host();
        ServerPlayer thrower = makeCompatibleMockPlayer(helper, "kq-p4f-flung-thrower");
        holdHealth(thrower, 200.0D);
        thrower.teleportTo(host.getX() + 4.0D, host.getY(), host.getZ());
        net.minecraft.world.entity.animal.Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, 5, 2, 3);
        onTestFinished(helper, pig::discard);
        List<String> creatures = watchLog(helper, "creatures' damage");
        List<String> counted = watchLog(helper, "of 3 by " + thrower.getGameProfile().getName());
        Vec3 toHost = host.position().subtract(pig.position()).normalize().scale(2.0D);
        java.util.function.Consumer<LivingEntity> flungBy = by -> {
            rotp.core.mechanics.KnockbackCollisionImpact.getHandler(pig).onPunchSetKnockbackImpact(toHost, by);
            host.invulnerableTime = 0;
            host.hurt(rotp.core.util.functions.DamageUtil.make(helper.getLevel(),
                    rotp.core.init.ModDamageTypes.ENTITY_FLEW_INTO, pig, pig, null), 9.877873F);
        };
        flungBy.accept(armed.owner());
        helper.assertTrue(creatures.isEmpty() && counted.isEmpty(),
                "The user's own flung pig counted against his bomb: " + creatures + " " + counted);
        float before = host.getHealth();
        flungBy.accept(null);
        helper.assertTrue(creatures.isEmpty() && counted.isEmpty(),
                "A flung pig whose thrower is unknown counted as the pig's attack: " + creatures + " " + counted);
        float through = BitesTheDustService.shieldedDamage(9.877873F);
        KillerQueenGuardEntity guard = BitesTheDustService.guardOf(armed.owner());
        helper.assertTrue(Math.abs(host.getHealth() - (before - through)) < 1.0E-3F && guard != null
                        && guard.guardPose() == KillerQueenGuardEntity.POSE_BLOCK
                        && guard.position().distanceTo(host.position()) < 0.05D,
                "A crash with no thrower was not blocked in part by Killer Queen over the host: health "
                        + host.getHealth() + ", expected " + (before - through) + " (in full " + (before - 9.877873F)
                        + "), guard " + (guard == null ? "none" : guard.guardPose() + " "
                                + guard.position().distanceTo(host.position()) + " blocks from him"));
        StandPower power = setKillerQueen(helper, thrower, "throwing Stand's user");
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(thrower, power)
                        && power.getSummonedStandEntity() != null,
                "fixture: the thrower's Stand could not be summoned.");
        flungBy.accept(power.getSummonedStandEntity());
        helper.assertTrue(creatures.isEmpty() && counted.size() == 1
                        && counted.getFirst().endsWith("(jojo_ripples:entity_flew_into through minecraft:pig)"),
                "The pig a player's Stand flung did not count as his attack: " + creatures + " " + counted);
        helper.assertTrue(BitesTheDustService.phase(armed.owner()) == BitesTheDustService.Phase.LODGED,
                "The flung pig set it off: " + BitesTheDustService.phase(armed.owner()));
        BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
        disconnect(thrower, "BTD flung test");
        helper.succeed();
    }

    // ---------------------------------------------------------------- pass 4g (P4D-3 run 1, the flung body, the relodge)

    // P4D-3 run 1 (pass 4g, 11:56): the trigger, moved 8 blocks off before the burst, took the blast's explosion part,
    // and its piercing part began his last chance's erase. He died 50 ms after the escape line to Cheap Trick's kill by a
    // creature's gaze on his back (the host's recording: CheapTrickDamage.kill from CheapTrickManager.killByMobGaze), whose
    // death message read the last hit he took, the explosion part. Wherever he stands, one who escaped keeps what the
    // explosion left him, is neither held nor struck again, and nothing rewinds
    @GameTest(template = "empty", batch = "btdP4gEscapedFar", timeoutTicks = 260)
    public static void aTriggerWhoEscapedTheBlastFarFromTheHostLivesOn(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Armed armed = arm(helper, "kq-p4g-far-owner");
        UUID ownerUuid = armed.owner().getUUID();
        ServerPlayer eraser = makeCompatibleMockPlayer(helper, "kq-p4g-far-eraser");
        holdHealth(eraser, 20.0D);
        eraser.setHealth(16.0F);
        float left = 16.0F - eraser.getMaxHealth() * KillerQueenConfig.blastMaxHealthFraction();
        List<BlockPos> floor = new ArrayList<>();
        for (int x = 5; x <= 12; x++) {
            for (int z = 0; z <= 2; z++) {
                BlockPos pos = new BlockPos(x, 1, z);
                if (helper.getBlockState(pos).isAir()) {
                    helper.setBlock(pos, net.minecraft.world.level.block.Blocks.STONE);
                    floor.add(pos);
                }
            }
        }
        onTestFinished(helper, () -> floor.forEach(pos -> helper.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR)));
        Vec3 near = armed.host().position().add(2.5D, 0.0D, 0.0D);
        eraser.teleportTo(near.x, near.y, near.z);
        List<String> escapedLine = watchLog(helper,
                eraser.getGameProfile().getName() + " escaped the blast by an erase it began");
        int[] rewinds = countRewinds(helper, armed.owner());
        boolean[] erasing = {false};
        boolean[] spent = {false};
        java.util.function.Predicate<DamageSource> pierces = source ->
                source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)
                        || rotp.core.api.damage.DefencePiercing.piercesInvulnerability(source);
        // King Crimson's last chance stands in, as in escapedTriggerScene: a hit that would kill begins a 4 s erase
        listen(helper, EventPriority.LOWEST, LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() == eraser && !spent[0] && !pierces.test(event.getSource())
                    && event.getAmount() >= eraser.getHealth() + eraser.getAbsorptionAmount()) {
                event.setCanceled(true);
                spent[0] = true;
                erasing[0] = true;
                helper.runAfterDelay(80, () -> erasing[0] = false);
            }
        });
        listen(helper, EventPriority.LOWEST, net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent.class,
                event -> {
                    if (erasing[0] && event.getEntity() == eraser && !pierces.test(event.getSource())) {
                        event.setInvulnerable(true);
                    }
                });
        helper.onEachTick(() -> {
            if (erasing[0] && !eraser.hasDisconnected()) {
                TimeEraseRunningEvent.post(eraser, 1);
            }
        });
        helper.runAfterDelay(2, () -> {
            BitesTheDustService.triggerForTests(armed.owner(), eraser);
            helper.assertTrue(eraser.getUUID().equals(BitesTheDustService.pendingTriggerForTests(server, ownerUuid)),
                    "fixture: the trigger was not set.");
            // as the pass moved him, before the burst
            helper.runAfterDelay(28, () -> {
                Vec3 far = armed.host().position().add(8.5D, 0.0D, 0.0D);
                eraser.teleportTo(far.x, far.y, far.z);
            });
            helper.runAfterDelay(BitesTheDustService.TRIGGER_DELAY_TICKS + 4, () -> {
                helper.assertTrue(escapedLine.size() == 1 && erasing[0] && eraser.distanceTo(armed.host()) > 7.0D,
                        "fixture: the escape did not come the way this test takes: " + escapedLine + ", erasing "
                                + erasing[0] + ", " + eraser.distanceTo(armed.host()) + " blocks from the host");
                helper.assertTrue(rewinds[0] == 0
                                && BitesTheDustService.phase(armed.owner()) == BitesTheDustService.Phase.LODGED,
                        "A trigger who escaped the blast far from the host was rewound: rewinds " + rewinds[0]
                                + ", phase " + BitesTheDustService.phase(armed.owner()));
                helper.assertTrue(eraser.isAlive() && Math.abs(eraser.getHealth() - left) < 1.0E-3F
                                && !BitesTheDustService.isHeldDead(eraser),
                        "The trigger who escaped did not keep what the explosion part left him: alive "
                                + eraser.isAlive() + ", health " + eraser.getHealth() + " of " + left + ", held "
                                + BitesTheDustService.isHeldDead(eraser));
                helper.runAfterDelay(100, () -> {
                    helper.assertTrue(!erasing[0] && eraser.isAlive() && Math.abs(eraser.getHealth() - left) < 1.0E-3F
                                    && !BitesTheDustService.isHeldDead(eraser) && rewinds[0] == 0,
                            "After his erase the trigger who escaped was struck again: alive " + eraser.isAlive()
                                    + ", health " + eraser.getHealth() + " of " + left + ", held "
                                    + BitesTheDustService.isHeldDead(eraser) + ", rewinds " + rewinds[0]);
                    disconnect(eraser, "BTD escaped far test");
                    armed.end();
                    helper.succeed();
                });
            });
        });
    }

    // pass 4g (A4-flung body): a pig flung by a Stand's charged heavy punch through the lodged host's place counted
    // nothing. The charged heavy (StandEntityHeavyPunchChargedAbility.hitEntity, Star Platinum's, King Crimson's and
    // Killer Queen's own) only knocks the body back and arms no knockback impact, so the body flies through the host and
    // hurts nothing. The heavy punch (StandEntityHeavyPunchAbility) arms one; until the body first touches a block (the
    // floor too) its crash into the host is its thrower's attack, one attack for the flight though the crash knocks the
    // host along and the body hits it again in the next ticks. Real flights through the core's collision
    @GameTest(template = "empty", batch = "btdP4gFlungFlight", timeoutTicks = 140)
    public static void aPigFlungWithAnArmedImpactCrashesIntoTheHostAsItsThrowersAttack(GameTestHelper helper) {
        Armed armed = armForAwayTest(helper, "kq-p4g-flight-owner");
        LivingEntity host = armed.host();
        Vec3 hostPlace = host.position();
        float hostHealth = host.getHealth();
        ServerPlayer thrower = makeCompatibleMockPlayer(helper, "kq-p4g-flight-thrower");
        holdHealth(thrower, 200.0D);
        thrower.teleportTo(host.getX() + 5.0D, host.getY(), host.getZ() + 3.0D);
        StandPower power = setKillerQueen(helper, thrower, "throwing Stand's user");
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(thrower, power)
                        && power.getSummonedStandEntity() != null,
                "fixture: the thrower's Stand could not be summoned.");
        StandEntity stand = power.getSummonedStandEntity();
        List<BlockPos> floor = new ArrayList<>();
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 4; z++) {
                BlockPos pos = new BlockPos(x, 1, z);
                if (helper.getBlockState(pos).isAir()) {
                    helper.setBlock(pos, net.minecraft.world.level.block.Blocks.STONE);
                    floor.add(pos);
                }
            }
        }
        onTestFinished(helper, () -> floor.forEach(pos -> helper.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR)));
        List<String> creatures = watchLog(helper, "creatures' damage");
        List<String> counted = watchLog(helper, "of 3 by " + thrower.getGameProfile().getName());
        int[] crashes = {0};
        listen(helper, EventPriority.HIGHEST, LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() == host && event.getSource().is(rotp.core.init.ModDamageTypes.ENTITY_FLEW_INTO)) {
                crashes[0]++;
            }
        });
        net.minecraft.world.entity.animal.Pig unarmed = helper.spawnWithNoFreeWill(EntityType.PIG, 5, 2, 1);
        onTestFinished(helper, unarmed::discard);
        helper.runAfterDelay(5, () -> {
            // the charged heavy's fling: knocked toward the host, no impact armed
            unarmed.knockback(1.0D, 1.0D, 0.0D);
            helper.runAfterDelay(25, () -> {
                helper.assertTrue(crashes[0] == 0 && counted.isEmpty() && creatures.isEmpty()
                                && host.getHealth() == hostHealth,
                        "A pig flung with no impact armed hurt the host: crashes " + crashes[0] + ", " + counted + " "
                                + creatures + ", health " + host.getHealth() + " of " + hostHealth);
                unarmed.discard();
                host.teleportTo(hostPlace.x, hostPlace.y, hostPlace.z);
                host.setDeltaMovement(Vec3.ZERO);
                net.minecraft.world.entity.animal.Pig armedPig = helper.spawnWithNoFreeWill(EntityType.PIG, 5, 2, 1);
                onTestFinished(helper, armedPig::discard);
                helper.runAfterDelay(5, () -> {
                    // the heavy punch's: the same knockback, and the impact armed with the Stand that struck
                    armedPig.knockback(1.0D, 1.0D, 0.0D);
                    rotp.core.mechanics.KnockbackCollisionImpact.getHandler(armedPig)
                            .onPunchSetKnockbackImpact(armedPig.getDeltaMovement(), stand);
                    helper.runAfterDelay(15, () -> {
                        helper.assertTrue(crashes[0] >= 2,
                                "fixture: the flight crashed into the host " + crashes[0] + " times, not again in a later"
                                        + " tick as the core's crash knocks it along");
                        helper.assertTrue(creatures.isEmpty() && counted.size() == 1
                                        && counted.getFirst().endsWith("(jojo_ripples:entity_flew_into through minecraft:pig)"),
                                "A pig's one flight with an armed impact did not count once as its thrower's attack: "
                                        + crashes[0] + " crashes, " + counted + " " + creatures + ", the pig at "
                                        + armedPig.position() + ", the host at " + host.position());
                        helper.assertTrue(host.getHealth() == hostHealth
                                        && BitesTheDustService.phase(armed.owner()) == BitesTheDustService.Phase.LODGED,
                                "The crash was not taken as a blocked attempt: health " + host.getHealth() + " of "
                                        + hostHealth + ", phase " + BitesTheDustService.phase(armed.owner()));
                        BitesTheDustService.end(armed.owner(), BitesTheDustService.EndCause.RECALL);
                        disconnect(thrower, "BTD flung flight test");
                        helper.succeed();
                    });
                });
            });
        });
    }

    // pass 4g (12:30-12:43): after a recall the lodge key answered 'ended: REMOVE_MARK' until Killer Queen was given
    // again. Nothing stays behind: the recall ends the run and brings Killer Queen out, and the variation key on the Time
    // Point's slot lodges once a living creature is under the aim. Those presses aimed at nothing alive: the host-to-be
    // was dead (12:33, 12:34), or Killer Queen had been sent away (12:43), when the aim is the vanilla pick alone and 4
    // blocks is beyond it; the slot then gives the mark's removal (1.16 RemoveTimeMarker.replaceAction)
    @GameTest(template = "empty", batch = "btdP4gRelodge", timeoutTicks = 200)
    public static void afterARecallTheLodgeKeyLodgesAgainWithKillerQueenOut(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer owner = freshKillerQueen(helper, "kq-p4g-relodge-owner");
        UUID ownerUuid = owner.getUUID();
        exposeToTheBlast(owner);
        owner.setShiftKeyDown(true);
        helper.assertTrue(BitesTheDustAwakening.unlockFromStandArrowUse(owner, new ItemStack(ModItems.STAND_ARROW.get()))
                        && BitesTheDustAwakening.isUnlocked(owner),
                "fixture: the Arrow did not awaken Bites the Dust.");
        owner.setShiftKeyDown(false);
        Vec3 place = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 0)));
        owner.teleportTo(place.x, place.y, place.z);
        // a mock player's connection is not ticked by the server: its tick, and its actions', are run here
        helper.onEachTick(() -> {
            ServerPlayer now = server.getPlayerList().getPlayer(ownerUuid);
            if (now != null) {
                now.doTick();
            }
        });
        StandPower power = StandPower.get(owner);
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power)
                        && power.getSummonedStandEntity() != null,
                "fixture: Killer Queen could not be summoned.");
        Cow first = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        helper.assertTrue(BitesTheDustService.armBitesTheDust(owner, first.getUUID(), helper.getLevel().getGameTime(),
                        helper.getLevel().dimension().location()),
                "fixture: the first host could not be armed.");
        // the recall key's own call (quit_dust)
        helper.assertTrue(BitesTheDustService.removeVictim(owner), "fixture: the recall did nothing.");
        first.discard();
        helper.assertTrue(BitesTheDustService.phase(owner) == null && power.getSummonedStandEntity() != null,
                "The recall did not end the run and bring Killer Queen out: phase " + BitesTheDustService.phase(owner)
                        + ", summoned " + (power.getSummonedStandEntity() != null));
        helper.assertTrue(BitesTheDustService.markTime(owner), "fixture: the Time Point could not be put again.");
        List<BlockPos> floor = new ArrayList<>();
        for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 5; z++) {
                BlockPos pos = new BlockPos(x, 1, z);
                if (helper.getBlockState(pos).isAir()) {
                    helper.setBlock(pos, net.minecraft.world.level.block.Blocks.STONE);
                    floor.add(pos);
                }
            }
        }
        onTestFinished(helper, () -> floor.forEach(pos -> helper.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR)));
        // the next host-to-be 4 blocks ahead: past the vanilla pick (3 in Survival), within the Stand's aim (5)
        Cow next = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 4);
        onTestFinished(helper, next::discard);
        helper.runAfterDelay(4, () -> {
            ServerPlayer now = server.getPlayerList().getPlayer(ownerUuid);
            now.lookAt(EntityAnchorArgument.Anchor.EYES, next.position().add(0.0D, next.getBbHeight() * 0.5D, 0.0D));
            now.setShiftKeyDown(true);
            String out = timeMarkSlot(now, ActionTarget.EMPTY);
            helper.assertTrue(KillerQueenAddon.PUT_DUST_NAME.equals(out),
                    "After the recall, with Killer Queen out, the variation key on the Time Point's slot aimed at a cow "
                            + now.distanceTo(next) + " blocks off gave " + out + ", not the lodge.");
            KillerQueenAddon.KILLER_QUEEN.get().forceUnsummon(now, power);
            String away = timeMarkSlot(now, ActionTarget.EMPTY);
            helper.assertTrue(KillerQueenAddon.REMOVE_MARK_NAME.equals(away),
                    "With Killer Queen away the aim is the vanilla pick alone, and past it the slot gives the mark's "
                            + "removal; it gave " + away);
            helper.assertTrue(KillerQueenAddon.KILLER_QUEEN.get().summon(now, power)
                            && power.getSummonedStandEntity() != null,
                    "fixture: Killer Queen could not be summoned again.");
            power.getSummonedStandEntity().summonLockTicks = 0;
            short key = 151;
            // the press is resolved from the power's own copy of the moves, made again in the next tick
            helper.runAfterDelay(1, () -> {
                pressSlot(helper, now, key, KillerQueenAddon.PUT_DUST_NAME, ActionTarget.EMPTY);
                whileHeld(helper, HELD_TICKS, () -> BitesTheDustService.phase(now) == BitesTheDustService.Phase.LODGING,
                        () -> "The lodge key after the recall did not start the lodge: phase "
                                + BitesTheDustService.phase(now) + ", texts " + sentTexts(now), () -> {
                    sendRelease(helper, now, key);
                    now.setShiftKeyDown(false);
                    BitesTheDustService.end(now, BitesTheDustService.EndCause.RECALL);
                    disconnect(now, "BTD relodge test");
                    helper.succeed();
                });
            });
        });
    }

    // what the Time Point's slot gives now, the aim the client last synced being this one; worked out afresh, as the
    // power's own copy is kept for the rest of the tick
    private static String timeMarkSlot(ServerPlayer owner, ActionTarget aim) {
        StandPower power = StandPower.get(owner);
        rotp.core.powersystem.entityaction.LivingComponentAction.getComponent(owner).entityAim.setTarget(aim);
        Ability base = power.getAbility(KillerQueenAddon.TIME_MARK_NAME);
        rotp.core.powersystem.ability.condition.AvailableAbilities moves =
                new rotp.core.powersystem.ability.condition.AvailableAbilities();
        moves.update(power, power.getMoveset());
        rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck slot =
                moves.getContextVariationContainer(base);
        return slot != null ? slot.ability.name() : "nothing";
    }

    // the blast credits the user only where the server lets players harm players, and a fate's attack is its attacker's
    private static void allowPvp(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        boolean before = server.isPvpAllowed();
        server.setPvpAllowed(true);
        onTestFinished(helper, () -> server.setPvpAllowed(before));
    }

    private static rotp.core.api.fate.FateCause epitaphCause() {
        return rotp.core.api.fate.FateCause.ofAbility(KillerQueenAddon.id("gametest_epitaph"));
    }

    // a fate of one settled node, as Epitaph sets one, ended with the test
    private static rotp.core.api.fate.LedgerSession applyFate(GameTestHelper helper, rotp.core.api.fate.SettledNode node) {
        MinecraftServer server = helper.getLevel().getServer();
        rotp.core.api.fate.LedgerSession fate = rotp.core.api.fate.FateLedger.apply(server,
                rotp.core.api.fate.FateLedger.settled(server, KillerQueenAddon.id("gametest_ep3"), List.of(node)),
                rotp.core.api.fate.ApplyRequest.plain()).orElseThrow();
        onTestFinished(helper, () -> fate.end(KillerQueenAddon.id("gametest_over")));
        return fate;
    }

    // the core's Stand disc drop at death, on for the test (it needs keepStandOnDeath off); both are put back after it
    private static void dropStandDiscsAtDeath(GameTestHelper helper) {
        net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<Boolean> drop = rotp.core.JojoModConfig.COMMON_SPEC
                .getValues().get(List.of("Keep Powers After Death", "dropStandDisc"));
        net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<Boolean> keep = rotp.core.JojoModConfig.COMMON_SPEC
                .getValues().get(List.of("Keep Powers After Death", "keepStandOnDeath"));
        boolean dropped = drop.get();
        boolean kept = keep.get();
        onTestFinished(helper, () -> {
            drop.set(dropped);
            keep.set(kept);
        });
        drop.set(true);
        keep.set(false);
        rotp.core.JojoModConfig.Common config = rotp.core.JojoModConfig.getCommonConfigInstance(false);
        helper.assertTrue(config.dropStandDisc.get() && !config.keepStandOnDeath.get() && config.soulAscension.get(),
                "fixture: the core's config does not drop Stand discs or raise souls: dropStandDisc "
                        + config.dropStandDisc.get() + ", keepStandOnDeath " + config.keepStandOnDeath.get()
                        + ", soulAscension " + config.soulAscension.get());
    }

    // every death event of the subject as the last listener sees it: true for one somebody cancelled
    private static List<Boolean> deathEventsOf(GameTestHelper helper, UUID subject) {
        List<Boolean> seen = new java.util.concurrent.CopyOnWriteArrayList<>();
        Consumer<LivingDeathEvent> listener = event -> {
            if (event.getEntity().getUUID().equals(subject)) {
                seen.add(event.isCanceled());
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingDeathEvent.class, listener);
        onTestFinished(helper, () -> NeoForge.EVENT_BUS.unregister(listener));
        return seen;
    }

    // what the core's death listener (EventHandler.settleDeath) leaves of a death near the victim: a soul rising from
    // him, a Stand disc, the "Separated Soul" advancement, and on a player's client the camera put on the soul and the
    // advancement's chat line
    private static List<String> coreDeathEffects(GameTestHelper helper, LivingEntity victim,
            @javax.annotation.Nullable net.minecraft.advancements.AdvancementHolder soul) {
        List<String> found = new ArrayList<>();
        net.minecraft.world.phys.AABB around = victim.getBoundingBox().inflate(8.0D);
        int souls = helper.getLevel().getEntitiesOfClass(rotp.core.subsystems.soul.SoulEntity.class, around,
                rising -> rising.getOriginEntity() != null
                        && victim.getUUID().equals(rising.getOriginEntity().getUUID())).size();
        if (souls > 0) {
            found.add(souls + " soul(s)");
        }
        int discs = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, around,
                item -> item.isAlive() && item.getItem().getItem()
                        instanceof rotp.core.mechanics.standdisc.StandDiscItem).size();
        if (discs > 0) {
            found.add(discs + " Stand disc(s)");
        }
        if (victim instanceof ServerPlayer player) {
            if (soul != null && player.getAdvancements().getOrStartProgress(soul).isDone()) {
                found.add("Separated Soul granted");
            }
            for (String seen : clientSaw(player)) {
                if (seen.equals("camera") || seen.startsWith("chat:") && seen.contains("[Separated Soul]")) {
                    found.add(seen);
                }
            }
        }
        return found;
    }

    private static List<String> historyMessages(ServerPlayer player) {
        List<String> keys = new ArrayList<>();
        if (player.connection.getConnection().channel() instanceof EmbeddedChannel embedded) {
            embedded.flush();
            Object message;
            while ((message = embedded.readOutbound()) != null) {
                Component text = message instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat
                        ? chat.content()
                        : message instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket bar
                                ? bar.text() : null;
                if (text != null && text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents key
                        && (key.getKey().startsWith("rotp_zkq.bites_the_dust.mark_closed")
                                || key.getKey().startsWith("jojo.message.action_condition.killer_queen_btd_"))) {
                    keys.add(key.getKey());
                }
            }
        }
        return keys;
    }

    // the camera moves and chat lines the server sent the mock player's client since the last call
    private static List<String> clientSaw(ServerPlayer player) {
        List<String> seen = new ArrayList<>();
        if (player != null && player.connection.getConnection().channel() instanceof EmbeddedChannel embedded) {
            embedded.flush();
            Object message;
            while ((message = embedded.readOutbound()) != null) {
                if (message instanceof net.minecraft.network.protocol.game.ClientboundSetCameraPacket) {
                    seen.add("camera");
                }
                else if (message instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat) {
                    seen.add("chat:" + chat.content().getString());
                }
            }
        }
        return seen;
    }

    // the service's log lines that contain the text, from now to the end of the test
    private static List<String> watchLog(GameTestHelper helper, String text) {
        Logger logger = (Logger) LogManager.getLogger(BitesTheDustService.class);
        List<String> lines = new java.util.concurrent.CopyOnWriteArrayList<>();
        AbstractAppender listener = new AbstractAppender("btd-log-" + UUID.randomUUID(), null, null, true,
                Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                String message = event.getMessage().getFormattedMessage();
                if (message.contains(text)) {
                    lines.add(message);
                }
            }
        };
        listener.start();
        logger.addAppender(listener);
        onTestFinished(helper, () -> {
            logger.removeAppender(listener);
            listener.stop();
        });
        return lines;
    }

    private static void endAfterTheLanding(GameTestHelper helper, MinecraftServer server, Armed armed, UUID ownerUuid,
            UUID... players) {
        endAfterTheLanding(helper, server, armed, ownerUuid, () -> {}, players);
    }

    // after the blast's rewind: the run has looped once, the landing's own check holds and every player is back alive
    // and seen; then the run ends and the test waits out the landing's protection (it refuses the next test's input)
    private static void endAfterTheLanding(GameTestHelper helper, MinecraftServer server, Armed armed, UUID ownerUuid,
            Runnable atTheLanding, UUID... players) {
        helper.runAfterDelay(BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            helper.assertTrue(owner != null && BitesTheDustService.loops(owner) == 1,
                    "fixture: the blast did not rewind the world.");
            atTheLanding.run();
            for (UUID uuid : players) {
                ServerPlayer back = server.getPlayerList().getPlayer(uuid);
                helper.assertTrue(back != null && back.isAlive() && !back.isInvisible()
                                && !BitesTheDustService.isHeldDead(back),
                        "The rewind did not take him back alive and seen: "
                                + (back == null ? "offline" : "health " + back.getHealth() + ", invisible "
                                        + back.isInvisible() + ", held " + BitesTheDustService.isHeldDead(back)));
            }
            BitesTheDustService.end(owner, BitesTheDustService.EndCause.RECALL);
            for (UUID uuid : players) {
                disconnect(server.getPlayerList().getPlayer(uuid), "BTD held death test");
            }
            if (helper.getLevel().getEntity(armed.host().getUUID()) != null) {
                helper.getLevel().getEntity(armed.host().getUUID()).discard();
            }
            disconnect(owner, "BTD held death test");
            helper.succeedWhen(() -> helper.assertTrue(!BitesTheDustService.isHeldStill(server),
                    "The landing's protection is still on."));
        });
    }

    private static int diamondsNear(GameTestHelper helper, Vec3 place) {
        return helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new net.minecraft.world.phys.AABB(place, place).inflate(4.0D),
                        item -> item.isAlive() && item.getItem().is(Items.DIAMOND)).stream()
                .mapToInt(item -> item.getItem().getCount()).sum();
    }

    // the first respawn the server told this player's client of, of what the mock connection has sent so far
    @javax.annotation.Nullable
    private static net.minecraft.network.protocol.game.ClientboundRespawnPacket firstRespawnSent(ServerPlayer player) {
        if (player == null || !(player.connection.getConnection().channel()
                instanceof io.netty.channel.embedded.EmbeddedChannel embedded)) {
            return null;
        }
        embedded.flush();
        net.minecraft.network.protocol.game.ClientboundRespawnPacket first = null;
        Object message;
        while ((message = embedded.readOutbound()) != null) {
            if (first == null && message instanceof net.minecraft.network.protocol.game.ClientboundRespawnPacket respawn) {
                first = respawn;
            }
        }
        return first;
    }

    // ---------------------------------------------------------------- fixtures

    private static Armed armForAwayTest(GameTestHelper helper, String name) {
        Armed armed = arm(helper, name);
        bigHost(armed.host());
        onTestFinished(helper, () -> {
            LivingEntity current = BitesTheDustService.findLiving(helper.getLevel().getServer(), armed.host().getUUID());
            armed.end();
            if (current != null && current != armed.host()) {
                current.discard();
            }
        });
        return armed;
    }

    private static StandHud pressSummonKey(ServerPlayer owner, StandHud hud) {
        StandHud updated = NoSummonStandType.standHudAfterSummonKey(StandPower.get(owner), hud);
        ClNoParamsPacket sent = ClNoParamsPacket.of(ClNoParamsPacket.PacketType.SUMMON_STAND);
        var registeredType = sent.type();
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            Field type = ClNoParamsPacket.class.getDeclaredField("type");
            type.setAccessible(true);
            try {
                ClNoParamsPacket.Handler handler = new ClNoParamsPacket.Handler(registeredType.id());
                ClNoParamsPacket.Handler.STREAM_CODEC.encode(buf, sent);
                handler.handle(ClNoParamsPacket.Handler.STREAM_CODEC.decode(buf), playerContext(owner));
            }
            finally {
                type.set(null, registeredType);
            }
        }
        catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Fixture: failed to preserve the registered summon packet type.", exception);
        }
        finally {
            buf.release();
        }
        return updated;
    }

    private static void assertLodgedAndUnsummoned(GameTestHelper helper, Armed armed, BitesTheDustService.Phase phase) {
        ServerPlayer owner = armed.owner();
        helper.assertTrue(BitesTheDustService.phase(owner) == phase
                        && armed.host().getUUID().equals(BitesTheDustService.hostOf(owner))
                        && KillerQueenAddon.state(owner).hasBitesTheDustVictim()
                        && !StandPower.get(owner).isSummoned(),
                "Expected " + phase + " with Killer Queen still inside the host, got "
                        + BitesTheDustService.phase(owner) + " and summoned=" + StandPower.get(owner).isSummoned());
    }

    private static void assertHostTicks(GameTestHelper helper, Armed armed, LivingEntity host, ServerLevel level, int age) {
        assertLodgedAndUnsummoned(helper, armed, BitesTheDustService.Phase.LODGED);
        helper.assertTrue(host != null, "Fixture: the host did not arrive.");
        ChunkPos chunk = host.chunkPosition();
        helper.assertTrue(level.hasChunk(chunk.x, chunk.z)
                        && level.isPositionEntityTicking(host.blockPosition())
                        && level.getEntity(host.getUUID()) == host
                        && host.isAlive()
                        && host.tickCount > age,
                "The host was not alive and ticking in its loaded chunk. Age=" + host.tickCount + ", wanted > " + age);
    }

    private record HostTicket(ServerLevel dimension, ChunkPos chunk, int level) {}

    private static List<HostTicket> hostTickets(MinecraftServer server, UUID owner) {
        List<HostTicket> result = new ArrayList<>();
        try {
            Field allTickets = DistanceManager.class.getDeclaredField("tickets");
            allTickets.setAccessible(true);
            Field key = Ticket.class.getDeclaredField("key");
            key.setAccessible(true);
            for (ServerLevel level : server.getAllLevels()) {
                Long2ObjectMap<?> tickets = (Long2ObjectMap<?>) allTickets.get(
                        level.getChunkSource().chunkMap.getDistanceManager());
                for (var entry : tickets.long2ObjectEntrySet()) {
                    for (Object value : (Iterable<?>) entry.getValue()) {
                        Ticket<?> ticket = (Ticket<?>) value;
                        if ("rotp_kq_btd_host".equals(ticket.getType().toString()) && owner.equals(key.get(ticket))) {
                            result.add(new HostTicket(level, new ChunkPos(entry.getLongKey()), ticket.getTicketLevel()));
                        }
                    }
                }
            }
        }
        catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Fixture: cannot inspect the world's chunk tickets.", exception);
        }
        return result;
    }

    private static void assertOnlyHostTicket(GameTestHelper helper, ServerPlayer owner, ServerLevel level, ChunkPos chunk) {
        List<HostTicket> actual = hostTickets(level.getServer(), owner.getUUID());
        helper.assertTrue(actual.equals(List.of(new HostTicket(level, chunk, 31))),
                "Expected one level-31 ticket on the current host chunk, got " + actual);
    }

    private static void awaitHostChunk(GameTestHelper helper, ServerPlayer owner, LivingEntity host, ServerLevel level) {
        helper.assertTrue(host != null, "Fixture: the host did not arrive.");
        ChunkPos chunk = host.chunkPosition();
        assertOnlyHostTicket(helper, owner, level, chunk);
        // The unpaced GameTest clock can finish hundreds of ticks before a new Nether chunk is ready.
        long start = System.nanoTime();
        while (!level.isPositionEntityTicking(host.blockPosition())) {
            helper.assertTrue(System.nanoTime() - start < 30_000_000_000L,
                    "The host ticket did not make " + chunk + " entity-ticking in " + level.dimension().location());
            if (!level.getChunkSource().pollTask()) {
                LockSupport.parkNanos(1_000_000L);
            }
        }
    }

    private static List<BitesTheDustService.EndCause> watchEndCauses(GameTestHelper helper, ServerPlayer owner) {
        Logger logger = (Logger) LogManager.getLogger(BitesTheDustService.class);
        org.apache.logging.log4j.Level priorLevel = logger.getLevel();
        List<BitesTheDustService.EndCause> ends = new ArrayList<>();
        String prefix = "Bites the Dust of " + owner.getUUID() + " ended: ";
        AbstractAppender listener = new AbstractAppender("btd-end-" + owner.getUUID(), null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                String message = event.getMessage().getFormattedMessage();
                if (message.startsWith(prefix)) {
                    ends.add(BitesTheDustService.EndCause.valueOf(message.substring(prefix.length())));
                }
            }
        };
        listener.start();
        logger.addAppender(listener);
        logger.setLevel(org.apache.logging.log4j.Level.DEBUG);
        onTestFinished(helper, () -> {
            logger.removeAppender(listener);
            logger.setLevel(priorLevel);
            listener.stop();
        });
        return ends;
    }

    private static void assertReleasedHostTicket(GameTestHelper helper, ServerPlayer owner, List<HostTicket> priorTickets,
            List<BitesTheDustService.EndCause> ends, BitesTheDustService.EndCause expected) {
        helper.assertTrue(ends.equals(List.of(expected)) && BitesTheDustService.phase(owner) == null,
                "Expected the lodge to end once with " + expected + ", got " + ends);
        assertNoHostTicketAfterEnd(helper, owner, priorTickets, expected);
    }

    private static void assertNoHostTicketAfterEnd(GameTestHelper helper, ServerPlayer owner, List<HostTicket> priorTickets,
            BitesTheDustService.EndCause expected) {
        helper.assertTrue(priorTickets.size() == 1 && priorTickets.getFirst().level() == 31,
                "Before " + expected + " the run owned no level-31 host ticket. Found " + priorTickets);
        List<HostTicket> remaining = hostTickets(owner.getServer(), owner.getUUID());
        helper.assertTrue(remaining.isEmpty(), expected + " left host tickets behind: " + remaining);
    }

    private static void verifyHostTicketRelease(GameTestHelper helper, String name, BitesTheDustService.EndCause expected,
            Consumer<Armed> end) {
        Armed armed = armForAwayTest(helper, name);
        ServerPlayer owner = armed.owner();
        List<BitesTheDustService.EndCause> ends = watchEndCauses(helper, owner);
        List<HostTicket> priorTickets = hostTickets(helper.getLevel().getServer(), owner.getUUID());
        end.accept(armed);
        helper.runAfterDelay(6, () -> {
            assertReleasedHostTicket(helper, owner, priorTickets, ends, expected);
            helper.succeed();
        });
    }

    // a user, a cow host bound with no free rewind (the compatibility path), the mark taken now
    private record Armed(GameTestHelper helper, ServerPlayer owner, Cow host) {
        void end() {
            BitesTheDustService.removeTimeMarker(owner);
            BitesTheDustService.removeVictim(owner);
            host.discard();
            disconnect(owner, "BTD safety GameTest complete");
        }
    }

    private static Armed arm(GameTestHelper helper, String name) {
        ServerPlayer owner = freshKillerQueen(helper, name);
        owner.teleportTo(helper.absolutePos(new BlockPos(1, 2, 1)).getX() + 0.5D,
                helper.absolutePos(new BlockPos(1, 2, 1)).getY(),
                helper.absolutePos(new BlockPos(1, 2, 1)).getZ() + 0.5D);
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        StandPower power = StandPower.get(owner);
        power.setStamina(power.getMaxStamina());
        KillerQueenAddon.KILLER_QUEEN.get().summon(owner, power);
        helper.assertTrue(
                BitesTheDustService.armBitesTheDust(owner, host.getUUID(), helper.getLevel().getGameTime(),
                        helper.getLevel().dimension().location()),
                "fixture: the host could not be armed.");
        return new Armed(helper, owner, host);
    }

    private static int[] countRewinds(GameTestHelper helper, ServerPlayer owner) {
        UUID ownerUuid = owner.getUUID();
        int[] count = {0};
        listen(helper, RewindAppliedEvent.class, event -> {
            if (event.getRewinder() != null && event.getRewinder().getUUID().equals(ownerUuid)) {
                count[0]++;
            }
        });
        return count;
    }

    private static RewindProbe watchRewindImmunity(GameTestHelper helper, ServerPlayer owner, Entity kept,
            UUID absent, BlockPos block) {
        return watchRewindImmunity(helper, owner, Set.of(kept.getUUID()), absent, block);
    }

    private static RewindProbe watchRewindImmunity(GameTestHelper helper, ServerPlayer owner, Set<UUID> kept,
            UUID absent, BlockPos block) {
        if (!rewindProbeRegistered) {
            var ruleOwner = KillerQueenAddon.id("gametest_btd_rewind_immunity");
            TimeImmunities.register(ruleOwner, (entity, question, point) -> {
                RewindProbe probe = activeRewindProbe;
                return probe != null && question == TimeImmunities.Question.EXEMPT_FROM_REWIND
                        && entity.level() == probe.level && probe.kept.contains(entity.getUUID())
                        && probe.record(probe.livePoints, point);
            });
            TimeImmunities.registerRewindEntities(ruleOwner, (level, uuid, point) -> {
                RewindProbe probe = activeRewindProbe;
                return probe != null && level == probe.level && uuid.equals(probe.absent)
                        && probe.record(probe.absentPoints, point);
            });
            TimeImmunities.registerRewindBlocks(ruleOwner, (level, pos, point) -> {
                RewindProbe probe = activeRewindProbe;
                return probe != null && level == probe.level && pos.equals(probe.block)
                        && probe.record(probe.blockPoints, point);
            });
            rewindProbeRegistered = true;
        }
        RewindProbe probe = new RewindProbe(helper.getLevel(), kept, absent, block);
        activeRewindProbe = probe;
        onTestFinished(helper, () -> activeRewindProbe = null);
        listen(helper, RewindAppliedEvent.class, event -> {
            if (event.getLevel() == probe.level && event.getRewinder() != null
                    && owner.getUUID().equals(event.getRewinder().getUUID())) {
                probe.landing = event;
            }
        });
        return probe;
    }

    private static final class RewindProbe {
        final ServerLevel level;
        final Set<UUID> kept;
        final UUID absent;
        final BlockPos block;
        final List<Long> livePoints = new ArrayList<>();
        final List<Long> absentPoints = new ArrayList<>();
        final List<Long> blockPoints = new ArrayList<>();
        long changedAt = Long.MIN_VALUE;
        RewindAppliedEvent landing;

        RewindProbe(ServerLevel level, Set<UUID> kept, UUID absent, BlockPos block) {
            this.level = level;
            this.kept = kept;
            this.absent = absent;
            this.block = block;
        }

        boolean record(List<Long> points, long point) {
            points.add(point);
            return point < changedAt;
        }

        boolean atLanding(List<Long> points) {
            return landing != null && !points.isEmpty()
                    && points.stream().allMatch(point -> point == landing.getRewindPoint());
        }

        void assertLanding(GameTestHelper helper, Entity entity) {
            helper.assertTrue(landing != null && landing.isExcluded(entity) && atLanding(livePoints),
                    "The BTD request and its event must exclude the live entity at the exact landing tick.");
            helper.assertTrue(level.getBlockState(block).is(Blocks.GOLD_BLOCK) && atLanding(blockPoints),
                    "The BTD block rule must preserve its block using the exact landing tick.");
        }
    }

    static <T extends Event> void listen(GameTestHelper helper, Class<T> type, Consumer<T> listener) {
        listen(helper, EventPriority.NORMAL, type, listener);
    }

    private static <T extends Event> void listen(GameTestHelper helper, EventPriority priority, Class<T> type,
            Consumer<T> listener) {
        NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
        onTestFinished(helper, () -> NeoForge.EVENT_BUS.unregister(listener));
    }

    static void onTestFinished(GameTestHelper helper, Runnable cleanup) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override
            public void testStructureLoaded(GameTestInfo info) {}

            @Override
            public void testPassed(GameTestInfo info, GameTestRunner runner) {
                cleanup.run();
            }

            @Override
            public void testFailed(GameTestInfo info, GameTestRunner runner) {
                cleanup.run();
            }

            @Override
            public void testAddedForRerun(GameTestInfo oldInfo, GameTestInfo newInfo, GameTestRunner runner) {
                cleanup.run();
            }
        });
    }

    private static KillerQueenChunkTickets holdLocalChunks(GameTestHelper helper) {
        return helper.testInfo.getListeners().filter(KillerQueenChunkTickets.class::isInstance)
                .map(KillerQueenChunkTickets.class::cast).findFirst().orElseGet(() ->
                        new KillerQueenChunkTickets(helper).hold(
                                Vec3.atCenterOf(helper.absolutePos(new BlockPos(-4, 0, -5))),
                                Vec3.atCenterOf(helper.absolutePos(new BlockPos(12, 0, 6)))));
    }

    private static void setFixtureBlock(GameTestHelper helper, BlockPos pos,
            net.minecraft.world.level.block.state.BlockState state) {
        ServerLevel level = helper.getLevel();
        var previous = level.getBlockState(pos);
        onTestFinished(helper, () -> level.setBlockAndUpdate(pos, previous));
        level.setBlockAndUpdate(pos, state);
    }

    private static ServerPlayer freshLockedKillerQueen(GameTestHelper helper, String name) {
        ServerPlayer player = makeCompatibleMockPlayer(helper, name);
        player.setGameMode(GameType.SURVIVAL);
        StandPower power = setKillerQueen(helper, player, "arrow-policy player");
        power.skipProgression();
        helper.assertTrue(power.isAbilityUnlocked(KillerQueenAddon.TIME_MARK_NAME),
                "skipProgression did not expose the gate test input.");
        BitesTheDustAwakening.enforceStandArrowGate(player);
        helper.assertTrue(!power.isAbilityUnlocked(KillerQueenAddon.TIME_MARK_NAME)
                        && !BitesTheDustAwakening.isUnlocked(player),
                "Ordinary survival must still require its Arrow awakening.");
        return player;
    }

    static ServerPlayer freshKillerQueen(GameTestHelper helper, String name) {
        ServerPlayer player = makeCompatibleMockPlayer(helper, name);
        setKillerQueen(helper, player, "BTD owner");
        return player;
    }

    private static StandPower setKillerQueen(GameTestHelper helper, ServerPlayer player, String role) {
        StandPower power = StandPower.get(player);
        helper.assertTrue(power != null, "The " + role + " has no Stand attachment.");
        if (power == null) {
            throw new IllegalStateException("Missing Stand attachment in GameTest setup");
        }
        power.setStand(KillerQueenAddon.KILLER_QUEEN.get());
        return power;
    }

    private static void useArrow(ServerPlayer player, ItemStack stack, boolean canceled) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        PlayerInteractEvent.RightClickItem event =
                new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND);
        event.setCanceled(canceled);
        KillerQueenEvents.onStandArrowUse(event);
    }

    private static void hitWithArrow(GameTestHelper helper, ServerPlayer target, Cow source, ItemStack stack,
            boolean canceled) {
        StandArrowEntity arrow = new StandArrowEntity(source, helper.getLevel(), stack, null);
        DamageSource damageSource =
                new DamageSource(helper.getLevel().damageSources().genericKill().typeHolder(), arrow, source);
        LivingIncomingDamageEvent event =
                new LivingIncomingDamageEvent(target, new DamageContainer(damageSource, 1.0F));
        event.setCanceled(canceled);
        KillerQueenEvents.onIncomingDamage(event);
        arrow.discard();
    }

    // Mock players join in the test server's Creative mode and with vanilla's 60 ticks of spawn protection, both of
    // which the blast respects
    private static void exposeToTheBlast(ServerPlayer player) {
        player.setGameMode(GameType.SURVIVAL);
        try {
            Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            protection.setInt(player, 0);
        }
        catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("A new player's spawn protection is not reachable", exception);
        }
    }

    private static int spawnProtection(ServerPlayer player) {
        try {
            Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            return protection.getInt(player);
        }
        catch (ReflectiveOperationException exception) {
            return -1;
        }
    }

    // No natural regeneration (food below 18, no saturation) and no starvation in the checks' few ticks
    static void holdHealth(ServerPlayer player, double maxHealth) {
        exposeToTheBlast(player);
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxHealth);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(17);
        player.getFoodData().setSaturation(0.0F);
    }

    private static void disconnect(ServerPlayer player, String reason) {
        if (player != null && player.connection != null) {
            player.connection.disconnect(Component.literal(reason));
        }
    }

    static ServerPlayer makeCompatibleMockPlayer(GameTestHelper helper, String name) {
        return makeCompatibleMockPlayer(helper, UUID.randomUUID(), name);
    }

    private static ServerPlayer makeCompatibleMockPlayer(GameTestHelper helper, UUID uuid, String name) {
        return makeCompatibleMockPlayer(helper, uuid, name, null);
    }

    private static ServerPlayer makeCompatibleMockPlayer(GameTestHelper helper, UUID uuid, String name,
            List<MockPlayerExit> exits) {
        holdLocalChunks(helper);
        GameProfile profile = new GameProfile(uuid, name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player =
                new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        MockPlayerExit exit = new MockPlayerExit(player);
        helper.testInfo.addListener(exit);
        if (exits != null) {
            exits.add(exit);
        }
        return player;
    }

    /**
     * Lets a mock player go once its test passes, fails or times out; the tests' own disconnects stay and only a
     * player still logged in is closed.
     */
    private static final class MockPlayerExit implements GameTestListener {
        private final ServerPlayer player;

        MockPlayerExit(ServerPlayer player) {
            this.player = player;
        }

        private void run() {
            try {
                if (!player.hasDisconnected()) {
                    disconnect(player, "BTD safety GameTest complete");
                }
            } catch (RuntimeException ignored) {
            }
        }

        @Override
        public void testStructureLoaded(GameTestInfo info) {}

        @Override
        public void testPassed(GameTestInfo info, GameTestRunner runner) {
            run();
        }

        @Override
        public void testFailed(GameTestInfo info, GameTestRunner runner) {
            run();
        }

        @Override
        public void testAddedForRerun(GameTestInfo oldInfo, GameTestInfo newInfo, GameTestRunner runner) {
            run();
        }
    }
}
