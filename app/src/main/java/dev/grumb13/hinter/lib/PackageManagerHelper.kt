package dev.grumb13.hinter.lib

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import dev.grumb13.hinter.model.AppItem

private const val GRANT_MIN_ARGS = 3
private const val ARGS_WITH_USER = 3
private const val ARGS_WITH_EXTRA = 4
private const val LAST_ARG = 3

/**
 * @author legendsayantan
 */
object PackageManagerHelper {
    fun grantPermissions(
        pkgName: String,
        perms: List<String>,
        packageManager: PackageManager
    ): String {
        val log = StringBuilder()
        val runtimePerms = ArrayList<String>()

        // Handle special/appops permissions independently so a runtime-permission binder failure
        // (e.g. API 30+ IPermissionManager changes) never blocks SYSTEM_ALERT_WINDOW.
        for (perm in perms) {
            when (perm) {
                Manifest.permission.SYSTEM_ALERT_WINDOW ->
                    log.append(grantViaAppOps(packageManager, pkgName, perm))
                else ->
                    runtimePerms.add(perm)
            }
        }

        if (runtimePerms.isEmpty()) {
            log.append("Success")
            return log.toString()
        }

        try {
            grantRuntimePermissions(pkgName, runtimePerms, log)
            log.append("Success")
        } catch (expected: Exception) {
            log.append("Runtime permission error: ${expected.stackTraceToString()}")
        }
        return log.toString()
    }

    @SuppressLint("PrivateApi")
    private fun grantRuntimePermissions(
        pkgName: String,
        runtimePerms: List<String>,
        log: StringBuilder
    ) {
        // 1) Resolve IPermissionManager on API 30+, falling back to IPackageManager on API 29.
        val smClass = Class.forName("android.os.ServiceManager")
        val getService = smClass.getMethod("getService", String::class.java)

        val (serviceObj, serviceLabel) = resolveRuntimePermissionService(getService, log)
            ?: error("Neither IPermissionManager nor IPackageManager found")

        // 2) Find grantRuntimePermission method on the resolved service.
        val allMethods = serviceObj.javaClass.methods.filter { it.name == "grantRuntimePermission" }
        if (allMethods.isEmpty()) {
            error("No grantRuntimePermission methods found on $serviceLabel")
        }
        val grant = allMethods.first { m ->
            val p = m.parameterTypes
            p.size >= GRANT_MIN_ARGS && p[0] == String::class.java && p[1] == String::class.java
        }.apply { isAccessible = true }
        log.append("Using $serviceLabel signature: ${grant.parameterTypes.joinToString { it.simpleName }}\n")

        // 3) Prepare userId/UserHandle
        val userHandleClz = Class.forName("android.os.UserHandle")
        val myUserId = userHandleClz.getMethod("myUserId").invoke(null) as Int
        val userHandle = try {
            userHandleClz.getMethod("of", Int::class.javaPrimitiveType)
                .invoke(null, myUserId)
                .also { log.append("Created UserHandle via of($myUserId)\n") }
        } catch (_: NoSuchMethodException) {
            userHandleClz.getMethod("getUserHandleForUid", Int::class.javaPrimitiveType)
                .invoke(null, android.os.Process.myUid())
                .also { log.append("Created UserHandle via getUserHandleForUid\n") }
        }

        // 4) Invoke for each runtime permission
        val params = grant.parameterTypes
        val method = GrantMethod(grant, params, serviceLabel)
        val target = GrantTarget(pkgName, myUserId, userHandle, userHandleClz)
        for (perm in runtimePerms) {
            try {
                val args: Array<Any> = grantArguments(method, target, perm)
                invokeGrant(grant, serviceObj, args)
                log.append("Granted $perm to $pkgName\n")
            } catch (expected: Exception) {
                log.append("Error granting $perm: ${expected.stackTraceToString()}\n")
            }
        }
    }

    /** The grantRuntimePermission method found on the service, its parameter types, and the service label. */
    private class GrantMethod(
        val grant: java.lang.reflect.Method, val params: Array<Class<*>>, val serviceLabel: String
    )

    /** Who the runtime permission is granted to, and the user handle pieces of the call. */
    private class GrantTarget(
        val pkgName: String, val myUserId: Int, val userHandle: Any, val userHandleClz: Class<*>
    )

    private fun grantArguments(
        method: GrantMethod,
        target: GrantTarget,
        perm: String
    ): Array<Any> {
        val args: Array<Any>? = when (method.params.size) {
            ARGS_WITH_USER -> grantUserArguments(method, target, perm)
            ARGS_WITH_EXTRA -> grantExtraArguments(method, target, perm)
            else -> null
        }
        return args ?: error(
            "Unexpected signature: ${method.grant.parameterTypes.contentToString()}"
        )
    }

    private fun grantUserArguments(
        method: GrantMethod, target: GrantTarget, perm: String
    ): Array<Any>? = when {
        // (String pkg, String perm, int userId) — API 29-33
        method.params[2] == Int::class.javaPrimitiveType -> arrayOf(target.pkgName, perm, target.myUserId)
        // (String pkg, String perm, UserHandle)
        method.params[2] == target.userHandleClz -> arrayOf(target.pkgName, perm, target.userHandle)
        else -> null
    }

