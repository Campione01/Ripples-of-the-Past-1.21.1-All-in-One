package rotp.addons.kraftwork;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.addons.kraftwork.entity.KraftWorkItemProjectile;
import rotp.addons.kraftwork.entity.KraftWorkProjectileFactory;
import rotp.addons.kraftwork.state.KraftWorkLockService;

@EventBusSubscriber(modid = KraftWorkAddon.MOD_ID)
@GameTestHolder(KraftWorkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KraftWorkStandProofGameTests {
    private static final ResourceLocation TEST_PART_ID =
            KraftWorkAddon.id("gametest_protected_part");
    private static final TagKey<Item> STAND_PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));

    private KraftWorkStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM,
                    items -> items.register(TEST_PART_ID, new Item(new Item.Properties().durability(128))));
        }
    }

    @GameTest(template = "empty", batch = "kraft_work_stand_proof", timeoutTicks = 20)
    public static void creativePlacementMovesAndRecoversTheOriginalProtectedStack(GameTestHelper helper) {
        Item part = fixtureItem(helper);
        ItemStack original = fixtureStack(part);
        ItemStack ordinary = new ItemStack(Items.IRON_SWORD);
        ServerPlayer owner = creativeOwner(helper, "kw-proof-move");
        Runnable restoreTags = bindTestTag(part);
        try {
            helper.assertTrue(original.is(STAND_PROOF) && !ordinary.is(STAND_PROOF),
                    "Kraft Work protected and ordinary fixture tags are incorrect");

            owner.setItemInHand(InteractionHand.OFF_HAND, ordinary.copy());
            helper.assertTrue(placeHeld(helper, owner) == 1,
                    "Ordinary creative placement did not create a projectile");
            var ordinaryCarrier = onlyItemCarrier(helper, owner);
            helper.assertTrue(ItemStack.matches(ordinary, owner.getOffhandItem())
                            && ItemStack.matches(ordinary, ordinaryCarrier.getItem()),
                    "Ordinary creative placement changed its source or projectile");
            ordinaryCarrier.discard();

            owner.setItemInHand(InteractionHand.OFF_HAND, original.copy());
            helper.assertTrue(placeHeld(helper, owner) == 1,
                    "Kraft Work refused a reversible protected placement");
            helper.assertTrue(owner.getOffhandItem().isEmpty(),
                    "Creative Kraft Work copied the protected source instead of moving it");

            var carrier = onlyItemCarrier(helper, owner);
            helper.assertTrue(ItemStack.matches(original, carrier.getItem())
                            && carrier.pickup == AbstractArrow.Pickup.ALLOWED
                            && !carrier.willBeRemovedOnEntityHit() && !carrier.removeAfterHitting(),
                    "The protected carrier did not preserve the original stack and its recovery");
            helper.assertTrue(KraftWorkLockService.releaseTarget(owner, carrier),
                    "The protected carrier could not be released");
            carrier.inGround = true;
            carrier.playerTouch(owner);
            var recoveredSlots = new ArrayList<Integer>();
            for (int index = 0; index < owner.getInventory().getContainerSize(); index++) {
                ItemStack stack = owner.getInventory().getItem(index);
                if (stack.is(part)) {
                    recoveredSlots.add(index);
                }
            }
            helper.assertTrue(carrier.isRemoved() && recoveredSlots.size() == 1,
                    "Kraft Work pickup did not return exactly one original protected stack");
            var recovered = owner.getInventory().getItem(recoveredSlots.getFirst());
            helper.assertTrue(ItemStack.matches(original, recovered),
                    "Kraft Work pickup changed the components of the protected stack");
            owner.getInventory().setItem(recoveredSlots.getFirst(), ItemStack.EMPTY);
            owner.setItemInHand(InteractionHand.OFF_HAND, recovered);
            assertNullificationReturnsOriginal(helper, owner, original);
        } finally {
            restoreTags.run();
            cleanup(helper, owner);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kraft_work_stand_proof", timeoutTicks = 20)
    public static void protectedPlacementRejectsConsumingAndTransformingPaths(GameTestHelper helper) {
        Item part = fixtureItem(helper);
        ServerPlayer owner = creativeOwner(helper, "kw-proof-reject");
        Runnable restoreTags = bindTestTag(part, Items.FIRE_CHARGE, Items.TOTEM_OF_UNDYING);
        try {
            ItemStack consumable = fixtureStack(part);
            consumable.set(DataComponents.FOOD, Items.APPLE.getDefaultInstance().get(DataComponents.FOOD));
            ItemStack fireCharge = new ItemStack(Items.FIRE_CHARGE, 2);
            helper.assertTrue(consumable.is(STAND_PROOF) && fireCharge.is(STAND_PROOF),
                    "Kraft Work destructive fixture items must be protected");
            assertRejected(helper, owner, consumable, "impact-consumed item");
            assertRejected(helper, owner, fireCharge, "transformed fire charge");
            assertRejected(helper, owner, new ItemStack(Items.TOTEM_OF_UNDYING), "impact-consumed totem");
            owner.setGameMode(GameType.SURVIVAL);
            assertRejected(helper, owner, consumable, "survival impact-consumed item");
            assertRejected(helper, owner, fireCharge, "survival transformed fire charge");
        } finally {
            restoreTags.run();
            cleanup(helper, owner);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kraft_work_stand_proof", timeoutTicks = 20)
    public static void protectedPlacementKeepsTheSourceWhenTheCarrierSpawnIsCanceled(GameTestHelper helper) {
        Item part = fixtureItem(helper);
        ItemStack original = fixtureStack(part);
        ServerPlayer owner = creativeOwner(helper, "kw-proof-veto");
        Runnable restoreTags = bindTestTag(part);
        List<KraftWorkItemProjectile> canceled = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> veto = event -> {
            if (event.getLevel() == helper.getLevel()
                    && event.getEntity() instanceof KraftWorkItemProjectile carrier
                    && carrier.getOwner() == owner && carrier.getItem().is(part)) {
                canceled.add(carrier);
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, veto);
        try {
            helper.assertTrue(original.is(STAND_PROOF), "Kraft Work canceled fixture item must be protected");
            owner.setItemInHand(InteractionHand.OFF_HAND, original.copy());
            int taken = placeHeld(helper, owner);
            helper.assertTrue(canceled.size() == 1, "The protected carrier spawn did not reach the veto");
            helper.assertTrue(taken == 0 && ItemStack.matches(original, owner.getOffhandItem())
                            && ownedProjectiles(helper, owner).isEmpty(),
                    "Kraft Work reported a canceled protected carrier as a successful placement");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
            restoreTags.run();
            cleanup(helper, owner);
        }
        helper.succeed();
    }

    private static void assertNullificationReturnsOriginal(GameTestHelper helper, ServerPlayer owner,
            ItemStack original) {
        helper.assertTrue(placeHeld(helper, owner) == 1 && owner.getOffhandItem().isEmpty(),
                "Kraft Work could not place the recovered protected stack");
        var carrier = onlyItemCarrier(helper, owner);
        CompoundTag saved = carrier.saveWithoutId(new CompoundTag());
        carrier.discard();

        var level = helper.getLevel();
        var reloaded = new KraftWorkItemProjectile(KraftWorkAddon.KW_ITEM.get(), level);
        reloaded.load(saved);
        helper.assertTrue(level.addFreshEntity(reloaded), "Could not reload the protected carrier");
        var area = reloaded.getBoundingBox().inflate(2.0D);
        var caster = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(2, 2, 1));
        try {
            StandNullificationEvent.post(caster, reloaded.position(), 2.0D,
                    ResourceLocation.fromNamespaceAndPath("geraddon", "disabler"));
            var drops = level.getEntitiesOfClass(ItemEntity.class, area,
                    drop -> drop.getItem().is(original.getItem()));
            helper.assertTrue(reloaded.isRemoved() && drops.size() == 1
                            && ItemStack.matches(original, drops.getFirst().getItem()),
                    "Nullification did not return exactly one original protected stack after reload");
        } finally {
            caster.discard();
            level.getEntitiesOfClass(ItemEntity.class, area,
                    drop -> drop.getItem().is(original.getItem())).forEach(Entity::discard);
        }
    }

    private static Item fixtureItem(GameTestHelper helper) {
        Item part = BuiltInRegistries.ITEM.get(TEST_PART_ID);
        helper.assertTrue(part != Items.AIR, "The Kraft Work protected mock item was not registered");
        return part;
    }

    private static ItemStack fixtureStack(Item item) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Kraft Work protected fixture"));
        stack.setDamageValue(17);
        return stack;
    }

    private static ServerPlayer creativeOwner(GameTestHelper helper, String name) {
        ServerPlayer owner = KraftWorkGameTests.makeCompatibleMockPlayer(helper, name);
        owner.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        owner.setXRot(0.0F);
        owner.setYRot(0.0F);
        owner.setGameMode(GameType.CREATIVE);
        return owner;
    }

    private static int placeHeld(GameTestHelper helper, ServerPlayer owner) {
        return KraftWorkProjectileFactory.placeHeld(helper.getLevel(), owner, null, owner.getOffhandItem());
    }

    private static void assertRejected(GameTestHelper helper, ServerPlayer owner, ItemStack before, String path) {
        owner.setItemInHand(InteractionHand.OFF_HAND, before.copy());
        helper.assertTrue(placeHeld(helper, owner) == 0 && ItemStack.matches(before, owner.getOffhandItem())
                        && ownedProjectiles(helper, owner).isEmpty(),
                "Kraft Work accepted a protected destructive placement (" + path + ")");
    }

    private static List<Projectile> ownedProjectiles(GameTestHelper helper, ServerPlayer owner) {
        return helper.getLevel().getEntitiesOfClass(
                Projectile.class, owner.getBoundingBox().inflate(4.0D),
                projectile -> projectile.getOwner() == owner);
    }

    private static KraftWorkItemProjectile onlyItemCarrier(GameTestHelper helper, ServerPlayer owner) {
        List<Projectile> carriers = ownedProjectiles(helper, owner);
        helper.assertTrue(carriers.size() == 1
                        && carriers.getFirst() instanceof KraftWorkItemProjectile
                        && KraftWorkLockService.state(carriers.getFirst()).locked(),
                "Kraft Work placement did not create one locked item carrier");
        return (KraftWorkItemProjectile) carriers.getFirst();
    }

    private static void cleanup(GameTestHelper helper, ServerPlayer owner) {
        ownedProjectiles(helper, owner).forEach(Entity::discard);
        owner.connection.disconnect(Component.literal("Kraft Work stand proof GameTest complete"));
    }

    private static Runnable bindTestTag(Item... protectedItems) {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair ->
                original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> replacement = new IdentityHashMap<>(original);
        var holders = new ArrayList<>(original.getOrDefault(STAND_PROOF, List.of()));
        for (Item item : protectedItems) {
            holders.add(item.builtInRegistryHolder());
        }
        replacement.put(STAND_PROOF, holders);
        BuiltInRegistries.ITEM.bindTags(replacement);
        return () -> BuiltInRegistries.ITEM.bindTags(original);
    }
}
