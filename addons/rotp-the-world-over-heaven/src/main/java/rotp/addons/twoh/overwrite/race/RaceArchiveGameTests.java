package rotp.addons.twoh.overwrite.race;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.race.RaceArchives.Slot;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RaceArchiveGameTests {
    private static final ResourceLocation HAMON = ResourceLocation.parse("jojo_ripples:hamon");
    private static final ResourceLocation VAMPIRE = RaceChange.VAMPIRE;
    private static final ResourceLocation ZOMBIE = RaceChange.ZOMBIE;
    private static final ResourceLocation PILLAR = RaceChange.PILLAR;

    private RaceArchiveGameTests() {}

    @GameTest(template = "empty")
    public static void a57ArchiveActivatesAndConsumesOnlyRequestedDormantSlot(GameTestHelper helper) {
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        change(helper, archive, holder, writer, List.of(), VAMPIRE);
        change(helper, archive, holder, writer, List.of(slot(VAMPIRE, 40)), PILLAR);
        var back = archive.planChange(holder, writer, held(PILLAR), VAMPIRE).orElseThrow();
        helper.assertTrue(back.archiveToInstall().orElseThrow().data().getInt("progress") == 40,
                "A57_ARCHIVE_REOPEN: a later return did not use the archived native training");
        helper.assertTrue(archive.commitChange(back, List.of(slot(PILLAR, 8))), "Could not install the dormant slot");
        var view = archive.view(holder);
        helper.assertTrue(!view.archived().containsKey(VAMPIRE) && view.archived().get(PILLAR).data().getInt("progress") == 8,
                "A57_ARCHIVE_CONSUME: reopening kept a second selectable copy or dropped the outgoing slot");
        var truth = archive.planAuthorRestore(holder, writer, held(VAMPIRE)).orElseThrow();
        helper.assertTrue(truth.original().isEmpty() && archive.commitRestore(truth, held(VAMPIRE), List.of(slot(VAMPIRE, 45)))
                        && archive.view(holder).archived().get(VAMPIRE).data().getInt("progress") == 45,
                "A57_ARCHIVE_EMPTY: restore should recover the original human slot and stash the current training");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ArchiveOriginalBaselineIsDetachedAndStaysWithLatestWriter(GameTestHelper helper) {
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID latest = UUID.randomUUID();
        var raw = new CompoundTag();
        raw.putInt("progress", 40);
        var beginning = new Slot(VAMPIRE, raw);
        raw.putInt("progress", 1);
        change(helper, archive, holder, first, List.of(beginning), PILLAR);
        change(helper, archive, holder, first, List.of(slot(PILLAR, 3)), VAMPIRE);
        change(helper, archive, holder, latest, List.of(slot(VAMPIRE, 45)), ZOMBIE);

        var view = archive.view(holder);
        view.archived().get(VAMPIRE).data().putInt("progress", 99);
        var current = archive.view(holder);
        helper.assertTrue(current.archived().get(VAMPIRE).data().getInt("progress") == 45,
                "A57_ARCHIVE_COPY: inspecting a slot mutated the authoritative saved data");
        helper.assertTrue(archive.planAuthorRestore(holder, first, held(ZOMBIE)).isEmpty()
                        && archive.planAuthorRestore(holder, holder, held(ZOMBIE)).isEmpty(),
                "A57_ARCHIVE_AUTHOR: a former writer or the affected holder could restore the active rewrite");
        var truth = archive.planAuthorRestore(holder, latest, held(ZOMBIE)).orElseThrow();
        helper.assertValueEqual(truth.original(), List.of(slot(VAMPIRE, 40)),
                "A57_ARCHIVE_ORIGINAL: replacing the rewrite changed its first baseline, what comes back");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ArchiveFailedExchangeAndStaleTicketLeaveRecordsIntact(GameTestHelper helper) {
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        var wrong = archive.planChange(holder, writer, held(VAMPIRE), PILLAR).orElseThrow();
        helper.assertTrue(!archive.commitChange(wrong, List.of()) && archive.view(holder).revision() == 0,
                "A57_ARCHIVE_OUTGOING: an unexpected outgoing slot was treated as a completed native exchange");

        change(helper, archive, holder, writer, List.of(slot(VAMPIRE, 22)), PILLAR);
        var stale = archive.planChange(holder, writer, held(PILLAR), VAMPIRE).orElseThrow();
        helper.assertTrue(archive.discardArchive(holder, VAMPIRE), "The holder could not discard its own dormant slot");
        var late = RaceArchives.load(archive.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(!late.isCurrent(stale) && !late.commitChange(stale, List.of(slot(PILLAR, 7)))
                        && late.view(holder).rewrite().orElseThrow().written().equals(List.of(PILLAR)),
                "A57_ARCHIVE_STALE: a ticket from before discard or reload could replace live state");

        UUID cycle = UUID.randomUUID();
        var beforeCycle = archive.planChange(cycle, writer, held(), VAMPIRE).orElseThrow();
        change(helper, archive, cycle, writer, List.of(), VAMPIRE);
        var undo = archive.planAuthorRestore(cycle, writer, held(VAMPIRE)).orElseThrow();
        helper.assertTrue(archive.commitRestore(undo, held(VAMPIRE), List.of(slot(VAMPIRE, 1))) && archive.discardArchive(cycle, VAMPIRE),
                "Could not return to the original empty archive");
        var afterCycle = RaceArchives.load(archive.save(new CompoundTag(), helper.getLevel().registryAccess()),
                helper.getLevel().registryAccess());
        helper.assertTrue(!afterCycle.isCurrent(beforeCycle), "A57_ARCHIVE_STALE: returning to an empty archive revived an old ticket");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ArchiveNativeChangeCanKeepAnUninstalledPower(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        UUID holder = UUID.randomUUID();
        var missing = ResourceLocation.parse("not_installed:example_power");
        var saved = new RaceArchives();
        change(helper, saved, holder, UUID.randomUUID(), List.of(slot(VAMPIRE, 73)), PILLAR);
        var tag = saved.save(new CompoundTag(), registries);
        row(tag).getList("archived", 10).getCompound(0).putString("power", missing.toString());
        var archive = RaceArchives.load(tag, registries);
        var rewrite = archive.view(holder).rewrite().orElseThrow();
        helper.assertTrue(archive.endNativeChange(holder, rewrite.id()), "Could not end the native-change rewrite");
        var reload = RaceArchives.load(archive.save(new CompoundTag(), registries), registries);
        var view = reload.view(holder);
        helper.assertTrue(view.rewrite().isEmpty() && view.archived().containsKey(missing)
                        && view.archived().get(missing).data().getInt("progress") == 73
                        && reload.planSystemRestore(holder, held(PILLAR)).isEmpty(),
                "A57_ARCHIVE_NATIVE: native acquisition forgot the dormant power or resurrected retired ownership");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ArchiveMalformedBaselineDoesNotBecomeHuman(GameTestHelper helper) {
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        change(helper, archive, holder, UUID.randomUUID(), List.of(slot(VAMPIRE, 40)), PILLAR);
        var tag = archive.save(new CompoundTag(), helper.getLevel().registryAccess());
        row(tag).getCompound("rewrite").getList("original", 10).getCompound(0).remove("power");
        var reload = RaceArchives.load(tag, helper.getLevel().registryAccess());
        helper.assertTrue(reload.view(holder).archived().get(VAMPIRE).data().getInt("progress") == 40
                        && reload.planSystemRestore(holder, held(PILLAR)).isEmpty(),
                "A57_ARCHIVE_NBT: a malformed original was mistaken for an empty human slot or erased the dormant row");
        helper.succeed();
    }

    /** Of the time when somebody could hold only one power, and Hamon went for a race as every other did. */
    @GameTest(template = "empty")
    public static void aChangeSavedWithOneSlotCanStillBeUndone(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        UUID turned = UUID.randomUUID();
        UUID human = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        var rewrite = oldRewrite(writer, slotTag(HAMON, 40));
        rewrite.putString("current", VAMPIRE.toString());
        rewrite.put("installed", slotTag(VAMPIRE, 0));
        var turnedRow = oldRow(turned, rewrite);
        turnedRow.put("archived", list(slotTag(HAMON, 40)));
        var before = new CompoundTag();
        before.putLong("revision", 1);
        before.putString("race", HAMON.toString());
        turnedRow.put("earlier", list(before));

        var empty = new CompoundTag();
        empty.putBoolean("empty", true);
        var back = oldRewrite(writer, slotTag(PILLAR, 3));
        back.put("installed", empty);
        var tag = new CompoundTag();
        tag.put("holders", list(turnedRow, oldRow(human, back)));

        var archive = RaceArchives.load(tag, registries);
        var undo = archive.planAuthorRestore(turned, writer, held(HAMON, VAMPIRE)).orElseThrow();
        helper.assertValueEqual(undo.written(), List.of(VAMPIRE), "What goes from the vampire");
        helper.assertValueEqual(undo.original(), List.of(slot(HAMON, 40)), "What comes back to the vampire");
        helper.assertValueEqual(undo.main(), HAMON, "The vampire's main power after that");
        helper.assertTrue(archive.view(turned).rewrite().orElseThrow().resumable(), "The vampire cannot be written again after a rewind");
        var pillar = archive.planAuthorRestore(human, writer, held()).orElseThrow();
        helper.assertTrue(pillar.written().isEmpty() && pillar.original().equals(List.of(slot(PILLAR, 3))), "What the human gets back: " + pillar);
        helper.assertValueEqual(RaceArchives.load(archive.save(new CompoundTag(), registries), registries).view(turned), archive.view(turned),
                "The vampire after saving in the new form");

        var unsure = new ListTag();
        unsure.add(new IntArrayTag(UUIDUtil.uuidToIntArray(turned)));
        tag.put("unsure", unsure);
        var crashed = RaceArchives.load(tag, registries);
        crashed.settle(turned, held(HAMON));
        helper.assertTrue(crashed.view(turned).rewrite().isEmpty() && crashed.view(turned).archived().isEmpty(),
                "The disk has him from before the change: " + crashed.view(turned));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void whatHasBeenLostSinceIsNothingToUndo(GameTestHelper helper) {
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        change(helper, archive, holder, writer, List.of(slot(ZOMBIE, 1), slot(PILLAR, 2)), null);
        var learned = archive.planChange(holder, writer, held(), HAMON).orElseThrow();
        helper.assertTrue(archive.commitChange(learned, List.of()), "Could not write Hamon on the human");
        var turned = archive.planChange(holder, writer, held(HAMON), VAMPIRE).orElseThrow();
        helper.assertTrue(turned.outgoing().isEmpty() && archive.commitChange(turned, List.of()), "Could not write the vampire beside Hamon");
        var whole = archive.planSystemRestore(holder, held(HAMON, VAMPIRE)).orElseThrow();
        helper.assertValueEqual(whole.written(), List.of(VAMPIRE, HAMON), "What goes, the last one first");
        helper.assertValueEqual(whole.original(), List.of(slot(ZOMBIE, 1), slot(PILLAR, 2)), "What comes back");

        archive.observe(holder, held(VAMPIRE));
        helper.assertValueEqual(archive.view(holder).rewrite().orElseThrow().written(), List.of(VAMPIRE), "What is left without his Hamon");
        archive.observe(holder, held());
        var view = archive.view(holder);
        helper.assertTrue(view.rewrite().isEmpty() && view.archived().keySet().equals(Set.of(ZOMBIE, PILLAR)),
                "The vampire he was made is gone, and what it had replaced stays in his archive: " + view);
        helper.succeed();
    }

    /** Of two bodies one was taken by itself: the other does not stand in its place. */
    @GameTest(template = "empty")
    public static void oneTakenByItselfCanBeGivenBackUntilHeHasItAgain(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        helper.assertTrue(archive.planTaking(holder, writer, held(PILLAR), VAMPIRE).isEmpty(), "A power he does not hold can be taken");
        var taking = archive.planTaking(holder, writer, held(VAMPIRE, PILLAR), VAMPIRE).orElseThrow();
        helper.assertTrue(archive.commitChange(taking, List.of(slot(VAMPIRE, 5))), "Could not take the vampire alone");
        archive.observe(holder, held(PILLAR, HAMON));
        var loaded = RaceArchives.load(archive.save(new CompoundTag(), registries), registries);
        helper.assertValueEqual(loaded.view(holder), archive.view(holder), "The taking after loading");
        var undo = loaded.planAuthorRestore(holder, writer, held(PILLAR, HAMON)).orElseThrow();
        helper.assertTrue(undo.written().isEmpty() && undo.original().equals(List.of(slot(VAMPIRE, 5))), "What comes back: " + undo);
        archive.observe(holder, held(PILLAR, HAMON, VAMPIRE));
        helper.assertTrue(archive.view(holder).rewrite().isEmpty(), "He has got the vampire again by himself");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void whatEndsWithAnArenaIsSavedWithWhatLastsUnderIt(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        UUID arena = UUID.randomUUID();
        var archive = new RaceArchives();
        change(helper, archive, holder, writer, List.of(), VAMPIRE);
        var lasting = archive.view(holder).rewrite();
        var change = archive.planChange(holder, writer, held(VAMPIRE), PILLAR).orElseThrow();
        helper.assertTrue(archive.commitChange(change, List.of(slot(VAMPIRE, 8)), 20, Optional.empty(), 40, Optional.of(arena)),
                "Could not record the change that ends with the arena");
        var loaded = RaceArchives.load(archive.save(new CompoundTag(), registries), registries);
        helper.assertValueEqual(loaded.view(holder), archive.view(holder), "The races after loading");
        var truth = loaded.planSystemRestore(holder, held(PILLAR)).orElseThrow();
        helper.assertTrue(loaded.arena(holder).equals(Optional.of(arena))
                && loaded.commitRestore(truth, held(PILLAR), List.of(slot(PILLAR, 1)))
                && loaded.view(holder).rewrite().equals(lasting), "Under it is left " + loaded.view(holder).rewrite());

        var writes = new WeaknessWrites();
        var half = new WeaknessWrites.Row(UUID.randomUUID(), writer, null, RaceWeaknesses.HALF, 5, 40, Optional.empty());
        writes.put(holder, RaceWeaknesses.HAMON, new WeaknessWrites.Row(UUID.randomUUID(), writer, RaceWeaknesses.HALF, RaceWeaknesses.FULL, 3, 60,
                Optional.of(new ArenaBound<>(arena, Optional.of(half)))));
        helper.assertValueEqual(WeaknessWrites.load(writes.save(new CompoundTag(), registries), registries).forTarget(holder),
                writes.forTarget(holder), "The weaknesses after loading");
        helper.succeed();
    }

    private static Slot slot(ResourceLocation id, int progress) {
        var data = new CompoundTag();
        data.putInt("progress", progress);
        return new Slot(id, data);
    }

    /** The last one is the main one. */
    private static RaceHeld held(ResourceLocation... powers) {
        return new RaceHeld(List.of(powers), powers.length == 0 ? null : powers[powers.length - 1]);
    }

    private static void change(GameTestHelper helper, RaceArchives archive, UUID holder, UUID writer, List<Slot> outgoing,
            ResourceLocation destination) {
        var held = held(outgoing.stream().map(Slot::power).toArray(ResourceLocation[]::new));
        var change = archive.planChange(holder, writer, held, destination).orElseThrow();
        helper.assertTrue(archive.isCurrent(change) && archive.commitChange(change, outgoing), "Fixture could not record the native exchange");
    }

    private static CompoundTag row(CompoundTag saved) {
        return saved.getList("holders", 10).getCompound(0);
    }

    private static ListTag list(CompoundTag... rows) {
        var list = new ListTag();
        list.addAll(List.of(rows));
        return list;
    }

    private static CompoundTag slotTag(ResourceLocation id, int progress) {
        var tag = new CompoundTag();
        tag.putString("power", id.toString());
        tag.put("data", slot(id, progress).data());
        return tag;
    }

    private static CompoundTag oldRewrite(UUID writer, CompoundTag original) {
        var tag = new CompoundTag();
        tag.putUUID("id", UUID.randomUUID());
        tag.putUUID("author", writer);
        tag.put("original", original);
        tag.putLong("paid", 200);
        tag.putLong("created", 40);
        return tag;
    }

    private static CompoundTag oldRow(UUID holder, CompoundTag rewrite) {
        var tag = new CompoundTag();
        tag.putUUID("holder", holder);
        tag.putLong("revision", 2);
        tag.put("rewrite", rewrite);
        return tag;
    }
}
