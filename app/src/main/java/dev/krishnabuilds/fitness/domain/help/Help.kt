package dev.krishnabuilds.fitness.domain.help

import java.time.LocalDate

/** One question and its answer. */
data class HelpItem(val question: String, val answer: String)

data class HelpTopic(val id: String, val emoji: String, val title: String, val items: List<HelpItem>)

/** A short note about what changed, newest first in [ChangeLog.entries]. */
data class ChangeLogEntry(val day: LocalDate, val title: String, val points: List<String>)

/**
 * The Help screen's content: short answers about how the app works, grouped by area.
 * Plain text, offline, and kept beside the code so it changes with the features.
 */
object Help {
    val topics: List<HelpTopic> = listOf(
        HelpTopic(
            "start", "👋", "Getting started",
            listOf(
                HelpItem(
                    "What does the app do?",
                    "It makes meal and workout plans for each profile, and tracks water, weight, measurements, mood, sleep and progress photos. Everything stays on this phone.",
                ),
                HelpItem(
                    "Where are the settings?",
                    "Tap the gear on Today, or your avatar at the top right of Meals, Workout or Journal. Profiles, reminders, AI, backup and units are all there.",
                ),
                HelpItem(
                    "Where are help and the health guides?",
                    "Tap the ? at the top right of any tab, next to settings. Health guides are at the top, then what's new and these answers. The guides are on the Journal too.",
                ),
                HelpItem(
                    "Can more than one person use it?",
                    "Yes. Add a profile for each person in Settings, then tap a profile to make it active. Plans, logs and photos are kept apart.",
                ),
                HelpItem("Can I see the welcome tour again?", "Settings → Replay the welcome tour."),
            ),
        ),
        HelpTopic(
            "weight", "⚖️", "Weight & measurements",
            listOf(
                HelpItem(
                    "Why does my weight show a trend line?",
                    "Day-to-day weight swings with water, salt and food in your stomach. The trend smooths those out, so it shows real change. Weigh in a few mornings a week, after the toilet and before eating.",
                ),
                HelpItem(
                    "How do I log waist, chest and other measurements?",
                    "Journal → Measurements → Measure. Fill in any you like; waist matters most. The \"How to measure\" button shows where to put the tape for each one.",
                ),
                HelpItem(
                    "How often should I measure?",
                    "Every 2 weeks, in the morning before eating. Measurements change slowly, so measuring more often mostly shows noise.",
                ),
                HelpItem(
                    "My weight is flat but my waist is down. Is that bad?",
                    "No, that's usually good. It often means you're losing fat and keeping or building muscle. The weekly check-in takes this into account.",
                ),
                HelpItem("Where are all my measurements and their charts?", "Journal → Measurements → All & trends. Pick a measure above the chart to see it over time."),
            ),
        ),
        HelpTopic(
            "units", "🔒", "Units & privacy",
            listOf(
                HelpItem(
                    "Why can't I see my actual weight?",
                    "By default the app shows only what you've gained or lost, so nobody glancing at your phone sees the numbers. Tap the eye on a chart, or turn on Settings → Units & privacy → Show actual numbers.",
                ),
                HelpItem(
                    "What do the charts show when numbers are hidden?",
                    "The change since the first point on the chart: 0 is where you started, and −2 means 2 down since then.",
                ),
                HelpItem(
                    "How do I switch to pounds, inches or feet?",
                    "Settings → Units & privacy. Weight can be kg or lb, measurements cm or in, and height cm or feet and inches. Switching doesn't change anything you've logged.",
                ),
                HelpItem("Does the weight on workouts change too?", "Not yet: weights you lift stay in kg for now."),
            ),
        ),
        HelpTopic(
            "meals", "🍽️", "Meals",
            listOf(
                HelpItem(
                    "How are meal plans made?",
                    "With AI set up, Claude writes a week of meals around your profile, diet and the foods you like. Without it, the app builds plans from its own recipes. Either way, foods you exclude are checked in the app, not only asked for.",
                ),
                HelpItem("Can I swap a meal I don't fancy?", "Yes. Open the meal and tap Swap. You can also tell the AI in your own words what to change."),
                HelpItem("I have a nutritionist's plan. Can I use it?", "Yes. Enter it on the Meals tab (Edit nutritionist plan), item by item, or paste it in. The AI only changes it when you ask, and shows every change before it's saved."),
                HelpItem("Where's the shopping list?", "Meals → Grocery list. It adds up the week's ingredients."),
            ),
        ),
        HelpTopic(
            "workouts", "🏋️", "Workouts, yoga & breathing",
            listOf(
                HelpItem("How do I start a workout?", "Workout tab → Start workout. The player counts sets and rest, and the voice coach can read moves out loud."),
                HelpItem("Not sure how to do a move?", "Every move has an animated figure and a short line on what it's good for."),
                HelpItem("Where are yoga and breathing?", "On the Workout tab, in the Yoga & breathe card."),
            ),
        ),
        HelpTopic(
            "checkin", "📅", "Weekly check-in",
            listOf(
                HelpItem(
                    "What is the weekly check-in?",
                    "Each Monday the app looks at last week's weight trend, meals, workouts, sleep and mood, and suggests whether your calories should change.",
                ),
                HelpItem("Will it change my calories by itself?", "Never. Nothing changes until you tap Apply, and changes are small and kept within safe limits."),
                HelpItem("It says \"not enough data\".", "It needs weigh-ins spread over about two weeks. Log your weight a few mornings a week."),
            ),
        ),
        HelpTopic(
            "photos", "📸", "Progress photos",
            listOf(
                HelpItem("How often should I take photos?", "Every 2 weeks, same place, same light, same time of day. The app reminds you when a set is due."),
                HelpItem("Who can see my photos?", "Only you, on this phone. They're kept inside the app, not in your gallery."),
                HelpItem("Can I compare two dates?", "Journal → Photos → Compare."),
            ),
        ),
        HelpTopic(
            "ai", "✨", "AI setup",
            listOf(
                HelpItem("Do I need AI?", "No. Without it the app makes built-in plans. AI makes plans fitted to you, and can change them when you ask."),
                HelpItem(
                    "How do I connect it?",
                    "Settings → AI. Either paste your own Anthropic API key, or paste an invite link from whoever runs your shared proxy.",
                ),
                HelpItem("What does it cost?", "On the default model, a week of plans costs about a cent. Set a monthly spend limit on your Anthropic account."),
            ),
        ),
        HelpTopic(
            "reminders", "🔔", "Reminders",
            listOf(
                HelpItem("How do I set reminders?", "Settings → Set up reminders. Pick water, meals, workout and journal nudges, and quiet hours."),
                HelpItem(
                    "My reminders don't arrive.",
                    "Some phones stop apps in the background to save battery. The battery guide in Reminders shows what to change for your phone.",
                ),
            ),
        ),
        HelpTopic(
            "steps", "👟", "Steps",
            listOf(
                HelpItem(
                    "How do I see my steps?",
                    "Settings → Steps, then turn it on for your profile and allow steps in Health Connect. The Steps card appears on Today. Phones without Health Connect don't show the setting.",
                ),
                HelpItem(
                    "My Samsung Health steps don't show.",
                    "In Samsung Health, open Settings → Health Connect and let it share steps. Fitbit, Google Fit and Garmin Connect have the same switch in their own settings.",
                ),
                HelpItem(
                    "Why can only one profile show steps?",
                    "Health Connect holds one person's steps: whoever carries this phone or wears the watch. Turning steps on for a profile moves them from the other one.",
                ),
            ),
        ),
        HelpTopic(
            "backup", "💾", "Backup & your data",
            listOf(
                HelpItem("Where is my data kept?", "Only on this phone. Nothing is sent anywhere except plan requests to the AI, if you set it up."),
                HelpItem(
                    "How do I move to a new phone?",
                    "Settings → Backup → Export, and keep the file somewhere safe. On the new phone, Restore it. Restoring replaces everything on that phone.",
                ),
            ),
        ),
    )

