package rotp.addons.thehand.ability;

import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.thehand.TheHandAddon;
import rotp.addons.thehand.state.ErasedHealthState;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * R773 TH1: Gold Experience Requiem's Disabler ends the erasure another user keeps on a creature in its box, by The Hand's
 * own clear; one out of the box and the caster's own stay. The caster is an un-added zombie, and the press has radius 2.
 */
@GameTestHolder(TheHandAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TheHandNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final float ERASED = 6.0F;

    private TheHandNullificationGameTests() {}

    @GameTest(
            template = "empty",
            batch = "the_hand_nullification",
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void aDisablerEndsAnotherUsersErasureAndLeavesTheCastersOwn(GameTestHelper helper) {
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 12.0D, 1.5D));
        GameTestChunkTickets.forTest(helper).cover(centre).cover(centre.add(4.0D, 0.0D, 0.0D)).whenTicking(
                () -> {},
                () -> {
                    erasureBody(helper, centre);
                    helper.succeed();
                });
    }

    private static void erasureBody(GameTestHelper helper, Vec3 centre) {
        ServerLevel level = helper.getLevel();
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
        UUID other = UUID.randomUUID();
        Pig erased = pig(helper, centre.add(0.5D, 0.0D, 0.0D));
        Pig far = pig(helper, centre.add(4.0D, 0.0D, 0.0D));
        Pig casters = pig(helper, centre.add(0.0D, 0.0D, 0.5D));
        try {
            erase(erased, other);
            erase(far, other);
            erase(casters, caster.getUUID());

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            ErasedHealthState state = TheHandAddon.erasedHealthState(erased);
            helper.assertTrue(state.erasedHealth() == 0.0F && state.sourceUser() == null
                            && !erased.hasEffect(TheHandAddon.ERASED_EFFECT),
                    "Another user's erasure in range must end by The Hand's own clear: " + state.erasedHealth());
            helper.assertTrue(TheHandAddon.erasedHealthState(far).erasedHealth() == ERASED
                            && far.hasEffect(TheHandAddon.ERASED_EFFECT),
                    "An erasure out of the box stays");
            helper.assertTrue(TheHandAddon.erasedHealthState(casters).erasedHealth() == ERASED
                            && casters.hasEffect(TheHandAddon.ERASED_EFFECT),
                    "The caster's own erasure stays");
        }
        finally {
            erased.discard();
            far.discard();
            casters.discard();
        }
    }

    private static Pig pig(GameTestHelper helper, Vec3 at) {
        Pig pig = EntityType.PIG.create(helper.getLevel());
        pig.setNoAi(true);
        pig.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(pig), "Setup: the pig was not added");
        return pig;
    }

    // what a successful hit leaves: the state with its source, and the effect that shows it
    private static void erase(LivingEntity target, UUID source) {
        ResourceLocation dimension = target.level().dimension().location();
        TheHandAddon.erasedHealthState(target).applyServer(
                ERASED, target.level().getGameTime() + 200L, source, dimension, dimension);
        target.addEffect(new MobEffectInstance(TheHandAddon.ERASED_EFFECT, 200, 0, false, false, false));
    }
}
