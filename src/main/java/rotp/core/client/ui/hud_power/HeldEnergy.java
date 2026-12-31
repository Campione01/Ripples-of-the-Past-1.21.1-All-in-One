package rotp.core.client.ui.hud_power;

import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

import javax.annotation.Nullable;

import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.powersystem.playerpower.PlayerPowerType;

import net.minecraft.world.entity.player.Player;

/**
 * What the small bar of a power shows while the player holds it beside the chosen one, for
 * {@link PowerHud.AbilityHud#addHeldEnergy}. The power's own big bar shows only while it is the chosen one
 * ({@code PlayerPower.getPowerType()}). Client only; the functions are asked on the render thread and on the client tick,
 * of the local player, and only while the player holds the type.
 *
 * @param type         the power, whose small bar this is
 * @param kind         whose fill it has; not the stamina bar's
 * @param emblem       the 11 x 11 round emblem at its left end, such as {@link BarSprites#ROUND_SPIN}
 * @param classicIcon  the icon over the official mini bar of the classic look, at half its size; null for none
 * @param classicInk   where that icon has ink (minX, minY, maxX, maxY, as {@code CoreHudLayout.INK_HAMON}); null without an icon
 * @param classicColor the fill of the classic look, RGB
 * @param energy       how much there is
 * @param maxEnergy    the most there can be, in the same unit; 0 while there is nothing to show
 * @param atRest       whether the power is where it stays when nobody uses it, for its small bar goes then; null: when full
 */
public record HeldEnergy(Supplier<? extends PlayerPowerType<?>> type, BarSprites.Kind kind, BarSprites.Sprite emblem,
		@Nullable GuiIcon classicIcon, @Nullable int[] classicInk, int classicColor,
		ToDoubleFunction<Player> energy, ToDoubleFunction<Player> maxEnergy, @Nullable Predicate<Player> atRest) {
	/** One that is at rest when it is full. */
	public HeldEnergy(Supplier<? extends PlayerPowerType<?>> type, BarSprites.Kind kind, BarSprites.Sprite emblem,
			@Nullable GuiIcon classicIcon, @Nullable int[] classicInk, int classicColor,
			ToDoubleFunction<Player> energy, ToDoubleFunction<Player> maxEnergy) {
		this(type, kind, emblem, classicIcon, classicInk, classicColor, energy, maxEnergy, null);
	}

	public HeldEnergy {
		if (kind == BarSprites.Kind.STAMINA) {
			throw new IllegalArgumentException("The stamina bar's inside is painted: it has no small bar");
		}
		if ((classicIcon == null) != (classicInk == null)) {
			throw new IllegalArgumentException("An icon and where it has ink go together");
		}
	}
}
