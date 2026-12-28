package rotp.addons.inasilentway;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;
import static rotp.core.powersystem.ability.controls.InputMethod.CLICK;
import static rotp.core.powersystem.ability.controls.InputMethod.HOLD;

import java.util.function.BiFunction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.inasilentway.construct.ConstructAbilities;
import rotp.addons.inasilentway.construct.SilentWayMobTactic;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(InASilentWayAddon.MOD_ID)
public final class InASilentWayAddon {
    public static final String MOD_ID = "rotp_inasilentway";
    static final boolean HAS_ANUBIS = ModList.get().isLoaded("rotp_anubis");
    private static final String NAME = "in_a_silent_way";
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    public static final DeferredHolder<StandType, EntityStandType> STAND =
            STANDS.register(NAME, InASilentWayAddon::createStand);
    public static final DeferredHolder<EntityType<?>, EntityType<StandEntity>> BODY =
            ENTITIES.register(NAME, key -> EntityType.Builder.<StandEntity>of(StandEntity::new, MobCategory.MISC)
                    .noSave().noSummon().sized(0.65F, 1.95F).clientTrackingRange(32).updateInterval(2)
                    .build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<SoundMark>> MARK =
            ENTITIES.register("sound_mark", key -> EntityType.Builder.<SoundMark>of(SoundMark::new, MobCategory.MISC)
                    .noSummon().sized(0.4F, 0.4F).clientTrackingRange(8).updateInterval(1).build(key.toString()));
    private static final DeferredHolder<SoundEvent, SoundEvent> SUMMON =
            SOUNDS.register("summon", SoundEvent::createVariableRangeEvent);
    private static final DeferredHolder<SoundEvent, SoundEvent> UNSUMMON =
            SOUNDS.register("unsummon", SoundEvent::createVariableRangeEvent);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SoundMelee.Punch>> PUNCH =
            ability("sound_punch", SoundMelee.Punch::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SoundMelee.Barrage>> BARRAGE =
            ability("sound_barrage", SoundMelee.Barrage::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SoundAction>> ACTION =
            ability("sound_action", SoundAction::new);

    public InASilentWayAddon(IEventBus bus) {
        ABILITIES.register(bus);
        ENTITIES.register(bus);
        SOUNDS.register(bus);
        STANDS.register(bus);
        SoundBank.register(bus);
        ConstructAbilities.register(bus);
        bus.addListener(InASilentWayAddon::registerAttributes);
        if (ModList.get().isLoaded("rotp_mwp")) {
            SilentWayMobTactic.register();
        }
        if (HAS_ANUBIS) {
            bus.addListener(AnubisBond::setup);
        }
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(BODY.get(), StandEntity.createAttributes().build());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    static StandPower power(LivingEntity user) {
        for (StandPower power : StandSlots.powers(user)) {
            if (power.getPowerType() == STAND.get()) return power;
        }
        return null;
    }

    public static boolean isUser(LivingEntity user) {
        return user != null && power(user) != null;
    }

    private static <A extends Ability> DeferredHolder<AbilityType<?>, AbilityType<A>> ability(
            String name, BiFunction<AbilityType<A>, AbilityId, A> factory) {
        return ABILITIES.register(name, id -> new AbilityType<>(id, factory));
    }

    private static EntityStandType createStand(ResourceLocation id) {
        MovesetBuilder moves = new MovesetBuilder().addHumanoidStandStuff()
                .addAbility("punch", PUNCH)
                .addAbility("barrage", BARRAGE)
                .addAbility("heavy_punch", ModStandAbilities.HEAVY_PUNCH)
                .addAbility("heavy_charged", ModStandAbilities.HEAVY_CHARGED)
                .addAbility("guard", ModStandAbilities.GUARD)
                .addAbility("wae_screen", ACTION)
                .addAbility("wae_inventory", ACTION)
                .addAbility("wae_offhand", ACTION)
                .addAbility("wae_delete_sounds", ACTION)
                .addAbility("sound_leap", ACTION)
                .addAbility("detonate", ACTION);
        ConstructAbilities.addTo(moves);
        moves.makeControlScheme("hotbar")
                .bind("punch", InputMethod.CLICK, InputKey.LMB)
                .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                .bind("guard", InputMethod.HOLD, InputKey.RMB)
                .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar("wae_screen", 0, CLICK)
                .addToHotbar(ConstructAbilities.HOMUNCULUS, 0, CLICK)
                .addToHotbar(ConstructAbilities.PLATFORM, 0, CLICK)
                .addHotbarSlotVariation(ConstructAbilities.PLATFORM, ConstructAbilities.PLATFORM, null, HOLD)
                .addToHotbar("wae_delete_sounds", 0, CLICK)
                .addToHotbar(ConstructAbilities.DEFLECT, 0, CLICK)
                .addToHotbar("wae_offhand", 0, CLICK)
                .addToHotbar("sound_leap", 0, CLICK)
                .addToHotbar("detonate", 0, CLICK)
                .finalizeControlScheme();
        moves.makeControlScheme("keybinds")
                .bind("punch", InputMethod.CLICK, InputKey.LMB)
                .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                .bind("guard", InputMethod.HOLD, InputKey.RMB)
                .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                .finalizeControlScheme();
        moves.addHumanoidStandSkills()
                .addSkill(StandUnlockableSkill.startingAbility("punch"))
                .addSkill(StandUnlockableSkill.startingAbility("heavy_punch"))
                .addSkill(StandUnlockableSkill.startingAbility("heavy_charged").prerequisiteSkill("heavy_punch"))
                .addSkill(StandUnlockableSkill.startingAbility("wae_inventory").withAbility("wae_offhand"))
                .addSkill(StandUnlockableSkill.unlockableAbility("barrage", 50).prerequisiteSkill("wae_inventory"))
                .addSkill(StandUnlockableSkill.startingAbility("wae_screen"))
                .addSkill(StandUnlockableSkill.startingAbility("wae_delete_sounds"))
                .addSkill(StandUnlockableSkill.startingAbility("detonate"))
                .addSkill(StandUnlockableSkill.startingAbility(ConstructAbilities.HOMUNCULUS))
                .addSkill(StandUnlockableSkill.startingAbility(ConstructAbilities.PLATFORM))
                .addSkill(StandUnlockableSkill.startingAbility("sound_leap"))
                .addSkill(StandUnlockableSkill.startingAbility(ConstructAbilities.DEFLECT));

        // StandInitDaSilentWay, C/C/D/A/D. Only the body uses the manual 2-5 m falloff.
        StandStats stats = new StandStats.Builder().power(9).speed(10).range(2, 5)
                .durability(20).precision(7).build();
        return new EntityStandType(stats, moves, BODY.get(), id)
                .standControlType(StandControlType.CLOSE_RANGE_DIRECT)
                .manualControl(true).distanceStrengthDecay(true).standDimensions(0.65F, 1.95F)
                .summonSound(() -> SUMMON).unsummonSound(() -> UNSUMMON);
    }
}
