package app.focusgate.ui

import android.content.res.Resources
import app.focusgate.R

object DurationFormat {

    private data class Parts(val hours: Int, val minutes: Int, val seconds: Int, val underMinute: Boolean)

    private fun split(ms: Long, roundUp: Boolean): Parts {
        val totalSec = if (roundUp) (ms + 999) / 1000 else ms / 1000
        if (totalSec < 60) return Parts(0, 0, totalSec.toInt(), underMinute = true)
        val totalMin = if (roundUp) (totalSec + 59) / 60 else totalSec / 60
        return Parts((totalMin / 60).toInt(), (totalMin % 60).toInt(), 0, underMinute = false)
    }

    /** Compact form for rows and buttons: "1 h 5 min", "20 min", "45 sec". */
    fun short(res: Resources, ms: Long, roundUp: Boolean = false): String {
        val p = split(ms, roundUp)
        return when {
            p.underMinute -> res.getString(R.string.duration_sec, p.seconds)
            p.hours == 0 -> res.getString(R.string.duration_min, p.minutes)
            p.minutes == 0 -> res.getString(R.string.duration_h, p.hours)
            else -> res.getString(R.string.duration_h_min, p.hours, p.minutes)
        }
    }

    /** Full words for sentences and screen readers: "1 hour 5 minutes", "20 minutes". */
    fun spoken(res: Resources, ms: Long, roundUp: Boolean = false): String {
        val p = split(ms, roundUp)
        if (p.underMinute) return res.getQuantityString(R.plurals.spoken_seconds, p.seconds, p.seconds)
        val parts = buildList {
            if (p.hours > 0) add(res.getQuantityString(R.plurals.spoken_hours, p.hours, p.hours))
            if (p.minutes > 0) add(res.getQuantityString(R.plurals.spoken_minutes, p.minutes, p.minutes))
        }
        return parts.joinToString(" ")
    }
}
