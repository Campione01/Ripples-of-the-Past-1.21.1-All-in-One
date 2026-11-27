package rotp.core.impl.stands.goldexperience;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class LifeformBudgetConfig {
	public static final String FILE_NAME = "jojo_ripples-lifeforms.toml";
	/** The option's comment in the file, the same lines as its tooltip in English. */
	public static final String[] UNDEAD_COMMENT = {
			"Off by default: undead mobs cannot be created.",
			"Undead mobs you meet are still recorded.",
			"When on, the recorded ones appear on the Choose Lifeform page.",
			"Extracting and copying their genes follows this setting too."};
	public static final ModConfigSpec SPEC;
	private static final LifeformBudgetConfig VALUES;

	static {
		var configured = new ModConfigSpec.Builder().configure(LifeformBudgetConfig::new);
		VALUES = configured.getLeft();
		SPEC = configured.getRight();
	}

	public static LifeformBudgetConfig get() { return VALUES; }
	public final ModConfigSpec.BooleanValue lifeformAllowUndead;
	public final ModConfigSpec.DoubleValue humanoidWidth;
	public final ModConfigSpec.DoubleValue humanoidMinHeight;
	public final ModConfigSpec.DoubleValue humanoidMaxHeight;
	public final ModConfigSpec.DoubleValue humanoidHeightRatio;
	public final ModConfigSpec.DoubleValue scoreFactor;
	public final ModConfigSpec.DoubleValue mediumScore;
	public final ModConfigSpec.IntValue mediumPoints;
	public final ModConfigSpec.DoubleValue excessFactor;
	public final ModConfigSpec.IntValue kindMax;
	public final ModConfigSpec.DoubleValue flyingFactor;
	public final ModConfigSpec.DoubleValue rangedFactor;
	public final ModConfigSpec.DoubleValue explosiveFactor;
	public final ModConfigSpec.DoubleValue standFactor;

	public boolean allowsUndead() { return lifeformAllowUndead.get(); }

	private LifeformBudgetConfig(ModConfigSpec.Builder builder) {
		builder.push("goldExperience");
		// the core's config screen does not list this file: the comment is what a server owner reads
		lifeformAllowUndead = builder.comment(UNDEAD_COMMENT).translation(label("lifeformAllowUndead"))
				.define("lifeformAllowUndead", false);
		builder.push("humanoidBody");
		humanoidWidth = number(builder, "maxWidth", 0.8, 0.1, 16);
		humanoidMinHeight = number(builder, "minHeight", 1.2, 0.1, 16);
		humanoidMaxHeight = number(builder, "maxHeight", 2.4, 0.1, 16);
		humanoidHeightRatio = number(builder, "minHeightToWidth", 2.0, 1.0, 16);
		builder.pop();
		builder.push("lifeformPoints");
		scoreFactor = number(builder, "scoreFactor", 0.9, 0.01, 16);
		mediumScore = number(builder, "mediumScore", 7.5, 0.01, 256);
		mediumPoints = builder.translation(label("mediumPoints")).defineInRange("mediumPoints", 12, 1, 36);
		excessFactor = number(builder, "excessFactor", 0.5, 0.0, 1.0);
		kindMax = builder.translation(label("kindMax")).defineInRange("kindMax", 36, 1, 36);
		flyingFactor = number(builder, "flyingFactor", 1.25, 0.01, 16);
		rangedFactor = number(builder, "rangedFactor", 1.25, 0.01, 16);
		explosiveFactor = number(builder, "explosiveFactor", 1.5, 0.01, 16);
		standFactor = number(builder, "standFactor", 1.5, 1, 16);
		builder.pop(2);
	}

	private static ModConfigSpec.DoubleValue number(ModConfigSpec.Builder builder, String name,
			double value, double min, double max) {
		return builder.translation(label(name)).defineInRange(name, value, min, max);
	}

	private static String label(String name) {
		return "jojo.config.goldExperience." + name;
	}
}
