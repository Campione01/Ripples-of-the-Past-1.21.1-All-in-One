package rotp.core.gametest;

import java.util.List;

import com.google.gson.JsonObject;

// not kept complete: a key one of these lacks falls back to English, so no test demands it
final class SmallLocales {
	private static final List<String> NAMES = List.of("en_pt", "es_ve", "it_it", "lzh", "pt_br");

	private SmallLocales() {}

	static boolean is(String locale) {
		return NAMES.contains(locale);
	}

	static boolean lacks(String locale, JsonObject lang, String key) {
		return is(locale) && !lang.has(key);
	}
}
