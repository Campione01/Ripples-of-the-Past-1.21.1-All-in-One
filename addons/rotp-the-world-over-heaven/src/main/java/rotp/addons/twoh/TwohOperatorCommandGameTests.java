package rotp.addons.twoh;

import static rotp.addons.twoh.TwohAuthorScene.OTHER;
import static rotp.addons.twoh.TwohAuthorScene.TARGET;
import static rotp.addons.twoh.TwohAuthorScene.form;
import static rotp.addons.twoh.TwohAuthorScene.order;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.util.Either;

import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteWire.AuthoredState;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOrder;
import rotp.addons.twoh.overwrite.race.RaceOverwrites;
import rotp.addons.twoh.overwrite.race.RaceWeaknesses;
import rotp.addons.twoh.overwrite.slots.CellLedger;
import rotp.addons.twoh.overwrite.slots.CellRef;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;

/** An operator lists and takes back every kind of overwrite, whoever wrote it and wherever its author is. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOperatorCommandGameTests {
    /** Each stands alone: the list for a place also shows what the neighbours of a test wrote. */
    private static final String BATCH = "twoh_operator_commands_";
    private static final ResourceLocation VAMPIRISM = ResourceLocation.parse("jojo_ripples:vampirism");
    private static final ResourceLocation HAMON = ResourceLocation.parse("jojo_ripples:hamon");
    private static final ResourceLocation HALF = ResourceLocation.parse("jojo_ripples:half");
    private static final String TRAINING = "race_training/vampire_full_power";
    private static final String WEAKNESS = "race_trait/weakness/jojo_ripples/hamon";
    private static final int FAR_BLOCKS = 40;

    private TwohOperatorCommandGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "erased")
    public static void anErasedCreatureIsListedAndReverted(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.cow(TARGET).getUUID();
        scene.covers("erase", () -> scene.write((LivingEntity) scene.loaded(cow), order("erase")), () -> scene.loaded(cow) == null);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "chest")
    public static void anErasedChestIsListedAndRevertedWithWhatItHeld(GameTestHelper helper) {
        var scene = new Scene(helper);
        helper.setBlock(TARGET, Blocks.CHEST);
        var chest = helper.absolutePos(TARGET);
        ((Container) scene.level.getBlockEntity(chest)).setItem(3, new ItemStack(Items.COAL, 8));
        scene.covers("erase", () -> scene.eraseBlock(chest), () -> scene.level.isEmptyBlock(chest));
        helper.assertTrue(scene.level.getBlockEntity(chest) instanceof Container back && back.getItem(3).is(Items.COAL)
                && back.getItem(3).getCount() == 8 && scene.items().isEmpty(), "The chest must hold again what it held");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "built_on")
    public static void anErasureSomebodyBuiltOnIsOver(GameTestHelper helper) {
        var scene = new Scene(helper);
        var dirt = scene.block(TARGET);
        scene.eraseBlock(dirt);
        scene.level.setBlockAndUpdate(dirt, Blocks.STONE.defaultBlockState());
        scene.revert(find(scene.list(scene.name()), "erase").id());
        helper.assertTrue(scene.level.getBlockState(dirt).is(Blocks.STONE), "What was built there since must stay");
        helper.assertTrue(scene.list(scene.name()).isEmpty(), "Nothing may be left: " + scene.answers);
        helper.succeed();
    }

    /** One made something in a free place, the other lost what it was made on: neither has a name to show. */
    @GameTest(template = "empty", batch = BATCH + "unnamed")
    public static void aWriteThatNobodyCanNameIsListedByWhatWasDone(GameTestHelper helper) {
        var scene = new Scene(helper);
        var erase = TheWorldOverHeavenAddon.id("erase");
        var made = helper.absolutePos(OTHER);
        var run = new WriteRun(scene.author(), erase, null);
        helper.assertTrue(run.fill(made, Blocks.STONE.defaultBlockState()), "The test did not write the block");
        run.finish();
        helper.setBlock(TARGET, Blocks.CHEST);
        var chest = GlobalPos.of(scene.level.dimension(), helper.absolutePos(TARGET));
        var cell = new CellRef(Either.left(chest), CellRef.Part.STORE, 0, "");
        CellLedger.add(scene.author(), erase, CellLedger.Way.REPLACED, chest, Blocks.CHEST.getName(), 0, Optional.empty(),
                List.of(new CellLedger.Change(cell, ItemStack.EMPTY, ItemStack.EMPTY)));

        helper.assertValueEqual(operations(scene.list(scene.name())), ids("erase", "erase"), "What the list shows of the author");
        var name = Component.translatable("overwrite.rotp_twoh.op.rotp_twoh.erase");
        var inChest = Component.translatable("gui.rotp_twoh.page.ledger.at", Blocks.CHEST.getName(), name);
        helper.assertValueEqual(TwohOverwriteView.authored(scene.author()).stream().map(AuthoredState::target)
                .collect(Collectors.toSet()), Set.of(name, inChest), "The names on his page");
        helper.assertValueEqual(scene.run("clear " + scene.name()), 2, "Overwrites taken back: " + scene.answers);
        helper.assertTrue(scene.level.isEmptyBlock(made), "What was made must go: " + scene.answers);
        helper.assertTrue(scene.list(scene.name()).isEmpty(), "Nothing may be left: " + scene.answers);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "stand")
    public static void anErasedStandIsListedAndReverted(GameTestHelper helper) {
        var scene = new Scene(helper);
        var user = scene.victim(TARGET);
        scene.giveStand(user.player());
        scene.covers("stand_erase", () -> scene.eraseStand(user.player()), () -> !StandPower.get(user.player()).hasPower());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "projectile")
    public static void aHeldProjectileIsListedAndReverted(GameTestHelper helper) {
        var scene = new Scene(helper);
        var arrow = scene.arrow(TARGET);
        scene.covers("proj_stasis", () -> scene.hold(arrow), () -> TwohProjectileStasis.state(arrow) != null);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "time_flow")
    public static void aTimeFlowIsListedAndReverted(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.covers("time_flow", scene::quicken, () -> !TwohTimeFlow.rows(scene.author()).isEmpty());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "race")
    public static void aChangedRaceIsListedAndRevertedWithItsTraining(GameTestHelper helper) {
        var scene = new Scene(helper);
        var changed = scene.victim(TARGET).player();
        scene.makeVampire(changed);
        var listed = scene.list(scene.name());
        helper.assertValueEqual(operations(listed), ids("race_change", TRAINING, WEAKNESS), "What the list shows of the changed player");

        scene.revert(find(listed, WEAKNESS).id());
        helper.assertTrue(EntityWeaknesses.recorded(changed).isEmpty(), "The revert must give the weakness back");
        scene.revert(find(listed, TRAINING).id());
        helper.assertTrue(!fullPower(changed), "The revert must take the training back");
        scene.revert(find(listed, "race_change").id());
        helper.assertTrue(!PlayerPower.get(changed).hasPower(), "The revert must give him his own race back");
        helper.assertTrue(scene.list(scene.name()).isEmpty(), "Nothing is left to list: " + scene.answers);

        scene.makeVampire(changed);
        helper.assertValueEqual(scene.run("clear " + scene.name()), 3, "Overwrites taken back at once: " + scene.answers);
        helper.assertTrue(EntityWeaknesses.recorded(changed).isEmpty() && !PlayerPower.get(changed).hasPower()
                && scene.list(scene.name()).isEmpty(), "He must be what he was");
        helper.succeed();
    }

    /** What is written on a being that is erased, or is a thing, cannot be taken back before the being is there again. */
    @GameTest(template = "empty", batch = BATCH + "layers")
    public static void clearingBringsBeingsBackWithoutWhatWasWrittenOnThem(GameTestHelper helper) {
        var scene = new Scene(helper);
        var erased = scene.cow(TARGET);
        var made = scene.cow(OTHER);
        float health = erased.getMaxHealth();
        for (Cow cow : List.of(erased, made)) scene.write(cow, order("attr/max_health", 50));
        scene.write(erased, order("erase"));
        scene.write(made, form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
        helper.assertValueEqual(scene.run("clear " + scene.name()), 4, "Overwrites taken back: " + scene.answers);
        for (Cow cow : List.of(erased, made)) {
            scene.assertBack(cow);
            var back = (LivingEntity) scene.loaded(cow.getUUID());
            helper.assertTrue(OverwriteStates.records(back).isEmpty() && back.getMaxHealth() == health, "The creature must have its own health again");
        }
        helper.assertTrue(scene.list(scene.name()).isEmpty(), "Nothing may be left: " + scene.answers);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "offline_author")
    public static void anAuthorWhoLeftIsNamedByHisId(GameTestHelper helper) {
        var scene = new Scene(helper);
        var made = scene.cow(TARGET);
        var erased = scene.cow(OTHER);
        scene.write(made, form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
        scene.write(erased, order("erase"));
        var author = scene.owner.id();
        scene.owner.logout();
        helper.assertValueEqual(operations(scene.list(author.toString())), ids("form", "erase"), "What the list shows of an author who left");
        helper.assertValueEqual(scene.run("clear " + author), 2, "Overwrites taken back: " + scene.answers);
        scene.assertBack(made);
        scene.assertBack(erased);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "offline_target")
    public static void aPlayerErasedAndAwayComesBackWhenHeReturns(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        scene.write(victim.player(), order("erase"));
        victim.logout();
        var row = find(scene.list(scene.name()), "erase");
        for (int request = 0; request < 2; request++) {
            helper.assertValueEqual(scene.run("revert " + row.id()), 1, "The revert of somebody who is away: " + scene.answers);
            helper.assertValueEqual(scene.key(), "commands.rotp_twoh.overwrites.waits", "The answer must say that it waits for him");
        }
        victim.login();
        scene.assertFree(victim);
        helper.assertTrue(scene.list(scene.name()).isEmpty(), "Nothing may be left: " + scene.answers);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "refused")
    public static void aRevertThatCannotBeDoneSaysWhy(GameTestHelper helper) {
        var scene = new Scene(helper);
        var user = scene.victim(TARGET);
        scene.giveStand(user.player());
        scene.eraseStand(user.player());
        var row = StandOverwrites.records(user.player()).getFirst().id();
        scene.giveStand(user.player());
        scene.assertKept(row, "commands.rotp_twoh.overwrites.refused");
        user.logout();
        scene.assertKept(row, "commands.rotp_twoh.overwrites.away");
        scene.assertKept(UUID.randomUUID(), "commands.rotp_twoh.overwrites.restore_missing");
        user.login();
        StandPower.get(user.player()).setStand(null);
        scene.revert(row.toString());
        helper.assertTrue(StandPower.get(user.player()).hasPower(), "Once nothing stands in the way his Stand must come back");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "here")
    public static void theListForAPlaceShowsEveryKindAroundIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        Set<String> before = new HashSet<>();
        scene.list("here").forEach(row -> before.add(row.id()));
        scene.write(scene.cow(TARGET), order("attr/max_health", 50));
        scene.write(scene.cow(OTHER), form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
        scene.write(scene.cow(new BlockPos(2, 2, 5)), order("erase"));
        scene.write(scene.cow(new BlockPos(2, 2 + FAR_BLOCKS, 5)), order("erase"));
        scene.makeVampire(scene.victim(new BlockPos(5, 2, 5)).player());
        scene.hold(scene.arrow(new BlockPos(4, 3, 4)));
        scene.harden(scene.block(new BlockPos(1, 2, 5)));
        scene.eraseBlock(scene.block(new BlockPos(6, 2, 6)));
        var user = scene.victim(new BlockPos(4, 2, 1));
        scene.giveStand(user.player());
        scene.eraseStand(user.player());
        scene.quicken();
        var around = scene.list("here").stream().filter(row -> !before.contains(row.id())).toList();
        helper.assertValueEqual(operations(around), ids("attr/max_health", "form", "erase", "erase", "race_change", TRAINING, WEAKNESS, "proj_stasis",
                "block_harden", "stand_erase", "time_flow"), "What the list shows around the operator");
        helper.assertValueEqual(scene.list(scene.name()).size(), around.size() + 1, "The author's list also has what he wrote far away");
        TwohTimeFlow.rows(scene.author()).forEach(row -> TwohTimeFlow.stop(scene.author(), row.id()));
        helper.succeed();
    }

    /** The switch stops the Stand, and an operator is who cleans up after it. */
    @GameTest(template = "empty", batch = BATCH + "switched_off")
    public static void theCommandsWorkWhileTheStandIsSwitchedOff(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.cow(TARGET);
        var user = scene.victim(OTHER);
        scene.giveStand(user.player());
        scene.write(cow, order("erase"));
        scene.eraseStand(user.player());
        scene.quicken();
        boolean enabled = TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.get();
        try {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
            helper.assertValueEqual(scene.run("clear " + scene.name()), 3, "Overwrites taken back: " + scene.answers);
            scene.assertBack(cow);
            helper.assertTrue(StandPower.get(user.player()).hasPower() && TwohTimeFlow.rows(scene.author()).isEmpty(),
                    "The Stand must be back and the time flow over");
        } finally {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(enabled);
        }
        helper.succeed();
    }

    private record Entry(String id, String operation) {}

    private static List<String> operations(List<Entry> entries) {
        return entries.stream().map(Entry::operation).sorted().toList();
    }

    private static List<String> ids(String... operations) {
        return List.of(operations).stream().map(operation -> TheWorldOverHeavenAddon.id(operation).toString()).sorted().toList();
    }

    private static Entry find(List<Entry> entries, String operation) {
        String id = TheWorldOverHeavenAddon.id(operation).toString();
        return entries.stream().filter(entry -> entry.operation().equals(id)).findFirst()
                .orElseThrow(() -> new GameTestAssertException("The list does not show " + id + ": " + entries));
    }

    private static boolean fullPower(LivingEntity vampire) {
        return PlayerPower.get(vampire).getCurTypeData() instanceof VampirismData data && data.isVampireAtFullPower();
    }

    private static final class Scene extends TwohAuthorScene {
        final List<Component> answers = new ArrayList<>();

        Scene(GameTestHelper helper) {
            super(helper);
        }

        String name() {
            return author().getGameProfile().getName();
        }

        int run(String command) {
            answers.clear();
            var source = server.createCommandSourceStack().withLevel(level).withPosition(helper.absoluteVec(Vec3.atCenterOf(TARGET)))
                    .withPermission(2).withSource(new CommandSource() {
                        // A failure comes as the red part of an empty text.
                        @Override public void sendSystemMessage(Component message) {
                            answers.add(message.getSiblings().isEmpty() ? message : message.getSiblings().getFirst());
                        }
                        @Override public boolean acceptsSuccess() { return true; }
                        @Override public boolean acceptsFailure() { return true; }
                        @Override public boolean shouldInformAdmins() { return false; }
                    });
            try {
                return server.getCommands().getDispatcher().execute("twoh overwrites " + command, source);
            } catch (CommandSyntaxException refused) {
                throw new GameTestAssertException("The command was not understood: " + command + ": " + refused.getMessage());
            }
        }

        void eraseBlock(BlockPos at) {
            TwohBlockUndoGameTests.faceBlock(helper, author(), at);
            press(page(), new TargetRef(TargetKind.CROSSHAIR, -1), order("erase"));
        }

        /** The key of the only answer. */
        String key() {
            helper.assertValueEqual(answers.size(), 1, "Answers: " + answers);
            return ((TranslatableContents) answers.getFirst().getContents()).getKey();
        }

        List<Entry> list(String whose) {
            int count = run("list " + whose);
            var entries = answers.stream().map(Component::getContents).map(TranslatableContents.class::cast)
                    .filter(row -> row.getKey().equals("commands.rotp_twoh.overwrites.entry"))
                    .map(row -> new Entry((String) row.getArgs()[0], (String) row.getArgs()[1])).toList();
            helper.assertValueEqual(entries.size(), count, "Entries shown, against the number the command gives");
            return entries;
        }

        void revert(String id) {
            helper.assertValueEqual(run("revert " + id), 1, "The revert of " + id + ": " + answers);
            helper.assertValueEqual(key(), "commands.rotp_twoh.overwrites.restored", "The answer to a revert that was done");
        }

        void assertKept(UUID id, String answer) {
            var listed = operations(list(name()));
            helper.assertValueEqual(run("revert " + id), 0, "A revert that did nothing: " + answers);
            helper.assertValueEqual(key(), answer, "The answer must say why");
            helper.assertValueEqual(operations(list(name())), listed, "What is written after a revert that did nothing");
        }

        /** Written twice: once taken back by the id the list shows, once with everything of its author. */
        void covers(String operation, Runnable write, BooleanSupplier written) {
            for (boolean all : new boolean[] {false, true}) {
                write.run();
                helper.assertTrue(written.getAsBoolean(), "The test did not write " + operation);
                var listed = list(name());
                helper.assertValueEqual(operations(listed), ids(operation), "What the list shows of the author");
                if (all) helper.assertValueEqual(run("clear " + name()), 1, "Overwrites taken back: " + answers);
                else revert(listed.getFirst().id());
                helper.assertTrue(!written.getAsBoolean(), "The command must take it back");
                helper.assertTrue(list(name()).isEmpty(), "Nothing may be left: " + answers);
            }
        }

        void makeVampire(ServerPlayer player) {
            helper.assertTrue(OverwriteMarks.contact(author(), player), "Could not mark the player");
            for (RaceJobs.Edit edit : List.of(
                    new RaceJobs.Swap(new RaceChange.Order(RaceChange.HUMAN, VAMPIRISM)),
                    new RaceJobs.Train(new RaceOrder(RaceOrder.Operation.VAMPIRE, VAMPIRISM, 0, "", Map.of(RaceOrder.Field.FULL_POWER, 1D))),
                    new RaceJobs.Suppress(new RaceWeaknesses.Order(HAMON, HALF)))) {
                var quote = RaceJobs.preview(author(), player, edit);
                helper.assertTrue(quote.code() == RaceOverwrites.Code.OK
                        && RaceJobs.release(author(), player, edit, quote) == RaceOverwrites.Code.OK, "Could not write " + edit + ": " + quote.code());
            }
            helper.assertTrue(fullPower(player) && HALF.equals(EntityWeaknesses.recorded(player).get(HAMON)), "The test did not change the player");
        }

        void quicken() {
            var spec = new TimeFlowSpec(Scope.AREA, 1, 2, TimeFlowSpec.Thought.DISABLED, Map.of(), Map.of());
            var selection = TwohTimeFlow.select(author(), spec);
            var quote = TwohTimeFlow.quote(author(), selection);
            helper.assertTrue(TwohTimeFlow.install(author(), selection, quote), "Could not write the time flow: " + quote);
        }
    }
}
