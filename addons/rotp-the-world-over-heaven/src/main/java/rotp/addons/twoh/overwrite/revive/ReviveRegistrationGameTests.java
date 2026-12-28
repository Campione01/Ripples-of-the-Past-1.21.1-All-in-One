package rotp.addons.twoh.overwrite.revive;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohCorpsePartIdsGameTests;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReviveRegistrationGameTests {
    private ReviveRegistrationGameTests() {}

    @GameTest(template = "empty", batch = "twoh_revive_records")
    public static void hardcoreContactCannotRegister(GameTestHelper helper) {
        var level = helper.getLevel();
        var author = new TwohMockPlayer(helper);
        var target = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(author.connection.getConnection());
        NetworkRegistry.configureMockConnection(target.connection.getConnection());
        level.addNewPlayer(target);
        target.setGameMode(GameType.SURVIVAL);
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        if (TwohCorpseLimits.restrictionsEnabled()) {
            TwohCorpsePartIdsGameTests.publishHeldParts(author, TwohCorpsePartIdsGameTests.FULL_CORPSE);
        }
        var records = ReviveRecords.get(level.getServer());
        try {
            helper.assertTrue(OverwriteMarks.contact(author, target) && OverwriteMarks.hasMark(author, target),
                    "Could not establish the ordinary player mark");
            target.setHealth(0);
            // GameTestServer reports ordinary difficulty. Supply the hardcore flag at the death listener boundary.
            ReviveService.recordDeath(level, target, true);
            helper.assertTrue(records.deadFor(author.getUUID()).isEmpty() && !records.hasSnapshots(target.getUUID()),
                    "A player contact without registration produced a hardcore revival record");
        } finally {
            OverwriteMarks.clear(author);
            records.forgetLiveSnapshot(author.getUUID(), target.getUUID());
            records.dropDeadForIdentity(target.getUUID());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_revive_records")
    public static void legacyMarkRowsCannotRegister(GameTestHelper helper) {
        var level = helper.getLevel();
        var author = UUID.randomUUID();
        var records = new ReviveRecords();
        var limits = ReviveRecords.Limits.DEFAULT;
        var follower = Objects.requireNonNull(EntityType.WOLF.create(level));
        follower.setTame(true, true);
        follower.setOwnerUUID(author);
        var first = follower.getUUID();
        records.remember(author, Objects.requireNonNull(ReviveSnapshot.capture(author, follower,
                ReviveService.rules(), ReviveSnapshot.DEFAULT_MAX_BYTES)), limits);
        follower.setHealth(0);
        var death = records.recordDeath(follower, new CompoundTag(), limits).getFirst();
        follower.setUUID(UUID.randomUUID());
        follower.setHealth(follower.getMaxHealth());
        records.remember(author, Objects.requireNonNull(ReviveSnapshot.capture(author, follower,
                ReviveService.rules(), ReviveSnapshot.DEFAULT_MAX_BYTES)), limits);
        var saved = records.save(new CompoundTag(), level.registryAccess());
        saved.getList("Live", Tag.TAG_COMPOUND).getCompound(0).remove("Registered");
        saved.getList("Dead", Tag.TAG_COMPOUND).getCompound(0).remove("Registered");
        var loaded = ReviveRecords.load(saved, level.registryAccess());
        helper.assertTrue(loaded.live(author, follower.getUUID()) == null && loaded.deadFor(author).isEmpty()
                        && !loaded.hasDeadForIdentity(first) && loaded.death(death.deathId()) == null,
                "Old mark snapshots or death records became explicit registrations on load");
        follower.discard();
        helper.succeed();
    }
}
