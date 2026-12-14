package com.turboperformance.mtb

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.content.SharedPreferences
import android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.android.gms.mlkit.vision.codescanner.GmsBarcodeScanning
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.concurrent.Executors

private data class Asset(
    val id: Int,
    val etiqueta: String,
    val numeroSerie: String,
    val nombre: String,
    val tipo: String,
    val ubicacion: String,
    val estado: String,
    val notas: String
)

class MainActivity : Activity() {
    private val ink = Color.rgb(23, 35, 48)
    private val green = Color.rgb(22, 184, 136)
    private val muted = Color.rgb(117, 129, 140)
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var preferences: SharedPreferences
    private lateinit var content: LinearLayout
    private lateinit var search: EditText
    private lateinit var list: LinearLayout
    private lateinit var summary: TextView
    private var assets: List<Asset> = emptyList()
    private var activeFilter = "Todos"

    private val baseUrl: String
        get() = preferences.getString("base_url", "")!!.trim().trimEnd('/')

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = getSharedPreferences("mtb", MODE_PRIVATE)
        window.statusBarColor = Color.rgb(16, 26, 39)
        window.navigationBarColor = Color.rgb(16, 26, 39)
        window.decorView.systemUiVisibility = 0
        buildScreen()
        if (baseUrl.isBlank()) showConnectionDialog() else loadAssets()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(244, 246, 248))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(14), dp(12))
            setBackgroundColor(Color.rgb(16, 26, 39))
        }
        val brand = TextView(this).apply {
            text = "MTB  ·  TURBOPERFORMANCE"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(45), 1f))
        val connect = makeButton("API", Color.rgb(34, 49, 64), Color.WHITE) { showConnectionDialog() }
        top.addView(connect)
        root.addView(top)

        val scroll = ScrollView(this).apply { fillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(26))
        }
        scroll.addView(content)

        content.addView(label("CONTROL DE INVENTARIO", 10f, green, true))
        content.addView(label("Activos de la empresa", 25f, ink, true).apply {
            setPadding(0, dp(7), 0, dp(4))
        })
        content.addView(label("Registra y encuentra tus equipos por etiqueta o serie.", 13f, muted))

        summary = label("Cargando inventario…", 12f, muted, true).apply {
            setPadding(dp(13), dp(13), dp(13), dp(13))
            background = rounded(Color.WHITE, dp(9))
        }
        content.addView(summary, spaced(top = 18, bottom = 16))

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        actions.addView(makeButton("＋  Agregar activo", green, Color.WHITE) { showAssetDialog(null) }, LinearLayout.LayoutParams(0, dp(46), 1f))
        actions.addView(makeButton("▦  Escanear", Color.WHITE, ink) { scanCode() }.apply {
            background = rounded(Color.WHITE, dp(8), Color.rgb(222, 230, 234))
        }, LinearLayout.LayoutParams(dp(124), dp(46)).apply { leftMargin = dp(8) })
        content.addView(actions)

        search = EditText(this).apply {
            hint = "Buscar por etiqueta, serie o nombre…"
            textSize = 13f
            singleLine = true
            setPadding(dp(13), 0, dp(13), 0)
            background = rounded(Color.WHITE, dp(8), Color.rgb(225, 232, 235))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderAssets()
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        content.addView(search, spaced(top = 14, bottom = 12).apply { height = dp(48) })

        val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Todos", "Operativo", "En reparación", "Baja").forEach { filter ->
            filters.addView(makeButton(filter, Color.rgb(232, 248, 242), Color.rgb(19, 140, 105)) {
                activeFilter = filter
                renderAssets()
            }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) })
        }
        content.addView(filters, spaced(bottom = 10))

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun loadAssets(query: String = "") {
        if (baseUrl.isBlank()) return
        request("GET", "/api/activos", callback = { result, error ->
            if (error != null) {
                toast("No se pudo conectar: $error")
                return@request
            }
            assets = (result as? JSONArray)?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    Asset(
                        id = item.optInt("id"), etiqueta = item.optString("etiqueta"),
                        numeroSerie = item.optString("numero_serie"), nombre = item.optString("nombre"),
                        tipo = item.optString("tipo"), ubicacion = item.optString("ubicacion"),
                        estado = item.optString("estado"), notas = item.optString("notas")
                    )
                }
            } ?: emptyList()
            renderAssets()
            if (query.isNotBlank()) {
                search.setText(query)
                search.setSelection(search.text.length)
            }
        })
    }

    private fun renderAssets() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val query = search.text.toString().trim().lowercase()
        val filtered = assets.filter { asset ->
            val matchesQuery = listOf(asset.nombre, asset.etiqueta, asset.numeroSerie, asset.tipo, asset.ubicacion)
                .any { it.lowercase().contains(query) }
            matchesQuery && (activeFilter == "Todos" || asset.estado == activeFilter)
        }
        val operational = assets.count { it.estado == "Operativo" }
        val repair = assets.count { it.estado == "En reparación" }
        summary.text = "${assets.size} activos    ·    $operational operativos    ·    $repair en reparación"
        if (filtered.isEmpty()) {
            list.addView(label(if (assets.isEmpty()) "Aún no hay activos. Agrega el primero." else "No hay resultados para esta búsqueda.", 13f, muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(32), dp(10), dp(32))
            })
        }
        filtered.forEach { asset -> list.addView(assetCard(asset), spaced(bottom = 9)) }
    }

    private fun assetCard(asset: Asset): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(12), dp(11))
            background = rounded(Color.WHITE, dp(9), Color.rgb(232, 237, 239))
        }
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(label(asset.nombre, 15f, ink, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(label(asset.estado, 10f, if (asset.estado == "Operativo") green else Color.rgb(196, 135, 42), true))
        card.addView(titleRow)
        card.addView(label("${asset.tipo}  ·  ${asset.etiqueta}", 12f, muted).apply { setPadding(0, dp(7), 0, dp(3)) })
        card.addView(label("Serie: ${asset.numeroSerie}", 11f, muted))
        card.addView(label("Ubicación: ${asset.ubicacion.ifBlank { "Sin ubicación" }}", 11f, muted).apply { setPadding(0, dp(3), 0, dp(7)) })

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        buttons.addView(makeButton("Editar", Color.rgb(238, 246, 243), Color.rgb(21, 132, 101)) { showAssetDialog(asset) }, LinearLayout.LayoutParams(0, dp(38), 1f))
        buttons.addView(makeButton("Eliminar", Color.rgb(255, 241, 238), Color.rgb(195, 79, 68)) { confirmDelete(asset) }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { leftMargin = dp(8) })
        card.addView(buttons)
        return card
    }

    private fun showAssetDialog(asset: Asset?) {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(21), dp(8), dp(21), 0)
        }
        val name = addFormInput(form, "Nombre del equipo", "Ej. Monitor Dell P2422H", asset?.nombre)
        val tag = addFormInput(form, "Etiqueta empresarial", "Ej. TP-MON-001", asset?.etiqueta)
        val serial = addFormInput(form, "Número de serie", "Número del fabricante", asset?.numeroSerie)
        val location = addFormInput(form, "Ubicación", "Ej. Oficina · Piso 2", asset?.ubicacion)
        val type = addSpinner(form, "Tipo de activo", listOf("Monitor", "CPU", "Laptop", "Teclado", "Mouse", "Impresora", "Otro"), asset?.tipo)
        val state = addSpinner(form, "Estado", listOf("Operativo", "En reparación", "Baja"), asset?.estado ?: "Operativo")
        val notes = addFormInput(form, "Notas", "Detalles adicionales", asset?.notas, multiline = true)
        val scroll = ScrollView(this).apply { addView(form) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (asset == null) "Agregar activo" else "Editar activo")
            .setView(scroll)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton(if (asset == null) "Guardar" else "Actualizar", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (name.text.isBlank() || tag.text.isBlank() || serial.text.isBlank()) {
                    toast("Completa nombre, etiqueta y número de serie.")
                    return@setOnClickListener
                }
                val payload = JSONObject()
                    .put("nombre", name.text.toString().trim())
                    .put("etiqueta", tag.text.toString().trim())
                    .put("numero_serie", serial.text.toString().trim())
                    .put("ubicacion", location.text.toString().trim())
                    .put("tipo", type.selectedItem.toString())
                    .put("estado", state.selectedItem.toString())
                    .put("notas", notes.text.toString().trim())
                val path = if (asset == null) "/api/activos" else "/api/activos/${asset.id}"
                request(if (asset == null) "POST" else "PUT", path, payload) { _, error ->
                    if (error == null) {
                        dialog.dismiss()
                        toast(if (asset == null) "Activo agregado." else "Activo actualizado.")
                        loadAssets()
                    } else toast(error)
                }
            }
        }
        dialog.show()
    }

    private fun confirmDelete(asset: Asset) {
        AlertDialog.Builder(this)
            .setTitle("¿Eliminar activo?")
            .setMessage("${asset.nombre} · ${asset.etiqueta}. Esta acción no se puede deshacer.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Eliminar") { _, _ ->
                request("DELETE", "/api/activos/${asset.id}") { _, error ->
                    if (error == null) {
                        toast("Activo eliminado.")
                        loadAssets()
                    } else toast(error)
                }
            }
            .show()
    }

    private fun showConnectionDialog() {
        val input = EditText(this).apply {
            hint = "http://192.168.1.20:5000"
            setSingleLine(true)
            setText(baseUrl)
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(10), dp(22), 0)
            addView(label("URL del servidor Flask. En el teléfono usa la IP de tu PC o la URL HTTPS publicada.", 12f, muted))
            addView(input, spaced(top = 10))
        }
        AlertDialog.Builder(this)
            .setTitle("Conectar con el inventario")
            .setView(container)
            .setCancelable(baseUrl.isNotBlank())
            .setPositiveButton("Conectar") { _, _ ->
                val value = input.text.toString().trim().trimEnd('/')
                if (value.startsWith("http://") || value.startsWith("https://")) {
                    preferences.edit().putString("base_url", value).apply()
                    loadAssets()
                } else {
                    toast("Escribe una URL que comience con http:// o https://")
                    mainHandler.post { showConnectionDialog() }
                }
            }
            .apply {
                if (baseUrl.isNotBlank()) setNegativeButton("Cancelar", null)
            }
            .show()
    }

    private fun scanCode() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE,
                com.google.mlkit.vision.barcode.common.Barcode.FORMAT_CODE_128,
                com.google.mlkit.vision.barcode.common.Barcode.FORMAT_CODE_39,
                com.google.mlkit.vision.barcode.common.Barcode.FORMAT_EAN_13
            )
            .enableAutoZoom()
            .build()
        val scanner = GmsBarcodeScanning.getClient(this, options)
        val installRequest = ModuleInstallRequest.newBuilder().addApi(scanner).build()
        ModuleInstall.getClient(this).installModules(installRequest)
            .addOnSuccessListener {
                scanner.startScan()
                    .addOnSuccessListener { barcode ->
                        val code = barcode.rawValue.orEmpty()
                        if (code.isNotBlank()) {
                            search.setText(code)
                            activeFilter = "Todos"
                            loadAssets(code)
                        }
                    }
                    .addOnFailureListener { toast("No se pudo escanear. Prueba la búsqueda manual.") }
            }
            .addOnFailureListener {
                scanner.startScan()
                    .addOnSuccessListener { barcode -> barcode.rawValue?.let { search.setText(it); loadAssets(it) } }
                    .addOnFailureListener { toast("El escáner no está disponible en este dispositivo.") }
            }
    }

    private fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        callback: (Any?, String?) -> Unit
    ) {
        if (baseUrl.isBlank()) {
            showConnectionDialog()
            return
        }
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(baseUrl + path)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    if (body != null) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    }
                }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val response = if (text.isBlank()) JSONObject() else runCatching { JSONObject(text) }.getOrElse { JSONArray(text) }
                if (status !in 200..299) {
                    val message = (response as? JSONObject)?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: "Error del servidor ($status)."
                    mainHandler.post { callback(null, message) }
                } else {
                    mainHandler.post { callback(response, null) }
                }
            } catch (exception: Exception) {
                mainHandler.post { callback(null, exception.localizedMessage ?: "Error de conexión.") }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun addFormInput(parent: LinearLayout, title: String, hintText: String, value: String?, multiline: Boolean = false): EditText {
        parent.addView(label(title, 12f, ink, true).apply { setPadding(0, dp(9), 0, dp(3)) })
        val edit = EditText(this).apply {
            hint = hintText
            textSize = 14f
            setPadding(dp(11), dp(8), dp(11), dp(8))
            background = rounded(Color.WHITE, dp(7), Color.rgb(218, 226, 230))
            value?.let { setText(it) }
            if (multiline) {
                minLines = 2
                maxLines = 3
                gravity = Gravity.TOP
            } else setSingleLine(true)
        }
        parent.addView(edit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, if (multiline) dp(76) else dp(44)))
        return edit
    }

    private fun addSpinner(parent: LinearLayout, title: String, options: List<String>, selected: String?): Spinner {
        parent.addView(label(title, 12f, ink, true).apply { setPadding(0, dp(9), 0, dp(3)) })
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, options)
        val index = options.indexOf(selected).takeIf { it >= 0 } ?: 0
        spinner.setSelection(index)
        parent.addView(spinner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        return spinner
    }

    private fun label(textValue: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = textValue
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }

    private fun makeButton(textValue: String, backgroundColor: Int, textColor: Int, onClick: () -> Unit) = Button(this).apply {
        text = textValue
        textSize = 12f
        isAllCaps = false
        setTextColor(textColor)
        background = rounded(backgroundColor, dp(8))
        setOnClickListener { onClick() }
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun spaced(top: Int = 0, bottom: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
