package io.github.nisaka520.jevbystander

/** OCR 识别出的一行文字及其像素坐标。 */
internal data class RawLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX: Float get() = (left + right) / 2f
}

data class ScreenMsg(val mine: Boolean, val text: String)

private val GROUP_SUFFIX = Regex("""[(（]\s*\d+\s*[/／]?\s*\d*\s*[)）]\s*$""")

data class Digest(val title: String, val msgs: List<ScreenMsg>) {
    val isGroup: Boolean get() = GROUP_SUFFIX.containsMatchIn(title.trim())

    fun latestPeerMessage(): ScreenMsg? = msgs.lastOrNull { !it.mine }

    fun state(): String {
        val target = latestPeerMessage() ?: return ""
        val context = msgs.takeWhile { it !== target }.takeLast(3)
            .map { (if (it.mine) "我：" else "对方：") + it.text }
        return Json.write(mapOf(
            "关系" to "普通朋友",
            "对方性别" to "未知",
            "会话类型" to "单聊",
            "最近对话" to context,
            "待分析消息" to target.text
        ))
    }
}

internal object ScreenRules {
    private val TIME_ONLY = Regex("""^[上下晚凌零中]?午?\s*\d{1,2}[:：]\d{2}$""")
    private val DATE_ONLY = Regex("""^(\d{1,2}月\d{1,2}日|\d{4}年\d{1,2}月\d{1,2}日|昨天|今天|星期[一二三四五六日天])(\s+.*)?$""")
    private val SYSTEM_HINTS = listOf(
        "撤回了一条消息", "拍了拍", "以下为新消息", "对方正在输入", "已添加你为朋友",
        "你已添加了", "消息已发出，但被对方拒收", "开启了朋友验证", "转账", "红包",
        "语音通话", "视频通话", "邀请你加入群聊", "加入了群聊", "退出了群聊"
    )

    /** 是否"不是对话正文" */
    fun isNoise(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return true
        if (t.length > 2000) return true                       // 明显是整页文本被合成一行
        if (TIME_ONLY.matches(t) || DATE_ONLY.matches(t)) return true
        if (SYSTEM_HINTS.any { t.contains(it) }) return true
        // 纯符号/纯表情/纯数字（"1"、"。。。"、"😂😂"）没有判读价值
        if (t.none { it.isLetter() }) return true
        if (t.length <= 2 && t.all { !it.isLetterOrDigit() }) return true
        return false
    }

    /** 清掉不可见字符、折叠空白，保留换行结构 */
    fun clean(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when {
                ch == '\u200B' || ch == '\uFEFF' || ch == '\u00A0' -> {}
                ch == '\r' -> {}
                else -> sb.append(ch)
            }
        }
        return sb.toString().split('\n').joinToString("\n") { it.trim() }.trim()
    }

    /**
     * 去重：重叠区域可能识别到同一行文字。
     *
     * ⚠ 只比文本会把"同一句话连发两条"也吃掉，所以必须**同时**比侧别、文本和纵坐标。
     */
    fun dedupeLines(flagged: List<Pair<RawLine, Boolean>>): List<Pair<RawLine, Boolean>> {
        val out = ArrayList<Pair<RawLine, Boolean>>(flagged.size)
        for (cur in flagged) {
            val last = out.lastOrNull()
            if (last != null &&
                last.second == cur.second &&
                last.first.text.trim() == cur.first.text.trim() &&
                Math.abs(last.first.top - cur.first.top) <= 4
            ) continue
            out.add(cur)
        }
        return out
    }
}
