package rotp.addons.achtungbaby.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.achtungbaby.AchtungBabyAddon;
import rotp.addons.achtungbaby.stand.AchtungBabyStandType;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.constants.EntityEvents;

/**
 * 1.16 left the user's HUD in Stand mode after a recall, so the Item Invisibility key still worked and its press
 * auto-summoned the Stand and restored the item. The core closes the HUD on the user's own recall; Achtung Baby asks
 * the user's client to keep it, which is the one packet the core's own recall never sends.
 */
@GameTestHolder(AchtungBabyPerfectInvisibilityGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class AchtungBabyRecallHudGameTests {
    private static final String NAMESPACE = AchtungBabyPerfectInvisibilityGameTests.NAMESPACE;

    private AchtungBabyRecallHudGameTests() {}

    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 200)
    public static void theUsersOwnRecallKeepsTheStandHud(GameTestHelper helper) {
        FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ABRecallHud"));
        RecordingConnection connection = new RecordingConnection(user);
        user.setPos(AchtungBabyPerfectInvisibilityGameTests.insideOriginChunk(helper, new Vec3(0.5D, 2.0D, 0.5D), 0.0D));
        helper.getLevel().addNewPlayer(user);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(AchtungBabyAddon.ACHTUNG_BABY.get());
        power.setStamina(power.getMaxStamina());
        AchtungBabyStandType type = AchtungBabyAddon.ACHTUNG_BABY.get();
        try {
            helper.assertTrue(type.summon(user, power), "Setup: the Stand was not summoned");
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null && stand.isAddedToLevel(), "Setup: the Stand is not in the level");
            type.unsummon(user, power);
            helper.assertTrue(stand.getCurStandAction() != null, "Setup: the recall started no unsummon");
            connection.packets.clear();
            helper.succeedWhen(() -> {
                helper.assertTrue(stand.isRemoved(), "The recall has not ended yet");
                try {
                    helper.assertTrue(power.getSummonedStandEntity() == null, "The recall left its Stand summoned");
                    helper.assertTrue(connection.keepHudEvents() == 1,
                            "The user's own recall must keep the Stand HUD with one event; it sent "
                                    + connection.keepHudEvents());
                }
                finally {
                    user.discard();
                }
            });
        }
        catch (RuntimeException | Error error) {
            user.discard();
            throw error;
        }
    }

    private static final class RecordingConnection extends ServerGamePacketListenerImpl {
        final List<Packet<?>> packets = new ArrayList<>();

        RecordingConnection(ServerPlayer player) {
            super(player.getServer(), player.connection.getConnection(), player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        int keepHudEvents() {
            int count = 0;
            for (Packet<?> packet : packets) {
                if (packet instanceof ClientboundEntityEventPacket event && event.getEventId() == EntityEvents.KEEP_STAND_HUD) {
                    count++;
                }
            }
            return count;
        }

        @Override
        public void send(Packet<?> packet) {
            record(packet);
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            record(packet);
        }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundBundlePacket bundle) {
                bundle.subPackets().forEach(this::record);
            }
            else {
                packets.add(packet);
            }
        }
    }
}
