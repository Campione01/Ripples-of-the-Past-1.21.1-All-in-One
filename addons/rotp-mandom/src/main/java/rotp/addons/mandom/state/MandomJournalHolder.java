package rotp.addons.mandom.state;

/**
 * Added to every Level by LevelBlockJournalMixin: the level's open Mandom history, or null while no Mandom user is
 * in it. A sample of an entity holds on to it and so to the level, so the history closes with its last Mandom user, with
 * the level, or with the server.
 */
public interface MandomJournalHolder {
    Object rotpMandom$journal();

    void rotpMandom$setJournal(Object journal);
}
