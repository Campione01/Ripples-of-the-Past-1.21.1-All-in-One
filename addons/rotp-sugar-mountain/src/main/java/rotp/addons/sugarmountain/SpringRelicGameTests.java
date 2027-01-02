package rotp.addons.sugarmountain;

import static rotp.addons.sugarmountain.SpringTrialGameTests.answer;
import static rotp.addons.sugarmountain.SpringTrialGameTests.source;
import static rotp.addons.sugarmountain.SpringTrialGameTests.visitor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CConfig;
import rotp.addons.d4c.D4CCorpseEvents;
import rotp.addons.d4c.D4CCorpseFinderService;
import rotp.addons.d4c.D4CCorpseRegistry;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpringRelicGameTests {
    private SpringRelicGameTests() {}

    @GameTest(template = "empty", batch = "sugar_relics")
    public static void worldSpringUsesRegistryCustody(GameTestHelper h) {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            h.succeed();
            return;
        }
        var server = h.getLevel().getServer();
        boolean previous = D4CCorpseRegistry.enforced(server);
        try (var scope = D4CCorpseRegistry.enforceForGameTest()) {
            h.assertTrue(D4CCorpseRegistry.enforced(server), "This case requires D4C uniqueness enabled");
            runWithD4C(h);
        }
        h.assertTrue(previous == D4CCorpseRegistry.enforced(server), "Enforcement leaked beyond this trial");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_chests_first")
    public static void chestsBeforeSpringLeaveBothRelics(GameTestHelper h) {
        if (!SpringRelics.loaded()) {
            h.succeed();
            return;
        }
        var player = visitor(h, "ChestFirst");
        var registry = D4CCorpseRegistry.get(player.server);
        var issued = new ArrayList<ItemStack>();
        var tables = List.of("minecraft:chests/ruined_portal", "minecraft:chests/ruined_portal",
                "minecraft:chests/ancient_city", "minecraft:chests/bastion_treasure",
                "minecraft:chests/pillager_outpost", "minecraft:chests/desert_pyramid",
                "minecraft:chests/jungle_temple", "minecraft:chests/abandoned_mineshaft", "rotp_d4c:chests/devil_palm");
        try (var ignored = D4CCorpseRegistry.enforceForGameTest()) {
            var spring = TagKey.create(Registries.ITEM, D4CAddon.id("spring_relics"));
            h.assertTrue(D4CAddon.SAINT_CORPSE_EARS.get().builtInRegistryHolder().is(spring)
                            && D4CAddon.SAINT_CORPSE_RIGHT_ARM.get().builtInRegistryHolder().is(spring),
                    "The spring must reserve both relics before any chest opens");
            issued.addAll(chest(player, "minecraft:chests/ancient_city", 1));
            h.assertTrue(issued.isEmpty(), "The city issued the spring's ears or substituted another part");
            issued.addAll(chest(player, "minecraft:chests/trial_chambers/reward_rare", 0));
            h.assertTrue(issued.isEmpty(), "The vault issued the spring's right arm or substituted another part");
            for (int i = 0; i < tables.size(); i++) {
                // Take the other eye on the second portal visit, and the head in the city.
                var loot = chest(player, tables.get(i), i == 1 ? 1 : 0);
                issued.addAll(loot);
                h.assertTrue(loot.size() == 1, "An ordinary part was skipped at " + tables.get(i));
            }
            issued.addAll(chest(player, tables.getLast(), 0));
            h.assertTrue(issued.size() == tables.size(), "The Palm could still take a spring part");
            answer(h, player, false, true);
            var treasure = player.getInventory().getItem(1);
            var trial = treasure.get(SunsetLedger.STAMP.get()).getUUID("Trial");
            for (Item part : List.of(D4CAddon.SAINT_CORPSE_EARS.get(), D4CAddon.SAINT_CORPSE_RIGHT_ARM.get())) {
                UUID token = assertAward(h, player, part, trial);
                SunsetLedger.purchase(player, player.getInventory().getItem(slot(player, part)), 1, ItemStack.EMPTY);
                registry.release(part, token);
            }
            SunsetLedger.purchase(player, treasure, treasure.getCount(), ItemStack.EMPTY);
        }
        finally {
            for (ItemStack stack : issued) registry.release(stack.getItem(), stack.get(D4CSaintCorpse.TOKEN.get()));
            player.discard();
        }
        h.succeed();
    }

    // Owner #856: whoever is under the Love Train is not taken, the tree has no fruit of theirs, and the goods are gone.
    @GameTest(template = "empty", batch = "sugar_love_train")
    public static void theLoveTrainKeepsTheVisitorFromTheTree(GameTestHelper h) {
        if (!SpringRelics.loaded()) {
            h.succeed();
            return;
        }
        ServerPlayer player = visitor(h, "Passenger");
        try {
            player.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200, 0, false, false, true));
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(player));
            SunsetLedger.grant(player, source(h), new ItemStack(Items.DIAMOND));
            SunsetLedger.get(player.server).resolveTrial(player, SunsetLedger.nextDeadline(player));
            h.assertTrue(player.isAlive() && player.getHealth() == player.getMaxHealth(), "The tree took a Love Train user");
            h.assertTrue(SpringTrial.fruits(h.getLevel(), source(h).pos()) == 0
                    && player.getInventory().countItem(Items.DIAMOND) == 0, "The fruit hangs or the goods are still there");
            player.removeEffect(D4CAddon.LOVE_TRAIN);
            EventHooks.firePlayerTickPost(player);
            h.assertTrue(player.isAlive(), "The tree came for them again");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    // R775: thorns and sunset are deaths by a Stand, not the kill command, so either costs whoever has the whole Saint's Corpse
    // one part, and without that one it kills.
    @GameTest(template = "empty", batch = "sugar_whole_corpse")
    public static void thornsAndSunsetCostWhoeverHasTheWholeCorpseOnePart(GameTestHelper h) {
        if (!SpringRelics.loaded()) {
            h.succeed();
            return;
        }
        costsOnePartAndThenKills(h, "Thorns", player -> answer(h, player, false, false));
        costsOnePartAndThenKills(h, "Sunset", player -> {
            // a portable spring's trial hangs no fruit that would outlast the test
            SunsetLedger.award(player, SunsetLedger.begin(player, source(h), false), new ItemStack(Items.DIAMOND));
            SunsetLedger.get(player.server).resolveTrial(player, SunsetLedger.nextDeadline(player));
        });
        h.succeed();
    }

    private static void costsOnePartAndThenKills(GameTestHelper h, String name, Consumer<ServerPlayer> verdict) {
        ServerPlayer holder = visitor(h, name);
        PowerClass.STAND.attachGet(holder).setStand(D4CAddon.D4C.get());
        try {
            for (Item part : D4CSaintCorpse.parts()) {
                h.assertTrue(D4CCorpseEvents.absorb(holder, new ItemStack(part)).isEmpty(), "Setup: not taken in: " + part);
            }
            h.assertTrue(SaintCorpseHolders.isStandUserWithAll(holder), "Setup: the corpse is not whole");
            // the spine's own rescue comes first, once a minute, and costs no part
            verdict.accept(holder);
            h.assertTrue(holder.getHealth() == 1.0F && fallenParts(holder).isEmpty()
                            && SaintCorpseHolders.isStandUserWithAll(holder),
                    "Setup: the spine did not answer the first " + name + ": health " + holder.getHealth());
            // each verdict falls long after the blow before it
            holder.invulnerableTime = 0;
            verdict.accept(holder);
            h.assertTrue(holder.isAlive() && D4CSaintCorpse.absorbed(holder).size() == D4CSaintCorpse.parts().size() - 1
                            && fallenParts(holder).size() == 1,
                    name + " did not cost one part: alive " + holder.isAlive() + ", in the body "
                            + D4CSaintCorpse.absorbed(holder) + ", on the ground " + fallenParts(holder));
            holder.invulnerableTime = 0;
            verdict.accept(holder);
            h.assertFalse(holder.isAlive(), name + " spared a visitor who lacks a part");
        } finally {
            fallenParts(holder).forEach(ItemEntity::discard);
            holder.discard();
        }
    }

    private static List<ItemEntity> fallenParts(ServerPlayer player) {
        return player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
    }

    private static List<ItemStack> chest(ServerPlayer player, String table, int choice) {
        var loot = player.server.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                ResourceLocation.parse(table)));
        var params = new LootParams.Builder(player.serverLevel()).withParameter(LootContextParams.ORIGIN, player.position())
                .withParameter(LootContextParams.THIS_ENTITY, player)
                .create(table.endsWith("/reward_rare") ? LootContextParamSets.VAULT : LootContextParamSets.CHEST);
        return loot.getRandomItems(params, new LegacyRandomSource(1L) {
            @Override public double nextDouble() { return 0; }
            @Override public int nextInt(int bound) { return bound == 2 ? choice : super.nextInt(bound); }
        }).stream().filter(D4CSaintCorpse::isCorpse).toList();
    }

    @GameTest(template = "empty", batch = "sugar_plain")
    public static void plainSpringGivesBothWithoutTokens(GameTestHelper h) {
        if (!SpringRelics.loaded()) {
            h.succeed();
            return;
        }
        var player = visitor(h, "PlainSpring");
        var registry = D4CCorpseRegistry.get(player.server);
        long revision = registry.revision();
        boolean unique = D4CConfig.CORPSE_UNIQUENESS.get();
        try (var ignored = D4CCorpseRegistry.enforceForGameTest()) {
            D4CConfig.CORPSE_UNIQUENESS.set(false);
            answer(h, player, false, true);
            var treasure = player.getInventory().getItem(1);
            h.assertTrue(SunsetLedger.outstanding(player) == treasure.getCount() + 2 && registry.revision() == revision,
                    "Plain relics must count toward sunset without registry issuance");
            for (Item part : List.of(D4CAddon.SAINT_CORPSE_EARS.get(), D4CAddon.SAINT_CORPSE_RIGHT_ARM.get())) {
                var stack = player.getInventory().getItem(slot(player, part));
                h.assertTrue(!stack.has(D4CSaintCorpse.TOKEN.get()) && SunsetLedger.owned(player, stack),
                        "Missing ordinary spring reward");
                SunsetLedger.purchase(player, stack, 1, ItemStack.EMPTY);
            }
            SunsetLedger.purchase(player, treasure, treasure.getCount(), ItemStack.EMPTY);
        }
        finally {
            D4CConfig.CORPSE_UNIQUENESS.set(unique);
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_finder")
    public static void finderSkipsTheSpringArm(GameTestHelper h) throws ReflectiveOperationException {
        if (!SpringRelics.loaded()) {
            h.succeed();
            return;
        }
        var player = visitor(h, "FinderFirst");
        var registry = D4CCorpseRegistry.get(player.server);
        var generator = h.getLevel().getChunkSource().getGenerator();
        var old = generator.getBiomeSource();
        var field = ChunkGenerator.class.getDeclaredField("biomeSource");
        field.setAccessible(true);
        try (var ignored = D4CCorpseRegistry.enforceForGameTest()) {
            field.set(generator, new FixedBiomeSource(h.getLevel().registryAccess().registryOrThrow(Registries.BIOME)
                    .getHolderOrThrow(Biomes.DESERT)));
            player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            D4CCorpseFinderService.requestGuidance(player);
            h.assertTrue(registry.instances(D4CAddon.SAINT_CORPSE_RIGHT_ARM.get()).isEmpty()
                            && registry.entry(D4CAddon.SAINT_CORPSE_LEFT_ARM.get()).state() == D4CCorpseRegistry.State.RESERVED,
                    "The finder must skip the Right Arm and reserve the Left Arm");
        }
        finally {
            field.set(generator, old);
            registry.release(D4CAddon.SAINT_CORPSE_HEART.get());
            registry.release(D4CAddon.SAINT_CORPSE_LEFT_ARM.get());
            player.discard();
        }
        h.succeed();
    }

    private static void runWithD4C(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var registry = D4CCorpseRegistry.get(server);
        Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
        Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
        h.assertTrue(registry.instances(ears).isEmpty() && registry.instances(arm).isEmpty(),
                "Run the spring test in an isolated world with unissued ears and right arm");
        ServerPlayer first = visitor(h, "FirstVisitor");
        try {
            answer(h, first, false, true);
            ItemStack treasure = first.getInventory().getItem(1);
            UUID trial = treasure.get(SunsetLedger.STAMP.get()).getUUID("Trial");
            UUID original = assertAward(h, first, ears, trial);
            UUID right = assertAward(h, first, arm, trial);
            h.assertTrue(!original.equals(right) && SunsetLedger.outstanding(first) == treasure.getCount() + 2,
                    "Expected exactly two distinct stamped originals");
            var notices = new ArrayList<Component>();
            var late = SpringPlayers.create(h, "LateVisitor", new Vec3(2.5, 2, 3.5), packet -> {
                if (packet instanceof ClientboundSystemChatPacket chat) notices.add(chat.content());
            });
            try {
                answer(h, late, false, true);
                var reward = late.getInventory().getItem(1);
                SunsetLedger.purchase(late, reward, reward.getCount(), ItemStack.EMPTY);
            }
            finally {
                late.discard();
            }
            runReturnAndSale(h, first, trial, original, right);
            // Only retire this isolated test's two settled tokens after the buyers have left.
            if (server instanceof net.minecraft.gametest.framework.GameTestServer) {
                registry.release(ears, original);
                registry.release(arm, right);
            }
            h.assertTrue(notices.stream().filter(Component.translatable("message.rotp_sugarmountain.relic_elsewhere")::equals)
                    .count() == 1, "The unavailable relics need one notice");
        } finally {
            first.discard();
        }
    }

    private static UUID assertAward(GameTestHelper h, ServerPlayer visitor, Item part, UUID trial) {
        var registry = D4CCorpseRegistry.get(visitor.server);
        var inventory = visitor.getInventory();
        h.assertTrue(inventory.countItem(part) == 1 && registry.instances(part).size() == 1, "Duplicate or missing part");
        ItemStack stack = inventory.items.stream().filter(s -> s.is(part)).findFirst().orElseThrow();
        var entry = registry.entry(part);
        UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
        h.assertTrue(token != null && token.equals(entry.token()) && trial.equals(entry.trial())
                && source(h).equals(entry.spring()) && visitor.getUUID().equals(entry.holder())
                && SunsetLedger.owned(visitor, stack) && token.equals(stack.get(SunsetLedger.STAMP.get()).getUUID("Relic"))
                && stack.get(SunsetLedger.STAMP.get()).getLong("Sunset") == SunsetLedger.nextDeadline(visitor),
                "Registry and physical stamp disagree");
        return token;
    }

    private static void runReturnAndSale(GameTestHelper h, ServerPlayer first, UUID trial, UUID original, UUID right) {
        var server = first.server;
        var registry = D4CCorpseRegistry.get(server);
        var ledger = SunsetLedger.get(server);
        Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
        Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
        ServerPlayer friend = visitor(h, "GiftHolder");
        CompoundTag profile;
        try {
            friend.setItemInHand(InteractionHand.MAIN_HAND, first.getInventory().removeItemNoUpdate(slot(first, ears)));
            D4CCorpseEvents.reconcileGivenCorpse(first);
            D4CCorpseEvents.reconcileGivenCorpse(friend);
            D4CCorpseEvents.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(friend));
            profile = friend.saveWithoutId(new CompoundTag());
            h.assertTrue(friend.getUUID().equals(registry.entry(ears).holder()) && trial.equals(registry.entry(ears).trial()),
                    "A gift must transfer custody without settling the trial");
        } finally {
            friend.discard();
        }
        long deadline = SunsetLedger.nextDeadline(first);
        ledger.resolveTrial(first, deadline);
        h.assertTrue(!first.isAlive() && SpringTrial.fruits(h.getLevel(), source(h).pos()) == 1
                && registry.entry(ears).state() == D4CCorpseRegistry.State.SPRING
                && registry.entry(arm).state() == D4CCorpseRegistry.State.SPRING
                && original.equals(registry.entry(ears).token()) && right.equals(registry.entry(arm).token())
                && source(h).equals(registry.entry(ears).spring()) && source(h).equals(registry.entry(arm).spring()),
                "Assimilation failed to recall the outstanding originals");
        ServerPlayer next = visitor(h, "Successor");
        ServerPlayer buyer = visitor(h, "WineBuyer");
        try {
            GlobalPos other = GlobalPos.of(source(h).dimension(), source(h).pos().east());
            h.assertTrue(registry.claimReturned(other, ears, next, UUID.randomUUID()) == null,
                    "A different spring released the original");
            answer(h, next, false, true);
            ItemStack treasure = next.getInventory().getItem(1);
            UUID nextTrial = treasure.get(SunsetLedger.STAMP.get()).getUUID("Trial");
            h.assertTrue(original.equals(assertAward(h, next, ears, nextTrial))
                    && right.equals(assertAward(h, next, arm, nextTrial))
                    && !registry.returnToSource(server, original, trial), "Reissue changed identity or accepted a stale trial");
            var returning = new ServerPlayer(server, friend.serverLevel(), friend.getGameProfile(), ClientInformation.createDefault());
            returning.connection = friend.connection;
            returning.load(profile);
            h.assertTrue(original.equals(returning.getMainHandItem().get(D4CSaintCorpse.TOKEN.get())), "Gift missing before login");
            D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(returning));
            h.assertTrue(returning.getMainHandItem().isEmpty(), "Old gift survived reissue");

            SunsetLedger.purchase(next, treasure, treasure.getCount(), ItemStack.EMPTY);
            for (Item part : java.util.List.of(ears, arm)) {
                next.getInventory().selected = slot(next, part);
                UUID token = registry.entry(part).token();
                buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE));
                h.assertTrue(FairTrade.offer(next, buyer) && FairTrade.accept(buyer, SpringTrialGameTests.pact(buyer))
                        && registry.entry(part).trial() == null && registry.entry(part).spring() == null
                        && buyer.getUUID().equals(registry.entry(part).holder())
                        && buyer.getInventory().countItem(part) == 1 && token.equals(registry.entry(part).token())
                        && !registry.returnToSource(server, token, nextTrial), "Fair trade lost or recalled the buyer's part");
                h.assertTrue(SunsetLedger.owned(next, next.getMainHandItem()), "Drink lost the seller's stamp");
                NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(next, next.getMainHandItem(), 0,
                        new ItemStack(Items.GLASS_BOTTLE)));
                next.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
                buyer.getInventory().selected++;
            }
            h.assertTrue(SunsetLedger.nextDeadline(next) == 0 && SpringTrial.fruits(h.getLevel(), source(h).pos()) == 0,
                    "Drinking both proceeds did not clear the debt and release the fruit");
        } finally {
            buyer.discard();
            next.discard();
        }
    }

    private static int slot(ServerPlayer player, Item part) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) {
            if (inventory.getItem(i).is(part)) return i;
        }
        throw new AssertionError("Missing part " + part);
    }
}
