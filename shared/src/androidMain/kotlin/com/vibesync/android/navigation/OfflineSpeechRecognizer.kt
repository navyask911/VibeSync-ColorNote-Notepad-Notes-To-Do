package com.vibesync.android.navigation

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** A narrow injectable boundary so permission and recognition paths can be tested without audio. */
interface OnDeviceSpeechEngine {
    fun isAvailable(context: Context): Boolean
    fun start(context: Context, onTranscript: (String) -> Unit, errorCallback: (Int) -> Unit): Boolean
    fun destroy()
}

sealed interface OfflineSpeechState {
    data object PermissionRequired : OfflineSpeechState
    data object PermissionDenied : OfflineSpeechState
    data object OfflineLanguagePackMissing : OfflineSpeechState
    data object Listening : OfflineSpeechState
    data class Transcript(val text: String) : OfflineSpeechState
    data class Failed(val errorCode: Int) : OfflineSpeechState
}

/**
 * Only delegates to Android's on-device recognition service (API 31+).
 * There is deliberately no createSpeechRecognizer() / online-service fallback.
 */
class OfflineSpeechController(
    private val engine: OnDeviceSpeechEngine = AndroidOnDeviceSpeechEngine()
) {
    fun start(
        context: Context,
        recordAudioPermissionGranted: Boolean,
        onState: (OfflineSpeechState) -> Unit
    ) {
        if (!recordAudioPermissionGranted) {
            onState(OfflineSpeechState.PermissionRequired)
            return
        }
        val available = runCatching { engine.isAvailable(context) }.getOrDefault(false)
        if (!available) {
            onState(OfflineSpeechState.OfflineLanguagePackMissing)
            return
        }

        onState(OfflineSpeechState.Listening)
        val started = runCatching {
            engine.start(
                context = context,
                onTranscript = { text ->
                    if (text.isBlank()) onState(OfflineSpeechState.Failed(SpeechRecognizer.ERROR_NO_MATCH))
                    else onState(OfflineSpeechState.Transcript(text.trim()))
                },
                errorCallback = { code ->
                    if (code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                        code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                    ) {
                        onState(OfflineSpeechState.OfflineLanguagePackMissing)
                    } else {
                        onState(OfflineSpeechState.Failed(code))
                    }
                }
            )
        }.getOrDefault(false)
        if (!started) onState(OfflineSpeechState.Failed(SpeechRecognizer.ERROR_CLIENT))
    }

    fun permissionDenied(onState: (OfflineSpeechState) -> Unit) {
        onState(OfflineSpeechState.PermissionDenied)
    }

    fun destroy() {
        runCatching { engine.destroy() }
    }
}

private class AndroidOnDeviceSpeechEngine : OnDeviceSpeechEngine {
    private var recognizer: SpeechRecognizer? = null

    override fun isAvailable(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    override fun start(
        context: Context,
        onTranscript: (String) -> Unit,
        errorCallback: (Int) -> Unit
    ): Boolean {
        if (!isAvailable(context)) return false
        return try {
            // Never use SpeechRecognizer.createSpeechRecognizer(context): that factory
            // can select a recognizer which uses network services.
            val active = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer?.destroy()
            recognizer = active
            active.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onResults(results: Bundle?) {
                    val result = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                    release()
                    if (result.isNullOrBlank()) errorCallback(SpeechRecognizer.ERROR_NO_MATCH)
                    else onTranscript(result)
                }

                override fun onError(error: Int) {
                    release()
                    errorCallback(error)
                }
            })
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            active.startListening(request)
            true
        } catch (_: SecurityException) {
            release()
            false
        } catch (_: UnsupportedOperationException) {
            release()
            false
        } catch (_: RuntimeException) {
            release()
            false
        }
    }

    override fun destroy() {
        release()
    }

    private fun release() {
        val current = recognizer
        recognizer = null
        runCatching { current?.cancel() }
        runCatching { current?.destroy() }
    }
}
