package rotp.core.client.rendertype;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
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

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.minecraft.resources.ResourceLocation;

import rotp.core.api.client.render.ItemMaterialTint;
import rotp.core.api.client.render.LivingEntityMaterialTint;
import rotp.core.api.client.render.StandMaterialTint;
import rotp.core.client.shader.SurfaceRange;
import rotp.core.core.SodiumVertexWriterGuard;

/**
 * The forwarding vertex consumers under Sodium's raw vertex writes, with a stand-in of Sodium's interface under its real
 * name: the guard gives them the interface only when they have its methods, and then they hand Sodium's writes on to the
 * consumer they wrap where it takes them, and draw them through their own vertex methods where it does not. The ones that
 * change or record what is drawn through them take Sodium's writes in every format they are drawn in, and hand on what the
 * vertex methods would.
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
	// the core's consumers that change or record what is drawn through them
	private static final String ITEM_TINT = "rotp.core.api.client.render.ItemMaterialTintPolicies$TintingVertexConsumer";
	private static final String LIVING_TINT = "rotp.core.api.client.render.LivingEntityMaterialTintPolicies$TintingVertexConsumer";
	private static final String STAND_TINT = "rotp.core.api.client.render.StandMaterialTintPolicies$TintingVertexConsumer";
	private static final String PHANTOM_TINT = "rotp.core.client.phantom.PhantomLook$Tinted";
	private static final String MIST_RECORDER = "rotp.core.client.entityrender.stand.aura.StandAuraMist$QuadRecorder";
	private static final List<String> TRANSFORMING = List.of(ITEM_TINT, LIVING_TINT, STAND_TINT, PHANTOM_TINT, MIST_RECORDER);
	private static final List<String> WRITERS = List.of(BARRAGE, SURFACE, ALPHA, RANGE_WRITER, NO_OP.get(0), NO_OP.get(1),
			NO_OP.get(2), ITEM_TINT, LIVING_TINT, STAND_TINT, PHANTOM_TINT, MIST_RECORDER);
	private static final String MIXIN = "rotp.core.mixin.client.render.SodiumVertexWriterMixin";
	private static final String HELPER = BarrageVertexConsumer.class.getPackageName() + ".SodiumVertexWriter";
	private static final String TRANSFORMER = BarrageVertexConsumer.class.getPackageName() + ".TransformingVertexWriter";
	// Sodium's writes: entity models, items and blocks in the entity format, glyphs (name tags) in the text one, particles
	// and block outlines in theirs
	private static final VertexFormat GLYPH = DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP;
	private static final List<VertexFormat> SODIUM_FORMATS = List.of(DefaultVertexFormat.NEW_ENTITY, GLYPH,
			DefaultVertexFormat.PARTICLE, DefaultVertexFormat.POSITION_COLOR_NORMAL);
	// drawn on through the vertex methods of a buffer that refuses them (a shader pack's entity and text buffers)
	private static final List<VertexFormat> REPLAYED = List.of(DefaultVertexFormat.NEW_ENTITY, GLYPH);
	private static final VertexFormat UNREAD = VertexFormat.builder().add("Color", VertexFormatElement.COLOR).build();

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
			particlesOverEntityBuffer();
			transformingWriters();
			normalBytes();
			recorderWrites();
			replayingWriters();
			olderSodium();
		}
		catch (ReflectiveOperationException | IOException failure) {
			throw new AssertionError("could not exercise the Sodium writer stand-in", failure);
		}
	}

	public static void main(String[] args) {
		if (args.length > 0 && args[0].equals("owned")) {
			try {
				ownedWhileRead();
			}
			catch (ReflectiveOperationException failure) {
				throw new AssertionError("could not exercise the Sodium writer stand-in", failure);
			}
			System.out.println("The vertices of each Sodium write stay in memory until it returns");
			return;
		}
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
			// CORE-4c: else Sodium warns for it under a shader pack, whose entity buffers refuse Sodium's entity format
			check(tryOf.invoke(null, plain) == plain && tryOfFormat.invoke(null, plain, DefaultVertexFormat.NEW_ENTITY) == plain
							&& tryOfFormat.invoke(null, plain, UNREAD) == null,
					wrapper + " over a consumer without Sodium's writer must take Sodium's writes in the formats it can read,"
							+ " and those only");
			try {
				push.invoke(plain, null, 1L, 1, UNREAD);
				throw new AssertionError(wrapper + " must not swallow a write it cannot read and its consumer cannot take");
			}
			catch (InvocationTargetException expected) {
				check(expected.getCause() instanceof IllegalArgumentException, "refused write: " + expected.getCause());
			}
		}
	}

	/**
	 * P14 red-proof: the buffer whose vertices a write reads stays reachable until the write returns, though the collector runs
	 * in the middle of it. Compiled code drops a reference at its last use, so its cleaner freed that memory while the writer
	 * still read it; the interpreter keeps every local, which is why sodiumWriterOwnershipSmokeTest compiles pushFrom first.
	 */
	private static void ownedWhileRead() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Method push = loader.loadClass(WRITER.replace('/', '.'))
				.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		VertexFormat format = DefaultVertexFormat.NEW_ENTITY;
		byte[] source = plainBytes(format);
		CollectingConsumer target = new CollectingConsumer();
		Object alpha = loader.loadClass(ALPHA).getConstructor(VertexConsumer.class, float.class).newInstance(target, 1.0F);
		for (int warm = 0; warm < 3; warm++) {
			pushFrom(push, alpha, direct(source), SAMPLES, format);
		}
		target.watch(direct(source));
		pushFrom(push, alpha, target.release(), SAMPLES, format);
		check(Boolean.TRUE.equals(target.kept), "the vertices a writer reads must stay in memory until it returns: their buffer"
				+ " was " + (target.kept == null ? "never read" : "collected in the middle"));
	}

	/**
	 * The writes of an older Sodium, without the two-argument tryOf (core-sodium-refuse): the consumers ask the one-argument
	 * one whether the consumer they wrap takes Sodium's writes, hand them on raw where it does, and draw them through the
	 * vertex methods of one that does not, byte for byte as those methods write.
	 */
	private static void olderSodium() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader(OlderWriterFixture.class, OlderRecordingConsumer.class);
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		check(Arrays.stream(writer.getMethods()).noneMatch(method -> method.getName().equals("tryOf")
				&& method.getParameterCount() == 2), "the older Sodium stand-in must have no two-argument tryOf");
		Method tryOf = writer.getMethod("tryOf", VertexConsumer.class);
		Method push = writer.getMethod("push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		Class<?> recordingType = loader.loadClass(OlderRecordingConsumer.class.getName());
		VertexFormat format = DefaultVertexFormat.NEW_ENTITY;
		byte[] source = plainBytes(format);
		List<String> faults = new ArrayList<>();
		for (String name : List.of(ALPHA, STAND_TINT, BARRAGE, SURFACE, RANGE_WRITER)) {
			try {
				Object recording = recordingType.getConstructor().newInstance();
				VertexConsumer raw = over(loader, name, (VertexConsumer) recording);
				if (!writer.isInstance(raw) || tryOf.invoke(null, raw) != raw) {
					faults.add(name + " takes no writes");
					continue;
				}
				pushFrom(push, raw, direct(source), SAMPLES, format);
				if (recordingType.getField("count").getInt(recording) != SAMPLES) {
					faults.add(name + " does not hand them on raw to a consumer that takes them");
				}
				byte[] expected;
				try (Buffer reference = new Buffer(format)) {
					draw(over(loader, name, reference.builder), format);
					expected = reference.bytes();
				}
				try (Buffer target = new Buffer(format)) {
					pushFrom(push, over(loader, name, target.builder), direct(source), SAMPLES, format);
					String difference = difference(expected, target.bytes(), format);
					if (difference != null) {
						faults.add(name + " over a buffer that refuses them: " + difference);
					}
				}
			}
			catch (InvocationTargetException failure) {
				faults.add(name + " fails: " + failure.getCause());
			}
		}
		check(faults.isEmpty(), "under a Sodium without the two-argument tryOf, each consumer must take Sodium's writes on raw"
				+ " where the consumer it wraps takes them, and draw them where it does not:\n  " + String.join("\n  ", faults));
	}

	/** The alpha consumer scales the alpha of Sodium's raw vertices before it hands them on, as it does vertex by vertex. */
	private static void alphaForwarding() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOf = writer.getMethod("tryOf", VertexConsumer.class);
		Method tryOfFormat = writer.getMethod("tryOf", VertexConsumer.class, VertexFormat.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		Class<?> recordingType = loader.loadClass(RecordingConsumer.class.getName());
		Object recording = recordingType.getConstructor().newInstance();
		Class<?> alpha = loader.loadClass(ALPHA);
		Object wrapped = alpha.getConstructor(VertexConsumer.class, float.class).newInstance(recording, 0.5F);
		check(writer.isInstance(wrapped) && tryOf.invoke(null, wrapped) == wrapped,
				"the alpha consumer over a writer must take Sodium's writes");
		Object plain = alpha.getConstructor(VertexConsumer.class, float.class).newInstance(new PlainConsumer(), 0.5F);
		// CORE-4b: else Sodium warns for it under a shader pack, whose entity buffers refuse Sodium's entity format
		check(tryOf.invoke(null, plain) == plain && tryOfFormat.invoke(null, plain, DefaultVertexFormat.NEW_ENTITY) == plain,
				"the alpha consumer over a consumer without Sodium's writer must take Sodium's writes too, and draw them through it");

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
		pushFrom(push, wrapped, vertices, 2, format);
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
		for (String name : NO_OP) {
			Constructor<?> constructor = loader.loadClass(name).getDeclaredConstructor();
			constructor.setAccessible(true);
			Object none = constructor.newInstance();
			check(writer.isInstance(none) && tryOf.invoke(null, none) == none && tryOfFormat.invoke(null, none, format) == none,
					name + " must take Sodium's writes");
			pushFrom(push, none, vertices, 4, format);
			Method legacy = none.getClass().getMethod("push", MemoryStack.class, long.class, int.class, VertexFormat.class);
			legacy.setAccessible(true);
			pushFrom(legacy, none, vertices, 4, format);
			byte[] after = new byte[before.length];
			vertices.get(0, after);
			check(Arrays.equals(before, after), name + " must drop Sodium's writes and leave their memory as it is");
			Object alpha = loader.loadClass(ALPHA).getConstructor(VertexConsumer.class, float.class).newInstance(none, 1.0F);
			check(tryOf.invoke(null, alpha) == alpha, "the alpha consumer over " + name + " must take Sodium's writes");
			pushFrom(push, alpha, vertices, 4, format);
		}
	}

	/**
	 * CORE-4: a barrage fist's writer hands Sodium's writes to its batch's buffer and counts them as its fist's vertices, as
	 * it counts vertices written one by one; over a buffer without Sodium's writer it refuses those in a format it cannot read.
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
		check(tryOf.invoke(null, plain) == plain && tryOfFormat.invoke(null, plain, DefaultVertexFormat.NEW_ENTITY) == plain
						&& tryOfFormat.invoke(null, plain, UNREAD) == null,
				"a barrage fist's writer over a buffer without Sodium's writer must take Sodium's writes in the formats it can"
						+ " read, and those only");
		try {
			push.invoke(plain, null, 1L, 4, UNREAD);
			throw new AssertionError("a barrage fist's writer must not swallow a write it cannot read and its buffer cannot take");
		}
		catch (InvocationTargetException expected) {
			check(expected.getCause() instanceof IllegalArgumentException, "refused write: " + expected.getCause());
		}
	}

	/**
	 * CORE-4b: the core's consumers that tint or light what is drawn through them take Sodium's writes in each format they
	 * are drawn in, and hand on, byte for byte, what the game's vertex methods write through them: raw to a consumer that
	 * takes Sodium's writes, through the vertex methods of one that does not (a shader pack's entity buffer). The item tint
	 * gets items, the Stand tint and the alpha consumer models, items and blocks, all in the entity format; the living tint
	 * and the phantom look name tags as well, in the text format; the alpha consumer also particles, in theirs; the phantom
	 * look, which changes colour, overlay and light, is also drawn in Sodium's two other formats. Those two go on raw only.
	 */
	private static void transformingWriters() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOf = writer.getMethod("tryOf", VertexConsumer.class);
		Method tryOfFormat = writer.getMethod("tryOf", VertexConsumer.class, VertexFormat.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		Class<?> recordingType = loader.loadClass(RecordingConsumer.class.getName());
		Map<String, List<VertexFormat>> drawn = new LinkedHashMap<>();
		drawn.put(ITEM_TINT, List.of(DefaultVertexFormat.NEW_ENTITY));
		drawn.put(STAND_TINT, List.of(DefaultVertexFormat.NEW_ENTITY));
		drawn.put(ALPHA, List.of(DefaultVertexFormat.NEW_ENTITY, DefaultVertexFormat.PARTICLE));
		drawn.put(LIVING_TINT, List.of(DefaultVertexFormat.NEW_ENTITY, GLYPH));
		drawn.put(PHANTOM_TINT, SODIUM_FORMATS);
		for (Map.Entry<String, List<VertexFormat>> entry : drawn.entrySet()) {
			String name = entry.getKey();
			for (VertexFormat format : entry.getValue()) {
				String where = name + " in " + formatName(format);
				byte[] expected;
				try (Buffer reference = new Buffer(format)) {
					draw(transforming(loader, name, reference.builder), format);
					expected = reference.bytes();
				}
				byte[] source = plainBytes(format);
				ByteBuffer vertices = ByteBuffer.allocateDirect(source.length);
				vertices.put(0, source);
				long pointer = MemoryUtil.memAddress(vertices);

				Object recording = recordingType.getConstructor().newInstance();
				Object raw = transforming(loader, name, (VertexConsumer) recording);
				check(writer.isInstance(raw) && tryOf.invoke(null, raw) == raw && tryOfFormat.invoke(null, raw, format) == raw,
						where + " must take Sodium's writes");
				check(tryOfFormat.invoke(null, raw, UNREAD) == null,
						name + " must refuse Sodium's writes in a format it cannot read, so that Sodium draws those as before");
				pushFrom(push, raw, vertices, SAMPLES, format);
				byte[] handed = new byte[source.length];
				vertices.get(0, handed);
				check(recordingType.getField("pointer").getLong(recording) == pointer
								&& recordingType.getField("count").getInt(recording) == SAMPLES,
						where + " must hand Sodium's writes on raw to a consumer that takes them");
				String rawDifference = difference(expected, handed, format);
				check(rawDifference == null, where + ": Sodium's vertices must go on raw as the vertex methods write them: "
						+ rawDifference);

				vertices.put(0, source);
				try (Buffer target = new Buffer(format)) {
					Object through = transforming(loader, name, target.builder);
					if (!REPLAYED.contains(format)) {
						check(tryOfFormat.invoke(null, through, format) == null,
								where + " must refuse Sodium's writes over a consumer that refuses them, so that the game draws them");
						continue;
					}
					check(tryOf.invoke(null, through) == through && tryOfFormat.invoke(null, through, format) == through,
							where + " must take Sodium's writes over a consumer without Sodium's writer");
					pushFrom(push, through, vertices, SAMPLES, format);
					String difference = difference(expected, target.bytes(), format);
					check(difference == null, where + ": Sodium's vertices drawn on through the vertex methods must be what the"
							+ " vertex methods write: " + difference);
				}
			}
		}
	}

	/**
	 * CORE-4b: every normal byte comes back the same when Sodium's vertices are drawn on through the vertex methods: read as
	 * the byte over 127, written back as the game writes normals (clamped, times 127, toward zero).
	 */
	private static void normalBytes() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Method push = loader.loadClass(WRITER.replace('/', '.'))
				.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		VertexFormat format = DefaultVertexFormat.NEW_ENTITY;
		int count = 255;
		byte[] source;
		try (Buffer plain = new Buffer(format)) {
			for (int index = 0; index < count; index++) {
				plain.builder.addVertex(index, -index, 0.5F, 0xFF336699, 0.25F, 0.75F, 0, 0xF000F0, 0.0F, 1.0F, 0.0F);
			}
			source = plain.bytes();
		}
		int stride = format.getVertexSize();
		int normal = format.getOffset(VertexFormatElement.NORMAL);
		for (int index = 0; index < count; index++) {
			source[index * stride + normal] = (byte) (index - 127);
			source[index * stride + normal + 1] = (byte) (127 - index);
			source[index * stride + normal + 2] = (byte) (index * 7 % 255 - 127);
		}
		ByteBuffer vertices = ByteBuffer.allocateDirect(source.length);
		vertices.put(0, source);
		try (Buffer target = new Buffer(format)) {
			Object alpha = loader.loadClass(ALPHA).getConstructor(VertexConsumer.class, float.class)
					.newInstance(target.builder, 1.0F);
			pushFrom(push, alpha, vertices, count, format);
			String difference = difference(source, target.bytes(), format);
			check(difference == null,
					"Sodium's vertices drawn on through the vertex methods must keep every normal byte: " + difference);
		}
	}

	/**
	 * CORE-4b: the aura mist's quad recorder takes Sodium's writes of a model and records the quads it records vertex by
	 * vertex: the same corners, the normals as near as Sodium's bytes keep them.
	 */
	private static void recorderWrites() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOfFormat = writer.getMethod("tryOf", VertexConsumer.class, VertexFormat.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		VertexFormat format = DefaultVertexFormat.NEW_ENTITY;
		Constructor<?> constructor = loader.loadClass(MIST_RECORDER).getDeclaredConstructor();
		constructor.setAccessible(true);
		Object byVertex = constructor.newInstance();
		draw((VertexConsumer) byVertex, format);
		byte[] source = plainBytes(format);
		ByteBuffer vertices = ByteBuffer.allocateDirect(source.length);
		vertices.put(0, source);
		Object raw = constructor.newInstance();
		check(writer.isInstance(raw) && tryOfFormat.invoke(null, raw, format) == raw
						&& tryOfFormat.invoke(null, raw, UNREAD) == null,
				"the aura mist's quad recorder must take Sodium's writes in the formats it can read, and those only");
		pushFrom(push, raw, vertices, SAMPLES, format);
		Object expected = finish(byVertex);
		Object actual = finish(raw);
		int size = quadCount(expected);
		check(size == SAMPLES / 4 && quadCount(actual) == size,
				"the aura mist's quad recorder must record Sodium's quads: " + quadCount(actual) + " of " + size);
		float[] expectedPoints = floats(expected, "points");
		float[] actualPoints = floats(actual, "points");
		check(Arrays.equals(Arrays.copyOf(expectedPoints, size * 12), Arrays.copyOf(actualPoints, size * 12)),
				"the aura mist's quad recorder must record the corners Sodium writes");
		float[] expectedNormals = floats(expected, "normals");
		float[] actualNormals = floats(actual, "normals");
		for (int index = 0; index < size * 3; index++) {
			check(Math.abs(expectedNormals[index] - actualNormals[index]) <= 0.02F,
					"the aura mist's quad recorder must record the normals Sodium writes: " + actualNormals[index] + " for "
							+ expectedNormals[index]);
		}
	}

	/**
	 * CORE-4c: the barrage consumer, the surface consumer and a barrage fist's writer take Sodium's writes over a buffer that
	 * refuses them too (a shader pack's entity buffer) and draw them through their own vertex methods: the buffer gets, byte
	 * for byte, what those methods write, and the fist's writer counts the same vertices as its fist's.
	 */
	private static void replayingWriters() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOf = writer.getMethod("tryOf", VertexConsumer.class);
		Method tryOfFormat = writer.getMethod("tryOf", VertexConsumer.class, VertexFormat.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		VertexFormat format = DefaultVertexFormat.NEW_ENTITY;
		byte[] source = plainBytes(format);
		ByteBuffer vertices = ByteBuffer.allocateDirect(source.length);
		for (String name : new String[] {BARRAGE, SURFACE, RANGE_WRITER}) {
			Object fist = new Object();
			Object drawnRanges = ranges(loader);
			byte[] expected;
			try (Buffer reference = new Buffer(format)) {
				draw(forwardingOver(loader, name, drawnRanges, reference.builder, fist), format);
				expected = reference.bytes();
			}
			Object pushedRanges = ranges(loader);
			vertices.put(0, source);
			try (Buffer target = new Buffer(format)) {
				Object through = forwardingOver(loader, name, pushedRanges, target.builder, fist);
				check(tryOf.invoke(null, through) == through && tryOfFormat.invoke(null, through, format) == through,
						name + " over a buffer that refuses Sodium's writes must take them");
				pushFrom(push, through, vertices, SAMPLES, format);
				String difference = difference(expected, target.bytes(), format);
				check(difference == null, name + ": Sodium's vertices drawn through its own vertex methods must be what those"
						+ " methods write: " + difference);
			}
			if (name.equals(RANGE_WRITER)) {
				Method take = drawnRanges.getClass().getDeclaredMethod("take", int.class, boolean.class);
				take.setAccessible(true);
				Object drawn = take.invoke(drawnRanges, SAMPLES, true);
				Object pushed = take.invoke(pushedRanges, SAMPLES, true);
				check(List.of(new SurfaceRange(fist, 0, SAMPLES)).equals(drawn) && drawn.equals(pushed),
						"Sodium's writes through a fist's writer over a refusing buffer must count as that fist's vertices: "
								+ pushed + " for " + drawn);
			}
		}
	}

	/**
	 * D-P13A-05: Sodium writes a particle's quad in the particle format in place of the particle's own renderRotatedQuad,
	 * wherever the consumer takes that format. A particle drawn in an entity buffer (Purple Haze's virus) adds the overlay
	 * and the normal there; so every core consumer over such a buffer must refuse the particle format, as the buffer does,
	 * and leave the particle to draw itself, while models and name tags still go through it.
	 */
	private static void particlesOverEntityBuffer() throws ReflectiveOperationException {
		WriterLoader loader = new WriterLoader();
		Class<?> writer = loader.loadClass(WRITER.replace('/', '.'));
		Method tryOfFormat = writer.getMethod("tryOf", VertexConsumer.class, VertexFormat.class);
		Method push = writer.getMethod("sodium$push", MemoryStack.class, long.class, int.class, VertexFormat.class);
		byte[] quad = Arrays.copyOf(plainBytes(DefaultVertexFormat.PARTICLE), 4 * DefaultVertexFormat.PARTICLE.getVertexSize());
		ByteBuffer vertices = ByteBuffer.allocateDirect(quad.length);
		List<String> faults = new ArrayList<>();
		for (String name : List.of(ALPHA, ITEM_TINT, LIVING_TINT, STAND_TINT, PHANTOM_TINT, BARRAGE, SURFACE, RANGE_WRITER)) {
			byte[] expected;
			try (Buffer reference = new Buffer(DefaultVertexFormat.NEW_ENTITY)) {
				particleQuad(over(loader, name, reference.builder));
				expected = reference.bytes();
			}
			vertices.put(0, quad);
			try (Buffer target = new Buffer(DefaultVertexFormat.NEW_ENTITY)) {
				VertexConsumer consumer = over(loader, name, target.builder);
				// as Sodium's SingleQuadParticleMixin: its own quad where the consumer takes it, else the particle's
				if (tryOfFormat.invoke(null, consumer, DefaultVertexFormat.PARTICLE) != null) {
					pushFrom(push, consumer, vertices, 4, DefaultVertexFormat.PARTICLE);
				}
				else {
					particleQuad(consumer);
				}
				String difference = difference(expected, target.bytes(), DefaultVertexFormat.NEW_ENTITY);
				if (difference != null) {
					faults.add(name + ": " + difference);
				}
				for (VertexFormat format : REPLAYED) {
					if (tryOfFormat.invoke(null, consumer, format) != consumer) {
						faults.add(name + " must still take " + formatName(format));
					}
				}
				VertexConsumer outer = over(loader, ALPHA, consumer);
				if (tryOfFormat.invoke(null, outer, DefaultVertexFormat.PARTICLE) != null) {
					faults.add("the alpha consumer over " + name + " takes the particle format");
				}
			}
			catch (InvocationTargetException | IllegalStateException crash) {
				faults.add(name + " crashes: " + (crash.getCause() != null ? crash.getCause() : crash));
			}
		}
		check(faults.isEmpty(), "a particle that adds its overlay and normal itself must reach an entity buffer as it draws"
				+ " itself:\n  " + String.join("\n  ", faults));
	}

	/** One quad as a particle in an entity buffer draws it: the particle's elements, then its own overlay and normal. */
	private static void particleQuad(VertexConsumer consumer) {
		for (int index = 0; index < 4; index++) {
			consumer.addVertex(index * 0.5F - 1.25F, index * index * 0.1F, index / 3.0F - 0.75F)
					.setOverlay(0x000A0000).setNormal(0.0F, 0.0F, 1.0F);
			consumer.setUv(index / 8.0F + 0.03125F, 1.0F - index / 7.0F);
			consumer.setColor(COLORS[index] >> 16 & 0xFF, COLORS[index] >> 8 & 0xFF, COLORS[index] & 0xFF, COLORS[index] >>> 24);
			consumer.setLight(index * 32 | (240 - index * 16) << 16);
		}
	}

	private static VertexConsumer over(WriterLoader loader, String name, VertexConsumer inner)
			throws ReflectiveOperationException {
		return name.equals(ALPHA) || TRANSFORMING.contains(name) ? transforming(loader, name, inner)
				: forwardingOver(loader, name, ranges(loader), inner, new Object());
	}

	private static VertexConsumer forwardingOver(WriterLoader loader, String name, Object ranges, VertexConsumer inner,
			Object fist) throws ReflectiveOperationException {
		return (VertexConsumer) (name.equals(RANGE_WRITER) ? rangeWriter(loader, ranges, inner, fist)
				: wrap(loader.loadClass(name), inner));
	}

	private static Object finish(Object recorder) throws ReflectiveOperationException {
		Method finish = recorder.getClass().getDeclaredMethod("finish");
		finish.setAccessible(true);
		return finish.invoke(recorder);
	}

	private static int quadCount(Object quads) throws ReflectiveOperationException {
		Method size = quads.getClass().getDeclaredMethod("size");
		size.setAccessible(true);
		return (int) size.invoke(quads);
	}

	private static float[] floats(Object quads, String name) throws ReflectiveOperationException {
		java.lang.reflect.Field field = quads.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return (float[]) field.get(quads);
	}

	private static final int SAMPLES = 8;
	private static final int[] COLORS = {0xFFFFFFFF, 0x80FF0000, 0x00000000, 0xC012AB34, 0x7F7F7F7F, 0xFF00FF00, 0x01FEDCBA,
			0xE0102030};
	private static final float[][] NORMALS = {{0.0F, 1.0F, 0.0F}, {0.0F, -1.0F, 0.0F}, {1.0F, 0.0F, 0.0F}, {-1.0F, 0.0F, 0.0F},
			{0.0F, 0.0F, 1.0F}, {0.6F, -0.8F, 0.0F}, {-0.267F, 0.534F, -0.802F}, {0.577F, 0.577F, -0.577F}};
	private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("rotp_test", "tint");

	/** Draws the sample vertices through {@code consumer} as the game does: a model's in one call, the rest element by element. */
	private static void draw(VertexConsumer consumer, VertexFormat format) {
		for (int index = 0; index < SAMPLES; index++) {
			float x = index * 0.5F - 1.25F;
			float y = index * index * 0.1F;
			float z = index / 3.0F - 0.75F;
			int color = COLORS[index];
			float u = index / 8.0F + 0.03125F;
			float v = 1.0F - index / 7.0F;
			int overlay = index | (10 - index) << 16;
			int light = index * 32 | (240 - index * 16) << 16;
			float[] normal = NORMALS[index];
			if (format == DefaultVertexFormat.NEW_ENTITY) {
				consumer.addVertex(x, y, z, color, u, v, overlay, light, normal[0], normal[1], normal[2]);
				continue;
			}
			consumer.addVertex(x, y, z);
			if (format.contains(VertexFormatElement.COLOR)) {
				consumer.setColor(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, color >>> 24);
			}
			if (format.contains(VertexFormatElement.UV0)) {
				consumer.setUv(u, v);
			}
			if (format.contains(VertexFormatElement.UV1)) {
				consumer.setOverlay(overlay);
			}
			if (format.contains(VertexFormatElement.UV2)) {
				consumer.setLight(light);
			}
			if (format.contains(VertexFormatElement.NORMAL)) {
				consumer.setNormal(normal[0], normal[1], normal[2]);
			}
		}
	}

	/**
	 * Sodium's write of the vertices in {@code vertices}. The buffer's cleaner frees that memory once the buffer is unreachable,
	 * which, its address taken, it would be while the writer reads it; Sodium's own, on its MemoryStack, no collector frees.
	 */
	private static void pushFrom(Method push, Object writer, ByteBuffer vertices, int count, VertexFormat format)
			throws ReflectiveOperationException {
		try {
			push.invoke(writer, null, MemoryUtil.memAddress(vertices), count, format);
		}
		finally {
			Reference.reachabilityFence(vertices);
		}
	}

	private static ByteBuffer direct(byte[] bytes) {
		return ByteBuffer.allocateDirect(bytes.length).put(0, bytes);
	}

	/** The sample vertices as the game's buffer writes them, as Sodium hands them over. */
	private static byte[] plainBytes(VertexFormat format) {
		try (Buffer plain = new Buffer(format)) {
			draw(plain.builder, format);
			return plain.bytes();
		}
	}

	/** The first element byte (padding aside) where {@code actual} differs from {@code expected}; null where none does. */
	private static String difference(byte[] expected, byte[] actual, VertexFormat format) {
		int stride = format.getVertexSize();
		if (expected.length != actual.length) {
			return actual.length / stride + " vertices for " + expected.length / stride;
		}
		for (int vertex = 0; vertex < expected.length / stride; vertex++) {
			for (VertexFormatElement element : format.getElements()) {
				int at = vertex * stride + format.getOffset(element);
				for (int index = 0; index < element.byteSize(); index++) {
					if (expected[at + index] != actual[at + index]) {
						return "vertex " + vertex + ", " + format.getElementName(element) + " byte " + index + ": "
								+ (actual[at + index] & 0xFF) + " for " + (expected[at + index] & 0xFF);
					}
				}
			}
		}
		return null;
	}

	private static String formatName(VertexFormat format) {
		return format == DefaultVertexFormat.NEW_ENTITY ? "the entity format" : format == GLYPH ? "the text format"
				: format == DefaultVertexFormat.PARTICLE ? "the particle format" : "the line format";
	}

	private static int swapRedBlue(int argb) {
		return (argb >>> 25) << 24 | (argb & 0xFF) << 16 | argb & 0xFF00 | argb >> 16 & 0xFF;
	}

	private static int darken(int argb) {
		return argb & 0xFF000000 | argb >> 1 & 0x7F7F7F;
	}

	/** One of the core's consumers that change what is drawn through them, over {@code delegate}, as the core makes it. */
	private static VertexConsumer transforming(WriterLoader loader, String name, VertexConsumer delegate)
			throws ReflectiveOperationException {
		Class<?> type = loader.loadClass(name);
		if (name.equals(ALPHA)) {
			return (VertexConsumer) type.getConstructor(VertexConsumer.class, float.class).newInstance(delegate, 0.5F);
		}
		if (name.equals(PHANTOM_TINT)) {
			Constructor<?> constructor = type.getDeclaredConstructor(VertexConsumer.class, float.class, float.class, float.class,
					float.class, int.class, int.class);
			constructor.setAccessible(true);
			// the gold look's body, its overlay most of the way to white
			return (VertexConsumer) constructor.newInstance(delegate, 1.0F, 0.84F, 0.35F, 0.88F, 12, 10);
		}
		Constructor<?> resolved = loader.loadClass(name.substring(0, name.indexOf('$')) + "$ResolvedTint")
				.getDeclaredConstructors()[0];
		resolved.setAccessible(true);
		Object swap;
		Object darken;
		if (name.equals(ITEM_TINT)) {
			ItemMaterialTint tint = SodiumVertexWriterSmokeTest::swapRedBlue;
			Constructor<?> constructor = type.getDeclaredConstructor(VertexConsumer.class, resolved.getDeclaringClass());
			constructor.setAccessible(true);
			return (VertexConsumer) constructor.newInstance(delegate, resolved.newInstance(OWNER, tint));
		}
		if (name.equals(LIVING_TINT)) {
			swap = resolved.newInstance(OWNER, (LivingEntityMaterialTint) SodiumVertexWriterSmokeTest::swapRedBlue);
			darken = resolved.newInstance(OWNER, (LivingEntityMaterialTint) SodiumVertexWriterSmokeTest::darken);
		}
		else {
			swap = resolved.newInstance(OWNER, (StandMaterialTint) SodiumVertexWriterSmokeTest::swapRedBlue);
			darken = resolved.newInstance(OWNER, (StandMaterialTint) SodiumVertexWriterSmokeTest::darken);
		}
		Constructor<?> constructor = type.getDeclaredConstructor(VertexConsumer.class, List.class);
		constructor.setAccessible(true);
		return (VertexConsumer) constructor.newInstance(delegate, List.of(swap, darken));
	}

	/** The game's buffer builder over memory of its own. */
	private static final class Buffer implements AutoCloseable {
		private final ByteBufferBuilder memory = new ByteBufferBuilder(256);
		private final BufferBuilder builder;

		private Buffer(VertexFormat format) {
			builder = new BufferBuilder(memory, VertexFormat.Mode.QUADS, format);
		}

		private byte[] bytes() {
			try (MeshData mesh = builder.buildOrThrow()) {
				ByteBuffer data = mesh.vertexBuffer();
				byte[] bytes = new byte[data.remaining()];
				data.get(data.position(), bytes);
				return bytes;
			}
		}

		@Override
		public void close() {
			memory.close();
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
		return writerNode(WriterFixture.class);
	}

	private static ClassNode writerNode(Class<?> fixture) throws IOException {
		try (InputStream in = SodiumVertexWriterSmokeTest.class.getClassLoader()
				.getResourceAsStream(Type.getInternalName(fixture) + ".class")) {
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(new ClassRemapper(node, new SimpleRemapper(toSodium(fixture))), 0);
			return node;
		}
	}

	private static Map<String, String> toSodium(Class<?> fixture) {
		return Map.of(Type.getInternalName(fixture), WRITER);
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
		// the stand-in under Sodium's name, and the consumer that takes its writes
		private final Class<?> fixture;
		private final Class<?> recording;

		private WriterLoader() {
			this(WriterFixture.class, RecordingConsumer.class);
		}

		private WriterLoader(Class<?> fixture, Class<?> recording) {
			super(SodiumVertexWriterSmokeTest.class.getClassLoader());
			this.fixture = fixture;
			this.recording = recording;
		}

		@Override
		protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			String source = name.equals(WRITER.replace('/', '.')) ? fixture.getName() : name;
			boolean own = source.equals(fixture.getName()) || name.equals(recording.getName())
					|| WRITERS.contains(name) || name.equals(HELPER) || name.startsWith(HELPER + "$") || name.equals(RANGES)
					|| name.startsWith(RANGES + "$") || name.equals(TRANSFORMER) || name.startsWith(TRANSFORMER + "$")
					|| TRANSFORMING.stream().map(nested -> nested.substring(0, nested.indexOf('$')))
							.anyMatch(outer -> name.equals(outer) || name.startsWith(outer + "$"));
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
				if (name.equals(source) && !name.equals(recording.getName())) {
					// The core's own classes keep their nest: the helper and its record are loaded here together.
					new ClassReader(in).accept(node, 0);
				}
				else {
					new ClassReader(in).accept(new ClassRemapper(node, new SimpleRemapper(toSodium(fixture))) {
						@Override public void visitNestHost(String nestHost) {}
						@Override public void visitInnerClass(String innerName, String outerName, String simpleName, int access) {}
					}, 0);
				}
				if (WRITERS.contains(name)) {
					String problem = SodiumVertexWriterGuard.implement(node, writerNode(fixture));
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

	/** Sodium's writer interface without the two-argument tryOf, under the older method names. */
	public interface OlderWriterFixture {
		static OlderWriterFixture tryOf(VertexConsumer consumer) {
			return consumer instanceof OlderWriterFixture writer && writer.canUseIntrinsics() ? writer : null;
		}

		void push(MemoryStack stack, long pointer, int count, VertexFormat format);

		default boolean canUseIntrinsics() {
			return true;
		}
	}

	/** A consumer that takes the older Sodium's writes and keeps the last one. */
	public static final class OlderRecordingConsumer extends PlainConsumer implements OlderWriterFixture {
		public long pointer;
		public int count;

		@Override
		public void push(MemoryStack stack, long pointer, int count, VertexFormat format) {
			this.pointer = pointer;
			this.count = count;
		}
	}

	/** Once it watches a buffer, collects garbage at the next vertex and notes whether that buffer lived through it. */
	private static final class CollectingConsumer extends PlainConsumer {
		private ByteBuffer held;
		private WeakReference<ByteBuffer> watched;
		private Boolean kept;

		private void watch(ByteBuffer buffer) {
			held = buffer;
			watched = new WeakReference<>(buffer);
		}

		/** The watched buffer, now held only by whoever takes it. */
		private ByteBuffer release() {
			ByteBuffer buffer = held;
			held = null;
			return buffer;
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			if (watched != null && kept == null) {
				System.gc();
				kept = watched.get() != null;
			}
			return this;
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
