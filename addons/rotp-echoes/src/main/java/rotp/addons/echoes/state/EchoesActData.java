package rotp.addons.echoes.state;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

/** The disc grants forms, without granting Resolve or training. Synced with the active slot's own data. */
public final class EchoesActData extends StandTypePersistentData {
    private int reached;

    public EchoesActData(StandType type) {
        super(type);
    }

    public int reached() {
        return Math.max(reached, EchoesForms.actOf(getPowerType()));
    }

    void remember(int act) {
        reached = Math.max(reached, act);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        tag.putInt("EchoesReached", reached);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        super.deserializeNBT(provider, tag);
        reached = tag.getInt("EchoesReached");
    }

    @Override
    public void toBuf(FriendlyByteBuf buf, boolean tracking) {
        super.toBuf(buf, tracking);
        buf.writeVarInt(reached);
    }

    @Override
    public void fromBuf(FriendlyByteBuf buf, boolean tracking) {
        super.fromBuf(buf, tracking);
        reached = buf.readVarInt();
    }
}
