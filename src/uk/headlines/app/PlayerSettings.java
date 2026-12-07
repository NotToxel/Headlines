package uk.headlines.app;

import android.content.Context;
import android.content.SharedPreferences;

final class PlayerSettings {
    static final float[] SPEEDS = {0.75f, 1f, 1.15f, 1.25f, 1.5f, 1.75f, 2f};
    static final String SPEED = "speed";
    static final String NORMALIZE = "normalize";
    static final String SILENCE = "skip_silence";
    static final String ADS = "skip_ads";
    static final String START = "trim_start";
    static final String END = "trim_end";
    final SharedPreferences values;

    PlayerSettings(Context context) {
        values = context.getSharedPreferences("player_settings", Context.MODE_PRIVATE);
    }

    float speed() { return values.getFloat(SPEED, 1f); }
    boolean normalize() { return values.getBoolean(NORMALIZE, true); }
    boolean silence() { return values.getBoolean(SILENCE, false); }
    boolean ads() { return values.getBoolean(ADS, false); }
    int trimStart() { return values.getInt(START, 0) * 1000; }
    int trimEnd() { return values.getInt(END, 0) * 1000; }

    static String label(float speed) {
        return new java.text.DecimalFormat("0.##").format(speed) + "×";
    }
}
