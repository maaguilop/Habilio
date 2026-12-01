package com.habilio.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage

/**
 * Fila de miniaturas de las fotos que se adjuntaron a una solicitud. Al tocar una se abre [VisorFotos] en
 * pantalla completa en esa foto. [descripcion] se usa para lectores de pantalla ("Foto 2 de 3 del problema").
 */
@Composable
fun GaleriaFotosSolicitud(
    urls: List<String>,
    modifier: Modifier = Modifier,
    tamano: Dp = 96.dp,
    descripcion: String = "del problema"
) {
    var abiertaEn by remember { mutableStateOf<Int?>(null) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.horizontalScroll(rememberScrollState())
    ) {
        urls.forEachIndexed { i, url ->
            Box(contentAlignment = Alignment.BottomEnd) {
                AsyncImage(
                    model = url,
                    contentDescription = "Abrir foto ${i + 1} de ${urls.size} $descripcion",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(tamano)
                        .clip(RoundedCornerShape(10.dp))
                        .background(HabilioTheme.SuperficieElevada)
                        .clickable(role = Role.Button) { abiertaEn = i }
                )
                // Pista visual de que se puede abrir
                Box(
                    modifier = Modifier.padding(4.dp).size(22.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.ZoomIn, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
    abiertaEn?.let { inicio ->
        VisorFotos(urls = urls, fotoInicial = inicio, descripcion = descripcion, alCerrar = { abiertaEn = null })
    }
}

/**
 * Visor a pantalla completa: desliza de lado para pasar de foto, pellizca o toca dos veces para acercar,
 * y toca la X (o el botón atrás) para cerrar.
 */
@Composable
fun VisorFotos(urls: List<String>, fotoInicial: Int, descripcion: String, alCerrar: () -> Unit) {
    DialogoHabilio(
        onDismissRequest = alCerrar,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val pager = rememberPagerState(initialPage = fotoInicial.coerceIn(0, (urls.size - 1).coerceAtLeast(0))) { urls.size }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { pagina ->
                FotoConZoom(url = urls[pagina], descripcion = "Foto ${pagina + 1} de ${urls.size} $descripcion")
            }

            // Barra superior: contador y cerrar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (urls.size > 1) {
                    Text(
                        "${pager.currentPage + 1} de ${urls.size}",
                        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = alCerrar,
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar foto", tint = Color.White)
                }
            }

            // Pista y puntos de posición abajo
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (urls.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(urls.size) { i ->
                            Box(
                                modifier = Modifier.size(if (i == pager.currentPage) 9.dp else 7.dp).clip(CircleShape)
                                    .background(if (i == pager.currentPage) Color.White else Color.White.copy(alpha = 0.4f))
                            )
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                }
                Text(
                    if (urls.size > 1) "Desliza para ver las demás · Toca dos veces para acercar"
                    else "Pellizca o toca dos veces para acercar",
                    color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp
                )
            }
        }
    }
}

/**
 * Una foto que se puede acercar (pellizcar o doble toque) y mover cuando está acercada. Sin acercar, el deslizar
 * de un dedo no se toma aquí, así el visor puede pasar a la foto siguiente.
 */
@Composable
private fun FotoConZoom(url: String, descripcion: String) {
    var escala by remember { mutableFloatStateOf(1f) }
    var desplazamiento by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { punto ->
                    if (escala > 1f) {
                        escala = 1f; desplazamiento = Offset.Zero
                    } else {
                        // Acerca hacia donde se tocó
                        escala = 2.5f
                        val centro = Offset(size.width / 2f, size.height / 2f)
                        desplazamiento = (centro - punto) * 1.5f
                    }
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val evento = awaitPointerEvent()
                        val variosDedos = evento.changes.count { it.pressed } > 1
                        if (variosDedos || escala > 1f) {
                            escala = (escala * evento.calculateZoom()).coerceIn(1f, 4f)
                            desplazamiento = if (escala > 1f) {
                                val maxX = size.width * (escala - 1f) / 2f
                                val maxY = size.height * (escala - 1f) / 2f
                                val nuevo = desplazamiento + evento.calculatePan()
                                Offset(nuevo.x.coerceIn(-maxX, maxX), nuevo.y.coerceIn(-maxY, maxY))
                            } else Offset.Zero
                            evento.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (evento.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = url,
            contentDescription = descripcion,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = escala; scaleY = escala
                    translationX = desplazamiento.x; translationY = desplazamiento.y
                }
        )
    }
}
