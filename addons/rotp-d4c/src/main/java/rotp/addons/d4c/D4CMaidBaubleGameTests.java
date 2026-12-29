package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.items.ItemStackHandler;
import rotp.core.api.creature.CreatureBonds;

/** Use the real TLM handlers, backup photo and tombstone, including a pre-redesign save. */
@GameTestHolder(D4CAddon.MOD_ID)
public final class D4CMaidBaubleGameTests {
    private static final List<String> INVENTORIES = List.of("MaidInventory", "MaidHideInventory", "MaidTaskInventory");

    private D4CMaidBaubleGameTests() {}

    static boolean loaded() {
        return ModList.get().isLoaded("touhou_little_maid");
    }

    @GameTestGenerator
    public static Collection<TestFunction> maidTests() {
        if (!loaded()) {
            if (Boolean.getBoolean("rotp_d4c.requireTlm")) {
                throw new IllegalStateException("The supplied Touhou Little Maid jar was not loaded");
            }
            return List.of();
        }
        return List.of(
                test("maidcarriespartswithoutabsorbing", D4CMaidBaubleGameTests::maidCarriesPartsWithoutAbsorbing),
                test("maidabsorbssingleandeyebundle", D4CMaidBaubleGameTests::maidAbsorbsSingleAndEyeBundle),
                test("legacymaidbaublesmovetopackordrop", D4CMaidBaubleGameTests::legacyMaidBaublesMoveToPackOrDrop),
                test("backupexcludesoriginals", D4CMaidBaubleGameTests::backupExcludesOriginals),
                test("deathdropsoriginalsonce", D4CMaidBaubleGameTests::deathDropsOriginalsOnce));
    }

    private interface MaidTest {
        void run(GameTestHelper helper, ServerPlayer owner, TamableAnimal maid, D4CCorpseRegistry registry);
    }

