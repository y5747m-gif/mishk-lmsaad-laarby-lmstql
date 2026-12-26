# Release builds keep the gesture library classes. They are loaded by name
# from the manifest and from saved JSON, so shrinking must not remove them.
-keep class ai.handmotion.** { *; }
