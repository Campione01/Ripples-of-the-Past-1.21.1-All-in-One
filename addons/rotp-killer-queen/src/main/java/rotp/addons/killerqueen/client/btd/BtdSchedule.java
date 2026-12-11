package rotp.addons.killerqueen.client.btd;

import java.util.ArrayList;
import java.util.List;

/**
 * The preview command's later steps, which the server would send at their ticks. Plain Java, so that the module's contract
 * checks it without a client. A step may schedule another while it runs (a burst schedules the end of its cracks).
 */
final class BtdSchedule {
    private record Step(long at, Runnable action) {}

    private final List<Step> steps = new ArrayList<>();

    void after(long now, int ticks, Runnable action) {
        steps.add(new Step(now + ticks, action));
    }

    void run(long now) {
        List<Step> due = new ArrayList<>();
        steps.removeIf(step -> {
            if (now < step.at()) {
                return false;
            }
            due.add(step);
            return true;
        });
        for (Step step : due) {
            step.action().run();
        }
    }

    void clear() {
        steps.clear();
    }
}
