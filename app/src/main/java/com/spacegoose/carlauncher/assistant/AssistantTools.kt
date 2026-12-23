package com.spacegoose.carlauncher.assistant

/** Something Claude can ask the launcher to do, read from one of its tool calls. */
sealed interface AssistantCommand {
    /** [target] is "home", "work", "parked car" or the id of a place from [FindPlaces]. */
    data class Navigate(val target: String, val app: NavApp?) : AssistantCommand
    data class FindPlaces(val query: String) : AssistantCommand
    data object StopNavigation : AssistantCommand
    data class Music(val action: MusicAction) : AssistantCommand
    data class PlayMusic(val query: String) : AssistantCommand
    data class Volume(val percent: Int) : AssistantCommand
    data class Brightness(val percent: Int) : AssistantCommand
    data class OpenApp(val name: String) : AssistantCommand
    data class Show(val screen: AssistantScreen) : AssistantCommand
    data class Call(val who: String) : AssistantCommand
    data object ReadMessages : AssistantCommand
    data class Reply(val sender: String, val text: String) : AssistantCommand
    data object ClearCodes : AssistantCommand
    data class MaintenanceDone(val item: String) : AssistantCommand

    /** These can put another app in front, so they run after everything else Claude asked for at the same time. */
    val mayLeaveDashboard: Boolean get() = this is Navigate || this is OpenApp || this is PlayMusic
}

enum class NavApp(val id: String) { LAUNCHER("launcher"), WAZE("waze"), GOOGLE_MAPS("google_maps") }

enum class MusicAction(val id: String) { PLAY("play"), PAUSE("pause"), NEXT("next"), PREVIOUS("previous") }

enum class AssistantScreen(val id: String) {
    DASHBOARD("dashboard"),
    ENGINE_CODES("engine_codes"),
    LIVE_DATA("live_data"),
    MAINTENANCE("maintenance"),
    NOW_PLAYING("now_playing"),
    ALL_APPS("all_apps"),
    QUICK_CONTROLS("quick_controls"),
    SETTINGS("settings"),
}

/** What came of a command, in words for Claude. */
data class CommandResult(
    val text: String,
    val failed: Boolean = false,
    /** Something for the launcher to say itself, before Claude's reply. Claude doesn't get to see it. */
    val aloud: String? = null,
    /** Done once the reply has been spoken: a phone call, which shouldn't start with the assistant talking over it. */
    val afterwards: (() -> Unit)? = null,
)

/** One input of a tool. [options] limits it to those values. */
data class ToolInput(val name: String, val type: String, val description: String, val options: List<String>? = null, val required: Boolean = true)

data class ToolSpec(val name: String, val description: String, val inputs: List<ToolInput> = emptyList())

