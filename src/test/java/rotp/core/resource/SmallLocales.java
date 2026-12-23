package rotp.core.resource;

import java.util.List;

/** The locales not kept complete: a key one of these lacks falls back to English, so no test demands it. */
public final class SmallLocales {
	public static final List<String> NAMES = List.of("en_pt", "es_ve", "it_it", "lzh", "pt_br");

	private SmallLocales() {}
}
