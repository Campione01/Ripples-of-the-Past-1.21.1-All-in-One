package rotp.addons.inasilentway;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.util.functions_network.NetworkUtil;
import rotp.core.util.objects_mc.ContainerSlotInput;

@GameTestHolder(InASilentWayAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoundPaymentGameTests {
    private SoundPaymentGameTests() {}

    @GameTest(template = "empty", setupTicks = 1)
    public static void thePulseAndItsPressMustBothFit(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.prepare(helper, SoundKind.SHATTER);
            var user = scene.user;
            var power = scene.power;
            helper.assertTrue(SoundTraps.onBlock(user, helper.absolutePos(new BlockPos(9, 1, 9))), "Could not stamp the floor");
            SoundMark mark = SoundTraps.loaded(user).getFirst();
            var enemy = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 9, 2, 9);
            float cost = power.getStaminaCostShare(15) + power.getStaminaCostShare(SoundKind.SHATTER.stamina());
            power.setStamina(cost - 1);
            helper.assertTrue(!scene.press("detonate", null) && scene.stand.getCurStandAction() == null
                    && power.getStamina() == cost - 1 && power.getAbilityCooldown("detonate") == 0
                    && mark.isAlive() && SoundTraps.active(user, mark) && enemy.getHealth() == enemy.getMaxHealth(),
                    "A short bar started a release, spent the mark or struck the enemy");
            power.setStamina(cost);
            helper.assertTrue(scene.press("detonate", null), "The exact combined price was refused");
            helper.assertTrue(!mark.isAlive() && !SoundTraps.active(user, mark) && power.getStamina() == 0
                    && enemy.getHealth() < enemy.getMaxHealth(), "The paid mark did not pulse and leave");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void imbueUsesThePriceOfTheChosenSlot(GameTestHelper helper) {
        checkImbue(helper, "wae_offhand", false);
        checkImbue(helper, "wae_offhand", true);
        checkImbue(helper, "wae_inventory", true);
        helper.succeed();
    }

    private static void checkImbue(GameTestHelper helper, String move, boolean inventory) {
        try (Scene scene = new Scene(helper)) {
            scene.prepare(helper, SoundKind.CUT);
            ItemStack item = new ItemStack(Items.IRON_AXE);
            ContainerSlotInput slot = inventory ? new ContainerSlotInput(scene.user.containerMenu.containerId, 20) : null;
            if (inventory) scene.user.getInventory().setItem(20, item);
            else scene.user.setItemInHand(InteractionHand.OFF_HAND, item);
            float cost = scene.power.getStaminaCostShare(inventory ? 20 : 15);
            scene.power.setStamina(cost - 1);
            helper.assertTrue(!scene.press(move, slot) && scene.stand.getCurStandAction() == null
                    && scene.power.getStamina() == cost - 1 && scene.power.getAbilityCooldown(move) == 0
                    && item.getCount() == 1 && !ItemTracking.isProbablyTracked(item) && SoundTraps.loaded(scene.user).isEmpty(),
                    "A short bar started imbuing or altered the item for " + move);
            scene.power.setStamina(cost);
            helper.assertTrue(scene.press(move, slot) && scene.power.getStamina() == 0 && ItemTracking.isProbablyTracked(item)
                    && SoundTraps.loaded(scene.user).size() == 1, "The exact item price failed for " + move);
        }
    }

    static final class Scene implements AutoCloseable {
        final List<Component> warnings = new ArrayList<>();
        final FakePlayer user;
        final StandPower power;
        StandEntity stand;

        Scene(GameTestHelper helper) {
            user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SoundPress")) {
                @Override
                public void displayClientMessage(Component message, boolean overlay) {
                    if (overlay) warnings.add(message);
                }
            };
            user.setPos(helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
            helper.getLevel().addNewPlayer(user);
            power = PowerClass.STAND.attachGet(user);
        }

        void prepare(GameTestHelper helper, SoundKind kind) {
            power.setStand(InASilentWayAddon.STAND.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(!power.isStaminaInfinite() && power.getPowerType().summon(user, power),
                    "Need a summoned Stand with finite stamina");
            stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            SoundBank.get(user).harvest(kind);
            SoundBank.get(user).select(kind);
        }

        boolean press(String name, ContainerSlotInput slot) {
            var move = power.getAbility(name);
            if (!AbilityInput.withConditionCheck(move, user)) return false;
            var input = new FriendlyByteBuf(Unpooled.buffer());
            try {
                if (slot != null) NetworkUtil.writeOptionally(slot, input, ContainerSlotInput.STREAM_CODEC);
                var state = BufferingState.clickOnly();
                AbilityInput.keyPress((short) 1, move, user, input, InputMethod.CLICK, 0, state, move.abilityId);
                if (state.isActionSuccess) LivingComponentAction.getComponent(stand).tick();
                AbilityInput.keyRelease((short) 1, user);
                return state.isActionSuccess;
            } finally {
                input.release();
            }
        }

        @Override
        public void close() {
            SoundTraps.clear(user);
            if (power.isSummoned()) power.getPowerType().forceUnsummon(user, power);
            user.serverLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }
    }
}
