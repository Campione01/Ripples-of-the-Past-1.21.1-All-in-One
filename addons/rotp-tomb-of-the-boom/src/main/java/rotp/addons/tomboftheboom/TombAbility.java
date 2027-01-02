package rotp.addons.tomboftheboom;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Mob;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.entity.TargetContacts;
import rotp.core.powersystem.ability.input.AbilityInput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;

public final class TombAbility extends StandEntityAbility {
    enum Move {
        SLASH("slash", 6, 10, "slash"),
        ABSORB("absorb_iron", 0, 0, "iron_absorb"),
        OFFHAND("absorb_iron_from_item", 0, 0, "iron_absorb"),
        GRIND("guard_disassemble", 0, 0, ""),
        MARK("entity_magnets", 20, 10, "magnet_bind"),
        BLEED("blood_letting", 0, 40, "blood_letting"),
        BLOOD_VOLLEY("blood_volley", 20, 40, "blood_volley"),
        VOLLEY("sand_projectiles", 20, 30, "volley"),
        BIND("magnet_binding", 20, 10, "magnet_bind"),
        PIN("ground_pin", 20, 10, "ground_pin"),
        COAT("magnify_particles", 20, 10, "magnet_bind"),
        CLEAN("cancel_magnify_particles", 0, 0, ""),
        BLADES("blademail", 40, 120, "blademail"),
        SELF("blademail_self", 40, 120, "blademail"),
        DISGUISE("disguise", 60, 100, "disguise"),
        CHASE("chase_target", 25, 80, "chase_target"),
        CURVE("projectile_magnets", 0, 0, "");

        final String key;
        final int cost;
        final int cooldown;
        final String clip;

        Move(String key, int cost, int cooldown, String clip) {
            this.key = key;
            this.cost = cost;
            this.cooldown = cooldown;
            this.clip = clip;
        }
    }

    private final Move move;

    TombAbility(AbilityType<?> type, AbilityId id, Move move) {
        super(type, id, action -> switch (move) {
            case ABSORB, OFFHAND -> new Absorption(action, move);
            case CHASE -> new Chase(action);
            case GRIND -> new Grind(action);
            default -> new Cast(action, move);
        });
        this.move = move;
        usageGroup = AbilityUsageGroup.COMBAT;
        if (move == Move.ABSORB || move == Move.OFFHAND || move == Move.GRIND) setButtonHoldPhase(ActionPhase.PERFORM);
        cooldown(move.cooldown, 0);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return TombConfig.cost(move);
    }

    @Override
    public int getCooldownTechnical(Power<?> context) {
        return TombConfig.cooldown(move);
    }

    @Override
    public int getCooldown(Power<?> context, int heldTicks) {
        if (context instanceof StandPower power && PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(power)) {
            return 0;
        }
        return getCooldownTechnical(context);
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
        super.initActionFromConfig(action, level, user, performer);
        if (move == Move.CHASE) action.phasesLength.put(ActionPhase.PERFORM, TombConfig.CHASE_TICKS.get().floatValue());
    }

    private double reach(LivingEntity user) {
        if (move == Move.SLASH) return TombCombat.reach(user, TombConfig.slashReach());
        return TombCombat.range(user, switch (move) {
            case CHASE -> TombConfig.CHASE_RANGE.get();
            case COAT, CLEAN -> TombConfig.coatingRange();
            case BIND, PIN -> ChainConfig.range();
            case BLADES -> Math.max(ArmorConfig.bladeRange(true), ArmorConfig.bladeRange(false));
            case VOLLEY, BLOOD_VOLLEY -> VolleyConfig.range();
            case DISGUISE -> TombConfig.DISGUISE_RANGE.get();
            case MARK -> Magnetism.maxAimRange();
            default -> TombConfig.magnetRange();
        });
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        if (move == Move.GRIND && context instanceof StandPower power && !TombStandEntity.canDisassemble(power)) {
            return ConditionCheck.createNegative("not_enough_stamina");
        }
        if ((move == Move.BLEED || move == Move.BLOOD_VOLLEY)
                && !Blood.canPay(context.getUser(), move == Move.BLOOD_VOLLEY)) return ConditionCheck.NEGATIVE;
        if (move == Move.DISGUISE) {
            // DisguiseAbility explicitly checks the full cost before accepting the press.
            ConditionCheck stamina = StandAbilityStamina.check(this, context, TombConfig.cost(move), false);
            if (!stamina.isPositive()) return stamina;
            if (!Disguise.hasIron(context.getUser())) return ConditionCheck.createNegative("no_iron_armor");
        }
        return super.checkSpecificConditions(context);
    }

