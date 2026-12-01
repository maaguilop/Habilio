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

/**
 * Insignias que la persona especialista ya vio en este teléfono. Sirve para que una insignia brille solo la
 * primera vez que aparece como obtenida.
 */
private object InsigniasVistas {
    private fun clave(espId: String) = "insignias_vistas_$espId"

    fun leer(contexto: Context, espId: String): Set<String> =
        try {
            contexto.getSharedPreferences(AppConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(clave(espId), emptySet())?.toSet() ?: emptySet()
        } catch (_: Exception) { emptySet() }

    /** Guarda exactamente las obtenidas ahora: si alguna se pierde y se vuelve a ganar, brillará otra vez. */
    fun guardar(contexto: Context, espId: String, obtenidas: Set<String>) {
        try {
            contexto.getSharedPreferences(AppConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putStringSet(clave(espId), obtenidas).apply()
        } catch (_: Exception) {}
    }
}

/**
 * Panel que muestra las insignias y, siempre, el requisito de cada una (obtenida o pendiente).
 * [esPropio] = true en Mi taller: las insignias recién ganadas brillan y llevan la etiqueta "¡Nueva!" una vez.
 */
@Composable
fun PanelInsignias(
    esp: PerfilUsuario,
    evidencias: List<EvidenciaItem>,
    resenas: List<ResenaItem>,
    esPropio: Boolean = false
) {
    val contexto = androidx.compose.ui.platform.LocalContext.current
    val insignias = remember(esp, evidencias, resenas) { calcularInsignias(esp, evidencias, resenas) }
    val obtenidas = insignias.filter { it.obtenida }.map { it.nombre }.toSet()
    // Lo visto se lee una sola vez al abrir el panel: así "¡Nueva!" no desaparece en cuanto se guarda, y una
    // insignia que se gana mientras los datos terminan de cargar también cuenta como nueva
    val vistasAlAbrir = remember(esp.id) {
        if (!esPropio || esp.id.isBlank()) null else InsigniasVistas.leer(contexto, esp.id)
    }
    val nuevas = if (vistasAlAbrir == null) emptySet() else obtenidas - vistasAlAbrir
    LaunchedEffect(obtenidas) {
        if (esPropio && esp.id.isNotBlank()) InsigniasVistas.guardar(contexto, esp.id, obtenidas)
    }
    HabilioTarjeta(radioEsquina = 14.dp, paddingInterno = 14.dp) {
        Text("Insignias", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = HabilioTheme.TextoPrimario)
        Text("Se obtienen con requisitos que puedes comprobar en este mismo perfil. Habilio no verifica identidad.",
            fontSize = 12.sp, color = HabilioTheme.TextoSecundario, lineHeight = 17.sp)
        Spacer(Modifier.height(8.dp))
        insignias.forEach { i ->
            val esNueva = i.obtenida && i.nombre in nuevas
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (esNueva) HabilioTheme.FondoAmarilloSuave else Color.Transparent)
                    .brilloLogro(activo = esNueva, color = HabilioTheme.AmarilloPrimario)
                    .padding(vertical = 5.dp, horizontal = if (esNueva) 6.dp else 0.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    if (i.obtenida) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = if (i.obtenida) "Obtenida" else "Pendiente",
                    tint = if (i.obtenida) HabilioTheme.VerdeExito else HabilioTheme.TextoPlaceholder,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(i.nombre, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (i.obtenida) HabilioTheme.TextoPrimario else HabilioTheme.TextoSecundario)
                    Text(i.criterio, fontSize = 12.sp, color = HabilioTheme.TextoSecundario, lineHeight = 16.sp)
                }
                if (esNueva) {
                    Spacer(Modifier.width(6.dp))
                    HabilioBadge("¡Nueva!", HabilioTheme.AmarilloAcentoTexto, HabilioTheme.SuperficieTarjeta)
                }
            }
        }
    }
}
