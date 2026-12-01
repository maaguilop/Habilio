package com.habilio.app

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/**
 * Animaciones de Habilio. Todas son cortas (≤ 300 ms) y se apagan si la persona activó "Quitar animaciones"
 * en Accesibilidad (o puso la escala de animación del sistema en 0).
 */
object Movimiento {
    /** false cuando el teléfono pide no animar. Es estado observable: la UI se actualiza al cambiar el ajuste. */
    var activo by mutableStateOf(true)
        private set

    private var observando = false

    private fun leer(contexto: Context): Boolean =
        try {
            Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
        } catch (_: Exception) { true }

    /** Se llama una vez desde HabilioApp. Escucha el ajuste del sistema para reaccionar sin reiniciar la app. */
    fun iniciar(contexto: Context) {
        val app = contexto.applicationContext
        activo = leer(app)
        if (observando) return
        observando = true
        try {
            app.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) { activo = leer(app) }
                }
            )
        } catch (_: Exception) {}
    }
}

/** Atajo para leer [Movimiento.activo] dentro de la UI. */
@Composable
fun animacionesActivas(): Boolean = Movimiento.activo

/**
 * Une la vibración con lo que se ve: cada vez que [Vibracion] vibra, avisa aquí cuál fue el último botón
 * tocado, y ese botón reacciona (tiembla si falta algo o falló; se pone verde con palomita si salió bien).
 */
object Retroalimentacion {
    data class Evento(val id: Long, val patron: PatronVibracion, val boton: Any?)

    var evento by mutableStateOf<Evento?>(null)
        private set

    private var contador by mutableLongStateOf(0L)
    private var botonActivo: Any? = null
    private var momentoToque = 0L

    /** Tiempo máximo entre el toque y la respuesta (p. ej. esperar al servidor) para que el botón reaccione. */
    private const val VENTANA_MS = 15_000L

    fun tocoBoton(clave: Any) {
        botonActivo = clave
        momentoToque = SystemClock.elapsedRealtime()
    }

    /** Al cambiar de pantalla el botón anterior ya no está, así que se olvida. */
    fun olvidarBoton() { botonActivo = null }

    internal fun emitir(patron: PatronVibracion) {
        val boton = botonActivo?.takeIf { SystemClock.elapsedRealtime() - momentoToque < VENTANA_MS }
        // Cada toque produce una sola reacción: así un aviso posterior no hace temblar un botón viejo
        if (boton != null) botonActivo = null
        contador += 1
        evento = Evento(contador, patron, boton)
    }
}

/**
 * Temblor de lado a lado, como cuando se pone mal el PIN del teléfono. [fuerzaPx] es el desplazamiento máximo.
 */
suspend fun Animatable<Float, AnimationVector1D>.sacudir(fuerzaPx: Float) {
    for (f in floatArrayOf(-1f, 1f, -0.8f, 0.8f, -0.5f, 0.5f, -0.2f, 0f)) {
        animateTo(f * fuerzaPx, tween(durationMillis = 40))
    }
}

/** Aplica el desplazamiento de [sacudir] sin cambiar el tamaño ni la posición del elemento en el diseño. */
fun Modifier.desplazamientoSacudida(desplazamiento: Animatable<Float, AnimationVector1D>): Modifier =
    graphicsLayer { translationX = desplazamiento.value }

/**
 * Se encoge al 95 % mientras se mantiene presionado y regresa con un pequeño rebote al soltar, como los botones
 * del sistema. Pasa el mismo [interaccion] al componente (Button, Surface…) para que sepa cuándo está presionado.
 */
@Composable
fun Modifier.efectoPresion(interaccion: InteractionSource): Modifier {
    val presionado by interaccion.collectIsPressedAsState()
    val animar = animacionesActivas()
    val escala by animateFloatAsState(
        targetValue = if (presionado && animar) 0.95f else 1f,
        animationSpec = if (presionado) tween(90) else spring(dampingRatio = 0.5f, stiffness = 600f),
        label = "presion"
    )
    return graphicsLayer { scaleX = escala; scaleY = escala }
}

