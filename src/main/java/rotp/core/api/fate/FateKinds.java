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
	/**
	 * Qualitative. Payload: "Stand" (the Stand instance), absent when the Stand was lost. Void where somebody else has the Stand
	 * by now (StandUniquenessApi).
	 */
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
	 * Payload key that makes a {@link #DEATH} or a capped {@link #INJURY} node carried by its attacker (UUID). Such a node
	 * is armed at its tick and waits {@link #WINDOW} ticks for the attacker's attack on the subject (himself, his Stand,
	 * anything he owns). A capped injury ({@link #CARRIED_DAMAGE}) makes that one attack deal at most the recorded damage,
	 * never more than it would deal by itself; a death makes the attacker's blow lethal. If no attack comes, nothing
	 * happens. A node of any other kind marked carried changes nothing and is void.
	 */
	public static final String CARRIED_BY = "CarriedBy";
	/**
	 * Payload key of a carried injury: the damage its attack dealt in the vision, its cap (the owner's rule, 2026-11-22:
	 * King Crimson's Epitaph never leaves its caster worse off than he would be without it).
	 */
	public static final String CARRIED_DAMAGE = "CarriedDamage";
	/** Payload key: the ticks a lasting or carried node waits for its attack, from its tick. */
	public static final String WINDOW = "Window";
	/**
	 * Payload key (a long) of a {@link #DEATH}, {@link #INJURY}, {@link #EFFECT_GAINED} or {@link #EFFECT_LOST} node recorded
	 * while an attack declared with {@link FateLedger#attackInstance()} was open: it names that attack. The nodes of one subject
	 * at one offset with the same value are the parts of one hit (Bites the Dust's explosion, which injures, its killing part,
	 * and the effects it puts on him or takes from him). When the hit's death comes due and an answer avoids it
	 * ({@link rotp.core.subsystems.fate.FateDamageSource#avoid()}), the hit did not land: the injuries and effects of it are void
	 * with the death, not brought about, shown or recorded again. A death that stands brings them about after it, in the order
	 * they were recorded. The first death of a hit is its verdict; a second death with the key is a part of the hit. A node with
	 * no such key is a hit of its own; an injury or an effect that comes alone is never avoided with a death. The whole hit is
	 * void, its effects with its injuries and death, also when its subject is out of the fate, is dying already or is a player who
	 * has stepped out of the game (creative or spectator mode). The attack scope gives the number to the nodes recorded while it is
	 * open, those an add-on writes with {@link FateLedger#node} too: do not fill it by hand.
	 */
	public static final String HIT = "Hit";
	/**
	 * Payload key (a boolean) of a {@link #DEATH} that was settled and never dealt. {@link FateLedger#settled} sets it: do not
	 * fill it by hand. A recorded death has happened and is forced on its subject. A settled one comes to a creature as the
	 * blow of its cause would: a boss between two forms, which only a fate's damage gets past, keeps one health, and one with
	 * a form still to come begins it. Players and all other creatures die of it. The node counts as brought about either way
	 * and is recorded again as a settled death, so in the next loop the creature answers it anew.
	 */
	public static final String SETTLED = "Settled";

	private static ResourceLocation kind(String path) {
		return ResourceLocation.fromNamespaceAndPath("jojo_ripples", "fate/" + path);
	}
}
