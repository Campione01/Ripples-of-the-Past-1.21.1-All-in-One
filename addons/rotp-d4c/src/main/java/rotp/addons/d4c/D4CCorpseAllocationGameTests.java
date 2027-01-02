package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.Entry;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.D4CCorpseRegistry.Verdict;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseAllocationGameTests {
    private D4CCorpseAllocationGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_limits")
    public static void ordinaryLimitsHoldForEachPartAlone(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = player(helper, "d4c-cap");
            var server = player.server;
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var first = issue(helper, registry, player, leg, false);
            player.getInventory().setItem(0, first);
            helper.assertTrue(!registry.mayIssue(leg, true, server) && registry.ordinaryUsed(leg) == 1,
                    "D4C_ALLOCATION_DEFAULT_ONE");
            var before = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
            helper.assertTrue(!registry.allocateForIssue(new ItemStack(leg), true, player)
                            && before.equals(registry.save(new CompoundTag(), helper.getLevel().registryAccess())),
                    "D4C_ALLOCATION_REFUSAL_WRITES_NOTHING");

            registry.setLimit(leg, 2);
            var second = issue(helper, registry, player, leg, true);
            player.getInventory().setItem(1, second);
            D4CCorpseEvents.scan(player);
            helper.assertTrue(!token(first).equals(token(second)) && registry.ordinaryUsed(leg) == 2
                            && player.getInventory().getItem(0).is(leg) && player.getInventory().getItem(1).is(leg)
                            && registry.instances(leg).stream().noneMatch(Entry::provisional)
                            && !registry.mayIssue(leg, true, server),
                    "D4C_ALLOCATION_INDEPENDENT_ORDINARY_PARTS");
            var occupied = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
            registry.setLimit(leg, 0);
            helper.assertTrue(occupied.equals(registry.save(new CompoundTag(), helper.getLevel().registryAccess()))
                            && registry.instances(leg).size() == 2
                            && !registry.mayIssue(leg, true, server),
                    "D4C_ALLOCATION_REJECT_LIMIT_BELOW_USAGE");

            registry.setLimit(leg, 3);
            D4CCorpseTestPlayers.issueWhole(helper, registry, player, 2);
            helper.assertTrue(D4CSaintCorpse.parts().size() == 11 && registry.ordinaryUsed(leg) == 3
                            && D4CSaintCorpse.parts().stream().noneMatch(part -> registry.mayIssue(part, true, server))
                            && D4CSaintCorpse.parts().stream().filter(part -> part != leg)
                                    .allMatch(part -> registry.ordinaryUsed(part) == 1),
                    "D4C_ALLOCATION_WHOLE_COUNTS_ELEVEN");

            var page = D4CCorpseAdminPayloads.snapshot(server, registry, null, 1, 16, true);
            var payload = new D4CCorpseAdminPayloads.Reply(D4CCorpseAdminPayloads.Result.OK, page);
            var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            try {
                D4CCorpseAdminPayloads.Reply.STREAM_CODEC.encode(buffer, payload);
                var readback = D4CCorpseAdminPayloads.Reply.STREAM_CODEC.decode(buffer);
                helper.assertTrue(payload.equals(readback) && page.summaries().size() == D4CSaintCorpse.parts().size()
                                && D4CSaintCorpse.parts().stream().allMatch(part -> page.rows().stream().anyMatch(row ->
                                        row.partId().equals(D4CSaintCorpse.id(part)) && row.state().equals("stack"))),
                        "D4C_ADMIN_WIRE_EVERY_PART");
            } finally {
                buffer.release();
            }
            registry.resetForTest();
            registry.setLimit(leg, 0);
            helper.assertTrue(!registry.mayIssue(leg, true, server) && registry.ordinaryUsed(leg) == 0,
                    "D4C_ALLOCATION_ZERO_PAUSES");
            var zeroLimit = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
            registry.setLimit(leg, -1);
            registry.setLimit(leg, 65);
            helper.assertTrue(zeroLimit.equals(registry.save(new CompoundTag(), helper.getLevel().registryAccess())),
                    "D4C_ALLOCATION_INVALID_LIMITS_LEAVE_STATE");
            registry.setLimit(leg, 64);
            var loaded = registry.roundTrip(helper.getLevel().registryAccess());
            for (int i = 0; i < 64; i++) {
                issue(helper, loaded, player, leg, false);
            }
            helper.assertTrue(loaded.ordinaryUsed(leg) == 64 && !loaded.mayIssue(leg, true, server),
                    "D4C_ALLOCATION_CAP_64_PERSISTS");
        });
        helper.succeed();
    }

    // Each row stands for a save from another version or one that was damaged.
    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_unreadable")
    public static void aPartWithOneUnreadableFieldStaysIssuedAndReal(GameTestHelper helper) {
        for (var field : List.of("State", "HolderKind", "SpringDimension")) {
            D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
                var player = player(helper, "d4c-unreadable");
                var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
                var heart = D4CAddon.SAINT_CORPSE_HEART.get();
                var stack = issue(helper, registry, player, leg, false);
                issue(helper, registry, player, heart, false);
                var lookup = helper.getLevel().registryAccess();
                var saved = registry.save(new CompoundTag(), lookup);
                CompoundTag row = saved.getList("Instances", 10).stream().map(CompoundTag.class::cast)
                        .filter(tag -> tag.getString("Item").equals(D4CSaintCorpse.id(leg).toString()))
                        .findFirst().orElseThrow();
                row.putString(field, "No Such Value");
                if (field.equals("SpringDimension")) {
                    row.putLong("SpringPos", player.blockPosition().asLong());
                }
                var loaded = D4CCorpseRegistry.load(saved, lookup);
                helper.assertTrue(loaded.instances(heart).size() == 1, field + ": the other part was lost with it");
                helper.assertTrue(seenOnly(loaded, leg, token(stack)) && !loaded.mayIssue(leg, false, player.server),
                        field + ": the part lost its record, so a second original could be issued");
                loaded = loaded.roundTrip(lookup);
                var seen = seePlayer(loaded, stack, player);
                helper.assertTrue(seen == Verdict.REAL && loaded.entry(leg).holderKind() == HolderKind.PLAYER
                                && player.getUUID().equals(loaded.entry(leg).holder()),
                        field + ": the player's own part turned into a replica: " + seen);
                helper.assertTrue(loaded.release(leg) && loaded.mayIssue(leg, false, player.server),
                        field + ": the part cannot be released");
            });
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_eye_sides")
    public static void eyesReserveAllocateAndRevokeBySide(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = player(helper, "d4c-sides");
            var other = player(helper, "d4c-sides-other");
            var left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
            var right = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
            helper.assertTrue(registry.reserve(holder, left) && !registry.reserve(other, left)
                            && registry.mayIssue(right, false, holder.server) && registry.reserve(other, right)
                            && registry.reservedFor(holder, left) && !registry.reservedFor(holder, right)
                            && registry.reservedFor(other, right) && !registry.reservedFor(other, left),
                    "D4C_EYES_INDEPENDENT_RESERVATION_QUOTAS");
            ItemStack leftStack = registry.issueReserved(holder, left, holder.serverLevel(), holder.blockPosition());
            ItemStack rightStack = registry.issueReserved(other, right, other.serverLevel(), other.blockPosition());
            holder.getInventory().setItem(0, leftStack);
            other.getInventory().setItem(0, rightStack);
            D4CCorpseEvents.scan(holder);
            D4CCorpseEvents.scan(other);
            UUID leftToken = token(leftStack);
            UUID rightToken = token(rightStack);
            helper.assertTrue(leftStack.is(left) && rightStack.is(right) && leftToken != null && rightToken != null
                            && !leftToken.equals(rightToken) && seenOnly(registry, left, leftToken)
                            && seenOnly(registry, right, rightToken), "D4C_EYES_INDEPENDENT_TOKEN_LEDGER");
            var lookup = helper.getLevel().registryAccess();
            var staleLeft = leftStack.save(lookup);
            helper.assertTrue(registry.release(left, leftToken) && seenOnly(registry, right, rightToken)
                            && registry.mayIssue(left, false, holder.server) && !registry.mayIssue(right, false, holder.server),
                    "D4C_EYES_RELEASE_ONLY_TARGET_SIDE");
            var loaded = registry.roundTrip(lookup);
            helper.assertTrue(seePlayer(loaded, ItemStack.parse(lookup, staleLeft).orElseThrow(), holder) == Verdict.REPLICA
                            && seePlayer(loaded, rightStack, other) == Verdict.REAL && loaded.ordinaryUsed(left) == 0
                            && seenOnly(loaded, right, rightToken), "D4C_EYES_REVOKED_LEFT_CANNOT_REPLACE_RIGHT");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_unrestricted_claim")
    public static void disabledUniquenessStillDeliversTokenedClaims(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = player(helper, "d4c-claim-off-owner");
            var receiver = player(helper, "d4c-claim-off-recipient");
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            registry.setLimit(leg, 0);
            D4CCorpseRegistry.setTestEnforcement(false);
            ItemStack carried = new ItemStack(leg);
            holder.getInventory().setItem(0, carried);
            helper.assertTrue(registry.claimCarried(holder, carried, receiver),
                    "D4C_ALLOCATION_OFF_CLAIM_DELIVERED");
            ItemStack received = receiver.getInventory().getItem(0);
            helper.assertTrue(received.is(leg) && token(received) != null,
                    "D4C_ALLOCATION_OFF_CLAIM_RETAINS_TOKEN");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_ender")
    public static void enderInventoryNeverOpensTemporaryCapacity(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = player(helper, "d4c-ender-custody");
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            ItemStack stack = issue(helper, registry, holder, leg, false);
            holder.getInventory().setItem(0, stack);
            D4CCorpseEvents.scan(holder);
            UUID original = token(stack);
            holder.getInventory().setItem(0, ItemStack.EMPTY);
            holder.getEnderChestInventory().setItem(0, stack);
            D4CCorpseEvents.scan(holder);
            var entry = active(registry, leg, original);
            helper.assertTrue(entry.holderKind() == HolderKind.ENDER_CHEST && entry.pos() == null
                            && registry.ordinaryUsed(leg) == 1 && !registry.mayIssue(leg, true, holder.server),
                    "D4C_ALLOCATION_ENDER_NO_TEMPORARY_CAPACITY");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_mobile")
    public static void playerPlacedMinecartCargoQualifies(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = player(helper, "d4c-cart-custody");
            var level = holder.serverLevel();
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var cart = net.minecraft.world.entity.EntityType.CHEST_MINECART.create(level);
            helper.assertTrue(cart != null, "D4C_ALLOCATION_CART_CONSTRUCTED");
            cart.setPos(holder.getX(), holder.getY(), holder.getZ());
            helper.assertTrue(level.addFreshEntity(cart), "D4C_ALLOCATION_CART_JOIN");
            try {
                D4CCorpseStorage.cartPlaced(level, cart);
                ItemStack stack = issue(helper, registry, holder, leg, false);
                cart.setItem(0, stack);
                D4CCorpseStorage.beforeMobileSave(cart);
                var entry = active(registry, leg, token(cart.getItem(0)));
                helper.assertTrue(entry.holderKind() == HolderKind.CONTAINER && entry.forgottenEligible()
                                && registry.mayIssue(leg, true, holder.server),
                        "D4C_ALLOCATION_MOBILE_STORAGE_EVIDENCE");
                cart.setItem(0, ItemStack.EMPTY);
                D4CCorpseStorage.beforeMobileSave(cart);
                helper.assertTrue(!registry.mayIssue(leg, true, holder.server),
                        "D4C_ALLOCATION_MOBILE_WITHDRAWAL_REVOKES_EVIDENCE");
            } finally {
                cart.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_give")
    public static void nativeGiveHonorsLimitsAndOnlyOneTemporaryPair(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var owner = player(helper, "d4c-give-owner");
            var other = player(helper, "d4c-give-other");
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var chest = placedChest(helper, owner, 1);
            int ordinaryAccepted = give(owner, leg, 3);
            helper.assertTrue(ordinaryAccepted == 1 && owner.getInventory().countItem(leg) == 1 && registry.ordinaryUsed(leg) == 1
                            && owner.getInventory().countItem(D4CAddon.SAINT_CORPSE_REPLICA.get()) == 0,
                    "D4C_ALLOCATION_GIVE_PARTIAL_WITHOUT_REPLICAS");
            helper.assertTrue(give(other, leg, 1) == 0 && other.getInventory().isEmpty(),
                    "D4C_ALLOCATION_GIVE_ORDINARY_FULL");

            store(helper, owner, chest, 0, owner.getInventory().getItem(0));
            helper.assertTrue(registry.mayIssue(leg, true, owner.server)
                            && !registry.mayIssue(leg, false, owner.server),
                    "D4C_ALLOCATION_GIVE_VERIFIED_STORAGE_CONTROL");
            int temporaryAccepted = give(other, leg, 3);
            var provisional = other.getInventory().getItem(0);
            helper.assertTrue(temporaryAccepted == 1 && other.getInventory().countItem(leg) == 1 && provisional.is(leg)
                            && active(registry, leg, token(provisional)).provisional() && registry.ordinaryUsed(leg) == 1,
                    "D4C_ALLOCATION_GIVE_TEMPORARY_ONCE");
            helper.assertTrue(give(owner, leg, 1) == 0 && owner.getInventory().isEmpty() && registry.instances(leg).size() == 2,
                    "D4C_ALLOCATION_NO_THIRD_GIVE");
            var original = chest.removeItem(0, 1);
            owner.getInventory().setItem(0, original);
            D4CCorpseEvents.scan(owner);
            D4CCorpseEvents.scan(other);
            helper.assertTrue(owner.getInventory().getItem(0).is(leg) && other.getInventory().getItem(0).is(leg)
                            && registry.instances(leg).size() == 2,
                    "D4C_ALLOCATION_SEPARATE_HOLDERS_KEEP_PAIR");

            owner.getInventory().setItem(0, ItemStack.EMPTY);
            D4CCorpseEvents.scan(owner);
            other.getInventory().setItem(1, original);
            D4CCorpseEvents.scan(other);
            helper.assertTrue(seenOnly(registry, leg, token(original)) && !other.getInventory().getItem(0).is(leg)
                            && token(original).equals(token(other.getInventory().getItem(1))),
                    "D4C_ALLOCATION_SHARED_INVENTORY_KEEPS_ORIGINAL");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_creative")
    public static void nativeCreativeSlotAndDropShareAllocation(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = player(helper, "d4c-cap-creative");
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var ears = D4CAddon.SAINT_CORPSE_EARS.get();
            var chest = placedChest(helper, player, 1);
            player.setGameMode(GameType.CREATIVE);
            creativeSlot(player, 36, new ItemStack(leg));
            ItemStack original = player.getInventory().getItem(0);
            helper.assertTrue(original.is(leg) && token(original) != null && registry.ordinaryUsed(leg) == 1,
                    "D4C_ALLOCATION_CREATIVE_NORMAL_CONTROL");
            creativeSlot(player, 36, ItemStack.EMPTY);
            creativeSlot(player, 38, original.copy());
            helper.assertTrue(player.getInventory().getItem(0).isEmpty()
                            && token(original).equals(token(player.getInventory().getItem(2))),
                    "D4C_ALLOCATION_CREATIVE_AUTHENTIC_SLOT_MOVE");
            creativeSlot(player, 38, ItemStack.EMPTY);
            creativeSlot(player, 36, original.copy());
            helper.assertTrue(player.getInventory().getItem(2).isEmpty()
                            && token(original).equals(token(player.getInventory().getItem(0))),
                    "D4C_ALLOCATION_CREATIVE_AUTHENTIC_SLOT_RESTORE");
            player.getInventory().setItem(1, new ItemStack(Items.COBBLESTONE, 4));
            creativeSlot(player, 37, new ItemStack(leg));
            helper.assertTrue(player.getInventory().getItem(1).is(Items.COBBLESTONE)
                            && player.getInventory().getItem(1).getCount() == 4,
                    "D4C_ALLOCATION_CREATIVE_REJECT_PRESERVES_SLOT");
            creativeSlot(player, 38, original.copy());
            helper.assertTrue(player.getInventory().getItem(2).isEmpty(), "D4C_ALLOCATION_CREATIVE_TOKEN_COPY");

            var drops = new ArrayList<ItemEntity>();
            Consumer<EntityJoinLevelEvent> witness = event -> {
                if (event.getLevel() == helper.getLevel() && event.getEntity() instanceof ItemEntity drop) {
                    drops.add(drop);
                }
            };
            NeoForge.EVENT_BUS.addListener(witness);
            try {
                creativeSlot(player, -1, new ItemStack(leg));
                helper.assertTrue(drops.isEmpty(), "D4C_ALLOCATION_CREATIVE_REJECT_GROUND_DROP");
                creativeSlot(player, -1, new ItemStack(ears));
                helper.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(ears)
                                && token(drops.getFirst().getItem()) != null && registry.ordinaryUsed(ears) == 1,
                        "D4C_ALLOCATION_CREATIVE_AUTHENTIC_GROUND_DROP");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(witness);
                drops.forEach(Entity::discard);
            }

            store(helper, player, chest, 0, player.getInventory().getItem(0));
            creativeSlot(player, 36, new ItemStack(leg));
            var temporary = player.getInventory().getItem(0);
            helper.assertTrue(temporary.is(leg) && active(registry, leg, token(temporary)).provisional()
                            && !registry.mayIssue(leg, true, player.server),
                    "D4C_ALLOCATION_CREATIVE_VERIFIED_TEMPORARY");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_pairs")
    public static void eachOfTwoIsIssuedByItself(GameTestHelper helper) {
        checkEachIsIssuedByItself(helper, D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
        checkEachIsIssuedByItself(helper,D4CAddon.SAINT_CORPSE_LEFT_LEG.get(), D4CAddon.SAINT_CORPSE_RIGHT_LEG.get());
        helper.succeed();
    }

    private static void checkEachIsIssuedByItself(GameTestHelper helper, Item left, Item right) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = player(helper, "d4c-pair");
            var inventory = player.getInventory();
            var lookup = helper.getLevel().registryAccess();
            player.setGameMode(GameType.CREATIVE);

            registry.cancelIssue(issue(helper, registry, player, left, true), player);
            helper.assertTrue(registry.instances(left).isEmpty() && registry.instances(right).isEmpty(),
                    "D4C_ALLOCATION_CANCEL_FREES_THE_PART " + left);

            creativeSlot(player, 36, new ItemStack(left));
            ItemStack taken = inventory.getItem(0);
            helper.assertTrue(taken.is(left) && registry.activeStack(taken) && registry.ordinaryUsed(left) == 1
                            && registry.instances(right).isEmpty() && registry.mayIssue(right, false, player.server),
                    "D4C_ALLOCATION_CREATIVE_TAKES_ONE_SIDE_ONLY " + left);
            var before = registry.save(new CompoundTag(), lookup);
            creativeSlot(player, 38, new ItemStack(left));
            helper.assertTrue(inventory.getItem(2).isEmpty() && give(player, left, 1) == 0
                            && inventory.countItem(left) == 1 && before.equals(registry.save(new CompoundTag(), lookup)),
                    "D4C_ALLOCATION_SECOND_OF_THE_SAME_SIDE_REFUSED " + left);

            helper.assertTrue(give(player, right, 2) == 1 && inventory.countItem(right) == 1
                            && registry.ordinaryUsed(left) == 1 && registry.ordinaryUsed(right) == 1
                            && !registry.entry(left).token().equals(registry.entry(right).token()),
                    "D4C_ALLOCATION_GIVE_OTHER_SIDE_ONCE " + right);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_natural")
    public static void naturalLootRequiresCurrentPlayerPlacedStorage(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var owner = player(helper, "d4c-nat-owner");
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            for (Item part : D4CSaintCorpse.parts()) {
                if (part != leg) {
                    registry.setLimit(part, 0);
                }
            }
            var chest = placedChest(helper, owner, 1);
            var level = helper.getLevel();
            var unproven = chestAt(helper, new BlockPos(3, 2, 2), false);
            var ordinary = issue(helper, registry, owner, leg, false);
            owner.getInventory().setItem(0, ordinary);
            store(helper, owner, unproven, 0, ordinary);
            helper.assertTrue(!registry.mayIssue(leg, true, owner.server),
                    "D4C_ALLOCATION_UNKNOWN_CHEST_IS_INELIGIBLE");
            owner.getEnderChestInventory().setItem(0, unproven.removeItem(0, 1));
            D4CCorpseEvents.scan(owner);
            helper.assertTrue(!registry.mayIssue(leg, true, owner.server), "D4C_ALLOCATION_ENDER_CHEST_INELIGIBLE");

            owner.getInventory().setItem(0, owner.getEnderChestInventory().removeItem(0, 1));
            D4CCorpseEvents.scan(owner);
            store(helper, owner, chest, 0, owner.getInventory().getItem(0));
            helper.assertTrue(registry.mayIssue(leg, true, owner.server), "D4C_ALLOCATION_NATIVE_CHEST_CONTROL");
            var table = owner.server.reloadableRegistries().getLootTable(BuiltInLootTables.JUNGLE_TEMPLE);
            var params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(unproven.getBlockPos()))
                    .create(LootContextParamSets.CHEST);
            var taken = chest.removeItem(0, 1);
            List<ItemStack> denied = new ArrayList<>();
            for (long seed = 1; seed <= 128; seed++) {
                table.getRandomItems(params, seed * 0x9e3779b97f4a7c15L).stream()
                        .filter(D4CCorpseUniquenessGameTests::isD4cLoot).forEach(denied::add);
            }
            helper.assertTrue(denied.isEmpty(), "D4C_ALLOCATION_WITHDRAWAL_BLOCKS_IMMEDIATE_LOOT");
            chest.setItem(0, taken);
            storageTick(helper);
            List<ItemStack> loot = new ArrayList<>();
            for (long seed = 1; seed <= 128; seed++) {
                table.getRandomItems(params, seed * 0x9e3779b97f4a7c15L).stream()
                        .filter(D4CCorpseUniquenessGameTests::isD4cLoot).forEach(loot::add);
            }
            helper.assertTrue(loot.size() == 1 && loot.getFirst().is(leg)
                            && active(registry, leg, token(loot.getFirst())).provisional()
                            && registry.ordinaryUsed(leg) == 1,
                    "D4C_ALLOCATION_NATIVE_LOOT_ONE_TEMPORARY");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_saved_merge")
    public static void chestMergeRevokesFormerlyValidTokenAcrossSaveReload(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = player(helper, "d4c-merge-chest");
            var chest = placedChest(helper, holder, 1);
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var original = issue(helper, registry, holder, leg, false);
            holder.getInventory().setItem(0, original);
            store(helper, holder, chest, 0, original);
            var temporary = issue(helper, registry, holder, leg, true);
            holder.getInventory().setItem(0, temporary);
            UUID survivor = token(chest.getItem(0));
            UUID loser = token(temporary);
            var lookup = helper.getLevel().registryAccess();
            var staleTag = temporary.save(lookup);
            var preMergeRegistry = registry.roundTrip(lookup);
            helper.assertTrue(active(preMergeRegistry, leg, loser).provisional()
                            && seePlayer(preMergeRegistry, ItemStack.parse(lookup, staleTag).orElseThrow(), holder)
                                    == Verdict.REAL,
                    "D4C_ALLOCATION_STALE_FIXTURE_WAS_AUTHENTIC");

            store(helper, holder, chest, 1, temporary);
            helper.assertTrue(chest.getItem(0).is(leg) && survivor.equals(token(chest.getItem(0)))
                            && !chest.getItem(1).is(leg) && registry.instances(leg).size() == 1,
                    "D4C_ALLOCATION_CHEST_MERGE_KEEPS_ORIGINAL");
            var loaded = registry.roundTrip(lookup);
            loaded.setLimit(leg, 2);
            var lateStack = ItemStack.parse(lookup, staleTag).orElseThrow();
            helper.assertTrue(loser.equals(token(lateStack)) && lateStack.has(D4CSaintCorpse.VERSION.get())
                            && seePlayer(loaded, lateStack, holder) == Verdict.REPLICA
                            && seenOnly(loaded, leg, survivor) && loaded.ordinaryUsed(leg) == 1,
                    "D4C_ALLOCATION_RELOADED_REVOKED_TOKEN_WITH_SPARE_CAPACITY");
            var newlyAllocated = issue(helper, loaded, holder, leg, false);
            helper.assertTrue(!loser.equals(token(newlyAllocated)) && !survivor.equals(token(newlyAllocated))
                            && loaded.ordinaryUsed(leg) == 2,
                    "D4C_ALLOCATION_STALE_SIGHT_DID_NOT_SPEND_SLOT");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_stale_version")
    public static void transferRejectsASerializedOlderVersionOfTheSameToken(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = player(helper, "d4c-version");
            var chest = placedChest(helper, holder, 1);
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var original = issue(helper, registry, holder, leg, false);
            holder.getInventory().setItem(0, original);
            var lookup = helper.getLevel().registryAccess();
            var oldSnapshot = original.save(lookup);
            int issuedVersion = original.get(D4CSaintCorpse.VERSION.get());
            UUID issuedToken = token(original);
            store(helper, holder, chest, 0, original);
            var returned = chest.removeItem(0, 1);
            holder.getInventory().setItem(0, returned);
            D4CCorpseEvents.scan(holder);
            helper.assertTrue(returned.is(leg) && issuedToken.equals(token(returned))
                            && returned.get(D4CSaintCorpse.VERSION.get()) > issuedVersion,
                    "D4C_ALLOCATION_CHEST_TRANSFER_ADVANCES_VERSION");
            var loaded = registry.roundTrip(lookup);
            var obsolete = ItemStack.parse(lookup, oldSnapshot).orElseThrow();
            helper.assertTrue(token(obsolete).equals(token(returned)) && seePlayer(loaded, obsolete, holder) == Verdict.REPLICA
                            && seePlayer(loaded, returned, holder) == Verdict.REAL && seenOnly(loaded, leg, token(returned)),
                    "D4C_ALLOCATION_STALE_VERSION_REJECTED_BY_SAME_HOLDER");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 45, batch = "d4c_corpse_allocation_world_rewind")
    public static void wholeWorldRewindPreservesMergedAllocationAndRevocation(GameTestHelper helper) {
        new RewindScene(helper).start();
    }

    private static final class RewindScene implements GameTestListener {
        private final GameTestHelper helper;
        private final D4CCorpseRegistry registry;
        private final Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
        private final BlockPos rewindControl = new BlockPos(4, 2, 2);
        private HistorySession session;
        private java.util.function.Supplier<rotp.core.api.history.RewindTransaction> prepare;
        private ServerPlayer holder;
        private ChestBlockEntity chest;
        private UUID survivor;
        private ItemStack returned;
        private ItemStack stale;
        private CompoundTag committed;
        private boolean rewound;

        RewindScene(GameTestHelper helper) {
            this.helper = helper;
            registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
            helper.testInfo.addListener(this);
            registry.resetForTest();
            D4CCorpseRegistry.setTestEnforcement(true);
        }

        void start() {
            holder = player(helper, "d4c-merge-rewind");
            chest = placedChest(helper, holder, 1);
            helper.setBlock(rewindControl, Blocks.STONE);
            var original = issue(helper, registry, holder, leg, false);
            holder.getInventory().setItem(0, original);
            store(helper, holder, chest, 0, original);
            returned = issue(helper, registry, holder, leg, true);
            holder.getInventory().setItem(0, returned);
            stale = returned.copy();
            survivor = token(chest.getItem(0));
            var result = WorldHistory.openWholeWorld(helper.getLevel().getServer(),
                    WholeWorldRequest.of(D4CAddon.id("gametest_corpse_allocation_world_rewind"), null));
            helper.assertTrue(result.opened(), "D4C_ALLOCATION_REWIND_OPEN " + result.refusal());
            var opened = result.session();
            session = opened;
            prepare = () -> opened.prepareRewind(RewindRequest.EVERYTHING);
            helper.runAfterDelay(1, this::merge);
            helper.runAfterDelay(2, this::rewind);
            helper.runAfterDelay(3, this::verify);
        }

        private void merge() {
            store(helper, holder, chest, 1, returned);
            helper.setBlock(rewindControl, Blocks.GOLD_BLOCK);
            helper.assertTrue(seenOnly(registry, leg, survivor), "D4C_ALLOCATION_REWIND_MERGE_CONTROL");
            committed = active(registry, leg, survivor).save();
        }

        private void rewind() {
            helper.assertTrue(WorldHistory.runAtSafePoint(helper.getLevel().getServer(), () -> {
                var transaction = prepare.get();
                rewound = transaction.ready() && transaction.run();
            }), "D4C_ALLOCATION_REWIND_NOT_QUEUED");
        }

        private void verify() {
            helper.assertTrue(rewound && helper.getBlockState(rewindControl).is(Blocks.STONE),
                    "D4C_ALLOCATION_REWIND_ORDINARY_BLOCK_CONTROL");
            var live = D4CCorpseRegistry.get(helper.getLevel().getServer());
            helper.assertTrue(live == registry && seenOnly(live, leg, survivor)
                            && committed.equals(active(live, leg, survivor).save()),
                    "D4C_ALLOCATION_REWIND_REGISTRY_PRESERVED");
            live.setLimit(leg, 2);
            helper.assertTrue(seePlayer(live, stale, holder) == Verdict.REPLICA && seenOnly(live, leg, survivor),
                    "D4C_ALLOCATION_REWIND_STALE_TOKEN_REJECTED");
            helper.succeed();
        }

        private void cleanUp() {
            if (session != null) {
                session.close();
            }
            D4CCorpseRegistry.setTestEnforcement(false);
            D4CCorpseRegistry.get(helper.getLevel().getServer()).resetForTest();
            D4CCorpseTestPlayers.discardCreated();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { cleanUp(); }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_offhand")
    public static void playerMergeKeepsTheEquippedTemporaryPart(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = player(helper, "d4c-merge-hand");
            var chest = placedChest(helper, player, 1);
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var original = issue(helper, registry, player, leg, false);
            player.getInventory().setItem(0, original);
            store(helper, player, chest, 0, original);
            var temporary = issue(helper, registry, player, leg, true);
            UUID survivor = token(temporary);
            player.setItemInHand(InteractionHand.OFF_HAND, temporary);
            D4CCorpseEvents.scan(player);
            helper.assertTrue(player.getOffhandItem().is(leg) && registry.instances(leg).size() == 2,
                    "D4C_ALLOCATION_OFFHAND_TEMPORARY_CONTROL");
            player.getInventory().setItem(0, chest.removeItem(0, 1));
            D4CCorpseEvents.scan(player);
            ItemStack equipped = player.getOffhandItem();
            helper.assertTrue(equipped.is(leg) && survivor.equals(token(equipped)) && registry.activeStack(equipped)
                            && !player.getInventory().getItem(0).is(leg) && seenOnly(registry, leg, survivor)
                            && D4CSaintCorpse.hasPart(player, D4CSaintCorpse.id(leg))
                            && Set.of(D4CSaintCorpse.id(leg)).equals(player.getExistingDataOrNull(D4CSaintCorpse.HELD)),
                    "D4C_ALLOCATION_EQUIPPED_PRIORITY_AND_PUBLICATION");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_absorbed")
    public static void playerMergeKeepsTheAbsorbedTemporaryPart(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = player(helper, "d4c-merge-body");
            var chest = placedChest(helper, player, 1);
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var original = issue(helper, registry, player, leg, false);
            player.getInventory().setItem(0, original);
            store(helper, player, chest, 0, original);
            var temporary = issue(helper, registry, player, leg, true);
            UUID survivor = token(temporary);
            helper.assertTrue(D4CCorpseEvents.absorb(player, temporary).isEmpty()
                            && active(registry, leg, survivor).state() == State.ABSORBED
                            && D4CSaintCorpse.hasAbsorbed(player, leg),
                    "D4C_ALLOCATION_ABSORBED_TEMPORARY_CONTROL");
            player.getInventory().setItem(0, chest.removeItem(0, 1));
            D4CCorpseEvents.scan(player);
            helper.assertTrue(seenOnly(registry, leg, survivor) && active(registry, leg, survivor).state() == State.ABSORBED
                            && D4CSaintCorpse.hasAbsorbed(player, leg) && !player.getInventory().getItem(0).is(leg),
                    "D4C_ALLOCATION_ABSORBED_PRIORITY");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_love_train")
    public static void playerMergeKeepsTheTemporaryPartInLoveTrain(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = player(helper, "d4c-merge-train");
            var chest = placedChest(helper, player, 1);
            var leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var original = issue(helper, registry, player, leg, false);
            player.getInventory().setItem(0, original);
            store(helper, player, chest, 0, original);
            var temporary = issue(helper, registry, player, leg, true);
            UUID survivor = token(temporary);
            var rightEye = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
            for (Item part : D4CSaintCorpse.parts()) {
                if (part == rightEye) {
                    continue;
                }
                var stack = part == leg ? temporary : issue(helper, registry, player, part, false);
                helper.assertTrue(D4CCorpseEvents.absorb(player, stack).isEmpty(), "D4C_ALLOCATION_TRAIN_SETUP_ABSORB");
            }
            helper.assertTrue(D4CSaintCorpse.absorbed(player).size() == D4CSaintCorpse.parts().size() - 1 && !D4CSaintCorpse.absorbedAll(player)
                            && !D4CPhase2BService.execute(Mode.LOVE_TRAIN, player.serverLevel(), player),
                    "D4C_EYES_LOVE_TRAIN_REQUIRES_MISSING_SIDE");
            helper.assertTrue(D4CCorpseEvents.absorb(player, issue(helper, registry, player, rightEye, false)).isEmpty(),
                    "D4C_EYES_LOVE_TRAIN_ABSORB_LAST");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, player.serverLevel(), player)
                            && active(registry, leg, survivor).state() == State.LOVE_TRAIN,
                    "D4C_ALLOCATION_TRAIN_TEMPORARY_CONTROL");
            player.getInventory().setItem(0, chest.removeItem(0, 1));
            D4CCorpseEvents.scan(player);
            helper.assertTrue(seenOnly(registry, leg, survivor) && active(registry, leg, survivor).state() == State.LOVE_TRAIN
                            && !player.getInventory().getItem(0).is(leg),
                    "D4C_ALLOCATION_LOVE_TRAIN_PRIORITY");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, player.serverLevel(), player)
                            && D4CSaintCorpse.absorbedAll(player) && active(registry, leg, survivor).state() == State.ABSORBED,
                    "D4C_ALLOCATION_LOVE_TRAIN_RETURNS_SAME_PART");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_allocation_eyes")
    public static void sealedEyesCannotQualifyAndPairedEyesCannotSeal(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = player(helper, "d4c-seal-pair");
            var donor = player(helper, "d4c-seal-donor");
            var left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
            var right = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
            var chest = placedChest(helper, holder, 1);
            var sealed = issue(helper, registry, holder, left, false);
            PowerClass.STAND.attachPower(donor);
            var power = PowerClass.STAND.get(donor);
            StandPowerTransitions.insert(power, StandInstance.fromExistingStandId(D4CAddon.D4C.getId()));
            helper.assertTrue(D4CCorpseAwakenings.seal(power, donor, sealed)
                            && sealed.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "D4C_ALLOCATION_UNPAIRED_EYES_SEAL_CONTROL");
            holder.getInventory().setItem(0, sealed);
            store(helper, holder, chest, 0, sealed);
            helper.assertTrue(!registry.mayIssue(left, true, holder.server)
                            && !registry.roundTrip(helper.getLevel().registryAccess()).mayIssue(left, true, holder.server)
                            && chest.getItem(0).has(D4CSaintCorpse.SEALED_STAND.get()),
                    "D4C_ALLOCATION_SEALED_EYES_INELIGIBLE");

            var removed = chest.removeItem(0, 1);
            holder.getInventory().setItem(0, removed);
            D4CCorpseEvents.scan(holder);
            var freeRight = issue(helper, registry, holder, right, false);
            holder.getInventory().setItem(0, ItemStack.EMPTY);

            helper.assertTrue(registry.release(left, token(removed)), "D4C_EYES_RELEASE_SEALED_FIXTURE");
            var original = issue(helper, registry, holder, left, false);
            holder.getInventory().setItem(0, original);
            store(helper, holder, chest, 0, original);
            var temporary = issue(helper, registry, holder, left, true);
            holder.getInventory().setItem(0, temporary);
            StandPowerTransitions.insert(power, StandInstance.fromExistingStandId(D4CAddon.D4C.getId()));
            helper.assertTrue(power.hasPower(), "D4C_ALLOCATION_PAIRED_SEAL_CONTROL");
            helper.assertTrue(!D4CCorpseAwakenings.seal(power, donor, temporary) && power.hasPower()
                            && !temporary.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "D4C_ALLOCATION_TEMPORARY_CANNOT_STEAL_STAND");
            var fromChest = chest.getItem(0);
            helper.assertTrue(!D4CCorpseAwakenings.seal(power, donor, fromChest) && power.hasPower()
                            && !fromChest.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "D4C_ALLOCATION_ORIGINAL_CANNOT_STEAL_STAND");
            holder.getInventory().setItem(1, freeRight);
            helper.assertTrue(!D4CCorpseAwakenings.seal(power, donor, freeRight) && power.hasPower()
                            && !freeRight.has(D4CSaintCorpse.SEALED_STAND.get())
                            && !temporary.has(D4CSaintCorpse.SEALED_STAND.get())
                            && !fromChest.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "D4C_EYES_RIGHT_CANNOT_SEAL_WHILE_LEFT_IS_PAIRED");
            holder.getInventory().setItem(2, chest.removeItem(0, 1));
            D4CCorpseEvents.scan(holder);
            helper.assertTrue(holder.getInventory().countItem(left) == 1 && registry.instances(left).size() == 1
                            && seenOnly(registry, right, token(freeRight)) && registry.activeStack(freeRight)
                            && !freeRight.has(D4CSaintCorpse.SEALED_STAND.get()),
                    "D4C_EYES_LEFT_MERGE_PRESERVES_RIGHT_TOKEN");
        });
        helper.succeed();
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        return D4CCorpseTestPlayers.silent(helper, name, new Vec3(2.5D, 2.0D, 1.5D));
    }

    private static ItemStack issue(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, Item item,
            boolean allowForgotten) {
        ItemStack stack = new ItemStack(item);
        helper.assertTrue(registry.allocateForIssue(stack, allowForgotten, player)
                        && stack.has(D4CSaintCorpse.TOKEN.get()) && stack.has(D4CSaintCorpse.VERSION.get()),
                "D4C_ALLOCATION_ISSUANCE_CONTROL " + D4CSaintCorpse.id(item));
        return stack;
    }

    private static UUID token(ItemStack stack) {
        return stack.get(D4CSaintCorpse.TOKEN.get());
    }

    private static Entry active(D4CCorpseRegistry registry, Item part, UUID token) {
        return registry.instances(part).stream().filter(entry -> Objects.equals(entry.token(), token)).findFirst()
                .orElseThrow(() -> new AssertionError("D4C_ALLOCATION_ACTIVE_TOKEN_MISSING " + token));
    }

    private static boolean seenOnly(D4CCorpseRegistry registry, Item part, UUID survivor) {
        return registry.instances(part).size() == 1 && registry.ordinaryUsed(part) == 1
                && registry.instances(part).stream().anyMatch(entry -> survivor.equals(entry.token()) && !entry.provisional());
    }

    private static Verdict seePlayer(D4CCorpseRegistry registry, ItemStack stack, ServerPlayer player) {
        return registry.sight(stack, HolderKind.PLAYER, player.getUUID(), player.serverLevel(), player.blockPosition());
    }

    private static ChestBlockEntity placedChest(GameTestHelper helper, ServerPlayer player, int x) {
        var pos = new BlockPos(x, 2, 2);
        helper.setBlock(pos.below(), Blocks.STONE);
        BlockPos support = helper.absolutePos(pos.below());
        var stack = new ItemStack(Items.CHEST);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.upFromBottomCenterOf(support, 1.0), Direction.UP, support, false);
        helper.assertTrue(stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                "D4C_ALLOCATION_NATIVE_PLACEMENT_CONTROL");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        storageTick(helper);
        return chestAt(helper, pos, true);
    }

    private static ChestBlockEntity chestAt(GameTestHelper helper, BlockPos pos, boolean alreadyPlaced) {
        if (!alreadyPlaced) {
            helper.setBlock(pos, Blocks.CHEST);
        }
        if (helper.getLevel().getBlockEntity(helper.absolutePos(pos)) instanceof ChestBlockEntity chest) {
            return chest;
        }
        throw new AssertionError("D4C_ALLOCATION_CHEST_FIXTURE " + pos);
    }

    private static void store(GameTestHelper helper, ServerPlayer holder, ChestBlockEntity chest, int slot, ItemStack stack) {
        holder.getInventory().setItem(0, ItemStack.EMPTY);
        D4CCorpseEvents.scan(holder);
        chest.setItem(slot, stack);
        storageTick(helper);
    }

    private static void storageTick(GameTestHelper helper) {
        D4CCorpseStorage.afterLevelTick(new LevelTickEvent.Post(() -> true, helper.getLevel()));
    }

    private static int give(ServerPlayer player, Item part, int count) {
        int[] accepted = {0};
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(2)
                .withSuppressedOutput().withCallback((success, result) -> accepted[0] = success ? result : 0),
                "give @s " + D4CSaintCorpse.id(part) + " " + count);
        return accepted[0];
    }

    private static void creativeSlot(ServerPlayer player, int slot, ItemStack stack) {
        player.connection.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(slot, stack));
    }
}
