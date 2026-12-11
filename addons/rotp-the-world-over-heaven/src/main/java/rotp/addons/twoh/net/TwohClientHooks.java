package rotp.addons.twoh.net;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;

public interface TwohClientHooks {
    default boolean marksEnabled() { return true; }
    default void soulEnergy(SoulEnergyPayload payload) {}
    default void touchMarks(TouchMarksPayload payload) {}
    default void overwriteCharge(OverwriteChargePayload payload) {}
    default void overwriteDefs(OverwriteDefsPayload payload) {}
    default void overwriteQuotes(OverwriteQuotes.Reply payload) {}
    default void overwriteAttributeCatalogue(AttributeEditorPayloads.Catalogue payload) {}
    default void overwriteAttributeChange(AttributeEditorPayloads.Change payload) {}

    default void individualTimeState(IndividualTimePayload payload) {}
    default void scarcity(ScarcityPayload payload) {}
    default void touchMarks(TouchMarksV2Payload payload) {
        touchMarks(Registration.legacyMarks(this, payload));
    }
    default void overwritePage(OverwritePagePayload payload) {}
    default void overwriteCreatable(OverwriteCreatablePayload payload) {}
    default void overwritePageUpdate(OverwritePageUpdatePayload payload) {}
    default void overwriteArmed(OverwriteArmedPayload payload) {}
    default void overwritePrefsState(OverwritePrefsStatePayload payload) {}
    default void overwriteCharge(OverwriteChargeV2Payload payload) {
        overwriteCharge(payload.asLegacy());
    }
    default void overwriteFx(OverwriteFxPayload payload) {}
    default void initialMarkFx(InitialMarkFxPayload payload) {}
    default void overwrites(OverwritesPayload payload) {}
    default void worldZones(WorldZonesPayload payload) {}
    default void overtime(TwohOvertimePayload payload) {}
    default void auraArmor(AuraArmorPayload payload) {}
    default void ascensionFx(AscensionFxPayload payload) {}
    default void blackHoleFx(BlackHoleFxPayload payload) {}
    default void blackHoleDebris(BlackHoleDebrisPayload payload) {}
    default void diaryCue(DiaryCuePayload payload) {}
    default void diaryStatus(DiaryStatusPayload payload) {}
    default void raceStatus(RaceOverwritePayloads.Status payload) {}
    default void raceDetails(RaceOverwritePayloads.Details payload) {}
    default void corpsePower(CorpsePowerPayload payload) {}
    default void corpseLimits(rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload payload) {}
    default void projectileStasis(ProjectileStasisPayload payload) {}
    default void morphSpecies(rotp.addons.twoh.overwrite.conversion.species.MorphSpeciesPayload payload) {}
    default void standFullPower(StandFullPowerPayload payload) {}
    default void armament(ArmamentPayload payload) {}
    default void trueHit(TrueHitPayload payload) {}
    default void grabBlinkPosition(GrabBlinkPositionPayload payload) {}
    default void grabInPlace(GrabInPlacePayload payload) {}
    default void conversionCarrier(Player viewer, ConversionCarrierPayload payload) {}
    default void morphAbilityState(MorphAbilityPayload.State payload) {}
    default void morphAbilityEffect(MorphAbilityPayload.Effect payload) {}
    default void realmFx(RealmFxPayload payload) {}
    default void realmTransferBefore(RealmSeamlessPayload.Before payload) {}
    default void realmTransferReady(RealmSeamlessPayload.Ready payload) {}
    default void realmRadius(RealmRadiusPayload payload) {}
    default void worldEnvironment(rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload payload) {}
    default void timeImmunity(TimeImmunityPayload payload) {}
    default void timeFlow(TimeFlowPayloads.StatePart payload) {}
    default void openDiary(Player player, InteractionHand hand) {}
    /** This client's player pressed the quick-wheel input (Variation + hold of the overwrite slot). */
    default void quickWheel() {}

    static TwohClientHooks get() {
        return Registration.hooks;
    }

    static void set(TwohClientHooks hooks) {
        Registration.hooks = Objects.requireNonNull(hooks);
    }

    final class Registration {
        private static volatile TwohClientHooks hooks = new TwohClientHooks() {};
        private static final Map<TwohClientHooks, LinkedHashSet<Integer>> LEGACY_MARKS = new WeakHashMap<>();

        private Registration() {}

        private static synchronized TouchMarksPayload legacyMarks(TwohClientHooks hooks, TouchMarksV2Payload payload) {
            return payload.asLegacy(LEGACY_MARKS.computeIfAbsent(hooks, key -> new LinkedHashSet<>()));
        }
    }
}
