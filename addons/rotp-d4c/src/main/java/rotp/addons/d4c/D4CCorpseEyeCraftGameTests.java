package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.D4CCorpseRegistry.Verdict;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseEyeCraftGameTests {
    private D4CCorpseEyeCraftGameTests() {}

    static void completeAtWorkbench(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player) {
        CraftingMenu table = workbench(helper, player);
        Map<Item, UUID> tokens = new LinkedHashMap<>();
        ItemStack bundle = makeBundle(helper, registry, player, table, tokens);
        List<ItemStack> ingredients = completeIngredients(helper, registry, player, bundle, tokens);

        var missing = new ArrayList<>(ingredients);
        missing.set(0, ItemStack.EMPTY);
        assertRefused(helper, registry, player, table, missing, "D4C_EYES_COMPLETE_MISSING_UNCHANGED");
        var tampered = new ArrayList<>(ingredients);
        ItemStack falseBundle = bundle.copy();
        falseBundle.set(D4CSaintCorpse.TOKEN.get(), UUID.randomUUID());
        tampered.set(0, falseBundle);
        assertRefused(helper, registry, player, table, tampered, "D4C_EYES_COMPLETE_TAMPER_UNCHANGED");
        var legacy = new ArrayList<>(ingredients);
        legacy.set(0, new ItemStack(D4CAddon.SAINT_CORPSE_EYES.get()));
        assertRefused(helper, registry, player, table, legacy, "D4C_EYES_COMPLETE_LEGACY_UNCHANGED");
        Item right = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
        var rightEntry = registry.instance(right, tokens.get(right));
        UUID originalGroup = rightEntry.group;
        rightEntry.group = UUID.randomUUID();
        try {
            assertRefused(helper, registry, player, table, ingredients, "D4C_EYES_COMPLETE_MISSING_BUNDLE_CHILD");
        } finally {
            rightEntry.group = originalGroup;
        }

        setInputs(table, ingredients);
        for (int slot = 0; slot < 36; slot++) {
            player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        CompoundTag before = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
        table.clicked(0, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(inventoryStack(player, D4CAddon.COMPLETE_SAINT_CORPSE.get()).isEmpty()
                        && before.equals(registry.save(new CompoundTag(), helper.getLevel().registryAccess())),
                "D4C_EYES_FULL_INVENTORY_QUICK_MOVE_ATOMIC");
        for (int slot = 0; slot < ingredients.size(); slot++) {
            helper.assertTrue(table.getSlot(slot + 1).getItem().getCount() == 1,
                    "D4C_EYES_FULL_INVENTORY_KEEPS_INPUT " + slot);
        }
        player.getInventory().setItem(0, ItemStack.EMPTY);
        table.clicked(0, 0, ClickType.QUICK_MOVE, player);
        ItemStack full = inventoryStack(player, D4CAddon.COMPLETE_SAINT_CORPSE.get());
        helper.assertTrue(emptyInputs(table) && holdsTen(registry, tokens, full), "D4C_EYES_COMPLETE_TEN_ATOMIC");
        player.closeContainer();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_eyes_split_overflow")
    public static void splittingAnActiveBundleKeepsBothTokensEvenWithAFullInventory(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-split", new Vec3(1.5D, 2.0D, 1.5D));
            CraftingMenu table = workbench(helper, player);
            Map<Item, UUID> tokens = new LinkedHashMap<>();
            ItemStack bundle = makeBundle(helper, registry, player, table, tokens);
            var lookup = helper.getLevel().registryAccess();
            ItemStack staleBundle = ItemStack.parse(lookup, bundle.save(lookup)).orElseThrow();
            player.closeContainer();

            // A consumed held bundle frees one slot. The other eye must still be delivered.
            for (int slot = 0; slot < 36; slot++) {
                player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, bundle);
            player.setShiftKeyDown(true);
            player.gameMode.useItem(player, player.serverLevel(), bundle, InteractionHand.MAIN_HAND);
            player.setShiftKeyDown(false);
            List<ItemEntity> overflow = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                    player.getBoundingBox().inflate(3.0D), entity -> tokens.containsKey(entity.getItem().getItem()));
            try {
                long carried = tokens.keySet().stream().filter(side -> !inventoryStack(player, side).isEmpty()).count();
                helper.assertTrue(carried == 1 && overflow.size() == 1
                                && inventoryStack(player, D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get()).isEmpty(),
                        "D4C_EYES_SPLIT_FULL_INVENTORY_DELIVERY");
                for (var side : tokens.entrySet()) {
                    ItemStack found = inventoryStack(player, side.getKey());
                    if (found.isEmpty()) {
                        found = overflow.getFirst().getItem();
                    }
                    var entry = registry.instance(side.getKey(), side.getValue());
                    helper.assertTrue(found.is(side.getKey()) && side.getValue().equals(token(found))
                                    && entry != null && entry.state() == State.STACK && registry.activeStack(found)
                                    && registry.ordinaryUsed(side.getKey()) == 1,
                            "D4C_EYES_SPLIT_PRESERVES_TOKEN " + D4CSaintCorpse.id(side.getKey()));
                }
                registry.setLimit(D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), 2);
                registry.setLimit(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(), 2);
                var loaded = registry.roundTrip(lookup);
                helper.assertTrue(loaded.sight(staleBundle, HolderKind.PLAYER, player.getUUID(),
                                        player.serverLevel(), player.blockPosition()) == Verdict.REPLICA
                                && tokens.entrySet().stream().allMatch(side -> loaded.ordinaryUsed(side.getKey()) == 1
                                        && loaded.instance(side.getKey(), side.getValue()) != null),
                        "D4C_EYES_REVOKED_BUNDLE_REPLICA");
            } finally {
                overflow.forEach(ItemEntity::discard);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_eyes_bundle_absorb")
    public static void absorbingAnActiveBundleTransfersBothOriginalEyes(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-bundle-use", new Vec3(1.5D, 2.0D, 1.5D));
            CraftingMenu table = workbench(helper, player);
            Map<Item, UUID> tokens = new LinkedHashMap<>();
            ItemStack bundle = makeBundle(helper, registry, player, table, tokens);
            player.closeContainer();
            player.setItemInHand(InteractionHand.MAIN_HAND, bundle);
            D4CCorpseEvents.scan(player);
            helper.assertTrue(tokens.keySet().stream().allMatch(side ->
                            D4CSaintCorpse.hasPart(player, D4CSaintCorpse.id(side))), "D4C_EYES_BUNDLE_PUBLISHES_BOTH");
            player.gameMode.useItem(player, player.serverLevel(), bundle, InteractionHand.MAIN_HAND);
            helper.assertTrue(player.isUsingItem(), "D4C_EYES_BUNDLE_STARTS_ABSORPTION");
            D4CCorpseTestPlayers.ticks(player, D4CConfig.absorbTicks() + 1);
            helper.assertTrue(player.getMainHandItem().isEmpty() && D4CSaintCorpse.absorbed(player).size() == 2
                            && tokens.entrySet().stream().allMatch(side -> {
                                var entry = registry.instance(side.getKey(), side.getValue());
                                return entry != null && entry.state() == State.ABSORBED && player.getUUID().equals(entry.holder())
                                        && D4CSaintCorpse.hasAbsorbed(player, side.getKey());
                            }), "D4C_EYES_BUNDLE_ABSORBS_BOTH_ORIGINALS");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_eyes_crafter")
    public static void redstoneCrafterAssemblesTenAndKeepsInvalidInputs(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-auto", new Vec3(1.5D, 2.0D, 1.5D));
            CraftingMenu table = workbench(helper, player);
            Map<Item, UUID> tokens = new LinkedHashMap<>();
            ItemStack bundle = makeBundle(helper, registry, player, table, tokens);
            player.closeContainer();
            List<ItemStack> ingredients = completeIngredients(helper, registry, player, bundle, tokens);
            BlockPos pos = new BlockPos(3, 2, 2);
            helper.setBlock(pos, Blocks.CRAFTER.defaultBlockState()
                    .setValue(BlockStateProperties.ORIENTATION, FrontAndTop.fromFrontAndTop(Direction.EAST, Direction.UP)));
            helper.setBlock(pos.east(), Blocks.CHEST);
            helper.assertTrue(helper.getLevel().getBlockEntity(helper.absolutePos(pos)) instanceof CrafterBlockEntity
                            && helper.getLevel().getBlockEntity(helper.absolutePos(pos.east())) instanceof ChestBlockEntity,
                    "D4C_EYES_CRAFTER_FIXTURE");
            var crafter = (CrafterBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
            var output = (ChestBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos.east()));
            ItemStack tampered = bundle.copy();
            tampered.remove(D4CSaintCorpse.VERSION.get());
            tampered.set(D4CSaintCorpse.TOKEN.get(), UUID.randomUUID());
            for (int slot = 0; slot < ingredients.size(); slot++) {
                crafter.setItem(slot, slot == 0 ? tampered : ingredients.get(slot));
            }
            CompoundTag before = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
            pulse(helper, pos);
            helper.assertTrue(output.isEmpty() && ItemStack.matches(tampered, crafter.getItem(0)) && crafter.getItem(0).getCount() == 1
                            && before.equals(registry.save(new CompoundTag(), helper.getLevel().registryAccess())),
                    "D4C_EYES_CRAFTER_INVALID_UNCHANGED");
            for (int slot = 1; slot < ingredients.size(); slot++) {
                helper.assertTrue(ItemStack.matches(ingredients.get(slot), crafter.getItem(slot))
                                && crafter.getItem(slot).getCount() == 1, "D4C_EYES_CRAFTER_INVALID_KEEPS_INPUT " + slot);
            }

            crafter.setItem(0, bundle);
            pulse(helper, pos);
            helper.assertTrue(crafter.isEmpty() && holdsTen(registry, tokens, output.getItem(0)),
                    "D4C_EYES_CRAFTER_TEN_ATOMIC");
        });
        helper.succeed();
    }

    private static void pulse(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos.west(), Blocks.REDSTONE_BLOCK);
        var powered = helper.getBlockState(pos);
        helper.assertTrue(powered.getValue(CrafterBlock.TRIGGERED), "D4C_EYES_CRAFTER_REDSTONE_TRIGGER");
        // Execute the scheduled block method in this isolated tick while registry enforcement is active.
        powered.tick(helper.getLevel(), helper.absolutePos(pos), helper.getLevel().getRandom());
        helper.setBlock(pos.west(), Blocks.AIR);
    }

    static void completeWithReleasedEye(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player) {
        CraftingMenu table = workbench(helper, player);
        ItemStack left = player.getMainHandItem();
        Map<Item, UUID> tokens = new LinkedHashMap<>();
        tokens.put(left.getItem(), token(left));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        ItemStack bundle = makeBundle(helper, registry, player, table, tokens, left);
        setInputs(table, completeIngredients(helper, registry, player, bundle, tokens));
        table.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertTrue(emptyInputs(table) && holdsTen(registry, tokens, table.getCarried()),
                "The released left eye did not join the whole corpse");
        player.closeContainer();
    }

    private static ItemStack makeBundle(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player,
            CraftingMenu table, Map<Item, UUID> tokens) {
        ItemStack left = issued(helper, registry, player, D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), tokens);
        return makeBundle(helper, registry, player, table, tokens, left);
    }

    private static ItemStack makeBundle(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player,
            CraftingMenu table, Map<Item, UUID> tokens, ItemStack leftStack) {
        Item left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
        Item right = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
        ItemStack rightStack = issued(helper, registry, player, right, tokens);
        setInputs(table, List.of(leftStack, rightStack));
        table.clicked(0, 0, ClickType.PICKUP, player);
        ItemStack bundle = table.getCarried();
        UUID bundleToken = token(bundle);
        helper.assertTrue(bundle.is(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get()) && bundleToken != null && emptyInputs(table)
                        && tokens.size() == 2 && !Objects.equals(tokens.get(left), tokens.get(right))
                        && tokens.entrySet().stream().allMatch(side -> {
                            var entry = registry.instance(side.getKey(), side.getValue());
                            return entry != null && entry.state() == State.IN_EYE_BUNDLE && bundleToken.equals(entry.group)
                                    && registry.ordinaryUsed(side.getKey()) == 1;
                        }), "D4C_EYES_BUNDLE_RETAINS_TWO_TOKENS");
        table.setCarried(ItemStack.EMPTY);
        return bundle;
    }

    private static List<ItemStack> completeIngredients(GameTestHelper helper, D4CCorpseRegistry registry,
            ServerPlayer player, ItemStack bundle, Map<Item, UUID> tokens) {
        List<ItemStack> ingredients = new ArrayList<>();
        ingredients.add(bundle);
        for (Item part : D4CSaintCorpse.parts()) {
            if (!tokens.containsKey(part)) {
                ingredients.add(issued(helper, registry, player, part, tokens));
            }
        }
        helper.assertTrue(ingredients.size() == 9 && tokens.size() == 10, "D4C_EYES_COMPLETE_TEN_FIXTURE");
        return ingredients;
    }

    private static ItemStack issued(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, Item item,
            Map<Item, UUID> tokens) {
        ItemStack stack = new ItemStack(item);
        helper.assertTrue(registry.allocateForIssue(stack, false, player) && token(stack) != null,
                "D4C_EYES_CRAFT_ISSUE " + D4CSaintCorpse.id(item));
        tokens.put(item, token(stack));
        return stack;
    }

    private static boolean holdsTen(D4CCorpseRegistry registry, Map<Item, UUID> tokens, ItemStack full) {
        UUID completeToken = token(full);
        return full.is(D4CAddon.COMPLETE_SAINT_CORPSE.get()) && completeToken != null
                && registry.activeStack(full) && tokens.size() == 10 && tokens.entrySet().stream().allMatch(part -> {
                    var entry = registry.instance(part.getKey(), part.getValue());
                    return entry != null && entry.state() == State.IN_COMPLETE && completeToken.equals(entry.group)
                            && registry.ordinaryUsed(part.getKey()) == 1;
                });
    }

    static CraftingMenu workbench(GameTestHelper helper, ServerPlayer player) {
        BlockPos at = new BlockPos(2, 2, 3);
        helper.setBlock(at, Blocks.CRAFTING_TABLE);
        player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new CraftingMenu(id, inventory,
                ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(at))), Component.literal("Crafting")));
        helper.assertTrue(player.containerMenu instanceof CraftingMenu, "D4C_EYES_WORKBENCH_OPEN");
        return (CraftingMenu) player.containerMenu;
    }

    static void assertRefused(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, CraftingMenu table,
            List<ItemStack> ingredients, String assertion) {
        setInputs(table, ingredients);
        List<ItemStack> before = ingredients.stream().map(ItemStack::copy).toList();
        CompoundTag saved = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
        table.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertTrue(table.getCarried().isEmpty()
                        && saved.equals(registry.save(new CompoundTag(), helper.getLevel().registryAccess())), assertion);
        for (int slot = 0; slot < before.size(); slot++) {
            helper.assertTrue(ItemStack.matches(before.get(slot), table.getSlot(slot + 1).getItem()), assertion + " slot " + slot);
        }
    }

    private static void setInputs(CraftingMenu table, List<ItemStack> ingredients) {
        for (int slot = 0; slot < 9; slot++) {
            table.getSlot(slot + 1).set(slot < ingredients.size() ? ingredients.get(slot) : ItemStack.EMPTY);
        }
    }

    private static boolean emptyInputs(CraftingMenu table) {
        return table.slots.subList(1, 10).stream().allMatch(slot -> !slot.hasItem());
    }

    private static ItemStack inventoryStack(ServerPlayer player, Item item) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(item)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static UUID token(ItemStack stack) {
        return stack.get(D4CSaintCorpse.TOKEN.get());
    }
}
