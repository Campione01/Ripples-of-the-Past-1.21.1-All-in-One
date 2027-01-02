package rotp.addons.oasis;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.Set;
import java.util.function.BiFunction;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import rotp.addons.oasis.ability.DomainAbility;
import rotp.addons.oasis.ability.DragUnderAbility;
import rotp.addons.oasis.ability.GrabAbility;
import rotp.addons.oasis.ability.GroundShockAbility;
import rotp.addons.oasis.ability.LiquefyItemAbility;
import rotp.addons.oasis.ability.ListenAbility;
import rotp.addons.oasis.ability.OasisBarrageAbility;
import rotp.addons.oasis.ability.OasisGuardAbility;
import rotp.addons.oasis.ability.OasisHeavyPunchAbility;
import rotp.addons.oasis.ability.OasisPunchAbility;
import rotp.addons.oasis.ability.SoftenGroundAbility;
import rotp.addons.oasis.ability.SpikeRainAbility;
import rotp.addons.oasis.ability.SpitStonesAbility;
import rotp.addons.oasis.building.ColumnLedger;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.entity.SpatStoneEntity;
import rotp.addons.oasis.entity.StoneSpikeEntity;
import rotp.addons.oasis.entity.SuitsInWorld;
import rotp.addons.oasis.ground.SoftBlocks;
import rotp.addons.oasis.ground.SunkItem;
import rotp.addons.oasis.ground.Sunken;
import rotp.addons.oasis.melt.MeltingEffect;
import rotp.addons.oasis.stand.OasisStandType;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(OasisAddon.MOD_ID)
public final class OasisAddon {
    public static final String MOD_ID = "rotp_oasis";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final String PUNCH_MOVE = "oasis_punch";
    public static final String BARRAGE_MOVE = "oasis_barrage";
    public static final String HEAVY_MOVE = "oasis_heavy_punch";
    public static final String SHOCK_MOVE = "oasis_ground_shock";
    public static final String SOFTEN_GROUND = "oasis_liquefaction";
    public static final String GRAB_MOVE = "oasis_grab";
    public static final String SPIT_MOVE = "oasis_stone_spit";
    public static final String SPIKES_MOVE = "oasis_spike_rain";
    public static final String LISTEN_MOVE = "oasis_listen";
    public static final String DRAG_MOVE = "oasis_finisher";
    public static final String GUARD_MOVE = "oasis_guard";
    public static final String DOMAIN_MOVE = "oasis_domain";
    public static final String LIQUEFY_MOVE = "oasis_liquefy_item";
    private static final Set<String> MOVES_OF_CREATURES = Set.of(PUNCH_MOVE, BARRAGE_MOVE, HEAVY_MOVE, SPIT_MOVE);

