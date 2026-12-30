package moe.chenxy.huaweipods.config

import android.content.SharedPreferences
import io.github.libxposed.service.XposedService
import moe.chenxy.huaweipods.pods.HuaweiDeviceRoute
import moe.chenxy.huaweipods.pods.detectKnownHuaweiDeviceRoute
import moe.chenxy.huaweipods.pods.isHuaweiDeviceRouteEnabled

object DeviceRoutePrefs {
    private const val PREF_KEY_PREFIX = "device_route_v1_"
    private const val AUTOMATIC_ROUTE = "automatic"
    private val bluetoothAddressPattern = Regex("^(?:[0-9A-F]{2}:){5}[0-9A-F]{2}$")
    private val bindingLock = Any()

    fun find(prefs: SharedPreferences, address: String?): HuaweiDeviceRoute? {
        val key = bindingKey(address) ?: return null
        return prefs.getString(key, null)
            ?.let(::routeFromStorage)
            ?.takeIf(::isHuaweiDeviceRouteEnabled)
    }

    fun resolve(
        prefs: SharedPreferences?,
        address: String?,
        deviceName: String?,
    ): HuaweiDeviceRoute {
        val boundRoute = prefs?.let { find(it, address) }
        return resolveBoundOrNamedRoute(boundRoute, deviceName)
    }

    fun isAutomatic(prefs: SharedPreferences, address: String?): Boolean {
        val key = bindingKey(address) ?: return false
        return prefs.getString(key, null) == AUTOMATIC_ROUTE
    }

    fun restoreAutomatic(
        prefs: SharedPreferences,
        service: XposedService?,
        address: String,
    ): Boolean = synchronized(bindingLock) {
        if (!restoreAutomatic(prefs, address)) return@synchronized false
        runCatching {
            service?.getRemotePreferences(ConfigManager.PREFS_NAME)
                ?.let { restoreAutomatic(it, address) }
        }
        true
    }

    internal fun restoreAutomatic(prefs: SharedPreferences, address: String): Boolean {
        val key = bindingKey(address) ?: return false
        // 保留复原标记，避免下次同步时远程旧绑定重新覆盖本地。
        return synchronized(bindingLock) {
            runCatching { prefs.edit().putString(key, AUTOMATIC_ROUTE).commit() }
                .getOrDefault(false)
        }
    }

    fun bind(
        prefs: SharedPreferences,
        service: XposedService?,
        address: String,
        route: HuaweiDeviceRoute,
    ) {
        synchronized(bindingLock) {
            bindLocked(prefs, address, route)
            runCatching {
                service
                    ?.getRemotePreferences(ConfigManager.PREFS_NAME)
                    ?.let { bindLocked(it, address, route) }
            }
        }
    }

    fun bind(
        prefs: SharedPreferences,
        address: String,
        route: HuaweiDeviceRoute,
    ): Boolean = synchronized(bindingLock) {
        bindLocked(prefs, address, route)
    }

    /**
     * 自动识别只允许填补空绑定或确认同一路由，绝不覆盖用户已经手选的不同路由。
     * 本地与远程写入和手动 bind 共用一把进程锁，封住 watchdog 后迟到 Binder 的竞态。
     */
    fun bindIfAbsent(
        prefs: SharedPreferences,
        service: XposedService?,
        address: String,
        route: HuaweiDeviceRoute,
    ): Boolean = synchronized(bindingLock) {
        if (!bindIfAbsentLocked(prefs, address, route)) return@synchronized false
        runCatching {
            service
                ?.getRemotePreferences(ConfigManager.PREFS_NAME)
                ?.let { bindIfAbsentLocked(it, address, route) }
        }
        true
    }

    internal fun bindIfAbsent(
        prefs: SharedPreferences,
        address: String,
        route: HuaweiDeviceRoute,
    ): Boolean = synchronized(bindingLock) {
        bindIfAbsentLocked(prefs, address, route)
    }

    private fun bindLocked(
        prefs: SharedPreferences,
        address: String,
        route: HuaweiDeviceRoute,
    ): Boolean {
        val key = bindingKey(address) ?: return false
        if (!isHuaweiDeviceRouteEnabled(route)) return false
        // 注入进程拿到的 LSPosed RemotePreferences 可能是只读实现。
        // 绑定应由模块 App 主动完成，任何误用都不能让系统宿主进程崩溃。
        return runCatching {
            prefs.edit()
                .putString(key, route.storageId())
                .commit()
        }.getOrDefault(false)
    }

    private fun bindIfAbsentLocked(
        prefs: SharedPreferences,
        address: String,
        route: HuaweiDeviceRoute,
    ): Boolean {
        val key = bindingKey(address) ?: return false
        if (!isHuaweiDeviceRouteEnabled(route)) return false
        // 用户复原后，迟到的自动探测不得重新写回旧映射；手动选择仍可覆盖。
        if (isAutomatic(prefs, address)) return false
        val existingRoute = prefs.getString(key, null)?.let(::routeFromStorage)
        if (existingRoute != null) return existingRoute == route
        return bindLocked(prefs, address, route)
    }

    fun syncWithRemote(
        prefs: SharedPreferences,
        service: XposedService?,
    ) {
        synchronized(bindingLock) {
            // RemotePreferences 在注入进程中可能是只读代理；同步失败不能影响宿主。
            val remotePrefs = runCatching {
                service?.getRemotePreferences(ConfigManager.PREFS_NAME)
            }.getOrNull() ?: return@synchronized
            syncBindings(prefs, remotePrefs)
        }
    }

