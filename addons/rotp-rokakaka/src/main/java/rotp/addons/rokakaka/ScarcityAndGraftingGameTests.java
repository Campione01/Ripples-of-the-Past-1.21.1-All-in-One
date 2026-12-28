package rotp.addons.rokakaka;

import static rotp.addons.rokakaka.PlantBlock.*;

import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScarcityAndGraftingGameTests {
    private static BlockPos origin(GameTestHelper test) {
        return test.absolutePos(new BlockPos(2, 2, 2));
    }

    static int drops(ServerLevel level, BlockPos pos, Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(0.6))
                .stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    static PlantEntity tree(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
        level.setBlock(pos, Plants.ripeTree(Content.block(LOWER).defaultBlockState(), 2),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlockAndUpdate(pos.above(), Plants.ripeTree(Content.block(UPPER).defaultBlockState(), 2));
        return Plants.plant(level, pos);
    }

    static PlantEntity graft(ServerLevel level, BlockPos pos, long site) {
        level.setBlockAndUpdate(pos.west(), Blocks.OAK_LOG.defaultBlockState());
        level.setBlockAndUpdate(pos.west().above(), Blocks.OAK_LEAVES.defaultBlockState());
        level.setBlockAndUpdate(pos, Content.block(GRAFT).defaultBlockState().setValue(FACING, Direction.EAST));
        PlantEntity plant = Plants.plant(level, pos);
        plant.graft(level, site);
        return plant;
    }

    @GameTest(template = "empty")
    public static void graftCountdownSurvivesSaveLoad(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        PlantEntity original = graft(level, pos, pos.asLong());
        original.accelerate(level, true);
        var saved = original.saveWithFullMetadata(level.registryAccess());
        var restored = BlockEntity.loadStatic(pos, original.getBlockState(), saved, level.registryAccess());
        test.assertTrue(restored instanceof PlantEntity plant && plant.mutated && plant.geAccelerated
                && plant.harvestDeadlineGameTime == level.getGameTime() + 57_600L
                && plant.site == pos.asLong(), "A saved graft lost its absolute accelerated deadline or owner");
        level.removeBlock(pos, false);
        test.succeed();
    }

    private static void ripen(ServerLevel level, PlantEntity plant) {
        plant.harvestDeadlineGameTime = level.getGameTime();
        plant.refresh(level);
    }

    private static ItemStack silk(ServerLevel level) {
        ItemStack tool = new ItemStack(Items.DIAMOND_AXE);
        tool.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        return tool;
    }

    @GameTest(template = "empty")
    public static void brokenTreeDropsOnce(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        tree(level, pos);
        // The root table rolls 1 or 2 sticks, so a second roll by the crown could still total 2 and pass the count.
        test.assertTrue(Block.getDrops(level.getBlockState(pos.above()), level, pos.above(), null).isEmpty(),
                "The crown has drops of its own: breaking it would roll a table twice");
        level.destroyBlock(pos.above(), true);
        int sticks = drops(level, pos, Items.STICK);
        test.assertTrue(level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()) && sticks >= 1 && sticks <= 2
                && drops(level, pos, Content.item("rokakaka_fruit")) == 2
                && drops(level, pos, Content.item("rokakaka_pit")) == 0
                && drops(level, pos, Content.item("rokakaka_branch")) == 0, "Breaking the crown must roll the root table once");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void wallEyesSoilUnobtainable(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        for (String name : List.of(SOIL, BURIAL, SHRINE, "wall_eyes_ridge")) {
            BlockState state = Content.block(name).defaultBlockState();
            if (state.hasProperty(BLESSED)) state = Plants.bless(state);
            level.setBlockAndUpdate(pos, state);
            var loot = Block.getDrops(state, level, pos, level.getBlockEntity(pos), null, silk(level));
            Item expected = switch (name) {
                case SHRINE -> Items.COBBLESTONE;
                case "wall_eyes_ridge" -> Items.PACKED_MUD;
                default -> Items.DIRT;
            };
            test.assertTrue(state.getPistonPushReaction() == PushReaction.BLOCK && loot.size() == 1
                    && loot.getFirst().is(expected), "Silk or piston bypassed protection for " + name);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void wallEyesRidgeIsClay(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        BlockState ridge = Content.block("wall_eyes_ridge").defaultBlockState();
        level.setBlockAndUpdate(pos, ridge);
        test.assertTrue(ridge.getSoundType(level, pos, null) == SoundType.PACKED_MUD, "The clay ridge does not sound like clay");
        test.assertTrue(ridge.getDestroySpeed(level, pos) == 2F && ridge.getBlock().getExplosionResistance() == 6F
                && !ridge.requiresCorrectToolForDrops(), "The ridge lost its old strength");
        level.destroyBlock(pos, true);
        test.assertTrue(drops(level, pos, Items.PACKED_MUD) == 1, "A broken ridge block must give one packed mud");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void brokenGraftReturnsOnlySticks(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        PlantEntity plant = graft(level, pos, pos.asLong());
        ripen(level, plant);
        var loot = Block.getDrops(plant.getBlockState(), level, pos, plant, null, silk(level));
        test.assertTrue(loot.size() == 1 && loot.getFirst().is(Items.STICK)
                && plant.getBlockState().getPistonPushReaction() == PushReaction.DESTROY, "Silk recovered a ripe graft");
        level.removeBlock(pos, false);
        test.succeed();
    }

    private static CraftingInput grid(Item... slots) {
        return CraftingInput.of(3, 3, Arrays.stream(slots).map(Item::getDefaultInstance).toList());
    }

    private static ItemStack craftOne(GameTestHelper test, String path, CraftingInput input) {
        ServerLevel level = test.getLevel();
        var match = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
        test.assertTrue(match.isPresent() && match.get().id().equals(RokakakaAddon.id(path)),
                "Expected the crafting recipe for " + path);
        ItemStack result = match.orElseThrow().value().assemble(input, level.registryAccess());
        test.assertTrue(result.is(Content.item(path)) && result.getCount() == 1, "Expected exactly one " + path);
        return result;
    }

    @GameTest(template = "empty")
    public static void playerCraftingRecipesEnforceScarcity(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var recipes = level.getRecipeManager();
        for (var recipe : recipes.getRecipes()) {
            ItemStack output = recipe.value().getResultItem(level.registryAccess());
            test.assertTrue(!output.is(Content.item("new_rokakaka_fruit"))
                    && !output.is(Content.item("mutated_rokakaka_branch")),
                    "A recipe bypassed Wall Eyes grafting: " + recipe.id());
        }

        Item fruit = Content.item("rokakaka_fruit");
        Item air = Items.AIR;
        Item[] pit = {air, fruit, air, fruit, Items.MOSS_BLOCK, fruit, air, fruit, air};
        craftOne(test, "rokakaka_pit", grid(pit));
        pit[7] = air;
        CraftingInput shortfall = grid(pit);
        test.assertTrue(recipes.getRecipesFor(RecipeType.CRAFTING, shortfall, level).stream()
                .noneMatch(r -> r.value().assemble(shortfall, level.registryAccess()).is(Content.item("rokakaka_pit"))),
                "Three fruits must not produce a pit");
        craftOne(test, "rokakaka_6251_vial", grid(
                Items.AMETHYST_SHARD, Items.FERMENTED_SPIDER_EYE, Items.AMETHYST_SHARD,
                Items.REDSTONE, fruit, Items.REDSTONE,
                air, Items.GLASS_BOTTLE, air));
        ItemStack pot = craftOne(test, POT, grid(
                Content.item("rokakaka_branch"), air, air,
                air, air, air,
                air, air, Content.item(EMPTY_POT)));
        BlockPos pos = origin(test);
        level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
        placePot(test, pos, pot);
        assertSinglePotHarvest(test, pos);
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyOneMutatingGraftPerSite(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos first = origin(test), second = first.south(2), soil = first.below().south();
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        level.setBlockAndUpdate(soil, Content.block(SOIL).defaultBlockState());
        test.assertTrue(!level.getPoiManager().existsAtPosition(Plants.BLESSING, soil), "Unblessed earth has a POI");
        level.setBlockAndUpdate(soil, Plants.bless(Content.block(SOIL).defaultBlockState()));
        test.assertTrue(level.getPoiManager().existsAtPosition(Plants.BLESSING, soil), "Missing blessing POI");
        ItemStack branch = new ItemStack(Content.item("rokakaka_branch"), 2);
        ItemStack tape = new ItemStack(Content.item("grafting_tape"), 2);
        player.setItemInHand(InteractionHand.OFF_HAND, tape);
        for (BlockPos pos : List.of(first, second)) {
            level.setBlockAndUpdate(pos.west(), Blocks.OAK_LOG.defaultBlockState());
            test.assertTrue(!Plants.plantBranch(level, pos.west(), Direction.EAST, player, branch), "Dead log accepted");
            level.setBlockAndUpdate(pos.west().above(), Blocks.OAK_LEAVES.defaultBlockState());
            test.assertTrue(Plants.plantBranch(level, pos.west(), Direction.EAST, player, branch), "Grafting failed");
        }
        PlantEntity a = Plants.plant(level, first), b = Plants.plant(level, second);
        test.assertTrue(branch.isEmpty() && tape.isEmpty() && a.mutated && !b.mutated
                && a.site == ChunkPos.asLong(soil), "A second mutating graft occupied the same site");
        b.harvestDeadlineGameTime = level.getGameTime() + 1;
        test.assertTrue(b.harvest(level, true, false).isEmpty(), "An ordinary graft yielded sap");
        ripen(level, b);
        test.assertTrue(b.harvest(level, false, false).is(Content.item("rokakaka_fruit")), "Ordinary graft made New fruit");
        level.removeBlock(first, false);
        level.removeBlock(second, false);
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void sapShearDestroysUnpickedFruit(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        for (int ticks : new int[] {7200, 1}) {
            PlantEntity plant = graft(level, pos, pos.asLong());
            plant.harvestDeadlineGameTime = level.getGameTime() + 7201;
            test.assertTrue(plant.harvest(level, true, false).isEmpty(), "Sap opened before the final tenth");
            plant.harvestDeadlineGameTime = level.getGameTime() + ticks;
            ItemStack sap = plant.harvest(level, true, false);
            test.assertTrue(sap.is(Content.item("mutated_rokakaka_branch")) && sap.getCount() == 1
                    && level.isEmptyBlock(pos) && plant.harvest(level, false, false).isEmpty()
                    && drops(level, pos, Content.item("new_rokakaka_fruit")) == 0, "Sap left unpicked fruit");
        }
        Item fruit = Content.item("new_rokakaka_fruit");
        for (int picks = 0; picks <= 2; picks++) {
            PlantEntity plant = graft(level, pos, pos.asLong());
            ripen(level, plant);
            for (int i = 0; i < picks; i++) {
                test.assertTrue(plant.harvest(level, false, false).is(fruit), "Missing New fruit");
            }
            ItemStack snip = plant.harvest(level, true, false);
            test.assertTrue(snip.isEmpty() || snip.is(fruit) && snip.getCount() == 1 && picks < 2,
                    "A ripe graft yielded sap or extra fruit after " + picks + " picks");
            for (int i = picks + snip.getCount(); i < 2; i++) {
                test.assertTrue(plant.harvest(level, false, false).is(fruit), "Shears destroyed a ripe fruit");
            }
            test.assertTrue(plant.getBlockState().getValue(STATE) == Stage.WITHERED
                    && plant.harvest(level, false, false).isEmpty(), "A spent graft yielded a third fruit");
            level.removeBlock(pos, false);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void registryClearsOnShearWitherAndBreak(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        long site = pos.asLong();
        var owners = RokakakaWorldData.get(level.getServer()).grafts;
        for (int action = 0; action < 3; action++) {
            PlantEntity plant = graft(level, pos, site);
            test.assertTrue(owners.get(site) != null && owners.get(site) == pos.asLong(), "No reservation");
            if (action == 0) plant.harvestDeadlineGameTime = level.getGameTime() + 1;
            else ripen(level, plant);
            switch (action) {
                case 0 -> plant.harvest(level, true, false);
                case 1 -> { plant.harvest(level, false, false); plant.harvest(level, false, false); }
                default -> level.destroyBlock(pos, true);
            }
            test.assertTrue(!owners.containsKey(site), "Site stayed occupied after action " + action);
            level.removeBlock(pos, false);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void staleEntryReclaimedAtHarvest(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        long site = pos.asLong();
        var data = RokakakaWorldData.get(level.getServer());
        PlantEntity restored = graft(level, pos, site);
        data.grafts.put(site, pos.above(2).asLong());
        data.setDirty();
        ripen(level, restored);
        test.assertTrue(data.grafts.get(site) == pos.asLong() && restored.mutated, "Stale reservation not reclaimed");
        data.grafts.remove(site);
        data.setDirty();
        PlantEntity owner = graft(level, pos.south(2), site);
        test.assertTrue(owner.mutated && restored.harvest(level, false, false).is(Content.item("rokakaka_fruit")),
                "A rewound graft bypassed a live reservation");
        level.removeBlock(pos, false);
        level.removeBlock(pos.south(2), false);
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void pottedTreeWithersAfterOneFruit(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        level.setBlockAndUpdate(pos, Content.block(POT).defaultBlockState());
        assertSinglePotHarvest(test, pos);
        test.succeed();
    }

    private static void assertSinglePotHarvest(GameTestHelper test, BlockPos pos) {
        ServerLevel level = test.getLevel();
        PlantEntity plant = Plants.plant(level, pos);
        test.assertTrue(plant != null && plant.nextFruitGameTime == level.getGameTime() + 120_000L
                && plant.harvest(level, false, false).isEmpty(), "The pot bore an early fruit");
        plant.nextFruitGameTime = level.getGameTime();
        ItemStack fruit = plant.harvest(level, false, false);
        test.assertTrue(fruit.is(Content.item("rokakaka_fruit")) && fruit.getCount() == 1
                && level.getBlockState(pos).is(Content.block(EMPTY_POT)) && drops(level, pos, Items.STICK) == 1
                && plant.harvest(level, false, false).isEmpty(), "A potted branch must wither after one fruit");
    }

    private static void placePot(GameTestHelper test, BlockPos pos, ItemStack item) {
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
        var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, item, hit);
        test.assertTrue(((BlockItem) item.getItem()).place(context).consumesAction()
                && test.getLevel().getBlockState(pos).is(Content.block(POT)), "Cannot place portable pot");
    }

    @GameTest(template = "empty")
    public static void pottedSilkTouchKeepsBorneCount(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(pos, Content.block(POT).defaultBlockState());
        PlantEntity pot = Plants.plant(level, pos);
        pot.nextFruitGameTime = level.getGameTime() - 1;
        pot.refresh(level);
        var loot = Block.getDrops(pot.getBlockState(), level, pos, pot, null, silk(level));
        ItemStack item = loot.getFirst();
        test.assertTrue(loot.size() == 1 && item.is(Content.item(POT)) && item.has(DataComponents.BLOCK_ENTITY_DATA)
                && item.get(DataComponents.BLOCK_ENTITY_DATA).copyTag().contains("fruitsBorne"), "Silk lost the pot payload");
        level.removeBlock(pos, false);
        placePot(test, pos, item);
        PlantEntity placed = Plants.plant(level, pos);
        test.assertTrue(placed.nextFruitGameTime == pot.nextFruitGameTime && placed.getBlockState().getValue(FRUIT_READY)
                && placed.harvest(level, false, false).is(Content.item("rokakaka_fruit"))
                && level.getBlockState(pos).is(Content.block(EMPTY_POT)), "Portable pot reset maturity or cap");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void visibleStateCatchesUpAfterUnload(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = origin(test);
        level.setBlockAndUpdate(pos, Content.block(POT).defaultBlockState());
        PlantEntity old = Plants.plant(level, pos);
        old.refresh(level);
        var saved = old.saveWithFullMetadata(level.registryAccess());
        saved.putLong("nextFruitGameTime", level.getGameTime() - 1);
        level.removeBlockEntity(pos);
        var restored = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        test.assertTrue(restored instanceof PlantEntity, "Cannot load a serialized plant");
        level.setBlockEntity(restored);
        restored.onLoad();
        test.runAfterDelay(3, () -> {
            test.assertTrue(level.getBlockState(pos).getValue(FRUIT_READY), "Stale pot state after loading past deadline");
            test.succeed();
        });
    }
}
