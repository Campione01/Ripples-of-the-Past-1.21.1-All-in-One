package rotp.core.impl.stands.boyiiman;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import com.mojang.datafixers.util.Pair;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public class BoyIIManStandPartTakenEffect extends StandEffectInstance {
	/** The uniqueness reservation of a loser's whole Stand while Boy II Man keeps it. */
	public static final String CUSTODY_KEY = "jojo_ripples:boy_ii_man_custody";
	private StandInstance partsTaken;
	// kept apart from the target, which a death without keepStandOnDeath clears
	@Nullable private UUID custodyOwner;

	public BoyIIManStandPartTakenEffect(StandInstance partsTaken) {
		this(ModStandAbilities.EFFECT_BIIM_STAND_PART_TAKE.get());
		this.partsTaken = partsTaken;
	}

	public BoyIIManStandPartTakenEffect(EntityCustomEffectType<?> effectType) {
		super(effectType);
		needsTarget = true;
	}

	public StandInstance getPartsTaken() {
		return partsTaken;
	}

	@Override
	protected void start() {
		if (custodyOwner == null && partsTaken != null && partsTaken.hasPart(StandPart.MAIN_BODY)) {
			custodyOwner = getTargetUUID();
		}
	}

	@Override
	protected void tick() {}

	@Override
	protected void stop() {
		if (!level.isClientSide() && partsTaken != null) {
			LivingEntity target = getTargetLiving();
			if (target != null) {
				StandPower targetPower = PowerClass.STAND.attachGet(target);
				boolean reserved = targetPower.returnPartsToReservedStand(partsTaken);
				if (!targetPower.hasPower()) {
					if (!reserved) {
						targetPower.setStandInstance(Optional.of(partsTaken.copy()));
					}
				}
				else {
					targetPower.getStandInstance().ifPresent(stand -> {
						if (stand.getStandId().equals(partsTaken.getStandId())) {
							partsTaken.getAllParts().forEach(part -> {
								if (!stand.hasPart(part)) {
									stand.addPart(part);
								}
							});
						}
					});
				}
			}
			// the custody of a whole Stand ends here, whether it came back or not; not for a copy of the effect on a copy of
			// its user outside the world (EntitySimulations): the reservation is the real loser's
			if (custodyOwner != null && level.getServer() != null && !EntitySimulations.isSimulated(getStandUser())) {
				StandUniqueness.release(level.getServer(), custodyOwner, CUSTODY_KEY);
			}
		}
	}

	// 1.16: with keepStandOnDeath the dead loser stays the target, so the parts can still go back after respawn
	@Override
	protected boolean shouldClearTarget(Entity target, @Nullable LivingEntity targetLiving) {
		return targetLiving != null && targetLiving.isDeadOrDying()
				&& !JojoModConfig.getCommonConfigInstance(level.isClientSide()).keepStandOnDeath.get();
	}

	@Override
	public void writeAdditionalPacketData(FriendlyByteBuf buf, boolean sendingToUser) {
		super.writeAdditionalPacketData(buf, sendingToUser);
		buf.writeBoolean(partsTaken != null);
		if (partsTaken != null) {
			StandInstance.NetworkData.NETWORK_CODEC.encode(buf, StandInstance.NetworkData.wrap(partsTaken));
		}
	}

	@Override
	public void readAdditionalPacketData(FriendlyByteBuf buf, boolean clientIsUser) {
		super.readAdditionalPacketData(buf, clientIsUser);
		if (buf.readBoolean()) {
			partsTaken = StandInstance.NetworkData.NETWORK_CODEC.decode(buf).get();
		}
		else {
			partsTaken = null;
		}
	}

	@Override
	protected void writeAdditionalSaveData(CompoundTag nbt) {
		super.writeAdditionalSaveData(nbt);
		if (partsTaken != null) {
			StandInstance.CODEC.encodeStart(NbtOps.INSTANCE, partsTaken)
					.ifSuccess(partsTag -> nbt.put("PartsTaken", partsTag));
		}
		if (custodyOwner != null) {
			nbt.putUUID("CustodyOwner", custodyOwner);
		}
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag nbt) {
		super.readAdditionalSaveData(nbt);
		if (nbt.contains("PartsTaken")) {
			StandInstance.CODEC.decode(NbtOps.INSTANCE, nbt.get("PartsTaken")).result()
					.map(Pair::getFirst)
					.ifPresent(stand -> this.partsTaken = stand);
		}
		if (nbt.hasUUID("CustodyOwner")) {
			custodyOwner = nbt.getUUID("CustodyOwner");
		}
	}
}
