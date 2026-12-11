package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.entity.tactic.FriendlyStandSupport.Kind;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriendlySupportMinorGameTests {
    private static final String BATCH = "mwp_friendly_support_minor";
    private static final ResourceLocation POLICY = ResourceLocation.fromNamespaceAndPath(MobsWithPowersAddon.MOD_ID, BATCH);

    private FriendlySupportMinorGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void calmSupportPricesAllExpectedBarragePunches(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, Kind.CRAZY_DIAMOND)) {
            StandPower diamond = StandPower.get(scene.healer);
            StandPower gold = extra(helper, scene.healer, Kind.GOLD_EXPERIENCE);
            diamond.setStamina(diamond.getMaxStamina() * 0.45F);
            gold.setStamina(gold.getMaxStamina() * 0.45F);
            scene.owner.setHealth(8);
            float firstPunchCost = scaledCost(diamond, 132);
            float goldCost = scaledCost(gold, 140);
            float sixPunchCost = scaledCost(diamond, 192);
            helper.assertTrue(firstPunchCost < goldCost && goldCost < sixPunchCost,
                    "Fixture costs must put Gold Experience between one and six Crazy Diamond punches");
            float diamondBefore = diamond.getStamina();
            float goldBefore = gold.getStamina();
            new FriendlyStandSupport(scene.healer).think(diamond, null);
            helper.assertTrue(scene.owner.getHealth() == 10 && scene.owner.hasEffect(MobEffects.REGENERATION)
                            && diamond.getStamina() == diamondBefore && Math.abs(goldBefore - gold.getStamina() - goldCost) < 0.01F,
                    "Calm support picked the first-punch price instead of the six-punch estimate");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void goldSupportSendsLifeParticlesToNearbyPlayers(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, Kind.GOLD_EXPERIENCE)) {
            ServerLevel level = helper.getLevel();
            scene.owner.setHealth(12);
            ParticleWatcher watcher = new ParticleWatcher(level);
            watcher.setPos(scene.owner.position());
            level.players().add(watcher);
            try {
                new FriendlyStandSupport(scene.healer).think(StandPower.get(scene.healer), null);
                helper.assertTrue(scene.owner.getHealth() == 14 && watcher.saw(ParticleTypes.HAPPY_VILLAGER, scene.owner),
                        "The real Gold Experience support or its existing particle burst did not reach the fixture");
                helper.assertTrue(watcher.saw(ParticleTypes.CHERRY_LEAVES, scene.owner),
                        "Gold Experience support sent no cherry leaves around its patient");
            }
            finally {
                level.players().remove(watcher);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 105)
    public static void goldSupportPreservesInfiniteHiddenPoison(GameTestHelper helper) {
        Scene scene = new Scene(helper, Kind.GOLD_EXPERIENCE);
        scene.owner.setHealth(16);
        helper.assertTrue(scene.owner.hurt(scene.owner.damageSources().generic(), 1), "Fixture combat hit did not land");
        scene.owner.addEffect(new MobEffectInstance(MobEffects.POISON, -1));
        scene.owner.addEffect(new MobEffectInstance(MobEffects.POISON, 101, 1));
        MobEffectInstance initial = scene.owner.getEffect(MobEffects.POISON);
        helper.assertTrue(initial != null && initial.hiddenEffect != null && initial.hiddenEffect.isInfiniteDuration(),
                "Fixture did not stack a finite amplified poison over an infinite weaker poison");
        helper.runAfterDelay(25, () -> {
            MobEffectInstance poison = scene.owner.getEffect(MobEffects.POISON);
            try {
                helper.assertTrue(scene.owner.hasEffect(MobEffects.REGENERATION) && poison != null
                                && poison.getAmplifier() == 1 && poison.getDuration() > 0 && poison.getDuration() < 50,
                        "The scheduled support did not shorten the active combat poison");
                helper.assertTrue(poison.hiddenEffect != null && poison.hiddenEffect.isInfiniteDuration()
                                && poison.hiddenEffect.getAmplifier() == 0,
                        "Gold Experience pruned the infinite poison hidden beneath finite poison");
            }
            catch (RuntimeException failure) {
                scene.close();
                throw failure;
            }
        });
        helper.runAfterDelay(92, () -> {
            try (scene) {
                MobEffectInstance poison = scene.owner.getEffect(MobEffects.POISON);
                helper.assertTrue(poison != null && poison.isInfiniteDuration() && poison.getAmplifier() == 0,
                        "The preserved infinite poison did not resume when the finite layer expired");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void dualSupportChecksLocalPatientOnceAndOmitsDistantPlayers(GameTestHelper helper) {
        Vec3 center = center(helper);
        ServerLevel level = helper.getLevel();
        CountingPlayer owner = new CountingPlayer(level, center.add(2, 0, 0));
        CountingPlayer distant = new CountingPlayer(level, center.add(32, 0, 0));
        Wolf healer = healer(helper, owner, center, Kind.CREAM_STARTER);
        try {
            extra(helper, healer, Kind.GOLD_EXPERIENCE);
            owner.distant = distant;
            owner.eligibilityChecks = 0;
            new FriendlyStandSupport(healer).think(StandPower.get(healer), null);
            helper.assertTrue(owner.eligibilityChecks == 1 && owner.distantChecks == 0,
                    "Dual support repeated the local eligibility check or inspected a distant player: local "
                            + owner.eligibilityChecks + ", distant " + owner.distantChecks);
        }
        finally {
            StandSlots.unsummonAll(healer);
            healer.discard();
            owner.connection.disconnect(Component.literal("Support eligibility test complete"));
            distant.connection.disconnect(Component.literal("Support eligibility test complete"));
        }
        helper.succeed();
    }

    private static float scaledCost(StandPower power, int cost) {
        return power.getStaminaCostShare(cost * power.getMaxStamina() / 1000.0F);
    }

    private static StandPower extra(GameTestHelper helper, Wolf healer, Kind kind) {
        helper.assertTrue(StandSlots.enable(healer, POLICY, 1), "Fixture could not enable its second Stand slot");
        StandPower power = StandSlots.power(healer, 1);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(kind.id))).applied(),
                "Fixture could not insert " + kind.id);
        power.setStamina(power.getMaxStamina());
        return power;
    }

    private static Vec3 center(GameTestHelper helper) {
        return TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 8, 0.5, 5);
    }

    private static Wolf healer(GameTestHelper helper, LivingEntity owner, Vec3 pos, Kind kind) {
        Wolf healer = new SupportWolf(helper.getLevel());
        healer.setOwnerUUID(owner.getUUID());
        healer.setTame(true, false);
        healer.setHealth(healer.getMaxHealth());
        healer.setNoGravity(true);
        healer.setPos(pos);
        healer.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        helper.assertTrue(helper.getLevel().addFreshEntity(healer) && CreatureBonds.isBondedTo(healer, owner.getUUID()),
                "Fixture could not add its bonded support wolf");
        helper.assertTrue(healer.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal),
                "Fixture has no installed Stand goal");
        helper.assertTrue(MobPowerUtil.grantStand(healer, JojoRegistries.DEFAULT_STANDS_REG.get(kind.id), true),
                "Fixture could not give the wolf " + kind.id);
        StandPower power = StandPower.get(healer);
        power.setStamina(power.getMaxStamina());
        return healer;
    }

    private static final class Scene implements AutoCloseable {
        final Cow owner;
        final Wolf healer;

        Scene(GameTestHelper helper, Kind stand) {
            Vec3 center = center(helper);
            owner = EntityType.COW.create(helper.getLevel());
            helper.assertTrue(owner != null, "Fixture could not create its owner");
            owner.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
            owner.setHealth(20);
            owner.setNoAi(true);
            owner.setNoGravity(true);
            owner.setPos(center.add(2, 0, 0));
            owner.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            helper.assertTrue(helper.getLevel().addFreshEntity(owner), "Fixture could not add its owner");
            healer = healer(helper, owner, center, stand);
        }

        @Override
        public void close() {
            StandSlots.unsummonAll(healer);
            healer.discard();
            owner.discard();
        }
    }

    private static final class SupportWolf extends Wolf {
        SupportWolf(ServerLevel level) {
            super(EntityType.WOLF, level);
        }

        @Override
        protected void registerGoals() {
            // The installed Stand goal ticks normally while the fixture stays in range.
        }
    }

    private static final class ParticleWatcher extends FakePlayer {
        final List<ClientboundLevelParticlesPacket> particles = new ArrayList<>();

        ParticleWatcher(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "support-particles"));
            Connection channel = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(channel);
            connection = new ServerGamePacketListenerImpl(level.getServer(), channel, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
                    if (packet instanceof ClientboundLevelParticlesPacket burst) {
                        particles.add(burst);
                    }
                }
            };
        }

        boolean saw(ParticleType<?> type, LivingEntity target) {
            return particles.stream().anyMatch(packet -> packet.getParticle().getType() == type && packet.getCount() > 0
                    && packet.getX() == target.getX() && packet.getZ() == target.getZ()
                    && Math.abs(packet.getY() - target.getY(0.5D)) <= target.getBbHeight() * 0.5D);
        }
    }

    private static final class CountingPlayer extends ServerPlayer {
        int eligibilityChecks;
        int distantChecks;
        @Nullable
        Player distant;

        CountingPlayer(ServerLevel level, Vec3 pos) {
            this(level, pos, profile());
        }

        private CountingPlayer(ServerLevel level, Vec3 pos, GameProfile profile) {
            super(level.getServer(), level, profile, CommonListenerCookie.createInitial(profile, false).clientInformation());
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, this, cookie);
            setGameMode(GameType.SURVIVAL);
            setNoGravity(true);
            setPos(pos);
        }

        @Override
        public boolean isCreative() {
            eligibilityChecks++;
            return super.isCreative();
        }

        @Override
        public boolean canHarmPlayer(Player target) {
            if (target == distant) {
                distantChecks++;
            }
            return super.canHarmPlayer(target);
        }

        private static GameProfile profile() {
            UUID id = UUID.randomUUID();
            return new GameProfile(id, "aid-" + id.toString().substring(0, 8));
        }
    }
}
