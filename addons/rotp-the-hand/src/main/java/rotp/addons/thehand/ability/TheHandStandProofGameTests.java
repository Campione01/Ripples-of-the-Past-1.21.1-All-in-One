package rotp.addons.thehand.ability;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.thehand.TheHandAddon;
import rotp.addons.thehand.ability.TheHandGameTests.TestContext;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@EventBusSubscriber(modid = TheHandAddon.MOD_ID)
@GameTestHolder(TheHandAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TheHandStandProofGameTests {
    private static final ResourceLocation DUMMY_ID = TheHandAddon.id("stand_proof_test_item");
    private static final TagKey<Item> PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final int WAIT_TICKS = 200 + GameTestChunkTickets.WAIT_TICKS;
    private static final short ERASE_ITEM_KEY = 105;

    private TheHandStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixtureItem(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items ->
                    items.register(DUMMY_ID, new Item(new Item.Properties().durability(100))));
        }
    }

    @GameTest(template = "empty", batch = "the_hand_stand_proof", timeoutTicks = WAIT_TICKS)
    public static void eraseItemRefusesTaggedOffhand(GameTestHelper helper) {
        withStandAndTag(helper, (context, dummy) -> {
            var ability = eraseItem(context);
            context.owner().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 16));
            helper.assertTrue(ability.checkSpecificConditions(context.power()).isPositive(),
                    "Ordinary offhand items must still permit Erase Item.");
            for (Item legacy : List.of(Items.BEDROCK, Items.BARRIER)) {
                context.owner().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(legacy));
                helper.assertFalse(ability.checkSpecificConditions(context.power()).isPositive(),
                        "Bedrock and barrier must still be protected from Erase Item.");
            }
            context.owner().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(dummy));
            helper.assertFalse(ability.checkSpecificConditions(context.power()).isPositive(),
                    "Erase Item preflight accepted a stand-proof offhand stack.");
        });
    }

    @GameTest(template = "empty", batch = "the_hand_stand_proof", timeoutTicks = WAIT_TICKS)
    public static void heldEraseItemPreservesTaggedReplacement(GameTestHelper helper) {
        withStandAndTag(helper, (context, dummy) -> {
            var ability = eraseItem(context);
            ItemStack ordinary = new ItemStack(Items.DIRT, 16);
            context.owner().setItemInHand(InteractionHand.OFF_HAND, ordinary);
            try {
                TheHandGameTests.pressHold(helper, context, ability, ERASE_ITEM_KEY,
                        TheHandEraseItemAbility.EraseItemAction.class);
                var action = (TheHandEraseItemAbility.EraseItemAction)
                        LivingComponentAction.getCurEntityAction(context.stand());
                helper.assertTrue(action.getPhase() == ActionPhase.PERFORM,
                        "Erase Item HOLD must begin in its perform phase.");
                var standActions = LivingComponentAction.getComponent(context.stand());
                while (!action.isOver()
                        && action.getPhaseTick() < TheHandEraseItemAbility.HOLD_BEFORE_ERASE_TICKS) {
                    standActions.tick();
                    helper.assertTrue(ordinary.getCount() == 16,
                            "Erase Item took from the offhand within half a second, at tick " + action.getPhaseTick());
                }
                action.actionTick();
                helper.assertTrue(ordinary.getCount() == 16 - TheHandEraseItemAbility.UNLOCKED_ERASE_COUNT,
                        "An active Erase Item did not consume ordinary offhand items.");

                ItemStack tagged = new ItemStack(dummy);
                ItemStack expected = tagged.copy();
                context.owner().setItemInHand(InteractionHand.OFF_HAND, tagged);
                boolean mayContinue = ability.checkHeldSpecificConditions(action, context.power()).isPositive();
                action.actionTick();
                helper.assertTrue(ItemStack.matches(expected, context.owner().getOffhandItem()),
                        "An active Erase Item consumed a stand-proof offhand replacement.");
                helper.assertFalse(mayContinue,
                        "Erase Item held preflight accepted a stand-proof offhand replacement.");
            } finally {
                AbilityInput.keyRelease(ERASE_ITEM_KEY, context.owner());
            }
        });
    }

    @GameTest(template = "empty", batch = "the_hand_stand_proof", timeoutTicks = WAIT_TICKS)
    public static void erasurePreservesTaggedArmor(GameTestHelper helper) {
        withStandAndTag(helper, (context, dummy) -> {
            var target = EntityType.HUSK.create(helper.getLevel());
            Vec3 position = context.stand().position().add(0.75D, 0.0D, 0.0D);
            target.moveTo(position.x, position.y, position.z);
            ItemStack taggedHead = new ItemStack(dummy);
            taggedHead.setDamageValue(98);
            ItemStack taggedChest = new ItemStack(dummy);
            taggedChest.setDamageValue(7);
            ItemStack ordinary = new ItemStack(Items.IRON_LEGGINGS);
            ordinary.setDamageValue(ordinary.getMaxDamage() - 1);
            target.setItemSlot(EquipmentSlot.HEAD, taggedHead);
            target.setItemSlot(EquipmentSlot.CHEST, taggedChest);
            target.setItemSlot(EquipmentSlot.LEGS, ordinary);
            helper.assertTrue(helper.getLevel().addFreshEntity(target), "Could not add the erasure target.");
            try {
                helper.assertTrue(TheHandCombat.attack(context.stand(), target, 1.0F, 1.0F, false),
                        "The erasure strike must still hit the armor wearer.");
                helper.assertTrue(target.getItemBySlot(EquipmentSlot.LEGS).isEmpty(),
                        "Erasure did not break ordinary armor near its durability limit.");
                helper.assertTrue(taggedHead.getCount() == 1 && taggedHead.getDamageValue() == 98
                                && taggedChest.getCount() == 1 && taggedChest.getDamageValue() == 7,
                        "Erasure broke or eroded stand-proof armor.");
            } finally {
                target.discard();
            }
        });
    }

    @GameTest(template = "empty", batch = "the_hand_stand_proof", timeoutTicks = WAIT_TICKS)
    public static void sweepPreservesTaggedItemFrame(GameTestHelper helper) {
        withStandAndTag(helper, (context, dummy) -> {
            BlockPos pos = context.stand().blockPosition();
            ItemFrame tagged = new ItemFrame(helper.getLevel(), pos.west(), Direction.NORTH);
            ItemFrame ordinary = new ItemFrame(helper.getLevel(), pos.east(), Direction.NORTH);
            tagged.setItem(new ItemStack(dummy), false);
            ordinary.setItem(new ItemStack(Items.DIRT), false);
            assertSweepPreserves(helper, context, tagged, ordinary, ItemFrame::getItem, "item frame");
        });
    }

    @GameTest(template = "empty", batch = "the_hand_stand_proof", timeoutTicks = WAIT_TICKS)
    public static void sweepPreservesTaggedArmorStand(GameTestHelper helper) {
        withStandAndTag(helper, (context, dummy) -> {
            Vec3 pos = context.stand().position();
            ArmorStand tagged = new ArmorStand(helper.getLevel(), pos.x - 1, pos.y, pos.z);
            ArmorStand ordinary = new ArmorStand(helper.getLevel(), pos.x + 1, pos.y, pos.z);
            tagged.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(dummy));
            ordinary.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.STICK));
            assertSweepPreserves(helper, context, tagged, ordinary, ArmorStand::getOffhandItem, "armor stand");
        });
    }

    @GameTest(template = "empty", batch = "the_hand_stand_proof", timeoutTicks = WAIT_TICKS)
    public static void sweepPreservesTaggedThrownItem(GameTestHelper helper) {
        withStandAndTag(helper, (context, dummy) -> {
            Vec3 pos = context.stand().position();
            Snowball tagged = new Snowball(helper.getLevel(), pos.x - 1, pos.y + 1, pos.z);
            Snowball ordinary = new Snowball(helper.getLevel(), pos.x + 1, pos.y + 1, pos.z);
            tagged.setItem(new ItemStack(dummy));
            assertSweepPreserves(helper, context, tagged, ordinary, Snowball::getItem, "thrown item");
        });
    }

    @GameTest(template = "empty", batch = "the_hand_stand_proof", timeoutTicks = WAIT_TICKS)
    public static void sweepPreservesTaggedArrowPickup(GameTestHelper helper) {
        withStandAndTag(helper, (context, dummy) -> {
            Vec3 pos = context.stand().position();
            Arrow tagged = new Arrow(helper.getLevel(), pos.x - 1, pos.y + 1, pos.z, new ItemStack(dummy), null);
            Arrow ordinary = new Arrow(helper.getLevel(), pos.x + 1, pos.y + 1, pos.z, new ItemStack(Items.ARROW), null);
            assertSweepPreserves(helper, context, tagged, ordinary, Arrow::getPickupItem, "arrow pickup");
        });
    }

    private static TheHandEraseItemAbility eraseItem(TestContext context) {
        return (TheHandEraseItemAbility) context.power().getAbility(TheHandAddon.ERASE_ITEM_NAME);
    }

    private static <T extends Entity> void assertSweepPreserves(GameTestHelper helper, TestContext context,
            T tagged, T ordinary, Function<T, ItemStack> item, String holder) {
        try {
            ItemStack expected = item.apply(tagged).copy();
            helper.assertTrue(expected.is(PROOF) && !item.apply(ordinary).is(PROOF),
                    "The sweep fixture needs one tagged and one ordinary " + holder + ".");
            helper.assertTrue(helper.getLevel().addFreshEntity(tagged) && helper.getLevel().addFreshEntity(ordinary),
                    "Could not add both " + holder + " sweep targets.");
            TheHandCombat.eraseSweep(context.stand(), 1.0F, 0);
            helper.assertTrue(ordinary.isRemoved(), "Erasure sweep did not discard the ordinary " + holder + ".");
            helper.assertTrue(!tagged.isRemoved() && ItemStack.matches(expected, item.apply(tagged)),
                    "Erasure sweep discarded or changed a " + holder + " carrying a stand-proof item.");
        } finally {
            tagged.discard();
            ordinary.discard();
        }
    }

    private static void withStandAndTag(GameTestHelper helper, BiConsumer<TestContext, Item> test) {
        TestContext context = TheHandGameTests.prepareTheHand(helper);
        TheHandGameTests.onceStandTicks(helper, context, () -> {
            try {
                var items = BuiltInRegistries.ITEM;
                Item dummy = items.get(DUMMY_ID);
                helper.assertTrue(DUMMY_ID.equals(items.getKey(dummy)), "The GameTest fixture item is not registered.");
                Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
                items.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
                Map<TagKey<Item>, List<Holder<Item>>> tagged = new IdentityHashMap<>(original);
                List<Holder<Item>> protectedItems = new ArrayList<>(original.getOrDefault(PROOF, List.of()));
                protectedItems.add(dummy.builtInRegistryHolder());
                tagged.put(PROOF, protectedItems);
                try {
                    items.bindTags(tagged);
                    helper.assertTrue(new ItemStack(dummy).is(PROOF), "The fixture item is missing its stand-proof tag.");
                    test.accept(context, dummy);
                } finally {
                    items.bindTags(original);
                }
            } finally {
                TheHandGameTests.cleanup(context);
            }
            helper.succeed();
        });
    }
}
