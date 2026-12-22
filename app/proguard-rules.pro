# R8 keeps what Compose, AndroidX and the code use on its own.
# The page talks to the app only through WebViewCompat.addWebMessageListener (no reflection),
# so there is no JavaScript interface to keep.

# Found by their class name at run time: the widgets' tap actions (Glance) and the background workers
# (WorkManager). The libraries bring rules for this too; these two lines make sure without relying on them.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
