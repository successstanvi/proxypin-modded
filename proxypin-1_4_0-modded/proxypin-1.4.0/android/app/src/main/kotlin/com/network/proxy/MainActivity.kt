package com.network.proxy

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import com.network.proxy.plugin.AppLifecyclePlugin
import com.network.proxy.plugin.FloatingButtonPlugin
import com.network.proxy.plugin.InstalledAppsPlugin
import com.network.proxy.plugin.PictureInPicturePlugin
import com.network.proxy.plugin.ProcessInfoPlugin
import com.network.proxy.plugin.VpnServicePlugin
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.FlutterEngineCache


class MainActivity : FlutterActivity() {
    companion object {
        private const val ENGINE_ID = "proxypin_main_engine"

        // The engine outlives any single Activity, so the plugins that belong to it must too.
        private val lifecycleChannel: AppLifecyclePlugin = AppLifecyclePlugin()
    }

    /**
     * Keep ONE Flutter engine alive for the whole life of the process.
     * The proxy server runs inside this engine, so closing the screen (back button / swipe away)
     * no longer kills the capture - the engine is simply re-attached when the app is opened again.
     */
    override fun provideFlutterEngine(context: Context): FlutterEngine? {
        val cache = FlutterEngineCache.getInstance()
        cache.get(ENGINE_ID)?.let { return it }
        val engine = FlutterEngine(context.applicationContext)
        cache.put(ENGINE_ID, engine)
        return engine
    }

    override fun shouldDestroyEngineWithHost(): Boolean = false

    override fun onResume() {
        super.onResume()
        handleFloatingButtonIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleFloatingButtonIntent(intent)
    }

    /** The floating button asked for the app to start the capture (e.g. VPN permission still needed). */
    private fun handleFloatingButtonIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(FloatingButtonService.EXTRA_START_VPN, false) != true) {
            return
        }
        intent.removeExtra(FloatingButtonService.EXTRA_START_VPN)
        VpnServicePlugin.notifyDart("overlayToggle", null)
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        pluginRegister(flutterEngine)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        lifecycleChannel.onUserLeaveHint()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration?
    ) {
        lifecycleChannel.onPictureInPictureModeChanged(isInPictureInPictureMode)
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    }

    /**
     * 注册插件
     */
    private fun pluginRegister(flutterEngine: FlutterEngine) {
        // configureFlutterEngine runs again for every new Activity that attaches to the kept-alive
        // engine; the plugins only have to be added once per engine.
        if (flutterEngine.plugins.has(VpnServicePlugin::class.java)) {
            return
        }
        flutterEngine.plugins.add(VpnServicePlugin())
        flutterEngine.plugins.add(PictureInPicturePlugin())
        flutterEngine.plugins.add(lifecycleChannel)
        flutterEngine.plugins.add(InstalledAppsPlugin())
        flutterEngine.plugins.add(ProcessInfoPlugin())
        flutterEngine.plugins.add(FloatingButtonPlugin())
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == VpnServicePlugin.REQUEST_CODE) {
            if (resultCode == RESULT_OK) {
                activity.startService(ProxyVpnService.startVpnIntent(activity))
                return
            }

            val alertDialog = Intent(applicationContext, VpnAlertDialog::class.java)
                .setAction("com.network.proxy.ProxyVpnService")
            alertDialog.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            startActivity(alertDialog)
            return
        }

        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onDestroy() {
//        activity.startService(ProxyVpnService.stopVpnIntent(activity))
        super.onDestroy()
    }

}
