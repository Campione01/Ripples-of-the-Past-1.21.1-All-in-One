package rotp.addons.kingcrimson.gametest;

import java.util.List;
import java.util.Map;

import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.addons.kingcrimson.state.KingCrimsonBloodThrowService;
import rotp.addons.kingcrimson.state.KingCrimsonTimeEraseStepService;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput.ShiftPacket;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput.VariationKeyPacket;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonControlsFlipGameTests {
    private static final String ERASE = KingCrimsonTimeEraseAbility.NAME;
    private static final String STEP = KingCrimsonTimeEraseStepService.ABILITY;
    private static final String BLOOD = KingCrimsonBloodThrowService.ABILITY;
    private static final short KEY = KingCrimsonEraseFixture.ERASE_KEY;

    private KingCrimsonControlsFlipGameTests() {}

    @GameTest(template = "empty", batch = "kc_flip_plain_cancel", timeoutTicks = 80)
    public static void plainEraseKeySettlesDuringTheOpenerEvenWhileSneaking(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(10, 8);
        ServerPlayer user = fixture.player("kc-flip-cancel", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        KingCrimsonTimeEraseAbility erase = (KingCrimsonTimeEraseAbility) power.getAbility(ERASE);
        pressFull(fixture, helper, user);
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            Snapshot opening = erase.temporalSuspensionSnapshot(user);
            helper.assertTrue(opening != null && opening.phase() == Phase.OPENING,
                    "Setup: the full erase should be in its opener");
            user.setShiftKeyDown(true);
            new ShiftPacket.Handler().handle(new ShiftPacket(true), new ServerPayloadContext(user.connection, ShiftPacket.TYPE.id()));
            reportVariation(user, false);
            int used = KingCrimsonEraseFixture.state(user).elapsedWorldTicks(user.level().getGameTime());
            int expected = power.getAbilityCooldownShare(erase.getCooldown(power, used));
            temporalPress(user, erase, opening, Action.FINAL_CANCEL);
            helper.assertTrue(erase.temporalSuspensionSnapshot(user) == null && !KingCrimsonEraseFixture.erasing(user),
                    "A plain Time Erase press during the opener must settle, even with the unrelated sneak/Shift held");
            helper.assertTrue(expected > 0 && power.getAbilityCooldownTotal(ERASE) == expected,
                    "A plain Time Erase press must use the native cooldown without a suspension surcharge");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", batch = "kc_flip_variation", timeoutTicks = 100)
    public static void variationOpensTheSuspensionRouteWithoutChangingTheHeldControls(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(10, 8);
        ServerPlayer user = fixture.player("kc-flip-variation", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        KingCrimsonTimeEraseAbility erase = (KingCrimsonTimeEraseAbility) power.getAbility(ERASE);
        pressFull(fixture, helper, user);
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            Snapshot opening = erase.temporalSuspensionSnapshot(user);
            helper.assertTrue(opening != null && opening.phase() == Phase.OPENING
                            && opening.variationAction() == Action.TEMP_CANCEL,
                    "Variation must expose locked Temporary Cancel during the Time Erase opener");
            reportVariation(user, true);
            temporalPress(user, erase, opening, Action.TEMP_CANCEL);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user)
                            && erase.temporalSuspensionSnapshot(user).suspensionsUsed() == 0
                            && power.getAbilityCooldown(ERASE) == 0,
                    "Variation bypassed the Time Erase opener gate");
        }));
        helper.runAfterDelay(5 + KingCrimsonConfig.timeEraseSuspensionSettings().openerTicks(), () -> fixture.guarded(() -> {
            Snapshot active = erase.temporalSuspensionSnapshot(user);
            helper.assertTrue(active != null && active.phase() == Phase.ACTIVE
                            && active.normalAction() == Action.FINAL_CANCEL && active.variationAction() == Action.TEMP_CANCEL,
                    "An active erase must use normal Cancel and Variation Temporary Cancel");
            temporalPress(user, erase, active, Action.TEMP_CANCEL);
            Snapshot held = erase.temporalSuspensionSnapshot(user);
            helper.assertTrue(held != null && held.phase() == Phase.SUSPENDED && power.getAbilityCooldown(ERASE) == 0,
                    "A Variation press after the opener must suspend without settling");
            reportVariation(user, false);
            temporalPress(user, erase, held, Action.SWIFT);
            Snapshot swift = erase.temporalSuspensionSnapshot(user);
            helper.assertTrue(swift != null && swift.phase() == Phase.ACTIVE && swift.segmentOrdinal() == 2
                            && swift.activeDurationTicksRemaining() == held.storedDurationTicks(),
                    "A plain press while suspended must launch Swift");
            reportVariation(user, true);
            temporalPress(user, erase, swift, Action.TEMP_CANCEL);
            Snapshot heldAgain = erase.temporalSuspensionSnapshot(user);
            helper.assertTrue(heldAgain != null && heldAgain.phase() == Phase.SUSPENDED,
                    "The second press with Variation did not suspend");
            temporalPress(user, erase, heldAgain, Action.FINAL_CANCEL);
            helper.assertTrue(erase.temporalSuspensionSnapshot(user) == null && power.getAbilityCooldown(ERASE) > 0,
                    "A Variation press while suspended must perform the final Cancel");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", batch = "kc_flip_blood_route", timeoutTicks = 100)
    public static void bloodThrowResolvesOnStepDuringEraseAndAfterLinkedCooldown(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(16, 8);
        ServerPlayer user = fixture.player("kc-flip-blood", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        var pig = fixture.track(helper.spawn(EntityType.PIG, 9.5F, 2.0F, 2.5F));
        pig.setNoAi(true);
        KingCrimsonTimeEraseAbility erase = (KingCrimsonTimeEraseAbility) power.getAbility(ERASE);
        pressFull(fixture, helper, user);
        helper.runAfterDelay(5 + KingCrimsonConfig.timeEraseSuspensionSettings().openerTicks(), () -> fixture.guarded(() -> {
            helper.assertTrue(variation(power, ERASE) == null,
                    "The Time Erase slot still declares a Blood Throw Variation");
            String stepVariation = variation(power, STEP);
            helper.assertTrue(BLOOD.equals(stepVariation), "Time Erase Step lacks the CLICK Blood Throw Variation");
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user)
                            && !power.getAbility(STEP).checkConditions(power).isPositive(),
                    "Setup: Step must be refused during the active erase");
            user.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
            reportVariation(user, true);
            ordinaryClick(user, power, stepVariation);
            helper.assertTrue(power.getAbilityCooldown(BLOOD) > 0 && KingCrimsonEraseFixture.erasing(user),
                    "Step's refused base blocked Blood Throw during the erase");
            reportVariation(user, false);
            temporalPress(user, erase, erase.temporalSuspensionSnapshot(user), Action.FINAL_CANCEL);
            helper.assertTrue(power.getAbilityCooldown(STEP) > 0 && !KingCrimsonEraseFixture.erasing(user),
                    "Setup: the erase's settlement must put Step on cooldown");
            power.setAbilityCooldown(BLOOD, 0, 0);
            user.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
            reportVariation(user, true);
            ordinaryClick(user, power, stepVariation);
            helper.assertTrue(power.getAbilityCooldown(BLOOD) > 0,
                    "Step's linked cooldown hid the available Blood Throw Variation");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", batch = "kc_flip_saved_bar", timeoutTicks = 40)
    public static void savedBarPreservesTheSlotsAndGetsTheNewBloodThrowRoute(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(8, 8);
        ServerPlayer user = fixture.player("kc-flip-saved-bar", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        fixture.guarded(() -> {
            var group = power.getPowerType().makeDefaultControlSchemeTemplate().defaultGroup;
            var slots = group.hotbars.getFirst().slots;
            var templateOrder = slots.stream().map(slot -> slot.get(null).values().iterator().next()).toList();
            String oldSettings = """
                    {"groups":{"moveset_default_group":{"hotbars":[{"order":[
                    "kingcrimson_timeerase_step","kingcrimson_timeerase","kingcrimson_timeskip",
                    "kingcrimson_chop","kingcrimson_projectile_throw","kingcrimson_epitaph"],
                    "hidden":["kingcrimson_timeskip"]}]}}}
                    """;
            var saved = ControlSchemeSettings.fromJson(JsonParser.parseString(oldSettings).getAsJsonObject());
            var savedBar = saved.groups.get(group.name).hotbars.getFirst();
            List<String> order = ControlSchemeSettings.mergeOrder(templateOrder, savedBar.order);
            helper.assertTrue(order.equals(savedBar.order) && savedBar.hidden.contains("kingcrimson_timeskip"),
                    "Loading the revised template reset the saved order or hidden slots");
            helper.assertTrue(variation(power, ERASE) == null && BLOOD.equals(variation(power, STEP)),
                    "The saved hotbar still routes Blood Throw through Time Erase instead of Time Erase Step");
            fixture.succeed();
        });
    }

    static String variation(StandPower power, String base) {
        var slots = power.getPowerType().makeDefaultControlSchemeTemplate().defaultGroup.hotbars.getFirst().slots;
        return slots.stream()
                .filter(slot -> slot.getOrDefault(null, Map.of()).containsValue(base))
                .findFirst().orElseThrow()
                .getOrDefault(InputKey.Modifier.SHIFT, Map.of()).get(InputMethod.CLICK);
    }

    private static void pressFull(KingCrimsonEraseFixture fixture, GameTestHelper helper, ServerPlayer user) {
        helper.runAfterDelay(2, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.startFullErase(user).isActionSuccess, "Setup: full charge was refused")));
        helper.runAfterDelay(5, () -> fixture.guarded(() -> fixture.release(user, KEY)));
    }

    private static void reportVariation(ServerPlayer user, boolean held) {
        new VariationKeyPacket.Handler().handle(
                new VariationKeyPacket(held), new ServerPayloadContext(user.connection, VariationKeyPacket.TYPE.id()));
    }

    private static void temporalPress(ServerPlayer user, KingCrimsonTimeEraseAbility erase, Snapshot shown, Action action) {
        send(user, ClAbilityInputPacket.temporalPress(KEY, nextGeneration(user), erase.getAbilityId(), action,
                shown.sessionId(), shown.revision()));
    }

    private static void ordinaryClick(ServerPlayer user, StandPower power, String name) {
        var ability = power.getAbility(name);
        send(user, ClAbilityInputPacket.keyPress(KEY, nextGeneration(user), user, ability, ability,
                InputEventType.PRESS_CLICK, 0.0F));
    }

    private static long nextGeneration(ServerPlayer user) {
        return user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(KEY) + 1;
    }

    private static void send(ServerPlayer user, ClAbilityInputPacket packet) {
        var handler = new ClAbilityInputPacket.Handler(packet.type().id());
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), user.registryAccess());
        try {
            handler.encode(packet, buffer);
            handler.handle(handler.decode(buffer), new ServerPayloadContext(user.connection, packet.type().id()));
        } finally {
            buffer.release();
        }
    }
}
