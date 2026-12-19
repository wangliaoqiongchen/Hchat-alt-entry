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
        // 8.0.81 聊天「+」相册实际启动 LocalMediaPickerUI（全新选择器），
        // 原图开关是选择器内部 MVVM 状态 ChattingLocalMediaPickerState.sendOriginal，
        // 初始值来自 ChattingLocalMediaPickerFeatureArguments.getInitialSendOriginal；
        // 钩挂该 getter 让进页时原图即为选中态。
        if (installInitialSendOriginalHook()) {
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
     * 8.0.81 聊天「+」相册走全新选择器 LocalMediaPickerUI，原图开关不经过
     * Intent extra（key_send_raw_image/send_raw_img 只在旧 AlbumPreviewUI 链路生效），
     * 而是选择器内部状态 `ChattingLocalMediaPickerState.sendOriginal`（y14.s2#g，
     * MVVM 状态类），由 ChattingLocalMediaPickerFeatureArguments.initialSendOriginal
     * 初始化、用户手动点击切换，随发送计划 y14.l2#sendOriginal 交给发送链。
     *
     * 因此自动勾选 = 让选择器的初始状态为开。钩挂 Arguments 的无参 getter
     * getInitialSendOriginal()，返回 true 即可让「原图」开关在进页时就是选中态。
     */
    private fun installInitialSendOriginalHook(): Boolean {
        val arguments = KavaReflector.loadClass(CHAT_PICKER_ARGUMENTS, context.hostClassLoader())
            ?: return false
        val getter = arguments.declaredMethods.firstOrNull { method ->
            method.parameterTypes.isEmpty() &&
                method.returnType == java.lang.Boolean.TYPE &&
                (method.name == "getInitialSendOriginal" || isInitialSendOriginalGetter(method))
        } ?: run {
            HLog.e("$TAG ChattingLocalMediaPickerFeatureArguments 原图初始值 getter 未找到", null)
            return false
        }
        return runCatching {
            HookRegistry.get().hook(getter, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!prefs.getBoolean(
                            AutoOriginalImageSettings.KEY_ENABLE,
                            AutoOriginalImageSettings.DEFAULT_ENABLE
                        )
                    ) {
                        return
                    }
                    param.result = true
                }
            })
            hookedMethods.add(getter)
            true
        }.getOrElse {
            HLog.e("$TAG 安装 initialSendOriginal Hook 失败: ${getter.toGenericString()}", it)
            false
        }
    }

    private fun isInitialSendOriginalGetter(method: Method): Boolean {
        // 8.0.81 的 getInitialSendOriginal 为明文名；防后续版本混淆，
        // 兜底按「无参 boolean getter 且类含 initialSendOriginal 字段语义」校验：
        // ChattingLocalMediaPickerFeatureArguments 是 data class，字段 getter 与
        // componentN 成对，这里用字段存在性确认。
        if (method.name.startsWith("get") || method.name.startsWith("is")) return false
        return KavaReflector.declaredFields(method.declaringClass).any { field ->
            field.type == java.lang.Boolean.TYPE && !Modifier.isStatic(field.modifiers)
        }
    }

    private fun isChatImageSend(intent: Intent): Boolean {
        return intent.getIntExtra("query_source_type", 3) == CHAT_SOURCE_TYPE &&
            !intent.getStringExtra("GalleryUI_ToUser").isNullOrBlank()
    }

    companion object {
        private const val TAG = "[Hchat:AutoOriginalImage]"
        private const val CHAT_SOURCE_TYPE = 3
        private const val GALLERY_ENTRY_UI = "com.tencent.mm.plugin.gallery.ui.GalleryEntryUI"
        private const val CHAT_PICKER_ARGUMENTS =
            "com.tencent.mm.plugin.picker.scene.chatting.ChattingLocalMediaPickerFeatureArguments"

        private val TARGET_CLASSES = listOf(
            "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI",
            "com.tencent.mm.plugin.gallery.ui.ImagePreviewUI"
        )
    }
}
