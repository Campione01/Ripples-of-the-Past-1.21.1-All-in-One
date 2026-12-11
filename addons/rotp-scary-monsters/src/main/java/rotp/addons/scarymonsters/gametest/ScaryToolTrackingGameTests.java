package rotp.addons.scarymonsters.gametest;

import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import rotp.addons.scarymonsters.tool.DinosaurToolRepairRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.enchanting.EnchantmentLevelSetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.network.DinosaurToolsPayload;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.addons.scarymonsters.tool.DinosaurToolManagement;
import rotp.addons.scarymonsters.tool.ToolPlace;
import rotp.addons.scarymonsters.tool.ToolRow;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryToolTrackingGameTests {
    private static final int TIMEOUT = 110 + GameTestChunkTickets.WAIT_TICKS;

    private ScaryToolTrackingGameTests() {}

    @GameTest(template = "empty", batch = "scary_t2_repair", timeoutTicks = TIMEOUT)
    public static void killsRepairWhatIsHeld(GameTestHelper helper) {
        run(helper, "Kills", f -> {
            f.power.setResolveLevel(4);
            var sword = marked(f, new ItemStack(Items.IRON_SWORD), 100);
            var chest = marked(f, new ItemStack(Items.IRON_CHESTPLATE), 100);
            var pick = marked(f, new ItemStack(Items.IRON_PICKAXE), 100);
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, sword);
            f.owner.setItemSlot(EquipmentSlot.CHEST, chest);
            f.owner.getInventory().setItem(3, pick);
            kill(f, f.mob(EntityType.ZOMBIE, f.at(4, 0, 0)));
            f.helper.assertTrue(sword.getDamageValue() == 90 && chest.getDamageValue() == 90
                            && DinosaurTools.get(sword).kills() == 1 && DinosaurTools.get(chest).kills() == 1
                            && pick.getDamageValue() == 100 && DinosaurTools.get(pick).kills() == 0,
                    "A zombie kill must repair only the equipped dinosaurized tools");
            var dinosaur = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
            f.helper.assertTrue(dinosaur != null, "Could not create the friendly dinosaur fixture");
            dinosaur.setOwnerUuid(f.owner.getUUID());
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(dinosaur, f.level.damageSources().playerAttack(f.owner)));
            var stand = EntityType.ARMOR_STAND.create(f.level);
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(stand, f.level.damageSources().playerAttack(f.owner)));
            f.helper.assertTrue(sword.getDamageValue() == 90 && DinosaurTools.get(sword).kills() == 1,
                    "A friendly dinosaur or an armor stand counted as a kill");
            kill(f, f.mob(EntityType.IRON_GOLEM, f.at(4, 0, 0)));
            f.helper.assertTrue(sword.getDamageValue() == 50 && DinosaurTools.get(sword).kills() == 2,
                    "A golem kill did not honor the 40-point repair maximum");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t2_loss", timeoutTicks = TIMEOUT)
    public static void lossLeavesTheRegistry(GameTestHelper helper) {
        run(helper, "Loss", f -> {
            var broken = marked(f, new ItemStack(Items.IRON_SWORD), 1);
            broken.hurtAndBreak(broken.getMaxDamage(), f.level, (LivingEntity) f.owner, item -> {});
            f.helper.assertTrue(broken.isEmpty() && DinosaurTools.used(f.owner) == 0, "A broken stack kept its registry slot");
            var burned = drop(f, marked(f, new ItemStack(Items.IRON_SWORD), 1));
            burned.hurt(f.level.damageSources().lava(), 100);
            f.helper.assertTrue(burned.isRemoved() && DinosaurTools.used(f.owner) == 0, "A burned drop kept its slot");
            var despawned = drop(f, marked(f, new ItemStack(Items.IRON_SWORD), 1));
            despawned.discard();
            f.helper.assertTrue(DinosaurTools.used(f.owner) == 0, "A despawned drop kept its slot");
            var outsideWorld = drop(f, marked(f, new ItemStack(Items.IRON_SWORD), 1));
            outsideWorld.setPos(outsideWorld.getX(), f.level.getMinBuildHeight() - 80, outsideWorld.getZ());
            outsideWorld.tick();
            f.helper.assertTrue(outsideWorld.isRemoved() && DinosaurTools.used(f.owner) == 0, "A void-lost drop kept its slot");

            var ingredient = marked(f, new ItemStack(Items.IRON_SWORD), 210);
            var hopper = new SimpleContainer(5);
            f.helper.assertTrue(HopperBlockEntity.addItem(hopper, drop(f, ingredient))
                            && DinosaurTools.used(f.owner) == 1, "Hopper pickup was mistaken for destruction");
            var second = marked(f, new ItemStack(Items.IRON_SWORD), 210);
            var input = new SimpleContainer(hopper.getItem(0), second);
            var recipe = f.level.getRecipeManager().byKey(ResourceLocation.withDefaultNamespace("repair_item")).orElseThrow().value();
            f.helper.assertTrue(recipe instanceof DinosaurToolRepairRecipe, "The item repair recipe did not load");
            var result = ((DinosaurToolRepairRecipe) recipe)
                    .assemble(CraftingInput.of(2, 1, List.of(input.getItem(0), second)), f.level.registryAccess());
            f.helper.assertTrue(!result.isEmpty() && !DinosaurTools.isDinosaurized(result), "Craft repair must consume the IDs");
            NeoForge.EVENT_BUS.post(new PlayerEvent.ItemCraftedEvent(f.owner, result, input));
            f.helper.assertTrue(DinosaurTools.used(f.owner) == 0 && result.getMaxDamage() == 250, "Craft repair retained a slot or its durability bonus");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t2_revoke", timeoutTicks = TIMEOUT)
    public static void revokeElsewhere(GameTestHelper helper) {
        run(helper, "Revoke", f -> {
            var other = f.player("T2RevokeOther", f.at(3, 0, 0));
            var lent = marked(f, new ItemStack(Items.IRON_SWORD), 60);
            other.setItemInHand(InteractionHand.MAIN_HAND, lent);
            var row = DinosaurToolManagement.snapshot(f.owner).rows().getFirst();
            f.helper.assertTrue(row.place() == ToolPlace.OTHER_PLAYER && !row.removable(), "A borrowed sword did not show its holder");
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), f.level.registryAccess());
            try {
                var packet = DinosaurToolManagement.snapshot(f.owner);
                DinosaurToolsPayload.STREAM_CODEC.encode(buffer, packet);
                var decoded = DinosaurToolsPayload.STREAM_CODEC.decode(buffer);
                f.helper.assertTrue(decoded.used() == 1 && decoded.rows().getFirst().id().equals(row.id())
                                && DinosaurTools.isDinosaurized(decoded.rows().getFirst().icon()) && !buffer.isReadable(),
                        "The management packet lost its tool row or marked icon");
            } finally {
                buffer.release();
            }
            DinosaurTools.revoke(f.owner, row.id());
            f.helper.assertTrue(!DinosaurTools.isDinosaurized(lent) && DinosaurTools.used(f.owner) == 0,
                    "Revoking an online borrower's item did not revert it");
            var stored = marked(f, new ItemStack(Items.DIAMOND_SWORD), 70);
            var id = DinosaurTools.get(stored).id();
            var chest = new SimpleContainer(stored);
            DinosaurTools.revoke(f.owner, id);
            f.helper.assertTrue(DinosaurTools.isDinosaurized(chest.getItem(0)) && DinosaurTools.used(f.owner) == 0,
                    "Revoking an unseen chest item must release the slot first");
            var data = DinosaurToolData.get(f.level);
            var copy = DinosaurToolData.load(data.save(new CompoundTag(), f.level.registryAccess()), f.level.registryAccess());
            f.helper.assertTrue(copy.get(id).revoked() && copy.used(f.owner.getUUID()) == 0, "The revoked state did not survive a save");
            equip(f.owner, chest.removeItemNoUpdate(0));
            f.helper.assertTrue(!DinosaurTools.isDinosaurized(stored), "A revoked item stayed marked when equipped");

            var orphan = marked(f, new ItemStack(Items.IRON_SWORD), 40);
            data.remove(DinosaurTools.get(orphan).id());
            equip(f.owner, orphan);
            f.helper.assertTrue(DinosaurTools.isDinosaurized(orphan) && DinosaurTools.used(f.owner) == 1, "An orphan with room was not registered");
            var full = marked(f, new ItemStack(Items.IRON_PICKAXE), 40);
            data.remove(DinosaurTools.get(full).id());
            marked(f, new ItemStack(Items.BOW), 40);
            equip(f.owner, full);
            f.helper.assertTrue(!DinosaurTools.isDinosaurized(full) && DinosaurTools.used(f.owner) == 2, "An orphan exceeded the cap");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t2_holder_name", timeoutTicks = TIMEOUT)
    public static void mobHolderNameSurvivesTrackingAndWire(GameTestHelper helper) {
        run(helper, "HolderName", f -> {
            var sword = marked(f, new ItemStack(Items.IRON_SWORD), 60);
            var zombie = f.mob(EntityType.ZOMBIE, f.at(3, 0, 0));
            zombie.setItemSlot(EquipmentSlot.MAINHAND, sword);
            NeoForge.EVENT_BUS.post(new LivingEquipmentChangeEvent(zombie, EquipmentSlot.MAINHAND, ItemStack.EMPTY, sword));

            var defaultName = Component.translatable(EntityType.ZOMBIE.getDescriptionId());
            f.helper.assertTrue(zombie.getDisplayName().getContents() instanceof TranslatableContents,
                    "Fixture zombie does not have a translated name");
            var current = decodedToolRow(f);
            f.helper.assertTrue(current.place() == ToolPlace.MOB, "The zombie was not found holding the tool");
            assertHolderName(f, current.who(), defaultName, "Tracked mob holder name");

            zombie.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            var lastSeen = decodedToolRow(f);
            f.helper.assertTrue(lastSeen.place() == ToolPlace.UNKNOWN && lastSeen.lastPlace() == ToolPlace.MOB,
                    "A missing tool did not remember its mob holder");
            assertHolderName(f, lastSeen.who(), defaultName, "Last-seen mob holder name");

            var data = DinosaurToolData.get(f.level);
            var registries = f.level.registryAccess();
            var id = DinosaurTools.get(sword).id();
            var copy = DinosaurToolData.load(data.save(new CompoundTag(), registries), registries);
            assertHolderName(f, copy.get(id).location().who(), defaultName, "Saved mob holder name");

            var customName = Component.literal(EntityType.ZOMBIE.getDescriptionId());
            zombie.setCustomName(customName);
            zombie.setItemSlot(EquipmentSlot.MAINHAND, sword);
            assertHolderName(f, decodedToolRow(f).who(), customName, "Literal custom mob holder name");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t2_guards", timeoutTicks = TIMEOUT)
    public static void guards(GameTestHelper helper) {
        run(helper, "Guards", f -> {
            var sword = marked(f, new ItemStack(Items.DIAMOND_SWORD), 400);
            var id = DinosaurTools.get(sword).id();
            BlockPos pos = BlockPos.containing(f.at(3, 0, 0));
            for (int i = 0; i < 3; i++) {
                var proposal = NeoForge.EVENT_BUS.post(new EnchantmentLevelSetEvent(f.level, pos, i, 15, sword, 30));
                f.helper.assertTrue(proposal.getEnchantLevel() == 0, "An enchanting option remained available");
            }
            f.level.setBlockAndUpdate(pos, Blocks.ANVIL.defaultBlockState());
            var anvil = new AnvilMenu(1, f.owner.getInventory(), ContainerLevelAccess.create(f.level, pos));
            anvil.getSlot(0).set(sword);
            anvil.getSlot(1).set(new ItemStack(Items.ENCHANTED_BOOK));
            f.helper.assertTrue(anvil.getSlot(2).getItem().isEmpty(), "The anvil accepted an enchanted book");
            anvil.getSlot(1).set(new ItemStack(Items.DIAMOND));
            var repaired = anvil.getSlot(2).getItem();
            f.helper.assertTrue(!repaired.isEmpty() && id.equals(DinosaurTools.get(repaired).id())
                            && repaired.getDamageValue() < sword.getDamageValue(), "Material repair did not preserve the ID");
            anvil.getSlot(0).set(new ItemStack(Items.DIAMOND_SWORD));
            anvil.getSlot(1).set(sword);
            f.helper.assertTrue(anvil.getSlot(2).getItem().isEmpty(), "The anvil accepted a tracked tool in its right input");
            var wooden = marked(f, new ItemStack(Items.WOODEN_SWORD), 1);
            f.helper.assertTrue(new ItemStack(Items.WOODEN_SWORD).getBurnTime(RecipeType.SMELTING) > 0
                            && wooden.getBurnTime(RecipeType.SMELTING) == 0, "A marked fuel can still be burned");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t2_grindstone", timeoutTicks = TIMEOUT)
    public static void grindstoneReverts(GameTestHelper helper) {
        run(helper, "Grind", f -> {
            var borrowed = f.player("T2GrindHolder", f.at(1, 0, 0));
            var sword = marked(f, new ItemStack(Items.IRON_SWORD), 80);
            var second = marked(f, new ItemStack(Items.IRON_SWORD), 90);
            BlockPos pos = BlockPos.containing(f.at(3, 0, 0));
            f.level.setBlockAndUpdate(pos, Blocks.GRINDSTONE.defaultBlockState());
            var menu = new GrindstoneMenu(1, borrowed.getInventory(), ContainerLevelAccess.create(f.level, pos));
            menu.getSlot(0).set(sword);
            menu.getSlot(1).set(second);
            f.helper.assertTrue(menu.getSlot(2).getItem().isEmpty(), "Grindstone allowed a pair containing a dinosaurized tool");
            menu.getSlot(1).set(ItemStack.EMPTY);
            var output = menu.getSlot(2);
            var restored = output.getItem();
            f.helper.assertTrue(!restored.isEmpty() && !DinosaurTools.isDinosaurized(restored)
                            && restored.getMaxDamage() == 250 && restored.getDamageValue() == 65
                            && DinosaurTools.used(f.owner) == 2, "Grindstone preview did not restore the tool without releasing the slot yet");
            output.onTake(borrowed, output.remove(1));
            f.helper.assertTrue(DinosaurTools.used(f.owner) == 1, "Taking a restored tool did not release the original owner's slot");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t2_owner_death", timeoutTicks = TIMEOUT)
    public static void ownerDeathKeepsTools(GameTestHelper helper) {
        run(helper, "ToolDeath", f -> {
            var sword = marked(f, new ItemStack(Items.IRON_SWORD), 80);
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, sword);
            f.helper.assertTrue(f.owner.hurt(f.owner.damageSources().genericKill(), Float.MAX_VALUE) && !f.owner.isAlive(),
                    "Fixture owner did not die");
            f.helper.assertTrue(DinosaurTools.used(f.owner) == 1 && DinosaurTools.isDinosaurized(sword),
                    "Owner death reverted a tool or freed its slot");
            f.helper.succeed();
        });
    }

    private static void run(GameTestHelper helper, String name, Consumer<Fixture> test) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> test.accept(new Fixture(h, "T2" + name)));
    }

    private static ItemStack marked(Fixture f, ItemStack stack, int damage) {
        ScaryToolGameTests.apply(f, stack);
        stack.setDamageValue(damage);
        return stack;
    }

    private static ToolRow decodedToolRow(Fixture f) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), f.level.registryAccess());
        try {
            DinosaurToolsPayload.STREAM_CODEC.encode(buffer, DinosaurToolManagement.snapshot(f.owner));
            var decoded = DinosaurToolsPayload.STREAM_CODEC.decode(buffer);
            f.helper.assertTrue(decoded.rows().size() == 1 && !buffer.isReadable(), "Expected one complete tool row");
            return decoded.rows().getFirst();
        } finally {
            buffer.release();
        }
    }

    private static void assertHolderName(Fixture f, Object actual, Component expected, String subject) {
        f.helper.assertTrue(actual instanceof Component name && name.getContents().equals(expected.getContents()),
                subject + " lost its component: " + actual);
    }

    private static void equip(Player player, ItemStack stack) {
        ItemStack from = player.getMainHandItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        NeoForge.EVENT_BUS.post(new LivingEquipmentChangeEvent(player, EquipmentSlot.MAINHAND, from, stack));
    }

    private static void kill(Fixture f, LivingEntity victim) {
        victim.setHealth(1.0F);
        f.helper.assertTrue(victim.hurt(f.level.damageSources().playerAttack(f.owner), 100.0F) && !victim.isAlive(),
                "Fixture victim was not killed");
    }

    private static ItemEntity drop(Fixture f, ItemStack stack) {
        var pos = f.at(2, 1, 0);
        var entity = new ItemEntity(f.level, pos.x, pos.y, pos.z, stack);
        f.helper.assertTrue(f.level.addFreshEntity(entity), "Could not add the marked drop");
        return entity;
    }
}
