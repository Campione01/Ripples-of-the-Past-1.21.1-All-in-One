package rotp.core.core;

import java.util.List;
import java.util.function.BooleanSupplier;

import org.objectweb.asm.Opcodes;

import net.neoforged.fml.loading.LoadingModList;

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

	private final BooleanSupplier irisPresent;
	private final HookTarget.ClassBytes classes;
	private Boolean skyAvailable;
	private Boolean compositeAvailable;

	IrisRenderMixinGuard() {
		this(IrisRenderMixinGuard::hasIris, HookTarget.GAME);
	}

	IrisRenderMixinGuard(BooleanSupplier irisPresent, HookTarget.ClassBytes classes) {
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
		if (skyAvailable == null) skyAvailable = HookTarget.check("iris-sky-presentation", SKY, classes);
		return skyAvailable;
	}

	private synchronized boolean checkComposite() {
		if (!irisPresent.getAsBoolean()) return false;
		if (compositeAvailable == null) compositeAvailable = HookTarget.check("cosmos-iris-composite", COMPOSITE, classes);
		return compositeAvailable;
	}

	private static boolean hasIris() {
		LoadingModList mods = LoadingModList.get();
		return mods != null && mods.getModFileById("iris") != null;
	}
}
