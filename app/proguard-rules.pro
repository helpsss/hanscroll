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
