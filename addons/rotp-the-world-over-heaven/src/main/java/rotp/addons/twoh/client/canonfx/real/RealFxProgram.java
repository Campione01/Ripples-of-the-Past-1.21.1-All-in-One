package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * One GL program of the realistic FX (CANON-FX.md 12.3), built from {@code shaders/realfx/*} with the shared
 * {@code #include "realfx_*.glsl"} files spliced in (each once). Attribute names are bound to locations 0, 1, ... in the
 * order given; uniforms are set by name (a name the program does not read is ignored, so the common uniforms can be set
 * for every program). Pure GL: the offline harness builds the same programs from the same files.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxProgram {
    private final String name;
    private final int id;
    private final Map<String, Integer> locations = new HashMap<>();

    private RealFxProgram(String name, int id) {
        this.name = name;
        this.id = id;
    }

    public String name() {
        return name;
    }

    public int id() {
        return id;
    }

    /**
     * Builds a program. {@code read} gives a file's text by its path under {@code shaders/realfx/} (includes under
     * {@code include/}); a failure throws with the compiler's log.
     */
    public static RealFxProgram build(String name, String vertex, String fragment, List<String> attributes,
                                      Function<String, String> read) {
        int vs = compile(GL_VERTEX_SHADER, name + " " + vertex, expand(vertex, read));
        int fs;
        try {
            fs = compile(GL_FRAGMENT_SHADER, name + " " + fragment, expand(fragment, read));
        } catch (RuntimeException e) {
            glDeleteShader(vs);
            throw e;
        }
        int p = glCreateProgram();
        glAttachShader(p, vs);
        glAttachShader(p, fs);
        for (int i = 0; i < attributes.size(); i++) {
            glBindAttribLocation(p, i, attributes.get(i));
        }
        glBindFragDataLocation(p, 0, "fragColor");
        glLinkProgram(p);
        glDeleteShader(vs);
        glDeleteShader(fs);
        if (glGetProgrami(p, GL_LINK_STATUS) != GL_TRUE) {
            String log = glGetProgramInfoLog(p);
            glDeleteProgram(p);
            throw new IllegalStateException("realistic FX program " + name + " does not link: " + log);
        }
        return new RealFxProgram(name, p);
    }

    /** The file's text with every {@code #include "x.glsl"} line replaced by include/x.glsl (each file once). */
    static String expand(String path, Function<String, String> read) {
        return expand(read.apply(path), read, new HashSet<>());
    }

    private static String expand(String text, Function<String, String> read, Set<String> seen) {
        StringBuilder out = new StringBuilder(text.length() + 4096);
        for (String line : text.split("\n", -1)) {
            String t = line.trim();
            if (t.startsWith("#include")) {
                int a = t.indexOf('"');
                int b = t.lastIndexOf('"');
                if (a < 0 || b <= a) {
                    throw new IllegalStateException("bad include: " + line);
                }
                String file = t.substring(a + 1, b);
                if (seen.add(file)) {
                    out.append(expand(read.apply("include/" + file), read, seen));
                }
                out.append('\n');
            } else {
                out.append(line).append('\n');
            }
        }
        return out.toString();
    }

    private static int compile(int type, String what, String source) {
        int s = glCreateShader(type);
        glShaderSource(s, source);
        glCompileShader(s);
        if (glGetShaderi(s, GL_COMPILE_STATUS) != GL_TRUE) {
            String log = glGetShaderInfoLog(s);
            glDeleteShader(s);
            throw new IllegalStateException("realistic FX shader " + what + " does not compile: " + log);
        }
        return s;
    }

    public void use() {
        glUseProgram(id);
    }

    public int location(String uniform) {
        Integer l = locations.get(uniform);
        if (l == null) {
            l = glGetUniformLocation(id, uniform);
            locations.put(uniform, l);
        }
        return l;
    }

    public RealFxProgram set(String uniform, float x) {
        int l = location(uniform);
        if (l >= 0) glUniform1f(l, x);
        return this;
    }

    public RealFxProgram set(String uniform, float x, float y) {
        int l = location(uniform);
        if (l >= 0) glUniform2f(l, x, y);
        return this;
    }

    public RealFxProgram set(String uniform, float x, float y, float z) {
        int l = location(uniform);
        if (l >= 0) glUniform3f(l, x, y, z);
        return this;
    }

    public RealFxProgram set(String uniform, float x, float y, float z, float w) {
        int l = location(uniform);
        if (l >= 0) glUniform4f(l, x, y, z, w);
        return this;
    }

    public RealFxProgram setInt(String uniform, int x) {
        int l = location(uniform);
        if (l >= 0) glUniform1i(l, x);
        return this;
    }

    public RealFxProgram set(String uniform, Matrix4fc m) {
        int l = location(uniform);
        if (l >= 0) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                glUniformMatrix4fv(l, false, m.get(stack.mallocFloat(16)));
            }
        }
        return this;
    }

    /** {@code count} vec4 values from {@code data} (4 floats each) into the array uniform {@code uniform}. */
    public RealFxProgram setVec4Array(String uniform, float[] data, int count) {
        int l = location(uniform + "[0]");
        if (l >= 0 && count > 0) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var b = stack.mallocFloat(count * 4);
                b.put(data, 0, count * 4).flip();
                glUniform4fv(l, b);
            }
        }
        return this;
    }

    /** Binds {@code texture} to {@code unit} (with no sampler object over it) and points the sampler uniform there. */
    public RealFxProgram sampler(String uniform, int unit, int target, int texture) {
        RealFxGl.bind(unit, target, texture);
        setInt(uniform, unit);
        return this;
    }

    public void delete() {
        glDeleteProgram(id);
    }
}
