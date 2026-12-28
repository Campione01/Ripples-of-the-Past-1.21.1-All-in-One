package rotp.addons.twoh.overwrite.race;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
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
    private static final ResourceLocation VAMPIRE = ResourceLocation.parse("jojo_ripples:vampirism");
    private static final ResourceLocation PILLAR = ResourceLocation.parse("jojo_ripples:pillarman");

    private RaceArchiveGameTests() {}

    @GameTest(template = "empty")
    public static void a57ArchiveActivatesAndConsumesOnlyRequestedDormantSlot(GameTestHelper helper) {
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        change(helper, archive, holder, writer, Slot.empty(), HAMON);
        change(helper, archive, holder, writer, slot(HAMON, 40), VAMPIRE);
        var back = archive.planChange(holder, writer, VAMPIRE, HAMON).orElseThrow();
        helper.assertTrue(back.archiveToInstall().orElseThrow().data().getInt("progress") == 40,
                "A57_ARCHIVE_REOPEN: a later return did not use the archived native training");
        helper.assertTrue(archive.commitChange(back, slot(VAMPIRE, 8)), "Could not install the dormant slot");
        var view = archive.view(holder);
        helper.assertTrue(!view.archived().containsKey(HAMON) && view.archived().get(VAMPIRE).data().getInt("progress") == 8,
                "A57_ARCHIVE_CONSUME: reopening kept a second selectable copy or dropped the outgoing slot");
        var truth = archive.planAuthorRestore(holder, writer, HAMON).orElseThrow();
        helper.assertTrue(truth.original().power() == null && archive.commitRestore(truth, slot(HAMON, 45))
                        && archive.view(holder).archived().get(HAMON).data().getInt("progress") == 45,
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
        var beginning = new Slot(HAMON, raw);
        raw.putInt("progress", 1);
        change(helper, archive, holder, first, beginning, VAMPIRE);
        change(helper, archive, holder, first, slot(VAMPIRE, 3), HAMON);
        change(helper, archive, holder, latest, slot(HAMON, 45), PILLAR);

        var view = archive.view(holder);
        view.archived().get(HAMON).data().putInt("progress", 99);
        var current = archive.view(holder);
        helper.assertTrue(current.archived().get(HAMON).data().getInt("progress") == 45,
                "A57_ARCHIVE_COPY: inspecting a slot mutated the authoritative saved data");
        helper.assertTrue(archive.planAuthorRestore(holder, first, PILLAR).isEmpty()
                        && archive.planAuthorRestore(holder, holder, PILLAR).isEmpty(),
                "A57_ARCHIVE_AUTHOR: a former writer or the affected holder could restore the active rewrite");
        var truth = archive.planAuthorRestore(holder, latest, PILLAR).orElseThrow();
        helper.assertTrue(HAMON.equals(truth.original().power()) && truth.original().data().getInt("progress") == 40,
                "A57_ARCHIVE_ORIGINAL: replacing the rewrite changed its first baseline");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ArchiveFailedExchangeAndStaleTicketLeaveRecordsIntact(GameTestHelper helper) {
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        var wrong = archive.planChange(holder, writer, HAMON, VAMPIRE).orElseThrow();
        helper.assertTrue(!archive.commitChange(wrong, Slot.empty()) && archive.view(holder).revision() == 0,
                "A57_ARCHIVE_OUTGOING: an unexpected outgoing slot was treated as a completed native exchange");

        change(helper, archive, holder, writer, slot(HAMON, 22), VAMPIRE);
        var stale = archive.planChange(holder, writer, VAMPIRE, HAMON).orElseThrow();
        helper.assertTrue(archive.discardArchive(holder, HAMON), "The holder could not discard its own dormant slot");
        var late = RaceArchives.load(archive.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(!late.isCurrent(stale) && !late.commitChange(stale, slot(VAMPIRE, 7))
                        && late.view(holder).rewrite().orElseThrow().current().equals(VAMPIRE),
                "A57_ARCHIVE_STALE: a ticket from before discard or reload could replace live state");

        UUID cycle = UUID.randomUUID();
        var beforeCycle = archive.planChange(cycle, writer, null, HAMON).orElseThrow();
        change(helper, archive, cycle, writer, Slot.empty(), HAMON);
        var undo = archive.planAuthorRestore(cycle, writer, HAMON).orElseThrow();
        helper.assertTrue(archive.commitRestore(undo, slot(HAMON, 1)) && archive.discardArchive(cycle, HAMON),
                "Could not return to the original empty archive");
        var afterCycle = RaceArchives.load(archive.save(new CompoundTag(), helper.getLevel().registryAccess()),
                helper.getLevel().registryAccess());
        helper.assertTrue(!afterCycle.isCurrent(beforeCycle), "A57_ARCHIVE_STALE: returning to an empty archive revived an old ticket");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ArchiveNativeChangeCanKeepAnUninstalledPower(GameTestHelper helper) {
        var archive = RaceArchives.get(helper.getLevel().getServer());
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        var missing = ResourceLocation.parse("not_installed:example_power");
        change(helper, archive, holder, writer, slot(missing, 73), HAMON);
        var rewrite = archive.view(holder).rewrite().orElseThrow();
        helper.assertTrue(archive.endNativeChange(holder, rewrite.id()), "Could not end the native-change rewrite");
        var reload = RaceArchives.load(archive.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        var view = reload.view(holder);
        helper.assertTrue(view.rewrite().isEmpty() && view.archived().containsKey(missing)
                        && view.archived().get(missing).data().getInt("progress") == 73
                        && reload.planSystemRestore(holder, HAMON).isEmpty(),
                "A57_ARCHIVE_NATIVE: native acquisition forgot the dormant power or resurrected retired ownership");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ArchiveMalformedBaselineDoesNotBecomeHuman(GameTestHelper helper) {
        var archive = new RaceArchives();
        UUID holder = UUID.randomUUID();
        change(helper, archive, holder, UUID.randomUUID(), slot(HAMON, 40), VAMPIRE);
        var tag = archive.save(new CompoundTag(), helper.getLevel().registryAccess());
        ListTag holders = (ListTag) tag.get("holders");
        var broken = holders.getCompound(0).getCompound("rewrite").getCompound("original");
        broken.remove("power");
        var reload = RaceArchives.load(tag, helper.getLevel().registryAccess());
        helper.assertTrue(reload.view(holder).archived().get(HAMON).data().getInt("progress") == 40
                        && reload.planSystemRestore(holder, VAMPIRE).isEmpty(),
                "A57_ARCHIVE_NBT: a malformed original was mistaken for an empty human slot or erased the dormant row");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void whatEndsWithAnArenaIsSavedWithWhatLastsUnderIt(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        UUID holder = UUID.randomUUID();
        UUID writer = UUID.randomUUID();
        UUID arena = UUID.randomUUID();
        var archive = new RaceArchives();
        change(helper, archive, holder, writer, Slot.empty(), VAMPIRE);
        var lasting = archive.view(holder).rewrite();
        var change = archive.planChange(holder, writer, VAMPIRE, PILLAR).orElseThrow();
        helper.assertTrue(archive.commitChange(change, slot(VAMPIRE, 8), 20, Optional.empty(), 40, Optional.of(arena)),
                "Could not record the change that ends with the arena");
        var loaded = RaceArchives.load(archive.save(new CompoundTag(), registries), registries);
        helper.assertValueEqual(loaded.view(holder), archive.view(holder), "The races after loading");
        var truth = loaded.planSystemRestore(holder, PILLAR).orElseThrow();
        helper.assertTrue(loaded.arena(holder).equals(Optional.of(arena)) && loaded.commitRestore(truth, slot(PILLAR, 1))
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

    private static void change(GameTestHelper helper, RaceArchives archive, UUID holder, UUID writer, Slot outgoing,
            ResourceLocation destination) {
        var change = archive.planChange(holder, writer, outgoing.power(), destination).orElseThrow();
        helper.assertTrue(archive.isCurrent(change) && archive.commitChange(change, outgoing), "Fixture could not record the native exchange");
    }
}
