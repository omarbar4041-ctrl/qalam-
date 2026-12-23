package com.qalam.app

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration

/** The way the reader turned the screen with the button; it stays so until the automatic turning is asked back. */
object Turn {
    private fun prefs(c: Context) = c.getSharedPreferences("qalam", Context.MODE_PRIVATE)

    fun wanted(c: Context) = prefs(c).getInt("turn", ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)

    private fun set(a: Activity, way: Int) {
        prefs(a).edit().putInt("turn", way).apply()
        // a recording keeps the screen still until it ends
        if (RecordService.state == RecordState.IDLE) a.requestedOrientation = way
    }

    fun flip(a: Activity) = set(
        a,
        if (a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
    )

    fun free(a: Activity) = set(a, ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
}
