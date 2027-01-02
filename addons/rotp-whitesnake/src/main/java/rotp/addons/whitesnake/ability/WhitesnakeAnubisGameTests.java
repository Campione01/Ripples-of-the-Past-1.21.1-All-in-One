package rotp.addons.whitesnake.ability;

import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.aimAt;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.disconnect;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.perform;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.player;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.summon;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.whenEntitiesTick;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.sword.SwordSetup;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.Recorder;
import rotp.addons.whitesnake.standdisc.AnubisHold;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Whitesnake and somebody whom the will in Anubis' sword has. The sword is there in the run with the optional modules. */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhitesnakeAnubisGameTests {
    private WhitesnakeAnubisGameTests() {}

    // The world has one spirit, so one sword goes from the player's hand on into the creature's.
    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", batch = "ws_far_anubis", timeoutTicks = 60)
    public static void takingTheirDiscKnocksTheSwordOutOfAPossessedHand(GameTestHelper helper) {
        boolean present = ModList.get().isLoaded("rotp_anubis");
        helper.assertTrue(present == Boolean.getBoolean("rotp.wsMemory.expectLoveTrain"),
                "The run with the optional modules lacks Anubis, or the one without them has it");
        whenEntitiesTick(helper, () -> {
            Recorder taker = player(helper, "ws-anubis");
            Recorder host = player(helper, "ws-anubis-host");
            Zombie creature = EntityType.ZOMBIE.create(helper.getLevel());
            ItemStack[] sword = {ItemStack.EMPTY};
            try {
                StandEntity stand = summon(helper, taker);
                creature.setNoAi(true);
                creature.setPos(taker.position().add(0.0D, 0.0D, 3.0D));
                helper.assertTrue(helper.getLevel().addFreshEntity(creature), "Fixture: no zombie");
                host.setPos(taker.position().add(0.0D, 0.0D, 3.0D));
                for (LivingEntity possessed : List.of(host, creature)) {
                    StandPower own = PowerClass.STAND.attachGet(possessed);
                    own.setStand(ModStands.STAR_PLATINUM.get());
                    if (present) {
                        sword[0] = Sword.takes(helper, possessed, sword[0]);
                    }
                    taker.getInventory().clearContent();
                    StandPower power = StandPower.get(taker);
                    power.setStamina(power.getMaxStamina());
                    power.resetAbilityCooldowns();
                    aimAt(taker, possessed);
                    Ability ability = power.getAbility("whitesnake_remove_stand_disc");
                    perform(ability, stand, taker);
                    StandInstance onTheDisc = StandDiscItem.getStandInstance(taker.getMainHandItem());
                    helper.assertTrue(!own.hasPower() && onTheDisc != null
                                    && ModStands.STAR_PLATINUM.getId().equals(onTheDisc.getStandId()),
                            "On the disc is not the own Stand of " + possessed + ": " + taker.getMainHandItem());
                    helper.assertTrue(possessed.getMainHandItem().isEmpty() && !AnubisHold.isOn(possessed),
                            "The sword still has " + possessed);
                    if (present) {
                        sword[0] = Sword.pickUp(helper, possessed);
                    }
                }
                helper.succeed();
            }
            finally {
                creature.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                creature.discard();
                host.getInventory().clearContent();
                disconnect(host);
                disconnect(taker);
            }
        });
    }

    /** Named only when Anubis is loaded. */
    private static final class Sword {
        static ItemStack takes(GameTestHelper helper, LivingEntity being, ItemStack before) {
            ItemStack sword = before.isEmpty() ? Dwellings.unseen(SwordSetup.ANTIQUE_SWORD.toStack()) : before;
            being.setItemInHand(InteractionHand.MAIN_HAND, sword);
            helper.assertTrue(Dwellings.settle(being, sword)
                            && Grips.takeUp(being, InteractionHand.MAIN_HAND, sword, true).done() && AnubisHold.isOn(being),
                    "Fixture: the sword does not have " + being);
            return sword;
        }

        /** Takes it out of its flight. */
        static ItemStack pickUp(GameTestHelper helper, LivingEntity from) {
            List<FlyingBlade> flying = helper.getLevel().getEntitiesOfClass(FlyingBlade.class,
                    from.getBoundingBox().inflate(2.0D));
            helper.assertTrue(flying.size() == 1, "The sword did not fly out of the hand of " + from + ": " + flying);
            FlyingBlade blade = flying.getFirst();
            helper.assertTrue(blade.getDeltaMovement().dot(from.getLookAngle()) > 0.0D, "It does not fly to the ground before them");
            ItemStack sword = blade.getItem().copy();
            blade.setItem(ItemStack.EMPTY);
            blade.discard();
            return sword;
        }
    }
}
