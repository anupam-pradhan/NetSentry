# NetSentry is open source, so renaming classes hides nothing and only makes crash reports unreadable.
# Shrinking and optimising stay on.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
# Tor is native code called through JNI by these classes.
-keep class org.torproject.jni.** { *; }
-keep class net.freehaven.tor.control.** { *; }

# The firewall engine (firestack) is Go code. It calls back into these classes by name through JNI, and
# R8 cannot see those calls, so nothing in them may be removed or renamed.
-keep class go.** { *; }
-keep class com.celzero.firestack.** { *; }
# NetSentry's own VPN service and receivers are started by Android by name (manifest, widget, boot).
-keep class com.netsentry.app.engine.NetSentryVpnService { *; }
# Kept for readable crash reports and for libraries that read generic types and annotations at run time.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
# Google Play Billing, Mobile Ads, UMP, in-app update and review, Room and WorkManager ship their own
# rules inside their AARs. Nothing more is needed for them.
