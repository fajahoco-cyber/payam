package ir.fanavaran.payamyar

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * سرویس شناسایی صفحه تماس.
 * خودش کاری نمی‌کند؛ فقط وقتی تماس آزمایشی در جریان است، CallTestService از آن می‌خواهد صفحه را بخواند.
 */
class CallScreenService : AccessibilityService() {

    companion object {
        var instance: CallScreenService? = null
            private set

        private val TIMER = Regex("^(\\d{1,2}:)?\\d{1,2}:\\d{2}$")
        private val SPEAKER_WORDS = listOf("speaker", "بلندگو", "اسپیکر")
    }

    class Scan(val dump: String, val timer: String?, val packages: Set<String>)

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    private fun isPhonePackage(p: String) =
        p.contains("incallui") || p.contains("dialer") || p.contains("telecom")

    private fun phoneRoots(): List<AccessibilityNodeInfo> {
        val roots = windows.mapNotNull { it.root }.toMutableList()
        if (roots.isEmpty()) rootInActiveWindow?.let { roots.add(it) }
        return roots.filter { isPhonePackage(it.packageName?.toString().orEmpty()) }
    }

    private fun walk(n: AccessibilityNodeInfo, depth: Int, visit: (AccessibilityNodeInfo, Int) -> Unit) {
        if (depth > 40) return
        visit(n, depth)
        for (i in 0 until n.childCount) {
            val child = n.getChild(i) ?: continue
            walk(child, depth + 1, visit)
        }
    }

    fun scan(): Scan {
        val out = StringBuilder()
        var timer: String? = null
        val packages = mutableSetOf<String>()
        for (root in phoneRoots()) {
            val pkg = root.packageName.toString()
            packages.add(pkg)
            out.append("[window ").append(pkg).append("]\n")
            walk(root, 0) { n, depth ->
                val text = n.text?.toString().orEmpty()
                val desc = n.contentDescription?.toString().orEmpty()
                val id = n.viewIdResourceName.orEmpty().substringAfter('/')
                if (text.isNotEmpty() || desc.isNotEmpty() || (n.isClickable && id.isNotEmpty())) {
                    out.append(" ".repeat(minOf(depth, 12)))
                        .append(n.className?.toString()?.substringAfterLast('.'))
                        .append(" id=").append(id)
                        .append(" text=").append(text)
                        .append(" desc=").append(desc)
                    if (n.isClickable) out.append(" clickable")
                    if (n.isChecked) out.append(" checked")
                    if (n.isSelected) out.append(" selected")
                    if (!n.isVisibleToUser) out.append(" hidden")
                    out.append('\n')
                }
                // زمان‌سنج فقط از صفحه تماس پذیرفته می‌شود، نه از فهرست تماس‌ها
                val idLooksTimer = id.contains("duration", true) || id.contains("timer", true) || id.contains("elapsed", true)
                if (timer == null && n.isVisibleToUser && (pkg.contains("incallui") || idLooksTimer)) {
                    val t = latinDigits(text).filter { it.isDigit() || it == ':' }
                    if (TIMER.matches(t)) timer = t
                }
            }
        }
        return Scan(out.toString(), timer, packages)
    }

    private fun findSpeaker(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        walk(root, 0) { n, _ ->
            val label = "${n.text ?: ""} ${n.contentDescription ?: ""}".lowercase()
            if (found == null && n.isVisibleToUser && SPEAKER_WORDS.any { label.contains(it) }) found = n
        }
        var node = found
        while (node != null && !node.isClickable) node = node.parent
        return node
    }

    /** در One UI وضعیت دکمه در توضیح آن نوشته می‌شود: «روشن, بلندگو, دکمه». */
    private fun isOn(node: AccessibilityNodeInfo): Boolean {
        val desc = node.contentDescription?.toString().orEmpty().trim()
        return node.isChecked || node.isSelected || desc.startsWith("روشن") || desc.startsWith("On,", true)
    }

    /** وضعیت بلندگو طبق صفحه تماس؛ null یعنی دکمه دیده نشد. */
    fun speakerOn(): Boolean? = phoneRoots().firstNotNullOfOrNull { findSpeaker(it) }?.let { isOn(it) }

    /** دکمه بلندگو را پیدا و فقط اگر خاموش باشد لمس می‌کند. */
    fun clickSpeaker(): String {
        val node = phoneRoots().firstNotNullOfOrNull { findSpeaker(it) }
        if (node != null) {
            if (isOn(node)) return "ALREADY_ON"
            return if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "CLICKED" else "CLICK_FAILED"
        }
        return "NOT_FOUND"
    }
}
