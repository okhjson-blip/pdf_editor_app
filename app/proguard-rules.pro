# PDFBox-Android, FontBox, and Harmony AWT compatibility classes
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-keep class org.bouncycastle.** { *; }

-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn com.tom_roush.harmony.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn org.apache.commons.logging.**

# Kotlinx Serialization (RecentFileItem)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class com.simplepdf.editor.domain.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.simplepdf.editor.domain.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
