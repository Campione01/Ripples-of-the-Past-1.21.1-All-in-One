package rotp.addons.twoh;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.commons.io.FileUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmGround;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/** Whoever was erased or changed in the Dark Dimension comes back where he had entered it from, once it has closed. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmWayOutGameTests {
    private static final String BATCH = "twoh_realm_way_out";
    /** An arena closes for good once all of its chunks have loaded, and this server does not wait for them. */
    private static final int ARENA_CLOSED = 20_000;

    private TwohRealmWayOutGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void anErasedPlayerComesBackWhereHeEntered(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        scene.enter();
        scene.erase(scene.victim());
        scene.close();
        scene.assertAt(scene.victim(), scene.home, "the closing realm must let the erased player out");
        helper.assertTrue(scene.victim().isSpectator(), "The closing realm must not undo the erasure");
        scene.victim().setPos(scene.home.add(0, 3, 0));
        scene.undoErasure();
        scene.assertFree(scene.home);
        helper.runAfterDelay(40, () -> {
            scene.assertFree(scene.home);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void anErasedPlayerWhoWasAwayComesBackWhereHeEntered(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        scene.enter();
        scene.erase(scene.victim());
        scene.victim.logout();
        scene.close();
        helper.assertValueEqual(DisplacedPlayers.rows(scene.author()).getFirst().dimension(), helper.getLevel().dimension().location(),
                "The list must name the place he will come back to");
        scene.undoErasure();
        scene.victim.login();
        helper.runAfterDelay(40, () -> {
            scene.assertFree(scene.home);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void anErasedCreatureComesBackOutsideTheClosedRealm(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var pulled = scene.pig(helper.getLevel(), scene.home.add(1, 0, 0));
        scene.enter();
        var guest = scene.admit(pulled, 2);
        var born = scene.pig(scene.heaven, scene.author().position().add(-2, 0, 0));
        scene.erase(guest);
        scene.erase(born);
        scene.close();
        scene.undoErasure();
        scene.undoErasure();
        scene.assertAt(scene.loaded(guest.getUUID()), scene.home.add(1, 0, 0), "a pulled creature must come back where it came from");
        scene.assertAt(scene.loaded(born.getUUID()), scene.entrance, "a creature born in the realm must come back at its way out");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = ARENA_CLOSED)
    public static void aThingLeftInAClosedRealmComesOut(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var first = scene.pig(helper.getLevel(), scene.home.add(1, 0, 0));
        var second = scene.pig(helper.getLevel(), scene.home.add(-1, 0, 0));
        scene.enter();
        var early = scene.admit(first, 2);
        var late = scene.admit(second, -2);
        var undoneAtOnce = scene.convert(early, EntityType.BOAT);
        var kept = scene.convert(late, EntityType.BOAT);
        scene.close();
        var landing = ConversionService.landing(scene.server, undoneAtOnce).orElse(null);
        helper.assertTrue(landing != null && landing.level() == helper.getLevel()
                        && landing.position().distanceTo(scene.home.add(1, 0, 0)) < 1,
                "The preview must show the place outside the closed realm: " + landing);
        helper.assertTrue(ConversionService.restore(scene.author(), undoneAtOnce, () -> true).success(),
                "The boat could not be undone right after the realm closed");
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> scene.assertAt(scene.loaded(early.getUUID()), scene.home.add(1, 0, 0),
                        "undoing the boat must bring its creature home"))
                .thenWaitUntil(() -> {
                    var record = scene.record(kept);
                    helper.assertTrue(record != null && record.site().dimension() == helper.getLevel().dimension()
                            && scene.loaded(record.site().entity()) != null, scene.stayed("boat", record));
                })
                .thenExecute(() -> {
                    scene.assertAt(scene.loaded(scene.record(kept).site().entity()), scene.home.add(-1, 0, 0),
                            "the boat must come out where its creature entered from");
                    helper.assertTrue(ConversionService.restore(scene.author(), kept, () -> true).success(),
                            "The boat could not be undone after it came out");
                    scene.assertAt(scene.loaded(late.getUUID()), scene.home.add(-1, 0, 0), "its creature must stand there again");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = ARENA_CLOSED)
    public static void aPlayerWhoIsABlockIsNotLeftInAClosedRealm(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        scene.enter();
        var block = scene.convert(scene.victim(), new ConversionResult(ConversionResult.Kind.BLOCK,
                ResourceLocation.withDefaultNamespace("chest")));
        var inside = BlockPos.containing(scene.record(block).site().position());
        ((Container) scene.heaven.getBlockEntity(inside)).setItem(3, new ItemStack(Items.DIAMOND, 7));
        scene.close();
        helper.startSequence()
                .thenWaitUntil(() -> {
                    scene.victim.tick();
                    var record = scene.record(block);
                    helper.assertTrue(record != null && record.site().dimension() == helper.getLevel().dimension()
                                    && scene.victim().level() == helper.getLevel(), scene.stayed("block", record));
                })
                .thenExecute(() -> {
                    var cell = BlockPos.containing(scene.record(block).site().position());
                    helper.assertTrue(helper.getLevel().getBlockState(cell).is(Blocks.CHEST)
                                    && cell.getCenter().distanceTo(scene.home) < 4,
                            "The block must stand where its player entered from: " + cell);
                    int out = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(scene.entrance, scene.home).inflate(8)).stream()
                            .map(ItemEntity::getItem).filter(stack -> stack.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum();
                    helper.assertTrue(out == 7, "What was put into the chest must come out of the realm, not " + out + " of 7");
                    helper.assertTrue(PlayerVessels.isBound(scene.victim()) && scene.victim().isAlive(),
                            "The player must live on as the block");
                    helper.assertTrue(ConversionService.restore(scene.author(), block, () -> true).success(),
                            "The block could not be undone after it came out");
                    scene.assertFree(scene.home);
                    helper.assertTrue(helper.getLevel().getBlockState(cell).isAir(), "The undo left the block behind");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_ground", timeoutTicks = ARENA_CLOSED)
    public static void theGroundOfAClosedArenaLeavesTheSave(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var closed = scene.enterApart();
        scene.furnish(closed);
        scene.server.saveEverything(true, true, true);
        scene.close();
        helper.startSequence()
                .thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(scene.heaven, () -> helper.assertTrue(
                        RealmService.isSpent(scene.heaven, closed), "The first arena has not closed for good")))
                .thenExecute(() -> {
                    var open = scene.enterApart();
                    scene.furnish(open);
                    scene.server.saveEverything(true, true, true);
                    try {
                        var world = Files.createTempDirectory(Path.of("."), "twoh-ground-");
                        try {
                            assertOnlyClosedGroundGoes(scene, world, closed, open);
                        } finally {
                            FileUtils.deleteDirectory(world.toFile());
                        }
                    } catch (IOException failure) {
                        throw new UncheckedIOException(failure);
                    }
                    scene.close();
                })
                .thenSucceed();
    }

    /** On a copy of what the server has just saved: what its next start would do. */
    private static void assertOnlyClosedGroundGoes(Scene scene, Path world, Vec3 closed, Vec3 open) throws IOException {
        var helper = scene.helper;
        var realm = DimensionType.getStorageFolder(TwohRealm.DIMENSION, world);
        var saved = Files.createDirectory(world.resolve("data")).resolve(RealmRecovery.DATA_NAME + ".dat");
        Files.copy(scene.server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(saved.getFileName()), saved);
        var going = scene.copyGround(realm, closed);
        var staying = scene.copyGround(realm, open);
        staying.add(Files.write(realm.resolve("region").resolve("r.4001.4001.mca"), new byte[] {1}));
        staying.add(Files.write(realm.resolve("region").resolve(going.getFirst().getFileName() + ".bak"), new byte[] {2}));
        var before = new HashMap<Path, byte[]>();
        long bytes = 0;
        for (Path file : going) {
            before.put(file, Files.readAllBytes(file));
            bytes += Files.size(file);
        }
        for (Path file : staying) before.put(file, Files.readAllBytes(file));

        byte[] whole = Files.readAllBytes(saved);
        var file = NbtIo.readCompressed(saved, NbtAccounter.unlimitedHeap());
        Files.write(saved, Arrays.copyOf(whole, whole.length / 2));
        helper.assertValueEqual(RealmGround.clear(world, saved, realm).files(), 0, "Files gone although the saved file is cut off");
        var data = file.getCompound("data");
        data.getList("arenas", Tag.TAG_COMPOUND).getCompound(0).remove("centre");
        NbtIo.writeCompressed(file, saved);
        helper.assertValueEqual(RealmGround.clear(world, saved, realm).files(), 0, "Files gone although an arena cannot be read");
        var registries = scene.server.registryAccess();
        file.put("data", RealmRecovery.load(data, registries).save(new CompoundTag(), registries));
        NbtIo.writeCompressed(file, saved);
        helper.assertValueEqual(RealmGround.clear(world, saved, realm).files(), 0, "Files gone at the start after that one");
        Files.write(saved, whole);
        helper.assertValueEqual(RealmGround.clear(realm.resolve("poi"), saved, realm).files(), 0, "Files gone outside the world");
        assertKept(helper, before.keySet(), before);

        var cleared = RealmGround.clear(world, saved, realm);
        var opened = RealmRecovery.load(NbtIo.readCompressed(saved, NbtAccounter.unlimitedHeap()).getCompound("data"), registries);
        RealmGround.keepFor(opened);
        helper.assertFalse(opened.save(new CompoundTag(), registries).contains("ground_kept"), "Ground is kept without any doubt");
        assertKept(helper, staying, before);
        for (Path gone : going) helper.assertTrue(Files.notExists(gone), "The closed arena still has " + gone);
        helper.assertTrue(cleared.files() == going.size() && cleared.bytes() == bytes,
                "Not what went: " + cleared + ", wanted " + going.size() + " files, " + bytes + " bytes");

        // As if the server had died before the file knew the open arena. The place before it is used and shares files with it.
        Files.write(saved, whole);
        file = NbtIo.readCompressed(saved, NbtAccounter.unlimitedHeap());
        data = file.getCompound("data");
        data.putLong("next_arena_slot", data.getLong("next_arena_slot") - 1);
        helper.assertTrue(data.getList("arenas", Tag.TAG_COMPOUND).removeIf(row -> open.equals(
                Vec3.CODEC.parse(NbtOps.INSTANCE, ((CompoundTag) row).get("centre")).getOrThrow())), "The open arena is not in the file");
        NbtIo.writeCompressed(file, saved);
        helper.assertValueEqual(RealmGround.clear(world, saved, realm).files(), 0, "Files gone of an arena the file does not know yet");
        assertKept(helper, staying, before);

        // An older file: the arena lies beyond the place that the game would give out next.
        data.putLong("next_arena_slot", data.getLong("next_arena_slot") - 1);
        NbtIo.writeCompressed(file, saved);
        assertStaysForGood(scene, world, saved, realm, data);
        assertKept(helper, staying, before);
        Files.delete(saved);
        assertStaysForGood(scene, world, saved, realm, data);
        assertKept(helper, staying, before);
    }

    /** {@code data} has no mark yet and stands for what the server opens after the clearing. */
    private static void assertStaysForGood(Scene scene, Path world, Path saved, Path realm, CompoundTag data) {
        scene.helper.assertValueEqual(RealmGround.clear(world, saved, realm).files(), 0, "Files gone although the arenas are not all known");
        var registries = scene.server.registryAccess();
        var opened = RealmRecovery.load(data, registries);
        RealmGround.keepFor(opened);
        scene.helper.assertTrue(!data.contains("ground_kept") && opened.save(new CompoundTag(), registries).getBoolean("ground_kept"),
                "The next start would clear the ground of the arenas that were forgotten");
    }

    private static void assertKept(GameTestHelper helper, Collection<Path> files, Map<Path, byte[]> before) throws IOException {
        for (Path file : files) {
            helper.assertTrue(Files.exists(file) && Arrays.equals(Files.readAllBytes(file), before.get(file)), "Not as it was: " + file);
        }
    }

    /** An author and a player who both enter the realm from this test's own room. */
    private static final class Scene {
        private final GameTestHelper helper;
        private final MinecraftServer server;
        private final ServerLevel heaven;
        private final TwohOnlinePlayer author;
        private final TwohOnlinePlayer victim;
        private final Vec3 entrance;
        private final Vec3 home;

        Scene(GameTestHelper helper) throws IOException {
            this.helper = helper;
            server = helper.getLevel().getServer();
            heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
            author = new TwohOnlinePlayer(helper, new BlockPos(1, 2, 1));
            victim = new TwohOnlinePlayer(helper, new BlockPos(4, 2, 4));
            for (int x = 1; x <= 6; x++) helper.setBlock(new BlockPos(x, 1, 4), Blocks.STONE);
            entrance = author().position();
            home = victim().position();
            var stand = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(author());
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                            && stand.summon(author(), power) && TwohSoulEnergy.grantAscension(author()),
                    "Could not summon TWOH and complete Ascension");
            if (TwohCorpseLimits.restrictionsEnabled()) TwohMaterialAreaRuntimeGameTests.giveFullCorpse(author());
        }

        ServerPlayer author() {
            return author.player();
        }

        ServerPlayer victim() {
            return victim.player();
        }

        Pig pig(ServerLevel level, Vec3 at) {
            var pig = EntityType.PIG.create(level);
            pig.removeFreeWill();
            pig.setNoGravity(true);
            pig.moveTo(at.x, at.y, at.z, 0, 0);
            TwohTestIsolation.of(helper).guard(pig);
            helper.assertTrue(level.addFreshEntity(pig), "Could not spawn a pig in " + level.dimension().location());
            return pig;
        }

        void enter() {
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(author(), victim()), 60)
                            && author().level() == heaven && victim().level() == heaven,
                    "The realm did not open for the author and his guest");
        }

        /**
         * Into an arena that shares no file with the one before it.
         *
         * @return its centre
         */
        Vec3 enterApart() {
            for (int i = 0; i < 2; i++) RealmRecovery.get(server).allocateArenaSlot();
            enter();
            return RealmService.ownArena(author()).orElseThrow().centre();
        }

        /** Something for each of the three folders of a level. */
        void furnish(Vec3 centre) {
            helper.assertTrue(heaven.setBlockAndUpdate(BlockPos.containing(centre).offset(3, 2, 0), Blocks.BELL.defaultBlockState()),
                    "Could not set a bell in the realm");
            pig(heaven, centre.add(-3, 2, 0));
        }

        /** @return the copies of all files that hold ground of the arena here, with one of a chunk that is too large for its region */
        List<Path> copyGround(Path realm, Vec3 centre) throws IOException {
            var middle = new ChunkPos(BlockPos.containing(centre));
            var fixture = server.getWorldPath(LevelResource.ROOT).resolve("twoh-realm-fixture").resolve("heaven");
            var copies = new ArrayList<Path>();
            for (String storage : List.of("region", "entities", "poi")) {
                var from = DimensionType.getStorageFolder(TwohRealm.DIMENSION, fixture).resolve(storage);
                var to = Files.createDirectories(realm.resolve(storage));
                int found = copies.size();
                for (int x = middle.getRegionX() - 2; x <= middle.getRegionX() + 1; x++) {
                    for (int z = middle.getRegionZ() - 2; z <= middle.getRegionZ() + 1; z++) {
                        String name = "r." + x + "." + z + ".mca";
                        if (Files.exists(from.resolve(name))) copies.add(Files.copy(from.resolve(name), to.resolve(name)));
                    }
                }
                helper.assertTrue(copies.size() > found, "Nothing was saved in " + from);
            }
            copies.add(Files.write(realm.resolve("region").resolve("c." + middle.x + "." + middle.z + ".mcc"), new byte[] {3}));
            return copies;
        }

        LivingEntity admit(LivingEntity target, int aside) {
            var arrived = RealmService.admitSummonedTrace(author(), target, author().position().add(aside, 0, 2));
            helper.assertTrue(arrived instanceof LivingEntity && arrived.level() == heaven, "The realm did not take the creature in");
            return (LivingEntity) arrived;
        }

        void erase(LivingEntity target) {
            helper.assertTrue(DisplacedPlayers.erase(author(), target, 100), "Could not erase " + target);
        }

        UUID convert(LivingEntity target, EntityType<?> type) {
            return convert(target, new ConversionResult(ConversionResult.Kind.OBJECT, EntityType.getKey(type)));
        }

        UUID convert(LivingEntity target, ConversionResult result) {
            var outcome = ConversionService.convert(author(), target, result, 100, null, () -> true);
            helper.assertTrue(outcome.success(), "Could not turn the being into " + result + ": " + outcome.code());
            return outcome.recordId();
        }

        RecordView record(UUID id) {
            return ConversionService.record(server, id).orElse(null);
        }

        void close() {
            helper.assertTrue(RealmService.back(author()) && author().level() == helper.getLevel(), "The realm did not close");
        }

        String stayed(String thing, RecordView record) {
            return "The " + thing + " stayed in the realm, which has "
                    + (record != null && RealmService.isSpent(heaven, record.site().position()) ? "" : "not yet ") + "closed: " + record;
        }

        /** Through the first erased row of the page, as its author does it. */
        void undoErasure() {
            helper.assertTrue(new TwohOverwriteRuntime().openPage(author()), "The page did not open");
            var state = TwohOverwriteRuntime.state(author());
            var page = state.session.open(author(), state);
            var row = page.marks().stream().filter(mark -> mark.kind().equals("ERASED")).findFirst().orElse(null);
            helper.assertTrue(row != null, "The page does not show the erased being");
            var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR, 0, "", "", false, null);
            TwohOverwriteWrites.arm(author(), new OverwriteClientPayloads.Arm(page.nonce(),
                    new TargetRef(TargetKind.MARK, row.row()), order.wire(-1), -1));
        }

        Entity loaded(UUID id) {
            return helper.getLevel().getEntity(id);
        }

        void assertAt(Entity entity, Vec3 place, String what) {
            helper.assertTrue(entity != null && entity.level() == helper.getLevel() && entity.position().distanceTo(place) < 2.5,
                    what + ": " + entity + ", wanted " + place);
        }

        void assertFree(Vec3 place) {
            var player = victim();
            assertAt(player, place, "the player must come back where he entered the realm from");
            helper.assertTrue(player.isAlive() && !player.isSpectator() && !PlayerVessels.isBound(player),
                    "The player must have his own mode and body again");
            helper.assertTrue(RealmRecovery.get(server).returnFor(player).isEmpty(), "His old way out of the realm must be used up");
        }
    }
}
