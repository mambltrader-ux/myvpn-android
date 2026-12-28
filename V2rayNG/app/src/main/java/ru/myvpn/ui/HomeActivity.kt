package ru.myvpn.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.content.Context
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Base64
import androidx.appcompat.app.AlertDialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.PathParser
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import androidx.lifecycle.lifecycleScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.core.MyVpnEntryRules
import com.v2ray.ang.core.MyVpnReserve
import com.v2ray.ang.core.MyVpnRoute
import com.v2ray.ang.core.MyVpnPulse
import com.v2ray.ang.core.MyVpnRecovery
import com.v2ray.ang.core.MyVpnReachability
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import com.v2ray.ang.dto.RealPingResult
import com.v2ray.ang.dto.TestServiceMessage
import com.v2ray.ang.extension.serializable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import com.v2ray.ang.dto.entities.ProfileEntry
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------- цвета из дизайна ----------
private val BG = Color.parseColor("#07111A")
private val CARD = Color.parseColor("#0F1D29")
private val LINE = Color.parseColor("#1E3242")
private val ACC = Color.parseColor("#3EE6CF")
private val ACC_BG = Color.parseColor("#12333A")
private val VIOLET = Color.parseColor("#A78BFA")
private val TXT = Color.parseColor("#E8EDF2")
private val MUTED = Color.parseColor("#8FA3B5")
private val SOFT = Color.parseColor("#B7C6D3")
private val AMBER = Color.parseColor("#FBBF24")
private val CORAL = Color.parseColor("#F59E8B")
private val OFF = Color.parseColor("#5B6B7A")

// ---------- иконки (пути из макета, viewport 24) ----------
private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0"
private val I_SHIELD = listOf("M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6l8-3z")
private val I_SHIELD_OK = I_SHIELD + "M8.5 12l2.5 2.5 4.5-5"
private val I_BELL = listOf("M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9", "M10.3 21a1.9 1.9 0 0 0 3.4 0")
private val I_POWER = listOf("M12 3v8", "M6.4 6.4a8 8 0 1 0 11.2 0")
private val I_GLOBE = listOf(circle(12f, 12f, 9f), "M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18")
private val I_PULSE = listOf("M3 12h4l3-8 4 16 3-8h4")
private val I_USER = listOf(circle(12f, 8f, 4f), "M4 21a8 8 0 0 1 16 0")
private val I_BACK = listOf("M15 18l-6-6 6-6")
private val I_SEARCH = listOf(circle(11f, 11f, 7f), "M20 20l-3.5-3.5")
private val I_BOLT = listOf("M13 2L4 14h7l-1 8 9-12h-7z")
private val I_CHECK = listOf("M5 12l5 5L20 7")
private val I_X = listOf("M6 6l12 12M18 6L6 18")
private val I_CHEVRON = listOf("M9 6l6 6-6 6")
private val I_HELP = listOf(circle(12f, 12f, 9f), "M9.5 9.2a2.6 2.6 0 1 1 3.6 2.4c-.7.3-1.1.9-1.1 1.6v.5", "M12 16.8h.01")
    private val I_GEAR = listOf(circle(12f, 12f, 3f), "M12 2v3M12 19v3M4.2 4.2l2.1 2.1M17.7 17.7l2.1 2.1M2 12h3M19 12h3M4.2 19.8l2.1-2.1M17.7 6.3l2.1-2.1")

// ---------- доступ к движку v2rayNG через рефлексию (не ломается при обновлениях) ----------
private class Res(val ok: Boolean, val v: Any?)

private object Engine {
    val LAUNCH = listOf("com.v2ray.ang.core.LauncherManager", "com.v2ray.ang.handler.V2RayServiceManager", "com.v2ray.ang.service.V2RayServiceManager")
    val MMKV = listOf("com.v2ray.ang.handler.MmkvManager", "com.v2ray.ang.util.MmkvManager")
    val SETTINGS = listOf("com.v2ray.ang.handler.SettingsManager", "com.v2ray.ang.util.SettingsManager")
    const val MAIN = "com.v2ray.ang.ui.MainActivity"

    val log = ArrayList<String>()

    fun call(classes: List<String>, methods: List<String>, vararg args: Any?): Res {
        for (cn in classes) {
            val c = try { Class.forName(cn) } catch (e: Throwable) { continue }
            val inst = try { c.getField("INSTANCE").get(null) } catch (e: Throwable) { null }
            for (mn in methods) {
                val m = c.methods.firstOrNull { it.name == mn && it.parameterTypes.size == args.size } ?: continue
                val tag = cn.substringAfterLast('.') + "." + mn
                return try {
                    val v = m.invoke(inst, *args); if (cn in LAUNCH) log.add("$tag→${v ?: "ok"}"); Res(true, v)
                } catch (e: Throwable) {
                    val cause = (e.cause ?: e); if (cn in LAUNCH) log.add("$tag✗${cause.javaClass.simpleName}:${cause.message?.take(60)}"); Res(false, null)
                }
            }
        }
        if (classes === LAUNCH) log.add("${methods.first()}: нет")
        return Res(false, null)
    }

    fun prop(o: Any?, getter: String): Any? =
        try { o?.javaClass?.getMethod(getter)?.invoke(o) } catch (e: Throwable) { null }

    fun start(ctx: Context) = call(LAUNCH, listOf("startServiceFromToggle", "startVServiceFromToggle", "startVService", "startV2Ray"), ctx).ok
    fun stop(ctx: Context) = call(LAUNCH, listOf("stopService", "stopVService", "stopV2Ray"), ctx).ok
    fun restart(ctx: Context): Boolean {
        if (call(LAUNCH, listOf("restartService"), ctx).ok) return true
        stop(ctx); Handler(Looper.getMainLooper()).postDelayed({ start(ctx) }, 900); return true
    }
    fun selected(): String? = call(MMKV, listOf("getSelectServer")).v as? String
    fun select(guid: String) = call(MMKV, listOf("setSelectServer"), guid).ok

    fun servers(): List<Srv> {
        val list = call(MMKV, listOf("decodeAllServerList")).v as? List<*> ?: return emptyList()
        return list.mapNotNull { g ->
            val guid = g as? String ?: return@mapNotNull null
            val p = call(MMKV, listOf("decodeServerConfig"), guid).v ?: return@mapNotNull null
            val remarks = prop(p, "getRemarks")?.toString() ?: "Сервер"
            val host = prop(p, "getServer")?.toString()
            val port = prop(p, "getServerPort")?.toString()?.toIntOrNull()
            Srv(guid, remarks, host, port)
        }
    }

    val CONFIG = listOf("com.v2ray.ang.handler.AngConfigManager", "com.v2ray.ang.util.AngConfigManager")
    val SUBITEM = listOf("com.v2ray.ang.dto.SubscriptionItem", "com.v2ray.ang.model.SubscriptionItem")

    var lastErr = ""

    /** Добавляет подписку и сразу загружает серверы. Возвращает число серверов или -1 (причина в lastErr). */
    fun addSubscription(url0: String): Int {
        val url = withDev(url0)
        lastErr = ""
        val exist = try {
            com.v2ray.ang.handler.MmkvManager.decodeSubscriptions().firstOrNull { it.subscription.url.trim() == url.trim() }
        } catch (e: Throwable) { null }
        val subId = exist?.guid ?: java.util.UUID.randomUUID().toString().replace("-", "")
        try {
            val item = exist?.subscription ?: com.v2ray.ang.dto.entities.SubscriptionItem()
            item.remarks = "MyVPN"; item.url = url.trim(); item.enabled = true
            item.autoUpdate = true; item.allowInsecureUrl = true
            com.v2ray.ang.handler.MmkvManager.encodeSubscription(subId, item)
        } catch (e: Throwable) { lastErr = "подписка: ${e.javaClass.simpleName}"; return -1 }
        val body = try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 15000
            c.setRequestProperty("User-Agent", "v2rayNG/MyVPN")
            val code = c.responseCode
            if (code != 200) {
                lastErr = "сервер ответил $code"
                if (code == 403) try { com.v2ray.ang.handler.MmkvManager.removeSubscription(subId) } catch (e: Throwable) { }
                return -1
            }
            c.inputStream.bufferedReader().use { it.readText() }.trim()
        } catch (e: Throwable) { lastErr = "сеть: ${e.javaClass.simpleName}"; return -1 }
        val text = if (body.contains("://")) body else try { String(Base64.decode(body, Base64.DEFAULT)) } catch (e: Throwable) { body }
        val r = try { com.v2ray.ang.handler.AngConfigManager.importBatchConfig(text, subId, false) } catch (e: Throwable) { null }
        if (r == null || r.first <= 0) { lastErr = "импорт не сработал"; return -1 }
        removeOrphans()
        return r.first
    }

    /** Старые серверы MyVPN, добавленные до ui13 без подписки, — убираем, чтобы не было дублей. */
    fun removeOrphans() {
        try {
            val mm = com.v2ray.ang.handler.MmkvManager
            for (g in mm.decodeAllServerList()) {
                val p = mm.decodeServerConfig(g) ?: continue
                if (p.subscriptionId.isEmpty() && p.server == "185.237.186.21" && p.remarks.startsWith("🇳🇱")) mm.removeServer(g)
            }
        } catch (e: Throwable) { }
    }

    /** Обновить все подписки. Возвращает число серверов или -1. */
    fun refreshSubsNow(): Int {
        return try {
            val mm = com.v2ray.ang.handler.MmkvManager
            for (c in mm.decodeSubscriptions()) {
                val it = c.subscription
                if (it.url.startsWith("http://") && (!it.allowInsecureUrl || !it.autoUpdate)) {
                    it.allowInsecureUrl = true; it.autoUpdate = true; mm.encodeSubscription(c.guid, it)
                }
            }
            val r = com.v2ray.ang.handler.AngConfigManager.updateConfigViaSubAll()
            removeOrphans()
            if (r.successCount == 0 && r.failureCount > 0) -1 else r.configCount
        } catch (e: Throwable) { -1 }
    }

    /** Своё приложение v2rayNG исключает из VPN, поэтому проверки идём через его локальный SOCKS. */
    fun proxy(): java.net.Proxy {
        val port = SettingsManager.getSocksPort()
        return java.net.Proxy(java.net.Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
    }

    fun warmUp(ctx: Context) {
        call(SETTINGS, listOf("initApp"), ctx)
        call(listOf("com.v2ray.ang.core.CoreNativeManager", "com.v2ray.ang.handler.V2RayNativeManager", "com.v2ray.ang.util.V2RayNativeManager"), listOf("initCoreEnv"), ctx)
    }

    fun copyGeo(ctx: Context) {
        try {
            val dir = File(call(SETTINGS, listOf("userAssetPath"), ctx).v as? String ?: return)
            dir.mkdirs()
            ctx.assets.list("")?.filter { it.endsWith(".dat") }?.forEach { n ->
                val f = File(dir, n)
                if (!f.exists()) ctx.assets.open(n).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            }
        } catch (e: Throwable) { }
    }
}


// ---------- аккаунт: срок, телефоны, объявления, глушилка ----------
private object Acct {
    fun subUrls(): List<String> = try {
        com.v2ray.ang.handler.MmkvManager.decodeSubscriptions()
            .map { it.subscription.url.trim() }.filter { it.contains("/s/") }.reversed()
    } catch (e: Throwable) { emptyList() }

    /** Переезд: ссылки подписки со старого IP моста → домен. true — что-то поменяли. */
    fun migrateSubsToDomain(): Boolean {
        var changed = false
        try {
            val mm = com.v2ray.ang.handler.MmkvManager
            for (c in mm.decodeSubscriptions()) {
                val it = c.subscription
                if (it.url.contains("://185.237.186.21/")) {
                    it.url = it.url.replace("://185.237.186.21/", "://mysvyaz05.ru/")
                    it.allowInsecureUrl = true; it.autoUpdate = true
                    mm.encodeSubscription(c.guid, it); changed = true
                }
            }
        } catch (e: Throwable) { }
        return changed
    }

    /** Уже добавленные подписки MyVPN переводим на «свой ключ для телефона». */
    fun addDevToSubs(): Boolean {
        var changed = false
        try {
            val mm = com.v2ray.ang.handler.MmkvManager
            for (c in mm.decodeSubscriptions()) {
                val it = c.subscription
                val u = withDev(it.url.trim())
                if (u != it.url.trim()) { it.url = u; it.allowInsecureUrl = true; it.autoUpdate = true; mm.encodeSubscription(c.guid, it); changed = true }
            }
        } catch (e: Throwable) { }
        return changed
    }

    /** Перебирает все подписки (новые первыми) и берёт ту, по которой сервер отвечает. */
    fun fetch(): org.json.JSONObject? {
        for (u in subUrls()) {
            val base = u.substringBefore("/s/")
            val tok = u.substringAfter("/s/").substringBefore("?").trim('/')
            if (tok.isEmpty()) continue
            val j = try {
                val c = URL("$base/i/$tok").openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 10000; c.useCaches = false
                if (c.responseCode != 200) null
                else org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            } catch (e: Throwable) { null }
            if (j != null && j.optBoolean("ok")) return j
        }
        return null
    }

    /** Compares reachability of control requests. A failure cannot identify the network policy. */
    fun jamCheck(ctx: Context): Boolean? {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        @Suppress("DEPRECATION")
        val net = cm.allNetworks.firstOrNull { n ->
            val cap = cm.getNetworkCapabilities(n)
            cap != null && cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } ?: return null
        fun get(url: String, minBytes: Int): Boolean = try {
            val c = net.openConnection(URL(url)) as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 8000; c.useCaches = false
            c.setRequestProperty("Accept-Encoding", "identity")
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Chrome/120 Mobile")
            var n = 0
            c.inputStream.use { i ->
                val b = ByteArray(16384)
                while (n < minBytes) { val r = i.read(b); if (r < 0) break; n += r }
            }
            n >= minBytes
        } catch (e: Throwable) { false }
        if (!get("https://ya.ru/", 1)) return null
        val ext = get("https://www.google.com/?hl=en", 40000) ||
            get("https://144-31-13-68.sslip.io:8443/geo/geoip.dat", 60000)
        return !ext
    }
}

