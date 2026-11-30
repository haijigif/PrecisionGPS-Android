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
    ),
    FREQUENCY_BAND_L1_L5(
        title = "周波数帯 (L1 / L5) & 衛星システム別",
        subtitle = "Dual-Frequency GNSS & Constellations",
        description = "L1帯（約1575MHz）は従来から使われる基本周波数、L5帯（約1176MHz）はマルチパス（ビル反射）に強く高精度な新周波数です。みちびき（QZSS）やL5衛星が測位計算から外れると、急に精度が悪化することがあります。",
        benchmark = "目安: L5対応端末なら屋外でL5衛星が複数機ロック。単周波端末ではL5は0または未対応（--）になります"
    ),
    NMEA_FIX_QUALITY(
        title = "NMEA 測位品質 (Fix Quality / Mode)",
        subtitle = "GGA Fix Quality & GSA Fix Mode",
        description = "GPS受信機が出力するNMEA文から取得する測位ステータスです。Fix Qualityは「0:無効 / 1:単独測位 / 2:DGPS・SBAS補正あり」などを表し、Fix Modeは「2: 2D（平面のみ） / 3: 3D（標高含む）」を表します。",
        benchmark = "目安: 通常屋外は「単独(1) または SBAS(2)」かつ「3D(3)」。2Dに落ちると誤差が増えやすくなります"
    ),
    MULTIPATH(
        title = "マルチパス検知数 (反射波)",
        subtitle = "Multipath Indicator Detected",
        description = "衛星からの電波がビル壁面や地面に反射して遅れて届いている（マルチパス）とチップが判定した衛星の数です。反射波が混ざると、見かけの距離が伸びて位置が大きく飛ぶ原因になります。",
        benchmark = "目安: 0が理想。検知数が増えるタイミングはビル陰や高架下での精度低下と強く連動します"
    ),
    ADR_CARRIER_PHASE(
        title = "キャリア位相ロック数 (ADR Valid)",
        subtitle = "Accumulated Delta Range State Valid",
        description = "衛星電波の搬送波（キャリア位相）を途切れず連続追跡できている衛星の数です。位相ロックが多いほど速度推定や平滑化が安定し、高精度な測位を維持しやすくなります。",
        benchmark = "目安: 多いほど電波環境が良好。0が続く場合は受信不安定または端末側の省電力制限（Duty Cycling）の可能性があります"
    ),
    HW_CLOCK_DISCONTINUITY(
        title = "クロック不連続回数",
        subtitle = "Hardware Clock Discontinuity Count",
        description = "GNSSチップ内部の基準時計がリセット・不連続になった累積回数です。Androidの省電力機能（デューティサイクル）で受信が一時停止・再開されたときや、チップ再起動時にカウントが増えます。",
        benchmark = "目安: 計測中に増え続ける場合、省電力による間欠動作で位相追跡が途切れている可能性があります"
    ),
    RAW_FUSED_DIFF(
        title = "Raw GPS vs Fused 位置ズレ距離（時刻補正対応）",
        subtitle = "Time-Aligned Raw GNSS to Fused Divergence",
        description = "衛星のみで計算した「生GPS座標」とGoogleマップ等が使う「複合測位（Fused）座標」の距離（メートル）です。走行中は両者の測位時刻ズレによる見かけの移動距離が混ざるため、時刻差（raw_fused_time_diff_ms）とFused履歴補間による時刻補正ズレ（raw_fused_diff_time_aligned_m）も併せて算出します。",
        benchmark = "目安: 時刻補正ズレが5m以下＝一致良好 / 15m超＝Fused側がWi-Fi情報等に引っ張られてズレている可能性が高い"
    ),
    FIX_AGE(
        title = "測位鮮度 (Fix Age / GnssStatus経過)",
        subtitle = "Location & GnssStatus Freshness (ms)",
        description = "位置データや衛星リスト（GnssStatus）が受信・測位されてから記録時点までの経過時間（ミリ秒）です。衛星数が0に落ちたとき、GnssStatus経過が短い場合はチップ側の0返却、長い場合はコールバック取りこぼしと切り分けられます。",
        benchmark = "目安: 1000ms未満＝新鮮な新規測位 / 2500ms以上＝古いキャッシュ座標の使い回しや更新遅延の可能性あり"
    ),
    CLOCK_RAW_QUALITY(
        title = "クロック不確かさ・ADR異常・低仰角衛星",
        subtitle = "Clock Bias/Drift Unc, ADR Cycle Slip/Reset, Low-Elev SVs",
        description = "GNSSチップ内部時計の誤差推定（Clock Bias/Drift Uncertainty）、搬送波位相が飛んだ回数（ADR Cycle Slip / Reset）、擬似距離変化率誤差・衛星時刻誤差、さらにマルチパスを受けやすい仰角15°未満の低仰角衛星の使用数を監視します。高度急降下や精度暴走の直接的な手がかりになります。",
        benchmark = "目安: 高度暴走や精度悪化の直前にClock Bias誤差やADRスリップ/リセットが急増していないか確認します"
    ),
    NMEA_GST(
        title = "NMEA 誤差推定 (\$GNGST / \$GPGST)",
        subtitle = "GNSS Pseudorange Error Statistics",
        description = "GNSS受信機が出力するNMEAのGST文から取得する、擬似距離残差RMSおよび緯度・経度・高度方向の標準偏差（メートル）です。チップ内部が計算した誤差推定値を直接確認できます（端末により未出力の場合あり）。",
        benchmark = "目安: 高度方向誤差（gst_alt_err_m）が急増するタイミングは標高異常の兆候になります"
    ),
    DEVICE_ENV_ANOMALY(
        title = "端末環境 & 異常自動検知フラグ",
        subtitle = "Charging, Battery Temp, Vibration & Anomaly Flag",
        description = "車載充電ノイズ（充電状態）、端末発熱（バッテリー温度）、画面点灯状態、直近2秒間の振動（加速度標準偏差）を記録します。さらに「水平精度20m超」「前回比±30m以上の高度急変」「NMEA無効（Quality=0）」のいずれかを検知すると異常フラグを立て、最大2秒に1回、全衛星の詳細スナップショットを別CSV用に保存します。",
        benchmark = "異常時・全衛星CSVは「CSV出力」シートから切り替えてGoogleドライブ等へ出力できます"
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
