package rotp.addons.twentiethcenturyboy;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twentiethcenturyboy.compat.mwp.TwentyMwpCompat;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

@Mod(TwentiethCenturyBoyAddon.MOD_ID)
public final class TwentiethCenturyBoyAddon {
    public static final String MOD_ID = "rotp_20thcenturyboy";
    static final String DEFENSE = "20thcb_defense";
    static final String ANCHOR = "anchor_lock";

    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
    static final DeferredHolder<AttachmentType<?>, AttachmentType<DefenseState>> STATE =
            ATTACHMENTS.register("stance", () -> AttachmentType.builder(DefenseState::new).build());

    static final DeferredHolder<AttachmentType<?>, AttachmentType<CompoundTag>> WRITES =
            ATTACHMENTS.register("ground_writes", () -> AttachmentType.builder(() -> new CompoundTag())
                    .serialize(CompoundTag.CODEC).build());

    static final DeferredHolder<SoundEvent, SoundEvent> REDIRECT =
            SOUNDS.register("twenty_redirect", SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent, SoundEvent> RICOCHET =
            SOUNDS.register("twenty_redirect_projectile", SoundEvent::createVariableRangeEvent);
    private static final DeferredHolder<SoundEvent, SoundEvent> SUMMON =
            SOUNDS.register("stand_summon", SoundEvent::createVariableRangeEvent);
    private static final DeferredHolder<SoundEvent, SoundEvent> RECALL =
            SOUNDS.register("stand_unsummon", SoundEvent::createVariableRangeEvent);

    private static final DeferredHolder<AbilityType<?>, AbilityType<BraceAbility>> BRACE =
            ABILITIES.register(DEFENSE, key -> new AbilityType<>(key, BraceAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<BraceAbility>> LOCK =
            ABILITIES.register(ANCHOR, key -> new AbilityType<>(key, BraceAbility::new));
    public static final DeferredHolder<StandType, StandType> STAND =
            STANDS.register("twenty_century_boy", Armor::new);

    public TwentiethCenturyBoyAddon(IEventBus bus) {
        if (ModList.get().isLoaded("rotp_mwp")) {
            TwentyMwpCompat.register();
        }
        SOUNDS.register(bus);
        ABILITIES.register(bus);
        STANDS.register(bus);
        ATTACHMENTS.register(bus);
        bus.addListener(DefenseState::register);
        bus.addListener(TwentiethCenturyBoyAddon::setup);
        PowerEffectImmunity.register(AnchorLock.ID, 0, new AnchorLock());
        StasisWard.register();
        LivingHandUseBlockers.register(id("brace"), (user, hand) -> locked(user));
        AbilityRefusals.register(id("brace"), (ability, power, user) ->
                !(ability instanceof BraceAbility) && locked(user) ? BraceAbility.refuse("immobile") : null, true);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            if (ModList.get().isLoaded("rotp_t")) {
                SpinPause.register();
            }
            if (RotpAddonApi.supportsAbi(1) && RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_OVERWRITE_PROVIDERS_V1)) {
                for (var provider : LivingOverwrite.values()) {
                    OverwriteProviders.register(MOD_ID, provider.handler, provider);
                }
                OverwriteProviders.register(MOD_ID, ConductionZone.HANDLER, new ConductionZone());
            }
        });
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static boolean worn(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null && (state.hasSuitWrite(user) || state.worn && !groundBanned(user));
    }

    public static boolean defending(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null && (state.activeMode(user).equals("stasis")
                || (state.hasSuitWrite(user) || state.worn && !groundBanned(user)
                        && user.level().getGameTime() >= state.protectedAt)
                && (user.isInWater() || supported(user)));
    }

    public static boolean anchored(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null && (state.anchored && mobileSpeed(user) == 0 || fixedByWrite(user));
    }

    public static double mobileSpeed(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null && state.activeMode(user).equals("mobile") ? state.speed : 0;
    }

    public static boolean movementLocked(LivingEntity user) {
        return locked(user) && mobileSpeed(user) == 0;
    }

    public static boolean fixedByWrite(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null && switch (state.activeMode(user)) {
            case "kneel", "stasis" -> true;
            default -> false;
        };
    }

    public static boolean groundBanned(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null && state.activeMode(user).equals("release");
    }

    static boolean stripped(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null && state.activeMode(user).equals("strip");
    }

    public static int defenseTicks(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        if (state == null) {
            return 0;
        }
        if (state.hasSuitWrite(user)) {
            return (int) Math.max(0, GroundLayers.now(user) - state.writeStart);
        }
        long now = state.worn ? user.level().getGameTime() : state.releaseEnd - 5;
        return (int) Math.max(0, now - state.started);
    }

    public static int releaseTicks(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null ? (int) Math.max(0, state.releaseEnd - user.level().getGameTime()) : 0;
    }

    public static int impactTicks(LivingEntity user) {
        DefenseState state = DefenseState.find(user);
        return state != null ? (int) Math.max(0, state.impactEnd - user.level().getGameTime()) : 0;
    }

    public static boolean locked(LivingEntity user) {
        return worn(user) || releaseTicks(user) > 0;
    }

    // A falling user can fold into the pose, but has no conductor until water or a supporting surface.
    static boolean supported(LivingEntity user) {
        var feet = user.getBoundingBox().setMaxY(user.getY() + 0.001).move(0, -0.001, 0);
        return user.level().getBlockCollisions(user, feet).iterator().hasNext();
    }

    private static MovesetBuilder moves() {
        return new MovesetBuilder()
                .addAbility(DEFENSE, BRACE)
                .addAbility(ANCHOR, LOCK)
                .makeControlScheme("hotbar")
                    .bind(DEFENSE, InputMethod.CLICK, InputKey.RMB)
                    .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                    .addToHotbar(ANCHOR, 0, InputMethod.HOLD)
                .finalizeControlScheme()
                .addSkill(StandUnlockableSkill.startingAbility(DEFENSE))
                .addSkill(StandUnlockableSkill.startingAbility(ANCHOR));
    }

    private static final class Armor extends StandType {
        Armor(ResourceLocation key) {
            // JOJOVELLER: None/C/None/A/D. The core floors range stats at one even for a bodyless Stand.
            super(new StandStats(0, 10, 0, 0, 14, 5), moves(), key);
            nonEntityStandControlPolicy(StandControlType.PHENOMENON, false, false);
            discStoryPartPriority = 52;
            summonSound(() -> SUMMON);
            unsummonSound(() -> RECALL);
        }

        @Override
        public StandTypePersistentData newDataInstance() {
            return ModList.get().isLoaded("rotp_mwp") ? TwentyMwpCompat.newData(this) : super.newDataInstance();
        }

        @Override
        protected float getBaseStaminaRegen(StandPower power) {
            return power.isSummoned() ? 0 : super.getBaseStaminaRegen(power) / 4;
        }

        @Override
        public boolean summon(LivingEntity user, StandPower power) {
            // MWP prepares an ordinary Stand every tick it has a target. Only the tactic requests a kneel.
            if (user instanceof Mob mob && !user.level().isClientSide()
                    && ModList.get().isLoaded("rotp_mwp") && !TwentyMwpCompat.shouldSummon(mob, power)) {
                return false;
            }
            if (groundBanned(user) || fixedByWrite(user) || releaseTicks(user) > 0 || !super.summon(user, power)) {
                return false;
            }
            if (!user.level().isClientSide()) {
                DefenseState.enter(user);
            }
            return true;
        }

        @Override
        public void unsummon(LivingEntity user, StandPower power) {
            if (!fixedByWrite(user)) {
                super.unsummon(user, power);
            }
        }

        @Override
        public void forceUnsummon(LivingEntity user, StandPower power) {
            if (power.isSummoned() && !user.level().isClientSide()) {
                DefenseState.release(user);
            }
            super.forceUnsummon(user, power);
        }
    }
}
