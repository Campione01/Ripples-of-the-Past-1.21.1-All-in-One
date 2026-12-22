package rotp.core.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** The guarded mixins on other mods are applied when every place they need is there, and otherwise left out as a group. */
public final class OptionalMixinGuardSmokeTest {
	private static final String WINEFOX = "com/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/";
	private static final String BOSS = WINEFOX + "MagicalWinefoxBossEntity";
	private static final String HEALTH = WINEFOX + "WinefoxBossHealthController";
	private static final String IRIS = "net/irisshaders/iris/";
	private static final String LEVEL = "net/minecraft/client/multiplayer/ClientLevel";
	private static final String RENDERER = IRIS + "pipeline/CompositeRenderer";
	private static final List<String> SKY = List.of("client.render.IrisCelestialSkyPresentationMixin", "client.render.IrisWorldTimeSkyPresentationMixin");
	private static final List<String> COMPOSITE = List.of("client.render.CosmosIrisCompositeMixin");

	private OptionalMixinGuardSmokeTest() {}

	public static void main(String[] args) {
		winefox();
		iris();
		System.out.println("OptionalMixinGuardSmokeTest passed");
	}

	private static void winefox() {
		var mixins = List.of("modcompat.WinefoxBossMixin", "modcompat.WinefoxHealthMixin");
		check(winefox(mixins, winefoxMod()) == 2, "A complete mod must take both mixins");
		check(winefox(mixins, new Classes()) == 0, "Without her mod neither mixin may be applied");
		for (String gone : List.of("isPhaseTwo", "isTransitioning", "hurtGuarded", "write")) {
			check(winefox(mixins, winefoxMod().without(gone)) == 0, "A mixin was applied without " + gone);
		}
		for (String gone : List.of("wouldBlockHitInterval", "isWithinHitInterval", "restore")) {
			check(winefox(mixins, winefoxMod().withoutCall(gone)) == 0, "A mixin was applied without the call of " + gone);
		}
		var renamed = winefoxMod();
		renamed.nodes.remove(HEALTH);
		check(winefox(mixins, renamed) == 0, "A mixin was applied without the class that books her health");
		check(winefox(List.of("damage.LivingLimitMixin"), new Classes()) == 1, "The guard held back a mixin of the core");
	}

	private static long winefox(List<String> mixins, Classes classes) {
		var guard = new WinefoxMixinGuard(classes::read);
		return mixins.stream().filter(guard::shouldApply).count();
	}

	private static Classes winefoxMod() {
		String ask = "(L" + BOSS + ";)Z";
		var mod = new Classes();
		mod.add(BOSS, 0, "isPhaseTwo", "()Z");
		mod.add(BOSS, 0, "isTransitioning", "()Z");
		mod.add(BOSS, 0, "hurtGuarded", "(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
				call(Opcodes.INVOKESTATIC, HEALTH, "wouldBlockHitInterval", ask));
		mod.add(HEALTH, Opcodes.ACC_STATIC, "write", "(L" + BOSS + ";F)V",
				call(Opcodes.INVOKESTATIC, HEALTH, "isWithinHitInterval", ask),
				call(Opcodes.INVOKESTATIC, HEALTH, "restore", "(L" + BOSS + ";FFL" + HEALTH + "$Cause;)V"));
		return mod;
	}

	private static void iris() {
		check(iris(true, SKY, irisMod()) == 2 && iris(true, COMPOSITE, irisMod()) == 1, "A complete Iris must take every mixin");
		check(iris(false, SKY, irisMod()) == 0 && iris(false, COMPOSITE, irisMod()) == 0, "Without Iris no mixin may be applied");
		check(iris(true, SKY, irisMod().withoutCall("getTimeOfDay")) == 0
				&& iris(true, COMPOSITE, irisMod().withoutCall("getTimeOfDay")) == 1, "The sky and the composite are guarded apart");
		check(iris(true, SKY, irisMod().withoutCall("renderAll")) == 2
				&& iris(true, COMPOSITE, irisMod().withoutCall("renderAll")) == 0, "The composite mixin was applied without its call");
		check(iris(true, SKY, irisMod().without("getWorldDayTime")) == 0, "A sky mixin was applied without the day time");
	}

	private static long iris(boolean present, List<String> mixins, Classes classes) {
		var guard = new IrisRenderMixinGuard(() -> present, classes::read);
		return mixins.stream().filter(guard::shouldApply).count();
	}

	private static Classes irisMod() {
		var mod = new Classes();
		for (String owner : List.of("uniforms/CelestialUniforms", "shadows/ShadowRenderer")) {
			mod.add(IRIS + owner, Opcodes.ACC_STATIC, "getSkyAngle", "()F", call(Opcodes.INVOKEVIRTUAL, LEVEL, "getTimeOfDay", "(F)F"));
		}
		mod.add(IRIS + "uniforms/WorldTimeUniforms", Opcodes.ACC_STATIC, "getWorldDayTime", "()I", new InsnNode(Opcodes.IRETURN));
		mod.add(IRIS + "pipeline/IrisRenderingPipeline", 0, "finalizeLevelRendering", "()V",
				call(Opcodes.INVOKEVIRTUAL, RENDERER, "renderAll", "()V"));
		return mod;
	}

	private static MethodInsnNode call(int opcode, String owner, String name, String desc) {
		return new MethodInsnNode(opcode, owner, name, desc, false);
	}

	private static final class Classes {
		final Map<String, ClassNode> nodes = new HashMap<>();

		ClassNode read(String name) throws ClassNotFoundException {
			ClassNode node = nodes.get(name.replace('.', '/'));
			if (node == null) throw new ClassNotFoundException(name);
			return node;
		}

		void add(String owner, int access, String name, String desc, AbstractInsnNode... code) {
			var method = new MethodNode(access, name, desc, null, null);
			for (AbstractInsnNode insn : code) method.instructions.add(insn);
			method.instructions.add(new InsnNode(Opcodes.NOP));
			var node = nodes.computeIfAbsent(owner, key -> new ClassNode());
			node.name = owner;
			node.methods.add(method);
		}

		Classes without(String name) {
			nodes.values().forEach(node -> node.methods.removeIf(method -> method.name.equals(name)));
			return this;
		}

		Classes withoutCall(String name) {
			for (ClassNode node : nodes.values()) {
				for (MethodNode method : node.methods) {
					for (AbstractInsnNode insn : method.instructions.toArray()) {
						if (insn instanceof MethodInsnNode call && call.name.equals(name)) method.instructions.remove(insn);
					}
				}
			}
			return this;
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}
}
