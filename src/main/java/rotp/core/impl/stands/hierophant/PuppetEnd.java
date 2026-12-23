package rotp.core.impl.stands.hierophant;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/** Why Hierophant Green is out of a body again, and what its user is told where they could not know it. */
enum PuppetEnd {
	/** Its user's own doing, the body's death, or the end of the Stand itself. */
	PLAIN(null),
	OUT_OF_REACH("too_far"),
	BODY_GONE("body_gone"),
	DRIVEN_OUT("driven_out"),
	/** Another Stand holds it now. */
	PULLED_OUT("driven_out"),
	/** The player whose body it is got the better of it. */
	THROWN_OUT("thrown_out"),
	/** It holds on to a player's body only for a while, and its user has seen that time run out. */
	TIME_UP(null),
	/** Its user is told so where the stamina is asked for. */
	EXHAUSTED(null);

	@Nullable private final Component message;

	PuppetEnd(@Nullable String textKey) {
		this.message = textKey != null ? Component.translatable("jojo.message.hierophant_puppet." + textKey) : null;
	}

	@Nullable
	Component message() {
		return message;
	}
}
