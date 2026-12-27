# OmniRead ProGuard rules (minification is disabled for bootstrap; keep rules ready for release hardening).
-keepattributes Signature, *Annotation*
-keep class com.omniread.updater.** { *; }
-keep class com.omniread.app.updater.** { *; }
