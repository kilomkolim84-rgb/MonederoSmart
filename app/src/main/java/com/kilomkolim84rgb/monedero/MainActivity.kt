package com.kilomkolim84rgb.monedero

import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import android.text.InputFilter
import android.text.InputType
import android.view.ViewGroup
import android.widget.LinearLayout
import com.google.firebase.FirebaseApp
import com.google.firebase.database.*
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.delay
import androidx.compose.material3.TextField


const val CLAVE_VACIADO_A = "222777"
const val CLAVE_VACIADO_B = "333888"
const val CANAL_NOTIFICACIONES = "canal_monedero"
const val CANAL_SERVICIO = "canal_servicio"
const val ID_NOTIFICACION_SERVICIO = 12345
const val DISTANCIA_PELIGRO = 8.0
const val DISTANCIA_SEGURIDAD = 9.0
const val TIEMPO_LIMITE_SEGUNDOS = 62

data class Movimiento(
    val monedero: String = "A",
    val fechaHora: String = "",
    val detalle: String = "",
    val montoIngresado: Double = 0.0,
    val totalAcumulado: Double = 0.0,
    val codigo: String = "",
    val alias: String = ""
)

class MonederoServicio : Service() {
    private var tts: TextToSpeech? = null
    private var vozLista = false
    private lateinit var prefs: SharedPreferences
    private val TOTAL_A = "total_acumulado_a"
    private val TOTAL_B = "total_acumulado_b"
    private var escuchandoA: ValueEventListener? = null
    private var escuchandoB: ValueEventListener? = null
    private var sensoresEscucha: ValueEventListener? = null
    private var sistemaAEscucha: ValueEventListener? = null
    private var sistemaBEscucha: ValueEventListener? = null

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("MonederoPrefs", Context.MODE_PRIVATE)
        
        tts = TextToSpeech(this) { estado ->
            vozLista = estado == TextToSpeech.SUCCESS
            if(vozLista) {
                tts?.language = Locale("es", "PE")
                tts?.setPitch(1.5f)
                tts?.setSpeechRate(1.0f)
            }
        }

        crearCanalServicio()
        val notificacion = NotificationCompat.Builder(this, CANAL_SERVICIO)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("MONEDERO PAOYHAN")
            .setContentText("✅ Escuchando tickets...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        startForeground(ID_NOTIFICACION_SERVICIO, notificacion)

        escucharHistorialA()
        escucharHistorialB()
        escucharSensores()
        escucharSistemaA()
        escucharSistemaB()
    }

