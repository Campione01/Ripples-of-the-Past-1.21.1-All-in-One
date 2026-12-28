package rotp.core.api.client;

import javax.annotation.Nullable;

import rotp.core.api.power.AbilityIconCanvas;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.GuiItemIcon;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** The canvas every ability icon is drawn on, for a client class that draws one with more than {@link AbilityIconCanvas} has. */
@OnlyIn(Dist.CLIENT)
public record ClientAbilityIconCanvas(GuiGraphics graphics, TextureAtlasSprite sprite, float x, float y, int color)
		implements AbilityIconCanvas {
	public static final int SIZE = 16;

	@Override
	public void icon(int color) {
		BlitFloat.blit(graphics.pose(), Minecraft.getInstance(), sprite, x, y, SIZE, SIZE, 0, color);
	}

	@Override
	public void item(ItemStack stack, @Nullable LivingEntity holder) {
		GuiItemIcon.render(graphics, holder, stack, (int) x, (int) y, color);
	}

	@Override
	public boolean stand(StandInstance stand) {
		StandSkinsLoader skins = StandSkinsLoader.getInstance();
		StandSkin skin = skins != null ? skins.getSkin(stand) : null;
		GuiIcon icon = skin != null ? skin.getStandIcon() : null;
		if (icon == null) {
			return false;
		}
		icon.render(graphics.pose(), x, y, SIZE, SIZE, color);
		return true;
	}

	@Override
	public void cooldown(float ratio) {
		PowerHudControlsElement.renderCooldownFill(graphics, x - 3, y - 3, ratio);
	}

	@Override
	public void cooling(float ratio, Runnable icon) {
		PowerHudControlsElement.renderCoolingIcon(graphics, x, y, ratio, icon);
	}
}
