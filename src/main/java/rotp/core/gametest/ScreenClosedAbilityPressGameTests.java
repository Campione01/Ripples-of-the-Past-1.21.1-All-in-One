package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.client.input.controlscheme.ScreenHeldAbilities;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R773, the coordinator's report from the H1 acceptance (lane C): after TWOH's Truth Page closed, the first X did nothing,
 * a hold of it too, and only the next press cast. An open screen marks every ability inactive, and the marks stayed in the
 * per-tick cache of the powers' abilities until their next tick: a press in that moment (the page closed by Escape and X
 * pressed in the same tick, seen in a debug client) resolved no ability. The client now computes the states again as soon
 * as it sees the screen gone, before the press resolves; the key that closes the screen still never reaches an ability,
 * as its press comes while the screen is open. The client's wiring is read from the class files.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScreenClosedAbilityPressGameTests {
	private static final String INPUT = "rotp/core/client/input/InputHandler";
	private static final String CACHE = "rotp/core/client/ClientPowerCache";
	private static final String RULE = "rotp/core/client/input/controlscheme/ScreenHeldAbilities";
	private static final String POWER = "rotp/core/powersystem/Power";
	private static final String REFRESH = "refreshAbilityStatesIfScreenLetGo";

	private ScreenClosedAbilityPressGameTests() {}

	@GameTest(template = "empty", batch = "screen_closed_ability_press", timeoutTicks = 20)
	public static void aPressRightAfterAScreenClosesMeetsFreshAbilityStates(GameTestHelper helper) {
		helper.assertTrue(ScreenHeldAbilities.mustRecompute(true, false),
				"The abilities' states are not computed again when the screen that held them closes");
		helper.assertTrue(!ScreenHeldAbilities.mustRecompute(false, false) && !ScreenHeldAbilities.mustRecompute(false, true)
				&& !ScreenHeldAbilities.mustRecompute(true, true), "The states are computed again with no screen let go");

		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
		try {
			StandPower power = PowerClass.STAND.attachGet(player);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.THE_WORLD.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give The World");
			String name = power.updateAvailableMoves()._inMoveset.keySet().iterator().next();
			// a state computed earlier in the tick, as the screen's "inactive" marks were
			ConditionCheck stale = ConditionCheck.createNegative("computed while a screen held the abilities");
			power.updateAvailableMoves()._inMoveset.get(name).conditionCheck = stale;
			helper.assertTrue(power.updateAvailableMoves()._inMoveset.get(name).conditionCheck == stale,
					"Setup: the abilities are no longer cached for the tick, which is what kept the screen's marks");
			AbilityConditionCheck fresh = power.recomputeAvailableMoves()._inMoveset.get(name);
			helper.assertTrue(fresh != null && fresh.conditionCheck != stale,
					"Power.recomputeAvailableMoves returns the states cached earlier in the tick, not computed now");
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(player);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "screen_closed_ability_press", timeoutTicks = 20)
	public static void theClientRefreshesTheStatesBeforeAPressResolves(GameTestHelper helper) {
		MethodNode input = method(INPUT, "input", "(Lrotp/core/client/input/controlscheme/ClientKey;IIZ)Z");
		int queued = indexOf(input, INPUT, "shouldQueueInput");
		int refreshed = indexOf(input, INPUT, REFRESH);
		int resolved = indexOf(input, INPUT, "getActiveControlSchemeForInput");
		int extraRow = indexOf(input, "rotp/core/client/input/ExtraRowControls", "onPress");
		helper.assertTrue(refreshed >= 0 && refreshed < resolved && refreshed < extraRow,
				"A press resolves its ability before the client computes the states again after a screen closed");
		helper.assertTrue(queued >= 0 && queued < refreshed,
				"The states are refreshed before the open screen's own keys are held back, so the key closing it could act");
		helper.assertTrue(indexOf(method(INPUT, "onFrameUpdate", null), INPUT, REFRESH) >= 0,
				"The frame does not refresh the states once the screen is gone");
		MethodNode refresh = method(INPUT, REFRESH, "()V");
		helper.assertTrue(indexOf(refresh, RULE, "mustRecompute") >= 0 && indexOf(refresh, CACHE, "recomputeAvailableAbilities") >= 0
				&& indexOf(refresh, INPUT, "screenHoldsAbilities") >= 0, "The refresh does not follow ScreenHeldAbilities");
		MethodNode recompute = method(CACHE, "recomputeAvailableAbilities", "()V");
		helper.assertTrue(indexOf(recompute, POWER, "recomputeAvailableMoves") >= 0
				&& indexOf(recompute, "rotp/core/client/input/StandVanillaClickInput", "movesGiveWayToTheItem") >= 0,
				"ClientPowerCache.recomputeAvailableAbilities takes the tick's cache, or drops the item's own right click");
		helper.succeed();
	}

	private static MethodNode method(String type, String name, String descriptor) {
		ClassNode node = new ClassNode();
		try (InputStream in = ScreenClosedAbilityPressGameTests.class.getResourceAsStream("/" + type + ".class")) {
			if (in == null) {
				throw new IllegalStateException("Missing class file " + type);
			}
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + type, e);
		}
		List<MethodNode> found = node.methods.stream()
				.filter(candidate -> candidate.name.equals(name) && (descriptor == null || candidate.desc.equals(descriptor)))
				.toList();
		if (found.size() != 1) {
			throw new IllegalStateException(type + "." + name + descriptor + " found " + found.size() + " times");
		}
		return found.getFirst();
	}

	private static int indexOf(MethodNode method, String owner, String name) {
		AbstractInsnNode[] code = method.instructions.toArray();
		return Arrays.stream(code).filter(insn -> insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name))
				.findFirst().map(insn -> Arrays.asList(code).indexOf(insn)).orElse(-1);
	}
}
