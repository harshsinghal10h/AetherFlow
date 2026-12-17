package dev.aetherflow.launcher

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.*
import android.media.session.*
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow

class AetherAccessibilityService : AccessibilityService() {
    companion object {
        var current: AetherAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        current = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        current = null
        super.onDestroy()
    }
}

data class NoticeSnapshot(
    val items: List<StatusBarNotification> = emptyList(),
    val channels: Map<String, NoticeChannel> = emptyMap(),
)

class AetherNotificationListener : NotificationListenerService() {
    companion object {
        val updates = MutableStateFlow(NoticeSnapshot())
        var service: AetherNotificationListener? = null
            private set
    }

    override fun onListenerConnected() {
        service = this
        refresh()
    }

    override fun onListenerDisconnected() {
        service = null
        updates.value = NoticeSnapshot()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        refresh()
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap) {
        if (service === this) publish(updates.value.items, rankingMap)
    }

    private fun publish(active: List<StatusBarNotification>, rankings: RankingMap?) {
        val info = mutableMapOf<String, NoticeChannel>()
        for (item in active) {
            val rank = Ranking()
            if (rankings?.getRanking(item.key, rank) == true) {
                val label = rank.channel?.name?.toString()?.take(60).orEmpty()
                info[item.key] = NoticeChannel(rank.importance, label)
            }
        }
        updates.value = NoticeSnapshot(active, info)
    }

    private fun refresh() {
        val active =
            runCatching {
                    activeNotifications
                        .filter {
                            (it.isClearable || it.isOngoing) &&
                                it.notification.visibility != Notification.VISIBILITY_SECRET &&
                                it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
                        }
                        .filter { it.notification.category != Notification.CATEGORY_SERVICE }
                        .sortedByDescending { it.postTime }
                }
                .getOrDefault(emptyList())
        publish(active, runCatching { currentRanking }.getOrNull())
    }
}

class MediaSessionBridge(context: Context, private val h: Hub) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val name = ComponentName(context, AetherNotificationListener::class.java)
    private val callback =
        object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                h.mediaRevision++
            }

            override fun onMetadataChanged(metadata: android.media.MediaMetadata?) {
                h.mediaRevision++
            }

            override fun onSessionDestroyed() {
                choose(emptyList())
            }
        }
    private val listener =
        MediaSessionManager.OnActiveSessionsChangedListener { choose(it.orEmpty()) }

    private fun choose(all: List<MediaController>) {
        h.controller?.unregisterCallback(callback)
        h.controller =
            all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: all.firstOrNull()
        h.controller?.registerCallback(callback)
        h.mediaRevision++
    }

    fun start() {
        runCatching {
                manager.addOnActiveSessionsChangedListener(listener, name)
                choose(manager.getActiveSessions(name))
            }
            .onFailure { choose(emptyList()) }
    }

    fun stop() {
        runCatching { manager.removeOnActiveSessionsChangedListener(listener) }
        choose(emptyList())
    }
}
