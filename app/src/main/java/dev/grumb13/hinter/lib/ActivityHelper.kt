package dev.grumb13.hinter.lib

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.HardwareBuffer
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.util.Log
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

private const val TWO_INTS_BYTES = 8
private const val START_ACTIVITY_ARGS = 10
private const val START_ACTIVITY_ARGS_FEATURE = 11
private const val MOVE_TO_FRONT_ARGS = 5
private const val TASK_ANIMATION_ARGS = 6
private const val REFUSAL_CHARS = 120
private const val MAX_TASKS = 100
private const val ON_TOP_WAIT_MS = 300
private const val ON_TOP_POLL_MS = 20L
private const val ERROR_CHARS = 160
private const val SNAPSHOT_ERROR_CHARS = 200
private const val SNAPSHOT_LOG_CHARS = 300
private const val TASK_POLL_MS = 8L
private const val MOVE_ROOT_TASK_ARGS = 3
private const val READ_BUFFER_BYTES = 1024
private const val READER_JOIN_MS = 1000L
private const val WINDOWS_TEXT_CHARS = 1500
private const val MAX_RECENT_TASKS = 100


/** Pure shape of the hidden ITaskStackListener callbacks used by Beta3/Beta4, kept testable off-device. */
internal object OrientationEventFilter {
    const val REQUESTED_CALLBACK = "onActivityRequestedOrientationChanged"
    const val STACK_CHANGED_CALLBACK = "onTaskStackChanged"

    /** (taskId, requestedOrientation) when [methodName]/[args] is the orientation callback. */
    fun requested(methodName: String, args: Array<Any?>?): Pair<Int, Int>? {
        if (methodName != REQUESTED_CALLBACK || args == null || args.size != 2) return null
        val taskId = args[0] as? Int
        val orientation = args[1] as? Int
        return if (taskId == null || orientation == null) null else taskId to orientation
    }

    /** True when [methodName]/[args] is the zero-argument stack-changed callback. */
    fun stackChanged(methodName: String, args: Array<Any?>?): Boolean =
        methodName == STACK_CHANGED_CALLBACK && (args == null || args.isEmpty())

    /** Display of [taskId] when that task belongs to a watched display; otherwise null. */
    fun targetDisplay(taskId: Int, tasks: List<Pair<Int, Int>>, watched: Set<Int>): Int? {
        val displayId = tasks.firstOrNull { it.first == taskId }?.second ?: return null
        return if (displayId in watched) displayId else null
    }
}


/**
 * @author legendsayantan
 */
class ActivityHelper {
    /** Outcome of [moveToMainScreenBehind]: [done] = nothing left to do but release the display. */
    class MoveBehind(val done: Boolean, val log: String)

    /** Outcome of [moveToMainScreenInFront]: [done] = only a launcher is left on the display, so it can go. */
    class MoveFront(val done: Boolean, val log: String)

    /** Outcome of [setDestroyOnRelease]: [safe] = releasing the display now closes nothing. */
    class ReleaseMode(val safe: Boolean, val log: String)

    /** Outcome of [moveRunningTaskToDisplay]: [done] = the app is on top of the display, nothing left to do. */
    class MoveIn(val done: Boolean, val log: String)

    /**
     * Outcome of [snapshotOfFront]: the app's picture ([buffer], null when none)
     * and what happened; [colorSpaceId] is ColorSpace.id (-1 unknown), [rotation]
     * the screen rotation it was taken in (-1 unknown).
     */
    class Snapshot(val buffer: HardwareBuffer?, val log: String, val colorSpaceId: Int = -1, val rotation: Int = -1)

    /**
     * Wraps the hidden android.app.ITaskStackListener interface through a dynamic
     * Proxy loaded from the device's own framework class, so binder transaction
     * codes always match the running Android build. Only the orientation request
     * callback is forwarded; every other callback is a no-op. Registration is
     * all-or-nothing: any missing class/method or refused call leaves it stopped.
     */
    class TaskOrientationWatcher {
        private var service: Any? = null
        private var listener: Any? = null
        private var unregister: Method? = null

        // No public callback for another app's orientation requests. Registration can fail closed.
        @SuppressLint("PrivateApi")
        private fun taskListenerInterface(): Class<*> = Class.forName("android.app.ITaskStackListener")

        @Synchronized
        fun start(onChange: (taskId: Int, orientation: Int) -> Unit, onStackChanged: () -> Unit = {}): Boolean {
            if (listener != null) return true
            return try {
                installListener(onChange, onStackChanged)
            } catch (expected: Throwable) {
                Log.w(
                    "HinterOrientation",
                    "task stack listener unavailable: ${expected.javaClass.simpleName}: ${expected.message}"
                )
                service = null
                listener = null
                unregister = null
                false
            }
        }

        private class PreparedListener(
            val iface: Class<*>, val atm: Any, val register: Method, val unreg: Method,
            val endpoint: android.os.Binder, val handler: InvocationHandler
        )

        private fun installListener(
            onChange: (taskId: Int, orientation: Int) -> Unit, onStackChanged: () -> Unit
        ): Boolean {
            val prepared = prepareListener(onChange, onStackChanged) ?: return false
            val proxy = Proxy.newProxyInstance(
                prepared.iface.classLoader ?: TaskOrientationWatcher::class.java.classLoader,
                arrayOf(prepared.iface),
                prepared.handler
            )
            prepared.register.invoke(prepared.atm, proxy)
            service = prepared.atm
            listener = proxy
            unregister = prepared.unreg
            return true
        }

        private fun prepareListener(
            onChange: (taskId: Int, orientation: Int) -> Unit, onStackChanged: () -> Unit
        ): PreparedListener? {
            val iface = taskListenerInterface()
            val atm = activityTaskManager()
            val register = atm.javaClass.methods.firstOrNull { m ->
                m.name == "registerTaskStackListener" && m.parameterTypes.size == 1 &&
                    m.parameterTypes[0].isAssignableFrom(iface)
            }
            val unreg = if (register == null) null else atm.javaClass.methods.firstOrNull { m ->
                m.name == "unregisterTaskStackListener" && m.parameterTypes.size == 1 &&
                    m.parameterTypes[0].isAssignableFrom(iface)
            }
            val codes = if (register == null || unreg == null) null else callbackCodes(iface)
            if (codes == null) return null
            val (orientCodes, stackCodes) = codes
            val endpoint = createListenerEndpoint(iface, orientCodes, stackCodes, onChange, onStackChanged)
            val handler = createListenerHandler(endpoint, onChange, onStackChanged)
            return PreparedListener(iface, atm, register!!, unreg!!, endpoint, handler)
        }

        private fun createListenerEndpoint(
            iface: Class<*>, orientCodes: Set<Int>, stackCodes: Set<Int>,
            onChange: (taskId: Int, orientation: Int) -> Unit, onStackChanged: () -> Unit
        ): android.os.Binder = object : android.os.Binder() {
            init { attachInterface(null, iface.name) }
            override fun onTransact(
                code: Int, data: android.os.Parcel, reply: android.os.Parcel?, flags: Int
            ): Boolean = when {
                code in stackCodes -> {
                    data.enforceInterface(iface.name)
                    try {
                        onStackChanged()
                    } catch (_: Throwable) {
                    }
                    true
                }
                code !in orientCodes -> super.onTransact(code, data, reply, flags)
                else -> {
                    data.enforceInterface(iface.name)
                    if (data.dataAvail() == TWO_INTS_BYTES) onChange(data.readInt(), data.readInt())
                    true
                }
            }
        }

        private fun createListenerHandler(
            endpoint: android.os.Binder,
            onChange: (taskId: Int, orientation: Int) -> Unit, onStackChanged: () -> Unit
        ): InvocationHandler = InvocationHandler { proxy, method, args ->
            if (method.name == "asBinder") {
                endpoint
            } else if (method.name == "toString") {
                "HinterTaskOrientationWatcher"
            } else if (method.name == "hashCode") {
                System.identityHashCode(proxy)
            } else if (method.name == "equals") {
                proxy === args?.firstOrNull()
            } else {
                if (OrientationEventFilter.stackChanged(method.name, args)) {
                    try {
                        onStackChanged()
                    } catch (_: Throwable) {
                    }
                } else {
                    OrientationEventFilter.requested(method.name, args)?.let { (taskId, orientation) ->
                        try {
                            onChange(taskId, orientation)
                        } catch (_: Throwable) {
                            // Never let the app's side break the binder callback.
                        }
                    }
                }
                defaultReturn(method.returnType)
            }
        }

        private fun callbackCodes(iface: Class<*>): Pair<Set<Int>, Set<Int>>? {
            // A Java proxy alone returns no Binder to system_server. Resolve the
            // one-way callbacks from this device's generated AIDL stub.
            val stub = Class.forName(iface.name + "\$Stub")
            val orientCodes = listOf(OrientationEventFilter.REQUESTED_CALLBACK, "onTaskRequestedOrientationChanged")
                .mapNotNull { name -> runCatching {
                    iface.getMethod(name, Integer.TYPE, Integer.TYPE)
                    stub.getDeclaredField("TRANSACTION_$name").apply { isAccessible = true }.getInt(null)
                }.getOrNull() }.toSet()
            val stackCodes = listOf(OrientationEventFilter.STACK_CHANGED_CALLBACK)
                .mapNotNull { name -> runCatching {
                    iface.getMethod(name)
                    stub.getDeclaredField("TRANSACTION_$name").apply { isAccessible = true }.getInt(null)
                }.getOrNull() }.toSet()
            return if (orientCodes.isEmpty() && stackCodes.isEmpty()) null else orientCodes to stackCodes
        }

        @Synchronized
        fun stop() {
            val l = listener
            val s = service
            val u = unregister
            listener = null
            service = null
            unregister = null
            if (l != null && s != null && u != null) {
                try {
                    u.invoke(s, l)
                } catch (_: Throwable) {
                }
            }
        }

        @Synchronized
        fun isStarted(): Boolean = listener != null

        private fun defaultReturn(type: Class<*>): Any? = when (type) {
            java.lang.Void.TYPE -> null
            java.lang.Boolean.TYPE -> false
            java.lang.Byte.TYPE -> 0.toByte()
            java.lang.Short.TYPE -> 0.toShort()
            java.lang.Integer.TYPE -> 0
            java.lang.Long.TYPE -> 0L
            java.lang.Float.TYPE -> 0f
            java.lang.Double.TYPE -> 0.0
            java.lang.Character.TYPE -> '\u0000'
            else -> null
        }
    }

