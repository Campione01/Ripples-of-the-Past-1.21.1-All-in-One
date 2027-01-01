package rotp.core.api.creature;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * For an add-on whose own listener answers a player's right click at an entity of somebody else's class (a class of its own
 * implements {@link AnswersUsersHand}). In the arms' mode a click that is answered stays the player's, and is a blow of the
 * Stand's arms otherwise. At an enemy it is a blow all the same, but for a zombie of the player's own.
 */
public final class HandAnswers {
	private record Question(ResourceLocation id, BiPredicate<Player, Entity> answers) {}

	private static final List<Question> QUESTIONS = new CopyOnWriteArrayList<>();

	private HandAnswers() {}

	/**
	 * In the mod constructor, on both sides.
	 *
	 * @param answers whether a right click of this player at this entity does something as they stand now: sneaking or not, with
	 *        what is in their hands. The listener asks the same method, so that the two agree. The player's own client asks it
	 *        every frame, before it sends the click: it has to be cheap, to change nothing and to follow from what a client is
	 *        told; what only the server knows is a no there. Neither is ever null.
	 * @throws IllegalStateException if the id is taken
	 */
	public static synchronized void register(ResourceLocation id, BiPredicate<Player, Entity> answers) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(answers, "answers");
		for (Question question : QUESTIONS) {
			if (question.id().equals(id)) {
				throw new IllegalStateException("Duplicate answer to a hand: " + id);
			}
		}
		QUESTIONS.add(new Question(id, answers));
	}

	/** Whether any add-on's listener answers a right click of this player at this entity. On either side. */
	public static boolean answers(Player player, Entity target) {
		for (Question question : QUESTIONS) {
			if (question.answers().test(player, target)) {
				return true;
			}
		}
		return false;
	}
}
