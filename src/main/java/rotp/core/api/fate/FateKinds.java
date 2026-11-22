package rotp.core.api.fate;

import net.minecraft.resources.ResourceLocation;

/**
 * The node kinds the core records and brings about by itself. Qualitative kinds force their result; quantitative
 * kinds move an amount toward the recorded one, in the recorded direction only.
 */
public final class FateKinds {
	private FateKinds() {}

	/** Qualitative. Payload: "Drops" (a creature's recorded stacks). The subject dies. */
	public static final ResourceLocation DEATH = kind("death");
	/**
	 * Quantitative, downwards. Payload: "HealthAfter", "MaxHealth", "AbsorptionAfter", "Lost". Health and absorption
	 * are lowered to the recorded values, never raised and never below one health.
	 */
	public static final ResourceLocation INJURY = kind("injury");
	/** Quantitative, upwards. Payload: "HealthAfter", "MaxHealth". Health is raised to the recorded value. */
	public static final ResourceLocation HELP = kind("help");
	/** Qualitative. Payload: "Effect", "Amplifier", "Duration", "Ambient", "Visible", "ShowIcon". */
	public static final ResourceLocation EFFECT_GAINED = kind("effect_gained");
	/** Qualitative: an effect lost before it ran out. Payload: "Effect". */
	public static final ResourceLocation EFFECT_LOST = kind("effect_lost");
	/** Qualitative. Payload: "Stand" (the Stand instance), absent when the Stand was lost. */
	public static final ResourceLocation STAND_CHANGE = kind("stand_change");
	/** Qualitative. Payload: "Stage". */
	public static final ResourceLocation STAND_AWAKENING = kind("stand_awakening");
	/** Qualitative, players. Payload: "Slot", "Item" (a stack), "Change" (put_on, taken_off, broken). */
	public static final ResourceLocation EQUIPMENT = kind("equipment");
	/** Qualitative, creatures. Payload: "From", "To" (entity types). */
	public static final ResourceLocation CONVERSION = kind("conversion");
	/**
	 * Quantitative, players. Payload: "Item" (a stack of one), "Count", "How": consumed (eaten or drunk: its food comes
	 * with it), used (placed, thrown, given, fired), dropped.
	 */
	public static final ResourceLocation ITEMS_USED = kind("items_used");
	/** Quantitative, players. Payload: "Role" (an equipment slot), "Item" (its id), "Damage". */
	public static final ResourceLocation DURABILITY = kind("durability");
	/** Quantitative, players. Payload: "Levels". */
	public static final ResourceLocation EXPERIENCE_SPENT = kind("experience_spent");
	/** Quantitative. Payload: "Attachment" (its id), "Set" (path to value), "Removed" (paths). */
	public static final ResourceLocation MOD_DATA = kind("mod_data");
	/**
	 * Quantitative, players: his use of a block, with its result on the block. Payload: "Dimension", "X", "Y", "Z",
	 * "Block" (the block he used); "From" and "To" (block states) for an anvil's wear or a cake's, a composter's or a
	 * respawn anchor's state; "Moves" ("Slot", "Item" (a stack of one), "Count": positive into the block's container from
	 * him, negative out of it to him); "Took" ("Item", "Count": what the use took from his hand); "Crafts" (an anvil's or
	 * an enchanting table's uses: "Input", "Material", "MaterialCount", "Result", "Levels"). The place must hold the
	 * same kind of block; a state only moves forward, and items are moved, never made. The one exception is a craft:
	 * the item he put in becomes its result again, and only while he still has that item; without it the whole use,
	 * the anvil's wear included, does not come.
	 */
	public static final ResourceLocation BLOCK_USE = kind("block_use");
	/**
	 * Qualitative, lasting. Payload: "Attacker" (UUID), "Window" (ticks an attack is awaited from the node's tick),
	 * "Flight" (optional: ticks a matched shot stays harmless to the subject). The first attack on the subject from the
	 * attacker, its Stand or anything it owns, made in the window, of any form, does nothing to him once: a shot passes
	 * through him, a blow lands on nothing, a blast does not touch him. Void when no attack is made in the window.
	 */
	public static final ResourceLocation ATTACK_EVADED = kind("attack_evaded");

	/**
	 * Payload key that makes a {@link #DEATH}, {@link #INJURY} or {@link #EFFECT_GAINED} node carried by its attacker
	 * (UUID). Such a node is armed at its tick and waits {@link #WINDOW} ticks: the first real damage on the subject from
	 * the attacker, its Stand or anything it owns deals the recorded result (an injury's blow is set to leave him at the
	 * recorded health; a death or an effect follows the blow in the same tick). If none lands, the result is dealt at the
	 * window's end while the attacker is alive, in the subject's level and within its follow range of him (64 blocks for
	 * one without one); otherwise the node is void.
	 */
	public static final String CARRIED_BY = "CarriedBy";
	/** Payload key: the ticks a lasting or carried node waits for its attack, from its tick. */
	public static final String WINDOW = "Window";

	private static ResourceLocation kind(String path) {
		return ResourceLocation.fromNamespaceAndPath("jojo_ripples", "fate/" + path);
	}
}
