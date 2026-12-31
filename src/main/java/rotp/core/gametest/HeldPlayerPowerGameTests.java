package rotp.core.gametest;

import java.util.List;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What stays whatever a PlayerPower can hold: a save with one "PowerType", and a user of one power. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeldPlayerPowerGameTests {
	private static final float BREATHING = 52.5F;
	private static final float ENERGY = 17.5F;
	private static final int LEAP_COOLDOWN = 7;

	private HeldPlayerPowerGameTests() {}

	// the tags are written out as saves of R776 and older hold them, not taken from today's serializeNBT
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void saveWithOnePowerTypeLoadsAsThatPowerAlone(GameTestHelper helper) {
		CompoundTag hamon = new CompoundTag();
		hamon.putFloat("BreathingLevel", BREATHING);
		hamon.putInt("StrengthPoints", HamonData.pointsAtLevel(41));
		hamon.putInt("ControlPoints", HamonData.pointsAtLevel(23));
		hamon.putFloat("HamonEnergy", ENERGY);
		CompoundTag leftover = new CompoundTag();
		CompoundTag powersData = new CompoundTag();
		powersData.put("jojo_ripples:hamon", hamon);
		powersData.put("jojo_ripples:zombie", leftover);
		Player hamonUser = playerOfOldSave(helper, "jojo_ripples:hamon", powersData);
		try {
			PlayerPower power = holdsOnly(helper, hamonUser, ModPlayerPowers.HAMON.get());
			HamonData data = PlayerPower.getPowerData(hamonUser, ModPlayerPowers.HAMON).orElseThrow();
			helper.assertTrue(data.getBreathingLevel() == BREATHING && data.getHamonStrengthLevel() == 41
					&& data.getHamonControlLevel() == 23 && data.getEnergy() == ENERGY,
					"the old save's Hamon came back with breathing " + data.getBreathingLevel() + ", strength "
							+ data.getHamonStrengthLevel() + ", control " + data.getHamonControlLevel() + ", energy " + data.getEnergy());
			helper.assertTrue(power.getLeapCooldown() == LEAP_COOLDOWN, "the old save's leap cooldown came back as " + power.getLeapCooldown());
			helper.assertTrue(PlayerPower.getPowerData(hamonUser, ModPlayerPowers.ZOMBIE).isEmpty(),
					"data an old save kept of a power it does not name counts as held");
			CompoundTag again = power.serializeNBT(hamonUser.registryAccess());
			helper.assertTrue("jojo_ripples:hamon".equals(again.getString("PowerType")) && again.getInt("LeapCd") == LEAP_COOLDOWN
					&& again.getCompound("powersData").getCompound("jojo_ripples:hamon").getFloat("BreathingLevel") == BREATHING,
					"saved again, the old save's power lost the keys an older version reads: " + again);
		}
		finally {
			hamonUser.discard();
		}

		CompoundTag vampire = new CompoundTag();
		vampire.putBoolean("VampireFullPower", true);
		powersData = new CompoundTag();
		powersData.put("jojo_ripples:vampirism", vampire);
		Player vampireUser = playerOfOldSave(helper, "jojo_ripples:vampirism", powersData);
		try {
			holdsOnly(helper, vampireUser, ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(PlayerPower.getPowerData(vampireUser, ModPlayerPowers.VAMPIRISM)
					.filter(VampirismData::isVampireAtFullPower).isPresent(), "the old save's vampire lost the full power");
		}
		finally {
			vampireUser.discard();
		}

		// the Pillar Man's first id
		Player pillarMan = playerOfOldSave(helper, "jojo_ripples:pillar_man", new CompoundTag());
		try {
			holdsOnly(helper, pillarMan, ModPlayerPowers.PILLAR_MAN.get());
			helper.assertTrue(PlayerPower.getPowerData(pillarMan, ModPlayerPowers.PILLAR_MAN).isPresent(),
					"the old save's Pillar Man has no data");
		}
		finally {
			pillarMan.discard();
		}

		for (String none : new String[] { null, "not an id", "rotp_test:mod_is_gone" }) {
			powersData = new CompoundTag();
			powersData.put("jojo_ripples:hamon", hamon.copy());
			Player nobody = playerOfOldSave(helper, none, powersData);
			try {
				PlayerPower power = PlayerPower.get(nobody);
				helper.assertTrue(power != null && !power.hasPower() && power.getPowerType() == null && power.heldTypes().isEmpty(),
						"an old save with the power \"" + none + "\" gave one");
				power.setPowerType(ModPlayerPowers.HAMON.get());
				helper.assertTrue(PlayerPower.getPowerData(nobody, ModPlayerPowers.HAMON).orElseThrow().getBreathingLevel() != BREATHING,
						"Hamon got anew took up what an earlier time with it had left in the save");
			}
			finally {
				nobody.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void onePowerIsTheSameThroughItsView(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		user.moveTo(pos.x, pos.y, pos.z);
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the test player");
		try {
			PlayerPowerType<?> hamon = ModPlayerPowers.HAMON.get();
			PlayerPowerType<?> vampirism = ModPlayerPowers.VAMPIRISM.get();
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon);

			PlayerPower view = power.heldPower(hamon);
			helper.assertTrue(view != null && view != power && view.root() == power && power.root() == power
					&& PlayerPower.get(user) == power, "the attached power is not the root of its view");
			for (Ability ability : power.getMoveset().abilities.values()) {
				helper.assertTrue(ability.getUserPower(user) == view, ability.name() + " does not get the view of its own power");
			}
			helper.assertTrue(view.getPowerType() == hamon && view.hasPower() && view.getUser() == user
					&& view.getCurTypeData() == power.getCurTypeData() && view.getMoveset() == power.getMoveset()
					&& view.updateAvailableMoves() == power.updateAvailableMoves(), "the view differs from the one power it shows");

			view.setLeapCooldown(LEAP_COOLDOWN);
			helper.assertTrue(power.getLeapCooldown() == LEAP_COOLDOWN && view.getLeapCooldown() == LEAP_COOLDOWN,
					"the leap cooldown is not shared: " + power.getLeapCooldown() + ", " + view.getLeapCooldown());

			HamonData data = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			int trained = data.getTrainingTicks();
			power.tick();
			helper.assertTrue(data.getTrainingTicks() == trained + 1 && power.getLeapCooldown() == LEAP_COOLDOWN - 1,
					"a tick of the power trained " + (data.getTrainingTicks() - trained) + " ticks, leap cooldown " + power.getLeapCooldown());
			view.tick();
			helper.assertTrue(data.getTrainingTicks() == trained + 1 && power.getLeapCooldown() == LEAP_COOLDOWN - 1,
					"the view ticked beside its root");

			power.setPowerType(vampirism);
			helper.assertTrue(view.getPowerType() == hamon && view.getCurTypeData() == data && power.heldPower(hamon) == view,
					"a second power changed the view of the first");
			view.takePower(hamon);
			helper.assertTrue(!view.hasPower() && view.getPowerType() == null && view.getCurTypeData() == null
					&& view.getMoveset().abilities.isEmpty(), "the view of a power that was taken still has it");
			helper.assertTrue(PowerClass.PLAYER_POWER.of(user, hamon.getId()) == power
					&& PowerClass.PLAYER_POWER.of(user, vampirism.getId()) == power.heldPower(vampirism),
					"an ability of the taken power does not get the root, or one of the other power not its view");

			power.heldPower(vampirism).setPowerType(null);
			helper.assertTrue(!power.hasPower() && power.heldTypes().isEmpty() && power.heldPower(vampirism) == null,
					"a power taken through its view is still held");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	private static PlayerPower holdsOnly(GameTestHelper helper, Player player, PlayerPowerType<?> type) {
		PlayerPower power = PlayerPower.get(player);
		helper.assertTrue(power != null && power.getPowerType() == type && power.holds(type) && power.heldTypes().equals(List.of(type)),
				"the old save of " + type.getId() + " loaded as " + (power != null ? power.heldTypes() : "no player power"));
		return power;
	}

	private static Player playerOfOldSave(GameTestHelper helper, String powerType, CompoundTag powersData) {
		CompoundTag playerPower = new CompoundTag();
		if (powerType != null) {
			playerPower.putString("PowerType", powerType);
		}
		playerPower.putInt("LeapCd", LEAP_COOLDOWN);
		playerPower.put("powersData", powersData);

		CompoundTag save = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL).saveWithoutId(new CompoundTag());
		CompoundTag attachments = save.getCompound("neoforge:attachments");
		attachments.put("jojo_ripples:player_power", playerPower);
		save.put("neoforge:attachments", attachments);

		Player loaded = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		loaded.load(save);
		return loaded;
	}
}
