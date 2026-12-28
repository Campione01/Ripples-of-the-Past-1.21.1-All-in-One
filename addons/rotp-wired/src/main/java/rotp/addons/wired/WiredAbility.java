package rotp.addons.wired;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.ModEntityAttributes;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.HitResultUtil;

final class WiredAbility extends Ability {
    private final String move;
    private final int slot;
    private final int cost;

    WiredAbility(AbilityType<?> type, AbilityId abilityId, String move, int cost, int ticks) {
        super(type, abilityId);
        this.move = move;
        this.slot = abilityId.nameInMoveset().endsWith("_right") ? 1 : 0;
        this.cost = cost;
        cooldown(ticks);
    }

    @Override public float getStaminaCost(Power<?> power) { return cost; }
    @Override public boolean endsOtherHoldOnPress() { return false; }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck base = super.checkSpecificConditions(context);
        if (!base.isPositive()) return base;
        if (!(context instanceof StandPower power) || !power.isSummoned()) return ConditionCheck.NEGATIVE;
        LivingEntity user = power.getUser();
        WiredData data = WiredData.of(user);
        return switch (move) {
            case "wired_reel" -> data.deployed(slot) ? ConditionCheck.POSITIVE : denied("no_hooks");
            case "wired_hook" -> {
                WiredView.Aim aim = WiredView.pick(user, data.surface(), data.exit());
                if (aim.unavailable()) yield ConditionCheck.NEGATIVE;
                yield data.remote(slot) && aim.target() == null ? denied("hook_busy") : ConditionCheck.POSITIVE;
            }
            case "wired_next_bait" -> data.exit() != null ? ConditionCheck.POSITIVE : denied("no_pot");
            case "wired_send_away" -> {
                if (data.exit() == null) yield denied("no_pot");
                if (user.distanceToSqr(data.surface()) > Mth.square(potReach(user))) yield denied("pot_too_far");
                if (data.deployed(0) && data.deployed(1)) yield denied("hook_busy");
                yield sendTarget(user) != null ? ConditionCheck.POSITIVE : denied("no_target");
            }
            default -> ConditionCheck.POSITIVE;
        };
    }

    private static ConditionCheck denied(String key) {
        return ConditionCheck.createNegative(Component.translatable("message.rotp_wired." + key));
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input,
            InputMethod method, float resolveTime, BufferingState state) {
        WiredData data = WiredData.of(user);
        if ("wired_reel".equals(move)) {
            state.isActionSuccess = data.deployed(slot);
            if (!state.isActionSuccess) return null;
            data.hold(slot, -1);
            if (!level.isClientSide()) play(user, WiredAddon.START.get());
            return new ReelHold(slot);
        }
        state.isActionSuccess = level.isClientSide() || perform(user, data);
        if (!level.isClientSide() && state.isActionSuccess) {
            StandAbilityStamina.consume(this, StandPower.get(user), cost, false);
            data.publish(user);
        }
        return null;
    }

    /** The reel winds while its key is down. Letting go only stops it, so a withheld release stops it too. */
    record ReelHold(int slot) implements HeldInput {
        @Override
        public void onKeyRelease(LivingEntity user) {
            WiredData.of(user).hold(slot, 0);
        }

        @Override
        public void onKeyReleaseBlocked(LivingEntity user) {
            onKeyRelease(user);
        }
    }

    private boolean perform(LivingEntity user, WiredData data) {
        return switch (move) {
            case "wired_next_bait" -> data.session().next(user);
            case "wired_send_away" -> send(user, data);
            case "wired_hook", "wired_slap" -> cast(user, data, "wired_slap".equals(move));
            default -> false;
        };
    }

    private boolean cast(LivingEntity user, WiredData data, boolean slap) {
        if (slap && data.remote(slot)) {
            data.release(slot);
            return true;
        }
        WiredView.Aim pick = slap ? WiredView.Aim.MISS : WiredView.pick(user, data.surface(), data.exit());
        if (pick.unavailable()) return false;
        Vec3 target = pick.target();
        boolean remote = target != null;
        if (!remote && data.remote(slot)) return false;
        WiredHook hook = data.hook(slot);
        boolean fresh = hook == null || hook.remote() != remote;
        if (fresh) hook = new WiredHook((remote ? WiredAddon.POT_HOOK : WiredAddon.HOOK).get(), user.level());
        if (slap) hook.slap(user, slot);
        else if (remote) {
            hook.cast(user, slot, data.exit(), target, true);
        } else {
            Vec3 look = user.getLookAngle();
            Vec3 from = user.getEyePosition().subtract(0, 0.14, 0).add(look.scale(0.35));
            double range = 32 * StandUserSize.stand(user).rangeScale();
            Vec3 aim = aim(user, range, true).getClipPos().orElse(user.getEyePosition().add(look.scale(range)));
            hook.cast(user, slot, from, aim, false);
        }
        if (fresh && !user.level().addFreshEntity(hook)) return false;
        data.bind(slot, hook);
        play(user, WiredAddon.SHOT.get());
        return true;
    }

    private static boolean send(LivingEntity user, WiredData data) {
        int free = data.deployed(0) ? 1 : 0;
        Entity target = sendTarget(user);
        if (target == null || data.deployed(free)) return false;
        WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), user.level());
        hook.sendAwayContact(user, free, target);
        if (!hook.isAlive() || !user.level().addFreshEntity(hook)) return false;
        data.bind(free, hook);
        play(user, WiredAddon.SHOT.get());
        return true;
    }

    private static Entity sendTarget(LivingEntity user) {
        return aim(user, sendRange(user), false).getEntity();
    }

    static double sendRange(LivingEntity user) {
        return 14 * StandUserSize.stand(user).rangeScale();
    }

    static double potReach(LivingEntity user) {
        return 8 * StandUserSize.stand(user).reachScale();
    }

    private static ActionTarget aim(LivingEntity user, double reach, boolean items) {
        return HitResultUtil.clip(user.getEyePosition(), user.getLookAngle(), reach, reach, user.level(),
                contact -> {
                    Entity entity = TargetContacts.owner(contact);
                    return entity != user && entity.isAlive() && !entity.isSpectator()
                            && (entity instanceof LivingEntity || items && entity instanceof ItemEntity);
                },
                user, user.getAttributeValue(ModEntityAttributes.STAND_PRECISION));
    }

    static void play(LivingEntity user, SoundEvent sound) {
        user.level().playSound(null, user.blockPosition(), sound, user.getSoundSource(), 1, 1);
    }
}
