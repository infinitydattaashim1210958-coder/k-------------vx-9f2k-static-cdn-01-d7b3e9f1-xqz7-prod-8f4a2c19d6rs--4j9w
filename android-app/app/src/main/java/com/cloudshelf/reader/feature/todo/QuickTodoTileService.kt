package com.cloudshelf.reader.feature.todo

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.cloudshelf.reader.R

/**
 * Quick Settings tile that opens CloudShelf's floating [QuickTodoActivity] card over any app,
 * collapsing the notification shade cleanly on click.
 */
class QuickTodoTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.state = Tile.STATE_INACTIVE
        tile.label = getString(R.string.quick_todo_tile)
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { openQuickTodo() }
        } else {
            openQuickTodo()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openQuickTodo() {
        val intent = Intent(this, QuickTodoActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