    /** Topics with only the questions that match [query]; all of them when it's blank. */
    fun search(query: String): List<HelpTopic> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return topics
        return topics.mapNotNull { t ->
            val inTitle = words.all { it in t.title.lowercase() }
            val items = if (inTitle) t.items else t.items.filter { i -> "${i.question} ${i.answer}".lowercase().let { text -> words.all { it in text } } }
            if (items.isEmpty()) null else t.copy(items = items)
        }
    }
}

/** What's new, newest first. Add an entry when a release brings something people will notice. */
object ChangeLog {
    val entries: List<ChangeLogEntry> = listOf(
        ChangeLogEntry(
            LocalDate.of(2026, 11, 30), "Steps from Health Connect",
            listOf(
                "Today shows your steps, last week's daily average and a bar for each of the last 7 days, from Samsung Health, Fitbit, Google Fit or your watch.",
                "Turn it on in Settings → Steps. Phones without Health Connect work as before.",
            ),
        ),
        ChangeLogEntry(
            LocalDate.of(2026, 11, 30), "Measurements, units and privacy",
            listOf(
                "Waist and chest on the Journal, with Measure right there.",
                "Weight and measurements show only what you've gained or lost, until you tap the eye.",
                "Units: kg or lb, cm or in, and height in feet and inches.",
                "Help, health guides and what's new behind the ? at the top of every tab.",
            ),
        ),
        ChangeLogEntry(
            LocalDate.of(2026, 11, 29), "Yoga, breathing and your own AI key",
            listOf(
                "Yoga sessions and guided breathing on the Workout tab.",
                "Use your own AI key, or built-in plans with no AI at all.",
                "A welcome tour for new phones.",
            ),
        ),
        ChangeLogEntry(
            LocalDate.of(2026, 11, 29), "Body, cycle and health guides",
            listOf(
                "Body measurements with BMI, waist ÷ height and suggestions.",
                "Cycle tracking, and a Sunday review of your week.",
                "Short health guides with sources, in Journal.",
                "Like or dislike foods, and repeat last week's meals or workouts.",
            ),
        ),
        ChangeLogEntry(
            LocalDate.of(2026, 11, 29), "Journal, check-ins and backup",
            listOf(
                "Journal with a weight trend, mood, sleep and progress photos.",
                "A weekly check-in that suggests calorie changes.",
                "Reminders for water, meals, workouts and the journal.",
                "Backup and restore.",
            ),
        ),
        ChangeLogEntry(
            LocalDate.of(2026, 11, 28), "First version",
            listOf(
                "Profiles, daily targets and water.",
                "Meal plans with swaps, recipes and a grocery list.",
                "Workout plans with 123 moves and a session player.",
            ),
        ),
    )
}