/**
 * Sección que se abre expandiéndose hacia abajo y se cierra encogiéndose, en vez de aparecer de golpe.
 * Con "Quitar animaciones" activado simplemente aparece o desaparece.
 */
@Composable
fun SeccionDesplegable(
    visible: Boolean,
    modifier: Modifier = Modifier,
    contenido: @Composable ColumnScope.() -> Unit
) {
    val animar = animacionesActivas()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (animar) expandVertically(tween(260, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) +
            fadeIn(tween(200, delayMillis = 60)) else EnterTransition.None,
        exit = if (animar) shrinkVertically(tween(220, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top) +
            fadeOut(tween(120)) else ExitTransition.None
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = contenido)
    }
}

/**
 * Destello que cruza el elemento de izquierda a derecha ([veces] pasadas), como cuando se desbloquea un logro.
 * Al terminar no dibuja nada. Sin animaciones del sistema no hace nada.
 */
@Composable
fun Modifier.brilloLogro(activo: Boolean, color: Color, veces: Int = 2): Modifier {
    val animar = animacionesActivas()
    val progreso = remember { Animatable(0f) }
    var brillando by remember { mutableStateOf(false) }
    LaunchedEffect(activo, animar) {
        if (!activo || !animar) return@LaunchedEffect
        brillando = true
        delay(350) // deja que la pantalla termine de entrar
        repeat(veces) {
            progreso.snapTo(0f)
            progreso.animateTo(1f, tween(900, easing = LinearEasing))
        }
        brillando = false
    }
    if (!brillando) return this
    return drawBehind {
        val ancho = size.width
        val x = -ancho * 0.4f + progreso.value * ancho * 1.8f
        drawRect(
            Brush.linearGradient(
                colors = listOf(Color.Transparent, color.copy(alpha = 0.45f), Color.Transparent),
                start = Offset(x - ancho * 0.25f, 0f),
                end = Offset(x + ancho * 0.25f, size.height)
            )
        )
    }
}

/**
 * Profundidad de cada pantalla. Ir a una más profunda entra desde la derecha (como abrir algo); volver a una
 * menos profunda sale hacia la derecha (como el gesto de atrás). Las del mismo nivel (pestañas de la barra
 * inferior, cambio cliente/especialista) solo se funden, como en las apps del sistema.
 */
private val RutaHabilio.nivel: Int
    get() = when (this) {
        RutaHabilio.INICIO_ROL -> 0
        RutaHabilio.LOGIN_CLIENTE, RutaHabilio.LOGIN_TRABAJADOR -> 1
        RutaHabilio.REGISTRO_CLIENTE, RutaHabilio.REGISTRO_TRABAJADOR -> 2
        RutaHabilio.BUSCADOR_CLIENTE, RutaHabilio.PERFIL_CLIENTE,
        RutaHabilio.SOLICITUDES_TRABAJADOR, RutaHabilio.TALLER_TRABAJADOR -> 3
        RutaHabilio.DETALLE_ESPECIALISTA, RutaHabilio.SEGUIMIENTO_SOLICITUD, RutaHabilio.EDITAR_PERFIL -> 4
    }

/** Transición entre pantallas para el AnimatedContent de HabilioApp. */
fun AnimatedContentTransitionScope<RutaHabilio>.transicionPantallas(animar: Boolean): ContentTransform {
    if (!animar) return EnterTransition.None togetherWith ExitTransition.None
    val desde = initialState.nivel
    val hacia = targetState.nivel
    return when {
        hacia > desde -> // Avanzar: la nueva entra desde la derecha, la anterior se corre un poco a la izquierda
            (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 4 } +
                fadeIn(tween(220, delayMillis = 60))) togetherWith
                (slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 10 } +
                    fadeOut(tween(120)))

        hacia < desde -> // Volver: al revés
            (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 10 } +
                fadeIn(tween(220, delayMillis = 60))) togetherWith
                (slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 4 } +
                    fadeOut(tween(120)))

        else -> // Mismo nivel: fundido
            fadeIn(tween(220, delayMillis = 90, easing = LinearOutSlowInEasing)) togetherWith fadeOut(tween(90))
    }
}
