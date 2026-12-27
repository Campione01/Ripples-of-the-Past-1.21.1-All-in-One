package rotp.core.api.skillbar;

import java.util.List;
import java.util.Objects;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One row the skill bar shows under the player's own: a title and one to four slots. The bar selects and uses it the way it
 * does its own rows (the ability bar's keys, no key of its own), see {@link SkillBarExtraRows}. Only the classic look draws
 * the title.
 *
 * @param joined whether its slots stand in the Stand's bar as that bar's next ones, in the selection wheel's own ring too, with
 *               no title. Where no bar of a Stand is on the ability bar's keys it is a row of its own all the same
 */
public record SkillBarExtraRow(Component title, List<Slot> slots, boolean joined) {
	public static final int MAX_SLOTS = 4;

	public SkillBarExtraRow {
		Objects.requireNonNull(title, "title");
		Objects.requireNonNull(slots, "slots");
		if (slots.isEmpty() || slots.size() > MAX_SLOTS) {
			throw new IllegalArgumentException("A skill bar row has 1 to " + MAX_SLOTS + " slots, not " + slots.size());
		}
		slots = List.copyOf(slots);
	}

	/** A row of its own, beside a Stand's bar too. */
	public SkillBarExtraRow(Component title, List<Slot> slots) {
		this(title, slots, false);
	}

	public static SkillBarExtraRow of(Component title, Slot... slots) {
		return new SkillBarExtraRow(title, List.of(slots));
	}

	/**
	 * @param icon     a 16 x 16 texture, drawn whole (for example {@code minecraft:textures/item/fire_charge.png})
	 * @param name     what the slot is called; the selection stays on this name when the row's slots change
	 * @param cooldown the share of the cooldown still to run, 0 for none and 1 for all of it; the classic look fills
	 *                 the slot from below with it, the R775 one draws that share of the icon's rows grey, from the top
	 * @param usable   false draws the slot dim and a press does nothing; while a cooldown runs the R775 look shows that alone
	 * @param onPress  run on the client when the player uses the slot and it is usable; the add-on sends its own packet,
	 *                 and its server checks the use again
	 * @param timeLeft the share of its time still to run while what the slot does goes on, 1 for all of it; 0 while it does
	 *                 not. A slot that goes on is lit and never dim, usable or not
	 */
	public record Slot(ResourceLocation icon, Component name, float cooldown, boolean usable, Runnable onPress, float timeLeft) {
		public Slot {
			Objects.requireNonNull(icon, "icon");
			Objects.requireNonNull(name, "name");
			Objects.requireNonNull(onPress, "onPress");
			cooldown = share(cooldown);
			timeLeft = share(timeLeft);
		}

		/** A slot that does nothing that goes on. */
		public Slot(ResourceLocation icon, Component name, float cooldown, boolean usable, Runnable onPress) {
			this(icon, name, cooldown, usable, onPress, 0.0F);
		}

		private static float share(float share) {
			return share > 0 ? Math.min(share, 1.0F) : 0.0F;
		}
	}
}
