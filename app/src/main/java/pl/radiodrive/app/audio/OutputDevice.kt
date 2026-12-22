package pl.radiodrive.app.audio

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.DeviceAudioProfile

internal fun hasDspSettingsChanged(a: AppSettings, b: AppSettings): Boolean =
    a.bitPerfectDirect != b.bitPerfectDirect ||
        a.eqEnabled != b.eqEnabled ||
        a.eqPreset != b.eqPreset ||
        a.eqBandGainsDb != b.eqBandGainsDb ||
        a.bassBoostStrength != b.bassBoostStrength ||
        a.stereoWidthPercent != b.stereoWidthPercent ||
        a.crossfeedEnabled != b.crossfeedEnabled ||
        a.tubeWarmthPercent != b.tubeWarmthPercent ||
        a.carCompressorEnabled != b.carCompressorEnabled ||
        a.limiterEnabled != b.limiterEnabled ||
        a.psychoacousticContourEnabled != b.psychoacousticContourEnabled ||
        a.replayGainMode != b.replayGainMode ||
        a.replayGainPreampDb != b.replayGainPreampDb

internal fun buildDeviceProfileFromSettings(key: String, label: String, s: AppSettings) =
    DeviceAudioProfile(
        deviceKey = key,
        deviceLabel = label,
        bitPerfectDirect = s.bitPerfectDirect,
        eqEnabled = s.eqEnabled,
        eqPreset = s.eqPreset,
        eqBandGainsDb = s.eqBandGainsDb,
        bassBoostStrength = s.bassBoostStrength,
        stereoWidthPercent = s.stereoWidthPercent,
        crossfeedEnabled = s.crossfeedEnabled,
        tubeWarmthPercent = s.tubeWarmthPercent,
        carCompressorEnabled = s.carCompressorEnabled,
        limiterEnabled = s.limiterEnabled,
        psychoacousticContourEnabled = s.psychoacousticContourEnabled
    )

internal fun detectActiveAudioDeviceIdentity(audioManager: AudioManager?): Pair<String, String> {
    val am = audioManager ?: return "SPEAKER" to "Głośnik telefonu"
    val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val preferred = outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    } ?: outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
    } ?: outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
    } ?: outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    }
    if (preferred == null) return "SPEAKER" to "Głośnik telefonu"
    val name = preferred.productName?.toString()?.trim().orEmpty()
    return when (preferred.type) {
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> {
            val lbl = name.ifBlank { "USB DAC" }
            "USB:$lbl" to lbl
        }
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> {
            val lbl = name.ifBlank { "Bluetooth Audio" }
            "BT:$lbl" to lbl
        }
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "WIRED" to "Słuchawki przewodowe"
        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            preferred.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        ) {
            val lbl = name.ifBlank { "Bluetooth LE" }
            "BT:$lbl" to lbl
        } else {
            "SPEAKER" to "Głośnik telefonu"
        }
    }
}

internal fun readSystemMusicVolumeFraction(audioManager: AudioManager?): Double {
    val am = audioManager ?: return 1.0
    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVol)
    return curVol.toDouble() / maxVol.toDouble()
}
