package rotp.addons.twoh.client.overwrite.page;

import java.util.List;

/**
 * One scrolled list of the Truth Page (owner, 2026-11-26: every list that can overflow has a draggable bar and fast
 * paging): its offset into the content, the core's paper bar (PaperKit: 5 pixels wide, a thumb at least 18 tall), and
 * the ways to move it: the wheel, dragging the thumb, a click on the track (a page toward the click), Page Up and Page
 * Down, Home and End. Pure: the screen tells it the area and the content's height each frame.
 */
public final class PaperScroll {
    /** The core's paper bar width (PaperKit.SCROLL_BAR_WIDTH). */
    public static final int BAR_W = 5;
    public static final int MIN_THUMB = 18;

    private int top;
    private int height = 1;
    private int content;
    private int offset;
    /** Where on the thumb it was grabbed, while dragging; -1 when not. */
    private int grab = -1;
    /** What the chosen row was last brought whole into view for: the choice, the area's height, the row's height. */
    private List<Object> shownFor;

    /** This frame's area and content height; the offset stays inside. */
    public void layout(int top, int height, int content) {
        this.top = top;
        this.height = Math.max(1, height);
        this.content = Math.max(0, content);
        clamp();
    }

    public int offset() {
        return offset;
    }

    public int maxOffset() {
        return Math.max(0, content - height);
    }

    public boolean scrolls() {
        return content > height;
    }

    public void setOffset(int value) {
        offset = value;
        clamp();
    }

    private void clamp() {
        offset = Math.max(0, Math.min(maxOffset(), offset));
    }

    public int thumbHeight() {
        if (!scrolls()) {
            return height;
        }
        return Math.max(MIN_THUMB, Math.min(height - 4, height * height / content));
    }

    public int thumbTop() {
        int max = maxOffset();
        return top + (max == 0 ? 0 : (int) ((long) (height - thumbHeight()) * offset / max));
    }

    /** The wheel: {@code rows} rows of {@code rowHeight} per notch, down for a negative wheel value as vanilla. */
    public void wheel(double scrollY, int rowHeight) {
        setOffset(offset - (int) Math.round(scrollY * rowHeight * 1.5));
    }

    /** Page Up / Page Down: the area's height less one row, so a row stays in view across the jump. */
    public void page(int direction, int rowHeight) {
        setOffset(offset + direction * Math.max(rowHeight, height - rowHeight));
    }

    public void home() {
        setOffset(0);
    }

    public void end() {
        setOffset(maxOffset());
    }

    /**
     * The least move that brings a row ({@code rowTop} down the content, {@code rowHeight} tall) whole into the area;
     * a row taller than the area shows its top. Nothing moves when it is already whole in view.
     */
    public void reveal(int rowTop, int rowHeight) {
        if (rowTop < offset || rowHeight > height) {
            setOffset(rowTop);
        }
        else if (rowTop + rowHeight > offset + height) {
            setOffset(rowTop + rowHeight - height);
        }
    }

    /**
     * Keeps the list's chosen row from being cut by its edges (coordinator 12-03): the row is brought whole into view
     * when the choice, the area's height or the row's height differs from the last call's, so a new choice, a page
     * opened on a choice, or a detail growing under the list shows it whole again; in between the wheel and the bar
     * may still move it away. A null {@code chosen} or a negative {@code rowTop} (not listed now) forgets it. Called
     * after this frame's {@link #layout}.
     */
    public void keepInView(Object chosen, int rowTop, int rowHeight) {
        if (chosen == null || rowTop < 0) {
            shownFor = null;
            return;
        }
        List<Object> key = List.of(chosen, height, rowHeight);
        if (!key.equals(shownFor)) {
            reveal(rowTop, rowHeight);
            shownFor = key;
        }
    }

    /** The chosen row was chosen again: the next {@link #keepInView} brings it whole into view even if unchanged. */
    public void showChosenAgain() {
        shownFor = null;
    }

    /**
     * A press on the bar's column at {@code mouseY}: on the thumb it starts a drag; above or below it, it moves a page
     * toward the click. Returns false when the list does not scroll.
     */
    public boolean press(double mouseY, int rowHeight) {
        if (!scrolls()) {
            return false;
        }
        int thumbTop = thumbTop();
        if (mouseY >= thumbTop && mouseY < thumbTop + thumbHeight()) {
            grab = (int) mouseY - thumbTop;
        }
        else {
            page(mouseY < thumbTop ? -1 : 1, rowHeight);
        }
        return true;
    }

    /**
     * A press anywhere, for a list whose bar is drawn at {@code barX}: on that bar it is a {@link #press}, with a pixel to
     * spare at either side. Returns false beside the bar and when the list does not scroll.
     */
    public boolean pressBar(double mouseX, double mouseY, int barX, int rowHeight) {
        return mouseX >= barX - 1 && mouseX < barX + BAR_W + 1 && mouseY >= top && mouseY < top + height
                && press(mouseY, rowHeight);
    }

    /** Dragging: the thumb follows the pointer, kept where it was grabbed. */
    public void drag(double mouseY) {
        if (grab < 0) {
            return;
        }
        int span = height - thumbHeight();
        if (span <= 0) {
            return;
        }
        double at = mouseY - grab - top;
        setOffset((int) Math.round(at * maxOffset() / span));
    }

    public boolean dragging() {
        return grab >= 0;
    }

    public void release() {
        grab = -1;
    }

    /** Whether the content above or below the area is cut, for the empty_scroll shadows. */
    public boolean cutAbove() {
        return offset > 0;
    }

    public boolean cutBelow() {
        return offset < maxOffset();
    }

    /**
     * The row top nearest to {@code offset} for rows of these heights, no further than {@code max}; the end of the list
     * ({@code max}) stays where it is, so the last row can always be read whole.
     */
    public static int rowTop(int[] heights, int offset, int max) {
        if (offset >= max) {
            return max;
        }
        int top = 0;
        for (int h : heights) {
            if (offset < top + h) {
                int next = top + h;
                return offset - top <= next - offset || next > max ? top : next;
            }
            top += h;
        }
        return offset;
    }
}
