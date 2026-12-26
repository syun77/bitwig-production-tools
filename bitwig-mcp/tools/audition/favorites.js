// Preset IDs are stable across re-renders. Keep absent IDs for temporarily offline libraries.
function favoriteIds(text) {
  const ids=JSON.parse(text);
  if (!Array.isArray(ids) || !ids.every(id=>typeof id==='string' && id.length>0 && id.length<=128))
    throw new Error('Invalid favorites');
  return new Set(ids);
}

function createFavorites(storage, warn) {
  const key='bitwig.audition.favorites.v1';
  const baseKey=key+'.synced';
  let ids=new Set(), writable=true;
  function unavailable() {
    writable=false;
    warn('ブラウザに保存できません。閉じる前に「バックアップ」から書き出してください。');
  }
  function read() {
    if (!writable) return;
    try { ids=favoriteIds(storage().getItem(key) ?? '[]'); }
    catch { unavailable(); }
  }
  function save() {
    if (!writable) return;
    try { storage().setItem(key,JSON.stringify([...ids])); }
    catch { unavailable(); }
  }
  function snapshot() {
    read();
    if (!writable) throw Error('保存できないため同期を中止しました。');
    const base=storage().getItem(key)===null?new Set():favoriteIds(storage().getItem(baseKey)??'[]');
    return {local:[...ids].sort(),base:[...base].sort()};
  }
  function check(expected) {
    if (JSON.stringify(snapshot())!==JSON.stringify(expected)) throw Error('お気に入りが変更されました。再度同期してください。');
  }
  function commit(expected,{scope,merged}) {
    check(expected);
    const base=new Set(expected.base), selected=new Set(merged);
    for (const id of scope) {
      if (selected.has(id)) { ids.add(id);base.add(id); }
      else { ids.delete(id);base.delete(id); }
    }
    save();
    if (!writable) throw Error('保存できません。再同期してください。');
    storage().setItem(baseKey,JSON.stringify([...base]));
  }
  read();
  return {
    key, read, snapshot, check, commit,
    has:row=>ids.has(row.id),
    toggle(row) {
      read();
      if (ids.has(row.id)) ids.delete(row.id);
      else ids.add(row.id);
      save();
    },
    exportText:()=>JSON.stringify([...ids],null,2),
    merge(text,rows) {
      const incoming=favoriteIds(text);
      read();
      const before=ids.size;
      for (const row of rows) if (incoming.has(row.id)) ids.add(row.id);
      save();
      return ids.size-before;
    }
  };
}
if (typeof module!=='undefined') module.exports={createFavorites};
