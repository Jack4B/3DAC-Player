# Preserve Media3 & Compose classes
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Cast: the options provider is named only in a manifest <meta-data> string.
-keep class pl.radiodrive.app.cast.CastOptionsProvider { *; }

# jaudiotagger (tag editor): frames are created by reflection from their IDs; desktop-only APIs are never reached.
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**

# Keep line numbers for readable crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Shizuku starts the user service by class name, through reflection, in another process.
-keep class pl.radiodrive.app.system.SonoraShizukuUserService { <init>(...); *; }
-keep class pl.radiodrive.app.system.ISonoraShizukuService** { *; }
