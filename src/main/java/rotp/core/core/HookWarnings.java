package rotp.core.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Mixin plugins can report a missing hook before game or compatibility classes can load. */
public final class HookWarnings {
	private static final Logger LOGGER = LoggerFactory.getLogger("rotp.core.modcompat.RenderHook");

	private HookWarnings() {}

	public static void warnUnavailable(String branch, String owner, String method, String desc, String detail) {
		LOGGER.warn("[jojo_ripples] hook unavailable: {} -> {}#{}{} ({})", branch, owner, method, desc, detail);
	}
}
