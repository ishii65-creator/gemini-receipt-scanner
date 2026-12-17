# Gemini レシートスキャナー (`gemini-receipt-scanner`)

カメラとレシートを持つ白いマスコット「Geminiくん」の Android レシート撮影＆Google ドライブ自動送信アプリです。
撮影したレシート画像は端末のパブリック写真フォルダ（DCIM / MediaStore）には一切保存せず、アプリ専用キャッシュ領域（`cacheDir`）のみで処理し、Google ドライブへのアップロード完了と同時に自動削除します。

## 主な機能

1. **ホーム＆統計ダッシュボード**
   - **今日 / 今月 / 先月 / 累計** の登録枚数をローカルタイムスタンプから自動集計して表示
   - 大きく押しやすい **「レシートを撮影して送信」** ボタンと、既存写真を取り込める **「ギャラリーから選択」** ボタン
   - 直近の送信履歴リスト（ファイル名・送信日時・ファイルサイズ・ステータス）と、失敗時のワンタップ再送信／まとめて再送信

2. **CameraX 撮影・圧縮・自動アップロード＆端末データ自動削除**
   - CameraX によるレシート撮影（フラッシュ切替 `AUTO / ON / OFF`、レシート枠ガイド、撮影後プレビューでの「撮り直し / Googleドライブへ送信」確認）
   - 撮影データおよびギャラリー選択画像のコピーは `cacheDir` 専用ディレクトリにのみ一時保存（DCIM / MediaStore 非保存）
   - 長辺最大 `1600px`・JPEG 品質 `80%`（EXIF 回転補正付き）へ軽量圧縮して Base64 化し、OkHttp（`followRedirects(true)` / `followSslRedirects(true)`）で GAS Web アプリへ HTTP POST
   - `{"status": "success"}` を受信した瞬間に `cacheDir` の一時ファイルを確実に削除（`file.delete()`）し、統計カウンターを `+1` 更新
   - 通信エラー時は削除せずに再送信キュー（`PENDING_RETRY`）へ保持し、ワンタップで再送信可能

3. **暗号化設定 (`EncryptedSharedPreferences`)**
   - Google Drive 連携 GAS Webアプリ URL
   - 保存先 Google ドライブ フォルダID（任意指定）
   - ファイル名プレフィックス（デフォルト: `receipt_` → `receipt_yyyyMMdd_HHmmss.jpg`）

4. **Adaptive Icon**
   - ゴールデンイエロー〜アンバーのグラデーション背景に、カメラとレシートを持つ白い星アンテナ付き「Geminiくん」をセーフゾーン内（62%）に収めた `mipmap-anydpi-v26` + 全5解像度アイコン

## GAS Webアプリ (`doPost`) 連携仕様

アプリは以下の JSON を `application/json` で HTTP POST します：

```json
{
  "fileName": "receipt_20261217_123045.jpg",
  "mimeType": "image/jpeg",
  "imageBase64": "/9j/4AAQSkZJRgABAQAAAQ...",
  "folderId": "任意指定のGoogleドライブフォルダID（未入力時は空文字）"
}
```

GAS 側サンプル実装：

```javascript
function doPost(e) {
  try {
    const payload = JSON.parse(e.postData.contents);
    const bytes = Utilities.base64Decode(payload.imageBase64);
    const blob = Utilities.newBlob(bytes, payload.mimeType || 'image/jpeg', payload.fileName);

    const folder = payload.folderId
      ? DriveApp.getFolderById(payload.folderId)
      : DriveApp.getRootFolder();
    const file = folder.createFile(blob);

    return ContentService
      .createTextOutput(JSON.stringify({ status: 'success', fileId: file.getId(), fileName: file.getName() }))
      .setMimeType(ContentService.MimeType.JSON);
  } catch (err) {
    return ContentService
      .createTextOutput(JSON.stringify({ status: 'error', message: String(err) }))
      .setMimeType(ContentService.MimeType.JSON);
  }
}
```

## ビルド方法

```bash
./gradlew assembleDebug
```
