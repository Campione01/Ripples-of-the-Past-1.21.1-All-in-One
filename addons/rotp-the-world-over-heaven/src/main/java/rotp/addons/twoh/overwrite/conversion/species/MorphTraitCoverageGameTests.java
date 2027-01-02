package rotp.addons.twoh.overwrite.conversion.species;

import java.util.function.BiPredicate;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.traits.MorphTraits;
import rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.mechanics.CoreWeaknesses;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphTraitCoverageGameTests {
    private MorphTraitCoverageGameTests() {}

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitFlight(GameTestHelper helper) {
        verifyTrait(helper, EntityType.BLAZE, "flight", (player, profile) -> player.mayFly());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitSlowFall(GameTestHelper helper) {
        verifyTrait(helper, EntityType.CHICKEN, "slow_fall", (player, profile) -> profile.trait("fall_immunity").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitWaterBreathing(GameTestHelper helper) {
        verifyTrait(helper, EntityType.DROWNED, "water_breathing", (player, profile) -> profile.trait("undead").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitAquatic(GameTestHelper helper) {
        verifyTrait(helper, EntityType.GUARDIAN, "aquatic", (player, profile) -> profile.trait("aquatic").orElseThrow().number("swim", 1) == 3);
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitFireImmunity(GameTestHelper helper) {
        verifyTrait(helper, EntityType.BLAZE, "fire_immunity", (player, profile) -> profile.trait("flight").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitFallImmunity(GameTestHelper helper) {
        verifyTrait(helper, EntityType.GHAST, "fall_immunity", (player, profile) -> profile.trait("flight").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitFreezeImmunity(GameTestHelper helper) {
        verifyTrait(helper, EntityType.SNOW_GOLEM, "freeze_immunity", (player, profile) -> profile.trait("snow_trail").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitFallReduce(GameTestHelper helper) {
        verifyTrait(helper, EntityType.GOAT, "fall_reduce", (player, profile) -> profile.trait("fall_reduce").orElseThrow().number("amount", 0) == 10);
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitPowderSnowWalk(GameTestHelper helper) {
        verifyTrait(helper, EntityType.RABBIT, "powder_snow_walk", (player, profile) -> PowderSnowBlock.canEntityWalkOnPowderSnow(player));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitLavaWalk(GameTestHelper helper) {
        verifyTrait(helper, EntityType.STRIDER, "lava_walk", (player, profile) -> player.canStandOnFluid(Fluids.LAVA.defaultFluidState()));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitClimbWalls(GameTestHelper helper) {
        verifyTrait(helper, EntityType.SPIDER, "climb_walls", (player, profile) -> checkClimb(player));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitCobwebFree(GameTestHelper helper) {
        verifyTrait(helper, EntityType.CAVE_SPIDER, "cobweb_free", (player, profile) -> MorphTraits.ignoresBlock(player, Blocks.COBWEB.defaultBlockState()));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitEffect(GameTestHelper helper) {
        verifyTrait(helper, EntityType.BAT, "effect", (player, profile) -> {
            MorphTraits.tick(new PlayerTickEvent.Post(player));
            return profile.trait("effect").orElseThrow().text("effect", "").equals("minecraft:night_vision")
                    && NativeGifts.seesInTheDark(player) && !player.hasEffect(MobEffects.NIGHT_VISION);
        });
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitEffectImmunity(GameTestHelper helper) {
        verifyTrait(helper, EntityType.CAVE_SPIDER, "effect_immunity", (player, profile) -> checkEffectImmunity(player));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitUndead(GameTestHelper helper) {
        verifyTrait(helper, EntityType.ZOMBIE, "undead", (player, profile) -> player.isInvertedHealAndHarm());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitArthropod(GameTestHelper helper) {
        verifyTrait(helper, EntityType.SPIDER, "arthropod", (player, profile) -> profile.trait("climb_walls").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitAttackEffect(GameTestHelper helper) {
        verifyTrait(helper, EntityType.CAVE_SPIDER, "attack_effect", (player, profile) -> profile.trait("attack_effect").orElseThrow().integer("duration", 0) == 140);
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitThorns(GameTestHelper helper) {
        verifyTrait(helper, EntityType.GUARDIAN, "thorns", (player, profile) -> profile.trait("thorns").orElseThrow().number("amount", 0) == 2);
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitDamageModifier(GameTestHelper helper) {
        verifyTrait(helper, EntityType.WITCH, "damage_modifier", (player, profile) -> profile.trait("damage_modifier").orElseThrow().number("multiplier", 0) == 0.15);
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitProjectileDeflect(GameTestHelper helper) {
        verifyTrait(helper, EntityType.BREEZE, "projectile_deflect", (player, profile) -> profile.trait("fall_immunity").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitProjectileDodge(GameTestHelper helper) {
        verifyTrait(helper, EntityType.ENDERMAN, "projectile_dodge_teleport", (player, profile) -> profile.ability(AbilitySlot.PRIMARY).orElseThrow().type().equals("teleport"));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitImmuneToBlock(GameTestHelper helper) {
        verifyTrait(helper, EntityType.FOX, "immune_to", (player, profile) -> MorphTraits.ignoresBlock(player, Blocks.SWEET_BERRY_BUSH.defaultBlockState()));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitJumpBoost(GameTestHelper helper) {
        verifyTrait(helper, EntityType.BREEZE, "jump_boost", (player, profile) -> {
            MorphTraits.tick(new PlayerTickEvent.Post(player));
            return profile.trait("jump_boost").orElseThrow().integer("amplifier", 0) == 2
                    && NativeGifts.level(player, NativeGift.JUMP) == 3 && !player.hasEffect(MobEffects.JUMP);
        });
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitShell(GameTestHelper helper) {
        verifyTrait(helper, EntityType.SHULKER, "shell", (player, profile) -> checkCrouch(player, true));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitRollUp(GameTestHelper helper) {
        verifyTrait(helper, EntityType.ARMADILLO, "roll_up", (player, profile) -> checkCrouch(player, false));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitLightningCharge(GameTestHelper helper) {
        verifyTrait(helper, EntityType.CREEPER, "charged_by_lightning", (player, profile) -> !MorphTraits.isCharged(player));
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitSnowTrail(GameTestHelper helper) {
        verifyTrait(helper, EntityType.SNOW_GOLEM, "snow_trail", (player, profile) -> profile.trait("freeze_immunity").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_traits")
    public static void morphTraitSinks(GameTestHelper helper) {
        verifyTrait(helper, EntityType.IRON_GOLEM, "sinks", (player, profile) -> !profile.trait("aquatic").isPresent());
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessSunBurn(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.ZOMBIE, "sun_burn");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessWaterDamage(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.BLAZE, "water_damage");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessDriesOut(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.GUARDIAN, "dries_out");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessNeedsAir(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.DOLPHIN, "needs_air");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessLandSlow(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.GUARDIAN, "land_slow");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessHeatDamage(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.SNOW_GOLEM, "heat_damage");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessFreezeExtra(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.BLAZE, "freeze_extra");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessColdSlow(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.STRIDER, "cold_slow");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessLightningLethal(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.TURTLE, "lightning_lethal");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessHamon(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.ZOMBIE, "hamon");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessFearsCats(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.CREEPER, "fears_cats");
    }

    @GameTest(template = "empty", batch = "morph_weaknesses")
    public static void morphWeaknessFearsWolves(GameTestHelper helper) {
        verifyWeakness(helper, EntityType.SKELETON, "fears_wolves");
    }

    private static boolean checkClimb(ServerPlayer player) {
        player.horizontalCollision = true;
        return player.onClimbable();
    }

    private static boolean checkEffectImmunity(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(MobEffects.POISON, 60));
        return !player.hasEffect(MobEffects.POISON);
    }

    private static boolean checkCrouch(ServerPlayer player, boolean armor) {
        player.setShiftKeyDown(true);
        return MorphTraits.formAttribute(player, Attributes.MOVEMENT_SPEED, 0.2) == 0
                && (!armor || MorphTraits.formAttribute(player, Attributes.ARMOR, 0) == 20);
    }

    private static void verifyTrait(GameTestHelper helper, EntityType<?> type, String id,
            BiPredicate<ServerPlayer, SpeciesProfile> behavior) {
        var player = new TwohMockPlayer(helper);
        try {
            helper.assertTrue(ConversionMorphs.apply(player, type, false), "A61_TRAIT_FORM_REFUSED: " + id);
            var profile = MorphSpecies.active(player).orElseThrow().profile();
            helper.assertTrue(MorphTraits.has(player, id) && behavior.test(player, profile),
                    "A61_TRAIT_MISSING_OR_WRONG: " + id);
            helper.assertTrue(ConversionMorphs.clear(player) && !MorphTraits.has(player, id),
                    "A61_TRAIT_SURVIVED_RESTORE: " + id);
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }

    private static void verifyWeakness(GameTestHelper helper, EntityType<?> type, String id) {
        var player = new TwohMockPlayer(helper);
        try {
            helper.assertTrue(ConversionMorphs.apply(player, type, false), "A61_WEAKNESS_FORM_REFUSED: " + id);
            var key = MorphWeaknesses.key(id);
            helper.assertTrue(MorphWeaknesses.active(player, id).isPresent()
                    && EntityWeaknesses.applicable(player).stream().anyMatch(value -> value.id().equals(key)),
                    "A61_WEAKNESS_NOT_REGISTERED: " + id);
            helper.assertTrue(EntityWeaknesses.setSuppression(player, key, CoreWeaknesses.FULL)
                    && MorphWeaknesses.active(player, id).isEmpty(),
                    "A61_WEAKNESS_SUPPRESSION_IGNORED: " + id);
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }
}
