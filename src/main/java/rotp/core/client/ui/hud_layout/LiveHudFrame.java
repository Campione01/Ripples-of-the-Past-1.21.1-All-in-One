package rotp.core.client.ui.hud_layout;

import javax.annotation.Nullable;

import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;

/**
 * This frame's {@link HudFrameState} from the running client. Vanilla's column heights and the boss bars are final only
 * after the layers ran, so they are the last frame's ({@link HudLayoutClient} keeps them).
 */
public final class LiveHudFrame {
	static int leftHeight = HudRefs.STATUS_BASE + 10;
	static int rightHeight = HudRefs.STATUS_BASE + 10;
	@Nullable static HudBox bossBars;

	private LiveHudFrame() {}

	public static HudFrameState capture(Minecraft mc) {
		int width = mc.getWindow().getGuiScaledWidth();
		int height = mc.getWindow().getGuiScaledHeight();
		int guiScale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
		Player player = mc.cameraEntity instanceof Player camera ? camera : mc.player;
		boolean mainArmRight = player != null ? player.getMainArm() == HumanoidArm.RIGHT
				: mc.options.mainHand().get() == HumanoidArm.RIGHT;
		AttackIndicatorStatus indicator = mc.options.attackIndicator().get();
		boolean offhand = player != null && !player.getOffhandItem().isEmpty();
		boolean jumpable = mc.player != null && mc.player.jumpableVehicle() != null;
		int beneficial = 0;
		int harmful = 0;
		boolean effectsOnScreen = mc.screen instanceof EffectRenderingInventoryScreen<?> screen && screen.canSeeEffects();
		if (mc.player != null && !effectsOnScreen) {
			for (MobEffectInstance effect : mc.player.getActiveEffects()) {
				if (!effect.showIcon() || !IClientMobEffectExtensions.of(effect).isVisibleInGui(effect)) {
					continue;
				}
				if (effect.getEffect().value().isBeneficial()) {
					beneficial++;
				}
				else {
					harmful++;
				}
			}
		}
		return new HudFrameState(width, height, guiScale, mainArmRight, indicator, leftHeight, rightHeight, offhand, jumpable,
				beneficial, harmful, mc.isDemo(), bossBars, mc.font::width);
	}
}
