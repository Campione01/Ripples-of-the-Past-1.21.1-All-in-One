package rotp.addons.wonderofu.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.wonderofu.WonderOfUAddon;
import rotp.addons.wonderofu.entity.CalamityHazardAuthority;
import rotp.addons.wonderofu.entity.CarCalamityEntity;
import rotp.addons.wonderofu.entity.CarCalamityEntity.CarRemovalReason;
import rotp.addons.wonderofu.entity.WonderOfUStandEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Wonder of U's answers to the Stand nullification (R773 WU1, WU2). The users are un-added mobs and Stands; the checks run
 * in the tick of the press, before a bound hazard of a user who is not really there would be dropped by its own tick.
 */
@GameTestHolder("rotp_wou_car")
@PrefixGameTestTemplate(false)
public final class WonderOfUNullificationGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private WonderOfUNullificationGameTests() {}

    // R773 WU1: the hazards (TNT and creeper) of another user's Stand in range go with all of that Stand's hazards; another
    // Stand's hazard out of range, and the caster's own in range, stay.
    @GameTest(template = "empty", batch = "wou_stand_nullification_hazards", timeoutTicks = 40)
    public static void anotherUsersCalamityHazardsEndAndTheCastersOwnStay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = user(level, centre);
        Zombie other = user(level, centre.add(0.0D, 0.0D, 1.0D));
        Zombie farUser = user(level, centre.add(4.0D, 0.0D, 0.0D));
        WonderOfUStandEntity otherStand = stand(level);
        WonderOfUStandEntity farStand = stand(level);
        WonderOfUStandEntity casterStand = stand(level);
        PrimedTnt otherTnt = tnt(level, centre.add(0.5D, 0.0D, 0.0D), otherStand, other);
        Creeper otherCreeper = creeper(level, centre.add(-0.5D, 0.0D, 0.0D), otherStand, other);
        // the same Stand's hazard out of the box: it ends with the Stand's other ones
        PrimedTnt otherFarTnt = tnt(level, centre.add(4.0D, 0.0D, 0.0D), otherStand, other);
        PrimedTnt farTnt = tnt(level, centre.add(4.0D, 0.0D, 2.0D), farStand, farUser);
        PrimedTnt casterTnt = tnt(level, centre.add(0.0D, 0.0D, -0.5D), casterStand, caster);
        try {
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(otherTnt.isRemoved() && otherCreeper.isRemoved() && otherFarTnt.isRemoved(),
                    "Another user's hazards in range must end with his Stand's: tnt=" + otherTnt.isRemoved()
                            + ", creeper=" + otherCreeper.isRemoved() + ", farTnt=" + otherFarTnt.isRemoved());
            helper.assertTrue(!farTnt.isRemoved(), "A hazard of a Stand with none in range must stay");
            helper.assertTrue(!casterTnt.isRemoved(), "The caster's own hazard must stay");
            LOGGER.info("R773_WOU_NULLIFY_PASS hazards tnt={}, creeper={}, farTnt={}, own={}",
                    otherTnt.isRemoved(), otherCreeper.isRemoved(), farTnt.isRemoved(), casterTnt.isRemoved());
        }
        finally {
            discard(otherTnt, otherCreeper, otherFarTnt, farTnt, casterTnt);
        }
        helper.succeed();
    }

    // R775: a hazard whose owner no longer holds Wonder of U is taken out before its tick, so its last fuse tick blows nothing
    @GameTest(template = "empty", batch = "wou_unauthorized_hazard", timeoutTicks = 40)
    public static void anUnauthorizedHazardOnItsLastFuseTickDoesNotExplode(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie owner = user(level, centre.add(0.0D, 0.0D, 2.0D));
        var witness = EntityType.PIG.create(level);
        witness.moveTo(centre.x + 1.0D, centre.y, centre.z, 0.0F, 0.0F);
        witness.setNoAi(true);
        level.addFreshEntity(witness);
        PrimedTnt tnt = tnt(level, centre, stand(level), owner);
        tnt.setFuse(1);
        owner.discard();
        float health = witness.getHealth();
        helper.runAfterDelay(3, () -> {
            try {
                helper.assertTrue(tnt.isRemoved() && witness.getHealth() == health,
                        "An unauthorized hazard went off on its last fuse tick: health " + witness.getHealth());
                LOGGER.info("R775_WOU_HAZARD_PASS unauthorized_tick ");
            }
            finally {
                discard(tnt, witness);
            }
            helper.succeed();
        });
    }

    // R773 WU2: a car of another owner in range is removed through the car's own path, and its Stand lets go of it; a car
    // out of range and the caster's own stay.
    @GameTest(template = "empty", batch = "wou_stand_nullification_car", timeoutTicks = 40)
    public static void anotherOwnersCarIsRemovedAndTheCastersOwnStays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = user(level, centre);
        Zombie other = user(level, centre.add(0.0D, 0.0D, 1.0D));
        Zombie farUser = user(level, centre.add(4.0D, 0.0D, 0.0D));
        Zombie target = user(level, centre.add(1.0D, 0.0D, 1.0D));
        WonderOfUStandEntity otherStand = stand(level);
        CarCalamityEntity otherCar = car(level, centre.add(0.5D, 0.0D, 0.0D), other, otherStand, target);
        CarCalamityEntity farCar = car(level, centre.add(4.0D, 0.0D, 2.0D), farUser, stand(level), target);
        CarCalamityEntity casterCar = car(level, centre.add(-0.5D, 0.0D, 0.0D), caster, stand(level), target);
        try {
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(otherCar.isRemoved() && otherCar.getCarRemovalReason() == CarRemovalReason.NULLIFIED,
                    "Another owner's car in range must go through removeWithReason: removed=" + otherCar.isRemoved()
                            + ", reason=" + otherCar.getCarRemovalReason());
            helper.assertTrue(!farCar.isRemoved(), "A car out of range must stay");
            helper.assertTrue(!casterCar.isRemoved(), "The caster's own car must stay");
            LOGGER.info("R773_WOU_NULLIFY_PASS car reason={}, far={}, own={}", otherCar.getCarRemovalReason(),
                    farCar.isRemoved(), casterCar.isRemoved());
        }
        finally {
            discard(otherCar, farCar, casterCar);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "wou_stand_nullification_target", timeoutTicks = 40)
    public static void targetedDispelReleasesOnlyTheSelectedCar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(0, 2, 0));
        Vec3 centre = new Vec3(SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(origin.getX())) + 8.0D,
                origin.getY() + 40.0D,
                SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(origin.getZ())) + 8.0D);
        Zombie caster = user(level, centre.add(-4.0D, 0.0D, 0.0D));
        Zombie owner = user(level, centre.add(0.0D, 0.0D, 4.0D));
        Zombie selected = user(level, centre);
        Zombie bystander = user(level, centre.add(2.0D, 0.0D, 0.0D));
        List<Entity> fixtures = new ArrayList<>(List.of(caster, owner, selected, bystander));
        StandPower power = PowerClass.STAND.attachGet(owner);
        try {
            for (Entity fixture : fixtures) {
                fixture.setNoGravity(true);
                helper.assertTrue(level.addFreshEntity(fixture), "Setup: could not register a living fixture");
            }
            power.setStand(WonderOfUAddon.WONDER_OF_YOU.get());
            helper.assertTrue(WonderOfUAddon.WONDER_OF_YOU.get().summon(owner, power), "Setup: summon was refused");
            WonderOfUStandEntity first = (WonderOfUStandEntity) power.getSummonedStandEntity();
            first.setCarEnabled(true);
            helper.assertTrue(first.interceptAttackWithCar(selected), "Setup: car interception was refused");
            UUID carUuid = first.getCurrentCarUuid();
            Entity spawned = carUuid != null ? level.getEntity(carUuid) : null;
            helper.assertTrue(spawned instanceof CarCalamityEntity && !selected.getBoundingBox().intersects(
                    spawned.getBoundingBox()), "Setup: expected the tracked car above the selected creature");
            CarCalamityEntity tracked = (CarCalamityEntity) spawned;
            fixtures.add(tracked);
            WonderOfUAddon.WONDER_OF_YOU.get().forceUnsummon(owner, power);
            helper.assertTrue(WonderOfUAddon.WONDER_OF_YOU.get().summon(owner, power), "Setup: resummon was refused");
            WonderOfUStandEntity current = (WonderOfUStandEntity) power.getSummonedStandEntity();
            helper.assertTrue(current != first && carUuid.equals(current.getCurrentCarUuid()),
                    "Setup: the new manifestation did not inherit the car");

            CarCalamityEntity bystanderCar = car(level, centre, owner, current, bystander);
            fixtures.add(bystanderCar);
            CarCalamityEntity casterCar = car(level, centre, caster, stand(level), selected);
            fixtures.add(casterCar);
            CarCalamityEntity selectedCar = car(level, centre, selected, stand(level), selected);
            fixtures.add(selectedCar);
            PrimedTnt tnt = tnt(level, centre, current, owner);
            fixtures.add(tnt);
            Creeper creeper = creeper(level, centre.add(3.0D, 0.0D, 0.0D), current, owner);
            fixtures.add(creeper);
            helper.assertTrue(CalamityHazardAuthority.isAuthorized(tnt) && CalamityHazardAuthority.isAuthorized(creeper),
                    "Setup: independent hazards have no live authority");

            StandNullificationEvent.postStandTarget(caster, selected,
                    ResourceLocation.fromNamespaceAndPath("rotp_twoh", "negate_target"));

            helper.assertTrue(tracked.isRemoved() && tracked.getCarRemovalReason() == CarRemovalReason.NULLIFIED
                            && current.getCurrentCarUuid() == null && current.isCarEnabled(),
                    "The selected car must release the inherited tracking without switching car mode off");
            helper.assertTrue(!bystanderCar.isRemoved(), "The nearby car tracking the bystander must stay");
            helper.assertTrue(!casterCar.isRemoved() && !selectedCar.isRemoved(),
                    "Cars sourced by the caster or the selected creature must stay");
            helper.assertTrue(!tnt.isRemoved() && !creeper.isRemoved(), "Independent explosion hazards must stay");
            LOGGER.info("R773_WOU_NULLIFY_PASS target reason={}, bystander={}, own={}", tracked.getCarRemovalReason(),
                    bystanderCar.isRemoved(), casterCar.isRemoved());
        }
        finally {
            if (power.isSummoned()) {
                WonderOfUAddon.WONDER_OF_YOU.get().forceUnsummon(owner, power);
            }
            discard(fixtures.toArray(Entity[]::new));
        }
        helper.succeed();
    }

    private static Zombie user(ServerLevel level, Vec3 at) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        zombie.setNoAi(true);
        return zombie;
    }

    private static WonderOfUStandEntity stand(ServerLevel level) {
        return WonderOfUAddon.WONDER_OF_YOU_ENTITY.get().create(level);
    }

    // bound after it joins, so its own join check (for an owner who is not really there) does not drop it
    private static PrimedTnt tnt(ServerLevel level, Vec3 at, WonderOfUStandEntity stand, LivingEntity owner) {
        PrimedTnt tnt = EntityType.TNT.create(level);
        tnt.moveTo(at.x, at.y, at.z);
        tnt.setFuse(200);
        level.addFreshEntity(tnt);
        CalamityHazardAuthority.bind(tnt, stand, owner);
        return tnt;
    }

    private static Creeper creeper(ServerLevel level, Vec3 at, WonderOfUStandEntity stand, LivingEntity owner) {
        Creeper creeper = EntityType.CREEPER.create(level);
        creeper.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        creeper.setNoAi(true);
        level.addFreshEntity(creeper);
        CalamityHazardAuthority.bind(creeper, stand, owner);
        return creeper;
    }

    private static CarCalamityEntity car(ServerLevel level, Vec3 at, LivingEntity owner, WonderOfUStandEntity stand,
            LivingEntity target) {
        CarCalamityEntity car = WonderOfUAddon.CAR_CALAMITY_ENTITY.get().create(level);
        car.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        car.setNoGravity(true);
        car.initializeAuthority(owner, stand, target, level.getGameTime() + CarCalamityEntity.LIFETIME_TICKS);
        level.addFreshEntity(car);
        return car;
    }

    private static void discard(Entity... entities) {
        for (Entity entity : entities) {
            if (!entity.isRemoved()) {
                entity.discard();
            }
        }
    }
}
