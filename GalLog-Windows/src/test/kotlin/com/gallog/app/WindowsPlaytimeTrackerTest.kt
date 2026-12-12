package com.gallog.app

import com.gallog.app.data.CalendarEventType
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.PlaySession
import com.gallog.desktop.platform.ProcessMatcher
import com.gallog.desktop.platform.RunningProcessInfo
import com.gallog.desktop.platform.WindowsPlaytimeTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsPlaytimeTrackerTest {

    @Test
    fun processMatcher_matchesByProcessNameExactPathAndFolderFallback() {
        val game = GameEntry(
            id = "g1",
            title = "苍之彼方的四重奏",
            executablePath = "D:/Games/Aokana/Launcher.exe",
            processName = ""
        )

        val exactProcs = listOf(
            RunningProcessInfo(100L, "C:\\Windows\\System32\\svchost.exe", "svchost.exe"),
            RunningProcessInfo(200L, "D:\\Games\\Aokana\\Launcher.exe", "Launcher.exe")
        )
        assertEquals(200L, ProcessMatcher.findMatchingProcess(game, exactProcs)?.pid)

        // Multi-stage launcher handed off to real engine inside same directory
        val handoffProcs = listOf(
            RunningProcessInfo(300L, "D:\\Games\\Aokana\\unins000.exe", "unins000.exe"),
            RunningProcessInfo(301L, "D:\\Games\\Aokana\\BGI.exe", "BGI.exe")
        )
        assertNull(ProcessMatcher.findMatchingProcess(game, handoffProcs, allowFolderFallback = false))
        assertEquals(301L, ProcessMatcher.findMatchingProcess(game, handoffProcs, allowFolderFallback = true)?.pid)

        // Explicit processName override matches without .exe suffix
        val overrideGame = game.copy(processName = "SiglusEngine")
        val engineProcs = listOf(
            RunningProcessInfo(400L, "E:\\VN\\SiglusEngine.exe", "SiglusEngine.exe")
        )
        assertEquals(400L, ProcessMatcher.findMatchingProcess(overrideGame, engineProcs)?.pid)

        // Quoted launch arguments tokenizer
        assertEquals(
            listOf("-windowed", "C:\\My Path\\data.xp3", "--lang=zh"),
            ProcessMatcher.tokenizeArgs("""-windowed "C:\My Path\data.xp3" --lang=zh""")
        )
    }

    @Test
    fun tracker_autoDetectsAppliesExitGracePeriodAndRecordsPlaySession() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var fakeNow = 1_700_000_000_000L
            var fakeProcesses = emptyList<RunningProcessInfo>()
            val recorded = mutableListOf<Pair<String, PlaySession>>()

            val boundGame = GameEntry(
                id = "g-aokana",
                title = "苍之彼方的四重奏",
                status = GameStatus.WISHLIST,
                playHours = 1.0f,
                executablePath = "D:\\Games\\Aokana\\aokana.exe"
            )

            val tracker = WindowsPlaytimeTracker(
                scope = scope,
                gamesProvider = { listOf(boundGame) },
                autoTrackEnabledProvider = { true },
                onSessionFinalized = { gid, sess -> recorded.add(gid to sess) },
                processProvider = { fakeProcesses },
                clock = { fakeNow }
            )

            // 1. No matching process -> idle
            tracker.pollOnce()
            assertNull(tracker.activeSession.value)

            // 2. Game starts -> auto-tracking begins
            fakeProcesses = listOf(RunningProcessInfo(555L, "D:\\Games\\Aokana\\aokana.exe", "aokana.exe"))
            tracker.pollOnce()
            assertNotNull(tracker.activeSession.value)
            assertEquals("g-aokana", tracker.activeSession.value?.gameId)

            // 3. Play for 45 minutes (2700s), then game exits
            fakeNow += 2_700_000L
            fakeProcesses = emptyList()

            // First miss falls within 6-second grace period -> still active
            tracker.pollOnce()
            assertNotNull(tracker.activeSession.value)
            assertTrue(recorded.isEmpty())

            // Second miss finalizes and saves session
            fakeNow += 3_000L
            tracker.pollOnce()
            assertNull(tracker.activeSession.value)
            assertEquals(1, recorded.size)
            val (savedId, session) = recorded.first()
            assertEquals("g-aokana", savedId)
            assertEquals(2703L, session.durationSeconds)

            // Verify domain application updates playHours, transitions WISHLIST -> PLAYING, and adds calendar event
            val updated = GameDomainLogic.applyRecordedPlaySession(boundGame, session)
            assertEquals(GameStatus.PLAYING, updated.status)
            assertEquals(1.8f, updated.playHours, 0.01f)
            assertEquals(1, updated.playSessions.size)
            val calEvents = GameDomainLogic.buildCalendarEvents(listOf(updated))
            assertTrue(calEvents.any { it.type == CalendarEventType.PLAY_SESSION && it.detail == "45分钟" })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun tracker_manualTimerPauseAndResumeExcludesPausedDuration() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var fakeNow = 1_700_000_000_000L
            val recorded = mutableListOf<PlaySession>()
            val game = GameEntry(id = "g-manual", title = "千恋*万花")

            val tracker = WindowsPlaytimeTracker(
                scope = scope,
                gamesProvider = { listOf(game) },
                autoTrackEnabledProvider = { false },
                onSessionFinalized = { _, s -> recorded.add(s) },
                processProvider = { emptyList() },
                clock = { fakeNow }
            )

            tracker.startManualTimer(game)
            fakeNow += 60_000L // +60s active
            tracker.togglePause()
            fakeNow += 300_000L // +300s paused (must NOT count)
            tracker.togglePause()
            fakeNow += 120_000L // +120s active

            val saved = tracker.stopAndSave()
            assertNotNull(saved)
            assertEquals(180L, saved!!.durationSeconds)
            assertEquals(1, recorded.size)
            assertEquals("00:03:00", GameDomainLogic.formatTimerClock(saved.durationSeconds))
        } finally {
            scope.cancel()
        }
    }
}
