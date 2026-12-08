package dev.luniko.thorsheet

import android.app.Application
import dev.luniko.thorsheet.auth.AuthManager
import dev.luniko.thorsheet.data.ArchivistRepository
import dev.luniko.thorsheet.mcp.McpClient
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** App-wide singletons. Both screens run in one process, so they share sign-in and data. */
class ThorSheetApp : Application() {
    lateinit var auth: AuthManager
        private set
    lateinit var repo: ArchivistRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
        auth = AuthManager(this, http)
        val mcp = McpClient(http, AuthManager.RESOURCE) { force -> auth.freshToken(force) }
        repo = ArchivistRepository(mcp)
    }

    companion object {
        lateinit var instance: ThorSheetApp
            private set
    }
}

/** Tiny event bus between the two screens. */
object ScreenBus {
    sealed interface Event {
        /** The panel saved a change; the top screen may want to reload. */
        data object CharacterSaved : Event
        /** Ask the top screen to open a path inside the web app, e.g. "#/characters/<id>". */
        data class OpenInWeb(val hashPath: String) : Event
        data object ReloadWeb : Event
    }

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 8)
    val events: SharedFlow<Event> = _events
    fun post(e: Event) { _events.tryEmit(e) }
}
