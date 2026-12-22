# ─── Anti-Reverse-Engineering & Obfuscation Hardening ────────────────────────
# Collapse packages to make static decompilation (jadx/apktool) harder to follow
-repackageclasses ''
-allowaccessmodification
-renamesourcefileattribute SourceFile

# Remove verbose/error/debug Log statements from release bytecode (prevents PII leaks)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# ─── Required Keeps for Runtime Stability (Firestore & Auth) ─────────────────
-keepattributes Signature,RuntimeVisibleAnnotations,AnnotationDefault,InnerClasses,EnclosingMethod

# Keep @Keep annotated Firestore model classes and their properties for reflection mapping
-keep @androidx.annotation.Keep class * {
    <fields>;
    <methods>;
}

-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId *;
    @com.google.firebase.firestore.ServerTimestamp *;
    @com.google.firebase.firestore.PropertyName *;
}

# Preserve Firestore data models used with DocumentSnapshot.toObject()
-keepclassmembers class com.example.data.Patient { *; }
-keepclassmembers class com.example.data.Treatment { *; }
-keepclassmembers class com.example.data.Appointment { *; }
-keepclassmembers class com.example.data.UserProfile { *; }
-keepclassmembers class com.example.data.Workspace { *; }
-keepclassmembers class com.example.data.WorkspaceMember { *; }
-keepclassmembers class com.example.data.WorkspaceInvite { *; }

# Credential Manager & Play Services interop
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Keep enum values() and valueOf() for safe Kotlin/Firebase deserialization
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Suppress harmless warnings from optional transitive references
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
