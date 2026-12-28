package io.github.n3p_tun3.sidekick

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log

/**
 * Turns developer options (and optionally USB and wireless debugging) off and back on,
 * and remembers what they were set to so they are restored exactly.
 *
 * All state lives in SharedPreferences, so it survives the app being killed.
 */
object Guard {
    private const val TAG = "Sidekick"
    private const val PREFS = "guard"
    private const val KEY_PROTECTED = "protected_packages"
    private const val KEY_TOGGLE_ADB = "toggle_adb"
    private const val KEY_TOGGLE_WIFI_ADB = "toggle_wifi_adb"
    private const val KEY_SETUP_DONE = "setup_done"
    private const val KEY_HIDDEN = "hidden"
    private const val KEY_HIDDEN_FOR = "hidden_for"
    private const val KEY_SAVED_DEV = "saved_dev"
    private const val KEY_SAVED_ADB = "saved_adb"
    private const val KEY_SAVED_WIFI_ADB = "saved_wifi_adb"

    private const val DEV = Settings.Global.DEVELOPMENT_SETTINGS_ENABLED
    private const val ADB = Settings.Global.ADB_ENABLED
    // Settings.Global.ADB_WIFI_ENABLED is @hide in the public SDK; available on API 30+ (Android 11).
    private const val ADB_WIFI = "adb_wifi_enabled"

    val devUri: Uri = Settings.Global.getUriFor(DEV)
    val adbUri: Uri = Settings.Global.getUriFor(ADB)
    val wifiAdbUri: Uri = Settings.Global.getUriFor(ADB_WIFI)

    fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- User choices ----

    fun protectedPackages(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_PROTECTED, emptySet())!!.toSet()

    fun setProtected(ctx: Context, pkg: String, value: Boolean) {
        val set = protectedPackages(ctx).toMutableSet()
        if (value) set.add(pkg) else set.remove(pkg)
        prefs(ctx).edit().putStringSet(KEY_PROTECTED, set).apply()
    }

    fun toggleAdb(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_TOGGLE_ADB, true)

    fun setToggleAdb(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_TOGGLE_ADB, value).apply()
    }

    fun toggleWifiAdb(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 30 && prefs(ctx).getBoolean(KEY_TOGGLE_WIFI_ADB, true)

    fun setToggleWifiAdb(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_TOGGLE_WIFI_ADB, value).apply()
    }

    fun setupDone(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SETUP_DONE, false)

    fun setSetupDone(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_SETUP_DONE, value).apply()
    }

    fun isHidden(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_HIDDEN, false)

    /** Package of the app developer options were turned off for, if any. */
    fun hiddenFor(ctx: Context): String? =
        if (isHidden(ctx)) prefs(ctx).getString(KEY_HIDDEN_FOR, null) else null

    // ---- Permissions ----

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasUsageAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun devOptionsOn(ctx: Context): Boolean = read(ctx, DEV) == 1
    fun adbOn(ctx: Context): Boolean = read(ctx, ADB) == 1
    fun wifiAdbOn(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 30 && read(ctx, ADB_WIFI) == 1

    // ---- Switching ----

    /** Turn developer options off, remembering the current values. */
    @Synchronized
    fun hide(ctx: Context, forPackage: String? = null) {
        if (!hasPermission(ctx)) return
        val dev = read(ctx, DEV)
        val adb = read(ctx, ADB)
        val adbToo = toggleAdb(ctx)
        val wifiSupported = Build.VERSION.SDK_INT >= 30
        val wifiAdb = if (wifiSupported) read(ctx, ADB_WIFI) else 0
        val wifiAdbToo = wifiSupported && toggleWifiAdb(ctx)

        if (isHidden(ctx)) {
            val allAlreadyOff = dev == 0 &&
                (!adbToo || adb == 0) &&
                (!wifiAdbToo || wifiAdb == 0)
            if (allAlreadyOff) {
                // Already off; just note which app it's for now.
                prefs(ctx).edit().putString(KEY_HIDDEN_FOR, forPackage).apply()
                return
            }
            if (dev == 0) {
                // Keep the original saved dev/adb/wifi state; only turn off what's still on.
                val p = prefs(ctx)
                val edit = p.edit().putString(KEY_HIDDEN_FOR, forPackage)
                if (adbToo && adb != 0) edit.putInt(KEY_SAVED_ADB, adb)
                if (wifiAdbToo && wifiAdb != 0) edit.putInt(KEY_SAVED_WIFI_ADB, wifiAdb)
                edit.commit()
                if (adbToo && adb != 0) write(ctx, ADB, 0)
                if (wifiAdbToo && wifiAdb != 0) write(ctx, ADB_WIFI, 0)
                Log.i(TAG, "updated hidden for $forPackage (adb was $adb, wifiAdb was $wifiAdb)")
                return
            }
        }
        // Save first, so a crash mid-way can still be undone.
        prefs(ctx).edit()
            .putBoolean(KEY_HIDDEN, true)
            .putString(KEY_HIDDEN_FOR, forPackage)
            .putInt(KEY_SAVED_DEV, dev)
            .putInt(KEY_SAVED_ADB, if (adbToo) adb else -1)
            .putInt(KEY_SAVED_WIFI_ADB, if (wifiAdbToo) wifiAdb else -1)
            .commit()
        if (adbToo && adb != 0) write(ctx, ADB, 0)
        if (wifiAdbToo && wifiAdb != 0) write(ctx, ADB_WIFI, 0)
        if (dev != 0) write(ctx, DEV, 0)
        Log.i(TAG, "hidden for $forPackage (dev was $dev, adb was $adb, wifiAdb was $wifiAdb)")
    }

    /** Put developer options back the way they were before [hide]. */
    @Synchronized
    fun restore(ctx: Context) {
        if (!isHidden(ctx) || !hasPermission(ctx)) return
        val p = prefs(ctx)
        val dev = p.getInt(KEY_SAVED_DEV, 0)
        val adb = p.getInt(KEY_SAVED_ADB, -1)
        val wifiAdb = p.getInt(KEY_SAVED_WIFI_ADB, -1)
        if (dev != 0) write(ctx, DEV, dev)
        if (adb > 0) write(ctx, ADB, adb)
        // Android only allows wireless debugging while developer options are on.
        if (Build.VERSION.SDK_INT >= 30 && wifiAdb > 0 && dev != 0 && devOptionsOn(ctx)) {
            write(ctx, ADB_WIFI, wifiAdb)
        }
        p.edit()
            .putBoolean(KEY_HIDDEN, false)
            .remove(KEY_HIDDEN_FOR)
            .commit()
        Log.i(TAG, "restored (dev=$dev, adb=$adb, wifiAdb=$wifiAdb)")
    }

    /** Manual switch: off if on, otherwise back on. */
    @Synchronized
    fun toggle(ctx: Context) {
        when {
            devOptionsOn(ctx) -> hide(ctx)
            isHidden(ctx) -> restore(ctx)
            else -> write(ctx, DEV, 1)
        }
    }

    private fun read(ctx: Context, key: String): Int =
        Settings.Global.getInt(ctx.contentResolver, key, 0)

    private fun write(ctx: Context, key: String, value: Int): Boolean = try {
        Settings.Global.putInt(ctx.contentResolver, key, value)
    } catch (e: SecurityException) {
        Log.e(TAG, "No WRITE_SECURE_SETTINGS permission writing $key=$value", e)
        false
    } catch (e: Exception) {
        Log.e(TAG, "Failed writing $key=$value", e)
        false
    }
}
