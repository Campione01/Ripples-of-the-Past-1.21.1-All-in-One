package rotp.core.core;

import java.io.IOException;
import java.util.List;
import java.util.function.Predicate;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.service.MixinService;

import rotp.core.modcompat.RenderHook;

/** A method of another mod that an optional mixin needs, and the instruction in it the mixin hangs on. */
record HookTarget(String owner, String name, String desc, boolean isStatic,
		Predicate<AbstractInsnNode> anchor, String anchorLabel) {

	@FunctionalInterface
	interface ClassBytes {
		ClassNode read(String binaryName) throws ClassNotFoundException, IOException;
	}

	// ModLauncher exposes these bytes with transformers enabled, without defining the target class.
	static final ClassBytes GAME = name -> MixinService.getService().getBytecodeProvider().getClassNode(name, true);

	static HookTarget method(String owner, String name, String desc, boolean isStatic) {
		return new HookTarget(owner, name, desc, isStatic, insn -> true, "code");
	}

	static HookTarget call(String owner, String name, String desc, boolean isStatic,
			int opcode, String callOwner, String callName, String callDesc) {
		return new HookTarget(owner, name, desc, isStatic, insn -> insn instanceof MethodInsnNode call
				&& call.getOpcode() == opcode && callOwner.equals(call.owner) && callName.equals(call.name)
				&& callDesc.equals(call.desc), "INVOKE " + callOwner + "#" + callName + callDesc);
	}

	/** False when one of them is gone, which is then said once for the whole branch. */
	static boolean check(String branch, List<HookTarget> targets, ClassBytes classes) {
		for (HookTarget target : targets) {
			String problem = target.problem(classes);
			if (problem != null) {
				RenderHook.warnUnavailable(branch, target.owner, target.name, target.desc, problem);
				return false;
			}
		}
		return true;
	}

	String problem(ClassBytes classes) {
		ClassNode node;
		try {
			node = classes.read(owner.replace('/', '.'));
		}
		catch (ClassNotFoundException | IOException | RuntimeException | LinkageError failure) {
			return "class " + owner + " (" + failure.getClass().getSimpleName() + ")";
		}
		if (node == null || !owner.equals(node.name)) return "class " + owner;
		for (MethodNode method : node.methods) {
			if (!name.equals(method.name) || !desc.equals(method.desc)) continue;
			if (((method.access & Opcodes.ACC_STATIC) != 0) != isStatic) {
				return isStatic ? "method must be static" : "method must be an instance method";
			}
			for (AbstractInsnNode insn : method.instructions) {
				if (anchor.test(insn)) return null;
			}
			return "missing anchor " + anchorLabel;
		}
		return "missing method " + name + desc;
	}
}
