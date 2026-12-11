package rotp.addons.scarymonsters.ability;

import java.util.List;
import java.util.Optional;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

import rotp.addons.scarymonsters.ScaryInfections;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel;
import rotp.addons.scarymonsters.tool.DinosaurToolChannel;
import rotp.addons.scarymonsters.tool.DinosaurToolRules;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.addons.scarymonsters.tool.ToolRefusal;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class ScaryMonstersAbility extends StandEntityAbility {
    public enum Mode {
        // The punch, barrage, heavy punch, finisher, tail sweep and slash are
        // ScaryMonstersPunchAbility, ScaryMonstersBarrageAbility and
        // ScaryMonstersHeavyAbility, on the core punches as in 1.16.
        // 1.16 InitStands :77-78, :80-87: only dynamic vision had a cooldown
        // (40); dynamic vision and dragon had no standRecoveryTicks, so once
        // performed they left the Stand free
        DYNAMIC_VISION(0, 1, 0, 40, false, 0.0F, 2),
        DYNAMIC_VISION_CLOSE(0, 5, 5, 0, false, 0.0F, 0),
        DINOSAURIFY(5, 1, 20, 0, false, 37.5F, 0),
        DINOSAURIFY_REVERT(5, 1, 20, 0, false, 15.0F, 0),
        DRAGON(80, 1, 0, 0, false, 75.0F, 2),
        DRAGON_CLOSE(0, 5, 5, 0, false, 0.0F, 0),
        // owner 2026-11-25: the core's Disguise order and its reveal; the order's own stamina is the server's
        BLOCK_TO_DINOSAUR(5, 1, 20, 0, false, 0.0F, 0),
        REVERT_BLOCK_TO_DINOSAUR(5, 1, 20, 0, false, 0.0F, 0),
        DINOSAUR_FORM(5, 1, 20, 0, false, 75.0F, 1),
        DINOSAUR_FORM_CLOSE(5, 1, 20, 0, false, 15.0F, 0),
        // owner 2026-11-25: the conversion skill, apart from the virus (Dinosaurify); a channel held on its target
        // (MakeDinosaurChannel), paid when it succeeds
        MAKE_DINOSAUR(0, 1, 10, 40, true, 0.0F, 0),
        DINOSAURIZE_TOOL(0, 1, 10, 0, true, 0.0F, 0),
        DINOSAURIZE_TOOL_REVERT(0, 1, 5, 0, false, 0.0F, 0);

        final int windup, perform, recovery, cooldown, resolve;
        final boolean held;
        final float stamina;
        Mode(int windup, int perform, int recovery, int cooldown,
                boolean held, float stamina, int resolve) {
            this.windup = windup;
            this.perform = perform;
            this.recovery = recovery;
            this.cooldown = cooldown;
            this.held = held;
            this.stamina = stamina;
            this.resolve = resolve;
        }

        // 1.16 holdToFire(80, false) for dragon and holdToFire(5, false)
        // for the six dinosaur actions.
        boolean holdToFire() {
            return switch (this) {
                case DINOSAURIFY, DINOSAURIFY_REVERT, DRAGON,
                        BLOCK_TO_DINOSAUR, REVERT_BLOCK_TO_DINOSAUR,
                        DINOSAUR_FORM, DINOSAUR_FORM_CLOSE -> true;
                default -> false;
            };
        }
    }

    private final Mode mode;

    public Mode mode() {
        return mode;
    }

    public ScaryMonstersAbility(
            AbilityType<?> type, AbilityId id, Mode mode) {
        super(type, id, action -> new ScaryAction(action, mode));
        this.mode = mode;
        usageGroup = switch (mode) {
            case DYNAMIC_VISION, DYNAMIC_VISION_CLOSE,
                    DRAGON, DRAGON_CLOSE, DINOSAUR_FORM,
                    DINOSAUR_FORM_CLOSE, BLOCK_TO_DINOSAUR,
                    REVERT_BLOCK_TO_DINOSAUR, DINOSAURIZE_TOOL, DINOSAURIZE_TOOL_REVERT -> AbilityUsageGroup.UTILITY;
            default -> AbilityUsageGroup.COMBAT;
        };
        standAutoSummonMode(AutoSummonMode.FULL);
        // 1.16 InitStands :77, :82: dynamic vision and dragon had no
        // partsRequired
        if (mode != Mode.DRAGON && mode != Mode.DYNAMIC_VISION) partsRequired(StandPart.ARMS);
        setDefaultPhaseLength(mode.holdToFire()
                ? ActionPhase.BUTTON_CHARGE : ActionPhase.WINDUP, mode.windup);
        setDefaultPhaseLength(ActionPhase.PERFORM, mode.perform);
        setDefaultPhaseLength(ActionPhase.RECOVERY, mode.recovery);
        if (mode.held) setButtonHoldPhase(ActionPhase.PERFORM);
        if (mode.cooldown > 0) cooldown(mode.cooldown);
        if (mode.resolve > 0) resolveLevelToUnlock(mode.resolve);
    }

    // A held action's cooldown starts when the hold fires, so a
    // cancelled hold leaves none.
    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return !mode.holdToFire() && mode != Mode.MAKE_DINOSAUR
                && super.shouldSetCooldownOnKeyPress(inputMethod);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck base = super.checkSpecificConditions(context);
        if (!base.isPositive()
                || !(context instanceof StandPower power)
                || !ScaryMonstersAddon.isUser(power.getUser())) {
            return base.isPositive() ? ConditionCheck.NEGATIVE : base;
        }
        if (mode == Mode.DINOSAURIFY && power.getUser() instanceof ServerPlayer player
                && !ScaryInfections.canArm(player)) return ConditionCheck.NEGATIVE;
        if (power.getUser() instanceof Player player) {
            var refused = toolRefusal(player);
            if (refused.isPresent()) return ConditionCheck.createNegative(Component.translatable(refused.get().translationKey()));
        }
        // 1.16 had no stamina gate: short stamina still fires and drops to 0.
        return base;
    }

    @Override
    public void appendWarnings(List<Component> warnings, Power<?> context, Player player) {
        super.appendWarnings(warnings, context, player);
        toolRefusal(player).ifPresent(reason -> warnings.add(
                Component.translatable(reason.translationKey()).withStyle(ChatFormatting.RED)));
    }

    private Optional<ToolRefusal> toolRefusal(Player player) {
        return switch (mode) {
            case DINOSAURIZE_TOOL -> DinosaurToolRules.refusal(DinosaurTools.held(player));
            case DINOSAURIZE_TOOL_REVERT -> DinosaurTools.removeRefusal(player, DinosaurTools.held(player));
            default -> Optional.empty();
        };
    }

    @Override
    public int getCooldown(Power<?> context, int ticksHeld) {
        return mode == Mode.DINOSAURIFY ? ScaryMonstersConfig.INFECTION_COOLDOWN_TICKS.get()
                : super.getCooldown(context, ticksHeld);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return ActionAnimIdentifier.getOrCreate("idle", false);
    }

    private static final class ScaryAction extends EntityActionInstance {
        private final Mode mode;
        private ScaryAction(EntityActionType type, Mode mode) {
            super(type);
            this.mode = mode;
        }

        @Override
        public void actionPerformStart() {
            if (!(getPowerUser() instanceof ServerPlayer player)) return;
            StandPower power = StandPower.get(player);
            if (power == null) {
                startRecovery();
                return;
            }
            if (mode == Mode.DINOSAUR_FORM && !ScaryMonstersService.canEnableDinosaurForm(player)) {
                startRecovery();
                return;
            }
            // 1.16 paid the cost unchecked; short stamina goes to 0.
            power.consumeStamina(mode.stamina);
            if (mode != Mode.DINOSAURIFY && mode.holdToFire() && ability instanceof ScaryMonstersAbility held) {
                held.setCooldownOnUse(power);
            }
            switch (mode) {
                case DYNAMIC_VISION -> ScaryMonstersService.enableDynamicVision(player);
                case DYNAMIC_VISION_CLOSE -> ScaryMonstersService.disableDynamicVision(player);
                case DRAGON -> ScaryMonstersService.enableDragonForm(player);
                case DRAGON_CLOSE -> ScaryMonstersService.disableDragonForm(player);
                case DINOSAUR_FORM -> ScaryMonstersService.enableDinosaurForm(player);
                case DINOSAUR_FORM_CLOSE -> ScaryMonstersService.disableDinosaurForm(player, true);
                case DINOSAURIFY -> ScaryMonstersService.armDinosaurify(player);
                case DINOSAURIFY_REVERT -> ScaryMonstersService.revertLookedAtDinosaur(player);
                case BLOCK_TO_DINOSAUR -> ScaryMonstersService.disguiseDinosaur(player);
                case REVERT_BLOCK_TO_DINOSAUR -> ScaryMonstersService.revealDinosaurs(player);
                case MAKE_DINOSAUR -> {
                    if (!MakeDinosaurChannel.start(player)) startRecovery();
                }
                case DINOSAURIZE_TOOL -> {
                    if (!DinosaurToolChannel.start(player)) startRecovery();
                }
                case DINOSAURIZE_TOOL_REVERT -> DinosaurTools.remove(player, DinosaurTools.held(player))
                        .ifPresent(reason -> player.displayClientMessage(DinosaurTools.message(player, reason), true));
            }
        }

        // owner 2026-11-25 (design 0.6.4): the channel runs while the key is held on its target
        @Override
        public void actionTick() {
            super.actionTick();
            // The first PERFORM tick opens the channel in actionPerformStart, after actionTick.
            if (getPhase() != ActionPhase.PERFORM || getPhaseTick() < 1
                    || !(getPowerUser() instanceof ServerPlayer player)) return;
            if (mode == Mode.DINOSAURIZE_TOOL) {
                if (DinosaurToolChannel.tick(player) != DinosaurToolChannel.Progress.RUNNING) startRecovery();
                return;
            }
            if (mode != Mode.MAKE_DINOSAUR) return;
            MakeDinosaurChannel.Progress progress = MakeDinosaurChannel.tick(player);
            if (progress == MakeDinosaurChannel.Progress.RUNNING) return;
            StandPower power = StandPower.get(player);
            if (progress == MakeDinosaurChannel.Progress.DONE && power != null
                    && ability instanceof ScaryMonstersAbility held) {
                held.setCooldownOnUse(power);
            }
            startRecovery();
        }

        @Override
        public void onActionCleared(EntityActionInstance newAction) {
            super.onActionCleared(newAction);
            if (mode == Mode.MAKE_DINOSAUR && getPowerUser() instanceof ServerPlayer player) {
                MakeDinosaurChannel.stop(player, MakeDinosaurChannel.Broken.STAND);
            }
            if (mode == Mode.DINOSAURIZE_TOOL && getPowerUser() instanceof ServerPlayer player) {
                DinosaurToolChannel.stop(player, MakeDinosaurChannel.Broken.STAND);
            }
        }

        // 1.16 holdToFire(n, false): letting go before the charge
        // completes cancels the action.
        @Override
        public void onButtonStopHold() {
            if (mode.holdToFire() && getPhase() == ActionPhase.BUTTON_CHARGE) {
                forceStop();
                syncPhaseChanges();
                return;
            }
            if (mode == Mode.MAKE_DINOSAUR && getPowerUser() instanceof ServerPlayer player) {
                MakeDinosaurChannel.stop(player, MakeDinosaurChannel.Broken.RELEASED);
            }
            if (mode == Mode.DINOSAURIZE_TOOL && getPowerUser() instanceof ServerPlayer player) {
                DinosaurToolChannel.stop(player, MakeDinosaurChannel.Broken.RELEASED);
            }
            if (mode.held) startRecovery();
        }
    }
}
