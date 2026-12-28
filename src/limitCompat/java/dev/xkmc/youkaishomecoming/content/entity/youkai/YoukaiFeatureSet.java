package dev.xkmc.youkaishomecoming.content.entity.youkai;

public record YoukaiFeatureSet(boolean damageCoolDown) {
	public boolean damageFilter() { return false; }
}
