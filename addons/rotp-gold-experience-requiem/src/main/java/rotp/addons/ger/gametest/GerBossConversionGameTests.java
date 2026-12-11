package rotp.addons.ger.gametest;

import com.google.gson.JsonObject;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandTuning;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerBossConversionGameTests {
    private GerBossConversionGameTests() {}

    @GameTest(template = "empty", batch = "ger_creatures")
    public static void requiemTurnsANetherStarIntoAWither(GameTestHelper helper) {
        convert(helper, Items.NETHER_STAR, EntityType.WITHER, 112);
    }

    @GameTest(template = "empty", batch = "ger_creatures")
    public static void requiemTurnsADragonHeadIntoAnEnderDragon(GameTestHelper helper) {
        convert(helper, Items.DRAGON_HEAD, EntityType.ENDER_DRAGON, 600);
    }

    @GameTest(template = "empty", batch = "ger_creatures")
    public static void requiemNeedsAnEmptyLifeformBudgetToConvertABoss(GameTestHelper helper) {
        try (GerMeleeGameTestScene scene = new GerMeleeGameTestScene(helper, "creatures/conversion/occupied-budget")) {
            Actor requiem = scene.actor();
            press(scene, requiem, Items.DIRT, "minecraft:chicken");
            helper.assertTrue(LifeformBudgets.of(requiem.power()).used() == 1,
                    "The forming chicken must occupy one lifeform point");

            requiem.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.NETHER_STAR));
            var create = requiem.power().getAbility("create_lifeform");
            var condition = create.checkSpecificConditions(requiem.power());
            Component expected = Component.translatable("jojo.message.action_condition.ge_points_boss_empty");
            helper.assertTrue(!condition.isPositive() && expected.equals(condition.getWarning()),
                    "Boss conversion must require an empty budget even when only one point is used");

            // Call the conversion directly to exercise its own budget check.
            create.onClick(scene.level, requiem.user(), null);
            helper.assertTrue(requiem.user().getOffhandItem().is(Items.NETHER_STAR)
                            && LifeformBudgets.of(requiem.power()).used() == 1,
                    "The blocked boss conversion spent its source or reserved points");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ger_creatures_ordinary_formation")
    public static void requiemOrdinaryFormationKeepsTheCreationFormula(GameTestHelper helper) {
        try (GerMeleeGameTestScene scene = new GerMeleeGameTestScene(helper, "creatures/conversion/ordinary")) {
            Actor requiem = scene.actor();
            StandTuning tuning = configureBossCap(requiem, 1);
            try {
                GETransformationEntity forming = press(scene, requiem, Items.DIRT, "minecraft:pig");
                Entity target = forming.getTransformationTarget();
                helper.assertTrue(target != null && target.getType() == EntityType.PIG,
                        "Create Lifeform must use the selected ordinary form");
                int formula = GoldExperienceCreateLifeformAbility.getTicksToCreate(requiem.user(), requiem.power(), target);
                helper.assertTrue(formula > 1, "The ordinary fixture must take longer than the configured boss cap");
                assertFormation(helper, requiem, forming, formula);
                scene.log("ordinaryFormulaTicks=" + formula);
            }
            finally {
                tuning.restoreDefaults();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ger_creatures_formation_config")
    public static void requiemReadsItsConfiguredBossFormationMaxTicks(GameTestHelper helper) {
        try (GerMeleeGameTestScene scene = new GerMeleeGameTestScene(helper, "creatures/conversion/configured")) {
            Actor requiem = scene.actor();
            StandTuning tuning = configureBossCap(requiem, 240);
            try {
                GETransformationEntity forming = press(scene, requiem, Items.DRAGON_HEAD, "minecraft:pig");
                Entity target = forming.getTransformationTarget();
                helper.assertTrue(target != null && target.getType() == EntityType.ENDER_DRAGON,
                        "The config must still produce the dragon");
                assertFormation(helper, requiem, forming, 240);
                scene.log("configuredFormationTicks=" + forming.getDuration());
            }
            finally {
                tuning.restoreDefaults();
            }
        }
        helper.succeed();
    }

    private static StandTuning configureBossCap(Actor actor, int ticks) {
        StandTuning tuning = actor.type().getTuning();
        JsonObject special = new JsonObject();
        special.addProperty("bossFormationMaxTicks", ticks);
        JsonObject tuningInput = new JsonObject();
        tuningInput.add(StandTuning.SPECIAL, special);
        tuning.applyConfig(tuningInput);
        return tuning;
    }

    private static void convert(GameTestHelper helper, Item item, EntityType<?> expected, int ticks) {
        try (GerMeleeGameTestScene scene = new GerMeleeGameTestScene(helper,
                "creatures/conversion/" + BuiltInRegistries.ITEM.getKey(item))) {
            Actor requiem = scene.actor();
            GETransformationEntity forming = press(scene, requiem, item, "minecraft:pig");
            Entity target = forming.getTransformationTarget();
            helper.assertTrue(target instanceof Mob && target.getType() == expected
                            && forming.getSourceItemView().is(item) && requiem.user().getOffhandItem().isEmpty(),
                    "The source was not consumed into the expected boss lifeform");
            assertBossPoints(helper, requiem);
            assertFormation(helper, requiem, forming, ticks);
            scene.log("formationTicks=" + forming.getDuration() + " result=" + BuiltInRegistries.ENTITY_TYPE.getKey(expected));
            forming.tickCount = forming.getDuration();
            forming.tick();
            requiem.power().userStandEffects.tick();
            helper.assertTrue(scene.level.getEntity(target.getUUID()) == target
                            && CreatureBonds.isBondedTo((Mob) target, requiem.user().getUUID()),
                    "The completed boss was not a counted lifeform");
            assertBossPoints(helper, requiem);
            target.discard();

            Actor goldExperience = scene.standUser(scene.origin.add(0, 0, 4), 0, ModStands.GOLD_EXPERIENCE.get(), true);
            Entity ordinary = press(scene, goldExperience, item, "minecraft:pig").getTransformationTarget();
            helper.assertTrue(ordinary != null && !BossLikeEntities.is(ordinary),
                    "Gold Experience used a Requiem-only boss conversion");
        }
        helper.succeed();
    }

    private static void assertBossPoints(GameTestHelper helper, Actor actor) {
        var budget = LifeformBudgets.of(actor.power());
        helper.assertTrue(budget.used() == 90 && budget.remaining() == 0,
                "A Requiem boss must occupy the full point budget: " + budget);
    }

    private static void assertFormation(GameTestHelper helper, Actor actor, GETransformationEntity forming, int ticks) {
        int cooldown = Math.max(1, ticks / 2);
        helper.assertTrue(forming.getDuration() == ticks,
                "Expected formation " + ticks + " ticks, got " + forming.getDuration());
        helper.assertTrue(forming.actionCooldown == cooldown && actor.power().getAbilityCooldown("create_lifeform") == cooldown,
                "Expected half-formation cooldown " + cooldown + ", got " + forming.actionCooldown
                        + " on the transformation and " + actor.power().getAbilityCooldown("create_lifeform") + " on the ability");
    }

    private static GETransformationEntity press(GerMeleeGameTestScene scene, Actor actor, Item item, String ordinaryForm) {
        GoldExperienceLifeformState choice = GoldExperienceLifeformState.get(actor.user());
        choice.learnAllValidLifeforms(scene.level);
        choice.setSelected(ordinaryForm);
        scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()),
                "an ordinary lifeform is chosen");
        actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item));
        scene.press(actor, null, "create_lifeform", "create_lifeform", InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
        GECreatedLifeformEffect effect = actor.power().userStandEffects
                .getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get()).findFirst().orElse(null);
        scene.helper.assertTrue(effect != null && effect.getTarget() instanceof GETransformationEntity,
                "Create Lifeform did not transform the source");
        GETransformationEntity forming = (GETransformationEntity) effect.getTarget();
        scene.onClose(forming::discard);
        Entity target = forming.getTransformationTarget();
        if (target != null) {
            scene.onClose(target::discard);
        }
        return forming;
    }
}
