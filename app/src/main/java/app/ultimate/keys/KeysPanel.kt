package app.ultimate.keys

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import app.ultimate.clips.Clip

/** The emoji and the clipboard, laid over the keys. The words above stay where they are. */
@SuppressLint("ViewConstructor")
class KeysPanel(context: Context, private val ink: KeyPaint, private val below: Int, private val type: (String) -> Unit, private val delete: () -> Unit, private val close: () -> Unit) : LinearLayout(context) {
    private val d = resources.displayMetrics.density
    private fun solid(c: Int, r: Float) = GradientDrawable().apply { setColor(c); cornerRadius = r * d }
    private val body = FrameLayout(context)

    init { orientation = VERTICAL; background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ink.back1 or (255 shl 24), ink.back2 or (255 shl 24))); isClickable = true; setPadding(0, 0, 0, below) }

    private fun chip(s: String, say: String, on: Boolean = false, click: () -> Unit) = TextView(context).apply { text = s; contentDescription = say; textSize = 15f; gravity = Gravity.CENTER; setTextColor(if (on) ink.onAccent else ink.ink); background = if (on) solid(ink.a, 18f) else null; setPadding((10 * d).toInt(), 0, (10 * d).toInt(), 0); minWidth = (42 * d).toInt(); setOnClickListener { click() } }
    private fun bar(middle: List<View>) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding((6 * d).toInt(), (3 * d).toInt(), (6 * d).toInt(), (3 * d).toInt()); val h = LayoutParams.MATCH_PARENT
        addView(chip("ABC", "Letters", click = close), LayoutParams(LayoutParams.WRAP_CONTENT, h)); middle.forEach { addView(it, LayoutParams(0, h, 1f)) }; addView(chip("⌫", "Delete", click = delete), LayoutParams(LayoutParams.WRAP_CONTENT, h))
    }
    private fun lay(middle: List<View>) { removeAllViews(); (body.parent as? ViewGroup)?.removeView(body); addView(body, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)); addView(bar(middle), LayoutParams(LayoutParams.MATCH_PARENT, (46 * d).toInt())) }

    fun emoji(group: Int = if (recent().isEmpty()) 1 else 0) {
        val names = listOf("Lately") + Emojis.groups.map { it.first }; val can = Paint(); val list = (if (group == 0) recent() else Emojis.groups[group - 1].second).filter { can.hasGlyph(it) }
        body.removeAllViews()
        if (list.isEmpty()) body.addView(TextView(context).apply { text = "The ones you use come here"; setTextColor(ink.dim); gravity = Gravity.CENTER })
        else body.addView(GridView(context).apply {
            numColumns = GridView.AUTO_FIT; columnWidth = (44 * d).toInt(); stretchMode = GridView.STRETCH_COLUMN_WIDTH; isVerticalScrollBarEnabled = false; selector = solid(KeyPaint.fade(ink.a, 0.3f), 12f)
            adapter = object : BaseAdapter() {
                override fun getCount() = list.size; override fun getItem(i: Int) = list[i]; override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, old: View?, parent: ViewGroup): View = (old as? TextView ?: TextView(context).apply { textSize = 26f; gravity = Gravity.CENTER; setTextColor(-0x1000000); height = (46 * d).toInt() }).apply { text = list[i] }
            }
            setOnItemClickListener { _, _, i, _ -> keep(list[i]); type(list[i]) }
        })
        val icons = listOf("🕘", "😀", "👋", "❤️", "🐶", "🍕", "🎮"); lay(names.mapIndexed { i, n -> chip(icons[i], n, i == group) { emoji(i) } })
    }
    private val prefs get() = context.getSharedPreferences("keys", Context.MODE_PRIVATE)
    private fun recent() = prefs.getString("emoji", null).orEmpty().split(' ').filter { it.isNotBlank() }
    private fun keep(e: String) = prefs.edit().putString("emoji", (listOf(e) + recent().filter { it != e }).take(40).joinToString(" ")).apply()

    fun clips(list: List<Clip>, pin: (Clip) -> Unit) {
        body.removeAllViews(); val show = list.sortedByDescending { it.pinned }
        if (show.isEmpty()) body.addView(TextView(context).apply { text = "Copy something and it's here"; setTextColor(ink.dim); gravity = Gravity.CENTER; textSize = 16f })
        else body.addView(ListView(context).apply {
            divider = null; isVerticalScrollBarEnabled = false; clipToPadding = false; setPadding((8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), 0)
            adapter = object : BaseAdapter() {
                override fun getCount() = show.size; override fun getItem(i: Int) = show[i]; override fun getItemId(i: Int) = show[i].id
                override fun getView(i: Int, old: View?, parent: ViewGroup): View = FrameLayout(context).apply {
                    setPadding(0, (3 * d).toInt(), 0, (3 * d).toInt()); val c = show[i]
                    addView(TextView(context).apply { text = (if (c.pinned) "📌 " else "") + c.text.trim(); maxLines = 2; ellipsize = TextUtils.TruncateAt.END; textSize = 15f; setTextColor(ink.ink); background = solid(if (ink.light) 0xBFFFFFFF.toInt() else KeyPaint.fade(-1, 0.09f), 14f); setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt()) }, FrameLayout.LayoutParams(-1, -2))
                }
            }
            setOnItemClickListener { _, _, i, _ -> type(show[i].text) }; setOnItemLongClickListener { _, _, i, _ -> pin(show[i]); true }
        })
        lay(listOf(TextView(context).apply { text = "Tap to paste, hold to pin"; setTextColor(ink.dim); gravity = Gravity.CENTER; textSize = 13f }))
    }
}
