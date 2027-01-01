package com.passvault.app.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.inputmethod.InlineSuggestionsRequest
import com.passvault.app.App
import com.passvault.app.R
import com.passvault.app.data.AppLog
import com.passvault.app.data.Prefs
import java.util.concurrent.atomic.AtomicInteger

/**
 * PassVault 系统自动填充服务。
 *
 * 支持 Android 11+（API 30+）输入法内联建议（InlineSuggestionsRequest / InlinePresentation），
 * 兼容 CJIME 等使用 androidx.autofill.inline v1 协议的第三方输入法候选栏，
 * 同时为旧版本 Android 或不支持内联建议的输入法保留 RemoteViews 下拉菜单兜底。
 */
class PassVaultAutofillService : AutofillService() {

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        try {
            App.init(applicationContext)
            if (!Prefs.autofillEnabled(this)) {
                callback.onSuccess(null)
                return
            }

            val context = request.fillContexts.lastOrNull()
            val options = browserSaveOptions(this)
            val parsed = AutofillParser.parse(
                context?.structure,
                forBrowserSave = options.enabled,
                isBrowserPackage = { pkg -> BrowserPackageClassifier.matchesWebDomain(this, pkg) },
            )
            val form = parsed.loginForm?.takeIf { worthOffering(it, App.vault?.items, options) }
            // 提前 return 前必须留痕：否则「服务没被调用」和「字段没认出来」在日志上分不开。
            AppLog.log(
                "autofill",
                "probe pkg=${parsed.packageName} domain=${parsed.webDomain} " +
                    "user=${parsed.usernameIds.size} pw=${parsed.passwordIds.size} " +
                    "otp=${parsed.otpIds.size} form=${form != null} enabled=${options.enabled}",
            )
            if (context == null || parsed.packageName == packageName || (!parsed.hasFillableFields && form == null)) {
                AppLog.log(
                    "autofill",
                    "skip fill: context=${context != null} self=${parsed.packageName == packageName} " +
                        "fields=${parsed.hasFillableFields} form=${form != null}",
                )
                callback.onSuccess(null)
                return
            }

            val inlineRequest: InlineSuggestionsRequest? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Prefs.autofillInline(this)) {
                    request.inlineSuggestionsRequest
                } else {
                    null
                }
            val inlineActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                InlinePresentationFactory.supportsInlineV1(inlineRequest)

            val responseBuilder = FillResponse.Builder()
            if (form != null) {
                BrowserSave.offer(responseBuilder, context, form)
                AppLog.log("autofill", "offer save origin=${form.origin} create=${options.create} update=${options.update}")
                if (!parsed.hasFillableFields) {
                    callback.onSuccess(responseBuilder.build())
                    return
                }
            } else if (options.enabled) {
                // 只记数量和域名，不记输入内容；用于排查为什么某个页面没有保存提示
                AppLog.log(
                    "autofill",
                    "save not offered: domain=${parsed.webDomain} user=${parsed.usernameIds.size} " +
                        "pw=${parsed.passwordIds.size} otp=${parsed.otpIds.size} form=${parsed.loginForm != null}",
                )
            }
            val vault = App.vault

            // 内联门控必须在锁定分支之前算好：锁定态的「解锁 PassVault」卡同样是内联一键路径。
            // 三处 createInlinePresentation（锁定卡 / 凭据卡 / picker）统一由 inlineAllowed 控制。
            val browsedTier = BrowserPackageClassifier.tierOf(this, parsed.packageName)
            val inlineAllowed = InlineGate.allowInline(inlineActive, browsedTier)

            // 验证码输入框聚焦且保险库锁定时不弹「解锁 PassVault」：解锁后大概率也没有 TOTP 可填
            if (!App.unlocked && parsed.isOtpFocused) {
                AppLog.log(
                    "autofill",
                    "otp focus locked: skip fill pkg=${parsed.packageName} domain=${parsed.webDomain}",
                )
                callback.onSuccess(null)
                return
            }

