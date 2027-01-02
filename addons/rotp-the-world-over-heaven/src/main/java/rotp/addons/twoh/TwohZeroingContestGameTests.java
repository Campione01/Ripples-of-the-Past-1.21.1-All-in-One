package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.time.TwohZeroing;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.addons.twoh.time.ZeroingContest.Standing;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleZone;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;


/** A Return to Zero against whoever wrote with The World Over Heaven: the one with more parts of the Corpse has his way. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohZeroingContestGameTests {
    private static final String BATCH = "twoh_zeroing_contest";
    private static final Set<UUID> ZEROERS = new HashSet<>();

    static {
        WorldStateExemptions.register(TheWorldOverHeavenAddon.id("zeroing_contest_gametest"),
                entity -> ZEROERS.contains(entity.getUUID()));
    }

    /** The parts of the writer and of Requiem's user for each of the three answers. */
    private enum Case {
        MORE(2, 1), SAME(1, 1), LESS(1, 2);

        private final int writer;
        private final int requiem;

        Case(int writer, int requiem) {
            this.writer = writer;
            this.requiem = requiem;
        }

        private void hold(LivingEntity writer, LivingEntity requiem) {
            TwohMockPlayer.holdParts(writer, this.writer);
            TwohMockPlayer.holdParts(requiem, this.requiem);
        }
    }

    private TwohZeroingContestGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void partsDecideAboutMarksAndOverwrites(GameTestHelper helper) {
        for (var parts : Case.values()) {
            var author = writer(helper);
            var requiem = requiem(helper);
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2));
            parts.hold(author, requiem);
            try {
                for (var target : List.of(requiem, cow)) {
                    helper.assertTrue(OverwriteMarks.contact(author, target), "Fixture mark on " + target);
                    var strength = Objects.requireNonNull(OverwriteDefinitions.current().operation(
                            TheWorldOverHeavenAddon.id("effect_beneficial")));
                    helper.assertTrue(LivingOverwriteHandlers.apply(author, target, strength, "minecraft:resistance", 1, null, 600),
                            "Fixture overwrite on " + target);
                }

                ZeroingEvent.post(requiem, helper.getLevel(), cow.getBoundingBox().inflate(8), false);

                helper.assertValueEqual(OverwriteMarks.hasMark(author, requiem), parts == Case.MORE, parts + ": his own mark is left");
                helper.assertValueEqual(OverwriteMarks.hasMark(author, cow), parts != Case.LESS, parts + ": a mark beside him is left");
                helper.assertValueEqual(requiem.hasEffect(MobEffects.DAMAGE_RESISTANCE) && !OverwriteStates.records(requiem).isEmpty(),
                        parts != Case.LESS, parts + ": what was written on him is left");
                helper.assertTrue(cow.hasEffect(MobEffects.DAMAGE_RESISTANCE), parts + ": what was written on another went with his");
            } finally {
                end(requiem);
                cow.discard();
                OverwriteMarks.clear(author);
                author.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aFormIsUndoneDownToTheWriterWhoHasNoFewer(GameTestHelper helper) {
        var strong = new TwohOnlinePlayer(helper, new BlockPos(0, 1, 0)).player();
        var weak = new TwohOnlinePlayer(helper, new BlockPos(2, 1, 0)).player();
        ServerPlayer requiem = new TwohOnlinePlayer(helper, new BlockPos(1, 1, 2)).player();
        PowerClass.STAND.attachGet(requiem).setStand(ModStands.THE_WORLD.get());
        ZEROERS.add(requiem.getUUID());
        TwohMockPlayer.holdParts(strong, 2);
        TwohMockPlayer.holdParts(requiem, 1);
        try {
            become(helper, weak, requiem, EntityType.COW);
            var kept = become(helper, strong, requiem, EntityType.PIG);
            become(helper, weak, requiem, EntityType.CHICKEN);
            var region = requiem.getBoundingBox().inflate(8);

            ZeroingEvent.post(requiem, helper.getLevel(), region, false);
            var form = ConversionService.record(requiem.server, kept).orElse(null);
            helper.assertTrue(form != null && form.active() && form.author().equals(strong.getUUID()),
                    "The change of a writer with more parts did not stay on top: " + form);
            ZeroingEvent.post(requiem, helper.getLevel(), region, false);
            helper.assertTrue(ConversionService.record(requiem.server, kept).isPresent(), "A second zeroing went through to it");

            TwohMockPlayer.holdParts(strong, 0);
            ZeroingEvent.post(requiem, helper.getLevel(), region, false);
            helper.assertTrue(!ConversionService.concerns(requiem.server, requiem.getUUID()), "He is not himself again");
        } finally {
            ZEROERS.remove(requiem.getUUID());
        }
        helper.succeed();
    }

    /** Newest first: the first body has two writes on it, one over the other, and the second is gone. */
    @GameTest(template = "empty", batch = BATCH + "_since")
    public static void whatASmallerWriterWroteSinceIsTakenBack(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var author = scene.author();
        var requiem = requiem(helper);
        requiem.setPos(helper.absoluteVec(new Vec3(2.5, 2, 5.5)));
        var stronger = order(TargetMode.SELF, "attr/max_health", 50);
        var made = scene.cow(TwohAuthorScene.TARGET);
        var erased = scene.cow(TwohAuthorScene.OTHER);
        float health = made.getMaxHealth();
        try {
            for (var body : List.of(made, requiem)) scene.write(body, TwohAuthorScene.order("attr/max_health", 50));
            scene.write(made, TwohAuthorScene.form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
            scene.write(erased, TwohAuthorScene.order("erase"));
            scene.write(new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false), stronger);
            author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            scene.write(new TwohOverwriteRuntime.Bound(TargetKind.HELD_MAIN, null, false),
                    order(TargetMode.HELD_MAIN, "item_unbreakable", 1));
            var tool = author.getMainHandItem();
            requiem.getInventory().add(tool.copy());
            var drop = new ItemEntity(scene.level, requiem.getX(), requiem.getY(), requiem.getZ(), tool.copy());
            scene.level.addFreshEntity(drop);
            var here = helper.absolutePos(TwohAuthorScene.TARGET);
            rule(helper, author, Scope.AREA, Form.INSCRIBED, here);
            rule(helper, author, Scope.AREA, Form.HELD, here);
            var reachingBeyond = Set.of(rule(helper, author, Scope.AREA, Form.INSCRIBED, here.east(40)),
                    rule(helper, author, Scope.DIMENSION, Form.INSCRIBED, here));
            var chunk = new ChunkPos(here);
            slow(helper, author, Scope.AREA, chunk);
            slow(helper, author, Scope.AREA, new ChunkPos(chunk.x + 4, chunk.z));
            slow(helper, author, Scope.DIMENSION, chunk);

            long now = scene.server.overworld().getGameTime();
            // Wide enough for the middle of its chunk, wherever in that the test stands.
            var region = new AABB(here).inflate(9);
            Case.LESS.hold(author, requiem);
            helper.assertValueEqual(TwohZeroing.takeBackSince(scene.level, region, now, requiem), Map.of(), "Nothing was written after this moment");
            helper.assertValueEqual(TwohZeroing.takeBackSince(scene.level, region.move(0, 0, -40), now - 1, requiem), Map.of(), "Nothing was written there");
            for (var parts : Case.values()) {
                parts.hold(author, requiem);
                boolean goes = parts == Case.LESS;
                helper.assertValueEqual(TwohZeroing.takeBackSince(scene.level, region, now - 1, requiem),
                        goes ? Map.of(author.getUUID(), 8) : Map.of(), parts + ": what was taken back");
                var flows = TwohTimeFlow.rows(author);
                helper.assertTrue(flows.size() == (goes ? 2 : 3) && flows.stream().noneMatch(flow -> goes
                        && flow.spec().scope() == Scope.AREA && flow.chunkX() == chunk.x), parts + ": the time flows left: " + flows);
                var rules = rules(author);
                helper.assertTrue(rules.containsAll(reachingBeyond) && rules.size() == (goes ? 2 : 4), parts + ": the rules left: " + rules);
                for (var cow : List.of(made, erased)) {
                    helper.assertValueEqual(scene.loaded(cow.getUUID()) instanceof LivingEntity back && back.isAlive()
                            && back.getMaxHealth() == health && OverwriteStates.records(back).isEmpty(), goes, parts + ": back as it was: " + cow);
                }
                helper.assertValueEqual(OverwriteStates.records(requiem).isEmpty(), goes, parts + ": he is free of it");
                helper.assertValueEqual(requiem.getInventory().contains(new ItemStack(Items.DIAMOND_PICKAXE)), goes, parts + ": the tool he carries");
                helper.assertValueEqual(drop.getItem().has(DataComponents.UNBREAKABLE), !goes, parts + ": the tool on the ground");
                helper.assertTrue(OverwriteStates.records(author).size() == 1 && tool.has(DataComponents.UNBREAKABLE)
                        && author.getMainHandItem() == tool, parts + ": the writer lost what he has on himself");
            }
            helper.assertValueEqual(TwohZeroing.takeBackSince(scene.level, region, now - 1, requiem), Map.of(), "The same once more");
        } finally {
            rules(author).forEach(id -> TwohWorldRules.remove(scene.server, id));
            TwohTimeFlow.rows(author).forEach(flow -> TwohTimeFlow.stop(author, flow.id()));
            end(requiem);
            clear(author);
        }
        helper.succeed();
    }

    /**
     * Whoever posts it: what a smaller writer wrote since is gone before the rewind looks at the world, and what another wrote
     * lets nothing begin, on a cow of the region wherever she is by now.
     */
    @GameTest(template = "empty", batch = BATCH + "_start")
    public static void theStartOfAReturnToZeroTakesBackWhatWasWrittenSince(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var requiem = requiem(helper);
        scene.onEnd(() -> end(requiem));
        var cow = scene.cow(TwohAuthorScene.TARGET);
        float health = cow.getMaxHealth();
        long moment = scene.level.getGameTime() - 1;
        for (boolean isAway : new boolean[]{false, true}) {
            scene.write(cow, TwohAuthorScene.order("attr/max_health", 50));
            var region = cow.getBoundingBox().inflate(4).move(0, 0, isAway ? -40 : 0);
            for (var parts : Case.values()) {
                String when = parts + (isAway ? ", the cow has left: " : ": ");
                parts.hold(scene.author(), requiem);
                helper.assertValueEqual(ZeroingStartEvent.post(requiem, scene.level, region, moment, Set.of(),
                        isAway ? List.of(cow) : List.of()), parts == Case.LESS, when + "it begins");
                helper.assertValueEqual(cow.getMaxHealth() == health && OverwriteStates.records(cow).isEmpty(), parts == Case.LESS,
                        when + "what was written on the cow is gone");
            }
        }
        helper.succeed();
    }

    /** He has written nothing at first: that he cannot be taken back himself is enough. */
    @GameTest(template = "empty", batch = BATCH + "_user")
    public static void noReturnToZeroBeginsAgainstAUserWithNoFewerParts(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var requiem = requiem(helper);
        scene.onEnd(() -> end(requiem));
        var cow = scene.cow(TwohAuthorScene.TARGET);
        float health = cow.getMaxHealth();
        var region = cow.getBoundingBox().inflate(4);
        var him = Set.of(scene.owner.id());
        long now = scene.level.getGameTime();
        TwohMockPlayer.holdParts(requiem, CorpsePower.PART_COUNT);
        helper.assertFalse(ZeroingStartEvent.post(requiem, scene.level, region, now, him, List.of()), "It begins with the whole Corpse near");
        // One part less than the whole that the scene gives him; the cases below only change what D4C has counted.
        TwohMaterialAreaRuntimeGameTests.giveParts(scene.author(),
                Set.copyOf(CorpsePower.PART_IDS.subList(0, CorpsePower.PART_COUNT - 1)), 20);
        for (var parts : Case.values()) {
            parts.hold(scene.author(), requiem);
            helper.assertValueEqual(ZeroingStartEvent.post(requiem, scene.level, region, now, him, List.of()), parts == Case.LESS,
                    parts + ": it begins with him near");
            helper.assertTrue(ZeroingStartEvent.post(requiem, scene.level, region, now), parts + ": it does not begin, and he was never near");
        }

        scene.write(cow, TwohAuthorScene.order("attr/max_health", 50));
        // D4C counts once more as he logs off, and he has one part.
        TwohMaterialAreaRuntimeGameTests.giveParts(scene.author(), Set.copyOf(CorpsePower.PART_IDS.subList(0, 1)), 20);
        TwohMockPlayer.holdParts(requiem, 1);
        scene.owner.logout();
        helper.assertValueEqual(ZeroingContest.of(scene.owner.id(), requiem), Standing.SAME, "Fixture: his parts, and he has logged off");
        helper.assertFalse(ZeroingStartEvent.post(requiem, scene.level, region, now, him, List.of()), "It begins, and he has only logged off");
        helper.assertFalse(ZeroingStartEvent.post(requiem, scene.level, region, now - 1), "It begins over what he wrote before he logged off");
        helper.assertTrue(cow.getMaxHealth() > health, "What he wrote is gone, and it did not begin");
        TwohMockPlayer.holdParts(requiem, 2);
        helper.assertTrue(ZeroingStartEvent.post(requiem, scene.level, region, now - 1, him, List.of()),
                "It does not begin against somebody with fewer parts who has logged off");
        helper.assertTrue(cow.getMaxHealth() == health && OverwriteStates.records(cow).isEmpty(), "What he wrote before he logged off is left");
        helper.succeed();
    }

    /** Whatever the parts. Only who lives counts: a thing that lies in there does not. */
    @GameTest(template = "empty", batch = BATCH + "_arena", timeoutTicks = 200)
    public static void noReturnToZeroBeginsForSomebodyInAnOpenDarkDimension(GameTestHelper helper) throws IOException {
        var arena = new TwohRealmFormsGameTests.Arena(helper);
        var requiem = requiem(helper);
        arena.onEnd(() -> end(requiem));
        var victim = arena.victim(TwohAuthorScene.OTHER);
        var him = Set.of(victim.id());
        var cow = arena.guest(TwohAuthorScene.TARGET);
        arena.enter(victim.player());
        var thing = new ItemEntity(arena.realm, cow.getX(), cow.getY(), cow.getZ(), new ItemStack(Items.EMERALD));
        var region = new AABB(helper.absolutePos(TwohAuthorScene.TARGET)).inflate(8);
        long moment = arena.level.getGameTime() - 1;
        Case.LESS.hold(arena.author(), requiem);
        helper.assertFalse(ZeroingStartEvent.post(requiem, arena.level, region, moment, him, List.of()), "It begins, and he is in the arena");
        helper.assertFalse(ZeroingStartEvent.post(requiem, arena.level, region, moment, Set.of(), List.of(cow)),
                "It begins, and a cow is in the arena");
        helper.assertTrue(ZeroingStartEvent.post(requiem, arena.level, region, moment, Set.of(), List.of(thing)),
                "It does not begin for a thing in the arena");
        arena.closed(() -> {
            // D4C has counted again in the meantime.
            Case.LESS.hold(arena.author(), requiem);
            helper.assertTrue(ZeroingStartEvent.post(requiem, arena.level, region, moment, him, List.of()),
                    "It does not begin, and the arena is over");
        }).thenSucceed();
    }

    /** The pig he had made of the first cow before the moment is there again; of the second cow he made both since. */
    @GameTest(template = "empty", batch = BATCH + "_forms")
    public static void ofHisFormsOnlyThoseWrittenSinceAreTakenBack(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var author = scene.author();
        var requiem = requiem(helper);
        scene.onEnd(() -> end(requiem));
        var before = scene.cow(TwohAuthorScene.TARGET);
        var since = scene.cow(TwohAuthorScene.OTHER);
        makeOf(scene, before, EntityType.PIG);
        var pig = scene.form(before.getUUID());
        helper.runAfterDelay(2, () -> {
            long moment = scene.level.getGameTime() - 1;
            makeOf(scene, since, EntityType.PIG);
            for (var cow : List.of(before, since)) makeOf(scene, cow, EntityType.SHEEP);
            Case.LESS.hold(author, requiem);

            helper.assertValueEqual(TwohZeroing.takeBackSince(scene.level, new AABB(helper.absolutePos(TwohAuthorScene.TARGET)).inflate(9),
                    moment, requiem), Map.of(author.getUUID(), 3), "What was taken back");
            var left = scene.form(before.getUUID());
            helper.assertTrue(left != null && left.id().equals(pig.id()) && scene.loaded(left.site().entity()) instanceof Pig back
                    && back.isAlive(), "The pig is not there again: " + left);
            helper.assertTrue(scene.form(since.getUUID()) == null, "The second cow is still on record");
            scene.assertBack(since);
            helper.assertTrue(ConversionService.restore(author, left.id(), () -> true).success(), "The pig cannot be undone");
            scene.assertBack(before);
            helper.succeed();
        });
    }

    private static void makeOf(TwohAuthorScene scene, LivingEntity being, EntityType<?> kind) {
        var form = scene.form(being.getUUID());
        var body = form == null ? being : (LivingEntity) scene.loaded(form.site().entity());
        scene.write(body, TwohAuthorScene.form(FormKind.ENTITY, EntityType.getKey(kind)));
    }

    private static long rule(GameTestHelper helper, ServerPlayer author, Scope scope, Form form, BlockPos centre) {
        var cast = TwohWorldRules.cast(author, new TwohWorldRules.Request(TheWorldOverHeavenAddon.id("no_explosion_grief"), "",
                scope, form, scope == Scope.AREA ? 16 : 0), centre);
        helper.assertTrue(cast.success() && cast.zone() != null, "Fixture rule " + scope + " " + form + ": " + cast);
        return cast.zone().id();
    }

    private static void slow(GameTestHelper helper, ServerPlayer author, Scope scope, ChunkPos middle) {
        var spec = new TimeFlowSpec(scope, scope == Scope.AREA ? 1 : 0, 0.5F, TimeFlowSpec.Thought.DISABLED, Map.of(), Map.of());
        var selection = new TwohTimeFlow.Selection(spec, author.level().dimension(), middle, null);
        var quote = TwohTimeFlow.quote(author, selection);
        helper.assertTrue(TwohTimeFlow.install(author, selection, quote), "Fixture time flow " + scope + ": " + quote);
    }

    private static Set<Long> rules(ServerPlayer author) {
        return TwohWorldRules.allZones(author.server).stream().filter(zone -> zone.owner().equals(author.getUUID()))
                .map(WorldRuleZone::id).collect(Collectors.toSet());
    }

    private static TwohOverwriteOrder order(TargetMode mode, String operation, double magnitude) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(operation), mode, magnitude, "", "", false, null);
    }

    private static UUID become(GameTestHelper helper, ServerPlayer author, ServerPlayer target, EntityType<?> type) {
        var done = ConversionService.convert(author, target, ConversionResult.entity(helper.getLevel(), type).orElseThrow(), 160,
                null, () -> true);
        helper.assertTrue(done.success(), "Fixture form " + type + ": " + done);
        return done.recordId();
    }

    /** At him: beside him, or on its way to him. The other one is released away from him, inside the rewound region. */
    @GameTest(template = "empty", batch = BATCH)
    public static void partsDecideAboutReleasedSkills(GameTestHelper helper) {
        // Above the walls of the test: the fog stops at the first one.
        var place = helper.absoluteVec(new Vec3(0.5, 9, 0.5));
        for (var parts : Case.values()) {
            for (String skill : List.of("dark_energy", "knife_attack")) {
                for (double ahead : new double[]{4, -12}) {
                    var author = writer(helper);
                    var requiem = requiem(helper);
                    author.setPos(place);
                    author.lookAt(Anchor.EYES, author.getEyePosition().add(10, 0, 0));
                    requiem.setPos(place.add(ahead, 0, 0));
                    parts.hold(author, requiem);
                    var power = PowerClass.STAND.attachGet(author);
                    try {
                        helper.assertTrue(power.getPowerType().summon(author, power), "Fixture Stand");
                        var stand = power.getSummonedStandEntity();
                        stand.lookAt(Anchor.EYES, stand.getEyePosition().add(10, 0, 0));
                        power.setStamina(power.getMaxStamina());
                        var press = BufferingState.clickOnly();
                        power.getAbility(skill).onKeyPress(helper.getLevel(), author, null, InputMethod.CLICK, 0, press);
                        var cast = stand.getCurStandAction();
                        helper.assertTrue(press.isActionSuccess && cast != null, "Fixture " + skill);
                        cast.setPhaseStart(ActionPhase.PERFORM);
                        cast._tickAction();

                        var region = AABB.ofSize(place, 32, 16, 32);
                        var stopped = TwohTimeIntegration.zeroReleasedSkills(
                                new ZeroingEvent(requiem, helper.getLevel(), region, true));
                        boolean atHim = ahead > 0;
                        helper.assertValueEqual(stopped, parts == Case.LESS || parts == Case.SAME && atHim
                                ? Set.of(author.getUUID()) : Set.of(), parts + ": stopped " + skill + (atHim ? " at him" : " elsewhere"));
                    } finally {
                        TwohTimeIntegration.zeroReleasedSkills(new ZeroingEvent(author, helper.getLevel(),
                                AABB.ofSize(place, 32, 16, 32), true));
                        power.getPowerType().forceUnsummon(author, power);
                        end(requiem);
                        author.discard();
                    }
                }
            }
        }
        helper.succeed();
    }

    /** The cow shows what the wind still does, with him beside it or away from both. */
    @GameTest(template = "empty", batch = BATCH)
    public static void partsDecideAboutTheTwoWhirlwinds(GameTestHelper helper) {
        var place = helper.absoluteVec(new Vec3(0.5, 9, 0.5));
        var region = AABB.ofSize(place, 32, 16, 32);
        for (var parts : Case.values()) {
            for (boolean atHim : new boolean[]{true, false}) {
                boolean stops = parts == Case.LESS || parts == Case.SAME && atHim;
                String what = parts + (atHim ? ": at him, " : ": elsewhere, ");
                var author = writer(helper);
                var requiem = requiem(helper);
                var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2));
                cow.setNoGravity(true);
                var at = place.add(5, 0, 0);
                cow.setPos(at);
                author.setPos(place);
                author.lookAt(Anchor.EYES, cow.getBoundingBox().getCenter());
                requiem.setPos(atHim ? at.add(0, 0, 1.2) : place.add(-12, 0, 0));
                parts.hold(author, requiem);
                var power = PowerClass.STAND.attachGet(author);
                try {
                    helper.assertTrue(power.getPowerType().summon(author, power), "Fixture Stand");
                    var stand = power.getSummonedStandEntity();
                    stand.lookAt(Anchor.EYES, cow.getBoundingBox().getCenter());
                    power.setStamina(power.getMaxStamina());
                    var press = BufferingState.clickOnly();
                    power.getAbility("whirlwind").onKeyPress(helper.getLevel(), author, null, InputMethod.CLICK, 0, press);
                    var cast = stand.getCurStandAction();
                    helper.assertTrue(press.isActionSuccess && cast != null, "Fixture whirlwind");
                    helper.assertValueEqual(TwohTimeIntegration.zeroReleasedSkills(new ZeroingEvent(requiem, helper.getLevel(), region, true)),
                            stops ? Set.of(author.getUUID()) : Set.of(), what + "stopped whirlwind");
                    cast.setPhaseStart(ActionPhase.PERFORM);
                    cast._tickAction();
                    helper.assertValueEqual(cow.getHealth() < cow.getMaxHealth(), !stops, what + "the whirlwind struck");
                    power.getPowerType().forceUnsummon(author, power);

                    var barrage = ((EntityActionAbility) power.getAbility("barrage")).createActionObj();
                    long now = helper.getLevel().getGameTime();
                    cow.setPos(at);
                    helper.assertTrue(TwohArmament.activate(author), "Fixture armament");
                    for (long hit = now - 45; hit <= now; hit++) TwohArmament.landedBarrage(author, barrage, cow, hit, 1, 0);
                    helper.assertTrue(cow.hasEffect(ModStatusEffects.STUN), "Fixture small tornado");
                    helper.assertValueEqual(TwohTimeIntegration.zeroReleasedSkills(new ZeroingEvent(requiem, helper.getLevel(), region, true)),
                            stops ? Set.of(author.getUUID()) : Set.of(), what + "stopped small tornado");
                    cow.setPos(at);
                    TwohArmament.tick(author, now, false);
                    helper.assertValueEqual(cow.position().equals(at), stops, what + "the small tornado let go");
                } finally {
                    power.getPowerType().forceUnsummon(author, power);
                    end(requiem);
                    cow.discard();
                    author.discard();
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aChargedWriteIsTakenFromHimAlone(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var clock = server.getWorldData().overworldData();
        var runtime = new TwohOverwriteRuntime();
        boolean pvp = server.isPvpAllowed();
        boolean hostile = TwohConfig.overwriteHostileOnPlayers();
        // A truce between two players holds only while both are in the server's list.
        var author = new TwohOnlinePlayer(helper, new BlockPos(0, 1, 0)).player();
        var requiem = new TwohOnlinePlayer(helper, new BlockPos(1, 1, 1)).player();
        var power = PowerClass.STAND.attachGet(author);
        power.setStand(TheWorldOverHeavenAddon.TWOH.get());
        TwohSoulEnergy.set(author, 1_000_000);
        PowerClass.STAND.attachGet(requiem).setStand(ModStands.THE_WORLD.get());
        ZEROERS.add(requiem.getUUID());
        for (var parts : Case.values()) {
            var wolf = helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2));
            // One in twenty comes with a Stand (rotp-stand-bearing-creatures), and he may not write on those yet.
            PowerClass.STAND.attachGet(wolf).setStand(null);
            parts.hold(author, requiem);
            long now = clock.getGameTime();
            try {
                server.setPvpAllowed(true);
                TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
                helper.assertTrue(power.getPowerType().summon(author, power) && runtime.startOverHeaven(author), "Fixture charge");

                ZeroingEvent.post(requiem, helper.getLevel(), requiem.getBoundingBox().inflate(8), true);

                clock.setGameTime(now + 400);
                helper.assertTrue(runtime.releaseCharge(author, true), parts + ": the charge did not go on for the others");
                helper.assertTrue(!OverwriteStates.records(wolf).isEmpty(), parts + ": the other one was not written on");
                helper.assertValueEqual(!OverwriteStates.records(requiem).isEmpty(), parts == Case.MORE, parts + ": written on him");
                clock.setGameTime(now);

                clear(wolf);
                clear(requiem);
                wolf.discard();
                helper.assertTrue(runtime.startOverHeaven(author), "Fixture charge on him alone");
                ZeroingEvent.post(requiem, helper.getLevel(), requiem.getBoundingBox().inflate(8), true);
                helper.assertValueEqual(TwohOverwriteRuntime.state(author).charge != null, parts == Case.MORE,
                        parts + ": a charge with nobody left goes on");
            } finally {
                server.setPvpAllowed(pvp);
                TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
                clock.setGameTime(now);
                TwohOverwriteRuntime.clear(author);
                power.getPowerType().forceUnsummon(author, power);
                clear(wolf);
                clear(requiem);
                wolf.discard();
            }
        }
        ZEROERS.remove(requiem.getUUID());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whoeverIsAwayCountsAsHeLeft(GameTestHelper helper) {
        var writer = new TwohOnlinePlayer(helper, new BlockPos(0, 1, 0));
        var requiem = writer(helper);
        var server = requiem.server;
        for (String carried : List.of("saint_corpse_heart", "saint_corpse_spine")) {
            helper.assertTrue(writer.player().getInventory().add(part(carried)), "Fixture " + carried);
        }
        count(writer);
        TwohMockPlayer.holdParts(requiem, 1);
        helper.assertValueEqual(ZeroingContest.of(writer.id(), requiem), Standing.MORE, "Writer online");
        writer.logout();
        helper.assertValueEqual(ZeroingContest.of(writer.id(), requiem), Standing.MORE, "Writer away");
        helper.assertValueEqual(ZeroingContest.of(server, requiem.getUUID(), writer.id()), Standing.LESS, "The same the other way round");
        TwohMockPlayer.holdParts(requiem, 2);
        helper.assertValueEqual(ZeroingContest.of(writer.id(), requiem), Standing.SAME, "Writer away, as many");

        writer.login();
        helper.assertValueEqual(ZeroingContest.of(writer.id(), requiem), Standing.SAME, "Writer back");
        writer.player().getInventory().clearContent();
        count(writer);
        helper.assertValueEqual(ZeroingContest.of(writer.id(), requiem), Standing.LESS, "Writer back, with nothing on him");
        writer.logout();
        helper.assertValueEqual(ZeroingContest.of(writer.id(), requiem), Standing.LESS, "Writer away again, with nothing");
        writer.login();

        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        zombie.setItemSlot(EquipmentSlot.OFFHAND, part("saint_corpse_heart"));
        zombie.setItemSlot(EquipmentSlot.HEAD, part("saint_corpse_left_eye"));
        zombie.setItemSlot(EquipmentSlot.MAINHAND, part("saint_corpse_right_eye"));
        helper.assertValueEqual(ZeroingContest.of(server, requiem.getUUID(), zombie.getUUID()), Standing.LESS,
                "A creature that carries a heart and both eyes");
        helper.succeed();
    }

    /** Lets D4C and then this module look at what he carries, as they do every second. */
    private static void count(TwohOnlinePlayer player) {
        player.player().tickCount = 40;
        player.tick();
    }

    private static ItemStack part(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("rotp_d4c", name)));
    }

    private static TwohMockPlayer writer(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        TwohSoulEnergy.set(author, 1_000_000);
        helper.getLevel().addNewPlayer(author);
        return author;
    }

    static TwohMockPlayer requiem(GameTestHelper helper) {
        var requiem = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(requiem).setStand(ModStands.THE_WORLD.get());
        ZEROERS.add(requiem.getUUID());
        helper.getLevel().addNewPlayer(requiem);
        return requiem;
    }

    static void end(LivingEntity requiem) {
        ZEROERS.remove(requiem.getUUID());
        clear(requiem);
        requiem.discard();
    }

    private static void clear(LivingEntity target) {
        for (var record : new ArrayList<>(OverwriteStates.records(target))) {
            OverwriteStates.restore(target, record.id());
        }
    }
}
