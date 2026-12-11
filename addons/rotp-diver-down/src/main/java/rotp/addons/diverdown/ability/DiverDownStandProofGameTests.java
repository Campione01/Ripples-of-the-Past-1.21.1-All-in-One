package rotp.addons.diverdown.ability;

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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.diverdown.DiverDownAddon;
import rotp.addons.diverdown.DiverDownDamageTypes;
import rotp.addons.diverdown.ability.DiverDownWallsGameTests.Scene;
import rotp.core.util.functions.DamageUtil;

@EventBusSubscriber(modid = DiverDownAddon.MOD_ID)
@GameTestHolder("rotp_dd_review_fixes")
@PrefixGameTestTemplate(false)
public final class DiverDownStandProofGameTests {
    private static final String TEMPLATES = "rotp_dd_review_fixes";
    private static final int TIMEOUT = GameTestPlacement.WAIT_TEST_TICKS + 30;
    private static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation FIXTURE_ITEM =
            ResourceLocation.fromNamespaceAndPath(DiverDownAddon.MOD_ID, "stand_proof_test_part");
    private static final String FIXTURE_LOOT_TABLE = "rotp_dd:gametest/stand_proof_disassembly";

    private DiverDownStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items -> items.register(FIXTURE_ITEM, new Item(new Item.Properties())));
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_stand_proof_merchant", timeoutTicks = TIMEOUT)
    public static void merchantStockCannotGenerateStandProofItems(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 4, placement -> withStandProof(helper, part -> {
            Scene scene = new Scene(helper, placement, true);
            try {
                scene.look(0.0F);
                var steal = scene.power.getAbility(DiverDownAddon.STEAL_ITEM_NAME);
                var user = (ServerPlayer) scene.owner;
                var protectedOffer = scene.offer(part, 3);
                var merchant = scene.trader(2.5D, protectedOffer);
                scene.expectPress(steal, "a trader with a stand_proof offer");
                scene.fireSteal(steal);
                helper.assertTrue(scene.power.isAbilityOnCooldown(steal.name()),
                        "The protected-offer steal did not perform");
                int protectedCount = user.getInventory().countItem(part);
                helper.assertTrue(protectedOffer.getResult().is(part) && protectedOffer.getResult().getCount() == 3,
                        "Steal Item changed the merchant's original offer result");

                var ordinaryOffer = scene.offer(Items.COPPER_INGOT, 2);
                merchant.getOffers().clear();
                merchant.getOffers().add(ordinaryOffer);
                scene.rearm(steal);
                scene.expectPress(steal, "a trader with an ordinary offer");
                scene.fireSteal(steal);
                helper.assertTrue(user.getInventory().countItem(Items.COPPER_INGOT) == 2 && ordinaryOffer.getUses() == 1,
                        "Steal Item did not generate the ordinary offer result");
                helper.assertTrue(protectedCount == 0, "Steal Item generated a stand_proof merchant offer result");
            } finally {
                scene.close();
            }
        }));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_stand_proof_bonus_loot", timeoutTicks = TIMEOUT)
    public static void disassemblyBonusLootCannotGenerateStandProofItems(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 4, placement -> withStandProof(helper, part -> {
            Scene scene = new Scene(helper, placement);
            try {
                Cow victim = scene.mob(2.5D, 0.0D);
                makeDisassemblable(victim);
                CompoundTag saved = victim.saveWithoutId(new CompoundTag());
                saved.putString("DeathLootTable", FIXTURE_LOOT_TABLE);
                victim.load(saved);

                var level = helper.getLevel();
                var source = DamageUtil.make(level, DiverDownDamageTypes.DISASSEMBLE, scene.stand, scene.owner);
                var params = new LootParams.Builder(level)
                        .withParameter(LootContextParams.THIS_ENTITY, victim)
                        .withParameter(LootContextParams.ORIGIN, victim.position())
                        .withParameter(LootContextParams.DAMAGE_SOURCE, source)
                        .withParameter(LootContextParams.ATTACKING_ENTITY, scene.owner)
                        .withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, scene.stand)
                        .withLuck(MobDisassembleAbility.BONUS_LOOT_LUCK)
                        .create(LootContextParamSets.ENTITY);
                var fixtureTable = level.getServer().reloadableRegistries().getLootTable(victim.getLootTable());
                var fixtureOutput = fixtureTable.getRandomItems(params);
                helper.assertTrue(fixtureOutput.stream().anyMatch(stack -> stack.is(part))
                                && fixtureOutput.stream().anyMatch(stack -> stack.is(Items.COPPER_INGOT)),
                        "The fixture loot table did not roll both the protected and ordinary item");

                var drops = disassemble(helper, scene, victim);
                int ordinaryCount = drops.stream().filter(drop -> drop.getItem().is(Items.COPPER_INGOT))
                        .mapToInt(drop -> drop.getItem().getCount()).sum();
                helper.assertTrue(ordinaryCount == MobDisassembleAbility.BONUS_LOOT_ROLLS,
                        "Disassembly did not generate the ordinary loot on each bonus roll");
                helper.assertTrue(drops.stream().noneMatch(drop -> drop.getItem().is(part)),
                        "Disassembly generated a stand_proof bonus loot item");
            } finally {
                scene.close();
            }
        }));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_stand_proof_steal_transfer", timeoutTicks = TIMEOUT)
    public static void stealStillTransfersExistingStandProofItems(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 4, placement -> withStandProof(helper, part -> {
            Scene scene = new Scene(helper, placement, true);
            try {
                scene.look(0.0F);
                var steal = scene.power.getAbility(DiverDownAddon.STEAL_ITEM_NAME);
                var user = (ServerPlayer) scene.owner;
                ServerPlayer victim = scene.targetPlayer("dd_proof_victim", GameType.SURVIVAL);
                ItemStack fromPlayer = namedPart(part, 3, "Player fixture");
                victim.getInventory().setItem(0, fromPlayer.copy());
                scene.expectPress(steal, "a player carrying a stand_proof item");
                scene.fireSteal(steal);
                helper.assertTrue(victim.getInventory().getItem(0).isEmpty()
                                && ItemStack.matches(scene.firstHeld(user), fromPlayer)
                                && scene.heldCount(user) == fromPlayer.getCount(),
                        "Steal Item did not transfer the existing stand_proof player stack intact");

                scene.moveAside(victim);
                user.getInventory().clearContent();
                scene.rearm(steal);
                BlockPos pos = scene.block(2.0D, 1, Blocks.CHEST.defaultBlockState());
                var chest = (ChestBlockEntity) helper.getLevel().getBlockEntity(pos);
                helper.assertTrue(chest != null, "Missing chest fixture");
                ItemStack fromChest = namedPart(part, 4, "Chest fixture");
                chest.setItem(0, fromChest.copy());
                scene.expectPress(steal, "a chest holding a stand_proof item");
                scene.fireSteal(steal);
                helper.assertTrue(chest.getItem(0).isEmpty() && ItemStack.matches(scene.firstHeld(user), fromChest)
                                && scene.heldCount(user) == fromChest.getCount(),
                        "Steal Item did not transfer the existing stand_proof chest stack intact");
            } finally {
                scene.close();
            }
        }));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_stand_proof_disassembly_transfer", timeoutTicks = TIMEOUT)
    public static void disassemblyStillDropsExistingStandProofPlayerItems(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 4, placement -> withStandProof(helper, part -> {
            Scene scene = new Scene(helper, placement);
            try {
                ServerPlayer victim = scene.targetPlayer("dd_proof_victim", GameType.SURVIVAL);
                makeDisassemblable(victim);
                ItemStack carried = namedPart(part, 3, "Disassembly fixture");
                victim.getInventory().setItem(0, carried.copy());
                var drops = disassemble(helper, scene, victim);
                helper.assertTrue(victim.getInventory().getItem(0).isEmpty()
                                && drops.size() == 1 && ItemStack.matches(drops.getFirst().getItem(), carried),
                        "Disassembly did not drop the existing stand_proof player stack intact");
            } finally {
                scene.close();
            }
        }));
    }

    private static List<ItemEntity> disassemble(GameTestHelper helper, Scene scene, LivingEntity victim) {
        var level = helper.getLevel();
        var area = victim.getBoundingBox().inflate(1.0D);
        var existingDrops = level.getEntitiesOfClass(ItemEntity.class, area);
        GameTestPlacement.assertTicks(helper, "owner", scene.owner);
        GameTestPlacement.assertTicks(helper, "victim", victim);
        helper.assertTrue(scene.stand.setEmbeddedTarget(victim) && MobDisassembleAbility.qualifies(scene.stand),
                "The fixture victim did not qualify for disassembly");
        DisassemblyLootGameTests.pressDisassembly(helper, scene.power, scene.owner, scene.stand).actionPerformStart();
        var drops = level.getEntitiesOfClass(ItemEntity.class, area, item -> !existingDrops.contains(item));
        scene.extra.addAll(drops);
        helper.assertTrue(victim.isAlive() && !scene.stand.isEmbedded(),
                "Disassembly did not complete with the fixture victim alive");
        return drops;
    }

    private static void makeDisassemblable(LivingEntity victim) {
        victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40.0D);
        victim.getAttribute(Attributes.ARMOR).setBaseValue(20.0D);
        victim.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(8.0D);
        victim.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(128.0D);
        victim.setHealth(5.0F);
        victim.setAbsorptionAmount(100.0F);
    }

    private static ItemStack namedPart(Item part, int count, String name) {
        ItemStack stack = new ItemStack(part, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    private static void withStandProof(GameTestHelper helper, Consumer<Item> test) {
        var registry = BuiltInRegistries.ITEM;
        helper.assertTrue(registry.containsKey(FIXTURE_ITEM), "The GameTest-only item was not registered");
        Item part = registry.get(FIXTURE_ITEM);
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        registry.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> tagged = new IdentityHashMap<>(original);
        var members = new ArrayList<>(original.getOrDefault(STAND_PROOF, List.of()));
        members.add(part.builtInRegistryHolder());
        tagged.put(STAND_PROOF, members);
        try {
            registry.bindTags(tagged);
            helper.assertTrue(new ItemStack(part).is(STAND_PROOF) && !new ItemStack(Items.COPPER_INGOT).is(STAND_PROOF),
                    "The stand_proof test tag did not distinguish the two fixtures");
            test.accept(part);
        } finally {
            registry.bindTags(original);
        }
        helper.succeed();
    }
}
