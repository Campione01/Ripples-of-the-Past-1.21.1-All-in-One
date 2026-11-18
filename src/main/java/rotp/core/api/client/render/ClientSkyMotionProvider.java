package rotp.core.api.client.render;

import javax.annotation.Nullable;

@FunctionalInterface
public interface ClientSkyMotionProvider {
	/** The motion for the level, or null to leave it to the next provider and, last, to no motion at all. */
	@Nullable
	ClientSkyMotion motion(ClientSkyMotionQuery query);
}
