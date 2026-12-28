package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohExternalHostGameTests;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteStates.Ledger;
import rotp.core.api.overwrite.RestoreOutcome;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohExternalLedgerGameTests {
    private static final String HOST = "rotp_twoh_gametest:host";

    private TwohExternalLedgerGameTests() {}

    @GameTest(template = "empty")
    public static void trackerSyncFindsAParticipantThatChangedDimension(GameTestHelper helper) {
        var cow = helper.spawn(net.minecraft.world.entity.EntityType.COW, new net.minecraft.world.phys.Vec3(0.5, 1, 0.5));
        var server = helper.getLevel().getServer();
        var elsewhere = net.minecraft.world.level.Level.NETHER.location();
        helper.assertTrue(!helper.getLevel().dimension().location().equals(elsewhere)
                        && ExternalLedger.current(server, elsewhere, cow.getUUID()) == cow
                        && ExternalLedger.current(server, helper.getLevel().dimension().location(), cow.getUUID()) == cow
                        && ExternalLedger.current(server, elsewhere, UUID.randomUUID()) == null,
                "Tracker sync did not find a participant outside the dimension it was written in");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExternalHost")
    public static void externalLedgerRetainsGroupReceipt(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var storage = server.overworld().getDataStorage();
        var original = Ledger.get(server);
        var registries = level.registryAccess();
        // Isolate the save/readback and restore the running server's ledger even if an assertion fails.
        try {
            storage.set(Ledger.FILE, Ledger.load(original.save(new CompoundTag(), registries), registries));
            var group = TwohExternalHostGameTests.committedGroup(helper);
            var writer = group.writer();
            var id = group.id();
            long paidBalance = TwohSoulEnergy.get(writer);
            var saved = Ledger.get(server).save(new CompoundTag(), registries);
            var row = row(saved, id);
            helper.assertTrue(group.active() && row.getInt("receipt_version") == 2 && row.getLong("souls_paid") == 21
                            && row.getList("participants", Tag.TAG_COMPOUND).size() == 2
                            && row.getString("handler").equals("rotp_twoh_gametest:host")
                            && row.getString("operation").equals("rotp_twoh_gametest:host_charge")
                            && row.getCompound("receipt").getString("code").equals("007")
                            && row.getLong("expires") - row.getLong("created") == 6,
                    "The group lost its receipt, effective input, payment or deadline in SavedData");

            for (boolean unknownVersion : List.of(true, false)) {
                var changed = saved.copy();
                var altered = row(changed, id);
                if (unknownVersion) altered.putInt("receipt_version", 77);
                else altered.putString("handler", "rotp_twoh_gametest:absent");
                var opaque = altered.getCompound("receipt");
                opaque.putIntArray("future", new int[] {1, 2, 3});
                var unavailable = Ledger.load(changed, registries);
                storage.set(Ledger.FILE, unavailable);
                helper.assertTrue(ExternalLedger.restoreOwn(writer, id) == RestoreOutcome.UNAVAILABLE
                                && group.active() && ExternalLedger.contains(server, id)
                                && row(unavailable.save(new CompoundTag(), registries), id).getCompound("receipt").equals(opaque),
                        "Missing handler or unknown version consumed or rewrote an opaque receipt");
            }

            var loaded = Ledger.load(saved, registries);
            storage.set(Ledger.FILE, loaded);
            loaded.reconcile(group.partner().getUUID(), List.of());
            helper.assertTrue(OverwriteStates.authored(writer).size() == 1
                            && OverwriteStates.authored(writer).getFirst().id().equals(id)
                            && OverwriteStates.visibleFind(writer, id) != null
                            && OverwriteStates.visibleFind(group.partner(), id) != null
                            && row(loaded.save(new CompoundTag(), registries), id).equals(row),
                    "Attachment reconciliation or save/load lost an external index or native metadata");
            helper.assertTrue(OverwriteStates.restore(server, id) && !OverwriteStates.restore(server, id)
                            && group.restored() && TwohSoulEnergy.get(writer) == paidBalance
                            && OverwriteStates.authored(writer).isEmpty()
                            && OverwriteStates.visibleFind(group.partner(), id) == null,
                    "The reloaded group did not support exactly one free admin undo");
        } finally {
            storage.set(Ledger.FILE, original);
        }
        helper.succeed();
    }

    /** Nobody may ever come by where it has to be undone. In a batch of its own, since it gives the whole server another ledger. */
    @GameTest(template = "empty", batch = "twohExternalRestart")
    public static void anUndoThatCouldNotBeIsAskedForAgainAfterARestart(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var registries = server.registryAccess();
        var group = TwohExternalHostGameTests.committedGroup(helper);
        var data = group.partner().getPersistentData();
        var state = data.getCompound(HOST);
        data.remove(HOST);
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(ExternalLedger.contains(server, group.id()) && !group.restored(),
                    "Fixture: its time is over, and it cannot be undone while the state of its second participant is missing");
            server.overworld().getDataStorage().set(Ledger.FILE,
                    Ledger.load(Ledger.get(server).save(new CompoundTag(), registries), registries));
            data.put(HOST, state);
        });
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(!ExternalLedger.contains(server, group.id()) && group.restored(),
                    "Nobody asked for an undo again that had failed before the restart");
            helper.succeed();
        });
    }

    private static CompoundTag row(CompoundTag saved, UUID id) {
        return saved.getList("rotp_twoh:external_overwrites", Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast).filter(tag -> id.equals(tag.getUUID("id"))).findFirst()
                .orElseThrow(() -> new AssertionError("Missing external record " + id));
    }
}
