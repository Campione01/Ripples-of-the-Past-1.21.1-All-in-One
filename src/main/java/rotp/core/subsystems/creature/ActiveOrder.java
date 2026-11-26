package rotp.core.subsystems.creature;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.Directive;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderView;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/** One live order of a creature: what is saved of it, and the slots it holds while it runs. */
@ApiStatus.Internal
public final class ActiveOrder implements OrderContext {
	private static final Logger LOGGER = LogUtils.getLogger();
	public static final ResourceLocation CONTROL_KEY = JojoMod.resLoc("creature_order");

	final CreatureOrderType type;
	final UUID issuer;
	final ResourceLocation profile;
	int left;
	final int total;
	final OrderParam param;
	final boolean birth;
	final boolean implicit;
	final long sequence;
	final CompoundTag data;
	@Nullable ActiveOrder under;
	@Nullable Mob mob;
	boolean running;
	private long savedAt = Long.MIN_VALUE;
	private final Map<ControlSlot, ControlHandle> handles = new EnumMap<>(ControlSlot.class);

	ActiveOrder(CreatureOrderType type, UUID issuer, ResourceLocation profile, int ticks, OrderParam param,
			boolean birth, boolean implicit, long sequence, CompoundTag data) {
		this.type = Objects.requireNonNull(type, "type");
		this.issuer = Objects.requireNonNull(issuer, "issuer");
		this.profile = Objects.requireNonNull(profile, "profile");
		this.left = ticks;
		this.total = ticks;
		this.param = Objects.requireNonNull(param, "param");
		this.birth = birth;
		this.implicit = implicit;
		this.sequence = sequence;
		this.data = data;
	}

	private ActiveOrder(CreatureOrderType type, UUID issuer, ResourceLocation profile, int left, int total,
			OrderParam param, boolean birth, boolean implicit, long sequence, CompoundTag data) {
		this(type, issuer, profile, total, param, birth, implicit, sequence, data);
		this.left = left;
	}

	@Override
	public Mob creature() {
		return mob;
	}

	@Override
	public CreatureOrderType type() {
		return type;
	}

	@Override
	public UUID issuer() {
		return issuer;
	}

	@Override
	@Nullable
	public ServerPlayer issuerPlayer() {
		if (mob == null || !(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		if (level.getPlayerByUUID(issuer) instanceof ServerPlayer here) {
			return here;
		}
		return level.getServer().getPlayerList().getPlayer(issuer);
	}

	@Override
	public ResourceLocation profile() {
		return profile;
	}

	@Override
	public OrderParam param() {
		return param;
	}

	@Override
	@Nullable
	public Entity paramEntity() {
		return mob != null && mob.level() instanceof ServerLevel level ? param.resolveEntity(level) : null;
	}

	@Override
	public int ticksLeft() {
		return left;
	}

	@Override
	public int ticksTotal() {
		return total;
	}

	@Override
	public boolean isBirthOrder() {
		return birth;
	}

	@Override
	public boolean isImplicit() {
		return implicit;
	}

	@Override
	public CompoundTag data() {
		return data;
	}

	/** No time limit: its total is {@link rotp.core.api.creature.OrderLimits#UNLIMITED}. */
	public boolean isUnlimited() {
		return total == 0;
	}

	/** Time left to it, or no limit. */
	boolean isAlive() {
		return isUnlimited() || left > 0;
	}

	public long sequence() {
		return sequence;
	}

	public OrderGroup group() {
		return type.group();
	}

	@Override
	public ControlHandle request(ControlSlot slot, ControlBand band, Directive directive) {
		ControlHandle held = handles.get(slot);
		if (held != null && held.isLive() && held.band() == band) {
			held.update(directive);
			return held;
		}
		if (held != null) {
			held.release();
		}
		ControlHandle handle = MobControlState.get(mob).add(slot, band, directive, CONTROL_KEY);
		handles.put(slot, handle);
		return handle;
	}

	@Override
	@Nullable
	public ControlHandle handle(ControlSlot slot) {
		ControlHandle held = handles.get(slot);
		return held != null && held.isLive() ? held : null;
	}

	@Override
	public void release(ControlSlot slot) {
		ControlHandle held = handles.remove(slot);
		if (held != null) {
			held.release();
		}
	}

	void releaseAll() {
		for (ControlHandle handle : handles.values()) {
			handle.release();
		}
		handles.clear();
	}

	public OrderView view() {
		return new OrderView(type.id(), type.group(), issuer, profile, left, total, param, birth, implicit, sequence);
	}

	void resumeClock() {
		if (savedAt != Long.MIN_VALUE && !isUnlimited()) {
			long elapsed = Math.max(0, mob.level().getGameTime() - savedAt);
			left = (int) Math.max(0, left - elapsed);
			savedAt = Long.MIN_VALUE;
		}
	}

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putString("Id", type.id().toString());
		tag.putString("Group", type.group().name());
		tag.putUUID("Issuer", issuer);
		tag.putString("Profile", profile.toString());
		tag.putInt("Left", left);
		tag.putInt("Total", total);
		if (!isUnlimited() && type.behaviour().ticksWhileUnloaded() && mob != null) {
			tag.putLong("SavedAt", savedAt != Long.MIN_VALUE ? savedAt : mob.level().getGameTime());
		}
		tag.putBoolean("Birth", birth);
		tag.putBoolean("Implicit", implicit);
		tag.putLong("Seq", sequence);
		tag.put("Param", param.save());
		if (!data.isEmpty()) {
			tag.put("Data", data.copy());
		}
		if (under != null) {
			tag.put("Under", under.save());
		}
		return tag;
	}

	/** An order saved by {@link #save}; null (with a log line) for an order type no longer registered. */
	@Nullable
	static ActiveOrder load(CompoundTag tag) {
		ResourceLocation id = ResourceLocation.tryParse(tag.getString("Id"));
		CreatureOrderType type = id != null ? JojoRegistries.CREATURE_ORDERS_REG.get(id) : null;
		ResourceLocation profile = ResourceLocation.tryParse(tag.getString("Profile"));
		if (type == null || profile == null || !tag.hasUUID("Issuer")) {
			LOGGER.info("Dropped a saved creature order of an unknown type or profile: {}", tag.getString("Id"));
			return null;
		}
		ActiveOrder order = new ActiveOrder(type, tag.getUUID("Issuer"), profile, tag.getInt("Left"), tag.getInt("Total"),
				OrderParam.load(tag.getCompound("Param")), tag.getBoolean("Birth"), tag.getBoolean("Implicit"),
				tag.getLong("Seq"), tag.contains("Data", Tag.TAG_COMPOUND) ? tag.getCompound("Data").copy() : new CompoundTag());
		if (type.behaviour().ticksWhileUnloaded() && tag.contains("SavedAt", Tag.TAG_LONG)) {
			order.savedAt = tag.getLong("SavedAt");
		}
		if (tag.contains("Under", Tag.TAG_COMPOUND)) {
			order.under = load(tag.getCompound("Under"));
		}
		return order;
	}
}
