package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.ConversionCarrierPayload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteTuning;
import rotp.addons.twoh.overwrite.conversion.ConversionPrices;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.VesselLocations;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;

import static rotp.addons.twoh.overwrite.conversion.ConversionResult.Kind.BLOCK;
import static rotp.addons.twoh.overwrite.conversion.ConversionResult.Kind.CREATURE;
import static rotp.addons.twoh.overwrite.conversion.ConversionResult.Kind.ITEM;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohConversionGameTests {
    private static final BlockPos START = new BlockPos(2, 2, 2);
    private static final ResourceLocation FORM_DESTROYED = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "form_destroyed");
    private static final String BATCH = "twohConversion";

    private TwohConversionGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void o69ConvertedCowDiesNormallyAndRevivesAsCow(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        var identity = zombie.getUUID();
        zombie.setCustomName(net.minecraft.network.chat.Component.literal("before conversion"));
        zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
        helper.setBlock(BlockPos.ZERO, Blocks.STONE);
        PowerClass.STAND.attachGet(caster).setStand(StandType.fromId(TheWorldOverHeavenAddon.STAND_ID));
        publishPeak(helper, caster);
        helper.assertTrue(OverwriteMarks.contact(caster, zombie), "Could not mark the source zombie");
        var outcome = ConversionService.convert(caster, zombie, creature(EntityType.COW), 120, null, () -> true);
        helper.assertTrue(outcome.success() && outcome.representation() instanceof Cow && zombie.isRemoved(), "The cow did not replace the zombie");
        var cow = (Cow) outcome.representation();
        helper.assertTrue(OverwriteMarks.hasMark(caster, cow), "The source mark did not follow the cow");
        helper.assertValueEqual(ReviveService.registerRevive(caster, cow), ReviveService.Check.OK,
                "Could not register the converted cow for revival");
        var death = new AtomicInteger();
        var drops = new AtomicInteger();
        Consumer<LivingDeathEvent> watchDeath = event -> {
            if (event.getEntity() == cow && event.getSource().getEntity() == caster) death.incrementAndGet();
        };
        Consumer<LivingDropsEvent> watchDrops = event -> {
            if (event.getEntity() == cow && event.getDrops().stream().anyMatch(drop -> drop.getItem().is(Items.BEEF))) drops.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(watchDeath);
        NeoForge.EVENT_BUS.addListener(watchDrops);
        try {
            cow.hurt(caster.damageSources().playerAttack(caster), 100);
            helper.assertTrue(cow.isDeadOrDying() && cow.getKillCredit() == caster && death.get() == 1 && drops.get() == 1,
                    "Animal death lost its native flow, kill credit or loot");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(watchDeath);
            NeoForge.EVENT_BUS.unregister(watchDrops);
        }
        UUID link = ConversionService.deathConversion(cow).orElseThrow();
        var records = ReviveRecords.get(caster.server);
        var row = records.deadFor(caster.getUUID()).stream()
                .filter(candidate -> candidate.identity().equals(cow.getUUID())).findFirst().orElseThrow();
        helper.assertTrue(link.equals(records.death(row.deathId()).conversionId()), "Native death did not store the conversion UUID");
        cow.discard();
        helper.assertTrue(ReviveService.restore(caster, row) == ReviveService.Check.OK, "Native revive refused the cow's snapshot");
        var revived = (Cow) helper.getLevel().getEntity(cow.getUUID());
        helper.assertTrue(revived != null && ConversionService.deathConversion(revived).filter(link::equals).isPresent(),
                "Revive failed to retain the cow and its conversion record");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(ConversionService.record(caster.server, link).orElseThrow().active(),
                    "The old cow's deferred death invalidated the revived cow");
            var restore = ConversionService.restore(caster, link, () -> true);
            helper.assertTrue(restore.success() && restore.representation() instanceof Zombie && revived.isRemoved(), "Restore did not return the source zombie");
            var restored = (Zombie) restore.representation();
            helper.assertTrue(restored.getUUID().equals(identity) && restored.getName().getString().equals("before conversion")
                    && restored.getMainHandItem().is(Items.WOODEN_SWORD), "Restore lost the source snapshot");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_dead", timeoutTicks = 300)
    public static void aDeadCreaturesFormStaysOnRecordOnlyWhileItCanBeRevived(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var server = caster.server;
        PowerClass.STAND.attachGet(caster).setStand(StandType.fromId(TheWorldOverHeavenAddon.STAND_ID));
        publishPeak(helper, caster);
        var known = helper.spawn(EntityType.PIG, START);
        var stranger = helper.spawn(EntityType.PIG, START.offset(2, 0, 2));
        helper.assertTrue(OverwriteMarks.contact(caster, known)
                && ReviveService.registerRevive(caster, known) == ReviveService.Check.OK, "Could not register the pig for revival");
        var forms = new ArrayList<UUID>();
        for (var pig : List.of(known, stranger)) {
            var cell = pig.blockPosition();
            forms.add(ConversionService.convert(caster, pig, block(Blocks.OAK_PLANKS), 200, null, () -> true).recordId());
            helper.assertTrue(helper.getLevel().getBlockState(cell).is(Blocks.OAK_PLANKS)
                    && helper.getLevel().destroyBlock(cell, false), "Could not break the pig's block");
        }
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    var records = forms.stream().map(form -> ConversionService.record(server, form)).toList();
                    helper.assertTrue(records.stream().allMatch(record -> record.isPresent() && !record.get().active()),
                            "Both pigs must be dead and on record: " + records);
                    server.saveEverything(true, true, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(ConversionService.record(server, forms.getLast()).isEmpty(),
                        "The form of a dead creature that nobody can revive stays on record"))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(ConversionService.record(server, forms.getFirst()).isPresent(),
                            "The form of a creature that can be revived is forgotten");
                    ReviveRecords.get(server).dropDeadForIdentity(known.getUUID());
                })
                .thenWaitUntil(() -> helper.assertTrue(ConversionService.record(server, forms.getFirst()).isEmpty(),
                        "The form stays on record although nobody can revive the creature any more"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o69BreakingVesselBlockUsesOriginalDeathAndCredit(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        var identity = zombie.getUUID();
        var pos = zombie.blockPosition();
        helper.setBlock(BlockPos.ZERO, Blocks.STONE);
        PowerClass.STAND.attachGet(caster).setStand(StandType.fromId(TheWorldOverHeavenAddon.STAND_ID));
        publishPeak(helper, caster);
        helper.assertTrue(OverwriteMarks.contact(caster, zombie), "Could not mark the future block vessel");
        helper.assertValueEqual(ReviveService.registerRevive(caster, zombie), ReviveService.Check.OK,
                "Could not register the zombie before its conversion to a block");
        var outcome = ConversionService.convert(caster, zombie, block(Blocks.OAK_PLANKS), 200, null, () -> true);
        helper.assertTrue(outcome.success() && helper.getLevel().getBlockState(pos).is(Blocks.OAK_PLANKS), "Could not create the vessel block");
        var deaths = new AtomicInteger();
        Consumer<LivingDeathEvent> watch = event -> {
            if (event.getEntity().getUUID().equals(identity) && event.getEntity() instanceof Zombie
                    && event.getSource().getEntity() == caster && event.getSource().typeHolder().is(FORM_DESTROYED)) {
                deaths.incrementAndGet();
            }
        };
        var playerDrops = new AtomicInteger();
        Consumer<LivingDropsEvent> dropped = event -> {
            if (event.getEntity().getUUID().equals(identity) && event.isRecentlyHit()) playerDrops.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(watch);
        NeoForge.EVENT_BUS.addListener(dropped);
        helper.getLevel().addNewPlayer(caster);
        caster.setGameMode(GameType.SURVIVAL);
        try {
            helper.assertTrue(caster.gameMode.destroyBlock(pos), "Native block break failed");
            helper.assertTrue(deaths.get() == 1 && playerDrops.get() == 1, "Breaking the block skipped the attributed original death");
            helper.assertFalse(ConversionService.record(caster.server, outcome.recordId()).orElseThrow().active(), "Destroyed vessel remained active");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(watch);
            NeoForge.EVENT_BUS.unregister(dropped);
        }
        var records = ReviveRecords.get(caster.server);
        var row = records.deadFor(caster.getUUID()).stream().filter(dead -> dead.identity().equals(identity)).findFirst().orElse(null);
        helper.assertTrue(row != null && outcome.recordId().equals(records.death(row.deathId()).conversionId()),
                "Destroying the marked block vessel lost the original's revive row");
        var corpse = helper.getLevel().getEntity(identity);
        if (corpse != null) corpse.discard();
        helper.assertTrue(ReviveService.restore(caster, row) == ReviveService.Check.OK
                        && ConversionService.record(caster.server, outcome.recordId()).orElseThrow().active()
                        && ConversionService.record(caster.server, outcome.recordId()).orElseThrow().generation() == 1,
                "Native revive did not rebuild the block vessel");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void tntCreditsItsIgniterAfterVesselRemoval(GameTestHelper helper) {
        var victim = new TwohOnlinePlayer(helper, START).player();
        var author = new TwohOnlinePlayer(helper, START.offset(-3, 0, 0)).player();
        var igniter = new TwohOnlinePlayer(helper, START.offset(3, 0, 0)).player();
        author.setInvulnerable(true);
        igniter.setInvulnerable(true);
        igniter.setItemInHand(InteractionHand.MAIN_HAND, Items.FLINT_AND_STEEL.getDefaultInstance());

        var level = helper.getLevel();
        var pos = victim.blockPosition();
        var tntPos = START.offset(1, 0, 0);
        var conversion = ConversionService.convert(author, victim, block(Blocks.OAK_PLANKS), 200, null, () -> true);
        helper.assertTrue(conversion.success() && PlayerVessels.isBound(victim)
                        && level.getBlockState(pos).is(Blocks.OAK_PLANKS),
                "Could not create the player's block vessel");

        var playerKills = Stats.CUSTOM.get(Stats.PLAYER_KILLS);
        int igniterKills = igniter.getStats().getValue(playerKills);
        int authorKills = author.getStats().getValue(playerKills);
        var deaths = new AtomicInteger();
        Consumer<LivingDeathEvent> watch = event -> {
            if (event.getEntity() == victim) {
                helper.assertTrue(level.getBlockState(pos).isAir() && event.getSource().getEntity() == igniter
                                && event.getSource().typeHolder().is(FORM_DESTROYED),
                        "The victim died before removal or without the TNT igniter as its cause");
                deaths.incrementAndGet();
            }
        };
        Consumer<ExplosionEvent.Detonate> protect = event -> {
            if (event.getLevel() == level && event.getExplosion().getIndirectSourceEntity() == igniter) {
                helper.assertTrue(event.getAffectedBlocks().remove(pos), "The protected vessel was outside the blast");
            }
        };
        // The tests of the batch stand five blocks apart, inside the blast's reach: it must not hit their entities.
        var bounds = helper.getBounds();
        Consumer<ExplosionEvent.Detonate> contain = event -> {
            if (event.getLevel() == level && event.getExplosion().getIndirectSourceEntity() == igniter) {
                event.getAffectedEntities().removeIf(entity -> !bounds.intersects(entity.getBoundingBox())
                        && entity != victim && entity != author && entity != igniter);
            }
        };
        NeoForge.EVENT_BUS.addListener(watch);
        NeoForge.EVENT_BUS.addListener(contain);
        try {
            NeoForge.EVENT_BUS.addListener(protect);
            try {
                igniteAndDetonateTnt(helper, igniter, tntPos);
            }
            finally {
                NeoForge.EVENT_BUS.unregister(protect);
            }
            helper.assertTrue(level.getBlockState(pos).is(Blocks.OAK_PLANKS) && victim.isAlive()
                            && PlayerVessels.isBound(victim) && deaths.get() == 0
                            && igniter.getStats().getValue(playerKills) == igniterKills,
                    "The protected vessel was lost or awarded a kill");

            igniteAndDetonateTnt(helper, igniter, tntPos);
            helper.assertTrue(level.getBlockState(pos).isAir() && victim.isDeadOrDying() && deaths.get() == 1
                            && !PlayerVessels.isBound(victim),
                    "The destroyed vessel did not cause exactly one native death");
            helper.assertValueEqual(igniter.getStats().getValue(playerKills), igniterKills + 1, "TNT igniter player kills");
            helper.assertValueEqual(author.getStats().getValue(playerKills), authorKills, "Conversion author's player kills");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(watch);
            NeoForge.EVENT_BUS.unregister(contain);
        }
        helper.succeed();
    }

    private static void igniteAndDetonateTnt(GameTestHelper helper, ServerPlayer igniter, BlockPos local) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(local);
        helper.setBlock(local, Blocks.TNT);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var use = igniter.gameMode.useItemOn(igniter, level, igniter.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(use.consumesAction(), "Flint and steel did not ignite the TNT");
        var primed = level.getEntitiesOfClass(PrimedTnt.class, new AABB(pos), tnt -> tnt.getOwner() == igniter);
        helper.assertValueEqual(primed.size(), 1, "Native TNT primed by the igniter");
        var tnt = primed.getFirst();
        tnt.setNoGravity(true);
        tnt.setDeltaMovement(Vec3.ZERO);
        tnt.setFuse(1);
        tnt.tick();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o69ObjectVesselDeathPreservesAttacker(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        var identity = zombie.getUUID();
        var kind = ConversionResult.entity(helper.getLevel(), EntityType.MINECART).orElseThrow();
        helper.assertTrue(kind.kind() == ConversionResult.Kind.OBJECT, "Minecart was not an object");
        var conversion = ConversionService.convert(caster, zombie, kind, 220, null, () -> true);
        helper.assertTrue(conversion.success() && conversion.representation() instanceof AbstractMinecart, "Minecart conversion failed");
        var killed = new AtomicInteger();
        Consumer<LivingDeathEvent> listener = event -> {
            if (event.getEntity().getUUID().equals(identity) && event.getSource().getEntity() == caster) killed.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            helper.getLevel().addNewPlayer(caster);
            conversion.representation().hurt(caster.damageSources().playerAttack(caster), 100);
            helper.assertTrue(killed.get() == 1, "Minecart removal lost native attacker credit");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 140)
    public static void o69MorphKeepsStandAndInventoryAcrossNativeRespawn(GameTestHelper helper) {
        var online = new TwohOnlinePlayer(helper, START);
        var player = online.player();
        var power = PowerClass.STAND.attachGet(player);
        var standType = StandType.fromId(TheWorldOverHeavenAddon.STAND_ID);
        power.setStand(standType);
        player.getInventory().setItem(5, Items.APPLE.getDefaultInstance());
        player.setHealth(player.getMaxHealth() / 2);
        var calf = helper.spawn(EntityType.COW, START.offset(2, 0, 0));
        calf.setAge(0);

        var dragon = ConversionService.refusal(player, player, creature(EntityType.ENDER_DRAGON), FormAnswers.NONE, () -> true);
        helper.assertTrue(dragon == ResultCode.SUCCESS, "He cannot become a dragon: " + dragon);
        var morph = ConversionService.convert(player, player, creature(EntityType.COW), 580, null, () -> true);
        helper.assertTrue(morph.success() && morph.representation() == player, "Morph replaced or rejected the player");
        helper.assertTrue(player.getMaxHealth() == calf.getMaxHealth() && player.getHealth() == calf.getMaxHealth() / 2,
                "Morph did not preserve the health fraction against species health");
        helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - calf.getAttributeValue(Attributes.MOVEMENT_SPEED)) < 1E-6
                && Math.abs(player.getDimensions(Pose.STANDING).width() - calf.getDimensions(Pose.STANDING).width()) < 1E-6
                && Math.abs(player.getEyeHeight() - calf.getEyeHeight()) < 1E-6, "Morph geometry or speed did not come from the species");
        helper.assertTrue(power.canUsePower() && power.getPowerType() == standType && player.getInventory().getItem(5).is(Items.APPLE),
                "Morph lost the existing Stand or inventory");
        player.setHealth(0);
        player.die(helper.getLevel().damageSources().genericKill());
        var next = online.respawn();
        helper.runAfterDelay(2, () -> {
            var nextPower = StandPower.get(next);
            helper.assertTrue(PlayerForms.form(next).orElseThrow().entityType() == EntityType.COW
                    && next.getMaxHealth() == calf.getMaxHealth() && nextPower != null && nextPower.canUsePower()
                    && nextPower.getPowerType() == standType, "Ordinary respawn lost the morph stats or Stand");
            helper.assertTrue(ConversionService.restore(next, morph.recordId(), () -> true).success()
                    && PlayerForms.form(next).isEmpty() && next.getMaxHealth() == 20, "Restore left the morph or its attributes");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void twoDeathsInOneTickLeaveHimWhatHeIs(GameTestHelper helper) {
        var online = new TwohOnlinePlayer(helper, START);
        var morph = ConversionService.convert(online.player(), online.player(), creature(EntityType.COW), 580, null, () -> true);
        helper.assertTrue(morph.success(), "The player did not become a cow");
        for (int deaths = 0; deaths < 2; deaths++) {
            online.player().setHealth(0);
            online.player().die(helper.getLevel().damageSources().genericKill());
            online.respawn();
        }
        helper.runAfterDelay(2, () -> {
            var player = online.player();
            helper.assertTrue(PlayerForms.form(player).orElseThrow().entityType() == EntityType.COW
                            && ConversionService.record(player.server, morph.recordId()).orElseThrow().active(),
                    "After his second death in a tick he is no cow any more");
            helper.assertTrue(ConversionService.restore(player, morph.recordId(), () -> true).success() && PlayerForms.form(player).isEmpty(),
                    "His form could not be undone");
            helper.succeed();
        });
    }

    private static final Set<UUID> MANUAL_FORM_ZEROERS = new java.util.HashSet<>();

    static {
        rotp.core.api.stand.WorldStateExemptions.register(TheWorldOverHeavenAddon.id("conversion_zeroing_test"),
                entity -> MANUAL_FORM_ZEROERS.contains(entity.getUUID()));
    }

    @GameTest(template = "empty", batch = "twoh_conversion_zeroing")
    public static void manualZeroingRestoresOnlyThePlayersOwnConversion(GameTestHelper helper) {
        var caster = new TwohOnlinePlayer(helper, START).player();
        ServerPlayer zeroer = new TwohOnlinePlayer(helper, START.offset(1, 0, 0)).player();
        ServerPlayer other = new TwohOnlinePlayer(helper, START.offset(2, 0, 0)).player();
        PowerClass.STAND.attachGet(zeroer).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var level = helper.getLevel();
        var area = new net.minecraft.world.phys.AABB(helper.absolutePos(START)).inflate(8);
        try {
            var own = ConversionService.convert(caster, zeroer, item(Items.STICK), 160, null, () -> true);
            var bystander = ConversionService.convert(caster, other, item(Items.STICK), 160, null, () -> true);
            helper.assertTrue(own.success() && bystander.success() && PlayerVessels.isBound(zeroer),
                    "Conversion zeroing fixture did not bind both targets");
            MANUAL_FORM_ZEROERS.add(zeroer.getUUID());
            TwohMockPlayer.holdParts(zeroer, 1);
            rotp.core.api.stand.ZeroingEvent.post(zeroer, level, area, true);
            helper.assertTrue(PlayerVessels.isBound(zeroer) && ConversionService.record(caster.server, own.recordId()).isPresent(),
                    "Automatic zeroing restored the player's conversion");

            rotp.core.api.stand.ZeroingEvent.post(zeroer, level, area, false);
            helper.assertTrue(!PlayerVessels.isBound(zeroer) && !zeroer.isSpectator()
                            && ConversionService.record(caster.server, own.recordId()).isEmpty()
                            && PlayerVessels.isBound(other)
                            && ConversionService.record(caster.server, bystander.recordId()).isPresent(),
                    "Manual zeroing did not restore only its own conversion");

            var morph = ConversionService.convert(caster, zeroer,
                    ConversionResult.entity(level, EntityType.COW).orElseThrow(), 160, null, () -> true);
            helper.assertTrue(morph.success(), "Conversion zeroing fixture could not create a player form");
            helper.assertTrue(TwohTimeIntegration.restoreOtherSelfRecords(zeroer).equals(
                    java.util.Map.of(caster.getUUID(), 1)) && PlayerForms.form(zeroer).isEmpty(),
                    "Conversion restoration did not credit the writer exactly once");
        } finally {
            MANUAL_FORM_ZEROERS.remove(zeroer.getUUID());
            for (var row : ConversionService.recordsFor(caster)) {
                ConversionService.restore(caster, row.id(), () -> true);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 160)
    public static void o69ItemPickupContainerBreakAndGeneration(GameTestHelper helper) {
        var subject = new TwohOnlinePlayer(helper, START);
        var carrier = new TwohOnlinePlayer(helper, START.offset(1, 0, 0));
        var bound = subject.player();
        var holder = carrier.player();
        bound.setGameMode(GameType.ADVENTURE);
        var outcome = ConversionService.convert(holder, bound, item(Items.STICK), 160, null, () -> true);
        helper.assertTrue(outcome.success() && bound.isSpectator() && !ConversionService.keepsOverwriteAccess(bound),
                "An opposing player did not enter the restricted vessel state");
        var drop = (ItemEntity) outcome.representation();
        var old = drop.getItem().copy();
        drop.setNoPickUpDelay();
        drop.playerTouch(holder);
        helper.assertTrue(ConversionService.record(holder.server, outcome.recordId()).orElseThrow().site().kind() == VesselLocations.Kind.INVENTORY,
                "A native pickup did not move the bound pin to the carrier inventory");

        BlockPos chestPos = START.offset(0, 0, 2);
        helper.setBlock(chestPos, Blocks.CHEST);
        var chest = (ChestBlockEntity) helper.getBlockEntity(chestPos);
        helper.assertTrue(bound.openMenu(chest).isEmpty() && bound.containerMenu == bound.inventoryMenu,
                "A bound player opened the chest");
        holder.openMenu(chest);
        int slot = holder.getInventory().findSlotMatchingItem(old);
        chest.setItem(0, holder.getInventory().removeItemNoUpdate(slot));
        holder.closeContainer();
        helper.assertTrue(ConversionService.record(holder.server, outcome.recordId()).orElseThrow().site().kind() == VesselLocations.Kind.CONTAINER,
                "Closing a real chest did not move the pin into the container");
        holder.openMenu(chest);
        holder.getInventory().add(chest.removeItemNoUpdate(0));
        holder.closeContainer();
        var carried = holder.getInventory().removeItemNoUpdate(holder.getInventory().findSlotMatchingItem(old));
        var tossed = holder.drop(carried, false, true);
        helper.assertTrue(tossed != null, "Could not toss the vessel");
        helper.runAfterDelay(3, () -> {
            var site = ConversionService.record(holder.server, outcome.recordId()).orElseThrow().site();
            helper.assertTrue(tossed.getUUID().equals(site.entity()), "A real toss did not move the pin back to the entity: "
                    + site + ", tossed " + tossed.getUUID() + " removed " + tossed.getRemovalReason() + " holding " + tossed.getItem());
            tossed.hurt(holder.damageSources().playerAttack(holder), 10);
            helper.assertTrue(bound.isDeadOrDying() && bound.getKillCredit() == holder
                    && bound.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "Item destruction did not restore the saved mode and kill with credit");
            var next = subject.respawn();
            helper.runAfterDelay(2, () -> {
                var record = ConversionService.record(holder.server, outcome.recordId()).orElseThrow();
                helper.assertTrue(record.active() && record.generation() == 1 && PlayerVessels.isBound(next)
                        && !record.site().entity().equals(tossed.getUUID()), "Respawn did not issue the next vessel generation");
                var stale = new ItemEntity(helper.getLevel(), holder.getX(), holder.getY(), holder.getZ(), old);
                helper.getLevel().addFreshEntity(stale);
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(VesselLocations.token(stale.getItem()).isEmpty() && stale.getItem().is(Items.STICK)
                            && ConversionService.restore(holder, outcome.recordId(), () -> true).success(), "An old item kept its binding or blocked restoration");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 245)
    public static void cre3VInventoryCarrierIsSyncedOnlyToTheVesselSubject(GameTestHelper helper) {
        var subject = new TwohOnlinePlayer(helper, START);
        var carrier = new TwohOnlinePlayer(helper, START.offset(1, 0, 0));
        var bystander = new TwohOnlinePlayer(helper, START.offset(2, 0, 0));
        for (var online : List.of(subject, carrier, bystander)) {
            var connection = online.player().connection;
            NetworkRegistry.onMinecraftRegister(connection.getConnection(), Set.of(ConversionCarrierPayload.TYPE.id()));
            helper.assertTrue(connection.hasChannel(ConversionCarrierPayload.TYPE), "Carrier payload was not negotiated");
        }
        ServerPlayer holder = carrier.player();
        ServerPlayer observer = bystander.player();

        var cast = ConversionService.convert(holder, subject.player(), item(Items.STICK), 160, null, () -> true);
        helper.assertTrue(cast.success(), "Could not convert the subject to an item vessel");
        var item = (ItemEntity) cast.representation();
        var stamped = item.getItem().copy();
        item.setNoPickUpDelay();
        item.playerTouch(holder);

        BlockPos chestPos = START.offset(0, 0, 2);
        helper.setBlock(chestPos, Blocks.CHEST);
        var chest = (ChestBlockEntity) helper.getBlockEntity(chestPos);
        var dropped = new AtomicReference<ItemEntity>();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(subject.drainCarrierUpdates().contains(Optional.of(holder.getUUID())),
                        "The vessel subject did not receive the exact first carrier UUID"))
                .thenExecute(() -> {
                    holder.openMenu(chest);
                    int slot = holder.getInventory().findSlotMatchingItem(stamped);
                    chest.setItem(0, holder.getInventory().removeItemNoUpdate(slot));
                })
                .thenWaitUntil(() -> helper.assertTrue(subject.drainCarrierUpdates().contains(Optional.empty()),
                        "The carrier UUID stayed set after the stack left the inventory for an open chest"))
                .thenExecute(() -> {
                    holder.closeContainer();
                    holder.openMenu(chest);
                    holder.getInventory().add(chest.removeItemNoUpdate(0));
                    holder.closeContainer();
                })
                .thenWaitUntil(() -> helper.assertTrue(subject.drainCarrierUpdates().contains(Optional.of(holder.getUUID())),
                        "Taking the stack out of the chest did not restore the carrier UUID"))
                .thenExecute(() -> {
                    int slot = holder.getInventory().findSlotMatchingItem(stamped);
                    dropped.set(holder.drop(holder.getInventory().removeItemNoUpdate(slot), false, true));
                    helper.assertTrue(dropped.get() != null, "Could not drop the item vessel");
                })
                .thenWaitUntil(() -> helper.assertTrue(subject.drainCarrierUpdates().contains(Optional.empty()),
                        "Dropping the stack did not clear the previous holder UUID"))
                .thenExecute(() -> {
                    dropped.get().setNoPickUpDelay();
                    dropped.get().playerTouch(observer);
                })
                .thenWaitUntil(() -> helper.assertTrue(subject.drainCarrierUpdates().contains(Optional.of(observer.getUUID())),
                        "A different player picked up the vessel but their exact UUID did not arrive"))
                .thenExecute(() -> helper.assertTrue(ConversionService.restore(holder, cast.recordId(), () -> true).success(),
                        "Could not restore the vessel while it was carried"))
                .thenWaitUntil(() -> helper.assertTrue(subject.drainCarrierUpdates().contains(Optional.empty()),
                        "Restore did not clear the holder UUID"))
                .thenExecute(() -> helper.assertTrue(carrier.drainCarrierUpdates().isEmpty()
                                && bystander.drainCarrierUpdates().isEmpty(),
                        "Carrier updates reached a player other than the vessel subject"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 245)
    public static void o69ThreeMissesAndSightingReset(GameTestHelper helper) {
        var subject = new TwohOnlinePlayer(helper, START);
        var carrier = new TwohOnlinePlayer(helper, START.offset(1, 0, 0));
        var bound = subject.player();
        var holder = carrier.player();
        var cast = ConversionService.convert(holder, bound, item(Items.STICK), 100, null, () -> true);
        helper.assertTrue(cast.success(), "Could not bind the missed-sighting fixture");
        var drop = (ItemEntity) cast.representation();
        var stamp = drop.getItem().copy();
        drop.setNoPickUpDelay();
        drop.playerTouch(holder);
        var inventory = holder.getInventory();
        int slot = inventory.findSlotMatchingItem(stamp);
        var hidden = inventory.removeItemNoUpdate(slot);
        int untilCheck = 40 - Math.floorMod(holder.server.getTickCount() + cast.recordId().hashCode(), 40);
        helper.runAfterDelay(untilCheck + 2, () -> {
            helper.assertTrue(bound.isAlive() && PlayerVessels.isBound(bound), "The first miss destroyed an otherwise intact binding");
            inventory.setItem(slot, hidden);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close(holder, holder.inventoryMenu));
            inventory.removeItemNoUpdate(slot);
        });
        helper.runAfterDelay(untilCheck + 82, () -> {
            var record = ConversionService.record(holder.server, cast.recordId()).orElseThrow();
            helper.assertTrue(record.active() && record.generation() == 0, "Two misses after the sighting reset already gave the thing up");
        });
        helper.runAfterDelay(untilCheck + 122, () -> {
            var record = ConversionService.record(holder.server, cast.recordId()).orElseThrow();
            helper.assertTrue(bound.isAlive() && PlayerVessels.isBound(bound) && record.active() && record.generation() == 1
                            && record.site().kind() == VesselLocations.Kind.ENTITY,
                    "The third consecutive miss did not make the thing again: " + record);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 165)
    public static void o69UnavailablePlaceDoesNotCountAsMissing(GameTestHelper helper) {
        var subject = new TwohOnlinePlayer(helper, START);
        var carrier = new TwohOnlinePlayer(helper, START.offset(1, 0, 0));
        var holder = carrier.player();
        var cast = ConversionService.convert(holder, subject.player(), item(Items.STICK), 100, null, () -> true);
        helper.assertTrue(cast.success(), "Could not bind the unavailable-place fixture");
        var drop = (ItemEntity) cast.representation();
        drop.setNoPickUpDelay();
        drop.playerTouch(holder);
        var site = ConversionService.record(holder.server, cast.recordId()).orElseThrow().site();
        helper.assertTrue(site.kind() == VesselLocations.Kind.INVENTORY, "The original sighting was not in an inventory");
        carrier.close();
        BlockPos outside = holder.blockPosition().offset(8192, 0, 0);
        var unloaded = VesselLocations.observe(holder.server, VesselLocations.block(holder.serverLevel(), outside),
                new VesselLocations.Token(cast.recordId(), 0), BuiltInRegistries.BLOCK.getKey(Blocks.OAK_PLANKS));
        helper.assertTrue(unloaded.presence() == VesselLocations.Presence.UNAVAILABLE, "An unloaded chunk was reported missing");
        helper.runAfterDelay(124, () -> {
            helper.assertTrue(subject.player().isAlive() && PlayerVessels.isBound(subject.player()),
                    "An unavailable carrier inventory counted as three misses");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void o69SelfBindingKeepsOverwriteAndRestoresAfterRespawn(GameTestHelper helper) {
        var online = new TwohOnlinePlayer(helper, START);
        var self = online.player();
        var power = PowerClass.STAND.attachGet(self);
        power.setStand(StandType.fromId(TheWorldOverHeavenAddon.STAND_ID));
        var cast = ConversionService.convert(self, self, block(Blocks.OAK_PLANKS), 240, null, () -> true);
        helper.assertTrue(cast.success() && ConversionService.keepsOverwriteAccess(self) && power.canUsePower(),
                "A self vessel could no longer use SELF or its Stand");
        var cow = helper.spawn(EntityType.COW, START.offset(2, 0, 0));
        Vec3 pin = self.position();
        self.connection.handleTeleportToEntityPacket(new ServerboundTeleportToEntityPacket(cow.getUUID()));
        helper.assertTrue(self.position().equals(pin) && self.getCamera() == self, "The vessel escaped through spectator teleport");

        helper.assertTrue(power.getPowerType().summon(self, power), "The holder could not summon TWOH from the vessel");
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(self), "A self vessel could not open the actual overwrite page");
        var state = TwohOverwriteRuntime.state(self);
        var selfPage = state.session.open(self, state);
        helper.assertTrue(selfPage.self().snapshot().states().stream()
                        .anyMatch(row -> row.operation().equals(TheWorldOverHeavenAddon.id("form"))),
                "The bound holder had no SELF restore row");
        var stand = power.getSummonedStandEntity();
        var manual = power.getAbility("manual_control");
        helper.assertTrue(stand != null && manual != null && AbilityInput.withConditionCheck(manual, self),
                "The vessel blocked TWOH manual control");
        AbilityInput.keyPress((short) 511, manual, self, null, InputMethod.CLICK, 0, BufferingState.clickOnly(), manual.getAbilityId());
        AbilityInput.keyRelease((short) 511, self);
        helper.assertTrue(stand.isManuallyControlled() && EntityComponentController.getControlTarget(self) == stand
                && self.position().equals(pin), "TWOH manual control moved the holder off the pin");
        long souls = TwohSoulEnergy.get(self);
        cow.hurt(cow.damageSources().mobAttack(stand), 100);
        helper.assertTrue(cow.isDeadOrDying() && TwohSoulEnergy.get(self) > souls, "TWOH's kill yielded no ordinary souls");
        power.getPowerType().forceUnsummon(self, power);

        var breaker = new TwohMockPlayer(helper);
        breaker.setGameMode(GameType.CREATIVE);
        helper.getLevel().addNewPlayer(breaker);
        var site = ConversionService.record(self.server, cast.recordId()).orElseThrow().site();
        helper.assertTrue(breaker.gameMode.destroyBlock(BlockPos.containing(site.position())), "Could not destroy the holder's vessel");
        helper.assertTrue(self.isDeadOrDying() && self.getKillCredit() == breaker, "The destroyed self vessel did not give kill credit");
        var next = online.respawn();
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(ConversionService.keepsOverwriteAccess(next) && StandPower.get(next).canUsePower()
                    && ConversionService.record(next.server, cast.recordId()).orElseThrow().generation() == 1, "The holder returned without SELF after respawn");
            helper.assertTrue(ConversionService.restore(next, cast.recordId(), () -> true).success()
                    && !next.isSpectator(), "The holder could not restore his own form");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohConversionZeroingDuplication")
    public static void o69ZeroingAndCreativeDuplication(GameTestHelper helper) {
        var target = new TwohOnlinePlayer(helper, START);
        var cutter = new TwohOnlinePlayer(helper, START.offset(1, 0, 0));
        var player = target.player();
        var other = cutter.player();
        var cast = ConversionService.convert(other, player, item(Items.STICK), 60, null, () -> true);
        helper.assertTrue(cast.success(), "Could not bind for zeroing");
        var item = (ItemEntity) cast.representation();
        var original = item.getItem().copy();
        other.setGameMode(GameType.CREATIVE);
        other.connection.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket((short) 37, original.copy()));
        helper.assertTrue(other.inventoryMenu.getSlot(37).getItem().is(Items.STICK)
                && VesselLocations.token(other.inventoryMenu.getSlot(37).getItem()).isEmpty()
                && VesselLocations.token(item.getItem()).isPresent(), "A creative copy acquired the live vessel token");
        postFixtureZeroing(other, rotp.core.init.power.ModStands.THE_WORLD.get());
        helper.assertTrue(PlayerVessels.isBound(player), "Another user's rewind released the target");
        player.setHealth(0);
        player.die(helper.getLevel().damageSources().genericKill());
        var next = target.respawn();
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(PlayerVessels.isBound(next) && !item.isRemoved()
                    && ConversionService.record(other.server, cast.recordId()).orElseThrow().generation() == 0,
                    "The player's independent death consumed a living vessel");
            postFixtureZeroing(next, rotp.core.init.power.ModStands.STAR_PLATINUM.get());
            helper.assertTrue(!PlayerVessels.isBound(next) && !next.isSpectator() && item.isRemoved()
                    && ConversionService.record(other.server, cast.recordId()).isEmpty(), "The vessel's own zeroing did not release and consume it");
            helper.succeed();
        });
    }

    private static void postFixtureZeroing(ServerPlayer player, StandType stand) {
        PowerClass.STAND.attachGet(player).setStand(stand);
        TwohMockPlayer.holdParts(player, 1);
        MANUAL_FORM_ZEROERS.add(player.getUUID());
        try {
            ZeroingEvent.post(player, player.serverLevel(), player.getBoundingBox().inflate(12), false);
        } finally {
            TwohMockPlayer.holdParts(player, 0);
            MANUAL_FORM_ZEROERS.remove(player.getUUID());
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o70CorpseGateRefusesBeforeCostOrRecord(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        long before = TwohSoulEnergy.get(caster);
        StandProofGameTests.withProtectedItem(proof -> {
            var forbidden = ConversionService.convert(caster, zombie, item(proof), 100, null, () -> true);
            helper.assertTrue(forbidden.code() == ResultCode.SPECIAL && forbidden.recordId() == null && zombie.isAlive(),
                    "A stand_proof item could be created by conversion");
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(proof));
            var cargo = ConversionService.convert(caster, zombie, item(Items.STICK), 100, null, () -> true);
            helper.assertTrue(cargo.code() == ResultCode.SPECIAL && zombie.getMainHandItem().is(proof), "Conversion destroyed stand_proof cargo");
            zombie.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            var another = helper.spawn(EntityType.ZOMBIE, START.offset(1, 0, 0));
            var pos = another.blockPosition();
            var chestForm = ConversionService.convert(caster, another, block(Blocks.CHEST), 110, null, () -> true);
            helper.assertTrue(chestForm.success(), "Could not create the chest vessel");
            var chest = (ChestBlockEntity) helper.getLevel().getBlockEntity(pos);
            chest.setItem(0, new ItemStack(proof));
            helper.assertTrue(ConversionService.restore(caster, chestForm.recordId(), () -> true).code() == ResultCode.SPECIAL
                    && chest.getItem(0).is(proof), "A restore deleted the protected cargo added to a vessel");
            chest.setItem(0, ItemStack.EMPTY);
            helper.assertTrue(ConversionService.restore(caster, chestForm.recordId(), () -> true).success(), "An empty vessel would not restore");
        });
        var refused = ConversionService.convert(caster, zombie, creature(EntityType.COW), 100, null, () -> false);
        helper.assertTrue(refused.code() == ResultCode.REFUSED && refused.recordId() == null && zombie.isAlive()
                && ConversionService.recordsFor(caster).isEmpty() && TwohSoulEnergy.get(caster) == before,
                "A denied corpse gate changed souls, target or record");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o69LivingAndMorphPricesRetainTheirTerms(GameTestHelper helper) {
        var cost = new OverwriteCost(OverwriteTuning.DEFAULT);
        var cow = creature(EntityType.COW);
        var normal = ConversionPrices.vesselOrCreature(cost, LivingKind.MONSTER, 10, 20, cow, 5, 1, 1, 1, null);
        double life = 28.125; // The unrounded life of a half-dead zombie; half as much again for the body.
        helper.assertTrue(Math.abs(normal.rawSouls() - (1.5 * life + 20)) < 1E-6, "Life, body and cow cost " + normal.rawSouls());
        var vessel = ConversionPrices.vesselOrCreature(cost, LivingKind.MONSTER, 10, 20, item(Items.STICK), 5, 1, 1, 1,
                new Price(7, true));
        helper.assertTrue(Math.abs(vessel.rawSouls() - (1.5 * life + 7)) < 1E-6, "Item vessel pricing ignored the marginal item quote");
        helper.assertValueEqual(ConversionPrices.vesselOrCreature(cost, LivingKind.PLAYER, 20, 20, block(Blocks.DIRT), 1, 1,
                OverwriteCost.timeFactor(5 * 60 * 20, true), 1, new Price(1, true)).souls(), 451L, "A player as dirt for five minutes");
        helper.assertValueEqual(ConversionPrices.morph(cost, LivingKind.SELF, 20, 20, EntityType.COW, false, 1.25, 1, 1).souls(),
                200L, "Self cow morph");
        helper.assertValueEqual(ConversionPrices.morph(cost, LivingKind.SELF, 20, 20, EntityType.COW, true, 1.25, 1, 1).souls(),
                500L, "The same form with wings");
        helper.assertValueEqual(ConversionPrices.morph(cost, LivingKind.PLAYER, 20, 20, EntityType.COW, false, 1.25, 1, 1).souls(),
                695L, "Another player in it");
        var caster = new TwohMockPlayer(helper);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        var session = UUID.randomUUID();
        var cast = ConversionService.convert(caster, zombie, cow, normal.times(0.1).souls(), session, () -> true);
        helper.assertTrue(cast.success() && ConversionService.recordsInRealm(caster.server, session).size() == 1,
                "The realm-priced conversion did not retain its session");
        helper.assertTrue(!ConversionService.restoreRealm(caster.server, cast.recordId(), UUID.randomUUID()).success(),
                "An unrelated realm restored the conversion");
        var restore = ConversionService.restoreRealm(caster.server, cast.recordId(), session);
        helper.assertTrue(restore.success() && restore.representation() instanceof Zombie && cast.representation().isRemoved(),
                "Leaving the correct realm did not restore the original creature");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void starterCreatureFormMovesMarkAndRestoresImmediately(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        prepareStand(caster);
        long before = 25_000;
        TwohSoulEnergy.set(caster, before);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        zombie.removeFreeWill();
        zombie.setNoGravity(true);
        UUID original = zombie.getUUID();
        helper.assertTrue(OverwriteMarks.contact(caster, zombie), "The zombie could not be marked");
        var runtime = new TwohOverwriteRuntime();
        var state = TwohOverwriteRuntime.state(caster);
        helper.assertTrue(runtime.openPage(caster), "The actual page did not open");
        var page = state.session.open(caster, state);
        var target = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
        var form = formOperation(EntityType.COW, TargetMode.CROSSHAIR);
        var quote = TwohOverwriteChecks.check(caster, new TwohOverwriteRuntime.Bound(TargetKind.MARK, original, false),
                TwohOverwriteOrder.fromWire(form, null));
        helper.assertTrue(CorpsePower.partIds(caster).isEmpty() && quote.code() == Code.OK && quote.cost() > 0,
                "A marked common creature must have a positive form quote with zero parts: " + quote);
        TwohOverwriteWrites.arm(caster, new OverwriteClientPayloads.Arm(page.nonce(), target, form, -1));
        var record = ConversionService.recordsFor(caster).stream().findFirst().orElseThrow();
        var cow = helper.getLevel().getEntity(record.site().entity());
        helper.assertTrue(zombie.isRemoved() && cow instanceof Cow creature && OverwriteMarks.hasMark(caster, creature)
                        && record.paidSouls() == quote.cost() && TwohSoulEnergy.get(caster) == before - quote.cost(),
                "The starter form did not commit immediately at its quote or preserve the mark and record");

        var marked = state.session.open(caster, state);
        var result = marked.marks().stream().filter(row -> row.entityId() == cow.getId()).findFirst().orElseThrow();
        var restore = result.snapshot().states().stream()
                .filter(row -> row.operation().equals(TheWorldOverHeavenAddon.id("form"))).findFirst().orElseThrow();
        var operation = new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("restore_truth")),
                TargetMode.CROSSHAIR, 0, -1, -1, false, null, restore.index());
        long restoreBefore = TwohSoulEnergy.get(caster);
        TwohOverwriteWrites.arm(caster, new OverwriteClientPayloads.Arm(marked.nonce(),
                new TargetRef(TargetKind.MARK, result.row()), operation, -1));
        helper.assertTrue(cow.isRemoved() && helper.getLevel().getEntity(original) instanceof Zombie
                        && ConversionService.record(caster.server, record.id()).isEmpty()
                        && restore.restorePrice() == 0 && TwohSoulEnergy.get(caster) == restoreBefore,
                "Restoring one's own creature must return the original immediately for free");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bossFormsNeedSpineAndThreeParts(GameTestHelper helper) {
        if (!TwohCorpseLimits.restrictionsEnabled()) {
            helper.succeed();
            return;
        }
        var caster = new TwohMockPlayer(helper);
        prepareStand(caster);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        var boss = helper.spawn(EntityType.WITHER, START.north(2));
        try {
            helper.assertTrue(OverwriteMarks.contact(caster, zombie) && OverwriteMarks.contact(caster, boss),
                    "The common creature and boss must both be marked for the form quote");
            var commonSource = new TwohOverwriteRuntime.Bound(TargetKind.MARK, zombie.getUUID(), false);
            var bossSource = new TwohOverwriteRuntime.Bound(TargetKind.MARK, boss.getUUID(), false);
            var bossResult = TwohOverwriteOrder.fromWire(formOperation(EntityType.WITHER, TargetMode.CROSSHAIR), null);
            var commonResult = TwohOverwriteOrder.fromWire(formOperation(EntityType.COW, TargetMode.CROSSHAIR), null);
            helper.assertValueEqual(TwohOverwriteChecks.check(caster, bossSource, commonResult).code(),
                    Code.CORPSE_SPINE_AND_THREE_REQUIRED, "A boss source must be locked at the starter tier");

            var spine = TwohCorpseLimits.part("spine");
            var heart = TwohCorpseLimits.part("heart");
            var ears = TwohCorpseLimits.part("ears");
            var head = TwohCorpseLimits.part("head");
            for (Set<ResourceLocation> parts : List.of(Set.<ResourceLocation>of(), Set.of(spine, heart), Set.of(heart, ears, head))) {
                publishParts(helper, caster, parts);
                helper.assertValueEqual(TwohOverwriteChecks.check(caster, commonSource, bossResult).code(),
                        Code.CORPSE_SPINE_AND_THREE_REQUIRED, "Incomplete parts must not quote a boss result: " + parts);
            }

            publishParts(helper, caster, Set.of(spine, heart, ears));
            var quote = TwohOverwriteChecks.check(caster, commonSource, bossResult);
            helper.assertTrue(quote.code() == Code.OK && quote.cost() > 0
                            && TwohOverwriteChecks.check(caster, bossSource, commonResult).code() == Code.OK,
                    "Spine and exactly three parts must allow both boss forms");
            TwohSoulEnergy.set(caster, quote.cost());
            var written = TwohOverwriteWrites.write(caster, commonSource, new TargetRef(TargetKind.MARK, 0), bossResult);
            helper.assertValueEqual(written.code(), ResultCode.SUCCESS, "The approved boss form must execute");
            var record = ConversionService.recordsFor(caster).getFirst();
            try {
                var replacement = helper.getLevel().getEntity(record.site().entity());
                helper.assertTrue(zombie.isRemoved() && replacement != null && replacement.getType() == EntityType.WITHER
                                && record.paidSouls() == quote.cost() && TwohSoulEnergy.get(caster) == 0,
                        "The Wither must replace the source, create a record and charge the quoted souls");
            } finally {
                ConversionService.restore(caster, record.id(), () -> true);
            }
        } finally {
            boss.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void spineAndThreeUnlockOwnedItemVessels(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        prepareStand(caster);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        helper.assertTrue(OverwriteMarks.contact(caster, zombie), "Could not mark the creature to be made into an item");
        var bound = new TwohOverwriteRuntime.Bound(TargetKind.MARK, zombie.getUUID(), false);
        var target = new TargetRef(TargetKind.MARK, 0);
        var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR, 0, "", "",
                false, null, new TwohOverwriteOrder.ResultSelection(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick"), 1));
        if (TwohCorpseLimits.restrictionsEnabled()) {
            helper.assertValueEqual(TwohOverwriteChecks.check(caster, bound, order).code(),
                    Code.CORPSE_SPINE_AND_THREE_REQUIRED, "A starter cannot convert a creature into an item");
            publishParts(helper, caster, Set.of(TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"),
                    TwohCorpseLimits.part("ears")));
        }
        helper.assertValueEqual(TwohOverwriteChecks.check(caster, bound, order).code(), Code.NOT_OWNED,
                "The unlocked cross-kind form must still require material ownership");
        TwohOwnedItems.add(caster, Items.STICK);
        var quote = TwohOverwriteChecks.check(caster, bound, order);
        helper.assertTrue(quote.code() == Code.OK && quote.cost() > 0, "The owned item form should quote a positive cost: " + quote);
        TwohSoulEnergy.set(caster, quote.cost());
        var write = TwohOverwriteWrites.write(caster, bound, target, order);
        helper.assertValueEqual(write.code(), ResultCode.SUCCESS, "The unlocked living-to-item form must execute");
        var record = ConversionService.recordsFor(caster).getFirst();
        try {
            var item = helper.getLevel().getEntity(record.site().entity());
            helper.assertTrue(zombie.isRemoved() && item instanceof ItemEntity vessel && vessel.getItem().is(Items.STICK)
                            && record.paidSouls() == quote.cost() && TwohSoulEnergy.get(caster) == 0,
                    "The item must replace the creature while keeping a paid record for restoration");
        } finally {
            ConversionService.restore(caster, record.id(), () -> true);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o69FormGateAndSpawnVetoKeepSouls(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        prepareStand(caster);
        TwohSoulEnergy.set(caster, 25_000);
        if (TwohCorpseLimits.restrictionsEnabled()) {
            var self = new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false);
            var order = TwohOverwriteOrder.fromWire(formOperation(EntityType.COW, TargetMode.SELF), null);
            helper.assertTrue(TwohOverwriteChecks.check(caster, self, order).code() == Code.CORPSE_ALL_NINE_REQUIRED
                            && TwohSoulEnergy.get(caster) == 25_000 && ConversionService.recordsFor(caster).isEmpty(),
                    "The real corpse gate did not refuse a peak SELF form before writing");
        }
        publishPeak(helper, caster);
        var zombie = helper.spawn(EntityType.ZOMBIE, START);
        zombie.removeFreeWill();
        zombie.setNoGravity(true);
        helper.assertTrue(OverwriteMarks.contact(caster, zombie), "Could not mark the spawn-veto fixture");
        var bound = new TwohOverwriteRuntime.Bound(TargetKind.MARK, zombie.getUUID(), false);
        var order = TwohOverwriteOrder.fromWire(formOperation(EntityType.COW, TargetMode.CROSSHAIR), null);
        var check = TwohOverwriteChecks.check(caster, bound, order);
        helper.assertTrue(check.code() == Code.OK && check.cost() > 0, "Could not quote the spawn-veto fixture");
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        long before = TwohSoulEnergy.get(caster);
        var effects = new ArrayList<String>();
        var quoted = new java.util.concurrent.atomic.AtomicLong(-1);
        Consumer<RealityOverwriteEvent.Pre> pre = event -> {
            if (event.user() == caster && event.target() == zombie) {
                quoted.set(event.souls());
                if (TwohSoulEnergy.get(caster) == before) effects.add("Pre");
            }
        };
        Consumer<RealityOverwriteEvent.Post> post = event -> {
            if (event.user() == caster) effects.add("Post");
        };
        Consumer<EntityJoinLevelEvent> stop = event -> {
            if (event.getLevel() == helper.getLevel() && event.getEntity() instanceof Cow cow
                    && cow.position().distanceToSqr(zombie.position()) < 1) {
                if (quoted.get() > 0 && TwohSoulEnergy.get(caster) == before - quoted.get()) effects.add("spent");
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(pre);
        NeoForge.EVENT_BUS.addListener(post);
        NeoForge.EVENT_BUS.addListener(stop);
        try {
            var result = TwohOverwriteWrites.write(caster, bound, new TargetRef(TargetKind.MARK, 0), order);
            helper.assertTrue(result.code() == ResultCode.REFUSED_PROTECTED && effects.equals(List.of("Pre", "spent"))
                            && TwohSoulEnergy.get(caster) == before && zombie.isAlive() && ConversionService.recordsFor(caster).isEmpty(),
                    "Failed conversion did not preserve Pre, debit, refund and no Post: " + result + " " + effects);
        } finally {
            NeoForge.EVENT_BUS.unregister(stop);
            NeoForge.EVENT_BUS.unregister(post);
            NeoForge.EVENT_BUS.unregister(pre);
        }
        helper.succeed();
    }

    private static void prepareStand(ServerPlayer caster) {
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(caster);
        if (!StandPowerTransitions.insert(power, new StandInstance(stand)).applied() || !stand.summon(caster, power)) {
            throw new AssertionError("TWOH fixture could not summon");
        }
    }

    private static void publishPeak(GameTestHelper helper, ServerPlayer caster) {
        if (!TwohCorpseLimits.restrictionsEnabled()) return;
        publishParts(helper, caster, CorpsePower.allPartIds());
    }

    @SuppressWarnings("unchecked")
    private static void publishParts(GameTestHelper helper, ServerPlayer caster, Set<ResourceLocation> parts) {
        var held = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES
                .get(ResourceLocation.parse("rotp_d4c:held_saint_corpse"));
        helper.assertTrue(held != null, "The installed D4C did not publish corpse parts");
        caster.setData(held, parts);
        CorpsePower.refresh(caster);
        helper.assertValueEqual(CorpsePower.partIds(caster), parts, "Expected the real corpse tier to use the published parts");
    }

    private static Operation formOperation(EntityType<?> type, TargetMode mode) {
        return new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("form")), mode,
                0, -1, -1, false, new ResultRef(FormKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getId(type)), -1);
    }

    private static ConversionResult creature(EntityType<?> type) {
        return new ConversionResult(CREATURE, EntityType.getKey(type));
    }

    private static ConversionResult item(Item item) {
        return new ConversionResult(ITEM, BuiltInRegistries.ITEM.getKey(item));
    }

    private static ConversionResult block(net.minecraft.world.level.block.Block block) {
        return new ConversionResult(BLOCK, BuiltInRegistries.BLOCK.getKey(block));
    }
}
