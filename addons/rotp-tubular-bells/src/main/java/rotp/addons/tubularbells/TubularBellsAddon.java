package rotp.addons.tubularbells;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(TubularBellsAddon.MOD_ID)
public final class TubularBellsAddon {
    public static final String MOD_ID = "rotp_tubularbells";
    private static final String STAND_PATH = "tubular_bells";
    public static final ResourceLocation STAND_ID = id(STAND_PATH);
    public static final ResourceLocation DOG = id("balloon_dog");
    public static final ResourceLocation SCENT = id("scent_tag");
    public static final ResourceLocation SWANS = id("balloon_swans");
    public static final ResourceLocation TRAP = id("metal_guillotine");
    public static final ResourceLocation REVERT = id("remote_revert");
    public static final ResourceLocation GUARD = id("metal_cushion");

    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);

    public static final Supplier<EntityType<BalloonEntity>> BALLOON = ENTITIES.register("metal_balloon",
            key -> EntityType.Builder.<BalloonEntity>of(BalloonEntity::new, MobCategory.MISC)
                    .noSummon().sized(0.70F, 0.64F).clientTrackingRange(8).updateInterval(1).build(key.toString()));

    private static final Supplier<AbilityType<BellAbility>> HUNTER = move(DOG, 20, 40);
    private static final Supplier<AbilityType<BellAbility>> TRACK = move(SCENT, 5, 15);
    private static final Supplier<AbilityType<BellAbility>> FLOCK = move(SWANS, 35, 100);
    private static final Supplier<AbilityType<BellAbility>> SUSPEND = move(TRAP, 40, 160);
    private static final Supplier<AbilityType<BellAbility>> SNAP = move(REVERT, 15, 60);
    private static final Supplier<AbilityType<BellAbility>> BLOCK = move(GUARD, 0, 0);
    public static final Supplier<StandType> STAND = STANDS.register(STAND_PATH, TubularBellsAddon::create);

    public TubularBellsAddon(IEventBus bus) {
        ENTITIES.register(bus);
        ABILITIES.register(bus);
        STANDS.register(bus);
        BellState.register(bus);
        Scent.register(bus);
        bus.addListener((FMLConstructModEvent event) -> event.enqueueWork(BalloonEntity::nameShownMetal));
        if (ModList.get().isLoaded("rotp_mwp")) {
            MobIntegration.register();
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static Supplier<AbilityType<BellAbility>> move(ResourceLocation move, int cost, int cooldown) {
        return ABILITIES.register(move.getPath(), key -> new AbilityType<BellAbility>(key,
                (type, id) -> new BellAbility(type, id, cost, cooldown)));
    }

    private static StandType create(ResourceLocation id) {
        MovesetBuilder moves = new MovesetBuilder()
                .addAbility(DOG.getPath(), HUNTER)
                .addAbility(SCENT.getPath(), TRACK)
                .addAbility(SWANS.getPath(), FLOCK)
                .addAbility(TRAP.getPath(), SUSPEND)
                .addAbility(REVERT.getPath(), SNAP)
                .addAbility(GUARD.getPath(), BLOCK)
                .makeControlScheme("hotbar")
                    .bind(DOG.getPath(), InputMethod.CLICK, InputKey.LMB)
                    .bind(SCENT.getPath(), InputMethod.CLICK, InputKey.RMB)
                    .bind(GUARD.getPath(), InputMethod.HOLD, InputKey.RMB)
                    .bind(SWANS.getPath(), InputMethod.CLICK, InputKey.LMB.withModifier(InputKey.Modifier.SHIFT))
                    .bind(TRAP.getPath(), InputMethod.HOLD, InputKey.RMB.withModifier(InputKey.Modifier.SHIFT))
                    .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                    .addToHotbar(SWANS.getPath(), 0, InputMethod.CLICK)
                    .addToHotbar(TRAP.getPath(), 0, InputMethod.HOLD)
                    .addToHotbar(REVERT.getPath(), 0, InputMethod.CLICK)
                .finalizeControlScheme();
        for (ResourceLocation move : new ResourceLocation[]{DOG, SCENT, SWANS, TRAP, REVERT, GUARD}) {
            moves.addSkill(StandUnlockableSkill.startingAbility(move.getPath()));
        }
        // JOJOVELLER D/D/D/A/E. The contact range and the released animals' scent ranges are distinct.
        StandType type = new StandType(new StandStats(5, 5, 5, 8, 15, 2), moves, id);
        type.nonEntityStandControlPolicy(StandControlType.PHENOMENON, false, false);
        type.discStoryPartPriority = 48;
        return type;
    }
}
