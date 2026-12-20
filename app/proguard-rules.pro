# The evaluation APK still needs stable model fields for its local JSON snapshot.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keep class com.teamrelay.android.**$$serializer { *; }
