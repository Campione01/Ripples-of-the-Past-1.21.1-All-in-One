package rotp.addons.kingcrimson.epitaph.window;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.addons.kingcrimson.epitaph.window.WindowJournal.Participant;

/**
 * The end of a window (EPITAPH-ARCH 3.5, 5.4): everybody who took part is put back as he was at the press, with what he
 * did to the world undone, in one server tick. The rule: a pull-back either undoes everything a participant did, or does
 * not happen for him. So it is checked first, participant by participant, that all of it can be undone (who fails is a
 * hole), and only then carried out, with what each step replaced kept, so that a step that throws is taken back with all
 * before it and nobody is pulled back.
 */
public final class PullBack {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** For a test only: the step of the commit that throws, counted from 1; 0 for none. */
    public static int failAtStep;

    private PullBack() {}

    /** Whether everybody who is no hole was put back. False: a step threw, all was taken back, and all are holes. */
    public static boolean run(WindowJournal journal) {
        journal.close();
        PullBackCheck checked = new PullBackCheck(journal);
        if (!new PullBackCommit(journal, checked).run()) {
            for (Participant participant : journal.participants()) {
                journal.hole(participant, "the pull-back failed");
            }
            return false;
        }
        int back = checked.participants().size();
        LOGGER.info("Epitaph[pull-back] {}: {} pulled back, {} not; {} entities of theirs removed, {} blocks put back, {} entities"
                + " put back or made again", journal.name, back, journal.participants().size() - back, checked.made().size(),
                checked.blocks().size(), checked.touched().size());
        return true;
    }
}
