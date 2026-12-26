// Save membership and the last shared membership together, independently of Favorites.
function createCollections(storage, warn) {
  const key='bitwig.audition.collections.v1';
  let groups=new Map(), writable=true;
  function unavailable() {
    writable=false;
    warn('コレクションを保存できません。閉じる前に JSON を書き出してください。');
  }
  function read() {
    if (!writable) return;
    try {
      const data=JSON.parse(storage().getItem(key)??'[]');
      groups=new Map(data.map(({name,local,base,remote=base.length?name:null,identity='',removed=false})=>[name,{remote,identity,removed,local:new Set(local),base:new Set(base)}]));
    } catch { unavailable(); }
  }
  function entry(name) {
    const group=groups.get(name);
    return {name,exists:!!group,remote:group?.remote??null,identity:group?.identity||"",removed:!!group?.removed,local:[...(group?.local||[])].sort(),base:[...(group?.base||[])].sort()};
  }
  function save() {
    if (!writable) return;
    try { storage().setItem(key,JSON.stringify([...groups.keys()].map(entry))); }
    catch { unavailable(); }
  }
  function valid(name) {
    return typeof name==='string' && name && name===name.trim() && !/^(?:favorites|\.{1,2})$|[\x00-\x1f\x7f/\\:]/i.test(name)
      && new TextEncoder().encode(name).length<=240;
  }
  function validate(name) {
    if (!valid(name)) throw Error('名前を確認してください。Favorites、区切り記号、長すぎる名前は使えません。');
    if ([...groups.keys()].some(n=>n!==name && n.normalize().toLowerCase()===name.normalize().toLowerCase()))
      throw Error('大文字・小文字や文字の表記だけが異なる同名の登録があります。');
  }
  function snapshot(name) {
    read();
    validate(name);
    if (!writable) throw Error('保存できないため同期を中止しました。');
    return entry(name);
  }
  function check(expected) {
    if (JSON.stringify(snapshot(expected.name))!==JSON.stringify(expected))
      throw Error('コレクションが変更されました。開き直してください。');
  }
  function all() {
    read();
    if (!writable) throw Error('保存できないため同期を中止しました。');
    return [...groups.keys()].sort().map(entry);
  }
  function checkAll(entries) {
    if (JSON.stringify(entries)!==JSON.stringify(all())) throw Error('分類が変更されました。');
  }
  function available(name,except) {
    validate(name);
    const fold=s=>s.normalize().toLowerCase();
    for (const [other,g] of groups) if (other!==except &&
        (fold(other)===fold(name) || (g.remote && fold(g.remote)===fold(name))))
      throw Error('同じ名前が登録済みか、同期を待っています。');
  }
  function archive(expected) {
    storage().setItem(key+'.backup.'+Date.now(),JSON.stringify([{name:expected.name,ids:expected.local}]));
  }
  function persist() {
    save();
    if (!writable) throw Error('保存できません。');
  }
  function target(expected,change) {
    check(expected);
    if (!expected.exists || !expected.remote) throw Error('未同期のコレクションです。');
    if (change.action==='accept') {
      available(change.from,expected.name);
      return change.from;
    }
    if (change.action==='rename' && change.to===expected.name && !expected.removed) return expected.name;
    if (change.action==='forget' || (change.action==='delete' && expected.removed)) return '';
    throw Error('同期操作が一致しません。');
  }
  read();
  return {
    links:()=>[...groups].filter(([,g])=>g.remote).map(([name,g])=>({
      name,remote:g.remote,removed:!!g.removed,identity:g.identity||'',count:g.local.size
    })),
    rename(expected,name) {
      check(expected);
      available(name,expected.name);
      if (!expected.exists || expected.removed) throw Error('登録先が変わりました。');
      groups.set(name,groups.get(expected.name));
      if (name!==expected.name) groups.delete(expected.name);
      persist();
    },
    remove(expected) {
      check(expected);
      if (!expected.exists || expected.removed) throw Error('登録先が変わりました。');
      archive(expected);
      if (expected.remote) groups.get(expected.name).removed=true;
      else groups.delete(expected.name);
      persist();
    },
    restore(expected) {
      check(expected);
      if (!expected.removed) throw Error('削除待ちではありません。');
      groups.get(expected.name).removed=false;
      persist();
    },
    target,
    reconcile(expected,{change,identity}) {
      const name=target(expected,change);
      const group=groups.get(expected.name);
      if (!name) archive(expected);
      groups.delete(expected.name);
      if (name) groups.set(name,{...group,remote:name,identity,removed:false});
      persist();
      return name;
    },
    key,read,snapshot,check,all,checkAll,
    names:()=>[...groups.keys()].filter(n=>!groups.get(n).removed).sort((a,b)=>a.localeCompare(b,'ja')),
    has:(name,id)=>groups.get(name)?.local.has(id)??false,
    create(name) {
      read();
      available(name);
      groups.set(name,{local:new Set(),base:new Set()});
      save();
    },
    set(name,id,checked) {
      read();
      const group=groups.get(name);
      if (!group || group.removed) throw Error('登録先が変わりました。開き直してください。');
      if (checked) group.local.add(id); else group.local.delete(id);
      save();
    },
    commit(expected,{scope,merged,identity}) {
      check(expected);
      const group=groups.get(expected.name)??{local:new Set(),base:new Set()};
      available(expected.name,expected.name);
      if (expected.removed || (expected.remote && expected.remote!==expected.name))
        throw Error('先に名前変更・削除を同期してください。');
      group.remote=expected.name;
      group.identity=identity;
      const selected=new Set(merged);
      for (const id of scope) {
        for (const ids of [group.local,group.base]) {
          if (selected.has(id)) ids.add(id); else ids.delete(id);
        }
      }
      groups.set(expected.name,group);
      save();
      if (!writable) throw Error('保存できません。');
    },
    exportText:()=>JSON.stringify([...groups].filter(([,g])=>!g.removed).map(([name,g])=>({name,ids:[...g.local]})),null,2),
    merge(text,rows) {
      const data=JSON.parse(text);
      if (!Array.isArray(data) || !data.every(g=>g && valid(g.name) && Array.isArray(g.ids)
          && g.ids.every(id=>typeof id==='string'))) throw Error('コレクション JSON を確認してください。');
      read();
      const scope=new Set(rows.map(r=>r.id));
      const before=groups;
      groups=new Map([...groups].map(([name,g])=>[name,{...g,local:new Set(g.local)}]));
      try {
        for (const {name,ids} of data) {
          available(name,name);
          if (groups.get(name)?.removed) throw Error('削除待ちのため、先に復元してください。');
          if (!groups.has(name)) groups.set(name,{local:new Set(),base:new Set()});
          for (const id of ids) if (scope.has(id)) groups.get(name).local.add(id);
        }
      } catch(e) { groups=before;throw e; }
      save();
    }
  };
}
if (typeof module!=='undefined') module.exports={createCollections};
