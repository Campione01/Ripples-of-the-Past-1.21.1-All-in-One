package rotp.core.client.standskin;

import rotp.core.util.functions.JSONUtil;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

/**
 * A skin.json's "color": one colour, or an object of named colours as the official 0.4 skins write it (its
 * StandSkinColor: "primary" required, "text" falling back to it, "text_white_bg" to "text"). The skins tab boxes take the
 * primary one; the classic tab writes a skin's name in the one for text on white. No client classes here, so the smoke
 * test can load it.
 */
public record StandSkinColors(int primary, int textOnWhite) {
	/** The official version's colours of a skin that names none: white boxes, black names. */
	public static final StandSkinColors NONE = new StandSkinColors(0xFFFFFFFF, 0xFF000000);

	public static StandSkinColors from(JsonElement color) {
		if (color instanceof JsonObject named) {
			if (!named.has("primary")) {
				throw new JsonParseException("A skin's \"color\" object needs \"primary\"");
			}
			int primary = opaque(named.get("primary"));
			int text = named.has("text") ? opaque(named.get("text")) : primary;
			int textOnWhite = named.has("text_white_bg") ? opaque(named.get("text_white_bg")) : text;
			return new StandSkinColors(primary, textOnWhite);
		}
		int one = opaque(color);
		return new StandSkinColors(one, one);
	}

	private static int opaque(JsonElement color) {
		return 0xFF000000 | JSONUtil.parseColor(color);
	}
}
