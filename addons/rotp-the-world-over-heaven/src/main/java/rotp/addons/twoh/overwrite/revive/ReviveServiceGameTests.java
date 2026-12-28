package rotp.addons.twoh.overwrite.revive;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TwohCorpsePartIdsGameTests;
import rotp.addons.twoh.StandProofGameTests;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.api.soul.SoulDescent;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReviveServiceGameTests {
    private enum LootFate { ON_GROUND, PICKED_UP, BURNED }

    private static final List<String> CORPSE_PARTS =
            List.of("ears", "left_eye", "head", "heart", "left_arm", "right_arm", "legs", "thorax", "spine", "right_eye");

    private ReviveServiceGameTests() {}

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o45ReturnsOnlyRecordedPossessions(GameTestHelper helper) {
        ServerPlayer caster = caster(helper);
        ServerLevel level = helper.getLevel();
        var zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(0.5, 1, 1.5));
        UUID identity = zombie.getUUID();
        ReviveRecords records = ReviveRecords.get(level.getServer());
        try {
            zombie.setCustomName(Component.literal("At registration"));
            zombie.setHealth(4);
            zombie.addEffect(new MobEffectInstance(MobEffects.GLOWING, 600));
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND, 64));
            registerGeneral(helper, caster, zombie);

            zombie.setCustomName(Component.literal("At death"));
            zombie.removeEffect(MobEffects.GLOWING);
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLD_INGOT, 4));
            zombie.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_INGOT, 2));
            zombie.setDropChance(EquipmentSlot.MAINHAND, 2);
            zombie.setDropChance(EquipmentSlot.OFFHAND, 2);
            zombie.kill();

            var row = records.deadFor(caster.getUUID()).getFirst();
            var death = records.death(row.deathId());
            ItemEntity gold = findDrop(level, death, Items.GOLD_INGOT);
            ItemEntity iron = findDrop(level, death, Items.IRON_INGOT);
            helper.assertTrue(gold != null && iron != null, "Missing real death equipment drops");

            gold.setItem(gold.getItem().copyWithCount(9));
            ItemStack pickedUp = iron.getItem().copy();
            iron.discard();
            ItemEntity identical = new ItemEntity(level, zombie.getX(), zombie.getY(), zombie.getZ(),
                    new ItemStack(Items.IRON_INGOT, 2));
            level.addFreshEntity(identical);
            zombie.discard();

            if (TwohCorpseLimits.restrictionsEnabled()) {
                helper.assertValueEqual(ReviveService.restore(caster, row), ReviveService.Check.CORPSE_PART_REQUIRED,
                        "An ordinary creature without the heart");
                equipCorpseParts(helper, caster, 0, List.of("heart"));
            }

            Consumer<EntityJoinLevelEvent> refuse = event -> {
                if (event.getLevel() == level && event.getEntity().getUUID().equals(identity)) {
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(refuse);
            try {
                helper.assertTrue(ReviveService.restore(caster, row) == ReviveService.Check.FAILED
                        && records.findDead(caster.getUUID(), row.id()) != null
                        && gold.getItem().getCount() == 9 && gold.getPersistentData().contains("rotp_twoh:death_drop"),
                        "Rejected insertion consumed the record or a ground drop");
            } finally {
                NeoForge.EVENT_BUS.unregister(refuse);
            }
            helper.assertTrue(ReviveService.restore(caster, row) == ReviveService.Check.OK, "Revive was refused");
            var restored = (LivingEntity) level.getEntity(identity);
            helper.assertTrue(restored != null && ReviveService.isRevived(restored)
                    && restored.getCustomName().getString().equals("At registration")
                    && restored.hasEffect(MobEffects.GLOWING)
                    && restored.getHealth() == 10
                    && restored.distanceToSqr(caster) <= 9, "The registered body was not restored near the caster");
            helper.assertTrue(SoulDescent.isDescending(restored)
                    && SoulDescent.ticksLeft(restored) == SoulDescent.DEFAULT_TICKS,
                    "The revived body's soul did not begin to come down onto it");
            helper.assertTrue(restored.getMainHandItem().is(Items.GOLD_INGOT)
                    && restored.getMainHandItem().getCount() == 4 && gold.getItem().getCount() == 5
                    && !gold.getPersistentData().contains("rotp_twoh:death_drop"),
                    "The ground stack and the restored slot must retain exactly nine ingots");
            helper.assertTrue(restored.getOffhandItem().isEmpty() && pickedUp.getCount() == 2
                    && identical.isAlive() && identical.getItem().getCount() == 2,
                    "The removed drop or an unrelated drop moved to the revived body");
            helper.assertTrue(OverwriteMarks.hasMark(caster, restored)
                    && records.live(caster.getUUID(), identity) == null, "The new mark re-registered the revived body");
            helper.assertTrue(records.findDead(caster.getUUID(), row.id()) == null
                    && ReviveService.restore(caster, row) == ReviveService.Check.ALREADY_EXISTS,
                    "The consumed record permitted a second resurrection");

            gold.discard();
            identical.discard();
            helper.succeed();
        } finally {
            discardReviveFixture(level, records, identity);
            caster.discard();
        }
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void a49ReviveLeavesTaggedEquipmentOnTheGround(GameTestHelper helper) {
        StandProofGameTests.withProtectedItem(protectedItem -> {
            ServerPlayer caster = caster(helper);
            ServerLevel level = helper.getLevel();
            var zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(0.5, 1, 1.5));
            UUID identity = zombie.getUUID();
            ReviveRecords records = ReviveRecords.get(level.getServer());
            ItemEntity drop = null;
            try {
                registerGeneral(helper, caster, zombie);
                zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(protectedItem));
                zombie.setDropChance(EquipmentSlot.MAINHAND, 2);
                zombie.kill();
                var row = records.deadFor(caster.getUUID()).getFirst();
                var death = records.death(row.deathId());
                drop = findDrop(level, death, protectedItem);
                helper.assertTrue(drop != null && drop.getPersistentData().contains("rotp_twoh:death_drop"),
                        "Expected the protected stack to be tracked as a death drop");
                var dropPosition = drop.position();
                zombie.discard();
                if (TwohCorpseLimits.restrictionsEnabled()) {
                    equipCorpseParts(helper, caster, 0, List.of("heart"));
                    helper.assertTrue(CorpsePower.partIds(caster).contains(TwohCorpseLimits.part("heart")),
                            "D4C did not publish the revival fixture's heart");
                }
                helper.assertValueEqual(ReviveService.restore(caster, row), ReviveService.Check.OK,
                        "Revival with protected equipment on the ground");
                helper.assertTrue(level.getEntity(identity) instanceof LivingEntity restored
                                && restored.getMainHandItem().isEmpty(),
                        "Revival returned tagged equipment to the resurrected mob");
                helper.assertTrue(drop.isAlive() && drop.getItem().is(protectedItem)
                                && drop.getItem().getCount() == 1 && drop.position().equals(dropPosition),
                        "Revival moved or removed the tagged ground stack");
            } finally {
                if (drop != null) {
                    drop.discard();
                }
                discardReviveFixture(level, records, identity);
                caster.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o45RevivedWitherDropsNoSecondStarOrExperience(GameTestHelper helper) {
        ServerPlayer caster = caster(helper);
        ServerLevel level = helper.getLevel();
        var wither = helper.spawn(EntityType.WITHER, new Vec3(0.5, 1, 1.5));
        UUID identity = wither.getUUID();
        ReviveRecords records = ReviveRecords.get(level.getServer());
        try {
            registerPeak(helper, caster, wither, false);
            wither.hurt(level.damageSources().playerAttack(caster), Float.MAX_VALUE);
            var row = records.deadFor(caster.getUUID()).getFirst();
            ItemEntity firstStar = findDrop(level, records.death(row.deathId()), Items.NETHER_STAR);
            helper.assertTrue(firstStar != null, "Ordinary death did not produce the code-generated star");
            wither.discard();

            preparePeakRevive(helper, caster, row, false);
            helper.assertTrue(ReviveService.restore(caster, row) == ReviveService.Check.OK, "Boss revive was refused");
            var restored = (LivingEntity) level.getEntity(identity);
            var near = restored.getBoundingBox().inflate(4);
            helper.assertTrue(firstStar.isAlive() && !firstStar.getPersistentData().contains("rotp_twoh:death_drop"),
                    "The original loot should stay on the ground without a revive tag");
            int previousXp = level.getEntitiesOfClass(ExperienceOrb.class, near).size();
            boolean[] noExperience = {false};
            int[] xpEvent = {-1, -1};
            boolean wasAlive = restored.isAlive();
            boolean wasConsumed = restored.wasExperienceConsumed();
            boolean lootRule = level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT);
            Consumer<LivingExperienceDropEvent> experience = event -> {
                if (event.getEntity() == restored) {
                    noExperience[0] = event.isCanceled();
                    xpEvent[0] = event.getOriginalExperience();
                    xpEvent[1] = event.getDroppedExperience();
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingExperienceDropEvent.class, experience);
            try {
                int reward = net.neoforged.neoforge.event.EventHooks.getExperienceDrop(restored, caster, 50);
                helper.assertTrue(reward == 0 && xpEvent[0] == 50 && noExperience[0],
                        "A revived Wither did not cancel the XP event");
                System.out.println("A53-O45 explicit event original=" + xpEvent[0] + ", result=" + reward
                        + ", canceled=" + noExperience[0]);
                xpEvent[0] = xpEvent[1] = -1;
                noExperience[0] = false;
                restored.hurt(level.damageSources().playerAttack(caster), Float.MAX_VALUE);
                helper.assertTrue(restored.isAlive() && SoulDescent.end(restored),
                        "The revived Wither died while its soul was still coming down");
                restored.hurt(level.damageSources().playerAttack(caster), Float.MAX_VALUE);
            } finally {
                NeoForge.EVENT_BUS.unregister(experience);
            }

            helper.assertTrue(!restored.isAlive(), "Second death did not occur");
            helper.assertTrue(records.deadFor(caster.getUUID()).isEmpty(),
                    "A second death without a new registration created another revive row");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, near, item -> item.getItem().is(Items.NETHER_STAR))
                    .equals(java.util.List.of(firstStar)), "A revived Wither dropped a second star");
            int afterXp = level.getEntitiesOfClass(ExperienceOrb.class, near).size();
            System.out.println("A53-O45 diagnostic alive=" + wasAlive + ", consumed=" + wasConsumed
                    + ", mobLoot=" + lootRule + ", revived=" + ReviveService.isRevived(restored)
                    + ", eventOriginal=" + xpEvent[0] + ", eventDropped=" + xpEvent[1] + ", canceled=" + noExperience[0]
                    + ", nearbyBefore=" + previousXp + ", nearbyAfter=" + afterXp + ", pos=" + restored.position());
            helper.assertTrue((xpEvent[0] < 0 || noExperience[0]) && afterXp == previousXp,
                    "A revived Wither dropped additional experience");
            firstStar.discard();
            helper.succeed();
        } finally {
            var body = level.getEntity(identity);
            if (body != null) {
                body.discard();
            }
            caster.discard();
        }
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o46OwnedMobRevivesRegardlessOfLootDisposition(GameTestHelper helper) {
        for (LootFate fate : LootFate.values()) {
            checkReviveWithLoot(helper, fate);
        }
        helper.succeed();
    }

    private static void checkReviveWithLoot(GameTestHelper helper, LootFate fate) {
        ServerPlayer caster = caster(helper);
        ServerLevel level = helper.getLevel();
        var wolf = helper.spawn(EntityType.WOLF, new Vec3(0.5, 1, 1.5));
        wolf.setTame(true, true);
        wolf.setOwnerUUID(caster.getUUID());
        UUID identity = wolf.getUUID();
        ReviveRecords records = ReviveRecords.get(level.getServer());
        ItemStack token = new ItemStack(Items.PAPER, 2);
        token.set(DataComponents.CUSTOM_NAME, Component.literal("Revival test loot"));
        ItemEntity loot = new ItemEntity(level, wolf.getX(), wolf.getY(), wolf.getZ(), token.copy());
        Consumer<LivingDropsEvent> generateLoot = event -> {
            if (event.getEntity() == wolf) {
                event.getDrops().add(loot);
            }
        };
        try {
            helper.assertValueEqual(ReviveService.registerRevive(caster, wolf), ReviveService.Check.OK,
                    "Could not register the owned wolf");
            NeoForge.EVENT_BUS.addListener(generateLoot);
            try {
                wolf.kill();
            } finally {
                NeoForge.EVENT_BUS.unregister(generateLoot);
            }
            var row = records.deadFor(caster.getUUID()).getFirst();
            helper.assertTrue(row.category() == ReviveRecords.Category.FOLLOWER && row.identity().equals(identity)
                    && records.death(row.deathId()).drops().stream()
                            .anyMatch(drop -> drop.item().uuid().equals(loot.getUUID()) && drop.slot() == -1)
                    && level.getEntity(loot.getUUID()) == loot,
                    "The owned wolf's revival item was not recorded as ordinary death loot");
            wolf.discard();

            Vec3 lootPosition = loot.position();
            switch (fate) {
                case ON_GROUND -> { }
                case PICKED_UP -> loot.playerTouch(caster);
                case BURNED -> loot.hurt(level.damageSources().inFire(), 6);
            }

            helper.assertTrue(ReviveService.restore(caster, row) == ReviveService.Check.OK,
                    "Owned mob revive depended on its death loot: " + fate);
            helper.assertTrue(level.getEntity(identity) instanceof Wolf restored && restored.isTame()
                    && caster.getUUID().equals(restored.getOwnerUUID()) && DeathPossessions.of(restored).isEmpty()
                    && OverwriteStates.records(restored).stream().noneMatch(record ->
                            record.operation().equals(TheWorldOverHeavenAddon.id("will_ally"))),
                    "The returned follower lost its original UUID or ownership, received loot or was bonded again");
            boolean pickedUp = caster.getInventory().contains(stack -> ItemStack.matches(stack, token));
            boolean lootPreserved = switch (fate) {
                case ON_GROUND -> loot.isAlive() && loot.position().equals(lootPosition)
                        && ItemStack.matches(loot.getItem(), token) && !pickedUp;
                case PICKED_UP -> !loot.isAlive() && pickedUp;
                case BURNED -> !loot.isAlive() && !pickedUp;
            };
            helper.assertTrue(lootPreserved, "Revive changed the fate of the death loot: " + fate);
        } finally {
            discardReviveFixture(level, records, identity);
            loot.discard();
            caster.discard();
        }
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o46LivingOriginalUuidRefusesWithoutCreatingBackEntry(GameTestHelper helper) {
        ServerPlayer caster = caster(helper);
        ServerLevel level = helper.getLevel();
        var wolf = helper.spawn(EntityType.WOLF, new Vec3(0.5, 1, 1.5));
        var existing = EntityType.WOLF.create(level);
        UUID identity = wolf.getUUID();
        ReviveRecords records = ReviveRecords.get(level.getServer());
        try {
            wolf.setTame(true, true);
            wolf.setOwnerUUID(caster.getUUID());
            helper.assertValueEqual(ReviveService.registerRevive(caster, wolf), ReviveService.Check.OK,
                    "Could not register the owned wolf");
            wolf.kill();
            var row = records.deadFor(caster.getUUID()).getFirst();
            helper.assertTrue(row.category() == ReviveRecords.Category.FOLLOWER,
                    "Vanilla ownership was lost before death");
            wolf.discard();

            existing.moveTo(wolf.position(), 0, 0);
            existing.setUUID(identity);
            helper.assertTrue(level.addFreshEntity(existing), "Could not set up the already living identity");
            helper.assertTrue(ReviveService.restore(caster, row) == ReviveService.Check.ALREADY_EXISTS
                    && records.findDead(caster.getUUID(), row.id()) == null && !records.isBack(identity)
                    && level.getEntity(identity) == existing,
                    "A live UUID must refuse reviving and drop the stale record without registering a return");
            helper.succeed();
        } finally {
            wolf.discard();
            existing.discard();
            caster.discard();
        }
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o46ReturnedUuidSurvivesUnloadUntilAnotherDeath(GameTestHelper helper) {
        ServerPlayer caster = caster(helper);
        ServerLevel level = helper.getLevel();
        var wolf = helper.spawn(EntityType.WOLF, new Vec3(0.5, 1, 1.5));
        wolf.setTame(true, true);
        wolf.setOwnerUUID(caster.getUUID());
        UUID identity = wolf.getUUID();
        ReviveRecords records = ReviveRecords.get(level.getServer());
        try {
            helper.assertValueEqual(ReviveService.registerRevive(caster, wolf), ReviveService.Check.OK,
                    "Could not register an owned wolf");
            wolf.kill();
            var first = records.deadFor(caster.getUUID()).getFirst();
            wolf.discard();
            helper.assertTrue(ReviveService.restore(caster, first) == ReviveService.Check.OK && records.isBack(identity),
                    "A successful revive did not register the original UUID");

            var restored = level.getEntity(identity);
            CompoundTag savedBody = new CompoundTag();
            helper.assertTrue(restored != null && restored.save(savedBody), "Could not save the returned wolf");
            restored.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            var registries = level.registryAccess();
            var reloadedRecords = ReviveRecords.load(records.save(new CompoundTag(), registries), registries);
            helper.assertTrue(level.getEntity(identity) == null && reloadedRecords.isBack(identity)
                    && ReviveService.restore(caster, first) == ReviveService.Check.ALREADY_EXISTS,
                    "An unloaded revived UUID lost its persisted duplicate protection");

            var reloaded = (Wolf) EntityType.create(savedBody, level).orElseThrow();
            helper.assertTrue(reloaded.getUUID().equals(identity) && level.addFreshEntity(reloaded),
                    "Could not reload the returned wolf");
            helper.assertValueEqual(ReviveService.registerRevive(caster, reloaded), ReviveService.Check.OK,
                    "Could not register the returned wolf for a later death");
            Consumer<LivingDeathEvent> cancelDeath = event -> {
                if (event.getEntity() == reloaded) {
                    reloaded.setHealth(reloaded.getMaxHealth());
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, cancelDeath);
            try {
                reloaded.kill();
            } finally {
                NeoForge.EVENT_BUS.unregister(cancelDeath);
            }
            helper.assertTrue(reloaded.isAlive() && records.isBack(identity) && records.deadFor(caster.getUUID()).isEmpty()
                            && records.live(caster.getUUID(), identity) != null,
                    "A cancelled death released the returned UUID or consumed the new registration");

            reloaded.invulnerableTime = 0;
            reloaded.kill();
            reloaded.discard();
            helper.assertTrue(!records.isBack(identity) && !reloaded.isAlive(), "The next death left the UUID in back");
            var second = records.deadFor(caster.getUUID()).getFirst();
            helper.assertTrue(!second.deathId().equals(first.deathId()) && second.identity().equals(identity)
                    && ReviveService.restore(caster, second) == ReviveService.Check.OK,
                    "The new death did not allow another revive of the original UUID");
            helper.succeed();
        } finally {
            discardReviveFixture(level, records, identity);
            caster.discard();
        }
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o45ReviveKeepsTheStandFromDeath(GameTestHelper helper) {
        ServerPlayer caster = caster(helper);
        ServerLevel level = helper.getLevel();
        var zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(0.5, 1, 1.5));
        UUID identity = zombie.getUUID();
        var records = ReviveRecords.get(level.getServer());
        try {
            var power = PowerClass.STAND.attachGet(zombie);
            power.setStand(ModStands.STAR_PLATINUM.get());
            helper.assertTrue(power.getPowerType() == ModStands.STAR_PLATINUM.get(), "Could not give the first Stand");
            registerGeneral(helper, caster, zombie);
            power.setStand(ModStands.HIEROPHANT_GREEN.get());
            helper.assertTrue(power.getPowerType() == ModStands.HIEROPHANT_GREEN.get(),
                    "Could not give the target a second Stand before death");
            zombie.kill();
            var row = records.deadFor(caster.getUUID()).getFirst();
            zombie.discard();
            if (TwohCorpseLimits.restrictionsEnabled()) {
                equipCorpseParts(helper, caster, 0, List.of("heart"));
            }
            helper.assertTrue(ReviveService.restore(caster, row) == ReviveService.Check.OK, "Could not revive the target");
            helper.assertTrue(level.getEntity(identity) instanceof LivingEntity revived
                    && PowerClass.STAND.attachGet(revived).getPowerType() == ModStands.HIEROPHANT_GREEN.get(),
                    "The revived entity did not keep the Stand present at death");
            helper.succeed();
        } finally {
            zombie.discard();
            discardReviveFixture(level, records, identity);
            caster.discard();
        }
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o47NonHardcoreDeathCreatesNoPlayerRecord(GameTestHelper helper) {
        ServerPlayer caster = caster(helper);
        var target = new TwohMockPlayer(helper);
        ServerLevel level = helper.getLevel();
        ReviveRecords records = ReviveRecords.get(level.getServer());
        try {
            helper.assertTrue(!level.getServer().isHardcore(), "This fixture needs ordinary difficulty");
            NetworkRegistry.configureMockConnection(target.connection.getConnection());
            level.addNewPlayer(target);
            target.setGameMode(GameType.SURVIVAL);
            if (TwohCorpseLimits.restrictionsEnabled()) {
                TwohCorpsePartIdsGameTests.publishHeldParts(caster, TwohCorpsePartIdsGameTests.FULL_CORPSE);
            }
            helper.assertValueEqual(ReviveService.registerRevive(caster, target), ReviveService.Check.DISABLED,
                    "The ordinary server accepted a live player registration");
            helper.assertTrue(!records.hasSnapshots(target.getUUID()), "The refused player registration saved a row");
            // A registration taken when the server was hardcore must still be checked at death.
            var snapshot = ReviveSnapshot.capture(caster.getUUID(), target, ReviveService.rules(), ReviveSnapshot.DEFAULT_MAX_BYTES);
            helper.assertTrue(snapshot != null && records.remember(caster.getUUID(), snapshot, ReviveService.limits()),
                    "Could not store the player snapshot");
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(target, level.damageSources().genericKill()));
            helper.assertTrue(records.deadFor(caster.getUUID()).isEmpty() && !records.hasSnapshots(target.getUUID()),
                    "A player death outside hardcore produced a revive record");
            helper.succeed();
        } finally {
            target.discard();
            caster.discard();
        }
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o47HardcoreReviveUsesNativePlayerList(GameTestHelper helper) {
        verifyHardcoreRevive(helper, false);
        verifyHardcoreRevive(helper, true);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohRevive")
    public static void o47OfflineHardcoreReviveKeepsDeathRecord(GameTestHelper helper) {
        withHardcoreDeath(helper, fixture -> {
            var target = fixture.target();
            UUID identity = target.getUUID();
            var players = target.getServer().getPlayerList();
            players.remove(target);
            helper.assertTrue(players.getPlayer(identity) == null, "The fixture player is still online");

            var record = fixture.row();
            if (TwohCorpseLimits.restrictionsEnabled()) {
                equipCorpseParts(helper, fixture.caster(), 0, CORPSE_PARTS);
            }
            var result = ReviveService.restore(fixture.caster(), record, new ArrayList<>(), 0, true);
            helper.assertValueEqual(result, ReviveService.Check.OFFLINE, "Offline hardcore restore result");
            var records = fixture.records();
            helper.assertTrue(records.findDead(fixture.caster().getUUID(), record.id()) != null
                            && records.death(record.deathId()) != null && !records.isBack(identity)
                            && fixture.armorDrop().isAlive(),
                    "Offline refusal consumed the death record, marked the player back, or removed their drop");
        });
        helper.succeed();
    }

    private static void verifyHardcoreRevive(GameTestHelper helper, boolean respawnedAsSpectator) {
        withHardcoreDeath(helper, fixture -> {
            var deadPlayer = fixture.target();
            UUID identity = deadPlayer.getUUID();
            var players = deadPlayer.getServer().getPlayerList();
            var previous = deadPlayer;
            if (respawnedAsSpectator) {
                deadPlayer.connection.handleClientCommand(
                        new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
                previous = players.getPlayer(identity);
                helper.assertTrue(previous != null && previous != deadPlayer && previous.isAlive(),
                        "The normal respawn request did not replace the dead player");
                // GameTestServer suppresses vanilla's hardcore switch after its native respawn.
                previous.setGameMode(GameType.SPECTATOR);
                helper.assertTrue(previous.isSpectator(), "Could not enter the hardcore spectator state");
                previous.getInventory().setItem(6, new ItemStack(Items.STICK, 3));
                previous.giveExperienceLevels(2);
            }

            var departure = previous.position();
            var caster = fixture.caster();
            preparePeakRevive(helper, caster, fixture.row(), true);
            var result = ReviveService.restore(caster, fixture.row(), new ArrayList<>(), 0, true);
            helper.assertValueEqual(result, ReviveService.Check.OK, "Online hardcore restore result");
            var restored = players.getPlayer(identity);
            helper.assertTrue(restored != null && restored.getUUID().equals(identity)
                            && restored.isAlive() && restored.connection.player == restored
                            && (respawnedAsSpectator ? restored == previous : restored != previous),
                    "The native player list did not retain the spectator or replace the dead player as required");
            helper.assertTrue(restored.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                    "Hardcore revive failed to return the player to the recorded survival mode");
            helper.assertTrue(restored.serverLevel() == caster.serverLevel()
                            && restored.distanceToSqr(caster) <= 9 && !restored.position().equals(departure),
                    "The revived player did not move beside the caster");
            helper.assertTrue(restored.getHealth() == 10 && restored.getFoodData().getFoodLevel() == 9
                            && restored.getFoodData().getSaturationLevel() == 2 && restored.hasEffect(MobEffects.GLOWING),
                    "The player's snapshot or half-health floor was lost");
            int expectedExperience = respawnedAsSpectator ? 2 : 0;
            helper.assertTrue(restored.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                            && !fixture.armorDrop().isAlive() && restored.experienceLevel == expectedExperience
                            && TwohSoulEnergy.get(restored) == 37,
                    "The native revive changed experience, failed to return armour, or lost the soul attachment");
            if (respawnedAsSpectator) {
                ItemStack carried = restored.getInventory().getItem(6);
                helper.assertTrue(carried.is(Items.STICK) && carried.getCount() == 3,
                        "Hardcore revive replaced the spectator's current inventory");
            }
            helper.assertTrue(fixture.records().isBack(identity)
                            && fixture.records().findDead(caster.getUUID(), fixture.row().id()) == null,
                    "The successful player revive did not consume the record");
        });
    }

    private static void registerGeneral(GameTestHelper helper, ServerPlayer caster, LivingEntity target) {
        if (TwohCorpseLimits.restrictionsEnabled()) {
            helper.assertValueEqual(ReviveService.registerRevive(caster, target), ReviveService.Check.CORPSE_PART_REQUIRED,
                    "General registration without the heart");
            TwohCorpsePartIdsGameTests.publishHeldParts(caster, Set.of(TwohCorpseLimits.part("heart")));
        }
        helper.assertValueEqual(ReviveService.registerRevive(caster, target), ReviveService.Check.OK,
                "Could not register an ordinary creature");
        if (TwohCorpseLimits.restrictionsEnabled()) TwohCorpsePartIdsGameTests.publishHeldParts(caster, Set.of());
    }

    private static void registerPeak(GameTestHelper helper, ServerPlayer caster, LivingEntity target, boolean hardcore) {
        if (TwohCorpseLimits.restrictionsEnabled()) {
            helper.assertValueEqual(ReviveService.registerRevive(caster, target, hardcore),
                    ReviveService.Check.CORPSE_ALL_NINE_REQUIRED, "Peak registration without the complete corpse");
            TwohCorpsePartIdsGameTests.publishHeldParts(caster, TwohCorpsePartIdsGameTests.FULL_CORPSE);
        }
        var setting = hardcore ? TwohConfig.ALLOW_HARDCORE_REVIVE : TwohConfig.ALLOW_BOSS_REVIVE;
        boolean enabled = TwohConfig.value(setting);
        try {
            setting.set(false);
            helper.assertValueEqual(ReviveService.registerRevive(caster, target, hardcore), ReviveService.Check.DISABLED,
                    "Registration ignored the server's revive setting");
            helper.assertTrue(!ReviveRecords.get(caster.server).hasSnapshots(target.getUUID()),
                    "A refused registration left a boss or player snapshot");
        } finally {
            setting.set(enabled);
        }
        helper.assertValueEqual(ReviveService.registerRevive(caster, target, hardcore), ReviveService.Check.OK,
                "Could not register the boss or hardcore player");
        if (TwohCorpseLimits.restrictionsEnabled()) TwohCorpsePartIdsGameTests.publishHeldParts(caster, Set.of());
    }

    private static void preparePeakRevive(GameTestHelper helper, ServerPlayer caster, ReviveRecords.DeadRecord row,
                                          boolean hardcore) {
        var all = CORPSE_PARTS.stream().map(TwohCorpseLimits::part).collect(Collectors.toUnmodifiableSet());
        var operation = TheWorldOverHeavenAddon.id("revive");
        String variant = hardcore ? "player" : "boss";
        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        for (String eye : List.of("left_eye", "right_eye")) {
            var nine = CORPSE_PARTS.stream().filter(part -> !part.equals(eye)).toList();
            var incomplete = nine.stream().map(TwohCorpseLimits::part).collect(Collectors.toUnmodifiableSet());
            var gate = TwohCorpseLimits.forParts(operation, incomplete).gates().get(variant);
            helper.assertTrue(gate != null && gate.requirement().allNine() && !gate.available(),
                    "The " + variant + " revival gate accepted nine parts without " + eye);
            if (restricted) {
                TwohCorpsePartIdsGameTests.publishHeldParts(caster, incomplete);
                helper.assertValueEqual(CorpsePower.partIds(caster), incomplete, "published nine parts without " + eye);
                helper.assertValueEqual(ReviveService.restore(caster, row, new ArrayList<>(), 0, hardcore),
                        ReviveService.Check.CORPSE_ALL_NINE_REQUIRED, "Revival without " + eye + " for " + variant);
                var records = ReviveRecords.get(caster.serverLevel().getServer());
                helper.assertTrue(records.findDead(caster.getUUID(), row.id()) != null && !records.isBack(row.identity()),
                        "The corpse gate consumed the death record or registered a return");
            }
        }
        helper.assertTrue(TwohCorpseLimits.forParts(operation, all).gates().get(variant).available(),
                "Ten parts must unlock " + variant + " revival");
        if (restricted) {
            TwohCorpsePartIdsGameTests.publishHeldParts(caster, all);
            helper.assertValueEqual(CorpsePower.partIds(caster), all, "published ten parts for " + variant);
        }
    }

    private static void equipCorpseParts(GameTestHelper helper, ServerPlayer caster, int firstSlot, List<String> parts) {
        for (int index = 0; index < parts.size(); index++) {
            var part = TwohCorpseLimits.part(parts.get(index));
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(part), "Missing D4C corpse fixture item " + part);
            caster.getInventory().setItem(firstSlot + index, new ItemStack(BuiltInRegistries.ITEM.get(part)));
        }
        caster.tickCount += 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(caster));
    }

    private record HardcoreDeath(ServerPlayer caster, ServerPlayer target, ReviveRecords records,
            ReviveRecords.DeadRecord row, ItemEntity armorDrop) {}

    private static void withHardcoreDeath(GameTestHelper helper, Consumer<HardcoreDeath> verify) {
        var level = helper.getLevel();
        var server = level.getServer();
        var players = server.getPlayerList();
        var records = ReviveRecords.get(server);
        var caster = caster(helper);
        var deathPos = new BlockPos(2, 1, 2);
        helper.setBlock(deathPos.below(), Blocks.STONE);
        var profile = new GameProfile(UUID.randomUUID(), "TwohReviveTarget");
        var clientInfo = ClientInformation.createDefault();
        var cookie = new CommonListenerCookie(profile, 0, clientInfo, false, ConnectionType.NEOFORGE);
        var target = new ServerPlayer(server, level, profile, clientInfo);
        var transport = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(transport);
        ItemEntity armorDrop = null;
        try {
            NetworkRegistry.configureMockConnection(transport);
            players.placeNewPlayer(transport, target, cookie);
            TwohTestIsolation.of(helper).guard(target);
            target.setGameMode(GameType.SURVIVAL);
            target.moveTo(helper.absoluteVec(Vec3.atBottomCenterOf(deathPos)), 0, 0);
            target.setRespawnPosition(level.dimension(), helper.absolutePos(deathPos), 0, true, false);
            target.setHealth(6);
            target.getFoodData().setFoodLevel(9);
            target.getFoodData().setSaturation(2);
            target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 400));
            registerPeak(helper, caster, target, true);
            target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            target.removeEffect(MobEffects.GLOWING);
            target.giveExperienceLevels(7);
            TwohSoulEnergy.set(target, 37);

            // The ordinary listener still runs with the GameTestServer flag after this fixture's death is recorded.
            Consumer<LivingDeathEvent> recordHardcoreDeath = event -> {
                if (event.getEntity() == target) {
                    ReviveService.recordDeath(level, target, true);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, LivingDeathEvent.class, recordHardcoreDeath);
            try {
                target.kill();
            } finally {
                NeoForge.EVENT_BUS.unregister(recordHardcoreDeath);
            }
            helper.assertTrue(target.isDeadOrDying() && players.getPlayer(target.getUUID()) == target,
                    "The native player did not die while registered");
            var rows = records.deadFor(caster.getUUID());
            helper.assertValueEqual(rows.size(), 1, "Hardcore player death record count");
            var row = rows.getFirst();
            var death = records.death(row.deathId());
            helper.assertTrue(row.category() == ReviveRecords.Category.PLAYER && death != null
                            && death.playerMode() == GameType.SURVIVAL,
                    "Native death did not record the player's survival mode");
            armorDrop = findDrop(level, death, Items.IRON_CHESTPLATE);
            helper.assertTrue(armorDrop != null && armorDrop.isAlive(), "The native armour drop was not recorded");
            verify.accept(new HardcoreDeath(caster, target, records, row, armorDrop));
        } finally {
            if (armorDrop != null) {
                armorDrop.discard();
            }
            UUID identity = target.getUUID();
            try {
                var active = players.getPlayer(identity);
                if (active != null) {
                    players.remove(active);
                }
            } finally {
                channel.finishAndReleaseAll();
                OverwriteMarks.clear(caster);
                records.forgetLiveSnapshot(caster.getUUID(), identity);
                records.dropDeadForIdentity(identity);
                records.clearBackOnDeath(identity);
                caster.discard();
            }
        }
    }

    private static ServerPlayer caster(GameTestHelper helper) {
        helper.setBlock(BlockPos.ZERO, Blocks.STONE);
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TwohReviveCaster"));
        player.moveTo(helper.absoluteVec(new Vec3(0.5, 1, 0.5)), 0, 0);
        PowerClass.STAND.attachGet(player).setStandInstance(
                Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
        return player;
    }

    private static void discardReviveFixture(ServerLevel level, ReviveRecords records, UUID identity) {
        if (level.getEntity(identity) instanceof LivingEntity body) {
            body.kill();
            body.discard();
        }
        records.dropDeadForIdentity(identity);
    }

    private static ItemEntity findDrop(ServerLevel level, ReviveRecords.DeathData death,
            net.minecraft.world.item.Item type) {
        for (var drop : death.drops()) {
            if (level.getEntity(drop.item().uuid()) instanceof ItemEntity item && item.getItem().is(type)) {
                return item;
            }
        }
        return null;
    }
}

