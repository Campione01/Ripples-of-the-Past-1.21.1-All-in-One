package rotp.addons.lonesomeme;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.EnumMap;
import java.util.Map;

import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import rotp.addons.lonesomeme.compat.mwp.LonesomeMeMwpCompat;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.lonesomeme.arm.ArmInputPayload;
import rotp.addons.lonesomeme.arm.RopeArmEntity;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.rope.RopeBindEffect;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.stand.StandUserSize;
import rotp.core.core.JojoRegistries;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(LonesomeMeAddon.MOD_ID)
public final class LonesomeMeAddon {
    public static final String MOD_ID = "rotp_lonesomeme";
    private static final String NETWORK_VERSION = "1";
    private static final ResourceLocation STAND_ID = id("oh_lonesome_me");
    private static final double MIN_TRAVEL_ROPE = 2.5;
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.DoubleValue LENGTH;
    private static final ModConfigSpec.DoubleValue THROW_VELOCITY;
    private static final ModConfigSpec.DoubleValue REEL_SPEED;
    private static final ModConfigSpec.DoubleValue TRAVEL_SPEED;
    private static final ModConfigSpec.IntValue BIND_DURATION;
    private static final ModConfigSpec.DoubleValue ARM_REACH;

    static {
        ModConfigSpec.Builder config = new ModConfigSpec.Builder();
        config.push("rope");
        LENGTH = config.comment("Total length of the rope the user has, in blocks (what is let out is subtracted on the HUD)")
                .defineInRange("totalRopeLength", 100.0, 4.0, 512.0);
        THROW_VELOCITY = config.comment("Initial speed of the thrown rope, blocks per tick (a snowball is 1.5)")
                .defineInRange("throwVelocity", 1.6, 0.5, 6.0);
        REEL_SPEED = config.comment("Speed of the rope being reeled in, blocks per tick")
                .defineInRange("reelSpeed", 2.0, 0.2, 8.0);
        config.pop().push("bodyTravel");
        TRAVEL_SPEED = config.comment("Speed of the body parts moving along the rope, blocks per tick")
                .defineInRange("bodyTravelSpeed", 1.2, 0.2, 4.0);
        config.pop().push("bind");
        BIND_DURATION = config.comment("Duration of the bind effect, ticks")
                .defineInRange("bindDuration", 200, 20, 72000);
        config.pop().push("ropeArm");
        ARM_REACH = config.comment("Reach of the detached arm (from the rope end), blocks")
                .defineInRange("armReach", 4.5, 1.0, 16.0);
        config.pop();
        SPEC = config.build();
    }

    // Donor order: the four left-hotbar actions, then the two right-hotbar ones.
    public enum Move {
        THROW_ROPE("throw_rope", 30, 20),
        BIND_TARGET("bind_target", 60, 40),
        BODY_TRAVEL("body_travel", 40, 50),
        REEL_IN("reel_in", 10, 0),
        ROPE_ARM("rope_arm", 10, 10),
        ARM_VIEW("arm_view", 5, 0);

        final String id;
        final int cooldown;
        final float stamina;

        Move(String id, int cooldown, float stamina) {
            this.id = "lonesome_me_" + id;
            this.cooldown = cooldown;
            this.stamina = stamina;
        }
    }

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<EntityCustomEffectType<?>> EFFECTS =
            DeferredRegister.create(JojoRegistries.STAND_EFFECTS_REG, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);

    /**
     * The arms of one world, on each side its own: an unsaved attachment, which ends with its world. The arms come and go by
     * themselves. By identity, as to the game two entities with one id are the same.
     */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ReferenceLinkedOpenHashSet<RopeArmEntity>>> ARMS =
            ATTACHMENTS.register("arms", () -> AttachmentType.builder(() -> new ReferenceLinkedOpenHashSet<RopeArmEntity>()).build());

