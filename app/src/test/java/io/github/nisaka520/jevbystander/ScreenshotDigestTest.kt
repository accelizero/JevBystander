package io.github.nisaka520.jevbystander

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenshotDigestTest {
    private val title = RawLine("测试联系人", 440, 150, 640, 195)
    private val question = RawLine("周六下午有空吗", 164, 440, 465, 491)
    private val reply = RawLine("我三点之后有空", 575, 600, 900, 650)

    @Test fun keepsChatSidesAndDropsTimestampAndInputChrome() {
        val lines = listOf(title, question, reply,
            RawLine("17:29", 482, 520, 598, 555), RawLine("输入消息", 164, 2245, 370, 2290))
        val result = ScreenshotDigest.build(lines, 1080, 2400)
        assertEquals("测试联系人", result?.title)
        assertEquals(listOf(ScreenMsg(false, question.text), ScreenMsg(true, reply.text)), result?.msgs)
        assertEquals(question.text, result?.latestPeerMessage()?.text)
    }

    @Test fun sendsTheDefaultRelationshipAndThreeMessagesBeforeTheLatestPeerMessage() {
        val digest = Digest("测试联系人", listOf(
            ScreenMsg(false, "周五有空吗"),
            ScreenMsg(true, "下午可以"),
            ScreenMsg(false, "我们在咖啡店见"),
            ScreenMsg(true, "没问题"),
            ScreenMsg(false, "我到了"),
            ScreenMsg(true, "我马上来")
        ))
        val state = Json.obj(Json.parse(digest.state()))
        assertEquals("普通朋友", state["关系"])
        assertEquals("未知", state["对方性别"])
        assertEquals("单聊", state["会话类型"])
        assertEquals(listOf("我：下午可以", "对方：我们在咖啡店见", "我：没问题"), state["最近对话"])
        assertEquals("我到了", state["待分析消息"])
    }

    @Test fun keepsWrappedPeerTextInOneMessage() {
        val continued = RawLine("我们在咖啡店见", 165, 507, 485, 555)
        val nextBubble = question.copy(text = "你觉得呢", top = 640, bottom = 680)
        val result = ScreenshotDigest.build(listOf(title, question, continued, nextBubble), 1080, 2400)
        assertEquals(listOf("周六下午有空吗\n我们在咖啡店见", "你觉得呢"), result?.msgs?.map { it.text })
    }

    @Test fun rejectsEmptyAndOwnOnlyScreenshots() {
        assertNull(ScreenshotDigest.build(emptyList(), 1080, 2400))
        assertNull(ScreenshotDigest.build(listOf(title, reply), 1080, 2400))
    }

    @Test fun removesAnOcrBorderMarkAtTheStartOfABubble() {
        val markedQuestion = question.copy(text = "|周六下午有空吗")
        val result = ScreenshotDigest.build(listOf(title, markedQuestion), 1080, 2400)
        assertEquals(question.text, result?.latestPeerMessage()?.text)
    }

    @Test fun skipsGroupChatsAndScreenshotsWithKeyboard() {
        val group = title.copy(text = "测试群（12）")
        assertNull(ScreenshotDigest.build(listOf(group, question), 1080, 2400))
        val keyboard = RawLine("Q W E R T Y U I O P", 62, 1740, 1010, 1780)
        assertNull(ScreenshotDigest.build(listOf(title, question, keyboard), 1080, 2400))
    }
}
