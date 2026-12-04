package rotp.core.powersystem.standpower.entity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

/**
 * A summoned Stand entity is named without the 『』 its Stand's name is listed with, so a death message reads "killed by
 * Star Platinum" and not "killed by 『Star Platinum』". The source is read from {@code rotp.stand.name.root}
 * (the project directory by default), so that a mutant copy can be checked.
 */
public final class StandEntityNameSmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.stand.name.root", "."));

	private StandEntityNameSmokeTest() {}

	public static void main(String[] args) throws IOException {
		theBracketsAreLeftOff();
		otherNamesStayAsTheyAre();
		theStyleStays();
		thePowersNameIsNeverSetDirectly();
		System.out.println("StandEntityNameSmokeTest passed");
	}

	private static void theBracketsAreLeftOff() {
		for (String[] pair : new String[][] { { "『白金之星』", "白金之星" }, { "『世界』", "世界" }, { "『綠色法皇』", "綠色法皇" } }) {
			String name = StandEntityName.of(Component.literal(pair[0])).getString();
			check(name.equals(pair[1]), pair[0] + " reads " + name);
		}
	}

	private static void otherNamesStayAsTheyAre() {
		Component plain = Component.literal("Star Platinum");
		check(StandEntityName.of(plain) == plain, "a name without brackets is the same component");
		for (String odd : new String[] { "『』", "『A』 and 『B』", "『A『B』", "『A』B』", "『half", "half』", "a『b』" }) {
			check(StandEntityName.of(Component.literal(odd)).getString().equals(odd), odd + " is not wrapped by one pair");
		}
	}

	private static void theStyleStays() {
		Component red = Component.literal("『世界』").withStyle(ChatFormatting.RED);
		TextColor color = StandEntityName.of(red).getStyle().getColor();
		check(color != null && color.getValue() == ChatFormatting.RED.getColor(), "the colour stays");
	}

	private static void thePowersNameIsNeverSetDirectly() throws IOException {
		String source = Files.readString(ROOT.resolve("src/main/java/rotp/core/powersystem/standpower/entity/EntityStandType.java"));
		check(source.contains("setCustomName(StandEntityName.of(standPower.getName()))"), "the summon names the entity through StandEntityName");
		check(!source.contains("setCustomName(standPower.getName())"), "the summon never gives the Stand's listed name to the entity");
		String entity = Files.readString(ROOT.resolve("src/main/java/rotp/core/powersystem/standpower/entity/StandEntity.java"));
		check(!entity.contains("getDisplayName()") && !entity.contains("Component getName()"), "the entity adds no name of its own");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
