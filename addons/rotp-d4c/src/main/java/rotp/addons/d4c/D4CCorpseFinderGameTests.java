package rotp.addons.d4c;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.api.world.FinishedChunks;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

/**
 * The Corpse Finder (R773 corpse A3): the Palm stands on the real ground, the chest is filled from the saved finder data
 * after a stop, a target whose part left the chest is dropped at the next use, and deserts are the c:is_desert biomes.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseFinderGameTests {
    // far from the test grid: the Palm is 46 x 26 x 47 blocks
    private static final int FAR = 6_000;

    private D4CCorpseFinderGameTests() {}

    static void request(ServerPlayer player) {
        var codec = NetworkRegistry.getCodec(D4CAddon.id("corpse_finder_request"),
                ConnectionProtocol.PLAY, PacketFlow.SERVERBOUND);
        if (codec == null) {
            throw new AssertionError("Missing serverbound Corpse Finder request");
        }
        var data = new RegistryFriendlyByteBuf(Unpooled.EMPTY_BUFFER, player.registryAccess());
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(codec.decode(data)));
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_finder_no_stand")
    public static void finderWithoutStandGetsTargetAndCooldown(GameTestHelper helper) {
        checkPartHolder(helper, false);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_finder_other_stand")
    public static void finderWithAnotherStandGetsTarget(GameTestHelper helper) {
        checkPartHolder(helper, true);
    }

    private static void checkPartHolder(GameTestHelper helper, boolean otherStand) {
        try (var recording = new D4CRecordingServerPlayer(helper, "d4c-finder-key",
                helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)))) {
            var player = recording.player;
            var power = PowerClass.STAND.attachGet(player);
            if (otherStand) {
                power.setStand(ModStands.STAR_PLATINUM.get());
            }
            helper.assertTrue(power.hasPower() == otherStand, "wrong Stand fixture");
            player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
            requestInDesert(player);
            BlockPos target = D4CCorpseFinderService.targetPos(player);
            helper.assertTrue(target != null && D4CCorpseFinderService.currentTarget(player)
                    == D4CAddon.SAINT_CORPSE_LEFT_ARM.get(), "no left arm target for a part holder");
            if (!otherStand) {
                recording.clear();
                request(player);
                helper.assertTrue(target.equals(D4CCorpseFinderService.targetPos(player))
                        && received(recording, "message.rotp_d4c.corpse_finder_cooldown"), "cooldown bypassed");
            }
            D4CCorpseFinderService.resetFinder(player);
            player.getInventory().setItem(1, new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_ARM.get()));
            requestInDesert(player);
            helper.assertTrue(D4CCorpseFinderService.currentTarget(player) == null,
                    "a player with the left arm was sent to another part in a Palm");
        }
        helper.succeed();
    }

    // The test server's flat plains have no desert. Substitute the biome only for the synchronous request.
    private static void requestInDesert(ServerPlayer player) {
        var level = player.serverLevel();
        var generator = level.getChunkSource().getGenerator();
        var original = generator.getBiomeSource();
        var desert = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.DESERT);
        try {
            var source = ChunkGenerator.class.getDeclaredField("biomeSource");
            source.setAccessible(true);
            source.set(generator, new FixedBiomeSource(desert));
            try {
                request(player);
            }
            finally {
                source.set(generator, original);
            }
        }
        catch (ReflectiveOperationException error) {
            throw new AssertionError("Cannot set up a flat desert", error);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_finder_no_part")
    public static void finderRejectsEmptyInventory(GameTestHelper helper) {
        try (var recording = new D4CRecordingServerPlayer(helper, "d4c-finder-none",
                helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)))) {
            request(recording.player);
            helper.assertTrue(D4CCorpseFinderService.targetPos(recording.player) == null
                    && received(recording, "message.rotp_d4c.corpse_finder.need_part_first"),
                    "expected the need-a-part message and no target");
        }
        helper.succeed();
    }

    static boolean received(D4CRecordingServerPlayer recording, String key) {
        return recording.packets(ClientboundSystemChatPacket.class).stream().anyMatch(packet ->
                packet.content().getContents() instanceof TranslatableContents text && key.equals(text.getKey()));
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "d4c_corpse_finder_flow")
    public static void theFinderPlacesFillsAfterAStopAndLetsALostPartGo(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-finder", new Vec3(1.5D, 2.0D, 1.5D));
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        // asked 150 blocks up, still within the 200-block reach: the Palm must come down to the ground
        int asked = (int) player.getY() + 150;
        BlockPos target = new BlockPos(base.getX() + FAR, asked, base.getZ() + FAR);
        player.moveTo(target.getX() + 10.5D, player.getY(), target.getZ() + 10.5D);
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
        var arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        D4CCorpseFinderService.setTarget(player, arm, target);
        helper.assertTrue(!D4CCorpseFinderService.footprintLoaded(helper.getLevel(), target),
                "Setup: the Palm's ground far from the tests was already loaded");
        D4CCorpseFinderService.checkTarget(player);
        helper.assertTrue(!D4CCorpseFinderService.palmPlaced(player),
                "the finder built the Palm on ground that was not loaded");
        helper.assertTrue(!D4CCorpseFinderService.footprintLoaded(helper.getLevel(), target),
                "the finder loaded the Palm's ground");
        forceFootprint(helper, target, true);
        int surface = helper.getLevel().getHeight(Heightmap.Types.WORLD_SURFACE, target.getX(), target.getZ());
        D4CCorpseFinderService.checkTarget(player);
        helper.assertTrue(D4CCorpseFinderService.palmPlaced(player), "the Palm was not placed within range");
        int palmY = player.getPersistentData().getCompound(D4CCorpseFinderService.FINDER_TAG).getInt("TargetPosY");
        helper.assertTrue(palmY == surface,
                "the Palm was not placed on the ground: at y " + palmY + ", ground before it " + surface);
        // a server stop: nothing scheduled survives it
        D4CCorpseFinderService.clearRuntimeState();
        helper.runAfterDelay(61, () -> {
            D4CCorpseFinderService.checkTarget(player);
            BlockPos chestPos = D4CCorpseFinderService.filledChest(player);
            helper.assertTrue(chestPos != null
                            && helper.getLevel().getBlockEntity(chestPos) instanceof TrappedChestBlockEntity chest
                            && holds(chest, arm),
                    "the saved fill did not put the left arm into the Palm's chest after the stop: " + chestPos);
            TrappedChestBlockEntity chest = (TrappedChestBlockEntity) helper.getLevel().getBlockEntity(chestPos);
            D4CCorpseFinderService.requestGuidance(player);
            helper.assertTrue(D4CCorpseFinderService.currentTarget(player) == arm,
                    "the target was dropped while its part still lay in the chest");
            chest.clearContent();
            D4CCorpseFinderService.clearCooldown(player);
            D4CCorpseFinderService.requestGuidance(player);
            helper.assertTrue(D4CCorpseFinderService.currentTarget(player) != arm
                            || !D4CCorpseFinderService.palmPlaced(player),
                    "the finder stayed on a left arm that had left its chest");
            forceFootprint(helper, target, false);
            player.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_finder_deserts")
    public static void theFinderTakesDesertsFromTheCommonTag(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        helper.assertTrue(D4CCorpseFinderService.isDesert(biomes.getHolderOrThrow(Biomes.DESERT)),
                "minecraft:desert is no desert to the finder");
        helper.assertTrue(!D4CCorpseFinderService.isDesert(biomes.getHolderOrThrow(Biomes.PLAINS)),
                "minecraft:plains is a desert to the finder");
        biomes.holders().forEach(biome -> helper.assertTrue(
                D4CCorpseFinderService.isDesert(biome) == biome.is(Tags.Biomes.IS_DESERT),
                "the finder disagrees with c:is_desert on " + biome.key().location()));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_finder_unfinished")
    public static void aTargetOnLandThatIsStillBeingMadeIsKeptAndNotWaitedFor(GameTestHelper helper) {
        var level = helper.getLevel();
        for (boolean chestKnown : new boolean[] {true, false}) {
            BlockPos far = new BlockPos(chestKnown ? 3_000_008 : 3_100_008, 64, 3_000_008);
            var chunk = new ChunkPos(far);
            var player = D4CCorpseTestPlayers.silent(helper, "d4c-unfinished", new Vec3(1.5D, 2.0D, 1.5D));
            player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
            // Not setChunkForced, which waits for the finished chunk itself.
            level.getChunkSource().addRegionTicket(TicketType.FORCED, chunk, 0, chunk);
            try {
                // The first step of a chunk alone, which also lets the ticket take effect.
                level.getChunk(chunk.x, chunk.z, ChunkStatus.EMPTY, true);
                helper.assertTrue(level.isLoaded(far) && !FinishedChunks.isReady(level, far),
                        "setup: the land has no ticket, or is finished already");
                D4CCorpseFinderService.setTarget(player, D4CAddon.SAINT_CORPSE_LEFT_ARM.get(), far);
                var saved = player.getPersistentData().getCompound(D4CCorpseFinderService.FINDER_TAG);
                saved.putBoolean("ChestGenerated", true);
                saved.putBoolean("ChestFilled", true);
                if (chestKnown) {
                    saved.putInt("ChestPosX", far.getX());
                    saved.putInt("ChestPosY", far.getY());
                    saved.putInt("ChestPosZ", far.getZ());
                }
                player.getPersistentData().put(D4CCorpseFinderService.FINDER_TAG, saved);
                request(player);
                helper.assertTrue(!FinishedChunks.isReady(level, far), "the finder waited until the land was made");
                helper.assertTrue(far.equals(D4CCorpseFinderService.targetPos(player)), "the target was given up unseen");
            }
            finally {
                level.getChunkSource().removeRegionTicket(TicketType.FORCED, chunk, 0, chunk);
                player.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_finder_old_palm")
    public static void oldPalmsKeepIssuedPartsButCannotFillANewHeart(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "OldPalm", new Vec3(1.5D, 2.0D, 1.5D));
            var heart = D4CAddon.SAINT_CORPSE_HEART.get();
            var pos = helper.absolutePos(new BlockPos(2, 2, 2));
            helper.assertTrue(registry.reserve(player, heart), "old Palm could not reserve a heart");
            D4CCorpseFinderService.setTarget(player, heart, pos);
            var saved = player.getPersistentData().getCompound(D4CCorpseFinderService.FINDER_TAG);
            saved.putBoolean("ChestGenerated", true);
            saved.putBoolean("ChestFilled", false);
            D4CCorpseFinderService.checkTarget(player);
            helper.assertTrue(D4CCorpseFinderService.currentTarget(player) == null && registry.instances(heart).isEmpty(),
                    "an unfilled old Palm kept the heart from the pyramid");

            helper.setBlock(new BlockPos(2, 2, 2), net.minecraft.world.level.block.Blocks.TRAPPED_CHEST);
            var chest = (TrappedChestBlockEntity) helper.getLevel().getBlockEntity(pos);
            helper.assertTrue(registry.reserve(player, heart), "old Palm could not restore its heart reservation");
            var stack = registry.issueReserved(player, heart, helper.getLevel(), pos);
            try {
                chest.setItem(0, stack);
                saved.putBoolean("ChestFilled", true);
                saved.putInt("ChestPosX", pos.getX());
                saved.putInt("ChestPosY", pos.getY());
                saved.putInt("ChestPosZ", pos.getZ());
                player.getPersistentData().put(D4CCorpseFinderService.FINDER_TAG, saved);
                D4CCorpseFinderService.checkTarget(player);
                helper.assertTrue(D4CCorpseFinderService.currentTarget(player) == heart
                                && chest.getItem(0).is(heart) && registry.activeStack(chest.getItem(0)),
                        "an already filled old Palm lost its heart");
            }
            finally {
                chest.clearContent();
                helper.setBlock(new BlockPos(2, 2, 2), net.minecraft.world.level.block.Blocks.AIR);
            }
        });
        helper.succeed();
    }

    // with uniqueness on: the reserved part goes into the chest as the real one, and nobody else can take it meanwhile
    @GameTest(template = "empty", timeoutTicks = 200, batch = "d4c_corpse_finder_reserved")
    public static void theFinderIssuesItsReservedPart(GameTestHelper helper) {
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        registry.resetForTest();
        D4CCorpseRegistry.setTestEnforcement(true);
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-finder-reserve", new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer other = D4CCorpseTestPlayers.silent(helper, "d4c-finder-other", new Vec3(3.5D, 2.0D, 1.5D));
        BlockPos target = farTarget(helper, player, FAR + 300);
        var arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        helper.assertTrue(registry.reserve(player, arm) && !registry.reserve(other, arm),
                "the reserved left arm could be reserved twice");
        D4CCorpseFinderService.setTarget(player, arm, target);
        forceFootprint(helper, target, true);
        D4CCorpseFinderService.checkTarget(player);
        helper.runAfterDelay(61, () -> {
            try {
                D4CCorpseFinderService.checkTarget(player);
                BlockPos chestPos = D4CCorpseFinderService.filledChest(player);
                ItemStack stack = chestPos != null
                        && helper.getLevel().getBlockEntity(chestPos) instanceof TrappedChestBlockEntity chest
                        ? first(chest, arm) : ItemStack.EMPTY;
                helper.assertTrue(stack.is(arm) && stack.has(D4CSaintCorpse.TOKEN.get())
                                && stack.get(D4CSaintCorpse.TOKEN.get()).equals(registry.entry(arm).token())
                                && registry.entry(arm).state() == D4CCorpseRegistry.State.STACK,
                        "the chest did not get the registry's real left arm: " + stack);
                helper.assertTrue(D4CCorpseAttractionGameTests.roll(helper, D4CAddon.id("chests/devil_palm"),
                                other, 0.0D).isEmpty() && registry.unassigned(helper.getLevel().getGameTime()).size()
                                        == D4CSaintCorpse.parts().size() - 1,
                        "a natural Palm issued another part after the Finder placed the left arm");
            }
            finally {
                forceFootprint(helper, target, false);
                D4CCorpseRegistry.setTestEnforcement(false);
                registry.resetForTest();
                player.discard();
                other.discard();
            }
            helper.succeed();
        });
    }

    // a reservation lost before the fill (death, reset, lapse) fills nothing, and the next use lets the target go
    @GameTest(template = "empty", timeoutTicks = 200, batch = "d4c_corpse_finder_reservation_lost")
    public static void aLostReservationFillsNothingAndIsDropped(GameTestHelper helper) {
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        registry.resetForTest();
        D4CCorpseRegistry.setTestEnforcement(true);
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-finder-lost", new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer other = D4CCorpseTestPlayers.silent(helper, "d4c-finder-taker", new Vec3(3.5D, 2.0D, 1.5D));
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
        BlockPos target = farTarget(helper, player, FAR + 600);
        var arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        registry.reserve(player, arm);
        D4CCorpseFinderService.setTarget(player, arm, target);
        forceFootprint(helper, target, true);
        D4CCorpseFinderService.checkTarget(player);
        registry.dropReservations(player.getUUID());
        helper.assertTrue(registry.reserve(other, arm),
                "Setup: the dropped reservation was not free for another");
        helper.runAfterDelay(61, () -> {
            try {
                D4CCorpseFinderService.checkTarget(player);
                helper.assertTrue(D4CCorpseFinderService.filledChest(player) == null,
                        "a left arm no longer reserved for him was put into his Palm");
                D4CCorpseFinderService.clearCooldown(player);
                D4CCorpseFinderService.requestGuidance(player);
                helper.assertTrue(D4CCorpseFinderService.currentTarget(player) == null,
                        "the finder replaced a left arm that is someone else's now");
            }
            finally {
                forceFootprint(helper, target, false);
                D4CCorpseRegistry.setTestEnforcement(false);
                registry.resetForTest();
                player.discard();
                other.discard();
            }
            helper.succeed();
        });
    }

    private static BlockPos farTarget(GameTestHelper helper, ServerPlayer player, int far) {
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        BlockPos target = new BlockPos(base.getX() + far, (int) player.getY(), base.getZ() + far);
        player.moveTo(target.getX() + 10.5D, player.getY(), target.getZ() + 10.5D);
        return target;
    }

    private static ItemStack first(TrappedChestBlockEntity chest, net.minecraft.world.item.Item part) {
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            if (chest.getItem(slot).is(part)) {
                return chest.getItem(slot);
            }
        }
        return ItemStack.EMPTY;
    }

    private static void forceFootprint(GameTestHelper helper, BlockPos corner, boolean force) {
        int reach = D4CCorpseFinderService.PALM_FOOTPRINT;
        for (int chunkX = (corner.getX() - 1) >> 4; chunkX <= (corner.getX() + reach) >> 4; chunkX++) {
            for (int chunkZ = (corner.getZ() - 1) >> 4; chunkZ <= (corner.getZ() + reach) >> 4; chunkZ++) {
                helper.getLevel().setChunkForced(chunkX, chunkZ, force);
                if (force) {
                    helper.getLevel().getChunk(chunkX, chunkZ);
                }
            }
        }
    }

    private static boolean holds(TrappedChestBlockEntity chest, net.minecraft.world.item.Item part) {
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            if (chest.getItem(slot).is(part)) {
                return true;
            }
        }
        return false;
    }
}
