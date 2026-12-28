package rotp.addons.anubis.taming;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.StandLists;
import rotp.addons.anubis.api.Weight;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.init.SimpleTagKey;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

/** How much somebody weighs with the spirit: by their Stand, by their Resolve, or by what else they have become. Server only. */
final class Weighing {
    // Lists for packs and add-ons: data/rotp_anubis/ripples_tags/stands/.
    private static final SimpleTagKey<StandType> OBEYED_AT_ONCE = stands("obeyed_at_once");
    /** Those of them that it swears its loyalty to. */
    private static final SimpleTagKey<StandType> SWORN_TO = stands("sworn_to");
    /** Whoever has one of these is put on trial, however small their Resolve. */
    private static final SimpleTagKey<StandType> PUT_TO_THE_TEST = stands("put_to_the_test");

    // A state of its user, which no list of Stands can name.
    private static final ResourceLocation D4C = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "d4c");
    private static final ResourceLocation LOVE_TRAIN = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "love_train");

    private static final ResourceLocation ULTIMATE_BEING = ResourceLocation.fromNamespaceAndPath("rotp_ul", "ultimate_lifeform");

    /** Of strength and of control. */
    private static final int HAMON_LEVEL_FOR_A_TRIAL = 45;

    private Weighing() {}

    private static SimpleTagKey<StandType> stands(String name) {
        return SimpleTagKey.create(StandType.class, AnubisAddon.id(name));
    }

    static Weight weigh(Player holder) {
        return Weight.better(byStand(holder), byPower(holder));
    }

    static boolean isRival(Player holder) {
        StandType stand = standOf(holder);
        return stand != null && StandLists.RIVAL.contains(stand);
    }

    static boolean isSwornTo(Player holder) {
        StandType stand = standOf(holder);
        return stand != null && SWORN_TO.contains(stand);
    }

    /** Whether they stand in their Resolve now, and it is great enough for the spirit to do as they ask as long as that lasts. */
    static boolean commandsInResolve(Player holder) {
        StandPower power = StandPower.get(holder);
        return power != null && byResolve(power).atLeast(Weight.WHILE_RESOLVED) && ResolveModeEffect.getResolveEffectLvl(holder) >= 0;
    }

    @Nullable
    private static StandType standOf(Player holder) {
        StandPower power = StandPower.get(holder);
        return power == null ? null : power.getPowerType();
    }

    private static Weight byStand(Player holder) {
        StandType stand = standOf(holder);
        if (stand == null) {
            return Weight.NONE;
        }
        if (OBEYED_AT_ONCE.contains(stand) || hasLoveTrainUp(holder, stand) || TuskActs.hasReachedTheFourth(holder, stand)) {
            return Weight.AT_ONCE;
        }
        Weight resolve = byResolve(StandPower.get(holder));
        if (StandLists.RIVAL.contains(stand)) {
            return Weight.better(resolve, Weight.RIVAL);
        }
        return PUT_TO_THE_TEST.contains(stand) ? Weight.better(resolve, Weight.SHORT_TRIAL) : resolve;
    }

    private static Weight byResolve(StandPower power) {
        return switch (power.getResolveLevel()) {
            case 0 -> Weight.NONE;
            case 1 -> Weight.SLOWS;
            case 2 -> Weight.WHILE_RESOLVED;
            case 3 -> Weight.SHORT_TRIAL;
            default -> Weight.AT_ONCE;
        };
    }

    private static boolean hasLoveTrainUp(Player holder, StandType stand) {
        return D4C.equals(stand.getId()) && BuiltInRegistries.MOB_EFFECT.getHolder(LOVE_TRAIN).filter(holder::hasEffect).isPresent();
    }

    /** What somebody weighs who needs no Stand for it: by their blood, or as a Hamon master. */
    static Weight byPower(LivingEntity being) {
        if (isObeyedByBlood(being)) {
            return Weight.AT_ONCE;
        }
        return Weight.better(PlayerPower.getPowerData(being, ModPlayerPowers.VAMPIRISM).isPresent() ? Weight.LONG_TRIAL : Weight.NONE,
                PlayerPower.getPowerData(being, ModPlayerPowers.HAMON).map(Weighing::ofHamon).orElse(Weight.NONE));
    }

    /** The Pillar Men, the ultimate being, and a vampire at full power: these it obeys even when they have its rival. */
    static boolean isObeyedByBlood(LivingEntity being) {
        PlayerPower power = PlayerPower.get(being);
        return power != null && power.hasPower() && (ULTIMATE_BEING.equals(power.getPowerType().getId())
                || power.getCurTypeData(ModPlayerPowers.PILLAR_MAN).isPresent()
                || power.getCurTypeData(ModPlayerPowers.VAMPIRISM).filter(VampirismData::isVampireAtFullPower).isPresent());
    }

    private static Weight ofHamon(HamonData power) {
        int level = Math.min(power.getHamonStrengthLevel(), power.getHamonControlLevel());
        return level >= HamonData.MAX_STAT_LEVEL ? Weight.AT_ONCE : level >= HAMON_LEVEL_FOR_A_TRIAL ? Weight.SHORT_TRIAL : Weight.NONE;
    }
}
