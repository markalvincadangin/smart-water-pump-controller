# SmartFlow Android ProGuard / R8 rules

# Preserve Firebase Realtime Database DTOs and @PropertyName annotations
-keepattributes Signature, RuntimeVisibleAnnotations, AnnotationDefault
-keepclassmembers class com.smartflow.data.dto.** {
    *;
}
-keep class com.smartflow.data.dto.** { *; }
-keep class com.smartflow.data.NotificationPrefs { *; }
-keep class com.smartflow.data.OwnershipClaim* { *; }
