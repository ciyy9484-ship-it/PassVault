package com.passvault.app.autofill

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.view.View
import android.view.autofill.AutofillValue
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import com.passvault.app.MainActivity
import com.passvault.app.R
import com.passvault.app.crypto.Totp
import com.passvault.app.data.AppLog

/** 纯 Kotlin 槽位计算，便于 JVM 单测验证 */
internal object InlineSlotBudget {
    /**
     * 计算直出凭据卡片数量（为末尾操作芯片预留 1 个槽位）。
     * 例如 CJIME maxSuggestionCount = 9 时：最多 8 条凭据 + 1 条「更多密码」。
     */
    fun maxCredentials(maxSuggestionCount: Int, hasActionChip: Boolean): Int {
        if (maxSuggestionCount <= 0) return 0
        if (!hasActionChip) return maxSuggestionCount
        return (maxSuggestionCount - 1).coerceAtLeast(0)
    }

    /** 截断展示文案，避免超长标题撑满输入法候选栏或超出 Slice 大小限制 */
    fun clampLabel(raw: String, maxChars: Int = 36): String {
        val clean = raw.replace('\n', ' ').replace('\r', ' ').trim()
        return if (clean.length <= maxChars) clean else clean.take(maxChars - 1) + "…"
    }
}

/** 构造 Autofill RemoteViews 菜单与 Android 11+ 输入法内联建议（InlineSuggestionUi v1） */
internal object InlinePresentationFactory {

    private const val ACTION_ATTRIBUTION = "com.passvault.app.autofill.INLINE_ATTRIBUTION"

