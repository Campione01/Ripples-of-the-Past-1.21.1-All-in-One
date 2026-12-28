package rotp.addons.rokakaka;

import java.util.Arrays;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

final class WallEyesFusion {
    // The donor being sacrificed, and whether its death went through every listener uncancelled.
    @Nullable private static LivingEntity dying;
    private static boolean died;

    private WallEyesFusion() {}

    static void died(LivingDeathEvent event) {
        if (event.getEntity() == dying) died = true;
    }

    static boolean perform(LivingEntity owner, LivingEntity finisher, boolean simultaneous, long now,
            Pairings.DonorMode mode) {
        var survivor = survivor(owner, finisher, simultaneous);
        var donor = owner == survivor ? finisher : owner;
        if (mode == Pairings.DonorMode.FATAL) {
            if (!sacrifice(donor, survivor, now)) return false;
        }
        else {
            Arrays.fill(RokakakaState.get(donor).zoneSeverities, 0, 6, (byte) 2);
            donor.setHealth(1.0F);
            RokakakaState.sync(donor);
        }
        reward(survivor, donor, now);
        return true;
    }

    private static ServerPlayer survivor(LivingEntity owner, LivingEntity finisher, boolean simultaneous) {
        if (!(owner instanceof ServerPlayer first)) return (ServerPlayer) finisher;
        if (!(finisher instanceof ServerPlayer second) || !simultaneous) return first;
        double a = first.getHealth() / (double) first.getMaxHealth();
        double b = second.getHealth() / (double) second.getMaxHealth();
        return a > b || (a == b && first.getUUID().compareTo(second.getUUID()) < 0) ? first : second;
    }

    private static boolean sacrifice(LivingEntity donor, ServerPlayer survivor, long now) {
        var data = RokakakaWorldData.get(survivor.serverLevel().getServer());
        var type = BuiltInRegistries.ENTITY_TYPE.getKey(donor.getType());
        RokakakaState.get(donor).fusionDeathMarked = true;
        data.sacrifices.put(donor.getUUID(), new RokakakaWorldData.Sacrifice(
                type, survivor.getUUID(), donor.level().dimension(), now));
        data.setDirty();

        // A removal is no death (a listener can move the donor to another dimension), nor is zero health after a
        // cancelled death. Only a death event that went through confirms the sacrifice.
        dying = donor;
        died = false;
        try {
            // Attributed damage would let a reflection hit the survivor.
            donor.hurt(RokakakaAddon.damage(donor, "rokakaka_fusion", null),
                    Math.max(donor.getMaxHealth() * 100.0F, 10000.0F));
            if (!died && !donor.isRemoved()) donor.kill();
        } finally {
            dying = null;
        }
        if (died) return true;

        RokakakaState.get(donor).fusionDeathMarked = false;
        data.sacrifices.remove(donor.getUUID());
        data.setDirty();
        var message = Component.translatable("message.rotp_rokakaka.fusion_failed");
        survivor.displayClientMessage(message, true);
        if (donor instanceof ServerPlayer player) player.displayClientMessage(message, true);
        LogUtils.getLogger().warn("Wall Eyes fusion failed because the donor of type {} survived", type);
        return false;
    }

    private static void reward(ServerPlayer survivor, LivingEntity donor, long now) {
        var recovery = Recovery.before(survivor);
        var state = RokakakaState.get(survivor);
        state.clearStone();
        state.disease(0);
        var fusion = WallEyesFusionState.get(survivor);
        fusion.fused = true;
        fusion.partner(donor);
        fusion.fusedGameTime = now;
        WallEyesFusionState.reconcile(survivor);
        survivor.setHealth(survivor.getMaxHealth());
        RokakakaState.sync(survivor);
        recovery.exchanged(survivor);
        ExchangeFeedback.moment(ExchangeFeedback.Kind.FUSION, survivor, donor);
    }
}
