package rotp.core.core;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public class RipplesMixinConfigPlugin implements IMixinConfigPlugin {
	public static final boolean ENABLE_DEBUG_MIXINS = true;

	private static final int PACKAGE_NAME_LENGTH = "rotp.core.mixin.".length();
	private final IrisRenderMixinGuard irisRender;
	private final BossMixinGuard bosses;
	private final LithiumHopperGuard hoppers;
	private final SodiumVertexWriterGuard sodiumWriter = new SodiumVertexWriterGuard();

	public RipplesMixinConfigPlugin() {
		this(HookTarget::installed, HookTarget.GAME);
	}

	RipplesMixinConfigPlugin(Predicate<String> installed, HookTarget.ClassBytes classes) {
		irisRender = new IrisRenderMixinGuard(() -> installed.test("iris"), classes);
		bosses = new BossMixinGuard(installed, classes);
		hoppers = new LithiumHopperGuard(installed, classes);
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		String mixinName = mixinClassName.substring(PACKAGE_NAME_LENGTH);
		if (mixinName.equals("history.LithiumHopperHelperMixin")) return hoppers.available();
		if (!ENABLE_DEBUG_MIXINS && mixinName.startsWith("debughelper.")) {
			return false;
		}
		if (mixinName.startsWith("client.gui.Config") && (mixinName.endsWith("ResetConfirmMixin") || mixinName.equals("client.gui.ConfigSectionScreenAccessor")
				|| mixinName.equals("client.gui.ConfigSectionCommentMixin"))) {
			return ConfigResetHooks.present();
		}
		return irisRender.shouldApply(mixinName) && bosses.shouldApply(targetClassName, mixinName);
	}


	@Override
	public void onLoad(String mixinPackage) {}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
		if (mixinClassName.equals("rotp.core.mixin.history.HopperHistoryMixin")) {
			hoppers.postApply(targetClass);
		}
		if (mixinClassName.equals("rotp.core.mixin.client.render.SodiumVertexWriterMixin")) {
			sodiumWriter.postApply(targetClass);
		}
	}

}