private fun myNotify(ctx: Context, id: Int, title: String, text: String) {
    try {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
            android.app.NotificationChannel("myvpn_acct", "MyVPN: подписка и связь", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val pi = android.app.PendingIntent.getActivity(ctx, id, Intent(ctx, HomeActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val n = androidx.core.app.NotificationCompat.Builder(ctx, "myvpn_acct")
            .setSmallIcon(com.v2ray.ang.R.drawable.ic_stat_name)
            .setContentTitle(title).setContentText(text)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true).build()
        nm.notify(id, n)
    } catch (e: Throwable) { }
}

// ---------- телефон: свой ключ на каждый телефон ----------
private var DEV_ID = ""
private var DEV_MODEL = ""
private fun initDev(ctx: Context) {
    if (DEV_ID.isEmpty()) DEV_ID = try { android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "" } catch (e: Throwable) { "" }
    val prefix = if (AppConfig.ANG_PACKAGE.endsWith(".v248.reservecheck")) "Test 248 " else ""
    DEV_MODEL = (prefix + Build.MANUFACTURER + " " + Build.MODEL).take(30)
}
private fun isOurSub(url: String) = MyVpnEntryRules.ownsSubscription(url)
/** Для привязки устройства панель получает Android ID и модель. */
private fun withDev(url: String): String {
    if (DEV_ID.isEmpty() || !isOurSub(url) || url.contains("d=")) return url
    return url + (if (url.contains("?")) "&" else "?") + "d=" + DEV_ID + "&m=" + java.net.URLEncoder.encode(DEV_MODEL, "UTF-8")
}

private fun daysLeft(left: Long): Long = if (left <= 0) 0 else (left + 86399) / 86400

/** Напоминания о сроке и новые объявления — по одному разу. */
private fun acctNotify(ctx: Context, j: org.json.JSONObject, prefs: android.content.SharedPreferences) {
    val sent = HashSet(prefs.getStringSet("n_sent", emptySet()) ?: emptySet())
    val exp = j.optLong("expires"); val left = j.optLong("left")
    fun once(key: String, block: () -> Unit) { if (sent.add(key)) block() }
    when {
        left <= 0 -> once("x$exp") { myNotify(ctx, 7701, "Подписка MyVPN закончилась", "Продлите подписку, чтобы VPN снова заработал. Откройте приложение → «Продлить».") }
        left <= 86400 -> once("1$exp") { myNotify(ctx, 7701, "Завтра заканчивается подписка", "Подписка MyVPN заканчивается через 1 день. Откройте приложение → «Продлить».") }
        left <= 3 * 86400 -> once("3$exp") { myNotify(ctx, 7701, "Скоро конец подписки", "Подписка MyVPN заканчивается через ${daysLeft(left)} дн. Продлите заранее, чтобы не остаться без связи.") }
    }
    val ann = j.optJSONArray("ann")
    if (ann != null) for (i in 0 until ann.length()) {
        val a = ann.optJSONObject(i) ?: continue
        if (a.optString("id").startsWith("maint-")) continue
        once("a" + a.optString("id")) { myNotify(ctx, 7710 + i, "📢 MyVPN", a.optString("text")) }
    }
    prefs.edit().putStringSet("n_sent", sent).apply()
}

// Only legacy subscriptions without a matched reserve need an app-level switch.
// The foreground screen and periodic worker must not restart the same session twice.
private val switching = AtomicBoolean()
private var lastSample: Pair<String, Boolean>? = null

private suspend fun jamStep(ctx: Context, prefs: android.content.SharedPreferences): String? {
    if (!switching.compareAndSet(false, true)) return null
    try {
        if (!MyVpnReserve.enabled(ctx) || !SettingsManager.isVpnMode() || SettingsManager.isRootMode()) return null
        val guid = MmkvManager.getSelectServer() ?: return null
        val selected = ProfileEntry(guid, MmkvManager.decodeServerConfig(guid) ?: return null)
        val title = selected.profile.remarks
        if (MyVpnEntryRules.manualReserve(title)) return null
        val group = MyVpnReserve.siblings(selected)
        if (group.isEmpty() || MyVpnReserve.match(selected, group) != null) return null
        val prev = prefs.getString("jam_prev", null)
        val restoring = prefs.getBoolean("jam_on", false) && MyVpnEntryRules.legacyVariant(title)
        if (!restoring && !MyVpnEntryRules.base(title)) return null
        val limited = Acct.jamCheck(ctx)
        if (limited == null) {
            lastSample = null
            return null
        }
        val sample = guid to limited
        val confirmed = lastSample == sample
        lastSample = sample
        if (!confirmed || limited == restoring) return null
        val target = if (restoring) {
            group.singleOrNull { it.guid == prev && MyVpnEntryRules.base(it.profile.remarks) }
        } else {
            val variant = org.json.JSONObject(prefs.getString("acct", "{}") ?: "{}")
                .optString("jam", "антиглушилка")
            group.singleOrNull { MyVpnEntryRules.isVariant(title, it.profile.remarks, variant) }
                ?: group.singleOrNull { MyVpnEntryRules.isVariant(title, it.profile.remarks, "антиглушилка") }
        } ?: return null
        if (MessageHelper.queryOwnVpn(ctx) != true || !MyVpnReserve.enabled(ctx) ||
            MmkvManager.getSelectServer() != guid || MmkvManager.decodeServerConfig(target.guid) == null
        ) return null
        lastSample = null
        MmkvManager.setSelectServer(target.guid)
        if (MmkvManager.getSelectServer() != target.guid) return null
        prefs.edit().putBoolean("jam_on", limited)
            .putString("jam_prev", if (limited) guid else null).apply()
        LauncherManager.restartService(ctx)
        return ctx.getString(R.string.myvpn_recheck)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        LogUtil.w(AppConfig.TAG, "MyVPN legacy profile selection failed in VPN mode", e)
        return null
    } finally {
        switching.set(false)
    }
}

// ---------- покупка подписки ----------
private object Pay {
    const val BASE = "http://mysvyaz05.ru"
    private fun read(c: HttpURLConnection): org.json.JSONObject {
        val code = c.responseCode
        val st = if (code < 400) c.inputStream else c.errorStream
        return org.json.JSONObject(st?.bufferedReader()?.use { it.readText() } ?: "{}")
    }
    fun get(path: String): org.json.JSONObject? = try {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000; c.useCaches = false
        read(c)
    } catch (e: Throwable) { null }
    fun post(path: String, body: org.json.JSONObject): org.json.JSONObject? = try {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000; c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        read(c)
    } catch (e: Throwable) { null }
}

/** Фоновая работа раз в 15 минут: сведения о подписке, напоминания, авторежим глушилки. */
class MyVpnWorker(ctx: Context, p: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val prefs = ctx.getSharedPreferences("myvpn_ui", Context.MODE_PRIVATE)
        initDev(ctx)
        try {
            if (System.currentTimeMillis() - prefs.getLong("acct_at", 0L) > 3 * 3600_000L) {
                val j = Acct.fetch()
                if (j != null) {
                    prefs.edit().putString("acct", j.toString()).putLong("acct_at", System.currentTimeMillis()).apply()
                    acctNotify(ctx, j, prefs)
                }
            }
            val oid = prefs.getString("order", null)
            if (oid != null && !prefs.getBoolean("order_notified", false)) {
                when (Pay.get("/o/$oid")?.optString("status")) {
                    "ok" -> { myNotify(ctx, 7703, "Оплата подтверждена ✅", "Откройте MyVPN — подписка уже включена"); prefs.edit().putBoolean("order_notified", true).apply() }
                    "no" -> { myNotify(ctx, 7703, "Оплата не найдена", "Откройте MyVPN, чтобы связаться с нами"); prefs.edit().putBoolean("order_notified", true).apply() }
                }
            }
            if (MessageHelper.queryOwnVpn(ctx) == true) {
                val m = jamStep(ctx, prefs)
                if (m != null) myNotify(ctx, 7702, "MyVPN", m)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "MyVPN background account/VPN update failed", e)
        }
        Result.success()
    }
}

private class Srv(val guid: String, val remarks: String, val host: String?, val port: Int?) {
    val code: String
    val name: String
    val city: String
    init {
        val c = Country.detect(remarks)
        code = c[0]; name = c[1]; city = c[2]
    }
    var ping: Long = -1
}

private object Country {
    private val TABLE = listOf(
        listOf("NL", "Нидерланды", "Амстердам", "nl,netherland,нидерланд,голланд,amsterdam,амстердам"),
        listOf("DE", "Германия", "Франкфурт", "de,german,герман,frankfurt,франкфурт"),
        listOf("FI", "Финляндия", "Хельсинки", "fi,finland,финлянд,helsinki,хельсинки"),
        listOf("PL", "Польша", "Варшава", "pl,poland,польш,warsaw,варшав"),
        listOf("GB", "Англия", "Лондон", "gb,uk,united kingdom,англи,британ,london,лондон"),
        listOf("FR", "Франция", "Париж", "fr,france,франц,paris,париж"),
        listOf("TR", "Турция", "Стамбул", "tr,turkey,турц,istanbul,стамбул"),
        listOf("US", "США", "Нью-Йорк", "us,usa,united states,сша,америк,new york"),
        listOf("SE", "Швеция", "Стокгольм", "se,sweden,швец"),
        listOf("LV", "Латвия", "Рига", "lv,latvia,латви,riga,рига"),
        listOf("EE", "Эстония", "Таллин", "ee,estonia,эстони"),
        listOf("KZ", "Казахстан", "Алматы", "kz,kazakh,казах"),
        listOf("JP", "Япония", "Токио", "jp,japan,япони,tokyo,токио"),
        listOf("RU", "Россия", "Москва", "ru,russia,росси,moscow,москв")
    )

    fun detect(remarks: String): List<String> {
        // флаг-эмодзи → код страны
        val cpl = ArrayList<Int>()
        var j = 0
        while (j < remarks.length) { val cp = Character.codePointAt(remarks, j); cpl.add(cp); j += Character.charCount(cp) }
        val cps = cpl.toIntArray()
        for (i in 0 until cps.size - 1) {
            val a = cps[i]; val b = cps[i + 1]
            if (a in 0x1F1E6..0x1F1FF && b in 0x1F1E6..0x1F1FF) {
                val code = "${(a - 0x1F1E6 + 'A'.code).toChar()}${(b - 0x1F1E6 + 'A'.code).toChar()}"
                val row = TABLE.firstOrNull { it[0] == code }
                return listOf(code, row?.get(1) ?: code, row?.get(2) ?: "")
            }
        }
        val low = " " + remarks.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N} ]"), " ") + " "
        for (row in TABLE) {
            for (k in row[3].split(",")) {
                val hit = if (k.length <= 3) low.contains(" $k ") else low.contains(k)
                if (hit) return listOf(row[0], row[1], row[2])
            }
        }
        val short = remarks.trim().take(2).uppercase(Locale.ROOT)
        return listOf(short.ifEmpty { "VPN" }, remarks.trim().ifEmpty { "Сервер" }, "")
    }
}

// ---------- рисованные элементы ----------
private class IconView(ctx: Context, var paths: List<String>, var color: Int, val stroke: Float = 2f, val fill: Boolean = false) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val m = Matrix()
    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 24f
        paint.color = color; paint.strokeWidth = stroke * s
        m.reset(); m.setScale(s, s); m.postTranslate((width - 24 * s) / 2f, (height - 24 * s) / 2f)
        for (d in paths) {
            val p = try { PathParser.createPathFromPathData(d) } catch (e: Throwable) { null } ?: continue
            p.transform(m); c.drawPath(p, paint)
        }
    }
}

private class PowerView(ctx: Context) : View(ctx) {
    var on = false; set(v) { field = v; invalidate() }
    var busy = false; set(v) { field = v; invalidate() }
    var label = "Старт"; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = I_POWER.mapNotNull { try { PathParser.createPathFromPathData(it) } catch (e: Throwable) { null } }
    private val m = Matrix()
    private val d = resources.displayMetrics.density
    private var phase = 0f

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val outer = minOf(width, height) / 2f - 2 * d
        val inner = outer * 176f / 224f
        val ring = if (on) ACC else OFF
        // мягкое свечение
        if (on) for (i in 1..4) {
            p.style = Paint.Style.STROKE; p.strokeWidth = (4 * i) * d
            p.color = Color.argb(18 - i * 3, 62, 230, 207)
            c.drawCircle(cx, cy, inner + (2 * i) * d, p)
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d
        p.color = if (on) Color.parseColor("#1B4A4C") else LINE
        c.drawCircle(cx, cy, outer, p)
        p.style = Paint.Style.FILL; p.color = CARD
        c.drawCircle(cx, cy, inner, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.color = ring
        if (busy) {
            phase = (phase + 6f) % 360f
            c.drawArc(RectF(cx - inner, cy - inner, cx + inner, cy + inner), phase, 100f, false, p)
            postInvalidateOnAnimation()
        } else c.drawCircle(cx, cy, inner, p)
        // значок питания
        val s = 56 * d / 24f
        m.reset(); m.setScale(s, s); m.postTranslate(cx - 28 * d, cy - 28 * d - 14 * d)
        p.strokeWidth = 2.2f * s; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        for (src in icon) { val q = Path(src); q.transform(m); c.drawPath(q, p) }
        // таймер / подпись
        p.style = Paint.Style.FILL; p.color = TXT; p.textSize = 20 * d
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); p.textAlign = Paint.Align.CENTER
        c.drawText(label, cx, cy + 42 * d, p)
    }
}

private class Spark(ctx: Context, val color: Int) : View(ctx) {
    private val vals = ArrayDeque<Float>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    fun push(v: Float) { vals.addLast(v); while (vals.size > 30) vals.removeFirst(); invalidate() }
    fun clear() { vals.clear(); invalidate() }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        p.strokeWidth = 2 * d; p.color = color
        val data = if (vals.size < 2) List(11) { 0.15f + (it % 3) * 0.05f } else vals.toList()
        val max = maxOf(data.maxOrNull() ?: 1f, 0.001f)
        val path = Path()
        data.forEachIndexed { i, v ->
            val x = i * (width - 2 * d) / (data.size - 1) + d
            val y = height - d - (v / max) * (height - 4 * d)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (vals.size < 2) p.alpha = 90 else p.alpha = 255
        c.drawPath(path, p)
    }
}

private class Bars(ctx: Context) : View(ctx) {
    var level = 4; set(v) { field = v; invalidate() }
    var color = ACC; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val w = 4 * d; val gap = 2 * d
        for (i in 0 until 4) {
            val h = height * (i + 1) / 4f
            p.color = if (i < level) color else LINE
            val x = i * (w + gap)
            c.drawRoundRect(RectF(x, height - h, x + w, height.toFloat()), 2 * d, 2 * d, p)
        }
    }
}

// ---------- экран ----------
class HomeActivity : AppCompatActivity() {
    private val isReserveCheck = AppConfig.ANG_PACKAGE.endsWith(".reservecheck")
    private val ui = Handler(Looper.getMainLooper())
    private val pool = Executors.newCachedThreadPool()
    private val prefs by lazy { getSharedPreferences("myvpn_ui", MODE_PRIVATE) }
    private fun dp(v: Number) = (v.toFloat() * resources.displayMetrics.density).toInt()

