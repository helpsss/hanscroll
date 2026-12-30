# Hánzhì R8 / ProGuard optimization rules

# HanLP Portable 1.8.5 Chinese word segmentation, POS tagging, and HMM NER
-keep class com.hankcs.hanlp.** { *; }
-dontwarn com.hankcs.hanlp.**

# Room entities and generated DAOs
-keep class com.hanzhi.data.local.** { *; }

# Keep stack trace line numbers for crash diagnosis
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# OkHttp optional platform integrations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Firebase App Check, reCAPTCHA Enterprise, Play Integrity, and Firebase AI Logic
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.firebase.appcheck.debug.** { *; }
-keep class com.google.firebase.appcheck.recaptcha.** { *; }
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-keep class com.google.android.recaptcha.** { *; }
-keep class com.google.android.recaptcha.internal.zzsn { <fields>; }
-keep class com.google.android.play.core.integrity.** { *; }
-dontwarn com.google.firebase.appcheck.**
-dontwarn com.google.firebase.ai.**
-dontwarn com.google.android.recaptcha.**
-dontwarn com.google.android.play.core.integrity.**

