package com.habilio.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Retroalimentación háptica (Acta 29/11/2026, hallazgo 27): cada resultado tiene un patrón distinto para que la
 * persona sepa, sin mirar la pantalla, si una acción salió bien o si falta algo.
 *
 * Se usan los mismos patrones que la gente ya conoce del propio teléfono:
 *  - [predefinido]: efecto háptico del sistema (Android 10+), el mismo "clic" que se siente con los botones de
 *    inicio/atrás o al mantener presionado. El fabricante lo ajusta al motor de cada teléfono, por eso se siente nítido.
 *  - [tiempos]/[amplitudes]: respaldo para teléfonos sin esos efectos. [tiempos] alterna espera y vibración en
 *    milisegundos; [amplitudes] es la fuerza de cada tramo (0 = pausa, 255 = máxima).
 */
enum class PatronVibracion(
    val descripcion: String,
    val predefinido: Int?,
    val tiempos: LongArray,
    val amplitudes: IntArray
) {
    /** Clic firme (como el de confirmar del sistema): la acción se completó. */
    EXITO(
        "Un clic firme: la acción se completó",
        VibrationEffect.EFFECT_HEAVY_CLICK,
        longArrayOf(0, 60), intArrayOf(0, 255)
    ),

    /** Doble clic "toc-toc" (el mismo del doble toque del sistema): falta un dato o algo no está bien llenado. */
    FALTA_ALGO(
        "Doble toque (toc-toc): falta un dato",
        VibrationEffect.EFFECT_DOUBLE_CLICK,
        longArrayOf(0, 50, 100, 50), intArrayOf(0, 255, 0, 255)
    ),

    /** Zumbido largo, como al poner mal el PIN o la huella: la acción no se pudo hacer. */
    ERROR(
        "Zumbido largo: no se pudo completar",
        null,
        longArrayOf(0, 300), intArrayOf(0, 255)
    ),

    /** Dos zumbidos iguales, el patrón clásico de notificación de Android: llegó un aviso nuevo. */
    AVISO(
        "Dos zumbidos (como un mensaje): llegó una notificación",
        null,
        longArrayOf(0, 250, 250, 250), intArrayOf(0, 255, 0, 255)
    )
}

object Vibracion {
    private const val PREFERENCIAS = "habilio_preferencias"
    private const val CLAVE_ACTIVAS = "vibraciones_activas"

    /** Ajuste propio de la app (activado por defecto). */
    fun activas(contexto: Context): Boolean =
        try {
            contexto.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE).getBoolean(CLAVE_ACTIVAS, true)
        } catch (_: Exception) { true }

    fun cambiarActivas(contexto: Context, activas: Boolean) {
        try {
            contexto.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE).edit().putBoolean(CLAVE_ACTIVAS, activas).apply()
        } catch (_: Exception) {}
    }

    /** Respeta el ajuste "Vibrar al tocar" del teléfono: si la persona lo apagó, la app tampoco vibra. */
    private fun hapticaDelSistemaActiva(contexto: Context): Boolean =
        try {
            Settings.System.getInt(contexto.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
        } catch (_: Exception) { true }

    private fun vibrador(contexto: Context): Vibrator? =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                contexto.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                contexto.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Exception) { null }

    /**
     * En Android 11+ el teléfono dice si tiene el efecto afinado. Si responde que no, se usa el patrón de respaldo
     * (más fuerte) en vez de la imitación genérica del sistema, que en motores baratos casi no se siente.
     */
    private fun soportaEfecto(v: Vibrator, efecto: Int): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            v.areAllEffectsSupported(efecto) != Vibrator.VIBRATION_EFFECT_SUPPORT_NO
        } else true

    /**
     * Vibra con el patrón indicado. [forzar] ignora los ajustes (solo para la vista previa del interruptor de
     * "Vibraciones"). Nunca lanza errores: si el teléfono no vibra, no pasa nada.
     */
    fun vibrar(contexto: Context, patron: PatronVibracion, forzar: Boolean = false) {
        // La señal visual se muestra aunque la vibración esté apagada (también sirve a quien no siente vibrar)
        if (!forzar) {
            Retroalimentacion.emitir(patron)
            // El sonido tiene su propio interruptor: suena aunque la vibración esté apagada (y al revés)
            Sonidos.reproducir(contexto, patron)
        }
        if (!forzar && (!activas(contexto) || !hapticaDelSistemaActiva(contexto))) return
        val v = vibrador(contexto) ?: return
        try {
            if (!v.hasVibrator()) return
            val predefinido = patron.predefinido
            if (predefinido != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && soportaEfecto(v, predefinido)) {
                v.vibrate(VibrationEffect.createPredefined(predefinido))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val efecto = if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(patron.tiempos, patron.amplitudes, -1)
                else VibrationEffect.createWaveform(patron.tiempos, -1)
                v.vibrate(efecto)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(patron.tiempos, -1)
            }
        } catch (_: Exception) {}
    }

    fun exito(contexto: Context) = vibrar(contexto, PatronVibracion.EXITO)
    fun faltaAlgo(contexto: Context) = vibrar(contexto, PatronVibracion.FALTA_ALGO)
    fun error(contexto: Context) = vibrar(contexto, PatronVibracion.ERROR)
    fun aviso(contexto: Context) = vibrar(contexto, PatronVibracion.AVISO)
}

/**
 * Interruptor "Vibraciones" para Mi perfil y Mi taller. Al activarlo vibra una vez para que la persona sienta
 * cómo es, y explica qué significa cada patrón.
 */
@Composable
fun SeccionVibraciones(modifier: Modifier = Modifier) {
    val contexto = LocalContext.current
    var activas by remember { mutableStateOf(Vibracion.activas(contexto)) }
    HabilioTarjeta(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HabilioTheme.alturaMinima(48.dp))
                .toggleable(value = activas, role = Role.Switch, onValueChange = { nuevo ->
                    activas = nuevo
                    Vibracion.cambiarActivas(contexto, nuevo)
                    if (nuevo) Vibracion.vibrar(contexto, PatronVibracion.EXITO)
                })
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(HabilioTheme.FondoAmarilloSuave),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Vibration, contentDescription = null, tint = HabilioTheme.AmarilloAcentoTexto, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Vibraciones", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = HabilioTheme.TextoPrimario)
                Text("El teléfono vibra para confirmar tus acciones", fontSize = 12.sp, color = HabilioTheme.TextoSecundario)
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = activas, onCheckedChange = null)
        }
        if (activas) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                PatronVibracion.values().forEach {
                    Text("• ${it.descripcion}", fontSize = 12.sp, color = HabilioTheme.TextoSecundario, lineHeight = 17.sp)
                }
                Text(
                    "Si apagaste \"Vibrar al tocar\" en los ajustes del teléfono, la app tampoco vibra.",
                    fontSize = 11.sp, color = HabilioTheme.TextoSecundario, lineHeight = 15.sp
                )
            }
        }
    }
}
