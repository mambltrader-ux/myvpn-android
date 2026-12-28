package com.v2ray.ang.core

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.myvpn.ui.HomeActivity
import java.io.File

/** Only the disposable airplane-mode AVD, after the cold launch with no subscription. */
@RunWith(AndroidJUnit4::class)
class MyVpnNetworkDeviceTest {
    private fun labels(root: View): List<TextView> {
        if (root.visibility != View.VISIBLE) return emptyList()
        if (root is TextView) return listOf(root)
        if (root !is ViewGroup) return emptyList()
        return (0 until root.childCount).flatMap { labels(root.getChildAt(it)) }
    }

    @Test
    fun openNetworkAndCheckOfflineStatus() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(context.packageName == "ru.myvpn.app.v248.reservecheck")
        assumeTrue(InstrumentationRegistry.getArguments().getString("myvpnAvd") == "true")
        check(MmkvManager.decodeAllServerList().isEmpty())
        val stamp = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        check(context.getSharedPreferences("myvpn_ui", Context.MODE_PRIVATE).getLong("warm", -1L) == stamp)
        val intent = Intent(context, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent)
        try {
            // Traffic graphs redraw every second. Read the actual views on the main thread
            // instead of waiting for an accessibility event-free second.
            instrumentation.runOnMainSync {
                val countries = labels(activity.window.decorView).single { it.text.toString() == "Страны" }
                check((countries.parent as View).performClick())
                val hints = labels(activity.window.decorView).map { it.text.toString() }
                check(activity.getString(R.string.myvpn_auto_test) in hints)
                check(activity.getString(R.string.myvpn_auto_title) in hints)
                val tab = labels(activity.window.decorView).single { it.text.toString() == "Сеть" }
                check((tab.parent as View).performClick())
            }
            val deadline = android.os.SystemClock.elapsedRealtime() + 15000L
            var complete = false
            while (!complete && android.os.SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(200)
                instrumentation.runOnMainSync {
                    val texts = labels(activity.window.decorView).map { it.text.toString() }
                    complete = activity.getString(R.string.myvpn_answers, 0, 6) in texts
                }
            }
            assertTrue("Offline checks should finish without a success", complete)
            instrumentation.runOnMainSync {
                val root = activity.window.decorView
                val texts = labels(root).map { it.text.toString() }
                check(activity.getString(R.string.myvpn_pulse) in texts)
                check(activity.getString(R.string.myvpn_hint) in texts)
                val toggle = labels(root).single { it.text.toString() == activity.getString(R.string.myvpn_recovery) }
                    as androidx.appcompat.widget.SwitchCompat
                check(!toggle.isChecked && toggle.isEnabled)
                check(activity.getString(R.string.myvpn_recovery_hint) in texts)
                toggle.performClick()
                check(toggle.isChecked)
                toggle.performClick()
                check(!toggle.isChecked)
                check("YouTube" in texts)
                check(texts.count { it == activity.getString(R.string.myvpn_no_proxy) } == 6)
                check(texts.count { it == activity.getString(R.string.myvpn_timeout) } == 6)
                check(root.width > 0 && root.height > 0)
                val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                root.draw(Canvas(image))
                File(context.cacheDir, "myvpn-network.png").outputStream().use {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                image.recycle()
            }
            assertEquals(0, MmkvManager.decodeAllServerList().size)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
