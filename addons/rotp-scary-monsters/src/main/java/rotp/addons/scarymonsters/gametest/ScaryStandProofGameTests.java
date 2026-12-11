package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.ScaryMonstersService.Made;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.addons.scarymonsters.tool.ToolRefusal;

@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryStandProofGameTests {
    private static final TagKey<Item> PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation PART_ID = ResourceLocation.fromNamespaceAndPath(
            ScaryMonstersAddon.MOD_ID, "stand_proof_test_part");
    private static final int TIMEOUT = 40 + GameTestChunkTickets.WAIT_TICKS;

    private ScaryStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items -> items.register(PART_ID, new Item(new Item.Properties().durability(100))));
        }
    }

    @GameTest(template = "empty", batch = "scary_proof_carried", timeoutTicks = TIMEOUT)
    public static void standProofCarriedBlockItemStaysInHand(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ProofCarried")) {
                f.power.setResolveLevel(4);
                ScaryMakeDinosaurGameTests.aim(f, f.at(0.0D, 30.0D, 0.0D));
                ItemStack stack = new ItemStack(Items.CHEST, 3);
                stack.set(DataComponents.CUSTOM_NAME, Component.literal("Proof chest"));
                f.owner.setItemInHand(InteractionHand.OFF_HAND, stack);
                h.assertTrue(!stack.is(PROOF) && ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT
                                && stack.getCount() == 2, "ordinary carried chest did not become a dinosaur");
                ScaryMakeDinosaurGameTests.onlyDinosaur(f).discard();
                ItemStack before = stack.copy();
                Runnable restoreTags = bindProof(Items.CHEST);
                try {
                    h.assertTrue(stack.is(PROOF), "fixture: carried chest did not receive stand_proof");
                    h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED
                                    && ItemStack.matches(before, f.owner.getOffhandItem()) && f.dinosaurs().isEmpty(),
                            "stand_proof carried block item was transformed");
                }
                finally {
                    restoreTags.run();
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_proof_placed", timeoutTicks = TIMEOUT)
    public static void standProofBlockItemProtectsPlacedBlock(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ProofPlaced")) {
                f.power.setResolveLevel(4);
                BlockPos pos = BlockPos.containing(f.at(3.0D, 0.0D, 0.0D));
                var before = f.level.getBlockState(pos);
                try {
                    var chestState = Blocks.CHEST.defaultBlockState();
                    f.level.setBlockAndUpdate(pos, chestState);
                    ScaryMakeDinosaurGameTests.aim(f, Vec3.atCenterOf(pos));
                    ItemStack blockItem = new ItemStack(chestState.getBlock().asItem());
                    h.assertTrue(!blockItem.is(PROOF) && ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT
                                    && f.level.getBlockState(pos).isAir(), "ordinary placed chest did not become a dinosaur");
                    ScaryMakeDinosaurGameTests.onlyDinosaur(f).discard();
                    f.level.setBlockAndUpdate(pos, chestState);
                    var blockEntity = f.level.getBlockEntity(pos);
                    h.assertTrue(blockEntity != null, "fixture: placed chest has no block entity");
                    Runnable restoreTags = bindProof(blockItem.getItem());
                    try {
                        h.assertTrue(blockItem.is(PROOF), "fixture: block item did not receive stand_proof");
                        h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED
                                        && f.level.getBlockState(pos).is(Blocks.CHEST)
                                        && f.level.getBlockEntity(pos) == blockEntity && f.dinosaurs().isEmpty(),
                                "stand_proof block-as-item was transformed");
                    }
                    finally {
                        restoreTags.run();
                    }
                }
                finally {
                    f.level.setBlockAndUpdate(pos, before);
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_proof_entity", timeoutTicks = TIMEOUT)
    public static void standProofRepresentedItemProtectsObjectEntity(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ProofFrame")) {
                f.power.setResolveLevel(4);
                BlockPos pos = BlockPos.containing(f.at(3.0D, 0.0D, 0.0D));
                Item part = fixtureItem(h);
                ItemStack stack = new ItemStack(part);
                stack.set(DataComponents.CUSTOM_NAME, Component.literal("Proof part"));
                ItemFrame ordinary = placeFrame(f, pos, stack);
                try {
                    h.assertTrue(!stack.is(PROOF) && ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT
                                    && ordinary.isRemoved(), "ordinary item frame did not become a dinosaur");
                }
                finally {
                    ordinary.discard();
                }
                ScaryMakeDinosaurGameTests.onlyDinosaur(f).discard();
                ItemFrame tagged = placeFrame(f, pos, stack);
                Runnable restoreTags = bindProof(part);
                try {
                    h.assertTrue(tagged.getPickResult().is(PROOF), "fixture: frame pick item did not receive stand_proof");
                    h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED && tagged.isAlive()
                                    && ItemStack.matches(stack, tagged.getItem()) && f.dinosaurs().isEmpty(),
                            "object entity representing a stand_proof item was transformed");
                }
                finally {
                    restoreTags.run();
                    tagged.discard();
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_proof_tool", timeoutTicks = TIMEOUT)
    public static void standProofToolKeepsOriginalDurabilityAndData(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ProofTool")) {
                Item part = fixtureItem(h);
                ItemStack original = new ItemStack(part);
                original.setDamageValue(20);
                original.set(DataComponents.CUSTOM_NAME, Component.literal("Proof tool"));
                ItemStack ordinary = original.copy();
                h.assertTrue(!ordinary.is(PROOF) && DinosaurTools.apply(f.owner, ordinary).isEmpty()
                                && DinosaurTools.isDinosaurized(ordinary) && ordinary.getMaxDamage() > original.getMaxDamage(),
                        "ordinary durable item did not become a dinosaur tool");
                h.assertTrue(DinosaurTools.remove(f.owner, ordinary).isEmpty(), "fixture: ordinary dinosaur tool did not revert");
                ItemStack tagged = original.copy();
                Runnable restoreTags = bindProof(part);
                try {
                    h.assertTrue(tagged.is(PROOF), "fixture: durable item did not receive stand_proof");
                    h.assertTrue(DinosaurTools.apply(f.owner, tagged).orElse(null) == ToolRefusal.BLACKLISTED
                                    && ItemStack.matches(original, tagged) && DinosaurTools.used(f.owner) == 0,
                            "stand_proof durable item was transformed into a dinosaur tool");
                }
                finally {
                    restoreTags.run();
                    if (DinosaurTools.isDinosaurized(tagged)) DinosaurTools.remove(f.owner, tagged);
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_proof_death", timeoutTicks = TIMEOUT)
    public static void livingHolderStillDropsAndTransfersStandProofItem(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ProofDeath")) {
                Item part = fixtureItem(h);
                ItemStack stack = new ItemStack(part);
                stack.set(DataComponents.CUSTOM_NAME, Component.literal("Death drop"));
                var holder = f.mob(EntityType.HUSK, f.at(2.0D, 0.0D, 0.0D));
                holder.setItemSlot(EquipmentSlot.MAINHAND, stack.copy());
                holder.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
                AABB area = holder.getBoundingBox().inflate(3.0D);
                Runnable restoreTags = bindProof(part);
                try {
                    h.assertTrue(holder.getMainHandItem().is(PROOF), "fixture: holder's item did not receive stand_proof");
                    holder.hurt(holder.damageSources().genericKill(), Float.MAX_VALUE);
                    List<ItemEntity> drops = f.level.getEntitiesOfClass(ItemEntity.class, area,
                            entity -> entity.getItem().is(part));
                    h.assertTrue(holder.isDeadOrDying() && drops.size() == 1
                                    && ItemStack.matches(stack, drops.getFirst().getItem()),
                            "living holder did not drop its unchanged stand_proof item on death");
                    ItemEntity drop = drops.getFirst();
                    drop.setNoPickUpDelay();
                    drop.playerTouch(f.owner);
                    h.assertTrue(drop.isRemoved() && f.owner.getInventory().countItem(part) == 1
                                    && f.owner.getInventory().items.stream().anyMatch(item -> ItemStack.matches(stack, item)),
                            "stand_proof death drop did not transfer unchanged to the player");
                }
                finally {
                    restoreTags.run();
                    f.level.getEntitiesOfClass(ItemEntity.class, area, entity -> entity.getItem().is(part))
                            .forEach(ItemEntity::discard);
                }
            }
            h.succeed();
        });
    }

    private static ItemFrame placeFrame(Fixture f, BlockPos pos, ItemStack stack) {
        ItemFrame frame = new ItemFrame(f.level, pos, Direction.UP);
        frame.setItem(stack, false);
        f.helper.assertTrue(f.level.addFreshEntity(frame), "fixture: could not spawn item frame");
        ScaryMakeDinosaurGameTests.aim(f, frame.getBoundingBox().getCenter());
        return frame;
    }

    private static Item fixtureItem(GameTestHelper helper) {
        Item item = BuiltInRegistries.ITEM.get(PART_ID);
        helper.assertTrue(item != Items.AIR, "fixture: stand_proof test item was not registered");
        return item;
    }

    private static Runnable bindProof(Item item) {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
        List<Holder<Item>> proof = new ArrayList<>(original.getOrDefault(PROOF, List.of()));
        proof.add(item.builtInRegistryHolder());
        modified.put(PROOF, proof);
        BuiltInRegistries.ITEM.bindTags(modified);
        return () -> {
            original.putIfAbsent(PROOF, List.of());
            BuiltInRegistries.ITEM.bindTags(original);
        };
    }
}
