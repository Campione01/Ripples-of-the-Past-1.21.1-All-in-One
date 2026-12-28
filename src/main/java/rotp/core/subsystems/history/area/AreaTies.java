package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import rotp.core.subsystems.history.apply.Recovery;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.phys.Vec3;

/**
 * Who stays and rides somebody the write exchanges, or is led by them. Taking a body out of its level throws its riders
 * off, and its leads would fall to the ground a tick later. Ties between two who are exchanged are in their images.
 */
final class AreaTies {
	/** A lead tears a little beyond ten blocks. */
	private static final double LONGEST_LEAD_BLOCKS = 12.0;
	private static final double SAME_SPOT_BLOCKS = 1.0;

	private record Seat(UUID rider, UUID vehicle, int number, Vec3 at) {}

	private record Lead(UUID led, UUID holder) {}

	private final ServerLevel level;
	private final List<Seat> seats = new ArrayList<>();
	private final List<Lead> leads = new ArrayList<>();

	AreaTies(ServerLevel level, Collection<? extends Entity> exchanged) {
		this.level = level;
		Set<UUID> leaving = exchanged.stream().map(Entity::getUUID).collect(Collectors.toSet());
		for (Entity entity : exchanged) {
			List<Entity> passengers = entity.getPassengers();
			for (int number = 0; number < passengers.size(); number++) {
				UUID rider = passengers.get(number).getUUID();
				if (!leaving.contains(rider)) {
					seats.add(new Seat(rider, entity.getUUID(), number, entity.position()));
				}
			}
			for (Entity near : level.getEntities(entity, entity.getBoundingBox().inflate(LONGEST_LEAD_BLOCKS))) {
				if (near instanceof Leashable led && led.getLeashHolder() == entity && !leaving.contains(near.getUUID())) {
					leads.add(new Lead(near.getUUID(), entity.getUUID()));
				}
			}
		}
		// whoever sits in front steers
		seats.sort(Comparator.comparingInt(Seat::number));
	}

	/**
	 * After an exchange, in either direction: riders take their seats in the body that has come for the old one if it is
	 * where they sat, and leads are tied to it. Where nobody has come, they stay as they are.
	 */
	void renew() {
		Recovery recovery = new Recovery();
		for (Seat seat : seats) {
			recovery.attempt(() -> {
				Entity rider = level.getEntity(seat.rider());
				Entity vehicle = level.getEntity(seat.vehicle());
				if (rider != null && rider.isAlive() && !rider.isPassenger() && vehicle != null && vehicle.isAlive()
						&& vehicle.position().closerThan(seat.at(), SAME_SPOT_BLOCKS)) {
					rider.startRiding(vehicle, true);
				}
			});
		}
		for (Lead lead : leads) {
			recovery.attempt(() -> {
				Entity holder = level.getEntity(lead.holder());
				if (level.getEntity(lead.led()) instanceof Leashable led && holder != null && holder.isAlive()
						&& led.getLeashHolder() != holder) {
					led.setLeashedTo(holder, true);
				}
			});
		}
		recovery.throwIfFailed();
	}
}
