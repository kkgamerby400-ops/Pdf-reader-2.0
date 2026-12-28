package com.offline.pdfreader

import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.*
import org.json.*
import java.io.*
import kotlin.math.*

class MainActivity : Activity() {
    private var pdfRenderer: PdfRenderer? = null
    private var fd: ParcelFileDescriptor? = null
    private var pdfName = ""
    private var pageIdx = 0
    private var totalPages = 0
    private var isNoteMode = false

    private lateinit var homeBox: LinearLayout
    private lateinit var readerBox: RelativeLayout
    private lateinit var pdfView: ZoomPdfView
    private lateinit var slider: SeekBar
    private lateinit var pageTxt: TextView
    private lateinit var titleTxt: TextView
    private lateinit var noteBtn: Button

    data class Note(val id: Long, val page: Int, val nx: Float, val ny: Float, val txt: String)
    private val notes = mutableListOf<Note>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)

        homeBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#121212"))
            addView(TextView(context).apply {
                text = "Offline PDF Reader"
                textSize = 24f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(0, 0, 0, 48)
            })
            addView(Button(context).apply {
                text = "Select PDF File"
                setBackgroundColor(Color.parseColor("#2196F3")); setTextColor(Color.WHITE); setPadding(48, 24, 48, 24)
                setOnClickListener {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE); type = "application/pdf"
                    }, 101)
                }
            })
        }

        readerBox = RelativeLayout(this).apply { setBackgroundColor(Color.parseColor("#1E1E1E")); visibility = View.GONE }

        val topBar = LinearLayout(this).apply {
            id = View.generateViewId(); orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#252526")); setPadding(16, 16, 16, 16)
        }
        val backBtn = Button(this).apply { text = "Back"; setOnClickListener { closePdf() } }
        titleTxt = TextView(this).apply {
            setTextColor(Color.WHITE); maxLines = 1; setPadding(16, 0, 16, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        noteBtn = Button(this).apply { text = "+ Note"; setOnClickListener { toggleNoteMode() } }
        topBar.addView(backBtn); topBar.addView(titleTxt); topBar.addView(noteBtn)

        val botBar = LinearLayout(this).apply {
            id = View.generateViewId(); orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#252526")); setPadding(24, 12, 24, 20)
        }
        pageTxt = TextView(this).apply { setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        slider = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { if (user) showPage(p) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        botBar.addView(pageTxt); botBar.addView(slider)

        pdfView = ZoomPdfView(this)
        readerBox.addView(pdfView, RelativeLayout.LayoutParams(-1, -1).apply {
            addRule(RelativeLayout.BELOW, topBar.id); addRule(RelativeLayout.ABOVE, botBar.id)
        })
        readerBox.addView(topBar, RelativeLayout.LayoutParams(-1, -2).apply { addRule(RelativeLayout.ALIGN_PARENT_TOP) })
        readerBox.addView(botBar, RelativeLayout.LayoutParams(-1, -2).apply { addRule(RelativeLayout.ALIGN_PARENT_BOTTOM) })

        root.addView(homeBox); root.addView(readerBox)
        setContentView(root)
    }

    private fun toggleNoteMode() {
        isNoteMode = !isNoteMode
        noteBtn.text = if (isNoteMode) "Tap Page" else "+ Note"
        noteBtn.setBackgroundColor(if (isNoteMode) Color.parseColor("#FF9800") else Color.LTGRAY)
    }
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 101 && res == RESULT_OK) data?.data?.let { openUri(it) }
    }

    private fun openUri(uri: Uri) {
        try {
            closeResources()
            pdfName = uri.lastPathSegment?.substringAfterLast('/') ?: "doc.pdf"
            titleTxt.text = pdfName
            val tmp = File(cacheDir, "active.pdf")
            contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(tmp).use { o -> i.copyTo(o) } }
            fd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
            pdfRenderer = PdfRenderer(fd!!)
            totalPages = pdfRenderer!!.pageCount
            loadNotes()
            slider.max = max(0, totalPages - 1); slider.progress = 0
            homeBox.visibility = View.GONE; readerBox.visibility = View.VISIBLE
            showPage(0)
        } catch (e: Exception) { Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    private fun showPage(idx: Int) {
        val r = pdfRenderer ?: return
        if (idx !in 0 until r.pageCount) return
        pageIdx = idx
        pageTxt.text = "Page ${idx + 1} / $totalPages"
        val p = r.openPage(idx)
        val bmp = Bitmap.createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.WHITE)
        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        p.close()
        pdfView.setBmp(bmp)
    }

    private fun closePdf() {
        if (isNoteMode) toggleNoteMode()
        closeResources()
        readerBox.visibility = View.GONE; homeBox.visibility = View.VISIBLE
    }

    private fun closeResources() {
        try { pdfRenderer?.close(); fd?.close() } catch (_: Exception) {}
        pdfRenderer = null; fd = null
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (readerBox.visibility == View.VISIBLE) closePdf() else super.onBackPressed() }
    override fun onDestroy() { closeResources(); super.onDestroy() }

    private fun saveNotes() {
        val arr = JSONArray()
        notes.forEach { arr.put(JSONObject().apply { put("id", it.id); put("p", it.page); put("x", it.nx); put("y", it.ny); put("t", it.txt) }) }
        getSharedPreferences("Notes", 0).edit().putString(pdfName, arr.toString()).apply()
    }

    private fun loadNotes() {
        notes.clear()
        val raw = getSharedPreferences("Notes", 0).getString(pdfName, null) ?: return
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            notes.add(Note(o.getLong("id"), o.getInt("p"), o.getDouble("x").toFloat(), o.getDouble("y").toFloat(), o.getString("t")))
        }
    }

    inner class ZoomPdfView(ctx: Context) : View(ctx) {
        private var bmp: Bitmap? = null
        private val mat = Matrix()
        private var scale = 1f
        private var minScale = 1f
        private var lx = 0f; private var ly = 0f; private var dx0 = 0f; private var dy0 = 0f
        private var drag = false
        private val pBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800") }
        private val pTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 26f; textAlign = Paint.Align.CENTER }

        private val sDet = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                val target = (scale * d.scaleFactor).coerceIn(minScale, 5f)
                mat.postScale(target / scale, target / scale, d.focusX, d.focusY)
                scale = target; fixBounds(); invalidate(); return true
            }
        })

        fun setBmp(b: Bitmap) { bmp = b; fit(); invalidate() }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); fit() }

        private fun fit() {
            val b = bmp ?: return
            if (width == 0 || height == 0) return
            minScale = min(width.toFloat() / b.width, height.toFloat() / b.height)
            scale = minScale
            mat.reset(); mat.postScale(scale, scale)
            mat.postTranslate((width - b.width * scale) / 2f, (height - b.height * scale) / 2f)
        }

        private fun fixBounds() {
            val b = bmp ?: return
            val r = RectF(0f, 0f, b.width.toFloat(), b.height.toFloat())
            mat.mapRect(r)
            val dx = if (r.width() <= width) (width - r.width()) / 2f - r.left else if (r.left > 0) -r.left else if (r.right < width) width - r.right else 0f
            val dy = if (r.height() <= height) (height - r.height()) / 2f - r.top else if (r.top > 0) -r.top else if (r.bottom < height) height - r.bottom else 0f
            mat.postTranslate(dx, dy)
        }

        private fun toScreen(nx: Float, ny: Float, b: Bitmap): PointF {
            val r = RectF(nx * b.width, ny * b.height, nx * b.width, ny * b.height)
            mat.mapRect(r)
            return PointF(r.left, r.top)
        }

        override fun onDraw(c: Canvas) {
            val b = bmp ?: return
            c.drawBitmap(b, mat, null)
            notes.filter { it.page == pageIdx }.forEachIndexed { i, n ->
                val p = toScreen(n.nx, n.ny, b)
                c.drawCircle(p.x, p.y, 24f, pBg)
                c.drawText("${i + 1}", p.x, p.y + 9f, pTxt)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            sDet.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lx = e.x; ly = e.y; dx0 = e.x; dy0 = e.y; drag = false }
                MotionEvent.ACTION_MOVE -> if (!sDet.isInProgress && e.pointerCount == 1) {
                    if (hypot((e.x - dx0).toDouble(), (e.y - dy0).toDouble()) > 12) drag = true
                    if (drag) { mat.postTranslate(e.x - lx, e.y - ly); fixBounds(); invalidate() }
                    lx = e.x; ly = e.y
                }
                MotionEvent.ACTION_UP -> if (!drag && !sDet.isInProgress) onTap(e.x, e.y)
            }
            return true
        }

        private fun onTap(tx: Float, ty: Float) {
            val b = bmp ?: return
            for (n in notes.filter { it.page == pageIdx }) {
                val p = toScreen(n.nx, n.ny, b)
                if (hypot((tx - p.x).toDouble(), (ty - p.y).toDouble()) <= 45.0) {
                    AlertDialog.Builder(context).setTitle("Note").setMessage(n.txt)
                        .setPositiveButton("Close", null)
                        .setNegativeButton("Delete") { _, _ -> notes.remove(n); saveNotes(); invalidate() }.show()
                    return
                }
            }
            if (isNoteMode) {
                val inv = Matrix()
                if (mat.invert(inv)) {
                    val r = RectF(tx, ty, tx, ty)
                    inv.mapRect(r)
                    val nx = r.left / b.width; val ny = r.top / b.height
                    if (nx in 0f..1f && ny in 0f..1f) {
                        val et = EditText(context).apply { hint = "Write note..." }
                        AlertDialog.Builder(context).setTitle("Add Note").setView(et)
                            .setPositiveButton("Save") { _, _ ->
                                if (et.text.isNotBlank()) { notes.add(Note(System.currentTimeMillis(), pageIdx, nx, ny, et.text.toString())); saveNotes(); invalidate() }
                                if (isNoteMode) toggleNoteMode()
                            }.setNegativeButton("Cancel") { _, _ -> if (isNoteMode) toggleNoteMode() }.show()
                    }
                }
            }
        }
    }
}
