package rotp.core.api.overwrite;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/** A provider can report a spent or ended effect without knowing the host's ledger. */
public final class OverwriteLifecycle {
	@FunctionalInterface
	public interface CompletionSink {
		/** The host verifies handler and record ownership before closing a live record. */
		boolean complete(MinecraftServer server, ResourceLocation handlerId, UUID recordId);
	}

	private static volatile CompletionSink sink;

	private OverwriteLifecycle() {}

	/** Install a stateless host callback during common setup. Never capture a server or save. */
	public static void install(CompletionSink host) {
		if (sink != null) throw new IllegalStateException("Overwrite completion sink already installed");
		sink = Objects.requireNonNull(host);
	}

	/** Server thread. Returns false when no host is present or it declined the notification. */
	public static boolean complete(MinecraftServer server, ResourceLocation handlerId, UUID recordId) {
		CompletionSink host = sink;
		return host != null && host.complete(server, handlerId, recordId);
	}
}
