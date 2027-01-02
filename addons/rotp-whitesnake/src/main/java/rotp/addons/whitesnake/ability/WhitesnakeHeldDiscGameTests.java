package rotp.addons.whitesnake.ability;

import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.aimAt;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.disconnect;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.discsAround;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.perform;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.player;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.summon;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.throwInto;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.whenEntitiesTick;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.Recorder;
import rotp.addons.whitesnake.disc.DiscPayload;
import rotp.core.gametest.GameTestStandUsers;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The owner, room #860: a Stand has one user, creatures counted. A disc of a Stand that somebody has stays a disc. */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhitesnakeHeldDiscGameTests {
    private static final String HELD = "jojo.message.action_condition.whitesnake_stand_held";

    private WhitesnakeHeldDiscGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", batch = "ws_far_disc_of_a_held_stand", timeoutTicks = 40)
    public static void aCreatureGetsNoStandThatAnotherOneHas(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> pushedAndThrown(helper));
    }

    private static void pushedAndThrown(GameTestHelper helper) {
        var counted = GameTestStandUsers.counted(helper.getLevel().getServer());
        Recorder caster = player(helper, "ws-held");
        Mob holder = mob(helper, EntityType.HUSK, caster.position().add(0.0D, 0.0D, -3.0D));
        Mob target = mob(helper, EntityType.COW, caster.position().add(0.0D, 0.0D, 2.0D));
        try {
            StandEntity stand = summon(helper, caster);
            StandPower holders = PowerClass.STAND.attachGet(holder);
            holders.setStand(ModStands.STAR_PLATINUM.get());
            aimAt(caster, target);
            caster.setItemInHand(InteractionHand.MAIN_HAND, disc());
            perform(StandPower.get(caster).getAbility("whitesnake_remove_stand_disc"), stand, caster);
            helper.assertTrue(!hasStand(target) && caster.getInventory().items.stream()
                            .filter(stack -> StandDiscItem.getStandInstance(stack) != null).count() == 1,
                    "The cow has the husk's Stand too, or the disc is gone from the hand");
            helper.assertTrue(caster.actionBarKeys.equals(List.of(HELD)), "Pushed in: the user reads " + caster.actionBarKeys);

            caster.actionBarKeys.clear();
            caster.getInventory().clearContent();
            throwInto(target, stand, DiscPayload.Type.STAND_DISC, disc());
            helper.assertTrue(!hasStand(target) && discsAround(target).size() == 1,
                    "The cow has the husk's Stand too, or the thrown disc is gone: " + discsAround(target));
            helper.assertTrue(caster.actionBarKeys.equals(List.of(HELD)), "Thrown: the user reads " + caster.actionBarKeys);

            holders.setStand(null);
            throwInto(target, stand, DiscPayload.Type.STAND_DISC, disc());
            helper.assertTrue(StandPower.get(target).getPowerType() == ModStands.STAR_PLATINUM.get(),
                    "Nobody has the Stand, and the cow did not get it");
            helper.succeed();
        }
        finally {
            discsAround(target).forEach(Entity::discard);
            caster.getInventory().clearContent();
            holder.discard();
            target.discard();
            disconnect(caster);
            counted.close();
        }
    }

    private static boolean hasStand(Mob mob) {
        StandPower power = StandPower.get(mob);
        return power != null && power.hasPower();
    }

    private static Mob mob(GameTestHelper helper, EntityType<? extends Mob> type, Vec3 at) {
        Mob mob = type.create(helper.getLevel());
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPos(at);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Fixture: " + type + " did not come into the world");
        return mob;
    }

    private static ItemStack disc() {
        return StandDiscItem.withStand(new StandInstance(ModStands.STAR_PLATINUM.get()));
    }
}
