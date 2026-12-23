package pl.radiodrive.app.ui.host

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.YouTubeApi
import pl.radiodrive.app.ui.podcast.YouTubeAccount

private const val YOUTUBE_LOGIN_UNAVAILABLE =
    "Logowanie przez Google się nie udało albo zostało anulowane. Jeśli Google pokazał „Dostęp zablokowany” " +
        "(aplikacja czeka na zatwierdzenie), to konto musi być dopisane jako tester. Możesz też wczytać plik subscriptions.csv z Google Takeout."

/**
 * Google sign-in for the YouTube subscriptions list (read-only). The returned function takes "interactive":
 * true may show Google's account and consent screens, false is only a silent refresh.
 */
@Composable
internal fun rememberYouTubeAccess(youTube: YouTubeAccount): (interactive: Boolean) -> Unit {
    val activity = checkNotNull(LocalActivity.current)
    val youTubeAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val token = runCatching {
            Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(result.data).accessToken
        }.getOrNull()
        if (token != null) youTube.onYouTubeAccessToken(token, interactive = true)
        else youTube.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE)
    }
    return { interactive ->
        if (interactive) youTube.onYouTubeLoginStarted()
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(YouTubeApi.SCOPE)))
            .build()
        runCatching {
            Identity.getAuthorizationClient(activity)
                .authorize(request)
                .addOnSuccessListener { auth ->
                    val pending = auth.pendingIntent
                    when {
                        auth.hasResolution() && pending != null -> if (interactive) {
                            youTubeAuthLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                        }
                        auth.accessToken != null -> youTube.onYouTubeAccessToken(auth.accessToken!!, interactive)
                        interactive -> youTube.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE)
                    }
                }
                .addOnFailureListener { if (interactive) youTube.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE) }
        }.onFailure { if (interactive) youTube.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE) }
    }
}
