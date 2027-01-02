package rotp.addons.twoh;

import io.netty.buffer.Unpooled;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Params;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Rejection;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Status;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpseLimitsGameTests {
    private static final ResourceLocation ERASE = TheWorldOverHeavenAddon.id("erase");
    private static final ResourceLocation FORM = TheWorldOverHeavenAddon.id("form");
    private static final ResourceLocation HELD = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "held_saint_corpse");
    private static final Params PLAYER_ERASE = new Params(0, "player", 1);

    private TwohCorpseLimitsGameTests() {}

    @GameTest(template = "empty")
    public static void fullCorpseNeedsBothEyesAndBothLegs(GameTestHelper helper) {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        var player = user(helper);
        for (var missing : Set.of(CorpsePower.LEFT_EYE, CorpsePower.RIGHT_EYE, CorpsePower.LEFT_LEG, CorpsePower.RIGHT_LEG)) {
            var parts = new HashSet<>(CorpsePower.allPartIds());
            parts.remove(missing);
            publish(player, parts);
            helper.assertValueEqual(CorpsePower.partIds(player).size(), 10, "Ten distinct effective parts");
            var boss = TwohCorpseLimits.check(player, ERASE, new Params(0, "boss", 1));
            helper.assertTrue(boss.status() == Status.ALLOW, "Spine and three permits boss erase");
            var gated = TwohCorpseLimits.check(player, ERASE, PLAYER_ERASE);
            helper.assertTrue(gated.status() == Status.DENY
                            && gated.requirement().rejection() == Rejection.CORPSE_ALL_NINE_REQUIRED,
                    "EYE_COMPLETE_REQUIRES_BOTH: player erase must stay locked without " + missing);
        }
        publish(player, CorpsePower.allPartIds());
        helper.assertTrue(CorpsePower.hasAll(player) && TwohCorpseLimits.check(player, ERASE, PLAYER_ERASE).status() == Status.ALLOW,
                "The eleven distinct corpse identities enable player erase");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void missingD4CUsesFullOverwriteLimits(GameTestHelper helper) {
        var player = user(helper);
        boolean installed = ModList.get().isLoaded("rotp_d4c");
        helper.assertTrue(CorpsePower.partIds(player).isEmpty(), "Fixture needs empty corpse identity set");
        if (installed) {
            var restricted = TwohCorpseLimits.check(player, ERASE, PLAYER_ERASE);
            helper.assertTrue(restricted.status() == Status.DENY, "D4C present requires genuine corpse parts");
            var form = TwohCorpseLimits.check(player, FORM, new Params(0, "", 1));
            helper.assertTrue(form.status() == Status.ALLOW && TwohCorpseLimits.limitsFor(player, FORM).number("max_side", 7) == 0,
                    "Starter form must allow single-target changes before collecting corpse parts");
        } else {
            helper.assertTrue(TwohCorpseLimits.check(player, ERASE, PLAYER_ERASE).status() == Status.ALLOW
                            && TwohCorpseLimits.limitsFor(player, FORM).number("max_side", 0) == 7,
                    "Absent D4C must load full and peak overwrite limits");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void corpseLimitsPayloadPreservesPartsAndGateReasons(GameTestHelper helper) {
        var player = user(helper);
        var payload = CorpseLimitsPayload.forPlayer(player);
        var erase = payload.operations().get(ERASE);
        var form = payload.operations().get(FORM);
        var forbid = payload.operations().get(TheWorldOverHeavenAddon.id("will_forbid"));
        helper.assertTrue(form.gates().keySet().equals(Set.of("creation", "cross_category", "player", "look_block", "look_player",
                        "look_boss")) && form.values().containsKey("max_count") && forbid.values().containsKey("stand_duration_seconds"),
                "Sync carries form-specific gates, item creation counts and the independent Stand prohibition");
        helper.assertTrue(erase != null && erase.gates().get("player").requirement().allNine()
                        && erase.upgrades().containsKey(TwohCorpseLimits.part("spine"))
                        && erase.tiers().getFirst().requirement().minimumParts() == 3,
                "Sync includes corpse part improvements and gate conditions");
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CorpseLimitsPayload.STREAM_CODEC.encode(buffer, payload);
            helper.assertValueEqual(CorpseLimitsPayload.STREAM_CODEC.decode(buffer), payload, "Corpse limit packet round trip");
            helper.assertTrue(!buffer.isReadable(), "Corpse limit decoder left bytes unread");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void formBranchesUseTheResolvedSourceAndResult(GameTestHelper helper) {
        var creation = TwohCorpseLimits.formParams(FormTarget.EMPTY, FormTarget.ITEM, false, 0, 70);
        var ordinary = TwohCorpseLimits.formParams(FormTarget.ENTITY, FormTarget.ENTITY, false, 0, 1);
        var peak = TwohCorpseLimits.formParams(FormTarget.EMPTY, FormTarget.BLOCK, false, 0, 1);
        helper.assertTrue(creation.variant().equals("item_creation") && ordinary.variant().equals("change")
                        && peak.variant().equals("creation")
                        && TwohCorpseLimits.formParams(FormTarget.EMPTY, FormTarget.ENTITY, false, 0, 1).equals(peak)
                        && TwohCorpseLimits.formParams(FormTarget.ITEM, FormTarget.ENTITY, false, 0, 1).variant().equals("cross_category")
                        && TwohCorpseLimits.formParams(FormTarget.ENTITY, FormTarget.ITEM, false, 0, 1).variant().equals("cross_category")
                        && TwohCorpseLimits.formParams(FormTarget.ENTITY, FormTarget.ENTITY, true, 0, 1).variant().equals("player")
                        && TwohCorpseLimits.formParams(FormTarget.BLOCK, FormTarget.FIRE, false, 0, 1).equals(ordinary),
                "Trusted form kinds must distinguish item creation, ordinary form and peak form");

        var base = TwohCorpseLimits.forParts(FORM, Set.of());
        var arm = TwohCorpseLimits.forParts(FORM, Set.of(TwohCorpseLimits.part("left_arm")));
        helper.assertTrue(!base.gates().containsKey(creation.variant()) && !base.gates().containsKey("")
                        && base.number("max_count", 0) == 16 && arm.number("max_count", 0) == 64,
                "Creating an item does not require the spine and changes from 16 to 64 with the left arm");
        helper.assertTrue(TwohCorpseLimits.formItemEligible(base, true, true, true, 40)
                        && !TwohCorpseLimits.formItemEligible(base, true, true, true, 41)
                        && !TwohCorpseLimits.formItemEligible(base, true, true, false, 20)
                        && TwohCorpseLimits.formItemEligible(arm, true, true, false, 41)
                        && !TwohCorpseLimits.formItemEligible(base, false, true, true, 20)
                        && !TwohCorpseLimits.formItemEligible(arm, true, false, true, 20),
                "Ownership and ordinary items are required at both tiers, rarity and scarcity only at the base tier");

        var three = Set.of(TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"), TwohCorpseLimits.part("ears"));
        var withSpine = TwohCorpseLimits.forParts(FORM, three);
        var withoutSpine = TwohCorpseLimits.forParts(FORM,
                Set.of(TwohCorpseLimits.part("heart"), TwohCorpseLimits.part("ears"), TwohCorpseLimits.part("head")));
        var six = TwohCorpseLimits.forParts(FORM, Set.of(TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"),
                TwohCorpseLimits.part("ears"), TwohCorpseLimits.part("head"), CorpsePower.LEFT_EYE, CorpsePower.RIGHT_EYE));
        var full = TwohCorpseLimits.forParts(FORM, CorpsePower.allPartIds());
        helper.assertTrue(!base.gates().containsKey(ordinary.variant())
                        && !base.gates().get("cross_category").available()
                        && !withoutSpine.gates().get("cross_category").available()
                        && withSpine.gates().get("cross_category").available()
                        && !withSpine.gates().get(peak.variant()).available()
                        && !six.gates().get("player").available() && full.gates().get("player").available()
                        && full.gates().get(peak.variant()).available(),
                "Cross-kind forms need spine and three parts, peak forms need the complete corpse");
        helper.assertTrue(base.number("max_side", 7) == 0 && !base.enabled("boss") && base.number("max_creature_scarcity", 0) == 40
                        && arm.number("max_creature_scarcity", 0) == 40 && withSpine.enabled("boss")
                        && withSpine.number("max_side", 0) == 3 && six.number("max_side", 0) == 5 && full.number("max_side", 0) == 7,
                "Form limits must retain one, three, five and seven block sides and unlock bosses at three parts");
        var live = TwohCorpseLimits.check(user(helper), FORM, creation);
        helper.assertTrue(live.status() == Status.CLAMP
                        && live.params().targetCount() == (TwohCorpseLimits.restrictionsEnabled() ? 16 : 64),
                "Live form check clamps creation counts without applying the ordinary form gate");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void partLossRefreshesLimitsAndPreservesPriorSnapshot(GameTestHelper helper) {
        var player = user(helper);
        if (ModList.get().isLoaded("rotp_d4c")) {
            publish(player, CorpsePower.allPartIds());
            var prior = TwohCorpseLimits.limitsFor(player, ERASE);
            var parts = new HashSet<>(CorpsePower.allPartIds());
            parts.remove(CorpsePower.RIGHT_EYE);
            publish(player, parts);
            helper.assertTrue(prior.gates().get("player").available()
                            && !TwohCorpseLimits.limitsFor(player, ERASE).gates().get("player").available(),
                    "Loss must tighten current limits without mutating the previous snapshot");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void configuredBypassUsesFullLimits(GameTestHelper helper) {
        var player = user(helper);
        TwohCorpseLimits.configure(() -> false);
        try {
            helper.assertTrue(!TwohCorpseLimits.restrictionsEnabled()
                            && TwohCorpseLimits.check(player, ERASE, PLAYER_ERASE).status() == Status.ALLOW,
                    "Server setting must open the full overwrite tier");
        } finally {
            TwohCorpseLimits.configure(() -> TwohConfig.value(TwohConfig.CORPSE_UNLOCKS));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ultimateRadiusUsesHead(GameTestHelper helper) {
        var player = user(helper);
        helper.assertTrue(TwohCorpseLimits.overHeavenRadius(player) == 8, "Ultimate without head reaches 8 blocks");
        if (ModList.get().isLoaded("rotp_d4c")) {
            publish(player, Set.of(TwohCorpseLimits.part("head")));
            helper.assertTrue(TwohCorpseLimits.overHeavenRadius(player) == 12, "Ultimate with head reaches 12 blocks");
        } else {
            var skill = TheWorldOverHeavenAddon.id("ability/over_heaven");
            helper.assertTrue(TwohCorpseLimits.forParts(skill, Set.of(TwohCorpseLimits.part("head"))).number("radius", 0) == 12,
                    "Head tier defines radius 12 for the ultimate");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void physicsRulesOpenWithTheirOwnParts(GameTestHelper helper) {
        var player = user(helper);
        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        if (restricted) publish(player, Set.of());
        helper.assertValueEqual(world(player, "low_gravity", Scope.AREA, Form.HELD), Code.OK,
                "Low gravity in the smallest area opens without a part");
        helper.assertValueEqual(world(player, "growth", Scope.DIMENSION, Form.HELD),
                restricted ? Code.NO_PERMISSION : Code.OK, "The growth rate is a dimension rule");
        if (restricted) {
            var parts = new HashSet<>(CorpsePower.allPartIds());
            parts.remove(CorpsePower.LEFT_EYE);
            publish(player, parts);
            helper.assertValueEqual(world(player, "growth", Scope.DIMENSION, Form.HELD), Code.NO_PERMISSION,
                    "Dimension rules need every part");
            publish(player, CorpsePower.allPartIds());
        }
        helper.assertValueEqual(world(player, "growth", Scope.DIMENSION, Form.HELD), Code.OK,
                "Every part opens the growth rate");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void erasingACommonCreatureNeedsTheSpine(GameTestHelper helper) {
        var player = user(helper);
        helper.assertTrue(TheWorldOverHeavenAddon.TWOH.get().summon(player, PowerClass.STAND.attachGet(player)),
                "Could not summon the Stand");
        TwohSoulEnergy.grantAscension(player);
        var cow = helper.spawn(EntityType.COW, new BlockPos(1, 1, 2));
        try {
            var living = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, cow.getUUID(), false);
            var order = new TwohOverwriteOrder(ERASE, TargetMode.CROSSHAIR, 0, "", "", false, null);
            boolean restricted = TwohCorpseLimits.restrictionsEnabled();
            if (restricted) {
                publish(player, Set.of(TwohCorpseLimits.part("heart"), TwohCorpseLimits.part("ears"),
                        TwohCorpseLimits.part("head"), CorpsePower.LEFT_LEG));
                helper.assertValueEqual(TwohOverwriteChecks.check(player, living, order).code(), Code.CORPSE_PART_REQUIRED,
                        "Erasing a cow with four parts and no spine");
                helper.assertTrue(TwohCorpseLimits.limitsFor(player, ERASE).gates().containsKey("creature"),
                        "The page is not told which part a creature needs");
                publish(player, Set.of(TwohCorpseLimits.part("spine")));
            }
            helper.assertValueEqual(TwohOverwriteChecks.check(player, living, order).code(), Code.OK,
                    "Erasing a cow with the spine");
            if (restricted) publish(player, Set.of());
            helper.assertTrue(TwohCorpseLimits.check(player, ERASE, new Params(0, "", 1)).status() == Status.ALLOW,
                    "Blocks and items stay open from the start");
        } finally {
            cow.discard();
        }
        helper.succeed();
    }

    private static Code world(TwohMockPlayer player, String rule, Scope scope, Form form) {
        return TwohWorldRules.preview(player, new TwohWorldRules.Request(TheWorldOverHeavenAddon.id(rule), "", scope,
                form, scope == Scope.AREA ? 16 : 0)).status();
    }

    private static TwohMockPlayer user(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        return player;
    }

    @SuppressWarnings("unchecked")
    private static void publish(TwohMockPlayer player, Set<ResourceLocation> parts) {
        var held = (net.neoforged.neoforge.attachment.AttachmentType<Set<ResourceLocation>>)
                NeoForgeRegistries.ATTACHMENT_TYPES.get(HELD);
        player.setData(held, Set.copyOf(parts));
        CorpsePower.refresh(player);
    }
}
