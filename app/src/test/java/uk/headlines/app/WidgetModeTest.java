package uk.headlines.app;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class WidgetModeTest {
    @Test public void missingSessionAlwaysRestoresLaunchControls() {
        assertEquals(WidgetMode.ACTIVE, TransportKt.widgetMode(true, false));
        assertEquals(WidgetMode.LOADING, TransportKt.widgetMode(true, true));
        assertEquals(WidgetMode.IDLE, TransportKt.widgetMode(false, true));
        assertEquals(WidgetMode.IDLE, TransportKt.widgetMode(false, false));
    }
}
