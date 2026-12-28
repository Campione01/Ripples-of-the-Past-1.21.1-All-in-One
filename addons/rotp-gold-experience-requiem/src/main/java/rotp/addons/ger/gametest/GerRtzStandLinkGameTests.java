package rotp.addons.ger.gametest;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The Stands of creatures at a Return to Zero: one that is after the user goes back to what it was, its Stand with it, and
 * has the body of that Stand once; one that is not keeps the Stand it got since.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzStandLinkGameTests {
    private static final float STAMINA_SINCE = 1;

    private GerRtzStandLinkGameTests() {}

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_rtz_stand_link")
    public static void aHostileMobHasItsStandOfThenAgainAndAFriendlyOneKeepsWhatItGot(GameTestHelper helper) {
        new StandLinkSequence(helper).start();
    }

    private static final class StandLinkSequence extends Sequence {
        private Actor owner;
        private GerRtzUses uses;
        private Mob keeper;
        private Mob gainer;
        private Mob friend;
        private StandEntity gainedStand;
        private StandEntity friendsStand;
        private float staminaThen = -1;
        private float staminaAtPress = -1;
        /** As the zero left it, before the next tick of the Stand's stamina. */
        private float staminaBack = -1;
        private boolean changed;
        private boolean lookedAt;

        StandLinkSequence(GameTestHelper helper) {
            super(helper, "rtz/stand-link", 150);
        }

        private EntityStandType starPlatinum() {
            return ModStands.STAR_PLATINUM.get();
        }

        private StandEntity grantAndSummon(LivingEntity user) {
            StandPower power = PowerClass.STAND.attachGet(user);
            scene.premise(StandPowerTransitions.insert(power, new StandInstance(starPlatinum())).status()
                            == StandPowerTransitions.Status.APPLIED,
                    "the mob got its Stand");
            scene.premise(starPlatinum().summon(user, power), "the mob summoned its Stand");
            StandEntity stand = power.getSummonedStandEntity();
            scene.premise(stand != null && stand.getUser() == user, "the Stand is the mob's");
            // A time erase decoy's Stand is this way: only its user's removal code takes it away.
            stand.healthLinkedWithUser = false;
            stand.setNoGravity(true);
            stand.noPhysics = true;
            scene.onClose(stand::discard);
            return stand;
        }

        private void setUp() {
            Vec3 at = scene.origin;
            owner = scene.actor();
            uses = new GerRtzUses(scene, owner);
            keeper = scene.cow(at.add(2, 0, 0));
            gainer = scene.cow(at.add(-2, 0, 0));
            friend = scene.cow(at.add(0, 0, 3));
            grantAndSummon(keeper);
            StandPower power = StandPower.get(keeper);
            scene.premise(power.getMaxStamina() / 2 > STAMINA_SINCE, "the Stand has stamina");
            power.setStamina(power.getMaxStamina() / 2);
            scene.premise(PowerClass.STAND.attachGet(gainer).getPowerType() == null,
                    "the other mob has no Stand at the first use");
            uses.beforeZeroed(() -> staminaAtPress = StandPower.get(keeper).getStamina());
            scene.listen(ZeroingEvent.class, event -> {
                if (event.getUser() == owner.user()) {
                    staminaBack = StandPower.get((LivingEntity) scene.bodyOf(keeper)).getStamina();
                }
            });
        }

        private void change() {
            StandPower.get(keeper).setStamina(STAMINA_SINCE);
            gainedStand = grantAndSummon(gainer);
            friendsStand = grantAndSummon(friend);
            keeper.setTarget(owner.user());
            gainer.setTarget(owner.user());
        }

        @Override
        boolean step() {
            if (owner == null) {
                setUp();
                return false;
            }
            if (!changed) {
                if (uses.begun()) {
                    changed = true;
                    change();
                }
                else {
                    // noted at the end of this tick
                    staminaThen = StandPower.get(keeper).getStamina();
                }
                return false;
            }
            if (!uses.zeroed()) {
                return false;
            }
            LivingEntity keeperNow = (LivingEntity) scene.bodyOf(keeper);
            LivingEntity gainerNow = (LivingEntity) scene.bodyOf(gainer);
            helper.assertTrue(keeperNow != null && gainerNow != null, "both mobs are there");
            StandPower power = StandPower.get(keeperNow);
            StandEntity stand = power.getSummonedStandEntity();
            if (!lookedAt) {
                lookedAt = true;
                scene.premise(staminaAtPress >= STAMINA_SINCE && staminaAtPress < staminaThen,
                        "the hostile mob has less stamina at the second use than at the first");
                helper.assertTrue(staminaBack == staminaAtPress,
                        "the hostile mob has " + staminaBack + " stamina, at the first use " + staminaThen
                                + ", at the second " + staminaAtPress);
                StandPower gainerPower = StandPower.get(gainerNow);
                helper.assertTrue((gainerPower == null || gainerPower.getPowerType() == null && !gainerPower.isSummoned())
                                && gainedStand.isRemoved(),
                        "the other mob has no Stand again, and none is left behind");
                helper.assertTrue(StandPower.get(friend).getSummonedStandEntity() == friendsStand
                                && !friendsStand.isRemoved() && !friend.isRemoved(),
                        "the friendly mob keeps the Stand it got since");
            }
            helper.assertTrue(stand != null && !stand.isRemoved() && stand.getUserPower() == power
                            && stand.getUser() == keeperNow,
                    "the mob that went back and its Stand know each other: " + stand);
            List<StandEntity> bodies = scene.level.getEntitiesOfClass(StandEntity.class,
                    new AABB(scene.origin, scene.origin).inflate(16.0D),
                    body -> keeper.getUUID().equals(body.getUser() != null ? body.getUser().getUUID() : null));
            helper.assertTrue(bodies.size() == 1, "the Stand of the mob that went back is there once: " + bodies);
            if (GerRtzRewindService.hasActivePresentation(owner.user())) {
                return false;
            }
            starPlatinum().forceUnsummon(keeperNow, power);
            helper.assertTrue(stand.isRemoved(), "the mob's own removal path reaches its Stand");
            return true;
        }
    }
}
