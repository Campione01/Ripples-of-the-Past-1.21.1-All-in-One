package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRewindJournalPreservationGameTests {
    private static final String CONTROL_NAME = "gametest_twoh_rewind_ordinary_data";

    private TwohRewindJournalPreservationGameTests() {}

    @GameTest(template = "empty", batch = "twoh_rewind_journal_preservation", timeoutTicks = 40)
    public static void a48WholeWorldRewindKeepsThePostMarkJournalEntry(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = server.overworld();
        // Whole-world saved data rewinds with NEAR_PLAYERS. With no players in this batch, no chunks are sampled.
        helper.assertTrue(server.getPlayerList().getPlayers().isEmpty(), "A48 saved-data rewind needs a player-free batch");
        var fixture = new Fixture(helper, level.getDataStorage());
        var recordedBeforeMark = UUID.randomUUID();
        var recordedAfterMark = UUID.randomUUID();
        TwohRewindJournal.recordEntity(level, recordedBeforeMark, TwohRewindJournal.DEFAULT_MAX_ENTRIES);

        var opened = WorldHistory.openWholeWorld(server,
                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("gametest_rewind_journal_preservation"), null)
                        .withRange(WholeWorldRequest.Range.NEAR_PLAYERS));
        helper.assertTrue(opened.opened(), "A48 fixture could not open whole-world history: " + opened.refusal());
        fixture.session = opened.session();
        var transaction = new RewindTransaction[1];

        helper.runAfterDelay(1, () -> {
            long mark = fixture.session.markGameTime();
            helper.assertTrue(fixture.session.state() == HistorySession.State.OPEN && level.getGameTime() > mark,
                    "A48 fixture must write the new journal entry after a completed history mark");
            fixture.control().set(2);
            TwohRewindJournal.recordEntity(level, recordedAfterMark, TwohRewindJournal.DEFAULT_MAX_ENTRIES);
            helper.assertTrue(TwohRewindJournal.exemptsEntity(level, recordedAfterMark, mark),
                    "A48 fixture did not record the post-mark overwrite");
        });
        helper.runAfterDelay(2, () -> helper.assertTrue(WorldHistory.runAtSafePoint(server, () -> {
            transaction[0] = fixture.session.prepareRewind(RewindRequest.EVERYTHING);
            transaction[0].run();
        }), "A48 fixture could not queue the whole-world rewind"));
        helper.runAfterDelay(3, () -> {
            var rewind = transaction[0];
            helper.assertTrue(rewind != null && rewind.committed(), "A48 whole-world rewind did not commit");
            helper.assertTrue(fixture.control().value == 1 && rewind.summary().savedDataRestored() > 0,
                    "A48 whole-world rewind did not restore the ordinary SavedData control");
            long mark = fixture.session.markGameTime();
            helper.assertTrue(TwohRewindJournal.exemptsEntity(level, recordedAfterMark, mark),
                    "A48 whole-world rewind erased the post-mark TWOH journal entry");
            helper.assertTrue(TwohRewindJournal.exemptsEntity(level, recordedBeforeMark, Long.MIN_VALUE),
                    "A48 whole-world rewind erased the pre-mark TWOH journal entry");
            helper.succeed();
        });
    }

    private static final class Fixture implements GameTestListener {
        private final DimensionDataStorage storage;
        private final TwohRewindJournal previousJournal;
        private final Control previousControl;
        private WholeWorldSession session;

        private Fixture(GameTestHelper helper, DimensionDataStorage storage) {
            this.storage = storage;
            previousJournal = storage.get(TwohRewindJournal.FACTORY, TwohRewindJournal.DATA_NAME);
            previousControl = storage.get(Control.FACTORY, CONTROL_NAME);
            storage.set(TwohRewindJournal.DATA_NAME, TwohRewindJournal.FACTORY.constructor().get());
            var control = new Control();
            control.set(1);
            storage.set(CONTROL_NAME, control);
            helper.testInfo.addListener(this);
        }

        private Control control() {
            return storage.computeIfAbsent(Control.FACTORY, CONTROL_NAME);
        }

        private void close() {
            if (session != null) {
                session.close();
            }
            storage.set(TwohRewindJournal.DATA_NAME, previousJournal);
            storage.set(CONTROL_NAME, previousControl);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }

    private static final class Control extends SavedData {
        private static final Factory<Control> FACTORY = new Factory<>(Control::new, Control::load);
        private int value;

        private static Control load(CompoundTag tag, HolderLookup.Provider registries) {
            var control = new Control();
            control.value = tag.getInt("value");
            return control;
        }

        private void set(int value) {
            this.value = value;
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putInt("value", value);
            return tag;
        }
    }
}
