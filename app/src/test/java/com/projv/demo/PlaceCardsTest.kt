package com.projv.demo

import com.projv.demo.ui.parsePlaceCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceCardsTest {
    private val reply = "推荐这几家：\n" +
        "- **外滩美术馆** — 安静，适合一个人看展 #安静 #展览 人均¥120\n" +
        "- **小南国**：家常本帮菜 #本帮 #适合家庭 人均¥90\n" +
        "1. 老码头酒吧 - 江景，适合两人 #江景\n" +
        "祝你玩得开心。"

    @Test
    fun parsesBulletCardsInTheThreeCommonShapes() {
        val cards = parsePlaceCards(reply, emptyMap())
        assertEquals(3, cards.size)
        assertEquals("外滩美术馆", cards[0].name)
        assertTrue(cards[0].reason.contains("安静"))
        assertTrue(cards[0].tags.contains("安静"))
        assertTrue(cards[0].tags.contains("展览"))
        assertTrue(cards[0].price.contains("120"))
        assertEquals("小南国", cards[1].name)
        assertTrue(cards[1].tags.contains("本帮"))
        assertEquals("老码头酒吧", cards[2].name)
        assertTrue(cards[2].tags.contains("江景"))
    }

    @Test
    fun aVoteAttachesToTheMatchingCard() {
        val votes = mapOf("外滩美术馆" to PlacesStore.Vote(1, "安静"))
        val cards = parsePlaceCards(reply, votes)
        assertEquals(1, cards.first { it.name == "外滩美术馆" }.vote)
        assertEquals(0, cards.first { it.name == "小南国" }.vote)
    }

    @Test
    fun nonBulletLinesProduceNoCard() {
        assertEquals(0, parsePlaceCards("没有卡片，只有一句话。", emptyMap()).size)
    }

    @Test
    fun parsesTheShapeTheModelActuallyWrites() {
        val text = "推荐三家：\n\n" +
            "1. **作家书店**（巨鹿路 677 号）\n" +
            "上海作协开的，红木书架加皮椅，很有书房气。冰茶 ¥58 可续壶。\n" +
            "标签：文学氛围 · 能坐很久\n\n" +
            "2. **一木家 CafeChezW**（香山路 32 号）\n" +
            "独栋小楼，木质调，适合一个人看书。人均 ¥50-60。\n" +
            "标签：小而安静 · 注意座位\n\n" +
            "要不要我再收窄一下？"
        val cards = parsePlaceCards(text, emptyMap())
        assertEquals(2, cards.size)
        assertEquals("作家书店", cards[0].name)
        assertTrue(cards[0].reason.contains("红木书架"))
        assertTrue(cards[0].tags.containsAll(listOf("文学氛围", "能坐很久")))
        assertTrue(cards[0].price.contains("58"))
        assertEquals("一木家 CafeChezW", cards[1].name)
        assertTrue(cards[1].tags.contains("小而安静"))
    }

    @Test
    fun parsesBoldTitleOnItsOwnLineWithInlineTags() {
        val text = "现在快 10 点半了，先说一句实话：今晚能坐进去看书的，基本都是通宵营业的。\n\n" +
            "**城市不眠书店（金桥店）**\n" +
            "营业时间：24 小时，浦东金海路 18 号天物空间园区内。两层玻璃房子，座位多。人均约 ¥48（大众点评 4.9）。标签：通宵、安静\n" +
            "有一点得提醒：它在金桥，离你定位不近。\n\n" +
            "**177 公益客厅自习室（周家渡）**\n" +
            "洪山路 177 号的一栋三层小楼，有自习室和咖啡。人均便宜。标签：24 小时、性价比\n"
        val cards = parsePlaceCards(text, emptyMap())
        assertEquals(2, cards.size)
        assertEquals("城市不眠书店（金桥店）", cards[0].name)
        assertTrue(cards[0].tags.containsAll(listOf("通宵", "安静")))
        assertTrue(cards[0].price.contains("48"))
        assertTrue(cards[0].reason.contains("营业时间"))
        assertEquals("177 公益客厅自习室（周家渡）", cards[1].name)
        assertTrue(cards[1].tags.contains("性价比"))
    }
}
