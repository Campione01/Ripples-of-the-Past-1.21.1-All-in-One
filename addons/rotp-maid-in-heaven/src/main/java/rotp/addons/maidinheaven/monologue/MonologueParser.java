package rotp.addons.maidinheaven.monologue;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a monologue lines file (plain Java, no game classes). Per line, after trimming: empty is a pause (untimed) or
 * the end of a segment block (timed); {@code #...} is a comment; {@code [mm:ss.s] text} is a stamped line; a header
 * {@code N. mm:ss.ss<SEP>mm:ss.ss} alone on a line opens a segment whose following text lines show at its start; any
 * other line is text. Once the file holds a timed entry, the text before the first one is a preamble and is not shown.
 * A header whose end is not after its start, or a time that goes backwards, is kept as text and reported.
 */
public final class MonologueParser {
    public static final int MAX_BYTES = 16 * 1024;
    public static final int MAX_LINES = 200;
    public static final int MAX_LINE_CHARS = 256;

    private static final String TIME = "(\\d{1,2}):(\\d{1,2}(?:\\.\\d{1,3})?)";
    private static final Pattern HEADER = Pattern.compile(
            "^(?:\\d{1,3}\\s*[.)、]\\s*)?" + TIME + "\\s*(?:-->|[-－–—~～])\\s*" + TIME + "$");
    private static final Pattern STAMP = Pattern.compile("^\\[" + TIME + "\\]\\s*(.*)$");
    private static final Pattern FORMATTING = Pattern.compile("§.?");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cc}");

    public enum Kind {
        TEXT,
        PAUSE
    }

    /** A shown line or a pause. {@code atMs} is -1 for an untimed line; {@code segment} is -1 outside a segment. */
    public record Entry(Kind kind, String text, long atMs, int segment) {
        public boolean timed() {
            return atMs >= 0;
        }
    }

    /** {@code problems} holds one note per line kept as text because its time could not be used. */
    public record Script(boolean timed, List<Entry> entries, List<String> problems) {
        public Script {
            entries = List.copyOf(entries);
            problems = List.copyOf(problems);
        }

        public static Script empty() {
            return new Script(false, List.of(), List.of());
        }

        public boolean isEmpty() {
            return entries.stream().noneMatch(entry -> entry.kind() == Kind.TEXT);
        }
    }

    private MonologueParser() {}

    public static Script parse(String raw) {
        String text = raw.startsWith("﻿") ? raw.substring(1) : raw;
        String[] lines = text.split("\r\n|\r|\n", -1);
        List<Entry> entries = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        int firstTimed = -1;
        long lastTime = -1L;
        int segments = 0;
        int segment = -1;
        long segmentStart = -1L;
        for (int number = 0; number < lines.length; number++) {
            String line = clean(lines[number]).trim();
            if (line.isEmpty()) {
                if (segment >= 0) {
                    segment = -1;
                }
                else {
                    entries.add(new Entry(Kind.PAUSE, "", -1L, -1));
                }
                continue;
            }
            if (line.startsWith("#")) {
                continue;
            }
            Matcher header = HEADER.matcher(line);
            if (header.matches()) {
                long start = millis(header.group(1), header.group(2));
                long end = millis(header.group(3), header.group(4));
                if (end > start && start >= lastTime) {
                    if (firstTimed < 0) {
                        firstTimed = entries.size();
                    }
                    lastTime = start;
                    segment = ++segments;
                    segmentStart = start;
                    continue;
                }
                problems.add("line " + (number + 1) + ": a segment that ends before it starts or goes back in time");
            }
            else {
                Matcher stamp = STAMP.matcher(line);
                if (stamp.matches()) {
                    long at = millis(stamp.group(1), stamp.group(2));
                    if (at >= lastTime) {
                        if (firstTimed < 0) {
                            firstTimed = entries.size();
                        }
                        lastTime = at;
                        segment = -1;
                        String said = stamp.group(3).trim();
                        if (!said.isEmpty()) {
                            entries.add(new Entry(Kind.TEXT, cut(said), at, -1));
                        }
                        continue;
                    }
                    problems.add("line " + (number + 1) + ": a stamp that goes back in time");
                }
            }
            entries.add(segment >= 0
                    ? new Entry(Kind.TEXT, cut(line), segmentStart, segment)
                    : new Entry(Kind.TEXT, cut(line), -1L, -1));
        }
        boolean timed = firstTimed >= 0;
        List<Entry> shown = timed ? entries.subList(firstTimed, entries.size()) : entries;
        return new Script(timed, limit(shown), problems);
    }

    // at most MAX_LINES shown lines, without pauses at either end
    private static List<Entry> limit(List<Entry> entries) {
        List<Entry> out = new ArrayList<>();
        int shown = 0;
        for (Entry entry : entries) {
            if (entry.kind() == Kind.TEXT) {
                if (shown == MAX_LINES) {
                    break;
                }
                shown++;
            }
            else if (out.isEmpty() || out.get(out.size() - 1).kind() == Kind.PAUSE) {
                continue;
            }
            out.add(entry);
        }
        while (!out.isEmpty() && out.get(out.size() - 1).kind() == Kind.PAUSE) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    static long millis(String minutes, String seconds) {
        return Integer.parseInt(minutes) * 60_000L + Math.round(Double.parseDouble(seconds) * 1000.0D);
    }

    static String clean(String line) {
        return CONTROL.matcher(FORMATTING.matcher(line.replace('\t', ' ')).replaceAll("")).replaceAll("");
    }

    private static String cut(String line) {
        return line.length() > MAX_LINE_CHARS ? line.substring(0, MAX_LINE_CHARS) : line;
    }
}
