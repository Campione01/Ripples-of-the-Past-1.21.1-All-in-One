package rotp.core.subsystems.creature;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.FollowerSettings;
import rotp.core.api.creature.OrderResult;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** The server side of {@link CreaturePanels}: rows built on request, settings set for the owner only. */
@ApiStatus.Internal
public final class FollowerRosters {
	public static final int MAX_ROWS = 64;

	private FollowerRosters() {}

	public static List<FollowerRow> rowsOf(ServerPlayer owner) {
		Map<UUID, FollowerRow> rows = new LinkedHashMap<>();
		ServerLevel level = owner.serverLevel();
		UUID id = owner.getUUID();
		for (Mob mob : level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(CreaturePanels.ROSTER_RADIUS),
				mob -> mob.isAlive() && CreatureBonds.isBondedTo(mob, id))) {
			rows.put(mob.getUUID(), row(owner, mob));
		}
		for (Function<ServerPlayer, List<FollowerRow>> source : CreaturePanels.rosterSources()) {
			List<FollowerRow> added = source.apply(owner);
			if (added != null) {
				for (FollowerRow row : added) {
					rows.putIfAbsent(row.id(), row);
				}
			}
		}
		List<FollowerRow> sorted = new ArrayList<>(rows.values());
		ResourceLocation here = level.dimension().location();
		Vec3 from = owner.position();
		sorted.sort(Comparator.comparing((FollowerRow row) -> !row.orderable())
				.thenComparing(FollowerRow::permanent)
				.thenComparing(row -> !here.equals(row.dimension()))
				.thenComparingDouble(row -> row.pos().distanceToSqr(from)));
		return sorted.size() > MAX_ROWS ? List.copyOf(sorted.subList(0, MAX_ROWS)) : List.copyOf(sorted);
	}

	public static FollowerRow row(ServerPlayer owner, Mob mob) {
		FollowerSettings settings = FollowerSettings.existing(mob);
		boolean mine = settings != null && owner.getUUID().equals(settings.owner());
		Bond bond = CreatureBonds.bondOf(mob);
		CommanderProfile profile = CreaturePanels.profileFor(owner, mob);
		boolean page = profile != null && profile.creaturePage();
		long now = mob.level().getGameTime();
		GECreatedLifeformEffect record = GECreatedLifeformEffect.returnRecord(mob, owner.getUUID());
		long age = record != null ? record.getAge(now) : bond != null ? CoreBondProviders.ageOf(bond, now) : -1L;
		long bondLeft = bond != null && bond.until() != Bond.OPEN ? Math.max(0L, bond.until() - now) : -1L;
		StandPower stand = StandPower.get(mob);
		boolean hasStand = stand != null && stand.hasPower();
		return new FollowerRow(mob.getUUID(), mob.level() == owner.level() ? mob.getId() : -1,
				BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()), mob.getCustomName(), bond != null ? bond.source() : null,
				mob.getHealth(), mob.getMaxHealth(), mob.level().dimension().location(), mob.position(), true,
				mine && settings.follow(), mine ? settings.mode() : FollowerMode.IDLE,
				profile != null ? profile.followerRules() : null, CreatureOrders.active(mob),
				offered(owner, mob, profile), page ? CreatureBackpacks.slots(mob) : 0, page, age, bondLeft, false,
				hasStand ? stand.getPowerType().getId() : null, hasStand ? stand.getResolveLevel() : 0,
				record != null && record.isGeneCopy() ? record.remainingCountedTicks(now) : -1,
				record != null ? record.lifeformPoints() : 0);
	}

	// the orders the owner may give it now: its profile's list for it, given any time, fitting its kind
	private static List<ResourceLocation> offered(ServerPlayer owner, Mob mob, @Nullable CommanderProfile profile) {
		if (profile == null) {
			return List.of();
		}
		long traits = MobControlState.get(mob).traits();
		List<ResourceLocation> offered = new ArrayList<>();
		for (ResourceLocation id : profile.ordersFor(owner, mob)) {
			CreatureOrderType type = CreatureOrders.type(id);
			if (type != null && type.timing().anyTime() && type.fits(traits) && offered.size() < FollowerRow.MAX_OFFERED) {
				offered.add(id);
			}
		}
		return offered;
	}

	public static OrderResult set(ServerPlayer owner, Collection<? extends Mob> creatures, @Nullable Boolean follow,
			@Nullable FollowerMode mode) {
		if (creatures.isEmpty()) {
			return OrderResult.refused(CreatureOrders.REFUSED_NO_CREATURE);
		}
		if (creatures.size() > CreatureOrders.MAX_CREATURES_PER_ORDER) {
			return OrderResult.refused(CreatureOrders.REFUSED_TOO_MANY);
		}
		String firstRefusal = null;
		int set = 0;
		for (Mob mob : creatures) {
			FollowerSettings held = FollowerSettings.existing(mob);
			boolean his = held != null && owner.getUUID().equals(held.owner());
			boolean nextFollow = follow != null ? follow : his && held.follow();
			FollowerMode nextMode = mode != null ? mode : his ? held.mode() : FollowerMode.IDLE;
			String refusal = CreaturePanels.settingsRefusal(owner, mob, nextFollow, nextMode);
			if (refusal != null) {
				if (firstRefusal == null) {
					firstRefusal = refusal;
				}
				continue;
			}
			CommanderProfile profile = CreaturePanels.profileFor(owner, mob);
			FollowerSettings.of(mob).set(owner.getUUID(), nextFollow, nextMode, profile != null ? profile.id() : null);
			set++;
		}
		return set > 0 ? OrderResult.ordered(set) : OrderResult.refused(firstRefusal);
	}
}
