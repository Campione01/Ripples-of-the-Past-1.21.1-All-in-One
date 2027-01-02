package rotp.addons.heyya;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(HeyYaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeyYaGameTests {
    public static ServerPlayer player(GameTestHelper helper) {
        var level = helper.getLevel();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "HeyYaRider"), false);
        var user = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        user.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, user, cookie) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        user.setPos(helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
        level.addNewPlayer(user);
        user.setGameMode(GameType.SURVIVAL);
        try {
            // No network tick runs for this offline rider.
            var protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            protection.setInt(user, 0);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        return user;
    }

    static ServerPlayer summon(GameTestHelper helper) {
        ServerPlayer user = player(helper);
        StandPower power = PowerClass.STAND.attachGet(user);
        var type = HeyYaMod.HEY_YA.get();
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Stand grant failed");
        helper.assertTrue(type.summon(user, power) && power.isSummoned(), "Could not summon Hey Ya!");
        power.setStamina(power.getMaxStamina());
        return user;
    }

    public static void remove(ServerPlayer user) {
        user.serverLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
    }

    static void press(ServerPlayer user, AbilityType<?> type) {
        StandPower power = StandPower.get(user);
        var ability = power.getAbility(type.registryKey.getPath());
        var selected = power.updateAvailableMoves().getContextVariationContainer(ability);
        if (selected == null || !AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK)) {
            throw new AssertionError("Refused " + type.registryKey);
        }
        var input = BufferingState.clickOnly();
        AbilityInput.keyPress((short) 1, selected.ability, user, null, InputMethod.CLICK, 0, input, ability.getAbilityId());
        AbilityInput.keyRelease((short) 1, user);
        if (!input.isActionSuccess) throw new AssertionError("Failed input " + type.registryKey);
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void streakFollowsSummonAndRecall(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            try {
                var power = StandPower.get(user);
                helper.assertTrue(user.getAttributeValue(Attributes.LUCK) == 3 && HeyYaState.view(user).active(),
                        "Shoulder and luck did not appear together");
                HeyYaMod.HEY_YA.get().forceUnsummon(user, power);
                helper.assertTrue(user.getAttributeValue(Attributes.LUCK) == 1 && !HeyYaState.view(user).active(),
                        "Recall should keep only Pocoloco's innate luck");
                user.hurt(user.damageSources().generic(), 100);
                helper.assertTrue(!user.isAlive() && !user.hasData(HeyYaMod.SAVE_READY), "Recalled miracle still fired");
            } finally { remove(user); }
            helper.succeed();
        });
    }

    /** A Stand without a body: its key calls it and does the skill in the same press (the core's StandCalledByPress). */
    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void aKeyCallsItInTheSamePress(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            var power = StandPower.get(user);
            var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            try {
                HeyYaMod.HEY_YA.get().forceUnsummon(user, power);
                power.recomputeAvailableMoves();
                NetworkRegistry.configureMockConnection(user.connection.getConnection());
                var move = power.getAbility(HeyYaMod.CHEER.getId().getPath());
                ServerboundCustomPayloadPacket.STREAM_CODEC.encode(wire, new ServerboundCustomPayloadPacket(
                        ClAbilityInputPacket.keyPress((short) 1, 1, user, move, InputEventType.PRESS_CLICK, 0)));
                NetworkRegistry.handleModdedPayload(user.connection, ServerboundCustomPayloadPacket.STREAM_CODEC.decode(wire));
                helper.assertTrue(power.isSummoned() && HeyYaState.view(user).active(), "The key did not call Hey Ya!");
                helper.assertTrue(HeyYaState.view(user).cheerAt() == helper.getLevel().getGameTime(), "Hey Ya! came and did not cheer");
            } finally {
                wire.release();
                remove(user);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void pepTalkCleansesAndBoostsResolve(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            try {
                var power = StandPower.get(user);
                var ailments = List.of(MobEffects.MOVEMENT_SLOWDOWN, MobEffects.DIG_SLOWDOWN, MobEffects.WEAKNESS);
                ailments.forEach(effect -> user.addEffect(new MobEffectInstance(effect, 300)));
                press(user, HeyYaMod.CHEER.get());
                helper.assertTrue(ailments.stream().noneMatch(user::hasEffect), "A hindrance survived the pep talk");
                helper.assertTrue(user.getEffect(MobEffects.MOVEMENT_SPEED).getDuration() == 160
                        && user.getEffect(MobEffects.DIG_SPEED).getDuration() == 160, "Expected eight seconds of Speed and Haste");
                power.resolveCounter.addResolveValue(power, 10);
                helper.assertTrue(Math.abs(power.resolveCounter.getResolveValue() - 11.5F) < .001F, "Wrong Resolve bonus");
                helper.assertTrue(power.isAbilityOnCooldown("cheer_on"), "Cheer did not enter cooldown");
            } finally { remove(user); }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 60)
    public static void lowHealthIsCheeredOncePerFall(GameTestHelper helper) {
        // a whisper keeps two seconds from the last cue, which is the level's first tick here
        helper.runAfterDelay(45, () -> {
            ServerPlayer user = summon(helper);
            try {
                user.setHealth(4);
                HeyYaAbility.whisper(user);
                var first = AdviceState.current(user, AdviceState.WHISPER);
                helper.assertTrue(first.getString("Key").equals("courage"), "Low health was not cheered");
                HeyYaAbility.whisper(user);
                helper.assertTrue(first.equals(AdviceState.current(user, AdviceState.WHISPER)),
                        "The same fall was cheered twice");
                user.setHealth(20);
                HeyYaAbility.whisper(user);
                user.setHealth(4);
                HeyYaAbility.whisper(user);
                var second = AdviceState.current(user, AdviceState.WHISPER);
                helper.assertTrue(second.getString("Key").equals("courage") && !second.equals(first),
                        "The next fall was not cheered");
            } finally { remove(user); }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void cowEvadesOneFallBeforeTheMiracle(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            try {
                long now = user.level().getGameTime();
                press(user, HeyYaMod.BREAK.get());
                helper.assertTrue(HeyYaState.view(user).breakUntil() == now + 80, "Expected a four-second opening");
                user.hurt(user.damageSources().fall(), 60);
                HeyYaState state = HeyYaState.view(user);
                helper.assertTrue(user.getHealth() == 20 && state.breakUntil() == 0 && state.protectedUntil() == now + 15
                        && !user.hasData(HeyYaMod.SAVE_READY), "Fall spent the miracle or missed the escape");
                var slide = user.getEffect(MobEffects.MOVEMENT_SPEED);
                helper.assertTrue(slide != null && slide.getDuration() == 40 && slide.getAmplifier() == 1, "Missing slide");
            } finally { remove(user); }
            helper.succeed();
        });
    }

    /** The core lets an add-on name hits that no answer may meet: neither the lucky break nor the miracle does. */
    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40, batch = "heyya_no_answer")
    public static void luckTurnsNoHitAwayThatNoAnswerMayMeet(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            var attacker = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 1);
            var hit = user.damageSources().mobAttack(attacker);
            press(user, HeyYaMod.BREAK.get());
            try (var rule = HitAnswerExemptions.register(HeyYaMod.id("no_answer_gametest"),
                    (victim, source) -> source.getEntity() == attacker)) {
                long opening = HeyYaState.view(user).breakUntil();
                user.hurt(hit, 4);
                helper.assertTrue(user.getHealth() < 20 && HeyYaState.view(user).breakUntil() == opening,
                        "The lucky break met the hit");
                user.invulnerableTime = 0;
                user.hurt(hit, 100);
                helper.assertTrue(!user.isAlive() && !user.hasData(HeyYaMod.SAVE_READY), "The miracle met the hit");
            } finally {
                attacker.discard();
                remove(user);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 50)
    public static void miracleUsesMaxHealthAndProtectsForOneSecond(GameTestHelper helper) {
        ServerPlayer user = summon(helper);
        user.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        user.setHealth(20);
        user.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(8);
        user.setAbsorptionAmount(8);
        user.hurt(user.damageSources().generic(), 24);
        helper.assertTrue(user.getHealth() == 4 && !user.hasData(HeyYaMod.SAVE_READY),
                "The miracle was spent on a hit that golden hearts made survivable: health " + user.getHealth());
        user.setHealth(20);
        user.invulnerableTime = 0;
        long now = user.level().getGameTime();
        user.hurt(user.damageSources().generic(), 60);
        helper.assertTrue(user.getHealth() == 4 && user.getData(HeyYaMod.SAVE_READY) == now + 4000
                && HeyYaState.view(user).protectedUntil() == now + 20, "Wrong miracle health or deadlines");
        helper.runAfterDelay(19, () -> {
            user.invulnerableTime = 0;
            user.hurt(user.damageSources().generic(), 60);
        });
        helper.runAfterDelay(20, () -> {
            try {
                helper.assertTrue(user.isAlive(), "The grace period ended early");
                user.invulnerableTime = 0;
                user.hurt(user.damageSources().generic(), 60);
                helper.assertTrue(!user.isAlive(), "The miracle repeated during cooldown");
            } finally { remove(user); }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void theVoidBypassesBothRescues(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            try {
                press(user, HeyYaMod.BREAK.get());
                user.hurt(user.damageSources().fellOutOfWorld(), 60);
                helper.assertTrue(!user.isAlive() && !user.hasData(HeyYaMod.SAVE_READY), "Void damage was rescued");
            } finally { remove(user); }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void mobAndOreRollsRespectStacksAndSilkTouch(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            var level = helper.getLevel();
            var cow = helper.spawn(EntityType.COW, new BlockPos(4, 1, 4));
            try {
                var xp = new LivingExperienceDropEvent(cow, user, 7);
                user.getRandom().setSeed(4100);
                NeoForge.EVENT_BUS.post(xp);
                helper.assertTrue(xp.getDroppedExperience() == 21, "Wrong mob experience roll");
                var gem = new ItemEntity(level, 0, 0, 0, new ItemStack(Items.DIAMOND));
                var silk = new ItemEntity(level, 0, 0, 0, new ItemStack(Items.DIAMOND_ORE));
                var ore = new BlockDropsEvent(level, user.blockPosition(), Blocks.DIAMOND_ORE.defaultBlockState(),
                        null, List.of(silk, gem), user, new ItemStack(Items.DIAMOND_PICKAXE));
                ore.setDroppedExperience(7);
                user.getRandom().setSeed(4100);
                NeoForge.EVENT_BUS.post(ore);
                helper.assertTrue(gem.getItem().getCount() == 3 && silk.getItem().getCount() == 1,
                        "Ore fortune must skip block items and add two diamonds");
                helper.assertTrue(ore.getDroppedExperience() == 21, "Missing independent ore experience roll");
            } finally {
                cow.discard();
                remove(user);
            }
            helper.succeed();
        });
    }

    private static LootParams death(LivingEntity dead, DamageSource source, @Nullable Player killer) {
        return new LootParams.Builder((ServerLevel) dead.level())
                .withParameter(LootContextParams.THIS_ENTITY, dead)
                .withParameter(LootContextParams.ORIGIN, dead.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, source)
                .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, killer)
                .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, killer)
                .create(LootContextParamSets.ENTITY);
    }

    private static int count(List<ItemStack> drops) {
        return drops.stream().mapToInt(ItemStack::getCount).sum();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void onlyTheDeathTableGrowsAMobsDrops(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            var level = helper.getLevel();
            var cow = helper.spawn(EntityType.COW, new BlockPos(4, 1, 4));
            try {
                // Equipment and picked-up items reach the drops event after the loot table, at any roll.
                List<ItemEntity> held = new ArrayList<>();
                for (int i = 0; i < 8; i++) held.add(new ItemEntity(level, 0, 0, 0, new ItemStack(Items.DIAMOND, 10)));
                user.getRandom().setSeed(4100);
                NeoForge.EVENT_BUS.post(new LivingDropsEvent(cow, user.damageSources().playerAttack(user), held, true));
                helper.assertTrue(held.stream().allMatch(drop -> drop.getItem().getCount() == 10),
                        "A diamond the mob picked up was duplicated");
                var table = level.getServer().reloadableRegistries().getLootTable(cow.getLootTable());
                user.getRandom().setSeed(4100);
                int plain = 0;
                int lucky = 0;
                for (long seed = 0; seed < 16; seed++) {
                    int base = count(table.getRandomItems(death(cow, cow.damageSources().generic(), null), seed));
                    int boosted = count(table.getRandomItems(death(cow, user.damageSources().playerAttack(user), user), seed));
                    helper.assertTrue(boosted >= base, "Fortune shrank a death drop");
                    plain += base;
                    lucky += boosted;
                }
                helper.assertTrue(lucky > plain, "The death table never grew for the lucky killer");
            } finally {
                cow.discard();
                remove(user);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void aPlayersDeathExperienceIsNotMultiplied(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            ServerPlayer victim = player(helper);
            try {
                var xp = new LivingExperienceDropEvent(victim, user, 7);
                user.getRandom().setSeed(4100);
                NeoForge.EVENT_BUS.post(xp);
                helper.assertTrue(xp.getDroppedExperience() == 7, "A player's death experience was multiplied");
            } finally {
                remove(victim);
                remove(user);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void theTimeBetweenRescuesOutlivesDeath(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = summon(helper);
            var reborn = new FakePlayer(helper.getLevel(), user.getGameProfile());
            try {
                long now = user.level().getGameTime();
                user.hurt(user.damageSources().generic(), 100);
                helper.assertTrue(user.isAlive() && user.getData(HeyYaMod.SAVE_READY) == now + 4000, "The miracle did not fire");
                NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(reborn, user, true));
                helper.assertTrue(reborn.getData(HeyYaMod.SAVE_READY) == now + 4000, "Death made the miracle ready again");
            } finally {
                reborn.discard();
                remove(user);
            }
            helper.succeed();
        });
    }
}
