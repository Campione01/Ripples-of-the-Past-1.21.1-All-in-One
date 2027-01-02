package rotp.addons.metallica.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.metallica.MetallicaAddon;
import rotp.addons.metallica.state.MetallicaIronService;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;

/** Owner #874: Metallica does nothing at all to the user of The World Over Heaven, not for one tick. */
@GameTestHolder(MetallicaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MetallicaProofGameTests {
    private static final ResourceLocation OVER_HEAVEN = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "the_world_over_heaven");
    private static final short KEY = 52;
    // Every pass takes the helmet with a chance of 15 percent.
    private static final int PASSES = 80;

    private MetallicaProofGameTests() {}

    @GameTest(template = "empty", batch = "metallica_over_heaven", timeoutTicks = 200)
    public static void theIronOfTheWorldOverHeavensUserIsOutOfReach(GameTestHelper helper) {
        MetallicaNoCapGameTests.run(helper, scene -> {
            ServerPlayer master = MetallicaNoCapGameTests.makeServerPlayer(scene.level, scene.ownerPos.east(3));
            scene.spawned.add(master);
            master.setNoGravity(true);
            master.setGameMode(GameType.SURVIVAL);
            var type = JojoRegistries.DEFAULT_STANDS_REG.get(OVER_HEAVEN);
            helper.assertTrue(type != null, "Fixture: The World Over Heaven is not in the test server");
            PowerClass.STAND.attachGet(master).setStand(type);
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Pre(master));
            helper.assertTrue(PowerEffectImmunity.isProtected(master), "Fixture: its user is not protected");
            master.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            AbstractMinecart cart = (AbstractMinecart) EntityType.MINECART.create(scene.level);
            cart.setPos(master.position());
            scene.level.addFreshEntity(cart);
            scene.spawned.add(cart);
            helper.assertTrue(master.startRiding(cart, true), "Fixture: they do not sit in the minecart");
            cart.setDeltaMovement(Vec3.ZERO);
            Cow cow = EntityType.COW.create(scene.level);
            cow.setNoAi(true);
            cow.setPos(Vec3.atBottomCenterOf(scene.ownerPos.west(3)));
            scene.level.addFreshEntity(cow);
            scene.spawned.add(cow);

            Ability blades = scene.power.getAbility(MetallicaAddon.VICTIM_BLADES_NAME);
            BufferingState pressed = BufferingState.clickCanBuffer();
            AbilityInput.keyPress(KEY, blades, scene.owner, null, InputMethod.HOLD, 0.0F, pressed, blades.getAbilityId());
            EntityActionInstance action = LivingComponentAction.getCurEntityAction(scene.stand);
            helper.assertTrue(pressed.isActionSuccess && action != null && action.ability == blades,
                    "Fixture: the blades did not start");
            for (int tick = 0; tick < 20 && action.getPhase() != ActionPhase.PERFORM && !action.isOver(); tick++) {
                action._tickAction();
            }
            for (int pass = 0; pass < PASSES; pass++) {
                master.tickCount = 20 * (pass + 1);
                if (action.getPhase() == ActionPhase.PERFORM && !action.isOver()) {
                    action._tickAction();
                }
                MetallicaIronService.tickActiveUser(scene.owner);
                helper.assertTrue(!master.hasEffect(MetallicaAddon.LACK_OF_IRON) && !master.hasData(MetallicaAddon.IRON_STATE)
                                && master.getHealth() == master.getMaxHealth() && master.getMainHandItem().isEmpty(),
                        "Pass " + pass + " made blades of the iron in them");
                helper.assertTrue(master.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET),
                        "Pass " + pass + " tore off their helmet");
                helper.assertTrue(cart.getDeltaMovement().equals(Vec3.ZERO), "Pass " + pass + " pulled at what they sit in");
            }
            helper.assertTrue(cow.hasEffect(MetallicaAddon.LACK_OF_IRON), "Fixture: an ordinary creature was spared as well");
        });
    }
}
