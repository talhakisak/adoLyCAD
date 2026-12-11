package com.talhacad

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var cadView: CadView
    private lateinit var status: TextView

    private val createDxf = registerForActivityResultCompat()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(24, 32, 43)
        window.navigationBarColor = Color.rgb(24, 32, 43)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(238, 241, 245))
        }
        val header = TextView(this).apply {
            text = "TALHA CAD   •   0.1.0"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 14, 12, 14)
            setBackgroundColor(Color.rgb(24, 32, 43))
        }
        root.addView(header)

        val tools = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.rgb(224, 230, 237))
        }
        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(6, 6, 6, 6)
        }
        fun tool(label: String, action: () -> Unit) {
            val button = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 13f
                setOnClickListener { action() }
            }
            toolRow.addView(button)
        }
        tools.addView(toolRow)
        root.addView(tools)

        cadView = CadView(this)
        root.addView(cadView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        status = TextView(this).apply {
            text = "Hazır • Çizim aracı seç ve ekrana dokunup sürükle"
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(12, 8, 12, 8)
            setBackgroundColor(Color.WHITE)
        }
        root.addView(status)

        tool("Seç") { cadView.setTool(CadView.Tool.SELECT); say("Seçim modu") }
        tool("Çizgi") { cadView.setTool(CadView.Tool.LINE); say("Çizgi: başlangıçtan bitişe sürükle") }
        tool("Daire") { cadView.setTool(CadView.Tool.CIRCLE); say("Daire: merkezden yarıçapa sürükle") }
        tool("Dikdörtgen") { cadView.setTool(CadView.Tool.RECT); say("Dikdörtgen: köşegen boyunca sürükle") }
        tool("Sil") { cadView.setTool(CadView.Tool.DELETE); say("Silmek için şekle dokun") }
        tool("Geri al") { cadView.undo(); say("Son işlem geri alındı") }
        tool("Temizle") { cadView.clear(); say("Çizim alanı temizlendi") }
        tool("DXF Kaydet") { saveDxf() }
        setContentView(root)
    }

    private fun say(message: String) {
        status.text = message
    }

    private fun saveDxf() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/dxf"
            putExtra(Intent.EXTRA_TITLE, "TalhaCAD-cizim.dxf")
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 4102)
    }

    @Deprecated("Using activity result for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 4102 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.openOutputStream(uri)?.use {
                    it.write(cadView.toDxf().toByteArray(Charsets.UTF_8))
                }
                say("DXF dosyası kaydedildi")
                Toast.makeText(this, "DXF kaydedildi", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                say("Kaydetme hatası: ${e.message}")
            }
        }
    }

    private fun registerForActivityResultCompat() = Unit
}
