package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.DOMAIN_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;

import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisConfig;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.building.SunkenBuildings;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.Domain;
import rotp.addons.oasis.ground.SoftBlocks;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.init.ModGamerules;
import rotp.core.powersystem.ability.controls.InputMethod;

/** Other people's houses in a domain: down a row every ten seconds, and whole again after every end there is. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class BuildingGameTests {
    private static final int STEP = OasisSpec.BUILDING_STEP_TICKS;
    /** The scene lies near the middle, so the wave has passed it by then. */
    private static final int WAVE_TICKS = 14;
    /** More than the rise of any scene but the large one takes. */
    private static final int RISEN_TICKS = 8;
    /** Until the ground has let everybody go. */
    private static final int OUT_TICKS = 45;
    private static final int PLACED = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Block[] PILLAR = { Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.BRICKS, Blocks.OAK_PLANKS, Blocks.GOLD_BLOCK };
    private static final int DURATION_SECONDS = 60;

    /** Whose surroundings the core remembers, for the rewind of an area. */
    private static final Set<UUID> REMEMBERED = ConcurrentHashMap.newKeySet();
    private static int silentWrites;

    static {
        AreaHistory.remember(OasisAddon.id("gametest_buildings"), player -> REMEMBERED.contains(player.getUUID()) ? new AreaMemory(16, 400) : null);
        SilentBlocks.listen(OasisAddon.id("gametest_buildings"), (level, pos) -> silentWrites++);
    }

    private BuildingGameTests() {}

    /** A domain as its wearer opens it by the key, and how everything stood before. */
    private static final class Opened implements GameTestListener {
        final OasisScene s;
        final BlockPos middle;
        final Map<BlockPos, BlockState> before = new HashMap<>();
        /** Somebody the server has on its list, as it has not the scene's own players. */
        @Nullable ServerPlayer guest;
        private int since;

        Opened(OasisScene s) {
            this(s, s.feet);
        }

        Opened(OasisScene s, BlockPos middle) {
            this.s = s;
            this.middle = middle;
            s.helper.testInfo.addListener(this);
        }

        void pressedAt(int tick) {
            since = tick + OasisSpec.DOMAIN_CHARGE_TICKS + 1;
            s.at(tick, () -> {
                before.putAll(picture());
                s.user.press(DOMAIN_MOVE, InputMethod.HOLD);
            });
            s.at(since + 3, () -> {
                s.user.letGo();
                s.check(s.user.stand().hasDomain(), "No domain is open");
            });
        }

        /** The tick of the scene at which so many rows are gone. */
        int gone(int rows) {
            return since + rows * STEP + WAVE_TICKS;
        }

        void end() {
            s.check(s.user.stand().closeDomain(), "The domain was over already");
        }

        Map<BlockPos, BlockState> picture() {
            Map<BlockPos, BlockState> picture = new HashMap<>();
            for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-7, -OasisScene.DEEP - 1, -7), middle.offset(7, 20, 7))) {
                picture.put(pos.immutable(), s.level.getBlockState(pos));
            }
            return picture;
        }

        void checkAsBefore(String when) {
            before.forEach((pos, state) -> s.check(s.level.getBlockState(pos) == state, () -> when + ": at " + pos.subtract(middle)
                    + " is " + s.level.getBlockState(pos) + " and not " + state));
        }

        void checkGround(String when) {
            before.forEach((pos, state) -> s.check(pos.getY() >= middle.getY() || s.level.getBlockState(pos) == state,
                    () -> when + ": the ground was changed at " + pos.subtract(middle)));
        }

        void check(int x, int y, int z, Block block, String when) {
            BlockState now = s.level.getBlockState(middle.offset(x, y, z));
            s.check(now.is(block), () -> when + ": at " + x + " " + y + " " + z + " is " + now + " and not " + block);
        }

        int lying(Item item) {
            return items(s, middle).stream().filter(thing -> thing.getItem().is(item)).mapToInt(thing -> thing.getItem().getCount()).sum();
        }

        void checkNothingLies(String when) {
            List<ItemEntity> items = items(s, middle);
            s.check(items.isEmpty(), () -> when + ": there lies " + items.stream().map(ItemEntity::getItem).toList());
        }

        /** The game's own respawn puts him on the server's list; its login would send what the scene's connection does not take. */
        void invite(int x, int z) {
            guest = s.level.getServer().getPlayerList().respawn(s.player(x, z).player, true, Entity.RemovalReason.CHANGED_DIMENSION);
            guest.connection.player = guest;
            guest.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            guest.teleportTo(s.level, middle.getX() + x + 0.5, middle.getY(), middle.getZ() + z + 0.5, 0, 0);
        }

        // After the scene has put its blocks away, or a list that is left would put them there again.
        private void close() {
            setting("domain", "buildingsSink").set(true);
            setting("domain", "domainDurationSeconds").set(DURATION_SECONDS);
            s.level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS).set(true, s.level.getServer());
            REMEMBERED.clear();
            if (guest != null) {
                s.level.getServer().getPlayerList().remove(guest);
            }
            ChunkPos.rangeClosed(new ChunkPos(middle), 2).forEach(pos -> {
                LevelChunk chunk = s.level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (chunk != null) {
                    chunk.removeData(OasisAddon.COLUMNS);
                }
            });
            items(s, middle).forEach(Entity::discard);
        }

        @Override
        public void testStructureLoaded(GameTestInfo info) {}

        @Override
        public void testPassed(GameTestInfo info, GameTestRunner runner) {
            close();
        }

        @Override
        public void testFailed(GameTestInfo info, GameTestRunner runner) {
            close();
        }

        @Override
        public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
    }

    @SuppressWarnings("unchecked")
    private static <T> ModConfigSpec.ConfigValue<T> setting(String... path) {
        return (ModConfigSpec.ConfigValue<T>) OasisConfig.SPEC.getValues().get(List.of(path));
    }

    private static List<ItemEntity> items(OasisScene s, BlockPos middle) {
        return s.level.getEntitiesOfClass(ItemEntity.class, new AABB(middle).inflate(12, 24, 12));
    }

    /** One that no Stand keeps, for what only the buildings' own part can show. */
    private static Domain made(OasisControllerEntity stand, LivingEntity wearer, BlockPos middle) {
        try {
            Constructor<Domain> made = Domain.class.getDeclaredConstructor(OasisControllerEntity.class, LivingEntity.class, BlockPos.class);
            made.setAccessible(true);
            return made.newInstance(stand, wearer, middle);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("A domain cannot be made", e);
        }
    }

    private static void set(OasisScene s, int x, int y, int z, BlockState state) {
        BlockPos pos = s.feet.offset(x, y, z);
        s.place(pos, state.getBlock());
        s.level.setBlock(pos, state, PLACED);
    }

    private static void set(OasisScene s, int x, int y, int z, Block block) {
        set(s, x, y, z, block.defaultBlockState());
    }

    private static void pillar(OasisScene s, int x, int z) {
        for (int y = 0; y < PILLAR.length; y++) {
            set(s, x, y, z, PILLAR[y]);
        }
    }

    /** Both halves of it, the lower one here. */
    private static void door(OasisScene s, int x, int y, int z, BlockState lower) {
        set(s, x, y, z, lower);
        set(s, x, y + 1, z, lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** With a diamond in it. */
    private static void chest(OasisScene s, int x, int y, int z) {
        set(s, x, y, z, Blocks.CHEST);
        ((ChestBlockEntity) s.level.getBlockEntity(s.feet.offset(x, y, z))).setItem(0, new ItemStack(Items.DIAMOND));
    }

    /** Whether it still holds it; it is empty afterwards, so that nothing falls out as the scene is put away. */
    private static boolean emptied(OasisScene s, int x, int y, int z) {
        return s.level.getBlockEntity(s.feet.offset(x, y, z)) instanceof ChestBlockEntity chest && chest.removeItemNoUpdate(0).is(Items.DIAMOND);
    }

    /** Five by five, four high, with a roof and with everything that hangs on something. */
    private static void house(OasisScene s) {
        for (int x = 1; x <= 5; x++) {
            for (int z = -2; z <= 2; z++) {
                set(s, x, 4, z, Blocks.OAK_PLANKS);
                if (x == 1 || x == 5 || z == -2 || z == 2) {
                    for (int y = 0; y < 4; y++) {
                        set(s, x, y, z, Blocks.STONE_BRICKS);
                    }
                }
            }
        }
        door(s, 1, 0, 0, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST));
        // An open double door, a trapdoor that is open and one that is shut.
        BlockState open = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.OPEN, true);
        door(s, 2, 0, -2, open.setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT));
        door(s, 3, 0, -2, open);
        set(s, 3, 4, -1, Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, true));
        set(s, 2, 4, -1, Blocks.OAK_TRAPDOOR);
        set(s, 2, 2, 0, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
        set(s, 4, 2, 1, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.NORTH));
        for (int y = 0; y < 4; y++) {
            set(s, 4, y, 0, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        set(s, 3, 3, 0, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        chest(s, 4, 0, -1);
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        set(s, 2, 0, 1, bed);
        set(s, 3, 0, 1, bed.setValue(BedBlock.PART, BedPart.HEAD));
        set(s, 3, 0, 4, Blocks.SUNFLOWER.defaultBlockState());
        set(s, 3, 1, 4, Blocks.SUNFLOWER.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** A scene with the house and a wearer who stands outside it. */
    private static Opened atTheHouse(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        s.at(0, () -> {
            s.user.put(-3, 0);
            s.user.summon();
            house(s);
        });
        return new Opened(s);
    }

    /** What the house is after every end. */
    private static void checkWhole(Opened land, String when) {
        land.checkAsBefore(when);
        land.checkNothingLies(when);
        land.s.check(emptied(land.s, 4, 0, -1), () -> when + ": the chest has lost what it held");
    }

    // The game works it out beside the server's ticks, and those of a test server do not wait for it.
    private static void workOutLight(OasisScene s) {
        ThreadedLevelLightEngine engine = s.level.getChunkSource().getLightEngine();
        ChunkPos chunk = new ChunkPos(s.feet);
        CompletableFuture<?> done = engine.waitForPendingTasks(chunk.x, chunk.z);
        s.level.getServer().managedBlock(() -> {
            engine.tryScheduleUpdate();
            return done.isDone();
        });
    }

    // ---- down and up

    @GameTest(template = "empty", batch = "oasis_building_house", timeoutTicks = 1000)
    public static void aHouseGoesDownRowByRowAndComesBackAsItWas(GameTestHelper helper) {
        Opened land = atTheHouse(helper);
        OasisScene s = land.s;
        BlockPos[] lit = { s.feet.offset(2, 1, -1), s.feet.offset(3, 2, 0), s.feet.offset(0, 1, 0), s.feet.offset(3, 5, 0) };
        int[] light = new int[lit.length];
        s.at(20, () -> {
            workOutLight(s);
            for (int i = 0; i < lit.length; i++) {
                light[i] = s.level.getBrightness(LightLayer.BLOCK, lit[i]);
            }
        });
        land.pressedAt(20);
        s.at(land.gone(1) - WAVE_TICKS - 5, () -> land.checkAsBefore("before the first ten seconds are over"));
        s.at(land.gone(1), () -> {
            land.check(5, 3, -2, Blocks.OAK_PLANKS, "one row down");
            land.check(5, 2, -2, Blocks.STONE_BRICKS, "one row down");
            land.check(5, 4, -2, Blocks.AIR, "one row down");
            land.check(4, 1, 1, Blocks.WALL_TORCH, "one row down");
            land.check(4, 0, 0, Blocks.LADDER, "one row down");
            land.check(2, 1, 0, Blocks.WALL_TORCH, "one row down");
            land.check(1, 0, 0, Blocks.AIR, "no half of the door is left standing");
            land.check(1, 1, 0, Blocks.STONE_BRICKS, "one row down");
            land.check(3, 0, -2, Blocks.AIR, "no half of the double door is left standing");
            land.check(3, 3, -1, Blocks.OAK_TRAPDOOR, "one row down");
            land.check(3, 0, 4, Blocks.AIR, "no half of the sunflower is left standing");
            land.checkGround("one row down");
            land.checkNothingLies("one row down");
        });
        s.at(land.gone(2), () -> {
            land.check(5, 2, -2, Blocks.OAK_PLANKS, "two rows down");
            land.check(5, 3, -2, Blocks.AIR, "two rows down");
            land.check(3, 1, 0, Blocks.LANTERN, "two rows down");
            land.check(4, 0, -1, Blocks.CHEST, "two rows down");
            land.check(4, 4, -1, Blocks.OAK_PLANKS, "two rows down");
            land.check(1, 0, 0, Blocks.STONE_BRICKS, "two rows down");
            land.check(1, 2, 0, Blocks.OAK_PLANKS, "two rows down");
            land.check(2, 0, 1, Blocks.RED_BED, "two rows down");
            land.checkGround("two rows down");
            land.checkNothingLies("two rows down");
            land.end();
        });
        s.at(land.gone(2) + RISEN_TICKS, () -> checkWhole(land, "after the end"));
        s.at(land.gone(2) + RISEN_TICKS + 20, () -> {
            workOutLight(s);
            for (int i = 0; i < lit.length; i++) {
                int at = i;
                s.check(s.level.getBrightness(LightLayer.BLOCK, lit[i]) == light[i], () -> "The light at " + lit[at].subtract(s.feet) + " was "
                        + light[at] + " and is " + s.level.getBrightness(LightLayer.BLOCK, lit[at]));
            }
            land.checkAsBefore("a second after the end");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_building_whole", timeoutTicks = 800)
    public static void whatIsNotForTheGroundStaysWhole(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        int border = Math.floorDiv(s.feet.getX(), 4) * 4 + 4;
        int claimed = border - s.feet.getX();
        Consumer<LivingDestroyBlockEvent> claim = event -> {
            if (event.getEntity() == s.user.player && event.getPos().getX() >= border && event.getPos().getZ() > s.feet.getZ() + 2) {
                event.setCanceled(true);
            }
        };
        int[][] whole = { { -5, -4 }, { -3, -4 }, { -1, -4 }, { 1, -4 }, { 3, -4 }, { 5, -4 }, { claimed, 4 }, { -2, 4 } };
        s.at(0, () -> {
            s.user.summon();
            for (int[] at : whole) {
                pillar(s, at[0], at[1]);
            }
            chest(s, -5, 1, -4);
            set(s, -3, 1, -4, Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true));
            set(s, -1, 2, -4, Blocks.BEDROCK);
            set(s, 1, 1, -4, Blocks.OBSIDIAN);
            // It hangs on a wall that stays.
            set(s, 1, 3, -3, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.SOUTH));
            ItemFrame frame = new ItemFrame(s.level, s.feet.offset(3, 2, -3), Direction.SOUTH);
            frame.setItem(new ItemStack(Items.DIAMOND), false);
            s.remember(frame);
            s.check(s.level.addFreshEntity(frame), "The frame does not hang");
            set(s, 5, 3, -4, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.WEST)
                    .setValue(PistonBaseBlock.EXTENDED, true));
            set(s, 4, 3, -4, Blocks.PISTON_HEAD.defaultBlockState().setValue(PistonHeadBlock.FACING, Direction.WEST));
            SoftBlocks.lay(s.level, s.feet.offset(-2, 1, 4), UUID.randomUUID());
            pillar(s, -4, 0);
            // A house in a cave: the roof of the cave goes on where the domain ends.
            pillar(s, -4, 3);
            for (int y = 12; y < 20; y++) {
                set(s, -4, y, 3, Blocks.DEEPSLATE);
            }
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingDestroyBlockEvent.class, claim);
        });
        land.pressedAt(3);
        s.at(land.gone(2), () -> {
            NeoForge.EVENT_BUS.unregister(claim);
            for (int[] at : whole) {
                for (int y = 0; y < 8; y++) {
                    BlockPos pos = s.feet.offset(at[0], y, at[1]);
                    s.check(s.level.getBlockState(pos) == land.before.get(pos), () -> "The column at " + at[0] + " " + at[1]
                            + " did not stay whole: " + s.level.getBlockState(pos) + " in place of " + land.before.get(pos));
                }
            }
            land.check(4, 3, -4, Blocks.PISTON_HEAD, "two rows down");
            land.check(1, 3, -3, Blocks.WALL_TORCH, "two rows down");
            for (int z : new int[] { 0, 3 }) {
                land.check(-4, 0, z, PILLAR[2], "two rows down");
                land.check(-4, 2, z, PILLAR[4], "two rows down");
                land.check(-4, 3, z, Blocks.AIR, "two rows down");
            }
            for (int y = 12; y < 20; y++) {
                land.check(-4, y, 3, Blocks.DEEPSLATE, "two rows down");
            }
            land.checkGround("two rows down");
            land.end();
        });
        s.at(land.gone(2) + RISEN_TICKS, () -> {
            land.checkAsBefore("after the end");
            land.checkNothingLies("after the end");
            s.check(emptied(s, -5, 1, -4), "The chest has lost what it held");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_building_switch", timeoutTicks = 900)
    public static void theSwitchAndTheRuleKeepThemUp(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        ModConfigSpec.ConfigValue<Boolean> sink = setting("domain", "buildingsSink");
        GameRules.BooleanValue rule = s.level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
        s.check(sink.getDefault() && OasisConfig.buildingsSink(), "They do not sink by default");
        s.at(0, () -> {
            s.user.summon();
            pillar(s, 3, 0);
        });
        land.pressedAt(3);
        s.at(6, () -> sink.set(false));
        s.at(land.gone(1), () -> {
            sink.set(true);
            land.checkAsBefore("with the switch off");
            rule.set(false, s.level.getServer());
        });
        s.at(land.gone(2), () -> {
            rule.set(true, s.level.getServer());
            land.checkAsBefore("with the rule for breaking blocks off");
        });
        s.at(land.gone(3), () -> {
            land.check(3, 0, 0, PILLAR[1], "with both on again");
            land.end();
        });
        s.at(land.gone(3) + RISEN_TICKS, () -> {
            land.checkAsBefore("after the end");
            helper.succeed();
        });
    }

    // ---- what somebody does in the meantime

    @GameTest(template = "empty", batch = "oasis_building_mined", timeoutTicks = 1000)
    public static void whatIsMinedIsNotGivenAgainAndNothingIsOverwritten(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        s.at(0, () -> {
            s.user.put(3, -2);
            s.user.summon();
            pillar(s, 3, 0);
            pillar(s, 3, 3);
            pillar(s, -3, 0);
            set(s, -3, 5, 0, Blocks.SUNFLOWER.defaultBlockState());
            set(s, -3, 6, 0, Blocks.SUNFLOWER.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
        });
        land.pressedAt(3);
        s.at(land.gone(2), () -> {
            land.check(3, 1, 0, Blocks.OAK_PLANKS, "two rows down");
            s.check(s.user.player.gameMode.destroyBlock(s.feet.offset(3, 1, 0)), "He could not mine it");
            // Where the planks of the second one belong.
            chest(s, 3, 3, 3);
            // Where the lower half of the flower belongs.
            set(s, -3, 5, 0, Blocks.GLASS);
        });
        s.at(land.gone(3), () -> {
            land.check(3, 1, 0, PILLAR[4], "three rows down, one of them mined");
            land.check(3, 0, 0, Blocks.AIR, "three rows down, one of them mined");
            land.check(3, 0, 3, PILLAR[2], "a chest on it keeps the column where it is");
            land.end();
        });
        s.at(land.gone(3) + RISEN_TICKS, () -> {
            for (int y = 0; y < PILLAR.length; y++) {
                land.check(3, y, 0, y == 3 ? Blocks.AIR : PILLAR[y], "the mined one");
                land.check(3, y, 3, y == 3 ? Blocks.CHEST : PILLAR[y], "the one with a chest");
                land.check(-3, y, 0, PILLAR[y], "the one with the flower");
            }
            land.check(-3, 5, 0, Blocks.GLASS, "the one with the flower");
            land.check(-3, 6, 0, Blocks.AIR, "the one with the flower");
            s.check(emptied(s, 3, 3, 3), "The chest was emptied");
            int planks = land.lying(Items.OAK_PLANKS) + s.user.player.getInventory().countItem(Items.OAK_PLANKS);
            s.check(planks == 2, () -> "One was mined and one had no place, and there are " + planks);
            s.check(land.lying(Items.SUNFLOWER) == 1, () -> "One flower had no place, and there lie " + land.lying(Items.SUNFLOWER));
            s.check(items(s, s.feet).size() <= 3, "Something else lies there");
            helper.succeed();
        });
    }

    /** One is opened on its way down, one is stirred from below as it is in the ground, and two find something in their place. */
    @GameTest(template = "empty", batch = "oasis_building_doors", timeoutTicks = 800)
    public static void aDoorComesBackWholeOrNotAtAll(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        BlockState shut = Blocks.OAK_DOOR.defaultBlockState();
        s.at(0, () -> {
            s.user.summon();
            set(s, 3, 0, 0, Blocks.BRICKS);
            door(s, 3, 1, 0, shut);
            set(s, 3, 3, 0, Blocks.OAK_PLANKS);
            for (int[] at : new int[][] { { 3, 3 }, { -3, 0 }, { -3, 3 } }) {
                door(s, at[0], 0, at[1], shut);
                set(s, at[0], 2, at[1], Blocks.OAK_PLANKS);
            }
        });
        land.pressedAt(3);
        s.at(land.gone(1), () -> {
            BlockPos opened = s.feet.offset(3, 1, 0);
            s.user.player.gameMode.useItemOn(s.user.player, s.level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(opened), Direction.WEST, opened, false));
            checkDoor(s, 3, 0, 0, shut.setValue(DoorBlock.OPEN, true));
            for (int[] at : new int[][] { { 3, 3 }, { -3, 0 }, { -3, 3 } }) {
                land.check(at[0], 0, at[1], Blocks.AIR, "no half is left standing");
                land.check(at[0], 1, at[1], Blocks.OAK_PLANKS, "one row down");
            }
            s.level.setBlockAndUpdate(s.feet.offset(3, -1, 3), Blocks.DIRT.defaultBlockState());
            set(s, -3, 0, 0, Blocks.GLASS);
        });
        s.at(land.gone(2), () -> {
            land.check(3, 0, 0, Blocks.AIR, "no half is left standing");
            land.check(3, 1, 0, Blocks.OAK_PLANKS, "two rows down");
            land.check(-3, 0, 3, Blocks.OAK_PLANKS, "two rows down");
            chest(s, -3, 1, 3);
            land.end();
        });
        s.at(land.gone(2) + RISEN_TICKS, () -> {
            land.check(3, 0, 0, Blocks.BRICKS, "under the opened one");
            checkDoor(s, 3, 1, 0, shut.setValue(DoorBlock.OPEN, true));
            land.check(3, 3, 0, Blocks.OAK_PLANKS, "over the opened one");
            checkDoor(s, 3, 0, 3, shut);
            land.check(-3, 0, 0, Blocks.GLASS, "in the place of the third");
            land.check(-3, 1, 0, Blocks.AIR, "in the place of the third");
            land.check(-3, 0, 3, Blocks.AIR, "in the place of the fourth");
            s.check(emptied(s, -3, 1, 3), "The chest was emptied");
            for (int[] at : new int[][] { { 3, 3 }, { -3, 0 }, { -3, 3 } }) {
                land.check(at[0], 2, at[1], Blocks.OAK_PLANKS, "after the end");
            }
            int lying = land.lying(Items.OAK_DOOR) + s.user.player.getInventory().countItem(Items.OAK_DOOR);
            s.check(lying == 2 && items(s, s.feet).size() <= 2, () -> "Two doors had no place, and there are " + lying);
            helper.succeed();
        });
    }

    private static void checkDoor(OasisScene s, int x, int y, int z, BlockState lower) {
        BlockState one = s.level.getBlockState(s.feet.offset(x, y, z));
        BlockState other = s.level.getBlockState(s.feet.offset(x, y + 1, z));
        s.check(one == lower && other == lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER),
                () -> "Of the door at " + x + " " + y + " " + z + " there is " + one + " and " + other);
    }

    /** A pressed button would stay pressed for ever if what it waits for did not go along. */
    @GameTest(template = "empty", batch = "oasis_building_waits", timeoutTicks = 600)
    public static void whatWaitsGoesOnWaiting(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        BlockState pressed = Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL)
                .setValue(ButtonBlock.FACING, Direction.WEST).setValue(ButtonBlock.POWERED, true);
        s.at(0, () -> {
            s.user.summon();
            pillar(s, 3, 0);
        });
        land.pressedAt(3);
        s.at(land.gone(1) - WAVE_TICKS - 5, () -> {
            for (int y = 0; y < 2; y++) {
                set(s, 2, y, 0, pressed);
                s.level.scheduleTick(s.feet.offset(2, y, 0), Blocks.STONE_BUTTON, 30);
            }
        });
        s.at(land.gone(1), () -> s.check(s.level.getBlockState(s.feet.offset(2, 0, 0)) == pressed
                && s.level.getBlockState(s.feet.offset(2, 1, 0)).isAir(), "The buttons did not go down"));
        s.at(land.gone(1) + 30, () -> {
            s.check(s.level.getBlockState(s.feet.offset(2, 0, 0)) == pressed.setValue(ButtonBlock.POWERED, false), "The upper one stays pressed");
            land.end();
        });
        s.at(land.gone(1) + 30 + RISEN_TICKS, () -> {
            for (int y = 0; y < 2; y++) {
                BlockState now = s.level.getBlockState(s.feet.offset(2, y, 0));
                s.check(now == pressed.setValue(ButtonBlock.POWERED, false), () -> "A button is " + now);
            }
            helper.succeed();
        });
    }

    /** An armour stand is not for the ground, his own wolves only wade in it, the cow goes under, and he himself stands on the roof. */
    @GameTest(template = "empty", batch = "oasis_building_bodies", timeoutTicks = 1000)
    public static void nobodyIsPressedIntoAWall(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        LivingEntity[] bodies = new LivingEntity[5];
        int roof = 4;
        s.at(0, () -> {
            s.user.put(-5, -5);
            s.user.summon();
            for (int x = 1; x <= 5; x++) {
                for (int z = -2; z <= 2; z++) {
                    set(s, x, 0, z, Blocks.OAK_PLANKS);
                    set(s, x, roof - 1, z, Blocks.STONE_BRICKS);
                }
            }
            ArmorStand stand = EntityType.ARMOR_STAND.create(s.level);
            stand.moveTo(Vec3.atBottomCenterOf(s.feet.offset(4, 1, 0)));
            s.remember(stand);
            s.check(s.level.addFreshEntity(stand), "No armour stand");
            bodies[0] = stand;
            bodies[1] = s.user.player;
            for (int i = 2; i < 4; i++) {
                Wolf wolf = s.mob(EntityType.WOLF, i == 2 ? 2 : 4, -1);
                wolf.setPos(wolf.getX(), s.feet.getY() + (i == 2 ? roof : 1), wolf.getZ());
                wolf.tame(s.user.player);
                bodies[i] = wolf;
            }
        });
        // Not sooner, or it would have smothered before the end.
        s.at(land.gone(3) + 1, () -> {
            bodies[4] = s.mob(EntityType.COW, 2, 1);
            bodies[4].setPos(bodies[4].getX(), s.feet.getY() + 1, bodies[4].getZ());
        });
        s.clientsFrom(1, 4 * STEP);
        land.pressedAt(3);
        s.at(land.gone(0), () -> s.user.put(4, roof, 1));
        IntConsumer nobodyIn = tick -> s.at(tick, () -> {
            for (int i = 0; i < 4; i++) {
                LivingEntity body = bodies[i];
                double inGround = i < 2 ? 0 : OasisSpec.DOMAIN_OWN_SIDE_BLOCKS + 0.01;
                AABB box = body.getBoundingBox();
                s.check(s.level.noBlockCollision(null, box.setMinY(box.minY + inGround).deflate(1.0E-4)), () -> "At tick " + tick
                        + " there is a block in " + body + ", who is at " + -s.depthOf(body));
            }
        });
        for (int row = 1; row <= 3; row++) {
            for (int i = -WAVE_TICKS; i <= 20; i++) {
                nobodyIn.accept(land.gone(row) + i);
            }
        }
        s.at(land.gone(1) + 20, () -> {
            s.check(Math.abs(s.depthOf(s.user.player) + roof - 1) < 0.01, () -> "He did not go down with the roof he stands on but is at "
                    + -s.depthOf(s.user.player));
            s.check(Math.abs(s.depthOf(bodies[0])) < 0.01, () -> "The floor is gone, and the armour stand is at " + -s.depthOf(bodies[0]));
            s.user.checkFollowed("going down with the roof");
        });
        int over = land.gone(3) + 60;
        s.at(over, () -> {
            s.check(s.depthOf(bodies[4]) > 0, () -> "The cow did not go through the roof but is at " + -s.depthOf(bodies[4]));
            land.check(3, 0, 0, Blocks.STONE_BRICKS, "three rows down");
            for (int i = 0; i < 4; i++) {
                LivingEntity body = bodies[i];
                double inGround = i < 2 ? 0 : OasisSpec.DOMAIN_OWN_SIDE_BLOCKS;
                s.check(Math.abs(s.depthOf(body) + 1 - inGround) < 0.05, () -> body + " is not on the roof but at " + -s.depthOf(body));
            }
            land.end();
        });
        for (int i = 1; i <= OUT_TICKS; i++) {
            nobodyIn.accept(over + i);
        }
        s.at(over + OUT_TICKS, () -> {
            land.checkAsBefore("after the end");
            for (LivingEntity body : bodies) {
                s.check(s.isFree(body), () -> body + " is left in a block at " + -s.depthOf(body));
            }
            for (int i = 0; i < 4; i++) {
                LivingEntity body = bodies[i];
                s.check(Math.abs(s.depthOf(body) + roof) < 0.05, () -> body + " was not taken up by the roof but is at " + -s.depthOf(body));
            }
            helper.succeed();
        });
    }

    /** The house rises without those who have left, and each of them was on its roof, a row lower: a guest, and he himself on a horse. */
    @GameTest(template = "empty", batch = "oasis_building_left", timeoutTicks = 600)
    public static void whoLeavesOnASunkRoofComesBackToAFreePlace(GameTestHelper helper) {
        Opened land = atTheHouse(helper);
        OasisScene s = land.s;
        int roof = 4;
        OasisScene.Actor[] guest = new OasisScene.Actor[1];
        AbstractHorse[] horse = new AbstractHorse[1];
        s.at(0, () -> guest[0] = s.player(-5, 5));
        land.pressedAt(3);
        s.at(land.gone(1), () -> {
            // The columns with the bed and the chest stay as they are.
            land.check(4, roof - 1, 0, Blocks.OAK_PLANKS, "under the guest");
            guest[0].put(4, roof, 0);
            for (int z = -2; z <= 0; z++) {
                land.check(1, roof - 1, z, Blocks.OAK_PLANKS, "under the horse");
                land.check(2, roof, z, Blocks.AIR, "beside the horse");
            }
            s.user.put(1, roof, -1);
            horse[0] = s.mob(EntityType.HORSE, 1, -1);
            horse[0].setTamed(true);
            horse[0].moveTo(s.user.player.position());
            s.check(s.user.player.startRiding(horse[0], true), "He does not ride");
        });
        s.at(land.gone(1) + 5, () -> guest[0].player.connection.onDisconnect(new DisconnectionDetails(Component.literal("The guest leaves"))));
        s.at(land.gone(1) + 10, () -> s.user.player.connection.onDisconnect(new DisconnectionDetails(Component.literal("He leaves"))));
        OasisScene.Actor[] back = new OasisScene.Actor[2];
        s.at(land.gone(1) + 10 + RISEN_TICKS, () -> {
            checkWhole(land, "after they have left");
            back[0] = s.back(guest[0]);
            back[1] = s.back(s.user);
        });
        s.at(land.gone(1) + 10 + RISEN_TICKS + 3, () -> {
            Entity ridden = back[1].player.getVehicle();
            s.check(ridden instanceof AbstractHorse, () -> "He sits on " + ridden);
            for (LivingEntity body : List.of(back[0].player, (LivingEntity) ridden)) {
                s.check(s.isFree(body), () -> body + " has come back into a block, at " + -s.depthOf(body));
                s.check(Math.abs(s.depthOf(body) + roof + 1) < 0.05, () -> body + " is not on the roof but at " + -s.depthOf(body));
            }
            s.check(s.isFree(back[1].player), () -> "The rider has come back into a block, at " + -s.depthOf(back[1].player));
            helper.succeed();
        });
    }

    // ---- every end

    private static void ends(GameTestHelper helper, Consumer<OasisScene> end) {
        Opened land = atTheHouse(helper);
        OasisScene s = land.s;
        land.pressedAt(3);
        s.at(land.gone(1), () -> {
            land.check(5, 3, -2, Blocks.OAK_PLANKS, "one row down");
            end.accept(s);
        });
        s.at(land.gone(1) + 3, () -> {
            if (OasisAddon.controller(s.user.player) != null) {
                s.user.letGo();
            }
        });
        s.at(land.gone(1) + 3 + RISEN_TICKS, () -> {
            s.check(!(OasisAddon.controller(s.user.player) instanceof OasisControllerEntity stand) || !stand.hasDomain(), "It is open still");
            checkWhole(land, "after the end");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_building_end_key", timeoutTicks = 600)
    public static void endedByTheKeyTheyRise(GameTestHelper helper) {
        ends(helper, s -> s.user.press(DOMAIN_MOVE, InputMethod.HOLD));
    }

    @GameTest(template = "empty", batch = "oasis_building_end_recall", timeoutTicks = 600)
    public static void recalledTheyRise(GameTestHelper helper) {
        ends(helper, s -> OasisAddon.OASIS.get().forceUnsummon(s.user.player, s.user.power()));
    }

    @GameTest(template = "empty", batch = "oasis_building_end_death", timeoutTicks = 600)
    public static void asHeDiesTheyRise(GameTestHelper helper) {
        ends(helper, s -> s.user.player.hurt(s.user.player.damageSources().fellOutOfWorld(), 1000));
    }

    @GameTest(template = "empty", batch = "oasis_building_end_logout", timeoutTicks = 600)
    public static void asHeLeavesTheyRise(GameTestHelper helper) {
        ends(helper, s -> s.user.player.connection.onDisconnect(new DisconnectionDetails(Component.literal("He leaves"))));
    }

    @GameTest(template = "empty", batch = "oasis_building_end_time", timeoutTicks = 600)
    public static void whenItsTimeIsUpTheyRise(GameTestHelper helper) {
        setting("domain", "domainDurationSeconds").set((STEP + WAVE_TICKS) / 20 + 1);
        ends(helper, s -> s.check(s.user.stand().hasDomain(), "It was over too soon"));
    }

    /** The chunk goes to its file with its list and is read from there, as after a server that was killed. */
    @GameTest(template = "empty", batch = "oasis_building_chunk", timeoutTicks = 1500)
    public static void aChunkThatWentInTheMiddleRisesWhenItIsBack(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        ChunkPos far = new ChunkPos(new ChunkPos(s.feet).x + 300, new ChunkPos(s.feet).z);
        BlockPos middle = far.getMiddleBlockPosition(s.feet.getY());
        Opened land = new Opened(s, middle);
        LevelChunk[] first = new LevelChunk[1];
        s.at(0, () -> {
            s.user.summon();
            s.level.setChunkForced(far.x, far.z, true);
            first[0] = s.level.getChunk(far.x, far.z);
            for (int y = 0; y < PILLAR.length; y++) {
                s.level.setBlock(middle.offset(1, y, 1), PILLAR[y].defaultBlockState(), PLACED);
            }
            s.level.setBlock(middle.below(), Blocks.STONE.defaultBlockState(), PLACED);
            // A door one block up: only its lower half is in the list as the chunk goes.
            s.level.setBlock(middle.offset(3, 0, 1), Blocks.BRICKS.defaultBlockState(), PLACED);
            s.level.setBlock(middle.offset(3, 1, 1), Blocks.OAK_DOOR.defaultBlockState(), PLACED);
            s.level.setBlock(middle.offset(3, 2, 1), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), PLACED);
        });
        int opened = 5;
        s.at(opened, () -> {
            for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-2, -1, -2), middle.offset(4, 8, 4))) {
                land.before.put(pos.immutable(), s.level.getBlockState(pos));
            }
            // He goes away again at once, or the chunk would stay with him.
            s.user.player.moveTo(Vec3.atBottomCenterOf(middle));
            s.check(s.user.stand().openDomain(), "No domain there");
            s.user.put(0, 0);
        });
        int down = opened + 2 * STEP + 20;
        s.at(down, () -> {
            s.check(s.level.getBlockState(middle.offset(1, 0, 1)).is(PILLAR[2]) && s.level.getBlockState(middle.offset(1, 3, 1)).isAir()
                    && s.level.getBlockState(middle.offset(3, 0, 1)).isAir(), "It did not sink");
            s.level.setChunkForced(far.x, far.z, false);
        });
        int gone = down + 400;
        s.at(gone, () -> {
            s.check(s.level.getChunkSource().getChunkNow(far.x, far.z) == null, "Setup: the chunk is still there");
            land.end();
        });
        s.at(gone + 10, () -> s.level.setChunkForced(far.x, far.z, true));
        s.at(gone + 80, () -> {
            LevelChunk again = s.level.getChunkSource().getChunkNow(far.x, far.z);
            s.check(again != null && again != first[0], "Setup: the chunk was not read from its file");
            land.checkAsBefore("read from its file");
            land.before.keySet().forEach(pos -> s.level.setBlock(pos, Blocks.AIR.defaultBlockState(), PLACED));
            again.removeData(OasisAddon.COLUMNS);
            s.level.setChunkForced(far.x, far.z, false);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_building_stop", timeoutTicks = 800)
    public static void aStoppingServerRaisesThemBeforeItSaves(GameTestHelper helper) {
        Opened land = atTheHouse(helper);
        OasisScene s = land.s;
        land.pressedAt(3);
        s.at(land.gone(2), () -> {
            land.check(5, 2, -2, Blocks.OAK_PLANKS, "two rows down");
            SunkenBuildings.onServerStopping(new ServerStoppingEvent(s.level.getServer()));
            checkWhole(land, "as the server saves");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_building_unsaid", timeoutTicks = 500)
    public static void aStandThatIsGoneWithoutAWordEndsItToo(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        Domain[] domain = new Domain[1];
        s.at(0, () -> {
            s.user.summon();
            pillar(s, 3, 0);
        });
        s.at(5, () -> {
            land.before.putAll(land.picture());
            domain[0] = made(s.user.stand(), s.user.player, s.feet);
            SunkenBuildings.begin(domain[0]);
        });
        int down = 5 + STEP + WAVE_TICKS;
        for (int i = 5; i < down; i++) {
            s.at(i, () -> SunkenBuildings.tick(domain[0]));
        }
        s.at(down, () -> {
            land.check(3, 0, 0, PILLAR[1], "one row down");
            s.user.stand().discard();
        });
        s.at(down + RISEN_TICKS, () -> {
            land.checkAsBefore("after the end");
            helper.succeed();
        });
    }

    // ---- rewinds

    private static WholeWorldSession marked(OasisScene s, boolean square) {
        WholeWorldRequest request = square ? WholeWorldRequest.of(OasisAddon.id("test"), null,
                new WholeWorldRequest.Square(s.level.dimension(), new ChunkPos(s.feet), 2)) : WholeWorldRequest.of(OasisAddon.id("test"), null);
        var mark = WorldHistory.openWholeWorld(s.level.getServer(), request);
        s.check(mark.opened(), () -> "No mark: " + mark.refusal());
        return mark.session();
    }

    /** As Requiem's zero rewinds its square, and says so itself. */
    private static boolean zeroed(OasisScene s, WholeWorldSession session, UUID... who) {
        var rewind = session.prepareRewind(RewindRequest.EVERYTHING.leaving(who).withoutWhatOthersGot());
        boolean done = rewind.ready() && rewind.run();
        RewindAppliedEvent.post(null, s.level, session.markGameTime(), new AABB(s.feet).inflate(40), OasisAddon.id("test"),
                rewind.request().untouched());
        return done;
    }

    /** What Requiem's zero and Bites the Dust do: the core brings the blocks and the lists of the chunks back. */
    private static void rewound(GameTestHelper helper, boolean square, int rowsThen, boolean endedBefore) {
        Opened land = atTheHouse(helper);
        OasisScene s = land.s;
        WholeWorldSession[] session = new WholeWorldSession[1];
        boolean[] done = new boolean[1];
        BlockState[] then = new BlockState[1];
        land.pressedAt(3);
        s.at(rowsThen == 0 ? 3 : land.gone(rowsThen) + 30, () -> session[0] = marked(s, square));
        int back = land.gone(2) + (endedBefore ? RISEN_TICKS : 0);
        s.at(land.gone(2), () -> {
            land.check(5, 2, -2, Blocks.OAK_PLANKS, "two rows down");
            if (endedBefore) {
                land.end();
            }
        });
        s.at(back, () -> {
            if (endedBefore) {
                land.checkAsBefore("after the end");
            }
            s.check(WorldHistory.runAtSafePoint(s.level.getServer(), () -> {
                if (square) {
                    done[0] = zeroed(s, session[0], s.user.player.getUUID());
                }
                else {
                    var rewind = session[0].prepareRewind(RewindRequest.EVERYTHING.leaving(s.user.player.getUUID()));
                    done[0] = rewind.ready() && rewind.run();
                }
                then[0] = s.level.getBlockState(s.feet.offset(5, 4 - rowsThen, -2));
            }), "The rewind was not taken");
        });
        s.at(back + RISEN_TICKS, () -> {
            session[0].close();
            s.check(done[0], "The world was not rewound");
            s.check(then[0].is(Blocks.OAK_PLANKS), () -> "The rewind brought " + then[0] + " where the roof was then");
            checkWhole(land, "after the rewind");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_building_zero_before", timeoutTicks = 1000)
    public static void aZeroToBeforeItBringsNothingTwice(GameTestHelper helper) {
        rewound(helper, true, 0, false);
    }

    @GameTest(template = "empty", batch = "oasis_building_zero_into", timeoutTicks = 1000)
    public static void aZeroIntoItLeavesNoHole(GameTestHelper helper) {
        rewound(helper, true, 1, true);
    }

    @GameTest(template = "empty", batch = "oasis_building_world", timeoutTicks = 1000)
    public static void aRewindOfTheWorldIntoItLeavesNoHole(GameTestHelper helper) {
        rewound(helper, false, 1, true);
    }

    /**
     * Somebody who does not go back keeps the block he has taken out of a pillar, so it is not in it again. In its place then stands
     * another block of the pillar, or stood one, and that one goes to its own.
     *
     * @param marked how many rows are gone at the mark
     * @param end whether the domain is over when he takes it, and all of them are back; else one row is gone
     * @param row which he takes
     */
    private static void zeroForAllButOne(GameTestHelper helper, int marked, boolean end, int row) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        WholeWorldSession[] session = new WholeWorldSession[1];
        boolean[] done = new boolean[1];
        s.at(0, () -> {
            s.user.put(-5, -5);
            s.user.summon();
            land.invite(3, 2);
            land.guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            pillar(s, 3, 0);
            // In soft ground nobody could pick it up.
            for (int x = 1; x <= 5; x++) {
                for (int z = -2; z <= 2; z++) {
                    s.place(s.feet.offset(x, -1, z), Blocks.OBSIDIAN);
                }
            }
        });
        land.pressedAt(3);
        s.at(marked == 0 ? 3 : land.gone(marked) + 10, () -> session[0] = marked(s, true));
        int mined = end ? land.gone(marked) + 20 + RISEN_TICKS : land.gone(1);
        if (end) {
            s.at(land.gone(marked) + 20, land::end);
        }
        s.at(mined, () -> {
            BlockPos place = s.feet.offset(3, end ? row : row - 1, 0);
            s.check(s.level.getBlockState(place).is(PILLAR[row]) && land.guest.gameMode.destroyBlock(place), "He could not mine it");
            // It may fall on the pillar or beside it, and chance is not what this is about.
            items(s, s.feet).forEach(item -> {
                item.setPos(land.guest.position());
                item.setDeltaMovement(Vec3.ZERO);
            });
        });
        s.at(mined + 25, () -> {
            items(s, s.feet).forEach(item -> item.playerTouch(land.guest));
            s.check(land.guest.getInventory().countItem(PILLAR[row].asItem()) == 1, "He could not take it");
        });
        s.at(mined + 30, () -> s.check(WorldHistory.runAtSafePoint(s.level.getServer(),
                () -> done[0] = zeroed(s, session[0], s.user.player.getUUID(), land.guest.getUUID())), "The rewind was not taken"));
        s.at(mined + 30 + RISEN_TICKS, () -> {
            session[0].close();
            s.check(done[0], "The world was not rewound");
            s.check(land.guest.getInventory().countItem(PILLAR[row].asItem()) == 1, "He has lost it");
            for (int y = 0; y < PILLAR.length; y++) {
                land.check(3, y, 0, y == row ? Blocks.AIR : PILLAR[y], "after the zero");
            }
            land.checkNothingLies("after the zero");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_building_zero_stays", timeoutTicks = 1000)
    public static void aZeroLeavesNoSunkBlockWhereSomebodyWhoStaysHasMined(GameTestHelper helper) {
        zeroForAllButOne(helper, 0, false, 3);
    }

    @GameTest(template = "empty", batch = "oasis_building_zero_stays_up", timeoutTicks = 1000)
    public static void aZeroIntoItLeavesNoRisenBlockWhereSomebodyWhoStaysHasMined(GameTestHelper helper) {
        zeroForAllButOne(helper, 2, true, 3);
    }

    /** At the mark it was in the ground, so no place of the world tells of it. */
    @GameTest(template = "empty", batch = "oasis_building_zero_stays_list", timeoutTicks = 1000)
    public static void aZeroIntoItDoesNotGiveAgainWhatSomebodyWhoStaysHasMined(GameTestHelper helper) {
        zeroForAllButOne(helper, 2, true, 0);
    }

    /** What Mandom does: it writes the blocks back as they were at the end of a tick, says so, and knows of no list. */
    private static void writtenBack(OasisScene s, Map<BlockPos, BlockState> then, long point) {
        s.check(WorldHistory.runAtSafePoint(s.level.getServer(), () -> {
            then.forEach((pos, state) -> SilentBlocks.set(s.level, pos, state));
            RewindAppliedEvent.post(null, s.level, point, new AABB(s.feet).inflate(160), OasisAddon.id("test"));
        }), "The rewind was not taken");
    }

    @GameTest(template = "empty", batch = "oasis_building_mandom", timeoutTicks = 1000)
    public static void aRewindOfTheBlocksAloneIsFollowed(GameTestHelper helper) {
        Opened land = atTheHouse(helper);
        OasisScene s = land.s;
        Map<BlockPos, BlockState> then = new HashMap<>();
        long[] point = new long[1];
        land.pressedAt(3);
        s.at(land.gone(2) - 40, () -> {
            land.check(5, 3, -2, Blocks.OAK_PLANKS, "one row down");
            then.putAll(land.picture());
            point[0] = s.level.getGameTime();
        });
        s.at(land.gone(2), () -> {
            land.check(5, 2, -2, Blocks.OAK_PLANKS, "two rows down");
            writtenBack(s, then, point[0]);
        });
        s.at(land.gone(2) + RISEN_TICKS, () -> {
            s.check(!s.user.stand().hasDomain(), "The rewind left it open");
            land.checkAsBefore("after a rewind from two rows to one");
            writtenBack(s, then, point[0]);
        });
        s.at(land.gone(2) + 2 * RISEN_TICKS, () -> {
            checkWhole(land, "after a rewind of the end itself");
            helper.succeed();
        });
    }

    private static AreaLabel label() {
        return new AreaLabel(UUID.randomUUID(), OasisAddon.id("test"), null, new CompoundTag());
    }

    private static final AreaRules NOBODY_MOVES = new AreaRules() {
        @Override
        public boolean leavesEntity(Entity entity) {
            return true;
        }
    };

    /** @param answer gets what came of it: the core catches whatever is thrown there */
    private static void write(OasisScene s, Supplier<AreaPlan> plan, AreaLabel label, AreaWritten[] answer) {
        answer[0] = null;
        s.check(WorldHistory.runAtSafePoint(s.level.getServer(), () -> answer[0] = plan.get().write(label)), "The write was not taken");
    }

    private static void checkWritten(OasisScene s, AreaWritten[] answer) {
        s.check(answer[0] != null && answer[0].written() && answer[0].counts().blocksChanged() > 0, () -> "The place was not written: " + answer[0]);
    }

    /** The core's own rewind of a place to a moment of the recent past: from two rows to one, and into the domain when it is over. */
    @GameTest(template = "empty", batch = "oasis_building_moment", timeoutTicks = 1200)
    public static void aMomentOfAnAreaIsFollowed(GameTestHelper helper) {
        Opened land = atTheHouse(helper);
        OasisScene s = land.s;
        AreaShape shape = new AreaShape(s.feet, 7, 12, 2);
        AreaWritten[] answer = new AreaWritten[1];
        long[] oneRow = new long[1];
        s.at(0, () -> {
            // The core keeps the past round those who are on the server's list.
            land.invite(-5, 5);
            REMEMBERED.add(land.guest.getUUID());
        });
        Runnable toOneRow = () -> write(s,
                () -> AreaHistory.planMoment(s.level, shape, (int) (s.level.getGameTime() - oneRow[0]), NOBODY_MOVES), label(), answer);
        land.pressedAt(3);
        s.at(land.gone(1) + 40, () -> oneRow[0] = s.level.getGameTime());
        s.at(land.gone(2), () -> {
            land.check(5, 2, -2, Blocks.OAK_PLANKS, "two rows down");
            toOneRow.run();
        });
        for (int i = 1; i <= 2; i++) {
            String when = i == 1 ? "after a rewind from two rows to one" : "after a rewind into the domain that is over";
            boolean last = i == 2;
            s.at(land.gone(2) + i * RISEN_TICKS, () -> {
                checkWritten(s, answer);
                land.checkAsBefore(when);
                if (last) {
                    checkWhole(land, when);
                    helper.succeed();
                }
                else {
                    toOneRow.run();
                }
            });
        }
    }

    @GameTest(template = "empty", batch = "oasis_building_area", timeoutTicks = 1200)
    public static void anAreaTakenBackIsFollowed(GameTestHelper helper) {
        noted(helper, 2);
    }

    /** Of each door only the lower half is in the list then. */
    @GameTest(template = "empty", batch = "oasis_building_area_doors", timeoutTicks = 1200)
    public static void anAreaTakenBackLeavesNoHalfDoor(GameTestHelper helper) {
        noted(helper, 1);
    }

    /** A noted place is written when so many rows are gone, and that write is undone: nobody says of what moment either is. */
    private static void noted(GameTestHelper helper, int rows) {
        Opened land = atTheHouse(helper);
        OasisScene s = land.s;
        AreaShape shape = new AreaShape(s.feet, 7, 12, 2);
        AreaLabel note = label();
        AreaLabel noted = label();
        AreaWritten[] answer = new AreaWritten[1];
        s.at(2, () -> {
            AreaRefusal refusal = AreaHistory.note(s.level, shape, note);
            s.check(refusal == AreaRefusal.NONE, () -> "The place was not noted: " + refusal);
        });
        land.pressedAt(3);
        s.at(land.gone(rows), () -> {
            land.check(5, 4 - rows, -2, Blocks.OAK_PLANKS, "as it is written");
            write(s, () -> AreaHistory.planNote(s.level.getServer(), note.id(), NOBODY_MOVES), noted, answer);
        });
        s.at(land.gone(rows) + 2, () -> {
            checkWritten(s, answer);
            land.checkAsBefore("as the noted place is written");
            land.end();
        });
        s.at(land.gone(rows) + 2 + RISEN_TICKS, () -> {
            land.checkAsBefore("after a noted place was written");
            write(s, () -> AreaHistory.planUndo(s.level.getServer(), noted.id(), NOBODY_MOVES), label(), answer);
        });
        s.at(land.gone(rows) + 2 + 3 * RISEN_TICKS, () -> {
            checkWritten(s, answer);
            checkWhole(land, "after that write was undone");
            AreaHistory.forgetNote(s.level.getServer(), note.id());
            helper.succeed();
        });
    }

    // ---- what it costs

    /** Forty by forty, sixteen high, a floor in every fourth row and a wall in every fifth: as full as a domain gets. */
    @GameTest(template = "empty", batch = "oasis_building_cost", timeoutTicks = 1200)
    public static void aFullDomainKeepsToItsBudget(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Opened land = new Opened(s);
        Domain[] domain = new Domain[1];
        Map<BlockPos, BlockState> were = new HashMap<>();
        int side = OasisSpec.DOMAIN_SIDE_BLOCKS;
        int high = OasisSpec.BUILDING_HEIGHT_BLOCKS - 1;
        BlockPos corner = s.feet.offset(-side / 2, 0, -side / 2);
        long[] most = new long[2];
        long[] all = new long[2];
        int[] mostWrites = new int[2];
        s.at(0, () -> {
            s.user.summon();
            for (int x = 0; x < side; x++) {
                for (int z = 0; z < side; z++) {
                    for (int y = 0; y < high; y++) {
                        Block block = y % 4 == 3 ? Blocks.OAK_PLANKS : x % 5 == 0 || z % 5 == 0 ? Blocks.STONE_BRICKS : Blocks.AIR;
                        were.put(corner.offset(x, y, z), block.defaultBlockState());
                        s.place(corner.offset(x, y, z), block);
                    }
                }
            }
            s.user.put(0, high, 0);
        });
        int since = 10;
        s.at(since, () -> {
            domain[0] = made(s.user.stand(), s.user.player, s.feet);
            SunkenBuildings.begin(domain[0]);
        });
        IntConsumer measure = phase -> {
            silentWrites = 0;
            long begun = System.nanoTime();
            if (phase == 0) {
                SunkenBuildings.tick(domain[0]);
            }
            else {
                SunkenBuildings.onLevelTick(new LevelTickEvent.Post(() -> true, s.level));
            }
            long took = System.nanoTime() - begun;
            most[phase] = Math.max(most[phase], took);
            all[phase] += took;
            mostWrites[phase] = Math.max(mostWrites[phase], silentWrites);
        };
        int down = since + 3 * STEP - 10;
        for (int i = since; i < down; i++) {
            int tick = i;
            s.at(i, () -> {
                // The first row warms the server up.
                if (tick == since + 2 * STEP - 20) {
                    most[0] = all[0] = 0;
                }
                measure.accept(0);
            });
        }
        s.at(down, () -> {
            were.forEach((pos, state) -> s.check(pos.getY() < corner.getY() + 2 || s.level.getBlockState(pos.below(2)) == state,
                    () -> "At " + pos.subtract(corner) + " something did not go down"));
            SunkenBuildings.end(domain[0]);
        });
        for (int i = down; i < down + 100; i++) {
            s.at(i, () -> measure.accept(1));
        }
        s.at(down + 100, () -> {
            OasisAddon.LOGGER.info("A full domain: the second row at most {} us and {} writes a tick, {} us in all; back up at most {} us and {} writes, {} us in all",
                    most[0] / 1000, mostWrites[0], all[0] / 1000, most[1] / 1000, mostWrites[1], all[1] / 1000);
            were.forEach((pos, state) -> s.check(s.level.getBlockState(pos) == state, () -> "At " + pos.subtract(corner) + " is "
                    + s.level.getBlockState(pos) + " and not " + state));
            int limit = OasisSpec.BUILDING_WRITES_PER_TICK + OasisSpec.BUILDING_HEIGHT_BLOCKS;
            s.check(mostWrites[0] > 0 && mostWrites[0] <= limit && mostWrites[1] > 0 && mostWrites[1] <= limit,
                    () -> "In one tick it wrote " + mostWrites[0] + " blocks down and " + mostWrites[1] + " up");
            helper.succeed();
        });
    }
}
