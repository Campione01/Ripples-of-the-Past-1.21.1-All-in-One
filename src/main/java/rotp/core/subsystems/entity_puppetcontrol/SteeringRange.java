package rotp.core.subsystems.entity_puppetcontrol;

import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** How far from its guide a steered body may go, in blocks: the reach of the Stand inside it, and not out of the guide's sight. */
public final class SteeringRange {
	/** From here on the one who steers it no longer sees the body, whatever the range. */
	private static final double UNSEEN_EDGE_BLOCKS = 8.0D;
	private static final double LEAST_BLOCKS = 16.0D;

	private SteeringRange() {}

	/** @param sightBlocks how far from the guide the body is still seen, as {@link #sightBlocks} or {@link #seenBlocks} say */
	public static double blocks(LivingEntity guide, LivingEntity body, double sightBlocks) {
		StandEntity stand = StandUtil.getSummonedStand(guide);
		double reach = stand != null && LivingComponentPossession.getEntityPossessedBy(stand) == body
				? stand.getMaxRangeForMovement(guide) : Double.MAX_VALUE;
		return Math.min(reach, Math.max(sightBlocks, LEAST_BLOCKS));
	}

	/** By the settings of the guide's client and of the server, which is where it is asked. */
	public static double sightBlocks(ServerPlayer guide, Entity body) {
		int viewChunks = Math.min(guide.requestedViewDistance(), guide.server.getPlayerList().getViewDistance());
		int trackedBlocks = guide.server.getScaledTrackingDistance(body.getType().clientTrackingRange() * 16);
		return seenBlocks(Math.min(viewChunks * 16, trackedBlocks));
	}

	/** What is left of a view distance once the body must not get lost at its edge. */
	public static double seenBlocks(int viewBlocks) {
		return viewBlocks - UNSEEN_EDGE_BLOCKS;
	}
}
