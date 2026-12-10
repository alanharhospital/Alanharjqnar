package com.google.firebase.appcheck.debug

/** TEST-ONLY stand-in; presence and class name are what the checks assert. */
class DebugAppCheckProviderFactory private constructor() {
    companion object {
        @JvmStatic
        fun getInstance(): DebugAppCheckProviderFactory = DebugAppCheckProviderFactory()
    }
}
