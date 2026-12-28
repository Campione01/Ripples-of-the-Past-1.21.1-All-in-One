package rotp.core.client.standskin;

import net.minecraft.network.chat.Component;

public final class StandSkinFormatSmokeTest {
	private StandSkinFormatSmokeTest() {}

	public static void run() {
		Object marker = new Object();
		Object[] formatted = StandSkin.formatArgs(new Object[] {
				Component.literal("Shift + Right Button"),
				marker
		});

		check("Shift + Right Button".equals(formatted[0]),
				"skin formatting must receive visible Component text");
		check(formatted[1] == marker,
				"non-Component skin formatting arguments must be preserved");

		// the path every skin translation takes, ability names included: an entity or item name must not print
		// as its toString() - measured in game as "Stay with translation{key='entity.minecraft.cow', args=[]}"
		String name = StandSkin.formatTranslation("Stay with %s", Component.literal("Cow"));
		check("Stay with Cow".equals(name),
				"a Component argument must not reach String.format as its toString(): " + name);

		// a Stand with no skin at all reaches the icon fallback with a null skin (Stand info screen); it drew
		// nothing and crashed the client instead
		StandSkinsScreen.renderSkinIcon(null, null, 0, 0, 16);

		// a translucent Stand without the nearest-surface pass shows its inner faces (owner report of 2026-10-10):
		// every skin gets the pass unless its skin.json refuses it
		com.google.gson.JsonObject info = new com.google.gson.JsonObject();
		check(StandSkin.surfaceTranslucencyFrom(info),
				"a skin that says nothing must use nearest-surface translucency");
		info.addProperty("surface_translucency", false);
		check(!StandSkin.surfaceTranslucencyFrom(info),
				"a skin must be able to refuse nearest-surface translucency");
		info.addProperty("surface_translucency", true);
		check(StandSkin.surfaceTranslucencyFrom(info),
				"an explicit opt-in must stay on");

		// a Stand with no visible body (Achtung Baby) must be able to refuse the aura; every other skin keeps it
		com.google.gson.JsonObject noAura = new com.google.gson.JsonObject();
		check(StandSkin.drawsAuraFrom(noAura) == null, "a skin that says nothing about the aura must leave it to the default");
		noAura.addProperty("aura", false);
		check(Boolean.FALSE.equals(StandSkin.drawsAuraFrom(noAura)), "\"aura\": false must switch the aura off");
		noAura.addProperty("aura", true);
		check(Boolean.TRUE.equals(StandSkin.drawsAuraFrom(noAura)), "\"aura\": true must keep the aura on");
		noAura.addProperty("aura", "false");
		check(StandSkin.drawsAuraFrom(noAura) == null, "an aura flag that is no boolean must not refuse the aura");

		// the Echoes author's request: credit in skin.json, and a skin with none shows nothing
		check(StandSkin.authorsFrom(info).isEmpty(), "a skin that names no authors must have none");
		com.google.gson.JsonObject credited = com.google.gson.JsonParser.parseString(
				"{\"authors\": [\"Day_GeE\", \" Second \", \"\", 7, null]}").getAsJsonObject();
		check(java.util.List.of("Day_GeE", "Second").equals(StandSkin.authorsFrom(credited)),
				"authors must be the names in the array, trimmed, without what is no name: " + StandSkin.authorsFrom(credited));
		// official skin packs write one string: it is one author, credited in both looks
		info.addProperty("authors", " Day_GeE ");
		check(java.util.List.of("Day_GeE").equals(StandSkin.authorsFrom(info)),
				"authors written as one string must be that one author, trimmed: " + StandSkin.authorsFrom(info));
		info.addProperty("authors", " ");
		check(StandSkin.authorsFrom(info).isEmpty(), "a blank authors string must name no one");
		info.addProperty("authors", 7);
		check(StandSkin.authorsFrom(info).isEmpty(), "authors that are no name nor array must not refuse the skin");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
