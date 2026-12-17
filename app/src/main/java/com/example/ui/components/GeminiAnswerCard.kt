package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.GeminiAnswerUiState
import com.example.ai.isVisible
import com.example.ai.queryOrNull
import com.example.localization.LocalBrowserStrings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalReducedMotion

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeminiAnswerCard(
    state: GeminiAnswerUiState,
    isCompactOverlay: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isVisible) return

    val strings = LocalBrowserStrings.current
    val reducedMotion = LocalReducedMotion.current
    val colors = MaterialTheme.colorScheme
    val queryKey = state.queryOrNull.orEmpty()

    var isCollapsed by rememberSaveable(queryKey) { mutableStateOf(false) }
    var showFullText by rememberSaveable(queryKey) { mutableStateOf(false) }

    val cardBrush = remember(colors.surface, colors.primaryContainer, colors.secondaryContainer) {
        Brush.linearGradient(
            colors = listOf(
                colors.primaryContainer.copy(alpha = 0.42f),
                colors.surface,
                colors.secondaryContainer.copy(alpha = 0.28f)
            )
        )
    }
    val borderBrush = remember(colors.primary, colors.secondary) {
        Brush.linearGradient(
            colors = listOf(
                colors.primary.copy(alpha = 0.52f),
                colors.secondary.copy(alpha = 0.38f)
            )
        )
    }
    val badgeBrush = remember(colors.primary, colors.secondary) {
        Brush.linearGradient(
            colors = listOf(colors.primary, colors.secondary)
        )
    }

    val isLoading = state is GeminiAnswerUiState.Loading
    val isStreaming = state is GeminiAnswerUiState.Streaming
    val answerText = when (state) {
        is GeminiAnswerUiState.Streaming -> state.text
        is GeminiAnswerUiState.Success -> state.text
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        tonalElevation = 3.dp,
        shadowElevation = if (isCompactOverlay) 4.dp else 1.dp,
        border = BorderStroke(1.dp, borderBrush),
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (reducedMotion || isStreaming) Modifier
                else Modifier.animateContentSize(animationSpec = tween(durationMillis = 120))
            )
            .testTag("gemini_answer_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
        ) {
            // Header row (tapping title area toggles collapse/expand)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isCollapsed = !isCollapsed }
                    .padding(start = 14.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(badgeBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = strings.geminiTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = colors.primaryContainer.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isLoading || isStreaming) {
                                    CircularProgressIndicator(
                                        strokeWidth = 1.8.dp,
                                        color = colors.primary,
                                        modifier = Modifier.size(10.dp)
                                    )
                                }
                                Text(
                                    text = when {
                                        isLoading -> strings.geminiThinking
                                        isStreaming -> strings.geminiAnswering
                                        else -> strings.geminiBadge
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (!answerText.isNullOrBlank() && state is GeminiAnswerUiState.Success) {
                    IconButton(
                        onClick = { onCopy(answerText) },
                        modifier = Modifier.testTag("gemini_copy_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = strings.geminiCopy,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { isCollapsed = !isCollapsed },
                    modifier = Modifier.testTag("gemini_toggle_btn")
                ) {
                    Icon(
                        imageVector = if (isCollapsed) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                        contentDescription = if (isCollapsed) strings.geminiExpand else strings.geminiCollapse,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("gemini_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = strings.close,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = !isCollapsed,
                enter = if (reducedMotion) fadeIn() else fadeIn(tween(120)) + expandVertically(tween(140)),
                exit = if (reducedMotion) fadeOut() else fadeOut(tween(100)) + shrinkVertically(tween(120))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                ) {
                    when (state) {
                        is GeminiAnswerUiState.Loading -> {
                            GeminiLoadingSkeleton(
                                reducedMotion = reducedMotion,
                                baseColor = colors.primary.copy(alpha = 0.22f)
                            )
                        }

                        is GeminiAnswerUiState.Streaming,
                        is GeminiAnswerUiState.Success -> {
                            val rawText = answerText.orEmpty().trim()
                            val formatted = remember(rawText, colors.primaryContainer, colors.onPrimaryContainer) {
                                formatGeminiAnswerText(
                                    raw = rawText,
                                    codeBg = colors.primaryContainer.copy(alpha = 0.55f),
                                    codeFg = colors.onPrimaryContainer
                                )
                            }
                            val isLong = rawText.length > 420 || rawText.count { it == '\n' } >= 6
                            val shouldClamp = !isCompactOverlay && !isStreaming && isLong && !showFullText

                            val bodyModifier = if (isCompactOverlay) {
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 190.dp)
                                    .verticalScroll(rememberScrollState())
                            } else {
                                Modifier.fillMaxWidth()
                            }

                            Box(modifier = bodyModifier) {
                                SelectionContainer {
                                    Text(
                                        text = formatted,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                        color = colors.onSurface,
                                        maxLines = if (shouldClamp) 8 else Int.MAX_VALUE,
                                        overflow = if (shouldClamp) TextOverflow.Ellipsis else TextOverflow.Clip,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("gemini_answer_text")
                                    )
                                }
                            }

                            if (!isCompactOverlay && !isStreaming && isLong) {
                                Spacer(modifier = Modifier.height(2.dp))
                                TextButton(
                                    onClick = { showFullText = !showFullText },
                                    modifier = Modifier.testTag("gemini_show_more_btn")
                                ) {
                                    Text(if (showFullText) strings.geminiShowLess else strings.geminiShowMore)
                                }
                            }

                            if (isStreaming) {
                                Spacer(modifier = Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    color = colors.primary,
                                    trackColor = colors.primaryContainer.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = strings.geminiDisclaimer,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }

                        is GeminiAnswerUiState.Error -> {
                            Surface(
                                color = colors.errorContainer.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = colors.error,
                                            modifier = Modifier
                                                .padding(top = 1.dp)
                                                .size(18.dp)
                                        )
                                        Text(
                                            text = state.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onErrorContainer,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("gemini_error_text")
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = onRetry,
                                            modifier = Modifier.testTag("gemini_retry_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(strings.retry)
                                        }
                                    }
                                }
                            }
                        }

                        is GeminiAnswerUiState.Idle,
                        is GeminiAnswerUiState.Dismissed -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun GeminiLoadingSkeleton(
    reducedMotion: Boolean,
    baseColor: Color
) {
    val alpha = if (reducedMotion) {
        0.55f
    } else {
        val transition = rememberInfiniteTransition(label = "gemini_shimmer")
        val animated by transition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "gemini_shimmer_alpha"
        )
        animated
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(baseColor.copy(alpha = alpha))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(baseColor.copy(alpha = alpha * 0.85f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(baseColor.copy(alpha = alpha * 0.7f))
        )
    }
}

internal fun formatGeminiAnswerText(
    raw: String,
    codeBg: Color,
    codeFg: Color
): AnnotatedString = buildAnnotatedString {
    val lines = raw.replace("\r\n", "\n").split('\n')
    lines.forEachIndexed { lineIdx, originalLine ->
        val trimmedStart = originalLine.trimStart()
        val line = when {
            trimmedStart.startsWith("- ") -> "• " + trimmedStart.removePrefix("- ")
            trimmedStart.startsWith("* ") && !trimmedStart.startsWith("**") -> "• " + trimmedStart.removePrefix("* ")
            else -> originalLine
        }
        var i = 0
        while (i < line.length) {
            if (line.startsWith("**", i)) {
                val end = line.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(line.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }
            if (line[i] == '`') {
                val end = line.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFamily,
                            background = codeBg,
                            color = codeFg
                        )
                    ) {
                        append(" ${line.substring(i + 1, end)} ")
                    }
                    i = end + 1
                    continue
                }
            }
            append(line[i])
            i++
        }
        if (lineIdx < lines.lastIndex) {
            append('\n')
        }
    }
}