    public static final DeferredHolder<EntityType<?>, EntityType<LonesomeRopeEntity>> ROPE =
            ENTITIES.register("lonesome_rope", key -> EntityType.Builder
                    .<LonesomeRopeEntity>of(LonesomeRopeEntity::new, MobCategory.MISC)
                    .sized(0.3F, 0.3F).clientTrackingRange(10).updateInterval(1).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<RopeArmEntity>> ARM =
            ENTITIES.register("rope_arm", key -> EntityType.Builder
                    .<RopeArmEntity>of(RopeArmEntity::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F).noSave().noSummon()
                    .clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build(key.toString()));
    public static final DeferredHolder<EntityCustomEffectType<?>, EntityCustomEffectType<RopeBindEffect>> ROPE_BIND =
            EFFECTS.register("rope_bind", key -> new EntityCustomEffectType<>(key, RopeBindEffect::new));
    public static final DeferredHolder<EntityCustomEffectType<?>, EntityCustomEffectType<BodyTravelEffect>> BODY_TRAVEL =
            EFFECTS.register("body_travel", key -> new EntityCustomEffectType<>(key, BodyTravelEffect::new));

    private static final Map<Move, DeferredHolder<AbilityType<?>, AbilityType<RopeAction>>> MOVES =
            new EnumMap<>(Move.class);

    static {
        for (Move move : Move.values()) {
            MOVES.put(move, ABILITIES.register(move.id,
                    key -> new AbilityType<>(key, (type, id) -> new RopeAction(type, id, move))));
        }
    }

    public static final DeferredHolder<StandType, NoSummonStandType> STAND =
            STANDS.register("oh_lonesome_me", LonesomeMeAddon::createStand);

    public LonesomeMeAddon(IEventBus bus, ModContainer container) {
        if (!RotpAddonApi.supportsAbi(1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_RESOURCE_NAMESPACE_V1)) {
            throw new IllegalStateException("Oh! Lonesome Me needs ROTP addon ABI 1 and namespaced ability resources.");
        }
        ATTACHMENTS.register(bus);
        ENTITIES.register(bus);
        EFFECTS.register(bus);
        ABILITIES.register(bus);
        STANDS.register(bus);
        bus.addListener(LonesomeMeAddon::registerPayloads);
        if (ModList.get().isLoaded("rotp_mwp")) {
            LonesomeMeMwpCompat.register();
        }
        container.registerConfig(ModConfig.Type.COMMON, SPEC);
        LivingHandUseBlockers.registerItemUse(id("rope"), LonesomeEvents::cannotUseItem);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(NETWORK_VERSION).playToServer(ArmInputPayload.TYPE, ArmInputPayload.STREAM_CODEC,
                ArmInputPayload::handle);
    }

    private static NoSummonStandType createStand(ResourceLocation id) {
        MovesetBuilder moveset = new MovesetBuilder();
        for (Move move : Move.values()) {
            moveset.addAbility(move.id, MOVES.get(move));
            moveset.addSkill(StandUnlockableSkill.startingAbility(move.id));
        }
        // No LMB/RMB templates: with no Stand body the mouse buttons are the body's, and while the arm is out its
        // attack and use keys. A template there threw a new rope (and lost the arm) on the click meant to mine.
        var bar = moveset.makeControlScheme("hotbar")
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL);
        for (Move move : Move.values()) {
            bar.addToHotbar(move.id, 0, InputMethod.CLICK);
        }
        bar.finalizeControlScheme().makeControlScheme("keybinds")
                .finalizeControlScheme();
        // Donor InitStands: tier 3, power 4, speed 6, range 24, durability 6, precision 8, a phenomenon with no body.
        return new NoSummonStandType(new StandStats.Builder().power(4).speed(6)
                .range(24, 24).durability(6).precision(8).build(), moveset, id);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static boolean ownsStand(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.hasPower() && STAND_ID.equals(power.getPowerType().getId());
    }

    // The rope is the user's own body, so a smaller body has less of it.
    public static double totalRopeLength(LivingEntity user) {
        return LENGTH.get() * StandUserSize.stand(user).rangeScale();
    }
    public static double throwVelocity() { return THROW_VELOCITY.get(); }
    public static double reelSpeed() { return REEL_SPEED.get(); }
    public static double bodyTravelSpeed() { return TRAVEL_SPEED.get(); }
    public static int bindDuration() { return BIND_DURATION.get(); }
    public static double armReach(LivingEntity user) {
        return ARM_REACH.get() * StandUserSize.stand(user).reachScale();
    }

    private static ConditionCheck conditions(LivingEntity user, Move move) {
        switch (move) {
            case BODY_TRAVEL -> {
                var rope = LonesomeRopeEntity.getAttachedRope(user);
                if (rope == null) return ConditionCheck.createNegative("lonesome_me_no_rope");
                if (rope.getRopeLength() < MIN_TRAVEL_ROPE) return ConditionCheck.createNegative("lonesome_me_rope_too_short");
            }
            case REEL_IN -> {
                var rope = LonesomeRopeEntity.getRopeOf(user);
                if (rope == null || rope.isRetracting()) return ConditionCheck.createNegative("lonesome_me_no_rope_out");
            }
            case ROPE_ARM -> {
                if (!(user instanceof Player)) return ConditionCheck.NEGATIVE;
                if (RopeArmEntity.getArmOf(user) == null && LonesomeRopeEntity.getAttachedRope(user) == null) {
                    return ConditionCheck.createNegative("lonesome_me_no_rope");
                }
            }
            case ARM_VIEW -> {
                var arm = RopeArmEntity.getArmOf(user);
                if (arm == null || arm.isReturning()) return ConditionCheck.createNegative("lonesome_me_no_arm");
            }
            default -> {}
        }
        return ConditionCheck.POSITIVE;
    }

    public static boolean performForCreature(LivingEntity user, Move move) {
        if (!(user instanceof Mob creature) || user.level().isClientSide() || !ownsStand(user)
                || BodyTravelEffect.isTravelling(user) || !conditions(user, move).isPositive()) {
            return false;
        }
        var target = creature.getTarget();
        if (move == Move.BIND_TARGET) {
            var rope = LonesomeRopeEntity.getAttachedRope(user);
            return target != null && (rope != null && rope.getEntityAttachedTo() == target
                    ? rope.bindAttachedTarget() : LonesomeRopeEntity.throwCreatureRope(creature, target));
        }
        if (move == Move.BODY_TRAVEL) {
            var rope = LonesomeRopeEntity.getAttachedRope(user);
            return rope != null && target != null && rope.getEntityAttachedTo() == target
                    && RopeBindEffect.isBoundTo(target, rope)
                    && BodyTravelEffect.beginCreatureDodge(creature, rope.getStartPos(1.0F), rope.getEndPos(1.0F));
        }
        return perform(user, move);
    }

    private static boolean perform(LivingEntity user, Move move) {
        return switch (move) {
            case THROW_ROPE -> LonesomeRopeEntity.throwRope(user, false);
            case BIND_TARGET -> {
                var anchor = LonesomeRopeEntity.getAttachedRope(user);
                yield anchor != null && anchor.getEntityAttachedTo() != null
                        ? anchor.bindAttachedTarget() : LonesomeRopeEntity.throwRope(user, true);
            }
            case REEL_IN -> {
                var rope = LonesomeRopeEntity.getRopeOf(user);
                yield rope != null && rope.startReeling();
            }
            case BODY_TRAVEL -> {
                var rope = LonesomeRopeEntity.getAttachedRope(user);
                if (rope == null || rope.getRopeLength() < MIN_TRAVEL_ROPE) yield false;
                var line = rope.getLine();
                var target = rope.getEntityAttachedTo();
                var block = rope.getBlockPosAttachedTo();
                var face = rope.getAttachFace();
                ConditionCheck admission;
                if (target != null) admission = BodyTravelEffect.begin(user, line, target, bodyTravelSpeed());
                else if (block.isPresent() && face != null) {
                    admission = BodyTravelEffect.begin(user, line, block.get(), face, bodyTravelSpeed());
                }
                else yield false;
                if (!admission.isPositive()) {
                    ConditionCheck.sendActionFailedMessage(null, admission, user);
                    yield false;
                }
                var arm = RopeArmEntity.getArmOf(user);
                if (arm != null) arm.beginReturn();
                yield true;
            }
            case ROPE_ARM -> {
                boolean spawning = RopeArmEntity.getArmOf(user) == null;
                boolean done = RopeArmEntity.toggle(user);
                if (done && spawning) {
                    user.level().playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.WOOL_BREAK,
                            SoundSource.PLAYERS, 1.0F, 1.4F);
                }
                yield done;
            }
            case ARM_VIEW -> {
                var arm = RopeArmEntity.getArmOf(user);
                yield arm != null && arm.toggleViewing();
            }
        };
    }

    private static final class RopeAction extends Ability {
        private final Move move;

        private RopeAction(AbilityType<?> type, AbilityId id, Move move) {
            super(type, id);
            this.move = move;
            cooldown(0, move.cooldown, 0);
        }

        @Override
        public float getStaminaCost(Power<?> context) {
            return move.stamina;
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            LivingEntity user = context.getUser();
            if (user != null) {
                if (BodyTravelEffect.isTravelling(user)) return ConditionCheck.NEGATIVE;
                ConditionCheck own = conditions(user, move);
                if (!own.isPositive()) return own;
            }
            return super.checkSpecificConditions(context);
        }

        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState state) {
            if (!level.isClientSide() && method == InputMethod.CLICK && ownsStand(user)
                    && !BodyTravelEffect.isTravelling(user) && perform(user, move)) {
                if (move.stamina > 0) StandAbilityStamina.consume(this, StandPower.get(user), move.stamina, false);
                state.isActionSuccess = true;
            }
            return null;
        }
    }
}
