package uk.headlines.app;

import android.content.Context;
import android.content.SharedPreferences;

final class PlayerSettings {
    static final float[] SPEEDS = {0.75f, 1f, 1.15f, 1.25f, 1.5f, 1.75f, 2f};
    static final String PLAYER_VOLUME = "player_volume";
    static final String SET_MEDIA_VOLUME = "set_media_volume";
    static final String RESTORE_MEDIA_VOLUME = "restore_media_volume";
    static final String OUTPUT_VOLUMES = "output_volumes";
    static final String SPEAKER_VOLUME = "speaker_volume";
    static final String BLUETOOTH_VOLUME = "bluetooth_volume";
    static final String CAR_VOLUME = "car_volume";
    static final String CAR_OUTPUT = "car_output";
    static final String MEDIA_VOLUME = "media_volume";
    static final int DEFAULT_MEDIA_VOLUME = 50;
    static final String SPEED = "speed";
    static final String NORMALIZE = "normalize";
    static final String SILENCE = "skip_silence";
    static final String SCAN_ADS = "scan_ads";
    static final String ADS = "skip_ads";
    static final String REPEATED_ADS = "skip_repeated_ads";
    static final String START = "trim_start";
    static final String END = "trim_end";
    static final String RESUME_CONTEXT = "resume_context";
    static final String FINISH_CHIME = "finish_chime";
    static final String ARTWORK_LINK = "artwork_link";
    static final String SHOW_BUDGET = "show_time_budget";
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
    static final String[] SOURCE_KEYS = {SPEED, PLAYER_VOLUME, NORMALIZE, FORWARD, BACK,
        INTRO, OUTRO, SILENCE, START, END, SCAN_ADS, ADS, REPEATED_ADS, AD_LEAD, AD_TAIL};
    final SharedPreferences values;
    final String sourceId;

    PlayerSettings(Context context) {
        this(context.getSharedPreferences("player_settings", Context.MODE_PRIVATE), null);
    }

    PlayerSettings(SharedPreferences preferences, String sourceId) {
        this.values = preferences;
        this.sourceId = sourceId;
    }

    PlayerSettings forSource(String id) {
        return new PlayerSettings(values, id);
    }

    String key(String setting) {
        if (sourceId == null) return setting;
        // Retain the original speed keys across upgrades and backup restores.
        return "source_" + setting + "." + sourceId;
    }

    boolean overridden(String setting) {
        return sourceId != null && values.contains(key(setting));
    }

    int overrideCount() {
        int count = 0;
        for (String setting : SOURCE_KEYS) if (overridden(setting)) count++;
        return count;
    }

    void reset(String... keys) {
        if (sourceId == null) return;
        var edit = values.edit();
        for (String setting : keys) edit.remove(key(setting));
        edit.apply();
    }

    boolean flag(String setting, boolean fallback) {
        return values.getBoolean(overridden(setting) ? key(setting) : setting, fallback);
    }

    int number(String setting, int fallback) {
        return values.getInt(overridden(setting) ? key(setting) : setting, fallback);
    }

    Float sourceSpeed(String id) {
        String key = "source_speed." + id;
        return values.contains(key) ? values.getFloat(key, 1f) : null;
    }

    int playerVolume() { return number(PLAYER_VOLUME, 100); }
    int mediaVolume() { return values.getInt(MEDIA_VOLUME, DEFAULT_MEDIA_VOLUME); }

    void setSwitch(String key, boolean enabled) {
        SharedPreferences.Editor edit = values.edit().putBoolean(key(key), enabled);
        if (OUTPUT_VOLUMES.equals(key) && enabled) {
            for (String preset : new String[]{SPEAKER_VOLUME, BLUETOOTH_VOLUME, CAR_VOLUME}) {
                if (!values.contains(preset)) edit.putInt(preset, mediaVolume());
            }
        }
        edit.apply();
    }

    String carOutput() { return values.getString(CAR_OUTPUT, ""); }

    int mediaVolume(MediaOutput output) {
        String key = output.volumeKey(values.getBoolean(OUTPUT_VOLUMES, false), carOutput());
        return values.getInt(key, mediaVolume());
    }

    static int mediaStep(int percent, int max) {
        return Math.min(max, Math.max(1, Math.round(max * percent / 100f)));
    }

    float speed() { return values.getFloat(SPEED, 1f); }
    boolean normalize() { return flag(NORMALIZE, true); }
    boolean silence() { return flag(SILENCE, false); }
    boolean ads() { return flag(ADS, false); }
    boolean repeatedAds() { return flag(REPEATED_ADS, false); }
    int finishChimeVolume(int current, int size, boolean replacing) {
        if (current < 0 || current != size - 1 || replacing || !values.getBoolean(FINISH_CHIME, false)) return 0;
        return Math.round(playerVolume() * 0.4f);
    }
    boolean playOnOpen() { return values.getBoolean(PLAY_ON_OPEN, false); }
    boolean intro() { return flag(INTRO, false); }
    boolean outro() { return flag(OUTRO, false); }
    int adLead() { return number(AD_LEAD, DEFAULT_AD_LEAD) * 1000; }
    int adTail() { return number(AD_TAIL, DEFAULT_AD_TAIL) * 1000; }
    int forward() { return number(FORWARD, DEFAULT_FORWARD); }
    int back() { return number(BACK, 0); }
    int trimStart() { return number(START, 0) * 1000; }
    int trimEnd() { return number(END, 0) * 1000; }

    static String label(float speed) {
        return new java.text.DecimalFormat("0.##").format(speed) + "×";
    }
}
