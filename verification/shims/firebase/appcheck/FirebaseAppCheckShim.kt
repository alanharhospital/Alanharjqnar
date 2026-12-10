package com.google.firebase.appcheck

/** TEST-ONLY App Check surface: records which factory was installed. */
object FirebaseAppCheck {
    var installedFactory: String? = null

    @JvmStatic
    fun getInstance(): FirebaseAppCheck = this

    fun installAppCheckProviderFactory(factory: Any) {
        installedFactory = factory.javaClass.simpleName
    }
}
