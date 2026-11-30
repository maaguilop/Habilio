package com.habilio.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max

/** RF-07: tres niveles de texto. El nivel "muy grande" equivale al 160 % de RNF-04. */
val NIVELES_TEXTO = listOf(
    Triple("Normal", "100%", 1.00f),
    Triple("Grande", "130%", 1.30f),
    Triple("Muy grande", "160%", 1.60f)
)

fun ajustarEscalaGuardada(valor: Float): Float =
    NIVELES_TEXTO.minByOrNull { abs(it.third - valor) }?.third ?: 1.0f

/** Convierte una fecha ISO de Supabase (UTC) a "23/11/2026 14:05" en la hora del teléfono. */
fun formatearFechaEvento(iso: String): String {
    if (iso.isBlank()) return ""
    return try {
        val entrada = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val fecha = entrada.parse(iso.take(19)) ?: return iso
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX")).format(fecha)
    } catch (_: Exception) { iso.take(16).replace('T', ' ') }
}

/** Texto en lenguaje claro para cada evento de la línea de tiempo. */
fun textoEvento(e: EventoSolicitud): String {
    val quien = if (e.actorRol == "cliente") "La persona que solicita" else "La persona especialista"
    val extra = if (e.detalle.isNotBlank()) ": ${e.detalle}" else ""
    return when (e.tipo) {
        TipoEvento.CREADA -> "Solicitud enviada"
        TipoEvento.ACEPTADA -> "$quien aceptó el servicio"
        TipoEvento.RECHAZADA -> "$quien rechazó la solicitud"
        TipoEvento.TERMINADA -> "$quien marcó el trabajo como terminado"
        TipoEvento.CONFIRMADA -> "$quien confirmó que el trabajo quedó concluido"
        TipoEvento.CANCELADA -> "$quien canceló$extra"
        TipoEvento.PRESUPUESTO_PROPUESTO -> "$quien propuso un presupuesto$extra"
        TipoEvento.PRESUPUESTO_ACEPTADO -> "$quien aceptó el presupuesto$extra"
        TipoEvento.PRESUPUESTO_RECHAZADO -> "$quien rechazó el presupuesto$extra"
        TipoEvento.DESACUERDO_ABIERTO -> "$quien reportó un desacuerdo$extra"
        TipoEvento.DESACUERDO_RESPONDIDO -> "$quien respondió al desacuerdo"
        TipoEvento.DESACUERDO_RESUELTO -> "El desacuerdo se marcó como resuelto"
        TipoEvento.DESACUERDO_ESCALADO -> "El desacuerdo se envió a revisión del equipo Habilio"
        else -> e.tipo
    }
}

// ----------------------------------------------------------------------------
// CENTRO DE NOTIFICACIONES: cada aviso dice quién hizo qué, en cuál solicitud y qué conviene hacer después
// ----------------------------------------------------------------------------

/** Texto de una notificación ya redactado para la persona que la recibe. */
data class TextoNotificacion(val titulo: String, val detalle: String, val queHacer: String)

/**
 * Redacta una notificación con el nombre de la otra persona. [sol] puede ser null si la solicitud ya no está en la
 * lista de la persona; en ese caso se usa un texto general.
 */
