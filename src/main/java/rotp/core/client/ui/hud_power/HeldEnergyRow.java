package rotp.core.client.ui.hud_power;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * The small bars under the energy bar: one for each power held beside the chosen one, in the order the player got them,
 * while it is not at rest or has just changed. They and the energy bar are one element of the layout, so both are placed by
 * the box of the two together ({@link PowerHud.AbilityHud#energyBox}).
 */
final class HeldEnergyRow extends HudElement {
	private final List<Entry> entries = new ArrayList<>();

	private record Entry(HeldEnergy energy, BarMotion motion) {
		float max(Player player) {
			return (float) energy.maxEnergy().applyAsDouble(player);
		}

		float share(Player player) {
			float max = max(player);
			return max > 0 ? Mth.clamp((float) energy.energy().applyAsDouble(player) / max, 0.0F, 1.0F) : 0;
		}

		boolean atRest(Player player) {
			return energy.atRest() != null ? energy.atRest().test(player) : share(player) >= 1;
		}
	}

	HeldEnergyRow(String name, int x0, int y0) {
		super(name, x0, y0, BarSprites.Shaft.SMALL.length, BarSprites.Shaft.SMALL.height());
	}

	void add(HeldEnergy energy) {
		entries.add(new Entry(energy, new BarMotion()));
	}

	/** Whether a power that is not the chosen one has its small bar now. */
	static boolean shows(boolean atRest, int stillTicks) {
		return !atRest || stillTicks < BarReadout.HOLD_TICKS;
	}

	/** Of every held power, the chosen one too: when another is chosen, its bar knows how long it has been still. */
	void tickMotion() {
		Player player = Minecraft.getInstance().player;
		PlayerPower power = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
		for (Entry entry : entries) {
			float max = player != null && power != null && power.holds(entry.energy.type()) ? entry.max(player) : 0;
			if (max <= 0) {
				entry.motion.reset();
			}
			else {
				// by whole units, as the big bars' numbers: blood drains by less than one in a tick
				entry.motion.tick((int) entry.energy.energy().applyAsDouble(player) / max, false);
			}
		}
	}

	/** The held powers besides the chosen one that have an energy, in the order they were got. */
	private List<Entry> beside() {
		Player player = Minecraft.getInstance().player;
		PlayerPower power = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
		if (player == null || power == null || power.heldTypes().size() < 2) {
			return List.of();
		}
		List<Entry> beside = new ArrayList<>();
		for (PlayerPowerType<?> type : power.heldTypes()) {
			Entry entry = type != power.getPowerType() ? entry(type) : null;
			if (entry != null && entry.max(player) > 0) {
				beside.add(entry);
			}
		}
		return beside;
	}

	@Nullable
	private Entry entry(PlayerPowerType<?> type) {
		for (Entry entry : entries) {
			if (entry.energy.type().get() == type) {
				return entry;
			}
		}
		return null;
	}

	private List<Entry> shown() {
		Player player = Minecraft.getInstance().player;
		return beside().stream().filter(entry -> shows(entry.atRest(player), entry.motion.stillTicks())).toList();
	}

	/** Whether the player has such a bar at all, shown now or not. */
	boolean isRelevant() {
		return !beside().isEmpty();
	}

	/** What the bars cover under an energy bar at {@code energyY}; {@code numberUnder}: with its number under it. */
	HudBox box(int energyY, boolean numberUnder) {
		boolean classic = UiLook.classic();
		HudBox box = HudBox.EMPTY;
		List<Entry> shown = shown();
		for (int i = 0; i < shown.size(); i++) {
			box = box.union(CoreHudLayout.heldEnergy(CoreHudLayout.heldEnergyAt(i, energyY, numberUnder, classic), classic,
					shown.get(i).energy.classicInk()));
		}
		return box;
	}

	@Override
	protected void initText() {}

	@Override
	public boolean shouldRender() {
		return !hud.forContainerMenu.isTrue() && !shown().isEmpty();
	}

	@Override
	public HudBox occupiedBox() {
		return hud.energyBox(false);
	}

	@Override
	public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
		Player player = Minecraft.getInstance().player;
		boolean classic = UiLook.classic();
		List<Entry> shown = shown();
		for (int i = 0; i < shown.size(); i++) {
			HeldEnergy energy = shown.get(i).energy;
			float share = shown.get(i).share(player);
			int[] at = CoreHudLayout.heldEnergyAt(i, hud.energyBarY(), hud.energyNumberUnder(), classic);
			if (classic) {
				renderClassic(guiGraphics.pose(), at[0], at[1], energy, share);
			}
			else {
				AbilityBars.renderSmall(guiGraphics.pose(), at[0], at[1], energy.kind(), energy.emblem(), share);
			}
		}
	}

	// as the stamina's mini bar: the official one, its icon at half size
	private static void renderClassic(PoseStack pose, int x, int y, HeldEnergy energy, float share) {
		Bars.renderHorizontalBarMini(pose, x, y, share, energy.classicColor(), 1.0F);
		if (energy.classicIcon() != null) {
			pose.pushPose();
			pose.translate(x - 6, y - 3, 0);
			pose.scale(0.5F, 0.5F, 1);
			energy.classicIcon().render(pose, 0, 0, BlitFloat.NO_TINT);
			pose.popPose();
		}
	}

	@Override
	protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {}
}
