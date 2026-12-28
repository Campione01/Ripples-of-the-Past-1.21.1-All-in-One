package rotp.addons.twoh.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohCreatureTestFixtures;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.api.control.ControlledMobBehaviorLeases;
import rotp.core.api.control.PlayerOperation;
import rotp.core.api.control.PlayerOperationPolicies;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohLivingOverwriteGameTests {
    private TwohLivingOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twohLivingOverwrite")
    public static void o10VitalHandlersAndEffectRestore(GameTestHelper helper) {
        try (TestPlayer author = new TestPlayer(helper)) {
            equipCorpsePart(helper, author, "heart");
            var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
            require(helper, apply(author, cow, "effect_beneficial", "minecraft:resistance", 1), "standing resistance");
            require(helper, apply(author, cow, "effect_hostile", "minecraft:weakness", 1), "standing weakness");
            require(helper, apply(author, cow, "harm", "", 4), "harm through resistance");
            helper.assertTrue(cow.getHealth() == 6, "Harm did not land in full");
            require(helper, apply(author, cow, "heal", "normal", 2), "healing");
            helper.assertTrue(cow.getHealth() == 8, "The healing amount was wrong");
            cow.addEffect(new MobEffectInstance(MobEffects.POISON, 200));
            cow.setTicksFrozen(25);
            cow.setRemainingFireTicks(20);
            cow.setAirSupply(30);
            require(helper, apply(author, cow, "restore_full", "", 0), "full restore");
            helper.assertTrue(cow.getHealth() == cow.getMaxHealth() && !cow.hasEffect(MobEffects.POISON)
                    && cow.hasEffect(MobEffects.WEAKNESS) && !cow.isOnFire() && cow.getTicksFrozen() == 0
                    && cow.getAirSupply() == cow.getMaxAirSupply(), "Full restore cleared a state or missed recovery");
            cow.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200));
            require(helper, apply(author, cow, "purge", "", 0), "purge");
            helper.assertTrue(!cow.hasEffect(MobEffects.MOVEMENT_SPEED) && cow.hasEffect(MobEffects.DAMAGE_RESISTANCE),
                    "Purge did not distinguish a potion from a standing beneficial effect");
            cow.addEffect(new MobEffectInstance(MobEffects.POISON, 100));
            require(helper, apply(author, cow, "cleanse", "", 0), "cleanse");
            helper.assertTrue(!cow.hasEffect(MobEffects.POISON) && cow.hasEffect(MobEffects.WEAKNESS),
                    "Cleanse did not distinguish a potion from a standing hostile effect");

            UUID state = state(cow, "effect_hostile").id();
            try (TestPlayer viewer = new TestPlayer(helper)) {
                helper.assertTrue(!restore(viewer, cow, state) && OverwriteStates.find(cow, state) != null,
                        "A player other than the author restored the record");
            }
            Consumer<MobEffectEvent.Remove> protection = event -> {
                if (event.getEntity() == cow && event.getEffect().equals(MobEffects.WEAKNESS)) {
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, MobEffectEvent.Remove.class, protection);
            try {
                helper.assertTrue(!restore(author, cow, state) && cow.hasEffect(MobEffects.WEAKNESS)
                        && OverwriteStates.find(cow, state) != null, "Refused removal committed state deletion");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(protection);
            }
            require(helper, restore(author, cow, state), "restore truth");
            helper.assertTrue(!cow.hasEffect(MobEffects.WEAKNESS) && OverwriteStates.find(cow, state) == null,
                    "Restore did not remove its specific effect");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", batch = "twohLivingOverwrite")
    public static void o10UndyingOnlyConsumesOnLethalDamage(GameTestHelper helper) {
        try (TestPlayer author = new TestPlayer(helper)) {
            equipCorpsePart(helper, author, "heart");
            var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
            require(helper, apply(author, cow, "undying", "", 0), "undying");
            cow.hurt(cow.damageSources().generic(), 1);
            helper.assertTrue(state(cow, "undying") != null, "Nonlethal damage consumed the state");
            cow.invulnerableTime = 0;
            cow.hurt(cow.damageSources().generic(), 20);
            helper.assertTrue(cow.getHealth() == cow.getMaxHealth() * 0.5F && state(cow, "undying") == null,
                    "Lethal damage did not consume the state and set half health");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", batch = "twohOverwritePosition")
    public static void o10PositionHandlersUseStandableLoadedDestinations(GameTestHelper helper) {
        var level = helper.getLevel();
        int feetY = 4; // Build the lane above the one-block template's barrier shell.
        var floor = new LinkedHashMap<BlockPos, BlockState>();
        try (TestPlayer author = new TestPlayer(helper)) {
            for (int x = -8; x <= 7; x++) {
                BlockPos pos = helper.absolutePos(new BlockPos(x, feetY - 1, 0));
                floor.put(pos, level.getBlockState(pos));
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
            Vec3 first = helper.absoluteVec(new Vec3(1.5, feetY, 0.5));
            Vec3 pulled = helper.absoluteVec(new Vec3(3.5, feetY, 0.5));
            Vec3 banished = helper.absoluteVec(new Vec3(-6.5, feetY, 0.5));
            author.setPos(first);
            author.setYRot(-90);
            helper.assertTrue(level.noBlockCollision(author, author.getBoundingBox()),
                    "Position fixture started the author inside a block at " + first);
            var cow = helper.spawn(EntityType.COW, new BlockPos(6, feetY, 0));
            try {
                var pull = OverwritePosition.plan(author, definition("pos_pull"), List.of(cow), PositionInput.Default.INSTANCE);
                require(helper, pull.plan() != null && OverwritePosition.apply(pull.plan(), 1000).changed(), "pull the subject");
                helper.assertTrue(cow.position().distanceToSqr(pulled) < 0.01,
                        "Pull expected the cow at " + pulled + ", found it at " + cow.position());
                var swap = OverwritePosition.plan(author, definition("pos_swap"), List.of(cow), PositionInput.Default.INSTANCE);
                require(helper, swap.plan() != null && OverwritePosition.apply(swap.plan(), 1000).changed(), "swap places");
                helper.assertTrue(author.position().distanceToSqr(pulled) < 0.01
                        && cow.position().distanceToSqr(first) < 0.01,
                        "Swap expected the author at " + pulled + " and the cow at " + first
                                + ", found the author at " + author.position() + " and the cow at " + cow.position());
                var banish = OverwritePosition.plan(author, definition("pos_banish"), List.of(cow),
                        new PositionInput.Coordinates(level.dimension().location(), banished));
                require(helper, banish.plan() != null && OverwritePosition.apply(banish.plan(), 1000).changed(), "banish the subject");
                helper.assertTrue(cow.position().distanceToSqr(banished) < 0.01,
                        "Banish expected the cow at " + banished + ", found it at " + cow.position());
            }
            finally {
                cow.discard();
            }
            helper.succeed();
        }
        finally {
            floor.forEach(level::setBlockAndUpdate);
        }
    }

    @GameTest(template = "empty", batch = "twohOverwriteEnrage")
    public static void o10EnrageAcquiresANearestTarget(GameTestHelper helper) {
        try (TestPlayer author = new TestPlayer(helper)) {
            // The one-block template's barrier shell reaches y=1.
            var pig = helper.spawn(EntityType.PIG, new BlockPos(1, 4, 0));
            var cow = helper.spawn(EntityType.COW, new BlockPos(2, 4, 0));
            pig.setNoGravity(true);
            cow.setNoGravity(true);
            helper.assertTrue(pig.getTarget() == null && pig.hasLineOfSight(cow),
                    "Enrage needs an idle subject with an unobstructed nearby target");
            require(helper, apply(author, pig, "will_enrage", "", 0), "enrage the subject");
            helper.succeedWhen(() -> {
                helper.assertTrue(pig.getTarget() == cow && !pig.isNoAi(),
                        "The behavior lease did not select the nearby subject");
                pig.discard();
                cow.discard();
            });
        }
    }

    @GameTest(template = "empty", batch = "twohLivingOverwrite")
    public static void o11StandingRecordsSurviveReloadTimeMilkAndNullification(GameTestHelper helper) {
        try (TestPlayer author = new TestPlayer(helper); TestPlayer negator = new TestPlayer(helper)) {
            equipCorpsePart(helper, author, "heart");
            var wolf = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2)));
            float max = wolf.getMaxHealth();
            require(helper, apply(author, wolf, "attr/max_health", "", 100), "max health");
            require(helper, apply(author, wolf, "effect_hostile", "minecraft:weakness", 1), "standing weakness");
            require(helper, apply(author, wolf, "will_ally", "", 0), "ally");
            require(helper, apply(author, wolf, "will_pacify", "", 0), "pacification");
            require(helper, apply(author, wolf, "will_forbid", "jump", 0), "forbidding jump");
            helper.assertTrue(wolf.getMaxHealth() == max * 2 && ControlledMobBehaviorLeases.isPeaceful(wolf),
                    "Initial modifiers or lease did not apply");

            CompoundTag tag = wolf.saveWithoutId(new CompoundTag());
            for (Tag row : tag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY)
                    .getList("rotp_twoh:overwrites", Tag.TAG_COMPOUND)) {
                ((CompoundTag) row).putLong("created_game_time", helper.getLevel().getGameTime() - 24001);
            }
            wolf.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            var loaded = Objects.requireNonNull(EntityType.WOLF.create(helper.getLevel()));
            loaded.load(tag);
            helper.assertTrue(helper.getLevel().addFreshEntity(loaded), "Could not reload the subject");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(author));
            StandNullificationEvent.post(negator, loaded.position(), 4, id("test_nullification"));
            loaded.removeAllEffects();
            loaded.addEffect(new MobEffectInstance(MobEffects.POISON, 100));
            require(helper, apply(author, loaded, "cleanse", "", 0), "cleanse the ordinary effect after reload");

            Bond bond = CreatureBonds.bondOf(loaded);
            MobEffectInstance effect = loaded.getEffect(MobEffects.WEAKNESS);
            helper.assertTrue(OverwriteStates.records(loaded).size() == 5 && OverwriteStates.authored(author).size() == 5
                    && loaded.getMaxHealth() == max * 2 && loaded.getAttributeValue(Attributes.JUMP_STRENGTH) == 0
                    && effect != null && effect.isInfiniteDuration() && effect.showIcon()
                    && bond != null && bond.owner().equals(author.getUUID()) && bond.until() == Bond.OPEN
                    && ControlledMobBehaviorLeases.isPeaceful(loaded) && !loaded.isNoAi(),
                    "A persistent record or its runtime effect was lost");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", batch = "twohLivingOverwrite")
    public static void o12PlayerDeathPolicyAndOptInExpiry(GameTestHelper helper) {
        boolean endsOnDeath = TwohConfig.overwriteEndsOnDeath();
        int autoEnd = TwohConfig.playerStateAutoEndSeconds();
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try (TestPlayer author = new TestPlayer(helper); TestPlayer target = new TestPlayer(helper);
             TestPlayer copy = new TestPlayer(helper, target.getGameProfile());
             TestPlayer cleared = new TestPlayer(helper, target.getGameProfile())) {
            equipCorpsePart(helper, author, "heart");
            TwohConfig.OVERWRITE_ENDS_ON_DEATH.set(false);
            TwohConfig.PLAYER_STATE_AUTO_END_SECONDS.set(0);
            server.setPvpAllowed(true);
            require(helper, apply(author, target, "attr/max_health", "", 100), "player attribute");
            require(helper, apply(author, target, "effect_hostile", "minecraft:weakness", 1), "player effect");
            copy.restoreFrom(target, false);
            NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(copy, helper.getLevel()));
            helper.assertTrue(OverwriteStates.records(copy).equals(OverwriteStates.records(target))
                    && copy.getMaxHealth() == 40 && copy.hasEffect(MobEffects.WEAKNESS),
                    "The default death clone did not keep and reapply both states");
            TwohConfig.OVERWRITE_ENDS_ON_DEATH.set(true);
            cleared.restoreFrom(target, false);
            helper.assertTrue(OverwriteStates.records(cleared).isEmpty(), "Opt-in death clearing kept states");

            // Exercise the running tick with records 30 seconds old without shifting the shared test world's clock.
            agePlayerRecords(copy, helper.getLevel().getGameTime() - 600);
            TwohConfig.PLAYER_STATE_AUTO_END_SECONDS.set(30);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.EntityTickEvent.Pre(copy));
            helper.assertTrue(state(copy, "effect_hostile") == null && state(copy, "attr/max_health") != null,
                    "The optional end did not remove only the hostile record at 30 seconds");
            OverwriteStates.restore(copy, state(copy, "attr/max_health").id());
            helper.succeed();
        }
        finally {
            TwohConfig.OVERWRITE_ENDS_ON_DEATH.set(endsOnDeath);
            TwohConfig.PLAYER_STATE_AUTO_END_SECONDS.set(autoEnd);
            server.setPvpAllowed(pvp);
        }
    }

    @GameTest(template = "empty", batch = "twohLivingOverwrite")
    public static void o14OpenPlayersHealthCapAndPvpGuard(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean playerErase = TwohConfig.allowPlayerErase();
        double cap = TwohConfig.playerHarmCapFraction();
        try (TestPlayer author = new TestPlayer(helper); TestPlayer target = new TestPlayer(helper)) {
            equipCorpsePart(helper, author, "heart");
            server.setPvpAllowed(true);
            helper.assertTrue(TwohConfig.ALLOW_PLAYER_ERASE.getDefault(), "Player erasure must default to enabled");
            TwohConfig.ALLOW_PLAYER_ERASE.set(TwohConfig.ALLOW_PLAYER_ERASE.getDefault());
            TwohConfig.PLAYER_HARM_CAP_FRACTION.set(1.0);
            Objects.requireNonNull(target.getAttribute(Attributes.MAX_HEALTH)).setBaseValue(100);
            target.setHealth(100);
            helper.assertTrue(valid(author, target, "harm", "", 40)
                    && !apply(author, target, "harm", "", 40) && target.getHealth() == 100,
                    "Harm should respect the target's vanilla spawn grace");
            for (int tick = 0; tick < 60; tick++) {
                target.tick();
            }
            require(helper, apply(author, target, "harm", "", 40), "open player harm");
            helper.assertTrue(target.getHealth() == 60, "The default player cap blocked full damage");

            target.invulnerableTime = 0;
            Objects.requireNonNull(target.getAttribute(Attributes.MAX_HEALTH)).setBaseValue(40);
            target.setHealth(40);
            TwohConfig.PLAYER_HARM_CAP_FRACTION.set(0.5);
            require(helper, apply(author, target, "harm", "", 40), "capped player harm");
            helper.assertTrue(target.getHealth() == 20, "Half-health cap did not reduce harm to 20");

            completeAscension(helper, author);
            TwohConfig.ALLOW_PLAYER_ERASE.set(false);
            helper.assertTrue(!valid(author, target, "erase", "", 0), "Erase ignored the player option");
            server.setPvpAllowed(false);
            helper.assertTrue(!valid(author, target, "harm", "", 4), "Harm ignored the server's PvP setting");
            server.setPvpAllowed(true);
            var scoreboard = server.getScoreboard();
            var team = scoreboard.addPlayerTeam("twoh" + UUID.randomUUID().toString().substring(0, 8));
            try {
                scoreboard.addPlayerToTeam(author.getScoreboardName(), team);
                scoreboard.addPlayerToTeam(target.getScoreboardName(), team);
                team.setAllowFriendlyFire(false);
                helper.assertTrue(!valid(author, target, "effect_hostile", "minecraft:weakness", 2),
                        "Hostile overwrite ignored vanilla team friendly-fire");
            }
            finally {
                scoreboard.removePlayerTeam(team);
            }
            require(helper, apply(author, target, "effect_hostile", "minecraft:weakness", 2), "hostile player state");
            helper.assertTrue(Objects.requireNonNull(target.getEffect(MobEffects.WEAKNESS)).getAmplifier() == 1,
                    "The default player policy clamped the hostile state");
            OverwriteStates.restore(target, state(target, "effect_hostile").id());
            TwohConfig.ALLOW_PLAYER_ERASE.set(true);
            TwohConfig.PLAYER_HARM_CAP_FRACTION.set(1.0);
            require(helper, apply(author, target, "erase", "", 0), "open player erase");
            helper.assertTrue(target.isAlive() && target.isSpectator(), "Player erase did not give free spectator mode");
            helper.succeed();
        }
        finally {
            server.setPvpAllowed(pvp);
            TwohConfig.ALLOW_PLAYER_ERASE.set(playerErase);
            TwohConfig.PLAYER_HARM_CAP_FRACTION.set(cap);
        }
    }

    @GameTest(template = "empty", batch = "twohLivingOverwrite")
    public static void o15EraseDiscardsWithoutDeathLootOrExperience(GameTestHelper helper) {
        try (TestPlayer author = new TestPlayer(helper)) {
            var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
            zombie.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            completeAscension(helper, author);
            long souls = TwohSoulEnergy.get(author);
            boolean[] emitted = {false, false, false};
            Consumer<LivingDropsEvent> loot = event -> {
                if (event.getEntity() == zombie) emitted[0] = true;
            };
            Consumer<LivingExperienceDropEvent> experience = event -> {
                if (event.getEntity() == zombie) emitted[1] = true;
            };
            Consumer<net.neoforged.neoforge.event.entity.living.LivingDeathEvent> death = event -> {
                if (event.getEntity() == zombie) emitted[2] = true;
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingDropsEvent.class, loot);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingExperienceDropEvent.class, experience);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true,
                    net.neoforged.neoforge.event.entity.living.LivingDeathEvent.class, death);
            try {
                require(helper, apply(author, zombie, "erase", "", 0), "erase a totem holder");
                helper.assertTrue(zombie.getRemovalReason() == Entity.RemovalReason.DISCARDED
                        && !emitted[0] && !emitted[1] && !emitted[2]
                        && zombie.getOffhandItem().is(Items.TOTEM_OF_UNDYING) && TwohSoulEnergy.get(author) == souls,
                        "Erase invoked combat death, consumed the totem, offered drops or credited souls");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(loot);
                NeoForge.EVENT_BUS.unregister(experience);
                NeoForge.EVENT_BUS.unregister(death);
            }
            helper.succeed();
        }
    }

    @GameTest(template = "empty", batch = "twohLivingOverwrite")
    public static void o16WillChangesRestoreNativeBondAndEnforceCaps(GameTestHelper helper) {
        int targetCap = TwohConfig.maxOverwritesPerTarget();
        int authorCap = TwohConfig.maxOverwritesPerAuthor();
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try (TestPlayer author = new TestPlayer(helper); TestPlayer original = new TestPlayer(helper)) {
            equipCorpsePart(helper, author, "head");
            server.setPvpAllowed(true);
            var wolf = helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2));
            helper.assertTrue(!wolf.isTame() && CreatureBonds.ownerOf(wolf) == null, "The wild wolf already had an owner");
            original.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BONE));
            wolf.getRandom().setSeed(0L);
            var interaction = wolf.mobInteract(original, InteractionHand.MAIN_HAND);
            helper.assertTrue(interaction.consumesAction() && wolf.isTame() && original.getUUID().equals(wolf.getOwnerUUID()),
                    "The native bone interaction did not tame the already spawned wolf");
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, original.getUUID()), "Native tame left a stale bond");
            require(helper, apply(author, wolf, "will_ally", "", 0), "overwrite existing bond");
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, author.getUUID()) && !wolf.isNoAi()
                    && CreaturePanels.profileFor(author, wolf) != null, "The written ally could not take core orders");
            require(helper, OverwriteStates.restore(wolf, state(wolf, "will_ally").id()), "restore native bond");
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, original.getUUID()), "Restore erased the native bond");

            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(1);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(1);
            require(helper, apply(author, wolf, "will_pacify", "", 0), "mob pacification");
            helper.assertTrue(ControlledMobBehaviorLeases.isPeaceful(wolf), "The behavior lease was not applied");
            require(helper, apply(author, wolf, "will_pacify", "", 0), "rewrite while at capacity");
            helper.assertTrue(!valid(original, wolf, "will_forbid", "move", 0), "The target cap allowed a second record");
            helper.assertTrue(!valid(author, original, "will_forbid", "move", 0), "The author cap allowed a second record");
            require(helper, OverwriteStates.restore(wolf, state(wolf, "will_pacify").id()), "release the behavior lease");
            helper.assertTrue(!ControlledMobBehaviorLeases.isPeaceful(wolf), "Restore left a behavior lease");
            require(helper, apply(author, wolf, "will_stop", "", 0), "pause mob AI");
            helper.assertTrue(MobAiPause.isPaused(wolf) && !wolf.isNoAi(), "Stop did not use the core pause");
            require(helper, OverwriteStates.restore(wolf, state(wolf, "will_stop").id()), "remove the pause record");
            require(helper, apply(author, original, "will_forbid", "containers", 0), "write a container prohibition");
            helper.assertTrue(PlayerOperationPolicies.intercept(original, PlayerOperation.MENU_OPEN_STANDARD)
                    && !PlayerOperationPolicies.intercept(original, PlayerOperation.CRAFT_RESULT_TAKE),
                    "The prohibition denied the wrong player operations");
            helper.assertTrue(!valid(author, original, "will_forbid", "move", 0), "A second prohibition is no second record");
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(2);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(2);
            require(helper, apply(author, original, "will_forbid", "move", 0), "forbid moving as well");
            helper.assertTrue(PlayerOperationPolicies.intercept(original, PlayerOperation.MENU_OPEN_STANDARD)
                    && original.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0
                    && original.getAttributeValue(Attributes.JUMP_STRENGTH) == 0, "One prohibition ended the other or missed an attribute");
            OverwriteStates.restore(original, state(original, "will_forbid").id());
            helper.assertTrue(!PlayerOperationPolicies.intercept(original, PlayerOperation.MENU_OPEN_STANDARD)
                    && original.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0, "The undo took the wrong prohibition");
            OverwriteStates.restore(original, state(original, "will_forbid").id());
            helper.succeed();
        }
        finally {
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(targetCap);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(authorCap);
            server.setPvpAllowed(pvp);
        }
    }

    @GameTest(template = "empty", batch = "twohLivingOverwrite")
    public static void o17RecallAndNegationUseCoreRoutes(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try (TestPlayer author = new TestPlayer(helper); TestPlayer target = new TestPlayer(helper)) {
            equipCorpsePart(helper, author, "right_eye", "left_eye");
            server.setPvpAllowed(true);
            StandPower power = PowerClass.STAND.attachGet(target);
            power.setStand(ModStands.THE_WORLD.get());
            require(helper, power.getPowerType().summon(target, power), "summon the target Stand");
            require(helper, apply(author, target, "recall_stand", "", 0), "recall the target Stand");
            helper.assertTrue(!power.isSummoned(), "The Stand remained active after recall");

            var observed = new java.util.HashMap<String, Double>();
            Consumer<StandNullificationEvent.Others> witness = event -> {
                if (event.isCaster(author)) {
                    observed.put(event.getSource().getPath(), event.getRadius());
                }
            };
            NeoForge.EVENT_BUS.addListener(StandNullificationEvent.Others.class, witness);
            try {
                author.addEffect(new MobEffectInstance(MobEffects.POISON, 200));
                require(helper, apply(author, author, "negate_self", "", 0), "self-negation");
                var zombie = EntityType.ZOMBIE.create(helper.getLevel());
                zombie.setPos(author.position());
                zombie.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200));
                helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "Could not spawn what the field takes from");
                require(helper, apply(author, author, "negate_field", "", 8), "field negation");
                helper.assertTrue(!author.hasEffect(MobEffects.POISON) && !zombie.hasEffect(MobEffects.MOVEMENT_SPEED)
                        && observed.get("negate_self") == 1.5 && observed.get("negate_field") == 8,
                        "Negation missed cleansing or the core nullification radius");
                zombie.discard();
            }
            finally {
                NeoForge.EVENT_BUS.unregister(witness);
            }
            helper.succeed();
        }
        finally {
            server.setPvpAllowed(pvp);
        }
    }

    private static void completeAscension(GameTestHelper helper, ServerPlayer author) {
        if (!TheWorldOverHeavenAddon.isTwoh(author)) {
            PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        }
        helper.assertTrue(TwohSoulEnergy.grantAscension(author), "The erasure fixture needs a completed Ascension");
    }

    private static void equipCorpsePart(GameTestHelper helper, ServerPlayer author, String... names) {
        if (!TwohCorpseLimits.restrictionsEnabled()) {
            return;
        }
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var parts = new HashSet<ResourceLocation>();
        for (int slot = 0; slot < names.length; slot++) {
            var part = TwohCorpseLimits.part(names[slot]);
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(part), "Missing D4C corpse fixture item " + part);
            author.getInventory().setItem(slot, new ItemStack(BuiltInRegistries.ITEM.get(part)));
            parts.add(part);
        }
        author.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(author));
        helper.assertTrue(CorpsePower.partIds(author).containsAll(parts), "D4C did not publish fixture parts " + parts);
    }

    @SuppressWarnings("unchecked") // This registry id is always OverwriteStates' record-list attachment.
    private static void agePlayerRecords(ServerPlayer player, long createdGameTime) {
        var type = (AttachmentType<List<OverwriteStates.StateRecord>>)
                Objects.requireNonNull(NeoForgeRegistries.ATTACHMENT_TYPES.get(id("overwrites")));
        player.setData(type, OverwriteStates.records(player).stream().map(record ->
                new OverwriteStates.StateRecord(record.id(), record.author(), record.authorName(),
                        record.operation(), record.handler(), record.option(), record.magnitude(), record.target(),
                        createdGameTime, record.soulsPaid(), record.hostile(), record.modifiers())).toList());
    }

    private static OverwriteOperationDefinition definition(String operation) {
        return Objects.requireNonNull(OverwriteDefinitions.current().operation(id(operation)), operation);
    }

    private static boolean valid(ServerPlayer author, LivingEntity target, String operation, String option, double value) {
        return LivingOverwriteHandlers.valid(author, target, definition(operation), option, value, null);
    }

    private static boolean apply(ServerPlayer author, LivingEntity target, String operation, String option, double value) {
        return LivingOverwriteHandlers.apply(author, target, definition(operation), option, value, null, 1000);
    }

    private static boolean restore(ServerPlayer author, LivingEntity target, UUID record) {
        return LivingOverwriteHandlers.apply(author, target, definition("restore_truth"), "", 0, record, 250);
    }

    private static OverwriteStates.StateRecord state(LivingEntity target, String operation) {
        return OverwriteStates.records(target).stream().filter(record -> record.operation().equals(id(operation)))
                .findFirst().orElse(null);
    }

    private static void require(GameTestHelper helper, boolean applied, String action) {
        helper.assertTrue(applied, "Could not " + action);
    }

    private static final class TestPlayer extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;

        TestPlayer(GameTestHelper helper) {
            this(helper, new GameProfile(UUID.randomUUID(), "ow" + UUID.randomUUID().toString().substring(0, 10)));
        }

        TestPlayer(GameTestHelper helper, GameProfile profile) {
            super(helper.getLevel().getServer(), helper.getLevel(), profile, ClientInformation.createDefault());
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        }

        @Override
        public void close() {
            StandPower power = StandPower.get(this);
            if (power != null && power.isSummoned()) {
                power.getPowerType().forceUnsummon(this, power);
            }
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
