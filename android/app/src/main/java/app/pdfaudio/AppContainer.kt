package app.pdfaudio

import android.content.Context

/** Manual dependency graph; later tasks add their services here. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
}
