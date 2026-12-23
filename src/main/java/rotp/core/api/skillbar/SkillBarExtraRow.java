package rotp.core.api.skillbar;

import java.util.List;
import java.util.Objects;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One row the skill bar shows under the player's own: a title and one or two slots. The bar selects and uses it the way it
 * does its own rows (the ability bar's keys, no key of its own), see {@link SkillBarExtraRows}. Only the classic look draws
 * the title.
 */
public record SkillBarExtraRow(Component title, List<Slot> slots) {
	public static final int MAX_SLOTS = 2;

	public SkillBarExtraRow {
		Objects.requireNonNull(title, "title");
		Objects.requireNonNull(slots, "slots");
		if (slots.isEmpty() || slots.size() > MAX_SLOTS) {
			throw new IllegalArgumentException("A skill bar row has 1 to " + MAX_SLOTS + " slots, not " + slots.size());
		}
		slots = List.copyOf(slots);
	}

	public static SkillBarExtraRow of(Component title, Slot... slots) {
		return new SkillBarExtraRow(title, List.of(slots));
	}

	/**
	 * @param icon     a 16 x 16 texture, drawn whole (for example {@code minecraft:textures/item/fire_charge.png})
	 * @param cooldown the share of the cooldown still to run, 0 for none and 1 for all of it; the classic look fills
	 *                 the slot from below with it, the R775 one draws that share of the icon's rows grey, from the top
	 * @param usable   false draws the slot dim and a press does nothing; while a cooldown runs the R775 look shows that alone
	 * @param onPress  run on the client when the player uses the slot and it is usable; the add-on sends its own packet,
	 *                 and its server checks the use again
	 */
	public record Slot(ResourceLocation icon, Component name, float cooldown, boolean usable, Runnable onPress) {
		public Slot {
			Objects.requireNonNull(icon, "icon");
			Objects.requireNonNull(name, "name");
			Objects.requireNonNull(onPress, "onPress");
			cooldown = cooldown > 0 ? Math.min(cooldown, 1.0F) : 0.0F;
		}
	}
}
