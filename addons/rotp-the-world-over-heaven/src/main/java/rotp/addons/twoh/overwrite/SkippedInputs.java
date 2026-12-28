package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/** Counts what the scarcity table cannot read. A big pack has tens of thousands, so only the first few are written out. */
public final class SkippedInputs implements Consumer<Supplier<String>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int EXAMPLES = 5;
    private final List<String> examples = new ArrayList<>();
    private int count;

    @Override
    public void accept(Supplier<String> reason) {
        count++;
        if (examples.size() < EXAMPLES) examples.add(reason.get());
        if (LOGGER.isTraceEnabled()) LOGGER.trace("TWOH scarcity skipped input: {}", reason.get());
    }

    @Override
    public String toString() {
        return count + " unsupported inputs, first " + examples;
    }
}
