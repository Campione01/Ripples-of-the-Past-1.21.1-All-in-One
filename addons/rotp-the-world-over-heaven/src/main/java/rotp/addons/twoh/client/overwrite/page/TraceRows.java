package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.Trace;

/**
 * Marks that became traces (canon brief 7, backend 12.8): the entity went to another dimension, and until the trace
 * runs out the one thing left to do is to summon it, at the price the server quotes. Pure.
 */
public final class TraceRows {
    /** The summon, the trace's only operation. */
    public static final String SUMMON = "pos_pull";

    private TraceRows() {}

    /** The seconds the trace has left now, counted down locally from what the server last said. */
    public static long secondsLeft(Trace trace, long now) {
        long passed = Math.max(0, now - trace.receivedAt()) / 20;
        return Math.max(0, trace.secondsLeft() - passed);
    }

    /** Minutes and seconds, as "4:05". */
    public static String clock(long seconds) {
        long s = Math.max(0, seconds);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    /** Whether an operation (by its id's path) can be written on a trace. */
    public static boolean allows(String opPath) {
        return SUMMON.equals(opPath);
    }

    /** The rows tick boxes and batches act on: traces take only the summon, one at a time. */
    public static List<MarkRow> living(List<MarkRow> rows) {
        List<MarkRow> out = new ArrayList<>();
        for (MarkRow row : rows) {
            if (!row.isTrace()) {
                out.add(row);
            }
        }
        return out;
    }
}
