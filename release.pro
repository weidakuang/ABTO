# Mod entrypoints, native hooks and public protocol API remain stable. Rename private implementation symbols.
-dontshrink
-dontoptimize
# Mixin extracts instance field initializers using constructor line ranges.
# Stripping LineNumberTable silently drops those initializers in the target class.
-keepattributes SourceFile,LineNumberTable,Exceptions,InnerClasses,Signature,Deprecated,*Annotation*,EnclosingMethod,Record,NestHost,NestMembers,PermittedSubclasses
-keep class ** { public protected *; }
-keep class com.abto.**.mixin.** { *; }
-keep class com.google.common.jimfs.** { *; }
-keepclassmembers enum * { public static **[] values(); public static ** valueOf(java.lang.String); }
-dontwarn com.google.errorprone.**,org.checkerframework.**,javax.annotation.**,org.jspecify.**
-dontwarn com.google.auto.service.AutoService
-dontnote com.abto.gametest.**
-renamesourcefileattribute ABTO
