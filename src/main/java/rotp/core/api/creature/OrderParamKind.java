package rotp.core.api.creature;

/** What an order takes as its parameter. */
public enum OrderParamKind {
	NONE,
	/** An entity (by UUID). */
	ENTITY,
	/** A point in a dimension. */
	POSITION,
	/** A number of ticks. */
	TICKS,
	/** One of a few named modes. */
	MODE,
	/** A block (a position) or a non-living entity: where the Disguise order hides. */
	HIDING_PLACE,
	/** None, or an entity (an order that falls back on the issuer). */
	OPTIONAL_ENTITY,
	/** None, or a position (an order that falls back on where the creature stands). */
	OPTIONAL_POSITION;

	public boolean accepts(OrderParam param) {
		return switch (this) {
			case NONE -> param.shape() == OrderParam.Shape.NONE;
			case ENTITY -> param.shape() == OrderParam.Shape.ENTITY;
			case POSITION -> param.shape() == OrderParam.Shape.POSITION;
			case TICKS -> param.shape() == OrderParam.Shape.TICKS;
			case MODE -> param.shape() == OrderParam.Shape.MODE;
			case HIDING_PLACE -> param.shape() == OrderParam.Shape.POSITION || param.shape() == OrderParam.Shape.ENTITY;
			case OPTIONAL_ENTITY -> param.shape() == OrderParam.Shape.NONE || param.shape() == OrderParam.Shape.ENTITY;
			case OPTIONAL_POSITION -> param.shape() == OrderParam.Shape.NONE
					|| param.shape() == OrderParam.Shape.POSITION;
		};
	}
}
