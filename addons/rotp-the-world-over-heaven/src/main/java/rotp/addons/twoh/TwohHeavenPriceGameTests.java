package rotp.addons.twoh;

import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.TwohWorldRules.Limits;
import rotp.addons.twoh.worldrules.TwohWorldRules.Request;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohHeavenPriceGameTests {
    private static final String BATCH = "twoh_heaven_prices";
    private static final ResourceLocation ANCHOR = TheWorldOverHeavenAddon.id("pos_anchor");
    private static final long SOULS = 2_000;

    private TwohHeavenPriceGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRuleAreaInHeavenCostsNoMoreThanAllOfItAndEndsWithIt(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            var whole = TwohWorldRules.quote(heaven.owner, rule("no_projectile_damage", Scope.REALM, Form.INSCRIBED));
            var written = rule("no_projectile_damage", Scope.AREA, Form.INSCRIBED);
            helper.assertValueEqual(whole.openingSouls(), 35L, "The rule for the whole Heaven");
            helper.assertValueEqual(TwohWorldRules.quote(heaven.owner, written).openingSouls(), 35L, "The same rule around him");
            var held = TwohWorldRules.quote(heaven.owner, rule("no_projectile_damage", Scope.AREA, Form.HELD));
            helper.assertTrue(held.status() == Code.OK && held.openingSouls() <= 35 && held.soulsPerSecond() == 0,
                    "Holding an area costs more than holding the Heaven: " + held);

            var cast = TwohWorldRules.cast(heaven.owner, written);
            helper.assertTrue(cast.success() && heaven.session.equals(cast.zone().realm())
                            && TwohSoulEnergy.get(heaven.owner) == SOULS - 35,
                    "The area was not written at the Heaven's price into the session: " + cast);
            helper.assertValueEqual(TwohWorldRules.quoteRestore(heaven.owner, cast.zone().id()).status(), Code.OK,
                    "Its author can undo it");
            helper.assertTrue(RealmService.back(heaven.owner), "The Heaven could not close");
            helper.assertTrue(TwohWorldRules.zones(heaven.level).stream().noneMatch(zone -> zone.id() == cast.zone().id()),
                    "The area outlived the Heaven it was priced for");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void everyAreaWrittenInHeavenStaysWithinItsAuthorsLimit(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            heaven.limits = new Limits(rule -> true, EnumSet.allOf(Form.class), EnumSet.allOf(Scope.class), 16, 2);
            for (String rule : List.of("no_projectile_damage", "no_fall_damage")) {
                helper.assertTrue(TwohWorldRules.cast(heaven.owner, rule(rule, Scope.AREA, Form.INSCRIBED)).success(),
                        "Could not write " + rule);
            }
            TwohWorldRules.tick(heaven.level.getServer());
            helper.assertValueEqual(TwohWorldRules.zones(heaven.level).stream()
                            .filter(zone -> heaven.owner.getUUID().equals(zone.owner()) && zone.scope() == Scope.AREA).count(),
                    2L, "Two areas within a limit of two");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowAreaInHeavenCostsNoMoreThanAllOfItAndEndsWithIt(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            var whole = TwohTimeFlow.quote(heaven.owner, TwohTimeFlow.select(heaven.owner, flow(Scope.REALM, 0)));
            var area = TwohTimeFlow.select(heaven.owner, flow(Scope.AREA, 1));
            var quote = TwohTimeFlow.quote(heaven.owner, area);
            helper.assertTrue(whole.code() == Code.OK && quote.code() == Code.OK && quote.souls() == whole.souls(),
                    "An area in his Heaven costs " + quote + ", the whole Heaven " + whole);
            helper.assertTrue(TwohTimeFlow.install(heaven.owner, area, quote)
                            && TwohTimeFlow.rows(heaven.owner).size() == 1, "The area was not installed");
            helper.assertTrue(RealmService.back(heaven.owner), "The Heaven could not close");
            helper.assertTrue(TwohTimeFlow.rows(heaven.owner).isEmpty(), "The area outlived the Heaven it was priced for");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aRuleInHisHeavenPaidInFullCostsTenTimesAsMuchAndEndsWithItAllTheSame(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            for (var scope : List.of(Scope.REALM, Scope.AREA)) {
                helper.assertValueEqual(TwohWorldRules.quote(heaven.owner, inFull(rule("no_projectile_damage", scope, Form.INSCRIBED)))
                        .openingSouls(), 350L, "In full: " + scope);
                var held = rule("no_projectile_damage", scope, Form.HELD);
                helper.assertTrue(isTenthOf(TwohWorldRules.quote(heaven.owner, held).openingSouls(),
                        TwohWorldRules.quote(heaven.owner, inFull(held)).openingSouls()), "Held, not a tenth of the full price: " + scope);
            }
            var time = new Request(TheWorldOverHeavenAddon.id("environment_time"), "noon", Scope.REALM, Form.HELD, 0);
            var billed = TwohWorldRules.quote(heaven.owner, time);
            helper.assertTrue(billed.status() == Code.OK && billed.soulsPerSecond() > 0
                    && billed.equals(TwohWorldRules.quote(heaven.owner, inFull(time))), "What is paid by the second has one price: " + billed);

            var cast = TwohWorldRules.cast(heaven.owner, inFull(rule("no_projectile_damage", Scope.AREA, Form.INSCRIBED)));
            helper.assertTrue(cast.success() && heaven.session.equals(cast.zone().realm())
                    && TwohSoulEnergy.get(heaven.owner) == SOULS - 350, "The area was not written at its full price: " + cast);
            helper.assertTrue(RealmService.back(heaven.owner), "The Heaven could not close");
            helper.assertTrue(TwohWorldRules.zones(heaven.level).stream().noneMatch(zone -> zone.id() == cast.zone().id()),
                    "The area outlived the ground it stands on");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aTimeFlowInHisHeavenPaidInFullCostsTenTimesAsMuchAndEndsWithItAllTheSame(GameTestHelper helper)
            throws IOException {
        try (var heaven = new Heaven(helper)) {
            TwohTimeFlow.Selection area = null;
            for (var asked : List.of(flow(Scope.REALM, 0), flow(Scope.AREA, 1))) {
                area = TwohTimeFlow.select(heaven.owner, inFull(asked));
                var full = TwohTimeFlow.quote(heaven.owner, area);
                var tenth = TwohTimeFlow.quote(heaven.owner, TwohTimeFlow.select(heaven.owner, asked));
                helper.assertTrue(full.code() == Code.OK && tenth.code() == Code.OK && isTenthOf(tenth.souls(), full.souls()),
                        asked.scope() + " costs " + tenth + ", in full " + full);
            }
            TwohSoulEnergy.set(heaven.owner, 1_000_000);
            var quote = TwohTimeFlow.quote(heaven.owner, area);
            helper.assertTrue(TwohTimeFlow.install(heaven.owner, area, quote) && TwohTimeFlow.rows(heaven.owner).size() == 1,
                    "The area was not installed");
            helper.assertTrue(RealmService.back(heaven.owner), "The Heaven could not close");
            helper.assertTrue(TwohTimeFlow.rows(heaven.owner).isEmpty(), "The area outlived the ground it stands on");
        }
        helper.succeed();
    }

    private static boolean isTenthOf(long share, long full) {
        return share > 0 && share == Math.ceilDiv(full, 10L);
    }

    private static Request inFull(Request asked) {
        return new Request(asked.rule(), asked.option(), asked.scope(), asked.form(), asked.radius(), asked.holdSeconds(), true);
    }

    private static TimeFlowSpec inFull(TimeFlowSpec asked) {
        return new TimeFlowSpec(asked.scope(), asked.radiusChunks(), asked.multiplier(), asked.thought(), asked.entities(),
                asked.types(), true);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void holdingACreatureInHeavenCostsATenthAndEndsWithIt(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            var cow = EntityType.COW.create(heaven.level);
            cow.setPos(heaven.owner.position().add(2, 0, 0));
            heaven.level.addFreshEntity(cow);
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, cow.getUUID(), false);
            var priced = TwohOverwriteChecks.check(heaven.owner, bound, anchor(false));
            var lasting = TwohOverwriteChecks.check(heaven.owner, bound, anchor(true));
            // 50 x sqrt(10 / 20) = 35.4
            helper.assertTrue(priced.code() == Code.OK && priced.cost() == 4 && lasting.cost() == 36,
                    "Holding a cow in his Heaven costs " + priced + ", for good " + lasting);
            var result = TwohOverwriteWrites.write(heaven.owner, bound, new TargetRef(TargetKind.CROSSHAIR, -1),
                    anchor(false));
            helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "The anchor was written");
            helper.assertValueEqual(TwohSoulEnergy.get(heaven.owner), SOULS - 4, "Its price was charged");
            var state = anchorOn(cow);
            helper.assertTrue(state != null && state.realm() != null && heaven.session.equals(state.realm().session()),
                    "The cheap anchor is not bound to the Heaven: " + state);
            helper.assertTrue(RealmService.back(heaven.owner), "The Heaven could not close");
            helper.assertTrue(anchorOn(cow) == null, "The anchor outlived the Heaven it was priced for");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void noHeavenAsksLessForALife(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            var cow = EntityType.COW.create(heaven.level);
            cow.setPos(heaven.owner.position().add(2, 0, 0));
            heaven.level.addFreshEntity(cow);
            // Only the heart lets him write a life down to nothing.
            TwohBodyScaleGameTests.hold(heaven.owner, CorpsePower.allPartIds());
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, cow.getUUID(), false);
            // 30 x sqrt(10 / 20) = 21.2 for the whole life of a cow
            for (var order : List.of(taking("harm", "", 20), taking("set_health", "", 0),
                    taking("effect_hostile", "minecraft:wither", 1), taking("effect_hostile", "minecraft:levitation", 1))) {
                var quote = TwohOverwriteChecks.check(heaven.owner, bound, order);
                helper.assertTrue(quote.code() == Code.OK && quote.cost() == 22, order.id() + " " + order.option() + ": " + quote);
            }
            helper.assertValueEqual(TwohOverwriteChecks.check(heaven.owner, bound, taking("harm", "", 5)).cost(), 11L, "Half of it");
            helper.assertValueEqual(TwohOverwriteChecks.check(heaven.owner, bound,
                    taking("effect_hostile", "minecraft:blindness", 1)).cost(), 2L, "What takes no life keeps the Heaven's price");
        }
        helper.succeed();
    }

    private static TwohOverwriteOrder taking(String operation, String option, double magnitude) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(operation), TargetMode.CROSSHAIR, magnitude, "", option, false, null);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anAttributeForGoodOverOneOfHisHeavenCostsItsWholePrice(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            var self = new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false);
            var ref = new TargetRef(TargetKind.SELF, -1);
            // 50 souls for a quarter more of his health, a tenth of it while it ends with his Heaven
            for (var step : List.of(new Step("attr/max_health", 40, false, 8), new Step("attr/max_health", 40, true, 80),
                    new Step("attr/max_health", 50, false, 2), new Step("attr_percent", 50, true, 20))) {
                TwohSoulEnergy.set(heaven.owner, SOULS);
                var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(step.operation), TargetMode.SELF, step.percent,
                        "", step.operation.equals("attr_percent") ? "minecraft:generic.max_health" : "", step.permanent, null);
                helper.assertTrue(TwohOverwriteChecks.check(heaven.owner, self, order).cost() == step.souls
                                && TwohOverwriteWrites.write(heaven.owner, self, ref, order).code() == ResultCode.SUCCESS
                                && TwohSoulEnergy.get(heaven.owner) == SOULS - step.souls,
                        step + " cost " + (SOULS - TwohSoulEnergy.get(heaven.owner)));
                helper.assertValueEqual(OverwriteStates.records(heaven.owner).size(), 1, "Records after " + step);
            }
            var again = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("attr/max_health"), TargetMode.SELF, 30, "", "",
                    false, null);
            helper.assertValueEqual(TwohOverwriteWrites.write(heaven.owner, self, ref, again).code(), ResultCode.SUCCESS,
                    "Less of it, while the Heaven lasts");
            helper.assertValueEqual(heaven.owner.getMaxHealth(), 26F, "His health in the Heaven");
            helper.assertTrue(RealmService.back(heaven.owner), "The Heaven could not close");
            helper.assertValueEqual(heaven.owner.getMaxHealth(), 30F, "What he wrote for good is there again");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void somebodyElsesWriteIsNotWipedOutThroughTheHeavensPrice(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            var cow = EntityType.COW.create(heaven.level);
            cow.setPos(heaven.owner.position().add(2, 0, 0));
            heaven.level.addFreshEntity(cow);
            var friend = new TwohMockPlayer(helper);
            friend.setServerLevel(heaven.level);
            friend.setPos(heaven.owner.position());
            var health = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("attr/max_health"));
            helper.assertTrue(LivingOverwriteHandlers.apply(friend, cow, health, "", 40, null, 29), "The friend could not write");
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, cow.getUUID(), false);
            // 20 of 25 for the write and 40 of 25 for what it undoes, on a cow that weighs sqrt(10 / 20)
            for (var step : List.of(new Step("attr/max_health", -20, false, 5), new Step("attr/max_health", -20, true, 43))) {
                var order = new TwohOverwriteOrder(health.id(), TargetMode.CROSSHAIR, step.percent, "", "", step.permanent, null);
                helper.assertValueEqual(TwohOverwriteChecks.check(heaven.owner, bound, order).cost(), step.souls, step.toString());
                helper.assertValueEqual(TwohOverwriteWrites.write(heaven.owner, bound, new TargetRef(TargetKind.CROSSHAIR, -1),
                        order).code(), ResultCode.SUCCESS, step.toString());
            }
            helper.assertTrue(RealmService.back(heaven.owner), "The Heaven could not close");
            helper.assertValueEqual(cow.getMaxHealth(), 8F, "The cow's health after the Heaven");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatAHeavensWriteCoversComesBackInOnePiece(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            var owner = heaven.owner;
            for (var attribute : List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS)) {
                owner.getAttribute(attribute).addTransientModifier(new AttributeModifier(
                        TheWorldOverHeavenAddon.id("test_plate"), 10, AttributeModifier.Operation.ADD_VALUE));
            }
            write(helper, owner, "attr/armor", "", 50, true);
            write(helper, owner, "attr_set", "minecraft:generic.armor", 12, false);
            armor(helper, owner, 12, 15);
            helper.assertTrue(OverwriteStates.restore(owner, OverwriteStates.records(owner).getFirst().id()), "Undo of the lasting one");
            OverwriteStates.endRealmStates(owner, heaven.session);
            armor(helper, owner, 10, 10);

            write(helper, owner, "attr_set", "minecraft:generic.armor", 12, true);
            write(helper, owner, "attr_percent", "minecraft:generic.armor_toughness", 20, true);
            var apart = OverwriteStates.records(owner);
            write(helper, owner, "attr/armor", "", 50, false);
            armor(helper, owner, 15, 15);
            helper.assertValueEqual(OverwriteStates.records(owner).size(), 1, "Records of the write that covers two");
            OverwriteStates.endRealmStates(owner, heaven.session);
            armor(helper, owner, 12, 12);
            helper.assertValueEqual(OverwriteStates.records(owner), apart, "The two it covered");

            write(helper, owner, "attr/armor", "", 50, true);
            var whole = OverwriteStates.records(owner).getFirst();
            write(helper, owner, "attr_set", "minecraft:generic.armor", 12, false);
            helper.assertTrue(RealmService.back(owner), "The Heaven could not close");
            armor(helper, owner, 15, 15);
            var records = OverwriteStates.records(owner);
            helper.assertTrue(records.size() == 1 && records.getFirst().id().equals(whole.id())
                    && Set.copyOf(records.getFirst().modifiers()).equals(Set.copyOf(whole.modifiers())), "What came back: " + records);
            helper.assertTrue(OverwriteStates.restore(owner, whole.id()), "The one undo");
            armor(helper, owner, 10, 10);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anUndoInHisHeavenIsForGoodAndHasNoHeavensPrice(GameTestHelper helper) throws IOException {
        try (var heaven = new Heaven(helper)) {
            var cow = EntityType.COW.create(heaven.level);
            cow.setPos(heaven.owner.position().add(2, 0, 0));
            heaven.level.addFreshEntity(cow);
            var friend = new TwohMockPlayer(helper);
            friend.setServerLevel(heaven.level);
            friend.setPos(heaven.owner.position());
            var health = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("attr/max_health"));
            helper.assertTrue(LivingOverwriteHandlers.apply(friend, cow, health, "", 40, null, 29), "The friend could not write");
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, cow.getUUID(), false);
            for (var step : List.of(new Step("attr/max_health", -20, false, 5), new Step("attr/max_health", 0, false, 29))) {
                var order = new TwohOverwriteOrder(health.id(), TargetMode.CROSSHAIR, step.percent, "", "", step.permanent, null);
                helper.assertValueEqual(TwohOverwriteChecks.check(heaven.owner, bound, order).cost(), step.souls, step.toString());
                helper.assertValueEqual(TwohOverwriteWrites.write(heaven.owner, bound, new TargetRef(TargetKind.CROSSHAIR, -1),
                        order).code(), ResultCode.SUCCESS, step.toString());
            }
            helper.assertTrue(OverwriteStates.records(cow).isEmpty() && cow.getMaxHealth() == 10,
                    "The undo left " + OverwriteStates.records(cow));

            write(helper, heaven.owner, "attr/max_health", "", 50, true);
            write(helper, heaven.owner, "attr/max_health", "", 0, false);
            helper.assertTrue(TwohSoulEnergy.get(heaven.owner) == SOULS && OverwriteStates.records(heaven.owner).isEmpty(),
                    "The undo of his own cost souls or left " + OverwriteStates.records(heaven.owner));
            helper.assertTrue(RealmService.back(heaven.owner), "The Heaven could not close");
            helper.assertValueEqual(heaven.owner.getMaxHealth(), 20F, "His health after the Heaven");
        }
        helper.succeed();
    }

    private static void write(GameTestHelper helper, TwohMockPlayer owner, String operation, String option, double magnitude,
            boolean permanent) {
        TwohSoulEnergy.set(owner, SOULS);
        var result = TwohOverwriteWrites.write(owner, new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false),
                new TargetRef(TargetKind.SELF, -1), new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(operation), TargetMode.SELF,
                        magnitude, "", option, permanent, null));
        helper.assertValueEqual(result.code(), ResultCode.SUCCESS, operation + " " + magnitude);
    }

    private static void armor(GameTestHelper helper, LivingEntity target, double armor, double toughness) {
        double has = target.getAttributeValue(Attributes.ARMOR);
        double hasToughness = target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        helper.assertTrue(Math.abs(has - armor) < 1.0E-4 && Math.abs(hasToughness - toughness) < 1.0E-4,
                "Armor " + has + " and toughness " + hasToughness + ", not " + armor + " and " + toughness);
    }

    private record Step(String operation, double percent, boolean permanent, long souls) {}

    private static TwohOverwriteOrder anchor(boolean permanent) {
        return new TwohOverwriteOrder(ANCHOR, TargetMode.CROSSHAIR, 0, "", "anchor", permanent, null);
    }

    private static OverwriteStates.StateRecord anchorOn(LivingEntity target) {
        return OverwriteStates.records(target).stream().filter(state -> state.operation().equals(ANCHOR)).findFirst()
                .orElse(null);
    }

    private static Request rule(String rule, Scope scope, Form form) {
        return new Request(TheWorldOverHeavenAddon.id(rule), "", scope, form, scope == Scope.AREA ? 16 : 0);
    }

    private static TimeFlowSpec flow(Scope scope, int radius) {
        return new TimeFlowSpec(scope, radius, 3, TimeFlowSpec.Thought.DISABLED, Map.of(), Map.of());
    }

    /** A real Heaven session of one Stand user, without the Saint's Corpse's limits on his world rules. */
    private static final class Heaven implements AutoCloseable {
        private final TwohMockPlayer owner;
        private final UUID session;
        private final ServerLevel level;
        private final Function<ServerPlayer, Limits> priorLimits;
        private Limits limits = Limits.UNRESTRICTED;

        private Heaven(GameTestHelper helper) throws IOException {
            TwohRealmGameTests.heavenLevel(helper.getLevel());
            owner = new TwohMockPlayer(helper);
            NetworkRegistry.configureMockConnection(owner.connection.getConnection());
            helper.getLevel().addNewPlayer(owner);
            priorLimits = TwohWorldRules.configureLimits(null);
            TwohWorldRules.configureLimits(player -> player == owner ? limits : priorLimits.apply(player));
            try {
                var stand = TheWorldOverHeavenAddon.TWOH.get();
                var power = PowerClass.STAND.attachGet(owner);
                power.setStand(stand);
                helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(owner), 45), "Could not open a Heaven");
                session = TwohRealm.ownSessionId(owner).orElseThrow();
                level = owner.serverLevel();
                helper.assertTrue(stand.summon(owner, power), "Could not summon the Stand in his Heaven");
                TwohSoulEnergy.set(owner, SOULS);
            } catch (RuntimeException failure) {
                close();
                throw failure;
            }
        }

        @Override
        public void close() {
            try {
                TwohTimeFlow.rows(owner).forEach(row -> TwohTimeFlow.stop(owner, row.id()));
                RealmService.back(owner);
            } finally {
                TwohWorldRules.configureLimits(priorLimits);
            }
        }
    }
}
