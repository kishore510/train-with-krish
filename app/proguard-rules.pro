# R8 rules for the app's own code. Room, Hilt, WorkManager, DataStore, CameraX and
# kotlinx.serialization ship their own consumer rules, so little is needed here.

# Stack traces in crash reports stay readable (line numbers kept; names are mapped
# with build/outputs/mapping/release/mapping.txt).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization: @Serializable classes (plans, check-in facts, navigation
# routes) keep their generated serializers and companions. The library's own rules
# cover most of this; these make the app's models explicit.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class dev.krishnabuilds.fitness.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class dev.krishnabuilds.fitness.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Enum names are stored in the database and in JSON (goals, poses, reminder types,
# check-in decisions), so they must never be renamed.
-keepclassmembers enum dev.krishnabuilds.fitness.** {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
