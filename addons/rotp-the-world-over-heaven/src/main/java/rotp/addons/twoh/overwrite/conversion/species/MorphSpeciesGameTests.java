package rotp.addons.twoh.overwrite.conversion.species;

import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.traits.MorphTraits;
import rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.mechanics.CoreWeaknesses;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphSpeciesGameTests {
    private MorphSpeciesGameTests() {}

    @GameTest(template = "empty", batch = "morph_species")
    public static void invalidSpeciesFilesAreRejected(GameTestHelper helper) {
        String[] invalid = {
                "{\"traits\":[{\"type\":\"water_damage\"}]}",
                "{\"traits\":[{\"type\":\"aquatic\",\"swim\":1e309}]}",
                "{\"abilities\":[{\"type\":\"explode\",\"slot\":\"primary\",\"cooldown\":-1}]}",
                "{\"weaknesses\":[{\"type\":\"overworld_zombification\"}]}"
        };
        for (String text : invalid) {
            boolean rejected = false;
            try {
                SpeciesSchema.parse(ResourceLocation.parse("rotp_twoh:minecraft/creeper"),
                        JsonParser.parseString(text).getAsJsonObject());
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            helper.assertTrue(rejected, "A61_INVALID_SPECIES_FILE_ACCEPTED: " + text);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_species")
    public static void speciesProfileProvidesResolvedAbilityAndRelations(GameTestHelper helper) {
        var level = helper.getLevel();
        var blaze = MorphSpecies.resolve(level, EntityType.BLAZE);
        var projectile = blaze.ability(AbilitySlot.PRIMARY).orElseThrow();
        helper.assertTrue(blaze.allowed() && blaze.trait("fire_immunity").isPresent()
                && projectile.type().equals("shoot_projectile") && projectile.cooldownTicks() == 20
                && projectile.settings().integer("count", 0) == 3 && blaze.relations().hostile(EntityType.IRON_GOLEM),
                "A61_BLAZE_PROFILE_DID_NOT_RESOLVE");
        var zombie = MorphSpecies.resolve(level, EntityType.ZOMBIE);
        helper.assertTrue(zombie.relations().allied(EntityType.SKELETON) && zombie.relations().fleeing(EntityType.VILLAGER),
                "A61_UNDEAD_ALLIES_OR_VILLAGER_RELATIONS_MISSING");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_species")
    public static void speciesReloadRefreshesActivePayloadRevision(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        try {
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.BLAZE, false), "A61_RELOAD_FORM_REFUSED");
            var before = MorphSpeciesSync.payload(player);
            var resources = helper.getLevel().getServer().getResourceManager();
            var loader = new MorphSpecies.Loader();
            loader.apply(loader.prepare(resources, net.minecraft.util.profiling.InactiveProfiler.INSTANCE),
                    resources, net.minecraft.util.profiling.InactiveProfiler.INSTANCE);
            var after = MorphSpeciesSync.payload(player);
            helper.assertTrue(after.revision() == before.revision() + 1 && before.species().equals(after.species())
                    && after.traits().containsKey("fire_immunity"), "A61_RELOAD_DID_NOT_REFRESH_ACTIVE_PAYLOAD");
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_species")
    public static void speciesInferenceUsesNativeTraitsWithoutAssigningAbilities(GameTestHelper helper) {
        var level = helper.getLevel();
        var spider = EntityType.SPIDER.create(level);
        var strider = EntityType.STRIDER.create(level);
        var spiderFallback = SpeciesInference.base(level, EntityType.SPIDER, spider, "");
        var striderFallback = SpeciesInference.base(level, EntityType.STRIDER, strider, "");
        helper.assertTrue(spiderFallback.trait("climb_walls").isPresent() && spiderFallback.trait("arthropod").isPresent()
                && striderFallback.trait("fire_immunity").isPresent()
                && spiderFallback.abilities().isEmpty() && striderFallback.abilities().isEmpty(),
                "A61_INFERENCE_LOST_NATIVE_TRAIT_OR_ASSIGNED_ABILITY");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_species")
    public static void speciesReportRetainsAllEightyFourIds(GameTestHelper helper) {
        var level = helper.getLevel();
        int announced = MorphSpeciesReport.report(level.getServer().createCommandSourceStack());
        helper.assertTrue(announced == 84 && MorphSpecies.resolve(level, EntityType.GIANT).allowed()
                && MorphSpecies.resolve(level, EntityType.ENDER_DRAGON).trait("flight").isPresent()
                && MorphSpecies.resolve(level, EntityType.ARMOR_STAND).refusal().equals("object_vessel"),
                "A61_AUDIT_LOST_SPECIES_OR_EXCLUSIONS");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_species")
    public static void spiderUsesWallClimbAndWebImmunity(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        try {
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.SPIDER, false), "A61_SPIDER_FORM_REFUSED");
            player.horizontalCollision = true;
            helper.assertTrue(player.onClimbable() && MorphTraits.ignoresBlock(player, Blocks.COBWEB.defaultBlockState()),
                    "A61_SPIDER_MOVEMENT_TRAITS_MISSING");
            helper.assertTrue(ConversionMorphs.clear(player) && MorphSpecies.active(player).isEmpty()
                    && !MorphTraits.ignoresBlock(player, Blocks.COBWEB.defaultBlockState()),
                    "A61_SPIDER_TRAITS_SURVIVED_RESTORE");
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_species")
    public static void creeperCatFearIsRemovableByCoreWeaknesses(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        try {
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.CREEPER, false), "A61_CREEPER_FORM_REFUSED");
            var id = MorphWeaknesses.key("fears_cats");
            helper.assertTrue(EntityWeaknesses.applicable(player).stream().anyMatch(value -> value.id().equals(id))
                    && MorphWeaknesses.active(player, "fears_cats").isPresent()
                    && EntityWeaknesses.setSuppression(player, id, CoreWeaknesses.FULL)
                    && MorphWeaknesses.active(player, "fears_cats").isEmpty(),
                    "A61_CAT_FEAR_BYPASSED_CORE_SUPPRESSION");
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_species")
    public static void undeadUsesSharedHamonSunlightAndGolemWeaknesses(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        try {
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.ZOMBIE, false), "A61_ZOMBIE_FORM_REFUSED");
            var ids = EntityWeaknesses.applicable(player).stream().map(EntityWeaknesses.Definition::id).toList();
            helper.assertTrue(player.isInvertedHealAndHarm() && ids.contains(CoreWeaknesses.HAMON)
                    && ids.contains(CoreWeaknesses.SUNLIGHT) && ids.contains(CoreWeaknesses.IRON_GOLEM_AGGRO),
                    "A61_UNDEAD_SHARED_WEAKNESSES_NOT_APPLICABLE");
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_species")
    public static void speciesPacketPreservesRevisionParametersAndIdentity(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var profile = MorphSpecies.resolve(helper.getLevel(), EntityType.BLAZE);
        var original = new MorphSpeciesPayload(12, player.getId(), player.getUUID(), profile.entityId(), profile.traits());
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            MorphSpeciesPayload.STREAM_CODEC.encode(buf, original);
            helper.assertTrue(original.equals(MorphSpeciesPayload.STREAM_CODEC.decode(buf)) && !buf.isReadable(),
                    "A61_MORPH_PACKET_ROUNDTRIP_CHANGED");
        } finally {
            buf.release();
            player.discard();
        }
        helper.succeed();
    }
}
