package rotp.core.api.client.interplay;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.InterplayRules;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Which element's particles and sound a cue plays on the client when it arrives. A cue whose id is a registered rule
 * plays the rule's element; an add-on names the element of its own cue ids here, at client setup. A cue with no element
 * plays the plain contact look. The first-time notice reads {@code interplay.<namespace>.<path>.notice} from the
 * cue id's own language file.
 */
@OnlyIn(Dist.CLIENT)
public final class InterplayCueLooks {
	private static final Map<ResourceLocation, Optional<Element>> NAMED = new ConcurrentHashMap<>();

	private InterplayCueLooks() {}

	/** {@code element} null: the plain contact look. A later call for the same id replaces the earlier one. */
	public static void register(ResourceLocation cue, @Nullable Element element) {
		NAMED.put(cue, Optional.ofNullable(element));
	}

	@Nullable
	public static Element elementOf(ResourceLocation cue) {
		Optional<Element> named = NAMED.get(cue);
		if (named != null) {
			return named.orElse(null);
		}
		for (InterplayRules.Entry entry : InterplayRules.entries()) {
			if (entry.id().equals(cue)) {
				return entry.rule().trigger();
			}
		}
		return null;
	}
}
