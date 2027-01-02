package rotp.addons.heavensdoor;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.ChatFormatting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.heavensdoor.entity.HeavensDoorStandEntity;
import rotp.addons.heavensdoor.item.PageData;
import rotp.addons.heavensdoor.item.PageItem;
import rotp.addons.heavensdoor.network.BookStateSyncPayload;
import rotp.addons.heavensdoor.state.BookCommandLeaseService;
import rotp.addons.heavensdoor.state.BookCommandSessionService;
import rotp.addons.heavensdoor.state.BookCommandState;
import rotp.addons.heavensdoor.state.BookState;
import rotp.addons.heavensdoor.state.BookStateService;
import rotp.addons.heavensdoor.state.PageOwnerSavedData;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.gametest.NoGameTestChunkMargin;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(HeavensDoorAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeavensDoorPageLifetimeGameTests {
    private HeavensDoorPageLifetimeGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void tornPageTooltipKeepsTargetNameComponent(GameTestHelper helper) {
        ServerPlayer owner = owner(helper, "HdPageName");
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        try {
            owner.setPos(target.position().add(-2.0D, 0.0D, 0.0D));
            tear(helper, owner, target);
            ItemStack page = takePage(helper, owner);
            Component defaultName = pageTooltipName(helper, roundTripPage(helper, page));
            helper.assertTrue(defaultName.getContents() instanceof TranslatableContents translation
                            && translation.getKey().equals(EntityType.COW.getDescriptionId()),
                    "Torn page tooltip lost the default entity translation key");
            assertLegacyPageName(helper, page, target);

            target.setCustomName(Component.literal(EntityType.COW.getDescriptionId())
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
            tear(helper, owner, target);
            Component customName = pageTooltipName(helper, roundTripPage(helper, takePage(helper, owner)));
            helper.assertTrue(customName.getContents().equals(target.getDisplayName().getContents())
                            && customName.getStyle().isBold()
                            && target.getDisplayName().getStyle().getColor().equals(customName.getStyle().getColor()),
                    "Torn page tooltip changed the styled literal target name");

            target.setCustomName(Component.literal("x".repeat(4097)));
            tear(helper, owner, target);
            Component oversized = pageTooltipName(helper, roundTripPage(helper, takePage(helper, owner)));
            helper.assertTrue(oversized.equals(target.getType().getDescription()),
                    "Oversized torn page target name did not fall back to the translated entity type");
            helper.succeed();
        }
        finally {
            target.discard();
            disconnect(owner);
        }
    }

    private static ItemStack roundTripPage(GameTestHelper helper, ItemStack page) {
        var registries = helper.getLevel().registryAccess();
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        ItemStack saved = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, page).getOrThrow()).getOrThrow();
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            ItemStack.STREAM_CODEC.encode(buffer, saved);
            ItemStack received = ItemStack.STREAM_CODEC.decode(buffer);
            helper.assertTrue(!buffer.isReadable() && PageItem.data(page).equals(PageItem.data(received)),
                    "Torn page persistence or item synchronization altered its data");
            return received;
        }
        finally {
            buffer.release();
        }
    }

    private static Component pageTooltipName(GameTestHelper helper, ItemStack page) {
        List<Component> tooltip = new ArrayList<>();
        page.getItem().appendHoverText(page, Item.TooltipContext.EMPTY, tooltip, TooltipFlag.NORMAL);
        helper.assertTrue(tooltip.size() == 1
                        && tooltip.getFirst().getContents() instanceof TranslatableContents translation
                        && translation.getKey().equals("rotp_hd.page.current_player")
                        && translation.getArgs().length == 1,
                "Torn page tooltip lost its translation or target argument");
        Object argument = ((TranslatableContents) tooltip.getFirst().getContents()).getArgs()[0];
        helper.assertTrue(argument instanceof Component, "Torn page flattened its target name before client translation");
        return (Component) argument;
    }

    private static void assertLegacyPageName(GameTestHelper helper, ItemStack page, Cow target) {
        PageData current = PageItem.data(page);
        String oldName = EntityType.COW.getDescriptionId();
        CompoundTag oldSave = new CompoundTag();
        oldSave.putUUID("target", current.targetUuid());
        oldSave.putUUID("creator", current.creatorUuid());
        oldSave.putString("dimension", current.dimension().toString());
        oldSave.putLong("generation", current.generation());
        oldSave.putString("target_name", oldName);
        PageData saved = PageData.CODEC.parse(NbtOps.INSTANCE, oldSave).getOrThrow();

        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            buffer.writeUUID(current.targetUuid());
            buffer.writeUUID(current.creatorUuid());
            buffer.writeResourceLocation(current.dimension());
            buffer.writeVarLong(current.generation());
            buffer.writeUtf(oldName, 128);
            buffer.writeVarInt(123);
            PageData received = PageData.STREAM_CODEC.decode(buffer);
            helper.assertTrue(received.equals(saved) && BookStateService.pageMatches(target, received)
                            && buffer.readVarInt() == 123 && !buffer.isReadable(),
                    "Legacy torn page codecs altered its binding or wire boundary");
            ItemStack legacy = page.copy();
            legacy.set(HeavensDoorAddon.PAGE_DATA.get(), received);
            helper.assertTrue(pageTooltipName(helper, legacy).equals(Component.literal(oldName)),
                    "Legacy torn page interpreted saved text as a translation key");
        }
        finally {
            buffer.release();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void tornPagesSurviveCloseTimeoutAndRangeThenReturn(GameTestHelper helper) {
        ServerPlayer owner = owner(helper, "hd-pages-return");
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        owner.setPos(target.position().add(-2.0D, 0.0D, 0.0D));
        float health = target.getMaxHealth();
        double gravity = target.getAttributeValue(Attributes.GRAVITY);
        tear(helper, owner, target);
        ItemStack page = takePage(helper, owner);
        owner.setItemInHand(InteractionHand.MAIN_HAND, page);
        BookState state = HeavensDoorAddon.bookState(target);
        assertTorn(helper, target, page, health, gravity);
        helper.assertTrue(BookStateService.clear(target), "Explicit close must close the book");
        helper.assertTrue(!state.active(), "Explicit close kept the book active");
        assertTorn(helper, target, page, health, gravity);
        ((PageItem) page.getItem()).inventoryTick(page, owner.level(), owner, 0, true);
        helper.assertTrue(!page.isEmpty(), "Closed book deleted its page item");

        helper.assertTrue(BookStateService.markFromHit(HeavensDoorAddon.controller(owner), target),
                "Recast after close failed");
        // Shorten only the temporary fixture deadline; the production tick expires it.
        state.mark(owner.getUUID(), target.getUUID(), target.level().dimension().location(),
                target.level().getGameTime() + 1L, state.bookAmplifier());
        helper.runAfterDelay(3L, () -> {
            try {
                BookStateService.tick(target);
                helper.assertTrue(!state.active(), "Book deadline did not expire");
                assertTorn(helper, target, page, health, gravity);
                helper.assertTrue(BookStateService.markFromHit(HeavensDoorAddon.controller(owner), target),
                        "Recast after timeout failed");
                owner.setPos(target.position().add(30.0D, 0.0D, 0.0D));
                BookStateService.tick(target);
                helper.assertTrue(state.active(), "The writer's distance closed the book; 1.16 had no such rule");
                assertTorn(helper, target, page, health, gravity);
                helper.assertTrue(!BookStateService.returnHeldPage(owner), "Out-of-range return was accepted");
                owner.setPos(target.position().add(-2.0D, 0.0D, 0.0D));
                helper.assertTrue(BookStateService.clear(target) && !state.active(), "Explicit close must close the book");

                Cow foreign = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 2);
                foreign.setItemInHand(InteractionHand.MAIN_HAND, page.copy());
                helper.assertTrue(!BookStateService.returnHeldPage(foreign), "Foreign holder returned another creator's page");
                foreign.discard();
                helper.assertTrue(BookStateService.returnHeldPage(owner), "Creator could not return page after book closure");
                helper.assertTrue(page.isEmpty(), "Returned item was not consumed");
                assertRestored(helper, target, health, gravity);
                helper.succeed();
            }
            finally {
                target.discard();
                disconnect(owner);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40)
    public static void unloadedTargetsKeepLowHealthPagesButReconcileDeathRevocation(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper,
                () -> unloadedTargetsKeepLowHealthPagesButReconcileDeathRevocationInLoadedArea(helper));
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40,
            batch = "hd_chunk_border")
    public static void unloadedTargetsKeepLowHealthPagesButReconcileDeathRevocationAcrossAChunkBorder(
            GameTestHelper helper) {
        HeavensDoorAwayHelper away = new HeavensDoorAwayHelper(helper, 8);
        HeavensDoorGameTestArea.whenLoaded(away,
                () -> unloadedTargetsKeepLowHealthPagesButReconcileDeathRevocationInLoadedArea(away));
    }

    private static void unloadedTargetsKeepLowHealthPagesButReconcileDeathRevocationInLoadedArea(
            GameTestHelper helper) {
        ServerPlayer owner = owner(helper, "hd-pages-revoke");
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        try {
            owner.setPos(target.position().add(-2.0D, 0.0D, 0.0D));
            float health = target.getMaxHealth();
            double gravity = target.getAttributeValue(Attributes.GRAVITY);
            tear(helper, owner, target);
            ItemStack page = takePage(helper, owner);
            owner.setItemInHand(InteractionHand.MAIN_HAND, page);
            CompoundTag unloaded = unload(helper, target);
            long pageEpoch = HeavensDoorAddon.bookState(target).pageOwnerEpoch();
            owner.setGameMode(GameType.CREATIVE);
            owner.setHealth(owner.getMaxHealth() * 0.25F);
            BookStateService.tickPageOwner(owner);
            helper.assertTrue(PageOwnerSavedData.get(owner.getServer()).matches(owner.getUUID(), pageEpoch),
                    "Creative low health incorrectly revoked pages");
            owner.setGameMode(GameType.SURVIVAL);
            BookStateService.tickPageOwner(owner);
            reloadRevocations(helper);
            target = reload(helper, unloaded);
            assertTorn(helper, target, page, health, gravity);
            ((PageItem) page.getItem()).inventoryTick(page, owner.level(), owner, 0, true);
            helper.assertTrue(!page.isEmpty(), "Low health incorrectly revoked a page after target reload");

            owner.setHealth(owner.getMaxHealth());
            tear(helper, owner, target);
            page = takePage(helper, owner);
            owner.setItemInHand(InteractionHand.MAIN_HAND, page);
            unloaded = unload(helper, target);
            ItemStack oldPage = page.copy();
            owner.hurt(owner.damageSources().genericKill(), Float.MAX_VALUE);
            helper.assertTrue(!owner.isAlive(), "Fixture owner did not actually die");
            reloadRevocations(helper);
            target = reload(helper, unloaded);
            assertRestored(helper, target, health, gravity);
            ((PageItem) oldPage.getItem()).inventoryTick(oldPage, target.level(), target, 0, true);
            helper.assertTrue(oldPage.isEmpty(), "Death-revoked page survived target reload");
            helper.succeed();
        }
        finally {
            target.discard();
            disconnect(owner);
        }
    }

    /** King Crimson's Epitaph and every other rewind of a living body go by EntityStateRestore. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void aBodyPutBackToBeforeItsFirstPageIsWhole(GameTestHelper helper) {
        ServerPlayer owner = owner(helper, "hd-pages-body");
        ServerPlayer reader = owner(helper, "hd-pages-reader");
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        try {
            for (LivingEntity target : List.of(cow, reader)) {
                owner.setPos(target.position().add(-2.0D, 0.0D, 0.0D));
                helper.assertTrue(!target.hasData(HeavensDoorAddon.BOOK_STATE), "Fixture: " + target + " was a book before");
                target.setHealth(target.getMaxHealth());
                float health = target.getHealth();
                double gravity = target.getAttributeValue(Attributes.GRAVITY);
                EntityStateRestore.Snapshot before = EntityStateRestore.capture(target);

                tear(helper, owner, target);
                helper.assertTrue(target.getMaxHealth() < health && target.getAttributeValue(Attributes.GRAVITY) < gravity
                        && target.hasEffect(HeavensDoorAddon.FORGOT_SECOND_HAND), "Fixture: the page took nothing from " + target);
                EntityStateRestore.restore(target, before, ProofItems.STAY);

                helper.assertTrue(!target.hasData(HeavensDoorAddon.BOOK_STATE)
                                && !target.hasEffect(HeavensDoorAddon.FORGOT_SECOND_HAND),
                        target + " put back to before its first page still misses one");
                helper.assertTrue(target.getMaxHealth() == health && target.getHealth() == health
                                && target.getAttributeValue(Attributes.GRAVITY) == gravity,
                        target + " put back to before its first page has " + target.getHealth() + " of " + target.getMaxHealth()
                                + " health and " + target.getAttributeValue(Attributes.GRAVITY) + " gravity instead of "
                                + health + " and " + gravity);
            }
            helper.succeed();
        }
        finally {
            cow.discard();
            disconnect(reader);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40)
    public static void clientsLearnThatABodyWasPutBackToBeforeItsFirstBook(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper, () -> {
            ServerPlayer owner = owner(helper, "hd-told-writer");
            ServerPlayer reader = owner(helper, "hd-told-reader");
            Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
            try {
                helper.assertTrue(BookCommandLeaseService.toggleBehavior(cow, owner)
                        && BookCommandLeaseService.toggleCombat(cow, reader, owner), "Fixture: the commands were refused");
                int goals = cow.goalSelector.getAvailableGoals().size();
                for (LivingEntity target : List.of(cow, reader)) {
                    owner.setPos(target.position().add(-2.0D, 0.0D, 0.0D));
                    helper.assertTrue(!target.hasData(HeavensDoorAddon.BOOK_STATE), "Fixture: " + target + " was a book before");
                    watch(helper, owner, target);
                    EntityStateRestore.Snapshot before = EntityStateRestore.capture(target);
                    tear(helper, owner, target);
                    helper.assertTrue(BookCommandSessionService.issue(owner, target) != null, "Fixture: no page opened");
                    for (ServerPlayer client : clientsOf(owner, target)) {
                        List<BookStateSyncPayload> told = toldOf(client, target);
                        helper.assertTrue(!told.isEmpty() && told.getLast().active() && told.getLast().pageCount() == 1,
                                "Fixture: " + client + " was not told of the book on " + target + ": " + told);
                        sentTo(client).clear();
                    }

                    EntityStateRestore.restore(target, before, ProofItems.STAY);

                    helper.assertTrue(!target.hasData(HeavensDoorAddon.BOOK_STATE), target + " kept its book");
                    for (ServerPlayer client : clientsOf(owner, target)) {
                        List<BookStateSyncPayload> told = toldOf(client, target);
                        helper.assertTrue(!told.isEmpty() && !told.getLast().active() && told.getLast().pageCount() == 0,
                                client + " still sees the book the rewind took from " + target + ": " + told);
                    }
                    helper.assertTrue(!owner.getPersistentData().contains("rotp_hd.BookCommandSession"),
                            "The writer's page on " + target + " outlived the book");
                }
                BookCommandLeaseService.tickSubject(cow);
                BookCommandState commands = HeavensDoorAddon.bookCommandState(cow);
                helper.assertTrue(commands.combatActive() && commands.behaviorActive()
                                && cow.goalSelector.getAvailableGoals().size() == goals,
                        "Commands written before the moment gone back to went with the book");
                helper.succeed();
            }
            finally {
                cow.discard();
                disconnect(reader);
                disconnect(owner);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = HeavensDoorGameTestArea.WAIT_TEST_TICKS + 40)
    public static void clientsLearnTheBookABodyIsPutBackTo(GameTestHelper helper) {
        HeavensDoorGameTestArea.whenLoaded(helper, () -> {
            ServerPlayer owner = owner(helper, "hd-back-writer");
            ServerPlayer reader = owner(helper, "hd-back-reader");
            Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
            try {
                owner.setPos(cow.position().add(-2.0D, 0.0D, 0.0D));
                reader.setPos(cow.position().add(-2.0D, 0.0D, 1.5D));
                for (LivingEntity target : List.of(cow, reader)) {
                    watch(helper, owner, target);
                    BookStateService.markFromHit(HeavensDoorAddon.controller(owner), target);
                    EntityStateRestore.Snapshot open = EntityStateRestore.capture(target);
                    helper.assertTrue(BookStateService.clear(target), "Fixture: no book to close");
                    EntityStateRestore.Snapshot closed = EntityStateRestore.capture(target);
                    tear(helper, owner, target);
                    putBackAndAssertToldOnce(helper, owner, target, closed, false);
                    putBackAndAssertToldOnce(helper, owner, target, open, true);
                }
                helper.succeed();
            }
            finally {
                cow.discard();
                disconnect(reader);
                disconnect(owner);
            }
        });
    }

    private static void putBackAndAssertToldOnce(GameTestHelper helper, ServerPlayer owner, LivingEntity target,
            EntityStateRestore.Snapshot snapshot, boolean active) {
        clientsOf(owner, target).forEach(client -> sentTo(client).clear());
        EntityStateRestore.restore(target, snapshot, ProofItems.STAY);
        // in this very tick: the next one's tracking drops the watcher again
        for (int tick = 0; tick < 3; tick++) {
            helper.getLevel().tickNonPassenger(target);
        }
        helper.assertTrue(HeavensDoorAddon.bookState(target).active() == active,
                "Fixture: the book of " + target + " is not the one of that moment");
        for (ServerPlayer client : clientsOf(owner, target)) {
            List<BookStateSyncPayload> told = toldOf(client, target);
            helper.assertTrue(told.size() == 1 && told.getFirst().active() == active && told.getFirst().pageCount() == 0,
                    client + " must be told once that the book of " + target + " is " + (active ? "open" : "closed")
                            + " again, and was told " + told);
        }
    }

    // the writer watches; a player's own client is told too
    private static List<ServerPlayer> clientsOf(ServerPlayer owner, LivingEntity target) {
        return target instanceof ServerPlayer player ? List.of(owner, player) : List.of(owner);
    }

    // a mock client acknowledges no chunks, so no tracker takes it by itself
    private static void watch(GameTestHelper helper, ServerPlayer watcher, LivingEntity target) {
        ChunkMap.TrackedEntity tracked = helper.getLevel().getChunkSource().chunkMap.entityMap.get(target.getId());
        helper.assertTrue(tracked != null, "Fixture: " + target + " is not tracked");
        tracked.seenBy.add(watcher.connection);
    }

    private static Queue<Object> sentTo(ServerPlayer client) {
        return ((EmbeddedChannel) client.connection.getConnection().channel()).outboundMessages();
    }

    private static boolean isBookOf(Object packet, LivingEntity target) {
        return packet instanceof ClientboundCustomPayloadPacket custom
                && custom.payload() instanceof BookStateSyncPayload book && book.entityId() == target.getId();
    }

    private static List<BookStateSyncPayload> toldOf(ServerPlayer client, LivingEntity target) {
        return sentTo(client).stream().filter(packet -> isBookOf(packet, target))
                .map(packet -> (BookStateSyncPayload) ((ClientboundCustomPayloadPacket) packet).payload()).toList();
    }

    private static void tear(GameTestHelper helper, ServerPlayer owner, LivingEntity target) {
        HeavensDoorStandEntity stand = HeavensDoorAddon.controller(owner);
        helper.assertTrue(stand != null, "Missing summoned Heaven's Door");
        BookStateService.markFromHit(stand, target);
        helper.assertTrue(BookStateService.tearPage(owner, target), "Production page extraction failed");
    }

    private static ItemStack takePage(GameTestHelper helper, ServerPlayer owner) {
        for (int slot = 0; slot < owner.getInventory().getContainerSize(); slot++) {
            if (PageItem.data(owner.getInventory().getItem(slot)) != null) {
                return owner.getInventory().removeItem(slot, 1);
            }
        }
        helper.fail("Production tear did not produce a real page item");
        return ItemStack.EMPTY;
    }

    private static void assertTorn(GameTestHelper helper, Cow target, ItemStack page, float health, double gravity) {
        helper.assertTrue(HeavensDoorAddon.bookState(target).pageCount() == 1
                        && BookStateService.pageMatches(target, PageItem.data(page)),
                "Book lifetime invalidated the durable page binding");
        helper.assertTrue(Math.abs(target.getMaxHealth() - (health - 0.5F)) < 0.0001F
                        && Math.abs(target.getAttributeValue(Attributes.GRAVITY) - (gravity - 0.001D)) < 0.00001D
                        && target.hasEffect(HeavensDoorAddon.FORGOT_SECOND_HAND),
                "Book lifetime removed page modifiers or forgotten action");
        helper.assertTrue(!LivingHandUseBlockers.canUseHand(target, InteractionHand.OFF_HAND)
                        && LivingHandUseBlockers.canUseHand(target, InteractionHand.MAIN_HAND),
                "A gun must not fire from the forgotten second hand, and only from the first");
    }

    private static void assertRestored(GameTestHelper helper, Cow target, float health, double gravity) {
        helper.assertTrue(HeavensDoorAddon.bookState(target).pageCount() == 0
                        && Math.abs(target.getMaxHealth() - health) < 0.0001F
                        && Math.abs(target.getAttributeValue(Attributes.GRAVITY) - gravity) < 0.00001D
                        && !target.hasEffect(HeavensDoorAddon.FORGOT_SECOND_HAND),
                "Page revocation/return did not restore target: pages="
                        + HeavensDoorAddon.bookState(target).pageCount()
                        + ", maxHealth=" + target.getMaxHealth() + "/" + health
                        + ", gravity=" + target.getAttributeValue(Attributes.GRAVITY) + "/" + gravity
                        + ", forgot=" + target.hasEffect(HeavensDoorAddon.FORGOT_SECOND_HAND));
        helper.assertTrue(LivingHandUseBlockers.canUseHand(target, InteractionHand.OFF_HAND),
                "The remembered second hand fires no gun");
    }

    private static CompoundTag unload(GameTestHelper helper, Cow target) {
        CompoundTag saved = new CompoundTag();
        helper.assertTrue(target.save(saved), "Target NBT save failed");
        target.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.assertTrue(helper.getLevel().getEntity(target.getUUID()) == null, "Fixture target is still loaded");
        return saved;
    }

    private static Cow reload(GameTestHelper helper, CompoundTag saved) {
        Entity entity = EntityType.loadEntityRecursive(saved, helper.getLevel(), loaded -> loaded);
        helper.assertTrue(entity instanceof Cow, "Target NBT reload failed");
        Cow target = (Cow) entity;
        helper.assertTrue(helper.getLevel().addFreshEntity(target), "Reloaded target could not join level");
        BookStateService.tick(target);
        return target;
    }

    private static void reloadRevocations(GameTestHelper helper) {
        PageOwnerSavedData data = PageOwnerSavedData.get(helper.getLevel().getServer());
        CompoundTag saved = data.save(new CompoundTag(), helper.getLevel().registryAccess());
        helper.getLevel().getServer().overworld().getDataStorage().set("rotp_hd_page_owners",
                PageOwnerSavedData.load(saved, helper.getLevel().registryAccess()));
    }

    private static ServerPlayer owner(GameTestHelper helper, String name) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        StandPower power = StandPower.get(player);
        helper.assertTrue(power != null, "Fixture owner has no Stand power");
        power.setStand(HeavensDoorAddon.HEAVENS_DOOR.get());
        helper.assertTrue(HeavensDoorAddon.HEAVENS_DOOR.get().summon(player, power),
                "Fixture owner could not summon Heaven's Door");
        power.getSummonedStandEntity().summonLockTicks = 0;
        return player;
    }

    private static void disconnect(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        if (power != null && power.hasPower()) {
            power.getPowerType().forceUnsummon(player, power);
        }
        player.connection.disconnect(Component.literal("Heaven's Door page lifetime GameTest complete"));
    }
}
