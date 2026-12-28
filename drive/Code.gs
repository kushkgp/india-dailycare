/**
 * Daily Care: keeps the app's records in a Google Sheet in your own Drive.
 * Paste your key from the app below, then deploy this as a web app.
 */
const KEY = 'PASTE-YOUR-KEY-HERE';
const FILE_NAME = 'Daily Care data';
const TABS = ['Readings', 'Tablets', 'Doses', 'Checkups', 'Settings'];
const RECORD_TABS = ['Readings', 'Tablets', 'Doses'];

/** Run this once from the editor to give the script permission. */
function authorise() {
  DriveApp.getRootFolder().getName();
  SpreadsheetApp.getActiveSpreadsheet();
}

function doPost(e) {
  let request;
  try {
    request = JSON.parse(e.postData.contents);
  } catch (error) {
    return reply({ok: false, error: 'bad_request'});
  }
  if (KEY.indexOf('PASTE') === 0 || KEY.length < 24) return reply({ok: false, error: 'key_not_set'});
  if (request.key !== KEY) return reply({ok: false, error: 'wrong_key'});

  const lock = LockService.getScriptLock();
  lock.waitLock(30000);
  try {
    let folder;
    try {
      folder = DriveApp.getFolderById(request.folder);
    } catch (error) {
      return reply({ok: false, error: 'folder_not_found'});
    }
    let book = findBook(folder);
    const meta = book ? readMeta(book) : {writer: '', version: 0};
    const hasData = book !== null && RECORD_TABS.some(function (name) {
      const sheet = book.getSheetByName(name);
      return sheet !== null && sheet.getLastRow() > 1;
    });

    if (request.action === 'check') {
      return reply({ok: true, hasData: hasData, mine: meta.writer === request.writer});
    }
    if (request.action === 'load') {
      if (!hasData) return reply({ok: false, error: 'no_data'});
      const tabs = {};
      TABS.forEach(function (name) {
        const sheet = book.getSheetByName(name);
        tabs[name] = sheet && sheet.getLastRow() > 0 ? sheet.getDataRange().getValues() : [];
      });
      return reply({ok: true, tabs: tabs});
    }
    if (request.action !== 'save') return reply({ok: false, error: 'bad_request'});

    // A new phone or a reinstall must not wipe records without being told to.
    if (hasData && meta.writer !== request.writer && !request.force) {
      return reply({ok: false, error: 'other_phone'});
    }
    // Ignore a slow request that arrives after a newer one.
    if (meta.writer === request.writer && request.version < meta.version) return reply({ok: true});

    if (!book) {
      book = SpreadsheetApp.create(FILE_NAME);
      DriveApp.getFileById(book.getId()).moveTo(folder);
    }
    TABS.forEach(function (name) {
      writeTab(book, name, request.tabs[name]);
    });
    writeTab(book, 'Meta', [['writer', request.writer], ['version', request.version]]);
    const blank = book.getSheetByName('Sheet1');
    if (blank) book.deleteSheet(blank);
    return reply({ok: true});
  } finally {
    lock.releaseLock();
  }
}

function findBook(folder) {
  const files = folder.getFilesByName(FILE_NAME);
  while (files.hasNext()) {
    const file = files.next();
    if (!file.isTrashed()) return SpreadsheetApp.openById(file.getId());
  }
  return null;
}

function readMeta(book) {
  const sheet = book.getSheetByName('Meta');
  if (!sheet || sheet.getLastRow() < 2) return {writer: '', version: 0};
  const values = sheet.getDataRange().getValues();
  return {writer: String(values[0][1]), version: Number(values[1][1])};
}

function writeTab(book, name, rows) {
  const sheet = book.getSheetByName(name) || book.insertSheet(name);
  sheet.clearContents();
  if (!rows || rows.length === 0) return;
  if (rows.length > sheet.getMaxRows()) {
    sheet.insertRowsAfter(sheet.getMaxRows(), rows.length - sheet.getMaxRows());
  }
  // The leading quote keeps text as text, so nothing typed in the app runs as a formula.
  const values = rows.map(function (row) {
    return row.map(function (cell) {
      return typeof cell === 'string' ? "'" + cell : cell;
    });
  });
  sheet.getRange(1, 1, values.length, values[0].length).setValues(values);
}

function reply(body) {
  return ContentService.createTextOutput(JSON.stringify(body)).setMimeType(ContentService.MimeType.JSON);
}
