package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphCreatureAbilityGameTests {
    private static final BlockPos START = new BlockPos(1, 4, 1);
    private static final Vec3 NEAR = new Vec3(3.5, 4, 1.5);

    private MorphCreatureAbilityGameTests() {}

    @GameTest(template = "empty", batch = "morphCreatureInk")
    public static void squidInkBlindsNearbyMobsAndGivesItSpeed(GameTestHelper helper) {
        var squid = MorphAbilityFixtures.morph(helper, EntityType.SQUID, START);
        var inside = helper.spawnWithNoFreeWill(EntityType.COW, NEAR);
        var outside = helper.spawnWithNoFreeWill(EntityType.COW, new Vec3(4, 4, 4));
        var invulnerable = helper.spawnWithNoFreeWill(EntityType.COW, new Vec3(1.5, 4, 3.5));
        invulnerable.setInvulnerable(true);

        helper.assertTrue(MorphAbilityService.cast(squid, 0), "Squid ink did not cast");
        var blindness = inside.getEffect(MobEffects.BLINDNESS);
        helper.assertTrue(blindness != null && blindness.getDuration() == 60 && blindness.getAmplifier() == 0,
                "Squid ink did not blind a nearby mob for 60 ticks");
        helper.assertTrue(!outside.hasEffect(MobEffects.BLINDNESS) && !invulnerable.hasEffect(MobEffects.BLINDNESS)
                        && !squid.hasEffect(MobEffects.BLINDNESS),
                "Squid ink blinded an outside or protected target");
        var speed = squid.getEffect(MobEffects.MOVEMENT_SPEED);
        helper.assertTrue(speed != null && speed.getDuration() == 40 && speed.getAmplifier() == 0,
                "Squid ink did not give the caster Speed I for 40 ticks");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morphCreatureTongue")
    public static void frogTongueConsumesOnlySmallEdiblePreyWithPlayerCredit(GameTestHelper helper) {
        var frog = MorphAbilityFixtures.morph(helper, EntityType.FROG, START);
        var bigSlime = helper.spawnWithNoFreeWill(EntityType.SLIME, new Vec3(1.5, 4, 3.5));
        bigSlime.setSize(2, true);
        MorphAbilityFixtures.aim(frog, bigSlime.getEyePosition());
        helper.assertTrue(!MorphAbilityService.cast(frog, 0) && bigSlime.getHealth() == 4,
                "Frog tongue accepted a large slime");
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, new Vec3(-0.5, 4, 1.5));
        MorphAbilityFixtures.aim(frog, cow.getEyePosition());
        helper.assertTrue(!MorphAbilityService.cast(frog, 0) && cow.getHealth() == cow.getMaxHealth(),
                "Frog tongue accepted an inedible mob");
        var distant = helper.spawnWithNoFreeWill(EntityType.SLIME, new Vec3(4.65, 4, 1.5));
        distant.setSize(1, true);
        MorphAbilityFixtures.aim(frog, distant.getEyePosition());
        helper.assertTrue(!MorphAbilityService.cast(frog, 0) && distant.isAlive(),
                "Frog tongue accepted prey outside its three-block range");

        var prey = helper.spawnWithNoFreeWill(EntityType.MAGMA_CUBE, NEAR);
        prey.setSize(1, true);
        MorphAbilityFixtures.aim(frog, prey.getEyePosition());
        var ownedDeath = new AtomicBoolean();
        Consumer<LivingDeathEvent> observeDeath = event -> {
            if (event.getEntity() == prey && event.getSource().is(DamageTypes.PLAYER_ATTACK)
                    && event.getSource().getEntity() == frog && prey.getKillCredit() == frog) {
                ownedDeath.set(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(observeDeath);
        try {
            helper.assertTrue(MorphAbilityService.cast(frog, 0), "Frog tongue did not cast on a small magma cube");
            helper.assertTrue(ownedDeath.get(), "Frog tongue lost the player's native kill credit");
            helper.assertTrue(prey.getRemovalReason() == Entity.RemovalReason.KILLED,
                    "Frog tongue did not consume its dead small magma cube");
        } finally {
            NeoForge.EVENT_BUS.unregister(observeDeath);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morphCreatureTongue")
    public static void frogTongueHonorsNativeDamageCancellation(GameTestHelper helper) {
        var frog = MorphAbilityFixtures.morph(helper, EntityType.FROG, START);
        var prey = helper.spawnWithNoFreeWill(EntityType.SLIME, NEAR);
        prey.setSize(1, true);
        MorphAbilityFixtures.aim(frog, prey.getEyePosition());
        var blocked = new AtomicBoolean();
        Consumer<LivingIncomingDamageEvent> deny = event -> {
            if (event.getEntity() == prey && event.getSource().getEntity() == frog) {
                blocked.set(true);
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(deny);
        try {
            helper.assertTrue(MorphAbilityService.cast(frog, 0) && blocked.get(),
                    "Frog tongue did not reach native damage protection");
            helper.assertTrue(prey.isAlive() && !prey.isRemoved() && prey.getHealth() == 1,
                    "Frog tongue consumed prey after its damage was canceled");
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
        helper.succeed();
    }
}
