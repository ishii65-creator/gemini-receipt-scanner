/**
 * Gemini レシートスキャナー — Googleスプレッドシート「家計簿データ」連携 Webアプリ (GAS)
 *
 * 【配置・デプロイ方法】
 * 1. 「家計簿データ」シートがある Google スプレッドシートを開き、
 *    「拡張機能」→「Apps Script」を開きます。
 * 2. 左メニュー「ファイル ＋」→「スクリプト」で新しいファイル（例: kakeibo_ledger_webapp.gs）を追加し、
 *    このファイルの内容をそのまま貼り付けます。
 *    ※ 既存の「日次 Notion 転記スクリプト」の関数名・変数名と衝突しないよう、
 *       補助関数・定数にはすべて kakeiboWebApp_ / KAKEIBO_WEBAPP_ プレフィックスを付けています。
 *       （既存スクリプトに doGet / doPost が無い場合はそのまま共存できます。
 *        既に別の doPost がある場合は、別プロジェクトとして作成し KAKEIBO_WEBAPP_SPREADSHEET_ID を指定してください）
 * 3. 右上「デプロイ」→「新しいデプロイ」→ 種類「ウェブアプリ」を選択:
 *    - 次のユーザーとして実行: 自分
 *    - アクセスできるユーザー: 全員
 * 4. 発行された Webアプリ URL（https://script.google.com/macros/s/.../exec）を
 *    アプリの設定画面「スプレッドシート連携用 GAS Webアプリ URL」へ入力して保存します。
 *
 * 【対象シート・列構成】
 * シート名: 家計簿データ
 * 列: 登録ID / レシートID / 購入日 / 店名 / 品目名 / 金額 / タグ / モード / メモ / 登録日時
 */

const KAKEIBO_WEBAPP_SHEET_NAME = '家計簿データ';
// コンテナバインド型（スプレッドシートの拡張機能から開いたGAS）の場合は空文字のままでOKです。
// スタンドアロンGASとして動かす場合のみ、対象スプレッドシートのIDを設定してください。
const KAKEIBO_WEBAPP_SPREADSHEET_ID = '';
const KAKEIBO_WEBAPP_TIMEZONE = 'Asia/Tokyo';
const KAKEIBO_WEBAPP_HEADERS = [
  '登録ID',
  'レシートID',
  '購入日',
  '店名',
  '品目名',
  '金額',
  'タグ',
  'モード',
  'メモ',
  '登録日時'
];

/**
 * 一覧取得 (GET)
 */
function doGet(e) {
  try {
    const entries = kakeiboWebApp_listEntries_();
    return kakeiboWebApp_jsonResponse_({
      status: 'success',
      sheetName: KAKEIBO_WEBAPP_SHEET_NAME,
      syncedAt: Utilities.formatDate(new Date(), KAKEIBO_WEBAPP_TIMEZONE, 'yyyy-MM-dd HH:mm:ss'),
      count: entries.length,
      entries: entries
    });
  } catch (err) {
    return kakeiboWebApp_jsonResponse_({
      status: 'error',
      message: String(err && err.message ? err.message : err)
    });
  }
}

/**
 * 読み書き操作 (POST JSON)
 * action: "list" | "add" | "update" | "delete"
 */
