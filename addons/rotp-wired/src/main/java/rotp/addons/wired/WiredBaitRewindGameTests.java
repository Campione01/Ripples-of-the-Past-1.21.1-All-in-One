package rotp.addons.wired;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.image.LooseStacks;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(WiredAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WiredBaitRewindGameTests {
    private WiredBaitRewindGameTests() {}

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_link_at_zero")
    public static void aLinkOpenAtZeroLeavesOnlyTheBaitInTheBag(GameTestHelper helper) {
        new Scene(helper).play(false, false);
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_link_at_mark")
    public static void aLinkOpenAtTheMarkAndClosedSinceReturnsOneBait(GameTestHelper helper) {
        new Scene(helper).play(true, false);
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_pickup_after_mark")
    public static void thePickerKeepsTheBaitThrownAfterTheMark(GameTestHelper helper) {
        new Scene(helper).play(false, true);
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_pickup_at_mark")
    public static void thePickerKeepsTheBaitHeldAtTheMark(GameTestHelper helper) {
        new Scene(helper).play(true, true);
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_owner_stays")
    public static void theOwnerWhoStaysGetsTheReturnedBaitOnlyOnce(GameTestHelper helper) {
        new Scene(helper).playWithOwnerStaying();
    }

    private record Counts(int bag, int witness, int reserved, int elsewhere, int ground, int exit) {}
    private static final Counts IN_BAG = new Counts(1, 0, 0, 0, 0, 1);
    private static final Counts IN_LINK = new Counts(0, 0, 1, 0, 0, 1);
    private static final Counts DROPPED = new Counts(0, 0, 0, 0, 1, 1);
    private static final Counts PICKED_UP = new Counts(0, 1, 0, 0, 0, 1);

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos pot;
        private final AABB square;
        private final List<EmbeddedChannel> channels = new ArrayList<>();
        private final List<UUID> players = new ArrayList<>();
        private ServerPlayer owner, witness;
        private ItemEntity exit;
        private WholeWorldSession mark;
        private Counts after;
        private boolean ownerStays;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            pot = helper.absolutePos(new BlockPos(7, 3, 8));
            ChunkPos center = new ChunkPos(pot);
            square = new AABB(center.getMinBlockX() - 16, level.getMinBuildHeight(), center.getMinBlockZ() - 16,
                    center.getMaxBlockX() + 17, level.getMaxBuildHeight(), center.getMaxBlockZ() + 17);
            helper.testInfo.addListener(this);
        }

        void playWithOwnerStaying() {
            ownerStays = true;
            play(false, false);
        }

        void play(boolean openAtMark, boolean pickup) {
            level.setBlockAndUpdate(pot.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pot, WiredAddon.PLATTER.get().defaultBlockState());
            owner = player("WiredAngler", pot.west(3));
            witness = player("WiredWitness", pot.south(4));
            StandPower power = PowerClass.STAND.attachGet(owner);
            power.setStand(WiredAddon.WIRED.get());
            helper.assertTrue(WiredAddon.WIRED.get().summon(owner, power), "Wired did not summon");
            ItemStack sample = new ItemStack(Items.NETHERITE_HOE);
            sample.setDamageValue(7);
            owner.setItemInHand(InteractionHand.MAIN_HAND, sample);
            Vec3 at = Vec3.atCenterOf(pot.east(5));
            exit = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.NETHERITE_HOE), 0, 0, 0);
            exit.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(exit), "Could not lay the undamaged exit");
            helper.runAfterDelay(2, () -> {
                check("before the throw", IN_BAG);
                if (!openAtMark) openMark();
                helper.runAfterDelay(2, () -> offer(openAtMark, pickup));
            });
        }

        private void offer(boolean openAtMark, boolean pickup) {
            helper.assertTrue(owner.drop(true), "Wired could not throw the bait");
            check("after the throw", DROPPED);
            ItemEntity offer = drops().stream().filter(item -> item.getOwner() == owner).findFirst().orElseThrow();
            offer.setDeltaMovement(Vec3.ZERO);
            helper.runAfterDelay(2, () -> {
                offer.setPos(Vec3.atBottomCenterOf(pot).add(0, 3.0 / 16, 0));
                offer.setDeltaMovement(Vec3.ZERO);
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(offer.isRemoved() && WiredData.of(owner).session().isBait(exit),
                            "The platter did not take the thrown sample and select the other hoe");
                    check("in the link", IN_LINK);
                    if (openAtMark) openMark();
                    if (openAtMark || pickup || ownerStays) {
                        helper.runAfterDelay(2, () -> {
                            WiredAddon.WIRED.get().unsummon(owner, StandPower.get(owner));
                            helper.assertTrue(WiredData.of(owner).exit() == null, "Recall left the link open");
                            if (pickup) helper.runAfterDelay(12, this::pickUpRefund);
                            else helper.runAfterDelay(2, () -> rewind(DROPPED, DROPPED));
                        });
                    } else {
                        rewind(IN_LINK, IN_BAG);
                    }
                });
            });
        }

        private void pickUpRefund() {
            check("before pickup", DROPPED);
            ItemEntity refund = drops().stream().filter(drop -> drop.getItem().getDamageValue() == 7)
                    .findFirst().orElseThrow();
            witness.moveTo(refund.position());
            refund.playerTouch(witness);
            helper.assertTrue(refund.isRemoved(), "The witness could not pick up the returned bait");
            check("after pickup", PICKED_UP);
            helper.runAfterDelay(2, () -> rewind(PICKED_UP, PICKED_UP));
        }

        private void openMark() {
            var result = WorldHistory.openWholeWorld(level.getServer(), WholeWorldRequest.of(WiredAddon.id("test_bait"),
                    null, new WholeWorldRequest.Square(level.dimension(), new ChunkPos(pot), 1)));
            helper.assertTrue(result.opened(), "The square mark was refused: " + result.refusal());
            mark = result.session();
        }

        private void rewind(Counts before, Counts expected) {
            check("before zero", before);
            ItemEntity refund = ownerStays ? drops().stream().filter(drop -> drop.getItem().getDamageValue() == 7)
                    .findFirst().orElseThrow() : null;
            RewindRequest base = RewindRequest.EVERYTHING.leaving(witness.getUUID()).withoutWhatOthersGot();
            RewindRequest request = ownerStays ? base.leaving(owner.getUUID()) : base;
            helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
                var rewind = mark.prepareRewind(request);
                if (rewind.ready() && rewind.run()) after = count(currentOwner());
            }), "The safe point did not take the rewind");
            helper.runAfterDelay(2, () -> {
                ServerPlayer back = currentOwner();
                helper.assertTrue(after != null && (ownerStays ? back == owner : back != owner)
                        && level.getServer().getPlayerList().getPlayer(witness.getUUID()) == witness,
                        ownerStays ? "Both players must stay" : "Only Wired's user must go back");
                Counts later = count(back);
                if (ownerStays) helper.assertTrue(level.getEntity(refund.getUUID()) == refund,
                        "A staying owner's refund must stay on the ground");
                helper.assertTrue(expected.equals(after) && expected.equals(later),
                        "Bait at zero " + after + ", two ticks later " + later + ", expected " + expected);
                helper.succeed();
            });
        }

        private ServerPlayer currentOwner() {
            return level.getServer().getPlayerList().getPlayer(owner.getUUID());
        }

        private void check(String when, Counts expected) {
            Counts actual = count(owner);
            helper.assertTrue(expected.equals(actual), when + ": " + actual + ", expected " + expected);
        }

        private List<ItemEntity> drops() {
            return level.getEntitiesOfClass(ItemEntity.class, square,
                    item -> item.isAlive() && item.getItem().is(Items.NETHERITE_HOE));
        }

        private Counts count(ServerPlayer user) {
            int ground = 0;
            int control = 0;
            for (ItemEntity drop : drops()) {
                ItemStack stack = drop.getItem();
                if (drop.getUUID().equals(exit.getUUID()) && stack.getDamageValue() == 0) control += stack.getCount();
                else ground += stack.getCount();
            }
            return new Counts(user.getInventory().countItem(Items.NETHERITE_HOE),
                    witness.getInventory().countItem(Items.NETHERITE_HOE), reserved(user),
                    elsewhere(user) + elsewhere(witness) + reserved(witness), ground, control);
        }

        private static int elsewhere(ServerPlayer player) {
            return player.getEnderChestInventory().countItem(Items.NETHERITE_HOE) + LooseStacks.of(player).stream()
                    .filter(stack -> stack.is(Items.NETHERITE_HOE)).mapToInt(ItemStack::getCount).sum();
        }

        private static int reserved(ServerPlayer player) {
            ItemStack stack = player.getExistingDataOrNull(WiredAddon.BAIT.get());
            return stack != null && stack.is(Items.NETHERITE_HOE) ? stack.getCount() : 0;
        }

        // History replaces a player through the server list. Adding a player to the level alone misses that path.
        private ServerPlayer player(String name, BlockPos feet) {
            var server = level.getServer();
            GameProfile profile = new GameProfile(UUID.randomUUID(), name);
            ServerPlayer seed = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            channels.add(new EmbeddedChannel(connection));
            seed.connection = new ServerGamePacketListenerImpl(server, connection, seed,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            players.add(profile.getId());
            level.addNewPlayer(seed);
            ServerPlayer player = server.getPlayerList().respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
            player.connection.player = player;
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.teleportTo(level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 0, 0);
            return player;
        }

        private void close() {
            if (mark != null) mark.close();
            var server = level.getServer();
            for (UUID id : players) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) server.getPlayerList().remove(player);
                else if (level.getEntity(id) instanceof ServerPlayer seed) {
                    level.removePlayerImmediately(seed, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
                }
                StandUniqueness.releaseAll(server, id);
                StandHolders.get(server).setHeld(id, null);
            }
            channels.forEach(EmbeddedChannel::finishAndReleaseAll);
            level.setBlockAndUpdate(pot, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pot.below(), Blocks.AIR.defaultBlockState());
            drops().forEach(Entity::discard);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }
}
