package rotp.addons.novemberrain.rainfx.detect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rotp.core.api.client.render.ShaderPackPrograms;
import rotp.core.api.client.render.ShaderPackPrograms.Blend;
import rotp.core.api.client.render.ShaderPackPrograms.Program;

/**
 * Whether what a shader pack's weather pass draws reaches its final image in clear weather, read from the program texts
 * Iris parsed: which buffers the weather program writes and how (its blend), whether it holds itself back on a weather
 * gate, and whether the programs after it read those buffers only behind such a gate. Gates are rainStrength and
 * wetness, the pack's custom variables built from them, and any program variable assigned from one. Pure; reads no name.
 */
public final class WeatherVisibility {
    /** What the text says about the weather pass in clear weather. */
    public enum Verdict {
        VISIBLE,
        HIDDEN,
        UNDECIDED
    }

    /** What the weather pass leaves in a buffer: colour, only alpha, nothing, or unknown (unreadable blend). */
    public enum Kind {
        COLOUR,
        MASK,
        NONE,
        UNKNOWN
    }

    /** What the later programs do with a written buffer. */
    public enum Status {
        SHOWN,
        GATED,
        UNUSED,
        NONE,
        UNKNOWN
    }

    /** One written buffer: how it is written, what becomes of it and which readers read it behind a gate or not. */
    public record Target(int buffer, Kind kind, Status status, List<String> gated, List<String> ungated) {}

    /** The analysis of one program set: the line logged once per pack load, and its verdict. */
    public record Features(String weather, String sourceHash, List<Target> targets, boolean selfGate,
            boolean unknownBuffers, int customGates, boolean customReadable, Verdict verdict) {

        /** targets, self gate, reads and the verdict: what the fixtures and the live log are compared on. */
        public String summary() {
            StringBuilder out = new StringBuilder("targets=[");
            for (int i = 0; i < targets.size(); i++) {
                Target t = targets.get(i);
                out.append(i == 0 ? "" : ",").append(t.buffer()).append(':').append(t.kind());
            }
            out.append("] selfGate=").append(selfGate ? "yes" : "no");
            for (Target t : targets) {
                if (t.kind() == Kind.NONE || t.kind() == Kind.UNKNOWN) {
                    continue;
                }
                out.append(" reads[").append(t.buffer()).append("]=");
                List<String> parts = new ArrayList<>(2);
                if (!t.gated().isEmpty()) {
                    parts.add("gated:" + counted(t.gated()));
                }
                if (!t.ungated().isEmpty()) {
                    parts.add("ungated:" + counted(t.ungated()));
                }
                out.append(parts.isEmpty() ? "none" : String.join(";", parts));
            }
            if (unknownBuffers) {
                out.append(" drawBuffers=unknown");
            }
            return out.append(" static=").append(verdict).toString();
        }

        /** The weather program and its parsed source's hash, then the summary and the custom variables read. */
        public String logText() {
            String custom = customReadable ? Integer.toString(customGates) : "n/a";
            String start = summary();
            int at = start.indexOf(" static=");
            return "weather=" + weather + "(src#" + sourceHash + ") " + start.substring(0, at) + " custom=" + custom
                    + start.substring(at);
        }
    }

    private static final Set<String> BASE_GATES = Set.of("rainStrength", "wetness");
    private static final int GL_ZERO = 0;
    private static final int GL_ONE = 1;
    /** Iris's own blend for the weather pass when the pack sets none: SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ONE, ONE_MINUS_SRC_ALPHA. */
    private static final int[] DEFAULT_BLEND = {0x0302, 0x0303, 1, 0x0303};
    private static final Pattern OUTPUT = Pattern.compile(
            "layout\\s*\\(\\s*location\\s*=\\s*(\\d+)\\s*\\)\\s*out\\s+vec4\\s+([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern WRITE = Pattern.compile(
            "(gl_FragData\\s*\\[\\s*(\\d+)\\s*\\]|gl_FragColor|\\b[A-Za-z_][A-Za-z0-9_]*\\b)\\s*=(?!=)([^;]*);");
    private static final Pattern ZERO = Pattern.compile(
            "\\s*vec4\\s*\\(\\s*0(?:\\.0*)?\\s*(?:,\\s*0(?:\\.0*)?\\s*){0,3}\\)\\s*");
    private static final Pattern STATEMENT =
            Pattern.compile("\\s*[A-Za-z_][A-Za-z0-9_\\[\\]\\s.]*?([-+*/]?=)(?!=)(.*)$", Pattern.DOTALL);
    private static final Pattern DISCARD = Pattern.compile("\\bdiscard\\s*;");
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private WeatherVisibility() {}

