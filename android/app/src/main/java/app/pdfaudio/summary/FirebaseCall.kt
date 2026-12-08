package app.pdfaudio.summary

import android.content.Context
import app.pdfaudio.util.await
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.HttpsCallableOptions
import java.io.IOException
import java.util.concurrent.TimeUnit

private var appCheckInstalled = false

/**
 * Calls a Firebase callable function as an anonymous, App Check–attested user.
 * Builds without google-services.json still run; cloud features then report they aren't set up.
 */
suspend fun firebaseCall(context: Context, name: String, data: Map<String, Any?>): Any? {
    FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context)
        ?: throw CallError("FAILED_PRECONDITION", "Cloud features aren't set up in this build.", null)
    synchronized(FirebaseApp::class.java) {
        if (!appCheckInstalled) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(appCheckProviderFactory())
            appCheckInstalled = true
        }
    }
    try {
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser == null) auth.signInAnonymously().await()
        return FirebaseFunctions.getInstance()
            .getHttpsCallable(name, HttpsCallableOptions.Builder().setLimitedUseAppCheckTokens(true).build()) // server consumes them: no replay
            .withTimeout(540, TimeUnit.SECONDS).call(data).await().getData()
    } catch (e: FirebaseFunctionsException) {
        throw CallError(e.code.name, e.message ?: "Request failed", (e.details as? Map<*, *>)?.get("reason") as? String)
    } catch (e: FirebaseNetworkException) {
        throw IOException(e)
    }
}
