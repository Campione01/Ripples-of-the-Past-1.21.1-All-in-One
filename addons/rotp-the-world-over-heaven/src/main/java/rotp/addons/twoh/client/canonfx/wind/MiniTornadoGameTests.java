package rotp.addons.twoh.client.canonfx.wind;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.wind.real.RealMiniTornadoMath;

/**
 * UF4-CG-D02: the Heaven Armament barrage's mini tornado in the look the owner approved (CANON-FX.md 13.2 and 13.7;
 * the owner, 2026-11-26: lighter, not earth-yellow, no gold light inside, clearer whirlwind lines; classic white-grey).
 * Classic: the whirlwind's column made small (3.5 high, 60 motes, a turn in 6 ticks) in three white-grey tones and
 * nothing of the ground's colour, thinned near the eye, lit by the world. Realistic: a faint pale cool air with no light
 * of its own and four crisp spiral lines. The client classes cannot load on the GameTest server, so the wiring is read
 * from their class files; the shader from the resources. {@link Built} is what the tests look at.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MiniTornadoGameTests {
    static final int[] OWNER_TONES = {0xE8F0F2, 0xB9C3C8, 0x8E989E};
    static final long[] SEEDS = {7L, 123456789L, -42L, 2026L};
    static final float LIVE = 30.0F;
    static final float R = 1.5F;

    private MiniTornadoGameTests() {}

    @GameTest(template = "empty")
    public static void miniClassicIsWhiteGreyOnly(GameTestHelper helper) {
        int[] palette = Built.palette();
        helper.assertTrue(palette.length == OWNER_TONES.length, "The classic mini tornado has " + palette.length + " tones, not 3");
        for (int i = 0; i < Math.min(palette.length, OWNER_TONES.length); i++) {
            helper.assertTrue(palette[i] == OWNER_TONES[i], String.format("Classic tone %d is #%06X, not the owner's #%06X", i,
                    palette[i], OWNER_TONES[i]));
        }
        for (int rgb : palette) {
            int r = (rgb >> 16) & 255;
            int g = (rgb >> 8) & 255;
            int b = rgb & 255;
            helper.assertTrue(b >= g && g >= r && b - r <= 0x14, String.format("Classic tone #%06X is not a cool grey", rgb));
        }
        int[] counts = new int[palette.length];
        int all = 0;
        for (long seed = 0; seed < 200; seed++) {
            for (int rgb : Built.columnColours(seed, R, 12.0F)) {
                int k = indexOf(OWNER_TONES, rgb);
                helper.assertTrue(k >= 0, String.format("A column mote is #%06X, outside the three white-grey tones", rgb));
                counts[k]++;
                all++;
            }
        }
        double[] share = {0.4, 0.4, 0.2};
        for (int k = 0; k < Math.min(counts.length, share.length); k++) {
            double got = counts[k] / (double) all;
            helper.assertTrue(Math.abs(got - share[k]) <= 0.025, String.format("Tone %d takes %.3f of the column's motes, not %.1f",
                    k, got, share[k]));
        }
        for (int rgb : Built.otherColours()) {
            helper.assertTrue(indexOf(OWNER_TONES, rgb) >= 0, String.format(
                    "The ring, an arc or a held body's mote is #%06X, outside the three white-grey tones", rgb));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void miniClassicIsTheSmallWhirlwind(GameTestHelper helper) {
        helper.assertTrue(Built.height() == WindShapes.COLUMN_HEIGHT / 2.0F, "The mini column is " + Built.height()
                + " blocks high, not half the whirlwind's");
        helper.assertTrue(Built.moteCount() == WindShapes.MOTES / 2, "The mini column has " + Built.moteCount()
                + " motes, not half the whirlwind's");
        helper.assertTrue(Built.turnTicks() == 6.0F, "The mini column turns once in " + Built.turnTicks() + " ticks, not 6");
        helper.assertTrue(Built.arcs() == 2, "The mini column has " + Built.arcs() + " wind arcs, not 2");
        for (float t = -1.0F; t <= LIVE + 1.0F; t += 0.25F) {
            helper.assertTrue(Math.abs(Built.fade(t, LIVE) - WindShapes.columnFade(t, LIVE)) < 1.0E-6F,
                    "The mini column's fade at tick " + t + " is not the whirlwind column's");
        }
        helper.assertTrue(Built.reach(0.0F) < Built.reach(1.0F) && Built.reach(1.0F) < Built.reach(2.0F),
                "The mini column does not rise from the ground over its first ticks");
        helper.assertTrue(Math.abs(Built.reach(3.0F) - Built.height()) < 1.0E-6F, "The mini column is not at full height after 3 ticks");
        for (long seed : SEEDS) {
            for (float t : new float[] {2.0F, 12.3F, 25.0F}) {
                float[] m = Built.motes(seed, R, t);
                for (int i = 0; i < m.length / 5; i++) {
                    double axis = Math.hypot(m[i * 5], m[i * 5 + 1]);
                    float h = m[i * 5 + 2];
                    helper.assertTrue(h >= 0.0F && h <= Built.height(), "Mini mote " + i + " is at height " + h);
                    helper.assertTrue(axis >= 0.4 * R && axis <= 1.2 * R, "Mini mote " + i + " is " + axis + " from the axis");
                }
                float[] later = Built.motes(seed, R, t + 0.5F);
                for (int i = 0; i < m.length / 5; i++) {
                    double rise = later[i * 5 + 2] - m[i * 5 + 2];
                    if (rise < 0.0) {
                        rise += Built.height();
                    }
                    helper.assertTrue(Math.abs(rise - 0.5 * Built.rise()) < 1.0E-3, "Mini mote " + i + " rose " + rise
                            + " in half a tick");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void miniClassicThinsNearTheEye(GameTestHelper helper) {
        for (int i = 0; i <= 8; i++) {
            double d = i / 10.0;
            helper.assertTrue(Built.eyeFade(d) == 0.0F, "A mini mote " + d + " block from the eye still shows (" + Built.eyeFade(d) + ")");
        }
        for (int i = 0; i <= 12; i++) {
            double d = 1.61 + i / 5.0;
            helper.assertTrue(Built.eyeFade(d) == 1.0F, "A mini mote " + d + " blocks from the eye is thinned (" + Built.eyeFade(d) + ")");
        }
        float last = -1.0F;
        for (int i = 0; i <= 40; i++) {
            double d = i / 20.0;
            float k = Built.eyeFade(d);
            helper.assertTrue(k >= last, "The eye fade falls again at " + d);
            last = k;
        }
        helper.assertTrue(Built.eyeFade(1.2) > 0.3F && Built.eyeFade(1.2) < 0.7F, "The eye fade is not halfway at 1.2 blocks");
        helper.assertTrue(Built.eyeCut() > 0.0F && Built.eyeCut() <= 0.05F, "Faded mini motes are not dropped under " + Built.eyeCut());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void miniRealisticIsPaleCoolAir(GameTestHelper helper) {
        String shader = text(Built.REAL_SHADER);
        helper.assertTrue(shader != null, "The realistic mini tornado's shader " + Built.REAL_SHADER + " is not shipped");
        float[] air = vec3(shader, Built.AIR_CONST);
        helper.assertTrue(air != null, "The realistic mini tornado's shader has no " + Built.AIR_CONST);
        helper.assertTrue(air[2] >= air[1] && air[1] >= air[0], String.format(
                "The realistic air (%.3f, %.3f, %.3f) is warm (earth-yellow or gold), not a cool white-grey", air[0], air[1], air[2]));
        helper.assertTrue(air[0] >= 0.35F && air[2] / air[0] <= 1.2F, String.format(
                "The realistic air (%.3f, %.3f, %.3f) is not a pale white-grey", air[0], air[1], air[2]));
        for (String own : List.of("REALFX_SHADOW", "REALFX_POINT_LIGHT", "REALFX_EMISSION")) {
            helper.assertTrue(!shader.contains("#define " + own), "The realistic mini tornado's shader defines " + own);
        }
        int[] rgb = Built.airRgb();
        helper.assertTrue(rgb.length == 1, "The realistic mini tornado has no air colour");
        int r = (rgb[0] >> 16) & 255;
        int g = (rgb[0] >> 8) & 255;
        int b = rgb[0] & 255;
        helper.assertTrue(b >= g && g >= r && r >= 0xD0, String.format("The realistic air #%06X is not a pale cool white-grey", rgb[0]));
        float[] lineDay = Built.lineColour(new float[] {0.35F, 0.85F, 0.4F}, new float[] {1.55F, 1.45F, 1.25F},
                new float[] {0.30F, 0.36F, 0.46F});
        helper.assertTrue(lineDay[2] >= lineDay[0], "The spiral lines are warmer than the air");
        float[] lineNight = Built.lineColour(new float[] {-0.3F, 0.8F, 0.3F}, new float[] {0.06F, 0.07F, 0.11F},
                new float[] {0.035F, 0.04F, 0.07F});
        helper.assertTrue(lineNight[0] < 0.15F * lineDay[0] && lineNight[2] < 0.25F * lineDay[2],
                "The spiral lines do not darken at night (they would read as light of their own)");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void miniRealisticHasFourCrispSpiralLines(GameTestHelper helper) {
        helper.assertTrue(Built.lineCount() == 4, "The realistic mini tornado has " + Built.lineCount() + " spiral lines, not 4");
        for (long seed : SEEDS) {
            List<float[]> segs = Built.lines(R, 12.0F, LIVE, seed);
            helper.assertTrue(segs.size() == 4 * 28, "Seed " + seed + ": " + segs.size() + " line segments, not 4 lines of 16 + 2 x 6");
            for (int line = 0; line < segs.size() / 28; line++) {
                double turned = 0.0;
                double lastAngle = Double.NaN;
                float lastWidth = Float.MAX_VALUE;
                for (int j = 0; j < 16; j++) {
                    float[] s = segs.get(line * 28 + j);
                    helper.assertTrue(s[6] > 0.0F && s[6] <= 0.02F, "A spiral line is " + s[6] + " blocks wide, not crisp");
                    helper.assertTrue(s[6] <= lastWidth, "A spiral line widens with height");
                    lastWidth = s[6];
                    double a = Math.atan2(s[2], s[0]);
                    if (!Double.isNaN(lastAngle)) {
                        turned += Math.IEEEremainder(a - lastAngle, 2.0 * Math.PI);
                    }
                    lastAngle = a;
                }
                float[] first = segs.get(line * 28);
                float[] top = segs.get(line * 28 + 15);
                double climb = top[1] - first[1];
                helper.assertTrue(climb > 1.5, "Seed " + seed + " line " + line + " climbs only " + climb);
                helper.assertTrue(Math.abs(turned / climb - 1.5) < 0.05, "Seed " + seed + " line " + line + " turns "
                        + turned / climb + " rad a block, not 1.5");
                for (int sgn = 0; sgn < 2; sgn++) {
                    float[] tip = segs.get(line * 28 + 16 + sgn * 6 + 5);
                    helper.assertTrue(tip[8] < 1.0E-6F, "A split branch does not fade to nothing at its tip");
                }
            }
            double[] start = new double[4];
            for (int line = 0; line < 4 && line * 28 < segs.size(); line++) {
                float[] s = segs.get(line * 28);
                start[line] = Math.atan2(s[2], s[0]);
            }
            for (int line = 1; line < 4; line++) {
                double gap = Math.IEEEremainder(start[line] - start[line - 1], 2.0 * Math.PI);
                helper.assertTrue(Math.abs(gap - Math.PI / 2) < 0.4, "Seed " + seed + ": lines " + (line - 1) + " and " + line
                        + " are " + gap + " rad apart, not a quarter turn");
            }
        }
        helper.assertTrue(Built.holdLines(new double[] {0.0, 1.0, 0.0}, 0.3, 1.0, 12.0F, LIVE).size() == 16,
                "A held body has no two ring arcs of 8 segments");
        helper.assertTrue(Built.holdLines(new double[] {0.0, 0.0, 0.0}, 0.3, 0.0, 12.0F, LIVE).isEmpty(),
                "A body on the ground gets ring arcs");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void miniRealisticShaderMatchesTheMath(GameTestHelper helper) {
        String shader = text(Built.MINI_SHADER);
        helper.assertTrue(shader != null, "The realistic mini tornado's shader " + Built.MINI_SHADER + " is not shipped");
        float[][] pairs = {
                {num(shader, "MINI_H"), Built.height()},
                {num(shader, "RISE"), Built.rise()},
                {num(shader, "NOISE_TWIST"), Built.twist()},
                {num(shader, "LINE_TWIST"), Built.lineTwist()},
                {num(shader, "TAIL"), Built.tail()},
                {num(shader, "FRONT"), Built.front()}};
        String[] names = {"MINI_H", "RISE", "NOISE_TWIST", "LINE_TWIST", "TAIL", "FRONT"};
        for (int i = 0; i < pairs.length; i++) {
            helper.assertTrue(Math.abs(pairs[i][0] - pairs[i][1]) < 1.0E-6F, "The shader's " + names[i] + " is " + pairs[i][0]
                    + ", the math's " + pairs[i][1]);
        }
        float[] air = vec3(shader, "AIR_ALB");
        float[] ground = vec3(shader, "GROUND_ALB");
        float[] airMath = Built.airAlbedo();
        float[] groundMath = Built.groundAlbedo();
        for (int c = 0; c < 3; c++) {
            helper.assertTrue(air != null && Math.abs(air[c] - airMath[c]) < 1.0E-6F, "The shader's AIR_ALB is not the math's");
            helper.assertTrue(ground != null && Math.abs(ground[c] - groundMath[c]) < 1.0E-6F, "The shader's GROUND_ALB is not the math's");
        }
        helper.assertTrue(Math.abs(Built.boxHalf(R) - (R * 1.25F + 0.25F)) < 1.0E-6F && shader.contains("Radius * 1.25 + 0.25"),
                "The volume box and the shader's cylinder are not the same");
        helper.assertTrue(shader.contains("smoothstep(" + f1(Built.nearFadeIn()) + ", " + f1(Built.nearFadeOut()) + ", eye)")
                && shader.contains("eye <= " + f1(Built.nearFadeIn())), "The shader's thinning near the eye is not the lines'");
        for (int i = 0; i < Built.lineCount(); i++) {
            helper.assertTrue(shader.contains("uniform vec3 Line" + i + ";"), "The shader has no Line" + i);
        }
        for (int i = 0; i < Built.heldCount(); i++) {
            helper.assertTrue(shader.contains("uniform vec4 Held" + i + ";"), "The shader has no Held" + i);
        }
        helper.assertTrue(shader.contains("uniform vec4 HeldW;"), "The shader has no HeldW");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void miniWiringDrawsTheMiniBranch(GameTestHelper helper) {
        String wind = "rotp/addons/twoh/client/canonfx/wind/";
        Pool fx = pool(wind + "WhirlwindFx");
        helper.assertTrue(fx != null, "WhirlwindFx is not in the jar");
        helper.assertTrue(fx.members().contains("rotp/addons/twoh/fx/WhirlwindFxOptions.mini:()Z"),
                "The classic whirlwind does not keep the message's mini flag");
        helper.assertTrue(fx.classes().contains(wind + "MiniTornadoShapes"), "The classic whirlwind does not draw the mini shapes");
        helper.assertTrue(fx.classes().contains(wind + "MiniTornadoLit"), "The classic mini tornado is not lit by the world");
        helper.assertTrue(calls(fx, "render").stream().anyMatch(c -> c.startsWith(wind + "WhirlwindFx.mini:")),
                "The classic whirlwind's render never calls its mini branch");
        Set<String> path = reach(fx, wind + "WhirlwindFx", "mini");
        List<String> bright = fullBright(path);
        helper.assertTrue(bright.isEmpty(), "The classic mini tornado still draws full bright through " + bright);
        helper.assertTrue(path.stream().anyMatch(c -> c.startsWith(wind + "MiniTornadoLit.squareAt:"))
                && path.stream().anyMatch(c -> c.startsWith(wind + "MiniTornadoLit.groundAnnulus:")),
                "The classic mini tornado's motes and ground ring are not drawn lit by the world");
        Pool lit = pool(wind + "MiniTornadoLit");
        helper.assertTrue(lit != null, "MiniTornadoLit is not in the jar");
        helper.assertTrue(lit.utf8().contains("getLightColor"), "The classic mini tornado does not take the world's light");
        helper.assertTrue(!lit.ints().contains(15728880), "The classic mini tornado still writes full bright");
        List<String> litBright = fullBright(reach(lit, wind + "MiniTornadoLit", "squareAt", "groundAnnulus"));
        helper.assertTrue(litBright.isEmpty(), "MiniTornadoLit hands its quads to " + litBright);
        Pool real = pool(wind + "real/RealWhirlwind");
        helper.assertTrue(real != null, "RealWhirlwind is not in the jar");
        helper.assertTrue(real.strings().contains("whirlwind_mini"), "The realistic whirlwind does not load whirlwind_mini");
        helper.assertTrue(real.members().contains(wind + "WhirlwindFx$Wind.mini:()Z")
                && real.classes().contains(wind + "real/RealMiniTornado"), "The realistic whirlwind has no mini branch");
        Pool mini = pool(wind + "real/RealMiniTornado");
        helper.assertTrue(mini != null, "RealMiniTornado is not in the jar");
        helper.assertTrue(mini.strings().contains("whirlwind_mini") && mini.utf8().contains("lineGlow"),
                "The realistic mini tornado does not draw its air pass and its lines");
        Pool budget = pool("rotp/addons/twoh/client/canonfx/real/RealFxBudget");
        helper.assertTrue(budget != null && budget.strings().contains("whirlwind_mini"),
                "The mini tornado is not counted in the whirlwind volume cap");
        helper.succeed();
    }

    // ---- reading the jar ----

    static int indexOf(int[] values, int v) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == v) {
                return i;
            }
        }
        return -1;
    }

    static String text(String resource) {
        try (InputStream in = MiniTornadoGameTests.class.getResourceAsStream(resource)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
        catch (IOException e) {
            throw new IllegalStateException(resource, e);
        }
    }

    static float num(String shader, String name) {
        Matcher m = Pattern.compile("const float " + name + " = ([-0-9.eE]+);").matcher(shader);
        return m.find() ? Float.parseFloat(m.group(1)) : Float.NaN;
    }

    static float[] vec3(String shader, String name) {
        if (shader == null) {
            return null;
        }
        Matcher m = Pattern.compile("const vec3 " + name + " = vec3\\(([-0-9.eE]+), ([-0-9.eE]+), ([-0-9.eE]+)\\);").matcher(shader);
        return m.find() ? new float[] {Float.parseFloat(m.group(1)), Float.parseFloat(m.group(2)), Float.parseFloat(m.group(3))} : null;
    }

    static String f1(float v) {
        return Float.toString(v);
    }

    /**
     * A class file's constant pool: its UTF-8 entries, its int constants, its string constants, the classes it names and
     * the members it uses as owner.name:descriptor; and per method name (overloads together) the methods its bytecode
     * invokes, as owner.name:descriptor.
     */
    record Pool(Set<String> utf8, Set<Integer> ints, Set<String> strings, Set<String> classes, Set<String> members,
                Map<String, Set<String>> calls) {}

    static Set<String> calls(Pool pool, String method) {
        return pool.calls().getOrDefault(method, Set.of());
    }

    /** What the named methods invoke, following the calls into the class's own methods. */
    static Set<String> reach(Pool pool, String owner, String... methods) {
        Set<String> out = new HashSet<>();
        Set<String> seen = new HashSet<>();
        Deque<String> todo = new ArrayDeque<>(List.of(methods));
        while (!todo.isEmpty()) {
            String m = todo.pop();
            if (!seen.add(m)) {
                continue;
            }
            for (String c : calls(pool, m)) {
                out.add(c);
                if (c.startsWith(owner + ".")) {
                    todo.push(c.substring(owner.length() + 1, c.indexOf(':')));
                }
            }
        }
        return out;
    }

    /** The calls that draw through FxDraw, whose vertices are full bright (its argb is only a colour). */
    static List<String> fullBright(Set<String> calls) {
        String fxDraw = "rotp/addons/twoh/client/canonfx/FxDraw.";
        return calls.stream().filter(c -> c.startsWith(fxDraw) && !c.startsWith(fxDraw + "argb:")).sorted().toList();
    }

    static Pool pool(String internalName) {
        try (InputStream raw = MiniTornadoGameTests.class.getResourceAsStream("/" + internalName + ".class")) {
            if (raw == null) {
                return null;
            }
            DataInputStream in = new DataInputStream(new BufferedInputStream(raw));
            if (in.readInt() != 0xCAFEBABE) {
                throw new IOException("not a class file");
            }
            in.readUnsignedShort();
            in.readUnsignedShort();
            int n = in.readUnsignedShort();
            int[] tag = new int[n];
            int[] a = new int[n];
            int[] b = new int[n];
            String[] text = new String[n];
            Set<Integer> ints = new HashSet<>();
            for (int i = 1; i < n; i++) {
                tag[i] = in.readUnsignedByte();
                switch (tag[i]) {
                    case 1 -> text[i] = in.readUTF();
                    case 3 -> ints.add(in.readInt());
                    case 4 -> in.readInt();
                    case 5, 6 -> {
                        in.readLong();
                        i++;
                    }
                    case 7, 8, 16, 19, 20 -> a[i] = in.readUnsignedShort();
                    case 9, 10, 11, 12, 17, 18 -> {
                        a[i] = in.readUnsignedShort();
                        b[i] = in.readUnsignedShort();
                    }
                    case 15 -> {
                        in.readUnsignedByte();
                        a[i] = in.readUnsignedShort();
                    }
                    default -> throw new IOException("constant tag " + tag[i]);
                }
            }
            Set<String> utf8 = new HashSet<>();
            Set<String> strings = new HashSet<>();
            Set<String> classes = new HashSet<>();
            Set<String> members = new HashSet<>();
            String[] ref = new String[n];
            for (int i = 1; i < n; i++) {
                switch (tag[i]) {
                    case 1 -> utf8.add(text[i]);
                    case 7 -> classes.add(text[a[i]]);
                    case 8 -> strings.add(text[a[i]]);
                    case 9, 10, 11 -> {
                        int nt = b[i];
                        ref[i] = text[a[a[i]]] + "." + text[a[nt]] + ":" + text[b[nt]];
                        members.add(ref[i]);
                    }
                    default -> {
                    }
                }
            }
            in.skipNBytes(6);
            in.skipNBytes(2L * in.readUnsignedShort());
            for (int f = in.readUnsignedShort(); f > 0; f--) {
                in.skipNBytes(6);
                for (int k = in.readUnsignedShort(); k > 0; k--) {
                    in.skipNBytes(2);
                    in.skipNBytes(in.readInt());
                }
            }
            Map<String, Set<String>> calls = new HashMap<>();
            for (int m = in.readUnsignedShort(); m > 0; m--) {
                in.skipNBytes(2);
                Set<String> invoked = calls.computeIfAbsent(text[in.readUnsignedShort()], k -> new HashSet<>());
                in.skipNBytes(2);
                for (int k = in.readUnsignedShort(); k > 0; k--) {
                    String attribute = text[in.readUnsignedShort()];
                    int length = in.readInt();
                    if (!attribute.equals("Code")) {
                        in.skipNBytes(length);
                        continue;
                    }
                    in.skipNBytes(4);
                    byte[] code = new byte[in.readInt()];
                    in.readFully(code);
                    invoked.addAll(invokes(code, ref));
                    in.skipNBytes(length - 8L - code.length);
                }
            }
            return new Pool(utf8, ints, strings, classes, members, calls);
        }
        catch (IOException e) {
            throw new IllegalStateException(internalName, e);
        }
    }

    /** The methods a method's bytecode invokes (invokevirtual, invokespecial, invokestatic, invokeinterface). */
    static Set<String> invokes(byte[] code, String[] ref) throws IOException {
        Set<String> out = new HashSet<>();
        int pc = 0;
        while (pc < code.length) {
            int op = code[pc] & 0xFF;
            if (op >= 0xB6 && op <= 0xB9) {
                out.add(ref[(code[pc + 1] & 0xFF) << 8 | code[pc + 2] & 0xFF]);
            }
            if (op == 0xAA || op == 0xAB) {
                int at = pc + 1 + (4 - (pc + 1) % 4) % 4;
                pc = op == 0xAA ? at + 12 + 4 * (int4(code, at + 8) - int4(code, at + 4) + 1) : at + 8 + 8 * int4(code, at + 4);
            } else if (op == 0xC4) {
                pc += (code[pc + 1] & 0xFF) == 0x84 ? 6 : 4;
            } else {
                pc += 1 + operands(op);
            }
        }
        if (pc != code.length) {
            throw new IOException("the bytecode walk ends at " + pc + " of " + code.length);
        }
        return out;
    }

    private static int int4(byte[] code, int at) {
        return (code[at] & 0xFF) << 24 | (code[at + 1] & 0xFF) << 16 | (code[at + 2] & 0xFF) << 8 | code[at + 3] & 0xFF;
    }

    /** The operand bytes of a fixed-length JVM instruction. */
    private static int operands(int op) {
        if (op == 0x10 || op == 0x12 || op >= 0x15 && op <= 0x19 || op >= 0x36 && op <= 0x3A || op == 0xA9 || op == 0xBC) {
            return 1;
        }
        if (op == 0x11 || op == 0x13 || op == 0x14 || op == 0x84 || op >= 0x99 && op <= 0xA8 || op >= 0xB2 && op <= 0xB8
                || op == 0xBB || op == 0xBD || op == 0xC0 || op == 0xC1 || op == 0xC6 || op == 0xC7) {
            return 2;
        }
        if (op == 0xC5) {
            return 3;
        }
        return op == 0xB9 || op == 0xBA || op == 0xC8 || op == 0xC9 ? 4 : 0;
    }

    /** The mini tornado as built. */
    static final class Built {
        static final String REAL_SHADER = "/assets/rotp_twoh/shaders/realfx/whirlwind_mini.fsh";
        static final String MINI_SHADER = REAL_SHADER;
        static final String AIR_CONST = "AIR_ALB";

        private Built() {}

        static int[] palette() {
            return MiniTornadoShapes.COLOURS.clone();
        }

        static int[] columnColours(long seed, float r, float t) {
            float[] m = MiniTornadoShapes.motes(seed, r, t);
            int[] out = new int[MiniTornadoShapes.MOTES];
            for (int i = 0; i < out.length; i++) {
                out[i] = MiniTornadoShapes.COLOURS[(int) m[i * 5 + 4]];
            }
            return out;
        }

        static int[] otherColours() {
            List<Integer> out = new ArrayList<>(List.of(MiniTornadoShapes.RING_INNER, MiniTornadoShapes.RING_OUTER,
                    MiniTornadoShapes.COLOURS[MiniTornadoShapes.ARC_COLOUR], MiniTornadoShapes.COLOURS[MiniTornadoShapes.JET_COLOUR],
                    MiniTornadoShapes.COLOURS[MiniTornadoShapes.STREAK_COLOUR]));
            for (int i = 0; i < MiniTornadoShapes.HOLD_RING; i++) {
                out.add(MiniTornadoShapes.COLOURS[(int) MiniTornadoShapes.holdRing(i, 0.3F, 5.0F)[3]]);
            }
            return out.stream().mapToInt(Integer::intValue).toArray();
        }

        static float height() {
            return MiniTornadoShapes.HEIGHT;
        }

        static int moteCount() {
            return MiniTornadoShapes.MOTES;
        }

        static float turnTicks() {
            return MiniTornadoShapes.TURN_TICKS;
        }

        static float rise() {
            return MiniTornadoShapes.RISE_PER_TICK;
        }

        static float twist() {
            return MiniTornadoShapes.TWIST;
        }

        static int arcs() {
            return MiniTornadoShapes.ARCS;
        }

        static float fade(float t, float live) {
            return MiniTornadoShapes.fade(t, live);
        }

        static float reach(float t) {
            return MiniTornadoShapes.reach(t);
        }

        static float[] motes(long seed, float r, float t) {
            return MiniTornadoShapes.motes(seed, r, t);
        }

        static float eyeFade(double d) {
            return MiniTornadoShapes.eyeFade(d);
        }

        static float eyeCut() {
            return MiniTornadoShapes.EYE_CUT;
        }

        static int[] airRgb() {
            return new int[] {RealMiniTornadoMath.AIR_RGB};
        }

        static float[] airAlbedo() {
            return RealMiniTornadoMath.AIR_ALB.clone();
        }

        static float[] groundAlbedo() {
            return RealMiniTornadoMath.GROUND_ALB.clone();
        }

        static float[] lineColour(float[] sunDir, float[] sun, float[] ambient) {
            return RealMiniTornadoMath.lineColour(sunDir, sun, ambient);
        }

        static int lineCount() {
            return RealMiniTornadoMath.LINES;
        }

        static int heldCount() {
            return RealMiniTornadoMath.HELD;
        }

        static float lineTwist() {
            return RealMiniTornadoMath.LINE_TWIST;
        }

        static float tail() {
            return RealMiniTornadoMath.TAIL;
        }

        static float front() {
            return RealMiniTornadoMath.FRONT;
        }

        static float nearFadeIn() {
            return RealMiniTornadoMath.NEAR_FADE_IN;
        }

        static float nearFadeOut() {
            return RealMiniTornadoMath.NEAR_FADE_OUT;
        }

        static float boxHalf(float r) {
            return (float) RealMiniTornadoMath.boxHalf(r);
        }

        static List<float[]> lines(float r, float t, float live, long seed) {
            return RealMiniTornadoMath.lines(r, t, live, seed);
        }

        static List<float[]> holdLines(double[] feet, double halfWidth, double lift, float t, float live) {
            return RealMiniTornadoMath.holdLines(feet, halfWidth, lift, t, live);
        }
    }
}
