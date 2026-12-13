package com.google.firebase

/** TEST-ONLY FirebaseApp surface used by AppCheckHelper. Mutable so tests can simulate absence. */
object FirebaseApp {
    var installed: Boolean = true

    @JvmStatic
    fun getApps(context: android.content.Context): List<FirebaseApp> =
        if (installed) listOf(this) else emptyList()

    @JvmStatic
    fun initializeApp(context: android.content.Context): FirebaseApp = this

    @JvmStatic
    fun getInstance(): FirebaseApp = this

    val persistenceKey: String get() = "test-persistence-key"
}
