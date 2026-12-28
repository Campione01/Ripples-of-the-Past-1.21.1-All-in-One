package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CSpringGameTests {
    private static final UUID TRIAL = new UUID(775L, 1L);
    private static final UUID NEXT_TRIAL = new UUID(775L, 2L);

    private D4CSpringGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_spring")
    public static void offlineGiftReturnsToItsSpringAndASettledTradeStands(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var server = helper.getLevel().getServer();
            GlobalPos source = spring(helper);
            Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
            var winner = D4CCorpseTestPlayers.silent(helper, "SpringWinner", new Vec3(1.5, 2, 1.5));
            var friend = D4CCorpseTestPlayers.silent(helper, "SpringFriend", new Vec3(3.5, 2, 1.5));
            UUID token = issue(helper, registry, winner, ears);
            ItemStack gift = winner.getInventory().removeItemNoUpdate(0);
            D4CCorpseEvents.scan(winner);
            friend.getInventory().setItem(0, gift);
            D4CCorpseEvents.scan(friend);
            D4CCorpseEvents.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(friend));
            ItemStack old = friend.getInventory().getItem(0).copy();
            helper.assertTrue(winner.getInventory().isEmpty() && registry.activeStack(old)
                            && token.equals(old.get(D4CSaintCorpse.TOKEN.get()))
                            && friend.getUUID().equals(registry.entry(ears).holder()),
                    "D4C_SPRING_GIFT_CHANGED_IDENTITY");
            CompoundTag saved = friend.saveWithoutId(new CompoundTag());
            friend.discard();

            try {
                var loaded = reload(server, registry);
                helper.assertTrue(loaded.activeStack(old) && !loaded.settleTrade(token, NEXT_TRIAL)
                                && !loaded.returnToSource(server, token, NEXT_TRIAL) && loaded.activeStack(old),
                        "D4C_SPRING_UNRELATED_TRIAL");
                helper.assertTrue(loaded.returnToSource(server, token, TRIAL) && !loaded.activeStack(old),
                        "D4C_SPRING_OFFLINE_RECALL");

                var held = reload(server, loaded);
                assertAtSpring(helper, held, ears, token);
                var next = D4CCorpseTestPlayers.silent(helper, "SpringNext", new Vec3(5.5, 2, 1.5));
                // A spare ordinary slot must not make a spring-held part issuable.
                helper.assertTrue(held.setLimit(ears, 2), "D4C_SPRING_QUOTA_FIXTURE");
                helper.assertTrue(!held.returnToSource(server, token, TRIAL)
                                && held.claimReturned(source, ears, next, TRIAL) == null
                                && !held.allocateFromExternal(new ItemStack(ears), next)
                                && held.issueAtSpring(source, ears, next, NEXT_TRIAL) == null,
                        "D4C_SPRING_DUPLICATE_RECALL_OR_ISSUE");
                GlobalPos other = GlobalPos.of(source.dimension(), source.pos().east());
                GlobalPos otherWorld = GlobalPos.of(Level.NETHER, source.pos());
                helper.assertTrue(held.claimReturned(other, ears, next, NEXT_TRIAL) == null
                                && held.claimReturned(otherWorld, ears, next, NEXT_TRIAL) == null
                                && next.getInventory().isEmpty(), "D4C_SPRING_WRONG_SOURCE");
                helper.assertTrue(token.equals(held.claimReturned(source, ears, next, NEXT_TRIAL))
                                && held.claimReturned(source, ears, next, NEXT_TRIAL) == null
                                && !held.returnToSource(server, token, TRIAL) && !held.activeStack(old),
                        "D4C_SPRING_REAWARD_ONCE");
                assertCarried(helper, held, next, ears, token);

                // Restore the saved profile only after another player has the same token at a newer version.
                var returning = restore(friend, saved);
                helper.assertTrue(ItemStack.matches(old, returning.getInventory().getItem(0)),
                        "D4C_SPRING_SAVED_GIFT_MISSING");
                D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(returning));
                helper.assertTrue(returning.getInventory().isEmpty()
                                && !D4CSaintCorpse.hasPart(returning, D4CSaintCorpse.id(ears)),
                        "D4C_SPRING_OLD_GIFT_OR_REPLICA_SURVIVED_LOGIN");
                D4CCorpseEvents.scan(next);
                assertCarried(helper, held, next, ears, token);
                helper.assertTrue(held.settleTrade(token, NEXT_TRIAL), "D4C_SPRING_TRADE_REFUSED");
                var settled = reload(server, held);
                helper.assertTrue(!settled.returnToSource(server, token, NEXT_TRIAL)
                                && settled.entry(ears).trial() == null && settled.entry(ears).spring() == null
                                && !settled.activeStack(old), "D4C_SPRING_SETTLED_TRADE_RECALLED");
                assertCarried(helper, settled, next, ears, token);
            } finally {
                server.overworld().getDataStorage().set(D4CCorpseRegistry.NAME, registry);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_spring")
    public static void springResumesAnUnsavedClaimOnce(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var server = helper.getLevel().getServer();
            Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
            var first = D4CCorpseTestPlayers.silent(helper, "SpringFirst", new Vec3(1.5, 2, 1.5));
            UUID token = issue(helper, registry, first, arm);
            helper.assertTrue(registry.returnToSource(server, token, TRIAL), "D4C_SPRING_RESUME_RECALL");
            var next = D4CCorpseTestPlayers.silent(helper, "SpringResume", new Vec3(3.5, 2, 1.5));
            CompoundTag beforeClaim = next.saveWithoutId(new CompoundTag());
            helper.assertTrue(token.equals(registry.claimReturned(spring(helper), arm, next, NEXT_TRIAL)),
                    "D4C_SPRING_RESUME_CLAIM");
            assertCarried(helper, registry, next, arm, token);
            ItemStack unsaved = next.getInventory().getItem(0).copy();
            // Simulate a crash between the registry save and the next player save. No logout scan ran.
            next.discard();
            try {
                var loaded = reload(server, registry);
                var returning = restore(next, beforeClaim);
                helper.assertTrue(returning.getInventory().isEmpty() && loaded.activeStack(unsaved),
                        "D4C_SPRING_RESUME_SAVE_ORDER");
                D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(returning));
                assertCarried(helper, loaded, returning, arm, token);
                ItemStack resumed = returning.getInventory().getItem(0).copy();
                helper.assertTrue(!loaded.activeStack(unsaved) && loaded.activeStack(resumed)
                                && NEXT_TRIAL.equals(loaded.entry(arm).trial()), "D4C_SPRING_RESUME_STALE_VERSION");
                D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(returning));
                assertCarried(helper, loaded, returning, arm, token);
                helper.assertTrue(loaded.activeStack(resumed) && returning.getInventory()
                                .countItem(D4CAddon.SAINT_CORPSE_REPLICA.get()) == 0, "D4C_SPRING_RESUME_REDELIVERED");
            } finally {
                server.overworld().getDataStorage().set(D4CCorpseRegistry.NAME, registry);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_spring")
    public static void springRecallLeavesOtherAbsorbedPartsInPlace(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "SpringBody", new Vec3(1.5, 2, 1.5));
            Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
            Item spine = D4CAddon.SAINT_CORPSE_SPINE.get();
            UUID token = issue(helper, registry, player, arm);
            player.getInventory().setItem(1, new ItemStack(spine));
            D4CCorpseEvents.scan(player);
            UUID spineToken = registry.entry(spine).token();
            D4CCorpseEvents.absorb(player, player.getInventory().getItem(0));
            D4CCorpseEvents.absorb(player, player.getInventory().getItem(1));
            helper.assertTrue(registry.entry(arm).state() == State.ABSORBED && spineToken != null
                            && registry.entry(spine).state() == State.ABSORBED
                            && D4CSaintCorpse.absorbed(player).size() == 2, "D4C_SPRING_ABSORB_FIXTURE");
            helper.assertTrue(registry.returnToSource(player.server, token, TRIAL), "D4C_SPRING_ABSORBED_RECALL");
            D4CCorpseEvents.scan(player);
            assertAtSpring(helper, registry, arm, token);
            helper.assertTrue(D4CSaintCorpse.absorbed(player).equals(Set.of(D4CSaintCorpse.id(spine)))
                            && spineToken.equals(registry.entry(spine).token())
                            && registry.entry(spine).state() == State.ABSORBED
                            && player.getUUID().equals(registry.entry(spine).holder()) && player.getInventory().isEmpty(),
                    "D4C_SPRING_ABSORBED_REMAINDER");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_spring")
    public static void springRecallUnpacksNineOriginalsExactlyOnce(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "SpringCraft", new Vec3(1.5, 2, 1.5));
            Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
            UUID token = issue(helper, registry, player, ears);
            Map<Item, UUID> others = new LinkedHashMap<>();
            List<ItemStack> eyes = new ArrayList<>();
            List<ItemStack> ingredients = new ArrayList<>();
            ingredients.add(player.getInventory().removeItemNoUpdate(0));
            for (Item part : D4CSaintCorpse.parts()) {
                if (part == ears) continue;
                ItemStack stack = new ItemStack(part);
                helper.assertTrue(registry.allocateFromExternal(stack, player) && stack.has(D4CSaintCorpse.TOKEN.get()),
                        "D4C_SPRING_ASSEMBLY_INPUT " + part);
                others.put(part, stack.get(D4CSaintCorpse.TOKEN.get()));
                if (D4CSaintCorpse.isEye(part)) eyes.add(stack);
                else ingredients.add(stack);
            }
            ItemStack bundle = new ItemStack(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
            helper.assertTrue(registry.assemble(eyes, bundle, player, player.serverLevel(), player.blockPosition()) != null,
                    "D4C_SPRING_ASSEMBLE_EYES");
            ingredients.add(bundle);
            ItemStack full = new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get());
            helper.assertTrue(registry.assemble(ingredients, full, player, player.serverLevel(), player.blockPosition()) != null
                            && others.size() == 9 && registry.entry(ears).state() == State.IN_COMPLETE
                            && registry.activeStack(full), "D4C_SPRING_ASSEMBLE_TEN");
            player.getInventory().setItem(0, full);
            ItemStack old = full.copy();
            helper.assertTrue(registry.returnToSource(player.server, token, TRIAL) && !registry.activeStack(old),
                    "D4C_SPRING_WRAPPER_STILL_VALID");
            for (int scan = 1; scan <= 2; scan++) {
                D4CCorpseEvents.scan(player);
                assertAtSpring(helper, registry, ears, token);
                helper.assertTrue(player.getInventory().items.stream().filter(stack -> !stack.isEmpty()).count() == 9
                                && !registry.activeStack(old), "D4C_SPRING_REMAINDER_COUNT_SCAN_" + scan);
                others.forEach((part, original) -> assertCarried(helper, registry, player, part, original));
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_spring")
    public static void springRecallEndsBorrowedBodyOnce(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var owner = D4CCorpseTestPlayers.silent(helper, "SpringTrain", new Vec3(1.5, 2, 1.5));
            Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
            UUID token = issue(helper, registry, owner, arm);
            helper.assertTrue(D4CCorpseEvents.absorb(owner, owner.getMainHandItem()).isEmpty()
                            && D4CSaintCorpse.hasAbsorbed(owner, arm) && token.equals(registry.entry(arm).token())
                            && registry.entry(arm).state() == State.ABSORBED,
                    "D4C_SPRING_ARM_ABSORPTION");
            for (Item other : D4CSaintCorpse.parts()) {
                if (other != arm) D4CCorpseEvents.absorb(owner, new ItemStack(other));
            }
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, owner.serverLevel(), owner)
                            && registry.entry(arm).state() == State.LOVE_TRAIN, "D4C_SPRING_TRAIN_FIXTURE");
            helper.assertTrue(registry.returnToSource(owner.server, token, TRIAL), "D4C_SPRING_TRAIN_RECALL");
            D4CPhase2BService.returnLoveTrainCorpse(owner);
            assertAtSpring(helper, registry, arm, token);
            helper.assertTrue(!owner.hasEffect(D4CAddon.LOVE_TRAIN) && !D4CPhase2BService.ownsLoveTrainCorpse(owner)
                            && D4CSaintCorpse.absorbed(owner).size() == 9 && !D4CSaintCorpse.hasAbsorbed(owner, arm)
                            && owner.getInventory().isEmpty(), "D4C_SPRING_TRAIN_RETURN_ONCE");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_spring")
    public static void springRecallConsumesOnlyItsAbsorbedDeathDrop(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "SpringDeath", new Vec3(1.5, 2, 1.5));
            Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
            UUID token = issue(helper, registry, player, ears);
            helper.assertTrue(D4CCorpseEvents.absorb(player, player.getMainHandItem()).isEmpty()
                            && D4CSaintCorpse.hasAbsorbed(player, ears) && token.equals(registry.entry(ears).token())
                            && registry.entry(ears).state() == State.ABSORBED, "D4C_SPRING_DEATH_ABSORBED");
            var rule = player.serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY);
            boolean keep = rule.get();
            try {
                rule.set(false, player.server);
                player.setHealth(0);
                var event = new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(player, player.damageSources().generic());
                D4CCorpseEvents.onDeath(event);
                var drop = player.serverLevel().getEntity(registry.entry(ears).holder());
                helper.assertTrue(drop instanceof net.minecraft.world.entity.item.ItemEntity item
                                && item.getItem().is(ears) && token.equals(item.getItem().get(D4CSaintCorpse.TOKEN.get()))
                                && !D4CSaintCorpse.hasAbsorbed(player, ears), "D4C_SPRING_DEATH_DROP");
                helper.assertTrue(registry.returnToSource(player.server, token, TRIAL), "D4C_SPRING_DEATH_RECALL");
                D4CCorpseEvents.onDeath(event);
                assertAtSpring(helper, registry, ears, token);
                helper.assertTrue(drop.isRemoved() && player.getInventory().isEmpty(), "D4C_SPRING_DEATH_REPLAY");
            } finally {
                rule.set(keep, player.server);
            }
        });
        helper.succeed();
    }

    private static GlobalPos spring(GameTestHelper helper) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 2, 2)));
    }

    private static UUID issue(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, Item part) {
        UUID token = registry.issueAtSpring(spring(helper), part, player, TRIAL);
        helper.assertTrue(token != null && player.getInventory().getItem(0).is(part), "D4C_SPRING_ISSUE " + part);
        assertCarried(helper, registry, player, part, token);
        return token;
    }

    private static D4CCorpseRegistry reload(MinecraftServer server, D4CCorpseRegistry registry) {
        var loaded = registry.roundTrip(server.overworld().registryAccess());
        server.overworld().getDataStorage().set(D4CCorpseRegistry.NAME, loaded);
        return loaded;
    }

    private static ServerPlayer restore(ServerPlayer original, CompoundTag saved) {
        var player = new ServerPlayer(original.server, original.serverLevel(), original.getGameProfile(),
                ClientInformation.createDefault());
        // The discarded mock's listener is a silent packet sink. Keep the new profile out of the level's index.
        player.connection = original.connection;
        player.load(saved);
        return player;
    }

    private static void assertAtSpring(GameTestHelper helper, D4CCorpseRegistry registry, Item part, UUID token) {
        helper.assertTrue(registry.instances(part).size() == 1 && registry.entry(part).state() == State.SPRING
                        && spring(helper).equals(registry.entry(part).spring())
                        && token.equals(registry.entry(part).token()), "D4C_SPRING_ORIGINAL_NOT_HELD " + part);
    }

    private static void assertCarried(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player,
            Item part, UUID token) {
        var inventory = player.getInventory();
        helper.assertTrue(inventory.countItem(part) == 1 && registry.instances(part).size() == 1
                        && player.getUUID().equals(registry.entry(part).holder())
                        && inventory.items.stream().anyMatch(stack -> stack.is(part) && registry.activeStack(stack)
                                && token.equals(stack.get(D4CSaintCorpse.TOKEN.get()))),
                "D4C_SPRING_ORIGINAL_NOT_CARRIED " + part);
    }
}
