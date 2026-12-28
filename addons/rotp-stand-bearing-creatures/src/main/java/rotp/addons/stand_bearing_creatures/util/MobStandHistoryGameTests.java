package rotp.addons.stand_bearing_creatures.util;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.mojang.authlib.GameProfile;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.api.stand.StandWorldRecords;
import rotp.core.config.editor.CommonConfigEditor;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.event.MobPowerEvents;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandHistoryGameTests {
    private static final String KEY = "rotp_mwp/Settings.killedStands";
    private static final ResourceLocation ADJUSTER = MobsWithPowersAddon.id("test_killed_stand");

    private MobStandHistoryGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void playerKillsScaleTheActualDrawOnce(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var setting = CommonConfigEditor.entries().stream()
                    .filter(row -> row.key().equals("rotp_mwp/Settings.killedStandWeightMultiplier"))
                    .findFirst().orElseThrow();
            helper.assertTrue(setting.defaultValue().getAsDouble() == 0.25D && setting.bounds().minimum() == 0.0D
                    && setting.bounds().maximum() == 1.0D, "Expected a quarter by default, between zero and one");
            List<StandType> pool = MobPowerUtil.randomStandPool(f.mob, MobStandSource.SPAWN);
            helper.assertTrue(pool.size() == 2, "Expected two equal-weight Stands");
            StandType killed = pool.getFirst();
            StandType other = pool.getLast();
            NeoForge.EVENT_BUS.post(f.death(killed, f.level.damageSources().playerAttack(f.player)));
            JsonArray records = f.records();
            helper.assertTrue(records.size() == 1 && records.get(0).getAsString().startsWith(killed.getId() + "#"),
                    "A player kill did not record the victim's Stand");
            var history = MobStandHistory.get(f.server);
            helper.assertTrue(history.isDirty(), "The first kill did not schedule a save");
            var registries = f.level.registryAccess();
            var loaded = MobStandHistory.load(history.save(new CompoundTag(), registries), registries);
            f.server.overworld().getDataStorage().set(MobStandHistory.FILE, loaded);
            helper.assertTrue(records.equals(f.records()), "Reload lost or re-keyed the kill");
            MobStandHistory.onLivingDeath(f.death(killed, f.level.damageSources().playerAttack(f.player)));
            helper.assertTrue(records.equals(f.records()) && MobPowerUtil.randomStandWeight(killed) == 0.5D
                    && MobPowerUtil.randomStandWeight(other) == 2.0D, "Repeated kills stacked or changed another Stand");
            // The first interval is [0, 0.2). Unscaled totals or an unscaled pick change one of these two rolls.
            f.mob.getRandom().setSeed(7680L);
            helper.assertTrue(MobPowerUtil.randomStand(f.mob, MobStandSource.SPAWN) == killed, "Roll below 0.2 missed");
            f.mob.getRandom().setSeed(6144L);
            helper.assertTrue(MobPowerUtil.randomStand(f.mob, MobStandSource.ARROW) == other, "Roll above 0.2 hit");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void onlyPlayerCreditMarksAMobStand(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var damage = f.level.damageSources();
            var cancelled = f.death(f.diamond, damage.playerAttack(f.player));
            cancelled.setCanceled(true);
            MobStandHistory.onLivingDeath(cancelled);
            MobStandHistory.onLivingDeath(f.death(f.diamond, damage.generic()));
            MobStandHistory.onLivingDeath(f.death(f.diamond, damage.mobAttack(f.mob)));
            helper.assertTrue(f.records().isEmpty(), "A rescue, environmental death or wild mob counted as a player");
            var stand = f.track(ModEntityTypes.HUMANOID_STAND.get().create(f.level));
            stand.setUserAndPower(f.player, null);
            var shot = f.track(EntityType.ARROW.create(f.level));
            shot.setOwner(stand);
            MobStandHistory.onLivingDeath(f.death(f.diamond, damage.arrow(shot, null)));
            helper.assertTrue(f.records().size() == 1, "A projectile of the player's Stand lost its owner");
            f.remove(f.records().get(0).getAsString());
            MobStandHistory.onLivingDeath(f.death(f.diamond, damage.mobAttack(stand)));
            helper.assertTrue(f.records().size() == 1, "The player's Stand did not count");
            helper.assertTrue(f.level.addFreshEntity(f.player), "Could not add the pet's owner");
            var wolf = f.track(EntityType.WOLF.create(f.level));
            wolf.setOwnerUUID(f.player.getUUID());
            MobStandHistory.onLivingDeath(f.death(f.gold, damage.mobAttack(wolf)));
            helper.assertTrue(f.records().size() == 2, "The player's wolf did not count");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void zeroWeightAndRemovalRespectTheCurrentRecord(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var attack = f.level.damageSources().playerAttack(f.player);
            MobStandHistory.onLivingDeath(f.death(f.diamond, attack));
            String first = f.records().get(0).getAsString();
            MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.set(0.0D);
            MobStandRollAdjusters.register(ADJUSTER, query -> f.diamond);
            for (var source : List.of(MobStandSource.ARROW, MobStandSource.SPAWN, MobStandSource.RANDOM_COMMAND,
                    MobStandSource.STAND_ABILITY)) {
                helper.assertTrue(MobPowerUtil.randomStandPool(f.mob, source).equals(List.of(f.gold))
                        && MobPowerUtil.randomStand(f.mob, source) == f.gold, "An excluded Stand returned via " + source);
            }
            f.remove(first);
            helper.assertTrue(f.records().isEmpty() && MobPowerUtil.randomStandWeight(f.diamond) == 2.0D,
                    "Erasing the record did not restore its weight");
            MobStandHistory.onLivingDeath(f.death(f.diamond, attack));
            f.remove(first);
            helper.assertTrue(f.records().size() == 1 && MobPowerUtil.randomStandWeight(f.diamond) == 0.0D,
                    "A stale page erased a newer kill");
            MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.set(1.0D);
            helper.assertTrue(MobPowerUtil.randomStandWeight(f.diamond) == 2.0D, "Full weight was not restored");
        }
        finally {
            MobStandRollAdjusters.unregister(ADJUSTER);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aDroppedMobDiscStaysExcludedUntilGranted(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var drops = new ArrayList<ItemEntity>();
            try {
                f.keep.set(false);
                MobPowerConfig.DROP_STAND_DISC_FROM_MOBS.set(true);
                f.exclude.set(true);
                var victim = f.holder(f.diamond);
                MobPowerEvents.onLivingDrops(new LivingDropsEvent(victim, f.level.damageSources().generic(), drops, false));
                helper.assertTrue(drops.size() == 1, "Expected one SBC disc");
                var disc = drops.getFirst().getItem();
                // R775: a disc a later drops listener takes away never reaches the world and keeps nothing out
                helper.assertTrue(!StandDiscItem.isPutOut(disc) && MobPowerUtil.randomStandWeight(f.diamond) == 2.0D
                                && !StandUniquenessApi.isOnExcludedDisc(f.server, f.diamond.getId()),
                        "A disc still in the drops, which a later listener may take away, already keeps its Stand out");
                drops.getFirst().setPos(helper.absoluteVec(new Vec3(0.5D, 1.0D, 0.5D)));
                helper.assertTrue(f.level.addFreshEntity(drops.getFirst()), "The disc did not reach the world");
                helper.assertTrue(StandDiscItem.isPutOut(disc) && MobPowerUtil.randomStandWeight(f.diamond) == 0.0D
                        && !MobStandRollAdjusters.allowed(f.server, f.diamond, MobStandSource.SPAWN),
                        "A dropped Stand was still offered");
                f.exclude.set(false);
                helper.assertTrue(MobPowerUtil.randomStandWeight(f.diamond) == 2.0D, "The disc setting had no effect");
                f.exclude.set(true);
                helper.assertTrue(!StandDiscItem.giveStandFromDisc(victim, disc)
                        && StandUniquenessApi.isOnExcludedDisc(f.server, f.diamond.getId()),
                        "A failed grant cleared the disc");
                MobPowerUtil.attachPowers(f.mob);
                helper.assertTrue(StandDiscItem.giveStandFromDisc(f.mob, disc)
                        && !StandDiscItem.isPutOut(disc) && MobPowerUtil.randomStandWeight(f.diamond) == 2.0D,
                        "A successful grant left the Stand excluded");
            }
            finally {
                for (ItemEntity drop : drops) {
                    StandDiscItem.takePutOut(f.mob, drop.getItem());
                    drop.discard();
                }
            }
        }
        helper.succeed();
    }

    private static final class Fixture implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final MinecraftServer server;
        final MobStandHistory previous;
        final List<Entity> entities = new ArrayList<>();
        final FakePlayer player;
        final Mob mob;
        final StandType diamond = ModStands.CRAZY_DIAMOND.get();
        final StandType gold = ModStands.GOLD_EXPERIENCE.get();
        final ModConfigSpec.BooleanValue keep = core("Keep Powers After Death", "keepStandOnDeath");
        final ModConfigSpec.BooleanValue drop = core("Keep Powers After Death", "dropStandDisc");
        final ModConfigSpec.BooleanValue exclude = core("Stand settings", "Stand uniqueness", "excludeDiscStands");
        final boolean kept = keep.get();
        final boolean dropped = drop.get();
        final boolean excluded = exclude.get();
        final boolean mobDrop = MobPowerConfig.DROP_STAND_DISC_FROM_MOBS.get();
        final double factor = MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.get();
        final double rare = MobPowerConfig.RARE_STAND_WEIGHT.get();
        final List<? extends String> allowed = MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.get();
        final List<? extends String> tiers = MobPowerConfig.STAND_TIER_OVERRIDES.get();

        Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            server = level.getServer();
            previous = MobStandHistory.get(server);
            player = track(new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StandHunter")));
            mob = track(EntityType.ZOMBIE.create(level));
            server.overworld().getDataStorage().set(MobStandHistory.FILE, new MobStandHistory());
            drop.set(false);
            exclude.set(false);
            MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.set(0.25D);
            MobPowerConfig.RARE_STAND_WEIGHT.set(2.0D);
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(List.of(diamond.getId().toString(), gold.getId().toString()));
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of(diamond.getId() + "=rare", gold.getId() + "=rare"));
        }

        private static ModConfigSpec.BooleanValue core(String... path) {
            return JojoModConfig.COMMON_SPEC.getValues().get(List.of(path));
        }

        <T extends Entity> T track(T entity) {
            entities.add(entity);
            return entity;
        }

        Mob holder(StandType stand) {
            var victim = track(EntityType.ZOMBIE.create(level));
            helper.assertTrue(MobPowerUtil.grantStand(victim, stand, false), "Could not grant " + stand.getId());
            return victim;
        }

        LivingDeathEvent death(StandType stand, DamageSource damage) {
            return new LivingDeathEvent(holder(stand), damage);
        }

        JsonArray records() {
            return StandWorldRecords.entries(server).stream().filter(row -> row.key().equals(KEY))
                    .findFirst().orElseThrow().value().getAsJsonArray();
        }

        void remove(String record) {
            var removal = new JsonArray();
            removal.add("-" + record);
            StandWorldRecords.remove(server, KEY, removal);
        }

        @Override
        public void close() {
            server.overworld().getDataStorage().set(MobStandHistory.FILE, previous);
            keep.set(kept);
            drop.set(dropped);
            exclude.set(excluded);
            MobPowerConfig.DROP_STAND_DISC_FROM_MOBS.set(mobDrop);
            MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.set(factor);
            MobPowerConfig.RARE_STAND_WEIGHT.set(rare);
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(allowed);
            MobPowerConfig.STAND_TIER_OVERRIDES.set(tiers);
            entities.forEach(Entity::discard);
        }
    }
}
