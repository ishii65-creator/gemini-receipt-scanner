# Gemini レシートスキャナー (`gemini-receipt-scanner`)

カメラとレシートを持つ白いマスコット「Geminiくん」の Android レシート撮影＆GAS（Googleドライブ保存・Gemini AI 読み取り・Notion 自動登録）連携アプリです。
撮影したレシート画像は端末のパブリック写真フォルダ（DCIM / MediaStore）には一切保存せず、アプリ専用キャッシュ領域（`cacheDir`）のみで処理し、GAS 側で処理が完了して `status == "success"` が返却された瞬間に端末から自動削除します。

## 主な機能

1. **ホーム画面＆送信履歴カード**
   - 画面中央にアニメーション GIF（`assets/gemini_receipt.gif`・Coil `coil-gif` によるループ再生＆静止画フォールバック対応）と大きく押しやすい **「レシートを撮影」** ボタン、最大20枚までまとめて選べる **「ギャラリーから選択（複数可）」** ボタン（`PickMultipleVisualMedia`）を配置
   - 複数選択時はすべて `cacheDir` へ順次コピー＆圧縮（長辺最大1600px・JPEG品質80%）してキュー登録し、GAS 混雑・503エラー対策として **1枚ずつ順番（直列）** に送信。「アップロード中... (2 / 5 枚)」のリアルタイム進捗を表示
   - 今日 / 今月 / 先月 / 累計 の送信枚数カウンター
   - 直近の送信履歴リストに、GAS から返却された `parsed`（**店名 `title` / 合計金額 `total` / カテゴリ `category` / 要約 `summary`**）・送信日時・ステータス（送信待機中 / 送信中 / 送信完了 / 再送信待機）をカード表示
   - 通信エラー時は該当画像のみ一時キャッシュに残して「再送信待機」とし、残りのアップロードを継続。ワンタップで個別再送信／まとめて一括再送信が可能

2. **CameraX 撮影・圧縮・GAS送信・端末内自動削除**
   - CameraX によるレシート撮影（シャッターボタン、フラッシュ切替 `AUTO / ON / OFF`、レシート枠ガイド、撮影後プレビューでの「送信 / 撮り直し」確認）
   - 撮影画像は端末ギャラリー（DCIM / MediaStore）に保存せず、`cacheDir` 専用ディレクトリにのみ一時保存
   - 長辺最大 `1600px`・JPEG 品質 `80%`（EXIF 回転補正付き）へ圧縮して Base64 化し、OkHttp（`followRedirects(true)` / `followSslRedirects(true)`）で GAS Web アプリへ HTTP POST
   - GAS 側で Google ドライブ保存＋Gemini AI レシート読取＋Notion『いろいろノート』への「レシート」タグ付き自動登録が完了し `{"status": "success"}` を受信した瞬間に `cacheDir` 内の一時画像ファイルを確実に削除（`file.delete()`）

3. **かんたんホーム画面ウィジェット（Jetpack Glance）**
   - `androidx.glance:glance-appwidget` による 1×1（コンパクト）／ 2×1（スリム）対応ウィジェット
   - ジェミニくんのミニアイコンと「レシート撮影」クイック起動アクション（タップでアプリ内のカメラ撮影画面が直接開く）
   - 2×1 サイズでは「今日 ◯枚」の簡易カウントもリアルタイム表示

4. **履歴・集計タブ（Google スプレッドシート「家計簿データ」連携）**
   - スプレッドシートの `家計簿データ` シート（`登録ID / レシートID / 購入日 / 店名 / 品目名 / 金額 / タグ / モード / メモ / 登録日時`）を GAS Webアプリ URL 経由で取得・同期（最終同期日時表示＆手動更新）
   - 月切り替え（前月 / 次月 / 全期間表示）、合計支出・品目数・レシート数の自動集計
   - **レシートまとめ表示**（レシートID単位でグループ化）と **明細一覧表示**（1品目1行）の2モード切替
   - 店名・品目名・メモのキーワード検索と、タグ別絞り込みチップ（「すべて」＋データ内タグ）
   - 各明細のタップ編集（購入日・店名・品目名・金額・タグ・メモ）・削除、および現金支出など向けの **「＋ 手動で1件追加」** に対応（変更は即座にスプレッドシートへ反映）
   - 連携用 GAS コードは [`gas/kakeibo_ledger_webapp.gs`](gas/kakeibo_ledger_webapp.gs) に配置（既存の日次 Notion 転記スクリプトと競合しないプレフィックス設計）

5. **暗号化設定 (`EncryptedSharedPreferences`) ＆ JSON バックアップ／復元（SAF）**
   - レシート送信用 GAS Webアプリ URL
   - スプレッドシート連携用 GAS Webアプリ URL
   - 保存先 Google ドライブ フォルダID（任意指定・空欄時は GAS 側のデフォルトフォルダを使用）
   - ファイル名プレフィックス（デフォルト: `receipt_` → `receipt_yyyyMMdd_HHmmss.jpg`）
   - **JSON エクスポート／インポート**: 設定・登録カウンター（今日／今月／先月／累計のタイムスタンプ）・送信履歴一式を 1 つの JSON ファイルへ保存（`CreateDocument`）および復元（`OpenDocument`・破損ファイル検証＆確認ダイアログ付き）

6. **Adaptive Icon**
   - ゴールデンイエロー〜アンバー背景に、カメラとレシートを持つ白い星アンテナ付きマスコット「Geminiくん」をセーフゾーン内に収めた `mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml` および全解像度リソース一式

## GAS Webアプリ (`doPost`) 連携仕様

### リクエスト（HTTP POST `application/json`）

```json
{
  "fileName": "receipt_20261217_123045.jpg",
  "mimeType": "image/jpeg",
  "imageBase64": "/9j/4AAQSkZJRgABAQAAAQ...",
  "folderId": "任意指定のGoogleドライブフォルダID（未入力時は空文字）"
}
```

### レスポンス（JSON）

```json
{
  "status": "success",
  "fileId": "1abcDEF...",
  "parsed": {
    "title": "セブン-イレブン 渋谷店",
    "total": 1280,
    "category": "食費",
    "summary": "おにぎり2個、緑茶、サンドイッチを購入"
  }
}
```

## ビルド方法

```bash
./gradlew assembleDebug
```
