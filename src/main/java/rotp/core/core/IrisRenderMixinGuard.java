package rotp.core.core;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.service.MixinService;

import net.neoforged.fml.loading.LoadingModList;
import rotp.core.modcompat.RenderHook;

final class IrisRenderMixinGuard {
	private static final String IRIS = "net/irisshaders/iris/";
	private static final String CLIENT_LEVEL = "net/minecraft/client/multiplayer/ClientLevel";
	private static final String COMPOSITE_RENDERER = IRIS + "pipeline/CompositeRenderer";

	private static final List<Target> SKY = List.of(
			new Target(IRIS + "uniforms/CelestialUniforms", "getSkyAngle", "()F", true,
					invoke(CLIENT_LEVEL, "getTimeOfDay", "(F)F"), "INVOKE " + CLIENT_LEVEL + "#getTimeOfDay(F)F"),
			new Target(IRIS + "shadows/ShadowRenderer", "getSkyAngle", "()F", true,
					invoke(CLIENT_LEVEL, "getTimeOfDay", "(F)F"), "INVOKE " + CLIENT_LEVEL + "#getTimeOfDay(F)F"),
			new Target(IRIS + "uniforms/WorldTimeUniforms", "getWorldDayTime", "()I", true,
					insn -> insn.getOpcode() == Opcodes.IRETURN, "IRETURN"));
	private static final List<Target> COMPOSITE = List.of(
			new Target(IRIS + "pipeline/IrisRenderingPipeline", "finalizeLevelRendering", "()V", false,
					invoke(COMPOSITE_RENDERER, "renderAll", "()V"), "INVOKE " + COMPOSITE_RENDERER + "#renderAll()V"));

	private final BooleanSupplier irisPresent;
	private final ClassBytes classes;
	private Boolean skyAvailable;
	private Boolean compositeAvailable;

	IrisRenderMixinGuard() {
		this(IrisRenderMixinGuard::hasIris, name ->
				// ModLauncher exposes these bytes with transformers enabled, without defining the target class.
				MixinService.getService().getBytecodeProvider().getClassNode(name, true));
	}

	IrisRenderMixinGuard(BooleanSupplier irisPresent, ClassBytes classes) {
		this.irisPresent = irisPresent;
		this.classes = classes;
	}

	boolean shouldApply(String mixinName) {
		return switch (mixinName) {
			case "client.render.IrisCelestialSkyPresentationMixin", "client.render.IrisWorldTimeSkyPresentationMixin" -> checkSky();
			case "client.render.CosmosIrisCompositeMixin" -> checkComposite();
			default -> true;
		};
	}

	private synchronized boolean checkSky() {
		if (!irisPresent.getAsBoolean()) return false;
		if (skyAvailable == null) skyAvailable = check("iris-sky-presentation", SKY);
		return skyAvailable;
	}

	private synchronized boolean checkComposite() {
		if (!irisPresent.getAsBoolean()) return false;
		if (compositeAvailable == null) compositeAvailable = check("cosmos-iris-composite", COMPOSITE);
		return compositeAvailable;
	}

	private boolean check(String branch, List<Target> targets) {
		for (Target target : targets) {
			String problem = target.problem(classes);
			if (problem != null) {
				RenderHook.warnUnavailable(branch, target.owner(), target.name(), target.desc(), problem);
				return false;
			}
		}
		return true;
	}

	private static boolean hasIris() {
		LoadingModList mods = LoadingModList.get();
		return mods != null && mods.getModFileById("iris") != null;
	}

	private static Predicate<AbstractInsnNode> invoke(String owner, String name, String desc) {
		return insn -> insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
				&& owner.equals(call.owner) && name.equals(call.name) && desc.equals(call.desc);
	}

	@FunctionalInterface
	interface ClassBytes {
		ClassNode read(String binaryName) throws ClassNotFoundException, IOException;
	}

	private record Target(String owner, String name, String desc, boolean isStatic,
			Predicate<AbstractInsnNode> anchor, String anchorLabel) {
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
}
