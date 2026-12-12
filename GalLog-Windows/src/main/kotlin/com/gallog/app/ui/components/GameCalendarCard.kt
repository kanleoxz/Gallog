package com.gallog.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.CalendarEvent
import com.gallog.app.data.CalendarEventType
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleBlue
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import java.util.Calendar
import java.util.Locale

@Composable
fun GameCalendarCard(
    games: List<GameEntry>,
    scopeKey: String = "all",
    onGameClick: (String) -> Unit = {}
) {
    val events = remember(games) { GameDomainLogic.buildCalendarEvents(games) }
    val eventsByDate = remember(events) { events.groupBy { it.date } }
    val activeMonthCounts = remember(events) {
        events.groupingBy { it.date.substring(0, 7) }
            .eachCount()
            .entries
            .sortedByDescending { it.key }
            .map { it.key to it.value }
    }

    val todayCal = remember { Calendar.getInstance() }
    val todayYear = todayCal.get(Calendar.YEAR)
    val todayMonth = todayCal.get(Calendar.MONTH) + 1
    val todayDay = todayCal.get(Calendar.DAY_OF_MONTH)
    val todayIso = remember(todayYear, todayMonth, todayDay) {
        String.format(Locale.US, "%04d-%02d-%02d", todayYear, todayMonth, todayDay)
    }
    val currentMonthKey = remember(todayYear, todayMonth) {
        String.format(Locale.US, "%04d-%02d", todayYear, todayMonth)
    }

    // Default to current month if it has events, else the latest month with records
    val initialYm = remember(scopeKey, activeMonthCounts) {
        val chosen = if (activeMonthCounts.any { it.first == currentMonthKey } || activeMonthCounts.isEmpty()) {
            currentMonthKey
        } else {
            activeMonthCounts.first().first
        }
        val parts = chosen.split("-")
        (parts.getOrNull(0)?.toIntOrNull() ?: todayYear) to (parts.getOrNull(1)?.toIntOrNull() ?: todayMonth)
    }

    var year by remember(scopeKey, initialYm) { mutableIntStateOf(initialYm.first) }
    var month by remember(scopeKey, initialYm) { mutableIntStateOf(initialYm.second) }
    var selectedDate by remember(scopeKey) { mutableStateOf<String?>(null) }

    val displayedMonthKey = String.format(Locale.US, "%04d-%02d", year, month)
    val monthEvents = remember(events, displayedMonthKey) {
        events.filter { it.date.startsWith(displayedMonthKey) }
    }

    val firstDayOfWeekOffset: Int
    val daysInMonth: Int
    remember(year, month) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val offset = cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY // 0=Sun..6=Sat
        val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        offset to maxDays
    }.also { (off, maxD) ->
        firstDayOfWeekOffset = off
        daysInMonth = maxD
    }

    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "游戏日历",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (displayedMonthKey != currentMonthKey) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                year = todayYear
                                month = todayMonth
                                selectedDate = null
                            }
                    ) {
                        Text(
                            text = "回到本月",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Month Navigation Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        if (month == 1) {
                            year -= 1
                            month = 12
                        } else {
                            month -= 1
                        }
                        selectedDate = null
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上个月")
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${year}年 ${month}月",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val mGameCleared = monthEvents.count { it.type == CalendarEventType.GAME_CLEARED }
                    val mRouteCleared = monthEvents.count { it.type == CalendarEventType.ROUTE_CLEARED }
                    Text(
                        text = if (monthEvents.isEmpty()) {
                            "本月暂无记录"
                        } else {
                            "通关 $mGameCleared 部 · 角色线 $mRouteCleared 条 · 共 ${monthEvents.size} 条记录"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = {
                        if (month == 12) {
                            year += 1
                            month = 1
                        } else {
                            month += 1
                        }
                        selectedDate = null
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "下个月")
                }
            }

            // Active-Month Quick Jump Chips
            if (activeMonthCounts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(activeMonthCounts.take(12)) { (ymKey, count) ->
                        val active = ymKey == displayedMonthKey
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val parts = ymKey.split("-")
                                    year = parts.getOrNull(0)?.toIntOrNull() ?: year
                                    month = parts.getOrNull(1)?.toIntOrNull() ?: month
                                    selectedDate = null
                                }
                        ) {
                            Text(
                                text = "$ymKey ($count)",
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Weekday Header
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("日", "一", "二", "三", "四", "五", "六").forEach { wd ->
                    Text(
                        text = wd,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Calendar Grid (up to 6 rows x 7 columns)
            val totalCells = firstDayOfWeekOffset + daysInMonth
            val rows = (totalCells + 6) / 7
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (r in 0 until rows) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (c in 0 until 7) {
                            val cellIndex = r * 7 + c
                            val dayNum = cellIndex - firstDayOfWeekOffset + 1
                            if (dayNum !in 1..daysInMonth) {
                                Spacer(modifier = Modifier.weight(1f).height(42.dp))
                            } else {
                                val dateIso = String.format(Locale.US, "%04d-%02d-%02d", year, month, dayNum)
                                val dayEvents = eventsByDate[dateIso].orEmpty()
                                val isToday = dateIso == todayIso
                                val isSelected = dateIso == selectedDate
                                val hasGameCleared = dayEvents.any { it.type == CalendarEventType.GAME_CLEARED }
                                val hasRouteCleared = dayEvents.any { it.type == CalendarEventType.ROUTE_CLEARED }
                                val hasStarted = dayEvents.any { it.type == CalendarEventType.GAME_STARTED }
                                val hasPlaySession = dayEvents.any { it.type == CalendarEventType.PLAY_SESSION }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            when {
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                dayEvents.isNotEmpty() -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .then(
                                            if (isToday && !isSelected) {
                                                Modifier.border(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                                    RoundedCornerShape(10.dp)
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable {
                                            selectedDate = if (selectedDate == dateIso) null else dateIso
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = dayNum.toString(),
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected || dayEvents.isNotEmpty() || isToday) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            },
                                            color = when {
                                                isSelected -> MaterialTheme.colorScheme.onPrimary
                                                isToday -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            if (hasGameCleared) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) Color.White else GoogleGreen)
                                                )
                                            }
                                            if (hasRouteCleared) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) Color.White else GoogleBlue)
                                                )
                                            }
                                            if (hasStarted) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) Color.White else GoogleAmber)
                                                )
                                            }
                                            if (hasPlaySession) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) Color.White else GoogleRed)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Legend Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CalendarLegendDot(GoogleGreen, "游戏通关")
                CalendarLegendDot(GoogleBlue, "角色线通关")
                CalendarLegendDot(GoogleAmber, "开始游玩")
                CalendarLegendDot(GoogleRed, "游玩计时")
            }

            val shownEvents = if (selectedDate != null) {
                eventsByDate[selectedDate].orEmpty()
            } else {
                monthEvents
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (selectedDate != null) "$selectedDate 记录" else "${month}月 游玩通关时间线",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (selectedDate != null) {
                    Text(
                        text = "查看全月",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { selectedDate = null }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (shownEvents.isEmpty()) {
                Text(
                    text = if (selectedDate != null) {
                        "该日暂无游玩或通关记录"
                    } else {
                        "本月暂无日期记录，在作品详情页勾选通关角色线或完成作品后会自动记录到日历中。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shownEvents.take(12).forEach { ev ->
                        CalendarEventRow(event = ev, onClick = { onGameClick(ev.gameId) })
                    }
                    if (shownEvents.size > 12) {
                        Text(
                            text = "另有 ${shownEvents.size - 12} 条记录，点击具体日期可单独查看",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CalendarEventRow(
    event: CalendarEvent,
    onClick: () -> Unit
) {
    val accent = when (event.type) {
        CalendarEventType.GAME_CLEARED -> GoogleGreen
        CalendarEventType.ROUTE_CLEARED -> GoogleBlue
        CalendarEventType.GAME_STARTED -> GoogleAmber
        CalendarEventType.PLAY_SESSION -> GoogleRed
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = event.date.substring(5), // MM-dd
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(42.dp)
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = accent.copy(alpha = 0.14f)
            ) {
                Text(
                    text = event.type.label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.gameTitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = when (event.type) {
                    CalendarEventType.ROUTE_CLEARED -> "通关角色：${event.detail}"
                    CalendarEventType.GAME_CLEARED -> event.detail
                    CalendarEventType.GAME_STARTED -> if (event.brand.isNotBlank()) event.brand else "开坑留念"
                    CalendarEventType.PLAY_SESSION -> "当日累计游玩：${event.detail}"
                }
                Text(
                    text = sub,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
