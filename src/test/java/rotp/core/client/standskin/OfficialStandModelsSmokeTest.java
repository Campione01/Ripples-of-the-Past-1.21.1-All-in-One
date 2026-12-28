package rotp.core.client.standskin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * The core Stands' default models and textures are the official 1.21.1 port's files (StandoByte, commit 58a8a215), byte
 * for byte: each file's git blob hash is pinned here. Hierophant Green's earlier model and texture stay as the optional
 * skin {@code hierophant_green_r775}, pinned the same way. Reads the sources under the project directory.
 */
public final class OfficialStandModelsSmokeTest {
	private static final String ASSETS = "src/main/resources/assets/jojo_ripples/";
	private static final String SKINS = ASSETS + "stand_skins/";
	private static final String IN_SKIN = "/assets/jojo_ripples/";

	private static final Map<String, String> OFFICIAL = new LinkedHashMap<>();
	static {
		official("the_world", "geo/the_world.geo.json", "85d80c6d7c172f58786ea8b78f8a6e8ded19ef8f");
		official("the_world", "textures/entity/the_world.png", "b869bea6bd83db0bd47919dfe9558fc79b2ad8c4");
		official("gold_experience", "geo/gold_experience.geo.json", "e30f40e94e3e79ea41f56926601f21ff351feec4");
		official("gold_experience", "textures/entity/gold_experience.png", "3c110a6f345bdc3df041e5388eba6901793cfadd");
		official("star_platinum", "geo/star_platinum.geo.json", "1aa3f5269f060a27c9eba0fc5b1c2e9e28439e58");
		official("star_platinum", "textures/entity/star_platinum.png", "1d6ccf0a0e4119f99d5915544cb831e87b57ed46");
		official("hierophant_green", "geo/hierophant_green.geo.json", "c25930f8c022872f48c0f6573bfadb4087d178cb");
		official("hierophant_green", "textures/entity/hierophant_green.png", "01f8177f2529a899d495c3700db22f8f56ebade4");
		official("crazy_diamond", "geo/crazy_diamond.geo.json", "5b0e54c217593dbb3ae6e459baa8a49e639cbe8a");
		official("crazy_diamond", "textures/entity/crazy_diamond.png", "1c17b1c533b0382b998ab584e05c2e83aa968b5e");
		official("crazy_diamond", "geo/block_bullet.geo.json", "ece31fba8adea1eada9fa52d55ee90e4ad5c2224");
		official("crazy_diamond", "geo/blood_cutter.geo.json", "9e8043c6c87840ee985d0265ca90920a22d13fdf");
		official("magicians_red", "geo/magicians_red.geo.json", "c739ca168ebe5c5f4981e1c91a5a6bf6f3099e78");
		official("magicians_red", "textures/entity/magicians_red.png", "90e8307f4308715d563c2d2144f420370b3fe98e");
		official("silver_chariot", "geo/silver_chariot.geo.json", "baac61a3ead0dc347d261f17a5b0dd8d5ec90f0a");
		official("silver_chariot", "textures/entity/silver_chariot.png", "f629ea94286833a39c1a29aa90ed3a1d672246e7");
	}

	private static final String OPTIONAL_SKIN = "hierophant_green_r775";
	private static final String OPTIONAL_GEO_BLOB = "1bfe3d59b77ef57c4cfea1f4a0f3e123eb34d832";
	private static final String OPTIONAL_TEXTURE_BLOB = "1f4cf141c79d8e90a290e41db83be160351ecdf6";

	private OfficialStandModelsSmokeTest() {}

	private static void official(String stand, String file, String blob) {
		OFFICIAL.put(SKINS + stand + IN_SKIN + file, blob);
	}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		Path root = Path.of(System.getProperty("user.dir"));
		for (Map.Entry<String, String> entry : OFFICIAL.entrySet()) {
			check(entry.getValue().equals(blobHash(root.resolve(entry.getKey()))),
					"the default skin's " + entry.getKey() + " is no longer the official 1.21.1 file (" + entry.getValue() + ")");
		}
		// the projectile models also sit outside the skin as the fallback of an entity without a skin: the same files
		for (String model : new String[] { "block_bullet", "blood_cutter" }) {
			check(blobHash(root.resolve(ASSETS + "geo/" + model + ".geo.json")).equals(
					blobHash(root.resolve(SKINS + "crazy_diamond" + IN_SKIN + "geo/" + model + ".geo.json"))),
					"geo/" + model + ".geo.json must stay the same file as Crazy Diamond's skin copy");
		}

		// the official cutter's cube sits on the root bone: the renderer lifts it by half the entity's height, as the official one does
		String renderers = read(root.resolve("src/main/java/rotp/core/client/ModEntityTypeRenderers.java"));
		int cutter = renderers.indexOf("ModEntityTypes.CD_BLOOD_CUTTER.get()");
		check(cutter >= 0, "the Blood Cutter's renderer is registered");
		String cutterRenderer = renderers.substring(cutter, renderers.indexOf("registerEntityRenderer", cutter));
		check(cutterRenderer.contains("initResourceModel(JojoMod.resLoc(\"blood_cutter\")")
				&& !cutterRenderer.contains("offsetModelByEntityHeight"),
				"the Blood Cutter's renderer must keep the default half-height lift of the official model");

		// a skin folder named like the Stand would be its default skin: this one is chosen beside the default
		String own = SKINS + OPTIONAL_SKIN + "/";
		check(OPTIONAL_GEO_BLOB.equals(blobHash(root.resolve(own + "assets/jojo_ripples/geo/hierophant_green.geo.json"))),
				"the optional Hierophant Green skin must keep this port's earlier model");
		check(OPTIONAL_TEXTURE_BLOB.equals(blobHash(root.resolve(own + "assets/jojo_ripples/textures/entity/hierophant_green.png"))),
				"the optional Hierophant Green skin must keep this port's earlier texture");
		JsonObject info = JsonParser.parseString(read(root.resolve(own + "skin.json"))).getAsJsonObject();
		check("jojo_ripples:hierophant_green".equals(info.get("stand_type").getAsString()),
				"the optional skin belongs to Hierophant Green");
		System.out.println("Official Stand models smoke test passed: " + OFFICIAL.size()
				+ " default files are the official blobs, Hierophant Green's earlier look is the optional skin " + OPTIONAL_SKIN);
	}

	/** The git blob hash of a file, as {@code git hash-object --no-filters} writes it. */
	static String blobHash(Path file) {
		try {
			byte[] content = Files.readAllBytes(file);
			MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
			sha1.update(("blob " + content.length + "\0").getBytes(StandardCharsets.US_ASCII));
			byte[] digest = sha1.digest(content);
			StringBuilder hex = new StringBuilder();
			for (byte b : digest) {
				hex.append(String.format("%02x", b));
			}
			return hex.toString();
		}
		catch (IOException e) {
			throw new AssertionError("Could not read " + file, e);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String read(Path file) {
		try {
			return Files.readString(file, StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new AssertionError("Could not read " + file, e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
