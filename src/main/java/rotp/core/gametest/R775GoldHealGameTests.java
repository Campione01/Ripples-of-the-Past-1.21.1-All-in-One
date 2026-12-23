package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.JojoModLivingVariables;
import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.api.healing.GoldExperienceHealKind;
import rotp.core.api.healing.GoldExperienceLivingHealContext;
import rotp.core.api.healing.GoldExperienceLivingHealExtension;
import rotp.core.api.healing.GoldExperienceLivingHealExtensions;
import rotp.core.client.ui.text.StandSkillText;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GEBodyTissueItem;
import rotp.core.impl.stands.goldexperience.GoldExperienceHealAbility;
import rotp.core.init.ModItemDataComponents;
import rotp.core.init.ModItems;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class R775GoldHealGameTests {
	private static final String UNREGISTERED = "r775_unregistered_condition";
	private static final String HEALABLE = "r775_registered_condition";

	private R775GoldHealGameTests() {}

	@GameTest(template = "empty")
	public static void geNamesItsHealApartFromCrazyDiamonds(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			for (String stuck : List.of("", ".arrow", ".knife")) {
				assertHealName(helper, scene.power, stuck, "jojo_ripples.ability.gold_experience.heal" + stuck);
			}
			assertHealCard(helper, scene.power, "jojo_ripples.skill.gold_experience.heal");
		}
		EmptyStaminaBarScene other = new EmptyStaminaBarScene(helper);
		try {
			other.start("crazy_diamond", 0, 3, "heal");
			assertHealName(helper, other.power, "", "jojo_ripples.ability.heal");
			assertHealCard(helper, other.power, "jojo_ripples.skill.heal");
		}
		finally {
			other.close();
		}
		helper.succeed();
	}

	private static void assertHealName(GameTestHelper helper, StandPower power, String postfix, String key) {
		String name = power.getAbility("heal").getTranslationKey(postfix);
		helper.assertTrue(name.equals(key) && Language.getInstance().has(key),
				"Expected the name " + key + " with words in the language file, got " + name);
	}

	private static void assertHealCard(GameTestHelper helper, StandPower power, String key) {
		StandUnlockableSkill heal = StandUnlockableSkill.startingAbility("heal");
		Component name = StandSkillText.text(power, null, heal, "");
		Component desc = StandSkillText.desc(power, null, heal);
		Component controls = StandSkillText.controls(power, null, heal);
		helper.assertTrue(says(name, key) && says(desc, key + ".desc") && says(controls, key + ".controls"),
				"Expected the card of " + key + ", got " + name + ", " + desc + ", " + controls);
	}

	private static boolean says(Component line, String key) {
		return line.getContents() instanceof TranslatableContents text && text.getKey().equals(key) && Language.getInstance().has(key);
	}

	@GameTest(template = "empty")
	public static void geFullHealthRequiresConditionAndMaterial(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Player user = scene.user;
			user.addTag(UNREGISTERED);
			helper.assertTrue(!scene.canHeal("heal"), "Full health alone offered a heal");
			try (Probe probe = new Probe(user, user)) {
				helper.assertTrue(scene.canHeal("heal"), "A full-health condition was ignored");
				user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				helper.assertTrue(!scene.canHeal("heal"), "A condition bypassed the material requirement");
				scene.perform("heal");
				helper.assertTrue(probe.calls.isEmpty() && !user.hasEffect(MobEffects.REGENERATION)
						&& user.getTags().contains(HEALABLE),
						"A failed material spend granted a living heal");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void geSelfHealNotifiesAfterSpending(GameTestHelper helper) {
		try (Scene scene = new Scene(helper); Probe probe = new Probe(scene.user, scene.user)) {
			scene.user.addTag(UNREGISTERED);
			scene.perform("heal");
			probe.assertSingle(helper, GoldExperienceHealKind.SELF);
			helper.assertTrue(scene.user.getTags().contains(UNREGISTERED), "A heal erased an unregistered condition");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void geOtherHealRepairsThroughRegenCap(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			LivingEntity target = scene.aimAtPig();
			target.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 3));
			helper.assertTrue(!scene.canHeal("heal_other"), "An ordinary heal passed the regeneration cap");
			try (Probe probe = new Probe(target, scene.user)) {
				helper.assertTrue(scene.canHeal("heal_other"), "The regeneration cap hid a healable condition");
				scene.perform("heal_other");
				probe.assertSingle(helper, GoldExperienceHealKind.OTHER);
				helper.assertTrue(target.getEffect(MobEffects.REGENERATION).getAmplifier() == 3,
						"The extension raised regeneration above the cap");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void geArrowRemovalSkipsLivingHeal(GameTestHelper helper) {
		try (Scene scene = new Scene(helper); Probe probe = new Probe(scene.user, scene.user)) {
			scene.user.setArrowCount(1);
			scene.perform("heal");
			helper.assertTrue(scene.user.getArrowCount() == 0 && scene.user.getOffhandItem().getCount() == 1
					&& probe.calls.isEmpty(), "Arrow removal granted a material heal or spent its material");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void geDyingBodySkipsLivingExtension(GameTestHelper helper) {
		try (Scene scene = new Scene(helper); Probe probe = new Probe(scene.user, scene.user)) {
			JojoModLivingVariables.get(scene.user).setDyingBodyTimer(24000);
			scene.user.setHealth(10);
			scene.perform("heal");
			helper.assertTrue(scene.user.getHealth() == 12 && probe.calls.isEmpty() && scene.user.getTags().contains(HEALABLE),
					"A dying body must receive only its existing two points of healing");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void geTissueNotifiesOnlyOnActualHeal(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			helper.assertTrue(!scene.power.getCurTypeData()._lockedAbilities.contains("healing_item"),
					"The tissue creator has not unlocked healing_item");
			Player recipient = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			recipient.copyPosition(scene.user);
			helper.assertTrue(scene.level.addFreshEntity(recipient), "Could not add the tissue recipient");
			try (Probe probe = new Probe(recipient, scene.user)) {
				recipient.setHealth(10);
				ItemStack orphan = new ItemStack(ModItems.GE_BODY_TISSUE.get());
				orphan.set(ModItemDataComponents.GE_USER.get(), UUID.fromString("7ef022b8-ecb1-45d6-b2a6-b9537707f845"));
				useTissue(helper, recipient, orphan);
				helper.assertTrue(probe.calls.isEmpty() && !recipient.hasEffect(MobEffects.REGENERATION),
						"A missing creator produced a tissue heal");
				ItemStack tissue = new ItemStack(ModItems.GE_BODY_TISSUE.get());
				GEBodyTissueItem.onCreated(scene.power, tissue);
				useTissue(helper, recipient, tissue);
				probe.assertSingle(helper, GoldExperienceHealKind.BODY_TISSUE);
			}
			finally {
				recipient.discard();
			}
			try (Probe probe = new Probe(scene.user, scene.user)) {
				useTissue(helper, scene.user, new ItemStack(ModItems.GE_BODY_TISSUE.get()));
				probe.assertSingle(helper, GoldExperienceHealKind.BODY_TISSUE);
			}
		}
		helper.succeed();
	}

	private static void useTissue(GameTestHelper helper, Player user, ItemStack tissue) {
		user.setItemInHand(InteractionHand.MAIN_HAND, tissue);
		helper.assertTrue(tissue.use(helper.getLevel(), user, InteractionHand.MAIN_HAND).getResult() == InteractionResult.CONSUME
				&& tissue.isEmpty(), "Tissue was not consumed");
	}

	@GameTest(template = "empty")
	public static void geSoulRespectsRevivalPreflight(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			LivingEntity target = scene.dyingWithSoul();
			helper.assertTrue(scene.canHeal("heal_other"), "An ordinary soul was refused");
			R775RevivalFixtures.block(target, LivingRevivalKind.GOLD_EXPERIENCE_SOUL);
			helper.assertTrue(!scene.canHeal("heal_other"), "A blocked soul passed the ability check");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void geSoulRechecksBlockerAtCommit(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			LivingEntity blocked = scene.dyingWithSoul();
			helper.assertTrue(scene.canHeal("heal_other"), "The soul must pass before the late block");
			R775RevivalFixtures.block(blocked, LivingRevivalKind.GOLD_EXPERIENCE_SOUL);
			// The action repeats preflight. Enter the commit itself to test its independent late veto.
			helper.assertTrue(!commitSoul(blocked, scene.power) && blocked.getHealth() == 0 && blocked.deathTime == 6
					&& !JojoModLivingVariables.get(blocked).isDyingBody(), "A blocked soul was revived at commit");
			LivingEntity allowed = scene.dyingWithSoul();
			try (Probe probe = new Probe(allowed, scene.user)) {
				scene.perform("heal_other");
				helper.assertTrue(allowed.getHealth() == allowed.getMaxHealth() && allowed.deathTime == 0
						&& JojoModLivingVariables.get(allowed).getDyingBodyTicksLeft() == 24000,
						"An unblocked soul did not revive");
				helper.assertTrue(probe.calls.isEmpty() && scene.user.getOffhandItem().getCount() == 1,
						"Resurrection triggered a material heal");
			}
		}
		helper.succeed();
	}

	private static boolean commitSoul(LivingEntity target, StandPower power) {
		try {
			var commit = GoldExperienceHealAbility.class.getDeclaredMethod("applyGoldExperienceDeadTargetHeal",
					LivingEntity.class, StandPower.class);
			commit.setAccessible(true);
			return (boolean) commit.invoke(null, target, power);
		}
		catch (ReflectiveOperationException error) {
			throw new IllegalStateException(error);
		}
	}

	/** A registered provider with a condition scoped to one synchronous test and one target. */
	private static final class Probe implements AutoCloseable {
		private static final ThreadLocal<Probe> ACTIVE = new ThreadLocal<>();
		static {
			GoldExperienceLivingHealExtensions.register(JojoMod.resLoc("test/r775_ge"), new GoldExperienceLivingHealExtension() {
				@Override
				public boolean hasHealableCondition(LivingEntity target, LivingEntity healer) {
					Probe probe = ACTIVE.get();
					return probe != null && probe.target == target && probe.healer == healer && target.getTags().contains(HEALABLE);
				}

				@Override
				public void afterLivingHeal(GoldExperienceLivingHealContext context) {
					Probe probe = ACTIVE.get();
					if (probe != null) {
						probe.calls.add(context);
						context.target().removeTag(HEALABLE);
						probe.spent = context.kind() == GoldExperienceHealKind.BODY_TISSUE
								? context.target().getMainHandItem().isEmpty() : context.healer().getOffhandItem().isEmpty();
						probe.regenerated = context.target().hasEffect(MobEffects.REGENERATION);
					}
				}
			});
		}

		final LivingEntity target;
		final LivingEntity healer;
		final List<GoldExperienceLivingHealContext> calls = new ArrayList<>();
		boolean spent;
		boolean regenerated;

		Probe(LivingEntity target, LivingEntity healer) {
			this.target = target;
			this.healer = healer;
			target.addTag(HEALABLE);
			ACTIVE.set(this);
		}

		void assertSingle(GameTestHelper helper, GoldExperienceHealKind kind) {
			helper.assertTrue(calls.equals(List.of(new GoldExperienceLivingHealContext(target, healer, kind))),
					"Expected one " + kind + " callback with the correct participants, got " + calls);
			helper.assertTrue(spent && regenerated && !target.getTags().contains(HEALABLE),
					"Callback failed to repair the condition after material spend and regeneration");
		}

		@Override
		public void close() {
			ACTIVE.remove();
			target.removeTag(HEALABLE);
		}
	}

	private static final class Scene implements AutoCloseable {
		final EmptyStaminaBarScene standScene;
		final GameTestHelper helper;
		final ServerLevel level;
		final Player user;
		final StandPower power;

		Scene(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			standScene = new EmptyStaminaBarScene(helper);
			try {
				standScene.start("gold_experience", 0, 3, "heal", "heal_other");
				standScene.power.getCurTypeData()._lockedAbilities.remove("healing_item");
				user = standScene.user;
				power = standScene.power;
				user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COBBLESTONE));
				standScene.trackSpawns(entity -> entity instanceof SoulEntity || entity.getType() == EntityType.PIG);
			}
			catch (RuntimeException | Error failure) {
				close();
				throw failure;
			}
		}

		LivingEntity aimAtPig() {
			var pig = EntityType.PIG.create(level);
			helper.assertTrue(pig != null, "Could not create target");
			pig.moveTo(user.getX(), user.getY(), user.getZ() + 2);
			helper.assertTrue(level.addFreshEntity(pig), "Could not add target");
			LivingComponentAction.getComponent(user).entityAim.setTarget(new ActionTarget(pig));
			return pig;
		}

		LivingEntity dyingWithSoul() {
			LivingEntity target = aimAtPig();
			target.setHealth(0);
			target.deathTime = 6;
			// At 20 ticks left GE always succeeds, without the ordinary 20% roll.
			helper.assertTrue(level.addFreshEntity(new SoulEntity(level, target, 20)), "Could not add soul");
			return target;
		}

		boolean canHeal(String name) {
			return power.getAbility(name).checkSpecificConditions(power).isPositive();
		}

		void perform(String name) {
			var ability = (EntityActionType) power.getAbility(name);
			var action = ability.initActionOnAbilityUse(level, user, standScene.stand, null);
			var component = LivingComponentAction.getComponent(standScene.stand);
			component.setAction(action, user, SyncType.NO_SYNC);
			helper.assertTrue(component.getAction() == action, "Could not start " + name);
			action.actionPerformStart();
		}

		@Override
		public void close() {
			standScene.close();
		}
	}
}
