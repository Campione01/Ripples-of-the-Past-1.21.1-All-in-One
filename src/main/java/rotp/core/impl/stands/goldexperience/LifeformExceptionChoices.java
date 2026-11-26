package rotp.core.impl.stands.goldexperience;

import java.util.List;
import java.util.Locale;

import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.core.config.editor.ConfigChoices;
import rotp.core.config.editor.ConfigChoices.Choice;
import rotp.core.config.editor.ConfigChoices.Detail;
import rotp.core.config.editor.ConfigChoices.IconKind;
import rotp.core.config.editor.ConfigChoices.Mark;
import rotp.core.config.editor.ConfigChoices.MarkUse;
import rotp.core.config.editor.ConfigChoices.Tone;

public final class LifeformExceptionChoices {
	private static final String KEY = "jojo.config.lifeformExceptions.";

	private LifeformExceptionChoices() {}

	public static void register(ModConfigSpec.ConfigValue<? extends List<? extends String>> value) {
		ConfigChoices.registerMarked(value, LifeformExceptionChoices::choices, List.of(
				new Mark("+", KEY + "include", KEY + "included"),
				new Mark("-", KEY + "exclude", KEY + "excluded")));
	}

	public static List<Choice> choices(MinecraftServer server) {
		if (server == null || server.overworld() == null) return List.of();
		return GoldExperienceLifeforms.exceptionChoices(server.overworld()).stream().map(choice -> {
			Tone tone = switch (choice.admission()) {
				case LIFE -> Tone.ACCEPTED;
				case HUMANOID -> Tone.LIMITED;
				case CONSTRUCT -> Tone.ALLOWABLE;
				default -> Tone.REFUSED;
			};
			String reason = KEY + choice.admission().name().toLowerCase(Locale.ROOT);
			String translation = choice.name().getContents() instanceof TranslatableContents text ? text.getKey() : null;
			return new Choice(choice.id().toString(), choice.name().getString(), translation, IconKind.ENTITY,
					new Detail(reason, tone, List.of(mark("+", choice.allowInclude(), reason + ".include"),
							mark("-", choice.allowExclude(), reason + ".exclude"))));
		}).toList();
	}

	private static MarkUse mark(String prefix, boolean usable, String refusalKey) {
		return usable ? MarkUse.usable(prefix) : MarkUse.blocked(prefix, refusalKey);
	}
}
