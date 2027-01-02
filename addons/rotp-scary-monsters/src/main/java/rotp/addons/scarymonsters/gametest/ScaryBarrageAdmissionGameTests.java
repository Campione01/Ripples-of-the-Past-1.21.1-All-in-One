package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ability.ScaryMonstersBarrageAbility;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder("scary_monsters_owner_death")
@PrefixGameTestTemplate(false)
public final class ScaryBarrageAdmissionGameTests {
    private static final short KEY = InputKeyId.keyboardMouse(2, 0);

    private ScaryBarrageAdmissionGameTests() {}

    @GameTest(template = "empty", batch = "scary_barrage_cost", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 40)
    public static void directionalBarrageStartsAndPaysAtThreeStamina(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ScaryBarrage")) {
                f.stand.summonLockTicks = 0;
                f.owner.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
                var barrage = f.power.getAbility("example_stand_barrage");
                h.assertTrue(barrage instanceof ScaryMonstersBarrageAbility && !f.power.isStaminaInfinite(),
                        "Expected the registered Scary Monsters barrage with finite stamina");
                var target = f.mob(EntityType.COW, f.at(0, 0, 1.5));
                ScaryMakeDinosaurGameTests.aim(f, target.getBoundingBox().getCenter());
                ItemStack item = new ItemStack(Items.APPLE, 2);
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, item.copy());
                int cooldowns = f.power.getAbilityCooldownSets(barrage.name());
                float price = f.power.getStaminaCostShare(3.0F);
                float shortBar = Math.nextDown(price);
                f.power.setStamina(shortBar);
                List<Component> messages = new ArrayList<>();
                f.owner.observePackets(packet -> {
                    if (packet instanceof ClientboundSystemChatPacket message && message.overlay()) {
                        messages.add(message.content());
                    }
                });
                try {
                    var refused = BufferingState.clickCanBuffer();
                    var hold = AbilityInput.keyPress(KEY, barrage, f.owner, null, InputMethod.HOLD, 0, refused, barrage.getAbilityId());
                    h.assertTrue(hold == null && !refused.isActionSuccess && !refused.shouldBuffer
                                    && f.stand.getCurStandAction() == null && target.getHealth() == target.getMaxHealth()
                                    && messages.equals(List.of(ConditionCheck.message("not_enough_stamina"))),
                            "A short bar did not refuse the barrage once before it began: " + messages);
                    h.assertTrue(f.power.getStamina() == shortBar && !f.power.isAbilityOnCooldown(barrage.name())
                                    && f.power.getAbilityCooldownSets(barrage.name()) == cooldowns
                                    && ItemStack.matches(item, f.owner.getMainHandItem()),
                            "The refused barrage changed stamina, cooldown or the held item");

                    f.power.setStamina(price);
                    var pressed = BufferingState.clickCanBuffer();
                    AbilityInput.keyPress(KEY, barrage, f.owner, null, InputMethod.HOLD, 0, pressed, barrage.getAbilityId());
                    var action = f.stand.getCurStandAction();
                    h.assertTrue(pressed.isActionSuccess && StandEntityBarrageAbility.isDirectionalBarrage(f.stand, action)
                                    && AbilityInput.isHeldByKey(f.owner, action) && f.power.getStamina() == price,
                            "The directional barrage did not start at its three-point price");
                    LivingComponentAction.getComponent(f.stand).tick();
                    float gain = f.power.getStaminaTickGain();
                    f.power.tick();
                    h.assertTrue(action.getPhase() == ActionPhase.PERFORM && Math.abs(f.power.getStamina() - gain) < 0.001F,
                            "The first tick did not pay three stamina and stay in PERFORM");
                }
                finally {
                    f.owner.observePackets(null);
                    AbilityInput.keyRelease(KEY, f.owner);
                }
            }
            h.succeed();
        });
    }
}
