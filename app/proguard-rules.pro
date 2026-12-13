# The source is public, so hiding names has no value and would make crash logs harder to read.
-dontobfuscate

# Python (engine.py) calls these methods by name.
-keep interface com.mediagrab.app.EngineCallback { *; }
-keep class * implements com.mediagrab.app.EngineCallback { *; }
