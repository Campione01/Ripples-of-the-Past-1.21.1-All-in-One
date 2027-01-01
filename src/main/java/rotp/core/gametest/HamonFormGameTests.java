package rotp.core.gametest;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.hamon.HamonForm;
import rotp.core.api.hamon.HamonForms;
import rotp.core.api.history.ProofItems;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.ClHamonBarPacket;
import rotp.core.impl.powers.hamon.ClHamonPickTechniquePacket;
import rotp.core.impl.powers.hamon.HamonCharge;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonSkillDefinition;
import rotp.core.impl.powers.hamon.HamonSkillDefinition.HamonSkillBranch;
import rotp.core.impl.powers.hamon.HamonUtil;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.ProjectileHamonChargeState;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.hamon.entity.HamonBlockChargeEntity;
import rotp.core.impl.powers.hamon.entity.HamonSendoOverdriveEntity;
import rotp.core.init.ModParticles;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.s2c.TrHamonParticlesPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A body that raises its Hamon (rotp.core.api.hamon.HamonForm): what holds while it does, and what is left afterwards. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HamonFormGameTests {
	private static final String RAISED = "jojo_ripples.hamon_form_test";
	private static final float FACTOR = 25.0F;
	private static final float LEAST_INFUSION = 50.0F;
	private static final int FULL_BAR_TICKS = 40;
	private static final String STRUCK_BY_THE_USER = "hamon_form_test.struck";
	private static final String STRUCK_FROM_AFAR = "hamon_form_test.struck_from_afar";
	private static final short KEY = 9;

	static {
		HamonForm raised = new HamonForm() {
			@Override
			public float strengthFactor(float levelFactor) {
				return FACTOR;
			}

			@Override
			public int selfBreathingTicks() {
				return FULL_BAR_TICKS;
			}

			@Override
			public boolean liftsTechniqueLimit() {
				return true;
			}

			@Override
			public boolean hasOwnAura() {
				return true;
			}

			@Override
			public ParticleOptions spark() {
				return ModParticles.HAMON_SPARK_SILVER.get();
			}

			@Override
			public void afterHit(LivingEntity user, LivingEntity target, Entity direct) {
				target.addTag(direct == user ? STRUCK_BY_THE_USER : STRUCK_FROM_AFAR);
			}

			@Override
			public boolean skipsHolding() {
				return true;
			}

			@Override
			public float sendoRadius(float ordinary) {
				return 9.0F;
			}

			@Override
			public int sendoWaves(int ordinary) {
				return 8;
			}

			@Override
			public int kickLandingWaves() {
				return 4;
			}

			@Override
			public float kickLandingRadius() {
				return 4.0F;
			}

			@Override
			public int shockTicks(int ordinary) {
				return 28_000;
			}

			@Override
			public int shockAmplifier(int ordinary) {
				return 4;
			}

			@Override
			public int hypnosisTicks(int ordinary) {
				return 64_000;
			}

			@Override
			public float infusionDamage(float ordinary) {
				return Math.max(ordinary, LEAST_INFUSION);
			}

			@Override
			public int infusionTicks(int ordinary) {
				return 802_183;
			}

			@Override
			public boolean infuses(BlockState state) {
				return state.is(Blocks.PUMPKIN);
			}

			@Override
			public int infusionShockTicks(int ordinary) {
				return 60;
			}

			@Override
			public boolean shotChargeWearsOff() {
				return false;
			}
		};
		HamonForms.register(JojoMod.resLoc("hamon_form_test"), user -> user.getTags().contains(RAISED) ? raised : null);
	}

	private HamonFormGameTests() {}

	/** Another class's scene: this Hamon user's body raises its Hamon as the ones here do. */
	static void raise(Player user) {
		user.addTag(RAISED);
		PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow().updateForm(user);
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void raisingTrainsEverythingButTheTechniques(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.hamon.raiseToFull(f.user);
			helper.assertTrue(f.hamon.getHamonStrengthLevel() == HamonData.MAX_STAT_LEVEL
					&& f.hamon.getHamonControlLevel() == HamonData.MAX_STAT_LEVEL
					&& f.hamon.getBreathingLevel() == HamonData.MAX_BREATHING_LEVEL,
					"Not trained to the end: " + f.hamon.getHamonStrengthLevel() + "/" + f.hamon.getHamonControlLevel()
							+ "/" + f.hamon.getBreathingLevel());
			List<String> wrong = ModHamonSkills.SKILL_DEFINITIONS.stream()
					.filter(skill -> f.hamon.isSkillUnlocked(skill.name()) == (skill.branch() == HamonSkillBranch.CHARACTER_TECHNIQUE))
					.map(HamonSkillDefinition::name).toList();
			helper.assertTrue(wrong.isEmpty(), "Base skills missing or techniques given: " + wrong);
			helper.assertTrue(f.hamon.getSkillPoints(HamonData.HamonStat.STRENGTH) == 0
					&& f.hamon.getSkillPoints(HamonData.HamonStat.CONTROL) == 0, "The base skills did not take exactly the points of the levels");
			helper.assertTrue(f.hamon.getEnergy() == 7000.0F && f.hamon.getMaxEnergy() == 7000.0F,
					"The bar is not full: " + f.hamon.getEnergy() + " of " + f.hamon.getMaxEnergy());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theFormsFactorStandsInPlaceOfTheLevels(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			Mob undead = f.target(EntityType.HUSK, 3);
			Mob living = f.target(EntityType.COW, 4);
			f.hamon.raiseToFull(f.user);
			assertDamage(helper, f.user, undead, 14.0F, "level 60, undead");
			assertDamage(helper, f.user, living, 2.8F, "level 60, living");

			f.setRaised(true);
			assertDamage(helper, f.user, undead, 50.0F, "raised, undead");
			TrHamonParticlesPacket spark = HamonAbilityHelpers.takeLastSparkEmitter();
			helper.assertTrue(spark != null && spark.intensity() <= TrHamonParticlesPacket.MAX_INTENSITY,
					"The sparks grew with the factor: " + spark);
			assertDamage(helper, f.user, living, 10.0F, "raised, living");
			helper.assertTrue(f.hamon.getStrengthLevelFactor() == HamonData.MAX_HAMON_STRENGTH_MULTIPLIER,
					"The factor for how much is drawn follows the form: " + f.hamon.getStrengthLevelFactor());

			f.setRaised(false);
			assertDamage(helper, f.user, undead, 14.0F, "form lost, undead");
		}
		helper.succeed();
	}

	private static void assertDamage(GameTestHelper helper, LivingEntity user, LivingEntity target, float expected, String what) {
		target.setHealth(target.getMaxHealth());
		float before = target.getHealth();
		HamonAbilityHelpers.hamonHurt(target, user, 2.0F);
		float dealt = before - target.getHealth();
		helper.assertTrue(Math.abs(dealt - expected) < 0.01F, what + ": 2 Hamon damage dealt " + dealt + ", expected " + expected);
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theRaisedBarFillsItselfWithoutBreath(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.hamon.raiseToFull(f.user);
			EntityActionAbility breath = (EntityActionAbility) f.power.getAbility("hamon_breath");
			helper.assertTrue(breath.isAbilityAvailable(f.power), "Fixture: an ordinary user has the breath");
			f.hamon.setEnergy(0.0F);
			f.tick(1);
			helper.assertTrue(f.hamon.getEnergy() == 0.0F, "Fixture: an ordinary bar filled by itself");

			f.user.addTag(RAISED);
			f.user.setAirSupply(-19);
			f.tick(FULL_BAR_TICKS - 1);
			helper.assertTrue(f.hamon.getEnergy() < f.hamon.getMaxEnergy(), "The bar was full before " + FULL_BAR_TICKS + " ticks");
			f.hamon.suffocateTick(0.5F);
			f.tick(1);
			helper.assertTrue(f.hamon.getEnergy() == 7000.0F && f.hamon.getBreathStability() == f.hamon.getMaxBreathStability(),
					"After " + FULL_BAR_TICKS + " ticks without air: energy " + f.hamon.getEnergy() + ", stability "
							+ f.hamon.getBreathStability() + " of " + f.hamon.getMaxBreathStability());
			helper.assertTrue(!breath.isAbilityAvailable(f.power), "The breath is still on the bar of a body that breathes by itself");

			f.hamon.consumeEnergy(7000.0F, f.user);
			helper.assertTrue(f.hamon.getEnergy() == 0.0F, "A technique did not cost what it costs");
			f.hamon.consumeEnergy(1000.0F, f.user);
			helper.assertTrue(f.hamon.getBreathStability() == f.hamon.getMaxBreathStability() && f.user.getAirSupply() < 0,
					"An empty bar took the breath of a body that breathes by itself");
			f.tick(FULL_BAR_TICKS);

			f.user.setAirSupply(f.user.getMaxAirSupply());
			f.setRaised(false);
			helper.assertTrue(f.hamon.getForm() == HamonForm.ORDINARY && f.hamon.getEnergy() == 7000.0F
					&& breath.isAbilityAvailable(f.power), "The lost form left " + f.hamon.getEnergy() + " energy");
			f.hamon.setEnergy(0.0F);
			f.tick(1);
			helper.assertTrue(f.hamon.getEnergy() == 0.0F, "The bar still fills itself without the form");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void techniquesBeyondTheLimitSleepWithoutTheForm(GameTestHelper helper) {
		List<String> own = List.of("hamon_cutter", "sendo_wave_kick", "tornado_overdrive");
		List<String> others = List.of("overdrive_barrage", "scarlet_overdrive", "bubble_launcher", "rebuff_overdrive");
		try (Fixture f = new Fixture(helper)) {
			f.setRaised(true);
			f.hamon.raiseToFull(f.user);
			helper.assertTrue(ClHamonPickTechniquePacket.pickFromClient(f.user, ModHamonSkills.CHARACTER_ZEPPELI.get().getRegistryKey()),
					"Could not pick Zeppeli");
			for (String technique : others) {
				helper.assertTrue(f.hamon.unlockSkill(f.power, technique), "The raised form was refused " + technique);
			}
			for (String technique : own) {
				helper.assertTrue(f.hamon.unlockSkill(f.power, technique), "The raised form was refused " + technique);
			}
			f.assertLearned(own, true, "raised");
			f.assertLearned(others, true, "raised");
			helper.assertTrue(f.power.getAbility("overdrive_barrage").isAbilityUnlocked(f.power), "The barrage was learned and cannot be used");

			f.setRaised(false);
			f.assertLearned(own, true, "form lost");
			f.assertLearned(others, false, "form lost");
			helper.assertTrue(!f.power.getAbility("overdrive_barrage").isAbilityUnlocked(f.power), "A sleeping technique can be used");
			helper.assertTrue(!f.hamon.unlockSkill(f.power, "overdrive_barrage") && f.hamon.getLearnedTechniqueSkillCount() == own.size(),
					"The limit did not come back with the ordinary Hamon");

			CompoundTag saved = f.hamon.serializeNBT(helper.getLevel().registryAccess());
			f.hamon.deserializeNBT(helper.getLevel().registryAccess(), saved);
			f.tick(1);
			f.assertLearned(others, false, "form lost, saved and loaded");
			f.setRaised(true);
			f.assertLearned(own, true, "raised again");
			f.assertLearned(others, true, "raised again");

			saved = f.hamon.serializeNBT(helper.getLevel().registryAccess());
			f.user.removeTag(RAISED);
			f.hamon.deserializeNBT(helper.getLevel().registryAccess(), saved);
			f.tick(1);
			f.assertLearned(others, false, "saved raised, loaded without the form");

			f.hamon.resetUnlockedSkills(f.power);
			f.setRaised(true);
			f.assertLearned(others, false, "all skills taken back");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theFirstTechniqueOfARaisedBodyPicksItsCharacter(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.hamon.raiseToFull(f.user);
			helper.assertTrue(!f.hamon.unlockSkill(f.power, "overdrive_barrage") && f.hamon.getCharacterTechnique() == null,
					"An ordinary user learned a technique without a character");
			f.setRaised(true);
			helper.assertTrue(!f.hamon.unlockSkill(f.power, "no_such_technique") && f.hamon.getCharacterTechnique() == null,
					"A name that is no technique picked a character");
			helper.assertTrue(f.hamon.unlockSkill(f.power, "overdrive_barrage")
					&& f.hamon.characterIs(ModHamonSkills.CHARACTER_JONATHAN.get())
					&& f.hamon.isSkillUnlocked("overdrive_barrage"),
					"The first technique did not pick Jonathan, but " + f.hamon.getCharacterTechniqueName());
			helper.assertTrue(f.hamon.unlockSkill(f.power, "hamon_cutter")
					&& f.hamon.characterIs(ModHamonSkills.CHARACTER_JONATHAN.get()), "The second technique changed the character");
			f.setRaised(false);
			helper.assertTrue(f.hamon.isSkillUnlocked("overdrive_barrage") && !f.hamon.isSkillUnlocked("hamon_cutter"),
					"The picked character's own technique does not stay with the ordinary Hamon");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theFormsAuraShowsAroundTheUseOfHamon(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.setRaised(true);
			f.hamon.raiseToFull(f.user);
			helper.assertTrue(!f.hamon.isFormAuraShown(), "A full bar alone shows the aura");

			f.hamon.setBarOpen(f.user, true);
			helper.assertTrue(f.trackerSeesAura(), "Others do not see the aura while the Hamon bar is open");
			f.hamon.setBarOpen(f.user, false);
			helper.assertTrue(!f.trackerSeesAura(), "The aura stays when the bar is closed");

			EntityActionInstance overdrive = ((EntityActionAbility) f.power.getAbility("turquoise_blue_overdrive"))
					.initActionOnAbilityUse(helper.getLevel(), f.user, f.user, null);
			LivingComponentAction component = LivingComponentAction.getComponent(f.user);
			component.setAction(overdrive, f.user, SyncType.NO_SYNC);
			component.setAction(null, SyncType.NO_SYNC);
			f.tick(HamonData.FORM_AURA_TICKS_AFTER_TECHNIQUE - 1);
			helper.assertTrue(f.hamon.isFormAuraShown() && f.trackerSeesAura(), "The aura is gone before its time");
			f.tick(1);
			helper.assertTrue(!f.hamon.isFormAuraShown() && !f.trackerSeesAura(), "The aura outlives its time");
		}
		helper.succeed();
	}

	/** The user's client tells once that the bar is open, and keeps its own Hamon while the server makes the user's anew. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theServerRemembersTheOpenBarThroughNewData(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.setRaised(true);
			f.hamon.raiseToFull(f.user);
			EntityStateRestore.Snapshot before = EntityStateRestore.capture(f.user);
			Map<String, Runnable> ways = new LinkedHashMap<>();
			// King Crimson's Epitaph pulls back like this; Mandom reads the power's own save into it once more
			ways.put("a rewind", () -> EntityStateRestore.restore(f.user, before, ProofItems.STAY));
			ways.put("a power read again", () -> f.power.deserializeNBT(f.user.registryAccess(), f.power.serializeNBT(f.user.registryAccess())));
			ways.put("an overwritten training", () -> PlayerPowerTransitions.exchangeArchived(f.power, f.power.getPowerType().getId(),
					PlayerPowerTransitions.snapshotCurrent(f.power).orElseThrow()).orElseThrow());

			List<String> forgotten = new ArrayList<>();
			ways.forEach((name, way) -> {
				HamonData old = f.hamon;
				f.clientTellsBar(true);
				helper.assertTrue(f.trackerSeesAura(), "Fixture: the client's word does not show the aura");
				way.run();
				f.findPower();
				helper.assertTrue(f.hamon != old, "Fixture: " + name + " made no new data");
				if (!f.trackerSeesAura()) {
					forgotten.add(name);
				}
				f.clientTellsBar(false);
				helper.assertTrue(!f.trackerSeesAura(), "The aura stays after " + name + " when the bar is closed");
			});
			helper.assertTrue(forgotten.isEmpty(), "Others no longer see the aura of the open bar after " + forgotten);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void heldTechniquesGoOffOnTheRaisedPress(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.hamon.raiseToFull(f.user);
			BlockPos floor = helper.absolutePos(new BlockPos(3, 1, 3));
			helper.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
			f.press("sendo_overdrive", InputMethod.CLICK, new ActionTarget(floor, Direction.UP));
			f.act(2);
			helper.assertTrue(f.waves().isEmpty(), "Fixture: an ordinary Sendo Overdrive went off on the press");
			f.stopActing();

			f.setRaised(true);
			f.press("sendo_overdrive", InputMethod.CLICK, new ActionTarget(floor, Direction.UP));
			f.act(2);
			List<HamonSendoOverdriveEntity> waves = f.waves();
			helper.assertTrue(waves.size() == 1 && waves.get(0).radius == 9.0F
					&& waves.get(0).saveWithoutId(new CompoundTag()).getInt("WavesToAdd") == 8
					&& waves.get(0).sparksAngle == (float) Math.PI * 2.0F && f.hamon.getEnergy() == 6100.0F,
					"Raised Sendo Overdrive on the press: " + waves.size() + " waves entities, energy " + f.hamon.getEnergy());
			f.stopActing();

			f.hamon.setEnergy(7000.0F);
			Mob wolf = f.target(EntityType.WOLF, 2);
			f.press("hypnosis", InputMethod.HOLD, new ActionTarget(wolf));
			f.act(2);
			MobEffectInstance hypnosis = wolf.getEffect(ModStatusEffects.HYPNOSIS);
			helper.assertTrue(hypnosis != null && hypnosis.getDuration() == 64_000 && f.hamon.getEnergy() == 6100.0F,
					"Raised hypnosis on the press: " + hypnosis + ", energy " + f.hamon.getEnergy());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void theFormsValuesReachShockKickAndInfusions(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.hamon.raiseToFull(f.user);
			BlockPos pumpkin = helper.absolutePos(new BlockPos(3, 2, 1));
			helper.getLevel().setBlockAndUpdate(pumpkin, Blocks.PUMPKIN.defaultBlockState());
			helper.assertTrue(!f.press("plant_infusion", InputMethod.CLICK, new ActionTarget(pumpkin, Direction.UP)),
					"Fixture: ordinary Hamon infuses a pumpkin");
			f.setRaised(true);

			helper.assertTrue(f.press("plant_infusion", InputMethod.CLICK, new ActionTarget(pumpkin, Direction.UP)),
					"The form's living block was refused");
			f.act(3);
			List<HamonBlockChargeEntity> charges = helper.getLevel().getEntitiesOfClass(HamonBlockChargeEntity.class, new AABB(pumpkin));
			helper.assertTrue(charges.size() == 1, "The pumpkin holds " + charges.size() + " charges");
			CompoundTag charge = charges.get(0).saveWithoutId(new CompoundTag()).getCompound("HamonCharge");
			helper.assertTrue(charge.getInt("ChargeTicksInitial") == 802_183 && charge.getFloat("Charge") == LEAST_INFUSION
					&& "jojo_ripples:hamon_spark_silver".equals(charge.getString("Spark"))
					&& HamonCharge.fromNBT(charge).toNBT().equals(charge), "The charge does not keep the form's values: " + charge);
			charges.get(0).discard();
			f.stopActing();

			Mob cow = f.target(EntityType.COW, 4);
			f.hamon.setEnergy(7000.0F);
			f.press("hamon_shock", InputMethod.CLICK, new ActionTarget(cow));
			f.act(11);
			MobEffectInstance shock = cow.getEffect(ModStatusEffects.HAMON_SHOCK);
			helper.assertTrue(shock != null && shock.getDuration() == 28_000 && shock.getAmplifier() == 4 && f.hamon.getEnergy() == 0.0F,
					"Raised shock: " + shock + ", energy " + f.hamon.getEnergy());
			f.stopActing();

			f.hamon.learnSkill(ModHamonSkills.SENDO_WAVE_KICK.get());
			f.hamon.setEnergy(7000.0F);
			f.user.setOnGround(true);
			f.press("sendo_wave_kick", InputMethod.CLICK, ActionTarget.EMPTY);
			f.act(3);
			helper.assertTrue(f.waves().isEmpty(), "The kick sent its wave before it landed");
			f.user.setOnGround(true);
			f.act(1);
			List<HamonSendoOverdriveEntity> waves = f.waves();
			helper.assertTrue(waves.size() == 1 && waves.get(0).radius == 4.0F
					&& f.user.blockPosition().below().equals(waves.get(0).getTargetedBlockPos()),
					"The landed kick sent " + waves.size() + " waves");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void theFormFollowsItsHitsAndItsShots(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			Mob undead = f.target(EntityType.HUSK, 3);
			f.hamon.raiseToFull(f.user);
			HamonAbilityHelpers.hamonHurt(undead, f.user, 1.0F);
			helper.assertTrue(!undead.getTags().contains(STRUCK_BY_THE_USER), "Fixture: an ordinary hit told the form");
			f.setRaised(true);
			HamonAbilityHelpers.takeLastSparkEmitter();
			HamonAbilityHelpers.hamonHurtWithParticles(undead, f.user, 1.0F, ModParticles.HAMON_SPARK_YELLOW.get(), 1);
			TrHamonParticlesPacket spark = HamonAbilityHelpers.takeLastSparkEmitter();
			helper.assertTrue(undead.getTags().contains(STRUCK_BY_THE_USER) && spark != null
					&& spark.particle() == ModParticles.HAMON_SPARK_SILVER.get(), "A raised hit: tags " + undead.getTags() + ", spark " + spark);

			Arrow arrow = new Arrow(helper.getLevel(), f.user, new ItemStack(Items.ARROW), null);
			HamonUtil.tryChargeProjectile(arrow);
			ProjectileHamonChargeState charge = ProjectileHamonChargeState.get(arrow);
			float fresh = charge.getHamonDamage();
			for (int i = 0; i < 40; i++) {
				charge.tick();
			}
			helper.assertTrue(fresh == 4.5F && charge.hasHamonCharge() && charge.getHamonDamage() == fresh,
					"The raised shot lost its charge in flight: " + fresh + " then " + charge.getHamonDamage());
			charge.onTargetHit(new EntityHitResult(undead));
			helper.assertTrue(undead.getTags().contains(STRUCK_FROM_AFAR), "The shot's hit did not tell the form");
		}
		helper.succeed();
	}

	private static final class Fixture implements AutoCloseable {
		final GameTestHelper helper;
		final Player user;
		PlayerPower power;
		HamonData hamon;

		Fixture(GameTestHelper helper) {
			this.helper = helper;
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			user.moveTo(pos.x, pos.y, pos.z, 0, 0);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Hamon user");
			PowerClass.PLAYER_POWER.attachGet(user).setPowerType(ModPlayerPowers.HAMON.get());
			findPower();
		}

		void findPower() {
			power = PlayerPower.get(user);
			hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
		}

		void clientTellsBar(boolean open) {
			IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
					new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
						if (method.getName().equals("player")) {
							return user;
						}
						throw new UnsupportedOperationException(method.getName());
					});
			new ClHamonBarPacket.Handler(JojoMod.resLoc("cl_hamon_bar")).handle(new ClHamonBarPacket(open), context);
		}

		Mob target(EntityType<? extends Mob> type, int z) {
			Mob target = helper.spawnWithNoFreeWill(type, new BlockPos(3, 2, z));
			target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0D);
			target.setHealth(target.getMaxHealth());
			return target;
		}

		/** The key's press with this under the crosshair; whether it was accepted. */
		boolean press(String name, InputMethod method, ActionTarget aim) {
			LivingComponentAction.getComponent(user).entityAim.setTarget(aim);
			AvailableAbilities available = new AvailableAbilities();
			available.update(power, power.getMoveset());
			AvailableAbilities.AbilityConditionCheck slot = available.getContextVariationContainer(name);
			helper.assertTrue(slot != null, name + " is not on the bar");
			if (!AbilityInput.withConditionCheck(slot, user, method)) {
				return false;
			}
			AbilityInput.keyPress(KEY, slot.ability, user, null, method, 0, BufferingState.clickOnly(), slot.ability.getAbilityId());
			return true;
		}

		/** The action's own ticks, without those of the power (no energy comes back). */
		void act(int ticks) {
			for (int i = 0; i < ticks; i++) {
				user.tickCount++;
				LivingComponentAction.getComponent(user).tick();
			}
		}

		void stopActing() {
			AbilityInput.keyRelease(KEY, user);
			LivingComponentAction.getComponent(user).setAction(null, SyncType.NO_SYNC);
			waves().forEach(Entity::discard);
		}

		List<HamonSendoOverdriveEntity> waves() {
			return helper.getLevel().getEntitiesOfClass(HamonSendoOverdriveEntity.class, user.getBoundingBox().inflate(8.0D));
		}

		void setRaised(boolean raised) {
			if (raised) {
				user.addTag(RAISED);
			}
			else {
				user.removeTag(RAISED);
			}
			tick(1);
		}

		void tick(int count) {
			for (int i = 0; i < count; i++) {
				hamon.tick(power);
			}
		}

		void assertLearned(List<String> techniques, boolean learned, String when) {
			for (String technique : techniques) {
				helper.assertTrue(hamon.isSkillUnlocked(technique) == learned, when + ": " + technique + " learned = " + !learned);
			}
		}

		boolean trackerSeesAura() {
			FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
			hamon.toBuf(buf, true);
			HamonData tracker = new HamonData();
			tracker.fromBuf(buf, true);
			helper.assertTrue(!buf.isReadable(), "The tracking sync left bytes unread");
			tracker.updateForm(user);
			return tracker.isFormAuraShown();
		}

		@Override
		public void close() {
			stopActing();
			user.discard();
		}
	}
}
