package com.sirketadi.videocep

import android.app.Application
import com.sirketadi.videocep.browser.DebugLogger
import com.sirketadi.videocep.browser.RemoteCaptureRules
import com.sirketadi.videocep.browser.WebViewPrewarmer
import com.sirketadi.videocep.download.DownloadEnqueuer
import com.sirketadi.videocep.settings.AppSettings

class VideoCepApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        DebugLogger.initialize(this)
        DebugLogger.log(
            "APP_BUILD_INFO",
            "version=${BuildConfig.VERSION_NAME} | code=${BuildConfig.VERSION_CODE} | " +
                "commit=${BuildConfig.BUILD_COMMIT} | targetSdk=${applicationInfo.targetSdkVersion} | " +
                "deviceSdk=${android.os.Build.VERSION.SDK_INT}",
        )
        if (BuildConfig.DEBUG) {
            val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, exception ->
                DebugLogger.log(
                    "CRASH",
                    "Exception in thread ${thread.name}: " +
                        "${exception.javaClass.name}: ${exception.message}\n" +
                        exception.stackTraceToString(),
                )
                defaultHandler?.uncaughtException(thread, exception)
            }
        }

        AppSettings(this).initializeWifiOnlyDefault()
        WebViewPrewarmer.prewarm(this)
        RemoteCaptureRules.initialize(this, BuildConfig.VIDEOCEP_RULES_URL)
        DownloadEnqueuer.reconcile(this)
    }
}
