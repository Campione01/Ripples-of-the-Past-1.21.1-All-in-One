package rotp.core.gametest;

import rotp.core.config.editor.ConfigChoices;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformText;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R775: every list that names a dimension calls it what its mod calls it. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DimensionNamesGameTests {
	private static final ResourceLocation ROOM = ResourceLocation.fromNamespaceAndPath(JojoMod.MOD_ID, "mr_president");
	private static final String ROOM_NAME = "Mr. President's Room";

	private DimensionNamesGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aLifeformsPlaceIsCalledWhatItsModCallsIt(GameTestHelper helper) {
		String shown = GoldExperienceLifeformText.dimensionName(ROOM).getString();
		helper.assertTrue(ROOM_NAME.equals(shown), "the lifeform and follower lists call the turtle's room " + shown);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theSettingsNameEveryDimensionOfTheCore(GameTestHelper helper) {
		var room = ConfigChoices.dimensions().choices(helper.getLevel().getServer()).stream()
				.filter(choice -> choice.id().equals(ROOM.toString())).findFirst().orElse(null);
		helper.assertTrue(room != null && ROOM_NAME.equals(Language.getInstance().getOrDefault(room.translationKey())),
				"the settings' list of dimensions calls the turtle's room " + room);
		helper.succeed();
	}
}
