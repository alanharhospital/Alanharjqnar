package com.google.firebase.ai

import com.google.firebase.Firebase

/** Extension property matching `com.google.firebase.ai.ai` in the real SDK. */
val Firebase.ai: FirebaseAi
    get() = FirebaseAi.shared

class FirebaseAi {
    fun generativeModel(modelName: String): GenerativeModel = GenerativeModel(modelName)

    companion object {
        internal val shared = FirebaseAi()
    }
}

class GenerativeModel(val modelName: String) {
    suspend fun generateContent(prompt: String): GenerateContentResponse =
        GenerateContentResponse(text = "stub")
}

class GenerateContentResponse(val text: String?)

