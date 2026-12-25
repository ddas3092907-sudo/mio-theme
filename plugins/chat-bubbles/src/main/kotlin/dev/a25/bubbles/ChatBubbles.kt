// Adapted from BubbleModule.kt in PlaceholderXposed (OSL-3.0), itself ported from rainXposed.
// Licensed under the Open Software License 3.0.
@file:JvmName("ChatBubbles")

package dev.a25.bubbles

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

private const val BUBBLE_COLOR = 0xB31B2336L
private const val BUBBLE_CORNER = 14
private const val AVATAR_CORNER = 30

private val Int.px get() = (this * Resources.getSystem().displayMetrics.density).toInt()
private val ViewGroup.kids get() = (0 until childCount).map { getChildAt(it) }
private val View.typeName get() = javaClass.simpleName

private val hooks = mutableListOf<XC_MethodHook.Unhook>()
private val basePadding = WeakHashMap<View, Int>()

val chatBubbles = plugin {
    start {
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
                            runCatching { decorate(view) }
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

private fun decorate(message: ViewGroup) {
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

    val body = message.kids.filterIsInstance<LinearLayout>()
        .firstOrNull { layout -> layout.kids.any { it.typeName == "ConstraintLayout" } } ?: return
    val header = body.kids.firstOrNull { it.typeName == "ConstraintLayout" } as? ViewGroup
    val hasHeader = header != null && header.kids.any { it.visibility == View.VISIBLE }

    if (hasHeader) {
        body.bubble(0, top = true, bottom = accessories == null)
        body.setPadding(12.px, 8.px, 0, if (accessories == null) 8.px else 0)
        body.translationX = -6.px.toFloat()
    } else {
        body.background = null
        body.setPadding(0, 0, 0, 0)
        body.translationX = 0f
    }

    accessories?.let { view ->
        val left = leftMargin(view) ?: return@let
        view.bubble(left, top = !hasHeader, bottom = true)
        view.setPadding(12.px, if (hasHeader) 0 else 8.px, 6.px, 8.px)
        view.translationX = -6.px.toFloat()
    }
}

private fun ViewGroup.bubble(left: Int, top: Boolean, bottom: Boolean) {
    val r = BUBBLE_CORNER.px.toFloat()
    val shape = GradientDrawable().apply {
        setColor(BUBBLE_COLOR.toInt())
        cornerRadii = FloatArray(8) { if ((it < 4 && top) || (it >= 4 && bottom)) r else 0f }
    }
    background = InsetDrawable(shape, left, 0, 6.px, 0)
}

private fun roundAvatar(message: ViewGroup) {
    val res = message.resources
    val pkg = message.context.packageName
    val avatar = message.findViewById<View>(res.getIdentifier("author_avatar", "id", pkg)) as? ImageView
        ?: return
    avatar.outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val radius = AVATAR_CORNER / 100f * minOf(view.width, view.height)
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