    private static TestFunction test(String name, MaidTest test) {
        return new TestFunction("d4c_maid_" + name, "d4cmaidbaublegametests." + name,
                D4CAddon.MOD_ID + ":empty", GameTestChunkTickets.WAIT_TICKS + 40, 0L, true,
                helper -> GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, () -> run(helper, test)));
    }

    private static void run(GameTestHelper helper, MaidTest test) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var owner = D4CCorpseTestPlayers.silent(helper, "D4CMaidOwner", new Vec3(1.5, 2, 1.5));
            var maid = maid(helper, owner, new Vec3(3.5, 2, 3.5));
            double chance = D4CConfig.partAwakenChance();
            try {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
                test.run(helper, owner, maid, registry);
            } finally {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
                if (!maid.isRemoved()) maid.discard();
            }
        });
        helper.succeed();
    }

    static TamableAnimal maid(GameTestHelper helper, ServerPlayer owner, Vec3 relative) {
        var type = BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "maid"));
        TamableAnimal maid = (TamableAnimal) helper.spawn(type, relative);
        maid.setTame(true, false);
        maid.setOwnerUUID(owner.getUUID());
        CreatureBonds.invalidate(maid);
        maid.setNoGravity(true);
        maid.setNoAi(true);
        helper.assertTrue(D4CMaidBaubles.isMaid(maid) && !D4CMaidBaubles.storage(maid).isEmpty(),
                "The real TLM maid must expose her inventory");
        return maid;
    }

    private static void maidCarriesPartsWithoutAbsorbing(GameTestHelper helper, ServerPlayer owner, TamableAnimal maid,
            D4CCorpseRegistry registry) {
        List<ItemStack> eyes = new ArrayList<>();
        List<ItemStack> other = new ArrayList<>();
        for (Item part : D4CSaintCorpse.parts()) {
            ItemStack stack = registry.issueArchaeology(part, helper.getLevel(), maid.blockPosition());
            ItemStack removed = carryAndRemove(helper, maid, stack, List.of(part));
            (D4CSaintCorpse.isEye(part) ? eyes : other).add(removed);
        }
        ItemStack bundle = new ItemStack(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
        helper.assertTrue(registry.assemble(eyes, bundle, null, helper.getLevel(), maid.blockPosition()) != null,
                "Could not assemble the two original eyes");
        other.add(carryAndRemove(helper, maid, bundle,
                List.of(D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get())));
        ItemStack complete = new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get());
        helper.assertTrue(registry.assemble(other, complete, null, helper.getLevel(), maid.blockPosition()) != null,
                "Could not assemble the original parts with their eye bundle");
        carryAndRemove(helper, maid, complete, D4CSaintCorpse.parts());
    }

    private static ItemStack carryAndRemove(GameTestHelper helper, TamableAnimal maid,
            ItemStack stack, List<Item> expected) {
        var slots = D4CMaidBaubles.storage(maid).getFirst();
        Item item = stack.getItem();
        UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
        helper.assertFalse(D4CMaidBaubles.legacySlots(maid).isItemValid(0, stack),
                "TLM still accepts a Saint's Corpse item as a bauble: " + item);
        helper.assertTrue(token != null && slots.insertItem(0, stack, false).isEmpty(),
                "The maid's pack rejected " + item);
        helper.assertTrue(D4CPhase2BService.hasCorpseItem(maid, item)
                        && D4CSaintCorpse.absorbed(maid).isEmpty()
                        && D4CNpcCustody.passiveParts(maid).size() == expected.size(),
                "Carrying must grant the part without absorbing it: " + item);
        for (Item part : D4CSaintCorpse.parts()) {
            helper.assertTrue(D4CSaintCorpse.hasPart(maid, D4CSaintCorpse.id(part)) == expected.contains(part),
                    "Wrong part " + part + " for carried " + item);
        }
        ItemStack removed = slots.extractItem(0, 1, false);
        helper.assertTrue(removed.is(item) && token.equals(removed.get(D4CSaintCorpse.TOKEN.get()))
                        && !D4CPhase2BService.hasCorpseItem(maid, item) && D4CNpcCustody.passiveParts(maid).isEmpty()
                        && expected.stream().noneMatch(part -> D4CSaintCorpse.hasPart(maid, D4CSaintCorpse.id(part))),
                "Removing " + item + " must preserve its UUID and immediately end its effects");
        return removed;
    }

    static void click(ServerPlayer owner, TamableAnimal maid) {
        boolean previous = owner.isShiftKeyDown();
        owner.setShiftKeyDown(true);
        try {
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, maid));
        } finally {
            owner.setShiftKeyDown(previous);
        }
    }

    private static void maidAbsorbsSingleAndEyeBundle(GameTestHelper helper, ServerPlayer owner, TamableAnimal maid,
            D4CCorpseRegistry registry) {
        var level = helper.getLevel();
        var ears = registry.issueArchaeology(D4CAddon.SAINT_CORPSE_EARS.get(), level, maid.blockPosition());
        var name = Component.literal("Original ears");
        ears.set(DataComponents.CUSTOM_NAME, name);
        UUID original = ears.get(D4CSaintCorpse.TOKEN.get());
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
        owner.setItemInHand(InteractionHand.OFF_HAND, ears);
        click(owner, maid);
        helper.assertTrue(owner.getMainHandItem().is(Items.APPLE) && owner.getOffhandItem().isEmpty()
                        && D4CSaintCorpse.hasAbsorbed(maid, D4CAddon.SAINT_CORPSE_EARS.get()),
                "The maid did not absorb the offhand part or changed the unrelated main hand");
        var left = registry.issueArchaeology(D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), level, maid.blockPosition());
        var right = registry.issueArchaeology(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(), level, maid.blockPosition());
        UUID leftToken = left.get(D4CSaintCorpse.TOKEN.get());
        UUID rightToken = right.get(D4CSaintCorpse.TOKEN.get());
        var bundle = new ItemStack(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
        helper.assertTrue(registry.assemble(List.of(left, right), bundle, owner, level, owner.blockPosition()) != null,
                "Could not assemble the original eyes");
        owner.setItemInHand(InteractionHand.MAIN_HAND, bundle);
        click(owner, maid);
        helper.assertTrue(owner.getMainHandItem().isEmpty() && D4CSaintCorpse.absorbed(maid).size() == 3
                        && leftToken.equals(registry.body(left.getItem(), maid.getUUID()).token())
                        && rightToken.equals(registry.body(right.getItem(), maid.getUUID()).token())
                        && D4CCompanions.extract(owner, maid, D4CAddon.SAINT_CORPSE_EARS.get())
                        && original.equals(owner.getMainHandItem().get(D4CSaintCorpse.TOKEN.get()))
                        && name.equals(owner.getMainHandItem().get(DataComponents.CUSTOM_NAME))
                        && D4CSaintCorpse.absorbed(maid).size() == 2,
                "Choosing the first part changed its identity, its components or the two eyes");
    }

    private static void legacyMaidBaublesMoveToPackOrDrop(GameTestHelper helper, ServerPlayer owner, TamableAnimal maid,
            D4CCorpseRegistry registry) {
        var level = helper.getLevel();
        var pack = D4CMaidBaubles.storage(maid).getFirst();
        for (int i = 1; i < pack.getSlots(); i++) pack.setStackInSlot(i, new ItemStack(Items.DIRT, 64));
        var ears = registry.issueArchaeology(D4CAddon.SAINT_CORPSE_EARS.get(), level, maid.blockPosition());
        var arm = registry.issueArchaeology(D4CAddon.SAINT_CORPSE_RIGHT_ARM.get(), level, maid.blockPosition());
        UUID kept = ears.get(D4CSaintCorpse.TOKEN.get());
        UUID dropped = arm.get(D4CSaintCorpse.TOKEN.get());
        var legacy = new ItemStackHandler(D4CMaidBaubles.legacySlots(maid).getSlots());
        legacy.setStackInSlot(0, ears);
        legacy.setStackInSlot(1, arm);
        var saved = maid.saveWithoutId(new CompoundTag());
        saved.put("MaidBaubleInventory", legacy.serializeNBT(level.registryAccess()));
        var site = maid.getBoundingBox().inflate(2.5);
        var restored = (TamableAnimal) maid.getType().create(level);
        helper.assertTrue(restored != null, "Could not reconstruct the TLM maid");
        maid.discard();
        try {
            restored.load(saved);
            var old = D4CMaidBaubles.legacySlots(restored);
            helper.assertTrue(old.getStackInSlot(0).is(ears.getItem()) && old.getStackInSlot(1).is(arm.getItem()),
                    "The legacy TLM save did not contain both original baubles");
            helper.assertTrue(level.addFreshEntity(restored), "Could not rejoin the restored maid");
            var stack = D4CMaidBaubles.storage(restored).getFirst().getStackInSlot(0);
            var drops = level.getEntitiesOfClass(ItemEntity.class, site,
                    drop -> dropped.equals(drop.getItem().get(D4CSaintCorpse.TOKEN.get())));
            helper.assertTrue(old.getStackInSlot(0).isEmpty() && old.getStackInSlot(1).isEmpty()
                            && kept.equals(stack.get(D4CSaintCorpse.TOKEN.get())) && registry.npcStack(restored, stack) != null
                            && D4CSaintCorpse.absorbed(restored).isEmpty() && drops.size() == 1
                            && drops.getFirst().isInvulnerable() && registry.activeStack(drops.getFirst().getItem())
                            && drops.getFirst().getUUID().equals(registry.entry(arm.getItem()).holder()),
                    "Legacy baubles must move to the pack first and drop the overflow once at the maid's feet");
        } finally {
            if (!restored.isRemoved()) restored.discard();
            level.getEntitiesOfClass(ItemEntity.class, site, drop -> {
                var token = drop.getItem().get(D4CSaintCorpse.TOKEN.get());
                return kept.equals(token) || dropped.equals(token);
            }).forEach(ItemEntity::discard);
        }
    }

    private static Map<Item, UUID> fillInventories(GameTestHelper helper, TamableAnimal maid) {
        var handlers = D4CMaidBaubles.storage(maid);
        List<Item> parts = List.of(D4CAddon.SAINT_CORPSE_HEART.get(), D4CAddon.SAINT_CORPSE_HEAD.get(),
                D4CAddon.SAINT_CORPSE_THORAX.get());
        helper.assertTrue(handlers.size() == parts.size(), "Expected backpack, hidden and task inventories");
        for (int i = 0; i < handlers.size(); i++) {
            helper.assertTrue(handlers.get(i).insertItem(0, new ItemStack(parts.get(i)), false).isEmpty(),
                    "Could not fill " + INVENTORIES.get(i));
        }
        D4CCompanions.scan(maid);
        Map<Item, UUID> tokens = new LinkedHashMap<>();
        for (int i = 0; i < handlers.size(); i++) {
            Item part = parts.get(i);
            ItemStack live = handlers.get(i).getStackInSlot(0);
            helper.assertTrue(live.is(part) && live.has(D4CSaintCorpse.TOKEN.get())
                            && D4CSaintCorpse.hasPart(maid, D4CSaintCorpse.id(part))
                            && D4CNpcCustody.hasPassive(maid, part) && D4CPhase2BService.hasCorpseItem(maid, part),
                    "All maid inventories must retain the original and grant its effect: " + part);
            tokens.put(part, live.get(D4CSaintCorpse.TOKEN.get()));
        }
        return tokens;
    }

    private static void backupExcludesOriginals(GameTestHelper helper, ServerPlayer owner, TamableAnimal maid,
            D4CCorpseRegistry registry) {
        var tokens = fillInventories(helper, maid);
        var handlers = D4CMaidBaubles.storage(maid);
        helper.assertTrue(D4CMaidBaubles.legacySlots(maid).insertItem(1, new ItemStack(Items.TOTEM_OF_UNDYING), false).isEmpty()
                        && handlers.getFirst().insertItem(1, new ItemStack(Items.APPLE), false).isEmpty(),
                "Could not equip the vanilla bauble and pack an apple");
        CompoundTag ordinarySave = maid.saveWithoutId(new CompoundTag());
        CompoundTag backup = restoredPhoto(helper, maid);
        helper.assertTrue(itemIds(backup, "MaidBaubleInventory").equals(List.of("minecraft:totem_of_undying")),
                "A normal TLM bauble must survive the backup");
        List<List<String>> kept = List.of(List.of("minecraft:apple"), List.of(), List.of());
        for (int i = 0; i < INVENTORIES.size(); i++) {
            String key = INVENTORIES.get(i);
            ItemStack live = handlers.get(i).getStackInSlot(0);
            UUID token = tokens.get(live.getItem());
            helper.assertTrue(registry.activeStack(live) && token != null && token.equals(live.get(D4CSaintCorpse.TOKEN.get()))
                            && itemIds(ordinarySave, key).contains(D4CSaintCorpse.id(live.getItem()).toString())
                            && itemIds(backup, key).equals(kept.get(i)),
                    "TLM must omit only genuine parts from the restored photo and keep the original in " + key);
        }
    }

    // Use the same detached save and public conversion as TLM's backup command, without disk I/O.
    private static CompoundTag restoredPhoto(GameTestHelper helper, TamableAnimal maid) {
        var receiver = D4CCorpseTestPlayers.silent(helper, "BackupReader", new Vec3(1.5, 2, 3.5));
        CompoundTag backup = new CompoundTag();
        helper.assertTrue(maid.saveAsPassenger(backup), "Could not create a backup snapshot");
        com.github.tartaricacid.touhoulittlemaid.item.ItemCamera.spawnMaidPhoto(helper.getLevel(), backup, receiver);
        var info = BuiltInRegistries.DATA_COMPONENT_TYPE.get(
                ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "maid_info"));
        if (info != null && receiver.getInventory().getItem(0).get(info) instanceof CustomData data) {
            return data.copyTag();
        }
        throw new AssertionError("TLM did not produce a photo with maid data");
    }

    private static List<String> itemIds(CompoundTag tag, String inventory) {
        return tag.getCompound(inventory).getList("Items", Tag.TAG_COMPOUND).stream()
                .map(entry -> ((CompoundTag) entry).getString("id")).toList();
    }

    private static void deathDropsOriginalsOnce(GameTestHelper helper, ServerPlayer owner, TamableAnimal maid,
            D4CCorpseRegistry registry) {
        var level = helper.getLevel();
        var tokens = fillInventories(helper, maid);
        var legs = D4CAddon.SAINT_CORPSE_LEGS.get();
        var stack = registry.issueArchaeology(legs, level, maid.blockPosition());
        tokens.put(legs, stack.get(D4CSaintCorpse.TOKEN.get()));
        owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        click(owner, maid);
        helper.assertTrue(D4CSaintCorpse.hasAbsorbed(maid, legs), "The maid did not absorb the legs");
        var slots = D4CMaidBaubles.legacySlots(maid);
        helper.assertTrue(slots.insertItem(1, new ItemStack(Items.TOTEM_OF_UNDYING), false).isEmpty(),
                "The TLM bauble handler must also accept its original totem");
        var site = maid.getBoundingBox().inflate(2.5);
        var tombstone = BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "tombstone"));
        var keep = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean previous = keep.get();
        keep.set(false, level.getServer());
        try {
            maid.setHealth(0.0F);
            maid.die(maid.damageSources().generic());
            helper.assertTrue(maid.isAlive() && slots.getStackInSlot(1).isEmpty()
                            && D4CSaintCorpse.hasAbsorbed(maid, legs)
                            && registry.activeStack(D4CMaidBaubles.storage(maid).getFirst().getStackInSlot(0))
                            && level.getEntitiesOfClass(ItemEntity.class, site).isEmpty(),
                    "TLM's totem must avert death before a single part moves");
            D4CDeathRescueGameTests.savedAgo(maid, 0);
            maid.setHealth(0.0F);
            maid.die(maid.damageSources().generic());
            var drops = level.getEntitiesOfClass(ItemEntity.class, site,
                    drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
            helper.assertTrue(drops.size() == tokens.size(), "Each original must drop once outside the tombstone");
            for (var drop : drops) {
                ItemStack original = drop.getItem();
                var entry = registry.entry(original.getItem());
                UUID token = tokens.remove(original.getItem());
                helper.assertTrue(token != null && token.equals(original.get(D4CSaintCorpse.TOKEN.get()))
                                && drop.getUUID().equals(entry.holder())
                                && entry.holderKind() == D4CCorpseRegistry.HolderKind.ITEM_ENTITY
                                && drop.getAge() == Short.MIN_VALUE && drop.isInvulnerable(),
                        "The protected ground item must be the sole registered holder of " + original.getItem());
            }
            var graves = level.getEntitiesOfClass(Entity.class, site, entity -> entity.getType() == tombstone);
            helper.assertTrue(graves.size() == 1, "TLM must still create one tombstone");
            var items = itemIds(graves.getFirst().saveWithoutId(new CompoundTag()), "TombstoneItems");
            helper.assertTrue(items.contains("touhou_little_maid:film")
                            && items.stream().noneMatch(id -> id.startsWith("rotp_d4c:")),
                    "The tombstone must keep the revival film without copies of the dropped parts");
        } finally {
            keep.set(previous, level.getServer());
            level.getEntitiesOfClass(Entity.class, site, entity -> entity.getType() == tombstone
                    || entity instanceof ItemEntity drop && D4CSaintCorpse.isCorpse(drop.getItem()))
                    .forEach(Entity::discard);
        }
    }
}
