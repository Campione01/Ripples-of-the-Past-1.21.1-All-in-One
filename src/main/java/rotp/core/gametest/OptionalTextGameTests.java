package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.util.functions.OptionalText;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OptionalTextGameTests {
	private static final String GONE = "jojo_ripples.no_language_file_has_this";

	private OptionalTextGameTests() {}

	@GameTest(template = "empty")
	public static void aTextThatLeftTheLanguageFilesLeavesTheScreen(GameTestHelper helper) {
		var name = Component.translatable("jojo_ripples.stand_toggles.pin").withStyle(ChatFormatting.GRAY);
		var foreign = Component.translatableWithFallback(GONE, "Another mod's name");
		var spoken = Component.literal("7:30");
		var gone = Component.translatable(GONE, 3).withStyle(ChatFormatting.GRAY);
		List<Component> lines = new ArrayList<>();
		for (Component line : Arrays.<Component>asList(null, gone, name, Component.translatableWithFallback(GONE, ""), foreign,
				Component.empty(), spoken)) {
			OptionalText.add(lines, line);
		}
		helper.assertValueEqual(lines, List.<Component>of(name, foreign, spoken), "The lines that have words");
		helper.assertTrue(OptionalText.known(Component.literal(" ")) && !OptionalText.known(gone),
				"A blank line that only keeps a distance is not a missing text");
		helper.succeed();
	}
}
