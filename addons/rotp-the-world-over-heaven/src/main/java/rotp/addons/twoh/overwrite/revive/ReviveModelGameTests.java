package rotp.addons.twoh.overwrite.revive;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReviveModelGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ReviveRecords.Limits LIMITS = ReviveRecords.Limits.DEFAULT;
    private static final ReviveSnapshot.Rules RULES = ReviveSnapshot.Rules.DEFAULT;

    private ReviveModelGameTests() {}

    @GameTest(template = "empty")
    public static void reviveSnapshotScrubsPublishedFieldsAndPreservesOffers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID author = UUID.randomUUID();
        var zombie = Objects.requireNonNull(EntityType.ZOMBIE.create(level));
        var villager = Objects.requireNonNull(EntityType.VILLAGER.create(level));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ReviveModelTest"));
        try {
            zombie.setHealth(20);
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            zombie.getData(ModDataAttachmentTypes.HUMANOID_CLOTHES.get())
                    .setItemSlot(ClothesSlotType.CHEST, new ItemStack(Items.EMERALD));
            CompoundTag persistent = new CompoundTag();
            persistent.put("secretStack", new ItemStack(Items.DIAMOND, 64).save(level.registryAccess()));
            persistent.putInt("ordinaryData", 7);
            zombie.getPersistentData().put("testData", persistent);
            zombie.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 120));
            String source = EntityStateRestore.capture(zombie).tag().toString();
            helper.assertTrue(source.contains("minecraft:iron_sword") && source.contains("minecraft:emerald")
                    && source.contains("minecraft:diamond"), "Test stacks were missing before capture");
            ReviveSnapshot mob = capture(author, zombie);
            String scrubbed = mob.tag().toString();
            helper.assertTrue(!scrubbed.contains("minecraft:iron_sword") && !scrubbed.contains("minecraft:emerald")
                    && !scrubbed.contains("minecraft:diamond") && scrubbed.contains("ordinaryData"),
                    "A snapshot retained equipment, clothes, or a persistent-data stack");
            zombie.setHealth(14);
            helper.assertTrue(mob.health() == 20, "The snapshot followed later health changes");
            LOGGER.info("TWOH registered zombie snapshot body: {} uncompressed NBT bytes", ReviveSnapshot.encodedBytes(mob.tag()));
            helper.assertTrue(ReviveSnapshot.capture(author, zombie, RULES, 1) == null,
                    "A snapshot over the size limit was accepted");

            villager.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.BREAD),
                    16, 0, 0.05F));
            villager.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
            CompoundTag merchant = capture(author, villager).tag();
            helper.assertTrue(merchant.getCompound("Offers").toString().contains("minecraft:bread")
                    && !merchant.toString().contains("minecraft:diamond"),
                    "The merchant lost its trade or kept a possession");

            player.getInventory().setItem(4, new ItemStack(Items.DIAMOND));
            player.getPersistentData().putInt("ordinaryData", 9);
            ReviveSnapshot human = capture(author, player);
            helper.assertTrue(human.category() == ReviveRecords.Category.PLAYER
                    && human.tag().getAllKeys().equals(Set.of(
                            "Health", "MaxHealth", "foodLevel", "foodSaturationLevel", "active_effects", "playerGameType")),
                    "Player snapshot held fields outside the allowlist");
            if (!level.getServer().isHardcore()) {
                var records = new ReviveRecords();
                records.remember(author, human, LIMITS);
                player.setHealth(0);
                helper.assertTrue(records.recordDeath(player, new CompoundTag(), LIMITS).isEmpty()
                        && !records.hasSnapshots(human.identity()),
                        "A non-hardcore death produced a stored player record");
            }
            helper.succeed();
        } finally {
            player.discard();
            villager.discard();
            zombie.discard();
        }
    }

    @GameTest(template = "empty")
    public static void reviveFollowerRecordsAndSharedDeathSurviveReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var wolf = Objects.requireNonNull(EntityType.WOLF.create(level));
        wolf.setTame(true, true);
        wolf.setOwnerUUID(owner);
        ReviveSnapshot own = capture(owner, wolf);
        ReviveSnapshot general = capture(other, wolf);
        helper.assertTrue(own.category() == ReviveRecords.Category.FOLLOWER
                && general.category() == ReviveRecords.Category.GENERAL, "Follower ownership was not author-specific");

        var records = new ReviveRecords();
        records.remember(owner, own, LIMITS);
        records.remember(other, general, LIMITS);
        records = reload(records, level);
        helper.assertTrue(records.liveFor(owner).size() == 1 && records.liveFor(other).size() == 1
                        && records.live(owner, wolf.getUUID()).category() == ReviveRecords.Category.FOLLOWER
                        && records.live(other, wolf.getUUID()).category() == ReviveRecords.Category.GENERAL,
                "A live registration lost its ownership category or crossed authors on reload");

        wolf.setHealth(0);
        List<ReviveRecords.DeadRecord> created =
                records.recordDeath(wolf, ReviveSnapshot.captureDeathOverlay(wolf, RULES), LIMITS);
        helper.assertTrue(created.size() == 2 && created.get(0).deathId().equals(created.get(1).deathId())
                && !records.hasSnapshots(wolf.getUUID()), "One death did not consume both author snapshots");
        UUID deathId = created.getFirst().deathId();
        var drop = new ReviveRecords.Drop(new ReviveRecords.EntityReference(level.dimension(), UUID.randomUUID()), 1, 3);
        records.setDrops(deathId, List.of(drop));
        ReviveRecords afterDeathReload = reload(records, level);
        var row = afterDeathReload.deadFor(owner).getFirst();
        var death = Objects.requireNonNull(afterDeathReload.death(row.deathId()));
        helper.assertTrue(row.deathId().equals(deathId) && afterDeathReload.deadFor(other).size() == 1
                && death.drops().equals(List.of(drop))
                && row.snapshot().mobTag(death.overlay()).getUUID("Owner").equals(owner),
                "The dead rows, possession references or follower ownership changed on reload");

        afterDeathReload.markBack(wolf.getUUID());
        ReviveRecords afterReturnReload = reload(afterDeathReload, level);
        helper.assertTrue(afterReturnReload.isBack(wolf.getUUID()) && afterReturnReload.deadFor(owner).isEmpty()
                && afterReturnReload.deadFor(other).isEmpty() && afterReturnReload.death(deathId) == null,
                "A return did not persist or left another author's death record");
        wolf.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void reviveRecordsEvictOldestAcrossLiveAndDeadRows(GameTestHelper helper) {
        var records = new ReviveRecords();
        UUID author = UUID.randomUUID();
        ServerLevel level = helper.getLevel();
        var zombie = Objects.requireNonNull(EntityType.ZOMBIE.create(level));
        UUID oldestDead = null;
        for (int i = 0; i <= LIMITS.maxDeadRecords(); i++) {
            zombie.setUUID(UUID.randomUUID());
            zombie.setHealth(20);
            records.remember(author, capture(author, zombie), LIMITS);
            zombie.setHealth(0);
            var row = records.recordDeath(zombie, new CompoundTag(), LIMITS).getFirst();
            if (oldestDead == null) {
                oldestDead = row.id();
            }
        }
        helper.assertTrue(records.deadFor(author).size() == 32 && records.findDead(author, oldestDead) == null,
                "The GENERAL dead cap did not evict the oldest row");

        for (var category : ReviveRecords.Category.values()) {
            int cap = switch (category) {
                case GENERAL -> LIMITS.maxEntityMarks();
                case FOLLOWER -> LIMITS.maxFollowerSnapshots();
                case PLAYER -> LIMITS.maxPlayerSnapshots();
            };
            UUID first = UUID.randomUUID();
            records.remember(author, capacityFixture(first, category), LIMITS);
            for (int i = 0; i < cap; i++) {
                records.remember(author, capacityFixture(UUID.randomUUID(), category), LIMITS);
            }
            helper.assertTrue(records.live(author, first) == null, "A persistent category kept its oldest snapshot");
            long retained = reload(records, level).save(new CompoundTag(), level.registryAccess()).getList(
                            "Live", Tag.TAG_COMPOUND).stream().filter(tag -> ((CompoundTag) tag)
                            .getCompound("Snapshot").getString("Category").equals(category.name())).count();
            helper.assertTrue(retained == cap, "Persistent category limit changed on reload");
        }

        var mixed = new ReviveRecords();
        var wolf = Objects.requireNonNull(EntityType.WOLF.create(level));
        wolf.setTame(true, true);
        wolf.setOwnerUUID(author);
        mixed.remember(author, capture(author, wolf), LIMITS);
        wolf.setHealth(0);
        mixed.recordDeath(wolf, new CompoundTag(), LIMITS);
        helper.assertTrue(mixed.hasDeadForIdentity(wolf.getUUID()), "The follower death was not indexed");
        for (int i = 0; i < LIMITS.maxFollowerSnapshots(); i++) {
            mixed.remember(author, capacityFixture(UUID.randomUUID(), ReviveRecords.Category.FOLLOWER), LIMITS);
        }
        helper.assertTrue(mixed.deadFor(author).isEmpty() && !mixed.hasDeadForIdentity(wolf.getUUID()),
                "A dead follower did not count toward the shared capacity");
        var disabled = new ReviveRecords.Limits(32, 0, 0, 0);
        for (var category : ReviveRecords.Category.values()) {
            UUID identity = UUID.randomUUID();
            helper.assertTrue(!mixed.remember(author, capacityFixture(identity, category), disabled)
                            && !mixed.hasSnapshots(identity),
                    "A disabled death bucket accepted a registration for " + category);
        }
        wolf.discard();
        zombie.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_large_records")
    public static void unlimitedReviveLimitsPersistLargeStore(GameTestHelper helper) throws IOException {
        int oldMarks = TwohConfig.maxEntityMarks();
        int oldDead = TwohConfig.maxDeadRecords();
        int oldFollowers = TwohConfig.maxFollowerSnapshots();
        int oldPlayers = TwohConfig.maxPlayerSnapshots();
        TwohConfig.MAX_ENTITY_MARKS.set(TwohConfig.UNLIMITED);
        TwohConfig.MAX_DEAD_RECORDS.set(TwohConfig.UNLIMITED);
        TwohConfig.MAX_FOLLOWER_SNAPSHOTS.set(TwohConfig.UNLIMITED);
        TwohConfig.MAX_PLAYER_SNAPSHOTS.set(TwohConfig.UNLIMITED);
        ServerLevel level = helper.getLevel();
        var zombie = Objects.requireNonNull(EntityType.ZOMBIE.create(level));
        var wolf = Objects.requireNonNull(EntityType.WOLF.create(level));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ReviveLargeTest"));
        try {
            var limits = ReviveService.limits();
            var records = new ReviveRecords();
            UUID author = UUID.randomUUID();
            var expectedDeaths = new ArrayList<UUID>();
            for (int index = 0; index < 500; index++) {
                zombie.setUUID(UUID.randomUUID());
                records.remember(author, capacityFixture(zombie.getUUID(), ReviveRecords.Category.GENERAL), limits);
                var created = records.recordDeath(zombie, new CompoundTag(), limits);
                helper.assertTrue(created.size() == 1, "Could not retain general death " + index);
                expectedDeaths.add(created.getFirst().id());
            }
            var oldest = records.findDead(author, expectedDeaths.getFirst());
            helper.assertTrue(oldest != null && records.hasDeadForIdentity(oldest.identity()),
                    "The oldest general death was evicted");
            var drop = new ReviveRecords.Drop(new ReviveRecords.EntityReference(level.dimension(), UUID.randomUUID()), 1, 3);
            records.setDrops(oldest.deathId(), List.of(drop));

            var followers = seedLive(records, author, ReviveRecords.Category.FOLLOWER, 320, limits);
            var players = seedLive(records, author, ReviveRecords.Category.PLAYER, 320, limits);
            wolf.setUUID(followers.getFirst());
            player.setUUID(players.getFirst());
            expectedDeaths.add(records.recordDeath(wolf, new CompoundTag(), limits).getFirst().id());
            expectedDeaths.add(records.recordDeath(player, level, new CompoundTag(), limits, true).getFirst().id());
            UUID general = UUID.randomUUID();
            records.remember(author, capacityFixture(general, ReviveRecords.Category.GENERAL), limits);

            var loaded = reloadCompressed(records, level);
            var actualDeaths = loaded.deadFor(author).stream().map(ReviveRecords.DeadRecord::id).toList();
            helper.assertValueEqual(actualDeaths, expectedDeaths.reversed(), "Disk reload changed dead rows or recency");
            helper.assertTrue(loaded.death(oldest.deathId()).drops().equals(List.of(drop))
                            && loaded.liveFor(author).size() == 639 && loaded.liveFor(author).getFirst().identity().equals(general)
                            && loaded.live(author, general).equals(records.live(author, general)),
                    "Disk reload changed death drops, live registrations or their recency");
            helper.assertTrue(followers.subList(1, followers.size()).stream().allMatch(identity -> {
                var snapshot = loaded.live(author, identity);
                return snapshot != null && snapshot.category() == ReviveRecords.Category.FOLLOWER;
            }) && players.subList(1, players.size()).stream().allMatch(identity -> {
                var snapshot = loaded.live(author, identity);
                return snapshot != null && snapshot.category() == ReviveRecords.Category.PLAYER;
            }), "Disk reload lost a follower or player snapshot after passing the old 256-row caps");
            helper.assertTrue(loaded.forgetDead(oldest.id()) && !loaded.hasDeadForIdentity(oldest.identity())
                            && loaded.death(oldest.deathId()) == null && loaded.deadFor(author).size() == 501,
                    "Forgetting the first death left a stale identity or death index on reload");
        } finally {
            zombie.discard();
            wolf.discard();
            player.discard();
            TwohConfig.MAX_ENTITY_MARKS.set(oldMarks);
            TwohConfig.MAX_DEAD_RECORDS.set(oldDead);
            TwohConfig.MAX_FOLLOWER_SNAPSHOTS.set(oldFollowers);
            TwohConfig.MAX_PLAYER_SNAPSHOTS.set(oldPlayers);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_large_records")
    public static void largeReviveUpdatesUseCategoryIndex(GameTestHelper helper) {
        ThreadMXBean cpu = ManagementFactory.getThreadMXBean();
        helper.assertTrue(cpu.isCurrentThreadCpuTimeSupported() && cpu.isThreadCpuTimeEnabled(),
                "Large revive update coverage requires a current-thread CPU clock");
        var limits = new ReviveRecords.Limits(5_000, 5_000, 5_000, 5_000);
        var small = new ReviveRecords();
        var large = new ReviveRecords();
        UUID author = UUID.randomUUID();
        for (var category : List.of(ReviveRecords.Category.FOLLOWER, ReviveRecords.Category.PLAYER)) {
            seedLive(small, author, category, 16, limits);
            seedLive(large, author, category, 2_048, limits);
        }
        List<ReviveSnapshot> probes = List.of(
                capacityFixture(UUID.randomUUID(), ReviveRecords.Category.FOLLOWER),
                capacityFixture(UUID.randomUUID(), ReviveRecords.Category.PLAYER));
        for (int pass = 0; pass < 16; pass++) {
            updatePass(small, author, probes, limits);
            updatePass(large, author, probes, limits);
        }
        // The thread CPU clock moves in steps (15.625 ms on Windows), longer than one pass over either store, so a
        // single pass reads 0 or a whole step. Each average spans enough passes that one step of error per window
        // costs at most 5% (250 us) of the 5 ms allowance: a third on the large pass, two thirds on eight small ones.
        long step = cpuClockStep(cpu);
        int smallPasses = passesFor(8 * step, 166_666);
        int largePasses = passesFor(step, 83_333);
        long[] smallCost = averagePass(cpu, small, author, probes, limits, smallPasses);
        long[] largeCost = averagePass(cpu, large, author, probes, limits, largePasses);
        LOGGER.info("TWOH-LISTS revive index 4096 insert/remove pairs per pass, CPU clock step {} ns, 32 rows {} passes "
                        + "wall={} ns CPU={} ns, 4096 rows {} passes wall={} ns CPU={} ns",
                step, smallPasses, smallCost[0], smallCost[1], largePasses, largeCost[0], largeCost[1]);
        helper.assertTrue(largeCost[1] < smallCost[1] * 8 + 5_000_000,
                "Revive insert/remove cost grew with the stored row count: " + smallCost[1] + " ns to "
                        + largeCost[1] + " ns per pass");
        helper.succeed();
    }

    // Passes over which a window error of `error` ns averages down to at most `share` ns per pass.
    private static int passesFor(long error, long share) {
        return (int) Math.max(32, (error + share - 1) / share);
    }

    // The smallest change of the thread CPU clock: a scheduler tick on Windows, far finer elsewhere.
    private static long cpuClockStep(ThreadMXBean cpu) {
        long step = Long.MAX_VALUE;
        long last = cpu.getCurrentThreadCpuTime();
        long deadline = System.nanoTime() + 250_000_000L;
        for (int seen = 0; seen < 3 && System.nanoTime() < deadline; ) {
            long now = cpu.getCurrentThreadCpuTime();
            if (now != last) {
                step = Math.min(step, now - last);
                last = now;
                seen++;
            }
        }
        return step == Long.MAX_VALUE ? 15_625_000L : step;
    }

    private static long[] averagePass(ThreadMXBean cpu, ReviveRecords records, UUID author,
            List<ReviveSnapshot> probes, ReviveRecords.Limits limits, int passes) {
        long wall = System.nanoTime();
        long start = cpu.getCurrentThreadCpuTime();
        for (int pass = 0; pass < passes; pass++) {
            updatePass(records, author, probes, limits);
        }
        long used = cpu.getCurrentThreadCpuTime() - start;
        return new long[] {(System.nanoTime() - wall) / passes, used / passes};
    }

    private static void updatePass(ReviveRecords records, UUID author, List<ReviveSnapshot> probes,
            ReviveRecords.Limits limits) {
        for (int i = 0; i < 2_048; i++) {
            for (var probe : probes) {
                if (!records.remember(author, probe, limits)) {
                    throw new AssertionError("The capacity probe was evicted below its limit");
                }
                records.forgetLiveSnapshot(author, probe.identity());
            }
        }
    }

    private static List<UUID> seedLive(ReviveRecords records, UUID author, ReviveRecords.Category category,
            int count, ReviveRecords.Limits limits) {
        var identities = new ArrayList<UUID>(count);
        for (int i = 0; i < count; i++) {
            UUID identity = UUID.randomUUID();
            records.remember(author, capacityFixture(identity, category), limits);
            identities.add(identity);
        }
        return identities;
    }

    private static ReviveRecords reloadCompressed(ReviveRecords records, ServerLevel level) throws IOException {
        // The GameTest runner owns scratch files in its working directory.
        var directory = Files.createTempDirectory(Path.of("."), "twoh-revive-");
        var file = directory.resolve(ReviveRecords.DATA_NAME + ".dat");
        var registries = level.registryAccess();
        var storage = new DimensionDataStorage(directory.toFile(), DataFixers.getDataFixer(), registries);
        storage.set(ReviveRecords.DATA_NAME, records);
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        LOGGER.info("Large revive SavedData: 502 deaths, 639 live registrations, {} compressed bytes",
                Files.size(file));
        var freshStorage = new DimensionDataStorage(directory.toFile(), DataFixers.getDataFixer(), registries);
        return Objects.requireNonNull(freshStorage.get(ReviveRecords.FACTORY, ReviveRecords.DATA_NAME));
    }

    @GameTest(template = "empty")
    public static void reviveDeathOverlayClearsAbsentPathsAndKeepsOnlyScrubbedState(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var pig = Objects.requireNonNull(EntityType.PIG.create(level));
        UUID author = UUID.randomUUID();
        ResourceLocation pigType = BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.PIG);
        var rules = new ReviveSnapshot.Rules(Map.of(pigType, "NeoForgeData.testOwner"), Set.of("Offers"),
                List.of("NeoForgeData.deathData", "NeoForgeData.released"));
        pig.getPersistentData().putString("testOwner", author.toString());
        pig.getPersistentData().putString("released", "value at contact");
        ReviveSnapshot mark = Objects.requireNonNull(
                ReviveSnapshot.capture(author, pig, rules, ReviveSnapshot.DEFAULT_MAX_BYTES));
        helper.assertTrue(mark.category() == ReviveRecords.Category.FOLLOWER, "NBT owner path did not classify a follower");
        pig.getPersistentData().putUUID("testOwner", author);
        helper.assertTrue(Objects.requireNonNull(ReviveSnapshot.capture(author, pig, rules, ReviveSnapshot.DEFAULT_MAX_BYTES))
                .category() == ReviveRecords.Category.FOLLOWER, "An owner stored as a UUID array was not recognized");
        pig.getPersistentData().remove("released");
        CompoundTag deathData = new CompoundTag();
        deathData.putString("State", "value at death");
        deathData.put("Item", new ItemStack(Items.DIAMOND).save(level.registryAccess()));
        pig.getPersistentData().put("deathData", deathData);
        CompoundTag prepared = mark.mobTag(ReviveSnapshot.captureDeathOverlay(pig, rules)).getCompound("NeoForgeData");
        helper.assertTrue(!prepared.contains("released") && !prepared.getCompound("deathData").contains("Item")
                && prepared.getCompound("deathData").getString("State").equals("value at death"),
                "A removed path or a death-overlay item returned with the entity");
        pig.discard();
        helper.succeed();
    }

    private static ReviveSnapshot capture(UUID author, LivingEntity entity) {
        return Objects.requireNonNull(ReviveSnapshot.capture(author, entity, RULES, ReviveSnapshot.DEFAULT_MAX_BYTES));
    }

    private static ReviveRecords reload(ReviveRecords records, ServerLevel level) {
        var registries = level.registryAccess();
        return ReviveRecords.load(records.save(new CompoundTag(), registries), registries);
    }

    private static ReviveSnapshot capacityFixture(UUID identity, ReviveRecords.Category category) {
        EntityType<?> type = category == ReviveRecords.Category.PLAYER ? EntityType.PLAYER : EntityType.WOLF;
        return new ReviveSnapshot(identity, BuiltInRegistries.ENTITY_TYPE.getKey(type), Component.literal("Capacity fixture"),
                category, 20, 0, 0, 0, new CompoundTag());
    }
}
