package rotp.core.api.history;

/**
 * The result of one area write.
 *
 * @param refusal {@link AreaRefusal#NONE} if the place was written, otherwise why not
 * @param counts  what was changed; {@link AreaCounts#NONE} if nothing was
 */
public record AreaWritten(AreaRefusal refusal, AreaCounts counts) {

	public static AreaWritten refused(AreaRefusal refusal) {
		return new AreaWritten(refusal, AreaCounts.NONE);
	}

	public boolean written() {
		return refusal == AreaRefusal.NONE;
	}
}
