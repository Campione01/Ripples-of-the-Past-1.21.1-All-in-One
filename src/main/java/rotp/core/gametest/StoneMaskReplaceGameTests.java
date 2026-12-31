package rotp.core.gametest;

import java.util.List;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.item.StoneMaskItem;
import rotp.core.mechanics.BleedingEffect;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.impl.powers.vampirism.VampirismData;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 BleedingEffect.applyStoneMask gave Vampirism through NonStandPower.givePower, in place of Hamon and not to a Zombie.
 * R778: the mask makes a vampire of whoever wears it, and the powers the wearer has stay. A full vampire's mask stays unused.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoneMaskReplaceGameTests {
	private StoneMaskReplaceGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void zombieBecomesVampireBesideUnderStoneMask(GameTestHelper helper) {
		Player player = maskedPlayer(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
			power.setPowerType(ModPlayerPowers.ZOMBIE.get());
			ItemStack mask = player.getItemBySlot(EquipmentSlot.HEAD);
			helper.assertTrue(BleedingEffect.applyStoneMask(player, mask) && StoneMaskItem.getActivatedTicks(mask) > 0,
					"a Zombie's Stone Mask did not activate");
			helper.assertTrue(power.heldTypes().equals(List.of(ModPlayerPowers.ZOMBIE.get(), ModPlayerPowers.VAMPIRISM.get()))
					&& power.getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow().isVampireAtFullPower(),
					"the Stone Mask left a Zombie with " + power.heldTypes());

			ItemStack second = new ItemStack(ModItems.STONE_MASK.get());
			helper.assertTrue(!BleedingEffect.applyStoneMask(player, second)
					&& second.getDamageValue() == 0 && StoneMaskItem.getActivatedTicks(second) == 0,
					"a full vampire's Stone Mask still wore or activated: damage=" + second.getDamageValue());
			helper.succeed();
		}
		finally {
			player.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void hamonUserBecomesVampireUnderStoneMask(GameTestHelper helper) {
		Player player = maskedPlayer(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			HamonData hamon = power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
			ItemStack mask = player.getItemBySlot(EquipmentSlot.HEAD);
			helper.assertTrue(BleedingEffect.applyStoneMask(player, mask), "a Hamon user's Stone Mask did not activate");
			helper.assertTrue(power.getPowerType() == ModPlayerPowers.VAMPIRISM.get(),
					"the Stone Mask did not make the Hamon user a vampire: " + power.getPowerType());
			VampirismData vampirism = power.getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow();
			helper.assertTrue(vampirism.isVampireAtFullPower() && vampirism.isVampireHamonUser(),
					"the masked Hamon user is not a full-power vampire that was a Hamon user");
			helper.assertTrue(power.getCurTypeData(ModPlayerPowers.HAMON).orElse(null) == hamon,
					"the Stone Mask took or changed the wearer's Hamon");
			helper.assertTrue(StoneMaskItem.getActivatedTicks(mask) > 0, "the Stone Mask did not activate");
			helper.succeed();
		}
		finally {
			player.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void corePowersAcceptEachOtherInAnyOrder(GameTestHelper helper) {
		List<PlayerPowerType<?>> types = List.of(ModPlayerPowers.HAMON.get(), ModPlayerPowers.VAMPIRISM.get(),
				ModPlayerPowers.ZOMBIE.get(), ModPlayerPowers.PILLAR_MAN.get());
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			placeInTest(helper, player);
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
			for (PlayerPowerType<?> first : types) {
				for (PlayerPowerType<?> second : types) {
					power.setPowerType(null);
					helper.assertTrue(power.trySetPowerType(first), first.getId() + " is refused by a user without a power");
					helper.assertTrue(power.trySetPowerType(second) == (first != second) && power.getPowerType() == second
							&& power.holds(first), second.getId() + " after " + first.getId() + " leaves " + power.heldTypes());
				}
			}
			helper.succeed();
		}
		finally {
			player.discard();
		}
	}

	private static Player maskedPlayer(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		placeInTest(helper, player);
		player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModItems.STONE_MASK.get()));
		return player;
	}

	private static void placeInTest(GameTestHelper helper, Player player) {
		Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(origin.x, origin.y, origin.z);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the Stone Mask test player");
	}
}
