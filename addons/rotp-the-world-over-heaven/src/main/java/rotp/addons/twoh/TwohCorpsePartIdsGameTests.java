package rotp.addons.twoh;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpsePartIdsGameTests {
    private static final ResourceLocation LEFT_EYE = TwohCorpseLimits.part("left_eye");
    private static final ResourceLocation RIGHT_EYE = TwohCorpseLimits.part("right_eye");
    /** Written out by hand here alone, to be held against what D4C publishes and what the module counts. */
    public static final Set<ResourceLocation> FULL_CORPSE = Set.of(
            TwohCorpseLimits.part("ears"), LEFT_EYE, TwohCorpseLimits.part("head"), TwohCorpseLimits.part("heart"),
            TwohCorpseLimits.part("left_arm"), TwohCorpseLimits.part("right_arm"), TwohCorpseLimits.part("left_leg"),
            TwohCorpseLimits.part("right_leg"), TwohCorpseLimits.part("thorax"), TwohCorpseLimits.part("spine"), RIGHT_EYE);

    private TwohCorpsePartIdsGameTests() {}

    @GameTest(template = "empty", batch = "twohCorpsePartIds")
    public static void a50PartIdsRefreshAtTheSameCountAndKeepPriorSnapshot(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        if (!CorpsePower.hasD4cPublication()) {
            CorpsePower.refresh(player);
            helper.assertTrue(CorpsePower.partIds(player).isEmpty() && !CorpsePower.hasAll(player),
                    "A50 an absent D4C publication supplied a corpse part");
            helper.succeed();
            return;
        }

        publishHeldParts(player, Set.of(LEFT_EYE));
        var before = CorpsePower.partIds(player);
        helper.assertValueEqual(before, Set.of(LEFT_EYE), "A50 publication is an exact ID set");
        player.setData(corpseAttachment("held_saint_corpse"), Set.of(RIGHT_EYE));
        helper.assertValueEqual(CorpsePower.partIds(player), Set.of(LEFT_EYE), "A50 bypassed the publication snapshot");
        CorpsePower.refresh(player);
        helper.assertValueEqual(CorpsePower.partIds(player), Set.of(RIGHT_EYE),
                "A50 failed to update when the other eye replaced the first at the same count");
        helper.assertValueEqual(before, Set.of(LEFT_EYE), "A50 mutated a previously returned snapshot");
        publishHeldParts(player, Set.of());
        helper.assertTrue(CorpsePower.partIds(player).isEmpty() && !CorpsePower.hasAll(player),
                "A50 stale held part survived an empty publication");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePartIds")
    public static void a50CompleteNeedsEveryPartEvenWithoutNumericBonus(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        if (!CorpsePower.hasD4cPublication()) {
            helper.assertTrue(!CorpsePower.hasAll(player), "A50 missing D4C yielded a complete set");
            helper.succeed();
            return;
        }

        player.setData(corpseAttachment("absorbed_saint_corpse"), Set.of(LEFT_EYE, RIGHT_EYE));
        publishHeldParts(player, Set.of(LEFT_EYE, RIGHT_EYE));
        helper.assertValueEqual(CorpsePower.partIds(player), Set.of(LEFT_EYE, RIGHT_EYE), "A50 the two eye IDs are distinct");
        helper.assertValueEqual(CorpsePower.parts(player), 2, "A50 held and absorbed eyes must not count twice");
        helper.assertValueEqual(CorpsePower.absorbedParts(player), 2, "A50 each absorbed eye counts separately");

        for (var missing : FULL_CORPSE) {
            var incomplete = new HashSet<>(FULL_CORPSE);
            incomplete.remove(missing);
            publishHeldParts(player, Set.copyOf(incomplete));
            helper.assertTrue(CorpsePower.parts(player) == 10 && !CorpsePower.hasAll(player),
                    "A50 treated ten parts without " + missing + " as complete");
        }

        boolean enabled = TwohConfig.value(TwohConfig.CORPSE_EMPOWERMENT);
        try {
            TwohConfig.CORPSE_EMPOWERMENT.set(false);
            publishHeldParts(player, FULL_CORPSE);
            helper.assertValueEqual(CorpsePower.partIds(player), FULL_CORPSE,
                    "A50 the whole corpse publication contains exactly eleven part IDs");
            helper.assertTrue(CorpsePower.hasAll(player) && CorpsePower.parts(player) == 0,
                    "A50 the numeric empowerment setting hid the complete held set");
        } finally {
            TwohConfig.CORPSE_EMPOWERMENT.set(enabled);
        }
        helper.succeed();
    }

    /** Feeds TWOH the same read-only publication used in gameplay, without claiming world quota. */
    public static void publishHeldParts(ServerPlayer player, Set<ResourceLocation> parts) {
        var publication = corpseAttachment("held_saint_corpse");
        if (parts.isEmpty()) {
            player.removeData(publication);
        } else {
            player.setData(publication, parts);
        }
        CorpsePower.refresh(player);
    }

    @SuppressWarnings("unchecked")
    private static AttachmentType<Set<ResourceLocation>> corpseAttachment(String name) {
        var type = NeoForgeRegistries.ATTACHMENT_TYPES.get(ResourceLocation.fromNamespaceAndPath("rotp_d4c", name));
        if (type == null) throw new IllegalStateException("Missing D4C attachment " + name);
        return (AttachmentType<Set<ResourceLocation>>) type;
    }
}
