**日本語** | [English](./README.en.md)

# PrecisionGPS-Android（GPS精度計）

生 GPS（GNSS）と補正済 Fused の測位精度をリアルタイムに比較・記録し、L1/L5 周波数帯・C/N₀・DOP・NMEA・生観測指標まで詳細に診断・出力できる Android アプリです（UI 表示名：**GPS精度計** / **GPS Precision**、日本語・英語対応）。

> **現在バージョン**: `v1.7.1`

## ダウンロード・インストール（APK）

- **最新リリース**: [PrecisionGPS-Android 最新 APK をダウンロード](https://github.com/haijigif/PrecisionGPS-Android/releases/latest)

1. 上記リンクの **Assets** から `PrecisionGPS-Android-v*.apk` を Android 端末でダウンロードします。
2. ダウンロードした APK を開き、必要に応じて「不明なアプリのインストール」を許可してインストールします。
3. 初回起動時に位置情報（バックグラウンド通知を使う場合は通知）の権限を許可すると計測を開始できます。

> ※ Google AI Studio 版や Debug ビルド版とは署名が異なるため、上書きインストールはできません。ログを残したい場合は事前に CSV エクスポートしてから入れ替えてください。

---

## 主な機能

### 1. 計測タブ（リアルタイム監視）
- **測位精度・基本テレメトリ**: 生 GPS / Fused の水平精度（68% 誤差半径）、垂直精度、緯度・経度、標高、速度、方位を表示
- **衛星・信号品質**: 使用衛星数 / 可視衛星数、衛星システム別（GPS / QZSS / GLONASS / Galileo / BeiDou）、周波数帯別（L1 / L5）、平均 / 最大 C/N₀、DOP（HDOP / VDOP / PDOP）
- **GNSS スカイプロット**: 衛星の方位角・仰角および使用状況を視覚表示
- **運用サポート**: 画面の常時点灯切替、ダーク / ライトテーマ切替、**日本語 / 英語の表示言語切替**（設定シートの `システム / 日本語 / English` および Android 13 以降の「アプリの言語」設定に対応）、専門用語の長押し解説ダイアログ

### 2. バックグラウンド継続記録
- Foreground Service（`GpsRecordingService`）により、マップアプリ等の他アプリを表示中も計測・ログ記録を継続できます。

### 3. グラフタブ（推移・詳細診断・分布）
- **精度推移**: 生 GPS 精度と補正済（Fused）精度の **2 系列同時比較**、系列表示切替、目標精度ライン、ピンチ / ボタンによる拡大・縮小、全画面表示、スクラブ確認
- **詳細診断グラフ**:
  - 周波数帯（L1 / L5）＆ 衛星システム別使用数
  - Raw GPS ↔ Fused 位置ズレ距離（時刻同期）
  - 生観測異常（マルチパス / ADR / クロック）
  - NMEA 測位品質（Mode / Quality）
  - 測位鮮度（Raw / Fused Fix Age）
- **精度分布**: 誤差範囲ごとの分布グラフ
- **位置ドリフト**: 座標のばらつきを確認する散布図

### 4. GNSS 詳細診断 ＆ 端末設定ショートカット
- **時刻同期 Raw ↔ Fused 位置ズレ計算**: 移動時の時刻差による見かけのズレを補正
- **NMEA 解析**: GSA / GGA / GST センテンスの解析
- **GNSS 生観測指標**: クロックバイアス / ドリフト不確かさ、ADR 状態・サイクルスリップ / リセット数、擬似距離レート不確かさ、衛星時刻不確かさ
- **端末環境データ**: 充電状態、バッテリー温度、画面 ON/OFF、加速度の揺れ（`accel_std`）
- **設定ショートカット**: 「Google 位置情報の精度」の推定状態表示、同設定画面および「開発者向けオプション」への直接遷移ボタン

### 5. ログ管理 ＆ CSV / ZIP エクスポート
- **セッション管理**: Room データベースに計測セッションと全ポイントを保存。タイトル・メモ編集、CEP50 / R95 などの統計サマリー表示に対応
- **エクスポート形式**:
  - **通常ログ CSV（61 列）**: 精度・座標・高度・速度・衛星・L1/L5・DOP・NMEA・生観測・端末環境・異常フラグ・Google 位置情報の精度状態（`google_location_accuracy_on`）を記録
  - **異常時衛星スナップショット CSV（13 列）**: 異常発生時の衛星別詳細を記録（異常 0 件時は生成されません）
  - **一括 ZIP 出力**: 上記 CSV を 1 つの ZIP ファイルにまとめて出力
- **出力先**: Google ドライブ、端末・クラウドフォルダ（SAF ファイル保存画面）、その他アプリでの共有シート

---

## 動作環境・技術スタック

| 項目 | 内容 |
|---|---|
| 対応 OS | Android 7.0 以上（`minSdk 24` / `targetSdk 36` / `compileSdk 36`） |
| 言語・UI | Kotlin 2.4.21 / Jetpack Compose（Material 3） |
| ローカル保存 | Room 2.7.0 / DataStore Preferences 1.1.7 |
| 位置情報 | Google Play Services Location 21.3.0 / Android Location・GNSS API |
| ビルド | Gradle Wrapper（Java 11） / AGP 9.1.1 |

> ※ L5 受信、GNSS 生観測、NMEA `$GNGST` などの一部詳細診断指標は、利用する Android 端末のハードウェアおよび OS の対応状況によって取得可否が異なります。

---

## ビルド方法

1. リポジトリをクローンします：
   ```bash
   git clone https://github.com/haijigif/PrecisionGPS-Android.git
   cd PrecisionGPS-Android
   ```
2. **Android Studio** でプロジェクトを開き、Gradle Sync 後に実機またはエミュレータへインストールします。
3. コマンドラインからデバッグビルド・ユニットテストを実行する場合：
   ```bash
   ./gradlew assembleDebug
   ./gradlew testDebugUnitTest
   ```

> **リリース署名について**: `release` ビルドでは環境変数 `KEYSTORE_PATH`・`STORE_PASSWORD`・`KEY_PASSWORD` から署名情報を読み込む設定になっています。キーストアやパスワードはリポジトリに含めないでください。

---

## 必要な権限

| 権限 | 用途 |
|---|---|
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | GPS / Fused の測位精度・衛星受信状況の計測 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_LOCATION` | バックグラウンドでの継続的なログ記録 |
| `POST_NOTIFICATIONS` | バックグラウンド記録中の常駐通知表示 |

---

## プライバシーに関する注意

- 計測した位置情報ログは**端末内のデータベースにのみ保存**され、外部サーバーへ自動送信されません。
- エクスポートした CSV / ZIP ファイルには**実際の緯度・経度や移動履歴が含まれます**。SNS・Issue・クラウド等へ共有する際は、個人情報や自宅周辺の座標が含まれていないか十分ご注意ください。

---

## 開発体制について

本プロジェクトは、Google AI Studio / Gemini 等の AI アシスタントを活用して開発されています。

---

## ライセンス

[GNU General Public License v3.0](./LICENSE) のもとで公開されています。