    companion object {
        var SHELL_PACKAGE: String = "com.android.shell"

        /** Start of RootService.moveToMainScreenInFront's answer when it released the display. */
        const val FRONT_DONE = "DONE "

        /**
         * Start of its answer when the display was KEPT because releasing it
         * would have closed what is still on it: the caller must not release it.
         */
        const val FRONT_KEEP = "KEEP "

        fun getLauncherActivityComponentName(
            context: Context,
            packageName: String
        ): ComponentName? {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN, null)
            intent.addCategory(Intent.CATEGORY_LAUNCHER)
            intent.setPackage(packageName)
            val resolveInfos = pm.queryIntentActivities(intent, 0)
            if (resolveInfos.isNotEmpty()) {
                val info = resolveInfos[0].activityInfo
                return ComponentName(info.packageName, info.name)
            }
            return null
        }

        internal fun launchOptions(displayId: Int, options: Bundle?): Bundle =
            options ?: ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()

        /**
         * Launches [component] on [displayId]. [options]: ready ActivityOptions
         * (they must name the display themselves), else a plain launch there.
         */
        fun launchActivityOnDisplayID(
            component: ComponentName, displayId: Int, extraFlags: Int = 0, options: Bundle? = null
        ): String {
            val token = android.os.Binder.clearCallingIdentity()
            try {
                val intent = Intent()
                intent.setComponent(component)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or extraFlags)

                val optsBundle = launchOptions(displayId, options)
                val iam = activityManager()

                // Match startActivityAsUser to the device's framework interface.
                val iamClass = activityManagerInterface()
                val targetMethod = iamClass.getMethods().firstOrNull(::isStartActivityMethod)
                    ?: throw NoSuchMethodException("startActivityAsUser with expected signature not found")

                // Prepare common args
                val invokeArgs = launchActivityArgs(targetMethod, intent, optsBundle)

                // Negative ActivityManager.START_* codes indicate failure.
                val result = invokeStartActivity(targetMethod, iam, invokeArgs)
                return if (result is Int && result < 0) {
                    "Error: startActivityAsUser failed on display $displayId (code=$result)"
                } else {
                    "Launched on display $displayId"
                }
            } catch (expected: Exception) {
                return expected.stackTraceToString()
            } finally {
                android.os.Binder.restoreCallingIdentity(token)
            }
        }

        private fun isStartActivityMethod(m: Method): Boolean {
            if (m.name != "startActivityAsUser") return false
            val p = m.getParameterTypes().size
            // look for either 10- or 11-arg variant
            return p == START_ACTIVITY_ARGS || p == START_ACTIVITY_ARGS_FEATURE
        }

        private fun launchActivityArgs(targetMethod: Method, intent: Intent, optsBundle: Bundle?): Array<Any?> {
            if (targetMethod.getParameterTypes().size == START_ACTIVITY_ARGS_FEATURE) {
                // signature with userId at end
                val uhClass = Class.forName("android.os.UserHandle")
                val userCurrent = uhClass.getField("USER_CURRENT").getInt(null)
                return arrayOf<Any?>(
                    null,  // caller token
                    SHELL_PACKAGE,  // callingPackage
                    intent,  // intent
                    null,  // resolvedType
                    null,  // resultTo
                    null,  // resultWho
                    0,  // requestCode
                    0,  // startFlags (ActivityManager.START_FLAG_*, not Intent flags)
                    null,  // profilerInfo
                    optsBundle,  // options
                    userCurrent // userId
                )
            }
            // 10-arg signature without userId
            return arrayOf<Any?>(
                null,
                SHELL_PACKAGE,
                intent,
                null,
                null,
                null,
                0,
                0,  // startFlags (ActivityManager.START_FLAG_*, not Intent flags)
                null,
                optsBundle
            )
        }

        private fun invokeStartActivity(targetMethod: Method, iam: Any, args: Array<Any?>): Any? =
            Reflect.call(targetMethod, iam, args)

        /**
         * Sends [pkg]'s task(s) to the back of the main display: hidden behind
         * whatever is in front, still running, visible in the app list.
         *
         * If the device lacks the old moveTaskToBack(int) method for other
         * apps' tasks, use the task switch fallback instead:
         * the task that should be in front - [frontTaskId], recorded before
         * [pkg] landed on the main screen, else the newest other task there -
         * is brought back to the front with IActivityTaskManager.moveTaskToFront
         * (REORDER_TASKS, which the shell holds), which leaves [pkg] right
         * behind it. Last resort: the home screen. Reports which path ran.
         */
        fun movePackageTaskToBack(context: Context, pkg: String?, frontTaskId: Int? = null): String {
            val lookup = lookupTaskIds(context, pkg)
            return when {
                lookup.error != null -> lookup.error
                else -> {
                    val mine = lookup.ids.orEmpty()
                    // 1) IActivityManager.moveTaskToBack(taskId) - legacy, removed on newer builds.
                    val legacy = moveTaskToBackLegacy(mine)
                    if (legacy != null) legacy else {
                        // 2) Bring the task that belongs in front back to the front.
                        val front = frontTaskId?.takeIf { it !in mine } ?: frontTaskOnMainScreen(context, pkg)
                        if (front != null) bringFrontToMain(context, front)
                        else "no other task on the main screen; ${goHome(context)}"
                    }
                }
            }
        }

        private class TaskIds(val ids: List<Int>?, val error: String?)

        private fun lookupTaskIds(context: Context, pkg: String?): TaskIds {
            if (pkg == null) return TaskIds(null, "no package")
            return try {
                val ids = tasksOf(context, pkg).map { it.taskId }
                if (ids.isEmpty()) TaskIds(null, "no running task found for $pkg")
                else TaskIds(ids, null)
            } catch (expected: Exception) {
                TaskIds(null, "task lookup failed for $pkg: ${expected.javaClass.simpleName}")
            }
        }

        private fun moveTaskToBackLegacy(mine: List<Int>): String? = try {
            val m = activityManagerInterface().methods.firstOrNull {
                it.name == "moveTaskToBack" && it.parameterTypes.singleOrNull() == Int::class.javaPrimitiveType &&
                    it.returnType == Boolean::class.javaPrimitiveType
            }
            if (m == null) {
                null
            } else {
                val iam = activityManager()
                var any = false
                for (id in mine) if (m.invoke(iam, id) as Boolean) any = true
                if (any) "moveTaskToBack(${mine.joinToString()}) -> true" else null
            }
        } catch (_: Throwable) {
            null
        }

        private fun bringFrontToMain(context: Context, front: Int): String {
            // The switch back normally plays Android's app-switch animation and
            // can show a starting window (splash or old snapshot) of the task
            // coming back: the grey blink. Ask for neither; if Android refuses,
            // step down to no animation only, then to a plain switch.
            val r = try {
                val atm = activityTaskManager()
                val m = atm.javaClass.methods.firstOrNull {
                    it.name == "moveTaskToFront" && it.parameterTypes.size == MOVE_TO_FRONT_ARGS
                }
                if (m == null) "err no moveTaskToFront on this Android build"
                else switchToFront(atm, m, front, quietSwitchOptions(context))
            } catch (expected: Throwable) {
                "err ${expected.javaClass.simpleName}: ${expected.message}"
            }
            return if (r.startsWith("ok")) "task $front brought back in front of it, ${r.removePrefix("ok, ")}"
            else "moving task $front to the front failed ($r); ${goHome(context)}"
        }

        /**
         * ActivityOptions for a task switch without animation, or null. The
         * hidden makeCustomTaskAnimation is needed for switches between tasks:
         * Android ignores plain custom animations there (only the "override
         * task transition" variant applies). Resource 0 = no animation: Shell's
         * DefaultTransitionHandler then loads no animation for the task and the
         * change is applied at once. [launchDisplayId]: also name the display.
         */
        private fun noAnimationOptions(
            context: Context, noStartingWindow: Boolean = false, launchDisplayId: Int? = null
        ): android.os.Bundle? = try {
            val m = android.app.ActivityOptions::class.java.methods.firstOrNull {
                it.name == "makeCustomTaskAnimation" && it.parameterTypes.size == TASK_ANIMATION_ARGS
            }
            val opts = if (m != null) m.invoke(null, context, 0, 0, null, null, null) as android.app.ActivityOptions
            else android.app.ActivityOptions.makeCustomAnimation(context, 0, 0)
            if (launchDisplayId != null) opts.setLaunchDisplayId(launchDisplayId)
            if (noStartingWindow) {
                // Hidden ActivityOptions.setDisableStartingWindow: no splash or
                // snapshot of the task while it redraws (needs
                // START_TASKS_FROM_RECENTS, which the shell holds).
                val sw = android.app.ActivityOptions::class.java.methods.firstOrNull {
                    it.name == "setDisableStartingWindow" && it.parameterTypes.size == 1
                } ?: throw NoSuchMethodException("setDisableStartingWindow")
                sw.invoke(opts, true)
            }
            opts.toBundle()
        } catch (_: Throwable) {
            null
        }

        /**
         * Options for switching a task to the front, quietest first: no
         * animation and no starting window, then no animation only, then a plain
         * switch. Built before a move, so nothing slow sits between the calls.
         */
        private fun quietSwitchOptions(context: Context): List<Pair<String, android.os.Bundle?>> {
            val out = ArrayList<Pair<String, android.os.Bundle?>>()
            noAnimationOptions(context, noStartingWindow = true)?.let {
                out += "no animation, no starting window" to it
            }
            noAnimationOptions(context)?.let { out += "no animation" to it }
            out += "animated" to null
            return out
        }

        /**
         * IActivityTaskManager.moveTaskToFront([taskId]) as the shell with the
         * quietest [options] Android accepts. Returns "ok, <how>" (with what was
         * refused on the way) or "err <why>".
         */
        private fun switchToFront(
            atm: Any, toFront: Method, taskId: Int, options: List<Pair<String, android.os.Bundle?>>
        ): String {
            val refused = ArrayList<String>()
            for ((how, opts) in options) {
                try {
                    toFront.invoke(atm, null, SHELL_PACKAGE, taskId, 0, opts)
                    return if (refused.isEmpty()) "ok, $how" else "ok, $how (refused: ${refused.joinToString("; ")})"
                } catch (expected: Throwable) {
                    val c = (expected as? InvocationTargetException)?.targetException ?: expected
                    refused += "$how: ${c.javaClass.simpleName}: ${c.message}".take(REFUSAL_CHARS)
                }
            }
            return "err ${refused.joinToString("; ")}"
        }

        /**
         * The task in front of the main screen (display 0), ignoring [exceptPkg]:
         * the first visible one, else the most recent one. Null when there is none.
         */
        fun frontTaskOnMainScreen(context: Context, exceptPkg: String?): Int? {
            val onMain = try {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getRunningTasks(MAX_TASKS)
                    .filter { displayOf(it) == Display.DEFAULT_DISPLAY }
                    .filter {
                        it.baseActivity?.packageName != exceptPkg && it.baseIntent.component?.packageName != exceptPkg
                    }
            } catch (_: Exception) {
                return null
            }
            return (onMain.firstOrNull { boolField(it, "isVisible") == true } ?: onMain.firstOrNull())?.taskId
        }

        /** Starts the home screen on the main display (what the Home button does). */
        private fun goHome(context: Context): String {
            val home = try {
                context.packageManager.resolveActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
                )?.activityInfo?.let { ComponentName(it.packageName, it.name) }
            } catch (_: Exception) {
                null
            } ?: return "home screen not found"
            val r = launchActivityOnDisplayID(home, Display.DEFAULT_DISPLAY)
            return if (r.startsWith("Launched")) "went to the home screen" else "going home failed: " +
                "${r.lineSequence().firstOrNull()}"
        }

        // Context services expose SDK wrappers, not the shell's Binder interfaces. Never cache a proxy.
        @SuppressLint("PrivateApi")
        private fun serviceBinder(name: String): IBinder =
            Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
                .invoke(null, name) as? IBinder ?: error("System service unavailable: $name")

        // Match shell startActivityAsUser and optional legacy task methods against the device API.
        @SuppressLint("PrivateApi")
        private fun activityManagerInterface(): Class<*> = Class.forName("android.app.IActivityManager")

        // Starting another app as the shell user requires the framework's activity service.
        @SuppressLint("PrivateApi")
        private fun activityManager(): Any =
            Class.forName("android.app.IActivityManager\$Stub")
                .getMethod("asInterface", IBinder::class.java)
                .invoke(null, serviceBinder("activity"))!!

        // Public AppTask APIs only manage the caller's tasks, not the apps hosted by Hinter.
        @SuppressLint("PrivateApi")
        private fun activityTaskManager(): Any =
            Class.forName("android.app.IActivityTaskManager\$Stub")
                .getMethod("asInterface", IBinder::class.java)
                .invoke(null, serviceBinder("activity_task"))!!

        // Public insets controls cannot hide transient bars on a different app's display.
        @SuppressLint("PrivateApi")
        private fun windowManager(): Any =
            Class.forName("android.view.IWindowManager\$Stub")
                .getMethod("asInterface", IBinder::class.java)
                .invoke(null, serviceBinder("window"))!!

        /**
         * 1.6.5 (78): hides bars Android shows transiently on [displayId], as SystemUI's
         * auto-hide does on the main screen (WindowManagerService.hideTransientBars,
         * needs STATUS_BAR). A no-op when none show (InsetsPolicy.hideTransient).
         */
        fun hideTransientBars(displayId: Int) {
            val wm = windowManager()
            wm.javaClass.getMethod("hideTransientBars", Int::class.javaPrimitiveType).invoke(wm, displayId)
        }

        /** Running tasks of [pkg] on every display. */
        @Suppress("DEPRECATION")
        private fun tasksOf(context: Context, pkg: String): List<ActivityManager.RunningTaskInfo> {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            return am.getRunningTasks(MAX_TASKS).filter {
                it.baseActivity?.packageName == pkg || it.baseIntent.component?.packageName == pkg
            }
        }

        /** Unlike topAppOnDisplayResult, include tasks that are not visible yet. */
        fun rehomeTaskDisplay(context: Context, pkg: String, oldId: Int, newId: Int): Int {
            val invalid = pkg.isBlank() || oldId <= 0 || newId <= 0
            if (invalid || oldId == newId) return -1
            return tasksOfAllOrNull(context)?.let { scanRehome(it, pkg, oldId, newId) } ?: -1
        }

        private fun scanRehome(
            tasks: List<ActivityManager.RunningTaskInfo>, pkg: String, oldId: Int, newId: Int
        ): Int {
            var found = -1
            var result: Int? = null
            for (task in tasks) {
                if (taskMatchesPackage(task, pkg)) {
                    val id = intField(task, "displayId")
                    val onDisplay = id == oldId || id == newId
                    val otherFound = found != -1 && found != id
                    val conflict = id != null && onDisplay && otherFound
                    if (id == null || conflict) {
                        result = -1
                        break
                    }
                    if (onDisplay) found = id!!
                }
            }
            return result ?: found
        }

        private fun taskMatchesPackage(t: ActivityManager.RunningTaskInfo, pkg: String): Boolean =
            t.baseActivity?.packageName == pkg || t.baseIntent.component?.packageName == pkg ||
                t.topActivity?.packageName == pkg

        private fun displayOf(task: ActivityManager.RunningTaskInfo): Int =
            intField(task, "displayId") ?: Display.DEFAULT_DISPLAY

        /** Whether [pkg] has a task anywhere (it is running, not a cold start). */
        fun hasTask(context: Context, pkg: String): Boolean = try {
            tasksOf(context, pkg).isNotEmpty()
        } catch (_: Exception) {
            false
        }

        /**
         * Whether [pkg] is the top task of [displayId]. getRunningTasks lists
         * the focused and visible tasks first, each display top to bottom
         * (RunningTasks), so the first task on the display is its top one.
         */
        fun isTopOnDisplay(context: Context, pkg: String, displayId: Int): Boolean {
            val top = tasksOfAllOrNull(context)?.firstOrNull { intField(it, "displayId") == displayId } ?: return false
            return top.baseActivity?.packageName == pkg || top.baseIntent.component?.packageName == pkg
        }

        /** Result of [topAppOnDisplayResult]: [readable] = false means Binder lookup failed. */
        data class TopAppResult(val readable: Boolean, val pkg: String?)

        /**
         * Package name of the visible top task on [displayId] via fast Binder lookup.
         * Distinguishes "Binder unreadable" from "readable, no visible task on display".
         */
        fun topAppOnDisplayResult(context: Context, displayId: Int): TopAppResult {
            val all = tasksOfAllOrNull(context)
            if (all == null) return TopAppResult(readable = false, pkg = null)
            val top = all.firstOrNull {
                intField(it, "displayId") == displayId && boolField(it, "isVisible") != false
            }
            return if (top == null) TopAppResult(readable = true, pkg = null) else {
                val pkg = top.topActivity?.packageName
                    ?: top.baseActivity?.packageName
                    ?: top.baseIntent.component?.packageName
                TopAppResult(readable = true, pkg = pkg)
            }
        }

        /** Package name of the top visible task on [displayId] via fast Binder lookup, or null. */
        fun topAppOnDisplay(context: Context, displayId: Int): String? =
            topAppOnDisplayResult(context, displayId).pkg

        /** Result of [topActivityOnDisplayResult]: [readable] = false means Binder lookup failed. */
        data class TopActivityResult(val readable: Boolean, val packageName: String?, val activityName: String?)

        /**
         * Top visible activity of [displayId] via the same fast task read as
         * [topAppOnDisplayResult]. Used by the event-driven orientation return fix:
         * stack changes are only hints, the real top activity is read here.
         */
        fun topActivityOnDisplayResult(context: Context, displayId: Int): TopActivityResult {
            val all = tasksOfAllOrNull(context)
            if (all == null) return TopActivityResult(readable = false, packageName = null, activityName = null)
            val top = all.firstOrNull {
                intField(it, "displayId") == displayId && boolField(it, "isVisible") != false
            }
            return if (top == null) {
                TopActivityResult(readable = true, packageName = null, activityName = null)
            } else {
                val component = top.topActivity ?: top.baseActivity ?: top.baseIntent.component
                val pkg = component?.packageName
                val activity = component?.className
                TopActivityResult(readable = true, packageName = pkg, activityName = activity)
            }
        }

        /**
         * Launch options for an app that already runs (v1.4.7): its task comes
         * to the front of [displayId] without Android's "open app" animation,
         * which zoomed the app in over the old picture. Null when they cannot
         * be built (then launch plainly).
         */
        fun quietLaunchOptions(context: Context, displayId: Int): Bundle? =
            noAnimationOptions(context, launchDisplayId = displayId)

        /** Shared inputs of one existing-task move lookup, used for each candidate task. */
        private class ExistingMove(
            val atm: Any, val m: Method, val all: List<ActivityManager.RunningTaskInfo>,
            val displayId: Int, val moved: MutableList<String>
        )

        /**
         * If [pkg] already runs on another display (usually in the background of
         * the main screen), moves its task to [displayId] while it is hidden -
         * the same call as `am display move-stack`. Launching it instead makes
         * Android bring it to the front of the main screen first and then move
         * it (a visible flash). Returns null when there was nothing to move,
         * else what happened (for the log); never throws on a refused move.
         */
        fun moveExistingTaskToDisplay(context: Context, pkg: String, displayId: Int): String? {
            val elsewhere = tasksOf(context, pkg).filter { displayOf(it) != displayId }
            if (elsewhere.isEmpty()) return null
            val atm = activityTaskManager()
            val moved = ArrayList<String>()
            val outcome = findMoveRootTaskMethod(atm)?.let { m ->
                val all = tasksOfAll(context)
                val existing = ExistingMove(atm, m, all, displayId, moved)
                elsewhere.firstNotNullOfOrNull { moveOneExistingTask(existing, it) }
                    ?: "moved running task ${moved.joinToString()} from display ${displayOf(elsewhere.first())}"
            } ?: "existing task not moved: no moveRootTaskToDisplay on this Android build"
            return outcome
        }

        private fun findMoveRootTaskMethod(atm: Any): Method? =
            atm.javaClass.methods.firstOrNull {
                it.name == "moveRootTaskToDisplay" && it.parameterTypes.size == 2
            } ?: atm.javaClass.methods.firstOrNull { it.name == "moveStackToDisplay" && it.parameterTypes.size == 2 }

        private fun moveOneExistingTask(
            existing: ExistingMove, t: ActivityManager.RunningTaskInfo
        ): String? {
            val atm = existing.atm
            val m = existing.m
            val all = existing.all
            val displayId = existing.displayId
            val moved = existing.moved
            // TaskInfo has no rootTaskId field; parentTaskId is the root task
            // a nested task sits in (-1 when the task is its own root). A
            // nested task is moved by moving its root - but only when no
            // other app shares that root (split screen, desktop container),
            // or it would drag those apps along.
            val parent = intField(t, "parentTaskId")
            val root = if (parent != null && parent > 0 && parent != t.taskId) parent else t.taskId
            if (root != t.taskId) {
                val others = all.count { it.taskId != t.taskId && intField(it, "parentTaskId") == root }
                if (others > 0) {
                    return "existing task ${t.taskId} not moved: its root task $root holds $others other task(s)"
                }
            }
            return try {
                m.invoke(atm, root, displayId)
                moved += if (root == t.taskId) "${t.taskId}" else "${t.taskId} (root $root)"
                null
            } catch (e: InvocationTargetException) {
                val c = e.targetException
                "existing task ${t.taskId} (root $root) not moved: ${c.javaClass.simpleName}: ${c.message}"
            }
        }

        /**
         * v1.4.8 (ADD_R): brings a running app onto [displayId] the way
         * Recents does - startActivityFromRecents with launchDisplayId, no
         * animation and no starting window (the FRONT_R call, aimed at the
         * bubble display). moveRootTaskToDisplay played Android's "open task"
         * animation on the main screen, and Shell put R.color.overview_background
         * under it (DefaultTransitionHandler), above every overlay: half a
         * second of solid grey over the whole screen. The no-animation options
         * of a task start apply to every task in that transition
         * (Transition.overrideAnimationOptionsToInfoIfNecessary), so Shell loads
         * no animation, and no background is laid.
         *
         * Until lab4 only a HIDDEN app came this way; a visible one (adding an
         * app from full screen) still went grey when another app lay under it.
         *
         * Null when [QuietAdd] says the old path applies (not running, nested);
         * then nothing was touched. [MoveIn.done] = the app is on top of
         * [displayId]. When not done the caller runs its old path, which also
         * fetches the app from wherever it is. Never throws.
         */
        fun moveRunningTaskToDisplay(context: Context, pkg: String, displayId: Int): MoveIn? {
            val all = tasksOfAllOrNull(context) ?: return null
            val mine = all.filter { it.baseActivity?.packageName == pkg || it.baseIntent.component?.packageName == pkg }
            val pick = QuietAdd.pick(
                mine.map { QuietAdd.Task(
                    it.taskId, displayOf(it), boolField(it, "isVisible"), intField(it, "parentTaskId")
                ) },
                displayId
            )
            val taskId = pick.taskId
            return if (taskId == null) {
                if (mine.isEmpty()) null else MoveIn(false, "ADD_R not used: ${pick.why}")
            } else {
                startQuietMove(QuietMove(context, pkg, displayId, all, pick.why, taskId), mine)
            }
        }

        private class RecentsLauncher(val atm: Any?, val fromRecents: Method?, val error: String?)

        private fun recentsLauncher(): RecentsLauncher {
            val atm = try {
                activityTaskManager()
            } catch (expected: Throwable) {
                return RecentsLauncher(
                    null, null, "ADD_R skipped: no activity task manager (${expected.javaClass.simpleName})"
                )
            }
            val fromRecents = atm.javaClass.methods.firstOrNull {
                it.name == "startActivityFromRecents" && it.parameterTypes.size == 2
            }
            return if (fromRecents == null) {
                RecentsLauncher(null, null, "ADD_R unavailable (no startActivityFromRecents on this Android build)")
            } else {
                RecentsLauncher(atm, fromRecents, null)
            }
        }

        private class QuietMove(
            val context: Context, val pkg: String, val displayId: Int,
            val all: List<ActivityManager.RunningTaskInfo>, val why: String, val taskId: Int
        )

        private class QuietLaunch(
            val atm: Any, val fromRecents: Method, val wasVisible: Boolean,
            val prevDisplayId: Int, val options: List<Pair<String, android.os.Bundle?>>
        )

        private fun startQuietMove(
            move: QuietMove, mine: List<ActivityManager.RunningTaskInfo>
        ): MoveIn {
            val context = move.context
            val displayId = move.displayId
            val taskId = move.taskId
            val launcher = recentsLauncher()
            val error = launcher.error
            if (error != null) return MoveIn(false, error)
            val atm = launcher.atm!!
            val fromRecents = launcher.fromRecents!!
            // 1.9.0: move the running task to its new display BEFORE bringing the task
            // under it forward on the previous display. Running UNDER_R first can push
            // a live full-screen game into PAUSING / lose mFocusedApp on Display 0 right
            // as startActivityFromRecents reparents it (AOSP ActivityRecord.onDisplayChanged).
            val picked = mine.first { it.taskId == taskId }
            val wasVisible = boolField(picked, "isVisible") == true
            val prevDisplayId = displayOf(picked)
            // Only the quiet options: an animated switch would lay the grey again,
            // so when both are refused the old path runs instead.
            val options = quietOptions(context, displayId)
            return if (options.isEmpty()) {
                MoveIn(false, "ADD_R skipped: no quiet launch options")
            } else {
                runQuietMove(move, QuietLaunch(atm, fromRecents, wasVisible, prevDisplayId, options))
            }
        }

        private fun quietOptions(
            context: Context, launchDisplayId: Int? = null
        ): List<Pair<String, android.os.Bundle?>> {
            val options = ArrayList<Pair<String, android.os.Bundle?>>()
            noAnimationOptions(context, noStartingWindow = true, launchDisplayId = launchDisplayId)
                ?.let { options += "no animation, no starting window" to it }
            noAnimationOptions(context, launchDisplayId = launchDisplayId)
                ?.let { options += "no animation" to it }
            return options
        }

        private data class RecentsAttempt(val how: String?, val res: Int?)

        private fun tryRecentsLaunch(
            atm: Any, fromRecents: Method, taskId: Int,
            options: List<Pair<String, android.os.Bundle?>>, refused: MutableList<String>
        ): RecentsAttempt {
            var how: String? = null
            var res: Int? = null
            for ((name, opts) in options) {
                try {
                    res = fromRecents.invoke(atm, taskId, opts) as Int
                    how = name
                    break
                } catch (expected: Throwable) {
                    val c = (expected as? InvocationTargetException)?.targetException ?: expected
                    refused += "$name: ${c.javaClass.simpleName}: ${c.message}".take(REFUSAL_CHARS)
                }
            }
            return RecentsAttempt(how, res)
        }

        private fun runQuietMove(move: QuietMove, launch: QuietLaunch): MoveIn {
            val context = move.context
            val pkg = move.pkg
            val displayId = move.displayId
            val all = move.all
            val why = move.why
            val taskId = move.taskId
            val atm = launch.atm
            val fromRecents = launch.fromRecents
            val wasVisible = launch.wasVisible
            val prevDisplayId = launch.prevDisplayId
            val options = launch.options
            val refused = ArrayList<String>()
            val t0 = SystemClock.uptimeMillis()
            val attempt = tryRecentsLaunch(atm, fromRecents, taskId, options, refused)
            val refusedNote = if (refused.isEmpty()) "" else " (refused: ${refused.joinToString("; ")})"
            val how = attempt.how
            if (how == null) return MoveIn(false, "ADD_R task=$taskId refused$refusedNote")
            val res = attempt.res
            val t1 = SystemClock.uptimeMillis()
            val onTop = awaitOnTop(context, pkg, displayId, t1)
            val t2 = SystemClock.uptimeMillis()
            val underLog = if (onTop && wasVisible) {
                try {
                    bringUnderForward(move, launch)
                } catch (expected: Throwable) {
                    "UNDER_R failed: ${expected.javaClass.simpleName}: ${expected.message}".take(ERROR_CHARS)
                }
            } else null
            val underNote = if (underLog == null) "" else "; $underLog"
            val head = "ADD_R task=$taskId ($why) $how$refusedNote res=$res moveMs=${t1 - t0}"
            return if (onTop) MoveIn(true, "$head, on top after ${t2 - t1} ms$underNote")
            else MoveIn(false, "$head, not on top of display $displayId after ${t2 - t1} ms")
        }

        private fun awaitOnTop(context: Context, pkg: String, displayId: Int, start: Long): Boolean {
            var onTop = isTopOnDisplay(context, pkg, displayId)
            while (!onTop && SystemClock.uptimeMillis() - start < ON_TOP_WAIT_MS) {
                Thread.sleep(ON_TOP_POLL_MS)
                onTop = isTopOnDisplay(context, pkg, displayId)
            }
            return onTop
        }

        /**
         * Lab5 (UNDER_R): brings the ordinary app right under [taskId] to the
         * front of [display] with the FRONT_R call - startActivityFromRecents,
         * no animation, no starting window, and no launch display, so it stays
         * where it is - before [taskId] leaves for a bubble display. Without
         * it, that app surfaced with Shell's default animation and its grey
         * background over everything (QuietAdd.under). It happens behind the
         * bubble's black cover. Refused or not in front in time: the add goes
         * on as before. Returns the log text.
         */
        private fun bringUnderForward(move: QuietMove, launch: QuietLaunch): String {
            val context = move.context
            val all = move.all
            val taskId = move.taskId
            val display = launch.prevDisplayId
            val under = QuietAdd.under(
                all.map {
                    QuietAdd.Other(
                        it.taskId, displayOf(it), boolField(it, "isVisible"), intField(it, "parentTaskId"),
                        intField(it, "topActivityType"),
                        it.baseActivity?.packageName ?: it.baseIntent.component?.packageName
                    )
                },
                taskId, display
            )
            val id = under.taskId
            return if (id == null) {
                "UNDER_R not used: ${under.why}"
            } else {
                val options = quietOptions(context)
                if (options.isEmpty()) {
                    "UNDER_R skipped: no quiet launch options (${under.why})"
                } else {
                    runUnderForward(move, launch, id, under.why, options)
                }
            }
        }

        private fun runUnderForward(
            move: QuietMove, launch: QuietLaunch, id: Int, why: String,
            options: List<Pair<String, android.os.Bundle?>>
        ): String {
            val context = move.context
            val atm = launch.atm
            val fromRecents = launch.fromRecents
            val display = launch.prevDisplayId
            val refused = ArrayList<String>()
            val t0 = SystemClock.uptimeMillis()
            val attempt = tryRecentsLaunch(atm, fromRecents, id, options, refused)
            val refusedNote = if (refused.isEmpty()) "" else " (refused: ${refused.joinToString("; ")})"
            val how = attempt.how
            if (how == null) return "UNDER_R $why: refused$refusedNote"
            val res = attempt.res
            val t1 = SystemClock.uptimeMillis()
            val front = awaitUnderFront(context, display, id, t1)
            val t2 = SystemClock.uptimeMillis()
            val head = "UNDER_R $why: $how$refusedNote res=$res moveMs=${t1 - t0}"
            return if (front) "$head, in front after ${t2 - t1} ms" else "$head, not in front after ${t2 - t1} ms"
        }

        private fun awaitUnderFront(context: Context, display: Int, id: Int, start: Long): Boolean {
            fun inFront() = tasksOfAllOrNull(context)?.firstOrNull { displayOf(it) == display }?.taskId == id
            var front = inFront()
            while (!front && SystemClock.uptimeMillis() - start < ON_TOP_WAIT_MS) {
                Thread.sleep(ON_TOP_POLL_MS)
                front = inFront()
            }
            return front
        }

        /**
         * Lab6 (SNAP): a fresh picture of [pkg]'s task while it is in front of
         * the main screen - the picture Recents shows. The bubble lays it over
         * the screen as the cover while the app moves into the bubble, so the
         * user sees the app the whole time instead of a black frame.
         *
         * Android 17: IActivityTaskManager.getTaskSnapshotManager() (needs
         * MANAGE_ACTIVITY_TASKS + READ_FRAME_BUFFER, ActivityTaskManagerService
         * .java:4534) -> ITaskSnapshotManager.takeTaskSnapshot(taskId,
         * updateCache, lowResolution, includeDecors), all false: a real, new,
         * full-resolution picture without the nav bar or IME, and Recents' cache
         * is left alone (SnapshotController.java:413-450). It only works while
         * the task is visible (:425), so call it BEFORE anything moves. Older
         * Android: IActivityTaskManager.takeTaskSnapshot(taskId, updateCache).
         * Never throws; the bubble falls back to the black cover on any failure.
         */
        fun snapshotOfFront(context: Context, pkg: String): Snapshot {
            val all = tasksOfAllOrNull(context)
            return if (all == null) {
                Snapshot(null, "SNAP not used: tasks unreadable")
            } else {
                val t = findVisibleMainTask(all, pkg)
                if (t == null) Snapshot(null, "SNAP not used: $pkg not visible on the main screen")
                else snapshotTask(t)
            }
        }

        private fun findVisibleMainTask(
            all: List<ActivityManager.RunningTaskInfo>, pkg: String
        ): ActivityManager.RunningTaskInfo? = all.firstOrNull {
            displayOf(it) == Display.DEFAULT_DISPLAY && boolField(it, "isVisible") != false &&
                (it.baseActivity?.packageName == pkg || it.baseIntent.component?.packageName == pkg)
        }

        private sealed class SnapshotCapture
        private class SnapshotCaptured(val snap: Any?, val route: String) : SnapshotCapture()
        private class SnapshotFailure(val snapshot: Snapshot) : SnapshotCapture()

        private fun snapshotTask(t: ActivityManager.RunningTaskInfo): Snapshot {
            val t0 = SystemClock.uptimeMillis()
            val capture = captureTaskSnapshot(t)
            return when (capture) {
                is SnapshotFailure -> capture.snapshot
                is SnapshotCaptured -> {
                    val ms = SystemClock.uptimeMillis() - t0
                    val snap = capture.snap
                    if (snap == null) {
                        Snapshot(null, "SNAP task=${t.taskId} via ${capture.route}: no picture ($ms ms)")
                    } else {
                        readSnapshotPicture(t, snap, capture.route, ms)
                    }
                }
            }
        }

        private fun captureTaskSnapshot(t: ActivityManager.RunningTaskInfo): SnapshotCapture {
            var route = "atm"
            return try {
                val atm = activityTaskManager()
                val getMgr = atm.javaClass.methods.firstOrNull {
                    it.name == "getTaskSnapshotManager" && it.parameterTypes.isEmpty()
                }
                val service = getMgr?.invoke(atm)
                if (getMgr != null && service == null) {
                    SnapshotFailure(Snapshot(null, "SNAP task=${t.taskId}: no snapshot service"))
                } else {
                    val target: Any
                    if (getMgr != null) {
                        target = service!!
                        route = "manager"
                    } else {
                        target = atm
                        route = "atm"
                    }
                    val m = findTakeTaskSnapshot(target)
                    if (m == null) {
                        SnapshotFailure(
                            Snapshot(null, "SNAP unavailable via $route (no takeTaskSnapshot(int, boolean...))")
                        )
                    } else {
                        // taskId, then every flag false (updateCache, lowResolution, includeDecors).
                        val args = Array<Any>(m.parameterTypes.size) { i -> if (i == 0) t.taskId else false }
                        SnapshotCaptured(Reflect.call(m, target, args), route)
                    }
                }
            } catch (expected: Throwable) {
                val c = (expected as? InvocationTargetException)?.targetException ?: expected
                SnapshotFailure(Snapshot(
                    null,
                    "SNAP task=${t.taskId} refused: ${c.javaClass.simpleName}: ${c.message}".take(SNAPSHOT_ERROR_CHARS)
                ))
            }
        }

        private fun findTakeTaskSnapshot(target: Any): Method? = target.javaClass.methods
            .filter { m ->
                m.name == "takeTaskSnapshot" && m.parameterTypes.isNotEmpty() &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    m.parameterTypes.drop(1).all { it == Boolean::class.javaPrimitiveType }
            }
            .maxByOrNull { it.parameterTypes.size }

        private data class SnapshotBuffer(val buffer: HardwareBuffer?, val colorSpaceId: Int, val accessor: String)

        private fun readSnapProp(snap: Any, name: String): Any? = try {
            snap.javaClass.getMethod(name).invoke(snap)
        } catch (_: Throwable) {
            null
        }

        @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
        private fun bufferFromBitmap(
            bmp: android.graphics.Bitmap, currentColorSpaceId: Int
        ): Pair<HardwareBuffer?, Int> {
            return try {
                val buf = try {
                    // A new reference to the same buffer; the bitmap wrapper is recycled below.
                    bmp.hardwareBuffer
                } catch (_: Throwable) {
                    null
                }
                val colorSpaceId = if (currentColorSpaceId < 0) bmp.colorSpace?.id ?: -1 else currentColorSpaceId
                buf to colorSpaceId
            } finally {
                try {
                    bmp.recycle()
                } catch (_: Throwable) {
                }
            }
        }

        private fun readSnapshotBuffer(snap: Any): SnapshotBuffer {
            // Lab6b: Android 17 no longer hands out the buffer (getHardwareBuffer
            // is gone - lab6's test: "picture without a buffer" every time); it
            // wraps it in a hardware bitmap instead (TaskSnapshot.wrapToBitmap,
            // used by TaskSnapshotConvertUtil.copyToSwBitmapReadBack). Older
            // Android: getHardwareBuffer.
            var colorSpaceId = (readSnapProp(snap, "getColorSpace") as? android.graphics.ColorSpace)?.id ?: -1
            var accessor = "getHardwareBuffer"
            var buf = readSnapProp(snap, "getHardwareBuffer") as? HardwareBuffer
            if (buf == null && android.os.Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                accessor = "wrapToBitmap"
                val bmp = readSnapProp(snap, "wrapToBitmap") as? android.graphics.Bitmap
                if (bmp != null) {
                    val read = bufferFromBitmap(bmp, colorSpaceId)
                    buf = read.first
                    colorSpaceId = read.second
                }
            }
            return SnapshotBuffer(buf, colorSpaceId, accessor)
        }

        private fun readSnapshotPicture(
            t: ActivityManager.RunningTaskInfo, snap: Any, route: String, ms: Long
        ): Snapshot {
            val buffer = readSnapshotBuffer(snap)
            val buf = buffer.buffer
            if (buf == null) {
                // Says which accessors this Android build has, for the next fix.
                val has = snap.javaClass.methods.map { it.name }
                    .filter { it.contains("Buffer") || it.contains("Bitmap") }.distinct().sorted()
                val log = "SNAP task=${t.taskId} via $route: picture without a buffer " +
                    "(${ms} ms; has ${has.joinToString(",")})"
                return Snapshot(null, log.take(SNAPSHOT_LOG_CHARS))
            }
            val rotation = (readSnapProp(snap, "getRotation") as? Int) ?: -1
            return Snapshot(
                buf,
                "SNAP task=${t.taskId} via $route/${buffer.accessor} ${buf.width}x${buf.height} rot=$rotation " +
                    "cs=${buffer.colorSpaceId} in ${ms} ms",
                buffer.colorSpaceId,
                rotation
            )
        }

        /** Every running task with its display id, or null when tasks cannot be read. */
        fun taskDisplays(context: Context): List<Pair<Int, Int>>? = try {
            tasksOfAllOrNull(context)?.map { it.taskId to displayOf(it) }
        } catch (_: Throwable) {
            null
        }

        private fun tasksOfAll(context: Context): List<ActivityManager.RunningTaskInfo> =
            tasksOfAllOrNull(context) ?: emptyList()

        /** Every running task, or null when they could not be read (never "none" by mistake). */
        @Suppress("DEPRECATION")
        private fun tasksOfAllOrNull(context: Context): List<ActivityManager.RunningTaskInfo>? = try {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getRunningTasks(MAX_TASKS)
        } catch (_: Exception) {
            null
        }

        /** A home screen task (a bubble display's own launcher counts as empty). */
        private fun isHome(t: ActivityManager.RunningTaskInfo): Boolean {
            if (intField(t, "topActivityType") == 2 /* WindowConfiguration.ACTIVITY_TYPE_HOME */) return true
            val cats = t.baseIntent.categories
            return cats != null && (Intent.CATEGORY_HOME in cats || Intent.CATEGORY_SECONDARY_HOME in cats)
        }

        /**
         * After [pkg]'s display was released: waits (up to [timeoutMs]) until
         * Android has moved its task to the main screen - where it lands in
         * FRONT - and sends it to the back at once, so it is visible for as few
         * frames as possible.
         */
        fun parkWhenOnMainScreen(context: Context, pkg: String, frontTaskId: Int?, timeoutMs: Long = 1500): String {
            val start = SystemClock.uptimeMillis()
            var landed = false
            while (SystemClock.uptimeMillis() - start < timeoutMs) {
                val tasks = try {
                    tasksOf(context, pkg)
                } catch (_: Exception) {
                    emptyList()
                }
                if (tasks.isNotEmpty() && tasks.all { displayOf(it) == Display.DEFAULT_DISPLAY }) {
                    landed = true
                    break
                }
                Thread.sleep(TASK_POLL_MS)
            }
            val waited = SystemClock.uptimeMillis() - start
            val park = movePackageTaskToBack(context, pkg, frontTaskId)
            return if (landed) "on the main screen after $waited ms, parked: $park"
            else "not seen on the main screen within $waited ms, parked anyway: $park"
        }

        /**
         * Moves [pkg]'s task from [displayId] to the main screen ourselves,
         * BEFORE the display is released: releasing first makes Android put the
         * app in FRONT of the main screen (a hard-coded on-top move with no
         * transition - the grey blink).
         *
         * PARK_C (preferred): IActivityTaskManager.moveRootTaskToDisplayOnTopOrBottom
         * with onTop=false lands the app at the BOTTOM of the main screen, so
         * nothing in front changes and no switch back is needed. Newer Android
         * only (AOSP "Allow Reordering of Tasks on Specific Displays"), looked up
         * at run time.
         *
         * PARK_B (fallback): moveRootTaskToDisplay puts the app in front, and
         * [frontTaskId] is switched back in front in the very next call, with no
         * animation and no starting window when Android allows it.
         *
         * Everything is looked up before the move. Never throws. [MoveBehind.done]
         * is true only when no task (other than a launcher) is left on the
         * display and the app is not in front of the main screen; otherwise the
         * caller runs the old path (release, wait until the app has landed,
         * switch back).
         */
        fun moveToMainScreenBehind(context: Context, pkg: String, displayId: Int, frontTaskId: Int?): MoveBehind {
            val infra = parkInfra()
            val targets = if (infra.error != null) null else parkTargets(context, pkg, displayId)
            val error = infra.error ?: targets?.error
            if (error != null) return MoveBehind(false, error)
            val atm = infra.atm!!
            val roots = targets!!.roots!!
            val tasks = targets.tasks!!
            // Prepared before any move, so nothing slow sits between the calls.
            val switches = quietSwitchOptions(context)
            val target = ParkTarget(context, pkg, displayId, frontTaskId)
            val bottom = parkBottomToMain(
                target, ParkMoves(atm, infra.toBottom, infra.toFront, roots, switches), tasks
            )
            return bottom.done ?: parkFrontToMain(
                target, ParkMoves(atm, infra.move, infra.toFront, roots, switches), tasks, bottom.prefix
            )
        }

        private class ParkInfra(
            val atm: Any?, val toBottom: Method?, val move: Method?, val toFront: Method?, val error: String?
        )

        private class ParkTargets(val roots: LinkedHashSet<Int>?, val tasks: String?, val error: String?)

        private class ParkBottomResult(val done: MoveBehind?, val prefix: String)

        private fun parkInfra(): ParkInfra {
            val atm = try {
                activityTaskManager()
            } catch (expected: Throwable) {
                return ParkInfra(
                    null, null, null, null,
                    "PARK skipped: no activity task manager (${expected.javaClass.simpleName})"
                )
            }
            val toBottom = atm.javaClass.methods.firstOrNull {
                it.name == "moveRootTaskToDisplayOnTopOrBottom" && it.parameterTypes.size == MOVE_ROOT_TASK_ARGS
            }
            val move = atm.javaClass.methods.firstOrNull {
                it.name == "moveRootTaskToDisplay" && it.parameterTypes.size == 2
            }
            val toFront = atm.javaClass.methods.firstOrNull {
                it.name == "moveTaskToFront" && it.parameterTypes.size == MOVE_TO_FRONT_ARGS
            }
            return ParkInfra(atm, toBottom, move, toFront, null)
        }

        private fun isMineTask(t: ActivityManager.RunningTaskInfo, pkg: String): Boolean =
            t.baseActivity?.packageName == pkg || t.baseIntent.component?.packageName == pkg

        private fun parkTargets(context: Context, pkg: String, displayId: Int): ParkTargets {
            val all = tasksOfAllOrNull(context)
                ?: return ParkTargets(null, null, "PARK skipped: the running tasks could not be read")
            val mine = all.filter { isMineTask(it, pkg) && displayOf(it) == displayId }
            var error: String? = if (mine.isEmpty()) "PARK skipped: no task of $pkg on display $displayId" else null
            var roots: LinkedHashSet<Int>? = null
            if (error == null) {
                // A nested task moves with its root (TaskInfo has no rootTaskId;
                // parentTaskId is the root, -1 = its own root) - only when no other
                // app shares that root, or it would drag that app along.
                roots = LinkedHashSet()
                for (t in mine) {
                    val parent = intField(t, "parentTaskId")
                    val root = if (parent != null && parent > 0 && parent != t.taskId) parent else t.taskId
                    if (root != t.taskId && all.any { !isMineTask(it, pkg) && intField(it, "parentTaskId") == root }) {
                        error = "PARK skipped: root task $root of ${t.taskId} holds another app"
                        break
                    }
                    roots += root
                }
            }
            return if (error != null) {
                ParkTargets(null, null, error)
            } else {
                // The app's own task ids next to the roots that are moved, so the log
                // shows when a container (not the app's task itself) was moved.
                val builtRoots = roots!!
                val taskIds = mine.joinToString(",") { it.taskId.toString() }
                val tasks = "task=$taskIds root=${builtRoots.joinToString(",")}"
                ParkTargets(builtRoots, tasks, null)
            }
        }

        private fun whyMessage(e: Throwable): String {
            val c = (e as? InvocationTargetException)?.targetException ?: e
            return "${c.javaClass.simpleName}: ${c.message}".take(ERROR_CHARS)
        }

        /**
         * Reads the outcome: ok when no task other than a launcher is left on
         * the display (another app's task, e.g. a browser or ad the app
         * opened, would land in FRONT of the main screen when the display
         * goes) and the app is not in front of the main screen.
         */
        private fun checkPark(context: Context, pkg: String, displayId: Int): Pair<Boolean, String> {
            val after = tasksOfAllOrNull(context) ?: return false to "after=unreadable"
            val left = after.count { displayOf(it) == displayId && !isHome(it) }
            // getRunningTasks lists focused-visible, visible, then invisible
            // tasks, so the first one on display 0 is the one in front.
            val top = after.firstOrNull { displayOf(it) == Display.DEFAULT_DISPLAY }
            val topMine = top != null && isMineTask(top, pkg)
            val text = "leftOnVd=$left topOnD0=${top?.taskId ?: "none"}${if (topMine) " (the app)" else ""}"
            return (left == 0 && !topMine) to text
        }

        /** The screen, app and previous front task of one park-back attempt. */
        private class ParkTarget(
            val context: Context, val pkg: String, val displayId: Int, val frontTaskId: Int?
        )

        /** The prepared reflection methods, task roots and switch options for a park-back move. */
        private class ParkMoves(
            val atm: Any, val into: Method?, val toFront: Method?,
            val roots: LinkedHashSet<Int>, val switches: List<Pair<String, android.os.Bundle?>>
        )

        private fun parkBottomToMain(
            target: ParkTarget, tools: ParkMoves, tasks: String
        ): ParkBottomResult {
            val context = target.context
            val pkg = target.pkg
            val displayId = target.displayId
            val frontTaskId = target.frontTaskId
            val atm = tools.atm
            val toBottom = tools.into
            val toFront = tools.toFront
            val roots = tools.roots
            val switches = tools.switches
            // PARK_C: straight to the bottom of the main screen.
            if (toBottom == null) {
                return ParkBottomResult(null, "PARK_C unavailable (no moveRootTaskToDisplayOnTopOrBottom); ")
            }
            val t0 = SystemClock.uptimeMillis()
            var res = "ok"
            var moved = 0
            for (r in roots) {
                try {
                    toBottom.invoke(atm, r, Display.DEFAULT_DISPLAY, false)
                    moved++
                } catch (expected: Throwable) {
                    res = "err ${whyMessage(expected)}"
                    break
                }
            }
            val t1 = SystemClock.uptimeMillis()
            return if (moved == 0) {
                ParkBottomResult(null, "PARK_C refused ($res); ")
            } else {
                var (ok, state) = checkPark(context, pkg, displayId)
                var front = ""
                // Not expected, but the app ended up in front: switch back.
                val appInFront = !ok && state.endsWith("(the app)")
                val canSwitch = appInFront && frontTaskId != null && toFront != null
                if (canSwitch) {
                    front = " front=" + switchToFront(atm, toFront!!, frontTaskId!!, switches)
                    val again = checkPark(context, pkg, displayId)
                    ok = again.first
                    state = again.second
                }
                ParkBottomResult(
                    MoveBehind(res == "ok" && ok, "PARK_C bottom $tasks moveMs=${t1 - t0} res=$res $state$front"),
                    ""
                )
            }
        }

        private fun parkFrontToMain(
            target: ParkTarget, tools: ParkMoves, tasks: String, prefix: String
        ): MoveBehind {
            val context = target.context
            val pkg = target.pkg
            val displayId = target.displayId
            val frontTaskId = target.frontTaskId
            val atm = tools.atm
            val move = tools.into
            val toFront = tools.toFront
            val roots = tools.roots
            val switches = tools.switches
            // PARK_B: to the front, then the previous task straight back in front.
            val missing = when {
                frontTaskId == null -> "PARK_B skipped: no other task on the main screen"
                move == null -> "PARK_B skipped: no moveRootTaskToDisplay on this Android build"
                toFront == null -> "PARK_B skipped: no moveTaskToFront on this Android build"
                else -> null
            }
            if (missing != null) return MoveBehind(false, "$prefix$missing")
            val t0 = SystemClock.uptimeMillis()
            var moveRes = "ok"
            var movedAny = false
            for (r in roots) {
                try {
                    move!!.invoke(atm, r, Display.DEFAULT_DISPLAY)
                    movedAny = true
                } catch (expected: Throwable) {
                    moveRes = "err ${whyMessage(expected)}"
                    break
                }
            }
            val t1 = SystemClock.uptimeMillis()
            return if (!movedAny) {
                MoveBehind(
                    false, "${prefix}PARK_B $tasks prev=$frontTaskId moveMs=${t1 - t0} moveRes=$moveRes (nothing moved)"
                )
            } else {
                val front = switchToFront(atm, toFront!!, frontTaskId!!, switches)
                val t2 = SystemClock.uptimeMillis()
                val (ok, state) = checkPark(context, pkg, displayId)
                val log = "${prefix}PARK_B $tasks prev=$frontTaskId moveMs=${t1 - t0} moveRes=$moveRes " +
                    "frontMs=${t2 - t1} front=$front $state"
                MoveBehind(moveRes == "ok" && front.startsWith("ok") && ok, log)
            }
        }

        /**
         * Brings [pkg] from [displayId] to the FRONT of the main screen the way
         * Recents does, BEFORE the display is released (FRONT_R).
         *
         * Releasing first hands the app to SystemUI's display-disconnect
         * handling, which on Android 17 puts fullscreen apps at the BOTTOM of
         * the main screen (FullscreenDisconnectHandler, onTop=false) - the
         * fallbacks seen on the phone. IActivityTaskManager.startActivityFromRecents
         * with launchDisplayId=0 instead moves the task over itself and runs a
         * real "to front" transition, so focus and the resumed app are set as
         * for any app opened from Recents, and the app gets no new intent.
         * Needs START_TASKS_FROM_RECENTS (the shell holds it).
         *
         * Then waits (up to [timeoutMs]) until no task but a launcher is left on
         * the display, and [settleMs] more so the transition is through before
         * the caller releases the display. The app is already in front then, so
         * the wait is not visible. [MoveFront.done] = the display may go. Never
         * throws; when not done, the caller runs its old path.
         */
        fun moveToMainScreenInFront(
            context: Context, pkg: String, displayId: Int,
            timeoutMs: Long = 1000, settleMs: Long = 400
        ): MoveFront {
            val infra = frontInfra()
            val targets = if (infra.error != null) null else frontTargets(context, pkg, displayId)
            val error = infra.error ?: targets?.error
            if (error != null) return MoveFront(false, error)
            return finishMoveToFront(
                FrontRequest(context, pkg, displayId, timeoutMs, settleMs),
                infra, targets!!.mine!!
            )
        }

        /** The screen, app and timing of one move-to-main-screen-in-front call. */
        private class FrontRequest(
            val context: Context, val pkg: String, val displayId: Int,
            val timeoutMs: Long, val settleMs: Long
        )

        private class FrontInfra(val atm: Any?, val fromRecents: Method?, val error: String?)

        private class FrontTargets(val mine: List<ActivityManager.RunningTaskInfo>?, val error: String?)

        private class FrontLaunch(
            val failure: MoveFront?, val results: List<String>, val how: String?, val refused: List<String>
        )

        private fun frontInfra(): FrontInfra {
            val atm = try {
                activityTaskManager()
            } catch (expected: Throwable) {
                return FrontInfra(
                    null, null, "FRONT_R skipped: no activity task manager (${expected.javaClass.simpleName})"
                )
            }
            val fromRecents = atm.javaClass.methods.firstOrNull {
                it.name == "startActivityFromRecents" && it.parameterTypes.size == 2
            }
            return FrontInfra(
                atm, fromRecents,
                if (fromRecents == null) {
                    "FRONT_R unavailable (no startActivityFromRecents on this Android build)"
                } else null
            )
        }

        private fun frontTargets(context: Context, pkg: String, displayId: Int): FrontTargets {
            val all = tasksOfAllOrNull(context)
                ?: return FrontTargets(null, "FRONT_R skipped: the running tasks could not be read")
            // getRunningTasks lists the focused-visible task first; moving the
            // others first leaves the shown one in front.
            val mine = all.filter { isMineTask(it, pkg) && displayOf(it) == displayId }
            return if (mine.isEmpty()) {
                FrontTargets(null, "FRONT_R skipped: no task of $pkg on display $displayId")
            } else {
                FrontTargets(mine, null)
            }
        }

        private fun checkFront(context: Context, pkg: String, displayId: Int): Pair<Int, String> {
            val after = tasksOfAllOrNull(context) ?: return -1 to "after=unreadable"
            val left = after.count { displayOf(it) == displayId && !isHome(it) }
            val top = after.firstOrNull { displayOf(it) == Display.DEFAULT_DISPLAY }
            val topMine = top != null && isMineTask(top, pkg)
            return left to "leftOnVd=$left topOnD0=${top?.taskId ?: "none"}${if (topMine) " (the app)" else ""}"
        }

        private fun frontOptions(context: Context): List<Pair<String, android.os.Bundle?>> {
            // Quietest first (v1.4.6): Android's own "open app" animation slid the
            // app in over the old picture while the bubble faded out (two
            // pictures at once). Step down when Android refuses an option.
            val options = ArrayList<Pair<String, android.os.Bundle?>>()
            noAnimationOptions(context, noStartingWindow = true, launchDisplayId = Display.DEFAULT_DISPLAY)
                ?.let { options += "no animation, no starting window" to it }
            noAnimationOptions(context, launchDisplayId = Display.DEFAULT_DISPLAY)?.let {
                options += "no animation" to it
            }
            options += "animated" to
                android.app.ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle()
            return options
        }

        private fun launchTasksFromRecents(
            atm: Any, fromRecents: Method, mine: List<ActivityManager.RunningTaskInfo>,
            ids: List<Int>, options: List<Pair<String, android.os.Bundle?>>
        ): FrontLaunch {
            val results = ArrayList<String>()
            val refused = ArrayList<String>()
            var how: String? = null
            for (t in mine.reversed()) {
                // Later tasks start at the option the first one was accepted with.
                val tryThese = if (how == null) options else options.dropWhile { it.first != how }
                var started = false
                for ((name, opts) in tryThese) {
                    try {
                        results += (fromRecents.invoke(atm, t.taskId, opts) as Int).toString()
                        how = name
                        started = true
                        break
                    } catch (expected: Throwable) {
                        val c = (expected as? InvocationTargetException)?.targetException ?: expected
                        refused += "$name: ${c.javaClass.simpleName}: ${c.message}".take(REFUSAL_CHARS)
                    }
                }
                if (!started) {
                    // Nothing moved yet: the caller's old path is unchanged.
                    if (results.isEmpty()) {
                        return FrontLaunch(
                            MoveFront(
                                false, "FRONT_R task=${ids.joinToString(",")} refused: ${refused.joinToString("; ")}"
                            ),
                            results, how, refused
                        )
                    }
                    results += "err"
                    break
                }
            }
            return FrontLaunch(null, results, how, refused)
        }

        private fun awaitFrontEmpty(
            context: Context, pkg: String, displayId: Int, start: Long, timeoutMs: Long
        ): Pair<Int, String> {
            var (left, state) = checkFront(context, pkg, displayId)
            while (left != 0 && SystemClock.uptimeMillis() - start < timeoutMs) {
                Thread.sleep(ON_TOP_POLL_MS)
                val again = checkFront(context, pkg, displayId)
                left = again.first
                state = again.second
            }
            return left to state
        }

        private fun finishMoveToFront(
            request: FrontRequest, infra: FrontInfra, mine: List<ActivityManager.RunningTaskInfo>
        ): MoveFront {
            val context = request.context
            val pkg = request.pkg
            val displayId = request.displayId
            val timeoutMs = request.timeoutMs
            val settleMs = request.settleMs
            val atm = infra.atm!!
            val fromRecents = infra.fromRecents!!
            val options = frontOptions(context)
            val ids = mine.map { it.taskId }
            val t0 = SystemClock.uptimeMillis()
            val launch = launchTasksFromRecents(atm, fromRecents, mine, ids, options)
            val failure = launch.failure
            return if (failure != null) {
                failure
            } else {
                val t1 = SystemClock.uptimeMillis()
                val (left, state) = awaitFrontEmpty(context, pkg, displayId, t1, timeoutMs)
                val t2 = SystemClock.uptimeMillis()
                val refusedNote = if (launch.refused.isEmpty()) "" else
                    " (refused: ${launch.refused.joinToString("; ")})"
                val head = "FRONT_R task=${ids.joinToString(",")} ${launch.how}$refusedNote " +
                    "res=${launch.results.joinToString(",")} " +
                    "moveMs=${t1 - t0} emptyMs=${t2 - t1} $state"
                if (left != 0) {
                    MoveFront(false, "$head (display not empty)")
                } else {
                    Thread.sleep(settleMs)
                    MoveFront(true, "$head, then ${checkFront(context, pkg, displayId).second} after $settleMs ms")
                }
            }
        }

        /**
         * Right before an EMPTY bubble display is released (v1.4.6): sets its
         * remove-content mode to DESTROY, so Android removes it directly
         * (RootWindowContainer.onDisplayRemoved) instead of through SystemUI's
         * display-disconnect handling. That handling reparents every fullscreen
         * task its own cached list still places on the display with onTop=false,
         * and a task that is already on the main screen is then just moved to
         * the BOTTOM (WindowOrganizerController): the app went behind the home
         * screen right after FRONT_R had brought it forward.
         *
         * DESTROY closes whatever is still on the display, so the display is
         * checked again after the mode is set; when anything but its launcher is
         * there, the mode is put back and the release moves it as before. A
         * virtual display's settings are kept in memory only and dropped with
         * the display (DisplayWindowSettingsProvider). Never throws.
         *
         * [ReleaseMode.safe] = releasing now closes nothing (v1.4.7): the mode
         * was left alone, or DESTROY is set on an empty display, or it was put
         * back. Only when DESTROY is stuck on a display that still holds a task
         * is it false; that task is first moved to the main screen (what a
         * normal release would do), and the caller must keep the display if
         * even that fails.
         */
        fun setDestroyOnRelease(context: Context, displayId: Int): ReleaseMode {
            val setup = destroySetup()
            if (setup.failure != null) return setup.failure
            return applyDestroyMode(context, displayId, setup.wm!!, setup.set!!)
        }

        private class DestroySetup(val wm: Any?, val set: Method?, val failure: ReleaseMode?)

        private fun destroySetup(): DestroySetup {
            val wm = try {
                windowManager()
            } catch (expected: Throwable) {
                return DestroySetup(
                    null, null,
                    ReleaseMode(true, "release mode unchanged (no window manager: ${expected.javaClass.simpleName})")
                )
            }
            val set = wm.javaClass.methods.firstOrNull {
                it.name == "setRemoveContentMode" && it.parameterTypes.size == 2
            }
            return DestroySetup(
                wm, set,
                if (set == null) {
                    ReleaseMode(true, "release mode unchanged (no setRemoveContentMode on this Android build)")
                } else null
            )
        }

        private fun applyDestroyMode(context: Context, displayId: Int, wm: Any, set: Method): ReleaseMode {
            val destroy = removeContentMode("REMOVE_CONTENT_MODE_DESTROY", 2)
            val failed = setRemoveMode(wm, set, displayId, destroy)
            if (failed != null) return failed
            val left = tasksLeftOn(context, displayId)
            return if (left != 0) {
                undoDestroyMode(context, displayId, wm, set, left)
            } else {
                readBackDestroyMode(wm, displayId, destroy)
            }
        }

        private fun setRemoveMode(wm: Any, set: Method, displayId: Int, mode: Int): ReleaseMode? = try {
            set.invoke(wm, displayId, mode)
            null
        } catch (expected: Throwable) {
            val c = (expected as? InvocationTargetException)?.targetException ?: expected
            ReleaseMode(
                true,
                "release mode unchanged (refused: ${c.javaClass.simpleName}: ${c.message})"
                    .take(SNAPSHOT_ERROR_CHARS)
            )
        }

        private fun undoDestroyMode(
            context: Context, displayId: Int, wm: Any, set: Method, left: Int?
        ): ReleaseMode {
            return try {
                set.invoke(wm, displayId, removeContentMode("REMOVE_CONTENT_MODE_UNDEFINED", 0))
                ReleaseMode(
                    true, "release mode DESTROY not used (${left ?: "unreadable"} task(s) on the display; put back)"
                )
            } catch (expected: Throwable) {
                val c = (expected as? InvocationTargetException)?.targetException ?: expected
                // DESTROY is stuck: move what is there to the main screen
                // ourselves, as a normal release would, before anything
                // releases this display.
                val rescue = moveTasksToMainScreen(context, displayId)
                val after = tasksLeftOn(context, displayId)
                ReleaseMode(
                    after == 0,
                    "release mode DESTROY stuck (putting it back failed: ${c.javaClass.simpleName}); $rescue; " +
                        "${after ?: "unreadable"} task(s) left on the display"
                )
            }
        }

        private fun readBackDestroyMode(wm: Any, displayId: Int, destroy: Int): ReleaseMode {
            val now = try {
                wm.javaClass.methods.firstOrNull { it.name == "getRemoveContentMode" && it.parameterTypes.size == 1 }
                    ?.invoke(wm, displayId)
            } catch (_: Throwable) {
                null
            }
            return ReleaseMode(true, when (now) {
                null -> "release mode DESTROY (not read back)"
                destroy -> "release mode DESTROY"
                else -> "release mode DESTROY set, but it reads back $now"
            })
        }

        /**
         * Tasks other than a launcher on [displayId]; null when unreadable. A
         * task whose display cannot be read counts as on it (never "empty" by
         * mistake: DESTROY would close it).
         */
        private fun tasksLeftOn(context: Context, displayId: Int): Int? =
            tasksOfAllOrNull(context)?.count {
                val d = intField(it, "displayId")
                (d == null || d == displayId) && !isHome(it)
            }

        /** Moves every non-launcher task on [displayId] to the main screen (moveRootTaskToDisplay). */
        private fun moveTasksToMainScreen(context: Context, displayId: Int): String {
            val on = tasksOfAllOrNull(context)?.filter { intField(it, "displayId") == displayId && !isHome(it) }
            if (on.isNullOrEmpty()) {
                return if (on == null) "tasks unreadable, nothing moved" else "nothing to move"
            }
            return moveTasksWithTool(on, moveTaskTool())
        }

        private class MoveTaskTool(val atm: Any?, val move: Method?, val error: String?)

        private fun moveTaskTool(): MoveTaskTool {
            val atm = try {
                activityTaskManager()
            } catch (expected: Throwable) {
                return MoveTaskTool(null, null, "nothing moved (${expected.javaClass.simpleName})")
            }
            val m = atm.javaClass.methods.firstOrNull {
                it.name == "moveRootTaskToDisplay" && it.parameterTypes.size == 2
            }
            return MoveTaskTool(atm, m, if (m == null) "nothing moved (no moveRootTaskToDisplay)" else null)
        }

        private fun moveTasksWithTool(on: List<ActivityManager.RunningTaskInfo>, tool: MoveTaskTool): String {
            if (tool.error != null) return tool.error
            val atm = tool.atm!!
            val m = tool.move!!
            val out = ArrayList<String>()
            for (t in on) {
                val parent = intField(t, "parentTaskId")
                val root = if (parent != null && parent > 0) parent else t.taskId
                out += try {
                    m.invoke(atm, root, Display.DEFAULT_DISPLAY)
                    "moved ${t.taskId}"
                } catch (expected: Throwable) {
                    val c = (expected as? InvocationTargetException)?.targetException ?: expected
                    "${t.taskId} not moved (${c.javaClass.simpleName})"
                }
            }
            return out.joinToString(", ")
        }

        /** A hidden WindowManager.REMOVE_CONTENT_MODE_* constant, else its AOSP value. */
        private fun removeContentMode(name: String, aospValue: Int): Int = try {
            android.view.WindowManager::class.java.getField(name).getInt(null)
        } catch (_: Throwable) {
            aospValue
        }

        /** Reads a hidden int field off a task info parcel, or null. */
        private fun intField(info: Any, name: String): Int? = try {
            val f = info.javaClass.getField(name)
            (f.get(info) as Int).takeIf { it != -1 }
        } catch (_: Throwable) {
            null
        }

        /** Reads a hidden boolean field off a task info parcel, or null. */
        private fun boolField(info: Any, name: String): Boolean? = try {
            info.javaClass.getField(name).get(info) as Boolean
        } catch (_: Throwable) {
            null
        }

        /**
         * Diagnosis: the windows on [displayId] (from dumpsys window windows) as
         * one compact line each - name, type, frame, visible. Tells what draws
         * over an app on a bubble display (a system bar, a letterbox) and
         * whether the app's own window covers the whole display.
         */
        private fun runBoundedCommand(argv: Array<String>, timeoutSec: Long): String {
            var process: Process? = null
            return try {
                val p = ProcessBuilder(argv.asList()).start()
                process = p
                try { p.outputStream.close() } catch (_: Exception) {}
                val out = StringBuffer()
                val outThread = startAuxStdout(p, out)
                val errThread = startAuxStderr(p)
                val finished = p.waitFor(timeoutSec, java.util.concurrent.TimeUnit.SECONDS)
                if (!finished) {
                    p.destroyForcibly()
                    try { p.inputStream.close() } catch (_: Exception) {}
                    try { p.errorStream.close() } catch (_: Exception) {}
                }
                outThread.join(READER_JOIN_MS)
                errThread.join(READER_JOIN_MS)
                val result = out.toString()
                if (!finished && result.isEmpty()) error("timed out after ${timeoutSec}s")
                result
            } finally {
                process?.let { p ->
                    try { p.inputStream.close() } catch (_: Exception) {}
                    try { p.errorStream.close() } catch (_: Exception) {}
                    try { p.outputStream.close() } catch (_: Exception) {}
                    if (p.isAlive) p.destroyForcibly()
                }
            }
        }

        private fun startAuxStdout(p: Process, out: StringBuffer): Thread = Thread({
            try {
                p.inputStream.bufferedReader().use { r ->
                    var line: String?
                    while (r.readLine().also { line = it } != null) {
                        out.append(line).append('\n')
                    }
                }
            } catch (_: Exception) {
            }
        }, "acthelper-stdout").apply {
            isDaemon = true
            start()
        }

        private fun startAuxStderr(p: Process): Thread = Thread({
            try {
                p.errorStream.use { es ->
                    val buf = ByteArray(READ_BUFFER_BYTES)
                    while (es.read(buf) != -1) {
                        // discard
                    }
                }
            } catch (_: Exception) {
            }
        }, "acthelper-stderr").apply {
            isDaemon = true
            start()
        }

        fun describeDisplayWindows(displayId: Int): String {
            val out = try {
                runBoundedCommand(arrayOf("dumpsys", "window", "windows"), timeoutSec = 15L)
            } catch (expected: Exception) {
                return "dumpsys failed: ${expected.javaClass.simpleName}: ${expected.message}"
            }
            val header = Regex("""^\s*Window #\d+ Window\{\w+ u\d+ (.+?)\}:\s*$""")
            val found = ArrayList<String>()
            var name: String? = null
            var block = StringBuilder()
            fun flush() {
                val n = name ?: return
                val line = formatWindowBlock(n, block.toString(), displayId)
                if (line != null) found += line
            }
            for (line in out.lineSequence()) {
                val h = header.find(line)
                if (h != null) {
                    flush()
                    name = h.groupValues[1]
                    block = StringBuilder()
                } else if (name != null) {
                    block.append(line).append('\n')
                }
            }
            flush()
            return if (found.isEmpty()) "no windows found on display $displayId"
            else found.joinToString("; ").take(WINDOWS_TEXT_CHARS)
        }

        private fun formatWindowBlock(n: String, b: String, displayId: Int): String? {
            val disp = Regex("""mDisplayId=(\d+)""").find(b)?.groupValues?.get(1)?.toIntOrNull()
            if (disp != displayId) return null
            val ty = Regex("""\bty=(\w+)""").find(b)?.groupValues?.get(1) ?: "?"
            val frame = Regex("""\bframe=(\[-?\d+,-?\d+\]\[-?\d+,-?\d+\])""").find(b)?.groupValues?.get(1)
                ?: Regex("""mFrame=(\[-?\d+,-?\d+\]\[-?\d+,-?\d+\])""").find(b)?.groupValues?.get(1) ?: "?"
            val vis = Regex("""isVisible=(true|false)""").find(b)?.groupValues?.get(1)
                ?: Regex("""mViewVisibility=0x(\w+)""").find(b)?.groupValues?.get(1)?.let {
                    if (it == "0") "true" else "false"
                } ?: "?"
            return "${n.substringAfterLast('/')} [$ty] $frame visible=$vis"
        }

        fun removePackageTask(context: Context, pkg: String?) {
            if (pkg.isNullOrEmpty()) return
            val atm = activityTaskManager()
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val recent = am.getRecentTasks(
                MAX_RECENT_TASKS,
                ActivityManager.RECENT_WITH_EXCLUDED
            )

            val removeTask = atm.javaClass.getMethod("removeTask", Int::class.javaPrimitiveType)
            for (info in recent) {
                val matches = info.baseActivity?.packageName == pkg ||
                    info.baseIntent.component?.packageName == pkg ||
                    info.baseIntent.`package` == pkg
                if (matches) {
                    removeTask.invoke(atm, info.taskId)
                }
            }
        }


    }

}
