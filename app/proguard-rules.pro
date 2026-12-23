# ProGuard rules for MyMusic. Minification is disabled; these keep the
# tsnet JNI wrapper intact if it is ever enabled.
-keep class io.github.jacobtabak.tsnet.** { *; }
