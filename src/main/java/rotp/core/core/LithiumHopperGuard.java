package rotp.core.core;

import java.util.List;
import java.util.function.Predicate;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Lithium's callbacks have generated names. Only their calls to the single-item helper carry a source. */
final class LithiumHopperGuard {
	private static final String BRANCH = "lithium-hopper-transfer";
	private static final String PACKAGE = "net/caffeinemc/mods/lithium/common/hopper/";
	private static final String HELPER = PACKAGE + "HopperHelper";
	private static final String MOVE = "tryMoveSingleItem";
	private static final String CONTAINER = "Lnet/minecraft/world/Container;";
	private static final String STACK = "Lnet/minecraft/world/item/ItemStack;";
	private static final String FACE = "Lnet/minecraft/core/Direction;";
	private static final String MOVE_ONE = "(" + CONTAINER + STACK + FACE + ")Z";
	private static final String INTO_SLOT = "(" + CONTAINER + "Lnet/minecraft/world/WorldlyContainer;" + STACK + STACK + "I" + FACE + ")Z";
	private static final String WORLD = "(Lnet/minecraft/world/level/Level;";
	private static final String RESULT = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;";
	private static final String PUSH = WORLD + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/HopperBlockEntity;"
			+ RESULT + CONTAINER + FACE + ")V";
	private static final String PULL = WORLD + "Lnet/minecraft/world/level/block/entity/Hopper;" + RESULT + CONTAINER + ")V";
	private static final List<HookTarget> HOOKS = List.of(
			HookTarget.call(HELPER, MOVE, MOVE_ONE, true, Opcodes.INVOKESTATIC, HELPER, MOVE, INTO_SLOT),
			HookTarget.of(HELPER, true, MOVE + INTO_SLOT, CONTAINER + "setItem(I" + STACK + ")V"),
			HookTarget.of(HELPER, true, MOVE + INTO_SLOT, STACK + "grow(I)V"));

	private final Predicate<String> installed;
	private final HookTarget.ClassBytes classes;
	private Boolean available;

	LithiumHopperGuard(Predicate<String> installed, HookTarget.ClassBytes classes) {
		this.installed = installed;
		this.classes = classes;
	}

	synchronized boolean available() {
		if (available == null) available = installed.test("lithium") && HookTarget.check(BRANCH, HOOKS, classes);
		return available;
	}

	void postApply(ClassNode hopper) {
		if (!available()) return;
		Site push = site(hopper, PUSH, true);
		Site pull = site(hopper, PULL, false);
		if (push == null || pull == null) {
			HookWarnings.warnUnavailable(BRANCH, HELPER, MOVE, MOVE_ONE, "missing hopper source or slot");
			return;
		}
		push.wrap();
		pull.wrap();
	}

	// The callback parameters identify the containers. The local holding the source index has no fixed number.
	private static Site site(ClassNode hopper, String descriptor, boolean push) {
		Site found = null;
		for (MethodNode method : hopper.methods) {
			if ((method.access & Opcodes.ACC_STATIC) == 0 || !descriptor.equals(method.desc)) continue;
			for (AbstractInsnNode insn : method.instructions) {
				if (!(insn instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKESTATIC
						|| !HELPER.equals(call.owner) || !MOVE.equals(call.name) || !MOVE_ONE.equals(call.desc)) continue;
				if (found != null) return null;
				int slot = sourceSlot(call, push);
				if (slot < 0) return null;
				found = new Site(method, call, push ? 2 : 3, slot);
			}
		}
		return found;
	}

	// Follow the offer to the stack list read or removeItem, including a sided inventory's remapped slot.
	private static int sourceSlot(MethodInsnNode call, boolean push) {
		if (!(previous(previous(call)) instanceof VarInsnNode offered) || offered.getOpcode() != Opcodes.ALOAD
				|| !loads(previous(offered), push ? 4 : 1)) return -1;
		for (AbstractInsnNode step = previous(offered); step != null; step = previous(step)) {
			if (!(step instanceof VarInsnNode store) || store.getOpcode() != Opcodes.ASTORE || store.var != offered.var) continue;
			AbstractInsnNode value = previous(store);
			if (push && value != null && value.getOpcode() == Opcodes.CHECKCAST) value = previous(value);
			if (!(value instanceof MethodInsnNode read)) return -1;
			AbstractInsnNode index = previous(read);
			if (push) {
				if (!(PACKAGE + "LithiumStackList").equals(read.owner) || !"get".equals(read.name)
						|| !"(I)Ljava/lang/Object;".equals(read.desc)) return -1;
			}
			else {
				if (!"net/minecraft/world/Container".equals(read.owner) || !"removeItem".equals(read.name)
						|| !("(II)" + STACK).equals(read.desc) || index == null || index.getOpcode() != Opcodes.ICONST_1) return -1;
				index = previous(index);
				if (!loads(previous(index), 3)) return -1;
			}
			return index instanceof VarInsnNode slot && slot.getOpcode() == Opcodes.ILOAD ? slot.var : -1;
		}
		return -1;
	}

	private static boolean loads(AbstractInsnNode node, int argument) {
		return node instanceof VarInsnNode load && load.getOpcode() == Opcodes.ALOAD && load.var == argument;
	}

	private static AbstractInsnNode previous(AbstractInsnNode node) {
		if (node == null) return null;
		do node = node.getPrevious(); while (node != null && node.getOpcode() < 0);
		return node;
	}

	private record Site(MethodNode method, MethodInsnNode call, int source, int slot) {
		void wrap() {
			// A constant handle lets the bridge call the original directly without linking the core against Lithium.
			var extra = new InsnList();
			extra.add(new VarInsnNode(Opcodes.ALOAD, source));
			extra.add(new VarInsnNode(Opcodes.ILOAD, slot));
			extra.add(new LdcInsnNode(new Handle(Opcodes.H_INVOKESTATIC, HELPER, MOVE, MOVE_ONE, false)));
			method.instructions.insertBefore(call, extra);
			method.maxStack += 3;
			call.owner = "rotp/core/subsystems/history/items/LithiumHopperMove";
			call.name = "transfer";
			call.desc = "(" + CONTAINER + STACK + FACE + CONTAINER + "ILjava/lang/invoke/MethodHandle;)Z";
		}
	}
}
