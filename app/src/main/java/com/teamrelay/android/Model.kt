package com.teamrelay.android

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
data class User(
    val id: String, val name: String, val bio: String = "", val city: String = "",
    val zone: String = "UTC", val avatar: String = "", val following: List<String> = emptyList()
) {
    val firstName get() = name.substringBefore(' ')
    val location get() = city.ifBlank { zone.substringAfterLast('/').replace('_', ' ') }
    fun local(now: Long) = Instant.ofEpochMilli(now).atZone(runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.of("UTC")))
    fun clock(now: Long): String = local(now).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
}

@Serializable data class Media(val url: String, val video: Boolean = false)
@Serializable data class Comment(val id: String, val author: String, val text: String, val created: Long)
@Serializable data class Post(
    val id: String, val author: String, val kind: String, val text: String,
    val media: List<Media>, val created: Long, val likes: List<String> = emptyList(),
    val comments: List<Comment> = emptyList()
)
@Serializable data class Message(
    val id: String, val from: String, val to: String, val text: String, val postId: String,
    val created: Long, val read: Boolean = false, val media: List<Media> = emptyList()
) {
    fun peer(me: String) = if (me == from) to else from
}

const val DAY_MS = 86_400_000L

@Serializable data class SocialState(
    val me: String, val users: List<User>, val posts: List<Post>, val saved: List<String> = emptyList(),
    val blocked: List<String> = emptyList(), val messages: List<Message> = emptyList(),
    val reports: Map<String, String> = emptyMap()
) {
    fun user(id: String) = users.find { it.id == id } ?: User(id, "Unavailable")
    val self get() = user(me)
    val colleagues get() = users.filter { it.id != me && it.id !in blocked }
    fun visible(now: Long): SocialState {
        val entries = posts.filter { it.author !in blocked && (it.kind != "story" || now - it.created < DAY_MS) }
            .map { p -> p.copy(likes = p.likes - blocked.toSet(), comments = p.comments.filter { it.author !in blocked }) }
        val ids = entries.mapTo(hashSetOf()) { it.id }
        return copy(posts = entries, saved = saved.filter { it in ids },
            messages = messages.filter { it.peer(me) !in blocked && (it.from == me || it.created <= now) &&
                (it.postId in ids || it.text.isNotBlank() || it.media.isNotEmpty()) }
                .map { if (it.postId.isNotEmpty() && it.postId !in ids) it.copy(postId = "") else it })
    }
    fun stories() = posts.filter { it.kind == "story" }.groupBy { it.author }
        .entries.sortedByDescending { it.key == me }.flatMap { it.value.sortedBy(Post::created) }
}

@Serializable data class Action(
    val op: String, val id: String = "", val on: Boolean = false, val text: String = "",
    val postId: String = "", val commentId: String = "", val kind: String = "",
    val media: List<Media> = emptyList(), val name: String = "", val city: String = "",
    val zone: String = "", val bio: String = "", val avatar: String = "", val sendAt: Long = 0
)

fun age(instant: Long, now: Long): String {
    val mins = (now - instant) / 60_000
    return when {
        mins < 1 -> "now"
        mins < 60 -> "${mins}m"
        mins < 1440 -> "${mins / 60}h"
        mins < 10080 -> "${mins / 1440}d"
        else -> Instant.ofEpochMilli(instant).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d"))
    }
}

private fun List<String>.toggle(id: String, on: Boolean) = if (on) listOf(id) + (this - id) else this - id

/** Offline mode keeps an independent local graph. The server validates every live mutation. */
fun SocialState.applyDemo(a: Action, now: Long): SocialState {
    fun uuid() = UUID.randomUUID().toString()
    fun updatePosts(change: (Post) -> Post): SocialState =
        copy(posts = posts.map { if (it.id == a.id) change(it) else it })
    val current = posts.find { it.id == a.id }
    return when (a.op) {
        "profile" -> copy(users = users.map {
            if (it.id == me) it.copy(name = a.name, bio = a.bio, city = a.city, zone = a.zone, avatar = a.avatar) else it
        })
        "publish" -> {
            require(a.text.isNotBlank() || a.media.isNotEmpty())
            require(a.kind in listOf("clip", "post", "story") && a.media.size <= if (a.kind == "post") 10 else 1)
            require(a.kind != "clip" || a.media.singleOrNull()?.video == true)
            copy(posts = listOf(Post(uuid(), me, a.kind, a.text, a.media, now)) + posts)
        }
        "edit" -> updatePosts { if (it.author == me) it.copy(text = a.text) else it }
        "delete" -> if (current?.author == me) copy(posts = posts - current, saved = saved - a.id) else this
        "like" -> updatePosts { it.copy(likes = it.likes.toggle(me, a.on)) }
        "save" -> copy(saved = saved.toggle(a.id, a.on))
        "follow" -> copy(users = users.map { if (it.id == me) it.copy(following = it.following.toggle(a.id, a.on)) else it })
        "block" -> copy(messages = messages.filterNot { a.on && it.peer(me) == a.id && it.created > now }, blocked = blocked.toggle(a.id, a.on), users = users.map {
            when {
                !a.on -> it
                it.id == me -> it.copy(following = it.following - a.id)
                it.id == a.id -> it.copy(following = it.following - me)
                else -> it
            }
        })
        "comment" -> updatePosts { it.copy(comments = it.comments + Comment(uuid(), me, a.text, now)) }
        "deleteComment" -> updatePosts { p ->
            p.copy(comments = p.comments.filterNot { it.id == a.commentId && (me == p.author || it.author == me) })
        }
        "message" -> {
            require(a.sendAt == 0L || (a.sendAt > now && a.sendAt <= now + 7 * DAY_MS))
            copy(messages = messages + Message(uuid(), me, a.id, a.text, a.postId, a.sendAt.takeIf { it > 0 } ?: now, media = a.media))
        }
        "cancel" -> copy(messages = messages.filterNot { it.id == a.id && it.from == me && it.created > now })
        "read" -> copy(messages = messages.map { if (it.from == a.id && it.created <= now) it.copy(read = true) else it })
        "report" -> copy(reports = reports + (a.id to a.text))
        else -> error("Unknown action")
    }
}
