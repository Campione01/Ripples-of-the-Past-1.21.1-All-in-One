package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import rotp.core.subsystems.history.apply.Recovery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.Villager;

/**
 * The beds, workplaces and bells that villagers hold. The game counts a claim at the block, apart from the villager
 * who remembers it: one who goes has to give it up, one who comes takes it again or forgets it.
 */
final class AreaClaims {
	private record Claim(ServerLevel level, BlockPos pos, Holder<PoiType> type) {}

	private final List<Claim> givenUp = new ArrayList<>();
	private final List<Claim> taken = new ArrayList<>();
	/** Claims, whoever's they are, on blocks that were written over: the count goes with the block. */
	private final List<Claim> writtenOver = new ArrayList<>();

	/** A villager who goes. One who is dying has given everything up already. */
	void giveUp(Villager villager) {
		if (!villager.isAlive()) {
			return;
		}
		for (MemoryModuleType<GlobalPos> memory : Villager.POI_MEMORIES.keySet()) {
			Claim claim = claimOf(villager, memory);
			if (claim != null && claim.level().getPoiManager().release(claim.pos())) {
				givenUp.add(claim);
			}
		}
	}

	/** A villager who came: what somebody else holds by now, or what is gone, is forgotten. */
	void take(Villager villager) {
		for (MemoryModuleType<GlobalPos> memory : Villager.POI_MEMORIES.keySet()) {
			if (villager.getBrain().getMemory(memory).isEmpty()) {
				continue;
			}
			Claim claim = claimOf(villager, memory);
			if (claim != null && take(claim)) {
				taken.add(claim);
			}
			else {
				villager.getBrain().eraseMemory(memory);
			}
		}
	}

	/** Before the block at a point of interest is written over. */
	@SuppressWarnings("deprecation")
	void remember(ServerLevel level, BlockPos pos) {
		PoiManager places = level.getPoiManager();
		places.getType(pos).ifPresent(type -> {
			for (int held = type.value().maxTickets() - places.getFreeTickets(pos); held > 0; held--) {
				writtenOver.add(new Claim(level, pos, type));
			}
		});
	}

	/** Once the blocks are back. */
	void undoWrittenOver() {
		takeAll(writtenOver);
	}

	void undoGivenUp() {
		takeAll(givenUp);
	}

	void undoTaken() {
		Recovery recovery = new Recovery();
		for (Claim claim : taken) {
			recovery.attempt(() -> {
				if (claim.level().getPoiManager().getType(claim.pos()).isPresent()) {
					claim.level().getPoiManager().release(claim.pos());
				}
			});
		}
		taken.clear();
		recovery.throwIfFailed();
	}

	private static void takeAll(List<Claim> claims) {
		Recovery recovery = new Recovery();
		for (Claim claim : claims) {
			recovery.attempt(() -> take(claim));
		}
		claims.clear();
		recovery.throwIfFailed();
	}

	private static boolean take(Claim claim) {
		return claim.level().getPoiManager().take(type -> type.equals(claim.type()),
				(type, pos) -> pos.equals(claim.pos()), claim.pos(), 1).isPresent();
	}

	/** Null if the villager remembers nothing of this kind, or the place is not what they remember. */
	private static Claim claimOf(Villager villager, MemoryModuleType<GlobalPos> memory) {
		Optional<GlobalPos> place = villager.getBrain().getMemory(memory);
		if (place.isEmpty() || !(villager.level() instanceof ServerLevel own)) {
			return null;
		}
		ServerLevel level = own.getServer().getLevel(place.get().dimension());
		if (level == null) {
			return null;
		}
		BlockPos pos = place.get().pos();
		return level.getPoiManager().getType(pos).filter(type -> Villager.POI_MEMORIES.get(memory).test(villager, type))
				.map(type -> new Claim(level, pos, type)).orElse(null);
	}
}
