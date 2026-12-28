package rotp.addons.twoh;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment.Weather;
import rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload;
import rotp.core.powersystem.standpower.entity.StandEntity;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.TwohWorldRules.Failure;
import rotp.addons.twoh.worldrules.TwohWorldRules.Limits;
import rotp.addons.twoh.worldrules.TwohWorldRules.Policy;
import rotp.addons.twoh.worldrules.TwohWorldRules.Request;
import rotp.addons.twoh.worldrules.TwohWorldRules.Settings;
import rotp.addons.twoh.worldrules.WorldRuleCatalog;
import rotp.addons.twoh.worldrules.WorldRuleGameRuleIndex;
import rotp.addons.twoh.worldrules.WorldRuleDefinition;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleEvent;
import rotp.addons.twoh.worldrules.WorldRuleDaylightHooks;
import rotp.addons.twoh.worldrules.WorldRuleDimensionSky;
import rotp.addons.twoh.worldrules.WorldRulePreview;
import rotp.addons.twoh.worldrules.WorldRuleSavedData;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.addons.twoh.worldrules.WorldRuleZone;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class TwohWorldRuleGameTests {
    private static final String BATCH = "twoh_world_rules";
    private static final String EXEMPT = "rotp_twoh_gametest_world_state_exempt";
    private static final long SOULS = 20_000_000;
    private static boolean exemptionRegistered;

    private TwohWorldRuleGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesBuildAndTeleportRespectRadiusAndActor(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            loadBuildProbes(f.level, f.center);
            f.cast(f.owner, area("no_block_break", Form.INSCRIBED, 16));
            f.cast(f.owner, area("no_block_place", Form.INSCRIBED, 16));
            f.cast(f.owner, area("no_teleport", Form.INSCRIBED, 16));
            var admin = f.player(f.level, 2, true, false);
            var survivalAdmin = f.player(f.level, 2, false, false);
            var creativeGuest = f.player(f.level, 0, true, false);
            BlockPos edge = f.center.offset(16, 30, 0);
            BlockPos outside = f.center.offset(17, 0, 0);
            BlockPos diagonal = f.center.offset(12, 0, 12);

            test.assertTrue(breakEvent(f.level, edge, f.guest) && placeEvent(f.level, f.center, f.guest),
                    "O24: overlapping build rules deny break and place inside the full-height cylinder");
            test.assertTrue(!breakEvent(f.level, outside, f.guest) && !breakEvent(f.level, diagonal, f.guest)
                            && !placeEvent(f.level, outside, f.guest),
                    "MO27: world rules do not apply beyond the circular X/Z radius");
            test.assertTrue(!breakEvent(f.level, f.center, f.owner) && !placeEvent(f.level, f.center, f.owner),
                    "MO28: the owner's own build rules never bind the owner as actor");
            test.assertTrue(!breakEvent(f.level, f.center, admin) && !placeEvent(f.level, f.center, admin)
                            && breakEvent(f.level, f.center, survivalAdmin) && placeEvent(f.level, f.center, creativeGuest),
                    "O24: the build bypass requires both creative mode and admin permission");
            test.assertTrue(teleport(f.guest, f.center, false) && !teleport(f.owner, f.center, false)
                            && !teleport(f.guest, f.center, true),
                    "O24: teleport denial affects other actors and preserves command teleports");
            move(f.guest, outside);
            test.assertTrue(!teleport(f.guest, outside, false), "O24: an outside teleport remains usable");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesPvpSanctuaryAndC7FollowAttackerAndVictim(GameTestHelper test) {
        registerExemption();
        try (Fixture f = new Fixture(test)) {
            long pvp = f.cast(f.owner, area("no_pvp", Form.INSCRIBED, 16)).id();
            f.cast(f.owner, area("no_teleport", Form.HELD, 16));
            var exempt = f.player(f.level, 0, false, false);
            exempt.addTag(EXEMPT);

            test.assertTrue(!damage(f.guest, f.level.damageSources().playerAttack(f.owner))
                            && damage(f.owner, f.level.damageSources().playerAttack(f.guest)),
                    "MO29: the PvP owner is exempt as attacker and protected as victim");
            var arrow = new Arrow(EntityType.ARROW, f.level);
            try {
                arrow.setOwner(f.owner);
                test.assertTrue(!damage(f.guest, f.level.damageSources().arrow(arrow, f.owner)),
                        "O24: an owner's attributed projectile remains exempt in the owner's PvP zone");
                arrow.setOwner(f.guest);
                test.assertTrue(damage(f.owner, f.level.damageSources().arrow(arrow, f.guest)),
                        "O24: PvP denies another player's attributed projectile against the owner");
            } finally {
                arrow.discard();
            }
            test.assertTrue(!damage(exempt, f.level.damageSources().playerAttack(f.guest))
                            && !damage(f.guest, f.level.damageSources().playerAttack(exempt))
                            && !teleport(exempt, f.center, false),
                    "Design 9B.6 C7: a world-state exempt entity bypasses restrictions and receives no protection");

            NeoForge.EVENT_BUS.post(new StandNullificationEvent.Others(exempt, f.level, f.center.getCenter(), 128,
                    id("gametest_zeroing")));
            test.assertTrue(damage(f.owner, f.level.damageSources().playerAttack(f.guest))
                            && teleport(f.guest, f.center, false),
                    "Design 9B.6: Stand nullification leaves inscribed and held zones enforcing for others");
            move(f.guest, f.center.east(18));
            move(f.owner, f.center.east(17));
            test.assertTrue(!damage(f.owner, f.level.damageSources().playerAttack(f.guest)),
                    "O24: PvP damage passes when both players are outside");

            move(f.owner, f.center);
            move(f.guest, f.center);
            TwohWorldRules.remove(f.level.getServer(), pvp);
            f.cast(f.owner, area("sanctuary", Form.INSCRIBED, 16));
            test.assertTrue(!damage(f.guest, f.level.damageSources().playerAttack(f.owner))
                            && damage(f.owner, f.level.damageSources().playerAttack(f.guest))
                            && damage(f.owner, f.level.damageSources().fall()),
                    "O24: sanctuary protects its owner while their own hits still land");
            test.assertTrue(!damage(f.owner, f.level.damageSources().fellOutOfWorld())
                            && !damage(f.owner, f.level.damageSources().genericKill()),
                    "O24: sanctuary preserves void damage and /kill");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesCancelOnlyCoveredExplosionSpawnAndGrief(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            f.cast(f.owner, area("no_explosion_grief", Form.INSCRIBED, 16));
            f.cast(f.owner, area("no_mob_griefing", Form.INSCRIBED, 16));
            long hostile = f.cast(f.owner, area("no_hostile_spawn", Form.INSCRIBED, 16)).id();
            BlockPos outside = f.center.east(17);
            test.assertTrue(explosion(f.level, f.guest, f.center, outside).equals(List.of(outside))
                            && explosion(f.level, f.owner, f.center, outside).equals(List.of(f.center, outside))
                            && !damage(f.guest, f.level.damageSources().badRespawnPointExplosion(f.center.getCenter())),
                    "O24: an explosion block overlay shrinks only a non-owner's covered block list");

            var zombie = EntityType.ZOMBIE.create(f.level);
            try {
                move(zombie, f.center);
                var grief = new EntityMobGriefingEvent(f.level, zombie);
                grief.setCanGrief(true);
                NeoForge.EVENT_BUS.post(grief);
                var trample = new BlockEvent.FarmlandTrampleEvent(f.level, f.center,
                        Blocks.FARMLAND.defaultBlockState(), 2, zombie);
                test.assertTrue(!grief.canGrief() && NeoForge.EVENT_BUS.post(trample).isCanceled(),
                        "O24: mob griefing and trampling inside the area are denied");
                move(zombie, outside);
                var outsideGrief = new EntityMobGriefingEvent(f.level, zombie);
                outsideGrief.setCanGrief(true);
                test.assertTrue(NeoForge.EVENT_BUS.post(outsideGrief).canGrief(),
                        "O24: mob griefing outside the area passes");
            } finally {
                zombie.discard();
            }
            test.assertTrue(spawnDenied(f.level, EntityType.ZOMBIE, f.center, MobSpawnType.NATURAL)
                            && !spawnDenied(f.level, EntityType.PIG, f.center, MobSpawnType.NATURAL)
                            && !spawnDenied(f.level, EntityType.ZOMBIE, outside, MobSpawnType.NATURAL)
                            && !spawnDenied(f.level, EntityType.ZOMBIE, f.center, MobSpawnType.SPAWNER),
                    "O24: hostile spawn denial filters by group, natural spawn type, and coordinates");
            TwohWorldRules.remove(f.level.getServer(), hostile);
            f.cast(f.owner, area("no_spawn", Form.INSCRIBED, 16));
            test.assertTrue(spawnDenied(f.level, EntityType.PIG, f.center, MobSpawnType.NATURAL)
                            && !spawnDenied(f.level, EntityType.PIG, outside, MobSpawnType.NATURAL),
                    "O24: all-spawn denial also covers passive mobs, only within the area");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesApplyDamageTagsAndActorlessDenials(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            long fall = f.cast(f.owner, area("no_fall_damage", Form.INSCRIBED, 16)).id();
            long fire = f.cast(f.owner, area("no_fire_damage", Form.INSCRIBED, 16)).id();
            long projectile = f.cast(f.owner, area("no_projectile_damage", Form.INSCRIBED, 16)).id();
            var sources = f.level.damageSources();
            var arrow = new Arrow(EntityType.ARROW, f.level);
            try {
                arrow.setOwner(f.guest);
                test.assertTrue(damage(f.owner, sources.fall()) && damage(f.owner, sources.onFire())
                                && damage(f.owner, sources.arrow(arrow, f.guest))
                                && !damage(f.owner, sources.playerAttack(f.guest)),
                        "O24: damage-tag overlays protect the owner and allow unlisted damage types");
                move(f.owner, f.center.east(17));
                test.assertTrue(!damage(f.owner, sources.fall()) && !damage(f.owner, sources.onFire())
                                && !damage(f.owner, sources.arrow(arrow, f.guest)),
                        "O24: damage-tag overlays leave victims outside the area unprotected");
            } finally {
                arrow.discard();
            }
            for (long id : new long[] {fall, fire, projectile}) TwohWorldRules.remove(f.level.getServer(), id);
            move(f.owner, f.center);
            long explosions = f.cast(f.owner, area("no_explosion_damage", Form.INSCRIBED, 16)).id();
            test.assertTrue(damage(f.owner, sources.explosion(f.guest, f.guest))
                            && !damage(f.guest, sources.explosion(f.owner, f.owner)),
                    "O24: explosion damage protects the owner from other actors and exempts the owner's attack");
            TwohWorldRules.remove(f.level.getServer(), explosions);

            f.cast(f.owner, area("no_fire_spread", Form.INSCRIBED, 16));
            f.cast(f.owner, area("no_hunger", Form.INSCRIBED, 16));
            f.cast(f.owner, area("no_natural_regen", Form.INSCRIBED, 16));
            BlockPos outside = f.center.east(17);
            test.assertTrue(TwohWorldRules.denies(f.level, f.center, Denial.FIRE_SPREAD, null, null, null)
                            && !TwohWorldRules.denies(f.level, outside, Denial.FIRE_SPREAD, null, null, null),
                    "O24: actorless fire spread denial applies only inside the area");
            for (Denial denial : new Denial[] {Denial.HUNGER, Denial.NATURAL_REGEN}) {
                test.assertTrue(TwohWorldRules.denies(f.level, f.center, denial, null, f.owner, null)
                                && !TwohWorldRules.denies(f.level, outside, denial, null, f.owner, null),
                        "O24: actorless " + denial + " covers its owner only while inside the area");
            }
            var naturalRegen = f.level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION);
            boolean original = naturalRegen.get();
            try {
                naturalRegen.set(true, f.level.getServer());
                var food = f.owner.getFoodData();
                f.owner.setHealth(10);
                food.setSaturation(6);
                food.setExhaustion(5);
                for (int tick = 0; tick < 10; tick++) food.tick(f.owner);
                test.assertTrue(f.owner.getHealth() == 10 && food.getSaturationLevel() == 6
                                && food.getExhaustionLevel() == 5,
                        "O24: FoodData ticks inside the zone suspend exhaustion and natural healing");
                move(f.owner, outside);
                for (int tick = 0; tick < 10; tick++) food.tick(f.owner);
                test.assertTrue(f.owner.getHealth() > 10 && food.getSaturationLevel() == 5,
                        "O24: the same FoodData resumes exhaustion and natural healing outside the zone");
            } finally {
                naturalRegen.set(original, f.level.getServer());
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesPriceUniverseWithoutRoundingAndRestoreFromAnotherLevel(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var request = scoped("no_explosion_grief", Scope.UNIVERSE, Form.INSCRIBED);
            var held = scoped("no_explosion_grief", Scope.UNIVERSE, Form.HELD);
            var rule = WorldRuleCatalog.get(request.rule());
            var settings = Settings.DEFAULT;
            test.assertTrue(TwohWorldRules.price(rule, request, 3, settings).openingSouls() == 180_000
                            && TwohWorldRules.price(rule, request, 4, settings).openingSouls() == 240_000
                            && TwohWorldRules.price(rule, request, 5, settings).openingSouls() == 300_000,
                    "MO56/MO57: universe cost multiplies the dimension cost by unrounded N divided by two");
            var heldPrice = TwohWorldRules.price(rule, held, 4, settings);
            test.assertTrue(heldPrice.openingSouls() == 4_800 && heldPrice.soulsPerSecond() == 40,
                    "O24b: universe held pricing applies the same unrounded multiplier to opening and rate");
            test.assertTrue(TwohWorldRules.price(withBaseCost(rule, 7), request, 5, settings).openingSouls() == 7_000
                            && TwohWorldRules.price(withBaseCost(rule, 1), held, 3, settings).openingSouls() == 12,
                    "O24b: only the final opening cost is rounded for odd level counts and small base prices");
            long used = 60_000L * f.level.getServer().levelKeys().size();
            var zone = f.cast(f.owner, request);
            test.assertTrue(zone.soulsPaid() == used && TwohSoulEnergy.get(f.owner) == SOULS - used,
                    "O24b: a live release charges once using the registered level count");
            for (ServerLevel level : f.level.getServer().getAllLevels()) {
                test.assertTrue(TwohWorldRules.zones(level).contains(zone)
                                && TwohWorldRules.denies(level, f.center, Denial.EXPLOSION_BLOCK_DAMAGE, null, null, null),
                        "O24b: the universe zone covers " + level.dimension().location());
            }
            var lateDimension = ResourceKey.create(Registries.DIMENSION, id("gametest_late_dimension"));
            test.assertTrue(zone.covers(lateDimension, f.center) && TwohSoulEnergy.get(f.owner) == SOULS - used,
                    "MO58: a universe zone's coverage is independent of the dimensions present at release");
            var authorAway = f.player(otherDimension(f.level), f.owner.getGameProfile(), 0, false, true);
            test.assertTrue(TwohWorldRules.restore(authorAway, zone.id()) == Code.OK
                            && TwohSoulEnergy.get(authorAway) == SOULS && !f.has(zone.id()),
                    "O24b: the owner can restore a universe rule from a different dimension");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesPersistOnlyInscriptionsAcrossReloadAndRestoreForFree(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var written = f.cast(f.owner, area("no_explosion_grief", Form.INSCRIBED, 32));
            var held = f.cast(f.owner, area("no_teleport", Form.HELD, 16));
            test.assertTrue(written.soulsPaid() == 3_000, "O25: a 32-block inscription costs 3000 souls");
            test.assertTrue(!TwohWorldRules.stop(f.owner, written.id()) && !TwohWorldRules.stop(f.guest, held.id()),
                    "O25: an inscription and another actor's maintained zone cannot be stopped");

            var storage = f.level.getDataStorage();
            String file = TwohWorldRules.LOCAL_DATA_NAME;
            var prior = storage.get(WorldRuleSavedData.FACTORY, file);
            storage.save();
            IOUtilities.waitUntilIOWorkerComplete();
            var root = f.level.getServer().getWorldPath(LevelResource.ROOT);
            var directory = DimensionType.getStorageFolder(f.level.dimension(), root).resolve("data").toFile();
            var loaded = new DimensionDataStorage(directory, DataFixers.getDataFixer(), f.level.registryAccess())
                    .get(WorldRuleSavedData.FACTORY, file);
            test.assertTrue(loaded != null && loaded != prior,
                    "O25: reading SavedData from disk returns a fresh world-rule store");
            storage.set(file, loaded);
            try {
                test.assertTrue(TwohWorldRules.zones(f.level).contains(written) && !f.has(held.id())
                                && TwohWorldRules.denies(f.level, f.center, Denial.EXPLOSION_BLOCK_DAMAGE,
                                        null, null, null),
                        "O25: only inscribed zones reload and enforce with their original metadata");
            } finally {
                storage.set(file, prior);
            }
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(f.owner));
            test.assertTrue(f.has(written.id()), "MO30: an inscribed zone survives the author's logout");
            test.assertTrue(!f.has(held.id()), "MO31: a held zone ends on the author's logout");
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(f.owner, f.level.damageSources().genericKill()));
            test.assertTrue(f.has(written.id()), "O25: an inscribed zone survives the author's death event");
            long balance = TwohSoulEnergy.get(f.owner);
            test.assertTrue(TwohWorldRules.restore(f.guest, written.id()) == Code.NO_PERMISSION
                            && TwohSoulEnergy.get(f.owner) == balance && f.has(written.id()),
                    "O25: only the author restores an inscription and a refusal is free");
            test.assertTrue(TwohWorldRules.restore(f.owner, written.id()) == Code.OK
                            && TwohSoulEnergy.get(f.owner) == balance && !f.has(written.id()),
                    "O25: the author restores the inscription for free");
        }
        test.succeed();
    }

    private static Fixture billingFixture(GameTestHelper test) {
        Fixture f = new Fixture(test);
        test.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { f.close(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { f.close(); }
            @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
                f.close();
            }
        });
        return f;
    }

    @GameTest(template = "empty", batch = "twoh_world_rules_billing", timeoutTicks = 100)
    public static void worldRulesCarryFractionalHeldChargesAndStopWhenUnpaid(GameTestHelper test) {
        Fixture f = billingFixture(test);
        TwohSoulEnergy.set(f.owner, 61);
        var request = area("no_explosion_grief", Form.HELD, 32);
        var quote = TwohWorldRules.quote(f.owner, request);
        test.assertTrue(quote.openingSouls() == 60 && quote.soulsPerSecond() == 0.5 && TwohSoulEnergy.get(f.owner) == 61,
                "O25: a quote leaves the 60 opening souls untouched and exposes the fractional rate");
        var zone = f.cast(f.owner, request);
        test.assertTrue(TwohSoulEnergy.get(f.owner) == 1, "O25: a held cast charges the opening exactly once");
        test.runAfterDelay(21, () -> test.assertTrue(f.has(zone.id()) && TwohSoulEnergy.get(f.owner) == 1,
                "O25: the first half-soul is carried without premature rounding or removal"));
        test.runAfterDelay(41, () -> test.assertTrue(f.has(zone.id()) && TwohSoulEnergy.get(f.owner) == 0,
                "O25: two half-souls settle as exactly one whole soul"));
        test.runAfterDelay(81, () -> {
            test.assertTrue(!f.has(zone.id()) && TwohSoulEnergy.get(f.owner) == 0,
                    "O25: an unpaid whole-soul interval ends the process without a negative balance");
            test.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void heldExpiresWithFraction(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var rule = id("no_explosion_grief");
            var timed = new Request(rule, "", Scope.AREA, Form.HELD, 32, 2);
            test.assertValueEqual(TwohWorldRules.quote(f.owner, timed),
                    TwohWorldRules.quote(f.owner, area("no_explosion_grief", Form.HELD, 32)),
                    "A deadline must not change the quote");
            var written = f.cast(f.owner, area("no_teleport", Form.INSCRIBED, 16));
            long balance = TwohSoulEnergy.get(f.owner);
            var zone = f.cast(f.owner, timed);
            var early = f.cast(f.owner, timed);
            var server = f.level.getServer();
            var clock = server.getWorldData().overworldData();
            long start = clock.getGameTime();
            try {
                clock.setGameTime(start + 20);
                TwohWorldRules.tick(server);
                clock.setGameTime(start + 30);
                test.assertTrue(TwohWorldRules.stop(f.owner, early.id()) && TwohSoulEnergy.get(f.owner) == balance - 120,
                        "Stopping after 30 ticks must not round up the first half-soul");
                clock.setGameTime(start + 39);
                TwohWorldRules.tick(server);
                test.assertTrue(f.has(zone.id()) && !f.has(early.id()), "The second hold must last the full two seconds");
                clock.setGameTime(start + 40);
                TwohWorldRules.tick(server);
                test.assertTrue(!f.has(zone.id()) && f.has(written.id()) && TwohSoulEnergy.get(f.owner) == balance - 121
                                && !TwohWorldRules.stop(f.owner, zone.id()),
                        "Exactly 61 souls for two seconds, 60 for early stop, with the inscription intact");

                var skipped = f.cast(f.owner, timed);
                clock.setGameTime(start + 60);
                TwohWorldRules.tick(server);
                clock.setGameTime(start + 81);
                TwohWorldRules.tick(server);
                test.assertTrue(!f.has(skipped.id()) && TwohSoulEnergy.get(f.owner) == balance - 181,
                        "A skipped deadline must not trigger a late bill");
                test.assertTrue(TwohWorldRules.preview(f.owner, new Request(rule, "", Scope.AREA, Form.HELD, 32, -1))
                                .status() == Code.WRONG_TARGET
                                && TwohWorldRules.preview(f.owner, new Request(rule, "", Scope.AREA, Form.INSCRIBED, 32, 1))
                                        .status() == Code.WRONG_TARGET,
                        "Invalid and inscribed deadlines must fail before payment");

                var global = f.cast(f.owner, new Request(rule, "", Scope.UNIVERSE, Form.HELD, 0, 1));
                var local = f.cast(f.owner, new Request(rule, "", Scope.DIMENSION, Form.HELD, 0, Integer.MAX_VALUE));
                var limited = new Limits(def -> true, Set.of(Form.HELD, Form.INSCRIBED),
                        Set.of(Scope.DIMENSION, Scope.UNIVERSE), 128, 2);
                var previous = TwohWorldRules.configureLimits(player -> limited);
                try {
                    clock.setGameTime(start + 101);
                    TwohWorldRules.tick(server);
                    test.assertTrue(!f.has(global.id()) && f.has(local.id())
                                    && local.holdEndsAt() == local.createdAt() + Integer.MAX_VALUE * 20L,
                            "An expired global hold must release its slot before the next long-lived local hold");
                } finally {
                    TwohWorldRules.configureLimits(previous);
                }
            } finally {
                clock.setGameTime(start);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void freeRealmHoldExpires(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            UUID session = UUID.randomUUID();
            var previous = TwohWorldRules.configureRealms(player -> player == f.owner ? session : null);
            var server = f.level.getServer();
            var clock = server.getWorldData().overworldData();
            long start = clock.getGameTime();
            try {
                TwohWorldRules.addRealmDefaults(f.owner, session);
                var defaults = TwohWorldRules.zones(f.level).stream().filter(zone -> session.equals(zone.realm())).toList();
                test.assertTrue(defaults.size() == 3 && defaults.stream().allMatch(zone -> zone.holdEndsAt() == 0),
                        "Built-in protections must not inherit a player deadline");
                var request = new Request(id("no_projectile_damage"), "", Scope.REALM, Form.HELD, 0, 1);
                test.assertTrue(TwohWorldRules.quote(f.owner, request).soulsPerSecond() == 0,
                        "The realm fixture must have no upkeep");
                var zone = f.cast(f.owner, request);
                TwohWorldRules.endHeld(f.owner);
                TwohWorldRules.onLogout(new PlayerEvent.PlayerLoggedOutEvent(f.guest));
                test.assertTrue(f.has(zone.id()), "Ordinary cleanup and another player's logout must spare the realm");
                clock.setGameTime(start + 20);
                TwohWorldRules.tick(server);
                test.assertTrue(!f.has(zone.id()) && TwohSoulEnergy.get(f.owner) == SOULS - zone.soulsPaid(),
                        "A realm hold with zero upkeep must stop on its deadline");
                var untimed = f.cast(f.owner, scoped("no_teleport", Scope.REALM, Form.HELD));
                var death = f.cast(f.owner, request);
                TwohWorldRules.onDeath(new LivingDeathEvent(f.owner, f.level.damageSources().genericKill()));
                test.assertTrue(!f.has(death.id()), "Death must end a timed realm hold immediately");
                var logout = f.cast(f.owner, request);
                TwohWorldRules.onLogout(new PlayerEvent.PlayerLoggedOutEvent(f.owner));
                test.assertTrue(!f.has(logout.id()), "Logout must end a timed realm hold immediately");
                var travel = f.cast(f.owner, request);
                TwohWorldRules.onDimensionChange(new PlayerEvent.PlayerChangedDimensionEvent(f.owner,
                        f.level.dimension(), otherDimension(f.level).dimension()));
                test.assertTrue(!f.has(travel.id()) && f.has(untimed.id()) && defaults.stream().allMatch(z -> f.has(z.id())),
                        "Dimension changes stop timed holds and leave session-managed rules to realm teardown");
            } finally {
                clock.setGameTime(start);
                TwohWorldRules.endRealm(server, session);
                TwohWorldRules.configureRealms(previous);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_rules_billing")
    public static void holdSaveScope(GameTestHelper test) {
        Fixture f = billingFixture(test);
        var written = f.cast(f.owner, area("no_teleport", Form.INSCRIBED, 16));
        var held = f.cast(f.owner, new Request(id("no_explosion_grief"), "", Scope.AREA, Form.HELD, 32, 2));
        long balance = TwohSoulEnergy.get(f.owner);
        test.runAfterDelay(30, () -> {
            var storage = f.level.getDataStorage();
            var file = TwohWorldRules.LOCAL_DATA_NAME;
            var original = storage.get(WorldRuleSavedData.FACTORY, file);
            storage.save();
            IOUtilities.waitUntilIOWorkerComplete();
            var root = f.level.getServer().getWorldPath(LevelResource.ROOT);
            var directory = DimensionType.getStorageFolder(f.level.dimension(), root).resolve("data").toFile();
            var loaded = new DimensionDataStorage(directory, DataFixers.getDataFixer(), f.level.registryAccess())
                    .get(WorldRuleSavedData.FACTORY, file);
            test.assertTrue(loaded != null && loaded != original, "The saved zones must load from disk independently");
            var saved = loaded.save(new CompoundTag(), f.level.registryAccess()).getList("Zones", Tag.TAG_COMPOUND);
            var ids = saved.stream().map(tag -> ((CompoundTag) tag).getLong("Id")).toList();
            test.assertTrue(ids.contains(written.id()) && !ids.contains(held.id()),
                    "Only the inscription may survive a restart");
            test.assertTrue(TwohWorldRules.zones(f.level).stream().anyMatch(zone -> zone == held)
                            && held.holdEndsAt() == held.createdAt() + 40 && written.holdEndsAt() == 0,
                    "Saving must preserve the live instance and its release-based deadline");
            var owner = WorldRuleViews.payload(f.owner).zones().stream().filter(row -> row.id() == held.id())
                    .findFirst().orElseThrow();
            test.assertTrue(owner.owned() && owner.holdEndsAt() == held.holdEndsAt()
                            && WorldRuleViews.worldPage(f.owner).zones().contains(owner)
                            && WorldRuleViews.payload(f.guest).zones().stream().anyMatch(row -> row.id() == held.id()
                                    && !row.owned() && row.holdEndsAt() == held.holdEndsAt())
                            && WorldRuleViews.payload(f.level).zones().stream().noneMatch(row -> row.owned()),
                    "Page and zone deadlines agree, and two players with the same name have distinct ownership");
        });
        test.runAfterDelay(41, () -> {
            test.assertTrue(!f.has(held.id()) && f.has(written.id()) && TwohSoulEnergy.get(f.owner) == balance - 1,
                    "Saving halfway through billing must preserve the carry and stop at the original deadline");
            test.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesHeldLifecycleAndRealmPriceUseTheirOwnScope(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var held = area("no_teleport", Form.HELD, 16);
            var zone = f.cast(f.owner, held);
            test.assertTrue(TwohWorldRules.stop(f.owner, zone.id()) && !f.has(zone.id()),
                    "O25: the author can stop a held zone");
            zone = f.cast(f.owner, held);
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(f.owner, f.level.damageSources().genericKill()));
            test.assertTrue(!f.has(zone.id()), "O25: a player death event ends the author's held zone");
            zone = f.cast(f.owner, held);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(f.owner, f.level.dimension(),
                    otherDimension(f.level).dimension()));
            test.assertTrue(!f.has(zone.id()), "O25: a dimension-change event ends the author's held zone");

            UUID session = UUID.randomUUID();
            var access = new TwohWorldRules.RealmAccess() {
                @Override public UUID session(ServerPlayer user) { return user == f.owner ? session : null; }
                @Override public boolean contains(ServerLevel level, BlockPos pos, UUID realm) {
                    return level == f.level && session.equals(realm) && pos.equals(f.center);
                }
            };
            var previous = TwohWorldRules.configureRealms(access);
            try {
                var realm = scoped("no_projectile_damage", Scope.REALM, Form.HELD);
                var quote = TwohWorldRules.quote(f.owner, realm);
                test.assertTrue(quote.openingSouls() == 35 && quote.soulsPerSecond() == 0
                                && TwohWorldRules.quote(f.owner, area("no_projectile_damage", Form.INSCRIBED, 16))
                                        .openingSouls() == 35,
                        "MO35: the realm factor applies once, and an area inside one's Heaven costs no more than all of it");
                var bound = f.cast(f.owner, realm);
                test.assertTrue(session.equals(bound.realm()) && f.has(bound.id()),
                        "O25: a realm rule records the live session binding");
                var arrow = new Arrow(EntityType.ARROW, f.level);
                try {
                    arrow.setOwner(f.guest);
                    var source = f.level.damageSources().arrow(arrow, f.guest);
                    test.assertTrue(damage(f.owner, source), "O25: a realm-scope rule protects targets inside the realm");
                    move(f.owner, f.center.east());
                    test.assertTrue(!damage(f.owner, source), "MO34: a realm rule does not enforce outside its arena");
                } finally {
                    arrow.discard();
                }
                TwohWorldRules.endRealm(f.level.getServer(), session);
                test.assertTrue(!f.has(bound.id()), "O25: ending a realm session removes its scoped rules");
            } finally {
                TwohWorldRules.configureRealms(previous);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesServerPermissionsAndCapsAreCheckedAtQuoteAndCast(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var restricted = new AtomicReference<>(Settings.DEFAULT);
            var previous = TwohWorldRules.configureSettings(restricted::get);
            try {
                var dimension = scoped("no_explosion_grief", Scope.DIMENSION, Form.HELD);
                var inscribed = area("no_explosion_grief", Form.INSCRIBED, 16);
                var universe = scoped("no_explosion_grief", Scope.UNIVERSE, Form.HELD);
                test.assertTrue(TwohWorldRules.quote(f.owner, dimension).openingSouls() == 2400
                                && !f.owner.hasPermissions(2),
                        "MO32: a non-admin can cast a dimension-scope rule with default server settings");
                f.cast(f.owner, dimension);
                f.cast(f.owner, inscribed);
                restricted.set(settings(Policy.ADMINS, Policy.ADMINS, Policy.ADMINS, 32, 3, 32, 1, Set.of(), false));
                var admin = f.player(f.level, 2, false, true);
                for (Request request : List.of(dimension, inscribed, universe)) {
                    test.assertTrue(TwohWorldRules.quote(f.owner, request).status() == Code.NO_PERMISSION
                                    && TwohWorldRules.quote(admin, request).status() == Code.OK,
                            "O24b/O26: ADMINS policy uses the sender's actual permission for " + request);
                }
                f.cast(admin, universe);
                var otherAdmin = f.player(f.level, 2, false, true);
                test.assertTrue(TwohWorldRules.quote(otherAdmin, universe).status() == Code.LIMIT_REACHED,
                        "O24b: the universe cap counts concurrent zones from every author");
                test.assertTrue(TwohWorldRules.quote(admin, area("no_explosion_grief", Form.HELD, 64))
                                .status() == Code.LIMIT_REACHED,
                        "O26: a radius above the server maximum is refused without shrinking it");

                restricted.set(settings(Policy.ALL, Policy.ALL, Policy.ALL, 128, 2, 32, 8, Set.of(), false));
                test.assertTrue(TwohWorldRules.quote(f.owner, inscribed).status() == Code.LIMIT_REACHED
                                && TwohWorldRules.quote(admin, inscribed).status() == Code.OK,
                        "O26: a player's limit counts their active rules across scopes");
                restricted.set(settings(Policy.ALL, Policy.ALL, Policy.ALL, 128, 3, 2, 8, Set.of(), false));
                test.assertTrue(TwohWorldRules.quote(otherAdmin, dimension).status() == Code.LIMIT_REACHED,
                        "O26: a dimension's limit counts local zones from every author");
                restricted.set(settings(Policy.ALL, Policy.ALL, Policy.ALL, 128, 3, 32, 8,
                        Set.of(f.level.dimension().location()), false));
                test.assertTrue(TwohWorldRules.quote(otherAdmin, dimension).status() == Code.DISABLED,
                        "O26: an administrator cannot bypass a blocked dimension");
            } finally {
                TwohWorldRules.configureSettings(previous);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesSkipLandProbesByDefault(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            loadBuildProbes(f.level, f.center);
            var probes = new AtomicInteger();
            Consumer<BlockEvent.BreakEvent> onBreak = event -> {
                if (event.getPlayer() == f.owner) {
                    probes.incrementAndGet();
                    event.setCanceled(true);
                }
            };
            Consumer<BlockEvent.EntityPlaceEvent> onPlace = event -> {
                if (event.getEntity() == f.owner) {
                    probes.incrementAndGet();
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BlockEvent.BreakEvent.class, onBreak);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BlockEvent.EntityPlaceEvent.class, onPlace);
            try {
                for (var request : List.of(area("no_block_break", Form.HELD, 16), area("no_block_place", Form.INSCRIBED, 16))) {
                    long balance = TwohSoulEnergy.get(f.owner);
                    var quote = TwohWorldRules.quote(f.owner, request);
                    test.assertTrue(quote.status() == Code.OK && probes.get() == 0 && TwohSoulEnergy.get(f.owner) == balance,
                            "Quoting a block rule must skip simulated build events by default");
                    var zone = f.cast(f.owner, request);
                    test.assertTrue(f.has(zone.id()) && probes.get() == 0
                                    && TwohSoulEnergy.get(f.owner) == balance - quote.openingSouls(),
                            "A block rule must open at the quoted price without simulated build events");
                }
            } finally {
                NeoForge.EVENT_BUS.unregister(onPlace);
                NeoForge.EVENT_BUS.unregister(onBreak);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesCorpseLimitsAndProtectedGroundRefuseWithoutPayment(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var noParts = new Limits(rule -> false, Set.of(Form.HELD), Set.of(Scope.AREA), 16, 1);
            var ears = new Limits(rule -> rule.handler() == WorldRuleDefinition.Handler.DENY,
                    Set.of(Form.HELD), Set.of(Scope.AREA), 16, 1);
            var progression = new AtomicReference<>(noParts);
            var previous = TwohWorldRules.configureLimits(player -> player == f.owner ? progression.get() : Limits.UNRESTRICTED);
            try {
                var held = area("no_block_break", Form.HELD, 16);
                test.assertTrue(TwohWorldRules.cast(f.owner, held).code() == Code.NO_PERMISSION
                                && TwohSoulEnergy.get(f.owner) == SOULS,
                        "Corpse limits: an unavailable rule cannot cast or spend souls");
                progression.set(ears);
                test.assertTrue(TwohWorldRules.quote(f.owner, area("no_block_break", Form.INSCRIBED, 16))
                                .status() == Code.NO_PERMISSION
                                && TwohWorldRules.quote(f.owner, scoped("no_block_break", Scope.DIMENSION, Form.HELD))
                                        .status() == Code.NO_PERMISSION
                                && TwohWorldRules.quote(f.owner, area("no_block_break", Form.HELD, 32))
                                        .status() == Code.LIMIT_REACHED,
                        "Corpse limits: early progression cannot exceed its allowed form, scope or radius");

                loadBuildProbes(f.level, f.center);
                var probes = new java.util.HashSet<BlockPos>();
                Consumer<BlockEvent.BreakEvent> prevent = event -> {
                    if (event.getPlayer() == f.owner) {
                        probes.add(event.getPos().immutable());
                        if (event.getPos().equals(f.center.offset(11, 0, -11))) event.setCanceled(true);
                    }
                };
                var previousLand = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
                NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BlockEvent.BreakEvent.class, prevent);
                try {
                    TwohConfig.RESPECT_LAND_PROTECTION.set(true);
                    test.assertTrue(TwohWorldRules.quote(f.owner, held).status() == Code.PROTECTED
                                    && probes.size() == 9 && probes.contains(f.center) && TwohSoulEnergy.get(f.owner) == SOULS,
                            "An opted-in quote must respect the last perimeter veto without charging");
                    probes.clear();
                    var refused = TwohWorldRules.cast(f.owner, held);
                    test.assertTrue(refused.code() == Code.PROTECTED && TwohSoulEnergy.get(f.owner) == SOULS
                                    && probes.size() == 9 && probes.contains(f.center),
                            "O26/MO17: a denial at the eighth perimeter probe refuses the cast after nine real probes");
                } finally {
                    TwohConfig.RESPECT_LAND_PROTECTION.set(previousLand);
                    NeoForge.EVENT_BUS.unregister(prevent);
                }
                f.cast(f.owner, held);
                test.assertTrue(TwohWorldRules.quote(f.owner, area("no_fire_spread", Form.HELD, 16))
                                .status() == Code.LIMIT_REACHED,
                        "Corpse limits: the progression cap constrains the number of active rules");
            } finally {
                TwohWorldRules.configureLimits(previous);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesBaseCorpseTierAllowsOneShotSkyChanges(GameTestHelper test) {
        try (Fixture f = new Fixture(test, true)) {
            boolean d4c = ModList.get().isLoaded("rotp_d4c");
            var baseFixture = new Limits(rule -> rule.handler() == WorldRuleDefinition.Handler.WEATHER_SET
                    || rule.handler() == WorldRuleDefinition.Handler.TIME_SET, Set.of(Form.HELD),
                    Set.of(Scope.AREA), 16, 0);
            var previewGrade = TwohWorldRules.limits(f.owner);
            test.assertTrue(!d4c || previewGrade.maxRadius() == 16 && previewGrade.maxActive() == 2
                            && previewGrade.forms().equals(Set.of(Form.HELD)),
                    "The live corpse provider must install the actual zero-part grade");
            var previous = d4c ? null : TwohWorldRules.configureLimits(
                    player -> player == f.owner ? baseFixture : Limits.UNRESTRICTED);
            var sky = (net.minecraft.world.level.storage.ServerLevelData) f.level.getLevelData();
            long oldTime = sky.getDayTime();
            int oldClear = sky.getClearWeatherTime();
            int oldRain = sky.getRainTime();
            int oldThunder = sky.getThunderTime();
            boolean raining = sky.isRaining();
            boolean thundering = sky.isThundering();
            try {
                var weather = new Request(id("weather_set"), "rain", Scope.DIMENSION, Form.INSCRIBED, 0);
                var time = new Request(id("time_set"), "midnight", Scope.DIMENSION, Form.INSCRIBED, 0);
                test.assertTrue(TwohWorldRules.preview(f.owner, weather).status() == Code.OK
                                && TwohWorldRules.preview(f.owner, time).status() == Code.OK,
                        "One-shot sky changes preview at the base tier with no active slots");
                var rain = TwohWorldRules.cast(f.owner, weather);
                var midnight = TwohWorldRules.cast(f.owner, time);
                test.assertTrue(rain.success() && rain.zone() == null && midnight.success() && midnight.zone() == null
                                && sky.isRaining() && Math.floorMod(sky.getDayTime(), 24000) == 18000,
                        "One-shot sky changes take effect without leaving an active zone");
                long balance = TwohSoulEnergy.get(f.owner);
                var hold = new Request(id("time_hold"), "", Scope.DIMENSION, Form.HELD, 0);
                var invalid = new Request(id("weather_set"), "unavailable", Scope.DIMENSION, Form.INSCRIBED, 0);
                test.assertTrue(TwohWorldRules.preview(f.owner, hold).status() == Code.NO_PERMISSION
                                && TwohWorldRules.cast(f.owner, hold).code() == Code.NO_PERMISSION
                                && TwohWorldRules.preview(f.owner, invalid).status() == Code.WRONG_TARGET
                                && TwohWorldRules.cast(f.owner, invalid).code() == Code.WRONG_TARGET
                                && TwohSoulEnergy.get(f.owner) == balance,
                        "Sky exemption must leave fixed rules and invalid data refused before payment");
            } finally {
                if (!d4c) TwohWorldRules.configureLimits(previous);
                sky.setDayTime(oldTime);
                sky.setClearWeatherTime(oldClear);
                sky.setRainTime(oldRain);
                sky.setThunderTime(oldThunder);
                sky.setRaining(raining);
                sky.setThundering(thundering);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesCorpseLossKeepsWrittenAndEarliestLegalHeldRules(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var grade = new AtomicReference<>(Limits.UNRESTRICTED);
            var previous = TwohWorldRules.configureLimits(player -> player == f.owner ? grade.get() : Limits.UNRESTRICTED);
            var previousSettings = TwohWorldRules.configureSettings(() -> new Settings(true, true, true,
                    Policy.ALL, Policy.ALL, Policy.ALL, 128, 8, 32, 8, Set.of(), false, 0.1, 1));
            try {
                loadBuildProbes(f.level, f.center);
                var written = f.cast(f.owner, area("no_explosion_grief", Form.INSCRIBED, 16));
                var wide = f.cast(f.owner, area("no_block_break", Form.HELD, 32));
                var oldestLegal = f.cast(f.owner, area("no_block_place", Form.HELD, 16));
                var newest = f.cast(f.owner, area("no_fire_spread", Form.HELD, 16));
                grade.set(new Limits(rule -> true, Set.of(Form.HELD), Set.of(Scope.AREA), 16, 2));
                long balance = TwohSoulEnergy.get(f.owner);
                TwohWorldRules.tick(f.level.getServer());
                test.assertTrue(f.has(written.id()) && f.has(oldestLegal.id()) && !f.has(wide.id()) && !f.has(newest.id())
                                && TwohSoulEnergy.get(f.owner) == balance,
                        "Dropping a grade keeps the written zone and earliest eligible held zone without billing the rest");
            } finally {
                TwohWorldRules.configureSettings(previousSettings);
                TwohWorldRules.configureLimits(previous);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesQuotesAndVetoesAreFreeAndNeverUndoBlockProtection(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var gamerules = f.level.getGameRules().createTag();
            var request = area("no_explosion_grief", Form.INSCRIBED, 16);
            var calls = new AtomicInteger();
            Consumer<WorldRuleEvent.Pre> refuse = event -> {
                if (event.user() == f.owner) {
                    calls.incrementAndGet();
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(WorldRuleEvent.Pre.class, refuse);
            try {
                var quote = TwohWorldRules.quote(f.owner, request);
                test.assertTrue(quote.status() == Code.OK && quote.openingSouls() == 750
                                && calls.get() == 0 && TwohSoulEnergy.get(f.owner) == SOULS,
                        "O26: quoting computes the price without posting a cast event or charging souls");
                var result = TwohWorldRules.cast(f.owner, request);
                test.assertTrue(!result.success() && result.failure() == Failure.CANCELED && calls.get() == 1
                                && TwohSoulEnergy.get(f.owner) == SOULS && result.zone() == null,
                        "O26: WorldRuleEvent.Pre can cancel the real cast before payment or zone creation");
            } finally {
                NeoForge.EVENT_BUS.unregister(refuse);
            }
            TwohSoulEnergy.set(f.owner, 749);
            var unpaid = TwohWorldRules.cast(f.owner, request);
            test.assertTrue(unpaid.failure() == Failure.NO_SOULS && unpaid.zone() == null
                            && TwohSoulEnergy.get(f.owner) == 749,
                    "O26: an unaffordable inscription leaves the entire balance and zone list untouched");
            TwohSoulEnergy.set(f.owner, SOULS);

            Consumer<BlockEvent.BreakEvent> protectedBlock = event -> {
                if (event.getPlayer() == f.owner) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BlockEvent.BreakEvent.class, protectedBlock);
            try {
                test.assertTrue(breakEvent(f.level, f.center, f.owner),
                        "MO33: outside any zone, a canceled block event stays canceled");
            } finally {
                NeoForge.EVENT_BUS.unregister(protectedBlock);
            }
            loadBuildProbes(f.level, f.center);
            f.cast(f.owner, area("no_block_break", Form.INSCRIBED, 16));
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BlockEvent.BreakEvent.class, protectedBlock);
            try {
                test.assertTrue(breakEvent(f.level, f.center, f.owner),
                        "MO33: a zone's owner bypass cannot undo another mod's block cancellation");
            } finally {
                NeoForge.EVENT_BUS.unregister(protectedBlock);
            }
            test.assertTrue(gamerules.equals(f.level.getGameRules().createTag()),
                    "O27: normal zone activation and enforcement leaves every gamerule unchanged");

            long before = f.level.getDayTime();
            long soulBalance = TwohSoulEnergy.get(f.owner);
            try {
                var oneshot = TwohWorldRules.cast(f.owner,
                        new Request(id("time_set"), "midnight", Scope.DIMENSION, Form.INSCRIBED, 0));
                test.assertTrue(oneshot.success() && oneshot.zone() == null && Math.floorMod(f.level.getDayTime(), 24000) == 18000
                                && TwohSoulEnergy.get(f.owner) == soulBalance - 150
                                && gamerules.equals(f.level.getGameRules().createTag()),
                        "O27: a one-shot time change charges its flat price and writes no overlay or gamerule");
            } finally {
                f.level.setDayTime(before);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_rule_commands")
    public static void operatorListsAndRemovesWorldRulesWhileDisabled(GameTestHelper test)
            throws CommandSyntaxException {
        var server = test.getLevel().getServer();
        var insomnia = server.getGameRules().getRule(GameRules.RULE_DOINSOMNIA);
        boolean original = insomnia.get();
        var previous = TwohWorldRules.configureSettings(() -> Settings.DEFAULT);
        try (Fixture f = new Fixture(test)) {
            insomnia.set(true, server);
            var local = f.cast(f.owner, area("no_pvp", Form.INSCRIBED, 16));
            var lease = f.cast(f.owner, new Request(WorldRuleGameRuleIndex.id("doInsomnia"), "false",
                    Scope.UNIVERSE, Form.INSCRIBED, 0));
            test.assertTrue(!insomnia.get() && lease.scope() == Scope.SERVER, "Install a live gamerule lease for removal");

            TwohWorldRules.configureSettings(() -> new Settings(false, true, false, Policy.ALL, Policy.ALL, Policy.ALL,
                    128, 3, 32, 8, Set.of(), Policy.ALL, 0.1, 1));
            test.assertTrue(TwohWorldRules.zones(f.level).isEmpty(), "O40 fixture must disable enforcement");
            var dispatcher = server.getCommands().getDispatcher();
            var messages = new ArrayList<Component>();
            var operator = server.createCommandSourceStack().withPermission(2).withSource(captureRuleCommandOutput(messages));
            var ordinary = operator.withPermission(0);
            String dimension = f.level.dimension().location().toString();
            for (String suffix : List.of("list", "remove " + lease.id(),
                    "clear", "clear " + dimension)) {
                var denied = dispatcher.parse("twoh rules " + suffix, ordinary);
                var allowed = dispatcher.parse("twoh rules " + suffix, operator);
                test.assertTrue(denied.getContext().getNodes().isEmpty() && !allowed.getReader().canRead()
                        && allowed.getContext().getCommand() != null, "O36 permission or route: " + suffix);
            }
            test.assertTrue(dispatcher.execute("twoh rules list", operator) == TwohWorldRules.allZones(server).size()
                            && listedRule(messages, local.id()) && listedRule(messages, lease.id()),
                    "O40 list includes stored local rules and server leases while enforcement is disabled");
            test.assertTrue(dispatcher.execute("twoh rules remove " + lease.id(), operator) == 1 && insomnia.get()
                            && TwohWorldRules.allZones(server).stream().noneMatch(zone -> zone.id() == lease.id()),
                    "O40 operator removal restores the original gamerule and removes the lease");
            test.assertTrue(dispatcher.execute("twoh rules remove " + lease.id(), operator) == 0,
                    "Removing a missing rule must report zero changes");
        } finally {
            insomnia.set(original, server);
            TwohWorldRules.configureSettings(previous);
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_rule_commands")
    public static void operatorClearsWorldRulesByDimensionThenGlobally(GameTestHelper test)
            throws CommandSyntaxException {
        var server = test.getLevel().getServer();
        var previous = TwohWorldRules.configureSettings(() -> Settings.DEFAULT);
        try (Fixture f = new Fixture(test)) {
            var other = otherDimension(f.level);
            var otherOwner = f.player(other, 0, false, true);
            var local = f.cast(f.owner, scoped("no_pvp", Scope.DIMENSION, Form.INSCRIBED));
            var remote = f.cast(otherOwner, scoped("no_pvp", Scope.DIMENSION, Form.INSCRIBED));
            var universe = f.cast(otherOwner, scoped("no_explosion_grief", Scope.UNIVERSE, Form.INSCRIBED));
            var dispatcher = server.getCommands().getDispatcher();
            var operator = server.createCommandSourceStack().withPermission(2).withSuppressedOutput();
            test.assertTrue(dispatcher.execute("twoh rules clear " + other.dimension().location(), operator) == 1,
                    "Dimension clear removes only the targeted dimension's rule");
            var remaining = TwohWorldRules.allZones(server);
            test.assertTrue(remaining.contains(local) && remaining.contains(universe) && !remaining.contains(remote),
                    "Dimension clear preserves other dimensions and global scope even for an author in the target");
            test.assertTrue(dispatcher.execute("twoh rules clear", operator) == remaining.size()
                            && TwohWorldRules.allZones(server).isEmpty(),
                    "Clear without a dimension also removes all global rules");
        } finally {
            TwohWorldRules.configureSettings(previous);
        }
        test.succeed();
    }

    private static CommandSource captureRuleCommandOutput(List<Component> messages) {
        return new CommandSource() {
            @Override public void sendSystemMessage(Component message) { messages.add(message); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
    }

    private static boolean listedRule(List<Component> messages, long id) {
        return messages.stream().anyMatch(message -> message.getContents() instanceof TranslatableContents line
                && line.getKey().equals("commands.rotp_twoh.rules.entry")
                && Long.toString(id).equals(line.getArgs()[0]));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesGameruleJournalRecoversAfterRemovalAndRestart(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var rules = f.level.getServer().getGameRules();
            var mobLoot = rules.getRule(GameRules.RULE_DOMOBLOOT);
            boolean original = mobLoot.get();
            var admin = f.player(f.level, 4, false, true);
            var request = scoped("gametest_gamerule", Scope.UNIVERSE, Form.INSCRIBED);
            var previous = TwohWorldRules.configureSettings(() -> Settings.DEFAULT);
            try {
                reloadGameruleFixture(f.level, true);
                mobLoot.set(true, f.level.getServer());
                test.assertTrue(WorldRuleCatalog.get(WorldRuleGameRuleIndex.id("doMobLoot")) == null,
                        "WR-AUTO-SHADOW: a handwritten key takes priority over the automatic entry");
                var ordinary = f.cast(f.owner, request);
                test.assertTrue(ordinary.scope() == Scope.SERVER && !mobLoot.get()
                                && TwohWorldRules.remove(f.level.getServer(), ordinary.id()) && mobLoot.get(),
                        "O27: default ALL accepts the Universe order and uses the SERVER lease");
                TwohWorldRules.configureSettings(() -> settings(Policy.ALL, Policy.ALL, Policy.ALL,
                        128, 3, 32, 8, Set.of(), true));
                test.assertTrue(TwohWorldRules.cast(f.owner, request).code() == Code.NO_PERMISSION,
                        "O27: ADMINS refuses an ordinary user");
                var applied = f.cast(admin, request);
                test.assertTrue(!mobLoot.get() && TwohWorldRules.remove(f.level.getServer(), applied.id()) && mobLoot.get(),
                        "O27: a permitted gamerule lease changes its value and restores the original on removal");

                var restarting = f.cast(admin, request);
                var storage = f.level.getServer().overworld().getDataStorage();
                String file = TwohWorldRules.UNIVERSE_DATA_NAME;
                var active = storage.get(WorldRuleSavedData.FACTORY, file);
                storage.set(file, WorldRuleSavedData.FACTORY.constructor().get());
                try {
                    TwohWorldRules.onServerStarted(new ServerStartedEvent(f.level.getServer()));
                    test.assertTrue(mobLoot.get() && !f.has(restarting.id()),
                            "O27: startup restores a journaled gamerule whose zone was interrupted before saving");
                } finally {
                    storage.set(file, active);
                }
            } finally {
                TwohWorldRules.configureSettings(previous);
                f.zones.forEach(id -> TwohWorldRules.remove(f.level.getServer(), id));
                mobLoot.set(original, f.level.getServer());
                reloadGameruleFixture(f.level, false);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void autoGamerulesPublishTypedMetadataAndExcludeTechnicalKeys(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var insomnia = WorldRuleViews.definition(WorldRuleGameRuleIndex.id("doInsomnia"));
            test.assertTrue(insomnia != null && "gamerule.doInsomnia".equals(insomnia.nameKey())
                            && "gamerule.category.spawning".equals(insomnia.groupKey())
                            && "minecraft".equals(insomnia.sourceModId())
                            && insomnia.options().equals(List.of("false", "true"))
                            && insomnia.scopes().equals(List.of(rotp.addons.twoh.net.OverwriteWire.RuleScope.UNIVERSE))
                            && insomnia.baseCost() == 350.0,
                    "WR-AUTO-INSOMNIA: missing or incorrect vanilla boolean definition");
            for (String key : WorldRuleGameRuleIndex.TECHNICAL) {
                test.assertTrue(WorldRuleViews.definition(WorldRuleGameRuleIndex.id(key)) == null,
                        "WR-AUTO-EXCLUDE: technical key was published: " + key);
            }
            test.assertTrue(WorldRuleViews.definition(WorldRuleGameRuleIndex.id("doDaylightCycle")) == null
                            && WorldRuleViews.definition(WorldRuleGameRuleIndex.id("doWeatherCycle")) == null,
                    "WR-AUTO-HARD-EXCLUDE: core-owned cycle rule was published");
            var prior = WorldRuleCatalog.configureAuto(() -> new WorldRuleGameRuleIndex.Settings(
                    Set.of("doInsomnia"), Set.of("spawnRadius", "doWeatherCycle"), Map.of(), Map.of(), Map.of()));
            try {
                WorldRuleCatalog.refresh();
                test.assertTrue(WorldRuleViews.definition(WorldRuleGameRuleIndex.id("doInsomnia")) == null
                                && WorldRuleViews.definition(WorldRuleGameRuleIndex.id("doWeatherCycle")) == null
                                && WorldRuleViews.definition(WorldRuleGameRuleIndex.id("spawnRadius")) != null,
                        "WR-AUTO-CONFIG: exclusion, hard exclusion and administrator allow have wrong priority");
                var request = new Request(WorldRuleGameRuleIndex.id("spawnRadius"), "12", Scope.UNIVERSE,
                        Form.INSCRIBED, 0);
                test.assertTrue(TwohWorldRules.quote(f.owner, request).status() == Code.NO_PERMISSION
                                && TwohWorldRules.quote(f.player(f.level, 2, false, true), request).status() == Code.OK,
                        "WR-AUTO-ADMIN: technical keys must remain administrator-only under ALL");
            } finally {
                WorldRuleCatalog.configureAuto(prior);
                WorldRuleCatalog.refresh();
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void autoIntegerGameruleClampsOnceAndRestoresAcrossDimensions(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var server = f.level.getServer();
            var overworld = server.overworld();
            var playerHere = f.player(overworld, 0, false, true);
            var other = server.getLevel(Level.NETHER);
            test.assertTrue(other != null, "WR-AUTO-INT: fixture requires the Nether");
            var playerThere = f.player(other, 0, false, true);
            var raw = WorldRuleGameRuleIndex.id("playersSleepingPercentage");
            var rule = server.getGameRules().getRule(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE);
            int original = rule.get();
            long zoneId = -1;
            try {
                rule.set(123, server);
                var request = new Request(raw, "999", Scope.UNIVERSE, Form.INSCRIBED, 0);
                long price = TwohWorldRules.quote(playerHere, request).openingSouls();
                var cast = TwohWorldRules.cast(playerHere, request);
                if (cast.zone() != null) zoneId = cast.zone().id();
                test.assertTrue(cast.success() && Integer.valueOf(101).equals(cast.clampedValue())
                                && cast.zone() != null && "101".equals(cast.zone().option()) && rule.get() == 101
                                && TwohSoulEnergy.get(playerHere) == SOULS - price && price > 0,
                        "WR-AUTO-CLAMP: expected one charge and effective value 101");
                test.assertTrue(other.getGameRules().getInt(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE) == 101
                                && TwohWorldRules.cast(playerThere, request).code() == Code.PROTECTED,
                        "WR-AUTO-SHARED: the Nether must see the value and cannot acquire a second lease");
                test.assertTrue(TwohWorldRules.remove(server, zoneId) && rule.get() == 123,
                        "WR-AUTO-ROLLBACK: restore the original value, even outside the accepted interval");
                zoneId = -1;
            } finally {
                if (zoneId >= 0) TwohWorldRules.remove(server, zoneId);
                rule.set(original, server);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesSkyAndPhysicsChangeOnlyTheirOwnScope(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var local = f.level;
            long dayTime = local.getDayTime();
            try {
                var time = f.cast(f.owner, scoped("time_hold", Scope.DIMENSION, Form.HELD));
                local.setDayTime(dayTime + 733);
                TwohWorldRules.onLevelTick(new LevelTickEvent.Post(() -> true, local));
                test.assertTrue(local.getDayTime() == time.fixedTime(),
                        "Sky rule: a maintained time overlay reasserts its captured value");
                test.assertTrue(TwohWorldRules.stop(f.owner, time.id()), "Sky rule: the author can end a hold");
                local.setDayTime(dayTime + 733);
                TwohWorldRules.onLevelTick(new LevelTickEvent.Post(() -> true, local));
                test.assertTrue(local.getDayTime() == dayTime + 733,
                        "Sky rule: ending the hold permits ordinary changes again");

                var growth = f.cast(f.owner, scoped("growth", Scope.DIMENSION, Form.HELD));
                var other = local.getServer().getLevel(Level.NETHER);
                test.assertTrue(LevelTimeRates.rate(LevelTimeRates.Channel.RANDOM_TICKS, local) == 3
                                && LevelTimeRates.rate(LevelTimeRates.Channel.RANDOM_TICKS, other) == 1
                                && LevelTimeRates.rate(LevelTimeRates.Channel.BLOCK_TICKS, local) == 1,
                        "Growth rule: only random ticks in the target dimension accelerate");
                TwohWorldRules.stop(f.owner, growth.id());

                if (other.getLevelData() instanceof WorldRuleDimensionSky derived) {
                    long derivedTime = other.getDayTime();
                    try {
                        derived.twoh$setLocalDayTime(derivedTime + 333);
                        test.assertTrue(other.getDayTime() == derivedTime + 333 && local.getDayTime() == dayTime + 733,
                                "Sky rule: derived server levels can keep local time without changing the overworld");
                    } finally {
                        derived.twoh$setLocalDayTime(derivedTime);
                    }
                } else {
                    test.fail("Sky rule: the derived dimension mixin is required");
                }

                double normal = f.guest.getGravity();
                var gravity = f.cast(f.owner, area("low_gravity", Form.HELD, 16));
                f.guest.baseTick();
                test.assertTrue(f.guest.getGravity() == normal * 0.5, "Gravity rule: a live entity inside falls at half gravity");
                move(f.guest, f.center.east(17));
                f.guest.baseTick();
                test.assertTrue(f.guest.getGravity() == normal, "Gravity rule: leaving the cylinder restores normal gravity");
                TwohWorldRules.stop(f.owner, gravity.id());
            } finally {
                local.setDayTime(dayTime);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesEnvironmentWeatherUsesNativeWetnessAndRealmLifetime(GameTestHelper test) {
        registerExemption();
        try (Fixture f = new Fixture(test)) {
            var exempt = f.player(f.level, 0, false, false);
            exempt.addTag(EXEMPT);
            BlockPos outside = f.center.east(17);
            move(f.guest, outside);
            boolean outsideWet = f.guest.isInWaterOrRain();
            boolean exemptWet = exempt.isInWaterOrRain();
            var data = f.level.getLevelData();
            boolean raining = data.isRaining();
            boolean thundering = data.isThundering();
            for (Weather weather : Weather.values()) {
                move(f.guest, f.center);
                var held = f.cast(f.owner, new Request(id("environment_weather"),
                        weather.name().toLowerCase(java.util.Locale.ROOT), Scope.AREA, Form.HELD, 16));
                boolean wet = weather == Weather.RAIN || weather == Weather.THUNDER;
                test.assertTrue(WorldRuleEnvironment.weather(f.level, f.center, f.guest) == weather
                                && !f.guest.isInWater() && f.guest.isInWaterOrRain() == wet,
                        "A52 weather: native wetness matches " + weather + " for a dry entity inside the cylinder");
                test.assertTrue(WorldRuleEnvironment.weather(f.level, f.center.offset(16, 30, 0), f.guest) == weather
                                && WorldRuleEnvironment.weather(f.level, f.center.offset(12, 0, 12), f.guest) == null,
                        "A52 weather: the X/Z circle includes its full-height edge and excludes the outside diagonal");
                test.assertTrue(WorldRuleEnvironment.weather(f.level, f.center, exempt) == null
                                && exempt.isInWaterOrRain() == exemptWet,
                        "A52 weather: GER keeps the native weather answer");
                move(f.guest, outside);
                test.assertTrue(WorldRuleEnvironment.weather(f.level, outside, f.guest) == null
                                && f.guest.isInWaterOrRain() == outsideWet
                                && data.isRaining() == raining && data.isThundering() == thundering,
                        "A52 weather: the outside entity and the dimension weather state keep their baseline");
                test.assertTrue(TwohWorldRules.stop(f.owner, held.id())
                                && WorldRuleEnvironment.weather(f.level, f.center, f.guest) == null,
                        "A52 weather: stopping the hold immediately removes its overlay");
            }

            UUID session = UUID.randomUUID();
            var access = new TwohWorldRules.RealmAccess() {
                @Override public UUID session(ServerPlayer user) { return user == f.owner ? session : null; }
                @Override public boolean contains(ServerLevel level, BlockPos pos, UUID realm) {
                    return level == f.level && session.equals(realm) && pos.equals(f.center);
                }
            };
            var previous = TwohWorldRules.configureRealms(access);
            try {
                var held = f.cast(f.owner, new Request(id("environment_weather"), "rain", Scope.REALM, Form.HELD, 0));
                var written = f.cast(f.owner, new Request(id("environment_weather"), "snow",
                        Scope.REALM, Form.INSCRIBED, 0));
                test.assertTrue(session.equals(held.realm()) && session.equals(written.realm())
                                && WorldRuleEnvironment.weather(f.level, f.center, f.guest) == Weather.SNOW
                                && WorldRuleEnvironment.weather(f.level, f.center.east(), f.guest) == null,
                        "A52 weather: the newer realm rule wins inside its session and leaves adjacent blocks alone");
                TwohWorldRules.endRealm(f.level.getServer(), session);
                test.assertTrue(!f.has(held.id()) && !f.has(written.id())
                                && WorldRuleEnvironment.weather(f.level, f.center, f.guest) == null
                                && TwohWorldRules.ownRealmInscriptions(f.owner).stream()
                                        .map(WorldRuleZone::id).toList().equals(List.of(written.id())),
                        "A59 weather: realm teardown ends the hold and archives the inscription without applying it");
            } finally {
                TwohWorldRules.configureRealms(previous);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesEnvironmentTimeCapturesLocalTimeWithSunburnExceptions(GameTestHelper test) {
        registerExemption();
        try (Fixture f = new Fixture(test)) {
            var exempt = f.player(f.level, 0, false, false);
            exempt.addTag(EXEMPT);
            var zombie = EntityType.ZOMBIE.create(f.level);
            var stand = environmentOwnerStand(f);
            long original = f.level.getDayTime();
            long captured = 25_337;
            try {
                f.level.setDayTime(captured);
                move(zombie, f.center);
                var times = Map.of("sunrise", 23_500L, "noon", 6_000L, "sunset", 12_500L, "midnight", 18_000L);
                for (var preset : times.entrySet()) {
                    var held = f.cast(f.owner, new Request(id("environment_time"), preset.getKey(),
                            Scope.AREA, Form.HELD, 16));
                    test.assertTrue(preset.getValue().equals(WorldRuleEnvironment.localTime(f.level, f.center, f.owner))
                                    && preset.getValue().equals(WorldRuleEnvironment.localTimeForSunburn(zombie))
                                    && f.level.getDayTime() == captured,
                            "A59_TIME_PRESET: " + preset.getKey() + " uses its exact clock tick without moving the world clock");
                    test.assertTrue(WorldRuleEnvironment.localTimeForSunburn(f.owner) == null
                                    && WorldRuleEnvironment.localTimeForSunburn(stand) == null
                                    && WorldRuleEnvironment.localTime(f.level, f.center, exempt) == null
                                    && WorldRuleEnvironment.localTimeForSunburn(exempt) == null,
                            "A52 time: the author and Stand bypass local sunburn, and GER bypasses local time entirely");
                    test.assertTrue(TwohWorldRules.stop(f.owner, held.id()),
                            "A52 time: the author can stop a preset hold");
                }

                var freeze = f.cast(f.owner, new Request(id("environment_time"), "freeze",
                        Scope.AREA, Form.INSCRIBED, 16));
                f.level.setDayTime(captured + 4_000);
                test.assertTrue(freeze.fixedTime() == captured
                                && Long.valueOf(captured).equals(WorldRuleEnvironment.localTimeForSunburn(zombie))
                                && WorldRuleEnvironment.localTime(f.level, f.center.east(17), f.guest) == null
                                && f.level.getDayTime() == captured + 4_000,
                        "A52 time: freeze preserves the release tick while time advances outside the area");
                TwohWorldRules.remove(f.level.getServer(), freeze.id());

                test.assertTrue(WorldRuleEnvironment.localTimeForSunburn(zombie) == null,
                        "A52 time: removing the last inscription restores the native sunburn input");
            } finally {
                f.level.setDayTime(original);
                zombie.discard();
                stand.discard();
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesEnvironmentTimePrefersLocalScopesOverNewerBroaderRules(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var session = UUID.randomUUID();
            var realmColumn = new WorldRuleEnvironment.Column(f.center, 32);
            var previous = TwohWorldRules.configureRealms(new TwohWorldRules.RealmAccess() {
                @Override public UUID session(ServerPlayer user) { return user == f.owner ? session : null; }
                @Override public boolean contains(ServerLevel level, BlockPos pos, UUID realm) {
                    long dx = (long) pos.getX() - f.center.getX();
                    long dz = (long) pos.getZ() - f.center.getZ();
                    return level == f.level && session.equals(realm) && dx * dx + dz * dz <= 32L * 32L;
                }
                @Override public WorldRuleEnvironment.Column column(ServerLevel level, UUID realm) {
                    return level == f.level && session.equals(realm) ? realmColumn : null;
                }
            });
            try {
                var area = f.cast(f.owner, new Request(id("environment_time"), "sunrise", Scope.AREA, Form.INSCRIBED, 16));
                var realm = f.cast(f.owner, new Request(id("environment_time"), "noon", Scope.REALM, Form.HELD, 0));
                var dimension = f.cast(f.owner, new Request(id("environment_time"), "sunset", Scope.DIMENSION, Form.INSCRIBED, 0));
                var universeOwner = f.player(f.level, 0, false, true);
                var universe = f.cast(universeOwner, new Request(id("environment_time"), "midnight",
                        Scope.UNIVERSE, Form.INSCRIBED, 0));
                var other = otherDimension(f.level);
                TwohWorldRules.endHeld(f.owner);
                test.assertTrue(Long.valueOf(23_500L).equals(WorldRuleEnvironment.localTime(f.level, f.center, null))
                                && Long.valueOf(6_000L).equals(WorldRuleEnvironment.localTime(f.level, f.center.east(17), null))
                                && Long.valueOf(12_500L).equals(WorldRuleEnvironment.localTime(f.level, f.center.east(33), null))
                                && Long.valueOf(18_000L).equals(WorldRuleEnvironment.localTime(other, f.center, null)),
                        "A59_SCOPE_PRIORITY: area, realm, dimension, and universe win from most to least local even when broader rules are newer");

                var decoded = roundTripEnvironment(test, WorldRuleEnvironment.payload(f.guest));
                test.assertTrue(decoded.dimension().equals(f.level.dimension()) && decoded.zones().size() == 4,
                        "A59_SCOPE_WIRE: all scopes arrive with the viewer dimension");
                for (var expected : List.of(area, realm, dimension, universe)) {
                    var zone = decoded.zones().stream().filter(candidate -> candidate.id() == expected.id()).findFirst().orElseThrow();
                    var expectedColumn = switch (expected.scope()) {
                        case AREA -> new WorldRuleEnvironment.Column(f.center, 16);
                        case REALM -> realmColumn;
                        default -> null;
                    };
                    test.assertTrue(zone.type() == WorldRuleEnvironmentPayload.Type.TIME && zone.scope() == expected.scope()
                                    && zone.order() == expected.id() && java.util.Objects.equals(zone.column(), expectedColumn)
                                    && zone.dayTime() == expected.fixedTime() && !zone.frozen(),
                            "A59_SCOPE_WIRE: " + expected.scope() + " retains precedence, bounds, and time after decoding");
                }
            } finally {
                TwohWorldRules.endRealm(f.level.getServer(), session);
                TwohWorldRules.configureRealms(previous);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesHeavenDefaultsToNightAndOwnInscriptionsSurviveSessions(GameTestHelper test) throws IOException {
        try (Fixture f = new Fixture(test)) {
            var heaven = TwohRealmGameTests.heavenLevel(f.level);
            var owner = new TwohMockPlayer(test);
            var neighbor = new TwohMockPlayer(test);
            f.useUnrestrictedProgress(owner);
            f.level.addNewPlayer(owner);
            f.level.addNewPlayer(neighbor);
            PowerClass.STAND.attachGet(owner).setStandInstance(Optional.of(
                    new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            TwohSoulEnergy.set(owner, SOULS);
            var zombie = new DaylightZombie(heaven);
            double normalGravity = zombie.getGravity();
            long worldTime = heaven.getDayTime();
            var priorAccess = TwohWorldRules.configureRealms(TwohWorldRules.realmServiceAccess());
            var priorHooks = TwohRealm.configureWorldRules(TwohWorldRules.realmLifecycleHooks());
            try {
                var first = openHeaven(test, owner, zombie);
                var firstPosition = zombie.blockPosition();
                test.assertTrue(!heaven.dimensionType().hasFixedTime() && heaven.dimensionType().hasSkyLight()
                                && heaven.getDayTime() == 18_000L && !heaven.isDay(),
                        "A59_HEAVEN_BASELINE: the Heaven clock supplies midnight with real skylight");
                assertHeavenNight(test, zombie, "A59_HEAVEN_BASELINE");

                var held = f.cast(owner, new Request(id("environment_time"), "noon", Scope.REALM, Form.HELD, 0));
                test.assertTrue(first.equals(held.realm()) && heavenTime(zombie) == 6_000L && zombie.sunburnTick()
                                && SunWeakness.isSunny(heaven, zombie) && !SunWeakness.isSunny(heaven, owner)
                                && heaven.getDayTime() == worldTime && !heaven.isDay(),
                        "A59_HEAVEN_NATIVE_DAY: a held noon burns an exposed zombie without changing the dimension clock");
                var roof = firstPosition.above(4);
                var roofBaseline = heaven.getBlockState(roof);
                try {
                    heaven.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
                    test.assertTrue(heavenTime(zombie) == 6_000L && !zombie.sunburnTick()
                                    && !SunWeakness.isSunny(heaven, zombie),
                            "A59_HEAVEN_ROOF: an opaque roof blocks the native burn under the same local noon");
                } finally {
                    heaven.setBlockAndUpdate(roof, roofBaseline);
                }
                test.assertTrue(RealmService.back(owner) && TwohWorldRules.ownRealmInscriptions(owner).isEmpty(),
                        "A59_HEAVEN_HELD_END: returning ends the held rule without a personal inscription");
                assertHeavenNight(test, zombie, "A59_HEAVEN_HELD_END");

                var writing = openHeaven(test, owner, zombie);
                test.assertTrue(!first.equals(writing), "A59_HEAVEN_HELD_END: a new arena has its own session ID");
                assertHeavenNight(test, zombie, "A59_HEAVEN_HELD_END");
                var writtenPosition = zombie.blockPosition();
                var day = f.cast(owner, new Request(id("environment_time"), "noon", Scope.REALM, Form.INSCRIBED, 0));
                var weather = f.cast(owner, new Request(id("environment_weather"), "snow", Scope.REALM, Form.INSCRIBED, 0));
                var gravity = f.cast(owner, new Request(id("environment_gravity"), "low", Scope.REALM, Form.INSCRIBED, 0));
                var inscriptionIds = Set.of(day.id(), weather.id(), gravity.id());
                test.assertTrue(heavenTime(zombie) == 6_000L && zombie.sunburnTick()
                                && WorldRuleEnvironment.weather(heaven, writtenPosition, zombie) == Weather.SNOW
                                && zombie.getGravity() == normalGravity * 0.5,
                        "A59_HEAVEN_WRITTEN: the three inscriptions apply in the current owner's arena");
                test.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(neighbor), 45)
                                && TwohRealm.ownSessionId(neighbor).filter(id -> !writing.equals(id)).isPresent(),
                        "A59_HEAVEN_OWNER: a second player opens a concurrent personal arena");
                var neighborPosition = neighbor.blockPosition();
                move(zombie, neighborPosition);
                assertHeavenNight(test, zombie, "A59_HEAVEN_OWNER");
                test.assertTrue(WorldRuleEnvironment.weather(heaven, neighborPosition, zombie) == null
                                && zombie.getGravity() == normalGravity
                                && TwohWorldRules.ownRealmInscriptions(neighbor).isEmpty()
                                && WorldRuleViews.worldPage(neighbor).zones().stream()
                                        .noneMatch(zone -> inscriptionIds.contains(zone.id()))
                                && TwohWorldRules.restoreCast(neighbor, day.id()).code() == Code.NO_PERMISSION,
                        "A59_HEAVEN_OWNER: inscriptions and their restore action stay with the author");
                test.assertTrue(RealmService.back(owner), "A59_HEAVEN_DORMANT: the author's arena closes");
                move(zombie, writtenPosition);
                assertHeavenNight(test, zombie, "A59_HEAVEN_DORMANT");
                var dormantRow = assertHeavenPage(test, owner, day.id(), false);

                var overworld = f.level.getServer().overworld();
                var storage = overworld.getDataStorage();
                String name = TwohWorldRules.UNIVERSE_DATA_NAME;
                var priorData = storage.get(WorldRuleSavedData.FACTORY, name);
                storage.save();
                IOUtilities.waitUntilIOWorkerComplete();
                var directory = overworld.getServer().getWorldPath(LevelResource.ROOT).resolve("data").toFile();
                var loaded = new DimensionDataStorage(directory, DataFixers.getDataFixer(), overworld.registryAccess())
                        .get(WorldRuleSavedData.FACTORY, name);
                test.assertTrue(loaded != null && loaded != priorData,
                        "A59_HEAVEN_DISK: the actual SavedData file reloads into a new store");
                storage.set(name, loaded);
                try {
                    var dormant = TwohWorldRules.ownRealmInscriptions(owner);
                    test.assertTrue(dormant.size() == 3 && dormant.stream().allMatch(zone -> zone.realm() == null
                                    && zone.owner().equals(owner.getUUID()) && inscriptionIds.contains(zone.id()))
                                    && TwohWorldRules.ownRealmInscriptions(neighbor).isEmpty(),
                            "A59_HEAVEN_DISK: all and only the owner's three permanent rules reload without a session ID");
                    var reopened = openHeaven(test, owner, zombie);
                    var newPosition = zombie.blockPosition();
                    test.assertTrue(!reopened.equals(first) && !reopened.equals(writing) && !newPosition.equals(writtenPosition)
                                    && WorldRuleEnvironment.localTime(heaven, writtenPosition, null) == null
                                    && heavenTime(zombie) == 6_000L && zombie.sunburnTick()
                                    && WorldRuleEnvironment.weather(heaven, newPosition, zombie) == Weather.SNOW
                                    && zombie.getGravity() == normalGravity * 0.5,
                            "A59_HEAVEN_REOPEN: disk-loaded rules bind to the new arena and leave the old one at default night");
                    var restore = TwohWorldRules.quoteRestore(owner, day.id());
                    var activeRow = assertHeavenPage(test, owner, day.id(), true);
                    long balance = TwohSoulEnergy.get(owner);
                    test.assertTrue(restore.status() == Code.OK && restore.openingSouls() == 0
                                    && restore.openingSouls() == dormantRow.price() && restore.openingSouls() == activeRow.price(),
                            "A59_HEAVEN_RESTORE: the owner's inscription is quoted alike while it acts and while it waits");
                    test.assertTrue(TwohWorldRules.restoreCast(owner, day.id()).success()
                                    && TwohSoulEnergy.get(owner) == balance - restore.openingSouls()
                                    && TwohWorldRules.ownRealmInscriptions(owner).stream().noneMatch(zone -> zone.id() == day.id()),
                            "A59_HEAVEN_RESTORE: restoring removes the live time rule and its saved inscription");
                    assertHeavenNight(test, zombie, "A59_HEAVEN_RESTORE");
                    test.assertTrue(WorldRuleEnvironment.weather(heaven, newPosition, zombie) == Weather.SNOW
                                    && zombie.getGravity() == normalGravity * 0.5,
                            "A59_HEAVEN_RESTORE: restoring time leaves the active weather and gravity rules in place");
                } finally {
                    RealmService.back(owner);
                    storage.set(name, priorData);
                }
            } finally {
                RealmService.back(neighbor);
                RealmService.back(owner);
                TwohRealm.configureWorldRules(priorHooks);
                TwohWorldRules.configureRealms(priorAccess);
                zombie.discard();
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_time")
    public static void realmTimeSetIsIsolatedAndRebindsOnReopen(GameTestHelper test) throws IOException {
        try (Fixture f = new Fixture(test); RealmTimeFixture realm = new RealmTimeFixture(f)) {
            var session = realm.open(realm.owner);
            var oldPosition = realm.owner.blockPosition();
            realm.open(realm.neighbor);
            realm.assertDefault(realm.neighbor.blockPosition(), "G6_D15_SET_BASELINE");

            var request = new Request(id("time_set"), "noon", Scope.REALM, Form.INSCRIBED, 0);
            var quote = TwohWorldRules.quote(realm.owner, request);
            test.assertTrue(quote.status() == Code.OK && quote.openingSouls() == 15 && quote.soulsPerSecond() == 0,
                    "G6_D15_SET_PRICE: the visible Realm inscription costs 15 souls with no upkeep");
            realm.received.clear();
            var written = f.cast(realm.owner, request);
            test.assertTrue(written.scope() == Scope.REALM && written.form() == Form.INSCRIBED
                            && session.equals(written.realm()) && realm.localTime(oldPosition) == 6_000L
                            && TwohSoulEnergy.get(realm.owner) == SOULS - quote.openingSouls(),
                    "G6_D15_SET_NOON: the paid inscription sets the author's arena to noon");
            realm.assertSentTime(written.id(), 6_000L, false, "G6_D15_SET_WIRE");
            realm.assertDefault(realm.neighbor.blockPosition(), "G6_D15_SET_ISOLATION");

            test.assertTrue(RealmService.back(realm.owner), "G6_D15_SET_CLOSE: close the author's Heaven");
            realm.assertDefault(oldPosition, "G6_D15_SET_CLOSE");
            test.assertTrue(TwohWorldRules.zones(realm.heaven).stream().noneMatch(zone -> zone.id() == written.id())
                            && TwohWorldRules.ownRealmInscriptions(realm.owner).stream()
                                    .anyMatch(zone -> zone.id() == written.id() && zone.realm() == null),
                    "G6_D15_SET_CLOSE: only the owner's dormant inscription remains");

            realm.received.clear();
            var reopened = realm.open(realm.owner);
            var newPosition = realm.owner.blockPosition();
            test.assertTrue(!reopened.equals(session) && !newPosition.equals(oldPosition)
                            && realm.localTime(newPosition) == 6_000L,
                    "G6_D15_SET_REOPEN: only the author gets noon in their new arena");
            realm.assertSentTime(written.id(), 6_000L, false, "G6_D15_SET_REOPEN_WIRE");
            realm.assertDefault(oldPosition, "G6_D15_SET_OLD_ARENA");
            realm.assertDefault(realm.neighbor.blockPosition(), "G6_D15_SET_REOPEN_ISOLATION");

            var restore = TwohWorldRules.quoteRestore(realm.owner, written.id());
            long balance = TwohSoulEnergy.get(realm.owner);
            test.assertTrue(restore.status() == Code.OK && restore.openingSouls() == 0
                            && TwohWorldRules.restoreCast(realm.owner, written.id()).success()
                            && TwohSoulEnergy.get(realm.owner) == balance - restore.openingSouls()
                            && TwohWorldRules.ownRealmInscriptions(realm.owner).isEmpty()
                            && WorldRuleEnvironment.payload(realm.owner).zones().stream()
                                    .noneMatch(zone -> zone.id() == written.id()),
                    "G6_D15_SET_RESTORE: restoring clears the saved inscription and its live time row");
            realm.assertDefault(newPosition, "G6_D15_SET_RESTORE");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_time")
    public static void realmTimeHoldCapturesLocalTimeAndBillsUntilStopped(GameTestHelper test) throws IOException {
        try (Fixture f = new Fixture(test); RealmTimeFixture realm = new RealmTimeFixture(f)) {
            var session = realm.open(realm.owner);
            var position = realm.owner.blockPosition();
            realm.open(realm.neighbor);
            long oldClock = realm.heaven.getDayTime();
            var seed = f.cast(realm.owner, new Request(id("environment_time"), "noon", Scope.REALM, Form.HELD, 0));
            test.assertTrue(realm.localTime(position) == 6_000L && oldClock != 6_000L,
                    "G6_D15_HOLD_SEED: Heaven noon differs from the underlying dimension clock");

            var request = scoped("time_hold", Scope.REALM, Form.HELD);
            var defaultQuote = TwohWorldRules.quote(realm.owner, request);
            test.assertTrue(defaultQuote.status() == Code.OK && defaultQuote.openingSouls() == 16
                            && Math.abs(defaultQuote.soulsPerSecond() - 16.0 / 600) < 1.0e-9,
                    "G6_D15_HOLD_PRICE: the visible Realm hold quotes 16 souls up front plus 16/600 soul per second");
            // Apply the real billing tick once at a rate large enough to debit a whole soul.
            TwohWorldRules.configureSettings(() -> new Settings(true, true, true,
                    Policy.ALL, Policy.ALL, Policy.ALL, 128, 3, 32, 8, Set.of(), Policy.ALL, 0.1, 600));
            var quote = TwohWorldRules.quote(realm.owner, request);
            test.assertTrue(quote.status() == Code.OK && quote.openingSouls() == 9_600
                            && Math.abs(quote.soulsPerSecond() - 16.0) < 1.0e-9,
                    "G6_D15_HOLD_SCALED_PRICE: the billing fixture charges 9,600 up front and 16 per second");
            long balance = TwohSoulEnergy.get(realm.owner);
            realm.received.clear();
            var held = f.cast(realm.owner, request);
            test.assertTrue(held.form() == Form.HELD && session.equals(held.realm())
                            && TwohSoulEnergy.get(realm.owner) == balance - quote.openingSouls()
                            && TwohWorldRules.stop(realm.owner, seed.id()) && realm.localTime(position) == 6_000L,
                    "G6_D15_HOLD_CAPTURE: removing the noon source leaves the captured local time frozen");
            realm.assertSentTime(held.id(), 6_000L, true, "G6_D15_HOLD_WIRE");

            var clock = f.level.getServer().getWorldData().overworldData();
            long beforeTick = clock.getGameTime();
            long afterOpening = TwohSoulEnergy.get(realm.owner);
            try {
                clock.setGameTime(beforeTick + 20);
                TwohWorldRules.tick(f.level.getServer());
                TwohWorldRules.onLevelTick(new LevelTickEvent.Post(() -> true, realm.heaven));
                test.assertTrue(realm.localTime(position) == 6_000L && realm.heaven.getDayTime() == oldClock
                                && TwohSoulEnergy.get(realm.owner) == afterOpening - 16,
                        "G6_D15_HOLD_BILL: the real upkeep tick charges once and does not rewrite Heaven's clock");
            } finally {
                clock.setGameTime(beforeTick);
            }
            realm.assertDefault(realm.neighbor.blockPosition(), "G6_D15_HOLD_ISOLATION");

            realm.received.clear();
            test.assertTrue(TwohWorldRules.stop(realm.owner, held.id()),
                    "G6_D15_HOLD_STOP: the author can end the paid hold");
            test.assertTrue(!realm.received.isEmpty() && realm.received.getLast().zones().stream()
                            .noneMatch(zone -> zone.id() == held.id()),
                    "G6_D15_HOLD_STOP_WIRE: the removal sync clears the held time row");
            realm.assertDefault(position, "G6_D15_HOLD_STOP");

            var defaultHold = f.cast(realm.owner, request);
            test.assertTrue(Long.valueOf(18_000L).equals(WorldRuleEnvironment.localTime(realm.heaven, position, null)),
                    "G6_D15_HOLD_DEFAULT: without a time rule the hold captures Heaven's default midnight");
            test.assertTrue(RealmService.back(realm.owner) && TwohWorldRules.zones(realm.heaven).stream()
                            .noneMatch(zone -> zone.id() == defaultHold.id())
                            && TwohWorldRules.ownRealmInscriptions(realm.owner).isEmpty(),
                    "G6_D15_HOLD_CLOSE: closing the arena clears the hold without saving an inscription");
            realm.assertDefault(position, "G6_D15_HOLD_CLOSE");
            realm.assertDefault(realm.neighbor.blockPosition(), "G6_D15_HOLD_CLOSE_ISOLATION");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_time")
    public static void realmSkylightUsesOwnClockWithoutEnablingVoidMonsterSpawns(GameTestHelper test) throws IOException {
        try (Fixture f = new Fixture(test); RealmTimeFixture realm = new RealmTimeFixture(f)) {
            realm.open(realm.owner);
            var heaven = realm.heaven;
            var type = heaven.dimensionType();
            var position = realm.owner.blockPosition();
            var skyProbe = position.above(32);
            test.assertTrue(type.hasSkyLight() && !type.hasFixedTime() && type.ambientLight() == 0.18F,
                    "G6_D15_SKYLIGHT_TYPE: Heaven uses real skylight and keeps its ambient light");
            realm.assertDefault(position, "G6_D15_SKYLIGHT_DEFAULT");
            test.assertTrue(heaven.getDayTime() == 18_000L && !heaven.isDay(),
                    "G6_D15_SKYLIGHT_MIDNIGHT: the Heaven server clock starts at midnight");
            test.assertTrue(heaven.getBiome(skyProbe).value().getMobSettings().getMobs(MobCategory.MONSTER).isEmpty(),
                    "G6_D15_SKYLIGHT_SPAWNS: the void biome still has no natural monster spawns");
            test.assertTrue(heaven.getBrightness(LightLayer.SKY, skyProbe) == 15,
                    "G6_D15_SKYLIGHT_CHANNEL: the open sky provides real skylight");
            int nightDarken = WorldRuleDaylightHooks.skyDarken(heaven, heaven.getDayTime(), null);
            int night = heaven.getMaxLocalRawBrightness(skyProbe, nightDarken);

            f.cast(realm.owner, new Request(id("time_set"), "noon", Scope.REALM, Form.INSCRIBED, 0));
            long localTime = realm.localTime(skyProbe);
            int dayDarken = WorldRuleDaylightHooks.skyDarken(heaven, localTime, null);
            int day = heaven.getMaxLocalRawBrightness(skyProbe, dayDarken);
            test.assertTrue(localTime == 6_000L && day > night && heaven.getDayTime() == 18_000L,
                    "G6_D15_SKYLIGHT_NOON: the arena warms its skylight while the rest of Heaven stays at midnight");
        }
        test.succeed();
    }

    private static final class RealmTimeFixture implements AutoCloseable {
        private final Fixture fixture;
        private final ServerLevel heaven;
        private final ServerLevel overworld;
        private final NativePlayer owner;
        private final NativePlayer neighbor;
        private final List<WorldRuleEnvironmentPayload> received = new ArrayList<>();
        private final Supplier<Settings> priorSettings;
        private final TwohWorldRules.RealmAccess priorAccess;
        private final TwohRealm.WorldRuleHooks priorHooks;
        private final long priorDayTime;

        private RealmTimeFixture(Fixture fixture) throws IOException {
            this.fixture = fixture;
            heaven = TwohRealmGameTests.heavenLevel(fixture.level);
            overworld = fixture.level.getServer().overworld();
            owner = new NativePlayer(fixture.level, realmTimeProfile(), packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket message
                        && message.payload() instanceof WorldRuleEnvironmentPayload environment) {
                    received.add(environment);
                }
            });
            var connection = owner.connection.getConnection();
            NetworkRegistry.configureMockConnection(connection);
            NetworkRegistry.onMinecraftRegister(connection, Set.of(WorldRuleEnvironmentPayload.TYPE.id()));
            fixture.test.assertTrue(owner.connection.hasChannel(WorldRuleEnvironmentPayload.TYPE),
                    "G6_D15_FIXTURE_WIRE: the mock player requires the real world_environment channel");
            neighbor = new NativePlayer(fixture.level, realmTimeProfile());
            move(owner, fixture.center);
            move(neighbor, fixture.center);
            fixture.useUnrestrictedProgress(owner);
            fixture.level.addNewPlayer(owner);
            fixture.level.addNewPlayer(neighbor);
            TwohTestIsolation.of(fixture.test).guard(owner, neighbor);
            PowerClass.STAND.attachGet(owner).setStandInstance(Optional.of(
                    new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            TwohSoulEnergy.set(owner, SOULS);
            priorSettings = TwohWorldRules.configureSettings(() -> Settings.DEFAULT);
            priorAccess = TwohWorldRules.configureRealms(TwohWorldRules.realmServiceAccess());
            priorHooks = TwohRealm.configureWorldRules(TwohWorldRules.realmLifecycleHooks());
            priorDayTime = overworld.getDayTime();
            overworld.setDayTime(2_345L);
        }

        private static GameProfile realmTimeProfile() {
            UUID id = UUID.randomUUID();
            return new GameProfile(id, "RealmTime" + id.toString().substring(0, 7));
        }

        private UUID open(ServerPlayer player) {
            fixture.test.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 45) && player.level() == heaven,
                    "G6_D15_FIXTURE_OPEN: the real realm service opens a personal Heaven");
            return TwohRealm.ownSessionId(player).orElseThrow();
        }

        private long localTime(BlockPos position) {
            return java.util.Objects.requireNonNullElse(WorldRuleEnvironment.localTime(heaven, position, null),
                    heaven.dimensionType().fixedTime().orElse(heaven.getDayTime()));
        }

        private void assertDefault(BlockPos position, String phase) {
            fixture.test.assertTrue(WorldRuleEnvironment.localTime(heaven, position, null) == null
                            && localTime(position) == 18_000L && overworld.getDayTime() == 2_345L
                            && WorldRuleEnvironment.localTime(overworld, fixture.center, null) == null,
                    phase + ": only Heaven's default midnight applies here and the Overworld clock is unchanged");
        }

        private void assertSentTime(long id, long time, boolean frozen, String phase) {
            fixture.test.assertTrue(!received.isEmpty(), phase + ": send a world_environment snapshot to the author");
            var decoded = roundTripEnvironment(fixture.test, received.getLast());
            fixture.test.assertTrue(decoded.dimension().equals(heaven.dimension()) && decoded.zones().stream()
                            .anyMatch(zone -> zone.id() == id && zone.type() == WorldRuleEnvironmentPayload.Type.TIME
                                    && zone.scope() == Scope.REALM && zone.dayTime() == time && zone.frozen() == frozen
                                    && zone.column() != null && !insideColumn(zone.column(), neighbor.blockPosition())
                                    && insideColumn(zone.column(), owner.blockPosition())),
                    phase + ": the TIME/REALM row carries the expected clock and covers only the author's arena");
        }

        private static boolean insideColumn(WorldRuleEnvironment.Column column, BlockPos position) {
            double dx = position.getX() + 0.5 - column.cx();
            double dz = position.getZ() + 0.5 - column.cz();
            return dx * dx + dz * dz <= column.radius() * column.radius();
        }

        @Override
        public void close() {
            try {
                RealmService.back(neighbor);
                RealmService.back(owner);
            } finally {
                TwohRealm.configureWorldRules(priorHooks);
                TwohWorldRules.configureRealms(priorAccess);
                TwohWorldRules.configureSettings(priorSettings);
                overworld.setDayTime(priorDayTime);
                owner.close();
                neighbor.close();
            }
        }
    }

    private static UUID openHeaven(GameTestHelper test, ServerPlayer owner, DaylightZombie zombie) {
        test.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(owner), 45) && owner.level() == zombie.level(),
                "A59_HEAVEN_OPEN: the real realm service moves the owner into the registered dimension");
        move(zombie, owner.blockPosition());
        return TwohRealm.ownSessionId(owner).orElseThrow();
    }

    private static WorldRuleViews.ZoneRestore assertHeavenPage(GameTestHelper test, ServerPlayer owner,
            long id, boolean active) {
        var page = WorldRuleViews.worldPage(owner);
        var restores = page.restores().stream().filter(row -> row.zoneId() == id).toList();
        test.assertTrue(page.ownRules() == 3 && page.zones().stream().filter(row -> row.id() == id).count() == 1
                        && restores.size() == 1 && restores.getFirst().active() == active
                        && restores.getFirst().price() == 0 && restores.getFirst().status() == Code.OK,
                "A59_HEAVEN_PAGE: the personal inscription has one correctly marked restore row and counts once");
        return restores.getFirst();
    }

    private static long heavenTime(DaylightZombie zombie) {
        var level = (ServerLevel) zombie.level();
        return java.util.Objects.requireNonNullElse(WorldRuleEnvironment.localTime(level, zombie.blockPosition(), zombie),
                level.dimensionType().fixedTime().orElse(level.getDayTime()));
    }

    private static void assertHeavenNight(GameTestHelper test, DaylightZombie zombie, String label) {
        test.assertTrue(heavenTime(zombie) == 18_000L && !zombie.sunburnTick(),
                label + ": the zombie is under Heaven's native midnight and does not sunburn");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void smallerWorldRuleScopesNeverCostMoreThanWiderOnes(GameTestHelper test) {
        int compared = 0;
        for (var rule : WorldRuleCatalog.definitions()) {
            if (!rule.scopes().contains(Scope.AREA)) continue;
            for (String option : rule.options().isEmpty() ? List.of("") : rule.options()) {
                for (Form form : rule.forms()) {
                    for (Scope wide : List.of(Scope.DIMENSION, Scope.UNIVERSE)) {
                        if (!rule.scopes().contains(wide)) continue;
                        var ceiling = TwohWorldRules.price(rule, new Request(rule.id(), option, wide, form, 0), 3,
                                Settings.DEFAULT);
                        for (int radius : new int[] {16, 32, 64, 128}) {
                            var area = TwohWorldRules.price(rule, new Request(rule.id(), option, Scope.AREA, form, radius),
                                    3, Settings.DEFAULT);
                            test.assertTrue(area.openingSouls() <= ceiling.openingSouls()
                                            && area.soulsPerSecond() <= ceiling.soulsPerSecond(),
                                    rule.id() + "/" + option + " " + form + " in " + radius + " blocks costs " + area
                                            + ", more than " + wide + " at " + ceiling);
                            compared++;
                        }
                    }
                }
            }
        }
        test.assertTrue(compared >= 100, "Only " + compared + " scope prices were compared");
        assertInscribedArea(test, "environment_weather", "rain", 32, 1_200);
        assertInscribedArea(test, "environment_weather", "rain", 64, 4_800);
        assertInscribedArea(test, "environment_time", "noon", 128, 25_600);
        assertInscribedArea(test, "no_pvp", "", 128, 64_000);
        // A data pack can still price the whole dimension below its areas.
        test.assertValueEqual(WorldRulePreview.quote(120, 8, WorldRuleDefinition.Handler.ENV_WEATHER, "rain", Scope.AREA,
                Form.INSCRIBED, 64, false, 3, 0.1, 1).openingSouls(), 3_200L, "An area under a cheaper dimension");
        test.succeed();
    }

    private static void assertInscribedArea(GameTestHelper test, String rule, String option, int radius, long souls) {
        var definition = WorldRuleCatalog.get(id(rule));
        test.assertValueEqual(TwohWorldRules.price(definition, new Request(definition.id(), option, Scope.AREA,
                Form.INSCRIBED, radius), 3, Settings.DEFAULT).openingSouls(), souls, rule + " in " + radius + " blocks");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesEnvironmentGravityPricesProgressionAndNativeGravity(GameTestHelper test) {
        registerExemption();
        try (Fixture f = new Fixture(test)) {
            var weather = "environment_weather";
            var time = "environment_time";
            var gravity = "environment_gravity";
            for (String key : List.of(weather, time, gravity)) {
                var rule = WorldRuleCatalog.get(id(key));
                test.assertTrue(rule != null && rule.scopes().equals(Set.of(Scope.AREA, Scope.REALM,
                                Scope.DIMENSION, Scope.UNIVERSE)) && rule.forms().equals(Set.of(Form.HELD, Form.INSCRIBED)),
                        "A52 catalog: " + key + " supports both forms in all four environment scopes");
            }
            assertEnvironmentPrice(test, weather, "rain", Scope.AREA, Form.INSCRIBED, 300, 0);
            assertEnvironmentPrice(test, time, "noon", Scope.AREA, Form.INSCRIBED, 400, 0);
            assertEnvironmentPrice(test, gravity, "heavy_1_5", Scope.AREA, Form.INSCRIBED, 625, 0);
            assertEnvironmentPrice(test, gravity, "heavy_2", Scope.AREA, Form.INSCRIBED, 938, 0);
            assertEnvironmentPrice(test, gravity, "zero", Scope.AREA, Form.INSCRIBED, 938, 0);
            assertEnvironmentPrice(test, gravity, "heavy_4", Scope.REALM, Form.HELD, 38, 0);
            assertEnvironmentPrice(test, weather, "snow", Scope.DIMENSION, Form.INSCRIBED, 48_000, 0);
            assertEnvironmentPrice(test, time, "freeze", Scope.DIMENSION, Form.INSCRIBED, 64_000, 0);
            assertEnvironmentPrice(test, gravity, "heavy_4", Scope.DIMENSION, Form.INSCRIBED, 100_000, 0);
            assertEnvironmentPrice(test, gravity, "zero", Scope.UNIVERSE, Form.HELD, 3_000, 25);

            var initial = new Limits(rule -> true, Set.of(Form.HELD), Set.of(Scope.AREA), 16, 2, 0.5, 2);
            var advanced = new Limits(rule -> true, Set.of(Form.HELD, Form.INSCRIBED), Set.of(Scope.AREA), 64, 2, 0, 4);
            var progress = new AtomicReference<>(initial);
            var exempt = f.player(f.level, 0, false, false);
            exempt.addTag(EXEMPT);
            var stand = environmentOwnerStand(f);
            var nativeProbes = List.<Entity>of(EntityType.PIG.create(f.level), new Arrow(EntityType.ARROW, f.level),
                    new ItemEntity(f.level, 0, 0, 0, new ItemStack(Items.STICK)),
                    new FallingBlockEntity(EntityType.FALLING_BLOCK, f.level));
            var previous = TwohWorldRules.configureLimits(user -> user == f.owner ? progress.get() : Limits.UNRESTRICTED);
            try {
                var low = new Request(id(gravity), "low", Scope.AREA, Form.HELD, 16);
                var zero = new Request(id(gravity), "zero", Scope.AREA, Form.HELD, 16);
                var heavyTwo = new Request(id(gravity), "heavy_2", Scope.AREA, Form.HELD, 16);
                var heavyThree = new Request(id(gravity), "heavy_3", Scope.AREA, Form.HELD, 16);
                test.assertTrue(TwohWorldRules.quote(f.owner, low).status() == Code.OK
                                && TwohWorldRules.quote(f.owner, heavyTwo).status() == Code.OK
                                && TwohWorldRules.quote(f.owner, zero).status() == Code.LIMIT_REACHED
                                && TwohWorldRules.quote(f.owner, heavyThree).status() == Code.LIMIT_REACHED
                                && TwohWorldRules.quote(f.owner, new Request(id(gravity), "low", Scope.AREA,
                                        Form.HELD, 32)).status() == Code.LIMIT_REACHED
                                && TwohSoulEnergy.get(f.owner) == SOULS,
                        "A52 gravity: early limits allow x0.5 through x2 at radius 16 and quote for free");
                var restricted = TwohWorldRules.cast(f.owner, zero);
                if (restricted.zone() != null) f.zones.add(restricted.zone().id());
                test.assertTrue(restricted.code() == Code.LIMIT_REACHED && restricted.zone() == null
                                && TwohSoulEnergy.get(f.owner) == SOULS,
                        "A52 gravity: casting outside the progression bounds creates no zone and collects no souls");
                progress.set(advanced);
                test.assertTrue(TwohWorldRules.quote(f.owner, new Request(id(gravity), "heavy_4", Scope.AREA,
                                Form.INSCRIBED, 64)).status() == Code.OK
                                && TwohWorldRules.quote(f.owner, zero).status() == Code.OK
                                && TwohWorldRules.quote(f.owner, new Request(id(gravity), "low", Scope.AREA,
                                        Form.HELD, 128)).status() == Code.WRONG_TARGET,
                        "A52 gravity: expanded limits allow zero through x4 and inscriptions up to radius 64");

                var strong = new Request(id(gravity), "heavy_2", Scope.AREA, Form.INSCRIBED, 16);
                TwohSoulEnergy.set(f.owner, 937);
                var refused = TwohWorldRules.cast(f.owner, strong);
                if (refused.zone() != null) f.zones.add(refused.zone().id());
                test.assertTrue(refused.failure() == Failure.NO_SOULS && refused.zone() == null
                                && TwohSoulEnergy.get(f.owner) == 937
                                && WorldRuleEnvironment.gravityMultiplier(f.guest) == 1,
                        "A52 gravity: insufficient opening souls leave the balance and native gravity intact");

                nativeProbes.forEach(entity -> entity.setPos(f.center.getCenter()));
                var baseGravity = nativeProbes.stream().mapToDouble(Entity::getGravity).toArray();
                double playerGravity = f.guest.getGravity();
                TwohSoulEnergy.set(f.owner, 938);
                var inscribed = f.cast(f.owner, strong);
                test.assertTrue(inscribed.soulsPaid() == 938 && TwohSoulEnergy.get(f.owner) == 0,
                        "A52 gravity: a successful x2 inscription charges its exact opening price once");
                assertNativeEnvironmentGravity(test, nativeProbes, baseGravity, 2);
                test.assertTrue(playerGravity > 0 && Math.abs(f.guest.getGravity() - playerGravity * 2) < 1e-9
                                && WorldRuleEnvironment.gravityMultiplier(f.owner) == 1
                                && WorldRuleEnvironment.gravityMultiplier(stand) == 1
                                && WorldRuleEnvironment.gravityMultiplier(exempt) == 1,
                        "A52 gravity: x2 reaches the guest while the author, their Stand and GER bypass it");
                move(f.guest, f.center.east(17));
                nativeProbes.forEach(entity -> entity.setPos(f.center.east(17).getCenter()));
                assertNativeEnvironmentGravity(test, nativeProbes, baseGravity, 1);
                test.assertTrue(Math.abs(f.guest.getGravity() - playerGravity) < 1e-9,
                        "A52 gravity: leaving the radius restores the guest's native gravity");
                move(f.guest, f.center);
                nativeProbes.forEach(entity -> entity.setPos(f.center.getCenter()));

                TwohWorldRules.remove(f.level.getServer(), inscribed.id());
                TwohSoulEnergy.set(f.owner, SOULS);
                var heldZero = f.cast(f.owner, zero);
                assertNativeEnvironmentGravity(test, nativeProbes, baseGravity, 0);
                test.assertTrue(WorldRuleEnvironment.gravityMultiplier(f.owner) == 1
                                && WorldRuleEnvironment.gravityMultiplier(stand) == 1
                                && WorldRuleEnvironment.gravityMultiplier(exempt) == 1,
                        "A52 gravity: zero gravity also exempts the author, their Stand and GER");
                test.assertTrue(TwohWorldRules.stop(f.owner, heldZero.id()),
                        "A52 gravity: the zero-gravity hold can end");
                assertNativeEnvironmentGravity(test, nativeProbes, baseGravity, 1);

                f.cast(f.owner, low);
                assertNativeEnvironmentGravity(test, nativeProbes, baseGravity, 0.5);
                test.assertTrue(WorldRuleEnvironment.gravityMultiplier(f.owner) == 0.5
                                && WorldRuleEnvironment.gravityMultiplier(stand) == 0.5
                                && WorldRuleEnvironment.gravityMultiplier(exempt) == 1,
                        "A52 gravity: the beneficial low setting also reaches the author and their Stand");
            } finally {
                TwohWorldRules.configureLimits(previous);
                nativeProbes.forEach(Entity::discard);
                stand.discard();
            }
        }
        test.succeed();
    }

    private static StandEntity environmentOwnerStand(Fixture f) {
        var entity = TheWorldOverHeavenAddon.TWOH.get().getEntityType().create(f.level);
        if (!(entity instanceof StandEntity stand)) throw new IllegalStateException("Expected a TWOH Stand fixture");
        stand.setUserAndPower(f.owner, PowerClass.STAND.attachGet(f.owner));
        move(stand, f.center);
        return stand;
    }

    private static void assertEnvironmentPrice(GameTestHelper test, String key, String option, Scope scope,
            Form form, long opening, double perSecond) {
        var request = new Request(id(key), option, scope, form, scope == Scope.AREA ? 16 : 0);
        var rule = WorldRuleCatalog.get(request.rule());
        var quote = TwohWorldRules.price(rule, request, 3, Settings.DEFAULT);
        test.assertTrue(quote.openingSouls() == opening && Math.abs(quote.soulsPerSecond() - perSecond) < 1e-9,
                "A52 pricing: " + key + "/" + option + " " + scope + " " + form
                        + " expects " + opening + " opening and " + perSecond + "/s, got " + quote);
        var preview = WorldRulePreview.quote(rule.baseCost(), rule.globalBaseCost(), rule.handler(), option, scope,
                form, request.radius(), false, 3, Settings.DEFAULT.realmCostFactor(), Settings.DEFAULT.costMultiplier());
        test.assertTrue(preview.openingSouls() == opening && Math.abs(preview.soulsPerSecond() - perSecond) < 1e-9
                        && preview.soulsPerSecond() == quote.soulsPerSecond(),
                "A59_WORLD_PAGE_PRICE: the wire definition prices the same " + key + "/" + option + " " + scope + " " + form);
    }

    private static void assertNativeEnvironmentGravity(GameTestHelper test, List<Entity> entities,
            double[] baseGravity, double factor) {
        for (int i = 0; i < entities.size(); i++) {
            var entity = entities.get(i);
            test.assertTrue(baseGravity[i] > 0 && Math.abs(entity.getGravity() - baseGravity[i] * factor) < 1e-9,
                    "A52 gravity: native " + entity.getType() + " uses multiplier x" + factor);
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesEnvironmentGravityScalesActualFallDamageOnce(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            var request = new Request(id("environment_gravity"), "low", Scope.AREA, Form.HELD, 16);
            var low = f.cast(f.owner, request);
            test.assertTrue(pigFallLoss(f.level, f.center) == 2 && pigFallLoss(f.level, f.center.east(17)) == 4,
                    "A52 fall: the low-gravity cylinder halves native fall damage only inside");
            TwohWorldRules.stop(f.owner, low.id());
            var heavy = f.cast(f.owner, new Request(request.rule(), "heavy_2", Scope.AREA, Form.HELD, 16));
            test.assertTrue(pigFallLoss(f.level, f.center) == 8,
                    "A52 fall: strong gravity doubles the final damage once");
            TwohWorldRules.stop(f.owner, heavy.id());
            f.cast(f.owner, new Request(request.rule(), "zero", Scope.AREA, Form.HELD, 16));
            test.assertTrue(pigFallLoss(f.level, f.center) == 0,
                    "A52 fall: zero gravity prevents native landing damage");
        }
        test.succeed();
    }

    private static float pigFallLoss(ServerLevel level, BlockPos position) {
        var pig = java.util.Objects.requireNonNull(EntityType.PIG.create(level));
        try {
            pig.setPos(position.getX() + 0.5, position.getY(), position.getZ() + 0.5);
            float before = pig.getHealth();
            pig.causeFallDamage(7, 1, level.damageSources().fall());
            return before - pig.getHealth();
        } finally {
            pig.discard();
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesEnvironmentPacketRoundTripsWithViewerExemptions(GameTestHelper test) {
        registerExemption();
        try (Fixture f = new Fixture(test)) {
            f.cast(f.owner, new Request(id("environment_weather"), "snow", Scope.AREA, Form.INSCRIBED, 16));
            var freeze = f.cast(f.owner, new Request(id("environment_time"), "freeze", Scope.DIMENSION, Form.HELD, 0));
            f.cast(f.owner, new Request(id("environment_gravity"), "zero", Scope.AREA, Form.HELD, 16));
            var guest = WorldRuleEnvironment.payload(f.guest);
            test.assertTrue(guest.zones().size() == 3, "A52 wire: all three environment channels reach an ordinary viewer");
            var owner = WorldRuleEnvironment.payload(f.owner);
            test.assertTrue(owner.zones().stream().anyMatch(zone -> zone.type() == WorldRuleEnvironmentPayload.Type.GRAVITY
                    && !zone.gravityAppliesToViewer()), "A52 wire: the author sees the zone and receives gravity exemption");
            var exempt = f.player(f.level, 0, false, false);
            exempt.addTag(EXEMPT);
            test.assertTrue(WorldRuleEnvironment.payload(exempt).zones().isEmpty(),
                    "A52 wire: a GER viewer receives no environment overlays");
            var decoded = roundTripEnvironment(test, guest);
            test.assertTrue(decoded.dimension().equals(f.level.dimension()) && decoded.zones().stream()
                            .anyMatch(zone -> zone.type() == WorldRuleEnvironmentPayload.Type.TIME && zone.frozen()
                                    && zone.scope() == Scope.DIMENSION && zone.dayTime() == freeze.fixedTime()),
                    "A59_SCOPE_WIRE: a frozen time carries its exact capture tick and frozen flag");
        }
        test.succeed();
    }

    private static WorldRuleEnvironmentPayload roundTripEnvironment(GameTestHelper test, WorldRuleEnvironmentPayload payload) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            WorldRuleEnvironmentPayload.STREAM_CODEC.encode(buffer, payload);
            var decoded = WorldRuleEnvironmentPayload.STREAM_CODEC.decode(buffer);
            test.assertTrue(payload.equals(decoded) && !buffer.isReadable(),
                    "A59_SCOPE_WIRE: environment fields round-trip without trailing bytes");
            return decoded;
        } finally {
            buffer.release();
        }
    }

    private static void reloadGameruleFixture(ServerLevel level, boolean install) {
        ResourceManager base = level.getServer().getResourceManager();
        ResourceLocation file = id("rotp_twoh/world_rules/gametest_gamerule.json");
        ResourceManager manager = install ? new ResourceManager() {
            @Override public Set<String> getNamespaces() { return base.getNamespaces(); }
            @Override public Optional<Resource> getResource(ResourceLocation key) { return base.getResource(key); }
            @Override public List<Resource> getResourceStack(ResourceLocation key) { return base.getResourceStack(key); }
            @Override public Stream<PackResources> listPacks() { return base.listPacks(); }

            @Override
            public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
                return base.listResources(path, filter);
            }

            @Override
            public Map<ResourceLocation, List<Resource>> listResourceStacks(String path,
                    Predicate<ResourceLocation> filter) {
                var resources = new HashMap<>(base.listResourceStacks(path, filter));
                if (file.getPath().startsWith(path + "/") && filter.test(file)) {
                    String json = """
                            {"group":"admin","handler":"gamerule","params":{"key":"doMobLoot","value":false},
                            "base_cost":10,"scopes":["server"],"forms":["inscribed"],"wave":3}
                            """;
                    PackResources pack = base.getResource(id("rotp_twoh/world_rules/no_pvp.json")).orElseThrow().source();
                    resources.put(file, List.of(new Resource(pack,
                            () -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)))));
                }
                return resources;
            }
        } : base;
        var barrier = new PreparableReloadListener.PreparationBarrier() {
            @Override public <T> CompletableFuture<T> wait(T prepared) {
                return CompletableFuture.completedFuture(prepared);
            }
        };
        new WorldRuleCatalog().reload(barrier, manager, InactiveProfiler.INSTANCE, InactiveProfiler.INSTANCE,
                Runnable::run, Runnable::run).join();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldRulesKeepExactDeathInventoryAndExperienceAcrossRespawn(GameTestHelper test) {
        try (Fixture f = new Fixture(test);
                var victim = new NativePlayer(f.level, f.owner.getGameProfile());
                var respawned = new NativePlayer(f.level, victim.getGameProfile())) {
            var vanillaKeep = f.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean original = vanillaKeep.get();
            try {
                vanillaKeep.set(false, f.level.getServer());
                var zone = f.cast(f.owner, area("keep_inventory", Form.INSCRIBED, 16));
                move(victim, f.center);
                var backpack = new ItemStack(Items.DIAMOND, 3);
                var offhand = new ItemStack(Items.SHIELD);
                offhand.setDamageValue(17);
                victim.getInventory().setItem(17, backpack.copy());
                victim.getInventory().setItem(40, offhand.copy());
                victim.experienceLevel = 5;
                victim.totalExperience = 77;
                victim.experienceProgress = 0.5F;
                var dropArea = new AABB(f.center).inflate(2);
                int itemEntities = f.level.getEntitiesOfClass(ItemEntity.class, dropArea).size();
                int experienceOrbs = f.level.getEntitiesOfClass(ExperienceOrb.class, dropArea).size();
                victim.die(f.level.damageSources().genericKill());
                test.assertTrue(TwohWorldRuleHooks.retainsDeathInventory(victim)
                                && ItemStack.matches(victim.getInventory().getItem(17), backpack)
                                && ItemStack.matches(victim.getInventory().getItem(40), offhand)
                                && f.level.getEntitiesOfClass(ItemEntity.class, dropArea).size() == itemEntities
                                && f.level.getEntitiesOfClass(ExperienceOrb.class, dropArea).size() == experienceOrbs,
                        "O24: death in the owner's zone retains exact slots without spawning duplicate items or XP");
                TwohWorldRules.remove(f.level.getServer(), zone.id());
                move(respawned, f.center.east(17));
                respawned.restoreFrom(victim, false);
                test.assertTrue(ItemStack.matches(respawned.getInventory().getItem(17), backpack)
                                && ItemStack.matches(respawned.getInventory().getItem(40), offhand)
                                && respawned.experienceLevel == 5 && respawned.totalExperience == 77
                                && respawned.experienceProgress == 0.5F && !vanillaKeep.get(),
                        "O24: respawn outside the zone restores inventory and all experience fields from the death record");
            } finally {
                vanillaKeep.set(original, f.level.getServer());
            }
        }
        test.succeed();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("rotp_twoh", path);
    }

    private static Request area(String rule, Form form, int radius) {
        return new Request(id(rule), "", Scope.AREA, form, radius);
    }

    private static Request scoped(String rule, Scope scope, Form form) {
        return new Request(id(rule), "", scope, form, 0);
    }

    private static WorldRuleDefinition withBaseCost(WorldRuleDefinition rule, double baseCost) {
        return new WorldRuleDefinition(rule.id(), rule.enabled(), rule.group(), rule.handler(), rule.denial(),
                rule.damageTag(), rule.options(), rule.scopes(), rule.forms(), baseCost, rule.gamerule());
    }

    private static Settings settings(Policy dimension, Policy universe, Policy inscribed, int maxRadius,
            int maxUser, int maxDimension, int maxUniverse, Set<ResourceLocation> blocked, boolean gamerules) {
        return new Settings(true, true, true, dimension, universe, inscribed, maxRadius, maxUser, maxDimension,
                maxUniverse, blocked, gamerules, 0.1, 1);
    }

    private static void loadBuildProbes(ServerLevel level, BlockPos center) {
        for (int x = -16; x <= 16; x += 16) {
            for (int z = -16; z <= 16; z += 16) level.getChunkAt(center.offset(x, 0, z));
        }
    }

    private static boolean breakEvent(ServerLevel level, BlockPos pos, RulePlayer player) {
        return NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, Blocks.STONE.defaultBlockState(), player))
                .isCanceled();
    }

    private static boolean placeEvent(ServerLevel level, BlockPos pos, RulePlayer player) {
        return NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, pos),
                Blocks.STONE.defaultBlockState(), player)).isCanceled();
    }

    private static boolean teleport(RulePlayer player, BlockPos to, boolean command) {
        var pos = to.getCenter();
        var event = command ? new EntityTeleportEvent.TeleportCommand(player, pos.x, pos.y, pos.z)
                : new EntityTeleportEvent.ChorusFruit(player, pos.x, pos.y, pos.z);
        return NeoForge.EVENT_BUS.post(event).isCanceled();
    }

    private static boolean damage(LivingEntity victim, DamageSource source) {
        return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(victim, new DamageContainer(source, 4)))
                .isCanceled();
    }

    private static List<BlockPos> explosion(ServerLevel level, RulePlayer actor, BlockPos inside, BlockPos outside) {
        var explosion = new Explosion(level, actor, inside.getX(), inside.getY(), inside.getZ(), 4, false,
                Explosion.BlockInteraction.DESTROY, List.of(inside, outside));
        return NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, explosion, new ArrayList<>()))
                .getAffectedBlocks();
    }

    private static boolean spawnDenied(ServerLevel level, EntityType<?> mob, BlockPos pos, MobSpawnType spawn) {
        return NeoForge.EVENT_BUS.post(new MobSpawnEvent.SpawnPlacementCheck(mob, level, spawn, pos,
                level.getRandom(), true)).getResult() == MobSpawnEvent.SpawnPlacementCheck.Result.FAIL;
    }

    private static ServerLevel otherDimension(ServerLevel level) {
        return level.getServer().getLevel(level.dimension().equals(Level.NETHER) ? Level.OVERWORLD : Level.NETHER);
    }

    private static void move(LivingEntity entity, BlockPos pos) {
        entity.setPos(pos.getCenter());
    }

    private static synchronized void registerExemption() {
        if (!exemptionRegistered) {
            WorldStateExemptions.register(id("gametest_world_rules"), entity -> entity instanceof RulePlayer
                    && entity.getTags().contains(EXEMPT));
            exemptionRegistered = true;
        }
    }

    private static final class Fixture implements AutoCloseable {
        // These fixtures exercise server policies and world effects independently of corpse progression.
        private static final Set<ServerPlayer> unrestrictedPlayers = new HashSet<>();
        private static Function<ServerPlayer, Limits> nonFixtureLimits;
        private final GameTestHelper test;
        private final ServerLevel level;
        private final BlockPos center;
        private final List<RulePlayer> players = new ArrayList<>();
        private final List<ServerPlayer> progressOverrides = new ArrayList<>();
        private final List<Long> zones = new ArrayList<>();
        private final RulePlayer owner;
        private final RulePlayer guest;
        private final boolean liveCorpseLimits;

        private Fixture(GameTestHelper test) {
            this(test, false);
        }

        private Fixture(GameTestHelper test, boolean liveCorpseLimits) {
            this.test = test;
            this.liveCorpseLimits = liveCorpseLimits;
            level = test.getLevel();
            center = test.absolutePos(new BlockPos(2, 2, 2));
            owner = player(level, 0, false, true);
            guest = player(level, 0, false, false);
        }

        private RulePlayer player(ServerLevel at, int permission, boolean creative, boolean twoh) {
            return player(at, new GameProfile(UUID.randomUUID(), "TwohWorldRule"), permission, creative, twoh);
        }

        private RulePlayer player(ServerLevel at, GameProfile profile, int permission, boolean creative, boolean twoh) {
            var player = new RulePlayer(at, profile, permission, creative);
            TwohMockPlayer.connect(test, player);
            if (!liveCorpseLimits) useUnrestrictedProgress(player);
            players.add(player);
            move(player, center);
            if (twoh) {
                PowerClass.STAND.attachGet(player).setStandInstance(Optional.of(
                        new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
                TwohSoulEnergy.set(player, SOULS);
            }
            return player;
        }

        private void useUnrestrictedProgress(ServerPlayer player) {
            if (unrestrictedPlayers.isEmpty()) {
                nonFixtureLimits = TwohWorldRules.configureLimits(candidate ->
                        unrestrictedPlayers.contains(candidate) ? Limits.UNRESTRICTED : nonFixtureLimits.apply(candidate));
            }
            unrestrictedPlayers.add(player);
            progressOverrides.add(player);
        }

        private WorldRuleZone cast(ServerPlayer author, Request request) {
            var result = TwohWorldRules.cast(author, request);
            if (result.zone() != null) {
                zones.add(result.zone().id());
            }
            test.assertTrue(result.success() && result.zone() != null,
                    "Expected world rule " + request + " to cast, got " + result.code() + "/" + result.failure());
            return result.zone();
        }

        private boolean has(long id) {
            return TwohWorldRules.zones(level).stream().anyMatch(zone -> zone.id() == id);
        }

        @Override
        public void close() {
            zones.forEach(id -> TwohWorldRules.remove(level.getServer(), id));
            players.forEach(RulePlayer::discard);
            if (unrestrictedPlayers.removeAll(progressOverrides) && unrestrictedPlayers.isEmpty()) {
                TwohWorldRules.configureLimits(nonFixtureLimits);
                nonFixtureLimits = null;
            }
        }
    }

    private static final class DaylightZombie extends Zombie {
        private DaylightZombie(ServerLevel level) {
            super(EntityType.ZOMBIE, level);
        }

        private boolean sunburnTick() {
            // The first vanilla draw from this seed is below the threshold for exposed daylight.
            getRandom().setSeed(5133L);
            return isSunBurnTick();
        }
    }

    private static final class RulePlayer extends FakePlayer {
        private final int permission;
        private final boolean creative;

        private RulePlayer(ServerLevel level, GameProfile profile, int permission, boolean creative) {
            super(level, profile);
            this.permission = permission;
            this.creative = creative;
        }

        @Override
        protected int getPermissionLevel() {
            return permission;
        }

        @Override
        public boolean isCreative() {
            return creative;
        }
    }

    private static final class NativePlayer extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;

        private NativePlayer(ServerLevel level, GameProfile profile) {
            this(level, profile, packet -> {});
        }

        private NativePlayer(ServerLevel level, GameProfile profile, Consumer<Packet<?>> recorder) {
            super(level.getServer(), level, profile, ClientInformation.createDefault());
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {
                    recorder.accept(packet);
                }
            };
        }

        @Override
        public void close() {
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
