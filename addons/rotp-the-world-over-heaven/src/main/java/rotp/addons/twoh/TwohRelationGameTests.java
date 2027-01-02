package rotp.addons.twoh;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohPageAnswersGameTests.Scene;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.MarkRow;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.Relations;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.past.RelationProvider;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Input;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

/** Whose a being is and whom it hates now, as the client orders it from the page. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRelationGameTests {
    private static final String BATCH = "twohRelations";

    private TwohRelationGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void whoseABeingIsIsWrittenAndTakenBackOnIt(GameTestHelper helper) {
        var look = new Look(helper);
        var player = look.scene.player;
        Mob zombie = look.marked(EntityType.ZOMBIE);
        Mob villager = look.marked(EntityType.VILLAGER);
        zombie.setTarget(player);
        helper.assertTrue(look.relations(zombie).master() == null && player.getUUID().equals(look.relations(zombie).foe().id()),
                "The page tells of " + look.relations(zombie));
        look.write(zombie, "owner.you", Map.of(), 113);
        helper.assertTrue(CreatureBonds.isBondedTo(zombie, player.getUUID()) && zombie.getTarget() == null, "It must be his and let go of him");
        helper.assertTrue(player.getUUID().equals(look.relations(zombie).master().id()) && look.relations(zombie).foe() == null,
                "The page tells of " + look.relations(zombie));
        look.refused(zombie, "owner.you", Map.of(), Code.ALREADY_EXISTS);
        look.refused(villager, "owner.you", Map.of(), Code.CORPSE_PART_REQUIRED);

        for (int i = 0; i < 7; i++) {
            helper.assertTrue(LivingOverwriteHandlers.bondRevived(player, look.being(EntityType.PIG)), "A pig must obey him");
        }
        Mob ninth = look.marked(EntityType.PIG);
        var ally = look.scene.operation("will_ally", TargetMode.CROSSHAIR, 0);
        look.refused(ninth, "owner.you", Map.of(), Code.LIMIT_REACHED);
        helper.assertValueEqual(look.quote(ninth, ally).status(), Code.CORPSE_PART_REQUIRED, "Whom he owns counts with those who obey him");

        look.undo(zombie);
        helper.assertTrue(!CreatureBonds.isBonded(zombie) && zombie.getTarget() == player, "It must be nobody's and hunt him again");
        helper.assertValueEqual(look.quote(ninth, ally).status(), Code.OK, "There is room for one more again");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whomABeingHatesIsWrittenAndTakenBackOnIt(GameTestHelper helper) {
        var look = new Look(helper);
        var player = look.scene.player;
        Mob zombie = look.marked(EntityType.ZOMBIE);
        Mob another = look.marked(EntityType.ZOMBIE);
        Mob pig = look.marked(EntityType.PIG);
        var other = new TwohMockPlayer(helper);
        helper.getLevel().addNewPlayer(other);
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        look.scene.onEnd(() -> server.setPvpAllowed(pvp));

        look.refused(zombie, "grudge.never", Map.of(), Code.WRONG_TARGET);
        look.refused(pig, "grudge.other", look.who(zombie), Code.WRONG_TARGET);
        var around = new HashMap<>(look.who(pig));
        around.put(RelationProvider.TOGETHER, new WriteRequest.Flag(true));
        look.refused(zombie, "grudge.other", around, Code.CORPSE_PART_REQUIRED);
        look.write(zombie, "grudge.other", look.who(pig), 15);
        zombie.setTarget(player);
        helper.assertTrue(zombie.getTarget() == pig && another.getTarget() == null, "It goes for " + zombie.getTarget());
        helper.assertTrue(look.relations(zombie).foe().id().equals(pig.getUUID()), "The page tells of " + look.relations(zombie));
        look.undo(zombie);
        zombie.setTarget(null);
        zombie.setTarget(player);
        helper.assertTrue(zombie.getTarget() == player, "It must go for whom it likes again: " + zombie.getTarget());

        Map<String, Input> named = Map.of(RelationProvider.NAME, new WriteRequest.Text(other.getGameProfile().getName()));
        server.setPvpAllowed(false);
        look.refused(zombie, "grudge.named", named, Code.PVP_OFF);
        server.setPvpAllowed(true);
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(player);
        var both = new HashMap<>(named);
        both.put(RelationProvider.TOGETHER, new WriteRequest.Flag(true));
        look.write(zombie, "grudge.named", both, 30);
        helper.assertTrue(zombie.getTarget() == other && another.getTarget() == other, "They go for " + zombie.getTarget() + ", " + another.getTarget());
        look.undo(zombie);
        helper.assertTrue(zombie.getTarget() == player && another.getTarget() == null, "They go for " + zombie.getTarget() + ", " + another.getTarget());
        helper.succeed();
    }

    // R775: nobody writes on somebody else who has the whole Saint's Corpse, so no mob is turned on them, nor turned along.
    @GameTest(template = "empty", batch = BATCH)
    public static void whoeverHasTheWholeCorpseIsLeftOutOfAGrudge(GameTestHelper helper) {
        var look = new Look(helper);
        Mob zombie = look.marked(EntityType.ZOMBIE);
        Mob another = look.being(EntityType.ZOMBIE);
        var other = new TwohMockPlayer(helper);
        helper.getLevel().addNewPlayer(other);
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        look.scene.onEnd(() -> server.setPvpAllowed(pvp));
        server.setPvpAllowed(true);
        for (LivingEntity user : List.of(another, other)) PowerClass.STAND.attachGet(user).setStand(ModStands.CRAZY_DIAMOND.get());
        for (ServerPlayer player : List.of(look.scene.player, other)) TwohMaterialAreaRuntimeGameTests.giveFullCorpse(player);
        TwohMockPlayer.holdParts(another, CorpsePower.PART_COUNT);
        Map<String, Input> both = Map.of(RelationProvider.NAME, new WriteRequest.Text(other.getGameProfile().getName()),
                RelationProvider.TOGETHER, new WriteRequest.Flag(true));

        look.refused(zombie, "grudge.named", both, Code.PROTECTED);
        TwohMaterialAreaRuntimeGameTests.giveParts(other, Set.copyOf(CorpsePower.PART_IDS.subList(0, CorpsePower.PART_COUNT - 1)), 20);
        look.write(zombie, "grudge.named", both, 15);
        helper.assertTrue(zombie.getTarget() == other && another.getTarget() == null,
                "They go for " + zombie.getTarget() + ", " + another.getTarget());

        look.undo(zombie);
        TwohMockPlayer.holdParts(another, CorpsePower.PART_COUNT - 1);
        look.write(zombie, "grudge.named", both, look.quote(zombie, look.order("grudge.named", both)).souls());
        helper.assertTrue(another.getTarget() == other, "With a part less it goes for " + another.getTarget());
        helper.succeed();
    }

    private static final class Look {
        private final Scene scene;
        private OverwritePagePayload page;

        private Look(GameTestHelper helper) {
            scene = new Scene(helper);
            scene.level.addNewPlayer(scene.player);
            scene.clearAfterwards(scene.player.position().add(0, 0, 3));
        }

        private Mob being(EntityType<? extends Mob> type) {
            Mob being = TwohCreatureTestFixtures.withoutChanceStand(type.create(scene.level));
            being.removeFreeWill();
            being.setNoGravity(true);
            being.setPos(scene.player.position().add(0, 0, 3));
            TwohTestIsolation.of(scene.helper).allow(being);
            scene.helper.assertTrue(scene.level.addFreshEntity(being), "Could not place " + being);
            return being;
        }

        private Mob marked(EntityType<? extends Mob> type) {
            Mob being = being(type);
            scene.helper.assertTrue(OverwriteMarks.contact(scene.player, being), "Could not mark " + being);
            return being;
        }

        private OverwritePagePayload open() {
            page = scene.open();
            return page;
        }

        private MarkRow row(Mob being) {
            return page.marks().stream().filter(mark -> mark.entityId() == being.getId()).findFirst().orElseThrow();
        }

        private TargetRef at(Mob being) {
            return new TargetRef(TargetKind.MARK, row(being).row());
        }

        private Relations relations(Mob being) {
            open();
            return row(being).snapshot().relations();
        }

        private Map<String, Input> who(LivingEntity being) {
            return Map.of(RelationProvider.WHO, new WriteRequest.Related(new SubjectRef.Entity(SubjectRef.Kind.MOB,
                    being.level().dimension().location(), being.getUUID())));
        }

        private Operation order(String option, Map<String, Input> inputs) {
            var catalogue = OverwriteDefinitions.current();
            int options = catalogue.operation(RelationProvider.RELATION).options().indexOf(option);
            return new Operation(catalogue.indexOf(RelationProvider.RELATION), TargetMode.CROSSHAIR, 0, -1, options, false, null, -1,
                    null, -1, inputs, null);
        }

        private OverwriteQuotes.Quote quote(Mob being, Operation order) {
            return scene.quotes(open(), List.of(new OverwriteQuotes.Selection(at(being), order))).getFirst();
        }

        private void write(Mob being, String option, Map<String, Input> inputs, long souls) {
            var order = order(option, inputs);
            var quote = quote(being, order);
            scene.helper.assertTrue(quote.status() == Code.OK && quote.souls() == souls, "The price of " + option + " is " + quote);
            long before = TwohSoulEnergy.get(scene.player);
            var answer = scene.press(page, at(being), order.withQuoteId(quote.quoteId())).results().getFirst();
            scene.helper.assertValueEqual(answer.code(), ResultCode.SUCCESS, "The answer to " + option);
            scene.helper.assertValueEqual(before - TwohSoulEnergy.get(scene.player), souls, "The souls paid for " + option);
        }

        private void refused(Mob being, String option, Map<String, Input> inputs, Code why) {
            var quote = quote(being, order(option, inputs));
            scene.helper.assertTrue(quote.status() == why && quote.quoteId() == null, "The price of " + option + " is " + quote);
        }

        /** Where the page tells of the write, on the being itself. */
        private void undo(Mob being) {
            open();
            var states = row(being).snapshot().states();
            scene.helper.assertTrue(states.size() == 1 && states.getFirst().operation().equals(RelationProvider.RELATION), "The page tells of " + states);
            var answer = scene.press(page, at(being), TwohBlockUndoGameTests.operation("restore_truth", states.getFirst().index())).results().getFirst();
            scene.helper.assertValueEqual(answer.code(), ResultCode.SUCCESS, "The answer to the undo");
        }
    }
}
