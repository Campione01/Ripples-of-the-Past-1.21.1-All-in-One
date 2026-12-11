package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteZoneStopPayload;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWorldRuleWireGameTests {
    private TwohWorldRuleWireGameTests() {}

    @GameTest(template = "empty", batch = "twoh_world_rule_wire")
    public static void worldStopRequiresTheLivePageNonceAndClearsTheOwnersHeldRule(GameTestHelper helper) {
        List<OverwritePagePayload> opens = new ArrayList<>();
        List<OverwritePageUpdatePayload> updates = new ArrayList<>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof OverwritePagePayload page) {
                    opens.add(page);
                } else if (custom.payload() instanceof OverwritePageUpdatePayload update) {
                    updates.add(update);
                }
            }
        });
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(type);
        helper.assertTrue(type.summon(owner, power), "The world-rule wire fixture could not summon TWOH");
        TwohSoulEnergy.set(owner, 5000);
        var world = helper.getLevel();
        var request = new TwohWorldRules.Request(TheWorldOverHeavenAddon.id("no_teleport"), "", Scope.AREA, Form.HELD, 16);
        var cast = TwohWorldRules.cast(owner, request);
        helper.assertTrue(cast.success() && cast.zone() != null, "The world-rule wire fixture could not open its zone: " + cast);
        var zone = cast.zone();
        try {
            var runtime = new TwohOverwriteRuntime();
            helper.assertTrue(runtime.openPage(owner), "Could not open a page for the maintained rule");
            var page = opens.getLast();
            helper.assertValueEqual(page.world().catalogRevision(), WorldRuleViews.payload(world).catalogRevision(),
                    "Page and standalone world zones must use the same catalogue revision");
            helper.assertTrue(page.world().zones().stream().anyMatch(row -> row.id() == zone.id()),
                    "The live page did not include its maintained world rule");
            var forged = new OverwriteZoneStopPayload(SessionNonce.from(UUID.randomUUID()), zone.id());
            helper.assertTrue(!TwohOverwriteRuntime.stopWorldRule(owner, forged) && updates.isEmpty(),
                    "Stopping a world rule accepted an invalid page nonce");
            var valid = new OverwriteZoneStopPayload(page.nonce(), zone.id());
            helper.assertTrue(TwohOverwriteRuntime.stopWorldRule(owner, valid) && updates.size() == 1
                            && updates.getFirst().world().zones().stream().noneMatch(row -> row.id() == zone.id()),
                    "Stopping a world rule did not synchronize the updated active page");
            helper.assertValueEqual(updates.getFirst().world().catalogRevision(), page.world().catalogRevision(),
                    "Removing a zone must preserve the catalogue revision");
        } finally {
            TwohWorldRules.remove(world.getServer(), zone.id());
        }
        helper.succeed();
    }
}
