package rotp.addons.wired;

import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(WiredAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WiredPlatterGameTests {
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_platter")
    public static void onlyWiredCraftsPlatterAndKeepsEmptyBucket(GameTestHelper helper) {
        helper.runAfterDelay(1, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos bench = new BlockPos(4, 3, 4);
            helper.setBlock(bench, Blocks.CRAFTING_TABLE);
            FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WiredCrafter"));
            user.setPos(helper.absolutePos(bench.south()).getCenter());
            level.addNewPlayer(user);
            try {
                user.setGameMode(GameType.SURVIVAL);
                var power = PowerClass.STAND.attachGet(user);
                power.setStand(ModStands.STAR_PLATINUM.get());
                CraftingMenu menu = new CraftingMenu(1, user.getInventory(),
                        ContainerLevelAccess.create(level, helper.absolutePos(bench)));
                user.containerMenu = menu;
                menu.getSlot(1).set(new ItemStack(Items.IRON_INGOT));
                menu.getSlot(2).set(new ItemStack(Items.WATER_BUCKET));
                menu.getSlot(3).set(new ItemStack(Items.IRON_INGOT));
                menu.getSlot(5).set(new ItemStack(Items.IRON_INGOT));
                helper.assertFalse(menu.getSlot(0).hasItem(), "A different Stand could craft the platter");
                power.setStand(WiredAddon.WIRED.get());
                menu.slotsChanged(menu.getSlot(1).container);
                helper.assertTrue(!power.isSummoned() && menu.getSlot(0).getItem().is(WiredAddon.PLATTER_ITEM.get()),
                        "Owning Wired should be sufficient without summoning it");
                menu.clicked(0, 0, ClickType.PICKUP, user);
                helper.assertTrue(menu.getCarried().is(WiredAddon.PLATTER_ITEM.get()) && menu.getCarried().getCount() == 1
                        && !menu.getSlot(0).hasItem() && !menu.getSlot(1).hasItem() && !menu.getSlot(3).hasItem()
                        && !menu.getSlot(5).hasItem() && menu.getSlot(2).getItem().is(Items.BUCKET),
                        "Crafting must spend three ingots and water, leaving one platter and an empty bucket");
            } finally {
                user.closeContainer();
                level.removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
            helper.succeed();
        });
    }
}
