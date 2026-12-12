package com.nyxkn.meditation

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.Condition
import android.util.Log
import androidx.annotation.NonNull

import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity: FlutterActivity() {
    companion object {
        private const val TAG = "MeditationDnd"
        private const val MEDITATION_RULE_NAME = "Meditation"
        private val MEDITATION_CONDITION_ID: Uri = Uri.parse("condition://com.nyxkn.meditation/meditation")
    }

    private var previousInterruptionFilter: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            disableDnd()
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            disableDnd()
        }
        super.onDestroy()
    }

    override fun configureFlutterEngine(@NonNull flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            "com.nyxkn.meditation/notificationHelper"
        ).setMethodCallHandler { call, result ->
            when (call.method) {
                "openChannelSettings" -> {
                    val channelId = call.argument<String>("channelId")
                    channelId?.let {
                        openChannelSettings(it)
                        result.success(null)
                    } ?: result.error("UNAVAILABLE", "Channel ID not available.", null)
                }

                "isChannelEnabled" -> {
                    val channelId = call.argument<String>("channelId")
                    channelId?.let {
                        result.success(isNotificationChannelEnabled(it))
                    } ?: result.error("UNAVAILABLE", "Channel ID not available.", null)
                }

                "isNotificationPolicyAccessGranted" -> {
                    result.success(isNotificationPolicyAccessGranted())
                }

                "openNotificationPolicyAccessSettings" -> {
                    openNotificationPolicyAccessSettings()
                    result.success(null)
                }

                "enableDnd" -> result.success(enableDnd())
                "disableDnd" -> result.success(disableDnd())
                else -> result.notImplemented()
            }
        }
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun isNotificationPolicyAccessGranted(): Boolean =
        notificationManager().isNotificationPolicyAccessGranted

    private fun openNotificationPolicyAccessSettings() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }

    private fun enableDnd(): Boolean {
        val manager = notificationManager()
        if (!manager.isNotificationPolicyAccessGranted) {
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return try {
                val existingEntry = manager.automaticZenRules.entries.firstOrNull {
                    it.value.conditionId == MEDITATION_CONDITION_ID
                }
                val ruleId: String = if (existingEntry != null) {
                    val existingRule = existingEntry.value
                    if (!existingRule.isEnabled) {
                        try {
                            existingRule.isEnabled = true
                            manager.updateAutomaticZenRule(existingEntry.key, existingRule)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to re-enable existing Meditation rule", e)
                        }
                    }
                    existingEntry.key
                } else {
                    val rule = AutomaticZenRule(
                        MEDITATION_RULE_NAME,
                        null,
                        ComponentName(packageName, MainActivity::class.java.name),
                        MEDITATION_CONDITION_ID,
                        null,
                        NotificationManager.INTERRUPTION_FILTER_ALARMS,
                        true
                    )
                    manager.addAutomaticZenRule(rule) ?: return false
                }

                if (manager.getAutomaticZenRule(ruleId)?.isEnabled != true) {
                    return false
                }

                manager.setAutomaticZenRuleState(
                    ruleId,
                    Condition(
                        MEDITATION_CONDITION_ID,
                        "Meditation in progress",
                        Condition.STATE_TRUE
                    )
                )
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to enable Meditation Zen rule", e)
                false
            }
        } else {
            val current = manager.currentInterruptionFilter
            return if (current == NotificationManager.INTERRUPTION_FILTER_ALL ||
                current == NotificationManager.INTERRUPTION_FILTER_PRIORITY
            ) {
                previousInterruptionFilter = current
                manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
                true
            } else {
                false
            }
        }
    }

    private fun disableDnd(): Boolean {
        val manager = notificationManager()
        if (!manager.isNotificationPolicyAccessGranted) {
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return try {
                val existingEntry = manager.automaticZenRules.entries.firstOrNull {
                    it.value.conditionId == MEDITATION_CONDITION_ID
                }
                if (existingEntry != null) {
                    manager.setAutomaticZenRuleState(
                        existingEntry.key,
                        Condition(
                            MEDITATION_CONDITION_ID,
                            "Meditation ended",
                            Condition.STATE_FALSE
                        )
                    )
                }
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to disable Meditation Zen rule", e)
                false
            }
        } else {
            val prev = previousInterruptionFilter
            previousInterruptionFilter = null
            if (prev != null) {
                manager.setInterruptionFilter(prev)
            }
            return true
        }
    }

    private fun isNotificationChannelEnabled(channelId: String): Boolean {
        val manager = notificationManager()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // For Android Oreo and above, check if the specific channel is enabled
            val channel = manager.getNotificationChannel(channelId)
            return channel?.importance != NotificationManager.IMPORTANCE_NONE
        } else {
            // For older versions, just assume true. Hopefully AwesomeNotifications takes care of that well enough
            return true;
        }
    }

    private fun openChannelSettings(channelId: String) {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        }
        startActivity(intent)
    }
}
