package rotp.core.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipFile;

/** Another animation mod can ship a different interpreter in the original package. */
public final class MochaPackagingSmokeTest {
	private MochaPackagingSmokeTest() {}

	public static void main(String[] args) throws IOException {
		try (var jar = new ZipFile(args[0])) {
			var entries = jar.entries();
			while (entries.hasMoreElements()) {
				var entry = entries.nextElement();
				String path = entry.getName();
				String name = path.substring(path.lastIndexOf('/') + 1);
				if (path.startsWith("team/unnamed/") || name.startsWith("mocha") && name.endsWith(".jar")) {
					throw new AssertionError("Unrelocated library entry: " + path);
				}
				if (!path.endsWith(".class")) continue;
				try (var in = jar.getInputStream(entry)) {
					String bytes = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
					if (bytes.contains("team/unnamed") || bytes.contains("team.unnamed")) {
						throw new AssertionError("Unrelocated reference in " + path);
					}
				}
			}
			if (jar.getEntry("rotp/core/libs/mocha/MochaEngine.class") == null) {
				throw new AssertionError("Missing relocated Molang engine");
			}
		}
		System.out.println("MochaPackagingSmokeTest passed");
	}
}
