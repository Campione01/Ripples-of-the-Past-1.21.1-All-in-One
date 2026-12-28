package rotp.addons.twoh;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.net.OverwriteWire.ChargeResult;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.ValueOverwrites;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.type.StandType;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class TwohValueOverwriteGameTests {
    private static final ResourceLocation TEST_ATTRIBUTE = id("test_value_attribute");
    private static final String MAX_HEALTH = "minecraft:generic.max_health";
    private static final String MAX_ABSORPTION = "minecraft:generic.max_absorption";

    private TwohValueOverwriteGameTests() {}

    private static void giveHeart(ServerPlayer player) {
        if (!ModList.get().isLoaded("rotp_d4c")) return;
        if (!TheWorldOverHeavenAddon.isTwoh(player)) {
            PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        }
        player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(TwohCorpseLimits.part("heart"))));
        player.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }

    @SubscribeEvent
    public static void registerTestAttribute(RegisterEvent event) {
        if (GameTestHooks.isGametestEnabled()) {
            event.register(Registries.ATTRIBUTE, TEST_ATTRIBUTE, () -> new RangedAttribute(
                    "attribute.name.rotp_twoh.test_value_attribute", 4, 2, 18));
        }
    }

    @SubscribeEvent
    public static void addTestAttribute(EntityAttributeModificationEvent event) {
        if (GameTestHooks.isGametestEnabled()) {
            event.add(EntityType.COW, BuiltInRegistries.ATTRIBUTE.getHolder(TEST_ATTRIBUTE).orElseThrow());
        }
    }

    @GameTest(template = "empty", batch = "twohValueOverwrite")
    public static void helpForOneselfCostsWhatTheShippedDataSays(GameTestHelper helper) {
        try (var holder = new FixturePlayer(helper)) {
            giveHeart(holder);
            holder.setHealth(1);
            helper.assertValueEqual(price(holder, holder, "heal", "normal", 20), 10L, "19 missing health");
            helper.assertValueEqual(price(holder, holder, "restore_full", "full", 0), 15L, "19 missing health and the rest");
            var effects = Map.of("regeneration", 100L, "resistance", 150L, "strength", 100L, "speed", 40L,
                    "fire_resistance", 60L, "water_breathing", 60L, "night_vision", 20L, "invisibility", 60L,
                    "slow_falling", 60L, "haste", 40L);
            effects.forEach((effect, souls) -> helper.assertValueEqual(
                    price(holder, holder, "effect_beneficial", "minecraft:" + effect, 1), souls, effect));
            if (TwohCorpseLimits.restrictionsEnabled()) {
                TwohCorpsePartIdsGameTests.publishHeldParts(holder, TwohCorpsePartIdsGameTests.FULL_CORPSE);
            }
            // These start at zero, so a quarter of their own value is no measure.
            helper.assertValueEqual(price(holder, holder, "attr/max_absorption", "", 20), 200L, "absorption +20");
            helper.assertValueEqual(price(holder, holder, "attr/luck", "", 5), 250L, "luck +5");
            helper.assertValueEqual(price(holder, holder, "attr/attack_knockback", "", 3), 150L, "attack knockback +3");
            helper.assertValueEqual(price(holder, holder, "attr/oxygen_bonus", "", 3), 150L, "oxygen +3");
            helper.assertValueEqual(price(holder, holder, "attr/scale", "", 100), 100L, "twice his size");
            helper.assertValueEqual(price(holder, holder, "attr/scale", "", -50), 100L, "half his size");
            helper.assertValueEqual(price(holder, holder, "individual_time", "", 0.5), 50L, "half his own time");
            helper.assertValueEqual(price(holder, holder, "individual_time", "", 2), 200L, "twice his own time");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohValueOverwrite")
    public static void o62HealthWritesLandThroughHurtAndHeal(GameTestHelper helper) {
        try (var holder = new FixturePlayer(helper); var player = new FixturePlayer(helper)) {
            giveHeart(holder);
            var wither = Objects.requireNonNull(EntityType.WITHER.create(helper.getLevel()));
            var zombie = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2)));
            helper.assertValueEqual(price(holder, player, "set_health", "", 1), 342L, "player health 20 to 1");
            helper.assertValueEqual(price(holder, wither, "set_health", "", 1), 1_436L, "wither health 300 to 1");
            helper.assertValueEqual(price(holder, zombie, "set_health", "", 0), 45L, "zombie health 20 to 0");
            helper.assertValueEqual(price(holder, player, "set_fire", "", 5), 90L, "five seconds of fire take five points");
            helper.assertValueEqual(price(holder, zombie, "set_fire", "", 5), 12L, "the same on a zombie");
            helper.assertValueEqual(price(holder, player, "set_fire", "", 60), 360L, "a minute of fire takes no more than his life");
            helper.assertValueEqual(price(holder, player, "set_freeze", "", 20), 90L, "twenty seconds of frost take five points");
            holder.setHealth(8);
            helper.assertValueEqual(price(holder, holder, "set_health", "", 20), 6L, "holder health 8 to 20");
            write(helper, holder, wither, "set_health", "", 1);
            helper.assertValueEqual(wither.getHealth(), 1F, "wither health with the full uncapped difference");

            helper.assertTrue(zombie.hurt(zombie.damageSources().generic(), 10), "Could not prime hurt cooldown");
            zombie.setHealth(20);
            zombie.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 3));
            ItemStack armor = new ItemStack(Items.DIAMOND_CHESTPLATE);
            armor.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .getHolderOrThrow(Enchantments.PROTECTION), 4);
            zombie.setItemSlot(EquipmentSlot.CHEST, armor);
            Objects.requireNonNull(zombie.getAttribute(Attributes.MAX_ABSORPTION)).setBaseValue(8);
            zombie.setAbsorptionAmount(7);
            write(helper, holder, zombie, "set_health", "", 17);
            helper.assertValueEqual(zombie.getHealth(), 17F, "health through armor, enchantment, resistance and cooldown");
            helper.assertValueEqual(zombie.getAbsorptionAmount(), 7F, "the existing absorption after the damage call");

            var healCalls = new AtomicInteger();
            Consumer<LivingHealEvent> healed = event -> {
                if (event.getEntity() == zombie && event.getAmount() == 3) {
                    healCalls.incrementAndGet();
                }
            };
            NeoForge.EVENT_BUS.addListener(LivingHealEvent.class, healed);
            try {
                write(helper, holder, zombie, "set_health", "", 40);
                helper.assertValueEqual(healCalls.get(), 1, "above-max write enters the native heal event");
                helper.assertValueEqual(zombie.getHealth(), 20F, "above-max health is clamped");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(healed);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohValueOverwrite", timeoutTicks = 140)
    public static void ownHealthCanBeLoweredWithPvpOff(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setNoGravity(true);
        level.addNewPlayer(player);
        var other = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(other.connection.getConnection());
        other.setNoGravity(true);
        level.addNewPlayer(other);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(stand);
        helper.assertTrue(stand.summon(player, power), "Could not summon the Stand");
        // ServerPlayer's separate login grace period expires naturally after 60 ticks.
        helper.runAfterDelay(65, () -> {
            boolean pvp = server.isPvpAllowed();
            try {
                server.setPvpAllowed(false);
                player.setHealth(20);
                TwohSoulEnergy.set(player, 1_000);
                var result = lowerHealth(player, TargetKind.SELF, TargetMode.SELF, player);
                helper.assertTrue(result.code() == ResultCode.SUCCESS && player.getHealth() == 12,
                        "PvP off stopped a player from lowering his own health: " + result + ", " + player.getHealth());
                helper.assertTrue(TwohSoulEnergy.get(player) < 1_000, "Lowering one's own health was free");
                other.setHealth(20);
                var refused = lowerHealth(player, TargetKind.CROSSHAIR, TargetMode.CROSSHAIR, other);
                helper.assertTrue(refused.code() == ResultCode.PVP_OFF && other.getHealth() == 20,
                        "PvP off no longer protects another player: " + refused);
            }
            finally {
                server.setPvpAllowed(pvp);
            }
            helper.succeed();
        });
    }

    private static ChargeResult lowerHealth(ServerPlayer author, TargetKind kind, TargetMode mode, ServerPlayer target) {
        return TwohOverwriteWrites.write(author, new TwohOverwriteRuntime.Bound(kind, target.getUUID(), false),
                new TargetRef(kind, -1), new TwohOverwriteOrder(id("set_health"), mode, 12, "", "", false, null));
    }

    @GameTest(template = "empty", batch = "twohValueOverwrite")
    public static void o62ZeroHealthUsesAttributedDeathAndNaturalSaves(GameTestHelper helper) {
        try (var holder = new FixturePlayer(helper)) {
            PowerClass.STAND.attachGet(holder).setStand(StandType.fromId(TheWorldOverHeavenAddon.STAND_ID));
            giveHeart(holder);
            var zombie = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 2)));
            // Undead mobs reject Regeneration, including the effect granted by a totem.
            var totem = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
            var undying = helper.spawn(EntityType.COW, new BlockPos(3, 1, 2));
            totem.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            write(helper, holder, undying, "undying", "", 0);
            var deaths = new AtomicInteger();
            Consumer<LivingDeathEvent> death = event -> {
                if (event.getEntity() == zombie || event.getEntity() == totem || event.getEntity() == undying) {
                    helper.assertTrue(event.getEntity() == zombie && event.getSource().getEntity() == holder
                            && event.getSource().is(TwohSoulEnergy.OVERWRITE_DAMAGE),
                            "Death did not use the ordinary, holder-attributed overwrite damage flow");
                    deaths.incrementAndGet();
                }
            };
            NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, death);
            try {
                long before = TwohSoulEnergy.get(holder);
                // The 12-soul monster floor scaled by a zombie's armor 2 and attack 3: 12 x 1.05 x 1.075 -> 14.
                helper.assertValueEqual(TwohSoulEnergy.killValue(zombie, false), 14L, "ordinary zombie kill award");
                write(helper, holder, zombie, "set_health", "", 0);
                helper.assertValueEqual(deaths.get(), 1, "zero health must fire the ordinary death event");
                helper.assertTrue(zombie.isDeadOrDying() && zombie.getKillCredit() == holder, "missing native kill credit");
                helper.assertValueEqual(TwohSoulEnergy.get(holder) - before, 21L, "rounded overwrite award at 1.5x");

                write(helper, holder, totem, "set_health", "", 0);
                helper.assertTrue(totem.isAlive() && totem.getHealth() == 1 && totem.getOffhandItem().isEmpty()
                        && totem.hasEffect(MobEffects.REGENERATION) && totem.getAbsorptionAmount() > 0,
                        "A carried totem must run its ordinary protection and effects");
                write(helper, holder, undying, "set_health", "", 0);
                helper.assertTrue(undying.getHealth() == undying.getMaxHealth() / 2
                        && OverwriteStates.records(undying).isEmpty(), "Undying did not intercept the lethal write");
                helper.assertValueEqual(deaths.get(), 1, "a native protection emitted a death");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(death);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohValueOverwrite", timeoutTicks = 140)
    public static void o62ZeroHealthPlayerRespawns(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var players = server.getPlayerList();
        var pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos.below(), Blocks.STONE);
        var profile = new GameProfile(UUID.randomUUID(), "owValueRespawn");
        var clientInfo = ClientInformation.createDefault();
        var cookie = new CommonListenerCookie(profile, 0, clientInfo, false, ConnectionType.NEOFORGE);
        var target = new ServerPlayer(server, level, profile, clientInfo);
        var transport = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(transport);
        Runnable cleanup = () -> {
            try {
                var active = players.getPlayer(profile.getId());
                if (active != null) {
                    players.remove(active);
                }
            }
            finally {
                channel.finishAndReleaseAll();
            }
        };
        try {
            NetworkRegistry.configureMockConnection(transport);
            players.placeNewPlayer(transport, target, cookie);
            TwohTestIsolation.of(helper).guard(target);
            target.setGameMode(GameType.SURVIVAL);
            target.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(pos)));
            target.setRespawnPosition(level.dimension(), helper.absolutePos(pos), 0, true, false);

            // ServerPlayer's separate login grace period expires naturally after 60 ticks.
            helper.runAfterDelay(65, () -> {
                boolean pvp = server.isPvpAllowed();
                try (var holder = new FixturePlayer(helper)) {
                    server.setPvpAllowed(true);
                    giveHeart(holder);
                    write(helper, holder, target, "set_health", "", 0);
                    helper.assertTrue(target.isDeadOrDying() && target.getKillCredit() == holder,
                            "The written player health did not use normal death");
                    var active = players.respawn(target, false, Entity.RemovalReason.KILLED);
                    helper.assertTrue(active != target && active.isAlive() && active.getHealth() == active.getMaxHealth()
                            && players.getPlayer(target.getUUID()) == active,
                            "The player's normal respawn did not replace the dead player");
                }
                finally {
                    server.setPvpAllowed(pvp);
                    cleanup.run();
                }
                helper.succeed();
            });
        }
        catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
    }

    @GameTest(template = "empty", batch = "twohValueOverwrite")
    public static void o62AttributeWritesUseRegistryAndNativeRange(GameTestHelper helper) {
        var cow = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.COW, new BlockPos(1, 1, 2)));
        var zero = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        var negative = helper.spawn(EntityType.COW, new BlockPos(3, 1, 2));
        for (var target : new LivingEntity[] {cow, zero, negative}) {
            target.setNoGravity(true);
        }
        for (var target : new LivingEntity[] {zero, negative}) {
            Objects.requireNonNull(target.getAttribute(Attributes.MAX_HEALTH)).setBaseValue(1.25);
            target.setHealth(1.25F);
        }
        var attribute = BuiltInRegistries.ATTRIBUTE.getHolder(TEST_ATTRIBUTE).orElseThrow();
        var instance = Objects.requireNonNull(cow.getAttribute(attribute));
        instance.addTransientModifier(new AttributeModifier(id("test_value_base"), 2, Operation.ADD_VALUE));
        instance.addTransientModifier(new AttributeModifier(id("test_value_scaled"), 0.5, Operation.ADD_MULTIPLIED_BASE));
        instance.addTransientModifier(new AttributeModifier(id("test_value_total"), 0.5, Operation.ADD_MULTIPLIED_TOTAL));
        try (var holder = new FixturePlayer(helper)) {
            // The writes below reach a third under and over the native value: a TWOH user with three parts.
            if (TwohCorpseLimits.restrictionsEnabled()) {
                PowerClass.STAND.attachGet(holder).setStand(TheWorldOverHeavenAddon.TWOH.get());
                TwohMaterialAreaRuntimeGameTests.giveSpineAndThree(holder);
            }
            var attrSet = definition("attr_set");
            var source = new TwohOverwriteOrder(attrSet.id(), TargetMode.CROSSHAIR, 9, "",
                    TEST_ATTRIBUTE.toString(), false, null);
            var decoded = TwohOverwriteOrder.fromWire(source.wire(-1), null);
            helper.assertTrue(attrSet.options().getFirst().equals(MAX_HEALTH) && source.equals(decoded),
                    "The synced option indices cannot select the registered fixture attribute");
            helper.assertValueEqual(price(holder, cow, "attr_set", MAX_HEALTH, 15), 71L,
                    "increasing max health by 50 percent costs 50, twice that as it helps, for the body of a cow");
            write(helper, holder, cow, "attr_set", MAX_HEALTH, 7.5);
            write(helper, holder, cow, "attr_set", decoded.option(), decoded.magnitude());
            helper.assertValueEqual(instance.getValue(), 9.0, "absolute attribute with additive and multiplicative modifiers");
            write(helper, holder, cow, "attr_set", TEST_ATTRIBUTE.toString(), 1024);
            helper.assertValueEqual(instance.getValue(), 18.0, "the test attribute's own upper range");
            helper.assertTrue(instance.getModifiers().size() == 4 && instance.hasModifier(ValueOverwrites.modifierId(TEST_ATTRIBUTE))
                    && OverwriteStates.records(cow).size() == 2 && cow.getMaxHealth() == 7.5,
                    "Replacing one absolute modifier lost another attribute or added multiple modifiers");
            var custom = OverwriteStates.records(cow).stream()
                    .filter(record -> record.option().equals(TEST_ATTRIBUTE.toString())).findFirst().orElseThrow();
            helper.assertTrue(OverwriteStates.restore(cow, custom.id()), "Could not restore the custom attribute");
            helper.assertValueEqual(instance.getValue(), 13.5, "restoration preserves unrelated modifiers");
            write(helper, holder, zero, "attr_set", MAX_HEALTH, 0);
            write(helper, holder, negative, "attr_set", MAX_HEALTH, -7);
        }
        helper.runAfterDelay(2, () -> {
            try {
                helper.assertTrue(cow.getHealth() == 7.5 && cow.getMaxHealth() == 7.5 && cow.isAlive(),
                        "The game's dirty-attribute update did not clamp health to the new max");
                helper.assertTrue(zero.getHealth() == 1 && zero.getMaxHealth() == 1 && zero.isAlive()
                        && negative.getHealth() == 1 && negative.getMaxHealth() == 1 && negative.isAlive(),
                        "Zero or negative max health must clamp to the attribute's minimum and leave the cow alive");
            }
            finally {
                for (var subject : new LivingEntity[] {cow, zero, negative}) {
                    for (var record : OverwriteStates.records(subject)) {
                        OverwriteStates.restore(subject, record.id());
                    }
                }
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohValueOverwrite")
    public static void o62OtherValuesUseNativeSettersAndCosts(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try (var holder = new FixturePlayer(helper); var player = new FixturePlayer(helper)) {
            server.setPvpAllowed(true);
            giveHeart(holder);
            var food = player.getFoodData();
            food.setFoodLevel(8);
            pricedWrite(helper, holder, player, "set_food", 14, 2);
            helper.assertValueEqual(food.getFoodLevel(), 14, "food setter");
            pricedWrite(helper, holder, player, "set_food", 9, 8);
            helper.assertValueEqual(food.getFoodLevel(), 9, "food setter decreasing");
            food.setSaturation(3.5F);
            pricedWrite(helper, holder, player, "set_saturation", 10, 2);
            helper.assertValueEqual(food.getSaturationLevel(), 10F, "saturation setter");
            pricedWrite(helper, holder, player, "set_saturation", 5.5, 8);
            helper.assertValueEqual(food.getSaturationLevel(), 5.5F, "fractional saturation setter");

            player.setAirSupply(5);
            pricedWrite(helper, holder, player, "set_air", player.getMaxAirSupply(), 2);
            helper.assertValueEqual(player.getAirSupply(), player.getMaxAirSupply(), "air at the target's maximum");
            pricedWrite(helper, holder, player, "set_air", 0, 8);
            helper.assertValueEqual(player.getAirSupply(), 0, "air setter");

            Objects.requireNonNull(holder.getAttribute(Attributes.MAX_ABSORPTION)).setBaseValue(6);
            write(helper, holder, holder, "attr_set", MAX_ABSORPTION, 10);
            pricedWrite(helper, holder, holder, "set_absorption", 20, 5);
            helper.assertValueEqual(holder.getAbsorptionAmount(), 10F, "absorption clamped at its native attribute");
            pricedWrite(helper, holder, holder, "set_absorption", 0, 5);
            helper.assertValueEqual(holder.getAbsorptionAmount(), 0F, "absorption setter");
            helper.assertTrue(OverwriteStates.restore(holder, OverwriteStates.records(holder).getFirst().id()),
                    "Could not restore the max absorption state");

            player.giveExperienceLevels(14);
            var xpChanges = new AtomicInteger();
            Consumer<PlayerXpEvent.LevelChange> xp = event -> {
                if (event.getEntity() == player && Math.abs(event.getLevels()) == 17) {
                    xpChanges.incrementAndGet();
                }
            };
            NeoForge.EVENT_BUS.addListener(PlayerXpEvent.LevelChange.class, xp);
            try {
                pricedWrite(helper, holder, player, "set_xp", 17, 123);
                helper.assertValueEqual(player.experienceLevel, 31, "experience level gain");
                pricedWrite(helper, holder, player, "set_xp", -17, 246);
                helper.assertValueEqual(player.experienceLevel, 14, "experience level removal");
                helper.assertValueEqual(xpChanges.get(), 2, "both directions called the native level-change event");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(xp);
            }

            var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
            // 45 for the whole life of a zombie: 2.5 of its 20 points, or a quarter of that in the cold
            pricedWrite(helper, holder, zombie, "set_fire", 2.5, 6);
            helper.assertValueEqual(zombie.getRemainingFireTicks(), 50, "remaining fire ticks");
            pricedWrite(helper, holder, zombie, "set_fire", 0, 2);
            helper.assertValueEqual(zombie.getRemainingFireTicks(), 0, "clear fire");
            pricedWrite(helper, holder, zombie, "set_freeze", 2.5, 2);
            helper.assertValueEqual(zombie.getTicksFrozen(), 50, "freeze setter");
            pricedWrite(helper, holder, zombie, "set_freeze", 0, 2);
            helper.assertValueEqual(zombie.getTicksFrozen(), 0, "clear freezing");
        }
        finally {
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    private static OverwriteOperationDefinition definition(String operation) {
        return Objects.requireNonNull(OverwriteDefinitions.current().operation(id(operation)), operation);
    }

    private static long price(ServerPlayer holder, LivingEntity target, String operation, String option, double value) {
        var order = new TwohOverwriteOrder(id(operation), target == holder ? TargetMode.SELF : TargetMode.CROSSHAIR,
                value, "", option, false, null);
        return TwohOverwriteView.livingPrice(holder, target, definition(operation), order);
    }

    private static void pricedWrite(GameTestHelper helper, ServerPlayer holder, LivingEntity target, String operation,
                                    double value, long expectedPrice) {
        helper.assertValueEqual(price(holder, target, operation, "", value), expectedPrice, operation + " cost");
        write(helper, holder, target, operation, "", value);
    }

    private static void write(GameTestHelper helper, ServerPlayer holder, LivingEntity target, String operation,
                              String option, double value) {
        var definition = definition(operation);
        helper.assertTrue(LivingOverwriteHandlers.apply(holder, target, definition, option, value, null, 100),
                "Could not apply " + operation + " " + option + " = " + value);
    }

    private static final class FixturePlayer extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;

        private FixturePlayer(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(),
                    new GameProfile(UUID.randomUUID(), "owValueFixture"), ClientInformation.createDefault());
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        }

        @Override
        public void close() {
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
