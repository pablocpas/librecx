-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod, RuntimeVisibleAnnotations, AnnotationDefault
-dontwarn kotlin.reflect.**
-dontwarn org.bouncycastle.**
-dontwarn com.hierynomus.**
-dontwarn com.jcraft.jsch.**
-dontwarn net.engio.mbassy.**
-dontwarn javax.el.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.apache.commons.io.**
-dontwarn org.slf4j.**
-dontwarn org.tukaani.**

# Kotlinx Serialization
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}

# SMBJ (SMB2/SMB3) + MBassador (actual Java package is net.engio.mbassy, NOT mbassador!) + BouncyCastle
# MBassador instantiates ReflectiveHandlerInvocation(SubscriptionContext) & SynchronizedHandlerInvocation via reflection
# and scans @Handler annotations at runtime.
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keepclassmembers class * {
    @net.engio.mbassy.listener.Handler *;
}
-keep @net.engio.mbassy.listener.Listener class * { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.bouncycastle.asn1.** { *; }

# Modern JSch (SFTP loads kex/cipher/mac/signature classes dynamically via Class.forName)
-keep class com.jcraft.jsch.** { *; }

# Zip4j, Apache Commons Compress & XZ archive engines
-keep class net.lingala.zip4j.** { *; }
-keep class org.tukaani.xz.** { *; }
-keep class org.apache.commons.compress.archivers.sevenz.** { *; }
-keep class org.apache.commons.compress.compressors.** { *; }
