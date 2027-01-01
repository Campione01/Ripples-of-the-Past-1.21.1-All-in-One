package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.HamonStat;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.vampirism.BloodEconomy;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** R778, the owner on 2026-12-31: what a power gives its holder all the time are attributes and nature, no potion effects. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NativeGiftsGameTests {
	private static final double EPSILON = 1.0E-4D;
	private static final ResourceLocation WEAK_LENDER = JojoMod.resLoc("game_test_weak_lender");
	private static final ResourceLocation STRONG_LENDER = JojoMod.resLoc("game_test_strong_lender");

	private NativeGiftsGameTests() {}

	/** Beside somebody who has drunk the very effects that such a vampire had until R777. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aFullVampireIsAsStrongAsItsEffectsMadeIt(GameTestHelper helper) {
		onHard(helper, () -> {
			Player vampire = player(helper);
			Player drinker = player(helper);
			float humanDig = dig(drinker);
			try {
				becomeFullVampire(helper, vampire);
				drinker.addEffect(new MobEffectInstance(MobEffects.HEALTH_BOOST, 600, 14));
				drinker.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 2));
				drinker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 3));
				drinker.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 600, 3));
				drinker.addEffect(new MobEffectInstance(MobEffects.JUMP, 600, 3));
				same(helper, vampire, drinker, Attributes.MAX_HEALTH);
				same(helper, vampire, drinker, Attributes.ATTACK_DAMAGE);
				same(helper, vampire, drinker, Attributes.MOVEMENT_SPEED);
				same(helper, vampire, drinker, Attributes.ATTACK_SPEED);
				same(helper, vampire, drinker, Attributes.SAFE_FALL_DISTANCE);
				same(helper, "jump", jump(vampire), jump(drinker));
				same(helper, "digging", dig(vampire), dig(drinker));
				helper.assertTrue(vampire.getMaxHealth() == 80.0F && dig(vampire) > humanDig * 1.7F,
						"fixture: the drinker's effects do nothing, " + vampire.getMaxHealth() + " health, digging " + dig(vampire));
				helper.assertTrue(vampire.getActiveEffects().isEmpty(), "the vampire still has effects: " + vampire.getActiveEffects());
			}
			finally {
				vampire.discard();
				drinker.discard();
			}
		});
	}

	/** 6 ticks a swing, less 1 for each level of Haste; whoever looks on knows the attributes alone. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theArmSwingsAtThePaceOfItsHaste(GameTestHelper helper) {
		onHard(helper, () -> {
			Player vampire = player(helper);
			Player seen = player(helper);
			Player lent = player(helper);
			try {
				swingLasts(helper, "a human's", lent, 6);
				becomeFullVampire(helper, vampire);
				swingLasts(helper, "a full vampire's", vampire, 2);
				showAttributes(vampire, seen);
				swingLasts(helper, "a full vampire's, for those who look on,", seen, 2);
				vampire.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 600, 0));
				swingLasts(helper, "a full vampire's with Haste I", vampire, 2);
				vampire.removeAllEffects();
				PowerClass.PLAYER_POWER.attachGet(vampire).takePower(ModPlayerPowers.VAMPIRISM.get());
				swingLasts(helper, "a former vampire's", vampire, 6);
				showAttributes(vampire, seen);
				swingLasts(helper, "a former vampire's, for those who look on,", seen, 6);

				NativeGifts.lend(lent, WEAK_LENDER, NativeGift.HASTE, 1, 600);
				swingLasts(helper, "the weakest haste's", lent, 5);
				lent.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 600, 0));
				swingLasts(helper, "the weakest haste's with Mining Fatigue", lent, 5);
				lent.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 600, 1));
				swingLasts(helper, "the weakest haste's with Haste II", lent, 4);
			}
			finally {
				vampire.discard();
				seen.discard();
				lent.discard();
			}
		});
	}

	private static void swingLasts(GameTestHelper helper, String whose, Player player, int ticks) {
		player.swing(InteractionHand.MAIN_HAND);
		int swung = -1;
		for (; player.swinging && swung < 40; swung++) {
			player.aiStep();
		}
		helper.assertTrue(swung == ticks, whose + " arm swings for " + swung + " ticks instead of " + ticks);
	}

	/** What a client is told of another player's attributes. */
	private static void showAttributes(Player player, Player copy) {
		for (var told : new ClientboundUpdateAttributesPacket(player.getId(), player.getAttributes().getSyncableAttributes()).getValues()) {
			AttributeInstance instance = copy.getAttribute(told.attribute());
			instance.setBaseValue(told.base());
			instance.removeModifiers();
			told.modifiers().forEach(instance::addTransientModifier);
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPotionAddsToTheVampiresOwnAndGoesAlone(GameTestHelper helper) {
		onHard(helper, () -> {
			Player user = player(helper);
			try {
				double human = user.getAttributeValue(Attributes.ATTACK_DAMAGE);
				becomeFullVampire(helper, user);
				user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
				same(helper, "attack with Strength II beside the vampire's III", user.getAttributeValue(Attributes.ATTACK_DAMAGE), human + 15.0D);
				user.removeEffectsCuredBy(EffectCures.MILK);
				same(helper, "attack after milk", user.getAttributeValue(Attributes.ATTACK_DAMAGE), human + 9.0D);

				user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
				user.setHealth(user.getMaxHealth());
				PowerClass.PLAYER_POWER.attachGet(user).takePower(ModPlayerPowers.VAMPIRISM.get());
				same(helper, "attack of the potion alone", user.getAttributeValue(Attributes.ATTACK_DAMAGE), human + 6.0D);
				helper.assertTrue(user.getMaxHealth() == 20.0F && user.getHealth() == 20.0F,
						"without the vampirism " + user.getHealth() + " of " + user.getMaxHealth() + " health");
			}
			finally {
				user.discard();
			}
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aVampireHealsAtThePaceOfItsRegeneration(GameTestHelper helper) {
		onHard(helper, () -> {
			Player vampire = player(helper);
			Player drinker = player(helper);
			try {
				becomeFullVampire(helper, vampire);
				BloodEconomy blood = VampirismState.get(vampire).blood();
				float bloodBefore = blood.current();
				drinker.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 30, 4));
				vampire.setHealth(5.0F);
				drinker.setHealth(5.0F);
				for (int tick = 0; tick < 30; tick++) {
					vampire.baseTick();
					drinker.baseTick();
				}
				helper.assertTrue(drinker.getHealth() == 15.0F && vampire.getHealth() == drinker.getHealth(),
						"in 30 ticks the vampire healed to " + vampire.getHealth() + ", Regeneration V to " + drinker.getHealth());
				helper.assertTrue(blood.current() < bloodBefore, "the healing cost no blood");
			}
			finally {
				vampire.discard();
				drinker.discard();
			}
		});
	}

	/** Until R777 a Pillar Man logged in with 20 health at most: the game cuts it as it loads. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aLoginKeepsTheHealth(GameTestHelper helper) {
		onHard(helper, () -> {
			loginKeepsHealth(helper, "vampire", user -> becomeFullVampire(helper, user));
			loginKeepsHealth(helper, "Pillar Man", NativeGiftsGameTests::becomePillarMan);
		});
	}

	private static void loginKeepsHealth(GameTestHelper helper, String who, Consumer<Player> become) {
		Player before = player(helper);
		become.accept(before);
		before.setHealth(75.0F);
		CompoundTag saved = before.saveWithoutId(new CompoundTag());
		before.discard();
		Player after = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			after.load(saved);
			helper.assertTrue(helper.getLevel().addFreshEntity(after), "Could not add the loaded " + who);
			PlayerPower.get(after).tick();
			after.baseTick();
			helper.assertTrue(after.getMaxHealth() == 80.0F && after.getHealth() >= 75.0F,
					"a " + who + " with 75 of 80 health logs in with " + after.getHealth() + " of " + after.getMaxHealth());
		}
		finally {
			after.discard();
		}
	}

	/** Of the player as R777 saved them: the vampire's strength as endless hidden effects, a Pillar Man's most health not at all. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anOldSavesEffectsGoOnceAndItsHealthStays(GameTestHelper helper) {
		onHard(helper, () -> {
			Player vampire = player(helper);
			becomeFullVampire(helper, vampire);
			addAsR777(vampire, MobEffects.DAMAGE_BOOST, 2, new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
			addAsR777(vampire, MobEffects.HEALTH_BOOST, 14, null);
			addAsR777(vampire, MobEffects.REGENERATION, 4, null);
			addAsR777(vampire, MobEffects.NIGHT_VISION, 0, null);
			addAsR777(vampire, MobEffects.MOVEMENT_SPEED, 3, null);
			addAsR777(vampire, MobEffects.DIG_SPEED, 3, null);
			addAsR777(vampire, MobEffects.JUMP, 3, null);
			Player updated = loggedIn(helper, savedByR777(vampire, JojoMod.resLoc("native_health")));
			helper.assertTrue(updated.getActiveEffects().size() == 1
							&& updated.getEffect(MobEffects.DAMAGE_BOOST) instanceof MobEffectInstance potion
							&& potion.getAmplifier() == 1 && potion.getDuration() <= 600 && potion.isVisible(),
					"the first login after the update leaves the vampire " + updated.getActiveEffects());
			helper.assertTrue(updated.getMaxHealth() == 80.0F && updated.getHealth() == 75.0F, "the vampire saved with 75 of 80 has "
					+ updated.getHealth() + " of " + updated.getMaxHealth());

			// what somebody else gives from now on is theirs, however it looks
			updated.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, Integer.MAX_VALUE, 0, false, false, false));
			CompoundTag savedAgain = updated.saveWithoutId(new CompoundTag());
			updated.discard();
			Player later = loggedIn(helper, savedAgain);
			helper.assertTrue(later.hasEffect(MobEffects.MOVEMENT_SPEED), "the second login takes another's endless speed: "
					+ later.getActiveEffects());
			later.discard();

			Player pillarMan = player(helper);
			becomePillarMan(pillarMan);
			Player pillarManUpdated = loggedIn(helper, savedByR777(pillarMan, JojoMod.resLoc("pillar_man_max_health")));
			helper.assertTrue(pillarManUpdated.getMaxHealth() == 80.0F && pillarManUpdated.getHealth() == 75.0F,
					"the Pillar Man saved with 75 of 80 has " + pillarManUpdated.getHealth() + " of " + pillarManUpdated.getMaxHealth());
			pillarManUpdated.discard();
		});
	}

	private static void addAsR777(Player user, Holder<MobEffect> effect, int amplifier, @Nullable MobEffectInstance potionBeneath) {
		MobEffectInstance own = new MobEffectInstance(effect, 1 << 30, amplifier, false, false, false);
		own.hiddenEffect = potionBeneath;
		user.addEffect(own);
	}

	/** Its save without what came with R778; the player goes. */
	private static CompoundTag savedByR777(Player user, ResourceLocation healthModifierSinceR778) {
		user.setHealth(75.0F);
		CompoundTag saved = user.saveWithoutId(new CompoundTag());
		user.discard();
		ResourceLocation mark = NeoForgeRegistries.ATTACHMENT_TYPES.getKey(ModDataAttachmentTypes.OLD_EFFECTS_TAKEN_OVER.get());
		CompoundTag attachments = saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
		boolean fixtureHolds = attachments.contains(mark.toString());
		attachments.remove(mark.toString());
		int taken = 0;
		for (Tag attribute : saved.getList("attributes", Tag.TAG_COMPOUND)) {
			ListTag modifiers = ((CompoundTag) attribute).getList("modifiers", Tag.TAG_COMPOUND);
			int before = modifiers.size();
			modifiers.removeIf(modifier -> ((CompoundTag) modifier).getString("id").equals(healthModifierSinceR778.toString()));
			taken += before - modifiers.size();
		}
		if (!fixtureHolds || taken != 1) {
			throw new GameTestAssertException("fixture: the save has " + taken + " modifiers " + healthModifierSinceR778
					+ " and of attachments " + attachments.getAllKeys());
		}
		return saved;
	}

	private static Player loggedIn(GameTestHelper helper, CompoundTag saved) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		user.load(saved);
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the loaded player");
		return user;
	}

	// a batch of its own: real players, whom the other scenes' creatures would see
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_native_gifts_new_body")
	public static void aNewBodyHasItsHealthAtOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer user = scene.player(1.5D, 2.0D, 1.5D);
		becomePillarMan(user);
		user.setHealth(75.0F);

		ServerPlayer fromTheEnd = scene.server.getPlayerList().respawn(user, true, Entity.RemovalReason.CHANGED_DIMENSION);
		fromTheEnd.connection.player = fromTheEnd;
		helper.assertTrue(fromTheEnd.getMaxHealth() == 80.0F && fromTheEnd.getHealth() == 75.0F, "back from the End with "
				+ fromTheEnd.getHealth() + " of " + fromTheEnd.getMaxHealth() + " health instead of 75 of 80");

		ServerPlayer afterDeath = scene.server.getPlayerList().respawn(fromTheEnd, false, Entity.RemovalReason.KILLED);
		afterDeath.connection.player = afterDeath;
		helper.assertTrue(afterDeath.getMaxHealth() == 80.0F && afterDeath.getHealth() == 80.0F, "after a death "
				+ afterDeath.getHealth() + " of " + afterDeath.getMaxHealth() + " health instead of all of 80");
		helper.succeed();
	}

	/** A rewind gives a player a new body, takes every modifier off it and loads the saved data, which holds the health's alone. */
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_native_gifts_rewind")
	public static void aRewindLeavesEverybodyAsStrongAsTheirNatureMakesThem(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		// a roof against the sun
		scene.floor(5);
		Difficulty before = scene.level.getDifficulty();
		scene.afterTest(() -> scene.server.setDifficulty(before, true));
		scene.server.setDifficulty(Difficulty.HARD, true);
		ServerPlayer human = scene.player(0.5D, 2.0D, 0.5D);
		Strength plain = Strength.of(human);

		Map<String, ServerPlayer> users = new LinkedHashMap<>();
		users.put("vampire", scene.player(2.5D, 2.0D, 0.5D));
		users.put("zombie", scene.player(0.5D, 2.0D, 2.5D));
		users.put("Pillar Man", scene.player(2.5D, 2.0D, 2.5D));
		becomeFullVampire(helper, users.get("vampire"));
		PlayerPower zombie = PowerClass.PLAYER_POWER.attachGet(users.get("zombie"));
		zombie.givePower(ModPlayerPowers.ZOMBIE.get());
		zombie.tick();
		becomePillarMan(users.get("Pillar Man"));
		Map<String, Strength> atTheMark = new LinkedHashMap<>();
		users.forEach((who, user) -> {
			user.setHealth(user.getMaxHealth());
			Strength strength = Strength.of(user);
			helper.assertTrue(strength.attack > plain.attack && strength.speed > plain.speed && strength.health > plain.health
					&& strength.seesInTheDark, "fixture: a " + who + " is no stronger than a human, " + strength + ", " + plain);
			atTheMark.put(who, strength);
		});
		helper.assertTrue(atTheMark.get("vampire").dig > plain.dig && atTheMark.get("vampire").jump > plain.jump
				&& atTheMark.get("zombie").dig > plain.dig && atTheMark.get("zombie").jump > plain.jump,
				"fixture: " + atTheMark + " dig and jump no better than a human, " + plain);
		WholeWorldSession session = scene.open("native_gifts");

		// whoever is as at the mark keeps their body
		helper.runAfterDelay(1, () -> users.values().forEach(user -> {
			user.giveExperienceLevels(5);
			user.setHealth(3.0F);
		}));
		UUID vampireId = users.get("vampire").getUUID();
		helper.runAfterDelay(2, () -> {
			// lent while the new body comes into the world: it has to outlast the load that follows
			Consumer<EntityJoinLevelEvent> lender = event -> {
				if (event.getEntity() instanceof ServerPlayer fresh && fresh.getUUID().equals(vampireId)) {
					NativeGifts.lendModifiers(fresh, WEAK_LENDER, MobEffects.LUCK, 2, 40);
				}
			};
			NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, EntityJoinLevelEvent.class, lender);
			scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(lender));
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			ServerLevel nether = scene.server.getLevel(Level.NETHER);
			users.forEach((who, old) -> {
				ServerPlayer user = scene.online(old.getUUID());
				helper.assertTrue(user != null && user != old && user.experienceLevel == 0, "fixture: the " + who + " has no new body");
				Strength then = atTheMark.get(who);
				then.check(helper, "the " + who + " after the rewind", user);
				user.doTick();
				then.check(helper, "the " + who + " a tick later", user);
				if (who.equals("vampire")) {
					same(helper, "luck lent to the new body", user.getAttributeValue(Attributes.LUCK), 2.0D);
				}
				// above the roof of the Nether
				user.teleportTo(nether, 0.5D, 130.0D, 0.5D, 0.0F, 0.0F);
				user.doTick();
				helper.assertTrue(user.level() == nether, "fixture: the " + who + " is not in the Nether");
				then.check(helper, "the " + who + " in another level", user);
			});
			helper.succeed();
		});
	}

	private record Strength(double attack, double speed, double dig, double jump, double health, double maxHealth, boolean seesInTheDark) {
		static Strength of(Player user) {
			// digging in the air takes five times as long
			user.setOnGround(true);
			return new Strength(user.getAttributeValue(Attributes.ATTACK_DAMAGE), user.getAttributeValue(Attributes.MOVEMENT_SPEED),
					NativeGiftsGameTests.dig(user), NativeGiftsGameTests.jump(user), user.getHealth(), user.getMaxHealth(),
					NativeGifts.seesInTheDark(user));
		}

		void check(GameTestHelper helper, String who, Player user) {
			Strength now = of(user);
			helper.assertTrue(Math.abs(now.attack - attack) < EPSILON && Math.abs(now.speed - speed) < EPSILON
					&& Math.abs(now.dig - dig) < EPSILON && Math.abs(now.jump - jump) < EPSILON
					&& Math.abs(now.health - health) < EPSILON && Math.abs(now.maxHealth - maxHealth) < EPSILON
					&& now.seesInTheDark == seesInTheDark, who + ": " + now + " instead of " + this);
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void stoneFormAndAPotionOfResistanceNeverAddUp(GameTestHelper helper) {
		Player user = player(helper);
		try {
			becomePillarMan(user);
			PillarmanData pillarMan = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			PlayerPower power = PlayerPower.get(user);
			DamageSource blow = user.damageSources().generic();
			float bare = lost(user, blow);
			helper.assertTrue(bare == 10.0F && lost(user, user.damageSources().onFire()) > 0.0F, "fixture: a blow of 10 takes " + bare);

			pillarMan.setStoneFormEnabled(true);
			power.tick();
			same(helper, "a blow of 10 in stone form", lost(user, blow), 2.0D);
			user.invulnerableTime = 0;
			same(helper, "the blow foreseen", DamageUtil.damageEntityWillTake(user, blow, 10.0F, false).getNewDamage(), 2.0D);
			helper.assertTrue(lost(user, user.damageSources().onFire()) == 0.0F, "fire hurts the stone form");
			helper.assertTrue(!user.hasEffect(MobEffects.DAMAGE_RESISTANCE) && !user.hasEffect(MobEffects.FIRE_RESISTANCE),
					"the stone form still gives its protection as effects: " + user.getActiveEffects());
			user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 1));
			same(helper, "a blow of 10 in stone form with Resistance II", lost(user, blow), 2.0D);
			user.removeEffect(MobEffects.DAMAGE_RESISTANCE);
			user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 4));
			same(helper, "a blow of 10 in stone form with Resistance V", lost(user, blow), 0.0D);
			user.removeEffect(MobEffects.DAMAGE_RESISTANCE);

			NativeGifts.withhold(user, NativeGift.RESISTANCE, 1);
			helper.assertTrue(lost(user, blow) == bare, "a protection that is withheld still holds a blow");
			user.baseTick();
			same(helper, "a blow of 10 once the stone has closed again", lost(user, blow), 2.0D);
			// what keeps a gift away for longer says so on every tick, and none slips through
			for (int tick = 0; tick < 6; tick++) {
				NativeGifts.withhold(user, NativeGift.RESISTANCE, 2);
				user.baseTick();
				helper.assertTrue(NativeGifts.level(user, NativeGift.RESISTANCE) == 0, "withheld on every tick, it is back after " + tick);
			}
			user.baseTick();
			helper.assertTrue(NativeGifts.level(user, NativeGift.RESISTANCE) == 4, "what is no longer withheld has not come back");

			pillarMan.setStoneFormEnabled(false);
			power.tick();
			helper.assertTrue(lost(user, blow) == bare && lost(user, user.damageSources().onFire()) > 0.0F,
					"the protection outlasts the stone form");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whatIsLentRunsOutLikeAnEffectAndTheStrongestCounts(GameTestHelper helper) {
		Player user = player(helper);
		try {
			double plain = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
			NativeGifts.lend(user, WEAK_LENDER, NativeGift.SPEED, 1, 40);
			NativeGifts.lend(user, STRONG_LENDER, NativeGift.SPEED, 2, 3);
			same(helper, "speed of two lenders", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D);
			user.addEffect(new MobEffectInstance(MobEffects.LUCK, 3));
			for (int tick = 0; tick < 3; tick++) {
				same(helper, "speed after " + tick + " ticks", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D);
				helper.assertTrue(user.hasEffect(MobEffects.LUCK), "fixture: the effect is over after " + tick + " ticks");
				user.baseTick();
			}
			helper.assertTrue(!user.hasEffect(MobEffects.LUCK), "fixture: an effect of 3 ticks lasts longer");
			same(helper, "speed once the stronger loan is over", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.2D);
			helper.assertTrue(NativeGifts.takeBack(user, WEAK_LENDER) && !NativeGifts.takeBack(user, WEAK_LENDER),
					"what was lent could not be taken back once");
			same(helper, "speed at the end", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain);
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anEffectsNumbersAreLentWithoutItAndAddToEverything(GameTestHelper helper) {
		Player user = player(helper);
		try {
			double plain = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
			NativeGifts.lend(user, STRONG_LENDER, NativeGift.SPEED, 2, 40);
			NativeGifts.lendModifiers(user, WEAK_LENDER, MobEffects.MOVEMENT_SPEED, 1, 3);
			same(helper, "speed with an effect's numbers beside a gift", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D * 1.2D);
			helper.assertTrue(user.getActiveEffects().isEmpty(), "the numbers came with the effect: " + user.getActiveEffects());
			NativeGifts.lendModifiers(user, STRONG_LENDER, MobEffects.LUCK, 3, 2);
			helper.assertTrue(NativeGifts.lentLevel(user, MobEffects.LUCK) == 3 && NativeGifts.lentLevel(user, MobEffects.UNLUCK) == 0,
					"the level lent is " + NativeGifts.lentLevel(user, MobEffects.LUCK));
			// the same effect, drunk and over, has an own modifier and leaves the lent one alone
			user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200));
			user.removeEffect(MobEffects.MOVEMENT_SPEED);
			user.baseTick();
			NativeGifts.lendModifiers(user, WEAK_LENDER, MobEffects.MOVEMENT_SPEED, 2, 2);
			same(helper, "speed at the loan's new level", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D * 1.4D);
			Player likeness = player(helper);
			try {
				NativeGifts.copyLoans(user, likeness);
				same(helper, "speed of a likeness", likeness.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D * 1.4D);
				likeness.baseTick();
				likeness.baseTick();
				same(helper, "speed of a likeness once the loan is over", likeness.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D);
			}
			finally {
				likeness.discard();
			}
			user.baseTick();
			same(helper, "speed in the loan's last tick", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D * 1.4D);
			user.baseTick();
			same(helper, "speed once the loan is over", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D);
			helper.assertTrue(NativeGifts.lentLevel(user, MobEffects.LUCK) == 0, "a loan that is over still counts");
			NativeGifts.lendModifiers(user, STRONG_LENDER, MobEffects.MOVEMENT_SPEED, 1, 40);
			helper.assertTrue(NativeGifts.takeBack(user, STRONG_LENDER), "what was lent could not be taken back");
			same(helper, "speed at the end", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain);
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void josephRunsFasterFromWhoeverIsBehindHim(GameTestHelper helper) {
		Player user = player(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			HamonData hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			hamon.setHamonStatPoints(HamonStat.STRENGTH, HamonData.pointsAtLevel(41), true, true);
			hamon.setHamonStatPoints(HamonStat.CONTROL, HamonData.pointsAtLevel(23), true, true);
			helper.assertTrue(hamon.pickHamonTechnique(user, ModHamonSkills.CHARACTER_JOSEPH.get()), "fixture: no technique of Joseph's");
			user.setSprinting(true);
			power.tick();
			double alone = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
			helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
			power.tick();
			same(helper, "speed with somebody behind", user.getAttributeValue(Attributes.MOVEMENT_SPEED), alone * 1.4D);
			helper.assertTrue(!user.hasEffect(MobEffects.MOVEMENT_SPEED), "it still is a potion effect");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}


	/** The difficulty is set and restored in this call, no tick sees the change. */
	private static void onHard(GameTestHelper helper, Runnable scene) {
		MinecraftServer server = helper.getLevel().getServer();
		Difficulty before = helper.getLevel().getDifficulty();
		try {
			server.setDifficulty(Difficulty.HARD, true);
			scene.run();
			helper.succeed();
		}
		finally {
			server.setDifficulty(before, true);
		}
	}

	private static void becomeFullVampire(GameTestHelper helper, Player user) {
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		power.givePower(ModPlayerPowers.VAMPIRISM.get());
		BloodEconomy blood = VampirismState.get(user).blood();
		blood.setCurrent(blood.max());
		VampirismData vampire = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
		vampire.setVampireFullPower(true, user);
		power.tick();
		helper.assertTrue(vampire.bloodLevel(user) == 7, "fixture: the vampire's blood level is " + vampire.bloodLevel(user));
	}

	static void becomePillarMan(LivingEntity user) {
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		power.givePower(ModPlayerPowers.PILLAR_MAN.get());
		PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow().setEvolutionStage(PillarmanData.MAX_STAGE_LEVEL, user);
		power.tick();
	}

	private static float lost(LivingEntity target, DamageSource source) {
		target.setHealth(target.getMaxHealth());
		target.invulnerableTime = 0;
		target.hurt(source, 10.0F);
		return target.getMaxHealth() - target.getHealth();
	}

	private static double jump(LivingEntity being) {
		return being.getAttributeValue(Attributes.JUMP_STRENGTH) + being.getJumpBoostPower();
	}

	private static float dig(Player player) {
		return player.getDigSpeed(Blocks.STONE.defaultBlockState(), player.blockPosition().below());
	}

	private static void same(GameTestHelper helper, Player vampire, Player drinker, Holder<Attribute> attribute) {
		same(helper, attribute.getRegisteredName(), vampire.getAttributeValue(attribute), drinker.getAttributeValue(attribute));
	}

	private static void same(GameTestHelper helper, String what, double is, double shouldBe) {
		helper.assertTrue(Math.abs(is - shouldBe) < EPSILON, what + ": " + is + " instead of " + shouldBe);
	}

	private static Player player(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 2)));
		player.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		player.setNoGravity(true);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the test player");
		return player;
	}
}
