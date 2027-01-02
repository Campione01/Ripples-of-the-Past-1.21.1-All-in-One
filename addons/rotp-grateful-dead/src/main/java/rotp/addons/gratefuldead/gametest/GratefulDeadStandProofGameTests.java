package rotp.addons.gratefuldead.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.service.AgingService;
import rotp.addons.gratefuldead.state.BlockAgingData;
import rotp.addons.gratefuldead.state.ItemAgingState;
import rotp.addons.gratefuldead.state.LivingAgingState;
import rotp.core.api.power.PowerEffectImmunity;

@EventBusSubscriber(modid = GratefulDeadAddon.MOD_ID)
@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GratefulDeadStandProofGameTests {
    private static final ResourceLocation FIXTURE_ID =
            ResourceLocation.fromNamespaceAndPath(GratefulDeadAddon.MOD_ID, "stand_proof_aging_fixture");
    private static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final String BATCH = "rotpGdStandProof";

    private GratefulDeadStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items -> items.register(FIXTURE_ID, new Item(new Item.Properties())));
        }
    }

    // Room #865 (12-31): the heat aged a user of King Crimson in the middle of an erase, whom nothing else reaches. The heat
    // meets the same body every few ticks, so it may only ask: an answer (commit) is paid and shown each time.
    @GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "Body")
    public static void theHeatAgesNobodyWhoIsProof(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(0.5D, 6.0D, 0.5D));
        Cow owner = heatCow(helper, centre);
        Cow proof = heatCow(helper, centre.add(2.0D, 0.0D, 0.0D));
        Cow open = heatCow(helper, centre.add(-2.0D, 0.0D, 0.0D));
        int[] answers = new int[1];
        var registration = PowerEffectImmunity.register(FIXTURE_ID, 100, new PowerEffectImmunity.Provider() {
            @Override
            public PowerEffectImmunity.Mode mode() {
                return PowerEffectImmunity.Mode.VOID;
            }

            @Override
            public boolean protects(Entity entity) {
                return entity == proof;
            }

            @Override
            public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
                return query.sourceUser() == owner ? PowerEffectImmunity.Verdict.VOID : PowerEffectImmunity.Verdict.PASS;
            }

            @Override
            public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
                answers[0]++;
                return test(query);
            }
        });
        PowerEffectImmunity.protect(FIXTURE_ID, proof);
        helper.onEachTick(() -> {
            if (owner.isAlive()) {
                AgingService.tickAura(owner, 300);
            }
        });
        // the aura goes round its nine chunks, one a tick
        helper.runAfterDelay(20, () -> {
            float proofAge = LivingAgingState.get(proof).progress();
            float openAge = LivingAgingState.get(open).progress();
            PowerEffectImmunity.unprotect(FIXTURE_ID, proof);
            registration.close();
            for (Cow cow : List.of(owner, proof, open)) {
                cow.discard();
            }
            helper.assertTrue(openAge > 0.0F && proofAge == 0.0F && answers[0] == 0, "The heat aged a proof body by " + proofAge
                    + " and an open one by " + openAge + ", and was answered " + answers[0] + " times");
            helper.succeed();
        });
    }

    private static Cow heatCow(GameTestHelper helper, Vec3 at) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(at);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Setup: a cow was not added");
        return cow;
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void agingAuraPreservesProtectedGroundInventoryAndCarriedStacks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Item fixture = fixture(helper);
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        // At 15 blocks the aura visits a 3 by 3 set of chunks. Put the source just across this tick's chosen edge.
        int cell = Math.floorMod((int) level.getGameTime(), 9);
        int dx = cell % 3 - 1;
        int dz = cell / 3 - 1;
        Vec3 ground = new Vec3(chunk.getMinBlockX() + (dx > 0 ? 1.5 : dx < 0 ? 14.5 : 8.5),
                helper.absolutePos(BlockPos.ZERO).getY() + 6.0,
                chunk.getMinBlockZ() + (dz > 0 ? 1.5 : dz < 0 ? 14.5 : 8.5));
        Vec3 source = ground.add(-3 * dx, 0, -3 * dz);
        Cow caster = EntityType.COW.create(level);
        helper.assertTrue(caster != null, "Setup: the aura owner could not be created");
        caster.moveTo(source.x, source.y, source.z);
        UUID owner = caster.getUUID();
        ServerPlayer player = player(helper, ground);
        ItemStack expected = nearlyAged(fixture, owner);
        ItemEntity tagged = new ItemEntity(level, ground.x, ground.y, ground.z, expected.copy());
        ItemEntity ordinary = new ItemEntity(level, ground.x, ground.y, ground.z, nearlyAged(Items.POPPY, owner));
        Runnable restoreTags = bindTags(fixture);
        try {
            helper.assertTrue(isProtectedFlower(expected) && !isProtected(ordinary.getItem()),
                    "Setup: the custom item must be a protected ageable flower and the poppy must be untagged");
            helper.assertTrue(level.addFreshEntity(tagged) && level.addFreshEntity(ordinary),
                    "Setup: the item entities could not be added");
            // With the normal 41 slots, tickCount 10 visits slot 40, the carried stack, slot 0, then slot 1.
            player.tickCount = 10;
            player.getInventory().setItem(0, expected.copy());
            player.getInventory().setItem(1, nearlyAged(Items.POPPY, owner));
            player.containerMenu.setCarried(expected.copy());
            AgingService.tickAura(caster, 300);

            helper.assertTrue(ordinary.isAlive() && ordinary.getItem().is(Items.WITHER_ROSE)
                            && player.getInventory().getItem(1).is(Items.WITHER_ROSE),
                    "Control: the aura did not finish aging the ordinary ground and inventory flowers");
            List<String> changed = new ArrayList<>();
            if (!tagged.isAlive() || !ItemStack.matches(tagged.getItem(), expected)) {
                changed.add("ground");
            }
            if (!ItemStack.matches(player.getInventory().getItem(0), expected)) {
                changed.add("inventory");
            }
            if (!ItemStack.matches(player.containerMenu.getCarried(), expected)) {
                changed.add("menu carried");
            }

            player.containerMenu.setCarried(nearlyAged(Items.POPPY, owner));
            AgingService.tickAura(caster, 300);
            helper.assertTrue(player.containerMenu.getCarried().is(Items.WITHER_ROSE),
                    "Control: the aura did not finish aging the ordinary carried flower");
            helper.assertTrue(changed.isEmpty(), "The aura replaced a protected stack in " + changed);
        }
        finally {
            restoreTags.run();
            tagged.discard();
            ordinary.discard();
            caster.discard();
            level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void terminalAgingPreservesTheSourceOfAProtectedProduct(GameTestHelper helper) {
        UUID owner = UUID.randomUUID();
        Item fixture = fixture(helper);
        ItemStack ordinary = nearlyAged(Items.POPPY, owner);
        ItemStack expected = ordinary.copy();
        Runnable restoreTags = bindTags(fixture, Items.WITHER_ROSE);
        boolean preserved;
        try {
            helper.assertTrue(!isProtected(ordinary) && isProtected(new ItemStack(Items.WITHER_ROSE)),
                    "Setup: the input must be ordinary and its real terminal product must be protected");
            ItemStack result = AgingService.ageItem(ordinary, owner, 0L, AgingService.TOUCH_ITEM_DELTA);
            preserved = ItemStack.matches(result, expected) && ItemStack.matches(ordinary, expected);
        }
        finally {
            restoreTags.run();
        }
        helper.assertTrue(AgingService.ageItem(nearlyAged(Items.POPPY, owner), owner, 0L,
                        AgingService.TOUCH_ITEM_DELTA).is(Items.WITHER_ROSE),
                "Control: with the original tags, aging an ordinary flower must make a wither rose");
        helper.assertTrue(preserved, "Terminal aging minted a protected wither rose or changed its source");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void agedBlockDropsPreserveProtectedSourcesAndRefuseProtectedLootProducts(GameTestHelper helper) {
        Item fixture = fixture(helper);
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        BlockPos base = new BlockPos(chunk.getMinBlockX() + 4, helper.absolutePos(BlockPos.ZERO).getY() + 6,
                chunk.getMinBlockZ() + 4);
        CropBlock wheat = (CropBlock) Blocks.WHEAT;
        BlockState mature = wheat.getStateForAge(wheat.getMaxAge());
        List<String> changed = new ArrayList<>();

        Runnable restoreTags = bindTags(fixture);
        try {
            var source = cropDrop(helper, base, mature, fixture, false);
            if (source.stream().noneMatch(drop -> drop.getItem().is(fixture) && drop.getItem().getCount() == 2)) {
                changed.add("removed the protected drop already in the event");
            }
            var control = cropDrop(helper, base, mature, null, false);
            helper.assertTrue(control.size() == 1 && control.getFirst().getItem().is(Items.WHEAT_SEEDS)
                            && control.getFirst().getItem().has(GratefulDeadAddon.ITEM_AGING),
                    "Control: ordinary mature wheat should still use the young loot and pass on aging");
        }
        finally {
            restoreTags.run();
        }

        restoreTags = bindTags(fixture, Items.WHEAT_SEEDS, Items.OAK_LOG);
        try {
            helper.assertTrue(Block.getDrops(wheat.getStateForAge(0), level, base, null).stream()
                            .anyMatch(GratefulDeadStandProofGameTests::isProtected),
                    "Setup: the actual young wheat loot must produce a protected stack");
            var product = cropDrop(helper, base, mature, null, true);
            if (product.stream().anyMatch(drop -> isProtected(drop.getItem()))
                    || product.stream().noneMatch(drop -> drop.getItem().is(Items.WHEAT))) {
                changed.add("replaced ordinary mature loot with a protected young-loot product");
            }
            var log = agedDrops(helper, base, Blocks.OAK_LOG.defaultBlockState(), null, false);
            helper.assertTrue(log.size() == 1 && log.getFirst().getItem().is(Items.OAK_LOG),
                    "Setup: the aged oak log's own loot was not returned");
            if (log.getFirst().getItem().has(GratefulDeadAddon.ITEM_AGING)) {
                changed.add("applied aging to a protected aged-block drop");
            }
        }
        finally {
            restoreTags.run();
        }
        helper.assertTrue(changed.isEmpty(), "Grateful Dead changed aged-block drops: " + changed);
        helper.succeed();
    }

    private static List<ItemEntity> cropDrop(GameTestHelper helper, BlockPos pos, BlockState state,
            Item extraDrop, boolean removeSeeds) {
        ServerLevel level = helper.getLevel();
        BlockState support = level.getBlockState(pos.below());
        level.setBlockAndUpdate(pos.below(), Blocks.FARMLAND.defaultBlockState());
        try {
            return agedDrops(helper, pos, state, extraDrop, removeSeeds);
        }
        finally {
            level.setBlockAndUpdate(pos.below(), support);
        }
    }

    private static List<ItemEntity> agedDrops(GameTestHelper helper, BlockPos pos, BlockState state,
            Item extraDrop, boolean removeSeeds) {
        ServerLevel level = helper.getLevel();
        BlockState previous = level.getBlockState(pos);
        BlockAgingData data = BlockAgingData.get(level);
        level.setBlockAndUpdate(pos, state);
        try {
            helper.assertTrue(data.age(level, pos, UUID.randomUUID(), 0L, 0.5F),
                    "Setup: the block did not accept aging");
            List<ItemEntity> drops = new ArrayList<>();
            for (ItemStack stack : Block.getDrops(state, level, pos, null)) {
                // Model another loot handler removing mature seeds without changing the actual young-state table.
                if (!removeSeeds || !stack.is(Items.WHEAT_SEEDS)) {
                    drops.add(new ItemEntity(level, pos.getX(), pos.getY(), pos.getZ(), stack));
                }
            }
            if (extraDrop != null) {
                drops.add(new ItemEntity(level, pos.getX(), pos.getY(), pos.getZ(), new ItemStack(extraDrop, 2)));
            }
            NeoForge.EVENT_BUS.post(new BlockDropsEvent(level, pos, state, null, drops, null, ItemStack.EMPTY));
            helper.assertTrue(data.entry(pos) == null, "The aged harvested block kept its record");
            return drops;
        }
        finally {
            data.remove(level, pos);
            level.setBlockAndUpdate(pos, previous);
        }
    }

    private static Item fixture(GameTestHelper helper) {
        Item item = BuiltInRegistries.ITEM.get(FIXTURE_ID);
        helper.assertTrue(item != Items.AIR, "Setup: the GameTest-only aging item was not registered");
        return item;
    }

    private static boolean isProtectedFlower(ItemStack stack) {
        return isProtected(stack) && stack.is(ItemTags.FLOWERS) && stack.is(Tags.Items.FOODS_RAW_FISH);
    }

    private static boolean isProtected(ItemStack stack) {
        return stack.is(STAND_PROOF);
    }

    private static ItemStack nearlyAged(Item item, UUID owner) {
        ItemStack stack = new ItemStack(item, 2);
        stack.set(GratefulDeadAddon.ITEM_AGING, new ItemAgingState(0.9999F, Optional.of(owner), 0L, false));
        return stack;
    }

    private static ServerPlayer player(GameTestHelper helper, Vec3 position) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "gd-proof-target");
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.moveTo(position.x, position.y, position.z);
        return player;
    }

    private static Runnable bindTags(Item fixture, Item... protectedProducts) {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        original.putIfAbsent(STAND_PROOF, List.of());
        Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
        addTaggedItem(modified, ItemTags.FLOWERS, fixture);
        addTaggedItem(modified, Tags.Items.FOODS_RAW_FISH, fixture);
        addTaggedItem(modified, STAND_PROOF, fixture);
        for (Item product : protectedProducts) {
            addTaggedItem(modified, STAND_PROOF, product);
        }
        BuiltInRegistries.ITEM.bindTags(modified);
        return () -> BuiltInRegistries.ITEM.bindTags(original);
    }

    private static void addTaggedItem(Map<TagKey<Item>, List<Holder<Item>>> tags, TagKey<Item> tag, Item item) {
        List<Holder<Item>> holders = new ArrayList<>(tags.getOrDefault(tag, List.of()));
        if (!holders.contains(item.builtInRegistryHolder())) {
            holders.add(item.builtInRegistryHolder());
        }
        tags.put(tag, holders);
    }
}
