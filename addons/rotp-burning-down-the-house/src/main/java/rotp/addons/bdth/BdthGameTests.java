package rotp.addons.bdth;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Collectors;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.thread.ProcessorHandle;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.bdth.computer.GhostComputerService;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.addons.bdth.item.GhostFoodItem;
import rotp.addons.bdth.item.GhostItem;
import rotp.addons.bdth.menu.GhostPocketMenu;
import rotp.addons.bdth.network.BdthPayloads;
import rotp.addons.bdth.room.GhostRoomBuilder;
import rotp.addons.bdth.room.GhostRoomService;
import rotp.addons.bdth.room.GhostRoomWorldData;
import rotp.addons.bdth.room.GhostCrackRecords;
import rotp.addons.bdth.room.GhostCracks;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.dimension.DimensionType;
import rotp.addons.bdth.room.GhostTransitions;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(BdthAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BdthGameTests {
    private static final short KEY = 1;

    private BdthGameTests() {}

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 40)
    public static void registersStandAbilitiesAndDimension(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer owner = scene.user("bdth-reg", true);
        StandPower power = StandPower.get(owner);
        check(helper, power.getPowerType() == BdthAddon.BURNING_DOWN_THE_HOUSE.get() && !power.isSummoned(), "Stand not granted");
        int[] cooldowns = {40, 0, 40, 10, 0, 5, 5};
        for (int i = 0; i < BdthAddon.ABILITIES.size(); ++i) {
            String name = BdthAddon.ABILITIES.get(i);
            check(helper, power.getAbility(name) != null, "Ability missing from moveset: " + name);
            check(helper, power.getAbility(name).getCooldown(power, 0) == cooldowns[i],
                    "Wrong cooldown for " + name + ": " + power.getAbility(name).getCooldown(power, 0));
        }
        check(helper, !BdthAddon.BURNING_DOWN_THE_HOUSE.get().summon(owner, power), "A bodiless Stand must not summon");
        // the game test server bakes no datapack dimensions, but it loads their dimension types
        DimensionType ghostType = helper.getLevel().registryAccess().registryOrThrow(Registries.DIMENSION_TYPE)
                .get(BdthAddon.id("ghost_room"));
        check(helper, ghostType != null && ghostType.fixedTime().orElse(-1L) == 18000L && !ghostType.hasSkyLight()
                && ghostType.hasCeiling() && ghostType.ambientLight() == 0.25F, "Ghost room dimension type missing or wrong");
        check(helper, GhostObjectType.values().length == 12 && BdthAddon.ghostItem(GhostObjectType.PIANO).getDefaultMaxStackSize() == 1,
                "Ghost items wrong");
        try {
            checkGhostItemVariation(helper, owner);
            checkGhostScanCoordinates(helper, owner);
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 80)
    public static void openReplaceAndCloseCrackThroughInput(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer owner = scene.user("bdth-crack", true);
        BlockPos wall = scene.wall(1, 3);
        BlockPos otherWall = scene.wall(4, 3);
        owner.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 0))));
        scene.aim(owner, new ActionTarget(wall, Direction.NORTH));
        check(helper, scene.press(owner, BdthAddon.OPEN_CRACK), "Open Crack input refused");
        check(helper, scene.cracks(owner).size() == 1, "Open Crack spawned " + scene.cracks(owner).size());
        check(helper, StandPower.get(owner).getAbilityCooldown(BdthAddon.OPEN_CRACK) == 40, "Open Crack cooldown");
        GhostCrackEntity first = scene.cracks(owner).get(0);
        // a wall seen from above is refused with no crack
        scene.aim(owner, new ActionTarget(wall.above(), Direction.UP));
        StandPower.get(owner).setAbilityCooldown(BdthAddon.OPEN_CRACK, 0);
        check(helper, !scene.gateAdmits(owner, BdthAddon.OPEN_CRACK), "Open Crack admitted a floor face");
        scene.aim(owner, new ActionTarget(otherWall, Direction.NORTH));
        check(helper, scene.press(owner, BdthAddon.OPEN_CRACK), "Second Open Crack refused");
        List<GhostCrackEntity> after = scene.cracks(owner);
        check(helper, after.size() == 1 && after.get(0) != first && first.isRemoved(), "The old endpoint was not replaced");
        GhostCrackRecords rooms = GhostCrackRecords.get(helper.getLevel().getServer());
        check(helper, after.get(0).getUUID().equals(rooms.getActiveCrack(owner.getUUID())), "Active crack record");
        check(helper, scene.press(owner, BdthAddon.CLOSE_CRACK), "Close Crack input refused");
        check(helper, scene.cracks(owner).isEmpty() && GhostUserData.get(owner).getCrack() == null
                && rooms.getActiveCrack(owner.getUUID()) == null, "Close Crack left an endpoint or a record");

        try {
            GhostCrackEntity supported = GhostCracks.open(owner, wall, Direction.NORTH);
            check(helper, supported != null, "Could not open the supported exterior crack");
            checkCrackSupport(supported);
            check(helper, !supported.isRemoved(), "An exterior crack on a valid wall closed");

            ServerLevel level = owner.serverLevel();
            level.setBlockAndUpdate(wall.above(), Blocks.AIR.defaultBlockState());
            checkCrackSupport(supported);
            boolean removedAfterUpperBreak = supported.isRemoved();

            level.setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
            GhostCrackEntity lowerSlab = GhostCracks.open(owner, wall, Direction.NORTH);
            check(helper, lowerSlab != null, "Could not open the crack for the lower slab fixture");
            level.setBlockAndUpdate(wall, Blocks.STONE_SLAB.defaultBlockState());
            checkCrackSupport(lowerSlab);
            boolean removedAfterLowerSlab = lowerSlab.isRemoved();

            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            GhostCrackEntity blockedFront = GhostCracks.open(owner, wall, Direction.NORTH);
            check(helper, blockedFront != null, "Could not open the crack for the blocked fixture");
            level.setBlockAndUpdate(wall.above().north(), Blocks.STONE.defaultBlockState());
            checkCrackSupport(blockedFront);
            check(helper, removedAfterUpperBreak && removedAfterLowerSlab && blockedFront.isRemoved(),
                    "P-BDTH-03 crack stayed after invalid upper support, lower support, or front space");
        }
        finally {
            GhostCracks.close(owner);
            scene.close();
        }
        helper.succeed();
    }

    // A crack opens in a wall within 10 blocks at size 1; the user's body size scales that reach.
    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 40)
    public static void openCrackReachesByTheUsersBodySize(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            ServerPlayer owner = scene.user("bdth-size", true);
            BlockPos wall = scene.wall(1, 3);
            scene.aim(owner, new ActionTarget(wall, Direction.NORTH));
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                owner.getAttribute(Attributes.SCALE).setBaseValue(size);
                owner.moveTo(Vec3.atBottomCenterOf(wall).add(0.0D, 7.5D, 0.0D));
                boolean near = scene.gateAdmits(owner, BdthAddon.OPEN_CRACK);
                owner.moveTo(Vec3.atBottomCenterOf(wall).add(0.0D, 12.5D, 0.0D));
                boolean far = scene.gateAdmits(owner, BdthAddon.OPEN_CRACK);
                check(helper, near == (size >= 1.0D) && far == (size > 1.0D), "At size " + size
                        + " Open Crack took a wall about 8 blocks off: " + near + ", about 13 blocks off: " + far);
            }
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    private static void checkCrackSupport(GhostCrackEntity crack) {
        crack.tickCount = 20;
        crack.tick();
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, batch = "bdth_range_nullification",
            timeoutTicks = 60)
    public static void rangeNullificationClosesForeignCracksAndPendingEntry(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerLevel level = helper.getLevel();
        BdthCreatureVisitGameTests.fixtureGhostLevel(level);
        ServerPlayer caster = scene.user("bdth-field-cast", true);
        ServerPlayer owner = scene.user("bdth-field-own", true);
        ServerPlayer guest = scene.user("bdth-field-guest", false);
        GhostCrackEntity roomExit = GhostCrackEntity.create(level, owner.getUUID(), scene.wall(2, 3),
                Direction.NORTH, true);
        boolean[] casterFinished = {false};
        try {
            GhostCrackEntity foreign = GhostCracks.open(owner, scene.wall(1, 3), Direction.NORTH);
            GhostCrackEntity own = GhostCracks.open(caster, scene.wall(4, 3), Direction.NORTH);
            check(helper, foreign != null && own != null && level.addFreshEntity(roomExit), "Fixture cracks did not spawn");
            owner.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, -4))));
            guest.moveTo(foreign.getFrontPos());
            caster.moveTo(own.getFrontPos());
            GhostUserData.get(owner).toggleInvited(guest.getUUID());
            GhostRoomService.useCrack(foreign, guest);
            check(helper, GhostTransitions.isInTransition(guest), "Fixture guest did not begin entering");
            check(helper, GhostTransitions.start(caster, Direction.SOUTH, () -> casterFinished[0] = true),
                    "Fixture caster did not begin a squeeze");

            Vec3 centre = foreign.position().lerp(own.position(), 0.5D).add(0, 0.8D, 0);
            StandNullificationEvent.post(caster, centre, 2.25D, BdthAddon.id("gametest_range_nullification"));

            GhostCrackRecords cracks = GhostCrackRecords.get(level.getServer());
            check(helper, foreign.isRemoved() && cracks.getActiveCrack(owner.getUUID()) == null
                    && GhostUserData.get(owner).getCrack() == null, "Foreign endpoint or its active record survived");
            check(helper, !GhostTransitions.isInTransition(guest), "The guest's pending entry was not canceled");
            check(helper, !own.isRemoved() && own.getUUID().equals(cracks.getActiveCrack(caster.getUUID()))
                    && GhostTransitions.isInTransition(caster), "The caster's own endpoint or squeeze ended");
            check(helper, !roomExit.isRemoved(), "A built room lost its exit");
        }
        catch (RuntimeException failure) {
            scene.close();
            throw failure;
        }
        finally {
            GhostCracks.close(owner);
            GhostCracks.close(caster);
            roomExit.discard();
        }
        helper.runAfterDelay(GhostTransitions.SQUASH_TICKS + 3, () -> {
            try {
                check(helper, guest.level() == level && casterFinished[0], "The wrong pending squeeze finished");
            }
            finally {
                scene.close();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 100)
    public static void roomBuildRestockPermissionsAndSqueeze(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer owner = scene.user("bdth-owner", true);
        ServerPlayer guest = scene.user("bdth-guest", false);
        ServerPlayer outsider = scene.user("bdth-out", false);
        ServerLevel level = helper.getLevel();
        BlockPos wall = scene.wall(1, 3);
        Vec3 front = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 2)));
        owner.moveTo(front);
        outsider.moveTo(front.add(-0.5, 0, 0));
        scene.aim(owner, new ActionTarget(wall, Direction.NORTH));
        check(helper, scene.press(owner, BdthAddon.OPEN_CRACK), "Open Crack refused");
        GhostCrackEntity crack = scene.cracks(owner).get(0);

        // the 1.16 permission: an online owner holding the Stand and his current invitations
        check(helper, !GhostRoomService.canEnter(level.getServer(), owner.getUUID(), guest), "An uninvited guest may enter");
        GhostUserData.get(owner).toggleInvited(guest.getUUID());
        check(helper, GhostRoomService.canEnter(level.getServer(), owner.getUUID(), guest)
                && GhostRoomService.canEnter(level.getServer(), owner.getUUID(), owner), "Invitation not honoured");
        GhostUserData.get(owner).toggleInvited(guest.getUUID());
        check(helper, !GhostRoomService.mayStay(level.getServer(), owner.getUUID(), guest), "A revoked guest may stay");
        GhostRoomService.useCrack(crack, outsider);
        check(helper, !GhostTransitions.isInTransition(outsider), "An outsider started through the crack");

        // the squeeze: one at a time, and dropped when its player leaves the server before it ends
        boolean[] finished = new boolean[2];
        check(helper, GhostTransitions.start(owner, Direction.SOUTH, () -> finished[0] = true), "Squeeze refused");
        check(helper, !GhostTransitions.start(owner, Direction.SOUTH, () -> finished[0] = false), "Second squeeze accepted");
        check(helper, GhostTransitions.start(outsider, Direction.SOUTH, () -> finished[1] = true), "Outsider squeeze refused");
        level.getServer().getPlayerList().remove(outsider);

        // the room shell, its one exit and 15 objects, then a restock of only the missing loose objects
        BlockPos origin = helper.absolutePos(new BlockPos(0, 40, 0));
        GhostRoomBuilder.build(level, origin, owner.getUUID());
        AABB bounds = GhostRoomBuilder.getBounds(origin);
        List<GhostObjectEntity> objects = level.getEntitiesOfClass(GhostObjectEntity.class, bounds);
        int exits = level.getEntitiesOfClass(GhostCrackEntity.class, bounds, GhostCrackEntity::isRoomExit).size();
        check(helper, objects.size() == 15 && exits == 1, "Room build: " + objects.size() + " objects, " + exits + " exits");
        check(helper, level.getBlockState(origin).is(BdthAddon.GHOST_FLOOR_A.get())
                && level.getBlockState(origin.offset(1, 0, 0)).is(BdthAddon.GHOST_FLOOR_B.get())
                && level.getBlockState(origin.offset(0, 1, 0)).is(BdthAddon.GHOST_WALL.get())
                && level.getBlockState(origin.offset(8, 4, 8)).isAir(), "Room shell wrong");
        for (GhostObjectEntity object : objects) {
            GhostObjectType type = object.getGhostType();
            if (type == GhostObjectType.CHOCOLATE || type == GhostObjectType.BOOK || type == GhostObjectType.PIANO) {
                object.discard();
            }
        }
        int restocked = GhostRoomBuilder.restock(level, origin);
        int afterRestock = level.getEntitiesOfClass(GhostObjectEntity.class, bounds).size();
        check(helper, restocked == 2 && afterRestock == 14, "Restock put back " + restocked + ", room has " + afterRestock);
        check(helper, GhostRoomBuilder.restock(level, origin) == 0, "A second restock spawned again");

        helper.runAfterDelay(GhostTransitions.SQUASH_TICKS + 3, () -> {
            check(helper, finished[0] && !finished[1], "Squeeze finish: owner " + finished[0] + ", departed " + finished[1]);
            level.getEntitiesOfClass(GhostObjectEntity.class, bounds).forEach(GhostObjectEntity::discard);
            level.getEntitiesOfClass(GhostCrackEntity.class, bounds).forEach(GhostCrackEntity::discard);
            scene.close();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 40)
    public static void pocketFoodAndComputerAuthority(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer owner = scene.user("bdth-pocket", true);
        GhostUserData data = GhostUserData.get(owner);
        GhostPocketMenu menu = new GhostPocketMenu(1, owner.getInventory(), data.getPocket());
        Inventory inventory = owner.getInventory();
        inventory.setItem(0, new ItemStack(Items.DIRT));
        inventory.setItem(1, new ItemStack(BdthAddon.ghostItem(GhostObjectType.BOOK)));
        int dirtSlot = 27 + 27;
        int bookSlot = dirtSlot + 1;
        menu.quickMoveStack(owner, dirtSlot);
        menu.quickMoveStack(owner, bookSlot);
        check(helper, data.getPocket().countStacks() == 1 && data.getPocket().getItem(0).is(BdthAddon.ghostItem(GhostObjectType.BOOK))
                && inventory.getItem(0).is(Items.DIRT) && inventory.getItem(1).isEmpty(), "Quick move admitted the wrong stacks");
        menu.setCarried(new ItemStack(Items.DIRT));
        menu.clicked(1, 0, ClickType.PICKUP, owner);
        check(helper, data.getPocket().getItem(1).isEmpty() && menu.getCarried().is(Items.DIRT), "A click placed dirt in the pocket");
        menu.setCarried(ItemStack.EMPTY);

        ItemStack chocolate = new ItemStack(BdthAddon.ghostItem(GhostObjectType.CHOCOLATE));
        int food = owner.getFoodData().getFoodLevel();
        ItemStack left = chocolate.getItem().finishUsingItem(chocolate, owner.level(), owner);
        check(helper, left == chocolate && chocolate.getCount() == 1 && owner.getFoodData().getFoodLevel() == food
                && owner.getCooldowns().isOnCooldown(chocolate.getItem()), "Ghost food fed, was used up or set no cooldown");
        check(helper, GhostFoodItem.RE_EAT_COOLDOWN == 40, "Re-eat cooldown");

        boolean repliedToRapidQuery;
        try {
            check(helper, !GhostComputerService.handleQuery(owner, "players") && readComputerLines(owner).isEmpty(),
                    "A query without a computer session was answered");
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BdthAddon.ghostItem(GhostObjectType.COMPUTER)));
            owner.getItemInHand(InteractionHand.MAIN_HAND).use(owner.level(), owner, InteractionHand.MAIN_HAND);
            check(helper, GhostComputerService.handleQuery(owner, "time")
                    && matchesComputerLine(readComputerLines(owner), "time"), "The open computer did not answer");
            GhostComputerService.handleQuery(owner, "help");
            repliedToRapidQuery = matchesComputerLine(readComputerLines(owner), "too_fast");
        }
        catch (RuntimeException failure) {
            scene.close();
            throw failure;
        }
        ComputerStructureFixture village = seedComputerStructure(helper, owner);
        helper.testInfo.addListener(new SceneCleanup(scene, village::close));
        boolean[] acknowledgedSearch = {false};
        List<Component> result = new ArrayList<>();
        helper.startSequence()
                .thenIdle((int) GhostComputerService.QUERY_INTERVAL_TICKS)
                .thenExecute(() -> {
                    check(helper, GhostComputerService.handleQuery(owner, "structure village"), "The query interval did not recover");
                    List<Component> lines = readComputerLines(owner);
                    acknowledgedSearch[0] = matchesComputerLine(lines, "structure_searching");
                    if (!acknowledgedSearch[0]) {
                        result.addAll(lines);
                    }
                })
                .thenWaitUntil(() -> {
                    result.addAll(readComputerLines(owner));
                    check(helper, matchesComputerLine(result, "structure_found"), "The exterior lookup did not locate the village fixture");
                    Object[] args = ((TranslatableContents) result.getFirst().getContents()).getArgs();
                    check(helper, args[1].equals(village.locatePos().getX()) && args[2].equals(village.locatePos().getZ()),
                            "The exterior lookup returned the wrong coordinates");
                })
                .thenIdle((int) GhostComputerService.QUERY_INTERVAL_TICKS)
                .thenExecute(() -> {
                    check(helper, GhostComputerService.handleQuery(owner, "structure village"), "Structure cooldown query was not answered");
                    boolean reportedCooldown = matchesComputerLine(readComputerLines(owner), "busy");
                    owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    check(helper, !GhostComputerService.handleQuery(owner, "players") && readComputerLines(owner).isEmpty(),
                            "A query was answered after the computer was put away");
                    check(helper, acknowledgedSearch[0] && reportedCooldown && repliedToRapidQuery,
                            "P-BDTH-01 pending reply=" + acknowledgedSearch[0] + ", cooldown reply=" + reportedCooldown
                                    + ", P-BDTH-03 rate-limit reply=" + repliedToRapidQuery);
                })
                .thenSucceed();
    }

    private static ComputerStructureFixture seedComputerStructure(GameTestHelper helper, ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        var chunks = level.getChunkSource();
        var generator = chunks.getGenerator();
        var state = chunks.getGeneratorState();
        var village = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(BuiltinStructures.VILLAGE_PLAINS);
        var placement = (RandomSpreadStructurePlacement) state.getPlacementsForStructure(village).getFirst();
        ChunkPos center = owner.chunkPosition();
        ChunkPos candidate = placement.getPotentialStructureChunk(state.getLevelSeed(), center.x, center.z);
        StructureStart start = village.value().generate(level.registryAccess(), generator, generator.getBiomeSource(),
                chunks.randomState(), level.getStructureManager(), state.getLevelSeed(), candidate,
                0, level, village.value().biomes()::contains);
        check(helper, start.isValid(), "Could not create a village start for the exterior lookup fixture");
        ChunkAccess chunk = level.getChunk(candidate.x, candidate.z, ChunkStatus.STRUCTURE_STARTS);
        if (chunk instanceof ImposterProtoChunk wrapper) {
            chunk = wrapper.getWrapped();
        }
        Map<Structure, StructureStart> previous = Map.copyOf(chunk.getAllStarts());
        TicketType<ChunkPos> ticket = TicketType.create("bdth_gametest_structure", Comparator.comparingLong(ChunkPos::toLong));
        int distance = ChunkLevel.byStatus(ChunkStatus.FULL) - ChunkLevel.byStatus(ChunkStatus.STRUCTURE_STARTS);
        chunks.addRegionTicket(ticket, candidate, distance, candidate);
        chunk.setStartForStructure(village.value(), start);
        level.onStructureStartsAvailable(chunk);
        return new ComputerStructureFixture(level, chunk, previous, ticket, distance, placement.getLocatePos(candidate));
    }

    private record ComputerStructureFixture(ServerLevel level, ChunkAccess chunk, Map<Structure, StructureStart> previous,
            TicketType<ChunkPos> ticket, int distance, BlockPos locatePos) {
        void close() {
            chunk.setAllStarts(previous);
            level.onStructureStartsAvailable(chunk);
            level.getChunkSource().removeRegionTicket(ticket, chunk.getPos(), distance, chunk.getPos());
        }
    }

    private static List<Component> readComputerLines(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.flushOutbound();
        List<Component> lines = new ArrayList<>();
        for (Object sent = channel.readOutbound(); sent != null; sent = channel.readOutbound()) {
            if (sent instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof BdthPayloads.ComputerResult result) {
                lines.addAll(result.lines());
            }
        }
        return lines;
    }

    private static boolean matchesComputerLine(List<Component> lines, String key) {
        return lines.size() == 1 && lines.getFirst().getContents() instanceof TranslatableContents text
                && text.getKey().equals("computer.burningdownthehouse." + key);
    }

    // King Crimson's Epitaph room ticks copies (EntitySimulations), loaded from their entity's saved data under a UUID of
    // their own and never in the level, and replays their removal on the real entity: a copy of the active crack is no
    // stale endpoint. One that is no copy and that the record does not name still is.
    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 40)
    public static void aSimulatedCopyOfTheActiveCrackDoesNotTakeItselfAway(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerLevel level = helper.getLevel();
        UUID owner = UUID.randomUUID();
        GhostCrackEntity crack = GhostCrackEntity.create(level, owner, scene.wall(1, 3), Direction.NORTH, false);
        check(helper, level.addFreshEntity(crack), "Setup: the crack was not added");
        GhostCrackRecords records = GhostCrackRecords.get(level.getServer());
        records.setActiveCrack(owner, crack.getUUID());
        ResourceLocation rule = BdthAddon.id("gametest_simulated_crack");
        try {
            CompoundTag saved = crack.saveWithoutId(new CompoundTag());
            GhostCrackEntity copy = loadedUnder(level, saved, UUID.randomUUID());
            GhostCrackEntity stale = loadedUnder(level, saved, UUID.randomUUID());
            EntitySimulations.register(rule, entity -> entity == copy);
            try {
                for (int tick = 0; tick < 20; ++tick) {
                    for (GhostCrackEntity loaded : List.of(copy, stale)) {
                        if (!loaded.isRemoved()) {
                            loaded.tickCount++;
                            loaded.tick();
                        }
                    }
                }
            }
            finally {
                EntitySimulations.unregister(rule);
            }
            check(helper, !copy.isRemoved(), "A copy of the active crack took itself away: its removal is replayed on the real crack");
            check(helper, stale.isRemoved(), "Control: an endpoint the record does not name stayed");
            check(helper, !crack.isRemoved() && crack.getUUID().equals(records.getActiveCrack(owner)), "The real crack or its record went");
        }
        finally {
            EntitySimulations.unregister(rule);
            crack.discard();
            records.setActiveCrack(owner, null);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, batch = "bdth_cold_room", timeoutTicks = 340)
    public static void coldRoomEntryWaitsForFootprintAndReleasesTickets(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerLevel source = helper.getLevel();
        ServerLevel ghost = BdthCreatureVisitGameTests.fixtureGhostLevel(source);
        ServerPlayer waiting = scene.user("bdth-cold-wait", true);
        ServerPlayer arriving = scene.user("bdth-cold-visit", true);
        var blocked = distantRoom(ghost, waiting, 1600);
        var destination = distantRoom(ghost, arriving, 4096);
        ChunkPos farCorner = new ChunkPos(blocked.getOrigin().offset(16, 0, 16));
        var blockedChunks = roomChunks(blocked.getOrigin());
        var arrivalChunks = roomChunks(destination.getOrigin());
        Runnable releaseEntityData = delayEntityLoad(ghost, farCorner);
        var delayed = new ArrayList<ChunkTaskPriorityQueueSorter.Message<Runnable>>();
        Runnable resumeTickets = delayPlayerTickets(ghost, delayed);
        helper.testInfo.addListener(new SceneCleanup(scene, () -> {
            releaseEntityData.run();
            resumeTickets.run();
        }));

        check(helper, blockedChunks.stream().noneMatch(chunk -> full(ghost, chunk)), "The blocked room is already warm");
        openAndEnter(helper, scene, waiting, 1);
        helper.startSequence()
                .thenIdle(GhostTransitions.SQUASH_TICKS + 2)
                .thenExecute(() -> {
                    check(helper, waiting.level() == source && !blocked.isBuilt() && blocked.getEntry(waiting.getUUID()) == null,
                            "CS-11 BDTH: cold room built or crossed before its corner entity data was ready");
                    check(helper, roomTickets(ghost).equals(blockedChunks), "Preparation did not ticket exactly the room floor");
                })
                .thenWaitUntil(() -> {
                    if (blockedChunks.stream().anyMatch(chunk -> !full(ghost, chunk))) {
                        LockSupport.parkNanos(25_000_000L);
                    }
                    check(helper, blockedChunks.stream().allMatch(chunk -> full(ghost, chunk)), "Preparation never made the floor FULL");
                    check(helper, !ghost.areEntitiesLoaded(farCorner.toLong()) && waiting.level() == source && !blocked.isBuilt(),
                            "Entry proceeded with FULL blocks and a pending native entity load");
                })
                .thenWaitUntil(() -> {
                    check(helper, roomTickets(ghost).isEmpty() && !GhostTransitions.isInTransition(waiting),
                            "Timed-out entry did not release its tickets and squeeze");
                    check(helper, waiting.level() == source && !blocked.isBuilt() && blocked.getEntry(waiting.getUUID()) == null,
                            "Timed-out entry changed the room or return record");
                })
                .thenExecute(() -> {
                    releaseEntityData.run();
                    check(helper, arrivalChunks.stream().noneMatch(chunk -> full(ghost, chunk)), "The successful room is already warm");
                    openAndEnter(helper, scene, arriving, 4);
                })
                .thenWaitUntil(() -> {
                    if (arriving.level() == source) {
                        LockSupport.parkNanos(25_000_000L);
                    }
                    check(helper, arriving.level() == ghost && destination.isBuilt() && destination.getEntry(arriving.getUUID()) != null,
                            "The prepared player never entered the finished room");
                })
                .thenExecuteFor(GhostTransitions.EXPAND_TICKS, () -> {
                    check(helper, arrivalChunks.stream().allMatch(chunk -> full(ghost, chunk) && ghost.areEntitiesLoaded(chunk.toLong())),
                            "Entry completed without the whole floor and its entities");
                })
                .thenExecute(() -> {
                    check(helper, !delayed.isEmpty(), "The arrival did not queue native player tickets");
                    resumeTickets.run();
                })
                .thenWaitUntil(() -> {
                    check(helper, roomTickets(ghost).isEmpty(), "Successful entry leaked room tickets");
                })
                .thenExecute(() -> {
                    BlockPos origin = destination.getOrigin();
                    AABB bounds = GhostRoomBuilder.getBounds(origin);
                    check(helper, ghost.getBlockState(origin.offset(16, 0, 16)).is(BdthAddon.GHOST_FLOOR_A.get())
                                    && ghost.getEntitiesOfClass(GhostObjectEntity.class, bounds).size() == 15
                                    && ghost.getEntitiesOfClass(GhostCrackEntity.class, bounds, GhostCrackEntity::isRoomExit).size() == 1,
                            "Entry did not build the far corner, furniture and exit");
                })
                .thenExecute(() -> checkGhostRoomComputer(helper, arriving, waiting))
                .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, batch = "bdth_built_room", timeoutTicks = 160)
    public static void builtRoomEntryWaitsForCornerEntities(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerLevel source = helper.getLevel();
        ServerLevel ghost = BdthCreatureVisitGameTests.fixtureGhostLevel(source);
        ServerPlayer owner = scene.user("bdth-revisit", true);
        var room = distantRoom(ghost, owner, 8100);
        BlockPos origin = room.getOrigin();
        ChunkPos corner = new ChunkPos(origin.offset(16, 0, 16));
        helper.testInfo.addListener(new SceneCleanup(scene, delayEntityLoad(ghost, corner)));
        GhostRoomBuilder.build(ghost, origin, owner.getUUID());
        room.setBuilt();
        openAndEnter(helper, scene, owner, 1);
        helper.startSequence()
                .thenIdle(GhostTransitions.SQUASH_TICKS + 2)
                .thenWaitUntil(() -> {
                    ChunkPos entry = new ChunkPos(origin);
                    if (!full(ghost, entry) || !ghost.areEntitiesLoaded(entry.toLong())) {
                        LockSupport.parkNanos(25_000_000L);
                    }
                    check(helper, full(ghost, entry) && ghost.areEntitiesLoaded(entry.toLong()),
                            "The built room's entry chunk never loaded");
                })
                .thenExecute(() -> check(helper, !ghost.areEntitiesLoaded(corner.toLong())
                                && owner.level() == source && roomTickets(ghost).equals(roomChunks(origin)),
                        "A built room admitted entry with corner entity data pending"))
                .thenWaitUntil(() -> check(helper, !GhostTransitions.isInTransition(owner) && roomTickets(ghost).isEmpty(),
                        "Timed-out revisit leaked room tickets"))
                .thenExecute(() -> check(helper, owner.level() == source && room.getEntry(owner.getUUID()) == null,
                        "Timed-out revisit moved the player or recorded an entry"))
                .thenSucceed();
    }

    private static void checkGhostRoomComputer(GameTestHelper helper, ServerPlayer inside, ServerPlayer outside) {
        check(helper, matchesComputerLine(GhostComputerService.answer(inside, "help"), "help"), "Ghost Room help did not answer");
        String exterior = GhostComputerService.playerLine(outside.getGameProfile().getName(),
                outside.level().dimension().location()).getString();
        check(helper, GhostComputerService.answer(inside, "players").stream().anyMatch(line ->
                line.getString().equals(exterior)), "Ghost Room player list excluded the exterior dimension");
        check(helper, matchesComputerLine(GhostComputerService.answer(inside, "stand " + inside.getGameProfile().getName()), "stand")
                && matchesComputerLine(GhostComputerService.answer(inside, "stand " + outside.getGameProfile().getName()), "no_player"),
                "Ghost Room Stand scans changed dimension scope");
        var ghosts = GhostComputerService.answer(inside, "ghosts");
        check(helper, !ghosts.isEmpty() && !matchesComputerLine(ghosts, "no_ghosts"),
                "Ghost Room furnishings were not visible to ghost scans");
        var time = GhostComputerService.answer(inside, "time");
        check(helper, matchesComputerLine(time, "time")
                && ((TranslatableContents) time.getFirst().getContents()).getArgs()[0].equals(inside.level().getDayTime() % 24000L),
                "Ghost Room time did not report its day counter");
        check(helper, matchesComputerLine(GhostComputerService.answer(inside, "structure endcity"), "structure_ghost_room"),
                "P-BDTH-01 Ghost Room structure query did not explain that the room has no structures");
    }

    private static void openAndEnter(GameTestHelper helper, Scene scene, ServerPlayer player, int x) {
        GhostCrackEntity crack = GhostCracks.open(player, scene.wall(x, 3), Direction.NORTH);
        check(helper, crack != null, "Could not open the source crack");
        player.moveTo(crack.getFrontPos());
        check(helper, scene.press(player, BdthAddon.ENTER_ROOM), "Enter Room input was refused");
        check(helper, GhostTransitions.isInTransition(player), "Enter Room did not start its squeeze");
    }

    private static GhostRoomWorldData.Room distantRoom(ServerLevel ghost, ServerPlayer player, int index) {
        GhostRoomWorldData data = GhostRoomWorldData.get(ghost);
        try {
            field(GhostRoomWorldData.class, "nextRoomIndex").setInt(data, index);
            return data.getOrCreateRoom(player.getUUID());
        }
        catch (IllegalAccessException failure) {
            throw new IllegalStateException("Could not reserve a cold test room", failure);
        }
    }

    private static Set<ChunkPos> roomChunks(BlockPos origin) {
        return Set.of(new ChunkPos(origin), new ChunkPos(origin.offset(16, 0, 0)),
                new ChunkPos(origin.offset(0, 0, 16)), new ChunkPos(origin.offset(16, 0, 16)));
    }

    private static boolean full(ServerLevel level, ChunkPos chunk) {
        return level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null;
    }

    private static Set<ChunkPos> roomTickets(ServerLevel ghost) {
        try {
            var tickets = (Map<?, ?>) field(DistanceManager.class, "tickets")
                    .get(ghost.getChunkSource().chunkMap.getDistanceManager());
            return tickets.entrySet().stream().filter(entry -> entry.getValue() instanceof Iterable<?> atChunk
                    && hasRoomTicket(atChunk)).map(entry -> new ChunkPos((Long) entry.getKey())).collect(Collectors.toSet());
        }
        catch (IllegalAccessException failure) {
            throw new IllegalStateException("Could not read native room tickets", failure);
        }
    }

    private static boolean hasRoomTicket(Iterable<?> tickets) {
        for (Object ticket : tickets) {
            if (ticket instanceof Ticket<?> region && region.getType().toString().equals("bdth_room_preparation")) {
                return true;
            }
        }
        return false;
    }

    // Hold the ghost level's player ticket submissions, without slowing room preparation or entity IO.
    @SuppressWarnings("unchecked")
    private static Runnable delayPlayerTickets(ServerLevel level, List<ChunkTaskPriorityQueueSorter.Message<Runnable>> delayed) {
        DistanceManager manager = level.getChunkSource().chunkMap.getDistanceManager();
        Field input = field(DistanceManager.class, "ticketThrottlerInput");
        try {
            var original = (ProcessorHandle<ChunkTaskPriorityQueueSorter.Message<Runnable>>) input.get(manager);
            input.set(manager, ProcessorHandle.<ChunkTaskPriorityQueueSorter.Message<Runnable>>of("delayed arrival", delayed::add));
            return () -> {
                try {
                    input.set(manager, original);
                    delayed.forEach(original::tell);
                    delayed.clear();
                }
                catch (IllegalAccessException failure) {
                    throw new IllegalStateException("Could not restore the player ticket queue", failure);
                }
            };
        }
        catch (IllegalAccessException failure) {
            throw new IllegalStateException("Could not delay the player ticket queue", failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static Runnable delayEntityLoad(ServerLevel level, ChunkPos chunk) {
        try {
            Object manager = field(ServerLevel.class, "entityManager").get(level);
            var statuses = (Map<Long, Object>) field(manager.getClass(), "chunkLoadStatuses").get(manager);
            Class<?> status = Class.forName(manager.getClass().getName() + "$ChunkLoadStatus");
            Object pending = field(status, "PENDING").get(null);
            statuses.put(chunk.toLong(), pending);
            return () -> statuses.remove(chunk.toLong(), pending);
        }
        catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not delay the native entity data in the far floor chunk", failure);
        }
    }

    private static Field field(Class<?> type, String name) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }
        catch (NoSuchFieldException failure) {
            throw new IllegalStateException("Missing test field " + name, failure);
        }
    }

    private record SceneCleanup(Scene scene, Runnable releaseFixture) implements GameTestListener {
        @Override
        public void testStructureLoaded(GameTestInfo test) {}

        @Override
        public void testPassed(GameTestInfo test, GameTestRunner runner) {
            close();
        }

        @Override
        public void testFailed(GameTestInfo test, GameTestRunner runner) {
            close();
        }

        @Override
        public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
            close();
        }

        private void close() {
            releaseFixture.run();
            scene.players.forEach(GhostCracks::close);
            scene.close();
        }
    }

    private static GhostCrackEntity loadedUnder(ServerLevel level, CompoundTag saved, UUID uuid) {
        CompoundTag data = saved.copy();
        data.putUUID("UUID", uuid);
        GhostCrackEntity loaded = BdthAddon.GHOST_CRACK.get().create(level);
        loaded.load(data);
        return loaded;
    }

    private static void checkGhostItemVariation(GameTestHelper helper, ServerPlayer owner) {
        ServerLevel level = helper.getLevel();
        BlockPos relativeBlock = new BlockPos(2, 0, 2);
        helper.setBlock(relativeBlock, Blocks.STONE);
        BlockPos block = helper.absolutePos(relativeBlock);
        Vec3 face = Vec3.atBottomCenterOf(block.above());
        InteractionHand hand = InteractionHand.MAIN_HAND;
        GhostItem computer = BdthAddon.ghostItem(GhostObjectType.COMPUTER);
        ItemStack stack = new ItemStack(computer);
        owner.setItemInHand(hand, stack);
        UseOnContext placement = new UseOnContext(owner, hand, new BlockHitResult(face, Direction.UP, block, false));
        GhostObjectEntity piano = GhostObjectEntity.spawn(level,
                new ItemStack(BdthAddon.ghostItem(GhostObjectType.PIANO)), face.add(2, 0, 0), 0.0F);
        check(helper, piano != null, "Could not spawn the ghost piano");
        try {
            owner.setShiftKeyDown(true);
            StandManualInput.setServerVariationKey(owner, false);
            piano.interactAt(owner, Vec3.ZERO, hand);
            check(helper, !piano.isRemoved(), "Sneak alone picked up the ghost piano");
            check(helper, computer.useOn(placement) == InteractionResult.PASS && stack.getCount() == 1,
                    "Sneak alone placed the ghost computer");

            owner.setShiftKeyDown(false);
            StandManualInput.setServerVariationKey(owner, true);
            check(helper, computer.useOn(placement).consumesAction() && stack.isEmpty(),
                    "Variation alone did not place the ghost computer");
            piano.interactAt(owner, Vec3.ZERO, hand);
            check(helper, piano.isRemoved(), "Variation alone did not pick up the ghost piano");
        }
        finally {
            StandManualInput.clear(owner);
            owner.setShiftKeyDown(false);
            piano.discard();
            level.getEntitiesOfClass(GhostObjectEntity.class, new AABB(block).inflate(1),
                    ghost -> ghost.getGhostType() == GhostObjectType.COMPUTER).forEach(GhostObjectEntity::discard);
        }
    }

    private static void checkGhostScanCoordinates(GameTestHelper helper, ServerPlayer owner) {
        ServerLevel level = helper.getLevel();
        Vec3 previousPosition = owner.position();
        Vec3 ghostPosition = new Vec3(previousPosition.x, level.getMinBuildHeight() + 0.75, previousPosition.z);
        GhostObjectEntity ghost = GhostObjectEntity.spawn(level, new ItemStack(BdthAddon.ghostItem(GhostObjectType.PIANO)),
                ghostPosition, 0.0F);
        check(helper, ghost != null && ghostPosition.y < 0.0, "Could not put a ghost at a negative fractional coordinate");
        try {
            owner.setPos(ghostPosition);
            List<Component> answers = GhostComputerService.answer(owner, "ghosts");
            check(helper, !answers.isEmpty() && answers.getFirst().getContents() instanceof TranslatableContents text
                    && text.getKey().equals("computer.burningdownthehouse.ghost_entry")
                    && text.getArgs()[2].equals(BlockPos.containing(ghostPosition).getY()),
                    "P-BDTH-03 ghost scan did not floor the negative Y coordinate");
        }
        finally {
            ghost.discard();
            owner.setPos(previousPosition);
        }
    }

    private static void check(GameTestHelper helper, boolean ok, String detail) {
        helper.assertTrue(ok, detail);
    }

    private static final class Scene {
        final GameTestHelper helper;
        final List<ServerPlayer> players = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
        }

        ServerPlayer user(String name, boolean bdth) {
            GameProfile profile = new GameProfile(UUID.randomUUID(), name);
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerLevel level = helper.getLevel();
            ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            if (player.level() != level) {
                player.teleportTo(level, 0, 0, 0, 0, 0);
            }
            player.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 1, 0))));
            players.add(player);
            if (bdth) {
                StandPower power = PowerClass.STAND.attachGet(player);
                helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(BdthAddon.BURNING_DOWN_THE_HOUSE.get())).applied(),
                        "Could not grant Burning Down the House");
            }
            return player;
        }

        /** A two-high stone wall at relative (x, 1..2, z), a stone floor under it and in front, and air before it. */
        BlockPos wall(int x, int z) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 0, z - 1), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 1, z - 1), Blocks.AIR);
            helper.setBlock(new BlockPos(x, 2, z - 1), Blocks.AIR);
            return helper.absolutePos(new BlockPos(x, 1, z));
        }

        void aim(ServerPlayer player, ActionTarget target) {
            LivingComponentAction.getComponent(player).entityAim.setTarget(target);
        }

        boolean press(ServerPlayer player, String ability) {
            AbilityConditionCheck selected = resolve(player, ability);
            if (selected == null || !AbilityInput.withConditionCheck(selected, player, InputMethod.CLICK)) {
                return false;
            }
            BufferingState state = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, selected.ability, player, null, InputMethod.CLICK, 0, state,
                    StandPower.get(player).getAbility(ability).getAbilityId());
            AbilityInput.keyRelease(KEY, player);
            return state.isActionSuccess;
        }

        boolean gateAdmits(ServerPlayer player, String ability) {
            AbilityConditionCheck selected = resolve(player, ability);
            return selected != null && AbilityInput.withConditionCheck(selected, player, InputMethod.CLICK);
        }

        private AbilityConditionCheck resolve(ServerPlayer player, String ability) {
            StandPower power = StandPower.get(player);
            try {
                Field cached = Power.class.getDeclaredField("cachedMovesThisTick");
                cached.setAccessible(true);
                cached.setBoolean(power, false);
            }
            catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Power.cachedMovesThisTick is not reachable", e);
            }
            return power.updateAvailableMoves().getContextVariationContainer(power.getAbility(ability));
        }

        List<GhostCrackEntity> cracks(ServerPlayer owner) {
            return helper.getLevel().getEntitiesOfClass(GhostCrackEntity.class,
                    new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(16),
                    crack -> !crack.isRoomExit() && owner.getUUID().equals(crack.getOwnerId()) && !crack.isRemoved());
        }

        void close() {
            for (ServerPlayer player : players) {
                GhostComputerService.endSession(player.getUUID());
                if (!player.hasDisconnected()) {
                    player.server.getPlayerList().remove(player);
                }
            }
            players.clear();
        }
    }
}
