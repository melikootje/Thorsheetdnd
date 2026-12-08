package dev.luniko.thorsheet

import android.app.Application
import dev.luniko.thorsheet.auth.AuthManager
import dev.luniko.thorsheet.data.ArchivistRepository
import dev.luniko.thorsheet.data.CompendiumRepository
import dev.luniko.thorsheet.mcp.McpClient
import dev.luniko.thorsheet.ui.Session
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** App-wide singletons. Both screens run in one process and share one [Session]. */
class ThorSheetApp : Application() {
    lateinit var session: Session
        private set

    override fun onCreate() {
        super.onCreate()
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
        val auth = AuthManager(this, http)
        val mcp = McpClient(http, AuthManager.RESOURCE) { force -> auth.freshToken(force) }
        session = Session(this, auth, ArchivistRepository(mcp), CompendiumRepository(mcp))
    }
}

/** Tiny event bus between the two screens. */
object ScreenBus {
    sealed interface Event {
        data object CharacterSaved : Event
    }

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 8)
    val events: SharedFlow<Event> = _events
    fun post(e: Event) { _events.tryEmit(e) }
}
