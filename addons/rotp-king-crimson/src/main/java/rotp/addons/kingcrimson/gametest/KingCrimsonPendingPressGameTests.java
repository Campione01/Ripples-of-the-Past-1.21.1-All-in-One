package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.WindupBreak;
import rotp.core.powersystem.standpower.StandPower;

/**
 * R775: after a Stand change the old keys filled the log with "Invalid ability id" WARNs. A first press of Time Erase
 * never stopped waiting for its second, and every push that breaks a held charge (EntityActionAbility.PendingPressBreak)
 * asked the player's Stand, whatever it was, for King Crimson's erase by name. A press now waits only within the
 * double press's window, and the erase is looked up in the moveset, which logs nothing.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonPendingPressGameTests {
    private static final int WINDOW = TimeStopAbility.DOUBLE_PRESS_WINDOW_TICKS;

    private KingCrimsonPendingPressGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_pending_press")
    public static void aFirstErasePressWaitsOnlyItsWindowAndNoOtherStandIsAskedForTheErase(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(6, 6);
        ServerPlayer user = fixture.player("kc-pending-press", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(user);
        WarnCapture warns = new WarnCapture();
        warns.install();
        fixture.onClose(warns::remove);
        int[] asked = new int[1];
        Predicate<WindupBreak> breaks = rule -> {
            asked[0]++;
            return true;
        };
        long[] pressedAt = new long[1];
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            long now = helper.getLevel().getGameTime();
            state.noteErasePress(true, false, now);
            KingCrimsonTemporalStateService.breakPendingErasePress(user, breaks);
            helper.assertTrue(asked[0] == 1 && !state.isSecondErasePress(now + 1),
                    "A push between the two presses did not take King Crimson's first press away: its rule was read "
                            + asked[0] + " times");
            asked[0] = 0;
            state.noteErasePress(true, false, now);
            pressedAt[0] = now;
        }));
        helper.runAfterDelay(3 + WINDOW, () -> fixture.guarded(() -> {
            long now = helper.getLevel().getGameTime();
            KingCrimsonTemporalStateService.breakPendingErasePress(user, breaks);
            helper.assertTrue(asked[0] == 0, "A first press " + (now - pressedAt[0]) + " ticks old, past the double press's "
                    + WINDOW + ", still waited for its second: a push read the erase's rule");

            state.noteErasePress(true, false, now);
            power.setStand(ModStands.STAR_PLATINUM.get());
            helper.assertTrue(power.getPowerType() == ModStands.STAR_PLATINUM.get(), "Setup: the Stand did not change");
            KingCrimsonTemporalStateService.breakPendingErasePress(user, breaks);
            power.setStand(null);
            helper.assertTrue(power.getPowerType() == null, "Setup: the Stand was not taken away");
            KingCrimsonTemporalStateService.breakPendingErasePress(user, breaks);
            helper.assertTrue(asked[0] == 0 && warns.aboutTheErase().isEmpty(),
                    "With another Stand and with none, a push between two presses asked for King Crimson's erase: rule read "
                            + asked[0] + " times, WARNs " + warns.aboutTheErase());
            fixture.succeed();
        }));
    }

    /** The WARNs logged while the test runs, as ReworkedTimeStopGameTests keeps them. */
    private static final class WarnCapture extends AbstractAppender {
        private final List<String> messages = Collections.synchronizedList(new ArrayList<>());
        private boolean installed;

        private WarnCapture() {
            super("kingCrimsonPendingPressWarnCapture", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            if (event.getLevel() == org.apache.logging.log4j.Level.WARN) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        }

        private void install() {
            LoggerContext context = (LoggerContext) LogManager.getContext(false);
            start();
            context.getConfiguration().addAppender(this);
            context.getConfiguration().getRootLogger().addAppender(this, null, null);
            context.updateLoggers();
            installed = true;
        }

        private void remove() {
            if (!installed) {
                return;
            }
            installed = false;
            LoggerContext context = (LoggerContext) LogManager.getContext(false);
            context.getConfiguration().getRootLogger().removeAppender(getName());
            context.updateLoggers();
            stop();
        }

        private List<String> aboutTheErase() {
            synchronized (messages) {
                return messages.stream().filter(each -> each.contains(" ability " + KingCrimsonTimeEraseAbility.NAME + " "))
                        .toList();
            }
        }
    }
}
