# kotlinx.serialization ships its own consumer rules; these keep our @Serializable
# sealed hierarchies (event payloads, splits, sync messages) intact as a safety net.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class com.yogeshpaliyal.hisab.**$$serializer { *; }
-keepclassmembers class com.yogeshpaliyal.hisab.** {
    *** Companion;
}
-keepclasseswithmembers class com.yogeshpaliyal.hisab.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# ktor-network references JVM classes that aren't on Android.
-dontwarn java.lang.management.**
-dontwarn org.slf4j.**
