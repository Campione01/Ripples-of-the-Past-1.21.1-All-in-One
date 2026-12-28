package rotp.core.api.power;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The 16 x 16 pixels an ability's icon is drawn in: a slot of the HUD, of the wheel or of a screen. An ability draws on it in
 * {@code Ability#drawAbilityIcon}. It names no client type, so the ability stays a class a dedicated server can reflect on.
 * What it cannot draw is drawn by a client class of the add-on, which finds the graphics and the place in
 * {@code rotp.core.api.client.ClientAbilityIconCanvas}.
 */
public interface AbilityIconCanvas {
	/** The slot's ARGB colour: white for a usable ability, darker for another, and faded with the HUD. */
	int color();

	/** The ability's own picture, as the Stand's skin has it. */
	default void icon() {
		icon(color());
	}

	/** The ability's own picture in another colour, made from {@link #color} so that it still fades with the HUD. */
	void icon(int color);

	/** @param holder who holds the item, for a model that depends on it */
	void item(ItemStack stack, @Nullable LivingEntity holder);

	/** @return false, with nothing drawn, when the Stand has no icon */
	boolean stand(StandInstance stand);

	/**
	 * A cooldown over what is drawn, for one that is not the ability's own (the HUD draws that): the share still to run. It
	 * covers what the icon stands on as well; {@link #cooling} looks like the ability's own cooldown.
	 */
	void cooldown(float ratio);

	/**
	 * An icon with a cooldown that is not the ability's own, as the skill bar shows one: the rows that still wait grey, what
	 * the icon stands on as it is; in the classic look the white fill over the icon.
	 *
	 * @param ratio the share of the cooldown still to run, 0 to 1; with 0 the icon is drawn as it is
	 * @param icon  draws the icon on this canvas, all of it: it may run twice, each time cut to a part of the rows
	 */
	void cooling(float ratio, Runnable icon);
}