            if (!App.unlocked || vault == null) {
                val title = getString(R.string.autofill_unlock_title)
                val subtitle = getString(R.string.autofill_unlock_subtitle)
                val authSender = createAuthIntentSender(this, AutofillAuthActivity.MODE_UNLOCK_AND_FILL)
                val inlinePresentation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineAllowed) {
                    InlinePresentationFactory.createInlinePresentation(
                        context = this,
                        inlineRequest = inlineRequest,
                        specIndex = 0,
                        title = title,
                        subtitle = subtitle,
                        pinned = false,
                        requestCode = nextReqCode(),
                    )
                } else {
                    null
                }
                // 必须用 dataset 级认证：response 级认证（FillResponse.setAuthentication）下
                // 认证 Activity 返回 Dataset 会被系统按「invalid index (65535)」丢弃，解锁后
                // 点账号密码不回填；dataset 级认证返回 Dataset 才会走 autoFill。
                val unlockDataset = InlinePresentationFactory.buildAuthActionDataset(
                    context = this,
                    parsed = parsed,
                    title = title,
                    subtitle = subtitle,
                    authSender = authSender,
                    inlinePresentation = inlinePresentation,
                )
                responseBuilder.addDataset(unlockDataset)
                AppLog.log(
                    "autofill",
                    "locked fill pkg=${parsed.packageName} domain=${parsed.webDomain} " +
                        "inline=$inlineActive tier=$browsedTier inlineAllowed=$inlineAllowed",
                )
                callback.onSuccess(responseBuilder.build())
                return
            }

            val allMatches = AutofillMatcher.match(
                items = vault.items,
                packageName = parsed.packageName,
                webDomain = parsed.webDomain,
                tierResolver = { pkg -> BrowserPackageClassifier.tierOf(this, pkg) },
            )
            val orderedMatches = AutofillMatcher.fillCandidates(allMatches, parsed.isOtpFocused)
            if (parsed.isOtpFocused && orderedMatches.isEmpty()) {
                AppLog.log(
                    "autofill",
                    "otp focus: no totp match, skip fill pkg=${parsed.packageName} domain=${parsed.webDomain}",
                )
                callback.onSuccess(null)
                return
            }

            // 门控值 inlineAllowed 已在锁定分支之前算好，这里是同一个值。
            val maxCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineActive) {
                inlineRequest!!.maxSuggestionCount
            } else {
                8
            }
            // 验证码框只给能填 TOTP 的候选，不提供「更多密码」入口（picker 会列出填不了验证码的密码条目）
            val showPickerChip = !parsed.isOtpFocused && (!inlineAllowed || maxCount >= 2 || orderedMatches.isEmpty())
            val credentialBudget = if (inlineAllowed) {
                InlineSlotBudget.maxCredentials(maxCount, hasActionChip = showPickerChip)
            } else {
                8
            }

            var addedDatasets = 0
            var specIndex = 0
            for (cred in orderedMatches) {
                if (addedDatasets >= credentialBudget) break
                val inlinePresentation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineAllowed) {
                    InlinePresentationFactory.createInlinePresentation(
                        context = this,
                        inlineRequest = inlineRequest,
                        specIndex = specIndex,
                        title = cred.displayTitle,
                        subtitle = cred.displaySubtitle.takeIf { it.isNotBlank() },
                        pinned = false,
                        requestCode = nextReqCode(),
                    )
                } else {
                    null
                }
                val dataset = InlinePresentationFactory.buildCredentialDataset(
                    context = this,
                    parsed = parsed,
                    credential = cred,
                    inlinePresentation = inlinePresentation,
                    securityNotice = null,
                )
                if (dataset != null) {
                    responseBuilder.addDataset(dataset)
                    addedDatasets++
                    specIndex++
                }
            }

            if (showPickerChip) {
                val pickerTitle = if (addedDatasets > 0) {
                    getString(R.string.autofill_picker_short)
                } else {
                    getString(R.string.autofill_picker_title)
                }
                val pickerSubtitle: String? = null
                val pickerSender = createAuthIntentSender(this, AutofillAuthActivity.MODE_PICKER)
                val pickerInline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineAllowed) {
                    InlinePresentationFactory.createInlinePresentation(
                        context = this,
                        inlineRequest = inlineRequest,
                        specIndex = specIndex,
                        title = pickerTitle,
                        subtitle = pickerSubtitle,
                        pinned = true,
                        requestCode = nextReqCode(),
                    )
                } else {
                    null
                }
                val pickerDataset = InlinePresentationFactory.buildAuthActionDataset(
                    context = this,
                    parsed = parsed,
                    title = pickerTitle,
                    subtitle = pickerSubtitle,
                    authSender = pickerSender,
                    inlinePresentation = pickerInline,
                )
                responseBuilder.addDataset(pickerDataset)
            }

            AppLog.log(
                "autofill",
                "unlocked fill pkg=${parsed.packageName} domain=${parsed.webDomain} matches=$addedDatasets " +
                    "inline=$inlineActive tier=${BrowserPackageClassifier.tierOf(this, parsed.packageName)}",
            )
            callback.onSuccess(responseBuilder.build())
        } catch (e: Exception) {
            AppLog.log("autofill", "onFillRequest failed: ${e.javaClass.simpleName}")
            callback.onFailure("自动填充失败")
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        App.init(applicationContext)
        val options = browserSaveOptions(this)
        if (!options.enabled) {
            callback.onSuccess()
            return
        }
        val login = runCatching {
            BrowserSave.submitted(request) { pkg -> BrowserPackageClassifier.matchesWebDomain(this, pkg) }
        }.getOrNull()
        if (login != null) {
            val vault = App.vault
            if (App.unlocked && vault != null && login.username.isNotEmpty()) {
                val decision = login.decide(vault.items, login.username, options)
                // 密码没变就没什么可存；其他情况都进核对页，让用户看到能不能存、为什么不能存
                if (decision == LoginDecision.Unchanged) {
                    AppLog.log("autofill", "save origin=${login.origin} result=Unchanged")
                    login.clear()
                    callback.onSuccess()
                    return
                }
            }
            AppLog.log("autofill", "save origin=${login.origin} result=review")
        } else {
            // 用户已经点过系统的「继续」：交给说明页交代原因，不能一声不响地关掉
            AppLog.log("autofill", "save rejected: submitted form could not be verified")
        }
        val pending = PendingSave(login, if (login == null) PendingBrowserSave.UNVERIFIED else null)
        val sender = runCatching { BrowserSaveActivity.intentSender(this, pending) }.getOrNull()
        if (sender == null) {
            PendingBrowserSave.clear()
            AppLog.log("autofill", "save result=ActivityUnavailable")
            callback.onFailure("无法打开 PassVault，请重新提交")
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            callback.onSuccess(sender)
        } else {
            // Android 8 没有带 IntentSender 的回调，仍然要走同一个确认页。
            val opened = runCatching { sender.sendIntent(this, 0, null, null, null) }.isSuccess
            if (opened) callback.onSuccess() else {
                PendingBrowserSave.clear()
                callback.onFailure("无法打开 PassVault，请重新提交")
            }
        }
    }

    companion object {
        /** Tier 2（非系统浏览器）候选的固定风险提示，只出现在系统下拉菜单里。 */
        internal const val TIER2_NOTICE = "非系统浏览器 · 确认页面可信后再选"

        private val reqCounter = AtomicInteger(1000)

        private fun nextReqCode(): Int = reqCounter.incrementAndGet() and 0x7FFF

        fun createAuthIntentSender(context: Context, mode: String): IntentSender {
            val intent = Intent(context, AutofillAuthActivity::class.java).apply {
                putExtra(AutofillAuthActivity.EXTRA_MODE, mode)
            }
            val mutability = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val flags = PendingIntent.FLAG_CANCEL_CURRENT or mutability
            val pi = PendingIntent.getActivity(context, nextReqCode(), intent, flags)
            return pi.intentSender
        }
    }
}
