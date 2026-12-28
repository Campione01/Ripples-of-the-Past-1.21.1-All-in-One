package rotp.addons.inasilentway.construct;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;

public final class ConstructAbilities {
    public static final String DEFLECT = "whoosh_deflect";
    public static final String PLATFORM = "whoosh_platform";
    public static final String HOMUNCULUS = "sound_homunculus";

    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, InASilentWayAddon.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, InASilentWayAddon.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, InASilentWayAddon.MOD_ID);

    static final Supplier<AttachmentType<ActiveConstructs>> ACTIVE = ATTACHMENTS.register(
            "active_constructs", () -> AttachmentType.builder(ActiveConstructs::new).build());

    public static final Supplier<EntityType<KanaConstruct>> KANA = ENTITIES.register(
            "kana_construct", key -> EntityType.Builder.<KanaConstruct>of(KanaConstruct::new, MobCategory.MISC)
                    .noSave().noSummon().fireImmune().sized(KanaConstruct.SIZE, KanaConstruct.THICKNESS)
                    .clientTrackingRange(8).updateInterval(1).build(key.toString()));
    public static final Supplier<EntityType<SoundHomunculus>> CHASER = ENTITIES.register(
            HOMUNCULUS, key -> EntityType.Builder.<SoundHomunculus>of(SoundHomunculus::new, MobCategory.MISC)
                    .noSave().noSummon().fireImmune().sized(0.5F, 0.5F)
                    .clientTrackingRange(8).updateInterval(1).build(key.toString()));

    private static final Supplier<AbilityType<ConstructAbility>> SHIELD_MOVE =
            move(DEFLECT, ConstructAbility.Mode.DEFLECT);
    private static final Supplier<AbilityType<ConstructAbility>> STEP_MOVE =
            move(PLATFORM, ConstructAbility.Mode.PLATFORM);
    private static final Supplier<AbilityType<ConstructAbility>> CHASE_MOVE =
            move(HOMUNCULUS, ConstructAbility.Mode.HOMUNCULUS);

    private ConstructAbilities() {}

    private static Supplier<AbilityType<ConstructAbility>> move(String name, ConstructAbility.Mode mode) {
        return ABILITIES.register(name, key -> new AbilityType<>(key,
                (type, id) -> new ConstructAbility(type, id, mode)));
    }

    public static void register(IEventBus modBus) {
        ABILITIES.register(modBus);
        ENTITIES.register(modBus);
        ATTACHMENTS.register(modBus);
    }

    public static void addTo(MovesetBuilder builder) {
        builder.addAbility(DEFLECT, SHIELD_MOVE)
                .addAbility(PLATFORM, STEP_MOVE)
                .addAbility(HOMUNCULUS, CHASE_MOVE);
    }
}
