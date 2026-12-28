package rotp.addons.twoh.net;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.LevelChunk;
import rotp.addons.twoh.overwrite.block.ChunkLooks;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;

public interface TwohClientHooks {
    default boolean marksEnabled() { return true; }
    default void soulEnergy(SoulEnergyPayload payload) {}
    default void touchMarks(TouchMarksPayload payload) {}
    default void overwriteCharge(OverwriteChargePayload payload) {}
    default void overwriteDefs(OverwriteDefsPayload payload) {}
    default void overwriteQuotes(OverwriteQuotes.Reply payload) {}
    default void slotPrices(SlotPricesPayload payload) {}
    default void overwriteCells(OverwriteCellPayloads.Held payload) {}
    default void overwriteAttributeCatalogue(AttributeEditorPayloads.Catalogue payload) {}
    default void overwriteAttributeChange(AttributeEditorPayloads.Change payload) {}
    default void overwritePast(PastPayloads.Past payload) {}

    default void individualTimeState(IndividualTimePayload payload) {}
    default void scarcity(ScarcityPayload payload) {}
    default void formKinds(FormKindsPayload payload) {}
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
    default void selfOverwrite(SelfOverwritePayload payload) {}
    default void initialMarkFx(InitialMarkFxPayload payload) {}
    default void overwrites(OverwritesPayload payload) {}
    default void worldZones(WorldZonesPayload payload) {}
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
    default void annihilation(AnnihilationPayload payload) {}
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
    default void timeFlow(TimeFlowPayloads.StatePart payload) {}
    /** Cells of a chunk look like something else from now on, or no longer do. {@code now} is in the chunk after this. Client thread. */
    default void placedLooks(LevelChunk chunk, ChunkLooks before, ChunkLooks now) {}
    default void openDiary(Player player, InteractionHand hand) {}
    /**
     * The quick writes' input is pressed (Variation + hold of the overwrite slot). A client hears the presses of the players
     * around it as well: {@code user} is whose press it is. Client thread.
     */
    default void quickWheel(LivingEntity user) {}
    /**
     * Whether this client's own player has the write he speaks on his screen, or had it a moment ago: a press of the key
     * is then meant to stop it. Asked on the network thread too, as the press is encoded.
     */
    default boolean speaking(LivingEntity user) { return false; }
    /**
     * Reality Overwrite's key is pressed, once for each press and before it leaves this client. A client hears the presses of
     * the players around it as well: {@code user} is whose press it is. Client thread.
     */
    default void overwriteKey(LivingEntity user) {}
    /**
     * What goes with this client's own press of that key. Asked on the client thread as the press is made, where nothing is
     * sent of it, and then on the network thread as it is encoded, after {@link #overwriteKey}: more than once for one packet,
     * so asking changes nothing.
     */
    default TouchPress touchPress(LivingEntity user) {
        return new TouchPress(speaking(user), false, TouchPress.NO_FACTS, null, null);
    }

    static TwohClientHooks get() {
        return Registration.hooks;
    }

    static void set(TwohClientHooks hooks) {
        Registration.hooks = Objects.requireNonNull(hooks);
    }

    final class Registration {
        private static volatile TwohClientHooks hooks = new TwohClientHooks() {};
        private static final Map<TwohClientHooks, Map<Integer, Long>> LEGACY_MARKS = new WeakHashMap<>();

        private Registration() {}

        private static synchronized TouchMarksPayload legacyMarks(TwohClientHooks hooks, TouchMarksV2Payload payload) {
            return payload.asLegacy(LEGACY_MARKS.computeIfAbsent(hooks, key -> new LinkedHashMap<>()));
        }
    }
}
