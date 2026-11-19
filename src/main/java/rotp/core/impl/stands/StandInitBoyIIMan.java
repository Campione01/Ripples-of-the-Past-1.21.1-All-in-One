package rotp.core.impl.stands;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.impl.stands.boyiiman.BoyIIManStandType;
import rotp.core.impl.stands.boyiiman.BoyIIManStolenAbility;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.StandControlType;

import net.minecraft.resources.ResourceLocation;

/**
 * Boy II Man as the rotp_boyiiman add-on made it for players (MIT, Gocimenya and inkegg): a punch, a guard, the
 * Rock-Paper-Scissors challenge and its forced form, and three slots for the abilities it steals. The kid's
 * part-taking games (RockPaperScissorsGame) stay as they were.
 */
public class StandInitBoyIIMan {
	public static final float WIDTH = 0.7F;
	public static final float HEIGHT = 1.75F;

	@ApiStatus.Internal
	public static BoyIIManStandType create(ResourceLocation id) {
		BoyIIManStandType stand = new BoyIIManStandType(
				new StandStats.Builder()
				.power(12)
				.speed(12)
				.range(4, 8)
				.durability(12)
				.precision(8)
				.randomWeight(1)
				.build(),

				new MovesetBuilder()

				.addHumanoidStandStuff()

				.addAbility("punch", ModStandAbilities.PUNCH, punch -> punch.punchImpactSound(ModSoundEvents.BOY_II_MAN_PUNCH))
				.addAbility("guard", ModStandAbilities.GUARD)
				.addAbility("rps_challenge", ModStandAbilities.BIIM_CHALLENGE)
				.addAbility("rps_forced_challenge", ModStandAbilities.BIIM_FORCED_CHALLENGE)
				.addAbility(BoyIIManStolenAbility.FIRST, ModStandAbilities.BIIM_STOLEN_ABILITY)
				.addAbility(BoyIIManStolenAbility.SECOND, ModStandAbilities.BIIM_STOLEN_ABILITY)
				.addAbility(BoyIIManStolenAbility.THIRD, ModStandAbilities.BIIM_STOLEN_ABILITY)


				.makeControlScheme("hotbar")
					.bind("guard", InputMethod.HOLD, InputKey.RMB)
					.bind("punch", InputMethod.CLICK, InputKey.LMB)
					.makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
					.addToHotbar("rps_challenge", 0, InputMethod.CLICK)
					.addToHotbar("rps_forced_challenge", 0, InputMethod.CLICK)
					.addToHotbar(BoyIIManStolenAbility.FIRST, 0, InputMethod.CLICK)
					.addToHotbar(BoyIIManStolenAbility.SECOND, 0, InputMethod.CLICK)
					.addToHotbar(BoyIIManStolenAbility.THIRD, 0, InputMethod.CLICK)
				.finalizeControlScheme()


				.makeControlScheme("keybinds")
					.bind("guard", InputMethod.HOLD, InputKey.RMB)
					.bind("punch", InputMethod.CLICK, InputKey.LMB)
				.finalizeControlScheme()


				.addSkill(StandUnlockableSkill.startingAbility("punch"))
				.addSkill(StandUnlockableSkill.startingAbility("rps_challenge"))
				.addSkill(StandUnlockableSkill.startingAbility("rps_forced_challenge"))
				.addSkill(StandUnlockableSkill.startingAbility(BoyIIManStolenAbility.FIRST))
				.addSkill(StandUnlockableSkill.startingAbility(BoyIIManStolenAbility.SECOND))
				.addSkill(StandUnlockableSkill.startingAbility(BoyIIManStolenAbility.THIRD))
				.addHumanoidStandSkills()

				, id,
				StandControlType.CLOSE_RANGE_DIRECT,
				4, 8, true, true);
		return stand.<BoyIIManStandType>standDimensions(WIDTH, HEIGHT)
				.<BoyIIManStandType>summonShout(() -> ModSoundEvents.OYANAGI_BOY_II_MAN)
				.<BoyIIManStandType>summonSound(() -> ModSoundEvents.BOY_II_MAN_SUMMON)
				.unsummonSound(() -> ModSoundEvents.BOY_II_MAN_UNSUMMON);
	}
}
