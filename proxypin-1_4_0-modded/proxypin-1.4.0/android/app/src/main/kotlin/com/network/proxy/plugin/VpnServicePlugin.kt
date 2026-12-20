package com.network.proxy.plugin

import android.app.Activity
import android.content.Context
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import com.network.proxy.ProxyVpnService
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.MethodChannel

class VpnServicePlugin : AndroidFlutterPlugin() {
    companion object {
        const val CHANNEL = "com.proxy/proxyVpn"
        const val REQUEST_CODE: Int = 24

        /**
         * Channel to the Dart side. Kept static so that the floating button service can talk to Dart
         * ("overlayToggle" / "overlayState") even when no Activity is on screen.
         */
        @Volatile
        var channel: MethodChannel? = null

        fun notifyDart(method: String, argument: Any?) {
            Handler(Looper.getMainLooper()).post { channel?.invokeMethod(method, argument) }
        }
    }

    private var appContext: Context? = null

    /** Null while the app has no Activity (engine kept alive in the background). */
    private var currentActivity: Activity? = null

    override fun onAttachedToActivity(binding: ActivityPluginBinding) {
        super.onAttachedToActivity(binding)
        currentActivity = binding.activity
    }

    override fun onReattachedToActivityForConfigChanges(binding: ActivityPluginBinding) {
        super.onReattachedToActivityForConfigChanges(binding)
        currentActivity = binding.activity
    }

    override fun onDetachedFromActivity() {
        currentActivity = null
        super.onDetachedFromActivity()
    }

    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        channel?.setMethodCallHandler(null)
        channel = null
        super.onDetachedFromEngine(binding)
    }

    override fun onAttachedToEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        appContext = binding.applicationContext
        val channel = MethodChannel(binding.binaryMessenger, CHANNEL)
        VpnServicePlugin.channel = channel
        channel.setMethodCallHandler { call, result ->
            when (call.method) {
                "isRunning" -> {
                    result.success(ProxyVpnService.isRunning)
                }

                "startVpn" -> {
                    val host = call.argument<String>("proxyHost")
                    val port = call.argument<Int>("proxyPort")
                    val allowApps = call.argument<ArrayList<String>>("allowApps")
                    val disallowApps = call.argument<ArrayList<String>>("disallowApps")
                    val setSystemProxy = call.argument<Boolean>("setSystemProxy") ?: true
                    val proxyPassDomains = call.argument<ArrayList<String>>("proxyPassDomains")

                    val activity = currentActivity
                    val prepareVpn = if (activity != null) {
                        ProxyVpnService.prepareVpn(
                            activity,
                            host!!,
                            port!!,
                            allowApps,
                            disallowApps,
                            setSystemProxy,
                            proxyPassDomains
                        )
                    } else {
                        // Headless (started from the floating button): only possible when the VPN
                        // permission was already granted, otherwise the app has to be opened.
                        VpnService.prepare(appContext!!) == null
                    }
                    if (prepareVpn) {
                        startVpn(host!!, port!!, allowApps, disallowApps, setSystemProxy, proxyPassDomains)
                    }
                    result.success(prepareVpn)
                }

                "stopVpn" -> {
                    stopVpn()
                    result.success(null)
                }

                "restartVpn" -> {
                    val host = call.argument<String>("proxyHost")
                    val port = call.argument<Int>("proxyPort")
                    val allowApps = call.argument<ArrayList<String>>("allowApps")
                    val disallowApps = call.argument<ArrayList<String>>("disallowApps")
                    val setSystemProxy = call.argument<Boolean>("setSystemProxy") ?: true
                    val proxyPassDomains = call.argument<ArrayList<String>>("proxyPassDomains")

                    stopVpn()
                    startVpn(host!!, port!!, allowApps, disallowApps, setSystemProxy, proxyPassDomains)
                    result.success(null)
                }

                else -> {
                    result.notImplemented()
                }
            }
        }
    }

    /**
     * 启动vpn服务
     */
    private fun startVpn(
        host: String,
        port: Int,
        allowApps: ArrayList<String>? = arrayListOf(),
        disallowApps: ArrayList<String>? = arrayListOf(),
        setSystemProxy: Boolean = true,
        proxyPassDomains: ArrayList<String>? = null
    ) {
        val context = appContext ?: return
        val intent = ProxyVpnService.startVpnIntent(
            context,
            host,
            port,
            allowApps,
            disallowApps,
            setSystemProxy,
            proxyPassDomains
        )
        context.startService(intent)
    }

    /**
     * 停止vpn服务
     */
    private fun stopVpn() {
        val context = appContext ?: return
        context.startService(ProxyVpnService.stopVpnIntent(context))
    }
}
