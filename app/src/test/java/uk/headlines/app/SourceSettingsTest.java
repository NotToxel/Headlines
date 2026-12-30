package uk.headlines.app;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class SourceSettingsTest {
    private final Map<String, Object> data = new HashMap<>();
    private final SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
        getClass().getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "remove": data.remove(args[0]); return proxy;
                case "putBoolean": data.put((String) args[0], args[1]); return proxy;
                case "apply": return null;
                default: throw new AssertionError(method);
            }
        });
    private final SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
        getClass().getClassLoader(), new Class<?>[]{SharedPreferences.class}, (proxy, method, args) ->
            switch (method.getName()) {
                case "edit" -> editor;
                case "contains" -> data.containsKey(args[0]);
                case "getBoolean", "getFloat", "getInt" -> data.getOrDefault(args[0], args[1]);
                default -> throw new AssertionError(method);
            });
    private final PlayerSettings global = new PlayerSettings(prefs, null);
    private final PlayerSettings first = global.forSource("one");
    private final PlayerSettings second = first.forSource("two");

    @Test public void adChecksArePerSourceAndIndependentOfSkipping() {
        assertFalse(first.flag(PlayerSettings.SCAN_ADS, false));
        first.setSwitch(PlayerSettings.SCAN_ADS, true);
        second.setSwitch(PlayerSettings.SCAN_ADS, false);
        assertTrue(global.forSource("one").flag(PlayerSettings.SCAN_ADS, false));
        assertFalse(global.forSource("two").flag(PlayerSettings.SCAN_ADS, true));
        assertFalse(first.ads());
        first.reset(PlayerSettings.SCAN_ADS);
        assertFalse(first.flag(PlayerSettings.SCAN_ADS, false));
    }

    @Test public void chimeOnlyAtEndOfEnabledQueueAndRespectsVolume() {
        assertEquals(0, first.finishChimeVolume(0, 1, false));
        global.setSwitch(PlayerSettings.FINISH_CHIME, true);
        assertEquals(0, first.finishChimeVolume(0, 2, false));
        assertEquals(0, first.finishChimeVolume(1, 2, true));
        assertEquals(0, first.finishChimeVolume(-1, 0, false));
        assertEquals(40, first.finishChimeVolume(1, 2, false));
        data.put(first.key(PlayerSettings.PLAYER_VOLUME), 0);
        assertEquals(0, first.finishChimeVolume(1, 2, false));
    }

    @Test public void budgetVisibilitySurvivesSourceReset() {
        assertTrue(global.flag(PlayerSettings.SHOW_BUDGET, true));
        global.setSwitch(PlayerSettings.SHOW_BUDGET, false);
        first.reset(PlayerSettings.SOURCE_KEYS);
        assertFalse(global.flag(PlayerSettings.SHOW_BUDGET, true));
        assertEquals(0, first.overrideCount());
    }

    @Test public void explicitOffSurvivesGlobalChangesAndResetRestoresInheritance() {
        assertFalse(first.ads());
        first.setSwitch(PlayerSettings.ADS, false);
        global.setSwitch(PlayerSettings.ADS, true);
        assertFalse(first.ads());
        assertTrue(second.ads());
        assertFalse(second.repeatedAds());
        first.reset(PlayerSettings.ADS);
        assertTrue(first.ads());
        assertEquals(0, first.overrideCount());
    }

    @Test public void zeroIsAnOverrideAndTrimsAreIndependent() {
        data.put(PlayerSettings.FORWARD, 20);
        data.put(first.key(PlayerSettings.FORWARD), 0);
        data.put(first.key(PlayerSettings.PLAYER_VOLUME), 0);
        data.put(PlayerSettings.END, 3);
        data.put(first.key(PlayerSettings.START), 17);
        assertEquals(0, first.forward());
        assertEquals(20, second.forward());
        assertEquals(0, first.playerVolume());
        assertEquals(100, second.playerVolume());
        assertEquals(17000, first.trimStart());
        assertEquals(3000, first.trimEnd());
        assertEquals(0, second.trimStart());
    }

    @Test public void resetOnlyAffectsOneSourceAndPreservesLegacySpeedKeys() {
        data.put("source_speed.one", 1.5f);
        data.put("source_speed.two", 2f);
        data.put("position.one", "checkpoint");
        assertEquals(1.5f, first.sourceSpeed("one"), 0f);
        for (String key : PlayerSettings.SOURCE_KEYS) data.put(first.key(key), 1);
        assertEquals(15, first.overrideCount());
        first.reset(PlayerSettings.SOURCE_KEYS);
        assertEquals(0, first.overrideCount());
        assertEquals(2f, second.sourceSpeed("two"), 0f);
        assertEquals("checkpoint", data.get("position.one"));
        assertEquals(2, data.size());
    }

    @Test public void switchesAndIntervalsFollowTheActiveSource() {
        first.setSwitch(PlayerSettings.NORMALIZE, false);
        first.setSwitch(PlayerSettings.INTRO, true);
        first.setSwitch(PlayerSettings.OUTRO, true);
        first.setSwitch(PlayerSettings.REPEATED_ADS, true);
        first.setSwitch(PlayerSettings.SILENCE, true);
        data.put(first.key(PlayerSettings.BACK), 15);
        data.put(first.key(PlayerSettings.AD_LEAD), 2);
        data.put(first.key(PlayerSettings.AD_TAIL), 0);
        assertFalse(first.normalize());
        assertTrue(first.intro() && first.outro() && first.repeatedAds() && first.silence());
        assertEquals(15, first.back());
        assertEquals(2000, first.adLead());
        assertEquals(0, first.adTail());
        assertTrue(second.normalize());
        assertFalse(second.intro() || second.outro() || second.repeatedAds() || second.silence());
        assertEquals(0, second.back());
    }
}
