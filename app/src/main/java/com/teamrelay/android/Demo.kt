package com.teamrelay.android

private const val ROOT = "file:///android_asset/demo/"

fun demoState(now: Long): SocialState {
    fun ago(minutes: Int) = now - minutes * 60_000L
    fun user(id: Int, name: String, bio: String, city: String, zone: String, vararg follows: Int) =
        User("$id", name, bio, city, zone, "${ROOT}person$id.jpg", follows.map { "$it" })
    val people = listOf(
        user(0, "Arjun Mehta", "Systems engineer · Building keyboards and hunting for the best filter coffee.", "Bengaluru", "Asia/Kolkata", 1, 2, 3, 6),
        user(1, "Maya Rao", "Design engineer. Find me on a trail or in the ceramics studio.", "Santa Clara", "America/Los_Angeles", 0, 2, 4, 7),
        user(2, "Ethan Chen", "Robotics and night photography.", "Taipei", "Asia/Taipei", 0, 1, 5),
        user(3, "Zuri Miles", "I work on developer tools and make things move.", "London", "Europe/London", 0, 4, 6),
        user(4, "Luca Weber", "Cycling the Alps, one climb at a time.", "Munich", "Europe/Berlin", 6, 1),
        user(5, "Emi Sato", "Creative coding and generative art.", "Tokyo", "Asia/Tokyo", 2, 4, 8),
        user(6, "Omar Nasser", "Research engineer · Always up for a coffee.", "Pune", "Asia/Kolkata", 0, 3, 4),
        user(7, "Sofia Costa", "Workplace design and a very enthusiastic dog.", "Austin", "America/Chicago", 0, 1, 8),
        user(8, "Miles James", "Graphics engineer. Volunteer on weekends.", "Toronto", "America/Toronto", 3, 4, 6)
    )
    fun image(i: Int) = Media("${ROOT}scene$i.jpg")
    fun video(i: Int) = Media("${ROOT}clip$i.mp4", true)
    fun post(id: String, author: Int, mins: Int, text: String, vararg assets: Media,
             kind: String = "post", likes: String = "234", comments: List<Comment> = emptyList()) =
        Post(id, "$author", kind, text, assets.toList(), ago(mins), likes.map { it.toString() }, comments)
    val posts = listOf(
        post("hike", 1, 18, "A few miles, five teammates and one very good sunset. Who’s in for the next one? 🌅  #TrailClub", image(0), image(4),
            likes = "2563784", comments = listOf(
                Comment("a", "2", "That last photo belongs on a postcard!", ago(14)),
                Comment("b", "7", "Count me in for the next one 🙋🏽‍♀️", ago(5)))),
        post("arm", 2, 47, "First clean pick of the day! There’s a hands-on robotics session on Friday. Drop a comment if you’d like to join. #Robotics", image(2), likes = "1385"),
        post("art", 3, 74, "What happens when you wrap 304,000 particles around a knot? #CreativeCoding", video(0), kind = "clip", likes = "1568"),
        post("office", 7, 105, "A little light from Santa Clara for everyone waking up across the Pacific. #CampusLife", image(1), image(7), likes = "102384"),
        post("talk", 4, 130, "Starting a photography circle across time zones. Same prompt, different cities. This week’s theme is reflections. Share yours with #ThroughMyLens", likes = "8172"),
        post("lunch", 6, 190, "Nothing brings a team together quite like a dosa break. #LunchClub", image(3), likes = "12508"),
        post("alps", 4, 380, "Sunrise in the Alps. #ThroughMyLens", image(12), likes = "2761"),
        post("dusk", 5, 480, "A tiny world at dusk, built from curves and layers. #CreativeCoding", video(1), kind = "clip", likes = "482"),
        post("volunteer", 8, 750, "One Saturday, 52 saplings. Thanks to everyone who helped! #GivingBack", image(11)),
        post("keys", 0, 850, "Finished my first keyboard build. Would anyone be up for a lunchtime workshop? #Makers", image(10),
            likes = "31782", comments = listOf(Comment("c", "3", "Yes! Please save me a seat.", ago(35)))),
        post("game", 1, 1010, "Doubles tournament in full swing. #CampusLife", image(8), likes = "8360"),
        post("waves", 8, 1270, "A study in green. #CreativeCoding", video(2), kind = "clip", likes = "5246"),
        post("coffee", 0, 2050, "A little ritual before the first meeting of the day.", image(6), likes = "872"),
        post("s1", 1, 8, "Made it just in time.", image(4), kind = "story"),
        post("s2", 2, 14, "Good evening, Taipei.", image(5), kind = "story"),
        post("s3", 3, 33, "First render!", video(0), kind = "story"),
        post("s4", 4, 41, "6 am, worth it.", image(12), kind = "story"),
        post("s5", 5, 52, "Coffee walk ☕", image(6), kind = "story"),
        post("s6", 7, 66, "My remote teammate.", image(9), kind = "story"),
        post("s7", 6, 124, "What are you all reading this week?", kind = "story"),
        post("s8", 8, 141, "Tree planting crew", image(11), kind = "story")
    )
    return SocialState("0", people, posts.sortedByDescending { it.created }, listOf("office", "alps"),
        messages = listOf(
            Message("m1", "3", "0", "I can send over the notes from our session.", "", ago(380), true),
            Message("m2", "0", "3", "Thank you! I’ll catch up in the morning.", "", ago(375), true),
            Message("m3", "0", "2", "How did the demo go?", "", ago(85), true),
            Message("m4", "2", "0", "It worked! Take a look 🙌", "arm", ago(38)),
            Message("m5", "1", "0", "Can you share the parts list for your keyboard?", "", ago(7))
        ))
}
