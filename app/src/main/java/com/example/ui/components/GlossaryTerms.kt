package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

enum class GlossaryTerm(
    val title: String,
    val subtitle: String,
    val description: String,
    val benchmark: String
) {
    HORIZONTAL_ACCURACY(
        title = "水平精度 (68%誤差半径)",
        subtitle = "Horizontal Accuracy",
        description = "測位された位置が実際の位置からどのくらいずれているかの推定値です。約68%の確率で、この半径の円の中に本当の現在地が入ることを意味します。",
        benchmark = "目安: 5m以下＝極めて高精度 / 15m以下＝高精度 / 30m超＝精度低下"
    ),
    VERTICAL_ACCURACY(
        title = "垂直精度",
        subtitle = "Vertical Accuracy",
        description = "標高（高さ方向）の推定誤差です。衛星は地平線より上空にしか配置されないため、一般に水平精度よりも誤差が大きくなりやすい特性があります。",
        benchmark = "目安: 水平精度の約1.5〜2倍程度になりやすい"
    ),
    CN0(
        title = "C/N₀ (搬送波対雑音電力密度比)",
        subtitle = "Carrier-to-Noise Density Ratio (dB-Hz)",
        description = "GNSS衛星から届く電波の強さと周囲ノイズの比率です。数値が高いほど衛星電波をクリアに受信できています。建物内や高層ビル街では大きく低下します。",
        benchmark = "目安: 35以上＝非常に良好 / 28〜35＝良好 / 20〜28＝標準 / 20未満＝微弱"
    ),
    DOP(
        title = "DOP (精度低下率)",
        subtitle = "Dilution of Precision",
        description = "測位に使われている衛星の「空での配置バランス」を示す指標です。衛星が空の広い範囲に分散しているほど値が小さくなり、精度が安定します。衛星が一方向に偏ると値が大きくなります。",
        benchmark = "目安: 1.0以下＝理想 / 1〜2＝優秀 / 2〜5＝良好 / 5超＝衛星配置に偏りあり"
    ),
    HDOP(
        title = "HDOP (水平精度低下率)",
        subtitle = "Horizontal DOP",
        description = "緯度・経度（水平方向）に対する衛星配置の良さです。水平誤差の目安は概ね「HDOP × 衛星の測距誤差」で決まるため、小さいほど水平測位が安定します。",
        benchmark = "目安: 1.0以下＝理想 / 1〜2＝優秀 / 2〜5＝良好 / 5超＝低下"
    ),
    VDOP(
        title = "VDOP (垂直精度低下率)",
        subtitle = "Vertical DOP",
        description = "標高（高さ方向）に対する衛星配置の良さです。地面より下の衛星を受信できないため、通常はHDOPより大きい値になります。",
        benchmark = "目安: 2.0以下＝優秀 / 2〜5＝良好 / 5超＝標高誤差が大きくなりやすい"
    ),
    PDOP(
        title = "PDOP (3次元位置精度低下率)",
        subtitle = "Position DOP",
        description = "水平方向（HDOP）と垂直方向（VDOP）を合わせた3次元空間全体での衛星配置指標です（√(HDOP² + VDOP²)）。",
        benchmark = "目安: 2.0以下＝優秀 / 2〜5＝良好 / 5超＝3D測位精度が低下"
    ),
    SATELLITES(
        title = "使用衛星 / 可視衛星",
        subtitle = "Satellites Used / In View",
        description = "「使用衛星」は現在地の計算に実際に使われている衛星の数、「可視衛星」は端末が電波を捕捉している総数です。3次元測位（緯度・経度・標高）には原則4機以上の使用衛星が必要です。",
        benchmark = "目安: 使用衛星 8機以上あれば屋外で安定しやすい"
    ),
    RAW_GPS_VS_FUSED(
        title = "生GPS vs 複合測位 (Fused)",
        subtitle = "Raw GNSS vs Fused Location Provider",
        description = "「生GPS」はGNSS衛星（GPS・みちびき等）からの電波のみで計算する純粋な測位精度です。「複合測位（Fused）」はWi-Fiアクセスポイントや携帯基地局・センサー情報を混ぜて推定するため、衛星が0機の屋内でも5〜15m程度の精度が出ることがあります。",
        benchmark = "GPS受信機や屋外環境そのものの精度検証には「生GPSのみ」を推奨"
    ),
    CEP50(
        title = "CEP50 (中央値)",
        subtitle = "Circular Error Probable (50%)",
        description = "記録された全サンプルのうち、50%がこの誤差半径以内に収まる値（中央値）です。一時的な大きな跳ね（外れ値）の影響を受けにくく、普段の実力値を把握できます。",
        benchmark = "平均値と大きく離れる場合、一時的なマルチパス反射や遮蔽が起きている可能性あり"
    ),
    R95(
        title = "R95 (95%パーセンタイル)",
        subtitle = "95th Percentile Accuracy",
        description = "記録された全サンプルのうち、95%がこの誤差半径以内に収まる値です。ワーストケースに近い「最大どれくらいズレ得るか」の信頼性評価に使われます。",
        benchmark = "CEP50とR95の差が小さいほど、測位精度が安定している"
    )
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.glossaryLongPress(
    term: GlossaryTerm,
    onShowGlossary: (GlossaryTerm) -> Unit
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    this.combinedClickable(
        onClick = {},
        onLongClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onShowGlossary(term)
        }
    )
}

@Composable
fun GlossaryExplanationDialog(
    term: GlossaryTerm,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.HelpOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = term.title,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = term.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = term.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = term.benchmark,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("glossary_dialog_close")
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
fun LongPressHintRow(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.HelpOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = stringResource(R.string.glossary_long_press_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
