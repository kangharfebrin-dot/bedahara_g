# Keep SQLDelight & Kotlinx Serialization classes in release builds
-keep class id.karangtaruna.kastar.** { *; }
-keepattributes *Annotation*
-keepclassmembers class kotlinx.serialization.json.** { *; }
