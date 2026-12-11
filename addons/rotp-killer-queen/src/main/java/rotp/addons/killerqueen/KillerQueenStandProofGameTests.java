package rotp.addons.killerqueen;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.killerqueen.KillerQueenGameTests.MockPlayerCleanup;
import rotp.addons.killerqueen.state.ItemBombService;

@EventBusSubscriber(modid = KillerQueenAddon.MOD_ID)
@GameTestHolder(KillerQueenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KillerQueenStandProofGameTests {
    public static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation PROOF_TEST_ITEM = KillerQueenAddon.id("stand_proof_test_item");
    private static final double RANGE = ItemBombService.LEGACY_RANGE;

    private KillerQueenStandProofGameTests() {}

    @SubscribeEvent
    public static void registerStandProofFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items -> items.register(PROOF_TEST_ITEM, new Item(new Item.Properties())));
        }
    }

    @GameTest(template = "empty", batch = "kqStandProofMark", timeoutTicks = 20)
    public static void standProofOffhandStackCannotBeMarked(GameTestHelper helper) {
        BlockPos pad = KillerQueenGameTests.sheerHeartPad(helper, true);
        ServerPlayer owner = KillerQueenGameTests.makeCompatibleMockPlayer(helper, "kq-proof-mark", pad);
        helper.testInfo.addListener(new MockPlayerCleanup(helper, owner));
        Item fixture = proofTestItem(helper);
        Runnable restoreTags = bindStandProof(fixture);
        try {
            ItemStack ordinary = new ItemStack(Items.STICK, 3);
            helper.assertTrue(!ordinary.is(STAND_PROOF), "fixture: the ordinary offhand stack is tagged");
            ItemStack bomb = markOne(helper, owner, ordinary);
            helper.assertTrue(bomb.getCount() == 1 && ItemBombService.isBomb(bomb, owner.getUUID())
                            && ItemStack.matches(owner.getOffhandItem(), ordinary.copyWithCount(2)),
                    "An ordinary offhand stack did not split into its bomb and remainder.");
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

            ItemStack proof = proofStack(helper, fixture, 3);
            owner.setItemInHand(InteractionHand.OFF_HAND, proof.copy());
            boolean eligible = ItemBombService.canMark(owner);
            boolean marked = ItemBombService.markOffhandItem(owner);
            helper.assertTrue(!eligible && !marked && owner.getMainHandItem().isEmpty()
                            && ItemStack.matches(owner.getOffhandItem(), proof),
                    "Killer Queen accepted, split, or transformed a stand_proof offhand stack.");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kqStandProofDetonate", timeoutTicks = 20)
    public static void newlyTaggedBombsCannotArmDetonationOrBeConsumed(GameTestHelper helper) {
        BlockPos pad = KillerQueenGameTests.sheerHeartPad(helper, true);
        ServerPlayer owner = KillerQueenGameTests.makeCompatibleMockPlayer(helper, "kq-proof-bombs", pad);
        owner.setInvulnerable(true);
        MockPlayerCleanup cleanup = new MockPlayerCleanup(helper, owner);
        helper.testInfo.addListener(cleanup);
        ServerLevel level = helper.getLevel();
        Cow carrier = EntityType.COW.create(level);
        helper.assertTrue(carrier != null, "fixture: could not create the item bomb carrier");
        cleanup.entities.add(carrier);
        carrier.moveTo(owner.getX(), owner.getY(), owner.getZ() + 6.0D, 0.0F, 0.0F);
        carrier.setNoAi(true);
        carrier.setInvulnerable(true);
        helper.assertTrue(level.addFreshEntity(carrier), "fixture: the item bomb carrier did not spawn");
        var search = owner.getBoundingBox().inflate(RANGE);
        var livingInRange = level.getEntitiesOfClass(LivingEntity.class, search, LivingEntity::isAlive);
        helper.assertTrue(livingInRange.contains(owner) && livingInRange.contains(carrier),
                "fixture: the bomb owner or carrier was missing from the server detonation area");

        Item fixture = proofTestItem(helper);
        ItemStack ordinary = markOne(helper, owner, new ItemStack(Items.STICK));
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        owner.getInventory().setItem(9, ordinary.copyWithCount(3));
        assertOrdinaryBombDetonates(helper, owner, "player inventory",
                () -> owner.getInventory().getItem(9).isEmpty());
        carrier.setItemSlot(EquipmentSlot.OFFHAND, ordinary.copyWithCount(2));
        assertOrdinaryBombDetonates(helper, owner, "mob equipment", () -> carrier.getOffhandItem().isEmpty());
        Vec3 ground = owner.position().add(6.0D, 0.0D, 0.0D);
        ItemEntity ordinaryDrop = spawnBomb(helper, cleanup, ground, ordinary);
        assertOrdinaryBombDetonates(helper, owner, "ground", ordinaryDrop::isRemoved);

        ItemStack willBeProtected = new ItemStack(fixture);
        willBeProtected.set(DataComponents.CUSTOM_NAME, Component.literal("Protected item bomb fixture"));
        ItemStack oldBomb = markOne(helper, owner, willBeProtected);
        ItemStack held = oldBomb.copyWithCount(3);
        ItemStack equipped = oldBomb.copyWithCount(2);
        ItemStack dropped = oldBomb.copyWithCount(4);
        owner.setItemInHand(InteractionHand.MAIN_HAND, held.copy());
        carrier.setItemSlot(EquipmentSlot.MAINHAND, equipped.copy());
        ItemEntity proofDrop = spawnBomb(helper, cleanup, ground, dropped);
        helper.assertTrue(ItemBombService.hasBombsInRange(owner, RANGE)
                        && ItemStack.matches(held, owner.getMainHandItem())
                        && ItemStack.matches(equipped, carrier.getMainHandItem())
                        && level.getEntitiesOfClass(ItemEntity.class, search).contains(proofDrop),
                "fixture: the future stand_proof bombs were not armed in range");

        // A data pack can tag a stack that already carries an owner's bomb marker.
        Runnable restoreTags = bindStandProof(fixture);
        try {
            helper.assertTrue(held.is(STAND_PROOF) && !ordinary.is(STAND_PROOF),
                    "fixture: the canonical tag did not distinguish the already armed stacks");
            boolean available = ItemBombService.hasBombsInRange(owner, RANGE);
            int proofDetonations = ItemBombService.detonate(owner, RANGE);

            helper.assertTrue(!available && proofDetonations == 0
                            && ItemStack.matches(held, owner.getMainHandItem())
                            && ItemStack.matches(equipped, carrier.getMainHandItem())
                            && helper.getLevel().getEntity(proofDrop.getUUID()) == proofDrop
                            && ItemStack.matches(dropped, proofDrop.getItem()),
                    "Already armed stand_proof bombs enabled detonation or lost a protected stack "
                            + "(available " + available + ", detonations " + proofDetonations + ").");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    public static Item proofTestItem(GameTestHelper helper) {
        Item fixture = BuiltInRegistries.ITEM.get(PROOF_TEST_ITEM);
        helper.assertTrue(fixture != Items.AIR, "fixture: the stand_proof test item was not registered");
        return fixture;
    }

    public static ItemStack proofStack(GameTestHelper helper, Item fixture, int count) {
        ItemStack stack = new ItemStack(fixture, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Protected item fixture"));
        helper.assertTrue(stack.is(STAND_PROOF), "fixture: the test item is missing its canonical stand_proof tag");
        return stack;
    }

    public static Runnable bindStandProof(Item fixture) {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        original.putIfAbsent(STAND_PROOF, List.of());
        Map<TagKey<Item>, List<Holder<Item>>> testTags = new IdentityHashMap<>(original);
        List<Holder<Item>> holders = new ArrayList<>(original.get(STAND_PROOF));
        holders.add(fixture.builtInRegistryHolder());
        testTags.put(STAND_PROOF, holders);
        BuiltInRegistries.ITEM.bindTags(testTags);
        return () -> BuiltInRegistries.ITEM.bindTags(original);
    }

    private static void assertOrdinaryBombDetonates(
            GameTestHelper helper, ServerPlayer owner, String location, BooleanSupplier consumed) {
        boolean available = ItemBombService.hasBombsInRange(owner, RANGE);
        int detonations = ItemBombService.detonate(owner, RANGE);
        boolean removed = consumed.getAsBoolean();
        helper.assertTrue(available && detonations == 1 && removed,
                "Ordinary bomb at " + location + " did not detonate "
                        + "(available " + available + ", detonations " + detonations + ", consumed " + removed + ").");
    }

    private static ItemStack markOne(GameTestHelper helper, ServerPlayer owner, ItemStack stack) {
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        owner.setItemInHand(InteractionHand.OFF_HAND, stack.copy());
        helper.assertTrue(ItemBombService.canMark(owner) && ItemBombService.markOffhandItem(owner),
                "fixture: an untagged offhand stack could not be armed");
        return owner.getMainHandItem().copy();
    }

    private static ItemEntity spawnBomb(GameTestHelper helper, MockPlayerCleanup cleanup, Vec3 pos, ItemStack stack) {
        ItemEntity drop = new ItemEntity(helper.getLevel(), pos.x, pos.y, pos.z, stack.copy());
        cleanup.entities.add(drop);
        drop.setPickUpDelay(Short.MAX_VALUE);
        helper.assertTrue(helper.getLevel().addFreshEntity(drop), "fixture: the ground bomb did not spawn");
        return drop;
    }
}
