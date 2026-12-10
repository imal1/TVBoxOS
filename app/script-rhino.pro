# Rhino 1.7.15.1 discovers standard objects and their initialization methods by reflection.
# Preserve its interpreter ABI, including the lazy RegExp and typed-array constructors.
-keep class org.mozilla.javascript.** { *; }
-keep interface org.mozilla.javascript.** { *; }
