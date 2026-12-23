package uk.headlines.app;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WidgetModeTest {
    @Test public void upcomingFollowsTheCurrentBulletinAndStopsAtTheEnd() {
        assertEquals(new kotlin.ranges.IntRange(1, 3), WidgetStyleKt.widgetUpcoming(1, 8, 344, 1f));
        assertEquals(new kotlin.ranges.IntRange(4, 4), WidgetStyleKt.widgetUpcoming(4, 5, 320, 1f));
        assertTrue(WidgetStyleKt.widgetUpcoming(5, 5, 320, 1f).isEmpty());
        assertEquals(new kotlin.ranges.IntRange(0, 2), WidgetStyleKt.widgetUpcoming(0, 5, 316, 1f));
        assertTrue(WidgetStyleKt.widgetUpcoming(0, 0, 320, 1f).isEmpty());
    }

    @Test public void previewLeavesRoomForControlsAndLargerFonts() {
        assertTrue(WidgetStyleKt.widgetUpcoming(1, 5, 180, 1f).isEmpty());
        assertEquals(new kotlin.ranges.IntRange(1, 1), WidgetStyleKt.widgetUpcoming(1, 5, 248, 1f));
        assertEquals(new kotlin.ranges.IntRange(1, 2), WidgetStyleKt.widgetUpcoming(1, 5, 296, 1f));
        assertTrue(WidgetStyleKt.widgetUpcoming(1, 5, 272, 2f).isEmpty());
    }

    @Test public void skipButtonsNeedSpaceForEveryConfiguredControl() {
        assertFalse(WidgetStyleKt.widgetJumps(350, 116, 10, 10, 1f));
        assertFalse(WidgetStyleKt.widgetJumps(260, 180, 10, 10, 1f));
        assertTrue(WidgetStyleKt.widgetJumps(260, 180, 0, 5, 1f));
        assertTrue(WidgetStyleKt.widgetJumps(320, 180, 10, 10, 1f));
        assertFalse(WidgetStyleKt.widgetJumps(320, 180, 10, 10, 2f));
    }

    @Test public void oneRowWidgetsKeepCompactControls() {
        assertFalse(TransportKt.expandedWidget(0));
        assertFalse(TransportKt.expandedWidget(96));
        assertTrue(TransportKt.expandedWidget(112));
        assertTrue(TransportKt.expandedWidget(180));
    }

    @Test public void onlyTransportCommandsUseTheWidgetReceiver() {
        assertTrue(TransportKt.isWidgetControl(PlaybackService.TOGGLE));
        assertTrue(TransportKt.isWidgetControl(PlaybackService.NEXT));
        assertTrue(TransportKt.isWidgetControl(PlaybackService.STOP));
        assertFalse(TransportKt.isWidgetControl(PlaybackActions.LATEST));
        assertFalse(TransportKt.isWidgetControl(null));
    }

    @Test public void missingSessionAlwaysRestoresLaunchControls() {
        assertEquals(WidgetMode.ACTIVE, TransportKt.widgetMode(true, false));
        assertEquals(WidgetMode.LOADING, TransportKt.widgetMode(true, true));
        assertEquals(WidgetMode.IDLE, TransportKt.widgetMode(false, true));
        assertEquals(WidgetMode.IDLE, TransportKt.widgetMode(false, false));
    }
}
