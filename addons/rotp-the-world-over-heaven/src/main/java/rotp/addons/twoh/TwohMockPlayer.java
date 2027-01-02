package rotp.addons.twoh;

import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.powersystem.standpower.StandPower;

public final class TwohMockPlayer extends ServerPlayer implements GameTestListener {
    private final EmbeddedChannel channel;

    public TwohMockPlayer(GameTestHelper helper) {
        this(helper, packet -> {});
    }

    TwohMockPlayer(GameTestHelper helper, Consumer<Packet<?>> recorder) {
        this(helper, new GameProfile(UUID.randomUUID(), "twoh" + UUID.randomUUID().toString().substring(0, 8)), recorder);
    }

    private TwohMockPlayer(GameTestHelper helper, GameProfile profile, Consumer<Packet<?>> recorder) {
        super(helper.getLevel().getServer(), helper.getLevel(), profile, ClientInformation.createDefault());
        var transport = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(transport);
        connection = new ServerGamePacketListenerImpl(server, transport, this,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                recorder.accept(packet);
            }
        };
        setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        TwohTestIsolation.of(helper).guard(this);
        helper.testInfo.addListener(this);
    }

    /**
     * Gives a fake player a connection on a channel, released when the test ends. A FakePlayer's own handler has no
     * channel, and a login or a dimension change reaches mods that ask the connection for theirs (D4C's corpse sync).
     */
    public static void connect(GameTestHelper helper, ServerPlayer player) {
        var transport = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(transport);
        player.connection = new ServerGamePacketListenerImpl(player.server, transport, player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { channel.finishAndReleaseAll(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { channel.finishAndReleaseAll(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }

    /** Lets anybody have this many parts of the Saint's Corpse, until D4C counts him again; no D4C, no parts. */
    @SuppressWarnings("unchecked")
    public static void holdParts(LivingEntity body, int count) {
        var id = ResourceLocation.fromNamespaceAndPath("rotp_d4c",
                body instanceof ServerPlayer ? "held_saint_corpse" : "absorbed_saint_corpse");
        var publication = (AttachmentType<Set<ResourceLocation>>) Objects.requireNonNull(
                NeoForgeRegistries.ATTACHMENT_TYPES.get(id), "This test needs D4C");
        body.setData(publication, Set.copyOf(CorpsePower.PART_IDS.subList(0, count)));
    }

    /** Puts D4C's items of these parts into the bag, one a slot from this slot on, and lets D4C count them. */
    public static void carry(ServerPlayer player, int firstSlot, Collection<ResourceLocation> parts) {
        int slot = firstSlot;
        for (var part : parts) {
            player.getInventory().setItem(slot++, new ItemStack(BuiltInRegistries.ITEM.getOptional(part).orElseThrow()));
        }
        int tick = player.tickCount;
        player.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        player.tickCount = tick;
    }

    private void close() {
        TwohOverwriteRuntime.clear(this);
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
