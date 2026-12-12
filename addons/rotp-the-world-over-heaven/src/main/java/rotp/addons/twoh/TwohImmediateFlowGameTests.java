package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.RuleForm;
import rotp.addons.twoh.net.OverwriteWire.RuleScope;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.OverwriteWire.WorldOrder;
import rotp.addons.twoh.net.OverwriteWire.WorldRuleDefinition;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TimeFlowSpec.Thought;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.addons.twoh.worldrules.WorldRuleZone;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohImmediateFlowGameTests {
    private static final long SOULS = 100_000;

    private TwohImmediateFlowGameTests() {}

    /** Owner decision 10: a pinned world rule stays on the hold; tapping X only says so. */
    @GameTest(template = "empty", batch = "twoh_immediate_flow")
    public static void xTapLeavesTheWaitingWorldRuleForTheHold(GameTestHelper helper) {
        var fixture = new Fixture(helper);
        var player = fixture.player;
        var id = TheWorldOverHeavenAddon.id("no_teleport");
        var definitions = WorldRuleViews.definitions();
        int index = definitions.stream().map(WorldRuleDefinition::id).toList().indexOf(id);
        helper.assertTrue(index >= 0, "The fixture world rule is missing from the book");
        var selection = new WorldOrder(index, -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 16);
        var order = TwohWorldRuleOrder.fromWire(definitions, selection);
        helper.assertTrue(order != null, "The fixture world rule selection is invalid");
        var quote = order.preview(player);
        helper.assertTrue(quote.status() == Code.OK && quote.openingSouls() > 0, "The fixture world rule is not writable");
        var operation = new Operation(-1, TargetMode.WORLD, 0, -1, -1, false, null, -1);
        fixture.send(new Arm(fixture.nonce, new TargetRef(TargetKind.WORLD, -1), operation, -1, List.of(), null, selection));
        helper.assertTrue(ownedRules(player).isEmpty() && TwohSoulEnergy.get(player) == SOULS,
                "Preparing the world rule must only save it for X");

        try {
            fixture.pressX();
            helper.assertTrue(ownedRules(player).isEmpty() && TwohSoulEnergy.get(player) == SOULS
                            && TwohOverwriteRuntime.state(player).pinnedWorld != null,
                    "A tap must not cast the waiting world rule, pay for it or use up the choice");
            fixture.assertHoldHint();
        } finally {
            ownedRules(player).forEach(rule -> TwohWorldRules.remove(player.server, rule.id()));
        }
        helper.succeed();
    }

    /** Owner decision 10: a pinned time flow is applied by holding X, and paid on the release. */
    @GameTest(template = "empty", batch = "twoh_immediate_flow", timeoutTicks = 600)
    public static void xHoldAppliesTheWaitingTimeFlow(GameTestHelper helper) {
        var fixture = new Fixture(helper);
        var player = fixture.player;
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        var spec = new TimeFlowSpec(Scope.AREA, 1, 2.5F, Thought.DISABLED, Map.of(), Map.of());
        var quote = TwohTimeFlow.quote(player, TwohTimeFlow.select(player, spec));
        helper.assertTrue(quote.code() == Code.OK && quote.souls() > 0, "The fixture time flow is not writable");
        fixture.send(new TimeFlowPayloads.Edit(fixture.nonce, 1, true, spec));
        helper.assertTrue(TwohTimeFlow.rows(player).isEmpty() && TwohSoulEnergy.get(player) == SOULS,
                "Preparing time flow must only save it for X");

        fixture.pressX();
        helper.assertTrue(TwohTimeFlow.rows(player).isEmpty() && TwohSoulEnergy.get(player) == SOULS,
                "A tap must not apply the waiting time flow nor pay for it");
        fixture.assertHoldHint();
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.startWorldHold(player), "The hold did not start on the waiting time flow");
        var start = fixture.results.getLast();
        helper.assertTrue(start.phase() == ChargePhase.START && start.requiredTicks() >= TwohOverwriteRuntime.WORLD_HOLD_MIN_TICKS,
                "The hold must tell the client its length: " + fixture.results);
        helper.runAfterDelay(start.requiredTicks() + 1, () -> {
            try {
                helper.assertTrue(runtime.releaseCharge(player, true), "A full hold did not apply the time flow");
                var active = TwohTimeFlow.rows(player);
                helper.assertTrue(active.size() == 1 && active.getFirst().spec().equals(spec)
                                && TimeFlowFields.entityRate(cow) == 2.5F && TwohSoulEnergy.get(player) == SOULS - quote.souls()
                                && TwohOverwriteRuntime.state(player).pinnedWorld == null,
                        "The full hold must install the field, change the cow's rate, pay and use up the choice");
            } finally {
                TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
                cow.discard();
            }
            helper.succeed();
        });
    }

    private static List<WorldRuleZone> ownedRules(TwohMockPlayer player) {
        return TwohWorldRules.zones(player.serverLevel()).stream().filter(zone -> zone.owner().equals(player.getUUID())).toList();
    }

    private static final class Fixture {
        final GameTestHelper helper;
        final TwohMockPlayer player;
        final StandPower power;
        final SessionNonce nonce;
        final List<OverwriteChargeV2Payload> results = new ArrayList<>();
        final List<Component> actionBar = new ArrayList<>();

        Fixture(GameTestHelper helper) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof OverwriteChargeV2Payload result) {
                    results.add(result);
                } else if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()) {
                    actionBar.add(chat.content());
                }
            });
            var connection = player.connection.getConnection();
            NetworkRegistry.configureMockConnection(connection);
            NetworkRegistry.onMinecraftRegister(connection, Set.of(TimeFlowPayloads.Edit.TYPE.id(), TimeFlowPayloads.StatePart.TYPE.id()));
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power = PowerClass.STAND.attachGet(player);
            power.setStand(type);
            helper.assertTrue(type.summon(player, power), "The fixture could not summon TWOH");
            TwohSoulEnergy.set(player, SOULS);
            player.setXRot(-90F);
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "The fixture could not open the book");
            nonce = TwohOverwriteRuntime.state(player).session.nonce();
        }

        void send(CustomPacketPayload payload) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
        }

        void pressX() {
            var press = BufferingState.clickOnly();
            power.getAbility("overwrite_touch").onKeyPress(player.level(), player, null, InputMethod.CLICK, 0, press);
        }

        void assertHoldHint() {
            helper.assertTrue(actionBar.contains(Component.translatable("message.rotp_twoh.overwrite.hold_to_cast"))
                            && results.isEmpty(),
                    "A tap must only say to hold, with no write result: " + actionBar + " " + results);
        }
    }
}
