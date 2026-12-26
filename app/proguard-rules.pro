# SPDX-License-Identifier: GPL-3.0-or-later
-keep class org.freeelite.model.** { *; }
-keep class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
-keep class * extends androidx.lifecycle.ViewModel {
    public <init>();
}
-dontwarn kotlinx.serialization.**
