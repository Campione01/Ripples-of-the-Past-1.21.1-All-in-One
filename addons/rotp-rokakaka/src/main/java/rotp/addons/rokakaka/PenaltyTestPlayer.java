package rotp.addons.rokakaka;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** A survival player outside the login list. The tests advance individual events on the server thread. */
final class PenaltyTestPlayer extends ServerPlayer implements AutoCloseable {
    private final EmbeddedChannel channel;

    PenaltyTestPlayer(GameTestHelper helper) {
        this(helper, CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "StonePatient"), false));
    }

    private PenaltyTestPlayer(GameTestHelper helper, CommonListenerCookie cookie) {
        super(helper.getLevel().getServer(), helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var transport = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(transport);
        NetworkRegistry.configureMockConnection(transport);
        connection = new ServerGamePacketListenerImpl(server, transport, this, cookie) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        setGameMode(GameType.SURVIVAL);
    }

    void finishDrink(Item item) {
        setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        startUsingItem(InteractionHand.MAIN_HAND);
        completeUsingItem();
    }

    void onlineTick() {
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(this));
    }

    void allowDamage() {
        for (int i = 0; i < 60; ++i) tick();
    }

    @Override
    public void close() {
        discard();
        channel.finishAndReleaseAll();
    }
}
