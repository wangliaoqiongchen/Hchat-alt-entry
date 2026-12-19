package h.Hchat.hooks.items.autooriginal

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import de.robv.android.xposed.XC_MethodHook
import h.Hchat.hooks.core.BaseFeature
import h.Hchat.hooks.core.FeatureContext
import h.Hchat.hooks.core.HookRegistry
import h.Hchat.preferences.HchatStorage
import h.Hchat.utils.HLog
import h.Hchat.utils.KavaReflector
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

class AutoOriginalImageFeature : BaseFeature() {
    private var runtime: AutoOriginalImageRuntime? = null

    override fun featureId(): String = ID

    override fun name(): String = "自动勾选原图"

    override fun onFeatureInit(context: FeatureContext) {
        registerSettingsProvider(AutoOriginalImageSettingsProvider())
    }

    override fun onFeatureInstall(context: FeatureContext) {
        runtime = AutoOriginalImageRuntime(context)
        runtime?.install()
    }

    override fun onFeatureDestroy(context: FeatureContext) {
        runtime = null
    }

    companion object {
        const val ID = "auto_original_image"
    }
}

private class AutoOriginalImageRuntime(
    private val context: FeatureContext
) {
    private val prefs = HchatStorage.preferences(
        context.hostContext(),
        AutoOriginalImageSettings.PREFS_NAME
    )
    private val hookedMethods = ConcurrentHashMap.newKeySet<Method>()

    fun install(): Boolean {
        var installed = 0
        TARGET_CLASSES.forEach { className ->
            val clazz = KavaReflector.loadClass(className, context.hostClassLoader()) ?: return@forEach
            val method = KavaReflector.findDeclaredMethod(clazz, "onCreate", Bundle::class.java)
                ?: return@forEach
            if (hookedMethods.contains(method)) {
                installed++
            } else if (hookMethod(method)) {
                installed++
            }
        }
        // 8.0.81 聊天发图先经 GalleryEntryUI 中转，onResume 里 doRedirect 重建 Intent
        // 透传到相册页；必须在 onResume 前把原图参数写进中转 Intent，否则转发后丢失。
        val entry = KavaReflector.loadClass(GALLERY_ENTRY_UI, context.hostClassLoader())
        val entryResume = entry?.let { KavaReflector.findDeclaredMethod(it, "onResume") }
        if (entryResume != null && hookMethod(entryResume)) {
            installed++
        }
        // 8.0.81 聊天「+」相册实际启动 LocalMediaPickerUI（全新选择器，不读原图参数），
        // 需要钩挂其结果回传方法在回传 Intent 上补原图参数。
        if (installPickerResultHook()) {
            installed++
        }
        if (installed == 0) {
            HLog.e("$TAG 未找到图片发送页面 Hook 入口")
        }
        return installed > 0
    }

    private fun hookMethod(method: Method): Boolean {
        if (Modifier.isAbstract(method.modifiers) || method.declaringClass.isInterface) {
            return false
        }
        return runCatching {
            HookRegistry.get().hook(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!prefs.getBoolean(
                            AutoOriginalImageSettings.KEY_ENABLE,
                            AutoOriginalImageSettings.DEFAULT_ENABLE
                        )
                    ) {
                        return
                    }
                    val activity = param.thisObject as? Activity ?: return
                    val intent = activity.intent
                    if (!isChatImageSend(intent)) return
                    intent.putExtra("key_send_raw_image", true)
                    intent.putExtra("send_raw_img", true)
                }
            })
            hookedMethods.add(method)
            true
        }.getOrElse {
            HLog.e("$TAG 安装图片发送页面 Hook 失败: ${method.toGenericString()}", it)
            false
        }
    }

    /**
     * 8.0.81 聊天「+」相册入口是全新的 LocalMediaPickerUI（plugin.picker 包），
     * 它不读取 key_send_raw_image/send_raw_img，原图信息通过选图结果回传链路传递。
     * 需要在它把结果回传给聊天页前改写：钩挂其 J8(I, Intent) 回传方法，
     * 当回传 Intent 含 GalleryUI_ToUser（聊天发图）时补上两个原图参数。
     * 方法名混淆逐版漂移，用 DEX 字符串锚点动态定位。
     */
    private fun installPickerResultHook(): Boolean {
        val picker = KavaReflector.loadClass(LOCAL_MEDIA_PICKER_UI, context.hostClassLoader())
            ?: return false
        val callback = picker.declaredMethods.firstOrNull { method ->
            method.parameterTypes.size == 2 &&
                method.parameterTypes[0] == Integer.TYPE &&
                method.parameterTypes[1] == Intent::class.java &&
                method.returnType == Void.TYPE &&
                usesPickerResultAnchors(method)
        } ?: run {
            HLog.e("$TAG LocalMediaPickerUI 回传方法未定位到（锚点: $PICKER_RESULT_ANCHOR）", null)
            return false
        }
        return runCatching {
            HookRegistry.get().hook(callback, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!prefs.getBoolean(
                            AutoOriginalImageSettings.KEY_ENABLE,
                            AutoOriginalImageSettings.DEFAULT_ENABLE
                        )
                    ) {
                        return
                    }
                    val intent = param.args?.getOrNull(1) as? Intent ?: return
                    if (intent.getStringExtra("GalleryUI_ToUser").isNullOrBlank()) return
                    intent.putExtra("key_send_raw_image", true)
                    intent.putExtra("send_raw_img", true)
                }
            })
            hookedMethods.add(callback)
            true
        }.getOrElse {
            HLog.e("$TAG 安装 LocalMediaPickerUI 回传 Hook 失败: ${callback.toGenericString()}", it)
            false
        }
    }

    private fun usesPickerResultAnchors(method: Method): Boolean {
        // LocalMediaPickerUI 只有一个 (I, Intent)->void 方法携带 SendImgComponent 锚点，
        // 签名本身已是强约束，锚点交给 DexKit。
        return runCatching {
            context.dexKitBridge().findMethod(
                org.luckypray.dexkit.query.FindMethod().apply {
                    matcher(org.luckypray.dexkit.query.matchers.MethodMatcher().apply {
                        declaredClass(LOCAL_MEDIA_PICKER_UI)
                        returnType("void")
                        usingStrings(PICKER_RESULT_ANCHOR)
                    })
                }
            ).mapNotNull { data ->
                runCatching { data.getMethodInstance(context.hostClassLoader()) }.getOrNull()
            }.any { candidate ->
                candidate.declaringClass == method.declaringClass &&
                    candidate.name == method.name &&
                    candidate.parameterTypes.size == 2 &&
                    candidate.parameterTypes[0] == Integer.TYPE &&
                    candidate.parameterTypes[1] == Intent::class.java
            }
        }.getOrDefault(false)
    }

    private fun isChatImageSend(intent: Intent): Boolean {
        return intent.getIntExtra("query_source_type", 3) == CHAT_SOURCE_TYPE &&
            !intent.getStringExtra("GalleryUI_ToUser").isNullOrBlank()
    }

    companion object {
        private const val TAG = "[Hchat:AutoOriginalImage]"
        private const val CHAT_SOURCE_TYPE = 3
        private const val GALLERY_ENTRY_UI = "com.tencent.mm.plugin.gallery.ui.GalleryEntryUI"
        private const val LOCAL_MEDIA_PICKER_UI = "com.tencent.mm.plugin.picker.LocalMediaPickerUI"

        /**
         * LocalMediaPickerUI 的结果回传方法（8.0.81 DEX 确认）：
         * (I, Intent)->void，日志锚点 "MicroMsg.ChattingUI.SendImgComponent"。
         * 混淆方法名逐版漂移，按签名 + 锚点经 DexKit 定位，不写死方法名。
         */
        private const val PICKER_RESULT_ANCHOR = "MicroMsg.ChattingUI.SendImgComponent"

        private val TARGET_CLASSES = listOf(
            "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI",
            "com.tencent.mm.plugin.gallery.ui.ImagePreviewUI"
        )
    }
}
