package com.example.tools

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import com.example.model.DeviceTelemetry

object AndroidToolsController {

    fun readTelemetry(context: Context): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0L)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalBytes = statFs.totalBytes
        val availBytes = statFs.availableBytes
        val totalGb = totalBytes / (1024f * 1024f * 1024f)
        val freeGb = availBytes / (1024f * 1024f * 1024f)

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val networkStatus = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular Connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet Connected"
            else -> "Online"
        }

        val deviceLabel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})"

        return DeviceTelemetry(
            batteryPercent = batteryPct,
            charging = charging,
            batteryTempC = tempTenths / 10f,
            ramUsedMb = usedRamMb,
            ramTotalMb = totalRamMb,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            networkStatus = networkStatus,
            deviceLabel = deviceLabel,
        )
    }

    fun executeApprovedAction(
        context: Context,
        actionType: String,
        payload: String,
    ): Result<String> {
        return try {
            when (actionType.uppercase()) {
                "OPEN_URL" -> openUrl(context, payload)
                "OPEN_TOOL" -> openTool(context, payload)
                "SET_TIMER" -> setTimer(context, payload)
                "MEDIA_CONTROL" -> dispatchMediaControl(context, payload)
                "SHARE_TEXT" -> shareText(context, payload)
                else -> Result.failure(IllegalArgumentException("Unsupported action type: $actionType"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun openUrl(context: Context, rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = Uri.parse(normalized)
        require(uri.scheme == "https" || uri.scheme == "http") { "Invalid URL scheme." }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return Result.success("Opened $normalized")
    }

    private fun openTool(context: Context, toolName: String): Result<String> {
        val intent = when (toolName.trim().uppercase()) {
            "SETTINGS" -> Intent(Settings.ACTION_SETTINGS)
            "WIFI_SETTINGS" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "BLUETOOTH_SETTINGS" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "CLOCK" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            "CAMERA" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "DIALER" -> Intent(Intent.ACTION_DIAL)
            "CALCULATOR" -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_CALCULATOR
            )
            "CALENDAR" -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_CALENDAR
            )
            else -> return Result.failure(IllegalArgumentException("Unknown tool: $toolName"))
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return Result.success("Opened ${toolName.lowercase().replace('_', ' ')}")
    }

    private fun setTimer(context: Context, payload: String): Result<String> {
        val seconds = payload.trim().toIntOrNull()?.coerceIn(5, 86_400) ?: 60
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Janiya AI Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return Result.success("Timer set for $seconds seconds")
    }

    private fun dispatchMediaControl(context: Context, command: String): Result<String> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Result.failure(IllegalStateException("AudioManager unavailable"))
        val keyCode = when (command.trim().uppercase()) {
            "PLAY_PAUSE", "PLAY", "PAUSE" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "NEXT" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "PREVIOUS", "PREV" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> return Result.failure(IllegalArgumentException("Unknown media command: $command"))
        }
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return Result.success("Dispatched media control: $command")
    }

    private fun shareText(context: Context, text: String): Result<String> {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        val chooser = Intent.createChooser(sendIntent, "Share via Janiya AI").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return Result.success("Opened system share sheet")
    }
}
