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

            val structure = request.fillContexts.lastOrNull()?.structure
            val parsed = AutofillParser.parse(structure)
            if (parsed.packageName == packageName || !parsed.hasFillableFields) {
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
            val vault = App.vault

            if (!App.unlocked || vault == null) {
                val title = getString(R.string.autofill_unlock_title)
                val subtitle = getString(R.string.autofill_unlock_subtitle)
                val authSender = createAuthIntentSender(this, AutofillAuthActivity.MODE_UNLOCK_AND_FILL)
                val inlinePresentation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineActive) {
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
                InlinePresentationFactory.setResponseAuth(
                    responseBuilder = responseBuilder,
                    context = this,
                    parsed = parsed,
                    title = title,
                    subtitle = subtitle,
                    authSender = authSender,
                    inlinePresentation = inlinePresentation,
                )
                AppLog.log(
                    "autofill",
                    "locked fill pkg=${parsed.packageName} domain=${parsed.webDomain} inline=$inlineActive",
                )
                callback.onSuccess(responseBuilder.build())
                return
            }

            val allMatches = AutofillMatcher.match(
                items = vault.items,
                packageName = parsed.packageName,
                webDomain = parsed.webDomain,
            )
            val orderedMatches = if (parsed.isOtpFocused) {
                allMatches.sortedByDescending { it.totpSecret.isNotBlank() }
            } else {
                allMatches
            }

            val maxCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineActive) {
                inlineRequest!!.maxSuggestionCount
            } else {
                8
            }
            val showPickerChip = !inlineActive || maxCount >= 2 || orderedMatches.isEmpty()
            val credentialBudget = if (inlineActive) {
                InlineSlotBudget.maxCredentials(maxCount, hasActionChip = showPickerChip)
            } else {
                8
            }

            var addedDatasets = 0
            var specIndex = 0
            for (cred in orderedMatches) {
                if (addedDatasets >= credentialBudget) break
                val inlinePresentation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineActive) {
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
                val pickerInline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineActive) {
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
                "unlocked fill pkg=${parsed.packageName} domain=${parsed.webDomain} matches=$addedDatasets inline=$inlineActive",
            )
            callback.onSuccess(responseBuilder.build())
        } catch (e: Exception) {
            AppLog.log("autofill", "onFillRequest failed: ${e.javaClass.simpleName}: ${e.message}")
            callback.onFailure(e.message ?: "自动填充失败")
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onSuccess()
    }

    companion object {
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
