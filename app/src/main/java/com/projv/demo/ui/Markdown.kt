package com.projv.demo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 行内 `**粗体**` 和 反引号代码 -> AnnotatedString。 */
fun inlineMarkdown(line: String, base: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < line.length) {
        if (line.startsWith("**", i)) {
            val end = line.indexOf("**", i + 2)
            if (end < 0) {
                withStyle(SpanStyle(color = base)) { append(line.substring(i)) }
                i = line.length
            } else {
                withStyle(SpanStyle(color = ProjvPalette.mdH1, fontWeight = FontWeight.Bold)) {
                    append(line.substring(i + 2, end))
                }
                i = end + 2
            }
        } else if (line[i] == '`') {
            val end = line.indexOf('`', i + 1)
            if (end < 0) {
                append(line.substring(i)); i = line.length
            } else {
                withStyle(
                    SpanStyle(
                        color = ProjvPalette.cyan, fontFamily = FontFamily.Monospace,
                        background = ProjvPalette.toolBg
                    )
                ) { append(line.substring(i + 1, end)) }
                i = end + 1
            }
        } else {
            withStyle(SpanStyle(color = base)) { append(line[i]) }
            i += 1
        }
    }
}

/** 够用的 Markdown 阅读器：标题、列表、引用、行内粗体/代码。简报、记忆、报告都用它。 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    base: Color = ProjvPalette.text,
) {
    Column(modifier) {
        var first = true
        for (raw in text.split('\n')) {
            val line = raw.trimEnd()
            if (!first) Spacer(Modifier.height(4.dp))
            first = false
            when {
                line.startsWith("### ") ->
                    Text(line.drop(4), color = ProjvPalette.mdH3, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                line.startsWith("## ") ->
                    Text(line.drop(3), color = ProjvPalette.mdH2, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                line.startsWith("# ") ->
                    Text(line.drop(2), color = ProjvPalette.mdH1, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                line.startsWith("- ") || line.startsWith("* ") -> Row {
                    Text("•", color = ProjvPalette.accent, modifier = Modifier.width(14.dp))
                    Text(inlineMarkdown(line.drop(2), base), fontSize = 15.sp, lineHeight = 22.sp)
                }
                line.startsWith("> ") -> Row {
                    Text("▎", color = ProjvPalette.purple)
                    Spacer(Modifier.width(6.dp))
                    Text(inlineMarkdown(line.drop(2), ProjvPalette.mdH3), fontSize = 15.sp, lineHeight = 22.sp)
                }
                line.isBlank() -> Spacer(Modifier.height(6.dp))
                else -> Text(inlineMarkdown(line, base), fontSize = 15.sp, lineHeight = 22.sp)
            }
        }
    }
}
