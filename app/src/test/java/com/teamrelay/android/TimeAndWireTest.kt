package com.teamrelay.android

import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeAndWireTest {
    private val moment = Instant.parse("2026-03-08T10:00:00Z").toEpochMilli()

    @Test fun localTimesHandleDaylightSavingAndHalfHourZones() {
        val west = User("a", "Alex", zone = "America/Los_Angeles")
        val india = User("b", "Ben", zone = "Asia/Kolkata")
        assertEquals(ZoneOffset.ofHours(-8), west.local(moment - 1).offset)
        assertEquals(ZoneOffset.ofHours(-7), west.local(moment).offset)
        assertEquals("1:59 AM", west.clock(moment - 1))
        assertEquals("3:00 AM", west.clock(moment))
        assertEquals("3:30 PM", india.clock(moment))
        assertEquals("Los Angeles", west.location)
        assertEquals("10:00 AM", west.copy(zone = "Unavailable").clock(moment))
    }

    @Test fun relativeTimeRespectsUnitBoundariesAndSmallClockSkew() {
        assertEquals("now", age(moment + 5_000, moment))
        assertEquals("now", age(moment - 59_999, moment))
        assertEquals("1m", age(moment - 60_000, moment))
        assertEquals("1h", age(moment - 3_600_000, moment))
        assertEquals("1d", age(moment - DAY_MS, moment))
    }

    @Test fun defaultFalseFlagsAndBlankFieldsAreExplicitOnTheWire() {
        fun fields(action: Action) = wire.parseToJsonElement(wire.encodeToString(action)).jsonObject
        listOf("like", "save", "block", "follow").forEach { op ->
            assertEquals(JsonPrimitive(false), fields(Action(op, "target"))["on"])
        }
        val profile = fields(Action("profile", name = "Alex", zone = "UTC"))
        listOf("bio", "city", "avatar").forEach { assertEquals(JsonPrimitive(""), profile[it]) }
        val publish = fields(Action("publish", kind = "post", media = listOf(Media("/media/photo"))))
        assertEquals(JsonPrimitive(false), publish.getValue("media").jsonArray.single().jsonObject["video"])
        assertEquals(JsonPrimitive(""), publish["text"])
    }

    @Test fun stateAcceptsApiFieldsAndIgnoresFutureAdditions() {
        val payload = """
            {
              "me":"a","users":[
                {"id":"a","name":"Alex","bio":"","city":"","zone":"UTC","avatar":"","following":["b"]},
                {"id":"b","name":"Ben","bio":"","city":"Pune","zone":"Asia/Kolkata","avatar":"/media/p","following":[]}
              ],
              "posts":[{"id":"p","author":"b","kind":"clip","text":"Hi","created":$moment,
                "likes":["a"],"comments":[{"id":"c","author":"a","text":"Nice","created":$moment}],
                "media":[{"url":"/media/v","video":true,"duration":15}]}],
              "saved":["p"],"blocked":[],"messages":[
                {"id":"m","from":"a","to":"b","text":"","postId":"p","created":$moment,"read":true}
              ],"version":2
            }
        """.trimIndent()
        val state = wire.decodeFromString<SocialState>(payload)
        assertEquals(listOf("b"), state.self.following)
        assertEquals("/media/p", state.user("b").avatar)
        assertEquals(Media("/media/v", true), state.posts.single().media.single())
        assertEquals(moment, state.posts.single().comments.single().created)
        assertEquals("p", state.messages.single().postId)
        assertTrue(state.messages.single().read)
        assertTrue(state.reports.isEmpty())
    }

    @Test fun offlineSnapshotRoundTripsWithLocalMutationsAndNoDanglingReferences() {
        val seed = demoState(moment)
        val update = seed.applyDemo(Action("publish", kind = "post", text = "Hello, 東京 👋"), moment)
            .applyDemo(Action("report", seed.posts.first().id, text = "For review"), moment)
        val restored = wire.decodeFromString<SocialState>(wire.encodeToString(update))
        assertEquals(update, restored)
        assertEquals(restored, restored.visible(moment))
        val users = restored.users.map { it.id }.toSet()
        assertTrue(restored.posts.all { post ->
            post.author in users && post.likes.all { it in users } && post.comments.all { it.author in users }
        })
        assertTrue(restored.messages.all { it.from in users && it.to in users })
        assertTrue(restored.users.all { user -> user.following.all { it in users } })
    }
}
