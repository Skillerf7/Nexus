# JNI: Klassen und native Methoden der Runtime dürfen nicht umbenannt/entfernt werden.
-keep class com.nexus.localai.runtime.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