function doPost(e) {
  const lock = LockService.getScriptLock();
  try {
    const rawBody = e && e.postData && e.postData.contents ? e.postData.contents : '{}';
    const payload = JSON.parse(rawBody);
    const action = String(payload.action || 'list').trim().toLowerCase();

    if (action === 'list') {
      const entries = kakeiboWebApp_listEntries_();
      return kakeiboWebApp_jsonResponse_({
        status: 'success',
        sheetName: KAKEIBO_WEBAPP_SHEET_NAME,
        count: entries.length,
        entries: entries
      });
    }

    if (!lock.tryLock(15000)) {
      return kakeiboWebApp_jsonResponse_({
        status: 'error',
        message: '他の更新処理が実行中です。数秒後にもう一度お試しください。'
      });
    }

    if (action === 'add') {
      const added = kakeiboWebApp_addEntry_(payload);
      return kakeiboWebApp_jsonResponse_({
        status: 'success',
        message: '家計簿データへ1件追加しました',
        entry: added
      });
    }

    if (action === 'update') {
      const updated = kakeiboWebApp_updateEntry_(payload);
      return kakeiboWebApp_jsonResponse_({
        status: 'success',
        message: '家計簿データを更新しました',
        entry: updated
      });
    }

    if (action === 'delete') {
      const deletedId = kakeiboWebApp_deleteEntry_(payload);
      return kakeiboWebApp_jsonResponse_({
        status: 'success',
        message: '家計簿データを削除しました',
        deletedEntryId: deletedId
      });
    }

    return kakeiboWebApp_jsonResponse_({
      status: 'error',
      message: '未対応の action です: ' + action
    });
  } catch (err) {
    return kakeiboWebApp_jsonResponse_({
      status: 'error',
      message: String(err && err.message ? err.message : err)
    });
  } finally {
    try {
      lock.releaseLock();
    } catch (_) {
      // ignore if lock was not acquired
    }
  }
}

function kakeiboWebApp_getSheet_() {
  const ss = KAKEIBO_WEBAPP_SPREADSHEET_ID
    ? SpreadsheetApp.openById(KAKEIBO_WEBAPP_SPREADSHEET_ID)
    : SpreadsheetApp.getActiveSpreadsheet();
  if (!ss) {
    throw new Error('対象のスプレッドシートが見つかりません。KAKEIBO_WEBAPP_SPREADSHEET_ID を確認してください。');
  }

  let sheet = ss.getSheetByName(KAKEIBO_WEBAPP_SHEET_NAME);
  if (!sheet) {
    sheet = ss.insertSheet(KAKEIBO_WEBAPP_SHEET_NAME);
    sheet.appendRow(KAKEIBO_WEBAPP_HEADERS);
  } else if (sheet.getLastRow() === 0) {
    sheet.appendRow(KAKEIBO_WEBAPP_HEADERS);
  }
  return sheet;
}

function kakeiboWebApp_resolveColumnMap_(headerRow) {
  const map = {};
  KAKEIBO_WEBAPP_HEADERS.forEach(function (name, idx) {
    map[name] = idx;
  });
  if (Array.isArray(headerRow)) {
    headerRow.forEach(function (cell, idx) {
      const label = String(cell || '').trim();
      if (label && Object.prototype.hasOwnProperty.call(map, label)) {
        map[label] = idx;
      }
    });
  }
  return map;
}

function kakeiboWebApp_listEntries_() {
  const sheet = kakeiboWebApp_getSheet_();
  const lastRow = sheet.getLastRow();
  const lastCol = Math.max(sheet.getLastColumn(), KAKEIBO_WEBAPP_HEADERS.length);
  if (lastRow <= 1) return [];

  const values = sheet.getRange(1, 1, lastRow, lastCol).getValues();
  const col = kakeiboWebApp_resolveColumnMap_(values[0]);
  const entries = [];

  for (let i = 1; i < values.length; i++) {
    const row = values[i];
    const entryId = kakeiboWebApp_str_(row[col['登録ID']]);
    const storeName = kakeiboWebApp_str_(row[col['店名']]);
    const itemName = kakeiboWebApp_str_(row[col['品目名']]);
    const amount = kakeiboWebApp_amount_(row[col['金額']]);

    if (!entryId && !storeName && !itemName && amount === 0) {
      continue;
    }

    entries.push({
      entryId: entryId,
      receiptId: kakeiboWebApp_str_(row[col['レシートID']]),
      purchaseDate: kakeiboWebApp_formatDate_(row[col['購入日']]),
      storeName: storeName,
      itemName: itemName,
      amount: amount,
      tag: kakeiboWebApp_str_(row[col['タグ']]),
      mode: kakeiboWebApp_str_(row[col['モード']]),
      memo: kakeiboWebApp_str_(row[col['メモ']]),
      registeredAt: kakeiboWebApp_formatDateTime_(row[col['登録日時']])
    });
  }
  return entries;
}