    fun createMenuRemoteViews(
        context: Context,
        title: String,
        subtitle: String?,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.autofill_dataset)
        rv.setTextViewText(R.id.autofill_title, InlineSlotBudget.clampLabel(title, 48))
        if (!subtitle.isNullOrBlank()) {
            rv.setTextViewText(R.id.autofill_subtitle, InlineSlotBudget.clampLabel(subtitle, 64))
            rv.setViewVisibility(R.id.autofill_subtitle, View.VISIBLE)
        } else {
            rv.setViewVisibility(R.id.autofill_subtitle, View.GONE)
        }
        return rv
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun supportsInlineV1(inlineRequest: InlineSuggestionsRequest?): Boolean {
        if (inlineRequest == null) return false
        if (inlineRequest.maxSuggestionCount <= 0) return false
        val spec = inlineRequest.inlinePresentationSpecs.firstOrNull() ?: return false
        return runCatching {
            UiVersions.getVersions(spec.style).contains(UiVersions.INLINE_UI_VERSION_1)
        }.getOrDefault(false)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun createInlinePresentation(
        context: Context,
        inlineRequest: InlineSuggestionsRequest?,
        specIndex: Int,
        title: String,
        subtitle: String?,
        pinned: Boolean = false,
        requestCode: Int = specIndex,
    ): InlinePresentation? {
        if (inlineRequest == null) return null
        val specs = inlineRequest.inlinePresentationSpecs
        if (specs.isEmpty() || inlineRequest.maxSuggestionCount <= 0) return null
        val spec: InlinePresentationSpec = specs.getOrNull(specIndex) ?: specs.last()
        return runCatching {
            val versions = UiVersions.getVersions(spec.style)
            if (!versions.contains(UiVersions.INLINE_UI_VERSION_1)) {
                return@runCatching null
            }
            val safeTitle = InlineSlotBudget.clampLabel(title, 32)
            val safeSubtitle = subtitle?.takeIf { it.isNotBlank() }?.let { InlineSlotBudget.clampLabel(it, 36) }
            val attribution = createAttributionIntent(context, requestCode)
            val contentBuilder = InlineSuggestionUi.newContentBuilder(attribution)
                .setTitle(safeTitle)
                .setStartIcon(Icon.createWithResource(context, R.drawable.ic_autofill_key))
            if (!safeSubtitle.isNullOrBlank()) {
                contentBuilder.setSubtitle(safeSubtitle)
            }
            val desc = if (!safeSubtitle.isNullOrBlank()) "$safeTitle, $safeSubtitle" else safeTitle
            contentBuilder.setContentDescription(desc)
            InlinePresentation(contentBuilder.build().slice, spec, pinned)
        }.onFailure { err ->
            AppLog.log("autofill", "构造内联建议失败：${err.javaClass.simpleName}: ${err.message}")
        }.getOrNull()
    }

    @SuppressLint("RestrictedApi")
    private fun createAttributionIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_ATTRIBUTION
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, 40_000 + requestCode, intent, flags)
    }

    /** 构建包含账号/密码/TOTP 的可填充 Dataset；inlinePresentation 为 null 时自动退回下拉菜单 */
    fun buildCredentialDataset(
        context: Context,
        parsed: ParsedForm,
        credential: MatchedCredential,
        inlinePresentation: InlinePresentation?,
        otpCodeProvider: (String) -> String? = ::safeTotpCode,
    ): Dataset? {
        val title = credential.displayTitle
        val subtitle = credential.displaySubtitle.takeIf { it.isNotBlank() }
        val menuRv = createMenuRemoteViews(context, title, subtitle)
        val username = credential.username
        val password = credential.password
        val otpCode = if (parsed.otpIds.isNotEmpty() && credential.totpSecret.isNotBlank()) {
            otpCodeProvider(credential.totpSecret)
        } else {
            null
        }

        val hasAnyValue = (parsed.usernameIds.isNotEmpty() && username.isNotBlank()) ||
            (parsed.passwordIds.isNotEmpty() && password.isNotBlank()) ||
            (parsed.otpIds.isNotEmpty() && !otpCode.isNullOrBlank())
        if (!hasAnyValue) return null

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presentations = Presentations.Builder()
                .setMenuPresentation(menuRv)
                .apply {
                    if (inlinePresentation != null) setInlinePresentation(inlinePresentation)
                }
                .build()
            val builder = Dataset.Builder(presentations)
            if (username.isNotBlank()) {
                parsed.usernameIds.forEach { id ->
                    builder.setField(id, Field.Builder().setValue(AutofillValue.forText(username)).build())
                }
            }
            if (password.isNotBlank()) {
                parsed.passwordIds.forEach { id ->
                    builder.setField(id, Field.Builder().setValue(AutofillValue.forText(password)).build())
                }
            }
            if (!otpCode.isNullOrBlank()) {
                parsed.otpIds.forEach { id ->
                    builder.setField(id, Field.Builder().setValue(AutofillValue.forText(otpCode)).build())
                }
            }
            builder.build()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            buildDatasetLegacy(parsed, username, password, otpCode, menuRv, inlinePresentation)
        } else {
            buildDatasetPreR(parsed, username, password, otpCode, menuRv)
        }
    }

    @Suppress("DEPRECATION")
    @RequiresApi(Build.VERSION_CODES.R)
    private fun buildDatasetLegacy(
        parsed: ParsedForm,
        username: String,
        password: String,
        otpCode: String?,
        menuRv: RemoteViews,
        inlinePresentation: InlinePresentation?,
    ): Dataset {
        val builder = Dataset.Builder()
        if (username.isNotBlank()) {
            parsed.usernameIds.forEach { id ->
                if (inlinePresentation != null) {
                    builder.setValue(id, AutofillValue.forText(username), menuRv, inlinePresentation)
                } else {
                    builder.setValue(id, AutofillValue.forText(username), menuRv)
                }
            }
        }
        if (password.isNotBlank()) {
            parsed.passwordIds.forEach { id ->
                if (inlinePresentation != null) {
                    builder.setValue(id, AutofillValue.forText(password), menuRv, inlinePresentation)
                } else {
                    builder.setValue(id, AutofillValue.forText(password), menuRv)
                }
            }
        }
        if (!otpCode.isNullOrBlank()) {
            parsed.otpIds.forEach { id ->
                if (inlinePresentation != null) {
                    builder.setValue(id, AutofillValue.forText(otpCode), menuRv, inlinePresentation)
                } else {
                    builder.setValue(id, AutofillValue.forText(otpCode), menuRv)
                }
            }
        }
        return builder.build()
    }

    @Suppress("DEPRECATION")
    private fun buildDatasetPreR(
        parsed: ParsedForm,
        username: String,
        password: String,
        otpCode: String?,
        menuRv: RemoteViews,
    ): Dataset {
        val builder = Dataset.Builder()
        if (username.isNotBlank()) {
            parsed.usernameIds.forEach { id ->
                builder.setValue(id, AutofillValue.forText(username), menuRv)
            }
        }
        if (password.isNotBlank()) {
            parsed.passwordIds.forEach { id ->
                builder.setValue(id, AutofillValue.forText(password), menuRv)
            }
        }
        if (!otpCode.isNullOrBlank()) {
            parsed.otpIds.forEach { id ->
                builder.setValue(id, AutofillValue.forText(otpCode), menuRv)
            }
        }
        return builder.build()
    }

    /** 构建需要跳转 Activity（选择其他密码）的 Dataset */
    fun buildAuthActionDataset(
        context: Context,
        parsed: ParsedForm,
        title: String,
        subtitle: String?,
        authSender: android.content.IntentSender,
        inlinePresentation: InlinePresentation?,
    ): Dataset {
        val menuRv = createMenuRemoteViews(context, title, subtitle)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presentations = Presentations.Builder()
                .setMenuPresentation(menuRv)
                .apply {
                    if (inlinePresentation != null) setInlinePresentation(inlinePresentation)
                }
                .build()
            val builder = Dataset.Builder(presentations)
            parsed.allFieldIds.forEach { id ->
                builder.setField(id, Field.Builder().build())
            }
            builder.setAuthentication(authSender)
            builder.build()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            buildAuthActionDatasetLegacy(parsed, menuRv, authSender, inlinePresentation)
        } else {
            buildAuthActionDatasetPreR(parsed, menuRv, authSender)
        }
    }

    @Suppress("DEPRECATION")
    @RequiresApi(Build.VERSION_CODES.R)
    private fun buildAuthActionDatasetLegacy(
        parsed: ParsedForm,
        menuRv: RemoteViews,
        authSender: android.content.IntentSender,
        inlinePresentation: InlinePresentation?,
    ): Dataset {
        val builder = Dataset.Builder()
        parsed.allFieldIds.forEach { id ->
            if (inlinePresentation != null) {
                builder.setValue(id, null, menuRv, inlinePresentation)
            } else {
                builder.setValue(id, null, menuRv)
            }
        }
        builder.setAuthentication(authSender)
        return builder.build()
    }

    @Suppress("DEPRECATION")
    private fun buildAuthActionDatasetPreR(
        parsed: ParsedForm,
        menuRv: RemoteViews,
        authSender: android.content.IntentSender,
    ): Dataset {
        val builder = Dataset.Builder()
        parsed.allFieldIds.forEach { id ->
            builder.setValue(id, null, menuRv)
        }
        builder.setAuthentication(authSender)
        return builder.build()
    }

    /** 为锁定状态构建 FillResponse 级认证入口 */
    fun setResponseAuth(
        responseBuilder: FillResponse.Builder,
        context: Context,
        parsed: ParsedForm,
        title: String,
        subtitle: String?,
        authSender: android.content.IntentSender,
        inlinePresentation: InlinePresentation?,
    ) {
        val menuRv = createMenuRemoteViews(context, title, subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presentations = Presentations.Builder()
                .setMenuPresentation(menuRv)
                .apply {
                    if (inlinePresentation != null) setInlinePresentation(inlinePresentation)
                }
                .build()
            responseBuilder.setAuthentication(parsed.allFieldIds, authSender, presentations)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setResponseAuthLegacy(responseBuilder, parsed, authSender, menuRv, inlinePresentation)
        } else {
            @Suppress("DEPRECATION")
            responseBuilder.setAuthentication(parsed.allFieldIds, authSender, menuRv)
        }
    }

    @Suppress("DEPRECATION")
    @RequiresApi(Build.VERSION_CODES.R)
    private fun setResponseAuthLegacy(
        responseBuilder: FillResponse.Builder,
        parsed: ParsedForm,
        authSender: android.content.IntentSender,
        menuRv: RemoteViews,
        inlinePresentation: InlinePresentation?,
    ) {
        if (inlinePresentation != null) {
            responseBuilder.setAuthentication(parsed.allFieldIds, authSender, menuRv, inlinePresentation)
        } else {
            responseBuilder.setAuthentication(parsed.allFieldIds, authSender, menuRv)
        }
    }

    private fun safeTotpCode(secret: String): String? =
        runCatching { Totp.code(secret) }.getOrNull()?.takeIf { it.isNotBlank() }
}
