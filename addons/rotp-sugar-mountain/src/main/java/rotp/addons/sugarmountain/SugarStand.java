package rotp.addons.sugarmountain;

import static rotp.addons.sugarmountain.SugarMountainAddon.MOD_ID;
import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.core.api.stand.StandArrowPoolOverrides;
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

/** A summoned phenomenon. Its rules follow their recipients without a remote Stand body. */
public final class SugarStand {
    private static final String STAND_PATH = "sugar_mountain";
    public static final ResourceLocation ID = SugarMountainAddon.id(STAND_PATH);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    public static final DeferredHolder<StandType, StandType> TYPE =
            STANDS.register(STAND_PATH, SugarStand::create);

    private static final String TRIBUTE = "cursed_tribute";
    private static final String HONESTY = "test_of_honesty";
    private static final String SPRING = "portable_spring";
    private static final String TRADE = "fair_trade";
    private static final DeferredHolder<AbilityType<?>, AbilityType<SugarStandAbility>> COIN =
            ability(TRIBUTE, SugarStandAbility.Move.TRIBUTE);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SugarStandAbility>> VINES =
            ability(HONESTY, SugarStandAbility.Move.HONESTY);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SugarStandAbility>> PLANT =
            ability(SPRING, SugarStandAbility.Move.SPRING);
    private static final DeferredHolder<AbilityType<?>, AbilityType<SugarStandAbility>> PACT =
            ability(TRADE, SugarStandAbility.Move.TRADE);

    private SugarStand() {}

    private static DeferredHolder<AbilityType<?>, AbilityType<SugarStandAbility>> ability(
            String name, SugarStandAbility.Move move) {
        return ABILITIES.register(name, key -> new AbilityType<SugarStandAbility>(
                key, (type, id) -> new SugarStandAbility(type, id, move)));
    }

    public static void register(IEventBus bus) {
        ABILITIES.register(bus);
        STANDS.register(bus);
        StandArrowPoolOverrides.exclude(ID, ID);
        Tribute.register(bus);
    }

    private static StandType create(ResourceLocation id) {
        MovesetBuilder moves = new MovesetBuilder()
                .addAbility(TRIBUTE, COIN)
                .addAbility(HONESTY, VINES)
                .addAbility(SPRING, PLANT)
                .addAbility(TRADE, PACT);
        moves.makeControlScheme("hotbar")
                .bind(TRIBUTE, InputMethod.CLICK, InputKey.LMB)
                .bind(HONESTY, InputMethod.CLICK, InputKey.RMB)
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar(SPRING, 0, InputMethod.CLICK)
                .addToHotbar(TRADE, 0, InputMethod.CLICK)
                .finalizeControlScheme();
        moves.addSkill(StandUnlockableSkill.startingAbility(TRIBUTE))
                .addSkill(StandUnlockableSkill.startingAbility(HONESTY))
                .addSkill(StandUnlockableSkill.startingAbility(SPRING))
                .addSkill(StandUnlockableSkill.startingAbility(TRADE));

        // JOJOVELLER: E/E/E/A/E. The 1-2 block range describes the stationary host.
        StandStats stats = new StandStats.Builder().power(1).speed(1).range(1, 2)
                .durability(15).precision(1).randomWeight(0).build();
        StandType stand = new StandType(stats, moves, id);
        stand.nonEntityStandControlPolicy(StandControlType.PHENOMENON, false, false);
        stand.discStoryPartPriority = 45;
        return stand;
    }

    public static boolean active(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return user.isAlive() && power != null && power.getPowerType() == TYPE.get() && power.isSummoned();
    }

    public static boolean tribute(LivingEntity user, LivingEntity target) {
        return invoke(user, target, TRIBUTE);
    }

    public static boolean snare(LivingEntity user, LivingEntity target) {
        return invoke(user, target, HONESTY);
    }

    public static boolean trade(LivingEntity user, LivingEntity target) {
        return invoke(user, target, TRADE);
    }

    private static boolean invoke(LivingEntity user, LivingEntity target, String name) {
        StandPower power = StandPower.get(user);
        return power != null && power.getPowerType() == TYPE.get()
                && power.getAbility(name) instanceof SugarStandAbility ability
                && ability.use(user, target);
    }

    public static int remaining(LivingEntity target) {
        return Tribute.remaining(target);
    }
}
