package com.simplepdf.editor.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditBottomSheet(
    activeEdit: ActiveLineEdit,
    onDismiss: () -> Unit,
    onApply: (newText: String, fontSizePt: Float, textColorArgb: Int, isDeleted: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxFontSizePt = remember(activeEdit) {
        maxOf(48f, ceil(maxOf(activeEdit.initialFontSizePt, activeEdit.line.fontSizePt)).coerceAtMost(96f))
    }
    var text by remember(activeEdit) { mutableStateOf(if (activeEdit.isCurrentlyDeleted) "" else activeEdit.initialText) }
    var fontSizePt by remember(activeEdit) { mutableFloatStateOf(activeEdit.initialFontSizePt.coerceIn(6f, maxFontSizePt)) }
    var selectedColor by remember(activeEdit) { mutableIntStateOf(activeEdit.initialTextColorArgb) }

    val colorPresets = remember(activeEdit.line.estimatedTextColorArgb) {
        listOf(
            activeEdit.line.estimatedTextColorArgb,
            0xFF111111.toInt(),
            0xFF4B5563.toInt(),
            0xFF1D4ED8.toInt(),
            0xFFDC2626.toInt(),
            0xFF047857.toInt()
        ).distinct()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "한 줄 텍스트 수정",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = {
                        text = activeEdit.line.text
                        fontSizePt = activeEdit.line.fontSizePt.coerceIn(6f, maxFontSizePt)
                        selectedColor = activeEdit.line.estimatedTextColorArgb
                    }
                ) {
                    Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("원본 복원")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = text,
                onValueChange = { text = it.replace("\n", " ") },
                label = { Text("본문 내용") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Font size fine-tuning
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "글자 크기 (${fontSizePt.roundToInt()}pt)",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { fontSizePt = (fontSizePt - 1f).coerceAtLeast(6f) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "글자 작게")
                }
                IconButton(
                    onClick = { fontSizePt = (fontSizePt + 1f).coerceAtMost(maxFontSizePt) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "글자 크게")
                }
            }
            Slider(
                value = fontSizePt,
                onValueChange = { fontSizePt = it },
                valueRange = 6f..maxFontSizePt
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Color palette
            Text(
                text = "글자 색상",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (argb in colorPresets) {
                    val isSelected = selectedColor == argb
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.LightGray,
                                shape = CircleShape
                            )
                            .clickable { selectedColor = argb }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onApply("", fontSizePt, selectedColor, true) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("줄 삭제")
                }
                Button(
                    onClick = {
                        if (text.isBlank()) {
                            onApply("", fontSizePt, selectedColor, true)
                        } else {
                            onApply(text, fontSizePt, selectedColor, false)
                        }
                    },
                    modifier = Modifier.weight(1.3f)
                ) {
                    Text("적용")
                }
            }
        }
    }
}
