package android.graphics

object Color { const val BLACK: Int = 0xff000000.toInt(); const val WHITE: Int = -1 }
class Paint(val flags: Int = 0) {
    enum class Style { FILL, STROKE }
    enum class Cap { ROUND, SQUARE }
    enum class Join { ROUND }
    enum class Align { LEFT, CENTER, RIGHT }
    var color = Color.BLACK
    var style = Style.FILL
    var strokeWidth = 1f
    var strokeCap = Cap.ROUND
    var strokeJoin = Join.ROUND
    var textSize = 12f
    var typeface: Typeface = Typeface.DEFAULT
    var textAlign = Align.LEFT
    companion object { const val ANTI_ALIAS_FLAG = 1 }
}
class Typeface private constructor(val bold: Boolean = false) {
    companion object {
        val DEFAULT = Typeface()
        const val BOLD = 1
        fun create(typeface: Typeface, style: Int) = Typeface(style == BOLD)
    }
}
class RectF(val left: Float, val top: Float, val right: Float, val bottom: Float)
class Path {
    val operations = mutableListOf<String>()
    fun close() { operations += "Z" }
    fun moveTo(x: Float, y: Float) { operations += "M $x $y" }
    fun lineTo(x: Float, y: Float) { operations += "L $x $y" }
    fun quadTo(x: Float, y: Float, x1: Float, y1: Float) { operations += "Q $x $y $x1 $y1" }
    fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        operations += "C $x1 $y1 $x2 $y2 $x3 $y3"
    }
}
class Canvas {
    private val elements = mutableListOf<String>()
    private val transformStack = mutableListOf<String>()
    private var transform = ""
    private fun xml(text: String) = text.replace("&", "&amp;").replace("<", "&lt;")
    private fun fmt(p: Paint): String {
        val ink = if (p.color == Color.WHITE) "white" else "black"
        return if (p.style == Paint.Style.STROKE) "fill='none' stroke='$ink' stroke-width='${p.strokeWidth}' stroke-linecap='round' stroke-linejoin='round'"
            else "fill='$ink' stroke='none'"
    }
    private fun add(element: String) { elements += if (transform.isEmpty()) element else "<g transform='$transform'>" + element + "</g>" }
    fun drawColor(color: Int) { elements += "<rect x='0' y='0' width='100%' height='100%' fill='${if(color == Color.WHITE) "white" else "black"}'/>" }
    fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, p: Paint) { add("<line x1='$x1' y1='$y1' x2='$x2' y2='$y2' ${fmt(p)}/>") }
    fun drawCircle(x: Float, y: Float, r: Float, p: Paint) { add("<circle cx='$x' cy='$y' r='$r' ${fmt(p)}/>") }
    fun drawOval(rect: RectF, p: Paint) { drawOval(rect.left, rect.top, rect.right, rect.bottom, p) }
    fun drawOval(l: Float, t: Float, r: Float, b: Float, p: Paint) {
        add("<ellipse cx='${(l+r)/2}' cy='${(t+b)/2}' rx='${(r-l)/2}' ry='${(b-t)/2}' ${fmt(p)}/>")
    }
    fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) {
        add("<rect x='$l' y='$t' width='${r-l}' height='${b-t}' ${fmt(p)}/>")
    }
    fun drawPath(path: Path, p: Paint) { add("<path d='${path.operations.joinToString(" ")}' ${fmt(p)}/>") }
    fun save() { transformStack += transform }
    fun restore() { transform = transformStack.removeAt(transformStack.lastIndex) }
    fun rotate(degrees: Float, x: Float, y: Float) { transform += " rotate($degrees $x $y)" }
    fun translate(dx: Float, dy: Float) { transform += " translate($dx $dy)" }
    fun scale(sx: Float, sy: Float) { transform += " scale($sx $sy)" }
    fun drawText(text: String, x: Float, y: Float, p: Paint) {
        val align = when (p.textAlign) { Paint.Align.RIGHT -> "end"; Paint.Align.CENTER -> "middle"; else -> "start" }
        add("<text x='$x' y='$y' font-family='sans-serif' font-size='${p.textSize}' font-weight='${if (p.typeface.bold) "bold" else "normal"}' text-anchor='$align' fill='black'>${xml(text)}</text>")
    }
    fun asSvg(w: Int, h: Int) = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 $w $h' width='$w' height='$h'>\n" +
        elements.joinToString("\n") + "\n</svg>"
}
