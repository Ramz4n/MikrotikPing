package com.example.mikrotikping

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

private data class Device(
    val id: Long,
    var name: String,
    var ip: String,
    var status: String = "Не проверен",
    var latency: String = ""
)

class MainActivity : Activity() {
    private val devices = mutableListOf<Device>()
    private val executor = Executors.newFixedThreadPool(4)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var listContainer: LinearLayout
    private lateinit var summary: TextView
    private lateinit var checkAllButton: Button
    private var running = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadDevices()
        buildUi()
        renderDevices()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            setBackgroundColor(0xFFF5F6F8.toInt())
        }
        val title = TextView(this).apply {
            text = "MikroTik Ping"
            textSize = 25f
            setTextColor(0xFF172033.toInt())
            setPadding(0, 0, 0, dp(4))
        }
        summary = TextView(this).apply {
            text = "Проверка IP вручную"
            textSize = 14f
            setTextColor(0xFF667085.toInt())
            setPadding(0, 0, 0, dp(14))
        }
        checkAllButton = Button(this).apply {
            text = "ПРОВЕРИТЬ ВСЕ"
            setOnClickListener { checkAll() }
        }
        val addButton = Button(this).apply {
            text = "+ ДОБАВИТЬ MIKROTIK"
            setOnClickListener { showDeviceDialog(null) }
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(checkAllButton, LinearLayout.LayoutParams(0, dp(52), 1f))
            addView(addButton, LinearLayout.LayoutParams(0, dp(52), 1f).apply { leftMargin = dp(8) })
        }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(listContainer)
        }
        root.addView(title)
        root.addView(summary)
        root.addView(buttons)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
        val hint = TextView(this).apply {
            text = "Нажмите на устройство для изменения. Долгое нажатие — удаление."
            textSize = 12f
            setTextColor(0xFF7A8495.toInt())
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(hint)
        setContentView(root)
    }

    private fun renderDevices() {
        listContainer.removeAllViews()
        if (devices.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Пока нет адресов. Нажмите «Добавить MikroTik»."
                textSize = 15f
                setTextColor(0xFF667085.toInt())
                setPadding(dp(12), dp(24), dp(12), dp(24))
            }
            listContainer.addView(empty)
        }
        devices.forEach { device ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setBackgroundColor(0xFFFFFFFF.toInt())
                elevation = dp(1).toFloat()
            }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val name = TextView(this).apply {
                text = device.name
                textSize = 17f
                setTextColor(0xFF172033.toInt())
            }
            val state = TextView(this).apply {
                text = device.status
                textSize = 13f
                gravity = Gravity.END
                setTextColor(when (device.status) {
                    "Доступен" -> 0xFF16834A.toInt()
                    "Недоступен" -> 0xFFD92D20.toInt()
                    "Проверка…" -> 0xFFB7791F.toInt()
                    else -> 0xFF667085.toInt()
                })
            }
            top.addView(name, LinearLayout.LayoutParams(0, -2, 1f))
            top.addView(state, LinearLayout.LayoutParams(-2, -2))
            val details = TextView(this).apply {
                text = if (device.latency.isBlank()) device.ip else "${device.ip}   ·   ${device.latency}"
                textSize = 14f
                setTextColor(0xFF667085.toInt())
                setPadding(0, dp(5), 0, 0)
            }
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            val ping = Button(this).apply {
                text = "PING"
                minHeight = dp(40)
                setOnClickListener { checkDevice(device) }
            }
            val edit = Button(this).apply {
                text = "Изменить"
                minHeight = dp(40)
                setOnClickListener { showDeviceDialog(device) }
            }
            actions.addView(ping)
            actions.addView(edit)
            card.addView(top)
            card.addView(details)
            card.addView(actions)
            card.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Удалить ${device.name}?")
                    .setMessage("Адрес ${device.ip} будет удалён из списка.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Удалить") { _, _ -> devices.removeAll { it.id == device.id }; saveDevices(); renderDevices() }
                    .show()
                true
            }
            listContainer.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        val online = devices.count { it.status == "Доступен" }
        val offline = devices.count { it.status == "Недоступен" }
        summary.text = "Устройств: ${devices.size}  ·  Доступны: $online  ·  Недоступны: $offline"
        checkAllButton.isEnabled = running == 0 && devices.isNotEmpty()
    }

    private fun showDeviceDialog(existing: Device?) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val nameInput = EditText(this).apply {
            hint = "Название, например MikroTik №1"
            setSingleLine(true)
            setText(existing?.name ?: "")
        }
        val ipInput = EditText(this).apply {
            hint = "Публичный IPv4-адрес"
            // Use a text input method: numeric/decimal keyboards may allow only
            // one decimal separator, but IPv4 addresses require three dots.
            // Validate the complete value when the user taps Save.
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(true)
            setText(existing?.ip ?: "")
        }
        panel.addView(nameInput)
        panel.addView(ipInput)
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Добавить MikroTik" else "Изменить MikroTik")
            .setView(panel)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim().ifBlank { "MikroTik" }
                val ip = ipInput.text.toString().trim()
                if (!isValidIpv4(ip)) {
                    ipInput.error = "Введите корректный IPv4-адрес"
                    return@setOnClickListener
                }
                if (existing == null) devices.add(Device(System.currentTimeMillis(), name, ip))
                else { existing.name = name; existing.ip = ip; existing.status = "Не проверен"; existing.latency = "" }
                saveDevices()
                renderDevices()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun checkAll() {
        if (running > 0) return
        devices.toList().forEach { checkDevice(it) }
    }

    private fun checkDevice(device: Device) {
        if (running == 0) checkAllButton.isEnabled = false
        running++
        device.status = "Проверка…"
        device.latency = ""
        renderDevices()
        executor.execute {
            val result = ping(device.ip)
            mainHandler.post {
                val current = devices.firstOrNull { it.id == device.id }
                if (current != null && current.ip == device.ip) {
                    current.status = if (result.first) "Доступен" else "Недоступен"
                    current.latency = result.second
                }
                running = (running - 1).coerceAtLeast(0)
                renderDevices()
            }
        }
    }

    private fun ping(ip: String): Pair<Boolean, String> {
        return try {
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "2", ip)
                .redirectErrorStream(true).start()
            val finished = process.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false to "Тайм-аут"
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            if (process.exitValue() == 0) {
                val matcher = Pattern.compile("time[=<]\\s*([0-9.]+)\\s*ms", Pattern.CASE_INSENSITIVE).matcher(output)
                if (matcher.find()) true to "${matcher.group(1)} мс" else true to "Ответ получен"
            } else false to "Тайм-аут"
        } catch (_: Exception) {
            false to "Ошибка проверки"
        }
    }

    private fun isValidIpv4(value: String): Boolean {
        val parts = value.split(".")
        return parts.size == 4 && parts.all { part ->
            part.isNotEmpty() && part.length <= 3 && part.all(Char::isDigit) && (part.toIntOrNull() ?: 256) in 0..255
        }
    }

    private fun saveDevices() {
        val array = JSONArray()
        devices.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name).put("ip", it.ip)) }
        getSharedPreferences("mikrotik_ping", MODE_PRIVATE).edit().putString("devices", array.toString()).apply()
    }

    private fun loadDevices() {
        val raw = getSharedPreferences("mikrotik_ping", MODE_PRIVATE).getString("devices", null) ?: return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val ip = item.optString("ip")
                if (isValidIpv4(ip)) devices.add(Device(item.optLong("id", i.toLong()), item.optString("name", "MikroTik"), ip))
            }
        } catch (_: Exception) { devices.clear() }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }
}
