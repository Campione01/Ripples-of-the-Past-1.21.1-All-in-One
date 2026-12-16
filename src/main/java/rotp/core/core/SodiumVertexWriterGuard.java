package rotp.core.core;

import java.io.IOException;
import java.io.InputStream;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.service.MixinService;

import rotp.core.modcompat.RenderHook;

/**
 * Lets Sodium write vertices straight through the core's forwarding vertex consumers: after the core's empty
 * {@code SodiumVertexWriterMixin} is applied to one of them, adds Sodium's {@code VertexBufferWriter} interface to it, by
 * name, so the core needs no Sodium dependency. Only when Sodium's interface is there, extends nothing, and the class
 * already has a public method for each abstract one it declares (the guard is on members, not on Sodium's version);
 * otherwise the class stays as it is and Sodium takes its slower vanilla path, as before.
 *
 * <p>Runs inside the mixin plugin: it reads Sodium's interface as raw class bytes and never loads a game or Sodium class.
 */
public final class SodiumVertexWriterGuard {
	public static final String WRITER = "net/caffeinemc/mods/sodium/api/vertex/buffer/VertexBufferWriter";

	/** Opens a class file by its resource name ({@code a/b/C.class}); null when there is none. */
	@FunctionalInterface
	public interface ClassFiles {
		InputStream open(String resource) throws IOException;
	}

	private final ClassFiles files;
	private boolean looked;
	private ClassNode writer;

	SodiumVertexWriterGuard() {
		// Raw bytes through the service: ModLauncher refuses getClassNode(name, false), and nothing is defined here.
		this(resource -> MixinService.getService().getResourceAsStream(resource));
	}

	public SodiumVertexWriterGuard(ClassFiles files) {
		this.files = files;
	}

	/** Called from the mixin plugin's postApply for the targets of {@code SodiumVertexWriterMixin}. */
	public synchronized void postApply(ClassNode target) {
		if (!looked) {
			looked = true;
			writer = read(WRITER);
		}
		if (writer != null) {
			String problem = implement(target, writer);
			if (problem != null) {
				RenderHook.warnUnavailable("sodium-vertex-writer", target.name, "<interface>", WRITER, problem);
			}
		}
	}

	private ClassNode read(String internalName) {
		try (InputStream in = files.open(internalName + ".class")) {
			if (in == null) {
				return null;
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			return node;
		}
		catch (IOException | RuntimeException | LinkageError unreadable) {
			RenderHook.warnUnavailable("sodium-vertex-writer", internalName, "<class>", "", unreadable.toString());
			return null;
		}
	}

	/**
	 * Adds {@code writer} to {@code target}'s interfaces when the target has every method it needs; null when added (or
	 * already there), else the reason it was not.
	 */
	public static String implement(ClassNode target, ClassNode writer) {
		if (!WRITER.equals(writer.name) || (writer.access & Opcodes.ACC_INTERFACE) == 0) {
			return "not Sodium's writer interface: " + writer.name;
		}
		if (writer.interfaces != null && !writer.interfaces.isEmpty()) {
			return "the interface extends " + writer.interfaces;
		}
		if (target.interfaces.contains(WRITER)) {
			return null;
		}
		for (MethodNode required : writer.methods) {
			if ((required.access & Opcodes.ACC_ABSTRACT) == 0 || (required.access & Opcodes.ACC_STATIC) != 0) {
				continue;
			}
			if (!hasPublicInstanceMethod(target, required.name, required.desc)) {
				return "missing method " + required.name + required.desc;
			}
		}
		target.interfaces.add(WRITER);
		return null;
	}

	private static boolean hasPublicInstanceMethod(ClassNode target, String name, String desc) {
		for (MethodNode method : target.methods) {
			if (method.name.equals(name) && method.desc.equals(desc)) {
				return (method.access & Opcodes.ACC_PUBLIC) != 0
						&& (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT)) == 0;
			}
		}
		return false;
	}
}
