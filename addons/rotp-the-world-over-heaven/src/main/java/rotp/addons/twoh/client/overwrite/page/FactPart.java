package rotp.addons.twoh.client.overwrite.page;

/** The facts that one part of the module adds to a target's lines: a class of its own, entered in {@link PageFacts#PARTS}. */
interface FactPart {
    /**
     * Tells what there is to tell of the target now. Asked at every look at the target, each client tick while its lines are
     * open: it reads what this client has been sent, and neither searches nor keeps anything.
     */
    void tell(PageFacts.Look look);
}
