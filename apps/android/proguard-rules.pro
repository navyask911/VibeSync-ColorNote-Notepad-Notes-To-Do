# VibeSync Android release-only R8 rules.
#
# Keep only symbols that have a non-static entry point (JNI or a class name
# persisted for later reflection). Ordinary Kotlin/Java call sites remain
# eligible for shrinking, optimization and obfuscation.

# SQLCipher for Android 4.22.0 (net.zetetic:sqlcipher-android).
# JNI_OnLoad registers native methods by the fixed SQLiteConnection binary
# name. Keep that class name and its native declarations/descriptors intact.
-keep,allowoptimization,includedescriptorclasses class net.zetetic.database.sqlcipher.SQLiteConnection {
    native <methods>;
}

# SQLCipher's JNI bridge resolves SQLiteCustomFunction by name and reads these
# fields/calls this callback with GetFieldID/GetMethodID.
-keep,allowoptimization class net.zetetic.database.sqlcipher.SQLiteCustomFunction {
    public final java.lang.String name;
    public final int numArgs;
    private void dispatchCallback(java.lang.String[]);
}

# WorkManager 2.10.5.
# BackupDueWorker is instantiated by WorkManager's default reflective factory;
# its class name is persisted in WorkSpec across process death and app updates.
# Preserve the binary name and the exact Context/WorkerParameters constructor.
-keep,allowoptimization class com.vibesync.shared.backup.BackupDueWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Google Play Billing 9.2.1 (com.android.billingclient).
# AndroidMonetization.kt uses BillingClient, ProductDetails, Purchase and its
# listener interfaces through direct typed calls. No app-owned Billing class
# is loaded by name, so a package-wide keep rule would unnecessarily pin SDK code.

# GMA Next-Gen 1.7.0 and UMP 4.0.0.
# The app calls their public APIs directly. Keep the SDK AAR consumer rules
# intact; no app-side reflective adapter/model class was found that needs a
# manual keep rule. Do not keep the entire ads or UMP packages.

# AndroidX Biometric 1.4.0.
# BiometricPrompt and its callbacks are reached through direct API references.
# The AndroidX AAR supplies its own consumer rules; no app model is reflectively
# constructed by the biometric flow.

# Tink, Gson, OkHttp and Okio.
# No direct dependency or app source call site is present in the Android
# version catalog/source audit. Billing persistence uses org.json JSONObject,
# while backup serialization uses the app's explicit format. Do not add broad
# keeps for absent or merely transitive packages; any adopted AAR consumer
# rules are merged by R8 automatically.

# Kotlin coroutines 1.10.2.
# Coroutine entry points are directly referenced from commonMain. The library
# ships its own R8 rules; a package-wide kotlinx.coroutines keep would block
# useful optimization and is intentionally not added.

# AndroidManifest.xml components.
# MainActivity, WidgetConfigurationActivity, the AppWidgetProvider classes,
# BroadcastReceivers and ChecklistWidgetService are standard Android manifest
# component types. proguard-android-optimize.txt already keeps these component
# entry points; duplicating package-wide app-component rules is unnecessary.
