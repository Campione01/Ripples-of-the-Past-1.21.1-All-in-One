package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.AnnihilationPayload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.InputKind;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.RuleForm;
import rotp.addons.twoh.net.OverwriteWire.RuleScope;
import rotp.addons.twoh.net.OverwriteWire.TargetDescriptor;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.OverwriteWire.WorldOrder;
import rotp.addons.twoh.net.OverwriteWire.WorldRuleDefinition;
import rotp.addons.twoh.net.OverwriteZoneStopPayload;
import rotp.addons.twoh.net.RaceOverwritePayloads.Action;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.ItemProperties;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.WorldEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/** What a write shows and sounds like: one SUCCESS effect where it happened, one cue there, and whether DIO speaks. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWritePictureGameTests {
    private static final String BATCH = "twoh_write_pictures";
    private static final ResourceLocation RESTORE = TheWorldOverHeavenAddon.id("restore_truth");
    private static final ResourceLocation NEGATE_CUE = TheWorldOverHeavenAddon.id("twoh.overwrite_negate");

    private TwohWritePictureGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void undoOnThePageIsSeenAndHeardButNotSpoken(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var cow = scene.creature();
            scene.speed(cow);
            var page = scene.open();
            var row = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
            scene.clear();
            scene.arm(page, row, order(RESTORE, TargetMode.CROSSHAIR, 0), 0);
            helper.assertTrue(OverwriteStates.records(cow).isEmpty(), "The page did not take the write back");
            scene.assertUndone(cow);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void undoFromTheListIsSeenAndHeardWhereTheTargetStands(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var cow = scene.creature();
            scene.speed(cow);
            scene.undoFromList();
            helper.assertTrue(OverwriteStates.records(cow).isEmpty(), "The list did not take the write back");
            scene.assertUndone(cow);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void undoFromAfarReachesThoseAtTheTargetAndTheAuthor(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var cow = scene.creature();
            var other = scene.creature();
            var seen = new ArrayList<OverwriteFxPayload>();
            var witness = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof OverwriteFxPayload fx) seen.add(fx);
            });
            NetworkRegistry.configureMockConnection(witness.connection.getConnection());
            helper.getLevel().addNewPlayer(witness);
            scene.speed(cow);
            scene.speed(other);
            var player = scene.player;
            player.setPos(player.position().add(0, 150, 0));
            var rows = TwohOverwriteView.authored(player);
            helper.assertValueEqual(rows.size(), 2, "The author's writes");
            scene.clear();
            rows.forEach(row -> scene.send(new OverwriteClientPayloads.EndProcess(row.id())));
            helper.assertTrue(seen.size() == 2 && seen.stream().map(fx -> fx.targets().getFirst().entityId()).toList()
                            .containsAll(List.of(cow.getId(), other.getId())),
                    "Someone beside the targets did not see the writes taken back: " + seen);
            var own = scene.successes();
            helper.assertTrue(own.size() == 1 && own.getFirst().targets().getFirst().entityId() == player.getId(),
                    "The far author must see once that his undoing worked, however much he undid at once: " + own);
            helper.assertTrue(scene.heard.size() == 3 && scene.heard.containsAll(List.of(new Heard(NEGATE_CUE, cow.position()),
                            new Heard(NEGATE_CUE, other.position()), new Heard(NEGATE_CUE, player.position()))),
                    "The undoing must sound at the targets and once at its far author: " + scene.heard);
            helper.assertValueEqual(scene.spoken(), 0L, "DIO's lines on a far undo");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takingAnItemWriteOffIsSeenAtItsHolderAndNotSpoken(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var sword = new ItemStack(Items.IRON_SWORD);
            sword.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
            scene.player.setItemInHand(InteractionHand.MAIN_HAND, sword);
            var page = scene.open();
            var hand = new TargetRef(TargetKind.HELD_MAIN, -1);
            var off = order(TheWorldOverHeavenAddon.id("item_unbreakable"), TargetMode.HELD_MAIN, 0);
            scene.clear();
            scene.arm(page, hand, off, -1);
            helper.assertTrue(!scene.player.getMainHandItem().has(DataComponents.UNBREAKABLE),
                    "The fixture did not take the write off the held item");
            scene.assertShown(off.id(), scene.player);
            helper.assertValueEqual(scene.heard, List.of(new Heard(NEGATE_CUE, scene.player.position())),
                    "Cues of an item write taken off");
            helper.assertValueEqual(scene.spoken(), 0L, "DIO's lines on taking his own item write off");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aWriteOnEitherHeldItemIsShownAtItsHolder(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var repair = TheWorldOverHeavenAddon.id("item_repair");
            for (var hand : InteractionHand.values()) {
                var worn = new ItemStack(Items.IRON_SWORD);
                worn.setDamageValue(40);
                scene.player.setItemInHand(hand, worn);
            }
            var page = scene.open();
            for (var hand : InteractionHand.values()) {
                boolean main = hand == InteractionHand.MAIN_HAND;
                var ref = new TargetRef(main ? TargetKind.HELD_MAIN : TargetKind.HELD_OFF, -1);
                scene.clear();
                scene.arm(page, ref, order(repair, main ? TargetMode.HELD_MAIN : TargetMode.HELD_OFF, 0), -1);
                helper.assertValueEqual(scene.player.getItemInHand(hand).getDamageValue(), 0, "Wear left on the " + hand);
                var shown = scene.assertShown(repair, scene.player);
                helper.assertValueEqual(shown.target(), ref, "The shown hand");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aWriteOnAWorldEffectIsShownOnItsOwnerOrNearItsWriter(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.fullCorpse();
            var other = new TwohMockPlayer(helper);
            helper.getLevel().addNewPlayer(other);
            other.setPos(scene.player.position().add(3, 0, 0));
            var effects = new ArrayList<WorldEffects.Effect>();
            String provider = "rotp_twoh_picture_test";
            var cancel = TheWorldOverHeavenAddon.id("world_effect_cancel");
            try (var ignored = WorldEffects.register(provider, level -> level == helper.getLevel() ? effects : List.of())) {
                for (boolean near : new boolean[] {true, false}) {
                    if (!near) other.setPos(scene.player.position().add(0, 150, 0));
                    effects.add(new WorldEffects.Effect("gravity", other, WorldEffects.Type.GRAVITY,
                            Component.literal("Fixture gravity"), null, null, by -> {
                                effects.clear();
                                return true;
                            }, null));
                    var page = scene.open();
                    var world = page.world();
                    int place = world.effects().stream().map(effect -> effect.key()).toList().indexOf(
                            new WorldEffects.Key(provider, "gravity"));
                    scene.clear();
                    scene.arm(page, new TargetRef(TargetKind.WORLD, world.effectRow(place)),
                            order(cancel, TargetMode.WORLD, 0), -1);
                    helper.assertTrue(effects.isEmpty(), "The fixture effect was not cancelled");
                    scene.assertShown(cancel, near ? other : scene.player);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anErasedCreatureIsShownWhereItComesBack(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.fullCorpse();
            var cow = scene.creature();
            helper.assertTrue(DisplacedPlayers.erase(scene.player, cow, 600) && cow.isRemoved(),
                    "The fixture did not erase its cow");
            var page = scene.open();
            var row = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
            scene.clear();
            scene.arm(page, row, order(RESTORE, TargetMode.CROSSHAIR, 0), -1);
            scene.assertUndone(scene.back(cow));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aVesselIsShownWhereItsCreatureComesBack(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.fullCorpse();
            var cow = scene.creature();
            var stick = new ConversionResult(ConversionResult.Kind.ITEM, ResourceLocation.withDefaultNamespace("stick"));
            var cast = ConversionService.convert(scene.player, cow, stick, 160, null, () -> true);
            helper.assertTrue(cast.success() && cow.isRemoved(), "The fixture did not reshape its cow: " + cast);
            var page = scene.open();
            helper.assertValueEqual(page.restorable().size(), 1, "Vessels on the page");
            scene.clear();
            scene.arm(page, page.restorable().getFirst().target(), order(RESTORE, TargetMode.CROSSHAIR, 0), -1);
            scene.assertUndone(scene.back(cow));
        }
        helper.succeed();
    }

    /** No client has the body any more that was written on, so the picture names what it was turned into as well. */
    @GameTest(template = "empty", batch = BATCH)
    public static void whatABeingWasTurnedIntoIsInItsPicture(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.fullCorpse();
            TwohOwnedItems.add(scene.player, Items.STICK);
            TwohOwnedItems.add(scene.player, Items.STONE);
            TwohSoulEnergy.set(scene.player, 10_000_000);
            var level = helper.getLevel();
            for (var order : List.of(TwohAuthorScene.form(FormKind.ENTITY, EntityType.getKey(EntityType.PIG)),
                    TwohAuthorScene.form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")),
                    TwohAuthorScene.form(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("stone")))) {
                var cow = scene.creature();
                scene.clear();
                var written = TwohOverwriteWrites.write(scene.player,
                        new TwohOverwriteRuntime.Bound(TargetKind.MARK, cow.getUUID(), false), new TargetRef(TargetKind.MARK, 0), order);
                helper.assertValueEqual(written.code(), ResultCode.SUCCESS, "The fixture form " + order.result());
                helper.assertTrue(cow.isRemoved(), "The fixture kept the body it reshaped");
                var form = ConversionService.recordsFor(scene.player).getFirst();
                var shown = scene.successes();
                helper.assertTrue(shown.size() == 1 && shown.getFirst().targets().size() == 2
                                && shown.getFirst().targets().getFirst().entityId() == cow.getId()
                                && shown.getFirst().operations().stream().map(OverwriteFxPayload.OperationFx::targetIndex).toList()
                                        .equals(List.of(0)),
                        "One picture must name the written body and then, without an operation, what it is now: " + shown);
                var now = shown.getFirst().targets().get(1);
                var there = now.entityId() >= 0 ? ConversionService.being(level, level.getEntity(now.entityId()))
                        : ConversionService.being(level, now.position());
                helper.assertTrue(there.isPresent() && there.get().id().equals(form.id())
                                && (now.entityId() < 0) == (order.result().kind() == FormKind.BLOCK),
                        "What stands there after " + order.result() + " is not in the picture: " + now);
                helper.assertTrue(ConversionService.restore(scene.player, form.id(), () -> true).success(),
                        "The fixture could not undo " + order.result());
                scene.back(cow).discard();
            }
        }
        helper.succeed();
    }

    /** The same of a block, of a thing and of what he holds: what was made of it is another body or stands in another cell. */
    @GameTest(template = "empty", batch = BATCH + "_turned")
    public static void whatABlockOrAThingWasTurnedIntoIsInItsPicture(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var author = scene.author();
        TwohOwnedItems.add(author, Items.STONE);
        var pig = TwohAuthorScene.form(FormKind.ENTITY, EntityType.getKey(EntityType.PIG));
        var rack = TwohAuthorScene.form(FormKind.ENTITY, EntityType.getKey(EntityType.ARMOR_STAND));
        var stick = TwohAuthorScene.form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick"));
        var stone = TwohAuthorScene.form(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("stone"));

        // one after the other in the same place, which is free again for the next
        var place = new BlockPos(3, 2, 2);
        for (var type : List.of(EntityType.BOAT, EntityType.MINECART)) {
            for (var order : List.of(pig, stick, stone)) {
                var thing = type.create(scene.level);
                thing.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(place)));
                thing.setNoGravity(true);
                helper.assertTrue(scene.level.addFreshEntity(thing), "Could not spawn " + thing);
                var now = turned(scene, aimedAt(scene, thing), order);
                assertStands(scene, order, now);
                helper.assertTrue(thing.isRemoved(), "The fixture kept " + thing);
                if (now.entityId() < 0) scene.level.removeBlock(now.position(), false);
                else scene.level.getEntity(now.entityId()).discard();
            }
        }

        int row = 2;
        for (var order : List.of(pig, rack, stick)) {
            var cell = scene.block(new BlockPos(3, 2, row++));
            assertStands(scene, order, turned(scene, aimedAt(scene, cell), order));
        }
        for (var made : Map.of(new BlockPos(1, 2, 4), pig, new BlockPos(1, 2, 5), rack, new BlockPos(4, 2, 3), stone).entrySet()) {
            var at = helper.absoluteVec(Vec3.atBottomCenterOf(made.getKey()));
            var drop = new ItemEntity(scene.level, at.x, at.y, at.z, new ItemStack(Items.COAL, 2), 0, 0, 0);
            drop.setNoGravity(true);
            helper.assertTrue(scene.level.addFreshEntity(drop), "Could not spawn the coal");
            assertStands(scene, made.getValue(), turned(scene, aimedAt(scene, drop), made.getValue()));
        }
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
        assertStands(scene, pig, turned(scene, new TwohOverwriteRuntime.Bound(TargetKind.HELD_MAIN, null, false),
                TwohRealmFormsGameTests.into(TargetMode.HELD_MAIN, FormKind.ENTITY, "pig", true)));

        // a being that is a thing by now looks for its room itself
        var cow = scene.cow(new BlockPos(2, 2, 4));
        helper.assertTrue(OverwriteMarks.contact(author, cow), "Could not mark the cow");
        var vessel = turned(scene, new TwohOverwriteRuntime.Bound(TargetKind.MARK, cow.getUUID(), false), stick);
        assertStands(scene, stick, vessel);
        assertStands(scene, stone, turned(scene, aimedAt(scene, scene.level.getEntity(vessel.entityId())), stone));

        var cell = scene.block(new BlockPos(4, 2, 1));
        helper.assertTrue(turned(scene, aimedAt(scene, cell), stone) == null && scene.level.getBlockState(cell).is(Blocks.STONE),
                "Another block in the same cell is what the picture names already");
        helper.succeed();
    }

    private static TwohOverwriteRuntime.Bound aimedAt(TwohAuthorScene scene, BlockPos cell) {
        return TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR,
                OverwriteTargetLock.on(scene.level, cell, Direction.UP, TwohOverwriteRuntime.standFor(scene.author())));
    }

    private static TwohOverwriteRuntime.Bound aimedAt(TwohAuthorScene scene, Entity thing) {
        return TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR,
                OverwriteTargetLock.on(thing, TwohOverwriteRuntime.standFor(scene.author())));
    }

    /** What the picture of this change says stands there now; null where it names nothing but the target. */
    private static @Nullable TargetDescriptor turned(TwohAuthorScene scene, TwohOverwriteRuntime.Bound target, TwohOverwriteOrder order) {
        scene.owner.drain(OverwriteFxPayload.class);
        scene.write(target, order);
        var shown = scene.owner.drain(OverwriteFxPayload.class).stream().filter(fx -> fx.kind() == FxKind.SUCCESS).toList();
        scene.helper.assertTrue(shown.size() == 1 && shown.getFirst().operations().stream()
                        .map(OverwriteFxPayload.OperationFx::targetIndex).toList().equals(List.of(0)),
                "One picture must name the one operation on " + target + ": " + shown);
        var targets = shown.getFirst().targets();
        return targets.size() == 1 ? null : targets.get(1);
    }

    private static void assertStands(TwohAuthorScene scene, TwohOverwriteOrder order, @Nullable TargetDescriptor now) {
        var id = order.result().id();
        var body = now == null ? null : scene.level.getEntity(now.entityId());
        scene.helper.assertTrue(now != null && switch (order.result().kind()) {
            case BLOCK -> now.entityId() < 0 && BuiltInRegistries.BLOCK.getKey(scene.level.getBlockState(now.position()).getBlock()).equals(id);
            case ITEM -> body instanceof ItemEntity drop && BuiltInRegistries.ITEM.getKey(drop.getItem().getItem()).equals(id);
            case ENTITY -> body != null && EntityType.getKey(body.getType()).equals(id);
        }, "What stands there as " + id + " is not in the picture: " + now);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aWorldRuleIsNotShownAsHealing(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var player = scene.player;
            var id = TheWorldOverHeavenAddon.id("no_teleport");
            var definitions = WorldRuleViews.definitions();
            int index = definitions.stream().map(WorldRuleDefinition::id).toList().indexOf(id);
            var rule = TwohWorldRuleOrder.fromWire(definitions,
                    new WorldOrder(index, -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 16));
            scene.open();
            scene.clear();
            try {
                var result = TwohOverwriteWrites.write(player, new TwohOverwriteRuntime.Bound(TargetKind.WORLD, null, false),
                        new TargetRef(TargetKind.WORLD, -1), TwohOverwriteOrder.worldRule(rule));
                helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "The fixture world rule");
                var shown = scene.successes();
                helper.assertTrue(shown.size() == 1 && shown.getFirst().group().equals("world")
                                && player.blockPosition().equals(shown.getFirst().targets().getFirst().position()),
                        "A world rule needs a picture of its own where it was written: " + shown);
            } finally {
                scene.dropRules();
            }
        }
        helper.succeed();
    }

    /** A rule may share its id with an operation, as "growth" does with a healing one: the client knows only operations. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aWorldRuleNamedLikeAnOperationKeepsItsOwnPicture(GameTestHelper helper) {
        var settings = TwohWorldRules.configureSettings(() -> TwohWorldRules.Settings.DEFAULT);
        var limits = TwohWorldRules.configureLimits(player -> TwohWorldRules.Limits.UNRESTRICTED);
        try (var scene = new Scene(helper)) {
            var operations = OverwriteDefinitions.current();
            var definitions = WorldRuleViews.definitions();
            var twins = new ArrayList<ResourceLocation>();
            for (int index = 0; index < definitions.size(); index++) {
                var rule = definitions.get(index);
                if (operations.operation(rule.id()) == null) continue;
                twins.add(rule.id());
                var scope = rule.scopes().getFirst();
                boolean number = rule.inputKind() == InputKind.INTEGER;
                var order = TwohWorldRuleOrder.fromWire(definitions, new WorldOrder(index,
                        number || rule.inputKind() == InputKind.NONE ? -1 : 0, scope, rule.forms().getLast(),
                        scope == RuleScope.RADIUS ? 16 : 0, number ? rule.integerBounds().min() : null));
                scene.open();
                scene.clear();
                try {
                    var result = TwohOverwriteWrites.write(scene.player,
                            new TwohOverwriteRuntime.Bound(TargetKind.WORLD, null, false),
                            new TargetRef(TargetKind.WORLD, -1), TwohOverwriteOrder.worldRule(order));
                    helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "The fixture world rule " + rule.id());
                    var shown = scene.successes();
                    helper.assertTrue(shown.size() == 1 && shown.getFirst().group().equals("world")
                                    && shown.getFirst().operations().stream()
                                            .allMatch(fx -> operations.operation(fx.operationId()) == null),
                            "The world rule " + rule.id() + " is shown as the operation of the same name: " + shown);
                } finally {
                    scene.dropRules();
                }
            }
            helper.assertTrue(twins.contains(TheWorldOverHeavenAddon.id("growth")),
                    "No rule shares its id with an operation, so nothing was checked: " + twins);
        } finally {
            TwohWorldRules.configureLimits(limits);
            TwohWorldRules.configureSettings(settings);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void overHeavenShowsOnlyThoseItWasWrittenOn(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.fullCorpse();
            var written = scene.creature();
            var refused = scene.creature();
            Consumer<RealityOverwriteEvent.Pre> refuse = event -> {
                if (event.user() == scene.player && event.target() == refused) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Pre.class, refuse);
            var clock = helper.getLevel().getServer().getWorldData().overworldData();
            long now = clock.getGameTime();
            var runtime = new TwohOverwriteRuntime();
            try {
                scene.clear();
                helper.assertTrue(runtime.startOverHeaven(scene.player), "The fixture did not start Over Heaven");
                int required = scene.packets.stream().filter(OverwriteFxPayload.class::isInstance)
                        .map(OverwriteFxPayload.class::cast).filter(fx -> fx.kind() == FxKind.CHARGE_START)
                        .findFirst().orElseThrow().totalTicks();
                clock.setGameTime(now + required);
                helper.assertTrue(runtime.releaseCharge(scene.player, true), "Over Heaven was written on nobody");
            } finally {
                clock.setGameTime(now);
                NeoForge.EVENT_BUS.unregister(refuse);
            }
            helper.assertTrue(!OverwriteStates.records(written).isEmpty() && OverwriteStates.records(refused).isEmpty(),
                    "The fixture needs one creature written on and one that was refused");
            var shown = scene.successes();
            helper.assertValueEqual(shown.size(), 1, "Pictures of one Over Heaven");
            var fx = shown.getFirst();
            var targets = fx.targets().stream().map(TargetDescriptor::entityId).toList();
            helper.assertTrue(targets.contains(written.getId()) && !targets.contains(refused.getId()),
                    "Over Heaven must show on " + written.getId() + " and not on " + refused.getId() + ": " + targets);
            helper.assertValueEqual(fx.operations().stream().map(OverwriteFxPayload.OperationFx::targetIndex).toList(),
                    java.util.stream.IntStream.range(0, targets.size()).boxed().toList(), "Each target's own operation");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void endingAnOwnWorldRuleIsSeenAndHeard(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var player = scene.player;
            var cast = TwohWorldRules.cast(player, new TwohWorldRules.Request(TheWorldOverHeavenAddon.id("no_teleport"),
                    "", Scope.AREA, Form.HELD, 16));
            helper.assertTrue(cast.success() && cast.zone() != null, "The fixture world rule: " + cast);
            try {
                var page = scene.open();
                scene.clear();
                scene.send(new OverwriteZoneStopPayload(page.nonce(), cast.zone().id()));
                helper.assertValueEqual(TwohWorldRules.ownedCount(player.server, player.getUUID()), 0L, "Rules left");
                scene.assertUndone(player);
            } finally {
                scene.dropRules();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void endingAnOwnTimeFlowIsSeenAndHeard(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var player = scene.player;
            var spec = new TimeFlowSpec(Scope.AREA, 1, 2.5F, TimeFlowSpec.Thought.DISABLED, Map.of(), Map.of());
            var selection = TwohTimeFlow.select(player, spec);
            helper.assertTrue(TwohTimeFlow.install(player, selection, TwohTimeFlow.quote(player, selection)),
                    "The fixture time flow was not installed");
            try {
                var page = scene.open();
                scene.clear();
                scene.send(new TimeFlowPayloads.Stop(page.nonce(), TwohTimeFlow.rows(player).getFirst().id()));
                helper.assertTrue(TwohTimeFlow.rows(player).isEmpty(), "The time flow did not end");
                scene.assertUndone(player);
            } finally {
                TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
            }
        }
        helper.succeed();
    }

    /** He speaks for it, and until then they go on. Not beside the others: it hears every write that sounds. */
    @GameTest(template = "empty", batch = BATCH + "_fists")
    public static void endingTheErasingFistsFromTheListIsSeenAndHeard(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.closeAfterTheTest();
        var player = scene.player;
        helper.assertTrue(TwohFistErasure.start(player) == TwohFistErasure.Start.STARTED,
                "The fixture did not start the erasing fists");
        scene.clear();
        scene.send(new OverwriteClientPayloads.EndProcess(TwohFistErasure.processId(player)));
        helper.assertValueEqual(scene.spoken(), 1L, "His lines at the press");
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks(), () -> {
            helper.assertTrue(TwohFistErasure.processId(player) != -1 && scene.successes().isEmpty() && scene.heard.isEmpty(),
                    "The erasing fists ended before he had said his line");
            scene.clear();
        });
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            helper.assertValueEqual(TwohFistErasure.processId(player), -1L, "The erasing fists still run");
            scene.assertUndone(player);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatTheErasingFistsTakeIsSeen(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            var stand = PowerClass.STAND.attachGet(scene.player).getSummonedStandEntity();
            var place = helper.absoluteVec(new Vec3(2.5, 11, 2.5));
            var block = helper.absolutePos(new BlockPos(2, 13, 2));
            helper.assertTrue(TwohFistErasure.start(scene.player) == TwohFistErasure.Start.STARTED,
                    "The fixture did not start the erasing fists");
            try {
                var drop = new ItemEntity(level, place.x, place.y, place.z, new ItemStack(Items.STICK));
                helper.assertTrue(level.addFreshEntity(drop), "The fixture could not drop its stick");
                scene.clear();
                helper.assertTrue(TwohFistErasure.entityHit(stand, drop) && drop.isRemoved(), "The fists did not take the stick");
                scene.assertShown(TheWorldOverHeavenAddon.id("erase"), drop);

                // No life form, but it lives: it goes the way a creature does.
                var construct = (LivingEntity) BuiltInRegistries.ENTITY_TYPE.get(
                        TheWorldOverHeavenAddon.id("test_fist_owned_construct")).create(level);
                construct.setPos(place);
                helper.assertTrue(level.addFreshEntity(construct), "The fixture could not place its construct");
                scene.clear();
                helper.assertTrue(TwohFistErasure.entityHit(stand, construct) && construct.isRemoved(),
                        "The fists did not take the construct");
                helper.assertTrue(scene.successes().isEmpty() && scene.packets.stream()
                                .filter(AnnihilationPayload.class::isInstance).map(AnnihilationPayload.class::cast)
                                .map(fx -> List.of(fx.entityId(), (int) fx.kind())).toList()
                                .equals(List.of(List.of(construct.getId(), (int) AnnihilationPayload.ERASE))),
                        "A living construct must twist away once: " + scene.packets);

                level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
                scene.clear();
                helper.assertTrue(TwohFistErasure.blockHit(stand, block) && level.getBlockState(block).isAir(),
                        "The fists did not take the stone");
                var shown = scene.successes();
                helper.assertTrue(shown.size() == 1 && shown.getFirst().targets().getFirst().entityId() == -1
                                && block.equals(shown.getFirst().targets().getFirst().position()),
                        "The erased stone must be seen going at " + block + ": " + shown);

                level.setBlockAndUpdate(block, Blocks.BEDROCK.defaultBlockState());
                scene.clear();
                TwohFistErasure.blockHit(stand, block);
                helper.assertTrue(scene.successes().isEmpty(), "Bedrock, which stays, was shown as erased");
            } finally {
                TwohFistErasure.end(scene.player, TwohFistErasure.processId(scene.player));
                level.removeBlock(block, false);
            }
        }
        helper.succeed();
    }

    /** The item page sends all it shows, so an edit that takes one thing off names what stays as well. */
    @GameTest(template = "empty", batch = BATCH)
    public static void anItemEditIsSpokenOnlyWhenItWritesSomething(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.fullCorpse();
            var speed = List.of(new EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 1));
            var sword = new ItemStack(Items.IRON_SWORD);
            var granted = ItemGrantService.prepare(sword, ItemGrantService.Mode.AURA,
                    List.of(new ItemProperties.Effect(speed.getFirst().effect(), 1)), 1_200, ItemGrantService.serverSettings());
            helper.assertTrue(granted.plan() != null && granted.plan().apply(sword, scene.player.getUUID(), 0),
                    "The fixture could not grant its sword speed");
            sword.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
            scene.player.setItemInHand(InteractionHand.MAIN_HAND, sword);
            for (boolean unbreakable : new boolean[] {false, true}) {
                var page = scene.open();
                scene.clear();
                scene.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.HELD_MAIN, -1),
                        order(TheWorldOverHeavenAddon.id("item_aura"), TargetMode.HELD_MAIN, 0).wire(-1), -1, List.of(),
                        new ItemEdit("HELD", speed, 1_200, false, false, 0, unbreakable, false)));
                helper.assertTrue(scene.player.getMainHandItem().has(DataComponents.UNBREAKABLE) == unbreakable,
                        "The fixture's edit did not turn unbreakable to " + unbreakable);
                helper.assertTrue(scene.successes().size() == 1 && scene.heard.size() == 1
                                && scene.heard.getFirst().cue().equals(NEGATE_CUE) != unbreakable
                                && scene.spoken() == (unbreakable ? 1 : 0),
                        "An edit that turned unbreakable to " + unbreakable + ": " + scene.successes().size() + " pictures, "
                                + scene.heard + ", " + scene.spoken() + " lines");
            }
        }
        helper.succeed();
    }

    /** Not beside the others: it hears every write that sounds while he says his line. */
    @GameTest(template = "empty", batch = BATCH + "_spoken")
    public static void aRaceChangeAndItsUndoAreSeen(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.closeAfterTheTest();
        var player = scene.player;
        var page = scene.open();
        var row = new TargetRef(TargetKind.SELF, -1);
        var vampire = ModPlayerPowers.VAMPIRISM.get().getId();
        scene.clear();
        scene.send(new Request(page.nonce(), row, Action.ARM,
                new RaceJobs.Swap(new RaceChange.Order(RaceChange.HUMAN, vampire)), null));
        helper.assertTrue(scene.successes().isEmpty() && scene.heard.isEmpty(), "The race change is seen before he has said his line");
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            helper.assertTrue(PowerClass.PLAYER_POWER.attachGet(player).getPowerType() == ModPlayerPowers.VAMPIRISM.get(),
                    "The fixture race change was refused");
            var shown = scene.successes();
            helper.assertTrue(shown.size() == 1 && shown.getFirst().group().equals("race")
                            && shown.getFirst().targets().getFirst().entityId() == player.getId() && scene.heard.size() == 1,
                    "A race change must be seen and heard once on its target: " + shown + " " + scene.heard);
            helper.assertValueEqual(shown.getFirst().casterEntityId(), player.getId(), "Who changed his own race");
            scene.clear();
            scene.send(new Request(page.nonce(), row, Action.ARM, new RaceJobs.RestoreRace(), null));
            helper.assertValueEqual(scene.spoken(), 1L, "His lines at the press");
            helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks(), scene::clear);
            helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
                helper.assertTrue(PowerClass.PLAYER_POWER.attachGet(player).getPowerType() == null, "The race did not go back");
                scene.assertUndone(player);
                helper.succeed();
            });
        });
    }

    private static TwohOverwriteOrder order(ResourceLocation id, TargetMode mode, double magnitude) {
        return new TwohOverwriteOrder(id, mode, magnitude, "", "", false, null);
    }

    private record Heard(ResourceLocation cue, Vec3 at) {}

    /** A TWOH user in the level: what he is sent, and the write cues that sound while the scene runs. */
    static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final TwohMockPlayer player;
        final List<CustomPacketPayload> packets = new ArrayList<>();
        final List<Heard> heard = new ArrayList<>();
        final List<Entity> bodies = new ArrayList<>();
        private final Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel && event.getSound() != null) {
                var id = event.getSound().value().getLocation();
                if (id.getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID) && id.getPath().startsWith("twoh.overwrite_")) {
                    heard.add(new Heard(id, event.getPosition()));
                }
            }
        };

        Scene(GameTestHelper helper) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) packets.add(custom.payload());
            });
            var connection = player.connection.getConnection();
            NetworkRegistry.configureMockConnection(connection);
            NetworkRegistry.onMinecraftRegister(connection, Set.of(TimeFlowPayloads.Stop.TYPE.id(),
                    TimeFlowPayloads.Edit.TYPE.id(), TimeFlowPayloads.StatePart.TYPE.id()));
            helper.getLevel().addNewPlayer(player);
            var stand = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                            && stand.summon(player, power) && TwohSoulEnergy.grantAscension(player),
                    "The fixture could not summon TWOH and complete Ascension");
            TwohSoulEnergy.set(player, 50_000);
            NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, listener);
        }

        /** For a test that goes on after its first tick, however it ends. */
        void closeAfterTheTest() {
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo test) {}
                @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
                @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
                @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
            });
        }

        void fullCorpse() {
            if (TwohCorpseLimits.restrictionsEnabled()) TwohMaterialAreaRuntimeGameTests.giveFullCorpse(player);
        }

        Mob creature() {
            var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
            bodies.add(cow);
            helper.assertTrue(OverwriteMarks.contact(player, cow), "The fixture could not mark its cow");
            return cow;
        }

        void speed(LivingEntity target) {
            var speed = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("effect_beneficial"));
            helper.assertTrue(LivingOverwriteHandlers.apply(player, target, speed, "minecraft:speed", 1, null, 17),
                    "The fixture could not write on its target");
        }

        OverwritePagePayload open() {
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "The fixture could not open the page");
            var state = TwohOverwriteRuntime.state(player);
            return state.session.open(player, state);
        }

        void send(CustomPacketPayload payload) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
        }

        void arm(OverwritePagePayload page, TargetRef target, TwohOverwriteOrder order, int record) {
            send(new OverwriteClientPayloads.Arm(page.nonce(), target, order.wire(record), -1));
        }

        void undoFromList() {
            long row = TwohOverwriteView.authored(player).getFirst().id();
            clear();
            send(new OverwriteClientPayloads.EndProcess(row));
        }

        void clear() {
            packets.clear();
            heard.clear();
        }

        /** The body an undo brought back, which is another entity under the same identity. */
        Entity back(Entity erased) {
            @Nullable Entity body = helper.getLevel().getEntity(erased.getUUID());
            helper.assertTrue(body != null && body != erased, "The undo did not bring the creature back");
            bodies.add(body);
            return body;
        }

        List<OverwriteFxPayload> successes() {
            return packets.stream().filter(OverwriteFxPayload.class::isInstance).map(OverwriteFxPayload.class::cast)
                    .filter(fx -> fx.kind() == FxKind.SUCCESS).toList();
        }

        long spoken() {
            return packets.stream().filter(PlayVoiceLinePacket.class::isInstance).count();
        }

        TargetDescriptor assertShown(ResourceLocation operation, Entity body) {
            var shown = successes();
            helper.assertTrue(shown.size() == 1 && shown.getFirst().targets().size() == 1
                            && shown.getFirst().targets().getFirst().entityId() == body.getId()
                            && shown.getFirst().operations().size() == 1
                            && shown.getFirst().operations().getFirst().operationId().equals(operation),
                    "Expected one picture of " + operation + " on entity " + body.getId() + ": " + shown);
            return shown.getFirst().targets().getFirst();
        }

        void assertUndone(Entity body) {
            assertShown(RESTORE, body);
            helper.assertValueEqual(successes().getFirst().casterEntityId(), body == player ? player.getId() : -1,
                    "Who took it back, named only where that is the target itself");
            helper.assertValueEqual(heard, List.of(new Heard(NEGATE_CUE, body.position())), "Cues of an undo");
            helper.assertValueEqual(spoken(), 0L, "DIO's lines on undoing his own write");
        }

        void dropRules() {
            TwohWorldRules.zones(helper.getLevel()).stream().filter(zone -> zone.owner().equals(player.getUUID()))
                    .forEach(zone -> TwohWorldRules.remove(player.server, zone.id()));
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.unregister(listener);
            for (var row : DisplacedPlayers.rows(player)) DisplacedPlayers.restore(player, row.id());
            for (var body : bodies) {
                OverwriteMarks.forget(player, body.getUUID());
                body.discard();
            }
            TwohOverwriteRuntime.clear(player);
        }
    }
}