    private lateinit var pages: List<View>
    private lateinit var tabs: List<Pair<IconView, TextView>>
    private lateinit var power: PowerView
    private lateinit var pill: TextView
    private lateinit var pillDot: View
    private lateinit var pillBox: LinearLayout
    private lateinit var hintTv: TextView
    private lateinit var srvCode: TextView
    private lateinit var srvName: TextView
    private lateinit var srvSub: TextView
    private lateinit var srvBars: Bars
    private lateinit var srvPing: TextView
    private lateinit var downTv: TextView
    private lateinit var upTv: TextView
    private lateinit var downSpark: Spark
    private lateinit var upSpark: Spark
    private lateinit var ipTv: TextView
    private lateinit var diagTv: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var annBox: LinearLayout
    private lateinit var acctCard: LinearLayout
    private lateinit var acctDays: TextView
    private lateinit var acctSub: TextView
    private lateinit var acctBar: FrameLayout
    private lateinit var acctFill: View
    private lateinit var renewBtn: TextView
    private lateinit var autoSub: TextView
    private lateinit var pingAge: TextView
    private lateinit var search: EditText
    private lateinit var netCard: LinearLayout
    private lateinit var netTitle: TextView
    private lateinit var netTag: TextView
    private lateinit var netText: TextView
    private lateinit var hop1: TextView
    private lateinit var pulseBar: LinearLayout
    private lateinit var pulseInfo: TextView
    private lateinit var pulseBest: TextView
    private val pulse = MyVpnPulse()
    private var activeRoute: MyVpnRoute? = null
    private val recovery = MyVpnRecovery()
    private lateinit var countrySwitch: androidx.appcompat.widget.SwitchCompat
    private lateinit var countryNote: TextView
    private var alternateJob: Job? = null
    private var autoJob: Job? = null
    private var detailJob: Job? = null
    private val probeClient by lazy {
        OkHttpClient.Builder()
            .callTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
            .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .connectionPool(okhttp3.ConnectionPool(0, 1, java.util.concurrent.TimeUnit.SECONDS))
            .build()
    }
    private var accessCheck: Job? = null
    private var visibleGuid: String? = null
    private lateinit var exitCode: TextView
    private lateinit var exitName: TextView
    private lateinit var totalTv: TextView
    private lateinit var checksBox: LinearLayout
    private lateinit var checksAge: TextView

