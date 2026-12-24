package com.hopeone.memora.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** 음성 세션을 관리하고 종료된 세션의 콜백은 무시한다. 메인 스레드에서 사용한다. */
class KoreanSpeechRecognizer(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    fun start(onPartial: (String) -> Unit, onProcessing: () -> Unit, onResult: (String) -> Unit, onError: (String) -> Unit) {
        cancel()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("이 기기에서 음성인식 서비스를 사용할 수 없습니다.")
            return
        }

        try {
            val session = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = session
            session.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onPartialResults(partialResults: Bundle?) {
                    // 취소된 세션의 중간 결과가 다음 메모에 나타나지 않도록 한다.
                    if (recognizer !== session) return
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull { it.isNotBlank() }?.let(onPartial)
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onEndOfSpeech() {
                    if (recognizer === session) onProcessing()
                }

                override fun onResults(results: Bundle?) {
                    if (recognizer !== session) return
                    cancel()
                    val result = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull { it.isNotBlank() }
                    if (result != null) onResult(result) else onError("인식된 내용이 없습니다.")
                }

                override fun onError(error: Int) {
                    if (recognizer !== session) return
                    cancel()
                    onError(errorMessage(error))
                }
            })
            session.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            })
        } catch (_: SecurityException) {
            cancel()
            onError("마이크 권한을 확인해 주세요.")
        } catch (_: IllegalStateException) {
            cancel()
            onError("음성인식을 시작할 수 없습니다.")
        }
    }

    fun cancel() {
        val session = recognizer
        recognizer = null
        session?.destroy()
    }

    private fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한을 확인해 주세요."
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "말소리를 인식하지 못했습니다. 다시 말해 주세요."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "연결 상태를 확인한 후 다시 시도해 주세요."
        SpeechRecognizer.ERROR_AUDIO -> "마이크에서 소리를 읽을 수 없습니다."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "기기의 음성인식 설정에서 한국어를 사용할 수 있는지 확인해 주세요."
        else -> "음성인식에 실패했습니다. 다시 시도해 주세요."
    }
}
