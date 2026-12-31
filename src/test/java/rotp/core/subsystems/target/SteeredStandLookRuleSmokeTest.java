package rotp.core.subsystems.target;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * While a Stand is steered from afar its user's body looks straight ahead, and a Stand's move goes by
 * {@link ActionTargetRange#standLooker}. Every direct read of the user's look in the Stands' own sources is counted here with
 * why it is right; one more in a file fails, and so does an entry whose reads are gone. A read through a variable of another
 * name is not seen.
 */
public final class SteeredStandLookRuleSmokeTest {
	private static final Path ROOT = Path.of("src/main/java/rotp/core");
	private static final List<String> STAND_SOURCES = List.of("api/creature", "api/stand", "impl/stands", "powersystem/entityaction",
			"powersystem/standpower", "subsystems/entity_useitem", "subsystems/target");
	private static final Pattern READ = Pattern.compile(
			"\\b(?:user|powerUser|playerUser|standUser|userEntity|player|getUser\\(\\)|getPowerUser\\(\\)|getStandUser\\(\\))"
					+ "\\s*\\.\\s*(?:getXRot|getYRot|getViewXRot|getViewYRot|getLookAngle|getViewVector|getYHeadRot|pick)\\s*\\(");

	private static final String FOLLOWS = "only while the Stand follows its user";
	private static final String USERS_BODY = "the user's own body, not the Stand";
	private static final Map<String, Allowed> ALLOWED = Map.ofEntries(
			Map.entry("api/stand/BlinkLanding.java", new Allowed(2, USERS_BODY)),
			Map.entry("impl/stands/_entitybase/StandEntityBarrageAbility.java", new Allowed(4, FOLLOWS)),
			Map.entry("impl/stands/_entitybase/StandEntityGrabAbility.java", new Allowed(1, FOLLOWS)),
			Map.entry("impl/stands/_entitybase/StandEntityPunchAbility.java", new Allowed(3, "asked only when the user aims")),
			Map.entry("impl/stands/_entitybase/StandMeleeReach.java", new Allowed(1, FOLLOWS)),
			Map.entry("impl/stands/crazydiamond/CrazyDRepairItemAbility.java", new Allowed(1, FOLLOWS)),
			Map.entry("impl/stands/goldexperience/client/ControllerConsciousness.java", new Allowed(2, USERS_BODY)),
			Map.entry("impl/stands/goldexperience/client/GoldExperienceLifeformList.java", new Allowed(1, "an arrow from the user's place")),
			Map.entry("impl/stands/silverchariot/SilverChariotSweepingAttackAbility.java", new Allowed(2, FOLLOWS)),
			Map.entry("impl/stands/theworld/TimeStopBlinkAbility.java", new Allowed(1, USERS_BODY)),
			Map.entry("powersystem/entityaction/EntityActionInstance.java", new Allowed(1, "a place beside the user, " + FOLLOWS)),
			Map.entry("powersystem/standpower/entity/StandEntityAbility.java", new Allowed(1, "a place beside the user, " + FOLLOWS)),
			Map.entry("powersystem/standpower/entity/StandOffsetFromUser.java", new Allowed(4, FOLLOWS)));

	private SteeredStandLookRuleSmokeTest() {}

	private record Allowed(int reads, String why) {}

	public static void main(String[] args) throws IOException {
		check(reads("a = user.getLookAngle(); b = getPowerUser() .getXRot();") == 2 && reads("// user.getLookAngle()\n/* user.getXRot() */") == 0
				&& reads("looker.getLookAngle(); stand.getYRot(); otherUser.getName();") == 0, "the rule no longer tells a read of the user's look");

		Map<String, Integer> found = new TreeMap<>();
		for (String folder : STAND_SOURCES) {
			try (Stream<Path> files = Files.walk(ROOT.resolve(folder))) {
				for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
					int reads = reads(Files.readString(file, StandardCharsets.UTF_8));
					if (reads > 0) {
						found.put(ROOT.relativize(file).toString().replace('\\', '/'), reads);
					}
				}
			}
		}
		List<String> problems = new ArrayList<>();
		found.forEach((file, reads) -> {
			Allowed allowed = ALLOWED.get(file);
			if (allowed == null || allowed.reads() != reads) {
				problems.add(file + ": " + reads + " reads of the user's look, known " + (allowed != null ? allowed.reads() + " (" + allowed.why() + ")" : "none"));
			}
		});
		ALLOWED.keySet().stream().filter(file -> !found.containsKey(file)).forEach(file -> problems.add(file + ": no read left, take its entry out"));
		check(problems.isEmpty(), "a Stand's move asks ActionTargetRange.standLooker whose look counts; a read that is right gets its reason here:\n  "
				+ String.join("\n  ", problems));
		System.out.println("Steered Stand look rule smoke test passed: " + found.values().stream().mapToInt(Integer::intValue).sum()
				+ " known reads in " + found.size() + " files.");
	}

	private static int reads(String source) {
		String code = source.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\n]*", " ");
		Matcher matcher = READ.matcher(code);
		int reads = 0;
		while (matcher.find()) {
			reads++;
		}
		return reads;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
