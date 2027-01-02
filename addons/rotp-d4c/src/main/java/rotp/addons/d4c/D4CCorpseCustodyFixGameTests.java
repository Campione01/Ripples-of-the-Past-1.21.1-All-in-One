package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import rotp.addons.d4c.world.DevilPalmPiece;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/** Corpse custody regressions from the R775 review: nothing an original passes through may silently drop it. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseCustodyFixGameTests {
    private static final UUID TRIAL = new UUID(775L, 11L);

    private D4CCorpseCustodyFixGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_plain_companion")
    public static void partsAbsorbedBeforeUniquenessSurviveItsActivation(GameTestHelper helper) {
        var registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        registry.resetForTest();
        double chance = D4CConfig.partAwakenChance();
        List<LivingEntity> holders = new ArrayList<>();
        try {
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
            var owner = D4CCorpseTestPlayers.silent(helper, "d4c-fix-plain-owner", new Vec3(1.5, 2, 1.5));
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            Item arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
            Wolf kept = wolf(helper, owner, 2, holders);
            Wolf dying = wolf(helper, owner, 4, holders);
            Zombie npc = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 6, 2, 1);
            holders.add(npc);
            helper.assertFalse(D4CCorpseRegistry.enforced(owner.server), "D4C_FIX_PLAIN_SCOPE");
            feed(helper, owner, kept, heart);
            feed(helper, owner, kept, D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            feed(helper, owner, kept, D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            feed(helper, owner, dying, leg);
            npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(arm));
            helper.assertTrue(D4CNpcCustody.absorb(npc, npc.getMainHandItem()) && D4CSaintCorpse.hasAbsorbed(npc, arm)
                            && registry.instances(arm).isEmpty(), "D4C_FIX_PLAIN_NPC_FIXTURE");

            try (var scope = D4CCorpseRegistry.enforceForGameTest()) {
                D4CCompanions.scan(kept);
                var adopted = registry.body(heart, kept.getUUID());
                helper.assertTrue(D4CSaintCorpse.hasAbsorbed(kept, heart) && adopted != null
                                && adopted.state() == State.ABSORBED && !D4CNpcCustody.plain(kept, heart),
                        "D4C_FIX_PLAIN_COMPANION_PART_DELETED");
                for (Item eye : List.of(D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get())) {
                    helper.assertTrue(D4CSaintCorpse.hasAbsorbed(kept, eye) && registry.body(eye, kept.getUUID()) != null,
                            "D4C_FIX_PLAIN_COMPANION_EYE_DELETED " + eye);
                }
                D4CCompanions.scan(kept);
                helper.assertTrue(registry.instances(heart).size() == 1 && D4CSaintCorpse.hasAbsorbed(kept, heart),
                        "D4C_FIX_PLAIN_COMPANION_ADOPTED_TWICE");

                dying.kill();
                helper.assertTrue(drops(helper, dying, leg).size() == 1, "D4C_FIX_PLAIN_COMPANION_DEATH_DROP");
                npc.kill();
                helper.assertTrue(drops(helper, npc, arm).size() == 1, "D4C_FIX_PLAIN_NPC_DEATH_DROP");
                clearDrops(helper);
            }
        } finally {
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
            holders.forEach(LivingEntity::discard);
            clearDrops(helper);
            registry.resetForTest();
            D4CCorpseTestPlayers.discardCreated();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_moved_receipt")
    public static void aPartRecalledWhileItChangesChestsLeavesItsNeighboursThere(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "d4c-fix-receipt", new Vec3(2.5, 2, 1.5));
            Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
            int neighbours = D4CSaintCorpse.parts().size() - 1;
            GlobalPos spring = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(6, 2, 6)));
            UUID token = registry.issueAtSpring(spring, ears, player, TRIAL);
            helper.assertTrue(token != null && player.getInventory().getItem(0).is(ears), "D4C_FIX_RECEIPT_ISSUE");
            List<ItemStack> whole = new ArrayList<>();
            whole.add(player.getInventory().removeItemNoUpdate(0));
            for (Item part : D4CSaintCorpse.parts()) {
                if (part == ears) continue;
                ItemStack stack = new ItemStack(part);
                helper.assertTrue(registry.allocateFromExternal(stack, player), "D4C_FIX_RECEIPT_INPUT " + part);
                whole.add(stack);
            }
            var first = placedChest(helper, player, 1);
            var second = placedChest(helper, player, 4);
            D4CCorpseEvents.scan(player);
            for (int slot = 0; slot < whole.size(); slot++) first.setItem(slot, whole.get(slot));
            storageTick(helper);
            helper.assertTrue(D4CSaintCorpse.parts().stream().allMatch(part ->
                    registry.entry(part).holderKind() == HolderKind.CONTAINER), "D4C_FIX_RECEIPT_STORED");
            ItemStack stale = whole.getFirst().copy();

            // The parts change chests in the tick of the recall, before either chest is scanned.
            for (int slot = 0; slot < whole.size(); slot++) second.setItem(slot, first.removeItem(slot, 1));
            helper.assertTrue(registry.returnToSource(player.server, token, TRIAL), "D4C_FIX_RECEIPT_RECALL");
            storageTick(helper);
            int originals = 0;
            for (int slot = 0; slot < second.getContainerSize(); slot++) {
                ItemStack stack = second.getItem(slot);
                if (!stack.isEmpty() && registry.activeStack(stack) && D4CSaintCorpse.isPart(stack.getItem())) originals++;
            }
            helper.assertTrue(originals == neighbours && first.isEmpty() && second.countItem(ears) == 0
                            && registry.entry(ears).state() == State.SPRING,
                    "D4C_FIX_RECEIPT_ORIGINALS_LOST: " + originals + " in the second chest");

            player.getInventory().setItem(0, stale);
            D4CCorpseEvents.scan(player);
            helper.assertTrue(player.getInventory().isEmpty(), "D4C_FIX_RECEIPT_STALE_COPY_KEPT");
            for (var chest : List.of(first, second)) chest.clearContent();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_fix_npc_portal")
    public static void theRegistryFollowsTheBodyThroughAPortal(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var giver = D4CCorpseTestPlayers.silent(helper, "d4c-portal", new Vec3(1.5, 2, 1.5));
            var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, 2, 2, 2);
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            ItemStack stack = new ItemStack(heart);
            helper.assertTrue(registry.allocateFromExternal(stack, giver), "setup: heart not issued");
            registry.moveOriginal(registry.entry(heart), husk, stack);
            husk.setItemSlot(EquipmentSlot.MAINHAND, stack);
            helper.assertTrue(D4CNpcCustody.absorb(husk, husk.getMainHandItem()), "setup: heart not absorbed");
            var nether = helper.getLevel().getServer().getLevel(Level.NETHER);
            var there = husk.changeDimension(new DimensionTransition(nether, new Vec3(0.5, 100.0, 0.5),
                    Vec3.ZERO, 0.0F, 0.0F, DimensionTransition.DO_NOTHING));
            try {
                var entry = registry.body(heart, husk.getUUID());
                helper.assertTrue(there instanceof LivingEntity body && D4CSaintCorpse.hasAbsorbed(body, heart)
                                && entry != null && Level.NETHER.equals(entry.dimension())
                                && there.blockPosition().equals(entry.pos()), "the registry lost the arrival");
            } finally {
                if (there instanceof LivingEntity body) {
                    D4CNpcCustody.removeBody(body, heart);
                    body.discard();
                }
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_npc_discard")
    public static void aDiscardedNpcLeavesItsAbsorbedOriginalBehind(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "d4c-fix-discard", new Vec3(1.5, 2, 1.5));
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
            try {
                ItemStack stack = new ItemStack(heart);
                helper.assertTrue(registry.allocateFromExternal(stack, player), "D4C_FIX_DISCARD_ISSUE");
                registry.moveOriginal(registry.instance(heart, stack.get(D4CSaintCorpse.TOKEN.get())), zombie, stack);
                zombie.setItemSlot(EquipmentSlot.MAINHAND, stack);
                helper.assertTrue(D4CNpcCustody.absorb(zombie, zombie.getMainHandItem())
                                && registry.entry(heart).state() == State.ABSORBED, "D4C_FIX_DISCARD_ABSORB");
                helper.assertTrue(zombie.isPersistenceRequired(), "D4C_FIX_DISCARD_HOLDER_CAN_DESPAWN");
                UUID token = registry.entry(heart).token();
                zombie.discard();
                var left = drops(helper, zombie, heart);
                var entry = registry.entry(heart);
                helper.assertTrue(left.size() == 1 && token.equals(left.getFirst().getItem().get(D4CSaintCorpse.TOKEN.get()))
                                && registry.activeStack(left.getFirst().getItem())
                                && entry.holderKind() == HolderKind.ITEM_ENTITY
                                && left.getFirst().getUUID().equals(entry.holder()),
                        "D4C_FIX_DISCARD_ORIGINAL_LOST");
            } finally {
                zombie.discard();
                clearDrops(helper);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_claim_rollback")
    public static void aVetoedClaimDropFallsBackToTheRegisteredEntry(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var owner = D4CCorpseTestPlayers.silent(helper, "d4c-fix-rollback", new Vec3(1.5, 2, 1.5));
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            List<LivingEntity> holders = new ArrayList<>();
            var keep = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean kept = keep.get();
            double chance = D4CConfig.partAwakenChance();
            int[] vetoes = {1};
            Consumer<EntityJoinLevelEvent> veto = event -> {
                if (vetoes[0] > 0 && event.getEntity() instanceof ItemEntity item && item.getItem().is(heart)) {
                    vetoes[0]--;
                    event.setCanceled(true);
                }
            };
            try {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
                Wolf wolf = wolf(helper, owner, 3, holders);
                ItemStack stack = new ItemStack(heart);
                helper.assertTrue(registry.allocateFromExternal(stack, owner), "D4C_FIX_ROLLBACK_ISSUE");
                feed(helper, owner, wolf, stack);
                for (int slot = 0; slot < owner.getInventory().items.size(); slot++) {
                    owner.getInventory().setItem(slot, new ItemStack(Items.DIRT));
                }
                keep.set(true, owner.server);
                NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, EntityJoinLevelEvent.class, veto);
                wolf.kill();
                var left = drops(helper, wolf, heart);
                var entry = registry.entry(heart);
                helper.assertTrue(vetoes[0] == 0 && left.size() == 1 && registry.instances(heart).size() == 1
                                && registry.activeStack(left.getFirst().getItem())
                                && left.getFirst().getUUID().equals(entry.holder()),
                        "D4C_FIX_ROLLBACK_DETACHED_ENTRY: " + entry.state() + " " + entry.holderKind());
            } finally {
                NeoForge.EVENT_BUS.unregister(veto);
                keep.set(kept, owner.server);
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
                holders.forEach(LivingEntity::discard);
                clearDrops(helper);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_dislodged_keep")
    public static void keepInventoryReturnsADislodgedCompanionPartToItsOwner(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var owner = D4CCorpseTestPlayers.silent(helper, "d4c-fix-dislodged", new Vec3(1.5, 2, 1.5));
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            List<LivingEntity> holders = new ArrayList<>();
            var keep = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean kept = keep.get();
            double chance = D4CConfig.partAwakenChance();
            try {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
                Wolf wolf = wolf(helper, owner, 3, holders);
                ItemStack stack = new ItemStack(heart);
                helper.assertTrue(registry.allocateFromExternal(stack, owner), "D4C_FIX_DISLODGED_ISSUE");
                UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
                feed(helper, owner, wolf, stack);
                helper.assertTrue(D4CNpcCustody.unslot(owner, wolf) != null && wolf.getMainHandItem().is(heart)
                        && !D4CSaintCorpse.hasAbsorbed(wolf, heart), "D4C_FIX_DISLODGED_FIXTURE");
                keep.set(true, owner.server);
                wolf.kill();
                helper.assertTrue(owner.getInventory().items.stream()
                                .anyMatch(held -> token.equals(held.get(D4CSaintCorpse.TOKEN.get())))
                                && drops(helper, wolf, heart).isEmpty()
                                && owner.getUUID().equals(registry.entry(heart).holder()),
                        "D4C_FIX_DISLODGED_PART_NOT_RETURNED");
            } finally {
                keep.set(kept, owner.server);
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
                holders.forEach(LivingEntity::discard);
                owner.getInventory().clearContent();
                clearDrops(helper);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_creative_give")
    public static void aFullCreativeInventoryDoesNotSwallowAnOriginal(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "d4c-fix-creative", new Vec3(1.5, 2, 1.5));
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            try {
                player.setGameMode(GameType.CREATIVE);
                for (int slot = 0; slot < player.getInventory().items.size(); slot++) {
                    player.getInventory().setItem(slot, new ItemStack(Items.DIRT));
                }
                ItemStack stack = new ItemStack(heart);
                helper.assertTrue(registry.allocateFromExternal(stack, player), "D4C_FIX_CREATIVE_ISSUE");
                UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
                D4CCorpseEvents.give(player, stack);
                var left = drops(helper, player, heart);
                helper.assertTrue(left.size() == 1 && token.equals(left.getFirst().getItem().get(D4CSaintCorpse.TOKEN.get())),
                        "D4C_FIX_CREATIVE_ORIGINAL_DELETED");
            } finally {
                player.getInventory().clearContent();
                clearDrops(helper);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_stale_seal")
    public static void anObsoleteSealedCopyCannotResealTheAbsorbedEye(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var donor = D4CCorpseTestPlayers.silent(helper, "d4c-fix-seal-donor", new Vec3(1.5, 2, 1.5));
            var taker = D4CCorpseTestPlayers.silent(helper, "d4c-fix-seal-taker", new Vec3(3.5, 2, 1.5));
            var other = D4CCorpseTestPlayers.silent(helper, "d4c-fix-seal-other", new Vec3(5.5, 2, 1.5));
            Item left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
            ItemStack eye = new ItemStack(left);
            helper.assertTrue(registry.allocateForIssue(eye, false, donor), "D4C_FIX_SEAL_ISSUE");
            PowerClass.STAND.attachPower(donor);
            var power = PowerClass.STAND.get(donor);
            StandPowerTransitions.insert(power, StandInstance.fromExistingStandId(D4CAddon.D4C.getId()));
            helper.assertTrue(D4CCorpseAwakenings.seal(power, donor, eye) && registry.entry(left).sealed(),
                    "D4C_FIX_SEAL_FIXTURE");
            ItemStack stale = eye.copy();
            // The receipt's random first-part roll must not hand the taker a Stand before the sealed eye can.
            double chance = D4CConfig.partAwakenChance();
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
            try {
                taker.getInventory().setItem(0, eye);
                D4CCorpseEvents.scan(taker);
                helper.assertTrue(D4CCorpseEvents.absorb(taker, taker.getInventory().getItem(0)).isEmpty()
                                && registry.entry(left).state() == State.ABSORBED && !registry.entry(left).sealed(),
                        "D4C_FIX_SEAL_ABSORB");
            } finally {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
            }
            other.getInventory().setItem(0, stale);
            D4CCorpseEvents.scan(other);
            helper.assertTrue(registry.entry(left).state() == State.ABSORBED && !registry.entry(left).sealed(),
                    "D4C_FIX_SEAL_OBSOLETE_COPY_RESEALED");
        });
        helper.succeed();
    }

    private static Wolf wolf(GameTestHelper helper, ServerPlayer owner, int x, List<LivingEntity> holders) {
        Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, x, 2, 3);
        holders.add(wolf);
        wolf.tame(owner);
        return wolf;
    }

    private static void feed(GameTestHelper helper, ServerPlayer owner, Wolf wolf, Item part) {
        feed(helper, owner, wolf, new ItemStack(part));
    }

    private static void feed(GameTestHelper helper, ServerPlayer owner, Wolf wolf, ItemStack stack) {
        Item part = stack.getItem();
        owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(D4CCompanions.absorb(owner, wolf, stack) && owner.getMainHandItem().isEmpty()
                && D4CSaintCorpse.hasAbsorbed(wolf, part), "D4C_FIX_COMPANION_ABSORB " + part);
    }

    private static List<ItemEntity> drops(GameTestHelper helper, net.minecraft.world.entity.Entity at, Item part) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, at.getBoundingBox().inflate(4),
                drop -> drop.isAlive() && drop.getItem().is(part));
    }

    private static void clearDrops(GameTestHelper helper) {
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(8),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem())).forEach(ItemEntity::discard);
    }

    private static ChestBlockEntity placedChest(GameTestHelper helper, ServerPlayer player, int x) {
        var pos = new BlockPos(x, 2, 2);
        helper.setBlock(pos.below(), Blocks.STONE);
        BlockPos support = helper.absolutePos(pos.below());
        var stack = new ItemStack(Items.CHEST);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.upFromBottomCenterOf(support, 1.0), Direction.UP, support, false);
        helper.assertTrue(stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                "D4C_FIX_CHEST_PLACEMENT");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        storageTick(helper);
        if (helper.getLevel().getBlockEntity(helper.absolutePos(pos)) instanceof ChestBlockEntity chest) return chest;
        throw new AssertionError("D4C_FIX_CHEST_FIXTURE " + pos);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_light_wall")
    public static void lightWallDrainsWaterloggedBlocksWithoutBreakingThem(GameTestHelper helper) {
        // Its own batch: the wall clears fluids forty blocks either way along the player's facing.
        var player = D4CCorpseTestPlayers.silent(helper, "d4c-fix-light-wall", new Vec3(1.5, 2, 1.5));
        BlockPos chest = helper.absolutePos(new BlockPos(1, 2, 3));
        BlockPos pool = helper.absolutePos(new BlockPos(1, 2, 4));
        try {
            helper.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true));
            if (helper.getLevel().getBlockEntity(chest) instanceof ChestBlockEntity box) {
                box.setItem(0, new ItemStack(Items.DIAMOND));
            }
            helper.getLevel().setBlockAndUpdate(pool, Blocks.WATER.defaultBlockState());
            D4CCorpseService.clearLightWallFluids(player);
            var kept = helper.getLevel().getBlockState(chest);
            helper.assertTrue(kept.is(Blocks.CHEST)
                    && !kept.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
                    && helper.getLevel().getBlockEntity(chest) instanceof ChestBlockEntity box
                    && box.getItem(0).is(Items.DIAMOND), "D4C_FIX_LIGHT_WALL_BROKE_A_WATERLOGGED_CHEST");
            helper.assertTrue(helper.getLevel().getBlockState(pool).isAir(), "D4C_FIX_LIGHT_WALL_LEFT_WATER");
        } finally {
            if (helper.getLevel().getBlockEntity(chest) instanceof ChestBlockEntity box) box.clearContent();
            helper.getLevel().setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
            helper.getLevel().setBlockAndUpdate(pool, Blocks.AIR.defaultBlockState());
            player.discard();
        }
        helper.succeed();
    }

    /** The record that versions up to R777 kept of an effect which a part, or Love Train, had given. */
    static void writeOldPartEffect(net.minecraft.world.entity.LivingEntity holder,
            net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect, int amplifier) {
        var entry = new net.minecraft.nbt.CompoundTag();
        entry.putInt("Amplifier", amplifier);
        entry.putLong("HeldAt", holder.level().getGameTime() - 1);
        var held = holder.getPersistentData().getCompound("rotp_d4c.corpse_part_effects");
        held.put(effect.unwrapKey().orElseThrow().location().toString(), entry);
        holder.getPersistentData().put("rotp_d4c.corpse_part_effects", held);
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aReleasedPartLeavesABeaconsEffectAlone(GameTestHelper helper) {
        var holder = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
        holder.setNoAi(true);
        var speed = net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED;
        try {
            holder.addEffect(new net.minecraft.world.effect.MobEffectInstance(speed, 300, 1, true, true, true));
            double safe = holder.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
            Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            holder.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(leg));
            helper.assertTrue(D4CNpcCustody.absorb(holder, holder.getMainHandItem()), "D4C_FIX_BEACON_ABSORB_LEGS");
            D4CCorpseService.tickCompanion(holder);
            helper.assertTrue(holder.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) == safe + 4
                            && !holder.hasEffect(net.minecraft.world.effect.MobEffects.JUMP), "D4C_FIX_BEACON_LEGS_ACTIVE");
            D4CNpcCustody.removeBody(holder, leg);
            D4CCorpseService.tickCompanion(holder);
            helper.assertTrue(holder.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) == safe,
                    "D4C_FIX_BEACON_LEGS_RELEASE");
            // An old Speed II entry with the same amplifier must not claim the beacon's visible effect.
            writeOldPartEffect(holder, speed, 1);
            D4CCorpseService.releaseOldEffects(holder);
            var kept = holder.getEffect(speed);
            helper.assertTrue(kept != null && kept.getAmplifier() == 1 && kept.getDuration() == 300
                            && kept.isAmbient() && kept.isVisible() && kept.showIcon(),
                    "D4C_FIX_PART_RELEASE_TOOK_A_BEACON_EFFECT");
        } finally {
            holder.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aPartAFullPackLeavesOnTheGroundIsNotReceived(GameTestHelper helper) {
        // Receipts come from the inventory scan, which only sees a part that really arrived.
        var player = D4CCorpseTestPlayers.silent(helper, "d4c-fix-full-pack", new Vec3(1.5, 2, 1.5));
        Item part = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        var drop = new ItemEntity(helper.getLevel(), player.getX(), player.getY(), player.getZ(), new ItemStack(part));
        try {
            var items = player.getInventory().items;
            for (int i = 0; i < items.size(); i++) items.set(i, new ItemStack(Items.DIRT, 64));
            drop.setNoPickUpDelay();
            helper.getLevel().addFreshEntity(drop);
            drop.playerTouch(player);
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(part).toString();
            helper.assertTrue(drop.isAlive() && !D4CSaintCorpseAwakeningService.receivedBefore(player, id),
                    "D4C_FIX_PART_RECEIVED_WITHOUT_PICKUP");
        } finally {
            drop.discard();
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void legacyReceiptsSurviveDeathAfterMigration(GameTestHelper helper) {
        var player = D4CCorpseTestPlayers.silent(helper, "d4c-fix-legacy-receipts", new Vec3(1.5, 2, 1.5));
        try {
            var root = new net.minecraft.nbt.ListTag();
            root.add(net.minecraft.nbt.StringTag.valueOf("complete_saint_corpse"));
            player.getPersistentData().put(D4CSaintCorpseAwakeningService.PICKUP_RECORD, root);
            D4CSaintCorpseAwakeningService.migrateRootHistory(player);
            // Death keeps only the persisted compound.
            var kept = player.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
            for (String key : List.copyOf(player.getPersistentData().getAllKeys())) player.getPersistentData().remove(key);
            player.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, kept);
            helper.assertTrue(D4CSaintCorpseAwakeningService.receivedBefore(player, "complete_saint_corpse"),
                    "D4C_FIX_LEGACY_GUARANTEE_LOST_ON_DEATH");
        } finally {
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_spent_palm")
    public static void aPalmOpenedAfterEveryPartIsOutIsStillSpent(GameTestHelper helper) {
        var level = helper.getLevel();
        var registry = D4CCorpseRegistry.get(level.getServer());
        registry.resetForTest();
        try (var ignored = D4CCorpseRegistry.enforceForGameTest()) {
            while (!registry.issueRandom(level, null, level.getRandom()).isEmpty()) {
                // issue every discoverable part
            }
            BlockPos center = new BlockPos(4_000, 64, 4_000);
            BlockPos chest = new DevilPalmPiece(level.getStructureManager(), center).lootChest();
            helper.assertTrue(chest != null, "D4C_FIX_PALM_HAS_NO_CHEST");
            var loot = level.getServer().reloadableRegistries().getLootTable(DevilPalmPiece.LOOT);
            var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, chest.getCenter())
                    .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
            helper.assertTrue(loot.getRandomItems(params).stream().noneMatch(D4CSaintCorpse::isCorpse),
                    "D4C_FIX_PALM_ISSUED_A_PART_PAST_THE_LIMIT");
            helper.assertTrue(registry.palmLooted(net.minecraft.world.level.ChunkPos.asLong(center)),
                    "D4C_FIX_EMPTY_PALM_STILL_ON_THE_MAPS");
        } finally {
            registry.resetForTest();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_rumor_border")
    public static void rumorMapsStayInsideTheWorldBorder(GameTestHelper helper) {
        // Its own batch: the overworld's border is moved while it runs.
        var level = helper.getLevel();
        var border = level.getWorldBorder();
        double centerX = border.getCenterX();
        double centerZ = border.getCenterZ();
        double size = border.getSize();
        var registry = D4CCorpseRegistry.get(level.getServer());
        var player = D4CCorpseTestPlayers.silent(helper, "d4c-fix-rumor-border", new Vec3(1.5, 2, 1.5));
        try {
            var target = new net.minecraft.world.level.ChunkPos(1_000, 1_000);
            border.setCenter(target.getMiddleBlockX() + 0.5, target.getMiddleBlockZ() + 0.5);
            border.setSize(40.0);
            var skip = DesertRumorMapItem.skipped(level, registry);
            helper.assertTrue(!skip.test(target.toLong()) && skip.test(new net.minecraft.world.level.ChunkPos(1_010, 1_000).toLong()),
                    "D4C_FIX_RUMOR_SEARCH_IGNORES_THE_BORDER");
            for (int i = 0; i < 12; i++) {
                ItemStack map = DesertRumorMapItem.fill(player, new ItemStack(Items.PAPER), target);
                var marker = map.get(net.minecraft.core.component.DataComponents.MAP_DECORATIONS).decorations().get("+");
                helper.assertTrue(marker != null && border.isWithinBounds(marker.x(), marker.z()),
                        "D4C_FIX_RUMOR_MARKER_PAST_THE_BORDER");
            }
        } finally {
            border.setCenter(centerX, centerZ);
            border.setSize(size);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_extract_unenforced")
    public static void aTrackedPartExtractedWithUniquenessOffKeepsItsEntry(GameTestHelper helper) {
        var registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        registry.resetForTest();
        var player = D4CCorpseTestPlayers.silent(helper, "d4c-fix-extract-off", new Vec3(1.5, 2, 1.5));
        Item arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        try {
            try (var ignored = D4CCorpseRegistry.enforceForGameTest()) {
                registry.absorbed(player, java.util.Set.of(arm));
            }
            var tracked = registry.body(arm, player.getUUID());
            helper.assertTrue(tracked != null && tracked.state() == State.ABSORBED, "D4C_FIX_EXTRACT_SETUP");
            ItemStack drawn = registry.drawnOut(arm, helper.getLevel(), player.getUUID(), player, player.blockPosition());
            helper.assertTrue(drawn.has(D4CSaintCorpse.TOKEN.get()) && tracked.state() == State.STACK,
                    "D4C_FIX_EXTRACT_LEFT_THE_ENTRY_IN_THE_BODY");
        } finally {
            registry.resetForTest();
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_fix_sealed_claim")
    public static void aSealedEyeFirstClaimedWithUniquenessOffKeepsItsSeal(GameTestHelper helper) {
        var registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        registry.resetForTest();
        var from = D4CCorpseTestPlayers.silent(helper, "d4c-fix-seal-from", new Vec3(1.5, 2, 1.5));
        var to = D4CCorpseTestPlayers.silent(helper, "d4c-fix-seal-to", new Vec3(2.5, 2, 1.5));
        Item left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
        try {
            var eye = new ItemStack(left);
            eye.set(D4CSaintCorpse.SEALED_STAND.get(), new rotp.core.mechanics.standdisc.StandWrittenOnDisc(
                    rotp.core.powersystem.standpower.StandInstance.fromExistingStandId(D4CAddon.D4C.getId())));
            from.getInventory().setItem(0, eye);
            helper.assertTrue(registry.claimCarried(from, eye, to), "D4C_FIX_SEALED_CLAIM_SETUP");
            ItemStack delivered = ItemStack.EMPTY;
            for (ItemStack stack : to.getInventory().items) if (stack.is(left)) delivered = stack;
            UUID token = delivered.get(D4CSaintCorpse.TOKEN.get());
            var entry = registry.instances(left).stream().filter(e -> e.token != null && e.token.equals(token))
                    .findFirst().orElse(null);
            helper.assertTrue(entry != null && entry.sealed && entry.sealPayload != null,
                    "D4C_FIX_SEALED_CLAIM_LOST_ITS_SEAL");
        } finally {
            registry.resetForTest();
            from.discard();
            to.discard();
        }
        helper.succeed();
    }

    private static void storageTick(GameTestHelper helper) {
        D4CCorpseStorage.afterLevelTick(new LevelTickEvent.Post(() -> true, helper.getLevel()));
    }
}
