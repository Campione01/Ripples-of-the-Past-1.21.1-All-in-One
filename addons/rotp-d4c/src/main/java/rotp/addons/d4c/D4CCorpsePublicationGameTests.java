package rotp.addons.d4c;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.entity.D4CCorpseRemainsEntity;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpsePublicationGameTests {
    private static final Vec3 HOLDER_POS = new Vec3(1.5, 2, 1.5);
    private static final Vec3 CLAIMANT_POS = new Vec3(6.5, 2, 1.5);

    private D4CCorpsePublicationGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_dc1")
    public static void dc1HeldPartsFollowTheScan(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "Dc1Holder", HOLDER_POS);
            var type = NeoForgeRegistries.ATTACHMENT_TYPES.get(D4CAddon.id("held_saint_corpse"));
            helper.assertTrue(type != null, "DC1: Held attachment must be available to a registry reader");
            var writes = countWritesTo(holder, type);
            scanAt(holder, 0);
            assertHeld(helper, holder, type);
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            holder.getInventory().setItem(0, new ItemStack(heart));
            scanAt(holder, 19);
            assertHeld(helper, holder, type);
            scanAt(holder, 20);
            assertHeld(helper, holder, type, heart);
            Object before = holder.getExistingDataOrNull(type);
            scanAt(holder, 40);
            helper.assertTrue(holder.getExistingDataOrNull(type) == before && writes.count == 1,
                    "DC1: An unchanged scan must reuse the value without writing");
            holder.getInventory().setItem(0, ItemStack.EMPTY);
            scanAt(holder, 60);
            assertHeld(helper, holder, type);

            Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
            holder.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(ears));
            scanAt(holder, 80);
            assertHeld(helper, holder, type, ears);
            ItemStack tokenedEars = holder.getOffhandItem();
            helper.assertTrue(registry.activeStack(tokenedEars), "DC1: The offhand must contain genuine ears");
            holder.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            holder.getEnderChestInventory().setItem(0, tokenedEars);
            scanAt(holder, 100);
            assertHeld(helper, holder, type);
            holder.setItemSlot(EquipmentSlot.OFFHAND, holder.getEnderChestInventory().removeItem(0, 1));
            scanAt(holder, 120);
            assertHeld(helper, holder, type, ears);
            holder.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            scanAt(holder, 140);
            assertHeld(helper, holder, type);

            Item thorax = D4CAddon.SAINT_CORPSE_THORAX.get();
            D4CCorpseEvents.absorb(holder, new ItemStack(thorax));
            scanAt(holder, 160);
            assertHeld(helper, holder, type, thorax);
            CompoundTag attachments = holder.saveWithoutId(new CompoundTag())
                    .getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            helper.assertTrue(attachments.contains(D4CSaintCorpse.ABSORBED_ID.toString())
                            && !attachments.contains("rotp_d4c:held_saint_corpse"),
                    "DC1: Player NBT must save the absorbed attachment and omit the held attachment");
            D4CCorpseEvents.takeOut(holder.serverLevel(), holder.getUUID(), holder, thorax, null, holder.blockPosition());
            scanAt(holder, 180);
            assertHeld(helper, holder, type);

            registry.resetForTest();
            holder.getInventory().setItem(0, D4CCorpseUniquenessGameTests.issueComplete(helper, registry, holder));
            scanAt(holder, 200);
            assertHeld(helper, holder, type, D4CSaintCorpse.parts().toArray(Item[]::new));
            Set<?> allParts = (Set<?>) holder.getExistingDataOrNull(type);
            try {
                allParts.clear();
                helper.fail("DC1: Held part ids must be unmodifiable");
            }
            catch (UnsupportedOperationException expected) {
                // The attachment is a read-only publication.
            }
            holder.getInventory().setItem(0, ItemStack.EMPTY);
            scanAt(holder, 220);
            scanAt(holder, 240);
            assertHeld(helper, holder, type);
            helper.assertTrue(writes.count == 10, "DC1: Five additions and five removals, found " + writes.count);
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_dc2")
    public static void dc2ValidClaimTransfersAtDeath(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            for (boolean full : List.of(false, true)) {
                registry.resetForTest();
                ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "Dc2Holder", HOLDER_POS);
                try (var online = claimant(helper, "Dc2Claimant")) {
                    ServerPlayer receiver = online.player;
                    if (full) {
                        for (int slot = 0; slot < receiver.getInventory().items.size(); slot++) {
                            receiver.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                        }
                    }
                    Item carried = D4CAddon.SAINT_CORPSE_HEART.get();
                    Item absorbed = D4CAddon.SAINT_CORPSE_THORAX.get();
                    ItemStack carriedStack = prepareHolder(holder, carried, absorbed);
                    UUID carriedToken = carriedStack.get(D4CSaintCorpse.TOKEN.get());
                    writeClaim(holder, receiver.getUUID(), holder.serverLevel().getGameTime());
                    try {
                        die(holder);
                        helper.assertTrue(remainsNear(holder).isEmpty(),
                                "DC2: A claimed absorbed part left a remains marker");
                        helper.assertTrue(partsNear(holder).isEmpty(),
                                "DC2: A claimed part dropped at the death spot");
                        helper.assertTrue(D4CSaintCorpse.absorbed(holder).isEmpty() && holder.getInventory().isEmpty(),
                                "DC2: The dying player retained a claimed part");
                        List<ItemEntity> drops = partsNear(receiver);
                        helper.assertTrue(drops.size() == (full ? 2 : 0),
                                "DC2: Unexpected number of drops at the claimant's feet: " + drops.size());
                        for (Item part : List.of(carried, absorbed)) {
                            ItemStack transferred = full
                                    ? drops.stream().filter(drop -> drop.getItem().is(part)).findFirst().orElseThrow()
                                            .getItem()
                                    : inventoryPart(receiver, part);
                            assertRegistered(helper, registry, receiver, transferred, part);
                            helper.assertTrue(full ? inventoryPart(receiver, part).isEmpty() : !transferred.isEmpty(),
                                    "DC2: The claimed part was delivered to the wrong location");
                        }
                        helper.assertTrue(carriedToken.equals(registry.entry(carried).token()),
                                "DC2: Hand-over changed the carried stack's original token");
                        if (full) {
                            helper.assertTrue(drops.stream().allMatch(drop -> drop.position().equals(receiver.position())),
                                    "DC2: Overflow must land at the claimant's feet");
                            var reloaded = registry.roundTrip(helper.getLevel().registryAccess());
                            for (Item part : List.of(carried, absorbed)) {
                                helper.assertTrue(reloaded.entry(part).holderKind() == HolderKind.CLAIM_DROP
                                                && receiver.getUUID().equals(reloaded.entry(part).holder()),
                                        "DC2: Saved overflow must track the drop and name the claimant");
                            }
                        }
                    }
                    finally {
                        cleanDrops(holder, receiver);
                    }
                }
                holder.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_dc3")
    public static void dc3InvalidClaimsKeepNormalDeath(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var server = helper.getLevel().getServer();
            var keepInventory = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean previousKeepInventory = keepInventory.get();
            keepInventory.set(false, server);
            try (var online = claimant(helper, "Dc3Claimant")) {
                ServerPlayer receiver = online.player;
                for (String invalid : List.of("absent", "expired", "offline")) {
                    registry.resetForTest();
                    // Normal drop custody checks resolve the dying holder through the online player list.
                    try (var dying = new D4CRecordingServerPlayer(helper, "Dc3-" + invalid,
                            helper.absoluteVec(HOLDER_POS))) {
                        ServerPlayer holder = dying.player;
                        Item carried = D4CAddon.SAINT_CORPSE_HEART.get();
                        Item absorbed = D4CAddon.SAINT_CORPSE_THORAX.get();
                        prepareHolder(holder, carried, absorbed);
                        UUID token = registry.body(absorbed, holder.getUUID()).token();
                        long now = holder.serverLevel().getGameTime();
                        if (invalid.equals("expired")) {
                            writeClaim(holder, receiver.getUUID(), now - 1);
                        }
                        else if (invalid.equals("offline")) {
                            writeClaim(holder, UUID.randomUUID(), now + 20);
                        }
                        try {
                            die(holder);
                            helper.assertTrue(receiver.getInventory().isEmpty() && partsNear(receiver).isEmpty(),
                                    "DC3: " + invalid + " claim moved the victim's parts");
                            helper.assertTrue(remainsNear(holder).isEmpty(),
                                    "DC3: Death created an extra remains marker");
                            var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                                    holder.getBoundingBox().inflate(2));
                            var bodyDrops = drops.stream().filter(drop -> drop.getItem().is(absorbed)).toList();
                            helper.assertTrue(bodyDrops.size() == 1
                                            && token.equals(bodyDrops.getFirst().getItem().get(D4CSaintCorpse.TOKEN.get())),
                                    "DC3: Death did not drop the absorbed UUID exactly once");
                            helper.assertTrue(drops.stream().anyMatch(drop -> drop.getItem().is(carried)),
                                    "DC3: " + invalid + " claim suppressed the normal carried-part drop, drops="
                                            + drops.stream().map(ItemEntity::getItem).toList());
                            ServerPlayer respawned = D4CCorpseTestPlayers.silent(helper, "Dc3Respawn", HOLDER_POS);
                            respawned.restoreFrom(holder, false);
                            helper.assertTrue(!D4CSaintCorpse.hasAbsorbed(respawned, absorbed),
                                    "DC3: A dropped part reappeared after respawn");
                            respawned.discard();
                        }
                        finally {
                            cleanDrops(holder, receiver);
                        }
                    }
                }
            }
            finally {
                keepInventory.set(previousKeepInventory, server);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_dc4")
    public static void dc4LoveTrainIsProtectedAndMobCanTransfer(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            try (var online = claimant(helper, "Dc4Claimant")) {
                ServerPlayer receiver = online.player;
                ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "Dc4Holder", HOLDER_POS);
                Item carried = D4CAddon.SAINT_CORPSE_HEART.get();
                Item absorbed = D4CAddon.SAINT_CORPSE_THORAX.get();
                prepareHolder(holder, carried, absorbed);
                holder.forceAddEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 100), null);
                writeClaim(holder, receiver.getUUID(), helper.getLevel().getGameTime() + 20);
                D4CDeathRescueGameTests.savedAgo(holder, 0);
                try {
                    NeoForge.EVENT_BUS.post(new LivingDeathEvent(holder, holder.damageSources().generic()));
                    helper.assertTrue(inventoryPart(holder, carried).is(carried)
                                    && D4CSaintCorpse.hasAbsorbed(holder, absorbed)
                                    && receiver.getInventory().isEmpty() && partsNear(receiver).isEmpty(),
                            "DC4: A claim took parts from a holder protected by Love Train");

                    holder.removeEffect(D4CAddon.LOVE_TRAIN);
                    ServerPlayer trainUser = D4CCorpseTestPlayers.silent(helper, "Dc4Train", new Vec3(3.5, 2, 1.5));
                    trainUser.forceAddEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 100), null);
                    D4CLoveTrainManga.bind(trainUser, holder);
                    helper.assertTrue(D4CLoveTrainManga.isCarrying(holder), "DC4: The vessel must start bound");
                    NeoForge.EVENT_BUS.post(new LivingDeathEvent(holder, holder.damageSources().generic()));
                    helper.assertTrue(!D4CLoveTrainManga.isCarrying(holder)
                                    && !trainUser.hasEffect(D4CAddon.LOVE_TRAIN)
                                    && inventoryPart(holder, carried).is(carried)
                                    && D4CSaintCorpse.hasAbsorbed(holder, absorbed)
                                    && receiver.getInventory().isEmpty(),
                            "DC4: Ending Love Train during the death event must not transfer the vessel's parts");
                }
                finally {
                    cleanDrops(holder, receiver);
                }
                holder.discard();

                var mob = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
                Item spine = D4CAddon.SAINT_CORPSE_SPINE.get();
                mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(spine));
                writeClaim(mob, receiver.getUUID(), helper.getLevel().getGameTime() + 20);
                try {
                    die(mob);
                    assertRegistered(helper, registry, receiver, inventoryPart(receiver, spine), spine);
                    helper.assertTrue(mob.getMainHandItem().isEmpty() && partsNear(mob).isEmpty(),
                            "DC4: Claimed mob equipment stayed with the mob or dropped at death");
                }
                finally {
                    cleanDrops(mob, receiver);
                    mob.discard();
                }
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_dc5")
    public static void dc5ASecondClaimCannotDuplicateParts(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            try (var online = claimant(helper, "Dc5Claimant")) {
                ServerPlayer receiver = online.player;
                ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "Dc5Holder", HOLDER_POS);
                Item carried = D4CAddon.SAINT_CORPSE_HEART.get();
                Item absorbed = D4CAddon.SAINT_CORPSE_THORAX.get();
                Item offhand = D4CAddon.SAINT_CORPSE_EARS.get();
                prepareHolder(holder, carried, absorbed);
                holder.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(offhand));
                D4CCorpseEvents.scan(holder);
                UUID offhandToken = holder.getOffhandItem().get(D4CSaintCorpse.TOKEN.get());
                writeClaim(holder, receiver.getUUID(), helper.getLevel().getGameTime() + 20);
                Set<Item> expected = Set.of(carried, absorbed, offhand);
                try {
                    die(holder);
                    Set<UUID> firstTokens = registryTokens(registry);
                    helper.assertTrue(firstTokens.size() == expected.size() && offhandToken != null
                                    && offhandToken.equals(inventoryPart(receiver, offhand).get(D4CSaintCorpse.TOKEN.get())),
                            "DC5: The combined hand-over did not issue three distinct tokens");
                    NeoForge.EVENT_BUS.post(new LivingDeathEvent(holder, holder.damageSources().generic()));
                    helper.assertTrue(registryTokens(registry).equals(firstTokens),
                            "DC5: A second claim changed the registry tokens");
                    var found = receiver.getInventory().items.stream().filter(D4CSaintCorpse::isCorpse).toList();
                    helper.assertTrue(found.size() == expected.size() && found.stream().map(ItemStack::getItem)
                                    .collect(Collectors.toSet()).equals(expected),
                            "DC5: A part was duplicated or lost in a repeated claim");
                    for (Item part : expected) {
                        assertRegistered(helper, registry, receiver, inventoryPart(receiver, part), part);
                    }
                    helper.assertTrue(remainsNear(holder).isEmpty() && partsNear(holder).isEmpty()
                                    && partsNear(receiver).isEmpty() && D4CSaintCorpse.absorbed(holder).isEmpty()
                                    && holder.getOffhandItem().isEmpty(),
                            "DC5: A second live copy remained outside the claimant's inventory");
                }
                finally {
                    cleanDrops(holder, receiver);
                }
            }
        });
        helper.succeed();
    }

    private static void scanAt(ServerPlayer holder, int tick) {
        holder.tickCount = tick;
        D4CCorpseEvents.onPlayerTick(new PlayerTickEvent.Post(holder));
    }

    private static void assertHeld(GameTestHelper helper, ServerPlayer holder, AttachmentType<?> type, Item... parts) {
        Set<ResourceLocation> expected = Arrays.stream(parts).map(D4CSaintCorpse::id).collect(Collectors.toSet());
        Object actual = holder.getExistingDataOrNull(type);
        helper.assertTrue(expected.isEmpty() ? actual == null : expected.equals(actual),
                "DC1: Held part ids should be " + expected + ", found " + actual);
    }

    private static AttachmentWrites countWritesTo(ServerPlayer player, AttachmentType<?> type) {
        try {
            Field field = AttachmentHolder.class.getDeclaredField("attachments");
            field.setAccessible(true);
            var writes = new AttachmentWrites(type);
            if (field.get(player) instanceof Map<?, ?> existing) {
                existing.forEach((key, value) -> writes.put((AttachmentType<?>) key, value));
            }
            writes.count = 0;
            field.set(player, writes);
            return writes;
        }
        catch (ReflectiveOperationException error) {
            throw new AssertionError("DC1: Could not observe the player's attachment writes", error);
        }
    }

    private static final class AttachmentWrites extends IdentityHashMap<AttachmentType<?>, Object> {
        private final AttachmentType<?> type;
        private int count;

        private AttachmentWrites(AttachmentType<?> type) {
            this.type = type;
        }

        @Override
        public Object put(AttachmentType<?> key, Object value) {
            if (key == type) {
                count++;
            }
            return super.put(key, value);
        }

        @Override
        public Object remove(Object key) {
            if (key == type) {
                count++;
            }
            return super.remove(key);
        }
    }

    private static ItemStack prepareHolder(ServerPlayer holder, Item carried, Item absorbed) {
        ItemStack stack = new ItemStack(carried);
        holder.getInventory().setItem(0, stack);
        D4CCorpseEvents.scan(holder);
        D4CCorpseEvents.absorb(holder, new ItemStack(absorbed));
        return stack;
    }

    private static D4CRecordingServerPlayer claimant(GameTestHelper helper, String name) {
        var claimant = new D4CRecordingServerPlayer(helper, name, helper.absoluteVec(CLAIMANT_POS));
        // Start each transfer with an empty claimant, including on servers that give login items.
        claimant.player.getInventory().clearContent();
        return claimant;
    }

    private static void writeClaim(LivingEntity holder, UUID recipient, long until) {
        CompoundTag claim = new CompoundTag();
        claim.putUUID("claimant", recipient);
        claim.putLong("until", until);
        holder.getPersistentData().put("rotp_d4c:corpse_claim", claim);
    }

    // A death no part pays for: the last one did a moment ago.
    private static void die(LivingEntity holder) {
        D4CDeathRescueGameTests.savedAgo(holder, 0);
        holder.setHealth(0);
        holder.die(holder.damageSources().generic());
    }

    private static ItemStack inventoryPart(ServerPlayer player, Item part) {
        return player.getInventory().items.stream().filter(stack -> stack.is(part)).findFirst().orElse(ItemStack.EMPTY);
    }

    private static void assertRegistered(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer receiver,
            ItemStack stack, Item part) {
        var entry = registry.entry(part);
        helper.assertTrue(stack.is(part) && stack.getCount() == 1 && entry.state() == State.STACK
                        && receiver.getUUID().equals(entry.holder())
                        && entry.token() != null && entry.token().equals(stack.get(D4CSaintCorpse.TOKEN.get())),
                "Claimed stack and registry holder/token do not match: " + part + ", stack " + stack);
    }

    private static Set<UUID> registryTokens(D4CCorpseRegistry registry) {
        return registry.entries().values().stream().filter(entry -> entry.state() == State.STACK)
                .map(D4CCorpseRegistry.Entry::token).collect(Collectors.toSet());
    }

    private static List<ItemEntity> partsNear(LivingEntity holder) {
        return holder.level().getEntitiesOfClass(ItemEntity.class, holder.getBoundingBox().inflate(2),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
    }

    private static List<D4CCorpseRemainsEntity> remainsNear(LivingEntity holder) {
        return holder.level().getEntitiesOfClass(D4CCorpseRemainsEntity.class, holder.getBoundingBox().inflate(2),
                remains -> holder.getUUID().equals(remains.owner()));
    }

    private static void cleanDrops(LivingEntity holder, ServerPlayer receiver) {
        partsNear(holder).forEach(Entity::discard);
        partsNear(receiver).forEach(Entity::discard);
        remainsNear(holder).forEach(Entity::discard);
    }
}
