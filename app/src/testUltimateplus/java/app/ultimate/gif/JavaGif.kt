package app.ultimate.gif

import java.io.ByteArrayInputStream
import java.io.InputStream

/** Java's own GIF reader, so that what we write is judged by somebody else's code. Android doesn't list it, hence by name. */
internal object JavaGif { class Piece(val x: Int, val y: Int, val w: Int, val h: Int, val px: IntArray)
    private fun Any.call(on: String, name: String, vararg a: Pair<Class<*>, Any?>): Any? = Class.forName(on).getMethod(name, *a.map { it.first }.toTypedArray()).invoke(this, *a.map { it.second }.toTypedArray())
    fun read(b: ByteArray): List<Piece> { val io = Class.forName("javax.imageio.ImageIO"); val int = Int::class.javaPrimitiveType!!; val bool = Boolean::class.javaPrimitiveType!!; val r = "javax.imageio.ImageReader"
        val reader = (io.getMethod("getImageReadersByFormatName", String::class.java).invoke(null, "gif") as Iterator<*>).next()!!; val s = ByteArrayInputStream(b); val input = io.getMethod("createImageInputStream", Any::class.java).invoke(null, s as InputStream)
        reader.call(r, "setInput", Any::class.java to input); val n = reader.call(r, "getNumImages", bool to true) as Int
        return List(n) { i -> val m = reader.call(r, "read", int to i)!!; val bi = "java.awt.image.BufferedImage"; val w = m.call(bi, "getWidth") as Int; val h = m.call(bi, "getHeight") as Int; val px = IntArray(w * h); m.call(bi, "getRGB", int to 0, int to 0, int to w, int to h, IntArray::class.java to px, int to 0, int to w)
            val meta = reader.call(r, "getImageMetadata", int to i)!!.call("javax.imageio.metadata.IIOMetadata", "getAsTree", String::class.java to "javax_imageio_gif_image_1.0") as org.w3c.dom.Node; val a = meta.firstChild.attributes; fun v(k: String) = a.getNamedItem(k).nodeValue.toInt()
            Piece(v("imageLeftPosition"), v("imageTopPosition"), w, h, px) } }
}
