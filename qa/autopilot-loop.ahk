#Requires AutoHotkey v2.0
#SingleInstance Force

; VINDA Autopilot Loop -- AutoHotKey v2
;
; Every 10 minutes: activates Cursor, sends "sigue" to the chat, returns
; to whatever window you were using. Cursor flashes for ~1 second.
;
; HOW TO USE:
;   1. Open a new chat in Cursor (auto mode), type "autopilot", send it.
;   2. Double-click this file (or use start-autopilot.bat).
;   3. Walk away. Runs for up to MAX_HOURS.
;   4. To stop: Ctrl+Shift+F11, or right-click AHK tray icon -> Exit.

INTERVAL_MS := 600000  ; 10 minutes
MAX_HOURS := 9

; ---

startTime := A_TickCount
maxMs := MAX_HOURS * 3600000
sendCount := 0

TrayTip("Autopilot Loop active -- " MAX_HOURS "h max, every " Round(INTERVAL_MS / 60000) " min", "VINDA")

SetTimer(SendContinue, INTERVAL_MS)

^+F11:: {
    SetTimer(SendContinue, 0)
    TrayTip("Autopilot Loop stopped", "VINDA")
    ExitApp()
}

SendContinue() {
    global startTime, maxMs, sendCount, INTERVAL_MS

    elapsed := A_TickCount - startTime
    if (elapsed >= maxMs) {
        SetTimer(SendContinue, 0)
        TrayTip("Autopilot Loop finished -- " sendCount " sends", "VINDA")
        return
    }

    cursorHwnd := WinExist("ahk_exe Cursor.exe")
    if (!cursorHwnd) {
        cursorHwnd := WinExist("VINDA")
    }
    if (!cursorHwnd) {
        return
    }

    ; Remember current window so we can switch back
    prevHwnd := WinGetID("A")

    ; Bring Cursor to front (reliable key sending requires active window)
    WinActivate(cursorHwnd)
    WinWaitActive(cursorHwnd,, 3)

    ; Small pause to let Cursor fully activate
    Sleep(300)

    ; Focus the chat input with Ctrl+L (works reliably with active window)
    SendInput("^l")
    Sleep(500)

    ; Now type into the chat input
    SendInput("sigue{Enter}")

    ; Wait a moment, then go back to previous window
    Sleep(500)
    if (prevHwnd && WinExist("ahk_id " prevHwnd)) {
        WinActivate(prevHwnd)
    }

    sendCount++
    hoursLeft := Round((maxMs - elapsed) / 3600000, 1)
    TrayTip("Sent #" sendCount " -- " hoursLeft "h remaining", "VINDA")
}
