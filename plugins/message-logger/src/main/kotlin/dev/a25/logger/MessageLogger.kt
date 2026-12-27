// Message view hook adapted from BubbleModule.kt in PlaceholderXposed (OSL-3.0), itself ported from rainXposed.
// Licensed under the Open Software License 3.0.
@file:JvmName("MessageLogger")

package dev.a25.logger

import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import app.valenced.plugins.plugin
import app.valenced.xposed.api.registerNativeMethod
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.WeakHashMap

private val hooks = mutableListOf<XC_MethodHook.Unhook>()
private val views = WeakHashMap<View, String>()
private val deleted = mutableSetOf<String>()
@Volatile private var config = JSONObject()

private fun paint(view: View) {
    val id = synchronized(views) { views[view] }
    if (id == null || synchronized(deleted) { id !in deleted }) {
        view.foreground = null
        return
    }
    val rgb = runCatching { Color.parseColor(config.optString("color", "#ED4245")) }
        .getOrDefault(Color.RED) and 0x00FFFFFF
    val alpha = config.optInt("opacity", 25).coerceIn(0, 100) * 255 / 100
    val fill = ColorDrawable(rgb or (alpha shl 24))
    if (!config.optBoolean("bar", true)) {
        view.foreground = fill
        return
    }
    val layers = LayerDrawable(arrayOf(fill, ColorDrawable(rgb or (0xFF shl 24))))
    layers.setLayerWidth(1, (3 * Resources.getSystem().displayMetrics.density).toInt())
    layers.setLayerGravity(1, Gravity.START or Gravity.FILL_VERTICAL)
    view.foreground = layers
}

private fun repaint() {
    synchronized(views) { views.keys.toList() }.forEach { view -> view.post { paint(view) } }
}

val messageLogger = plugin {
    start {
        val file = File(File(storageDir.toString()).apply { mkdirs() }, "logger.json")
        config = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())
        registerNativeMethod("a25.log.get") { _ -> config.toString() }
        registerNativeMethod("a25.log.set") { args ->
            config = JSONObject(args[0].toString())
            file.writeText(config.toString())
            repaint()
            config.toString()
        }
        registerNativeMethod("a25.log.mark") { args ->
            val ids = JSONArray(args[0].toString())
            synchronized(deleted) { for (i in 0 until ids.length()) deleted.add(ids.getString(i)) }
            repaint()
            "ok"
        }
        registerNativeMethod("a25.log.unmark") { args ->
            val ids = JSONArray(args[0].toString())
            synchronized(deleted) { for (i in 0 until ids.length()) deleted.remove(ids.getString(i)) }
            repaint()
            "ok"
        }
        registerNativeMethod("a25.log.clear") { _ ->
            synchronized(deleted) { deleted.clear() }
            repaint()
            "ok"
        }

        val cls = XposedHelpers.findClassIfExists(
            "com.discord.chat.presentation.message.MessageView", classLoader
        )
        cls?.declaredMethods
            ?.filter { it.parameterTypes.firstOrNull()?.name == "com.discord.chat.bridge.Message" }
            ?.forEach { method ->
                hooks += XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val view = param.thisObject as? View ?: return
                        val data = param.args[0]
                        val id = Regex("\\bid=(\\d+)").find(data.toString())?.groupValues?.get(1)
                            ?: runCatching { XposedHelpers.callMethod(data, "getId")?.toString() }.getOrNull()
                            ?: return
                        synchronized(views) { views[view] = id }
                        paint(view)
                    }
                })
            }
        XposedBridge.log("[MessageLogger] hooked ${hooks.size} method(s)")
    }
    stop {
        hooks.forEach { it.unhook() }
        hooks.clear()
        synchronized(deleted) { deleted.clear() }
        repaint()
    }
}
