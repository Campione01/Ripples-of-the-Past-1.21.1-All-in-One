package rotp.core.api.history;

import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.stand.ZeroingStartEvent;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * Tells an {@link Account} which items go from whom to whom from now on. For whoever puts only some things back in
 * time: what is with one who stays must not come back with one who goes back, and nothing may be gone.
 *
 * <p>The game tells of only a few of the ways an item can go. So once a tick this compares what everybody has: the
 * players, what they reached into, and the items that lie about. Who has less of something gave it to who has more,
 * first to what they reached into, then to the nearest. Items proof against Stands are never told of, for no rewind
 * moves them.</p>
 *
 * <p>Opened by {@link WorldHistory#watchItems}. Server thread only.</p>
 */
public interface ItemWatch {
	enum Kind {
		/** With their ender chest, what is on the cursor or in a grid, and what their Stand holds. */
		PLAYER,
		/** What a player wears in slots that are not the game's, for clothes or of another mod. */
		WORN,
		/** A creature, or something that was set up: a boat, a frame, a stand. */
		BEING,
		/** An item that lies or flies by itself. */
		ITEM,
		/** A place with the block there. */
		PLACE,
		/** What a player opened out of their bag or by a key. It may lie in the bag, or be kept with the world. */
		ELSEWHERE
	}

	/**
	 * Who has something.
	 *
	 * @param being the player for {@link Kind#WORN} and {@link Kind#ELSEWHERE}; null for a place
	 * @param pos   where they are at that moment
	 */
	record Holder(Kind kind, @Nullable UUID being, ServerLevel level, BlockPos pos) {}

	/** What it hears, in the order it happened, always holds for this tick or the time since the last look. */
	interface Account {
		/** @param count above zero */
		void moved(Holder from, Holder to, ItemForm form, long count);

		/**
		 * A player made something out of something else, or a thing in their hands became another form: worn,
		 * enchanted, renamed. No count is zero.
		 */
		void made(UUID player, Map<ItemForm, Long> used, Map<ItemForm, Long> made);

		/**
		 * As a zeroing begins ({@link ZeroingStartEvent}) somebody undid a deed out of a record of their own, and what
		 * it had brought to the one is gone from them. What comes out of such a record alone is not told.
		 *
		 * @param to    who has it again, however far away they are by now; null if nobody has
		 * @param count above zero
		 */
		default void takenBack(Holder from, @Nullable Holder to, ItemForm form, long count) {}

		/** It is gone for good, with all that it still held. */
		void ended(UUID being);
	}

	/** Watches an item that lies there already. One that comes into the world from now on is watched by itself. */
	void follow(Entity item);

	/** Tells what happened since the last look, before something is settled in the middle of a tick. */
	void look();

	/** The account hears nothing any more. */
	void close();
}
