package rotp.core.api.client.render;

import javax.annotation.Nullable;

@FunctionalInterface
public interface ClientStarFieldProvider {
	/** The stars for the level, or null to leave the sky to the next provider and, last, to vanilla's stars. */
	@Nullable
	ClientStarField field(ClientStarFieldQuery query);
}
