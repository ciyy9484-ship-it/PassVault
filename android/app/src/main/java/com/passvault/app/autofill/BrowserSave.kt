package com.passvault.app.autofill

import android.app.assist.AssistStructure
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.service.autofill.FillContext
import android.service.autofill.FillResponse
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.autofill.AutofillId
import com.passvault.app.data.Prefs

internal fun browserSaveOptions(context: Context): BrowserSaveOptions =
    if (Prefs.autofillEnabled(context)) BrowserSaveOptions(Prefs.browserSave(context), Prefs.browserUpdate(context))
    else BrowserSaveOptions(false, false)

/** Android 只在用户接受系统保存提示之后，才会通过 SaveRequest 提供提交值。 */
internal object BrowserSave {
    fun offer(builder: FillResponse.Builder, context: FillContext, form: BrowserForm<AutofillId>) {
        val info = SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD, form.passwords.toTypedArray())
            .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
            .setDescription("在 PassVault 中核对 ${form.origin} 的账号后保存")
        form.username?.let { info.setOptionalIds(arrayOf(it)) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            info.setPositiveAction(SaveInfo.POSITIVE_BUTTON_STYLE_CONTINUE)
        }
        // 绑定本次请求和原表单，绝不拼接前一页、其他域名或其他窗口里的账号密码。
        builder.setClientState(Bundle().apply {
            putInt("request", context.requestId)
            putString("browser", context.structure.activityComponent?.packageName)
            putString("origin", form.origin)
            putParcelableArrayList("passwordIds", ArrayList(form.passwords))
            putParcelable("usernameId", form.username)
        })
        builder.setSaveInfo(info.build())
    }

    @Suppress("DEPRECATION")
    fun submitted(
        request: SaveRequest,
        isBrowserPackage: ((String?) -> Boolean)? = null,
    ): BrowserLogin? {
        val state = request.clientState ?: return null
        val context = request.fillContexts.lastOrNull() ?: return null
        if (context.requestId != state.getInt("request")) return null
        val structure = context.structure
        // 必须与 onFillRequest 用同一套浏览器判定（动态发现），否则不在静态名单里的浏览器
        // 能弹出保存提示，但提交后 loginForm 为 null，永远显示「未能确认网站或密码」。
        val parsed = AutofillParser.parse(structure, forBrowserSave = true, isBrowserPackage = isBrowserPackage)
        val form = parsed.loginForm ?: return null
        if (parsed.packageName != state.getString("browser") || form.origin != state.getString("origin") ||
            form.passwords != state.getParcelableArrayList<AutofillId>("passwordIds") ||
            form.username != state.getParcelable<AutofillId>("usernameId")) return null

        val values = mutableMapOf<AutofillId, CharSequence?>()
        fun collect(node: AssistStructure.ViewNode) {
            val id = node.autofillId
            if (id != null && (id in form.passwords || id == form.username)) {
                val value = node.autofillValue
                values[id] = if (value?.isText == true) value.textValue else null
            }
            for (i in 0 until node.childCount) collect(node.getChildAt(i))
        }
        for (i in 0 until structure.windowNodeCount) collect(structure.getWindowNodeAt(i).rootViewNode)
        return form.read(values::get, browserTag(state.getString("browser")))
    }
}
