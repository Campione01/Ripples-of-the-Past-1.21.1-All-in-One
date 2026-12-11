package rotp.addons.twoh.client.diary;

/**
 * Which way to Heaven the diary shows its reader (diary brief 2): The World's own, the Whitesnake line's, or none (the
 * book stays shut). Taken from the Stand he has when the book opens; a skin never matters.
 */
public enum DiaryPath {
    OVER_HEAVEN, WHITESNAKE, NONE;

    public boolean opens() {
        return this != NONE;
    }
}