fun redactarNotificacion(e: EventoSolicitud, sol: SolicitudItem?): TextoNotificacion {
    val quien = when {
        sol == null -> if (e.actorRol == "cliente") "La persona que solicita" else "La persona especialista"
        e.actorRol == "cliente" -> sol.nombreCliente
        else -> sol.nombreTrabajador
    }
    val d = e.detalle.trim()
    fun con(prefijo: String) = if (d.isBlank()) "" else "$prefijo$d"
    return when (e.tipo) {
        TipoEvento.CREADA -> TextoNotificacion("$quien te envió una nueva solicitud", "",
            "Revísala para aceptarla o rechazarla.")
        TipoEvento.ACEPTADA -> TextoNotificacion("$quien aceptó tu solicitud", "",
            "Ya puedes ver su teléfono para ponerse de acuerdo.")
        TipoEvento.RECHAZADA -> TextoNotificacion("$quien rechazó tu solicitud", "",
            "Puedes buscar a otra persona especialista disponible.")
        TipoEvento.TERMINADA -> TextoNotificacion("$quien marcó el trabajo como terminado", "",
            "Revisa el resultado y confirma. Si algo no quedó bien, reporta un desacuerdo.")
        TipoEvento.CONFIRMADA -> TextoNotificacion("$quien confirmó que el trabajo quedó concluido", "",
            "El servicio quedó cerrado.")
        TipoEvento.CANCELADA -> TextoNotificacion("$quien canceló la solicitud", con("Motivo: "),
            if (d.startsWith(SupabaseService.MOTIVO_CIERRE_POR_BLOQUEO))
                "Si ya habías aceptado y avanzado en el trabajo, puedes reportar un desacuerdo durante " +
                    "${SupabaseService.DIAS_DESACUERDO_TRAS_CIERRE} días en \"Presupuesto e historial\". Va directo a revisión del equipo Habilio."
            else "La solicitud queda guardada en tu historial.")
        TipoEvento.PRESUPUESTO_PROPUESTO -> TextoNotificacion("$quien te propuso un presupuesto", d,
            "Acéptalo o recházalo en \"Presupuesto e historial\".")
        TipoEvento.PRESUPUESTO_ACEPTADO -> TextoNotificacion("$quien aceptó tu presupuesto", con("Monto acordado: "),
            "Ese es ahora el monto acordado del servicio.")
        TipoEvento.PRESUPUESTO_RECHAZADO -> TextoNotificacion("$quien rechazó tu presupuesto", con("Monto propuesto: "),
            "Puedes enviar una nueva propuesta en \"Presupuesto e historial\".")
        TipoEvento.DESACUERDO_ABIERTO -> TextoNotificacion("$quien reportó un desacuerdo", con("Motivo: "),
            "Respóndelo en \"Presupuesto e historial\".")
        TipoEvento.DESACUERDO_RESPONDIDO -> TextoNotificacion("$quien respondió al desacuerdo", con("Respuesta: "),
            "Revisa la respuesta y márcalo como resuelto o envíalo a revisión.")
        TipoEvento.DESACUERDO_RESUELTO -> TextoNotificacion("$quien marcó el desacuerdo como resuelto", "", "")
        TipoEvento.DESACUERDO_ESCALADO -> if (d == SupabaseService.MOTIVO_REVISION_POR_BLOQUEO) {
            TextoNotificacion(
                "Tu solicitud con $quien pasó a revisión del equipo Habilio",
                "La otra persona cerró el contacto cuando el trabajo ya estaba marcado como terminado. El trabajo no se canceló.",
                "Agrega tu versión en \"Presupuesto e historial\" para que el equipo la tome en cuenta."
            )
        } else TextoNotificacion("$quien envió un desacuerdo a revisión del equipo Habilio",
            con("Motivo: "), "Puedes agregar tu versión en \"Presupuesto e historial\".")
        else -> TextoNotificacion(textoEvento(e), "", "")
    }
}

/**
 * Evento con que se cerró una solicitud al bloquear, si fue así. La parte que NO la cerró puede reportar un
 * desacuerdo durante [SupabaseService.DIAS_DESACUERDO_TRAS_CIERRE] días si la solicitud ya se había aceptado.
 */
fun eventoCierrePorBloqueo(sol: SolicitudItem, eventos: List<EventoSolicitud>): EventoSolicitud? {
    if (sol.estado != "cancelada") return null
    return eventos.lastOrNull { it.tipo == TipoEvento.CANCELADA && it.detalle.startsWith(SupabaseService.MOTIVO_CIERRE_POR_BLOQUEO) }
}

