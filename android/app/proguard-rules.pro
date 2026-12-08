# sherpa-onnx: JNI looks up these classes and fields by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
# PdfBox-Android loads fonts/resources reflectively.
-keep class com.tom_roush.** { *; }
-dontwarn com.gemalto.jp2.**
# WorkManager stores worker class names in its database; renaming them between releases would strand queued jobs.
-keepnames class app.pdfaudio.audio.GenerationWorker
-keepnames class app.pdfaudio.audio.DocumentJobWorker