    @Override public boolean shouldSetCooldownOnKeyPress(InputMethod method) { return false; }
    @Override public boolean noAdheringToUserOffset(StandPower power, StandEntity stand) { return move == Move.CHASE; }
    @Override public boolean noAdheringToUserOffsetClientFallback(StandEntity stand) { return move == Move.CHASE; }

    /** Whether this is a switch and on for the user of {@code context} (null: off). The skill bar shows it on their client. */
    public boolean isOn(@Nullable Power<?> context) {
        return move == Move.CURVE && context != null && context.getUser() != null
                && Magnetism.curvesShots(context.getUser());
    }

    /** Keep the tactical choice on this one server action, never on the mob's native target. */
    public void pressMob(Mob mob, LivingEntity target) {
        FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer(Integer.BYTES));
        try {
            input.writeInt(target.getId());
            AbilityInput.keyPressMob(this, mob, input, InputMethod.CLICK);
        } finally {
            input.release();
        }
    }

    private static class Cast extends EntityActionInstance {
        private int tacticalTarget = -1;

        @Override
        public void extraClientInput(FriendlyByteBuf input) {
            if (input.readableBytes() == Integer.BYTES) tacticalTarget = input.readInt();
        }

        final Move move;

        Cast(EntityActionType ability, Move move) {
            super(ability);
            this.move = move;
        }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel) || !(performer instanceof TombStandEntity stand)) return;
            LivingEntity user = getPowerUser();
            if (user == null) return;
            TombAbility cast = (TombAbility) ability;
            double reach = cast.reach(user);
            LivingEntity target;
            Entity contact;
            if (user instanceof Mob mob && tacticalTarget != -1) {
                if (!(level().getEntity(tacticalTarget) instanceof LivingEntity chosen)
                        || !chosen.isAlive() || MobStandAI.think(mob) != MobStandAI.Think.PRESS
                        || mob.distanceTo(chosen) > reach || !mob.hasLineOfSight(chosen)) return;
                if (move == Move.BLADES) {
                    if (!CreatureBonds.relation(mob, chosen).isFriendly() || chosen.hasEffect(Blademail.EFFECT)) return;
                } else if (!TombCombat.enemy(mob, chosen)) return;
                target = chosen;
                contact = chosen;
            } else {
                ActionTarget aim = TombCombat.aim(user, stand, reach);
                target = aim.getMainEntity() instanceof LivingEntity living ? StandUtil.getStandUser(living) : null;
                contact = target == aim.getMainEntity() ? aim.getEntity() : target;
            }
            if (move == Move.MARK && (target == null || Magnetism.isMarked(user, target))) {
                Magnetism.cancelMarks(user, target);
                return;
            }
            if (move == Move.BIND && (target == null || Magnetism.bound(user, target))) {
                Magnetism.unbind(user, target);
                return;
            }
            if (!perform(stand, user, target, contact)) return;
            StandPower power = stand.getUserPower();
            float cost = move == Move.MARK && Blood.tier(user, target) > 0 ? 0 : TombConfig.cost(move);
            if (cost > 0) StandAbilityStamina.consume(ability, power, cost, false);
            if (TombConfig.cooldown(move) > 0) {
                cast.setCooldownOnUse(power);
                Move paired = switch (move) {
                    case VOLLEY -> Move.BLOOD_VOLLEY;
                    case BLOOD_VOLLEY -> Move.VOLLEY;
                    case BIND -> Move.PIN;
                    case PIN -> Move.BIND;
                    case BLADES -> Move.SELF;
                    case SELF -> Move.BLADES;
                    default -> null;
                };
                if (paired != null) power.setAbilityCooldown(paired.key, cast.getCooldown(power, -1));
            }
            String clip = move == Move.SLASH ? stand.nextClaw() : move.clip;
            if (!clip.isEmpty()) stand.animateTomb(clip, switch (move) {
                case PIN -> 14;
                case BLEED -> 12;
                case DISGUISE -> 16;
                case CHASE -> TombConfig.CHASE_TICKS.get();
                case SLASH -> 8;
                case VOLLEY, BLOOD_VOLLEY -> 9;
                case BLADES, SELF -> 12;
                default -> 18;
            });
        }

        boolean perform(TombStandEntity stand, LivingEntity user, LivingEntity target, Entity contact) {
            return switch (move) {
                case SLASH -> slash(user, stand, target, contact);
                case MARK -> target != null && Magnetism.castMark(user, target);
                case BLEED -> Blood.active(user);
                case BIND -> target != null && Magnetism.select(user, target);
                case PIN -> target != null && Magnetism.pin(user, target);
                case COAT -> target != null && Magnetism.coat(user, target);
                case CLEAN -> Magnetism.clean(user, target);
                case CURVE -> { Magnetism.toggleShots(user); yield true; }
                case VOLLEY, BLOOD_VOLLEY -> SandProjectile.volley(user,
                        user instanceof Mob && tacticalTarget != -1 ? target : null, move == Move.BLOOD_VOLLEY);
                case SELF -> Blademail.apply(user, user);
                case BLADES -> target != null
                        && user.distanceTo(target) <= TombCombat.range(user, ArmorConfig.bladeRange(Blood.tier(user, target) > 0))
                        && Blademail.apply(user, target);
                case DISGUISE -> Disguise.cast(user, target);
                case CHASE, GRIND, ABSORB, OFFHAND -> throw new IllegalStateException(move.key);
            };
        }
    }

    public static boolean slash(LivingEntity user, TombStandEntity stand, LivingEntity target) {
        return slash(user, stand, target, target);
    }

    private static boolean slash(LivingEntity user, TombStandEntity stand, LivingEntity target, Entity contact) {
        if (target == null || !TombCombat.hit(user, target, contact, (float) (TombConfig.SLASH_DAMAGE.get() * stand.rangeEfficiency))) return false;
        Magnetism.touch(user, target);
        Blood.smear(user, target);
        if (user.level() instanceof ServerLevel level) {
            level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), target.getX(), target.getY(0.6),
                    target.getZ(), 9, 0.16, 0.16, 0.16, 0.04);
            level.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.65F, 1.35F);
        }
        return true;
    }

    static final class Grind extends EntityActionInstance {
        Grind(EntityActionType ability) { super(ability); }

        @Override public boolean isHoldTypeStandAction() { return true; }
        @Override public void onButtonStopHold() { endGuard(); startRecovery(); }
        @Override public void onActionCleared(EntityActionInstance next) { endGuard(); }

        @Override
        public void actionPerformStart() {
            if (!(performer instanceof TombStandEntity stand) || stand.level().isClientSide()) return;
            StandPower power = stand.getUserPower();
            if (power == null || !TombStandEntity.canDisassemble(power)) {
                exhaust();
                return;
            }
            stand.setDisassembly(true);
        }

        void exhaust() {
            // Release only the press that started this guard. A different held ability must survive.
            LivingEntity user = getPowerUser();
            if (user != null) {
                user.getExistingData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT)
                        .flatMap(input -> input.heldKeys.values().stream()
                                .filter(held -> held.action == this && held.generation > 0).findFirst())
                        .ifPresent(held -> AbilityInput.keyReleaseFromNetwork(held.keyId, user, held.generation));
            }
            if (!isOver()) onButtonStopHold();
        }

        private void endGuard() {
            if (performer instanceof TombStandEntity stand && !stand.level().isClientSide() && stand.disassembling()) {
                stand.setDisassembly(false);
            }
        }
    }

    private static final class Absorption extends EntityActionInstance {
        private final Move source;

        Absorption(EntityActionType ability, Move source) {
            super(ability);
            this.source = source;
        }

        @Override public boolean isHoldTypeStandAction() { return true; }
        @Override public void onButtonStopHold() { startRecovery(); }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM || !(level() instanceof ServerLevel)
                    || !(performer instanceof TombStandEntity stand) || getPowerUser() == null) return;
            LivingEntity user = getPowerUser();
            int tick = (int) getPhaseTick();
            ActionTarget aim = source == Move.OFFHAND ? ActionTarget.EMPTY : TombCombat.aim(user, stand,
                    TombCombat.reach(user, IronConfig.reach()));
            LivingEntity target = aim.getMainEntity() instanceof LivingEntity living ? StandUtil.getStandUser(living) : null;
            if (Iron.absorb(user, target, aim.getBlockPos(), tick) && !stand.tombAnimation().equals("iron_absorb")) {
                stand.animateTomb("iron_absorb", 18);
            }
        }
    }

    static final class Chase extends Cast {
        private LivingEntity quarry;
        private final Set<UUID> caught = new HashSet<>();

        Chase(EntityActionType ability) { super(ability, Move.CHASE); }

        @Override
        boolean perform(TombStandEntity stand, LivingEntity user, LivingEntity target, Entity contact) {
            quarry = target;
            if (!stand.isManuallyControlled() && quarry == null) {
                startRecovery();
                return false;
            }
            stand.setChaseReach(!stand.isManuallyControlled());
            stand.stopRetraction();
            return true;
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM || getPhaseTick() < 1 || !(level() instanceof ServerLevel level)
                    || !(performer instanceof TombStandEntity stand) || getPowerUser() == null) return;
            LivingEntity user = getPowerUser();
            boolean manual = stand.isManuallyControlled();
            if (!manual) {
                if (quarry == null || !eligible(stand, user, quarry)) {
                    quarry = TargetContacts.ownerIntersects(level,
                            user.getBoundingBox().inflate(TombCombat.range(user, TombConfig.CHASE_RANGE.get())),
                            stand.position(), e -> e instanceof LivingEntity living && eligible(stand, user, living)).stream()
                            .map(hit -> (LivingEntity) hit.owner())
                            .min(Comparator.comparingDouble((LivingEntity e) -> stand.distanceToSqr(e))).orElse(null);
                }
                if (quarry == null) {
                    startRecovery();
                    return;
                }
                Vec3 delta = quarry.position().subtract(stand.position());
                double stride = TombConfig.CHASE_SPEED.get() * user.getAttributeValue(Attributes.MOVEMENT_SPEED);
                stand.move(MoverType.SELF, delta.normalize().scale(Math.min(delta.length(), stride)));
                stand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, quarry.getEyePosition());
            }
            SandTrail.leave(user, stand);
            var caughtHit = TargetContacts.partContacts(level, stand.getBoundingBox().inflate(TombCombat.reach(user,
                            TombConfig.CATCH_RANGE.get() + TombConfig.BLOOD_CATCH.get())), stand.position(),
                    (part, body) -> body instanceof LivingEntity living && (manual || living == quarry)
                            && eligible(stand, user, living) && touches(stand, user, living, part))
                    .stream().findFirst().orElse(null);
            if (caughtHit != null) {
                quarry = (LivingEntity) caughtHit.owner();
                caught.add(quarry.getUUID());
                Magnetism.lash(user, quarry, stand);
                TombCombat.hit(user, quarry, caughtHit.contact(), TombConfig.CATCH_DAMAGE.get().floatValue());
                quarry = null;
            }
            else if (manual) quarry = null;
        }

        private boolean touches(TombStandEntity stand, LivingEntity user, LivingEntity other, Entity contact) {
            double width = TombConfig.CATCH_RANGE.get() + (Blood.tier(user, other) > 0 ? TombConfig.BLOOD_CATCH.get() : 0);
            return stand.getBoundingBox().inflate(TombCombat.reach(user, width)).intersects(contact.getBoundingBox());
        }

        private boolean eligible(TombStandEntity stand, LivingEntity user, LivingEntity other) {
            return other != user && !(other instanceof StandEntity) && other.isAlive() && other.level() == user.level()
                    && other.distanceTo(user) <= TombCombat.range(user, TombConfig.CHASE_RANGE.get())
                    && !caught.contains(other.getUUID()) && stand.canAttackEntity(other);
        }

        @Override
        public void onActionCleared(EntityActionInstance next) {
            if (performer instanceof TombStandEntity stand && !stand.level().isClientSide()) {
                stand.setChaseReach(false);
                stand.animateTomb("", 0);
            }
        }
    }
}
