package dev.luniko.thorsheet.auth

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.NoClientAuthentication
import net.openid.appauth.RegistrationRequest
import net.openid.appauth.RegistrationResponse
import net.openid.appauth.ResponseTypeValues
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Signs in to Archivist the same way any MCP client does:
 * OAuth 2.1 authorization code + PKCE, with dynamic client registration
 * (api.archivist.gg advertises a registration_endpoint and public clients).
 * The token is bound to the MCP resource via the `resource` parameter (RFC 8707).
 */
class AuthManager(context: Context, private val http: OkHttpClient) {

    companion object {
        const val ISSUER = "https://api.archivist.gg"
        const val RESOURCE = "https://api.archivist.gg/mcp"
        const val SCOPE = "read write offline_access"
        val REDIRECT: Uri = Uri.parse("dev.luniko.thorsheet:/oauth2redirect")
        private val RESOURCE_PARAM = mapOf("resource" to RESOURCE)
    }

    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    val service = AuthorizationService(context.applicationContext)

    @Volatile
    private var state: AuthState = load()

    private val _signedIn = MutableStateFlow(state.isAuthorized)
    val signedIn: StateFlow<Boolean> = _signedIn

    private fun load(): AuthState = prefs.getString("state", null)?.let {
        runCatching { AuthState.jsonDeserialize(it) }.getOrNull()
    } ?: AuthState()

    @Synchronized
    private fun save() {
        prefs.edit().putString("state", state.jsonSerializeString()).apply()
        _signedIn.value = state.isAuthorized
    }

    private suspend fun configuration(): AuthorizationServiceConfiguration {
        state.authorizationServiceConfiguration?.let { return it }
        val json = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url("$ISSUER/.well-known/oauth-authorization-server").build())
                .execute().use { r ->
                    check(r.isSuccessful) { "Archivist sign-in discovery failed (HTTP ${r.code})" }
                    JSONObject(r.body!!.string())
                }
        }
        return AuthorizationServiceConfiguration(
            Uri.parse(json.getString("authorization_endpoint")),
            Uri.parse(json.getString("token_endpoint")),
            json.optString("registration_endpoint").takeIf { it.isNotBlank() }?.let(Uri::parse),
        )
    }

    /**
     * Builds the sign-in address to open in a Custom Tab. The request (with its PKCE verifier) is
     * kept on disk, so the redirect can be finished even if Android restarted the app meanwhile.
     */
    suspend fun createSignInUri(): Uri {
        val cfg = configuration()
        var registration = state.lastRegistrationResponse
        if (registration == null) {
            val request = RegistrationRequest.Builder(cfg, listOf(REDIRECT))
                .setTokenEndpointAuthenticationMethod("none")
                .setGrantTypeValues(listOf("authorization_code", "refresh_token"))
                .setResponseTypeValues(listOf(ResponseTypeValues.CODE))
                .setAdditionalParameters(mapOf("client_name" to "ThorSheet (Android)", "scope" to SCOPE))
                .build()
            registration = register(request)
            state = AuthState(cfg).also { it.update(registration) }
            save()
        }
        val request = AuthorizationRequest.Builder(cfg, registration.clientId, ResponseTypeValues.CODE, REDIRECT)
            .setScope(SCOPE)
            .setAdditionalParameters(RESOURCE_PARAM)
            .build()
        prefs.edit().putString("pendingRequest", request.jsonSerializeString()).apply()
        return request.toUri()
    }

    /** True for the redirect Archivist sends back after sign-in. */
    fun isRedirect(uri: Uri?): Boolean =
        uri != null && uri.scheme == REDIRECT.scheme && uri.path == REDIRECT.path

    private suspend fun register(request: RegistrationRequest): RegistrationResponse =
        suspendCancellableCoroutine { cont ->
            service.performRegistrationRequest(request) { resp, ex ->
                if (resp != null) cont.resume(resp)
                else cont.resumeWithException(ex ?: IllegalStateException("Client registration failed"))
            }
        }

    /** Finishes sign-in with the redirect address the browser handed back. */
    suspend fun completeSignIn(redirect: Uri) {
        val request = prefs.getString("pendingRequest", null)
            ?.let { runCatching { AuthorizationRequest.jsonDeserialize(it) }.getOrNull() }
            ?: throw IllegalStateException("No sign-in in progress. Tap Sign in again.")
        prefs.edit().remove("pendingRequest").apply()

        if (redirect.getQueryParameter("error") != null) {
            val error = AuthorizationException.fromOAuthRedirect(redirect)
            state.update(null as AuthorizationResponse?, error)
            save()
            throw IllegalStateException(error.errorDescription ?: error.error ?: "Archivist refused the sign-in")
        }
        check(redirect.getQueryParameter("state") == request.state) { "Sign-in answer didn't match. Tap Sign in again." }

        val response = AuthorizationResponse.Builder(request).fromUri(redirect).build()
        state.update(response, null)
        val tokenRequest = response.createTokenExchangeRequest(RESOURCE_PARAM)
        suspendCancellableCoroutine { cont ->
            service.performTokenRequest(tokenRequest, NoClientAuthentication.INSTANCE) { tokens, ex ->
                state.update(tokens, ex)
                save()
                if (tokens != null) cont.resume(Unit)
                else cont.resumeWithException(ex ?: IllegalStateException("Token exchange failed"))
            }
        }
    }

    /** A valid access token, refreshed when needed (or when [force] is true, after a 401). */
    suspend fun freshToken(force: Boolean): String {
        if (!state.isAuthorized) throw NotSignedInException()
        if (force) state.needsTokenRefresh = true
        return suspendCancellableCoroutine { cont ->
            state.performActionWithFreshTokens(service, NoClientAuthentication.INSTANCE, RESOURCE_PARAM) { access, _, ex ->
                if (ex?.type == AuthorizationException.TYPE_OAUTH_TOKEN_ERROR) {
                    // Refresh token rejected: sign-in has to happen again.
                    signOut()
                    cont.resumeWithException(NotSignedInException())
                    return@performActionWithFreshTokens
                }
                save()
                if (access != null) cont.resume(access)
                else cont.resumeWithException(ex ?: NotSignedInException())
            }
        }
    }

    /** Forgets the tokens but keeps the registered client, so the next sign-in skips registration. */
    fun signOut() {
        val cfg = state.authorizationServiceConfiguration
        val reg = state.lastRegistrationResponse
        state = if (cfg != null) AuthState(cfg).also { s -> reg?.let(s::update) } else AuthState()
        save()
    }
}

class NotSignedInException : Exception("Not signed in to Archivist")
