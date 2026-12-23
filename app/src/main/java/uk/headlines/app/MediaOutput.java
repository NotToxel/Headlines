package uk.headlines.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaRouter;
import android.os.Build;

import java.util.List;

import static android.media.AudioDeviceInfo.*;

/** The output for media, independent of the device used for calls. */
record MediaOutput(Kind kind, String name, int deviceId) {
    enum Kind { SPEAKER, BLUETOOTH, USB, OTHER }

    static MediaOutput current(Context context) {
        AudioManager audio = context.getSystemService(AudioManager.class);
        if (Build.VERSION.SDK_INT >= 33) {
            AudioAttributes speech = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            List<AudioDeviceInfo> outputs = audio.getAudioDevicesForAttributes(speech);
            if (outputs.size() == 1) {
                MediaOutput output = fromDevice(outputs.get(0));
                // Some devices report the phone model instead of the accessory name.
                if (output.kind == Kind.BLUETOOTH && output.name.equals(Build.MODEL)) {
                    MediaRouter.RouteInfo selected = context.getSystemService(MediaRouter.class)
                        .getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO);
                    if (selected.getDeviceType() == MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH) {
                        return new MediaOutput(Kind.BLUETOOTH, selected.getName().toString(), output.deviceId);
                    }
                }
                return output;
            }
            if (!outputs.isEmpty()) return new MediaOutput(Kind.OTHER, "", 0);
        }

        // Older Android versions expose a selected Bluetooth route, but group
        // the speaker and wired devices under one default route.
        MediaRouter router = context.getSystemService(MediaRouter.class);
        MediaRouter.RouteInfo route = router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO);
        if (route.getDeviceType() == MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH) {
            return new MediaOutput(Kind.BLUETOOTH, route.getName().toString(), 0);
        }
        if (route == router.getDefaultRoute()) {
            for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                switch (device.getType()) {
                    case TYPE_WIRED_HEADSET, TYPE_WIRED_HEADPHONES, TYPE_USB_HEADSET, TYPE_USB_DEVICE,
                         TYPE_USB_ACCESSORY, TYPE_HDMI, TYPE_DOCK, TYPE_LINE_ANALOG, TYPE_LINE_DIGITAL,
                         TYPE_AUX_LINE, TYPE_HDMI_ARC, TYPE_HDMI_EARC:
                        return fromDevice(device);
                    default:
                        break;
                }
            }
            return new MediaOutput(Kind.SPEAKER, "", 0);
        }
        return new MediaOutput(Kind.OTHER, route.getName().toString(), 0);
    }

    static Kind classify(int type) {
        return switch (type) {
            case TYPE_BUILTIN_SPEAKER, TYPE_BUILTIN_SPEAKER_SAFE -> Kind.SPEAKER;
            case TYPE_BLUETOOTH_A2DP, TYPE_BLUETOOTH_SCO, TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER -> Kind.BLUETOOTH;
            case TYPE_USB_DEVICE, TYPE_USB_HEADSET, TYPE_USB_ACCESSORY -> Kind.USB;
            default -> Kind.OTHER;
        };
    }

    private static MediaOutput fromDevice(AudioDeviceInfo device) {
        return new MediaOutput(classify(device.getType()), device.getProductName().toString(), device.getId());
    }

    // Android's numeric device ID is only valid for the current connection.
    String carKey() {
        if (kind != Kind.BLUETOOTH && kind != Kind.USB) return "";
        return name.trim().isEmpty() || name.equals(Build.MODEL) ? "" : kind + ":" + name;
    }

    String volumeKey(boolean enabled, String car) {
        if (!enabled) return PlayerSettings.MEDIA_VOLUME;
        if (!car.isEmpty() && car.equals(carKey())) return PlayerSettings.CAR_VOLUME;
        return switch (kind) {
            case SPEAKER -> PlayerSettings.SPEAKER_VOLUME;
            case BLUETOOTH -> PlayerSettings.BLUETOOTH_VOLUME;
            default -> PlayerSettings.MEDIA_VOLUME;
        };
    }
}
