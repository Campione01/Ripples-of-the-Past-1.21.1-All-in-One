package rotp.core.network;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import rotp.core.PacketsRegister;

/**
 * Pins the core protocol version to a fingerprint of the source lines that shape bytes on the wire: payload
 * registrations, payload records, codec reads and writes (payloads, spawn data, config sync) and synched entity data
 * definitions. Such a change without a protocol bump fails here. After a bump, pin the new version with the
 * fingerprint the failure prints. Not covered: entries added to a list a codec loops over (the synced config's flags
 * and numbers) and codec composites whose changed part sits on a line of its own.
 */
public final class NetworkProtocolFingerprintSmokeTest {
	static final String PINNED_VERSION = "41";
	static final String PINNED_FINGERPRINT = "6d8da749c22673c9a1799dcdf605ab09487577eb92ef59c82e181d6d0720bc49";

	private static final Path SOURCES = Path.of("src", "main", "java");
	private static final Pattern WIRE_FILE = Pattern.compile(
			"CustomPacketPayload|StreamCodec|FriendlyByteBuf|SynchedEntityData\\.defineId");
	private static final Pattern WIRE_LINE = Pattern.compile(
			"\\.(write|read)[A-Z]\\w*\\(|\\b(STREAM_CODEC|ByteBufCodecs|StreamCodec)\\b|\\.(encode|decode)\\("
					+ "|SynchedEntityData\\.defineId\\(|\\b(playToClient|playToServer|playBidirectional|registerPacket)\\b"
					+ "|\\brecord\\s+\\w+\\s*\\(");

	private NetworkProtocolFingerprintSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		String fingerprint = fingerprint();
		if (!PacketsRegister.NETWORK_PROTOCOL_VERSION.equals(PINNED_VERSION)) {
			throw new AssertionError("core protocol v" + PacketsRegister.NETWORK_PROTOCOL_VERSION
					+ " has no pinned fingerprint (pinned: v" + PINNED_VERSION + "); pin v"
					+ PacketsRegister.NETWORK_PROTOCOL_VERSION + " with " + fingerprint);
		}
		if (!fingerprint.equals(PINNED_FINGERPRINT)) {
			throw new AssertionError("the wire code changed without a protocol bump: fingerprint " + fingerprint
					+ ", pinned for v" + PINNED_VERSION + ": " + PINNED_FINGERPRINT
					+ "; bump PacketsRegister.NETWORK_PROTOCOL_VERSION and pin the new version with this fingerprint");
		}
	}

	static String fingerprint() {
		StringBuilder text = new StringBuilder();
		List<String> names;
		try (Stream<Path> walk = Files.walk(SOURCES)) {
			names = walk.map(path -> SOURCES.relativize(path).toString().replace('\\', '/'))
					.filter(name -> name.endsWith(".java") && !name.contains("/gametest/"))
					.sorted()
					.toList();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		for (String name : names) {
			String source;
			try {
				source = Files.readString(SOURCES.resolve(name), StandardCharsets.UTF_8);
			}
			catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			if (!WIRE_FILE.matcher(source).find()) {
				continue;
			}
			for (String line : source.split("\n")) {
				String trimmed = line.trim();
				if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
					continue;
				}
				if (WIRE_LINE.matcher(trimmed).find()) {
					text.append(name).append(':').append(trimmed.replaceAll("\\s+", "")).append('\n');
				}
			}
		}
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