    private var running = false
    private var daemonCheck: Job? = null
    private var legacyCheck: Job? = null
    private var failCount = 0
    private var noNet = false
    private var onlineCheck: Job? = null
    private var healing: Job? = null
    private var subscriptionRefresh: Job? = null
    private var starting = false
    private var lastRx = -1L
    private var lastTx = -1L
    private var servers: List<Srv> = emptyList()
    private var chip = 0
    private var lastPingAt = 0L
    private var latency = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = BG
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false
        }
        pool.execute { Engine.copyGeo(this) }
        Engine.warmUp(this)
        applyRuRouting()
        initDev(this)
        if (Acct.migrateSubsToDomain()) prefs.edit().putLong("subs_at", 0L).putLong("acct_at", 0L).apply()
        if (Acct.addDevToSubs()) prefs.edit().putLong("subs_at", 0L).apply()
        try {
            val req = androidx.work.PeriodicWorkRequestBuilder<MyVpnWorker>(15, java.util.concurrent.TimeUnit.MINUTES).build()
            androidx.work.WorkManager.getInstance(applicationContext)
                .enqueueUniquePeriodicWork("myvpn_acct", androidx.work.ExistingPeriodicWorkPolicy.KEEP, req)
        } catch (e: Throwable) { }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            try { requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 55) } catch (e: Throwable) { }
        }
        if (System.currentTimeMillis() - prefs.getLong("subs_at", 0) > 3600_000L) refreshSubs(false)
        if (!isReserveCheck) ui.postDelayed({ checkUpdate(false) }, 3000)
        val stamp = try { packageManager.getPackageInfo(packageName, 0).lastUpdateTime } catch (e: Throwable) { 0L }
        if (prefs.getLong("warm", -1L) != stamp) {
            // один раз после установки/обновления: даём движку подготовиться и сразу возвращаемся
            prefs.edit().putLong("warm", stamp).apply()
            openEngine()
            ui.postDelayed({
                startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }, 900)
        }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        val stack = FrameLayout(this)
        pages = listOf(buildHome(), buildServers(), buildNetwork(), buildProfile())
        pages.forEach { stack.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        root.addView(stack, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(buildNav(), LinearLayout.LayoutParams(-1, -2))
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom); ins
        }
        setContentView(root)
        show(0)
    }

    override fun onResume() {
        super.onResume()
        reloadServers()
        checkDaemon()
        if (pages[2].visibility == View.VISIBLE) runChecks()
        ui.post(tick)
        renderAcct()
        refreshAcct(false)
        checkOrder()
        if (!isReserveCheck) autoTrial()
    }

    override fun onPause() {
        ui.removeCallbacks(tick)
        autoJob?.cancel()
        detailJob?.cancel()
        cancelAlternate()
        daemonCheck?.cancel()
        legacyCheck?.cancel()
        onlineCheck?.cancel()
        accessCheck?.cancel()
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (pages[0].visibility != View.VISIBLE) show(0) else moveTaskToBack(true)
    }

    // ---------- общие кирпичики ----------
    private fun box(color: Int, r: Int, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat(); if (stroke > 0) setStroke(dp(stroke), strokeColor)
    }
    private fun text(s: String, sp: Float, color: Int = TXT, weight: Int = 0) = TextView(this).apply {
        text = s; textSize = sp; setTextColor(color)
        typeface = when (weight) {
            2 -> Typeface.create("sans-serif", Typeface.BOLD)
            1 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
        includeFontPadding = false
    }
    private fun hrow(gap: Int = 0) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        if (gap > 0) { showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; dividerDrawable = GradientDrawable().apply { setSize(dp(gap), 1) } }
    }
    private fun vcol(gap: Int = 0) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        if (gap > 0) { showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; dividerDrawable = GradientDrawable().apply { setSize(1, dp(gap)) } }
    }
    private fun icon(paths: List<String>, color: Int, size: Int, stroke: Float = 2f) =
        IconView(this, paths, color, stroke).apply { layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)) }
    private fun card() = hrow(12).apply { background = box(CARD, 18, 1, LINE); setPadding(dp(16), dp(14), dp(16), dp(14)) }
    private fun lp(w: Int = -1, h: Int = -2, top: Int = 0, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top) }
    private fun codeBox(code: String, size: Int, bg: Int, fg: Int) = text(code, 13f, fg, 2).apply {
        gravity = Gravity.CENTER; background = box(bg, if (size >= 40) 12 else 10)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }
    private fun squareBtn(paths: List<String>, onClick: () -> Unit) = FrameLayout(this).apply {
        background = box(CARD, 14, 1, LINE)
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        addView(IconView(context, paths, TXT), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        setOnClickListener { onClick() }
    }
    private fun page(content: LinearLayout): View = ScrollView(this).apply {
        isFillViewport = true; isVerticalScrollBarEnabled = false
        content.setPadding(dp(20), dp(20), dp(20), dp(20))
        addView(content, FrameLayout.LayoutParams(-1, -2))
    }
    private fun header(title: String, right: View? = null) = hrow(12).apply {
        addView(squareBtn(I_BACK) { show(0) })
        addView(text(title, 20f, TXT, 2))
        if (right != null) { addView(View(context), lp(0, 1, 0, 1f)); addView(right) }
    }

    // ---------- главная ----------
    private fun buildHome(): View {
        val c = vcol()
        c.addView(hrow().apply {
            addView(hrow(10).apply {
                addView(icon(I_SHIELD_OK, ACC, 30))
                addView(text(if (isReserveCheck) getString(applicationInfo.labelRes) else "MyVPN", 20f, TXT, 2))
            }, lp(0, -2, 0, 1f))
            addView(squareBtn(I_BELL) { notifDialog() })
        })
        annBox = vcol(8)
        c.addView(annBox, lp(top = 10))
        pillDot = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)) }
        pill = text("", 13f, AMBER, 1)
        pillBox = hrow(8).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8)); addView(pillDot); addView(pill)
        }
        c.addView(FrameLayout(this).apply { addView(pillBox, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL)) }, lp(top = 22))
        power = PowerView(this).apply { setOnClickListener { onPower() } }
        c.addView(FrameLayout(this).apply { addView(power, FrameLayout.LayoutParams(dp(224), dp(224), Gravity.CENTER_HORIZONTAL)) }, lp(top = 26))
        hintTv = text("", 14f, MUTED).apply { gravity = Gravity.CENTER }
        c.addView(hintTv, lp(top = 16))
        ipTv = text("", 12f, MUTED).apply { gravity = Gravity.CENTER }
        c.addView(ipTv, lp(top = 6))
        diagTv = text("", 11f, CORAL).apply { gravity = Gravity.CENTER }
        c.addView(diagTv, lp(top = 4))

        srvCode = codeBox("NL", 40, ACC_BG, ACC)
        srvName = text("Выберите страну", 15f, TXT, 1)
        srvSub = text("", 12f, MUTED)
        srvBars = Bars(this).apply { layoutParams = LinearLayout.LayoutParams(dp(22), dp(14)) }
        srvPing = text("—", 12f, ACC, 1)
        c.addView(card().apply {
            addView(srvCode)
            addView(vcol(2).apply { addView(srvName); addView(srvSub) }, lp(0, -2, 0, 1f))
            addView(vcol(4).apply { gravity = Gravity.END; addView(srvBars); addView(srvPing) })
            setOnClickListener { show(1) }
        }, lp(top = 22))

        acctDays = text("", 15f, TXT, 1)
        acctSub = text("", 12f, MUTED).apply { setOnClickListener { phonesDialog() } }
        acctFill = View(this).apply { background = box(ACC, 999) }
        acctBar = FrameLayout(this).apply { background = box(LINE, 999); addView(acctFill, FrameLayout.LayoutParams(0, -1)) }
        renewBtn = text("Продлить", 13f, BG, 2).apply {
            gravity = Gravity.CENTER; background = box(ACC, 12); setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { renew() }
        }
        acctCard = vcol(8).apply {
            background = box(CARD, 18, 1, LINE); setPadding(dp(16), dp(14), dp(16), dp(14)); visibility = View.GONE
            addView(hrow(10).apply {
                addView(vcol(2).apply { addView(acctDays); addView(acctSub) }, lp(0, -2, 0, 1f))
                addView(renewBtn)
            })
            addView(acctBar, lp(-1, dp(6)))
        }
        c.addView(acctCard, lp(top = 12))

        downTv = text("—", 20f, TXT, 1); upTv = text("—", 20f, TXT, 1)
        downSpark = Spark(this, ACC); upSpark = Spark(this, VIOLET)
        fun stat(title: String, v: TextView, s: Spark) = vcol(6).apply {
            background = box(CARD, 18, 1, LINE); setPadding(dp(14), dp(14), dp(14), dp(14))
            addView(text(title, 12f, MUTED))
            addView(hrow(4).apply { gravity = Gravity.BOTTOM; addView(v); addView(text("Мбит/с", 12f, MUTED)) })
            addView(s, lp(-1, dp(26)))
        }
        c.addView(hrow(12).apply {
            addView(stat("Загрузка", downTv, downSpark), lp(0, -2, 0, 1f))
            addView(stat("Отдача", upTv, upSpark), lp(0, -2, 0, 1f))
        }, lp(top = 12))

        c.addView(card().apply {
            addView(icon(I_PULSE, VIOLET, 22))
            addView(vcol(2).apply {
                addView(text("Умная маршрутизация", 14f, TXT, 1))
                addView(text("Российские сайты — напрямую", 12f, MUTED))
            }, lp(0, -2, 0, 1f))
            addView(text("Вкл", 12f, ACC, 1).apply { background = box(ACC_BG, 999); setPadding(dp(10), dp(4), dp(10), dp(4)) })
            setOnClickListener { show(2) }
        }, lp(top = 12))
        return page(c)
    }

    // ---------- страны ----------
    private fun buildServers(): View {
        val c = vcol(14)
        pingAge = text("", 12f, MUTED)
        c.addView(header("Страны", pingAge))
        search = EditText(this).apply {
            hint = "Найти страну"; setHintTextColor(MUTED); setTextColor(TXT); textSize = 15f
            background = null; setSingleLine(); setPadding(0, 0, 0, 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun afterTextChanged(s: Editable?) { renderList() }
            })
        }
        c.addView(hrow(10).apply {
            background = box(CARD, 14, 1, LINE); setPadding(dp(14), 0, dp(14), 0)
            addView(icon(I_SEARCH, MUTED, 18)); addView(search, lp(0, -2, 0, 1f))
        }, lp(-1, dp(46)))
        autoSub = text(getString(R.string.myvpn_auto_test), 12f, Color.parseColor("#9FE1CB"))
        c.addView(hrow(12).apply {
            background = box(ACC_BG, 18, 1, ACC); setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(FrameLayout(context).apply {
                background = box(ACC, 12); layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                addView(IconView(context, I_BOLT, BG, 2.2f), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            })
            addView(vcol(2).apply { addView(text(getString(R.string.myvpn_auto_title), 15f, TXT, 1)); addView(autoSub) }, lp(0, -2, 0, 1f))
            addView(text("Выбрать", 12f, ACC, 1))
            setOnClickListener { pickFastest() }
        })
        val chips = hrow(8)
        listOf("Все", "Для YouTube", "Для игр", "Избранные").forEachIndexed { i, s ->
            chips.addView(text(s, 12f, SOFT, 1).apply {
                setPadding(dp(12), dp(6), dp(12), dp(6)); tag = i
                setOnClickListener { chip = i; renderChips(chips); renderList() }
            })
        }
        renderChips(chips)
        c.addView(chips)
        listBox = vcol(8)
        c.addView(listBox)
        return page(c)
    }

    private fun renderChips(row: LinearLayout) {
        for (i in 0 until row.childCount) {
            val t = row.getChildAt(i) as TextView
            val on = t.tag == chip
            t.background = if (on) box(TXT, 999) else box(Color.TRANSPARENT, 999, 1, LINE)
            t.setTextColor(if (on) BG else SOFT)
        }
    }

    private fun favs(): MutableSet<String> = HashSet(prefs.getStringSet("fav", emptySet()) ?: emptySet())

    private fun renderList() {
        if (!::listBox.isInitialized) return
        listBox.removeAllViews()
        val q = search.text?.toString()?.trim()?.lowercase(Locale.ROOT) ?: ""
        val sel = Engine.selected()
        val fav = favs()
        var items = servers.filter { q.isEmpty() || it.name.lowercase(Locale.ROOT).contains(q) || it.remarks.lowercase(Locale.ROOT).contains(q) }
        items = when (chip) {
            1, 2 -> items.sortedBy { if (it.ping < 0) Long.MAX_VALUE else it.ping }
            3 -> items.filter { fav.contains(it.guid) }
            else -> items
        }
        if (servers.isEmpty()) {
            listBox.addView(vcol(10).apply {
                background = box(CARD, 16, 1, LINE); setPadding(dp(16), dp(16), dp(16), dp(16))
                addView(text("Серверов пока нет", 15f, TXT, 1))
                addView(text("Добавьте подписку MyVPN — страны появятся здесь автоматически.", 13f, MUTED))
                addView(text("Добавить подписку", 14f, BG, 2).apply {
                    gravity = Gravity.CENTER; background = box(ACC, 14); setPadding(0, dp(12), 0, dp(12))
                    setOnClickListener { subDialog() }
                })
            })
            return
        }
        if (items.isEmpty()) {
            listBox.addView(text(if (chip == 3) "Удерживайте страну, чтобы добавить в избранные" else "Ничего не найдено", 13f, MUTED).apply { setPadding(dp(4), dp(8), 0, 0) })
            return
        }
        for (s in items) {
            val isSel = s.guid == sel
            val pingColor = when { s.ping < 0 -> MUTED; s.ping < 50 -> ACC; s.ping < 100 -> AMBER; else -> CORAL }
            val label = getString(R.string.myvpn_tcp_label)
            listBox.addView(hrow(12).apply {
                background = box(if (isSel) Color.parseColor("#0F2A33") else CARD, 16, 1, if (isSel) Color.parseColor("#2C6B6E") else LINE)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                addView(codeBox(s.code, 36, Color.parseColor("#16283A"), TXT))
                addView(vcol(5).apply {
                    addView(hrow(6).apply {
                        addView(text(s.name, 14f, TXT, 1))
                        if (s.city.isNotEmpty()) addView(text("· ${s.city}", 14f, MUTED))
                        if (fav.contains(s.guid)) addView(text("★", 13f, AMBER))
                    })
                    val kind = MyVpnEntryRules.label(s.remarks).substringAfter("·", "").trim().ifEmpty { "обычное подключение" }
                    addView(text(if (isSel) "выбрано · $kind" else kind, 12f, if (kind == "обычное подключение") MUTED else ACC))
                    if (MyVpnEntryRules.warned(s.remarks) && !(isSel && running && latency >= 0)) {
                        addView(text(getString(R.string.myvpn_previous), 11f, AMBER))
                    }
                }, lp(0, -2, 0, 1f))
                addView(vcol(2).apply {
                    gravity = Gravity.END; minimumWidth = dp(54)
                    addView(text(if (s.ping < 0) "—" else "${s.ping} мс", 14f, pingColor, 1))
                    addView(text(label, 11f, MUTED))
                })
                setOnClickListener { choose(s) }
                setOnLongClickListener {
                    val f = favs(); if (!f.add(s.guid)) f.remove(s.guid)
                    prefs.edit().putStringSet("fav", f).apply(); renderList(); true
                }
            })
        }
    }

    // ---------- сеть ----------
    private fun buildNetwork(): View {
        val c = vcol(12)
        c.addView(header("Сеть", squareBtn(I_GEAR) { jamDialog() }.apply {
            contentDescription = getString(R.string.myvpn_auto)
        }))
        netTitle = text(getString(R.string.myvpn_path), 15f, TXT, 2)
        netTag = text("", 12f, BG, 1).apply {
            maxWidth = dp(170)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        netText = text("", 13f, SOFT).apply { setLineSpacing(0f, 1.2f) }
        netCard = vcol(9).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(hrow(9).apply {
                addView(icon(I_SHIELD, ACC, 21))
                addView(netTitle, lp(0, -2, 0, 1f))
                addView(netTag)
            })
            addView(netText)
        }
        c.addView(netCard)
        countryNote = text(getString(R.string.myvpn_recovery_hint), 12f, SOFT)
        countrySwitch = androidx.appcompat.widget.SwitchCompat(this).apply {
            text = getString(R.string.myvpn_recovery)
            textSize = 14f
            setTextColor(TXT)
            minHeight = dp(48)
            setOnCheckedChangeListener { _, _ ->
                cancelAlternate()
                if (isChecked && running) refreshOnline()
            }
        }
        if (isReserveCheck) c.addView(vcol(3).apply {
            background = box(CARD, 18, 1, LINE)
            setPadding(dp(16), dp(3), dp(16), dp(12))
            addView(countrySwitch, lp())
            addView(countryNote)
        })

        exitCode = codeBox("—", 38, ACC_BG, ACC)
        exitName = text("—", 13f, TXT, 1)
        hop1 = text("", 11f, MUTED)
        totalTv = text("—", 18f, ACC, 2)
        pulseBar = hrow(5).apply {
            repeat(MyVpnPulse.LIMIT) {
                addView(View(context).apply { background = box(LINE, 4) }, lp(0, dp(7), 0, 1f))
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        pulseInfo = text("", 12f, SOFT)
        pulseBest = text("", 12f, ACC, 1)
        c.addView(vcol(11).apply {
            background = box(CARD, 18, 1, LINE)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(hrow(8).apply {
                addView(icon(I_PULSE, ACC, 20))
                addView(text(getString(R.string.myvpn_pulse), 15f, TXT, 2), lp(0, -2, 0, 1f))
                addView(totalTv)
            })
            addView(pulseBar)
            addView(hrow(6).apply {
                addView(pulseInfo, lp(0, -2, 0, 1f))
                addView(pulseBest)
            })
            addView(View(context).apply { setBackgroundColor(LINE) }, lp(-1, dp(1)))
            addView(hrow(10).apply {
                addView(exitCode)
                addView(exitName, lp(0, -2, 0, 1f))
                addView(hop1)
            })
        })
        renderPulse()
        checksAge = text("", 11f, MUTED)
        checksBox = vcol()
        c.addView(vcol(4).apply {
            background = box(CARD, 18, 1, LINE)
            setPadding(dp(16), dp(14), dp(16), dp(9))
            addView(hrow().apply {
                addView(text("Проверка доступа", 13f, MUTED), lp(0, -2, 0, 1f))
                addView(checksAge)
            })
            addView(checksBox)
        })
        c.addView(text("Проверить снова", 15f, BG, 2).apply {
            gravity = Gravity.CENTER
            background = box(ACC, 16)
            setOnClickListener {
                if (running) refreshOnline()
                runChecks()
            }
        }, lp(-1, dp(50)))
        return page(c)
    }

    private fun renderPulse() {
        val samples = pulse.samples
        pulseInfo.text = if (samples.isEmpty()) getString(R.string.myvpn_empty)
            else getString(R.string.myvpn_answers, pulse.replies, samples.size)
        pulseBest.text = pulse.best?.let { getString(R.string.myvpn_best, it) }.orEmpty()
        for (i in 0 until MyVpnPulse.LIMIT) {
            val value = samples.getOrNull(i)
            val bar = pulseBar.getChildAt(i)
            val color = when {
                value == null -> LINE
                value < 0 -> CORAL
                value >= 500 -> AMBER
                else -> ACC
            }
            bar.background = box(color, 4)
            bar.animate().cancel()
            bar.alpha = if (i == samples.lastIndex) 0.3f else 1f
            if (i == samples.lastIndex) bar.animate().alpha(1f).setDuration(320).start()
        }
    }

    private fun renderRoute(color: Int) {
        val route = if (running) activeRoute else null
        val alert = (route == MyVpnRoute.DOWN && latency < 0) || noNet
        val message = when {
            noNet -> R.string.myvpn_path_failed
            latency >= 0 && route == MyVpnRoute.DOWN -> R.string.myvpn_mixed
            else -> when (route) {
                MyVpnRoute.MAIN -> R.string.myvpn_main
                MyVpnRoute.RESERVE -> R.string.myvpn_second
                MyVpnRoute.ONLY_MAIN -> R.string.myvpn_only_main
                MyVpnRoute.ONLY_RESERVE -> R.string.myvpn_only_second
                MyVpnRoute.CHECKING -> R.string.myvpn_probing
                MyVpnRoute.DOWN -> R.string.myvpn_neither
                MyVpnRoute.MANUAL -> R.string.myvpn_manual
                MyVpnRoute.SINGLE -> R.string.myvpn_single
                null -> if (starting || running) R.string.connection_test_testing else R.string.myvpn_hint
            }
        }
        val accent = when {
            alert -> CORAL
            route == MyVpnRoute.ONLY_MAIN || route == MyVpnRoute.ONLY_RESERVE || route == MyVpnRoute.DOWN -> AMBER
            running -> ACC
            else -> LINE
        }
        netCard.background = box(CARD, 18, 1, accent)
        netTag.text = pill.text
        netTag.background = box(if (running) color else LINE, 999)
        netTag.setTextColor(if (running) BG else SOFT)
        netText.text = getString(message)
        val manual = route == MyVpnRoute.MANUAL || MyVpnEntryRules.manualReserve(servers.firstOrNull { it.guid == visibleGuid }?.remarks)
        countrySwitch.isEnabled = !manual
        if (manual) countrySwitch.isChecked = false
        if (alternateJob?.isActive != true) {
            countryNote.setText(if (manual) R.string.myvpn_manual else R.string.myvpn_recovery_hint)
        }
    }

    private val CHECKS = listOf(
        Triple("YouTube", "https://www.youtube.com/generate_204", false),
        Triple("Instagram", "https://www.instagram.com/", false),
        Triple("WhatsApp", "https://web.whatsapp.com/", false),
        Triple("Telegram", "https://telegram.org/", false),
        Triple("Госуслуги", "https://www.gosuslugi.ru/", true),
        Triple("Сбербанк", "https://online.sberbank.ru/", true)
    )

    private fun runChecks() {
        if (accessCheck?.isActive == true) return
        val connected = running
        checksAge.text = getString(R.string.connection_test_testing)
        checksBox.removeAllViews()
        val rows = CHECKS.map { (name, _, direct) ->
            val st = FrameLayout(this).apply {
                background = box(LINE, 999)
                layoutParams = LinearLayout.LayoutParams(dp(21), dp(21))
            }
            val ms = text("…", 12f, MUTED).apply { gravity = Gravity.END; minWidth = dp(48) }
            val tunneled = connected && !direct
            checksBox.addView(hrow(8).apply {
                setPadding(0, dp(7), 0, dp(7))
                addView(st)
                addView(text(name, 14f), lp(0, -2, 0, 1f))
                // NO_PROXY avoids the local SOCKS proxy. Android routing may still include a VPN.
                val label = getString(if (tunneled) R.string.myvpn_via else R.string.myvpn_no_proxy)
                addView(text(label, 11f, if (tunneled) SOFT else Color.parseColor("#CBB9FF")).apply {
                    background = box(if (tunneled) Color.parseColor("#16283A") else Color.parseColor("#231C3D"), 999)
                    setPadding(dp(7), dp(3), dp(7), dp(3))
                })
                addView(ms)
            })
            st to ms
        }
        accessCheck = lifecycleScope.launch {
            var completed = 0
            var successes = 0
            CHECKS.forEachIndexed { i, (_, url, direct) ->
                launch {
                    val response = withContext(Dispatchers.IO) { checkUrl(url, connected && !direct) }
                    val (st, ms) = rows[i]
                    val ok = response.latency >= 0
                    val refused = !ok && response.status != null
                    val color = if (ok) ACC else if (refused) AMBER else CORAL
                    st.background = box(if (ok) ACC_BG else if (refused) Color.parseColor("#342813") else Color.parseColor("#3A1E1E"), 999)
                    st.addView(IconView(this@HomeActivity, if (ok) I_CHECK else I_X, color, 3f),
                        FrameLayout.LayoutParams(dp(13), dp(13), Gravity.CENTER))
                    ms.setTextColor(if (ok) SOFT else color)
                    ms.text = when {
                        ok -> getString(R.string.server_test_delay_value, response.latency)
                        refused -> getString(R.string.myvpn_http, response.status)
                        else -> getString(R.string.myvpn_timeout)
                    }
                    if (ok) successes++
                    completed++
                    checksAge.text = if (completed == CHECKS.size) {
                        getString(R.string.myvpn_answers, successes, CHECKS.size)
                    } else getString(R.string.myvpn_progress, completed, CHECKS.size)
                }
            }
        }
    }

    // ---------- профиль ----------
    private fun buildProfile(): View {
        val c = vcol(12)
        c.addView(header("Профиль"))
        c.addView(vcol(8).apply {
            gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(18), 0, dp(10))
            addView(FrameLayout(context).apply {
                background = box(ACC_BG, 28); layoutParams = LinearLayout.LayoutParams(dp(84), dp(84))
                addView(IconView(context, I_SHIELD_OK, ACC), FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
            })
            addView(text(getString(applicationInfo.labelRes), 20f, TXT, 2))
            addView(text("Защита и антиглушилка для телефона", 13f, MUTED))
        })
        fun item(paths: List<String>, title: String, sub: String, color: Int, action: () -> Unit) = card().apply {
            addView(icon(paths, color, 22))
            addView(vcol(2).apply { addView(text(title, 14f, TXT, 1)); addView(text(sub, 12f, MUTED)) }, lp(0, -2, 0, 1f))
            addView(icon(I_CHEVRON, MUTED, 18))
            setOnClickListener { action() }
        }
        c.addView(item(I_GLOBE, "Добавить подписку", "Вставить ссылку MyVPN", ACC) { subDialog() })
        c.addView(item(I_PULSE, "Маршрутизация", "Российские сайты — напрямую", VIOLET) { show(2) })
        c.addView(item(I_GLOBE, "Обновить серверы", "Получить новые страны и способы подключения", ACC) { refreshSubs(true) })
        if (!isReserveCheck) {
            c.addView(item(I_BOLT, "Обновления", "Проверить новую версию", ACC) { checkUpdate(true) })
        }
        c.addView(item(I_HELP, "Помощь", "Не подключается, медленно, как продлить", AMBER) { helpDialog() })
            c.addView(item(I_USER, "Пригласить друга", "Бонусные дни за каждого друга", VIOLET) { inviteDialog() })
        c.addView(item(I_BOLT, "Партнёрская программа", "Для блогеров: % с каждой оплаты", AMBER) { partnerOpen() })
        c.addView(item(I_PULSE, "Мой трафик", "Сколько потрачено и какие сервисы", ACC) { trafficDialog() })
        c.addView(item(I_SHIELD, getString(R.string.myvpn_auto), getString(R.string.myvpn_hint), AMBER) { jamDialog() })
        c.addView(item(I_GEAR, "Расширенные настройки", "Для опытных пользователей", SOFT) { openEngine() })
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Throwable) { "" }
        c.addView(text(if (isReserveCheck) getString(applicationInfo.labelRes) else "Версия $ver · сборка ${BUILD_NO % 100000}", 12f, MUTED).apply { gravity = Gravity.CENTER }, lp(top = 10))
        return page(c)
    }

    // ---------- нижнее меню ----------
    private fun buildNav(): View {
        val bar = hrow().apply { setPadding(0, dp(10), 0, dp(14)); setBackgroundColor(BG) }
        val items = listOf(I_SHIELD to "VPN", I_GLOBE to "Страны", I_PULSE to "Сеть", I_USER to "Профиль")
        val list = ArrayList<Pair<IconView, TextView>>()
        items.forEachIndexed { i, (p, s) ->
            val ic = IconView(this, p, MUTED)
            val tv = text(s, 11f, MUTED, 1).apply { gravity = Gravity.CENTER }
            bar.addView(vcol(4).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(ic, LinearLayout.LayoutParams(dp(22), dp(22))); addView(tv)
                setOnClickListener { show(i) }
            }, lp(0, -2, 0, 1f))
            list.add(ic to tv)
        }
        tabs = list
        return vcol().apply {
            addView(View(context).apply { setBackgroundColor(LINE) }, lp(-1, dp(1)))
            addView(bar)
        }
    }

    private fun show(i: Int) {
        pages.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { k, (ic, tv) ->
            val col = if (k == i) ACC else MUTED
            ic.color = col; ic.invalidate(); tv.setTextColor(col)
        }
        if (i == 1) { reloadServers(); pingServers() } else autoJob?.cancel()
        if (i == 2) runChecks() else accessCheck?.cancel()
    }

    // ---------- логика ----------
    private fun openEngine() {
        val names = try {
            packageManager.getPackageInfo(packageName, PackageManager.GET_ACTIVITIES).activities?.map { it.name } ?: emptyList()
        } catch (e: Throwable) { emptyList() }
        val target = names.firstOrNull { it == Engine.MAIN }
            ?: names.firstOrNull { it.endsWith(".MainActivity") && !it.startsWith("ru.myvpn") }
            ?: names.firstOrNull { it.contains("Main") && !it.startsWith("ru.myvpn") }
        try { startActivity(Intent().setClassName(packageName, target ?: Engine.MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Throwable) { toast("Не удалось открыть настройки") }
    }

    private fun subDialog() {
        val clip = try {
            (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        } catch (e: Throwable) { null }
        val input = EditText(this).apply {
            hint = "https://…/s/…"; setSingleLine(); textSize = 14f
            if (clip != null && clip.startsWith("http")) setText(clip)
        }
        val wrap = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(input) }
        AlertDialog.Builder(this)
            .setTitle("Ссылка подписки MyVPN")
            .setMessage("Вставьте ссылку, которую вам выдали")
            .setView(wrap)
            .setPositiveButton("Добавить") { _, _ -> addSub(input.text.toString().trim()) }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun addSub(url: String) {
        if (!url.startsWith("http")) { toast("Это не похоже на ссылку подписки"); return }
        toast("Загружаю серверы…")
        pool.execute {
            val n = Engine.addSubscription(url)
            ui.post {
                reloadServers()
                if (n < 0 && Engine.lastErr.contains("403")) { limitDialog(); return@post }
                if (n < 0) {
                    if (Engine.lastErr.startsWith("сеть") || Engine.lastErr.startsWith("сервер")) {
                        toast("Не загрузилось (${Engine.lastErr}). Проверьте ссылку")
                        return@post
                    }
                    // запасной путь: встроенный импорт движка по ссылке
                    try {
                        val u = android.net.Uri.parse("v2rayng://install-sub?url=" + java.net.URLEncoder.encode(url, "UTF-8") + "&name=MyVPN")
                        startActivity(Intent(Intent.ACTION_VIEW, u).setPackage(packageName))
                        toast("Добавляю через движок…")
                    } catch (e: Throwable) { toast("Не получилось: ${Engine.lastErr}") }
                    return@post
                }
                updateServerCard()
                toast("Готово! Серверов добавлено: $n")
                refreshAcct(true)
                show(0)
            }
        }
    }

    // ---------- обновления через сервер ----------
    private val UPDATE_BASE = "http://mysvyaz05.ru/app/"
    private var updateShown = false

    private fun checkUpdate(manual: Boolean) {
        if (!manual && updateShown) return
        pool.execute {
            val remote = try {
                val c = URL(UPDATE_BASE + "version.json").openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000; c.useCaches = false
                val t = c.inputStream.bufferedReader().use { it.readText() }
                Regex("\"build\"\\s*:\\s*(\\d+)").find(t)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
            } catch (e: Throwable) { -1L }
            ui.post {
                if (isFinishing) return@post
                if (remote > BUILD_NO) {
                    updateShown = true
                    AlertDialog.Builder(this)
                        .setTitle("Доступно обновление")
                        .setMessage("Вышла новая версия MyVPN Mobile. Обновить сейчас?")
                        .setPositiveButton("Обновить") { _, _ -> downloadUpdate() }
                        .setNegativeButton("Позже", null)
                        .show()
                } else if (manual) toast(if (remote < 0) "Не удалось проверить обновления" else "У вас последняя версия")
            }
        }
    }

    private var updBusy = false
    private fun downloadUpdate() {
        if (updBusy) { toast("Обновление уже скачивается…"); return }
        updBusy = true
        toast("Скачиваю обновление…")
        pool.execute {
            val dir = File(cacheDir, "updates"); dir.mkdirs()
            // каждый раз новое имя: установщик не должен читать файл, который в это время перезаписывается
            dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 600_000L) it.delete() }
            val out = File(dir, "myvpn-" + System.currentTimeMillis() + ".apk")
            val part = File(out.path + ".part")
            var ok = false
            var err = ""
            for (attempt in 1..3) {
                try {
                    part.delete()
                    val c = URL(UPDATE_BASE + "myvpn.apk?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000; c.readTimeout = 30000; c.useCaches = false
                    c.setRequestProperty("Accept-Encoding", "identity")
                    if (c.responseCode != 200) throw Exception("HTTP " + c.responseCode)
                    val total = c.contentLengthLong
                    var got = 0L
                    var lastPct = -1
                    c.inputStream.use { i ->
                        part.outputStream().use { o ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = i.read(buf); if (n < 0) break
                                o.write(buf, 0, n); got += n
                                if (total > 0) {
                                    val pct = (got * 100 / total).toInt()
                                    if (pct / 25 != lastPct / 25) { lastPct = pct; ui.post { toast("Загрузка обновления: $pct%") } }
                                }
                            }
                        }
                    }
                    if (total > 0 && got != total) throw Exception("скачано $got из $total")
                    if (got < 1_000_000) throw Exception("файл слишком маленький")
                    val head = part.inputStream().use { val b = ByteArray(2); it.read(b); b }
                    if (head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) throw Exception("это не APK")
                    out.delete()
                    if (!part.renameTo(out)) throw Exception("не удалось сохранить")
                    ok = true; break
                } catch (e: Throwable) {
                    err = e.message ?: e.javaClass.simpleName
                    try { Thread.sleep(2000) } catch (x: Throwable) {}
                }
            }
            val e2 = err
            ui.post { updBusy = false; if (!ok) toast("Не удалось скачать обновление ($e2)") else installApk(out) }
        }
    }

    private fun installApk(f: File) {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            toast("Разрешите установку для MyVPN и нажмите «Обновить» ещё раз")
            try {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:$packageName")))
            } catch (e: Throwable) { }
            updateShown = false
            return
        }
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.myvpnupd", f)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Throwable) { toast("Не удалось открыть установку: ${e.javaClass.simpleName}") }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------- маршрутизация: российские сайты напрямую ----------
    private val RU_ROUTING_VER = 1

    private fun applyRuRouting() {
        if (prefs.getInt("ru_routing_v", 0) == RU_ROUTING_VER) return
        try {
            fun rule(remarks: String, tag: String, domain: List<String>? = null, ip: List<String>? = null,
                     port: String? = null, network: String? = null) =
                com.v2ray.ang.dto.entities.RulesetItem(
                    id = java.util.UUID.randomUUID().toString(), remarks = remarks, outboundTag = tag,
                    domain = domain, ip = ip, port = port, network = network
                )
            val rules = mutableListOf(
                rule("MyVPN: блок QUIC", "block", port = "443", network = "udp"),
                rule("MyVPN: локальная сеть", "direct", ip = listOf("geoip:private")),
                rule("MyVPN: локальные домены", "direct", domain = listOf("geosite:private")),
                // Только крупные сервисы (они есть в белых списках) — напрямую.
                // Остальные российские сайты идут через мост: так они открываются и при отключениях (БПЛА).
                rule("MyVPN: крупные российские сервисы", "direct", domain = listOf(
                    "domain:gosuslugi.ru", "domain:nalog.ru", "domain:nalog.gov.ru", "domain:mos.ru", "domain:esia.gosuslugi.ru",
                    "domain:sberbank.ru", "domain:sber.ru", "domain:sberbank.com", "domain:tbank.ru", "domain:tinkoff.ru",
                    "domain:vtb.ru", "domain:alfabank.ru", "domain:gazprombank.ru", "domain:nspk.ru", "domain:pochtabank.ru",
                    "domain:yandex.ru", "domain:yandex.net", "domain:yandex.com", "domain:yastatic.net", "domain:ya.ru",
                    "domain:dzen.ru", "domain:kinopoisk.ru",
                    "domain:vk.com", "domain:vk.ru", "domain:vk.me", "domain:userapi.com", "domain:vkuser.net",
                    "domain:vk-cdn.net", "domain:mycdn.me", "domain:ok.ru", "domain:mail.ru", "domain:imgsmail.ru",
                    "domain:max.ru", "domain:oneme.ru", "domain:rutube.ru",
                    "domain:ozon.ru", "domain:ozone.ru", "domain:wildberries.ru", "domain:wb.ru", "domain:wbbasket.ru",
                    "domain:wbstatic.net", "domain:avito.ru", "domain:avito.st", "domain:2gis.ru", "domain:rzd.ru",
                    "domain:mts.ru", "domain:beeline.ru", "domain:megafon.ru", "domain:t2.ru", "domain:tele2.ru", "domain:rt.ru"
                ))
            )
            com.v2ray.ang.handler.MmkvManager.encodeRoutingRulesets(rules)
            com.v2ray.ang.handler.MmkvManager.encodeSettings(com.v2ray.ang.AppConfig.PREF_ROUTING_DOMAIN_STRATEGY, "AsIs")
            com.v2ray.ang.handler.MmkvManager.encodeSettings(com.v2ray.ang.AppConfig.PREF_DOMESTIC_DNS, "77.88.8.8,77.88.8.1")
            prefs.edit().putInt("ru_routing_v", RU_ROUTING_VER).apply()
            lifecycleScope.launch {
                if (MessageHelper.queryOwnVpn(applicationContext) == true) {
                    LauncherManager.restartService(this@HomeActivity)
                }
            }
        } catch (e: Throwable) { }
    }

    // ---------- обновление серверов ----------
    private var healAt = 0L
    /** Связи нет: тихо обновляем серверы; если адрес входа поменялся — сами переподключаемся. */
    private fun autoHeal() {
        val now = SystemClock.elapsedRealtime()
        if (healing?.isActive == true || subscriptionRefresh?.isActive == true || autoJob?.isActive == true ||
            (healAt != 0L && now - healAt < 10 * 60_000L)
        ) return
        val selected = current()?.guid ?: return
        healAt = now
        healing = lifecycleScope.launch {
            val (updatedGuid, reconnect) = withContext(Dispatchers.IO) {
                if (MmkvManager.getSelectServer() != selected) return@withContext null
                val old = MmkvManager.decodeServerConfig(selected) ?: return@withContext null
                val oldEntry = ProfileEntry(selected, old)
                // Leave a running pair to Xray even when the subscription server is unreachable.
                if (MyVpnReserve.enabled(applicationContext) &&
                    MyVpnReserve.match(oldEntry, MyVpnReserve.siblings(oldEntry)) != null
                ) return@withContext null
                if (Engine.refreshSubsNow() < 0) return@withContext null
                val id = MmkvManager.getSelectServer() ?: return@withContext null
                val updated = MmkvManager.decodeServerConfig(id) ?: return@withContext null
                if (updated.subscriptionId != old.subscriptionId ||
                    !MyVpnEntryRules.sameVariant(updated.remarks, old.remarks)
                ) return@withContext null
                id to (old.duplicateIdentity() != updated.duplicateIdentity())
            } ?: return@launch
            val refreshed = withContext(Dispatchers.IO) { Engine.servers() }
            val active = reconnect && running && noNet && !starting &&
                MessageHelper.queryOwnVpn(applicationContext) == true
            if (isFinishing || isDestroyed || visibleGuid != selected) return@launch
            // Re-importing a subscription can replace GUIDs and invalidate the old sample.
            val restart = active && running && noNet && !starting
            healing = null
            reloadServers(refreshed)
            if (restart && current()?.guid == updatedGuid) LauncherManager.restartService(this@HomeActivity)
        }
    }

    private fun refreshSubs(manual: Boolean) {
        if (subscriptionRefresh?.isActive == true || healing?.isActive == true) return
        if (manual) toast("Обновляю серверы…")
        subscriptionRefresh = lifecycleScope.launch {
            val (n, refreshed) = withContext(Dispatchers.IO) {
                Engine.refreshSubsNow() to Engine.servers()
            }
            if (isFinishing || isDestroyed) return@launch
            if (n >= 0) prefs.edit().putLong("subs_at", System.currentTimeMillis()).apply()
            // The import transaction already resolves selection within the replaced subscription.
            // A missing GUID must never trigger a second search through unrelated subscriptions.
            reloadServers(refreshed)
            if (manual) toast(if (n < 0) "Не удалось обновить — проверьте интернет" else "Серверы обновлены: ${refreshed.size}")
            refreshAcct(true)
        }
    }

    // ---------- подписка, объявления, друзья ----------
    private fun acct(): org.json.JSONObject? = try {
        val t = prefs.getString("acct", null); if (t == null) null else org.json.JSONObject(t)
    } catch (e: Throwable) { null }

    private fun refreshAcct(force: Boolean) {
        if (!force && System.currentTimeMillis() - prefs.getLong("acct_at", 0L) < 10 * 60_000L) return
        pool.execute {
            val j = Acct.fetch()
            if (j != null) {
                prefs.edit().putString("acct", j.toString()).putLong("acct_at", System.currentTimeMillis()).apply()
                acctNotify(applicationContext, j, prefs)
            }
            ui.post { if (!isFinishing) renderAcct() }
        }
    }

    private fun renderAcct() {
        if (!::acctCard.isInitialized) return
        val j = acct()
        val pending = prefs.getString("order", null) != null
        if (j == null) {
            annBox.removeAllViews()
            acctCard.visibility = View.VISIBLE; acctBar.visibility = View.GONE
            if (pending) {
                acctDays.text = "⏳ Оплата проверяется"; acctDays.setTextColor(AMBER)
                acctSub.text = "Заявка №${prefs.getString("order_code", "")} · подписка включится сама"
                renewBtn.text = "Заявка"
            } else {
                acctDays.text = if (servers.isEmpty()) "Подписки пока нет" else "Подписка MyVPN"; acctDays.setTextColor(TXT)
                val tu = prefs.getBoolean("trial_used", false)
                acctSub.text = if (tu) "1, 3, 6 месяцев или год · дешевле при оплате сразу" else "Попробуйте бесплатно или купите подписку"
                renewBtn.text = if (tu) "Купить" else "Попробовать"
            }
            return
        }
        acctCard.visibility = View.VISIBLE; acctBar.visibility = View.VISIBLE
        val left = j.optLong("left") - (System.currentTimeMillis() / 1000 - j.optLong("now", System.currentTimeMillis() / 1000))
        val d = daysLeft(left)
        val color = when { left <= 0 || j.optBoolean("disabled") -> CORAL; left <= 3 * 86400 -> AMBER; else -> ACC }
        acctDays.text = when {
            j.optBoolean("disabled") -> "Подписка приостановлена"
            left <= 0 -> "Подписка закончилась"
            j.optBoolean("trial") -> "Тест · осталось $d дн."
            else -> "Осталось $d дн."
        }
        acctDays.setTextColor(color)
        val exp = java.text.SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(java.util.Date(j.optLong("expires") * 1000))
        acctSub.text = "до $exp · 📱 телефоны: ${if (j.has("phones")) j.optInt("phones") else j.optInt("online")} из ${j.optInt("limit", 4)}" + (if (j.has("plist")) " ›" else "")
        acctFill.background = box(color, 999)
        val f = (left.toDouble() / (30.0 * 86400)).coerceIn(0.0, 1.0)
        acctBar.post { acctFill.layoutParams = FrameLayout.LayoutParams((acctBar.width * f).toInt(), -1); acctFill.requestLayout() }
        renewBtn.text = if (pending) "Заявка" else "Продлить"
        if (pending) acctSub.text = "⏳ оплата №${prefs.getString("order_code", "")} проверяется"
        // объявления
        annBox.removeAllViews()
        val hidden = prefs.getStringSet("ann_hidden", emptySet()) ?: emptySet()
        val ann = j.optJSONArray("ann")
        if (ann != null) for (i in 0 until ann.length()) {
            val a = ann.optJSONObject(i) ?: continue
            val id = a.optString("id")
            // The panel generates these from its own probes. Keep hand-written notices.
            if (id in hidden || id.startsWith("maint-")) continue
            annBox.addView(hrow(10).apply {
                background = box(Color.parseColor("#231C3D"), 16, 1, Color.parseColor("#3D3270")); setPadding(dp(14), dp(12), dp(10), dp(12))
                addView(text("📢 " + a.optString("text"), 13f, TXT), lp(0, -2, 0, 1f))
                addView(text("✕", 16f, MUTED, 1).apply {
                    setPadding(dp(8), 0, dp(4), 0)
                    setOnClickListener {
                        prefs.edit().putStringSet("ann_hidden", HashSet(hidden) + id).apply(); renderAcct()
                    }
                })
            })
        }
    }

    private fun renew() {
        if (prefs.getString("order", null) != null) { pendingDialog(); return }
        toast("Загружаю тарифы…")
        pool.execute {
            val p = Pay.get("/plans?v=2&tok=" + java.net.URLEncoder.encode(myTok(), "UTF-8"))
            ui.post {
                if (isFinishing) return@post
                if (p == null) { toast("Нет связи с сервером, попробуйте ещё раз"); return@post }
                if (!p.optBoolean("ok")) { renewWa(); return@post }
                buyDialog(p)
            }
        }
    }

    private fun rub(n: Int) = String.format(Locale("ru"), "%,d", n).replace(',', ' ') + " ₽"

    private fun myTok(): String = acct()?.optString("tok")?.takeIf { it.isNotEmpty() } ?: prefs.getString("my_tok", "") ?: ""

    private fun buyDialog(p: org.json.JSONObject) {
        val arr = p.optJSONArray("plans") ?: return
        val plans = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        val labels = plans.map { o ->
            val save = o.optInt("save")
            "${o.optString("title")} — ${rub(o.optInt("price"))}" + (if (o.optInt("old") > 0) "  (было ${rub(o.optInt("old"))})" else "") +
                (if (save > 0) "\n     выгода ${rub(save)} (−${o.optInt("pct")}%) · ${rub(o.optInt("per_month"))}/мес" else "")
        }.toTypedArray()
        val td = p.optInt("trial")
        val withTrial = td > 0 && acct() == null && !prefs.getBoolean("trial_used", false)
        val items = if (withTrial) arrayOf("🎁 Бесплатно на $td ${dn(td)} — попробовать") + labels else labels
        val disc = p.optInt("disc")
        AlertDialog.Builder(this).setTitle((if (acct() != null) "Продлить подписку" else "Купить подписку") + (if (disc > 0) " · скидка $disc%" else ""))
            .setItems(items) { _, i -> if (withTrial && i == 0) startTrial(true) else payDialog(plans[if (withTrial) i - 1 else i], p) }
            .setNegativeButton("Отмена", null).show()
    }

    private fun payDialog(o: org.json.JSONObject, p: org.json.JSONObject) {
        val phone = p.optString("phone"); val bank = p.optString("bank")
        val price = rub(o.optInt("price"))
        try {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Номер", phone))
            toast("Номер скопирован")
        } catch (e: Throwable) { }
        val input = EditText(this).apply {
            hint = "Имя отправителя, как в банке"; setSingleLine(); textSize = 15f
            setText(prefs.getString("pay_name", "") ?: "")
        }
        val wrap = FrameLayout(this).apply { setPadding(dp(20), dp(4), dp(20), 0); addView(input) }
        val d = AlertDialog.Builder(this).setTitle("${o.optString("title")} — $price")
            .setMessage("1) Переведите $price по номеру\n$phone" + (if (bank.isNotEmpty()) "\n($bank, через СБП)" else " (через СБП)") +
                "\nНомер уже скопирован — вставьте его в приложении банка.\n\n2) Напишите ниже имя отправителя и нажмите «Я оплатил».\n\nПодписка включится сама, как только мы увидим перевод.")
            .setView(wrap)
            .setPositiveButton("Я оплатил", null)
            .setNegativeButton("Отмена", null)
            .show()
        d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val name = input.text.toString().trim()
            if (name.length < 2) { toast("Напишите имя отправителя перевода"); return@setOnClickListener }
            d.dismiss(); submitOrder(o, name, p)
        }
    }

    private fun submitOrder(o: org.json.JSONObject, name: String, p: org.json.JSONObject) {
        val dev = try { android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "" } catch (e: Throwable) { "" }
        val body = org.json.JSONObject().put("days", o.optInt("days")).put("name", name).put("dev", dev)
            .put("tok", myTok()).put("v", 2)
        toast("Отправляю заявку…")
        pool.execute {
            val r = Pay.post("/buy", body)
            ui.post {
                if (isFinishing) return@post
                if (r == null) { toast("Нет связи, нажмите «Купить» ещё раз"); return@post }
                if (!r.optBoolean("ok")) { toast(r.optString("error", "Не получилось")); return@post }
                prefs.edit().putString("order", r.optString("id")).putString("order_code", r.optString("code"))
                    .putString("order_title", "${r.optString("title")} — ${rub(r.optInt("price"))}")
                    .putString("order_wa", p.optString("wa")).putString("pay_name", name)
                    .putBoolean("order_notified", false).apply()
                renderAcct(); pendingDialog()
            }
        }
    }

    private fun pendingDialog() {
        val code = prefs.getString("order_code", "") ?: ""
        val title = prefs.getString("order_title", "") ?: ""
        val wa = (prefs.getString("order_wa", "") ?: "").filter { it.isDigit() }
        val b = AlertDialog.Builder(this).setTitle("⏳ Заявка №$code")
            .setMessage("$title\n\nМы проверяем перевод. Подписка включится автоматически — обычно в течение 30 минут (ночью может быть дольше). Приложение можно закрыть, придёт уведомление." +
                (if (wa.isNotEmpty()) "\n\nЧтобы было быстрее — отправьте номер заявки в WhatsApp." else ""))
            .setPositiveButton("ОК", null)
            .setNeutralButton("Отменить заявку") { _, _ ->
                AlertDialog.Builder(this).setMessage("Отменить заявку №$code? Если вы уже перевели деньги — не отменяйте.")
                    .setPositiveButton("Отменить") { _, _ -> clearOrder(); renderAcct() }
                    .setNegativeButton("Нет", null).show()
            }
        if (wa.isNotEmpty()) b.setNegativeButton("WhatsApp") { _, _ ->
            val msg = "Оплатил MyVPN: заявка №$code, $title. Отправитель: ${prefs.getString("pay_name", "")}"
            try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/$wa?text=" + android.net.Uri.encode(msg)))) }
            catch (e: Throwable) { toast("Не удалось открыть WhatsApp") }
        }
        b.show()
    }

    private fun dn(n: Int) = if (n % 10 == 1 && n % 100 != 11) "день" else if (n % 10 in 2..4 && n % 100 !in 12..14) "дня" else "дней"

    /** Первый запуск без подписки — сразу выдаём бесплатный тест. */
    private fun autoTrial() {
        if (prefs.getBoolean("trial_tried", false) || acct() != null || servers.isNotEmpty() || prefs.getString("order", null) != null) return
        prefs.edit().putBoolean("trial_tried", true).apply()
        startTrial(false)
    }

    private fun startTrial(manual: Boolean) {
        val dev = try { android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "" } catch (e: Throwable) { "" }
        val body = org.json.JSONObject().put("dev", dev).put("model", (Build.MANUFACTURER + " " + Build.MODEL).take(30))
        if (manual) toast("Подключаю бесплатный тест…")
        pool.execute {
            val r = Pay.post("/trial", body)
            ui.post {
                if (isFinishing) return@post
                if (r == null) {
                    if (manual) toast("Нет связи с сервером, попробуйте ещё раз") else prefs.edit().putBoolean("trial_tried", false).apply()
                    return@post
                }
                if (!r.optBoolean("ok")) { if (manual) toast(r.optString("error", "Тест недоступен")); return@post }
                val days = r.optInt("days", 4)
                prefs.edit().putBoolean("trial_used", true).putString("my_tok", r.optString("tok")).apply()
                if (r.optBoolean("active")) addSub(r.optString("link"))
                val b = AlertDialog.Builder(this)
                if (!r.optBoolean("again")) {
                    b.setTitle("🎁 $days ${dn(days)} бесплатно")
                        .setMessage("Вам подключён бесплатный доступ на $days ${dn(days)}.\n\nЧерез пару секунд нажмите большую кнопку, чтобы включить VPN.\n\nПонравится — купите подписку кнопкой «Продлить» на главном экране.")
                        .setPositiveButton("Отлично", null)
                } else if (r.optBoolean("active")) {
                    b.setTitle("Тест уже подключён").setMessage("На этом телефоне уже есть бесплатный тест — вернули его.").setPositiveButton("ОК", null)
                } else {
                    b.setTitle("Тест уже был").setMessage("На этом телефоне бесплатный тест уже использован. Купите подписку — это займёт пару минут.")
                        .setPositiveButton("Купить") { _, _ -> renew() }.setNegativeButton("Позже", null)
                }
                b.show()
            }
        }
    }

    private fun limitDialog() {
        AlertDialog.Builder(this).setTitle("📱 Лимит телефонов")
            .setMessage("На этой подписке уже подключено максимальное число телефонов.\n\nЧтобы подключить этот телефон, попросите продавца освободить место или купите отдельную подписку.")
            .setPositiveButton("Купить") { _, _ -> renew() }
            .setNegativeButton("ОК", null).show()
    }

    /** Клиент сам видит телефоны на подписке и убирает лишний. */
    private fun phonesDialog() {
        val j = acct() ?: return
        val arr = j.optJSONArray("plist") ?: return
        val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        if (list.isEmpty()) { toast("Телефоны появятся после следующего обновления"); return }
        val labels = list.map { o ->
            val m = o.optString("model").ifEmpty { "телефон" }
            val last = o.optLong("last")
            "📱 $m" + (if (m == DEV_MODEL) "  (похоже, этот)" else "") +
                (if (last > 0) "\n     был в сети " + java.text.SimpleDateFormat("dd.MM", Locale("ru")).format(java.util.Date(last * 1000)) else "")
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Телефоны: ${list.size} из ${j.optInt("limit", 4)}")
            .setItems(labels) { _, i ->
                val o = list[i]; val m = o.optString("model").ifEmpty { "телефон" }
                AlertDialog.Builder(this).setTitle("Убрать $m?")
                    .setMessage("На этом телефоне VPN перестанет работать, а место освободится для другого.")
                    .setPositiveButton("Убрать") { _, _ ->
                        pool.execute {
                            val r = Pay.post("/phone_del", org.json.JSONObject().put("tok", myTok()).put("k", o.optString("k")))
                            ui.post {
                                if (r == null) toast("Нет связи") else if (!r.optBoolean("ok")) toast(r.optString("error", "Не получилось"))
                                else { toast("Готово — место освободилось"); refreshAcct(true) }
                            }
                        }
                    }.setNegativeButton("Отмена", null).show()
            }
            .setNegativeButton("Закрыть", null).show()
    }

    private fun clearOrder() = prefs.edit().remove("order").remove("order_code").remove("order_title").remove("order_notified").apply()

    private var orderBusy = false
    private fun checkOrder() {
        val oid = prefs.getString("order", null) ?: return
        if (orderBusy) return
        orderBusy = true
        pool.execute {
            val j = Pay.get("/o/$oid")
            ui.post {
                orderBusy = false
                if (j == null || isFinishing || prefs.getString("order", null) != oid) return@post
                val code = prefs.getString("order_code", "") ?: ""
                when (j.optString("status")) {
                    "ok" -> {
                        val title = prefs.getString("order_title", "") ?: ""
                        clearOrder()
                        val link = j.optString("link")
                        if (link.isNotEmpty()) addSub(link) else refreshAcct(true)
                        AlertDialog.Builder(this).setTitle("✅ Оплата подтверждена")
                            .setMessage("Спасибо! $title — подписка включена." + (if (link.isNotEmpty()) "\n\nСерверы уже загружаются — через пару секунд нажмите большую кнопку, чтобы подключиться." else ""))
                            .setPositiveButton("Отлично", null).show()
                    }
                    "no" -> {
                        val wa = (prefs.getString("order_wa", "") ?: "").filter { it.isDigit() }
                        clearOrder()
                        val b = AlertDialog.Builder(this).setTitle("Оплата не найдена")
                            .setMessage("Мы не нашли перевод по заявке №$code. Если вы переводили деньги — напишите нам, разберёмся.")
                            .setPositiveButton("ОК", null)
                        if (wa.isNotEmpty()) b.setNeutralButton("WhatsApp") { _, _ ->
                            try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/$wa?text=" + android.net.Uri.encode("Заявка №$code: я переводил оплату за MyVPN")))) } catch (e: Throwable) { }
                        }
                        b.show()
                    }
                    "none", "replaced" -> clearOrder()
                }
                renderAcct()
            }
        }
    }

    private fun renewWa() {
        val j = acct()
        val wa = (j?.optString("wa") ?: "").filter { it.isDigit() }
        if (wa.isEmpty()) { toast("Напишите продавцу, чтобы продлить подписку"); return }
        val msg = j?.optString("renew_text") ?: "Хочу продлить MyVPN"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/$wa?text=" + android.net.Uri.encode(msg))))
        } catch (e: Throwable) { toast("Не удалось открыть WhatsApp") }
    }

    /** Помощь: ответы на частые вопросы — открываются даже без интернета. */
        private fun helpDialog() {
            val qa = listOf(
                "Не подключается" to getString(R.string.myvpn_explain) + "\n\n" + getString(R.string.myvpn_try_other),
                "На 4G не работает, на Wi-Fi работает" to getString(R.string.myvpn_mobile_help),
            "Работает медленно" to "Выберите другую страну на вкладке «Страны». Если медленно везде — проверьте интернет без VPN: вечером у операторов скорость бывает ниже.",
                "VPN сам отключается" to "Телефон закрывает приложения, чтобы экономить батарею.\n\nОткройте: Настройки → Приложения → MyVPN → Батарея → «Без ограничений».",
                "Не открывается банк или Госуслуги" to "Российские сайты и так идут напрямую, мимо VPN. Если приложение банка всё равно не открывается — выключите VPN на время оплаты.",
                "Лишний телефон на подписке" to "На главном экране нажмите на строку подписки («📱 телефоны: …») — откроется список телефонов. Лишний можно убрать, и место освободится.",
                "Как продлить подписку" to "Нажмите «Продлить» на главном экране, выберите срок и переведите деньги по СБП. Затем нажмите «Я оплатил» — подписка продлится после проверки, придёт уведомление.",
                "Не устанавливается обновление" to "На Samsung: Настройки → Безопасность и конфиденциальность → Автоблокировка → выключить. Затем установите обновление ещё раз.",
                "MyVPN на iPhone" to "Откройте на iPhone сайт mysvyaz05.ru/iphone — там пошаговая инструкция и бесплатный тест."
            )
            AlertDialog.Builder(this).setTitle("❓ Помощь")
                .setItems(qa.map { it.first }.toTypedArray()) { _, i ->
                    AlertDialog.Builder(this).setTitle(qa[i].first).setMessage(qa[i].second)
                        .setPositiveButton("Понятно", null)
                        .setNeutralButton("Не помогло") { _, _ -> contactUs("Не помогло: " + qa[i].first) }
                        .show()
                }
                .setPositiveButton("Написать нам") { _, _ -> contactUs("") }
                .setNegativeButton("Закрыть", null).show()
        }

        private fun contactUs(topic: String) {
            val wa = (acct()?.optString("wa") ?: prefs.getString("order_wa", "") ?: "").filter { it.isDigit() }
            if (wa.isEmpty()) { toast("Напишите продавцу, у которого покупали MyVPN"); return }
            val model = android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
            val msg = "Здравствуйте! Вопрос по MyVPN" + (if (topic.isNotEmpty()) " ($topic)" else "") + ". Телефон: $model"
            try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/$wa?text=" + android.net.Uri.encode(msg)))) }
            catch (e: Throwable) { toast("Не удалось открыть WhatsApp") }
        }

        private fun partnerOpen() {
        try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://mysvyaz05.ru/partner"))) }
        catch (e: Throwable) { toast("Откройте в браузере: mysvyaz05.ru/partner") }
    }

    private fun inviteDialog() {
        val r = acct()?.optJSONObject("ref")
        if (r == null || r.optString("code").isEmpty()) { toast("Сначала добавьте подписку MyVPN"); refreshAcct(true); return }
        val code = r.optString("code"); val link = r.optString("link"); val bonus = r.optInt("bonus", 7); val pct = r.optInt("pct")
        AlertDialog.Builder(this)
            .setTitle("🎁 Пригласите друга")
            .setMessage((if (pct > 0) "Друг получит скидку $pct% на первую покупку, а вы — +$bonus дн. бесплатно, когда он оформит подписку." else "Вы получите +$bonus дн. бесплатно, когда друг оформит подписку.") + "\n\nВаш код: $code\nПриглашено друзей: ${r.optInt("count")}\n\nОтправьте другу ссылку — там приложение и кнопка для подключения.")
            .setPositiveButton("Поделиться") { _, _ ->
                val t = "Пользуюсь MyVPN — YouTube, Instagram и Telegram работают, а при отключениях интернета есть антиглушилка. Подключайся по моей ссылке: $link"
                try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Пригласить друга")) } catch (e: Throwable) { }
            }
            .setNegativeButton("Закрыть", null).show()
    }

    private fun trafficDialog() {
        val j = acct()
        if (j == null) { toast("Сначала добавьте подписку MyVPN"); refreshAcct(true); return }
        val b = j.optLong("traffic30")
        val gb = if (b >= 1_073_741_824L) String.format(Locale("ru"), "%.1f ГБ", b / 1_073_741_824.0) else "${b / 1_048_576} МБ"
        val sb = StringBuilder("За 30 дней: $gb\n")
        val s = j.optJSONArray("services30")
        if (s != null && s.length() > 0) {
            sb.append("\nЧаще всего через VPN:\n")
            for (i in 0 until s.length()) { val x = s.optJSONArray(i) ?: continue; sb.append("• ${x.optString(0)} — ${x.optInt(1)}%\n") }
        }
        sb.append("\nКрупные российские сервисы идут напрямую и здесь не считаются.")
        AlertDialog.Builder(this).setTitle("📊 Мой трафик").setMessage(sb.toString()).setPositiveButton("ОК", null).show()
    }

    private fun jamDialog() {
        lifecycleScope.launch {
            val on = withContext(Dispatchers.IO) { MyVpnReserve.enabled(applicationContext) }
            if (isFinishing || isDestroyed) return@launch
            AlertDialog.Builder(this@HomeActivity)
                .setTitle(R.string.myvpn_auto)
                .setMessage(R.string.myvpn_explain)
                .setPositiveButton(if (on) R.string.myvpn_disable else R.string.myvpn_enable) { _, _ ->
                    lifecycleScope.launch {
                        val ok = withContext(Dispatchers.IO) { MyVpnReserve.setEnabled(!on) }
                        toast(getString(if (ok) R.string.myvpn_saved else R.string.toast_failure))
                    }
                }
                .setNegativeButton(R.string.action_cancel, null).show()
        }
    }

    private fun notifDialog() {
        val j = acct()
        val sb = StringBuilder()
        if (j != null) {
            val left = j.optLong("left") - (System.currentTimeMillis() / 1000 - j.optLong("now", System.currentTimeMillis() / 1000))
            sb.append(when {
                j.optBoolean("disabled") -> "⛔ Подписка приостановлена"
                left <= 0 -> "⛔ Подписка закончилась — нажмите «Продлить» на главном экране"
                left <= 3 * 86400 -> "⏳ Подписка заканчивается через ${daysLeft(left)} дн."
                else -> "✅ Подписка активна: осталось ${daysLeft(left)} дн."
            }).append("\n")
            val ann = j.optJSONArray("ann")
            if (ann != null && ann.length() > 0) {
                sb.append("\n")
                for (i in 0 until ann.length()) { val a = ann.optJSONObject(i) ?: continue; sb.append("📢 ").append(a.optString("text")).append("\n\n") }
            } else sb.append("\nНовых объявлений нет.")
        } else sb.append("Уведомлений пока нет.\n\nКупите подписку кнопкой «Купить» на главном экране или добавьте ссылку в Профиле.")
        if (running && noNet) sb.append("\n\n").append(getString(R.string.myvpn_try_other))
        AlertDialog.Builder(this).setTitle("🔔 Уведомления").setMessage(sb.toString().trim())
            .setPositiveButton("ОК", null)
            .setNeutralButton("Обновить") { _, _ -> refreshAcct(true); toast("Обновляю…") }
            .show()
        prefs.edit().putStringSet("ann_hidden", emptySet()).apply()
        renderAcct()
    }

    private fun checkDaemon() {
        if (daemonCheck?.isActive == true) return
        daemonCheck = lifecycleScope.launch {
            val snapshot = MessageHelper.queryVpnSnapshot(applicationContext) ?: return@launch
            val up = snapshot.active
            val expected = visibleGuid
            if (up && healing?.isActive != true && subscriptionRefresh?.isActive != true) {
                val changed = withContext(Dispatchers.IO) {
                    if (MmkvManager.getSelectServer() != expected) Engine.servers() else null
                }
                if (changed != null && expected == visibleGuid && healing?.isActive != true &&
                    subscriptionRefresh?.isActive != true
                ) reloadServers(changed)
            }
            activeRoute = snapshot.route
            if (up == running) {
                if (up && latency < 0 && failCount == 0) refreshOnline()
                return@launch
            }
            running = up
            accessCheck?.cancel()
            starting = false
            power.busy = false
            if (up) {
                if (prefs.getLong("since", 0L) == 0L) {
                    prefs.edit().putLong("since", System.currentTimeMillis()).apply()
                }
                diagTv.text = ""
                refreshOnline()
            } else {
                prefs.edit().putLong("since", 0L).apply()
                invalidateChecks()
                downSpark.clear()
                upSpark.clear()
            }
            if (pages[2].visibility == View.VISIBLE) runChecks()
        }
    }

    private fun onPower() {
        if (starting) return
        if (running) {
            countrySwitch.isChecked = false
            invalidateChecks()
            Engine.stop(this); starting = true; power.busy = true
            ui.postDelayed({ starting = false; power.busy = false }, 2500)
            return
        }
        if (servers.isEmpty()) reloadServers()
        if (servers.isEmpty()) { toast("Сначала добавьте подписку MyVPN"); subDialog(); return }
        val selected = Engine.selected()
        if (selected == null || servers.none { it.guid == selected }) {
            reloadServers()
            if (current() == null) {
                toast(getString(R.string.toast_server_not_found_in_group))
                show(1)
                return
            }
        }
        val prep = try { VpnService.prepare(this) } catch (e: Throwable) { null }
        if (prep != null) startActivityForResult(prep, 77) else doStart()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 77 && resultCode == Activity.RESULT_OK) doStart()
    }

    private var attempt = 0

    private fun doStart() {
        starting = true; power.busy = true; attempt = 0
        Engine.log.clear(); diagTv.text = ""
        tryNext()
    }

    private fun tryNext() {
        if (running) return
        val g = Engine.selected()
        val r = when (attempt) {
            0 -> Engine.call(Engine.LAUNCH, listOf("startService", "startVService"), this, g)
            1 -> Engine.call(Engine.LAUNCH, listOf("startServiceFromToggle", "startVServiceFromToggle"), this)
            2 -> Engine.call(Engine.LAUNCH, listOf("startVService", "startV2Ray", "startService"), this)
            else -> null
        }
        if (r == null) {
            starting = false; power.busy = false
            diagTv.text = "Не запустилось. Серверов: ${servers.size}, выбран: ${if (g == null) "нет" else "да"}\n" + Engine.log.joinToString("\n")
            toast("Не удалось подключиться — пришлите скриншот")
            return
        }
        attempt++
        ui.postDelayed({ if (!running && starting) tryNext() }, if (r.ok) 5000L else 150L)
    }

    private fun choose(s: Srv) {
        countrySwitch.isChecked = false
        invalidateChecks()
        prefs.edit().putBoolean("jam_on", false).remove("jam_prev").apply()
        Engine.select(s.guid)
        visibleGuid = s.guid
        if (running) Engine.restart(this)
        renderList(); updateServerCard(); show(0)
    }

    private fun pickFastest() {
        if (autoJob?.isActive == true || starting || alternateJob?.isActive == true) return
        if (subscriptionRefresh?.isActive == true || healing?.isActive == true) {
            return toast(getString(R.string.connection_test_testing))
        }
        val from = visibleGuid ?: return toast(getString(R.string.toast_server_not_found_in_group))
        val network = networkId() ?: return toast(getString(R.string.myvpn_try_other))
        val snapshot = servers
        autoJob = lifecycleScope.launch {
            autoSub.setText(R.string.connection_test_testing)
            try {
                val ids: Set<String> = withContext(Dispatchers.IO) {
                    if (!SettingsManager.isVpnMode() || SettingsManager.isRootMode()) return@withContext emptySet()
                    val group = MmkvManager.decodeServerConfig(from)?.subscriptionId ?: return@withContext emptySet()
                    val sub = MmkvManager.decodeSubscription(group) ?: return@withContext emptySet()
                    if (!sub.enabled || !MyVpnEntryRules.ownsSubscription(sub.url) ||
                        !sub.prevProfile.isNullOrBlank() || !sub.nextProfile.isNullOrBlank()
                    ) return@withContext emptySet()
                    val known = MmkvManager.decodeServerList(group).toSet()
                    if (from !in known) return@withContext emptySet()
                    snapshot.mapNotNull { item ->
                        if (item.guid !in known || MyVpnEntryRules.manualReserve(item.remarks)) return@mapNotNull null
                        val p = MmkvManager.decodeServerConfig(item.guid) ?: return@mapNotNull null
                        item.guid.takeIf {
                            p.configType == com.v2ray.ang.enums.EConfigType.VLESS &&
                                p.subscriptionId == group && p.security == AppConfig.REALITY && p.insecure != true
                        }
                    }.take(8).toSet()
                }
                if (ids.isEmpty()) return@launch toast(getString(R.string.myvpn_try_other))
                val best = testProfiles(ids, 14_000L)
                if (withContext(Dispatchers.IO) { MmkvManager.getSelectServer() } != from ||
                    visibleGuid != from || networkId() != network || snapshot !== servers
                ) return@launch
                val next = snapshot.singleOrNull { it.guid == best }
                if (next == null) {
                    toast(getString(R.string.myvpn_auto_failed))
                } else {
                    autoJob = null
                    if (next.guid != from || !running || noNet) choose(next) else show(0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "MyVPN profile test failed in VPN mode for $from", e)
                toast(getString(R.string.myvpn_auto_failed))
            } finally {
                autoSub.setText(R.string.myvpn_auto_test)
            }
        }
    }

    private fun reloadServers(refreshed: List<Srv> = Engine.servers()) {
        val old = servers.associateBy { it.guid }
        servers = refreshed.onEach { s -> old[s.guid]?.let { s.ping = it.ping } }
        val selected = current()?.guid
        if (visibleGuid != selected) {
            visibleGuid = selected
            invalidateChecks()
            if (pages[2].visibility == View.VISIBLE) runChecks()
        }
        renderList(); updateServerCard()
    }

    private fun current(): Srv? {
        val selected = Engine.selected() ?: return null
        return servers.firstOrNull { it.guid == selected }
    }

    private fun updateServerCard() {
        if (!::srvName.isInitialized) return
        val s = current()
        if (s == null) {
            srvCode.text = "?"
            srvName.text = if (servers.isEmpty()) "Нет серверов" else getString(R.string.title_server)
            srvSub.text = if (servers.isEmpty()) "Добавьте подписку в профиле" else getString(R.string.toast_server_not_found_in_group)
            srvPing.text = "—"
            srvBars.level = 0
            if (::exitCode.isInitialized) { exitCode.text = "—"; exitName.text = "—" }
            return
        }
        srvCode.text = s.code; srvName.text = s.name
        val kind = MyVpnEntryRules.label(s.remarks).substringAfter("·", "").trim()
        srvSub.text = if (kind.isNotEmpty()) kind.replaceFirstChar { it.uppercase() } else if (s.city.isNotEmpty()) "${s.city} · защищено" else "Защищённое соединение"
        val p = if (running) latency else s.ping
        srvPing.text = if (p < 0) "—" else "$p мс"
        srvBars.level = when { p < 0 -> 0; p < 80 -> 4; p < 150 -> 3; p < 300 -> 2; else -> 1 }
        srvBars.color = when { p < 0 -> MUTED; p < 150 -> ACC; p < 300 -> AMBER; else -> CORAL }
        srvPing.setTextColor(srvBars.color)
        if (::exitCode.isInitialized) { exitCode.text = s.code; exitName.text = listOf(s.name, s.city).filter { it.isNotBlank() }.distinct().joinToString(" · ") }
    }

    private fun pingServers() {
        pingAge.text = "проверяю пинг…"
        val list = servers
        for (s in list) pool.execute {
            s.ping = tcpMs(s.host, s.port)
            ui.post { renderList(); updateServerCard(); pingAge.text = "пинг обновлён сейчас"; lastPingAt = SystemClock.elapsedRealtime() }
        }
    }

    private fun tcpMs(host: String?, port: Int?): Long {
        if (host.isNullOrBlank() || port == null) return -1
        return try {
            val t = SystemClock.elapsedRealtime()
            Socket().use { it.connect(InetSocketAddress(host, port), 3000) }
            SystemClock.elapsedRealtime() - t
        } catch (e: Throwable) { -1 }
    }

    private data class HttpCheck(val latency: Long, val status: Int? = null)

    private fun checkUrl(url: String, tunneled: Boolean): HttpCheck {
        val t = SystemClock.elapsedRealtime()
        return try {
            val proxy = if (tunneled) Engine.proxy() else java.net.Proxy.NO_PROXY
            val connection = URL(url).openConnection(proxy) as HttpURLConnection
            try {
                connection.connectTimeout = 4000
                connection.readTimeout = 4000
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                val code = connection.responseCode
                val ok = MyVpnEntryRules.checkSucceeded(code, url.endsWith("/generate_204"))
                HttpCheck(if (ok) SystemClock.elapsedRealtime() - t else -1L, code.takeIf { it > 0 })
            } finally {
                connection.disconnect()
            }
        } catch (_: java.io.IOException) {
            HttpCheck(-1L)
        } catch (_: SecurityException) {
            HttpCheck(-1L)
        }
    }

    private fun fmt(mbit: Double) = if (mbit >= 100) String.format(Locale("ru"), "%.0f", mbit) else String.format(Locale("ru"), "%.1f", mbit)

    private fun timerText(): String {
        val since = prefs.getLong("since", 0L)
        if (since == 0L) return "00:00:00"
        val s = (System.currentTimeMillis() - since) / 1000
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
    }

    private var tickN = 0
    private val tick = object : Runnable {
        override fun run() {
            if (starting || tickN % 5 == 0) checkDaemon()
            power.on = running
            power.label = if (running) timerText() else if (starting) "…" else "Старт"
            pill.text = when {
                running && noNet -> getString(R.string.myvpn_no_response)
                running && failCount == 1 -> getString(R.string.myvpn_retry)
                running && latency < 0 -> getString(R.string.connection_test_testing)
                running -> getString(R.string.myvpn_response)
                starting -> getString(R.string.connection_test_testing)
                else -> getString(R.string.connection_not_connected)
            }
            val pc = if (running && noNet) CORAL else if (running && latency >= 0) ACC else AMBER
            pill.setTextColor(pc); pillDot.background = box(pc, 999)
            pillBox.background = box(if (running && noNet) Color.parseColor("#2A1414") else if (running) ACC_BG else Color.parseColor("#2A1E12"), 999)
            hintTv.text = when {
                running && noNet -> getString(R.string.myvpn_try_other)
                running -> getString(R.string.myvpn_stop)
                else -> getString(R.string.myvpn_start)
            }
            // скорость
            val rx = TrafficStats.getTotalRxBytes(); val tx = TrafficStats.getTotalTxBytes()
            if (running && lastRx >= 0 && rx >= lastRx) {
                val d = (rx - lastRx) * 8 / 1e6; val u = (tx - lastTx) * 8 / 1e6
                downTv.text = fmt(d); upTv.text = fmt(u)
                downSpark.push(d.toFloat()); upSpark.push(u.toFloat())
            } else if (!running) { downTv.text = "—"; upTv.text = "—" }
            lastRx = rx; lastTx = tx
            renderRoute(pc)
            tickN++
            if (running && !countrySwitch.isChecked && legacyCheck?.isActive != true && tickN % 60 == 30) {
                legacyCheck = lifecycleScope.launch {
                    val message = withContext(Dispatchers.IO) {
                        jamStep(applicationContext, prefs)
                    } ?: return@launch
                    toast(message)
                    myNotify(this@HomeActivity, 7702, "MyVPN", message)
                    reloadServers()
                }
            }
            if (running && (tickN % 15 == 0 || (failCount > 0 && tickN % 5 == 0))) refreshOnline()
            if (tickN % 10 == 5) checkOrder()
            ui.postDelayed(this, 1000)
        }
    }

    private fun invalidateChecks() {
        autoJob?.cancel()
        detailJob?.cancel()
        cancelAlternate()
        legacyCheck?.cancel()
        onlineCheck?.cancel()
        healing?.cancel()
        accessCheck?.cancel()
        activeRoute = null
        pulse.clear()
        renderPulse()
        checksBox.removeAllViews()
        checksAge.text = ""
        failCount = 0
        latency = -1
        noNet = false
        ipTv.text = ""
        hop1.text = ""
        totalTv.text = "—"
    }

    private data class Probe(val delay: Long, val network: Long?)

    private fun networkId(): Long? {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return null
        val network = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(network) ?: return null
        return network.networkHandle.takeIf {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    private suspend fun tunnelLatency(): Long {
        val client = probeClient.newBuilder().proxy(Engine.proxy()).build()
        return MyVpnReachability.measure(listOf(AppConfig.DELAY_TEST_URL,
            "https://cp.cloudflare.com/generate_204", "https://www.youtube.com/generate_204")) { url ->
            suspendCancellableCoroutine<Long> { result ->
                val request = Request.Builder().url(url).header("Connection", "close").build()
                val call = client.newCall(request)
                val started = SystemClock.elapsedRealtime()
                result.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: java.io.IOException) {
                        if (result.isActive) result.resume(-1L)
                    }
                    override fun onResponse(call: Call, response: Response) {
                        val ok = response.use { MyVpnEntryRules.checkSucceeded(it.code, true) }
                        if (result.isActive) result.resume(if (ok) SystemClock.elapsedRealtime() - started else -1L)
                    }
                })
            }
        }
    }

    private fun cancelAlternate() {
        alternateJob?.cancel()
        alternateJob = null
        recovery.clear()
    }

    /** Test specific GUIDs only. Leave subscription sorting, removal and the live VPN alone. */
    private suspend fun testProfiles(ids: Set<String>, timeout: Long): String? {
        val token = java.util.UUID.randomUUID().toString()
        val result = CompletableDeferred<Unit>()
        val delays = mutableMapOf<String, Long>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent == null || intent.getStringExtra(MessageHelper.EXTRA_REQUEST_ID) != token) return
                when (intent.getIntExtra("key", 0)) {
                    AppConfig.MSG_MEASURE_CONFIG_SUCCESS -> {
                        val sample = intent.serializable<RealPingResult>("content") ?: return
                        if (sample.guid in ids) delays[sample.guid] = sample.delayMillis
                        if (delays.size == ids.size) result.complete(Unit)
                    }
                    AppConfig.MSG_MEASURE_CONFIG_CANCEL -> {
                        delays.clear()
                        result.complete(Unit)
                    }
                    AppConfig.MSG_MEASURE_CONFIG_FINISH -> result.complete(Unit)
                }
            }
        }
        ContextCompat.registerReceiver(this, receiver, IntentFilter(AppConfig.BROADCAST_ACTION_ACTIVITY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        return try {
            val task = TestServiceMessage(AppConfig.MSG_MEASURE_CONFIG_START, serverGuids = ids.toList())
            MessageHelper.sendMsg2TestService(this, task, token)
            withTimeoutOrNull(timeout) { result.await() }
            MyVpnReachability.quickest(ids, delays)
        } finally {
            unregisterReceiver(receiver)
        }
    }

    private fun tryAlternative(selected: Srv, network: Long) {
        if (healing?.isActive == true || subscriptionRefresh?.isActive == true || autoJob?.isActive == true || starting) return
        alternateJob = lifecycleScope.launch {
            if (!switching.compareAndSet(false, true)) return@launch
            try {
                val ctx = applicationContext
                val other = withContext(Dispatchers.IO) { MyVpnReserve.otherExit(selected.guid) }
                if (other == null) {
                    autoHeal()
                    return@launch
                }
                countryNote.setText(R.string.myvpn_testing_exit)
                if (testProfiles(setOf(other.guid), 30_000L) != other.guid) {
                    autoHeal()
                    return@launch
                }
                // During the test the original may recover or the phone may move to another network.
                val original = withContext(Dispatchers.IO) { tunnelLatency() }
                val active = MessageHelper.queryOwnVpn(ctx) == true
                if (!running || starting || !countrySwitch.isChecked || visibleGuid != selected.guid ||
                    !MyVpnRecovery.canSwitch(network, networkId(), original >= 0, true, active)
                ) return@launch
                val switched = withContext(Dispatchers.IO) {
                    val current = MyVpnReserve.otherExit(selected.guid)
                    ensureActive()
                    if (current != other || network != networkId() ||
                        !MmkvManager.selectIfCurrent(selected.guid, other.guid, other.profile.subscriptionId)
                    ) return@withContext false
                    // A restart command cannot start a stopped daemon.
                    LauncherManager.restartService(ctx)
                    true
                }
                if (switched) {
                    alternateJob = null
                    countrySwitch.isChecked = false
                    prefs.edit().putBoolean("jam_on", false).remove("jam_prev").apply()
                    toast(getString(R.string.myvpn_switching, selected.name, Country.detect(other.profile.remarks)[1]))
                    reloadServers(withContext(Dispatchers.IO) { Engine.servers() })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "MyVPN alternate exit test failed in VPN mode for ${selected.guid}", e)
            } finally {
                switching.set(false)
            }
        }
    }

    private fun refreshOnline() {
        if (!running || starting || onlineCheck?.isActive == true || alternateJob?.isActive == true) return
        val selected = current() ?: return
        onlineCheck = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                if (MmkvManager.getSelectServer() != selected.guid) return@withContext null
                val network = networkId()
                val latency = tunnelLatency()
                if (network != networkId()) return@withContext null
                if (MmkvManager.getSelectServer() == selected.guid) Probe(latency, network) else null
            } ?: return@launch
            if (!running || isFinishing || isDestroyed || visibleGuid != selected.guid) return@launch
            val (lat, network) = result
            pulse.record(lat)
            renderPulse()
            latency = lat
            failCount = if (lat < 0) (failCount + 1).coerceAtMost(2) else 0
            val wasDown = noNet
            noNet = failCount >= 2
            val armed = isReserveCheck && countrySwitch.isChecked &&
                activeRoute != MyVpnRoute.MANUAL && !MyVpnEntryRules.manualReserve(selected.remarks)
            val test = recovery.shouldTest(armed, network, lat >= 0, SystemClock.elapsedRealtime())
            if (noNet && test && network != null) {
                tryAlternative(selected, network)
            } else if (noNet && !wasDown && !armed) {
                autoHeal()
            }
            totalTv.text = if (lat >= 0) getString(R.string.server_test_delay_value, lat) else "—"
            updateServerCard()
            detailJob?.cancel()
            ipTv.text = ""
            hop1.text = ""
            // A slow TCP dial or country lookup must not delay the VPN status.
            val single = activeRoute == MyVpnRoute.SINGLE || activeRoute == MyVpnRoute.MANUAL
            detailJob = lifecycleScope.launch {
                val (first, code) = withContext(Dispatchers.IO) {
                    val tcp = if (single) tcpMs(selected.host, selected.port) else -1L
                    val ip = if (lat >= 0) countryThroughTunnel() else ""
                    tcp to ip.uppercase(Locale.ROOT)
                }
                if (!running || visibleGuid != selected.guid || networkId() != network) return@launch
                if (code.length == 2 && code.all { it in 'A'..'Z' }) {
                    ipTv.text = getString(R.string.myvpn_country, Country.detect(code)[1])
                }
                if (first >= 0) hop1.text = getString(R.string.myvpn_tcp, first)
            }
        }
    }

    private fun countryThroughTunnel(): String = try {
        val c = URL("https://ipapi.co/country/").openConnection(Engine.proxy()) as HttpURLConnection
        try {
            c.setRequestProperty("User-Agent", "MyVPN")
            c.connectTimeout = 3000
            c.readTimeout = 3000
            c.instanceFollowRedirects = false
            if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readLine().orEmpty().trim() } else ""
        } finally {
            c.disconnect()
        }
    } catch (_: java.io.IOException) {
        ""
    }

    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
}
