# Datenmodelle werden per kotlinx.serialization (Plugin erzeugt Serializer) gelesen; Regeln der Bibliothek sind enthalten.
-keepattributes *Annotation*, InnerClasses, Signature
-keep,includedescriptorclasses class com.haesslicherbob.exflix.**$$serializer { *; }
-keepclassmembers class com.haesslicherbob.exflix.** { *** Companion; }
-keepclasseswithmembers class com.haesslicherbob.exflix.** { kotlinx.serialization.KSerializer serializer(...); }
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
