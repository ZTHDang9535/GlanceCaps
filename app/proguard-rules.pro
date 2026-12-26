# Shizuku
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# ML Kit (varian Full & code scanner)
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Health Connect
-keep class androidx.health.connect.** { *; }
-dontwarn androidx.health.connect.**

# Miuix Glass / Blur / Shader reflection
-keep class top.yukonga.miuix.kmp.** { *; }
-dontwarn top.yukonga.miuix.kmp.**

# Keep model / data classes jika ada refleksi atau JSON/Parcelable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}

# Pertahankan line number agar CrashLog tetap mudah dibaca
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