/** Fecha límite para reclamar un cierre por bloqueo, o null si no se puede leer la fecha del evento. */
fun limiteDesacuerdoTrasCierre(cierre: EventoSolicitud): java.util.Date? = try {
    val entrada = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    entrada.parse(cierre.creadoEn.take(19))?.let {
        java.util.Date(it.time + SupabaseService.DIAS_DESACUERDO_TRAS_CIERRE * 24L * 60L * 60L * 1000L)
    }
} catch (_: Exception) { null }

/** Avisos que se atienden en "Presupuesto e historial": al abrirlos se lleva a esa sección. */
val TIPOS_AVISO_DE_ACUERDOS = setOf(
    TipoEvento.PRESUPUESTO_PROPUESTO, TipoEvento.PRESUPUESTO_ACEPTADO, TipoEvento.PRESUPUESTO_RECHAZADO,
    TipoEvento.DESACUERDO_ABIERTO, TipoEvento.DESACUERDO_RESPONDIDO, TipoEvento.DESACUERDO_RESUELTO,
    TipoEvento.DESACUERDO_ESCALADO
)

/** Nombre del estado de una solicitud para mostrarlo a las personas. */
fun nombreEstadoSolicitud(estado: String): String = when (estado) {
    "pendiente" -> "Pendiente"
    "en_ejecucion" -> "En ejecución"
    "esperando_confirmacion" -> "Esperando confirmación"
    "completado" -> "Completada"
    "cancelada" -> "Cancelada"
    "rechazado" -> "Rechazada"
    else -> estado.replaceFirstChar { it.uppercase() }
}

/** "Hace 5 min", "Hace 3 h", "Ayer, 14:20" o la fecha completa si es más antigua. */
fun fechaRelativaEvento(iso: String): String {
    if (iso.isBlank()) return ""
    return try {
        val entrada = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val fecha = entrada.parse(iso.take(19)) ?: return formatearFechaEvento(iso)
        val minutos = (System.currentTimeMillis() - fecha.time) / 60_000L
        val hora = SimpleDateFormat("HH:mm", Locale("es", "MX")).format(fecha)
        val dia = SimpleDateFormat("yyyyMMdd", Locale.US)
        val ayer = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }.time
        when {
            minutos < 1 -> "Hace un momento"
            minutos < 60 -> "Hace $minutos min"
            minutos < 12 * 60 -> "Hace ${minutos / 60} h"
            dia.format(fecha) == dia.format(java.util.Date()) -> "Hoy, $hora"
            dia.format(fecha) == dia.format(ayer) -> "Ayer, $hora"
            else -> formatearFechaEvento(iso)
        }
    } catch (_: Exception) { formatearFechaEvento(iso) }
}

// ----------------------------------------------------------------------------
// CALIFICACIÓN COMPLETA (Acta 29/11/2026, ajuste al hallazgo 15)
// Las estrellas deben poder comprobarse con trabajos reales: la calificación solo cuenta completa cuando la
// persona especialista tiene al menos 2 trabajos con fotos publicados en su portafolio.
// ----------------------------------------------------------------------------
const val TRABAJOS_PARA_CALIFICACION_COMPLETA = 2

/** Calificación de una persona especialista y si ya está respaldada por trabajos publicados. */
data class EstadoCalificacion(val promedio: Double, val totalResenas: Int, val trabajosPublicados: Int) {
    val tieneResenas: Boolean get() = totalResenas > 0
    /** La calificación está respaldada por al menos [TRABAJOS_PARA_CALIFICACION_COMPLETA] trabajos con fotos. */
    val completa: Boolean get() = trabajosPublicados >= TRABAJOS_PARA_CALIFICACION_COMPLETA
    val trabajosFaltantes: Int get() = (TRABAJOS_PARA_CALIFICACION_COMPLETA - trabajosPublicados).coerceAtLeast(0)
    val esCincoEstrellas: Boolean get() = tieneResenas && promedio >= 4.95
    /** Se avisa a la persona especialista cuando ya tiene reseñas pero le faltan trabajos publicados. */
    val debeAvisarPublicar: Boolean get() = tieneResenas && !completa
}