function kakeiboWebApp_addEntry_(payload) {
  const sheet = kakeiboWebApp_getSheet_();
  const lastCol = Math.max(sheet.getLastColumn(), KAKEIBO_WEBAPP_HEADERS.length);
  const headerRow = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  const col = kakeiboWebApp_resolveColumnMap_(headerRow);

  const now = new Date();
  const stamp = Utilities.formatDate(now, KAKEIBO_WEBAPP_TIMEZONE, 'yyyyMMddHHmmss');
  const suffix = Math.floor(1000 + Math.random() * 9000);
  const entryId = kakeiboWebApp_str_(payload.entryId) || ('M_' + stamp + '_' + suffix);
  const receiptId = kakeiboWebApp_str_(payload.receiptId) || ('MR_' + stamp + '_' + suffix);
  const purchaseDate = kakeiboWebApp_normalizeDateInput_(payload.purchaseDate)
    || Utilities.formatDate(now, KAKEIBO_WEBAPP_TIMEZONE, 'yyyy-MM-dd');
  const storeName = kakeiboWebApp_str_(payload.storeName);
  const itemName = kakeiboWebApp_str_(payload.itemName);
  const amount = kakeiboWebApp_amount_(payload.amount);
  const tag = kakeiboWebApp_str_(payload.tag);
  const mode = kakeiboWebApp_str_(payload.mode) || '手動入力';
  const memo = kakeiboWebApp_str_(payload.memo);
  const registeredAt = Utilities.formatDate(now, KAKEIBO_WEBAPP_TIMEZONE, 'yyyy-MM-dd HH:mm:ss');

  if (!itemName) {
    throw new Error('品目名は必須です');
  }

  const rowValues = new Array(lastCol).fill('');
  rowValues[col['登録ID']] = entryId;
  rowValues[col['レシートID']] = receiptId;
  rowValues[col['購入日']] = purchaseDate;
  rowValues[col['店名']] = storeName;
  rowValues[col['品目名']] = itemName;
  rowValues[col['金額']] = amount;
  rowValues[col['タグ']] = tag;
  rowValues[col['モード']] = mode;
  rowValues[col['メモ']] = memo;
  rowValues[col['登録日時']] = registeredAt;

  sheet.appendRow(rowValues);

  return {
    entryId: entryId,
    receiptId: receiptId,
    purchaseDate: purchaseDate,
    storeName: storeName,
    itemName: itemName,
    amount: amount,
    tag: tag,
    mode: mode,
    memo: memo,
    registeredAt: registeredAt
  };
}

function kakeiboWebApp_updateEntry_(payload) {
  const targetId = kakeiboWebApp_str_(payload.entryId);
  if (!targetId) {
    throw new Error('更新対象の登録IDが指定されていません');
  }

  const sheet = kakeiboWebApp_getSheet_();
  const lastRow = sheet.getLastRow();
  const lastCol = Math.max(sheet.getLastColumn(), KAKEIBO_WEBAPP_HEADERS.length);
  if (lastRow <= 1) {
    throw new Error('対象の登録IDが見つかりません: ' + targetId);
  }

  const values = sheet.getRange(1, 1, lastRow, lastCol).getValues();
  const col = kakeiboWebApp_resolveColumnMap_(values[0]);

  for (let i = 1; i < values.length; i++) {
    if (kakeiboWebApp_str_(values[i][col['登録ID']]) === targetId) {
      const existing = values[i];
      const receiptId = kakeiboWebApp_str_(payload.receiptId) || kakeiboWebApp_str_(existing[col['レシートID']]);
      const purchaseDate = kakeiboWebApp_normalizeDateInput_(payload.purchaseDate)
        || kakeiboWebApp_formatDate_(existing[col['購入日']]);
      const storeName = payload.storeName !== undefined
        ? kakeiboWebApp_str_(payload.storeName)
        : kakeiboWebApp_str_(existing[col['店名']]);
      const itemName = payload.itemName !== undefined
        ? kakeiboWebApp_str_(payload.itemName)
        : kakeiboWebApp_str_(existing[col['品目名']]);
      const amount = payload.amount !== undefined
        ? kakeiboWebApp_amount_(payload.amount)
        : kakeiboWebApp_amount_(existing[col['金額']]);
      const tag = payload.tag !== undefined
        ? kakeiboWebApp_str_(payload.tag)
        : kakeiboWebApp_str_(existing[col['タグ']]);
      const mode = kakeiboWebApp_str_(payload.mode) || kakeiboWebApp_str_(existing[col['モード']]);
      const memo = payload.memo !== undefined
        ? kakeiboWebApp_str_(payload.memo)
        : kakeiboWebApp_str_(existing[col['メモ']]);
      const registeredAt = kakeiboWebApp_formatDateTime_(existing[col['登録日時']]);

      if (!itemName) {
        throw new Error('品目名は必須です');
      }

      const updatedRow = existing.slice();
      updatedRow[col['登録ID']] = targetId;
      updatedRow[col['レシートID']] = receiptId;
      updatedRow[col['購入日']] = purchaseDate;
      updatedRow[col['店名']] = storeName;
      updatedRow[col['品目名']] = itemName;
      updatedRow[col['金額']] = amount;
      updatedRow[col['タグ']] = tag;
      updatedRow[col['モード']] = mode;
      updatedRow[col['メモ']] = memo;
      updatedRow[col['登録日時']] = registeredAt;

      sheet.getRange(i + 1, 1, 1, lastCol).setValues([updatedRow]);

      return {
        entryId: targetId,
        receiptId: receiptId,
        purchaseDate: purchaseDate,
        storeName: storeName,
        itemName: itemName,
        amount: amount,
        tag: tag,
        mode: mode,
        memo: memo,
        registeredAt: registeredAt
      };
    }
  }

  throw new Error('指定された登録IDが見つかりませんでした: ' + targetId);
}

