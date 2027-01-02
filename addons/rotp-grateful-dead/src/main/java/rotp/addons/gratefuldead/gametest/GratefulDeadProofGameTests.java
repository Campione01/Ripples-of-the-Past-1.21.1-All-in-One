package rotp.addons.gratefuldead.gametest;

import static rotp.addons.gratefuldead.gametest.OwnThingsStayYoungGameTests.age;
import static rotp.addons.gratefuldead.gametest.OwnThingsStayYoungGameTests.aim;
import static rotp.addons.gratefuldead.gametest.OwnThingsStayYoungGameTests.press;
import static rotp.addons.gratefuldead.gametest.OwnThingsStayYoungGameTests.still;
import static rotp.addons.gratefuldead.gametest.OwnThingsStayYoungGameTests.user;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.service.AgingService;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

/** Owner #856: whoever another power keeps safe is not aged by the touch, nor is what they carry by the mist. */
@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GratefulDeadProofGameTests {
    private static final ResourceLocation PROOF = GratefulDeadAddon.id("test_proof");
    private static final Set<Entity> SAFE = new HashSet<>();

    private GratefulDeadProofGameTests() {}

    @GameTest(template = "empty", templateNamespace = GratefulDeadAddon.MOD_ID, batch = "gd_proof", timeoutTicks = 120)
    public static void whoeverIsProofStaysYoungWithAllTheyCarry(GameTestHelper helper) {
        var registration = PowerEffectImmunity.register(PROOF, 100, new Proof());
        ServerPlayer user = user(helper, "gd-proof-user");
        ServerPlayer bearer = user(helper, "gd-proof-bearer");
        bearer.setPos(user.position().add(2.0D, 0.0D, 0.0D));
        Wolf target = still(helper, 3.0D);
        Runnable close = () -> {
            AbilityInput.keyRelease(OwnThingsStayYoungGameTests.KEY, user);
            registration.close();
            SAFE.clear();
            target.discard();
            user.getServer().getPlayerList().remove(user);
            user.getServer().getPlayerList().remove(bearer);
        };
        try {
            for (Entity safe : new Entity[] {target, bearer}) {
                SAFE.add(safe);
                PowerEffectImmunity.protect(PROOF, safe);
            }
            for (int slot = 0; slot < bearer.getInventory().items.size(); slot++) {
                bearer.getInventory().setItem(slot, new ItemStack(Items.CARROT));
            }
            for (int tick = 0; tick < 20; tick++) {
                bearer.tickCount++;
                AgingService.tickAura(user, 300);
            }
            helper.assertTrue(agedThings(bearer) == 0, "The mist aged what somebody proof carries");
            SAFE.remove(bearer);
            for (int tick = 0; tick < 20; tick++) {
                bearer.tickCount++;
                AgingService.tickAura(user, 300);
            }
            helper.assertTrue(agedThings(bearer) > 0, "Control: the mist aged nothing in an ordinary bag");

            aim(user, new ActionTarget(target));
            press(helper, user, StandPower.get(user), GratefulDeadAddon.AGING_TOUCH, InputMethod.HOLD);
        }
        catch (RuntimeException | Error failure) {
            close.run();
            throw failure;
        }
        helper.runAfterDelay(30, () -> {
            float whileProof = age(target);
            SAFE.remove(target);
            helper.runAfterDelay(10, () -> {
                float afterwards = age(target);
                close.run();
                helper.assertTrue(whileProof == 0.0F, "The touch aged whoever is proof: " + whileProof);
                helper.assertTrue(afterwards > 0.0F, "Control: the same touch does not age an ordinary creature");
                helper.succeed();
            });
        });
    }

    private static long agedThings(ServerPlayer bearer) {
        return bearer.getInventory().items.stream().filter(stack -> stack.has(GratefulDeadAddon.ITEM_AGING)).count();
    }

    private static final class Proof implements PowerEffectImmunity.Provider {
        @Override
        public PowerEffectImmunity.Mode mode() {
            return PowerEffectImmunity.Mode.VOID;
        }

        @Override
        public boolean protects(Entity entity) {
            return SAFE.contains(entity);
        }

        @Override
        public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
            return PowerEffectImmunity.Verdict.VOID;
        }

        @Override
        public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
            return PowerEffectImmunity.Verdict.VOID;
        }
    }
}
