package rotp.core.client.rendertype;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.core.modcompat.RenderHook;

/**
 * Sodium's raw vertex writes ({@code VertexBufferWriter}) passed through a forwarding consumer to the consumer it wraps,
 * as Sodium's own wrappers do: the wrapper accepts them exactly when the wrapped consumer does. The core's mixin plugin
 * adds the interface to the forwarding classes only when Sodium's interface is present and every method it requires is
 * there; without Sodium nothing here runs. Read at run time, so the core has no Sodium dependency.
 */
final class SodiumVertexWriter {
	private static final String WRITER = "net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter";
	private static final RenderHook.Member TRY_OF = new RenderHook.Member(RenderHook.Kind.STATIC_METHOD,
			WRITER.replace('.', '/'), "tryOf", "(Lcom/mojang/blaze3d/vertex/VertexConsumer;)L" + WRITER.replace('.', '/') + ";");
	private static final RenderHook HOOK = new RenderHook("sodium-vertex-writer", TRY_OF);

	private SodiumVertexWriter() {}

	/** The wrapped consumer takes Sodium's writes. */
	static boolean canUse(VertexConsumer delegate) {
		Access access = Access.INSTANCE;
		if (access == null || HOOK.isUnavailable()) {
			return false;
		}
		try {
			return (Object) access.tryOf().invokeExact(delegate) != null;
		}
		catch (Throwable failure) {
			HOOK.failCall(TRY_OF, failure);
			return false;
		}
	}

	/** The wrapped consumer takes Sodium's writes in {@code format}. */
	static boolean canUse(VertexConsumer delegate, VertexFormat format) {
		Access access = Access.INSTANCE;
		if (access == null || HOOK.isUnavailable()) {
			return false;
		}
		if (access.tryOfFormat() == null) {
			return canUse(delegate);
		}
		try {
			return (Object) access.tryOfFormat().invokeExact(delegate, format) != null;
		}
		catch (Throwable failure) {
			HOOK.failCall(TRY_OF, failure);
			return false;
		}
	}

	/** Hands {@code count} vertices at {@code pointer} in {@code format} to the wrapped consumer's writer. */
	static void push(VertexConsumer delegate, MemoryStack stack, long pointer, int count, VertexFormat format) {
		Access access = Access.INSTANCE;
		if (access == null) {
			throw new IllegalStateException("Sodium's vertex writer is unavailable");
		}
		Object writer;
		try {
			writer = (Object) access.tryOf().invokeExact(delegate);
		}
		catch (Throwable failure) {
			throw rethrow(failure);
		}
		if (writer == null) {
			// Sodium only pushes after canUse said yes; the wrapped consumer changed its mind, as Sodium's own of() reports it.
			throw new IllegalArgumentException("The class " + delegate.getClass().getName()
					+ " does not accept Sodium's vertex writes");
		}
		try {
			access.push().invokeExact(writer, stack, pointer, count, format);
		}
		catch (Throwable failure) {
			throw rethrow(failure);
		}
	}

	private static RuntimeException rethrow(Throwable failure) {
		if (failure instanceof RuntimeException runtime) {
			throw runtime;
		}
		if (failure instanceof Error error) {
			throw error;
		}
		throw new IllegalStateException(failure);
	}

	private record Access(MethodHandle tryOf, MethodHandle tryOfFormat, MethodHandle push) {
		private static final Access INSTANCE = resolve();

		private static Access resolve() {
			Class<?> writer;
			try {
				writer = Class.forName(WRITER, false, SodiumVertexWriter.class.getClassLoader());
			}
			catch (ClassNotFoundException | LinkageError absent) {
				return null;
			}
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			try {
				MethodHandle tryOf = lookup.findStatic(writer, "tryOf", MethodType.methodType(writer, VertexConsumer.class))
						.asType(MethodType.methodType(Object.class, VertexConsumer.class));
				MethodHandle tryOfFormat;
				try {
					tryOfFormat = lookup.findStatic(writer, "tryOf",
							MethodType.methodType(writer, VertexConsumer.class, VertexFormat.class))
							.asType(MethodType.methodType(Object.class, VertexConsumer.class, VertexFormat.class));
				}
				catch (NoSuchMethodException older) {
					tryOfFormat = null;
				}
				MethodType push = MethodType.methodType(void.class, MemoryStack.class, long.class, int.class, VertexFormat.class);
				MethodHandle pushHandle;
				try {
					pushHandle = lookup.findVirtual(writer, "sodium$push", push);
				}
				catch (NoSuchMethodException older) {
					pushHandle = lookup.findVirtual(writer, "push", push);
				}
				return new Access(tryOf, tryOfFormat, pushHandle.asType(push.insertParameterTypes(0, Object.class)));
			}
			catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
				HOOK.fail(failure.toString());
				return null;
			}
		}
	}
}