    private static final DeferredRegister<StandType> STANDS = DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES = DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, MOD_ID);

    /** On whoever the soft ground has, and on its wearer. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Sunken>> SUNKEN = ATTACHMENTS.register("sunken",
            () -> AttachmentType.builder(holder -> new Sunken((LivingEntity) holder)).serialize(new Sunken.Serializer()).build());

    /** On a world, on each side, unsaved. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SuitsInWorld>> SUITS = ATTACHMENTS.register("suits",
            () -> AttachmentType.builder(() -> new SuitsInWorld()).build());

    /** On a dropped item the soft ground has. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SunkItem>> SUNK_ITEM = ATTACHMENTS.register("sunk_item",
            () -> AttachmentType.builder(() -> new SunkItem(Vec3.ZERO, 0, false)).serialize(SunkItem.CODEC)
                    .sync(SunkItem.STREAM_CODEC).build());
    /** On a chunk: the liquefied blocks somebody has laid in it. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SoftBlocks>> SOFT_BLOCKS = ATTACHMENTS.register("soft_blocks",
            () -> AttachmentType.builder(() -> SoftBlocks.NONE).serialize(SoftBlocks.CODEC).sync(SoftBlocks.STREAM_CODEC).build());
    /** On a chunk: what has sunk of its buildings. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ColumnLedger>> COLUMNS = ATTACHMENTS.register("columns",
            () -> AttachmentType.serializable(ColumnLedger::new).build());

    /** On whatever he has liquefied. Taken off whole when it is undone, so that the thing stacks with its kind again. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> LIQUEFIED = COMPONENTS.registerComponentType(
            "liquefied", builder -> builder.persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)));

    public static final DeferredHolder<MobEffect, MeltingEffect> MELTING = EFFECTS.register("melting", MeltingEffect::new);

    public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON = sound("oasis_summon");
    public static final DeferredHolder<SoundEvent, SoundEvent> UNSUMMON = sound("oasis_unsummon");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFTEN = sound("oasis_soften");
    public static final DeferredHolder<SoundEvent, SoundEvent> HARDEN = sound("oasis_harden");
    public static final DeferredHolder<SoundEvent, SoundEvent> SINK = sound("oasis_sink");
    public static final DeferredHolder<SoundEvent, SoundEvent> PUNCH = sound("oasis_punch");
    public static final DeferredHolder<SoundEvent, SoundEvent> HEAVY = sound("oasis_heavy");
    public static final DeferredHolder<SoundEvent, SoundEvent> ELBOW = sound("oasis_elbow");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHOCK = sound("oasis_shock");
    /** Together with {@link #SHOCK}: the fist, and the ground it breaks into. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SHOCK_GROUND = sound("oasis_shock_ground");
    public static final DeferredHolder<SoundEvent, SoundEvent> SWIM = sound("oasis_swim");
    public static final DeferredHolder<SoundEvent, SoundEvent> MELT = sound("oasis_melt");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPIT = sound("oasis_spit");
    public static final DeferredHolder<SoundEvent, SoundEvent> STONE_HIT = sound("oasis_stone_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> GULP = sound("oasis_gulp");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPIKE_LAND = sound("oasis_spike_land");
    /** Silent: the core has a Stand cry out at its heavy punch. */
    public static final DeferredHolder<SoundEvent, SoundEvent> NO_CRY = sound("oasis_no_cry");
    public static final DeferredHolder<SoundEvent, SoundEvent> BARRAGE = sound("oasis_barrage");
    public static final DeferredHolder<SoundEvent, SoundEvent> THEME = sound("oasis_theme");
    public static final DeferredHolder<SoundEvent, SoundEvent> DOMAIN = sound("oasis_domain");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUARD = sound("oasis_guard");
    public static final DeferredHolder<SoundEvent, SoundEvent> EARS = sound("oasis_ears");
    /** After {@link #EARS}, for the wearer alone. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RINGING = sound("oasis_ringing");
    public static final DeferredHolder<SoundEvent, SoundEvent> LIQUEFY = sound("oasis_liquefy");
    public static final DeferredHolder<SoundEvent, SoundEvent> ITEM_SINK = sound("oasis_item_sink");

    public static final DeferredHolder<EntityType<?>, EntityType<OasisControllerEntity>> CONTROLLER = ENTITIES.register(
            "oasis_controller", key -> EntityType.Builder.<OasisControllerEntity>of(OasisControllerEntity::new, MobCategory.MISC)
                    .noSave().noSummon().sized(0.065F, 0.195F).clientTrackingRange(32).updateInterval(2).build(key.toString()));

    public static final DeferredHolder<EntityType<?>, EntityType<SpatStoneEntity>> SPAT_STONE = ENTITIES.register(
            "spat_stone", key -> EntityType.Builder.<SpatStoneEntity>of(SpatStoneEntity::new, MobCategory.MISC)
                    .noSummon().sized(0.4F, 0.4F).clientTrackingRange(4).updateInterval(1).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<StoneSpikeEntity>> STONE_SPIKE = ENTITIES.register(
            "stone_spike", key -> EntityType.Builder.<StoneSpikeEntity>of(StoneSpikeEntity::new, MobCategory.MISC)
                    .noSummon().sized(0.5F, 1.2F).clientTrackingRange(6).updateInterval(1).build(key.toString()));

    private static final DeferredHolder<AbilityType<?>, AbilityType<OasisPunchAbility>> PUNCH_TYPE =
            ability(PUNCH_MOVE, OasisPunchAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<OasisBarrageAbility>> BARRAGE_TYPE =
            ability(BARRAGE_MOVE, OasisBarrageAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<OasisHeavyPunchAbility>> HEAVY_TYPE =
            ability(HEAVY_MOVE, OasisHeavyPunchAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<GroundShockAbility>> SHOCK_TYPE =
            ability(SHOCK_MOVE, GroundShockAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SoftenGroundAbility>> SOFTEN_GROUND_TYPE =
            ability(SOFTEN_GROUND, SoftenGroundAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<GrabAbility>> GRAB_TYPE = ability(GRAB_MOVE, GrabAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SpitStonesAbility>> SPIT_TYPE =
            ability(SPIT_MOVE, SpitStonesAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SpikeRainAbility>> SPIKES_TYPE =
            ability(SPIKES_MOVE, SpikeRainAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<ListenAbility>> LISTEN_TYPE =
            ability(LISTEN_MOVE, ListenAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<DragUnderAbility>> DRAG_TYPE =
            ability(DRAG_MOVE, DragUnderAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<OasisGuardAbility>> GUARD_TYPE =
            ability(GUARD_MOVE, OasisGuardAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<DomainAbility>> DOMAIN_TYPE =
            ability(DOMAIN_MOVE, DomainAbility::new);
    private static final DeferredHolder<AbilityType<?>, AbilityType<LiquefyItemAbility>> LIQUEFY_TYPE =
            ability(LIQUEFY_MOVE, LiquefyItemAbility::new);

    public static final DeferredHolder<StandType, OasisStandType> OASIS = STANDS.register("oasis", OasisAddon::createStand);

    public OasisAddon(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, OasisConfig.SPEC);
        COMPONENTS.register(bus);
        EFFECTS.register(bus);
        SOUNDS.register(bus);
        ENTITIES.register(bus);
        ABILITIES.register(bus);
        STANDS.register(bus);
        ATTACHMENTS.register(bus);
        bus.addListener(OasisAddon::registerAttributes);
        // Else only the melted one's own client knows of it, and nobody else sees it.
        bus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> ModStatusEffects.TRACKED_EFFECTS.add(MELTING)));
        AbilityRefusals.register(id("creatures"), OasisAddon::refuseCreature, true);
    }

    // A creature cannot swim in the ground and would sink whoever stands near it: it strikes and spits, and that is all.
    @Nullable
    private static ConditionCheck refuseCreature(Ability ability, Power<?> power, LivingEntity user) {
        return user instanceof Player || !(power instanceof StandPower stand) || stand.getPowerType() != OASIS.get()
                || MOVES_OF_CREATURES.contains(ability.name()) ? null : ConditionCheck.NEGATIVE;
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(CONTROLLER.get(), StandEntity.createAttributes().build());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** The Oasis this user has on now, on either side. */
    @Nullable
    public static OasisControllerEntity controller(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.getPowerType() == OASIS.get()
                && power.getSummonedStandEntity() instanceof OasisControllerEntity stand
                && stand.getUser() == user && stand.isAlive() && !stand.isRemoved() ? stand : null;
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String path) {
        return SOUNDS.register(path, SoundEvent::createVariableRangeEvent);
    }

    private static <A extends Ability> DeferredHolder<AbilityType<?>, AbilityType<A>> ability(String name,
            BiFunction<AbilityType<?>, AbilityId, A> factory) {
        return ABILITIES.register(name, key -> new AbilityType<>(key, factory::apply));
    }

    private static MovesetBuilder moves() {
        return new MovesetBuilder()
                .addAbility(PUNCH_MOVE, PUNCH_TYPE)
                .addAbility(BARRAGE_MOVE, BARRAGE_TYPE)
                .addAbility(HEAVY_MOVE, HEAVY_TYPE)
                .addAbility(SHOCK_MOVE, SHOCK_TYPE, ability -> ability.resolveLevelToUnlock(1))
                .addAbility(SOFTEN_GROUND, SOFTEN_GROUND_TYPE)
                .addAbility(GRAB_MOVE, GRAB_TYPE, ability -> ability.resolveLevelToUnlock(1))
                .addAbility(SPIT_MOVE, SPIT_TYPE, ability -> ability.resolveLevelToUnlock(1))
                .addAbility(SPIKES_MOVE, SPIKES_TYPE, ability -> ability.resolveLevelToUnlock(2))
                .addAbility(LISTEN_MOVE, LISTEN_TYPE)
                .addAbility(DRAG_MOVE, DRAG_TYPE, ability -> ability.resolveLevelToUnlock(3))
                .addAbility(GUARD_MOVE, GUARD_TYPE)
                .addAbility(DOMAIN_MOVE, DOMAIN_TYPE, ability -> ability.resolveLevelToUnlock(4))
                .addAbility(LIQUEFY_MOVE, LIQUEFY_TYPE, ability -> ability.resolveLevelToUnlock(1))
                .makeControlScheme("hotbar")
                    .bind(PUNCH_MOVE, InputMethod.CLICK, InputKey.LMB)
                    .bind(BARRAGE_MOVE, InputMethod.HOLD, InputKey.LMB)
                    .bind(HEAVY_MOVE, InputMethod.CLICK, InputKey.RMB)
                    .bind(GUARD_MOVE, InputMethod.HOLD, InputKey.RMB)
                    .bind(SHOCK_MOVE, InputMethod.HOLD, InputKey.RMB.withModifier(InputKey.Modifier.SHIFT))
                    .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                    .addToHotbar(SOFTEN_GROUND, 0, InputMethod.CLICK)
                    .addToHotbar(GRAB_MOVE, 0, InputMethod.HOLD)
                    .addToHotbar(SPIT_MOVE, 0, InputMethod.CLICK)
                    .addToHotbar(LISTEN_MOVE, 0, InputMethod.HOLD)
                    .addToHotbar(DRAG_MOVE, 0, InputMethod.HOLD)
                    .addHotbarSlotVariation(DOMAIN_MOVE, SOFTEN_GROUND, InputKey.Modifier.SHIFT, InputMethod.HOLD)
                    .addHotbarSlotVariation(LIQUEFY_MOVE, GRAB_MOVE, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                    .addHotbarSlotVariation(SPIKES_MOVE, SPIT_MOVE, InputKey.Modifier.SHIFT, InputMethod.HOLD)
                .finalizeControlScheme()
                .makeControlScheme("keybinds")
                    .bind(PUNCH_MOVE, InputMethod.CLICK, InputKey.LMB)
                    .bind(BARRAGE_MOVE, InputMethod.HOLD, InputKey.LMB)
                    .bind(HEAVY_MOVE, InputMethod.CLICK, InputKey.RMB)
                    .bind(GUARD_MOVE, InputMethod.HOLD, InputKey.RMB)
                    .bind(SHOCK_MOVE, InputMethod.HOLD, InputKey.RMB.withModifier(InputKey.Modifier.SHIFT))
                .finalizeControlScheme()
                .addSkill(StandUnlockableSkill.startingAbility(PUNCH_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(BARRAGE_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(HEAVY_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(SHOCK_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(SOFTEN_GROUND))
                .addSkill(StandUnlockableSkill.startingAbility(GRAB_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(SPIT_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(SPIKES_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(LISTEN_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(DRAG_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(GUARD_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(DOMAIN_MOVE))
                .addSkill(StandUnlockableSkill.startingAbility(LIQUEFY_MOVE));
    }

    private static OasisStandType createStand(ResourceLocation id) {
        StandStats stats = new StandStats.Builder()
                .power(OasisSpec.POWER)
                .speed(OasisSpec.SPEED)
                .range(OasisSpec.RANGE_BLOCKS, OasisSpec.RANGE_BLOCKS)
                .durability(OasisSpec.DURABILITY)
                .precision(OasisSpec.PRECISION)
                .randomWeight(1)
                .build();
        OasisStandType type = new OasisStandType(stats, moves(), CONTROLLER.get(), id);
        type.standDimensions(0.065F, 0.195F);
        type.summonSound(() -> SUMMON);
        type.unsummonSound(() -> UNSUMMON);
        return type;
    }
}
