# R8 rules for SwOp. Shrinking removes unused library code (most of AndroidX and
# Material Components); nothing is renamed.

# Keep real class and method names. SwOp is open source, so hiding names gains
# nothing, and readable names keep crash reports and the "Report a problem" log
# useful.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Hidden framework classes SwOp calls through Shizuku (ITelephony and friends). They
# come from the compile-only :hidden-api stubs and exist only on the phone, so R8
# cannot see their real bodies.
-dontwarn com.android.internal.telephony.**
-dontwarn android.telephony.**

# Hidden activity manager stubs used by core/NetworkPicker (tile long press).
-dontwarn android.app.IActivityManager**
-dontwarn android.app.IApplicationThread
-dontwarn android.app.ProfilerInfo
