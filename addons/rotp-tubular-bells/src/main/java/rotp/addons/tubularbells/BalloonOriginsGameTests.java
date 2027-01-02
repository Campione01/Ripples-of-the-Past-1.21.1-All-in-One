package rotp.addons.tubularbells;

import static rotp.addons.tubularbells.TubularBellsAddon.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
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
import net.minecraft.world.item.Item;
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
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.image.LooseStacks;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class BalloonOriginsGameTests implements GameTestListener {
    private final GameTestHelper h;
    private final ServerLevel level;
    private final List<UUID> players = new ArrayList<>();
    private final List<EmbeddedChannel> channels = new ArrayList<>();
    private final ServerPlayer maker;
    private final ServerPlayer taker;
    private final Item metal;
    private final AABB area;
    private WholeWorldSession mark;
    private RewindTransaction rewind;
    private List<Integer> afterZero;

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID, batch = MOD_ID + "_dog_origin")
    public static void aPuncturedDogsNuggetStaysWithThePicker(GameTestHelper h) {
        new BalloonOriginsGameTests(h, Items.IRON_NUGGET).play(BalloonForm.DOG, 1, false);
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID, batch = MOD_ID + "_swans_origin")
    public static void theSecondSwanReturnsTheOnlyIngotToThePicker(GameTestHelper h) {
        new BalloonOriginsGameTests(h, Items.IRON_INGOT).play(BalloonForm.SWAN, 2, false);
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID, batch = MOD_ID + "_snapped_swan_origin")
    public static void thePickerKeepsTheIngotAfterTheFirstSwanSnaps(GameTestHelper h) {
        new BalloonOriginsGameTests(h, Items.IRON_INGOT).play(BalloonForm.SWAN, 2, true);
    }

    private BalloonOriginsGameTests(GameTestHelper h, Item metal) {
        this.h = h;
        this.level = h.getLevel();
        this.metal = metal;
        h.testInfo.addListener(this);
        for (int x = 1; x <= 7; x++) {
            for (int z = 2; z <= 9; z++) h.setBlock(x, 1, z, Blocks.STONE);
        }
        maker = player("bell-maker", 4.5);
        taker = player("bell-picker", 6.5);
        ChunkPos center = maker.chunkPosition();
        area = new AABB(center.getMinBlockX() - 16, level.getMinBuildHeight(), center.getMinBlockZ() - 16,
                center.getMaxBlockX() + 17, level.getMaxBuildHeight(), center.getMaxBlockZ() + 17);
        StandPower power = PowerClass.STAND.attachGet(maker);
        power.setStand(STAND.get());
        power.setStamina(power.getMaxStamina());
        h.assertTrue(STAND.get().summon(maker, power), "The maker could not summon Tubular Bells");
        maker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(metal));
    }

    private void play(BalloonForm form, int count, boolean snapFirst) {
        check("at the mark", 1, 0, 0, 0);
        var square = new WholeWorldRequest.Square(level.dimension(), maker.chunkPosition(), 1);
        var opened = WorldHistory.openWholeWorld(level.getServer(),
                WholeWorldRequest.of(id("balloon_origin"), taker.getUUID(), square));
        h.assertTrue(opened.opened(), "Mark refused " + opened.refusal());
        mark = opened.session();
        h.runAfterDelay(2, () -> {
            h.assertTrue(mark.playersReached().containsAll(players), "The mark missed one of the players");
            var move = form == BalloonForm.DOG ? DOG : SWANS;
            StandPower.get(maker).getAbility(move.getPath()).onKeyPress(level, maker, null, InputMethod.CLICK,
                    0, BufferingState.clickOnly());
            h.assertTrue(BellActions.inflating(maker), "The breath did not start");
        });
        h.runAfterDelay(14, () -> {
            check("after the breath", 0, 0, 0, count);
            var balloons = BellState.active(maker).stream().sorted(Comparator.comparingInt(Entity::getId)).toList();
            h.assertTrue(balloons.size() == count && balloons.stream().allMatch(b -> b.form() == form
                    && b.material().is(metal) && b.material().getCount() == 1), "Wrong flock or metal");
            if (snapFirst) {
                var first = balloons.getFirst();
                first.snap(maker);
                h.assertTrue(first.reverting(), "The maker could not snap the first swan");
                h.runAfterDelay(10, () -> {
                    h.assertTrue(first.isRemoved(), "The snapped swan was still present");
                    check("after the first swan snapped", 0, 0, 0, 1);
                    puncture(balloons.getLast());
                });
                return;
            }
            // Puncture the later arrival first. Only that one may pay, and the two must not end in the same tick.
            puncture(balloons.getLast());
            if (count == 2) h.runAfterDelay(7, () -> {
                check("after the second swan fell", 0, 0, 1, 1);
                puncture(balloons.getFirst());
            });
        });
        int pickupTick = snapFirst ? 42 : 32;
        h.runAfterDelay(pickupTick, () -> {
            check("before pickup", 0, 0, 1, 0);
            ItemEntity dropped = drops().getFirst();
            taker.moveTo(dropped.position());
            dropped.playerTouch(taker);
            h.assertTrue(dropped.isRemoved(), "The picker did not take the metal");
        });
        h.runAfterDelay(pickupTick + 2, () -> {
            check("before zero", 0, 1, 0, 0);
            h.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
                rewind = mark.prepareRewind(RewindRequest.EVERYTHING.leaving(taker.getUUID()).withoutWhatOthersGot());
                if (rewind.ready() && rewind.run()) afterZero = counts();
            }), "Could not queue the rewind");
        });
        h.runAfterDelay(pickupTick + 4, () -> {
            h.assertTrue(afterZero != null && rewind.summary().playersRestored() == 1,
                    "Only the maker must go back, rewind " + (rewind == null ? "missing" : rewind.status()));
            var later = counts();
            check("after zero", afterZero, 0, 1, 0, 0);
            check("two ticks later", later, 0, 1, 0, 0);
            h.succeed();
        });
    }

    private void puncture(BalloonEntity balloon) {
        var server = level.getServer();
        boolean pvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            h.assertTrue(balloon.hurt(taker.damageSources().playerAttack(taker), 5) && balloon.reverting(),
                    "The picker could not puncture the balloon");
        } finally {
            server.setPvpAllowed(pvp);
        }
    }

    private List<ItemEntity> drops() {
        return level.getEntitiesOfClass(ItemEntity.class, area, e -> e.isAlive() && e.getItem().is(metal));
    }

    private int elsewhere(ServerPlayer player) {
        return player.getEnderChestInventory().countItem(metal) + LooseStacks.of(player).stream()
                .filter(stack -> stack.is(metal)).mapToInt(ItemStack::getCount).sum();
    }

    private List<Integer> counts() {
        var online = level.getServer().getPlayerList();
        ServerPlayer owner = online.getPlayer(maker.getUUID());
        if (owner == null || online.getPlayer(taker.getUUID()) != taker) return List.of();
        return List.of(owner.getInventory().countItem(metal), taker.getInventory().countItem(metal),
                drops().stream().mapToInt(e -> e.getItem().getCount()).sum(),
                level.getEntitiesOfClass(BalloonEntity.class, area, Entity::isAlive).size(),
                BellState.reserved(owner).size(), elsewhere(owner), elsewhere(taker));
    }

    private void check(String when, int source, int kept, int ground, int balloons) {
        check(when, counts(), source, kept, ground, balloons);
    }

    private void check(String when, List<Integer> actual, int source, int kept, int ground, int balloons) {
        h.assertTrue(!actual.isEmpty(), "Missing player " + when);
        h.assertTrue(actual.equals(List.of(source, kept, ground, balloons, balloons, 0, 0)),
                metal + " " + when + " maker, picker, ground, balloons, reservations, other stacks " + actual);
    }

    // A real player list entry is needed for the rewind. The channel has no client for mod payloads.
    private ServerPlayer player(String name, double z) {
        var server = level.getServer();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var seed = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        seed.connection = new ServerGamePacketListenerImpl(server, connection, seed,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener callback) {}
        };
        level.addNewPlayer(seed);
        players.add(profile.getId());
        ServerPlayer player = server.getPlayerList().respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
        player.connection.player = player;
        Vec3 pos = h.absoluteVec(new Vec3(4.5, 2, z));
        player.teleportTo(level, pos.x, pos.y, pos.z, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        return player;
    }

    private void cleanUp() {
        if (mark != null) mark.close();
        var server = level.getServer();
        for (UUID id : players) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                BellState.active(player).forEach(Entity::discard);
                server.getPlayerList().remove(player);
            }
            StandUniqueness.releaseAll(server, id);
            StandHolders.get(server).setHeld(id, null);
        }
        players.clear();
        channels.forEach(EmbeddedChannel::finishAndReleaseAll);
        channels.clear();
    }

    @Override
    public void testStructureLoaded(GameTestInfo test) {}

    @Override
    public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }

    @Override
    public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }

    @Override
    public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { cleanUp(); }
}
