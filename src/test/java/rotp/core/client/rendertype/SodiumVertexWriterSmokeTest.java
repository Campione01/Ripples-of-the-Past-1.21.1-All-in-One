package rotp.core.client.rendertype;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.Supplier;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import rotp.core.client.shader.SurfaceRange;
import rotp.core.core.SodiumVertexWriterGuard;

/**
 * The forwarding vertex consumers under Sodium's raw vertex writes, with a stand-in of Sodium's interface under its real
 * name: the guard gives them the interface only when they have its methods, and then they take Sodium's writes exactly
 * when the consumer they wrap does, and hand them on to it.
 */
public final class SodiumVertexWriterSmokeTest {
	private static final String WRITER = SodiumVertexWriterGuard.WRITER;
	private static final String BARRAGE = BarrageVertexConsumer.class.getName();
	private static final String SURFACE = SurfaceVertexConsumer.class.getName();
	private static final String ALPHA = AlphaVertexConsumer.class.getName();
	private static final String RANGE_WRITER = BarrageRangeWriter.class.getName();
	private static final String RANGES = BarrageRanges.class.getName();
	// the core's consumers that drop what is written to them
	private static final List<String> NO_OP = List.of("rotp.core.api.client.render.EntityMaskPostEffect$DiscardingVertexConsumer",
			"rotp.core.client.phantom.PhantomLook$NoVertices", "rotp.core.client.render.creature.CreatureOutlineRenderer$NoVertices");
	private static final List<String> WRITERS = List.of(BARRAGE, SURFACE, ALPHA, RANGE_WRITER, NO_OP.get(0), NO_OP.get(1),
			NO_OP.get(2));
	private static final String MIXIN = "rotp.core.mixin.client.render.SodiumVertexWriterMixin";
	private static final String HELPER = BarrageVertexConsumer.class.getPackageName() + ".SodiumVertexWriter";
	private static final Map<String, String> TO_SODIUM = Map.of(Type.getInternalName(WriterFixture.class), WRITER);

	private SodiumVertexWriterSmokeTest() {}

	public static void run() {
		try {
			targets();
			guard();
			pluginPhase();
			forwarding();
			alphaForwarding();
			noOpWriters();
			rangeForwarding();
		}
		catch (ReflectiveOperationException | IOException failure) {
			throw new AssertionError("could not exercise the Sodium writer stand-in", failure);
		}
	}

	public static void main(String[] args) {
		run();
		System.out.println("Sodium vertex writer guard and forwarding checked");
	}

	/**
	 * RA-44, CORE-4: every core consumer Sodium meets, forwarding or dropping, is a target of the empty mixin, or Sodium
	 * warns and takes its slow path for it.
	 */
	private static void targets() throws IOException {
		List<Object> targets = null;
		ClassNode mixin = node(MIXIN);
		List<AnnotationNode> annotations = new ArrayList<>();
		if (mixin.invisibleAnnotations != null) {
			annotations.addAll(mixin.invisibleAnnotations);
		}
		if (mixin.visibleAnnotations != null) {
			annotations.addAll(mixin.visibleAnnotations);
		}
		for (AnnotationNode annotation : annotations) {
			if (annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) {
				for (int index = 0; index + 1 < annotation.values.size(); index += 2) {
					if (annotation.values.get(index).equals("targets")) {
						targets = new ArrayList<>((List<?>) annotation.values.get(index + 1));
					}
				}
			}
		}
		check(targets != null && targets.size() == WRITERS.size() && targets.containsAll(WRITERS),
				"the Sodium writer mixin must target every forwarding or dropping consumer: " + targets);
	}

