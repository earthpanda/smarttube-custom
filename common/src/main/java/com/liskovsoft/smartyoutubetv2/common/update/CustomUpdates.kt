package com.liskovsoft.smartyoutubetv2.common.update

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import com.liskovsoft.appupdatechecker2.AppUpdateChecker
import com.liskovsoft.smartyoutubetv2.common.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.lang.ref.WeakReference
import java.util.WeakHashMap

class UpdateFileProvider : FileProvider()

object CustomUpdates {
    fun interface CheckActivity {
        fun supportsAutomaticCheck(activity: Activity): Boolean
    }

    private var foreground = WeakReference<Activity>(null)
    private val scopes = WeakHashMap<Activity, CoroutineScope>()
    private var activeActivities = 0
    private var checked = false

    @JvmStatic
    fun enabled(context: Context): Boolean = context.getString(R.string.app_update_repository).isNotEmpty()

    @JvmStatic
    fun initialize(app: Application, canCheckAutomatically: CheckActivity) {
        if (!enabled(app)) return
        UpdatePackage.initialize(app)
        AppUpdater.cleanupInstalled(app)
        val main = Handler(Looper.getMainLooper())
        val reset = Runnable { if (activeActivities == 0) checked = false }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                activeActivities++
                main.removeCallbacks(reset)
            }

            override fun onActivityResumed(activity: Activity) {
                foreground = WeakReference(activity)
                if (!checked && canCheckAutomatically.supportsAutomaticCheck(activity)) {
                    checked = true
                    if (AppUpdateChecker(app, null).isUpdateCheckEnabled()) {
                        check(activity, false)
                    }
                }
            }

            override fun onActivityPaused(activity: Activity) {
                if (foreground.get() === activity) foreground.clear()
            }

            override fun onActivityStopped(activity: Activity) {
                activeActivities--
                if (activeActivities == 0) main.postDelayed(reset, 500)
            }

            override fun onActivityDestroyed(activity: Activity) {
                scopes.remove(activity)?.cancel()
            }

            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        })
    }

    @JvmStatic
    fun checkFromSettings(context: Context) {
        val activity = foreground.get() ?: context as? Activity ?: return
        check(activity, true)
    }

    private fun check(activity: Activity, interactive: Boolean) {
        if (activity.isFinishing || activity.isDestroyed) return
        val scope = scopes.getOrPut(activity) { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
        AppUpdater.checkAndPrompt(activity, scope, activity.getString(R.string.app_update_repository), interactive)
    }
}
