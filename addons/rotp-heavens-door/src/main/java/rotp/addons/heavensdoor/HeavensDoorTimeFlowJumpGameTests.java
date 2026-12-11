package rotp.addons.heavensdoor;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingEvent.LivingJumpEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.EntityTimeRates.Channel;
import rotp.core.api.time.TimeFlowFields;

@GameTestHolder(HeavensDoorAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeavensDoorTimeFlowJumpGameTests {
    private HeavensDoorTimeFlowJumpGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void timeFlowBookJumpCapUsesVanillaUnits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "HdTimeFlowJump");
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Connection transport = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(transport);
        try {
            player.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, player,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
            helper.assertTrue(level.addFreshEntity(player), "Fixture: could not add the server player");
            player.setGameMode(GameType.SURVIVAL);

            for (float rate : new float[] { 1.0F, 4.0F, 0.25F }) {
                UUID field = rate == 1.0F ? null : TimeFlowFields.add(level.getServer(),
                        new TimeFlowFields.Field(HeavensDoorAddon.id("gametest_time_flow_book_jump"),
                                TimeFlowFields.Scope.dimension(level.dimension()), rate, entity -> entity == player));
                try {
                    helper.assertTrue(EntityTimeRates.rate(Channel.MOTION, player) == rate,
                            "Fixture: the server player did not receive the x" + rate + " motion rate");

                    helper.assertTrue(player.addEffect(new MobEffectInstance(HeavensDoorAddon.BOOK_EFFECT, 200, 0)),
                            "Fixture: could not apply the open book effect");
                    assertJump(helper, player, 0.42D * rate, 0.1D * rate, "Open book at x" + rate);
                    assertJump(helper, player, 0.05D * rate, 0.05D * rate, "Jump already below the cap at x" + rate);

                    helper.assertTrue(player.addEffect(new MobEffectInstance(HeavensDoorAddon.BOOK_EFFECT, 200, 1)),
                            "Fixture: could not strengthen the book effect");
                    assertJump(helper, player, 0.42D * rate, 0.0D, "Full book restriction at x" + rate);
                    player.removeEffect(HeavensDoorAddon.BOOK_EFFECT);

                    helper.assertTrue(player.addEffect(new MobEffectInstance(HeavensDoorAddon.FORGOT_JUMP, 200)),
                            "Fixture: could not apply Forgot Jump");
                    assertJump(helper, player, 0.42D * rate, 0.0D, "Forgot Jump at x" + rate);
                    player.removeEffect(HeavensDoorAddon.FORGOT_JUMP);
                }
                finally {
                    if (field != null) {
                        TimeFlowFields.remove(level.getServer(), field);
                    }
                }
            }
            helper.succeed();
        }
        finally {
            player.discard();
            channel.finishAndReleaseAll();
        }
    }

    private static void assertJump(GameTestHelper helper, ServerPlayer player, double inputY, double expectedY,
            String scenario) {
        // A jump event carries the velocity already composed by the game's jump path.
        Vec3 incoming = new Vec3(0.24D, inputY, -0.37D);
        player.setDeltaMovement(incoming);
        HeavensDoorEvents.onLivingJump(new LivingJumpEvent(player));
        Vec3 actual = player.getDeltaMovement();
        helper.assertTrue(actual.x == incoming.x && Math.abs(actual.y - expectedY) <= 1.0E-9D
                        && actual.z == incoming.z,
                scenario + " expected " + new Vec3(incoming.x, expectedY, incoming.z) + ", observed " + actual);
    }
}
