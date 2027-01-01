package dev.grumb13.hinter.bubble

import android.view.Display

/**
 * Lab 7b: reads why a bubble display shows nothing from three dumpsys texts.
 * Diagnosis for the black panel (log 12/12 08:01: "placed ... but drew
 * nothing", the app's window invisible, the system bars visible): that is
 * the signature of a display Android has turned off.
 *
 * - `dumpsys window displays`: each display is "Display: mDisplayId=N", later
 *   "mSleeping=<b> mAllSleepTokens=[{"<tag>", acquire at ...}]"
 *   (DisplayContent.java:4146-4147). A non-default display that is OFF holds
 *   the "Display-off" token (DisplayContent.java:6539-6541); its apps sleep.
 * - `dumpsys display`: "Logical Displays:" lists "Display N:" with
 *   mPrimaryDisplayDevice=<name>(<uniqueId>), mIsEnabled, mBaseDisplayInfo
 *   (", state X") and mDisplayGroupId (LogicalDisplay.java:1282-1302);
 *   "Display Groups:" lists "Group G:" with one "Display N <device>" line per
 *   member (DisplayGroup.java:135-144); "Display Devices:" has one
 *   "DisplayDeviceInfo{...}" line per device followed by its dump, for a
 *   virtual display mDisplayState and mStopped (VirtualDisplayAdapter.java:597-605).
 * - `dumpsys power`: "mWakefulness=<global>" and, under "Display Group User
 *   Activity:", "displayGroupId=G" followed by userActivitySummary and
 *   lastUserActivityTime per power group.
 *
 * Everything returns short text for one log line; a missing part says so.
 */
object DisplayDiag {

    private val windowDisplayLine = Regex("Display: mDisplayId=(\\d+)")
    private val sleepTag = Regex("\\{\"([^\"]*)\"")
    private val powerFields = listOf("userActivitySummary=", "lastUserActivityTime=", "mWakeLockSummary=")
    private val stateWord = Regex("\\bstate (\\w+)")
    private val logicalHeader = Regex("^\\s*Display (\\d+):\\s*$")
    private val groupHeader = Regex("^(\\s*)Group (\\d+):\\s*$")
    private val groupMember = Regex("^\\s*Display (\\d+)\\b")

    /** Display.STATE_* as text (Display.stateToString is hidden). */
    fun stateName(state: Int): String = when (state) {
        0 -> "UNKNOWN"
        1 -> "OFF"
        2 -> "ON"
        Display.STATE_DOZE -> "DOZE"
        Display.STATE_DOZE_SUSPEND -> "DOZE_SUSPEND"
        Display.STATE_VR -> "VR"
        Display.STATE_ON_SUSPEND -> "ON_SUSPEND"
        else -> "state $state"
    }

    /** "sleeping=true, tokens=[Display-off]" for [displayId]; "display N not found". */
    fun sleep(windowDump: String, displayId: Int): String {
        var current = -1
        for (line in windowDump.lineSequence()) {
            val d = windowDisplayLine.find(line)
            val t = line.trim()
            if (d != null) {
                current = d.groupValues[1].toInt()
            } else if (current == displayId && t.startsWith("mSleeping=")) {
                val sleeping = t.removePrefix("mSleeping=").substringBefore(' ')
                val tokens = t.substringAfter("mAllSleepTokens=", "")
                val tags = sleepTag.findAll(tokens).map { it.groupValues[1] }.toList()
                return "sleeping=$sleeping, " + if (tags.isEmpty()) "no sleep tokens" else "tokens=$tags"
            }
        }
        return "display $displayId not found"
    }

    /** What `dumpsys display` says about [displayId]: one display, its group and its device. */
    data class DisplayInfo(
        val groupId: Int?,
        val groupName: String?,
        val enabled: String?,
        val state: String?,
        val uniqueId: String?,
        val groupDisplays: List<Int>,
        val deviceState: String?,
        val deviceDisplayState: String?,
        val deviceStopped: String?,
    ) {
        fun text(displayId: Int): String = buildString {
            append("group ${groupId ?: "?"}")
            if (!groupName.isNullOrEmpty() && groupName != "null") append(" '$groupName'")
            val others = groupDisplays.filter { it != displayId }
            append(if (others.isEmpty()) " (alone)" else " (shared with $others)")
            append(", enabled=${enabled ?: "?"}, state ${state ?: "?"}")
            append("; device: state ${deviceState ?: "?"}")
            deviceDisplayState?.let { append(", mDisplayState=$it") }
            deviceStopped?.let { append(", mStopped=$it") }
        }
    }

