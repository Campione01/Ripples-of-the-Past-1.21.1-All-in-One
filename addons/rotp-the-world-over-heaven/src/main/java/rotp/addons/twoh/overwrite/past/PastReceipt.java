package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.ZombieVillager;
import rotp.core.api.overwrite.Receipt;

/**
 * What the ledger keeps of a rewrite.
 *
 * @param being whose past it is
 * @param lasting whether it changed a place or a body, which is still there when that being is no more
 * @param tellers the beings whose pasts tell of it
 * @param back in the order in which it is undone
 */
record PastReceipt(UUID being, boolean lasting, List<UUID> tellers, List<PastBack> back) {
    static final int VERSION = 1;
    private static final MapCodec<List<UUID>> TELLERS = UUIDUtil.CODEC.listOf().fieldOf("tellers");
    private static final Codec<PastReceipt> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("being").forGetter(PastReceipt::being),
            Codec.BOOL.optionalFieldOf("lasting", false).forGetter(PastReceipt::lasting),
            TELLERS.forGetter(PastReceipt::tellers),
            PastBack.CODEC.listOf().fieldOf("back").forGetter(PastReceipt::back)
    ).apply(instance, PastReceipt::new));

    /** Throws when a part cannot be saved: a rewrite that could not be undone is not made. */
    Receipt save(HolderLookup.Provider registries) {
        Tag saved = CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), this)
                .getOrThrow(error -> new IllegalStateException("A rewrite of a past cannot be saved: " + error));
        return new Receipt(VERSION, (CompoundTag) saved);
    }

    static PastReceipt load(HolderLookup.Provider registries, Receipt receipt) {
        return CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), receipt.data())
                .getOrThrow(error -> new IllegalStateException("A rewrite of a past cannot be read: " + error));
    }

    /** Known also when the rest cannot be read any more; empty when not even that can. */
    static List<UUID> tellers(Receipt receipt) {
        return TELLERS.codec().parse(NbtOps.INSTANCE, receipt.data()).result().orElse(List.of());
    }

    /** The same receipt with the being that the game has made of another one wherever it names that one. */
    static Receipt turned(Receipt receipt, UUID former, UUID body) {
        return new Receipt(receipt.version(), (CompoundTag) turned(receipt.data(), NbtUtils.createUUID(former), NbtUtils.createUUID(body)));
    }

    private static Tag turned(Tag tag, Tag former, Tag body) {
        if (tag instanceof CompoundTag compound) {
            for (String key : List.copyOf(compound.getAllKeys())) compound.put(key, turned(compound.get(key), former, body));
        } else if (tag instanceof ListTag list) {
            list.replaceAll(part -> turned(part, former, body));
        }
        return tag.equals(former) ? body : tag;
    }

    /**
     * Whether there is something in it to undo on this body that the game has made of a being it names. What only a villager
     * has waits in one that was bitten, for it can be cured.
     */
    boolean isFor(LivingEntity body) {
        return lasting || back.isEmpty() || body instanceof ZombieVillager
                || back.stream().anyMatch(piece -> !piece.being().equals(body.getUUID()) || piece.isFor(body));
    }
}
