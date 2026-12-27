package zone.moddev.mc.lib.gui.layout;

import zone.moddev.mc.lib.gui.model.Text;

/**
 * Measures text for layout. On the client it translates the key and asks the
 * font; at load, where no font exists, {@link #NONE} measures everything as
 * zero width. A label occupies one line, but its width can wrap a whole row.
 */
@FunctionalInterface
public interface TextMeasure {
    /** Height of one line of text, as vanilla's font. */
    int LINE_HEIGHT = 9;

    /**
     * Measures every text as zero width for font-independent load-time checks.
     */
    TextMeasure NONE = text -> 0;

    /** The width of {@code text} in GUI pixels, as it will be shown. */
    int width(Text text);
}
