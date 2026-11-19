package rotp.core.impl.stands;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.type.NoSummonStandType;

import net.minecraft.resources.ResourceLocation;

/**
 * Mr. President: the turtle Coco Jumbo's Stand, and with the rotp_mrpresident add-on's seven actions a player's
 * (GPL-3.0, Gocimenya and inkegg), with its cooldowns; the room is the turtle's room, kept under the player's UUID.
 */
public class StandInitMrPresident {
	public static final String ENTER_ROOM = "mr_president_enter_room";
	public static final String KIDNAP = "mr_president_kidnap";
	public static final String EMPTY_ROOM = "mr_president_empty_room";
	public static final String SHAKE_KEY = "mr_president_shake_key";
	public static final String RESTOCK = "mr_president_restock";
	public static final String TURTLE_FORM = "mr_president_turtle_form";
	public static final String KEY = "mr_president_key";

	@ApiStatus.Internal
	public static NoSummonStandType create(ResourceLocation id) {
		return new NoSummonStandType(
				new StandStats.Builder()
				.power(0)
				.speed(0)
				.range(0, 0)
				.durability(14)
				.precision(0)
				.build(),

				new MovesetBuilder()

				.addAbility(ENTER_ROOM, ModStandAbilities.MRP_ENTER_ROOM, ability -> ability.cooldown(20))
				.addAbility(KIDNAP, ModStandAbilities.MRP_KIDNAP, ability -> ability.cooldown(120))
				.addAbility(SHAKE_KEY, ModStandAbilities.MRP_SHAKE_KEY, ability -> ability.cooldown(400))
				.addAbility(EMPTY_ROOM, ModStandAbilities.MRP_EMPTY_ROOM, ability -> ability.cooldown(60))
				.addAbility(RESTOCK, ModStandAbilities.MRP_RESTOCK, ability -> ability.cooldown(600))
				.addAbility(TURTLE_FORM, ModStandAbilities.MRP_TURTLE_FORM, ability -> ability.cooldown(100))
				.addAbility(KEY, ModStandAbilities.MRP_KEY, ability -> ability.cooldown(20))


				.makeControlScheme("hotbar")
					.makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
					.addToHotbar(ENTER_ROOM, 0, InputMethod.CLICK)
					.addToHotbar(KIDNAP, 0, InputMethod.CLICK)
					.addToHotbar(SHAKE_KEY, 0, InputMethod.CLICK)
					.addToHotbar(EMPTY_ROOM, 0, InputMethod.CLICK)
					.addToHotbar(RESTOCK, 0, InputMethod.CLICK)
					.addToHotbar(TURTLE_FORM, 0, InputMethod.CLICK)
					.addToHotbar(KEY, 0, InputMethod.CLICK)
				.finalizeControlScheme()


				.makeControlScheme("keybinds")
				.finalizeControlScheme()


				.addSkill(StandUnlockableSkill.startingAbility(ENTER_ROOM))
				.addSkill(StandUnlockableSkill.startingAbility(KIDNAP))
				.addSkill(StandUnlockableSkill.startingAbility(SHAKE_KEY))
				.addSkill(StandUnlockableSkill.startingAbility(EMPTY_ROOM))
				.addSkill(StandUnlockableSkill.startingAbility(RESTOCK))
				.addSkill(StandUnlockableSkill.startingAbility(TURTLE_FORM))
				.addSkill(StandUnlockableSkill.startingAbility(KEY)),

				id);
	}
}
