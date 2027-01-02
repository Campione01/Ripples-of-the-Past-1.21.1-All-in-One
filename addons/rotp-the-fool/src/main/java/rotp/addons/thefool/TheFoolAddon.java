package rotp.addons.thefool;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.EnumMap;
import java.util.Map;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.thefool.FoolSandAbility.Move;
import rotp.addons.thefool.FoolToggleAbility.Kind;
import rotp.addons.thefool.block.SandConstructBlock;
import rotp.addons.thefool.entity.SandBulletEntity;
import rotp.addons.thefool.entity.SandCloneEntity;
import rotp.addons.thefool.entity.SandSpikeEntity;
import rotp.addons.thefool.network.SandSyncPayload;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.damage.LateDefences;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(TheFoolAddon.MOD_ID)
public final class TheFoolAddon {
    public static final String MOD_ID = "rotp_the_fool";
    public static final float WIDTH = 0.6F;
    public static final float HEIGHT = 1.4F;

    private static final DeferredRegister<AbilityType<?>> ABILITIES = DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<StandType> STANDS = DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);

    public static final DeferredHolder<AbilityType<?>, AbilityType<FoolPunchAbility>> FOOL_PUNCH =
            ABILITIES.register("the_fool_punch", key -> new AbilityType<>(key, FoolPunchAbility::new));
    public static final DeferredHolder<AbilityType<?>, AbilityType<FoolHeavyPunchAbility>> FOOL_HEAVY_PUNCH =
            ABILITIES.register("the_fool_heavy_punch", key -> new AbilityType<>(key, FoolHeavyPunchAbility::new));
    public static final DeferredHolder<AbilityType<?>, AbilityType<FoolChargedHeavyAbility>> FOOL_HEAVY_CHARGED =
            ABILITIES.register("the_fool_heavy_charged", key -> new AbilityType<>(key, FoolChargedHeavyAbility::new));
    private static final Map<Move, DeferredHolder<AbilityType<?>, AbilityType<FoolSandAbility>>> MOVES = new EnumMap<>(Move.class);
    private static final Map<Kind, DeferredHolder<AbilityType<?>, AbilityType<FoolToggleAbility>>> TOGGLES = new EnumMap<>(Kind.class);
    static {
        for (Move move : Move.values()) {
            MOVES.put(move, ABILITIES.register(move.id, key -> new AbilityType<>(key, (type, id) -> new FoolSandAbility(type, id, move))));
        }
        for (Kind kind : Kind.values()) {
            TOGGLES.put(kind, ABILITIES.register(kind.id, key -> new AbilityType<>(key, (type, id) -> new FoolToggleAbility(type, id, kind))));
        }
    }

    public static final DeferredBlock<SandConstructBlock> SAND_CONSTRUCT =
            BLOCKS.register("sand_construct", () -> new SandConstructBlock(SandConstructBlock.defaultProperties()));

    public static final DeferredHolder<EntityType<?>, EntityType<TheFoolEntity>> ENTITY =
            ENTITIES.register("the_fool", key -> EntityType.Builder.<TheFoolEntity>of(TheFoolEntity::new, MobCategory.MISC)
                    .noSave().noSummon().sized(WIDTH, HEIGHT).clientTrackingRange(32).updateInterval(2).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<SandBulletEntity>> SAND_BULLET =
            ENTITIES.register("sand_bullet", key -> EntityType.Builder.<SandBulletEntity>of(SandBulletEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).noSummon().fireImmune().clientTrackingRange(8).updateInterval(1).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<SandSpikeEntity>> SAND_SPIKE =
            ENTITIES.register("sand_spike", key -> EntityType.Builder.<SandSpikeEntity>of(SandSpikeEntity::new, MobCategory.MISC)
                    .sized(0.8F, 1.6F).noSummon().fireImmune().clientTrackingRange(8).updateInterval(2).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<SandCloneEntity>> SAND_CLONE =
            ENTITIES.register("sand_clone", key -> EntityType.Builder.<SandCloneEntity>of(SandCloneEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F).noSummon().clientTrackingRange(8).build(key.toString()));

    public static final DeferredHolder<StandType, TheFoolStandType> STAND = STANDS.register("the_fool", TheFoolAddon::createStand);

    public TheFoolAddon(IEventBus bus, ModContainer container) {
        if (!RotpAddonApi.supportsAbi(1) || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_RESOURCE_NAMESPACE_V1)) {
            throw new IllegalStateException("The Fool requires ROTP addon ABI 1 and namespaced ability resources.");
        }
        ABILITIES.register(bus);
        STANDS.register(bus);
        ENTITIES.register(bus);
        BLOCKS.register(bus);
        bus.addListener(TheFoolAddon::registerAttributes);
        bus.addListener(TheFoolAddon::registerPayloads);
        LateDefences.register(id("sand_armor"), TheFoolEvents::pastArmor);
        container.registerConfig(ModConfig.Type.COMMON, TheFoolConfig.SPEC, "rotp_the_fool-common.toml");
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(ENTITY.get(), TheFoolEntity.createAttributes().build());
        event.put(SAND_CLONE.get(), SandCloneEntity.createAttributes().build());
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(SandSyncPayload.TYPE, SandSyncPayload.STREAM_CODEC, SandSyncPayload::handle);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static TheFoolStandType createStand(ResourceLocation id) {
        MovesetBuilder moveset = new MovesetBuilder()
                .addManualControl()
                .addAbility("punch", FOOL_PUNCH)
                .addAbility("barrage", ModStandAbilities.BARRAGE)
                .addAbility("heavy_punch", FOOL_HEAVY_PUNCH, heavy -> heavy.resolveLevelToUnlock(1))
                .addAbility("heavy_charged", FOOL_HEAVY_CHARGED)
                .addAbility("guard", ModStandAbilities.GUARD);
        for (Move move : Move.values()) {
            moveset.addAbility(move.id, MOVES.get(move));
            moveset.addSkill(move.resolve == 0 ? StandUnlockableSkill.startingAbility(move.id)
                    : StandUnlockableSkill.unlockableAbility(move.id, 0));
        }
        for (Kind kind : Kind.values()) {
            moveset.addAbility(kind.id, TOGGLES.get(kind));
            moveset.addSkill(StandUnlockableSkill.unlockableAbility(kind.id, 0));
        }
        // The donor's right-hand bar, in its order: Block (now RMB hold), then the eight sand moves; Shift picks a variation.
        moveset.makeControlScheme("hotbar")
                .bind("punch", InputMethod.CLICK, InputKey.LMB)
                .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                .bind("guard", InputMethod.HOLD, InputKey.RMB)
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar(Move.SAND_BULLET.id, 0, InputMethod.CLICK)
                .addHotbarSlotVariation(Move.SAND_BULLET_BARRAGE.id, Move.SAND_BULLET.id, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addToHotbar(Move.SAND_WALL.id, 0, InputMethod.CLICK)
                .addToHotbar(Kind.GLIDE.id, 0, InputMethod.CLICK)
                .addToHotbar(Move.SAND_PRISON.id, 0, InputMethod.CLICK)
                .addToHotbar(Move.SAND_CLONE_ANIMAL.id, 0, InputMethod.CLICK)
                .addHotbarSlotVariation(Move.SAND_CLONE_ANIMAL_ATTACK.id, Move.SAND_CLONE_ANIMAL.id, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addToHotbar(Move.SAND_SPIKE.id, 0, InputMethod.CLICK)
                .addHotbarSlotVariation(Move.SAND_SPIKE_FIELD.id, Move.SAND_SPIKE.id, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addToHotbar(Move.SAND_CLONE_PLAYER.id, 0, InputMethod.CLICK)
                .addHotbarSlotVariation(Move.SAND_CLONE_PLAYER_ATTACK.id, Move.SAND_CLONE_PLAYER.id, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addToHotbar(Kind.ARMOR.id, 0, InputMethod.CLICK)
                .finalizeControlScheme()
                .makeControlScheme("keybinds")
                .bind("punch", InputMethod.CLICK, InputKey.LMB)
                .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                .bind("guard", InputMethod.HOLD, InputKey.RMB)
                .finalizeControlScheme()
                .addSkill(StandUnlockableSkill.startingAbility("punch"))
                .addSkill(StandUnlockableSkill.startingAbility("barrage"))
                .addSkill(StandUnlockableSkill.startingAbility("heavy_punch"))
                .addSkill(StandUnlockableSkill.startingAbility("heavy_charged").prerequisiteSkill("heavy_punch"))
                .addSkill(StandUnlockableSkill.startingAbility("guard"))
                .addSkill(StandUnlockableSkill.startingAbility("manual_control"));

        return new TheFoolStandType(new StandStats.Builder().power(8, 12).speed(10, 14).range(10, 20)
                .durability(6, 10).precision(10, 14).build(), moveset, ENTITY.get(), id)
                .standControlType(StandControlType.CLOSE_RANGE_DIRECT)
                .manualControl(true).distanceStrengthDecay(true).standDimensions(WIDTH, HEIGHT);
    }
}