    public static Features analyse(ShaderPackPrograms programs) {
        Optional<Map<String, String>> custom = programs.customVariables();
        Set<String> gates = customGates(custom.orElse(Map.of()));
        int customGates = gates.size() - BASE_GATES.size();
        Optional<Program> weatherProgram = programs.weather();
        if (weatherProgram.isEmpty()) {
            return new Features("none", "-", List.of(), false, false, customGates, custom.isPresent(), Verdict.UNDECIDED);
        }
        Program weather = weatherProgram.get();
        String w = GlslScan.stripComments(weather.source());
        Set<String> wg = GlslScan.taint(w, gates);
        boolean selfGate = selfGated(w, wg);
        Map<Integer, Boolean> zeroOnly = new HashMap<>();
        Map<String, Integer> outputs = outputs(w);
        Matcher write = WRITE.matcher(w);
        while (write.find()) {
            Integer location = location(write, outputs);
            if (location != null) {
                boolean zero = ZERO.matcher(write.group(3)).matches();
                zeroOnly.merge(location, zero, Boolean::logicalAnd);
            }
        }
        List<Program> readers = programs.readers();
        Map<Program, Prepared> prepared = new HashMap<>();
        List<Target> targets = new ArrayList<>();
        List<Integer> drawBuffers = weather.drawBuffers();
        for (int location = 0; location < drawBuffers.size(); location++) {
            int buffer = drawBuffers.get(location);
            Kind kind = Boolean.TRUE.equals(zeroOnly.get(location)) ? Kind.NONE
                    : kindOf(weather.bufferBlends().getOrDefault(buffer, weather.programBlend()));
            if (kind == Kind.NONE || kind == Kind.UNKNOWN) {
                targets.add(new Target(buffer, kind, kind == Kind.NONE ? Status.NONE : Status.UNKNOWN, List.of(), List.of()));
                continue;
            }
            List<String> gated = new ArrayList<>();
            List<String> ungated = new ArrayList<>();
            Map<String, Integer> names = new HashMap<>();
            names.put("colortex" + buffer, buffer);
            GlslScan.ALIASES.forEach((alias, index) -> {
                if (index == buffer) {
                    names.put(alias, buffer);
                }
            });
            for (Program reader : readers) {
                Prepared r = prepared.computeIfAbsent(reader, p -> new Prepared(p, gates));
                for (GlslScan.Read read : GlslScan.reads(r.text, names)) {
                    if (kind == Kind.MASK && !read.takesAlpha()) continue;
                    boolean held = GlslScan.nodeGated(r.text, read.lo(), read.hi(), r.gates, r.functions, 0);
                    (held ? gated : ungated).add(reader.name());
                }
            }
            Status status;
            if (kind == Kind.COLOUR && buffer == 0) {
                // the scene colour: the final pass falls back to it, whatever reads it
                status = Status.SHOWN;
            }
            else if (gated.isEmpty() && ungated.isEmpty()) {
                status = Status.UNUSED;
            }
            else {
                status = gated.isEmpty() ? Status.SHOWN : Status.GATED;
            }
            targets.add(new Target(buffer, kind, status, List.copyOf(gated), List.copyOf(ungated)));
        }
        Verdict verdict = verdict(selfGate, weather.unknownDrawBuffers(), targets);
        return new Features(weather.name(), hash(weather.source()), List.copyOf(targets), selfGate,
                weather.unknownDrawBuffers(), customGates, custom.isPresent(), verdict);
    }

    private static Verdict verdict(boolean selfGate, boolean unknownBuffers, List<Target> targets) {
        if (selfGate) {
            return Verdict.HIDDEN;
        }
        boolean shown = false;
        boolean gated = false;
        for (Target t : targets) {
            if (t.status() == Status.UNKNOWN) {
                return Verdict.UNDECIDED;
            }
            shown |= t.status() == Status.SHOWN;
            gated |= t.status() == Status.GATED;
        }
        if (unknownBuffers) {
            return Verdict.UNDECIDED;
        }
        if (shown && !gated) {
            return Verdict.VISIBLE;
        }
        return gated && !shown ? Verdict.HIDDEN : Verdict.UNDECIDED;
    }