	private static void guard() throws IOException {
		for (String wrapper : WRITERS) {
			ClassNode current = node(wrapper);
			check(SodiumVertexWriterGuard.implement(current, writerNode()) == null && current.interfaces.contains(WRITER),
					wrapper + " must take Sodium's current writer interface");
			check(SodiumVertexWriterGuard.implement(current, writerNode()) == null
					&& current.interfaces.stream().filter(WRITER::equals).count() == 1, wrapper + " must take the interface once");

			ClassNode legacy = node(wrapper);
			check(SodiumVertexWriterGuard.implement(legacy, legacyWriter()) == null && legacy.interfaces.contains(WRITER),
					wrapper + " must take the older writer interface with unprefixed names");

			ClassNode future = node(wrapper);
			ClassNode grown = writerNode();
			grown.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "sodium$pushIndexed",
					"(Lorg/lwjgl/system/MemoryStack;JIILcom/mojang/blaze3d/vertex/VertexFormat;)V", null, null));
			String problem = SodiumVertexWriterGuard.implement(future, grown);
			check(problem != null && problem.contains("sodium$pushIndexed") && !future.interfaces.contains(WRITER),
					wrapper + " must stay as it is when the interface asks for a method it lacks: " + problem);

			ClassNode extended = node(wrapper);
			ClassNode sub = writerNode();
			sub.interfaces.add("net/caffeinemc/mods/sodium/api/vertex/buffer/VertexBufferWriterBase");
			check(SodiumVertexWriterGuard.implement(extended, sub) != null && !extended.interfaces.contains(WRITER),
					wrapper + " must stay as it is when the interface extends another one");
		}
	}

	/**
	 * The guard as the mixin plugin runs it, in a loader that records every class it asks for: it reads Sodium's interface as
	 * class bytes only and reaches no game, Sodium, client or mixin class (a plugin that does voids other mods' mixins).
	 */
	private static void pluginPhase() throws ReflectiveOperationException, IOException {
		ClassWriter bytes = new ClassWriter(0);
		writerNode().accept(bytes);
		byte[] writerBytes = bytes.toByteArray();
		for (boolean present : new boolean[] {true, false}) {
			for (boolean complete : new boolean[] {true, false}) {
				RecordingLoader loader = new RecordingLoader();
				Class<?> guardType = loader.loadClass(SodiumVertexWriterGuard.class.getName());
				Class<?> filesType = loader.loadClass(SodiumVertexWriterGuard.ClassFiles.class.getName());
				Object files = Proxy.newProxyInstance(loader, new Class<?>[] {filesType}, (proxy, method, args) ->
						method.getName().equals("open")
								? present && (WRITER + ".class").equals(args[0]) ? new ByteArrayInputStream(writerBytes) : null
								: method.invoke(files(), args));
				Object guard = guardType.getConstructor(filesType).newInstance(files);
				ClassNode target = node(SURFACE);
				if (!complete) {
					target.methods.removeIf(method -> method.name.equals("sodium$push"));
				}
				guardType.getMethod("postApply", ClassNode.class).invoke(guard, target);
				check(target.interfaces.contains(WRITER) == (present && complete),
						"the plugin phase must add the interface only with Sodium present and every method there: present="
								+ present + " complete=" + complete);
				List<String> early = loader.requested.stream().filter(name -> name.startsWith("net.minecraft.")
						|| name.startsWith("com.mojang.blaze3d.") || name.startsWith("net.caffeinemc.")
						|| name.startsWith("net.neoforged.neoforge.") || name.startsWith("rotp.core.client.")
						|| name.startsWith("rotp.core.mixin.") || name.startsWith("rotp.core.api.")).toList();
				check(early.isEmpty(), "the plugin phase must load no game, Sodium, client or mixin class: " + early);
			}
		}
	}

	private static Object files() {
		return new Object();
	}

	/** Defines the guard and the core helper it may log through itself, and records every class name asked of it. */
	private static final class RecordingLoader extends ClassLoader {
		private final List<String> requested = new ArrayList<>();

		private RecordingLoader() {
			super(SodiumVertexWriterSmokeTest.class.getClassLoader());
		}

		@Override
		protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			requested.add(name);
			boolean own = name.startsWith(SodiumVertexWriterGuard.class.getName())
					|| name.startsWith("rotp.core.modcompat.RenderHook");
			if (!own) {
				return super.loadClass(name, resolve);
			}
			Class<?> type = findLoadedClass(name);
			if (type == null) {
				try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
					if (in == null) {
						throw new ClassNotFoundException(name);
					}
					byte[] raw = in.readAllBytes();
					type = defineClass(name, raw, 0, raw.length);
				}
				catch (IOException failure) {
					throw new ClassNotFoundException(name, failure);
				}
			}
			if (resolve) {
				resolveClass(type);
			}
			return type;
		}
	}

	private static void forwarding() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOf = writer.getMethod("tryOf", VertexConsumer.class);
		Method tryOfFormat = writer.getMethod("tryOf", VertexConsumer.class, VertexFormat.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		Class<?> recordingType = loader.loadClass(RecordingConsumer.class.getName());
		for (String wrapper : new String[] {BARRAGE, SURFACE}) {
			Object recording = recordingType.getConstructor().newInstance();
			Object wrapped = wrap(loader.loadClass(wrapper), (VertexConsumer) recording);
			check(writer.isInstance(wrapped), wrapper + " must carry Sodium's interface after the guard");
			check(tryOf.invoke(null, wrapped) == wrapped && tryOfFormat.invoke(null, wrapped, null) == wrapped,
					wrapper + " over a writer must take Sodium's writes");
			push.invoke(wrapped, null, 1234L, 3, null);
			check(recordingType.getField("pointer").getLong(recording) == 1234L && recordingType.getField("count").getInt(recording) == 3,
					wrapper + " must hand Sodium's writes to the consumer it wraps");
			check((boolean) wrapped.getClass().getMethod("canUseIntrinsics").invoke(wrapped),
					wrapper + " must answer under the older method names too");
			wrapped.getClass().getMethod("push", MemoryStack.class, long.class, int.class, VertexFormat.class)
					.invoke(wrapped, null, 99L, 1, null);
			check(recordingType.getField("pointer").getLong(recording) == 99L, wrapper + " must forward the older push too");

			Object plain = wrap(loader.loadClass(wrapper), new PlainConsumer());
			check(tryOf.invoke(null, plain) == null && tryOfFormat.invoke(null, plain, null) == null,
					wrapper + " over a consumer without Sodium's writer must refuse Sodium's writes");
			try {
				push.invoke(plain, null, 1L, 1, null);
				throw new AssertionError(wrapper + " must not swallow a write its consumer cannot take");
			}
			catch (InvocationTargetException expected) {
				check(expected.getCause() instanceof IllegalArgumentException, "refused write: " + expected.getCause());
			}
		}
	}

	/** The alpha consumer scales the alpha of Sodium's raw vertices before it hands them on, as it does vertex by vertex. */
	private static void alphaForwarding() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOf = writer.getMethod("tryOf", VertexConsumer.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		Class<?> recordingType = loader.loadClass(RecordingConsumer.class.getName());
		Object recording = recordingType.getConstructor().newInstance();
		Class<?> alpha = loader.loadClass(ALPHA);
		Object wrapped = alpha.getConstructor(VertexConsumer.class, float.class).newInstance(recording, 0.5F);
		check(writer.isInstance(wrapped) && tryOf.invoke(null, wrapped) == wrapped,
				"the alpha consumer over a writer must take Sodium's writes");
		Object plain = alpha.getConstructor(VertexConsumer.class, float.class).newInstance(new PlainConsumer(), 0.5F);
		check(tryOf.invoke(null, plain) == null, "the alpha consumer over a plain consumer must refuse Sodium's writes");

		VertexFormat format = DefaultVertexFormat.NEW_ENTITY;
		int stride = format.getVertexSize();
		int color = format.getOffset(VertexFormatElement.COLOR);
		ByteBuffer vertices = ByteBuffer.allocateDirect(stride * 2);
		for (int index = 0; index < stride * 2; index++) {
			vertices.put(index, (byte) (index * 7 + 1));
		}
		byte[] rgba = {10, 20, 30, (byte) 200, 1, 2, 3, (byte) 255};
		for (int vertex = 0; vertex < 2; vertex++) {
			for (int channel = 0; channel < 4; channel++) {
				vertices.put(vertex * stride + color + channel, rgba[vertex * 4 + channel]);
			}
		}
		byte[] expected = new byte[stride * 2];
		vertices.get(0, expected);
		expected[color + 3] = (byte) 100;
		expected[stride + color + 3] = (byte) 128;
		long pointer = MemoryUtil.memAddress(vertices);
		push.invoke(wrapped, null, pointer, 2, format);
		byte[] actual = new byte[stride * 2];
		vertices.get(0, actual);
		check(recordingType.getField("pointer").getLong(recording) == pointer
						&& recordingType.getField("count").getInt(recording) == 2,
				"the alpha consumer must hand Sodium's writes to the consumer it wraps");
		check(Arrays.equals(actual, expected), "Sodium's vertices must reach the wrapped consumer with half their alpha,"
				+ " the rest untouched: alpha " + (actual[color + 3] & 0xFF) + ", " + (actual[stride + color + 3] & 0xFF));
	}

	/**
	 * CORE-4: the consumers that drop what is written to them take Sodium's writes and drop them too, the memory untouched,
	 * and a forwarding consumer over one takes them as well (Sodium warned for EntityMaskPostEffect's).
	 */
	private static void noOpWriters() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOf = writer.getMethod("tryOf", VertexConsumer.class);
		Method tryOfFormat = writer.getMethod("tryOf", VertexConsumer.class, VertexFormat.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		VertexFormat format = DefaultVertexFormat.NEW_ENTITY;
		ByteBuffer vertices = ByteBuffer.allocateDirect(format.getVertexSize() * 4);
		for (int index = 0; index < vertices.capacity(); index++) {
			vertices.put(index, (byte) (index * 5 + 3));
		}
		byte[] before = new byte[vertices.capacity()];
		vertices.get(0, before);
		long pointer = MemoryUtil.memAddress(vertices);
		for (String name : NO_OP) {
			Constructor<?> constructor = loader.loadClass(name).getDeclaredConstructor();
			constructor.setAccessible(true);
			Object none = constructor.newInstance();
			check(writer.isInstance(none) && tryOf.invoke(null, none) == none && tryOfFormat.invoke(null, none, format) == none,
					name + " must take Sodium's writes");
			push.invoke(none, null, pointer, 4, format);
			Method legacy = none.getClass().getMethod("push", MemoryStack.class, long.class, int.class, VertexFormat.class);
			legacy.setAccessible(true);
			legacy.invoke(none, null, pointer, 4, format);
			byte[] after = new byte[before.length];
			vertices.get(0, after);
			check(Arrays.equals(before, after), name + " must drop Sodium's writes and leave their memory as it is");
			Object alpha = loader.loadClass(ALPHA).getConstructor(VertexConsumer.class, float.class).newInstance(none, 1.0F);
			check(tryOf.invoke(null, alpha) == alpha, "the alpha consumer over " + name + " must take Sodium's writes");
			push.invoke(alpha, null, pointer, 4, format);
		}
	}

	/**
	 * CORE-4: a barrage fist's writer hands Sodium's writes to its batch's buffer and counts them as its fist's vertices, as
	 * it counts vertices written one by one; over a buffer without Sodium's writer it refuses them.
	 */
	private static void rangeForwarding() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOf = writer.getMethod("tryOf", VertexConsumer.class);
		Method tryOfFormat = writer.getMethod("tryOf", VertexConsumer.class, VertexFormat.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		Class<?> recordingType = loader.loadClass(RecordingConsumer.class.getName());
		Object recording = recordingType.getConstructor().newInstance();
		Object fist = new Object();
		Object ranges = ranges(loader);
		Object fistWriter = rangeWriter(loader, ranges, (VertexConsumer) recording, fist);
		check(writer.isInstance(fistWriter) && tryOf.invoke(null, fistWriter) == fistWriter
				&& tryOfFormat.invoke(null, fistWriter, null) == fistWriter,
				"a barrage fist's writer over a writer must take Sodium's writes");
		push.invoke(fistWriter, null, 1234L, 4, null);
		check(recordingType.getField("pointer").getLong(recording) == 1234L && recordingType.getField("count").getInt(recording) == 4,
				"a barrage fist's writer must hand Sodium's writes to its batch's buffer");
		Method legacy = fistWriter.getClass().getMethod("push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		legacy.setAccessible(true);
		legacy.invoke(fistWriter, null, 99L, 8, null);
		check(recordingType.getField("pointer").getLong(recording) == 99L && recordingType.getField("count").getInt(recording) == 8,
				"a barrage fist's writer must forward the older push too");
		Method take = ranges.getClass().getDeclaredMethod("take", int.class, boolean.class);
		take.setAccessible(true);
		Object taken = take.invoke(ranges, 12, true);
		check(List.of(new SurfaceRange(fist, 0, 12)).equals(taken),
				"Sodium's writes through a fist's writer must count as that fist's vertices: " + taken);

		Object plain = rangeWriter(loader, ranges(loader), new PlainConsumer(), fist);
		check(tryOf.invoke(null, plain) == null && tryOfFormat.invoke(null, plain, null) == null,
				"a barrage fist's writer over a buffer without Sodium's writer must refuse Sodium's writes");
		try {
			push.invoke(plain, null, 1L, 4, null);
			throw new AssertionError("a barrage fist's writer must not swallow a write its buffer cannot take");
		}
		catch (InvocationTargetException expected) {
			check(expected.getCause() instanceof IllegalArgumentException, "refused write: " + expected.getCause());
		}
	}

	private static Object ranges(WriterLoader loader) throws ReflectiveOperationException {
		Constructor<?> constructor = loader.loadClass(RANGES).getDeclaredConstructor();
		constructor.setAccessible(true);
		return constructor.newInstance();
	}

	private static Object rangeWriter(WriterLoader loader, Object ranges, VertexConsumer batch, Object fist)
			throws ReflectiveOperationException {
		Supplier<VertexConsumer> buffer = () -> batch;
		Constructor<?> constructor = loader.loadClass(RANGE_WRITER)
				.getDeclaredConstructor(ranges.getClass(), Supplier.class, Object.class);
		constructor.setAccessible(true);
		return constructor.newInstance(ranges, buffer, fist);
	}

	private static Object wrap(Class<?> wrapper, VertexConsumer inner) throws ReflectiveOperationException {
		if (wrapper.getName().equals(BARRAGE)) {
			Supplier<VertexConsumer> barrage = () -> inner;
			return wrapper.getConstructor(VertexConsumer.class, Supplier.class).newInstance(inner, barrage);
		}
		return wrapper.getConstructor(VertexConsumer.class).newInstance(inner);
	}

	private static ClassNode node(String name) throws IOException {
		try (InputStream in = SodiumVertexWriterSmokeTest.class.getClassLoader()
				.getResourceAsStream(name.replace('.', '/') + ".class")) {
			if (in == null) {
				throw new IOException("no class file for " + name);
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, 0);
			return node;
		}
	}

	private static ClassNode writerNode() throws IOException {
		try (InputStream in = SodiumVertexWriterSmokeTest.class.getClassLoader()
				.getResourceAsStream(Type.getInternalName(WriterFixture.class) + ".class")) {
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(new ClassRemapper(node, new SimpleRemapper(TO_SODIUM)), 0);
			return node;
		}
	}

	private static ClassNode legacyWriter() {
		ClassNode node = new ClassNode();
		node.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, WRITER, null,
				"java/lang/Object", null);
		node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "push",
				"(Lorg/lwjgl/system/MemoryStack;JILcom/mojang/blaze3d/vertex/VertexFormat;)V", null, null));
		node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "canUseIntrinsics", "()Z", null, null));
		return node;
	}

	/** Loads the wrappers, their helper and the stand-ins itself; the wrappers pass through the guard as the mixin plugin does. */
	private static final class WriterLoader extends ClassLoader {
		private WriterLoader() {
			super(SodiumVertexWriterSmokeTest.class.getClassLoader());
		}

		@Override
		protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			String source = name.equals(WRITER.replace('/', '.')) ? WriterFixture.class.getName() : name;
			boolean own = source.equals(WriterFixture.class.getName()) || name.equals(RecordingConsumer.class.getName())
					|| WRITERS.contains(name) || name.equals(HELPER) || name.startsWith(HELPER + "$") || name.equals(RANGES)
					|| name.startsWith(RANGES + "$");
			if (!own) {
				return super.loadClass(name, resolve);
			}
			Class<?> type = findLoadedClass(name);
			if (type == null) {
				byte[] bytes = bytes(name, source);
				type = defineClass(name, bytes, 0, bytes.length);
			}
			if (resolve) {
				resolveClass(type);
			}
			return type;
		}

		private byte[] bytes(String name, String source) throws ClassNotFoundException {
			try (InputStream in = getParent().getResourceAsStream(source.replace('.', '/') + ".class")) {
				if (in == null) {
					throw new ClassNotFoundException(name);
				}
				ClassNode node = new ClassNode();
				if (name.equals(source) && !name.equals(RecordingConsumer.class.getName())) {
					// The core's own classes keep their nest: the helper and its record are loaded here together.
					new ClassReader(in).accept(node, 0);
				}
				else {
					new ClassReader(in).accept(new ClassRemapper(node, new SimpleRemapper(TO_SODIUM)) {
						@Override public void visitNestHost(String nestHost) {}
						@Override public void visitInnerClass(String innerName, String outerName, String simpleName, int access) {}
					}, 0);
				}
				if (WRITERS.contains(name)) {
					String problem = SodiumVertexWriterGuard.implement(node, writerNode());
					if (problem != null) {
						throw new ClassNotFoundException(name + ": " + problem);
					}
				}
				ClassWriter writer = new ClassWriter(0);
				node.accept(writer);
				return writer.toByteArray();
			}
			catch (IOException failure) {
				throw new ClassNotFoundException(name, failure);
			}
		}
	}

	/** Sodium's writer interface as Sodium 0.8.15 declares it (moved onto Sodium's name by the loader). */
	public interface WriterFixture {
		static WriterFixture tryOf(VertexConsumer consumer) {
			return consumer instanceof WriterFixture writer && writer.sodium$canUseIntrinsics() ? writer : null;
		}

		static WriterFixture tryOf(VertexConsumer consumer, VertexFormat format) {
			return consumer instanceof WriterFixture writer && writer.sodium$canUseIntrinsics(format) ? writer : null;
		}

		void sodium$push(MemoryStack stack, long pointer, int count, VertexFormat format);

		default boolean sodium$canUseIntrinsics() {
			return true;
		}

		default boolean sodium$canUseIntrinsics(VertexFormat format) {
			return sodium$canUseIntrinsics();
		}
	}

	/** A consumer that takes Sodium's writes and keeps the last one. */
	public static final class RecordingConsumer extends PlainConsumer implements WriterFixture {
		public long pointer;
		public int count;

		@Override
		public void sodium$push(MemoryStack stack, long pointer, int count, VertexFormat format) {
			this.pointer = pointer;
			this.count = count;
		}
	}

	public static class PlainConsumer implements VertexConsumer {
		@Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
		@Override public VertexConsumer setColor(int red, int green, int blue, int alpha) { return this; }
		@Override public VertexConsumer setUv(float u, float v) { return this; }
		@Override public VertexConsumer setUv1(int u, int v) { return this; }
		@Override public VertexConsumer setUv2(int u, int v) { return this; }
		@Override public VertexConsumer setNormal(float normalX, float normalY, float normalZ) { return this; }
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