    internal fun syncBindings(prefs: SharedPreferences, remotePrefs: SharedPreferences) {
        synchronized(bindingLock) {
            val localBindings = runCatching { validBindings(prefs) }.getOrDefault(emptyMap())
            val remoteBindings = runCatching { validBindings(remotePrefs) }.getOrDefault(emptyMap())

            if (localBindings.isNotEmpty()) {
                runCatching {
                    val remoteEditor = remotePrefs.edit()
                    localBindings.forEach(remoteEditor::putString)
                    remoteEditor.commit()
                }
            }
            val missingLocalBindings = remoteBindings.filterKeys { it !in localBindings }
            if (missingLocalBindings.isNotEmpty()) {
                runCatching {
                    val localEditor = prefs.edit()
                    missingLocalBindings.forEach(localEditor::putString)
                    localEditor.commit()
                }
            }
        }
    }

    fun isBindingKey(key: String?): Boolean {
        return key?.startsWith(PREF_KEY_PREFIX) == true
    }

    internal fun bindingKey(address: String?): String? {
        val normalized = normalizeAddress(address) ?: return null
        return PREF_KEY_PREFIX + normalized.replace(":", "")
    }

    private fun normalizeAddress(address: String?): String? {
        val normalized = address?.trim()?.uppercase() ?: return null
        return normalized.takeIf(bluetoothAddressPattern::matches)
    }

    private fun HuaweiDeviceRoute.storageId(): String = when (this) {
        HuaweiDeviceRoute.HUAWEI_FREEBUDS3 -> "freebuds3"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS4 -> "freebuds4"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS4E -> "freebuds4e"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS5 -> "freebuds5"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS5I -> "freebuds5i"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS_SE4_ANC -> "freebuds_se4_anc"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS6I -> "freebuds6i"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS6 -> "freebuds6"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO2 -> "freebuds_pro2"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO3 -> "freebuds_pro3"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO4 -> "freebuds_pro4"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO5 -> "freebuds_pro5"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS7I -> "freebuds7i"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS7 -> "freebuds7"
        HuaweiDeviceRoute.HUAWEI_FREECLIP -> "freeclip"
        HuaweiDeviceRoute.HUAWEI_FREECLIP2 -> "freeclip2"
        HuaweiDeviceRoute.HUAWEI_FREEARC -> "freearc"
        HuaweiDeviceRoute.HUAWEI_FREEBUDS_NEO -> "freebuds_neo"
        HuaweiDeviceRoute.HUAWEI_EYEWEAR -> "eyewear"
        HuaweiDeviceRoute.HUAWEI_EYEWEAR2 -> "eyewear2"
        HuaweiDeviceRoute.UNSUPPORTED -> "unsupported"
    }

    private fun routeFromStorage(value: String): HuaweiDeviceRoute? = when (value) {
        "freebuds3" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS3
        "freebuds4" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS4
        "freebuds4e" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS4E
        "freebuds5" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS5
        "freebuds5i" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS5I
        "freebuds_se4_anc" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS_SE4_ANC
        "freebuds6i" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS6I
        "freebuds6" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS6
        "freebuds_pro2" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO2
        "freebuds_pro3" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO3
        "freebuds_pro4" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO4
        "freebuds_pro5" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO5
        "freebuds7i" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS7I
        "freebuds7" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS7
        "freeclip" -> HuaweiDeviceRoute.HUAWEI_FREECLIP
        "freeclip2" -> HuaweiDeviceRoute.HUAWEI_FREECLIP2
        "freearc" -> HuaweiDeviceRoute.HUAWEI_FREEARC
        "freebuds_neo" -> HuaweiDeviceRoute.HUAWEI_FREEBUDS_NEO
        "eyewear" -> HuaweiDeviceRoute.HUAWEI_EYEWEAR
        "eyewear2" -> HuaweiDeviceRoute.HUAWEI_EYEWEAR2
        else -> null
    }

    private fun validBindings(prefs: SharedPreferences): Map<String, String> {
        return prefs.all.mapNotNull { (key, value) ->
            if (!isBindingKey(key)) return@mapNotNull null
            if (value == AUTOMATIC_ROUTE) return@mapNotNull key to AUTOMATIC_ROUTE
            val route = (value as? String)
                ?.let(::routeFromStorage)
                ?.takeIf(::isHuaweiDeviceRouteEnabled)
                ?: return@mapNotNull null
            key to route.storageId()
        }.toMap()
    }
}

internal fun resolveBoundOrNamedRoute(
    boundRoute: HuaweiDeviceRoute?,
    deviceName: String?,
): HuaweiDeviceRoute {
    val enabledBoundRoute = boundRoute?.takeIf(::isHuaweiDeviceRouteEnabled)
    val knownNamedRoute = detectKnownHuaweiDeviceRoute(deviceName)
    if (
        enabledBoundRoute != null &&
        knownNamedRoute.isHuaweiRoute() &&
        knownNamedRoute != enabledBoundRoute
    ) {
        return HuaweiDeviceRoute.UNSUPPORTED
    }
    val enabledNamedRoute = knownNamedRoute
        .takeIf(::isHuaweiDeviceRouteEnabled)
        ?: HuaweiDeviceRoute.UNSUPPORTED
    return enabledBoundRoute ?: enabledNamedRoute
}

private fun HuaweiDeviceRoute.isHuaweiRoute(): Boolean {
    return this != HuaweiDeviceRoute.UNSUPPORTED
}
