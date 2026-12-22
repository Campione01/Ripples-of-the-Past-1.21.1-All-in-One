package rotp.core.api.stand;

import com.mojang.serialization.Codec;

import net.minecraft.util.StringRepresentable;

/**
 * Which hand of a Stand strikes while the other or the same one holds a weapon with a {@link StandWeaponProfile}. Silver
 * Chariot does not ask it: with its rapier out both blades strike in turn, without it the weapon's hand strikes alone.
 */
public enum StandWeaponHand implements StringRepresentable {
	/** As with empty hands: the hands take turns, and a clip made for one arm keeps that arm. In data: "usual". */
	USUAL("usual"),
	/** The hand that does not hold the weapon. In data: "empty". */
	EMPTY("empty"),
	/** The hand that holds the weapon. In data: "weapon". */
	WEAPON("weapon"),
	/** Both hands in turn, with a clip made for one arm too. In data: "in_turn". */
	IN_TURN("in_turn");

	public static final Codec<StandWeaponHand> CODEC = StringRepresentable.fromEnum(StandWeaponHand::values);

	private final String serializedName;

	StandWeaponHand(String serializedName) {
		this.serializedName = serializedName;
	}

	@Override
	public String getSerializedName() {
		return serializedName;
	}
}
