package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.CorpsePowerPayload;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

/**
 * US2-D05 (TW-P6): the whole corpse coming together is said on the action bar, also in a world the holder entered with
 * no part; the parts he logs in with stay unsaid (TW-P8). The client says nothing for the first corpse_power it hears
 * after login and a line for every change after it, so what the server sends is what decides: a holder who comes in
 * with no part is told a zero first, one who comes in with the corpse is told the corpse. The client's reading of
 * these values is the client-side contract's.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpseGatheredLineGameTests {
    private static final Set<ResourceLocation> ALL_PARTS = Set.of(
            TwohCorpseLimits.part("ears"), TwohCorpseLimits.part("left_eye"), TwohCorpseLimits.part("head"),
            TwohCorpseLimits.part("heart"), TwohCorpseLimits.part("left_arm"), TwohCorpseLimits.part("right_arm"),
            TwohCorpseLimits.part("legs"), TwohCorpseLimits.part("thorax"), TwohCorpseLimits.part("spine"),
            TwohCorpseLimits.part("right_eye"));
    private static final CorpsePowerPayload NO_PART = new CorpsePowerPayload(0, false, 0);
    private static final CorpsePowerPayload WHOLE_CORPSE = new CorpsePowerPayload(10, true, (1 << 10) - 1);

    private TwohCorpseGatheredLineGameTests() {}

    private static boolean withoutD4c(GameTestHelper helper) {
        if (ModList.get().isLoaded("rotp_d4c")) {
            return false;
        }
        helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requireRealityCopyFixture"),
                "US2-D05 needs rotp_d4c in this run");
        helper.succeed();
        return true;
    }

    /** The live run: a new world, TWOH with no part, then the complete corpse; the line never came. */
    @GameTest(template = "empty", batch = "twoh_corpse_gathered_line", timeoutTicks = 20)
    public static void us2d05WholeCorpseInANewWorldIsSaid(GameTestHelper helper) {
        if (withoutD4c(helper)) {
            return;
        }
        var scene = new Scene(helper);
        scene.sample(20);
        scene.absorb(ALL_PARTS);
        scene.sample(40);
        helper.assertValueEqual(CorpsePower.partIds(scene.player), ALL_PARTS, "US2-D05 parts held after the corpse");
        helper.assertValueEqual(scene.payloads, List.of(NO_PART, WHOLE_CORPSE),
                "US2-D05 corpse_power payloads in a new world");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_corpse_gathered_line", timeoutTicks = 20)
    public static void us2d05PartsBroughtBackAtLoginStayUnsaid(GameTestHelper helper) {
        if (withoutD4c(helper)) {
            return;
        }
        var scene = new Scene(helper);
        scene.absorb(ALL_PARTS);
        scene.sample(20);
        scene.sample(40);
        helper.assertValueEqual(scene.payloads, List.of(WHOLE_CORPSE), "US2-D05 corpse_power payloads at login");
        helper.succeed();
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final List<CorpsePowerPayload> payloads = new ArrayList<>();
        private final TwohMockPlayer player;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof CorpsePowerPayload power) {
                    payloads.add(power);
                }
            });
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player), "US2-D05 the player does not hold TWOH");
        }

        /** The 20-tick sample: D4C publishes the parts held, then TWOH reads them. */
        void sample(int tick) {
            player.tickCount = tick;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        }

        @SuppressWarnings("unchecked")
        void absorb(Set<ResourceLocation> parts) {
            var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
            var attachment = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
            helper.assertTrue(attachment != null, "US2-D05 the D4C absorbed corpse attachment is unavailable");
            player.setData(attachment, parts);
        }
    }
}
