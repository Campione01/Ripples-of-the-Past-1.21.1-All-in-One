package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteWire.ChargeResult;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.RuleForm;
import rotp.addons.twoh.net.OverwriteWire.RuleScope;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.OverwriteWire.WorldOrder;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.TwohWorldRules.Request;
import rotp.addons.twoh.worldrules.WorldRuleCatalog;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;

/**
 * The H1 final pass's server halves: H1-D7, a write the Saint's Corpse holds to
 * its limit ends as CLAMPED with the value written, a full write as SUCCESS with no number; H1-D9, the quick-wheel input
 * pressed on the server only takes the input (no held action, nothing sent to a client), the wheel being the client's;
 * H1-D16, the page opened in his own Heaven says so (the World tab's "my Heaven" scope) and that scope has the realm
 * price, a tenth of the base, once; H1-D14, a waiting world rule names its rule on the wire, and a second one replaces
 * it (one assignment per target, server brief 6).
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohH1FixGameTests {
    private TwohH1FixGameTests() {}

    @GameTest(template = "empty", batch = "twoh_h1_fixes")
    public static void h1ClampedWriteEndsAsClampedWithTheValueWritten(GameTestHelper helper) {
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteChargeV2Payload charge) {
                charges.add(charge);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "H1-D7 fixture could not summon TWOH");
        var runtime = new TwohOverwriteRuntime();
        try {
            TwohSoulEnergy.set(player, 1_000_000);
            boolean restricted = TwohCorpseLimits.restrictionsEnabled();
            // a write inside the limit: attack damage +40% (no part: -25% to +50%)
            ChargeResult full = write(helper, runtime, player, charges, "attr/attack_damage", 40);
            helper.assertTrue(full.code() == ResultCode.SUCCESS && full.number() == null,
                    "H1-D7 a write inside the limit must end as SUCCESS with no number: " + full);
            // armour +100% (no part: -50% to +50%, the Thorax -100% to +100%): TW-C3
            var armour = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("attr/armor"));
            double effective = LivingOverwriteHandlers.normalizedMagnitude(player, player, armour, "", 100);
            ChargeResult held = write(helper, runtime, player, charges, "attr/armor", 100);
            if (restricted) {
                helper.assertTrue(effective == 50, "H1-D7 fixture: armour with no part must be held to +50%, not "
                        + effective);
            }
            ResultCode want = TwohOverwriteRuntime.clampedBy(100, effective) ? ResultCode.CLAMPED : ResultCode.SUCCESS;
            helper.assertTrue(held.code() == want, "H1-D7 armour +100% must end as " + want + ": " + held);
            helper.assertTrue(want == ResultCode.SUCCESS ? held.number() == null
                            : held.number() != null && held.number() == effective,
                    "H1-D7 CLAMPED must carry the value written (" + effective + "): " + held);
            helper.succeed();
        } finally {
            TwohOverwriteRuntime.clear(player);
            player.discard();
        }
    }

    private static ChargeResult write(GameTestHelper helper, TwohOverwriteRuntime runtime, TwohMockPlayer player,
            List<OverwriteChargeV2Payload> charges, String op, double magnitude) {
        var definitions = OverwriteDefinitions.current();
        int index = definitions.indexOf(TheWorldOverHeavenAddon.id(op));
        helper.assertTrue(index >= 0, "H1-D7 fixture: no operation " + op);
        helper.assertTrue(runtime.openPage(player), "H1-D7 could not open the page");
        var state = TwohOverwriteRuntime.state(player);
        var nonce = state.session.open(player, state).nonce();
        var operation = new Operation(index, TargetMode.SELF, magnitude, -1, -1, false, null, -1);
        TwohOverwriteRuntime.arm(player, new Arm(nonce, new TargetRef(TargetKind.SELF, -1), operation, -1, List.of(),
                null, null));
        helper.assertTrue(state.assignments.size() == 1, "H1-D7 the self write was not armed: " + op);
        helper.assertTrue(runtime.startCharge(player), "H1-D7 could not charge " + op);
        var start = charges.getLast();
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        long tick = clock.getGameTime();
        try {
            clock.setGameTime(tick + start.requiredTicks());
            runtime.releaseCharge(player, true);
        } finally {
            clock.setGameTime(tick);
        }
        var end = charges.getLast();
        helper.assertTrue(end.results().size() == 1, "H1-D7 the charge did not end with one result: " + end.results());
        return end.results().getFirst();
    }

    @GameTest(template = "empty", batch = "twoh_h1_fixes")
    public static void h1PageInHisOwnHeavenOffersItsScopeAtTheRealmPrice(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "H1-D16 fixture could not summon TWOH");
        var runtime = new TwohOverwriteRuntime();
        var state = TwohOverwriteRuntime.state(player);
        try {
            helper.assertTrue(runtime.openPage(player), "H1-D16 could not open the page");
            helper.assertTrue(!state.session.open(player, state).ownRealm()
                    && !state.session.update(player, state).ownRealm(), "H1-D16 outside a Heaven the page says so");
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 60) && TwohRealm.isInOwnRealm(player),
                    "H1-D16 fixture: the real owner admission into his Heaven");
            helper.assertTrue(state.session.open(player, state).ownRealm(),
                    "H1-D16 the page opened in his own Heaven must say so (the World tab's my-Heaven scope)");
            helper.assertTrue(state.session.update(player, state).ownRealm(),
                    "H1-D16 the page's update in his own Heaven must say so too");
            var rule = WorldRuleCatalog.get(TheWorldOverHeavenAddon.id("no_explosion_grief"));
            var realm = TwohWorldRules.preview(player, new Request(rule.id(), "", Scope.REALM, Form.HELD, 0));
            var area = TwohWorldRules.preview(player, new Request(rule.id(), "", Scope.AREA, Form.HELD, 16));
            long tenth = OverwriteCost.DEFAULT.worldRealm(rule.baseCost(),
                    TwohConfig.value(TwohConfig.REALM_SOUL_COST_FACTOR), TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER))
                    .souls();
            helper.assertTrue(realm.status() == Code.OK && realm.openingSouls() == tenth && realm.soulsPerSecond() == 0,
                    "H1-D16 the my-Heaven scope must cost the realm price once: " + realm + " want " + tenth);
            helper.assertTrue(area.status() == Code.OK && area.soulsPerSecond() > 0,
                    "H1-D16 another scope from inside the Heaven keeps its full held price: " + area);
            helper.succeed();
        } finally {
            if (TwohRealm.isInOwnRealm(player)) {
                RealmService.back(player);
            }
            TwohOverwriteRuntime.clear(player);
            player.discard();
        }
    }

    @GameTest(template = "empty", batch = "twoh_h1_fixes")
    public static void h1WaitingWorldRuleNamesItsRuleAndASecondReplacesIt(GameTestHelper helper) {
        var armed = new ArrayList<OverwriteArmedPayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteArmedPayload payload) {
                armed.add(payload);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "H1-D14 fixture could not summon TWOH");
        var runtime = new TwohOverwriteRuntime();
        var state = TwohOverwriteRuntime.state(player);
        try {
            var definitions = WorldRuleViews.definitions();
            int grief = -1;
            int pvp = -1;
            for (int i = 0; i < definitions.size(); i++) {
                String path = definitions.get(i).id().getPath();
                grief = path.equals("no_explosion_grief") ? i : grief;
                pvp = path.equals("no_pvp") ? i : pvp;
            }
            helper.assertTrue(grief >= 0 && pvp >= 0, "H1-D14 fixture: the catalogue lacks its rules");
            helper.assertTrue(runtime.openPage(player), "H1-D14 could not open the page");
            var nonce = state.session.open(player, state).nonce();
            var world = new TargetRef(TargetKind.WORLD, -1);
            var none = new Operation(-1, TargetMode.WORLD, 0, -1, -1, false, null, -1);
            var first = new WorldOrder(grief, -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 16);
            TwohOverwriteRuntime.arm(player, new Arm(nonce, world, none, -1, List.of(), null, first));
            var waiting = armed.getLast().assignments();
            helper.assertTrue(waiting.size() == 1 && first.equals(waiting.getFirst().worldRule()),
                    "H1-D14 a waiting world rule must name its rule on the wire: " + waiting);
            var second = new WorldOrder(pvp, -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 16);
            TwohOverwriteRuntime.arm(player, new Arm(nonce, world, none, -1, List.of(), null, second));
            waiting = armed.getLast().assignments();
            helper.assertTrue(waiting.size() == 1 && second.equals(waiting.getFirst().worldRule()),
                    "H1-D14 one world rule waits at a time: the second replaces the first: " + waiting);
            helper.succeed();
        } finally {
            TwohOverwriteRuntime.clear(player);
            player.discard();
        }
    }

    @GameTest(template = "empty", batch = "twoh_h1_fixes")
    public static void h1QuickWheelPressOnTheServerOnlyTakesTheInput(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "H1-D9 fixture could not summon TWOH");
        Ability quick = type.getBaseMoveset().getAbility("overwrite_quick");
        helper.assertTrue(quick != null, "H1-D9 overwrite_quick is not in the moveset");
        var previous = TwohClientHooks.get();
        int[] calls = {0};
        TwohClientHooks.set(new TwohClientHooks() {
            @Override
            public void quickWheel() {
                calls[0]++;
            }
        });
        try {
            var hold = BufferingState.clickCanBuffer();
            HeldInputEntry held = AbilityInput.keyPress((short) 1088, quick, player,
                    new FriendlyByteBuf(Unpooled.buffer()), InputMethod.HOLD, 0, hold, quick.abilityId);
            helper.assertTrue(hold.isActionSuccess, "H1-D9 the server must take Variation + hold as a success");
            helper.assertTrue(held == null && AbilityInput.getHeldAction(player, PowerClass.STAND) == null,
                    "H1-D9 the wheel input must hold nothing on the server");
            helper.assertTrue(calls[0] == 0, "H1-D9 a server press must never reach the client hooks (an integrated "
                    + "server shares them with its client)");
            var click = BufferingState.clickCanBuffer();
            AbilityInput.keyPress((short) 1089, quick, player, new FriendlyByteBuf(Unpooled.buffer()),
                    InputMethod.CLICK, 0, click, quick.abilityId);
            helper.assertTrue(!click.isActionSuccess && calls[0] == 0, "H1-D9 a click is not the wheel input");
            helper.succeed();
        } finally {
            TwohClientHooks.set(previous);
            player.discard();
        }
    }
}
