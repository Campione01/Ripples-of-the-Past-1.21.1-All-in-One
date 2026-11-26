package rotp.core.api.entity;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import rotp.core.subsystems.creature.LifeClassification;

/** Shared server-side classification for creature kinds and individual entities. */
public final class LifeClassifier {
	private LifeClassifier() {}

	public enum Verdict { PLAYER, STAND, LIFE, CONSTRUCT, NOT_LIVING }

	/** Type-level verdict and the rules that matched, in order of precedence. */
	public record Signs(Verdict verdict, String decisiveRow, List<String> matchingRows) {
		public Signs {
			matchingRows = List.copyOf(matchingRows);
		}
	}

	public static Verdict of(EntityType<?> type, ServerLevel level) {
		return signs(type, level).verdict();
	}

	public static Verdict of(Entity entity) {
		return LifeClassification.classify(entity);
	}

	public static Signs signs(EntityType<?> type, ServerLevel level) {
		return LifeClassification.signs(type, level);
	}
}
