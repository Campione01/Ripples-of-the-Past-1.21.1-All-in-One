package rotp.addons.novemberrain.rainfx.detect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A small scanner over a fragment program's text, enough to tell whether a weather gate reaches a value: statements,
 * the conditions around them, the factors of the term a value sits in, user functions and their parameters, buffer
 * samplings with their swizzles, and the names assigned from a gate. Not a GLSL compiler: what it cannot follow it does
 * not claim. Works on text whose comments are blanked ({@link #stripComments}), offsets unchanged. Pure.
 */
public final class GlslScan {
    static final Set<String> SAMPLERS = Set.of("texture", "texture2D", "texelFetch", "textureLod", "texture2DLod",
            "textureOffset", "texelFetchOffset", "textureGrad", "textureGather", "textureProj");
    /** The legacy names Iris still binds to colour buffers 0-7. */
    static final Map<String, Integer> ALIASES = Map.of("gcolor", 0, "gdepth", 1, "gnormal", 2, "composite", 3,
            "gaux1", 4, "gaux2", 5, "gaux3", 6, "gaux4", 7);
    private static final Set<String> HEADERS = Set.of("if", "while", "for");
    private static final String[] PAIRS = {"&&", "||", "==", "!=", "<=", ">=", "+=", "-=", "*=", "/="};
    private static final String TERM_SEPARATORS = ",+-<>?:=&|";
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern LEADING = Pattern.compile("\\s*(?:else\\s+)?(if|while|for)\\s*\\(");
    private static final Pattern SWIZZLE = Pattern.compile("\\.[xyzwrgbastpq]+");
    private static final Pattern READ_SWIZZLE = Pattern.compile("\\s*\\.([xyzwrgbastpq]+)");
    private static final Pattern CALL = Pattern.compile("\\b([A-Za-z_][A-Za-z0-9_]*)\\s*\\(");
    private static final Pattern FUNCTION =
            Pattern.compile("\\b[A-Za-z_][A-Za-z0-9_]*\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*\\(([^()]*)\\)\\s*\\{");
    private static final Pattern ASSIGNMENT =
            Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)\\s*(?:\\.[a-z]+)?\\s*[-+*/]?=(?!=)([^;]*);");

    /** A user function: its parameter names and the offsets of its body's braces. */
    record Function(List<String> params, int open, int close) {}

    /** A sampling of a buffer: which buffer, its span (call and swizzle) and its swizzle ("" for none). */
    record Read(int buffer, int lo, int hi, String swizzle) {
        boolean takesAlpha() {
            return swizzle.indexOf('a') >= 0 || swizzle.indexOf('w') >= 0;
        }
    }

    private GlslScan() {}

    /** The text with every comment replaced by spaces (line breaks kept), so offsets stay the same. */
    public static String stripComments(String s) {
        char[] out = s.toCharArray();
        int n = s.length();
        int i = 0;
        while (i < n) {
            if (s.startsWith("//", i)) {
                int j = s.indexOf('\n', i);
                j = j < 0 ? n : j;
                for (int k = i; k < j; k++) {
                    out[k] = ' ';
                }
                i = j;
            }
            else if (s.startsWith("/*", i)) {
                int j = s.indexOf("*/", i + 2);
                j = j < 0 ? n : j + 2;
                for (int k = i; k < j; k++) {
                    if (out[k] != '\n') {
                        out[k] = ' ';
                    }
                }
                i = j;
            }
            else {
                i++;
            }
        }
        return new String(out);
    }

    static int matchParen(String s, int open) {
        int depth = 0;
        for (int j = open; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '(') {
                depth++;
            }
            else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return j;
                }
            }
        }
        return -1;
    }

    static int matchOpen(String s, int close, char open, char shut) {
        int depth = 0;
        for (int i = close; i >= 0; i--) {
            char c = s.charAt(i);
            if (c == shut) {
                depth++;
            }
            else if (c == open) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    static boolean hasToken(String text, Set<String> names) {
        Matcher m = IDENT.matcher(text);
        while (m.find()) {
            if (names.contains(m.group())) {
                return true;
            }
        }
        return false;
    }

    /** The statement around an offset: from after the last ';', '{' or '}' outside parentheses to its ';'. */
    static int[] statementBounds(String s, int pos) {
        int depth = 0;
        int i = pos;
        while (i > 0) {
            char c = s.charAt(i - 1);
            if (c == ')') {
                depth++;
            }
            else if (c == '(') {
                if (depth != 0) {
                    depth--;
                }
            }
            else if (depth == 0 && (c == ';' || c == '{' || c == '}')) {
                break;
            }
            i--;
        }
        depth = 0;
        int j = pos;
        while (j < s.length()) {
            char c = s.charAt(j);
            if (c == '(') {
                depth++;
            }
            else if (c == ')') {
                depth--;
            }
            else if (depth <= 0 && c == ';') {
                break;
            }
            j++;
        }
        return new int[] {i, j};
    }

    /** The conditions of the if/while/for headers that open a statement (unbraced nesting), and where its body starts. */
    static Leading leadingConditions(String s, int start, int end) {
        List<String> conds = new ArrayList<>();
        int i = start;
        Matcher m = LEADING.matcher(s);
        while (true) {
            m.region(i, s.length());
            if (!m.lookingAt() || m.end() > end) {
                return new Leading(conds, i);
            }
            int close = matchParen(s, m.end() - 1);
            if (close < 0) {
                return new Leading(conds, i);
            }
            conds.add(s.substring(m.end(), close));
            i = close + 1;
        }
    }

    record Leading(List<String> conditions, int bodyStart) {}

    /** The conditions of every braced block around an offset (and the if of an else block), innermost first. */
    static List<String> conditionsAround(String s, int pos) {
        List<String> conds = new ArrayList<>();
        int depth = 0;
        int i = pos;
        while (i > 0) {
            i--;
            char c = s.charAt(i);
            if (c == '}') {
                depth++;
            }
            else if (c == '{') {
                if (depth > 0) {
                    depth--;
                    continue;
                }
                String head = stripEnd(s.substring(0, i));
                if (head.endsWith(")")) {
                    int op = matchOpen(head, head.length() - 1, '(', ')');
                    if (op >= 0 && HEADERS.contains(lastIdent(head, op))) {
                        conds.add(head.substring(op + 1, head.length() - 1));
                        int[] bounds = statementBounds(s, op);
                        conds.addAll(leadingConditions(s, bounds[0], op).conditions());
                    }
                }
                else if (head.endsWith("else")) {
                    String prev = stripEnd(head.substring(0, head.length() - 4));
                    if (prev.endsWith("}")) {
                        int ob = matchOpen(prev, prev.length() - 1, '{', '}');
                        if (ob >= 0) {
                            String ph = stripEnd(prev.substring(0, ob));
                            if (ph.endsWith(")")) {
                                int op = matchOpen(ph, ph.length() - 1, '(', ')');
                                if (op >= 0) {
                                    conds.add(ph.substring(op + 1, ph.length() - 1));
                                }
                            }
                        }
                    }
                }
            }
        }
        return conds;
    }

    /** Spans of text split at depth 0 by single characters of {@code singles} and, when {@code pairs}, by PAIRS. */
    static List<int[]> splitTop(String text, String singles, boolean pairs) {
        List<int[]> parts = new ArrayList<>();
        int depth = 0;
        int last = 0;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '(' || c == '[') {
                depth++;
            }
            else if (c == ')' || c == ']') {
                depth--;
            }
            else if (depth == 0) {
                if (pairs && isPair(text, i)) {
                    parts.add(new int[] {last, i});
                    i += 2;
                    last = i;
                    continue;
                }
                if (singles.indexOf(c) >= 0) {
                    if ((c == '+' || c == '-') && unary(text, i)) {
                        i++;
                        continue;
                    }
                    parts.add(new int[] {last, i});
                    last = i + 1;
                }
            }
            i++;
        }
        parts.add(new int[] {last, text.length()});
        return parts;
    }

    private static boolean isPair(String text, int i) {
        for (String pair : PAIRS) {
            if (text.startsWith(pair, i)) {
                return true;
            }
        }
        return false;
    }

    /** A sign, not an operator: at the start, after an operator, or in an exponent (1.0e-3). */
    private static boolean unary(String text, int i) {
        int k = i - 1;
        while (k >= 0 && Character.isWhitespace(text.charAt(k))) {
            k--;
        }
        if (k < 0) {
            return true;
        }
        char p = text.charAt(k);
        if ("(,=*/+-<>?:!&|".indexOf(p) >= 0) {
            return true;
        }
        return (p == 'e' || p == 'E') && k > 0 && (Character.isDigit(text.charAt(k - 1)) || text.charAt(k - 1) == '.');
    }

    /** Whether, in a group's text, another factor of the product the node [lo, hi) sits in names a gate. */
    static boolean factorGated(String text, int lo, int hi, Set<String> gates) {
        for (int[] part : splitTop(text, TERM_SEPARATORS, true)) {
            if (part[0] <= lo && hi <= part[1]) {
                String segment = text.substring(part[0], part[1]);
                for (int[] factor : splitTop(segment, "*/", false)) {
                    int fa = factor[0] + part[0];
                    int fb = factor[1] + part[0];
                    if (fa <= lo && hi <= fb) {
                        continue;
                    }
                    if (hasToken(text.substring(fa, fb), gates)) {
                        return true;
                    }
                }
                return false;
            }
        }
        return false;
    }

    /** Whether a gate multiplies the node, climbing out of each enclosing parenthesis up to the statement. */
    static boolean termGated(String s, int lo, int hi, Set<String> gates) {
        int[] bounds = statementBounds(s, lo);
        int st = bounds[0];
        int en = bounds[1];
        while (true) {
            int op = -1;
            int depth = 0;
            for (int i = lo - 1; i >= st; i--) {
                char c = s.charAt(i);
                if (c == ')') {
                    depth++;
                }
                else if (c == '(') {
                    if (depth == 0) {
                        op = i;
                        break;
                    }
                    depth--;
                }
            }
            if (op < 0) {
                int body = leadingConditions(s, st, en).bodyStart();
                if (body > en) {
                    return false;
                }
                return factorGated(s.substring(body, en), lo - body, hi - body, gates);
            }
            int cl = matchParen(s, op);
            if (cl < 0) {
                return false;
            }
            if (factorGated(s.substring(op + 1, cl), lo - op - 1, hi - op - 1, gates)) {
                return true;
            }
            int name = identBefore(s, op);
            lo = name >= 0 ? name : op;
            hi = cl + 1;
            Matcher sw = SWIZZLE.matcher(s);
            sw.region(hi, s.length());
            if (sw.lookingAt()) {
                hi = sw.end();
            }
        }
    }

    /** The user functions of a source by name. */
    static Map<String, Function> functions(String s) {
        Map<String, Function> out = new HashMap<>();
        Matcher m = FUNCTION.matcher(s);
        while (m.find()) {
            String name = m.group(1);
            if (HEADERS.contains(name)) {
                continue;
            }
            List<String> params = new ArrayList<>();
            for (String p : m.group(2).split(",", -1)) {
                String[] words = p.trim().split("\\s+");
                params.add(words.length == 0 ? "" : words[words.length - 1]);
            }
            int ob = m.end() - 1;
            int depth = 0;
            for (int j = ob; j < s.length(); j++) {
                char c = s.charAt(j);
                if (c == '{') {
                    depth++;
                }
                else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        out.put(name, new Function(params, ob, j));
                        break;
                    }
                }
            }
        }
        return out;
    }

    /**
     * Whether a gate holds a node back: in a condition around its statement, as another factor of its product, or, for
     * an argument of a user function, the same for that parameter inside the function (one level).
     */
    static boolean nodeGated(String s, int lo, int hi, Set<String> gates, Map<String, Function> funcs, int level) {
        int[] bounds = statementBounds(s, lo);
        int st = bounds[0];
        List<String> conds = new ArrayList<>(leadingConditions(s, st, bounds[1]).conditions());
        conds.addAll(conditionsAround(s, st));
        for (String cond : conds) {
            if (hasToken(cond, gates)) {
                return true;
            }
        }
        if (termGated(s, lo, hi, gates)) {
            return true;
        }
        return level == 0 && calleeGated(s, lo, st, gates, funcs);
    }

    private static boolean calleeGated(String s, int lo, int st, Set<String> gates, Map<String, Function> funcs) {
        int d = 0;
        for (int i = lo - 1; i >= st; i--) {
            char c = s.charAt(i);
            if (c == ')') {
                d++;
            }
            else if (c == '(') {
                if (d == 0) {
                    int nameStart = identBefore(s, i);
                    Function f = nameStart >= 0 ? funcs.get(s.substring(nameStart, trimEnd(s, i))) : null;
                    int cl = matchParen(s, i);
                    if (f == null || cl < 0) {
                        return false;
                    }
                    List<int[]> args = splitTop(s.substring(i + 1, cl), ",", false);
                    int at = lo - i - 1;
                    int index = -1;
                    for (int k = 0; k < args.size(); k++) {
                        if (args.get(k)[0] <= at && at < args.get(k)[1] + 1) {
                            index = k;
                            break;
                        }
                    }
                    if (index < 0 || index >= f.params().size() || f.params().get(index).isEmpty()) {
                        return false;
                    }
                    Matcher pm = Pattern.compile("\\b" + Pattern.quote(f.params().get(index)) + "\\b")
                            .matcher(s.substring(f.open(), f.close()));
                    while (pm.find()) {
                        if (nodeGated(s, f.open() + pm.start(), f.open() + pm.end(), gates, funcs, 1)) {
                            return true;
                        }
                    }
                    return false;
                }
                d--;
            }
        }
        return false;
    }

    /** The gate names of a source: the given ones and every name assigned from one, to a fixed point. */
    static Set<String> taint(String s, Set<String> gates) {
        Set<String> g = new HashSet<>(gates);
        boolean changed = true;
        while (changed) {
            changed = false;
            Matcher m = ASSIGNMENT.matcher(s);
            while (m.find()) {
                if (!g.contains(m.group(1)) && hasToken(m.group(2), g)) {
                    g.add(m.group(1));
                    changed = true;
                }
            }
        }
        return g;
    }

    /** Every sampling of the named buffers (name to buffer number). */
    static List<Read> reads(String s, Map<String, Integer> buffers) {
        List<Read> out = new ArrayList<>();
        Matcher m = CALL.matcher(s);
        while (m.find()) {
            if (!SAMPLERS.contains(m.group(1))) {
                continue;
            }
            int op = m.end() - 1;
            int cl = matchParen(s, op);
            if (cl < 0) {
                continue;
            }
            String first = s.substring(op + 1, cl).split(",", -1)[0].trim();
            Integer buffer = buffers.get(first);
            if (buffer == null) {
                continue;
            }
            Matcher sw = READ_SWIZZLE.matcher(s);
            sw.region(cl + 1, s.length());
            boolean swizzled = sw.lookingAt();
            out.add(new Read(buffer, m.start(), swizzled ? sw.end() : cl + 1, swizzled ? sw.group(1) : ""));
        }
        return out;
    }

    /** The start of the identifier right before an offset (spaces allowed between), or -1. */
    static int identBefore(String s, int at) {
        int end = trimEnd(s, at);
        int start = end;
        while (start > 0 && isIdentPart(s.charAt(start - 1))) {
            start--;
        }
        while (start < end && Character.isDigit(s.charAt(start))) {
            start++;
        }
        return start < end ? start : -1;
    }

    /** The last identifier anywhere before an offset, or "". */
    private static String lastIdent(String s, int at) {
        int end = at;
        while (end > 0) {
            while (end > 0 && !isIdentPart(s.charAt(end - 1))) {
                end--;
            }
            int start = end;
            while (start > 0 && isIdentPart(s.charAt(start - 1))) {
                start--;
            }
            int first = start;
            while (first < end && Character.isDigit(s.charAt(first))) {
                first++;
            }
            if (first < end) {
                return s.substring(first, end);
            }
            end = start;
        }
        return "";
    }

    private static int trimEnd(String s, int at) {
        int end = at;
        while (end > 0 && Character.isWhitespace(s.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    private static String stripEnd(String s) {
        return s.substring(0, trimEnd(s, s.length()));
    }

    private static boolean isIdentPart(char c) {
        return c == '_' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9';
    }
}