/**
 * Calcula el estado con las reseñas y las fotos ya cargadas. [trabajosPublicados] cuenta trabajos (un antes/después
 * es un solo trabajo), no fotos sueltas.
 */
fun estadoCalificacion(estrellas: List<Int>, trabajosPublicados: Int, calificacionGuardada: Double = 0.0): EstadoCalificacion =
    EstadoCalificacion(
        promedio = if (estrellas.isNotEmpty()) estrellas.average() else calificacionGuardada,
        totalResenas = estrellas.size,
        trabajosPublicados = trabajosPublicados
    )

/** Texto del aviso que ve la persona especialista en "Mi taller" cuando su calificación aún no está completa. */
fun textoAvisoCalificacionIncompleta(estado: EstadoCalificacion): String {
    val faltan = if (estado.trabajosFaltantes == 1) "1 trabajo más" else "${estado.trabajosFaltantes} trabajos más"
    val inicio = if (estado.esCincoEstrellas) "¡Tus clientes te dieron 5 estrellas! "
    else "Ya tienes ${estado.totalResenas} ${if (estado.totalResenas == 1) "reseña" else "reseñas"}. "
    return inicio + "Para obtener tu calificación completa, publica al menos $TRABAJOS_PARA_CALIFICACION_COMPLETA trabajos " +
        "con fotos en tu portafolio. Llevas ${estado.trabajosPublicados} de $TRABAJOS_PARA_CALIFICACION_COMPLETA: te falta $faltan."
}

fun calcularInsignias(esp: PerfilUsuario, evidencias: List<EvidenciaItem>, resenas: List<ResenaItem>): List<Insignia> {
    val trabajos = agruparEvidencias(evidencias)
    val perfilCompleto = esp.fotoUrl.isNotBlank() && esp.descripcion.isNotBlank() &&
        esp.especialidad.isNotBlank() && esp.zona.isNotBlank() && esp.disponibilidad.isNotBlank()
    return listOf(
        Insignia("Trabajos publicados", "3 o más trabajos con fotos propias publicados en su portafolio",
            trabajos.size >= 3, Icons.Default.PhotoLibrary),
        Insignia("Antes y después", "Al menos 1 trabajo con foto de antes y de después",
            trabajos.any { it.esComparativo }, Icons.Default.Compare),
        Insignia("Con reseñas de clientes", "3 o más reseñas de servicios concluidos en Habilio",
            resenas.size >= 3, Icons.Default.RateReview),
        Insignia("Valoración alta",
            "Promedio de 4.5 estrellas o más con al menos 5 reseñas y $TRABAJOS_PARA_CALIFICACION_COMPLETA trabajos con fotos publicados",
            resenas.size >= 5 && esp.calificacion >= 4.5 && trabajos.size >= TRABAJOS_PARA_CALIFICACION_COMPLETA, Icons.Default.Star),
        Insignia("Perfil completo", "Foto, descripción, especialidad, zona y disponibilidad registradas",
            perfilCompleto, Icons.Default.AssignmentTurnedIn)
    )
}

fun datosTutorValidos(nombre: String, telefono: String, parentesco: String) =
    nombre.trim().length >= 3 && telefono.filter { it.isDigit() }.length >= 10 && parentesco.isNotBlank()

fun armarDescripcionProfesional(queHaces: String, comoAprendiste: String, queDebenSaber: String): String =
    listOf(queHaces, comoAprendiste, queDebenSaber).map { it.trim().trimEnd('.') }.filter { it.isNotBlank() }
        .joinToString(". ").let { if (it.isBlank()) "" else "$it." }


// ---------------------------------------------------------------------------------------------
// Privacidad y ubicación: la solicitud guarda "zona||dirección exacta". Antes de que la persona
// especialista acepte el trabajo solo puede ver la zona general; la dirección exacta se comparte
// únicamente si quien solicita lo permite y solo después de la aceptación.
// ---------------------------------------------------------------------------------------------
const val SEPARADOR_UBICACION = "||"

