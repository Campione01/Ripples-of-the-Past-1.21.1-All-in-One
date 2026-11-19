package rotp.core.api.fate;

import net.minecraft.server.MinecraftServer;

/**
 * Brings a scene node about: a node of an add-on's kind that has no subject and happens at a place its payload names
 * (the explosion of a blast that was settled and never dealt). Called on the server thread when the node comes due.
 * It shows and sounds; what befalls anybody is a node of his own.
 */
@FunctionalInterface
public interface SceneHandler {
	void apply(MinecraftServer server, FateNode node);
}
