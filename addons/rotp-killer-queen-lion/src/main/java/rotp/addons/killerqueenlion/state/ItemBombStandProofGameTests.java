package rotp.addons.killerqueenlion.state;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.killerqueenlion.KillerQueenChunkTickets;
import rotp.addons.killerqueenlion.KillerQueenLionAddon;

@GameTestHolder(KillerQueenLionAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = KillerQueenLionAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class ItemBombStandProofGameTests {
    private static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final Item ORDINARY = Items.DIAMOND;
    private static Item protectedItem;

    private ItemBombStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (GameTestHooks.isGametestServer()) {
            event.register(Registries.ITEM, KillerQueenLionAddon.id("gametest_stand_proof"),
                    () -> protectedItem = new Item(new Item.Properties()));
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void taggedOffhandItemCannotBecomeItemBomb(GameTestHelper helper) {
        withFixtures(helper, (owner, blasts) -> {
            owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ORDINARY, 3));
            helper.assertTrue(ItemBombService.canMark(owner) && ItemBombService.markOffhandItem(owner)
                            && owner.getOffhandItem().getCount() == 2 && owner.getMainHandItem().getCount() == 1
                            && ItemBombService.isBomb(owner.getMainHandItem(), owner.getUUID()),
                    "Ordinary offhand control must split one marked item");
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ItemStack source = new ItemStack(protectedItem, 3);
            owner.setItemInHand(InteractionHand.OFF_HAND, source);
            ItemStack before = source.copy();

            boolean canMark = ItemBombService.canMark(owner);
            boolean marked = ItemBombService.markOffhandItem(owner);
            helper.assertTrue(!canMark && !marked && ItemStack.matches(owner.getOffhandItem(), before)
                            && owner.getMainHandItem().isEmpty(),
                    "Stand-proof offhand item must refuse arming and keep the source stack and main hand unchanged");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void taggedLegacyGroundBombSurvivesDetonation(GameTestHelper helper) {
        withFixtures(helper, (owner, blasts) -> {
            var level = helper.getLevel();
            Vec3 position = owner.position().add(0, 0, 3);
            ItemEntity ordinary = drop(level, position, legacyBomb(ORDINARY, owner));
            try {
                helper.assertTrue(level.addFreshEntity(ordinary), "Ordinary ground bomb must join the level");
                detonateOrdinary(helper, owner, blasts);
                helper.assertTrue(ordinary.isRemoved(), "Ordinary ground bomb must be discarded");
            } finally {
                ordinary.discard();
            }

            ItemStack before = legacyBomb(protectedItem, owner);
            ItemEntity tagged = drop(level, position, before.copy());
            try {
                helper.assertTrue(level.addFreshEntity(tagged), "Tagged ground bomb must join the level");
                boolean found = ItemBombService.hasBombsInRange(owner, ItemBombService.LEGACY_RANGE);
                int detonated = ItemBombService.detonate(owner, ItemBombService.LEGACY_RANGE);
                helper.assertTrue(!found && detonated == 0 && blasts.get() == 1 && !tagged.isRemoved()
                                && ItemStack.matches(tagged.getItem(), before),
                        "Stand-proof legacy ground bomb must be ignored and keep the dropped entity and stack intact");
            } finally {
                tagged.discard();
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void taggedLegacyInventoryBombSurvivesDetonation(GameTestHelper helper) {
        withFixtures(helper, (owner, blasts) -> {
            var level = helper.getLevel();
            var carrier = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ProofBombCarrier"));
            carrier.setPos(owner.position().add(0, 0, 3));
            carrier.setInvulnerable(true);
            carrier.setNoGravity(true);
            int slot = 10;
            try {
                helper.assertTrue(level.addFreshEntity(carrier), "Inventory carrier must join the level");
                carrier.getInventory().setItem(slot, legacyBomb(ORDINARY, owner));
                detonateOrdinary(helper, owner, blasts);
                helper.assertTrue(carrier.getInventory().getItem(slot).isEmpty(), "Ordinary inventory bomb must be consumed");

                ItemStack before = legacyBomb(protectedItem, owner);
                carrier.getInventory().setItem(slot, before.copy());
                boolean found = ItemBombService.hasBombsInRange(owner, ItemBombService.LEGACY_RANGE);
                int detonated = ItemBombService.detonate(owner, ItemBombService.LEGACY_RANGE);
                helper.assertTrue(!found && detonated == 0 && blasts.get() == 1
                                && ItemStack.matches(carrier.getInventory().getItem(slot), before),
                        "Stand-proof legacy inventory bomb must be ignored and keep the carried stack intact");
            } finally {
                carrier.getInventory().clearContent();
                carrier.discard();
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void taggedLegacyEquipmentBombSurvivesDetonation(GameTestHelper helper) {
        withFixtures(helper, (owner, blasts) -> {
            var level = helper.getLevel();
            Cow carrier = EntityType.COW.create(level);
            helper.assertTrue(carrier != null, "Missing equipment carrier");
            carrier.setPos(owner.position().add(0, 0, 3));
            carrier.setNoAi(true);
            carrier.setNoGravity(true);
            carrier.setInvulnerable(true);
            try {
                helper.assertTrue(level.addFreshEntity(carrier), "Equipment carrier must join the level");
                carrier.setItemSlot(EquipmentSlot.MAINHAND, legacyBomb(ORDINARY, owner));
                detonateOrdinary(helper, owner, blasts);
                helper.assertTrue(carrier.getMainHandItem().isEmpty(), "Ordinary equipment bomb must be consumed");

                ItemStack before = legacyBomb(protectedItem, owner);
                carrier.setItemSlot(EquipmentSlot.MAINHAND, before.copy());
                boolean found = ItemBombService.hasBombsInRange(owner, ItemBombService.LEGACY_RANGE);
                int detonated = ItemBombService.detonate(owner, ItemBombService.LEGACY_RANGE);
                helper.assertTrue(!found && detonated == 0 && blasts.get() == 1
                                && ItemStack.matches(carrier.getMainHandItem(), before),
                        "Stand-proof legacy equipment bomb must be ignored and keep the equipped stack intact");
            } finally {
                carrier.discard();
            }
        });
    }

    private static ItemStack legacyBomb(Item item, ServerPlayer owner) {
        ItemStack stack = new ItemStack(item, 3);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putUUID(ItemBombService.OWNER_TAG, owner.getUUID()));
        return stack;
    }

    private static ItemEntity drop(ServerLevel level, Vec3 position, ItemStack stack) {
        ItemEntity entity = new ItemEntity(level, position.x, position.y, position.z, stack);
        entity.setNeverPickUp();
        entity.setNoGravity(true);
        entity.setDeltaMovement(Vec3.ZERO);
        return entity;
    }

    private static void detonateOrdinary(GameTestHelper helper, ServerPlayer owner, AtomicInteger blasts) {
        helper.assertTrue(ItemBombService.hasBombsInRange(owner, ItemBombService.LEGACY_RANGE),
                "Ordinary legacy bomb must be discoverable");
        int detonated = ItemBombService.detonate(owner, ItemBombService.LEGACY_RANGE);
        helper.assertTrue(detonated == 1 && blasts.get() == 1, "Ordinary legacy bomb must produce one native blast");
    }

    private static void withFixtures(GameTestHelper helper, BiConsumer<ServerPlayer, AtomicInteger> test) {
        var level = helper.getLevel();
        var owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ProofBombOwner"));
        owner.setPos(helper.absoluteVec(new Vec3(1, 2, 1)));
        new KillerQueenChunkTickets(helper).hold(owner.position(), owner.position().add(0, 0, 3));
        helper.assertTrue(protectedItem != null, "GameTest-only item must be registered");

        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags()
                .forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
        List<Holder<Item>> members = new ArrayList<>(modified.getOrDefault(STAND_PROOF, List.of()));
        members.add(protectedItem.builtInRegistryHolder());
        modified.put(STAND_PROOF, members);

        AtomicInteger blasts = new AtomicInteger();
        Consumer<ExplosionEvent.Detonate> listener = event -> {
            if (event.getLevel() == level && event.getExplosion().getDirectSourceEntity() == owner) {
                blasts.incrementAndGet();
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ExplosionEvent.Detonate.class, listener);
        try {
            BuiltInRegistries.ITEM.bindTags(modified);
            helper.assertTrue(new ItemStack(protectedItem).is(STAND_PROOF) && !new ItemStack(ORDINARY).is(STAND_PROOF),
                    "The temporary tag must protect the registered mock item and leave the comparator untagged");
            test.accept(owner, blasts);
        } finally {
            BuiltInRegistries.ITEM.bindTags(original);
            NeoForge.EVENT_BUS.unregister(listener);
            owner.getInventory().clearContent();
        }
        helper.succeed();
    }
}
