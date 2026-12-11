package rotp.addons.maidinheaven.monologue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.addons.maidinheaven.monologue.MonologueParser.Entry;
import rotp.addons.maidinheaven.monologue.MonologueParser.Kind;
import rotp.addons.maidinheaven.monologue.MonologueParser.Script;

/**
 * When each line of a monologue shows, in milliseconds from the start of the playback (plain Java). A timed file shows
 * each segment's lines at its start and each stamped line at its stamp; an untimed line after a timed one follows the
 * line before it at reading pace. An untimed file spreads its lines over the voice in proportion to their length when
 * the voice plays and its length is known, else goes at reading pace.
 */
public final class MonologuePacer {
    public static final int PAUSE_WEIGHT = 4;

    public enum SegmentLines {
        ALL,
        FIRST,
        LAST
    }

    public record Settings(SegmentLines segmentLines, int msPerUnit, int minLineMs, int maxLineMs, int pauseMs) {
        public static final Settings DEFAULT = new Settings(SegmentLines.ALL, 220, 1200, 8000, 1000);
    }

    public record Cue(long atMs, String text) {}

    private MonologuePacer() {}

    /** {@code voiceMs}: the voice's length when it plays, else -1. */
    public static List<Cue> schedule(Script script, Settings settings, long voiceMs) {
        if (script.timed()) {
            return timed(script, settings);
        }
        return voiceMs > 0 ? proportional(script, voiceMs) : readingPace(script, settings);
    }

    private static List<Cue> timed(Script script, Settings settings) {
        Map<Integer, List<Entry>> segments = new LinkedHashMap<>();
        for (Entry entry : script.entries()) {
            if (entry.segment() >= 0) {
                segments.computeIfAbsent(entry.segment(), key -> new ArrayList<>()).add(entry);
            }
        }
        List<Cue> cues = new ArrayList<>();
        long cursor = 0L;
        for (Entry entry : script.entries()) {
            if (entry.kind() == Kind.PAUSE) {
                cursor += settings.pauseMs();
                continue;
            }
            if (entry.segment() >= 0 && !shownOfSegment(entry, segments.get(entry.segment()),
                    settings.segmentLines())) {
                continue;
            }
            long at = entry.timed() ? entry.atMs() : cursor;
            cues.add(new Cue(at, entry.text()));
            cursor = at + readingMs(entry.text(), settings);
        }
        cues.sort(Comparator.comparingLong(Cue::atMs));
        return List.copyOf(cues);
    }

    private static boolean shownOfSegment(Entry entry, List<Entry> segment, SegmentLines which) {
        return switch (which) {
            case ALL -> true;
            case FIRST -> segment.get(0) == entry;
            case LAST -> segment.get(segment.size() - 1) == entry;
        };
    }

    private static List<Cue> proportional(Script script, long voiceMs) {
        double total = 0.0D;
        for (Entry entry : script.entries()) {
            total += weight(entry);
        }
        List<Cue> cues = new ArrayList<>();
        double before = 0.0D;
        for (Entry entry : script.entries()) {
            if (entry.kind() == Kind.TEXT) {
                cues.add(new Cue(Math.round(voiceMs * before / total), entry.text()));
            }
            before += weight(entry);
        }
        return List.copyOf(cues);
    }

    private static List<Cue> readingPace(Script script, Settings settings) {
        List<Cue> cues = new ArrayList<>();
        long cursor = 0L;
        for (Entry entry : script.entries()) {
            if (entry.kind() == Kind.PAUSE) {
                cursor += settings.pauseMs();
                continue;
            }
            cues.add(new Cue(cursor, entry.text()));
            cursor += readingMs(entry.text(), settings);
        }
        return List.copyOf(cues);
    }

    private static double weight(Entry entry) {
        return entry.kind() == Kind.PAUSE ? PAUSE_WEIGHT : units(entry.text());
    }

    public static long readingMs(String text, Settings settings) {
        long ms = Math.round(units(text) * settings.msPerUnit());
        return Math.max(settings.minLineMs(), Math.min(settings.maxLineMs(), ms));
    }

    /** CJK, kana and Hangul characters weigh 1, other visible characters 0.5; a line weighs at least 2. */
    public static double units(String text) {
        double units = 0.0D;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
                continue;
            }
            units += isWide(codePoint) ? 1.0D : 0.5D;
        }
        return Math.max(2.0D, units);
    }

    private static boolean isWide(int codePoint) {
        Character.UnicodeScript script = Character.UnicodeScript.of(codePoint);
        if (script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.HANGUL) {
            return true;
        }
        Character.UnicodeBlock block = Character.UnicodeBlock.of(codePoint);
        return block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
                || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_FORMS;
    }
}
