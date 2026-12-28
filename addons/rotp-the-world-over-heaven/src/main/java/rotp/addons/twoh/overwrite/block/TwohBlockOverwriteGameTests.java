package rotp.addons.twoh.overwrite.block;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.api.entity.PlayerVessels;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.block.BlockOverwrites.Plan;
import rotp.addons.twoh.overwrite.block.BlockOverwrites.Quote;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Cell;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Property;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Write;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBlockOverwriteGameTests {
    private TwohBlockOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twohBlockProperties", timeoutTicks = 160)
    public static void earsExpandBlockWriteQuota(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer author = player(helper);
        ServerPlayer expandedAuthor = player(helper);
        var definition = operation("block_harden");
        Limits base = limits(definition, false);
        Limits ears = limits(definition, true);
        BlockPos small = helper.absolutePos(new BlockPos(3, 30, 4));
        BlockPos large = small.east(10);

        stoneCube(level, small, 3);
        stoneCube(level, large, 3);
        Plan limited = accepted(helper, quote(author, small, definition, "cube3", 512, base), 27, 139);
        Plan largePlan = accepted(helper, quote(expandedAuthor, large, definition, "cube3", 512, ears), 343, 968);
        accepted(helper, quote(expandedAuthor, large, definition, "cube3", 75, ears), 75, 265);
        accepted(helper, quote(author, small, definition, "single", 512, base), 1, 70);
        accepted(helper, quote(author, small, definition, "vein", 512, base), 1, 70);
        accepted(helper, quote(expandedAuthor, large, definition, "vein", 512, ears), 64, 236);
        var fireproof = operation("block_fireproof");
        accepted(helper, quote(author, small, fireproof, "cube3", 512, limits(fireproof, false)), 27, 60);

        helper.assertTrue(!BlockOverwrites.applyAt(expandedAuthor, largePlan, base), "A stale ears plan survived the base cap");
        helper.assertTrue(BlockOverwrites.applyAt(author, limited, base), "Base cube write failed");
        helper.assertTrue(BlockOverwrites.applyAt(expandedAuthor, largePlan, ears), "Expanded cube write failed");
        helper.assertTrue(BlockOverwrites.unbreakable(level, large.offset(3, 3, 3)),
                "Expanded write omitted the outer corner");
        helper.assertTrue(!BlockOverwrites.unbreakable(level, small.offset(3, 3, 3)),
                "Base write protected the outer corner");
        BlockPos extra = large.above(4);
        level.setBlockAndUpdate(extra, Blocks.STONE.defaultBlockState());
        helper.assertValueEqual(quote(expandedAuthor, extra, definition, "single", 512, base).code(),
                Code.LIMIT_REACHED, "New writes after losing ears");
        helper.assertTrue(BlockOverwrites.unbreakable(level, large.offset(3, 3, 3)),
                "Losing ears changed a completed write");

        for (int i = 1; i < 10; i++) {
            BlockPos center = small.above(7 * i);
            stoneCube(level, center, 1);
            var quote = quote(author, center, definition, "cube1", 512, base);
            int count = i == 9 ? 13 : 27;
            int price = i == 9 ? 102 : 139;
            Plan next = accepted(helper, quote, count, price);
            helper.assertTrue(BlockOverwrites.applyAt(author, next, base), "Cumulative base write failed");
        }
        helper.assertValueEqual(BlockPropertyData.get(level).count(author.getUUID(), Property.UNBREAKABLE),
                256, "Base total");
        helper.assertValueEqual(quote(author, extra, definition, "single", 512, base).code(),
                Code.LIMIT_REACHED, "Base maximum");

        for (int i = 1; i < 12; i++) {
            BlockPos center = large.above(7 * i);
            stoneCube(level, center, 3);
            var quote = quote(expandedAuthor, center, definition, "cube3", 512, ears);
            int count = i == 11 ? 323 : 343;
            int price = i == 11 ? 916 : 968;
            Plan next = accepted(helper, quote, count, price);
            helper.assertTrue(BlockOverwrites.applyAt(expandedAuthor, next, ears), "Cumulative ears write failed");
        }
        helper.assertValueEqual(BlockPropertyData.get(level).count(expandedAuthor.getUUID(), Property.UNBREAKABLE),
                4096, "Expanded total");
        helper.assertValueEqual(quote(expandedAuthor, extra, definition, "single", 512, ears).code(),
                Code.LIMIT_REACHED, "Expanded maximum");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlockProperties")
    public static void earsExpandSealsAndKeepAuthorAccess(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer author = player(helper);
        ServerPlayer other = player(helper);
        var definition = operation("block_lock");
        BlockPos start = helper.absolutePos(new BlockPos(0, 142, 0));
        Limits base = limits(definition, false);
        Limits ears = limits(definition, true);
        for (int i = 0; i < 65; i++) {
            BlockPos pos = start.offset(i % 8, i / 8, 0);
            level.setBlock(pos, Blocks.BARREL.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (i == 4) {
                helper.assertValueEqual(quote(author, pos, definition, "single", 512, base).code(),
                        Code.LIMIT_REACHED, "Base seal maximum");
            }
            if (i == 64) {
                helper.assertValueEqual(quote(author, pos, definition, "single", 512, ears).code(),
                        Code.LIMIT_REACHED, "Expanded seal maximum");
                break;
            }
            var selected = i >= 4 ? ears : base;
            write(helper, author, pos, definition, selected, 90);
        }

        var container = (BaseContainerBlockEntity) level.getBlockEntity(start);
        helper.assertTrue(container != null && container.canOpen(author), "The author could not open the sealed barrel");
        helper.assertTrue(!container.canOpen(other), "An unrelated player could open the sealed barrel");
        var write = BlockOverwrites.restorable(author, start).getFirst();
        helper.assertTrue(!BlockOverwrites.restore(other, start, write.id()), "Another player revoked the seal");
        helper.assertTrue(BlockOverwrites.restore(author, start, write.id()), "The author could not restore the barrel");
        helper.assertTrue(container.canOpen(other), "The barrel stayed sealed after restoration");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlockProperties")
    public static void blockPropertiesEnforceAndPersist(GameTestHelper helper) {
        var level = helper.getLevel();
        var author = player(helper);
        var zombie = EntityType.ZOMBIE.create(level);
        BlockPos stone = helper.absolutePos(new BlockPos(0, 158, 0));
        BlockPos wool = stone.east();
        BlockPos sand = stone.east(2);
        BlockPos lever = stone.east(3);
        level.setBlock(stone, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(wool, Blocks.WHITE_WOOL.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(sand, Blocks.SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(lever.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR),
                Block.UPDATE_CLIENTS);

        for (String op : new String[] {"block_harden", "block_fireproof", "block_no_fall", "block_stasis"}) {
            var definition = operation(op);
            switch (op) {
                case "block_harden" -> write(helper, author, stone, definition, limits(definition, false), 70);
                case "block_fireproof" -> write(helper, author, wool, definition, limits(definition, false), 2);
                case "block_no_fall" -> write(helper, author, sand, definition, limits(definition, false), 2);
                case "block_stasis" -> write(helper, author, lever, definition, limits(definition, false), 2);
                default -> throw new IllegalArgumentException(op);
            }
        }

        var stoneState = level.getBlockState(stone);
        helper.assertTrue(NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, stone, stoneState, author)).isCanceled(),
                "Protected player break event was not canceled");
        helper.assertTrue(zombie != null && !level.destroyBlock(stone, false, zombie), "Mob destroyed the protected stone");
        helper.assertTrue(!PistonBaseBlock.isPushable(stoneState, level, stone, Direction.EAST, true, Direction.EAST),
                "Piston could move the protected stone");
        helper.assertTrue(!((FireBlock) Blocks.FIRE).canCatchFire(level, wool, Direction.WEST)
                && !level.setBlock(wool, Blocks.FIRE.defaultBlockState(), Block.UPDATE_CLIENTS), "Protected wool caught fire");
        var sandState = level.getBlockState(sand);
        sandState.tick(level, sand, RandomSource.create(1));
        helper.assertTrue(level.getBlockState(sand).is(Blocks.SAND), "Protected sand fell");
        var leverState = level.getBlockState(lever);
        helper.assertTrue(!level.setBlock(lever, leverState.setValue(BlockStateProperties.POWERED, true), Block.UPDATE_CLIENTS),
                "Redstone state changed during stasis");

        var current = BlockPropertyData.get(level);
        var restoredData = BlockPropertyData.load(current.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        helper.assertTrue(restoredData.at(Property.STASIS, lever, Blocks.LEVER) != null
                && restoredData.at(Property.NO_FALL, sand, Blocks.SAND) != null, "Saved data lost the block writes");
        var frozen = BlockOverwrites.restorable(author, lever).getFirst();
        helper.assertTrue(BlockOverwrites.restore(author, lever, frozen.id()), "The author could not restore the frozen lever");
        helper.assertTrue(level.setBlock(lever, leverState.setValue(BlockStateProperties.POWERED, true), Block.UPDATE_CLIENTS),
                "The lever stayed frozen after restoration");

        helper.assertTrue(level.destroyBlock(stone, false), "Command-style destruction could not remove protected stone");
        level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        helper.assertTrue(!BlockOverwrites.unbreakable(level, stone), "A replacement inherited an old write");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlockProperties")
    public static void blockPropertiesSkipLandProbesByDefault(GameTestHelper helper) {
        helper.assertTrue(!TwohConfig.RESPECT_LAND_PROTECTION.getDefault(), "Land protection must be opt-in");
        checkLandProbes(helper, false);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlockProperties")
    public static void protectedCellsAreSkippedWithoutCharge(GameTestHelper helper) {
        var previous = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
        try {
            TwohConfig.RESPECT_LAND_PROTECTION.set(true);
            checkLandProbes(helper, true);
        } finally {
            TwohConfig.RESPECT_LAND_PROTECTION.set(previous);
        }
        helper.succeed();
    }

    private static void checkLandProbes(GameTestHelper helper, boolean protectedLand) {
        var level = helper.getLevel();
        var author = player(helper);
        var definition = operation("block_harden");
        Limits limits = limits(definition, false);
        BlockPos center = helper.absolutePos(new BlockPos(0, protectedLand ? 175 : 181, 0));
        BlockPos denied = center.east();
        level.setBlockAndUpdate(center, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(denied, Blocks.STONE.defaultBlockState());
        int[] probes = {0, 0};
        Consumer<BlockEvent.BreakEvent> observe = event -> {
            if (event.getPlayer() == author) probes[0]++;
        };
        Consumer<BlockEvent.EntityPlaceEvent> protect = event -> {
            if (event.getEntity() == author) {
                probes[1]++;
                if (event.getPos().equals(denied)) event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(observe);
        NeoForge.EVENT_BUS.addListener(protect);
        try {
            Plan selected = accepted(helper, quote(author, center, definition, "cube1", 512, limits),
                    protectedLand ? 1 : 2, protectedLand ? 70 : 73);
            helper.assertTrue(BlockOverwrites.applyAt(author, selected, limits), "Authorized block did not get a write");
            helper.assertTrue(BlockOverwrites.unbreakable(level, center)
                            && BlockOverwrites.unbreakable(level, denied) == !protectedLand,
                    "The write must include precisely the cells billed at quote time");
            int expected = protectedLand ? 4 : 0;
            helper.assertTrue(probes[0] == expected && probes[1] == expected,
                    "Only opted-in servers may probe both cells during quote and commit");
        } finally {
            NeoForge.EVENT_BUS.unregister(protect);
            NeoForge.EVENT_BUS.unregister(observe);
        }
    }

    @GameTest(template = "empty", batch = "twohBlockProperties")
    public static void operatorCanRevertBlockOverwrites(GameTestHelper helper) throws CommandSyntaxException {
        var level = helper.getLevel();
        var server = level.getServer();
        var nether = Objects.requireNonNull(server.getLevel(Level.NETHER), "C10 requires a second dimension");
        var author = player(helper);
        var operator = player(helper);
        var definition = operation("block_harden");
        var pos = helper.absolutePos(new BlockPos(0, 205, 0));
        var original = level.getBlockState(pos);
        var data = BlockPropertyData.get(level);
        var remoteData = BlockPropertyData.get(nether);
        var remote = commandFixtureWrite(author, pos);
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        write(helper, author, pos, definition, limits(definition, false), 70);
        UUID id = BlockOverwrites.restorable(author, pos).getFirst().id();

        try {
            helper.assertTrue(remoteData.write(remote), "C10 could not seed the other dimension's write");
            var dispatcher = server.getCommands().getDispatcher();
            var messages = new ArrayList<Component>();
            var source = server.createCommandSourceStack().withLevel(level).withEntity(operator).withPermission(2)
                    .withSource(captureCommandOutput(messages));
            String command = "twoh overwrites revert " + id;
            try {
                dispatcher.execute(command, source.withPermission(1));
                helper.fail("C10 allowed a permission-1 source to revoke a block overwrite");
            } catch (CommandSyntaxException expected) {
                helper.assertTrue(data.resolve(id) != null && !level.destroyBlock(pos, false, operator),
                        "C10 changed the write after permission was denied");
            }

            helper.assertValueEqual(dispatcher.execute(command, source), 1, "C10 permission-2 block revert result");
            helper.assertValueEqual(messages.getLast(), Component.translatable("commands.rotp_twoh.overwrites.restored",
                    id.toString()), "C10 block revert feedback");
            helper.assertTrue(data.resolve(id) == null && !data.contains(Property.UNBREAKABLE, pos)
                    && data.count(author.getUUID(), Property.UNBREAKABLE) == 0,
                    "C10 left the local record, block index or author quota after revocation");
            helper.assertTrue(level.destroyBlock(pos, false, operator), "C10 stone stayed unbreakable after revocation");
            helper.assertTrue(remoteData.resolve(remote.id()) != null, "C10 revoked an unrelated remote write");
            helper.assertValueEqual(dispatcher.execute("twoh overwrites revert " + remote.id(), source), 1,
                    "C10 cross-dimension block revert result");
            helper.assertTrue(remoteData.resolve(remote.id()) == null && !remoteData.contains(Property.UNBREAKABLE, pos),
                    "C10 left the other dimension's record or block index after revocation");
            helper.assertValueEqual(dispatcher.execute(command, source), 0, "C10 repeated revert result");
        } finally {
            data.remove(id);
            remoteData.remove(remote.id());
            level.setBlockAndUpdate(pos, original);
        }
        helper.succeed();
    }

    // clear reverts what list shows, whatever its kind, and counts what it reverted (a block write and a form here)
    @GameTest(template = "empty", batch = "twohBlockProperties")
    public static void clearRevertsEveryKindThatListShows(GameTestHelper helper) throws CommandSyntaxException {
        var level = helper.getLevel();
        var server = level.getServer();
        var players = server.getPlayerList();
        var author = online(helper, new BlockPos(1, 2, 1));
        var victim = online(helper, new BlockPos(3, 2, 1));
        var pos = helper.absolutePos(new BlockPos(0, 230, 0));
        var data = BlockPropertyData.get(level);
        var block = commandFixtureWrite(author, pos);
        try {
            helper.assertTrue(data.write(block), "The clear fixture could not seed the block write");
            var form = ConversionService.convert(author, victim, new ConversionResult(ConversionResult.Kind.ITEM,
                    BuiltInRegistries.ITEM.getKey(Items.STICK)), 160, null, () -> true);
            helper.assertTrue(form.success() && PlayerVessels.isBound(victim), "The clear fixture could not seed the form");
            var messages = new ArrayList<Component>();
            var source = server.createCommandSourceStack().withLevel(level).withEntity(author).withPermission(2)
                    .withSource(captureCommandOutput(messages));
            var dispatcher = server.getCommands().getDispatcher();
            String name = author.getGameProfile().getName();
            helper.assertValueEqual(dispatcher.execute("twoh overwrites list " + name, source), 2, "Listed overwrites before clear");
            helper.assertValueEqual(dispatcher.execute("twoh overwrites clear " + name, source), 2, "Cleared overwrites");
            helper.assertValueEqual(messages.getLast(), Component.translatable("commands.rotp_twoh.overwrites.cleared",
                    author.getName(), 2), "Clear feedback");
            helper.assertTrue(data.resolve(block.id()) == null && !PlayerVessels.isBound(victim)
                            && ConversionService.recordsFor(author).isEmpty(),
                    "Clear left a block write or a form behind");
            helper.assertValueEqual(dispatcher.execute("twoh overwrites list " + name, source), 0, "Listed overwrites after clear");
            helper.assertValueEqual(dispatcher.execute("twoh overwrites clear " + name, source), 0, "Second clear");
        } finally {
            data.remove(block.id());
            PlayerVessels.binding(server, victim.getUUID()).ifPresent(binding -> PlayerVessels.release(victim, binding.token(), null));
            players.remove(victim);
            players.remove(author);
        }
        helper.succeed();
    }

    private static ServerPlayer online(GameTestHelper helper, BlockPos local) {
        var level = helper.getLevel();
        var uuid = UUID.randomUUID();
        var profile = new GameProfile(uuid, "clr" + uuid.toString().substring(0, 8));
        var information = ClientInformation.createDefault();
        var player = new ServerPlayer(level.getServer(), level, profile, information);
        var transport = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(transport);
        NetworkRegistry.configureMockConnection(transport);
        level.getServer().getPlayerList().placeNewPlayer(transport, player,
                new CommonListenerCookie(profile, 0, information, false, ConnectionType.NEOFORGE));
        player.setGameMode(GameType.SURVIVAL);
        helper.setBlock(local.below(), Blocks.STONE);
        player.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(local)));
        return player;
    }

    @GameTest(template = "empty", batch = "twohBlockProperties")
    public static void operatorCanListBlockOverwrites(GameTestHelper helper) throws CommandSyntaxException {
        var level = helper.getLevel();
        var server = level.getServer();
        var nether = Objects.requireNonNull(server.getLevel(Level.NETHER), "C10 requires a second dimension");
        var author = player(helper);
        var near = helper.absolutePos(new BlockPos(0, 220, 0));
        var far = near.east(32);
        var local = commandFixtureWrite(author, near.east(20), near, near.east());
        var distant = commandFixtureWrite(author, far);
        var remote = commandFixtureWrite(author, near);
        var other = commandFixtureWrite(player(helper), near.west());
        var data = BlockPropertyData.get(level);
        var remoteData = BlockPropertyData.get(nether);
        try {
            helper.assertTrue(data.write(local) && data.write(distant) && data.write(other) && remoteData.write(remote),
                    "C10 could not seed the list fixtures");
            var dispatcher = server.getCommands().getDispatcher();
            var messages = new ArrayList<Component>();
            var source = server.createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(near))
                    .withEntity(author).withPermission(2).withSource(captureCommandOutput(messages));
            var fixtureIds = Set.of(local.id().toString(), distant.id().toString(),
                    remote.id().toString(), other.id().toString());
            dispatcher.execute("twoh overwrites list here", source);
            var here = messages.stream().filter(message -> message.getContents() instanceof TranslatableContents row
                    && fixtureIds.contains(row.getArgs()[0])).toList();
            helper.assertTrue(here.size() == 2 && Set.copyOf(here).equals(Set.of(
                    blockEntry(local, level, near), blockEntry(other, level, near.west()))),
                    "C10 nearby block list did not show each nearby write once in the current dimension");

            messages.clear();
            helper.assertValueEqual(dispatcher.execute("twoh overwrites list @s", source), 3,
                    "C10 authored block list result");
            helper.assertTrue(Set.copyOf(messages).equals(Set.of(blockEntry(local, level, near.east(20)),
                    blockEntry(distant, level, far), blockEntry(remote, nether, near))),
                    "C10 authored block list did not show the author's IDs, operations, dimensions and positions");
        } finally {
            data.remove(local.id());
            data.remove(distant.id());
            data.remove(other.id());
            remoteData.remove(remote.id());
        }
        helper.succeed();
    }

    private static Write commandFixtureWrite(ServerPlayer author, BlockPos... positions) {
        return new Write(UUID.randomUUID(), author.getUUID(), TheWorldOverHeavenAddon.id("block_harden"),
                Property.UNBREAKABLE, 18, Arrays.stream(positions).map(pos -> new Cell(pos, Blocks.STONE)).toList(), 0);
    }

    private static Component blockEntry(Write write, ServerLevel level, BlockPos pos) {
        return Component.translatable("commands.rotp_twoh.overwrites.entry", write.id().toString(),
                write.operation().toString(), level.dimension().location() + " " + pos.toShortString());
    }

    private static CommandSource captureCommandOutput(List<Component> messages) {
        return new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                messages.add(message);
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
    }

    private static void write(GameTestHelper helper, ServerPlayer author, BlockPos pos,
            OverwriteOperationDefinition definition, Limits limits, long price) {
        Plan plan = accepted(helper, quote(author, pos, definition, "single", 512, limits), 1, price);
        helper.assertTrue(BlockOverwrites.applyAt(author, plan, limits), "Single block write failed for " + definition.id());
    }

    private static Quote quote(ServerPlayer author, BlockPos pos, OverwriteOperationDefinition definition,
            String shape, int maxBlocks, Limits limits) {
        ServerLevel level = author.serverLevel();
        var target = new BlockOverwrites.Target(level.dimension(), pos, level.getBlockState(pos).getBlock());
        return BlockOverwrites.quoteAt(author, target, definition, shape, maxBlocks, 1, limits);
    }

    private static Plan accepted(GameTestHelper helper, Quote quote, int blocks, long price) {
        helper.assertValueEqual(quote.code(), Code.OK, "Quote result");
        helper.assertValueEqual(quote.souls(), price, "Quote price");
        helper.assertValueEqual(quote.plan().blocks(), blocks, "Quoted blocks");
        return quote.plan();
    }

    private static void stoneCube(ServerLevel level, BlockPos center, int radius) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static ServerPlayer player(GameTestHelper helper) {
        var level = helper.getLevel();
        var uuid = UUID.randomUUID();
        return new ServerPlayer(level.getServer(), level, new GameProfile(uuid, "ow" + uuid.toString().substring(0, 10)),
                ClientInformation.createDefault());
    }

    private static OverwriteOperationDefinition operation(String path) {
        var operation = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id(path));
        if (operation == null) {
            throw new IllegalStateException("Unloaded block overwrite " + path);
        }
        return operation;
    }

    private static Limits limits(OverwriteOperationDefinition definition, boolean ears) {
        return TwohCorpseLimits.forParts(definition.id(), ears ? Set.of(TwohCorpseLimits.part("ears")) : Set.of());
    }
}
