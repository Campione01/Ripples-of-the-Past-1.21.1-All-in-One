package rotp.addons.weatherreport.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.weatherreport.WeatherReportAddon;
import rotp.addons.weatherreport.entity.WeatherReportFugaProjectileEntity;
import rotp.addons.weatherreport.entity.WeatherReportFugaSummonerEntity;
import rotp.addons.weatherreport.state.FuguStormTerminalData;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * R773 WR1 and WR2: what a Stand nullification ends of Weather Report. Each test posts the nullification of a caster in
 * the middle of its chunk, high over the test level, and has a batch of its own: the sweep covers whatever stands in the box.
 */
@GameTestHolder("rotp_wr_reach")
@PrefixGameTestTemplate(false)
public final class WeatherReportNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final int HEIGHT = 40;
    private static final double DEPENDENT_LIFT = 20.0D;

    private WeatherReportNullificationGameTests() {}

    // R773 WR1: another user's Fuga storm in range ends through its own removal, which marks it terminal and takes the
    // fish and the pufferfish it tracks wherever they are; a storm out of range and the caster's own stay
    @GameTest(template = "empty", batch = "wr_nullify_fuga", timeoutTicks = 40)
    public static void anotherUsersFugaStormEndsWithItsDependents(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            Zombie caster = f.caster();
            WeatherReportFugaSummonerEntity other = f.storm(0.0D, UUID.randomUUID());
            WeatherReportFugaSummonerEntity away = f.storm(6.0D, UUID.randomUUID());
            WeatherReportFugaSummonerEntity own = f.storm(1.0D, caster.getUUID());
            WeatherReportFugaProjectileEntity fish = f.fish(other);
            Pufferfish pufferfish = f.pufferfish(other);
            WeatherReportFugaProjectileEntity awayFish = f.fish(away);

            StandNullificationEvent.post(caster, f.centre, 2.0D, DISABLER);

            long now = f.level.getGameTime();
            helper.assertTrue(other.isRemoved() && FuguStormTerminalData.get(f.level).isTerminal(other.getUUID(), now),
                    "The storm of another user in range went on: removed " + other.isRemoved());
            helper.assertTrue(fish.isRemoved() && pufferfish.isRemoved(),
                    "A dependent of the ended storm went on: fish removed " + fish.isRemoved() + ", pufferfish removed "
                            + pufferfish.isRemoved());
            helper.assertTrue(!away.isRemoved() && !awayFish.isRemoved()
                            && !FuguStormTerminalData.get(f.level).isTerminal(away.getUUID(), now),
                    "A storm out of range ended");
            helper.assertTrue(!own.isRemoved() && !FuguStormTerminalData.get(f.level).isTerminal(own.getUUID(), now),
                    "The caster's own storm ended");
        }
        finally {
            f.close();
        }
        LogUtils.getLogger().info("R773_WR_NULLIFY_PASS fuga storm, fish and pufferfish ended, out of range and own stayed");
        helper.succeed();
    }

    // R773 WR2: Cloud Shield ends on a creature in range that is not a player; one out of range and the caster's own stay
    @GameTest(template = "empty", batch = "wr_nullify_cloud_shield", timeoutTicks = 40)
    public static void cloudShieldEndsOnCreaturesInRangeButTheCasters(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            Zombie caster = f.caster();
            Cow inRange = f.cow(1.0D);
            Cow outOfRange = f.cow(6.0D);
            for (LivingEntity shielded : List.of(caster, inRange, outOfRange)) {
                helper.assertTrue(shielded.addEffect(new MobEffectInstance(WeatherReportAddon.CLOUD_SHIELD_EFFECT, 600, 0)),
                        "Premise: " + shielded + " has Cloud Shield");
            }

            StandNullificationEvent.post(caster, f.centre, 2.0D, DISABLER);

            helper.assertTrue(!inRange.hasEffect(WeatherReportAddon.CLOUD_SHIELD_EFFECT),
                    "Cloud Shield stayed on a creature in range");
            helper.assertTrue(outOfRange.hasEffect(WeatherReportAddon.CLOUD_SHIELD_EFFECT),
                    "Cloud Shield ended out of range");
            helper.assertTrue(caster.hasEffect(WeatherReportAddon.CLOUD_SHIELD_EFFECT),
                    "The caster's own Cloud Shield ended");
        }
        finally {
            f.close();
        }
        LogUtils.getLogger().info("R773_WR_NULLIFY_PASS cloud_shield ended in range, out of range and the caster's stayed");
        helper.succeed();
    }

    private static final class Fixture {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 centre;
        final List<Entity> entities = new ArrayList<>();

        // the middle of the template's chunk, so that what stands up to 6 blocks off is in the same chunk
        Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            BlockPos cell = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(cell);
            centre = new Vec3(chunk.getMiddleBlockX() + 0.5D, cell.getY() + HEIGHT, chunk.getMiddleBlockZ() + 0.5D);
        }

        Zombie caster() {
            Zombie caster = EntityType.ZOMBIE.create(level);
            caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
            caster.setNoAi(true);
            caster.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(caster), "Premise: the caster was not added");
            entities.add(caster);
            return caster;
        }

        Cow cow(double x) {
            Cow cow = EntityType.COW.create(level);
            cow.moveTo(centre.x + x, centre.y, centre.z, 0.0F, 0.0F);
            cow.setPersistenceRequired();
            cow.setNoAi(true);
            cow.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(cow), "Premise: the cow was not added");
            entities.add(cow);
            return cow;
        }

        /** A storm the way a save brings it back, with the caster it kept. */
        WeatherReportFugaSummonerEntity storm(double x, UUID owner) {
            WeatherReportFugaSummonerEntity storm = WeatherReportAddon.FUGA_SUMMONER.get().create(level);
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Owner", owner);
            tag.putUUID("Stand", UUID.randomUUID());
            storm.load(tag);
            storm.moveTo(centre.x + x, centre.y, centre.z, 0.0F, 0.0F);
            helper.assertTrue(level.addFreshEntity(storm), "Premise: the storm was not added");
            entities.add(storm);
            return storm;
        }

        /** A fish of the storm that fell clear of the box, as its fish do. */
        WeatherReportFugaProjectileEntity fish(WeatherReportFugaSummonerEntity storm) {
            WeatherReportFugaProjectileEntity fish = new WeatherReportFugaProjectileEntity(null, storm, level);
            fish.setPos(storm.getX(), storm.getY() + DEPENDENT_LIFT, storm.getZ());
            helper.assertTrue(level.addFreshEntity(fish) && storm.retainProjectile(fish),
                    "Premise: the storm tracks its fish");
            entities.add(fish);
            return fish;
        }

        Pufferfish pufferfish(WeatherReportFugaSummonerEntity storm) {
            Pufferfish pufferfish = EntityType.PUFFERFISH.create(level);
            pufferfish.moveTo(storm.getX(), storm.getY() + DEPENDENT_LIFT, storm.getZ(), 0.0F, 0.0F);
            pufferfish.setNoAi(true);
            pufferfish.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(pufferfish), "Premise: the pufferfish was not added");
            storm.registerPufferfish(pufferfish);
            entities.add(pufferfish);
            return pufferfish;
        }

        void close() {
            entities.forEach(Entity::discard);
        }
    }
}
