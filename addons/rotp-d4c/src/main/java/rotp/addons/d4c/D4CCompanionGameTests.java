package rotp.addons.d4c;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCompanionGameTests {
    private static final String BATCH = "d4c_companion_custody";

    private D4CCompanionGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void onlyOwnerCanChooseAnAbsorbedPart(GameTestHelper helper) {
        withWolf(helper, scene -> {
            Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
            Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
            var wolf = scene.wolf;
            var owner = scene.owner;
            UUID first = scene.equip(arm);
            try (var other = new D4CRecordingServerPlayer(helper, "OtherOwner", owner.position())) {
                var stranger = other.player;
                stranger.setShiftKeyDown(true);
                var held = scene.issue(ears);
                var name = Component.literal("Original ears");
                held.set(DataComponents.CUSTOM_NAME, name);
                UUID second = held.get(D4CSaintCorpse.TOKEN.get());
                stranger.setItemInHand(InteractionHand.MAIN_HAND, held);
                click(stranger, wolf);
                helper.assertTrue(stranger.getMainHandItem() == held && !D4CSaintCorpse.hasAbsorbed(wolf, ears)
                        && other.actionBarMessages().contains(Component.translatable("message.rotp_d4c.corpse.companion.not_owner")),
                        "D4C_COMPANION_FOREIGN_INSERT");
                stranger.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                helper.assertTrue(!D4CCompanions.extract(stranger, wolf, arm) && stranger.getInventory().isEmpty()
                        && D4CSaintCorpse.hasAbsorbed(wolf, arm),
                        "D4C_COMPANION_FOREIGN_EXTRACT");
                owner.setItemInHand(InteractionHand.MAIN_HAND, held);
                click(owner, wolf);
                helper.assertTrue(owner.getMainHandItem().isEmpty() && D4CSaintCorpse.hasPart(wolf, D4CSaintCorpse.id(ears))
                        && D4CPhase2BService.hasCorpseItem(wolf, arm), "D4C_COMPANION_EQUIPPED");
                var empty = new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, wolf);
                D4CCompanions.interact(empty);
                helper.assertTrue(!empty.isCanceled() && owner.getInventory().isEmpty()
                                && D4CSaintCorpse.absorbed(wolf).size() == 2,
                        "Sneaking with both hands empty must leave normal companion interaction alone");
                helper.assertTrue(D4CCompanions.extract(owner, wolf, arm)
                        && first.equals(owner.getMainHandItem().get(D4CSaintCorpse.TOKEN.get()))
                        && !D4CSaintCorpse.hasAbsorbed(wolf, arm) && D4CSaintCorpse.hasAbsorbed(wolf, ears),
                        "The first part could not be selected independently of the last");
                owner.getInventory().selected = 1;
                helper.assertTrue(D4CCompanions.extract(owner, wolf, ears)
                        && second.equals(owner.getMainHandItem().get(D4CSaintCorpse.TOKEN.get()))
                        && name.equals(owner.getMainHandItem().get(DataComponents.CUSTOM_NAME))
                        && D4CSaintCorpse.absorbed(wolf).isEmpty(), "D4C_COMPANION_ORIGINAL_RETURNED");
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionEyeBundleSplitsAndFullInventoryDropsOnlyTheChosenEye(GameTestHelper helper) {
        withWolf(helper, scene -> {
            ItemStack left = scene.issue(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            ItemStack right = scene.issue(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            UUID leftToken = left.get(D4CSaintCorpse.TOKEN.get());
            UUID token = right.get(D4CSaintCorpse.TOKEN.get());
            var bundle = new ItemStack(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
            helper.assertTrue(scene.registry.assemble(List.of(left, right), bundle, scene.owner,
                    helper.getLevel(), scene.owner.blockPosition()) != null, "Eye bundle fixture");
            scene.owner.setItemInHand(InteractionHand.MAIN_HAND, bundle);
            click(scene.owner, scene.wolf);
            helper.assertTrue(D4CSaintCorpse.absorbed(scene.wolf).size() == 2
                    && token.equals(scene.registry.body(right.getItem(), scene.wolf.getUUID()).token()),
                    "D4C_COMPANION_BUNDLE");
            var inventory = scene.owner.getInventory();
            for (int i = 0; i < inventory.items.size(); i++) inventory.setItem(i, new ItemStack(Items.DIRT, 64));
            try {
                helper.assertTrue(D4CCompanions.extract(scene.owner, scene.wolf, right.getItem())
                                && !D4CCompanions.extract(scene.owner, scene.wolf, right.getItem())
                                && scene.drops(token).size() == 1 && scene.drops(leftToken).isEmpty()
                                && scene.registry.activeStack(scene.drops(token).getFirst().getItem())
                                && leftToken.equals(scene.registry.body(left.getItem(), scene.wolf.getUUID()).token())
                                && D4CSaintCorpse.absorbed(scene.wolf).size() == 1,
                        "Taking the right eye must drop it once and leave the original left eye in the wolf");
            } finally {
                scene.drops(token).forEach(ItemEntity::discard);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionAbsorbsAllTenIdentitiesFromACompleteCorpse(GameTestHelper helper) {
        withWolf(helper, scene -> {
            var full = scene.issue(D4CAddon.COMPLETE_SAINT_CORPSE.get());
            var tokens = D4CSaintCorpse.parts().stream().map(item -> scene.registry.entry(item).token()).toList();
            scene.owner.setItemInHand(InteractionHand.MAIN_HAND, full);
            click(scene.owner, scene.wolf);
            helper.assertTrue(scene.owner.getMainHandItem().isEmpty() && D4CSaintCorpse.absorbedAll(scene.wolf)
                            && scene.registry.instances(D4CAddon.COMPLETE_SAINT_CORPSE.get()).isEmpty(),
                    "D4C_COMPANION_COMPLETE_BODY");
            for (int i = 0; i < tokens.size(); i++) {
                var entry = scene.registry.body(D4CSaintCorpse.parts().get(i), scene.wolf.getUUID());
                helper.assertTrue(entry != null && tokens.get(i).equals(entry.token())
                        && entry.holderKind() == D4CCorpseRegistry.HolderKind.NPC, "D4C_COMPANION_CHILD_ID");
            }
            helper.assertTrue(D4CLoveTrainManga.holdsCorpse(scene.wolf), "The complete body cannot supply Love Train");
            helper.assertTrue(D4CCompanions.extract(scene.owner, scene.wolf, D4CSaintCorpse.parts().getFirst())
                            && tokens.getFirst().equals(scene.owner.getMainHandItem().get(D4CSaintCorpse.TOKEN.get()))
                            && D4CSaintCorpse.absorbed(scene.wolf).size() == 9
                            && !D4CLoveTrainManga.holdsCorpse(scene.wolf),
                    "Withdrawing one original must end the complete body");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void npcAbsorbsBothEyesAndACompleteCorpse(GameTestHelper helper) {
        for (Item item : List.of(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get(), D4CAddon.COMPLETE_SAINT_CORPSE.get())) {
            D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
                var level = helper.getLevel();
                var owner = D4CCorpseTestPlayers.silent(helper, "RelicKeeper", new Vec3(1.5, 2, 1.5));
                var npc = helper.spawnWithNoFreeWill(EntityType.HUSK, 2, 2, 1);
                try {
                    var stack = new ItemStack(item);
                    boolean complete = D4CSaintCorpse.isComplete(item);
                    if (complete) {
                        helper.assertTrue(registry.allocateFromExternal(stack, owner), "Could not issue a complete corpse");
                    } else {
                        var eyes = D4CSaintCorpse.parts().stream().filter(D4CSaintCorpse::isEye)
                                .map(eye -> registry.issueArchaeology(eye, level, npc.blockPosition())).toList();
                        helper.assertTrue(registry.assemble(eyes, stack, null, level, npc.blockPosition()) != null,
                                "Could not assemble the NPC's eyes");
                    }
                    var parts = D4CSaintCorpse.parts().stream().filter(part -> complete || D4CSaintCorpse.isEye(part)).toList();
                    var tokens = parts.stream().map(part -> registry.entry(part).token()).toList();
                    npc.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    helper.assertTrue(stack.finishUsingItem(level, npc).isEmpty() && npc.getMainHandItem().isEmpty()
                                    && registry.instances(item).isEmpty()
                                    && D4CSaintCorpse.absorbed(npc).size() == (complete ? 10 : 2)
                                    && D4CLoveTrainManga.holdsCorpse(npc) == complete,
                            "The NPC did not absorb the original wrapper in hand");
                    for (int i = 0; i < parts.size(); i++) {
                        var entry = registry.body(parts.get(i), npc.getUUID());
                        helper.assertTrue(entry != null && tokens.get(i).equals(entry.token())
                                        && entry.holderKind() == D4CCorpseRegistry.HolderKind.NPC,
                                "NPC absorption replaced a child token");
                    }
                    if (!complete) {
                        var receipt = D4CNpcCustody.unslot(owner, npc);
                        helper.assertTrue(receipt != null && D4CSaintCorpse.absorbed(npc).size() == 1
                                        && tokens.getFirst().equals(npc.getMainHandItem().get(D4CSaintCorpse.TOKEN.get()))
                                        && D4CNpcCustody.restore(owner, npc, receipt)
                                        && D4CSaintCorpse.absorbed(npc).size() == 2,
                                "An NPC's original eye did not survive extraction and restoration");
                    }
                } finally {
                    // A discarded holder leaves its originals on the ground. Keep them out of the plain checks below.
                    var site = npc.getBoundingBox().inflate(2.5);
                    npc.discard();
                    level.getEntitiesOfClass(ItemEntity.class, site, drop -> D4CSaintCorpse.isCorpse(drop.getItem()))
                            .forEach(ItemEntity::discard);
                }
            });
        }
        checkPlainNpcPart(helper, D4CAddon.SAINT_CORPSE_HEART.get(), 1);
        checkPlainNpcPart(helper, D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get(), 2);
        checkPlainNpcPart(helper, D4CAddon.COMPLETE_SAINT_CORPSE.get(), 10);
        helper.succeed();
    }

    private static void checkPlainNpcPart(GameTestHelper helper, Item item, int count) {
        var level = helper.getLevel();
        var npc = helper.spawnWithNoFreeWill(EntityType.HUSK, 2, 2, 1);
        var site = npc.getBoundingBox().inflate(2.5);
        try {
            var stack = new ItemStack(item);
            var name = Component.literal("Plain relic");
            stack.set(DataComponents.CUSTOM_NAME, name);
            npc.setItemInHand(InteractionHand.MAIN_HAND, stack);
            helper.assertTrue(!D4CCorpseRegistry.enforced(level.getServer()) && stack.finishUsingItem(level, npc).isEmpty()
                            && npc.getMainHandItem().isEmpty() && D4CNpcCustody.countParts(npc) == count
                            && D4CNpcCustody.passiveParts(npc).size() == count && D4CLoveTrainManga.holdsCorpse(npc) == (count == 10),
                    "A plain item did not transfer its parts without uniqueness: " + item);
            npc.setHealth(0);
            var event = new LivingDeathEvent(npc, npc.damageSources().generic());
            D4CCorpseEvents.onDeath(event);
            D4CCorpseEvents.onDeath(event);
            var drops = level.getEntitiesOfClass(ItemEntity.class, site, drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
            helper.assertTrue(drops.size() == count && D4CSaintCorpse.absorbed(npc).isEmpty()
                            && drops.stream().map(drop -> drop.getItem().getItem()).distinct().count() == count
                            && (count != 1 || name.equals(drops.getFirst().getItem().get(DataComponents.CUSTOM_NAME))),
                    "Death did not return the NPC's plain parts exactly once: " + item);
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, site, drop -> D4CSaintCorpse.isCorpse(drop.getItem()))
                    .forEach(ItemEntity::discard);
            npc.discard();
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionDeathDropsOrReturnsTheSameBodyOnce(GameTestHelper helper) {
        withWolf(helper, scene -> {
            var rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean keep = rule.get();
            UUID token = scene.equip(D4CAddon.SAINT_CORPSE_EARS.get());
            try {
                rule.set(false, scene.owner.server);
                scene.wolf.setHealth(0);
                var event = new LivingDeathEvent(scene.wolf, scene.wolf.damageSources().generic());
                D4CCorpseEvents.onDeath(event);
                D4CCorpseEvents.onDeath(event);
                var drops = scene.drops(token);
                helper.assertTrue(drops.size() == 1 && drops.getFirst().isInvulnerable()
                        && D4CSaintCorpse.absorbed(scene.wolf).isEmpty()
                        && scene.registry.activeStack(drops.getFirst().getItem()), "D4C_COMPANION_DEATH_ONCE");
            } finally {
                rule.set(keep, scene.owner.server);
                scene.drops(token).forEach(ItemEntity::discard);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionKeepInventoryReturnsToOwner(GameTestHelper helper) {
        withWolf(helper, scene -> {
            var rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean keep = rule.get();
            UUID token = scene.equip(D4CAddon.SAINT_CORPSE_EARS.get());
            try {
                rule.set(true, scene.owner.server);
                scene.wolf.setHealth(0);
                D4CCorpseEvents.onDeath(new LivingDeathEvent(scene.wolf, scene.wolf.damageSources().generic()));
                helper.assertTrue(token.equals(scene.owner.getInventory().getItem(0).get(D4CSaintCorpse.TOKEN.get()))
                        && D4CSaintCorpse.absorbed(scene.wolf).isEmpty() && scene.drops(token).isEmpty(),
                        "D4C_COMPANION_KEEP_OWNER");
            } finally {
                rule.set(keep, scene.owner.server);
                scene.drops(token).forEach(ItemEntity::discard);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void lawfulClaimOnACompanionSettlesOnce(GameTestHelper helper) {
        withWolf(helper, scene -> {
            var rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean keep = rule.get();
            UUID token = scene.equip(D4CAddon.SAINT_CORPSE_EARS.get());
            try (var claimant = new D4CRecordingServerPlayer(helper, "ClaimHolder", scene.owner.position())) {
                rule.set(false, scene.owner.server);
                var claim = new net.minecraft.nbt.CompoundTag();
                claim.putUUID("claimant", claimant.player.getUUID());
                claim.putLong("until", helper.getLevel().getGameTime() + 20);
                scene.wolf.getPersistentData().put(D4CSaintCorpse.CLAIM_KEY, claim);
                scene.wolf.setHealth(0);
                var event = new LivingDeathEvent(scene.wolf, scene.wolf.damageSources().generic());
                D4CCorpseEvents.onDeath(event);
                D4CCorpseEvents.onDeath(event);
                helper.assertTrue(claimant.player.getInventory().items.stream()
                        .filter(item -> token.equals(item.get(D4CSaintCorpse.TOKEN.get()))).count() == 1
                        && scene.drops(token).isEmpty() && D4CSaintCorpse.absorbed(scene.wolf).isEmpty(),
                        "D4C_COMPANION_EROSION_ONCE");
            } finally {
                rule.set(keep, scene.owner.server);
                scene.drops(token).forEach(ItemEntity::discard);
            }
        });
    }

    private static void click(ServerPlayer actor, Wolf wolf) {
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(actor, InteractionHand.MAIN_HAND, wolf));
    }

    private static void withWolf(GameTestHelper helper, Consumer<Scene> test) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var owner = D4CCorpseTestPlayers.silent(helper, "RelicOwner", new Vec3(1.5, 2, 1.5));
            var wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, 2, 2, 1);
            wolf.tame(owner);
            owner.setShiftKeyDown(true);
            double chance = D4CConfig.partAwakenChance();
            try {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
                test.accept(new Scene(helper, registry, owner, wolf));
            } finally {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
                wolf.discard();
            }
        });
        helper.succeed();
    }

    private record Scene(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer owner, Wolf wolf) {
        ItemStack issue(Item part) {
            ItemStack stack = new ItemStack(part);
            helper.assertTrue(registry.allocateFromExternal(stack, owner), "Could not issue " + part);
            return stack;
        }

        UUID equip(Item part) {
            ItemStack stack = issue(part);
            UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
            owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
            click(owner, wolf);
            helper.assertTrue(owner.getMainHandItem().isEmpty() && D4CSaintCorpse.hasAbsorbed(wolf, part)
                    && token.equals(registry.body(part, wolf.getUUID()).token()), "Owner could not equip " + part);
            return token;
        }

        List<ItemEntity> drops(UUID token) {
            return helper.getLevel().getEntitiesOfClass(ItemEntity.class, wolf.getBoundingBox().inflate(3),
                    drop -> token.equals(drop.getItem().get(D4CSaintCorpse.TOKEN.get())));
        }
    }
}
