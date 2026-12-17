package rotp.core.client.entityanim;

import javax.annotation.Nullable;

import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.pose.AnimFramePose;

/** The package-private way an add-on's clip is posed, for the head chest limit's smoke test in another package. */
public final class HeadChestLimitPaths {
	private HeadChestLimitPaths() {}

	public static AnimFramePose overridePose(RotpAnimDefinition anim, AnimMolangVariables molang, boolean armsOnly,
			@Nullable Float headChestLimit) {
		return AddonStandOverride.pose(anim, molang, 10, armsOnly, headChestLimit);
	}
}
