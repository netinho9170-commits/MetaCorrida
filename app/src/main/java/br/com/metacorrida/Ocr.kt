package br.com.metacorrida

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.Display
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

/**
 * Lê o texto da IMAGEM da tela (OCR), para quando a 99 desenha a oferta como figura.
 * - Usa o "print" do próprio serviço de acessibilidade (Android 11 ou mais novo).
 * - O reconhecimento é do Google ML Kit e roda no celular, SEM internet.
 * - A imagem não é salva nem enviada para lugar nenhum.
 */
class Ocr(private val servico: AccessibilityService) {

    companion object {
        val disponivel: Boolean get() = Build.VERSION.SDK_INT >= 30
    }

    private val reconhecedor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val executor = Executors.newSingleThreadExecutor()

    fun fechar() {
        try { reconhecedor.close() } catch (_: Exception) {}
        executor.shutdown()
    }

    /** Tira o print, lê as linhas e devolve (ou null se não deu). [ignorar] = área da nossa bolinha. */
    fun lerTela(ignorar: Rect?, resultado: (List<String>?) -> Unit) {
        if (!disponivel) { resultado(null); return }
        try {
            servico.takeScreenshot(Display.DEFAULT_DISPLAY, executor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                        var bmp: Bitmap? = null
                        try {
                            val hw = Bitmap.wrapHardwareBuffer(shot.hardwareBuffer, shot.colorSpace)
                            bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            hw?.recycle()
                            shot.hardwareBuffer.close()
                        } catch (_: Exception) {}
                        val img = bmp ?: run { resultado(null); return }
                        reconhecedor.process(InputImage.fromBitmap(img, 0))
                            .addOnSuccessListener { texto ->
                                val linhas = ArrayList<String>()
                                for (bloco in texto.textBlocks) for (linha in bloco.lines) {
                                    val caixa = linha.boundingBox
                                    if (ignorar != null && caixa != null && Rect.intersects(ignorar, caixa)) continue
                                    linhas.add(linha.text)
                                }
                                img.recycle()
                                resultado(linhas)
                            }
                            .addOnFailureListener { img.recycle(); resultado(null) }
                    }

                    override fun onFailure(errorCode: Int) { resultado(null) }
                })
        } catch (_: Exception) {
            resultado(null)
        }
    }
}
