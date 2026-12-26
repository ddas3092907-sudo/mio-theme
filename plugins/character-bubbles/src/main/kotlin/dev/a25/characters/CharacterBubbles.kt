// Adapted from BubbleModule.kt in PlaceholderXposed (OSL-3.0), itself ported from rainXposed.
// Licensed under the Open Software License 3.0.
@file:JvmName("CharacterBubbles")

package dev.a25.characters

import android.content.res.Resources
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import app.valenced.plugins.plugin
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.util.WeakHashMap
import java.io.File
import org.json.JSONObject
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import app.valenced.xposed.api.registerNativeMethod

private val Int.px get() = (this * Resources.getSystem().displayMetrics.density).toInt()
private val ViewGroup.kids get() = (0 until childCount).map { getChildAt(it) }
private val View.typeName get() = javaClass.simpleName

private val hooks = mutableListOf<XC_MethodHook.Unhook>()
private val basePadding = WeakHashMap<View, Int>()

@Volatile private var config = JSONObject()

private fun flag(key: String, fallback: Boolean) = config.optBoolean(key, fallback)
private fun number(key: String, fallback: Int) = config.optInt(key, fallback)
private val seen = LinkedHashMap<String, String>()

private fun parse(hex: String) = runCatching { Color.parseColor(hex) }.getOrNull()

private fun authorOf(data: Any?): String {
    val text = data.toString()
    val id = Regex("authorId=(\\d+)").find(text)?.groupValues?.get(1)
        ?: runCatching { XposedHelpers.callMethod(data, "getAuthorId")?.toString() }.getOrNull()
        ?: return ""
    val name = Regex("username=([^,)]+)").find(text)?.groupValues?.get(1) ?: id
    synchronized(seen) {
        seen.remove(id)
        seen[id] = name
        if (seen.size > 30) seen.remove(seen.keys.first())
    }
    return id
}

private fun colorsFor(id: String): Pair<Int, Int> {
    val own = config.optJSONObject("people")?.optString(id)?.let { parse(it) }
    val auto = if (own == null && id.isNotEmpty() && flag("auto", true)) {
        Color.HSVToColor(floatArrayOf(Math.floorMod(id.hashCode(), 360).toFloat(), 0.55f, 0.45f))
    } else null
    val base = own ?: auto ?: parse(config.optString("color", "#1B2336")) ?: Color.DKGRAY
    val alpha = number("opacity", 70).coerceIn(0, 100) * 255 / 100
    val first = (base and 0x00FFFFFF) or (alpha shl 24)
    if (!flag("gradient", true)) return first to first
    val hsv = FloatArray(3)
    Color.colorToHSV(base, hsv)
    hsv[0] = (hsv[0] + 35f) % 360f
    hsv[2] = (hsv[2] * 1.25f).coerceAtMost(1f)
    return first to Color.HSVToColor(alpha, hsv)
}

val characterBubbles = plugin {
    start {
        val file = File(File(storageDir.toString()).apply { mkdirs() }, "characters.json")
        config = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())
        registerNativeMethod("a25.char.get") { _ -> config.toString() }
        registerNativeMethod("a25.char.seen") { _ ->
            synchronized(seen) { JSONObject(seen as Map<*, *>).toString() }
        }
        registerNativeMethod("a25.char.set") { args ->
            config = JSONObject(args[0].toString())
            file.writeText(config.toString())
            config.toString()
        }

        val cls = XposedHelpers.findClassIfExists(
            "com.discord.chat.presentation.message.MessageView", classLoader
        )
        if (cls == null) {
            XposedBridge.log("[ChatBubbles] MessageView not found")
        } else {
            cls.declaredMethods
                .filter { it.parameterTypes.firstOrNull()?.name == "com.discord.chat.bridge.Message" }
                .forEach { method ->
                    hooks += XposedBridge.hookMethod(method, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val view = param.thisObject as? ViewGroup ?: return
                            runCatching { decorate(view, param.args[0]) }
                                .onFailure { XposedBridge.log(it) }
                        }
                    })
                }
            XposedBridge.log("[ChatBubbles] hooked ${hooks.size} method(s)")
        }
    }
    stop {
        hooks.forEach { it.unhook() }
        hooks.clear()
    }
}

