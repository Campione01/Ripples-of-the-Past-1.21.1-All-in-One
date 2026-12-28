package rotp.core.gametest;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.gametest.CreatureScene.TestPlayer;
import rotp.core.impl.stands.hierophant.HierophantPuppetAbility;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayerKeysPacket.Button;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Hierophant Green in another player: they walk, strike and shoot for its user, and have their ways to be rid of it. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HierophantPuppetPlayerGameTests {
	private static final String TOLD = "jojo.message.hierophant_puppet.";
	private static final float EAST = -90.0F;
	private static final SteeringKeys FORWARD = new SteeringKeys(1.0F, 0.0F, false, false, false);
	private static final Button CLICKED = new Button(true, false);
	private static final Button HELD = new Button(false, true);
	private static final int LONGER_THAN_A_MEAL_TICKS = 36;
	private static final int BOW_DRAWN_TICKS = 22;
	private static final int TRIDENT_DRAWN_TICKS = 14;
	private static final int BOTH_POTIONS_LAND_TICKS = 20;
	private static final int STRUGGLE_TICKS = 60;
	private static final int STAY_TICKS = 200;
	private static final float SWORD_DAMAGE = 7.0F;

	private HierophantPuppetPlayerGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 240)
	public static void aPlayersBodyWalksStrikesAndShootsForItsGuide(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 409);
		TestPlayer body = scene.ground.player("Puppet", scene.ground.at(-4, 4));
		SteeredPlayerClient client = SteeredPlayerClient.of(body);
		Mob golem = scene.ground.mob(EntityType.IRON_GOLEM, scene.ground.at(6, 4), false);
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		ItemStack bread = new ItemStack(Items.BREAD, 5);
		body.setItemInHand(InteractionHand.MAIN_HAND, sword);
		body.setItemInHand(InteractionHand.OFF_HAND, bread);
		body.getFoodData().setFoodLevel(10);
		scene.goInto(body).thenExecuteFor(LONGER_THAN_A_MEAL_TICKS, () -> {
			scene.want(EAST, 0.0F, FORWARD, Button.UP, HELD, null);
			client.tick();
		}).thenExecute(() -> {
			helper.assertTrue(body.getX() > scene.ground.at(1, 4).x && Math.abs(body.getZ() - scene.ground.at(1, 4).z) < 0.1D,
					"The body must walk east for its guide; it is at " + body.position());
			helper.assertTrue(body.getOffhandItem() == bread && bread.getCount() == 5, "Whoever is inside must leave the bread alone");
			scene.want(EAST, 0.0F, SteeringKeys.NONE, CLICKED, Button.UP, golem);
		}).thenExecuteAfter(2, () -> {
			helper.assertTrue(golem.getMaxHealth() - golem.getHealth() == SWORD_DAMAGE * 1.5F && golem.getLastHurtByMob() == body,
					"The body must strike the golem with its sword, half again as hard; the golem lost "
							+ (golem.getMaxHealth() - golem.getHealth()) + " to " + golem.getLastHurtByMob());
			body.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BOW));
			body.getInventory().setItem(9, new ItemStack(Items.ARROW, 5));
		}).thenExecuteFor(BOW_DRAWN_TICKS, () -> {
			scene.want(EAST, 0.0F, SteeringKeys.NONE, Button.UP, HELD, null);
			client.tick();
		}).thenExecute(() -> scene.want(EAST, 0.0F, SteeringKeys.NONE, Button.UP, Button.UP, null)).thenExecuteAfter(8, () -> {
			helper.assertTrue(golem.getMaxHealth() - golem.getHealth() > SWORD_DAMAGE * 1.5F
					&& body.getInventory().getItem(9).getCount() == 4, "Let go, the bow must shoot one arrow where its guide looks; the golem has "
							+ golem.getHealth() + ", arrows left " + body.getInventory().getItem(9));
			scene.pressPuppetKey(null);
		}).thenExecuteAfter(3, () -> {
			scene.assertReleased(body, scene.hierophant(), scene.hierophant(), "The key");
			helper.assertTrue(body.getHealth() == body.getMaxHealth() && body.getMainHandItem() == sword,
					"Let go, they must be unharmed and still have their sword; health " + body.getHealth() + ", " + body.getMainHandItem());
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 240)
	public static void aPlayersOwnThingsAreNotTurnedAgainstThem(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 430);
		TestPlayer body = scene.ground.player("Thrower", scene.ground.at(0, 4));
		SteeredPlayerClient client = SteeredPlayerClient.of(body);
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(2, 4), false);
		ItemStack trident = new ItemStack(Items.TRIDENT);
		trident.enchant(scene.ground.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.RIPTIDE), 3);
		ItemStack windCharge = new ItemStack(Items.WIND_CHARGE);
		scene.goInto(body).thenExecute(() -> {
			// such a trident carries whoever stands in water
			scene.ground.block(scene.ground.blockAt(0, 4).below(), Blocks.WATER.defaultBlockState());
			body.setItemInHand(InteractionHand.MAIN_HAND, trident);
			body.setItemInHand(InteractionHand.OFF_HAND, windCharge);
		}).thenExecuteFor(TRIDENT_DRAWN_TICKS, () -> {
			scene.want(EAST, 0.0F, SteeringKeys.NONE, Button.UP, HELD, null);
			client.tick();
		}).thenExecuteFor(2, () -> {
			scene.want(EAST, 0.0F, SteeringKeys.NONE, Button.UP, Button.UP, null);
			client.tick();
		}).thenExecute(() -> {
			helper.assertTrue(body.isInWater() && body.position().subtract(scene.ground.at(0, 4)).horizontalDistance() < 0.1D
					&& windCharge.getCount() == 1, "Neither trident nor wind charge may carry the body off; it is at " + body.position()
							+ ", wind charges left " + windCharge.getCount());
			body.setItemInHand(InteractionHand.MAIN_HAND, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HARMING));
			body.setItemInHand(InteractionHand.OFF_HAND, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.POISON));
		}).thenExecuteFor(BOTH_POTIONS_LAND_TICKS, () -> {
			scene.want(EAST, 90.0F, SteeringKeys.NONE, Button.UP, HELD, null);
			client.tick();
		}).thenExecute(() -> {
			helper.assertTrue(body.getMainHandItem().isEmpty() && body.getOffhandItem().isEmpty()
					&& cow.getHealth() < cow.getMaxHealth() && cow.hasEffect(MobEffects.POISON),
					"Both potions must be thrown at its feet and reach the cow beside it; in its hands " + body.getMainHandItem() + " and "
							+ body.getOffhandItem() + ", the cow has " + cow.getHealth() + " health and " + cow.getActiveEffects());
			helper.assertTrue(body.getHealth() == body.getMaxHealth() && !body.hasEffect(MobEffects.POISON),
					"What its guide makes the body throw must not hurt it; it has " + body.getHealth() + " health and "
							+ body.getActiveEffects());
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 240)
	public static void aPlayerWhoWalksAgainstItThrowsItOut(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 427);
		TestPlayer body = scene.ground.player("Struggler", scene.ground.at(0, 4));
		SteeredPlayerClient client = SteeredPlayerClient.of(body);
		Vec3 place = body.position();
		Runnable tick = () -> {
			scene.want(EAST, 0.0F, SteeringKeys.NONE, Button.UP, Button.UP, null);
			client.tick();
		};
		scene.goInto(body).thenExecuteFor(3, tick).thenExecute(() -> client.hold(1.0F, 0.0F, false, false))
				.thenExecuteFor(STRUGGLE_TICKS - 10, tick)
				.thenExecute(() -> helper.assertTrue(scene.isInside(body) && body.position().distanceTo(place) < 0.1D,
						"Until they are done, the body stands where its guide wants it; it is at " + body.position()))
				.thenExecuteFor(20, tick)
				.thenExecute(() -> assertLeft(scene, body, "Their struggle", "thrown_out", body.getMaxHealth()))
				.thenWaitUntil(() -> helper.assertTrue(!scene.hierophant().isBeingRetracted(), "Hierophant Green is not back yet"))
				.thenExecute(() -> scene.assertRefused(body, "puppet_on_guard")).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 320)
	public static void aClientThatObeysNobodyIsLeftWhenTheTimeIsUp(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 428);
		TestPlayer body = scene.ground.player("Stubborn", scene.ground.at(0, 4));
		SteeredPlayerClient client = SteeredPlayerClient.of(body).ignoring();
		Vec3 place = body.position();
		int[] stayedTicks = new int[1];
		scene.goInto(body).thenWaitUntil(() -> {
			scene.want(EAST, 0.0F, FORWARD, Button.UP, Button.UP, null);
			client.tick();
			stayedTicks[0]++;
			helper.assertTrue(!HierophantPuppetAbility.hasPuppetUnderControl(scene.power), "Hierophant Green stays inside");
		}).thenExecute(() -> {
			assertLeft(scene, body, "The end of its time", null, body.getMaxHealth());
			helper.assertTrue(Math.abs(stayedTicks[0] - STAY_TICKS) <= 3 && body.position().distanceTo(place) < 0.1D,
					"It must stay ten seconds and move nobody whose client does not; it stayed " + stayedTicks[0]
							+ " ticks, the body is at " + body.position());
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 400)
	public static void theirStandTheirResolveAndAHelpingHandFreeAPlayer(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 429);
		TestPlayer fighter = scene.ground.player("Fighter", scene.ground.at(-3, 3));
		TestPlayer resolved = scene.ground.player("Resolved", scene.ground.at(0, 4));
		TestPlayer weak = scene.ground.player("Weak", scene.ground.at(3, 3));
		StandPower theirs = scene.ground.stand(fighter, JojoMod.resLoc("star_platinum"), false);
		fighter.getAbilities().instabuild = false;
		weak.setHealth(3.0F);
		SteeredPlayerClient.of(fighter);
		SteeredPlayerClient.of(resolved);
		SteeredPlayerClient.of(weak);
		GameTestSequence ways = helper.startSequence();
		isLeft(scene, ways, fighter, "Their own Stand", "thrown_out", fighter.getMaxHealth(),
				() -> theirs.getPowerType().onUserSummonCommand(fighter, theirs));
		isLeft(scene, ways, resolved, "Their Resolve", "thrown_out", resolved.getMaxHealth(),
				() -> resolved.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200)));
		// somebody else's help leaves them half a heart at least
		isLeft(scene, ways, weak, "A helping hand", "driven_out", 1.0F, () -> scene.pullItOutOf(weak));
		ways.thenSucceed();
	}

	private static void isLeft(PuppetScene scene, GameTestSequence before, TestPlayer body, String way, String told, float health,
			Runnable happens) {
		scene.goInto(before, body).thenExecute(happens).thenExecuteAfter(3, () -> assertLeft(scene, body, way, told, health));
	}

	/** @param told what its user is told; null when they are told nothing */
	private static void assertLeft(PuppetScene scene, TestPlayer body, String way, @Nullable String told, float health) {
		StandEntity hierophant = scene.hierophant();
		scene.assertReleased(body, hierophant, null, way);
		boolean isToldSo = told != null ? scene.user.lastToldKey(TOLD + told) : scene.user.actionBar.isEmpty();
		scene.helper.assertTrue(isToldSo && body.getHealth() == health,
				way + " must be told as " + told + " and leave them " + health + " health; told " + scene.user.actionBar
						+ ", they have " + body.getHealth());
	}
}
