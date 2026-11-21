package rotp.core.gametest;

import java.util.concurrent.atomic.AtomicBoolean;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandCooldownServerTailGameTests {
	private static final String SLOW = "jojo_ripples.gametest.cooldown_tail_slow";
	private static final String FAST = "jojo_ripples.gametest.cooldown_tail_fast";
	private static final AtomicBoolean RATES_REGISTERED = new AtomicBoolean();
	private static final int BASE_TICKS = 37;

	private StandCooldownServerTailGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 150)
	public static void surchargeAddsOrdinaryServerTicksAfterTheBase(GameTestHelper helper) {
		registerRates();
		StandPower slow = power(helper, SLOW);
		StandPower fast = power(helper, FAST);
		for (StandPower power : new StandPower[] { slow, fast }) {
			power.restoreAbilityCooldown("base", BASE_TICKS);
			power.restoreAbilityCooldownWithServerTail("once", BASE_TICKS, 30);
			power.restoreAbilityCooldownWithServerTail("twice", BASE_TICKS, 60);
		}
		checkCooldowns(helper, slow, 0.5F, 0);
		checkCooldowns(helper, fast, 2.0F, 0);
		tickCooldowns(helper, slow, fast, helper.getLevel().getGameTime());
	}

	private static void tickCooldowns(GameTestHelper helper, StandPower slow, StandPower fast, long started) {
		helper.runAfterDelay(1, () -> {
			int elapsed = (int) (helper.getLevel().getGameTime() - started);
			// The mock players are detached, so advance each power exactly once per level tick.
			slow.tick();
			fast.tick();
			checkCooldowns(helper, slow, 0.5F, elapsed);
			checkCooldowns(helper, fast, 2.0F, elapsed);
			if (elapsed >= 134) {
				helper.succeed();
			}
			else {
				tickCooldowns(helper, slow, fast, started);
			}
		});
	}

	private static void checkCooldowns(GameTestHelper helper, StandPower power, float rate, int elapsed) {
		int baseLeft = Math.max(BASE_TICKS - (int) (elapsed * rate), 0);
		int ticksAfterBase = Math.max(elapsed - (int) Math.ceil(BASE_TICKS / rate), 0);
		checkCooldown(helper, power, "base", baseLeft, BASE_TICKS, rate, elapsed);
		checkCooldown(helper, power, "once", baseLeft + Math.max(30 - ticksAfterBase, 0), BASE_TICKS + 30,
				rate, elapsed);
		checkCooldown(helper, power, "twice", baseLeft + Math.max(60 - ticksAfterBase, 0), BASE_TICKS + 60,
				rate, elapsed);
	}

	private static void checkCooldown(GameTestHelper helper, StandPower power, String ability, int expected, int total,
			float rate, int elapsed) {
		int actual = power.getAbilityCooldown(ability);
		helper.assertTrue(actual == expected,
				ability + " at rate " + rate + " after " + elapsed + " ticks: expected " + expected + ", got " + actual);
		helper.assertTrue(power.isAbilityOnCooldown(ability) == (expected > 0)
				&& power.getAbilityCooldownTotal(ability) == (expected > 0 ? total : 0),
				ability + " admission or total disagreed with the remaining cooldown at rate " + rate);
	}

	@GameTest(template = "empty")
	public static void aSavedCooldownKeepsItsClockAndOrdinaryReplacementClearsTheTail(GameTestHelper helper) {
		registerRates();
		StandPower original = power(helper, FAST);
		original.restoreAbilityCooldownWithServerTail("tail", 1, 30);
		original.tick();
		CompoundTag saved = original.serializeNBT(helper.getLevel().registryAccess());
		CompoundTag entries = saved.getCompound("AbilityCooldowns");
		entries.putInt("legacy", 10);
		entries.putIntArray("ordinary", new int[] { 10, 20 });
		StandPower loaded = power(helper, FAST);
		loaded.deserializeNBT(helper.getLevel().registryAccess(), saved);
		checkCooldown(helper, loaded, "tail", 30, 31, 2.0F, 0);
		loaded.tick();
		checkCooldown(helper, loaded, "tail", 29, 31, 2.0F, 1);
		checkCooldown(helper, loaded, "legacy", 8, 10, 2.0F, 1);
		checkCooldown(helper, loaded, "ordinary", 8, 20, 2.0F, 1);

		loaded.restoreAbilityCooldown("tail", 10, 20);
		loaded.tick();
		checkCooldown(helper, loaded, "tail", 8, 20, 2.0F, 2);
		loaded.resetAbilityCooldowns();
		checkCooldown(helper, loaded, "tail", 0, 20, 2.0F, 2);
		helper.succeed();
	}

	private static StandPower power(GameTestHelper helper, String tag) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		player.addTag(tag);
		return PowerClass.STAND.attachGet(player);
	}

	private static void registerRates() {
		if (RATES_REGISTERED.compareAndSet(false, true)) {
			EntityTimeRates.register(JojoMod.resLoc("gametest_cooldown_tail_rate"), (entity, channel) -> {
				if (channel != EntityTimeRates.Channel.STAND_ACTIONS) {
					return EntityTimeRates.NO_RATE;
				}
				return entity.getTags().contains(SLOW) ? 0.5F : entity.getTags().contains(FAST) ? 2.0F : EntityTimeRates.NO_RATE;
			});
		}
	}
}