    private fun crearCanalServicio() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canal = NotificationChannel(CANAL_SERVICIO, "Servicio Monedero Paoyhan", NotificationManager.IMPORTANCE_LOW)
            canal.description = "Escucha tickets en segundo plano"
            getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
        }
    }

    private fun escucharHistorialA() {
    val db = FirebaseDatabase.getInstance().reference
    db.keepSynced(true)

    escuchandoA = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            for (nivel2 in snapshot.children) {
                val codigo = nivel2.child("codigo").getValue(String::class.java) ?: ""
                val monto = nivel2.child("monto").getValue(Double::class.java) ?: 0.0
                val leido = nivel2.child("leido_por_monedero").getValue(Boolean::class.java)

                // Solo notifica, NO suma aquí
                if (leido != true || codigo.length != 6 || monto <= 0.0) continue
                
                val claveNotificado = "notificado_A_$codigo"
                if (prefs.getBoolean(claveNotificado, false)) continue
                
                prefs.edit().putBoolean(claveNotificado, true).apply()
                
                //if(vozLista) tts?.speak("yape", TextToSpeech.QUEUE_FLUSH, null, null)
                mostrarNotificacion("A", monto, 0.0)
            }
        }
        override fun onCancelled(e: DatabaseError) {}
    }
    db.child("historial").addValueEventListener(escuchandoA!!)
}

    private fun escucharHistorialB() {
    val db = FirebaseDatabase.getInstance().reference
    escuchandoB = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            for (nivel2 in snapshot.children) {
                val codigo = nivel2.child("codigo").getValue(String::class.java) ?: ""
                val monto = nivel2.child("monto").getValue(Double::class.java) ?: 0.0
                val leido = nivel2.child("leido_por_monedero").getValue(Boolean::class.java)

                // Solo notifica, NO suma aquí
                if (leido != true || codigo.length != 6 || monto <= 0.0) continue
                
                val claveNotificado = "notificado_B_$codigo"
                if (prefs.getBoolean(claveNotificado, false)) continue
                
                prefs.edit().putBoolean(claveNotificado, true).apply()
                
                //if(vozLista) tts?.speak("yape", TextToSpeech.QUEUE_FLUSH, null, null)
                mostrarNotificacion("B", monto, 0.0)
            }
        }
        override fun onCancelled(e: DatabaseError) {}
    }
    db.child("monederoB/historial").addValueEventListener(escuchandoB!!)
}

    private fun escucharSensores() {
        val db = FirebaseDatabase.getInstance().reference
        sensoresEscucha = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                prefs.edit()
                    .putFloat("ultimo_voltaje", (snapshot.child("voltaje").getValue(Double::class.java) ?: 0.0).toFloat())
                    .putFloat("ultima_temperatura", (snapshot.child("temperatura").getValue(Double::class.java) ?: 0.0).toFloat())
                    .putFloat("rayos_distancia", (snapshot.child("rayos_km").getValue(Double::class.java) ?: 999.0).toFloat())
                    .putBoolean("tiene_voltaje", snapshot.hasChild("voltaje"))
                    .putBoolean("tiene_temperatura", snapshot.hasChild("temperatura"))
                    .putBoolean("tiene_rayos", snapshot.hasChild("rayos_km"))
                    .apply()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        db.child("sensores").addValueEventListener(sensoresEscucha!!)
    }

    private fun escucharSistemaA() {
        val db = FirebaseDatabase.getInstance().reference
        sistemaAEscucha = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                prefs.edit()
                    .putString("estado_a", snapshot.child("estado").getValue(String::class.java) ?: "")
                    .putString("ultima_conexion_a", snapshot.child("ultima_conexion").getValue(String::class.java) ?: "")
                    .apply()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        db.child("sistema").addValueEventListener(sistemaAEscucha!!)
    }

    private fun escucharSistemaB() {
        val db = FirebaseDatabase.getInstance().reference
        sistemaBEscucha = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                prefs.edit().putString("estado_b", snapshot.child("estado").getValue(String::class.java) ?: "").apply()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        db.child("monederoB/sistema").addValueEventListener(sistemaBEscucha!!)
    }

    private fun mostrarNotificacion(monedero: String, monto: Double, total: Double) {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val aviso = NotificationCompat.Builder(this, CANAL_NOTIFICACIONES)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("✅ MONEDERO $monedero — Pago Recibido")
            .setContentText("S/ ${String.format("%.2f", monto)}")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Monedero $monedero recibió S/ ${String.format("%.2f", monto)}\nTotal: S/ ${String.format("%.2f", total)}"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setDefaults(NotificationCompat.DEFAULT_VIBRATE)
            .build()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManagerCompat.from(this).notify(1001 + monedero.hashCode(), aviso)
        }
    }
        override fun onBind(intent: Intent?): IBinder? = null
}
    

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var vozLista = false
    private lateinit var prefs: SharedPreferences
    private val TOTAL_A = "total_acumulado_a"
    private val TOTAL_B = "total_acumulado_b"
    private val HISTORIAL_GUARDADO = "historial_guardado"
    private val permisoNotificaciones = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private var totalA by mutableStateOf(0.0)
    private var totalB by mutableStateOf(0.0)
    private var voltaje by mutableStateOf(0.0)
    private var temperatura by mutableStateOf(0.0)
    private var rayosDistancia by mutableStateOf(999.0)
    private var sistemaAActivo by mutableStateOf(false)
    private var sistemaBActivo by mutableStateOf(false)
    private var estadoSistemaA by mutableStateOf("")
    private var ultimaConexionA by mutableStateOf("")
    private var tieneVoltaje by mutableStateOf(false)
    private var tieneTemperatura by mutableStateOf(false)
    private var tieneRayos by mutableStateOf(false)
    private var historial by mutableStateOf(listOf<Movimiento>())
    private var voltajeB by mutableStateOf(0.0)
private var temperaturaB by mutableStateOf(0.0)
private var rayosDistanciaB by mutableStateOf(999.0)
private var tieneVoltajeB by mutableStateOf(false)
private var tieneTemperaturaB by mutableStateOf(false)
private var tieneRayosB by mutableStateOf(false)
private var mostrarPantallaHistorial by mutableStateOf(false)

// ✅ PEGA ESTO AQUÍ
private var horaEncenderA by mutableStateOf("06:00")
private var horaApagarA by mutableStateOf("18:00")
private var activarEncenderA by mutableStateOf(false)
private var activarApagarA by mutableStateOf(false)

