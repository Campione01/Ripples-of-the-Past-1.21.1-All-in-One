package rotp.core.gametest;

import java.util.List;

import rotp.core.api.hamon.HamonForm;
import rotp.core.api.hamon.HamonForms;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.ClHamonPickTechniquePacket;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonSkillDefinition;
import rotp.core.impl.powers.hamon.HamonSkillDefinition.HamonSkillBranch;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.s2c.TrHamonParticlesPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A body that raises its Hamon (rotp.core.api.hamon.HamonForm): what holds while it does, and what is left afterwards. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HamonFormGameTests {
	private static final String RAISED = "jojo_ripples.hamon_form_test";
	private static final float FACTOR = 100.0F;
	private static final int FULL_BAR_TICKS = 40;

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
		};
		HamonForms.register(JojoMod.resLoc("hamon_form_test"), user -> user.getTags().contains(RAISED) ? raised : null);
	}

	private HamonFormGameTests() {}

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
			assertDamage(helper, f.user, undead, 200.0F, "raised, undead");
			TrHamonParticlesPacket spark = HamonAbilityHelpers.takeLastSparkEmitter();
			helper.assertTrue(spark != null && spark.intensity() <= TrHamonParticlesPacket.MAX_INTENSITY,
					"The sparks grew with the factor: " + spark);
			assertDamage(helper, f.user, living, 40.0F, "raised, living");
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

	private static final class Fixture implements AutoCloseable {
		final GameTestHelper helper;
		final Player user;
		final PlayerPower power;
		final HamonData hamon;

		Fixture(GameTestHelper helper) {
			this.helper = helper;
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			user.moveTo(pos.x, pos.y, pos.z, 0, 0);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Hamon user");
			power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
		}

		Mob target(EntityType<? extends Mob> type, int z) {
			Mob target = helper.spawnWithNoFreeWill(type, new BlockPos(3, 2, z));
			target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0D);
			return target;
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
			user.discard();
		}
	}
}
