package rotp.addons.twoh.client.overwrite.inplace;

/** The mouse of a screen that has just opened: until he moves it, it lies where the game put it and points at nothing. */
final class RestingMouse {
    /** In GUI pixels. The click that opened the screen shakes it by less. */
    static final double SHAKE = 2;

    private double x;
    private double y;
    private boolean placed;
    private boolean moved;

    /** Takes in where the mouse is now; whether he has moved it since the first time. */
    boolean moved(double nowX, double nowY) {
        if (!placed) {
            x = nowX;
            y = nowY;
            placed = true;
        }
        moved |= Math.hypot(nowX - x, nowY - y) > SHAKE;
        return moved;
    }
}
