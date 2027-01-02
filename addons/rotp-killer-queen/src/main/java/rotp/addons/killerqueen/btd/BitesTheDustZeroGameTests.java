package rotp.addons.killerqueen.btd;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.KillerQueenChunkTickets;
import rotp.addons.killerqueen.btd.BitesTheDustService.Phase;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.time.event.RewindStartEvent;

import static rotp.addons.killerqueen.btd.BitesTheDustSafetyGameTests.*;

@GameTestHolder(KillerQueenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BitesTheDustZeroGameTests {
    private static final ResourceLocation ZERO = ResourceLocation.fromNamespaceAndPath("geraddon", "return_to_zero");

    private BitesTheDustZeroGameTests() {}

    static Runnable watch(GameTestHelper helper, ServerPlayer owner, LivingEntity origin) {
        var levels = new ArrayList<ServerLevel>();
        listen(helper, RewindStartEvent.class, event -> {
            if (event.getRewinder() != owner) return;
            levels.add(event.getLevel());
            helper.assertTrue(event.getSource().equals(BitesTheDustService.SOURCE)
                    && event.getRegion().contains(origin.position())
                    && (event.getLevel() == origin.level() ? origin.position().equals(event.getOrigin()) : event.getOrigin() == null)
                    && !WorldHistory.atSafePoint(owner.server), "Wrong beginning of Bites the Dust");
        });
        return () -> {
            Set<ServerLevel> expected = new HashSet<>();
            owner.server.getAllLevels().forEach(expected::add);
            helper.assertTrue(expected.size() == levels.size() && levels.containsAll(expected),
                    "Expected one announcement per level: " + levels);
        };
    }

    @GameTest(template = "empty", batch = "btdZeroLodged", timeoutTicks = 320)
    public static void zeroLeavesTheBombQuietUntilThreeNewHits(GameTestHelper helper) {
        new Scene(helper).play(false, false);
    }

    @GameTest(template = "empty", batch = "btdZeroHeld", timeoutTicks = 280)
    public static void zeroDuringTheHoldTakesTheHeldDeathBack(GameTestHelper helper) {
        new Scene(helper).play(false, true);
    }

    static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final UUID queen, guest, holder, host;
        UUID zeroer;
        final BlockPos chest;
        final AABB region;
        HistorySession bomb;
        WholeWorldSession mark;
        int starts, landings;
        boolean zeroed;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            BlockPos near = helper.absolutePos(new BlockPos(10, 1, 4));
            ChunkPos edge = new ChunkPos(near);
            chest = new BlockPos(edge.getMaxBlockX(), near.getY(), near.getZ());
            region = new AABB(chest.getX() - 79, level.getMinBuildHeight(), edge.getMinBlockZ() - 32,
                    chest.getX() + 1, level.getMaxBuildHeight(), edge.getMaxBlockZ() + 33);
            ServerPlayer owner = freshKillerQueen(helper, "kqZeroOwner");
            ServerPlayer trigger = makeCompatibleMockPlayer(helper, "kqZeroGuest");
            ServerPlayer user = makeCompatibleMockPlayer(helper, "kqZeroUser");
            queen = owner.getUUID();
            guest = trigger.getUUID();
            holder = user.getUUID();
            zeroer = holder;
            Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
            cow.setNoGravity(true);
            host = cow.getUUID();
            for (ServerPlayer player : List.of(owner, trigger, user)) {
                Vec3 at = cow.position().add(player == owner ? -2 : player == trigger ? 5 : -5, 0, 0);
                player.teleportTo(at.x, at.y, at.z);
                level.getChunkSource().move(player);
            }
            holdHealth(trigger, 20);
            listen(helper, RewindStartEvent.class, event -> {
                if (!event.getSource().equals(BitesTheDustService.SOURCE) || event.getLevel() != level) return;
                helper.assertTrue(event.getRewinder() == player(queen) && player(guest).position().equals(event.getOrigin())
                        && BitesTheDustService.phase(player(queen)) == Phase.LODGED, "The hit has already fired");
                if (++starts != 1) return;
                var square = new WholeWorldRequest.Square(level.dimension(), new ChunkPos(edge.x - 2, edge.z), 2);
                var opened = WorldHistory.openWholeWorld(level.getServer(), WholeWorldRequest.of(ZERO, zeroer, square).surviveRewinds());
                helper.assertTrue(opened.opened(), "No mark at the third hit: " + opened.refusal());
                mark = opened.session();
            });
            listen(helper, RewindAppliedEvent.class, event -> {
                if (event.getSource().equals(BitesTheDustService.SOURCE) && event.getLevel() == level) landings++;
            });
            onTestFinished(helper, () -> {
                if (mark != null) mark.close();
                if (player(queen) != null) BitesTheDustService.removeVictim(player(queen));
                if (level.getEntity(host) != null) level.getEntity(host).discard();
            });
        }

        ServerPlayer player(UUID id) {
            return level.getServer().getPlayerList().getPlayer(id);
        }

        void arm() {
            helper.assertTrue(BitesTheDustService.armBitesTheDust(player(queen), host,
                    level.getGameTime(), level.dimension().location()), "The lodge was refused");
            bomb = BitesTheDustService.sessionOf(player(queen));
        }

        void apples() {
            zeroer = guest;
            holdHealth(player(guest), 200);
            ServerPlayer bystander = player(holder);
            holdHealth(bystander, 20);
            bystander.getFoodData().setFoodLevel(6);
            bystander.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 8));
            // A mock connection doesn't run the player's tick to finish eating.
            helper.onEachTick(() -> {
                ServerPlayer now = player(holder);
                if (now != null) now.doTick();
            });
            Runnable eat = () -> player(holder).startUsingItem(InteractionHand.MAIN_HAND);
            helper.startSequence().thenExecuteAfter(4, this::arm)
                    .thenExecuteAfter(8, eat).thenExecuteAfter(35, eat).thenExecuteAfter(35, eat)
                    .thenExecuteAfter(35, () -> {
                        countApples(5);
                        hitThreeTimes();
                    })
                    .thenExecuteAfter(BitesTheDustService.TRIGGER_DELAY_TICKS + BitesTheDustService.DETONATION_HOLD_TICKS + 4, () -> {
                        var fate = BitesTheDustService.fateForTests(level.getServer(), queen);
                        helper.assertTrue(landings == 1 && fate != null && fate.running(), "No fate for the run");
                        helper.assertValueEqual(fate.ledger().nodes().stream().filter(node -> holder.equals(node.subject())
                                && FateKinds.ITEMS_USED.equals(node.kind())).mapToInt(node -> node.payload().getInt("Count")).sum(),
                                3, "Apples owed in the crossed run");
                        countApples(8);
                    })
                    .thenExecuteAfter(23, this::zero)
                    .thenExecuteAfter(1, () -> {
                        helper.assertTrue(zeroed, "The trigger's own zero did not land");
                        countApples(5);
                    })
                    .thenExecuteAfter(220, () -> {
                        countApples(5);
                        helper.assertTrue(landings == 1 && BitesTheDustService.phase(player(queen)) == Phase.LODGED
                                && BitesTheDustService.fateForTests(level.getServer(), queen) == null, "The crossed fate survived");
                    }).thenSucceed();
        }

        void countApples(int expected) {
            helper.assertValueEqual(player(holder).getInventory().countItem(Items.APPLE), expected, "The bystander's apples");
        }

        void play(boolean items, boolean duringHold) {
            if (items) fill();
            var sequence = helper.startSequence()
                    .thenExecuteAfter(4, () -> {
                        arm();
                        if (items) count(0);
                    })
                    .thenExecuteAfter(3, () -> { if (items) move(); })
                    .thenExecuteAfter(3, () -> {
                        if (items) count(1);
                        hitThreeTimes();
                    })
                    .thenExecuteAfter(4, () -> {
                        helper.assertTrue(mark != null && mark.state() == HistorySession.State.OPEN
                                && mark.markGameTime() > bomb.markGameTime(), "No later mark");
                        if (items) move();
                    })
                    .thenExecuteAfter(BitesTheDustService.TRIGGER_DELAY_TICKS, () -> {
                        helper.assertTrue(BitesTheDustService.phase(player(queen)) == Phase.HOLD_DETONATION
                                && BitesTheDustService.isHeldDead(player(guest)), "The blast did not hold its victim");
                        if (items) count(2);
                    });
            if (!duringHold) {
                sequence.thenExecuteAfter(BitesTheDustService.DETONATION_HOLD_TICKS, () -> {
                    helper.assertTrue(landings == 1 && BitesTheDustService.loops(player(queen)) == 1
                            && mark.state() == HistorySession.State.OPEN && BitesTheDustService.fateForTests(level.getServer(), queen) != null,
                            "The bomb did not land with its fate and the other mark");
                    if (items) count(0);
                }).thenExecuteAfter(23, () -> { if (items) move(); })
                        .thenExecuteAfter(3, () -> { if (items) move(); })
                        .thenExecuteAfter(3, () -> {
                            // Fate replayed the two earlier drops as well as the player's two new throws.
                            if (items) count(List.of(4, 6, 1, 7, 18));
                        });
            }
            sequence.thenExecute(this::zero)
                    .thenExecuteAfter(1, () -> {
                        quiet(duringHold);
                        if (items) count(1);
                    });
            if (!items) {
                sequence.thenExecuteAfter(100, () -> {
                    quiet(duringHold);
                    hitThreeTimes();
                    helper.assertTrue(starts == 2, "The new trigger did not announce itself");
                });
                if (duringHold) {
                    // Mandom reaches the second trigger in the same safe point, ahead of the landing.
                    sequence.thenWaitUntil(() -> {
                        var run = BitesTheDustService.run(player(queen));
                        helper.assertTrue(run.phase == Phase.HOLD_DETONATION
                                && run.holdAge == BitesTheDustService.DETONATION_HOLD_TICKS - 1, "Waiting for the last hold tick");
                    }).thenExecute(() -> helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
                        var run = BitesTheDustService.run(player(queen));
                        if (run.phase == Phase.LODGED && guest.equals(run.pendingTrigger())) {
                            RewindAppliedEvent.post(player(holder), level, level.getGameTime() - 120, region,
                                    ResourceLocation.fromNamespaceAndPath("rotp_mandom", "time_rewind"), Set.of());
                        }
                    }), "Mandom could not queue its rewind")).thenExecuteAfter(1, () ->
                            helper.assertTrue(landings == 0 && bomb.state() == HistorySession.State.CLOSED
                                    && BitesTheDustService.run(player(queen)) == null, "The queued bomb survived Mandom"));
                }
            }
            sequence.thenSucceed();
        }

        void hitThreeTimes() {
            var body = level.getEntity(host);
            for (int i = 0; i < 3; i++) {
                helper.assertTrue(BitesTheDustService.phase(player(queen)) == Phase.LODGED, "An early hit set it off");
                player(guest).attack(body);
            }
            helper.assertTrue(guest.equals(BitesTheDustService.pendingTriggerForTests(level.getServer(), queen)),
                    "Three blows did not set the bomb off");
        }

        void zero() {
            helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
                var rewind = mark.prepareRewind(RewindRequest.by(zeroer).leaving(zeroer)
                        .respectingTimeImmunities().withoutWhatOthersGot());
                if (rewind.ready() && rewind.run()) {
                    RewindAppliedEvent.post(player(zeroer), level, mark.markGameTime(), region, ZERO, rewind.request().untouched());
                    zeroed = true;
                }
            }), "The zero could not be queued");
        }

        void quiet(boolean duringHold) {
            var owner = player(queen);
            var guestNow = player(guest);
            var state = KillerQueenAddon.state(owner);
            var binding = BitesTheDustVictimIndex.get(level.getServer()).bindingForOwner(queen);
            helper.assertTrue(zeroed && starts == 1 && landings == (duringHold ? 0 : 1)
                    && bomb.state() == HistorySession.State.OPEN && BitesTheDustService.sessionOf(owner) == bomb
                    && BitesTheDustService.phase(owner) == Phase.LODGED && BitesTheDustService.loops(owner) == 0
                    && host.equals(BitesTheDustService.hostOf(owner)) && host.equals(state.bitesTheDustVictimUuid())
                    && bomb.id().equals(state.bitesTheDustMarkerEpoch()) && binding != null
                    && host.equals(binding.victimUuid()) && bomb.id().equals(binding.markerEpoch()),
                    "Lost the lodge or retained a loop: " + BitesTheDustService.phase(owner) + ", " + landings);
            if (!duringHold) {
                helper.assertTrue(BitesTheDustService.run(owner).recordingLead == mark.markGameTime() - bomb.markGameTime(),
                        "Later events would replay too early after the next blast");
            }
            helper.assertTrue(guestNow.isAlive() && guestNow.getHealth() == 20 && !guestNow.isInvisible()
                    && !BitesTheDustService.isHeldDead(guestNow) && !BitesTheDustService.isHeldStill(level.getServer())
                    && !KillerQueenAddon.state(guestNow).hasBitesTheDustTrigger()
                    && BitesTheDustService.fateForTests(level.getServer(), queen) == null,
                    "The crossed blast still holds or harms the guest");
        }

        void fill() {
            new KillerQueenChunkTickets(helper).hold(chest.getCenter(), chest.east().getCenter());
            var before = level.getBlockState(chest);
            var outside = level.getBlockState(chest.east());
            onTestFinished(helper, () -> {
                level.removeBlockEntity(chest.east());
                level.removeBlockEntity(chest);
                level.setBlockAndUpdate(chest.east(), outside);
                level.setBlockAndUpdate(chest, before);
                loose().forEach(ItemEntity::discard);
            });
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            level.setBlockAndUpdate(chest.east(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.WEST));
            ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 2));
            hopper().setItem(0, new ItemStack(Items.DIAMOND, 8));
            hopper().setCooldown(1_000);
            player(guest).getInventory().setItem(8, new ItemStack(Items.DIAMOND, 8));
            for (int i = 0; i < 3; i++) drop();
        }

        HopperBlockEntity hopper() {
            return (HopperBlockEntity) level.getBlockEntity(chest.east());
        }

        List<ItemEntity> loose() {
            return level.getEntitiesOfClass(ItemEntity.class, region, item -> item.getItem().is(Items.DIAMOND));
        }

        void drop() {
            ServerPlayer who = player(guest);
            who.inventoryMenu.clicked(44, 0, ClickType.THROW, who);
            for (ItemEntity item : loose()) {
                item.setNeverPickUp();
                item.setNoGravity(true);
                item.setDeltaMovement(Vec3.ZERO);
            }
        }

        void move() {
            drop();
            hopper().setCooldown(0);
            helper.runAfterDelay(2, () -> hopper().setCooldown(1_000));
        }

        void count(int moved) {
            count(List.of(2 + moved, 8 - moved, 5 - moved, 3 + moved, 18));
        }

        void count(List<Integer> expected) {
            hopper().setCooldown(1_000);
            int stored = ((Container) level.getBlockEntity(chest)).countItem(Items.DIAMOND);
            int carried = hopper().countItem(Items.DIAMOND);
            int bag = List.of(guest, queen, holder).stream().mapToInt(id -> player(id).getInventory().countItem(Items.DIAMOND)).sum();
            int ground = loose().stream().mapToInt(item -> item.getItem().getCount()).sum();
            helper.assertValueEqual(List.of(stored, carried, bag, ground, stored + carried + bag + ground),
                    expected, "Chest, hopper, bags, ground and total");
        }
    }
}
