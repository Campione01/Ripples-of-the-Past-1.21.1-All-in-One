package rotp.addons.sugarmountain.client;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import rotp.addons.sugarmountain.FairTrade;

/** What one SpringPackets.Snapshot says, read once. {@code received} is the client's game time when it came. */
public record SpringView(UUID owner, String dimension, long dayTime, long sunset, int outstanding,
        @Nullable UUID offering, @Nullable ItemStack first, @Nullable ItemStack second, @Nullable String trialSignature,
        @Nullable Pact pact, long received, boolean frozenDay) {

    /**
     * A trade offered to this player: its id, the partner, the stack being sold and the one food or drink paid for it.
     * {@code partnerName} is null in an offer saved before the server wrote the name.
     */
    public record Pact(UUID id, UUID partner, @Nullable Component partnerName, boolean support, ItemStack price,
            ItemStack drink, String signature) {}

    @Nullable
    public static SpringView read(CompoundTag view, HolderLookup.Provider registries, long received) {
        if (!view.hasUUID("Owner")) {
            return null;
        }
        UUID offering = null;
        ItemStack first = null;
        ItemStack second = null;
        String trial = null;
        if (view.hasUUID("Offering") && view.contains("First", Tag.TAG_COMPOUND)
                && view.contains("Second", Tag.TAG_COMPOUND)) {
            offering = view.getUUID("Offering");
            first = ItemStack.parseOptional(registries, view.getCompound("First"));
            second = ItemStack.parseOptional(registries, view.getCompound("Second"));
            trial = offering + "|" + view.getCompound("First") + "|" + view.getCompound("Second");
        }
        Pact pact = null;
        if (view.contains("Pact", Tag.TAG_COMPOUND)) {
            CompoundTag tag = view.getCompound("Pact");
            if (tag.hasUUID("Id") && tag.hasUUID("Partner")) {
                pact = new Pact(tag.getUUID("Id"), tag.getUUID("Partner"), tag.contains(FairTrade.PARTNER_NAME, Tag.TAG_STRING)
                        ? Component.Serializer.fromJson(tag.getString(FairTrade.PARTNER_NAME), registries) : null, tag.getBoolean("Support"),
                        ItemStack.parseOptional(registries, tag.getCompound("Price")),
                        ItemStack.parseOptional(registries, tag.getCompound("Drink")).copyWithCount(1), tag.toString());
            }
        }
        return new SpringView(view.getUUID("Owner"), view.getString("Dimension"), view.getLong("DayTime"),
                view.getLong("Sunset"), view.getInt("Outstanding"), offering, first, second, trial, pact, received,
                view.getBoolean("FrozenDay"));
    }

    public boolean trial() {
        return trialSignature != null;
    }

    /** Ticks left until the deadline now, or -1 without one. */
    public long ticksLeft(long now) {
        if (sunset == 0) {
            return -1;
        }
        return Math.max(0, sunset - dayTime - (frozenDay ? 0 : Math.max(0, now - received)));
    }
}
