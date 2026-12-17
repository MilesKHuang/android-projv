package com.projv.demo

/** 事件种类，顺序与 projv/sdk.h 的 projv::EventKind 一致（JNI 传的是下标）。 */
enum class EventKind {
    TurnStart, TurnEnd, TextDelta, ThinkingDelta, ToolCall, ToolResult, Diff, Notice,
    Phase, Usage, Error, Task, SquadEvent;

    companion object {
        fun of(code: Int): EventKind = values().getOrElse(code) { Notice }
    }
}

/** 聊天里的一行。 */
data class ChatRow(
    val id: Long,
    val role: String,
    val text: String,
    val name: String = "",
    val calls: List<String> = emptyList(),
)

data class SessionInfo(val path: String, val title: String, val updatedAt: Long)

data class ChatState(
    val rows: List<ChatRow> = emptyList(),
    val streaming: String = "",
    val thinking: String = "",
    val busy: Boolean = false,
    val toolName: String = "",
    val error: String? = null,
    val turnCompletedAt: Long = 0,
)

/** 用户 Todo：goal（层1）+ task（层2），见 design 08 2.3。 */
data class Goal(
    val id: Long,
    val title: String,
    val startDate: String,
    val dueDate: String,
    val status: String,
)

data class Task(
    val id: Long,
    val goalId: Long,
    val title: String,
    val startDate: String,
    val dueDate: String,
    val status: String,
    val scheduled: Boolean,
    val scheduleAt: String,
    val repeat: String,
    val nextFireAt: Long?,
    val doneAt: Long?,
)

/** 好玩的地方：卡片 + 两键反馈。vote: 1 = 赞, -1 = 踩, 0 = 未表态。 */
data class PlaceCard(
    val id: String,
    val name: String,
    val reason: String,
    val price: String = "",
    val tags: List<String> = emptyList(),
    val vote: Int = 0,
    val hours: String = "",
    val address: String = "",
)

data class DailyReport(val name: String, val text: String, val modifiedAt: Long)
