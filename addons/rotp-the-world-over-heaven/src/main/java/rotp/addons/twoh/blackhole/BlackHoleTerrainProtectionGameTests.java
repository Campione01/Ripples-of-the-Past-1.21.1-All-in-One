package rotp.addons.twoh.blackhole;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.api.EraseProbe;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleTerrainProtectionGameTests {
    private BlackHoleTerrainProtectionGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleTerrainProtection")
    public static void permissionOnlyStillPostsMarkedBlackHoleBreakVeto(GameTestHelper helper) {
        var level = helper.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "twoh-hole-veto");
        var owner = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        var transport = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(transport);
        owner.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, owner,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        owner.setPos(helper.absoluteVec(new Vec3(0.5, 1, 0.5)));

        Vec3 centre = helper.absoluteVec(new Vec3(1.5, 5.5, 1.5));
        BlockPos pos = BlockPos.containing(centre).east();
        var original = level.getBlockState(pos);
        var probeMode = TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        int[] probes = {0};
        Consumer<BlockEvent.BreakEvent> veto = event -> {
            if (event.getPlayer() == owner && event.getPos().equals(pos)) {
                helper.assertTrue(EraseProbe.isProbing(), "Black hole BreakEvent lacked the probe marker");
                probes[0]++;
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            power.setStand(type);
            helper.assertTrue(type.summon(owner, power), "Could not summon TWOH");
            TwohSoulEnergy.set(owner, 2_000);
            var refusal = BlackHoleRuntime.open(owner, power.getSummonedStandEntity(),
                    new BlackHoleAim.Target(centre, true, 40), 23);
            helper.assertTrue(refusal == null, "Could not open the black hole: " + refusal);
            var state = BlackHoleRuntime.find(owner);
            helper.assertTrue(state != null, "Opened black hole was not accessible");
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            TwohConfig.ERASE_PROTECTION_PROBE.set(EraseProbe.Mode.PERMISSION_ONLY);
            BlackHoleRuntime.applyEffects(state);
            helper.assertTrue(probes[0] == 1, "Expected one marked terrain break probe in PERMISSION_ONLY");
            helper.assertTrue(level.getBlockState(pos).is(Blocks.STONE), "Break veto did not preserve the target");
            helper.assertTrue(!EraseProbe.isProbing(), "Break probe marker leaked past the permission check");
        }
        finally {
            TwohConfig.ERASE_PROTECTION_PROBE.set(probeMode);
            NeoForge.EVENT_BUS.unregister(veto);
            level.getEntitiesOfClass(BlackHoleEntity.class, AABB.ofSize(centre, 2, 2, 2),
                    hole -> hole.ownerId() == owner.getId()).forEach(BlackHoleRuntime::zero);
            level.setBlockAndUpdate(pos, original);
            if (power.isSummoned()) {
                type.forceUnsummon(owner, power);
            }
            owner.discard();
            channel.finishAndReleaseAll();
        }
        helper.succeed();
    }
}
