package rotp.addons.kingcrimson.gametest;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * UF4-CK-D04, the check of the fast double press: the presses and let-gos of the Time Erase slot arrive as a client
 * sends them (ClAbilityInputPacket, a press of the held slot and its let-go), in the rhythms a player taps. A second
 * press within the window of the first fires the emergency erase at once, whether either press was let go in its own
 * tick, and with the Stand not out, when the arms the first press called out are going back; one past the window begins
 * a charge.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseDoublePressGameTests {
    private static final short KEY = KingCrimsonEraseFixture.ERASE_KEY;
    private static final int WINDOW = TimeStopAbility.DOUBLE_PRESS_WINDOW_TICKS;

    private KingCrimsonEraseDoublePressGameTests() {}

    // each press let go in the tick it came, the second one tick after the first
    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_double_tap_same_tick")
    public static void twoTapsLetGoInTheirOwnTicksEraseAtOnce(GameTestHelper helper) {
        rhythm(helper, "kc-dt-same", 0, 1, true);
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_double_tap_quick")
    public static void twoQuickTapsEraseAtOnce(GameTestHelper helper) {
        rhythm(helper, "kc-dt-quick", 1, 1, true);
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_double_tap_middle")
    public static void twoTapsFiveTicksApartEraseAtOnce(GameTestHelper helper) {
        rhythm(helper, "kc-dt-middle", 2, 3, true);
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_double_tap_edge")
    public static void twoTapsAtTheEdgeOfTheWindowEraseAtOnce(GameTestHelper helper) {
        rhythm(helper, "kc-dt-edge", 3, WINDOW - 3, true);
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_double_tap_late")
    public static void aSecondTapPastTheWindowBeginsACharge(GameTestHelper helper) {
        rhythm(helper, "kc-dt-late", 1, WINDOW, false);
    }

    // the Stand not out: the first press calls its arms out
    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_double_tap_unsummoned")
    public static void twoTapsWithTheStandNotOutEraseAtOnce(GameTestHelper helper) {
        rhythm(helper, "kc-dt-unsummoned", 0, 1, true, false);
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_double_tap_unsummoned_quick")
    public static void twoQuickTapsWithTheStandNotOutEraseAtOnce(GameTestHelper helper) {
        rhythm(helper, "kc-dt-unsummoned-quick", 1, 2, true, false);
    }

    private static void rhythm(GameTestHelper helper, String name, int held, int gap, boolean emergency) {
        rhythm(helper, name, held, gap, emergency, true);
    }

    /**
     * @param held the ticks the first press is held, 0 for a let-go in its own tick
     * @param gap  the ticks from that let-go to the second press, which is let go in its own tick
     */
    private static void rhythm(GameTestHelper helper, String name, int held, int gap, boolean emergency, boolean summoned) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(8, 8);
        ServerPlayer user = fixture.player(name, 2.5D, 2.0D, 2.5D);
        StandPower power = summoned ? fixture.kingCrimson(user, 4) : unsummoned(helper, user);
        if (!summoned) {
            fixture.onClose(() -> {
                if (power.getSummonedStandEntity() != null) {
                    power.getSummonedStandEntity().discard();
                }
            });
        }
        Ability erase = power.getAbility(KingCrimsonTimeEraseAbility.NAME);
        long[] first = new long[1];
        String[] firstPress = new String[1];
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            first[0] = press(user, erase);
            firstPress[0] = standAction(power);
            if (held == 0) {
                send(user, ClAbilityInputPacket.releaseHold(KEY, first[0]));
            }
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "The first press erased time");
        }));
        if (held > 0) {
            helper.runAfterDelay(2 + held, () -> fixture.guarded(() -> {
                send(user, ClAbilityInputPacket.releaseHold(KEY, first[0]));
                helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "The let-go of the first press erased time");
            }));
        }
        helper.runAfterDelay(2 + held + gap, () -> fixture.guarded(() -> {
            String before = standAction(power);
            long second = press(user, erase);
            boolean erasing = KingCrimsonEraseFixture.erasing(user);
            String after = standAction(power);
            send(user, ClAbilityInputPacket.releaseHold(KEY, second));
            helper.assertTrue(erasing == emergency, (emergency
                    ? "No emergency erase: the second press came " + (held + gap) + " ticks after the first ("
                    : "An emergency erase from a second press " + (held + gap) + " ticks after the first (")
                    + "held " + held + "), cooldown " + power.getAbilityCooldown(KingCrimsonTimeEraseAbility.NAME)
                    + ", Stand at the first press " + firstPress[0] + ", before the second " + before + ", after it " + after);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user) == emergency,
                    "The let-go of the second press changed the erase");
            fixture.succeed();
        }));
    }

    private static String standAction(StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null) {
            return "away";
        }
        EntityActionInstance action = LivingComponentAction.getCurEntityAction(stand);
        return (stand.isArmsOnlyMode() ? "arms, " : "out, ") + (action == null ? "idle"
                : action.getClass().getSimpleName() + " " + action.getPhase() + " " + action.getPhaseTick()
                        + (action.isOver() ? " over" : ""));
    }

    // KingCrimsonEraseFixture.kingCrimson without the summon
    private static StandPower unsummoned(GameTestHelper helper, ServerPlayer user) {
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(KingCrimsonAddon.KING_CRIMSON.get());
        power.skipProgression();
        power.setResolveLevel(4);
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(power.getResolveLevel() == 4 && !power.isSummoned(), "Setup: King Crimson is not ready and away");
        return power;
    }

    // the held slot's press as InputHandler.doClickInput sends it; returns its input generation
    private static long press(ServerPlayer user, Ability erase) {
        StandPower.get(user).setStamina(StandPower.get(user).getMaxStamina());
        long generation = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(KEY) + 1;
        send(user, ClAbilityInputPacket.keyPress(KEY, generation, user, erase, erase, InputEventType.PRESS_HOLD, 0.0F));
        return generation;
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
