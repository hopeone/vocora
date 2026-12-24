package com.hopeone.memora.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.hopeone.memora.R

private val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_bold, FontWeight.Bold)
)

// Material 기본 크기와 행간을 유지하면서 모든 글꼴 역할에 같은 서체를 적용한다.
val VocoraTypography = Typography().run {
    Typography(
        displayLarge = displayLarge.copy(fontFamily = Pretendard),
        displayMedium = displayMedium.copy(fontFamily = Pretendard),
        displaySmall = displaySmall.copy(fontFamily = Pretendard),
        headlineLarge = headlineLarge.copy(fontFamily = Pretendard),
        headlineMedium = headlineMedium.copy(fontFamily = Pretendard),
        headlineSmall = headlineSmall.copy(fontFamily = Pretendard),
        titleLarge = titleLarge.copy(fontFamily = Pretendard),
        titleMedium = titleMedium.copy(fontFamily = Pretendard),
        titleSmall = titleSmall.copy(fontFamily = Pretendard),
        bodyLarge = bodyLarge.copy(fontFamily = Pretendard),
        bodyMedium = bodyMedium.copy(fontFamily = Pretendard),
        bodySmall = bodySmall.copy(fontFamily = Pretendard),
        labelLarge = labelLarge.copy(fontFamily = Pretendard),
        labelMedium = labelMedium.copy(fontFamily = Pretendard),
        labelSmall = labelSmall.copy(fontFamily = Pretendard)
    )
}
