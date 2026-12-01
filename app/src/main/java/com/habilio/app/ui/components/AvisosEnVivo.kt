package com.habilio.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Cada vez que llega una notificación nueva sube [version]. Las secciones que cargan sus propios datos (por
 * ejemplo "Presupuesto e historial") la usan como clave para volver a consultar solas, aunque el estado de la
 * solicitud no haya cambiado (una propuesta de presupuesto nueva no cambia el estado).
 */
object ActualizacionesEnVivo {
    var version by mutableIntStateOf(0)
        private set

    fun avisar() { version += 1 }
}

/** Lo que muestra el aviso emergente: la notificación más reciente y cuántas llegaron juntas. */
data class AvisoEmergenteDatos(val evento: EventoSolicitud, val solicitud: SolicitudItem?, val total: Int)

/** Tiempo que el aviso queda en pantalla si nadie lo toca. */
private const val DURACION_AVISO_MS = 6_000L

/**
 * Tarjeta que baja desde arriba cuando llega una notificación, sin que la persona tenga que abrir la campana.
 * Tocarla lleva a la solicitud; la X la cierra; se va sola a los 6 s. TalkBack la lee en cuanto aparece.
 */
@Composable
fun AvisoEmergente(
    aviso: AvisoEmergenteDatos?,
    alVer: (EventoSolicitud) -> Unit,
    alCerrar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animar = animacionesActivas()
    // Se cierra solo; si llega otro aviso mientras tanto, el tiempo vuelve a empezar
    LaunchedEffect(aviso) {
        if (aviso != null) {
            delay(DURACION_AVISO_MS)
            alCerrar()
        }
    }
    // Conserva el último contenido durante la animación de salida
    var ultimo by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(aviso) }
    if (aviso != null) ultimo = aviso

    AnimatedVisibility(
        visible = aviso != null,
        modifier = modifier,
        // Baja con un pequeño rebote al final (resorte), como las notificaciones del sistema
        enter = if (animar) slideInVertically(
            spring(dampingRatio = 0.6f, stiffness = 380f, visibilityThreshold = IntOffset.VisibilityThreshold)
        ) { -it } + fadeIn(tween(180)) else EnterTransition.None,
        exit = if (animar) slideOutVertically(tween(220)) { -it } + fadeOut(tween(180)) else ExitTransition.None
    ) {
        val datos = ultimo ?: return@AnimatedVisibility
        val texto = redactarNotificacion(datos.evento, datos.solicitud)
        val estilo = estiloAviso(datos.evento.tipo)

        // Al aparecer (y con cada aviso nuevo): el ícono se balancea como una campana y emite dos ondas,
        // y una barra abajo se vacía en 6 s para mostrar cuánto falta para que el aviso se cierre solo
        val giroIcono = remember { Animatable(0f) }
        val onda = remember { Animatable(0f) }
        val restante = remember { Animatable(1f) }
        LaunchedEffect(datos) {
            restante.snapTo(1f)
            if (!animar) return@LaunchedEffect
            launch { restante.animateTo(0f, tween(DURACION_AVISO_MS.toInt(), easing = LinearEasing)) }
            delay(180) // deja que termine de bajar
            launch {
                repeat(2) {
                    onda.snapTo(0f)
                    onda.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
                }
                onda.snapTo(0f)
            }
            giroIcono.snapTo(0f)
            for (angulo in floatArrayOf(-22f, 20f, -15f, 11f, -7f, 3f, 0f)) {
                giroIcono.animateTo(angulo, tween(75))
            }
        }
        HabilioTarjeta(
            colorBorde = HabilioTheme.AmarilloPrimario,
            grosorBorde = 1.5.dp,
            radioEsquina = 16.dp,
            paddingInterno = 12.dp,
            alClick = { alVer(datos.evento) },
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    // Onda que sale del ícono y se desvanece
                    if (onda.value > 0f) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .graphicsLayer {
                                    val escala = 1f + onda.value * 0.7f
                                    scaleX = escala; scaleY = escala
                                    alpha = (1f - onda.value) * 0.5f
                                }
                                .clip(CircleShape)
                                .background(estilo.color)
                        )
                    }
                    Box(
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(estilo.fondo),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            estilo.icono, contentDescription = null, tint = estilo.color,
                            modifier = Modifier.size(20.dp).graphicsLayer {
                                rotationZ = giroIcono.value
                                transformOrigin = TransformOrigin(0.5f, 0.15f) // gira desde arriba, como colgado
                            }
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (datos.total > 1) "${datos.total} notificaciones nuevas" else "Notificación nueva",
                        fontSize = 12.sp, fontWeight = FontWeight.Bold, color = HabilioTheme.AmarilloAcentoTexto
                    )
                    Text(
                        texto.titulo, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = HabilioTheme.TextoPrimario,
                        lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Text("Toca para ver la solicitud", fontSize = 12.sp, color = HabilioTheme.TextoSecundario)
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = alCerrar, modifier = Modifier.heightIn(min = HabilioTheme.alturaMinima(48.dp))) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar aviso", tint = HabilioTheme.TextoSecundario)
                }
            }
            if (animar) {
                // Tiempo restante antes de que el aviso se cierre solo
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
                        .background(HabilioTheme.BordeTarjeta)
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(restante.value).height(3.dp).clip(CircleShape)
                            .background(HabilioTheme.AmarilloPrimario)
                    )
                }
            }
        }
    }
}
