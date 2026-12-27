package zone.moddev.mc.lib.gui.model.containers;
import java.util.List;

import zone.moddev.mc.lib.gui.layout.LayoutContext;
import zone.moddev.mc.lib.gui.layout.TextMeasure;
import zone.moddev.mc.lib.gui.model.Align;
import zone.moddev.mc.lib.gui.model.Common;
import zone.moddev.mc.lib.gui.model.Element;
import zone.moddev.mc.lib.gui.sync.ElementStateView;
import zone.moddev.mc.lib.gui.sync.SynchronizedElement;
/**
 * For upgrades whose synchronized settings also determine section visibility.
 */
public abstract class UpgradeSection extends BoxElement
    implements SynchronizedElement, SelectiveContainer {
    protected UpgradeSection(Common common, int padding,
        List<Element> children) {
        super(common, true, padding, 2, Align.CENTER, children);
    }
    protected abstract boolean installed(ElementStateView state);
    public boolean childVisible(Element child, ElementStateView state) {
        return installed(state);
    }
    public boolean collapsed(TextMeasure text) {
        return !installed(text instanceof LayoutContext layout
            ? layout.state()
            : ElementStateView.DEFAULTS);
    }
    @Override
    public int[] measure(TextMeasure text) {
        return collapsed(text) ? new int[]{0, 0} : super.measure(text);
    }
}
