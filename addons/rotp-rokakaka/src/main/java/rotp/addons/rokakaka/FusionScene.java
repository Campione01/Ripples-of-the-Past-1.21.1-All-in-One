package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;

/** Server players with live inventories and damage processing, but no network peer. */
final class FusionScene implements AutoCloseable {
    final GameTestHelper test;
    final ServerLevel level;
    final RokakakaWorldData data;
    private final List<LivingEntity> actors = new ArrayList<>();
    private final List<EmbeddedChannel> channels = new ArrayList<>();
    private final Map<BlockPos, BlockState> floor = new LinkedHashMap<>();
    private final long prefix = UUID.randomUUID().getMostSignificantBits();

    FusionScene(GameTestHelper test) {
        this.test = test;
        level = test.getLevel();
        data = RokakakaWorldData.get(level.getServer());
    }

    ServerPlayer player(int x, int fruits) {
        return player(x, fruits, new UUID(prefix, actors.size() + 1));
    }

    ServerPlayer player(int x, int fruits, UUID id) {
        var profile = new GameProfile(id, "rok_" + id.toString().substring(0, 8) + actors.size());
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        actors.add(player);
        var transport = new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(transport));
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, player,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet) {}

            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        place(player, x);
        level.addNewPlayer(player);
        player.setGameMode(GameType.SURVIVAL);
        try {
            var protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            protection.setInt(player, 0);
        }
        catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not end join protection", error);
        }
        if (fruits > 0) player.setItemInHand(InteractionHand.MAIN_HAND, stack(fruits));
        return player;
    }

    Wolf wolf(ServerPlayer owner, int x) {
        Wolf wolf = EntityType.WOLF.create(level);
        test.assertTrue(wolf != null, "Could not create wolf");
        actors.add(wolf);
        wolf.tame(owner);
        wolf.setNoAi(true);
        place(wolf, x);
        test.assertTrue(level.addFreshEntity(wolf), "Could not add wolf");
        return wolf;
    }

    private void place(LivingEntity actor, int x) {
        BlockPos soil = test.absolutePos(new BlockPos(x, 3, 1));
        floor.computeIfAbsent(soil, level::getBlockState);
        level.setBlockAndUpdate(soil, Plants.bless(Content.block("wall_eyes_soil").defaultBlockState()));
        actor.moveTo(soil.getX() + 0.5, soil.getY() + 1, soil.getZ() + 0.5, 0, 0);
    }

    static ItemStack stack(int count) {
        return new ItemStack(Content.item("new_rokakaka_fruit"), count);
    }

    static int count(ServerPlayer player) {
        return player.getInventory().countItem(Content.item("new_rokakaka_fruit"));
    }

    void queue(ServerPlayer payer, LivingEntity eater) {
        Pairings.enqueue(eater, payer, InteractionHand.MAIN_HAND, payer.getMainHandItem());
    }

    void eat(ServerPlayer player) {
        queue(player, player);
        flush();
    }

    void flush() {
        Pairings.flush(level.getServer());
    }

    void open(ServerPlayer owner) {
        int before = count(owner);
        eat(owner);
        test.assertTrue(Pairings.open(owner) && count(owner) == before - 1, "The player did not pay for one pairing");
    }

    void matched(ServerPlayer survivor, LivingEntity donor) {
        test.assertTrue(survivor.isAlive() && survivor.getHealth() == 24 && survivor.getMaxHealth() == 24
                        && WallEyesFusionState.get(survivor).fused && donor.isDeadOrDying()
                        && !Pairings.open(survivor) && !Pairings.open(donor),
                "The match did not close with one fully healed survivor and one dead donor");
    }

    @Override
    public void close() {
        for (var actor : actors) {
            data.refunds.remove(actor.getUUID());
            data.refundItems.remove(actor.getUUID());
            data.sacrifices.remove(actor.getUUID());
            if (!actor.isRemoved()) actor.discard();
        }
        data.setDirty();
        channels.forEach(EmbeddedChannel::finishAndReleaseAll);
        floor.forEach(level::setBlockAndUpdate);
    }
}
