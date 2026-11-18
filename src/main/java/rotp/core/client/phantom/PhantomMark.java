package rotp.core.client.phantom;

import net.minecraft.world.entity.Entity;

/**
 * A phantom has the int id its subject had when it was recorded, and to the game two entities with one id are equal. So
 * every phantom of a moment is marked, and a marked entity equals only itself (EntityPhantomMarkMixin). The flag stands in
 * front of the mark: true from the first phantom on and never false again, since a phantom can be a key in somebody's
 * table after its moment is over.
 */
public final class PhantomMark {
	public static boolean any;

	/** What the mixin makes of every entity. */
	public interface Marked {
		void jojo_ripples$markPhantom();

		boolean jojo_ripples$isPhantom();
	}

	private PhantomMark() {}

	public static void mark(Entity phantom) {
		any = true;
		((Marked) phantom).jojo_ripples$markPhantom();
	}

	public static boolean isMarked(Object entity) {
		return entity instanceof Marked marked && marked.jojo_ripples$isPhantom();
	}
}
