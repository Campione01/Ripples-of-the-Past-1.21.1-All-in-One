package rotp.addons.inasilentway;

import java.util.Optional;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.core.client.input.AbilityInputState;
import rotp.core.client.input.InputHandler;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.util.functions_network.NetworkUtil;
import rotp.core.util.objects_mc.ContainerSlotInput;

final class SoundAction extends StandEntityAbility {
    SoundAction(AbilityType<?> type, AbilityId id) {
        super(type, id, Cast::new);
        usageGroup = name().equals("wae_inventory") ? AbilityUsageGroup.INVENTORY : AbilityUsageGroup.SPECIAL;
        if (name().equals("sound_leap")) cooldown(80);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, switch (name()) {
            case "wae_delete_sounds" -> 20;
            case "wae_inventory", "wae_offhand" -> 10;
            default -> 4;
        });
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return name().equals("sound_leap") ? 10 + SoundKind.WHOOSH.stamina() : super.getStaminaCost(context);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        var result = super.checkSpecificConditions(power);
        if (!result.isPositive() || power == null || power.getUser() == null) return result;
        SoundKind required = switch (name()) {
            case "sound_leap" -> SoundKind.WHOOSH;
            case "wae_inventory", "wae_offhand" -> SoundKind.selected(power.getUser());
            default -> null;
        };
        if (required != null && !SoundBank.get(power.getUser()).has(required)) {
            return ConditionCheck.createNegative(Component.translatableWithFallback(
                    "rotp_inasilentway.message.capture_first", "Capture the required sound first."));
        }
        return result;
    }

    @Override
    public EntityActionInstance initActionOnAbilityUse(Level level, LivingEntity user, LivingEntity performer,
            FriendlyByteBuf extraInput) {
        Cast cast = (Cast) super.initActionOnAbilityUse(level, user, performer, extraInput);
        if (level.isClientSide()) return cast;
        ConditionCheck payment = switch (name()) {
            case "wae_inventory" -> SoundTraps.checkImbue(user, true);
            case "wae_offhand" -> SoundTraps.checkImbue(user, user instanceof Player && cast.slot.isPresent());
            case "detonate" -> SoundTraps.checkDetonation(user);
            default -> ConditionCheck.POSITIVE;
        };
        if (payment.isPositive()) return cast;
        ConditionCheck.sendActionFailedMessage(this, payment, user);
        return null;
    }

    @Override
    public Ability replaceWithSubAbility(Power<?> context, AvailableAbilities abilities) {
        Ability imbue = ImbueUnderMouse.insteadOf(this, context);
        return imbue != null ? imbue : super.replaceWithSubAbility(context, abilities);
    }

    // A press that has to wait is replayed as the move of the row's slot it was made on, which would leap or go off here.
    // The imbuing waits as itself instead, with the slot it was made over.
    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput, InputMethod inputMethod,
            float clickHoldResolveTime, BufferingState press) {
        if (level.isClientSide() || !name().equals("wae_inventory") || press.isBuffered()) {
            return super.onKeyPress(level, user, extraClientInput, inputMethod, clickHoldResolveTime, press);
        }
        byte[] slot = ActionInputBuffer.copyRemainingBytes(extraClientInput);
        HeldInput started = super.onKeyPress(level, user, extraClientInput, inputMethod, clickHoldResolveTime, press);
        ActionInputBuffer waiting = press.shouldBuffer ? ActionInputBuffer.get(user) : null;
        if (waiting != null) {
            waiting.bufferClickInput(abilityId, slot);
            press.shouldBuffer = false;
        }
        return started;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return ActionAnimIdentifier.getOrCreate(switch (name()) {
            case "wae_screen" -> "sound_capture";
            case "wae_offhand", "wae_inventory" -> "sound_imbue";
            default -> "sound_release";
        }, false);
    }

    @Override
    public AbilityInputState cl_abilityInputState(Power<?> context) {
        if (!name().equals("wae_inventory")) {
            AbilityInputState own = super.cl_abilityInputState(context);
            // Imbue Item's own key, if the player gave it one, works over an item too. Not ONLY_IN_CONTAINER: that draws a cell.
            if (name().equals("wae_offhand") && !InputHandler.inputsDisabled && ImbueUnderMouse.isOverAnItem(context)) {
                own.setFlag(AbilityInputState.IS_ACTIVE, true);
            }
            return own;
        }
        AbilityInputState state = AbilityInputState.init();
        state.setFlag(AbilityInputState.ONLY_IN_CONTAINER, true);
        state.setFlag(AbilityInputState.HIGH_PRIORITY, true);
        return state;
    }

    @Override
    public void writeExtraInput(FriendlyByteBuf buf, LivingEntity user, boolean client) {
        if (client && user.level().isClientSide() && takesASlot()) {
            NetworkUtil.writeOptionally(ContainerSlotInput.cl_HoveredSlot(), buf, ContainerSlotInput.STREAM_CODEC);
        }
    }

    private boolean takesASlot() {
        return name().equals("wae_inventory") || name().equals("wae_offhand");
    }

    static void leap(LivingEntity user) {
        Vec3 forward = Vec3.directionFromRotation(0, user.getYRot());
        user.setDeltaMovement(forward.scale(1.3).add(0, 0.85, 0));
        user.hurtMarked = true;
        user.fallDistance = 0;
        if (user.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.GUST, user.getX(), user.getY(), user.getZ(), 3, 0.25, 0, 0.25, 0);
        }
    }

    static final class Cast extends EntityActionInstance {
        private Optional<ContainerSlotInput> slot = Optional.empty();

        Cast(EntityActionType type) {
            super(type);
        }

        @Override
        public void extraClientInput(FriendlyByteBuf input) {
            if (input != null && input.isReadable() && ((SoundAction) ability).takesASlot()) {
                slot = NetworkUtil.readOptional(input, ContainerSlotInput.STREAM_CODEC);
            }
        }

        @Override
        public void actionPerformStart() {
            LivingEntity user = getPowerUser();
            if (!(level() instanceof ServerLevel) || !(getPerformer() instanceof StandEntity stand) || user == null) return;
            switch (((SoundAction) ability).name()) {
                // a player chooses in the Sound Library panel (SoundBank.Select); a creature has no panel and steps
                case "wae_screen" -> {
                    if (!(user instanceof Player)) SoundBank.get(user).next();
                }
                case "wae_inventory" -> {
                    if (user instanceof Player player) slot.ifPresent(input -> SoundTraps.inventory(player, input));
                }
                case "wae_offhand" -> {
                    if (user instanceof Player player && slot.isPresent()) SoundTraps.inventory(player, slot.get());
                    else SoundTraps.offhand(user, stand);
                }
                case "wae_delete_sounds" -> SoundTraps.clear(user);
                case "detonate" -> SoundTraps.detonate(user);
                case "sound_leap" -> {
                    if (!SoundBank.get(user).has(SoundKind.WHOOSH)) return;
                    leap(user);
                    StandAbilityStamina.consume(ability, stand.getUserPower(), 10 + SoundKind.WHOOSH.stamina(), false);
                }
            }
        }
    }
}
