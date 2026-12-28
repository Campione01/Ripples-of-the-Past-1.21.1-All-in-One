package org.confluence.mod.common.entity.boss;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Level;

/** Record the ritual callbacks separately from the clone's unconditional discard. */
public final class LunaticCultist extends BaseBoss {
	public DamageSource encounterHit;
	public LunaticCultistClone struckClone;
	public int cloneHits;

	public LunaticCultist(Level level) { super(level); }

	boolean isPerformingRitual() { return struckClone == null; }

	void onEncounterHurt(DamageSource source) { encounterHit = source; }

	void onCloneHit(LunaticCultistClone clone) {
		cloneHits++;
		struckClone = clone;
	}
}
