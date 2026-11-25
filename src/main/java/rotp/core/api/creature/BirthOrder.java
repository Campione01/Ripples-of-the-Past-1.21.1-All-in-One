package rotp.core.api.creature;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * One order a player picks before his Stand makes a creature (創生後指令, a birth order), kept for him per profile: the
 * order and its parameter (a time for the timed ones, a stance's mode; none for the rest, an origin found at birth).
 */
public record BirthOrder(ResourceLocation orderId, OrderParam param) {
	public BirthOrder {
		Objects.requireNonNull(orderId, "orderId");
		Objects.requireNonNull(param, "param");
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putString("Id", orderId.toString());
		tag.put("Param", param.save());
		return tag;
	}

	@Nullable
	public static BirthOrder load(CompoundTag tag) {
		ResourceLocation id = ResourceLocation.tryParse(tag.getString("Id"));
		return id != null ? new BirthOrder(id, OrderParam.load(tag.getCompound("Param"))) : null;
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeResourceLocation(orderId);
		param.write(buf);
	}

	public static BirthOrder read(FriendlyByteBuf buf) {
		return new BirthOrder(buf.readResourceLocation(), OrderParam.read(buf));
	}
}
