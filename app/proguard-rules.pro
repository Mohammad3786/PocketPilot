# ProGuard / R8 rules for PocketPilot v1.0.0 (:app)
# Hilt, Compose, DataStore, and Play Services Cast ship their own consumer rules.
# :core-cast/consumer-rules.pro keeps com.pocketpilot.core.cast.PocketPilotCastOptionsProvider.
# Keep rules below are intentionally minimal.

# Preserve source file and line numbers for readable local crash diagnostics (no PII).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