    /** Null when [displayId] is not among the logical displays. */
    fun display(displayDump: String, displayId: Int): DisplayInfo? {
        val lines = displayDump.lines()
        val own = logicalLines(lines, displayId) ?: return null
        fun field(name: String) = own.lastOrNull { it.startsWith("$name=") }?.removePrefix("$name=")
        val groupId = field("mDisplayGroupId")?.toIntOrNull()
        val uniqueId = own.lastOrNull { it.startsWith("mPrimaryDisplayDevice=") && '(' in it && it.endsWith(")") }
            ?.substringAfterLast('(')?.removeSuffix(")")
        val (deviceState, deviceDisplayState, deviceStopped) = deviceFields(lines, uniqueId)
        return DisplayInfo(
            groupId,
            field("mDisplayGroupName"),
            field("mIsEnabled"),
            own.lastOrNull { it.startsWith("mBaseDisplayInfo=") }?.let { stateWord.find(it)?.groupValues?.get(1) },
            uniqueId,
            groupId?.let { groupMembers(lines, it) } ?: emptyList(),
            deviceState, deviceDisplayState, deviceStopped
        )
    }

    /** The trimmed lines under [displayId]'s own header in the "Logical Displays" part; null without one. */
    private fun logicalLines(lines: List<String>, displayId: Int): List<String>? {
        val start = lines.indexOfFirst { it.trim().startsWith("Logical Displays:") }
        if (start < 0) return null
        val part = lines.drop(start + 1).takeWhile { !it.trim().startsWith("Display Groups:") }
        val at = part.indexOfFirst { logicalHeader.find(it)?.groupValues?.get(1)?.toInt() == displayId }
        return if (at < 0) null
        else part.drop(at + 1).takeWhile { logicalHeader.find(it) == null }.map { it.trim() }
    }

    private fun groupMembers(lines: List<String>, groupId: Int): List<Int> {
        val start = lines.indexOfFirst { it.trim().startsWith("Display Groups:") }
        if (start < 0) return emptyList()
        val part = lines.drop(start + 1).filter { it.isNotBlank() }
        val at = part.indexOfFirst { groupHeader.find(it)?.groupValues?.get(2)?.toInt() == groupId }
        return if (at < 0) emptyList() else {
            val indent = indentOf(part[at])
            part.drop(at + 1).takeWhile { indentOf(it) > indent }
                .mapNotNull { groupMember.find(it)?.groupValues?.get(1)?.toInt() }
        }
    }

    private fun indentOf(line: String) = line.length - line.trimStart().length

    /** state, mDisplayState and mStopped of the device with [uniqueId] (nulls when not found). */
    private fun deviceFields(lines: List<String>, uniqueId: String?): Array<String?> {
        val none = arrayOf<String?>(null, null, null)
        val at = if (uniqueId == null) -1
        else lines.indexOfFirst { it.contains("DisplayDeviceInfo{") && it.contains("uniqueId=\"$uniqueId\"") }
        if (at < 0) return none
        val state = stateWord.find(lines[at])?.groupValues?.get(1)
        var displayState: String? = null
        var stopped: String? = null
        for (i in at + 1 until lines.size) {
            val t = lines[i].trim()
            if (t.contains("DisplayDeviceInfo{") || t.startsWith("Logical Displays:")) break
            if (displayState == null && t.startsWith("mDisplayState=")) displayState = t.removePrefix("mDisplayState=")
            if (stopped == null && t.startsWith("mStopped=")) stopped = t.removePrefix("mStopped=")
        }
        return arrayOf(state, displayState, stopped)
    }

    private val activityDisplayLine = Regex("Display #(\\d+)")
    private val resumedPackage = Regex("u\\d+ ([\\w.]+)/")

    /**
     * The resumed app of [displayId] from `dumpsys activity activities`, the
     * same rule as RootService.getTopAppOnDisplay (first mResumedActivity: /
     * topResumedActivity= line in its "Display #N" section); null = none.
     */
    fun resumed(activityDump: String, displayId: Int): String? {
        var current = -1
        for (line in activityDump.lineSequence()) {
            activityDisplayLine.find(line)?.let { current = it.groupValues[1].toInt() }
            if (current != displayId) continue
            if (line.contains("mResumedActivity:") || line.contains("topResumedActivity=")) {
                resumedPackage.find(line)?.let { return it.groupValues[1] }
            }
        }
        return null
    }

    /** "device Awake; group 3: userActivitySummary=0x0, lastUserActivityTime=-1m2s" (parts that are missing say so). */
    fun power(powerDump: String, groupId: Int?): String {
        val lines = powerDump.lines()
        val global = lines.firstOrNull { it.trim().startsWith("mWakefulness=") }?.trim()?.removePrefix("mWakefulness=")
        val sb = StringBuilder("device ${global ?: "?"}")
        if (groupId == null) return sb.toString()
        val at = lines.indexOfFirst { it.trim() == "displayGroupId=$groupId" }
        val fields = if (at < 0) null else collectPowerFields(lines, at)
        return if (fields == null) sb.append("; group $groupId not in dumpsys power").toString()
        else sb.append("; group $groupId: ").append(fields.joinToString(", ").ifEmpty { "no fields" }).toString()
    }

    private fun collectPowerFields(lines: List<String>, at: Int): ArrayList<String> {
        val fields = ArrayList<String>()
        for (i in at + 1 until lines.size) {
            val t = lines[i].trim()
            if (t.startsWith("displayGroupId=") || t.isEmpty() || !t.contains('=')) break
            if (powerFields.any { t.startsWith(it) } || t.contains("akefulness")) fields += t
        }
        return fields
    }
}
