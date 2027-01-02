package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.core.init.ModItems;

/** The Saint's Corpse is eleven single parts: nothing joins them, and what an older world saved of joined ones is passed over. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseSinglePartsGameTests {
    private static final Vec3 HERE = new Vec3(1.5D, 2.0D, 1.5D);
    private static final List<ResourceLocation> DELETED = List.of(D4CAddon.id("complete_saint_corpse"),
            D4CAddon.id("saint_corpse_eye_bundle"), D4CAddon.id("saint_corpse_eyes"), D4CAddon.id("saint_corpse_legs"));

    private D4CCorpseSinglePartsGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_single_items")
    public static void onlyTheElevenPartsAreThere(GameTestHelper helper) {
        for (ResourceLocation id : DELETED) {
            helper.assertTrue(!BuiltInRegistries.ITEM.containsKey(id) && D4CSaintCorpse.part(id) == null, id + " is still an item");
        }
        Set<Item> parts = Set.copyOf(D4CSaintCorpse.parts());
        helper.assertTrue(parts.size() == 11, "Not eleven kinds: " + parts);

        Set<Item> tagged = new HashSet<>();
        BuiltInRegistries.ITEM.getTagOrEmpty(D4CSaintCorpse.PARTS_TAG).forEach(item -> tagged.add(item.value()));
        helper.assertTrue(tagged.equals(parts), "The tag of the parts names " + tagged);

        var level = helper.getLevel();
        var tab = ModItems.MAIN_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
        var shown = tab.getDisplayItems().stream().map(ItemStack::getItem)
                .filter(item -> D4CSaintCorpse.id(item).getPath().contains("saint_corpse")).toList();
        helper.assertTrue(shown.size() == parts.size() && parts.containsAll(shown), "The creative tab shows " + shown);

        for (var recipe : level.getRecipeManager().getRecipes()) {
            helper.assertFalse(D4CSaintCorpse.isCorpse(recipe.value().getResultItem(level.registryAccess())),
                    recipe.id() + " makes a part");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_single_craft")
    public static void neitherWorkbenchNorCrafterJoinsParts(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-no-craft", HERE);
            D4CCorpseTestPlayers.issueWhole(helper, registry, player, 0);
            List<ItemStack> all = new ArrayList<>();
            for (int slot = 0; slot < D4CSaintCorpse.parts().size(); slot++) {
                all.add(player.getInventory().removeItemNoUpdate(slot));
            }
            List<ItemStack> eyes = all.stream().filter(stack -> D4CSaintCorpse.isEye(stack.getItem())).toList();
            List<ItemStack> legs = all.stream().filter(stack -> stack.is(D4CAddon.SAINT_CORPSE_LEFT_LEG.get())
                    || stack.is(D4CAddon.SAINT_CORPSE_RIGHT_LEG.get())).toList();
            List<ItemStack> nine = all.stream().filter(stack -> !eyes.contains(stack)).toList();
            helper.assertTrue(eyes.size() == 2 && legs.size() == 2 && nine.size() == 9, "Fixture: the inputs");

            BlockPos at = new BlockPos(2, 2, 3);
            helper.setBlock(at, Blocks.CRAFTING_TABLE);
            player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new CraftingMenu(id, inventory,
                    ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(at))), Component.literal("Crafting")));
            helper.assertTrue(player.containerMenu instanceof CraftingMenu, "Fixture: no workbench");
            for (List<ItemStack> inputs : List.of(eyes, legs, nine)) {
                for (int slot = 0; slot < 9; slot++) {
                    player.containerMenu.getSlot(slot + 1).set(slot < inputs.size() ? inputs.get(slot) : ItemStack.EMPTY);
                }
                var saved = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
                helper.assertFalse(player.containerMenu.getSlot(0).hasItem(), "A workbench offers something for " + inputs);
                player.containerMenu.clicked(0, 0, ClickType.PICKUP, player);
                helper.assertTrue(player.containerMenu.getCarried().isEmpty()
                                && saved.equals(registry.save(new CompoundTag(), helper.getLevel().registryAccess())),
                        "A workbench joined " + inputs);
                for (int slot = 0; slot < inputs.size(); slot++) {
                    helper.assertTrue(player.containerMenu.getSlot(slot + 1).getItem() == inputs.get(slot),
                            "A workbench used up " + inputs.get(slot));
                    player.containerMenu.getSlot(slot + 1).set(ItemStack.EMPTY);
                }
            }
            player.closeContainer();
            crafterKeeps(helper, eyes);
            crafterKeeps(helper, nine);
        });
        helper.succeed();
    }

    private static void crafterKeeps(GameTestHelper helper, List<ItemStack> inputs) {
        BlockPos pos = new BlockPos(4, 2, 2);
        helper.setBlock(pos, Blocks.CRAFTER.defaultBlockState()
                .setValue(BlockStateProperties.ORIENTATION, FrontAndTop.fromFrontAndTop(Direction.EAST, Direction.UP)));
        helper.setBlock(pos.east(), Blocks.CHEST);
        var crafter = (CrafterBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
        var output = (ChestBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos.east()));
        for (int slot = 0; slot < inputs.size(); slot++) crafter.setItem(slot, inputs.get(slot));
        helper.setBlock(pos.west(), Blocks.REDSTONE_BLOCK);
        var powered = helper.getBlockState(pos);
        helper.assertTrue(powered.getValue(CrafterBlock.TRIGGERED), "Fixture: the crafter was not triggered");
        // The block's scheduled tick, here and now, while the registry is in force.
        powered.tick(helper.getLevel(), helper.absolutePos(pos), helper.getLevel().getRandom());
        helper.assertTrue(output.isEmpty(), "A crafter joined " + inputs);
        for (int slot = 0; slot < inputs.size(); slot++) {
            helper.assertTrue(crafter.getItem(slot) == inputs.get(slot) && inputs.get(slot).getCount() == 1,
                    "A crafter used up " + inputs.get(slot));
        }
        crafter.clearContent();
        helper.setBlock(pos.west(), Blocks.AIR);
        helper.setBlock(pos, Blocks.AIR);
        helper.setBlock(pos.east(), Blocks.AIR);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_single_pairs")
    public static void eachEyeAndEachLegGoesInByItself(GameTestHelper helper) {
        for (List<Item> pair : List.of(
                List.<Item>of(D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()),
                List.<Item>of(D4CAddon.SAINT_CORPSE_LEFT_LEG.get(), D4CAddon.SAINT_CORPSE_RIGHT_LEG.get()))) {
            D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
                ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-pair-use", HERE);
                Set<Item> inside = new HashSet<>();
                for (Item part : pair) {
                    ItemStack stack = new ItemStack(part);
                    helper.assertTrue(registry.allocateForIssue(stack, false, player), "Fixture: no original of " + part);
                    UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    D4CCorpseEvents.scan(player);
                    player.gameMode.useItem(player, player.serverLevel(), stack, InteractionHand.MAIN_HAND);
                    helper.assertTrue(player.isUsingItem(), "Using " + part + " did not begin its absorption");
                    D4CCorpseTestPlayers.ticks(player, D4CConfig.absorbTicks() + 1);
                    inside.add(part);
                    var entry = registry.body(part, player.getUUID());
                    helper.assertTrue(player.getMainHandItem().isEmpty() && entry != null && entry.state() == State.ABSORBED
                                    && token.equals(entry.token()) && D4CSaintCorpse.absorbed(player).size() == inside.size()
                                    && inside.stream().allMatch(there -> D4CSaintCorpse.hasAbsorbed(player, there)),
                            part + " did not go in by itself: " + D4CSaintCorpse.absorbed(player));
                }
            });
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_single_old_registry")
    public static void anOldRegistryFreesWhatWasBoundInAJoinedItem(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-old-registry", HERE);
            Item thorax = D4CAddon.SAINT_CORPSE_THORAX.get();
            ItemStack kept = new ItemStack(thorax);
            helper.assertTrue(registry.allocateForIssue(kept, false, player), "Fixture: no thorax");
            player.getInventory().setItem(0, kept);
            D4CCorpseEvents.scan(player);
            var lookup = helper.getLevel().registryAccess();
            CompoundTag saved = registry.save(new CompoundTag(), lookup);

            ListTag rows = saved.getList("Instances", 10);
            for (ResourceLocation id : DELETED) rows.add(row(id, "STACK", player));
            for (Item part : List.of(D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get())) {
                rows.add(row(D4CSaintCorpse.id(part), "IN_EYE_BUNDLE", player));
            }
            rows.add(row(D4CSaintCorpse.id(D4CAddon.SAINT_CORPSE_HEART.get()), "IN_COMPLETE", player));
            for (ResourceLocation id : DELETED) saved.getCompound("Limits").putInt(id.toString(), 3);
            CompoundTag pair = new CompoundTag();
            pair.putUUID("Original", UUID.randomUUID());
            pair.putUUID("Replacement", UUID.randomUUID());
            saved.getCompound("Pairs").put(DELETED.getLast().toString(), pair);
            ListTag history = new ListTag();
            history.add(StringTag.valueOf(DELETED.getLast().toString()));
            saved.getCompound("AbsorbedHistory").put(player.getUUID().toString(), history);

            var loaded = D4CCorpseRegistry.load(saved, lookup);
            for (Item part : D4CSaintCorpse.parts()) {
                helper.assertTrue(loaded.mayIssue(part, false, player.server) == (part != thorax),
                        part + (part == thorax ? " lost its owner" : " cannot be found again"));
            }
            helper.assertTrue(loaded.activeStack(kept) && loaded.instances(thorax).size() == 1, "The thorax is no original any more");
            var again = loaded.save(new CompoundTag(), lookup).toString();
            for (ResourceLocation id : DELETED) helper.assertFalse(again.contains(id.toString()), id + " was saved again");
        });
        helper.succeed();
    }

    private static CompoundTag row(ResourceLocation item, String state, ServerPlayer holder) {
        CompoundTag row = new CompoundTag();
        row.putString("Item", item.toString());
        row.putString("State", state);
        row.putString("HolderKind", "PLAYER");
        row.putUUID("Token", UUID.randomUUID());
        row.putUUID("Group", UUID.randomUUID());
        row.putUUID("Holder", holder.getUUID());
        row.putInt("Version", 2);
        return row;
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_single_old_player")
    public static void anOldPlayerKeepsTheOtherPartsBesideADeletedOne(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-old-player", HERE);
        Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
        Item arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        Item head = D4CAddon.SAINT_CORPSE_HEAD.get();
        // These three stand for the deleted items until the saved text is changed.
        Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
        Item spine = D4CAddon.SAINT_CORPSE_SPINE.get();
        Item thorax = D4CAddon.SAINT_CORPSE_THORAX.get();
        try {
            D4CSaintCorpse.setAbsorbed(player, Set.of(D4CSaintCorpse.id(ears), D4CSaintCorpse.id(head)));
            player.setData(D4CSaintCorpse.CORPSE_RETURNS, List.of(new ItemStack(spine), new ItemStack(arm), new ItemStack(thorax)));
            player.setData(D4CSaintCorpse.LEGACY_SLOTS, Map.of(D4CSaintCorpse.id(thorax), new ItemStack(thorax),
                    D4CSaintCorpse.id(heart), new ItemStack(heart)));
            ItemStack box = new ItemStack(Items.SHULKER_BOX);
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                    List.of(new ItemStack(spine), new ItemStack(Items.DIAMOND, 3))));
            player.getInventory().setItem(20, box);
            String text = player.saveWithoutId(new CompoundTag()).toString()
                    .replace(D4CSaintCorpse.id(ears).toString(), "rotp_d4c:saint_corpse_legs")
                    .replace(D4CSaintCorpse.id(spine).toString(), "rotp_d4c:complete_saint_corpse")
                    .replace(D4CSaintCorpse.id(thorax).toString(), "rotp_d4c:saint_corpse_eye_bundle");
            helper.assertTrue(text.contains("saint_corpse_legs") && text.contains("complete_saint_corpse")
                    && text.contains("saint_corpse_eye_bundle"), "Fixture: the old words are not in the save");
            player.discard();

            ServerPlayer back = D4CCorpseTestPlayers.silent(helper, player.getGameProfile(), HERE);
            back.load(TagParser.parseTag(text));
            D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(back));
            D4CCorpseTestPlayers.ticks(back, 21);
            helper.assertTrue(D4CSaintCorpse.absorbed(back).equals(Set.of(D4CSaintCorpse.id(head))),
                    "The body holds " + D4CSaintCorpse.absorbed(back));
            helper.assertTrue(back.getInventory().countItem(heart) == 1 && back.getInventory().countItem(arm) == 1
                            && D4CCorpseTestPlayers.carriedParts(back) == 2,
                    "The parts beside a deleted one did not come back: " + back.getInventory().items);
            ItemStack kept = back.getInventory().getItem(20);
            var inside = kept.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().iterator();
            helper.assertTrue(kept.is(Items.SHULKER_BOX) && inside.hasNext(), "The box lost everything beside a deleted part: " + kept);
            ItemStack diamonds = inside.next();
            helper.assertTrue(diamonds.is(Items.DIAMOND) && diamonds.getCount() == 3 && !inside.hasNext(),
                    "In the box there are " + diamonds);
        } finally {
            D4CCorpseTestPlayers.discardCreated();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_single_replicas")
    public static void eachPartHasItsReplicaAndAnOldOneStaysAPlainReplica(GameTestHelper helper) {
        Set<Float> models = new HashSet<>();
        for (Item part : D4CSaintCorpse.parts()) {
            ItemStack replica = D4CCorpseEvents.replicaOf(new ItemStack(part));
            helper.assertTrue(replica.is(D4CAddon.SAINT_CORPSE_REPLICA.get()) && !D4CSaintCorpse.isCorpse(replica)
                            && models.add(rotp.addons.d4c.item.SaintCorpseReplicaItem.partIndex(replica)),
                    "No replica of its own for " + part);
        }
        ItemStack old = new ItemStack(D4CAddon.SAINT_CORPSE_REPLICA.get());
        old.set(D4CSaintCorpse.REPLICA_OF.get(), DELETED.getFirst());
        helper.assertTrue(old.getHoverName().equals(Component.translatable(old.getDescriptionId())),
                "A replica of a deleted item is called " + old.getHoverName());
        helper.succeed();
    }
}
