package rotp.addons.bnrwk;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.EnumMap;
import java.util.Map;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.bnrwk.BnrwkAbility.Move;
import rotp.addons.bnrwk.entity.BnrwkStandEntity;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.addons.bnrwk.network.UseKeyPayload;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(BnrwkAddon.MOD_ID)
public final class BnrwkAddon {
    public static final String MOD_ID = "rotp_bnrwk";
    public static final String STAND_NAME = "bnrwk";
    public static final String PUNCH = "bnrwk_punch";
    public static final String BLOCK = "bnrwk_block";
    public static final float WIDTH = 0.65F;
    public static final float HEIGHT = 1.95F;

    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);

    public static final Map<Move, DeferredHolder<AbilityType<?>, AbilityType<BnrwkAbility>>> MOVES =
            new EnumMap<>(Move.class);
    private static final DeferredHolder<AbilityType<?>, AbilityType<InventoryItemBombAbility>> INVENTORY_ITEM_BOMB =
            ABILITIES.register(InventoryItemBombAbility.ID, key -> new AbilityType<>(key, InventoryItemBombAbility::new));
    static {
        for (Move move : Move.values()) {
            MOVES.put(move, ABILITIES.register(move.id,
                    key -> new AbilityType<>(key, (type, id) -> new BnrwkAbility(type, id, move))));
        }
    }

    public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON = sound("summon");
    public static final DeferredHolder<SoundEvent, SoundEvent> BARRAGE = sound("barrage");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLANT = sound("plant");
    public static final DeferredHolder<SoundEvent, SoundEvent> THROW = sound("throw");
    public static final DeferredHolder<SoundEvent, SoundEvent> SMOKE = sound("smoke");
    public static final DeferredHolder<SoundEvent, SoundEvent> TICK = sound("tick");
    public static final DeferredHolder<SoundEvent, SoundEvent> TOCK = sound("tock");
    public static final DeferredHolder<SoundEvent, SoundEvent> PIN_SPRING = sound("pin_spring");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOMB_EXPLODE = sound("bomb_explode");

    public static final DeferredHolder<EntityType<?>, EntityType<BnrwkStandEntity>> STAND_ENTITY =
            ENTITIES.register(STAND_NAME, key -> EntityType.Builder
                    .<BnrwkStandEntity>of(BnrwkStandEntity::new, MobCategory.MISC)
                    .noSave().noSummon().sized(WIDTH, HEIGHT)
                    .clientTrackingRange(32).updateInterval(2).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<ClockBombEntity>> CLOCK_BOMB =
            ENTITIES.register("clock_bomb", key -> EntityType.Builder
                    .<ClockBombEntity>of(ClockBombEntity::new, MobCategory.MISC)
                    .sized(0.3F, 0.3F).clientTrackingRange(10).updateInterval(1)
                    .setShouldReceiveVelocityUpdates(true).fireImmune().noSummon().build(key.toString()));
    public static final DeferredHolder<StandType, EntityStandType> STAND =
            STANDS.register("bnrwk", BnrwkAddon::createStand);

    public BnrwkAddon(IEventBus bus) {
        if (!RotpAddonApi.supportsAbi(1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_RESOURCE_NAMESPACE_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_OVERWRITE_PROVIDERS_V1)) {
            throw new IllegalStateException("BNRWK requires ROTP ABI 1, namespaced ability resources and overwrite providers v1.");
        }
        ABILITIES.register(bus);
        STANDS.register(bus);
        ENTITIES.register(bus);
        SOUNDS.register(bus);
        PinPause.TYPES.register(bus);
        bus.addListener(BnrwkAddon::registerAttributes);
        bus.addListener(BnrwkAddon::registerPayloads);
        bus.addListener(BnrwkAddon::setup);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> OverwriteProviders.register(MOD_ID, PinOverwrite.HANDLER, new PinOverwrite()));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, SoundEvent::createVariableRangeEvent);
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(STAND_ENTITY.get(), StandEntity.createAttributes().build());
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(UseKeyPayload.TYPE, UseKeyPayload.STREAM_CODEC, UseKeyPayload::handle);
    }

    private static EntityStandType createStand(ResourceLocation id) {
        MovesetBuilder moveset = new MovesetBuilder()
                .addHumanoidStandStuff()
                .addAbility(PUNCH, ModStandAbilities.PUNCH)
                .addAbility(BLOCK, ModStandAbilities.GUARD);
        for (Move move : Move.values()) {
            moveset.addAbility(move.id, MOVES.get(move));
        }
        // Reached through the Item Bomb slot (BnrwkAbility.replaceWithSubAbility). Its own entry keeps keys players bound to it.
        moveset.addAbility(InventoryItemBombAbility.ID, INVENTORY_ITEM_BOMB);
        // the donor's two 1.16 hotbars: the punch on the left click, block on the right, the five specials on the skill bar
        moveset.makeControlScheme("hotbar")
                .bind(PUNCH, InputMethod.CLICK, InputKey.LMB)
                .bind(BLOCK, InputMethod.HOLD, InputKey.RMB)
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar(Move.PLANT_BOMB.id, 0, InputMethod.CLICK)
                .addToHotbar(Move.BOMB_THROW.id, 0, InputMethod.CLICK)
                .addToHotbar(Move.SMOKE_BOMB.id, 0, InputMethod.CLICK)
                .addToHotbar(Move.ITEM_BOMB.id, 0, InputMethod.CLICK)
                .addToHotbar(Move.ENTITY_BOMB.id, 0, InputMethod.CLICK)
                .finalizeControlScheme()
                .makeControlScheme("keybinds")
                .bind(PUNCH, InputMethod.CLICK, InputKey.LMB)
                .bind(BLOCK, InputMethod.HOLD, InputKey.RMB)
                .finalizeControlScheme();
        moveset.addSkill(StandUnlockableSkill.startingAbility(PUNCH))
                .addSkill(StandUnlockableSkill.startingAbility(BLOCK))
                .addSkill(StandUnlockableSkill.startingAbility("manual_control"));
        for (Move move : Move.values()) {
            StandUnlockableSkill skill = move.resolve == 0 ? StandUnlockableSkill.startingAbility(move.id)
                    : StandUnlockableSkill.unlockableAbility(move.id, 0);
            if (move == Move.ITEM_BOMB) {
                skill.withAbility(InventoryItemBombAbility.ID);
            }
            moveset.addSkill(skill);
        }

        return new EntityStandType(new StandStats.Builder().power(8).speed(10).range(2, 4)
                .durability(9).precision(8).randomWeight(1).build(), moveset, STAND_ENTITY.get(), id)
                .standControlType(StandControlType.CLOSE_RANGE_DIRECT)
                .manualControl(true).distanceStrengthDecay(true).standDimensions(WIDTH, HEIGHT)
                .summonSound(() -> ModSoundEvents.STAND_SUMMON)
                .unsummonSound(() -> ModSoundEvents.STAND_UNSUMMON);
    }
}
