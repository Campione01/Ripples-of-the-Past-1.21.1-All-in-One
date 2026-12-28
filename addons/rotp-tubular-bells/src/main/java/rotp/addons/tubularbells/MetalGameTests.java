package rotp.addons.tubularbells;

import static rotp.addons.tubularbells.TubularBellsAddon.MOD_ID;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class MetalGameTests {
    private MetalGameTests() {}

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void nuggetsBeforeIngots(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack ingot = new ItemStack(Items.IRON_INGOT);
        ItemStack nuggets = new ItemStack(Items.GOLD_NUGGET, 2);
        player.setItemSlot(EquipmentSlot.MAINHAND, ingot);
        player.getInventory().setItem(35, nuggets);
        for (BalloonForm form : List.of(BalloonForm.DOG, BalloonForm.CUSHION)) {
            int before = nuggets.getCount();
            Metal.Stock stock = Metal.select(player, form);
            h.assertTrue(stock != null && stock.form() == form && stock.count() == 1
                    && stock.material().is(Items.GOLD_NUGGET) && stock.material().getCount() == 1,
                    "A nugget in the last slot should precede a held ingot for " + form);
            stock.material().shrink(1);
            h.assertTrue(nuggets.getCount() == before && stock.material().getCount() == 1
                    && stock.consume(player) && !stock.consume(player) && nuggets.getCount() == before - 1
                    && ingot.getCount() == 1, "Preview or repeated settlement changed the price of " + form);
        }
        Metal.Stock fallback = Metal.select(player, BalloonForm.DOG);
        h.assertTrue(fallback != null && fallback.count() == 3 && fallback.consume(player) && ingot.isEmpty(),
                "An ingot should still yield three dogs once the nuggets run out");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void deferredStockIdentity(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack nugget = new ItemStack(Items.IRON_NUGGET);
        player.setItemSlot(EquipmentSlot.MAINHAND, nugget);
        Metal.Stock dog = Metal.select(player, BalloonForm.DOG);
        ItemStack replacement = nugget.copy();
        player.setItemSlot(EquipmentSlot.MAINHAND, replacement);
        h.assertTrue(dog != null && !dog.consume(player) && nugget.getCount() == 1 && replacement.getCount() == 1,
                "A swapped stack must cancel payment, even for a matching replacement");

        ItemStack tool = new ItemStack(Items.IRON_PICKAXE);
        player.setItemSlot(EquipmentSlot.MAINHAND, tool);
        Metal.Stock swans = Metal.select(player, BalloonForm.SWAN);
        ItemStack spare = tool.copy();
        player.setItemSlot(EquipmentSlot.MAINHAND, spare);
        h.assertTrue(swans != null && swans.material().isEmpty() && !swans.consume(player)
                && !tool.isDamaged() && !spare.isDamaged(), "A swapped tool was charged or refundable");
        Metal.Stock worn = Metal.select(player, BalloonForm.SWAN);
        spare.setDamageValue(spare.getMaxDamage() - 2);
        h.assertTrue(worn != null && !worn.consume(player) && spare.getDamageValue() == spare.getMaxDamage() - 2,
                "Swans require three remaining points of metal at release");
        Metal.Stock last = Metal.select(player, BalloonForm.DOG);
        h.assertTrue(last != null && last.consume(player) && spare.isEmpty(), "The last two points buy one dog");
        h.succeed();
    }

    private static ServerPlayer player(GameTestHelper h, BlockPos floorTarget) {
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "tbb-metal"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(floorTarget.north(3)));
        h.getLevel().setBlockAndUpdate(floorTarget.below(), Blocks.STONE.defaultBlockState());
        return player;
    }

    private static void noDrops(GameTestHelper h, BlockPos pos) {
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).isEmpty(),
                "Extracting one piece of metal must not also drop an item");
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void placedMetalForms(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(4, 2, 7));
        ServerPlayer player = player(h, pos);
        for (Block block : List.of(Blocks.IRON_BARS, Blocks.CHAIN)) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            player.lookAt(Anchor.EYES, Vec3.atCenterOf(pos));
            h.assertTrue(!Metal.available(player, BalloonForm.SWAN) && !Metal.available(player, BalloonForm.DOG),
                    "A railing must only supply a spike trap");
            ItemStack ingot = new ItemStack(Items.IRON_INGOT);
            player.setItemSlot(EquipmentSlot.MAINHAND, ingot);
            Metal.Stock trap = Metal.select(player, BalloonForm.PLATE);
            h.assertTrue(trap != null && trap.form() == BalloonForm.SPIKE && trap.material().is(block.asItem())
                    && level.getBlockState(pos).is(block), "An aimed railing must take priority without being removed");
            player.lookAt(Anchor.EYES, Vec3.atCenterOf(pos.north(5)));
            h.assertTrue(trap.consume(player) && level.isEmptyBlock(pos) && ingot.getCount() == 1,
                    "Changing trap aim must still charge the original railing");
            player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            noDrops(h, pos);
        }
        for (Block block : List.of(Blocks.IRON_TRAPDOOR, Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)) {
            for (BalloonForm form : List.of(BalloonForm.PLATE, BalloonForm.SWAN)) {
                level.setBlockAndUpdate(pos, block.defaultBlockState());
                player.lookAt(Anchor.EYES, Vec3.atBottomCenterOf(pos).add(0, 0.03, 0));
                Metal.Stock sheet = Metal.select(player, form);
                h.assertTrue(sheet != null && sheet.form() == form && sheet.material().is(block.asItem())
                        && sheet.count() == (form == BalloonForm.SWAN ? 2 : 1) && sheet.consume(player)
                        && level.isEmptyBlock(pos), "Incorrect placed sheet payment for " + block + " and " + form);
                noDrops(h, pos);
            }
        }
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void placedMetalRechecksContact(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(4, 3, 7));
        ServerPlayer player = player(h, pos.below());
        level.setBlockAndUpdate(pos, Blocks.CHAIN.defaultBlockState());
        player.lookAt(Anchor.EYES, Vec3.atCenterOf(pos));
        Vec3 from = player.position();
        Metal.Stock distant = Metal.select(player, BalloonForm.PLATE);
        player.setPos(from.add(0, 0, -1.25));
        h.assertTrue(distant != null && !distant.consume(player) && !Metal.available(player, BalloonForm.PLATE),
                "A chain just beyond four blocks cannot be selected or charged");
        player.setPos(from);
        Metal.Stock blocked = Metal.select(player, BalloonForm.PLATE);
        level.setBlockAndUpdate(pos.north(), Blocks.STONE.defaultBlockState());
        h.assertTrue(blocked != null && !blocked.consume(player) && !Metal.available(player, BalloonForm.PLATE),
                "A new wall must block the original contact");
        level.removeBlock(pos.north(), false);
        Metal.Stock changed = Metal.select(player, BalloonForm.PLATE);
        level.setBlockAndUpdate(pos, Blocks.IRON_BARS.defaultBlockState());
        h.assertTrue(changed != null && !changed.consume(player) && level.getBlockState(pos).is(Blocks.IRON_BARS),
                "A different metal block at the same position is not the selected source");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void placedMetalProtection(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(4, 3, 7));
        ServerPlayer player = player(h, pos.below());
        level.setBlockAndUpdate(pos, Blocks.IRON_BARS.defaultBlockState());
        player.lookAt(Anchor.EYES, Vec3.atCenterOf(pos));
        ItemStack ingot = new ItemStack(Items.IRON_INGOT);
        player.setItemSlot(EquipmentSlot.MAINHAND, ingot);
        Metal.Stock initial = Metal.select(player, BalloonForm.PLATE);
        player.getAbilities().mayBuild = false;
        h.assertTrue(initial != null && !initial.consume(player) && level.getBlockState(pos).is(Blocks.IRON_BARS),
                "Build permission must survive until payment");
        h.assertTrue(!Metal.available(player, BalloonForm.PLATE) && ingot.getCount() == 1,
                "A denied railing must not silently select the held ingot");
        player.getAbilities().mayBuild = true;

        Metal.Stock protectedBars = Metal.select(player, BalloonForm.PLATE);
        Consumer<LivingDestroyBlockEvent> deny = event -> {
            if (event.getEntity() == player && event.getPos().equals(pos)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, LivingDestroyBlockEvent.class, deny);
        try {
            h.assertTrue(protectedBars != null && !protectedBars.consume(player)
                    && level.getBlockState(pos).is(Blocks.IRON_BARS), "The core destruction veto must apply at release");
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
        Metal.Stock allowed = Metal.select(player, BalloonForm.PLATE);
        h.assertTrue(allowed != null && allowed.consume(player) && level.isEmptyBlock(pos) && ingot.getCount() == 1,
                "An allowed retry should consume only the bars");
        noDrops(h, pos);
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void bothDoorHalvesRequirePermission(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lower = h.absolutePos(new BlockPos(4, 2, 7));
        BlockPos upper = lower.above();
        ServerPlayer player = player(h, lower);
        BlockState door = Blocks.IRON_DOOR.defaultBlockState();
        for (BlockPos target : List.of(upper, lower)) {
            level.setBlockAndUpdate(lower, door);
            Blocks.IRON_DOOR.setPlacedBy(level, lower, door, player, new ItemStack(Items.IRON_DOOR));
            player.lookAt(Anchor.EYES, Vec3.atCenterOf(target));
            BlockPos other = target.equals(upper) ? lower : upper;
            BalloonForm form = target.equals(upper) ? BalloonForm.SWAN : BalloonForm.PLATE;
            List<BlockPos> checks = new ArrayList<>();
            Consumer<BlockEvent.BreakEvent> claim = event -> {
                if (event.getPlayer() == player) {
                    checks.add(event.getPos());
                    if (event.getPos().equals(other)) event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BlockEvent.BreakEvent.class, claim);
            try {
                Metal.Stock denied = Metal.select(player, form);
                h.assertTrue(denied != null && checks.isEmpty() && !denied.consume(player)
                        && checks.equals(List.of(target, other)) && level.getBlockState(lower) == door
                        && level.getBlockState(upper) == door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER),
                        "A claim on the opposite half must protect the whole door at release");
            } finally {
                NeoForge.EVENT_BUS.unregister(claim);
            }
            Metal.Stock allowed = Metal.select(player, form);
            h.assertTrue(allowed != null && allowed.form() == form && allowed.material().is(Items.IRON_DOOR)
                    && allowed.material().getCount() == 1 && allowed.consume(player)
                    && level.isEmptyBlock(lower) && level.isEmptyBlock(upper), "Both halves must pay as one door");
            noDrops(h, lower);
        }
        h.succeed();
    }
}