private fun decorate(message: ViewGroup, data: Any?) {
    if (!flag("enabled", true)) return
    val accessories = message.kids.firstOrNull { it.typeName == "MessageAccessoriesView" } as? ViewGroup

    accessories?.let { view ->
        val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return@let
        val top = params.topMargin
        val base = basePadding.getOrPut(view) { view.paddingTop }
        params.topMargin = 0
        view.layoutParams = params
        view.setPadding(view.paddingLeft, top + base, view.paddingRight, view.paddingBottom)
    }

    roundAvatar(message)
    val colors = colorsFor(authorOf(data))

    val body = message.kids.filterIsInstance<LinearLayout>()
        .firstOrNull { layout -> layout.kids.any { it.typeName == "ConstraintLayout" } } ?: return
    val header = body.kids.firstOrNull { it.typeName == "ConstraintLayout" } as? ViewGroup
    val hasHeader = header != null && header.kids.any { it.visibility == View.VISIBLE }

    if (hasHeader) {
        body.bubble(colors, 0, top = true, bottom = accessories == null)
        body.setPadding(12.px, 8.px, 0, if (accessories == null) 8.px else 0)
        body.translationX = -6.px.toFloat()
    } else {
        body.background = null
        body.setPadding(0, 0, 0, 0)
        body.translationX = 0f
    }

    accessories?.let { view ->
        val left = leftMargin(view) ?: return@let
        view.bubble(colors, left, top = !hasHeader, bottom = true)
        view.setPadding(12.px, if (hasHeader) 0 else 8.px, 6.px, 8.px)
        view.translationX = -6.px.toFloat()
    }
}

private fun ViewGroup.bubble(colors: Pair<Int, Int>, left: Int, top: Boolean, bottom: Boolean) {
    val r = number("corner", 16).px.toFloat()
    val radii = FloatArray(8) { if ((it < 4 && top) || (it >= 4 && bottom)) r else 0f }
    val shape = Glass(radii, colors, top, bottom)
    background = InsetDrawable(shape, left, 0, 6.px, 0)
}

private class Glass(
    private val radii: FloatArray,
    private val colors: Pair<Int, Int>,
    private val top: Boolean,
    private val bottom: Boolean,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val box = RectF(bounds)
        val w = box.width()
        val h = box.height()
        val reach = 40.px.toFloat()
        path.reset()
        path.addRoundRect(box, radii, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)

        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        paint.shader = LinearGradient(box.left, 0f, box.right, 0f,
            colors.first, colors.second, Shader.TileMode.CLAMP)
        canvas.drawRect(box, paint)

        if (top && flag("glass", true)) {
            paint.color = Color.WHITE
            paint.shader = LinearGradient(0f, box.top, 0f, box.top + minOf(h, reach),
                0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawRect(box, paint)
        }
        if (bottom && flag("glass", true)) {
            paint.shader = LinearGradient(0f, box.bottom - minOf(h, reach / 2), 0f, box.bottom,
                0x00FFFFFF, 0x26FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawRect(box, paint)
        }

        if (!flag("border", true)) {
            canvas.restore()
            return
        }
        paint.style = Paint.Style.STROKE
        paint.shader = LinearGradient(box.left, 0f, box.left + w, 0f,
            intArrayOf(0xB0FFFFFF.toInt(), 0x30FFFFFF, 0x80FFFFFF.toInt()), null, Shader.TileMode.CLAMP)
        paint.strokeWidth = 3.px.toFloat()
        val edge = RectF(box)
        if (!top) edge.top -= reach
        if (!bottom) edge.bottom += reach
        canvas.drawRoundRect(edge, radii.max(), radii.max(), paint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private fun roundAvatar(message: ViewGroup) {
    val res = message.resources
    val pkg = message.context.packageName
    val avatar = message.findViewById<View>(res.getIdentifier("author_avatar", "id", pkg)) as? ImageView
        ?: return
    avatar.outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val radius = number("avatar", 30) / 100f * minOf(view.width, view.height)
            outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
    }
    avatar.clipToOutline = true
    avatar.invalidateOutline()
    avatar.translationY = 4.px.toFloat()
    message.findViewById<View>(res.getIdentifier("author_avatar_decoration", "id", pkg))
        ?.translationY = 4.px.toFloat()
}

private fun leftMargin(view: View): Int? {
    var cls: Class<*>? = view.javaClass
    while (cls != null && cls != ViewGroup::class.java) {
        for (field in cls.declaredFields) {
            if (field.type.isPrimitive) continue
            val text = runCatching {
                field.isAccessible = true
                field.get(view)?.toString()
            }.getOrNull() ?: continue
            if (text.startsWith("MessageMargins(")) {
                return Regex("leftMarginPx=(-?\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull()
            }
        }
        cls = cls.superclass
    }
    return null
}
