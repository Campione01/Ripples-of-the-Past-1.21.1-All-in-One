package rotp.core.client.ui.hud_power;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_power.PowerHudControlsElement.AbilityBindUI;
import rotp.core.client.ui.hud_power.PowerHudControlsElement.BindUI;
import rotp.core.client.ui.hud_power.PowerHudControlsElement.HotbarSlotUI;
import rotp.core.client.ui.hud_power.PowerHudControlsElement.HotbarUILine;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FastColor.ARGB32;

/** Draws the {@link RunningRim} of every slot of the skill bar whose skill has a time that runs (Ability#cl_timeLeftShare). */
final class RunningRims {
	private RunningRims() {}

	/** Asks the abilities, once a frame, before anything of the bar is drawn. */
	static void prepare(List<BindUI> binds, List<HotbarUILine> hotbars, Minecraft mc, float partialTick) {
		for (BindUI bind : binds) {
			for (AbilityBindUI ability : bind.abilities.values()) {
				prepare(ability, mc, partialTick);
			}
		}
		for (HotbarUILine hotbar : hotbars) {
			for (HotbarSlotUI slot : hotbar.slots) {
				if (slot.sprite != null) {
					prepare(slot.sprite, mc, partialTick);
				}
			}
		}
	}

	private static void prepare(AbilityBindUI ability, Minecraft mc, float partialTick) {
		ability.timeLeft = mc.player != null ? ability.ability.ability.cl_timeLeftShare(mc.player, partialTick) : 0;
	}

	/** Over all the keys' rows: they stand edge to edge, and each covers the lowest line of the one above it. */
	static void drawOnKeys(GuiGraphics guiGraphics, List<BindUI> binds, int x, int y, int alpha) {
		for (BindUI bind : binds) {
			int slotX = x + bind.keybindWidth;
			for (AbilityBindUI ability : bind.abilities.values()) {
				draw(guiGraphics, slotX, y + bind.y, ability, UiLook.classic() && ability.framed, alpha);
				slotX += PowerHudControlsElement.SLOT_WIDTH;
			}
		}
	}

	/** Under the frame of the chosen slot, which may be the neighbour's. */
	static void drawOnOthers(GuiGraphics guiGraphics, HotbarUILine hotbar, int x, int y, int alpha) {
		int chosen = hotbar.selected != null ? hotbar.slots.indexOf(hotbar.selected) : -1;
		for (int i = 0; i < hotbar.slots.size(); i++) {
			AbilityBindUI ability = hotbar.slots.get(i).sprite;
			SkillBarExtraRow.Slot extra = hotbar.slots.get(i).extra;
			if (i != chosen && extra != null && UiLook.classic()) {
				drawClassic(guiGraphics, x, y, extra, false, alpha);
			}
			if (i != chosen && ability != null) {
				boolean besideChosen = chosen >= 0 && Math.abs(chosen - i) == 1;
				if (besideChosen && !UiLook.classic()) {
					draw(guiGraphics, x, y, RunningRim.steelBesideChosen(ability.timeLeft, chosen > i), alpha);
				}
				else {
					draw(guiGraphics, x, y, ability, false, alpha);
				}
			}
			x += PowerHudControlsElement.SLOT_WIDTH;
		}
	}

	/** Whether it takes the place of the chosen frame on this slot of the R775 look. */
	static boolean replacesChosen(@Nullable AbilityBindUI chosen) {
		return chosen != null && chosen.timeLeft > 0;
	}

	static void draw(GuiGraphics guiGraphics, int x, int y, AbilityBindUI ability, boolean chosen, int alpha) {
		draw(guiGraphics, x, y, UiLook.classic() ? RunningRim.classic(ability.timeLeft, chosen)
				: RunningRim.steel(ability.timeLeft, chosen, ability.rim == SkillSprite.PRESSED), alpha);
	}

	/** The classic look's of an add-on's slot; the R775 look has the slot's active rim and a line for the time instead. */
	static void drawClassic(GuiGraphics guiGraphics, int x, int y, SkillBarExtraRow.Slot slot, boolean chosen, int alpha) {
		draw(guiGraphics, x, y, RunningRim.classic(slot.timeLeft(), chosen), alpha);
	}

	private static void draw(GuiGraphics guiGraphics, int x, int y, List<RunningRim.Fill> fills, int alpha) {
		if (fills.isEmpty()) {
			return;
		}
		for (RunningRim.Fill fill : fills) {
			guiGraphics.fill(x + fill.x0(), y + fill.y0(), x + fill.x1(), y + fill.y1(), ARGB32.multiply(fill.color(), alpha));
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}
}
