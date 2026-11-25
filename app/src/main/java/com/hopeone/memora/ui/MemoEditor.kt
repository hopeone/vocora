package com.hopeone.memora.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 직접 입력한 내용과 음성인식 결과를 저장 전에 확인하고 수정할 수 있다. */
@Composable
fun MemoEditor(
    content: String,
    editing: Boolean,
    writing: Boolean,
    error: String?,
    onChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing) "메모 수정" else "새 메모") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = content,
                    onValueChange = onChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("메모 내용") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !writing
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(onClick = onSave, enabled = content.isNotBlank() && !writing) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !writing) { Text("취소") } }
    )
}
