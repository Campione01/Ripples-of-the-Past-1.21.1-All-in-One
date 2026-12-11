package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.CorpsePowerPayload;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.core.adventure.npc.PowerUserMobEntity;
import rotp.core.powersystem.PowerClass;

/**
 * UD-D14: a character mob (the time-erase decoy of King Crimson is one) ticks a fake player every tick, and the
 * connection of that fake player has no channel, so asking it hasChannel threw in the first 20-tick sample and the
 * integrated server went down. A player with no channel is told nothing, but what the server holds for it stays.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpsePowerChannelGameTests {
    private static final int TICKS = 45;

    private TwohCorpsePowerChannelGameTests() {}

    private static boolean withoutD4c(GameTestHelper helper) {
        if (ModList.get().isLoaded("rotp_d4c")) {
            return false;
        }
        helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requireRealityCopyFixture"),
                "UD-D14 needs rotp_d4c in this run");
        helper.succeed();
        return true;
    }

    /** The live crash: the character mob ticks its fake player, as the level does, through three 20-tick samples. */
    @GameTest(template = "empty", batch = "twoh_corpse_power_channel")
    public static void ud14CharacterMobTicksItsFakePlayerThroughCorpsePower(GameTestHelper helper) {
        var mob = new PowerUserMobEntity(helper.getLevel());
        mob.setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        var wrapper = (ServerPlayer) mob.asPlayer();
        helper.assertTrue(wrapper.connection != null && wrapper.connection.getConnection().channel() == null,
                "UD-D14 the fake player of a character mob is expected to have a connection without a channel");
        int[] ticked = {0};
        int[] sampled = {0};
        Consumer<PlayerTickEvent.Post> last = event -> {
            if (event.getEntity() == wrapper) {
                ticked[0]++;
                if (wrapper.tickCount % 20 == 0) {
                    sampled[0]++;
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayerTickEvent.Post.class, last);
        try {
            for (int tick = 1; tick <= TICKS; tick++) {
                mob.tickCount = tick;
                mob.tick();
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(last);
            mob.discard();
        }
        helper.assertValueEqual(ticked[0], TICKS, "UD-D14 player ticks that got past every handler");
        helper.assertValueEqual(sampled[0], 3, "UD-D14 20-tick samples that got past every handler");
        helper.succeed();
    }

    /** A player whose connection is an ordinary listener over no channel: neither asked nor sent to. */
    @GameTest(template = "empty", batch = "twoh_corpse_power_channel")
    public static void ud14PlayerWithoutChannelIsToldNothing(GameTestHelper helper) {
        var told = new ArrayList<Packet<?>>();
        var player = new ChannellessPlayer(helper, told::add);
        helper.assertTrue(player.connection.getConnection().channel() == null,
                "UD-D14 the stand-in player is expected to have no channel");
        CorpsePower.refresh(player);
        CorpsePower.refresh(player);
        helper.assertValueEqual(corpseMessages(told), List.of(), "UD-D14 corpse messages sent to a player without a channel");
        helper.succeed();
    }

    /** What the server knows of the held parts does not depend on there being anyone to tell. */
    @GameTest(template = "empty", batch = "twoh_corpse_power_channel")
    public static void ud14HeldPartsOfPlayerWithoutChannelAreKeptButNotSent(GameTestHelper helper) {
        if (withoutD4c(helper)) {
            return;
        }
        var told = new ArrayList<Packet<?>>();
        var player = new ChannellessPlayer(helper, told::add);
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player), "UD-D14 the player does not hold TWOH");
        var parts = Set.copyOf(CorpsePower.PART_IDS);
        hold(helper, player, parts);
        told.clear();
        CorpsePower.refresh(player);
        helper.assertValueEqual(CorpsePower.partIds(player), parts, "UD-D14 parts the server holds for the player");
        helper.assertValueEqual(corpseMessages(told), List.of(), "UD-D14 corpse messages sent to a player without a channel");
        helper.succeed();
    }

    /** The other side: a player with a live channel is still told the first sample, once. */
    @GameTest(template = "empty", batch = "twoh_corpse_power_channel")
    public static void ud14PlayerWithChannelStillHearsTheFirstSample(GameTestHelper helper) {
        var told = new ArrayList<Packet<?>>();
        var player = new TwohMockPlayer(helper, told::add);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        CorpsePower.refresh(player);
        CorpsePower.refresh(player);
        helper.assertValueEqual(corpseMessages(told), List.of(new CorpsePowerPayload(0, false, 0)),
                "UD-D14 corpse messages sent to a player with a channel");
        helper.succeed();
    }

    private static List<Object> corpseMessages(List<Packet<?>> told) {
        var messages = new ArrayList<Object>();
        for (Packet<?> packet : told) {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && (custom.payload() instanceof CorpsePowerPayload || custom.payload() instanceof CorpseLimitsPayload)) {
                messages.add(custom.payload());
            }
        }
        return messages;
    }

    @SuppressWarnings("unchecked")
    private static void hold(GameTestHelper helper, ServerPlayer player, Set<ResourceLocation> parts) {
        var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "held_saint_corpse");
        var attachment = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
        helper.assertTrue(attachment != null, "UD-D14 the D4C held corpse attachment is unavailable");
        player.setData(attachment, parts);
    }

    private static final class ChannellessPlayer extends ServerPlayer {
        ChannellessPlayer(GameTestHelper helper, Consumer<Packet<?>> recorder) {
            super(helper.getLevel().getServer(), helper.getLevel(),
                    new GameProfile(UUID.randomUUID(), "twoh" + UUID.randomUUID().toString().substring(0, 8)),
                    ClientInformation.createDefault());
            connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    recorder.accept(packet);
                }
            };
            setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        }
    }
}
