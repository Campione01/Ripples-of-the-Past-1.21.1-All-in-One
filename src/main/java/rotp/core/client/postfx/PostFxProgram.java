package rotp.core.client.postfx;

import static org.lwjgl.opengl.GL33C.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * One GL program of an add-on's own pass, built from its files under {@code assets/<namespace>/shaders/<root>/} with
 * every {@code #include "x.glsl"} line replaced by {@code include/x.glsl} (each file once). Attribute names are bound to
 * locations 0, 1, ... in the order given; uniforms are set by name, and a name the program does not read is ignored.
 * Build it at frame start or on a resource reload, never inside the world's drawing; delete it on the next reload.
 */
@OnlyIn(Dist.CLIENT)
public final class PostFxProgram {
	private final String name;
	private final int id;
	private final Map<String, Integer> locations = new HashMap<>();

	private PostFxProgram(String name, int id) {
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
	 * Builds a program. {@code read} gives a file's text by its path under the shader root (includes under
	 * {@code include/}); a failure throws with the compiler's log.
	 */
	public static PostFxProgram build(String name, String vertex, String fragment, List<String> attributes,
			Function<String, String> read) {
		int vs = compile(GL_VERTEX_SHADER, name + " " + vertex, expand(vertex, read));
		int fs;
		try {
			fs = compile(GL_FRAGMENT_SHADER, name + " " + fragment, expand(fragment, read));
		}
		catch (RuntimeException failure) {
			glDeleteShader(vs);
			throw failure;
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
			throw new IllegalStateException("post pass program " + name + " does not link: " + log);
		}
		return new PostFxProgram(name, p);
	}

	/**
	 * A reader of {@code assets/<namespace>/shaders/<root>/<path>} from {@code resources}; a path may step up with
	 * {@code ..} (an include of the mod's other shaders). A missing file throws with its id.
	 */
	public static Function<String, String> resources(ResourceManager resources, String namespace, String root) {
		return path -> {
			ResourceLocation id = ResourceLocation.fromNamespaceAndPath(namespace, normalize("shaders/" + root + "/" + path));
			Optional<Resource> resource = resources.getResource(id);
			if (resource.isEmpty()) {
				throw new IllegalStateException("no shader file " + id);
			}
			try (InputStream in = resource.get().open()) {
				return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
			catch (IOException failure) {
				throw new IllegalStateException("cannot read shader file " + id, failure);
			}
		};
	}

	/** A resource path with its {@code .} and {@code ..} steps taken. */
	public static String normalize(String path) {
		ArrayDeque<String> parts = new ArrayDeque<>();
		for (String part : path.split("/")) {
			if (part.equals("..")) {
				if (parts.isEmpty()) {
					throw new IllegalArgumentException("bad shader path " + path);
				}
				parts.removeLast();
			}
			else if (!part.isEmpty() && !part.equals(".")) {
				parts.addLast(part);
			}
		}
		return String.join("/", parts);
	}

	/** The file's text with every {@code #include "x.glsl"} line replaced by include/x.glsl (each file once). */
	public static String expand(String path, Function<String, String> read) {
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
			}
			else {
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
			throw new IllegalStateException("post pass shader " + what + " does not compile: " + log);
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

	public PostFxProgram set(String uniform, float x) {
		int l = location(uniform);
		if (l >= 0) {
			glUniform1f(l, x);
		}
		return this;
	}

	public PostFxProgram set(String uniform, float x, float y) {
		int l = location(uniform);
		if (l >= 0) {
			glUniform2f(l, x, y);
		}
		return this;
	}

	public PostFxProgram set(String uniform, float x, float y, float z) {
		int l = location(uniform);
		if (l >= 0) {
			glUniform3f(l, x, y, z);
		}
		return this;
	}

	public PostFxProgram set(String uniform, float x, float y, float z, float w) {
		int l = location(uniform);
		if (l >= 0) {
			glUniform4f(l, x, y, z, w);
		}
		return this;
	}

	public PostFxProgram setInt(String uniform, int x) {
		int l = location(uniform);
		if (l >= 0) {
			glUniform1i(l, x);
		}
		return this;
	}

	public PostFxProgram set(String uniform, Matrix4fc m) {
		int l = location(uniform);
		if (l >= 0) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				glUniformMatrix4fv(l, false, m.get(stack.mallocFloat(16)));
			}
		}
		return this;
	}

	/** {@code count} vec4 values from {@code data} (4 floats each) into the array uniform {@code uniform}. */
	public PostFxProgram setVec4Array(String uniform, float[] data, int count) {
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
	public PostFxProgram sampler(String uniform, int unit, int target, int texture) {
		PostFxGl.bind(unit, target, texture);
		setInt(uniform, unit);
		return this;
	}

	public void delete() {
		glDeleteProgram(id);
	}
}
