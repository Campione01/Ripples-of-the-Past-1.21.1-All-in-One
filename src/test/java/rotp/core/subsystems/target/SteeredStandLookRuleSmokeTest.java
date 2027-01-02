package rotp.core.subsystems.target;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * While a Stand is steered from afar its user's body looks straight ahead, and a Stand's move goes by
 * {@link ActionTargetRange#standLooker}. Every read of the user's look in the Stands' own sources is counted here with why it
 * is right; one more in a file fails, and so does an entry whose reads are gone. Counted are the direct reads, and the user
 * handed to a method of the core ("Class.method" or one of the same file) that reads the look of that parameter, whatever it
 * calls it, itself or through another such method. Not seen are a read through a variable of another name, a method called on an
 * object, the callers of a method whose own parameter is called "user" (its reads are counted where they stand), a cast or
 * "stand.getUser()" handed over, and the add-ons.
 */
public final class SteeredStandLookRuleSmokeTest {
	private static final Path ROOT = Path.of("src/main/java/rotp/core");
	private static final List<String> STAND_SOURCES = List.of("api/creature", "api/stand", "impl/stands", "powersystem/entityaction",
			"powersystem/standpower", "subsystems/entity_useitem", "subsystems/target");
	private static final String USER = "(?:user|powerUser|playerUser|standUser|userEntity|player|getUser\\(\\)|getPowerUser\\(\\)|getStandUser\\(\\))";
	private static final String LOOK = "\\s*\\.\\s*(?:getXRot|getYRot|getViewXRot|getViewYRot|getLookAngle|getViewVector|getYHeadRot|pick)\\s*\\(";
	private static final Pattern READ = Pattern.compile("\\b" + USER + LOOK);
	private static final Pattern USER_NAME = Pattern.compile(USER);
	/** The user as an argument, alone or as one side of a choice ("user != null ? user : stand"). */
	private static final Pattern USER_ARGUMENT = Pattern.compile("(?s)(?:.*[?:]\\s*)?(?:this\\.)?" + USER + "(?:\\s*:.*)?");
	private static final Pattern NO_CODE = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*|\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])+'");
	private static final Pattern CALL = Pattern.compile("(?:\\b(\\w+)\\s*\\.\\s*)?\\b(\\w+)\\s*\\(");
	private static final Pattern BODY_FOLLOWS = Pattern.compile("\\s*(?:throws\\s+[\\w.,\\s]+)?\\{");
	private static final Pattern PARAMETER = Pattern.compile("(?s).*[\\w>\\]]\\s+(\\w+)");

	private static final String FOLLOWS = "only while the Stand follows its user";
	private static final String USER_AIMS = "asked only when the user aims";
	private static final String USERS_BODY ="the user's own body, not the Stand";
	private static final Map<String, Allowed> ALLOWED = Map.ofEntries(
			Map.entry("impl/stands/_entitybase/StandEntityBarrageAbility.java", new Allowed(4, FOLLOWS)),
			Map.entry("impl/stands/_entitybase/StandEntityGrabAbility.java", new Allowed(1, FOLLOWS)),
			Map.entry("impl/stands/_entitybase/StandEntityPunchAbility.java", new Allowed(5, USER_AIMS)),
			Map.entry("impl/stands/_entitybase/StandMeleeReach.java", new Allowed(1, FOLLOWS)),
			Map.entry("impl/stands/crazydiamond/AngeloRockEntity.java", new Allowed(1, "the body of whoever goes into the rock")),
			Map.entry("impl/stands/crazydiamond/CrazyDRepairItemAbility.java", new Allowed(1, FOLLOWS)),
			Map.entry("impl/stands/goldexperience/GoldExperienceBoneMealAbility.java", new Allowed(2, FOLLOWS)),
			Map.entry("impl/stands/goldexperience/GoldExperienceCreateLifeformAbility.java", new Allowed(1, USER_AIMS)),
			Map.entry("impl/stands/goldexperience/client/ControllerConsciousness.java", new Allowed(2, USERS_BODY)),
			Map.entry("impl/stands/goldexperience/client/GoldExperienceLifeformList.java", new Allowed(1, "an arrow from the user's place")),
			Map.entry("impl/stands/magiciansred/MagiciansRedCrossfireHurricaneAbility.java", new Allowed(1, FOLLOWS)),
			Map.entry("impl/stands/silverchariot/SilverChariotDashAttackAbility.java", new Allowed(2, FOLLOWS + ", or the Stand's look has no length")),
			Map.entry("impl/stands/silverchariot/SilverChariotSweepingAttackAbility.java", new Allowed(2, FOLLOWS)),
			Map.entry("impl/stands/theworld/TimeStopBlinkAbility.java", new Allowed(1, USERS_BODY)),
			Map.entry("powersystem/entityaction/EntityActionInstance.java", new Allowed(1, "a place beside the user, " + FOLLOWS)),
			Map.entry("powersystem/standpower/entity/StandEntity.java", new Allowed(1, USERS_BODY)),
			Map.entry("powersystem/standpower/entity/StandEntityAbility.java", new Allowed(1, "a place beside the user, " + FOLLOWS)),
			Map.entry("powersystem/standpower/entity/StandOffsetFromUser.java", new Allowed(8, FOLLOWS)),
			Map.entry("subsystems/target/StandPrecisionRay.java", new Allowed(1, USER_AIMS)));

	private SteeredStandLookRuleSmokeTest() {}

	private record Allowed(int reads, String why) {}

	/** @param index the place of the parameter whose look the method reads */
	private record Reader(String owner, String method, int parameters, int index) {}

	/**
	 * @param owner the file's class the method is looked for in, null for one called on an object
	 * @param body null for a call, else what the method does
	 */
	private record Call(String owner, String method, List<String> arguments, String body) {
		Reader at(int index) {
			return new Reader(owner, method, arguments.size(), index);
		}
	}

	public static void main(String[] args) throws IOException {
		check(reads("a = user.getLookAngle(); b = getPowerUser() .getXRot();") == 2 && reads("// user.getLookAngle()\n/* user.getXRot() */") == 0
				&& reads("looker.getLookAngle(); stand.getYRot(); otherUser.getName();") == 0, "the rule no longer tells a read of the user's look");
		check(reads("Part aimed(Entity target, Entity aiming) { return at(aiming.getLookAngle()); } Part through(Map<Part, Entity> all, Entity by) {"
				+ " return Sample.aimed(all.get(HEAD), by); } void hit() { aimed(target, user != null ? user : stand); Sample.through(parts, getPowerUser());"
				+ " aimed(user, stand); aimed(target, standLooker(stand, user)); through(user); Other.aimed(target, user); }") == 2,
				"the rule no longer tells the user handed to a method that reads the look");

		Map<String, String> sources = new TreeMap<>();
		try (Stream<Path> files = Files.walk(ROOT)) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				sources.put(ROOT.relativize(file).toString().replace('\\', '/'), code(Files.readString(file, StandardCharsets.UTF_8)));
			}
		}
		Set<Reader> readers = lookReaders(sources);
		Map<String, List<String>> found = new TreeMap<>();
		sources.forEach((file, code) -> {
			if (STAND_SOURCES.stream().anyMatch(folder -> file.startsWith(folder + "/"))) {
				List<String> reads = reads(file, code, readers);
				if (!reads.isEmpty()) {
					found.put(file, reads);
				}
			}
		});
		List<String> problems = new ArrayList<>();
		found.forEach((file, reads) -> {
			Allowed allowed = ALLOWED.get(file);
			if (allowed == null || allowed.reads() != reads.size()) {
				problems.add(file + ": " + reads.size() + " reads of the user's look " + reads + ", known "
						+ (allowed != null ? allowed.reads() + " (" + allowed.why() + ")" : "none"));
			}
		});
		ALLOWED.keySet().stream().filter(file -> !found.containsKey(file)).forEach(file -> problems.add(file + ": no read left, take its entry out"));
		check(problems.isEmpty(), "a Stand's move asks ActionTargetRange.standLooker whose look counts; a read that is right gets its reason here:\n  "
				+ String.join("\n  ", problems));
		System.out.println("Steered Stand look rule smoke test passed: " + found.values().stream().mapToInt(List::size).sum()
				+ " known reads in " + found.size() + " files.");
	}

	private static int reads(String source) {
		Map<String, String> sample = Map.of("Sample.java", code(source));
		return reads("Sample.java", sample.get("Sample.java"), lookReaders(sample)).size();
	}

	private static List<String> reads(String file, String code, Set<Reader> readers) {
		List<String> reads = new ArrayList<>();
		READ.matcher(code).results().forEach(read -> reads.add(read.group() + ")"));
		for (Call call : calls(file, code)) {
			for (int i = 0; i < call.arguments().size(); i++) {
				if (USER_ARGUMENT.matcher(call.arguments().get(i)).matches() && readers.contains(call.at(i))) {
					reads.add(call.owner() + "." + call.method() + "(" + String.join(", ", call.arguments()) + ")");
				}
			}
		}
		return reads;
	}

	private static String code(String source) {
		return NO_CODE.matcher(source).replaceAll(text -> text.group().startsWith("/") ? " " : "0");
	}

	private static List<Call> calls(String file, String code) {
		String fileClass = file.substring(file.lastIndexOf('/') + 1, file.length() - ".java".length());
		List<Call> calls = new ArrayList<>();
		Matcher matcher = CALL.matcher(code);
		while (matcher.find()) {
			String on = matcher.group(1);
			String method = matcher.group(2);
			int end = closing(code, matcher.end() - 1, '(', ')');
			if (end < 0 || method.matches("if|for|while|switch|catch|synchronized|try|return")) {
				continue;
			}
			String owner = Character.isUpperCase(method.charAt(0)) ? method
					: on == null ? code.substring(0, matcher.start()).stripTrailing().endsWith(".") ? null : fileClass
					: on.equals("this") || on.equals("return") ? fileClass
					: Character.isUpperCase(on.charAt(0)) ? on : null;
			Matcher bodyStart = BODY_FOLLOWS.matcher(code).region(end + 1, code.length());
			int bodyEnd = bodyStart.lookingAt() ? closing(code, bodyStart.end() - 1, '{', '}') : -1;
			String body = bodyEnd > 0 ? code.substring(bodyStart.end(), bodyEnd) : null;
			calls.add(new Call(owner, method, arguments(code.substring(matcher.end(), end), body != null), body));
		}
		return calls;
	}

	private static int closing(String code, int opening, char open, char close) {
		int depth = 0;
		for (int i = opening; i < code.length(); i++) {
			char c = code.charAt(i);
			if (c == open) depth++;
			else if (c == close && --depth == 0) return i;
		}
		return -1;
	}

	// a comma between < and > parts type arguments in a declaration alone: in a call it may be a comparison
	private static List<String> arguments(String list, boolean declaration) {
		List<String> arguments = new ArrayList<>();
		int depth = 0;
		int start = 0;
		for (int i = 0; i < list.length(); i++) {
			char c = list.charAt(i);
			if (c == '(' || c == '{' || c == '[' || declaration && c == '<') depth++;
			else if (c == ')' || c == '}' || c == ']' || declaration && c == '>') depth--;
			else if (c == ',' && depth == 0) {
				arguments.add(list.substring(start, i).strip());
				start = i + 1;
			}
		}
		if (!list.isBlank()) {
			arguments.add(list.substring(start).strip());
		}
		return arguments;
	}

	/** A parameter that is called the user is left out: its reads are counted where they stand. */
	private static Set<Reader> lookReaders(Map<String, String> sources) {
		record Parameter(Reader reader, String name, List<Call> within) {}
		Set<Reader> readers = new HashSet<>();
		List<Parameter> handedOn = new ArrayList<>();
		sources.forEach((file, code) -> {
			for (Call method : calls(file, code)) {
				if (method.body() == null) {
					continue;
				}
				List<Call> within = calls(file, method.body());
				for (int i = 0; i < method.arguments().size(); i++) {
					Matcher name = PARAMETER.matcher(method.arguments().get(i));
					if (!name.matches() || USER_NAME.matcher(name.group(1)).matches()) {
						continue;
					}
					if (Pattern.compile("\\b" + name.group(1) + LOOK).matcher(method.body()).find()) {
						readers.add(method.at(i));
					}
					else {
						handedOn.add(new Parameter(method.at(i), name.group(1), within));
					}
				}
			}
		});
		boolean grown;
		do {
			grown = false;
			for (Parameter parameter : handedOn) {
				for (Call call : parameter.within()) {
					int index = call.arguments().indexOf(parameter.name());
					if (index >= 0 && readers.contains(call.at(index))) {
						grown |= readers.add(parameter.reader());
					}
				}
			}
		}
		while (grown);
		return readers;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
