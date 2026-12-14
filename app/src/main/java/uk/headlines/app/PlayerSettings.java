package uk.headlines.app;

import android.content.Context;
import android.content.SharedPreferences;

final class PlayerSettings {
    static final float[] SPEEDS = {0.75f, 1f, 1.15f, 1.25f, 1.5f, 1.75f, 2f};
    static final String SPEED = "speed";
    static final String NORMALIZE = "normalize";
    static final String SILENCE = "skip_silence";
    static final String ADS = "skip_ads";
    static final String REPEATED_ADS = "skip_repeated_ads";
    static final String START = "trim_start";
    static final String END = "trim_end";
    static final String PLAY_ON_OPEN = "play_on_open";
    static final String INTRO = "skip_intro";
    static final String OUTRO = "skip_outro";
    static final String AD_LEAD = "ad_lead";
    static final String AD_TAIL = "ad_tail";
    static final String FORWARD = "forward_seconds";
    static final String BACK = "back_seconds";
    static final int DEFAULT_AD_LEAD = 1;
    static final int DEFAULT_AD_TAIL = 1;
    static final int DEFAULT_FORWARD = 5;
    final SharedPreferences values;

    PlayerSettings(Context context) {
        values = context.getSharedPreferences("player_settings", Context.MODE_PRIVATE);
    }

    Float sourceSpeed(String id) {
        String key = "source_speed." + id;
        return values.contains(key) ? values.getFloat(key, 1f) : null;
    }

    float speed() { return values.getFloat(SPEED, 1f); }
    boolean normalize() { return values.getBoolean(NORMALIZE, true); }
    boolean silence() { return values.getBoolean(SILENCE, false); }
    boolean ads() { return values.getBoolean(ADS, false); }
    boolean repeatedAds() { return values.getBoolean(REPEATED_ADS, false); }
    boolean playOnOpen() { return values.getBoolean(PLAY_ON_OPEN, false); }
    boolean intro() { return values.getBoolean(INTRO, false); }
    boolean outro() { return values.getBoolean(OUTRO, false); }
    int adLead() { return values.getInt(AD_LEAD, DEFAULT_AD_LEAD) * 1000; }
    int adTail() { return values.getInt(AD_TAIL, DEFAULT_AD_TAIL) * 1000; }
    int forward() { return values.getInt(FORWARD, DEFAULT_FORWARD); }
    int back() { return values.getInt(BACK, 0); }
    int trimStart() { return values.getInt(START, 0) * 1000; }
    int trimEnd() { return values.getInt(END, 0) * 1000; }

    static String label(float speed) {
        return new java.text.DecimalFormat("0.##").format(speed) + "×";
    }
}