private val ESTADOS_TRABAJO_ACEPTADO = setOf("en_ejecucion", "esperando_confirmacion", "completado")

/**
 * Protección de datos de contacto (Acta #25): el teléfono de la otra persona solo se muestra cuando el servicio
 * ya fue aceptado. Antes de eso la comunicación y los datos quedan dentro de Habilio.
 */
fun puedeVerContacto(estado: String): Boolean = estado in ESTADOS_TRABAJO_ACEPTADO

fun armarUbicacionSolicitud(zona: String, direccionExacta: String, compartirExacta: Boolean): String {
    val z = zona.trim()
    val d = direccionExacta.trim()
    return if (compartirExacta && d.isNotBlank()) "$z$SEPARADOR_UBICACION$d" else z
}

fun ubicacionZona(ubicacion: String): String = ubicacion.substringBefore(SEPARADOR_UBICACION).trim()

fun ubicacionExacta(ubicacion: String): String =
    if (ubicacion.contains(SEPARADOR_UBICACION)) ubicacion.substringAfter(SEPARADOR_UBICACION).trim() else ""

/** Lo que ve quien solicita (sin el separador interno). */
fun ubicacionParaCliente(ubicacion: String): String =
    listOf(ubicacionZona(ubicacion), ubicacionExacta(ubicacion)).filter { it.isNotBlank() }.joinToString(", ")

/** Lo que ve la persona especialista: solo la zona hasta que el trabajo es aceptado. */
fun ubicacionParaEspecialista(solicitud: SolicitudItem): String =
    if (solicitud.estado in ESTADOS_TRABAJO_ACEPTADO) ubicacionParaCliente(solicitud.ubicacion)
    else ubicacionZona(solicitud.ubicacion)

// ---------------------------------------------------------------------------------------------
// Autenticación: política de contraseña y límite de intentos de inicio de sesión.
// ---------------------------------------------------------------------------------------------
const val MIN_CONTRASENA = 8
const val TEXTO_REQUISITOS_CONTRASENA = "Mínimo 8 caracteres, con al menos una letra y un número"

/** Devuelve null si la contraseña cumple la política, o el motivo por el que no. */
fun errorContrasena(contrasena: String): String? = when {
    contrasena.length < MIN_CONTRASENA -> "Usa al menos $MIN_CONTRASENA caracteres."
    contrasena.none { it.isLetter() } -> "Incluye al menos una letra."
    contrasena.none { it.isDigit() } -> "Incluye al menos un número."
    else -> null
}

fun contrasenaValida(contrasena: String): Boolean = errorContrasena(contrasena) == null

/**
 * Límite de intentos en el dispositivo: tras 5 fallos seguidos se bloquea el inicio de sesión y el
 * tiempo de espera crece (30 s, 60 s, 2 min... hasta 15 min). Es una capa adicional: el límite real
 * debe configurarse también en el servidor (Supabase Auth > rate limits).
 */
object LimitadorIntentosLogin {
    private const val MAX_INTENTOS = 5
    private const val BASE_MS = 30_000L
    private const val TOPE_MS = 15 * 60_000L
    private var fallos = 0
    private var bloqueos = 0
    private var bloqueadoHasta = 0L

    @Synchronized
    fun segundosRestantes(): Int {
        val resta = bloqueadoHasta - System.currentTimeMillis()
        return if (resta > 0) ((resta + 999) / 1000).toInt() else 0
    }

    @Synchronized
    fun registrarFallo() {
        fallos++
        if (fallos >= MAX_INTENTOS) {
            val espera = minOf(BASE_MS shl minOf(bloqueos, 5), TOPE_MS)
            bloqueadoHasta = System.currentTimeMillis() + espera
            bloqueos++
            fallos = 0
        }
    }

    @Synchronized
    fun registrarExito() {
        fallos = 0
        bloqueos = 0
        bloqueadoHasta = 0L
    }
}