function kakeiboWebApp_deleteEntry_(payload) {
  const targetId = kakeiboWebApp_str_(payload.entryId);
  if (!targetId) {
    throw new Error('削除対象の登録IDが指定されていません');
  }

  const sheet = kakeiboWebApp_getSheet_();
  const lastRow = sheet.getLastRow();
  const lastCol = Math.max(sheet.getLastColumn(), KAKEIBO_WEBAPP_HEADERS.length);
  if (lastRow <= 1) {
    throw new Error('対象の登録IDが見つかりません: ' + targetId);
  }

  const values = sheet.getRange(1, 1, lastRow, lastCol).getValues();
  const col = kakeiboWebApp_resolveColumnMap_(values[0]);

  for (let i = 1; i < values.length; i++) {
    if (kakeiboWebApp_str_(values[i][col['登録ID']]) === targetId) {
      sheet.deleteRow(i + 1);
      return targetId;
    }
  }

  throw new Error('指定された登録IDが見つかりませんでした: ' + targetId);
}

function kakeiboWebApp_str_(val) {
  if (val === null || val === undefined) return '';
  return String(val).trim();
}

function kakeiboWebApp_amount_(val) {
  if (typeof val === 'number' && !isNaN(val)) {
    return Math.round(val);
  }
  const cleaned = kakeiboWebApp_str_(val).replace(/[¥￥円,\s]/g, '');
  const n = Number(cleaned);
  return isNaN(n) ? 0 : Math.round(n);
}

function kakeiboWebApp_formatDate_(val) {
  if (val instanceof Date && !isNaN(val.getTime())) {
    return Utilities.formatDate(val, KAKEIBO_WEBAPP_TIMEZONE, 'yyyy-MM-dd');
  }
  return kakeiboWebApp_normalizeDateInput_(val);
}

function kakeiboWebApp_normalizeDateInput_(val) {
  const raw = kakeiboWebApp_str_(val);
  if (!raw) return '';
  const m = raw.match(/(\d{4})[-/](\d{1,2})[-/](\d{1,2})/);
  if (!m) return raw;
  const mm = ('0' + m[2]).slice(-2);
  const dd = ('0' + m[3]).slice(-2);
  return m[1] + '-' + mm + '-' + dd;
}

function kakeiboWebApp_formatDateTime_(val) {
  if (val instanceof Date && !isNaN(val.getTime())) {
    return Utilities.formatDate(val, KAKEIBO_WEBAPP_TIMEZONE, 'yyyy-MM-dd HH:mm:ss');
  }
  return kakeiboWebApp_str_(val);
}

function kakeiboWebApp_jsonResponse_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
