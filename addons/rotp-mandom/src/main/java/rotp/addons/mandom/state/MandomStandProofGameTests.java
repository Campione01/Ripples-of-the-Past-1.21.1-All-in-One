package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.mandom.MandomAddon;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;

@EventBusSubscriber(modid = MandomAddon.MOD_ID)
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomStandProofGameTests {
    private static final TagKey<Item> PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation PART_ID =
            ResourceLocation.fromNamespaceAndPath(MandomAddon.MOD_ID, "stand_proof_test_part");

    private MandomStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items -> items.register(PART_ID, new Item(new Item.Properties().stacksTo(1))));
        }
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_stand_proof_pickup", timeoutTicks = 180)
    public static void standProofPickupStaysPresentWithoutRestoringItsOldDrop(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        FakePlayer player = new FakePlayer(scene.level, new GameProfile(UUID.randomUUID(), "MandomProof"));
        player.setNoGravity(true);
        player.setInvulnerable(true);
        player.setPos(scene.at(1.5, 2, 3.5));
        scene.level.addNewPlayer(player);
        scene.entities.add(player.getUUID());

        ItemStack pickedPart = part("picked up");
        ItemStack movedPart = part("inventory to Ender Chest");
        ItemStack enderPart = part("moved inside Ender Chest");
        ItemStack groundPart = part("stayed on the ground");
        ItemEntity protectedPickup = scene.drop(scene.at(4.5, 2, 2.5), pickedPart.copy());
        ItemEntity ordinaryPickup = scene.drop(scene.at(4.5, 2, 3.5), new ItemStack(Items.COPPER_INGOT, 3));
        ItemEntity groundDrop = scene.drop(scene.at(4.5, 2, 4.5), groundPart.copy());
        Vec3 presentGround = scene.at(5.5, 2, 4.5);
        player.getInventory().setItem(8, movedPart.copy());
        var ender = player.getEnderChestInventory();
        ender.setItem(1, enderPart.copy());
        ender.setItem(6, new ItemStack(Items.IRON_INGOT, 2));

        scene.rewindAfterSample(() -> {
            protectedPickup.playerTouch(player);
            ordinaryPickup.playerTouch(player);
            helper.assertTrue(protectedPickup.isRemoved() && ordinaryPickup.isRemoved()
                            && ItemStack.matches(player.getInventory().getItem(0), pickedPart)
                            && player.getInventory().countItem(Items.COPPER_INGOT) == 3,
                    "setup: real playerTouch did not collect both pickup fixtures");
            ender.setItem(2, player.getInventory().removeItemNoUpdate(8));
            ender.setItem(3, ender.removeItemNoUpdate(1));
            ender.setItem(6, new ItemStack(Items.GOLD_INGOT));
            groundDrop.setPos(presentGround);
        }, level -> {
            helper.assertTrue(player.getInventory().countItem(Items.COPPER_INGOT) == 0
                            && level.getEntity(ordinaryPickup.getUUID()) instanceof ItemEntity restored
                            && ItemStack.matches(restored.getItem(), new ItemStack(Items.COPPER_INGOT, 3))
                            && ItemStack.matches(ender.getItem(6), new ItemStack(Items.IRON_INGOT, 2)),
                    "ordinary pickup and Ender Chest contents did not rewind");
            helper.assertTrue(ItemStack.matches(player.getInventory().getItem(0), pickedPart)
                            && player.getInventory().getItem(8).isEmpty()
                            && level.getEntity(protectedPickup.getUUID()) == null,
                    "Mandom stand_proof pickup was erased or copied by rewind");
            helper.assertTrue(ender.getItem(1).isEmpty() && ItemStack.matches(ender.getItem(2), movedPart)
                            && ItemStack.matches(ender.getItem(3), enderPart),
                    "Mandom stand_proof Ender Chest stacks did not stay in their present slots");
            helper.assertTrue(level.getEntity(groundDrop.getUUID()) == groundDrop
                            && groundDrop.position().equals(presentGround)
                            && ItemStack.matches(groundDrop.getItem(), groundPart),
                    "Mandom stand_proof live ground drop was rewound");
        });
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_stand_proof_death_drop", timeoutTicks = 180)
    public static void standProofDeathDropsStayPresentWithoutReturningToRevivedHolder(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Husk victim = scene.spawn(EntityType.HUSK, scene.at(3.5, 2, 2.5));
        ItemStack handPart = part("death equipment");
        ItemStack backpackPart = part("death backpack");
        victim.setItemSlot(EquipmentSlot.MAINHAND, handPart.copy());
        victim.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COPPER_INGOT));
        victim.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
        victim.setDropChance(EquipmentSlot.OFFHAND, 2.0F);
        backpack(victim).setItem(0, backpackPart.copy());

        Husk survivor = scene.spawn(EntityType.HUSK, scene.at(4.5, 2, 4.5));
        ItemStack presentHand = part("present equipment");
        ItemStack presentPack = part("present backpack");
        survivor.setItemSlot(EquipmentSlot.MAINHAND, presentHand.copy());
        backpack(survivor).setItem(1, presentPack.copy());
        ItemEntity[] deathDrops = new ItemEntity[3];
        scene.rewindAfterSample(() -> {
            survivor.setItemSlot(EquipmentSlot.OFFHAND, survivor.getMainHandItem());
            survivor.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            SimpleContainer pack = backpack(survivor);
            pack.setItem(8, pack.removeItemNoUpdate(1));
            helper.assertTrue(victim.hurt(victim.damageSources().genericKill(), Float.MAX_VALUE)
                            && !victim.isAlive(), "setup: holder did not die");
            deathDrops[0] = scene.deathDrop(handPart);
            deathDrops[1] = scene.deathDrop(backpackPart);
            deathDrops[2] = scene.deathDrop(new ItemStack(Items.COPPER_INGOT));
        }, level -> {
            Entity restored = level.getEntity(victim.getUUID());
            helper.assertTrue(restored instanceof Husk && restored != victim && restored.isAlive(),
                    "the killed holder was not recreated by rewind");
            Husk revived = (Husk) restored;
            helper.assertTrue(level.getEntity(deathDrops[2].getUUID()) == null
                            && revived.getOffhandItem().is(Items.COPPER_INGOT),
                    "ordinary death equipment did not rewind");
            helper.assertTrue(level.getEntity(deathDrops[0].getUUID()) == deathDrops[0]
                            && ItemStack.matches(deathDrops[0].getItem(), handPart)
                            && level.getEntity(deathDrops[1].getUUID()) == deathDrops[1]
                            && ItemStack.matches(deathDrops[1].getItem(), backpackPart)
                            && revived.getMainHandItem().isEmpty() && backpack(revived).getItem(0).isEmpty(),
                    "Mandom stand_proof death drop was erased or copied onto the revived holder");
            helper.assertTrue(survivor.getMainHandItem().isEmpty()
                            && ItemStack.matches(survivor.getOffhandItem(), presentHand)
                            && backpack(survivor).getItem(1).isEmpty()
                            && ItemStack.matches(backpack(survivor).getItem(8), presentPack),
                    "Mandom stand_proof live equipment or backpack stacks lost their present slots");
        });
    }

    private static SimpleContainer backpack(Mob mob) {
        var backpack = mob.getData(ModDataAttachmentTypes.CREATURE_BACKPACK);
        backpack.resize(mob, 9);
        return backpack.items();
    }

    private static ItemStack part(String name) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(PART_ID));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    private static Runnable bindTestTag() {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
        List<Holder<Item>> holders = new ArrayList<>(original.getOrDefault(PROOF, List.of()));
        holders.add(BuiltInRegistries.ITEM.get(PART_ID).builtInRegistryHolder());
        modified.put(PROOF, holders);
        BuiltInRegistries.ITEM.bindTags(modified);
        return () -> {
            original.putIfAbsent(PROOF, List.of());
            BuiltInRegistries.ITEM.bindTags(original);
        };
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final AABB area;
        private final List<UUID> entities = new ArrayList<>();
        private final Runnable restoreTags;
        private final Cow user;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            area = new AABB(at(0, -1, 0), at(8, 7, 8));
            MandomRewindService.clear(level.getServer());
            restoreTags = bindTestTag();
            helper.testInfo.addListener(this);
            helper.assertTrue(part("tag check").is(PROOF) && !new ItemStack(Items.COPPER_INGOT).is(PROOF),
                    "setup: protected item registration or canonical tag binding failed");
            user = spawn(EntityType.COW, at(1.5, 2, 1.5));
            user.setInvulnerable(true);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(user), "setup: the rewind user has no Mandom");
        }

        private Vec3 at(double x, double y, double z) {
            return helper.absoluteVec(new Vec3(x, y, z));
        }

        private <T extends Mob> T spawn(EntityType<T> type, Vec3 position) {
            T entity = type.create(level);
            helper.assertTrue(entity != null, "setup: could not create " + type);
            entity.setNoAi(true);
            entity.setNoGravity(true);
            entity.setPersistenceRequired();
            entity.setPos(position);
            helper.assertTrue(level.addFreshEntity(entity), "setup: could not spawn " + type);
            entities.add(entity.getUUID());
            return entity;
        }

        private ItemEntity drop(Vec3 position, ItemStack stack) {
            ItemEntity entity = new ItemEntity(level, position.x, position.y, position.z, stack, 0, 0, 0);
            entity.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(entity), "setup: could not spawn " + stack);
            return entity;
        }

        private ItemEntity deathDrop(ItemStack stack) {
            var drops = level.getEntitiesOfClass(ItemEntity.class, area, item -> ItemStack.matches(item.getItem(), stack));
            helper.assertTrue(drops.size() == 1, "setup: death did not drop exactly one " + stack);
            ItemEntity drop = drops.getFirst();
            drop.setNoGravity(true);
            drop.setDeltaMovement(Vec3.ZERO);
            return drop;
        }

        private void rewindAfterSample(Runnable mutate, Consumer<ServerLevel> verify) {
            long historicalTick = level.getGameTime();
            if (historicalTick % 20L != 0L) {
                helper.runAfterDelay(1, () -> rewindAfterSample(mutate, verify));
                return;
            }
            MandomRewindService.tick(level.getServer());
            // Leave the base sample intact until the automatic server tick has captured it as well.
            helper.runAfterDelay(1, mutate);
            helper.runAfterDelay(120, () -> {
                helper.assertTrue(level.getGameTime() == historicalTick + 120L,
                        "setup: did not reach the six-second rewind cutoff");
                MandomRewindService.Result result = MandomRewindService.rewind(level, user, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "Mandom rewind failed: " + result);
                verify.accept(level);
                helper.succeed();
            });
        }

        private void close() {
            try {
                for (UUID uuid : entities) {
                    Entity entity = level.getEntity(uuid);
                    if (entity != null) {
                        entity.discard();
                    }
                }
                level.getEntitiesOfClass(ItemEntity.class, area).forEach(Entity::discard);
                MandomRewindService.clear(level.getServer());
            }
            finally {
                restoreTags.run();
            }
        }

        @Override
        public void testStructureLoaded(GameTestInfo test) {}

        @Override
        public void testPassed(GameTestInfo test, GameTestRunner runner) {
            close();
        }

        @Override
        public void testFailed(GameTestInfo test, GameTestRunner runner) {
            close();
        }

        @Override
        public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
            close();
        }
    }
}
