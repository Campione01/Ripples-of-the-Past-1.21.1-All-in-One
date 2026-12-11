package rotp.addons.twoh.overwrite.limits;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class TimeFlowScopeLimitsGameTests {
    private static final String BATCH = "twoh_time_flow_scope_limits";

    private TimeFlowScopeLimitsGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowAdvancesOnAbsorptionAndLosesUniverseOnExtraction(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        if (!ModList.get().isLoaded("rotp_d4c")) {
            var peak = TimeFlowScopeLimits.query(caster);
            helper.assertTrue(peak.absorbedParts() == 10 && peak.maxAreaRadiusChunks() == 24
                    && peak.universeAllowed() && peak.dimensionAllowed(), "No D4C uses the effective peak scope");
            helper.succeed();
            return;
        }

        var absorbed = corpseAttachment("absorbed_saint_corpse");
        var held = corpseAttachment("held_saint_corpse");
        caster.setData(held, CorpsePower.allPartIds());
        var inserted = new LinkedHashSet<ResourceLocation>();
        int[] expected = {1, 2, 3, 4, 6, 8, 12, 16, 24, 24};
        for (int count = 0; count < expected.length; count++) {
            var tier = TimeFlowScopeLimits.query(caster);
            helper.assertTrue(tier.absorbedParts() == count && tier.maxAreaRadiusChunks() == expected[count]
                            && !tier.dimensionAllowed() && !tier.universeAllowed(),
                    "Unexpected time-flow scope at " + count + " absorbed parts");
            inserted.add(CorpsePower.PART_IDS.get(count));
            caster.setData(absorbed, Set.copyOf(inserted));
        }
        var peak = TimeFlowScopeLimits.query(caster);
        helper.assertTrue(peak.absorbedParts() == 10 && peak.maxAreaRadiusChunks() == 24
                && peak.dimensionAllowed() && peak.universeAllowed(),
                "Both absorbed eyes and the other eight parts unlock dimension and universe scope");
        inserted.remove(CorpsePower.LEFT_EYE);
        caster.setData(absorbed, Set.copyOf(inserted));
        var afterExtraction = TimeFlowScopeLimits.query(caster);
        helper.assertTrue(afterExtraction.absorbedParts() == 9 && afterExtraction.maxAreaRadiusChunks() == 24
                        && !afterExtraction.dimensionAllowed() && !afterExtraction.universeAllowed(),
                "Holding the extracted left eye cannot preserve full scope");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowScopeUsesConfigAndRejectsBrokenTables(GameTestHelper helper) {
        var nine = TimeFlowScopeLimits.forParts(9, TimeFlowScopeLimits.DEFAULT_AREA_RADII);
        var ten = TimeFlowScopeLimits.forParts(10, TimeFlowScopeLimits.DEFAULT_AREA_RADII);
        helper.assertTrue(nine.maxAreaRadiusChunks() == 24 && !nine.dimensionAllowed() && !nine.universeAllowed()
                        && ten.maxAreaRadiusChunks() == 24 && ten.dimensionAllowed() && ten.universeAllowed(),
                "EYE_SCOPE_TEN: both dimension scopes require the tenth part");
        var legacy = List.of(2, 4, 6, 8, 12, 16, 24, 32, 48);
        helper.assertTrue(TimeFlowScopeLimits.forParts(0, legacy).maxAreaRadiusChunks() == 2
                        && TimeFlowScopeLimits.forParts(9, legacy).maxAreaRadiusChunks() == 48
                        && TimeFlowScopeLimits.forParts(10, legacy).maxAreaRadiusChunks() == 48,
                "EYES_TIME_FLOW_LEGACY_TABLE_REUSES_FINAL_RADIUS");
        var current = List.of(2, 4, 6, 8, 12, 16, 24, 32, 48, 64);
        helper.assertTrue(TimeFlowScopeLimits.forParts(8, current).maxAreaRadiusChunks() == 48
                        && TimeFlowScopeLimits.forParts(9, current).maxAreaRadiusChunks() == 64
                        && TimeFlowScopeLimits.forParts(10, current).maxAreaRadiusChunks() == 64,
                "EYES_TIME_FLOW_CURRENT_TABLE_USES_NINTH_TIER_RADIUS");
        helper.assertTrue(TimeFlowScopeLimits.forParts(4, List.of(1)).maxAreaRadiusChunks() == 6
                        && TimeFlowScopeLimits.forParts(1, List.of(3, 2, 4, 6, 8, 9, 10, 11, 12))
                                .maxAreaRadiusChunks() == 2
                        && TimeFlowScopeLimits.forParts(9, List.of(2, 4, 6, 8, 12, 16, 24, 32, 48, Integer.MAX_VALUE))
                                .maxAreaRadiusChunks() == 24,
                "EYES_TIME_FLOW_INVALID_RADIUS_TABLE_FALLS_BACK");

        var configSpec = TwohConfig.TIME_FLOW_AREA_RADIUS_BY_CORPSE_PARTS.getSpec();
        var damaged = List.of(2, 4, 6, 8, 12, 16, "bad", 32, 48, 64);
        helper.assertTrue(configSpec.test(legacy) && configSpec.test(current) && !configSpec.test(damaged)
                        && TimeFlowScopeLimits.DEFAULT_AREA_RADII.equals(configSpec.correct(damaged)),
                "EYES_TIME_FLOW_CONFIG_REPAIRS_WHOLE_TABLE");

        var caster = new TwohMockPlayer(helper);
        var previousRadii = TwohConfig.value(TwohConfig.TIME_FLOW_AREA_RADIUS_BY_CORPSE_PARTS);
        boolean previousUnlocks = TwohConfig.value(TwohConfig.CORPSE_UNLOCKS);
        try {
            TwohConfig.TIME_FLOW_AREA_RADIUS_BY_CORPSE_PARTS.set(legacy);
            TwohConfig.CORPSE_UNLOCKS.set(false);
            var peak = TimeFlowScopeLimits.query(caster);
            helper.assertTrue(peak.absorbedParts() == 10 && peak.maxAreaRadiusChunks() == 48
                            && peak.dimensionAllowed() && peak.universeAllowed(),
                    "EYES_TIME_FLOW_UNRESTRICTED_USES_EFFECTIVE_FULL_COUNT_AND_CONFIGURED_CAP");
        } finally {
            TwohConfig.TIME_FLOW_AREA_RADIUS_BY_CORPSE_PARTS.set(previousRadii);
            TwohConfig.CORPSE_UNLOCKS.set(previousUnlocks);
        }
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    private static AttachmentType<Set<ResourceLocation>> corpseAttachment(String path) {
        return (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(
                ResourceLocation.fromNamespaceAndPath("rotp_d4c", path));
    }
}
