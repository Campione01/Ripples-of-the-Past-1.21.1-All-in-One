package rotp.core.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import rotp.core.JojoModLivingVariables;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.HiddenStatusBars;
import rotp.core.mechanics.HiddenStatusBars.Bar;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 ClientEventHandler.disableFoodBar cancelled the FOOD and AIR overlays of a vampire, a zombie and a Pillar Man
 * past his first stage (the food bar of a Vampirism mod vampire stayed), and the HEALTH, FOOD and AIR overlays of a
 * dying body. The port hid only the Pillar Man's and the dying body's.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HiddenStatusBars116GameTests {
	private HiddenStatusBars116GameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theVanillaBarsAPlayerSeesFollow116sPowersAndDyingBody(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		check(helper, wrong, "no power", user -> {}, false, false, false);
		check(helper, wrong, "Hamon", user -> power(user).setPowerType(ModPlayerPowers.HAMON.get()), false, false, false);
		check(helper, wrong, "a vampire", user -> power(user).setPowerType(ModPlayerPowers.VAMPIRISM.get()), false, true, true);
		check(helper, wrong, "a zombie", user -> power(user).setPowerType(ModPlayerPowers.ZOMBIE.get()), false, true, true);
		check(helper, wrong, "a Pillar Man at stage 1", user -> pillarman(user, 1), false, false, false);
		check(helper, wrong, "a Pillar Man at stage 2", user -> pillarman(user, 2), false, true, true);
		check(helper, wrong, "a dying body", user -> JojoModLivingVariables.get(user).setDyingBodyTimer(200), true, true, true);
		helper.assertTrue(wrong.isEmpty(), "1.16 hid a vampire's, a zombie's and a grown Pillar Man's food and air bars, and"
				+ " a dying body's health, food and air bars; here: " + String.join("; ", wrong));
		helper.succeed();
	}

	/** The client handler cannot be loaded here: this reads that it asks HiddenStatusBars for each of the three layers. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theHudAsksTheSharedRuleForTheHealthFoodAndAirLayers(GameTestHelper helper) {
		String source = null;
		for (Path at = Path.of("").toAbsolutePath(); at != null && source == null; at = at.getParent()) {
			Path file = at.resolve("src/main/java/rotp/core/client/DyingBodyClientEvents.java");
			if (Files.isRegularFile(file)) {
				try {
					source = Files.readString(file);
				}
				catch (IOException e) {
					throw new IllegalStateException("Could not read " + file, e);
				}
			}
		}
		helper.assertTrue(source != null, "Fixture: DyingBodyClientEvents.java not found above " + Path.of("").toAbsolutePath());
		int start = source.indexOf("public static void hideDyingBodyVanillaHud(");
		int end = source.indexOf("@SubscribeEvent", start);
		helper.assertTrue(start >= 0 && end > start, "Fixture: DyingBodyClientEvents.hideDyingBodyVanillaHud not found");
		String body = source.substring(start, end).replaceAll("//[^\\n]*", "").replaceAll("\\s+", "");
		for (String pair : List.of("PLAYER_HEALTH)?HiddenStatusBars.Bar.HEALTH", "FOOD_LEVEL)?HiddenStatusBars.Bar.FOOD",
				"AIR_LEVEL)?HiddenStatusBars.Bar.AIR", "HiddenStatusBars.isHidden(player,bar)){event.setCanceled(true);")) {
			helper.assertTrue(body.contains(pair), "DyingBodyClientEvents.hideDyingBodyVanillaHud does not hide the vanilla"
					+ " layers by HiddenStatusBars as 1.16's one rule did: missing " + pair);
		}
		helper.succeed();
	}

	private static PlayerPower power(Player user) {
		return PowerClass.PLAYER_POWER.attachGet(user);
	}

	private static void pillarman(Player user, int stage) {
		power(user).setPowerType(ModPlayerPowers.PILLAR_MAN.get());
		PillarmanData data = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
		data.setEvolutionStage(stage);
		if (data.getEvolutionStage() != stage) {
			throw new IllegalStateException("Fixture: the Pillar Man is at stage " + data.getEvolutionStage());
		}
	}

	private static void check(GameTestHelper helper, List<String> wrong, String who, Consumer<Player> setUp,
			boolean health, boolean food, boolean air) {
		Player user = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "HiddenBars"));
		try {
			Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			user.setPos(at.x, at.y, at.z);
			user.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Fixture: the player was not added");
			setUp.accept(user);
			boolean h = HiddenStatusBars.isHidden(user, Bar.HEALTH);
			boolean f = HiddenStatusBars.isHidden(user, Bar.FOOD);
			boolean a = HiddenStatusBars.isHidden(user, Bar.AIR);
			if (h != health || f != food || a != air) {
				wrong.add(who + " has health/food/air hidden " + h + "/" + f + "/" + a + ", 1.16 " + health + "/" + food + "/" + air);
			}
		}
		finally {
			user.discard();
		}
	}
}