/** The tools Claude is given, and reading its calls to them. Pure, so it can be unit tested. */
object AssistantTools {
    val ALL: List<ToolSpec> = listOf(
        ToolSpec(
            "navigate",
            "Starts driving directions. For anywhere but home, work or the parked car, use find_places first and pass the id it gave.",
            listOf(
                ToolInput("destination", "string", "\"home\", \"work\", \"parked car\", or a place id from find_places such as \"p1\"."),
                ToolInput("app", "string", "Only when the driver names an app. Otherwise leave it out.", NavApp.entries.map { it.id }, required = false),
            ),
        ),
        ToolSpec(
            "find_places",
            "Searches the map near the car for an address, a business or a kind of place. Returns ids, names, areas and " +
                "straight-line distances. It doesn't know opening hours, prices or ratings.",
            listOf(ToolInput("query", "string", "What to look for, e.g. \"gas station\" or \"12 Main Street Springfield\".")),
        ),
        ToolSpec("stop_navigation", "Ends the launcher's own directions. It can't end directions in Waze or Google Maps."),
        ToolSpec(
            "control_music",
            "Plays, pauses or skips in the music app being used. Use play for \"play something\" or \"resume\".",
            listOf(ToolInput("action", "string", "What to do.", MusicAction.entries.map { it.id })),
        ),
        ToolSpec(
            "play_music",
            "Asks the music app for a particular song, artist, album, playlist or genre.",
            listOf(ToolInput("query", "string", "What to play, e.g. \"Fleetwood Mac\".")),
        ),
        ToolSpec("set_volume", "Sets the music volume.", listOf(ToolInput("percent", "integer", "0 to 100."))),
        ToolSpec("set_brightness", "Sets the screen brightness.", listOf(ToolInput("percent", "integer", "0 to 100."))),
        ToolSpec("open_app", "Opens an installed app by name.", listOf(ToolInput("name", "string", "The app's name, e.g. \"Spotify\"."))),
        ToolSpec(
            "show_screen",
            "Shows one of the launcher's own screens. Not needed to answer a question.",
            listOf(ToolInput("screen", "string", "Which one.", AssistantScreen.entries.map { it.id })),
        ),
        ToolSpec(
            "call",
            "Phones a contact by name, or a number. The launcher asks the driver to confirm first.",
            listOf(ToolInput("who", "string", "The contact's name as the driver said it, or the phone number.")),
        ),
        ToolSpec(
            "read_messages",
            "Reads the waiting text messages out loud. The launcher does the reading; you are only told who they are from.",
        ),
        ToolSpec(
            "reply_to_message",
            "Replies to a waiting message. The launcher reads the reply back and asks the driver to confirm first.",
            listOf(
                ToolInput("sender", "string", "Who the waiting message is from."),
                ToolInput("text", "string", "The reply, as the driver would write it."),
            ),
        ),
        ToolSpec(
            "clear_engine_codes",
            "Clears the engine trouble codes and turns off the check engine light. It doesn't repair anything. Only when the " +
                "driver asks for it, and only with the car stopped. The launcher asks the driver to confirm first.",
        ),
        ToolSpec(
            "mark_maintenance_done",
            "Records a maintenance item as done today at the current odometer. The launcher asks the driver to confirm first.",
            listOf(ToolInput("item", "string", "The item's name from the maintenance list.")),
        ),
    )

    /** A call Claude got wrong: [message] tells it how. */
    class BadCall(message: String) : Exception(message)

    /** Reads a call to [tool] with [input]. Throws [BadCall] for an unknown tool or an input that doesn't fit. */
    fun parse(tool: String, input: Map<String, Any?>): AssistantCommand {
        fun text(name: String): String =
            (input[name] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: throw BadCall("$name is missing.")

        fun percent(): Int {
            val n = (input["percent"] as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: throw BadCall("percent must be a number from 0 to 100.")
            return Math.round(n).toInt().coerceIn(0, 100)
        }

        fun <T> option(name: String, all: List<T>, id: (T) -> String): T {
            val said = text(name)
            return all.firstOrNull { id(it) == said } ?: throw BadCall("$name must be one of: ${all.joinToString { id(it) }}.")
        }

        return when (tool) {
            "navigate" -> AssistantCommand.Navigate(
                text("destination"),
                if (input["app"] == null) null else option("app", NavApp.entries) { it.id },
            )
            "find_places" -> AssistantCommand.FindPlaces(text("query"))
            "stop_navigation" -> AssistantCommand.StopNavigation
            "control_music" -> AssistantCommand.Music(option("action", MusicAction.entries) { it.id })
            "play_music" -> AssistantCommand.PlayMusic(text("query"))
            "set_volume" -> AssistantCommand.Volume(percent())
            "set_brightness" -> AssistantCommand.Brightness(percent())
            "open_app" -> AssistantCommand.OpenApp(text("name"))
            "show_screen" -> AssistantCommand.Show(option("screen", AssistantScreen.entries) { it.id })
            "call" -> AssistantCommand.Call(text("who"))
            "read_messages" -> AssistantCommand.ReadMessages
            "reply_to_message" -> AssistantCommand.Reply(text("sender"), text("text"))
            "clear_engine_codes" -> AssistantCommand.ClearCodes
            "mark_maintenance_done" -> AssistantCommand.MaintenanceDone(text("item"))
            else -> throw BadCall("There is no tool called $tool.")
        }
    }
}
