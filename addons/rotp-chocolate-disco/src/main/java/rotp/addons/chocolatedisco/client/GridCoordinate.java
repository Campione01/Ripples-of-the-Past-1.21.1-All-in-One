package rotp.addons.chocolatedisco.client;

/** A column's letter as the board's rulers spell it, from A. */
public final class GridCoordinate {
    private GridCoordinate() {}

    /** A large wearer's board has more columns than the alphabet: AA follows Z. */
    public static String column(int col) {
        return (col < 26 ? "" : "A") + (char) ('A' + col % 26);
    }
}
