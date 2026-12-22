package rotp.core.core;

import java.io.IOException;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.service.MixinService;

import net.neoforged.fml.loading.LoadingModList;
import rotp.core.modcompat.RenderHook;

/**
 * A method of another mod that an optional mixin needs, and the instruction in it the mixin hangs on. An add-on asks with
 * {@link #fits} in the plugin of its mixin list, on both sides. The other mod's classes are read there and not loaded.
 */
public record HookTarget(String owner, String name, String desc, boolean isStatic,
		Predicate<AbstractInsnNode> anchor, String anchorLabel) {
	/** For a lambda, which only the compiler names. */
	static final String ANY_NAME = "*";

	@FunctionalInterface
	interface ClassBytes {
		ClassNode read(String binaryName) throws ClassNotFoundException, IOException;
	}

	// ModLauncher exposes these bytes with transformers enabled, without defining the target class.
	static final ClassBytes GAME = name -> MixinService.getService().getBytecodeProvider().getClassNode(name, true);

	static boolean installed(String modId) {
		LoadingModList mods = LoadingModList.get();
		return mods != null && mods.getModFileById(modId) != null;
	}

	static HookTarget method(String owner, String name, String desc, boolean isStatic) {
		return new HookTarget(owner, name, desc, isStatic, insn -> true, "code");
	}

	static HookTarget call(String owner, String name, String desc, boolean isStatic,
			int opcode, String callOwner, String callName, String callDesc) {
		return new HookTarget(owner, name, desc, isStatic, insn -> insn instanceof MethodInsnNode call
				&& call.getOpcode() == opcode && callOwner.equals(call.owner) && callName.equals(call.name)
				&& callDesc.equals(call.desc), "INVOKE " + callOwner + "#" + callName + callDesc);
	}

	/**
	 * A place in the words of the mixin's own annotations, so that a mixin and its plugin can share the text.
	 *
	 * @param owner the target class, as the plugin is asked for it
	 * @param method {@code name(arguments)result}, as in {@code @Inject(method = ...)}
	 * @param at {@code Lowner;name(arguments)result} or {@code Lowner;field:type}, as in {@code @At(target = ...)}; null for a mixin at
	 *           the start or the end of the method
	 */
	public static HookTarget of(String owner, boolean isStatic, String method, @Nullable String at) {
		int arguments = method.indexOf('(');
		return new HookTarget(owner.replace('.', '/'), method.substring(0, arguments), method.substring(arguments), isStatic,
				insn -> at == null || at.equals(member(insn)), at == null ? "code" : at);
	}

	@Nullable
	private static String member(AbstractInsnNode insn) {
		if (insn instanceof MethodInsnNode call) return "L" + call.owner + ";" + call.name + call.desc;
		return insn instanceof FieldInsnNode field ? "L" + field.owner + ";" + field.name + ":" + field.desc : null;
	}

	/**
	 * Whether a mixin that needs all these places can go in. False without the mod, and false after one line in the log when the mod
	 * no longer has one of them.
	 *
	 * @param branch the name of the hook in the log
	 */
	public static boolean fits(String modId, String branch, HookTarget... places) {
		return installed(modId) && check(branch, List.of(places), GAME);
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
		String problem = "missing method " + name + desc;
		for (MethodNode method : node.methods) {
			if (!name.equals(ANY_NAME) && !name.equals(method.name) || !desc.equals(method.desc)) continue;
			if (((method.access & Opcodes.ACC_STATIC) != 0) != isStatic) {
				problem = isStatic ? "method must be static" : "method must be an instance method";
				continue;
			}
			for (AbstractInsnNode insn : method.instructions) {
				if (anchor.test(insn)) return null;
			}
			problem = "missing anchor " + anchorLabel;
		}
		return problem;
	}
}
