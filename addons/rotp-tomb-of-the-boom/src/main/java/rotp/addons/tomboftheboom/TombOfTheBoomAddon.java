package rotp.addons.tomboftheboom;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;
import static rotp.core.powersystem.ability.controls.InputMethod.CLICK;
import static rotp.core.powersystem.ability.controls.InputMethod.HOLD;
import static rotp.core.powersystem.standpower.StandUnlockableSkill.startingAbility;
import static rotp.core.powersystem.standpower.StandUnlockableSkill.unlockableAbility;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.tomboftheboom.compat.mwp.TombMwpCompat;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(TombOfTheBoomAddon.MOD_ID)
public final class TombOfTheBoomAddon {
    public static final String MOD_ID = "rotp_tomboftheboom";
    private static final DeferredRegister<StandType> STAND_TYPES =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON =
            SOUNDS.register("tomb_of_the_boom_summon", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> UNSUMMON =
            SOUNDS.register("tomb_of_the_boom_unsummon", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> IRON_SAND =
            PARTICLES.register("iron_sand", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> BLOOD_FLECK =
            PARTICLES.register("blood_fleck", () -> new SimpleParticleType(false));
    public static final DeferredHolder<EntityType<?>, EntityType<TombStandEntity>> STAND_ENTITY =
            ENTITIES.register("tomb_of_the_boom", key -> EntityType.Builder
                    .<TombStandEntity>of(TombStandEntity::new, MobCategory.MISC)
                    .noSave().noSummon().sized(0.466F, 1.4F).clientTrackingRange(10).updateInterval(1)
                    .build(key.toString()));
    public static final DeferredHolder<StandType, EntityStandType> STAND =
            STAND_TYPES.register("tomb_of_the_boom", TombOfTheBoomAddon::createStand);
    private static final Map<TombAbility.Move, DeferredHolder<AbilityType<?>, AbilityType<TombAbility>>> MOVES =
            new EnumMap<>(TombAbility.Move.class);
    private static final DeferredHolder<AbilityType<?>, AbilityType<ChooseDisguiseAbility>> CHOOSE_DISGUISE =
            ABILITIES.register("totb_" + ChooseDisguiseAbility.ID, key -> new AbilityType<>(key, ChooseDisguiseAbility::new));

    public TombOfTheBoomAddon(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, TombConfig.SPEC);
        for (TombAbility.Move move : TombAbility.Move.values()) {
            MOVES.put(move, ABILITIES.register("totb_" + move.key,
                    key -> new AbilityType<>(key, (type, abilityId) -> new TombAbility(type, abilityId, move))));
        }
        ABILITIES.register(bus);
        ENTITIES.register(bus);
        PARTICLES.register(bus);
        SOUNDS.register(bus);
        STAND_TYPES.register(bus);
        bus.addListener(TombOfTheBoomAddon::registerAttributes);
        Blood.register(bus);
        SandTrail.register(bus);
        Magnetism.register(bus);
        Iron.register(bus);
        bus.addListener((FMLConstructModEvent event) -> event.enqueueWork(() -> SandProjectile.register(bus)));
        Blademail.register(bus);
        Disguise.register(bus);
        if (ModList.get().isLoaded("rotp_mwp")) {
            TombMwpCompat.register();
        }
        if (ModList.get().isLoaded("rotp_anubis")) {
            bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(AnubisBond::register));
        }
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(STAND_ENTITY.get(), StandEntity.createAttributes().build());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static boolean hasStand(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.getPowerType() == STAND.get();
    }

    private static EntityStandType createStand(ResourceLocation id) {
        MovesetBuilder moves = new MovesetBuilder().addManualControl()
                .addAbility("guard", ModStandAbilities.GUARD,
                        guard -> guard.standAutoSummonMode(StandEntityAbility.AutoSummonMode.FULL));
        MOVES.forEach((move, type) -> moves.addAbility(move.key, type));
        moves.addAbility(ChooseDisguiseAbility.ID, CHOOSE_DISGUISE);
        // SHIFT is the core's remappable Variation modifier (ClientInputBind).
        InputKey.Modifier variation = InputKey.Modifier.SHIFT;
        for (String scheme : new String[] {"hotbar", "keybinds"}) {
            moves.makeControlScheme(scheme)
                    .bind("slash", CLICK, InputKey.LMB)
                    .bind("absorb_iron", HOLD, InputKey.LMB)
                    .bind("guard", HOLD, InputKey.RMB)
                    .bind("guard_disassemble", HOLD, InputKey.RMB.withModifier(variation))
                    .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                    .addToHotbar("entity_magnets", 0, CLICK)
                    .addToHotbar("sand_projectiles", 0, CLICK)
                    .addHotbarSlotVariation("blood_volley", "sand_projectiles", variation, CLICK)
                    .addToHotbar("magnify_particles", 0, CLICK)
                    .addHotbarSlotVariation("cancel_magnify_particles", "magnify_particles", variation, CLICK)
                    .addToHotbar("magnet_binding", 0, CLICK)
                    .addHotbarSlotVariation("ground_pin", "magnet_binding", variation, CLICK)
                    .addToHotbar("blademail", 0, CLICK)
                    .addHotbarSlotVariation("blademail_self", "blademail", variation, CLICK)
                    .addToHotbar("chase_target", 0, CLICK)
                    .addToHotbar("disguise", 0, CLICK)
                    .addHotbarSlotVariation(ChooseDisguiseAbility.ID, "disguise", variation, CLICK)
                    .addToHotbar("projectile_magnets", 0, CLICK)
                    .addToHotbar("blood_letting", 0, CLICK)
                    .finalizeControlScheme();
        }
        moves.addSkill(startingAbility("manual_control"))
                .addSkill(new StandUnlockableSkill("item_use").setIsStartingSkill())
                .addSkill(startingAbility("slash"))
                .addSkill(startingAbility("absorb_iron").withAbility("absorb_iron_from_item"))
                .addSkill(startingAbility("guard"))
                .addSkill(startingAbility("sand_projectiles").withAbility("blood_volley"))
                .addSkill(startingAbility("blood_letting"))
                .addSkill(unlockableAbility("guard_disassemble", 40).prerequisiteSkill("guard"))
                .addSkill(unlockableAbility("magnify_particles", 35).withAbility("cancel_magnify_particles"))
                .addSkill(unlockableAbility("magnet_binding", 60).withAbility("ground_pin"))
                .addSkill(unlockableAbility("chase_target", 30).prerequisiteSkill("magnet_binding"))
                .addSkill(unlockableAbility("entity_magnets", 70))
                .addSkill(unlockableAbility("projectile_magnets", 35).prerequisiteSkill("entity_magnets"))
                .addSkill(new StandUnlockableSkill("projectile_share_magnetism").setExpToUnlock(45)
                        .prerequisiteSkill("entity_magnets"))
                .addSkill(unlockableAbility("disguise", 25).withAbility(ChooseDisguiseAbility.ID))
                .addSkill(unlockableAbility("blademail", 50).withAbility("blademail_self"));
        // SBR 15-19, JOJOVELLER D/C/C/B/C. Body reach follows StandInitTombOfTheBoom.
        return new EntityStandType(new StandStats.Builder().power(5).speed(8).range(6.5, 10)
                .durability(11).precision(8).build(), moves, STAND_ENTITY.get(), id)
                .standControlType(StandControlType.CLOSE_RANGE_DIRECT).manualControl(true)
                .distanceStrengthDecay(true).standDimensions(0.466F, 1.4F)
                .summonSound(() -> SUMMON).unsummonSound(() -> UNSUMMON)
                .init(stand -> stand.discStoryPartPriority = 15);
    }
}
