# Keep line numbers for readable crash stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# OkHttp optional platform/conscrypt/brotli warnings.
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Media3 / ExoPlayer reflection entrypoints are bundled via consumer rules,
# keep custom application class explicitly.
-keep class com.zhumeng.fake115.Fake115Application { *; }
