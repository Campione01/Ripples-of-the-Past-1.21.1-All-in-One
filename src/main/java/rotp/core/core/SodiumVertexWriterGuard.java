package rotp.core.core;

import java.io.IOException;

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
 */
public final class SodiumVertexWriterGuard {
	public static final String WRITER = "net/caffeinemc/mods/sodium/api/vertex/buffer/VertexBufferWriter";
	private final IrisRenderMixinGuard.ClassBytes classes;
	private boolean looked;
	private ClassNode writer;

	SodiumVertexWriterGuard() {
		// Raw bytes: the interface is only read here, never defined or transformed.
		this(name -> MixinService.getService().getBytecodeProvider().getClassNode(name, false));
	}

	SodiumVertexWriterGuard(IrisRenderMixinGuard.ClassBytes classes) {
		this.classes = classes;
	}

	/** Called from the mixin plugin's postApply for the targets of {@code SodiumVertexWriterMixin}. */
	synchronized void postApply(ClassNode target) {
		if (!looked) {
			looked = true;
			try {
				writer = classes.read(WRITER.replace('/', '.'));
			}
			catch (ClassNotFoundException | IOException | RuntimeException | LinkageError absent) {
				writer = null;
			}
		}
		if (writer != null) {
			String problem = implement(target, writer);
			if (problem != null) {
				RenderHook.warnUnavailable("sodium-vertex-writer", target.name, "<interface>", WRITER, problem);
			}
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
