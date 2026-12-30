package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.data.Prefs
import com.passvault.app.data.TagOrder
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text

/**
 * 关联标签底部弹层（照「账号本子」）：标题 + 右上「添加」、已有标签点选（选中高亮）、底部「保存」。
 * 可选标签 = 全库未删除条目的标签（按用户自定义顺序）+ 当前已选 + 本次新添加的。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagPickerSheet(
    initial: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    fun close() {
        if (!closing) {
            closing = true
            shown = false
        }
    }
    LaunchedEffect(closing) {
        if (closing) {
            delay(240)
            onDismiss()
        }
    }
    BackHandler(enabled = !closing) { close() }

    val selected = remember {
        mutableStateListOf<String>().apply {
            addAll(initial.map { it.trim() }.filter { it.isNotEmpty() }.distinct())
        }
    }
    val options = remember {
        val vaultTags = App.vault?.items.orEmpty().filter { !it.deleted }.flatMap { it.tags }
        mutableStateListOf<String>().apply {
            addAll(TagOrder.ordered(vaultTags + selected, Prefs.tagOrder(App.appContext)))
        }
    }
    var adding by remember { mutableStateOf(false) }
    var newTag by remember { mutableStateOf("") }

    fun addTag() {
        val parts = TagOrder.parseInput(newTag)
        if (parts.isEmpty()) {
            App.toast("请输入标签名")
            return
        }
        parts.forEach { tag ->
            if (tag !in options) options.add(tag)
            if (tag !in selected) selected.add(tag)
        }
        newTag = ""
        adding = false
    }

    val c = vaultPalette()
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.matchParentSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) { close() },
            )
        }
        AnimatedVisibility(
            visible = shown,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .clip(VaultStyle.sheet)
                    .background(c.card)
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text(
                        "关联标签",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    Text(
                        if (adding) "取消" else "添加",
                        fontSize = 14.sp,
                        color = c.accent,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                adding = !adding
                                if (!adding) newTag = ""
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
                if (adding) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VaultTextField(
                            value = newTag,
                            onValueChange = { newTag = it },
                            modifier = Modifier.weight(1f),
                            label = "新标签名（多个用逗号分隔）",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { addTag() }),
                        )
                        VaultButton(text = "确定", onClick = { addTag() })
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    if (options.isEmpty()) {
                        Text(
                            "还没有标签，点右上角「添加」新建一个",
                            fontSize = 13.sp,
                            color = c.muted,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            options.forEach { tag ->
                                val on = tag in selected
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (on) c.soft else c.field)
                                        .selectable(
                                            selected = on,
                                            role = Role.Checkbox,
                                        ) {
                                            if (on) selected.remove(tag) else selected.add(tag)
                                        }
                                        .heightIn(min = 44.dp)
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        tag,
                                        fontSize = 15.sp,
                                        color = if (on) c.accent else c.text,
                                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = { onSave(selected.toList()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(color = c.accent, contentColor = c.onAccent),
                ) {
                    Text("保存", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
