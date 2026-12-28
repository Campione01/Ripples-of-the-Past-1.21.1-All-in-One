package rotp.core.powersystem.standpower.type;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import rotp.core.core.JojoMod;

import net.neoforged.neoforgespi.language.IConfigurable;

final class DiscAuthors {
	// A split add-on may register under another mod's namespace. Match its full Stand ID.
	// [modproperties.<mod_id>] "standAuthor_<namespace>:<path>" = "Author, Artist"
	static Optional<String> resolve(String id, Stream<Map<String, Object>> properties,
			Supplier<Optional<String>> modAuthors) {
		String key = "standAuthor_" + id;
		return properties.map(map -> map.get(key)).filter(String.class::isInstance)
				.map(String.class::cast).findFirst()
				.or(() -> id.startsWith(JojoMod.MOD_ID + ":") ? Optional.empty() : modAuthors.get())
				.map(value -> Arrays.stream(value.split(",")).map(String::strip)
						.filter(name -> !name.isEmpty() && !name.equals("StandoByte"))
						.collect(Collectors.joining(", ")))
				.filter(value -> !value.isEmpty());
	}

	// FML reads no field of a mod's authors; 1.16 credited them only when they were text.
	static Optional<String> modAuthors(IConfigurable config) {
		return config.getConfigElement("authors").filter(String.class::isInstance).map(String.class::cast);
	}
}
