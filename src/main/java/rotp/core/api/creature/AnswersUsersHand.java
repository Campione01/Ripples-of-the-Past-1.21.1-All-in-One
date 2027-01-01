package rotp.core.api.creature;

import net.minecraft.world.entity.LivingEntity;

/**
 * For an entity class: a creature that does something for a Stand user's hand though it is none of those the core knows
 * such an answer of by itself (a tamed pet, a trader, a saddled mount, one that opens an inventory). In the arms' mode a
 * right click the creature answers stays its user's, and is a blow of the Stand's arms otherwise. It gives the creature no
 * owner and no friend.
 */
public interface AnswersUsersHand {
	/**
	 * Whether a right click of this user would do something here as they stand now: sneaking or not, with what is in their
	 * hands. The user's own client asks before it sends the click, and a server may ask as well, so it has to follow from what
	 * both are told of the creature. Asked often; it changes nothing. A creature that is after the user says no.
	 *
	 * @param user never null
	 */
	boolean answersHandOf(LivingEntity user);
}