    /** rainStrength and wetness, and every custom variable built from one, to a fixed point. */
    static Set<String> customGates(Map<String, String> custom) {
        Set<String> gates = new HashSet<>(BASE_GATES);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Map.Entry<String, String> entry : custom.entrySet()) {
                if (!gates.contains(entry.getKey()) && GlslScan.hasToken(entry.getValue(), gates)) {
                    gates.add(entry.getKey());
                    changed = true;
                }
            }
        }
        return gates;
    }

    static Kind kindOf(Blend blend) {
        return switch (blend.kind()) {
            case UNREADABLE -> Kind.UNKNOWN;
            case OFF -> Kind.COLOUR;
            case DEFAULT -> kindOf(DEFAULT_BLEND[0], DEFAULT_BLEND[1], DEFAULT_BLEND[2], DEFAULT_BLEND[3]);
            case MODE -> kindOf(blend.srcRgb(), blend.dstRgb(), blend.srcAlpha(), blend.dstAlpha());
        };
    }

    private static Kind kindOf(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        boolean rgb = !(srcRgb == GL_ZERO && dstRgb == GL_ONE);
        boolean alpha = !(srcAlpha == GL_ZERO && dstAlpha == GL_ONE);
        return rgb ? Kind.COLOUR : alpha ? Kind.MASK : Kind.NONE;
    }

    private static Map<String, Integer> outputs(String w) {
        Map<String, Integer> outs = new HashMap<>();
        Matcher m = OUTPUT.matcher(w);
        while (m.find()) {
            outs.put(m.group(2), Integer.parseInt(m.group(1)));
        }
        return outs;
    }

    private static Integer location(Matcher write, Map<String, Integer> outputs) {
        String target = write.group(1);
        if (target.startsWith("gl_FragData")) {
            return Integer.parseInt(write.group(2));
        }
        if (target.equals("gl_FragColor")) {
            return 0;
        }
        return outputs.get(target);
    }

    /**
     * Whether the weather program holds its own output back on a gate: a discard under a gate, an output written under
     * one, or a gate scaling the value written (the output's statement, and back through every assignment to the
     * variables it reads that sets the whole vector or its alpha; a tint of .rgb alone does not count).
     */
    static boolean selfGated(String w, Set<String> wg) {
        Map<String, Integer> outputs = outputs(w);
        List<Integer> statements = new ArrayList<>();
        List<String> work = new ArrayList<>();
        Matcher write = WRITE.matcher(w);
        while (write.find()) {
            if (location(write, outputs) == null || ZERO.matcher(write.group(3)).matches()) {
                continue;
            }
            statements.add(write.start());
            idents(write.group(3), work);
        }
        Set<String> seen = new HashSet<>();
        while (!work.isEmpty()) {
            String v = work.remove(work.size() - 1);
            if (!seen.add(v)) {
                continue;
            }
            Matcher m = Pattern.compile("\\b" + Pattern.quote(v)
                    + "\\b\\s*(\\.([xyzwrgbastpq]+))?\\s*([-+*/]?=)(?!=)([^;]*);").matcher(w);
            while (m.find()) {
                String swizzle = m.group(2);
                if (swizzle != null && swizzle.indexOf('a') < 0 && swizzle.indexOf('w') < 0) continue;
                statements.add(m.start());
                idents(m.group(4), work);
            }
        }
        for (int pos : statements) {
            int[] bounds = GlslScan.statementBounds(w, pos);
            GlslScan.Leading leading = GlslScan.leadingConditions(w, bounds[0], bounds[1]);
            if (gatedConditions(w, bounds[0], leading, wg)) {
                return true;
            }
            if (leading.bodyStart() <= bounds[1] && scaledByGate(w.substring(leading.bodyStart(), bounds[1]), wg)) {
                return true;
            }
        }
        Matcher discard = DISCARD.matcher(w);
        while (discard.find()) {
            int[] bounds = GlslScan.statementBounds(w, discard.start());
            if (gatedConditions(w, bounds[0], GlslScan.leadingConditions(w, bounds[0], bounds[1]), wg)) {
                return true;
            }
        }
        return false;
    }

    private static boolean gatedConditions(String w, int start, GlslScan.Leading leading, Set<String> wg) {
        List<String> conds = new ArrayList<>(leading.conditions());
        conds.addAll(GlslScan.conditionsAround(w, start));
        for (String cond : conds) {
            if (GlslScan.hasToken(cond, wg)) {
                return true;
            }
        }
        return false;
    }

    /** x *= g, x /= g, or a product term holding a gate in x = ... */
    private static boolean scaledByGate(String statement, Set<String> wg) {
        Matcher m = STATEMENT.matcher(statement);
        if (!m.lookingAt()) {
            return false;
        }
        String op = m.group(1);
        String rhs = m.group(2);
        if (op.equals("*=") || op.equals("/=")) {
            return GlslScan.hasToken(rhs, wg);
        }
        if (!op.equals("=")) {
            return false;
        }
        for (int[] term : GlslScan.splitTop(rhs, "+-", false)) {
            String t = rhs.substring(term[0], term[1]);
            List<int[]> factors = GlslScan.splitTop(t, "*/", false);
            if (factors.size() < 2) {
                continue;
            }
            for (int[] f : factors) {
                if (GlslScan.hasToken(t.substring(f[0], f[1]), wg)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void idents(String text, List<String> into) {
        Matcher m = IDENT.matcher(text);
        while (m.find()) {
            into.add(m.group());
        }
    }

    /** Names repeated in a row print once with their count: composite51x2. */
    static String counted(List<String> names) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String name : names) {
            counts.merge(name, 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((name, n) -> out.add(n > 1 ? name + "x" + n : name));
        return String.join(",", out);
    }

    /** A short hash of a parsed source, so log lines of two runs can be matched without a name. */
    static String hash(String source) {
        int h = 0x811C9DC5;
        for (int i = 0; i < source.length(); i++) {
            h ^= source.charAt(i);
            h *= 0x01000193;
        }
        return String.format("%08x", h);
    }

    private static final class Prepared {
        final String text;
        final Set<String> gates;
        final Map<String, GlslScan.Function> functions;

        Prepared(Program program, Set<String> base) {
            text = GlslScan.stripComments(program.source());
            gates = GlslScan.taint(text, base);
            functions = GlslScan.functions(text);
        }
    }
}
