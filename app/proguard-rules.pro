# Keep Kotlin metadata for reflection-free operation is not required, but keep our public
# model / repository API stable in case of future plugin usage.
-keep class com.focus.tomato.domain.model.** { *; }
-keep interface com.focus.tomato.domain.** { *; }
-dontwarn org.jetbrains.annotations.**