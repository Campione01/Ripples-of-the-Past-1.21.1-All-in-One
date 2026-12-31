package rotp.core.core;

import java.util.List;
import java.util.function.BooleanSupplier;

import org.objectweb.asm.Opcodes;

final class IrisRenderMixinGuard {
	private static final String IRIS = "net/irisshaders/iris/";
	private static final String CLIENT_LEVEL = "net/minecraft/client/multiplayer/ClientLevel";
	private static final String COMPOSITE_RENDERER = IRIS + "pipeline/CompositeRenderer";

	private static final List<HookTarget> SKY = List.of(
			HookTarget.call(IRIS + "uniforms/CelestialUniforms", "getSkyAngle", "()F", true,
					Opcodes.INVOKEVIRTUAL, CLIENT_LEVEL, "getTimeOfDay", "(F)F"),
			HookTarget.call(IRIS + "shadows/ShadowRenderer", "getSkyAngle", "()F", true,
					Opcodes.INVOKEVIRTUAL, CLIENT_LEVEL, "getTimeOfDay", "(F)F"),
			new HookTarget(IRIS + "uniforms/WorldTimeUniforms", "getWorldDayTime", "()I", true,
					insn -> insn.getOpcode() == Opcodes.IRETURN, "IRETURN"));
	private static final List<HookTarget> COMPOSITE = List.of(
			HookTarget.call(IRIS + "pipeline/IrisRenderingPipeline", "finalizeLevelRendering", "()V", false,
					Opcodes.INVOKEVIRTUAL, COMPOSITE_RENDERER, "renderAll", "()V"));
	private static final List<HookTarget> LIT_ORDER = List.of(
			HookTarget.method(IRIS + "pipeline/IrisRenderingPipeline", "beginLevelRendering", "()V", false),
			HookTarget.method(IRIS + "pipeline/IrisRenderingPipeline", "beginHand", "()V", false));
	private static final List<HookTarget> EYE = List.of(
			HookTarget.call(IRIS + "uniforms/IrisExclusiveUniforms", "getEyePosition", "()Lorg/joml/Vector3d;", true,
					Opcodes.INVOKEVIRTUAL, "net/minecraft/world/entity/Entity", "getEyePosition", "(F)Lnet/minecraft/world/phys/Vec3;"));

	private final BooleanSupplier irisPresent;
	private final HookTarget.ClassBytes classes;
	private Boolean skyAvailable;
	private Boolean compositeAvailable;
	private Boolean litOrderAvailable;
	private Boolean eyeAvailable;

	IrisRenderMixinGuard(BooleanSupplier irisPresent, HookTarget.ClassBytes classes) {
		this.irisPresent = irisPresent;
		this.classes = classes;
	}

	boolean shouldApply(String mixinName) {
		return switch (mixinName) {
			case "client.render.IrisCelestialSkyPresentationMixin", "client.render.IrisWorldTimeSkyPresentationMixin" -> checkSky();
			case "client.render.CosmosIrisCompositeMixin" -> checkComposite();
			case "client.render.IrisLitStandOrderMixin" -> checkLitOrder();
			case "client.render.IrisEyePositionMixin" -> checkEye();
			default -> true;
		};
	}

	private synchronized boolean checkSky() {
		if (!irisPresent.getAsBoolean()) return false;
		if (skyAvailable == null) skyAvailable = HookTarget.check("iris-sky-presentation", SKY, classes);
		return skyAvailable;
	}

	private synchronized boolean checkComposite() {
		if (!irisPresent.getAsBoolean()) return false;
		if (compositeAvailable == null) compositeAvailable = HookTarget.check("cosmos-iris-composite", COMPOSITE, classes);
		return compositeAvailable;
	}

	private synchronized boolean checkLitOrder() {
		if (!irisPresent.getAsBoolean()) return false;
		if (litOrderAvailable == null) litOrderAvailable = HookTarget.check("stand-shader-lit-order", LIT_ORDER, classes);
		return litOrderAvailable;
	}

	private synchronized boolean checkEye() {
		if (!irisPresent.getAsBoolean()) return false;
		if (eyeAvailable == null) eyeAvailable = HookTarget.check("iris-eye-position", EYE, classes);
		return eyeAvailable;
	}
}
