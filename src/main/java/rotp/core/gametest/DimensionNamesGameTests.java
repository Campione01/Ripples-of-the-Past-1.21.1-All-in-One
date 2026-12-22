package rotp.core.gametest;

import java.util.List;

import rotp.core.config.editor.ConfigChoices;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformText;
import rotp.core.world.dimension.ModDimensions;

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
		var room = choices(helper).stream().filter(choice -> choice.id().equals(ROOM.toString())).findFirst().orElse(null);
		helper.assertTrue(room != null, "Premise: the server's list has no turtle's room");
		helper.assertTrue(ROOM_NAME.equals(Language.getInstance().getOrDefault(room.translationKey())),
				"the settings' list of dimensions calls the turtle's room " + room);
		helper.succeed();
	}

	// a GameTest server has only the base game's dimensions; it is lent the room for this one call, and nothing ticks in it
	private static List<ConfigChoices.Choice> choices(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		var levels = server.forgeGetWorldMap();
		boolean lent = levels.putIfAbsent(ModDimensions.MR_PRESIDENT, helper.getLevel()) == null;
		try {
			return ConfigChoices.dimensions().choices(server);
		}
		finally {
			if (lent) {
				levels.remove(ModDimensions.MR_PRESIDENT);
			}
		}
	}
}
