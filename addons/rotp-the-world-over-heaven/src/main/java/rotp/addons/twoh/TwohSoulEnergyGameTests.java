package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Lifecycle;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.SoulEnergyPayload;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.ValueOverwrites;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohSoulEnergyGameTests {
    private TwohSoulEnergyGameTests() {}

    @GameTest(template = "empty")
    public static void o42SoulIncomeUsesLiveAttributesAndFirstMatchingKind(GameTestHelper helper) {
        // the run keeps its server config file between runs, so the live value alone cannot show a shipped default
        helper.assertValueEqual(TwohConfig.SOUL_FLOOR_MONSTER.getDefault(), 12, "Default monster soul floor");
        workedValue(helper, EntityType.COW, 10, 0, 0, 1);
        workedValue(helper, EntityType.CHICKEN, 4, 0, 0, 1);
        workedValue(helper, EntityType.COD, 3, 0, 0, 1);
        workedValue(helper, EntityType.CREEPER, 20, 0, 0, 12);
        workedValue(helper, EntityType.ZOMBIE, 20, 2, 3, 14);
        workedValue(helper, EntityType.ZOMBIE, 40, 0, 7, 20);
        workedValue(helper, EntityType.ZOMBIE, 100, 0, 12, 35);
        workedValue(helper, EntityType.ZOMBIE, 400, 10, 20, 101);
        workedValue(helper, EntityType.VILLAGER, 20, 0, 0, 16);
        workedValue(helper, EntityType.PIGLIN_BRUTE, 40, 0, 0, 23);
        workedValue(helper, EntityType.PILLAGER, 24, 0, 0, 26);
        workedValue(helper, EntityType.WITCH, 26, 0, 0, 27);
        workedValue(helper, EntityType.EVOKER, 24, 0, 5, 30);
        workedValue(helper, EntityType.ILLUSIONER, 24, 0, 13, 35);
        workedValue(helper, EntityType.WITHER, 10, 0, 0, 500);
        workedValue(helper, EntityType.WITHER, 500, 0, 30, 4375);
        workedValue(helper, EntityType.ENDER_DRAGON, 200, 0, 0, 1581);
        workedValue(helper, EntityType.WARDEN, 300, 4, 0, 2130);
        workedValue(helper, EntityType.ELDER_GUARDIAN, 80, 0, 8, 1200);
        workedValue(helper, EntityType.IRON_GOLEM, 100, 0, 15, 0);

        Player victim = mockPlayer(helper.getLevel());
        setAttributes(helper, victim, 20, 0, 1);
        helper.assertValueEqual(TwohSoulEnergy.killValue(victim, false), 31L, "Ordinary player with one attack damage");
        setAttributes(helper, victim, 20, 20, 8);
        helper.assertValueEqual(TwohSoulEnergy.killValue(victim, false), 54L, "Worn armour and attack damage increase income");
        setAttributes(helper, victim, 40, 20, 10);
        helper.assertValueEqual(TwohSoulEnergy.killValue(victim, false), 80L, "Maximum health contributes to player income");

        setAttributes(helper, victim, 20, 0, 1);
        var stand = PowerClass.STAND.attachGet(victim);
        stand.setStand(TheWorldOverHeavenAddon.TWOH.get());
        helper.assertValueEqual(TwohSoulEnergy.killValue(victim, false), 250L, "Stand user's floor beats the player's floor");
        stand.setResolveLevel(2);
        helper.assertValueEqual(TwohSoulEnergy.killValue(victim, false), 395L, "Resolve and developed Stand power");
        setAttributes(helper, victim, 20, 20, 8);
        stand.setResolveLevel(4);
        helper.assertValueEqual(TwohSoulEnergy.killValue(victim, false), 972L, "Fully developed player Stand");

        var mobVictim = EntityType.ZOMBIE.create(helper.getLevel());
        setAttributes(helper, mobVictim, 40, 0, 7);
        PowerClass.STAND.attachGet(mobVictim).setStand(TheWorldOverHeavenAddon.TWOH.get());
        helper.assertValueEqual(TwohSoulEnergy.killValue(mobVictim, false), 405L, "Stand-user mob has Stand stats and a Stand floor");
        var boss = EntityType.WITHER.create(helper.getLevel());
        setAttributes(helper, boss, 20, 0, 0);
        PowerClass.STAND.attachGet(boss).setStand(TheWorldOverHeavenAddon.TWOH.get());
        helper.assertValueEqual(TwohSoulEnergy.killValue(boss, false), 610L, "Boss floor wins and still receives the Stand factor");

        int originalFloor = TwohConfig.SOUL_FLOOR_MONSTER.get();
        try {
            TwohConfig.SOUL_FLOOR_MONSTER.set(11);
            workedValue(helper, EntityType.CREEPER, 20, 0, 0, 11);
            workedValue(helper, EntityType.WITHER, 10, 0, 0, 500);
        }
        finally {
            TwohConfig.SOUL_FLOOR_MONSTER.set(originalFloor);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o42ErasurePaysNothingAndHarmKeepsFullAward(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = new TwohMockPlayer(helper);
        giveTwoh(owner);
        var erased = EntityType.WITHER.create(level);
        setAttributes(helper, erased, 500, 0, 30);
        erased.setHealth(125);
        helper.assertTrue(DisplacedPlayers.erase(owner, erased, 2800), "The wither was not erased");
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 0L, "An erased boss paid souls");

        var damageTypes = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        var legacyErase = damageTypes.getHolderOrThrow(TwohSoulEnergy.ERASE_DAMAGE);
        reportDeath(erased, new DamageSource(legacyErase, owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 0L, "The legacy erase type paid souls");

        var harmed = EntityType.WITHER.create(level);
        setAttributes(helper, harmed, 500, 0, 30);
        reportDeath(harmed, new DamageSource(damageTypes.getHolderOrThrow(ValueOverwrites.HARM_DAMAGE), owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 6563L, "Harm lost its full rounded overwrite income");

        var writtenToZero = EntityType.WITHER.create(level);
        setAttributes(helper, writtenToZero, 500, 0, 30);
        reportDeath(writtenToZero, new DamageSource(damageTypes.getHolderOrThrow(TwohSoulEnergy.OVERWRITE_DAMAGE), owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 13_126L, "Writing health to zero lost the overwrite bonus");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o42AscensionGrantIsOnceAndSoulIncomeStopsWhenDisabled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player owner = mockPlayer(level);
        helper.assertFalse(TwohSoulEnergy.grantAscension(owner), "A player without TWOH received an ascension grant");
        giveTwoh(owner);
        helper.assertTrue(TwohSoulEnergy.grantAscension(owner), "The first ascension failed to credit its souls");
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 5000L, "The first ascension pays 5000 souls by default");
        helper.assertFalse(TwohSoulEnergy.grantAscension(owner), "A duplicate ascension paid again");

        Player respawned = mockPlayer(level);
        respawned.copyAttachmentsFrom(owner, true);
        giveTwoh(respawned);
        helper.assertFalse(TwohSoulEnergy.grantAscension(respawned), "The claimed grant was lost on death");
        boolean enabled = TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.get();
        try {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
            var victim = EntityType.CREEPER.create(level);
            reportDeath(victim, victim.damageSources().playerAttack(respawned));
            TwohSoulEnergy.grant(respawned, 1);
            helper.assertValueEqual(TwohSoulEnergy.get(respawned), 5000L, "The switch preserves the balance and gates gains");
        }
        finally {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(enabled);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b3SoulKillOwnershipAndOverwriteSource(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player owner = mockPlayer(level);
        var creeper = EntityType.CREEPER.create(level);
        reportDeath(creeper, creeper.damageSources().playerAttack(owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 0L, "ordinary player cannot earn souls");
        giveTwoh(owner);

        var playerVictim = EntityType.CREEPER.create(level);
        playerVictim.die(playerVictim.damageSources().playerAttack(owner));
        // A creeper is the 12-soul monster floor scaled by its strength (attack 2: x1.05), rounded: 13.
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 13L, "ordinary lethal player hit");

        EntityStandType type = (EntityStandType) StandType.fromId(TheWorldOverHeavenAddon.STAND_ID);
        StandEntity stand = (StandEntity) type.getEntityType().create(level);
        stand.setUserAndPower(owner, StandPower.get(owner));
        reportDeath(EntityType.CREEPER.create(level), creeper.damageSources().mobAttack(stand));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 26L, "Stand melee belongs to the user");

        Arrow arrow = new Arrow(EntityType.ARROW, level);
        arrow.setOwner(stand);
        reportDeath(EntityType.CREEPER.create(level), creeper.damageSources().arrow(arrow, stand));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 39L, "Stand projectile belongs to the user");

        // The damage type is recognized by its key even when the source was built elsewhere.
        var damageTypes = new MappedRegistry<DamageType>(Registries.DAMAGE_TYPE, Lifecycle.stable());
        var overwrite = damageTypes.register(TwohSoulEnergy.OVERWRITE_DAMAGE,
                new DamageType("test_overwrite", 0.0F), RegistrationInfo.BUILT_IN);
        damageTypes.freeze();
        reportDeath(EntityType.CREEPER.create(level), new DamageSource(overwrite, owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 59L, "Overwrite pays 1.5 times the ordinary income");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b3SoulSpawnerEggAndRevivalDiscounts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player owner = mockPlayer(level);
        giveTwoh(owner);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));

        // A spawner with custom NBT posts FinalizeSpawnEvent while skipping Mob.finalizeSpawn.
        var spawnerMob = EntityType.PILLAGER.create(level);
        setAttributes(helper, spawnerMob, 24, 0, 5);
        var spawner = new SpawnerBlockEntity(pos, Blocks.SPAWNER.defaultBlockState());
        EventHooks.finalizeMobSpawnSpawner(spawnerMob, level, level.getCurrentDifficultyAt(pos),
                MobSpawnType.SPAWNER, null, spawner.getSpawner(), false);
        helper.assertTrue(spawnerMob.getSpawnType() == null, "custom-NBT spawner skipped vanilla finalization");
        reportDeath(spawnerMob, spawnerMob.damageSources().playerAttack(owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 7L, "MB12: spawner yield floors 30/4");

        Villager eggMob = EntityType.VILLAGER.spawn(level, pos, MobSpawnType.SPAWN_EGG);
        helper.assertTrue(eggMob != null, "ordinary spawn egg produced a villager");
        Villager offspring = null;
        try {
            reportDeath(eggMob, eggMob.damageSources().playerAttack(owner));
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 11L, "ordinary spawn egg pays 16/4");

            var bred = eggMob.getBreedOffspring(level, eggMob);
            helper.assertValueEqual(bred.getSpawnType(), MobSpawnType.BREEDING, "villager breeding spawn reason");
            helper.assertValueEqual(TwohSoulEnergy.killValue(bred, false), 16L, "ordinary breeding gives full yield");

            var egg = (SpawnEggItem) Items.VILLAGER_SPAWN_EGG;
            offspring = (Villager) egg.spawnOffspringFromSpawnEgg(owner, eggMob, EntityType.VILLAGER, level,
                    Vec3.atBottomCenterOf(pos), egg.getDefaultInstance()).orElseThrow();
            helper.assertValueEqual(offspring.getSpawnType(), MobSpawnType.BREEDING,
                    "villager offspring produced with an egg retains the vanilla breeding spawn reason");
            helper.assertValueEqual(TwohSoulEnergy.killValue(offspring, false), 4L,
                    "the egg-use hook discounts the offspring with the same breeding spawn reason");
            var restored = EntityType.VILLAGER.create(level);
            restored.load(offspring.saveWithoutId(new CompoundTag()));
            helper.assertValueEqual(restored.getSpawnType(), MobSpawnType.BREEDING,
                    "reload retains the vanilla breeding spawn reason alongside the addon discount");
            reportDeath(restored, restored.damageSources().playerAttack(owner));
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 15L, "egg offspring retains its discount after reload");
        } finally {
            if (offspring != null) {
                offspring.discard();
            }
            eggMob.discard();
        }

        var revived = EntityType.PILLAGER.create(level);
        setAttributes(helper, revived, 24, 0, 5);
        TwohSoulEnergy.markRevived(revived);
        reportDeath(revived, revived.damageSources().playerAttack(owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 22L, "revived victim floors 30/4");
        var revivedCow = EntityType.COW.create(level);
        TwohSoulEnergy.markRevived(revivedCow);
        reportDeath(revivedCow, revivedCow.damageSources().playerAttack(owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 22L, "discount can round a positive base yield to zero");

        var created = EntityType.PILLAGER.create(level);
        setAttributes(helper, created, 24, 0, 5);
        TwohSoulEnergy.markCreated(created, owner.getUUID());
        reportDeath(created, created.damageSources().playerAttack(owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 29L, "Created victim has the same quarter yield");
        TwohSoulEnergy.markRealmBound(created, UUID.randomUUID());
        reportDeath(created, created.damageSources().playerAttack(owner));
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 29L, "Realm-bound victim yields no souls");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b3SoulSamePlayerVictimCooldown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player owner = mockPlayer(level);
        Player otherOwner = mockPlayer(level);
        giveTwoh(owner);
        giveTwoh(otherOwner);
        Player victim = mockPlayer(level);
        DamageSource attack = victim.damageSources().playerAttack(owner);
        reportDeath(victim, attack);
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 31L, "first player kill is credited");

        Player respawned = mockPlayer(level);
        respawned.setUUID(victim.getUUID());
        respawned.copyAttachmentsFrom(victim, true);
        reportDeath(respawned, attack);
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 31L, "MB11: a respawned player's repeat kill is suppressed");
        reportDeath(respawned, respawned.damageSources().playerAttack(otherOwner));
        helper.assertValueEqual(TwohSoulEnergy.get(otherOwner), 31L, "a different killer has a separate cooldown");

        long now = level.getServer().overworld().getGameTime();
        Player atBoundary = mockPlayer(level);
        helper.assertTrue(TwohSoulEnergy.recordPlayerKill(atBoundary, owner.getUUID(), now - 12_000L),
                "seed the previous kill at the exact ten-minute boundary");
        reportDeath(atBoundary, attack);
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 62L, "credit resumes exactly ten minutes later");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b3SoulPassiveSaturationAndDeathCopy(GameTestHelper helper) {
        helper.assertValueEqual(TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS.getDefault(), 10,
                "Default seconds between passive soul gains");
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = new ServerPlayer(level.getServer(), level, mockProfile(), ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        List<SoulEnergyPayload> received = new ArrayList<>();
        var channel = new EmbeddedChannel(connection);
        owner.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, owner,
                CommonListenerCookie.createInitial(owner.getGameProfile(), false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof SoulEnergyPayload soul) {
                    received.add(soul);
                }
            }
        };

        int originalInterval = TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS.get();
        double originalGain = TwohConfig.SOUL_GAIN_MULTIPLIER.get();
        try {
            TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS.set(1);
            TwohConfig.SOUL_GAIN_MULTIPLIER.set(2.0);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(owner));
            helper.assertValueEqual(received.getLast(), new SoulEnergyPayload(0L, 0L, 0L, -1), "login resync");
            tickPlayer(owner, 20);
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 0L, "ordinary online player earns no passive souls");
            giveTwoh(owner);
            tickPlayer(owner, 19);
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 0L, "passive interval must elapse");
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 2L, "passive gain applies the configured multiplier");
            helper.assertValueEqual(received.getLast(), new SoulEnergyPayload(2L, 2L, 0L, -1), "owner sees the gain");

            TwohSoulEnergy.set(owner, Long.MAX_VALUE - 1L);
            TwohSoulEnergy.grant(owner, 1L);
            helper.assertValueEqual(TwohSoulEnergy.get(owner), Long.MAX_VALUE, "balance saturates at long maximum");
            helper.assertValueEqual(received.getLast(), new SoulEnergyPayload(Long.MAX_VALUE, 1L, 0L, -1),
                    "owner sees the actual saturated delta");
            var respawned = mockPlayer(level);
            respawned.copyAttachmentsFrom(owner, true);
            helper.assertValueEqual(TwohSoulEnergy.get(respawned), Long.MAX_VALUE, "death keeps the full balance");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(owner, false));
            helper.assertValueEqual(received.getLast(), new SoulEnergyPayload(Long.MAX_VALUE, 0L, 0L, -1), "respawn resync");
            helper.assertTrue(TwohSoulEnergy.trySpend(respawned, Long.MAX_VALUE), "full balance can be spent");
            helper.assertFalse(TwohSoulEnergy.trySpend(respawned, 1L), "unaffordable cost is refused");
            helper.assertValueEqual(TwohSoulEnergy.get(respawned), 0L, "spending cannot produce debt");
        } finally {
            TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS.set(originalInterval);
            TwohConfig.SOUL_GAIN_MULTIPLIER.set(originalGain);
            PowerClass.STAND.attachGet(owner).setStand(null);
            channel.finishAndReleaseAll();
        }
        helper.succeed();
    }

    private static void workedValue(GameTestHelper helper, EntityType<? extends LivingEntity> type, double health,
            double armor, double attackDamage, long expected) {
        LivingEntity victim = type.create(helper.getLevel());
        setAttributes(helper, victim, health, armor, attackDamage);
        helper.assertValueEqual(TwohSoulEnergy.killValue(victim, false), expected, EntityType.getKey(type).toString());
    }

    private static void setAttributes(GameTestHelper helper, LivingEntity victim, double health, double armor, double attackDamage) {
        setAttribute(helper, victim, Attributes.MAX_HEALTH, health);
        setAttribute(helper, victim, Attributes.ARMOR, armor);
        setAttribute(helper, victim, Attributes.ATTACK_DAMAGE, attackDamage);
    }

    private static void setAttribute(GameTestHelper helper, LivingEntity victim, Holder<Attribute> attribute, double value) {
        var instance = victim.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
        else {
            helper.assertValueEqual(value, 0.0, "Fixture has no " + attribute.getRegisteredName());
        }
    }

    private static GameProfile mockProfile() {
        return new GameProfile(UUID.randomUUID(), "twoh-b3-fixture");
    }

    private static Player mockPlayer(ServerLevel level) {
        return new Player(level, BlockPos.ZERO, 0.0F, mockProfile()) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
    }

    private static void giveTwoh(Player owner) {
        PowerClass.STAND.attachGet(owner).setStand(StandType.fromId(TheWorldOverHeavenAddon.STAND_ID));
    }

    private static void reportDeath(LivingEntity victim, DamageSource source) {
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(victim, source));
    }

    private static void tickPlayer(ServerPlayer owner, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            TwohSoulEnergy.onPlayerTick(new PlayerTickEvent.Post(owner));
        }
    }
}
