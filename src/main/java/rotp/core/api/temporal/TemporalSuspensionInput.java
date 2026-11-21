package rotp.core.api.temporal;

import javax.annotation.Nullable;

import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.powersystem.Power;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** An ability whose existing slot can represent a suspendable temporal session. */
public interface TemporalSuspensionInput {

	@Nullable Snapshot temporalSuspensionSnapshot(ServerPlayer player);

	boolean performTemporalSuspensionInput(ServerPlayer player, Action action);

	default boolean allowsTemporalVariationFallback(Power<?> power) {
		return false;
	}

	default Action temporalActionForInput(Power<?> power, Snapshot snapshot, boolean variation) {
		return !variation || snapshot.variationAction() == Action.BASE && allowsTemporalVariationFallback(power)
				? snapshot.normalAction() : snapshot.variationAction();
	}

	default SlotIcons temporalSuspensionIcons() {
		return SlotIcons.TIME_STOP;
	}

	record SlotIcons(ResourceLocation temporaryCancel, ResourceLocation temporaryCancelLocked, ResourceLocation swift,
			ResourceLocation finalCancel, ResourceLocation legacySprite) {
		public static final SlotIcons TIME_STOP = new SlotIcons(
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "time_stop_temporary_cancel"),
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "time_stop_temporary_cancel_locked"),
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "time_stop_swift"),
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "time_resume"),
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "time_stop"));
		public static final SlotIcons TIME_ERASE = new SlotIcons(
				ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "kingcrimson_timeerase_temporary_cancel"),
				ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "kingcrimson_timeerase_temporary_cancel_locked"),
				ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "kingcrimson_timeerase_swift"),
				ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "kingcrimson_timeerase_end"),
				ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "kingcrimson_timeerase"));

		public SlotIcons(ResourceLocation temporaryCancel, ResourceLocation swift,
				ResourceLocation finalCancel, ResourceLocation legacySprite) {
			this(temporaryCancel, temporaryCancel, swift, finalCancel, legacySprite);
		}

		public ResourceLocation spriteIdFor(Action action, Phase phase) {
			if (action == Action.TEMP_CANCEL && phase == Phase.OPENING) {
				return temporaryCancelLocked;
			}
			return action == Action.FINAL_CANCEL ? legacySprite : idFor(action);
		}

		public ResourceLocation idFor(Action action) {
			return switch (action) {
				case TEMP_CANCEL -> temporaryCancel;
				case SWIFT -> swift;
				case FINAL_CANCEL -> finalCancel;
				case BASE -> legacySprite;
			};
		}
	}
}
