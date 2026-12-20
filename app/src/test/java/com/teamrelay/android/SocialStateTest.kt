package com.teamrelay.android

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialStateTest {
    private val now = Instant.parse("2026-03-08T10:00:00Z").toEpochMilli()
    private val me = User("a", "Alex", following = listOf("b"))
    private val ben = User("b", "Ben", following = listOf("a"))
    private val cyan = User("c", "Cyan")
    private val photo = Media("file:///demo/one.jpg")
    private val video = Media("file:///demo/clip.mp4", video = true)
    private val original = Post("p", ben.id, "post", "First update", listOf(photo), now - DAY_MS)
    private val base = SocialState(me.id, listOf(me, ben, cyan), listOf(original))

    private fun SocialState.act(action: Action) = applyDemo(action, now)

    @Test fun publishPreservesCarouselOrderAndOnlyTheAuthorCanEditAndRemove() {
        val carousel = List(10) { Media("file:///demo/$it.jpg") }.reversed()
        val published = base.act(Action("publish", kind = "post", media = carousel))
        val mine = published.posts.first()
        assertEquals(me.id, mine.author)
        assertEquals(carousel, mine.media)
        assertEquals(now, mine.created)
        assertEquals(listOf(original), base.posts)
        assertEquals(published, published.act(Action("edit", original.id, text = "Replacement")))
        assertEquals(published, published.act(Action("delete", original.id)))

        val edited = published.act(Action("edit", mine.id, text = "New caption"))
        assertEquals(mine.copy(text = "New caption"), edited.posts.first())
        val removed = edited.act(Action("save", mine.id, on = true)).act(Action("delete", mine.id))
        assertEquals(listOf(original), removed.posts)
        assertTrue(removed.saved.isEmpty())
    }

    @Test fun publishAcceptsTextStoriesAndSingleVideoClipsAndRejectsInvalidFormats() {
        val story = base.act(Action("publish", kind = "story", text = "Good morning"))
        assertEquals("Good morning", story.stories().single().text)
        val clipped = story.act(Action("publish", kind = "clip", media = listOf(video)))
        assertEquals("clip", clipped.posts.first().kind)
        assertNotEquals(story.posts.first().id, clipped.posts.first().id)
        val invalid = listOf(
            Action("publish", kind = "post", text = "   "),
            Action("publish", kind = "post", media = List(11) { photo }),
            Action("publish", kind = "unknown", text = "Update"),
            Action("publish", kind = "story", media = listOf(photo, video)),
            Action("publish", kind = "clip", text = "Missing video"),
            Action("publish", kind = "clip", media = listOf(photo)),
            Action("publish", kind = "clip", media = listOf(video, video)),
        )
        invalid.forEach { action ->
            assertThrows("Accepted invalid action $action", IllegalArgumentException::class.java) { base.act(action) }
        }
    }

    @Test fun storyExpiryDropsStaleSavesAndSharesWithoutLosingMessageText() {
        val story = original.copy(id = "story", kind = "story", created = now)
        val shared = Message("m1", me.id, ben.id, "", story.id, now)
        val reply = Message("m2", ben.id, me.id, "Let's meet tomorrow", story.id, now)
        val state = base.copy(
            posts = listOf(story, original), saved = listOf(story.id, original.id),
            messages = listOf(shared, reply),
        )
        assertEquals(state, state.visible(now + DAY_MS - 1))
        val expired = state.visible(now + DAY_MS)
        assertEquals(listOf(original), expired.posts)
        assertEquals(listOf(original.id), expired.saved)
        assertEquals(listOf(reply.copy(postId = "")), expired.messages)
        assertEquals(expired, expired.visible(now + DAY_MS))
    }

    @Test fun storiesKeepTheCurrentUserFirstAndPlayOldestFirstWithinEachAuthor() {
        fun story(id: String, author: User, minutesAgo: Int) =
            original.copy(id = id, author = author.id, kind = "story", created = now - minutesAgo * 60_000L)
        val feed = base.copy(posts = listOf(
            story("new-b", ben, 1), story("new-a", me, 2), original, story("only-c", cyan, 3),
            story("old-a", me, 4), story("old-b", ben, 5),
        ))
        assertEquals(listOf("old-a", "new-a", "old-b", "new-b", "only-c"), feed.stories().map { it.id })
    }

    @Test fun likesSavesAndFollowsAreIdempotent() {
        val changes = listOf(
            Action("like", original.id, on = true),
            Action("save", original.id, on = true),
            Action("follow", cyan.id, on = true),
        )
        val active = changes.fold(base) { state, change -> state.act(change).act(change) }
        assertEquals(listOf(me.id), active.posts.single().likes)
        assertEquals(listOf(original.id), active.saved)
        assertEquals(listOf(cyan.id, ben.id), active.self.following)
        assertEquals(base, changes.fold(active) { state, change -> state.act(change.copy(on = false)) })
    }

    @Test fun onlyCommentOrPostAuthorsCanDeleteAComment() {
        val commented = base.act(Action("comment", original.id, text = "Count me in"))
        val mine = commented.posts.single().comments.single()
        assertEquals(me.id, mine.author)
        val remove = Action("deleteComment", original.id, commentId = mine.id)
        assertEquals(commented.copy(me = cyan.id), commented.copy(me = cyan.id).act(remove))
        assertEquals(base.copy(me = ben.id), commented.copy(me = ben.id).act(remove))
        assertEquals(base, commented.act(remove))
    }

    @Test fun blockingFiltersBothDirectionsAndUnblockingDoesNotRestoreFollows() {
        val thirdParty = original.copy(
            id = "c-post", author = cyan.id, likes = listOf(ben.id, me.id),
            comments = listOf(Comment("b1", ben.id, "Here", now)),
        )
        val incoming = Message("incoming", ben.id, me.id, "Hello", "", now)
        val outgoing = Message("outgoing", me.id, ben.id, "Hey", "", now)
        val shared = Message("shared", cyan.id, me.id, "", original.id, now)
        val other = Message("other", me.id, cyan.id, "Still here", "", now)
        val state = base.copy(
            posts = listOf(thirdParty, original), saved = listOf(original.id),
            messages = listOf(incoming, outgoing, shared, other),
        )
        val blocked = state.act(Action("block", ben.id, on = true))
        val snapshot = blocked.visible(now)
        assertEquals(listOf(cyan), snapshot.colleagues)
        assertTrue(snapshot.saved.isEmpty())
        assertEquals(listOf(other), snapshot.messages)
        assertEquals(listOf(me.id), snapshot.posts.single().likes)
        assertTrue(snapshot.posts.single().comments.isEmpty())

        val restored = blocked.act(Action("block", ben.id, on = false)).visible(now)
        assertEquals(state.messages, restored.messages)
        assertEquals(state.posts, restored.posts)
        assertFalse(ben.id in restored.self.following)
        assertFalse(me.id in restored.user(ben.id).following)
    }

    @Test fun readingAConversationOnlyMarksIncomingMessagesFromThatPerson() {
        val incoming = Message("m1", ben.id, me.id, "Hello", "", now)
        val other = incoming.copy(id = "m2", from = cyan.id)
        val sent = base.copy(messages = listOf(incoming, other))
            .act(Action("message", ben.id, text = "Here it is", postId = original.id))
        val outgoing = sent.messages.last()
        assertEquals(me.id, outgoing.from)
        assertEquals(ben.id, outgoing.peer(me.id))
        assertEquals(original.id, outgoing.postId)
        assertEquals(listOf(incoming.copy(read = true), other, outgoing), sent.act(Action("read", ben.id)).messages)
    }

    @Test fun updatingMyProfileAndReportingAPostLeaveOtherAccountsAlone() {
        val profile = Action("profile", name = "Alex W", city = "Pune", zone = "Asia/Kolkata",
            avatar = photo.url, bio = "On the trails")
        val state = base.act(profile).act(Action("report", original.id, text = "Review this"))
        assertEquals(me.copy(name = profile.name, city = profile.city, zone = profile.zone,
            avatar = profile.avatar, bio = profile.bio), state.self)
        assertEquals(base.colleagues, state.colleagues)
        assertEquals(mapOf(original.id to "Review this"), state.reports)
    }
}
