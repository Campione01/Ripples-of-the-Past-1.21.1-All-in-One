package rotp.addons.frosttraveler.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.addons.frosttraveler.FrostTravelerTags;
import rotp.addons.frosttraveler.ability.CreamOperations;
import rotp.addons.frosttraveler.ability.CreamStandActionAbility;
import rotp.addons.frosttraveler.state.CreamOngoingEffects;
import rotp.addons.frosttraveler.state.CreamStarterService;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@EventBusSubscriber(modid = FrostTravelerAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("frost_injection")
@PrefixGameTestTemplate(false)
public final class FrostInjectionGameTests {
    private static final short KEY = 71;
    private static final ResourceLocation NULLIFICATION = FrostTravelerAddon.id("gametest_nullification");
    private static final TagKey<Item> STAND_PROOF = TagKey.create(
            Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation PROTECTED_PAYLOAD = FrostTravelerAddon.id("gametest_protected_payload");
    private static final ResourceLocation PROTECTED_ARROW = FrostTravelerAddon.id("gametest_protected_arrow");

    private FrostInjectionGameTests() {}

    @SubscribeEvent
    public static void registerFixtures(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")
                && "frost_injection".equals(System.getProperty("neoforge.enabledGameTestNamespaces"))) {
            event.register(Registries.ITEM, items -> {
                items.register(PROTECTED_PAYLOAD, new Item(new Item.Properties()));
                items.register(PROTECTED_ARROW, new StandArrowItem(StandArrowItem.properties(Rarity.RARE, 16)));
            });
        }
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void flintAndSteelAdmissionAndCallbackCannotSpendInventoryOrStamina(GameTestHelper helper) {
        try (Fixture fixture = new Fixture(helper)) {
            fixture.prepare(new ItemStack(Items.FLINT_AND_STEEL));
            ItemStack before = fixture.player.getOffhandItem().copy();
            float stamina = fixture.power.getStamina();
            int ammo = CreamStarterService.state(fixture.player).ammo();
            helper.assertTrue(!fixture.injection.checkConditions(fixture.power).isPositive(),
                    "The registered cs_item conditions admitted Flint and Steel");
            helper.assertTrue(!CreamOperations.injectOffhandItem(fixture.player, fixture.target),
                    "The production callback accepted the invalid item");
            helper.assertTrue(ItemStack.isSameItemSameComponents(before, fixture.player.getOffhandItem())
                            && before.getCount() == fixture.player.getOffhandItem().getCount()
                            && fixture.power.getStamina() == stamina
                            && CreamStarterService.state(fixture.player).ammo() == ammo
                            && fixture.target.getRemainingFireTicks() <= 0,
                    "Invalid injection spent inventory, durability, stamina, ammo or applied fire");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void fireChargeUsesRegisteredHeldInjectionAndDonorFiveSecondFire(GameTestHelper helper) {
        try (Fixture fixture = new Fixture(helper)) {
            fixture.prepare(new ItemStack(Items.FIRE_CHARGE, 2));
            float stamina = fixture.power.getStamina();
            fixture.performHeld();
            helper.assertTrue(fixture.target.getRemainingFireTicks() == 100
                            && fixture.player.getOffhandItem().is(Items.FIRE_CHARGE)
                            && fixture.player.getOffhandItem().getCount() == 1
                            && Math.abs(stamina - fixture.power.getStamina()
                                    - CreamOperations.ITEM_INJECTION_STAMINA) < 0.001F,
                    "Real Fire Charge injection changed its donor fire, item or stamina cost");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void remainingDonorTableKeepsRealInjectionAndConditionalArrowAdmission(GameTestHelper helper) {
        try (Fixture fixture = new Fixture(helper)) {
            List<ItemStack> items = new ArrayList<>();
            for (Item item : new Item[] { Items.CHORUS_FRUIT, Items.ENDER_EYE, Items.SNOWBALL,
                    Items.SNOW, Items.SNOW_BLOCK, Items.ICE, Items.PACKED_ICE, Items.BLUE_ICE,
                    Items.BLAZE_POWDER, Items.BLAZE_ROD, Items.LAVA_BUCKET, Items.GLOWSTONE_DUST,
                    Items.SPECTRAL_ARROW, Items.GLOWSTONE, Items.MILK_BUCKET, Items.APPLE,
                    Items.ENCHANTED_GOLDEN_APPLE }) {
                items.add(new ItemStack(item));
            }
            ItemStack potion = new ItemStack(Items.POTION);
            potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.SWIFTNESS));
            items.add(potion);
            for (ItemStack item : items) {
                fixture.prepare(item);
                float stamina = fixture.power.getStamina();
                fixture.performHeld();
                helper.assertTrue(fixture.player.getOffhandItem().isEmpty()
                                && Math.abs(stamina - fixture.power.getStamina()
                                        - CreamOperations.ITEM_INJECTION_STAMINA) < 0.001F,
                        "A retained donor item failed production injection: " + item.getItem());
            }
            fixture.prepare(new ItemStack(ModItems.STAND_ARROW.get()));
            helper.assertTrue(fixture.injection.checkConditions(fixture.power).isPositive(),
                    "Conditional Stand Arrow admission was lost");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void standProofMeatIsSkippedBeforeConsumingOrdinaryMeat(GameTestHelper helper) {
        Runnable restoreTags = bindFixtureTags();
        try (Fixture fixture = new Fixture(helper)) {
            ItemStack protectedMeat = new ItemStack(BuiltInRegistries.ITEM.get(PROTECTED_PAYLOAD), 3);
            ItemStack ordinaryMeat = new ItemStack(Items.LEATHER, 2);
            helper.assertTrue(protectedMeat.is(STAND_PROOF) && protectedMeat.is(FrostTravelerTags.EXCELLENT_MEAT)
                            && !ordinaryMeat.is(STAND_PROOF) && ordinaryMeat.is(FrostTravelerTags.GOOD_MEAT),
                    "Fixture: meat tags did not select the protected and ordinary inputs");

            var inventory = fixture.player.getInventory();
            var cream = CreamStarterService.state(fixture.player);
            int ammo = cream.ammo();
            ItemStack sprayer = fixture.player.getMainHandItem().copy();
            ItemStack protectedBefore = protectedMeat.copy();
            inventory.setItem(1, protectedMeat);
            boolean hasProtectedMeat = CreamOperations.hasMeatSource(fixture.player);
            boolean usedProtectedMeat = CreamOperations.fillFromItem(fixture.player);
            helper.assertTrue(!hasProtectedMeat && !usedProtectedMeat && cream.ammo() == ammo
                            && ItemStack.matches(inventory.getItem(1), protectedBefore)
                            && ItemStack.matches(fixture.player.getMainHandItem(), sprayer),
                    "FROST_STAND_PROOF_MEAT: protected meat was selected, spent or converted to ammo");

            inventory.setItem(2, ordinaryMeat);
            helper.assertTrue(CreamOperations.hasMeatSource(fixture.player)
                            && CreamOperations.fillFromItem(fixture.player)
                            && cream.ammo() == ammo + 80
                            && ItemStack.matches(inventory.getItem(1), protectedBefore)
                            && ItemStack.matches(inventory.getItem(2), new ItemStack(Items.LEATHER)),
                    "Item fill did not skip the higher-priority protected stack and consume one ordinary meat");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void standProofFoodCannotBeInjected(GameTestHelper helper) {
        Runnable restoreTags = bindFixtureTags();
        try (Fixture fixture = new Fixture(helper)) {
            FoodProperties food = new FoodProperties.Builder().nutrition(2).saturationModifier(0.2F)
                    .effect(new MobEffectInstance(MobEffects.REGENERATION, 100), 1.0F).build();
            ItemStack ordinary = new ItemStack(Items.APPLE, 2);
            ordinary.set(DataComponents.FOOD, food);
            assertOrdinaryInjection(fixture, ordinary, MobEffects.REGENERATION, 1);

            ItemStack protectedFood = new ItemStack(BuiltInRegistries.ITEM.get(PROTECTED_PAYLOAD), 2);
            protectedFood.set(DataComponents.FOOD, food);
            assertProtectedInjection(fixture, protectedFood, MobEffects.REGENERATION, "FROST_STAND_PROOF_FOOD");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void standProofPotionCannotBeInjected(GameTestHelper helper) {
        Runnable restoreTags = bindFixtureTags();
        try (Fixture fixture = new Fixture(helper)) {
            PotionContents potion = new PotionContents(Potions.SWIFTNESS);
            ItemStack ordinary = new ItemStack(Items.POTION);
            ordinary.set(DataComponents.POTION_CONTENTS, potion);
            assertOrdinaryInjection(fixture, ordinary, MobEffects.MOVEMENT_SPEED, 0);

            ItemStack protectedPotion = new ItemStack(BuiltInRegistries.ITEM.get(PROTECTED_PAYLOAD), 2);
            protectedPotion.set(DataComponents.POTION_CONTENTS, potion);
            assertProtectedInjection(fixture, protectedPotion, MobEffects.MOVEMENT_SPEED, "FROST_STAND_PROOF_POTION");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void standProofStandArrowCannotBeInjected(GameTestHelper helper) {
        Runnable restoreTags = bindFixtureTags();
        try (Fixture fixture = new Fixture(helper)) {
            ItemStack ordinaryArrow = new ItemStack(ModItems.STAND_ARROW.get());
            fixture.prepare(ordinaryArrow);
            helper.assertTrue(!ordinaryArrow.is(STAND_PROOF)
                            && CreamOperations.injectionTarget(fixture.player) == fixture.target
                            && fixture.injection.checkConditions(fixture.power).isPositive(),
                    "Fixture: registered injection did not admit the ordinary Stand Arrow aimed at the cow");
            // Use the cow for the existing aim check and a fresh Coco Jumbo for the arrow's real virus callback.
            LivingEntity ordinaryRecipient = spawnArrowRecipient(fixture);
            try {
                helper.assertTrue(CreamOperations.injectOffhandItem(fixture.player, ordinaryRecipient)
                                && fixture.player.getOffhandItem().isEmpty()
                                && ordinaryRecipient.hasEffect(ModStatusEffects.STAND_VIRUS),
                        "Ordinary Stand Arrow injection did not consume the arrow and apply the Stand Virus");
            } finally {
                ordinaryRecipient.discard();
            }

            ItemStack protectedArrow = new ItemStack(BuiltInRegistries.ITEM.get(PROTECTED_ARROW));
            protectedArrow.setDamageValue(2);
            helper.assertTrue(protectedArrow.getItem() instanceof StandArrowItem && protectedArrow.getDamageValue() == 2,
                    "Fixture: the protected arrow lacks Stand Arrow behavior or durability");
            LivingEntity protectedRecipient = spawnArrowRecipient(fixture);
            try {
                assertProtectedInjection(fixture, protectedRecipient, protectedArrow,
                        ModStatusEffects.STAND_VIRUS, "FROST_STAND_PROOF_ARROW");
            } finally {
                protectedRecipient.discard();
            }
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    private static LivingEntity spawnArrowRecipient(Fixture fixture) {
        var turtle = ModEntityTypes.COCO_JUMBO_TURTLE.get().create(fixture.helper.getLevel());
        fixture.helper.assertTrue(turtle != null, "Fixture: could not create Coco Jumbo");
        turtle.setNoAi(true);
        turtle.setNoGravity(true);
        turtle.setPos(fixture.player.position().add(0.0D, 4.0D, 0.0D));
        fixture.helper.assertTrue(fixture.helper.getLevel().addFreshEntity(turtle),
                "Fixture: could not register Coco Jumbo");
        return turtle;
    }

    private static void assertOrdinaryInjection(
            Fixture fixture, ItemStack item, Holder<MobEffect> effect, int remaining) {
        fixture.prepare(item);
        fixture.helper.assertTrue(!item.is(STAND_PROOF) && CreamOperations.injectionTarget(fixture.player) == fixture.target,
                "Fixture: ordinary injection lacks an untagged payload or real target");
        float stamina = fixture.power.getStamina();
        fixture.performHeld();
        fixture.helper.assertTrue(fixture.player.getOffhandItem().getCount() == remaining
                        && fixture.target.hasEffect(effect)
                        && Math.abs(stamina - fixture.power.getStamina() - CreamOperations.ITEM_INJECTION_STAMINA) < 0.001F,
                "Ordinary injection did not apply its payload and spend an item and stamina");
    }

    private static void assertProtectedInjection(
            Fixture fixture, ItemStack item, Holder<MobEffect> effect, String assertion) {
        assertProtectedInjection(fixture, fixture.target, item, effect, assertion);
    }

    private static void assertProtectedInjection(
            Fixture fixture, LivingEntity recipient, ItemStack item, Holder<MobEffect> effect, String assertion) {
        fixture.prepare(item);
        fixture.helper.assertTrue(item.is(STAND_PROOF) && CreamOperations.injectionTarget(fixture.player) == fixture.target,
                "Fixture: protected injection lacks a tagged payload or real target");
        ItemStack before = item.copy();
        float health = recipient.getHealth();
        float stamina = fixture.power.getStamina();
        int ammo = CreamStarterService.state(fixture.player).ammo();
        boolean admitted = fixture.injection.checkConditions(fixture.power).isPositive();
        boolean injected = CreamOperations.injectOffhandItem(fixture.player, recipient);
        fixture.helper.assertTrue(!admitted && !injected && ItemStack.matches(fixture.player.getOffhandItem(), before)
                        && recipient.getActiveEffects().isEmpty() && !recipient.hasEffect(effect)
                        && recipient.getHealth() == health && fixture.power.getStamina() == stamina
                        && CreamStarterService.state(fixture.player).ammo() == ammo,
                assertion + ": cs_item admitted, spent or applied a protected payload");
    }

    private static Runnable bindFixtureTags() {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        // An absent tag has no members. Restore its named set to empty if binding created it.
        original.putIfAbsent(STAND_PROOF, List.of());
        Item payload = BuiltInRegistries.ITEM.get(PROTECTED_PAYLOAD);
        Item arrow = BuiltInRegistries.ITEM.get(PROTECTED_ARROW);
        Map<TagKey<Item>, List<Holder<Item>>> tagged = new IdentityHashMap<>(original);
        tagged.put(STAND_PROOF, withItems(original.get(STAND_PROOF), payload, arrow));
        tagged.put(FrostTravelerTags.EXCELLENT_MEAT, withItems(original.get(FrostTravelerTags.EXCELLENT_MEAT), payload));
        BuiltInRegistries.ITEM.bindTags(tagged);
        return () -> BuiltInRegistries.ITEM.bindTags(original);
    }

    private static List<Holder<Item>> withItems(List<Holder<Item>> base, Item... items) {
        List<Holder<Item>> members = new ArrayList<>(base);
        for (Item item : items) {
            members.add(item.builtInRegistryHolder());
        }
        return members;
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 20)
    public static void injectionFixtureStandsInItsStructuresChunk(GameTestHelper helper) {
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        base = new BlockPos(SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(base.getX())), base.getY(),
                SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(base.getZ())));
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                BlockPos origin = base.offset(dx, 0, dz);
                Placement placement = placement(origin);
                Vec3 cow = placement.user().add(placement.targetOffset());
                ChunkPos chunk = new ChunkPos(origin);
                helper.assertTrue(new ChunkPos(BlockPos.containing(placement.user())).equals(chunk)
                                && new ChunkPos(BlockPos.containing(cow)).equals(chunk),
                        "A structure at " + origin.toShortString() + " puts the injection user at "
                                + placement.user() + " or its target at " + cow + " outside its chunk " + chunk);
                Vec3 ahead = Vec3.directionFromRotation(0.0F, placement.yaw()).scale(2.0D);
                helper.assertTrue(ahead.distanceTo(placement.targetOffset()) < 1.0E-4D,
                        "The injection target is not two blocks ahead of its user: " + placement.targetOffset()
                                + " at a yaw of " + placement.yaw());
            }
        }
        helper.succeed();
    }

    // Alone: the range reaches into the fields beside this one.
    @GameTest(template = "empty", templateNamespace = "frost_injection", batch = "frost_nullification", required = true, timeoutTicks = 40)
    public static void frostRangeNullificationPreservesOwnedAndOrdinaryLayers(GameTestHelper helper) {
        try (Fixture attacker = new Fixture(helper); Fixture caster = new Fixture(helper)) {
            Cow target = attacker.target;
            Cow outside = caster.target;
            outside.setPos(caster.player.position());

            target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, true, false, false));
            caster.injectInto(target, Items.ICE);
            attacker.injectInto(target, Items.BLUE_ICE);
            attacker.injectInto(target, Items.GLOWSTONE);
            attacker.injectInto(outside, Items.BLUE_ICE);
            MobEffectInstance frost = target.getEffect(ModStatusEffects.FREEZE);
            MobEffectInstance glow = target.getEffect(MobEffects.GLOWING);
            helper.assertTrue(frost != null && frost.getAmplifier() == 3 && glow != null && glow.getDuration() == 400,
                    "Fixture: Cream Starter did not install the two overlapping effects");

            StandNullificationEvent.post(caster.player, target.position(), 0.75D, NULLIFICATION);

            MobEffectInstance protectedFrost = target.getEffect(ModStatusEffects.FREEZE);
            helper.assertTrue(protectedFrost != null && protectedFrost.getAmplifier() == 1
                            && protectedFrost.getDuration() == 200,
                    "FROST_RANGE_OWNER: range nullification did not leave the caster's frost alone");
            MobEffectInstance ordinaryGlow = target.getEffect(MobEffects.GLOWING);
            helper.assertTrue(ordinaryGlow != null && ordinaryGlow.getDuration() == 60
                            && ordinaryGlow.isAmbient() && !ordinaryGlow.isVisible() && !ordinaryGlow.showIcon(),
                    "Range nullification lost the existing ordinary glow under the Stand's glow");
            helper.assertTrue(outside.hasEffect(ModStatusEffects.FREEZE),
                    "Range nullification removed the outside cow's frost");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void frostContactNullificationSelectsOnlyListedBodies(GameTestHelper helper) {
        try (Fixture attacker = new Fixture(helper)) {
            Cow target = attacker.target;
            Cow bystander = spawnCow(helper, target.position());
            Cow caster = spawnCow(helper, attacker.player.position());
            try {
                attacker.injectInto(target, Items.BLUE_ICE);
                attacker.injectInto(bystander, Items.PACKED_ICE);
                target.setRemainingFireTicks(40);
                attacker.injectInto(target, Items.FIRE_CHARGE);
                attacker.injectInto(target, Items.GLOWSTONE);
                target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 40, 0));
                ItemStack mask = new ItemStack(FrostTravelerAddon.MEAT_DGS_ITEM.get());
                target.setItemSlot(EquipmentSlot.HEAD, mask);
                // Refresh the holder's fire from outside the Stand after the Stand extends it.
                attacker.injectInto(caster, Items.FIRE_CHARGE);
                caster.setRemainingFireTicks(180);
                helper.assertTrue(target.hasEffect(ModStatusEffects.FREEZE)
                                && bystander.hasEffect(ModStatusEffects.FREEZE)
                                && target.getRemainingFireTicks() == 100
                                && target.getBoundingBox().intersects(bystander.getBoundingBox()),
                        "Fixture: target and bystander do not have overlapping frost, or the target was not ignited");

                StandNullificationEvent.postContact(caster, List.of(target), NULLIFICATION);

                helper.assertTrue(!target.hasEffect(ModStatusEffects.FREEZE),
                        "FROST_CONTACT_TARGET: contact nullification did not clear the selected body's frost");
                helper.assertTrue(bystander.hasEffect(ModStatusEffects.FREEZE),
                        "FROST_CONTACT_EXACT: contact nullification leaked to an overlapping bystander");
                helper.assertTrue(target.getRemainingFireTicks() == 40 && caster.getRemainingFireTicks() == 180,
                        "Contact nullification did not preserve the ambient and independently refreshed fire");
                MobEffectInstance ordinaryGlow = target.getEffect(MobEffects.GLOWING);
                helper.assertTrue(ordinaryGlow != null && ordinaryGlow.getDuration() == 40
                                && ItemStack.matches(mask, target.getItemBySlot(EquipmentSlot.HEAD)),
                        "Contact nullification lost a later ordinary glow or an independently equipped mask");
                helper.succeed();
            } finally {
                bystander.discard();
                caster.discard();
            }
        }
    }

    @GameTest(template = "empty", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void clearingStandHarmKeepsOnlyTheBeneficialSprayDose(GameTestHelper helper) {
        try (Fixture owner = new Fixture(helper); Fixture caster = new Fixture(helper)) {
            Cow target = owner.target;
            CreamOngoingEffects.applySpray(target, owner.player, new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100),
                    UUID.randomUUID(), true);
            CreamOngoingEffects.applySpray(target, owner.player, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100),
                    UUID.randomUUID(), false);
            helper.assertTrue(target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "The harmful dose did not take effect");
            StandNullificationEvent.postStandHarm(caster.player, target, NULLIFICATION);
            helper.assertTrue(target.hasEffect(MobEffects.MOVEMENT_SPEED) && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "Only the beneficial dose should survive");
            StandNullificationEvent.postContact(caster.player, List.of(target), NULLIFICATION);
            helper.assertTrue(!target.hasEffect(MobEffects.MOVEMENT_SPEED), "Contact should still end the retained dose");
            helper.succeed();
        }
    }

    private static Cow spawnCow(GameTestHelper helper, Vec3 position) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Fixture: could not create the nullification cow");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(position);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Fixture: could not register the nullification cow");
        return cow;
    }

    private record Placement(Vec3 user, float yaw, Vec3 targetOffset) {}

    // The framework forces and waits for only the chunk of the 1x1x1 structure (StructureUtils.prepareTestStructure ->
    // forceLoadChunks); a cow in a neighbouring chunk whose entities were not visible yet was missed by cs_item's aim
    // ("Registered injection conditions rejected a valid donor item" under load). The user stands in the structure's
    // column and faces the side of its chunk with room for the cow two blocks ahead.
    private static Placement placement(BlockPos origin) {
        boolean south = SectionPos.sectionRelative(origin.getZ()) <= 13;
        return new Placement(new Vec3(origin.getX() + 0.5D, origin.getY() + 2.0D, origin.getZ() + 0.5D),
                south ? 0.0F : 180.0F, new Vec3(0.0D, 0.0D, south ? 2.0D : -2.0D));
    }

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper helper;
        private final Placement placement;
        private final FakePlayer player;
        private final Cow target;
        private final StandPower power;
        private final CreamStandActionAbility injection;

        private Fixture(GameTestHelper helper) {
            this.helper = helper;
            player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "FrostInjector"));
            target = EntityType.COW.create(helper.getLevel());
            helper.assertTrue(target != null, "Could not create the live injection target");
            placement = placement(helper.absolutePos(BlockPos.ZERO));
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.setPos(placement.user());
            player.setYRot(placement.yaw());
            player.setXRot(20);
            target.setNoAi(true);
            target.setNoGravity(true);
            // in the test's own space from the start, not added at the world origin and moved by prepare()
            target.setPos(player.position().add(placement.targetOffset()));
            helper.assertTrue(target.position().distanceToSqr(player.position()) < 9.0D,
                    "The injection target was not placed in the test's own space before it was added: "
                            + target.position());
            helper.assertTrue(helper.getLevel().addFreshEntity(player)
                            && helper.getLevel().addFreshEntity(target),
                    "Could not register actual injection fixtures");
            assertTargetVisible();
            power = PowerClass.STAND.attachGet(player);
            power.setStand(FrostTravelerAddon.CREAM_STARTER.get());
            power.setResolveLevel(4);
            player.setItemInHand(InteractionHand.MAIN_HAND, CreamStarterService.createOwnedSprayer(player));
            helper.assertTrue(FrostTravelerAddon.CREAM_STARTER.get().summon(player, power)
                            && FrostTravelerAddon.controller(player) != null,
                    "The registered Frost controller was not really summoned");
            helper.assertTrue(power.getAbility(FrostTravelerAddon.CS_ITEM_NAME) instanceof CreamStandActionAbility,
                    "The real moveset did not expose cs_item as a Stand action");
            injection = (CreamStandActionAbility) power.getAbility(FrostTravelerAddon.CS_ITEM_NAME);
            FrostTravelerAddon.controller(player).summonLockTicks = 0;
        }

        private void prepare(ItemStack offhand) {
            target.setPos(player.position().add(placement.targetOffset()));
            assertTargetVisible();
            target.setDeltaMovement(Vec3.ZERO);
            target.clearFire();
            target.removeAllEffects();
            player.setItemInHand(InteractionHand.OFF_HAND, offhand);
            player.getCooldowns().removeCooldown(FrostTravelerAddon.CREAM_STARTER_ITEM.get());
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(!power.isStaminaInfinite()
                            && power.getStamina() >= CreamOperations.ITEM_INJECTION_STAMINA,
                    "The cost control lacks finite usable stamina");
        }

        private void injectInto(LivingEntity receiver, Item item) {
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item));
            helper.assertTrue(CreamOperations.injectOffhandItem(player, receiver),
                    "Fixture: Cream Starter could not inject " + item + " into " + receiver);
        }

        // a world query (cs_item's aim) sees only entities of chunks whose entities are visible
        private void assertTargetVisible() {
            helper.assertTrue(helper.getLevel().getEntity(target.getId()) == target,
                    "Fixture: the injection target at " + target.position() + " stands in a chunk whose entities"
                            + " are not visible yet");
        }

        // the registered key press holds cs_item's Stand action until its 15-tick charge fires
        private void performHeld() {
            helper.assertTrue(injection.checkConditions(power).isPositive(),
                    "Registered injection conditions rejected a valid donor item");
            StandEntity stand = FrostTravelerAddon.controller(player);
            HeldInputEntry held = AbilityInput.keyPress(KEY, injection, player, null, InputMethod.HOLD, 0,
                    BufferingState.clickOnly(), injection.getAbilityId());
            try {
                EntityActionInstance action = stand.getCurStandAction();
                helper.assertTrue(held != null && action != null && held.action == action,
                        "Registered injection input did not start its Stand action");
                for (int tick = 0; tick < 40 && stand.getCurStandAction() == action; tick++) {
                    stand.getStandActionComponent().tick();
                }
                helper.assertTrue(stand.getCurStandAction() == null && action.isOver(),
                        "The held cs_item Stand action did not fire and end");
            } finally {
                AbilityInput.keyRelease(KEY, player);
            }
        }

        @Override
        public void close() {
            FrostTravelerAddon.CREAM_STARTER.get().forceUnsummon(player, power);
            player.discard();
            target.discard();
        }
    }
}
