package rotp.core.gametest;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * GameTestBatches: a gametest that puts a TimeStopState instance or starts TimeStopAbility must run in the TIME_STOP
 * batch (or its exact isolated batch), so its stop cannot freeze a neighbour cell of the default batch. This pin reads the gametest sources, marks
 * every method that starts a time stop (directly, through a helper of its own file, or through a qualified helper of
 * another gametest file) and checks the compiled @GameTest batch of every marked test. A marked test that also goes
 * on in a later tick and does not move its stop far away holds the stop over the shared batch's cells: it must be one
 * of the ISOLATED tests, whose batches hold nothing else. A test that may put an absolute stop over its own cells runs
 * in ABSOLUTE_TIME_STOP, and only such tests run there: the pin follows the absolute flag a helper passes on as its own
 * parameter (withAbsolute(absolute)) to the argument of each call, and counts a policy whose absolute() returns true.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GameTestBatchSourcePinGameTests {
	private static final String PACKAGE = "rotp.core.gametest";
	private static final String SOURCE_DIR = "src/main/java/rotp/core/gametest";
	// Compact (whitespace-free) calls that put a TimeStopState instance or start TimeStopAbility ("time_stop" is the
	// ability id a test presses). Building a TimeStopAbility without performing it does not count.
	private static final List<String> STARTS = List.of("tryPutInstance(", ".putInstance(",
			"newTimeStopState.Instance(", "startTimeStopAfterHold", "\"time_stop\"");
	private static final String INSTANCE_IMPORT = "importrotp.core.subsystems.timestop.TimeStopState.Instance;";
	// Detector self-check: a direct call, an own-file helper, a reflective helper, a pressed ability, a nested helper.
	private static final List<String> MUST_START = List.of(
			"TimeStopBlockEntityGameTests.furnaceInStoppedChunkDoesNotCook",
			"TimeStopKnockbackGameTests.knockbackTakenInStoppedTimeFliesWhenTimeResumes",
			"TimeAbilityAdvancementGameTests.onlyANineSecondTimeStopGrantsTimeStop9",
			"HeldConditionRecheckGameTests.lostStandBodyStopsEarlyTimeStopRelease",
			"FrozenGrabThrowGameTests.frozenThrowResumesOnceWithCollisionImpact");
	private static final List<String> MUST_NOT_START = List.of(
			"FrozenGrabThrowGameTests.normalTimeGrabThrowRemainsImmediate");
	// Compact calls that let a test go on in a later tick, and the call that moves a stop away from every test cell.
	private static final List<String> DEFERS = List.of("runAfterDelay(", "onEachTick(", "succeedWhen(", "runAtTickTime(",
			"startSequence(", "succeedOnTickWhen(", "succeedWhenEntityPresent(");
	private static final String MOVES_AWAY = ".withArea(";
	// Tests that hold a stop over their cells through later ticks, or whose end takes the last listed player out and
	// with them every other stop, each in its exact batch.
	private static final Map<String, String> ISOLATED = Map.ofEntries(
			Map.entry("TimeFieldQueryGameTests.timeFieldStopRightsAndReleaseStaySeparate", "time_field_stop_baseline"),
			Map.entry("CoreDetachedHeavyPulseGameTests.registeredRmbSeparatesNativeExtraAndAdmittedTail",
					GameTestBatches.DETACHED_HEAVY_TIME_STOP),
			Map.entry("TheWorldHeavyShoutAndImpactGameTests.frozenBoatHurtByHeavyPunchSoundsOnTimeResume",
					GameTestBatches.HELD_TIME_STOP_BOAT),
			Map.entry("VampirismEyeBeamTimeStopGameTests.shotFiredInStoppedTimeByAMovingOwnerExtendsBoundThenStopsDetached",
					GameTestBatches.HELD_TIME_STOP_EYE_BEAM),
			Map.entry("VampirismEyeBeamTimeStopGameTests.shotBegunBeforeTheStopKeepsExtendingBoundToItsMovingOwner",
					GameTestBatches.HELD_TIME_STOP_EYE_BEAM),
			Map.entry("VampirismEyeBeamTimeStopGameTests.shotThatRunsDryInStoppedTimeDetachesAfterThatTicksMove",
					GameTestBatches.HELD_TIME_STOP_EYE_BEAM),
			Map.entry("VampirismEyeBeamTimeStopGameTests.stoppedOwnersShotAndBoundBeamsWaitForTimeToResume",
					GameTestBatches.HELD_TIME_STOP_EYE_BEAM),
			Map.entry("TimeStopWorldGameTests.randomTicksWaitInStoppedTime", GameTestBatches.WORLD_RANDOM_TICKS),
			Map.entry("TimeStopWorldGameTests.timeStopRangeCostInLoadedWorld", GameTestBatches.WORLD_RANGE_COST),
			Map.entry("TimeStopWorldGameTests.wholeDimensionStopStartAndEndTicksWithRealMobs", GameTestBatches.WORLD_START_END_COST),
			Map.entry("TimeStopWorldGameTests.entityDataChangesWaitForTheFrozenViewer", GameTestBatches.WORLD_DIRTY_DATA),
			Map.entry("TimeStopWorldGameTests.aViewerGoneBeforeTheLastStopEndedLeavesNoDirtyIndex", GameTestBatches.WORLD_VIEWER_LEFT),
			Map.entry("TimeStopWorldGameTests.blockEventsWaitForResumeAndAMovingPistonSurvivesTheStop",
					GameTestBatches.WORLD_PISTONS),
			Map.entry("TimeStopWorldGameTests.aLeverInStoppedTimeChangesNothingUntilTimeResumes", GameTestBatches.WORLD_LEVER),
			Map.entry("TimeStopWorldGameTests.aButtonPressedInStoppedTimeStaysPressedItsFullTimeAfterIt",
					GameTestBatches.WORLD_BUTTON),
			Map.entry("TimeStopWorldGameTests.buildingInStoppedTimeShowsAndOnlyRedstoneWaits", GameTestBatches.WORLD_BUILDING),
			Map.entry("TimeStopWorldGameTests.everyEndOfAStopDrainsWhatItHeld", GameTestBatches.WORLD_ENDS),
			Map.entry("TimeStopMovementAuthorityGameTests.returningOwnedGrantReachesEveryTracker", GameTestBatches.WORLD_MOVEMENT_GRANTS),
			Map.entry("TimeStopWorldGameTests.aDistantStopDoesNotHoldTheReleasedCircuit", GameTestBatches.WORLD_QUEUE + "_disjoint"),
			Map.entry("TimeStopWorldGameTests.scheduledTicksKeepTheirOrderAcrossAStop", GameTestBatches.WORLD_QUEUE + "_order"),
			Map.entry("TimeStopWorldGameTests.stillFieldAndCombatStopShareOneLocalDeadline", GameTestBatches.WORLD_QUEUE + "_still"),
			Map.entry("TimeStopWorldGameTests.aFluidKeepsFractionalTimeThroughOverlappingStops", GameTestBatches.WORLD_QUEUE + "_fraction"),
			Map.entry("TimeStopWorldGameTests.aStoppedChunkKeepsItsWorkOnReload", GameTestBatches.WORLD_QUEUE + "_reload"),
			Map.entry("TimeStopWorldGameTests.theHeldQueueKeepsOrderAndStaysStoppedPast4096",
					GameTestBatches.WORLD_QUEUE),
			Map.entry("GameTestTimeStopsGameTests.aStopHeldWithNoUserLastsUntilReleased",
					GameTestBatches.HELD_TIME_STOP_NO_USER),
			Map.entry("WorldHistoryRuleGameTests.whatAStopThatGoesOnHoldsIsLeftAndALaterStopEnds",
					GameTestBatches.HELD_TIME_STOP_WORLD_HISTORY),
			Map.entry("WorldHistoryRuleGameTests.whoKeepsAStopUpIsLeftAndWhatReturnsIntoItIsFrozen",
					GameTestBatches.KEPT_UP_TIME_STOP_WORLD_HISTORY),
			Map.entry("CreatureTurningGameTests.whoTurnedInATimeStopThatGoesOnIsNotThereTwice",
					GameTestBatches.HELD_TIME_STOP_TURNING),
			Map.entry("AreaBooksGameTests.whatCameOutOfBlocksInStoppedTimeDoesNotStayBesideThem",
					GameTestBatches.HELD_TIME_STOP_AREA_HISTORY),
			Map.entry("SoulRespawnGameTests.aSoulThatWaitsForTimeToResumeHoldsItsPlayerToo",
					GameTestBatches.TIME_STOP_SOUL_RESPAWN),
			Map.entry("NaturalFloraGameTests.nothingSpreadsUnlessTimeRunsFaster",
					GameTestBatches.TIME_STOP_NATURAL_FLORA),
			Map.entry("ArmsModeGameTests.aTimeStopThatNeedsNoStandStartsWithAnArmOut",
					GameTestBatches.TIME_STOP_ARMS_MODE),
			Map.entry("TimeStopVehicleGameTests.aMovingCartWaitsForTimeToResumeWhenItsRiderGetsOff",
					GameTestBatches.TIME_STOP_MOVING_CART),
			Map.entry("FateLedgerGameTests.aFrozenSubjectsNodeWaitsForHisRelease",
					GameTestBatches.HELD_TIME_STOP_FATE_LEDGER),
			Map.entry("FateCapGameTests.aTimeStopHoldingHimKeepsTheCapPastItsEnd",
					GameTestBatches.HELD_TIME_STOP_FATE_WINDOW),
			Map.entry("FateRereviewGameTests.aTimeStopHoldingHimPausesTheDodgeWindow",
					GameTestBatches.HELD_TIME_STOP_FATE_DODGE),
			Map.entry("FateSameHitGameTests.aHitOfASubjectWhomATimeStopHoldsWaitsWholeAndComesDueWholeAtHisRelease",
					GameTestBatches.HELD_TIME_STOP_FATE_HIT));
	// An ISOLATED test removes its held stop when it fails or times out too: a GameTestListener on its test info.
	private static final String CLEANS_UP_ON_FAILURE = "testInfo.addListener(";
	// Detector self-check for the held stops: one that is held in place, one that is moved far away.
	private static final String MUST_HOLD_IN_PLACE = "TheWorldHeavyShoutAndImpactGameTests.frozenBoatHurtByHeavyPunchSoundsOnTimeResume";
	private static final String MUST_MOVE_AWAY = "TimeStopLowStaminaGameTests.lowStaminaTimeStopStartsEmptiesTheBarAndEndsOnItsFirstTick";
	// The start of an absolute stop drops the held and queued inputs of every entity it holds (GameTestBatches
	// .ABSOLUTE_TIME_STOP). A flag a helper passes on as its own parameter is followed to the argument of each call; false
	// is not absolute, any other expression may be, and so is a policy whose absolute() returns true.
	private static final Pattern WITH_ABSOLUTE = Pattern.compile("\\.\\s*withAbsolute\\s*\\(");
	private static final String ABSOLUTE_POLICY = "booleanabsolute(){returntrue;}";
	private static final Pattern POLICY_FIELD =
			Pattern.compile("([\\w$]+)\\s*=\\s*new\\s+TimeStopBehaviorPolicy\\s*\\(\\s*\\)\\s*\\{");
	// Tests that put their absolute stop far from every test cell, so they stay in the shared batch.
	private static final Map<String, String> FAR_ABSOLUTE = Map.of(
			"AbsoluteTimeStopGameTests.nestedOrdinaryStopCountsAndCharges", "an off-grid cell",
			"TimeStopSuspensionGameTests.retryableSwiftVetoKeepsTheOriginalHold", "the off-grid Swift destination",
			"WorldEffectsGameTests.worldEffectStopListsOnlyOrdinaryStops", "FAR_AWAY");
	// Detector self-check: a literal flag, a flag passed down two helpers, a policy, a flag of a loop, a flag passed down
	// overloads; and the same helpers called with false.
	private static final List<String> MUST_BE_ABSOLUTE = List.of(
			"AbsoluteStopInputGameTests.absoluteStopRejectsStandControlPackets",
			"AbsoluteTimeStopGameTests.absoluteStopDiscardsHeldAndBufferedInputs",
			"AbsoluteTimeStopGameTests.absolutePolicyFlagRoundTripsToClient",
			"StandMovesInStoppedTimeGameTests.aHeldUsersStandKeepsItsAbilitiesWhileItMovesInTheStop",
			"StandMovesInStoppedTimeGameTests.anAbsoluteStopHoldsTheUserOfAStandItLeavesFree",
			"TimeStopTargetReleaseGameTests.standTargetReleaseRespectsOwnCasterOwnedAndAbsoluteStops");
	private static final List<String> MUST_NOT_BE_ABSOLUTE = List.of(
			"AbsoluteTimeStopGameTests.ordinaryStopKeepsLegacyMovement",
			"StandMovesInStoppedTimeGameTests.aHeldUsersQueuedPressGoesOffThroughAStandThatMovesInTheStop",
			"StandMovesInStoppedTimeGameTests.aRewindLeavesTheStopOfAUserItDoesNotReach",
			"TimeStopTargetReleaseGameTests.standTargetReleaseReachesSelfAndTrackersUntilTheSegmentEnds");
	private static final Pattern DECLARATION = Pattern.compile(
			"([\\w$]+(?:<[^;{}()]*>)?(?:\\[\\])*)\\s+([\\w$]+)\\s*\\(([^;{}]*?)\\)\\s*(?:throws\\s+[\\w.$,\\s]+)?\\{");
	private static final Set<String> NOT_A_TYPE = Set.of("new", "return", "throw", "else", "case", "yield", "assert");
	private static final Set<String> NOT_A_NAME = Set.of("if", "for", "while", "switch", "catch", "synchronized", "try",
			"do");

	private GameTestBatchSourcePinGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void everyTimeStopTestCarriesTimeStopBatch(GameTestHelper helper) {
		List<String> problems = problems();
		helper.assertTrue(problems.isEmpty(), String.join("; ", problems));
		helper.succeed();
	}

	/** Empty when the detector still works and every time-stop starter carries its exact required stopped batch. */
	static List<String> problems() {
		List<String> problems = new ArrayList<>();
		Path dir = sourceDir();
		if (dir == null) {
			problems.add("could not find " + SOURCE_DIR + " above " + Path.of("").toAbsolutePath());
			return problems;
		}
		Sources sources;
		try {
			sources = read(dir);
		}
		catch (IOException exception) {
			problems.add("could not read the gametest sources in " + dir + ": " + exception);
			return problems;
		}
		Map<String, Set<String>> starting = startingMethods(sources);
		Map<String, Set<String>> deferring = reaching(sources.bodies(), (file, body) -> DEFERS.stream().anyMatch(body::contains));
		Map<String, Set<String>> movingAway = reaching(sources.bodies(), (file, body) -> body.contains(MOVES_AWAY));
		for (String anchor : MUST_START) {
			if (!marks(starting, anchor)) {
				problems.add("the time-stop detector lost " + anchor);
			}
		}
		for (String anchor : MUST_NOT_START) {
			if (marks(starting, anchor)) {
				problems.add("the time-stop detector wrongly marks " + anchor);
			}
		}
		if (!marks(deferring, MUST_HOLD_IN_PLACE) || marks(movingAway, MUST_HOLD_IN_PLACE)) {
			problems.add("the held-stop detector lost " + MUST_HOLD_IN_PLACE);
		}
		if (!marks(deferring, MUST_MOVE_AWAY) || !marks(movingAway, MUST_MOVE_AWAY)) {
			problems.add("the moved-stop detector lost " + MUST_MOVE_AWAY);
		}
		Map<String, Set<String>> cleaningUp = reaching(sources.bodies(), (file, body) -> body.contains(CLEANS_UP_ON_FAILURE));
		List<String> noCleanup = new ArrayList<>();
		for (String isolated : ISOLATED.keySet()) {
			if (!marks(starting, isolated)) {
				problems.add("the time-stop detector lost the isolated " + isolated);
			}
			if (!marks(cleaningUp, isolated)) {
				noCleanup.add(isolated);
			}
		}
		if (!noCleanup.isEmpty()) {
			problems.add("these gametests hold a time stop over their cells and register no GameTestListener to remove it"
					+ " when they fail or time out, so it freezes the next batch: " + noCleanup);
		}
		Map<String, Set<String>> absolute = absoluteMethods(sources);
		for (String anchor : MUST_BE_ABSOLUTE) {
			if (!marks(absolute, anchor)) {
				problems.add("the absolute-stop detector lost " + anchor);
			}
		}
		for (String anchor : MUST_NOT_BE_ABSOLUTE) {
			if (marks(absolute, anchor)) {
				problems.add("the absolute-stop detector wrongly marks " + anchor);
			}
		}
		for (String far : FAR_ABSOLUTE.keySet()) {
			if (!marks(absolute, far) || !marks(movingAway, far)) {
				problems.add("FAR_ABSOLUTE lists " + far + ", which no longer moves an absolute stop away to "
						+ FAR_ABSOLUTE.get(far));
			}
		}
		ClassLoader loader = GameTestBatchSourcePinGameTests.class.getClassLoader();
		List<String> wrongBatch = new ArrayList<>();
		List<String> heldInShared = new ArrayList<>();
		List<String> sharedIsolated = new ArrayList<>();
		List<String> notAbsolute = new ArrayList<>();
		int tests = 0;
		for (String file : sources.bodies().keySet()) {
			Class<?> type;
			try {
				type = Class.forName(PACKAGE + "." + file, false, loader);
			}
			catch (ClassNotFoundException exception) {
				continue; // a helper-only file named unlike its classes
			}
			for (Method method : type.getDeclaredMethods()) {
				GameTest test = method.getAnnotation(GameTest.class);
				if (test == null) {
					continue;
				}
				String name = file + "." + method.getName();
				if (ISOLATED.containsValue(test.batch()) && !test.batch().equals(ISOLATED.get(name))) {
					sharedIsolated.add(name + " (batch " + test.batch() + ")");
				}
				boolean putsAbsolute = marks(absolute, name) && !FAR_ABSOLUTE.containsKey(name);
				if (test.batch().equals(GameTestBatches.ABSOLUTE_TIME_STOP) && !putsAbsolute) {
					notAbsolute.add(name);
				}
				if (!marks(starting, name) && !putsAbsolute) {
					continue;
				}
				tests++;
				String requiredBatch = ISOLATED.getOrDefault(name,
						putsAbsolute ? GameTestBatches.ABSOLUTE_TIME_STOP : GameTestBatches.TIME_STOP);
				if (!requiredBatch.equals(test.batch())) {
					wrongBatch.add(name + " (batch " + test.batch() + ", required " + requiredBatch + ")");
				}
				if (!ISOLATED.containsKey(name) && marks(deferring, name) && !marks(movingAway, name)) {
					heldInShared.add(name);
				}
			}
		}
		if (tests < MUST_START.size()) {
			problems.add("only " + tests + " time-stop gametests were found");
		}
		if (!wrongBatch.isEmpty()) {
			problems.add("these gametests start a time stop outside their exact required stopped batch: " + wrongBatch);
		}
		if (!heldInShared.isEmpty()) {
			problems.add("these gametests go on in later ticks with a stop they do not move away, in the shared time stop"
					+ " batch where it freezes their neighbours: " + heldInShared);
		}
		if (!sharedIsolated.isEmpty()) {
			problems.add("these gametests share an isolated time stop batch: " + sharedIsolated);
		}
		if (!notAbsolute.isEmpty()) {
			problems.add("these gametests run in the absolute time stop batch, where an absolute stop may drop their inputs,"
					+ " but put no absolute stop over their own cells: " + notAbsolute);
		}
		return problems;
	}

	// The gametest server runs in <project>/build/run-gametest-core.
	private static Path sourceDir() {
		for (Path at = Path.of("").toAbsolutePath(); at != null; at = at.getParent()) {
			Path dir = at.resolve(SOURCE_DIR);
			if (Files.isRegularFile(dir.resolve("GameTestBatches.java"))) {
				return dir;
			}
		}
		return null;
	}

	private static boolean marks(Map<String, Set<String>> marked, String classAndMethod) {
		int dot = classAndMethod.indexOf('.');
		Set<String> names = marked.get(classAndMethod.substring(0, dot));
		return names != null && names.contains(classAndMethod.substring(dot + 1));
	}

	/**
	 * File (class) name -> method name -> body; the files that import TimeStopState.Instance; file name -> its declarations,
	 * overloads apart; file name -> its fields that hold a policy whose absolute() returns true.
	 */
	record Sources(Map<String, Map<String, String>> bodies, Set<String> importsInstance,
			Map<String, List<Declaration>> declarations, Map<String, Set<String>> absolutePolicies) {}

	/** A method or constructor: its return type (or modifier), its parameter types and names, its body. */
	record Declaration(String name, String returnType, List<String> paramTypes, List<String> paramNames, String body) {}

	/** File (class) name -> names of its methods that start a time stop. */
	static Map<String, Set<String>> startingMethods(Path dir) throws IOException {
		return startingMethods(read(dir));
	}

	static Map<String, Set<String>> startingMethods(Sources sources) {
		return reaching(sources.bodies(), (file, body) -> STARTS.stream().anyMatch(body::contains)
				|| sources.importsInstance().contains(file) && body.contains("newInstance("));
	}

	static Sources read(Path dir) throws IOException {
		Map<String, Map<String, String>> bodies = new TreeMap<>();
		Set<String> importsInstance = new TreeSet<>();
		Map<String, List<Declaration>> declarations = new TreeMap<>();
		Map<String, Set<String>> absolutePolicies = new TreeMap<>();
		List<Path> files;
		try (Stream<Path> list = Files.list(dir)) {
			files = list.filter(path -> path.getFileName().toString().endsWith(".java")).sorted().toList();
		}
		for (Path path : files) {
			String name = path.getFileName().toString();
			name = name.substring(0, name.length() - ".java".length());
			if (name.equals(GameTestBatchSourcePinGameTests.class.getSimpleName())) {
				continue; // its own token strings
			}
			String source = stripComments(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
			if (compact(source).contains(INSTANCE_IMPORT)) {
				importsInstance.add(name);
			}
			Map<String, String> methods = new TreeMap<>();
			List<Declaration> declared = new ArrayList<>();
			Matcher matcher = DECLARATION.matcher(source);
			while (matcher.find()) {
				if (NOT_A_TYPE.contains(matcher.group(1)) || NOT_A_NAME.contains(matcher.group(2))) {
					continue;
				}
				int open = matcher.end() - 1;
				String body = source.substring(open, bodyEnd(source, open));
				// overloads share one entry
				methods.merge(matcher.group(2), body, String::concat);
				List<String> types = new ArrayList<>();
				List<String> names = new ArrayList<>();
				for (String parameter : split(matcher.group(3), "<([")) {
					String plain = parameter.replaceAll("@[\\w.$]+", " ").replaceAll("\\bfinal\\b", " ").strip();
					int last = plain.lastIndexOf(' ');
					if (last > 0) {
						types.add(compact(plain.substring(0, last)));
						names.add(plain.substring(last + 1));
					}
				}
				declared.add(new Declaration(matcher.group(2), matcher.group(1), types, names, body));
			}
			bodies.put(name, methods);
			declarations.put(name, declared);
			Matcher policy = POLICY_FIELD.matcher(source);
			while (policy.find()) {
				int open = policy.end() - 1;
				if (compact(source.substring(open, bodyEnd(source, open))).contains(ABSOLUTE_POLICY)) {
					absolutePolicies.computeIfAbsent(name, key -> new TreeSet<>()).add(policy.group(1));
				}
			}
		}
		return new Sources(bodies, importsInstance, declarations, absolutePolicies);
	}

	/**
	 * File (class) name -> names of its methods (any overload) that may put an absolute stop: one that passes withAbsolute
	 * anything but false, names an absolute policy, or calls a method that does, or that passes such a method's flag
	 * anything but false. A method that passes its own parameter on as the flag is absolute where it is called so.
	 */
	static Map<String, Set<String>> absoluteMethods(Sources sources) {
		Map<String, List<Declaration>> files = sources.declarations();
		Map<Declaration, AbsoluteFlag> flags = new IdentityHashMap<>();
		files.values().forEach(declared -> declared.forEach(declaration -> flags.put(declaration, new AbsoluteFlag())));
		boolean changed = true;
		while (changed) {
			changed = false;
			for (Map.Entry<String, List<Declaration>> file : files.entrySet()) {
				Set<String> policies = sources.absolutePolicies().getOrDefault(file.getKey(), Set.of());
				for (Declaration declaration : file.getValue()) {
					AbsoluteFlag flag = flags.get(declaration);
					if (flag.always) {
						continue;
					}
					int passedOn = flag.fromParams.size();
					flag.always = putsAbsolute(file.getKey(), declaration, files, flags, policies, flag.fromParams);
					changed |= flag.always || flag.fromParams.size() != passedOn;
				}
			}
		}
		Map<String, Set<String>> marked = new TreeMap<>();
		files.forEach((file, declared) -> declared.stream().filter(declaration -> flags.get(declaration).any())
				.forEach(declaration -> marked.computeIfAbsent(file, key -> new TreeSet<>()).add(declaration.name())));
		return marked;
	}

	/** Whether a declaration may put an absolute stop whatever its arguments, and which parameters pass the flag on. */
	private static final class AbsoluteFlag {
		private boolean always;
		private final Set<Integer> fromParams = new TreeSet<>();

		private boolean any() {
			return always || !fromParams.isEmpty();
		}
	}

	// True when the declaration may put an absolute stop whatever its arguments; adds the parameters it passes on as one.
	private static boolean putsAbsolute(String file, Declaration declaration, Map<String, List<Declaration>> files,
			Map<Declaration, AbsoluteFlag> flags, Set<String> policies, Set<Integer> fromParams) {
		String body = declaration.body();
		String compactBody = compact(body);
		if (compactBody.contains(ABSOLUTE_POLICY)) {
			return true;
		}
		for (String policy : policies) {
			if (Pattern.compile("(?<![\\w$])" + Pattern.quote(policy) + "(?![\\w$])").matcher(body).find()) {
				return true;
			}
		}
		Matcher with = WITH_ABSOLUTE.matcher(body);
		while (with.find()) {
			List<String> arguments = arguments(body, with.end() - 1);
			if (arguments.size() != 1 || passesAbsolute(arguments.get(0), declaration, fromParams)) {
				return true;
			}
		}
		for (Map.Entry<String, List<Declaration>> callee : files.entrySet()) {
			boolean sameFile = callee.getKey().equals(file);
			if (!sameFile && !body.contains(callee.getKey())) {
				continue;
			}
			String qualifier = sameFile ? "" : Pattern.quote(callee.getKey()) + "\\s*\\.\\s*";
			Set<String> flagged = new TreeSet<>();
			for (Declaration target : callee.getValue()) {
				if (flags.get(target).any()) {
					flagged.add(target.name());
				}
			}
			for (String name : flagged) {
				if (!body.contains(name)) {
					continue;
				}
				List<Declaration> named = callee.getValue().stream().filter(target -> target.name().equals(name)).toList();
				Matcher call = Pattern.compile("(?<![\\w$])" + qualifier + Pattern.quote(name) + "\\s*\\(").matcher(body);
				while (call.find()) {
					List<String> arguments = arguments(body, call.end() - 1);
					for (Declaration target : overloads(named, arguments, callee.getValue())) {
						AbsoluteFlag flag = flags.get(target);
						if (flag.always) {
							return true;
						}
						for (int index : flag.fromParams) {
							if (passesAbsolute(arguments.get(index), declaration, fromParams)) {
								return true;
							}
						}
					}
				}
			}
		}
		return false;
	}

	// An argument given as the absolute flag: false is none, a parameter of the caller passes the caller's flag on, any
	// other expression may be true.
	private static boolean passesAbsolute(String argument, Declaration caller, Set<Integer> fromParams) {
		if (argument.equals("false")) {
			return false;
		}
		int parameter = caller.paramNames().indexOf(argument);
		if (parameter >= 0) {
			fromParams.add(parameter);
			return false;
		}
		return true;
	}

	// The overloads a call may reach: those of its arity that its literals and its own helpers' results fit, or every one
	// of its arity when none fits. A call of another arity is another class's method of the same name.
	private static List<Declaration> overloads(List<Declaration> named, List<String> arguments, List<Declaration> declared) {
		List<Declaration> arity = named.stream().filter(target -> target.paramNames().size() == arguments.size()).toList();
		List<Declaration> fitting = arity.stream().filter(target -> fits(target, arguments, declared)).toList();
		return fitting.isEmpty() ? arity : fitting;
	}

	private static boolean fits(Declaration target, List<String> arguments, List<Declaration> declared) {
		for (int index = 0; index < arguments.size(); index++) {
			boolean flag = isBoolean(target.paramTypes().get(index));
			String argument = arguments.get(index);
			if (argument.equals("true") || argument.equals("false") ? !flag : flag && plainlyNotBoolean(argument, declared)) {
				return false;
			}
		}
		return true;
	}

	private static boolean isBoolean(String type) {
		return type.equals("boolean") || type.equals("Boolean");
	}

	// A number, text, null, a new object, or a call of an own helper that returns no boolean.
	private static boolean plainlyNotBoolean(String argument, List<Declaration> declared) {
		if (argument.matches("-?\\.?\\d[\\w.]*|\"[\\s\\S]*|'[\\s\\S]*|null|new\\s[\\s\\S]*")) {
			return true;
		}
		if (!argument.endsWith(")")) {
			return false;
		}
		int depth = 0;
		int open = argument.length() - 1;
		for (; open >= 0; open--) {
			char c = argument.charAt(open);
			depth += c == ')' ? 1 : c == '(' ? -1 : 0;
			if (depth == 0) {
				break;
			}
		}
		Matcher name = Pattern.compile("([\\w$]+)\\s*$").matcher(argument.substring(0, Math.max(open, 0)));
		if (!name.find()) {
			return false;
		}
		List<Declaration> named = declared.stream().filter(target -> target.name().equals(name.group(1))).toList();
		return !named.isEmpty() && named.stream().noneMatch(target -> isBoolean(target.returnType()));
	}

	// The stripped arguments of the call whose parenthesis opens at open.
	private static List<String> arguments(String source, int open) {
		int end = bodyEnd(source.replace('(', '{').replace(')', '}'), open);
		List<String> arguments = split(source.substring(open + 1, Math.max(open + 1, end - 1)), "([{");
		return arguments.size() == 1 && arguments.get(0).isEmpty() ? List.of() : arguments;
	}

	// Splits at the commas outside the given brackets and outside literals; each part stripped.
	private static List<String> split(String text, String brackets) {
		List<String> parts = new ArrayList<>();
		int depth = 0;
		int start = 0;
		for (int at = 0; at < text.length(); at++) {
			char c = text.charAt(at);
			if (c == '"' || c == '\'') {
				at = literalEnd(text, at) - 1;
			}
			else if (brackets.indexOf(c) >= 0) {
				depth++;
			}
			else if (c == ')' || c == ']' || c == '}' || c == '>' && brackets.indexOf('<') >= 0) {
				depth--;
			}
			else if (c == ',' && depth == 0) {
				parts.add(text.substring(start, at).strip());
				start = at + 1;
			}
		}
		parts.add(text.substring(start).strip());
		return parts;
	}

	/** File (class) name -> names of its methods whose compact body passes direct, or that call such a method. */
	static Map<String, Set<String>> reaching(Map<String, Map<String, String>> bodies, BiPredicate<String, String> direct) {
		Map<String, Set<String>> marked = new TreeMap<>();
		for (Map.Entry<String, Map<String, String>> file : bodies.entrySet()) {
			for (Map.Entry<String, String> method : file.getValue().entrySet()) {
				if (direct.test(file.getKey(), compact(method.getValue()))) {
					marked.computeIfAbsent(file.getKey(), key -> new TreeSet<>()).add(method.getKey());
				}
			}
		}
		// A method that calls a marked helper is marked too.
		boolean changed = true;
		while (changed) {
			changed = false;
			for (Map.Entry<String, Map<String, String>> file : bodies.entrySet()) {
				for (Map.Entry<String, String> method : file.getValue().entrySet()) {
					Set<String> own = marked.get(file.getKey());
					if (own != null && own.contains(method.getKey())) {
						continue;
					}
					if (callsMarkedHelper(file.getKey(), method.getValue(), marked)) {
						marked.computeIfAbsent(file.getKey(), key -> new TreeSet<>()).add(method.getKey());
						changed = true;
					}
				}
			}
		}
		return marked;
	}

	private static boolean callsMarkedHelper(String file, String body, Map<String, Set<String>> marked) {
		for (Map.Entry<String, Set<String>> other : marked.entrySet()) {
			boolean sameFile = other.getKey().equals(file);
			if (!sameFile && !body.contains(other.getKey())) {
				continue;
			}
			String qualifier = sameFile ? "" : Pattern.quote(other.getKey()) + "\\s*\\.\\s*";
			for (String helperName : other.getValue()) {
				if (body.contains(helperName) && Pattern.compile(
						"(?<![\\w$])" + qualifier + Pattern.quote(helperName) + "\\s*\\(").matcher(body).find()) {
					return true;
				}
			}
		}
		return false;
	}

	// Index just past the brace that closes the one at open; string and char literals are skipped.
	private static int bodyEnd(String source, int open) {
		int depth = 0;
		for (int at = open; at < source.length(); at++) {
			char c = source.charAt(at);
			if (c == '"' || c == '\'') {
				at = literalEnd(source, at) - 1;
			}
			else if (c == '{') {
				depth++;
			}
			else if (c == '}' && --depth == 0) {
				return at + 1;
			}
		}
		return source.length();
	}

	// Index just past the string, text block or char literal that starts at from.
	private static int literalEnd(String source, int from) {
		if (source.startsWith("\"\"\"", from)) {
			int close = source.indexOf("\"\"\"", from + 3);
			return close < 0 ? source.length() : close + 3;
		}
		char quote = source.charAt(from);
		int at = from + 1;
		while (at < source.length() && source.charAt(at) != quote) {
			at += source.charAt(at) == '\\' ? 2 : 1;
		}
		return Math.min(at + 1, source.length());
	}

	// Blanks comments (keeping line breaks) and keeps literals.
	private static String stripComments(String source) {
		StringBuilder out = new StringBuilder(source.length());
		int at = 0;
		while (at < source.length()) {
			char c = source.charAt(at);
			int end;
			if (c == '"' || c == '\'') {
				end = literalEnd(source, at);
				out.append(source, at, end);
			}
			else if (source.startsWith("//", at)) {
				end = source.indexOf('\n', at);
				end = end < 0 ? source.length() : end;
				out.append(" ".repeat(end - at));
			}
			else if (source.startsWith("/*", at)) {
				end = source.indexOf("*/", at + 2);
				end = end < 0 ? source.length() : end + 2;
				out.append(source.substring(at, end).replaceAll("[^\\n]", " "));
			}
			else {
				end = at + 1;
				out.append(c);
			}
			at = end;
		}
		return out.toString();
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}
}
