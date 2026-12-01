package com.habilio.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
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
 * Sonidos cortos que acompañan a la vibración y a la animación del botón (ver [Vibracion.vibrar]).
 * Los archivos están en res/raw y se generan con herramientas/generar_sonidos.py.
 *
 * Reglas: solo suenan con el teléfono en modo normal (no en silencio ni en solo vibrar) y siguen el volumen
 * MULTIMEDIA (el que suben y bajan los botones laterales con la app abierta). No piden el foco de audio, así que
 * no interrumpen la música ni bajan su volumen; se mezclan con ella.
 *
 * Por qué multimedia: los volúmenes de "Sistema" y "Notificaciones" son independientes en muchos teléfonos
 * (Samsung, Xiaomi, Motorola…) y mucha gente los tiene en 0. Pasó en un Samsung S24 Ultra: la app reproducía
 * bien el sonido pero no se oía, con notificaciones y sistema en 0 y multimedia en 7/15. Es lo mismo que usan
 * otras apps para sus sonidos de acierto/error.
 * Si aun así no suena, el registro "HabilioSonidos" de Logcat dice en qué paso se detuvo.
 */
object Sonidos {
    private const val PREFERENCIAS = "habilio_preferencias"
    private const val CLAVE_ACTIVOS = "sonidos_activos"
    /** Un poco por debajo del volumen del sistema para que acompañen sin sobresaltar. */
    private const val VOLUMEN = 0.7f

    private var pool: SoundPool? = null
    private val ids = mutableMapOf<PatronVibracion, Int>()
    private val cargados = mutableSetOf<Int>()

    /** Se llama una vez desde HabilioApp: carga los cuatro sonidos en memoria (son ~140 KB en total). */
    fun iniciar(contexto: Context) {
        if (pool != null) return
        val app = contexto.applicationContext
        try {
            val nuevo = SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .build()
            nuevo.setOnLoadCompleteListener { _, id, estado ->
                android.util.Log.d("HabilioSonidos", "cargado id=$id estado=$estado")
                if (estado == 0) synchronized(cargados) { cargados += id }
            }
            ids[PatronVibracion.EXITO] = nuevo.load(app, R.raw.sonido_exito, 1)
            ids[PatronVibracion.FALTA_ALGO] = nuevo.load(app, R.raw.sonido_falta_algo, 1)
            ids[PatronVibracion.ERROR] = nuevo.load(app, R.raw.sonido_error, 1)
            ids[PatronVibracion.AVISO] = nuevo.load(app, R.raw.sonido_aviso, 1)
            pool = nuevo
        } catch (_: Exception) {}
    }

    /** Ajuste propio de la app (activado por defecto). */
    fun activos(contexto: Context): Boolean =
        try {
            contexto.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE).getBoolean(CLAVE_ACTIVOS, true)
        } catch (_: Exception) { true }

    fun cambiarActivos(contexto: Context, activos: Boolean) {
        try {
            contexto.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE).edit().putBoolean(CLAVE_ACTIVOS, activos).apply()
        } catch (_: Exception) {}
    }

    /** true solo con el timbre en modo normal: en silencio o en solo vibrar la app no suena. */
    private fun telefonoEnModoNormal(contexto: Context): Boolean =
        try {
            contexto.getSystemService(AudioManager::class.java)?.ringerMode == AudioManager.RINGER_MODE_NORMAL
        } catch (_: Exception) { false }

    /**
     * Reproduce el sonido del patrón. [forzar] ignora el ajuste de la app (solo para la vista previa del
     * interruptor), pero nunca el modo silencio del teléfono. Nunca lanza errores.
     */
    fun reproducir(contexto: Context, patron: PatronVibracion, forzar: Boolean = false) {
        // Registro en Logcat (filtro "HabilioSonidos") para saber por qué no sonó en un teléfono concreto
        val tag = "HabilioSonidos"
        if (!forzar && !activos(contexto)) { android.util.Log.d(tag, "$patron: ajuste apagado"); return }
        if (!telefonoEnModoNormal(contexto)) { android.util.Log.d(tag, "$patron: telefono no en modo normal"); return }
        val p = pool ?: run { android.util.Log.d(tag, "$patron: sin SoundPool"); return }
        val id = ids[patron] ?: run { android.util.Log.d(tag, "$patron: sin id"); return }
        if (synchronized(cargados) { id !in cargados }) { android.util.Log.d(tag, "$patron: id $id no cargado; cargados=$cargados"); return }
        try {
            val stream = p.play(id, VOLUMEN, VOLUMEN, 1, 0, 1f)
            android.util.Log.d(tag, "$patron: play id=$id stream=$stream")
        } catch (e: Exception) { android.util.Log.d(tag, "$patron: error ${e.message}") }
    }
}

/**
 * Interruptor "Sonidos" para Mi perfil y Mi taller, junto al de Vibraciones. Al activarlo suena el de éxito
 * para que la persona escuche cómo es.
 */
@Composable
fun SeccionSonidos(modifier: Modifier = Modifier) {
    val contexto = LocalContext.current
    var activos by remember { mutableStateOf(Sonidos.activos(contexto)) }
    HabilioTarjeta(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HabilioTheme.alturaMinima(48.dp))
                .toggleable(value = activos, role = Role.Switch, onValueChange = { nuevo ->
                    activos = nuevo
                    Sonidos.cambiarActivos(contexto, nuevo)
                    if (nuevo) Sonidos.reproducir(contexto, PatronVibracion.EXITO, forzar = true)
                })
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(HabilioTheme.FondoAzulSuave),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = HabilioTheme.AzulIcono, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Sonidos", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = HabilioTheme.TextoPrimario)
                Text("Un sonido corto acompaña cada vibración", fontSize = 12.sp, color = HabilioTheme.TextoSecundario)
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = activos, onCheckedChange = null)
        }
        if (activos) {
            Text(
                "Usa el volumen multimedia. Con el teléfono en silencio o en solo vibrar, la app no suena.",
                fontSize = 11.sp, color = HabilioTheme.TextoSecundario, lineHeight = 15.sp
            )
        }
    }
}
