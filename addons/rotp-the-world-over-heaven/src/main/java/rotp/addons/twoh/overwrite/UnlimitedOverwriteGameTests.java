package rotp.addons.twoh.overwrite;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.Ledger;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UnlimitedOverwriteGameTests {
    private static final int TARGETS = 17;
    private static final int PER_TARGET = 257;

    private UnlimitedOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twohUnlimitedOverwrite")
    public static void unlimitedOverwriteRowsReloadFromEntityAndLedgerNbt(GameTestHelper helper) throws IOException {
        var author = new TwohMockPlayer(helper);
        var other = new TwohMockPlayer(helper);
        var level = helper.getLevel();
        var server = level.getServer();
        var storage = server.overworld().getDataStorage();
        var originalLedger = Ledger.get(level);
        var targets = new ArrayList<Cow>();
        int oldTarget = TwohConfig.maxOverwritesPerTarget();
        int oldAuthor = TwohConfig.maxOverwritesPerAuthor();
        int total = TARGETS * PER_TARGET;
        try {
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(TwohConfig.UNLIMITED);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(TwohConfig.UNLIMITED);
            helper.assertValueEqual(OverwriteStates.perTargetLimit(author), TwohConfig.UNLIMITED,
                    "Unlimited target capacity");
            long startWrites = System.nanoTime();
            for (int targetIndex = 0; targetIndex < TARGETS; targetIndex++) {
                var target = helper.spawn(EntityType.COW, new BlockPos(targetIndex % 4, 1, targetIndex / 4));
                targets.add(target);
                for (int row = 0; row < PER_TARGET; row++) {
                    if (!write(author, target, operation(row), 0)) {
                        helper.fail("Write refused on target " + targetIndex + " at row " + row);
                    }
                }
            }
            long writeNanos = System.nanoTime() - startWrites;
            var source = targets.getFirst();
            var records = OverwriteStates.records(source);
            helper.assertValueEqual(records.size(), PER_TARGET, "Living records above 256");
            helper.assertTrue(!OverwriteStates.authorLimitReached(author), "Unlimited author capacity became full");
            helper.assertValueEqual(originalLedger.ofAuthor(author.getUUID()).size(), total,
                    "Author records above 4096");

            var entityTag = source.saveWithoutId(new CompoundTag());
            var attachment = entityTag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY)
                    .getList("rotp_twoh:overwrites", Tag.TAG_COMPOUND);
            helper.assertValueEqual(attachment.size(), PER_TARGET, "Entity's existing overwrite attachment list");
            var omitted = records.getFirst().id();
            helper.assertValueEqual(attachment.getCompound(0).getUUID("id"), omitted, "Saved first record id");

            long startDisk = System.nanoTime();
            storage.save();
            IOUtilities.waitUntilIOWorkerComplete();
            var directory = server.getWorldPath(LevelResource.ROOT).resolve("data");
            var ledgerPath = directory.resolve("rotp_twoh_authored_overwrites.dat");
            var saved = NbtIo.readCompressed(ledgerPath, NbtAccounter.create(104_857_600L));
            int savedRows = 0;
            for (Tag row : saved.getCompound("data").getList("rotp_twoh:authored_overwrites", Tag.TAG_COMPOUND)) {
                if (((CompoundTag) row).getUUID("author").equals(author.getUUID())) {
                    savedRows++;
                }
            }
            helper.assertValueEqual(savedRows, total, "Author rows in the existing SavedData NBT list");
            var loaded = new DimensionDataStorage(directory.toFile(), DataFixers.getDataFixer(), level.registryAccess())
                    .get(Ledger.FACTORY, Ledger.FILE);
            helper.assertTrue(loaded != null && loaded != originalLedger, "SavedData reused its in-memory instance");
            helper.assertValueEqual(loaded.ofAuthor(author.getUUID()).size(), total, "Author index after disk reload");
            long diskNanos = System.nanoTime() - startDisk;

            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(PER_TARGET);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(total);
            helper.assertTrue(OverwriteStates.authorLimitReached(author), "Large finite author cap must be enforced");
            helper.assertTrue(!OverwriteStates.canWrite(other, source, operation(PER_TARGET)),
                    "Large finite target cap must be enforced");
            helper.assertTrue(OverwriteStates.canWrite(author, source, operation(0)),
                    "Same-author replacement must remain available at both finite caps");

            // A row present in SavedData can be absent from the next entity snapshot.
            attachment.remove(0);
            var rejoined = Objects.requireNonNull(EntityType.COW.create(level));
            rejoined.load(entityTag);
            helper.assertValueEqual(OverwriteStates.records(rejoined), records.subList(1, records.size()),
                    "Attachment reload changed record metadata or order");
            source.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            storage.set(Ledger.FILE, loaded);
            helper.assertTrue(OverwriteStates.authorLimitReached(author), "Reloaded author count lost a record");
            targets.add(rejoined);
            helper.assertTrue(level.addFreshEntity(rejoined), "Could not rejoin the same living target");
            helper.assertValueEqual(OverwriteStates.authored(author).size(), total - 1,
                    "Rejoin did not reconcile the missing row through the author and target indexes");
            helper.assertTrue(!OverwriteStates.authorLimitReached(author) && OverwriteStates.canWrite(author, rejoined,
                    operation(PER_TARGET)), "Rejoining with one fewer row did not open the finite quota slot");
            LogUtils.getLogger().info("TWOH-LISTS wrote {} living rows in {} ms, saved/reloaded {} ledger bytes in {} ms",
                    total, writeNanos / 1_000_000.0, java.nio.file.Files.size(ledgerPath), diskNanos / 1_000_000.0);
        } finally {
            targets.forEach(Entity::discard);
            storage.set(Ledger.FILE, originalLedger);
            targets.forEach(target -> originalLedger.reconcile(target.getUUID(), List.of()));
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(oldTarget);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(oldAuthor);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohUnlimitedOverwrite")
    public static void timedOverwriteExpiresWithMoreThan256RowsOnOneTarget(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var target = helper.spawn(EntityType.COW, new BlockPos(0, 1, 0));
        target.setNoGravity(true);
        int oldTarget = TwohConfig.maxOverwritesPerTarget();
        int oldAuthor = TwohConfig.maxOverwritesPerAuthor();
        try {
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(TwohConfig.UNLIMITED);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(TwohConfig.UNLIMITED);
            for (int row = 0; row < PER_TARGET; row++) {
                if (!write(author, target, operation(row), 0)) {
                    helper.fail("Permanent write refused at row " + row);
                }
            }
            helper.assertTrue(write(author, target, operation(PER_TARGET), 2), "Timed write refused");
            var timedId = OverwriteStates.records(target).getLast().id();
            long started = System.nanoTime();
            int initialTick = target.tickCount;
            helper.runAfterDelay(5, () -> {
                try {
                    helper.assertTrue(target.tickCount > initialTick, "The subject did not tick");
                    helper.assertTrue(OverwriteStates.find(target, timedId) == null, "Timed row did not expire");
                    helper.assertValueEqual(OverwriteStates.records(target).size(), PER_TARGET, "Permanent rows after expiry");
                    helper.assertValueEqual(Ledger.get(helper.getLevel()).ofAuthor(author.getUUID()).size(), PER_TARGET,
                            "Timed expiry must release its authored slot");
                    LogUtils.getLogger().info("TWOH ticked a living target with {} permanent rows for {} ticks in {} ms",
                            PER_TARGET, target.tickCount - initialTick, (System.nanoTime() - started) / 1_000_000.0);
                } finally {
                    target.discard();
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error e) {
            target.discard();
            throw e;
        } finally {
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(oldTarget);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(oldAuthor);
        }
    }

    private static ResourceLocation operation(int row) {
        return TheWorldOverHeavenAddon.id("gametest/unlimited_overwrite/" + row);
    }

    private static boolean write(TwohMockPlayer author, Cow target, ResourceLocation operation, long duration) {
        return OverwriteStates.write(author, target, operation, Handler.ATTRIBUTE, "", 0, 1, false,
                List.of(), duration, 0);
    }
}
