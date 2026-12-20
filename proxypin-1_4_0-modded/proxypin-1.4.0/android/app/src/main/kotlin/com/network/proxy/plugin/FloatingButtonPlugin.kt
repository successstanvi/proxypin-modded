package com.network.proxy.plugin

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.network.proxy.FloatingButtonService
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.plugin.common.MethodChannel

/**
 * Dart <-> native bridge for the floating (over other apps) on/off button
 * and for the "keep running in background" helpers.
 */
class FloatingButtonPlugin : AndroidFlutterPlugin() {
    companion object {
        const val CHANNEL = "com.proxy/floatingButton"
    }

    private var appContext: Context? = null

    override fun onAttachedToEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        appContext = binding.applicationContext
        MethodChannel(binding.binaryMessenger, CHANNEL).setMethodCallHandler { call, result ->
            val context = appContext
            if (context == null) {
                result.error("no_context", "plugin not attached", null)
                return@setMethodCallHandler
            }
            when (call.method) {
                "canDrawOverlays" -> result.success(FloatingButtonService.canDrawOverlays(context))

                "requestOverlayPermission" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    result.success(null)
                }

                "show" -> {
                    if (!FloatingButtonService.canDrawOverlays(context)) {
                        result.success(false)
                    } else {
                        FloatingButtonService.show(context)
                        result.success(true)
                    }
                }

                "hide" -> {
                    FloatingButtonService.hide(context)
                    result.success(null)
                }

                "isShowing" -> result.success(FloatingButtonService.isShowing)

                "isIgnoringBatteryOptimizations" -> {
                    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                    result.success(Build.VERSION.SDK_INT < Build.VERSION_CODES.M || pm.isIgnoringBatteryOptimizations(context.packageName))
                }

                "requestIgnoreBatteryOptimizations" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    result.success(null)
                }

                else -> result.notImplemented()
            }
        }
    }
}