private var horaEncenderB by mutableStateOf("07:00")
private var horaApagarB by mutableStateOf("19:00")
private var activarEncenderB by mutableStateOf(false)
private var activarApagarB by mutableStateOf(false)


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        prefs = getSharedPreferences("MonederoPrefs", Context.MODE_PRIVATE)
        cargarHistorialGuardado()
        cargarDatosGuardados()
        
        // ✅ AGREGA ESTO: CARGA LOS TOTALES GUARDADOS AL ABRIR
        totalA = prefs.getFloat(TOTAL_A, 0f).toDouble()
        totalB = prefs.getFloat(TOTAL_B, 0f).toDouble()
        
        try { FirebaseApp.initializeApp(this) } catch (e: Exception) { }
        
        val db = FirebaseDatabase.getInstance().reference
        db.keepSynced(true)
        // ✅ Cargar horarios de cerrojos desde Firebase al abrir la app
db.child("cerrojoA").addValueEventListener(object : ValueEventListener {
    override fun onDataChange(snapshot: DataSnapshot) {
        horaEncenderA = snapshot.child("horaEncender").getValue(String::class.java) ?: "06:00"
        horaApagarA = snapshot.child("horaApagar").getValue(String::class.java) ?: "18:00"
        activarEncenderA = snapshot.child("activarEncender").getValue(Boolean::class.java) ?: false
        activarApagarA = snapshot.child("activarApagar").getValue(Boolean::class.java) ?: false
    }
    override fun onCancelled(e: DatabaseError) {}
})