    private fun grantExtraArguments(
        method: GrantMethod, target: GrantTarget, perm: String
    ): Array<Any>? = when {
        // (String pkg, String perm, String persistentDeviceId, int userId) — API 35+
        method.params[2] == String::class.java &&
            method.params[LAST_ARG] == Int::class.javaPrimitiveType ->
            arrayOf(target.pkgName, perm, PERSISTENT_DEVICE_ID_DEFAULT, target.myUserId)
        // (String pkg, String perm, int deviceId, int userId) — API 34 IPermissionManager
        method.params[2] == Int::class.javaPrimitiveType &&
            method.params[LAST_ARG] == Int::class.javaPrimitiveType ->
            grantDeviceArguments(method.serviceLabel, target.pkgName, perm, target.myUserId)
        // (String pkg, String perm, UserHandle, boolean)
        method.params[2] == target.userHandleClz &&
            method.params[LAST_ARG] == Boolean::class.javaPrimitiveType ->
            arrayOf(target.pkgName, perm, target.userHandle, true)
        else -> null
    }

    private fun grantDeviceArguments(serviceLabel: String, pkgName: String, perm: String, myUserId: Int): Array<Any> =
        if (serviceLabel == "IPermissionManager") {
            arrayOf(pkgName, perm, 0, myUserId)
        } else {
            arrayOf(pkgName, perm, myUserId, 0x1)
        }

    private fun invokeGrant(grant: java.lang.reflect.Method, serviceObj: Any, args: Array<Any>) {
        Reflect.call(grant, serviceObj, args)
    }

    private const val PERSISTENT_DEVICE_ID_DEFAULT = "default:0"

    @SuppressLint("PrivateApi")
    private fun resolveRuntimePermissionService(
        getService: java.lang.reflect.Method,
        log: StringBuilder
    ): Pair<Any, String>? =
        permissionManagerLookup(getService, log) ?: packageManagerLookup(getService, log)

    @SuppressLint("PrivateApi")
    private fun permissionManagerLookup(
        getService: java.lang.reflect.Method,
        log: StringBuilder
    ): Pair<Any, String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            val permBinder = getService.invoke(null, "permissionmgr") as? IBinder
            val svc = permBinder?.let { binder ->
                val stub = Class.forName("android.permission.IPermissionManager\$Stub")
                val asInterface = stub.getMethod("asInterface", IBinder::class.java)
                asInterface.invoke(null, binder)
            }
            if (svc == null) {
                null
            } else {
                log.append("Obtained IPermissionManager interface\n")
                svc to "IPermissionManager"
            }
        } catch (expected: Exception) {
            log.append(
                "IPermissionManager lookup failed (${expected.javaClass.simpleName}: ${expected.message}); " +
                    "falling back to " +
                    "IPackageManager\n"
            )
            null
        }
    }

    @SuppressLint("PrivateApi")
    private fun packageManagerLookup(
        getService: java.lang.reflect.Method,
        log: StringBuilder
    ): Pair<Any, String>? = try {
        val binder = getService.invoke(null, "package") as? IBinder
        val ipm = binder?.let {
            val stub = Class.forName("android.content.pm.IPackageManager\$Stub")
            val asInterface = stub.getMethod("asInterface", IBinder::class.java)
            asInterface.invoke(null, it)
        }
        if (ipm == null) {
            null
        } else {
            log.append("Obtained IPackageManager interface\n")
            ipm to "IPackageManager"
        }
    } catch (expected: Exception) {
        log.append("IPackageManager lookup failed (${expected.javaClass.simpleName}: ${expected.message})\n")
        null
    }

    @SuppressLint("BlockedPrivateApi", "DiscouragedPrivateApi")
    fun grantViaAppOps(packageManager: PackageManager, pkgName: String, perm: String): String {
        val log = StringBuilder()
        try {
            log.append("Handling $perm via AppOpsManager service\n")

            val aoClz = Class.forName("android.app.AppOpsManager")
            val getAos = aoClz.getDeclaredMethod("getService").apply { isAccessible = true }
            val aos = getAos.invoke(null)!!

            val permToOp = aoClz.getDeclaredMethod("permissionToOpCode", String::class.java)
            val opCode = permToOp.invoke(null, perm) as Int
            log.append("-> OP code for $perm: $opCode\n")

            val modeField = aoClz.getDeclaredField("MODE_ALLOWED").apply { isAccessible = true }
            val modeAllowed = modeField.getInt(null)

            val setMode = aos.javaClass.getDeclaredMethod(
                "setMode",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
            log.append("-> setMode signature ok\n")

            val uid = packageManager.getPackageInfo(pkgName, 0).applicationInfo?.uid
            if (uid == null) {
                log.append("Error: applicationInfo/uid missing for $pkgName\n")
                return log.toString()
            }

            setMode.invoke(aos, opCode, uid, pkgName, modeAllowed)
            log.append("✔️ Allowed $perm\n")
        } catch (expected: Exception) {
            log.append("Error: ${expected.stackTraceToString()}\n")
        }
        return log.toString()
    }

    fun getLaunchableApps(pm: PackageManager): List<AppItem> {
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfoList = pm.queryIntentActivities(intent, 0)
        return resolveInfoList.map { info ->
            val label = info.loadLabel(pm).toString()
            val pkgName = info.activityInfo.packageName
            val icon = info.activityInfo.loadIcon(pm)
            AppItem(
                image = icon,
                appName = label,
                packageName = pkgName
            )
        }
    }
}
