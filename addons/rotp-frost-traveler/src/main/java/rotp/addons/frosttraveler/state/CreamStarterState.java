package rotp.addons.frosttraveler.state;

import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.neoforge.common.util.INBTSerializable;

public final class CreamStarterState
        implements INBTSerializable<CompoundTag> {
    public static final int DEFAULT_AMMO = 300;
    public static final int MAX_AMMO = 600;
    public static final int MAX_INFUSED_SHOTS = 60;

    private int ammo = DEFAULT_AMMO;
    private SprayMode mode = SprayMode.ATTACK;
    private String standSkin = "";
    @Nullable private Infusion infusion;
    private long infusionRevision;
    @Nullable private UUID infusionWrite;

    public record Infusion(PotionContents potion, int shots) {
        public static final Codec<Infusion> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PotionContents.CODEC.fieldOf("potion").forGetter(Infusion::potion),
                Codec.intRange(1, MAX_INFUSED_SHOTS).fieldOf("shots").forGetter(Infusion::shots))
                .apply(instance, Infusion::new));

        private SprayMode sprayMode() {
            for (var effect : potion.getAllEffects()) {
                if (!effect.getEffect().value().isBeneficial()) {
                    return SprayMode.ATTACK;
                }
            }
            return SprayMode.HEAL;
        }
    }

    @Nullable
    public Infusion infusion() {
        return infusion;
    }

    public void infuse(PotionContents contents) {
        ++infusionRevision;
        infusionWrite = null;
        infusion = ammo > 0 ? new Infusion(contents, Math.min(ammo, MAX_INFUSED_SHOTS)) : null;
    }

    public long infusionRevision() {
        return infusionRevision;
    }

    @Nullable
    public UUID infusionWrite() {
        return infusionWrite;
    }

    /** A zero-dose write removes the component but keeps its undo identity until replacement or exhaustion. */
    public void writeInfusion(PotionContents potion, int shots, @Nullable UUID recordId) {
        int doses = Math.min(shots, Math.min(ammo, MAX_INFUSED_SHOTS));
        infusion = doses > 0 ? new Infusion(potion, doses) : null;
        ++infusionRevision;
        infusionWrite = recordId;
    }

    public PotionContents sprayDose() {
        return infusion != null && infusion.sprayMode() == mode
                ? infusion.potion() : PotionContents.EMPTY;
    }

    /** Spend the carried dose before clamping to the remaining flesh, so the last drop counts once. */
    public void onSprayEmitted(PotionContents dose, boolean infiniteMaterials) {
        if (!infiniteMaterials && dose.hasEffects() && infusion != null) {
            int remaining = infusion.shots() - 1;
            infusion = remaining > 0 ? new Infusion(dose, remaining) : null;
            if (remaining == 0) {
                infusionWrite = null;
            }
        }
        consumeAmmo(1);
    }

    public int ammo() {
        return ammo;
    }

    public void setAmmo(int ammo) {
        this.ammo = Math.max(0, Math.min(MAX_AMMO, ammo));
        if (this.ammo == 0) {
            infusionWrite = null;
        }
        if (infusion != null && infusion.shots() > this.ammo) {
            infusion = this.ammo > 0 ? new Infusion(infusion.potion(), this.ammo) : null;
        }
    }

    public boolean consumeAmmo(int amount) {
        if (amount <= 0 || ammo < amount) {
            return false;
        }
        setAmmo(ammo - amount);
        return true;
    }

    public SprayMode mode() {
        return mode;
    }

    public void toggleMode() {
        mode = mode == SprayMode.ATTACK
                ? SprayMode.HEAL
                : SprayMode.ATTACK;
    }

    public String standSkin() {
        return standSkin;
    }

    public void setStandSkin(String standSkin) {
        this.standSkin = standSkin != null ? standSkin : "";
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Ammo", ammo);
        tag.putString("Mode", mode.name());
        tag.putString("StandSkin", standSkin);
        tag.putLong("InfusionRevision", infusionRevision);
        if (infusionWrite != null) {
            tag.putUUID("InfusionWrite", infusionWrite);
        }
        if (infusion != null) {
            tag.put("Infusion", Infusion.CODEC.encodeStart(
                    provider.createSerializationContext(NbtOps.INSTANCE), infusion).getOrThrow());
        }
        return tag;
    }

    @Override
    public void deserializeNBT(
            HolderLookup.Provider provider, CompoundTag tag) {
        try {
            mode = SprayMode.valueOf(tag.getString("Mode"));
        } catch (IllegalArgumentException ignored) {
            mode = SprayMode.ATTACK;
        }
        standSkin = tag.getString("StandSkin");
        infusionRevision = tag.getLong("InfusionRevision");
        infusionWrite = tag.hasUUID("InfusionWrite") ? tag.getUUID("InfusionWrite") : null;
        infusion = tag.contains("Infusion")
                ? Infusion.CODEC.parse(provider.createSerializationContext(NbtOps.INSTANCE),
                        tag.get("Infusion")).result().orElse(null)
                : null;
        setAmmo(tag.contains("Ammo")
                ? tag.getInt("Ammo")
                : DEFAULT_AMMO);
    }

    public enum SprayMode {
        ATTACK,
        HEAL
    }
}