db.child("cerrojoB").addValueEventListener(object : ValueEventListener {
    override fun onDataChange(snapshot: DataSnapshot) {
        horaEncenderB = snapshot.child("horaEncender").getValue(String::class.java) ?: "07:00"
        horaApagarB = snapshot.child("horaApagar").getValue(String::class.java) ?: "19:00"
        activarEncenderB = snapshot.child("activarEncender").getValue(Boolean::class.java) ?: false
        activarApagarB = snapshot.child("activarApagar").getValue(Boolean::class.java) ?: false
    }
    override fun onCancelled(e: DatabaseError) {}
})
        
        startForegroundService(Intent(this, MonederoServicio::class.java))

        tts = TextToSpeech(this) { estado ->
            vozLista = estado == TextToSpeech.SUCCESS
            if(vozLista) {
                tts?.language = Locale("es", "PE")
                tts?.setPitch(1.5f)
                tts?.setSpeechRate(1.0f)
            }
        }

        crearCanalNotificaciones()
        pedirPermisoNotificaciones()
        
        setContent { PantallaPrincipal() }
        
                db.child("historial").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                for (nivel2 in snapshot.children) {
                    val codigo = nivel2.child("codigo").getValue(String::class.java) ?: ""
                    val leido = nivel2.child("leido_por_monedero").getValue(Boolean::class.java)
                    val monto = nivel2.child("monto").getValue(Double::class.java) ?: 0.0
                    val fecha = nivel2.child("fecha").getValue(String::class.java) ?: ""
                    
                    if (leido != true || codigo.length != 6 || monto <= 0.0) continue
if (historial.any { it.codigo == codigo }) continue
if (prefs.getBoolean("ya_sume_A_$codigo", false)) continue

val actual = prefs.getFloat(TOTAL_A, 0f).toDouble()
totalA = actual + monto
prefs.edit()
    .putFloat(TOTAL_A, totalA.toFloat())
    .putBoolean("ya_sume_A_$codigo", true)
    .apply()
// 🔑 Fuerza la actualización en pantalla al instante
totalA = prefs.getFloat(TOTAL_A, 0f).toDouble()

historial = listOf(Movimiento("A", fecha, "Ticket creado", monto, totalA, codigo, "")) + historial
guardarHistorial()
                }
            }
            override fun onCancelled(e: DatabaseError) {}
        })

                db.child("monederoB/historial").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                for (nivel2 in snapshot.children) {
                    val codigo = nivel2.child("codigo").getValue(String::class.java) ?: ""
                    val leido = nivel2.child("leido_por_monedero").getValue(Boolean::class.java)
                    val monto = nivel2.child("monto").getValue(Double::class.java) ?: 0.0
                    val fecha = nivel2.child("fecha").getValue(String::class.java) ?: ""
                    
                    if (leido != true || codigo.length != 6 || monto <= 0.0) continue
if (historial.any { it.codigo == codigo }) continue
if (prefs.getBoolean("ya_sume_B_$codigo", false)) continue

val actual = prefs.getFloat(TOTAL_B, 0f).toDouble()
totalB = actual + monto
prefs.edit()
    .putFloat(TOTAL_B, totalB.toFloat())
    .putBoolean("ya_sume_B_$codigo", true)
    .apply()
// 🔑 Agrega aquí también para el B
totalB = prefs.getFloat(TOTAL_B, 0f).toDouble()

historial = listOf(Movimiento("B", fecha, "Ticket creado", monto, totalB, codigo, "")) + historial
guardarHistorial()
                }
            }
            override fun onCancelled(e: DatabaseError) {}
        })

        db.child("sensores").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                tieneVoltaje = snapshot.hasChild("voltaje")
                tieneTemperatura = snapshot.hasChild("temperatura")
                tieneRayos = snapshot.hasChild("rayos_km")
                voltaje = snapshot.child("voltaje").getValue(Double::class.java) ?: 0.0
                temperatura = snapshot.child("temperatura").getValue(Double::class.java) ?: 0.0
                rayosDistancia = snapshot.child("rayos_km").getValue(Double::class.java) ?: 999.0
            }
            override fun onCancelled(e: DatabaseError) {}
        })
        
        db.child("sensoresB").addValueEventListener(object : ValueEventListener {
    override fun onDataChange(snapshot: DataSnapshot) {
        tieneVoltajeB = snapshot.hasChild("voltaje")
        tieneTemperaturaB = snapshot.hasChild("temperatura")
        tieneRayosB = snapshot.hasChild("rayos_km")
        voltajeB = snapshot.child("voltaje").getValue(Double::class.java) ?: 0.0
        temperaturaB = snapshot.child("temperatura").getValue(Double::class.java) ?: 0.0
        rayosDistanciaB = snapshot.child("rayos_km").getValue(Double::class.java) ?: 999.0
    }
    override fun onCancelled(e: DatabaseError) {}
})

        db.child("sistema").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                estadoSistemaA = snapshot.child("estado").getValue(String::class.java) ?: ""
                ultimaConexionA = snapshot.child("ultima_conexion").getValue(String::class.java) ?: ""
                actualizarEstadoSistema()
            }
            override fun onCancelled(e: DatabaseError) {}
        })

        db.child("monederoB/sistema").addValueEventListener(object : ValueEventListener {
    override fun onDataChange(snapshot: DataSnapshot) {
        val estadoB = snapshot.child("estado").getValue(String::class.java) ?: ""
        val fechaB = snapshot.child("ultima_conexion").getValue(String::class.java) ?: ""

        sistemaBActivo = if (estadoB != "ON" || fechaB.isBlank()) {
            false
        } else {
            val formato = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale("es", "PE"))
            val horaUltima = try { formato.parse(fechaB) } catch(e: Exception) { null }
            if (horaUltima == null) {
                false
            } else {
                val segundos = (Date().time - horaUltima.time) / 1000
                segundos <= TIEMPO_LIMITE_SEGUNDOS
            }
        }
    }
    override fun onCancelled(e: DatabaseError) {}
})
    }

    private fun actualizarEstadoSistema() {
        sistemaAActivo = if (estadoSistemaA != "ON" || ultimaConexionA.isBlank()) {
            false
        } else {
            val formato = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale("es", "PE"))
            val horaUltima = try { formato.parse(ultimaConexionA) } catch(e: Exception) { null }
            
            if (horaUltima == null) {
                false
            } else {
                val segundos = (Date().time - horaUltima.time) / 1000
                segundos <= TIEMPO_LIMITE_SEGUNDOS
            }
        }
    }

    private fun cargarDatosGuardados() {
        tieneVoltaje = prefs.getBoolean("tiene_voltaje", false)
        tieneTemperatura = prefs.getBoolean("tiene_temperatura", false)
        tieneRayos = prefs.getBoolean("tiene_rayos", false)
        voltaje = prefs.getFloat("ultimo_voltaje", 0f).toDouble()
        temperatura = prefs.getFloat("ultima_temperatura", 0f).toDouble()
        rayosDistancia = prefs.getFloat("rayos_distancia", 999f).toDouble()
        estadoSistemaA = prefs.getString("estado_a", "") ?: ""
        ultimaConexionA = prefs.getString("ultima_conexion_a", "") ?: ""
        actualizarEstadoSistema()
    }

    private fun actualizarManual() {
    // Recarga todo desde donde se guarda
    cargarDatosGuardados()
    
    // 🔑 Recarga los TOTALES desde SharedPreferences
    totalA = prefs.getFloat(TOTAL_A, 0f).toDouble()
    totalB = prefs.getFloat(TOTAL_B, 0f).toDouble()
    
    // Recalcula el estado de conexión
    actualizarEstadoSistema()
    
    // Fuerza a recargar el historial guardado
    cargarHistorialGuardado()
    
    Toast.makeText(this, "✅ Actualizado — A: S/ ${String.format("%.2f", totalA)} | B: S/ ${String.format("%.2f", totalB)}", Toast.LENGTH_SHORT).show()
}

    private fun pedirClaveVaciado(monedero: String, claveCorrecta: String, onConfirmar: () -> Unit) {
        val campoClave = EditText(this)
        campoClave.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        campoClave.filters = arrayOf(InputFilter.LengthFilter(6))

        val contenedor = LinearLayout(this)
        contenedor.orientation = LinearLayout.HORIZONTAL
        contenedor.setPadding(48, 16, 48, 16)
        contenedor.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        campoClave.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

        val botonOjo = ImageButton(this)
        botonOjo.setImageResource(android.R.drawable.ic_menu_view)
        botonOjo.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        botonOjo.setPadding(32, 0, 0, 0)

        var visible = false
        botonOjo.setOnClickListener {
            visible = !visible
            if (visible) {
                campoClave.inputType = InputType.TYPE_CLASS_NUMBER
                botonOjo.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            } else {
                campoClave.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                botonOjo.setImageResource(android.R.drawable.ic_menu_view)
            }
        }

        contenedor.addView(campoClave)
        contenedor.addView(botonOjo)

        AlertDialog.Builder(this)
            .setTitle("VACIAR MONEDERO $monedero")
            .setMessage("Escribe los 6 dígitos para vaciar")
            .setView(contenedor)
            .setPositiveButton("CONFIRMAR") { _, _ ->
                if (campoClave.text.toString() == claveCorrecta) {
                    onConfirmar()
                } else {
                    Toast.makeText(this, "❌ Clave incorrecta", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("CANCELAR", null)
            .show()
    }

    private fun vaciarMonederoA() {
        pedirClaveVaciado("A", CLAVE_VACIADO_A) {
            totalA = 0.0
            prefs.edit().putFloat(TOTAL_A, 0f).apply()
            Toast.makeText(this, "✅ Monedero A vaciado", Toast.LENGTH_SHORT).show()
        }
    }

    private fun vaciarMonederoB() {
        pedirClaveVaciado("B", CLAVE_VACIADO_B) {
            totalB = 0.0
            prefs.edit().putFloat(TOTAL_B, 0f).apply()
            Toast.makeText(this, "✅ Monedero B vaciado", Toast.LENGTH_SHORT).show()
        }
    }

    private fun guardarHistorial() {
        val texto = historial.joinToString("|||") {
            "${it.monedero}§${it.fechaHora}§${it.detalle}§${it.montoIngresado}§${it.totalAcumulado}§${it.codigo}§${it.alias}"
        }
        prefs.edit().putString(HISTORIAL_GUARDADO, texto).apply()
    }

    private fun cargarHistorialGuardado() {
        val texto = prefs.getString(HISTORIAL_GUARDADO, "") ?: ""
        if (texto.isNotEmpty()) {
            historial = texto.split("|||").mapNotNull { linea ->
                val campos = linea.split("§")
                if (campos.size >= 6) Movimiento(
                    campos[0], campos[1], campos[2],
                    campos[3].toDoubleOrNull() ?: 0.0,
                    campos[4].toDoubleOrNull() ?: 0.0,
                    campos[5], if (campos.size >= 7) campos[6] else ""
                ) else null
            }
        }
    }

    private fun limpiarHistorial() {
        AlertDialog.Builder(this)
            .setTitle("LIMPIAR HISTORIAL")
            .setMessage("¿Borrar todo el historial?\n⚠️ No afecta los totales.")
            .setPositiveButton("SÍ") { _, _ ->
                historial = emptyList()
                prefs.edit().remove(HISTORIAL_GUARDADO).apply()
                Toast.makeText(this, "✅ Historial limpiado", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("CANCELAR", null)
            .show()
    }

// 👇 AQUÍ PEGAS LAS DOS NUEVAS 👇
 private fun guardarCerrojoA() {
     val db = FirebaseDatabase.getInstance().reference
     db.child("cerrojoA").child("horaEncender").setValue(horaEncenderA)
     db.child("cerrojoA").child("horaApagar").setValue(horaApagarA)
     db.child("cerrojoA").child("activarEncender").setValue(activarEncenderA)
     db.child("cerrojoA").child("activarApagar").setValue(activarApagarA)
     Toast.makeText(this, "✅ Cerrojo A guardado", Toast.LENGTH_SHORT).show()
 }
 private fun guardarCerrojoB() {
     val db = FirebaseDatabase.getInstance().reference
     db.child("cerrojoB").child("horaEncender").setValue(horaEncenderB)
     db.child("cerrojoB").child("horaApagar").setValue(horaApagarB)
     db.child("cerrojoB").child("activarEncender").setValue(activarEncenderB)
     db.child("cerrojoB").child("activarApagar").setValue(activarApagarB)
     Toast.makeText(this, "✅ Cerrojo B guardado", Toast.LENGTH_SHORT).show()
 }
 // 👆 HASTA AQUÍ 👆
    private fun crearCanalNotificaciones() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val sonidoUri = Uri.parse("android.resource://$packageName/raw/yape")
            val atributosAudio = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val canal = NotificationChannel(CANAL_NOTIFICACIONES, "Monedero Paoyhan", NotificationManager.IMPORTANCE_HIGH)
            canal.enableVibration(true)
            canal.setSound(sonidoUri, atributosAudio)
            getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
        }
    }

    private fun pedirPermisoNotificaciones() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permisoNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun formatearMonto(monto: Double): String {
        return String.format("+%.2f", monto)
    }

    @Composable
    fun PantallaPrincipal() {
        LaunchedEffect(Unit) {
            while (true) {
                actualizarEstadoSistema()
                delay(30000)
            }
        }

        Scaffold(modifier = Modifier.fillMaxSize(), containerColor = Color.White) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("MONEDERO PAOYHAN", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { actualizarManual() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar", tint = Color(0xFF1976D2))
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Card(modifier = Modifier.weight(1f).height(70.dp), shape = RoundedCornerShape(10.dp), colors = CardDefaults.cardColors(Color(0xFFFFEB3B))) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("⚡ VOLTAJE", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(if (tieneVoltaje && sistemaAActivo) String.format("%.1f V", voltaje) else "—", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Card(modifier = Modifier.weight(1f).height(70.dp), shape = RoundedCornerShape(10.dp), colors = CardDefaults.cardColors(Color(0xFFFFCC80))) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("🌡️ TEMPERATURA", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(if (tieneTemperatura && sistemaAActivo) String.format("%.1f °C", temperatura) else "—", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val colorRayos = when {
                        !sistemaAActivo -> Color(0xFF4CAF50)
                        !tieneRayos -> Color(0xFF4CAF50)
                        rayosDistancia < DISTANCIA_PELIGRO -> Color(0xFFFF5252)
                        rayosDistancia <= 40.0 -> Color(0xFFFFC107)
                        else -> Color(0xFF4CAF50)
                    }
                    val textoRayos = when {
                        !sistemaAActivo || !tieneRayos -> "-- km ✅"
                        rayosDistancia < DISTANCIA_PELIGRO -> "${String.format("%.0f", rayosDistancia)} km ⚠️"
                        rayosDistancia <= 40.0 -> "${String.format("%.0f", rayosDistancia)} km"
                        else -> "-- km ✅"
                    }
                    Card(modifier = Modifier.weight(1f).height(70.dp), shape = RoundedCornerShape(10.dp), colors = CardDefaults.cardColors(colorRayos)) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("⚠️ RAYOS", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(textoRayos, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(Color(0xFFFFEB3B))) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("MONEDERO A", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text("TOTAL ACUMULADO", fontSize = 12.sp)
                                Text(String.format("%.2f SOLES", totalA), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { vaciarMonederoA() }, colors = ButtonDefaults.buttonColors(Color(0xFFD32F2F)), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("VACIAR", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        val colorSistemaA = if (sistemaAActivo) Color(0xFF4CAF50) else Color(0xFFFF5252)
                        val textoSistemaA = if (sistemaAActivo) "SISTEMA ON" else "SISTEMA OFF"
                        Box(modifier = Modifier.fillMaxWidth().background(colorSistemaA, RoundedCornerShape(8.dp)).padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(textoSistemaA, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        
                        // 👇 AQUÍ PEGAS EL CERROJO A, JUSTO AHÍ, DESPUÉS DE ESE BOX 👇
 Spacer(modifier = Modifier.height(12.dp))
 Text("🔒 CERROJO A", fontSize = 14.sp, fontWeight = FontWeight.Bold)
 Spacer(modifier = Modifier.height(4.dp))
 Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
     TextField(
         value = horaEncenderA,
         onValueChange = { horaEncenderA = it },
         label = { Text("ENCENDER") },
         modifier = Modifier.weight(1f),
         singleLine = true
     )
     Spacer(modifier = Modifier.width(8.dp))
     Button(
         onClick = { activarEncenderA = !activarEncenderA },
         colors = ButtonDefaults.buttonColors(if(activarEncenderA) Color(0xFF4CAF50) else Color(0xFFD32F2F))
     ) {
         Text(if(activarEncenderA) "ON" else "OFF")
     }
 }
 Spacer(modifier = Modifier.height(4.dp))
 Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
     TextField(
         value = horaApagarA,
         onValueChange = { horaApagarA = it },
         label = { Text("APAGAR") },
         modifier = Modifier.weight(1f),
         singleLine = true
     )
     Spacer(modifier = Modifier.width(8.dp))
     Button(
         onClick = { activarApagarA = !activarApagarA },
         colors = ButtonDefaults.buttonColors(if(activarApagarA) Color(0xFF4CAF50) else Color(0xFFD32F2F))
     ) {
         Text(if(activarApagarA) "ON" else "OFF")
     }
 }
 Spacer(modifier = Modifier.height(4.dp))
  Button(onClick = { guardarCerrojoA() }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(Color(0xFF1976D2))) {
     Text("GUARDAR HORARIO A")
 }
                    } // ✅ CIERRA Column de Monedero A

                    Column(modifier = Modifier.weight(1f)) {
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(Color(0xFFB3E5FC))) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("MONEDERO B", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text("TOTAL ACUMULADO", fontSize = 12.sp)
                                Text(String.format("%.2f SOLES", totalB), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { vaciarMonederoB() }, colors = ButtonDefaults.buttonColors(Color(0xFFD32F2F)), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("VACIAR", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        val colorSistemaB = if (sistemaBActivo) Color(0xFF4CAF50) else Color(0xFFFF5252)
                        val textoSistemaB = if (sistemaBActivo) "SISTEMA ON" else "SISTEMA OFF"
                        Box(modifier = Modifier.fillMaxWidth().background(colorSistemaB, RoundedCornerShape(8.dp)).padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(textoSistemaB, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                                                
// 👇 AQUÍ PEGAS EL CERROJO B, JUSTO AHÍ, DESPUÉS DE ESE BOX 👇
 Spacer(modifier = Modifier.height(12.dp))
 Text("🔒 CERROJO B", fontSize = 14.sp, fontWeight = FontWeight.Bold)
 Spacer(modifier = Modifier.height(4.dp))
 Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
     TextField(
         value = horaEncenderB,
         onValueChange = { horaEncenderB = it },
         label = { Text("ENCENDER") },
         modifier = Modifier.weight(1f),
         singleLine = true
     )
     Spacer(modifier = Modifier.width(8.dp))
     Button(
         onClick = { activarEncenderB = !activarEncenderB },
         colors = ButtonDefaults.buttonColors(if(activarEncenderB) Color(0xFF4CAF50) else Color(0xFFD32F2F))
     ) {
         Text(if(activarEncenderB) "ON" else "OFF")
     }
 }
 Spacer(modifier = Modifier.height(4.dp))
 Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
     TextField(
         value = horaApagarB,
         onValueChange = { horaApagarB = it },
         label = { Text("APAGAR") },
         modifier = Modifier.weight(1f),
         singleLine = true
     )
     Spacer(modifier = Modifier.width(8.dp))
     Button(
         onClick = { activarApagarB = !activarApagarB },
         colors = ButtonDefaults.buttonColors(if(activarApagarB) Color(0xFF4CAF50) else Color(0xFFD32F2F))
     ) {
         Text(if(activarApagarB) "ON" else "OFF")
     }
 }
 Spacer(modifier = Modifier.height(4.dp))
   Button(onClick = { guardarCerrojoB() }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(Color(0xFF1976D2))) {
     Text("GUARDAR HORARIO B")
 }
                    } // ✅ CIERRA Column de Monedero B
                } // ✅ CIERRA EL ROW PRINCIPAL DE A + B — ESTA FALTABA

                Spacer(modifier = Modifier.height(16.dp))
                Text("SENSORES — MONEDERO B", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                Spacer(modifier = Modifier.height(8.dp))
                Spacer(modifier = Modifier.height(4.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Card(modifier = Modifier.weight(1f).height(70.dp), shape = RoundedCornerShape(10.dp), colors = CardDefaults.cardColors(Color(0xFFB3E5FC))) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("⚡ VOLTAJE B", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(if (tieneVoltajeB && sistemaBActivo) String.format("%.1f V", voltajeB) else "—", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Card(modifier = Modifier.weight(1f).height(70.dp), shape = RoundedCornerShape(10.dp), colors = CardDefaults.cardColors(Color(0xFFFFCC80))) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("🌡️ TEMP B", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(if (tieneTemperaturaB && sistemaBActivo) String.format("%.1f °C", temperaturaB) else "—", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val colorRayosB = when {
                        !sistemaBActivo -> Color(0xFF4CAF50)
                        !tieneRayosB -> Color(0xFF4CAF50)
                        rayosDistanciaB < DISTANCIA_PELIGRO -> Color(0xFFFF5252)
                        rayosDistanciaB <= 40.0 -> Color(0xFFFFC107)
                        else -> Color(0xFF4CAF50)
                    }
                    val textoRayosB = when {
                        !sistemaBActivo || !tieneRayosB -> "-- km ✅"
                        rayosDistanciaB < DISTANCIA_PELIGRO -> "${String.format("%.0f", rayosDistanciaB)} km ⚠️"
                        rayosDistanciaB <= 40.0 -> "${String.format("%.0f", rayosDistanciaB)} km"
                        else -> "-- km ✅"
                    }
                    Card(modifier = Modifier.weight(1f).height(70.dp), shape = RoundedCornerShape(10.dp), colors = CardDefaults.cardColors(colorRayosB)) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("⚠️ RAYOS B", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(textoRayosB, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
    Button(
        onClick = { mostrarPantallaHistorial = true },
        colors = ButtonDefaults.buttonColors(Color(0xFF1976D2)),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.weight(1f)
    ) {
        Text("📋 VER HISTORIAL COMPLETO", fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(modifier = Modifier.width(8.dp))
    Button(
        onClick = { limpiarHistorial() },
        colors = ButtonDefaults.buttonColors(Color(0xFFD32F2F)),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text("LIMPIAR", fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
// 🔽 AQUÍ PEGAS TODO ESTO DEBAJO 🔽
 if (mostrarPantallaHistorial) {
     Box(
         modifier = Modifier
             .fillMaxSize()
             .background(Color.White)
             .padding(16.dp)
     ) {
         Column {
             Row(
                 modifier = Modifier.fillMaxWidth(),
                 horizontalArrangement = Arrangement.SpaceBetween,
                 verticalAlignment = Alignment.CenterVertically
             ) {
                 Text("📋 HISTORIAL COMPLETO", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                 Button(
                     onClick = { mostrarPantallaHistorial = false },
                     colors = ButtonDefaults.buttonColors(Color(0xFF757575)),
                     shape = RoundedCornerShape(8.dp)
                 ) {
                     Text("← VOLVER", fontSize = 13.sp)
                 }
             }
             Spacer(modifier = Modifier.height(12.dp))
             LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                 if (historial.isEmpty()) {
                     item {
                         Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                             Text("📭 No hay movimientos registrados", fontSize = 15.sp, color = Color.Gray)
                         }
                     }
                 } else {
                     items(historial.size) { posicion ->
                         val mov = historial[posicion]
                         val colorMonedero = if (mov.monedero == "A") Color(0xFFF57F17) else Color(0xFF0277BD)
                         val textoMonto = formatearMonto(mov.montoIngresado)
                         Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(8.dp)) {
                             Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                 Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                     Card(modifier = Modifier.size(45.dp), shape = RoundedCornerShape(6.dp)) {
                                         Box(contentAlignment = Alignment.Center) {
                                             Text(if (mov.monedero == "A") "🟡" else "🔵", fontSize = 20.sp)
                                         }
                                     }
                                     Spacer(modifier = Modifier.width(10.dp))
                                     Column {
                                         Text("MONEDERO ${mov.monedero}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colorMonedero)
                                         Text(mov.fechaHora, fontSize = 11.sp, color = Color.Gray)
                                         Text(mov.detalle, fontSize = 12.sp, color = Color(0xFF4CAF50))
                                     }
                                 }
                                 Column(horizontalAlignment = Alignment.End) {
                                     Text("CÓDIGO: ${mov.codigo}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1976D2))
                                     Text(textoMonto, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                                     Text("Total: S/${String.format("%.2f", mov.totalAcumulado)}", fontSize = 11.sp, color = Color.Gray)
                                 }
                             }
                         }
                     }
                 }
             }
         }
     }
 } // ← CIERRA el if (mostrarPantallaHistorial)
    }     // ← CIERRA el Scaffold
}         // ← ✅ ESTA LLAVE CIERRA @Composable fun PantallaPrincipal()  ← ¡TIENE QUE ESTAR SOLA, EN SU PROPIA LÍNEA!


override fun onDestroy() {
    super.onDestroy()
    tts?.stop()
    tts?.shutdown()
}

} // ← CIERRA LA CLASE MainActivity
