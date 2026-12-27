package com.offline.pdfreader

import android.app.AlertDialog
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var pageInfo: TextView
    private var pdfRenderer: PdfRenderer? = null
    private var currentPage: PdfRenderer.Page? = null
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var currentPageIndex = 0
    private var isDarkMode = false
    private var currentBitmap: Bitmap? = null

    private val openPdfLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { openPdfFromUri(it) }
    }

    private val savePdfLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        uri?.let { saveEditedPageAsPdf(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Programmatic UI (No XML errors!)
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
        }

        // Top Toolbar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(16, 24, 16, 24)
            setBackgroundColor(Color.parseColor("#1F1F1F"))
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnOpen = Button(this).apply {
            text = "Open PDF"
            setOnClickListener { openPdfLauncher.launch(arrayOf("application/pdf")) }
        }

        val btnDark = Button(this).apply {
            text = "Night Mode"
            setOnClickListener {
                isDarkMode = !isDarkMode
                renderPage(currentPageIndex)
            }
        }

        val btnEdit = Button(this).apply {
            text = "Add Note"
            setOnClickListener { showAddTextDialog() }
        }

        topBar.addView(btnOpen)
        topBar.addView(btnDark)
        topBar.addView(btnEdit)

        // PDF Display Area
        imageView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.DKGRAY)
        }

        // Bottom Navigation Bar
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(16, 16, 16, 24)
            setBackgroundColor(Color.parseColor("#1F1F1F"))
            gravity = Gravity.CENTER
        }

        val btnPrev = Button(this).apply {
            text = "< Prev"
            setOnClickListener {
                if (currentPageIndex > 0) renderPage(currentPageIndex - 1)
            }
        }

        pageInfo = TextView(this).apply {
            text = "No PDF Opened"
            setTextColor(Color.WHITE)
            setPadding(32, 0, 32, 0)
            textSize = 16f
        }

        val btnNext = Button(this).apply {
            text = "Next >"
            setOnClickListener {
                pdfRenderer?.let {
                    if (currentPageIndex < it.pageCount - 1) renderPage(currentPageIndex + 1)
                }
            }
        }

        bottomBar.addView(btnPrev)
        bottomBar.addView(pageInfo)
        bottomBar.addView(btnNext)

        rootLayout.addView(topBar)
        rootLayout.addView(imageView)
        rootLayout.addView(bottomBar)

        setContentView(rootLayout)

        // Agar file manager se direct khola gaya ho
        intent?.data?.let { openPdfFromUri(it) }
    }

    private fun openPdfFromUri(uri: Uri) {
        try {
            closeRenderer()
            // Cache mein copy karke open karna sabse safe aur crash-free hai
            val tempFile = File(cacheDir, "temp_view.pdf")
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }
            fileDescriptor = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            pdfRenderer = PdfRenderer(fileDescriptor!!)
            renderPage(0)
        } catch (e: Exception) {
            Toast.makeText(this, "Error opening PDF: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun renderPage(index: Int) {
        val renderer = pdfRenderer ?: return
        if (index < 0 || index >= renderer.pageCount) return

        currentPage?.close()
        currentPage = renderer.openPage(index)
        currentPageIndex = index

        val width = currentPage!!.width * 2
        val height = currentPage!!.height * 2
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        currentPage!!.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

        currentBitmap = bitmap
        applyDisplayBitmap()
        pageInfo.text = "Page ${index + 1} / ${renderer.pageCount}"
    }

    private fun applyDisplayBitmap() {
        val bmp = currentBitmap ?: return
        if (isDarkMode) {
            val inverted = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(inverted)
            val paint = Paint()
            val matrix = ColorMatrix(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            ))
            paint.colorFilter = ColorMatrixColorFilter(matrix)
            canvas.drawBitmap(bmp, 0f, 0f, paint)
            imageView.setImageBitmap(inverted)
        } else {
            imageView.setImageBitmap(bmp)
        }
    }

    private fun showAddTextDialog() {
        val bmp = currentBitmap ?: run {
            Toast.makeText(this, "Pehle koi PDF open karein", Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(this).apply { hint = "Page par likhne ke liye text daalein" }
        AlertDialog.Builder(this)
            .setTitle("Add Text Note")
            .setView(input)
            .setPositiveButton("Add & Save") { _, _ ->
                val text = input.text.toString()
                if (text.isNotEmpty()) {
                    val mutableBmp = bmp.copy(Bitmap.Config.ARGB_8888, true)
                    val canvas = Canvas(mutableBmp)
                    val paint = Paint().apply {
                        color = Color.RED
                        textSize = 48f
                        isAntiAlias = true
                    }
                    canvas.drawText(text, 60f, 120f, paint)
                    currentBitmap = mutableBmp
                    applyDisplayBitmap()
                    savePdfLauncher.launch("Edited_Page_${currentPageIndex + 1}.pdf")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveEditedPageAsPdf(uri: Uri) {
        val bmp = currentBitmap ?: return
        try {
            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, 1).create()
            val page = document.startPage(pageInfo)
            page.canvas.drawBitmap(bmp, 0f, 0f, null)
            document.finishPage(page)

            contentResolver.openOutputStream(uri)?.use { out ->
                document.writeTo(out)
            }
            document.close()
            Toast.makeText(this, "Edited PDF Saved!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun closeRenderer() {
        currentPage?.close()
        pdfRenderer?.close()
        fileDescriptor?.close()
    }

    override fun onDestroy() {
        closeRenderer()
        super.onDestroy()
    }
}
